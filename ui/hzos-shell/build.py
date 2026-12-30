#!/usr/bin/env python3
"""Build the HZOS Shell APK using only the locally installed Android SDK."""
from __future__ import annotations

import os
import pathlib
import shutil
import subprocess
import sys
import zipfile


ROOT = pathlib.Path(__file__).resolve().parents[2]
APP = pathlib.Path(__file__).resolve().parent
BUILD = APP / "build"


def find_sdk() -> pathlib.Path:
    candidates = [os.environ.get("ANDROID_SDK_ROOT"), os.environ.get("ANDROID_HOME"),
                  r"C:\Users\User\AppData\Local\Android\Sdk"]
    for candidate in candidates:
        if candidate and (pathlib.Path(candidate) / "platforms").is_dir():
            return pathlib.Path(candidate)
    raise RuntimeError("Android SDK not found; set ANDROID_SDK_ROOT to its directory")


def run(command: list[str], *, batch: bool = False) -> None:
    actual = ["cmd.exe", "/d", "/c", *command] if batch and os.name == "nt" else command
    print("+", subprocess.list2cmdline(actual))
    subprocess.run(actual, cwd=APP, check=True)


def write_classes_jar(classes: pathlib.Path, jar_path: pathlib.Path) -> None:
    with zipfile.ZipFile(jar_path, "w", zipfile.ZIP_DEFLATED) as jar:
        for class_file in sorted(classes.rglob("*.class")):
            jar.write(class_file, class_file.relative_to(classes).as_posix())


def main() -> int:
    sdk = find_sdk()
    platforms = sorted((sdk / "platforms").glob("android-*"), reverse=True)
    platform = next((p for p in platforms if (p / "android.jar").is_file()), None)
    if platform is None:
        raise RuntimeError(f"No Android platform android.jar found under {sdk / 'platforms'}")
    build_tools = sorted((sdk / "build-tools").glob("*"), reverse=True)
    build_tools = [p for p in build_tools if (p / "aapt2.exe").exists() or (p / "aapt2").exists()]
    if not build_tools:
        raise RuntimeError(f"No Android build-tools found under {sdk / 'build-tools'}")
    tools = build_tools[0]
    suffix = ".exe" if os.name == "nt" else ""
    aapt2 = tools / f"aapt2{suffix}"
    zipalign = tools / f"zipalign{suffix}"
    d8 = tools / ("d8.bat" if os.name == "nt" else "d8")
    apksigner = tools / ("apksigner.bat" if os.name == "nt" else "apksigner")
    manifest = APP / "AndroidManifest.xml"
    android_jar = platform / "android.jar"

    # Keep the local debug.keystore between builds so `adb install -r` updates work.
    if BUILD.exists():
        for leftover in ("gen", "classes", "dex"):
            shutil.rmtree(BUILD / leftover, ignore_errors=True)
        for leftover_file in ("resources.zip", "unsigned.apk", "aligned.apk", "classes.jar",
                              "hzos-shell-debug.apk", "hzos-shell-debug.apk.idsig"):
            try:
                (BUILD / leftover_file).unlink()
            except FileNotFoundError:
                pass
    for subdir in ("gen", "classes", "dex"):
        (BUILD / subdir).mkdir(parents=True, exist_ok=True)

    compiled_resources = BUILD / "resources.zip"
    unsigned = BUILD / "unsigned.apk"
    linked_java = BUILD / "gen"
    run([str(aapt2), "compile", "--dir", str(APP / "res"), "-o", str(compiled_resources)])
    run([str(aapt2), "link", "-o", str(unsigned), "-I", str(android_jar),
         "--manifest", str(manifest), "--java", str(linked_java),
         "--min-sdk-version", "29", "--target-sdk-version", "34",
         "--version-code", "1", "--version-name", "0.1", "--auto-add-overlay",
         str(compiled_resources)])

    java_files = sorted((APP / "src").rglob("*.java")) + sorted(linked_java.rglob("*.java"))
    classes = BUILD / "classes"
    run(["javac", "-encoding", "UTF-8", "-source", "8", "-target", "8",
         "-classpath", str(android_jar), "-d", str(classes), *map(str, java_files)])
    classes_jar = BUILD / "classes.jar"
    write_classes_jar(classes, classes_jar)
    run([str(d8), "--min-api", "29", "--lib", str(android_jar), "--output",
         str(BUILD / "dex"), str(classes_jar)], batch=True)
    with zipfile.ZipFile(unsigned, "a", zipfile.ZIP_DEFLATED) as apk:
        apk.write(BUILD / "dex" / "classes.dex", "classes.dex")

    aligned = BUILD / "aligned.apk"
    run([str(zipalign), "-f", "4", str(unsigned), str(aligned)])
    keystore = BUILD / "debug.keystore"
    if not keystore.exists():
        run(["keytool", "-genkeypair", "-keystore", str(keystore), "-storepass", "android",
             "-keypass", "android", "-alias", "androiddebugkey", "-keyalg", "RSA",
             "-keysize", "2048", "-validity", "10000", "-dname",
             "CN=HZOS Shell Debug,O=HZOS,C=US"])
    output = BUILD / "hzos-shell-debug.apk"
    run([str(apksigner), "sign", "--ks", str(keystore), "--ks-key-alias", "androiddebugkey",
         "--ks-pass", "pass:android", "--key-pass", "pass:android", "--out", str(output),
         str(aligned)], batch=True)
    run([str(apksigner), "verify", "--verbose", str(output)], batch=True)
    print(f"Built {output} ({output.stat().st_size:,} bytes)")
    return 0


if __name__ == "__main__":
    try:
        raise SystemExit(main())
    except (OSError, RuntimeError, subprocess.CalledProcessError) as error:
        print(f"build failed: {error}", file=sys.stderr)
        raise SystemExit(1)
