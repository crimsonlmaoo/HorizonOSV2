# HZOS GSI image surgery

This recipe builds a local test GSI from the known-booting Quest 2 LineageOS 21 base. It edits a copy only and does not access a headset. Proprietary OTA assets and generated images stay local under ignored `artifacts/` paths.

**Status (2026-12-30):** the HZOS-modified GSI boots to `sys.boot_completed=1` on the headset with the HZOS-patched diagnostic boot image (see [Boot-image requirement](#boot-image-requirement-roapexupdatable)). HZOS Shell is the HOME app, the removed Lineage/user apps are gone, the four v71 Oculus framework jars/permission XML and v71 sounds are installed, and a manifest-patched v71 VrShell gets past `NoClassDefFoundError: com/oculus/os/PreferencesManager` (now waiting on missing Oculus binder services).

## Inputs and output

- Read-only base: `H:\Quest2Android\artifacts\quest2android-a14-gilla-v67.img` (raw ext4, 2,591,535,104 bytes).
- v71 partition images: `artifacts\ota\extracted\q2_51203760112800150\`.
- v71 staged standalone audio and provenance: `artifacts\v71-ui\51203760112800150\manifest.json` and `files\`.
- HZOS Shell APK: `ui\hzos-shell\build\hzos-shell-debug.apk`.
- Output: `artifacts\gsi\hzos-gsi-test.img` (raw ext4). The script also writes `artifacts\gsi\hzos-gsi-test.json`, listing every changed image path and validation metadata.
- Boot image used for the headset test: `artifacts\boot\hzos-diagnostic-v137-apexflat.img` (built offline by `tools\device\build_diagnostic_gsi_boot.py` from the v134 diagnostic boot image). A copy is also kept at `H:\Quest2Android\artifacts\quest2android-diagnostic-v137.img`.

The builder grows the filesystem by 64 MiB, then installs/removes files on a temporary copy. It uses a same-drive H: copy for the large image, WSL root `e2fsprogs` for filesystem operations, and `debugfs` batch commands; no loop mount is needed. It runs `e2fsck -f -y` on the copy before resizing, then `e2fsck -fn` after edits. The base image is never opened for write.

The image booted in the 2026-12-30 test was `artifacts\gsi\hzos-gsi-test2.img` (2,658,643,968 bytes, SHA-256 `8c690f3aed032797bda5a1469ba4c70d21e24db6d5a3b2969327829392e4fdf7`). It is the test image built from the earlier script revision plus the now-removed classpath rc/product build.prop experiments; `image\build_hzos_gsi.py` was cleaned up afterwards so future builds do not inject those two inert files (see [Boot-image requirement](#boot-image-requirement-roapexupdatable)).

## Layout and edits

The GSI image has a root `/system` tree. Its `/product` and `/system_ext` entries point into `/system/product` and `/system/system_ext`. HZOS Shell is installed at `/system/system_ext/priv-app/HzosShell/HzosShell.apk`, mode `0644`, owner `root:root`; its app directory is `0755`, `root:root`. The APK manifest has an `android.intent.category.HOME` activity, so Package Manager scans it as a system app and launcher candidate. The image does not force a user-level HOME role; on first boot Android chose HZOS Shell (`cmd role get-role-holders --user 0 android.app.role.HOME` returned `org.hzos.shell`, resolved HOME activity `org.hzos.shell/.ShellActivity`).

The following user-facing APK files are removed from the image, when present:

- `/system/system_ext/priv-app/LineageSetupWizard/LineageSetupWizard.apk`
- `/system/system_ext/priv-app/LineageParts/LineageParts.apk`
- `/system/system_ext/priv-app/TrebuchetQuickStep/TrebuchetQuickStep.apk`
- `/system/product/app/Aperture/Aperture.apk`
- `/system/product/app/ApertureLensLauncher/ApertureLensLauncher.apk`
- `/system/product/app/Jelly/Jelly.apk`
- `/system/product/app/Recorder/Recorder.apk`
- `/system/product/priv-app/Eleven/Eleven.apk`
- `/system/system_ext/priv-app/AudioFX/AudioFX.apk`

Only APK files are removed; their now-unused directory and oat cache entries may remain. `LineageSettingsProvider`, SystemUI, framework libraries, and other internal Lineage plumbing stay in place. Package-manager RRO overlays for removed apps (`org.lineageos.aperture.frameworksbaseoverlay`, `org.lineageos.lineageparts.auto_generated_rro_product__`) remain installed as overlays, not user apps.

All 51 v71 standalone sound files (7,599,976 bytes) are merged into `/system/product/media/audio/{alarms,notifications,ringtones,ui}/`. Matching GSI filenames are replaced by the v71 versions. The exact added/replaced paths are listed in the generated JSON report. (`/product/media/audio/ui` contains 24 files after the merge.)

No `bootanimation.zip` exists in the extracted v71 `product.img`, `system.img`, or `system_ext.img`; this was checked by enumerating their ext4 paths. `system_ext/bin/vr_bootanimation` is a binary, not an animation ZIP. The base GSI animation remains. During the parent’s v134 diagnostic boot, that boot image bind-mounts its own animation over `/product/media/bootanimation.zip`, so a product animation in the GSI would be hidden in that test anyway.

The four v71 jars are extracted from the v71 `system_ext.img` root `/framework/` and installed at `/system/system_ext/framework/`:

| Jar | Source size |
| --- | ---: |
| `com.oculus.os.platform.jar` | 952,169 bytes |
| `ocui.jar` | 16,633 bytes |
| `oculus-system-services.jar` | 8,205,952 bytes |
| `vros-framework.jar` | 462,375 bytes |

The build adds `/system/system_ext/etc/permissions/hzos-oculus-framework-libraries.xml` with the standard v71 shared-library registration for `com.oculus.os.platform`. All inserted files use mode `0644`, owner `root:root`, and the GSI’s `u:object_r:system_file:s0` SELinux label. The builder does not overlay v71 native libraries onto GSI `lib64`: VrShell’s native libraries are embedded in the APK (165 entries in the manifest), while stock system libraries belong to Oculus services/HALs and may conflict with the Android 14 runtime or stock vendor stack.

## Boot-image requirement: `ro.apex.updatable`

The base GSI is a TrebleDroid-patched LineageOS 21 build. Its `init` (`load_properties_from_file` in `/system/bin/init`) deliberately forces `ro.apex.updatable` to `"true"` for every property file (`new_value = "true"` when key is `ro.apex.updatable`, from the phh/TrebleDroid “Flattened apexes no longer exist” patch). Therefore `ro.apex.updatable=false` written into `/vendor/build.prop`, `/odm/etc/build.prop` or `/system/product/etc/build.prop` is ignored; at runtime the property is always `true` and init creates two mount namespaces (`SetupMountNamespaces`).

With the two namespaces:

- PID1 runs in the bootstrap namespace during `early-init`/rc parsing. The stock v134 diagnostic compat/helper bind-mounts the flattened APEXes (`/system/system_ext/apex/*`) there.
- At `late-fs`, init calls `enter_default_mount_ns` and switches to a separate default namespace that was cloned before those binds. `/apex` there has no `com.android.runtime`, `com.android.sdkext`, `com.android.vndk.v34` alias, etc. Real `apexd` only mounts the compressed `.capex` packages (21), so `perform_apex_config` fails at `linkerconfig`, `derive_sdk`/`derive_classpath` fail with `ENOENT`/`Service not found`, `load_exports` fails, and zygote aborts with `Check failed: !location.empty() BOOTCLASSPATH and DEX2OATBOOTCLASSPATH must not be empty`.

A temporary `/system/etc/init/hzos-classpath.rc` workaround (pre-defining the sdkext classpath services) does not help because the missing pieces are the APEX files themselves (`/apex/com.android.runtime/bin/linkerconfig`, `/apex/com.android.sdkext/bin/derive_*`). Both that rc and the inert `ro.apex.updatable=false` edit were removed from `image/build_hzos_gsi.py`.

`tools\device\build_diagnostic_gsi_boot.py` builds `hzos-diagnostic-v137-apexflat.img` offline from the v134 diagnostic boot image and keeps the kernel, DTBs, tracking/CIL assets and logger unchanged. It rebuilds two ramdisk binaries:

1. **`/init` (compat layer):** after staging `/dev/claude-apex-setup`, it saves `/system/bin/apexd` as `/dev/claude-real-apexd` and bind-mounts the static helper over `/system/bin/apexd`. init special-cases the path `/system/bin/apexd` (`Service::SetMountNamespace`) to run in PID1’s current mount namespace, so the `apexd` service started at `late-fs` (after `enter_default_mount_ns`) executes the helper in the **default** namespace.
2. **`/claude-apex-setup.elf` (apex helper):** the `apexd` helper run mounts `/apex` tmpfs and binds the flattened APEXes in the default namespace, then `exec`s `/dev/claude-real-apexd` so the real `apexd` registers the `apexservice` AIDL service and activates the `.capex` packages. To avoid a conflict with the real `apexd` (which otherwise logs `Could not rmdir /apex/...: Device or resource busy` and skips mounting, leaving PackageManager unable to scan APEX apps), the default-namespace run **skips flattened modules that also exist as `/system/apex/<name>.capex`**; the `--bootstrap` run still mounts all flattened APEXes for early bootstrap. The helper writes only the flattened-only modules into `/apex/apex-info-list.xml`.
3. **`claude-apexd-v114.rc`:** `apexd-snapshotde` points at `/dev/claude-real-apexd --snapshotde` and the `interface aidl apexservice` line is removed from the helper-backed `apexd` service.

Result in the default namespace: `/apex` contains flattened-only modules (`runtime`, `sdkext`, `vndk.v34` alias, `i18n`, `tzdata`, …) plus all 21 compressed packages mounted by real `apexd` (including `com.android.permission` with PermissionController). `perform_apex_config` parses APEX rc files, real `linkerconfig` succeeds, `derive_sdk`/`derive_classpath` write `/data/system/environ/classpath`, zygote starts with a full `BOOTCLASSPATH`, `apexd-snapshotde` sets `apexd.status=ready`, and the system boots.

The tested boot image (built with the same patch logic before it was moved into `tools\device\build_diagnostic_gsi_boot.py`) had SHA-256 `ad4ffbbfb2f56dfa0bd8a4919ccc3139bf5912954214359105e0cefac713dbb2`; the repository tool’s output passes `boot/bootimg.py verify`. Rebuild with:

```powershell
python -u -X utf8 tools\device\build_diagnostic_gsi_boot.py `
  --output artifacts\boot\hzos-diagnostic-v137-apexflat.img
```

## VrShell manifest/library test

`aapt2 dump xmltree` on the stock v71 `VrShell.apk` finds no `<uses-library>` entries. Registering `com.oculus.os.platform` in permissions XML alone is not enough: Android does not add a shared library to an app class loader unless the app requests it. With the stock manifest, launching VrShell still dies with `NoClassDefFoundError: Failed resolution of: Lcom/oculus/os/PreferencesManager;` (`ClassNotFoundException: com.oculus.os.PreferencesManager`).

`ui\v71-port\patch_vrshell_manifest.py` inserts `<uses-library android:name="com.oculus.os.platform" android:required="false" />` as the first child of `<application>` by editing the binary AXML (appending three strings to the UTF-16 string pool, moving the resource map/nodes, inserting the StartElement/EndElement chunks) and rewrites the APK without old signatures. Re-sign locally:

```powershell
python -u -X utf8 ui\v71-port\patch_vrshell_manifest.py
$bt = 'C:\Users\User\AppData\Local\Android\Sdk\build-tools\34.0.0'
& "$bt\zipalign.exe" -f 4 artifacts\v71-quick\work\VrShell-useslib-unsigned.apk artifacts\v71-quick\work\VrShell-useslib-aligned.apk
& "$bt\apksigner.bat" sign --ks ui\hzos-shell\build\debug.keystore --ks-key-alias androiddebugkey `
  --ks-pass pass:android --key-pass pass:android `
  --out artifacts\v71-quick\work\VrShell-useslib-resigned.apk artifacts\v71-quick\work\VrShell-useslib-aligned.apk
```

Result on the booted GSI (`artifacts\v71-quick\work\VrShell-useslib-resigned.apk`):

- `adb install -r -d` succeeds; `am start -n com.oculus.vrshell/.MainActivity` starts the process with no crash, `nativeloader` logs `Configuring clns-6 for other apk /system_ext/framework/com.oculus.os.platform.jar`, and `dumpsys activity activities` shows `com.oculus.vrshell/.MainActivity` resumed.
- The process then blocks in `BinderClient` retry loops: `Failed to connect to service PreferencesService scheduling retry` and `Failed to connect to service vrfocus scheduling retry`. HZOS Shell remains the visible frame; VrShell never draws because the Oculus OS binder services it depends on are not present in the GSI.
- Next blockers: providing the Oculus system services (`PreferencesService`, `vrfocus`, etc.), permissions and VR compositor/runtime behavior, or implementing compatible services in HorizonCompat and wiring the real v71 UI on top. Merely injecting the jars/manifest is not enough for the VR shell to draw.

## Build and verify

From `H:\HZOSV2` in PowerShell:

```powershell
python -u -X utf8 image\build_hzos_gsi.py
```

Optional inputs:

```powershell
python -u -X utf8 image\build_hzos_gsi.py `
  --base H:\Quest2Android\artifacts\quest2android-a14-gilla-v67.img `
  --extra-mib 64
```

The script verifies staged audio hashes, checks raw ext4 magic, finds an available v71 animation ZIP if one appears in a later extraction, stages jars/audio in WSL, performs all changes on a temporary image copy, runs filesystem checks, and writes the final size and SHA-256 to its JSON report.

```powershell
python -u -X utf8 tools\device\build_diagnostic_gsi_boot.py
python -u -X utf8 boot\bootimg.py verify artifacts\boot\hzos-diagnostic-v137-apexflat.img
```

## Parent-only GSI install/test

After confirming the headset is back on clean stock, install the GSI via one-shot DSU and boot it with the HZOS-patched diagnostic boot image:

```powershell
python -u -X utf8 tools\device\install_gsi.py `
  --image artifacts\gsi\hzos-gsi-test.img `
  --boot-image artifacts\boot\hzos-diagnostic-v137-apexflat.img
```

If the GSI is already installed in the DSU logical partition, re-enable one-shot DSU on stock (`gsi_tool enable -s` after Kugel root) and `fastboot boot artifacts\boot\hzos-diagnostic-v137-apexflat.img` without re-pushing the 2.6 GiB image.

After `sys.boot_completed=1`:

```powershell
adb shell pm path org.hzos.shell
adb shell cmd role get-role-holders --user 0 android.app.role.HOME
adb shell pm list packages | Select-String 'lineageos.setupwizard|lineageparts|trebuchet|aperture|eleven|jelly|recorder|audiofx'
adb shell ls /system/system_ext/framework
adb shell ls /product/media/audio/ui
adb shell dumpsys window | Select-String mCurrentFocus
```

## Device test results (2026-12-30)

- **Boot:** with `hzos-gsi-test2.img` + `hzos-diagnostic-v137-apexflat.img`, GSI reaches `sys.boot_completed=1` ~22 s after `fastboot boot`. Fingerprint stays `google/lineage_arm64_bvN/tdgsi_arm64_ab:14/UQ1A.240205.004/eng.crossg.20261220.101305:userdebug/test-keys`.
- **Services:** `zygote`, `zygote_secondary`, `surfaceflinger`, `servicemanager` running; `apexd.status=ready`; `derive_sdk`/`derive_classpath` oneshot stopped after running; `/data/system/environ/classpath` exists (3,667 bytes); PID1 `/apex` has 94 mounts (flattened-only + 21 compressed packages).
- **HZOS Shell:** `pm path org.hzos.shell` → `/system/system_ext/priv-app/HzosShell/HzosShell.apk`; HOME role holder `org.hzos.shell`; default HOME activity `org.hzos.shell/.ShellActivity`; `mCurrentFocus=Window{... org.hzos.shell/org.hzos.shell.ShellActivity}` after waking. Screenshot saved at `artifacts\device-tests\hzos-gsi-test2-boot.png` and `evidence\hzos-gsi-test2-boot.png`.
- **Removed apps:** no `lineagesetupwizard`, `lineageparts`, `trebuchet`, `aperture`, `eleven`, `jelly`, `recorder` or `audiofx` packages installed (only two RRO overlay package names remain).
- **Oculus assets:** all four jars at `/system/system_ext/framework/` (952,169 / 16,633 / 8,205,952 / 462,375 bytes), permission XML present (170 bytes); 24 files in `/product/media/audio/ui`.
- **VrShell:** stock manifest re-signed → `NoClassDefFoundError PreferencesManager`; manifest-patched (uses-library) re-signed → installs, launches, `MainActivity` resumed, no class error, class loader loads `/system_ext/framework/com.oculus.os.platform.jar`, then waits on missing `PreferencesService`/`vrfocus` binder services. Logcat evidence in `artifacts\device-tests\gsi-test2-boot-verify.txt` and the on-device logcat captured during the test.
- **No flash:** everything used one-shot DSU + temporary `fastboot boot`; rebooting returns to stock Meta Android 14.
