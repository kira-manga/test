#!/usr/bin/env python3
"""Lightweight TCP-9100 loopback ESC/POS & RJ-11 cash-drawer capture server for live POS E2E tests.

Listens on 127.0.0.1:9100 (configurable), captures every raw TCP payload sent by Ukkera POS's
network ESC/POS printer/drawer adapter, detects ESC/POS commands (ESC @ init, ESC p drawer kick,
GS V cut), persists a JSON log, and exposes a localhost HTTP status/reset API for test assertions.
"""

from __future__ import annotations

import argparse
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
import json
from pathlib import Path
import socket
import threading
import time


ESC_INIT = b"\x1b\x40"
ESC_DRAWER_KICK = b"\x1b\x70"
GS_CUT = b"\x1d\x56"


class CaptureStore:
    def __init__(self, output_path: Path):
        self.output_path = output_path
        self.output_path.parent.mkdir(parents=True, exist_ok=True)
        self._lock = threading.Lock()
        self.events: list[dict] = []
        self._flush()

    def record(self, peer: tuple[str, int], payload: bytes) -> dict:
        event = {
            "seq": len(self.events) + 1,
            "timestamp_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
            "epoch_ms": int(time.time() * 1000),
            "peer": f"{peer[0]}:{peer[1]}",
            "byte_length": len(payload),
            "has_esc_init": ESC_INIT in payload,
            "has_rj11_drawer_kick": ESC_DRAWER_KICK in payload,
            "drawer_kick_count": payload.count(ESC_DRAWER_KICK),
            "has_paper_cut": GS_CUT in payload,
            "raw_hex": payload.hex(),
            "text_utf8": payload.decode("utf-8", errors="replace"),
        }
        with self._lock:
            self.events.append(event)
            self._flush()
        return event

    def summary(self) -> dict:
        with self._lock:
            events = list(self.events)
        return {
            "event_count": len(events),
            "total_bytes": sum(e["byte_length"] for e in events),
            "total_drawer_kicks": sum(e["drawer_kick_count"] for e in events),
            "total_receipt_inits": sum(1 for e in events if e["has_esc_init"]),
            "total_cuts": sum(1 for e in events if e["has_paper_cut"]),
            "events": events,
        }

    def reset(self) -> None:
        with self._lock:
            self.events.clear()
            self._flush()

    def _flush(self) -> None:
        data = {
            "event_count": len(self.events),
            "total_bytes": sum(e["byte_length"] for e in self.events),
            "total_drawer_kicks": sum(e["drawer_kick_count"] for e in self.events),
            "total_receipt_inits": sum(1 for e in self.events if e["has_esc_init"]),
            "total_cuts": sum(1 for e in self.events if e["has_paper_cut"]),
            "events": self.events,
        }
        tmp = self.output_path.with_suffix(".tmp")
        tmp.write_text(json.dumps(data, indent=2, ensure_ascii=False), encoding="utf-8")
        tmp.replace(self.output_path)


def handle_printer_client(conn: socket.socket, peer: tuple[str, int], store: CaptureStore) -> None:
    chunks: list[bytes] = []
    try:
        conn.settimeout(3.0)
        while True:
            try:
                data = conn.recv(65536)
            except socket.timeout:
                break
            if not data:
                break
            chunks.append(data)
            if sum(len(c) for c in chunks) >= 1_048_576:
                break
    finally:
        conn.close()
    payload = b"".join(chunks)
    if payload:
        store.record(peer, payload)


def serve_printer(host: str, port: int, store: CaptureStore, stop_event: threading.Event) -> None:
    srv = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    srv.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    srv.bind((host, port))
    srv.listen(32)
    srv.settimeout(0.5)
    try:
        while not stop_event.is_set():
            try:
                conn, peer = srv.accept()
            except socket.timeout:
                continue
            threading.Thread(
                target=handle_printer_client,
                args=(conn, peer, store),
                daemon=True,
            ).start()
    finally:
        srv.close()


def make_control_handler(store: CaptureStore):
    class ControlHandler(BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):
            return

        def _send_json(self, code: int, body: dict):
            raw = json.dumps(body, ensure_ascii=False).encode("utf-8")
            self.send_response(code)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.end_headers()
            self.wfile.write(raw)

        def do_GET(self):
            if self.path == "/status":
                self._send_json(200, store.summary())
            elif self.path == "/health":
                self._send_json(200, {"ok": True})
            else:
                self._send_json(404, {"error": "not_found"})

        def do_POST(self):
            if self.path == "/reset":
                store.reset()
                self._send_json(200, {"ok": True, "event_count": 0})
            else:
                self._send_json(404, {"error": "not_found"})

    return ControlHandler


def main() -> int:
    parser = argparse.ArgumentParser(description="TCP-9100 ESC/POS & RJ-11 loopback capture server")
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=9100)
    parser.add_argument("--control-port", type=int, default=19100)
    parser.add_argument("--output", required=True)
    args = parser.parse_args()

    store = CaptureStore(Path(args.output))
    stop_event = threading.Event()
    printer_thread = threading.Thread(
        target=serve_printer,
        args=(args.host, args.port, store, stop_event),
        daemon=True,
    )
    printer_thread.start()

    control = ThreadingHTTPServer(("127.0.0.1", args.control_port), make_control_handler(store))
    print(f"TCP-9100 listener ready on {args.host}:{args.port} (control 127.0.0.1:{args.control_port})", flush=True)
    try:
        control.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        stop_event.set()
        control.server_close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
