import sys, pathlib, struct, gzip, hashlib

sys.path.insert(0, r'H:\Quest2Android\scripts')
import repack_diagnostic as rd

CLANG = r'C:\Users\User\AppData\Local\Android\Sdk\ndk\26.1.10909125\toolchains\llvm\prebuilt\windows-x86_64\bin\clang.exe'


def pack(srcdir, template_path, out_path):
    srcdir = pathlib.Path(srcdir)
    template = pathlib.Path(template_path).read_bytes()
    k, r_sz, s, rec, dt, ko, ro, so, reco, dto, end = rd.layout(template)
    raw = gzip.decompress(template[ro:ro + r_sz])
    entries = rd.unpack_entries(raw)
    init_tmp = pathlib.Path(out_path).with_suffix('.init.tmp')
    rd.compile_init(pathlib.Path(CLANG), srcdir / 'claude-overlay-init.c', init_tmp)
    updated = [(name, mode, (init_tmp.read_bytes() if name == 'init' else data), major, minor)
               for (name, mode, data, major, minor) in entries]
    init_tmp.unlink()
    ram = gzip.compress(rd.pack_entries(updated), compresslevel=9, mtime=0)
    image = bytearray(template[:ro])
    struct.pack_into('<I', image, 16, len(ram))
    image.extend(ram)
    image.extend(b'\0' * (-len(image) % 4096))
    image.extend(template[dto:end])
    newend = len(image)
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
    out = pathlib.Path(out_path)
    out.write_bytes(image)
    print('Packed:', out, 'size=', len(image), 'sha256=', hashlib.sha256(image).hexdigest(), flush=True)


if __name__ == '__main__':
    pack(sys.argv[1], sys.argv[2], sys.argv[3])
