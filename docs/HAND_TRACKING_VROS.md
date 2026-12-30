# Hand tracking VROS control path

## Finding

The runtime does request Hands. The request is not being acknowledged by the
tracking control path: the runtime keeps reporting control status **hands
disabled**, while the tracker remains in `CREATED` with zero hand frames and
zero hand-pipeline FPS. The two preference values are present in their
respective databases, and the runtime logs that its hand-enable bit is already
1. Setting the values again does not start the tracking engine.

The runtime cannot connect to `MrSystemServiceIPCServer` because the newly
staged stock `mrsystemservice` exits with `Unknown device name 24`. Static
tracing ties that value to an unsupported calibration-JSON device name. The
runtime also sees no hand-control acknowledgement. Do not add a guessed
`vros_signal` database row or patch the runtime to pretend tracking started.

## Evidence and call path

The runtime disassembly below is from
`%TEMP%\opencode\hzos_device_test\libvrruntimeservice.so`; virtual addresses
and file offsets match for this binary. The small helper
[`tracking/vros/elf_trace.py`](../tracking/vros/elf_trace.py) can reproduce
string references and instruction windows without a device:

```powershell
python tracking\vros\elf_trace.py "$env:TEMP\opencode\hzos_device_test\libvrruntimeservice.so" `
  --offset 0xced96 --offset 0x12baf3 --offset 0xc50c7 --offset 0xff347 `
  --scan-start 0x400000 --scan-end 0x650000
python tracking\vros\elf_trace.py "$env:TEMP\opencode\hzos_device_test\libvrruntimeservice.so" `
  --around 0x6060f8 --count 60
```

### Runtime request and response

| Runtime address | Evidence | Reading |
| --- | --- | --- |
| `0x6060fc` | Reference to `Setting pref store signal to ` at `0x12b349`. | `ControllerHandsTransitionObserver` is formatting a requested modality for its native input preference-store object. |
| `0x60612c` | Reference to ` expecting response from VROS` at `0xff347`. | The observer is explicitly waiting for a VROS control response. |
| `0x606174` | Calls `0x5569c4` with the store object at `[x19+0x30]` and a string built for the requested modality (`Hands`). | This is a call through the runtime's `InputPreferenceStore` abstraction, not a direct write to a named MemoryBroker region. The callee is indirect/native store code; static disassembly does not reveal its backing transport. |
| `0x606524`, `0x606638` | Update hand-enabled and multimodality state, then dispatch through the store object's vtable. The hand key passed at `0x6065ec` is the `hand_tracking_enabled` suffix in `input_shared_state_hand_tracking_enabled`. | This is runtime input state propagation, separate from merely pre-seeding the persisted boolean. |
| `0x552728`, `0x55283c` | References to `vros_signal` (`0xced96`) and `VROS modality signal ` (`0x12baf3`). | These strings are in the VROS observer/status path. `vros_signal` is not present in the VrDriver preference schema or the captured preference rows; the string alone does not prove a SQLite key. |
| `0x552a0c` | Reads a cached control value at `[x26+0xaa8]`; `1` reaches the enabled branch and `2` reaches the disabled branch. | The status is an explicit control enum, not a bit inferred from whether pose frames happen to exist. |
| `0x552a30`, `0x552a4c` | Logs `Tracking Service reports hands ENABLED` and `New VROS control status: hands enabled`. | Status value `1` is the enabled response. |
| `0x552b0c`, `0x552b28` | Logs `Tracking Service reports hands DISABLED` and `New VROS control status: hands disabled`. | Status value `2` is the disabled response observed on the headset. |
| `0x5e781c`, `0x5e786c`, `0x5e78bc` | `HandTrackingControlInterface.cpp` references. Setters accept interface version `2`; one stores hand state at object offset `+0x68`, another stores multimodality at `+0x6c`; the getter returns these plus two control flags. | This is a dedicated native HandTrackingControl interface. It is distinct from the hand-pose ring. The exact transaction transport is not recoverable from the stripped call sites. |
| `0x541314` | Xref to `Failed to initialize HandTrackingControlInterface!`. The preceding branch skips this log when the returned status bit is set; the failure path logs and cleans up. | This is a concrete runtime-side interface initialization diagnostic. It does not appear in the provided worn-run log excerpts, so those excerpts do not identify interface initialization as the failure. Include it in the next complete log capture. |
| `0x608200` | References `received hand pose data from VROS 10 times without VROS Hands Enabled Status...`. | The runtime has a separate guard for pose data arriving without the control status. The current run is earlier in the pipeline: the tracker dump reports zero hand frames. |

`VROS` is used here as the control/interface name, not as an established Unix
process name. The runtime's status log says the value came from the tracking
service. The shipped `trackingservice` ELF contains both
`oculus.internal.tracking.IHandTrackingService` and
`horizonos.perception.handtracking.IHandTrackingControl`; its
`libhzos_trackinghost.meta.so` dependency registers tracker regions with
MemoryBroker. The runtime's `libtrackingserviceclients.so` exports
`createHandTrackerFbs` and links Binder plus the MemoryBroker client library.
Together these show a control interface and a separate data interface, but do
not prove which exact Binder/RIPC transaction updates the runtime's cached
control enum.

### What “pref store” means here

There are two different layers with similar names:

1. `hand_tracking_enabled`, `hand_tracking_opt_in`, and
   `manual_hand_tracking_request_signal` are persisted PreferencesService
   values. On the current image, `hand_tracking_enabled` is system-scope
   (`scope=0`, `system.db`); the opt-in and manual request are cross-user
   (`scope=2`, `user0.db`).
2. The log phrase “Setting pref store signal to Hands” is emitted by the
   runtime's `ControllerHandsTransitionObserver` and uses its
   `InputPreferenceStore` object. The code passes the modality string through
   that abstraction and then waits for the separate HandTrackingControl
   status. The native store's backing transport is unresolved from this ELF;
   no evidence shows a `vros_signal` row in either database, a file named
   `vros_signal`, or a MemoryBroker region with that name.

The current `SetHandTrackingEnabled to 1 but it is already 1` warning means
the persisted/runtime enable bit is already high. It does not mean the tracker
accepted the hand-mode request. Do not add `vros_signal` to `system.db` or
`user0.db` without finding a schema and reader for it.

## Tracker start gates

The relevant offline artifacts are the supplied
`trackingservice.bin`, `libtrackingengines.so`,
`libtrackingserviceclients.so`, and the three small vendor tracking host/client
libraries in the same temp directory.

- `trackingservice.bin` has `[HANDTRACKINGGLUE] setup`,
  `[HANDTRACKINGGLUE] handleStateChange muxMode=`, `resumeCapability`,
  `suspendCapability`, `startCameras`, `stopCameras`, and
  `system_setting_enabled` strings. Its control/capability glue receives a
  state change before the hand camera/engine path is activated.
- `libtrackingengines.so` has `UnifiedHandBodyEngine::onStartHand`,
  `setNumCamerasHand`, and `Activate requested, enable cameras?` / `Deactivate
  requested, disable cameras?` messages. Engine activation and camera
  configuration are separate from the existence of a `HandTrackingStream`
  mapping.
- The unset property selectors are not a strong current candidate. The
  `trackingservice` property loader at `0x3717a0` reads
  `persist.ovr.tracking.handtracking.use_pal` and
  `persist.device_config.hzos_vendor_native.oculus_mobile_handtracking_pal_data_source`.
  The loader at `0x3719b4` reads
  `persist.device_config.aconfig_flags.perception.hzos.perception.access.flags.hand_tracking_legacy_enabled`
  with a boolean default argument of `1`; the injection selector at `0x3716f8`
  defaults to `0`. With the properties unset, there is no offline basis to
  force PAL or injection mode, and the legacy selector appears enabled by
  default. Leave all of these unset for the first control-path test.
- Parent's live dump has `frequency_mode="zero"`,
  `camera_fps=0.0`, `num_frames_received_hand=0`,
  `running_assets_initialized=false`, and `state_translator="CREATED"`. An
  earlier capture reports four camera IDs at about 60 FPS in SensorService
  and the tracker logs show four hand cameras configured. Those are useful
  signs that the camera/provider stack exists, but they do not prove that
  hand frames reached the UnifiedHandBodyEngine. The current evidence points
  to “not activated / no control acknowledgement” before algorithm work.
- Head pose and 6DoF are live with the MemoryBroker patches in place. That
  makes a general broker-registration failure less likely; it does not prove
  the HAND_TRACKER region's status/control path is correct.

### TrackingApiGlue hand-service registration guard

The `TrackingApiGlue` method at `0x155208` keeps its config-record pointer in
`x24`. At `0x157030` it reads byte `[x24+6]` and branches to `0x1577c4` only
when the byte is zero. The true branch references
`TrackingApiGlue registering HandTrackingService` at `0x157044` and proceeds
into service construction.

The direct call site found is `0x179338`. Its setup names `worldTracking` at
`0x1792ac` and stores `1` to source byte `[sp+4]` at `0x1792c4`. Copy helper
`0x15480c` copies that byte from `[x1+4]` to destination `[x0+6]` at
`0x154834`/`0x15483c`. This traced call therefore supplies `1` to the gate.
It does not read a PAL selector or `trackingservice.cfg` to decide the byte.

The `trackingservice.cfg` name is referenced at `0x38f4e4` by a config loader
which logs the selected file and priority-policy fields such as
`normalPriority` and `computePriority`. It is a thread-priority config, not an
identified hand-service enable file. Do not create or edit it to force hand
registration.

The parent’s service list lacks
`horizonos.perception.handtracking.IHandTrackingControl/default`, which
conflicts with the true byte in the traced construction path. The log names
`HandTrackingService`; its exact relationship to that Binder service name is
not proven by a direct string xref. Capture the registration log and later
`ServiceHost Registering` lines to determine whether the path is skipped, a
different config instance is used, or Binder publication fails after
construction:

```sh
logcat -b all -d | grep -E 'TrackingApiGlue registering HandTrackingService|TrackingApiGlue registering HandTrackingGlue|ServiceHost Registering|IHandTrackingControl|HandTrackingControlInterface'
service list | grep -iE 'handtracking|perception'
```

## Mixed Reality service device-name failure

The parent staged the stock v2.10 `mrsystemservice` and dependencies, but it
exits with `Fatal error: Unknown device name 24.` before it can provide a
usable `MrSystemServiceIPCServer`. Static tracing points to an unknown name
returned by calibration-JSON parsing, rather than a direct system property:

| Address | Evidence | Reading |
| --- | --- | --- |
| `libmrengine.so:0x4d24b4` | Xref to `deviceNameFromCalibrationJson: {}`. | This code path logs a device-name value derived from calibration JSON. |
| `libmrengine.so:0x4d24fc` | Calls `0x227e50` with the extracted string. | `0x227e50` converts the string to the internal device-name enum. |
| `libmrengine.so:0x228704` | Logs `deviceNameEnumFromNameString: device {}={} not supported.` on the no-match path. | The parser did not recognize the input name. |
| `libmrengine.so:0x22871c` | `mov w0, #0x18` before returning from the no-match path. | `0x18` is decimal 24, matching the fatal log. |
| `libmrengine.so:0x542ed0`, table at `0x8202e` | Enum-to-name switch: index 39 returns `AstroHollywood`; index 43 returns `AstroKingsman`; index 44 returns `AstroSeacliff`. | The Quest 2 Hollywood enum is 39 (`0x27`), not 24. |

The exact calibration file path and JSON field name are not recoverable from
these callsites or the repository. Do not guess a path under `/vendor`,
`/odm`, or `/data/misc/mrsystemservice`. The durable fix is for the calibration
JSON producer to return the supported string `AstroHollywood` for this Quest
2. The current fatal log does not include the input string; if the temporary
patch below gets the service past startup, inspect subsequent
calibration/config logs to identify the actual producer and file.

## Ranked fixes and tests

### 1. Temporary Quest 2 fallback for the unknown MR device enum (best next test)

Starting stock `mrsystemservice` is now tested, but it exits before publishing
its RuntimeIPC endpoint. In `libmrengine.so`, change only the unknown-name
fallback from enum 24 to enum 39 (`AstroHollywood`) for a Quest 2 diagnostic.
Add this exact entry to `xr/stage.py`'s existing `CODE_PATCHES` mapping:

```python
"libmrengine.so": [(0x22871c, bytes.fromhex("00038052"), bytes.fromhex("e0048052"))],
```

This replaces `mov w0, #0x18` (`00 03 80 52`) with `mov w0, #0x27`
(`e0 04 80 52`). `libmrengine.so` is staged under `stage/hzlibs/` and loaded
from `/data/local/tmp/hzxr/hzlibs/libmrengine.so` through the `LD_LIBRARY_PATH`
that `hzxr.sh start` supplies. Apply it to that staged copy; do not write to
stock `/odm`. It makes every unrecognized calibration device name look like
Hollywood, so keep this temporary and Quest 2-specific. It is a diagnostic
fallback, not a substitute for fixing the calibration JSON input.

The stock v2.10 service and dependency closure are already staged, and
`hzxr.sh start` launches it before the runtime. Check that it stays alive and
that the broker publishes its endpoint after applying the fallback:

```sh
tail -30 /data/local/tmp/hzxr/mrsystemservice.log
dumpsys oculus.internal.IRuntimeIpcBroker/default | grep -i -A4 -B3 'MrSystemServiceIPCServer'
logcat -b all -d | grep -E 'Unknown device name|AstroHollywood|MrSystemServiceIPCServer|TrackingApiGlue registering HandTrackingService|HandTrackingControlInterface|New VROS control status|Tracking Service reports hands'
dumpsys tracking | grep -E 'frequency_mode|camera_fps|num_frames_received_hand|running_assets_initialized|state_translator'
```

Success means the service remains running, the endpoint appears and connects,
the runtime reports `New VROS control status: hands enabled`, and the tracking
dump advances to a nonzero frequency/frame count. If the service stays up but
the endpoint does not appear, revisit the RuntimeIPC publisher. If the endpoint
appears but hand status stays disabled, focus on `IHandTrackingControl`
publication and the registration logs above.

### 2. Use the manual-request preference only as a diagnostic

The schema contains `manual_hand_tracking_request_signal` as a Boolean
cross-user value (`scope=2`) owned by `com.oculus.systemdriver`; it belongs in
`/data/oculus/preferences/db/user0.db`. The current automatic transition
already sends a Hands request, so this is lower confidence than fixing MR
service startup and checking control-service publication. It can test whether
the manual-request listener reaches the same control path.

Apply before starting `settingsserver`/the runtime (or through a compatible
PreferencesService client that notifies listeners):

```sql
INSERT INTO preference_values (key, current_value)
VALUES ('manual_hand_tracking_request_signal', 'true')
ON CONFLICT(key) DO UPDATE SET current_value=excluded.current_value;
```

Keep the established values as they are:

```text
/data/oculus/preferences/db/system.db  hand_tracking_enabled = true   (scope 0)
/data/oculus/preferences/db/user0.db   hand_tracking_opt_in = true    (scope 2)
/data/oculus/preferences/db/user0.db   multimodal_hands_and_controllers_enabled = false (scope 2)
```

Do not enable multimodality for the first test. Do not seed
`hand_tracking_use_iot`, PAL selectors, or any `vros_signal` row by guess.

### 3. Treat the v71 PreferencesService warning as a separate UI issue

The supplied `lc_worn3.txt` warning is emitted by settingsserver PID 3891
while v71 `com.oculus.panelapp.settings` PID 3223 calls with the old
`vros.preferences.IPreferencesService` descriptor. The running v2.10 daemon
expects `internal.horizonos.os.preferences.IPreferencesService`. This breaks
v71 Settings reads/writes but does not explain the current hand failure after
the two values were seeded directly and the v2.10 runtime reports the enable
bit as already true. If the hosted v71 Hands UI is needed, run a compatible
v71 PreferencesService separately; do not replace the v2.10 service that the
runtime uses.

## Patch decision

The only new patch candidate is the temporary `libmrengine.so` fallback above:
it addresses the confirmed `mrsystemservice` fatal before the runtime can
connect. Do not patch `trackingservice`'s `0x157034` conditional yet; the
traced config constructor already supplies `1`, so forcing it would not explain
the observed missing Binder service. Do not patch the runtime's cached VROS
status, which would make it assume that tracking started. Keep the existing
`libmemorybroker.so` patches as documented in
[`MEMORYBROKER_FIX.md`](MEMORYBROKER_FIX.md).

Best next experiment: patch the staged `libmrengine.so` fallback to enum 39,
confirm `mrsystemservice` survives and publishes `MrSystemServiceIPCServer`,
then check whether trackingservice emits the hand-service registration log and
whether VROS reports hands enabled.
