import subprocess, time, sys
sys.path.insert(0, r'H:\Quest2Android\work')
from root4444 import root_run, ensure_forward

ADB = r'C:\Users\User\Documents\platform-tools\adb.exe'
SER = '1WMHHB66CG1417'


def ensure_kugel_root(max_tries=8):
    for i in range(max_tries):
        subprocess.run([ADB, '-s', SER, 'push', r'H:\Quest2_Research\kugel_q2', '/data/local/tmp/kugel_q2'], capture_output=True, timeout=30)
        subprocess.run([ADB, '-s', SER, 'shell', 'chmod 755 /data/local/tmp/kugel_q2'], capture_output=True, timeout=10)
        subprocess.run([ADB, '-s', SER, 'shell', 'setsid /data/local/tmp/kugel_q2 -l /data/local/tmp/kg_l.log </dev/null >/dev/null 2>&1 &'], capture_output=True, timeout=10)
        time.sleep(4)
        ensure_forward()
        for j in range(3):
            try:
                out, _ = root_run('id', timeout=10)
                if 'uid=0' in out:
                    return True
            except Exception:
                pass
            time.sleep(2)
    return False
