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


def extract_ukk1_from_ui(ui: PosLiveUiSession) -> tuple[str, str, int]:
    """Read the live UKK1-... pairing code and bound host:port directly from Master QrCodeCard."""
    for direction, steps in (("current", 1), ("down", 6), ("up", 12)):
        for _ in range(steps):
            for line in ui.dump_tree_text(max_nodes=1600):
                m = UKK1_RE.search(line)
                if m:
                    code = m.group(0)
                    host, port = decode_ukk1_host_port(code)
                    return code, host, port
            if direction == "down":
                ui.scroll_down(multiplier=2)
                time.sleep(0.4)
            elif direction == "up":
                ui.scroll_up(multiplier=2)
                time.sleep(0.4)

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

    for slot in range(1, client_count + 1):
        suffix = "" if client_count == 1 else f"_c{slot}"

        def start_courier_and_publish(s: int = slot, sfx: str = suffix):
            # Populate view.lan.networks on Master before opening pairing so FastMasterLanPairingCard
            # displays exact "{iface} · {lan_ip}" chips (works across Linux/macOS/Windows/Android!).
            if s == 1 and ui.find_node("Find local networks", timeout_ms=2500, scroll_attempts=8, direction="up"):
                ui.click_text("Find local networks", timeout_ms=6000, scroll_attempts=4, direction="up")
                time.sleep(1.5)
            ui.click_text("Pair a new target through this original Master", timeout_ms=12000, scroll_attempts=12)
            time.sleep(1.0)
            # If pairing a 2nd+ client (3-way slot 2+), first stop any prior courier AND start a fresh
            # target review ("Review a separately requested new device") so selected.stage resets to
            # MASTER_IDENTITY_IMPORT and Receive device identity from LAN is enabled for Client 2!
            if s > 1:
                if safe_click_any(ui, ["Stop QR / LAN pairing session"], timeout_ms=4000, scroll_attempts=16, direction="down"):
                    time.sleep(1.0)
                if safe_click_any(ui, ["Review a separately requested new device"], timeout_ms=5000, scroll_attempts=36, direction="down"):
                    time.sleep(1.2)
                # Scroll back up to Fast QR & Direct LAN Pairing
                ui.find_node("Fast QR & Direct LAN Pairing", timeout_ms=4000, scroll_attempts=24, direction="up")
                time.sleep(0.4)
            # Scroll down PAST Item 0 (Explicit branch LAN attachment) into Item 1 (FastMasterLanPairingCard)
            # so we NEVER accidentally tap LocalSetupLanSection's "{iface} · {ip} · {cidr}" button instead of
            # FastMasterLanPairingCard's "{iface} · {ip}" chip or "Master private LAN IPv4 address" field!
            ui.find_node("Fast QR & Direct LAN Pairing", timeout_ms=4000, scroll_attempts=14, direction="down")
            time.sleep(0.4)
            # Scroll slightly more so the IP input + observed "{iface} · {ip}" chips are well inside the viewport
            ui.scroll_down(multiplier=2)
            time.sleep(0.4)
            # Match ONLY a FastMasterLanPairingCard chip (contains "· {lan_ip}" and does NOT contain "/" CIDR)
            chip_clicked = False
            for attempt in range(4):
                snap = ui.tree_snapshot(max_nodes=1200)
                for n in snap.get("nodes", []):
                    for key in ("text", "name", "label"):
                        txt = str(n.get(key) or "").strip()
                        if f"· {lan_ip}" in txt and "/" not in txt:
                            try:
                                ui._bring_onscreen_and_click(txt, timeout_ms=5000, scroll_attempts=0, exact_only=True)
                                chip_clicked = True
                                time.sleep(0.5)
                                break
                            except Exception:
                                pass
                    if chip_clicked:
                        break
                if chip_clicked:
                    break
                ui.scroll_down(multiplier=2)
                time.sleep(0.3)
            if not chip_clicked:
                # Directly overwrite "Master private LAN IPv4 address" (clearing any pre-filled default IP like 10.0.2.15 / 10.1.0.108)
                ui.fill_field("Master private LAN IPv4 address", lan_ip, scroll_attempts=10, direction="up")
                time.sleep(0.4)
            ui.click_text("Show QR & start LAN pairing", timeout_ms=10000, scroll_attempts=8)
            time.sleep(2.0)
            code, host, port = extract_ukk1_from_ui(ui)
            ui.screenshot("cross_os_master", f"qr_and_ukk1_active{sfx}", f"Master QR & UKK1-... courier active on {lan_ip} (client {s})")
            print(f"[master:{ui.platform}] Published UKK1 courier (slot={s}) on {host}:{port} (expected lan_ip={lan_ip})", flush=True)
            assert host == lan_ip, (
                f"[master:{ui.platform}] UKK1 courier bound wrong host {host!r}; expected private LAN IP {lan_ip!r}"
            )
            relay.expose_port(port, local_host=host, local_port=port)
            relay.publish_phase(_phase("master_courier_ready", client_count, s), {
                "ukk1_code": code,
                "host": host,
                "courier_port": port,
                "master_platform": ui.platform,
            })
            return code

        ui.record_step("cross_os_master", f"start_ukk1_courier{suffix}", start_courier_and_publish)

        def complete_pairing_handshake(s: int = slot, sfx: str = suffix):
            # 1. Receive client identity over LAN -> review -> prepare challenge -> publish over LAN
            relay.wait_phase(_phase("client_identity_sent", client_count, s), timeout=300.0)
            _wait_and_click_lan_button(ui, "Receive device identity from LAN", timeout_s=45.0)
            time.sleep(1.5)
            ui.screenshot("cross_os_master", f"identity_received_from_lan{sfx}", f"Master received client {s} identity over LAN")

            ui.click_text("I reviewed this complete native/SDK identity", timeout_ms=10000, scroll_attempts=60)
            ui.click_text("Retain original request and prepare challenge", timeout_ms=10000, scroll_attempts=20)
            time.sleep(2.0)
            _wait_and_click_lan_button(ui, "Send challenge to new device over LAN", timeout_s=30.0)
            chal_deadline = time.monotonic() + 25.0
            while time.monotonic() < chal_deadline:
                if any("Challenge published over LAN" in line for line in ui.dump_tree_text(max_nodes=600)):
                    break
                time.sleep(1.0)
            ui.screenshot("cross_os_master", f"challenge_sent_over_lan{sfx}", f"Master sent challenge to client {s} over LAN")
            relay.publish_phase(_phase("master_challenge_sent", client_count, s), {"sent": True})

            # 2. Receive client signed proof over LAN -> verify -> handoff to Company Head approval & admission
            relay.wait_phase(_phase("client_proof_sent", client_count, s), timeout=300.0)
            _wait_and_click_lan_button(ui, "Receive signed proof from LAN", timeout_s=45.0)
            time.sleep(1.5)
            ui.screenshot("cross_os_master", f"proof_received_from_lan{sfx}", f"Master received client {s} signed proof over LAN")

            if ui.platform == "macos":
                # Fast-scroll past the long Challenge + Admission Census card on 1024x768 macOS
                # without slow per-scroll AX snapshots so proof verification completes well within the 5-min challenge TTL.
                for _ in range(4):
                    ui.scroll_down(multiplier=10)
                    time.sleep(0.1)
            if ui.find_node("I reviewed the exact response against this original challenge", timeout_ms=4000, scroll_attempts=40, direction="down"):
                ui.click_text("I reviewed the exact response against this original challenge", timeout_ms=10000, scroll_attempts=12, direction="down")
            else:
                ui.click_text("I reviewed the exact response against this original challenge", timeout_ms=10000, scroll_attempts=30, direction="up")
            ui.click_text("Verify this original target proof once", timeout_ms=10000, scroll_attempts=20)
            time.sleep(2.5)
            if ui.find_node("Open separate head / admission review", timeout_ms=3000, scroll_attempts=10, direction="down"):
                ui.click_text("Open separate head / admission review", timeout_ms=12000, scroll_attempts=10, direction="down")
            else:
                ui.click_text("Open separate head / admission review", timeout_ms=12000, scroll_attempts=48, direction="up")
            time.sleep(1.5)
            ui.screenshot("cross_os_master", f"device_admission_review{sfx}", f"Master separate head / admission review screen (client {s})")

            # 3. Company Head approves exact original -> separate explicit Admit confirmation
            ui.fill_password("Existing named company-head password", creds["head_pass"], secret_index=0, secret_count=1, scroll_attempts=60)
            ui.click_text("I reviewed this exact original action/request", timeout_ms=10000, scroll_attempts=24)
            ui.click_text("Approve this exact original only", timeout_ms=10000, scroll_attempts=16)
            time.sleep(2.5)
            ui.screenshot("cross_os_master", f"head_approved_original{sfx}", f"Company Head approved original device (client {s})")

            if ui.find_node("Ask the same original native Master to admit", timeout_ms=3000, scroll_attempts=16, direction="down"):
                ui.click_text("Ask the same original native Master to admit", timeout_ms=12000, scroll_attempts=16, direction="down")
            else:
                ui.click_text("Ask the same original native Master to admit", timeout_ms=12000, scroll_attempts=36, direction="up")
            ui.click_text("Admit this approved original device", timeout_ms=10000, scroll_attempts=18)
            admit_deadline = time.monotonic() + 35.0
            while time.monotonic() < admit_deadline:
                texts = ui.dump_tree_text(max_nodes=400)
                if not any("Awaiting this original device admission" in line for line in texts):
                    break
                time.sleep(1.0)
            time.sleep(1.0)
            ui.screenshot("cross_os_master", f"device_admitted{sfx}", f"Approved device admitted by native Master (client {s})")

            # 4. Return to setup -> re-open pairing -> send Master approval over LAN
            # "Retain original history and return to setup" sits at the VERY BOTTOM of DeviceAdmissionScreen
            # (below 25+ lines of company root fingerprint & challenge digest on tall Android screens).
            # Always verify we actually left DeviceAdmissionScreen by checking for LocalSetupScreen controls!
            for _ret_attempt in range(4):
                try:
                    if safe_click_any(ui, ["Retain original history and return to setup"], timeout_ms=10000, scroll_attempts=85, direction="down"):
                        time.sleep(2.5)
                except Exception as exc:
                    print(f"[master:{ui.platform}] return-to-setup tap caught {exc!r} (checking if already navigated)", flush=True)
                    time.sleep(1.5)
                if ui.find_node("Pair a new target through this original Master", timeout_ms=1500, scroll_attempts=0) or ui.find_node("Set up local Ukkera POS", timeout_ms=1500, scroll_attempts=0):
                    break
                # Scroll up slightly to check if we are still on DeviceAdmissionScreen or already back on LocalSetupScreen
                if ui.find_node("Set up local Ukkera POS", timeout_ms=2000, scroll_attempts=16, direction="up"):
                    break
                if ui.find_node("Retain original history and return to setup", timeout_ms=1500, scroll_attempts=0):
                    continue
            if ui.find_node("Review setup again", timeout_ms=2000, scroll_attempts=0):
                ui.click_text("Review setup again", timeout_ms=6000, scroll_attempts=2)
                time.sleep(1.2)
            if not ui.find_node("Send Master approval to new device over LAN", timeout_ms=2000, scroll_attempts=0):
                if ui.find_node("Pair a new target through this original Master", timeout_ms=4000, scroll_attempts=28, direction="down"):
                    ui.click_text("Pair a new target through this original Master", timeout_ms=12000, scroll_attempts=28, direction="down")
                else:
                    ui.click_text("Pair a new target through this original Master", timeout_ms=12000, scroll_attempts=28, direction="up")
                time.sleep(2.0)
            # FastMasterLanPairingCard sits BELOW Explicit branch LAN attachment (Item 1 in LazyColumn);
            # search DOWN first so we land directly on Send Master approval to new device over LAN.
            if not ui.find_node("Send Master approval to new device over LAN", timeout_ms=4000, scroll_attempts=16, direction="down"):
                if safe_click_any(ui, ["Read / recover only this original", "Review this exact saved request"], timeout_ms=6000, scroll_attempts=20, direction="down"):
                    time.sleep(2.0)
            if ui.find_node("Send Master approval to new device over LAN", timeout_ms=3000, scroll_attempts=20, direction="up"):
                ui.click_text("Send Master approval to new device over LAN", timeout_ms=12000, scroll_attempts=20, direction="up")
            else:
                ui.click_text("Send Master approval to new device over LAN", timeout_ms=12000, scroll_attempts=24, direction="down")
            # Wait for async native approval publication to finish before notifying Client to fetch!
            pub_deadline = time.monotonic() + 45.0
            published = False
            while time.monotonic() < pub_deadline:
                if ui.find_node("Approved Master root published over LAN", timeout_ms=1500, scroll_attempts=0):
                    published = True
                    break
                if ui.find_node("Approved Master root published over LAN", timeout_ms=1500, scroll_attempts=4, direction="up"):
                    published = True
                    break
                time.sleep(1.2)
            print(f"[master:{ui.platform}] Master approval published_banner_seen={published}", flush=True)
            ui.screenshot("cross_os_master", f"approval_sent_over_lan{sfx}", f"Master approval sent over LAN (client {s})")
            relay.publish_phase(_phase("master_approval_sent", client_count, s), {"approved": True})
            relay.wait_phase(_phase("client_approval_fetched", client_count, s), timeout=240.0)
            _unlock_setup_if_locked(ui)
            # Always exit FRESH_DEVICE_PAIRING back to LocalSetupScreen (view.phase = INSTALLATION_RETAINED)
            # so both Client 2 pairing (3-way) AND "Verify & activate Master for LAN hosting" are rendered!
            # "Retain original history and return" sits BELOW FastMasterLanPairingCard (scroll DOWN).
            for _exit_attempt in range(3):
                if safe_click_any(ui, ["Retain original history and return"], timeout_ms=8000, scroll_attempts=28, direction="down"):
                    time.sleep(2.0)
                    if not ui.find_node("Pair a new physical device", timeout_ms=1500, scroll_attempts=0):
                        break
                elif safe_click_any(ui, ["Retain original history and return"], timeout_ms=5000, scroll_attempts=16, direction="up"):
                    time.sleep(2.0)
                    if not ui.find_node("Pair a new physical device", timeout_ms=1500, scroll_attempts=0):
                        break

        ui.record_step("cross_os_master", f"lan_pairing_handshake{suffix}", complete_pairing_handshake)

    def start_lan_host_and_coordinate_live_work():
        # Ensure we are on LocalSetupScreen (INSTALLATION_RETAINED), where LocalSetupLanSection shows
        # "Verify & activate Master for LAN hosting" -> "Find local networks" -> "Start LAN Host on this existing Master".
        if ui.find_node("Pair a new physical device", timeout_ms=1500, scroll_attempts=0):
            safe_click_any(ui, ["Retain original history and return"], timeout_ms=8000, scroll_attempts=28, direction="down")
            time.sleep(2.0)
        if ui.find_node("Review setup again", timeout_ms=1500, scroll_attempts=0):
            ui.click_text("Review setup again", timeout_ms=6000, scroll_attempts=2)
            time.sleep(1.2)
        _scroll_to_lan_section_top(ui)
        _unlock_setup_if_locked(ui)
        if ui.find_node("Verify & activate Master for LAN hosting", timeout_ms=4000, scroll_attempts=16, direction="down"):
            ui.click_text("Verify & activate Master for LAN hosting", timeout_ms=10000, scroll_attempts=16, direction="down")
            # Wait for operational Master reopen to complete and reveal "Find local networks"
            wait_deadline = time.monotonic() + 35.0
            while time.monotonic() < wait_deadline:
                if _unlock_setup_if_locked(ui):
                    if ui.find_node("Verify & activate Master for LAN hosting", timeout_ms=2500, scroll_attempts=12, direction="down"):
                        ui.click_text("Verify & activate Master for LAN hosting", timeout_ms=10000, scroll_attempts=12, direction="down")
                if ui.find_node("Find local networks", timeout_ms=1500, scroll_attempts=6, direction="down"):
                    break
                time.sleep(1.0)

        if ui.platform == "macos":
            _macos_probe_and_ensure_single_nic(lan_ip, "before_host_start")
        iface_fallback = "eth0" if ui.platform == "linux" else ("en0" if ui.platform in ("macos", "ios") else ("wlan0" if ui.platform == "android" else "Ethernet"))
        _select_lan_network_or_fill(ui, lan_ip, iface_fallback)
        ui.click_text("Review these exact LAN inputs", timeout_ms=10000, scroll_attempts=18, direction="down")
        time.sleep(0.8)
        ui.click_text("Start LAN Host on this existing Master", timeout_ms=10000, scroll_attempts=18, direction="down")
        _dismiss_macos_local_network_prompt(ui)

        deadline = time.monotonic() + 45.0
        rpc_port = None
        while time.monotonic() < deadline:
            if ui.find_node("The LAN Host is confirmed listening", timeout_ms=2500, scroll_attempts=12, direction="up"):
                rpc_port = extract_assigned_lan_port(ui, lan_ip)
                if rpc_port:
                    break
            rpc_port = extract_assigned_lan_port(ui, lan_ip)
            if rpc_port:
                break
            time.sleep(1.2)
        if rpc_port is None and ui.platform == "windows":
            _windows_probe_and_ensure_single_nic(lan_ip, "after_host_fail")
        elif rpc_port is None and ui.platform == "macos":
            _macos_probe_and_ensure_single_nic(lan_ip, "after_host_fail")
        assert rpc_port is not None, f"[master:{ui.platform}] Could not observe assigned LAN Host listener port"
        ui.screenshot("cross_os_master", "lan_host_listening", f"Master LAN Host listening on {lan_ip}:{rpc_port}")

        # macOS 15 Sequoia pops 'Allow UkkeraPOS to find devices on local networks?' on the FIRST
        # inbound LAN connection after the host starts listening, blocking inbound traffic AND focus.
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
            # Complete Master local sign-in BEFORE publishing master_lan_host_ready so Master and
            # remote Clients never collide concurrently on Argon2id + SQLite security lane.
            if ui.platform == "macos":
                _dismiss_macos_local_network_prompt(ui)
            safe_click_any(ui, ["Retain original history and return"], timeout_ms=4000, scroll_attempts=8)
            if ui.platform == "macos":
                _dismiss_macos_local_network_prompt(ui)
            open_employee_workspace_and_sign_in(ui, creds["admin_login"], creds["admin_pass"], feature="cross_os_master")

            relay.expose_port(rpc_port, local_host=lan_ip, local_port=rpc_port)
            relay.publish_phase("master_lan_host_ready", {
                "host": lan_ip,
                "rpc_port": rpc_port,
                "employee_login": creds["admin_login"],
                "employee_pass": creds["admin_pass"],
            })
            print(f"[master:{ui.platform}] Published LAN Host on {lan_ip}:{rpc_port} for {client_count} client(s)", flush=True)

            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_signed_in", client_count, s), timeout=900.0)
            ui.screenshot("cross_os_master", "master_live_with_connected_client", f"Master workspace with {client_count} live Client(s) signed in")

            # Simulated live network outage & recovery across all connected Clients
            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_ready_for_fault_test", client_count, s), timeout=180.0)
            relay.set_fault(offline=True)
            relay.publish_phase("network_offline_active", {"offline": True})
            time.sleep(5.0)
            relay.set_fault(offline=False)
            relay.publish_phase("network_restored", {"offline": False})

            # Bilingual Arabic RTL on Master
            if safe_click_any(ui, ["العربية"], timeout_ms=4000, scroll_attempts=4):
                time.sleep(0.9)
                ui.screenshot("cross_os_master", "master_arabic_rtl", "Master live Arabic RTL")
                safe_click_any(ui, ["English"], timeout_ms=4000, scroll_attempts=4)

            for s in range(1, client_count + 1):
                relay.wait_phase(_phase("client_done", client_count, s), timeout=180.0)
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

    def open_client_setup_and_pair():
        ui.screenshot("cross_os_client", "client_entry_screen", f"Client entry screen ({ui.platform})")
        ui.click_text("Set up or inspect the original local branch", timeout_ms=25000, scroll_attempts=6)
        time.sleep(1.2)
        if ui.find_node("LIVE production setup", timeout_ms=8000):
            ui.click_text("LIVE production setup", timeout_ms=10000, scroll_attempts=4)
            time.sleep(2.5)
        if not ui.find_node("Prepare this new device as a pairing target", timeout_ms=6000, scroll_attempts=6):
            # Retry entry if mobile emulator was still rendering the mode selection screen or locked setup
            if ui.find_node("Review setup again", timeout_ms=2500):
                ui.click_text("Review setup again", timeout_ms=8000, scroll_attempts=4)
                time.sleep(1.5)
            elif ui.find_node("LIVE production setup", timeout_ms=3000):
                ui.click_text("LIVE production setup", timeout_ms=8000, scroll_attempts=4)
                time.sleep(2.5)
        if ui.find_node("Review setup again", timeout_ms=2000):
            ui.click_text("Review setup again", timeout_ms=8000, scroll_attempts=4)
            time.sleep(1.5)
        ui.click_text("Prepare this new device as a pairing target", timeout_ms=25000, scroll_attempts=14)
        time.sleep(0.8)
        ui.screenshot("cross_os_client", "client_pairing_target_screen", "Client Fast QR / UKK1 pairing screen")

        # 1. Wait for Master's UKK1-... code over relay and paste verbatim into Client UI
        info = relay.wait_phase(ph("master_courier_ready"), timeout=900.0)
        ukk1_code = info["ukk1_code"]
        print(f"[client:{ui.platform}:slot{client_slot}] Received UKK1 code for {info['host']}:{info['courier_port']}", flush=True)

        ui.fill_field("Paste Master pairing code", ukk1_code, scroll_attempts=10)
        ui.click_text("Apply pairing code & auto-fill branch", timeout_ms=8000, scroll_attempts=8)
        time.sleep(1.2)
        ui.screenshot("cross_os_client", "client_ukk1_loaded", "Client UI auto-filled branch UUIDs from UKK1 code")

        # 2. Fill private device name -> review -> prepare target key -> acquire SDK identity
        ui.fill_field("Private local device name", f"Client{client_slot}-{ui.platform}-{pair_label[:14]}", scroll_attempts=12)
        ui.click_text("Review these exact target inputs", timeout_ms=10000, scroll_attempts=10)
        time.sleep(1.0)

        ui.click_text("I reviewed the exact branch, capabilities, AppId and private name", timeout_ms=10000, scroll_attempts=12)
        ui.click_text("Retain intent and prepare this new target", timeout_ms=10000, scroll_attempts=8)
        time.sleep(2.5)

        ui.click_text("Acquire only this target's actual original SDK identity", timeout_ms=12000, scroll_attempts=12)
        ui.click_text("Retain intent and acquire original SDK identity", timeout_ms=10000, scroll_attempts=8)
        time.sleep(2.5)
        ui.screenshot("cross_os_client", "client_sdk_identity_acquired", "Client native & SDK identity acquired")

        # 3. Send device identity to Master over LAN
        ui.click_text("1. Send device identity to Master over LAN", timeout_ms=12000, scroll_attempts=14)
        time.sleep(2.5)
        if _dismiss_macos_local_network_prompt(ui):
            # First TCP connect attempt was blocked while macOS Sequoia's Local Network prompt was visible; retry now!
            time.sleep(1.0)
            if ui.find_node("1. Send device identity to Master over LAN", timeout_ms=3000, scroll_attempts=4, direction="up") or \
               ui.find_node("1. Send device identity to Master over LAN", timeout_ms=3000, scroll_attempts=4, direction="down"):
                ui.click_text("1. Send device identity to Master over LAN", timeout_ms=10000, scroll_attempts=6)
                time.sleep(2.5)
                _dismiss_macos_local_network_prompt(ui)
        ui.screenshot("cross_os_client", "client_identity_sent", "Client sent device identity over LAN")
        relay.publish_phase(ph("client_identity_sent"), {"sent": True, "client_platform": ui.platform})

        # 4. Fetch Master challenge over LAN -> sign possession response -> send proof over LAN
        relay.wait_phase(ph("master_challenge_sent"), timeout=300.0)
        time.sleep(1.0)
        for fetch_try in range(6):
            if ui.find_node("Complete original challenge", timeout_ms=1500, scroll_attempts=0):
                break
            if not ui.find_node("2. Fetch challenge from Master over LAN", timeout_ms=4000, scroll_attempts=6, direction="down"):
                # Challenge review screen already opened on previous click
                break
            ui.click_text("2. Fetch challenge from Master over LAN", timeout_ms=12000, scroll_attempts=12)
            time.sleep(3.0)
            if ui.find_node("Complete original challenge", timeout_ms=3000, scroll_attempts=0) or \
               ui.find_node("I reviewed the complete original Master context", timeout_ms=4000, scroll_attempts=10, direction="down") or \
               ui.find_node("I reviewed the complete original Master context", timeout_ms=3000, scroll_attempts=10, direction="up"):
                break
            print(f"[client:{ui.platform}] Fetch challenge attempt {fetch_try + 1} waiting for review...", flush=True)
        ui.screenshot("cross_os_client", "client_challenge_fetched", "Client fetched Master challenge over LAN")

        if ui.platform == "macos":
            for _ in range(10):
                ui.scroll_down(multiplier=8)
                time.sleep(0.05)
        elif ui.platform == "ios":
            for _ in range(10):
                ui.scroll_down(multiplier=1)
                time.sleep(0.05)
        ui.click_text("I reviewed the complete original Master context", timeout_ms=12000, scroll_attempts=35)
        ui.click_text("Retain exact signing intent and respond once", timeout_ms=10000, scroll_attempts=10)
        time.sleep(2.5)

        for proof_try in range(4):
            if not ui.find_node("3. Send signed proof to Master over LAN", timeout_ms=3000, scroll_attempts=14, direction="down"):
                ui.find_node("3. Send signed proof to Master over LAN", timeout_ms=3000, scroll_attempts=20, direction="up")
            if ui.platform == "ios":
                # Ensure button 3 sits comfortably above the iOS home indicator before tapping.
                ui.scroll_down(multiplier=1)
                time.sleep(0.3)
            ui.click_text("3. Send signed proof to Master over LAN", timeout_ms=12000, scroll_attempts=16)
            time.sleep(2.5)
            if ui.platform == "ios":
                if ui.find_node("Signed proof sent", timeout_ms=2500, scroll_attempts=14, direction="up"):
                    break
            else:
                if ui.find_node("Signed proof sent", timeout_ms=3000, scroll_attempts=0) or \
                   ui.find_node("Signed proof uploaded", timeout_ms=1500, scroll_attempts=0) or \
                   ui.find_node("4. Fetch Master approval over LAN", timeout_ms=1500, scroll_attempts=4, direction="down"):
                    break
            print(f"[client:{ui.platform}] Send signed proof attempt {proof_try + 1} retrying...", flush=True)
        ui.screenshot("cross_os_client", "client_proof_sent", "Client sent signed possession proof over LAN")
        relay.publish_phase(ph("client_proof_sent"), {"sent": True})

        # 5. Fetch Master approval over LAN -> verify and retain original Master
        relay.wait_phase(ph("master_approval_sent"), timeout=300.0)
        time.sleep(1.0)
        for app_try in range(8):
            if ui.find_node("Verify and retain this original Master", timeout_ms=1500, scroll_attempts=0) or \
               ui.find_node("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=1500, scroll_attempts=0):
                break
            if not ui.find_node("4. Fetch Master approval over LAN", timeout_ms=4000, scroll_attempts=6, direction="down") and \
               not ui.find_node("4. Fetch Master approval over LAN", timeout_ms=2500, scroll_attempts=14, direction="up"):
                break
            ui.click_text("4. Fetch Master approval over LAN", timeout_ms=12000, scroll_attempts=14)
            time.sleep(3.0)
            if ui.find_node("Complete original approval", timeout_ms=2500, scroll_attempts=0) or \
               ui.find_node("Original approval", timeout_ms=2000, scroll_attempts=0) or \
               ui.find_node("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=4000, scroll_attempts=12, direction="down") or \
               ui.find_node("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=3000, scroll_attempts=12, direction="up"):
                break
            print(f"[client:{ui.platform}] Fetch approval attempt {app_try + 1} waiting for review...", flush=True)

        if ui.platform == "macos":
            for _ in range(12):
                ui.scroll_down(multiplier=8)
                time.sleep(0.05)
        for verify_try in range(4):
            if ui.platform == "ios":
                if not ui.find_node("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=2500, scroll_attempts=16, direction="up"):
                    ui.find_node("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=2500, scroll_attempts=16, direction="down")
            ui.click_text("I reviewed this exact original Master, challenge and approval/root document", timeout_ms=12000, scroll_attempts=20)
            time.sleep(0.5)
            ui.click_text("Verify and retain this original Master", timeout_ms=10000, scroll_attempts=10)
            time.sleep(3.5)
            if not ui.find_node("Verify and retain this original Master", timeout_ms=2000, scroll_attempts=0):
                break
            print(f"[client:{ui.platform}] Verify and retain still visible after attempt {verify_try + 1}; retrying...", flush=True)
        ui.screenshot("cross_os_client", "client_approval_verified", "Client verified and retained original Master approval")
        relay.publish_phase(ph("client_approval_fetched"), {"fetched": True})

    ui.record_step("cross_os_client", "ukk1_over_lan_pairing", open_client_setup_and_pair)

    def connect_lan_and_transact():
        host_info = relay.wait_phase("master_lan_host_ready", timeout=540.0)
        rpc_host = host_info["host"]
        rpc_port = str(host_info["rpc_port"])

        if ui.platform == "windows":
            _windows_probe_and_ensure_single_nic(client_local_ip, "before_client_connect", rpc_host, rpc_port)
        elif ui.platform in ("macos", "ios"):
            _macos_probe_and_ensure_single_nic(client_local_ip, "before_client_connect", rpc_host, rpc_port)

        # Scroll back up to LocalSetupLanSection and attach as Branch business operations Client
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

        # Choose full Branch business operations + pristine device & employee custody initialization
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
        if not connected and ui.platform == "windows":
            _windows_probe_and_ensure_single_nic(client_local_ip, "after_client_fail", rpc_host, rpc_port)
        elif not connected and ui.platform in ("macos", "ios"):
            _macos_probe_and_ensure_single_nic(client_local_ip, "after_client_fail", rpc_host, rpc_port)
        assert connected, \
            f"[client:{ui.platform}] LAN Client did not confirm connection to Master {rpc_host}:{rpc_port}"
        ui.screenshot("cross_os_client", "client_lan_connected", f"Client attached to Master {rpc_host}:{rpc_port} over LAN")

        # Return to Device choices -> Employee sign-in / existing branch (operational POS over LAN!)
        ui.click_text("Device choices", timeout_ms=10000, scroll_attempts=24, direction="up")
        time.sleep(1.0)
        if ui.find_node("Back to device choices", timeout_ms=3000):
            ui.click_text("Back to device choices", timeout_ms=8000, scroll_attempts=3)
            time.sleep(1.0)
        ui.click_text("Employee sign-in / existing branch", timeout_ms=12000, scroll_attempts=6)
        time.sleep(1.0)
        if ui.find_node("Choose your workspace", timeout_ms=4000) or ui.find_node("Sign in to your branch", timeout_ms=2000):
            ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
            time.sleep(1.0)
        # In 3-way+ multi-client runs, both clients attach over LAN simultaneously, then serialize
        # Argon2id employee authentication by slot so they do not contend on Master's auth slot.
        if client_count > 1 and client_slot > 1:
            relay.wait_phase(_phase("client_signed_in", client_count, client_slot - 1), timeout=240.0)
        safe_enter_any(ui, ["Account", "Login", "Employee login", "Username"], host_info["employee_login"], scroll_attempts=4)
        ui.fill_password("Password", host_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=4)
        ui.click_text("Sign in", timeout_ms=10000, scroll_attempts=4)
        # Wait up to 150s for either live POS workspace OR explicit active-session / unresolved replacement prompt.
        # Use ONE tree_snapshot per poll tick so iOS AXE (3-4s/snapshot) polls every ~4s instead of ~32s.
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
            if any(m in blob for m in ("Sell", "Orders", "Cash drawer", "Catalog & prices", "Sign out")):
                signed_in = True
                break
            if "Checking your account" in blob:
                # Argon2id sign-in still in flight (fields disabled); wait for server response!
                time.sleep(1.2)
                continue
            if replace_retries < 3 and any(m in blob for m in ("Another session exists", "is unresolved", "session limit was reached")):
                replace_retries += 1
                print(f"[client:{ui.platform}] Detected active-session/unresolved replacement prompt; confirming ({replace_retries}/3)...", flush=True)
                # Scroll back to top of SignInScreen so Password sits above the Replace checkbox before fill_password
                for _ in range(4):
                    ui.scroll_up(multiplier=2)
                    time.sleep(0.15)
                # EntryScreens.submit() resets secret="" and explicitDeviceMove=false on every submit, so re-enter both!
                ui.fill_password("Password", host_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=6)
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
                ui.fill_password("Password", host_info["employee_pass"], secret_index=0, secret_count=1, scroll_attempts=6)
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

        # Navigate live operational workspaces on the remote Client
        for nav_label, slug in (
            ("Sell", "client_sell_register_en"),
            ("Orders", "client_orders_en"),
            ("Cash drawer", "client_cash_drawer_en"),
            ("Stock", "client_stock_en"),
        ):
            if safe_click_any(ui, [nav_label], timeout_ms=3000, scroll_attempts=3):
                time.sleep(0.8)
                ui.screenshot("cross_os_client", slug, f"Remote Client {nav_label} live over LAN")

        # Network drop & recovery check
        relay.publish_phase(ph("client_ready_for_fault_test"), {"ready": True})
        relay.wait_phase("network_offline_active", timeout=120.0)
        time.sleep(2.0)
        ui.screenshot("cross_os_client", "client_during_network_outage", "Client during simulated network outage")
        relay.wait_phase("network_restored", timeout=120.0)
        time.sleep(3.0)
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
        app_ids=args.app_ids,
        ios_axe_path=args.ios_axe_path,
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
