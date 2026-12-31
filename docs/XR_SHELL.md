# HZOS XR Shell: movable v71 shell panel + dock bar as world-locked XR widgets

HZOS Shell and the real v71 Navigator dock / Library are no longer limited to the flat
2D mirrored display. `xr/flatxr` (the OpenXR client, `com.hzos.flatxr`) has a **shell**
mode that renders the HZOS desktop as **two separate world-locked quads** in **LOCAL**
space, composited by the v2.10 OpenXR runtime's timewarp/compositor
(`XrCompositionLayerQuad`, `XR_EYE_VISIBILITY_BOTH`):

- **v71 shell widget** — the v71 Library / Settings panel (`XrShellActivity` content,
  sub-rect `x=313 y=93 1293x808` of the 1920x1080 frame) plus a FlatXr-drawn 44 px
  grab strip above it (`x=313 y=49 1293x852` sampled), 1.70 x 1.12 m.
- **dock widget** — the real v71 Anytime dock bar (`y=927..1080`, full width) plus a
  FlatXr-drawn 26 px grab strip above it (`y=901..927`), 2.00 x 0.186 m.

Each widget has its own pose in `LOCAL` space. Once the head pose is roughly level
(`|forward.y| < 0.65`; a headset resting face-down has a nearly vertical forward vector
whose yaw is noise, so it stays on fallback poses `(0, 0.02, -1.8)` / `(0, -0.683, -1.8)`
until then), both widgets are placed 1.8 m ahead of that pose at eye height (panel centre
+0.02 m, dock centre -0.683 m, so the dock floats below the panel). They have true
stereo parallax and stay world-locked while the head moves. Both are **movable in XR** by
grabbing their title strip with Volume Down (see below); the v71 shell's canyon
background is no longer shown as a flat 16:9 screen — only the widget sub-rects are
sampled by the composition layers.

## Data path

```
HZOS Shell UI (org.hzos.shell/.XrShellActivity, 1920x1080 on VirtualDisplay "HZOS XR shell")
   + v71 Navigator dock (SystemUX AnytimeUI panel service)
   + v71 Library / Settings panels (panel services)
        |  SurfaceFlinger composites the VirtualDisplay into a Java SurfaceTexture
        v
flatxr.cpp: updateTexImage() on the render thread -> EGLImage -> GL_TEXTURE_EXTERNAL_OES
        |  full-screen samplerExternalOES pass + FlatXr overlays into the OpenXR GL swapchain
        |  (title bars, grip pills, gaze dot, drag highlight) at full-frame pixel coords
        v
XrCompositionLayerQuad[0] = shell panel sub-rect (313,49,1293,852) at widgets[0].pose (1.70x1.12 m)
XrCompositionLayerQuad[1] = dock bar sub-rect (0,901,1920,179)   at widgets[1].pose (2.00x0.186 m)
        |  both world-locked in LOCAL reference space, XR_EYE_VISIBILITY_BOTH
        v
v2.10 VrRuntimeService compositor -> both eyes (stereo, spatially movable widgets)
```

### Rendering path (why not `xrCreateSwapchainAndroidSurfaceKHR`)

The first implementation used a surface-backed swapchain
(`xrCreateSwapchainAndroidSurfaceKHR`) with the VirtualDisplay writing straight into the
XR surface; it rendered a **black** panel. Logcat in the runtime process showed
`HzosXrShim: SurfaceTexture::updateTexImage(long,long) stubbed` /
`getCurrentBuffer(int*) stubbed`: `libvrruntimeservice.so`'s
`ASurfaceTexture_create/updateTexImage2/...` resolve to `libhzos.meta.so`'s older
`android::SurfaceTexture` ABI, which Android 14's `libnativedisplay.so` does not export
(and the runtime's frame path requires `ASurfaceTexture_getCurrentHardwareBuffer` non-null),
so `xr/shim/xrshim.cpp` stubs it. Shell mode therefore uses the normal OpenXR GL swapchain
path (the one the test cards already used) and the app's own Java `SurfaceTexture` (a real
Android 14 GLConsumer):

- `FlatXrActivity` (`--ez shell true`): creates `new SurfaceTexture(false)` + `new Surface(shellTexture)`,
  creates `VirtualDisplay "HZOS XR shell"` (1920x1080, 200 dpi, flags
  `PUBLIC | OWN_CONTENT_ONLY | TRUSTED`; `TRUSTED` = `1 << 10` needs signature
  `ADD_TRUSTED_DISPLAY`, held via the platform key), passes the SurfaceTexture to native
  (`nativeSetShellTexture`), and starts `org.hzos.shell/.XrShellActivity` on the display
  with `ActivityOptions.makeBasic().setLaunchDisplayId(displayId)`.
- `flatxr.cpp` `createShellRenderer` (render thread, ES3 context current): creates a
  `GL_TEXTURE_EXTERNAL_OES` texture, compiles the full-screen `samplerExternalOES`
  shader, calls `attachToGLContext(texName)` on the SurfaceTexture.
- `drawShell` each frame: `updateTexImage()`, acquires a GL swapchain image, draws the
  full-frame pass into it, releases it. The same swapchain image is sampled twice by the
  two composition quads via `subImage.imageRect`.
- The shader draws the FlatXr overlays in full-frame 1920x1080 pixel coordinates:
  dark title bars at panel `(313,49)-(1606,93)` and dock `(0,901)-(1920,927)` with a
  centered grip pill (`925..995`), blue title bar while that widget is being dragged, and
  the gaze dot.

### Gaze dot, Volume Down controls, movable widgets

- **Gaze dot**: every frame `flatxr.cpp` calls `xrLocateSpace(headSpace, view,
  predictedDisplayTime)` and intersects the head forward ray with both widget planes
  (nearest hit wins). The hit gives widget-local UV -> full-frame pixel -> dot position;
  the dot (17 px dark ring, 12 px white core, blue while pressed/dragging) is drawn by
  the fragment shader at that full-frame UV, so it is a true stereo XR cursor on whichever
  widget the head is aimed at (not a flat-screen overlay). When the ray misses both
  widgets the dot is hidden.
- **Volume Down** (the XR display is the focused display; events arrive at
  `XrShellActivity.dispatchKeyEvent`, which consumes `KEYCODE_VOLUME_DOWN` and broadcasts
  `com.hzos.flatxr.action.SHELL_KEY` to `ShellKeyReceiver` -> `FlatXrActivity` ->
  `nativeShellKeyDown/Up`):
  - short press = **click** (touch DOWN + UP at the dot's full-frame pixel; quick taps
    that deliver DOWN and UP in the same frame still emit both events);
  - hold = **press and hold** (touch DOWN stays until release; head movement while held
    sends ACTION_MOVE, i.e. drag in the UI); a long hold is also a long press;
  - two quick presses = **double tap / double click** (two DOWN+UP pairs).
  - Volume Up is untouched (still system volume).
- **Moving the widgets in XR**: each widget has a title/grab strip above its content
  (dark bar with a centered grip pill). Holding Volume Down while the dot is on a title
  strip does **not** send a touch: it grabs that widget (`grab v71 shell` / `grab dock`).
  While held, `updateDrag` intersects the gaze ray with the widget plane and slides the
  widget so the grabbed local point stays under the ray (clamped to +-1.6 m sideways and
  +-1.2 m vertically relative to the grab start), keeping it upright and facing the
  viewer; release drops it (`drop v71 shell` / `drop dock`). The dot turns blue and the
  grabbed title bar highlights while dragging. Because the touch pixel is always in the
  widget's own full-frame content coordinates, clicks keep hitting the right controls
  after a widget has been moved.
- Touch delivery into Android: `FlatXrActivity.onShellPointer` broadcasts
  `org.hzos.shell.action.XR_POINTER` with action/x/y/downTime/eventTime to
  `org.hzos.shell.XrInputReceiver`; `XrShellActivity` (registered as `activeXrHost`)
  synthesises a `MotionEvent` and dispatches it to the decor view on the UI thread.
- `XrShellActivity` (`ShellActivity` is non-final) still detects `xrHost` (non-default
  display) and hides the **HZOS XR** dock pill so there is no nested shell. The dock pill
  on the main display routes through `launchFlatXrFromDock` / `openApp()` adding
  `world=true` + `shell=true` (`launching HZOS Flat XR in XR shell mode (shell=true)`).
- `hzxr.sh client shell` starts FlatXr with `--ez shell true`; the Library's
  **HZOS Flat XR** tile still opens the world-locked test cards.

### Debug hooks

- `debug.hzos.xr.cursor=u,v` pins the gaze dot at a full-frame UV (0..1) (tests/automation).
- `debug.hzos.xr.shell_dump=1` writes the composed 1920x1080 swapchain frame once at frame
  300 to `/data/user/0/com.hzos.flatxr/cache/flatxr_shell_frame.rgba` (bottom-up RGBA).
- Every 300 frames: `shell frame N: image I sample mean=.. pixels_max=.. glError=0x0`.

## Secondary-display feature (required for launching onto the VirtualDisplay)

Android 14 `TaskLaunchParamsModifier.getPreferredLaunchTaskDisplayArea()` asks
`ActivityTaskManagerService.mSupportsMultiDisplay`, which is
`PackageManager.hasSystemFeature(FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)` and is read
once when `ActivityTaskManagerService` is constructed. Lineage's GSI does **not** ship
`android.software.activities_on_secondary_displays`, so
`ActivityOptions.setLaunchDisplayId(N)` was silently rerouted to display 0 in the first
test (`HzosShell: panes=2 display=3664x1920`, task on `Display #0`).

- `xr/stage.py` stages
  `artifacts/xr/stage/system_etc_permissions/android.software.activities_on_secondary_displays.xml`
  (`<feature name="android.software.activities_on_secondary_displays" />`).
- `hzxr.sh install` copies it to `/data/local/hzos/multidisplay.xml` and creates an inline
  (fast, no-data-block) symlink
  `/system/etc/permissions/android.software.activities_on_secondary_displays.xml ->
  /data/local/hzos/multidisplay.xml` — the DSU system ext4 is 100 % full and a new file
  in `/system/etc/permissions` becomes 0 bytes.
- The feature is read at package-manager scan time: **reboot** after `hzxr.sh install`.
  `pm list features | grep activities_on_secondary` then reports the feature. On this
  image `hzxr.sh restart` (`stop; start`) is not a reliable substitute because `apexd` is
  a disabled one-shot and system_server waits on `apexservice`; use the full DSU reboot
  (`boot_kernel_gsi.py` flow).

### `public.libraries.txt` re-install fix

The old install block stripped only the two `# HZOS XR public libraries` marker lines
before appending the HZOS libraries again, so every install duplicated ~20 lines until
the full `/system` ext4 truncated the file at 12288 bytes mid-line. `hzxr.sh install` now
rebuilds it as the GSI base lines + exactly one HZOS block (awk drops any line whose
first token is a staged HZOS library); the device file was rewritten to 53 lines /
1326 bytes.

## Device verification (Quest 2 1WMHHB66CG1417, GSI + `hzxr.sh start`)

- Boot/install: DSU reboot flow, `hzxr.sh install` + reboot (feature present), APKs
  installed (`hzos-shell-debug.apk`, `FlatXr.apk`).
- Shell launch: `FlatXr: virtual display id: 17 (shell)`, `launched .../.XrShellActivity
  on display 17`, `HzosShell: panes=1 display=1920x1080 panel=Rect(313, 93 - 1606, 901)
  dpi=202 xrHost=17`, `xrCreateSwapchain: 0`, `shell GL renderer ready`, v71 Library
  `layerVisibility #main 1` + `loading complete`, AnytimeUI `layerVisibility #main 1`.
- Spatial widgets: when the headset was held level, `XR shell anchored: panel
  pos=(-1.537, -0.056, 0.556) dock pos=(-1.537, -0.759, 0.556) yaw=112.1 deg`; while it
  rests face-down (`forward.y = -1`) the anchor waits on the fallback poses above.
  Every-300-frame log `XR shell widgets: panel pos=(...) size 1.70x1.12 m | dock
  pos=(...) size 2.00x0.19 m`; `frame N shouldRender=1 xrEndFrame=0 quads=2`.
  Frame dump (`debug.hzos.xr.shell_dump=1`, `evidence/xr-shell-widgets-frame.png`) shows
  the panel with its dark title bar + grip pill and the dock bar with its title strip +
  grip pill. `XrCompositionLayerQuad`s sample the sub-rects
  `(313,49,1293,852)` and `(0,901,1920,179)`.
- Gaze dot: forced dot at UV `0.63,0.70` rendered as dark ring + white core over the
  "HZOS Calculator" tile (`evidence/xr-shell-gaze-dot.png`); with normal gaze the ray
  hits only when the headset actually faces a widget (a headset resting face-down gives
  no dot, as expected).
- Volume Down controls (events via `input keyevent 25` / `--longpress 25`, chain logged
  end to end): `HzosShell: xr volume down pressed/released` -> `FlatXr: volume down
  pressed (gaze click)/released` -> `gaze pointer action=0/1 x=1210 y=756` ->
  `HzosShell: xr pointer action=0/1`. That tap on the Library grid launched a v71 panel
  activity on the XR display (`ActivityTaskManager: START ... displayId=13`).
  - tap (single press) = one DOWN+UP pair;
  - hold (`--longpress`) = DOWN, pointer stays down ~400 ms, UP on release;
  - double tap = DOWN+UP, DOWN+UP (after fixing same-frame DOWN+UP coalescing).
- Movable widgets: forced dot on the panel title strip (UV `0.5,0.0657`) + hold ->
  `grab v71 shell (offset 0.00, 0.53 m from centre)` then `drop v71 shell`, no touch
  injected; forced dot on the dock title strip (UV `0.5,0.838`) + hold -> `grab dock
  (offset 0.00, 0.09 m from centre)` then `drop dock`; normal tap at UV `0.5,0.5` still
  sends `gaze pointer action=0/1 x=960 y=540`. Widget position is unchanged while the
  headset is stationary; moving the head while holding moves the widget (the grabbed
  point follows the gaze ray in the widget plane, clamped).
- Power: `mWakefulness=Awake`, `svc power stayon true` while viewing.

Known limits: movement is a slide in the widget's own vertical plane (no rotation/depth
grab yet); only the two widget sub-rects are shown in XR (the Shell's canyon background
and notice toasts outside the panel bounds are not sampled); each launch leaves the
previous `XrShellActivity` task in the background; exiting FlatXr still leaves the
runtime presentation window black until `hzxr.sh stop; hzxr.sh start`. Hand tracking and
controllers remain as documented in `docs/HAND_TRACKING_VROS.md`.
