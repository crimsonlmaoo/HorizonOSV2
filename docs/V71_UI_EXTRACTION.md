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
  --build 51203760112800150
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

`extract_v71_ui.py` stages into `artifacts/v71-ui/<build>/files/<partition>/<source path>` and
writes `manifest.json`. Each record includes component, package when decoded, source partition,
source path (including the APK member for extracted resources), staged path, byte size, SHA-256,
and category. APK files are preserved whole. Relevant APK resource drawables and mipmaps,
embedded audio, embedded native libraries, and environment/model files are also unpacked to
individual mapped paths under `files/_apk_members/<apk-path>.members/` for convenient inspection.
The script follows ELF `DT_NEEDED` names to
matching stock libraries where possible and records unresolved dependencies. Runtime `dlopen`
names that are not in ELF dependency tables still need manual review.

## Extracted v71 inventory

The complete machine-readable inventory is
`artifacts/v71-ui/51203760112800150/manifest.json`. It is the exact source of truth for paths,
package names, sizes, hashes, APK permissions/activities, overlay targets, and the full file list.
Run `list_ui_assets.py --packages`, `--category audio`, `--category icon_drawable`, or
`--category native_library` to inspect it without rescanning ext4.

The APK selection includes every APK under `priv-app`, every overlay APK, and app APKs whose
paths identify Quest/Horizon, VR services, lockscreen, camera, SystemUI, Settings, launcher,
tracking, providers, or keyboard components. This captures the named handoff components when
they are present in the image, including `com.oculus.vrshell`, `com.oculus.vrguardianservice`,
`com.oculus.os.vrlockscreen`, `com.oculus.metacam`, `com.oculus.horizon`,
`com.oculus.systemdriver`, `com.oculus.vrruntimeservice`, `horizon.platform.providers`, and
`trackingfidelityservice`. The decoded package manifest and exact partition path are recorded per
APK; an APK whose binary manifest cannot be decoded still remains staged with a warning-style
`binary_unparsed` parse method in its manifest entry.

All recognized audio extensions are staged from all five partitions, including Android media
directories, boot/system locations, and sound files found in selected system APKs. This includes
common ringtones, alarms, notifications, touch/UI and keyboard sounds. The stock APKs retain any
additional packed audio not matched by an extension. Standalone font files, boot animations,
image/drawable resources, and environment/model files are included by path and extension rules.
APK-internal icons and vectors are preserved as resource files; APKs themselves remain available
for resources that are compiled or stored in proprietary formats.

## v71 versus current stock

Quest 2 v71 is Android 12 (`SQ3A.220605.009.A1`); the recorded current-stock build
`52371960014100150` is Horizon OS 2.10.0 on Android 14. Once both outputs exist, compare package
sets, paths, and SHA-256 values from their manifests. Do not infer a user-facing feature from a
package name alone: verify the package resources and behavior before calling it a v2.10 feature.
The v71 inventory is the historical UI reference; the v2.10 inventory is the stronger source for
current vendor/service compatibility.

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

After the parent explicitly authorizes GSI device testing, useful first checks are to copy one
sound and one image to a temporary location and inspect playback/rendering separately from APK
execution. For example, using exact paths from `manifest.json`:

```powershell
adb push H:\HZOSV2\artifacts\v71-ui\51203760112800150\files\product\media\audio\ui\<sound-file> `
  /data/local/tmp/hzos-v71/
adb push H:\HZOSV2\artifacts\v71-ui\51203760112800150\files\<partition>\<path-to-icon> `
  /data/local/tmp/hzos-v71/
```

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
