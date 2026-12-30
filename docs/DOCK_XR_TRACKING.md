# XR access from the v71 dock and Library

## Changes

The hosted Library's local PackageManager provider now queries three launch surfaces: Android
`CATEGORY_LAUNCHER`, Quest's `com.oculus.intent.category.VR`, and `com.oculus.vrshell.SHELL_MAIN`.
The Quest VR query makes OpenXR apps such as `com.hzos.flatxr` eligible for the v71 Applications list
even when their activity does not declare an Android launcher category. HZOS sample apps and HZOS
Windows remain included through their launcher activities or `SHELL_MAIN` services. Unknown Sources
continues to use v71's PackageManager scan.

HZOS Shell adds a small **HZOS XR** shortcut centered just above the visible v71 dock crop. It is
shown in both eye panes only while the real Anytime dock is visible. Its position follows the dock's
reported crop and keeps an 8 dp gap, so it does not cover the v71 bar or its data-dependent pinned
app slots. The shortcut submits the same component-shaped `launch` request that a v71 tile sends.
Shell's existing app launch path opens `com.hzos.flatxr/.FlatXrActivity` and adds the boolean
`world=true` extra for Flat XR launches from either the dock or Library.

The SystemUX source and patch set did not need changes. The dynamic app slots depend on v71 pinning
data and external providers, so the fixed HZOS shortcut lives in Shell beside the dock surface.
There is no Shell-readable tracking-state signal to display offline. The XR shortcut launches the
world-locked Flat XR test client; it does not report tracker readiness.

## Build and offline results

Run from `H:\HZOSV2`:

```powershell
python -u -X utf8 ui\hzos-panel-host\build.py --target library
python -u -X utf8 ui\hzos-shell\build.py
python -u -X utf8 -m unittest discover -s ui\hzos-panel-host\tests -p "test_*.py" -v
python -u -X utf8 -m unittest discover -s ui\hzos-shell\tests -p "test_*.py" -v
python -u -X utf8 hzos.py validate
```

The panel-host manifest at `artifacts\hzos-panel-host\build-manifest.json` records the pinned
Library source, changed entries, and output SHA-256.

| APK | SHA-256 |
| --- | --- |
| `ui\hzos-shell\build\hzos-shell-debug.apk` | `9eac40cabfd9d67254a20378150ffc97ca9dcf83918bf5486bcaba221bf7d8cb` |
| `artifacts\hzos-panel-host\LibraryPanelApp-v71-hosted.apk` | `0b4737c8470fc537ae8be8b21d7c3cc4f88d0b8858592b1f5a6832c313746a69` |
| Reused `artifacts\hzos-anytime\SystemUX-v71-hosted.apk` | `ca7b55d05c65d6e2aa02326df196ac0cb303923584cf2f51fef07ed84dcf7a9a` |

Offline verification passed: Shell tests (3), panel-host tests (10), and `hzos.py validate`
(all 11 test directories).

## Parent headset test

The parent can run this after the offline builds. No USB or headset command was run by this task.
The Shell APK must be installed first so it owns `org.hzos.permission.HOST_V71_PANEL`; then install
the hosted panels and SystemUX with the same local debug key. The HZOS app packages are already
expected on the headset.

```powershell
adb root
adb shell setprop persist.oculus.guardian_disable 1
adb shell cmd uimode night yes
adb shell pm disable-user --user 0 com.oculus.vrshell

adb install -r -d --no-incremental ui\hzos-shell\build\hzos-shell-debug.apk
adb install -r -d -g --no-incremental artifacts\hzos-panel-host\LibraryPanelApp-v71-hosted.apk
adb install -r -d -g --no-incremental artifacts\hzos-panel-host\SettingsPanelApp-v71-hosted.apk
adb install -r -d -g --no-incremental artifacts\hzos-anytime\SystemUX-v71-hosted.apk

adb shell pm path com.hzos.flatxr
adb shell pm path org.hzos.windows
adb logcat -c
adb shell am force-stop com.oculus.panelapp.library
adb shell am force-stop com.oculus.systemux
adb shell am start -n org.hzos.shell/.ShellActivity
adb logcat -s HzosShell HzosPanel PanelAppClient ShellMessageHelper CppPanelService LibraryAppsOrchestrator LibraryFetcher AndroidRuntime
```

Check the following in order:

1. The real v71 Library and Navigator dock render in both eye panes. The **HZOS XR** shortcut sits
   just above the dock, centered in the empty space between the side controls.
2. Open **Applications** and confirm **HZOS Flat XR**, **HZOS Windows**, and the installed HZOS
   sample apps appear. Open **Unknown Sources** and confirm the sideloaded HZOS entries remain.
3. Tap **HZOS Flat XR** in Applications. It should start `com.hzos.flatxr/.FlatXrActivity` with the
   world-locked test card. The same route should work by tapping **HZOS XR** above the dock.
   `HzosShell` should log `launching HZOS Flat XR with world=true` for either entry.
4. Tap the v71 Library and Browser dock tiles to check their original launch routing still reaches
   Shell. If a destination app is absent, the existing Shell availability notice is expected.
5. Confirm there are no panel-service failures in `HzosPanel`, `PanelAppClient`,
   `ShellMessageHelper`, `CppPanelService`, or `AndroidRuntime` logs.

To inspect the foreground Activity after a launch:

```powershell
adb shell dumpsys activity activities | findstr /i "com.hzos.flatxr"
```

## Tracking and remaining device checks

The world-locked card launch is wired, but the current MemoryBroker permission failure for
non-runtime apps can still prevent Flat XR from mapping the runtime head-tracker region. That can
leave `xrLocateSpace` flags at `0x0` even when the app and dock launch work. The parent should record
the visual launch separately from 6DoF pose validation and continue using the existing XR bring-up
logs for the MemoryBroker permission error. Hand-tracking state and a Settings shortcut are not
surfaced by this change because their runtime behavior could not be verified offline.
