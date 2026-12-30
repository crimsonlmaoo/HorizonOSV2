# Hosting the v71 Anytime / Navigator dock

**Status: the host binds the real service. Two GSI startup blockers have been found and patched offline: the missing `SpatialMediaManager` in optional NUX setup, and a privileged media-session listener registration. The current APK needs another headset retest.** Source is pinned to v71 Quest 2 OTA `51203760112800150`.

The supplied clean-room remake was used as a layout reference only. No code or assets from it were copied. Its reported 64 px dock height, 48 px profile control, 134×40 status capsule and 40 px app tiles agree with the v71 resource table's 40 dp app tile and 28 dp battery icon. Installed apps and pinned games are data-dependent, so the screenshot's exact shortcuts cannot be guaranteed on an unconfigured account.

## Builds

| APK | Package | Source / output SHA-256 |
| --- | --- | --- |
| `SystemUX-v71-hosted.apk` | `com.oculus.systemux` | source `0ace71fd132366b140f006fd5a6d6839d8432be58283da5d945da93770ded7bf`; output `ca7b55d05c65d6e2aa02326df196ac0cb303923584cf2f51fef07ed84dcf7a9a` |
| `HzosAnytimeHost.apk` | `org.hzos.anytime.host` | output `5031dd16649afc29adffcc6439014868dfffb9d26b6bd068fd40490b70300533` |

Both are signed with `ui/hzos-shell/build/debug.keystore`, alias `androiddebugkey`. The hosted SystemUX archive changes only `AndroidManifest.xml` and `classes2.dex`; 1,334 other non-signature entries were byte-identical. Build details and hashes are in ignored `artifacts/hzos-anytime/build-manifest.json`.

## Panel entry point and layer definition

`AndroidManifest.xml` declares the exported service `com.oculus.panelapp.anytimeui.AnytimeUIPanelService` in process `:SystemUX`. It has the `com.oculus.vrshell.SHELL_MAIN`, `com.oculus.assistant.ACTION_UI_CONTROL_SERVICE` and `com.oculus.assistant.UI_LIFECYCLE_EVENT` actions, plus layered, drag-move and application-drag support metadata. Its `layer_definition` is resource `@0x7f030004`, `array/anytime_ui_layers`.

| Layer name | Resource flags | Meaning for this host |
| --- | --- | --- |
| `#main` | none | Visible dock surface; displayed by the test host |
| `debugToolsLayer` | none | Extra surface provided, not shown by the preview |
| `dropTargetLayer` | none | Extra surface for drag target feedback |
| `toast` | `InhibitCapture`, `RemoveCaptureProxy` | Toast layer; extra surface provided |
| `draggable` | `ZeroCopyTW` | Drag preview; extra surface provided |
| `backgroundControlsLayer` | none | Extra surface provided |

The resource arrays name layers and flags; they contain **no numeric width or height**. `HzosAnytimeHost` currently supplies the standard v71 panel `1024×640 dp` main surface and quarter-resolution buffers for the five auxiliary layers. This is a provisional host allocation, not a size recovered from `layer_definition`. The device log's `configure` and `layerResize` records should be used to tune it if the native panel asks for different bounds.

## Protocol and static analysis

The protocol is the same v71 panel protocol used by HZOS Shell:

1. Bind explicitly to `com.oculus.systemux/.panelapp.anytimeui.AnytimeUIPanelService` with action `com.oculus.vrshell.SHELL_MAIN`. Android returns a `Messenger`.
2. Send `what=2` with `panelSurface`, `panelSurface:<layer>` for auxiliary layers, `panelServicePFD` containing one end of an AF_UNIX stream socketpair, and `panelBundle` containing `_oc_shell_render_scale`.
3. Read NUL-terminated UTF-8 messages. Wait for `configure 3 ...`, then send `layeredInput #main U V BUTTONS FLAGS SX SY T` every frame. Each input batch must be drained through `nop`, `swap` or `quitAndHide`.
4. The panel reports `layerVisibility #main 1` when ready. It can send `launch {JSON}`, `audio`, layer and keyboard messages. The test host logs commands and attempts ordinary Android component launches; `systemux://` routes need the HZOS Shell router and may not open from the standalone preview.

Evidence from the pinned APK's DEX and resources:

- `AnytimeUIPanelService.onCreate()` loads `libvrshellanytimeui` and calls the inherited v71 `PanelService.onCreate()`.
- `AnytimeUIPanelApp` owns the v71 `BarView`, `BarViewModel` and dynamic-app view model. This is the real Navigator/Anytime dock renderer, not the theater control strip. Static evidence confirms the genuine bar UI is present; it cannot prove the panel will finish rendering when external providers are missing. People/presence state and exact pinned game tiles depend on live/account/local app data described below.
- The first device run bound the service, then crashed at `NuxAuiToast.<init>` because `Context.getSystemService(SpatialMediaManager.class)` returned null on the GSI and Kotlin's `checkNotNull` threw. The patch replaces that three-code-unit check with `if-nez v1, +0x14` and a `nop`: when the service exists, the stock constructor continues; when absent, it jumps to the existing return before optional NUX toast setup. A regression test checks the pinned instructions and branch target.
- The next device run passed the NUX constructor, then raised `SecurityException: Missing permission to control media` from `MediaSessionManager.addOnActiveSessionsChangedListener` in `MediaNotificationManager.<init>`. A debug-signed data app cannot hold the required media-control permission. The patch replaces the single three-unit registration call with nops and also skips the paired `removeOnActiveSessionsChangedListener` in `AnytimeUIPanelApp.destroy`, since nothing was registered. `MediaNotificationManager`, its callback object and both LiveData fields are still created; the active-media list receives no callbacks, so media-session-dependent callbar controls are unavailable. Notification-data processing remains registered.
- The service inherits the standard `PanelService` Messenger/socket implementation. Its native panel app creates the Android UI; the host supplies surfaces, lifecycle and input.
- The inherited caller check lives in `ShellMessageHelper.sendMessageAtTime()`. It checks the Binder caller's packages and Meta signing certificate. The hosted copy changes the check at DEX code-unit `0x35` to jump to the normal `Handler.sendMessageAtTime` path at `0x19e`.
- That message handler is shared by 14 direct `PanelService` subclasses in SystemUX. The manifest patch therefore applies `org.hzos.permission.HOST_V71_PANEL` to all 14 matching services, not only AnytimeUI. This keeps the verifier bypass behind the signature permission HZOS Shell owns. Other APK entries and DEX methods are left intact.
- The source manifest marks `libossdk.oculus.so` and `libripcclient.oculus.so` required. The hosted copy sets `uses-native-library required=false` and adds optional `uses-library com.oculus.os.platform`, using the same compatibility pattern as the existing panel host. `libvrshellanytimeui.so` remains the original APK entry.
- `AnytimeUIPanelApp.actionNavigate()` delegates to `LibraryRedirectUtil.maybeInterceptActionNavigate()` and then the base panel app, which returns a host `launch` command. Route strings in this DEX include `systemux://library`, `systemux://store`, `systemux://browser`, `systemux://cameraroll`, `systemux://settings`, `systemux://aui-people`, `systemux://aui-social` and `systemux://friends`. The app/game tiles use dynamic component or URI data.

### Services and account/network dependence

The service's `onCreate()` has no direct `vrdevice` or `SettingsProxy` call. A scan of `classes2.dex` finds no `vrdevice` or `SettingsProxy` strings. It does find `VrFocusManager`, `PreferencesManager`, `DeviceConfigClient`, `NotificationDataSetService`, `NavigatorItemPinningService`, `AccountTokenProvider` and GraphQL classes. The shell's existing PreferencesService/vrfocus therefore remain relevant, and the native library could still use platform services that are not visible in DEX.

The `AnytimeUIPanelApp` constructor starts additional work:

- It connects `NotificationDataSetService`, whose provider connections bind action `com.oculus.vrshell.notifications.aidl.V2PROVIDER`. If no provider is present, the app's provider connection can remain unready; static inspection does not establish whether every notification view handles that state cleanly. The standalone host should be checked for service errors and dock rendering with the headset's notification services absent.
- It registers an OVR auth-token callback and builds account-backed People/GraphQL paths. People/presence badges and live-query content can be empty or unavailable without an account or network.
- It constructs the MetaCam client and asks `CaptureServiceConnectionHandler` to wait for connection. It also starts `com.oculus.horizon/com.oculus.horizon.service_media.OVRMediaService` with `message_type=com.oculus.horizon.GET_CAPTURE_STATE_ACTION`. This capture integration may fail or stay idle if Horizon's media service is absent; no stub is included.
- It initializes dynamic app data and pinning. App icons and game tiles depend on installed packages and persisted pin state.

The APK contains the pinning service and notification client code, but some providers are external Meta services. Static analysis cannot establish whether a missing provider is fatal to the service or merely leaves that feature unavailable. It also cannot guarantee the reference screenshot's exact game tiles or unread count without runtime testing. No runtime stubs were added for these services, `vrdevice`, or SettingsProxy.

The media-listener scan found one `addOnActiveSessionsChangedListener` call in this startup path and its paired remove call during destroy. The background manager observes `activeMediaControllers`, but the only writer is that disabled callback; its observer receives no initial value from the uninitialized `MutableLiveData`. No `getActiveSessions`, `AppOpsManager` or Android `NotificationListenerService` reference was found in this path. The remaining `NotificationDataSetService` listener is separate and was not removed.

For the first startup path, `NuxAuiToast.<init>` also retrieves NotificationManager by name and constructs DeviceConfig, Preferences and MMA helpers. The device report showed no earlier failure in those steps. No `SpatialInputHostManager` lookup or additional strict class-based service cast was found in this immediate constructor path. The patch does not relax other service dependencies.

## Build offline

```powershell
python -u -X utf8 ui\hzos-anytime\build.py
```

The script refuses an APK whose SHA-256 differs from the v71 source pin, patches only the two listed SystemUX entries, verifies every other entry, checks the manifest with `aapt2`, compiles the one-pane host with the local Android SDK, aligns both APKs and signs them with the HZOS Shell key. It does not call adb or access the network.

The focused regression test covers the NUX branch and media-listener registration/cleanup sites. It passed, and `python -u -X utf8 hzos.py validate` passed after both guards were added. Run the focused test with `python -u -X utf8 -m unittest discover -s ui/hzos-anytime/tests -p test_*.py -v`.

## Headset test plan for the parent

Install HZOS Shell first so it defines the signature permission, then install the two builds with the same key:

```powershell
adb install -r -d --no-incremental ui\hzos-shell\build\hzos-shell-debug.apk
adb install -r -d -g --no-incremental artifacts\hzos-anytime\SystemUX-v71-hosted.apk
adb install -r -d -g --no-incremental artifacts\hzos-anytime\HzosAnytimeHost.apk

adb logcat -c
adb shell am start -n org.hzos.anytime.host/.AnytimeHostActivity
adb logcat -s HzosAnytimeHost CppPanelService PanelAppClient ShellMessageHelper AndroidRuntime
```

For the next follow-up, reinstall the hosted SystemUX and restart both processes:

```powershell
adb install -r -d -g --no-incremental artifacts\\hzos-anytime\\SystemUX-v71-hosted.apk
adb shell am force-stop com.oculus.systemux
adb shell am force-stop org.hzos.anytime.host
adb logcat -c
adb shell am start -n org.hzos.anytime.host/.AnytimeHostActivity
adb logcat -s HzosAnytimeHost CppPanelService PanelAppClient ShellMessageHelper AndroidRuntime
```

Confirm the process survives construction, logs `configure 3 ...`, reaches `layerVisibility #main 1`, and draws the dock. If another startup crash appears, capture the first `FATAL EXCEPTION` and surrounding `SystemUX` log.

Pass criteria: the service binds, logs `configure 3 ...`, later reports `layerVisibility #main 1`, and the genuine v71 dock appears at the bottom over the placeholder background. Tap the dock and check that pointer input reaches the panel and that `launch` commands are logged. Check the SystemUX and AndroidRuntime logs for missing Binder services or native crashes; a failed route launch in this standalone preview is separate from panel rendering.

`HzosAnytimeHost` is intentionally a single-pane 2D preview. It validates the real v71 panel service, surfaces and input loop; it does not validate HZOS Shell's stereo placement, world pose or interaction arbitration.

## HZOS Shell integration notes

Keep `#main` as a persistent bottom overlay while the Library remains the central content panel. Start the Anytime session as ShellActivity enters its normal foreground state, keep its frame pump active, and send `foreground`/`background` with Shell lifecycle. Allocate all five auxiliary surfaces from the decoded layer names. Compose the main frame in both eye panes at the v71 dock pose, below the Library panel; the supplied clean-room reference models that pose about `0.32 m` below the eyes, `0.7 m` away and tilted `25°`. Route controller gaze/touch to the dock when it wins hit testing, convert v71 `launch` messages through the existing HZOS Shell route/app launcher, and forward `audio`/keyboard messages through existing host facilities.

If binding, `configure`, or the first visible frame fails, keep the HZOS strip active as recovery UI and retry the panel without hiding the Android-app fallback. The standalone host can be used first to isolate service or surface failures from Shell composition problems.

## Remaining risks

- The patched dock has not yet been rerun on the headset; layer buffer bounds, remaining native dependencies and accountless presentation remain device questions.
- Optional native-library declarations allow PackageManager installation but do not supply missing framework/native libraries.
- The caller-check patch is shared by 14 panel services, so all 14 are guarded by the HZOS signature permission in the hosted APK.
- A successful single-pane preview does not establish correct stereo placement, lifetime at HZOS startup, or launch routing in the current Shell.
