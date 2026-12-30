# Quest 2 v71 UI extraction

This workstream keeps the Quest 2 v71 UI source local and produces a provenance manifest for
the stock APKs, services, overlays, native libraries, sounds, icons, fonts, and environment
assets. Nothing in this process accesses a headset. Stock firmware and all extracted files stay
under ignored `artifacts/` paths and must not be committed or redistributed.

## Source and reproducible commands

The source is the Quest 2 (`hollywood`) v71 OTA, build `51203760112800150` (Android 12). The
verified archive is `artifacts/ota/q2_51203760112800150.zip` (1,078,863,990 bytes,
SHA-256 `157f6b99669d9e90ad8a14ba012d055a7d659c4c581119aba66c8d6b9334e82e`). The archive URL and
expected digest are recorded in `ota/catalog.json`. From `H:\HZOSV2`:

```powershell
python -u -X utf8 ota\fetch_ota.py --id v71-fallback --download
python -u -X utf8 ota\extract_ota.py H:\HZOSV2\artifacts\ota\q2_51203760112800150.zip `
  --partitions system system_ext product vendor odm
python -u -X utf8 ui\v71-port\extract_v71_ui.py `
  H:\HZOSV2\artifacts\ota\extracted\q2_51203760112800150 `
  --build 51203760112800150 --priority-only
python -u -X utf8 ui\v71-port\update_native_manifest.py `
  H:\HZOSV2\artifacts\v71-ui\51203760112800150\manifest.json
python -u -X utf8 ui\v71-port\list_ui_assets.py `
  H:\HZOSV2\artifacts\v71-ui\51203760112800150\manifest.json --packages
python -u -X utf8 ui\v71-port\list_ui_assets.py `
  H:\HZOSV2\artifacts\v71-ui\51203760112800150\manifest.json --category audio
```

The OTA extractor uses the local `H:\Quest2_Research\tools\payload-dumper-go.exe`. For a
current-stock comparison, use the catalog entry `current-stock`, extract the same partitions,
and pass `--build 52371960014100150` to the UI extractor. The staging script accepts unpacked
partition directories as well as raw ext4 images; it reuses the read-only `Source` and `Ext4Image`
reader from `vendor/meta/hollywood/extract-files.py` and the optional manifest decoder in
`ui/tools/ui_inventory.py`.

The extracted v71 images are under `artifacts/ota/extracted/q2_51203760112800150/`:

| Image | Bytes | SHA-256 |
| --- | ---: | --- |
| `odm.img` | 14,729,216 | `12d20af74c5c092cfcb803af7368ae944793248ecc5d6dbec02a0d6637bcf713` |
| `product.img` | 335,003,648 | `5b7788c127cec358ee4679efa68d5e8b2bd1f8d16b5915ebd3f01caf41e38ca9` |
| `system.img` | 970,379,264 | `47f7343bbd17e8f0f3f4afa97b0ffe3eeec2971884c902369ddea2412fdf4a51` |
| `system_ext.img` | 1,162,018,816 | `f7b8a212f180f28688f6a16dc3dd7529a66e71d4dfd38e382d69aea4aca9cb21` |
| `vendor.img` | 259,047,424 | `5e161f0bb0d560810164b7afc24fff018c976d1561c65698975c146978cb0e72` |

`extract_v71_ui.py` stages into `artifacts/v71-ui/<build>/files/<partition>/<source path>` and
writes `manifest.json`. Each record includes component, package when decoded, source partition,
source path (including the APK member for extracted resources), staged path, byte size, SHA-256,
and category. APK files are preserved whole. Relevant APK resource drawables and mipmaps,
embedded audio, embedded native libraries, and environment/model files are also unpacked to
individual mapped paths under `files/_apk_members/<apk-path>.members/` for convenient inspection.
The script follows ELF `DT_NEEDED` names to
matching stock libraries where possible and records unresolved dependencies. Runtime `dlopen`
names that are not in ELF dependency tables still need manual review.

The current artifact uses `--priority-only` for the Quest/VR UI plus `system_ext` and `product`
apps and overlays. Omitting that option stages all APK candidates. The dependency updater is safe
to rerun against an existing manifest.

## Extracted v71 inventory

The complete machine-readable inventory is
`artifacts/v71-ui/51203760112800150/manifest.json`. It is the exact source of truth for paths,
package names, sizes, hashes, APK permissions/activities, overlay targets, and the full file list.
Run `list_ui_assets.py --packages`, `--category audio`, `--category icon_drawable`, or
`--category native_library` to inspect it without rescanning ext4.

The current `priority-only` manifest has 95 candidates, 71 staged APK/overlay APKs, and 24 omitted
base Android/service apps (their exact paths are in `coverage.omitted_apk_paths`). It contains
7,588 staged files totaling 1,224,988,967 bytes. Counts by category are: 69 whole APKs, 2
overlays, 929 APK-contained native libraries, 266 partition native libraries, 51 standalone
audio files, 96 audio files inside APKs, 215 fonts, 5,944 icon/drawable resources, and 16
environment/model assets. The decoded package manifest and exact partition path are recorded per
APK; an APK whose binary manifest cannot be decoded still remains staged with a warning-style
`binary_unparsed` parse method in its manifest entry.

High-value v71 APKs in the manifest include:

| Package | Source path | Target SDK |
| --- | --- | ---: |
| `com.oculus.vrshell` | `system_ext/priv-app/VrShell/VrShell.apk` | 29 |
| `com.oculus.shellenv` | `system_ext/priv-app/ShellEnv/ShellEnv.apk` | 29 |
| `com.oculus.os.vrlockscreen` | `system_ext/priv-app/VrLockscreen/VrLockscreen.apk` | 32 |
| `com.oculus.systemdriver` | `system/priv-app/VrDriver/VrDriver.apk` | 24 |
| `com.oculus.guardian` | `system_ext/priv-app/Guardian/Guardian.apk` | 23 |
| `com.oculus.horizon` | `system_ext/app/Horizon/Horizon.apk` | 23 |
| `com.oculus.metacam` | `system_ext/app/Metacam/Metacam.apk` | 28 |
| `com.meta.systemui` | `system_ext/priv-app/MetaSystemUI/MetaSystemUI.apk` | 32 |
| `com.android.settings` | `system_ext/priv-app/Settings/Settings.apk` | 32 |
| `com.oculus.panelapp.settings` | `system_ext/priv-app/SettingsPanelApp/SettingsPanelApp.apk` | 32 |
| `com.oculus.panelapp.library` | `system_ext/priv-app/LibraryPanelApp/LibraryPanelApp.apk` | 32 |

The staged `VrShell.apk` is 88,075,774 bytes, has package `com.oculus.vrshell`, and declares
min/target SDK 29/29. `VrDriver.apk` is the package `com.oculus.systemdriver` (27,542,274 bytes),
which explains why matching only a directory named `SystemDriver` would miss it. There is no
standalone APK with package `com.oculus.vrguardianservice`, `com.oculus.vrruntimeservice`,
`horizon.platform.providers`, or `trackingfidelityservice` in this five-partition scan. The
related Guardian package and VR runtime native libraries are staged; the absent package names may
represent different packaging or services and should not be assumed present as installable APKs.
No selected package has more than one APK path in the image, and no matching `.odex`, `.vdex`,
`.art`, or `.dm` sidecars were staged.

All recognized audio extensions are staged from all five partitions, including Android media
directories, boot/system locations, and sound files found in selected system APKs. Standalone
audio includes 9 alarms, 10 notifications, 12 ringtones, and 20 UI sounds. The UI group includes
`KeypressStandard.ogg`, `KeypressDelete.ogg`, `KeypressSpacebar.ogg`, `KeypressReturn.ogg`,
`KeypressInvalid.ogg`, `camera_click.ogg`, `Lock.ogg`, `Unlock.ogg`, and charging/dock sounds.
APK-contained audio adds 96 mapped files. The main resource families are under
`files/product/media/audio/{alarms,notifications,ringtones,ui}/` and
`files/_apk_members/`. Fonts and image/drawable resources are likewise mapped; the two passive
tracking `model_hta.bin` files are under `files/system/etc/passivetracking/runtime/`.
APK-internal icons and vectors are preserved as resource files; APKs themselves remain available
for resources that are compiled or stored in proprietary formats.

## v71 versus current stock

Quest 2 v71 is Android 12 (`SQ3A.220605.009.A1`); the recorded current-stock build
`52371960014100150` is Horizon OS 2.10.0 on Android 14. The current-stock OTA is downloaded at
`artifacts/ota/q2_52371960014100150.zip` (1,101,526,960 bytes) and verified against catalog SHA-256
`72b068e3c24651047b19eb92d6287632ded74813655accddab7e3e519b17b6d3`, but its partition images
and UI manifest have not been extracted. No v2.10 feature comparison is claimed. When time
permits, extract the same five partitions and compare package sets, paths, and SHA-256 values
with `compare_ui_manifests.py`. Do not infer a user-facing feature from a package name alone:
verify package resources and behavior. The v71 inventory is the historical UI reference; the
v2.10 inventory is the stronger source for current vendor/service compatibility.

## Running stock APKs on the Android 14 GSI

Treat running Meta APKs as an integration experiment, not as a drop-in launcher replacement.
The most likely blockers are:

- **Framework/API drift:** v71 APKs target the Android 12 framework and may call hidden or Meta
  private APIs that are absent or changed on the Android 14 GSI.
- **Privileged and signature permissions:** privileged placement alone does not grant signature
  permissions. Meta-signed packages may require Meta platform certificates, shared UIDs,
  permission allowlists, framework services, and system-server registrations unavailable to HZOS.
- **JNI and native service dependencies:** the shell and VR services can depend on stock JNI
  libraries, VrApi/IDA or other private runtime libraries, binder services, HALs, and compositor
  behavior. A library being present does not establish ABI or service compatibility.
- **VR surface/compositor integration:** an ordinary Android activity cannot replace the stock
  VR shell without the compatible runtime, system driver, guardian, tracking, and compositor.
- **OAT/VDEX:** stock optimized code belongs to its Android 12 build. Do not copy its odex/vdex
  files into Android 14; let the target platform dexopt the APK or omit optimized caches.
- **Splits and overlays:** install the complete APK set for a package where splits exist. Resource
  overlays need matching target resource IDs, overlay policy, and platform signing/configuration.

Recommended direction: use the manifest and APKs to map the real v71 behavior, then bring the
user-facing home/panel experience into the clean-room HZOS Shell while keeping hardware/runtime,
Guardian, account, camera, and lockscreen integration behind HorizonCompat and Android platform
services. Port resources only when they are legally usable locally and their source mapping is
preserved. Attempt stock APK execution only after checking its manifest, native dependencies,
service registrations, permission owner, and split set.

## Local asset use and next GSI checks

The OTA archive is community-hosted and Meta firmware, apps, sounds, icons, fonts, and derived
resources remain proprietary. Keep them for authorized local research, preserve provenance, and
do not upload, publish, commit, or put them in a distributable HZOS image without separate rights
to do so. The inventory JSON is local build metadata; it does not make the referenced assets
redistributable.

The extraction workstream itself did no APK install, adb, or device interaction. The parent later
ran a GSI smoke test on 2026-12-30 with `VrShell.apk` (`com.oculus.vrshell`, 88,075,774 bytes):

- Raw OTA-extracted APK install failed: `INSTALL_PARSE_FAILED_NO_CERTIFICATES` — `META-INF/IMPORTED.SF`
  claims APK Signature Scheme v2, but the v2 signing block is absent/stripped in the OTA image.
- Re-signing a copy locally (zip rewrite without old `META-INF/*.SF|RSA|MF`, `zipalign -f 4`, then
  `apksigner sign` with the HZOS debug key) installed successfully as a regular user app on the
  Android 14 GSI (`adb install -r -d` -> Success).
- Launching `com.oculus.vrshell/.MainActivity` or
  `com.oculus.panelapp.shellhomeux.ShellHomeUXActivity` crashed immediately with
  `NoClassDefFoundError: Failed resolution of: Lcom/oculus/os/PreferencesManager;` at
  `com.oculus.vrshell.ShellApplication.<init>`. The APK was uninstalled afterwards; HZOS Shell
  stayed foreground/default home and the crash caused no boot loop.
- Stock `system_ext/framework/` provides `com.oculus.os.platform.jar`, `ocui.jar`,
  `oculus-system-services.jar`, and `vros-framework.jar`; the Oculus OS classes and their
  system-server/service plumbing must be integrated into the HZOS system image (system_ext
  boot jars/classpath, permissions, services, compositor/runtime), not merely side-loaded. A
  successful install alone would not establish VR initialization or compositor operation.
- Test logs/screenshots are in ignored `artifacts/device-tests/` (`vrshell-v71-attempt-*.png`,
  `tracking-cli-*.txt`).

For a local GSI smoke check, a parent can copy one sound and one image to a temporary location
and inspect playback/rendering separately from APK execution, using exact paths from
`manifest.json`:

```powershell
adb push H:\HZOSV2\artifacts\v71-ui\51203760112800150\files\product\media\audio\ui\<sound-file> `
  /data/local/tmp/hzos-v71/
adb push H:\HZOSV2\artifacts\v71-ui\51203760112800150\files\<partition>\<path-to-icon> `
  /data/local/tmp/hzos-v71/
```

To check Package Manager acceptance separately, the staged APK path is
`H:\HZOSV2\artifacts\v71-ui\51203760112800150\files\system_ext\priv-app\VrShell\VrShell.apk`;
an optional test command is `adb install -r <that APK path>`. This is a basic user-install test,
not a system-image integration, and is expected to be insufficient for privileged permissions or
VR services.

For UI work, a parent can reference selected local assets from an HZOS Shell development build
without changing the extraction provenance; do not add the stock APKs or assets to tracked or
redistributable output. A stock `adb install` attempt should come only after package permissions,
dependencies, splits, and conflicts have been reviewed; a successful install would not prove
that the app can initialize a VR session.

No adb, fastboot, USB, Kugel, install, or device interaction was used for this extraction.

## Offline validation and open blockers

Synthetic checks cover component matching, audio/icon/model classification, APK-member path
safety, and output-root safety:

```powershell
python -u -X utf8 ui\v71-port\test_extract_v71_ui.py
```

Open engineering work after inventory is to review every app's exact signature permissions and
native load behavior, resolve framework/service APIs, identify complete runtime/compositor
prerequisites, validate overlay resource compatibility, and decide which behavior can be
reimplemented clean-room in the shell. No headset validation has been performed.
