"""The dex redirect that keeps hosted v71 panels away from CMS (patch_remote_client.py).

Tests that need the pinned v71 APKs skip when the ignored extraction is missing.
"""
from __future__ import annotations

import pathlib
import shutil
import sys
import tempfile
import unittest
import zipfile

HOST = pathlib.Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HOST))
import build  # noqa: E402
import dex_patch  # noqa: E402
import patch_panel_host as host  # noqa: E402
import patch_remote_client as remote  # noqa: E402

APKS = build.UI_ROOT / "files" / "system_ext" / "priv-app"


def panel_dex(name: str) -> bytearray:
    apk = APKS / name / f"{name}.apk"
    if not apk.is_file():
        raise unittest.SkipTest(f"{name}.apk is not extracted")
    with zipfile.ZipFile(apk) as archive:
        return bytearray(archive.read("classes2.dex"))


def client_dex() -> bytes:
    if not shutil.which("javac"):
        raise unittest.SkipTest("needs a JDK")
    return remote.compile_client(build.find_build_tools(build.find_sdk()))


class RemoteClientTests(unittest.TestCase):
    def test_names_keep_length_and_the_client_uses_the_bridge(self):
        self.assertEqual(len(remote.OLD_NAME), len(remote.NEW_NAME))
        source = remote.CLIENT_SOURCE.read_text("utf-8")
        self.assertIn(f'SERVICE_NAME = "{remote.BRIDGE_SERVICE}"', source)
        bridge = (HOST.parents[1] / "xr" / "java" / "RemoteServiceCompat.java").read_text("utf-8")
        self.assertIn(f'SERVICE_NAME = "{remote.BRIDGE_SERVICE}"', bridge)

    def test_settings_is_redirected_in_place(self):
        original = panel_dex("SettingsPanelApp")
        patched = bytearray(original)
        remote.redirect_client(patched)
        self.assertEqual(len(original), len(patched))
        before, after = dex_patch.Dex(bytes(original)), dex_patch.Dex(bytes(patched))
        changed = [(a, b) for a, b in zip(before.strings, after.strings) if a != b]
        self.assertEqual(6, len(changed))
        self.assertEqual([a.replace(remote.OLD_NAME, remote.NEW_NAME) for a, _ in changed], [b for _, b in changed])
        self.assertEqual(sorted(before.strings) == before.strings, sorted(after.strings) == after.strings)
        with self.assertRaises(host.PatchError):
            remote.redirect_client(patched)

    def test_client_has_every_member_the_panels_use(self):
        client = client_dex()
        # SystemUX (the dock) uses the same original class. ui/hzos-anytime can apply the same patch.
        for name in ("SettingsPanelApp", "SystemUX"):
            with self.subTest(name):
                dex = panel_dex(name)
                remote.redirect_client(dex)
                self.assertEqual([], remote.missing_members(dex, client))

    def test_gate_accepts_only_an_isolated_apk(self):
        client = client_dex()
        original = panel_dex("SettingsPanelApp")
        patched = bytearray(original)
        remote.redirect_client(patched)
        good = {"AndroidManifest.xml": b"", "classes2.dex": bytes(patched), "classes3.dex": client}
        bad = {
            "unpatched dex": {"classes2.dex": bytes(original)},
            "no client": {"classes3.dex": b""},
            "native library names CMS": {"lib/arm64-v8a/libx.so": b"\0OVRRemoteService\0"},
            "UTF-16 name": {"resources.arsc": "cms_hmd_rpc".encode("utf-16le")},
            "CMS permission": {"AndroidManifest.xml": "horizonos.permission.MODIFY_CONTROLLER_STATUS".encode("utf-16le")},
        }
        with tempfile.TemporaryDirectory() as temporary:
            apk = pathlib.Path(temporary) / "panel.apk"

            def check(entries):
                with zipfile.ZipFile(apk, "w") as archive:
                    for name, data in entries.items():
                        if data or name == "AndroidManifest.xml":
                            archive.writestr(name, data)
                remote.check_isolation(apk)

            check(good)
            for name, change in bad.items():
                with self.subTest(name), self.assertRaises(host.PatchError):
                    check({**good, **change})

    def test_built_settings_apk_is_isolated(self):
        apk = build.OUTPUT / build.TARGETS["settings"]["output"]
        if not apk.is_file():
            self.skipTest("Settings is not built")
        remote.check_isolation(apk)


if __name__ == "__main__":
    unittest.main()
