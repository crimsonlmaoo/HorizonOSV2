# HZOS XR Shell: HZOS Shell + v71 dock as a world-locked XR panel

HZOS Shell and the real v71 Navigator dock / Library are no longer limited to the flat
2D mirrored display. `xr/flatxr` (the OpenXR client, `com.hzos.flatxr`) has a **shell**
mode that renders the whole HZOS desktop as one world-locked quad in **LOCAL** space,
composited by the v2.10 OpenXR runtime's timewarp/compositor (`XrCompositionLayerQuad`,
`XR_EYE_VISIBILITY_BOTH`), so it has true stereo parallax and stays fixed in the room
while the head moves (6DoF).

## Data path

```
HZOS Shell UI (org.hzos.shell/.XrShellActivity)
   + v71 Navigator dock (SystemUX AnytimeUI panel service)
   + v71 Library / Settings panels (panel services)
        |  drawn into an Android VirtualDisplay created by Shell's PanelSession
        v
VirtualDisplay "HZOS XR shell" (1920x1080, 200 dpi, owned by com.hzos.flatxr)
        |  SurfaceFlinger output layer "Display N name=HZOS XR shell"
        v
XrSwapchain surface (xrCreateSwapchainAndroidSurfaceKHR, 1920x1080)
        |  XrCompositionLayerQuad: pose (0, 0, -1.8) m, 1.9 x 1.07 m, LOCAL reference space
        v
v2.10 VrRuntimeService compositor -> both eyes (stereo, world-locked)
```

- `FlatXrActivity` receives `--ez shell true` (in addition to `world=true` when started
  from the HZOS Shell dock pill). `flatxr.cpp` enables
  `XR_KHR_android_surface_swapchain` (this runtime enumerates it: `swapchain=1`),
  creates the surface-backed swapchain exactly like desktop mode, and submits **one**
  quad from `onQuadSurface`. In shell mode the reference space is `LOCAL` (-Z forward,
  +Y up) and the quad is 1.9 m wide, 16:9 (1.9 x 1.06875 m). `g.world = world || shell`,
  so the 6DoF head-pose log `head pose in LOCAL ...` is emitted every 300 frames too.
  This runtime's `LOCAL` space is **not** reset per session (the pose at frame 0 was
  already rotated ~110 deg / offset 16 cm from identity after a runtime that started on
  a desk), so the panel is not placed at a fixed LOCAL spot: on the first frame with a
  valid head pose, `flatxr.cpp` reads the head pose in `LOCAL` via
  `xrLocateSpace(headSpace, view, predictedDisplayTime)`, takes its yaw only, and
  world-locks the upright quad 1.8 m directly ahead at eye level
  (`pos = head + (-sin yaw, 0, -cos yaw) * 1.8`, `quat = yaw about +Y`). Launched from
  the dock while wearing the headset, the panel therefore opens straight in front of the
  viewer and then stays fixed in the room; log line
  `XR shell anchored 1.8 m ahead: head=(...) yaw=.. deg pos=(...)`.
- `FlatXrActivity.onQuadSurface` creates `VirtualDisplay "HZOS XR shell"` with flags
  `PUBLIC | OWN_CONTENT_ONLY | TRUSTED` (`TRUSTED` = `1 << 10`, system API). It then starts
  `org.hzos.shell/.XrShellActivity` on that display with
  `ActivityOptions.makeBasic().setLaunchDisplayId(displayId)` and
  `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_MULTIPLE_TASK`.
  - `PUBLIC` normally makes DisplayManagerService add `AUTO_MIRROR`, which requires
    `CAPTURE_VIDEO_OUTPUT` for non-system apps; `OWN_CONTENT_ONLY` clears `AUTO_MIRROR`
    again, so the data app can create the display.
  - `TRUSTED` skips the untrusted-display check that otherwise only admits activities
    with `FLAG_ALLOW_EMBEDDED`; it needs `android.permission.ADD_TRUSTED_DISPLAY`
    (signature), which `FlatXr` holds because it is signed with the GSI platform key.
- `ui/hzos-shell`: `ShellActivity` is no longer `final`; `XrShellActivity extends
  ShellActivity` is an exported, standard-launch-mode activity with the same
  configChanges/landscape settings, **not** a HOME activity. `ShellActivity` detects
  `getDefaultDisplay().getDisplayId() != Display.DEFAULT_DISPLAY` (`xrHost`):
  - HZOS Shell already chooses one pane when display width < 2400 px, so on the
    1920x1080 virtual display it lays out one pane (`panes=1 display=1920x1080
    panel=Rect(313, 93 - 1606, 901) dpi=202 xrHost=N`).
  - The **HZOS XR** pill above the dock is hidden when `xrHost` (no nested XR shell
    from inside the XR panel).
  - The dock pill on the main display still routes through `launchFlatXrFromDock` /
    `launch()` / `openApp()`, which adds `shell=true` (and the existing `world=true`)
    and logs `launching HZOS Flat XR in XR shell mode (shell=true)`.
- `hzxr.sh client shell` starts FlatXr with `--ez shell true`; the Library's
  **HZOS Flat XR** tile still starts the world-locked test cards (`world=true` only).

## Secondary-display feature (required for launching onto the VirtualDisplay)

Android 14 `TaskLaunchParamsModifier.getPreferredLaunchTaskDisplayArea()` asks
`ActivityTaskManagerService.mSupportsMultiDisplay`, which is
`PackageManager.hasSystemFeature(FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)` and is
read once in `ActivityTaskManagerService` construction. Lineage's GSI does **not**
ship `android.software.activities_on_secondary_displays`, so
`ActivityOptions.setLaunchDisplayId(N)` was silently rerouted to display 0 in the first
test (the activity started, but on the default display: `HzosShell: panes=2
display=3664x1920`, `Display #0` held the task).

Fix (runtime/OS compatibility patch, local testing only):

- `xr/stage.py` stages
  `artifacts/xr/stage/system_etc_permissions/android.software.activities_on_secondary_displays.xml`:
  ```xml
  <permissions>
      <feature name="android.software.activities_on_secondary_displays" />
  </permissions>
  ```
- `hzxr.sh install` copies it to `/data/local/hzos/multidisplay.xml` (the DSU system
  ext4 image is 100 % full: a new file in `/system/etc/permissions` is created with
  0 bytes even though `df` shows 16 MB "available") and creates a fast, inline symlink
  `/system/etc/permissions/android.software.activities_on_secondary_displays.xml ->
  /data/local/hzos/multidisplay.xml` (33-character target fits the inode inline; no
  data block needed). SELinux is permissive on this bring-up image.
- The feature is read at package-manager scan time, so **reboot** after `hzxr.sh
  install`; `pm list features | grep activities_on_secondary` then reports
  `feature:android.software.activities_on_secondary_displays`. On this image the
  existing `hzxr.sh restart` (`stop; start`) is not a reliable substitute because
  `apexd` is a disabled one-shot in the v137 boot image and system_server waits on
  `apexservice`; a full DSU reboot (`boot_kernel_gsi.py` flow) is the known-good path.

### `public.libraries.txt` re-install fix (found while re-running `hzxr.sh install`)

The old install block stripped only the two `# HZOS XR public libraries` marker
lines from `/system/etc/public.libraries.txt` before appending the HZOS libraries
again. Every install therefore added ~20 duplicate lines; after many runs the 100 %
full `/system` ext4 could no longer grow the file and truncated it at 12288 bytes in
the middle of `libhzos_reportstatsevent.meta.so` (the first copy was still complete,
so existing apps kept working, but one `app_process` start aborted with
`Error preloading public library ...`). `hzxr.sh install` now rebuilds the file as
the GSI base lines + exactly one HZOS block (awk removes any previous line whose first
token is a staged HZOS library name). On the device the file was rewritten to the
canonical 53 lines / 1326 bytes and `am get-current-user` / `pm` run cleanly.

## Device verification (2026-12-30/31, Quest 2 1WMHHB66CG1417, GSI + `hzxr.sh start`)

Both entry points were verified on the booted GSI with the v2.10 runtime running:

1. `am start -n com.hzos.flatxr/.FlatXrActivity --ez shell true` (same as
   `hzxr.sh client shell`):
   - `FlatXr: nativeStart desktop=0 world=0 shell=1`
   - `FlatXr: enabling 2 extensions (create_instance=0 gles=1 swapchain=1)`
   - `FlatXr: xrCreateSwapchainAndroidSurfaceKHR: 0`
   - `FlatXr: virtual display id: 6 (shell)`
   - `FlatXr: launched org.hzos.shell/org.hzos.shell.XrShellActivity on display 6`
   - `ActivityTaskManager: START u0 {flg=0x18000000 cmp=org.hzos.shell/.XrShellActivity}
     ... TaskInfo{... displayId=6 ...}`
   - `HzosShell: panes=1 display=1920x1080 panel=Rect(313, 93 - 1606, 901) dpi=202 xrHost=6`
   - `HzosShell`: `LIBRARY configure ... layerVisibility #main 1`, `loading complete`;
     `ANYTIME configure ... layerVisibility #main 1` (real v71 Library + Navigator dock)
   - `FlatXr: session state 5` (focused), `frame 0, shouldRender=1, xrEndFrame=0, quads=1`,
     `head pose in LOCAL: result=0 flags=0x7 pos=(...) quat=(...)`,
     `XR shell anchored 1.8 m ahead: head=(...) yaw=.. deg pos=(...)`,
     `XR shell panel: LOCAL pos=(...) quat=(...) size 1.9x1.07 m`
   - `dumpsys activity activities`: `Display #6` top resumed
     `org.hzos.shell/.XrShellActivity t266`; `Display #0` top `com.hzos.flatxr/.FlatXrActivity`.
   - `mWakefulness=Awake` (`svc power stayon true` while viewing).
2. From the dock: HZOS Shell on display 0 with the v2.10 runtime up, `input tap` on the
   **HZOS XR** pill (916, 1735 on 3664x1920):
   - `HzosShell: launching HZOS Flat XR in XR shell mode (shell=true)`
   - `HzosShell: launching HZOS Flat XR with world=true`
   - `FlatXr: nativeStart desktop=0 world=1 shell=1`
   - `virtual display id: 11 (shell)`, `launched ... on display 11`, `panes=1 ...
     xrHost=11`, frames/quads as above, session focused, `mWakefulness=Awake`.

Known limits: the panel anchors on the first valid head pose after the session opens,
so it is centred in front of the viewer when launched from the dock while wearing the
headset (an `am start` while the headset rests on a desk anchors it to the desk
orientation; relaunch while wearing it to re-centre). The XR quad has no input pipeline
yet (Android touches are not injected from OpenXR/controller rays), and exiting FlatXr
still leaves the runtime presentation window black until `hzxr.sh stop; hzxr.sh start`.
Hand tracking and controllers remain as documented in `docs/HAND_TRACKING_VROS.md`.
