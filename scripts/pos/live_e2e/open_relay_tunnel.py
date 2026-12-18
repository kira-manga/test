#!/usr/bin/env python3
"""Open a public HTTPS/WSS reverse tunnel to 127.0.0.1:<port> for cross-job Ed25519 relay.

Primary transport: OpenSSH reverse tunnel via localhost.run (instant DNS, native WSS,
zero binary download, preinstalled ssh on Linux/macOS/Windows).
Fallback transport: ui-client/verification/mobile-lan/open-tunnel.py (cloudflared).
"""

from __future__ import annotations

from pathlib import Path
import re
import subprocess
import sys
import time


LHR_RE = re.compile(r"https://[a-z0-9.-]+\.lhr\.life")


def run_localhost_run(tunnel_dir: Path, origin_file: Path, local_port: int, timeout_sec: int = 25) -> int:
    tunnel_dir.mkdir(parents=True, exist_ok=True)
    known_hosts = tunnel_dir / "known_hosts"
    cmd = [
        "ssh",
        "-T",
        "-o", "StrictHostKeyChecking=no",
        "-o", f"UserKnownHostsFile={known_hosts}",
        "-o", "BatchMode=yes",
        "-o", "ConnectTimeout=15",
        "-o", "ServerAliveInterval=15",
        "-o", "ServerAliveCountMax=6",
        "-o", "ExitOnForwardFailure=yes",
        "-R", f"80:127.0.0.1:{local_port}",
        "nokey@localhost.run",
    ]
    print(f"[open_relay_tunnel] Starting localhost.run tunnel -> 127.0.0.1:{local_port}", flush=True)
    proc = subprocess.Popen(
        cmd,
        stdin=subprocess.DEVNULL,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        encoding="utf-8",
        errors="replace",
        bufsize=1,
    )
    assert proc.stdout is not None
    deadline = time.monotonic() + timeout_sec
    url: str | None = None
    while time.monotonic() < deadline:
        line = proc.stdout.readline()
        if not line:
            if proc.poll() is not None:
                break
            time.sleep(0.1)
            continue
        sys.stdout.write(line)
        sys.stdout.flush()
        m = LHR_RE.search(line)
        if m:
            url = m.group(0)
            break

    if not url:
        try:
            proc.terminate()
            proc.wait(timeout=3)
        except Exception:
            try:
                proc.kill()
            except Exception:
                pass
        return 1

    origin_file.parent.mkdir(parents=True, exist_ok=True)
    origin_file.write_text(url + "\n", encoding="utf-8")
    print(f"[open_relay_tunnel] Published localhost.run origin: {url}", flush=True)

    # Drain stdout continuously so the SSH pipe never blocks while the tunnel stays open.
    for line in proc.stdout:
        sys.stdout.write(line)
        sys.stdout.flush()
    return proc.wait()


def main() -> int:
    if len(sys.argv) < 3:
        print(f"Usage: {sys.argv[0]} <tunnel_dir> <origin_file> [local_port] [fallback_open_tunnel_py]", file=sys.stderr)
        return 2
    tunnel_dir = Path(sys.argv[1])
    origin_file = Path(sys.argv[2])
    local_port = int(sys.argv[3]) if len(sys.argv) >= 4 else 8788
    fallback_py = Path(sys.argv[4]) if len(sys.argv) >= 5 else None

    rc = run_localhost_run(tunnel_dir, origin_file, local_port)
    if origin_file.exists() and origin_file.stat().st_size > 0:
        return rc

    if fallback_py and fallback_py.exists():
        print("[open_relay_tunnel] localhost.run unavailable; falling back to cloudflared open-tunnel.py", flush=True)
        return subprocess.call([sys.executable, str(fallback_py), str(tunnel_dir), str(origin_file)])
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
