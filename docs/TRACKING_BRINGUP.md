# Controller and hand tracking bring-up

This note adds an offline artifact review and a parent-side device test plan to
[`TRACKING.md`](TRACKING.md). The scripts in `tracking/` are diagnostic; they
do not change pairing, preference, property, or service state. No headset was
connected during this work.

## What the local stock artifacts establish

Evidence below was read from the v2.10 OTA extraction
`artifacts/ota/extracted/q2_52371960014100150` and the v71 UI extraction
`artifacts/v71-ui/51203760112800150`. Presence of a string or API establishes
that a name is in that build; it does not establish a live data path on HZOS.

| Area | Offline evidence | What it does and does not establish |
|---|---|---|
| v2.10 hand settings | `com.oculus.os.platform.jar` has `SettingsManager` keys `hand_tracking_enabled`, `hand_tracking_opt_in`, `hand_tracking_opt_in_v20`, and `hand_tracking_use_iot`. | These are the exact stock preference names; the strings do not prove each key is an independent tracker gate. |
| v71 hand settings | v71 `SettingsPanelApp.apk` and `SystemUX.apk` contain `hand_tracking_enabled`, `hand_tracking_opt_in`, `hands_hand_tracking`, and the route `systemux://settings/hands?setting=hands_hand_tracking`. v71 `VrShell.apk` reads `hand_tracking_enabled` and `hand_tracking_opt_in` with `com.oculus.os.PreferencesManager.getBoolean`. | The real v71 panel is the correct user-facing path. The preference is backed by Oculus `PreferencesManager`, not shown to be an Android `settings` namespace key. |
| Preference backend | v2.10 system_ext init files start `settingsserver` and create `/data/oculus/preferences/db`; the framework refers to `internal.horizonos.os.preferences.IPreferencesService`. | A panel that renders without the matching preference service may not persist or notify the tracker. Confirm the service on the GSI. Do not use `settings put global/system hand_tracking_enabled`: that writes a different store. |
| Native hand selectors | The v2.10 `trackingservice` string table includes `persist.ovr.tracking.handtracking.use_pal`, `persist.ovr.tracking.hand.injection_mode_enabled`, `persist.device_config.aconfig_flags.perception.hzos.perception.access.flags.hand_tracking_legacy_enabled`, and `persist.device_config.hzos_vendor_native.oculus_mobile_handtracking_pal_data_source`. It also includes PAL/legacy feature names in the system services framework. | These exact names are worth recording during a device test. Their presence is not a safe instruction to set them: allowed values, precedence, and effects were not established offline. No generic `handtracking.enable` property was found in the inspected ODM/vendor `build.prop`. |
| v2.10 controller type and runtime | Stock ODM `build.prop` sets `ro.device.feature.tracking.default_controller_type=JEDI`. `system_ext/etc/init/vrdevicemanagerserver.rc` defines init service `vrdevice` for `/system_ext/bin/vrdevicemanagerserver`. v2.10 `VrDriver.apk` is package `com.oculus.systemdriver`; its DEX has `com.oculus.action.OPEN_CONTROLLER_PAIRING` and XRS stream/observe permissions. | This is evidence that the stock system driver/runtime participates in device state and has a controller-pairing action. It does not prove the service is staged or the pairing action works on the HZOS GSI. |
| Vendor controller transport | The stock sensors HIDL includes `IControllerProvider` and `IControllerPerceptionProvider`; its generated strings include `getPairedControllers`, `getAdvertisingControllers`, `getPairingInfo`, `enterPairingMode`, and `pairController`. | The vendor HAL exposes controller-management operations. The actual user-facing pair flow and live GSI behavior still need testing. |
| Android input mapping | Stock ODM has `usr/keylayout/Vendor_2833_Product_5022.kl`, containing `304 BUTTON_A`, `305 BUTTON_B`, `306 BUTTON_C`, and `316 FORWARD`. | Only apply that key layout when `getevent -lp` reports that exact VID/PID. It is not evidence that Touch controllers currently enumerate as Android input devices, nor a complete Touch button mapping. |

No evidence found here establishes whether paired Touch input arrives as Linux
evdev, the Oculus controller/HIDL path, or both. The stock artifacts do not
show a need for an accessibility service. Do not copy a guessed key layout,
pair as generic HID, or synthesize key events to stand in for controller data.

## Parent-side device commands

Use the parent’s rooted ADB session and an explicit serial. From the repository
root in PowerShell:

```powershell
$serial = "<adb-serial>"
adb -s $serial root
adb -s $serial push tracking\controller_check.sh /data/local/tmp/controller_check.sh
adb -s $serial push tracking\handtracking_check.sh /data/local/tmp/handtracking_check.sh
adb -s $serial shell chmod 0755 /data/local/tmp/controller_check.sh /data/local/tmp/handtracking_check.sh
adb -s $serial shell /data/local/tmp/controller_check.sh
adb -s $serial shell /data/local/tmp/handtracking_check.sh
```

To capture live button/trigger events, run this while pressing every control
on both Touch controllers, then press Ctrl-C:

```powershell
adb -s $serial shell /data/local/tmp/controller_check.sh --watch
```

Record the device name, `bus/vendor/product/version`, key and ABS ranges from
`getevent -lp`, the corresponding `dumpsys input` device and sources, and
timestamped `getevent -lt` lines for each button/axis. Keep this output with
the controller pose result. Evdev events prove Linux input only; a controller
pose from the vendor CLI with no evdev event indicates the vendor tracking
path is live independently of Android key delivery.

For first-run tracking service wake-up, use the existing bounded opt-in check
once, then rerun the reports:

```powershell
adb -s $serial push tracking\health_check.sh /data/local/tmp/health_check.sh
adb -s $serial shell chmod 0755 /data/local/tmp/health_check.sh
adb -s $serial shell /data/local/tmp/health_check.sh --wake
adb -s $serial shell /data/local/tmp/controller_check.sh
adb -s $serial shell /data/local/tmp/handtracking_check.sh
```

The scripts call the official controller CLI when available and print service,
Bluetooth, InputReader, camera, shared-region, and relevant log state. They do
not restart the HAL or write settings. If the stock v71 Settings panel is
present, enable Hand Tracking through its Hands section and complete any
consent prompt before the second hand report. Do not use the candidate native
properties above as a substitute for the panel.

## Reading the result

### Controllers

- A `IControllerProvider` registration and named controller map regions alone
  are not a paired controller. Look for a paired/connected status in
  `dumpsys tracking` or the recent provider/tracking log lines, plus changing
  nonempty output from `trackinginterface_cli getcontrollertrackingdata`.
- If `getevent -lp` shows the controller, note its exact VID/PID. `dumpsys
  input` should show the same device and its key/joystick sources. If it is
  VID `2833`, PID `5022`, the stock layout above is a candidate to check;
  compare emitted Linux event codes before deciding what an app should receive.
- If the controller pose CLI advances but `getevent -lt` stays silent, the
  data is reaching the vendor tracking path, not necessarily Android
  InputReader. If Bluetooth reports paired but neither path reports activity,
  check the `vrdevice`/`com.oculus.systemdriver` state and vendor pairing logs.
- Do not assume AOSP Settings pairing is the stock Touch handshake. The
  v2.10 vendor HIDL provides pairing methods and the system driver contains a
  pairing action, but the end-to-end stock handshake remains unverified on GSI.

### Hands

- Use the actual Settings panel toggle and finish its consent flow. On this
  software, `hand_tracking_enabled` and `hand_tracking_opt_in` are stored via
  Oculus `PreferencesManager`; stock v2.10 has a dedicated `settingsserver`
  and preferences Binder backend. Check those services on the GSI if the
  toggle does not stick or does not change state.
- `IHandTrackingService/default` present, a `HandTrackingStream` mapping, or
  camera-provider registration is only structural evidence. Look for a
  running hand capability and advancing hand status/frame logs while the
  headset is worn and both hands are visible. `dumpsys media.camera` helps
  establish camera-service activity but is not proof that tracker frames are
  consumed.
- Existing `tracking/track_cli.py hand` intentionally has no raw decoder.
  Keep `data_available:false` until the vendor record ABI is established.
- Do not set `hand_tracking_use_iot`, PAL/legacy aconfig flags, or `persist.ovr`
  overrides from a guess. The exact strings were recovered, but accepted
  values and the correct GSI-side preference write channel still need live
  validation.

## Remaining device-only checks

The parent should verify that `settingsserver`/`IPreferencesService`,
`vrdevice`, `com.oculus.systemdriver`, the stock sensors HAL, and
`trackingservice` are actually present on the current GSI; then verify that
both settings survive a restart and that pairing produces live controller
pose. The HZOS flat shell's receipt of Android key or joystick events also
needs an app-level focused-input test. Offline artifact evidence does not
settle any of those results.


## Device verification (2026-12-30, parent, headset on GSI, display asleep, read-only)

Both scripts ran on the headset as root (display stayed asleep); outputs kept in
the temp device-test lane. Summary of what the live GSI reports:

**Controllers**
- `trackingservice` (pid 2598) and `vendor.oculus.hardware.sensors@1.0-service` (pid 1792) are running;
  vendor HIDL `IControllerProvider`, `IControllerPerceptionProvider`, `IControllerTrackingService` are registered.
- One virtual controller input device exists: `/dev/input/event2` named `Quest 2 Touch (stick-free)`,
  `bus=0x0006 vendor=0x2833 product=0x0002`, a KEYBOARD-class device currently exposing only
  `KEY_TAB`, `KEY_ENTER`, `KEY_BACK` (mapped through `Generic.kl`). This is what `trackingservice`/vendor
  exposes to Android when the controller stack is up; no other Touch evdev (no stick/trigger axes) appeared,
  consistent with the controllers being asleep/unpaired at check time (Bluetooth state OFF, `mEnableExternal=true`,
  Bluetooth service not connected; no recent pairing logs).
- `ro.device.feature.tracking.default_controller_type=JEDI`; `trackinginterface_cli` is NOT present on this
  GSI image (`/system_ext/bin/trackinginterface_cli`), so the vendor pose CLI section is empty.
- Interpretation: the vendor controller/tracking stack is alive on the GSI, but a controller must be paired
  and awake (BLE/Bluetooth from the headset UI/companion or the vendor pairing API) before full button/stick
  events appear on the Android input device. Not yet tested toggling Bluetooth on or pairing via the Settings
  panel on GSI.

**Hand tracking**
- `IHandTrackingService/default` is registered by trackingservice; tracking dump shows hand state
  `state_translator: CREATED`, `frequency_mode: zero`, `num_frames_received_hand: 0`, `valid_hand_poses: [0,0]`,
  `camera_fps: 0`, `color_camera_initialized: false`, `running_assets_initialized: false`, calibration not
  loaded; `HandTrackingStream` ashmem regions exist.
- All hand-related properties are unset (no `persist.ovr.tracking.handtracking.use_pal`, no device-config
  overrides). This matches the offline finding: hand tracking is gated by the Oculus `PreferencesManager`
  keys `hand_tracking_enabled` / `hand_tracking_opt_in` (v71 Settings -> Hands, route
  `systemux://settings/hands?setting=hands_hand_tracking`), not by system properties, and the tracker
  stays in CREATED/zero-frequency until that preference is enabled through a working preferences stack.
- Next parent step: with the display awake, open the hosted v71 Settings panel -> Hands and toggle hand
  tracking on, then rerun `handtracking_check.sh` and look for non-zero `frequency_mode`, camera fps and
  frame counters. (The v2.10 `hzxr_settingsserver` currently denies per-key permissions for the XR uid and
  `hzxr_prefs.so` breaks PrefStore upgrade, so preference writes to v71 keys still need the XR Preferences
  fix before this can be confirmed.)
