#!/usr/bin/env python3
"""Live Cross-OS Multi-Device Synchronized E2E Driver (Master job <-> Client job(s)).

Drives real installed Ukkera POS apps running on DIFFERENT OS runners in parallel GitHub Actions
jobs, connected over our mutual-auth Ed25519 cross-job LAN bridge (`lan_relay.py`):
  1. Blank-device Master onboarding (Company, Branch, Head, Manager + Cashier grants)
  2. Over-LAN `UKK1-...` Pairing Courier (Master starts courier -> exact unmodified UKK1-... code
     read from Master UI -> pasted into Client UI -> zero .bin file pickers!)
  3. Over-LAN identity exchange -> Master challenge -> Client possession proof ->
     Master verification -> Company Head approval -> Device admission -> Master approval sent over LAN
  4. Master activates & starts LAN Host -> Client connects over LAN (`Branch business operations`)
  5. Employee signs in live on BOTH Master & remote Client UI across OSes
  6. Live simulated network drop (`offline=True`) -> recovery (`offline=False`)
  7. Bilingual English (LTR) & Arabic (RTL) screenshots captured on BOTH OSes
"""

from __future__ import annotations

import argparse
import base64
import json
import os
from pathlib import Path
import re
import secrets
import time

from scenarios_full_features import (
    _wait_until_settled,
    onboard_fresh_master,
    open_employee_workspace_and_sign_in,
    open_master_setup,
    safe_click_any,
    safe_enter_any,
)
from ui_driver import PosLiveUiSession, RelayClient, Tcp9100Client


UKK1_RE = re.compile(r"UKK1-[A-Za-z0-9_-]{20,}")
HOST_PORT_RE = re.compile(r"(\d{1,3}(?:\.\d{1,3}){3}):(\d{2,5})")


def decode_ukk1_host_port(code: str) -> tuple[str, int]:
    b64 = code.removeprefix("UKK1-").removeprefix("ukkera-pair://v1/")
    pad = "=" * ((4 - len(b64) % 4) % 4)
    raw = base64.urlsafe_b64decode(b64 + pad).decode("utf-8")
    parts = raw.split("|")
    assert len(parts) == 7 and parts[0] == "1", f"Unexpected UKK1 payload: {parts}"
    return parts[4], int(parts[5])


def _read_system_clipboard(platform: str) -> str:
    import subprocess
    if platform == "linux":
        displays: list[str] = []
        if os.environ.get("DISPLAY"):
            displays.append(os.environ["DISPLAY"])
        x11_dir = Path("/tmp/.X11-unix")
        if x11_dir.exists():
            for sock in sorted(x11_dir.glob("X*")):
                d = f":{sock.name[1:]}"
                if d not in displays:
                    displays.append(d)
        for disp in (displays or [":99", ":0"]):
            env = {**os.environ, "DISPLAY": disp}
            for cmd in (["xclip", "-o", "-selection", "clipboard"], ["xsel", "-ob"]):
                try:
                    r = subprocess.run(cmd, capture_output=True, text=True, timeout=5, env=env)
                    if r.returncode == 0 and r.stdout.strip():
                        return r.stdout.strip()
                except Exception:
                    continue
        return ""
    cmds = (
        [["pbpaste"]] if platform == "macos"
        else [["powershell.exe", "-NoProfile", "-Command", "Get-Clipboard"]] if platform == "windows"
        else []
    )
    for cmd in cmds:
        try:
            r = subprocess.run(cmd, capture_output=True, text=True, timeout=5)
            if r.returncode == 0 and r.stdout.strip():
                return r.stdout.strip()
        except Exception:
            continue
    return ""


def _detect_linux_posapp_rpc_port(lan_ip: str, exclude_ports: set[int] | None = None) -> int | None:
    import subprocess
    excluded = set(exclude_ports or ()) | {22, 80, 443, 5353, 8788, 9100, 19440}
    escaped = re.escape(lan_ip)
    pat_ip = re.compile(rf"(?:{escaped}(?:%[^\s:]+)?|\[::ffff:{escaped}\]):(\d+)\b")
    for cmd in (["sudo", "ip", "netns", "exec", "posapp", "ss", "-H", "-tln"], ["ss", "-H", "-tln"]):
        try:
            res = subprocess.run(cmd, capture_output=True, text=True, timeout=10)
            if res.returncode != 0:
                continue
            wildcard_ports: list[int] = []
            for line in res.stdout.splitlines():
                m = pat_ip.search(line)
                if m:
                    p = int(m.group(1))
                    if p not in excluded and p > 1024:
                        return p
                if "posapp" in cmd:
                    wm = re.search(r"(?:0\.0\.0\.0|\*|\[::\]):(\d+)\b", line)
                    if wm:
                        p = int(wm.group(1))
                        if p not in excluded and p > 1024:
                            wildcard_ports.append(p)
            if wildcard_ports:
                return wildcard_ports[0]
        except Exception as exc:
            print(f"[master:linux] {cmd[0]} check failed: {exc}", flush=True)
    return None


def extract_ukk1_from_ui(ui: PosLiveUiSession) -> tuple[str, str, int]:
    """Read the live UKK1-... pairing code and bound host:port directly from Master QrCodeCard."""
    for attempt in range(25):
        for line in ui.dump_tree_text(max_nodes=1600):
            m = UKK1_RE.search(line)
            if m:
                code = m.group(0)
                try:
                    host, port = decode_ukk1_host_port(code)
                    return code, host, port
                except Exception:
                    pass
        if attempt >= 2 and safe_click_any(ui, ["Copy"], timeout_ms=1500, scroll_attempts=0, exact_only=True):
            time.sleep(0.4)
            clip = _read_system_clipboard(ui.platform)
            m = UKK1_RE.search(clip)
            if m:
                code = m.group(0)
                host, port = decode_ukk1_host_port(code)
                return code, host, port
        time.sleep(1.2)

    ui._dump_diagnostic_tree("missing_ukk1_code")
    raise AssertionError(f"[{ui.platform}] Could not read UKK1-... code from Master UI")


def extract_assigned_lan_port(ui: PosLiveUiSession, lan_ip: str) -> int | None:
    """Read `Observed assigned listener port` from LocalSetupLanSection after LAN Host starts."""
    lines = ui.dump_tree_text(max_nodes=1600)
    for idx, line in enumerate(lines):
        if "Observed assigned listener port" in line:
            # Check same line or following lines for numeric port
            for probe in lines[idx : idx + 4]:
                nums = re.findall(r"\b(\d{4,5})\b", probe)
                for n in nums:
                    p = int(n)
                    if 1024 <= p <= 65535:
                        return p
        m = HOST_PORT_RE.search(line)
        if m and m.group(1) == lan_ip:
            return int(m.group(2))
    return None


def _dismiss_macos_local_network_prompt(ui: PosLiveUiSession) -> bool:
    """macOS 15 Sequoia shows a system 'Allow UkkeraPOS to find devices on local networks?' alert on first LAN socket."""
    if ui.platform != "macos":
        return False
    import subprocess
    script = '''
    tell application "System Events"
        repeat with pname in {"UserNotificationCenter", "CoreServicesUIAgent", "NotificationCenter"}
            if exists process pname then
                tell process pname
                    repeat with w in windows
                        try
                            if exists button "Allow" of w then
                                click button "Allow" of w
                                return "CLICKED:" & pname
                            end if
                        end try
                        try
                            repeat with el in (entire contents of w)
                                try
                                    if (role of el is "AXButton") and ((name of el is "Allow") or (title of el is "Allow")) then
                                        click el
                                        return "CLICKED_DEEP:" & pname
                                    end if
                                end try
                            end repeat
                        end try
                    end repeat
                end tell
            end if
        end repeat
        if exists process "UserNotificationCenter" then
            if (count of windows of process "UserNotificationCenter") > 0 then
                return "WINDOW_PRESENT"
            end if
        end if
    end tell
    return "NONE"
    '''
    try:
        res = subprocess.run(["osascript", "-e", script], capture_output=True, text=True, timeout=10)
        out = (res.stdout or "").strip()
        if out.startswith("CLICKED"):
            print(f"[macos] Dismissed Local Network privacy prompt via System Events ({out})", flush=True)
            subprocess.run(["osascript", "-e", 'tell application "UkkeraPOS" to activate'], capture_output=True, text=True, timeout=5)
            time.sleep(1.2)
            return True
        if out == "WINDOW_PRESENT":
            # Fallback click on the right-hand "Allow" button of macOS 15 Sequoia's centered privacy alert
            ax = int(ui.width * 0.55)
            ay = int(ui.height * 0.422)
            print(f"[macos] Clicking Local Network privacy prompt Allow button at ({ax}, {ay})", flush=True)
            ui.cmd("pointer.click", {"x": ax, "y": ay}, check=False)
            subprocess.run(["osascript", "-e", 'tell application "UkkeraPOS" to activate'], capture_output=True, text=True, timeout=5)
            time.sleep(1.2)
            return True
    except Exception as exc:
        print(f"[macos] Local Network privacy prompt check failed: {exc}", flush=True)
    return False


def _scroll_to_lan_section_top(ui: PosLiveUiSession) -> None:
    """Scroll unconditionally back to the very top of LocalSetupScreen / FreshDevicePairingScreen
    before scanning down into LocalSetupLanSection.
    Compose LazyColumn only exposes items near the viewport in accessibility trees, while iOS
    Column(verticalScroll) exposes off-screen nodes with negative y bounds; check actual on-screen
    bounds on iOS so we scroll all the way back to the top instead of returning at the bottom."""
    top_markers = ("Explicit branch LAN attachment", "Pair a new physical device", "Set up local Ukkera POS")
    if ui.platform == "ios":
        # Fast burst scroll to top before checking bounds (each iOS tree_snapshot takes ~3-4s;
        # checking once per 4 swipes reaches the top of the 4000px page in ~15s instead of 3 min).
        for i in range(45):
            if i == 0 or i % 4 == 0:
                snap = ui.tree_snapshot(max_nodes=500)
                onscreen_top = False
                for n in snap.get("nodes", []):
                    txt = " ".join(str(n.get(k) or "") for k in ("name", "label", "text", "value"))
                    if any(m in txt for m in top_markers):
                        b = n.get("bounds") or {}
                        y = b.get("y", -9999)
                        h = b.get("height", 0)
                        if h > 0 and 0 <= y < ui.height:
                            onscreen_top = True
                            break
                if onscreen_top:
                    ui.scroll_up(multiplier=1)
                    time.sleep(0.2)
                    return
            ui.scroll_up(multiplier=1)
            time.sleep(0.1)
        return
    mult = 10 if ui.platform in ("windows", "macos", "linux") else 6
    for i in range(42):
        texts = ui.dump_tree_text(max_nodes=400)
        if any(any(m in line for m in top_markers) for line in texts):
            # Do 2 extra gentle upward scrolls to ensure the section header itself is well inside the viewport
            for _ in range(2):
                ui.scroll_up(multiplier=4)
                time.sleep(0.1)
            return
        if i == 12 and ui.platform == "windows":
            # Ensure the Ukkera POS window has foreground focus by clicking its left margin (non-interactive padding)
            ui.cmd("pointer.click", {"x": 10, "y": max(200, ui.height // 2)}, check=False)
            time.sleep(0.2)
        ui.scroll_up(multiplier=mult)
        time.sleep(0.12)


def _windows_probe_and_ensure_single_nic(target_ip: str, stage: str, remote_ip: str = "", remote_port: str = "") -> None:
    """On Windows failure, log exact bundled JDK 17 P2pKit organizationJvmSelection + readJvmLanSocketSnapshot + allowsJvmSocket."""
    try:
        import subprocess
        if_idx = os.environ.get("L3_IFINDEX", "").strip()
        if if_idx:
            ps = (
                f"$up = Get-NetAdapter -IncludeHidden | Where-Object {{ $_.Status -eq 'Up' }}; "
                f"$up | Format-Table Name, InterfaceIndex, InterfaceDescription, Status, Hidden | Out-String | Write-Host"
            )
            r = subprocess.run(["powershell.exe", "-NoProfile", "-Command", ps], capture_output=True, text=True, timeout=20)
            print(f"[win-nic-probe:{stage}] adapters:\n{r.stdout.strip()}", flush=True)
        # Prefer the installed bundled JDK 17 + app JARs from POS_WIN_INSTALL_DIR (Ukkera.POS.Test AppxPackage)
        install_roots = []
        win_inst = os.environ.get("POS_WIN_INSTALL_DIR", "").strip()
        if win_inst:
            install_roots.append(Path(win_inst))
        try:
            r_pkg = subprocess.run(
                ["powershell.exe", "-NoProfile", "-Command", "(Get-AppxPackage -Name 'Ukkera.POS.Test').InstallLocation"],
                capture_output=True, text=True, timeout=15,
            )
            pkg_loc = r_pkg.stdout.strip()
            if pkg_loc and Path(pkg_loc) not in install_roots:
                install_roots.append(Path(pkg_loc))
        except Exception:
            pass
        install_roots.extend([
            Path(r"C:\Program Files\Ukkera.POS.Test"),
            Path(r"C:\Program Files\UkkeraPOS"),
        ])
        pos_bin = os.environ.get("POS_BIN", "").strip()
        if pos_bin:
            install_roots.append(Path(pos_bin).resolve().parent)
        java_bin = ""
        app_cp = ""
        for root in install_roots:
            # Direct path check (avoids WindowsApps parent-directory ACL issues with rglob)
            for sub in (Path("."), Path("UkkeraPOS")):
                cand_java = root / sub / "runtime" / "bin" / "java.exe"
                cand_app = root / sub / "app"
                if cand_java.exists() and not java_bin:
                    java_bin = str(cand_java)
                if cand_app.exists() and not app_cp:
                    app_cp = str(cand_app / "*")
                if java_bin and app_cp:
                    break
            if java_bin and app_cp:
                break
        java_home = os.environ.get("JAVA_HOME", "")
        javac_bin = str(Path(java_home) / "bin" / "javac.exe") if java_home and (Path(java_home) / "bin" / "javac.exe").exists() else "javac"
        if not java_bin:
            java_bin = str(Path(java_home) / "bin" / "java.exe") if java_home and (Path(java_home) / "bin" / "java.exe").exists() else "java"
        probe_file = Path(__file__).resolve().parent / "ProbeNics.java"
        import tempfile
        import zipfile
        with tempfile.TemporaryDirectory() as td:
            if not app_cp:
                # Extract P2pKit & Kotlin JARs directly from the installed MSIX package if WindowsApps ACL blocked direct read
                msix_candidates = [
                    Path(r"C:\Program Files\Ukkera POS Test Service Installer\UkkeraPOS-Test.msix"),
                ]
                for msix in msix_candidates:
                    if msix.exists():
                        jar_dir = Path(td) / "msix-jars"
                        jar_dir.mkdir(exist_ok=True)
                        extracted = 0
                        with zipfile.ZipFile(msix, "r") as zf:
                            for member in zf.namelist():
                                low = member.lower()
                                if low.endswith(".jar") and any(k in low for k in ("p2p-", "kotlin", "kotlinx")):
                                    out_p = jar_dir / Path(member).name
                                    out_p.write_bytes(zf.read(member))
                                    extracted += 1
                        if extracted > 0:
                            app_cp = str(jar_dir / "*")
                            print(f"[win-nic-probe:{stage}] extracted {extracted} jars from {msix}", flush=True)
                        break
            c_cmd = [javac_bin, "--release", "17", "-d", td] + (["-cp", app_cp] if app_cp else []) + [str(probe_file)]
            rc_c = subprocess.run(c_cmd, capture_output=True, text=True, timeout=25)
            if rc_c.returncode != 0:
                print(f"[win-nic-probe:{stage}] javac failed rc={rc_c.returncode}: {rc_c.stderr.strip()}", flush=True)
                return
            run_cp = f"{td};{app_cp}" if app_cp else td
            cmd = [java_bin, "-cp", run_cp, "ProbeNics", target_ip, remote_ip, remote_port]
            r2 = subprocess.run(cmd, capture_output=True, text=True, timeout=25)
            print(f"[win-nic-probe:{stage}] java={java_bin} cp={app_cp} rc={r2.returncode}:\n{r2.stdout.strip()}\n{r2.stderr.strip()}", flush=True)
    except Exception as exc:
        print(f"[win-nic-probe:{stage}] failed: {exc}", flush=True)


def _macos_probe_and_ensure_single_nic(target_ip: str, stage: str, remote_ip: str = "", remote_port: str = "") -> None:
    """On macOS, strip any respawned utun*/awdl*/llw* IPv6 addresses so P2pKit competingInterfaces==0,
    and log exact Java ProbeNics + Application Support + Keychain metadata on failure."""
    try:
        import subprocess
        import tempfile
        # Re-strip any respawned competing utun/awdl/llw interfaces and zero-IP bridge/feth inet6
        strip_sh = (
            "for u in $(ifconfig -l | tr ' ' '\\n' | grep -E '^utun|^awdl|^llw'); do "
            "  addrs=$(ifconfig \"$u\" 2>/dev/null | awk '/inet6 /{print $2}'); "
            "  if [ -n \"$addrs\" ]; then echo \"RE-STRIP $u: $addrs\"; fi; "
            "  sudo -n ifconfig \"$u\" down 2>/dev/null || true; "
            "  for a6 in $addrs; do sudo -n ifconfig \"$u\" inet6 \"$a6\" delete 2>/dev/null || true; done; "
            "done; "
            "for f in bridge0 feth80 feth81; do "
            "  for a6 in $(ifconfig \"$f\" 2>/dev/null | awk '/inet6 /{print $2}'); do "
            "    sudo -n ifconfig \"$f\" inet6 \"$a6\" delete 2>/dev/null || true; "
            "  done; "
            "done"
        )
        r_strip = subprocess.run(["bash", "-c", strip_sh], capture_output=True, text=True, timeout=15)
        if r_strip.stdout.strip():
            print(f"[mac-nic-probe:{stage}] {r_strip.stdout.strip()}", flush=True)

        pos_app = os.environ.get("POS_APP", "").strip()
        app_cp = str(Path(pos_app) / "Contents" / "app" / "*") if pos_app else ""
        probe_file = Path(__file__).resolve().parent / "ProbeNics.java"
        if probe_file.exists():
            with tempfile.TemporaryDirectory() as td:
                c_cmd = ["javac", "--release", "17", "-d", td] + (["-cp", app_cp] if app_cp else []) + [str(probe_file)]
                rc_c = subprocess.run(c_cmd, capture_output=True, text=True, timeout=25)
                if rc_c.returncode == 0:
                    run_cp = f"{td}:{app_cp}" if app_cp else td
                    # NEVER pass remote_ip/remote_port on macOS: opening a TCP socket from `java`
                    # triggers a macOS Sequoia Local Network privacy alert for `hosted-compute-`!
                    r2 = subprocess.run(["java", "-cp", run_cp, "ProbeNics", target_ip],
                                        capture_output=True, text=True, timeout=25)
                    print(f"[mac-nic-probe:{stage}] ProbeNics rc={r2.returncode}:\n{r2.stdout.strip()}\n{r2.stderr.strip()}", flush=True)
                else:
                    print(f"[mac-nic-probe:{stage}] javac failed rc={rc_c.returncode}: {rc_c.stderr.strip()}", flush=True)

        if "fail" in stage:
            diag_sh = (
                "echo '--- ifconfig -u ---'; ifconfig -u | grep -E '^[a-z]|inet'; "
                "echo '--- Application Support ---'; ls -laR \"$HOME/Library/Application Support/com.ukkera.pos.local.desktop\" 2>&1 || true; "
                "echo '--- Keychain metadata (names only, no secrets) ---'; "
                "security dump-keychain \"$HOME/Library/Keychains/ukkera-e2e.keychain-db\" 2>&1 | grep -E 'class:|\"svce\"|\"acct\"|\"labl\"' | head -n 80 || true; "
                "echo '--- arp -an ---'; arp -an | head -n 30 || true"
            )
            r_diag = subprocess.run(["bash", "-c", diag_sh], capture_output=True, text=True, timeout=20)
            print(f"[mac-nic-probe:{stage}] diag:\n{r_diag.stdout.strip()}", flush=True)
    except Exception as exc:
        print(f"[mac-nic-probe:{stage}] failed: {exc}", flush=True)


def _unlock_setup_if_locked(ui: PosLiveUiSession) -> bool:
    """If the 5-minute setup idle lock triggered while waiting on a remote peer, wait for any
    in-flight native close and tap 'Review setup again' so LocalSetupLanSection is visible."""
    deadline = time.monotonic() + 25.0
    while time.monotonic() < deadline:
        texts = ui.dump_tree_text(max_nodes=300)
        if any("Waiting for actual native close" in line for line in texts):
            time.sleep(1.5)
            continue
        if any("Review setup again" in line for line in texts):
            print(f"[{ui.platform}] Setup auto-locked while waiting; clicking 'Review setup again'...", flush=True)
            ui.click_text("Review setup again", timeout_ms=8000, scroll_attempts=4, direction="up")
            time.sleep(2.0)
            return True
        return False
    return False


def _select_lan_network_or_fill(ui: PosLiveUiSession, target_ip: str, iface_fallback: str) -> None:
    """Click the matching observed network button in LocalSetupLanSection, or fill the fields manually."""
    if ui.platform == "macos":
        _dismiss_macos_local_network_prompt(ui)
    _scroll_to_lan_section_top(ui)
    if _unlock_setup_if_locked(ui):
        _scroll_to_lan_section_top(ui)
    if ui.platform in ("macos", "ios"):
        if ui.find_node("Allow local network access", timeout_ms=1500, scroll_attempts=4, direction="down"):
            safe_click_any(ui, ["Allow local network access"], timeout_ms=5000, scroll_attempts=4, direction="down")
            time.sleep(1.5)
    # Fast path: if the matching "{iface} · {target_ip} · {cidr}" button is ALREADY rendered near the top, click it immediately!
    if ui.find_node(f"· {target_ip} ·", timeout_ms=2000, scroll_attempts=4, direction="down"):
        try:
            ui.click_text(f"· {target_ip} ·", timeout_ms=6000, scroll_attempts=6, direction="down")
            time.sleep(0.5)
            return
        except Exception:
            pass
    _scroll_to_lan_section_top(ui)
    if not safe_click_any(ui, ["Find local networks"], timeout_ms=5000, scroll_attempts=16, direction="down"):
        safe_click_any(ui, ["Find local networks"], timeout_ms=5000, scroll_attempts=16, direction="up")
    time.sleep(1.5)
    # LocalSetupLanSection renders buttons: "{interfaceName} · {localAddress} · {subnet}" directly below "Find local networks".
    if ui.find_node(f"· {target_ip} ·", timeout_ms=3000, scroll_attempts=8, direction="down") or ui.find_node(f"· {target_ip} ·", timeout_ms=2000, scroll_attempts=8, direction="up"):
        try:
            ui.click_text(f"· {target_ip} ·", timeout_ms=6000, scroll_attempts=6, direction="down")
            time.sleep(0.5)
            return
        except Exception:
            pass
    # Fallback: re-anchor at Explicit branch LAN attachment and extract exact observed interface name if visible
    _scroll_to_lan_section_top(ui)
    top_texts = ui.dump_tree_text(max_nodes=800)
    print(f"[{ui.platform}] _select_lan_network_or_fill fallback top texts: {top_texts[:35]}", flush=True)
    resolved_iface = iface_fallback
    for line in top_texts:
        if f"· {target_ip} ·" in line:
            m = re.search(r"([A-Za-z0-9_.:-]+)\s*·\s*" + re.escape(target_ip), line)
            if m:
                resolved_iface = m.group(1)
                break
    ui.fill_field("Approved private CIDRs", "192.168.137.0/24", scroll_attempts=16, direction="down")
    ui.fill_field("Exact physical interface name", resolved_iface, scroll_attempts=10, direction="down")
    ui.fill_field("Numeric private local address", target_ip, scroll_attempts=10, direction="down")
    ui.fill_field("Local listener port (0–65535)", "0", scroll_attempts=10, direction="down")


def _phase(name: str, client_count: int, slot: int) -> str:
    """Return unprefixed phase names for 2-way Cross-OS, or `c{slot}_` prefixed names for 3-way+."""
    return name if client_count <= 1 else f"c{slot}_{name}"


def _wait_and_click_lan_button(ui: PosLiveUiSession, label: str, timeout_s: float = 45.0) -> None:
    """Wait for a LAN pairing action button on FastMasterLanPairingCard, searching both DOWN and UP."""
    deadline = time.monotonic() + timeout_s
    attempt = 0
    while time.monotonic() < deadline:
        if ui.find_node(label, timeout_ms=1500, scroll_attempts=0):
            ui.click_text(label, timeout_ms=10000, scroll_attempts=0)
            return
        direction = "down" if (attempt % 2 == 0) else "up"
        if ui.find_node(label, timeout_ms=2500, scroll_attempts=10, direction=direction):
            ui.click_text(label, timeout_ms=10000, scroll_attempts=4, direction=direction)
            return
        attempt += 1
        time.sleep(1.0)
    if ui.find_node(label, timeout_ms=3000, scroll_attempts=20, direction="down"):
        ui.click_text(label, timeout_ms=12000, scroll_attempts=10, direction="down")
    else:
        ui.click_text(label, timeout_ms=12000, scroll_attempts=20, direction="up")


def run_master(
    ui: PosLiveUiSession,
    relay: RelayClient,
    tcp9100: Tcp9100Client,
    lan_ip: str,
    pair_label: str,
    client_count: int = 1,
) -> None:
    creds = {
        "company_name": f"CrossOS {pair_label}",
        "branch_name": f"CrossOS Branch {pair_label}",
        "installer_name": "CrossOS Installer",
        "installer_login": "crossinstaller",
        "installer_pass": "Inst!" + secrets.token_hex(8),
        "head_name": "CrossOS Head",
        "head_login": "crosshead",
        "head_pass": "Head!" + secrets.token_hex(8),
        "admin_login": "crossmanager",
        "admin_pass": "Mgr!" + secrets.token_hex(8),
    }

    ui.record_step("cross_os_master", "open_setup", lambda: open_master_setup(ui, "LIVE"))
    ui.record_step("cross_os_master", "onboard_master", lambda: onboard_fresh_master(ui, creds))

    detected_rpc_port: dict[str, int | None] = {"port": None, "courier_port": None}

    for slot in range(1, client_count + 1):
        suffix = "" if client_count == 1 else f"_c{slot}"

        def start_courier_and_publish(s: int = slot, sfx: str = suffix):
            # Capture the Master LAN Host TCP port already listening on Store Ready (before opening QR courier)
            if s == 1 and ui.platform == "linux":
                for _ in range(15):
                    p = _detect_linux_posapp_rpc_port(lan_ip)
                    if p:
                        detected_rpc_port["port"] = p
                        print(f"[master:linux] Detected live LAN Host RPC port via posapp ss: {lan_ip}:{p}", flush=True)
                        break
                    time.sleep(1.0)

            clicked_qr = safe_click_any(ui, ["Pair New Device", "Add Device (QR)"], timeout_ms=12000, scroll_attempts=6)
            assert clicked_qr, f"[master:{ui.platform}] Could not find 'Pair New Device' / 'Add Device (QR)' on Store Ready"
            time.sleep(2.5)
            # Modern Zero-Typing Guided Pairing exposes "Manual address: <ip>:<port>" directly (no UKK1 paste needed);
            # fall back to legacy UKK1 extraction if present.
            code = ""
            host = ""
            port = 0
            for _ in range(15):
                for line in ui.dump_tree_text(max_nodes=800):
                    m = HOST_PORT_RE.search(line)
                    if m and not m.group(1).startswith("127.") and int(m.group(2)) > 1024:
                        host, port = m.group(1), int(m.group(2))
                        break
                if host and port:
                    break
                time.sleep(1.0)
            if not host or not port:
                code, host, port = extract_ukk1_from_ui(ui)
            detected_rpc_port["courier_port"] = port
            ui.screenshot("cross_os_master", f"qr_and_ukk1_active{sfx}", f"Master Guided Pairing courier active on {host}:{port} (client {s})")
            print(f"[master:{ui.platform}] Published Guided Pairing courier (slot={s}) on {host}:{port} (expected lan_ip={lan_ip}, rpc_port={detected_rpc_port['port']})", flush=True)
            assert host == lan_ip, (
                f"[master:{ui.platform}] Pairing courier bound wrong host {host!r}; expected private LAN IP {lan_ip!r}"
            )
            relay.expose_port(port, local_host=host, local_port=port)
            if detected_rpc_port["port"]:
                relay.expose_port(detected_rpc_port["port"], local_host=host, local_port=detected_rpc_port["port"])
            relay.publish_phase(_phase("master_courier_ready", client_count, s), {
                "ukk1_code": code,
                "host": host,
                "courier_port": port,
                "rpc_port": detected_rpc_port["port"],
                "branch_name": creds["branch_name"],
                "employee_login": creds["admin_login"],
                "employee_pass": creds["admin_pass"],
                "master_platform": ui.platform,
            })
            return code or f"{host}:{port}"

        ui.record_step("cross_os_master", f"start_ukk1_courier{suffix}", start_courier_and_publish)

        def complete_pairing_handshake(s: int = slot, sfx: str = suffix):
            # GuidedPairing on Master & Client automatically runs identity -> challenge -> proof -> verify -> handoff!
            # Wait for the inline Company Head DeviceApproval card ("Approve & Connect") to appear beside the QR code!
            approval_deadline = time.monotonic() + 360.0
            approval_ready = False
            poll_n = 0
            while time.monotonic() < approval_deadline:
                poll_n += 1
                if ui.find_node("Accept Device", timeout_ms=1200, scroll_attempts=0) or \
                   ui.find_node("Approve & Connect", timeout_ms=800, scroll_attempts=0) or \
                   ui.find_node("Company head login", timeout_ms=800, scroll_attempts=0):
                    approval_ready = True
                    break
                if poll_n % 12 == 0:
                    body_lines = [
                        x for x in ui.dump_tree_text(max_nodes=300)
                        if not x.startswith(("frame |", "root pane", "panel", "layered pane", "unknown", "scroll pane"))
                    ]
                    print(f"[master:{ui.platform}] Waiting for GuidedPairing Head approval (poll={poll_n}): {body_lines[:25]}", flush=True)
                time.sleep(1.5)
            assert approval_ready, f"[master:{ui.platform}] GuidedPairing did not reach Company Head / Accept Device approval card"
            ui.screenshot("cross_os_master", f"device_admission_review{sfx}", f"Master guided approval card (client {s})")

            if ui.find_node("Company head login", timeout_ms=1200, scroll_attempts=0):
                head_login = creds["admin_login"] if ui.find_node(creds["admin_login"], timeout_ms=600, scroll_attempts=0) else creds["head_login"]
                head_pass = creds["admin_pass"] if head_login == creds["admin_login"] else creds["head_pass"]
                ui.fill_field("Company head login", head_login, scroll_attempts=6)
                ui.fill_password("Company head password", head_pass, secret_index=0, secret_count=1, scroll_attempts=6)
            approved_btn = safe_click_any(ui, ["Accept Device", "Approve & Connect"], timeout_ms=10000, scroll_attempts=6)
            assert approved_btn, f"[master:{ui.platform}] Could not click Accept Device / Approve & Connect"

            # Wait for GuidedPairing to admit the device & publish the Master approval over LAN ("Device approved")
            approved_deadline = time.monotonic() + 90.0
            approved_seen = False
            recovery_seen_since = None
            diag_captured = False
            while time.monotonic() < approved_deadline:
                if ui.find_node("Device approved", timeout_ms=1500, scroll_attempts=0):
                    approved_seen = True
                    break
                if not diag_captured and ui.find_node("Continue an earlier pairing", timeout_ms=500, scroll_attempts=0):
                    if recovery_seen_since is None:
                        recovery_seen_since = time.monotonic()
                    elif time.monotonic() - recovery_seen_since >= 15.0:
                        diag_captured = True
                        print(f"[master:{ui.platform}] Stuck on 'Continue an earlier pairing' for 15s; dumping tree & opening Advanced pairing for diagnosis...", flush=True)
                        print(f"[master:{ui.platform}] Guided tree: {ui.dump_tree_text(max_nodes=400)}", flush=True)
                        if safe_click_any(ui, ["Advanced / Offline (.bin) Pairing"], timeout_ms=5000, scroll_attempts=4):
                            time.sleep(2.0)
                            ui.screenshot("cross_os_master", f"diag_advanced_pairing{sfx}", f"Diagnostic advanced pairing view after Continue an earlier pairing (client {s})")
                            print(f"[master:{ui.platform}] Advanced tree: {ui.dump_tree_text(max_nodes=800)}", flush=True)
                        break
                else:
                    recovery_seen_since = None
                time.sleep(1.5)
            assert approved_seen, f"[master:{ui.platform}] GuidedPairing did not reach 'Device approved' after Approve & Connect"
            ui.screenshot("cross_os_master", f"approval_sent_over_lan{sfx}", f"Master approved device & published over LAN (client {s})")

            # If rpc_port wasn't detected earlier (e.g. non-Linux), check posapp ss one more time
            if not detected_rpc_port["port"] and ui.platform == "linux":
                excl = {detected_rpc_port["courier_port"]} if detected_rpc_port["courier_port"] else None
                detected_rpc_port["port"] = _detect_linux_posapp_rpc_port(lan_ip, exclude_ports=excl)
                if detected_rpc_port["port"]:
                    relay.expose_port(detected_rpc_port["port"], local_host=lan_ip, local_port=detected_rpc_port["port"])

            relay.publish_phase(_phase("master_approval_sent", client_count, s), {
                "approved": True,
                "host": lan_ip,
                "rpc_port": detected_rpc_port["port"],
                "employee_login": creds["admin_login"],
                "employee_pass": creds["admin_pass"],
            })
            relay.wait_phase(_phase("client_connected", client_count, s), timeout=300.0)

            # Client is now connected over LAN; click "Done" to return cleanly to Store Ready!
            if safe_click_any(ui, ["Done"], timeout_ms=8000, scroll_attempts=4, exact_only=True):
                time.sleep(1.5)

        ui.record_step("cross_os_master", f"lan_pairing_handshake{suffix}", complete_pairing_handshake)

    def start_lan_host_and_coordinate_live_work():
        ui.screenshot("cross_os_master", "lan_host_listening", f"Master Store Ready & LAN Host active on {lan_ip}:{detected_rpc_port['port']}")

        import threading
        tcc_stop = threading.Event()
        def _tcc_watcher() -> None:
            interval = 2.0
            while not tcc_stop.is_set():
                try:
                    if _dismiss_macos_local_network_prompt(ui):
                        interval = 10.0
                except Exception:
                    pass
                tcc_stop.wait(interval)
        tcc_thread = None
        if ui.platform == "macos":
            tcc_thread = threading.Thread(target=_tcc_watcher, daemon=True)
            tcc_thread.start()
        try:
            # Let remote Client(s) sign in first with zero single-session conflict, then run network fault test
            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_signed_in", client_count, s), timeout=360.0)
            ui.screenshot("cross_os_master", "master_live_with_connected_client", f"Master Store Ready while {client_count} live Client(s) signed in")

            # Simulated live network outage & recovery across all connected Clients
            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_ready_for_fault_test", client_count, s), timeout=180.0)
            relay.set_fault(offline=True)
            relay.publish_phase("network_offline_active", {"offline": True})
            # Hold simulated outage until every Client has waited out the remote read timeout,
            # verified the #865 remote-disconnect copy + Offline/Reconnecting badge, and captured
            # its outage screenshot deterministically (no arbitrary 5s sleep race).
            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_outage_captured", client_count, s), timeout=75.0)
            relay.set_fault(offline=False)
            relay.publish_phase("network_restored", {"offline": False})

            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_done", client_count, s), timeout=180.0)

            # Now sign in locally on Master POS Register & capture EN + Arabic RTL live workspace!
            open_employee_workspace_and_sign_in(ui, creds["admin_login"], creds["admin_pass"], feature="cross_os_master")
            if safe_click_any(ui, ["العربية"], timeout_ms=4000, scroll_attempts=4):
                time.sleep(0.9)
                ui.screenshot("cross_os_master", "master_arabic_rtl", "Master live Arabic RTL")
                safe_click_any(ui, ["English"], timeout_ms=4000, scroll_attempts=4)
        finally:
            tcc_stop.set()
            if tcc_thread is not None:
                tcc_thread.join(timeout=3.0)
        (ui.report_dir / f"tcp9100-master-{ui.platform}.json").write_text(
            json.dumps(tcp9100.status(), indent=2, ensure_ascii=False), encoding="utf-8"
        )

    ui.record_step("cross_os_master", "lan_host_and_live_coordination", start_lan_host_and_coordinate_live_work)


def run_client(
    ui: PosLiveUiSession,
    relay: RelayClient,
    client_local_ip: str,
    pair_label: str,
    client_count: int = 1,
    client_slot: int = 1,
) -> None:
    def ph(name: str) -> str:
        return _phase(name, client_count, client_slot)

    shared_info: dict = {}

    def open_client_setup_and_pair():
        ui.screenshot("cross_os_client", "client_entry_screen", f"Client entry screen ({ui.platform})")
        clicked_entry = safe_click_any(
            ui,
            ["Register Device", "Pair this PC as a Client", "Branch Setup", "Set up or inspect the original local branch"],
            timeout_ms=25000,
            scroll_attempts=6,
        )
        assert clicked_entry, f"[client:{ui.platform}] Could not click Client pairing entry button"
        time.sleep(1.2)
        if ui.find_node("Resume setup", timeout_ms=2000, scroll_attempts=0):
            ui.click_text("Resume setup", timeout_ms=8000, scroll_attempts=2)
            time.sleep(1.2)
        if safe_click_any(ui, ["Register Device", "Pair with a store", "Connect to an Existing Store"], timeout_ms=8000, scroll_attempts=4):
            time.sleep(1.2)
        if ui.find_node("Allow local network access", timeout_ms=2000, scroll_attempts=0):
            safe_click_any(ui, ["Allow local network access"], timeout_ms=5000, scroll_attempts=2)
            _dismiss_macos_local_network_prompt(ui)
            time.sleep(1.0)
        guided_ready = bool(
            ui.find_node("Can't see your Master? Connect manually", timeout_ms=12000, scroll_attempts=6)
            or ui.find_node("No Masters found yet", timeout_ms=3000, scroll_attempts=4)
            or ui.find_node("Request Pairing", timeout_ms=2000, scroll_attempts=4)
            or ui.find_node("Paste UKK1", timeout_ms=3000, scroll_attempts=4)
            or ui.find_node("Pair this device", timeout_ms=3000, scroll_attempts=4)
        )
        assert guided_ready, f"[client:{ui.platform}] Guided Client pairing screen did not open"
        ui.screenshot("cross_os_client", "client_pairing_target_screen", "Client guided pairing screen")

        # 1. Wait for Master's host:port (and optional UKK1 code) over relay and pair via modern Guided Pairing or UKK1
        info = relay.wait_phase(ph("master_courier_ready"), timeout=900.0)
        shared_info.update(info)
        ukk1_code = info.get("ukk1_code") or ""
        host_ip = str(info["host"])
        host_port = str(info["courier_port"])
        branch_name = str(info.get("branch_name") or "")
        print(f"[client:{ui.platform}:slot{client_slot}] Received Master courier {host_ip}:{host_port} (ukk1={bool(ukk1_code)})", flush=True)

        if ukk1_code and ui.find_node("Paste UKK1", timeout_ms=2000, scroll_attempts=2):
            ui.fill_field("Paste UKK1", ukk1_code, scroll_attempts=6)
            ui.fill_field("Device name", f"Client{client_slot}-{ui.platform}-{pair_label[:14]}", scroll_attempts=6)
            ui.screenshot("cross_os_client", "client_ukk1_loaded", "Client filled UKK1 code and device name")
            ui.click_text("Connect to Store", timeout_ms=10000, scroll_attempts=6)
        else:
            if not ui.find_node("Request Pairing", timeout_ms=2500, scroll_attempts=2):
                if not ui.find_node("Master IP address", timeout_ms=1500, scroll_attempts=2):
                    safe_click_any(ui, ["Can't see your Master? Connect manually", "Connect manually"], timeout_ms=8000, scroll_attempts=6)
                    time.sleep(0.6)
                ui.fill_field("Master IP address", host_ip, scroll_attempts=6)
                ui.fill_field("Port", host_port, scroll_attempts=6)
                ui.screenshot("cross_os_client", "client_manual_address_filled", f"Client manual Master address {host_ip}:{host_port}")
                assert safe_click_any(ui, ["Find Master"], timeout_ms=10000, scroll_attempts=6), (
                    f"[client:{ui.platform}] Could not click Find Master"
                )
                found_deadline = time.monotonic() + 25.0
                while time.monotonic() < found_deadline:
                    if ui.find_node("Request Pairing", timeout_ms=1200, scroll_attempts=2) or (
                        branch_name and ui.find_node(f"Found {branch_name}", timeout_ms=800, scroll_attempts=0)
                    ):
                        break
                    time.sleep(0.8)
            if ui.find_node("Device name", timeout_ms=1200, scroll_attempts=2) or ui.find_node("Register name", timeout_ms=600, scroll_attempts=0):
                safe_enter_any(ui, ["Device name", "Register name"], f"Client{client_slot}-{ui.platform}", scroll_attempts=3)
            ui.screenshot("cross_os_client", "client_master_discovered", "Client discovered Master over cross-OS LAN")
            assert safe_click_any(ui, ["Request Pairing", "Request pairing", "Connect to Store", "Pair This Device"], timeout_ms=12000, scroll_attempts=6), (
                f"[client:{ui.platform}] Could not click Request Pairing"
            )
        time.sleep(1.5)
        _dismiss_macos_local_network_prompt(ui)

        # 2. GuidedPairing automatically runs the entire handshake (identity -> challenge -> proof -> wait for Head approval -> retain Master -> mDNS discover & connect)!
        approval_info = relay.wait_phase(ph("master_approval_sent"), timeout=360.0)
        shared_info.update(approval_info)
        print(f"[client:{ui.platform}] Master approved! Waiting for GuidedPairing auto-connect ('Connected')...", flush=True)

        # Give GuidedPairing up to 150s on interpreted iOS x86sim (45s elsewhere) to auto-fetch Master
        # approval + verify X.509/Ed25519 root + direct mTLS / mDNS auto-connect!
        guided_connected = False
        wait_window = 150.0 if ui.platform == "ios" else 45.0
        connect_deadline = time.monotonic() + wait_window
        connect_poll = 0
        while time.monotonic() < connect_deadline:
            connect_poll += 1
            if ui.find_node("Sign in as Employee", timeout_ms=1500, scroll_attempts=0) or \
               ui.find_node("Connected ✓", timeout_ms=1000, scroll_attempts=0) or \
               ui.find_node("Connected", timeout_ms=600, scroll_attempts=0, exact_only=True):
                guided_connected = True
                break
            if ui.platform == "ios" and ui.find_node("Allow local network access", timeout_ms=400, scroll_attempts=0):
                safe_click_any(ui, ["Allow local network access"], timeout_ms=4000, scroll_attempts=0)
            if connect_poll % 6 == 0:
                body_lines = [
                    x for x in ui.dump_tree_text(max_nodes=250)
                    if not x.startswith(("frame |", "root pane", "panel", "layered pane", "unknown", "scroll pane"))
                ]
                print(f"[client:{ui.platform}] Waiting for GuidedPairing auto-connect (poll={connect_poll}): {body_lines[:20]}", flush=True)
            time.sleep(1.5)

        if guided_connected:
            print(f"[client:{ui.platform}] GuidedPairing 100% ZERO-TOUCH mDNS AUTO-CONNECT SUCCEEDED!", flush=True)
            ui.screenshot("cross_os_client", "client_lan_connected", "Client auto-connected to Master via GuidedPairing + mDNS")
        else:
            # Deterministic fallback: open Advanced pairing -> numeric LAN attach using exact rpc_port
            rpc_host = str(shared_info["host"])
            rpc_port = str(shared_info.get("rpc_port") or "")
            print(f"[client:{ui.platform}] mDNS auto-connect pending after {int(wait_window)}s; tree={ui.dump_tree_text(max_nodes=250)[:25]}", flush=True)
            print(f"[client:{ui.platform}] Using numeric LAN fallback to {rpc_host}:{rpc_port}...", flush=True)
            if ui.platform == "windows":
                _windows_probe_and_ensure_single_nic(client_local_ip, "before_client_connect", rpc_host, rpc_port)
            elif ui.platform in ("macos", "ios"):
                _macos_probe_and_ensure_single_nic(client_local_ip, "before_client_connect", rpc_host, rpc_port)
            opened_adv = safe_click_any(
                ui,
                ["Advanced / Offline (.bin) Pairing", "Open advanced pairing"],
                timeout_ms=8000,
                scroll_attempts=8,
            )
            if not opened_adv and (
                ui.find_node("Sign in as Employee", timeout_ms=1500, scroll_attempts=0)
                or ui.find_node("Connected ✓", timeout_ms=1000, scroll_attempts=0)
                or ui.find_node("Connected", timeout_ms=600, scroll_attempts=0, exact_only=True)
            ):
                guided_connected = True
                ui.screenshot("cross_os_client", "client_lan_connected", "Client auto-connected to Master via GuidedPairing")
            else:
                time.sleep(1.5)
                # If Master approval is still being verified/fetched in manual view, finish verifying first
                if ui.find_node("4. Fetch Master approval over LAN", timeout_ms=2500, scroll_attempts=10):
                    ui.click_text("4. Fetch Master approval over LAN", timeout_ms=10000, scroll_attempts=10)
                    time.sleep(3.0)
                if ui.find_node("Verify and retain this original Master", timeout_ms=2500, scroll_attempts=14):
                    ui.click_text("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=10000, scroll_attempts=16)
                    ui.click_text("Verify and retain this original Master", timeout_ms=10000, scroll_attempts=10)
                    time.sleep(3.5)
                iface_fallback = (
                    "eth0" if ui.platform == "linux"
                    else (os.environ.get("L3_IFNAME") or "en0") if ui.platform == "ios"
                    else ("en0" if ui.platform == "macos" else ("wlan0" if ui.platform == "android" else "Ethernet"))
                )
                _scroll_to_lan_section_top(ui)
                _select_lan_network_or_fill(ui, client_local_ip, iface_fallback)
                ui.click_text("Use a numeric Master address instead", timeout_ms=10000, scroll_attempts=16)
                ui.fill_field("Selected Host numeric address", rpc_host, scroll_attempts=16)
                ui.fill_field("Selected Host port (1–65535)", rpc_port, scroll_attempts=12)
                ui.click_text("Branch business operations", timeout_ms=10000, scroll_attempts=20)
                ui.click_text("Initialize this new device's credential journal", timeout_ms=10000, scroll_attempts=20)
                ui.click_text("Enroll an employee without an original allocation", timeout_ms=10000, scroll_attempts=20)
                ui.click_text("Review these exact LAN inputs", timeout_ms=10000, scroll_attempts=16)
                time.sleep(0.8)
                ui.click_text("Connect and enable employee sign-in", timeout_ms=12000, scroll_attempts=16)
                _dismiss_macos_local_network_prompt(ui)
                connected = ui.find_node("The LAN Client is confirmed connected", timeout_ms=45000, scroll_attempts=20, direction="up")
                if not connected and ui.platform == "ios":
                    connected = ui.find_node("The LAN Client is confirmed connected", timeout_ms=10000, scroll_attempts=16, direction="down")
                assert connected, f"[client:{ui.platform}] LAN Client did not confirm connection to Master {rpc_host}:{rpc_port}"
                ui.screenshot("cross_os_client", "client_lan_connected", f"Client attached to Master {rpc_host}:{rpc_port} over LAN")

        relay.publish_phase(ph("client_connected"), {"connected": True})

    ui.record_step("cross_os_client", "ukk1_over_lan_pairing", open_client_setup_and_pair)

    def connect_lan_and_transact():
        # Navigate to Employee Sign-In (1-tap "Sign in as Employee" in GuidedPairing, or Device choices -> Employee Sign-In in fallback)
        if not safe_click_any(ui, ["Sign in as Employee"], timeout_ms=5000, scroll_attempts=4):
            ui.click_text("Device choices", timeout_ms=10000, scroll_attempts=24, direction="up")
            time.sleep(1.0)
            if ui.find_node("Back to device choices", timeout_ms=2500):
                ui.click_text("Back to device choices", timeout_ms=8000, scroll_attempts=3)
                time.sleep(1.0)
            clicked_signin = safe_click_any(ui, ["Employee Sign-In", "Employee sign-in / existing branch"], timeout_ms=12000, scroll_attempts=6)
            assert clicked_signin, f"[client:{ui.platform}] Could not open Employee Sign-In"
        time.sleep(1.2)
        if ui.find_node("Choose your workspace", timeout_ms=2000, scroll_attempts=0):
            ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
            time.sleep(1.0)

        if client_count > 1 and client_slot > 1:
            relay.wait_phase(_phase("client_signed_in", client_count, client_slot - 1), timeout=240.0)
        safe_enter_any(ui, ["Account", "Login", "Employee login", "Username"], shared_info["employee_login"], scroll_attempts=4)
        ui.fill_password("Password", shared_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=4)
        ui.click_text("Sign in", timeout_ms=10000, scroll_attempts=4)
        signed_in = False
        replace_retries = 0
        unavail_retries = 0
        sign_in_deadline = time.monotonic() + 150.0
        while time.monotonic() < sign_in_deadline:
            snap = ui.tree_snapshot(max_nodes=800)
            blob = "\n".join(
                " ".join(str(n.get(k) or "") for k in ("name", "label", "text", "value"))
                for n in snap.get("nodes", [])
            )
            if any(m in blob for m in ("Sell", "Orders", "Cash drawer", "Catalog & prices", "Sign out", "Register", "More")):
                signed_in = True
                break
            if "Checking your account" in blob:
                time.sleep(1.2)
                continue
            if replace_retries < 3 and any(m in blob for m in ("Another session exists", "is unresolved", "session limit was reached")):
                replace_retries += 1
                print(f"[client:{ui.platform}] Detected active-session/unresolved replacement prompt; confirming ({replace_retries}/3)...", flush=True)
                for _ in range(4):
                    ui.scroll_up(multiplier=2)
                    time.sleep(0.15)
                ui.fill_password("Password", shared_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=6)
                ui.click_text("Replace this account", timeout_ms=10000, scroll_attempts=8)
                time.sleep(0.8)
                ui.click_text("Sign in", timeout_ms=10000, scroll_attempts=8)
                time.sleep(3.0)
                continue
            if unavail_retries < 2 and "The account service is unavailable" in blob:
                unavail_retries += 1
                print(f"[client:{ui.platform}] Transient auth busy/unavailable; retrying sign-in ({unavail_retries}/2)...", flush=True)
                time.sleep(3.0)
                for _ in range(4):
                    ui.scroll_up(multiplier=2)
                    time.sleep(0.15)
                ui.fill_password("Password", shared_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=6)
                ui.click_text("Replace this account", timeout_ms=10000, scroll_attempts=8)
                time.sleep(0.6)
                ui.click_text("Sign in", timeout_ms=10000, scroll_attempts=8)
                time.sleep(3.0)
                continue
            time.sleep(1.0)
        if not signed_in:
            ui._dump_diagnostic_tree("client_sign_in_failed")
            print(f"[client:{ui.platform}] sign-in failure visible texts: {ui.dump_tree_text(max_nodes=800)[:40]}", flush=True)
        assert signed_in, f"[client:{ui.platform}] Remote Client did not reach live operational POS workspace after sign-in"
        ui.screenshot("cross_os_client", "client_signed_in_live_pos", "Remote Client signed into live operational POS over LAN")
        relay.publish_phase(ph("client_signed_in"), {"signed_in": True})

        # Navigate live operational workspaces on the remote Client and wait for RPC reads to settle
        for nav_label, slug in (
            ("Sell", "client_sell_register_en"),
            ("Orders", "client_orders_en"),
            ("Cash drawer", "client_cash_drawer_en"),
            ("Stock", "client_stock_en"),
        ):
            if safe_click_any(ui, [nav_label], timeout_ms=3000, scroll_attempts=3):
                time.sleep(1.0)
                _wait_until_settled(ui, timeout_s=20.0)
                ui.screenshot("cross_os_client", slug, f"Remote Client {nav_label} live over LAN")

        # Network drop & recovery check (also verifies #865 P1-2, P2-2, P2-3 live!)
        relay.publish_phase(ph("client_ready_for_fault_test"), {"ready": True})
        relay.wait_phase("network_offline_active", timeout=420.0 if client_count > 1 else 180.0)
        time.sleep(1.0)
        # Trigger a read-only refresh/tab read while LAN is offline so #865 remote disconnect copy & status pill surface cleanly
        safe_click_any(ui, ["Refresh", "Orders"], timeout_ms=2500, scroll_attempts=2)
        outage_blob = ""
        remote_disconnect_copy = False
        reconnecting_or_offline_pill = False
        fail_closed_lock = False
        stale_local_loading = False
        outage_deadline = time.monotonic() + 45.0
        while time.monotonic() < outage_deadline:
            outage_blob = "\n".join(ui.dump_tree_text(max_nodes=800))
            remote_disconnect_copy = "Unable to reach the branch Master" in outage_blob
            stale_local_loading = "Checking the local service" in outage_blob
            reconnecting_or_offline_pill = ("Reconnecting" in outage_blob) or ("Offline" in outage_blob)
            fail_closed_lock = "Local access is locked" in outage_blob
            if remote_disconnect_copy and (reconnecting_or_offline_pill or fail_closed_lock):
                break
            time.sleep(1.5)
        print(
            f"[client:{ui.platform}] #865 outage check: remote_disconnect_copy={remote_disconnect_copy} "
            f"reconnecting_or_offline_pill={reconnecting_or_offline_pill} fail_closed_lock={fail_closed_lock} "
            f"stale_local_loading={stale_local_loading}",
            flush=True,
        )
        assert not stale_local_loading, (
            f"[client:{ui.platform}] #865 P2-2 regression: remote Client displayed 'Checking the local service'!"
        )
        assert "local storage" not in outage_blob.lower(), (
            f"[client:{ui.platform}] #865 P1-2 regression: remote Client displayed local storage failure copy during LAN outage!"
        )
        assert "local service" not in outage_blob.lower(), (
            f"[client:{ui.platform}] #865 P1-2 regression: remote Client displayed 'local service' failure copy during LAN outage!"
        )
        assert remote_disconnect_copy and (reconnecting_or_offline_pill or fail_closed_lock), (
            f"[client:{ui.platform}] #865 outage state did not surface within 45s: "
            f"remote_disconnect_copy={remote_disconnect_copy}, reconnecting_or_offline_pill={reconnecting_or_offline_pill}, "
            f"fail_closed_lock={fail_closed_lock}"
        )
        ui.screenshot("cross_os_client", "client_during_network_outage", "Client during simulated network outage (#865)")
        relay.publish_phase(ph("client_outage_captured"), {"captured": True})
        relay.wait_phase("network_restored", timeout=120.0)
        time.sleep(4.0)
        # If the client fail-closed locked during the sustained LAN outage, sign back in to prove full live recovery.
        if ui.find_node("Sign in", timeout_ms=2000, scroll_attempts=2) and not ui.find_node("Orders", timeout_ms=800, scroll_attempts=0):
            ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=4)
            time.sleep(1.0)
            if ui.find_node("Check and retry saved session revocations", timeout_ms=1500, scroll_attempts=3):
                ui.click_text("Check and retry saved session revocations", timeout_ms=6000, scroll_attempts=3)
                time.sleep(2.5)
            ui.fill_field("Account", shared_info["employee_login"], scroll_attempts=4, replace=True)
            ui.fill_password("Password", shared_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=6)
            if ui.find_node("Replace this account", timeout_ms=1500, scroll_attempts=3):
                ui.click_text("Replace this account", timeout_ms=6000, scroll_attempts=3)
                time.sleep(0.5)
            ui.click_text("Sign in", timeout_ms=10000, scroll_attempts=6)
            reauth_deadline = time.monotonic() + 35.0
            while time.monotonic() < reauth_deadline:
                rblob = "\n".join(ui.dump_tree_text(max_nodes=800))
                if any(m in rblob for m in ("Sell", "Orders", "Cash drawer", "Sign out")):
                    break
                if any(m in rblob for m in ("Another session exists", "is unresolved", "session limit was reached")):
                    for _ in range(3):
                        ui.scroll_up(multiplier=2)
                        time.sleep(0.15)
                    ui.fill_password("Password", shared_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=6)
                    ui.click_text("Replace this account", timeout_ms=10000, scroll_attempts=8)
                    time.sleep(0.6)
                    ui.click_text("Sign in", timeout_ms=10000, scroll_attempts=8)
                    time.sleep(2.5)
                    continue
                time.sleep(1.2)
            safe_click_any(ui, ["Orders"], timeout_ms=4000, scroll_attempts=3)
        # If the client surfaced a transient disconnect banner + Retry button during the outage,
        # click Retry / Refresh to verify live reconnection and clean reload after LAN recovery.
        for _attempt in range(3):
            if ui.find_node("Retry", timeout_ms=1500, scroll_attempts=2):
                safe_click_any(ui, ["Retry"], timeout_ms=4000, scroll_attempts=2, exact_only=True)
                time.sleep(2.5)
                _wait_until_settled(ui, timeout_s=20.0)
            else:
                break
        _wait_until_settled(ui, timeout_s=15.0)
        ui.screenshot("cross_os_client", "client_after_network_recovery", "Client recovered after network restoration")

        # Bilingual Arabic RTL on Client
        if safe_click_any(ui, ["العربية"], timeout_ms=4000, scroll_attempts=4):
            time.sleep(0.9)
            ui.screenshot("cross_os_client", "client_arabic_rtl", "Client live Arabic RTL")
            safe_click_any(ui, ["English"], timeout_ms=4000, scroll_attempts=4)

        relay.publish_phase(ph("client_done"), {"done": True})

    ui.record_step("cross_os_client", "lan_connect_and_live_work", connect_lan_and_transact)


def main() -> int:
    parser = argparse.ArgumentParser(description="Live Cross-OS Multi-Device E2E runner")
    parser.add_argument("--role", required=True, choices=["master", "client"])
    parser.add_argument("--platform", required=True, choices=["windows", "macos", "linux", "android", "ios"])
    parser.add_argument("--pair-label", required=True)
    parser.add_argument("--client-count", type=int, default=1)
    parser.add_argument("--client-slot", type=int, default=1)
    parser.add_argument("--lan-ip", default="192.168.137.20")
    parser.add_argument("--client-local-ip", default="192.168.137.30")
    parser.add_argument("--uita-dir", required=True)
    parser.add_argument("--work-dir", required=True)
    parser.add_argument("--report-dir", required=True)
    parser.add_argument("--device", default="")
    parser.add_argument("--launch-cmd", default="")
    parser.add_argument("--ready-cmd", default="")
    parser.add_argument("--app-ids", default="")
    parser.add_argument("--ios-axe-path", default="")
    parser.add_argument("--ios-backend", default="auto")
    parser.add_argument("--ios-x86sim-path", default="")
    parser.add_argument("--relay-control", default="http://127.0.0.1:19440")
    parser.add_argument("--tcp9100-control", default="http://127.0.0.1:19100")
    args = parser.parse_args()

    relay = RelayClient(args.relay_control)
    tcp9100 = Tcp9100Client(args.tcp9100_control)
    ui = PosLiveUiSession(
        platform_name=args.platform,
        library_dir=Path(args.uita_dir),
        work_dir=Path(args.work_dir),
        report_dir=Path(args.report_dir),
        device=args.device,
        launch_cmd=args.launch_cmd,
        ready_cmd=args.ready_cmd,
        duration_minutes=24,
        app_ids=args.app_ids,
        ios_axe_path=args.ios_axe_path,
        ios_backend=args.ios_backend,
        ios_x86sim_path=args.ios_x86sim_path,
    )

    try:
        ui.start()
        if args.role == "master":
            run_master(ui, relay, tcp9100, args.lan_ip, args.pair_label, client_count=args.client_count)
        else:
            run_client(ui, relay, args.client_local_ip, args.pair_label, client_count=args.client_count, client_slot=args.client_slot)
        return 0
    finally:
        ui.close()


if __name__ == "__main__":
    raise SystemExit(main())
