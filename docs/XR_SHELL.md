# HZOS XR Shell: movable v71 shell panel + detached floating dock in XR

HZOS Shell and the real v71 Navigator dock / Library are rendered in **XR** (not as the
flat 2D mirror) by `xr/flatxr` (`com.hzos.flatxr`, shell mode). The HZOS frame
(`org.hzos.shell/.XrShellActivity`, 1920x1080) is presented as **two separate
world-locked composition quads** with their own GL swapchains, rounded corners and
FlatXr-drawn overlays, both movable in XR:

- **v71 shell panel** — v71 Library/Settings panel (`x=313 y=93 1293x808`) plus a 44 px
  dark title/grab strip above it (`x=313 y=49 1293x852`): 1.32 m x 0.87 m at 1.35 m,
  corner radius 26 px (20 dp of the 1024 dp panel, like the v71 remake's `border-radius:
  20px` windows).
- **detached dock** — real v71 Anytime dock bar (`y=927..1080`) plus a black handle
  strip with a floating rounded grab pill above it (`y=883..927`): 1.00 m x 0.10 m,
  placed 0.85 m ahead and 0.40 m below the eyes, tilted 22 deg up toward the viewer
  (closer, smaller and detached like the v71 remake reference: dock ~0.32 m below eyes,
  ~0.7 m away, tilted ~25 deg, 64 dp pill with 32 px radius). The dock is no longer
  glued under the panel.

Both are anchored in `LOCAL` space 1.35 m (panel) / 0.85 m (dock) ahead of the
first **roughly level** head pose (`|forward.y| < 0.65`; a headset resting face-down has
a nearly vertical forward vector whose yaw is noise, so fallback poses `(0, 0.02, -1.35)`
and `(0, -0.40, -0.85)` are used until then). Both can be grabbed by their title/handle
strip and moved in XR.

## Why per-widget swapchains (fix for clipped windows / sky under the viewer)

The previous build rendered the whole 1920x1080 frame into ONE GL swapchain and
submitted two quads with `subImage.imageRect.offset = (313,49)` / `(0,903)` sub-rects
from that shared swapchain. On the headset the runtime **ignores
`XrSwapchainSubImage.imageRect.offset`**: the panel quad sampled the top-left
1293x852 of the frame (the right/bottom of the v71 window was cut off) and the dock
quad sampled the top 1920x197 strip of the frame — the 2D canyon sky/environment —
floating under the viewer. Fixed by giving each widget its **own** swapchain sized to
its source rect (panel 1293x852, dock 1920x197), cropping the source in the fragment
shader via `uSrcRect` and sampling each swapchain with a full-image `imageRect`
(offset 0, extent = swapchain size). `debug.hzos.xr.shell_dump=1` now dumps both
widget textures (`flatxr_shell_panel.rgba` 1293x852, `flatxr_shell_dock.rgba`
1920x197); the old single-frame dump path is gone.

## Rendering data path

```
HZOS Shell UI (org.hzos.shell/.XrShellActivity, 1920x1080 on VirtualDisplay "HZOS XR shell")
   + v71 Navigator dock (SystemUX AnytimeUI) + v71 Library / Settings panels
        |  SurfaceFlinger composites the VirtualDisplay into a Java SurfaceTexture
        v
flatxr.cpp: updateTexImage() on the render thread -> EGLImage -> GL_TEXTURE_EXTERNAL_OES
        |  one fragment-shader pass per widget into its own GL swapchain:
        |    - uSrcRect crops the widget's sub-rect of the 1920x1080 shell frame
        |    - rounded-rect SDF masks corners (black outside on the opaque bg)
        |    - title bar / floating dock handle / grip pills / drag highlight
        |    - gaze dot at the ray hit's full-frame pixel
        v
XrCompositionLayerQuad[0] = panel swapchain (1293x852)  at widgets[0].pose, size 1.32x0.87 m
XrCompositionLayerQuad[1] = dock swapchain  (1920x197)  at widgets[1].pose, size 1.00x0.10 m
        |  world-locked in LOCAL, XR_EYE_VISIBILITY_BOTH
        v
v2.10 VrRuntimeService compositor -> both eyes (stereo)
```

- `FlatXrActivity` (`--ez shell true`): `new SurfaceTexture(false)` + `new Surface(shellTexture)`,
  `VirtualDisplay "HZOS XR shell"` 1920x1080 @200 dpi with `PUBLIC | OWN_CONTENT_ONLY | TRUSTED`
  (`TRUSTED` = `1 << 10`, signature `ADD_TRUSTED_DISPLAY` via platform key),
  `nativeSetShellTexture`, and starts `org.hzos.shell/.XrShellActivity` on the display
  with `ActivityOptions.makeBasic().setLaunchDisplayId(displayId)`.
- The Java SurfaceTexture is used because the runtime's own
  `xrCreateSwapchainAndroidSurfaceKHR` path resolves `ASurfaceTexture_*` to
  `libhzos.meta.so`'s older `SurfaceTexture::updateTexImage(long,long)` /
  `getCurrentBuffer(int*)` ABI that Android 14 does not export (stubbed by
  `xr/shim/xrshim.cpp`), which rendered the panel black.
- `createShellRenderer`: external OES texture, full-screen `samplerExternalOES` shader,
  `attachToGLContext(texName)` on the render thread. `drawShell` updates the texture,
  then for each widget acquires its swapchain image, races the shader with `uSrcRect` /
  `uWidgetSize` / `uCornerRadius` / overlays, draws a full-screen quad, releases it.
- Shader overlays (full-frame 1920x1080 coordinates):
  - panel title bar `(313,49)-(1606,93)` dark (blue while dragging) + rounded grip pill;
  - dock strip `(0,883)-(1920,927)` black with a rounded floating handle pill
    centered at (960, 905), blue while dragging; the dock bar's own top corner pixels
    are masked black (`roundedBox(px, (960,1077), (960,150), 24)`) so no canyon pixels
    leak behind the v71 bar's rounded top corners;
  - rounded widget-corner mask (panel 26 px, dock 72 px ≈ 64 dp pill radius) makes the
    outside black;
  - gaze dot: dark 17 px ring + 12 px core (white; blue when pressed/dragging).

## Gaze dot, Volume Down controls, movable widgets

- **Gaze dot**: every frame `xrLocateSpace(headSpace, view, predictedDisplayTime)` ->
  head forward ray intersected with both widget planes using each widget's full
  quaternion (panel yaw-only, dock yaw * pitch). Nearest hit gives widget UV -> full-frame
  pixel -> dot position (full-frame UV uniform). True stereo cursor on the aimed widget;
  hidden when the ray misses both.
- **Volume Down** (focused XR display delivers keys to `XrShellActivity.dispatchKeyEvent`,
  which consumes `KEYCODE_VOLUME_DOWN` and broadcasts `com.hzos.flatxr.action.SHELL_KEY`
  to `ShellKeyReceiver` -> `FlatXrActivity` -> `nativeShellKeyDown/Up`):
  - short press = **click** (touch DOWN + UP; same-frame DOWN/UP still emits both);
  - hold = **press and hold** (DOWN until release; gaze movement sends ACTION_MOVE drag;
    long press works);
  - two quick presses = **double tap** (two DOWN+UP pairs);
  - Volume Up untouched.
- **Moving the widgets in XR**: hold Volume Down with the dot on a title strip
  (panel bar or dock handle) — **no touch is sent**; `beginDrag` grabs that widget, and
  while held `updateDrag` intersects the gaze ray with the widget plane (full quaternion
  axes) and slides the widget so the grabbed local point follows the ray (clamped
  +-1.6 m sideways, +-1.2 m up/down relative to grab start). Release drops it
  (`drop v71 shell` / `drop dock`). Dot turns blue and the strip highlights while
  dragging. Clicks keep mapping to the widget's own content pixels after moving.
- Touch delivery: `FlatXrActivity.onShellPointer` broadcasts
  `org.hzos.shell.action.XR_POINTER` (action/x/y/downTime/eventTime) to
  `org.hzos.shell.XrInputReceiver`; `XrShellActivity` (registered as `activeXrHost`)
  synthesises a `MotionEvent` and calls `decorView.dispatchTouchEvent` on the UI thread.
- `XrShellActivity` hides the **HZOS XR** dock pill (`xrHost`); the main-display dock
  pill routes through `launchFlatXrFromDock`/`openApp()` adding `world=true` +
  `shell=true`; `hzxr.sh client shell` starts FlatXr with `--ez shell true`; the
  Library's **HZOS Flat XR** tile still opens the world-locked test cards.

### Debug hooks

- `debug.hzos.xr.cursor=u,v` pins the gaze dot at a full-frame UV (0..1) (tests).
- `debug.hzos.xr.shell_dump=1` writes both widget textures once at frame 300:
  `/data/user/0/com.hzos.flatxr/cache/flatxr_shell_panel.rgba` (1293x852) and
  `flatxr_shell_dock.rgba` (1920x197), bottom-up RGBA.
- Every 300 frames per widget: `shell frame N widget W: WxH image I sample mean=..
  pixels_max=.. glError=0x0`.

## Secondary-display feature (needed for launching onto the VirtualDisplay)

Android 14 `TaskLaunchParamsModifier` asks
`ActivityTaskManagerService.mSupportsMultiDisplay` =
`PackageManager.hasSystemFeature(FEATURE_ACTIVITIES_ON_SECONDARY_DISPLAYS)`, read once at
service construction. Lineage's GSI does not ship
`android.software.activities_on_secondary_displays`, so `setLaunchDisplayId()` was
rerouted to display 0. `xr/stage.py` stages the feature XML; `hzxr.sh install` copies it
to `/data/local/hzos/multidisplay.xml` and creates an inline symlink
`/system/etc/permissions/android.software.activities_on_secondary_displays.xml ->
/data/local/hzos/multidisplay.xml` (the DSU system ext4 is full; new files become
0 bytes). A reboot (full DSU flow, not `stop; start`, because `apexd` is a disabled
one-shot) is needed; `pm list features | grep activities_on_secondary` then reports it.

### `public.libraries.txt` re-install fix

The old install stripped only the marker lines and duplicated the HZOS library block on
each run until the full ext4 truncated the file at 12288 bytes mid-line. `hzxr.sh
install` now rebuilds base lines + one HZOS block (awk drops lines whose first token is
a staged HZOS library); the device file is 53 lines / 1326 bytes.

## Device verification (Quest 2 1WMHHB66CG1417, GSI + `hzxr.sh start`)

- Shell launch: `virtual display id: 35 (shell)`, `launched .../.XrShellActivity on
  display 35`, `HzosShell: panes=1 display=1920x1080 panel=Rect(313, 93 - 1606, 901)
  dpi=202 xrHost=35`, two `xrCreateSwapchain: 0` + `xrEnumerateSwapchainImages: 0`,
  `shell GL renderer ready`, v71 Library + AnytimeUI visible.
- Composition: `frame N, shouldRender=1, xrEndFrame=0, quads=2`; widget logs
  `shell frame 300 widget 0: 1293x852 image 0 sample mean=239.0 pixels_max=255
  glError=0` and `widget 1: 1920x197 ... mean=163.0`; anchored sizes
  `panel ... 1.32x0.87 m | dock ... 1.00x0.10 m`; fallback poses logged while the
  headset rests face-down.
- Widget dumps (flipped to PNG as `evidence/xr-shell-panel-widget.png`,
  `evidence/xr-shell-dock-widget.png`): panel has rounded corners, dark title bar + grip
  pill + gaze dot; dock has black handle strip with floating rounded pill, rounded
  corners, no canyon pixels behind the bar; dock bar + all icons intact.
- Gaze dot: forced dot at UV (0.63, 0.70) rendered over the "HZOS Calculator" tile
  (`evidence/xr-shell-gaze-dot.png`); a tap there launched a v71 panel activity on the
  XR display (`ActivityTaskManager: START ... displayId=13`).
- Volume Down chain (logged end to end): `HzosShell: xr volume down pressed/released`
  -> `FlatXr: volume down pressed (gaze click)/released` -> `gaze pointer action=0/1`
  -> `HzosShell: xr pointer action=0/1`. Tap = one DOWN+UP; `--longpress` = DOWN,
  ~400 ms held, UP; double tap = two DOWN+UP pairs.
- Movable widgets: dot on panel title (UV `0.5,0.0657`) + hold -> `grab v71 shell
  (offset 0.00, 0.41 m from centre)` / `drop v71 shell`; dot on dock handle (UV
  `0.5,0.838`) -> `grab dock (offset 0.00, 0.04 m from centre)` / `drop dock`; normal
  tap at center still sends `gaze pointer action=0/1 x=960 y=540`.
- Power: `mWakefulness=Awake`, `svc power stayon true` while viewing.

Known limits: movement slides a widget in its own plane (no rotation/depth grab yet);
the title strips are FlatXr overlays (not part of the Android content); each launch
leaves the previous `XrShellActivity` task in the background; exiting FlatXr still
leaves the runtime's black presentation window until `hzxr.sh stop; hzxr.sh start`.
Controller tracking is not working yet: the runtime logs "no controllers connected" and
falls back to hand mode (which also times out); only a stub `Quest 2 Touch (stick-free)`
virtual input device is present — no Touch controller poses/buttons reach the runtime.
Hand tracking remains documented in `docs/HAND_TRACKING_VROS.md`.
