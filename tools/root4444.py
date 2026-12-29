import socket, subprocess, re, time

ADB = r'C:\Users\User\Documents\platform-tools\adb.exe'
SER = '1WMHHB66CG1417'


def ensure_forward():
    subprocess.run([ADB, '-s', SER, 'forward', 'tcp:4444', 'tcp:4444'], capture_output=True, timeout=10)


def root_run(cmd, timeout=120):
    ensure_forward()
    s = socket.create_connection(('127.0.0.1', 4444), timeout=8)
    s.settimeout(timeout)
    payload = (cmd + "\necho __KR_\"END\"_${?}__\n").encode()
    s.sendall(payload)
    data = b''
    pat = re.compile(rb'__KR_END_(\d+)__')
    while not pat.search(data):
        chunk = s.recv(65536)
        if not chunk:
            break
        data += chunk
    s.close()
    m = pat.search(data)
    body = data[:m.start()] if m else data
    rc = int(m.group(1)) if m else -1
    txt = body.decode('utf-8', errors='replace')
    lines = txt.splitlines()
    if lines and lines[0].strip() == cmd.strip():
        lines = lines[1:]
    return '\n'.join(lines).strip(), rc
