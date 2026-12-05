#!/usr/bin/env python3
"""Local execution wiring for unchanged independently frozen ALCR cases.

No production imports, builds, devices or applications are touched by verify/prepare.
Runtime subcommands require a separately bound lead profile and heavy-slot authorization.
"""
from __future__ import annotations

import argparse
import ast
import csv
import hashlib
import json
import os
from pathlib import Path
import re
import shlex
import subprocess
import sys
import time
import uuid
import xml.etree.ElementTree as ET

BASE = Path(__file__).resolve().parent
REPO = BASE.parents[3]
FREEZE = REPO / "qa/pos/freezes/android-local-checkout-readiness-v1"
FREEZE_SHA = "603bdf454594e4f820ab1608a8e29ff36627f031e18e9f5a5471566772b5c693"
CASES_SHA = "038412f9b9efc5b72e27ce5dbfae66bd7efbfb7b3d31a2b63b4b8d932f51d6bc"
EXECUTOR = "/root/android_checkout_executor"


class Blocked(RuntimeError):
    pass


def digest(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def read_json(path: Path):
    return json.loads(path.read_bytes())


def frozen_packet():
    if digest((FREEZE / "FREEZE.json").read_bytes()) != FREEZE_SHA:
        raise Blocked("Frozen receipt bytes changed")
    receipt = read_json(FREEZE / "FREEZE.json")
    for member in receipt["members"]:
        data = (FREEZE / member["name"]).read_bytes()
        if len(data) != member["bytes"] or digest(data) != member["sha256"]:
            raise Blocked("Frozen member changed: " + member["name"])
    cases = read_json(FREEZE / "cases.json")["cases"]
    if digest((FREEZE / "cases.json").read_bytes()) != CASES_SHA:
        raise Blocked("Frozen case bytes changed")
    if [c["case_id"] for c in cases] != [f"ALCR-{i:03d}" for i in range(1, 33)]:
        raise Blocked("Frozen case identity inventory changed")
    with (FREEZE / "applicability.csv").open(newline="") as source:
        originals = list(csv.DictReader(source))
    with (FREEZE / "gates.csv").open(newline="") as source:
        gates = list(csv.DictReader(source))
    if len(originals) != 141 or len({r["scenario_id"] for r in originals}) != 141:
        raise Blocked("Original-scenario retention inventory changed")
    return receipt, cases, originals, gates


def new_directory(path: Path):
    path.mkdir(parents=True, exist_ok=False)
    return path


def write_json(path: Path, value):
    # Existing runs, bindings, failures and diagnostics are immutable to this helper.
    with path.open("x", encoding="utf-8") as out:
        json.dump(value, out, ensure_ascii=False, indent=2)
        out.write("\n")


def binding(path: Path, runtime=False):
    frozen_packet()
    value = read_json(path)
    if value.get("freeze_sha256") != FREEZE_SHA or value.get("cases_sha256") != CASES_SHA:
        raise Blocked("Binding names a different frozen packet")
    if value.get("fixture_kind") != "LQ_NATIVE_LOCAL_SYNTHETIC_NOT_GENUINE_REGISTRATION":
        raise Blocked("This driver supports only the lead-authorized narrow synthetic LQ")
    if value.get("fixture_mode") not in {"STRICT_P0", "STRICT_P1", "EXPLORATORY_NOT_ACCEPTANCE"}:
        raise Blocked("Unrecognized fixture mode")
    if value["trust"].get("TQ_status") != "BLOCKED_UNTIL_QUALIFIED":
        raise Blocked("This driver cannot manufacture or qualify genuine registration")
    if value["device"].get("package") != "com.ukkera.pos.local.testing":
        raise Blocked("Only the isolated native testing package is wired")
    if value["fixture_provisioning"].get("P1_extra_setup_grants_authorized") is not False:
        raise Blocked("Broader setup grants cannot qualify the frozen P1 fixture")
    if runtime:
        if value.get("binding_state") != "BOUND_BEFORE_EXECUTION":
            raise Blocked("Lead artifact/profile binding remains incomplete")
        if value["execution"].get("lead_runtime_slot_authorized") is not True:
            raise Blocked("Lead has not granted this runtime slot")
        required = [
            ("artifact", "source_revision"), ("artifact", "source_manifest_sha256"),
            ("artifact", "apk_sha256"), ("artifact", "schema_version"),
            ("artifact", "dependency_manifest_sha256"), ("artifact", "protocol_binding_sha256"),
            ("device", "serial"), ("device", "model"), ("device", "build_fingerprint"),
            ("device", "memory_profile"), ("execution", "network_profile"),
            ("execution", "WAN_and_central_blocked_evidence"),
        ]
        for parent, key in required:
            if value[parent].get(key) is None:
                raise Blocked(f"Missing pre-execution binding: {parent}.{key}")
        if value["execution"].get("boundary_variants_excluded") is not True:
            raise Blocked("Unbound auth/transport boundary variants cannot run in this slice")
    return value


def prepare(args):
    config = binding(args.binding)
    if args.intent == "native-setup-diagnostic" and (
        config["fixture_mode"] != "EXPLORATORY_NOT_ACCEPTANCE" or
        config.get("setup_diagnostic", {}).get("lead_direct_production_setup_authorized") is not True
    ):
        raise Blocked("Direct production setup requires the separately selected lead-authorized diagnostic binding")
    receipt, cases, _, _ = frozen_packet()
    ids = read_json(FREEZE / "fixture-identities.json")["aliases"]
    oracle = read_json(FREEZE / "numeric-oracle.json")
    # These tender inputs are verbatim fixtures.md values. No source-derived oracle.
    tender_inputs = {"M-CART": ("40000", "5800"), "PAIR": ("25000", "2200"), "ONE": ("12000", "600")}
    quantities = {"M-CART": ("2", "1"), "PAIR": ("1", "1"), "ONE": ("1", "0")}
    received, change = tender_inputs[args.fixture]
    opaque_names = ["cash-session", "cash-source", "cash-evidence", "payment-evidence", "line-A", "line-B"]
    for sku in ("QA-A", "QA-B", "QA-Z"):
        opaque_names += [f"{sku}/{part}" for part in ("publication", "product", "unit", "price", "tax", "opening", "opening-evidence")]
    # Unspecified opaque record coordinates are environmental bindings, retained before run.
    # Frozen operation/SKU/entity reference UUIDs remain unchanged in identities below.
    opaque = {name: str(uuid.uuid4()) for name in opaque_names}
    products = [
        {"alias": "QA-A", "barcode": "0012345", "price_egp": "114.00", "tax_percent": "14", "inclusion": "INCLUDED", "opening_quantity": "10", "unit_cost_egp": "20.00", "opening_value_minor": "20000"},
        {"alias": "QA-B", "barcode": "0098765", "price_egp": "100.00", "tax_percent": "14", "inclusion": "EXCLUDED", "opening_quantity": "6", "unit_cost_egp": "30.00", "opening_value_minor": "18000"},
        {"alias": "QA-Z", "barcode": "0000007", "price_egp": "57.00", "tax_percent": "14", "inclusion": "INCLUDED", "opening_quantity": "0", "unit_cost_egp": "10.00", "opening_value_minor": "0"},
    ]
    out = new_directory(args.out)
    raw_binding = args.binding.read_bytes()
    (out / "PREEXECUTION.json").write_bytes(raw_binding)
    payload = {
        "format": 1, "executor": EXECUTOR, "designer": receipt["designer"],
        "freeze_sha256": FREEZE_SHA, "cases_sha256": CASES_SHA,
        "binding_sha256": digest(raw_binding), "binding": config,
        "fixture": args.fixture, "fixture_kind": config["fixture_kind"], "intent": args.intent,
        "mode": config["fixture_mode"], "identities": ids, "opaque_binding_ids": opaque,
        "input_source": {"products_tenders_date": "fixtures.md", "products_tenders_date_sha256": digest((FREEZE / "fixtures.md").read_bytes()), "fixed_aliases": "fixture-identities.json"},
        "products": products, "quantities": {"QA-A": quantities[args.fixture][0], "QA-B": quantities[args.fixture][1]},
        "cash": {"opening_minor": oracle["opening"]["float_minor"], "received_minor": received, "change_minor": change},
        "expected_quote_minor": oracle[args.fixture]["payable_minor"],
        "business_date": "2026-10-27", "occurred_at": "2026-10-27T07:00:00Z",
        "activity": "CLOTHING", "channel": "COUNTER", "currency": "EGP", "unit": "EA",
        "case_credit": "PARTIAL_ASSERTIONS_ONLY",
        "case_ids": ["ALCR-012", "ALCR-018", "ALCR-021"] if args.intent == "checkout" and config["fixture_mode"] != "EXPLORATORY_NOT_ACCEPTANCE" else [],
        "excluded": ["GENUINE_REGISTRATION", "UNBOUND_BOUNDARIES", "LAN", "PHYSICAL_HARDWARE", "FISCAL", "L5_FAULT_VARIANTS", "COMPLETE_EFFECT_TUPLE_E"],
    }
    write_json(out / "INPUT.json", payload)
    write_json(out / "INPUT-SHA256.json", {"input_sha256": digest((out / "INPUT.json").read_bytes()), "binding_sha256": digest(raw_binding), "state": "PREPARED_NOT_EXECUTED"})
    write_json(out / "CASE-RETENTION.json", {"state": "NOT_EXECUTED", "cases": [{"case_id": c["case_id"], "original_scenario_ids": c["original_scenario_ids"], "engineering_gate_ids": c["engineering_gate_ids"], "verdict": "BLOCKED_UNTIL_QUALIFIED" if c["case_id"] in {"ALCR-001", "ALCR-002"} else "NOT RUN"} for c in cases]})
    print(json.dumps({"prepared": str(out), "fixture": args.fixture, "state": "PREPARED_NOT_EXECUTED", "runtime_binding": config["binding_state"]}))


class AdbUI:
    def __init__(self, config, out: Path, secrets):
        self.config, self.out = config, out
        self.prefix = ["adb", "-s", config["device"]["serial"]]
        self.secrets = tuple(secrets.values())
        self.events = []
        self.snapshot_number = 0

    def adb(self, *args, timeout=30, binary=False):
        result = subprocess.run(self.prefix + list(args), stdout=subprocess.PIPE, stderr=subprocess.PIPE, timeout=timeout, check=False)
        if result.returncode:
            # Command/stdout/stderr may contain private UI/credentials. Do not copy them.
            raise Blocked("ADB operation failed (exit " + str(result.returncode) + ")")
        return result.stdout if binary else result.stdout.decode("utf-8", errors="strict").strip()

    def shell(self, *words):
        return self.adb("shell", " ".join(shlex.quote(str(word)) for word in words))

    def check_profile(self):
        device = self.config["device"]
        for prop, expected in [("ro.build.version.sdk", device["api_level"]), ("ro.product.cpu.abi", device["abi"]), ("ro.build.fingerprint", device["build_fingerprint"])]:
            if self.shell("getprop", prop) != str(expected):
                raise Blocked("Observed device profile differs from pre-execution binding: " + prop)
        paths = self.shell("pm", "path", device["package"]).splitlines()
        base_paths = [line.removeprefix("package:") for line in paths if line.endswith("/base.apk")]
        if len(base_paths) != 1:
            raise Blocked("Exact installed base APK was not found")
        actual_hash = self.shell("sha256sum", base_paths[0]).split()[0]
        if actual_hash != self.config["artifact"]["apk_sha256"]:
            raise Blocked("Installed APK hash differs from pre-execution binding")

    def dump(self):
        # Separate temporary path, never an app database or private journal.
        self.shell("uiautomator", "dump", "--compressed", "/data/local/tmp/alcr-ui.xml")
        data = self.shell("cat", "/data/local/tmp/alcr-ui.xml")
        root = ET.fromstring(data[data.index("<?xml"):])
        return root

    def safe_text(self, value):
        for secret in self.secrets:
            if secret:
                value = value.replace(secret, "[REDACTED]")
        return value

    def snapshot(self, label, root=None):
        root = root if root is not None else self.dump()
        nodes = []
        for node in root.iter("node"):
            record = {key: self.safe_text(node.get(key, "")) for key in ("text", "content-desc", "class", "resource-id", "bounds", "enabled", "clickable", "checked")}
            if node.get("password") == "true" or "EditText" in node.get("class", ""):
                record["text"] = "[EDITABLE_VALUE_REDACTED]"
                record["content-desc"] = "[EDITABLE_DESCRIPTION_REDACTED]"
            nodes.append(record)
        self.snapshot_number += 1
        write_json(self.out / f"ui-{self.snapshot_number:03d}.json", {"label": label, "layer": "L4-emulator", "verdict": "OBSERVATION_ONLY", "nodes": nodes})

    @staticmethod
    def rectangle(node):
        values = [int(n) for n in re.findall(r"-?\d+", node.get("bounds", ""))]
        if len(values) != 4 or values[2] <= values[0] or values[3] <= values[1]:
            raise Blocked("UI control has no visible bounds")
        return values

    @staticmethod
    def matches(node, label, prefix=False):
        values = [node.get("text", ""), node.get("content-desc", "")]
        return any(value.startswith(label) if prefix else label == value or label in value.split("\n") for value in values)

    def swipe(self, root, direction, menu=False):
        options = [node for node in root.iter("node") if node.get("scrollable") == "true"]
        if not options:
            raise Blocked("No visible scroll container for the requested control")
        def area(node):
            x1, y1, x2, y2 = self.rectangle(node)
            return (x2 - x1) * (y2 - y1)
        selected = min(options, key=area) if menu else max(options, key=area)
        x1, y1, x2, y2 = self.rectangle(selected)
        x, upper, lower = (x1 + x2) // 2, y1 + (y2 - y1) // 5, y1 + (y2 - y1) * 4 // 5
        self.shell("input", "swipe", x, lower if direction == "down" else upper, x, upper if direction == "down" else lower, 280)

    def find(self, label, *, prefix=False, editable=False, menu=False):
        # Bounded navigation search, not mutation retries or an acceptance race schedule.
        for direction, count in (("up", 12), ("down", 80 if menu else 40)):
            previous = None
            for _ in range(count):
                root = self.dump()
                matches = [n for n in root.iter("node") if self.matches(n, label, prefix)]
                if editable:
                    edits = [n for n in root.iter("node") if "EditText" in n.get("class", "")]
                    selected = [n for n in edits if self.matches(n, label, prefix) or any(self.matches(child, label, prefix) for child in n.iter("node"))]
                    if not selected and matches:
                        # Some Android Compose versions expose the floating label beside the
                        # EditText. Bind only a spatially containing/nearest field on that row.
                        ly = self.rectangle(matches[0])[1]
                        selected = [n for n in edits if self.rectangle(n)[1] <= ly <= self.rectangle(n)[3]]
                    matches = selected
                if len(matches) == 1:
                    return root, matches[0]
                if len(matches) > 1:
                    raise Blocked("Ambiguous visible UI selector: " + label)
                identity = ET.tostring(root)
                if identity == previous:
                    break
                previous = identity
                self.swipe(root, direction, menu)
        raise Blocked("Production UI control unavailable: " + label)

    def click(self, label, prefix=False, menu=False):
        root, node = self.find(label, prefix=prefix, menu=menu)
        parents = {child: parent for parent in root.iter() for child in parent}
        target = node
        while target.get("clickable") != "true" and target in parents:
            target = parents[target]
        if target.get("enabled") == "false":
            self.snapshot("disabled: " + label, root)
            raise Blocked("Required production control is disabled: " + label)
        x1, y1, x2, y2 = self.rectangle(target if target.tag == "node" else node)
        self.shell("input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
        self.events.append({"action": "click", "label": label})

    def fill(self, label, value, secret=False):
        _, node = self.find(label, editable=True)
        x1, y1, x2, y2 = self.rectangle(node)
        self.shell("input", "tap", (x1 + x2) // 2, (y1 + y2) // 2)
        self.shell("input", "keyevent", "KEYCODE_MOVE_END")
        length = len(node.get("text", "")) + 8
        if length > 512:
            raise Blocked("Editable value is beyond the bounded input adapter")
        self.shell("input", "keyevent", *(["KEYCODE_DEL"] * length))
        if value:
            if any(ord(c) < 32 or ord(c) > 126 for c in str(value)):
                raise Blocked("This keyboard adapter accepts lead-bound ASCII inputs only")
            # Android's input-text adapter interprets literal "%s" as a space. Send
            # percent signs separately so a credential cannot be silently rewritten.
            for chunk in re.findall(r"%|[^%]+", str(value)):
                self.shell("input", "text", chunk.replace(" ", "%s"))
        self.shell("input", "keyevent", "KEYCODE_ESCAPE")
        self.events.append({"action": "fill", "label": label, "value": "[REDACTED]" if secret else str(value)})

    def select(self, label, selected):
        self.click(label + ":", prefix=True)
        self.click(selected, menu=True)

    def consent(self, label, checked=True):
        root, node = self.find(label)
        check_nodes = [n for n in node.iter("node") if n.get("checkable") == "true"]
        parents = {child: parent for parent in root.iter() for child in parent}
        target = node
        while not check_nodes and target in parents:
            target = parents[target]
            check_nodes = [n for n in target.iter("node") if n.get("checkable") == "true"]
        if len(check_nodes) != 1:
            raise Blocked("Checkbox state unavailable for: " + label)
        if (check_nodes[0].get("checked") == "true") != checked:
            self.click(label)


def native_ui(ui, config, secrets, journey):
    names = config["native_names"]
    for name in ("installer_name", "installer_login", "key_protection_visible_label"):
        if not names.get(name):
            raise Blocked("Missing lead-bound native setup input: " + name)
    ui.click("Set up or inspect the original local branch")
    ui.click("Create a new local company")
    for label, key in (("Company name", "company_name"), ("Installer name", "installer_name"), ("Installer login", "installer_login"), ("Company head name", "head_name"), ("Company head login", "head_login")):
        ui.fill(label, names[key])
    ui.click(names["key_protection_visible_label"])
    ui.click("Prepare and review the original company")
    ui.snapshot("new native-local company review; genuine registration remains blocked")
    ui.fill("New installer password", secrets["installer"], secret=True)
    ui.fill("Independent new head password", secrets["head"], secret=True)
    ui.consent("I reviewed this original root, both people, protection and both head purposes.")
    ui.click("Retain this local company and head")
    ui.fill("Original branch name", names["branch_name"])
    ui.click("Prepare the original branch allocation")
    ui.snapshot("original branch/device allocation")
    ui.fill("Fresh installer password", secrets["installer"], secret=True)
    ui.consent("Prepare only these original branch/device IDs; this does not approve the full installation.")
    ui.click("Retain original preparation")
    ui.click("Prepare only the original target")
    ui.click("Define the first employee account")
    ui.snapshot("initial first-employee grants; observe before selecting")
    ui.fill("Exact employee login", names["employee_login"])
    if journey == "native-P1":
        grants = read_json(BASE / "public-binding-v1.json")["P1_action_bindings"]
        for grant in grants:
            if grant.get("binding_state") != "BOUND_NAME_ONLY":
                raise Blocked("P1 action name is not bound: " + grant["business_action"])
            ui.select("Action code", grant["action"])
            ui.select("Verb", grant["verb"])
            ui.select("Effect", "ALLOW")
            ui.select("Owner access", "OWN_ONLY")
            ui.consent("Company scope instead of only this branch (account remains branch-local)", False)
            ui.consent("Explicitly name only this first employee", True)
            ui.fill("Maximum EGP amount in piastres (integer)", grant.get("ceiling_minor") or "")
            ui.fill("Maximum percentage in basis points (0–10000)", "")
            ui.consent("Explicitly no monetary ceiling, in EGP only (amount must be empty)", False)
            ui.click("Add this grant to the review")
    policy = config["account_configuration"]
    for label, key in (("Original authority epoch (not replacement authority)", "authority_epoch"), ("Maximum concurrent sessions (1–16)", "maximum_concurrent_sessions"), ("Access lifetime in milliseconds", "access_lifetime_ms"), ("Work lifetime in milliseconds (at least access lifetime)", "work_lifetime_ms"), ("Free failed attempts (0–5)", "free_failed_attempts"), ("Initial delay in milliseconds", "initial_delay_ms"), ("Maximum delay in milliseconds", "maximum_delay_ms"), ("Attempt timeout in milliseconds", "attempt_timeout_ms")):
        ui.fill(label, str(policy[key]))
    ui.consent("Include an explicit manager-approval policy", False)
    ui.consent("Review exactly these selections, with no hidden grants or additional admitted devices")
    ui.click("Review the COMPLETE original installation")
    ui.snapshot("exact grants/limits/head-versus-employee review; no setup acceptance")
    ui.fill("Existing company-head password", secrets["head"], secret=True)
    ui.fill("New first-employee password", secrets["employee"], secret=True)
    ui.fill("Confirm employee password", secrets["employee"], secret=True)
    ui.consent("I reviewed ALL grants, limits, durations, identities and device admission above; install only this complete definition")
    ui.click("Approve and install the original first account")
    ui.click("Enroll this original client once")
    ui.snapshot("original client connected; no employee sign-in or drawer opening implied")


def ui_run(args):
    config = binding(args.binding, runtime=True)
    private = read_json(args.credentials)
    secrets = {key: private[key] for key in ("installer", "head", "employee")}
    if any(len(secret) != 24 or any(ord(c) < 33 or ord(c) > 126 for c in secret) for secret in secrets.values()) or len(set(secrets.values())) != 3:
        raise Blocked("Credentials must be distinct lead-bound 24-character ASCII synthetic values")
    if args.journey == "native-P1" and config["fixture_mode"] != "STRICT_P1":
        raise Blocked("P1 UI journey requires its separately bound strict fixture")
    if args.journey == "native-P0" and config["fixture_mode"] != "STRICT_P0":
        raise Blocked("P0 UI journey requires its separately bound zero-grant fixture")
    out = new_directory(args.out)
    ui = AdbUI(config, out, secrets)
    actual = "PARTIAL"
    reason = None
    try:
        ui.check_profile()
        if args.launch:
            ui.shell("am", "start", "-n", config["device"]["package"] + "/com.ukkera.pos.android.MainActivity")
        if args.journey in {"native-P0", "native-P1"}:
            native_ui(ui, config, secrets, args.journey)
        elif args.journey == "reconnect":
            ui.click("Set up or inspect the original local branch")
            ui.click("Continue the original first-account installation")
            ui.click("Reopen existing client journals")
            ui.snapshot("reopened actual original client; not an ALCR restart verdict")
        elif args.journey == "signin":
            ui.click("Employee sign-in / existing branch")
            ui.click("Sign in to your branch")
            ui.fill("Account", config["native_names"]["employee_login"])
            ui.fill("Password", secrets["employee"], secret=True)
            ui.click("Sign in")
            ui.snapshot("separate local employee UI sign-in")
    except (Blocked, subprocess.TimeoutExpired, ET.ParseError) as failure:
        actual, reason = "BLOCKED", str(failure) if isinstance(failure, Blocked) else type(failure).__name__
        try:
            ui.snapshot("blocked production control")
        except Exception:
            pass
    finally:
        write_json(out / "UI-OBSERVATIONS.json", {"format": 1, "executor": EXECUTOR, "freeze_sha256": FREEZE_SHA, "binding_sha256": digest(args.binding.read_bytes()), "journey": args.journey, "fixture_kind": config["fixture_kind"], "actions": ui.events, "verdict": actual, "blocker": reason, "complete_case_pass": False, "genuine_registration": "BLOCKED_UNTIL_QUALIFIED", "remaining": ["TQ", "full assertions and variants", "production ledgers", "LAN", "physical hardware"]})
    print(json.dumps({"out": str(out), "journey": args.journey, "verdict": actual, "blocker": reason, "complete_case_pass": False}))
    return 2 if actual == "BLOCKED" else 0


def assess(args):
    _, cases, _, _ = frozen_packet()
    observed = read_json(args.input)
    if observed.get("freeze_sha256") != FREEZE_SHA:
        raise Blocked("Observations do not reference the unchanged frozen packet")
    fixture = observed.get("fixture")
    oracle = read_json(FREEZE / "numeric-oracle.json")
    if fixture not in {"M-CART", "PAIR", "ONE"}:
        raise Blocked("Unknown frozen numerical fixture")
    diagnostic = observed.get("mode") == "EXPLORATORY_NOT_ACCEPTANCE"
    assertions = []
    numeric = observed.get("numeric_observations", {})
    for field, expected in oracle[fixture].items():
        item = numeric.get(field)
        if not isinstance(item, dict) or item.get("source_kind") not in {"PROTECTED_PRODUCTION_READ", "INDEPENDENT_FRESH_DATABASE_READ"} or not item.get("evidence_reference"):
            assertions.append({"field": field, "expected": expected, "expected_source": "numeric-oracle.json#/" + fixture + "/" + field, "verdict": "BLOCKED", "reason": "Independent production observation missing; inputs/return-success/screenshots are not an oracle"})
            continue
        actual = str(item.get("value"))
        verdict = "PASS" if actual == str(expected) else "FAIL"
        assertions.append({"field": field, "expected": expected, "observed": actual, "verdict": "OBSERVED_MATCH_DIAGNOSTIC" if diagnostic and verdict == "PASS" else "DIAGNOSTIC_DIFFERENCE" if diagnostic else verdict, "source_kind": item["source_kind"], "evidence_reference": item["evidence_reference"], "expected_source": "numeric-oracle.json#/" + fixture + "/" + field})
    statuses = []
    # Planned input case IDs are not execution evidence. The runner lists only
    # actual attempted actions; inspect/setup-only diagnostics intentionally list none.
    attempted = set(observed.get("attempted_case_ids", []))
    for case in cases:
        case_id = case["case_id"]
        status = "BLOCKED_UNTIL_QUALIFIED" if case_id in {"ALCR-001", "ALCR-002"} else "NOT RUN"
        if case_id in attempted and case_id not in {"ALCR-001", "ALCR-002"}:
            status = "EXPLORATORY_NOT_ACCEPTANCE" if diagnostic else "BLOCKED" if observed.get("verdict") == "BLOCKED" else "PARTIAL"
        statuses.append({"case_id": case_id, "verdict": status, "complete_case_pass": False, "original_scenario_ids": case["original_scenario_ids"], "engineering_gate_ids": case["engineering_gate_ids"], "required_variants": case["shared_fault_variants"], "remaining_layer_platform_fault_requirements": case["layer_platform_fault_requirements"]})
    out = new_directory(args.out)
    overall = "EXPLORATORY_NOT_ACCEPTANCE" if diagnostic else "PARTIAL" if any(a["verdict"] in {"PASS", "FAIL"} for a in assertions) or any(c["verdict"] == "PARTIAL" for c in statuses) else "BLOCKED"
    write_json(out / "ASSERTION-OBSERVATIONS.json", {"freeze_sha256": FREEZE_SHA, "numeric_oracle_sha256": digest((FREEZE / "numeric-oracle.json").read_bytes()), "observations_sha256": digest(args.input.read_bytes()), "fixture": fixture, "assertions": assertions, "cases": statuses, "verdict": overall, "complete_case_pass_count": 0, "original_scenario_pass_count": 0})
    print(json.dumps({"out": str(out), "assertion_counts": {verdict: sum(a["verdict"] == verdict for a in assertions) for verdict in sorted({a["verdict"] for a in assertions})}, "verdict": overall, "complete_case_pass_count": 0}))


def verify(args):
    receipt, cases, originals, gates = frozen_packet()
    for path in BASE.rglob("*.py"):
        ast.parse(path.read_bytes(), filename=str(path))
    for path in BASE.glob("*.json"):
        read_json(path)
    ET.parse(BASE / "android-driver/src/main/AndroidManifest.xml")
    print(json.dumps({"state": "STATIC_WIRING_INTEGRITY_ONLY_NOT_EXECUTED", "frozen_members": len(receipt["members"]), "case_count": len(cases), "original_scenario_count": len(originals), "gate_rows": len(gates), "freeze_sha256": FREEZE_SHA, "cases_sha256": CASES_SHA, "runtime_executed": False, "complete_case_pass_count": 0}))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest="command", required=True)
    p = sub.add_parser("verify", help="Static packet/wiring integrity only; no app/device/build")
    p.set_defaults(function=verify)
    p = sub.add_parser("prepare", help="Create new immutable credential-free execution inputs")
    p.add_argument("--binding", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--fixture", choices=["M-CART", "PAIR", "ONE"], default="M-CART")
    p.add_argument("--intent", choices=["inspect", "checkout", "native-setup-diagnostic"], default="inspect")
    p.set_defaults(function=prepare)
    p = sub.add_parser("ui", help="Actual Android UI actions; requires lead-bound artifact and runtime slot")
    p.add_argument("--binding", type=Path, required=True)
    p.add_argument("--credentials", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--journey", choices=["native-P0", "native-P1", "reconnect", "signin"], required=True)
    p.add_argument("--launch", action="store_true", help="Explicitly launch target; omit while instrumentation already launched it")
    p.set_defaults(function=ui_run)
    p = sub.add_parser("assess", help="Compare per-assertion observations with unchanged frozen numeric oracle")
    p.add_argument("--input", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.set_defaults(function=assess)
    args = parser.parse_args()
    try:
        result = args.function(args)
        return result or 0
    except (Blocked, FileExistsError) as failure:
        print(json.dumps({"state": "BLOCKED", "reason": str(failure), "runtime_acceptance": False}), file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
