"""Reusable GSI DSU + fastboot boot trial runner for Quest 2 LineageOS 21 GSI.

Requires: stock Meta booted with boot_completed=1 on slot a, platform-tools on PATH,
Kugel root binary and stock boot backup paths passed via env or CLI.
"""
import subprocess, sys, time, base64, pathlib
sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
from root4444 import root_run, ensure_forward

ADB = r'C:\Users\User\Documents\platform-tools\adb.exe'
FASTBOOT = r'C:\Users\User\Documents\platform-tools\fastboot.exe'
SERIAL = '1WMHHB66CG1417'


def sh(args, t=20):
    try:
        r = subprocess.run(args, capture_output=True, text=True, timeout=t)
        return ((r.stdout or '') + (r.stderr or '')).strip()
    except Exception as e:
        return str(e)


def enable_one_shot_dsu(kugel_path):
    for kt in range(8):
        sh([ADB, '-s', SERIAL, 'push', kugel_path, '/data/local/tmp/kugel_q2'], 30)
        sh([ADB, '-s', SERIAL, 'shell', 'chmod 755 /data/local/tmp/kugel_q2'], 10)
        sh([ADB, '-s', SERIAL, 'shell', 'setsid /data/local/tmp/kugel_q2 -l /data/local/tmp/kg.log </dev/null >/dev/null 2>&1 &'], 10)
        time.sleep(5)
        ensure_forward()
        try:
            script = ('export PATH=/system/bin:$PATH; id; rm -f /metadata/gsi/dsu/booted; '
                      'gsi_tool enable -s 2>&1; gsi_tool status 2>&1')
            b = base64.b64encode(script.encode()).decode()
            o, _ = root_run('echo ' + b + ' | base64 -d | sh', timeout=40)
            if 'uid=0' in o and 'enabled' in o:
                return True
        except Exception:
            pass
    return False


def run(boot_img, tag='run'):
    if not enable_one_shot_dsu(r'H:\Quest2_Research\kugel_q2'):
        raise SystemExit('Failed to enable one-shot DSU on stock via Kugel')
    sh([ADB, '-s', SERIAL, 'reboot', 'bootloader'], 20)
    time.sleep(12)
    r = subprocess.run([FASTBOOT, '-s', SERIAL, 'boot', boot_img], capture_output=True, text=True, timeout=150)
    print('fastboot boot rc=', r.returncode, (r.stdout + r.stderr).strip(), flush=True)
    t0 = time.time()
    while time.time() - t0 < 170:
        a = sh([ADB, 'devices'], 8)
        if SERIAL + '\tdevice' in a and 'recovery' not in a:
            bc = sh([ADB, '-s', SERIAL, 'shell', 'getprop', 'sys.boot_completed'], 6).strip()
            fp = sh([ADB, '-s', SERIAL, 'shell', 'getprop', 'ro.build.fingerprint'], 6)
            if bc == '1' and fp and not fp.startswith('oculus/'):
                time.sleep(15)
                sh([ADB, '-s', SERIAL, 'shell', 'input keyevent 224'], 10)  # WAKEUP
                sh([ADB, '-s', SERIAL, 'shell', 'wm dismiss-keyguard'], 10)
                sh([ADB, '-s', SERIAL, 'shell', 'am start -n org.lineageos.setupwizard/.SetupWizardActivity'], 15)
                time.sleep(8)
                p = subprocess.run([ADB, '-s', SERIAL, 'exec-out', 'screencap', '-p'], capture_output=True, timeout=30)
                out = pathlib.Path(rf'H:\Quest2Android\evidence\gsi-setup-{tag}.png')
                out.write_bytes(p.stdout)
                print('Saved screenshot:', out)
                # Visually verify image is non-black before calling input keyevent 223.
                return str(out)
        time.sleep(4)
    return None


if __name__ == '__main__':
    run(sys.argv[1])
