# HZOS Shell

`org.hzos.shell` is a clean-room Android home activity scaffold for an AOSP-based VR image.
It uses only Android framework APIs and has no external Maven dependencies.

The app provides immersive full-screen home UI, a procedurally drawn dark environment, a
launcher-intent grid, a clock and battery indicator, quick links to AOSP Settings, and a local
WebView placeholder for future 2D app surfaces. It does not call Meta private APIs or bundle
stock UI assets. Quick settings links open ordinary Android Settings activities; real headset
toggles and compositor-backed floating panels require system image integration and a VR runtime.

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

The output is a locally signed debug APK. It is not a release signing configuration and has not
been installed on a device.

## AOSP/LineageOS (Soong) integration

`Android.bp` defines the `HzosShell` `android_app` module (system_ext, platform certificate,
minSdk 29). `device/meta/hollywood/hzos.mk` adds it to `PRODUCT_PACKAGES` automatically when the
file is present in the `hzos/ui/hzos-shell` checkout, so it is included in `hzos_hollywood` and
`hzos_hollywood_dsu` builds. Trebuchet remains installed for Recents until HZOS Shell is made the
default home in the product configuration.
