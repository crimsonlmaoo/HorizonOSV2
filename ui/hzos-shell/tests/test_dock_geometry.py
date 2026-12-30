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


if __name__ == "__main__":
    unittest.main()
