# HZOS settings architecture and implementation plan

**Scope:** offline engineering plan for Quest 2 `hollywood` on the Android 14 / LineageOS 21 GSI, with the v71 Settings UI and v2.10 XR runtime. The source and local artifacts were inspected without device access. Status labels below distinguish what the project has already rendered from what its handlers can actually change.

## Decision

Use a **mixed stack with an HZOS-owned settings hub**:

1. Keep GSI AOSP Settings as the general Android settings and recovery surface. Its package is already installed as `com.android.settings` and its homepage component is `com.android.settings.homepage.SettingsHomepageActivity`.
2. Keep the real v71 `SettingsPanelApp` and `SystemUX` panels for Quest-specific controls and their familiar layout. HZOS Shell already binds these panel services and routes v71 `systemux://` navigation.
3. Grow `ui/hzos-settings` into a small HZOS-owned category hub/router (or host that hub in HZOS Shell) which sends each row to either the v71 panel or a GSI Settings intent and can label unavailable Quest services. It should not duplicate Android's Settings pages or claim a control worked before its backend reports success.
4. Keep `Settings-v71-resigned.apk` as an inspection/image-integration artifact. Do not install it beside the GSI app: both use `com.android.settings`. The copied manifest removes `android.uid.system` and clears `coreApp`, but an HZOS debug signature cannot supply the original platform/signature permissions. A full image-level replacement is a separate product-image effort and is not the preferred GSI route.

This leaves Android-specific controls owned by Android, Quest controls owned by their matching Horizon service/HAL, and the hub responsible for routing and truthful availability. The v71 panel remains useful where its backend exists; a rendered card alone does not establish a working setting.

## Architecture map

```mermaid
flowchart LR
    UX[SystemUX AnytimeUI dock / notifications] -->|launch systemux:// route| SH[org.hzos.shell ShellActivity]
    HUB[HZOS Settings hub] -->|OPEN_ROUTE| SH
    SH -->|bind SHELL_MAIN + Surface + panelBundle uri| PANEL[SettingsPanelApp]
    PANEL --> QS[Settings / Quick Settings panel services]
    SH -->|Settings Intent via start()| WIN[FlatXr OPEN_WINDOW receiver]
    WIN -->|trusted VirtualDisplay + setLaunchDisplayId| AOSP[com.android.settings on own XR window]
    QS --> PREF[PreferencesManager / PreferencesService]
    QS --> VR[VrApiManager / vrdevice / settingsproxy]
    AOSP --> ANDROID[Android SettingsProvider, framework services, HALs]
    PREF --> DB[/data/oculus/preferences/db/{system.db,user0.db}/]
    VR --> QUEST[display, controller, tracking, and Horizon services]
```

### Surfaces and contracts

| Surface | Concrete owner and contract | State / limitation |
|---|---|---|
| HZOS Shell Settings button | `ui/hzos-shell/src/org/hzos/shell/ShellActivity.java` calls `openPanel(V71Panel.SETTINGS, "")`. | Opens the hosted v71 Settings panel in the Shell's existing content widget. It is not the standalone `Settings.apk`. |
| Hosted v71 Settings and Quick Settings | Package `com.oculus.panelapp.settings`; services `com.oculus.panelapp.settings.SettingsStandalonePanelService` and `com.oculus.panelapp.quicksettings.QuickSettingsStandalonePanelService`; bind action `com.oculus.vrshell.SHELL_MAIN`. `PanelSession` passes the host `Surface`, socket, and optional panel URI. | Current hosted build is `artifacts/hzos-panel-host/SettingsPanelApp-v71-hosted.apk`, SHA-256 `efa791c4b794cd3542613c678caae4750e5b13afa1e54ec1aaa0cc34f269caae`. Both panels rendered on the headset in the documented v71-host test, with the build before the [controller client change](#controller-status-next-to-the-v210-cms) (`4f6d99e5...`). Several controls are stubbed or untested; see the matrix. |
| Navigator / Quick Settings entry | `com.oculus.systemux/.panelapp.anytimeui.AnytimeUIPanelService` is the persistent AnytimeUI dock. Its launch output includes `systemux://settings`, `systemux://quick_settings`, and other routes. HZOS Shell handles `launch` messages. | Dock rendered in Shell and XR. Route dispatch is implemented; optional Meta notification/account providers can still be absent. |
| General Android Settings | `new Intent(Settings.ACTION_SETTINGS)` (`android.settings.SETTINGS`) currently appears on the Shell recovery card. Explicit known component: `com.android.settings/com.android.settings.homepage.SettingsHomepageActivity`. | AOSP/GSI app remains installed. Use this for Android system pages and fallback. The separate XR-window launch path exists in code but a Settings activity on that window is not documented as device-tested. |
| Meta Settings fork APK | `artifacts/v71-ui/51203760112800150/files/system_ext/priv-app/Settings/Settings.apk`, package `com.android.settings`; built copy `artifacts/hzos-settings/Settings-v71-resigned.apk`. | Package collision with GSI Settings. Not a sideload path. Image replacement would need coherent platform signing, privileged permission allowlisting, matching services, and image integration. |
| Oculus preferences | v71 `SettingsPanelApp` calls the Oculus `PreferencesManager` API. v71 native `settingsserver` publishes Binder name `PreferencesService` with descriptor `vros.preferences.IPreferencesService`, and stores values below `/data/oculus/preferences/db/` including `system.db` and `user0.db`. | The Android 14 v2.10 service uses descriptor `internal.horizonos.os.preferences.IPreferencesService` under the same service name. Current XR startup uses the v2.10 service for the runtime; v71 panel requests can warn/fail on protocol or per-key permission mismatch. Seeded DB values do not prove that UI writes notify the runtime. |
| Device and runtime controls | v71 `VrApiManager` calls Binder `vrdevice` (`oculus.internal.IVrDeviceManagerService`); the native v71 daemon expects `settingsproxy` (`oculus.internal.ISettingsProxy`), display config, and Oculus composer/clock plus Android power/thermal dependencies. `DeviceConfigClient` also supplies configuration flags/defaults. | The hosted panel build replaces selected brightness, refresh-rate and warmth-related `vrdevice` calls with fixed values when the service is absent. This makes startup usable but leaves those controls inert. The inspected project docs, source and v71 package inventory identify `PreferencesService` and `vrdevice`; they did not identify a separately named `vrsettings` service or `IVrSettingsService`. Do not assume one exists. Do not treat a DeviceConfig flag or a preference row as a hardware implementation. |

### Exact routing already present

- Shell route intent: action `org.hzos.shell.action.OPEN_ROUTE`, explicit component `org.hzos.shell/org.hzos.shell.ShellActivity`, extras `route` and optional `uri`.
- Panel entry routes: `systemux://settings` and `systemux://quick_settings`.
- `V71Panel.settingsUri()` maps `systemux://wifi` to `/wifi`, `systemux://bluetooth` to `/bluetooth`, `systemux://controller-settings` to `/controllers`, and `systemux://datetime` to `/time`. A `systemux://settings/<path>` route is passed through as `/<path>`; for example, the hand-tracking route is `systemux://settings/hands?setting=hands_hand_tracking`.
- Android Settings root: action `android.settings.SETTINGS`; known component `com.android.settings/com.android.settings.homepage.SettingsHomepageActivity`.
- For XR-hosted Android activities, `ShellActivity.start(Intent)` sends `com.hzos.flatxr.action.OPEN_WINDOW` to `com.hzos.flatxr/com.hzos.flatxr.WindowCommandReceiver`, with extra `uri = intent.toUri(Intent.URI_INTENT_SCHEME)`. `FlatXrActivity.onWindowCommand()` parses it and `openAppWindow()` starts the activity using a fresh trusted virtual display and `ActivityOptions.setLaunchDisplayId()`.
- The Shell recovery card already calls `start(new Intent(Settings.ACTION_SETTINGS))`, so its Android Settings fallback goes through this same XR window-manager branch whenever Shell is running as `XrShellActivity`.

**Important boundary:** FlatXr `OPEN_WINDOW` starts an Android activity. `SettingsStandalonePanelService` and `QuickSettingsStandalonePanelService` are bound panel services, not launchable Settings activities. To put the v71 panel in a second, separately titled XR quad, add a Shell-managed `PanelSession`/Surface and FlatXr widget lifecycle for it; do not send the service component as an ordinary activity intent. The existing v71 Settings panel already occupies the XR Shell's main panel quad, so this second-window work is optional.

Recommended routing change (proposal only): make the hub's Android rows produce explicit or package-scoped GSI Settings intents, then call the existing `ShellActivity.start()`. Keep `systemux://` requests going through `openRoute()` and `openPanel()`. Add a package query for `com.android.settings` to the resolving process if `resolveActivity()` visibility is needed. When a category action is unavailable, catch `ActivityNotFoundException` and open the known Settings homepage component. Do not repurpose `OPEN_ROUTE` to accept arbitrary external components; it currently validates that incoming routes begin with `systemux://`.

## Settings category matrix

Android action strings below are standard intent actions resolved by the GSI. Android subpage activity class names can vary by the installed Settings build, so only the documented homepage component is pinned here. `v71 path` means a SettingsPanelApp deep link, not an exported Activity.

| Category | Native Android handler | v71 surface / route | Status today | HZOS owner and action |
|---|---|---|---|---|
| Wi-Fi | `android.settings.WIFI_SETTINGS` | Settings tile; `systemux://wifi` -> `/wifi`; Quick Settings Wi-Fi tile | **Partial.** Panel and route exist. Wi-Fi details use hidden APIs (the host doc notes `hidden_api_policy 1` as a workaround); enabling/configuring radio is not proven with the debug-signed panel. Wi-Fi HAL/driver readiness is owned by the Wi-Fi workstream. | Hub routes to v71 page for headset UX, with AOSP Wi-Fi Settings fallback. Show radio readiness from Android services; no fake networks/state. |
| Bluetooth | `android.settings.BLUETOOTH_SETTINGS` | Settings tile; `systemux://bluetooth` -> `/bluetooth`; Quick Settings Bluetooth tile | **Partial.** Panel rendered and Bluetooth was observed enabled during a later runtime round, but controller pairing through this page is not verified. Privileged-operation and HAL behavior must be checked separately. | Route to Android Bluetooth for generic radio/pairing fallback and v71 for Quest controller UX. Gate “pair” state on real service/HAL replies. |
| Display / brightness | `android.settings.DISPLAY_SETTINGS` | Settings Display page and Quick Settings brightness slider | **Not functional through the current v71 host build.** `patch_panel_host.py` stubs `getDisplayBrightness` / `setDisplayBrightness` and refresh-rate calls; display warmth and search may wait forever for absent `vrdevice`. | Keep Android display settings available. Implement Quest brightness/refresh through a matching `vrdevice` + `settingsproxy`/composer path or a verified Android display API. Remove the stubs only after service readiness and real read/write tests. |
| Sound / volume | `android.settings.SOUND_SETTINGS` | Quick Settings volume slider; v71 audio UI | **UI partial; effect unverified.** The panel is visible; available evidence does not establish each slider's effect on Quest output routes. Android audio services are the general fallback. | Route sound options to GSI Settings. For the headset panel, use Android `AudioManager`/audio policy only where the output route is confirmed. Preserve XR Volume Down gaze-click handling. |
| Notifications | `android.settings.NOTIFICATION_SETTINGS` | Settings Notifications page; AnytimeUI notification bell/provider path | **Partial.** Settings surface and dock render. AnytimeUI's `NotificationDataSetService` depends on notification providers; docs say provider absence can leave the client unready. Android notification settings are distinct from Meta's headset notification inbox. | Route Android channels to AOSP. Show Meta inbox only when its provider is connected; otherwise show a truthful unavailable/empty state. |
| Controllers | `android.settings.BLUETOOTH_SETTINGS` for Android pairing fallback | Settings Devices / Controllers; `systemux://controller-settings` -> `/controllers`; Meta v2.10 driver also contains `com.oculus.action.OPEN_CONTROLLER_PAIRING` | **UI partial; input blocked.** Controller page opened in Shell, but the documented current runtime reports `no controllers connected`; only a stick-free virtual input device exists. Pairing flow and Touch input are unverified. Vendor HIDL has controller-provider interfaces, but that does not establish an end-to-end input path. | Keep route to v71 controller page and Android Bluetooth fallback. Integrate and verify the real stock controller service/HAL and pairing action; report connected only from real controller state. Status now comes through the read-only bridge described in [Controller status next to the v2.10 CMS](#controller-status-next-to-the-v210-cms). |
| Hand tracking | No GSI Settings equivalent; Oculus preference action is the handler | `systemux://settings/hands?setting=hands_hand_tracking` | **Blocked.** Panel route exists. `hand_tracking_enabled` is system-scope (`system.db`); `hand_tracking_opt_in` is cross-user (`user0.db`). Runtime remains at zero hand frames / `CREATED`; docs identify an unresolved VROS/PAL provider and v71/v2.10 preference protocol mismatch. Seeded prefs are not a working toggle. | Keep the exact v71 user-facing path, bridge both preference protocols with correct per-key grants, and require a real tracking service/PAL path. Show “unavailable” until the service confirms active state. Never synthesize tracking success. |
| Accounts / authentication | `android.settings.SYNC_SETTINGS`; `android.settings.ADD_ACCOUNT_SETTINGS` | Profiles tile; AnytimeUI profile/avatar routes | **Partial / account-dependent.** Generic Android accounts belong to GSI Settings. Meta Profiles and People require matching Horizon/account services and real sign-in; no account state should be invented. | Route Android accounts to GSI Settings. Route Meta profile to the authentic Horizon sign-in only if its service is installed and reachable; otherwise explain it is unavailable. |
| Apps | `android.settings.APPLICATION_SETTINGS`; per-app `android.settings.APPLICATION_DETAILS_SETTINGS` with `package:<id>` URI | v71 Settings Apps page; Library Applications page | **Partial.** Library's local PackageManager provider renders `All (19)` and a test app launch was verified. This covers inventory/launch, not all app-management controls. Hosted v71 App permissions can crash at `getPermissionFlags`; Android Settings is the general app-details/permissions fallback. | Keep HZOS Shell responsible for local app discovery/launch and route Android app details/permissions to AOSP. Keep uninstall/permission changes in PackageManager-owned flows. |
| Storage | `android.settings.INTERNAL_STORAGE_SETTINGS` | v71 Settings Storage tile | **Surface present; per-operation behavior unverified.** The tile was visible in the recorded Settings screenshot, but no storage operation was verified. | Route to GSI storage settings. Any headset-specific capacity or cleanup action must come from actual Android volume/storage services; do not add Meta cleanup affordances without their service. |
| About / OS updates | `android.settings.DEVICE_INFO_SETTINGS` | v71 System / device information pages; Settings overlays include `com.oculus.settings.rro` | **Partial.** Android device information is the GSI's. A compatible Meta OTA/update service is not established by the UI extraction or panel host. | HZOS hub may show read-only HZOS build and boot vehicle information. Route Android device information to AOSP. Expose update controls only when an authentic, signed HZOS update mechanism exists. |
| Accessibility | `android.settings.ACCESSIBILITY_SETTINGS` | v71 Settings Accessibility tile; HZOS XR `XrKeyService` uses Android accessibility service APIs for the Volume Down key filter | **Surface present; full behavior unverified.** The XR key filter is the gaze-input path; it does not prove every Meta accessibility option works on GSI. | Route Android accessibility to GSI Settings. Keep XR gaze/volume behavior owned by FlatXr and make service enablement/status clear. |
| Language / keyboard | `android.settings.LOCALE_SETTINGS`; `android.settings.INPUT_METHOD_SETTINGS` | v71 keyboard and local panel text entry | **Partial.** Shell's panel keyboard path exists, but `V71_SHELL_HOST.md` notes the Android keyboard covers the full display rather than rendering once per eye. Locale changes were not verified. | Route locale/IME selection to AOSP. Test IME display placement on an XR app display; keep a non-XR text-entry fallback until an XR keyboard surface is implemented. |
| Date / time | `android.settings.DATE_SETTINGS` | `systemux://datetime` -> `/time` | **Route exists; write behavior unverified.** | Hub may use the v71 page for the headset surface and AOSP Date & time as fallback. Let Android time/permission policy own writes and automatic time. |
| Battery / power | `android.settings.BATTERY_SAVER_SETTINGS` (and GSI battery page where resolved) | Quick Settings battery/time header; v71 System / power-related controls | **Display partial; control path unverified.** Battery UI appears in the Quick Settings screenshot. Battery reporting/policy and power actions need real Android/Horizon service integration; reboot/device-power operations are privileged. | Route supported Android battery controls to AOSP. Show Quest battery status only from Android/vendor telemetry. Do not expose restart or power actions from an unprivileged panel. |
| Developer options | `android.settings.APPLICATION_DEVELOPMENT_SETTINGS` | v71 Experimental tile (not equivalent to Android Developer options) | **GSI fallback available by intent; XR behavior not verified.** The Meta Experimental page and Android Developer options are different surfaces. | Route Android developer options to AOSP. Keep only explicit, understood HZOS controls in the hub, with normal Android permission checks. |

## Gaps that cut across categories

### Package identity, signatures, and placement

- The v71 standalone Settings APK is package `com.android.settings`, version name `12`, from `system_ext/priv-app/Settings/Settings.apk`. The GSI already owns that package. The inspection build retains the name and re-signs it with the HZOS debug key; it is not an install-beside-the-GSI solution.
- The original Settings fork requests privileged permissions including `WRITE_SECURE_SETTINGS`, `DEVICE_POWER`, and `NETWORK_SETTINGS`, and declares `android.uid.system`. Its copied build removes the shared UID and `coreApp` marker but cannot acquire privileges from its debug signature.
- Hosted `SettingsPanelApp` is package `com.oculus.panelapp.settings`, not `com.android.settings`. `ui/hzos-panel-host/build.py` patches its two panel service declarations to the HZOS signature permission `org.hzos.permission.HOST_V71_PANEL` and patches selected startup failures. That protects the local host boundary; it does not grant Android platform privileges to the hosted APK.
- A durable image build needs coherent platform signing / permission allowlists and the matching Android services. Privileged placement alone does not grant Meta signature permissions.

### Preferences and runtime service split

- v71 `preferencesserver.rc` starts `/system_ext/bin/settingsserver` after `post-fs-data` and creates `/data/oculus`, `/data/oculus/settings`, and `/data/oculus/preferences`. The v71 service publishes `PreferencesService` as `vros.preferences.IPreferencesService`.
- The v2.10 runtime build has a different descriptor, `internal.horizonos.os.preferences.IPreferencesService`, while keeping the `PreferencesService` name. `docs/DOCK_XR_TRACKING.md` and `docs/HAND_TRACKING_VROS.md` record that XR startup replaces the v71 preference/focus daemons with v2.10 versions; the v71 Settings panel then hits service permission/protocol problems. The `hzxr_prefs.so` workaround has had schema/migration and per-key permission failures in the workstream log.
- Do not run two unrelated daemons that both register `PreferencesService`. Preferred fix: one narrowly scoped Android 14-compatible adapter which accepts the required v71 and v2.10 interface tokens/method tables (the documented method codes 1-41 overlap) and maps both to a single permission-aware, scope-aware store. Test `system.db` and `user0.db` independently, including change listeners, restart persistence, and authorization for each calling package.
- Keep `DeviceConfig` distinct from Oculus preferences. `DeviceConfigClient` may read bundled/default flags without Meta's remote provider, but that is not equivalent to a writable preference, nor does it implement a hardware setting.

### Missing hardware and service backends

- SettingsPanelApp's `VrApiManager` waits on `vrdevice`. The current local host patch stubs brightness get/set and supported refresh-rate calls, and Settings search/display warmth may wait on this service. `vrdevice` in turn needs `settingsproxy`, the v71 or compatible Android 14 interface, display configuration files, Oculus composer/clock services, and Android power/thermal services.
- The documented v71 Controller page is not a controller data path. Stock controller/HAL interfaces and advertised actions need end-to-end pairing and event verification; don't infer success from a page opening or Bluetooth being enabled.
- Hand tracking is gated through PreferencesManager and then a separate runtime/VROS modality path. The documented missing `horizonos.perception.tracking.ITrackedDataSource.hands.so` / VROS response remains a real blocker. A UI preference must not claim tracking is on while the tracker remains inactive.
- The actual Meta notification, profile/account, store, pairing, capture, and OTA surfaces can depend on Horizon applications and provider services which are absent or incomplete on the GSI. Use Android-owned fallbacks or explicit unavailable states.

## Controller status next to the v2.10 CMS

Offline work, 2026-12-31. **Not yet run on the headset.** Tags: **[V]** verified in the binaries, **[T]** covered by an
offline test, **[?]** needs the device.

### Answer

Settings no longer has to be disabled while controllers run, once the three parts below are installed together:

| Part | File | Role |
|---|---|---|
| Bridge | `xr/java/RemoteServiceCompat.java` | Publishes `hzos.remoteservice.v71`. Answers v71 calls, and asks CMS only for status |
| Panel client | `ui/hzos-panel-host/compat-src/com/oculus/os/ControlsV71.java` | HZOS replacement for v71's `com.oculus.os.Controllers`, added to the APK as `classes3.dex`. Knows only the bridge |
| Patch and gate | `ui/hzos-panel-host/patch_remote_client.py` | Points the Settings dex at the new client. Fails the build if the APK can still name CMS |

Settings shows controller connection, model, battery and tracking. It cannot pair, unpair, update or reset a controller.
Pair under stock Horizon OS.

### What the binaries show

- **The name is not in the Settings APK.** `com.oculus.os.Controllers` in the shared library `com.oculus.os.platform`
  looks up `OVRRemoteService` [V]. A patch that searches the APK for that string finds nothing.
- **The numbers differ as documented.** v71 has 26 calls and v2.10 has 23. Both were read from the framework jars and,
  separately, from the native code. For v2.10 that is the dispatcher in `libremoteservice.so` that receives the calls [V][T].
- **Renumbering alone would not work.** v2.10 `RemoteStatus` has an extra `isAttached` after the battery level and an extra
  `controllerType` at the end, and its model list has a new entry in the middle [V]. A v71 reader would take
  `isAttached` for the connection state.
- **Settings never calls pair or unpair.** Its code uses `Controllers` for status, battery, tracking and two thumbstick
  resets [V]. The harmful numbers are a property of the interface, not something a Settings page triggers today.
- **CMS also checks its callers.** Every status, pairing and update method requires `horizonos.permission.READ_` or
  `MODIFY_CONTROLLER_STATUS`; unpair and update require `MODIFY` [V]. v71 Settings asks only for the older
  `com.oculus.permission.*` names, so Android cannot grant it the new ones. This is a second, independent barrier.
- **The dock has the same client.** `SystemUX` uses `Controllers` for thumbstick calibration, and creating one registers
  with `OVRRemoteService`. `VrShell` uses it too, but is disabled. Disabling Settings therefore never covered everything.
  SystemUX has no pair or unpair call either [V].

Hashes: v71 `com.oculus.os.platform.jar` `18be1193...`, v2.10 `063dc81f...`, v2.10 `libremoteservice.so` `d4e4eb77...`,
v2.10 `libcmsservice-headset.so` `a0416a9e...`.

### Call table

| v71 code | v71 call | v2.10 code | Bridge |
|---|---|---|---|
| 1, 2, 3 | `getSupportedDeviceTypes`, `...ControllerDeviceTypes`, `getAllSupportedDeviceTypes` | 1, 2, 3 | Asks CMS. Types above 2 are removed, because Settings shows an unknown type as the first controller |
| 4 | `getDeviceTypeDescription` | 4 | Asks CMS |
| 5 | `getPairedDeviceStatus` | 5 | Asks CMS and rewrites `RemoteStatus` in the v71 form |
| 18, 19 | `registerStatusCallback`, `unregisterStatusCallback` | 13 once, at start | Handled in the bridge. CMS sees one callback, from the bridge |
| 14, 26 | `unpairDevice`, `checkForUpdate` | never sent | Returns false |
| 15, 16, 17 | `scanAndPairDevice`, `...ById`, `...Filtered` | never sent | Returns 4, `INTERNAL_ERROR` |
| 22 | `verifyControllersConnectable` | never sent | Returns an empty list |
| 23, 24 | `updateDeviceTrackingStatus`, `updateBrightnessLevel` | never sent | One-way, ignored |
| 6 to 13, 20, 21, 25, others | OTA, Wi-Fi, charging, extended connection, power callback, debug, event fd | never sent | `UnsupportedOperationException` |

### Why it fails closed

1. The bridge never forwards a caller's data. It builds each CMS request itself, and one function refuses every v2.10
   code except 1, 2, 3, 4, 5 and 13. v2.10 `unregisterStatusCallback` (14) is left out as well, because 14 is
   `unpairDevice` in v71.
2. The client has no fallback. Without the bridge, Settings shows no controllers, even while CMS is running [T].
3. After the change nothing in the Settings dex leads to the original client: of the 282 library classes it can reach,
   none is `Controllers`, `ControllersManager`, `TrackingInjection`, `CMController` or `IRemoteService` [V].
4. The build deletes its output if any APK entry contains a CMS service name, one of those classes or a
   `horizonos.permission.*` request.
5. The bridge serves only root, system, shell, and Settings or SystemUX signed with HZOS Shell's key.
6. The bridge exits when CMS does. Panels reconnect when both are back.

Rejected alternatives: renaming the service inside CMS would also affect v2.10 clients such as `pairing_ctl` and the
framework classes in VrDriver. Editing the shared jar needs a changed image or a mount that is lost at reboot, after which
Settings would silently use CMS again. A class of the same name in the APK is ignored, because Android searches shared
libraries first.

### Build and test

```powershell
python -u -X utf8 ui\hzos-panel-host\build.py --target settings
python -u -X utf8 ui\hzos-panel-host\patch_remote_client.py artifacts\hzos-panel-host\SettingsPanelApp-v71-hosted.apk
python -u -X utf8 xr\stage.py tools
python -u -X utf8 -m unittest discover -s xr\tests -p test_remote_service.py -v
python -u -X utf8 -m unittest discover -s ui\hzos-panel-host\tests -v
```

The bridge tests send every v71 code, unknown codes and malformed requests to a fake CMS that uses the v2.10 numbers and
fails on anything but the six allowed calls. They then compare the table with the real binaries under `artifacts\`.

`xr/scripts/hzxr.sh` must start the bridge after CMS and stop disabling Settings when the installed APK passes the same
check. Until that is integrated, it keeps disabling Settings, which is safe.

### Check on the headset

1. Stop CMS (`hzxr.sh cms stop`), install the new Settings APK, push the new `tools/`, then run `hzxr.sh cms`.
2. `service check hzos.remoteservice.v71` and `service check OVRRemoteService` both say found.
3. Open Quick Settings. `dumpsys hzos.remoteservice.v71` lists `registerStatusCallback` and `getPairedDeviceStatus`, one or
   more callbacks and `denied callers x0`.
4. Refusal test, safe because it goes to the bridge: `service call hzos.remoteservice.v71 14 i32 0` returns 0 and
   `/data/local/tmp/hzxr/remote-compat.log` says `refused unpairDevice`. **Never send this to `OVRRemoteService`.**
5. The log must not contain `Failed to connect to service OVRRemoteService` from a Settings process.
6. Both controllers are still paired and no firmware line appears.
7. Kill the bridge: Settings keeps running and shows no controllers.

### Open points

- Class loading of `ControlsV71` and the Binder calls themselves have only run against fakes [?].
- If SELinux is enforcing, an app may not find a service without its own label. It would then show no controllers [?].
- A panel APK installed while CMS runs is not checked until the next `hzxr.sh cms`. Stop CMS before installing one.

## Ordered implementation

1. **Specify one HZOS route registry.** Give each category a stable ID, primary handler, fallback handler, and a capability predicate. Keep the existing exact `systemux://` routes for v71 panels. Add GSI intent routes for Android categories and an explicit root Settings fallback. Do not let external `OPEN_ROUTE` callers supply arbitrary components.
2. **Make the current split visible in the UI.** Keep the Shell Settings button on the v71 page. Add an obvious `Android settings` route in the hub and the Shell switcher, and preserve the recovery card. Show status for known disabled backends (brightness, hand tracking, controllers) instead of presenting their panels as complete controls.
3. **Finish Android Settings intent routing.** Use the existing `ShellActivity.start(Intent)` / FlatXr `OPEN_WINDOW` path for XR. Pin the root component where needed; package-scope category actions and add a PackageManager query for `com.android.settings` in the process that resolves them. Fall back to the homepage if a category intent has no resolver. Leave v71 panel services on the Shell panel host path.
4. **Fix preference compatibility once.** Compare the v71 and v2.10 interfaces and implement one Android 14-compatible bridge with exact interface descriptors, transaction codes, data scopes, type conversion, listeners, and per-key caller grants. Validate the 130-key runtime schema and separately validate v71 panel reads/writes. Avoid granting unrelated global permissions to make an individual page pass.
5. **Unstub real display controls.** Integrate a compatible `vrdevice` and `settingsproxy` chain or a proven Android DisplayManager path. Verify live brightness readback/write and refresh-rate/warmth behavior before removing each stub. Give service transactions bounded failure handling so Settings does not freeze when a backend is absent.
6. **Complete radio and device categories with their owners.** Coordinate Wi-Fi and Bluetooth with their hardware/HAL workstreams; verify radio state, saved network/pair state and access denial behavior on the GSI. For controllers, verify real controller provider, pairing service, driver, input events and disconnect state. Do not implement a synthetic success state.
7. **Make account, notification, update, and power affordances service-aware.** Keep Android settings generic surfaces available. Only show Meta actions when the authentic provider/service is live; keep authentication, account tokens, attestation and update signatures genuine.
8. **Integrate as a system image only after app-level proof.** Use the image's production signing/permission model for HZOS components and required allowlists. Do not try to turn the debug-resigned standalone Settings APK into a data-app workaround for `com.android.settings` collision.

## Offline validation plan

These checks can be prepared and run on the workstation without a headset:

1. Rebuild pinned v71 panel artifacts and inspect `artifacts/hzos-panel-host/build-manifest.json`: verify expected source hashes, output hash, exact patched methods, two hosted Settings services, and byte identity of every untouched APK entry.
2. Rebuild `ui/hzos-settings/build.py`; inspect its build manifest and confirm source SHA-256 `9225ddc4e0a65fa24ea0a22ae814e31dca3b556594dbd022a95b6f3e670614d2`, output package `com.android.settings`, and the 2,430 unchanged non-signature entries. This confirms artifact provenance and does not validate it as a runnable replacement.
3. Add JVM/unit tests for `V71Panel.forRoute()` / `settingsUri()` covering the exact paths above, malformed/unknown routes, null URI and encoded query preservation. Add an intent-routing test for default display versus `xrHost`: the serialized intent survives `toUri()` / `parseUri()` and resolves to the intended action/component.
4. Add a fake Binder contract test for PreferencesService with both descriptors: typed get/set, scope separation (`system.db` versus `user0.db`), key authorization, listeners, unknown keys, and restart persistence. Add negative cases to ensure an unauthorized package cannot read/write a protected key.
5. Add fake-service tests for optional `vrdevice`/settings proxy behavior: absent service returns a finite unavailable result, never blocks the panel UI; a present service returns the requested value and set/get round-trips.
6. Static-check every manifest and image declaration for `com.android.settings` collision, package visibility queries, permission owner/signature, and installation path. Keep `Settings.apk`, panel APKs, native blobs, and extracted material under local ignored artifact paths.

## Parent-only device validation after offline gates pass

Device validation is outside this plan's authoring run. When the parent does it, keep the documented one-shot DSU plus temporary boot process and existing device invariants. Verify in small groups: (a) Shell `systemux://settings` and `systemux://quick_settings`; (b) `android.settings.SETTINGS` on the default display, then from XR as a separate titled app window with Back/close returning to the shell; (c) supported AOSP category intents and graceful homepage fallbacks; (d) settings reads/writes and listener propagation across service restart; (e) brightness/display service readback; (f) Wi-Fi/Bluetooth and controller pairing with their respective hardware owners; and (g) hand tracking only when the VROS/PAL service reports real active frames. Capture the actual service, permission, and UI result for each category. A page launch is a surface test, not a successful setting test.

## Evidence index

- `docs/SETTINGS_APP.md` — pinned Meta Settings APK hash, package/entry point, collision, signature limits, AOSP fallback, and hosted v71 route.
- `docs/V71_UI_EXTRACTION.md` — v71 OTA `51203760112800150`, staged package/path inventory, `com.android.settings` and `com.oculus.panelapp.settings`, `com.oculus.settings.rro`, compatibility constraints, and offline provenance.
- `docs/V71_SHELL_HOST.md` — panel Messenger/Surface protocol, hosted APK hashes and patches, visible Settings/Quick Settings tiles, known crashes/hangs/no-op brightness, Android fallback, and device evidence.
- `ui/hzos-shell/src/org/hzos/shell/V71Panel.java`, `ShellActivity.java`, `PanelSession.java`, `AndroidManifest.xml` — exact panel components, route mapping, button behavior, service bind action, incoming route validation, recovery action, and XR launch handoff.
- `xr/flatxr/WindowCommandReceiver.java`, `FlatXrActivity.java`, `AndroidManifest.xml` — `OPEN_WINDOW` URI parsing, separate trusted VirtualDisplay creation, activity launch display option, and existing Android Settings package/query context.
- `ui/hzos-panel-host/build.py`, `patch_panel_host.py`, and `artifacts/hzos-panel-host/build-manifest.json` — source pin, hosted Settings service names, two services protected by HZOS signature permission, stubbed `vrdevice` calls, skipped location reset, lock wording branch, Link JNI compatibility, and artifact hashes.
- `ui/hzos-settings/build.py` and `artifacts/hzos-settings/build-manifest.json` — pinned Settings fork repack, removed shared UID/coreApp manifest attributes, optional platform library, package collision, and unchanged entry check.
- `docs/OOCULUS_SERVICES.md`, `docs/SERVICES.md`, `docs/VRSHELL_RUNTIME.md`, `image/oculus_services/README.md` and `image/oculus_services/hzos-oculus.rc` — Binder publishers/descriptors, init and storage paths, preference API, `vrdevice` / `settingsproxy` dependencies, service staging and limitations.
- `docs/V71_ANYTIME_BAR.md`, `docs/V71_NAVBAR.md`, `docs/APPS_PAGE.md` — dock route vocabulary, notification/account/provider dependency, distinction between the old one-eye SystemBar Activity and AnytimeUI, and verified local app inventory/launch behavior.
- `docs/TRACKING_BRINGUP.md`, `docs/HAND_TRACKING_VROS.md`, `docs/DOCK_XR_TRACKING.md`, and the tail of `docs/WORKSTREAMS.md` — controller and hand tracking state, exact preference keys/scopes, XR daemon replacement, and latest reported service/HAL blockers.
- `README.md` — project architecture/status and the rules keeping Meta authentication/attestation genuine and the device boot flow temporary.

No headset operation or network lookup was used to produce this plan. Existing device claims above are attributed to their project documents; XR Settings activity launches and many category mutations still require parent-side verification.

## Parent device verification addendum (Quest 2 1WMHHB66CG1417, GSI + `hzxr.sh start`)

After the offline plan was written, the parent tested the XR-window Settings route on the headset with the committed window manager (round 14, `docs/XR_SHELL.md`):

- `am broadcast -n com.hzos.flatxr/.WindowCommandReceiver -a com.hzos.flatxr.action.OPEN_WINDOW --es uri "intent:#Intent;action=android.settings.SETTINGS;end"`
  -> `FlatXr: opening app window slot=0 pkg=com.android.settings display=54`, `app window slot 0 active: display 54, swapchain 1280x848`, `ActivityTaskManager: START u0 {act=android.settings.SETTINGS flg=0x18000000 cmp=com.android.settings/.homepage.SettingsHomepageActivity} from uid 10186`, `quads=3`. So `android.settings.SETTINGS` **is** device-tested as a separate titled XR app window.
- `resolveActivity` saw `com.android.settings` without an extra `<package>` query because FlatXr's existing `<queries>` MAIN/LAUNCHER intent makes launcher apps (including Settings) visible. A category intent whose resolver is not visible would still need a query.
- Closing: `CLOSE_ALL_WINDOWS` -> `closing app window slot=0 pkg=com.android.settings display=54` -> `force-stop com.android.settings via ActivityManager.forceStopPackage`; settings pid empty, `quads=2`.

Still not device-tested: the Shell -> `systemux://settings` / `systemux://quick_settings` panel route and the hub switcher in this round; category intents other than `android.settings.SETTINGS` (including the homepage fallback); preferences read/write propagation; brightness/refresh/warmth; Wi-Fi/Bluetooth/controller/hand-tracking controls; notification/profile/update surfaces. The status matrix above remains the reference until each is checked on the headset.

