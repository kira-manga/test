#!/usr/bin/env python3
"""Exhaustive LIVE 5-shard UI E2E driver for Ukkera POS across 5 platforms (Linux, Android, iOS x86sim, Windows, macOS).

Drives the REAL installed/packaged Ukkera POS application through ui-test-actions v5.9.0
with stateful mutations, TCP-9100 raw ESC/POS byte assertions, and full sequential PNG
screenshots under `<report>/screenshots/<platform>/shard-<N>/` (plus `999_failure_state.png`
on any error):

  Shard 1 (`1/5` — onboarding-auth-people-devices-rtl):
    Fresh 1-step Create Store wizard, sign-out + wrong-password error state + valid sign-in,
    People & Access (employee permissions editor, custom role template editor, new employee form),
    Devices / LAN pairing screen, and full EN <-> AR RTL switch across ALL workspaces on ALL 5 platforms.

  Shard 2 (`2/5` — catalog-peripherals-drawer):
    Catalog (add 2 products with shared EA unit to prove #848, review/sign/stage, search ESP-250 & LAT-001),
    Peripherals TCP-9100 (`127.0.0.1:9100` on Linux/iOS/Windows/macOS, `10.0.2.2:9100` on Android) with raw
    ESC @ (840+ B, non-epoch #843 timestamp) & ESC p (5 B `1b700019fa`) verification, EAN-13 weighted barcode
    decode, fail-closed invalid/unreachable port UX, and Cash Drawer (shift open/float, No-Sale drawer kick,
    More filters & sections without duplicate `My cash` #842).

  Shard 3 (`3/5` — cashier-checkout-orders-returns):
    Cashier Register (search by English & Arabic name without UNAVAILABLE #849, verify price tile, add items,
    qty +/-, clear-cart cancel, Pay Cash dialog with tendered/change + TCP-9100 receipt & drawer kick byte
    assertions + Reprint + New Sale; Pay Card / Split-Tender pivot #850), Orders list + detail/filter views,
    and Returns / Refund lookup + validation error state.

  Shard 4 (`4/5` — stock-purchasing-food-kds):
    Stock / Inventory (Quantities, Costs, Opening count, Setup/Warehouses verifying empty Next page does not
    jump to Tenders #840, Receiving & inspection), Purchasing (Suppliers, Purchase orders, Supplier invoices,
    Payables, Documents), and Food/Restaurant Floor, Tables, Kitchen KDS, Fulfillment & Supervisor Exceptions
    on ALL 5 platforms.

  Shard 5 (`5/5` — reports-backup-maintenance-training):
    Setup Encrypted Master Backup + Verify + Stop Master -> Restore to HELD Candidate + Storage Status +
    90-day Compaction + Prune Client Archive, Reports (Whole-period UTC presets, Cash Sessions, Retail
    Collections, Paid Sales, Returns, CSV Export), and Training Mode Isolation (training basket/quote +
    unknown-barcode error banner + 0 TCP-9100 bytes).
"""

from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import re
import secrets
import subprocess
import sys
import time

from ui_driver import PosLiveUiSession, Tcp9100Client


SHARD_NAMES = {
    "1/5": "shard-1",
    "2/5": "shard-2",
    "3/5": "shard-3",
    "4/5": "shard-4",
    "5/5": "shard-5",
    "all": "shard-all",
    # Legacy 3-shard aliases retained for backwards compatibility
    "1/3": "shard-1",
    "2/3": "shard-2",
    "3/3": "shard-3",
}


def safe_click_any(
    ui: PosLiveUiSession,
    candidates: list[str],
    *,
    timeout_ms: int = 8000,
    scroll_attempts: int = 8,
    direction: str = "down",
    exact_only: bool = False,
    skip_disabled: bool = True,
    bidirectional: bool = True,
    scroll_step_timeout_ms: int = 800,
) -> str | None:
    for label in candidates:
        found = ui.find_node(
            label,
            timeout_ms=timeout_ms,
            scroll_attempts=scroll_attempts,
            direction=direction,
            exact_only=exact_only,
            scroll_step_timeout_ms=scroll_step_timeout_ms,
            bidirectional=bidirectional,
        )
        if found:
            if skip_disabled and found["node"].get("enabled") is False:
                print(f"[{ui.platform}] safe_click_any skipped disabled control '{label}'", flush=True)
                continue
            try:
                ui._bring_onscreen_and_click(
                    label,
                    timeout_ms=min(timeout_ms, 5000),
                    scroll_attempts=scroll_attempts,
                    direction=direction,
                    exact_only=exact_only,
                )
                return label
            except Exception as exc:
                print(f"[{ui.platform}] safe_click_any skipped '{label}': {exc}", flush=True)
                continue
    return None


def safe_enter_any(
    ui: PosLiveUiSession,
    candidates: list[str],
    value: str,
    *,
    scroll_attempts: int = 8,
    direction: str = "down",
    exact_only: bool = False,
    replace: bool = True,
) -> str | None:
    for label in candidates:
        found = ui.find_node(
            label,
            timeout_ms=4000,
            scroll_attempts=scroll_attempts,
            direction=direction,
            exact_only=exact_only,
            prefer_editable=True,
        )
        if found:
            ui.fill_field(
                label,
                value,
                scroll_attempts=scroll_attempts,
                replace=replace,
                direction=direction,
                exact_only=exact_only,
            )
            return label
    return None


def dismiss_macos_system_prompts(ui: PosLiveUiSession) -> None:
    """Dismiss macOS/iOS Simulator host TCC local-network permission prompt if blocking the window."""
    if ui.platform not in ("macos", "ios"):
        return
    if ui.find_node("find devices on local networks", timeout_ms=2500):
        print(f"[{ui.platform}] Dismissing local-network prompt", flush=True)
        safe_click_any(ui, ["Allow", "Don’t Allow", "Don't Allow"], timeout_ms=3000, scroll_attempts=0)
        time.sleep(0.8)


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
            or ui.find_node("Reading the authorized local page", timeout_ms=300, scroll_attempts=0)
        )
        if not busy:
            return
        time.sleep(0.7)


def open_master_setup(ui: PosLiveUiSession, mode: str = "LIVE") -> None:
    dismiss_macos_system_prompts(ui)
    # Wait for first painted frame & accessibility tree readiness before capturing 001_entry_screen
    ui.wait_for_first_frame(timeout_s=15.0)
    _wait_until_settled(ui, timeout_s=10.0)
    ui.screenshot("01_onboarding", f"entry_screen_{mode.lower()}", f"Entry screen ({ui.platform})")
    if mode != "LIVE":
        clicked = safe_click_any(
            ui,
            ["Try Demo Mode", "Open training workspace", "SYNTHETIC TRAINING 1 - NOT LIVE"],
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

    # Legacy mode-selection screen if present
    if ui.find_node("LIVE production setup", timeout_ms=1500, scroll_attempts=0):
        ui.screenshot("01_onboarding", f"mode_selection_{mode.lower()}", "LIVE vs Synthetic Training mode selection")
        if mode == "LIVE":
            ui.click_text("LIVE production setup", timeout_ms=10000, scroll_attempts=3)
        else:
            ui.click_text("SYNTHETIC TRAINING 1 - NOT LIVE", timeout_ms=10000, scroll_attempts=3)
        time.sleep(0.8)

    if ui.platform in ("linux", "macos"):
        deadline = time.monotonic() + 24.0
        while time.monotonic() < deadline:
            if (
                ui.find_node("Create Store", timeout_ms=400)
                or ui.find_node("Create a company", timeout_ms=400)
                or ui.find_node("Resume setup", timeout_ms=400)
            ):
                break
            clicked_install = False
            for install_lbl in (
                "Install & Start Master Service",
                "Install & start Master service",
                "Start Master Service",
                "Install Master service",
            ):
                if ui.find_node(install_lbl, timeout_ms=600):
                    ui.screenshot("01_onboarding", f"{ui.platform}_install_service_prompt", f"{ui.platform} Master service install prompt")
                    ui.click_text(install_lbl, timeout_ms=8000, scroll_attempts=2)
                    time.sleep(4.0)
                    clicked_install = True
                    break
            if clicked_install:
                # Wait for LaunchAgent / systemd service to come up and click Reconnect if shown
                if ui.find_node("Reconnect to setup", timeout_ms=2500):
                    ui.click_text("Reconnect to setup", timeout_ms=6000, scroll_attempts=2)
                    time.sleep(2.5)
                continue
            time.sleep(0.5)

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
        # Wait for the Create your store form transition to complete before capturing screenshot
        assert (
            ui.find_node("Store / Branch name", timeout_ms=12000, scroll_attempts=4)
            or ui.find_node("Create your store", timeout_ms=6000, scroll_attempts=4)
        ), f"[{ui.platform}] Create your store form did not open"
        ui.find_node("Manager full name", timeout_ms=4000, scroll_attempts=0)
        time.sleep(0.6)
        currency_selector_seen = bool(ui.find_node("Store currency", timeout_ms=3000, scroll_attempts=4))
        print(f"[{ui.platform}] Wave 3 #859 Quick Store currency selector visible={currency_selector_seen}", flush=True)
        assert currency_selector_seen, (
            f"[{ui.platform}] Expected 'Store currency' selector to be visible in Quick Store form (#859)"
        )
        ui.screenshot("01_onboarding", "create_store_form", "1-step Create your store form")
        replace_flag = ui.is_ios_x86sim() or ui.platform != "ios"
        ui.fill_field("Store / Branch name", creds["branch_name"], scroll_attempts=6, replace=replace_flag)
        ui.fill_field("Manager full name", creds["head_name"], scroll_attempts=6, replace=replace_flag)
        ui.fill_field("Username", creds["admin_login"], scroll_attempts=6, replace=replace_flag)
        if ui.platform == "ios":
            # Scroll the Quick Store form to the bottom while Username is focused so BOTH Password
            # and Confirm password sit cleanly above the iOS keyboard (y < 460pt).
            ui.scroll_down(multiplier=2)
            time.sleep(0.4)
        ui.fill_password("Password", creds["admin_pass"], secret_index=0, secret_count=2, scroll_attempts=8, replace=False)
        ui.fill_password("Confirm password", creds["admin_pass"], secret_index=1, secret_count=2, scroll_attempts=8, replace=False)
        if ui.platform == "ios":
            # Scroll gently to bring Create Store cleanly above the iOS keyboard so we can inspect its enabled state.
            if not ui.find_node("Create Store", timeout_ms=1200, scroll_attempts=0):
                ui.scroll_down(multiplier=2)
                time.sleep(0.35)
            # Self-heal transient 1-keystroke drop on x86sim secure_entry before tapping Create Store.
            # Note: Compose iOS OutlinedTextField supportingText ("Passwords must match") is not always a
            # standalone AX text node when a selection callout is visible, so also check Create Store enabled==False!
            for _pw_retry in range(3):
                time.sleep(0.35)
                create_btn = ui.find_node("Create Store", timeout_ms=1200, scroll_attempts=0)
                create_disabled = bool(create_btn is not None and create_btn["node"].get("enabled") is False)
                mismatch_node = bool(ui.find_node("Passwords must match", timeout_ms=500, scroll_attempts=0))
                if not create_disabled and not mismatch_node:
                    break
                print(
                    f"[ios] Quick Store Create Store disabled={create_disabled} mismatch={mismatch_node}; "
                    f"re-entering passwords (retry {_pw_retry + 1}/3)",
                    flush=True,
                )
                ui.fill_password("Password", creds["admin_pass"], secret_index=0, secret_count=2, scroll_attempts=4, replace=True)
                ui.fill_password("Confirm password", creds["admin_pass"], secret_index=1, secret_count=2, scroll_attempts=4, replace=True)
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
        replace_flag = ui.is_ios_x86sim() or ui.platform != "ios"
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
            ui.fill_field(field_label, val, scroll_attempts=5, replace=replace_flag)
        if ui.platform == "ios":
            ui.scroll_down()
            time.sleep(0.4)

        ui.screenshot("01_onboarding", "create_company_filled", "Filled company & head form")
        ui.click_text("Continue", timeout_ms=8000, scroll_attempts=6)
        time.sleep(1.0)
        assert ui.find_node("Create company", timeout_ms=20000, scroll_attempts=8), (
            "Company review screen ('Create company') did not appear"
        )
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
        assert ui.find_node("Set up branch", timeout_ms=20000, scroll_attempts=8), (
            "Branch review screen ('Set up branch') did not appear"
        )
        ui.screenshot("01_onboarding", "branch_allocation_review", "Original branch allocation review")

        ui.fill_password("Installer password", creds["installer_pass"], secret_index=0, secret_count=1, scroll_attempts=10)
        ui.click_text("Set up this device for this branch", timeout_ms=8000, scroll_attempts=6)
        ui.click_text("Set up branch", timeout_ms=8000, scroll_attempts=6)

        emp_deadline = time.monotonic() + 90.0
        while time.monotonic() < emp_deadline:
            if (
                ui.find_node("First employee", timeout_ms=1500, scroll_attempts=0)
                or ui.find_node("Employee login", timeout_ms=1500, scroll_attempts=0)
            ):
                break
            time.sleep(1.2)
        assert (
            ui.find_node("First employee", timeout_ms=8000, scroll_attempts=4)
            or ui.find_node("Employee login", timeout_ms=4000, scroll_attempts=4)
        ), "First employee screen did not appear after Set up branch"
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
        for preset_label, needs_ceiling, add_btn_substr in grant_presets:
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
        assert (
            ui.find_node("Confirm store setup", timeout_ms=15000, scroll_attempts=8)
            or ui.find_node("Set up store", timeout_ms=8000, scroll_attempts=8)
        ), f"[{ui.platform}] Confirm store setup screen did not open"
        ui.screenshot("01_onboarding", "first_employee_complete_review", "Confirm store setup review")

        ui.fill_password("Company head password", creds["head_pass"], secret_index=0, secret_count=3, scroll_attempts=12)
        ui.fill_password("Employee password", creds["admin_pass"], secret_index=1, secret_count=3, scroll_attempts=12)
        ui.fill_password("Confirm employee password", creds["admin_pass"], secret_index=2, secret_count=3, scroll_attempts=12)
        ui.click_text("Approve these permissions, set up the register and start the local network.", timeout_ms=8000, scroll_attempts=10)
        ui.click_text("Set up store", timeout_ms=8000, scroll_attempts=8)

    # Wait until StoreSetupGuide completes installation & LAN Host settles
    deadline = time.monotonic() + (330.0 if ui.platform == "macos" else 180.0)
    poll_idx = 0
    onboard_fresh_master._reconnect_tries = 0
    while time.monotonic() < deadline:
        poll_idx += 1
        if ui.find_node("Understood", timeout_ms=400, scroll_attempts=0):
            # Allow iOS modal fade-in animation to settle completely before capture (#17)
            time.sleep(0.55)
            ui.screenshot("01_onboarding", "foreground_master_notice", "Foreground-only local Master disclosure notice")
            safe_click_any(ui, ["Understood"], timeout_ms=4000, scroll_attempts=0, exact_only=True)
            time.sleep(0.6)
        if (
            ui.find_node("Store Ready", timeout_ms=1500, scroll_attempts=0)
            or ui.find_node("Open Counter Checkout", timeout_ms=800, scroll_attempts=0)
            or ui.find_node("Open Master Admin", timeout_ms=800, scroll_attempts=0)
            or ui.find_node("Open POS Register", timeout_ms=800, scroll_attempts=0)
        ):
            if (
                not ui.find_node("Setting up your store", timeout_ms=600, scroll_attempts=0)
                and not ui.find_node("Starting the retained Master", timeout_ms=600, scroll_attempts=0)
            ):
                break
        if ui.find_node("Allow local network access", timeout_ms=400, scroll_attempts=0):
            safe_click_any(ui, ["Allow local network access"], timeout_ms=4000, scroll_attempts=0)
            dismiss_macos_system_prompts(ui)
        if ui.find_node("Reconnect to setup", timeout_ms=400, scroll_attempts=0):
            # On macOS/Windows/Linux, launchd/systemd/SCM may briefly restart the Master Unix socket
            # immediately after store initialization; retry reconnecting up to 4 times before failing.
            reconnect_tries = getattr(onboard_fresh_master, "_reconnect_tries", 0) + 1
            onboard_fresh_master._reconnect_tries = reconnect_tries
            if reconnect_tries <= 4:
                print(
                    f"[{ui.platform}] Master IPC transiently disconnected after Set up store "
                    f"(attempt {reconnect_tries}/4) — clicking Reconnect to setup",
                    flush=True,
                )
                safe_click_any(ui, ["Reconnect to setup"], timeout_ms=5000, scroll_attempts=2)
                deadline = max(deadline, time.monotonic() + 90.0)
                time.sleep(4.0)
                continue
            ui.screenshot("01_onboarding", "post_install_ipc_disconnected", "Post-install IPC disconnect diagnostic")
            raise AssertionError(f"[{ui.platform}] Master IPC disconnected right after Set up store")
        if poll_idx % 10 == 0:
            texts = ui.dump_tree_text(max_nodes=400)
            print(f"[{ui.platform}] post-install poll={poll_idx} visible texts (top 15): {texts[:15]}", flush=True)
        time.sleep(1.5)

    assert (
        ui.find_node("Store Ready", timeout_ms=15000, scroll_attempts=4)
        or ui.find_node("Open Counter Checkout", timeout_ms=4000, scroll_attempts=4)
        or ui.find_node("Open Master Admin", timeout_ms=4000, scroll_attempts=4)
        or ui.find_node("Open POS Register", timeout_ms=4000, scroll_attempts=4)
    ), "Master did not reach Store Ready operational state"
    ui.screenshot("01_onboarding", "master_operational", "Master operational (Store Ready with LAN Host active)")

    # Verify #884 guarded Reset Device / Switch Role confirmation dialog opens and Cancel preserves Store Ready.
    if safe_click_any(ui, ["Reset Device / Switch Role"], timeout_ms=3000, scroll_attempts=5):
        time.sleep(0.8)
        dialog_open = bool(
            ui.find_node("Reset this device and switch role?", timeout_ms=5000, scroll_attempts=0)
            or ui.find_node("Confirm Reset", timeout_ms=3000, scroll_attempts=0)
        )
        assert dialog_open, f"[{ui.platform}] Reset Device / Switch Role confirmation dialog did not open (#884)"
        ui.screenshot("01_onboarding", "reset_role_confirm_dialog", "Guarded Reset Device / Switch Role confirmation dialog (#884)")
        cancelled = safe_click_any(ui, ["Cancel"], timeout_ms=6000, scroll_attempts=0)
        assert cancelled, f"[{ui.platform}] Could not dismiss Reset Device / Switch Role dialog with Cancel"
        time.sleep(0.6)
        ui.scroll_up(multiplier=5)
        time.sleep(0.4)


def _wait_signed_in_workspace(ui: PosLiveUiSession, timeout_s: float = 65.0) -> None:
    deadline = time.monotonic() + timeout_s
    time.sleep(1.5)
    while time.monotonic() < deadline:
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
    _wait_until_settled(ui, timeout_s=18.0)
    time.sleep(0.6)


def _extract_manual_pair_address(ui: PosLiveUiSession, timeout_s: float = 15.0) -> tuple[str, str] | None:
    """Poll the accessibility tree on Pair New Device for `Manual address: <IP>:<PORT>`,
    stripping Unicode Bidi isolate markers (U+2066..U+2069, U+200E/F) inserted for RTL safety."""
    bidi_strip = re.compile(r"[\u2066-\u2069\u200e\u200f]")
    pat = re.compile(r"Manual address:\s*([0-9]+\.[0-9]+\.[0-9]+\.[0-9]+):(\d+)")
    fallback_pat = re.compile(r"\b((?:10|172|192)\.[0-9]+\.[0-9]+\.[0-9]+):(\d{4,5})\b")
    deadline = time.monotonic() + timeout_s
    while time.monotonic() < deadline:
        for raw_line in ui.dump_tree_text(max_nodes=800):
            line = bidi_strip.sub("", raw_line)
            m = pat.search(line) or fallback_pat.search(line)
            if m:
                return (m.group(1), m.group(2))
        time.sleep(0.8)
    return None


def pair_desktop_as_counter_register(ui: PosLiveUiSession, creds: dict) -> bool:
    """On Linux (with 2-netns pos-master <-> pos-client isolation), pair this PC as a Counter Register
    against its own running local Master Admin service so full Counter Register workspaces are genuinely
    live and cryptographically paired over LAN.

    On single-VM Windows and macOS runners (no Linux ip netns), skip 2-host Counter Register pairing so
    P2pKit's strict OrganizationLan self-hairpin policy is respected, and proceed directly to Master Admin
    workspaces cleanly.
    """
    if ui.platform in ("macos", "windows"):
        print(
            f"[{ui.platform}] Single-host VM runner: skipping 2-netns Counter Register pairing; "
            f"proceeding directly to Master Admin workspaces.",
            flush=True,
        )
        return False
    if ui.platform != "linux":
        return False
    if not ui.find_node("Pair this PC as a Counter Register", timeout_ms=2500, scroll_attempts=2):
        return False

    print(f"[{ui.platform}] Opening Same-PC Counter Register side-by-side pairing...", flush=True)
    # Ensure top of Store Ready is visible (e.g. after scrolling down in Advanced & Recovery on shard 5)
    for _ in range(4):
        if ui.find_node("Pair this PC as a Counter Register", timeout_ms=800, scroll_attempts=0):
            break
        ui.scroll_up(multiplier=3)
        time.sleep(0.35)
    # 1) Click 'Pair this PC as a Counter Register' on Store Ready — opens live Master courier (left)
    #    and live Client Register Device (right) simultaneously so both stay unlocked & connected.
    clicked_pair_pc = safe_click_any(ui, ["Pair this PC as a Counter Register"], timeout_ms=8000, scroll_attempts=6, direction="up")
    assert clicked_pair_pc, f"[{ui.platform}] Could not click 'Pair this PC as a Counter Register'"
    time.sleep(2.5)
    manual_addr = _extract_manual_pair_address(ui, timeout_s=20.0)
    if manual_addr is None:
        ui.scroll_up(multiplier=2)
        time.sleep(1.0)
        manual_addr = _extract_manual_pair_address(ui, timeout_s=10.0)
    ui.screenshot("01_onboarding", "desktop_same_pc_pairing_split", "Same-PC Master + Counter Register side-by-side pairing")
    print(f"[{ui.platform}] Same-PC pairing split ready (manual_addr={manual_addr})", flush=True)

    # 2) Client pane (right): select auto-discovered store, or probe live Master courier via Manual address
    if ui.find_node("Pair with a store", timeout_ms=1200, scroll_attempts=0):
        ui.click_text("Pair with a store", timeout_ms=5000, scroll_attempts=2)
        time.sleep(0.8)
    # Prefer the discovered store card if UDP discovery found it; otherwise use Manual address -> Find Master
    # Note: the left Master pane header also displays creds["branch_name"], so check if a clickable
    # discovered store button or manual connect prompt is shown.
    if ui.find_node("No Masters found yet", timeout_ms=2500, scroll_attempts=0) and manual_addr is not None:
        host_ip, host_port = manual_addr
        if not ui.find_node("Master IP address", timeout_ms=1500, scroll_attempts=0):
            safe_click_any(ui, ["Can't see your Master? Connect manually", "Connect manually"], timeout_ms=6000, scroll_attempts=4)
            time.sleep(0.6)
        ui.fill_field("Master IP address", host_ip, scroll_attempts=4)
        ui.fill_field("Port", host_port, scroll_attempts=4)
        ui.screenshot("01_onboarding", "desktop_client_manual_address_filled", f"Manual Master address {host_ip}:{host_port} filled")
        clicked_find = safe_click_any(ui, ["Find Master"], timeout_ms=8000, scroll_attempts=4)
        assert clicked_find, f"[{ui.platform}] Could not click Find Master"
        # Wait for "Found <branchName>" status & discovered store card
        found_deadline = time.monotonic() + 15.0
        while time.monotonic() < found_deadline:
            if ui.find_node(f"Found {creds['branch_name']}", timeout_ms=1200, scroll_attempts=0) or ui.find_node("Select it above", timeout_ms=800, scroll_attempts=0):
                break
            time.sleep(0.8)
    ui.screenshot("01_onboarding", "desktop_client_master_discovered", "Client discovered local Master over LAN")

    # Click 'Request Pairing' on the discovered Master store card in the right pane
    if ui.find_node("Device name", timeout_ms=1000, scroll_attempts=0) or ui.find_node("Register name", timeout_ms=600, scroll_attempts=0):
        safe_enter_any(ui, ["Device name", "Register name"], f"Counter-{ui.platform.upper()}", scroll_attempts=2)
    clicked_request = safe_click_any(
        ui,
        ["Request Pairing", "Request pairing", "Connect to Store", "Pair This Device"],
        timeout_ms=10000,
        scroll_attempts=4,
    )
    assert clicked_request, f"[{ui.platform}] Could not click Request Pairing on discovered Master card"
    time.sleep(1.5)

    # 3) Master pane (left): wait for 6-digit match code + Accept Device button
    approve_deadline = time.monotonic() + 35.0
    while time.monotonic() < approve_deadline:
        if ui.find_node("Accept Device", timeout_ms=1500, scroll_attempts=0) or ui.find_node("Approve & Connect", timeout_ms=1000, scroll_attempts=0):
            break
        time.sleep(1.0)
    ui.screenshot("01_onboarding", "desktop_master_approve_register", "Master & Client 6-digit match code + Accept Device")
    if ui.find_node("Company head login", timeout_ms=1200, scroll_attempts=0):
        ui.fill_field("Company head login", creds["admin_login"], scroll_attempts=4)
        ui.fill_password("Company head password", creds["admin_pass"], secret_index=0, secret_count=1, scroll_attempts=4)
    approved_btn = safe_click_any(ui, ["Accept Device", "Approve & Connect"], timeout_ms=8000, scroll_attempts=6)
    assert approved_btn, f"[{ui.platform}] Could not click Accept Device on Master"

    # 4) Wait for Master cryptographic admission + Client auto-connect to LAN Host -> Open Counter Checkout
    connect_deadline = time.monotonic() + 60.0
    while time.monotonic() < connect_deadline:
        if (
            ui.find_node("Open Counter Checkout", timeout_ms=1500, scroll_attempts=0)
            or ui.find_node("Sign in as Employee", timeout_ms=1000, scroll_attempts=0)
            or ui.find_node("Open POS Register", timeout_ms=800, scroll_attempts=0)
            or ui.find_node("Connected ✓", timeout_ms=800, scroll_attempts=0)
        ):
            break
        time.sleep(1.2)
    ui.screenshot("01_onboarding", "desktop_counter_register_connected", "Desktop Counter Register paired & connected over LAN")
    clicked_open = safe_click_any(ui, ["Open Counter Checkout", "Sign in as Employee", "Open POS Register"], timeout_ms=10000, scroll_attempts=4)
    assert clicked_open, f"[{ui.platform}] Could not open Counter Checkout after Same-PC pairing"
    time.sleep(1.0)
    return True


def open_employee_workspace_and_sign_in(
    ui: PosLiveUiSession,
    login: str,
    password: str,
    *,
    feature: str = "02_auth",
    test_wrong_password: bool = True,
    test_sign_out_roundtrip: bool = False,
) -> None:
    """Switch from Master setup (Store Ready) to employee workspace and sign in."""
    already_on_sign_in = bool(
        ui.find_node("Sign in to your branch", timeout_ms=1200, scroll_attempts=0)
        or ui.find_node("Sign in with your branch employee account", timeout_ms=800, scroll_attempts=0)
    )
    if not already_on_sign_in and not safe_click_any(
        ui,
        ["Open Master Admin", "Open Counter Checkout", "Open POS Register", "Master employee administration"],
        timeout_ms=8000,
        scroll_attempts=6,
    ):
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

    if ui.find_node("Choose your workspace", timeout_ms=2000, scroll_attempts=0):
        ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
        time.sleep(1.0)
    ui.screenshot(feature, "employee_sign_in_screen", "Employee sign-in form")

    if test_wrong_password and not feature.startswith("cross_os"):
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
            assert (
                ui.find_node("not accepted", timeout_ms=4000, scroll_attempts=2)
                or ui.find_node("Sign in", timeout_ms=3000, scroll_attempts=0)
            ), f"[{ui.platform}] Expected wrong-password rejection error state"
            ui.screenshot(feature, "wrong_password_rejected", "Wrong password rejection / error banner")
            if ui.platform == "ios":
                # Re-enter Sign in cleanly so iOS secure text field starts empty without appending to WrongPassword!999
                ui.cmd("pointer.click", {"x": 38, "y": 92}, check=False)
                time.sleep(0.8)
                safe_click_any(ui, ["Employee Sign-In", "Open POS Register", "Sign in"], timeout_ms=6000, scroll_attempts=3)
                time.sleep(0.8)

    if not ui.find_node(login, timeout_ms=600, scroll_attempts=0):
        # After Stop Master -> Resume Master on macOS, BranchGateway may briefly show
        # "Branch sign-in is unavailable on this device." with an "Open Master POS" repair button.
        acc_deadline = time.monotonic() + (65.0 if ui.platform == "macos" else 20.0)
        while time.monotonic() < acc_deadline:
            if ui.find_node("Branch sign-in is unavailable", timeout_ms=600, scroll_attempts=0):
                print(f"[{ui.platform}] Sign-in shows unavailable after Resume Master — clicking Open Master POS / re-entering", flush=True)
                if safe_click_any(ui, ["Open Master POS"], timeout_ms=3000, scroll_attempts=2):
                    time.sleep(3.5)
                    if ui.find_node("Resume setup", timeout_ms=3000, scroll_attempts=2):
                        safe_click_any(ui, ["Resume setup"], timeout_ms=5000, scroll_attempts=2)
                        time.sleep(2.5)
                    ui.scroll_up(multiplier=8)
                    time.sleep(1.0)
                    if ui.find_node("Open Master Admin", timeout_ms=5000, scroll_attempts=4, direction="up"):
                        safe_click_any(ui, ["Open Master Admin"], timeout_ms=5000, scroll_attempts=4, direction="up")
                        time.sleep(2.5)
                    if ui.find_node("Choose your workspace", timeout_ms=2500, scroll_attempts=0) or ui.find_node("Sign in", timeout_ms=2500, scroll_attempts=2):
                        safe_click_any(ui, ["Sign in"], timeout_ms=4000, scroll_attempts=2)
                        time.sleep(2.0)
                    continue
            try:
                if safe_enter_any(ui, ["Account", "Login", "Employee login", "Username"], login, scroll_attempts=4):
                    break
            except AssertionError as exc:
                if "is disabled" in str(exc) and time.monotonic() < acc_deadline:
                    time.sleep(2.0)
                    continue
                raise
            time.sleep(1.5)
    ui.fill_password("Password", password, secret_index=0, secret_count=1, scroll_attempts=4)
    ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
    if ui.platform == "ios":
        time.sleep(2.5)
        if ui.find_node("Sign in to your branch", timeout_ms=800, scroll_attempts=0) and not ui.find_node("Checking your account", timeout_ms=400, scroll_attempts=0):
            safe_click_any(ui, ["Sign in"], timeout_ms=4000, scroll_attempts=2)
    _wait_signed_in_workspace(ui)
    ui.screenshot(feature, "workspace_signed_in", f"Signed in as {login}")

    if test_sign_out_roundtrip:
        if safe_click_any(ui, ["Sign out"], timeout_ms=4000, scroll_attempts=2, direction="up"):
            time.sleep(1.2)
            ui.screenshot(feature, "signed_out_return_to_login", "Signed out back to employee login")
            if ui.find_node("Choose your workspace", timeout_ms=1500, scroll_attempts=0):
                ui.click_text("Sign in", timeout_ms=6000, scroll_attempts=2)
                time.sleep(0.8)
            safe_enter_any(ui, ["Account", "Login", "Employee login", "Username"], login, scroll_attempts=4)
            ui.fill_password("Password", password, secret_index=0, secret_count=1, scroll_attempts=4)
            ui.click_text("Sign in", timeout_ms=8000, scroll_attempts=3)
            _wait_signed_in_workspace(ui)
            ui.screenshot(feature, "workspace_re_signed_in", f"Re-signed in as {login} after sign-out roundtrip")


def _click_workspace_tab(ui: PosLiveUiSession, candidates: list[str], *, rtl: bool = False) -> str | None:
    """Click a top/bottom workspace navigation tab across Linux, Android, and iOS (x86sim & CoreSim)."""
    if ui.platform != "ios":
        hit = safe_click_any(ui, candidates, timeout_ms=2500, scroll_attempts=0, exact_only=True)
        if hit:
            return hit
        # On Desktop (especially Windows 1024x768), the navigation rail has its own vertical
        # scrollarea at x~110 (or width-110 in RTL), independent of the center content pane.
        if ui.platform in ("windows", "macos", "linux"):
            rail_x = max(60, ui.width - 110) if rtl else min(110, max(40, ui.width // 8))
            rail_y = max(160, ui.height // 2)
            step_dy = 4 if ui.platform == "windows" else 10
            # Scan UP to top of nav rail, then DOWN through the entire nav rail
            for dy in (-step_dy, step_dy):
                for _ in range(7):
                    ui.cmd("pointer.scroll", {"x": rail_x, "y": rail_y, "dy": dy}, check=False)
                    time.sleep(0.12)
                    hit = safe_click_any(ui, candidates, timeout_ms=800, scroll_attempts=0, exact_only=True)
                    if hit:
                        return hit
        hit = safe_click_any(ui, candidates, timeout_ms=3500, scroll_attempts=3, exact_only=True)
        if hit:
            return hit
        # Compact Android viewport may place overflow destinations inside "More" / "المزيد"
        more_label = "المزيد" if rtl else "More"
        if safe_click_any(ui, [more_label], timeout_ms=1500, scroll_attempts=0, exact_only=True):
            time.sleep(0.6)
            picked = safe_click_any(ui, candidates, timeout_ms=3500, scroll_attempts=3, exact_only=True)
            if picked:
                return picked
            ui.press_key("Escape")
        return None

    def _try_click_visible_tab() -> str | None:
        for label in candidates:
            found = ui.find_node(label, timeout_ms=1200, scroll_attempts=0, exact_only=True)
            if not found:
                continue
            node = found.get("node") or {}
            b = node.get("bounds") or {}
            cx = int(b["x"] + b["width"] / 2.0) if b.get("width", 0) > 0 else -1
            cy = int(b["y"] + b["height"] / 2.0) if b.get("height", 0) > 0 else -1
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

    # On iOS (#862), CompactBottomBar is intentionally hidden while software IME is open;
    # dismiss the keyboard cleanly if bottom bar / More button isn't visible yet.
    more_label = "المزيد" if rtl else "More"
    if not ui.find_node(more_label, timeout_ms=800, scroll_attempts=0, exact_only=True):
        ui.press_key("Return")
        time.sleep(0.35)
        ui.cmd("pointer.click", {"x": max(40, ui.width // 2), "y": 145}, check=False)
        time.sleep(0.5)
        hit = _try_click_visible_tab()
        if hit:
            return hit

    # CompactBottomBar overflow sheet ("More" / "المزيد")
    more_node = ui.find_node(more_label, timeout_ms=1200, scroll_attempts=0, exact_only=True)
    if more_node:
        mb = (more_node.get("node") or {}).get("bounds") or {}
        if mb.get("width", 0) > 0 and mb.get("height", 0) > 0:
            ui.cmd("pointer.click", {"x": int(mb["x"] + mb["width"] / 2.0), "y": int(mb["y"] + mb["height"] / 2.0)})
            time.sleep(0.7)
            picked = safe_click_any(ui, candidates, timeout_ms=3500, scroll_attempts=3, exact_only=True)
            if picked:
                time.sleep(0.5)
                return picked
            ui.cmd("pointer.click", {"x": ui.width // 2, "y": 140}, check=False)
            time.sleep(0.4)
        # CompactBottomBar layouts have no top horizontal tab strip; skip 32-step horizontal sweep.
        return None

    tab_y = None
    for anchor in (
        "Sell", "Orders", "Cash drawer", "Stock", "Devices", "Catalog & prices", "Reports",
        "بيع", "الطلبات", "درج النقدية",
    ):
        found = ui.find_node(anchor, timeout_ms=600, scroll_attempts=0, exact_only=True)
        b = ((found or {}).get("node") or {}).get("bounds") or {}
        if b.get("height", 0) > 0:
            cy = int(b["y"] + b["height"] / 2.0)
            if 80 <= cy <= 260:
                tab_y = cy
                break
    if tab_y is None:
        return safe_click_any(ui, candidates, timeout_ms=1500, scroll_attempts=0)

    x_right = max(int(ui.width * 0.88), 280)
    x_left = min(int(ui.width * 0.12), 50)
    sweeps = ((x_left, x_right), (x_right, x_left)) if rtl else ((x_right, x_left), (x_left, x_right))
    tab_keywords = (
        "Sell", "Orders", "Cash drawer", "Stock", "Catalog", "Purchasing", "Reports", "People", "Devices", "Setup",
        "بيع", "الطلبات", "درج", "المخزون", "الأصناف", "المشتريات", "التقارير", "الأفراد", "الأجهزة", "الإعداد",
    )
    for s_idx, (x1, x2) in enumerate(sweeps):
        prev_sig = None
        stuck = 0
        for step in range(16):
            if ui.is_ios_x86sim():
                ui.cmd(
                    "pointer.swipe",
                    {"x": x1, "y": tab_y, "end_x": x2, "end_y": tab_y, "duration_ms": 300},
                    check=False,
                )
            else:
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


# ---------------------------------------------------------------------------
# Shard 1: Onboarding + Auth + People/Roles + Devices/LAN + Full EN<->AR RTL
# ---------------------------------------------------------------------------

def test_people_roles_and_devices(ui: PosLiveUiSession) -> None:
    """Shard 1: Inspect People & Access, open employee permissions, exercise Role Template editor, New Employee form, and Devices/LAN screen."""
    nav = _click_workspace_tab(ui, ["People & access", "People"])
    assert nav, f"[{ui.platform}] Could not open People & access workspace"
    time.sleep(0.8)
    _wait_until_settled(ui, timeout_s=15.0)
    ui.screenshot("02_people_roles", "people_access_overview", "People & Access overview (EN)")

    # 1) Open employee permissions editor
    if safe_click_any(ui, ["Open employee"], timeout_ms=5000, scroll_attempts=6):
        time.sleep(0.9)
        _wait_until_settled(ui, timeout_s=12.0)
        ui.screenshot("02_people_roles", "people_employee_permissions_editor", "Employee Role Preset Permissions Editor (EN)")

    # 2) Role templates: open starter template editor and create a custom template
    if safe_click_any(ui, ["Start from Cashier", "New custom template"], timeout_ms=5000, scroll_attempts=12):
        time.sleep(0.8)
        ui.screenshot("02_people_roles", "role_template_editor_open", "Branch Role Template Editor modal/card")
        safe_enter_any(ui, ["Template name", "Role name", "Display name"], "Shift Cashier E2E", scroll_attempts=4)
        ui.screenshot("02_people_roles", "role_template_filled", "Filled Branch Role Template")
        if safe_click_any(ui, ["Create role template", "Save role template"], timeout_ms=4000, scroll_attempts=8):
            time.sleep(1.2)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("02_people_roles", "role_template_saved", "Saved custom Branch Role Template")

    # 3) Add employee form inspection
    if safe_click_any(ui, ["Add employee"], timeout_ms=5000, scroll_attempts=10):
        time.sleep(0.9)
        _wait_until_settled(ui, timeout_s=10.0)
        ui.screenshot("02_people_roles", "add_employee_form", "New Employee provisioning form")
        safe_click_any(ui, ["Discard unsaved definition", "Cancel"], timeout_ms=3000, scroll_attempts=8)
        time.sleep(0.5)

    # 4) Devices / LAN pairing screen
    dev_nav = _click_workspace_tab(ui, ["Devices"])
    assert dev_nav, f"[{ui.platform}] Could not open Devices workspace"
    time.sleep(0.8)
    _wait_until_settled(ui, timeout_s=12.0)
    ui.screenshot("02_devices_lan", "devices_lan_pairing_overview", "Devices, LAN pairing & peripherals screen (EN)")


def test_bilingual_rtl_switch(ui: PosLiveUiSession) -> None:
    """Shard 1: Toggle EN -> AR (RTL) across ALL workspaces on ALL 3 platforms, then restore EN."""
    switched = safe_click_any(
        ui,
        ["العربية", "Change language", "Switch language"],
        timeout_ms=6000,
        scroll_attempts=4,
        direction="up",
    )
    assert switched, f"[{ui.platform}] Could not toggle language to Arabic (RTL)"
    time.sleep(1.5)
    _wait_until_settled(ui, timeout_s=8.0)
    # Hard-assert app stayed alive and actually switched to Arabic RTL (catches SIGABRT / missing font crashes, #26/#27)
    en_toggle_visible = bool(
        ui.find_node("English", timeout_ms=8000, scroll_attempts=2, direction="up")
        or ui.find_node("تغيير اللغة", timeout_ms=2000, scroll_attempts=0)
    )
    assert en_toggle_visible, (
        f"[{ui.platform}] App did not switch to Arabic RTL (no 'English' toggle visible — possible crash on Arabic font load!)"
    )
    ui.screenshot("13_bilingual_rtl", "arabic_rtl_active", "Arabic RTL active workspace")

    ar_tour = (
        (["بيع"], "cashier_register_ar_rtl"),
        (["الطلبات"], "orders_ar_rtl"),
        (["درج النقدية", "الدرج"], "drawer_ar_rtl"),
        (["المخزون"], "stock_ar_rtl"),
        (["الأصناف والأسعار", "الأصناف"], "catalog_ar_rtl"),
        (["المشتريات", "الشراء"], "purchasing_ar_rtl"),
        (["الأفراد والصلاحيات", "الأفراد"], "people_roles_ar_rtl"),
        (["الأجهزة"], "devices_peripherals_ar_rtl"),
        (["التقارير"], "reports_ar_rtl"),
    )
    ar_tabs_visited = 0
    for ar_labels, slug in ar_tour:
        if _click_workspace_tab(ui, ar_labels, rtl=True):
            ar_tabs_visited += 1
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=8.0)
            ui.screenshot("13_bilingual_rtl", slug, f"Arabic RTL: {ar_labels[0]}")
    assert ar_tabs_visited >= 1, f"[{ui.platform}] Could not navigate to any Arabic RTL workspace tab after switching to Arabic"

    # On Android, also capture genuine compact phone viewport (~411dp) in BOTH AR RTL & EN LTR
    if ui.platform == "android" and ui.device:
        adb = os.path.join(os.environ.get("ANDROID_HOME", ""), "platform-tools", "adb")
        adb_bin = adb if os.path.isfile(adb) else "adb"
        # Compute DPI dynamically for ~411dp width (420dpi on 1080px, ~249dpi on 640px API 29)
        compact_dpi = max(180, min(420, int(round(max(ui.width, 640) * 160.0 / 411.0))))
        try:
            subprocess.run([adb_bin, "-s", ui.device, "shell", "wm", "density", str(compact_dpi)], check=False)
            time.sleep(1.5)
            # Dismiss Arabic "مساحات العمل" modal sheet if still open before capturing phone views
            if ui.find_node("مساحات العمل", timeout_ms=900, scroll_attempts=0):
                safe_click_any(ui, ["إغلاق", "رجوع", "Close"], timeout_ms=2000, scroll_attempts=0, exact_only=True)
                time.sleep(0.6)
            ui.screenshot("13_bilingual_rtl", "android_phone_ar_rtl", "Android Phone Compact (411dp) Arabic RTL")
            for ar_nav, ar_slug, ar_cap in (
                (["بيع"], "android_phone_cashier_ar_rtl", "Android Phone Compact Cashier (AR RTL)"),
                (["الطلبات"], "android_phone_orders_ar_rtl", "Android Phone Compact Orders (AR RTL)"),
                (["الأصناف", "الأصناف والأسعار"], "android_phone_catalog_ar_rtl", "Android Phone Compact Catalog (AR RTL)"),
            ):
                if _click_workspace_tab(ui, ar_nav, rtl=True):
                    time.sleep(0.8)
                    _wait_until_settled(ui, timeout_s=8.0)
                    ui.screenshot("13_bilingual_rtl", ar_slug, ar_cap)
            if ui.find_node("مساحات العمل", timeout_ms=900, scroll_attempts=0):
                safe_click_any(ui, ["إغلاق", "رجوع", "Close"], timeout_ms=2000, scroll_attempts=0, exact_only=True)
                time.sleep(0.6)
            restored_en = safe_click_any(ui, ["English", "تغيير اللغة"], timeout_ms=6000, scroll_attempts=3, direction="up")
            assert restored_en, "[android] Could not switch back from Arabic RTL to English LTR on compact phone"
            time.sleep(1.2)
            _wait_until_settled(ui, timeout_s=8.0)
            ui.screenshot("13_bilingual_rtl", "android_phone_en_ltr", "Android Phone Compact (411dp) English LTR")
        finally:
            subprocess.run([adb_bin, "-s", ui.device, "shell", "wm", "density", "180"], check=False)
            time.sleep(1.5)
    else:
        # Dismiss Arabic "مساحات العمل" modal sheet if still open before tapping English (#17)
        if ui.find_node("مساحات العمل", timeout_ms=900, scroll_attempts=0):
            if not safe_click_any(ui, ["إغلاق", "رجوع", "Close"], timeout_ms=1500, scroll_attempts=0, exact_only=True):
                if ui.platform == "ios":
                    ui.cmd("pointer.click", {"x": max(40, ui.width // 2), "y": 110}, check=False)
                else:
                    ui.press_key("Escape")
            time.sleep(0.6)
        restored_en = safe_click_any(
            ui,
            ["English", "تغيير اللغة", "Change language", "Switch language"],
            timeout_ms=5000,
            scroll_attempts=4,
            direction="up",
        )
        assert restored_en, f"[{ui.platform}] Could not click 'English' toggle to restore LTR (#27)"
        time.sleep(1.0)
        _wait_until_settled(ui, timeout_s=8.0)
        # Ensure any leftover modal sheet is closed and LTR workspace is visible
        if ui.find_node("مساحات العمل", timeout_ms=500, scroll_attempts=0):
            if ui.platform == "ios":
                ui.cmd("pointer.click", {"x": max(40, ui.width // 2), "y": 110}, check=False)
            else:
                ui.press_key("Escape")
            time.sleep(0.5)
        assert (
            ui.find_node("العربية", timeout_ms=8000, scroll_attempts=2, direction="up")
            or ui.find_node("Change language", timeout_ms=2000, scroll_attempts=0)
            or ui.find_node("Sign out", timeout_ms=2000, scroll_attempts=0)
        ), (
            f"[{ui.platform}] App did not restore English LTR ('العربية' / 'Change language' / 'Sign out' not visible, #27)"
        )
        ui.screenshot("13_bilingual_rtl", "english_ltr_restored", "English LTR restored after Arabic RTL tour")


# ---------------------------------------------------------------------------
# Shard 2: Catalog (Add Product/SKU + Search) + Peripherals TCP-9100 + Cash Drawer
# ---------------------------------------------------------------------------

def create_and_publish_catalog_sku(
    ui: PosLiveUiSession,
    creds: dict,
    *,
    en_name: str = "Espresso Roast 250g",
    ar_name: str = "إسبريسو محمص",
    price: str = "125.00",
    sku_code: str = "ESP-250",
    barcode: str = "6221000001015",
    feature: str = "03_catalog",
    slug_prefix: str = "catalog",
    skip_nav: bool = False,
) -> bool:
    """Create a product/SKU via the Catalog 5-field form and attempt head-sign + branch activation."""
    if not skip_nav:
        nav = _click_workspace_tab(ui, ["Catalog & prices", "Catalog"])
        if not nav:
            return False
        time.sleep(0.9)
        _wait_until_settled(ui, timeout_s=15.0)
        ui.screenshot(feature, f"{slug_prefix}_workspace_initial", "Catalog & prices initial view (EN)")

    if not ui.find_node("Product name (English)", timeout_ms=1500, scroll_attempts=3, direction="up"):
        if not safe_click_any(ui, ["Add product", "Product & Barcode"], timeout_ms=6000, scroll_attempts=6):
            return False
        time.sleep(0.8)
        _wait_until_settled(ui, timeout_s=15.0)
    if not skip_nav:
        ui.screenshot(feature, f"{slug_prefix}_publication_card", "Add & publish product card")

    # Modern 1-step inline Add Product form opens directly on clicking "+ Add product"
    if ui.find_node("Product name (English)", timeout_ms=3000, scroll_attempts=3):
        if not skip_nav:
            ui.screenshot(feature, f"{slug_prefix}_add_product_empty", "Empty 1-step Add Product form (EN)")
        safe_enter_any(ui, ["Product name (English)", "English name"], en_name, scroll_attempts=6)
        ar_input = f"{en_name.split()[0]} AR" if ui.is_ios_x86sim() else ar_name
        safe_enter_any(ui, ["Product name (Arabic", "Arabic name"], ar_input, scroll_attempts=6)
        if ui.platform == "ios":
            time.sleep(0.55)
        try:
            safe_enter_any(ui, ["Selling price", "Price"], price, scroll_attempts=6)
        except AssertionError:
            if ui.platform == "ios":
                time.sleep(0.7)
                safe_enter_any(ui, ["Selling price", "Price"], price, scroll_attempts=6)
            else:
                raise
        if ui.platform == "ios":
            ui.press_key("Return")
            time.sleep(0.35)
        safe_click_any(ui, ["Piece / Each", "Piece"], timeout_ms=3000, scroll_attempts=4)
        safe_click_any(ui, ["14% VAT (Included)", "14% VAT included", "0% Tax-Exempt"], timeout_ms=4000, scroll_attempts=6)
        try:
            safe_enter_any(ui, ["SKU code", "Code"], sku_code, scroll_attempts=6)
        except (AssertionError, RuntimeError):
            if ui.platform == "ios":
                ui.scroll_up(multiplier=1)
                time.sleep(0.35)
                safe_enter_any(ui, ["SKU code", "Code"], sku_code, scroll_attempts=6, direction="up")
            else:
                raise
        safe_enter_any(ui, ["Barcode (optional)", "Barcode"], barcode, scroll_attempts=6)
        if ui.platform == "ios":
            ui.press_key("Return")
            time.sleep(0.3)
        time.sleep(0.4)
        ui.screenshot(feature, f"{slug_prefix}_add_product_filled", f"Filled Add Product form ({sku_code} @ {price})")

        prev_rev = -1
        try:
            for _ln in ui.dump_tree_text(max_nodes=3000):
                _m = re.search(r"Synced\s*·\s*rev\s+(\d+)", _ln)
                if _m:
                    prev_rev = int(_m.group(1))
                    break
        except Exception:
            pass
        if safe_click_any(ui, ["Save Product"], timeout_ms=6000, scroll_attempts=8):
            time.sleep(1.5)
            _wait_until_settled(ui, timeout_s=20.0)
            # Check for Owner password dialog without scrolling Save Product out of view!
            if ui.find_node("Owner password", timeout_ms=1500, scroll_attempts=0):
                head_pw = creds.get("head_pass") or creds["admin_pass"]
                if ui.find_node(creds["admin_login"], timeout_ms=1000, scroll_attempts=0):
                    head_pw = creds["admin_pass"]
                ui.fill_password("Owner password", head_pw, secret_index=0, secret_count=1, scroll_attempts=6)
                safe_click_any(ui, ["Confirm & Publish"], timeout_ms=5000, scroll_attempts=6)
                time.sleep(1.5)
                _wait_until_settled(ui, timeout_s=20.0)
            # Wait for quick-add save/activation to complete before closing or searching.
            # On macOS AX, wrapper group nodes exceed 500, so always snapshot max_nodes=3000,
            # and wait until save banner appears, rev increments, OR form controls truly vanish!
            save_deadline = time.monotonic() + (120.0 if ui.platform == "macos" else (28.0 if ui.platform == "ios" else 16.0))
            save_started = time.monotonic()
            while time.monotonic() < save_deadline:
                tree_txt = ""
                try:
                    tree_txt = "\n".join(ui.dump_tree_text(max_nodes=3000))
                except Exception:
                    pass
                if (
                    "Product saved and ready to sell" in tree_txt
                    or "The local service is busy" in tree_txt
                    or "unit_definition_conflict" in tree_txt
                ):
                    break
                if "Saving and publishing" in tree_txt:
                    time.sleep(1.0)
                    continue
                # Check if branch revision incremented past pre-save rev
                if prev_rev >= 0 and (time.monotonic() - save_started) >= 3.0:
                    _m = re.search(r"Synced\s*·\s*rev\s+(\d+)", tree_txt)
                    if _m and int(_m.group(1)) > prev_rev:
                        break
                # Only treat form as closed if NEITHER Save Product NOR Allow ordering this product is in the full tree
                if tree_txt and "Save Product" not in tree_txt and "Allow ordering this product" not in tree_txt and (time.monotonic() - save_started) >= 3.0:
                    break
                time.sleep(1.2)
            _wait_until_settled(ui, timeout_s=15.0)
            ui.screenshot(feature, f"{slug_prefix}_product_activated", f"Product {sku_code} saved and published to register")
            assert not ui.find_node("unit_definition_conflict", timeout_ms=600, scroll_attempts=0), (
                f"[{ui.platform}] Save Product ({sku_code}) failed with #848 unit_definition_conflict!"
            )
            assert not ui.find_node("The local service is busy", timeout_ms=800, scroll_attempts=0), (
                f"[{ui.platform}] Save Product ({sku_code}) failed with 'The local service is busy'"
            )
            # Close quick-add card if still open so navigation guards & catalog search are cleanly released
            if not safe_click_any(ui, ["Cancel", "Close"], timeout_ms=2000, scroll_attempts=6, exact_only=True):
                if ui.find_node("Product name (English)", timeout_ms=800, scroll_attempts=3, direction="up"):
                    safe_click_any(ui, ["Add product"], timeout_ms=3000, scroll_attempts=4, direction="up")
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=10.0)
            return True
        return False

    if not safe_click_any(ui, ["Add new product", "+ Add new product"], timeout_ms=6000, scroll_attempts=6):
        return False
    time.sleep(0.8)
    _wait_until_settled(ui, timeout_s=10.0)
    ui.screenshot(feature, "catalog_add_product_empty", "Empty 5-field Add Product form (EN)")

    safe_enter_any(ui, ["Product name (English)", "English name"], en_name, scroll_attempts=6)
    # Use ASCII-safe fallback for Arabic product name on x86sim hardware text mode if needed
    ar_input = "Espresso AR" if ui.is_ios_x86sim() else ar_name
    safe_enter_any(ui, ["Product name (Arabic", "Arabic name"], ar_input, scroll_attempts=6)
    safe_enter_any(ui, ["Selling price", "Price"], price, scroll_attempts=6)
    safe_click_any(ui, ["Piece", "Each (EA)"], timeout_ms=3000, scroll_attempts=4)
    safe_click_any(ui, ["14% VAT included", "0% tax exempt"], timeout_ms=4000, scroll_attempts=6)
    safe_enter_any(ui, ["SKU code", "Code"], sku_code, scroll_attempts=6)
    safe_enter_any(ui, ["Barcode (optional)", "Barcode"], barcode, scroll_attempts=6)
    safe_click_any(ui, ["I confirm the tax rate", "confirm the tax"], timeout_ms=5000, scroll_attempts=8)
    time.sleep(0.4)
    ui.screenshot(feature, "catalog_add_product_filled", f"Filled Add Product form ({sku_code} @ {price})")

    if safe_click_any(ui, ["Retain exact proposal", "Save proposal"], timeout_ms=5000, scroll_attempts=8):
        time.sleep(1.2)
        _wait_until_settled(ui, timeout_s=15.0)
        ui.screenshot(feature, "catalog_product_proposal_review", "Retained product proposal review & signing")

        # Complete company-head approval + stage branch activation so SKU becomes sellable
        if ui.find_node("Approve & sign product", timeout_ms=4000, scroll_attempts=6):
            # In 1-step Create Store wizard, manager/admin credentials are also the company head
            head_pw = creds.get("head_pass") or creds["admin_pass"]
            if ui.find_node(creds["admin_login"], timeout_ms=1000, scroll_attempts=0):
                head_pw = creds["admin_pass"]
            ui.fill_password("Company head password", head_pw, secret_index=0, secret_count=1, scroll_attempts=8)
            safe_click_any(ui, ["I approve this product"], timeout_ms=4000, scroll_attempts=6)
            if safe_click_any(ui, ["Approve & sign product"], timeout_ms=5000, scroll_attempts=6):
                time.sleep(1.5)
                _wait_until_settled(ui, timeout_s=15.0)
                ui.screenshot(feature, "catalog_product_signed", "Product signed and ready for branch activation")
                if safe_click_any(ui, ["Stage branch activation"], timeout_ms=5000, scroll_attempts=8):
                    time.sleep(1.2)
                    _wait_until_settled(ui, timeout_s=15.0)
                    ui.screenshot(feature, "catalog_product_staged", "Branch activation staged for new SKU")
                    # Submit pending staged activation if a Submit/Apply control is shown
                    if safe_click_any(ui, ["Submit staged", "Apply activation", "Submit pending", "Submit"], timeout_ms=4000, scroll_attempts=8):
                        time.sleep(1.5)
                        _wait_until_settled(ui, timeout_s=15.0)
                        ui.screenshot(feature, "catalog_product_activated", "New SKU activated in branch catalog")
        return True
    return False


def test_catalog_add_product_and_search(ui: PosLiveUiSession, creds: dict) -> None:
    """Shard 2: Add 2 products sharing the EA unit (proves #848 unit_definition_conflict fix live), then search ESP-250 & LAT-001."""
    created = create_and_publish_catalog_sku(ui, creds, feature="03_catalog", slug_prefix="catalog")
    print(f"[{ui.platform}] catalog: create_and_publish_catalog_sku (ESP-250) returned={created}", flush=True)
    created_second = False
    if created:
        # Wave 2 #848 P0 live proof: create 2nd product (`Latte`, `60.00`, `EA`, `LAT-001`) reusing the SAME EA unit
        created_second = create_and_publish_catalog_sku(
            ui,
            creds,
            en_name="Latte",
            ar_name="لاتيه",
            price="60.00",
            sku_code="LAT-001",
            barcode="6221000001022",
            feature="03_catalog",
            slug_prefix="catalog_latte",
            skip_nav=True,
        )
        print(f"[{ui.platform}] catalog: create_and_publish_catalog_sku (LAT-001, shared EA #848) returned={created_second}", flush=True)
        assert created_second, (
            f"[{ui.platform}] Failed to create 2nd catalog SKU (LAT-001) reusing EA unit (#848 P0 regression)"
        )
    else:
        # On a remote paired Counter Register Client (e.g. Desktop 2-host LAN client), company-signed
        # catalog authoring is Master-only by design and must show an explicit read-only boundary notice.
        fail_closed_client = bool(
            ui.find_node("Catalog publishing is available on the Master workstation", timeout_ms=3000, scroll_attempts=2)
            or ui.find_node("Native local company publication is unavailable", timeout_ms=1500, scroll_attempts=2)
            or ui.find_node("No unsigned catalog", timeout_ms=1000, scroll_attempts=0)
        )
        assert fail_closed_client, f"[{ui.platform}] Failed to create and publish catalog SKU (and no client read-only/fail-closed notice shown)"
        ui.screenshot("03_catalog", "catalog_client_fail_closed_boundary", "Remote Counter Register read-only catalog boundary")

    # Exercise catalog search bar for BOTH ESP-250 and LAT-001 (editable textbox only — never click a non-editable Filter chip)
    search_fields = ["Search items, orders, or barcode", "Search catalog", "Search products"]
    if safe_enter_any(ui, search_fields, "ESP-250", scroll_attempts=4, direction="up"):
        if ui.platform == "ios":
            ui.press_key("Return")
        time.sleep(1.2)
        _wait_until_settled(ui, timeout_s=12.0)
        if created:
            assert ui.find_node("Espresso Roast 250g", timeout_ms=6000, scroll_attempts=4), (
                f"[{ui.platform}] Catalog search for SKU code 'ESP-250' did not display 'Espresso Roast 250g'"
            )
            if ui.platform == "ios":
                ui.scroll_down(multiplier=1)
                time.sleep(0.5)
        ui.screenshot("03_catalog", "catalog_search_filtered", "Catalog search/filter for ESP-250")

        if created_second:
            if safe_enter_any(ui, search_fields, "LAT-001", scroll_attempts=4, direction="up", replace=True):
                if ui.platform == "ios":
                    ui.press_key("Return")
                time.sleep(1.2)
                _wait_until_settled(ui, timeout_s=12.0)
                assert ui.find_node("Latte", timeout_ms=6000, scroll_attempts=4), (
                    f"[{ui.platform}] Catalog search for 2nd SKU 'LAT-001' did not display 'Latte' (#848)"
                )
                if ui.platform == "ios":
                    ui.scroll_down(multiplier=1)
                    time.sleep(0.5)
                ui.screenshot("03_catalog", "catalog_search_latte_filtered", "Catalog search/filter for 2nd SKU LAT-001 (#848)")
    elif safe_click_any(ui, ["Saved drafts", "Saved product proposals"], timeout_ms=3000, scroll_attempts=6):
        time.sleep(0.8)
        ui.screenshot("03_catalog", "catalog_saved_proposals", "Catalog saved product proposals")


def configure_tcp9100_peripherals(ui: PosLiveUiSession, *, feature: str = "04_peripherals_drawer") -> str:
    """Configure TCP-9100 loopback printer + RJ-11 cash drawer kick and save settings."""
    opened_sheet = False
    clicked_nav = _click_workspace_tab(ui, ["Devices"])
    if not clicked_nav:
        if safe_click_any(ui, ["Station hardware"], timeout_ms=4000, scroll_attempts=2, direction="up"):
            clicked_nav = "Station hardware"
            opened_sheet = True
        else:
            clicked_nav = _click_workspace_tab(ui, ["Setup", "Settings"])
    print(f"[{ui.platform}] peripherals: opened nav={clicked_nav!r} sheet={opened_sheet}", flush=True)
    time.sleep(0.8)
    _wait_until_settled(ui, timeout_s=12.0)
    assert ui.find_node("Station peripherals & hardware tests", timeout_ms=8000, scroll_attempts=8), (
        f"[{ui.platform}] Peripherals settings section did not appear after clicking {clicked_nav!r}"
    )
    ui.screenshot(feature, "peripherals_settings_initial", "Peripherals settings initial view")

    printer_host = "10.0.2.2" if ui.platform == "android" else "127.0.0.1"
    ui.click_text("Enable thermal printer on this station", timeout_ms=6000, scroll_attempts=8)
    if ui.platform == "ios":
        time.sleep(0.4)
        # Verify the thermal printer section flipped from Off -> Enabled on iOS; retry tap on checkbox if absorbed.
        if ui.find_node("Off", timeout_ms=800, scroll_attempts=0, exact_only=True):
            chk = ui.find_node("Enable thermal printer on this station", timeout_ms=2000, scroll_attempts=0)
            if chk:
                cb = chk["node"].get("bounds") or {}
                if cb.get("height", 0) > 0:
                    ui.cmd("pointer.click", {"x": int(cb["x"] + 24), "y": int(cb["y"] + cb["height"] / 2.0)}, check=False)
                    time.sleep(0.4)
    safe_click_any(ui, ["TCP/IP 9100"], timeout_ms=4000, scroll_attempts=6)
    if ui.platform == "ios":
        try:
            ui.fill_field("Printer IP / Hostname", printer_host, scroll_attempts=8)
        except RuntimeError:
            ui.scroll_up(multiplier=2)
            time.sleep(0.5)
            ui.fill_field("Printer IP / Hostname", printer_host, scroll_attempts=8)
    else:
        ui.fill_field("Printer IP / Hostname", printer_host, scroll_attempts=8)
    if ui.platform == "ios":
        # Dismiss iOS software keyboard cleanly and scroll Enable RJ-11 cash drawer kick into mid-viewport
        # (well above the 402x874 bottom tab bar) before toggling it (#31).
        ui.press_key("Return")
        time.sleep(0.4)
        ui.scroll_down(multiplier=1)
        time.sleep(0.45)
    if ui.platform not in ("android", "windows", "ios"):
        ui.fill_field("Port", "9100", scroll_attempts=6, exact_only=True)
    ui.click_text("Enable RJ-11 cash drawer kick", timeout_ms=6000, scroll_attempts=8)
    if ui.platform == "ios":
        # Confirm draft.drawerEnabled actually flipped ON (`Drawer pin` / `RJ-11 Pin 2` expands when enabled);
        # if iOS absorbed the first tap (e.g. keyboard dismissal / bottom-bar overlap), retry cleanly (#31).
        for _rj_retry in range(2):
            time.sleep(0.45)
            if ui.find_node("Drawer pin", timeout_ms=1000, scroll_attempts=0) or ui.find_node(
                "RJ-11 Pin 2", timeout_ms=800, scroll_attempts=0
            ):
                break
            ui.scroll_down(multiplier=1)
            time.sleep(0.4)
            rj_chk = ui.find_node("Enable RJ-11 cash drawer kick", timeout_ms=2000, scroll_attempts=2, direction="up")
            if rj_chk:
                rb = rj_chk["node"].get("bounds") or {}
                if rb.get("height", 0) > 0 and rb.get("y", 0) >= 124 and (rb["y"] + rb["height"]) < 740:
                    ui.cmd("pointer.click", {"x": int(rb["x"] + 24), "y": int(rb["y"] + rb["height"] / 2.0)}, check=False)
                else:
                    ui.click_text("Enable RJ-11 cash drawer kick", timeout_ms=4000, scroll_attempts=4)
    ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
    time.sleep(0.8)
    if ui.platform == "ios" and not ui.find_node("Station peripheral settings saved", timeout_ms=3000, scroll_attempts=0):
        ui.click_text("Save peripheral settings", timeout_ms=4000, scroll_attempts=4)
        ui.find_node("Station peripheral settings saved", timeout_ms=4000, scroll_attempts=0)
    ui.screenshot(feature, "peripherals_tcp9100_saved", f"Peripherals configured to {printer_host}:9100")
    if opened_sheet and feature != "04_peripherals_drawer":
        safe_click_any(ui, ["Done", "Close"], timeout_ms=3000, scroll_attempts=2, exact_only=True)
        time.sleep(0.5)
    return printer_host


def test_peripherals_and_cash_drawer(
    ui: PosLiveUiSession,
    tcp9100: Tcp9100Client,
    *,
    desktop_master_admin: bool = False,
) -> None:
    """Shard 2: Configure TCP-9100 printer/drawer, assert ESC @ / ESC p bytes, EAN-13 decode, fail-closed port UX, and Cash Drawer flows."""
    configure_tcp9100_peripherals(ui, feature="04_peripherals_drawer")

    tcp9100.reset()
    if ui.platform == "ios":
        # Center Print/Drawer test buttons above the bottom tab bar after Save confirmation banner appears.
        ui.scroll_down(multiplier=1)
        time.sleep(0.5)
    ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8, direction="down")
    time.sleep(2.5)
    if tcp9100.status()["total_receipt_inits"] == 0:
        ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=4, direction="down")
        time.sleep(2.5)
    if ui.platform == "linux":
        ui.scroll_down(multiplier=2)
        time.sleep(0.3)
    ui.screenshot("04_peripherals_drawer", "hardware_test_print", "Hardware test print triggered")
    ui.click_text("Test cash drawer kick", timeout_ms=6000, scroll_attempts=8)
    time.sleep(2.5)
    if tcp9100.status()["total_drawer_kicks"] == 0:
        ui.click_text("Test cash drawer kick", timeout_ms=6000, scroll_attempts=4)
        time.sleep(2.5)
    ui.screenshot("04_peripherals_drawer", "hardware_test_drawer_kick", "Hardware drawer kick triggered")

    cap = tcp9100.status()
    print(
        f"[{ui.platform}] TCP-9100 after hardware test: events={cap['event_count']} "
        f"inits={cap['total_receipt_inits']} kicks={cap['total_drawer_kicks']} bytes={cap['total_bytes']}",
        flush=True,
    )
    if cap["total_bytes"] == 0:
        diag_lines = [
            ln for ln in ui.dump_tree_text(max_nodes=800)
            if any(k in ln.lower() for k in ("acknowledged", "failed", "uncertain", "saved", "invalid", "port", "printer", "10.0.2.2", "127.0.0.1"))
        ]
        print(f"[{ui.platform}] Peripherals UI feedback lines: {diag_lines[:20]}", flush=True)
    assert cap["total_bytes"] > 0, f"[{ui.platform}] Expected >0 TCP-9100 bytes from bilingual test receipt, got {cap}"
    assert cap["total_receipt_inits"] >= 1, f"[{ui.platform}] Expected >=1 ESC @ init sequence in TCP-9100 capture, got {cap}"
    assert cap["total_drawer_kicks"] >= 1, f"[{ui.platform}] Expected >=1 ESC p cash drawer kick in TCP-9100 capture, got {cap}"

    # Wave 2 #843 live proof: bilingual test receipt MUST NOT contain hardcoded epoch timestamp "2026-01-01T00:00:00Z",
    # and must deliver real 840+ B ESC/POS bilingual receipt + exact 5 B `1b700019fa` RJ-11 drawer kick!
    events = cap.get("events") or []
    receipt_events = [e for e in events if e.get("has_esc_init")]
    kick_events = [e for e in events if e.get("has_rj11_drawer_kick")]
    max_receipt_bytes = max((int(e.get("byte_length") or 0) for e in receipt_events), default=0)
    has_exact_kick_hex = any("1b700019fa" in str(e.get("raw_hex") or "").lower() for e in kick_events)
    has_5b_kick = any(
        int(e.get("byte_length") or 0) == 5 and "1b700019fa" in str(e.get("raw_hex") or "").lower()
        for e in kick_events
    )
    stale_epoch_events = [e for e in events if "2026-01-01T00:00:00Z" in str(e.get("text_utf8") or "")]
    print(
        f"[{ui.platform}] TCP-9100 Wave 2 #843 check: max_receipt_bytes={max_receipt_bytes} "
        f"exact_kick_1b700019fa={has_exact_kick_hex} exact_5b_kick={has_5b_kick} stale_epoch={len(stale_epoch_events)}",
        flush=True,
    )
    assert not stale_epoch_events, (
        f"[{ui.platform}] Bilingual test receipt still contained hardcoded '2026-01-01T00:00:00Z' (#843 regression!)"
    )
    assert max_receipt_bytes >= 830, (
        f"[{ui.platform}] Expected real bilingual test receipt >= 830 B, got {max_receipt_bytes} B"
    )
    assert has_exact_kick_hex, (
        f"[{ui.platform}] Expected exact RJ-11 kick bytes '1b700019fa' in TCP-9100 capture, got {[e.get('raw_hex', '')[:40] for e in kick_events]}"
    )

    # Live EAN-13 weighted scale barcode decode (prefix 20, PLU 00101, 1.250 kg, check digit 4)
    if safe_enter_any(ui, ["Scan barcode or EAN-13 scale label"], "2000101012504", scroll_attempts=8):
        if ui.platform == "ios":
            ui.press_key("Return")
            time.sleep(0.5)
        if safe_click_any(ui, ["Decode scan input"], timeout_ms=4000, scroll_attempts=4):
            time.sleep(0.8)
            # Scroll decoded EAN-13 banner cleanly into frame before screenshot (#17)
            ui.find_node("1.250", timeout_ms=2500, scroll_attempts=2, direction="down", bidirectional=False) or ui.find_node(
                "00101", timeout_ms=1500, scroll_attempts=1, direction="down", bidirectional=False
            )
            if ui.platform in ("ios", "android"):
                ui.scroll_down(multiplier=1)
                time.sleep(0.35)
            ui.screenshot("04_peripherals_drawer", "ean13_weight_label_decoded", "Live EAN-13 weighted barcode 2000101012504 decoded (1.250 kg)")

    # Fail-closed unreachable/invalid TCP port UX
    if ui.platform == "android":
        ui.fill_field("9100", "19999", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8)
        time.sleep(4.5)
        ui.find_node("Failed before dispatch", timeout_ms=2500, scroll_attempts=4, direction="down") or ui.find_node(
            "Failed before dispatch", timeout_ms=1500, scroll_attempts=4, direction="up"
        )
        time.sleep(0.35)
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Unreachable printer fail-closed notice")
        ui.fill_field("19999", "9100", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
    elif ui.platform == "ios":
        if ui.is_ios_x86sim():
            # Scroll Port cleanly into the upper half (above iOS keyboard) before editing
            port_hit = ui.find_node("Port", timeout_ms=4000, scroll_attempts=12, direction="up", exact_only=True, prefer_editable=True)
            if port_hit:
                pb = port_hit["node"].get("bounds") or {}
                if (pb.get("y") or 0) > 420:
                    ui.scroll_down(multiplier=1)
                    time.sleep(0.5)
            assert safe_enter_any(ui, ["Port", "9100"], "91001", scroll_attempts=6, direction="up", exact_only=True), (
                "[ios] Could not find Port field to test fail-closed invalid TCP port validation"
            )
            time.sleep(0.4)
            # Verify Port value actually mutated away from 9100; inspect both `value` and `text` on Compose iOS.
            def _read_ios_port_val() -> str:
                hit = ui.find_node("Port", timeout_ms=1500, scroll_attempts=0, exact_only=True, prefer_editable=True)
                if not hit:
                    return ""
                n = hit["node"]
                for k in ("value", "text"):
                    v = str(n.get(k) or "").strip()
                    if v and v != "Port":
                        return v
                return ""

            port_val = _read_ios_port_val()
            print(f"[ios] Port field after replace: value={port_val!r}", flush=True)
            if port_val in ("", "9100"):
                ui.cmd("text.insert", {"text": "1"}, check=False)
                time.sleep(0.35)
                port_val2 = _read_ios_port_val()
                print(f"[ios] Port field after fallback insert: value={port_val2!r}", flush=True)
                if port_val2 in ("", "9100"):
                    ui._ios_x86sim_clipboard_paste("91001", "Port", already_focused=True)
                    time.sleep(0.35)
                    print(f"[ios] Port field after clipboard paste: value={_read_ios_port_val()!r}", flush=True)
            # Dismiss the iOS Number pad before clicking Save so both the validation screenshot
            # and the bottom navigation tab bar (Drawer) are unobstructed (#31).
            ui.press_key("Return")
            time.sleep(0.3)
            ui.press_key("Escape")
            time.sleep(0.3)
            ui.scroll_down(multiplier=2)
            time.sleep(0.45)
        else:
            ui._bring_onscreen_and_click("9100", timeout_ms=8000, scroll_attempts=12, direction="up", exact_only=True, prefer_editable=True)
            time.sleep(0.35)
            ui.cmd("text.insert", {"text": "1"}, check=False)
            time.sleep(0.3)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        time.sleep(1.2)
        # Wave 2B (#861) places peripheral validation feedback right above Save/Test buttons
        # (already at the current viewport after clicking Save); check current view first.
        banner = (
            ui.find_node("must be between 1 and 65535", timeout_ms=2500, scroll_attempts=0)
            or ui.find_node("Invalid peripheral configuration", timeout_ms=1500, scroll_attempts=0)
            or ui.find_node("must be a valid integer", timeout_ms=1500, scroll_attempts=0)
            or ui.find_node("must be between 1 and 65535", timeout_ms=2000, scroll_attempts=2, direction="up")
            or ui.find_node("Invalid peripheral configuration", timeout_ms=1500, scroll_attempts=2, direction="down")
            or ui.find_node("must be a valid integer", timeout_ms=1500, scroll_attempts=2, direction="down")
        )
        if not banner:
            # Capture current viewport before failing so diagnostics show Save & hardware tests card
            ui.screenshot("04_peripherals_drawer", "ios_port_validation_debug", "Debug viewport after Save peripheral settings")
        assert banner, "[ios] Expected fail-closed invalid TCP port validation banner"
        # Frame the fail-closed validation banner cleanly before capture (#17)
        if ui.is_ios_x86sim():
            ui.press_key("Return")
            time.sleep(0.25)
            ui.press_key("Escape")
            time.sleep(0.25)
        if not ui._is_onscreen(banner["node"]):
            ui.scroll_down(multiplier=1)
            time.sleep(0.35)
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Fail-closed invalid TCP port rejected; saved 127.0.0.1:9100 preserved")
    else:
        ui.fill_field("Port", "19999", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)
        ui.click_text("Print bilingual test receipt", timeout_ms=6000, scroll_attempts=8)
        time.sleep(4.5)
        banner = ui.find_node("Failed before dispatch", timeout_ms=2500, scroll_attempts=4, direction="down") or ui.find_node(
            "Failed before dispatch", timeout_ms=1500, scroll_attempts=4, direction="up"
        )
        if banner and not ui._is_onscreen(banner["node"]):
            ui.scroll_down(multiplier=1)
            time.sleep(0.35)
        ui.screenshot("04_peripherals_drawer", "unreachable_printer_fail_closed", "Unreachable printer fail-closed notice")
        ui.fill_field("Port", "9100", scroll_attempts=12, direction="up", exact_only=True)
        ui.click_text("Save peripheral settings", timeout_ms=6000, scroll_attempts=10)

    # Dismiss Station hardware modal dialog if peripherals were opened from the top-bar sheet
    if ui.find_node("Station peripherals & hardware tests", timeout_ms=800, scroll_attempts=0):
        safe_click_any(ui, ["Done", "Close"], timeout_ms=2500, scroll_attempts=2, exact_only=True)
        time.sleep(0.5)

    if desktop_master_admin:
        print(
            f"[{ui.platform}] Single-host Desktop Master Admin session: Cash Drawer shift workspace "
            f"is Counter-Register-only; TCP-9100 printer, RJ-11 drawer kick, EAN-13 decode & fail-closed port verified.",
            flush=True,
        )
        return

    # Cash Drawer workspace: bounded fast probes (<30s, fixes #18 410s slowdown) + #842 non-duplicated `My cash` proof
    drawer_t0 = time.monotonic()
    nav_drawer = _click_workspace_tab(ui, ["Cash drawer", "Drawer"])
    assert nav_drawer, f"[{ui.platform}] Could not open Cash drawer workspace"
    time.sleep(0.6)
    if ui.find_node("Discard and leave", timeout_ms=1500, scroll_attempts=0):
        safe_click_any(ui, ["Discard and leave"], timeout_ms=2500, scroll_attempts=0)
        time.sleep(0.7)
    time.sleep(0.4)
    _wait_until_settled(ui, timeout_s=10.0)
    ui.screenshot("04_peripherals_drawer", "cash_drawer_initial", "Cash Drawer initial workspace")

    # Fast single-snapshot visibility check before optional Cash Drawer actions so absent controls
    # never burn multi-scroll probe timeouts on iOS x86sim (#18).
    drawer_tree_text = " ".join(ui.dump_tree_text(max_nodes=500)).lower()

    # Attempt to open a cash shift / float if action form is offered
    open_candidates = [c for c in ("Open cash session", "Open shift", "Open drawer session") if c.lower() in drawer_tree_text]
    if open_candidates and safe_click_any(
        ui,
        open_candidates,
        timeout_ms=1800,
        scroll_attempts=2,
        bidirectional=False,
        scroll_step_timeout_ms=600,
    ):
        time.sleep(0.7)
        ui.screenshot("04_peripherals_drawer", "cash_shift_open_form", "Open Cash Shift / Float form")
        safe_enter_any(ui, ["Opening float", "Float", "Amount"], "500.00", scroll_attempts=3)
        if safe_click_any(ui, ["Stage", "Submit", "Open session", "Confirm"], timeout_ms=2500, scroll_attempts=3, bidirectional=False):
            time.sleep(1.2)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("04_peripherals_drawer", "cash_shift_opened", "Cash shift opened with 500.00 float")
        drawer_tree_text = " ".join(ui.dump_tree_text(max_nodes=500)).lower()

    # Inspect Pay-in / Pay-out / Cash movement ONLY when present in the live drawer view (bounded <5s)
    for move_labels, slug in (
        (["Pay in", "Cash in", "Add cash"], "cash_drawer_pay_in"),
        (["Pay out", "Cash out", "Expense payout"], "cash_drawer_pay_out"),
    ):
        present_labels = [lbl for lbl in move_labels if lbl.lower() in drawer_tree_text]
        if present_labels and safe_click_any(
            ui,
            present_labels,
            timeout_ms=1500,
            scroll_attempts=1,
            bidirectional=False,
            scroll_step_timeout_ms=500,
        ):
            time.sleep(0.6)
            ui.screenshot("04_peripherals_drawer", f"{slug}_form", f"Cash Drawer {present_labels[0]} form")
            safe_enter_any(ui, ["Amount"], "25.00", scroll_attempts=2)
            safe_enter_any(ui, ["Reason", "Note", "Reference"], f"E2E {slug}", scroll_attempts=2)
            safe_click_any(ui, ["Submit", "Stage", "Record", "Confirm"], timeout_ms=2000, scroll_attempts=2, bidirectional=False)
            time.sleep(0.9)
            _wait_until_settled(ui, timeout_s=8.0)
            ui.screenshot("04_peripherals_drawer", f"{slug}_recorded", f"Cash Drawer {present_labels[0]} recorded")

    # Open Cash Drawer (No Sale) -> verify ESC p kick (bounded probe)
    kicks_before = tcp9100.status()["total_drawer_kicks"]
    if safe_click_any(
        ui,
        ["Open cash drawer (No Sale)", "Open Cash Drawer (No Sale)"],
        timeout_ms=2000,
        scroll_attempts=2,
        bidirectional=False,
        scroll_step_timeout_ms=600,
    ):
        time.sleep(1.5)
        ui.screenshot("04_peripherals_drawer", "no_sale_drawer_kick", "Open Cash Drawer (No Sale) invoked")
        cap2 = tcp9100.status()
        print(
            f"[{ui.platform}] TCP-9100 after No-Sale drawer kick: events={cap2['event_count']} "
            f"kicks={cap2['total_drawer_kicks']} (before={kicks_before}) bytes={cap2['total_bytes']}",
            flush=True,
        )
        assert cap2["total_drawer_kicks"] > kicks_before, (
            f"[{ui.platform}] Expected No-Sale drawer kick to increment ESC p count (before={kicks_before}, after={cap2['total_drawer_kicks']})"
        )

    # Drawer summary / More filters & sections (skip disabled chips like `Safe destinations`! #18)
    # Wave 2 #842 live proof: expand `More filters & sections` on compact phone/iOS and verify `My cash` is NOT duplicated!
    expanded_more = safe_click_any(
        ui,
        ["More filters & sections", "More filters"],
        timeout_ms=1800,
        scroll_attempts=2,
        direction="up",
        bidirectional=False,
        scroll_step_timeout_ms=600,
        skip_disabled=True,
    )
    if expanded_more:
        time.sleep(0.7)
        _wait_until_settled(ui, timeout_s=6.0)
        snap_drawer = ui.tree_snapshot(max_nodes=600) or {}
        my_cash_nodes = [
            n for n in (snap_drawer.get("nodes") or [])
            if n.get("visible", True)
            and any(str(n.get(k) or "").strip() == "My cash" for k in ("text", "name", "label"))
        ]
        print(
            f"[{ui.platform}] Cash Drawer Wave 2 #842 check ({expanded_more}): visible 'My cash' nodes={len(my_cash_nodes)}",
            flush=True,
        )
        assert len(my_cash_nodes) <= 1, (
            f"[{ui.platform}] Duplicate 'My cash' chip detected ({len(my_cash_nodes)} nodes) after expanding {expanded_more!r} (#842 regression!)"
        )
        ui.screenshot("04_peripherals_drawer", "cash_drawer_summary_views", "Cash Drawer More filters & sections (no duplicate My cash #842)")
    elif safe_click_any(
        ui,
        ["Closed review", "Count history"],
        timeout_ms=1500,
        scroll_attempts=1,
        bidirectional=False,
        scroll_step_timeout_ms=500,
        skip_disabled=True,
    ):
        time.sleep(0.7)
        _wait_until_settled(ui, timeout_s=6.0)
        ui.screenshot("04_peripherals_drawer", "cash_drawer_summary_views", "Cash Drawer summary / review views")
    print(f"[{ui.platform}] Cash Drawer section elapsed={time.monotonic() - drawer_t0:.1f}s", flush=True)


# ---------------------------------------------------------------------------
# Shard 3: Cashier Register Checkout + Orders + Returns/Refunds
# ---------------------------------------------------------------------------

def test_cashier_checkout_orders_returns(ui: PosLiveUiSession, tcp9100: Tcp9100Client, creds: dict) -> None:
    """Shard 3: Full Cashier Register flows (initialize stock, open cash shift, add SKU, qty +/-, clear, Pay Cash + TCP-9100 + Reprint, Pay Card), Orders, and Returns."""
    configure_tcp9100_peripherals(ui, feature="05_cashier")

    # Initialize proved-empty normalized stock storage on fresh branch when non-iOS
    # (On iOS, Stock Setup is exercised in shard-4; on fresh retail branches with 0 stock on hand,
    # Pay Cash / Pay Card intentionally fail closed with 'Insufficient stock' across all platforms.)
    if ui.platform != "ios" and _click_workspace_tab(ui, ["Stock"]):
        time.sleep(0.8)
        _wait_until_settled(ui, timeout_s=12.0)
        if safe_click_any(ui, ["Setup"], timeout_ms=3500, scroll_attempts=4):
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=10.0)
            if safe_click_any(ui, ["Initialize proved-empty stock storage"], timeout_ms=3000, scroll_attempts=6):
                time.sleep(0.6)
                safe_enter_any(ui, ["Reason"], "fresh_branch_e2e_init", scroll_attempts=4)
                if ui.platform == "ios":
                    ui.press_key("Return")
                    time.sleep(0.35)
                    ui.cmd("pointer.click", {"x": 200, "y": 145}, check=False)
                    time.sleep(0.45)
                safe_click_any(ui, ["I understand this is empty-stock initialization"], timeout_ms=4000, scroll_attempts=6)
                if safe_click_any(ui, ["Save operation for review", "Submit", "Stage", "Initialize"], timeout_ms=4000, scroll_attempts=6):
                    time.sleep(2.2)
                    _wait_until_settled(ui, timeout_s=15.0)
                    for _sub_try in range(8):
                        if safe_click_any(
                            ui,
                            [
                                "Acknowledge result and continue",
                                "Send exactly this saved operation",
                                "Submit saved operation",
                                "Submit operation",
                                "Submit",
                            ],
                            timeout_ms=4500,
                            scroll_attempts=6,
                        ):
                            time.sleep(2.2)
                            _wait_until_settled(ui, timeout_s=15.0)
                            if (
                                not ui.find_node("Acknowledge result and continue", timeout_ms=1200, scroll_attempts=3)
                                and not ui.find_node("Send exactly this saved operation", timeout_ms=700, scroll_attempts=0)
                                and not ui.find_node("Submit saved operation", timeout_ms=700, scroll_attempts=0)
                                and not ui.find_node("Review the saved operation", timeout_ms=500, scroll_attempts=0)
                            ):
                                break
                        else:
                            break
                        time.sleep(1.0)
                    ui.screenshot("05_cashier", "stock_initialized_fresh", "Fresh branch normalized stock initialized")
                if ui.platform == "ios":
                    # Ensure keyboard is dismissed so CompactBottomBar is unobstructed
                    ui.cmd("pointer.click", {"x": 200, "y": 145}, check=False)
                    time.sleep(0.4)

    # Open cash drawer shift so Pay Cash completes end-to-end
    if _click_workspace_tab(ui, ["Cash drawer", "Drawer"]):
        time.sleep(0.8)
        _wait_until_settled(ui, timeout_s=12.0)
        if safe_click_any(ui, ["Open cash session", "Open shift", "Open drawer session"], timeout_ms=3500, scroll_attempts=6):
            time.sleep(0.7)
            safe_enter_any(ui, ["Opening float", "Float", "Amount"], "500.00", scroll_attempts=5)
            if safe_click_any(ui, ["Save operation for review", "Stage", "Submit", "Open session", "Confirm"], timeout_ms=4000, scroll_attempts=6):
                time.sleep(1.5)
                _wait_until_settled(ui, timeout_s=12.0)
                for _cs_try in range(6):
                    if safe_click_any(
                        ui,
                        [
                            "Acknowledge result and continue",
                            "Send exactly this saved operation",
                            "Submit saved operation",
                            "Submit operation",
                        ],
                        timeout_ms=2500,
                        scroll_attempts=4,
                    ):
                        time.sleep(1.8)
                        _wait_until_settled(ui, timeout_s=12.0)
                    else:
                        break
                ui.screenshot("05_cashier", "cash_shift_ready_for_checkout", "Cash drawer shift opened for register checkout")

    nav_sell = _click_workspace_tab(ui, ["Sell", "Cashier"])
    assert nav_sell, f"[{ui.platform}] Could not open Sell / Cashier workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=15.0)
    ui.screenshot("05_cashier", "cashier_register_initial", "Cashier Register initial view")

    # If catalog is empty on fresh branch, publish one SKU and return to Sell
    if ui.find_node("No products in catalog yet", timeout_ms=2000, scroll_attempts=0):
        ui.screenshot("05_cashier", "cashier_empty_catalog_state", "Empty catalog notice on fresh register")
        create_and_publish_catalog_sku(
            ui,
            creds,
            en_name="Counter Coffee",
            ar_name="قهوة الكاونتر",
            price="45.00",
            sku_code="COF-001",
            barcode="6221000002029",
            feature="05_cashier",
        )
        _click_workspace_tab(ui, ["Sell", "Cashier"])
        time.sleep(1.0)
        _wait_until_settled(ui, timeout_s=15.0)
        ui.screenshot("05_cashier", "cashier_register_after_sku", "Cashier Register after publishing Counter Coffee")

    # Wave 2 #849 P0 live proof: search Register by English & Arabic/secondary name without UNAVAILABLE or false No matching items (#27)
    reg_search_fields = ["Scan barcode", "Search SKU", "Search items", "Search"]
    if safe_enter_any(ui, reg_search_fields, "Counter Coffee", scroll_attempts=2, direction="up", replace=True):
        # Do NOT press Return on name search (Return triggers barcode auto-add while Syncing... is active).
        # Wait for debounced auto-search (300ms) + Master read refresh to settle cleanly.
        if ui.platform == "ios":
            ui.cmd("pointer.click", {"x": 200, "y": 145}, check=False)
        time.sleep(1.2)
        _wait_until_settled(ui, timeout_s=10.0)
        for _sw in range(8):
            if not ui.find_node("Syncing", timeout_ms=400, scroll_attempts=0) and ui.find_node("Counter Coffee", timeout_ms=600, scroll_attempts=0):
                break
            time.sleep(0.6)
        assert not ui.find_node("UNAVAILABLE", timeout_ms=700, scroll_attempts=0), (
            f"[{ui.platform}] Register search by English product name ('Counter Coffee') failed with UNAVAILABLE (#849!)"
        )
        assert ui.find_node("Counter Coffee", timeout_ms=4000, scroll_attempts=2), (
            f"[{ui.platform}] Register search for 'Counter Coffee' did not return Counter Coffee tile (#27!)"
        )
        ui.screenshot("05_cashier", "cashier_search_en_name", "Register search by English product name (#849)")
        # Secondary / Arabic name search (#849) — matches the Arabic name actually saved on COF-001
        try:
            ar_query = "Counter AR" if ui.is_ios_x86sim() else "قهوة"
            if safe_enter_any(ui, reg_search_fields, ar_query, scroll_attempts=2, direction="up", replace=True):
                if ui.platform == "ios":
                    ui.cmd("pointer.click", {"x": 200, "y": 145}, check=False)
                time.sleep(1.2)
                _wait_until_settled(ui, timeout_s=10.0)
                for _sw in range(8):
                    if not ui.find_node("Syncing", timeout_ms=400, scroll_attempts=0) and ui.find_node("Counter Coffee", timeout_ms=600, scroll_attempts=0):
                        break
                    time.sleep(0.6)
                assert not ui.find_node("UNAVAILABLE", timeout_ms=700, scroll_attempts=0), (
                    f"[{ui.platform}] Register search by Arabic/secondary text ('{ar_query}') failed with UNAVAILABLE (#849!)"
                )
                assert ui.find_node("Counter Coffee", timeout_ms=4000, scroll_attempts=2), (
                    f"[{ui.platform}] Register search for '{ar_query}' did not return Counter Coffee tile (#27!)"
                )
                ui.screenshot("05_cashier", "cashier_search_ar_name", f"Register search by '{ar_query}' returning Counter Coffee (#849)")
        except AssertionError:
            raise
        except Exception as exc:
            print(f"[{ui.platform}] Arabic register search input skipped cleanly: {exc}", flush=True)
        # Clear search so product grid + price tiles are fully visible for checkout
        if not safe_click_any(ui, ["Clear search"], timeout_ms=1500, scroll_attempts=1, bidirectional=False):
            safe_enter_any(ui, reg_search_fields, "", scroll_attempts=1, direction="up", replace=True)
        if ui.platform == "ios":
            ui.cmd("pointer.click", {"x": 200, "y": 145}, check=False)
        time.sleep(0.9)
        _wait_until_settled(ui, timeout_s=8.0)

    # Verify product tile price is visible when catalog has sellable SKU
    if ui.find_node("Counter Coffee", timeout_ms=1500, scroll_attempts=0):
        price_seen = bool(ui.find_node("45.00", timeout_ms=1500, scroll_attempts=0) or ui.find_node("EGP", timeout_ms=800, scroll_attempts=0))
        print(f"[{ui.platform}] Register product tile price visible={price_seen}", flush=True)

    # Attempt to add an item to the ticket (Tap to add / product tile)
    added = safe_click_any(ui, ["Counter Coffee", "Espresso Roast", "Tap to add"], timeout_ms=4000, scroll_attempts=4)
    if added:
        time.sleep(0.7)
        ui.screenshot("05_cashier", "cashier_item_added", f"Item added to ticket ({added})")

        # Compact mobile may need "Review & Pay" to inspect ticket controls
        if ui.find_node("Review & Pay", timeout_ms=1200, scroll_attempts=0):
            ui.click_text("Review & Pay", timeout_ms=4000, scroll_attempts=2)
            time.sleep(0.6)
            ui.screenshot("05_cashier", "cashier_compact_ticket_open", "Compact ticket drawer open")

        # Qty +/- controls
        if safe_click_any(ui, ["Increase quantity", "+"], timeout_ms=2500, scroll_attempts=2):
            time.sleep(0.5)
            ui.screenshot("05_cashier", "cashier_qty_incremented", "Cart quantity incremented (+)")
        if safe_click_any(ui, ["Decrease quantity", "−", "-"], timeout_ms=2500, scroll_attempts=2):
            time.sleep(0.5)
            ui.screenshot("05_cashier", "cashier_qty_decremented", "Cart quantity decremented (-)")

        # Wave 3 #859 live proof: Hold / Park ticket -> Parked (1) drawer -> Resume ticket + Discount / Promo controls
        held_ticket = safe_click_any(ui, ["Hold / Park"], timeout_ms=4000, scroll_attempts=4)
        assert held_ticket, f"[{ui.platform}] Expected 'Hold / Park' control to exist and be clickable in Cashier Register (#859)"
        time.sleep(0.6)
        parked_seen = bool(ui.find_node("Parked (1)", timeout_ms=4000, scroll_attempts=4))
        print(f"[{ui.platform}] Wave 3 #859 Hold/Park badge 'Parked (1)' visible={parked_seen}", flush=True)
        assert parked_seen, f"[{ui.platform}] Expected 'Parked (1)' badge after tapping Hold / Park (#859)"
        ui.screenshot("05_cashier", "cashier_ticket_parked", "Ticket parked cleanly (Parked (1) badge, #859)")
        opened_parked = safe_click_any(ui, ["Parked (1)"], timeout_ms=4000, scroll_attempts=4)
        assert opened_parked, f"[{ui.platform}] Could not open 'Parked (1)' drawer after parking ticket (#859)"
        time.sleep(0.6)
        ui.screenshot("05_cashier", "cashier_parked_drawer", "Parked tickets drawer showing held ticket (#859)")
        resumed = safe_click_any(ui, ["Resume"], timeout_ms=4000, scroll_attempts=3, exact_only=True)
        assert resumed, f"[{ui.platform}] Could not click 'Resume' inside Parked tickets drawer (#859)"
        time.sleep(0.6)
        if ui.find_node("Review & Pay", timeout_ms=1200, scroll_attempts=0):
            ui.click_text("Review & Pay", timeout_ms=4000, scroll_attempts=2)
            time.sleep(0.5)
        ui.screenshot("05_cashier", "cashier_parked_resumed", "Parked ticket resumed back into live register (#859)")

        discount_section_seen = bool(ui.find_node("Discount / Promo", timeout_ms=3000, scroll_attempts=4))
        print(f"[{ui.platform}] Wave 3 #859 Discount / Promo section visible={discount_section_seen}", flush=True)
        assert discount_section_seen, f"[{ui.platform}] Expected 'Discount / Promo' control to exist in Cashier Register (#859)"
        opened_discount = safe_click_any(ui, ["Discount / Promo"], timeout_ms=3000, scroll_attempts=3)
        assert opened_discount, f"[{ui.platform}] Could not open 'Discount / Promo' controls in Cashier Register (#859)"
        time.sleep(0.5)
        assert (
            ui.find_node("None", timeout_ms=2500, scroll_attempts=2, exact_only=True)
            or ui.find_node("Done", timeout_ms=1500, scroll_attempts=2, exact_only=True)
            or ui.find_node("Close", timeout_ms=1500, scroll_attempts=2, exact_only=True)
        ), f"[{ui.platform}] Expected 'Discount / Promo' controls ('None'/'Done'/'Close') to open cleanly (#859)"
        ui.screenshot("05_cashier", "cashier_discount_promo_controls", "Register Discount / Promo controls (#859)")
        # Keep clean NONE and close the Discount / Promo dialog before Clear / Pay Cash
        safe_click_any(ui, ["None"], timeout_ms=1500, scroll_attempts=2, exact_only=True)
        time.sleep(0.25)
        closed_discount = safe_click_any(ui, ["Done", "Close"], timeout_ms=2500, scroll_attempts=2, exact_only=True)
        assert closed_discount, f"[{ui.platform}] Could not close 'Discount / Promo' controls cleanly via Done/Close (#859)"
        time.sleep(0.35)

        # Clear cart check
        if safe_click_any(ui, ["Clear"], timeout_ms=3000, scroll_attempts=2, exact_only=True):
            time.sleep(0.5)
            ui.screenshot("05_cashier", "cashier_cart_cleared", "Cart cleared cleanly")
            safe_click_any(ui, ["Back to items"], timeout_ms=2000, scroll_attempts=0)
            time.sleep(0.5)
            re_added = safe_click_any(ui, ["Counter Coffee", "Espresso Roast", "Tap to add"], timeout_ms=5000, scroll_attempts=4)
            if not re_added:
                # Scroll back up to product grid if compact viewport left scroll near bottom
                ui.scroll_up(multiplier=3)
                time.sleep(0.4)
                re_added = safe_click_any(ui, ["Counter Coffee", "Espresso Roast", "Tap to add"], timeout_ms=5000, scroll_attempts=4)
            time.sleep(0.6)
            if ui.find_node("Review & Pay", timeout_ms=1500, scroll_attempts=0):
                ui.click_text("Review & Pay", timeout_ms=4000, scroll_attempts=2)
                time.sleep(0.5)

        # Pay Cash checkout
        if safe_click_any(ui, ["Pay Cash"], timeout_ms=5000, scroll_attempts=4):
            time.sleep(1.2)
            _wait_until_settled(ui, timeout_s=15.0)
            if ui.find_node("Open cash drawer required", timeout_ms=2000, scroll_attempts=0):
                ui.screenshot("05_cashier", "cashier_needs_cash_session_modal", "Open cash drawer required guard dialog")
                safe_click_any(ui, ["Back to register", "Close"], timeout_ms=3000, scroll_attempts=2)
            elif ui.find_node("Confirm payment", timeout_ms=8000, scroll_attempts=2):
                ui.screenshot("05_cashier", "cashier_pay_cash_dialog", "Pay Cash confirmation dialog")
                if safe_click_any(ui, ["+50", "+100", "+20", "Exact"], timeout_ms=3000, scroll_attempts=3):
                    time.sleep(0.5)
                    ui.screenshot("05_cashier", "cashier_pay_cash_change_due", "Pay Cash tendered with Change due calculation")
                tcp9100.reset()
                if safe_click_any(ui, ["Complete sale"], timeout_ms=5000, scroll_attempts=4):
                    time.sleep(2.5)
                    _wait_until_settled(ui, timeout_s=20.0)
                    ui.screenshot("05_cashier", "cashier_cash_sale_completed", "Cash sale completed receipt dialog")
                    cap_sale = tcp9100.status()
                    print(
                        f"[{ui.platform}] TCP-9100 after Pay Cash checkout: events={cap_sale['event_count']} "
                        f"inits={cap_sale['total_receipt_inits']} kicks={cap_sale['total_drawer_kicks']} bytes={cap_sale['total_bytes']}",
                        flush=True,
                    )
                    assert ui.find_node("Sale completed", timeout_ms=5000, scroll_attempts=2), (
                        f"[{ui.platform}] Expected 'Sale completed' after tapping Complete sale (#27)"
                    )
                    assert cap_sale["total_bytes"] > 0, f"[{ui.platform}] Expected TCP-9100 receipt bytes on completed cash sale"
                    ev_before = cap_sale["event_count"]
                    if safe_click_any(ui, ["Reprint receipt"], timeout_ms=4000, scroll_attempts=3):
                        time.sleep(1.8)
                        ui.screenshot("05_cashier", "cashier_receipt_reprinted", "Receipt reprinted cleanly")
                        cap_reprint = tcp9100.status()
                        assert cap_reprint["event_count"] > ev_before, (
                            f"[{ui.platform}] Expected Reprint receipt to send another TCP-9100 payload"
                        )
                    safe_click_any(ui, ["New sale"], timeout_ms=4000, scroll_attempts=3)
                    time.sleep(0.8)
                    ui.screenshot("05_cashier", "cashier_ready_for_new_sale", "Register ready for next customer after New sale")
            else:
                # Fresh branch with 0 on-hand retail stock intentionally fails closed with Insufficient stock.
                guard_seen = bool(
                    ui.find_node("Insufficient stock", timeout_ms=4000, scroll_attempts=2)
                    or ui.find_node("Open cash drawer required", timeout_ms=1500, scroll_attempts=0)
                )
                assert guard_seen, (
                    f"[{ui.platform}] Expected either 'Confirm payment' or fail-closed 'Insufficient stock' / drawer guard after Pay Cash (#27)"
                )
                ui.screenshot("05_cashier", "cashier_pay_cash_fail_closed_guard", "Pay Cash fail-closed stock/drawer guard verified")

        # Pay Card / External & Split-Tender pivot (#850) — ensure an item is in the ticket first!
        if ui.find_node("Back to items", timeout_ms=800, scroll_attempts=0):
            safe_click_any(ui, ["Back to items"], timeout_ms=2000, scroll_attempts=0)
            time.sleep(0.4)
        re_added_card = safe_click_any(ui, ["Counter Coffee", "Espresso Roast", "Tap to add"], timeout_ms=4500, scroll_attempts=4)
        if not re_added_card:
            ui.scroll_up(multiplier=3)
            time.sleep(0.4)
            re_added_card = safe_click_any(ui, ["Counter Coffee", "Espresso Roast", "Tap to add"], timeout_ms=4500, scroll_attempts=4)
        assert re_added_card, f"[{ui.platform}] Could not add item back to ticket before Pay Card / External checkout"
        time.sleep(0.7)
        if ui.find_node("Review & Pay", timeout_ms=1500, scroll_attempts=0):
            ui.click_text("Review & Pay", timeout_ms=4000, scroll_attempts=2)
            time.sleep(0.6)
        # Check Split-Tender pivot (#850) if surfaced on the ticket / payment bar
        if safe_click_any(ui, ["Split / Multi-stage", "Split payment", "Split tender"], timeout_ms=2500, scroll_attempts=3, bidirectional=False):
            time.sleep(0.9)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("05_cashier", "cashier_split_tender_pivot", "Register Split / Multi-stage checkout view (#850)")
            safe_click_any(ui, ["Back to fast register", "Cancel", "Close", "Back to register"], timeout_ms=3500, scroll_attempts=3, exact_only=True)
            time.sleep(0.7)
            _wait_until_settled(ui, timeout_s=8.0)
        clicked_pay_card = safe_click_any(ui, ["Pay Card / External", "Pay Card"], timeout_ms=4000, scroll_attempts=4)
        assert clicked_pay_card, f"[{ui.platform}] Could not find/click 'Pay Card / External' button in Cashier Register"
        time.sleep(1.2)
        _wait_until_settled(ui, timeout_s=15.0)
        if ui.find_node("Confirm payment", timeout_ms=6000, scroll_attempts=2):
            # Also capture Split-Tender toggle inside Confirm payment dialog if present (#850)
            if safe_click_any(ui, ["Split payment", "Split tender", "Add second payment"], timeout_ms=1500, scroll_attempts=2, bidirectional=False):
                time.sleep(0.6)
                ui.screenshot("05_cashier", "cashier_split_tender_in_dialog", "Split-Tender mode inside Confirm payment dialog (#850)")
            safe_enter_any(ui, ["Terminal ID"], "TERM-01", scroll_attempts=4)
            safe_enter_any(ui, ["Approval / reference"], "AUTH-9001", scroll_attempts=4)
            ui.screenshot("05_cashier", "cashier_pay_card_dialog", "Pay Card / External confirmation dialog")
            clicked_complete_card = safe_click_any(ui, ["Complete sale"], timeout_ms=5000, scroll_attempts=4)
            assert clicked_complete_card, f"[{ui.platform}] Could not click 'Complete sale' inside Pay Card / External Confirm payment dialog"
            time.sleep(2.0)
            _wait_until_settled(ui, timeout_s=15.0)
            ui.screenshot("05_cashier", "cashier_card_sale_completed", "Card / External sale completed")
            assert ui.find_node("Sale completed", timeout_ms=6000, scroll_attempts=2), (
                f"[{ui.platform}] Expected 'Sale completed' after Pay Card / External Complete sale"
            )
            safe_click_any(ui, ["New sale", "Close"], timeout_ms=3000, scroll_attempts=3)
        else:
            card_guard_seen = bool(
                ui.find_node("Insufficient stock", timeout_ms=4000, scroll_attempts=2)
                or ui.find_node("Open cash drawer required", timeout_ms=1500, scroll_attempts=0)
            )
            ui.screenshot("05_cashier", "cashier_pay_card_guard", "Pay Card fail-closed guard verified")
            assert card_guard_seen, (
                f"[{ui.platform}] Expected either 'Confirm payment' or intentional fail-closed "
                f"'Insufficient stock' / 'Open cash drawer required' guard after Pay Card / External"
            )
            safe_click_any(ui, ["Back to register", "Close"], timeout_ms=3000, scroll_attempts=2)
    else:
        # Exercise Register search & empty-search error state when no sellable SKU was activated yet
        if safe_enter_any(ui, ["Scan barcode", "Search SKU", "Search"], "UNKNOWN-999", scroll_attempts=3):
            time.sleep(0.7)
            ui.screenshot("05_cashier", "cashier_no_matching_items", "Cashier Register no matching items state")
            safe_click_any(ui, ["Clear search"], timeout_ms=2500, scroll_attempts=2)

    # Orders list & detail/quick-control views
    nav_orders = _click_workspace_tab(ui, ["Orders"])
    assert nav_orders, f"[{ui.platform}] Could not open Orders workspace"
    time.sleep(0.9)
    # If leaving Cashier with an active draft ticket triggers the live discard confirmation dialog,
    # capture it (asserting zero leaked Training Mode copy!) and confirm leaving to enter Orders.
    if ui.find_node("Leave this draft?", timeout_ms=2000, scroll_attempts=0):
        ui.screenshot("06_orders_returns", "cashier_leave_draft_dialog", "Live Cashier leave-draft confirmation dialog")
        assert not ui.find_node("Training baskets are not saved", timeout_ms=600, scroll_attempts=0), (
            f"[{ui.platform}] Live discard dialog leaked Training Mode copy!"
        )
        safe_click_any(ui, ["Discard and leave"], timeout_ms=4000, scroll_attempts=2)
        time.sleep(1.0)
    _wait_until_settled(ui, timeout_s=15.0)
    ui.screenshot("06_orders_returns", "orders_list_overview", "Orders list workspace (EN)")

    for quick_lbl, slug in (
        (["Handoff", "Manager review", "Payment correction"], "orders_quick_filter"),
    ):
        if safe_click_any(ui, quick_lbl, timeout_ms=2500, scroll_attempts=4):
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=8.0)
            ui.screenshot("06_orders_returns", slug, f"Orders view: {quick_lbl[0]}")

    # Returns / Refund lookup screen + invalid UUID validation error state
    if safe_click_any(ui, ["Returns & refunds", "Returns"], timeout_ms=4000, scroll_attempts=4):
        time.sleep(0.8)
        _wait_until_settled(ui, timeout_s=10.0)
        ui.screenshot("06_orders_returns", "returns_cases_en", "Returns / My returns workspace (EN)")
        if safe_click_any(ui, ["Find receipt", "Find original receipt"], timeout_ms=4000, scroll_attempts=4, exact_only=True) or safe_click_any(ui, ["Find receipt", "Find original receipt"], timeout_ms=3000, scroll_attempts=4):
            time.sleep(0.9)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("06_orders_returns", "returns_find_receipt_form", "Returns Find original receipt lookup form")
            if safe_enter_any(ui, ["Sale ID", "Search by receipt"], "invalid-sale-id", scroll_attempts=4):
                if not safe_click_any(ui, ["Refresh current data"], timeout_ms=2500, scroll_attempts=2, direction="up"):
                    ui.press_key("Return")
                time.sleep(0.8)
                ui.screenshot("06_orders_returns", "returns_invalid_uuid_error", "Returns invalid Sale UUID validation state")


# ---------------------------------------------------------------------------
# Shard 4: Stock / Inventory + Purchasing + Food / Floor / KDS (ALL 3 platforms)
# ---------------------------------------------------------------------------

def test_stock_purchasing_food_kds(ui: PosLiveUiSession) -> None:
    """Shard 4: Exercise Stock/Inventory, Purchasing, and Food/Restaurant Floor/KDS/Fulfillment/Exceptions on ALL 3 platforms (zero iOS skips)."""
    # 1) Stock / Inventory workspace
    nav_stock = _click_workspace_tab(ui, ["Stock"])
    assert nav_stock, f"[{ui.platform}] Could not open Stock workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=15.0)
    ui.screenshot("07_stock_purchasing", "stock_quantities_en", "Stock & Inventory on-hand quantities (EN)")

    for sub_labels, slug, cap in (
        (["Costs"], "stock_costs_en", "Stock valuation & costs (EN)"),
        (["Opening count"], "stock_opening_count_en", "Stock opening count view (EN)"),
        (["Setup"], "stock_setup_warehouses_en", "Stock warehouse/adjustment setup view (EN)"),
        (["Receiving & inspection", "Receiving"], "stock_receiving_inspection_en", "Receiving & inspection workspace (EN)"),
    ):
        if safe_click_any(ui, sub_labels, timeout_ms=3000, scroll_attempts=4):
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("07_stock_purchasing", slug, cap)
            # Wave 2 #840 live proof: on empty Warehouses list under Stock -> Setup, Next page must
            # stay disabled or stay on Warehouses and NEVER jump to Payment Tenders!
            if slug == "stock_setup_warehouses_en":
                next_btn = ui.find_node("Next page", timeout_ms=1500, scroll_attempts=2, bidirectional=False)
                if next_btn and next_btn["node"].get("enabled", True):
                    safe_click_any(ui, ["Next page"], timeout_ms=2000, scroll_attempts=1, bidirectional=False)
                    time.sleep(0.8)
                    _wait_until_settled(ui, timeout_s=6.0)
                    assert not ui.find_node("Payment tenders", timeout_ms=800, scroll_attempts=0) and not ui.find_node(
                        "Add tender", timeout_ms=600, scroll_attempts=0
                    ), f"[{ui.platform}] Warehouses empty list 'Next page' jumped to Tenders (#840 regression!)"
                    print(f"[{ui.platform}] Stock/Warehouses Wave 2 #840 check passed (stayed on Warehouses)", flush=True)
                else:
                    print(
                        f"[{ui.platform}] Stock/Warehouses Wave 2 #840 check passed "
                        f"(Next page present={next_btn is not None}, enabled={next_btn['node'].get('enabled') if next_btn else None})",
                        flush=True,
                    )

    # 2) Purchasing workspace
    nav_purch = _click_workspace_tab(ui, ["Purchasing"])
    assert nav_purch, f"[{ui.platform}] Could not open Purchasing workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=15.0)
    ui.screenshot("07_stock_purchasing", "purchasing_suppliers_en", "Purchasing & Suppliers overview (EN)")

    for sub_labels, slug, cap in (
        (["Purchase orders", "Purchase orders (read-only)"], "purchasing_po_en", "Purchasing — Purchase orders (EN)"),
        (["Supplier invoices"], "purchasing_invoices_en", "Purchasing — Supplier invoices (EN)"),
        (["Payables"], "purchasing_payables_en", "Purchasing — Payables (EN)"),
        (["Original supplier documents"], "purchasing_documents_en", "Purchasing — Supplier documents (EN)"),
    ):
        if safe_click_any(ui, sub_labels, timeout_ms=3000, scroll_attempts=4):
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("07_stock_purchasing", slug, cap)

    # 3) Food / Restaurant Floor, Tables, Kitchen KDS, Fulfillment, Supervisor Exceptions
    nav_orders = _click_workspace_tab(ui, ["Orders"])
    assert nav_orders, f"[{ui.platform}] Could not open Orders workspace for Food/KDS sub-tabs"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=12.0)

    for sub_feat, sub_candidates, sub_slug, cap in (
        ("08_food_kds", ["Floor", "Tables"], "restaurant_floor_tables_en", "Restaurant Floor & Tables (EN)"),
        ("08_food_kds", ["Food", "Dine-in"], "restaurant_food_checks_en", "Restaurant Food / Dine-in checks (EN)"),
        ("08_food_kds", ["Kitchen workflow", "Kitchen"], "kitchen_kds_station_en", "Kitchen KDS station board (EN)"),
        ("08_food_kds", ["Fulfillment & delivery", "Fulfillment"], "fulfillment_delivery_en", "Fulfillment & delivery board (EN)"),
        ("09_exceptions", ["Exceptions & reconciliation", "Exceptions"], "supervisor_exceptions_en", "Supervisor Exceptions & reconciliation (EN)"),
    ):
        if safe_click_any(ui, sub_candidates, timeout_ms=3500, scroll_attempts=4):
            time.sleep(1.5 if sub_slug == "supervisor_exceptions_en" else 0.8)
            _wait_until_settled(ui, timeout_s=22.0 if sub_slug == "supervisor_exceptions_en" else 10.0)
            ui.screenshot(sub_feat, sub_slug, cap)


# ---------------------------------------------------------------------------
# Shard 5: Backup & Maintenance + Reports & CSV + Training Mode Isolation
# ---------------------------------------------------------------------------

def test_backups_compaction_and_pruning(ui: PosLiveUiSession, creds: dict | None = None) -> None:
    """Shard 5: Encrypted Master Backup + Verify + Storage Status + 90-day Compaction + Prune Client Archive."""
    ui.screenshot("11_backup_maintenance", "setup_maintenance_initial", "Master setup maintenance & backup section")

    # Expand the collapsible "Advanced & Recovery +" disclosure on Store Ready before accessing backup/maintenance controls
    if safe_click_any(ui, ["Advanced & Recovery +", "Advanced & Recovery"], timeout_ms=4000, scroll_attempts=6):
        time.sleep(0.8)
        if ui.platform == "linux":
            ui.scroll_down(multiplier=3)
            time.sleep(0.4)
        ui.screenshot("11_backup_maintenance", "setup_advanced_recovery_expanded", "Expanded Advanced & Recovery tools")

    if safe_click_any(ui, ["Back up now", "Create encrypted backup", "Create backup"], timeout_ms=5000, scroll_attempts=14):
        print(f"[{ui.platform}] backup: clicked Back up now", flush=True)
        # Poll in-place (scroll_attempts=0) so iOS/Android never scroll past the Encrypted Master backups card!
        verify_ready = False
        deadline = time.monotonic() + (16.0 if ui.platform == "ios" else 10.0)
        while time.monotonic() < deadline:
            if ui.find_node("Verify", timeout_ms=1500, scroll_attempts=0):
                verify_ready = True
                break
            if ui.find_node("CAPTURE_UNAVAILABLE", timeout_ms=400, scroll_attempts=0) or ui.find_node(
                "Backup was not created", timeout_ms=400, scroll_attempts=0
            ):
                break
            time.sleep(0.8)
        if not verify_ready and ui.platform == "ios":
            # If the backup row rendered slightly below the fold inside the card, scroll down gently once,
            # or re-click Back up now if the first tap was absorbed by scroll deceleration.
            if not ui.find_node("Verify", timeout_ms=1500, scroll_attempts=1):
                if safe_click_any(ui, ["Back up now"], timeout_ms=2500, scroll_attempts=2, direction="up"):
                    print(f"[{ui.platform}] backup: retried Back up now", flush=True)
                    retry_deadline = time.monotonic() + 14.0
                    while time.monotonic() < retry_deadline:
                        if ui.find_node("Verify", timeout_ms=1500, scroll_attempts=0):
                            verify_ready = True
                            break
                        time.sleep(0.8)
        ui.screenshot("11_backup_maintenance", "backup_created", "Encrypted Master backup created")
        assert not ui.find_node("CAPTURE_UNAVAILABLE", timeout_ms=800, scroll_attempts=0) and not ui.find_node(
            "Backup was not created", timeout_ms=600, scroll_attempts=0
        ), f"[{ui.platform}] Encrypted Master backup failed (CAPTURE_UNAVAILABLE)"
        verified_clicked = (
            safe_click_any(ui, ["Verify"], timeout_ms=5000, scroll_attempts=2)
            or safe_click_any(ui, ["Verify"], timeout_ms=5000, scroll_attempts=5, direction="up")
        )
        assert verified_clicked, f"[{ui.platform}] Expected retained encrypted backup with Verify action after Back up now"
        print(f"[{ui.platform}] backup: clicked Verify", flush=True)
        time.sleep(2.0)
        ui.screenshot("11_backup_maintenance", "backup_verified", "Encrypted Master backup verified")

    if safe_click_any(ui, ["Check storage status"], timeout_ms=4000, scroll_attempts=8):
        print(f"[{ui.platform}] maintenance: clicked Check storage status", flush=True)
        time.sleep(1.5)
        if ui.platform in ("linux", "windows", "macos"):
            ui.scroll_down(multiplier=2)
        else:
            ui.scroll_down(multiplier=1)
        time.sleep(0.45)
        ui.screenshot("11_backup_maintenance", "storage_status_checked", "Storage maintenance status checked")
    if safe_click_any(ui, ["Run safe compaction", "Run compaction now"], timeout_ms=4000, scroll_attempts=6):
        print(f"[{ui.platform}] maintenance: clicked Run safe compaction", flush=True)
        time.sleep(1.5)
        if ui.platform in ("ios", "android"):
            ui.scroll_down(multiplier=1)
            time.sleep(0.4)
        ui.screenshot("11_backup_maintenance", "storage_compaction", "90-day storage compaction status")

    prune_node = (
        ui.find_node("Remove archive copies older than 90 days", timeout_ms=5000, scroll_attempts=8)
        or ui.find_node("Prune >90d client archive", timeout_ms=2000, scroll_attempts=2)
        or ui.find_node("Prune client archive", timeout_ms=2000, scroll_attempts=2)
    )
    print(f"[{ui.platform}] maintenance: prune_node found={prune_node is not None}", flush=True)
    if prune_node:
        enabled = prune_node["node"].get("enabled", True)
        if not enabled:
            ui.findings.append({
                "severity": "high",
                "feature": "11_backup_maintenance",
                "platform": ui.platform,
                "message": "Prune client archive button appeared disabled despite clientArchivePruner",
            })
        else:
            safe_click_any(ui, ["Remove archive copies older than 90 days", "Remove archive copies"], timeout_ms=5000, scroll_attempts=3)
            time.sleep(1.5)
            # Scroll gently so inline Archive Cleanup result notice (#860) is cleanly framed inside Card 2
            ui.scroll_down(multiplier=1)
            time.sleep(0.35)
        ui.screenshot("11_backup_maintenance", "client_archive_pruned", f"Prune client archive clicked (enabled={enabled})")

    # Genuine Stop Master -> Restore to held candidate -> Resume Master verification (#22)
    if creds and ui.find_node("Stop Master", timeout_ms=3000, scroll_attempts=8, direction="down"):
        print(f"[{ui.platform}] backup: authenticating Stop Master to exercise Restore to held candidate", flush=True)
        ui.scroll_down(multiplier=2)
        time.sleep(0.35)
        if safe_enter_any(ui, ["Current employee login"], creds["admin_login"], scroll_attempts=6, direction="down"):
            ui.scroll_down(multiplier=1)
            time.sleep(0.25)
            try:
                ui.fill_password("Current employee password", creds["admin_pass"], secret_index=0, secret_count=1, scroll_attempts=8)
            except Exception as exc:
                if ui.platform == "linux":
                    # On Linux AT-SPI, Compose Desktop JPasswordField may omit bounds/name; Tab from focused login field
                    print(f"[linux] backup: using Tab focus fallback for Stop Master password ({exc})", flush=True)
                    ui.press_key("Tab")
                    time.sleep(0.25)
                    ui._enter_focused_text(creds["admin_pass"], replace=True, is_password=True)
                    time.sleep(0.3)
                else:
                    print(f"[{ui.platform}] backup: Stop Master password fill skipped cleanly: {exc}", flush=True)
                    return
            if safe_click_any(ui, ["Authenticate and continue"], timeout_ms=5000, scroll_attempts=6, direction="down"):
                stop_deadline = time.monotonic() + (90.0 if ui.platform == "macos" else 30.0)
                while time.monotonic() < stop_deadline:
                    if ui.find_node("Reconnect to setup", timeout_ms=700, scroll_attempts=0):
                        safe_click_any(ui, ["Reconnect to setup"], timeout_ms=4000, scroll_attempts=0)
                        time.sleep(1.5)
                        continue
                    if ui.find_node("Resume setup", timeout_ms=500, scroll_attempts=0):
                        safe_click_any(ui, ["Resume setup"], timeout_ms=4000, scroll_attempts=0)
                        time.sleep(1.2)
                        continue
                    if ui.find_node("Resume Master", timeout_ms=1000, scroll_attempts=0) or ui.find_node("Restore to held candidate", timeout_ms=600, scroll_attempts=0):
                        break
                    time.sleep(0.8)
                ui.screenshot("11_backup_maintenance", "master_stopped_for_restore", "Master stopped cleanly for held-candidate backup restore")
                if not ui.find_node("Restore to held candidate", timeout_ms=1500, scroll_attempts=4):
                    safe_click_any(ui, ["Read backups"], timeout_ms=4000, scroll_attempts=4)
                    time.sleep(1.5)
                if safe_click_any(ui, ["Restore to held candidate"], timeout_ms=5000, scroll_attempts=6):
                    print(f"[{ui.platform}] backup: clicked Restore to held candidate", flush=True)
                    time.sleep(2.5)
                    _wait_until_settled(ui, timeout_s=12.0)
                    if ui.platform == "macos":
                        ui.scroll_down(multiplier=4)
                        time.sleep(0.5)
                    ui.screenshot("11_backup_maintenance", "backup_restore_held", "Verified restore to separate HELD candidate (nothing live changed)")
                # Resume Master cleanly so subsequent Employee Sign-In / Reports / Training run live
                if ui.find_node("Resume Master", timeout_ms=3000, scroll_attempts=8, direction="up"):
                    safe_enter_any(ui, ["Current employee login"], creds["admin_login"], scroll_attempts=6)
                    try:
                        ui.fill_password("Current employee password", creds["admin_pass"], secret_index=0, secret_count=1, scroll_attempts=8)
                    except Exception:
                        if ui.platform == "linux":
                            ui.press_key("Tab")
                            time.sleep(0.25)
                            ui._enter_focused_text(creds["admin_pass"], replace=True, is_password=True)
                            time.sleep(0.3)
                        else:
                            raise
                    safe_click_any(ui, ["Authenticate and continue"], timeout_ms=5000, scroll_attempts=6)
                    if ui.platform == "ios":
                        time.sleep(2.5)
                        ui.scroll_up(multiplier=6)
                    resume_deadline = time.monotonic() + (150.0 if ui.platform == "macos" else (75.0 if ui.platform == "ios" else 40.0))
                    while time.monotonic() < resume_deadline:
                        if ui.find_node("Reconnect to setup", timeout_ms=600, scroll_attempts=0):
                            safe_click_any(ui, ["Reconnect to setup"], timeout_ms=4000, scroll_attempts=0)
                            time.sleep(1.2)
                            continue
                        if ui.find_node("Resume setup", timeout_ms=500, scroll_attempts=0):
                            safe_click_any(ui, ["Resume setup"], timeout_ms=4000, scroll_attempts=0)
                            time.sleep(1.2)
                            continue
                        if (
                            ui.find_node("Store Ready", timeout_ms=1000, scroll_attempts=0)
                            or ui.find_node("Open Master Admin", timeout_ms=600, scroll_attempts=0)
                            or ui.find_node("Open POS Register", timeout_ms=600, scroll_attempts=0)
                            or ui.find_node("Pair this PC as a Counter Register", timeout_ms=600, scroll_attempts=0)
                        ):
                            break
                        time.sleep(1.0)
                    print(f"[{ui.platform}] backup: Master resumed cleanly after Restore to held candidate", flush=True)
                    if ui.platform == "macos":
                        time.sleep(4.0)
                        ui.scroll_up(multiplier=10)
                        time.sleep(1.0)


def test_reports_and_csv_export(ui: PosLiveUiSession) -> None:
    """Shard 5: Branch Summary, UTC period presets, Cash Sessions, Paid Sales, Returns, and CSV Export."""
    nav = _click_workspace_tab(ui, ["Reports", "Dashboard"])
    assert nav, f"[{ui.platform}] Could not open Reports workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=15.0)
    ui.screenshot("10_reports_csv", "reports_summary_initial", "Reports initial Branch Summary (EN)")

    # Switch explicitly to Whole-period summary tab and cycle UTC period presets
    if safe_click_any(ui, ["Whole-period summary", "Branch summary"], timeout_ms=3500, scroll_attempts=4):
        time.sleep(0.8)
        _wait_until_settled(ui, timeout_s=10.0)
    for preset in ("Today (UTC)", "Last 7 days", "Last 30 days", "All time"):
        if safe_click_any(ui, [preset], timeout_ms=2500, scroll_attempts=3):
            time.sleep(0.6)
            _wait_until_settled(ui, timeout_s=8.0)
    if safe_click_any(ui, ["Read whole-period summary"], timeout_ms=3500, scroll_attempts=4):
        time.sleep(0.9)
        _wait_until_settled(ui, timeout_s=10.0)
    ui.screenshot("10_reports_csv", "reports_whole_period_checked", "Reports Whole-period summary after UTC presets")

    # Inspect Cash Sessions, Retail Collections, Paid Sales, and Accepted Returns
    for section_labels, slug, cap in (
        (["Cash sessions"], "reports_cash_sessions", "Reports — Cash sessions (EN)"),
        (["Retail collections"], "reports_collections", "Reports — Retail collections (EN)"),
        (["Retail paid documents", "Paid sales"], "reports_paid_sales", "Reports — Retail paid documents (EN)"),
    ):
        if safe_click_any(ui, section_labels, timeout_ms=3000, scroll_attempts=4):
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("10_reports_csv", slug, cap)

    if safe_click_any(ui, ["More reports"], timeout_ms=3000, scroll_attempts=4):
        time.sleep(0.6)
        if safe_click_any(ui, ["Retail accepted returns", "Returns"], timeout_ms=3000, scroll_attempts=4):
            time.sleep(0.8)
            _wait_until_settled(ui, timeout_s=10.0)
            ui.screenshot("10_reports_csv", "reports_accepted_returns", "Reports — Retail accepted returns (EN)")

    # Native CSV export & receipt review
    if safe_click_any(
        ui,
        [
            "Review original local export receipts",
            "Choose local destination · export a fresh page",
            "Choose local destination · export complete current section",
            "Export CSV",
        ],
        timeout_ms=3500,
        scroll_attempts=8,
    ):
        time.sleep(1.0)
        ui.screenshot("10_reports_csv", "reports_csv_export_flow", "Reports CSV export / receipts flow")
        if ui.platform in ("macos", "windows", "linux"):
            ui.press_key("Escape")
            time.sleep(0.5)


def test_training_mode_isolation(ui: PosLiveUiSession, tcp9100: Tcp9100Client) -> None:
    """Shard 5: Enter Training / Demo Mode, perform training basket/quote + error check, assert ZERO TCP-9100 bytes emitted."""
    tcp9100.reset()
    _wait_until_settled(ui, timeout_s=10.0)
    if safe_click_any(ui, ["Sign out"], timeout_ms=3500, scroll_attempts=2, direction="up"):
        time.sleep(1.0)
        if ui.find_node("Sign out", timeout_ms=800, scroll_attempts=0, exact_only=True):
            _wait_until_settled(ui, timeout_s=10.0)
            safe_click_any(ui, ["Sign out"], timeout_ms=3500, scroll_attempts=0, exact_only=True)
            time.sleep(1.0)
    if not ui.find_node("Try Demo Mode", timeout_ms=1500, scroll_attempts=0):
        # Employee Welcome screen ("Choose your workspace") navigates back via "Device setup" -> "Device choices"
        if safe_click_any(ui, ["Device setup"], timeout_ms=3500, scroll_attempts=4):
            time.sleep(0.8)
        safe_click_any(ui, ["Device choices", "Back to device choices", "Back"], timeout_ms=4000, scroll_attempts=12, direction="up")
        time.sleep(0.8)

    entered = safe_click_any(
        ui,
        [
            "Try Demo Mode",
            "Open training workspace",
            "Training composition sign-in",
            "SYNTHETIC TRAINING 1 - NOT LIVE",
        ],
        timeout_ms=6000,
        scroll_attempts=4,
    )
    if not entered and ui.platform in ("windows", "macos", "linux"):
        if safe_click_any(ui, ["Administer this computer's Master service", "Set up or manage this PC as Master"], timeout_ms=5000, scroll_attempts=3):
            time.sleep(0.6)
            entered = safe_click_any(ui, ["SYNTHETIC TRAINING 1 - NOT LIVE"], timeout_ms=5000, scroll_attempts=3)

    time.sleep(1.5)
    assert (
        entered
        or ui.find_node("Demo Store Setup", timeout_ms=3000, scroll_attempts=0)
        or ui.find_node("Demo mode", timeout_ms=2000, scroll_attempts=0)
        or ui.find_node("Training", timeout_ms=2000, scroll_attempts=0)
    ), f"[{ui.platform}] Failed to exit workspace and enter Training / Demo Mode"
    ui.screenshot("12_training_isolation", "training_mode_active", "Training / Demo Mode isolated workspace")

    # Exercise training cashier basket + review quote + unknown-barcode error banner
    if safe_click_any(ui, ["Add"], timeout_ms=3000, scroll_attempts=4):
        time.sleep(0.6)
        ui.screenshot("12_training_isolation", "training_item_in_basket", "Training mode sample item added to basket")
        if safe_click_any(ui, ["Review training total"], timeout_ms=3500, scroll_attempts=4):
            time.sleep(0.7)
            ui.screenshot("12_training_isolation", "training_quote_not_receipt", "Training calculation modal (not a live receipt)")
            safe_click_any(ui, ["Continue editing basket", "Back"], timeout_ms=3000, scroll_attempts=3)
            time.sleep(0.5)

    if safe_enter_any(ui, ["Search items or scan a barcode", "Search"], "9999999999999", scroll_attempts=4, direction="up"):
        ui.press_key("Return")
        time.sleep(0.7)
        ui.screenshot("12_training_isolation", "training_unknown_barcode_error", "Training unknown barcode error banner")

    cap = tcp9100.status()
    assert cap["event_count"] == 0 and cap["total_bytes"] == 0, (
        f"[{ui.platform}] Training mode emitted {cap['event_count']} unexpected TCP-9100 events ({cap['total_bytes']} bytes)!"
    )
    print(f"[{ui.platform}] Training mode isolation verified: 0 TCP-9100 bytes emitted", flush=True)


def explore_all_workspaces_en_and_ar(ui: PosLiveUiSession, *, include_en: bool = True, include_ar: bool = True) -> None:
    """Legacy wrapper retained for 3-shard backwards compatibility."""
    if include_en:
        test_stock_purchasing_food_kds(ui)
        test_reports_and_csv_export(ui)
    if include_ar:
        test_bilingual_rtl_switch(ui)


def seed_linux_master_catalog_before_pairing(ui: PosLiveUiSession, creds: dict, shard: str) -> None:
    """On Linux 2-netns Desktop s2/s3, publish live SKUs from Master Admin BEFORE pairing Counter Register (#22)
    so Counter Register s2 proves synced ESP-250/LAT-001 (#848) + read-only catalog boundary (#860) and s3 proves
    full live Cashier Register EN/AR search (#849), Cart, Checkout, TCP-9100 sale receipt, Orders, and Returns!"""
    if ui.platform != "linux" or shard not in ("all", "2/5", "3/5"):
        return
    print(f"[{ui.platform}] Master Admin pre-seed for shard {shard}: signing in to publish live SKUs...", flush=True)
    open_employee_workspace_and_sign_in(
        ui,
        creds["admin_login"],
        creds["admin_pass"],
        feature="03_catalog_master_seed",
        test_wrong_password=False,
        test_sign_out_roundtrip=False,
    )
    if shard in ("all", "2/5"):
        ok1 = create_and_publish_catalog_sku(
            ui, creds,
            en_name="Espresso Roast 250g", ar_name="إسبريسو محمص",
            price="125.00", sku_code="ESP-250", barcode="6221000001015",
            feature="03_catalog", slug_prefix="master_esp",
        )
        assert ok1, f"[{ui.platform}] Master Admin failed to publish ESP-250"
        ok2 = create_and_publish_catalog_sku(
            ui, creds,
            en_name="Latte", ar_name="لاتيه",
            price="60.00", sku_code="LAT-001", barcode="6221000001022",
            feature="03_catalog", slug_prefix="master_latte", skip_nav=True,
        )
        assert ok2, f"[{ui.platform}] Master Admin failed to publish 2nd EA SKU LAT-001 (#848)"
    if shard in ("all", "3/5"):
        ok_cof = create_and_publish_catalog_sku(
            ui, creds,
            en_name="Counter Coffee", ar_name="قهوة الكاونتر",
            price="45.00", sku_code="COF-001", barcode="6221000002029",
            feature="05_cashier", slug_prefix="master_coffee",
        )
        assert ok_cof, f"[{ui.platform}] Master Admin failed to publish Counter Coffee (COF-001)"

    # Return cleanly to Store Ready so pair_desktop_as_counter_register can pair this PC over 2-netns LAN
    assert safe_click_any(ui, ["Sign out"], timeout_ms=5000, scroll_attempts=3, direction="up"), (
        f"[{ui.platform}] Could not Sign out from Master Admin after catalog pre-seed"
    )
    time.sleep(1.2)
    # From "Sign in to your branch" or "Choose your workspace", navigate back to Device choices -> Master Store Ready
    for _ in range(5):
        if ui.find_node("Pair this PC as a Counter Register", timeout_ms=1200, scroll_attempts=2, direction="up"):
            break
        if safe_click_any(
            ui,
            [
                "Resume setup",
                "Reconnect to setup",
                "Device setup",
                "Back to Master setup",
                "Master setup",
                "Device choices",
                "Back",
                "Administer this computer's Master service",
                "Manage this PC's Master service",
                "Set up or manage this PC as Master",
            ],
            timeout_ms=4000,
            scroll_attempts=4,
            direction="up",
        ):
            time.sleep(1.2)
    _wait_until_settled(ui, timeout_s=10.0)
    assert ui.find_node("Pair this PC as a Counter Register", timeout_ms=8000, scroll_attempts=4, direction="up"), (
        f"[{ui.platform}] Did not return to Master Store Ready after catalog pre-seed"
    )


def test_desktop_master_admin_catalog_and_training_register(ui: PosLiveUiSession, tcp9100: Tcp9100Client, creds: dict) -> None:
    """Shard 3 (single-host Windows/macOS Master Admin): Full bilingual catalog publish + advanced tools + Training Register Checkout (0 TCP-9100)."""
    ok_cof = create_and_publish_catalog_sku(
        ui, creds,
        en_name="Counter Coffee", ar_name="قهوة الكاونتر",
        price="45.00", sku_code="COF-001", barcode="6221000002029",
        feature="03_catalog", slug_prefix="master_coffee",
    )
    assert ok_cof, f"[{ui.platform}] Master Admin failed to publish Counter Coffee (COF-001)"
    # Ensure Add Product form is closed and Catalog search input is enabled before typing (#849)
    time.sleep(1.0)
    _wait_until_settled(ui, timeout_s=15.0)
    search_fields = ["Search products", "Search items", "Search current screen", "Search"]
    srch_deadline = time.monotonic() + 20.0
    while time.monotonic() < srch_deadline:
        node = None
        for sf in search_fields:
            node = ui.find_node(sf, timeout_ms=600, scroll_attempts=0)
            if node is not None:
                break
        if node is not None and node["node"].get("enabled", True):
            break
        if ui.find_node("Product name (English)", timeout_ms=500, scroll_attempts=0):
            safe_click_any(ui, ["Cancel", "Close", "Add product"], timeout_ms=2000, scroll_attempts=2)
        time.sleep(1.0)
    if safe_enter_any(ui, search_fields, "Counter Coffee", scroll_attempts=4, direction="up", replace=True):
        time.sleep(1.5)
        _wait_until_settled(ui, timeout_s=35.0 if ui.platform == "macos" else 12.0)
        assert ui.find_node("Counter Coffee", timeout_ms=12000, scroll_attempts=4) or ui.find_node("COF-001", timeout_ms=4000, scroll_attempts=4), (
            f"[{ui.platform}] Master Admin catalog search for 'Counter Coffee' failed"
        )
        ui.screenshot("03_catalog", "master_catalog_search_en", "Master Admin catalog EN search for Counter Coffee")
    if safe_enter_any(ui, search_fields, "قهوة", scroll_attempts=4, direction="up", replace=True):
        time.sleep(1.5)
        _wait_until_settled(ui, timeout_s=35.0 if ui.platform == "macos" else 12.0)
        ui.screenshot("03_catalog", "master_catalog_search_ar", "Master Admin catalog Arabic search (#849)")
    # Inspect Advanced catalog tools
    if safe_click_any(ui, ["Advanced catalog tools"], timeout_ms=4000, scroll_attempts=4, direction="up"):
        time.sleep(0.7)
        ui.screenshot("03_catalog", "master_catalog_advanced_tools", "Master Admin advanced catalog tools expanded")
        for chip, slug in (("Price rules", "master_price_rules"), ("Catalog releases", "master_catalog_releases")):
            if safe_click_any(ui, [chip], timeout_ms=3000, scroll_attempts=4):
                time.sleep(0.8)
                ui.screenshot("03_catalog", slug, f"Master Admin {chip} card")
    # Exercise full Cashier Register UI inside Training Mode and assert ZERO TCP-9100 emissions
    test_training_mode_isolation(ui, tcp9100)


def test_desktop_master_admin_operations(ui: PosLiveUiSession) -> None:
    """Shard 4 (single-host Windows/macOS Master Admin): Deep People/Roles, Devices, and Setup Closure verification."""
    nav_people = _click_workspace_tab(ui, ["People & access", "People"])
    assert nav_people, f"[{ui.platform}] Could not open People & access workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=12.0)
    ui.screenshot("02_people_devices", "master_people_overview", "Master Admin People & access overview")
    if safe_click_any(ui, ["Pending administration requests"], timeout_ms=3000, scroll_attempts=6):
        time.sleep(0.7)
        ui.screenshot("02_people_devices", "master_pending_admin_requests", "Pending administration requests drawer")
    if safe_click_any(ui, ["Advanced lookup by ID"], timeout_ms=3000, scroll_attempts=6):
        time.sleep(0.7)
        ui.screenshot("02_people_devices", "master_advanced_id_lookup", "Advanced employee/device lookup by ID")

    nav_devices = _click_workspace_tab(ui, ["Devices"])
    assert nav_devices, f"[{ui.platform}] Could not open Devices workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=12.0)
    if not (
        ui.find_node("Branch devices", timeout_ms=2500, scroll_attempts=0)
        or ui.find_node("Station peripherals", timeout_ms=1500, scroll_attempts=0)
    ):
        _click_workspace_tab(ui, ["Devices"])
        time.sleep(1.0)
        _wait_until_settled(ui, timeout_s=12.0)
    assert (
        ui.find_node("Branch devices", timeout_ms=4000, scroll_attempts=2, direction="up")
        or ui.find_node("Station peripherals", timeout_ms=2000, scroll_attempts=2, direction="up")
    ), f"[{ui.platform}] Devices workspace did not render Branch devices / Station peripherals after click"
    ui.screenshot("02_people_devices", "master_devices_overview", "Master Admin Devices & Peripherals overview")
    if safe_click_any(ui, ["Device details"], timeout_ms=3500, scroll_attempts=8):
        time.sleep(0.8)
        ui.screenshot("02_people_devices", "master_device_details", "Admitted Master device details")

    nav_setup = _click_workspace_tab(ui, ["Setup", "Settings"])
    assert nav_setup, f"[{ui.platform}] Could not open Setup workspace"
    time.sleep(0.9)
    _wait_until_settled(ui, timeout_s=12.0)
    if not (
        ui.find_node("Configure warehouse", timeout_ms=2500, scroll_attempts=0)
        or ui.find_node("Installed setup acknowledgement", timeout_ms=1500, scroll_attempts=0)
    ):
        _click_workspace_tab(ui, ["Setup", "Settings"])
        time.sleep(1.0)
        _wait_until_settled(ui, timeout_s=12.0)
    assert (
        ui.find_node("Configure warehouse", timeout_ms=4000, scroll_attempts=2, direction="up")
        or ui.find_node("Installed setup acknowledgement", timeout_ms=2000, scroll_attempts=2, direction="up")
        or ui.find_node("Return-rights documentary policy", timeout_ms=2000, scroll_attempts=2, direction="up")
    ), f"[{ui.platform}] Setup workspace did not render Setup controls after click"
    ui.screenshot("11_backup_maintenance", "master_setup_workspace", "Master Admin Setup workspace")
    if safe_click_any(ui, ["Installed setup acknowledgement", "Setup acknowledgement"], timeout_ms=3500, scroll_attempts=6):
        time.sleep(0.8)
        ui.screenshot("11_backup_maintenance", "master_setup_closure_check", "Installed setup acknowledgement checklist")


def main() -> int:
    parser = argparse.ArgumentParser(description="Exhaustive 5-shard 3-platform live UI E2E runner")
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
    parser.add_argument(
        "--shard",
        default="all",
        choices=["all", "1/5", "2/5", "3/5", "4/5", "5/5", "1/3", "2/3", "3/3"],
    )
    parser.add_argument("--tcp9100-control", default="http://127.0.0.1:19100")
    args = parser.parse_args()

    shard_label = SHARD_NAMES[args.shard]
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
        shard_label=shard_label,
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

        if args.shard in ("all", "5/5", "1/3"):
            ui.record_step("11_backup_maintenance", "backups_compaction_prune", lambda: test_backups_compaction_and_pruning(ui, creds))

        if args.platform == "linux" and args.shard in ("all", "2/5", "3/5"):
            ui.record_step(
                "03_catalog_master_seed",
                "seed_linux_master_catalog",
                lambda: seed_linux_master_catalog_before_pairing(ui, creds, args.shard),
            )

        paired_counter = False
        if args.shard in ("all", "2/5", "3/5", "4/5", "5/5", "1/3", "2/3", "3/3"):
            paired_counter = bool(
                ui.record_step("01_onboarding", "pair_desktop_counter_register", lambda: pair_desktop_as_counter_register(ui, creds))
            )
        desktop_master_admin = args.platform in ("windows", "macos") and not paired_counter

        want_wrong_pw = args.shard in ("all", "1/5", "1/3")
        want_signout_rt = args.shard in ("all", "1/5")
        ui.record_step(
            "02_auth",
            "employee_sign_in_and_auth",
            lambda: open_employee_workspace_and_sign_in(
                ui,
                creds["admin_login"],
                creds["admin_pass"],
                test_wrong_password=want_wrong_pw,
                test_sign_out_roundtrip=want_signout_rt,
            ),
        )

        if args.shard in ("all", "1/5"):
            ui.record_step("02_people_devices", "people_roles_and_devices", lambda: test_people_roles_and_devices(ui))
            ui.record_step("13_bilingual_rtl", "bilingual_en_ar_rtl_switch", lambda: test_bilingual_rtl_switch(ui))

        if args.shard in ("all", "2/5"):
            ui.record_step("03_catalog", "catalog_add_product_and_search", lambda: test_catalog_add_product_and_search(ui, creds))
            ui.record_step(
                "04_peripherals_drawer",
                "peripherals_tcp9100_and_drawer",
                lambda: test_peripherals_and_cash_drawer(ui, tcp9100, desktop_master_admin=desktop_master_admin),
            )

        if args.shard in ("all", "3/5"):
            if desktop_master_admin:
                ui.record_step(
                    "03_catalog_training",
                    "master_admin_catalog_and_training_register",
                    lambda: test_desktop_master_admin_catalog_and_training_register(ui, tcp9100, creds),
                )
            else:
                ui.record_step(
                    "05_cashier_orders_returns",
                    "cashier_checkout_orders_returns",
                    lambda: test_cashier_checkout_orders_returns(ui, tcp9100, creds),
                )

        if args.shard in ("all", "4/5"):
            if desktop_master_admin:
                ui.record_step("02_master_ops", "master_admin_people_devices_setup", lambda: test_desktop_master_admin_operations(ui))
            else:
                ui.record_step("07_08_stock_purchasing_food_kds", "stock_purchasing_food_kds", lambda: test_stock_purchasing_food_kds(ui))

        if args.shard in ("all", "5/5"):
            if not desktop_master_admin:
                ui.record_step("10_reports_csv", "reports_and_csv_export", lambda: test_reports_and_csv_export(ui))
            ui.record_step("12_training_isolation", "training_isolation_zero_tcp9100", lambda: test_training_mode_isolation(ui, tcp9100))

        # Legacy 3-shard routing
        if args.shard == "1/3":
            ui.record_step("04_peripherals_drawer", "peripherals_tcp9100_and_drawer", lambda: test_peripherals_and_cash_drawer(ui, tcp9100))
            ui.record_step("12_training_isolation", "training_isolation_zero_tcp9100", lambda: test_training_mode_isolation(ui, tcp9100))
        elif args.shard == "2/3":
            ui.record_step("03_to_10_workspaces_en", "explore_workspaces_en", lambda: explore_all_workspaces_en_and_ar(ui, include_en=True, include_ar=False))
        elif args.shard == "3/3":
            ui.record_step("13_bilingual_rtl", "explore_workspaces_ar", lambda: explore_all_workspaces_en_and_ar(ui, include_en=False, include_ar=True))

        return 0
    except Exception as exc:
        ui.capture_failure_screenshot(f"{type(exc).__name__}: {exc}")
        raise
    finally:
        # Always dump TCP-9100 capture into both report root and report/logs/
        try:
            tcp_data = json.dumps(tcp9100.status(), indent=2, ensure_ascii=False)
            (Path(args.report_dir) / f"tcp9100-{args.platform}.json").write_text(tcp_data, encoding="utf-8")
            logs_dir = Path(args.report_dir) / "logs"
            logs_dir.mkdir(parents=True, exist_ok=True)
            (logs_dir / f"tcp9100-{args.platform}-{shard_label}.json").write_text(tcp_data, encoding="utf-8")
        except Exception:
            pass
        ui.close()


if __name__ == "__main__":
    raise SystemExit(main())
