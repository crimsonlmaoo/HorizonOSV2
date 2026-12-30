#!/usr/bin/env python3
"""Compatibility patches that let HZOS Shell host the v71 panel services.

Every edit applies to a *local copy* of a pinned v71 APK. Sizes of dex code items never change;
each edit first checks the instructions it replaces and stops if they differ.

Caller check
    v71's PanelService only accepts messages from package com.oculus.vrshell signed by Meta.
    HZOS Shell is neither. The check is skipped in bytecode and replaced in the manifest by
    android:permission="org.hzos.permission.HOST_V71_PANEL" on the panel services. HZOS Shell
    defines that permission with protectionLevel="signature", so Android itself still refuses
    every app that is not signed with the same key.

vrdevice stub (SettingsPanelApp only, optional)
    VrApiManager waits forever for the "vrdevice" Binder service. Quick settings reads the display
    brightness while binding its layout, so without that service its main thread never returns.
    The calls are replaced by fixed values. Build with --keep-vrdevice once the service runs.

Unknown Sources tab (LibraryPanelApp only)
    v71 ships the tab behind a DeviceConfig flag whose bundled default is off. The local default is
    set to on, because it is the part of the v71 Library that lists apps installed without an
    account.

No account, token, attestation or lockscreen code is touched.
"""
from __future__ import annotations

import pathlib
import struct
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parents[1] / "v71-port"))
import dex_patch  # noqa: E402
import patch_vrshell_manifest as axml  # noqa: E402

HOST_PERMISSION = "org.hzos.permission.HOST_V71_PANEL"
ATTR_PERMISSION_ID = 0x01010006
PARAMS_DEFAULTS = "assets/params_default.txt"
UNKNOWN_SOURCES_FLAG = "oculus_systemux:vr_library_unknown_sources_tab_public_enabled"

PANEL_SERVICE = "Lcom/oculus/vrshell/panelservice/PanelService;"
SHELL_HANDLER = "Lcom/oculus/vrshell/panelservice/ShellMessageHelper$ShellMessageHandler;"
VR_API_MANAGER = "Lcom/oculus/os/VrApiManager;"
BRIGHTNESS_PERCENT = 50

_SETTINGS = "Lcom/oculus/panelapp/settings/"
_BRIGHTNESS = _SETTINGS + "components/SettingsDisplayBrightnessSection"
_DISPLAY = _SETTINGS + "sections/SettingsDisplaySection$Companion"
_QUICK = "Lcom/oculus/panelapp/quicksettings/QuickSettingsViewModel;"
# (class, method, descriptor filter, pc of the invoke-virtual, VrApiManager method)
VRDEVICE_CALLS = (
    (_SETTINGS + "service/SettingsService;", "lambda$setupDisplaySettingsItems$249",
     "()Ljava/lang/Integer;", 0x04, "getDisplayBrightness"),
    (_SETTINGS + "service/SettingsService;", "lambda$setupDisplaySettingsItems$250",
     "(Ljava/lang/Integer;)V", 0x0A, "setDisplayBrightness"),
    (_BRIGHTNESS + ";", "<init>", "", 0xC4, "getDisplayBrightness"),
    (_BRIGHTNESS + ";", "updateDisplaySlider", "", 0x42, "getDisplayBrightness"),
    (_BRIGHTNESS + "$getDisplayBrightnessSlider$sliderActionTypeBuilder$2;", "onRelease", "(I)V",
     0x06, "setDisplayBrightness"),
    (_BRIGHTNESS + "$getDisplayBrightnessSlider$sliderActionTypeBuilder$1;", "onValueChange", "(IZ)V",
     0x08, "setDisplayBrightness"),
    (_DISPLAY + "$getDisplayBrightnessSlider$1;", "onValueChange", "(IZ)V", 0x08, "setDisplayBrightness"),
    (_DISPLAY + "$getDisplayBrightnessSlider$2;", "onRelease", "(I)V", 0x06, "setDisplayBrightness"),
    (_DISPLAY + ";", "getDisplayBrightness", "()I", 0x04, "getDisplayBrightness"),
    ("Lcom/oculus/vrshell/util/DeviceProperties$RateProvider;", "getRate", "()[I",
     0x04, "getSupportedDisplayRefreshRates"),
    (_QUICK, "getBrightness", "()I", 0x04, "getDisplayBrightness"),
    (_QUICK, "onBrightnessProgressChanged", "(I)V", 0x21, "setDisplayBrightness"),
)


class PatchError(RuntimeError):
    pass


def _insns(dex: dex_patch.Dex, cls: str, name: str, proto: str) -> int:
    """File offset of the first instruction of one method."""
    hits = [hit for hit in dex.find_methods(cls, name, proto) if hit[3]]
    if len(hits) != 1:
        raise PatchError(f"expected one {cls}->{name}{proto}, found {len(hits)}")
    return hits[0][3] + 16


def _units(blob: bytes | bytearray, at: int, count: int) -> tuple[int, ...]:
    return struct.unpack_from(f"<{count}H", blob, at)


def _put(blob: bytearray, at: int, *units: int) -> None:
    struct.pack_into(f"<{len(units)}H", blob, at, *units)


def _invoked(dex: dex_patch.Dex, blob: bytes | bytearray, at: int) -> str:
    cls, name, _ret, _params = dex.method(_units(blob, at, 2)[1])
    return f"{cls}->{name}"


def skip_library_caller_check(blob: bytearray) -> str:
    """verifyVrShellUID(int) returns an error text, or null when the caller is accepted."""
    at = _insns(dex_patch.Dex(bytes(blob)), PANEL_SERVICE, "verifyVrShellUID", "(I)Ljava/lang/String;")
    # iget-object v0, v9, PanelService.mPanelAppClient ; if-eqz v0
    if _units(blob, at, 1)[0] != 0x9054 or _units(blob, at + 4, 1)[0] != 0x0038:
        raise PatchError("PanelService.verifyVrShellUID does not start as expected (already patched?)")
    _put(blob, at, 0x0012, 0x0011)  # const/4 v0, 0 ; return-object v0
    return "PanelService.verifyVrShellUID: return null"


def skip_settings_caller_check(blob: bytearray) -> str:
    """In SettingsPanelApp the check is inlined into the message handler; jump over it."""
    dex = dex_patch.Dex(bytes(blob))
    at = _insns(dex, SHELL_HANDLER, "sendMessageAtTime", "(Landroid/os/Message;J)Z")
    check, accept = 0x35, 0x1A4
    # iget-object v0, v0, PanelService.mPanelAppClient ; if-eqz v0
    if _units(blob, at + check * 2, 1)[0] != 0x0054 or _units(blob, at + (check + 2) * 2, 1)[0] != 0x0038:
        raise PatchError("inlined caller check is not where expected (already patched?)")
    target = at + accept * 2
    if blob[target] != 0x6F or _invoked(dex, blob, target) != "Landroid/os/Handler;->sendMessageAtTime":
        raise PatchError("accept branch does not call Handler.sendMessageAtTime")
    _put(blob, at + check * 2, 0x0029, accept - check)  # goto/16 accept
    return "ShellMessageHandler.sendMessageAtTime: skip the inlined caller check"


def stub_vrdevice_calls(blob: bytearray) -> list[str]:
    dex = dex_patch.Dex(bytes(blob))
    done = []
    for cls, name, proto, pc, callee in VRDEVICE_CALLS:
        at = _insns(dex, cls, name, proto) + pc * 2
        if blob[at] != 0x6E or _invoked(dex, blob, at) != f"{VR_API_MANAGER}->{callee}":
            raise PatchError(f"{cls}->{name} pc {pc:#x} does not call VrApiManager.{callee}")
        if callee == "setDisplayBrightness":
            _put(blob, at, 0, 0, 0)
        else:
            move = _units(blob, at + 6, 1)[0]
            register = move >> 8
            expected = 0x0C if callee == "getSupportedDisplayRefreshRates" else 0x0A
            if move & 0xFF != expected or register > 15:
                raise PatchError(f"{cls}->{name}: unexpected move-result {move:#06x}")
            if expected == 0x0C:
                _put(blob, at, 0x0012 | register << 8, 0, 0, 0)  # const/4 vN, null; the caller handles null
            else:
                _put(blob, at, 0x0013 | register << 8, BRIGHTNESS_PERCENT, 0, 0)  # const/16 vN, 50
        done.append(f"{cls[1:-1].rsplit('/', 1)[-1]}.{name}: {callee} stubbed")
    return done


def enable_unknown_sources(params: bytes) -> bytes:
    text = params.decode("ascii")
    if UNKNOWN_SOURCES_FLAG in text:
        raise PatchError("bundled defaults already mention the Unknown Sources tab")
    if "DeviceConfig,params_default.txt,V1\n" not in text or not text.endswith("\n"):
        raise PatchError("unexpected params_default.txt layout")
    return (text + UNKNOWN_SOURCES_FLAG + "=true\n").encode("ascii")


def require_host_permission(manifest: bytes, services: tuple[str, ...]) -> bytes:
    """Set android:permission=HOST_PERMISSION on the named <service> elements."""
    strings, pool_size = axml.parse_string_pool(manifest, 8)
    resmap = 8 + pool_size
    _type, header, map_size = struct.unpack_from("<HHI", manifest, resmap)
    ids = struct.unpack_from(f"<{(map_size - header) // 4}I", manifest, resmap + header)
    if ATTR_PERMISSION_ID not in ids:
        raise PatchError("android:permission is not in the manifest resource map")
    permission_attr = ids.index(ATTR_PERMISSION_ID)
    ns = strings.index(axml.ANDROID_NS_URI)
    strings.append(HOST_PERMISSION)
    value = len(strings) - 1

    out, pos, patched = bytearray(), resmap + map_size, set()
    while pos < len(manifest):
        kind, _hs, size = struct.unpack_from("<HHI", manifest, pos)
        chunk = bytearray(manifest[pos:pos + size])
        if kind == 0x0102 and strings[struct.unpack_from("<I", chunk, 20)[0]] == "service":
            count = struct.unpack_from("<H", chunk, 28)[0]
            attrs = [struct.unpack_from("<III", chunk, 36 + 20 * i) for i in range(count)]
            named = {ids[attr[1]]: attr[2] for attr in attrs if attr[1] < len(ids)}
            name = strings[named[axml.ATTR_NAME_ID]]
            if name in services:
                if ATTR_PERMISSION_ID in named:
                    raise PatchError(f"{name} already has android:permission")
                # Attributes are sorted by resource id.
                index = sum(1 for attr in attrs if attr[1] < len(ids) and ids[attr[1]] < ATTR_PERMISSION_ID)
                insert = 36 + 20 * index
                chunk[insert:insert] = axml.make_attr(ns, permission_attr, value, 0x03, value)
                struct.pack_into("<I", chunk, 4, len(chunk))
                struct.pack_into("<H", chunk, 28, count + 1)
                for field in (30, 32, 34):  # idIndex, classIndex, styleIndex (1-based, 0 = none)
                    current = struct.unpack_from("<H", chunk, field)[0]
                    if current > index:
                        struct.pack_into("<H", chunk, field, current + 1)
                patched.add(name)
        out += chunk
        pos += size
    if patched != set(services):
        raise PatchError(f"services not found in manifest: {sorted(set(services) - patched)}")
    body = axml.build_pool(strings) + manifest[resmap:resmap + map_size] + bytes(out)
    return struct.pack("<HHI", 0x0003, 8, 8 + len(body)) + body
