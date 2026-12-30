# XR bring-up on the HZOS GSI

Goal: a flat screen that stays fixed in view while the head moves. There are two ways to get it, and both are staged:

- **Test 0, no XR runtime.** `FlatStereo` has SurfaceFlinger draw the desktop once per eye. Quick, but without lens correction.
- **Tests 1 to 5, the real runtime.** The headset's own v2.10 `VrDriver` (Meta's compositor), then a small OpenXR client.

Evidence tags: **[D]** seen on the headset, **[V]** verified offline in the binaries, **[I]** inferred, **[?]** needs the
device. Background is in `VRSHELL_RUNTIME.md` (this is its E6).

## Status

| Test | Result |
| --- | --- |
| 0, flat stereo | **Works [D]**: same desktop in both eyes (`artifacts/device-tests/xr-flat-1.png`) |
| 1, install | **Works [D]**, after the remount, permission and `apexd` fixes that are now in the scripts |
| 2, runtime | **[D]** The broker stays up, the runtime connects, `CompositorServer` starts and `HzosXrSurface` creates `vsync_kick`. ActivityManager then killed it, because init held the main thread for about 23 s (limit 20 s). Fixed offline, not re-tested |
| 3 to 5 | Not reached |

## How the v2.10 runtime works

```text
OpenXR app
  dlopen VrDriver.apk!/lib/arm64-v8a/libopenxr_forwardloader.so   xrNegotiateLoaderRuntimeInterface
    Java: com.oculus.systemdriver DriverLoader -> libvrapiimpl.so, inside the app's process
      RIPC (libripcclient.oculus.so) -> runtimeipcbroker -> com.oculus.vrruntimeservice
        libvrruntimeservice.so: lens distortion and timewarp on its own GPU context
          libossdk.oculus.so -> /system_ext/lib64/libosndk.lazy.so -> SurfaceFlinger layer "vr_compositor"
```

- `VrRuntimeService.onCreate` does all the work in `nativeInitVrRuntimeService`. It binds to nothing (`onBind` returns
  null); clients find it through the broker. The service is exported and can be started with `am`. [V]
- **The APEX does not have to be activated.** `active_runtime.aarch64.json` only points at `VrDriver.apk` inside it. The
  APK carries its own native libraries, so it is installed as a normal package and the client opens it from there. The
  one library left behind, `libmrservice_plugin.so`, belongs to tracking. `hzxr.sh apex` can still mount the payload. [V]
- Required binder names: `PreferencesService`, `vrfocus`, `oculus.internal.IRuntimeIpcBroker/default`. Also wanted:
  `vrdevice`, and `runtimeipchelper` (starts the service on demand, reports the current user).

### Problems found, and the fix for each

| Problem | Fix |
| --- | --- |
| **Clean linking was not enough.** Stock `libosndk.lazy.so` reserves stack for Meta's `SurfaceComposerClient::Transaction`; the GSI's constructor writes past it and would corrupt the stack [V] | `shim/osndk_surface.cpp` replaces the surface code, about 9 methods, and calls only exported `libgui` functions |
| 8 symbols missing, plus 2 for tracking clients [V] | `shim/xrshim.cpp`, and v2.10's own `libfmq.so`. Nine libraries get a `DT_NEEDED` on them, because `LD_PRELOAD` does not reach apps |
| `runtimeipcbroker` jumps through a null pointer in `connect()` [D]. It calls `IPackageManagerNative` slot `+0x90`, `getVersionNameForPackage`, one of three methods Meta appended to that AIDL [V] | `CODE_PATCHES` in `stage.py` turns one `cbz` at `0x7cac` into `b`, taking the stock "Cannot get package_native service" branch. The client version stays empty |
| Native init takes about 23 s inside `onCreate`, and ActivityManager kills the service at 20 s [D] | `xr/runtime/AsyncRuntimeAppFactory.java` replaces the manifest's `appComponentFactory` and runs the stock `onCreate` on a `HandlerThread`. The component name and stock bytecode are unchanged |
| The runtime's process name differs from its package, so preferences were denied [D] | `xrshim.cpp` maps pid to uid to package, and answers `PermissionCache::checkCallingPermission` for root, system and the runtime |
| No app schema is ever registered, so each preference key is denied and the runtime retries in a loop [D] | `shim/prefs.cpp`, preloaded into the v2.10 `settingsserver` only, grants the per-key lookup. The caller check above still applies |
| Meta composes through its "Strata" service by default [V] | `persist.oculus.strata.disable=true`, Meta's own switch to SurfaceFlinger |
| Only `ACCESS_SURFACE_FLINGER` holders may create a top-level layer | `VrDriver.apk` is signed with the AOSP platform test key, which the GSI uses [V] |
| Meta's framework classes are not on the GSI boot classpath | The v2.10 `com.oculus.os.platform` and `hzos-framework` dex files are added to the APK |
| Oculus permissions are undefined, so the daemons would deny the runtime | `HzosXrPermissions.apk` defines them at `signature` level, except the three HZOS Shell already declares |
| `ro.product.model` is not `Quest 2` on the GSI [D], and the runtime's device check reads it [I] | `setro` changes it in memory until reboot; `restart` and `start` run it |
| `runtimeipchelper` lives in Meta's `system_server` | `RuntimeIpcHelper.java`, which starts only `com.oculus.systemdriver` |

`log.so`, `fmq.so` and `lazy.so` are intentional names. ELF files can be patched in place only with strings they already
contain, and these are the tails of `liblog.so`, `libfmq.so` and `libosndk.lazy.so`.

## Build (offline)

```powershell
python xr\stage.py                              # everything, a few minutes; or: libs, apks, tools
python -m unittest discover -s xr\tests
```

Output is `artifacts\xr\stage\` (57 MB, ignored) and `artifacts\xr\link_report.json`. The first run downloads two public
inputs: the AOSP platform test key (checked against the GSI's certificate) and the Khronos OpenXR headers.

## Device tests, in order

Stop at the first surprise and keep `adb logcat -b all -d`. `$S` is `/data/local/tmp/hzxr/tools/hzxr.sh`.

```powershell
adb root
adb shell mkdir -p /data/local/tmp/hzxr
adb push artifacts\xr\stage\tools artifacts\xr\stage\system_ext artifacts\xr\stage\system_etc /data/local/tmp/hzxr/
$S = "/data/local/tmp/hzxr/tools/hzxr.sh"
```

### Test 0: flat screen without a runtime

```powershell
adb shell sh $S flat
adb shell "dumpsys SurfaceFlinger --list | grep hzos_flat"
adb shell sh $S flat-stop
```

Expect `flat stereo is on`, four `hzos_flat_stereo*` layers, and the same desktop in both eyes on black, fixed to the head.
If the images do not fuse, tune `shift=` (pixels towards the nose, may be negative), then `scale=` and `y=`, for example
`flat scale=0.32 shift=40`. Slight curvature at the edges is normal. Nothing is installed.

### Test 1: install

```powershell
adb install -r artifacts\xr\stage\apks\HzosXrPermissions.apk     # must come first
adb install -r artifacts\xr\stage\apks\VrDriver-hzos.apk
adb install -r artifacts\xr\stage\apks\FlatXr.apk
adb shell sh $S install
```

Then restart Android **without leaving the GSI**, because a full reboot returns to stock. Use the script rather than a bare
`stop; start`: that leaves `apexd` stopped and `system_server` hangs waiting for `apexservice` [D].

```powershell
adb shell sh $S restart
adb shell sh $S check
```

Expect only `ok` lines, `ACCESS_SURFACE_FLINGER: granted=true`, and `ro.product.model` equal to `Quest 2`.
After changing only staged files, push them again, run `install`, then `stop` and `start`; no restart is needed unless a
public library list changed. `install` needs about 30 MB in `system_ext`, never overwrites a file it did not create, and `uninstall` removes exactly
what it added.

### Test 2: does the runtime load?

```powershell
adb logcat -c
adb shell sh $S start
adb shell "logcat -d | grep -iE 'nativeInitVrRuntimeService|HzosXrSurface|UnsatisfiedLink|cannot locate|FATAL|DEBUG  '"
```

`start` replaces the v71 `settingsserver`/`vrfocusserver` with the v2.10 ones, with a separate preferences database.
Expect each service to be `found`, a stable `com.oculus.vrruntimeservice` pid, and in order:
`HzosXrRuntime: stock onCreate started off the main thread`, `Initializing RuntimeIPC`, `Initialize ClientMgr`, `Initializing CompositorServer`, `rssdkServer->FinalizeServer`. The broker
should log `Cannot get package_native service` (that is the patch) and then `Connection established`.

### Test 3: does the compositor reach the display?

```powershell
adb shell sh $S status
adb shell "dumpsys SurfaceFlinger | grep -A12 vr_compositor"
```

Expect `HzosXrSurface: createSurface 'vr_compositor' WxH`, `created 'vr_compositor'`, and a `vr_compositor` layer. The
display probably goes black, since the layer covers the desktop. **This is the first real milestone.** The surface may only
be created once the headset is worn or a client connects [?], so if it is missing, continue to test 4 before digging.

### Test 4: OpenXR test card

```powershell
adb shell sh $S client
```

Expect in `logcat -s FlatXr`: `xrCreateInstance: 0`, `xrCreateSession: 0`, `session state 2`, `xrBeginSession: 0`, then
`frame 300, shouldRender=1, xrEndFrame=0`. In the headset: colour bars in a white frame with a moving white block, fixed to the
head. Wear the headset, or cover the proximity sensor; the session may otherwise stay idle.

### Test 5: Android on the head-locked screen

```powershell
adb shell sh $S client desktop                  # logs "virtual display id: N"
adb shell am start --display N -n <package/activity>
```

### Back to normal

`adb shell sh $S stop` restores the v71 daemons and their database. `ro.vros.build.version=210` stays set until reboot and can
change how v71 apps behave, so do not judge v71 panels in the same session. `HZXR_KEEP_VERSION=1` skips setting it.

## Failure matrix

| Symptom | Likely cause | Next step |
| --- | --- | --- |
| Test 0: `mirrorDisplay failed` | Not root, or the display is off | `adb root`, wake the device |
| `INSTALL_FAILED_DUPLICATE_PERMISSION` | Another package defines one of the permissions | The message names it. Exclude it in `requested_permissions()`, as is done for `READ_FOCUS_STATE` |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | A differently signed copy is installed | `adb uninstall` that package |
| `library "libhzos.meta.so" not found` | Zygote has not re-read the public library lists | `restart`, then `check` |
| `cannot locate symbol` | Library differs from the staged set | Compare with `link_report.json`; look for files `install` reported as `kept existing` |
| Framework hangs after `stop; start` | `apexd` was not restarted | `adb shell start apexd` |
| `connectInfo invalid`, `ipc_Initialize FAILED: 1` | The broker is down | `status`; look for a broker tombstone. The installed file must match `stage_manifest.json` |
| SIGSEGV with a tiny `pc` straight after an interface call | Another method Meta added to an AOSP AIDL | Find the slot with `xr/tools/fn.py` at the tombstone's `lr`, then add to `CODE_PATCHES` |
| `NoClassDefFoundError` | A class from another Meta jar | Add the jar to `FRAMEWORK_JARS`, rebuild `apks` |
| `Timeout executing service` for VrRuntimeService | The old APK is still installed | `logcat -s HzosXrRuntime` must show `started off the main thread`; reinstall `VrDriver-hzos.apk` |
| `register listener denied due to lack of permission` still spins | `hzxr_prefs.so` is not loaded | Look for `HzosXrPrefs: per-key permission lookup overridden`; push, `install`, `stop`, `start` |
| `make sure app key is defined` | The key itself is missing from the database, a different check | Harmless unless it spins; note the keys |
| Hangs before `Initialize ClientMgr` | Waiting for a binder service | `debuggerd -b $(pidof com.oculus.vrruntimeservice)` |
| Broker: `Unable to determine unique package` | It cannot map the caller's uid to a package | Check `pm list packages -U com.oculus.systemdriver` |
| `SurfaceFlinger refused the surface`, or no layer listed | `ACCESS_SURFACE_FLINGER` not granted | Reinstall the staged APK, run `check` |
| No `HzosXrSurface` line, but a `SurfaceForger` or Strata error | Strata path selected | `getprop persist.oculus.strata.disable` must be `true`; restart the runtime |
| `Unsupported device` | `ro.product.model` is not `Quest 2` | `tools/setro ro.product.model "Quest 2"`, then restart the runtime |
| Layer exists, picture frozen or black | Front-buffer mode with this SurfaceFlinger | `setprop debug.hzos.xr.shared_buffer 0`, restart. Then try `auto_refresh 0` |
| Picture rotated or in one half | Panel orientation | Note the `createSurface` size, take a photo |
| Session never leaves state 1 | Focus or proximity | `dumpsys vrfocus`, wear the headset |
| Crash in `Surface` during test 5 only | Stock RIPC library builds a `Surface` with Meta's object size | Known remaining ABI risk; keep the tombstone |
| `waiting for display`, vsync timeouts | Panel off or no vsync source | `input keyevent KEYCODE_WAKEUP`, retry |

## Risks and unknowns

- `start` waits up to 60 s for `HzosXrRuntime: stock onCreate finished`. About 10 s of that is `WarpThreadInit` waiting for a
  first vsync, which an idle display does not produce [I].
- Meta also inserted a method into `IPermissionController` at `+0x38`. The call sites that could be resolved use `+0x20` and
  `+0x30`, which match the GSI [V]. `vrfocusserver` keeps its interface pointers, so its later calls were not all traced [?].
- Tracking is not needed for a head-locked quad in principle, but the runtime may refuse a session without it [?].
- Three stock libraries still build `libgui` objects from Meta's headers: `libhzos.meta.so` (`SurfaceTexture`),
  `libosndk.libripcmanager.lazy.so` and `libsurfaceforge.so` (`Surface`). The basic path is not expected to use them [I].
- Stock compositor threads use Meta-only real-time scheduling permissions. Expect dropped frames at first.
- With no calibration data in the GSI's `/data`, the runtime should fall back to its default lens mesh [I].
- Anyone can sign with the AOSP test key, so this is only for the one-shot test GSI.

## Files

| Path | Purpose |
| --- | --- |
| `xr/stage.py` | Extract, patch, link-check, repackage and sign |
| `xr/elfpatch.py` | In-place `DT_NEEDED`/`SONAME` edits |
| `xr/runtime/` | Off-main-thread start of the runtime service, with a compile-time stub |
| `xr/shim/` | Missing symbols; replacement surface manager; `setro` |
| `xr/java/` | `FlatStereo` (test 0), `RuntimeIpcHelper` |
| `xr/flatxr/` | OpenXR test client; needs no OpenXR loader |
| `xr/scripts/hzxr.sh` | On-device control script |
| `xr/tools/` | `ota_get.py`, `dexview.py`, `fn.py` for further analysis |
