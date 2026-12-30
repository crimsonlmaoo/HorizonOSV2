# HZOS Shell

`org.hzos.shell` is the home app of the HZOS image. It shows the real v71 Library panel, Settings and Quick settings once
per eye, with the genuine v71 AnytimeUI Navigator dock as a persistent bottom bar. It uses Android framework APIs only.

The panels are separate v71 APKs, built by [`ui/hzos-panel-host`](../hzos-panel-host). Without them HZOS Shell shows a
recovery card and a list of Android apps. See [docs/V71_SHELL_HOST.md](../../docs/V71_SHELL_HOST.md) for how hosting works,
the test steps and what has been verified.

| Class | Role |
|---|---|
| `ShellActivity` | Layout per eye, panel switching, routes, recovery |
| `PanelSession` | Hosts one panel service: binding, surface, frame loop, timeouts |
| `PanelWire` | The panel's text protocol; no Android classes, tested on the PC |
| `V71Panel` | Known panels and `systemux://` routes |
| `PanelView`, `PanelKeyboard` | Panel pixels and pointer, text input |
| `DockGeometry` | Bottom placement and pointer mapping for Anytime's cropped layer |
| `EnvironmentView`, `UiSounds` | v71 skybox and sounds |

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

The output is a locally signed debug APK, not a release build. The panel APKs must be signed with the same key.

The build adds one skybox and three sounds from `artifacts/v71-ui/51203760112800150/`. It stops if that extraction, or the
one named by `HZOS_V71_UI_ROOT`, is not v71. Without an extraction the backdrop is plain and the interface silent.

## AOSP/LineageOS (Soong) integration

`Android.bp` defines the `HzosShell` `android_app` module (system_ext, platform certificate,
minSdk 29). `device/meta/hollywood/hzos.mk` adds it to `PRODUCT_PACKAGES` automatically when the
file is present in the `hzos/ui/hzos-shell` checkout, so it is included in `hzos_hollywood` and
`hzos_hollywood_dsu` builds. Trebuchet remains installed for Recents until HZOS Shell is made the
default home in the product configuration.
