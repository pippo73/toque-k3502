#!/usr/bin/env python3
"""Install Toque K3502 on a K3502 cooking robot over its network ADB, or put the stock app back.

WARNING: this procedure has been tested on ONE robot only: a Carbone K3502 (Panama) that had never been
connected to the internet nor paired with the Tuya app, running the stock app com.kitchenidea.k31 0.3.39
on Android 7.1. Other units, other brands (K3501) or robots that received updates may differ. The script
checks what it can before changing anything and stops at the first surprise.

Needs only Python 3 (no adb): recent adb versions fail with the robot's old adbd, so this talks the ADB
protocol itself. The robot's adbd accepts one client at a time: close any other adb connection first.

    python install.py check   <robot-ip>                       read-only checks, changes nothing
    python install.py install <robot-ip> --apk app-debug.apk   install and make Toque the home screen
    python install.py restore <robot-ip>                       back to the stock app

Options for install:
    --read-only        Toque only listens to the base and never sends commands (first trials)
    --keep-stock-home  install Toque next to the stock app, which stays the home screen
    --ntp HOST         time server for the robot's clock (it starts in 1970 after every power-on)
    --timezone ZONE    time zone, e.g. Europe/Rome or America/Panama (the robot ships with none)
    --yes              do not ask for confirmation
"""
import argparse
import os
import re
import socket
import struct
import sys
import time

STOCK_APP = "com.kitchenidea.k31"
STOCK_HOME = "com.kitchenidea.k31/com.kitchenidea.apk.ui.GuidActivity"
TOQUE_APP = "app.toque"
TOQUE_HOME = "app.toque/.ui.MainActivity"
COMMANDS_DIR = "/sdcard/Android/data/app.toque/files"
COMMANDS_FLAG = COMMANDS_DIR + "/toque-k3502-commands"
SERIAL = "/dev/ttyS1"
REMOTE_APK = "/data/local/tmp/toque-k3502.apk"


class Adb:
    """One ADB connection with checksummed packets (the robot's adbd needs them), several streams."""

    def __init__(self, host, port=5555):
        last = None
        # The robot's adbd often ignores a new connection for a few seconds after the previous one closed.
        for _ in range(8):
            try:
                self.s = socket.create_connection((host, port), 10)
                self.s.settimeout(10)
                self._send(b"CNXN", 0x01000000, 4096, b"host::\x00")
                while True:
                    cmd, _, a1, _ = self._recv()
                    if cmd == b"CNXN":
                        self.maxdata = min(a1, 4096)
                        break
                break
            except (OSError, EOFError) as e:
                last = e
                try:
                    self.s.close()
                except Exception:
                    pass
                time.sleep(5)
        else:
            raise SystemExit(f"No ADB answer from {host}:{port} ({last}). Is the robot on and on the network?")
        self.s.settimeout(60)
        self.local = 0

    def _send(self, cmd, a0, a1, data=b""):
        c = struct.unpack("<I", cmd)[0]
        self.s.sendall(struct.pack("<6I", c, a0, a1, len(data), sum(data) & 0xFFFFFFFF, c ^ 0xFFFFFFFF) + data)

    def _exact(self, n):
        b = b""
        while len(b) < n:
            x = self.s.recv(n - len(b))
            if not x:
                raise EOFError
            b += x
        return b

    def _recv(self):
        cmd, a0, a1, ln, _, _ = struct.unpack("<6I", self._exact(24))
        return struct.pack("<I", cmd), a0, a1, self._exact(ln) if ln else b""

    def _open(self, service):
        self.local += 1
        self._send(b"OPEN", self.local, 0, service.encode() + b"\x00")
        while True:
            cmd, a0, a1, _ = self._recv()
            if cmd == b"OKAY" and a1 == self.local:
                return a0
            if cmd == b"CLSE" and a1 == self.local:
                raise SystemExit(f"The robot refused {service.split(':')[0]}")

    def shell(self, command):
        remote = self._open("shell:" + command)
        out = b""
        while True:
            cmd, a0, a1, data = self._recv()
            if a1 != self.local:
                continue
            if cmd == b"WRTE":
                out += data
                self._send(b"OKAY", self.local, remote)
            elif cmd == b"CLSE":
                self._send(b"CLSE", self.local, remote)
                return out.decode("utf-8", "replace").replace("\r\n", "\n").strip()

    def push(self, local_path, remote_path):
        remote = self._open("sync:")

        def write(data):
            for i in range(0, len(data), self.maxdata):
                self._send(b"WRTE", self.local, remote, data[i:i + self.maxdata])
                while self._recv()[0] != b"OKAY":
                    pass

        body = open(local_path, "rb").read()
        spec = (remote_path + ",0644").encode()
        stream = b"SEND" + struct.pack("<I", len(spec)) + spec
        for i in range(0, len(body), 60000):
            chunk = body[i:i + 60000]
            stream += b"DATA" + struct.pack("<I", len(chunk)) + chunk
        stream += b"DONE" + struct.pack("<I", int(time.time()))
        write(stream)
        reply = b""
        while len(reply) < 8:
            cmd, _, _, data = self._recv()
            if cmd == b"WRTE":
                reply += data
                self._send(b"OKAY", self.local, remote)
            elif cmd == b"CLSE":
                break
        try:
            write(b"QUIT" + struct.pack("<I", 0))
        except Exception:
            pass
        if not reply.startswith(b"OKAY"):
            raise SystemExit(f"Copy to the robot failed: {reply[8:].decode(errors='replace') or reply!r}")


def step(msg):
    print(f"- {msg}", flush=True)


def check(adb):
    """Read-only checks. Returns (ok, facts)."""
    facts = {
        "android_sdk": adb.shell("getprop ro.build.version.sdk"),
        "model": adb.shell("getprop ro.product.model"),
        "packages": adb.shell("pm list packages"),
        "serial": adb.shell(f"ls -l {SERIAL} 2>&1"),
        "root": adb.shell("su 0 id 2>&1"),
        "stock_version": "",
    }
    has_stock = f"package:{STOCK_APP}" in facts["packages"].split()
    has_toque = f"package:{TOQUE_APP}" in facts["packages"].split()
    if has_stock:
        m = re.search(r"versionName=(\S+)", adb.shell(f"dumpsys package {STOCK_APP} | grep -m1 versionName"))
        facts["stock_version"] = m.group(1) if m else "?"
    rows = [
        ("Android 7.1 (SDK 25)", facts["android_sdk"] == "25", f"SDK {facts['android_sdk'] or '?'}"),
        ("Stock app com.kitchenidea.k31", has_stock, facts["stock_version"] or "missing"),
        ("Serial port /dev/ttyS1 open to all apps", facts["serial"].startswith("crw-rw-rw-"), facts["serial"]),
        ("Root from adb (su 0)", "uid=0" in facts["root"], facts["root"][:60]),
    ]
    print(f"Robot model: {facts['model'] or '?'}; Toque already installed: {'yes' if has_toque else 'no'}")
    ok = True
    for name, good, detail in rows:
        print(f"  [{'ok' if good else 'NO'}] {name}: {detail}")
        ok = ok and good
    if has_stock and facts["stock_version"] not in ("0.3.39", "?"):
        print(f"  [!!] Stock app version {facts['stock_version']}: only 0.3.39 has been tested.")
    return ok, facts


def confirm(text, assume_yes):
    print()
    print(text)
    if assume_yes:
        return
    if input("Type 'yes' to go on: ").strip().lower() != "yes":
        raise SystemExit("Stopped, nothing changed.")


def install(adb, args):
    ok, _ = check(adb)
    if not ok:
        raise SystemExit("This robot does not look like the tested one: stopping, nothing changed.")
    if not os.path.isfile(args.apk):
        raise SystemExit(f"APK not found: {args.apk}")
    plan = ["copy and install the Toque APK",
            "grant Toque its permissions (location for Wi-Fi scans, secure settings for the clock, "
            "overlay for the 'Back to Toque' button)"]
    if args.timezone:
        plan.append(f"set the time zone to {args.timezone}")
    if args.ntp:
        plan.append(f"set the time server to {args.ntp}")
    plan.append("leave Toque read-only (no commands to the base)" if args.read_only
                else "allow Toque to command the base (motor, heating, scale)")
    if not args.keep_stock_home:
        plan.append("disable the stock app (no more Tuya) and make Toque the home screen; "
                    "'restore' brings it back")
    confirm("Tested on ONE robot only (a K3502 never connected to the internet or Tuya). "
            "It will:\n" + "\n".join(f"  {i + 1}. {p}" for i, p in enumerate(plan)), args.yes)

    step("copying the APK")
    adb.push(args.apk, REMOTE_APK)
    step("installing")
    out = adb.shell(f"pm install -r {REMOTE_APK} 2>&1")
    adb.shell(f"rm -f {REMOTE_APK}")
    if "Success" not in out:
        raise SystemExit(f"pm install failed: {out}")
    step("granting permissions")
    for cmd in (f"pm grant {TOQUE_APP} android.permission.ACCESS_COARSE_LOCATION",
                f"pm grant {TOQUE_APP} android.permission.WRITE_SECURE_SETTINGS",
                f"appops set {TOQUE_APP} SYSTEM_ALERT_WINDOW allow"):
        out = adb.shell(cmd + " 2>&1")
        if out:
            print(f"  warning: {cmd}: {out}")
    if args.timezone:
        step(f"time zone {args.timezone}")
        adb.shell(f"su 0 setprop persist.sys.timezone {args.timezone}")
    if args.ntp:
        step(f"time server {args.ntp}")
        adb.shell(f"settings put global ntp_server {args.ntp}; settings put global auto_time 1")
    if args.read_only:
        step("read-only: removing the commands switch, if any")
        adb.shell(f"rm -f {COMMANDS_FLAG} {COMMANDS_DIR}/toque-k3502-comandi")
    else:
        step("allowing commands to the base")
        adb.shell(f"mkdir -p {COMMANDS_DIR} && touch {COMMANDS_FLAG}")
    if not args.keep_stock_home:
        step("disabling the stock app and setting Toque as home screen")
        adb.shell(f"pm disable-user {STOCK_APP}")
        out = adb.shell(f"su 0 cmd package set-home-activity {TOQUE_HOME} 2>&1")
        if "Success" not in out:
            print(f"  warning: set-home-activity: {out}")
    adb.shell(f"am start -n {TOQUE_HOME}")
    print()
    print("Done. On the robot, in Toque: Settings > choose the robot (Carbone K3502) and the 'Real machine' "
          "mode. Then try the scale and a short run at speed 1 with an empty bowl before cooking.")


def restore(adb, args):
    confirm("Back to the stock app: it will be enabled and set as home screen, Toque disabled "
            "(not uninstalled).", args.yes)
    step("enabling the stock app")
    adb.shell(f"pm enable {STOCK_APP}")
    out = adb.shell(f"su 0 cmd package set-home-activity {STOCK_HOME} 2>&1")
    if "Success" not in out:
        print(f"  warning: set-home-activity: {out}")
    step("disabling Toque")
    adb.shell(f"am force-stop {TOQUE_APP}; pm disable-user {TOQUE_APP}")
    adb.shell(f"am start -n {STOCK_HOME}")
    print("Done: the stock app is back.")


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("action", choices=["check", "install", "restore"])
    p.add_argument("host", help="robot IP address")
    p.add_argument("--port", type=int, default=5555)
    p.add_argument("--apk")
    p.add_argument("--read-only", action="store_true")
    p.add_argument("--keep-stock-home", action="store_true")
    p.add_argument("--ntp")
    p.add_argument("--timezone")
    p.add_argument("--yes", action="store_true")
    args = p.parse_args()
    if args.action == "install" and not args.apk:
        p.error("install needs --apk")
    if args.timezone and not re.fullmatch(r"[A-Za-z_]+(/[A-Za-z_+\-0-9]+)*", args.timezone):
        p.error("--timezone looks wrong, e.g. Europe/Rome")
    if args.ntp and not re.fullmatch(r"[A-Za-z0-9.\-]+", args.ntp):
        p.error("--ntp must be a host name or address")
    adb = Adb(args.host, args.port)
    if args.action == "check":
        ok, _ = check(adb)
        print("\nLooks like the tested robot." if ok else "\nDiffers from the tested robot: do not install.")
        sys.exit(0 if ok else 1)
    (install if args.action == "install" else restore)(adb, args)


if __name__ == "__main__":
    main()
