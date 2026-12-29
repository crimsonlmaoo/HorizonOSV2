"""Build wrapper init + claude-apex-setup and pack a temporary fastboot boot image.

Usage: python scripts/build_boot_image.py <out.img>
Uses GPT-6's v67 diagnostic boot template and updates ramdisk init + helper entries and AVB footer hash.
"""
import pathlib, subprocess, struct, sys, hashlib, gzip

ROOT = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / 'scripts' / 'dsu'))
import repack_diagnostic as rd  # noqa: E402

CLANG = pathlib.Path(r'C:\Users\User\AppData\Local\Android\Sdk\ndk\26.1.10909125\toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe')
TEMPLATE = pathlib.Path(r'H:\Quest2Android\artifacts\quest2android-diagnostic-v67.img')


def patch_tls_align(data: bytes) -> bytes:
    b = bytearray(data)
    phoff = struct.unpack_from('<Q', b, 32)[0]
    phentsize, phnum = struct.unpack_from('<HH', b, 54)
    for i in range(phnum):
        p = phoff + i * phentsize
        if struct.unpack_from('<I', b, p)[0] == 7:
            struct.pack_into('<Q', b, p + 48, 64)
    return bytes(b)


def main(out_path):
    vdir = ROOT / 'src' / 'wrapper'
    tmp_dir = ROOT / 'build_tmp'
    tmp_dir.mkdir(exist_ok=True)
    # Compile wrapper init with SENSORS_HAL_FIX_MODE=2 (zero-sensor HAL for first boot)
    init_raw = tmp_dir / 'init.raw'
    subprocess.run([str(CLANG), '--target=aarch64-linux-android28', '-static', '-O2', '-DSENSORS_HAL_FIX_MODE=2',
                    '-o', str(init_raw), str(vdir / 'claude-overlay-init.c')], check=True)
    init_bytes = patch_tls_align(init_raw.read_bytes())
    apex_c = ROOT / 'src' / 'apex-helper' / 'apex_setup.c'
    apex_raw = tmp_dir / 'apex.raw'
    subprocess.run([str(CLANG), '--target=aarch64-linux-android28', '-static', '-O2',
                    '-o', str(apex_raw), str(apex_c)], check=True)
    apex_bytes = patch_tls_align(apex_raw.read_bytes())

    apexd_rc = (ROOT / 'src' / 'assets' / 'claude-apexd.rc').read_text(encoding='utf-8')
    usb_sh = (ROOT / 'src' / 'assets' / 'claude-usb-up.sh').read_text(encoding='utf-8')
    metalog_so = (ROOT / 'src' / 'metalogshim' / 'libmetalogshim.so').read_bytes()
    boot_zip = (ROOT / 'src' / 'assets' / 'bootanimation-fit.zip').read_bytes()

    template = TEMPLATE.read_bytes()
    k, r_sz, s, rec, dt, ko, ro, so, reco, dto, end = rd.layout(template)
    raw = gzip.decompress(template[ro:ro + r_sz])
    entries = rd.unpack_entries(raw)
    updated = [(n, m, (init_bytes if n == 'init' else d), maj, mino) for (n, m, d, maj, mino) in entries]
    updated += [
        ('claude-apex-setup.elf', 0o100755, apex_bytes, 0, 0),
        ('claude-apexd-v114.rc', 0o100644, apexd_rc.encode(), 0, 0),
        ('claude-usb-up.sh', 0o100755, usb_sh.encode(), 0, 0),
        ('claude-libmetalogshim.so', 0o100755, metalog_so, 0, 0),
        ('claude-bootanim-fit.zip', 0o100644, boot_zip, 0, 0),
    ]
    ram = gzip.compress(rd.pack_entries(updated), compresslevel=9, mtime=0)
    image = bytearray(template[:ro])
    struct.pack_into('<I', image, 16, len(ram))
    image.extend(ram)
    image.extend(b'\0' * (-len(image) % 4096))
    image.extend(template[dto:end])
    newend = len(image)
    old_cmd = image[64:1152].split(b'\0')[0].decode()
    new_cmd = old_cmd if 'enforcing=' in old_cmd else old_cmd + ' enforcing=0 androidboot.selinux=permissive'
    if 'audit=0' not in new_cmd:
        new_cmd = new_cmd + ' audit=0'
    image[64:1152] = new_cmd.encode() + b'\0' * (1088 - len(new_cmd))
    image[576:608] = b'\0' * 32
    image[576:596] = rd.boot_id(image)
    vb = bytearray(template[end:end + 896])
    if vb[:4] == b'AVB0':
        auth = struct.unpack_from('>Q', vb, 12)[0]
        desc = struct.unpack_from('>Q', vb, 96)[0]
        p = 256 + auth + desc
        if struct.unpack_from('>Q', vb, p)[0] == 2:
            nlen, slen, dlen = struct.unpack_from('>III', vb, p + 56)
            saltpos = p + 132 + nlen
            salt = vb[saltpos:saltpos + slen]
            struct.pack_into('>Q', vb, p + 16, newend)
            vb[saltpos + slen:saltpos + slen + dlen] = hashlib.sha256(salt + image).digest()
            image.extend(vb)
            image.extend(b'\0' * (len(template) - len(image) - 64))
            footer = bytearray(template[-64:])
            struct.pack_into('>QQQ', footer, 12, newend, newend, len(vb))
            image.extend(footer)
    pathlib.Path(out_path).write_bytes(image)
    print('Wrote boot image:', out_path, len(image), 'bytes')


if __name__ == '__main__':
    main(sys.argv[1])
