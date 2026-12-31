#!/usr/bin/env python3
"""Keep a hosted v71 panel away from the v2.10 Controller Management Service (CMS).

v71 panels read controller status through com.oculus.os.Controllers in the shared com.oculus.os.platform
library. It looks up the Binder service OVRRemoteService and sends v71 call numbers. The v2.10 service has the
same name and interface descriptor but other numbers, so v71 calls would run other methods.

The panel's dex is pointed at com.oculus.os.ControlsV71 instead, which is HZOS code added to the APK
(compat-src/). It only knows hzos.remoteservice.v71, the read-only bridge in xr/java/RemoteServiceCompat.java.
Without the bridge the panel shows no controllers; there is no fallback to the original service.

The library class cannot simply be overridden: Android looks a class up in shared libraries before the APK. The
new name has the same length and sort position as the old one, so only bytes in the dex string table change.

check_isolation() is the gate. It fails the build if the APK still names a CMS service, a class that leads to
one, or a v2.10 permission.
"""
from __future__ import annotations

import pathlib
import re
import struct
import sys
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "v71-port"))
import dex_patch  # noqa: E402
import patch_panel_host as host  # noqa: E402

CLIENT_SOURCE = HERE / "compat-src" / "com" / "oculus" / "os" / "ControlsV71.java"
BRIDGE_SERVICE = "hzos.remoteservice.v71"
OLD_NAME, NEW_NAME = "Controllers", "ControlsV71"
OLD_TYPE = f"Lcom/oculus/os/{OLD_NAME}"
NEW_TYPE = f"Lcom/oculus/os/{NEW_NAME}"
_REFERENCE = re.compile(r"\[*" + re.escape(OLD_TYPE) + r"(?=[;$])")

# Binder names CMS publishes.
CMS_SERVICES = ("OVRRemoteService", "cm_wifi", "cms_hmd_rpc")
# The classes in the v71 platform library that look one of them up, and the interfaces themselves.
CMS_CLIENTS = ("Lcom/oculus/os/Controllers", "Lvros/os/controllers/", "Lcom/oculus/os/TrackingInjection",
               "Lcom/oculus/os/CMController", "Loculus/internal/remote/", "Loculus/internal/cms/")
# Interface tokens the replacement client writes into its own calls to the bridge.
BRIDGE_TOKENS = {"oculus.internal.remote.IRemoteService", "oculus.internal.remote.IRemoteServiceStatusCallback"}
# CMS checks its callers for horizonos.permission.*_CONTROLLER_STATUS. v71 panels ask for com.oculus.permission.*.
CMS_PERMISSION = "horizonos.permission."


def redirect_client(blob: bytearray) -> str:
    """Rename every reference to com.oculus.os.Controllers and its nested classes in one dex file."""
    dex = dex_patch.Dex(bytes(blob))
    hits = [index for index, text in enumerate(dex.strings) if _REFERENCE.match(text)]
    if not hits:
        raise host.PatchError("the dex does not use com.oculus.os.Controllers (already patched?)")
    if any(NEW_NAME in text for text in dex.strings):
        raise host.PatchError(f"the dex already mentions {NEW_NAME}")
    for index in hits:
        item = struct.unpack_from("<I", blob, dex.string_ids_off + 4 * index)[0]
        at = dex_patch.read_uleb128(blob, item)[1] + dex.strings[index].index(OLD_NAME)
        blob[at:at + len(OLD_NAME)] = NEW_NAME.encode("ascii")
    strings = dex_patch.Dex(bytes(blob)).strings
    for index in hits:
        # Android refuses a dex whose string table is out of order.
        if not strings[index - 1] < strings[index] or not all(strings[index] < s for s in strings[index + 1:index + 2]):
            raise host.PatchError(f"{strings[index]} would break the string order")
    if any(_leads_to_cms(text) for text in strings):
        raise host.PatchError(f"another way to CMS is left: {[t for t in strings if _leads_to_cms(t)][:4]}")
    return f"com.oculus.os.{OLD_NAME} -> {NEW_NAME} ({len(hits)} types): controller status only through {BRIDGE_SERVICE}"


def _leads_to_cms(text: str) -> bool:
    """True for a type descriptor, or a Class.forName() style name, of one of CMS_CLIENTS."""
    return any(client in text or client[1:].replace("/", ".") in text for client in CMS_CLIENTS)


def compile_client(tools: pathlib.Path) -> bytes:
    return host.compile_dex(CLIENT_SOURCE, tools)


def _members(dex: dex_patch.Dex) -> set[tuple[str, str, str]]:
    """(class, name, signature) of every method and field a dex mentions."""
    found = set()
    for index in range(dex.method_ids_size):
        cls, name, result, params = dex.method(index)
        found.add((cls, name, "(" + "".join(params) + ")" + result))
    count, offset = struct.unpack_from("<II", dex.data, 80)
    for index in range(count):
        cls, kind, name = struct.unpack_from("<HHI", dex.data, offset + 8 * index)
        found.add((dex.type_name(cls), dex.strings[name], dex.type_name(kind)))
    return found


def missing_members(panel: bytes | bytearray, client: bytes) -> list[tuple[str, str, str]]:
    """Members a redirected panel dex uses and the replacement client does not have."""
    uses = {item for item in _members(dex_patch.Dex(bytes(panel)))
            if item[0].startswith((NEW_TYPE + ";", NEW_TYPE + "$"))}
    return sorted(uses - _members(dex_patch.Dex(client)))


def check_isolation(apk: pathlib.Path) -> None:
    """Raise unless the finished APK has no way to name the real CMS services."""
    problems = []
    bridged = False
    with zipfile.ZipFile(apk) as archive:
        for entry in archive.namelist():
            data = archive.read(entry)
            names = CMS_SERVICES + ((CMS_PERMISSION,) if entry == "AndroidManifest.xml" else ())
            problems += [f"{entry}: {name}" for name in names
                         if name.encode() in data or name.encode("utf-16le") in data]
            if entry.endswith(".dex"):
                strings = dex_patch.Dex(data).strings
                is_client = BRIDGE_SERVICE in strings
                bridged = bridged or is_client
                problems += [f"{entry}: {text}" for text in strings
                             if _leads_to_cms(text) and not (is_client and text in BRIDGE_TOKENS)]
    if not bridged:
        problems.append(f"no client for {BRIDGE_SERVICE}")
    if problems:
        raise host.PatchError(f"{apk.name} is not isolated from CMS: " + "; ".join(problems[:8]))


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: patch_remote_client.py APK   (checks a finished panel APK)", file=sys.stderr)
        return 2
    try:
        check_isolation(pathlib.Path(sys.argv[1]))
    except host.PatchError as error:
        print(f"error: {error}", file=sys.stderr)
        return 1
    print(f"{sys.argv[1]}: isolated from CMS")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
