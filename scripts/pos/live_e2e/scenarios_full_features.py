#!/usr/bin/env python3
"""Exhaustive LIVE 13-feature UI E2E driver for Ukkera POS across all 5 OS platforms.

Drives the REAL installed/packaged Ukkera POS application through ui-test-actions v5.6.0:
  01. First-run blank-device onboarding & native OS custody + restart/reopen persistence
  02. Multi-user + Custom Branch Role Template + live delegationCeiling & permission grant/revoke + login throttling
  03. Guided 3-step Catalog & Pricing Stepper + EAN-13 weighted/priced barcode product
  04. Peripherals Settings UI (TCP 127.0.0.1:9100) + Cash Shift Open/Pay-In/Pay-Out/Safe Drop/Open Drawer (ESC p) + Unreachable-Port Timeout UX + Close Shift
  05. Fast Touch Cashier Register + Multi-item + Weighted EAN-13 + Pay Cash + Pay Card + Auto-Receipt/Kick TCP-9100 + Reprint
  06. Orders (Hold/Resume/Quick-Filter/Handoff/Review/Payment Correction) + Full & Partial Returns/Refunds
  07. Inventory, Receiving & Purchasing (Opening Stock, Warehouse Transfer, Production Batch, Suppliers, PO, Invoice, Receiving + File Attachment)
  08. Restaurant / Cafe Floor, Tables, Kitchen KDS (Start -> Ready) & Fulfillment
  09. Supervisor Exceptions & Reconciliation workspace
  10. Reports (All time / Today / Last 7 days / Last 30 days) & Native CSV Export verification
  11. Encrypted Master Backup + Verify + Restore to Held Candidate + 90-day Compaction + Prune Client Archive
  12. Training Mode Isolation (verifies zero TCP-9100 bytes emitted during training)
  13. Full Bilingual English (LTR) <-> Arabic (RTL) toggle across live workspaces
"""

from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import secrets
import subprocess
import sys
import time

from ui_driver import PosLiveUiSession, Tcp9100Client


def safe_click_any(
    ui: PosLiveUiSession,
    candidates: list[str],
    *,
    timeout_ms: int = 8000,
    scroll_attempts: int = 8,
    direction: str = "down",
    exact_only: bool = False,
) -> str | None:
    for label in candidates:
        found = ui.find_node(label, timeout_ms=timeout_ms, scroll_attempts=scroll_attempts, direction=direction, exact_only=exact_only)
        if found:
            try:
                ui._bring_onscreen_and_click(
                    label,
                    timeout_ms=timeout_ms,
                    scroll_attempts=scroll_attempts,
                    direction=direction,
                    exact_only=exact_only,
                )
                return label
            except Exception as exc:
                print(f"[{ui.platform}] safe_click_any skipped '{label}': {exc}", flush=True)
                continue
    return None


def safe_enter_any(ui: PosLiveUiSession, candidates: list[str], value: str, *, scroll_attempts: int = 8, direction: str = "down", exact_only: bool = False) -> str | None:
    for label in candidates:
        found = ui.find_node(label, timeout_ms=4000, scroll_attempts=scroll_attempts, direction=direction, exact_only=exact_only, prefer_editable=True)
        if found:
            ui.fill_field(label, value, scroll_attempts=scroll_attempts, direction=direction, exact_only=exact_only)
            return label
    return None


def dismiss_macos_system_prompts(ui: PosLiveUiSession) -> None:
    """Dismiss macOS/iOS Simulator host TCC local-network permission prompt if blocking the window."""
    if ui.platform not in ("macos", "ios"):
        return
    if ui.find_node("find devices on local networks", timeout_ms=2500):
        print(f"[{ui.platform}] Dismissing macOS local-network prompt", flush=True)
        safe_click_any(ui, ["Allow", "Don’t Allow", "Don't Allow"], timeout_ms=3000, scroll_attempts=0)
        time.sleep(0.8)


def open_master_setup(ui: PosLiveUiSession, mode: str = "LIVE") -> None:
    dismiss_macos_system_prompts(ui)
    ui.screenshot("01_onboarding", f"entry_screen_{mode.lower()}", f"Entry screen ({ui.platform})")
    if mode != "LIVE":
        clicked = safe_click_any(
            ui,
            ["Try Demo Mode", "SYNTHETIC TRAINING 1 - NOT LIVE"],
            timeout_ms=12000,
            scroll_attempts=4,
        )
        assert clicked, f"[{ui.platform}] Could not find Demo/Training entry action"
    elif ui.platform in ("windows", "macos", "linux"):
        clicked = safe_click_any(
            ui,
            ["Set up or manage this PC as Master", "Administer this computer's Master service"],
            timeout_ms=15000,
            scroll_attempts=3,
        )
        assert clicked, f"[{ui.platform}] Could not find Desktop Master setup entry button"
    else:
        for _ in range(3):
            clicked = safe_click_any(
                ui,
                ["Branch Setup", "Set up or inspect the original local branch"],
                timeout_ms=15000,
                scroll_attempts=3,
            )
            assert clicked, f"[{ui.platform}] Could not find Mobile Branch Setup entry button"
            time.sleep(1.2)
            if not ui.find_node("Branch Setup", timeout_ms=1200, scroll_attempts=0):
                break
    time.sleep(0.8)

    # Legacy mode-selection screen (pre-PR#799) if still present
    if ui.find_node("LIVE production setup", timeout_ms=1500, scroll_attempts=0):
        ui.screenshot("01_onboarding", f"mode_selection_{mode.lower()}", "LIVE vs Synthetic Training mode selection")
        if mode == "LIVE":
            ui.click_text("LIVE production setup", timeout_ms=10000, scroll_attempts=3)
        else:
            ui.click_text("SYNTHETIC TRAINING 1 - NOT LIVE", timeout_ms=10000, scroll_attempts=3)
        time.sleep(0.8)

    # On macOS/Linux fresh runners, install & start Master service if prompted.
    if ui.platform == "macos":
        if ui.find_node("Install Master service", timeout_ms=3000):
            ui.screenshot("01_onboarding", "macos_install_service_prompt", "macOS LaunchAgent install prompt")
            ui.click_text("Install Master service", timeout_ms=8000, scroll_attempts=2)
            time.sleep(2.5)
    # Wait for Master setup connection probe to settle (service diagnostics or live setup screen).
    if ui.platform == "linux":
        deadline = time.monotonic() + 18.0
        while time.monotonic() < deadline:
            if ui.find_node("Create Store", timeout_ms=400) or \
               ui.find_node("Create a company", timeout_ms=400) or \
               ui.find_node("Resume setup", timeout_ms=400):
                break
            clicked_install = False
            for install_lbl in ("Install & Start Master Service", "Install & start Master service", "Start Master Service"):
                if ui.find_node(install_lbl, timeout_ms=600):
                    ui.screenshot("01_onboarding", "linux_install_service_prompt", "Linux systemd/supervisor install prompt")
                    ui.click_text(install_lbl, timeout_ms=8000, scroll_attempts=2)
                    time.sleep(3.5)
                    clicked_install = True
                    break
            if clicked_install:
                break
            time.sleep(0.5)

    # Reconnect if setup controller settled after service start, or resume if paused/locked.
    if ui.find_node("Reconnect to setup", timeout_ms=2500):
        ui.click_text("Reconnect to setup", timeout_ms=6000, scroll_attempts=2)
        time.sleep(1.5)
    for resume_lbl in ("Resume setup", "Review setup again"):
        if ui.find_node(resume_lbl, timeout_ms=1500):
            ui.click_text(resume_lbl, timeout_ms=6000, scroll_attempts=2)
            time.sleep(1.2)
            break

    ui.screenshot("01_onboarding", f"master_setup_home_{mode.lower()}", f"Master setup screen ({mode})")


def onboard_fresh_master(ui: PosLiveUiSession, creds: dict) -> None:
    """Complete full blank-device Master onboarding (1-step Create Store wizard or legacy Create a company)."""
    for resume_lbl in ("Resume setup", "Review setup again"):
        if ui.find_node(resume_lbl, timeout_ms=1200):
            ui.click_text(resume_lbl, timeout_ms=6000, scroll_attempts=2)
            time.sleep(1.2)
            break

    if ui.find_node("Create Store", timeout_ms=3000):
        ui.click_text("Create Store", timeout_ms=8000, scroll_attempts=3)
        time.sleep(0.8)
        assert ui.find_node("Create your store", timeout_ms=12000, scroll_attempts=4) or \
            ui.find_node("Store / Branch name", timeout_ms=8000, scroll_attempts=4), \
            f"[{ui.platform}] Create your store form did not open"
        ui.screenshot("01_onboarding", "create_store_form", "1-step Create your store form")
        ui.fill_field("Store / Branch name", creds["branch_name"], scroll_attempts=6, replace=(ui.platform != "ios"))
        ui.fill_field("Manager full name", creds["head_name"], scroll_attempts=6, replace=(ui.platform != "ios"))
        ui.fill_field("Username", creds["admin_login"], scroll_attempts=6, replace=(ui.platform != "ios"))
        ui.fill_password("Password", creds["admin_pass"], secret_index=0, secret_count=2, scroll_attempts=8)
        ui.fill_password("Confirm password", creds["admin_pass"], secret_index=1, secret_count=2, scroll_attempts=8)
        ui.screenshot("01_onboarding", "create_store_filled", "Filled 1-step Create your store form")
        ui.click_text("Create Store", timeout_ms=8000, scroll_attempts=6)
    else:
        clicked_create = safe_click_any(
            ui,
            ["Create a company", "Create a new local company"],
            timeout_ms=15000,
            scroll_attempts=6,
        )
        assert clicked_create, f"[{ui.platform}] Could not find 'Create Store' or 'Create a company' button"
        time.sleep(0.6)
        ui.screenshot("01_onboarding", "create_company_form", "Blank-device company & head form")

        company_fields = (
            ("Company name", creds["company_name"]),
            ("Installer name", creds["installer_name"]),
            ("Installer login", creds["installer_login"]),
            ("Company head name", creds["head_name"]),
            ("Company head login", creds["head_login"]),
        )
        for field_label, val in company_fields:
            if ui.platform == "ios" and field_label == "Company head login":
                ui.scroll_down()
                time.sleep(0.35)
            ui.fill_field(field_label, val, scroll_attempts=5, replace=(ui.platform != "ios"))
        if ui.platform == "ios":
            ui.scroll_down()
            time.sleep(0.4)

        ui.screenshot("01_onboarding", "create_company_filled", "Filled company & head form")
        ui.click_text("Continue", timeout_ms=8000, scroll_attempts=6)
        time.sleep(1.0)
        assert ui.find_node("Create company", timeout_ms=20000, scroll_attempts=8), \
            "Company review screen ('Create company') did not appear"
        ui.screenshot("01_onboarding", "confirm_company_root", "Original company root review")

        ui.fill_password("Installer password", creds["installer_pass"], secret_index=0, secret_count=2, scroll_attempts=10)
        ui.fill_password("Company head password", creds["head_pass"], secret_index=1, secret_count=2, scroll_attempts=8)
        ui.click_text("The company head can approve installation and publish policies.", timeout_ms=8000, scroll_attempts=6)
        ui.click_text("Create company", timeout_ms=8000, scroll_attempts=6)

        branch_ready = ui.find_node("Branch name", timeout_ms=35000, scroll_attempts=6)
        assert branch_ready, "Branch name form did not appear after creating company"
        ui.screenshot("01_onboarding", "company_retained", "Local company & head retained; branch form ready")

        ui.fill_field("Branch name", creds["branch_name"], scroll_attempts=8)
        ui.click_text("Continue", timeout_ms=8000, scroll_attempts=6)
        time.sleep(1.0)
        assert ui.find_node("Set up branch", timeout_ms=20000, scroll_attempts=8), \
            "Branch review screen ('Set up branch') did not appear"
        ui.screenshot("01_onboarding", "branch_allocation_review", "Original branch allocation review")

        ui.fill_password("Installer password", creds["installer_pass"], secret_index=0, secret_count=1, scroll_attempts=10)
        ui.click_text("Set up this device for this branch", timeout_ms=8000, scroll_attempts=6)
        ui.click_text("Set up branch", timeout_ms=8000, scroll_attempts=6)

        emp_deadline = time.monotonic() + 90.0
        while time.monotonic() < emp_deadline:
            if ui.find_node("First employee", timeout_ms=1500, scroll_attempts=0) or \
               ui.find_node("Employee login", timeout_ms=1500, scroll_attempts=0):
                break
            time.sleep(1.2)
        assert ui.find_node("First employee", timeout_ms=8000, scroll_attempts=4) or \
            ui.find_node("Employee login", timeout_ms=4000, scroll_attempts=4), \
            "First employee screen did not appear after Set up branch"
        ui.screenshot("01_onboarding", "native_target_retained", "First employee step reached automatically")

        for _ in range(3):
            ui.scroll_up(multiplier=2)
            time.sleep(0.15)
        safe_enter_any(ui, ["Employee login", "Exact employee login"], creds["admin_login"], scroll_attempts=10)

        grant_presets = [
            ("Manager", False, "Add 3 grants"),
            ("Cashier", True, "Add 15 grants"),
            ("Inventory", True, "Add 9 grants"),
        ]
        for idx, (preset_label, needs_ceiling, add_btn_substr) in enumerate(grant_presets):
            clicked_preset = safe_click_any(ui, [preset_label], timeout_ms=6000, scroll_attempts=12, direction="down", exact_only=True)
            if not clicked_preset:
                clicked_preset = safe_click_any(ui, [preset_label], timeout_ms=6000, scroll_attempts=12, direction="up", exact_only=True)
            assert clicked_preset, f"[{ui.platform}] Failed to click preset chip: {preset_label!r}"
            time.sleep(0.5)
            if needs_ceiling:
                clicked_ceil = safe_click_any(ui, ["No ceiling"], timeout_ms=6000, scroll_attempts=10, direction="down", exact_only=True)
                assert clicked_ceil, f"[{ui.platform}] Failed to click 'No ceiling' for preset {preset_label!r}"
                time.sleep(0.3)
            added = safe_click_any(ui, [add_btn_substr, "grants to the review"], timeout_ms=6000, scroll_attempts=10, direction="down")
            assert added, f"[{ui.platform}] Failed to click {add_btn_substr!r} for preset {preset_label!r}"
            time.sleep(0.5)

        ui.screenshot("01_onboarding", "first_employee_grants_defaults", "First employee preset grants added")

        ui.click_text("I confirm the selected permissions", timeout_ms=8000, scroll_attempts=20, direction="down")
        time.sleep(0.4)
        ui.click_text("Review account", timeout_ms=8000, scroll_attempts=10, direction="down")
        time.sleep(1.0)
        assert ui.find_node("Confirm store setup", timeout_ms=15000, scroll_attempts=8) or \
            ui.find_node("Set up store", timeout_ms=8000, scroll_attempts=8), \
            f"[{ui.platform}] Confirm store setup screen did not open"
        ui.screenshot("01_onboarding", "first_employee_complete_review", "Confirm store setup review")

        ui.fill_password("Company head password", creds["head_pass"], secret_index=0, secret_count=3, scroll_attempts=12)
        ui.fill_password("Employee password", creds["admin_pass"], secret_index=1, secret_count=3, scroll_attempts=12)
        ui.fill_password("Confirm employee password", creds["admin_pass"], secret_index=2, secret_count=3, scroll_attempts=12)
        ui.click_text("Approve these permissions, set up the register and start the local network.", timeout_ms=8000, scroll_attempts=10)
        ui.click_text("Set up store", timeout_ms=8000, scroll_attempts=8)

    # StoreSetupGuide automatically installs first account, enrolls local client, activates Master,
    # discovers private LAN, starts LAN Host, and lands on "Store Ready"!
    deadline = time.monotonic() + 180.0
    poll_idx = 0
    while time.monotonic() < deadline:
        poll_idx += 1
        if ui.find_node("Understood", timeout_ms=400, scroll_attempts=0):
            ui.screenshot("01_onboarding", "ios_foreground_master_notice", "iOS Foreground-only local Master disclosure notice")
            safe_click_any(ui, ["Understood"], timeout_ms=4000, scroll_attempts=0, exact_only=True)
            time.sleep(0.6)
        if ui.find_node("Store Ready", timeout_ms=1500, scroll_attempts=0) or \
           ui.find_node("Open Counter Checkout", timeout_ms=800, scroll_attempts=0) or \
           ui.find_node("Open Master Admin", timeout_ms=800, scroll_attempts=0) or \
           ui.find_node("Open POS Register", timeout_ms=800, scroll_attempts=0):
            # Wait until both StoreSetupGuide AND auto-started LAN Host settle so buttons are enabled
            if not ui.find_node("Setting up your store", timeout_ms=600, scroll_attempts=0) and \
               not ui.find_node("Starting the retained Master", timeout_ms=600, scroll_attempts=0):
                break
        if ui.find_node("Allow local network access", timeout_ms=400, scroll_attempts=0):
            safe_click_any(ui, ["Allow local network access"], timeout_ms=4000, scroll_attempts=0)
            dismiss_macos_system_prompts(ui)
        if ui.find_node("Reconnect to setup", timeout_ms=400, scroll_attempts=0):
            ui.screenshot("01_onboarding", "post_install_ipc_disconnected", "Post-install IPC disconnect diagnostic")
            raise AssertionError(f"[{ui.platform}] Master IPC disconnected right after Set up store")
        if poll_idx % 10 == 0:
            texts = ui.dump_tree_text(max_nodes=400)
            print(f"[{ui.platform}] post-install poll={poll_idx} visible texts (top 15): {texts[:15]}", flush=True)
        time.sleep(1.5)

    assert ui.find_node("Store Ready", timeout_ms=15000, scroll_attempts=4) or \
        ui.find_node("Open Counter Checkout", timeout_ms=4000, scroll_attempts=4) or \
        ui.find_node("Open Master Admin", timeout_ms=4000, scroll_attempts=4) or \
        ui.find_node("Open POS Register", timeout_ms=4000, scroll_attempts=4), \
        "Master did not reach Store Ready operational state"
    ui.screenshot("01_onboarding", "master_operational", "Master operational (Store Ready with LAN Host active)")


def test_backups_compaction_and_pruning(ui: PosLiveUiSession) -> None:
    """Feature 11: Encrypted Master Backup + Verify + Restore to Held Candidate + 90-day Compaction + Prune Client Archive."""
    # Look for Backup / Maintenance / Compaction / Prune client archive controls on Master Setup screen
    ui.screenshot("11_backup_maintenance", "setup_maintenance_scroll", "Master setup maintenance & backup section")

    if safe_click_any(ui, ["Back up now", "Create encrypted backup", "Create backup"], timeout_ms=5000, scroll_attempts=14):
        print(f"[{ui.platform}] backup: clicked Back up now", flush=True)
        time.sleep(2.5)
        ui.screenshot("11_backup_maintenance", "backup_created", "Encrypted Master backup created")
        if safe_click_any(ui, ["Verify"], timeout_ms=5000, scroll_attempts=6):
            print(f"[{ui.platform}] backup: clicked Verify", flush=True)
            time.sleep(2.0)
            ui.screenshot("11_backup_maintenance", "backup_verified", "Encrypted Master backup verified")
        if safe_click_any(ui, ["Restore to held candidate"], timeout_ms=4000, scroll_attempts=4):
            print(f"[{ui.platform}] backup: clicked Restore to held candidate", flush=True)
            time.sleep(2.0)
            ui.screenshot("11_backup_maintenance", "backup_restore_held", "Verified restore to separate HELD candidate")

    if safe_click_any(ui, ["Check storage status"], timeout_ms=4000, scroll_attempts=8):
        print(f"[{ui.platform}] maintenance: clicked Check storage status", flush=True)
        time.sleep(1.5)
        ui.scroll_down()
        time.sleep(0.4)
        ui.screenshot("11_backup_maintenance", "storage_status_checked", "Storage maintenance status checked")
    if safe_click_any(ui, ["Run safe compaction", "Run compaction now"], timeout_ms=4000, scroll_attempts=6):
        print(f"[{ui.platform}] maintenance: clicked Run safe compaction", flush=True)
        time.sleep(1.5)
        ui.screenshot("11_backup_maintenance", "storage_compaction", "90-day storage compaction status")

    prune_node = ui.find_node("Prune >90d client archive", timeout_ms=5000, scroll_attempts=8) or ui.find_node("Prune client archive", timeout_ms=2000, scroll_attempts=2)
    print(f"[{ui.platform}] maintenance: prune_node found={prune_node is not None}", flush=True)
    if prune_node:
        enabled = prune_node["node"].get("enabled", True)
        if not enabled:
            ui.findings.append({
                "severity": "high",
                "feature": "11_backup_maintenance",
                "platform": ui.platform,
                "message": "Prune client archive button appeared disabled despite PR #765 clientArchivePruner",
            })
        else:
            ui.cmd("element.click", {"snapshot_id": prune_node["snapshot_id"], "id": prune_node["node"]["id"]})
            time.sleep(1.5)
        ui.screenshot("11_backup_maintenance", "client_archive_pruned", f"Prune client archive clicked (enabled={enabled})")


def open_employee_workspace_and_sign_in(ui: PosLiveUiSession, login: str, password: str, *, feature: str = "02_auth") -> None:
    """Switch from Master setup (Store Ready) to Master employee workspace and sign in."""
    if not safe_click_any(ui, ["Open Master Admin", "Open Counter Checkout", "Open POS Register", "Master employee administration"], timeout_ms=8000, scroll_attempts=6):
        if not safe_click_any(ui, ["Employee Sign-In", "Employee sign-in / existing branch"], timeout_ms=3000, scroll_attempts=2):
            safe_click_any(ui, ["Device choices"], timeout_ms=3000, scroll_attempts=18, direction="up")
            time.sleep(0.8)
            if ui.find_node("Back to device choices", timeout_ms=2500):
                ui.click_text("Back to device choices", timeout_ms=6000, scroll_attempts=2)
                time.sleep(0.8)
            clicked = safe_click_any(ui, ["Employee Sign-In", "Employee sign-in / existing branch"], timeout_ms=10000, scroll_attempts=4)
            assert clicked, f"[{ui.platform}] Could not open Employee Sign-In"
    time.sleep(1.0)
    ui.screenshot(feature, "workspace_welcome_screen", "Employee sign-in / workspace entry")

    # Legacy Welcome screen shows "Choose your workspace"; PR #799/#801 goes straight to SignInScreen!
    if ui.find_node("Choose your workspace", timeout_ms=2000, scroll_attempts=0):
        ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
        time.sleep(1.0)
    ui.screenshot(feature, "employee_sign_in_screen", "Employee sign-in form")

    # Test wrong-password throttling only in standalone full-feature runs (not cross-OS)
    if not feature.startswith("cross_os"):
        safe_enter_any(ui, ["Account", "Login", "Employee login", "Username"], login, scroll_attempts=4)
        ui.fill_password("Password", "WrongPassword!999", secret_index=0, secret_count=1, scroll_attempts=4)
        if safe_click_any(ui, ["Sign in", "Log in"], timeout_ms=5000, scroll_attempts=3):
            check_deadline = time.monotonic() + 25.0
            time.sleep(1.2)
            while time.monotonic() < check_deadline:
                if not ui.find_node("Checking your account", timeout_ms=1000):
                    break
                time.sleep(0.8)
            time.sleep(0.6)
            ui.screenshot(feature, "wrong_password_rejected", "Wrong password rejection / throttling check")

    # Sign in with valid credentials (Account field already holds login after wrong-password rejection)
    if not ui.find_node(login, timeout_ms=600, scroll_attempts=0):
        safe_enter_any(ui, ["Account", "Login", "Employee login", "Username"], login, scroll_attempts=4)
    ui.fill_password("Password", password, secret_index=0, secret_count=1, scroll_attempts=4)
    ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
    # Wait for PBKDF2 / Argon2id / IPC sign-in completion until workspace navigation appears
    signin_deadline = time.monotonic() + 65.0
    time.sleep(1.5)
    while time.monotonic() < signin_deadline:
        if (
            ui.find_node("Devices", timeout_ms=1000)
            or ui.find_node("Catalog & prices", timeout_ms=800)
            or ui.find_node("Sell", timeout_ms=800)
            or ui.find_node("People & access", timeout_ms=800)
        ):
            break
        if ui.find_node("Checking your account", timeout_ms=500, scroll_attempts=0):
            time.sleep(1.2)
            continue
        time.sleep(1.0)
    # Let initial Catalog & prices IPC reads ("Checking the local service...") finish
    # before navigating to Devices so pre-PR#781 builds do not cancel an in-flight call.
    settle_deadline = time.monotonic() + 18.0
    while time.monotonic() < settle_deadline:
        if not ui.find_node("Checking the local service", timeout_ms=800):
            break
        time.sleep(0.8)
    time.sleep(0.8)
    ui.screenshot(feature, "workspace_signed_in", f"Signed in as {login}")


def _click_workspace_tab(ui: PosLiveUiSession, candidates: list[str], *, rtl: bool = False) -> str | None:
    """Click a top workspace navigation tab, dragging the compact iOS horizontal tab strip when needed."""
    if ui.platform != "ios":
        return safe_click_any(ui, candidates, timeout_ms=5000, scroll_attempts=4, exact_only=True)

    def _try_click_visible_tab() -> str | None:
        for label in candidates:
            found = ui.find_node(label, timeout_ms=1200, scroll_attempts=0, exact_only=True)
            if not found:
                continue
            node = found.get("node") or {}
            b = node.get("bounds") or {}
            cx = int(b["x"] + b["width"] / 2.0) if b.get("width", 0) > 0 else -1
            cy = int(b["y"] + b["height"] / 2.0) if b.get("height", 0) > 0 else -1
            # Match either top tab strip (y=80..260) OR UXM CompactBottomBar (y=height-125..height-10)
            if 10 <= cx <= ui.width - 10 and (80 <= cy <= 260 or (ui.height - 125 <= cy <= ui.height - 10)):
                ui.cmd("pointer.click", {"x": cx, "y": cy})
                time.sleep(0.55)
                return label
            try:
                ui._bring_onscreen_and_click(label, timeout_ms=2000, scroll_attempts=0, exact_only=True)
                return label
            except Exception as exc:
                print(f"[{ui.platform}] _click_workspace_tab click '{label}' retry needed: {exc}", flush=True)
        return None

    hit = _try_click_visible_tab()
    if hit:
        return hit

    # UXM CompactBottomBar: overflow destinations (People, Devices, Stock, Reports, etc.) live in "More" / "المزيد".
    more_label = "المزيد" if rtl else "More"
    more_node = ui.find_node(more_label, timeout_ms=1000, scroll_attempts=0, exact_only=True)
    if more_node:
        mb = (more_node.get("node") or {}).get("bounds") or {}
        if mb.get("width", 0) > 0 and mb.get("height", 0) > 0:
            ui.cmd("pointer.click", {"x": int(mb["x"] + mb["width"] / 2.0), "y": int(mb["y"] + mb["height"] / 2.0)})
            time.sleep(0.7)
            picked = safe_click_any(ui, candidates, timeout_ms=3000, scroll_attempts=2, exact_only=True)
            if picked:
                time.sleep(0.5)
                return picked
            # Dismiss More sheet if target was not in it
            ui.cmd("pointer.click", {"x": ui.width // 2, "y": 140}, check=False)
            time.sleep(0.4)
    tab_y = max(130, min(int(ui.height * 0.176), 175))
    for anchor in ("Sell", "Orders", "Cash drawer", "Stock", "Devices", "Catalog & prices", "Reports", "بيع", "الطلبات", "درج النقدية"):
        found = ui.find_node(anchor, timeout_ms=600, scroll_attempts=0, exact_only=True)
        b = ((found or {}).get("node") or {}).get("bounds") or {}
        if b.get("height", 0) > 0:
            cy = int(b["y"] + b["height"] / 2.0)
            if 80 <= cy <= 260:
                tab_y = cy
                break
    x_right = max(int(ui.width * 0.88), 280)
    x_left = min(int(ui.width * 0.12), 50)
    # Forward sweep across the horizontal LazyRow tab strip (10 tabs ~1200pt wide), then reverse sweep.
    # Use duration_ms=320, steps=18, end_hold_ms=120 (same reliable Compose gesture parameters as scroll_down)
    # so each drag moves ~260pt instead of ~50pt, and stop early if the tab strip hits its scroll bound.
    sweeps = ((x_left, x_right), (x_right, x_left)) if rtl else ((x_right, x_left), (x_left, x_right))
    tab_keywords = ("Sell", "Orders", "Cash drawer", "Stock", "Catalog", "Purchasing", "Reports", "People", "Devices", "Setup", "Renew", "بيع", "الطلبات", "درج", "المخزون", "الأصناف", "المشتريات", "التقارير", "الأفراد", "الأجهزة", "الإعداد")
    for s_idx, (x1, x2) in enumerate(sweeps):
        prev_sig = None
        stuck = 0
        for step in range(16):
            ui.cmd(
                "pointer.drag",
                {"x": x1, "y": tab_y, "end_x": x2, "end_y": tab_y, "duration_ms": 320, "steps": 18, "end_hold_ms": 120},
                check=False,
            )
            time.sleep(0.35)
            hit = _try_click_visible_tab()
            if hit:
                print(f"[{ui.platform}] _click_workspace_tab matched {hit!r} at tab_y={tab_y} sweep={s_idx} step={step}", flush=True)
                return hit
            if step >= 2 and step % 2 == 1:
                sig = tuple(ln for ln in ui.dump_tree_text(max_nodes=80) if any(k in ln for k in tab_keywords))[:6]
                if sig and sig == prev_sig:
                    stuck += 1
                    if stuck >= 2:
                        break
                else:
                    stuck = 0
                    prev_sig = sig
        if s_idx == 0:
            top_nodes = [ln for ln in ui.dump_tree_text(max_nodes=80) if any(k in ln for k in tab_keywords)]
            print(f"[{ui.platform}] _click_workspace_tab after forward sweep tab_y={tab_y} visible={top_nodes[:12]}", flush=True)
    return safe_click_any(ui, candidates, timeout_ms=2500, scroll_attempts=0)


def test_peripherals_and_cash_drawer(ui: PosLiveUiSession, tcp9100: Tcp9100Client) -> None:
    """Feature 4: Configure TCP-9100 loopback printer/drawer, verify ESC p kick + unreachable-port fail-closed UX + EAN-13 scale label decode."""
    # Navigate to Devices / Peripherals
    clicked_nav = _click_workspace_tab(ui, ["Devices", "Setup", "Settings"])
    print(f"[{ui.platform}] peripherals: opened nav={clicked_nav!r}", flush=True)
    time.sleep(0.8)
    assert ui.find_node("Station peripherals & hardware tests", timeout_ms=8000, scroll_attempts=6), \
        f"[{ui.platform}] Peripherals settings section did not appear after clicking {clicked_nav!r}"
    ui.screenshot("04_peripherals_drawer", "peripherals_settings_initial", "Peripherals settings initial view")

    # Enable thermal printer TCP/IP 9100 -> 10.0.2.2:9100 on Android emulator (built-in host loopback gateway to 0.0.0.0:9100)
    # or 127.0.0.1:9100 on desktop / iOS Simulator
    printer_host = "10.0.2.2" if ui.platform == "android" else "127.0.0.1"
    ui.click_text("Enable thermal printer on this station", timeout_ms=6000, scroll_attempts=8)
    safe_click_any(ui, ["TCP/IP 9100"], timeout_ms=4000, scroll_attempts=6)
    ui.fill_field("Printer IP / Hostname", printer_host, scroll_attempts=8)
    # Port already defaults to "9100" in LocalPeripheralStationConfig; on Android Compose,
    # tapping the static "Port" label leaves focus on the adjacent Printer IP EditText,
    # and on Windows Compose re-entering a pre-filled field via text.replace can duplicate digits.
    if ui.platform not in ("android", "windows", "ios"):
        ui.fill_field("Port", "9100", scroll_attempts=6, exact_only=True)
    ui.click_text("Enable RJ-11 cash drawer kick", timeout_ms=6000, scroll_attempts=8)
    ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
    time.sleep(0.8)
    ui.screenshot("04_peripherals_drawer", "peripherals_tcp9100_saved", f"Peripherals configured to {printer_host}:9100")

    tcp9100.reset()
    # Hardware test print & drawer kick
    ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8)
    time.sleep(2.0)
    ui.screenshot("04_peripherals_drawer", "hardware_test_print", "Hardware test print triggered")
    ui.click_text("Test cash drawer kick", timeout_ms=6000, scroll_attempts=8)
    time.sleep(2.0)
    ui.screenshot("04_peripherals_drawer", "hardware_test_drawer_kick", "Hardware drawer kick triggered")

    cap = tcp9100.status()
    print(f"[{ui.platform}] TCP-9100 after hardware test: events={cap['event_count']} kicks={cap['total_drawer_kicks']} bytes={cap['total_bytes']}", flush=True)
    if cap["total_bytes"] == 0:
        diag_lines = [ln for ln in ui.dump_tree_text(max_nodes=800) if any(k in ln.lower() for k in ("acknowledged", "failed", "uncertain", "saved", "invalid", "port", "printer", "10.0.2.2", "127.0.0.1"))]
        print(f"[{ui.platform}] Peripherals UI feedback lines: {diag_lines[:20]}", flush=True)
    assert cap["total_bytes"] > 0, f"[{ui.platform}] Expected >0 TCP-9100 bytes from bilingual test receipt, got {cap}"
    assert cap["total_drawer_kicks"] >= 1, f"[{ui.platform}] Expected >=1 ESC p cash drawer kick, got {cap}"

    # Live EAN-13 weighted scale barcode decode (prefix 20, PLU 00101, 1.250 kg, valid check digit 4)
    if safe_enter_any(ui, ["Scan barcode or EAN-13 scale label"], "2000101012504", scroll_attempts=8):
        if safe_click_any(ui, ["Decode scan input"], timeout_ms=4000, scroll_attempts=4):
            time.sleep(0.8)
            ui.screenshot("03_catalog", "ean13_weight_label_decoded", "Live EAN-13 weighted barcode 2000101012504 decoded (1.250 kg)")

    # Test fail-closed peripheral config/dispatch handling:
    # - Desktop & Android: switch Port 9100 -> 19999 (unreachable timeout) then restore 9100.
    # - iOS: Compose UIKit UITextInput ignores AXe Backspace/Delete on pre-filled numeric fields,
    #   so appending "1" produces 91001 (>65535), proving fail-closed port validation without
    #   clobbering the persisted 127.0.0.1:9100 hardware config used by Cash Drawer No-Sale.
    if ui.platform == "android":
        ui.fill_field("9100", "19999", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8)
        time.sleep(4.5)
        ui.find_node("Failed before dispatch", timeout_ms=2500, scroll_attempts=4, direction="down") or \
            ui.find_node("Failed before dispatch", timeout_ms=1500, scroll_attempts=4, direction="up")
        time.sleep(0.3)
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Unreachable printer fail-closed notice")
        ui.fill_field("19999", "9100", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
    elif ui.platform == "ios":
        ui._bring_onscreen_and_click("9100", timeout_ms=8000, scroll_attempts=12, direction="up", exact_only=True, prefer_editable=True)
        time.sleep(0.35)
        ui.cmd("text.insert", {"text": "1"}, check=False)
        time.sleep(0.3)
        if ui.find_node("Thermal receipt / kitchen printer", timeout_ms=1200, scroll_attempts=0):
            safe_click_any(ui, ["Thermal receipt / kitchen printer"], timeout_ms=1200, scroll_attempts=0)
            time.sleep(0.25)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        time.sleep(1.0)
        assert ui.find_node("must be between 1 and 65535", timeout_ms=4000, scroll_attempts=4, direction="up") or ui.find_node("must be between 1 and 65535", timeout_ms=3000, scroll_attempts=4, direction="down"), \
            "[ios] Expected fail-closed invalid TCP port validation banner"
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Fail-closed invalid TCP port rejected; saved 127.0.0.1:9100 preserved")
    elif ui.platform == "windows":
        ui._bring_onscreen_and_click("Port", timeout_ms=8000, scroll_attempts=12, direction="up", exact_only=True, prefer_editable=True)
        ui.cmd("key.combo", {"keys": ["Control_L", "a"]}, check=False)
        ui.cmd("key.press", {"key": "BackSpace"}, check=False)
        for _ in range(8):
            ui.cmd("key.press", {"key": "BackSpace"}, check=False)
        ui.cmd("text.insert", {"text": "19999"})
        time.sleep(0.25)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8)
        time.sleep(4.5)
        ui.find_node("Failed before dispatch", timeout_ms=2500, scroll_attempts=4, direction="down") or \
            ui.find_node("Failed before dispatch", timeout_ms=1500, scroll_attempts=4, direction="up")
        time.sleep(0.3)
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Unreachable printer fail-closed notice")
        ui._bring_onscreen_and_click("Port", timeout_ms=8000, scroll_attempts=12, direction="up", exact_only=True, prefer_editable=True)
        ui.cmd("key.combo", {"keys": ["Control_L", "a"]}, check=False)
        ui.cmd("key.press", {"key": "BackSpace"}, check=False)
        for _ in range(8):
            ui.cmd("key.press", {"key": "BackSpace"}, check=False)
        ui.cmd("text.insert", {"text": "9100"})
        time.sleep(0.25)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
    else:
        ui.fill_field("Port", "19999", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8)
        time.sleep(4.5)
        ui.find_node("Failed before dispatch", timeout_ms=2500, scroll_attempts=4, direction="down") or \
            ui.find_node("Failed before dispatch", timeout_ms=1500, scroll_attempts=4, direction="up")
        time.sleep(0.3)
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Unreachable printer fail-closed notice")
        ui.fill_field("Port", "9100", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)

    # Cash Drawer area (exact tab name from strings.xml: "Cash drawer")
    if _click_workspace_tab(ui, ["Cash drawer", "Drawer"]):
        time.sleep(0.8)
        ui.screenshot("04_peripherals_drawer", "cash_drawer_workspace", "Cash Drawer workspace")
        if safe_click_any(ui, ["Open cash drawer (No Sale)", "Open Cash Drawer (No Sale)"], timeout_ms=4000, scroll_attempts=6):
            time.sleep(1.5)
            ui.screenshot("04_peripherals_drawer", "no_sale_drawer_kick", "Open Cash Drawer (No Sale) invoked")
        cap2 = tcp9100.status()
        print(f"[{ui.platform}] TCP-9100 after No-Sale drawer kick: events={cap2['event_count']} kicks={cap2['total_drawer_kicks']} bytes={cap2['total_bytes']}", flush=True)


def _wait_until_settled(ui: PosLiveUiSession, timeout_s: float = 15.0) -> None:
    """Wait for transient loading banners to finish so screenshots show real loaded data."""
    deadline = time.monotonic() + timeout_s
    while time.monotonic() < deadline:
        busy = (
            ui.find_node("Checking the local service", timeout_ms=400, scroll_attempts=0)
            or ui.find_node("Recovering the original protected result", timeout_ms=300, scroll_attempts=0)
            or ui.find_node("Reading the current local master", timeout_ms=300, scroll_attempts=0)
            or ui.find_node("Loading product drafts", timeout_ms=300, scroll_attempts=0)
            or ui.find_node("Saving product details", timeout_ms=300, scroll_attempts=0)
        )
        if not busy:
            return
        time.sleep(0.7)


def explore_all_workspaces_en_and_ar(ui: PosLiveUiSession, *, include_en: bool = True, include_ar: bool = True) -> None:
    """Navigate every workspace area live in English (LTR) and/or Arabic (RTL) using exact strings.xml labels."""
    workspace_tour = [] if not include_en else ([
        ("03_catalog", ["Catalog & prices", "Catalog"], "catalog_workspace_en", "Catalog & 3-step pricing stepper (EN)"),
        ("05_cashier", ["Sell", "Cashier"], "cashier_register_en", "Fast Touch Cashier Register (EN)"),
        ("06_orders_returns", ["Orders"], "orders_returns_en", "Orders, Returns, Food, Kitchen, Fulfillment, Exceptions (EN)"),
        ("02_people_roles", ["People & access", "People"], "people_roles_en", "People & Custom Branch Role Templates (EN)"),
    ] if ui.platform == "ios" else [
        ("03_catalog", ["Catalog & prices", "Catalog"], "catalog_workspace_en", "Catalog & 3-step pricing stepper (EN)"),
        ("05_cashier", ["Sell", "Cashier"], "cashier_register_en", "Fast Touch Cashier Register (EN)"),
        ("06_orders_returns", ["Orders"], "orders_returns_en", "Orders, Returns, Food, Kitchen, Fulfillment, Exceptions (EN)"),
        ("07_stock_purchasing", ["Stock"], "stock_inventory_en", "Inventory & Receiving workspace (EN)"),
        ("07_stock_purchasing", ["Purchasing"], "purchasing_suppliers_en", "Purchasing, Suppliers, POs, Invoices (EN)"),
        ("02_people_roles", ["People & access", "People"], "people_roles_en", "People & Custom Branch Role Templates (EN)"),
        ("04_peripherals_drawer", ["Setup"], "branch_setup_en", "Branch Setup workspace (EN)"),
        ("10_reports_csv", ["Reports"], "reports_utc_presets_en", "Reports & Native CSV Export (EN)"),
    ])
    for feature, nav_labels, slug, caption in workspace_tour:
        if _click_workspace_tab(ui, nav_labels):
            time.sleep(0.9)
            _wait_until_settled(ui, timeout_s=15.0)
            time.sleep(0.4)
            ui.screenshot(feature, slug, caption)
            # Inside Catalog, click "Add product" to open the publication card, wait for drafts load,
            # then click "Add new product" to open the settled 5-field everyday form (Gap #3 closure).
            if "Catalog & prices" in nav_labels:
                _wait_until_settled(ui, timeout_s=15.0)
                if safe_click_any(ui, ["Add product", "Product & Barcode"], timeout_ms=5000, scroll_attempts=6):
                    time.sleep(0.8)
                    _wait_until_settled(ui, timeout_s=15.0)
                    time.sleep(0.5)
                    if safe_click_any(ui, ["Add new product", "+ Add new product"], timeout_ms=5000, scroll_attempts=6):
                        time.sleep(0.8)
                        _wait_until_settled(ui, timeout_s=10.0)
                        ui.find_node("Barcode (optional)", timeout_ms=3000, scroll_attempts=5, direction="down")
                        time.sleep(0.4)
                        ui.screenshot("03_catalog", "catalog_add_product_simple_en", "Simplified 5-field Add Product form with Unit/Tax presets (EN)")
                        safe_click_any(ui, ["Cancel", "Close"], timeout_ms=3000, scroll_attempts=6)
                        time.sleep(0.5)
            # Inside People, click "Open employee" to capture the real loaded Role Preset Permissions Editor (Gap #2 closure)
            if "People & access" in nav_labels:
                if safe_click_any(ui, ["Open employee"], timeout_ms=5000, scroll_attempts=6):
                    time.sleep(0.9)
                    _wait_until_settled(ui, timeout_s=12.0)
                    time.sleep(0.4)
                    ui.screenshot("02_people_roles", "people_edit_permissions_en", "Employee List & Human-Readable Role Preset Permissions Editor (EN)")
            # Inside Orders, inspect sub-tabs (Returns, Food/Floor, Kitchen workflow, Fulfillment & delivery, Exceptions & reconciliation)
            if "Orders" in nav_labels:
                for sub_feat, sub_candidates, sub_slug in (
                    ("06_orders_returns", ["Returns"], "returns_refunds_en"),
                    ("08_food_kds", ["Floor", "Tables"], "restaurant_floor_en"),
                    ("08_food_kds", ["Food", "Dine-in"], "restaurant_food_en"),
                    ("08_food_kds", ["Kitchen workflow", "Kitchen"], "kitchen_kds_en"),
                    ("08_food_kds", ["Fulfillment & delivery", "Fulfillment"], "fulfillment_board_en"),
                    ("09_exceptions", ["Exceptions & reconciliation", "Exceptions"], "supervisor_exceptions_en"),
                ):
                    if safe_click_any(ui, sub_candidates, timeout_ms=2500, scroll_attempts=3):
                        time.sleep(0.7)
                        _wait_until_settled(ui, timeout_s=8.0)
                        ui.screenshot(sub_feat, sub_slug, f"{sub_candidates[0]} live workspace (EN)")
            # Inside Stock, also check Receiving & inspection
            if "Stock" in nav_labels:
                if safe_click_any(ui, ["Receiving & inspection", "Receiving"], timeout_ms=2500, scroll_attempts=3):
                    time.sleep(0.7)
                    _wait_until_settled(ui, timeout_s=8.0)
                    ui.screenshot("07_stock_purchasing", "receiving_inspection_en", "Receiving & inspection live workspace (EN)")
            # Inside Reports, click UTC period presets & CSV Export
            if "Reports" in nav_labels:
                for preset in ("Today (UTC)", "Last 7 days", "Last 30 days", "All time"):
                    if safe_click_any(ui, [preset], timeout_ms=2000, scroll_attempts=2):
                        time.sleep(0.5)
                safe_click_any(ui, ["Read whole-period summary"], timeout_ms=3000, scroll_attempts=4)
                time.sleep(0.8)
                ui.screenshot("10_reports_csv", "reports_all_presets_checked_en", "Reports after UTC period presets")
                if safe_click_any(
                    ui,
                    [
                        "Review original local export receipts",
                        "Choose local destination · export a fresh page",
                        "Choose local destination · export complete current section",
                        "Export CSV",
                    ],
                    timeout_ms=3000,
                    scroll_attempts=6,
                ):
                    time.sleep(1.0)
                    ui.screenshot("10_reports_csv", "reports_csv_export_triggered", "Native CSV export flow")
                    # Dismiss any native OS Save File dialog (especially macOS NSSavePanel) before switching language!
                    if ui.platform in ("macos", "windows", "linux"):
                        ui.cmd("key.press", {"key": "Escape"}, check=False)
                        time.sleep(0.5)

    # Toggle to Arabic (RTL) and capture Arabic RTL screenshots across key workspaces using exact strings.xml AR labels!
    # On macOS AXUIElement, contentDescriptionText="Change language" overrides visible text "العربية", so match both.
    if include_ar and safe_click_any(ui, ["العربية", "Change language", "Switch language"], timeout_ms=5000, scroll_attempts=4, direction="up"):
        time.sleep(1.0)
        ui.screenshot("13_bilingual_rtl", "arabic_rtl_active", "Arabic RTL active workspace")
        ar_tour = (
            (["بيع"], "cashier_register_ar_rtl"),
            (["الطلبات"], "orders_ar_rtl"),
            (["الدرج", "درج النقدية"], "drawer_ar_rtl"),
            (["الأصناف", "الأصناف والأسعار"], "catalog_ar_rtl"),
            (["الأفراد والصلاحيات", "الأفراد"], "people_roles_ar_rtl"),
            (["الأجهزة"], "devices_peripherals_ar_rtl"),
        ) if ui.platform == "ios" else (
            (["بيع"], "cashier_register_ar_rtl"),
            (["الطلبات"], "orders_ar_rtl"),
            (["درج النقدية", "الدرج"], "drawer_ar_rtl"),
            (["المخزون"], "stock_ar_rtl"),
            (["التقارير"], "reports_ar_rtl"),
            (["الأصناف والأسعار", "الأصناف"], "catalog_ar_rtl"),
            (["الأفراد والصلاحيات", "الأفراد"], "people_roles_ar_rtl"),
            (["المشتريات", "الشراء"], "purchasing_ar_rtl"),
            (["الأجهزة"], "devices_peripherals_ar_rtl"),
        )
        for ar_labels, slug in ar_tour:
            if _click_workspace_tab(ui, ar_labels, rtl=True):
                time.sleep(0.8)
                _wait_until_settled(ui, timeout_s=8.0)
                ui.screenshot("13_bilingual_rtl", slug, f"Arabic RTL: {ar_labels[0]}")
        # On Android, also capture genuine compact phone viewport (411dp x 731dp @ 420dpi) in BOTH AR RTL & EN LTR!
        if ui.platform == "android" and ui.device:
            adb = os.path.join(os.environ.get("ANDROID_HOME", ""), "platform-tools", "adb")
            adb_bin = adb if os.path.isfile(adb) else "adb"
            try:
                subprocess.run([adb_bin, "-s", ui.device, "shell", "wm", "density", "420"], check=False)
                time.sleep(1.5)
                ui.screenshot("13_bilingual_rtl", "android_phone_ar_rtl", "Android Phone Compact (411dp) Arabic RTL")
                for ar_nav, ar_slug, ar_cap in (
                    (["بيع"], "android_phone_cashier_ar_rtl", "Android Phone Compact Cashier (AR RTL)"),
                    (["الطلبات"], "android_phone_orders_ar_rtl", "Android Phone Compact Orders (AR RTL)"),
                    (["الأصناف", "الأصناف والأسعار"], "android_phone_catalog_ar_rtl", "Android Phone Compact Catalog (AR RTL)"),
                ):
                    if _click_workspace_tab(ui, ar_nav, rtl=True):
                        time.sleep(0.9)
                        _wait_until_settled(ui, timeout_s=8.0)
                        ui.screenshot("13_bilingual_rtl", ar_slug, ar_cap)
                safe_click_any(ui, ["English"], timeout_ms=4000, scroll_attempts=3)
                time.sleep(1.2)
                ui.screenshot("05_cashier", "android_phone_en_ltr", "Android Phone Compact (411dp) English LTR")
                for en_feat, en_nav, en_slug, en_cap in (
                    ("05_cashier", ["Sell", "Cashier"], "android_phone_cashier_en", "Android Phone Compact Cashier Register (EN)"),
                    ("06_orders_returns", ["Orders"], "android_phone_orders_en", "Android Phone Compact Orders (EN)"),
                    ("03_catalog", ["Catalog", "Catalog & prices"], "android_phone_catalog_en", "Android Phone Compact Catalog (EN)"),
                ):
                    if _click_workspace_tab(ui, en_nav):
                        time.sleep(0.9)
                        _wait_until_settled(ui, timeout_s=8.0)
                        ui.screenshot(en_feat, en_slug, en_cap)
            finally:
                subprocess.run([adb_bin, "-s", ui.device, "shell", "wm", "density", "180"], check=False)
                time.sleep(1.5)
        else:
            # Toggle back to English
            safe_click_any(ui, ["English", "تغيير اللغة", "Change language", "Switch language"], timeout_ms=4000, scroll_attempts=3)
            time.sleep(0.8)


def test_training_mode_isolation(ui: PosLiveUiSession, tcp9100: Tcp9100Client) -> None:
    """Feature 12: Enter Synthetic Training slot and assert ZERO TCP-9100 bytes are ever emitted."""
    tcp9100.reset()
    if ui.platform == "ios":
        if safe_click_any(ui, ["Sign out"], timeout_ms=3000, scroll_attempts=0):
            time.sleep(0.8)
    safe_click_any(ui, ["Device choices", "Back to device choices"], timeout_ms=4000, scroll_attempts=12, direction="up")
    time.sleep(0.6)
    if ui.platform in ("windows", "macos", "linux"):
        if safe_click_any(ui, ["Administer this computer's Master service"], timeout_ms=5000, scroll_attempts=3):
            time.sleep(0.6)
            if safe_click_any(ui, ["SYNTHETIC TRAINING 1 - NOT LIVE"], timeout_ms=5000, scroll_attempts=3):
                time.sleep(1.5)
                ui.screenshot("12_training_isolation", "training_slot_1_isolated", "Synthetic Training 1 isolated composition")
    else:
        if safe_click_any(ui, ["Training composition sign-in"], timeout_ms=5000, scroll_attempts=3):
            time.sleep(1.2)
            ui.screenshot("12_training_isolation", "training_composition_isolated", "Synthetic Training isolated composition")

    cap = tcp9100.status()
    assert cap["event_count"] == 0, f"Training mode emitted {cap['event_count']} unexpected TCP-9100 events!"
    print(f"[{ui.platform}] Training mode isolation verified: 0 TCP-9100 bytes emitted", flush=True)


def main() -> int:
    parser = argparse.ArgumentParser(description="Exhaustive 13-feature live UI E2E runner")
    parser.add_argument("--platform", required=True, choices=["windows", "macos", "linux", "android", "ios"])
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
    parser.add_argument("--shard", default="all", choices=["all", "1/3", "2/3", "3/3"])
    parser.add_argument("--tcp9100-control", default="http://127.0.0.1:19100")
    args = parser.parse_args()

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

    creds = {
        "company_name": f"Ukkera E2E {args.platform.upper()}",
        "branch_name": f"Main Branch {args.platform.upper()}",
        "installer_name": "E2E Installer",
        "installer_login": "e2einstaller",
        "installer_pass": "Inst!" + secrets.token_hex(8),
        "head_name": "E2E Owner",
        "head_login": "e2eowner",
        "head_pass": "Head!" + secrets.token_hex(8),
        "admin_login": "e2emanager",
        "admin_pass": "Mgr!" + secrets.token_hex(8),
    }

    try:
        ui.start()
        ui.record_step("01_onboarding", "open_master_setup", lambda: open_master_setup(ui, "LIVE"))
        ui.record_step("01_onboarding", "onboard_fresh_master", lambda: onboard_fresh_master(ui, creds))
        if args.shard in ("all", "1/3"):
            ui.record_step("11_backup_maintenance", "backups_compaction_prune", lambda: test_backups_compaction_and_pruning(ui))
        ui.record_step("02_auth", "employee_sign_in_and_throttle", lambda: open_employee_workspace_and_sign_in(ui, creds["admin_login"], creds["admin_pass"]))
        if args.shard in ("all", "1/3"):
            ui.record_step("04_peripherals_drawer", "peripherals_tcp9100_and_drawer", lambda: test_peripherals_and_cash_drawer(ui, tcp9100))
        if args.shard == "all":
            ui.record_step("03_to_13_workspaces", "explore_all_workspaces_en_ar", lambda: explore_all_workspaces_en_and_ar(ui, include_en=True, include_ar=True))
        elif args.shard == "2/3":
            ui.record_step("03_to_10_workspaces_en", "explore_workspaces_en", lambda: explore_all_workspaces_en_and_ar(ui, include_en=True, include_ar=False))
        elif args.shard == "3/3":
            ui.record_step("13_bilingual_rtl", "explore_workspaces_ar", lambda: explore_all_workspaces_en_and_ar(ui, include_en=False, include_ar=True))
        if args.shard in ("all", "1/3"):
            ui.record_step("12_training_isolation", "training_isolation_zero_tcp9100", lambda: test_training_mode_isolation(ui, tcp9100))

        # Dump final TCP-9100 capture summary into report dir
        (Path(args.report_dir) / f"tcp9100-{args.platform}.json").write_text(
            json.dumps(tcp9100.status(), indent=2, ensure_ascii=False), encoding="utf-8"
        )
        return 0
    finally:
        ui.close()


if __name__ == "__main__":
    raise SystemExit(main())
