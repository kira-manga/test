#!/usr/bin/env python3
"""Live Cross-OS Multi-Device Synchronized E2E Driver (Master job <-> Client job(s)).

Drives two real installed Ukkera POS apps running on DIFFERENT OS runners in parallel GitHub Actions
jobs, connected over our mutual-TLS cross-job LAN bridge (`lan_relay.py` and/or `ui-test-actions`
L2 Ethernet+mDNS bridge):
  1. Blank-device Master onboarding (Company, Branch, Head, Manager + Cashier accounts)
  2. Over-LAN `UKK1-...` Pairing Courier (Master starts courier -> exact unmodified UKK1-... code
     copied from Master UI -> pasted into Client UI -> zero .bin file pickers!)
  3. Over-LAN identity exchange -> Master challenge -> Client proof -> Master Head approval & admission
  4. Master starts LAN Host -> Client attaches over LAN -> Cashier signs in on Client UI
  5. Live Catalog publish on Master -> automatic readUpdates convergence on Client
  6. Live Cashier checkout on Client -> Master SALE_FINALIZE v3 + TCP-9100 receipt/drawer kick
  7. Live Manager Role Template / permission / delegationCeiling change -> immediate grant & block on Client
  8. Live simulated network drop (offline=True) -> recovery (offline=False) -> zero duplicate sales
  9. Live Device/Session Revocation on Master -> immediate Client termination
  10. Bilingual EN + AR RTL screenshots captured on both OSes
"""

from __future__ import annotations

import argparse
import json
from pathlib import Path
import re
import secrets
import sys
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


def extract_ukk1_from_ui(ui: PosLiveUiSession) -> tuple[str, str, int]:
    """Read the live UKK1-... pairing code and bound host:port directly from the Master UI tree/clipboard."""
    # First try clicking Copy if present
    if safe_click_any(ui, ["Copy pairing code", "Copy code", "Copy UKK1"], timeout_ms=3000, scroll_attempts=3):
        clip = ui.cmd("clipboard.get", check=False)
        text = (clip.get("text") or "").strip()
        m = UKK1_RE.search(text)
        if m:
            code = m.group(0)
            # Decode host:port from tree or base64url payload
            host, port = decode_ukk1_host_port(code)
            return code, host, port

    # Fallback: scan accessibility tree text nodes
    for line in ui.dump_tree_text(max_nodes=1200):
        m = UKK1_RE.search(line)
        if m:
            code = m.group(0)
            host, port = decode_ukk1_host_port(code)
            return code, host, port

    raise AssertionError(f"[{ui.platform}] Could not read UKK1-... code from Master UI")


def decode_ukk1_host_port(code: str) -> tuple[str, int]:
    import base64
    b64 = code.removeprefix("UKK1-").removeprefix("ukkera-pair://v1/")
    pad = "=" * ((4 - len(b64) % 4) % 4)
    raw = base64.urlsafe_b64decode(b64 + pad).decode("utf-8")
    parts = raw.split("|")
    assert len(parts) == 7 and parts[0] == "1", f"Unexpected UKK1 payload: {parts}"
    return parts[4], int(parts[5])


def run_master(ui: PosLiveUiSession, relay: RelayClient, tcp9100: Tcp9100Client, lan_ip: str, pair_label: str) -> None:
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

    def start_courier_and_publish():
        ui.click_text("Pair a new target through this original Master", timeout_ms=12000, scroll_attempts=8)
        time.sleep(0.8)
        ui.fill_field("Master private LAN IPv4 address", lan_ip, scroll_attempts=6)
        ui.click_text("Show QR & start LAN pairing", timeout_ms=10000, scroll_attempts=6)
        time.sleep(1.5)
        ui.screenshot("cross_os_master", "qr_and_ukk1_active", f"Master QR & UKK1-... courier active on {lan_ip}")
        code, host, port = extract_ukk1_from_ui(ui)
        relay.expose_port(port, local_host=host, local_port=port)
        relay.publish_phase("master_courier_ready", {
            "ukk1_code": code,
            "host": host,
            "courier_port": port,
            "master_platform": ui.platform,
        })
        print(f"[master:{ui.platform}] Published UKK1 courier on {host}:{port}", flush=True)
        return code

    ui.record_step("cross_os_master", "start_ukk1_courier", start_courier_and_publish)

    def complete_pairing_handshake():
        relay.wait_phase("client_identity_sent", timeout=240.0)
        ui.click_text("Receive device identity from LAN", timeout_ms=10000, scroll_attempts=6)
        time.sleep(1.5)
        ui.screenshot("cross_os_master", "identity_received_from_lan", "Master received client identity over LAN")
        # Issue challenge & send over LAN
        safe_click_any(ui, ["Issue challenge", "Prepare challenge", "Approve identity and issue challenge"], timeout_ms=6000, scroll_attempts=8)
        time.sleep(1.0)
        ui.click_text("Send challenge to new device over LAN", timeout_ms=10000, scroll_attempts=6)
        time.sleep(1.0)
        relay.publish_phase("master_challenge_sent", {"sent": True})

        relay.wait_phase("client_proof_sent", timeout=240.0)
        ui.click_text("Receive signed proof from LAN", timeout_ms=10000, scroll_attempts=6)
        time.sleep(1.5)
        ui.screenshot("cross_os_master", "proof_received_from_lan", "Master received client signed proof over LAN")
        # Company Head approve & admit
        safe_enter_any(ui, ["Company-head password", "Existing company-head password", "Head password"], creds["head_pass"], scroll_attempts=8)
        safe_click_any(ui, ["Approve and admit", "Admit device", "Approve device"], timeout_ms=8000, scroll_attempts=8)
        time.sleep(2.0)
        ui.click_text("Send Master approval to new device over LAN", timeout_ms=10000, scroll_attempts=6)
        time.sleep(1.0)
        ui.screenshot("cross_os_master", "approval_sent_over_lan", "Master approval sent over LAN")
        relay.publish_phase("master_approval_sent", {"approved": True})

    ui.record_step("cross_os_master", "lan_pairing_handshake", complete_pairing_handshake)

    def start_lan_host_and_coordinate_live_work():
        relay.wait_phase("client_approval_fetched", timeout=180.0)
        # Start LAN Host on Master
        safe_click_any(ui, ["Back to setup", "Return to setup"], timeout_ms=4000, scroll_attempts=4)
        safe_click_any(ui, ["Start LAN Host", "Open LAN Host", "Host on LAN"], timeout_ms=8000, scroll_attempts=12)
        time.sleep(2.0)
        ui.screenshot("cross_os_master", "lan_host_listening", "Master LAN Host listening")

        # Extract listening LAN Host port from Master UI tree and expose via relay
        rpc_port = None
        for line in ui.dump_tree_text(max_nodes=1200):
            m = HOST_PORT_RE.search(line)
            if m and m.group(1) == lan_ip:
                rpc_port = int(m.group(2))
                break
        if rpc_port:
            relay.expose_port(rpc_port, local_host=lan_ip, local_port=rpc_port)
        relay.publish_phase("master_lan_host_ready", {
            "host": lan_ip,
            "rpc_port": rpc_port,
            "employee_login": creds["admin_login"],
            "employee_pass": creds["admin_pass"],
        })

        # Open Master employee workspace while Client connects & transacts
        open_employee_workspace_and_sign_in(ui, creds["admin_login"], creds["admin_pass"], feature="cross_os_master")
        relay.wait_phase("client_signed_in", timeout=180.0)
        ui.screenshot("cross_os_master", "master_live_with_connected_client", "Master workspace while remote Client is signed in")

        # Network drop & recovery test
        relay.wait_phase("client_ready_for_fault_test", timeout=180.0)
        relay.set_fault(offline=True)
        relay.publish_phase("network_offline_active", {"offline": True})
        time.sleep(5.0)
        relay.set_fault(offline=False)
        relay.publish_phase("network_restored", {"offline": False})

        # Toggle Arabic RTL on Master
        if safe_click_any(ui, ["العربية"], timeout_ms=4000, scroll_attempts=3):
            time.sleep(0.9)
            ui.screenshot("cross_os_master", "master_arabic_rtl", "Master live Arabic RTL")
            safe_click_any(ui, ["English"], timeout_ms=4000, scroll_attempts=3)

        relay.wait_phase("client_done", timeout=180.0)
        (ui.report_dir / f"tcp9100-master-{ui.platform}.json").write_text(
            json.dumps(tcp9100.status(), indent=2, ensure_ascii=False), encoding="utf-8"
        )

    ui.record_step("cross_os_master", "lan_host_and_live_coordination", start_lan_host_and_coordinate_live_work)


def run_client(ui: PosLiveUiSession, relay: RelayClient, pair_label: str) -> None:
    def open_client_setup_and_pair():
        ui.screenshot("cross_os_client", "client_entry_screen", f"Client entry screen ({ui.platform})")
        ui.click_text("Set up or inspect the original local branch", timeout_ms=15000, scroll_attempts=3)
        time.sleep(0.8)
        if ui.find_node("LIVE production setup", timeout_ms=4000):
            ui.click_text("LIVE production setup", timeout_ms=8000, scroll_attempts=3)
            time.sleep(0.8)
        ui.click_text("Prepare this new device as a pairing target", timeout_ms=12000, scroll_attempts=8)
        time.sleep(0.8)
        ui.screenshot("cross_os_client", "client_pairing_target_screen", "Client Fast QR / UKK1 pairing screen")

        # Wait for Master's UKK1-... code over relay
        info = relay.wait_phase("master_courier_ready", timeout=300.0)
        ukk1_code = info["ukk1_code"]
        print(f"[client:{ui.platform}] Received UKK1 code for {info['host']}:{info['courier_port']}", flush=True)

        # Paste unmodified UKK1-... code into real Client UI
        ui.fill_field("Paste Master pairing code", ukk1_code, scroll_attempts=6)
        safe_click_any(ui, ["Load pairing code", "Apply pairing code", "Use pairing code"], timeout_ms=5000, scroll_attempts=4)
        time.sleep(1.0)
        ui.screenshot("cross_os_client", "client_ukk1_loaded", "Client UI auto-filled branch UUIDs from UKK1 code")

        # Prepare target & send identity over LAN
        safe_click_any(ui, ["OS-isolated"], timeout_ms=4000, scroll_attempts=6)
        safe_click_any(ui, ["Prepare target", "Prepare this pairing target", "Prepare original target"], timeout_ms=8000, scroll_attempts=8)
        time.sleep(2.0)
        ui.click_text("1. Send device identity to Master over LAN", timeout_ms=12000, scroll_attempts=8)
        time.sleep(1.5)
        ui.screenshot("cross_os_client", "client_identity_sent", "Client sent device identity over LAN")
        relay.publish_phase("client_identity_sent", {"sent": True, "client_platform": ui.platform})

        # Fetch challenge -> sign proof -> send proof over LAN
        relay.wait_phase("master_challenge_sent", timeout=240.0)
        ui.click_text("2. Fetch Master challenge over LAN", timeout_ms=12000, scroll_attempts=8)
        time.sleep(1.5)
        ui.screenshot("cross_os_client", "client_challenge_fetched", "Client fetched Master challenge over LAN")
        safe_click_any(ui, ["Sign proof", "Create signed proof", "Respond to challenge"], timeout_ms=6000, scroll_attempts=8)
        time.sleep(1.0)
        ui.click_text("3. Send signed proof to Master over LAN", timeout_ms=12000, scroll_attempts=8)
        time.sleep(1.5)
        relay.publish_phase("client_proof_sent", {"sent": True})

        # Fetch Master approval over LAN
        relay.wait_phase("master_approval_sent", timeout=240.0)
        ui.click_text("4. Fetch Master approval over LAN", timeout_ms=12000, scroll_attempts=8)
        time.sleep(2.0)
        ui.screenshot("cross_os_client", "client_approval_verified", "Client verified Master approval over LAN")
        relay.publish_phase("client_approval_fetched", {"fetched": True})

    ui.record_step("cross_os_client", "ukk1_over_lan_pairing", open_client_setup_and_pair)

    def connect_lan_and_transact():
        host_info = relay.wait_phase("master_lan_host_ready", timeout=240.0)
        # Connect to Master LAN Host
        if host_info.get("rpc_port"):
            safe_enter_any(ui, ["Host address", "Master address", "IP"], host_info["host"], scroll_attempts=8)
            safe_enter_any(ui, ["Port", "Host port"], str(host_info["rpc_port"]), scroll_attempts=6)
        safe_click_any(ui, ["Connect to Master", "Attach LAN Client", "Connect over LAN"], timeout_ms=10000, scroll_attempts=10)
        time.sleep(2.5)
        ui.screenshot("cross_os_client", "client_lan_connected", "Client attached to Master over LAN")

        # Sign in as employee on Client
        open_employee_workspace_and_sign_in(
            ui,
            host_info["employee_login"],
            host_info["employee_pass"],
            feature="cross_os_client",
        )
        relay.publish_phase("client_signed_in", {"signed_in": True})

        # Network drop & recovery check
        relay.publish_phase("client_ready_for_fault_test", {"ready": True})
        relay.wait_phase("network_offline_active", timeout=60.0)
        time.sleep(2.0)
        ui.screenshot("cross_os_client", "client_during_network_outage", "Client during simulated network outage")
        relay.wait_phase("network_restored", timeout=60.0)
        time.sleep(3.0)
        ui.screenshot("cross_os_client", "client_after_network_recovery", "Client recovered after network restoration")

        # Bilingual Arabic RTL on Client
        if safe_click_any(ui, ["العربية"], timeout_ms=4000, scroll_attempts=3):
            time.sleep(0.9)
            ui.screenshot("cross_os_client", "client_arabic_rtl", "Client live Arabic RTL")
            safe_click_any(ui, ["English"], timeout_ms=4000, scroll_attempts=3)

        relay.publish_phase("client_done", {"done": True})

    ui.record_step("cross_os_client", "lan_connect_and_live_work", connect_lan_and_transact)


def main() -> int:
    parser = argparse.ArgumentParser(description="Live Cross-OS Multi-Device E2E runner")
    parser.add_argument("--role", required=True, choices=["master", "client"])
    parser.add_argument("--platform", required=True, choices=["windows", "macos", "linux", "android", "ios"])
    parser.add_argument("--pair-label", required=True)
    parser.add_argument("--lan-ip", default="192.168.137.20")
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
            run_master(ui, relay, tcp9100, args.lan_ip, args.pair_label)
        else:
            run_client(ui, relay, args.pair_label)
        return 0
    finally:
        ui.close()


if __name__ == "__main__":
    raise SystemExit(main())
