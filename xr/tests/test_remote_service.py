"""The v71 to v2.10 controller service bridge (xr/java/RemoteServiceCompat.java) and its panel client.

RemoteServiceHarness.java runs both against a fake CMS. The call numbers are then compared with the interfaces in
the real binaries, when those are present under artifacts/: the v71 and v2.10 framework jars, and the trace names
in the dispatcher of the v2.10 libremoteservice.so, which is the code that receives the calls.
"""
from __future__ import annotations

import hashlib
import pathlib
import shutil
import struct
import subprocess
import sys
import tempfile
import unittest
import zipfile

HERE = pathlib.Path(__file__).resolve().parent
REPO = HERE.parents[1]
sys.path.insert(0, str(REPO / "ui" / "v71-port"))
import dex_patch  # noqa: E402

FAKES = HERE / "remote_service"
BRIDGE = REPO / "xr" / "java" / "RemoteServiceCompat.java"
CLIENT = REPO / "ui" / "hzos-panel-host" / "compat-src" / "com" / "oculus" / "os" / "ControlsV71.java"
ARTIFACTS = REPO / "artifacts"
V71_JAR = (ARTIFACTS / "v71-quick" / "jars" / "com.oculus.os.platform.jar",
           "18be11937b3b5cc6ed24ce79c48ece40b2f7edf91d8b68eaf067ceb1569a89b4")
V210_JAR = (ARTIFACTS / "xr" / "in" / "system_ext" / "framework" / "com.oculus.os.platform.jar",
            "063dc81f8b2a4e871546b332167e2fc8db57989bd60d0dea77478edd5cbdfb95")
# The staged copy, because that is the one CMS loads. stage.py edits its dependency list, so it has no fixed hash.
V210_LIBRARY = (ARTIFACTS / "xr" / "stage" / "hzlibs" / "libremoteservice.so", None)

# Calls that change pairing, firmware or controller state. None may have a v2.10 counterpart in the bridge.
FORBIDDEN = {"unpairDevice", "scanAndPairDevice", "scanAndPairDeviceById", "scanAndPairDeviceFiltered",
             "checkForUpdate", "setSuppressFirmwareUpdate", "setOtaRequired", "debugCommand",
             "setPowerstateTransitionCallback", "requestExtendedConnection", "setWifiConnected",
             "updateDeviceTrackingStatus", "verifyControllersConnectable", "getDeviceEventFd"}


def run_harness() -> dict[str, tuple[int, str, int]]:
    """{method: (v71 code, action, v2.10 code or 0)} as the bridge has it."""
    with tempfile.TemporaryDirectory(prefix="hzos-remote-service-") as classes:
        sources = [BRIDGE, CLIENT, *sorted(FAKES.rglob("*.java"))]
        subprocess.run(["javac", "-nowarn", "-encoding", "UTF-8", "-d", classes, *map(str, sources)], check=True,
                       capture_output=True, text=True)
        result = subprocess.run(["java", "-ea", "-cp", classes, "RemoteServiceHarness"], capture_output=True, text=True)
    if result.returncode or not result.stdout.rstrip().endswith("PASS"):
        raise AssertionError(result.stdout[-2000:] + result.stderr[-4000:])
    rows = [line.split()[1:] for line in result.stdout.splitlines() if line.startswith("TABLE ")]
    return {method: (int(code), action, int(cms)) for code, method, action, cms in rows}


def pinned(source: tuple[pathlib.Path, str | None]) -> pathlib.Path:
    path, digest = source
    if not path.is_file():
        raise unittest.SkipTest(f"{path.relative_to(REPO)} is not extracted")
    if digest and hashlib.sha256(path.read_bytes()).hexdigest() != digest:
        raise unittest.SkipTest(f"{path.relative_to(REPO)} is another build")
    return path


def proxy_codes(jar: pathlib.Path) -> dict[str, int]:
    """Transaction codes in IRemoteService$Stub$Proxy: the constant passed to each IBinder.transact()."""
    with zipfile.ZipFile(jar) as archive:
        dex = dex_patch.Dex(archive.read("classes.dex"))
    proxy = "Loculus/internal/remote/IRemoteService$Stub$Proxy;"
    codes = {}
    for index in range(dex.method_ids_size):
        cls, name, _result, _params = dex.method(index)
        if cls != proxy:
            continue
        for _kind, _name, _proto, code_off in dex.find_methods(proxy, name, ""):
            count = struct.unpack_from("<I", dex.data, code_off + 12)[0]
            units = struct.unpack_from(f"<{count}H", dex.data, code_off + 16)
            constants = {}
            for pc in range(count - 2):
                unit = units[pc]
                if unit & 0xFF == 0x12:  # const/4
                    constants[unit >> 8 & 15] = unit >> 12
                elif unit & 0xFF == 0x13:  # const/16
                    constants[unit >> 8] = units[pc + 1]
                elif unit & 0xFF == 0x72 and unit >> 12 == 5:  # invoke-interface with five arguments
                    target = dex.method(units[pc + 1])
                    if target[:2] == ("Landroid/os/IBinder;", "transact"):
                        codes[name] = constants[units[pc + 2] >> 4 & 15]
    return codes


def dispatcher_codes(library: pathlib.Path) -> dict[str, int]:
    """Codes in BnRemoteService::onTransact, named by the trace string each branch of its jump table loads."""
    import capstone
    from elftools.elf.elffile import ELFFile

    raw = library.read_bytes()
    with library.open("rb") as stream:
        elf = ELFFile(stream)
        segments = [(s["p_vaddr"], s["p_offset"], s["p_filesz"]) for s in elf.iter_segments("PT_LOAD")]
        symbol = next(s for s in elf.get_section_by_name(".dynsym").iter_symbols()
                      if s.name.startswith("_ZN6oculus8internal6remote15BnRemoteService10onTransact"))
        start, size = symbol["st_value"], symbol["st_size"]

    def offset(address):
        return next(address - base + at for base, at, length in segments if base <= address < base + length)

    code = list(capstone.Cs(capstone.CS_ARCH_ARM64, capstone.CS_MODE_ARM).disasm(
        raw[offset(start):offset(start) + size], start))
    position = {insn.address: index for index, insn in enumerate(code)}
    jump = next(index for index, insn in enumerate(code) if insn.mnemonic == "br")
    # cmp w8, #last ; adr table ; adr base ; ldrh w, [table, x8, lsl #1] ; add base, w, lsl #2 ; br
    last = next(int(i.op_str.split("#")[1], 16) for i in code[:jump] if i.mnemonic == "cmp")
    table, base = (int(i.op_str.split("#")[1], 16) for i in code[:jump] if i.mnemonic == "adr")
    codes = {}
    for number in range(last + 1):
        target = base + 4 * struct.unpack_from("<H", raw, offset(table) + 2 * number)[0]
        pages = {}
        for insn in code[position[target]:]:
            operands = [part.strip() for part in insn.op_str.split(",")]
            if insn.mnemonic == "adrp":
                pages[operands[0]] = int(operands[1][1:], 16)
            elif insn.mnemonic == "add" and operands[1] in pages and operands[2].startswith("#"):
                at = offset(pages[operands[1]] + int(operands[2][1:], 16))
                text = raw[at:raw.index(b"\0", at)]
                if text.startswith(b"AIDL::cpp::IRemoteService::"):
                    codes[text.decode().split("::")[3]] = number + 1
                    break
    return codes


@unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "needs a JDK")
class RemoteServiceTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.table = run_harness()

    def test_bridge_only_forwards_status_reads(self):
        forwarded = {method: cms for method, (_code, _action, cms) in self.table.items() if cms}
        self.assertEqual({"getSupportedDeviceTypes": 1, "getSupportedControllerDeviceTypes": 2,
                          "getAllSupportedDeviceTypes": 3, "getDeviceTypeDescription": 4, "getPairedDeviceStatus": 5,
                          "registerStatusCallback": 13}, forwarded)
        self.assertFalse(FORBIDDEN & set(forwarded))

    def test_v71_codes_match_the_v71_framework(self):
        codes = proxy_codes(pinned(V71_JAR))
        self.assertEqual(26, len(codes))
        self.assertEqual(codes, {method: code for method, (code, _action, _cms) in self.table.items()})

    def test_forwarded_codes_match_the_v210_framework(self):
        codes = proxy_codes(pinned(V210_JAR))
        self.assertEqual(23, len(codes))
        self.check_forwarded(codes)

    def test_forwarded_codes_match_the_v210_server(self):
        try:
            codes = dispatcher_codes(pinned(V210_LIBRARY))
        except ImportError as error:
            self.skipTest(str(error))
        self.assertEqual(23, len(codes))
        self.assertEqual((9, 20), (codes["unpairDevice"], codes["checkForUpdate"]))
        self.check_forwarded(codes)

    def check_forwarded(self, codes):
        for method, (_code, _action, cms) in self.table.items():
            if cms:
                self.assertEqual(codes[method], cms, method)
        allowed = {cms for _code, _action, cms in self.table.values() if cms}
        self.assertFalse(allowed & {codes[method] for method in FORBIDDEN})


if __name__ == "__main__":
    unittest.main()
