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
        |  drawn into Android VirtualDisplay 20 "HZOS XR shell" (1920x1080, 200 dpi)
        v
SurfaceTexture (Java, created by FlatXrActivity; SurfaceFlinger composites onto its Surface)
        |  updateTexImage() on the render thread -> EGLImage -> GL_TEXTURE_EXTERNAL_OES
        v
flatxr.cpp fragment shader (samplerExternalOES) draws a full-screen quad into
the OpenXR GL swapchain (xrCreateSwapchain / xrAcquireSwapchainImage, GL_SRGB8_ALPHA8)
        |  XrCompositionLayerQuad: upright yaw-only orientation, placed 1.8 m ahead of
        |  the launch head pose at eye level, world-locked in LOCAL reference space
        v
v2.10 VrRuntimeService compositor -> both eyes (stereo, world-locked)
```

- `FlatXrActivity` receives `--ez shell true` (plus `world=true` when started from the
  HZOS Shell dock pill). In `onCreate`, shell mode creates
  `new SurfaceTexture(false)` (detached, 1920x1080), wraps it in `new Surface(shellTexture)`,
  creates `VirtualDisplay "HZOS XR shell"` on that Surface with flags
  `PUBLIC | OWN_CONTENT_ONLY | TRUSTED` (`TRUSTED` = `1 << 10`, system API), logs
  `virtual display id: N (shell)`, passes the SurfaceTexture to native
  (`nativeSetShellTexture`) and starts `org.hzos.shell/.XrShellActivity` on the display
  with `ActivityOptions.makeBasic().setLaunchDisplayId(displayId)` and
  `FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_MULTIPLE_TASK`.
  - `PUBLIC` normally makes DisplayManagerService add `AUTO_MIRROR`, which requires
    `CAPTURE_VIDEO_OUTPUT` for non-system apps; `OWN_CONTENT_ONLY` clears `AUTO_MIRROR`
    again, so the data app can create the display.
  - `TRUSTED` skips the untrusted-display check that otherwise only admits activities
    with `FLAG_ALLOW_EMBEDDED`; it needs `android.permission.ADD_TRUSTED_DISPLAY`
    (signature), which `FlatXr` holds because it is signed with the GSI platform key.
- `flatxr.cpp` shell mode uses the normal GL swapchain path (same as the test card),
  **not** `xrCreateSwapchainAndroidSurfaceKHR`:
  - In `createShellRenderer` (called from `createSession` after `createEgl` made the
    render thread's ES3 context current): creates a `GL_TEXTURE_EXTERNAL_OES`
    texture, compiles the full-screen `samplerExternalOES` shader
    (`GL_OES_EGL_image_external_essl3`), and calls the SurfaceTexture's
    `attachToGLContext(texName)` via JNI on the render thread.
  - Each frame in `drawShell`: calls `SurfaceTexture.updateTexImage()` on the render
    thread (acquires the latest SurfaceFlinger-composited frame and binds it as the
    external texture), acquires a GL swapchain image, draws the full-screen textured
    quad, releases the image. UV `v=0` is the buffer's top row, mapped to the top of
    the panel, so the shell is upright.
  - Every 300 frames it logs
    `shell frame N: image I sample mean=.. pixels_max=.. glError=0x0` (a 64-pixel
    readback from the composed swapchain image). `debug.hzos.xr.shell_dump=1` makes it
    dump one full 1920x1080 bottom-up RGBA frame to
    `/data/user/0/com.hzos.flatxr/cache/flatxr_shell_frame.rgba` at frame 300.
  - The panel is anchored on the first valid head pose: `xrLocateSpace(headSpace, view,
    predictedDisplayTime)` gives the head in `LOCAL`; only its yaw is used, and the
    upright quad is placed 1.8 m ahead at eye level
    (`pos = head + (-sin yaw, 0, -cos yaw) * 1.8`, `quat = yaw about +Y`), then stays
    fixed in the room (`XR shell anchored 1.8 m ahead: ...`).
- `ui/hzos-shell`: `ShellActivity` is no longer `final`; `XrShellActivity extends
  ShellActivity` is an exported, standard-launch-mode activity with the same
  configChanges/landscape settings, **not** a HOME activity. `ShellActivity` detects
  `getDefaultDisplay().getDisplayId() != Display.DEFAULT_DISPLAY` (`xrHost`):
  - HZOS Shell already chooses one pane when width < 2400 px, so on the 1920x1080
    virtual display it lays out one pane (`panes=1 display=1920x1080
    panel=Rect(313, 93 - 1606, 901) dpi=202 xrHost=N`).
  - The **HZOS XR** pill above the dock is hidden when `xrHost` (no nested XR shell
    from inside the XR panel).
  - The dock pill on the main display still routes through `launchFlatXrFromDock` /
    `launch()` / `openApp()`, which adds `shell=true` (and the existing `world=true`)
    and logs `launching HZOS Flat XR in XR shell mode (shell=true)`.
- `hzxr.sh client shell` starts FlatXr with `--ez shell true`; the Library's
  **HZOS Flat XR** tile still starts the world-locked test cards (`world=true` only).

## Why not `xrCreateSwapchainAndroidSurfaceKHR` (first attempt, black panel)

The first implementation reused the descriptor's `desktop` path: create a
surface-backed swapchain through `xrCreateSwapchainAndroidSurfaceKHR` and hand the
returned Android Surface to the VirtualDisplay. The runtime accepted it
(`swapchain=1`, `xrCreateSwapchainAndroidSurfaceKHR: 0`, `CreateAndroidSurfaceSwapChainGLES`),
but it rendered **black**. Logcat showed why, in pid of `com.oculus.vrruntimeservice`:

```
W/HzosXrShim: SurfaceTexture::updateTexImage(long,long) stubbed
W/HzosXrShim: SurfaceTexture::getCurrentBuffer(int*) stubbed
```

`libvrruntimeservice.so` calls `ASurfaceTexture_create/updateTexImage2/...`, which on
this image resolve to `libhzos.meta.so`'s bundled implementation (HorizonOS's older
`android::SurfaceTexture` ABI: `updateTexImage(long, long)` and
`getCurrentBuffer(int*)`). Android 14's `SurfaceTexture` (in `libnativedisplay.so`) no
longer exports those entry points, so `xr/shim/xrshim.cpp` stubbed them to return
`INVALID_OPERATION` / null. The runtime's swapchain surface therefore never got a
texture image. Worse, its frame path requires `ASurfaceTexture_getCurrentHardwareBuffer`
(`GraphicBuffer::toAHardwareBuffer`) to be non-null before submitting a frame, so a
stub cannot make that path work without reconstructing the old GraphicBuffer ABI.
The GL-swapchain + Java `SurfaceTexture` path above uses only current Android 14 APIs
(Android's own Java SurfaceTexture is the real GLConsumer) and the runtime's normal GL
swapchain path, which was already proven by the test-card quad.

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
   `hzxr.sh client shell`) with the final GL path:
   - `FlatXr: nativeStart desktop=0 world=0 shell=1`
   - `FlatXr: virtual display id: 17 (shell)`,
     `launched org.hzos.shell/org.hzos.shell.XrShellActivity on display 17`
   - `FlatXr: enabling 1 extensions (create_instance=0 gles=1 swapchain=0)`,
     `xrCreateSwapchain: 0`, `xrEnumerateSwapchainImages: 0`
   - `FlatXr: shell GL renderer ready: external texture 4 program 3 glError=0`
   - `HzosShell: panes=1 display=1920x1080 panel=Rect(313, 93 - 1606, 901) dpi=202 xrHost=17`;
     v71 Library `layerVisibility #main 1` / `loading complete`, AnytimeUI dock
     `layerVisibility #main 1`
   - `FlatXr: XR shell anchored 1.8 m ahead: head=(0.245, -0.147, -0.132) yaw=78.4 deg
     pos=(-1.516, -0.143, -0.493)`
   - `FlatXr: shell frame 0/300/600/...: image 0 sample mean=169.4 pixels_max=255 glError=0`
     (composed swapchain image is non-black)
   - `dumpsys activity activities`: `Display #17` top resumed
     `org.hzos.shell/.XrShellActivity t273`; `Display #0` top
     `com.hzos.flatxr/.FlatXrActivity`.
   - Frame dump with `debug.hzos.xr.shell_dump=1`: the 1920x1080 composed panel shows
     the environment background, the v71 Library Applications page (All (19) with HZOS
     Windows/Phone/Notes/Music/... tiles) and the real v71 Navigator dock bar (profile,
     clock 3:12, wifi/battery, bell, loading dots, Store/Library/... icons), upright
     (saved as `evidence/xr-shell-frame.png`).
2. From the dock (earlier surface-swapchain build, same Java/Activity plumbing):
   tapping the **HZOS XR** pill logged
   `HzosShell: launching HZOS Flat XR in XR shell mode (shell=true)`,
   `HzosShell: launching HZOS Flat XR with world=true`,
   `FlatXr: nativeStart desktop=0 world=1 shell=1`, `virtual display id: 11 (shell)`,
   `launched ... on display 11`, `panes=1 ... xrHost=11`, `displayId=11` in the
   transition, session focused, `mWakefulness=Awake`.

Known limits: the panel anchors on the first valid head pose after the session opens,
so it is centred in front of the viewer when launched from the dock while wearing the
headset (an `am start` while the headset rests on a desk anchors it to the desk
orientation; relaunch while wearing it to re-centre). The XR quad has no input
pipeline yet (Android touches are not injected from OpenXR/controller rays), each
launch leaves the previous `XrShellActivity` task in the background (its panels stay
alive until `am force-stop org.hzos.shell`), and exiting FlatXr still leaves the
runtime presentation window black until `hzxr.sh stop; hzxr.sh start`. Hand tracking
and controllers remain as documented in `docs/HAND_TRACKING_VROS.md`.
