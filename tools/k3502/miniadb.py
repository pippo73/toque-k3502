# Minimal adb client (with payload checksums, for old adbd): runs one shell command, streams output.
# Usage: python miniadb.py <host> <port> "<shell command>" [output file]
# Example (through an SSH tunnel to the robot): python miniadb.py 127.0.0.1 25556 "logcat -v time -s LogX:V" rec.log
import socket, struct, sys
def pkt(cmd, a0, a1, data=b''):
    c = struct.unpack('<I', cmd)[0]
    return struct.pack('<6I', c, a0, a1, len(data), sum(data) & 0xffffffff, c ^ 0xffffffff) + data
def recv_exact(s, n):
    b = b''
    while len(b) < n:
        x = s.recv(n - len(b))
        if not x: raise EOFError
        b += x
    return b
def recv_pkt(s):
    h = recv_exact(s, 24)
    cmd, a0, a1, ln, _, _ = struct.unpack('<6I', h)
    return struct.pack('<I', cmd), a0, a1, recv_exact(s, ln) if ln else b''
host, port, command = sys.argv[1], int(sys.argv[2]), sys.argv[3]
out = open(sys.argv[4], 'ab') if len(sys.argv) > 4 else sys.stdout.buffer
import time
# The robot's adbd often ignores a new connection for a few seconds after the previous one closed: retry.
for attempt in range(8):
    try:
        s = socket.create_connection((host, port), 10)
        s.settimeout(8)
        s.sendall(pkt(b'CNXN', 0x01000000, 4096, b'host::\x00'))
        while recv_pkt(s)[0] != b'CNXN': pass
        break
    except (OSError, EOFError):
        s.close()
        time.sleep(5)
else:
    sys.exit('adb handshake failed')
s.settimeout(None)
s.sendall(pkt(b'OPEN', 1, 0, b'shell:' + command.encode() + b'\x00'))
remote = 0
while True:
    try: cmd, a0, a1, data = recv_pkt(s)
    except EOFError: break
    if cmd == b'OKAY': remote = a0
    elif cmd == b'WRTE':
        out.write(data); out.flush()
        s.sendall(pkt(b'OKAY', 1, a0))
    elif cmd == b'CLSE': break
