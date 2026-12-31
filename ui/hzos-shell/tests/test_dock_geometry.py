"""Offline regression checks for the v71 dock placement and Shell wiring."""
from __future__ import annotations

import pathlib
import shutil
import subprocess
import tempfile
import unittest


SHELL = pathlib.Path(__file__).resolve().parents[1]
JAVA = SHELL / "src" / "org" / "hzos" / "shell" / "DockGeometry.java"


class DockGeometryTests(unittest.TestCase):
    def test_dock_keeps_its_aspect_ratio_and_maps_pointer_to_cropped_surface(self):
        javac = shutil.which("javac")
        java = shutil.which("java")
        if not javac or not java:
            self.skipTest("local JDK not installed")
        harness = """
package org.hzos.shell;
class DockGeometryHarness {
    public static void main(String[] args) {
        DockGeometry dock = DockGeometry.fit(1832f, 1920f, 1065, 85);
        System.out.printf("%.2f %.2f %.2f %.5f %.5f %.2f %s%n", dock.top,
            dock.bottom - dock.top, dock.right - dock.left,
            dock.sourceX(dock.right, 1363), dock.sourceY(dock.bottom, 852),
            dock.shortcutBottomMargin(8f),
            dock.contains(916f, dock.top) && !dock.contains(916f, dock.top - 1f));
    }
}
"""
        with tempfile.TemporaryDirectory() as temporary:
            temp = pathlib.Path(temporary)
            harness_file = temp / "DockGeometryHarness.java"
            harness_file.write_text(harness, encoding="utf-8")
            subprocess.run([javac, "-encoding", "UTF-8", "-d", str(temp), str(JAVA),
                            str(harness_file)], check=True, capture_output=True, text=True)
            result = subprocess.run([java, "-cp", str(temp), "org.hzos.shell.DockGeometryHarness"],
                                    check=True, capture_output=True, text=True)
        values = result.stdout.split()
        self.assertAlmostEqual(float(values[0]), 1773.78, places=1)
        self.assertAlmostEqual(float(values[1]), 146.22, places=1)
        self.assertAlmostEqual(float(values[2]), 1832.0, places=1)
        self.assertAlmostEqual(float(values[3]), 1065 / 1363, places=5)
        self.assertAlmostEqual(float(values[4]), 85 / 852, places=5)
        self.assertAlmostEqual(float(values[5]), 154.22, places=1)
        self.assertEqual(values[6], "true")

    def test_shell_uses_the_anytime_service_and_no_longer_launches_systembaractivity(self):
        source = (SHELL / "src" / "org" / "hzos" / "shell" / "ShellActivity.java").read_text(
            encoding="utf-8")
        panels = (SHELL / "src" / "org" / "hzos" / "shell" / "V71Panel.java").read_text(
            encoding="utf-8")
        self.assertIn("V71Panel.ANYTIME", source)
        self.assertIn("foregroundAfterConfigure", (SHELL / "src" / "org" / "hzos" / "shell" /
                                                       "PanelSession.java").read_text(encoding="utf-8"))
        self.assertIn("com.oculus.panelapp.anytimeui.AnytimeUIPanelService", panels)
        self.assertNotIn("SystemBarActivity", source)
        self.assertNotIn('button("Navigator bar"', source)

    def test_xr_shortcut_uses_shell_launch_routing_and_world_extra(self):
        source = (SHELL / "src" / "org" / "hzos" / "shell" / "ShellActivity.java").read_text(
            encoding="utf-8")
        self.assertIn('button("HZOS XR", "oc_icon_headset_filled_24", this::launchFlatXrFromDock)', source)
        self.assertIn('launch("{\\"componentName\\":\\"" + FLAT_XR_ACTIVITY.flattenToShortString()', source)
        self.assertIn('intent.putExtra("world", true)', source)
        self.assertIn('Log.i(TAG, "launching HZOS Flat XR with world=true")', source)
        self.assertIn("positionDockShortcut(pane)", source)

    def test_xr_shell_hosts_shell_on_virtual_display_and_hides_nested_pill(self):
        src = SHELL / "src" / "org" / "hzos" / "shell"
        shell = (src / "ShellActivity.java").read_text(encoding="utf-8")
        xr_shell = (src / "XrShellActivity.java").read_text(encoding="utf-8")
        manifest = (SHELL / "AndroidManifest.xml").read_text(encoding="utf-8")
        host = (SHELL.parents[1] / "xr" / "flatxr" / "FlatXrActivity.java").read_text(encoding="utf-8")
        client = (SHELL.parents[1] / "xr" / "flatxr" / "flatxr.cpp").read_text(encoding="utf-8")
        script = (SHELL.parents[1] / "xr" / "scripts" / "hzxr.sh").read_text(encoding="utf-8")
        self.assertIn("public class ShellActivity extends Activity", shell)
        self.assertIn("public final class XrShellActivity extends ShellActivity", xr_shell)
        self.assertIn('android:name=".XrShellActivity"', manifest)
        self.assertIn("xrHost", shell)
        self.assertIn("dockReady && !xrHost ? View.VISIBLE : View.GONE", shell)
        self.assertIn('intent.putExtra("shell", true)', shell)
        self.assertIn("launching HZOS Flat XR in XR shell mode (shell=true)", shell)
        # FlatXr: shell extra -> SurfaceTexture + VirtualDisplay host XrShellActivity on it; GL renderer in native.
        self.assertIn('getBooleanExtra("shell", false)', host)
        self.assertIn("new SurfaceTexture(false)", host)
        self.assertIn("VIRTUAL_DISPLAY_FLAG_TRUSTED = 1 << 10", host)
        self.assertIn("| VIRTUAL_DISPLAY_FLAG_TRUSTED", host)
        self.assertIn('new ComponentName(SHELL_PACKAGE, SHELL_ACTIVITY)', host)
        self.assertIn("options.setLaunchDisplayId(displayId)", host)
        self.assertIn("nativeSetShellTexture(shellTexture)", host)
        # flatxr.cpp: shell samples the SurfaceTexture as an external OES texture into the normal GL swapchain
        # (the runtime's old SurfaceTexture ABI for xrCreateSwapchainAndroidSurfaceKHR is stubbed on Android 14).
        self.assertIn("jboolean shell)", client)
        self.assertIn("g.world = world || shell", client)
        self.assertIn("if (g.shell) {", client)
        self.assertIn("createShellRenderer(env)", client)
        self.assertIn("samplerExternalOES", client)
        self.assertIn("attachToGLContext", client)
        self.assertIn("drawShell(frame)", client)
        self.assertIn("nativeSetShellTexture", client)
        # Shell panel and dock are two independent movable world-locked quads anchored on the first head pose.
        self.assertIn("if (headValid && !g.shellAnchored)", client)
        self.assertIn("if (fabsf(forwardY) < 0.65f) {", client)
        self.assertIn("initWidgetDefaults(g.widgets)", client)
        self.assertIn("XR shell anchored: panel pos=", client)
        self.assertIn("quads[i].pose = g.widgets[i].pose;", client)
        # One swapchain per widget (full imageRect: the runtime ignores imageRect.offset).
        self.assertIn("createGlSwapchain(0, kPanelFrameW, kPanelFrameH)", client)
        self.assertIn("createGlSwapchain(1, kDockFrameW, kDockFrameH)", client)
        self.assertIn("quads[i].subImage.swapchain = g.swapchain[i];", client)
        self.assertIn("quads[i].subImage.imageRect.offset = {0, 0};", client)
        self.assertIn("XrSwapchain swapchain[2];", client)
        self.assertIn("quadCount = 2;", client)
        self.assertIn("Widget widgets[2]", client)
        # Rounded corners, cropped source rect and the detached, tilted, floating dock (v71 remake reference).
        self.assertIn("uniform vec4 uSrcRect;", client)
        self.assertIn("uniform float uCornerRadius;", client)
        self.assertIn("float roundedBox(", client)
        self.assertIn("float inside = 1.0 - smoothstep(-1.0, 0.5, sd);", client)
        self.assertIn("kPanelCornerPx = 26.0f", client)
        self.assertIn("kDockTiltDeg = 22.0f", client)
        self.assertIn("g.widgets[1].pose.orientation = qmul(yawQ, pitchQ);", client)
        self.assertIn("kDockBelowEyesM", client)
        self.assertIn("flatxr_shell_dock.rgba", client)
        self.assertIn('elif [ "$2" = shell ]', script)
        self.assertIn("--ez shell true", script)
        # Secondary-display feature: needed for ActivityOptions.setLaunchDisplayId() (VR shell display).
        self.assertIn("android.software.activities_on_secondary_displays", script)
        self.assertIn("/data/local/hzos/multidisplay.xml", script)
        # public.libraries.txt is rebuilt as GSI base + one HZOS block (no duplicate rows on re-install).
        self.assertIn("hzos_libs.txt", script)
        self.assertIn("public.libraries-*.txt", script)
        self.assertIn("android.software.activities_on_secondary_displays", (SHELL.parents[1] / "xr" / "stage.py").read_text(
            encoding="utf-8"))

    def test_gaze_dot_volume_down_click_hold_and_double_tap(self):
        src = SHELL / "src" / "org" / "hzos" / "shell"
        root = SHELL.parents[1]
        shell = (src / "ShellActivity.java").read_text(encoding="utf-8")
        receiver = (src / "XrInputReceiver.java").read_text(encoding="utf-8")
        manifest = (SHELL / "AndroidManifest.xml").read_text(encoding="utf-8")
        host = (root / "xr" / "flatxr" / "FlatXrActivity.java").read_text(encoding="utf-8")
        key_receiver = (root / "xr" / "flatxr" / "ShellKeyReceiver.java").read_text(encoding="utf-8")
        host_manifest = (root / "xr" / "flatxr" / "AndroidManifest.xml").read_text(encoding="utf-8")
        client = (root / "xr" / "flatxr" / "flatxr.cpp").read_text(encoding="utf-8")
        self.assertIn("public final class XrInputReceiver extends BroadcastReceiver", receiver)
        self.assertIn('android:name=".XrInputReceiver"', manifest)
        self.assertIn("org.hzos.shell.action.XR_POINTER", manifest)
        self.assertIn("dispatchTouchEvent(event)", shell)
        self.assertIn("MotionEvent.obtain(downTime, eventTime, action, x, y, 0)", shell)
        self.assertIn("activeXrHost", shell)
        self.assertIn("KEYCODE_VOLUME_DOWN", shell)
        self.assertIn("com.hzos.flatxr.action.SHELL_KEY", shell)
        self.assertIn('android:name=".ShellKeyReceiver"', host_manifest)
        self.assertIn("ACTION_SHELL_KEY", key_receiver)
        self.assertIn("onShellVolumeKey", host)
        self.assertIn("KEYCODE_VOLUME_DOWN", host)
        self.assertIn("nativeShellKeyDown()", host)
        self.assertIn("onShellPointer", host)
        self.assertIn('"(IIIJJ)V"', client)
        self.assertIn("updateShellCursor", client)
        self.assertIn("processShellPointer", client)
        self.assertIn("uniform vec2 uCursor", client)
        self.assertIn("gaze pointer action=", client)
        self.assertIn("nativeShellKeyDown", client)
        self.assertIn("debug.hzos.xr.cursor", client)
        self.assertIn("ShellKeyReceiver.java", (root / "xr" / "stage.py").read_text(encoding="utf-8"))
        # Moving widgets in XR: hold Volume Down on a title strip -> grab + follow gaze ray in the plane.
        self.assertIn("beginDrag", client)
        self.assertIn("updateDrag", client)
        self.assertIn("cursorInTitle", client)
        self.assertIn("grab %s", client)
        self.assertIn("uniform float uDrag", client)
        self.assertIn("boxMask(px, vec4(313.0, 49.0, 1606.0, 93.0))", client)
        self.assertIn("boxMask(px, vec4(0.0, 883.0, 1920.0, 927.0))", client)
        self.assertIn("float pill = roundedBox(px, vec2(960.0, 905.0), vec2(72.0, 13.0), 13.0);", client)


if __name__ == "__main__":
    unittest.main()
