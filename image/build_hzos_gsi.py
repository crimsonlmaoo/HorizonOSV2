#!/usr/bin/env python3
"""Build an offline HZOS test GSI from the known-booting Quest 2 LineageOS 21 image.

The input images remain read-only. Filesystem surgery is performed with WSL e2fsprogs on a
private working copy; the resulting raw ext4 image and a compact report are written under
artifacts/gsi/.
"""
from __future__ import annotations

import argparse
import hashlib
import importlib.util
import json
import os
import re
import shlex
import shutil
import subprocess
import sys
import uuid
import zipfile
from datetime import datetime
from pathlib import Path, PurePosixPath
from typing import Any

REPO = Path(__file__).resolve().parents[1]
DEFAULT_BASE = Path(r"H:\Quest2Android\artifacts\quest2android-a14-gilla-v67.img")
DEFAULT_V71 = REPO / "artifacts" / "ota" / "extracted" / "q2_51203760112800150"
DEFAULT_UI = REPO / "artifacts" / "v71-ui" / "51203760112800150"
DEFAULT_SHELL = REPO / "ui" / "hzos-shell" / "build" / "hzos-shell-debug.apk"
DEFAULT_OUTPUT = REPO / "artifacts" / "gsi" / "hzos-gsi-test.img"
DEFAULT_SETRO_HELPER = REPO / "artifacts" / "xr" / "stage" / "tools" / "setro"
JARS = (
    "com.oculus.os.platform.jar",
    "ocui.jar",
    "oculus-system-services.jar",
    "vros-framework.jar",
)
NEUTRALIZE_APKS = (
    "/system/system_ext/priv-app/LineageSetupWizard/LineageSetupWizard.apk",
    "/system/system_ext/priv-app/LineageParts/LineageParts.apk",
    "/system/system_ext/priv-app/TrebuchetQuickStep/TrebuchetQuickStep.apk",
    "/system/priv-app/LineageSetupWizard/LineageSetupWizard.apk",
    "/system/priv-app/TrebuchetQuickStep/TrebuchetQuickStep.apk",
    "/system/product/app/Aperture/Aperture.apk",
    "/system/product/app/ApertureLensLauncher/ApertureLensLauncher.apk",
    "/system/product/app/Jelly/Jelly.apk",
    "/system/product/app/Recorder/Recorder.apk",
    "/system/product/priv-app/Eleven/Eleven.apk",
    "/system/system_ext/priv-app/AudioFX/AudioFX.apk",
)


def die(message: str) -> "NoReturn":
    raise SystemExit(f"error: {message}")


def raw_ext4(path: Path) -> None:
    if not path.is_file():
        die(f"missing image: {path}")
    with path.open("rb") as stream:
        if stream.read(4) == b"\x3a\xff\x26\xed":
            die(f"Android sparse image is not supported as input: {path}")
        stream.seek(1024 + 0x38)
        if stream.read(2) != b"\x53\xef":
            die(f"not a raw ext4 image: {path}")


def load_ext4_reader() -> Any:
    path = REPO / "vendor" / "meta" / "hollywood" / "extract-files.py"
    spec = importlib.util.spec_from_file_location("hzos_vendor_ext4_reader", path)
    if spec is None or spec.loader is None:
        die(f"cannot load the repository ext4 reader: {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.Ext4Image


def image_paths(reader_type: Any, path: Path) -> set[str]:
    reader = reader_type(path)
    try:
        return {"/" + item.lstrip("/") for item in reader.paths()}
    finally:
        reader.close()


def find_v71_bootanimation(reader_type: Any, v71_root: Path) -> tuple[str, str] | None:
    for partition in ("product", "system_ext", "system"):
        image = v71_root / f"{partition}.img"
        if not image.is_file():
            continue
        for item in sorted(image_paths(reader_type, image)):
            if PurePosixPath(item).name.lower() == "bootanimation.zip":
                return partition, item
    return None


def run_wsl_path(path: Path) -> str:
    result = subprocess.run(
        ["wsl.exe", "-u", "root", "-e", "wslpath", "-a", str(path)],
        check=True,
        capture_output=True,
        text=True,
        encoding="utf-8",
    )
    return result.stdout.strip().replace("\r", "")


def run_wsl(script: str) -> str:
    result = subprocess.run(
        ["wsl.exe", "-u", "root", "-e", "bash", "-lc", script],
        check=False,
        capture_output=True,
        text=True,
        encoding="utf-8",
        errors="replace",
    )
    if result.stdout.strip():
        print(result.stdout.rstrip(), flush=True)
    if result.stderr.strip():
        print(result.stderr.rstrip(), file=sys.stderr, flush=True)
    if result.returncode:
        raise subprocess.CalledProcessError(result.returncode, result.args)
    return result.stdout


def safe_debugfs_path(value: str) -> str:
    if not re.fullmatch(r"/[A-Za-z0-9_./-]+", value):
        die(f"unsafe debugfs path: {value!r}")
    return value


def sha256_file(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(8 * 1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--base", type=Path, default=DEFAULT_BASE, help="read-only raw ext4 base GSI")
    parser.add_argument("--v71-root", type=Path, default=DEFAULT_V71, help="directory containing v71 partition images")
    parser.add_argument("--ui-root", type=Path, default=DEFAULT_UI, help="v71 staged UI root containing manifest.json and files/")
    parser.add_argument("--shell-apk", type=Path, default=DEFAULT_SHELL, help="HZOS Shell APK to preinstall")
    parser.add_argument("--output", type=Path, default=DEFAULT_OUTPUT, help="output path under artifacts/gsi/")
    parser.add_argument("--extra-mib", type=int, default=64, help="additional ext4 capacity (default: 64 MiB)")
    parser.add_argument("--btservices-apex", type=Path,
                        help="optional genuine com.android.btservices .apex input; never repacked by this script")
    parser.add_argument("--btservices-apex-sha256",
                        help="required pinned SHA-256 for --btservices-apex")
    parser.add_argument("--btservices-flat-fallback", action="store_true",
                        help="expose the flattened Bluetooth APEX with ro.apex.updatable=false and grant runtime permissions")
    parser.add_argument("--setro-helper", type=Path, default=DEFAULT_SETRO_HELPER,
                        help="existing tested ARM64 setro helper used by --btservices-flat-fallback")
    args = parser.parse_args()

    base = args.base.resolve()
    v71_root = args.v71_root.resolve()
    ui_root = args.ui_root.resolve()
    shell_apk = args.shell_apk.resolve()
    output = args.output.resolve()
    btservices_apex = args.btservices_apex.resolve() if args.btservices_apex else None
    btservices_flat_fallback = bool(args.btservices_flat_fallback)
    allowed_output = (REPO / "artifacts" / "gsi").resolve()
    output.parent.mkdir(parents=True, exist_ok=True)
    try:
        output.relative_to(allowed_output)
    except ValueError:
        die(f"output must stay under {allowed_output}")
    if args.extra_mib < 0:
        die("--extra-mib must be non-negative")
    if bool(btservices_apex) != bool(args.btservices_apex_sha256):
        die("--btservices-apex and --btservices-apex-sha256 must be supplied together")
    if btservices_apex and btservices_flat_fallback:
        die("choose either a genuine Bluetooth APEX or --btservices-flat-fallback")
    btservices_apex_sha = None
    if btservices_apex:
        if not btservices_apex.is_file() or btservices_apex.suffix.lower() != ".apex":
            die("--btservices-apex must be an existing .apex file; .capex and flattened directories are not accepted")
        if not re.fullmatch(r"[0-9a-fA-F]{64}", args.btservices_apex_sha256 or ""):
            die("--btservices-apex-sha256 must be a 64-character SHA-256")
        btservices_apex_sha = sha256_file(btservices_apex)
        if btservices_apex_sha.lower() != args.btservices_apex_sha256.lower():
            die("Bluetooth APEX SHA-256 does not match the pinned input hash")
        try:
            with zipfile.ZipFile(btservices_apex) as archive:
                names = set(archive.namelist())
                required = {"apex_manifest.pb", "apex_payload.img", "apex_pubkey"}
                if not required.issubset(names):
                    die("Bluetooth APEX is missing apex_manifest.pb, apex_payload.img, or apex_pubkey")
                if b"com.android.btservices" not in archive.read("apex_manifest.pb"):
                    die("Bluetooth APEX manifest does not name com.android.btservices")
        except (OSError, zipfile.BadZipFile) as error:
            die(f"cannot inspect Bluetooth APEX archive: {error}")
    fallback_helper = args.setro_helper.resolve() if btservices_flat_fallback else None
    fallback_helper_sha = None
    if btservices_flat_fallback:
        if not fallback_helper or not fallback_helper.is_file():
            die(f"tested setro helper missing for Bluetooth fallback: {fallback_helper}")
        fallback_helper_sha = sha256_file(fallback_helper)
    if not shell_apk.is_file():
        die(f"HZOS Shell APK is missing: {shell_apk}")
    manifest_path = ui_root / "manifest.json"
    if not manifest_path.is_file():
        die(f"v71 manifest is missing: {manifest_path}")

    raw_ext4(base)
    for partition in ("system", "system_ext", "product"):
        raw_ext4(v71_root / f"{partition}.img")

    manifest = json.loads(manifest_path.read_text(encoding="utf-8"))
    staged_root = ui_root
    audio_records = sorted(
        (
            item
            for item in manifest.get("files", [])
            if item.get("category") == "audio"
            and item.get("source_path", "").startswith("product/media/audio/")
        ),
        key=lambda item: item["source_path"],
    )
    if not audio_records:
        die("manifest has no staged standalone v71 product audio")
    audio_bytes = 0
    for record in audio_records:
        source = staged_root / record["staged_path"]
        if not source.is_file():
            die(f"staged v71 audio missing: {source}")
        digest = hashlib.sha256(source.read_bytes()).hexdigest()
        if digest != record.get("sha256"):
            die(f"staged audio hash mismatch: {source}")
        audio_bytes += source.stat().st_size

    reader_type = load_ext4_reader()
    base_paths = image_paths(reader_type, base)
    bootanimation = find_v71_bootanimation(reader_type, v71_root)
    # The boot image is responsible for mounting the flattened APEXes in PID1's default mount
    # namespace (the GSI's TrebleDroid-patched init forces ro.apex.updatable=true, so the stock
    # diagnostic boot image cannot be used unmodified; see docs/IMAGE_SURGERY.md and
    # tools/device/build_diagnostic_gsi_boot.py).
    expected_targets = [
        "/system/system_ext/priv-app/HzosShell/HzosShell.apk",
        "/system/system_ext/etc/permissions/hzos-oculus-framework-libraries.xml",
        *[f"/system/system_ext/framework/{jar}" for jar in JARS],
    ]
    if btservices_apex:
        expected_targets.append("/system/apex/com.android.btservices.apex")
    fallback_targets = []
    if btservices_flat_fallback:
        fallback_targets = [
            "/system/bin/hzos_setro",
            "/system/bin/hzos-btservices-grants.sh",
            "/system/etc/init/btservices-apexflat.rc",
        ]
        expected_targets.extend(fallback_targets)
    collisions = sorted(set(expected_targets) & base_paths)
    if collisions:
        die("refusing to overwrite base GSI paths: " + ", ".join(collisions))

    removal_paths = [safe_debugfs_path(path) for path in NEUTRALIZE_APKS if path in base_paths]
    skipped_removals = [path for path in NEUTRALIZE_APKS if path not in base_paths]
    wsl_shell = run_wsl_path(shell_apk)
    wsl_btservices_apex = run_wsl_path(btservices_apex) if btservices_apex else None
    wsl_fallback_helper = run_wsl_path(fallback_helper) if fallback_helper else None
    fallback_rc = REPO / "image" / "btservices-apexflat.rc"
    fallback_grants = REPO / "image" / "btservices-grants.sh"
    if btservices_flat_fallback and (not fallback_rc.is_file() or not fallback_grants.is_file()):
        die("Bluetooth fallback init rc or grant script is missing")
    wsl_fallback_rc = run_wsl_path(fallback_rc) if btservices_flat_fallback else None
    wsl_fallback_grants = run_wsl_path(fallback_grants) if btservices_flat_fallback else None
    wsl_audio = run_wsl_path((ui_root / "files" / "product" / "media" / "audio").resolve())
    wsl_system_ext = run_wsl_path(v71_root / "system_ext.img")
    wsl_product = run_wsl_path(v71_root / "product.img")
    wsl_system = run_wsl_path(v71_root / "system.img")

    run_id = datetime.now().strftime("%Y%m%d-%H%M%S") + "-" + uuid.uuid4().hex[:8]
    temp_output = output.with_name(f"{output.name}.{run_id}.building")
    wsl_output = run_wsl_path(temp_output)
    wsl_work = f"/home/user/hzos-gsi-work/{run_id}"
    target_bytes = base.stat().st_size + args.extra_mib * 1024 * 1024
    if target_bytes % 4096:
        target_bytes = ((target_bytes + 4095) // 4096) * 4096
    print(f"Copying base locally on H: to {temp_output}", flush=True)
    shutil.copy2(base, temp_output)

    bash = [
        "set -euo pipefail",
        f"work={shlex.quote(wsl_work)}",
        f"image={shlex.quote(wsl_output)}",
        f"shell_apk={shlex.quote(wsl_shell)}",
        f"audio_src={shlex.quote(wsl_audio)}",
        f"system_ext_img={shlex.quote(wsl_system_ext)}",
        f"product_img={shlex.quote(wsl_product)}",
        f"system_img={shlex.quote(wsl_system)}",
        "mkdir -p \"$work/stage/audio\"",
        "cp \"$shell_apk\" \"$work/stage/HzosShell.apk\"",
        *([f"cp {shlex.quote(wsl_btservices_apex or '')} \"$work/stage/com.android.btservices.apex\""]
          if wsl_btservices_apex else []),
        "cp -a \"$audio_src/.\" \"$work/stage/audio/\"",
        "for jar in com.oculus.os.platform.jar ocui.jar oculus-system-services.jar vros-framework.jar; do",
        "  debugfs -R \"dump /framework/$jar $work/stage/$jar\" \"$system_ext_img\" >/dev/null 2>&1",
        "  test -s \"$work/stage/$jar\"",
        "done",
    ]
    if btservices_flat_fallback:
        bash.extend(
            [
                f"cp {shlex.quote(wsl_fallback_helper or '')} \"$work/stage/hzos_setro\"",
                f"cp {shlex.quote(wsl_fallback_grants or '')} \"$work/stage/hzos-btservices-grants.sh\"",
                f"cp {shlex.quote(wsl_fallback_rc or '')} \"$work/stage/btservices-apexflat.rc\"",
            ]
        )
    if bootanimation:
        partition, source_path = bootanimation
        wsl_partition_image = {"product": wsl_product, "system_ext": wsl_system_ext, "system": wsl_system}[partition]
        bash.extend(
            [
                f"debugfs -R {shlex.quote(f'dump {source_path} {wsl_work}/stage/bootanimation.zip')} {shlex.quote(wsl_partition_image)} >/dev/null 2>&1",
                f"test -s {shlex.quote(wsl_work + '/stage/bootanimation.zip')}",
            ]
        )
    bash.extend(
        [
            "cat > \"$work/stage/hzos-oculus-framework-libraries.xml\" <<'HZOS_XML'",
            '<?xml version="1.0" encoding="utf-8"?>',
            '<permissions>',
            '    <library name="com.oculus.os.platform" file="/system_ext/framework/com.oculus.os.platform.jar" />',
            '</permissions>',
            "HZOS_XML",
            "printf '%s\\0' 'u:object_r:system_file:s0' > \"$work/stage/system-file.context\"",
            f"truncate -s {base.stat().st_size} \"$image\"",
            "e2fsck -f -y \"$image\" >\"$work/pre-resize-e2fsck.log\" 2>&1 || { cat \"$work/pre-resize-e2fsck.log\" >&2; exit 1; }",
            f"truncate -s {target_bytes} \"$image\"",
            "resize2fs \"$image\"",
        ]
    )

    commands: list[str] = []
    commands.extend(f"rm {path}" for path in removal_paths)
    audio_targets: list[str] = []
    for record in audio_records:
        rel = PurePosixPath(record["source_path"])
        target = safe_debugfs_path("/system/" + str(rel))
        if target in base_paths:
            commands.append(f"rm {target}")
        commands.append(f"write {wsl_work}/stage/audio/{rel.relative_to('product/media/audio')} {target}")
        commands.extend(
            [
                f"set_inode_field {target} mode 0100644",
                f"set_inode_field {target} uid 0",
                f"set_inode_field {target} gid 0",
                f"ea_set -f {wsl_work}/stage/system-file.context {target} security.selinux",
            ]
        )
        audio_targets.append(target)

    shell_target = "/system/system_ext/priv-app/HzosShell/HzosShell.apk"
    shell_dir = "/system/system_ext/priv-app/HzosShell"
    commands.extend(
        [
            f"mkdir {shell_dir}",
            f"set_inode_field {shell_dir} mode 040755",
            f"set_inode_field {shell_dir} uid 0",
            f"set_inode_field {shell_dir} gid 0",
            f"ea_set -f {wsl_work}/stage/system-file.context {shell_dir} security.selinux",
            f"write {wsl_work}/stage/HzosShell.apk {shell_target}",
            f"set_inode_field {shell_target} mode 0100644",
            f"set_inode_field {shell_target} uid 0",
            f"set_inode_field {shell_target} gid 0",
            f"ea_set -f {wsl_work}/stage/system-file.context {shell_target} security.selinux",
        ]
    )

    jar_targets = []
    for jar in JARS:
        target = f"/system/system_ext/framework/{jar}"
        source = f"{wsl_work}/stage/{jar}"
        commands.extend(
            [
                f"write {source} {target}",
                f"set_inode_field {target} mode 0100644",
                f"set_inode_field {target} uid 0",
                f"set_inode_field {target} gid 0",
                f"ea_set -f {wsl_work}/stage/system-file.context {target} security.selinux",
            ]
        )
        jar_targets.append(target)

    permissions_target = "/system/system_ext/etc/permissions/hzos-oculus-framework-libraries.xml"
    commands.extend(
        [
            f"write {wsl_work}/stage/hzos-oculus-framework-libraries.xml {permissions_target}",
            f"set_inode_field {permissions_target} mode 0100644",
            f"set_inode_field {permissions_target} uid 0",
            f"set_inode_field {permissions_target} gid 0",
            f"ea_set -f {wsl_work}/stage/system-file.context {permissions_target} security.selinux",
        ]
    )
    btservices_apex_target = None
    if btservices_apex:
        btservices_apex_target = "/system/apex/com.android.btservices.apex"
        commands.extend(
            [
                f"write {wsl_work}/stage/com.android.btservices.apex {btservices_apex_target}",
                f"set_inode_field {btservices_apex_target} mode 0100644",
                f"set_inode_field {btservices_apex_target} uid 0",
                f"set_inode_field {btservices_apex_target} gid 0",
                f"ea_set -f {wsl_work}/stage/system-file.context {btservices_apex_target} security.selinux",
            ]
        )
    if btservices_flat_fallback:
        fallback_files = [
            ("hzos_setro", fallback_targets[0], "0100755"),
            ("hzos-btservices-grants.sh", fallback_targets[1], "0100755"),
            ("btservices-apexflat.rc", fallback_targets[2], "0100644"),
        ]
        for staged_name, target, mode in fallback_files:
            commands.extend(
                [
                    f"write {wsl_work}/stage/{staged_name} {target}",
                    f"set_inode_field {target} mode {mode}",
                    f"set_inode_field {target} uid 0",
                    f"set_inode_field {target} gid 0",
                    f"ea_set -f {wsl_work}/stage/system-file.context {target} security.selinux",
                ]
            )
    boot_target = None
    if bootanimation:
        boot_target = "/system/product/media/bootanimation.zip"
        if boot_target in base_paths:
            commands.insert(len(removal_paths), f"rm {boot_target}")
        commands.extend(
            [
                f"write {wsl_work}/stage/bootanimation.zip {boot_target}",
                f"set_inode_field {boot_target} mode 0100644",
                f"set_inode_field {boot_target} uid 0",
                f"set_inode_field {boot_target} gid 0",
                f"ea_set -f {wsl_work}/stage/system-file.context {boot_target} security.selinux",
            ]
        )

    commands_text = "\n".join(commands) + "\n"
    bash.extend(
        [
            "cat > \"$work/debugfs.commands\" <<'HZOS_DEBUGFS'",
            *commands_text.rstrip("\n").splitlines(),
            "HZOS_DEBUGFS",
            "if ! debugfs -w -f \"$work/debugfs.commands\" \"$image\" >\"$work/debugfs.log\" 2>&1; then",
            "  cat \"$work/debugfs.log\" >&2",
            "  exit 1",
            "fi",
            "if grep -Eiq 'file not found|file not exist|could not|error:|command not found|not a directory' \"$work/debugfs.log\"; then",
            "  cat \"$work/debugfs.log\" >&2",
            "  exit 1",
            "fi",
            "e2fsck -fn \"$image\" >\"$work/e2fsck.log\" 2>&1 || { cat \"$work/e2fsck.log\" >&2; exit 1; }",
            "debugfs -R 'stats' \"$image\" 2>/dev/null | grep -E 'Free blocks:|Free inodes:|Block size:|Block count:'",
            "sha256sum \"$image\"",
            f"printf 'WORKDIR=%s\\n' \"$work\"",
        ]
    )

    print(f"Building from read-only base: {base}", flush=True)
    print(f"Staged v71 audio: {len(audio_records)} files, {audio_bytes:,} bytes", flush=True)
    print(f"Neutralizing {len(removal_paths)} Lineage/user-facing APKs", flush=True)
    if bootanimation:
        print(f"v71 boot animation: {bootanimation[0]}:{bootanimation[1]}", flush=True)
    else:
        print("v71 bootanimation.zip: not present in product/system/system_ext; leaving GSI animation as-is", flush=True)
    print("Copying and editing the image in WSL; this can take several minutes.", flush=True)
    work_scripts = REPO / "artifacts" / "gsi-work"
    work_scripts.mkdir(parents=True, exist_ok=True)
    shell_script_path = work_scripts / f"build-{run_id}.sh"
    with shell_script_path.open("w", encoding="utf-8", newline="\n") as script_file:
        script_file.write("\n".join(bash) + "\n")
    output_text = run_wsl(f"bash {shlex.quote(run_wsl_path(shell_script_path))}")

    free_blocks_match = re.search(r"Free blocks:\s*(\d+)", output_text)
    free_inodes_match = re.search(r"Free inodes:\s*(\d+)", output_text)
    block_size_match = re.search(r"Block size:\s*(\d+)", output_text)
    sha_match = re.search(r"^([0-9a-f]{64})\s+", output_text, re.MULTILINE)
    if not sha_match:
        die("WSL did not return the output SHA-256")
    free_blocks = int(free_blocks_match.group(1)) if free_blocks_match else None
    free_inodes = int(free_inodes_match.group(1)) if free_inodes_match else None
    block_size = int(block_size_match.group(1)) if block_size_match else None
    image_sha = sha_match.group(1)
    raw_ext4(temp_output)
    image_size = temp_output.stat().st_size
    temp_output.replace(output)
    report = {
        "image": str(output),
        "format": "raw ext4",
        "size_bytes": image_size,
        "sha256": image_sha,
        "base_image": str(base),
        "base_size_bytes": base.stat().st_size,
        "filesystem_growth_mib": args.extra_mib,
        "ext4_free_blocks": free_blocks,
        "ext4_free_inodes": free_inodes,
        "ext4_block_size": block_size,
        "ext4_free_bytes": (free_blocks * block_size) if free_blocks is not None and block_size is not None else None,
        "validation": "e2fsck -fn passed on the copied output image",
        "added_paths": [shell_target, *jar_targets, permissions_target, *audio_targets]
                       + ([boot_target] if boot_target else [])
                       + ([btservices_apex_target] if btservices_apex_target else [])
                       + fallback_targets,
        "neutralized_apk_paths": removal_paths,
        "not_found_removal_candidates": skipped_removals,
        "v71_standalone_audio_files": len(audio_records),
        "v71_standalone_audio_bytes": audio_bytes,
        "v71_bootanimation": bootanimation,
        "btservices_apex": ({"path": str(btservices_apex), "size_bytes": btservices_apex.stat().st_size,
                              "sha256": btservices_apex_sha, "pinned_sha256": args.btservices_apex_sha256.lower()}
                             if btservices_apex else None),
        "btservices_flat_fallback": ({
            "mode": "ro.apex.updatable=false",
            "helper_sha256": fallback_helper_sha,
            "runtime_permissions": [
                "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN", "BLUETOOTH_ADVERTISE", "READ_CONTACTS", "WRITE_CONTACTS",
                "READ_CALL_LOG", "WRITE_CALL_LOG", "READ_SMS", "RECEIVE_SMS", "SEND_SMS", "GET_ACCOUNTS",
                "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "POST_NOTIFICATIONS", "READ_EXTERNAL_STORAGE",
                "WRITE_EXTERNAL_STORAGE",
            ],
        } if btservices_flat_fallback else None),
        "btservices_mode": ("flat-property-fallback" if btservices_flat_fallback else
                            "pinned-apex" if btservices_apex else None),
        "oculus_native_libraries_injected": [],
        "vrshell_manifest_uses_library": [],
        "library_xml": "com.oculus.os.platform",
        "required_boot_image": "HZOS-patched legacy diagnostic boot image (tools/device/build_diagnostic_gsi_boot.py); stock v134 fails because its flattened-APEX mounts stay in the bootstrap mount namespace",
        "notes": [
            "The GSI's TrebleDroid-patched init forces ro.apex.updatable=true (LoadProperties sets new_value=\"true\" unconditionally), so build.prop overrides cannot collapse the two mount namespaces. The boot image must mount the flattened APEXes in PID1's default namespace after enter_default_mount_ns; tools/device/build_diagnostic_gsi_boot.py does this by binding the static apex helper over /system/bin/apexd and exec'ing the real apexd afterwards.",
            "VrShell declares no <uses-library> in its stock manifest; registering com.oculus.os.platform as a shared library does not add it to a regular app class loader. A locally patched VrShell manifest adding <uses-library android:name=\"com.oculus.os.platform\" android:required=\"false\"/> loads the Oculus classes; execution then blocks on missing Oculus binder services (PreferencesService, vrfocus).",
            "No Oculus .so files were copied; VrShell's native libraries are embedded in its APK, while system_ext services/HAL libraries are not safe to overlay onto this GSI.",
            *(["Bluetooth fallback sets ro.apex.updatable=false and runs boot-time runtime permission grants. This selects flattened APEX handling, so apexd-backed service registration and APEX updates are unavailable; reboot to stock to roll back."] if btservices_flat_fallback else []),
        ],
    }
    report_path = output.with_suffix(".json")
    report_path.write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
    print(f"Output: {output}")
    print(f"Size: {image_size:,} bytes")
    print(f"SHA-256: {image_sha}")
    print(f"Build report: {report_path}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
