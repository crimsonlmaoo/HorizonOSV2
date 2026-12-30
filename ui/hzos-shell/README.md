# HZOS Shell

`org.hzos.shell` is a clean-room Android home activity scaffold for an AOSP-based VR image.
It uses only Android framework APIs and has no external Maven dependencies.

The app provides immersive full-screen home UI, a procedurally drawn dark environment, a
launcher-intent grid, a clock and battery indicator, quick links to AOSP Settings, and a local
WebView placeholder for future 2D app surfaces. It does not call Meta private APIs. When the
local v71 extraction is available, the SDK-only build stages selected v71 launcher/category icons
and UI sounds into the ignored build directory and packages them in the debug APK. Without the
extraction, the shell uses the installed apps' own icons and plays no UI sounds. Quick settings
links open ordinary Android Settings activities; real headset toggles and compositor-backed
floating panels require system image integration and a VR runtime.

## Build on Windows

Requirements: JDK 17 or newer, Android SDK platform 35, and Android build-tools 34 or newer.
The script uses `ANDROID_SDK_ROOT` / `ANDROID_HOME` when set, otherwise it checks the standard
per-user Windows SDK location.

```powershell
python -u -X utf8 ui\hzos-shell\build.py
```

The debug APK and local debug keystore are written under the ignored `ui/hzos-shell/build/`
directory. To choose an SDK path:

```powershell
$env:ANDROID_SDK_ROOT = 'C:\Android\Sdk'
python -u -X utf8 ui\hzos-shell\build.py
```

The output is a locally signed debug APK. It is not a release signing configuration. It has been
installed on the authorized headset (GSI via one-shot DSU) and verified there; see the device-test
log in `docs/WORKSTREAMS.md`.

By default, asset staging reads `artifacts/v71-ui/51203760112800150/manifest.json` and its
`files/` tree. Set `HZOS_V71_UI_ROOT` to another extracted v71 UI build directory containing
those two entries to use a different local extraction. The selected files are copied under
`ui/hzos-shell/build/generated-res/` only while building; they are ignored by git and are never
added to the source resources. Missing individual files are skipped independently.

The staged artwork maps the app grid's Calendar, Clock, Messaging, Phone, and Settings
labels to v71 framework or Settings drawables, and uses the v71 VrShell Meta glyph in the header.
The v71 framework glyphs are grayscale+alpha masks, so the shell tints them light before drawing
them; Contacts keeps the installed package icon because v71's `ic_contact_picture` is an opaque
grayscale placeholder. If a mapped resource is not present, the grid falls back to the icon
returned by Android's package manager. `Effect_Tick.ogg`, `KeypressStandard.ogg`, `KeypressDelete.ogg`, and
`KeypressReturn.ogg` provide low-volume focus, click, back, and panel-open feedback through
`SoundPool`. System-muted audio and missing sound resources stay silent; sample loading or
playback failures do not interrupt the UI.

## AOSP/LineageOS (Soong) integration

`Android.bp` defines the `HzosShell` `android_app` module (system_ext, platform certificate,
minSdk 29). `device/meta/hollywood/hzos.mk` adds it to `PRODUCT_PACKAGES` automatically when the
file is present in the `hzos/ui/hzos-shell` checkout, so it is included in `hzos_hollywood` and
`hzos_hollywood_dsu` builds. Trebuchet remains installed for Recents until HZOS Shell is made the
default home in the product configuration.
