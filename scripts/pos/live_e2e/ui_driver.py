#!/usr/bin/env python3
"""Unified ui-test-actions v5.9.0 live UI driver for Ukkera POS across Linux, Android, iOS (x86sim), Windows, and macOS.

Supports: linux (AT-SPI2+X11), android (ADB+Daemon), ios (x86sim on Linux or Simulator+AXe), windows (JAB+UIA).
Runs ui-test-actions in transport=local (zero bearer token leakage, sub-50ms commands), captures
screenshots organized by <platform>/<feature>/, records step latencies, and supports accessibility
tree assertions + smart scroll-to-find + TCP-9100 & cross-job relay helpers.
"""

from __future__ import annotations

import hashlib
import io
import json
import os
from pathlib import Path
import secrets
import shutil
import struct
import subprocess
import sys
import threading
import time
import urllib.error
import urllib.request

for _stream in (sys.stdout, sys.stderr):
    try:
        if hasattr(_stream, "reconfigure"):
            _stream.reconfigure(encoding="utf-8", errors="replace")
    except Exception:
        pass


def _import_uita(library_dir: Path):
    if str(library_dir) not in sys.path:
        sys.path.insert(0, str(library_dir))
    from agent import Client, ClientError
    from lease import HoldLease
    return Client, ClientError, HoldLease


def http_json(url: str, method: str = "GET", payload: dict | None = None, timeout: float = 30.0) -> dict:
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    headers = {"Content-Type": "application/json"} if data is not None else {}
    if url.startswith("unix://"):
        import http.client
        import socket as _socket

        rest = url[len("unix://"):]
        # Format: unix:///path/to/sock|/endpoint?query (or unix:///path/to/sock/endpoint)
        if "|" in rest:
            sock_path, req_path = rest.split("|", 1)
        else:
            idx = rest.find(".sock/")
            if idx == -1:
                raise ValueError(f"Invalid unix:// URL (expected .sock/ or |): {url}")
            sock_path = rest[: idx + len(".sock")]
            req_path = rest[idx + len(".sock") :]

        class _UnixHTTPConnection(http.client.HTTPConnection):
            def connect(self):
                s = _socket.socket(_socket.AF_UNIX, _socket.SOCK_STREAM)
                s.settimeout(self.timeout)
                s.connect(sock_path)
                self.sock = s

        conn = _UnixHTTPConnection("localhost", timeout=timeout)
        try:
            conn.request(method, req_path, body=data, headers=headers)
            resp = conn.getresponse()
            body = resp.read().decode("utf-8")
            if resp.status >= 400:
                raise urllib.error.HTTPError(url, resp.status, resp.reason, resp.headers, io.BytesIO(body.encode("utf-8")))
            return json.loads(body)
        finally:
            conn.close()
    req = urllib.request.Request(url, data=data, headers=headers, method=method)
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


class Tcp9100Client:
    def __init__(self, control_url: str = "http://127.0.0.1:19100"):
        self.control_url = control_url.rstrip("/")

    def status(self) -> dict:
        return http_json(f"{self.control_url}/status")

    def reset(self) -> dict:
        return http_json(f"{self.control_url}/reset", method="POST", payload={})

    def wait_for(self, predicate, timeout: float = 10.0) -> dict:
        deadline = time.monotonic() + timeout
        last = {}
        while time.monotonic() < deadline:
            last = self.status()
            if predicate(last):
                return last
            time.sleep(0.25)
        raise AssertionError(f"TCP-9100 expectation not met within {timeout}s; last={json.dumps(last)[:400]}")


class RelayClient:
    def __init__(self, control_url: str = "http://127.0.0.1:19440"):
        self.control_url = control_url.rstrip("/")

    def health(self) -> dict:
        return http_json(f"{self.control_url}/health")

    def publish_phase(self, name: str, payload: dict) -> dict:
        return http_json(f"{self.control_url}/phase/{name}", method="POST", payload=payload)

    def wait_phase(self, name: str, timeout: float = 180.0) -> dict:
        resp = http_json(f"{self.control_url}/phase/{name}?wait={int(timeout)}", timeout=timeout + 15.0)
        if not resp.get("ok"):
            raise AssertionError(f"Phase {name} wait failed: {resp}")
        return resp["payload"]

    def expose_port(self, port: int, local_host: str | None = None, local_port: int | None = None) -> dict:
        body: dict = {"port": int(port)}
        if local_host:
            body["local_host"] = local_host
        if local_port:
            body["local_port"] = int(local_port)
        return http_json(f"{self.control_url}/expose", method="POST", payload=body)

    def set_fault(self, *, offline: bool = False, delay_ms: int = 0) -> dict:
        return http_json(f"{self.control_url}/fault", method="POST", payload={"offline": offline, "delay_ms": delay_ms})


class PosLiveUiSession:
    def __init__(
        self,
        *,
        platform_name: str,
        library_dir: Path,
        work_dir: Path,
        report_dir: Path,
        device: str = "",
        launch_cmd: str = "",
        ready_cmd: str = "",
        duration_minutes: int = 35,
        display_size: str = "1440x900",
        app_ids: str = "",
        ios_axe_path: str = "",
        ios_backend: str = "auto",
        ios_x86sim_path: str = "",
        shard_label: str = "",
    ):
        self.platform = platform_name  # windows | macos | linux | android | ios
        self.library_dir = library_dir
        self.work_dir = work_dir
        self.report_dir = report_dir
        self.device = device
        self.launch_cmd = launch_cmd
        self.ready_cmd = ready_cmd
        self.duration_minutes = duration_minutes
        self.display_size = display_size
        self.app_ids = app_ids
        self.ios_axe_path = ios_axe_path
        self.ios_backend = ios_backend
        self.ios_x86sim_path = ios_x86sim_path
        self.shard_label = shard_label.strip()

        self.work_dir.mkdir(parents=True, exist_ok=True)
        self.report_dir.mkdir(parents=True, exist_ok=True)
        self.logs_dir = self.report_dir / "logs"
        self.logs_dir.mkdir(parents=True, exist_ok=True)
        if self.shard_label:
            self.screenshots_dir = self.report_dir / "screenshots" / self.platform / self.shard_label
        else:
            self.screenshots_dir = self.report_dir / "screenshots" / self.platform
        self.screenshots_dir.mkdir(parents=True, exist_ok=True)

        self.token_file = self.work_dir / "session.token"
        self.stop_file: Path | None = None
        self.heartbeat_stop: threading.Event | None = None
        self.session = None
        self.width = 0
        self.height = 0
        self.screenshot_seq = 0
        self.screenshots: list[dict] = []
        self.steps: list[dict] = []
        self.findings: list[dict] = []

    def is_ios_x86sim(self) -> bool:
        """True when running iOS on Linux via DarwinKit x86sim (no macOS xcrun/CoreSimulator)."""
        if self.platform != "ios":
            return False
        backend = (self.ios_backend or "").strip().lower()
        if backend == "x86sim":
            return True
        if self.ios_x86sim_path:
            return True
        return shutil.which("xcrun") is None

    def start(self) -> None:
        Client, _, HoldLease = _import_uita(self.library_dir)
        token = secrets.token_hex(32)
        self.token_file.write_text(token, encoding="utf-8")
        try:
            os.chmod(self.token_file, 0o600)
        except OSError:
            pass

        env = {
            **os.environ,
            "RUNNER_TEMP": str(self.work_dir),
            "GITHUB_OUTPUT": str(self.work_dir / "github_output.txt"),
            "GITHUB_STEP_SUMMARY": str(self.work_dir / "step_summary.md"),
            "UI_TEST_TARGET": self.platform,
            "UI_TEST_TOKEN_SHA256": hashlib.sha256(token.encode()).hexdigest(),
            "UI_TEST_DURATION": str(self.duration_minutes),
            "UI_TEST_STARTUP_TIMEOUT": "180",
            "UI_TEST_TRANSPORT": "local",
            "UI_TEST_DISPLAY_SIZE": self.display_size,
            "UI_TEST_LAUNCH": self.launch_cmd,
            "UI_TEST_READY": self.ready_cmd,
        }
        if self.device:
            env["UI_TEST_DEVICE"] = self.device
        if self.app_ids:
            env["UI_TEST_APP_IDS"] = self.app_ids
        if self.platform == "android":
            env["UI_TEST_ANDROID_IME"] = "1"
            env["UI_TEST_ANDROID_A11Y_DAEMON"] = "1"
        if self.platform in ("macos", "ios"):
            env["UI_TEST_DISMISS_HOST_NETWORK_PROMPT"] = "1"
        if self.platform == "ios":
            if self.ios_backend:
                env["UI_TEST_IOS_BACKEND"] = self.ios_backend
            if self.ios_x86sim_path:
                env["UI_TEST_IOS_X86SIM"] = self.ios_x86sim_path
            if self.ios_axe_path:
                env["UI_TEST_IOS_AXE"] = self.ios_axe_path
                env["UI_TEST_IOS_SIM_BRIDGE"] = "1"
        if self.platform == "windows" or os.name == "nt":
            if not env.get("UI_TEST_BASH"):
                for candidate in (
                    r"C:\Program Files\Git\bin\bash.exe",
                    r"C:\Program Files\Git\usr\bin\bash.exe",
                ):
                    if Path(candidate).is_file():
                        env["UI_TEST_BASH"] = candidate
                        break

        startup_log = self.work_dir / "uita-startup.log"
        with startup_log.open("wb") as log:
            proc = subprocess.Popen(
                [sys.executable, str(self.library_dir / "lifecycle.py"), "start"],
                env=env,
                stdout=log,
                stderr=subprocess.STDOUT,
            )
            rc = proc.wait(timeout=300)
        if rc != 0:
            tail = startup_log.read_text(encoding="utf-8", errors="replace")[-3000:]
            raise AssertionError(f"ui-test-actions lifecycle start failed (rc={rc}):\n{tail}")

        out_lines = (self.work_dir / "github_output.txt").read_text(encoding="utf-8").splitlines()
        files = [Path(ln.removeprefix("file=")) for ln in out_lines if ln.startswith("file=")]
        if len(files) != 1:
            raise AssertionError(f"Expected 1 connection file in output, got {files}")
        conn_file = files[0]
        self.stop_file = conn_file.parent / "stop"
        marker = conn_file.parent / HoldLease.heartbeat
        marker.touch()
        self.heartbeat_stop = threading.Event()

        def renew():
            while not self.heartbeat_stop.wait(2.0):
                try:
                    marker.touch()
                except OSError:
                    break

        threading.Thread(target=renew, daemon=True).start()
        conn = json.loads(conn_file.read_bytes())
        self.session = Client(conn, self.token_file)
        self.session.identify()
        png = self._fetch_screenshot_bytes()
        if png.startswith(b"\x89PNG\r\n\x1a\n"):
            self.width, self.height = struct.unpack_from(">II", png, 16)
        print(f"[{self.platform}] ui-test-actions v5.9.0 session ready ({self.width}x{self.height})", flush=True)

    def _fetch_screenshot_bytes(self) -> bytes:
        assert self.session is not None
        _, ClientError, _ = _import_uita(self.library_dir)
        last_exc: Exception | None = None
        for attempt in range(3):
            try:
                return self.session.fetch("/v1/screenshot")
            except (ClientError, urllib.error.URLError, TimeoutError, ConnectionResetError) as exc:
                last_exc = exc
                if isinstance(exc, ClientError):
                    status = getattr(exc, "status", None) or getattr(exc, "http_status", None) or 0
                    msg_lower = str(exc).lower()
                    is_transient = (
                        status in (500, 502, 503, 504)
                        or any(f"http {code}" in msg_lower for code in (500, 502, 503, 504))
                        or any(tok in msg_lower for tok in ("connection reset", "timed out", "remote end closed", "broken pipe"))
                    )
                elif isinstance(exc, urllib.error.HTTPError):
                    is_transient = exc.code in (500, 502, 503, 504)
                else:
                    is_transient = True
                if attempt < 2 and is_transient:
                    time.sleep(0.5 * (attempt + 1))
                    continue
                raise
        assert last_exc is not None
        raise last_exc

    def wait_for_first_frame(
        self,
        expected_labels: tuple[str, ...] = (
            "Set up or manage this PC as Master",
            "Administer this computer's Master service",
            "Branch Setup",
            "Set up or inspect the original local branch",
            "Try Demo Mode",
            "Employee Sign-In",
            "Create Store",
            "Store Ready",
        ),
        timeout_s: float = 15.0,
    ) -> None:
        """Wait for the first painted Compose frame and accessibility tree readiness before capturing 001_entry_screen."""
        deadline = time.monotonic() + timeout_s
        while time.monotonic() < deadline:
            snap = self.tree_snapshot(max_nodes=300) or {}
            nodes = snap.get("nodes") or []
            visible_texts = [
                str(n.get(k) or "").strip()
                for n in nodes
                if n.get("visible", True)
                for k in ("text", "name", "label")
                if str(n.get(k) or "").strip()
            ]
            if any(any(lbl in txt for txt in visible_texts) for lbl in expected_labels):
                time.sleep(0.45)
                return
            if len(visible_texts) >= 4:
                time.sleep(0.35)
                return
            time.sleep(0.35)

    def close(self) -> None:
        if self.heartbeat_stop is not None:
            self.heartbeat_stop.set()
        if self.stop_file is not None:
            try:
                self.stop_file.touch()
            except OSError:
                pass
        self.save_reports()

    def cmd(self, name: str, params: dict | None = None, *, check: bool = True) -> dict:
        assert self.session is not None
        _, ClientError, _ = _import_uita(self.library_dir)
        try:
            reply = self.session.command(name, params or {})
        except ClientError as exc:
            if not check:
                return {"ok": False, "error": str(exc)}
            raise
        if check and not reply.get("ok"):
            raise AssertionError(f"[{self.platform}] {name}({params}) failed: {reply}")
        return reply.get("result", {}) if reply.get("ok") else reply

    def screenshot(self, feature: str, slug: str, caption: str = "", *, crop_windows_app: bool = True) -> Path:
        assert self.session is not None
        t0 = time.monotonic()
        raw = self._fetch_screenshot_bytes()
        if not raw.startswith(b"\x89PNG\r\n\x1a\n"):
            raise AssertionError(f"[{self.platform}] screenshot did not return PNG")
        if self.platform == "windows" and crop_windows_app:
            try:
                from PIL import Image
                wins = self.cmd("windows.list", check=False).get("windows", [])
                pos_wins = [w for w in wins if "Ukkera" in (w.get("title") or "")]
                if pos_wins:
                    b = pos_wins[0]["bounds"]
                    img = Image.open(io.BytesIO(raw)).convert("RGB")
                    left, top = max(0, b["x"]), max(0, b["y"])
                    right, bottom = min(img.width, b["x"] + b["width"]), min(img.height, b["y"] + b["height"])
                    if left < right and top < bottom:
                        buf = io.BytesIO()
                        img.crop((left, top, right, bottom)).save(buf, format="PNG")
                        raw = buf.getvalue()
            except Exception:
                pass
        self.screenshot_seq += 1
        if self.shard_label:
            feat_dir = self.screenshots_dir
            feat_dir.mkdir(parents=True, exist_ok=True)
            filename = f"{self.screenshot_seq:03d}_{slug}.png"
            rel_path = f"screenshots/{self.platform}/{self.shard_label}/{filename}"
        else:
            feat_dir = self.screenshots_dir / feature
            feat_dir.mkdir(parents=True, exist_ok=True)
            filename = f"{self.screenshot_seq:03d}_{slug}.png"
            rel_path = f"screenshots/{self.platform}/{feature}/{filename}"
        path = feat_dir / filename
        path.write_bytes(raw)
        w, h = struct.unpack_from(">II", raw, 16)
        elapsed_ms = round((time.monotonic() - t0) * 1000.0, 1)
        entry = {
            "seq": self.screenshot_seq,
            "platform": self.platform,
            "shard": self.shard_label or None,
            "feature": feature,
            "slug": slug,
            "caption": caption or slug.replace("_", " "),
            "rel_path": rel_path,
            "width": w,
            "height": h,
            "bytes": len(raw),
            "sha256": hashlib.sha256(raw).hexdigest(),
            "capture_ms": elapsed_ms,
            "timestamp_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        }
        self.screenshots.append(entry)
        return path

    def capture_failure_screenshot(self, reason: str = "") -> Path | None:
        """Capture 999_failure_state.png and accessibility tree dump on any test failure."""
        if self.session is None:
            return None
        try:
            raw = self._fetch_screenshot_bytes()
            if not raw.startswith(b"\x89PNG\r\n\x1a\n"):
                return None
            self.screenshots_dir.mkdir(parents=True, exist_ok=True)
            path = self.screenshots_dir / "999_failure_state.png"
            path.write_bytes(raw)
            w, h = struct.unpack_from(">II", raw, 16)
            rel_path = (
                f"screenshots/{self.platform}/{self.shard_label}/999_failure_state.png"
                if self.shard_label
                else f"screenshots/{self.platform}/999_failure_state.png"
            )
            self.screenshots.append({
                "seq": 999,
                "platform": self.platform,
                "shard": self.shard_label or None,
                "feature": "failure",
                "slug": "failure_state",
                "caption": f"FAILURE: {reason[:160]}" if reason else "FAILURE STATE",
                "rel_path": rel_path,
                "width": w,
                "height": h,
                "bytes": len(raw),
                "sha256": hashlib.sha256(raw).hexdigest(),
                "capture_ms": 0.0,
                "timestamp_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
            })
            self._dump_diagnostic_tree("failure_state")
            try:
                lines = self.dump_tree_text(max_nodes=1200)
                (self.logs_dir / "failure-tree.txt").write_text("\n".join(lines), encoding="utf-8")
            except Exception:
                pass
            return path
        except Exception:
            return None

    def tree_snapshot(self, max_nodes: int = 800) -> dict:
        return self.cmd("tree.snapshot", {}, check=False)

    def dump_tree_text(self, max_nodes: int = 800) -> list[str]:
        snap = self.tree_snapshot(max_nodes=max_nodes)
        nodes = snap.get("nodes", [])
        out: list[str] = []
        for n in nodes:
            parts = [n.get("role", ""), n.get("label", ""), n.get("text", ""), n.get("name", ""), n.get("value", "")]
            text = " | ".join(p for p in parts if p)
            if text:
                out.append(text)
        return out

    @staticmethod
    def _node_rank(node: dict, query: str) -> tuple[int, int, int]:
        role = str(node.get("role") or "").lower()
        interactive = role in (
            "button", "push button", "push_button", "toggle button", "toggle_button",
            "check box", "checkbox", "check_box", "radio button", "radio_button",
            "text", "textbox", "textfield", "textview", "searchfield", "securefield",
            "edit", "text_field", "password", "password text",
            "password_field", "secure_text_field", "menu item", "menu_item",
            "page tab", "page_tab", "tab", "switch", "link", "combo box", "combobox",
        ) or bool((node.get("properties") or {}).get("clickable")) or bool((node.get("properties") or {}).get("editable"))
        # Note: on Android/iOS Compose, text buttons often have role="button" or clickable=True;
        # on Linux AT-SPI2, headings are role="label" and buttons are role="push button".
        is_heading_label = role in ("label", "static_text", "static text", "heading") and not bool(
            (node.get("properties") or {}).get("clickable")
        )
        texts = [str(node.get(k) or "").strip() for k in ("text", "name", "label")]
        q = query.strip()
        exact = any(t == q for t in texts if t)
        enabled = bool(node.get("enabled", True))
        return (
            0 if (interactive and not is_heading_label) else (1 if not is_heading_label else 2),
            0 if exact else 1,
            0 if enabled else 1,
        )

    @staticmethod
    def _is_editable_node(node: dict) -> bool:
        role = str(node.get("role") or "").lower()
        props = node.get("properties") or {}
        if props.get("editable") is True:
            return True
        if role in (
            "textbox", "textfield", "textview", "searchfield", "securefield",
            "edit", "text_field", "edit_text", "edittext",
            "password", "password text", "password_field", "secure_text_field",
            "search_field", "searchbox", "entry",
        ):
            return props.get("editable") is not False
        if role == "text" and props.get("editable") is not False and (
            props.get("focusable") is True or props.get("focused") is True
        ):
            return True
        return False

    def _pick_best_node(
        self,
        res: dict,
        text_contains: str,
        *,
        exact_only: bool = False,
        prefer_editable: bool = False,
    ) -> dict | None:
        nodes = res.get("nodes") or []
        if exact_only:
            q = text_contains.strip().lower()
            nodes = [
                n for n in nodes
                if any(str(n.get(k) or "").strip().lower() == q for k in ("text", "name", "label"))
            ]
        if not nodes:
            return None
        if prefer_editable:
            best = min(
                nodes,
                key=lambda n: (0 if self._is_editable_node(n) else 1, *self._node_rank(n, text_contains)),
            )
        else:
            best = min(nodes, key=lambda n: self._node_rank(n, text_contains))
        return {"snapshot_id": res["snapshot_id"], "node": best, "matched": len(nodes)}

    def _resolve_android_editable_target(
        self,
        label_contains: str,
        *,
        exact_only: bool = False,
    ) -> dict | None:
        """On Android Compose, OutlinedTextField renders a `textbox` parent/sibling with a separate
        non-editable `text` label node. Resolve the exact enclosing/adjacent editable `textbox`
        so `element.click` and scoped `text.replace` always hit the intended field."""
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        snap_id = snap.get("snapshot_id", "")
        nodes = snap.get("nodes") or []
        q = label_contains.strip().lower()
        exact_indices: list[int] = []
        sub_indices: list[int] = []
        for idx, n in enumerate(nodes):
            if not n.get("visible", True):
                continue
            texts = [str(n.get(k) or "").strip().lower() for k in ("text", "name", "label")]
            if any(t == q for t in texts if t):
                exact_indices.append(idx)
            elif not exact_only and any(q in t for t in texts if t):
                sub_indices.append(idx)
        label_indices = exact_indices + sub_indices
        if not label_indices:
            return None

        # If any matched node is itself editable, prefer it directly.
        for idx in label_indices:
            if self._is_editable_node(nodes[idx]):
                return {"snapshot_id": snap_id, "node": nodes[idx]}

        editable_indices = [
            idx for idx, n in enumerate(nodes)
            if n.get("visible", True) and n.get("enabled", True) and self._is_editable_node(n)
        ]
        if not editable_indices:
            return None

        for lbl_idx in label_indices:
            lbl_node = nodes[lbl_idx]
            lb = lbl_node.get("bounds") or {}
            has_lb = bool(lb and lb.get("width", 0) > 0 and lb.get("height", 0) > 0)
            if has_lb:
                lcx = lb["x"] + lb["width"] / 2.0
                lcy = lb["y"] + lb["height"] / 2.0
                # 1) Smallest editable textbox whose bounds contain the label center (Compose OutlinedTextField).
                containing = []
                for eidx in editable_indices:
                    eb = nodes[eidx].get("bounds") or {}
                    if (
                        eb.get("width", 0) > 0
                        and eb.get("height", 0) > 0
                        and eb["x"] - 12 <= lcx <= eb["x"] + eb["width"] + 12
                        and eb["y"] - 28 <= lcy <= eb["y"] + eb["height"] + 28
                    ):
                        area = eb["width"] * eb["height"]
                        containing.append((area, abs(eidx - lbl_idx), eidx))
                if containing:
                    containing.sort()
                    return {"snapshot_id": snap_id, "node": nodes[containing[0][2]]}

                # 2) Nearest editable textbox vertically overlapping or directly adjacent (<= 110px).
                nearby = []
                for eidx in editable_indices:
                    eb = nodes[eidx].get("bounds") or {}
                    if eb.get("width", 0) > 0 and eb.get("height", 0) > 0:
                        ecy = eb["y"] + eb["height"] / 2.0
                        dy = abs(ecy - lcy)
                        if dy <= 110:
                            nearby.append((dy, abs(eidx - lbl_idx), eidx))
                if nearby:
                    nearby.sort()
                    return {"snapshot_id": snap_id, "node": nodes[nearby[0][2]]}

            # 3) Tree-order fallback: Compose emits `textbox`, `view`, `text | <label>` in sequence.
            preceding = [eidx for eidx in editable_indices if eidx < lbl_idx and lbl_idx - eidx <= 5]
            if preceding:
                return {"snapshot_id": snap_id, "node": nodes[preceding[-1]]}
        return None

    def find_node(
        self,
        text_contains: str,
        *,
        timeout_ms: int = 8000,
        scroll_attempts: int = 0,
        direction: str = "down",
        exact_only: bool = False,
        prefer_editable: bool = False,
        scroll_step_timeout_ms: int = 800,
        bidirectional: bool = True,
    ) -> dict | None:
        res = self.cmd(
            "element.wait",
            {"selector": {"text_contains": text_contains}, "state": "present", "timeout_ms": timeout_ms},
            check=False,
        )
        if res.get("matched", 0) >= 1 and res.get("nodes"):
            picked = self._pick_best_node(res, text_contains, exact_only=exact_only, prefer_editable=prefer_editable)
            if picked is not None:
                return picked
        settle = 0.45 if self.platform == "ios" else 0.35
        step_timeout = max(300, int(scroll_step_timeout_ms))
        for _ in range(scroll_attempts):
            if direction == "up":
                self.scroll_up()
            else:
                self.scroll_down()
            time.sleep(settle)
            res = self.cmd(
                "element.wait",
                {"selector": {"text_contains": text_contains}, "state": "present", "timeout_ms": step_timeout},
                check=False,
            )
            if res.get("matched", 0) >= 1 and res.get("nodes"):
                picked = self._pick_best_node(res, text_contains, exact_only=exact_only, prefer_editable=prefer_editable)
                if picked is not None:
                    return picked
        # If scanning in `direction` overshot (e.g., iOS swipe inertia or keyboard shift pushed the
        # target above the viewport), scan back in the opposite direction before giving up.
        if bidirectional and scroll_attempts > 0 and self.platform == "ios":
            reverse_dir = "down" if direction == "up" else "up"
            reverse_steps = min(scroll_attempts + 1, 5)
            for _ in range(reverse_steps):
                if reverse_dir == "up":
                    self.scroll_up()
                else:
                    self.scroll_down()
                time.sleep(settle)
                res = self.cmd(
                    "element.wait",
                    {"selector": {"text_contains": text_contains}, "state": "present", "timeout_ms": step_timeout},
                    check=False,
                )
                if res.get("matched", 0) >= 1 and res.get("nodes"):
                    picked = self._pick_best_node(res, text_contains, exact_only=exact_only, prefer_editable=prefer_editable)
                    if picked is not None:
                        return picked
        return None

    def _is_onscreen(self, node: dict, *, for_input: bool = False) -> bool:
        b = node.get("bounds") or {}
        if not b or b.get("width", 0) <= 0 or b.get("height", 0) <= 0:
            return bool(node.get("visible", True))
        cy = b["y"] + b["height"] / 2.0
        role = str(node.get("role") or "").lower()
        node_text = " ".join(str(node.get(k) or "") for k in ("name", "label", "text", "value"))
        is_sticky_header = any(
            hdr in node_text
            for hdr in (
                "العربية", "English", "Change language", "Language", "اللغة", "Sign out", "تسجيل الخروج",
                "Lock now", "القفل الآن", "Device choices", "Back to device choices",
                "Lock setup", "Review setup again", "Switch language", "تغيير اللغة",
            )
        )
        is_header_clipped = (
            self.platform in ("windows", "macos")
            and not is_sticky_header
            and (role in ("textbox", "text", "edittext", "password") or b.get("height", 0) < 32)
        )
        if is_header_clipped:
            top_margin = 125
        elif self.platform == "ios":
            # On iPhone (402x874), TopAppBar spans y=60..118. Setup screens have no workspace tab row
            # (e.g. 'Create Store' starts at y=155, cy=179), so use 124px top safe margin.
            top_margin = 55 if is_sticky_header else 124
        else:
            top_margin = 20 if self.platform == "windows" else (28 if self.platform == "macos" else 30)
        if self.platform == "ios":
            # Keep text inputs well above the 350pt iOS software keyboard when for_input=True.
            bottom_margin = 390 if for_input else 110
        elif self.platform == "android" and not for_input and bool(
            {str(node.get(k) or "").strip() for k in ("name", "label", "text", "value")}
            & {
                "Sell", "Orders", "Drawer", "Dashboard", "More",
                "بيع", "البيع", "الطلبات", "الدرج", "درج النقدية", "لوحة التحكم", "المزيد",
            }
        ):
            # Bottom NavigationBar tabs sit directly at the bottom edge on API 29 / compact screens.
            bottom_margin = 4
        else:
            bottom_margin = 95 if self.platform in ("macos", "windows") else (65 if self.platform == "android" else 55)
        return top_margin <= cy <= max(top_margin + 50, self.height - bottom_margin)

    def _dump_diagnostic_tree(self, slug: str) -> None:
        try:
            diag_dir = self.report_dir / "diagnostics"
            diag_dir.mkdir(parents=True, exist_ok=True)
            lines = self.dump_tree_text(max_nodes=800)
            (diag_dir / f"tree_{slug}.txt").write_text("\n".join(lines), encoding="utf-8")
        except Exception:
            pass

    def _click_params(self, snapshot_id: str, node_id: str) -> dict:
        params: dict = {"snapshot_id": snapshot_id, "id": node_id}
        if self.platform == "android":
            params["hold_ms"] = 50
        return params

    def _bring_onscreen_and_click(
        self,
        text_contains: str,
        *,
        timeout_ms: int = 10000,
        scroll_attempts: int = 10,
        direction: str = "down",
        exact_only: bool = False,
        prefer_editable: bool = False,
    ) -> dict:
        _, ClientError, _ = _import_uita(self.library_dir)
        found = self.find_node(
            text_contains,
            timeout_ms=timeout_ms,
            scroll_attempts=scroll_attempts,
            direction=direction,
            exact_only=exact_only,
            prefer_editable=prefer_editable,
        )
        if not found:
            slug = text_contains[:24].replace(" ", "_").replace("/", "_")
            self.screenshot("diagnostics", f"missing_{slug}", f"Missing control: {text_contains}")
            self._dump_diagnostic_tree(f"missing_{slug}")
            raise AssertionError(f"[{self.platform}] Could not find control containing '{text_contains}'")

        last_cy: float | None = None
        prev_cy: float | None = None
        stuck_count = 0
        scan_dir = direction
        zero_bounds_count = 0
        prescroll_done = False
        disabled_hits = 0
        for attempt in range(scroll_attempts + 6):
            node = found["node"]
            b = node.get("bounds") or {}
            has_box = bool(b and b.get("height", 0) > 0 and b.get("width", 0) > 0)
            if has_box:
                last_cy = b["y"] + b["height"] / 2.0
            # Pre-scroll on macOS, Windows, Android, and iOS when clearly outside the safe viewport
            # (e.g. behind macOS Dock, Windows Taskbar, Android nav bar, or iOS home indicator).
            if not prescroll_done and self.platform in ("macos", "windows", "android", "ios") and not self._is_onscreen(node, for_input=prefer_editable):
                if attempt == 0 or attempt % 6 == 0:
                    print(
                        f"[{self.platform}] pre-scroll attempt={attempt} label={text_contains!r} bounds={b} visible={node.get('visible')} scan_dir={scan_dir} stuck={stuck_count}",
                        flush=True,
                    )
                if has_box:
                    cy = b["y"] + b["height"] / 2.0
                    if prev_cy is not None and abs(cy - prev_cy) < 4.0:
                        stuck_count += 1
                    else:
                        stuck_count = 0
                    prev_cy = cy
                    dist = abs(cy - (self.height / 2.0))
                    # Proportional scroll distance so deep Grant lists scroll quickly on macOS/Windows.
                    boost = max(1, min(14, int(dist / 140.0)))
                    want_up = cy < (124 if self.platform == "ios" else 130)
                    # If the page is already at top/bottom scroll limit and the control is clearly
                    # visible within the viewport, stop pre-scrolling and fall through to click it directly!
                    if stuck_count >= 2 and 55 <= cy <= self.height - 55:
                        prescroll_done = True
                    elif self.platform == "ios" and want_up and cy >= 65 and stuck_count >= 1:
                        # Already at top of scroll container on a non-tabbed screen (e.g. onboarding header); safe to click.
                        prescroll_done = True
                    elif stuck_count >= 2:
                        # Either we hit the viewport boundary or accessibility reports clamped sentinel bounds
                        # for offscreen nodes (e.g., Windows JAB y<=0). Flip direction to sweep the other way.
                        scan_dir = "down" if (want_up if stuck_count == 2 else scan_dir == "up") else "up"
                        stuck_count = 0
                        if scan_dir == "up":
                            self.scroll_up(multiplier=5)
                        else:
                            self.scroll_down(multiplier=5)
                    elif want_up:
                        self.scroll_up(multiplier=boost)
                    else:
                        self.scroll_down(multiplier=boost)
                else:
                    zero_bounds_count += 1
                    # Blind-scan step MUST stay smaller than the usable viewport (~600px on 1024x768)
                    # so we never vault completely over a 48px button between snapshots!
                    blind_mult = 2 if self.platform == "windows" else 5
                    flip_at = 10 if direction == "up" else (max(8, scroll_attempts // 2) if scroll_attempts <= 24 else 999)
                    if zero_bounds_count == flip_at:
                        scan_dir = "down" if scan_dir == "up" else "up"
                    if scan_dir == "up":
                        self.scroll_up(multiplier=blind_mult)
                    else:
                        self.scroll_down(multiplier=blind_mult)
                if not prescroll_done:
                    time.sleep(0.55 if (self.is_ios_x86sim() and prefer_editable) else 0.32)
                    refound = self.find_node(text_contains, timeout_ms=3000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                    if refound:
                        found = refound
                    continue
            if self.platform == "ios" and not prefer_editable and has_box and (b["y"] + b["height"]) > 530:
                snap_kb = self.cmd("tree.snapshot", {}, check=False) or {}
                kb_nodes = snap_kb.get("nodes") or []
                kb_open = any(
                    str(kn.get(k) or "").strip() in ("Passwords", "space")
                    for kn in kb_nodes
                    for k in ("name", "label", "text")
                )
                if kb_open:
                    # Dismiss iOS software keyboard / scroll button clear of keyboard top (y~540)
                    self.scroll_down(multiplier=2)
                    time.sleep(0.4)
                    refound_kb = self.find_node(text_contains, timeout_ms=2000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                    if refound_kb:
                        found = refound_kb
                        node = found["node"]
                        b = node.get("bounds") or {}
                    if b.get("height", 0) > 0 and (b["y"] + b["height"]) > 530:
                        # Tap neutral header area to dismiss keyboard if scroll didn't clear it
                        self.cmd("pointer.click", {"x": int(self.width // 2), "y": 175}, check=False)
                        time.sleep(0.45)
                        refound_kb2 = self.find_node(text_contains, timeout_ms=2000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                        if refound_kb2:
                            found = refound_kb2
                            node = found["node"]
                else:
                    # tree.snapshot bumped the server snapshot_id; refresh `found` from the fresh snapshot!
                    refound_same = self.find_node(text_contains, timeout_ms=2000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                    if refound_same:
                        found = refound_same
                        node = found["node"]
            try:
                self.cmd("element.click", self._click_params(found["snapshot_id"], node["id"]))
                time.sleep(0.35)
                return node
            except ClientError as exc:
                msg = str(exc).lower()
                print(
                    f"[{self.platform}] element.click failed attempt={attempt} label={text_contains!r} role={node.get('role')} bounds={b} exc={exc}",
                    flush=True,
                )
                if "disabled" in msg:
                    disabled_hits += 1
                    if disabled_hits >= 2:
                        raise AssertionError(f"[{self.platform}] Control '{text_contains}' is disabled") from exc
                    time.sleep(0.5)
                    refound = self.find_node(text_contains, timeout_ms=2000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                    if refound:
                        found = refound
                    continue
                if "stale" in msg or "backend_failed" in msg or "503" in msg:
                    time.sleep(1.0 if ("backend_failed" in msg or "503" in msg) else 0.4)
                    refound = (
                        self.find_node(text_contains, timeout_ms=4000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                        or self.find_node(text_contains, timeout_ms=3000, scroll_attempts=2, direction="up", exact_only=exact_only, prefer_editable=prefer_editable)
                        or self.find_node(text_contains, timeout_ms=3000, scroll_attempts=2, direction="down", exact_only=exact_only, prefer_editable=prefer_editable)
                    )
                    if refound:
                        found = refound
                        continue
                    raise AssertionError(f"[{self.platform}] Control '{text_contains}' disappeared after {msg}")
                if b and b.get("width", 0) > 0 and b.get("height", 0) > 0 and self._is_onscreen(node) and (
                    "not_actionable" in msg or "unclickable" in msg
                ):
                    cx = int(b["x"] + b["width"] / 2.0)
                    cy = int(b["y"] + b["height"] / 2.0)
                    self.cmd("pointer.click", {"x": cx, "y": cy})
                    time.sleep(0.35)
                    return node
                if "offscreen" in msg or "not_actionable" in msg or "not_visible" in msg or "hidden" in msg:
                    self.cmd("element.scroll_into_view", {"selector": {"text_contains": text_contains}}, check=False)
                    if (b and (b["y"] + b.get("height", 0) / 2.0) < 95) or direction == "up":
                        self.scroll_up(multiplier=2 if direction == "up" else 1)
                    else:
                        self.scroll_down()
                    time.sleep(0.4)
                    refound = self.find_node(text_contains, timeout_ms=3000, scroll_attempts=0, exact_only=exact_only, prefer_editable=prefer_editable)
                    if refound:
                        found = refound
                    continue
                raise
        raise AssertionError(f"[{self.platform}] Control '{text_contains}' remained offscreen/unclickable after {scroll_attempts} scrolls")

    def click_text(self, text_contains: str, *, timeout_ms: int = 10000, scroll_attempts: int = 10, direction: str = "down") -> dict:
        return self._bring_onscreen_and_click(text_contains, timeout_ms=timeout_ms, scroll_attempts=scroll_attempts, direction=direction)

    def press_key(self, key_name: str) -> dict:
        """Press a single named key across all platforms, routing x86sim through keyboard.press."""
        if self.is_ios_x86sim():
            key_map = {
                "BackSpace": "backspace",
                "Delete": "delete",
                "Return": "return",
                "Enter": "enter",
                "Escape": "escape",
                "Tab": "tab",
                "space": "space",
            }
            mapped = key_map.get(key_name, key_name.strip().lower())
            return self.cmd("keyboard.press", {"keys": [mapped]}, check=False)
        return self.cmd("key.press", {"key": key_name}, check=False)

    def clear_field(
        self,
        label_contains: str | None = None,
        *,
        scroll_attempts: int = 8,
        direction: str = "down",
        exact_only: bool = False,
    ) -> None:
        """Clear a focused or labeled text field cleanly across Linux, Android, and iOS (x86sim & CoreSim)."""
        target_ref: dict | None = None
        if label_contains:
            found = self.find_node(
                label_contains,
                timeout_ms=6000,
                scroll_attempts=scroll_attempts,
                direction=direction,
                exact_only=exact_only,
                prefer_editable=True,
            )
            if found:
                target_ref = {"snapshot_id": found["snapshot_id"], "id": found["node"]["id"]}
            self._bring_onscreen_and_click(
                label_contains,
                timeout_ms=6000,
                scroll_attempts=scroll_attempts,
                direction=direction,
                exact_only=exact_only,
                prefer_editable=True,
            )
            time.sleep(0.3)

        if self.is_ios_x86sim():
            if target_ref:
                r = self.cmd("text.clear", target_ref, check=False)
                if not (isinstance(r, dict) and r.get("ok") is False):
                    time.sleep(0.25)
                    return
            r = self.cmd("text.clear", {}, check=False)
            if isinstance(r, dict) and r.get("ok") is False:
                for _ in range(16):
                    self.cmd("keyboard.press", {"keys": ["backspace"]}, check=False)
            time.sleep(0.25)
            return

        if self.platform == "ios":
            self.cmd("key.combo", {"keys": ["Meta", "a"]}, check=False)
            time.sleep(0.15)
            self.cmd("key.press", {"key": "BackSpace"}, check=False)
            time.sleep(0.2)
            return

        r = self.cmd("text.clear", {}, check=False)
        if isinstance(r, dict) and r.get("ok") is False:
            if self.platform in ("linux", "windows", "macos"):
                mod = "Meta" if self.platform == "macos" else "Control"
                self.cmd("key.combo", {"keys": [mod, "a"]}, check=False)
                time.sleep(0.1)
                self.cmd("key.press", {"key": "BackSpace"}, check=False)
        time.sleep(0.2)

    def type_text(
        self,
        value: str,
        *,
        replace: bool = False,
        is_password: bool = False,
    ) -> None:
        """Type text into the currently focused field across all backends."""
        self._enter_focused_text(value, replace=replace, is_password=is_password)

    def _x86sim_find_secure_refs_with_y(self) -> list[tuple[float, dict]]:
        """Return (cy, fresh snapshot ref) pairs for visible iOS x86sim password/secure fields sorted top-to-bottom."""
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        snap_id = snap.get("snapshot_id", "")
        if not snap_id:
            return []
        refs: list[tuple[float, float, dict]] = []
        for n in (snap.get("nodes") or []):
            if not n.get("visible", True) or not n.get("enabled", True):
                continue
            props = n.get("properties") or {}
            role = str(n.get("role") or "").lower()
            lbl = " ".join(str(n.get(k) or "") for k in ("name", "label", "text")).strip().lower()
            is_pw = (
                bool(props.get("password"))
                or bool(n.get("password"))
                or role in ("password_field", "secure_text_field", "password")
                or "secure field" in lbl
            )
            if is_pw:
                b = n.get("bounds") or {}
                cy = float(b.get("y", 0)) + float(b.get("height", 0)) / 2.0
                refs.append((cy, float(b.get("x", 0)), {"snapshot_id": snap_id, "id": n["id"]}))
        refs.sort(key=lambda item: (item[0], item[1]))
        return [(item[0], item[2]) for item in refs]

    def _x86sim_find_secure_refs(self) -> list[dict]:
        """Return fresh snapshot refs for visible iOS x86sim password/secure fields sorted top-to-bottom."""
        return [ref for _, ref in self._x86sim_find_secure_refs_with_y()]

    def _x86sim_enter_text(
        self,
        value: str,
        *,
        replace: bool = True,
        is_password: bool = False,
        target_ref: dict | None = None,
        label_contains: str | None = None,
        secret_index: int = 0,
    ) -> None:
        """Route text entry on Linux DarwinKit x86sim strictly through ui-test-actions v5.9.0 (zero xcrun)."""
        time.sleep(0.55)
        if is_password:
            # Scoped text.insert on a password node triggers automation._scoped_text -> _sensitive=True
            # -> ios_x86sim.secure_entry (native secure typing, never touches pasteboard).
            # Note: tapping a Compose iOS password field changes its AX label from "Password" to
            # "Secure field" and shifts bounds when the software keyboard animates in, causing
            # HTTP 409 stale_snapshot: target_changed on an older ref. Always track the clicked y
            # coordinate so we pick the exact Secure field even if an earlier password field
            # scrolled off the top of the screen!
            candidate_refs: list[dict] = []
            if target_ref:
                candidate_refs.append(target_ref)
            clicked_cy: float | None = None
            for attempt in range(6):
                ref = candidate_refs[attempt] if attempt < len(candidate_refs) else None
                fresh_node = None
                if ref is None:
                    # Only grab a lone already-focused "Secure field" when EITHER we already clicked
                    # our target (clicked_cy is not None) OR this is the first password field
                    # (secret_index == 0) AND the unfocused label is gone. When secret_index > 0
                    # (e.g. Confirm password) and clicked_cy is still None, a lone "Secure field" in
                    # the AX tree is the PREVIOUSLY focused Password field — never steal it!
                    unfocused_label_present = bool(
                        label_contains
                        and self.find_node(label_contains, timeout_ms=400, scroll_attempts=0, prefer_editable=True)
                    )
                    allow_lone_secure = (clicked_cy is not None) or (secret_index == 0 and not unfocused_label_present)
                    sec_y_now = self._x86sim_find_secure_refs_with_y() if allow_lone_secure else []
                    if len(sec_y_now) == 1 and (clicked_cy is None or abs(sec_y_now[0][0] - clicked_cy) <= 160.0):
                        picked_y, ref = sec_y_now[0]
                        if attempt >= 1 and 124 <= picked_y <= 460:
                            self.cmd("pointer.click", {"x": int(self.width // 2), "y": int(picked_y)}, check=False)
                            time.sleep(0.35)
                            sec_y2 = self._x86sim_find_secure_refs_with_y()
                            if sec_y2:
                                sec_y2.sort(key=lambda item: abs(item[0] - picked_y))
                                ref = sec_y2[0][1]
                    elif len(sec_y_now) > 1:
                        if clicked_cy is not None:
                            sec_y_now.sort(key=lambda item: abs(item[0] - clicked_cy))
                            picked_y, ref = sec_y_now[0]
                        else:
                            picked_y, ref = sec_y_now[min(secret_index, len(sec_y_now) - 1)]
                if ref is None:
                    if label_contains:
                        fresh = self.find_node(label_contains, timeout_ms=1500, scroll_attempts=0, prefer_editable=True)
                        if not fresh and clicked_cy is None:
                            for _ in range(2):
                                self.scroll_down(multiplier=2)
                                time.sleep(0.35)
                                fresh = self.find_node(label_contains, timeout_ms=1500, scroll_attempts=0, prefer_editable=True)
                                if fresh:
                                    break
                        elif fresh and ((fresh["node"].get("bounds") or {}).get("y", 0) + (fresh["node"].get("bounds") or {}).get("height", 0) / 2.0) > 460:
                            for _ in range(2):
                                self.scroll_down(multiplier=2)
                                time.sleep(0.35)
                                fresh = self.find_node(label_contains, timeout_ms=1500, scroll_attempts=0, prefer_editable=True)
                                if fresh:
                                    b_chk = fresh["node"].get("bounds") or {}
                                    cy_chk = (b_chk["y"] + b_chk["height"] / 2.0) if b_chk.get("height", 0) > 0 else 0
                                    if 124 <= cy_chk <= 460:
                                        break
                        if fresh:
                            fresh_node = fresh["node"]
                            b = fresh_node.get("bounds") or {}
                            cy = (b["y"] + b["height"] / 2.0) if b.get("height", 0) > 0 else 0
                            # Only pointer-click to move focus when retrying (attempt >= 1) and unobstructed,
                            # so attempt=0 doesn't trigger the iOS Select/Select All callout on an already-focused field.
                            if attempt >= 1 and 124 <= cy <= 760:
                                cx = int(b["x"] + b["width"] / 2.0)
                                clicked_cy = cy
                                self.cmd("pointer.click", {"x": cx, "y": int(cy)}, check=False)
                                time.sleep(0.35)
                                fresh2 = self.find_node(label_contains, timeout_ms=1200, scroll_attempts=0, prefer_editable=True)
                                if fresh2:
                                    fresh = fresh2
                                    ref = {"snapshot_id": fresh["snapshot_id"], "id": fresh["node"]["id"]}
                                else:
                                    sec_y = self._x86sim_find_secure_refs_with_y()
                                    if sec_y:
                                        sec_y.sort(key=lambda item: abs(item[0] - cy))
                                        if abs(sec_y[0][0] - cy) <= 95.0:
                                            ref = sec_y[0][1]
                            if ref is None and fresh:
                                ref = {"snapshot_id": fresh["snapshot_id"], "id": fresh["node"]["id"]}
                    if ref is None:
                        sec_y = self._x86sim_find_secure_refs_with_y()
                        picked_y = None
                        if sec_y and clicked_cy is not None:
                            sec_y.sort(key=lambda item: abs(item[0] - clicked_cy))
                            if abs(sec_y[0][0] - clicked_cy) <= 120.0:
                                picked_y, ref = sec_y[0]
                        elif sec_y:
                            picked_y, ref = sec_y[min(secret_index, len(sec_y) - 1)]
                        if attempt >= 1 and picked_y is not None and 124 <= picked_y <= 760:
                            self.cmd("pointer.click", {"x": int(self.width // 2), "y": int(picked_y)}, check=False)
                            time.sleep(0.35)
                            sec_y2 = self._x86sim_find_secure_refs_with_y()
                            if sec_y2:
                                sec_y2.sort(key=lambda item: abs(item[0] - picked_y))
                                if abs(sec_y2[0][0] - picked_y) <= 120.0:
                                    ref = sec_y2[0][1]
                if ref:
                    r = self.cmd(
                        "text.insert",
                        {**ref, "text": value, "replace": replace},
                        check=False,
                    )
                    if not (isinstance(r, dict) and r.get("ok") is False):
                        time.sleep(0.35)
                        return
                    err_str = str(r.get("error") or r)
                    if "text_mismatch" in err_str:
                        time.sleep(0.35)
                        return
                    print(f"[ios/x86sim] scoped password text.insert attempt={attempt} retry: {err_str}", flush=True)
                    if "stale_snapshot" in err_str or "foreground_changed" in err_str:
                        time.sleep(0.35)
                        continue
                    # On Compose iOS, scoped replace=True can return HTTP 422 (element_not_actionable)
                    # OR HTTP 503 (backend_failed) while the field IS focused with the software keyboard
                    # open. NEVER blindly scroll_down (which dismisses the iOS keyboard!); instead try
                    # unscoped focused text.insert while the keyboard is still open, then re-tap the
                    # field center, and finally fall back to clipboard.set + Paste.
                    if "element_not_actionable" in err_str or "backend_failed" in err_str:
                        # Always click the target password field BEFORE unscoped text.insert so we never
                        # type into an unfocused void (e.g. after scroll_down dismissed keyboard focus).
                        clicked_pw = False
                        if label_contains:
                            pw_lbl = self.find_node(label_contains, timeout_ms=1200, scroll_attempts=0, prefer_editable=True)
                            if pw_lbl and self._is_editable_node(pw_lbl["node"]):
                                pb = pw_lbl["node"].get("bounds") or {}
                                py = (pb["y"] + pb["height"] / 2.0) if pb.get("height", 0) > 0 else 0
                                if pb.get("width", 0) > 0 and 124 <= py <= 760:
                                    clicked_cy = py
                                    self.cmd("pointer.click", {"x": int(pb["x"] + pb["width"] / 2.0), "y": int(py)}, check=False)
                                    time.sleep(0.55)
                                    clicked_pw = True
                        if not clicked_pw:
                            sec_retry = self._x86sim_find_secure_refs_with_y()
                            if sec_retry:
                                if clicked_cy is not None:
                                    sec_retry.sort(key=lambda item: abs(item[0] - clicked_cy))
                                    tap_y = sec_retry[0][0]
                                else:
                                    tap_y = sec_retry[min(secret_index, len(sec_retry) - 1)][0]
                                if 124 <= tap_y <= 760:
                                    clicked_cy = tap_y
                                    self.cmd("pointer.click", {"x": int(self.width // 2), "y": int(tap_y)}, check=False)
                                    time.sleep(0.55)
                                    clicked_pw = True
                        if replace:
                            # Re-read the focused secure field's LIVE post-keyboard y before tapping
                            # (never tap stale pre-keyboard clicked_cy onto the open software keyboard!).
                            live_y, live_len = self._ios_secure_field_live_state(label_contains, clicked_cy)
                            if live_y is not None:
                                clicked_cy = live_y
                            if live_len > 0:
                                if live_y is not None and 124 <= live_y < self.height * 0.52:
                                    self.cmd("pointer.click", {"x": int(self.width // 2), "y": int(live_y)}, check=False)
                                    time.sleep(0.3)
                                sel_all = self.find_node("Select All", timeout_ms=500, scroll_attempts=0, exact_only=True)
                                if sel_all:
                                    self.cmd("element.click", self._click_params(sel_all["snapshot_id"], sel_all["node"]["id"]), check=False)
                                    time.sleep(0.25)
                                cut_btn = self.find_node("Cut", timeout_ms=500, scroll_attempts=0, exact_only=True)
                                if cut_btn:
                                    self.cmd("element.click", self._click_params(cut_btn["snapshot_id"], cut_btn["node"]["id"]), check=False)
                                    time.sleep(0.15)
                                    self.cmd("clipboard.set", {"text": ""}, check=False)
                                else:
                                    for _ in range(min(max(live_len + 4, 8), 32)):
                                        self.cmd("keyboard.press", {"keys": ["backspace"]}, check=False)
                                    time.sleep(0.15)
                                # Verify cleared; if bullets remain (e.g. keyboard.press no-op on Secure field
                                # inside netns), clear via software keyboard 'delete' key.
                                _, rem_len = self._ios_secure_field_live_state(label_contains, clicked_cy)
                                if rem_len > 0:
                                    self._ios_x86sim_soft_keyboard_delete(min(max(rem_len + 4, 8), 48))
                        r_plain = self.cmd("text.insert", {"text": value}, check=False)
                        r_plain_ok = not (isinstance(r_plain, dict) and r_plain.get("ok") is False) or "text_mismatch" in str(r_plain)
                        if r_plain_ok:
                            time.sleep(0.45)
                            # Verify the secure field actually received bullets (on x86sim inside netns,
                            # unscoped text.insert can return ok=True while typing 0 chars into a Secure field).
                            _, pw_len = self._ios_secure_field_live_state(label_contains, clicked_cy)
                            if pw_len > 0:
                                return
                            print(
                                f"[ios/x86sim] unscoped password text.insert left {label_contains or 'Secure field'!r} empty; "
                                f"trying software keyboard fallback",
                                flush=True,
                            )
                        if self._ios_x86sim_type_soft_keyboard(value):
                            time.sleep(0.35)
                            _, typed_len = self._ios_secure_field_live_state(label_contains, clicked_cy)
                            if typed_len > 0:
                                return
                            print(
                                f"[ios/x86sim] software keyboard typing left {label_contains or 'Secure field'!r} unverified; "
                                f"trying clipboard.set+Paste fallback",
                                flush=True,
                            )
                        if label_contains and self._ios_x86sim_clipboard_paste(
                            value,
                            label_contains,
                            already_focused=True,
                            is_password=True,
                            target_y=clicked_cy,
                        ):
                            time.sleep(0.35)
                            return
                    elif "offscreen" in err_str:
                        self.scroll_down(multiplier=2)
                    time.sleep(0.4)
            # Last-resort fallback: type via x86sim focused text.insert
            r = self.cmd("text.insert", {"text": value}, check=False)
            if isinstance(r, dict) and r.get("ok") is False:
                err_str = str(r.get("error") or r)
                if "text_mismatch" not in err_str:
                    raise RuntimeError(f"[ios/x86sim] password text.insert failed: {r}")
            time.sleep(0.35)
            return

        # Plain text field on x86sim:
        # Retry up to 3 times if Compose/UIKit scroll deceleration ate the initial focus tap
        # (which makes both scoped text.replace and unscoped text.insert return HTTP 422 element_not_actionable).
        cur_ref = target_ref
        last_res: dict = {"ok": False, "error": "uninitialized"}
        for attempt in range(3):
            if attempt > 0 and label_contains:
                time.sleep(0.6)
                refound = self.find_node(label_contains, timeout_ms=2500, scroll_attempts=0, prefer_editable=True)
                if not refound:
                    for _ in range(2):
                        self.scroll_up(multiplier=1)
                        time.sleep(0.5)
                        refound = self.find_node(label_contains, timeout_ms=2500, scroll_attempts=0, prefer_editable=True)
                        if refound:
                            break
                if refound:
                    rb = refound["node"].get("bounds") or {}
                    ry = (rb["y"] + rb["height"] / 2.0) if rb.get("height", 0) > 0 else 0
                    if ry > 500:
                        self.scroll_down(multiplier=1)
                        time.sleep(0.6)
                        refound = self.find_node(label_contains, timeout_ms=2500, scroll_attempts=0, prefer_editable=True) or refound
                    elif 0 < ry < 155:
                        self.scroll_up(multiplier=1)
                        time.sleep(0.6)
                        refound = self.find_node(label_contains, timeout_ms=2500, scroll_attempts=0, prefer_editable=True) or refound
                    self.cmd("element.click", self._click_params(refound["snapshot_id"], refound["node"]["id"]), check=False)
                    time.sleep(0.6)
                    refound2 = self.find_node(label_contains, timeout_ms=2000, scroll_attempts=0, prefer_editable=True)
                    cur_ref = (
                        {"snapshot_id": refound2["snapshot_id"], "id": refound2["node"]["id"]}
                        if refound2
                        else {"snapshot_id": refound["snapshot_id"], "id": refound["node"]["id"]}
                    )

            # 1) Try native verified text.replace (x86sim type --into @ref --clear) when replace=True.
            fell_back_from_replace = False
            if replace:
                replace_params: dict = {"text": value}
                if cur_ref:
                    replace_params.update(cur_ref)
                r = self.cmd("text.replace", replace_params, check=False)
                if not (isinstance(r, dict) and r.get("ok") is False):
                    time.sleep(0.3)
                    return
                err_str = str(r.get("error") or r)
                if "text_mismatch" in err_str and label_contains and self._ios_field_has_value(label_contains, value):
                    time.sleep(0.3)
                    return
                fell_back_from_replace = True
                print(f"[ios/x86sim] text.replace attempt={attempt} fallback -> clear+insert for {label_contains or 'focused'!r}: {err_str}", flush=True)
                cleared = False
                if label_contains:
                    cleared = self._ios_clear_field_verified(label_contains, cur_ref)
                else:
                    self.cmd("text.clear", cur_ref or {}, check=False)
                    time.sleep(0.15)
                    for _ in range(24):
                        self.cmd("keyboard.press", {"keys": ["backspace"]}, check=False)
                    time.sleep(0.2)
                if label_contains and len(value.strip()) >= 8 and cleared:
                    # Only attempt clipboard Paste first when field is verified empty (never splice into existing text).
                    if self._ios_x86sim_clipboard_paste(value, label_contains, already_focused=True):
                        if self._ios_wait_field_value(label_contains, value, timeout_s=2.0):
                            return
                        self._ios_clear_field_verified(label_contains, cur_ref)

            # 2) Append via text.insert (works for printable ASCII on x86sim).
            r = self.cmd("text.insert", {"text": value}, check=False)
            last_res = r if isinstance(r, dict) else {"ok": False, "error": str(r)}
            if not (isinstance(r, dict) and r.get("ok") is False):
                time.sleep(0.35)
                if not (fell_back_from_replace and label_contains and value.strip()):
                    return
                if self._ios_wait_field_value(label_contains, value, timeout_s=2.4):
                    return
                print(
                    f"[ios/x86sim] post-insert mismatch/truncation for {label_contains!r} "
                    f"(observed={self._ios_field_text(label_contains)!r}); clearing and falling back to clipboard.set+Paste",
                    flush=True,
                )
                self._ios_clear_field_verified(label_contains, cur_ref)
                if self._ios_x86sim_clipboard_paste(value, label_contains, already_focused=True):
                    if self._ios_wait_field_value(label_contains, value, timeout_s=2.0):
                        return
                    self._ios_clear_field_verified(label_contains, cur_ref)
                continue
            err_str = str(r.get("error") or r)
            if "text_mismatch" in err_str:
                if not label_contains or self._ios_wait_field_value(label_contains, value, timeout_s=1.5):
                    return
                self._ios_clear_field_verified(label_contains, cur_ref)
                continue
            if "element_not_actionable" in err_str or "stale_snapshot" in err_str or "foreground_changed" in err_str:
                continue
            break

        # 3) Last-resort fallback for non-ASCII (e.g. Arabic) or unsupported characters:
        #    use ui-test-actions clipboard.set (backed by x86sim pbcopy — zero xcrun!) + Paste callout.
        print(f"[ios/x86sim] text.insert fallback -> clipboard.set+Paste for {label_contains or 'focused'!r}: {last_res.get('error') or last_res}", flush=True)
        if label_contains:
            if replace:
                self._ios_clear_field_verified(label_contains, cur_ref)
            if self._ios_x86sim_clipboard_paste(value, label_contains, already_focused=True):
                if self._ios_wait_field_value(label_contains, value, timeout_s=2.0):
                    return
        raise RuntimeError(f"[ios/x86sim] text entry failed for {label_contains or 'focused'!r}: {last_res}")

    def _enter_focused_text(self, value: str, *, replace: bool = True, is_password: bool = False) -> None:
        if self.is_ios_x86sim():
            self._x86sim_enter_text(value, replace=replace, is_password=is_password)
            return
        # On macOS CoreSimulator (Compose Multiplatform UITextInput), tapping fields in the lower
        # half of the screen (y > 500) triggers BringIntoViewRequester / keyboard-inset focus
        # transitions (~0.8-1.1s); wait 1.5s so UITextInput is 100% settled as first responder
        # before AXe sends the first character.
        time.sleep(1.5 if self.platform == "ios" else 0.2)
        if self.platform == "ios":
            # On macOS iOS Simulator (Compose Multiplatform UITextInput + AXe v2.1.1), text.replace
            # silently no-ops on freshly focused fields, whereas direct text.insert works reliably.
            # Password fields expose masked bullets in UIAccessibility, causing text.insert's
            # read-back check to return HTTP 409 (text_mismatch: different) even when all chars land.
            if replace:
                self.cmd("key.combo", {"keys": ["Meta", "a"]}, check=False)
                time.sleep(0.15)
                self.cmd("key.press", {"key": "BackSpace"}, check=False)
                time.sleep(0.15)
            r = self.cmd("text.insert", {"text": value}, check=False)
            if isinstance(r, dict) and r.get("ok") is False:
                err_str = str(r.get("error") or r)
                if "text_mismatch" not in err_str:
                    raise RuntimeError(f"[ios] text.insert failed: {r}")
                if not is_password:
                    print(f"[ios] text.insert reported text_mismatch (will verify via snapshot): {err_str}", flush=True)
            time.sleep(0.45)
            return
        if replace:
            r = self.cmd("text.replace", {"text": value}, check=False)
            # Note: cmd() returns reply.get("result", {}) on ok=True (which may be {}),
            # and {"ok": False, ...} on failure. Never treat {} as failure or text gets doubled!
            if isinstance(r, dict) and r.get("ok") is False:
                if self.platform in ("linux", "windows", "macos"):
                    mod = "Meta" if self.platform == "macos" else "Control"
                    self.cmd("key.combo", {"keys": [mod, "a"]}, check=False)
                    time.sleep(0.1)
                    self.cmd("key.press", {"key": "BackSpace"}, check=False)
                    time.sleep(0.1)
                self.cmd("text.insert", {"text": value})
        else:
            self.cmd("text.insert", {"text": value})
        time.sleep(0.25)

    def _ios_field_text(self, label_contains: str) -> str | None:
        """Read current exact value/text of the editable iOS node matching label_contains."""
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        nodes = snap.get("nodes") or []
        lbl = label_contains.strip()
        for n in nodes:
            if not self._is_editable_node(n):
                continue
            meta = " ".join(str(n.get(k) or "") for k in ("name", "label"))
            val = str(n.get("value") or "").strip()
            txt = str(n.get("text") or "").strip()
            if lbl in meta or lbl in txt:
                return val if val else ("" if (not txt or lbl in txt) else txt)
        return None

    def _ios_field_has_value(self, label_contains: str, value: str) -> bool:
        """Verify that the specific iOS textbox for label_contains equals value (no doubling/splicing)."""
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        nodes = snap.get("nodes") or []
        probe = value.strip()
        lbl = label_contains.strip()
        for n in nodes:
            if not self._is_editable_node(n):
                continue
            val = str(n.get("value") or "").strip()
            txt = str(n.get("text") or "").strip()
            meta = " ".join(str(n.get(k) or "") for k in ("name", "label"))
            if (lbl in meta or lbl in txt) and (val == probe if val else txt == probe):
                return True
            if len(probe) >= 4 and (val == probe or txt == probe):
                return True
        return False

    def _ios_wait_field_value(self, label_contains: str, value: str, *, timeout_s: float = 2.0) -> bool:
        """Poll AX snapshot until x86sim flushes long text.insert / Paste values."""
        deadline = time.monotonic() + timeout_s
        while True:
            if self._ios_field_has_value(label_contains, value):
                return True
            if time.monotonic() >= deadline:
                return False
            time.sleep(0.4)

    def _ios_clear_field_verified(self, label_contains: str, cur_ref: dict | None = None) -> bool:
        """Clear an iOS x86sim text field and verify it is empty via AX snapshot."""
        cur = self._ios_field_text(label_contains)
        if cur == "":
            return True
        if cur_ref:
            self.cmd("text.clear", cur_ref, check=False)
            time.sleep(0.2)
            cur = self._ios_field_text(label_contains)
            if cur == "":
                return True
        # Trigger native iOS Select All -> Cut callout by tapping the focused editable field
        # (never call undefined key.combo/key.press on v5.9.0 x86sim).
        found = self.find_node(label_contains, timeout_ms=2000, scroll_attempts=0, prefer_editable=True)
        if found and self._is_editable_node(found["node"]):
            fb = found["node"].get("bounds") or {}
            if fb.get("width", 0) > 20 and fb.get("height", 0) > 10:
                self.cmd(
                    "pointer.click",
                    {"x": int(fb["x"] + fb["width"] / 2.0), "y": int(fb["y"] + fb["height"] / 2.0)},
                    check=False,
                )
                time.sleep(0.3)
        sel_all = self.find_node("Select All", timeout_ms=700, scroll_attempts=0, exact_only=True)
        if sel_all:
            self.cmd("element.click", self._click_params(sel_all["snapshot_id"], sel_all["node"]["id"]), check=False)
            time.sleep(0.25)
        cut_btn = self.find_node("Cut", timeout_ms=700, scroll_attempts=0, exact_only=True)
        if cut_btn:
            self.cmd("element.click", self._click_params(cut_btn["snapshot_id"], cut_btn["node"]["id"]), check=False)
            time.sleep(0.25)
            cur = self._ios_field_text(label_contains)
            if cur == "":
                return True
        # Fallback: move caret to right inner edge and use v5.9.0 keyboard.press backspace
        # (or software keyboard 'delete' key strictly inside the lower keyboard region).
        found2 = self.find_node(label_contains, timeout_ms=2000, scroll_attempts=0, prefer_editable=True)
        if found2 and self._is_editable_node(found2["node"]):
            fb2 = found2["node"].get("bounds") or {}
            if fb2.get("width", 0) > 20 and fb2.get("height", 0) > 10:
                rx = int(fb2["x"] + fb2["width"] - 10)
                ry = int(fb2["y"] + fb2["height"] / 2.0)
                self.cmd("pointer.click", {"x": rx, "y": ry}, check=False)
                time.sleep(0.2)
        n_bs = min(max(len(cur or "") + 4, 12), 64)
        for _ in range(n_bs):
            self.cmd("keyboard.press", {"keys": ["backspace"]}, check=False)
        time.sleep(0.25)
        cur = self._ios_field_text(label_contains)
        if cur == "":
            return True
        # Final fallback: tap the iOS software keyboard lowercase 'delete' key (role='key', y >= 55% height).
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        kb_delete = None
        for n in snap.get("nodes") or []:
            if str(n.get("role") or "").lower() != "key":
                continue
            raw_lbls = [str(n.get(k) or "").strip() for k in ("name", "label", "text")]
            if "delete" not in raw_lbls:
                continue
            db = n.get("bounds") or {}
            if db.get("width", 0) > 0 and db.get("height", 0) > 0:
                dy = db["y"] + db["height"] / 2.0
                if dy >= self.height * 0.55:
                    kb_delete = (int(db["x"] + db["width"] / 2.0), int(dy))
                    break
        if kb_delete:
            for _ in range(min(max(len(cur or "") + 4, 12), 64)):
                self.cmd("pointer.click", {"x": kb_delete[0], "y": kb_delete[1]}, check=False)
            time.sleep(0.25)
        return self._ios_field_text(label_contains) == ""

    def _ios_secure_field_live_state(
        self,
        label_contains: str | None,
        hint_y: float | None,
    ) -> tuple[float | None, int]:
        """Return (live_cy, bullet_len) for the target visible iOS secure field from a fresh snapshot."""
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        best: tuple[float, float | None, int] | None = None
        for n_pw in snap.get("nodes") or []:
            if not self._is_editable_node(n_pw):
                continue
            lbl_pw = " ".join(str(n_pw.get(k) or "") for k in ("name", "label", "text")).lower()
            props_pw = n_pw.get("properties") or {}
            role_pw = str(n_pw.get("role") or "").lower()
            is_sec_node = (
                bool(props_pw.get("password"))
                or bool(n_pw.get("password"))
                or "secure" in role_pw
                or "password" in role_pw
                or "secure field" in lbl_pw
                or (label_contains and label_contains.lower() in lbl_pw)
            )
            if not is_sec_node:
                continue
            nb = n_pw.get("bounds") or {}
            ny = (nb["y"] + nb["height"] / 2.0) if nb.get("height", 0) > 0 else None
            val_pw = str(n_pw.get("value") or "").strip()
            # Prefer currently focused / "Secure field" node, then closest to hint_y.
            priority = 0.0 if ("secure field" in lbl_pw or bool(n_pw.get("focused"))) else 1000.0
            dist = abs(ny - hint_y) if (ny is not None and hint_y is not None) else 0.0
            score = priority + dist
            if best is None or score < best[0]:
                best = (score, ny, len(val_pw))
        if best is None:
            return (None, 0)
        return (best[1], best[2])

    def _ios_x86sim_soft_keyboard_delete(self, count: int) -> bool:
        """Tap the iOS software keyboard 'delete' key `count` times (strictly lower 45% of screen)."""
        kmap = self._ios_x86sim_soft_keyboard_map()
        low_map = {k.lower(): v for k, v in kmap.items()}
        del_pt = low_map.get("delete")
        if not del_pt:
            return False
        for _ in range(count):
            res = self.cmd("pointer.click", {"x": del_pt[0], "y": del_pt[1]}, check=False)
            if isinstance(res, dict) and res.get("ok") is False:
                return False
            time.sleep(0.08)
        time.sleep(0.2)
        return True

    def _ios_x86sim_soft_keyboard_map(self) -> dict[str, tuple[int, int]]:
        """Read visible iOS software keyboard key centers (role='key', lower 45% of screen)."""
        snap = self.cmd("tree.snapshot", {}, check=False) or {}
        key_map: dict[str, tuple[int, int]] = {}
        min_y = self.height * 0.55
        for n in snap.get("nodes") or []:
            if not n.get("visible", True) or not n.get("enabled", True):
                continue
            if str(n.get("role") or "").lower() != "key":
                continue
            b = n.get("bounds") or {}
            if b.get("width", 0) <= 0 or b.get("height", 0) <= 0:
                continue
            cy = b["y"] + b["height"] / 2.0
            if cy < min_y:
                continue
            cx = int(b["x"] + b["width"] / 2.0)
            cy_i = int(cy)
            for k in ("name", "label", "text"):
                raw = str(n.get(k) or "").strip()
                if raw and raw not in key_map:
                    key_map[raw] = (cx, cy_i)
        return key_map

    def _ios_x86sim_type_soft_keyboard(self, value: str) -> bool:
        """Type printable ASCII into the currently focused iOS field by tapping real UIKit keyboard keys.

        Used as a secret-safe fallback when `x86sim type --into` returns HTTP 503 (`backend_failed`)
        on Compose iOS `Secure field` inside isolated network namespaces. Never logs `value`.
        """
        if not value or not all(32 <= ord(ch) <= 126 for ch in value):
            return False

        def _find_special(kmap: dict[str, tuple[int, int]], aliases: tuple[str, ...]) -> tuple[int, int] | None:
            low_map = {k.lower(): v for k, v in kmap.items()}
            for alias in aliases:
                if alias in low_map:
                    return low_map[alias]
            return None

        kmap = self._ios_x86sim_soft_keyboard_map()
        if not kmap:
            return False

        # Common UIKit AX labels for punctuation on iOS English software keyboard.
        punct_aliases: dict[str, tuple[str, ...]] = {
            "!": ("!", "exclamation mark"),
            "@": ("@", "commercial at", "at"),
            "#": ("#", "number sign", "hash"),
            "$": ("$", "dollar sign"),
            "%": ("%", "percent sign"),
            "^": ("^", "circumflex accent"),
            "&": ("&", "ampersand"),
            "*": ("*", "asterisk"),
            "(": ("(", "left parenthesis"),
            ")": (")", "right parenthesis"),
            "-": ("-", "hyphen", "minus"),
            "_": ("_", "underscore", "low line"),
            "+": ("+", "plus sign"),
            "=": ("=", "equals sign"),
            "/": ("/", "slash", "solidus"),
            "\\": ("\\", "backslash", "reverse solidus"),
            "|": ("|", "vertical line", "pipe"),
            "~": ("~", "tilde"),
            "`": ("`", "grave accent", "backtick"),
            "<": ("<", "less-than sign", "less than"),
            ">": (">", "greater-than sign", "greater than"),
            "[": ("[", "left square bracket"),
            "]": ("]", "right square bracket"),
            "{": ("{", "left curly bracket"),
            "}": ("}", "right curly bracket"),
            ":": (":", "colon"),
            ";": (";", "semicolon"),
            ".": (".", "period", "full stop"),
            ",": (",", "comma"),
            "?": ("?", "question mark"),
            "'": ("'", "apostrophe"),
            '"': ('"', "quotation mark"),
        }

        typed_count = 0

        def _abort() -> bool:
            if typed_count > 0:
                self._ios_x86sim_soft_keyboard_delete(typed_count)
            return False

        def _tap(pt: tuple[int, int], pause: float = 0.14) -> bool:
            res = self.cmd("pointer.click", {"x": pt[0], "y": pt[1]}, check=False)
            if isinstance(res, dict) and res.get("ok") is False:
                return False
            time.sleep(pause)
            return True

        def _ensure_letters_plane() -> bool:
            nonlocal kmap
            if any(c in kmap for c in ("q", "Q", "a", "A")):
                return True
            pt = _find_special(kmap, ("letters", "more, letters", "abc"))
            if not pt or not _tap(pt, pause=0.28):
                return False
            kmap = self._ios_x86sim_soft_keyboard_map()
            return any(c in kmap for c in ("q", "Q", "a", "A"))

        def _find_punct(ch: str) -> tuple[int, int] | None:
            if ch in kmap:
                return kmap[ch]
            return _find_special(kmap, punct_aliases.get(ch, (ch.lower(),)))

        for ch in value:
            if ch == " ":
                sp = _find_special(kmap, ("space",))
                if not sp or not _tap(sp, pause=0.2):
                    return _abort()
                typed_count += 1
                # On iOS, tapping space from 123/#+= auto-switches back to the letters plane.
                kmap = self._ios_x86sim_soft_keyboard_map()
                continue
            if "a" <= ch <= "z":
                if not _ensure_letters_plane():
                    return _abort()
                if ch not in kmap and ch.upper() in kmap:
                    for _ in range(2):
                        sh = _find_special(kmap, ("shift",))
                        if not sh or not _tap(sh, pause=0.22):
                            return _abort()
                        kmap = self._ios_x86sim_soft_keyboard_map()
                        if ch in kmap:
                            break
                pt = kmap.get(ch)
                if not pt or not _tap(pt):
                    return _abort()
                typed_count += 1
                continue
            if "A" <= ch <= "Z":
                if not _ensure_letters_plane():
                    return _abort()
                if ch not in kmap:
                    for _ in range(2):
                        sh = _find_special(kmap, ("shift",))
                        if not sh or not _tap(sh, pause=0.22):
                            return _abort()
                        kmap = self._ios_x86sim_soft_keyboard_map()
                        if ch in kmap:
                            break
                pt = kmap.get(ch)
                if not pt or not _tap(pt, pause=0.18):
                    return _abort()
                typed_count += 1
                # iOS automatically unshifts after one uppercase letter; refresh so the next char sees exact state.
                kmap = self._ios_x86sim_soft_keyboard_map()
                continue
            # Digit or symbol:
            pt = _find_punct(ch)
            if not pt:
                num_btn = _find_special(kmap, ("numbers", "more, numbers", "123"))
                if num_btn and _tap(num_btn, pause=0.28):
                    kmap = self._ios_x86sim_soft_keyboard_map()
                    pt = _find_punct(ch)
            if not pt:
                sym_btn = _find_special(kmap, ("symbols", "more, symbols", "more", "#+="))
                if sym_btn and _tap(sym_btn, pause=0.28):
                    kmap = self._ios_x86sim_soft_keyboard_map()
                    pt = _find_punct(ch)
            if not pt or not _tap(pt):
                return _abort()
            typed_count += 1

        print(f"[ios/x86sim] typed {typed_count} chars via iOS software keyboard fallback", flush=True)
        return True

    def _ios_tap_paste_callout(
        self,
        label_contains: str,
        *,
        already_focused: bool = False,
        is_password: bool = False,
        target_y: float | None = None,
    ) -> bool:
        """Invoke native iOS Select All -> Paste callout on an already-copied pasteboard."""
        def _tap_target_field() -> None:
            if is_password:
                sec_y = self._x86sim_find_secure_refs_with_y()
                if sec_y:
                    if target_y is not None:
                        sec_y.sort(key=lambda item: abs(item[0] - target_y))
                    ty = sec_y[0][0]
                    if 124 <= ty <= 760:
                        self.cmd("pointer.click", {"x": int(self.width // 2), "y": int(ty)}, check=False)
                        return
                found_sec = self.find_node("Secure field", timeout_ms=1500, scroll_attempts=0, prefer_editable=True)
                if found_sec:
                    self.cmd("element.click", self._click_params(found_sec["snapshot_id"], found_sec["node"]["id"]), check=False)
                    return
            found_lbl = self.find_node(label_contains, timeout_ms=2500, scroll_attempts=0, prefer_editable=True)
            if found_lbl:
                fb = (found_lbl["node"].get("bounds") or {})
                if not already_focused and fb.get("height", 0) > 0 and (fb["y"] + fb["height"] / 2.0) > 540:
                    self.scroll_down(multiplier=1)
                    time.sleep(0.55)
                    found_lbl = self.find_node(label_contains, timeout_ms=2000, scroll_attempts=0, prefer_editable=True)
                if found_lbl:
                    self.cmd("element.click", self._click_params(found_lbl["snapshot_id"], found_lbl["node"]["id"]), check=False)

        if not already_focused:
            self._bring_onscreen_and_click(
                label_contains,
                timeout_ms=5000,
                scroll_attempts=4,
                prefer_editable=True,
            )
            time.sleep(0.5)
        if not is_password and not self.is_ios_x86sim():
            self.cmd("key.combo", {"keys": ["Meta", "a"]}, check=False)
            time.sleep(0.1)
            self.cmd("key.press", {"key": "BackSpace"}, check=False)
            time.sleep(0.15)
        for _ in range(2):
            if self.find_node("Paste", timeout_ms=600, scroll_attempts=0, exact_only=True) or \
               self.find_node("Select All", timeout_ms=400, scroll_attempts=0, exact_only=True):
                break
            _tap_target_field()
            time.sleep(0.35)
        sel_all = self.find_node("Select All", timeout_ms=800, scroll_attempts=0, exact_only=True)
        if sel_all:
            self.cmd("element.click", self._click_params(sel_all["snapshot_id"], sel_all["node"]["id"]), check=False)
            time.sleep(0.35)
        paste = self.find_node("Paste", timeout_ms=1500, scroll_attempts=0, exact_only=True)
        if not paste:
            _tap_target_field()
            time.sleep(0.35)
            paste = self.find_node("Paste", timeout_ms=1500, scroll_attempts=0, exact_only=True)
        if paste:
            self.cmd("element.click", self._click_params(paste["snapshot_id"], paste["node"]["id"]), check=False)
            time.sleep(0.35)
            return True
        return False

    def _ios_x86sim_clipboard_paste(
        self,
        value: str,
        label_contains: str,
        *,
        already_focused: bool = False,
        is_password: bool = False,
        target_y: float | None = None,
    ) -> bool:
        """Set guest pasteboard through ui-test-actions clipboard.set (zero xcrun) and paste."""
        res = self.cmd("clipboard.set", {"text": value}, check=False)
        if isinstance(res, dict) and res.get("ok") is False:
            return False
        time.sleep(0.2)
        try:
            return self._ios_tap_paste_callout(
                label_contains,
                already_focused=already_focused,
                is_password=is_password,
                target_y=target_y,
            )
        finally:
            if is_password:
                self.cmd("clipboard.set", {"text": ""}, check=False)

    def _ios_pbcopy_paste(self, value: str, label_contains: str, *, already_focused: bool = False) -> bool:
        """Copy exact text to macOS CoreSimulator pasteboard and paste via native iOS callout.

        Never invokes `xcrun` on Linux/x86sim; returns False cleanly when `xcrun` is absent.
        """
        if self.is_ios_x86sim() or shutil.which("xcrun") is None:
            return False
        if not self.device:
            return False
        subprocess.run(
            ["xcrun", "simctl", "pbcopy", self.device],
            input=value.encode("utf-8"),
            check=False,
        )
        time.sleep(0.2)
        return self._ios_tap_paste_callout(label_contains, already_focused=already_focused)

    def fill_field(
        self,
        label_contains: str,
        value: str,
        *,
        scroll_attempts: int = 10,
        replace: bool = True,
        direction: str = "down",
        exact_only: bool = False,
    ) -> None:
        if self.is_ios_x86sim():
            node = self._bring_onscreen_and_click(
                label_contains,
                timeout_ms=8000,
                scroll_attempts=scroll_attempts,
                direction=direction,
                exact_only=exact_only,
                prefer_editable=True,
            )
            # Re-fetch fresh snapshot_id after bring-onscreen click so scoped text.replace targets the exact ref.
            fresh = self.find_node(
                label_contains,
                timeout_ms=3000,
                scroll_attempts=0,
                exact_only=exact_only,
                prefer_editable=True,
            )
            target_ref = (
                {"snapshot_id": fresh["snapshot_id"], "id": fresh["node"]["id"]}
                if fresh
                else None
            )
            self._x86sim_enter_text(
                value,
                replace=replace,
                is_password=False,
                target_ref=target_ref,
                label_contains=label_contains,
            )
            return

        if self.platform == "android":
            # Ensure label is scrolled into view, then resolve the exact Compose `textbox` container
            # and apply scoped `text.replace` directly to that node ID (zero IME/focus shift!).
            found = self.find_node(
                label_contains,
                timeout_ms=8000,
                scroll_attempts=scroll_attempts,
                direction=direction,
                exact_only=exact_only,
                prefer_editable=True,
            )
            if not found:
                slug = label_contains[:24].replace(" ", "_").replace("/", "_")
                self.screenshot("diagnostics", f"missing_field_{slug}", f"Missing field: {label_contains}")
                self._dump_diagnostic_tree(f"missing_field_{slug}")
                raise AssertionError(f"[android] Could not find field '{label_contains}'")
            # Bring the matched node into the safe viewport first if needed.
            if not self._is_onscreen(found["node"], for_input=True):
                self._bring_onscreen_and_click(
                    label_contains,
                    timeout_ms=6000,
                    scroll_attempts=scroll_attempts,
                    direction=direction,
                    exact_only=exact_only,
                    prefer_editable=True,
                )
            resolved = self._resolve_android_editable_target(label_contains, exact_only=exact_only)
            target = resolved or found
            tid = target["node"]["id"]
            sid = target["snapshot_id"]
            # Try direct scoped ACTION_SET_TEXT first (avoids IME focus/scroll races on Compose fields).
            r0 = self.cmd(
                "text.replace" if replace else "text.insert",
                {"snapshot_id": sid, "id": tid, "text": value},
                check=False,
            )
            if not (isinstance(r0, dict) and r0.get("ok") is False):
                time.sleep(0.25)
                return
            self.cmd("element.click", self._click_params(sid, tid), check=False)
            time.sleep(0.35)
            fresh = self._resolve_android_editable_target(label_contains, exact_only=exact_only)
            if fresh:
                sid = fresh["snapshot_id"]
                tid = fresh["node"]["id"]
            r = self.cmd(
                "text.replace" if replace else "text.insert",
                {"snapshot_id": sid, "id": tid, "text": value},
                check=False,
            )
            if isinstance(r, dict) and r.get("ok") is False:
                # Scroll once to ensure field isn't occluded by soft keyboard/nav bar, then retry scoped replace
                self.scroll_down(multiplier=1)
                time.sleep(0.3)
                fresh2 = self._resolve_android_editable_target(label_contains, exact_only=exact_only)
                if fresh2:
                    r2 = self.cmd(
                        "text.replace" if replace else "text.insert",
                        {"snapshot_id": fresh2["snapshot_id"], "id": fresh2["node"]["id"], "text": value},
                        check=False,
                    )
                    if not (isinstance(r2, dict) and r2.get("ok") is False):
                        time.sleep(0.25)
                        return
                self._enter_focused_text(value, replace=replace)
            time.sleep(0.25)
            return

        node = self._bring_onscreen_and_click(
            label_contains,
            timeout_ms=8000,
            scroll_attempts=scroll_attempts,
            direction=direction,
            exact_only=exact_only,
            prefer_editable=True,
        )
        if self.platform == "ios":
            # Prefer atomic simctl pbcopy + native iOS Paste callout on macOS CoreSimulator
            # so multi-char fields (like login inputs with live validation) never drop keystrokes!
            time.sleep(0.45)
            pasted = self._ios_pbcopy_paste(value, label_contains, already_focused=True)
            if pasted and self._ios_field_has_value(label_contains, value):
                return
            if self.find_node(value.strip(), timeout_ms=1000, scroll_attempts=0):
                return
            print(f"[ios] fill_field Paste fallback -> text.insert for {label_contains!r}", flush=True)
            self._bring_onscreen_and_click(
                label_contains,
                timeout_ms=5000,
                scroll_attempts=2,
                direction=direction,
                exact_only=exact_only,
                prefer_editable=True,
            )
            self._enter_focused_text(value, replace=replace)
            return
        self._enter_focused_text(value, replace=replace)

    def fill_password(
        self,
        label_contains: str,
        value: str,
        *,
        secret_index: int = 0,
        secret_count: int = 1,
        scroll_attempts: int = 12,
        replace: bool = True,
    ) -> None:
        """Fill a password field across all platforms, handling ui-test-actions v5.x password label redaction."""
        # Fast path: unredacted editable label match (desktop, iOS, & v4.x); skip non-editable static labels
        # so an external field heading above a Linux AT-SPI redacted `password text` falls through cleanly to `pw_nodes` (#31).
        found = self.find_node(label_contains, timeout_ms=2500, scroll_attempts=0, prefer_editable=True)
        if found and (self.platform == "android" or self._is_editable_node(found["node"])):
            if self.platform == "android":
                resolved = self._resolve_android_editable_target(label_contains)
                if resolved and self._is_editable_node(resolved["node"]):
                    sid = resolved["snapshot_id"]
                    tid = resolved["node"]["id"]
                    r0 = self.cmd(
                        "text.replace" if replace else "text.insert",
                        {"snapshot_id": sid, "id": tid, "text": value},
                        check=False,
                    )
                    if not (isinstance(r0, dict) and r0.get("ok") is False):
                        time.sleep(0.25)
                        return
                    self.cmd("element.click", self._click_params(sid, tid), check=False)
                    time.sleep(0.4)
                    fresh = self._resolve_android_editable_target(label_contains) or resolved
                    r = self.cmd(
                        "text.replace" if replace else "text.insert",
                        {"snapshot_id": fresh["snapshot_id"], "id": fresh["node"]["id"], "text": value},
                        check=False,
                    )
                    if isinstance(r, dict) and r.get("ok") is False:
                        self._enter_focused_text(value, replace=replace, is_password=True)
                    time.sleep(0.25)
                    return
            if self.is_ios_x86sim():
                if self._is_onscreen(found["node"], for_input=True):
                    # Explicitly click the onscreen password field to acquire UIKit firstResponder
                    # before calling _x86sim_enter_text (prevents unscoped text.insert typing into void).
                    fb = found["node"].get("bounds") or {}
                    tap_cy = None
                    if fb.get("width", 0) > 0 and fb.get("height", 0) > 0:
                        tap_cy = fb["y"] + fb["height"] / 2.0
                        self.cmd(
                            "pointer.click",
                            {"x": int(fb["x"] + fb["width"] / 2.0), "y": int(tap_cy)},
                            check=False,
                        )
                        time.sleep(0.45)
                    fresh = self.find_node(label_contains, timeout_ms=1500, scroll_attempts=0, prefer_editable=True)
                    if fresh and self._is_editable_node(fresh["node"]):
                        target_ref = {"snapshot_id": fresh["snapshot_id"], "id": fresh["node"]["id"]}
                    else:
                        sec_y = self._x86sim_find_secure_refs_with_y()
                        if sec_y and tap_cy is not None:
                            sec_y.sort(key=lambda item: abs(item[0] - tap_cy))
                            target_ref = sec_y[0][1]
                        else:
                            target_ref = None
                    self._x86sim_enter_text(
                        value,
                        replace=replace,
                        is_password=True,
                        target_ref=target_ref,
                        label_contains=label_contains,
                        secret_index=secret_index,
                    )
                    return
                self._bring_onscreen_and_click(
                    label_contains,
                    timeout_ms=5000,
                    scroll_attempts=max(scroll_attempts, 8),
                    prefer_editable=True,
                )
                fresh = self.find_node(label_contains, timeout_ms=1500, scroll_attempts=0, prefer_editable=True)
                target_ref = {"snapshot_id": fresh["snapshot_id"], "id": fresh["node"]["id"]} if fresh else None
                self._x86sim_enter_text(
                    value,
                    replace=replace,
                    is_password=True,
                    target_ref=target_ref,
                    label_contains=label_contains,
                    secret_index=secret_index,
                )
                return
            self._bring_onscreen_and_click(
                label_contains,
                timeout_ms=5000,
                scroll_attempts=max(scroll_attempts, 8),
                prefer_editable=True,
            )
            self._enter_focused_text(value, replace=replace, is_password=True)
            return

        # Redacted password path: find visible editable password controls by top-to-bottom bounds order
        for attempt in range(scroll_attempts + 1):
            snap = self.tree_snapshot(max_nodes=800) or {}
            nodes = snap.get("nodes") or []
            snap_id = snap.get("snapshot_id", "")
            pw_nodes = []
            for n in nodes:
                if not n.get("visible", True) or not n.get("enabled", True):
                    continue
                props = n.get("properties") or {}
                role = str(n.get("role") or "").lower()
                lbl_l = " ".join(str(n.get(k) or "") for k in ("name", "label", "text")).strip().lower()
                is_pw = (
                    bool(props.get("password"))
                    or bool(n.get("password"))
                    or role in ("password_field", "secure_text_field", "password", "password text", "password-text", "password_text")
                    or "secure field" in lbl_l
                )
                is_edit = bool(props.get("editable", True))
                b = n.get("bounds") or {}
                has_bounds_onscreen = b.get("height", 0) >= 24 and self._is_onscreen(n)
                # On Linux AT-SPI2, only accept bounds-less semantic-action password nodes on the
                # final attempt (after scrolling) so offscreen fields with bounds=None never sort
                # ahead of onscreen fields with real coordinates (#31).
                has_linux_last_resort = (
                    self.platform == "linux"
                    and attempt == scroll_attempts
                    and b.get("height", 0) <= 0
                    and bool(n.get("actions"))
                )
                if is_pw and is_edit and (has_bounds_onscreen or has_linux_last_resort):
                    pw_nodes.append(n)
            # Also check if label became visible after scrolling (Compose on iOS exposes
            # both an editable textbox node and an inner static text node with the same label).
            labeled = [
                n for n in nodes
                if n.get("visible", True)
                and any(label_contains in str(n.get(k) or "") for k in ("text", "name", "label"))
                and self._is_onscreen(n)
            ]
            editable_labeled = [
                n for n in labeled
                if str(n.get("role") or "").lower() in (
                    "textbox", "textfield", "text_field", "edit_text", "password_field",
                    "secure_text_field", "text_box", "edit",
                )
                or any((n.get("properties") or {}).get(p) for p in ("editable", "password"))
            ]
            if editable_labeled:
                editable_labeled.sort(key=lambda n: (n["bounds"]["y"], n["bounds"]["x"]))
                chosen = editable_labeled[0]
                if self.is_ios_x86sim():
                    self._x86sim_enter_text(
                        value,
                        replace=replace,
                        is_password=True,
                        target_ref={"snapshot_id": snap_id, "id": chosen["id"]},
                        label_contains=label_contains,
                        secret_index=secret_index,
                    )
                    return
                self.cmd("element.click", self._click_params(snap_id, chosen["id"]))
                self._enter_focused_text(value, replace=replace, is_password=True)
                return
            # On Linux AT-SPI2, an external field label (e.g. Stop Master 'Current employee password', #878)
            # sits directly above the redacted `password text` node; Java ATK Wrapper may omit STATE_SHOWING
            # (visible=False) and desktop bounds on scrolled Compose nodes while AT-SPI Action("click") still works.
            if self.platform == "linux":
                linux_labeled = [
                    n for n in nodes
                    if n.get("enabled", True)
                    and any(label_contains in str(n.get(k) or "") for k in ("text", "name", "label"))
                ]
                for lbl_node in linux_labeled:
                    lb = lbl_node.get("bounds") or {}
                    try:
                        lbl_idx = nodes.index(lbl_node)
                    except ValueError:
                        lbl_idx = -1
                    adj_pw = None
                    if lbl_idx >= 0:
                        for cand in nodes[lbl_idx + 1 : lbl_idx + 4]:
                            crole = str(cand.get("role") or "").lower()
                            cprops = cand.get("properties") or {}
                            if bool(cprops.get("password")) or crole in ("password text", "password", "password_text", "password-text"):
                                adj_pw = cand
                                break
                    if adj_pw is not None:
                        clicked = False
                        try:
                            res_click = self.cmd("element.click", self._click_params(snap_id, adj_pw["id"]), check=False)
                            clicked = not (isinstance(res_click, dict) and res_click.get("ok") is False)
                        except Exception:
                            clicked = False
                        if not clicked and lb.get("height", 0) > 0 and lb.get("y", 0) + lb.get("height", 0) + 32 < self.height - 40:
                            cx = int(lb["x"] + max(80, lb.get("width", 160) // 2))
                            cy = int(lb["y"] + lb["height"] + 28)
                            self.cmd("pointer.click", {"x": cx, "y": cy})
                            clicked = True
                        if clicked:
                            time.sleep(0.25)
                            self._enter_focused_text(value, replace=replace, is_password=True)
                            return
            if (
                (len(pw_nodes) >= secret_count and secret_index < len(pw_nodes))
                or (self.is_ios_x86sim() and secret_index == 0 and len(pw_nodes) == 1)
            ):
                if all((n.get("bounds") or {}).get("height", 0) > 0 for n in pw_nodes):
                    pw_nodes.sort(key=lambda n: (n["bounds"]["y"], n["bounds"]["x"]))
                target = pw_nodes[secret_index]
                if self.is_ios_x86sim():
                    self._x86sim_enter_text(
                        value,
                        replace=replace,
                        is_password=True,
                        target_ref={"snapshot_id": snap_id, "id": target["id"]},
                        label_contains=label_contains,
                        secret_index=secret_index,
                    )
                    return
                if self.platform == "android":
                    # Android AccessibilityNodeInfo ACTION_SET_TEXT works directly on the fresh
                    # snapshot's node ID without an intermediate click invalidating `snap_id`
                    # or shifting IME focus to the previously focused field.
                    r = self.cmd(
                        "text.replace" if replace else "text.insert",
                        {"snapshot_id": snap_id, "id": target["id"], "text": value},
                        check=False,
                    )
                    if not (isinstance(r, dict) and r.get("ok") is False):
                        time.sleep(0.25)
                        return
                    print(
                        f"[android] fill_password direct scoped text.replace failed for {label_contains!r} "
                        f"(idx={secret_index}/{len(pw_nodes)}, id={target['id']}): {r}",
                        flush=True,
                    )
                    self.cmd("element.click", self._click_params(snap_id, target["id"]), check=False)
                    time.sleep(0.45)
                    # Take a FRESH snapshot after click so `snapshot_id` is valid and focus has settled.
                    fresh_snap = self.cmd("tree.snapshot", {}, check=False) or {}
                    fresh_sid = fresh_snap.get("snapshot_id", "")
                    fresh_pw = [
                        n for n in (fresh_snap.get("nodes") or [])
                        if n.get("visible", True)
                        and n.get("enabled", True)
                        and (
                            bool((n.get("properties") or {}).get("password"))
                            or bool(n.get("password"))
                            or str(n.get("role") or "").lower() in ("password_field", "secure_text_field", "password")
                        )
                        and bool((n.get("properties") or {}).get("editable", True))
                        and (n.get("bounds") or {}).get("height", 0) >= 24
                        and self._is_onscreen(n)
                    ]
                    fresh_pw.sort(key=lambda n: (n["bounds"]["y"], n["bounds"]["x"]))
                    if fresh_sid and secret_index < len(fresh_pw):
                        r2 = self.cmd(
                            "text.replace" if replace else "text.insert",
                            {"snapshot_id": fresh_sid, "id": fresh_pw[secret_index]["id"], "text": value},
                            check=False,
                        )
                        if not (isinstance(r2, dict) and r2.get("ok") is False):
                            time.sleep(0.25)
                            return
                        print(
                            f"[android] fill_password post-click scoped text.replace failed for {label_contains!r}: {r2}",
                            flush=True,
                        )
                    self._enter_focused_text(value, replace=replace, is_password=True)
                    time.sleep(0.25)
                    return
                self.cmd("element.click", self._click_params(snap_id, target["id"]))
                self._enter_focused_text(value, replace=replace, is_password=True)
                return
            if attempt < scroll_attempts:
                mult = 2 if self.platform == "windows" else (5 if self.platform == "macos" else 1)
                self.scroll_down(multiplier=mult)
                time.sleep(0.32)

        slug = label_contains[:24].replace(" ", "_").replace("/", "_")
        self.screenshot("diagnostics", f"missing_pw_{slug}", f"Missing password control: {label_contains}")
        self._dump_diagnostic_tree(f"missing_pw_{slug}")
        raise AssertionError(
            f"[{self.platform}] Could not find password control '{label_contains}' (index={secret_index}/{secret_count})"
        )

    def scroll_down(self, multiplier: int = 1) -> None:
        if self.platform == "ios":
            # Keep swipe start strictly above the iOS software keyboard (y >= 530 on 402x874)
            # so scroll_down always scrolls the Compose LazyColumn even while a text field is focused.
            cx = max(100, self.width // 2)
            y1 = int(self.height * 0.48)
            y2 = int(self.height * 0.22)
            if self.is_ios_x86sim():
                # x86sim controls swipe interpolation and refuses `steps` / `end_hold_ms` on pointer.drag.
                self.cmd(
                    "pointer.swipe",
                    {"x": cx, "y": y1, "end_x": cx, "end_y": y2, "duration_ms": 280},
                    check=False,
                )
            else:
                self.cmd(
                    "pointer.drag",
                    {"x": cx, "y": y1, "end_x": cx, "end_y": y2, "duration_ms": 240, "steps": 14, "end_hold_ms": 120},
                    check=False,
                )
        elif self.platform == "android":
            cx = max(100, self.width // 2)
            y1 = int(self.height * 0.72)
            y2 = int(self.height * 0.28)
            self.cmd(
                "pointer.drag",
                {"x": cx, "y": y1, "end_x": cx, "end_y": y2, "duration_ms": 240, "steps": 14, "end_hold_ms": 120},
                check=False,
            )
        elif self.platform == "macos":
            # Quartz CGEventCreateScrollWheelEvent clamps large single-event line deltas,
            # so issue multiple bounded 10-line wheel events for proportional scrolling.
            cx = max(200, self.width // 2)
            cy = max(200, self.height // 2)
            repeats = max(1, min(14, multiplier))
            for _ in range(repeats):
                self.cmd("pointer.scroll", {"x": cx, "y": cy, "dy": 10}, check=False)
                time.sleep(0.03)
        elif self.platform == "windows":
            # Windows wheel notches scroll ~180px at dy=3; repeat bounded dy=3 events for deep lists
            # while avoiding huge single-event jumps that overshoot controls on a 768px viewport.
            cx = max(200, self.width // 2)
            cy = max(200, self.height // 2)
            repeats = max(1, min(14, multiplier))
            for _ in range(repeats):
                self.cmd("pointer.scroll", {"x": cx, "y": cy, "dy": 3}, check=False)
                time.sleep(0.03)
        else:
            cx = max(200, self.width // 2)
            cy = max(200, self.height // 2)
            dy = min(40, 10 * max(1, multiplier))
            self.cmd("pointer.scroll", {"x": cx, "y": cy, "dy": dy}, check=False)

    def scroll_up(self, multiplier: int = 1) -> None:
        if self.platform == "ios":
            cx = max(100, self.width // 2)
            y1 = int(self.height * 0.22)
            y2 = int(self.height * 0.48)
            if self.is_ios_x86sim():
                self.cmd(
                    "pointer.swipe",
                    {"x": cx, "y": y1, "end_x": cx, "end_y": y2, "duration_ms": 280},
                    check=False,
                )
            else:
                self.cmd(
                    "pointer.drag",
                    {"x": cx, "y": y1, "end_x": cx, "end_y": y2, "duration_ms": 240, "steps": 14, "end_hold_ms": 120},
                    check=False,
                )
        elif self.platform == "android":
            cx = max(100, self.width // 2)
            y1 = int(self.height * 0.28)
            y2 = int(self.height * 0.72)
            self.cmd(
                "pointer.drag",
                {"x": cx, "y": y1, "end_x": cx, "end_y": y2, "duration_ms": 240, "steps": 14, "end_hold_ms": 120},
                check=False,
            )
        elif self.platform == "macos":
            cx = max(200, self.width // 2)
            cy = max(200, self.height // 2)
            repeats = max(1, min(14, multiplier))
            for _ in range(repeats):
                self.cmd("pointer.scroll", {"x": cx, "y": cy, "dy": -10}, check=False)
                time.sleep(0.03)
        elif self.platform == "windows":
            cx = max(200, self.width // 2)
            cy = max(200, self.height // 2)
            repeats = max(1, min(14, multiplier))
            for _ in range(repeats):
                self.cmd("pointer.scroll", {"x": cx, "y": cy, "dy": -3}, check=False)
                time.sleep(0.03)
        else:
            cx = max(200, self.width // 2)
            cy = max(200, self.height // 2)
            dy = -min(40, 10 * max(1, multiplier))
            self.cmd("pointer.scroll", {"x": cx, "y": cy, "dy": dy}, check=False)

    def record_step(self, feature: str, name: str, fn):
        t0 = time.monotonic()
        status = "passed"
        detail = ""
        try:
            result = fn()
            return result
        except Exception as exc:
            status = "failed"
            detail = f"{type(exc).__name__}: {exc}"
            try:
                self.screenshot(feature, f"FAIL_{name[:28]}", f"FAILURE: {detail[:120]}")
            except Exception:
                pass
            try:
                self.capture_failure_screenshot(f"{feature}/{name}: {detail}")
            except Exception:
                pass
            raise
        finally:
            elapsed_ms = round((time.monotonic() - t0) * 1000.0, 1)
            self.steps.append({
                "platform": self.platform,
                "shard": self.shard_label or None,
                "feature": feature,
                "name": name,
                "status": status,
                "elapsed_ms": elapsed_ms,
                "detail": detail,
                "timestamp_utc": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
            })
            print(f"[{self.platform}] STEP {feature}/{name}: {status} ({elapsed_ms} ms)", flush=True)

    def save_reports(self) -> None:
        self.logs_dir.mkdir(parents=True, exist_ok=True)
        suffix = f"{self.platform}-{self.shard_label}" if self.shard_label else self.platform
        steps_json = json.dumps(self.steps, indent=2, ensure_ascii=False)
        shots_json = json.dumps(self.screenshots, indent=2, ensure_ascii=False)
        findings_json = json.dumps(self.findings, indent=2, ensure_ascii=False)
        (self.report_dir / f"steps-{self.platform}.json").write_text(steps_json, encoding="utf-8")
        (self.report_dir / f"screenshots-{self.platform}.json").write_text(shots_json, encoding="utf-8")
        (self.report_dir / f"findings-{self.platform}.json").write_text(findings_json, encoding="utf-8")
        (self.logs_dir / f"steps-{suffix}.json").write_text(steps_json, encoding="utf-8")
        (self.logs_dir / f"screenshots-{suffix}.json").write_text(shots_json, encoding="utf-8")
        (self.logs_dir / f"findings-{suffix}.json").write_text(findings_json, encoding="utf-8")
        startup_log = self.work_dir / "uita-startup.log"
        if startup_log.is_file():
            try:
                shutil.copy2(startup_log, self.logs_dir / "uita-startup.log")
            except OSError:
                pass
