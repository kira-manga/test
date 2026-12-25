#!/usr/bin/env python3
"""Unix-socket bridge connecting ui-test-actions v5.9.0 network.profile.* commands to lan_relay.py /fault."""

import argparse
import json
import os
import socket
import sys
import urllib.request
from pathlib import Path


def post_fault(relay_url: str, offline: bool, delay_ms: int) -> None:
    payload = json.dumps({"offline": offline, "delay_ms": delay_ms}).encode("utf-8")
    req = urllib.request.Request(
        f"{relay_url.rstrip('/')}/fault",
        data=payload,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=2.0) as resp:
        resp.read()


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--socket", required=True)
    parser.add_argument("--relay-url", default="http://127.0.0.1:19440")
    args = parser.parse_args()

    sock_path = Path(args.socket).absolute()
    sock_path.parent.mkdir(parents=True, exist_ok=True)
    os.chmod(sock_path.parent, 0o700)
    if sock_path.exists():
        sock_path.unlink()

    srv = socket.socket(socket.AF_UNIX, socket.SOCK_STREAM)
    srv.bind(os.fspath(sock_path))
    os.chmod(sock_path, 0o600)
    srv.listen(8)

    profile: dict = {"offline": False, "delay_ms": 0}
    generation = 0
    print(f"netctrl_bridge listening on {sock_path} -> {args.relay_url}", flush=True)

    while True:
        conn, _ = srv.accept()
        with conn:
            conn.settimeout(2.0)
            data = bytearray()
            while len(data) <= 4096:
                chunk = conn.recv(4096)
                if not chunk:
                    break
                data.extend(chunk)
                if b"\n" in chunk:
                    break
            try:
                req = json.loads(data.decode("utf-8").strip())
                cmd = req.get("command", "")
                params = req.get("params") or {}
                if cmd == "network.profile.set":
                    profile = {}
                    for k in ("offline", "delay_ms", "jitter_ms", "loss_percent", "rate_kbit", "seconds", "seed"):
                        if k in params:
                            profile[k] = params[k]
                    post_fault(
                        args.relay_url,
                        offline=bool(profile.get("offline", False)),
                        delay_ms=int(profile.get("delay_ms", 0)),
                    )
                    generation += 1
                elif cmd == "network.profile.reset":
                    profile = {"offline": False, "delay_ms": 0}
                    post_fault(args.relay_url, offline=False, delay_ms=0)
                    generation += 1
                reply = {
                    "profile": profile,
                    "generation": generation,
                    "remaining_ms": 0,
                }
            except Exception as exc:
                print(f"netctrl_bridge error: {exc}", file=sys.stderr, flush=True)
                reply = {"profile": profile, "generation": generation, "remaining_ms": 0}
            conn.sendall((json.dumps(reply) + "\n").encode("utf-8"))


if __name__ == "__main__":
    main()
