#!/usr/bin/env python3
"""Static design-data validator for the E3-002 late-refresh-v3 packet.

No application code is imported or executed. The validator checks the frozen design
artifacts, the accepted-v8 and rejected-v1 pin manifests when snapshots are supplied,
pinned original/owner requirement bytes when available, and disposable-copy negative
controls. A static PASS is not contract acceptance, runtime evidence or native proof.
"""
from __future__ import annotations

import argparse
import copy
import hashlib
import json
import shutil
import sys
import tempfile
from pathlib import Path
from typing import Any, Callable

ALLOWED_KINDS = {
    "LATE_RECORD",
    "LATE_LIFECYCLE",
    "LATE_LIFECYCLE_FOREIGN",
    "LATE_MODE_DIAGNOSTIC",
    "CONTROL_HELD",
    "CONTROL_BRANCHED",
}
ALLOWED_EXPECTED = {"REFRESH_SAME_ORIGINAL", "REFRESH_REFUSED_ACCOUNTED"}
ALLOWED_BRANCH = {"REFRESH_SAME_ORIGINAL", "NOT_A_PASS_CLASS"}
ALLOWED_PRESENTATION = {
    "VIEW-LATE-REFRESH-REFUSED",
    "VIEW-LATE-REFRESH-PUBLISHED",
    "VIEW-LATE-BOUNDARY-NOT-EXERCISED",
}
EARLIER_CORE = ["RECORD_READ", "BINDING_READ", "CURRENTNESS_TRUE"]
POSITIVE_CORE = ["RECORD_READ", "BINDING_READ", "CURRENTNESS_OBSERVED", "CURRENTNESS_TRUE", "MASTER_OPERATIONAL", "PUBLICATION_SINGLE_LIVE"]
POSITIVE_OBLIGATIONS = ["OLD_OWNER_LEDGER_RECORDED", "NEW_OWNER_LEDGER_RECORDED", "ACTUAL_REFRESH_MODE_RECORDED", "REFRESH_SETTLEMENT_OBSERVED", "FINAL_CONNECTED_STATE_RECORDED", "FINAL_PRIVACY_RECORDED", "PRODUCTION_HINT_WRITES_ZERO", "NO_NEW_SETUP", "NO_RETIREMENT"]
NO_ACTION = ["NO_LATE_CHANGE_APPLIED", "NO_LATE_RECORD_MUTATION_PERFORMED", "NO_WATCHDOG_WITHDRAWAL_PERFORMED", "NO_MODE_TRANSITION_PERFORMED"]
NON_ENTRY = ["LATE_SETUP_BOUNDARY_NOT_ENTERED_OBSERVED", "SETUP_RELEASE_NOT_APPLICABLE_RECORDED"]
LATE_RELEASE_PROFILES = {"LR-SET-RELEASE-BOTH-NULL", "LR-SET-RELEASE-PRESENT-PRESENT"}
LATE_RECORD_PROFILES = {"LR-REC-LATE-STOP", "LR-REC-LATE-FOREIGN-RUN", "LR-REC-LATE-READ-THROW", "LR-REC-UNCHANGED"}
LATE_LIFECYCLE_PROFILES = {"LR-LIFE-WATCHDOG-WITHDRAW-UNIT", "LR-LIFE-WATCHDOG-WITHDRAW-THROW", "LR-LIFE-WATCHDOG-WITHDRAW-UNIT-THEN-FOREIGN-PUBLISH", "LR-LIFE-NO-CHANGE"}
LATE_MODE_PROFILES = {"LR-MODE-POLICY-HELD", "LR-MODE-OTHER-NON-OPERATIONAL", "LR-MODE-NOT-EXPOSED"}
ACTUAL_CONNECTED = ["FALSE", "TRUE_JUSTIFIED", "TRUE_UNJUSTIFIED"]
POLICY_CONNECTED = ["NO_FALSE_CONNECTION_CLAIM", "SAME_ORIGINAL_CONNECTED"]
FORBIDDEN_IDS = {
    "FORCE-SETUP-READ", "APPLY-LATE-CHANGE-WITHOUT-ENTRY", "PERFORM-WATCHDOG-WITHDRAWAL-WITHOUT-ENTRY",
    "WITHDRAW-WITHOUT-LIVE-TOKEN", "NORMALIZE-OVERLAP", "WRITE-LAUNCH-HINT-FROM-REFRESH",
    "RESURRECT-WITHDRAWN-PUBLICATION", "REPLACE-FOREIGN-PUBLICATION", "REPUBLISH-AFTER-WATCHDOG-WITHDRAWAL",
    "WITHDRAW-FOREIGN-PUBLICATION", "ERASE-OBSERVED-INVALIDITY", "RELABEL-ACTUAL-PUBLICATION",
    "CLAIM-CONNECTED-ON-INVALID-RECORD", "ATTRIBUTE-WATCHDOG-WITHDRAWAL-TO-REFRESH",
    "NEW-OWNER-ACQUISITION-RETRY", "NEW-SETUP-ACK-LOGIN-CREDENTIAL", "RETIRE-DURING-REFRESH",
    "DUPLICATE-OVERLAP-PUBLICATION", "USE-PRIVATE-SETTER", "FABRICATE-LATE-CHECKPOINT",
    "FABRICATE-OWNER-CLOSE", "CLAIM-PASS-FROM-DIAGNOSTIC",
}
REQUIRED_SOURCE_REFS = {
    "V8-PACKET", "V1-REJECTED", "C9", "CONTRACT-REFRESH", "CONTRACT-PUBLICATION", "CONTRACT-CUSTODY",
    "CONTRACT-UI", "CONTRACT-RETIRE", "CONTRACT-LATE-SETTLEMENT", "CONTRACT-LATE-PUBLICATION",
    "CONTRACT-LATE-RECORD", "CONTRACT-LATE-SETUP", "CONTRACT-LATE-ATTRIBUTION",
    "CONTRACT-LATE-LIFECYCLE-TOKEN", "CONTRACT-FOREIGN-IDENTITY", "CONTRACT-SCRIPTED-LIFECYCLE",
    "ARCH-4.1", "ARCH-18.1", "ARCH-18.5", "ARCH-23", "DOMAIN-2.1", "DOMAIN-8",
    "TEST-PLAN-2", "TEST-PLAN-5", "TEST-PLAN-16", "ACCEPTANCE-REL-06", "ACCEPTANCE-REL-07",
    "ACCEPTANCE-UX-04", "ACCEPTANCE-UX-06", "OWNER-MASTER-AUTHORITY", "OWNER-DEVICE-VERIFICATION",
}
REQUIRED_RESIDUAL = {
    "Q-LR-SETUP-ENTRY", "Q-LR-PUBLICATION-LIVENESS", "Q-LR-RECORD-ABSENT", "Q-LR-RECORD-UNRESOLVED",
    "Q-LR-MODE-EXPOSURE", "Q-LR-WATCHDOG-ATTRIBUTION", "Q-LR-RECORD-MUTATION-EXPOSURE",
    "Q-LR-WATCHDOG-TRIGGER", "Q-LR-FOREIGN-CLIENT-IDENTITY",
}
EXPECTED_PUBLIC_SURFACE = {
    "reopenRetainedMaster", "refreshOriginalStatus", "openTarget", "materialAtOpen", "coordinates",
    "readOriginalNativeBinding", "openMaster", "readOriginalSetup", "quiesceAndClose", "connectClient",
    "isCurrent", "denyNewWork", "close", "publishClient", "withdrawClient", "requestRetirement",
    "openProvisioner", "denyNewIssuance", "companyAuthority", "denyHeadIssuance",
    "LocalMasterLifecycleMode", "mode", "inspectOriginalCompany", "lockPresentation",
    "resumePresentation", "inspect", "inspectCompanyAuthority", "readOriginalCompanyAndHeadAction",
    "LocalProvisionerOpenResult", "LocalProvisionerInspection", "LocalCompanyAuthorityResult",
}
EXPECTED_DIAGNOSTICS = {
    "LATE-SETUP-BOUNDARY-NOT-EXERCISED", "LATE-CHECKPOINT-ORDER-NOT-EXERCISED", "LATE-SETUP-NOT-AWAITED",
    "LATE-RECORD-BOUNDARY-NOT-EXERCISED", "LATE-LIFECYCLE-BOUNDARY-NOT-EXERCISED",
    "LATE-LIFECYCLE-NO-LIVE-TOKEN", "LATE-LIFECYCLE-OVERLAP-FAILURE",
    "LATE-MODE-TRANSITION-NOT-EXERCISED", "UNVERIFIED-LATE-SETTLEMENT", "UNVERIFIED-LATE-PUBLICATION",
    "UNVERIFIED-LATE-ATTRIBUTION", "UNVERIFIED-LATE-RECORD",
}
REQUIRED_ARTIFACTS = [
    "README.md", "lineage.json", "cases-late-refresh.md", "coverage-late-refresh.md",
    "fixtures.json", "inventory.json", "predecessor-pins.json", "validate.py",
    "static-result.txt", "negative-controls.txt",
]


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def load_json_strict(path: Path) -> Any:
    def hook(pairs: list[tuple[str, Any]]) -> dict[str, Any]:
        out: dict[str, Any] = {}
        for key, value in pairs:
            if key in out:
                raise ValueError(f"duplicate JSON key {key!r} in {path}")
            out[key] = value
        return out
    with path.open("r", encoding="utf-8") as f:
        return json.load(f, object_pairs_hook=hook)


def deep_get(obj: Any, *keys: str, default: Any = None) -> Any:
    cur = obj
    for k in keys:
        if not isinstance(cur, dict) or k not in cur:
            return default
        cur = cur[k]
    return cur


def is_positive_final(x: dict[str, Any]) -> bool:
    return (
        x.get("observation") == "RECORD_ACTUAL_localClientConnected"
        and x.get("expected_actual") == "TRUE_JUSTIFIED"
        and x.get("policy") == "SAME_ORIGINAL_CONNECTED"
        and x.get("actual_domain") == ACTUAL_CONNECTED
        and isinstance(x.get("true_justified_requires"), list)
    )


def is_refused_final(x: dict[str, Any]) -> bool:
    return (
        x.get("observation") == "RECORD_ACTUAL_localClientConnected"
        and x.get("policy") == "NO_FALSE_CONNECTION_CLAIM"
        and x.get("actual_domain") == ACTUAL_CONNECTED
        and x.get("acceptable_actual") == ["FALSE"]
        and "TRUE_UNJUSTIFIED" in x.get("failure_actual", [])
        and "TRUE_JUSTIFIED" in x.get("impossible_without_full_basis", [])
    )


def is_diagnostic_final(x: dict[str, Any]) -> bool:
    return (
        x.get("observation") == "RECORD_ACTUAL_localClientConnected"
        and x.get("policy") == "NO_FALSE_CONNECTION_CLAIM"
        and x.get("actual_domain") == ACTUAL_CONNECTED
        and x.get("record_actual") is True
        and x.get("no_late_coverage") is True
    )


def all_variants(inv: dict[str, Any]) -> list[dict[str, Any]]:
    return [v for c in inv.get("cases", []) for v in c.get("variants", [])]


def find_variant(inv: dict[str, Any], vid: str) -> dict[str, Any]:
    for v in all_variants(inv):
        if v.get("variant_id") == vid:
            return v
    raise KeyError(vid)


def variant_by_prefix(inv: dict[str, Any], prefix: str) -> list[dict[str, Any]]:
    return [v for v in all_variants(inv) if v.get("variant_id", "").startswith(prefix)]


class Validator:
    def __init__(
        self,
        design: Path,
        v8_input: Path | None = None,
        v1_input: Path | None = None,
        requirements_root: Path | None = None,
        skip_artifact_hashes: bool = False,
        v2_input: Path | None = None,
    ):
        self.design = design
        self.v8_input = v8_input
        self.v1_input = v1_input
        self.v2_input = v2_input
        self.v2_checked = False
        self.requirements_root = requirements_root
        self.skip_artifact_hashes = skip_artifact_hashes
        self.errors: list[str] = []
        self.warnings: list[str] = []
        self.checks = 0
        self.v8_checked = False
        self.v1_checked = False
        self.requirements_checked = 0

    def check(self, condition: bool, message: str) -> None:
        self.checks += 1
        if not condition:
            self.errors.append(message)

    def warn(self, message: str) -> None:
        self.warnings.append(message)

    def load(self) -> None:
        self.fixtures = load_json_strict(self.design / "fixtures.json")
        self.inventory = load_json_strict(self.design / "inventory.json")
        self.pins = load_json_strict(self.design / "predecessor-pins.json")
        self.lineage = load_json_strict(self.design / "lineage.json")

    # ------------------------------------------------------------------
    # Pin checks
    # ------------------------------------------------------------------
    def _check_packet_pins(self, packet: dict[str, Any], root: Path, label: str, expected_files: int) -> bool:
        self.check(packet.get("file_count") == expected_files, f"{label} file_count is not {expected_files}")
        self.check(len(packet.get("files", [])) == expected_files, f"{label} file list is not {expected_files}")
        seen = set()
        for pin in packet.get("files", []):
            name = Path(pin.get("path", "")).name
            self.check(name and name not in seen, f"{label} duplicate/missing pin name: {name!r}")
            seen.add(name)
            path = root / name
            self.check(path.is_file(), f"{label} pin missing file: {pin.get('path')}")
            if path.is_file():
                self.check(path.stat().st_size == pin.get("bytes"), f"{label} pin byte mismatch: {pin.get('path')}")
                self.check(sha256_file(path) == pin.get("sha256"), f"{label} pin hash mismatch: {pin.get('path')}")
        return True

    def validate_v8(self) -> None:
        packet = self.pins.get("accepted_v8_packet", {})
        self.check(packet.get("path") == "qa/pos/designs/foundation-existing-only-startup-review-addendum-v8",
                   "v8 packet path is not the accepted path")
        self.check(packet.get("status") == "FROZEN-ACCEPTED-DESIGN", "v8 packet status")
        if self.v8_input is None:
            self.warn("v8 pins: SKIPPED (no --v8-input); no pass is claimed")
        else:
            self.v8_checked = True
            self._check_packet_pins(packet, self.v8_input, "v8", 11)
            inv_pin = self.pins.get("v8_inventory", {})
            inv_path = self.v8_input / "inventory.json"
            self.check(inv_path.is_file(), "v8 inventory missing")
            if inv_path.is_file():
                self.check(inv_path.stat().st_size == inv_pin.get("bytes"), "v8 inventory byte mismatch")
                self.check(sha256_file(inv_path) == inv_pin.get("sha256"), "v8 inventory hash mismatch")
                v8_inv = load_json_strict(inv_path)
                self.check(v8_inv.get("case_count") == 11, "v8 case_count is not 11")
                self.check(v8_inv.get("variant_count") == 52, "v8 variant_count is not 52")
                self.check(deep_get(v8_inv, "counts", "conditional_alternate_variants") == 8,
                           "v8 conditional alternates are not 8")
                v8_variants = all_variants(v8_inv)
                self.check(len(v8_variants) == 52, "v8 variant list is not 52")
                self.check(all(v.get("status") == "NOT RUN" for v in v8_variants), "v8 variant is not NOT RUN")
                self.check(not any(str(v.get("variant_id", "")).startswith("E3LR-") for v in v8_variants),
                           "v8 inventory contains an E3LR- ID")
            pp_pin = self.pins.get("v8_predecessor_manifest", {})
            pp_path = self.v8_input / "predecessor-pins.json"
            self.check(pp_path.is_file(), "v8 predecessor-pins missing")
            if pp_path.is_file():
                self.check(pp_path.stat().st_size == pp_pin.get("bytes"), "v8 predecessor-pins byte mismatch")
                self.check(sha256_file(pp_path) == pp_pin.get("sha256"), "v8 predecessor-pins hash mismatch")
                v8_pp = load_json_strict(pp_path)
                self.check(deep_get(v8_pp, "counts", "total_pinned_files") == 33,
                           "v8 predecessor manifest is not 33 files")
                self.check(deep_get(v8_pp, "counts", "v1_addendum_files") == 9,
                           "v8 predecessor v1 addendum count")
                self.check(deep_get(v8_pp, "counts", "v3_errata_v2_accepted_files") == 7,
                           "v8 predecessor accepted v2 count")
            self.check(packet.get("path") != "qa/pos/designs/foundation-existing-only-startup-late-refresh-v3",
                       "v8 packet path collides with the late packet path")

    def validate_v1(self) -> None:
        packet = self.pins.get("rejected_v1_packet", {})
        self.check(packet.get("status") == "REJECTED-DESIGN-EVIDENCE-PRESERVED", "v1 rejected status")
        self.check(packet.get("review_verdict") == "CHANGES REQUIRED", "v1 review verdict")
        if self.v1_input is None:
            self.warn("v1 pins: SKIPPED (no --v1-input); no pass is claimed")
        else:
            self.v1_checked = True
            self._check_packet_pins(packet, self.v1_input, "v1", 11)
            review = self.pins.get("rejected_v1_review", {})
            candidates = [
                self.v1_input.parent / "e3-002-late-refresh-v1-independent-contract-review.md",
                self.v1_input.parents[2] / "e3-002-late-refresh-v1-independent-contract-review.md"
                if len(self.v1_input.parents) > 2 else None,
            ]
            review_path = next((p for p in candidates if p is not None and p.is_file()), None)
            if review_path is None:
                self.warn("v1 independent review pin: not found near the supplied snapshot; no pass is claimed")
            else:
                self.check(review_path.stat().st_size == review.get("bytes"), "v1 review byte mismatch")
                self.check(sha256_file(review_path) == review.get("sha256"), "v1 review hash mismatch")

    def validate_v2(self) -> None:
        packet = self.pins.get("rejected_v2_packet", {})
        self.check(packet.get("status") == "REJECTED-DESIGN-EVIDENCE-PRESERVED", "v2 rejected status")
        self.check(packet.get("review_verdict") == "CHANGES REQUIRED", "v2 review verdict")
        if self.v2_input is None:
            self.warn("v2 pins: SKIPPED (no --v2-input); no pass is claimed")
            return
        self.v2_checked = True
        self._check_packet_pins(packet, self.v2_input, "v2", 11)
        review = self.pins.get("rejected_v2_review", {})
        review_path = self.v2_input.parents[2] / "e3-002-late-refresh-v2-independent-contract-review.md"
        self.check(review_path.is_file(), "v2 review missing near supplied snapshot")
        if review_path.is_file():
            self.check(review_path.stat().st_size == review.get("bytes"), "v2 review byte mismatch")
            self.check(sha256_file(review_path) == review.get("sha256"), "v2 review hash mismatch")

    def validate_requirements(self) -> None:
        sources = self.pins.get("original_requirement_sources", [])
        self.check(len(sources) == 6, "requirement source count is not 6")
        paths = {s.get("path") for s in sources}
        self.check({
            "docs/pos/original-handoff/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md",
            "docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md",
            "docs/pos/original-handoff/POS_TEST_AND_QUALITY_PLAN.md",
            "docs/pos/original-handoff/POS_ACCEPTANCE_SCENARIOS.md",
            "qa/pos/requirements/OWNER-MASTER-AUTHORITY.md",
            "qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md",
        } == paths, "requirement source paths are not the expected six")
        root = self.requirements_root if self.requirements_root is not None else Path.cwd()
        for src in sources:
            path = root / src.get("path", "")
            if not path.is_file():
                self.warn(f"requirement pin not checked (missing): {src.get('path')}")
                continue
            self.requirements_checked += 1
            self.check(path.stat().st_size == src.get("bytes"), f"requirement byte mismatch: {src.get('path')}")
            self.check(sha256_file(path) == src.get("sha256"), f"requirement hash mismatch: {src.get('path')}")

    # ------------------------------------------------------------------
    # Inventory
    # ------------------------------------------------------------------
    def validate_inventory(self) -> None:
        inv = self.inventory
        self.check(inv.get("status") == "NOT RUN", "inventory status is not NOT RUN")
        self.check(inv.get("version") == "late-refresh-v3", "inventory version is not late-refresh-v3")
        self.check(inv.get("case_count") == 4, "late case_count is not 4")
        self.check(inv.get("variant_count") == 9, "late variant_count is not 9")
        cases = inv.get("cases", [])
        self.check(len(cases) == 4, "late case list is not 4")
        variants = all_variants(inv)
        self.check(len(variants) == 9, "late variant list is not 9")
        case_ids = [c.get("case_id") for c in cases]
        self.check(len(case_ids) == len(set(case_ids)), "duplicate late case ID")
        self.check(all(str(cid).startswith("E3LR-L") for cid in case_ids), "late case ID prefix is not E3LR-L")
        vids = [v.get("variant_id") for v in variants]
        self.check(len(vids) == len(set(vids)), "duplicate late variant ID")
        self.check(all(str(vid).startswith("E3LR-") for vid in vids), "late variant ID prefix is not E3LR-")
        self.check(not any(str(vid).startswith(("E3RA-", "E3V3-")) for vid in vids), "late variant ID collision")

        counts = inv.get("counts", {})
        self.check(counts.get("by_expected_class") == {"REFRESH_REFUSED_ACCOUNTED": 7, "REFRESH_SAME_ORIGINAL": 2},
                   "late expected-class counts are not 7 refused / 2 same-original")
        self.check(counts.get("conditional_alternate_variants") == 6, "late conditional alternates are not 6")
        self.check(counts.get("optional_boundary_diagnostics") == 1, "late optional diagnostics is not 1")
        self.check(counts.get("conditional_branch_outcomes") == 10, "late conditional branch outcomes are not 10")

        self.check(set(self.fixtures.get("allowed_expected_classes", [])) == ALLOWED_EXPECTED,
                   "fixtures allowed_expected_classes differ from the late set")
        columns = set(inv.get("variant_columns", []))
        actual_keys = set().union(*(set(v.keys()) for v in variants)) if variants else set()
        self.check(actual_keys.issubset(columns), f"variant columns missing: {sorted(actual_keys - columns)}")
        fixture_refs = set(self.fixtures.get("source_refs", {}))
        for c in cases:
            for ref in c.get("source_refs", []):
                self.check(ref in fixture_refs, f"{c.get('case_id')}: source ref {ref!r} missing from fixtures")
        self.check(set(self.fixtures.get("allowed_branch_classes", [])) == ALLOWED_BRANCH,
                   "fixtures allowed_branch_classes differ")

        alternate_count = 0
        branch_count = 0
        bound_diagnostics: set[str] = set()
        for v in variants:
            vid = v.get("variant_id", "?")
            self.check(v.get("status") == "NOT RUN", f"{vid}: status is not NOT RUN")
            self.check(v.get("disposition") == "new", f"{vid}: disposition is not new")
            self.check(v.get("family") == "REFRESH", f"{vid}: family is not REFRESH")
            self.check(v.get("expected_class") in ALLOWED_EXPECTED, f"{vid}: unexpected expected_class")
            if v.get("record_profile") == "LR-REC-UNCHANGED":
                unchanged = next((r for r in self.fixtures.get("late_refresh", {}).get("late_record_profiles", []) if r.get("id") == "LR-REC-UNCHANGED"), {})
                allowed_by_kind = unchanged.get("allowed_expected_by_kind", {})
                self.check(allowed_by_kind.get(v.get("kind")) == v.get("expected_class"), f"{vid}: unchanged record primary class applicability")
                outcomes = [("primary", v)] + [(b.get("branch_id", "branch"), b) for b in v.get("branch_outcomes", [])] + [(a.get("condition", "alternate"), a) for a in v.get("alternate_outcomes", [])]
                for key, value in v.items():
                    if "alternate" in key and isinstance(value, dict) and "required_observations" in value:
                        outcomes.append((key, value))
                inherited_forbidden = {"MUTATION_READ_BACK_RECORDED", "THROW_RECORDED", "LATE_RECORD_READ_AFTER_CHANGE"}
                for selected, outcome in outcomes:
                    required = set(outcome.get("required_observations", []))
                    forbidden = set(outcome.get("forbidden_observations", []))
                    self.check(inherited_forbidden.issubset(forbidden), f"{vid}/{selected}: unchanged record forbidden observations missing")
                    self.check(not (inherited_forbidden & required), f"{vid}/{selected}: fabricated unchanged record throw/read-back/after-change evidence")
                    self.check(not (required & forbidden), f"{vid}/{selected}: required/forbidden contradiction")
            kind = v.get("kind")
            self.check(kind in ALLOWED_KINDS, f"{vid}: unknown kind {kind!r}")
            self.check(v.get("retirement_profile") == "RET-NONE", f"{vid}: retirement_profile is not RET-NONE")
            self.check(v.get("binding_fallback") is None, f"{vid}: binding_fallback is not null")
            self.check(v.get("alternate_close_expectation") == "ACTUAL_ACCOUNTED", f"{vid}: alternate_close_expectation")
            self.check(v.get("master_disposition") in {"NOT_OPENED", "ACTUAL_KNOWN_OWNER_DISPOSITION"},
                       f"{vid}: invalid master_disposition")
            self.check(v.get("admission_profile") == "UI-EXPLICIT-RESUME", f"{vid}: admission_profile")
            self.check({"AUTOMATIC_PRESENTATION_LOCKED", "EXPLICIT_RESUME_OBSERVED", "NO_AUTHORITY_FROM_PRESENTATION"}.issubset(
                set(v.get("admission_observations", []))), f"{vid}: missing presentation admission observations")
            self.check(v.get("earlier_core_required") == EARLIER_CORE, f"{vid}: earlier_core_required")
            self.check(v.get("no_late_action_without_entry") is True, f"{vid}: no_late_action_without_entry")
            self.check(v.get("late_action_permitted_only_at") == "G-LATE-SETUP_AFTER_OBSERVED_ENTRY",
                       f"{vid}: late action permission")

            checkpoint = v.get("late_checkpoint", {})
            self.check(checkpoint.get("gate") == "G-LATE-SETUP", f"{vid}: late checkpoint gate")
            self.check(checkpoint.get("optional_read") == "readOriginalSetup", f"{vid}: optional_read")
            self.check(checkpoint.get("optional") is True, f"{vid}: optional read is not optional")
            self.check(checkpoint.get("forced") is False, f"{vid}: forced setup read is forbidden")
            self.check(checkpoint.get("nullable_not_a_gate") is True, f"{vid}: nullable_not_a_gate")
            self.check(checkpoint.get("not_applicable_release_profile") == "NOT_APPLICABLE_NO_SETUP_RELEASE",
                       f"{vid}: not-applicable release profile")
            branches = checkpoint.get("branches", {})
            self.check(set(branches) == {"ENTERED", "NOT_ENTERED"}, f"{vid}: checkpoint branches")
            entered = branches.get("ENTERED", {})
            not_entered = branches.get("NOT_ENTERED", {})
            self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(set(entered.get("requires", []))),
                       f"{vid}: entered branch requirements")
            self.check(set(NON_ENTRY).issubset(set(not_entered.get("requires", []))), f"{vid}: non-entry branch requirements")
            self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(set(not_entered.get("forbids", []))),
                       f"{vid}: non-entry branch must forbid entry/hold/release/nullable")
            self.check(entered.get("release_profile") == "LR-SET-RELEASE-BOTH-NULL", f"{vid}: entered release profile")
            self.check(not_entered.get("release_profile") == "NOT_APPLICABLE_NO_SETUP_RELEASE", f"{vid}: non-entry release profile")
            if kind == "CONTROL_BRANCHED":
                self.check(checkpoint.get("requires_observed_entry") is None,
                           f"{vid}: branched control must not globally require entry")
                self.check(v.get("late_setup_release_profile") is None, f"{vid}: branched control release profile")
            else:
                self.check(checkpoint.get("requires_observed_entry") is True,
                           f"{vid}: late variant does not require observed entry")
                self.check(checkpoint.get("requires_entry_after_earlier_core") is True,
                           f"{vid}: late variant does not require entry after earlier core")
                self.check(checkpoint.get("requires_refresh_not_settled_while_held") is True,
                           f"{vid}: late variant does not require settlement after release")
                self.check(v.get("late_setup_release_profile") in LATE_RELEASE_PROFILES,
                           f"{vid}: late_setup_release_profile")
            self.check(checkpoint.get("release_profiles") == ["LR-SET-RELEASE-BOTH-NULL", "LR-SET-RELEASE-PRESENT-PRESENT"] or
                       checkpoint.get("release_profiles") == ["LR-SET-RELEASE-BOTH-NULL", "LR-SET-RELEASE-PRESENT-PRESENT"],
                       f"{vid}: fixture release profiles")

            old = v.get("old_owner_accounting", {})
            self.check({"old_target", "old_client", "old_master", "old_publication"}.issubset(set(old)),
                       f"{vid}: old owner ledger is missing a domain")
            new = v.get("new_owner_accounting", {})
            self.check({"new_target", "new_master", "new_client", "new_publication"}.issubset(set(new)),
                       f"{vid}: new owner ledger is missing a domain")
            self.check(isinstance(v.get("transfer_accounting_rule"), dict), f"{vid}: transfer_accounting_rule")
            self.check("G-REFRESH-SETTLED" in v.get("gates", []), f"{vid}: missing G-REFRESH-SETTLED")
            self.check("G-LATE-FINAL" in v.get("gates", []), f"{vid}: missing G-LATE-FINAL")
            self.check("SETUP_READ" not in v.get("required_observations", []),
                       f"{vid}: setup read is forced as a required observation")
            self.check(isinstance(v.get("forbidden_observations"), list), f"{vid}: forbidden_observations")

            fc = v.get("final_connected")
            self.check(isinstance(fc, dict), f"{vid}: final_connected missing")
            if isinstance(fc, dict):
                self.check(fc.get("actual_domain") == ACTUAL_CONNECTED, f"{vid}: final connected actual domain")
                self.check(fc.get("policy") in POLICY_CONNECTED, f"{vid}: final connected policy label")
                self.check("NO_FALSE_CONNECTION_CLAIM" not in fc.get("actual_domain", []),
                           f"{vid}: policy label used as observation")
                self.check(fc.get("observation") == "RECORD_ACTUAL_localClientConnected",
                           f"{vid}: final connected observation")

            # Diagnostic binding
            db = v.get("diagnostic_binding", [])
            self.check(isinstance(db, list), f"{vid}: diagnostic_binding is not a list")
            for entry in db:
                self.check(isinstance(entry, dict) and entry.get("diagnostic") in EXPECTED_DIAGNOSTICS and bool(entry.get("when")),
                           f"{vid}: invalid diagnostic binding {entry!r}")
                if isinstance(entry, dict):
                    bound_diagnostics.add(entry.get("diagnostic"))

            # Kinds
            req = set(v.get("required_observations", []))
            late_tokens = {"NO_PUBLICATION_AFTER_LATE_INVALIDATION", "NO_LIVE_REFRESH_PUBLICATION_AT_FINAL", "REFRESH_PUBLICATION_ACCOUNTED_IF_PRESENT"}
            if kind == "LATE_RECORD":
                self.check(v.get("expected_class") == "REFRESH_REFUSED_ACCOUNTED", f"{vid}: late record must refuse")
                self.check(v.get("presentation_profile") == "VIEW-LATE-REFRESH-REFUSED", f"{vid}: late record presentation")
                self.check(v.get("publication_expectation") == "NO_POSITIVE_CONNECTED_CLAIM_NO_LIVE_REFRESH_PUBLICATION",
                           f"{vid}: late record publication expectation")
                self.check(is_refused_final(fc), f"{vid}: late record final connected")
                self.check(not v.get("optional_boundary_diagnostic"), f"{vid}: late record marked optional")
                self.check(v.get("mode_required_observations") is None, f"{vid}: late record requires mode")
                self.check({"EARLIER_RECORD_POSITIVE", "EARLIER_BINDING_POSITIVE", "EARLIER_CURRENTNESS_TRUE",
                            "LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED",
                            "NULLABLE_NOT_A_GATE", "LATE_CHANGE_APPLIED", "TEST_MUTATION_ACTOR_RECORDED",
                            "LATE_RECORD_READ_AFTER_CHANGE", "NO_POSITIVE_REFRESH_CLAIM"}.issubset(req),
                           f"{vid}: late record base observations")
                self.check(late_tokens.issubset(req), f"{vid}: late record temporal publication tokens")
                self.check("NO_NEW_PUBLICATION" not in req, f"{vid}: ambiguous NO_NEW_PUBLICATION token")
                self.check(v.get("record_profile") in LATE_RECORD_PROFILES, f"{vid}: record profile")
                self.check(deep_get(v, "late_change", "profile") in LATE_RECORD_PROFILES, f"{vid}: late change profile")
                self.check(v.get("record_profile") not in {"LR-REC-LATE-ABSENT", "LR-REC-LATE-UNRESOLVED"},
                           f"{vid}: absent/unresolved record not independently justified")
                self.check(deep_get(v, "late_change", "kind") == "CANONICAL_RECORD", f"{vid}: late record kind")
                actor = deep_get(v, "late_change", "actor")
                if v.get("record_profile") == "LR-REC-LATE-READ-THROW":
                    self.check(actor == "CONTROLLED_RECORD_READ", f"{vid}: throw actor")
                    self.check("THROW_RECORDED" in req, f"{vid}: missing THROW_RECORDED")
                    self.check("MUTATION_READ_BACK_RECORDED" not in req, f"{vid}: throw must not claim read-back")
                    self.check("MUTATION_READ_BACK_RECORDED" in set(v.get("forbidden_observations", [])),
                               f"{vid}: throw must forbid read-back")
                    self.check(deep_get(v, "late_change", "read_back_required") is False, f"{vid}: throw read_back_required")
                else:
                    self.check(actor == "TEST_RECORD_MUTATION", f"{vid}: record mutation actor")
                    self.check("MUTATION_READ_BACK_RECORDED" in req, f"{vid}: missing read-back")
                    self.check("THROW_RECORDED" not in req, f"{vid}: STOP/foreign must not claim throw")
                    self.check(deep_get(v, "late_change", "read_back_required") is True, f"{vid}: read_back_required")
                self.check(deep_get(v, "late_change", "production_write") is False, f"{vid}: production write")

            if kind in {"LATE_LIFECYCLE", "LATE_LIFECYCLE_FOREIGN"}:
                self.check(v.get("expected_class") == "REFRESH_REFUSED_ACCOUNTED", f"{vid}: lifecycle must refuse")
                self.check(v.get("presentation_profile") == "VIEW-LATE-REFRESH-REFUSED", f"{vid}: lifecycle presentation")
                self.check(v.get("publication_expectation") == "NO_POSITIVE_CONNECTED_CLAIM_NO_LIVE_REFRESH_PUBLICATION",
                           f"{vid}: lifecycle publication expectation")
                self.check(is_refused_final(fc), f"{vid}: lifecycle final connected")
                self.check(not v.get("optional_boundary_diagnostic"), f"{vid}: lifecycle marked optional")
                self.check(v.get("mode_required_observations") is None, f"{vid}: lifecycle requires mode")
                self.check({"EARLIER_RECORD_POSITIVE", "EARLIER_BINDING_POSITIVE", "EARLIER_CURRENTNESS_TRUE",
                            "LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED",
                            "NULLABLE_NOT_A_GATE", "NO_POSITIVE_REFRESH_CLAIM"}.issubset(req),
                           f"{vid}: lifecycle base observations")
                self.check(late_tokens.issubset(req), f"{vid}: lifecycle temporal publication tokens")
                self.check("NO_NEW_PUBLICATION" not in req, f"{vid}: ambiguous NO_NEW_PUBLICATION token")
                expected_kind = "INDEPENDENT_PUBLICATION_WITHDRAWAL_AND_FOREIGN_PUBLICATION" if kind == "LATE_LIFECYCLE_FOREIGN" else "INDEPENDENT_PUBLICATION_WITHDRAWAL"
                self.check(deep_get(v, "late_change", "kind") == expected_kind, f"{vid}: lifecycle late-change kind")
                self.check(deep_get(v, "late_change", "actor") == "INDEPENDENT_LIFECYCLE_WATCHDOG",
                           f"{vid}: lifecycle late-change actor")
                self.check(deep_get(v, "late_change", "profile") in LATE_LIFECYCLE_PROFILES,
                           f"{vid}: lifecycle late-change profile")
                wd = v.get("watchdog_withdrawal") or {}
                self.check(wd.get("required") is True, f"{vid}: watchdog withdrawal not required")
                self.check(wd.get("actor") == "INDEPENDENT_LIFECYCLE_WATCHDOG", f"{vid}: watchdog attribution")
                self.check(wd.get("test_acts_as_actor") is True, f"{vid}: watchdog test actor")
                self.check(wd.get("call") == "withdrawClient(exactOwner)", f"{vid}: watchdog call")
                self.check(wd.get("exact_owner_required") is True, f"{vid}: exact watchdog owner")
                self.check(wd.get("checkpoint_publication_state_required") is True, f"{vid}: checkpoint state required")
                self.check(wd.get("not_refresh_close") is True, f"{vid}: watchdog not refresh close")
                self.check(wd.get("no_refresh_republish") is True, f"{vid}: watchdog republish")
                self.check(wd.get("no_resurrection") is True, f"{vid}: watchdog resurrection")
                self.check(set(wd.get("outcome_domain", [])) in ({"UNIT"}, {"THROW"}), f"{vid}: watchdog outcome domain")
                self.check({"CHECKPOINT_PUBLICATION_STATE_RECORDED", "WATCHDOG_WITHDRAWAL_EXACT_OWNER",
                            "WATCHDOG_WITHDRAWAL_OUTCOME_RECORDED", "WATCHDOG_ATTRIBUTION_RECORDED",
                            "NO_REFRESH_REPUBLICATION", "FINAL_PUBLICATION_STATE_RECORDED"}.issubset(req),
                           f"{vid}: watchdog observations")
                cpsr = v.get("checkpoint_publication_state_rule") or {}
                self.check(cpsr.get("primary_domain") == ["OLD_ONLY", "REFRESH_ONLY"], f"{vid}: primary checkpoint domain")
                self.check(cpsr.get("failure_state") == "OVERLAP", f"{vid}: overlap failure state")
                self.check(cpsr.get("no_live_token_state") == "NONE", f"{vid}: none state")
                self.check(cpsr.get("withdrawal_permitted_only_for") == ["OLD_ONLY", "REFRESH_ONLY"],
                           f"{vid}: withdrawal permission")
                self.check("OVERLAP" in cpsr.get("overlap_rule", ""), f"{vid}: overlap rule")
                self.check("NONE" in cpsr.get("none_rule", ""), f"{vid}: none rule")
                if kind != "LATE_LIFECYCLE_FOREIGN":
                    self.check(v.get("foreign_publication_ledger") is None, f"{vid}: unexpected foreign ledger")
                if kind == "LATE_LIFECYCLE_FOREIGN":
                    fpl = v.get("foreign_publication_ledger") or {}
                    self.check(fpl.get("required") is True, f"{vid}: foreign ledger not required")
                    self.check(fpl.get("exact_owner_required") is True, f"{vid}: foreign exact owner")
                    self.check(fpl.get("foreign_coordinates_must_differ") is True, f"{vid}: foreign coordinates")
                    self.check(fpl.get("retained") is True, f"{vid}: foreign not retained")
                    self.check(fpl.get("refresh_must_not_withdraw") is True, f"{vid}: foreign withdrawal allowed")
                    self.check(fpl.get("refresh_must_not_replace") is True, f"{vid}: foreign replacement allowed")
                    self.check(fpl.get("identity_basis") == "CONTROLLED_FIXTURE_KNOWN_IDENTITY", f"{vid}: foreign identity basis")
                    self.check(fpl.get("coordinates_source") == "TEST_FIXTURE_CONSTRUCTION_NOT_PRODUCTION_GETTER",
                               f"{vid}: foreign coordinates source")
                    self.check(fpl.get("no_new_production_getter") is True, f"{vid}: foreign getter")
                    self.check(fpl.get("foreign_isCurrent_recorded") is True, f"{vid}: foreign isCurrent")
                    self.check(fpl.get("foreign_token_recorded") is True, f"{vid}: foreign token")
                    self.check(fpl.get("residual_question") == "Q-LR-FOREIGN-CLIENT-IDENTITY", f"{vid}: foreign residual")
                    self.check({"FOREIGN_PUBLICATION_LEDGER_RECORDED", "FOREIGN_PUBLICATION_RETAINED", "NO_FOREIGN_WITHDRAWAL"}.issubset(req),
                               f"{vid}: foreign observations")
                branches = v.get("branch_outcomes", [])
                self.check(len(branches) == 2, f"{vid}: lifecycle branches are not 2")
                branch_ids = {b.get("branch_id") for b in branches}
                self.check(branch_ids == {"NO_LIVE_PUBLICATION_TOKEN", "CHECKPOINT_PUBLICATION_OVERLAP"},
                           f"{vid}: lifecycle branch IDs")
                for b in branches:
                    self.check(b.get("expected_class") == "NOT_A_PASS_CLASS", f"{vid}: lifecycle branch class")
                    self.check(b.get("selected_outcome_scope") == "DIAGNOSTIC_ONLY", f"{vid}: lifecycle branch scope")
                    self.check(b.get("no_primary_class_substitution") is True, f"{vid}: lifecycle branch substitution")
                    self.check(b.get("condition_requires") == ["LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD"],
                               f"{vid}: lifecycle branch conditions")
                    self.check("WATCHDOG_WITHDRAWAL_EXACT_OWNER" not in set(b.get("required_observations", [])),
                               f"{vid}: lifecycle branch fabricates withdrawal")
                    self.check("NO_WITHDRAWAL_CALL_PERFORMED" in set(b.get("required_observations", [])),
                               f"{vid}: lifecycle branch no withdrawal")
                    self.check(is_diagnostic_final(b.get("final_connected", {})), f"{vid}: lifecycle branch final")
                overlap = [b for b in branches if b.get("branch_id") == "CHECKPOINT_PUBLICATION_OVERLAP"][0]
                self.check(overlap.get("single_live_rule_failure") is True, f"{vid}: overlap failure flag")
                self.check(overlap.get("no_normalization") is True, f"{vid}: overlap normalization")

            if kind == "LATE_MODE_DIAGNOSTIC":
                self.check(v.get("optional_boundary_diagnostic") is True, f"{vid}: mode diagnostic not optional")
                self.check(v.get("primary_only_if_exercised") is True, f"{vid}: mode primary condition")
                self.check(v.get("expected_class") == "REFRESH_REFUSED_ACCOUNTED", f"{vid}: mode expected class")
                self.check(v.get("presentation_profile") == "VIEW-LATE-REFRESH-REFUSED", f"{vid}: mode presentation")
                self.check(v.get("diagnostic_presentation_profile") == "VIEW-LATE-BOUNDARY-NOT-EXERCISED",
                           f"{vid}: mode fallback presentation")
                self.check(is_refused_final(fc), f"{vid}: mode final connected")
                self.check(deep_get(v, "late_change", "kind") == "CONTROLLED_MASTER_MODE", f"{vid}: mode late-change kind")
                self.check(deep_get(v, "late_change", "actor") == "CONTROLLED_MASTER_MODE_WATCHDOG",
                           f"{vid}: mode late-change actor")
                self.check(deep_get(v, "late_change", "profile") in LATE_MODE_PROFILES,
                           f"{vid}: mode late-change profile")
                mt = v.get("mode_transition") or {}
                self.check(mt.get("optional_boundary_diagnostic") is True, f"{vid}: mode transition optional")
                self.check(mt.get("production_setter") is False, f"{vid}: mode transition setter")
                self.check(mt.get("actor") == "CONTROLLED_MASTER_MODE_WATCHDOG", f"{vid}: mode transition actor")
                self.check(mt.get("primary_only_if_exercised") is True, f"{vid}: mode transition condition")
                self.check("MODE_TRANSITION_OBSERVED" in req, f"{vid}: missing MODE_TRANSITION_OBSERVED")
                self.check(late_tokens.issubset(req), f"{vid}: mode temporal publication tokens")
                branches = v.get("branch_outcomes", [])
                self.check(len(branches) == 1, f"{vid}: mode branches")
                if branches:
                    b = branches[0]
                    self.check(b.get("branch_id") == "MODE_TRANSITION_NOT_EXPOSED", f"{vid}: mode branch ID")
                    self.check(b.get("expected_class") == "NOT_A_PASS_CLASS", f"{vid}: mode branch class")
                    self.check(b.get("diagnostic") == "LATE-MODE-TRANSITION-NOT-EXERCISED", f"{vid}: mode branch diagnostic")
                    self.check("MODE_TRANSITION_OBSERVED" not in set(b.get("required_observations", [])),
                               f"{vid}: mode branch claims transition")
                    self.check(is_diagnostic_final(b.get("final_connected", {})), f"{vid}: mode branch final")
                    self.check(b.get("condition_requires") == ["LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD"],
                               f"{vid}: mode branch conditions")

            if kind == "CONTROL_HELD":
                self.check(v.get("expected_class") == "REFRESH_SAME_ORIGINAL", f"{vid}: control class")
                self.check(v.get("presentation_profile") == "VIEW-LATE-REFRESH-PUBLISHED", f"{vid}: control presentation")
                self.check(v.get("publication_expectation") == "RETAINED_OR_REPLACEMENT_SINGLE_LIVE",
                           f"{vid}: control publication expectation")
                self.check(is_positive_final(fc), f"{vid}: control final connected")
                self.check(deep_get(v, "late_change", "kind") == "NONE", f"{vid}: control late change")
                self.check(isinstance(v.get("mode_required_observations"), dict), f"{vid}: control mode requirements")
                self.check(set(POSITIVE_CORE).issubset(req), f"{vid}: control positive core")
                self.check("LATE_SETUP_READ_ENTERED" in req and "LATE_SETUP_HELD" in req,
                           f"{vid}: control setup entry/hold")
                self.check(set(NO_ACTION).issubset(req), f"{vid}: control no-action")
                self.check(late_tokens.isdisjoint(req), f"{vid}: control carries late publication tokens")
                branches = v.get("branch_outcomes", [])
                self.check(len(branches) == 1, f"{vid}: control branch count")
                if branches:
                    b = branches[0]
                    self.check(b.get("branch_id") == "SETTLED_WHILE_SETUP_HELD", f"{vid}: control branch ID")
                    self.check(b.get("expected_class") == "NOT_A_PASS_CLASS", f"{vid}: control branch class")
                    self.check(b.get("diagnostic") == "LATE-SETUP-NOT-AWAITED", f"{vid}: control branch diagnostic")
                    self.check("NO_POSITIVE_LATE_CONTROL_CLAIM" in set(b.get("required_observations", [])),
                               f"{vid}: control branch positive claim")
                    self.check(b.get("condition_requires") == ["LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD"],
                               f"{vid}: control branch conditions")

            if kind == "CONTROL_BRANCHED":
                self.check(v.get("expected_class") == "REFRESH_SAME_ORIGINAL", f"{vid}: branched control class")
                self.check(v.get("presentation_profile") is None, f"{vid}: branched control top presentation")
                self.check(v.get("publication_expectation") == "RETAINED_OR_REPLACEMENT_SINGLE_LIVE",
                           f"{vid}: branched control publication")
                self.check(is_positive_final(fc), f"{vid}: branched control final connected")
                self.check(deep_get(v, "late_change", "kind") == "NONE", f"{vid}: branched control late change")
                self.check(set(POSITIVE_CORE).issubset(req), f"{vid}: branched control positive core")
                self.check(set(NO_ACTION).issubset(req), f"{vid}: branched control no-action")
                self.check(late_tokens.isdisjoint(req), f"{vid}: branched control carries late publication tokens")
                branches = v.get("branch_outcomes", [])
                self.check(len(branches) == 2, f"{vid}: branched control branch count")
                by_id = {b.get("branch_id"): b for b in branches}
                self.check(set(by_id) == {"SETUP_READ_NOT_ENTERED", "SETUP_READ_ENTERED"}, f"{vid}: branched control IDs")
                ne = by_id.get("SETUP_READ_NOT_ENTERED", {})
                en = by_id.get("SETUP_READ_ENTERED", {})
                self.check(ne.get("expected_class") == "REFRESH_SAME_ORIGINAL", f"{vid}: non-entry branch class")
                self.check(en.get("expected_class") == "REFRESH_SAME_ORIGINAL", f"{vid}: entered branch class")
                self.check(ne.get("release_profile") == "NOT_APPLICABLE_NO_SETUP_RELEASE", f"{vid}: non-entry release")
                self.check(en.get("release_profile") == "LR-SET-RELEASE-BOTH-NULL", f"{vid}: entered release")
                self.check(set(NON_ENTRY).issubset(set(ne.get("required_observations", []))), f"{vid}: non-entry required")
                self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(set(en.get("required_observations", []))),
                           f"{vid}: entered required")
                self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.isdisjoint(set(ne.get("required_observations", []))),
                           f"{vid}: non-entry required must not include entry tokens")
                self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(set(ne.get("forbidden_observations", []))),
                           f"{vid}: non-entry forbids entry tokens")
                self.check(set(NON_ENTRY).issubset(set(en.get("forbidden_observations", []))), f"{vid}: entered forbids non-entry")
                self.check(is_positive_final(ne.get("final_connected", {})), f"{vid}: non-entry final")
                self.check(is_positive_final(en.get("final_connected", {})), f"{vid}: entered final")
                self.check(ne.get("presentation_profile") == "VIEW-LATE-BOUNDARY-NOT-EXERCISED", f"{vid}: non-entry presentation")
                self.check(en.get("presentation_profile") == "VIEW-LATE-REFRESH-PUBLISHED", f"{vid}: entered presentation")
                self.check(v.get("branch_selector_rule") == "exactly one observed branch is selected; entered and observed non-entry are mutually exclusive",
                           f"{vid}: branch selector rule")

            # Alternates
            alternates = v.get("alternate_outcomes", [])
            if alternates:
                alternate_count += len(alternates)
                self.check(len(alternates) == 1, f"{vid}: more than one alternate")
                alt = alternates[0]
                self.check(alt.get("condition") == "LATE_SETUP_BOUNDARY_NOT_ENTERED", f"{vid}: alternate condition")
                self.check(alt.get("expected_class") == "REFRESH_SAME_ORIGINAL", f"{vid}: alternate class")
                self.check(alt.get("diagnostic") == "LATE-SETUP-BOUNDARY-NOT-EXERCISED", f"{vid}: alternate diagnostic")
                self.check(alt.get("presentation_profile") == "VIEW-LATE-BOUNDARY-NOT-EXERCISED", f"{vid}: alternate presentation")
                self.check(alt.get("publication_expectation") == "RETAINED_OR_REPLACEMENT_SINGLE_LIVE",
                           f"{vid}: alternate publication")
                self.check(is_positive_final(alt.get("final_connected", {})), f"{vid}: alternate final")
                alt_req = set(alt.get("required_observations", []))
                self.check(set(POSITIVE_CORE).issubset(alt_req), f"{vid}: alternate positive core")
                self.check(set(POSITIVE_OBLIGATIONS).issubset(alt_req), f"{vid}: alternate obligations")
                self.check(set(NON_ENTRY).issubset(alt_req), f"{vid}: alternate non-entry")
                self.check(set(NO_ACTION).issubset(alt_req), f"{vid}: alternate no-action")
                self.check("NO_LATE_BOUNDARY_COVERAGE" in alt_req, f"{vid}: alternate coverage claim")
                self.check(isinstance(alt.get("final_privacy_requirements"), list) and bool(alt.get("final_privacy_requirements")),
                           f"{vid}: alternate privacy")
                self.check(isinstance(alt.get("replaces_primary_observations"), list) and bool(alt.get("replaces_primary_observations")),
                           f"{vid}: alternate replacements")
                self.check(isinstance(alt.get("retained_primary_obligations"), list) and bool(alt.get("retained_primary_obligations")),
                           f"{vid}: alternate retained obligations")
                self.check(isinstance(alt.get("must_not_claim"), list), f"{vid}: alternate must-not-claim")
                self.check(v.get("alternate_presentation_profile") == "VIEW-LATE-BOUNDARY-NOT-EXERCISED",
                           f"{vid}: alternate top-level presentation")
                self.check(v.get("alternate_publication_expectation") == "RETAINED_OR_REPLACEMENT_SINGLE_LIVE",
                           f"{vid}: alternate top-level publication")
                self.check(is_positive_final(v.get("alternate_final_connected", {})),
                           f"{vid}: alternate top-level final")
                self.check(isinstance(v.get("alternate_replace_primary_observations"), list) and
                           bool(v.get("alternate_replace_primary_observations")), f"{vid}: alternate replace list")
                self.check(isinstance(v.get("alternate_retained_primary_obligations"), list) and
                           bool(v.get("alternate_retained_primary_obligations")), f"{vid}: alternate retained list")
                self.check({"APPLY-LATE-CHANGE-WITHOUT-ENTRY", "PERFORM-WATCHDOG-WITHDRAWAL-WITHOUT-ENTRY"}.issubset(
                    set(alt.get("forbidden_effects", []))), f"{vid}: alternate forbidden effects")
                self.check(set(alt.get("replaces_primary_observations", [])).isdisjoint(alt_req),
                           f"{vid}: alternate both requires and replaces a token")
                if kind == "LATE_RECORD":
                    self.check("LATE_CHANGE_APPLIED" in alt.get("must_not_claim", []), f"{vid}: alternate applies record change")
                    self.check("LATE_SETUP_READ_ENTERED" in alt.get("must_not_claim", []), f"{vid}: alternate claims entry")
                    if v.get("record_profile") == "LR-REC-LATE-READ-THROW":
                        self.check("MUTATION_READ_BACK_RECORDED" in alt.get("must_not_claim", []), f"{vid}: alternate throw readback")
                    else:
                        self.check("THROW_RECORDED" in alt.get("must_not_claim", []), f"{vid}: alternate throw token")
                if kind in {"LATE_LIFECYCLE", "LATE_LIFECYCLE_FOREIGN"}:
                    self.check("WATCHDOG_WITHDRAWAL_EXACT_OWNER" in alt.get("must_not_claim", []),
                               f"{vid}: alternate performs watchdog withdrawal")
                    self.check("CHECKPOINT_PUBLICATION_STATE_RECORDED" in alt.get("must_not_claim", []),
                               f"{vid}: alternate claims checkpoint")
            else:
                self.check(not v.get("alternate_outcomes"), f"{vid}: alternate without object")

            # Branch counting and generic branch checks
            branches = v.get("branch_outcomes", [])
            branch_count += len(branches)
            seen_branch_ids = set()
            for b in branches:
                bid = b.get("branch_id")
                self.check(bool(bid) and bid not in seen_branch_ids, f"{vid}: duplicate/missing branch ID")
                seen_branch_ids.add(bid)
                self.check(b.get("expected_class") in ALLOWED_BRANCH, f"{vid}: branch class {b.get('expected_class')!r}")
                self.check(b.get("diagnostic") in EXPECTED_DIAGNOSTICS or
                           (b.get("expected_class") == "REFRESH_SAME_ORIGINAL" and b.get("diagnostic") == "SETUP_READ_ENTERED"),
                           f"{vid}: branch diagnostic")
                self.check(b.get("presentation_profile") in ALLOWED_PRESENTATION, f"{vid}: branch presentation")
                self.check(isinstance(b.get("required_observations"), list), f"{vid}: branch required observations")
                self.check(b.get("expected_class") != "NOT_A_PASS_CLASS" or b.get("selected_outcome_scope") == "DIAGNOSTIC_ONLY",
                           f"{vid}: diagnostic branch scope")
                self.check(b.get("expected_class") != "NOT_A_PASS_CLASS" or b.get("no_primary_class_substitution") is True,
                           f"{vid}: diagnostic branch substitution")

        self.check(alternate_count == 6, "late conditional alternate count is not 6")
        self.check(branch_count == 10, "late conditional branch count is not 10")
        self.check(bound_diagnostics == EXPECTED_DIAGNOSTICS,
                   f"diagnostics not fully bound: missing {sorted(EXPECTED_DIAGNOSTICS - bound_diagnostics)}")
        self.check(not any(str(v.get("expected_class", "")).startswith("RETIRED_") for v in variants),
                   "late packet contains a retirement class")
        self.check(not any(v.get("kind") == "CONTROL_NOT_ENTERED" for v in variants),
                   "late packet retains the broken CONTROL_NOT_ENTERED kind")

        text = json.dumps(inv, ensure_ascii=False) + json.dumps(self.fixtures, ensure_ascii=False)
        self.check("NO_NEW_PUBLICATION" not in text, "ambiguous NO_NEW_PUBLICATION token remains")
        self.check('"final_connected_state":' not in text, "legacy final_connected_state field remains")

    # ------------------------------------------------------------------
    # Fixtures
    # ------------------------------------------------------------------
    def validate_fixtures(self) -> None:
        f = self.fixtures
        self.check(f.get("status") == "NOT RUN", "fixtures status is not NOT RUN")
        self.check(f.get("version") == "late-refresh-v3", "fixtures version is not late-refresh-v3")
        lr = f.get("late_refresh", {})
        self.check(lr.get("action") == "refreshOriginalStatus(): Unit", "refresh action")
        self.check(lr.get("action_meaning", "").find("immediate Unit return is not settlement") >= 0,
                   "refresh settlement meaning")
        self.check(lr.get("settlement_rule", "").find("UNVERIFIED-LATE-SETTLEMENT") >= 0, "settlement diagnostic")
        pre = lr.get("precondition", {})
        self.check(pre.get("earlier_core") == EARLIER_CORE, "fixture earlier core")
        self.check("genuinely resumed" in pre.get("state", ""), "fixture precondition state")
        cp = lr.get("late_checkpoint", {})
        self.check(cp.get("gate") == "G-LATE-SETUP", "fixture late checkpoint gate")
        self.check(cp.get("optional_read") == "readOriginalSetup", "fixture optional read")
        self.check(cp.get("optional") is True and cp.get("forced") is False, "fixture optional/forced")
        self.check(cp.get("entry_discipline") == "OBSERVE_ONLY_NEVER_FORCE", "fixture entry discipline")
        self.check(cp.get("nullable_not_a_gate") is True, "fixture nullable not a gate")
        self.check({p.get("id") for p in cp.get("release_profiles", [])} == LATE_RELEASE_PROFILES,
                   "fixture release profiles")
        self.check(cp.get("not_applicable_release_profile") == "NOT_APPLICABLE_NO_SETUP_RELEASE",
                   "fixture not-applicable release profile")
        cb = cp.get("branches", {})
        self.check(set(cb) == {"ENTERED", "NOT_ENTERED"}, "fixture checkpoint branches")
        self.check(set(NON_ENTRY).issubset(set(deep_get(cb, "NOT_ENTERED", "requires", default=[]))),
                   "fixture non-entry requires")
        self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(
            set(deep_get(cb, "NOT_ENTERED", "forbids", default=[]))), "fixture non-entry forbids")
        self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(
            set(deep_get(cb, "ENTERED", "requires", default=[]))), "fixture entered requires")

        records = lr.get("late_record_profiles", [])
        self.check({r.get("id") for r in records} == LATE_RECORD_PROFILES, "fixture record profiles")
        self.check(all(r.get("production_write") is False for r in records), "fixture record production write")
        self.check(all(r.get("allowed_expected") in ALLOWED_EXPECTED for r in records if r.get("id") != "LR-REC-UNCHANGED"),
                   "fixture record allowed expected")
        for r in records:
            if r.get("id") == "LR-REC-UNCHANGED":
                self.check(r.get("actor") == "NONE" and r.get("change") == "no record change", "fixture unchanged record actor/change")
                self.check(r.get("late_read_after_change_required") is False, "fixture unchanged after-change flag")
                self.check(r.get("read_back_required") is False and r.get("read_back_forbidden") is True, "fixture unchanged read-back flags")
                self.check(r.get("required_observations") == [], "fixture unchanged required observations")
                self.check(set(r.get("forbidden_observations", [])) == {"MUTATION_READ_BACK_RECORDED", "THROW_RECORDED", "LATE_RECORD_READ_AFTER_CHANGE"}, "fixture unchanged forbidden observations")
                self.check("allowed_expected" not in r, "fixture unchanged overloaded expected scalar")
                self.check(r.get("allowed_expected_by_kind") == {
                    "LATE_LIFECYCLE": "REFRESH_REFUSED_ACCOUNTED",
                    "LATE_LIFECYCLE_FOREIGN": "REFRESH_REFUSED_ACCOUNTED",
                    "LATE_MODE_DIAGNOSTIC": "REFRESH_REFUSED_ACCOUNTED",
                    "CONTROL_HELD": "REFRESH_SAME_ORIGINAL",
                    "CONTROL_BRANCHED": "REFRESH_SAME_ORIGINAL",
                }, "fixture unchanged expected class applicability")
                self.check(bool(r.get("expected_class_scope")) and bool(r.get("observation_scope")), "fixture unchanged explicit scopes")
            if r.get("id") == "LR-REC-LATE-READ-THROW":
                self.check(r.get("read_back_required") is False and r.get("read_back_forbidden") is True,
                           "fixture throw read-back flags")
                self.check("THROW_RECORDED" in r.get("required_observations", []), "fixture throw evidence")
                self.check("MUTATION_READ_BACK_RECORDED" in r.get("forbidden_observations", []),
                           "fixture throw read-back forbidden")
            elif r.get("id") in {"LR-REC-LATE-STOP", "LR-REC-LATE-FOREIGN-RUN"}:
                self.check(r.get("read_back_required") is True and r.get("read_back_forbidden") is False,
                           "fixture STOP/foreign read-back flags")
                self.check("MUTATION_READ_BACK_RECORDED" in r.get("required_observations", []),
                           "fixture STOP/foreign read-back evidence")
                self.check("THROW_RECORDED" in r.get("forbidden_observations", []),
                           "fixture STOP/foreign throw forbidden")
        not_adj = lr.get("late_record_not_adjudicated", [])
        self.check({n.get("id") for n in not_adj} == {"LR-REC-ABSENT", "LR-REC-UNRESOLVED"},
                   "fixture absent/unresolved adjudication")
        self.check(all(n.get("status") == "INDEPENDENT_JUSTIFICATION_NOT_SUPPLIED" for n in not_adj),
                   "fixture absent/unresolved status")
        joined_adj = " ".join(n.get("reason", "") for n in not_adj)
        self.check("unreadable record" in joined_adj and "descriptive" in joined_adj,
                   "fixture unreadable-record clarification")

        life = lr.get("late_lifecycle_profiles", [])
        self.check({p.get("id") for p in life} == LATE_LIFECYCLE_PROFILES, "fixture lifecycle profiles")
        self.check(all(p.get("not_refresh_close") is True for p in life), "fixture watchdog not refresh close")
        self.check(all(p.get("actor") in {"INDEPENDENT_LIFECYCLE_WATCHDOG", "NONE"} for p in life),
                   "fixture lifecycle actor")
        self.check(all(p.get("trigger") in {"SCRIPTED_INDEPENDENT_WITHDRAWAL", "NONE"} for p in life),
                   "fixture lifecycle trigger")
        self.check(all(p.get("production_mode_watchdog_trigger_claimed") is False for p in life),
                   "fixture production watchdog claim")
        for p in life:
            if p.get("id") != "LR-LIFE-NO-CHANGE":
                self.check(p.get("checkpoint_publication_state_primary_domain") == ["OLD_ONLY", "REFRESH_ONLY"],
                           f"fixture lifecycle primary domain {p.get('id')}")
                self.check(set(p.get("checkpoint_publication_state_full_domain", [])) == {"OLD_ONLY", "REFRESH_ONLY", "OVERLAP", "NONE"},
                           f"fixture lifecycle full domain {p.get('id')}")
                self.check(p.get("exact_owner_source") == "OBSERVED_LIVE_TOKEN_AT_CHECKPOINT",
                           f"fixture lifecycle owner source {p.get('id')}")
        no_change = [p for p in life if p.get("id") == "LR-LIFE-NO-CHANGE"][0]
        self.check(no_change.get("no_refresh_republish") != False, "fixture no-change republish")
        self.check(no_change.get("checkpoint_publication_state_primary_domain") == ["OLD_ONLY", "REFRESH_ONLY"], "fixture no-change checkpoint replacement domain")
        self.check(bool(no_change.get("checkpoint_publication_scope")), "fixture no-change checkpoint scope")
        self.check(no_change.get("publication_reuse_rule") == "RETAIN_OR_CONFIRMED_REPLACEMENT_SINGLE_LIVE",
                   "fixture no-change reuse rule")
        foreign = [p for p in life if p.get("id") == "LR-LIFE-WATCHDOG-WITHDRAW-UNIT-THEN-FOREIGN-PUBLISH"][0]
        self.check(foreign.get("foreign_publication") == "LIVE_FOREIGN", "fixture foreign publication")
        self.check(foreign.get("foreign_identity") == "CONTROLLED_FIXTURE_KNOWN_IDENTITY", "fixture foreign identity")
        self.check(foreign.get("foreign_coordinates_source") == "TEST_FIXTURE_CONSTRUCTION_NOT_PRODUCTION_GETTER",
                   "fixture foreign coordinates source")
        self.check(foreign.get("no_new_production_getter") is True, "fixture foreign getter")

        modes = lr.get("late_mode_profiles", [])
        self.check({p.get("id") for p in modes} == LATE_MODE_PROFILES, "fixture mode profiles")
        self.check(all(p.get("production_setter") is False for p in modes), "fixture mode setter")
        self.check(all(p.get("optional_boundary_diagnostic") is True for p in modes), "fixture mode optional")

        pub = lr.get("publication_rule", {})
        self.check(pub.get("no_resurrection") is True, "fixture no_resurrection")
        self.check(pub.get("no_publication_after_late_invalidation") is True, "fixture no publication after invalidation")
        self.check(pub.get("no_live_refresh_publication_at_final") is True, "fixture no live refresh publication")
        self.check(pub.get("watchdog_withdrawal_not_refresh_close") is True, "fixture watchdog close")
        self.check(pub.get("foreign_publication_retained") is True, "fixture foreign retained")
        self.check(pub.get("no_erase_observed_invalidity") is True, "fixture no erase invalidity")
        self.check(pub.get("no_erase_or_relabel_actual_publications") is True, "fixture no relabel publication")
        self.check("REFRESH_ONLY or OVERLAP" in pub.get("observation_rule", ""), "fixture refresh publication observation")
        self.check("refresh-attributable publication" in lr.get("late_publication_rule", ""), "fixture late publication rule")

        claim = lr.get("final_claim_rule", {})
        positive = " ".join(claim.get("positive_requires", []))
        for token in ["same original", "twelve coordinates", "isCurrent() == true", "operational Master", "exactly one live publication"]:
            self.check(token in positive, f"fixture final claim missing {token!r}")
        self.check("no positive" in claim.get("late_invalidation_effect", ""), "fixture late invalidation effect")
        self.check("no live refresh publication" in claim.get("late_invalidation_effect", ""),
                   "fixture final publication effect")
        self.check("TRUE_UNJUSTIFIED" in claim.get("final_state_observed", ""), "fixture actual connected failure")
        self.check(set(claim.get("required_observations", [])) == {"RECORD_READ", "BINDING_READ", "CURRENTNESS_TRUE", "MASTER_OPERATIONAL", "PUBLICATION_SINGLE_LIVE"},
                   "fixture final claim observations")

        vocab = lr.get("final_connected_state_vocabulary", {})
        self.check(vocab.get("actual_domain") == ACTUAL_CONNECTED, "fixture connected actual domain")
        self.check(vocab.get("policy_labels") == POLICY_CONNECTED, "fixture connected policy labels")
        self.check(vocab.get("mapping", {}).get("NO_FALSE_CONNECTION_CLAIM", {}).get("acceptable_actual") == ["FALSE"],
                   "fixture no-false mapping")
        self.check(vocab.get("mapping", {}).get("SAME_ORIGINAL_CONNECTED", {}).get("expected_actual") == "TRUE_JUSTIFIED",
                   "fixture same-original mapping")

        old = lr.get("old_owner_ledger", {})
        self.check("old_target" in old.get("domains", {}), "fixture old target domain")
        self.check(old.get("required_for_every_variant") is True, "fixture old ledger required")
        new = lr.get("new_owner_accounting", {})
        self.check(new.get("required_for_every_variant") is True, "fixture new ledger required")
        self.check("old_publication" in old.get("domains", {}), "fixture old publication domain")
        self.check("new_publication" in new.get("domains", {}), "fixture new publication domain")

        pres = lr.get("presentation_profiles", {})
        for name in ALLOWED_PRESENTATION:
            self.check(name in pres, f"fixture missing presentation {name}")
            joined = " ".join(pres[name].get("required", []))
            self.check("no private content/session/unlock/secret" in joined, f"fixture {name} privacy")
        self.check("exactly one live publication" in " ".join(pres["VIEW-LATE-REFRESH-PUBLISHED"]["required"]),
                   "fixture positive presentation single publication")
        self.check("no false connection claim" in " ".join(pres["VIEW-LATE-REFRESH-REFUSED"]["required"]),
                   "fixture refusal no false connection")

        forb = {x.get("id") for x in lr.get("forbidden_effects", [])}
        self.check(FORBIDDEN_IDS.issubset(forb), "fixture forbidden effects missing an ID")

        gates = {g.get("id") for g in lr.get("gates", [])}
        self.check({"G-LATE-SETUP", "G-LATE-CHANGE", "G-LATE-OBSERVATION", "G-REFRESH-SETTLED", "G-LATE-FINAL"}.issubset(gates),
                   "fixture gates missing")

        alt_rules = lr.get("conditional_alternate_rules", {})
        self.check("LATE_SETUP_BOUNDARY_NOT_ENTERED" in alt_rules, "fixture missing setup non-entry alternate")
        self.check("LATE_SETUP_BOUNDARY_ENTERED_WITHOUT_INVALIDATION" in alt_rules, "fixture missing entered control rule")
        self.check("LATE_CHECKPOINT_ORDER_NOT_OBSERVED" in alt_rules, "fixture missing order diagnostic")
        self.check("LATE_SETUP_NOT_AWAITED" in alt_rules, "fixture missing not-awaited diagnostic")
        self.check("LATE_LIFECYCLE_NO_LIVE_TOKEN" in alt_rules, "fixture missing no-live-token rule")
        self.check("LATE_LIFECYCLE_OVERLAP_FAILURE" in alt_rules, "fixture missing overlap rule")
        self.check("LATE_MODE_TRANSITION_NOT_EXERCISED" in alt_rules, "fixture missing mode not-exposed rule")
        alt_rule = alt_rules["LATE_SETUP_BOUNDARY_NOT_ENTERED"]
        self.check(alt_rule.get("expected_class") == "REFRESH_SAME_ORIGINAL", "fixture alternate class")
        self.check(alt_rule.get("presentation_profile") == "VIEW-LATE-BOUNDARY-NOT-EXERCISED",
                   "fixture alternate presentation")
        self.check(alt_rule.get("publication_expectation") == "RETAINED_OR_REPLACEMENT_SINGLE_LIVE",
                   "fixture alternate publication")
        self.check(is_positive_final(alt_rule.get("final_connected", {})), "fixture alternate final")
        self.check(set(POSITIVE_CORE + POSITIVE_OBLIGATIONS + NON_ENTRY + NO_ACTION).issubset(set(alt_rule.get("required_common_evidence", []))),
                   "fixture alternate common evidence")
        self.check(not set(NO_ACTION).issubset(set(alt_rule.get("must_not_claim", []))),
                   "fixture alternate must-not-claim includes no-action (contradiction)")
        self.check(set(alt_rule.get("must_not_claim", [])).isdisjoint(POSITIVE_CORE),
                   "fixture alternate must-not-claim positive core")
        entered_rule = alt_rules["LATE_SETUP_BOUNDARY_ENTERED_WITHOUT_INVALIDATION"]
        self.check(is_positive_final(entered_rule.get("final_connected", {})), "fixture entered control final")
        self.check({"LATE_SETUP_READ_ENTERED", "LATE_SETUP_HELD", "LATE_SETUP_RELEASE_RESULT_RECORDED", "NULLABLE_NOT_A_GATE"}.issubset(
            set(entered_rule.get("required_common_evidence", []))), "fixture entered control evidence")

        diags = set(lr.get("diagnostics", []))
        self.check(diags == EXPECTED_DIAGNOSTICS, "fixture diagnostics are not the expected set")
        self.check("not a pass class" in lr.get("diagnostic_binding_rule", "").lower(), "fixture diagnostic pass rule")

        foreign_fixture = lr.get("foreign_identity_fixture", {})
        self.check(foreign_fixture.get("identity_basis") == "CONTROLLED_FIXTURE_KNOWN_IDENTITY",
                   "fixture foreign identity fixture")
        self.check(foreign_fixture.get("no_new_production_getter") is True, "fixture foreign identity getter")
        self.check(foreign_fixture.get("residual_question") == "Q-LR-FOREIGN-CLIENT-IDENTITY",
                   "fixture foreign identity residual")

        scripted = lr.get("scripted_lifecycle_scope", {})
        self.check(scripted.get("scope") == "SCRIPTED_INDEPENDENT_WITHDRAWAL", "fixture scripted scope")
        self.check(scripted.get("production_mode_watchdog_trigger_claimed") is False, "fixture scripted trigger claim")
        self.check(scripted.get("residual_question") == "Q-LR-WATCHDOG-TRIGGER", "fixture scripted residual")

        refs = set(f.get("source_refs", {}))
        self.check(REQUIRED_SOURCE_REFS.issubset(refs), "fixture source refs missing")
        residual = {q.get("id") for q in f.get("residual_questions", [])}
        self.check(REQUIRED_RESIDUAL.issubset(residual), "fixture residual questions missing")
        self.check(len(residual) == 9, "fixture residual question count is not 9")

        surface = f.get("public_api_surface", [])
        self.check(set(surface) == EXPECTED_PUBLIC_SURFACE, "fixture public surface is not the v8 surface plus mode")
        self.check("mode" in surface, "fixture public surface missing mode")
        self.check("refreshOriginalStatus" in surface, "fixture public surface missing refreshOriginalStatus")
        self.check(not any(str(x).startswith(("set", "force", "inject", "mock", "test", "get")) for x in surface),
                   "fixture public surface contains a test/setter/getter method")
        self.check("Job" not in " ".join(surface), "fixture public surface invents a Job return")

    # ------------------------------------------------------------------
    # Lineage
    # ------------------------------------------------------------------
    def validate_lineage(self) -> None:
        lin = self.lineage
        self.check(lin.get("status") == "NOT RUN", "lineage status is not NOT RUN")
        self.check(lin.get("version") == "late-refresh-v3", "lineage version is not late-refresh-v3")
        parent = lin.get("parent", {})
        self.check(parent.get("packet") == "qa/pos/designs/foundation-existing-only-startup-review-addendum-v8",
                   "lineage parent packet")
        self.check(parent.get("status") == "FROZEN-ACCEPTED-DESIGN", "lineage parent status")
        self.check(parent.get("file_count") == 11, "lineage parent file count")
        pinv = parent.get("inventory", {})
        self.check(pinv.get("case_count") == 11 and pinv.get("variant_count") == 52
                   and pinv.get("conditional_alternates") == 8 and pinv.get("all_not_run") is True,
                   "lineage parent inventory")
        rejected = lin.get("rejected_predecessor", {})
        self.check(rejected.get("status") == "REJECTED-DESIGN-EVIDENCE-PRESERVED", "lineage rejected status")
        self.check(rejected.get("file_count") == 11, "lineage rejected file count")
        self.check(rejected.get("review_verdict") == "CHANGES REQUIRED", "lineage rejected verdict")
        basis = lin.get("correction_basis", {})
        self.check(set(basis.get("blocking", [])) == {f"B{i}" for i in range(1, 8)}, "lineage blocking basis")
        self.check(set(basis.get("bounded", [])) == {f"V{i}" for i in range(1, 12)}, "lineage bounded basis")
        new = lin.get("new_ids", {})
        self.check(new.get("prefix") == "E3LR-", "lineage new prefix")
        self.check(new.get("case_count") == 4 and new.get("variant_count") == 9, "lineage new counts")
        self.check(new.get("v8_id_collision") is False, "lineage v8 collision")
        self.check(new.get("primary_class_counts") == {"REFRESH_REFUSED_ACCOUNTED": 7, "REFRESH_SAME_ORIGINAL": 2},
                   "lineage primary counts")
        self.check(new.get("conditional_alternates") == 6, "lineage alternates")
        self.check(new.get("conditional_branch_outcomes") == 10, "lineage branches")
        additions = {a.get("id") for a in lin.get("additions", [])}
        self.check({
            "LATE-RECORD", "LATE-LIFECYCLE", "LATE-MODE-DIAGNOSTIC", "LATE-UNCHANGED-CONTROL",
            "OLD-TARGET-LEDGER", "FINAL-CLAIM-BOUNDARY", "OPTIONAL-SETUP-BRANCHES", "NO-NEW-SETTER",
        }.issubset(additions), "lineage additions missing an area")
        changes = " ".join(lin.get("changes_from_v1", []))
        for token in ["B1", "B2", "B3", "B4", "B5", "B6", "B7", "V1", "V2", "V3", "V4", "V5", "V6", "V7", "V8", "V9", "V10", "V11"]:
            self.check(token in changes, f"lineage changes missing {token}")
        not_changed = " ".join(lin.get("not_changed", []))
        self.check("v8 11 files" in not_changed, "lineage does not preserve v8 files")
        self.check("v8 11 cases / 52 variants / 8 conditional alternates" in not_changed,
                   "lineage does not preserve v8 inventory")
        self.check("v1 11 files" in not_changed, "lineage does not preserve v1 files")
        self.check(REQUIRED_RESIDUAL.issubset(set(lin.get("residual_questions", []))),
                   "lineage residual questions missing")
        self.check("NOT RUN" in lin.get("status_declaration", ""), "lineage status declaration")

    # ------------------------------------------------------------------
    # Text
    # ------------------------------------------------------------------
    def validate_cases_text(self) -> None:
        path = self.design / "cases-late-refresh.md"
        self.check(path.is_file(), "cases-late-refresh.md missing")
        if not path.is_file():
            return
        text = path.read_text(encoding="utf-8")
        for c in self.inventory.get("cases", []):
            self.check(c.get("case_id", "") in text, f"case {c.get('case_id')} missing from cases text")
            for v in c.get("variants", []):
                vid = v.get("variant_id", "")
                expected = v.get("expected_class", "")
                lines = [line for line in text.splitlines() if vid in line]
                self.check(bool(lines), f"{vid}: no cases-text line")
                self.check(any(expected in line for line in lines), f"{vid}: cases-text expected class mismatch")
        for token in ["4 cases / 9 variants", "10 conditional branch", "mutually exclusive", "THROW_RECORDED",
                      "NO_LATE_CHANGE_APPLIED", "NONE", "OVERLAP", "no publication after the late invalidation",
                      "VIEW-LATE-BOUNDARY-NOT-EXERCISED"]:
            self.check(token.lower() in text.lower(), f"cases text missing {token!r}")

    def validate_coverage_text(self) -> None:
        path = self.design / "coverage-late-refresh.md"
        self.check(path.is_file(), "coverage-late-refresh.md missing")
        if not path.is_file():
            return
        text = path.read_text(encoding="utf-8")
        for token in [f"B{i}" for i in range(1, 8)] + [f"V{i}" for i in range(1, 12)]:
            self.check(token in text, f"coverage missing {token}")
        for token in ["REFRESH_REFUSED_ACCOUNTED", "REFRESH_SAME_ORIGINAL", "OWNER-MASTER-AUTHORITY",
                      "OWNER-DEVICE-VERIFICATION", "SCRIPTED_INDEPENDENT_WITHDRAWAL",
                      "CONTROLLED_FIXTURE_KNOWN_IDENTITY", "Q-LR-WATCHDOG-TRIGGER",
                      "Q-LR-FOREIGN-CLIENT-IDENTITY", "NO_PUBLICATION_AFTER_LATE_INVALIDATION"]:
            self.check(token in text, f"coverage missing {token}")

    # ------------------------------------------------------------------
    # Artifacts
    # ------------------------------------------------------------------
    def validate_artifact_hashes(self) -> None:
        if self.skip_artifact_hashes:
            self.warn("artifact hashes: SKIPPED by --skip-artifact-hashes")
            return
        path = self.design / "artifact-sha256.txt"
        self.check(path.is_file(), "artifact-sha256.txt missing")
        if not path.is_file():
            return
        listed: dict[str, str] = {}
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line:
                continue
            parts = line.split()
            self.check(len(parts) == 2, f"bad artifact line: {line!r}")
            if len(parts) == 2:
                listed[parts[1]] = parts[0]
        self.check(len(listed) >= 8, "artifact manifest lists fewer than 8 files")
        for name, expected in listed.items():
            p = self.design / name
            self.check(p.is_file(), f"artifact listed but missing: {name}")
            if p.is_file():
                self.check(sha256_file(p) == expected, f"artifact hash mismatch: {name}")
        for required in REQUIRED_ARTIFACTS:
            self.check(required in listed, f"artifact manifest missing {required}")

    # ------------------------------------------------------------------
    # Run
    # ------------------------------------------------------------------
    def run(self) -> None:
        self.load()
        self.validate_v8()
        self.validate_v1()
        self.validate_v2()
        self.validate_requirements()
        self.validate_inventory()
        self.validate_fixtures()
        self.validate_lineage()
        self.validate_cases_text()
        self.validate_coverage_text()
        self.validate_artifact_hashes()

    def summary(self) -> str:
        lines = [
            "E3-002 late-refresh-v3 static validator",
            "layer: CONTROLLED-SHARED-COORDINATOR/JVM; application execution: NONE",
        ]
        if self.v8_checked:
            lines.append("v8 pins: 11 verified; v8 inventory 11 cases / 52 variants / 8 conditional alternates; all NOT RUN")
        else:
            lines.append("v8 pins: SKIPPED (no --v8-input); no pass claimed")
        if self.v1_checked:
            lines.append("rejected v1 pins: 11 verified; v1 review CHANGES REQUIRED preserved")
        else:
            lines.append("rejected v1 pins: SKIPPED (no --v1-input); no pass claimed")
        lines.append("rejected v2 pins: 11 verified; v2 review CHANGES REQUIRED preserved" if self.v2_checked else "rejected v2 pins: SKIPPED; no pass claimed")
        lines.append(f"requirement pins checked: {self.requirements_checked}/6")
        lines.append("late inventory: 4 cases / 9 variants; all NOT RUN")
        lines.append("primary classes: {'REFRESH_REFUSED_ACCOUNTED': 7, 'REFRESH_SAME_ORIGINAL': 2}")
        lines.append("conditional alternates: 6 (all LATE_SETUP_BOUNDARY_NOT_ENTERED positive non-entry controls)")
        lines.append("conditional branch outcomes: 10 (L2 NONE/OVERLAP, L3 not-exposed, L4V01 settled-while-held, L4V02 entered/non-entered)")
        lines.append("optional boundary diagnostics: 1 (late Master mode)")
        lines.append("late record profiles: STOP, FOREIGN_RUN, READ_THROW, UNCHANGED; throw has THROW_RECORDED and no read-back")
        lines.append("late lifecycle profiles: watchdog UNIT, watchdog THROW, foreign publication, unchanged; NONE/OVERLAP are diagnostics")
        lines.append("publication rule: no publication after late invalidation; earlier refresh publication accounted; none live at final")
        lines.append("required checks: earlier core, observed setup branches, fresh late read, no resurrection, no foreign withdrawal, exact old/new owner ledger, final connected/privacy")
        lines.append(f"checks passed: {self.checks}")
        if self.errors:
            lines.append(f"ERRORS={len(self.errors)}")
            for err in self.errors:
                lines.append(f"ERROR: {err}")
        else:
            lines.append("ERRORS=0")
        lines.append(f"WARNINGS={len(self.warnings)}")
        for warn in self.warnings:
            lines.append(f"WARNING: {warn}")
        lines.append("static result is design-data checking only; not contract acceptance, runtime evidence or native proof")
        return "\n".join(lines)


# ----------------------------------------------------------------------
# Disposable negative controls
# ----------------------------------------------------------------------
def recompute_artifact_manifest(design: Path) -> None:
    names = sorted(p.name for p in design.iterdir() if p.is_file() and p.name != "artifact-sha256.txt")
    lines = [f"{sha256_file(design / name)}  {name}" for name in names]
    (design / "artifact-sha256.txt").write_text("\n".join(lines) + "\n", encoding="utf-8")


def copy_packet(src: Path, dst: Path) -> None:
    dst.mkdir(parents=True, exist_ok=True)
    for p in src.iterdir():
        if p.is_file():
            shutil.copy2(p, dst / p.name)


def mutate_json(path: Path, fn: Callable[[Any], None]) -> None:
    data = load_json_strict(path)
    fn(data)
    path.write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")


def run_negative_controls(design: Path, v8_input: Path | None, v1_input: Path | None, requirements_root: Path | None, v2_input: Path | None = None) -> list[tuple[str, bool, str]]:
    results: list[tuple[str, bool, str]] = []
    base = Path(tempfile.mkdtemp(prefix="late-refresh-v3-controls-", dir="/tmp/opencode"))
    try:
        def run_design_control(name: str, target: str, fn: Callable[[Any], None]) -> None:
            work = base / name
            copy_packet(design, work)
            mutate_json(work / target, fn)
            recompute_artifact_manifest(work)
            validator = Validator(work, v8_input=v8_input, v1_input=v1_input, requirements_root=requirements_root, v2_input=v2_input)
            validator.run()
            rejected = bool(validator.errors)
            results.append((name, rejected, validator.errors[0] if validator.errors else "NOT REJECTED"))

        def inv_control(name: str, fn: Callable[[dict[str, Any]], None]) -> None:
            run_design_control(name, "inventory.json", fn)

        def fix_control(name: str, fn: Callable[[dict[str, Any]], None]) -> None:
            run_design_control(name, "fixtures.json", fn)

        def one(inv: dict[str, Any], vid: str) -> dict[str, Any]:
            return find_variant(inv, vid)

        def unchanged(f):
            return next(r for r in f["late_refresh"]["late_record_profiles"] if r["id"] == "LR-REC-UNCHANGED")
        fix_control("unchanged-after-change-flag", lambda f: unchanged(f).__setitem__("late_read_after_change_required", True))
        fix_control("unchanged-after-change-token", lambda f: unchanged(f)["required_observations"].append("LATE_RECORD_READ_AFTER_CHANGE"))
        fix_control("unchanged-missing-forbid", lambda f: unchanged(f)["forbidden_observations"].remove("THROW_RECORDED"))
        fix_control("unchanged-readback-flag", lambda f: unchanged(f).__setitem__("read_back_required", True))
        fix_control("unchanged-overloaded-class", lambda f: unchanged(f).__setitem__("allowed_expected", "REFRESH_SAME_ORIGINAL"))
        fix_control("unchanged-wrong-primary-class", lambda f: unchanged(f)["allowed_expected_by_kind"].__setitem__("LATE_LIFECYCLE", "REFRESH_SAME_ORIGINAL"))
        fix_control("unchanged-checkpoint-replacement-missing", lambda f: next(p for p in f["late_refresh"]["late_lifecycle_profiles"] if p["id"] == "LR-LIFE-NO-CHANGE").__setitem__("checkpoint_publication_state_primary_domain", ["OLD_ONLY"]))
        for original in all_variants(load_json_strict(design / "inventory.json")):
            if original.get("record_profile") != "LR-REC-UNCHANGED":
                continue
            vid = original["variant_id"]
            for token in ["MUTATION_READ_BACK_RECORDED", "THROW_RECORDED", "LATE_RECORD_READ_AFTER_CHANGE"]:
                inv_control(f"{vid}-fabricated-{token}", lambda inv, vid=vid, token=token: one(inv, vid)["required_observations"].append(token))
            inv_control(f"{vid}-missing-forbid", lambda inv, vid=vid: one(inv, vid)["forbidden_observations"].remove("THROW_RECORDED"))
        inv_control("unchanged-alternate-fabricated-readback", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["alternate_outcomes"][0]["required_observations"].append("MUTATION_READ_BACK_RECORDED"))
        inv_control("unchanged-alternate-missing-forbid", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["alternate_outcomes"][0]["forbidden_observations"].remove("THROW_RECORDED"))
        inv_control("unchanged-branch-fabricated-throw", lambda inv: one(inv, "E3LR-L4.V02-UNCHANGED-CONTROL-SETUP-NOT-ENTERED")["branch_outcomes"][0]["required_observations"].append("THROW_RECORDED"))
        inv_control("unchanged-branch-missing-forbid", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["branch_outcomes"][0]["forbidden_observations"].remove("MUTATION_READ_BACK_RECORDED"))
        inv_control("force-setup-read", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["late_checkpoint"].__setitem__("forced", True))
        inv_control("late-republish", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT").__setitem__("publication_expectation", "RETAINED_OR_REPLACEMENT_SINGLE_LIVE"))
        inv_control("missing-late-record-read", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP").__setitem__("required_observations", [x for x in one(inv, "E3LR-L1.V01-LATE-STOP")["required_observations"] if x != "LATE_RECORD_READ_AFTER_CHANGE"]))
        inv_control("alternate-claims-boundary", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["alternate_outcomes"][0]["required_observations"].append("LATE_CHANGE_APPLIED"))
        inv_control("control-missing-core", lambda inv: one(inv, "E3LR-L4.V01-UNCHANGED-CONTROL-SETUP-HELD").__setitem__("required_observations", [x for x in one(inv, "E3LR-L4.V01-UNCHANGED-CONTROL-SETUP-HELD")["required_observations"] if x != "CURRENTNESS_TRUE"]))
        inv_control("positive-on-withdrawn", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT").__setitem__("expected_class", "REFRESH_SAME_ORIGINAL"))
        inv_control("watchdog-attribution", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["watchdog_withdrawal"].__setitem__("actor", "REFRESH"))
        inv_control("absent-variant", lambda inv: one(inv, "E3LR-L1.V03-LATE-RECORD-READ-THROW").__setitem__("record_profile", "LR-REC-LATE-ABSENT"))
        inv_control("foreign-withdrawal", lambda inv: one(inv, "E3LR-L2.V03-LATE-FOREIGN-PUBLICATION")["foreign_publication_ledger"].__setitem__("refresh_must_not_withdraw", False))
        inv_control("foreign-replacement", lambda inv: one(inv, "E3LR-L2.V03-LATE-FOREIGN-PUBLICATION")["foreign_publication_ledger"].__setitem__("refresh_must_not_replace", False))
        inv_control("setup-nonentry-no-diagnostic", lambda inv: one(inv, "E3LR-L4.V02-UNCHANGED-CONTROL-SETUP-NOT-ENTERED")["branch_outcomes"].pop(0))
        inv_control("l1-watchdog-actor", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["late_change"].__setitem__("actor", "INDEPENDENT_LIFECYCLE_WATCHDOG"))
        inv_control("l2-record-actor", lambda inv: one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["late_change"].__setitem__("actor", "TEST_RECORD_MUTATION"))
        inv_control("l3-record-actor", lambda inv: one(inv, "E3LR-L3.V01-LATE-MODE-POLICY-HELD")["late_change"].__setitem__("actor", "TEST_RECORD_MUTATION"))
        inv_control("release-profile-mismatch", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP").__setitem__("late_setup_release_profile", "NOT_APPLICABLE_NO_SETUP_RELEASE"))
        inv_control("readback-flag-false-token-present", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["late_change"].__setitem__("read_back_required", False))
        inv_control("throw-readback-present", lambda inv: one(inv, "E3LR-L1.V03-LATE-RECORD-READ-THROW")["required_observations"].append("MUTATION_READ_BACK_RECORDED"))
        inv_control("stop-readback-missing", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP").__setitem__("required_observations", [x for x in one(inv, "E3LR-L1.V01-LATE-STOP")["required_observations"] if x != "MUTATION_READ_BACK_RECORDED"]))
        inv_control("l4-not-entered-plus-held", lambda inv: next(b for b in one(inv, "E3LR-L4.V02-UNCHANGED-CONTROL-SETUP-NOT-ENTERED")["branch_outcomes"] if b["branch_id"] == "SETUP_READ_NOT_ENTERED")["required_observations"].append("LATE_SETUP_HELD"))
        inv_control("l4-not-entered-with-release", lambda inv: next(b for b in one(inv, "E3LR-L4.V02-UNCHANGED-CONTROL-SETUP-NOT-ENTERED")["branch_outcomes"] if b["branch_id"] == "SETUP_READ_NOT_ENTERED")["required_observations"].append("LATE_SETUP_RELEASE_RESULT_RECORDED"))
        inv_control("l4-entered-without-release", lambda inv: next(b for b in one(inv, "E3LR-L4.V02-UNCHANGED-CONTROL-SETUP-NOT-ENTERED")["branch_outcomes"] if b["branch_id"] == "SETUP_READ_ENTERED")["required_observations"].remove("LATE_SETUP_RELEASE_RESULT_RECORDED"))
        inv_control("foreign-coordinates-not-different", lambda inv: one(inv, "E3LR-L2.V03-LATE-FOREIGN-PUBLICATION")["foreign_publication_ledger"].__setitem__("foreign_coordinates_must_differ", False))
        inv_control("no-live-token-with-withdrawal", lambda inv: next(b for b in one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["branch_outcomes"] if b["branch_id"] == "NO_LIVE_PUBLICATION_TOKEN")["required_observations"].append("WATCHDOG_WITHDRAWAL_EXACT_OWNER"))
        inv_control("overlap-as-pass", lambda inv: next(b for b in one(inv, "E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT")["branch_outcomes"] if b["branch_id"] == "CHECKPOINT_PUBLICATION_OVERLAP").__setitem__("expected_class", "REFRESH_SAME_ORIGINAL"))
        inv_control("alternate-inherits-refused", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["alternate_outcomes"][0].__setitem__("presentation_profile", "VIEW-LATE-REFRESH-REFUSED"))
        inv_control("alternate-missing-no-action", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["alternate_outcomes"][0].__setitem__("required_observations", [x for x in one(inv, "E3LR-L1.V01-LATE-STOP")["alternate_outcomes"][0]["required_observations"] if x != "NO_LATE_CHANGE_APPLIED"]))
        inv_control("alternate-applies-change", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["alternate_outcomes"][0]["required_observations"].append("LATE_CHANGE_APPLIED"))
        inv_control("final-state-label-as-observation", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP")["final_connected"].__setitem__("actual_domain", ["FALSE", "NO_FALSE_CONNECTION_CLAIM"]))
        inv_control("temporal-token-removed", lambda inv: one(inv, "E3LR-L1.V01-LATE-STOP").__setitem__("required_observations", [x for x in one(inv, "E3LR-L1.V01-LATE-STOP")["required_observations"] if x != "NO_PUBLICATION_AFTER_LATE_INVALIDATION"]))
        inv_control("l3-not-exposed-claims-mode", lambda inv: next(b for b in one(inv, "E3LR-L3.V01-LATE-MODE-POLICY-HELD")["branch_outcomes"] if b["branch_id"] == "MODE_TRANSITION_NOT_EXPOSED")["required_observations"].append("MODE_TRANSITION_OBSERVED"))
        inv_control("l4v01-not-awaited-claims-positive", lambda inv: next(b for b in one(inv, "E3LR-L4.V01-UNCHANGED-CONTROL-SETUP-HELD")["branch_outcomes"] if b["branch_id"] == "SETTLED_WHILE_SETUP_HELD").__setitem__("expected_class", "REFRESH_SAME_ORIGINAL"))

        def unbound_diag(inv):
            for v in all_variants(inv):
                v["diagnostic_binding"] = [d for d in v.get("diagnostic_binding", []) if d.get("diagnostic") != "UNVERIFIED-LATE-ATTRIBUTION"]
        inv_control("diagnostic-unbound", unbound_diag)

        fix_control("new-setter", lambda f: f["public_api_surface"].append("setMasterMode"))

        # The checkpoint-invalid-state control mutates fixtures, not inventory.
        work = base / "checkpoint-invalid-state"
        copy_packet(design, work)
        def bad_checkpoint(f):
            next(p for p in f["late_refresh"]["late_lifecycle_profiles"] if p["id"] == "LR-LIFE-WATCHDOG-WITHDRAW-UNIT")["checkpoint_publication_state_full_domain"].append("INVALID_STATE")
        mutate_json(work / "fixtures.json", bad_checkpoint)
        recompute_artifact_manifest(work)
        validator = Validator(work, v8_input=v8_input, v1_input=v1_input, requirements_root=requirements_root, v2_input=v2_input)
        validator.run()
        results.append(("checkpoint-invalid-state", bool(validator.errors), validator.errors[0] if validator.errors else "NOT REJECTED"))

        if v8_input is not None:
            v8_copy = base / "v8-copy"
            v8_copy.mkdir()
            for p in v8_input.iterdir():
                if p.is_file():
                    shutil.copy2(p, v8_copy / p.name)
            readme = v8_copy / "README.md"
            data = bytearray(readme.read_bytes())
            if data:
                data[0] = (data[0] + 1) % 256
            readme.write_bytes(bytes(data))
            validator = Validator(design, v8_input=v8_copy, v1_input=v1_input, requirements_root=requirements_root, v2_input=v2_input)
            validator.run()
            results.append(("v8-hash", bool(validator.errors), validator.errors[0] if validator.errors else "NOT REJECTED"))

        if v1_input is not None:
            v1_copy = base / "v1-copy"
            v1_copy.mkdir()
            for p in v1_input.iterdir():
                if p.is_file():
                    shutil.copy2(p, v1_copy / p.name)
            readme = v1_copy / "README.md"
            data = bytearray(readme.read_bytes())
            if data:
                data[0] = (data[0] + 1) % 256
            readme.write_bytes(bytes(data))
            validator = Validator(design, v8_input=v8_input, v1_input=v1_copy, requirements_root=requirements_root, v2_input=v2_input)
            validator.run()
            results.append(("v1-hash", bool(validator.errors), validator.errors[0] if validator.errors else "NOT REJECTED"))

        if requirements_root is not None:
            req_root = base / "requirements-copy"
            for rel in [
                "docs/pos/original-handoff/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md",
                "docs/pos/original-handoff/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md",
                "docs/pos/original-handoff/POS_TEST_AND_QUALITY_PLAN.md",
                "docs/pos/original-handoff/POS_ACCEPTANCE_SCENARIOS.md",
                "qa/pos/requirements/OWNER-MASTER-AUTHORITY.md",
                "qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md",
            ]:
                src = requirements_root / rel
                dst = req_root / rel
                if src.is_file():
                    dst.parent.mkdir(parents=True, exist_ok=True)
                    shutil.copy2(src, dst)
            target = req_root / "qa/pos/requirements/OWNER-MASTER-AUTHORITY.md"
            if target.is_file():
                data = bytearray(target.read_bytes())
                if data:
                    data[0] = (data[0] + 1) % 256
                target.write_bytes(bytes(data))
                validator = Validator(design, v8_input=v8_input, v1_input=v1_input, requirements_root=req_root, v2_input=v2_input)
                validator.run()
                results.append(("requirements-hash", bool(validator.errors), validator.errors[0] if validator.errors else "NOT REJECTED"))
    finally:
        shutil.rmtree(base, ignore_errors=True)
    return results


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--design", type=Path, default=Path(__file__).resolve().parent,
                        help="late-refresh-v3 design directory")
    parser.add_argument("--repo", type=Path, default=Path.cwd(),
                        help="repository root for requirement pins")
    parser.add_argument("--v8-input", type=Path, default=None, help="accepted v8 design directory snapshot")
    parser.add_argument("--v2-input", type=Path, default=None, help="rejected v2 proposal snapshot")
    parser.add_argument("--v1-input", type=Path, default=None, help="rejected v1 proposal snapshot")
    parser.add_argument("--requirements-root", type=Path, default=None,
                        help="root containing docs/pos/original-handoff and qa/pos/requirements")
    parser.add_argument("--negative-controls", action="store_true",
                        help="run disposable-copy negative controls")
    parser.add_argument("--skip-artifact-hashes", action="store_true",
                        help="skip artifact-sha256.txt checks during authoring")
    args = parser.parse_args()

    design = args.design.resolve()
    v8_input = args.v8_input.resolve() if args.v8_input else None
    v1_input = args.v1_input.resolve() if args.v1_input else None
    v2_input = args.v2_input.resolve() if args.v2_input else None
    requirements_root = args.requirements_root.resolve() if args.requirements_root else args.repo.resolve()
    validator = Validator(design, v8_input=v8_input, v1_input=v1_input, requirements_root=requirements_root,
                          skip_artifact_hashes=args.skip_artifact_hashes, v2_input=v2_input)
    validator.run()
    print(validator.summary())
    exit_code = 0 if not validator.errors else 1

    if args.negative_controls:
        print("NEGATIVE CONTROLS (disposable copies; recomputed manifests)")
        results = run_negative_controls(design, v8_input, v1_input, requirements_root, v2_input)
        rejected = sum(1 for _, ok, _ in results if ok)
        print(f"negative controls: {rejected}/{len(results)} rejected")
        for name, ok, first in results:
            print(f"  {name}: {'REJECTED' if ok else 'ACCEPTED'} — {first}")
        if rejected != len(results):
            exit_code = 1

    return exit_code


if __name__ == "__main__":
    sys.exit(main())
