# Hand tracking VROS control path

## Finding

The runtime does request Hands. The request is not being acknowledged by the
tracking control path: the runtime keeps reporting control status **hands
disabled**, while the tracker remains in `CREATED` with zero hand frames and
zero hand-pipeline FPS. The two preference values are present in their
respective databases, and the runtime logs that its hand-enable bit is already
1. Setting the values again does not start the tracking engine.

The most actionable missing component is the runtime IPC peer named
`MrSystemServiceIPCServer`. The runtime fails to connect to it on the GSI,
then retries while modality transitions time out. Static evidence does not
prove that this peer is the hand-control endpoint, so treat restoring it as a
targeted device experiment. Do not add a guessed `vros_signal` database row or
patch the runtime to pretend that tracking is enabled.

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

## Ranked fixes and tests

### 1. Restore the missing `MrSystemServiceIPCServer` peer (best next test)

The runtime log repeatedly records `MrSystemServiceIPCServer` connection
failure, and the server is absent from the GSI. This happens in the same
runtime session as the modality timeout. It is the strongest concrete missing
platform dependency to test, though static evidence does not prove it owns
the hand-control response.

The v2.10 OTA contains `system_ext/bin/mrsystemservice` and
`system_ext/etc/init/mrsystemservice.rc`. Its stock init stanza is a
`late_start` service running as `system` with `camera` group. The binary
exposes `oculus.internal.IMrSystemService`, camera stream methods, and
`MrEngine_registerSignalCallback`; its ELF has no explicit
`MrSystemServiceIPCServer` or RuntimeIPC library reference. Therefore stage
the complete v2.10 service/dependency closure only as a diagnostic and verify
that it actually registers the missing endpoint. It may instead require a
Meta system-server component that is absent from the GSI.

If adding it in HZOS, stage the OTA files through `xr/stage.py`'s existing
image reader and start it before the v2.10 runtime in `hzxr.sh start`. On the
headset, check the broker and tracker immediately after startup:

```sh
dumpsys oculus.internal.IRuntimeIpcBroker/default | grep -i -A4 -B3 'MrSystemServiceIPCServer'
logcat -d | grep -E 'MrSystemServiceIPCServer|New VROS control status|Tracking Service reports hands'
dumpsys tracking | grep -E 'frequency_mode|camera_fps|num_frames_received_hand|running_assets_initialized|state_translator'
```

Success means the endpoint appears and connects, the runtime reports
`New VROS control status: hands enabled`, and `dumpsys tracking` advances to a
nonzero frequency/frame count. If starting stock `mrsystemservice` does not
register the named endpoint, do not keep changing hand properties; identify
the v2.10 Android system-server publisher for that RIPC name.

### 2. Use the manual-request preference only as a diagnostic

The schema contains `manual_hand_tracking_request_signal` as a Boolean
cross-user value (`scope=2`) owned by `com.oculus.systemdriver`; it belongs in
`/data/oculus/preferences/db/user0.db`. The current automatic transition
already sends a Hands request, so this is lower confidence than restoring the
missing service. It can test whether the manual-request listener reaches the
same control path.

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

No binary patch or preload shim is justified by the present evidence. The
runtime reaches the request path and reports a separate disabled response;
forcing a local status bit would only make the runtime assume that the tracker
started. The stock tracking engine has not yet shown an activation failure
branch with safe replacement bytes. `libmemorybroker.so` patches already
address the shared-region access gates and should remain as documented in
[`MEMORYBROKER_FIX.md`](MEMORYBROKER_FIX.md).

The next device experiment should be the `MrSystemServiceIPCServer` endpoint
test above. It will distinguish a missing platform control peer from a
tracker-engine configuration problem before any binary change is considered.
