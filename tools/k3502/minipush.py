# Minimal adb push over the sync protocol, for the robot's old adbd.
# Usage: python minipush.py <host> <port> <local file> <remote path>
import socket, struct, sys, time, os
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
    cmd, a0, a1, ln, _, _ = struct.unpack('<6I', recv_exact(s, 24))
    return struct.pack('<I', cmd), a0, a1, recv_exact(s, ln) if ln else b''
host, port, local, remote = sys.argv[1], int(sys.argv[2]), sys.argv[3], sys.argv[4]
for attempt in range(8):
    try:
        s = socket.create_connection((host, port), 10); s.settimeout(8)
        s.sendall(pkt(b'CNXN', 0x01000000, 4096, b'host::\x00'))
        while True:
            cmd, a0, a1, d = recv_pkt(s)
            if cmd == b'CNXN': maxdata = min(a1, 4096); break
        break
    except (OSError, EOFError):
        s.close(); time.sleep(5)
else:
    sys.exit('adb handshake failed')
s.settimeout(30)
s.sendall(pkt(b'OPEN', 1, 0, b'sync:\x00'))
cmd, rid, _, _ = recv_pkt(s)
assert cmd == b'OKAY', cmd
def write(data):
    # Split into WRTE packets no larger than maxdata, waiting for OKAY after each one.
    for i in range(0, len(data), maxdata):
        s.sendall(pkt(b'WRTE', 1, rid, data[i:i + maxdata]))
        while True:
            c, _, _, _ = recv_pkt(s)
            if c == b'OKAY': break
body = open(local, 'rb').read()
spec = (remote + ',0644').encode()
stream = b'SEND' + struct.pack('<I', len(spec)) + spec
for i in range(0, len(body), 60000):
    chunk = body[i:i + 60000]
    stream += b'DATA' + struct.pack('<I', len(chunk)) + chunk
stream += b'DONE' + struct.pack('<I', int(time.time()))
write(stream)
reply = b''
while len(reply) < 8:
    c, _, _, d = recv_pkt(s)
    if c == b'WRTE':
        reply += d; s.sendall(pkt(b'OKAY', 1, rid))
    elif c == b'CLSE': break
print(remote, reply[:4].decode(errors='replace'), len(body), 'byte')
try: write(b'QUIT' + struct.pack('<I', 0))
except Exception: pass
s.close()
