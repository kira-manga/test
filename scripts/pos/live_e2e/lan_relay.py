#!/usr/bin/env python3
"""Cross-job mutual-TLS LAN TCP & Phase-Sync Bridge for Ukkera POS multi-OS live E2E tests.

Connects two GitHub Actions jobs running on different operating systems (Windows, macOS, Linux,
Android, iOS) using:
- Ephemeral per-run Ed25519 X.509 certificates exchanged via run-scoped artifacts.
- Mutual-TLS WebSocket over Cloudflare Quick Tunnel (same transport model as ui-test-actions).
- Multiplexed bidirectional TCP port forwarding (Master UKK1-... pairing courier port & P2pKit LAN
  RPC port forwarded seamlessly to Client's private LAN IP) + JSON phase synchronization +
  on-demand network outage fault injection (for live drop/recovery testing).
"""

from __future__ import annotations

import argparse
import asyncio
import base64
import hashlib
from ipaddress import IPv4Address
import json
from pathlib import Path
import socket
import ssl
import subprocess
import sys
import time
from urllib.parse import quote, urlsplit
import urllib.request

from aiohttp import web
import websockets
from websockets.asyncio.client import connect as ws_connect
from websockets.asyncio.server import serve as ws_serve

from l3_nic import BaseL3Nic, FramePortL3Nic, MDNS_IP, WinDivertL3Nic


def cert_fingerprint_sha256(cert_path: Path) -> str:
    raw = cert_path.read_text(encoding="utf-8")
    lines = [ln.strip() for ln in raw.splitlines() if ln.strip() and not ln.startswith("-----")]
    der = base64.b64decode("".join(lines))
    return hashlib.sha256(der).hexdigest()


def _find_openssl_bin() -> str:
    """Prefer OpenSSL 3 (e.g. Homebrew on macOS) over macOS LibreSSL which lacks `pkeyutl -rawin`."""
    for cand in (
        "/opt/homebrew/opt/openssl@3/bin/openssl",
        "/usr/local/opt/openssl@3/bin/openssl",
        "/opt/homebrew/bin/openssl",
    ):
        if Path(cand).is_file():
            return cand
    return "openssl"


def sign_nonce_ed25519(key_path: Path, nonce_bytes: bytes) -> str:
    try:
        from cryptography.hazmat.primitives.serialization import load_pem_private_key
        key = load_pem_private_key(key_path.read_bytes(), password=None)
        return base64.b64encode(key.sign(nonce_bytes)).decode("ascii")
    except ImportError:
        pass
    import tempfile
    with tempfile.NamedTemporaryFile(delete=False) as tf_in, tempfile.NamedTemporaryFile(delete=False) as tf_sig:
        in_p, sig_p = Path(tf_in.name), Path(tf_sig.name)
    try:
        in_p.write_bytes(nonce_bytes)
        subprocess.run(
            [_find_openssl_bin(), "pkeyutl", "-sign", "-inkey", str(key_path), "-rawin", "-in", str(in_p), "-out", str(sig_p)],
            check=True,
        )
        return base64.b64encode(sig_p.read_bytes()).decode("ascii")
    finally:
        in_p.unlink(missing_ok=True)
        sig_p.unlink(missing_ok=True)


def verify_nonce_ed25519(cert_path: Path, nonce_bytes: bytes, sig_b64: str) -> bool:
    try:
        from cryptography import x509
        cert = x509.load_pem_x509_certificate(cert_path.read_bytes())
        cert.public_key().verify(base64.b64decode(sig_b64), nonce_bytes)
        return True
    except ImportError:
        pass
    except Exception:
        return False
    import tempfile
    with tempfile.NamedTemporaryFile(delete=False) as tf_in, \
         tempfile.NamedTemporaryFile(delete=False) as tf_sig, \
         tempfile.NamedTemporaryFile(delete=False) as tf_pub:
        in_p, sig_p, pub_p = Path(tf_in.name), Path(tf_sig.name), Path(tf_pub.name)
    try:
        openssl = _find_openssl_bin()
        in_p.write_bytes(nonce_bytes)
        sig_p.write_bytes(base64.b64decode(sig_b64))
        pub = subprocess.check_output([openssl, "x509", "-in", str(cert_path), "-pubkey", "-noout"])
        pub_p.write_bytes(pub)
        res = subprocess.run(
            [openssl, "pkeyutl", "-verify", "-pubin", "-inkey", str(pub_p), "-rawin", "-in", str(in_p), "-sigfile", str(sig_p)],
            capture_output=True,
        )
        return res.returncode == 0
    finally:
        in_p.unlink(missing_ok=True)
        sig_p.unlink(missing_ok=True)
        pub_p.unlink(missing_ok=True)


def resolve_via_doh(hostname: str) -> str | None:
    """Resolve an IPv4 A record via Cloudflare/Google DNS-over-HTTPS, bypassing stale OS NXDOMAIN caches."""
    q = quote(hostname.strip(), safe="")
    for url in (
        f"https://1.1.1.1/dns-query?name={q}&type=A",
        f"https://8.8.8.8/resolve?name={q}&type=A",
    ):
        try:
            req = urllib.request.Request(url, headers={"Accept": "application/dns-json"})
            with urllib.request.urlopen(req, timeout=5) as resp:
                data = json.loads(resp.read().decode("utf-8"))
            if data.get("Status") != 0:
                continue
            for ans in data.get("Answer") or ():
                if ans.get("type") == 1 and ans.get("data"):
                    candidate = str(ans["data"]).strip()
                    IPv4Address(candidate)
                    return candidate
        except Exception:
            continue
    return None


def resolve_relay_edge_ip(hostname: str) -> tuple[str | None, str]:
    """Resolve hostname via DoH, falling back to trycloudflare.com anycast edge IP when subdomain DNS lags."""
    doh_ip = resolve_via_doh(hostname)
    if doh_ip:
        return doh_ip, "doh"
    if hostname.lower().endswith(".trycloudflare.com"):
        try:
            infos = socket.getaddrinfo("trycloudflare.com", 443, socket.AF_INET, socket.SOCK_STREAM)
            if infos:
                return str(infos[0][4][0]), "trycloudflare-apex-os"
        except OSError:
            pass
        apex_ip = resolve_via_doh("trycloudflare.com")
        if apex_ip:
            return apex_ip, "trycloudflare-apex-doh"
    return None, "none"


def wait_for_origin_dns(origin_file: Path, timeout_sec: int = 5) -> None:
    raw = origin_file.read_text(encoding="utf-8").strip()
    origin_file.write_text(raw + "\n", encoding="utf-8")
    host = urlsplit(raw).hostname
    if not host:
        return
    deadline = time.monotonic() + max(0, timeout_sec)
    while True:
        ip = resolve_via_doh(host)
        if ip:
            print(f"[wait-dns] {host} resolved via DoH -> {ip}", flush=True)
            return
        if time.monotonic() >= deadline:
            break
        time.sleep(2)
    print(f"[wait-dns] {host} DNS not yet propagated (clients will route via trycloudflare apex edge SNI)", flush=True)


def generate_identity(work_dir: Path) -> None:
    public_dir = work_dir / "public"
    public_dir.mkdir(parents=True, exist_ok=True)
    key_path = work_dir / "key.pem"
    cert_path = public_dir / "cert.pem"
    subprocess.run(
        [
            "openssl", "req", "-x509", "-newkey", "ed25519", "-nodes", "-days", "1",
            "-subj", "/CN=ukkera-pos-e2e-relay",
            "-addext", "subjectAltName=DNS:ukkera-pos-e2e-relay",
            "-keyout", str(key_path),
            "-out", str(cert_path),
        ],
        check=True,
    )
    print(f"Generated relay identity fingerprint={cert_fingerprint_sha256(cert_path)[:16]}", flush=True)


class RelayBridge:
    def __init__(
        self,
        role: str,
        cert_path: Path,
        key_path: Path,
        peer_cert_path: Path,
        bind_ip: str,
        control_port: int,
        ws_port: int,
        origin: str | None,
        ready_file: Path,
        stats_file: Path,
        l3_nic: BaseL3Nic | None = None,
        control_unix_socket: Path | None = None,
    ):
        self.role = role
        self.cert_path = cert_path
        self.key_path = key_path
        self.peer_cert_path = peer_cert_path
        self.expected_peer_fp = cert_fingerprint_sha256(peer_cert_path)
        self.bind_ip = bind_ip
        self.control_port = control_port
        self.ws_port = ws_port
        self.origin = origin
        self.ready_file = ready_file
        self.stats_file = stats_file
        self.l3_nic = l3_nic
        self.control_unix_socket = control_unix_socket

        self.ws = None
        self.ws_send_lock = asyncio.Lock()
        self.connected_event = asyncio.Event()
        self.phases: dict[str, dict] = {}
        self.phase_waiters: dict[str, asyncio.Event] = {}

        # Fault injection
        self.offline = False
        self.delay_ms = 0

        # TCP multiplexing
        self.next_stream_id = 1 if role == "client" else 2
        self.streams: dict[int, tuple[asyncio.StreamReader, asyncio.StreamWriter]] = {}
        self.listeners: dict[int, asyncio.AbstractServer] = {}
        self.target_ports: dict[int, tuple[str, int]] = {}  # exposed_port -> (local_host, local_port)
        self.stats = {
            "role": role,
            "connected": False,
            "l3_mode": l3_nic is not None,
            "l3_packets_sent": 0,
            "l3_packets_received": 0,
            "bytes_sent": 0,
            "bytes_received": 0,
            "streams_opened": 0,
            "fault_drops": 0,
            "phases": [],
        }

    def _flush_stats(self) -> None:
        self.stats["phases"] = sorted(self.phases.keys())
        self.stats_file.parent.mkdir(parents=True, exist_ok=True)
        self.stats_file.write_text(json.dumps(self.stats, indent=2), encoding="utf-8")

    async def send_msg(self, msg: dict) -> None:
        await self.connected_event.wait()
        assert self.ws is not None
        raw = json.dumps(msg)
        async with self.ws_send_lock:
            await self.ws.send(raw)

    async def _send_l3_frame(self, pkt: bytes) -> None:
        if self.offline or not self.connected_event.is_set() or self.ws is None:
            if self.offline:
                self.stats["fault_drops"] += 1
            return
        if self.delay_ms > 0:
            await asyncio.sleep(self.delay_ms / 1000.0)
        if self.offline or not self.connected_event.is_set() or self.ws is None:
            return
        try:
            async with self.ws_send_lock:
                await self.ws.send(b"\x04" + pkt)
            self.stats["l3_packets_sent"] += 1
            self.stats["bytes_sent"] += len(pkt)
            if self.stats["l3_packets_sent"] % 25 == 1:
                self._flush_stats()
        except Exception:
            pass

    def _on_l3_outbound(self, pkt: bytes) -> None:
        if self.offline:
            self.stats["fault_drops"] += 1
            return
        if not self.connected_event.is_set() or self.ws is None:
            return
        asyncio.create_task(self._send_l3_frame(pkt))

    async def _close_all_streams(self) -> None:
        for sid, (_, writer) in list(self.streams.items()):
            self.streams.pop(sid, None)
            try:
                writer.close()
            except Exception:
                pass
            self.stats["fault_drops"] += 1
        self._flush_stats()

    async def _pump_tcp_to_ws(self, sid: int, reader: asyncio.StreamReader) -> None:
        try:
            while True:
                data = await reader.read(32768)
                if not data:
                    break
                if self.offline:
                    self.stats["fault_drops"] += 1
                    break
                if self.delay_ms > 0:
                    await asyncio.sleep(self.delay_ms / 1000.0)
                self.stats["bytes_sent"] += len(data)
                await self.send_msg({
                    "type": "tcp_data",
                    "sid": sid,
                    "b64": base64.b64encode(data).decode("ascii"),
                })
        except Exception:
            pass
        finally:
            pair = self.streams.pop(sid, None)
            if pair is not None:
                try:
                    pair[1].close()
                except Exception:
                    pass
            try:
                await self.send_msg({"type": "tcp_close", "sid": sid})
            except Exception:
                pass
            self._flush_stats()

    async def _open_local_forward_listener(self, listen_port: int) -> None:
        if listen_port in self.listeners:
            return

        async def on_client_conn(reader: asyncio.StreamReader, writer: asyncio.StreamWriter):
            if self.offline:
                self.stats["fault_drops"] += 1
                writer.close()
                return
            sid = self.next_stream_id
            self.next_stream_id += 2
            self.streams[sid] = (reader, writer)
            self.stats["streams_opened"] += 1
            self._flush_stats()
            await self.send_msg({"type": "tcp_open", "sid": sid, "port": listen_port})
            asyncio.create_task(self._pump_tcp_to_ws(sid, reader))

        server = await asyncio.start_server(on_client_conn, host=self.bind_ip, port=listen_port)
        self.listeners[listen_port] = server
        print(f"[{self.role}] Forward listener bound on {self.bind_ip}:{listen_port}", flush=True)

    async def _handle_ws_message(self, raw: str) -> None:
        msg = json.loads(raw)
        kind = msg.get("type")
        if kind == "hello":
            peer_fp = msg.get("cert_fp")
            if peer_fp != self.expected_peer_fp:
                raise RuntimeError(f"Peer cert fingerprint mismatch: {peer_fp} != {self.expected_peer_fp}")
            peer_nonce = base64.b64decode(msg["nonce"])
            sig = sign_nonce_ed25519(self.key_path, peer_nonce)
            assert self.ws is not None
            await self.ws.send(json.dumps({"type": "auth_proof", "sig": sig}))
        elif kind == "auth_proof":
            if not verify_nonce_ed25519(self.peer_cert_path, self._my_nonce, msg["sig"]):
                raise RuntimeError("Peer Ed25519 challenge-response verification failed")
            self.stats["connected"] = True
            self._flush_stats()
            self.ready_file.parent.mkdir(parents=True, exist_ok=True)
            self.ready_file.write_text("ready\n", encoding="utf-8")
            self.connected_event.set()
            print(f"[{self.role}] Ed25519 mutual-authenticated relay handshake verified", flush=True)
            # Replay cached phases & exposed ports after any reconnect
            for pname, ppayload in list(self.phases.items()):
                await self.send_msg({"type": "phase", "name": pname, "payload": ppayload})
            for exposed_port in list(self.target_ports.keys()):
                await self.send_msg({"type": "expose_port", "port": exposed_port})
        elif not self.connected_event.is_set():
            raise RuntimeError(f"Refused unauthenticated relay frame type={kind}")
        elif kind == "phase":
            name = msg["name"]
            self.phases[name] = msg["payload"]
            ev = self.phase_waiters.setdefault(name, asyncio.Event())
            ev.set()
            self._flush_stats()
        elif kind == "expose_port":
            if self.l3_nic is not None:
                return
            port = int(msg["port"])
            await self._open_local_forward_listener(port)
        elif kind == "fault":
            self.offline = bool(msg.get("offline", False))
            self.delay_ms = int(msg.get("delay_ms", 0))
            if self.offline:
                await self._close_all_streams()
        elif kind == "tcp_open":
            sid = int(msg["sid"])
            port = int(msg["port"])
            if self.offline:
                self.stats["fault_drops"] += 1
                await self.send_msg({"type": "tcp_close", "sid": sid})
                return
            target = self.target_ports.get(port, (self.bind_ip, port))
            try:
                reader, writer = await asyncio.wait_for(
                    asyncio.open_connection(target[0], target[1]),
                    timeout=10.0,
                )
            except Exception:
                await self.send_msg({"type": "tcp_close", "sid": sid})
                return
            self.streams[sid] = (reader, writer)
            self.stats["streams_opened"] += 1
            self._flush_stats()
            asyncio.create_task(self._pump_tcp_to_ws(sid, reader))
        elif kind == "tcp_data":
            sid = int(msg["sid"])
            pair = self.streams.get(sid)
            if pair is None or self.offline:
                return
            data = base64.b64decode(msg["b64"])
            self.stats["bytes_received"] += len(data)
            try:
                pair[1].write(data)
                await pair[1].drain()
            except Exception:
                self.streams.pop(sid, None)
                try:
                    pair[1].close()
                except Exception:
                    pass
                await self.send_msg({"type": "tcp_close", "sid": sid})
        elif kind == "tcp_close":
            sid = int(msg["sid"])
            pair = self.streams.pop(sid, None)
            if pair is not None:
                try:
                    pair[1].close()
                except Exception:
                    pass

    async def _run_ws_session(self, ws) -> None:
        import secrets
        self.ws = ws
        self._my_nonce = secrets.token_bytes(32)
        my_fp = cert_fingerprint_sha256(self.cert_path)
        await ws.send(json.dumps({
            "type": "hello",
            "role": self.role,
            "cert_fp": my_fp,
            "nonce": base64.b64encode(self._my_nonce).decode("ascii"),
        }))
        try:
            async for raw in ws:
                if isinstance(raw, bytes) and raw.startswith(b"\x04"):
                    if self.connected_event.is_set() and not self.offline and self.l3_nic is not None:
                        pkt = raw[1:]
                        self.stats["l3_packets_received"] += 1
                        self.stats["bytes_received"] += len(pkt)
                        self.l3_nic.inject_ipv4(pkt)
                        if self.stats["l3_packets_received"] % 25 == 1:
                            self._flush_stats()
                    elif self.offline:
                        self.stats["fault_drops"] += 1
                    continue
                if isinstance(raw, bytes):
                    raw = raw.decode("utf-8")
                await self._handle_ws_message(raw)
        except Exception as exc:
            # Cleanly ignore normal peer disconnect / abrupt EOF on teardown
            if "ConnectionClosed" not in type(exc).__name__:
                raise
        finally:
            self.connected_event.clear()
            await self._close_all_streams()

    async def start_control_api(self) -> web.AppRunner:
        app = web.Application()

        async def health(_req):
            return web.json_response({"ok": True, "connected": self.connected_event.is_set(), "role": self.role})

        async def get_stats(_req):
            return web.json_response(self.stats)

        async def post_phase(req: web.Request):
            name = req.match_info["name"]
            payload = await req.json()
            self.phases[name] = payload
            ev = self.phase_waiters.setdefault(name, asyncio.Event())
            ev.set()
            await self.send_msg({"type": "phase", "name": name, "payload": payload})
            self._flush_stats()
            return web.json_response({"ok": True, "name": name})

        async def get_phase(req: web.Request):
            name = req.match_info["name"]
            wait_sec = float(req.query.get("wait", "0"))
            if name not in self.phases and wait_sec > 0:
                ev = self.phase_waiters.setdefault(name, asyncio.Event())
                try:
                    await asyncio.wait_for(ev.wait(), timeout=wait_sec)
                except asyncio.TimeoutError:
                    return web.json_response({"ok": False, "error": "timeout"}, status=408)
            if name not in self.phases:
                return web.json_response({"ok": False, "error": "not_found"}, status=404)
            return web.json_response({"ok": True, "name": name, "payload": self.phases[name]})

        async def post_expose(req: web.Request):
            body = await req.json()
            port = int(body["port"])
            local_host = str(body.get("local_host", self.bind_ip))
            local_port = int(body.get("local_port", port))
            self.target_ports[port] = (local_host, local_port)
            if self.l3_nic is not None:
                return web.json_response({"ok": True, "port": port, "target": f"{local_host}:{local_port}", "l3_native": True})
            await self.send_msg({"type": "expose_port", "port": port})
            return web.json_response({"ok": True, "port": port, "target": f"{local_host}:{local_port}"})

        async def post_fault(req: web.Request):
            body = await req.json()
            self.offline = bool(body.get("offline", False))
            self.delay_ms = int(body.get("delay_ms", 0))
            if self.offline:
                await self._close_all_streams()
            await self.send_msg({"type": "fault", "offline": self.offline, "delay_ms": self.delay_ms})
            return web.json_response({"ok": True, "offline": self.offline, "delay_ms": self.delay_ms})

        app.router.add_get("/health", health)
        app.router.add_get("/stats", get_stats)
        app.router.add_post("/phase/{name}", post_phase)
        app.router.add_get("/phase/{name}", get_phase)
        app.router.add_post("/expose", post_expose)
        app.router.add_post("/fault", post_fault)

        runner = web.AppRunner(app)
        await runner.setup()
        site = web.TCPSite(runner, "127.0.0.1", self.control_port)
        await site.start()
        if self.control_unix_socket is not None:
            self.control_unix_socket.parent.mkdir(parents=True, exist_ok=True)
            self.control_unix_socket.unlink(missing_ok=True)
            unix_site = web.UnixSite(runner, str(self.control_unix_socket))
            await unix_site.start()
            self.control_unix_socket.chmod(0o666)
            print(f"[{self.role}] Relay control API also listening on unix:{self.control_unix_socket}", flush=True)
        print(f"[{self.role}] Relay control API listening on 127.0.0.1:{self.control_port}", flush=True)
        return runner

    async def run(self) -> None:
        runner = await self.start_control_api()
        if self.l3_nic is not None:
            self.l3_nic.start(asyncio.get_running_loop(), self._on_l3_outbound)
        try:
            if self.role == "server":
                async with ws_serve(self._run_ws_session, "127.0.0.1", self.ws_port, max_size=4 * 1024 * 1024):
                    print(f"[server] Relay WebSocket listening on 127.0.0.1:{self.ws_port}", flush=True)
                    await asyncio.Future()
            else:
                assert self.origin
                clean_origin = self.origin.strip()
                parsed = urlsplit(clean_origin)
                scheme = "wss" if parsed.scheme == "https" else "ws"
                hostname = parsed.hostname or ""
                port = parsed.port or (443 if scheme == "wss" else 80)
                ws_url = f"{scheme}://{parsed.netloc}/"
                print(f"[client] Target relay WebSocket URL: {ws_url!r}", flush=True)
                consecutive_failures = 0
                while consecutive_failures < 120:
                    raw_sock = None
                    try:
                        connect_kwargs: dict = {
                            "max_size": 4 * 1024 * 1024,
                            "ping_interval": 20,
                            "ping_timeout": 20,
                            "additional_headers": {"X-Pinggy-No-Screen": "1"},
                        }
                        try:
                            socket.getaddrinfo(hostname, port)
                        except OSError:
                            edge_ip, via = await asyncio.to_thread(resolve_relay_edge_ip, hostname)
                            if edge_ip:
                                print(f"[client] OS DNS unavailable for {hostname}; connecting via {via} -> {edge_ip}:{port}", flush=True)
                                raw_sock = await asyncio.to_thread(socket.create_connection, (edge_ip, port), 15)
                                connect_kwargs["sock"] = raw_sock
                                if scheme == "wss":
                                    connect_kwargs["server_hostname"] = hostname
                        async with ws_connect(ws_url, **connect_kwargs) as ws:
                            raw_sock = None
                            consecutive_failures = 0
                            await self._run_ws_session(ws)
                            print("[client] Relay session closed; reconnecting...", flush=True)
                    except Exception as exc:
                        if raw_sock is not None:
                            try:
                                raw_sock.close()
                            except Exception:
                                pass
                        consecutive_failures += 1
                        print(f"[client] Connect attempt {consecutive_failures} failed: {exc}", flush=True)
                        await asyncio.sleep(3)
                raise RuntimeError("Relay client failed to connect after 120 consecutive attempts")
        finally:
            if self.l3_nic is not None:
                self.l3_nic.close()
            self._flush_stats()
            await runner.cleanup()


class MultiClientHub:
    """Multi-client Ed25519 mutual-auth relay hub for 3-Way+ Multi-Client Convergence E2E."""

    def __init__(
        self,
        cert_path: Path,
        key_path: Path,
        peer_certs: dict[str, Path],
        bind_ip: str,
        control_port: int,
        ws_port: int,
        ready_file: Path,
        stats_file: Path,
        l3_nic: BaseL3Nic | None = None,
        l3_local_ip: str | None = None,
        peer_ips: dict[str, str] | None = None,
        control_unix_socket: Path | None = None,
    ):
        self.cert_path = cert_path
        self.key_path = key_path
        self.peer_certs = peer_certs
        self.fp_to_peer = {cert_fingerprint_sha256(p): pid for pid, p in peer_certs.items()}
        self.bind_ip = bind_ip
        self.control_port = control_port
        self.ws_port = ws_port
        self.ready_file = ready_file
        self.stats_file = stats_file
        self.l3_nic = l3_nic
        self.control_unix_socket = control_unix_socket
        self.local_ip_bytes = IPv4Address(l3_local_ip).packed if l3_local_ip else None
        self.ip_to_peer = {IPv4Address(ip).packed: pid for pid, ip in (peer_ips or {}).items()}

        self.clients: dict[str, object] = {}
        self.client_locks: dict[str, asyncio.Lock] = {}
        self.all_ready_event = asyncio.Event()
        self.phases: dict[str, dict] = {}
        self.phase_waiters: dict[str, asyncio.Event] = {}
        self.offline = False
        self.delay_ms = 0
        self.streams: dict[tuple[str, int], tuple[asyncio.StreamReader, asyncio.StreamWriter]] = {}
        self.target_ports: dict[int, tuple[str, int]] = {}
        self.stats = {
            "role": "hub",
            "expected_peers": sorted(peer_certs.keys()),
            "connected_peers": [],
            "l3_mode": l3_nic is not None,
            "l3_packets_sent": 0,
            "l3_packets_received": 0,
            "bytes_sent": 0,
            "bytes_received": 0,
            "streams_opened": 0,
            "fault_drops": 0,
            "phases": [],
        }

    def _flush_stats(self) -> None:
        self.stats["connected_peers"] = sorted(self.clients.keys())
        self.stats["phases"] = sorted(self.phases.keys())
        self.stats_file.parent.mkdir(parents=True, exist_ok=True)
        self.stats_file.write_text(json.dumps(self.stats, indent=2), encoding="utf-8")

    async def send_to(self, peer_id: str, msg: dict) -> None:
        ws = self.clients.get(peer_id)
        if ws is None:
            return
        lock = self.client_locks.setdefault(peer_id, asyncio.Lock())
        raw = json.dumps(msg)
        try:
            async with lock:
                await ws.send(raw)
        except Exception:
            pass

    async def broadcast(self, msg: dict, *, exclude: str | None = None) -> None:
        for pid in list(self.clients.keys()):
            if pid != exclude:
                await self.send_to(pid, msg)

    async def send_l3_to(self, peer_id: str, frame: bytes) -> None:
        ws = self.clients.get(peer_id)
        if ws is None or self.offline:
            return
        lock = self.client_locks.setdefault(peer_id, asyncio.Lock())
        try:
            async with lock:
                await ws.send(frame)
            self.stats["l3_packets_sent"] += 1
            self.stats["bytes_sent"] += len(frame) - 1
            if self.stats["l3_packets_sent"] % 25 == 1:
                self._flush_stats()
        except Exception:
            pass

    async def _route_l3_from_hub(self, pkt: bytes) -> None:
        if self.offline or len(pkt) < 20:
            if self.offline:
                self.stats["fault_drops"] += 1
            return
        if self.delay_ms > 0:
            await asyncio.sleep(self.delay_ms / 1000.0)
        frame = b"\x04" + pkt
        dst = pkt[16:20]
        if dst == MDNS_IP:
            for pid in list(self.clients.keys()):
                await self.send_l3_to(pid, frame)
        elif dst in self.ip_to_peer:
            await self.send_l3_to(self.ip_to_peer[dst], frame)

    def _on_l3_outbound(self, pkt: bytes) -> None:
        if self.offline:
            self.stats["fault_drops"] += 1
            return
        asyncio.create_task(self._route_l3_from_hub(pkt))

    async def _close_peer_streams(self, peer_id: str | None = None) -> None:
        for key, (_, writer) in list(self.streams.items()):
            if peer_id is not None and key[0] != peer_id:
                continue
            self.streams.pop(key, None)
            try:
                writer.close()
            except Exception:
                pass
            self.stats["fault_drops"] += 1
        self._flush_stats()

    async def _pump_tcp_to_peer(self, peer_id: str, sid: int, reader: asyncio.StreamReader) -> None:
        try:
            while True:
                data = await reader.read(32768)
                if not data:
                    break
                if self.offline:
                    self.stats["fault_drops"] += 1
                    break
                if self.delay_ms > 0:
                    await asyncio.sleep(self.delay_ms / 1000.0)
                self.stats["bytes_sent"] += len(data)
                await self.send_to(peer_id, {
                    "type": "tcp_data",
                    "sid": sid,
                    "b64": base64.b64encode(data).decode("ascii"),
                })
        except Exception:
            pass
        finally:
            pair = self.streams.pop((peer_id, sid), None)
            if pair is not None:
                try:
                    pair[1].close()
                except Exception:
                    pass
            await self.send_to(peer_id, {"type": "tcp_close", "sid": sid})
            self._flush_stats()

    async def _run_client_ws(self, ws) -> None:
        import secrets
        my_nonce = secrets.token_bytes(32)
        my_fp = cert_fingerprint_sha256(self.cert_path)
        await ws.send(json.dumps({
            "type": "hello",
            "role": "server",
            "cert_fp": my_fp,
            "nonce": base64.b64encode(my_nonce).decode("ascii"),
        }))
        peer_id: str | None = None
        authed = False
        try:
            async for raw in ws:
                if isinstance(raw, bytes) and raw.startswith(b"\x04"):
                    if authed and peer_id and not self.offline:
                        pkt = raw[1:]
                        if len(pkt) >= 20:
                            self.stats["l3_packets_received"] += 1
                            self.stats["bytes_received"] += len(pkt)
                            dst = pkt[16:20]
                            if dst == self.local_ip_bytes and self.l3_nic is not None:
                                self.l3_nic.inject_ipv4(pkt)
                            elif dst == MDNS_IP:
                                if self.l3_nic is not None:
                                    self.l3_nic.inject_ipv4(pkt)
                                for pid in list(self.clients.keys()):
                                    if pid != peer_id:
                                        await self.send_l3_to(pid, raw)
                            elif dst in self.ip_to_peer and self.ip_to_peer[dst] != peer_id:
                                await self.send_l3_to(self.ip_to_peer[dst], raw)
                            if self.stats["l3_packets_received"] % 25 == 1:
                                self._flush_stats()
                    elif self.offline:
                        self.stats["fault_drops"] += 1
                    continue
                if isinstance(raw, bytes):
                    raw = raw.decode("utf-8")
                msg = json.loads(raw)
                kind = msg.get("type")
                if kind == "hello":
                    peer_fp = msg.get("cert_fp")
                    peer_id = self.fp_to_peer.get(peer_fp)
                    if not peer_id:
                        raise RuntimeError(f"Unknown peer cert fingerprint: {peer_fp}")
                    peer_nonce = base64.b64decode(msg["nonce"])
                    sig = sign_nonce_ed25519(self.key_path, peer_nonce)
                    await ws.send(json.dumps({"type": "auth_proof", "sig": sig}))
                elif kind == "auth_proof":
                    if not peer_id:
                        raise RuntimeError("auth_proof before hello")
                    if not verify_nonce_ed25519(self.peer_certs[peer_id], my_nonce, msg["sig"]):
                        raise RuntimeError(f"Peer {peer_id} Ed25519 verification failed")
                    authed = True
                    self.clients[peer_id] = ws
                    self.client_locks.setdefault(peer_id, asyncio.Lock())
                    print(f"[hub] Authenticated peer={peer_id} ({len(self.clients)}/{len(self.peer_certs)})", flush=True)
                    # Replay all cached phases & exposed ports to this newly connected peer
                    for pname, ppayload in list(self.phases.items()):
                        await self.send_to(peer_id, {"type": "phase", "name": pname, "payload": ppayload})
                    for exposed_port in list(self.target_ports.keys()):
                        await self.send_to(peer_id, {"type": "expose_port", "port": exposed_port})
                    if set(self.clients.keys()) >= set(self.peer_certs.keys()):
                        self.ready_file.parent.mkdir(parents=True, exist_ok=True)
                        self.ready_file.write_text("ready\n", encoding="utf-8")
                        self.all_ready_event.set()
                        print(f"[hub] All {len(self.peer_certs)} peers authenticated — hub READY!", flush=True)
                    self._flush_stats()
                elif not authed or not peer_id:
                    raise RuntimeError(f"Refused unauthenticated frame type={kind}")
                elif kind == "phase":
                    name = msg["name"]
                    self.phases[name] = msg["payload"]
                    ev = self.phase_waiters.setdefault(name, asyncio.Event())
                    ev.set()
                    await self.broadcast({"type": "phase", "name": name, "payload": msg["payload"]}, exclude=peer_id)
                    self._flush_stats()
                elif kind == "tcp_open":
                    sid = int(msg["sid"])
                    port = int(msg["port"])
                    if self.offline:
                        self.stats["fault_drops"] += 1
                        await self.send_to(peer_id, {"type": "tcp_close", "sid": sid})
                        continue
                    target = self.target_ports.get(port, (self.bind_ip, port))
                    try:
                        reader, writer = await asyncio.wait_for(
                            asyncio.open_connection(target[0], target[1]),
                            timeout=10.0,
                        )
                    except Exception:
                        await self.send_to(peer_id, {"type": "tcp_close", "sid": sid})
                        continue
                    self.streams[(peer_id, sid)] = (reader, writer)
                    self.stats["streams_opened"] += 1
                    self._flush_stats()
                    asyncio.create_task(self._pump_tcp_to_peer(peer_id, sid, reader))
                elif kind == "tcp_data":
                    sid = int(msg["sid"])
                    pair = self.streams.get((peer_id, sid))
                    if pair is None or self.offline:
                        continue
                    data = base64.b64decode(msg["b64"])
                    self.stats["bytes_received"] += len(data)
                    try:
                        pair[1].write(data)
                        await pair[1].drain()
                    except Exception:
                        self.streams.pop((peer_id, sid), None)
                        try:
                            pair[1].close()
                        except Exception:
                            pass
                        await self.send_to(peer_id, {"type": "tcp_close", "sid": sid})
                elif kind == "tcp_close":
                    sid = int(msg["sid"])
                    pair = self.streams.pop((peer_id, sid), None)
                    if pair is not None:
                        try:
                            pair[1].close()
                        except Exception:
                            pass
        finally:
            if peer_id and self.clients.get(peer_id) is ws:
                self.clients.pop(peer_id, None)
                await self._close_peer_streams(peer_id)

    async def start_control_api(self) -> web.AppRunner:
        app = web.Application()

        async def health(_req):
            return web.json_response({"ok": True, "connected_peers": sorted(self.clients.keys()), "role": "hub"})

        async def get_stats(_req):
            return web.json_response(self.stats)

        async def post_phase(req: web.Request):
            name = req.match_info["name"]
            payload = await req.json()
            self.phases[name] = payload
            ev = self.phase_waiters.setdefault(name, asyncio.Event())
            ev.set()
            await self.broadcast({"type": "phase", "name": name, "payload": payload})
            self._flush_stats()
            return web.json_response({"ok": True, "name": name})

        async def get_phase(req: web.Request):
            name = req.match_info["name"]
            wait_sec = float(req.query.get("wait", "0"))
            if name not in self.phases and wait_sec > 0:
                ev = self.phase_waiters.setdefault(name, asyncio.Event())
                try:
                    await asyncio.wait_for(ev.wait(), timeout=wait_sec)
                except asyncio.TimeoutError:
                    return web.json_response({"ok": False, "error": "timeout"}, status=408)
            if name not in self.phases:
                return web.json_response({"ok": False, "error": "not_found"}, status=404)
            return web.json_response({"ok": True, "name": name, "payload": self.phases[name]})

        async def post_expose(req: web.Request):
            body = await req.json()
            port = int(body["port"])
            local_host = str(body.get("local_host", self.bind_ip))
            local_port = int(body.get("local_port", port))
            self.target_ports[port] = (local_host, local_port)
            if self.l3_nic is not None:
                return web.json_response({"ok": True, "port": port, "target": f"{local_host}:{local_port}", "l3_native": True})
            await self.broadcast({"type": "expose_port", "port": port})
            return web.json_response({"ok": True, "port": port, "target": f"{local_host}:{local_port}"})

        async def post_fault(req: web.Request):
            body = await req.json()
            self.offline = bool(body.get("offline", False))
            self.delay_ms = int(body.get("delay_ms", 0))
            if self.offline:
                await self._close_peer_streams()
            await self.broadcast({"type": "fault", "offline": self.offline, "delay_ms": self.delay_ms})
            return web.json_response({"ok": True, "offline": self.offline, "delay_ms": self.delay_ms})

        app.router.add_get("/health", health)
        app.router.add_get("/stats", get_stats)
        app.router.add_post("/phase/{name}", post_phase)
        app.router.add_get("/phase/{name}", get_phase)
        app.router.add_post("/expose", post_expose)
        app.router.add_post("/fault", post_fault)

        runner = web.AppRunner(app)
        await runner.setup()
        site = web.TCPSite(runner, "127.0.0.1", self.control_port)
        await site.start()
        if self.control_unix_socket is not None:
            self.control_unix_socket.parent.mkdir(parents=True, exist_ok=True)
            self.control_unix_socket.unlink(missing_ok=True)
            unix_site = web.UnixSite(runner, str(self.control_unix_socket))
            await unix_site.start()
            self.control_unix_socket.chmod(0o666)
            print(f"[hub] Relay control API also listening on unix:{self.control_unix_socket}", flush=True)
        print(f"[hub] Relay control API listening on 127.0.0.1:{self.control_port}", flush=True)
        return runner

    async def run(self) -> None:
        runner = await self.start_control_api()
        if self.l3_nic is not None:
            self.l3_nic.start(asyncio.get_running_loop(), self._on_l3_outbound)
        try:
            async with ws_serve(self._run_client_ws, "127.0.0.1", self.ws_port, max_size=4 * 1024 * 1024):
                print(f"[hub] Multi-client relay WebSocket listening on 127.0.0.1:{self.ws_port}", flush=True)
                await asyncio.Future()
        finally:
            if self.l3_nic is not None:
                self.l3_nic.close()
            self._flush_stats()
            await runner.cleanup()


def _add_l3_args(p: argparse.ArgumentParser) -> None:
    p.add_argument("--control-unix-socket", default=None)
    p.add_argument("--l3-nic-mode", choices=["none", "frame-port", "windivert"], default="none")
    p.add_argument("--l3-frame-port-bin", default=None)
    p.add_argument("--l3-windivert-dll", default=None)
    p.add_argument("--l3-ifname", default=None)
    p.add_argument("--l3-ifindex", type=int, default=0)
    p.add_argument("--l3-local-ip", default=None)
    p.add_argument("--l3-peer-ip", action="append", default=[])
    p.add_argument("--l3-guest-mac", default=None)


def _build_l3_nic(args: argparse.Namespace) -> tuple[BaseL3Nic | None, dict[str, str]]:
    peer_ip_map: dict[str, str] = {}
    peer_ip_list: list[str] = []
    for item in args.l3_peer_ip:
        if "=" in item:
            pid, ip = item.split("=", 1)
            peer_ip_map[pid.strip()] = ip.strip()
            peer_ip_list.append(ip.strip())
        else:
            peer_ip_list.append(item.strip())
    if args.l3_nic_mode == "none":
        return None, peer_ip_map
    if not args.l3_local_ip or not peer_ip_list:
        raise SystemExit("--l3-local-ip and at least one --l3-peer-ip are required when --l3-nic-mode != none")
    if args.l3_nic_mode == "frame-port":
        if not args.l3_frame_port_bin or not args.l3_ifname:
            raise SystemExit("--l3-frame-port-bin and --l3-ifname are required for frame-port mode")
        return (
            FramePortL3Nic(
                frame_port_bin=args.l3_frame_port_bin,
                ifname=args.l3_ifname,
                local_ip=args.l3_local_ip,
                peer_ips=peer_ip_list,
                guest_mac=args.l3_guest_mac,
            ),
            peer_ip_map,
        )
    if args.l3_nic_mode == "windivert":
        if not args.l3_windivert_dll or not args.l3_ifindex:
            raise SystemExit("--l3-windivert-dll and --l3-ifindex are required for windivert mode")
        return (
            WinDivertL3Nic(
                dll_path=args.l3_windivert_dll,
                if_index=args.l3_ifindex,
                local_ip=args.l3_local_ip,
                peer_ips=peer_ip_list,
            ),
            peer_ip_map,
        )
    raise SystemExit(f"Unsupported --l3-nic-mode={args.l3_nic_mode}")


def main() -> int:
    parser = argparse.ArgumentParser(description="Ukkera POS cross-job LAN & phase-sync relay")
    sub = parser.add_subparsers(dest="cmd", required=True)

    p_id = sub.add_parser("identity")
    p_id.add_argument("--work-dir", required=True)

    p_dns = sub.add_parser("wait-dns")
    p_dns.add_argument("--origin-file", required=True)
    p_dns.add_argument("--timeout", type=int, default=60)

    for role in ("server", "client"):
        p = sub.add_parser(role)
        p.add_argument("--cert", required=True)
        p.add_argument("--key", required=True)
        p.add_argument("--peer-cert", required=True)
        p.add_argument("--bind-ip", required=True)
        p.add_argument("--control-port", type=int, default=19440)
        p.add_argument("--ws-port", type=int, default=19441)
        p.add_argument("--origin", default=None)
        p.add_argument("--ready", required=True)
        p.add_argument("--stats", required=True)
        _add_l3_args(p)

    p_hub = sub.add_parser("hub")
    p_hub.add_argument("--cert", required=True)
    p_hub.add_argument("--key", required=True)
    p_hub.add_argument("--peer-cert", action="append", required=True, help="peer_id=/path/to/cert.pem")
    p_hub.add_argument("--bind-ip", required=True)
    p_hub.add_argument("--control-port", type=int, default=19440)
    p_hub.add_argument("--ws-port", type=int, default=19441)
    p_hub.add_argument("--ready", required=True)
    p_hub.add_argument("--stats", required=True)
    _add_l3_args(p_hub)

    args = parser.parse_args()
    if args.cmd == "identity":
        generate_identity(Path(args.work_dir))
        return 0
    if args.cmd == "wait-dns":
        wait_for_origin_dns(Path(args.origin_file), timeout_sec=args.timeout)
        return 0

    l3_nic, peer_ip_map = _build_l3_nic(args)

    if args.cmd == "hub":
        peers: dict[str, Path] = {}
        for item in args.peer_cert:
            pid, cpath = item.split("=", 1)
            peers[pid.strip()] = Path(cpath.strip())
        hub = MultiClientHub(
            cert_path=Path(args.cert),
            key_path=Path(args.key),
            peer_certs=peers,
            bind_ip=args.bind_ip,
            control_port=args.control_port,
            ws_port=args.ws_port,
            ready_file=Path(args.ready),
            stats_file=Path(args.stats),
            l3_nic=l3_nic,
            l3_local_ip=args.l3_local_ip,
            peer_ips=peer_ip_map,
            control_unix_socket=Path(args.control_unix_socket) if args.control_unix_socket else None,
        )
        asyncio.run(hub.run())
        return 0

    bridge = RelayBridge(
        role=args.cmd,
        cert_path=Path(args.cert),
        key_path=Path(args.key),
        peer_cert_path=Path(args.peer_cert),
        bind_ip=args.bind_ip,
        control_port=args.control_port,
        ws_port=args.ws_port,
        origin=args.origin,
        ready_file=Path(args.ready),
        stats_file=Path(args.stats),
        l3_nic=l3_nic,
        control_unix_socket=Path(args.control_unix_socket) if args.control_unix_socket else None,
    )
    asyncio.run(bridge.run())
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
