#!/usr/bin/env python3
"""LAN <-> emulator bridge for LRF tests.

The Android emulator lives behind a NAT (its guest address is not reachable
from the LAN). This script listens on 0.0.0.0:<listen-port> on the host and
relays to 127.0.0.1:<target-port>, where `adb forward tcp:<port> tcp:<port>`
delivers the connection to the LRF app.

Usage (emulator running and `adb forward tcp:8090 tcp:8090` active):
    python3 tools/lan_bridge.py [listen-port] [target-port]   # default 8089 -> 8090

Open http://<HOST-LAN-IP>:<listen-port>/ on a phone on the same network.
To make the on-screen QR Code point to that URL instead of the emulator NAT
address:
    adb shell am force-stop br.com.psdurco.localradiofun
    adb shell am start -n br.com.psdurco.localradiofun/.MainActivity \
        --es public_url http://<HOST-LAN-IP>:<listen-port>
"""
import socket
import sys
import threading


def pipe(src, dst):
    try:
        while True:
            data = src.recv(65536)
            if not data:
                break
            dst.sendall(data)
    except OSError:
        pass
    finally:
        for s in (src, dst):
            try:
                s.shutdown(socket.SHUT_RDWR)
            except OSError:
                pass
            try:
                s.close()
            except OSError:
                pass


def handle(client, target_port):
    try:
        upstream = socket.create_connection(("127.0.0.1", target_port), timeout=5)
    except OSError as e:
        print(f"[lan_bridge] no upstream: {e}", flush=True)
        client.close()
        return
    t = threading.Thread(target=pipe, args=(upstream, client), daemon=True)
    t.start()
    pipe(client, upstream)


def main():
    listen = int(sys.argv[1]) if len(sys.argv) > 1 else 8089
    target = int(sys.argv[2]) if len(sys.argv) > 2 else 8090
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind(("0.0.0.0", listen))
    srv.listen(64)
    print(f"[lan_bridge] listening on 0.0.0.0:{listen} -> 127.0.0.1:{target}", flush=True)
    while True:
        client, addr = srv.accept()
        threading.Thread(target=handle, args=(client, target), daemon=True).start()


if __name__ == "__main__":
    main()
