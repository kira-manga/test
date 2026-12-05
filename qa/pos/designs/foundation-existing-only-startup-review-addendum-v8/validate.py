#!/usr/bin/env python3
"""Static validator for E3-002 review-addendum-v8.

No application code is imported, built or executed. The only subprocesses are Git
object reads for the assigned predecessor design files. All checks are over design
artifacts and their recorded pins.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import subprocess
import sys
from collections import Counter
from pathlib import Path

REQUIRED_ARTIFACTS = [
    "README.md",
    "corrections-v8.md",
    "cases-addendum.md",
    "coverage-addendum.md",
    "fixtures.json",
    "inventory.json",
    "predecessor-pins.json",
    "validate.py",
    "static-result.txt",
    "artifact-sha256.txt",
    "reviewed-corrections.json",
]

EXPECTED_CASE_IDS = [
    "E3RA-R1", "E3RA-R2", "E3RA-R3", "E3RA-R4", "E3RA-R5",
    "E3RA-B1", "E3RA-B2",
    "E3RA-P1", "E3RA-P2", "E3RA-P3", "E3RA-P4",
]
EXPECTED_FAMILY_COUNTS = {"REFRESH": 5, "THROWN_OPEN": 2, "PROVISIONER": 4}
EXPECTED_CLASS_COUNTS = {
    "REFRESH_SAME_ORIGINAL": 6,
    "REFRESH_REFUSED_ACCOUNTED": 28,
    "REFRESH_REFUSED_RETIRED": 1,
    "RETIRED_CLOSED": 5,
    "RETIRED_UNRESOLVED": 12,
}
EXPECTED_CASE_VARIANTS = {
    "E3RA-R1": 5, "E3RA-R2": 15, "E3RA-R3": 10, "E3RA-R4": 4, "E3RA-R5": 3,
    "E3RA-B1": 3, "E3RA-B2": 3,
    "E3RA-P1": 1, "E3RA-P2": 2, "E3RA-P3": 3, "E3RA-P4": 3,
}
COORDINATES = [
    "allocation", "organization", "company", "branch", "installation",
    "assignment", "device", "storage_instance", "storage_key", "pepper_key",
    "target_signing_key", "first_actor",
]
REFRESH_MODES = {
    None,
    "ACTUAL_REUSE_OR_CLOSE_REOPEN",
    "ACTUAL_SAFE_OR_CLOSE_THEN_REFUSED",
    "REUSE_CURRENT_PUBLICATION",
    "CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL",
    "SAFE_REFUSAL_BEFORE_CLOSE",
    "CLOSE_THEN_REFUSED",
}
RETIREMENT_PROFILES = {
    "RET-NONE", "RET-AFTER-FAILURE", "RET-DURING-MASTER-OPEN",
    "RET-DURING-CLIENT-OPEN", "RET-DURING-REFRESH", "RET-PENDING", "RET-CLOSED",
    "RET-PROVISIONER", "RET-PROVISIONER-LATE",
}
DENIAL_COVERAGE = {"NOT_APPLICABLE", "BOTH_CONFIRMED", "ONE_THREW"}
CLOSE_EXPECTATION = {"NOT_APPLICABLE", "ACTUAL_ACCOUNTED", "ALL_CONFIRMED", "UNRESOLVED"}
CLOSE_DIAGNOSTIC = {"NOT_APPLICABLE", "OPTIONAL_DIAGNOSTIC", "REQUIRED_CORE"}
PROVISIONER_SCOPES = {"NOT_APPLICABLE", "SEPARATE_HOLDER_ONE_OWNER_REGRESSION"}
PUBLICATION_EXPECTATIONS = {
    "NOT_APPLICABLE",
    "RETAINED_OR_REPLACEMENT_SINGLE_LIVE",
    "NO_CHANGE_OR_ACCOUNTED_REFUSAL",
    "NO_PUBLICATION_AFTER_RETIREMENT",
    "NO_PUBLICATION_CHANGE",
}
CURRENTNESS_EXPECTATIONS = {None, "TRUE", "FALSE", "THROW"}
OBSERVATION_TOKENS = {'OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED_RECORDED','PROVISIONER_CLOSE_OUTCOME_RECORDED','PROVISIONER_CLOSE_HELD_OBSERVED','BINDING_REFUSAL_REASON_RECORDED','BINDING_READ_THROW_RECORDED','ORIGINAL_COMPANY_HEAD_ACTION_RECORDED'} | {'CUSTODY_INDETERMINATE_OBSERVED','PROVISIONER_DRAIN_OBSERVED'} | {'MASTER_OPEN', 'NO_REFRESH_CLOSE', 'REFRESH_REFUSED_OBSERVED', 'POST_RETIREMENT_REFUSAL_OBSERVED', 'NO_REFRESH_PUBLICATION', 'NO_SECOND_PUBLICATION', 'LIFECYCLE_STAYS_CLOSED', 'UNRESOLVED_REASON_RECORDED', 'COMPANY_AUTHORITY_INSPECTION_RECORDED', 'RETIREMENT_DEFERRED_OBSERVED', 'PROVISIONER_DENIAL_ISSUANCE_UNIT', 'MASTER_CLOSE_THROW', 'PROVISIONER_OPENED_CAPTURED', 'RETIREMENT_DEFERRED_NORMAL', 'CLIENT_CONNECT', 'TRANSFER_ACCOUNTING_RECORDED', 'PROVISIONER_EXACT_OWNER_ACCOUNTED', 'PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT', 'ISSUANCE_PROBE_STATUS_RECORDED', 'CLIENT_HANDLE_ACCOUNTED', 'RECORD_READ', 'NO_SECOND_ACQUISITION', 'CLIENT_OPEN_THROW_OBSERVED', 'MASTER_CLOSE_TRUE', 'PROVISIONER_INSPECTION_ENROLLED', 'NO_POSITIVE_CONNECTED_CLAIM', 'TARGET_OPEN', 'PROVISIONER_CLOSE_UNIT', 'SECOND_REFRESH_REFUSED_OR_COALESCED', 'NO_NEW_PUBLICATION', 'PUBLICATION_SINGLE_LIVE', 'SECOND_REFRESH_ACTION_OBSERVED', 'CURRENTNESS_TRUE', 'NO_MASTER_OR_CLIENT_HANDLE', 'PROVISIONER_CLOSE_ENTERED', 'PROVISIONER_DENIAL_HEAD_THROW', 'BINDING_READ', 'SETUP_READ', 'REFRESH_SETTLEMENT_OBSERVED', 'MASTER_CLOSE_ENTERED', 'MASTER_OPEN_THROW_OBSERVED', 'PROVISIONER_DENIAL_ISSUANCE_THROW', 'MASTER_DISPOSITION_RECORDED', 'REFRESH_ACTION_OBSERVED', 'NATIVE_CUSTODY_LEDGER_RECORDED', 'CLIENT_CLOSE_OUTCOME_RECORDED', 'NO_REFRESH_ACQUISITION', 'ALL_CURRENT_OWNER_CONFIRMATIONS', 'ACTUAL_TARGET_CLOSE_RECORDED', 'CURRENTNESS_OBSERVED', 'TARGET_DISPOSITION_RECORDED', 'CLIENT_CUSTODY_UNKNOWN_RECORDED', 'OLD_OWNER_LEDGER_RECORDED', 'PROVISIONER_CLOSE_THROW', 'NATIVE_BOUNDARY_OUTCOME_RECORDED', 'ACTUAL_REFRESH_MODE_RECORDED', 'PROVISIONER_DENIAL_HEAD_UNIT'} | {'NATIVE_CUSTODY_LEDGER_RECORDED', 'CLIENT_OPEN_THROW_OBSERVED', 'MASTER_CLOSE_TRUE', 'NO_MASTER_OR_CLIENT_HANDLE', 'SETUP_READ', 'RETIREMENT_DEFERRED_NORMAL', 'RECORD_READ', 'MASTER_CLOSE_THROW', 'PROVISIONER_CLOSE_UNIT', 'LOCK_PRESENTATION_OBSERVED', 'ACTUAL_TARGET_CLOSE_RECORDED', 'PUBLICATION_SINGLE_LIVE', 'TRANSFER_ACCOUNTING_RECORDED', 'PROVISIONER_CLOSE_THROW', 'PROVISIONER_OPENED_CAPTURED', 'ISSUANCE_PROBE_STATUS_RECORDED', 'ALL_CURRENT_OWNER_CONFIRMATIONS', 'NO_POSITIVE_CONNECTED_CLAIM', 'UNRESOLVED_REASON_RECORDED', 'PROVISIONER_DENIAL_ISSUANCE_UNIT', 'PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT', 'CLIENT_CUSTODY_UNKNOWN_RECORDED', 'PROVISIONER_EXACT_OWNER_ACCOUNTED', 'PROVISIONER_DENIAL_HEAD_THROW', 'CLIENT_HANDLE_ACCOUNTED', 'MASTER_CLOSE_ENTERED', 'CLIENT_CLOSE_OUTCOME_RECORDED', 'POST_RETIREMENT_REFUSAL_OBSERVED', 'PROVISIONER_DENIAL_HEAD_UNIT', 'PROVISIONER_CLOSE_ENTERED', 'RETIREMENT_DEFERRED_OBSERVED', 'NO_NEW_PUBLICATION', 'PROVISIONER_DENIAL_ISSUANCE_THROW', 'TARGET_DISPOSITION_RECORDED', 'MASTER_OPEN_THROW_OBSERVED', 'REFRESH_SETTLEMENT_OBSERVED'} | {
    "RECORD_READ", "BINDING_READ", "CURRENTNESS_OBSERVED", "CURRENTNESS_TRUE",
    "CURRENTNESS_FALSE", "SETUP_READ", "TARGET_OPEN", "TARGET_OPEN_MATCHING",
    "MASTER_OPEN", "MASTER_OPERATIONAL", "CLIENT_CONNECT", "CLIENT_CONNECT_NONNULL",
    "OLD_CLIENT_CLOSE_UNIT", "OLD_MASTER_CLOSE_TRUE", "OLD_PUBLICATION_WITHDRAWN_UNIT", "PUBLICATION_SINGLE_LIVE",
    "CLIENT_CLOSE_UNIT", "PROVISIONER_DENIAL", "PROVISIONER_CLOSE_UNIT",
    "PROVISIONER_INSPECTION_ENROLLED", "COMPANY_AUTHORITY_INSPECTION_RECORDED", "PROVISIONER_OPENED_CAPTURED",
}
ADMISSION_PROFILES = {"NOT_APPLICABLE", "UI-EXPLICIT-RESUME", "UI-RETIRING-REFUSAL", "UI-RETIRED-REFUSAL"}
ADMISSION_OBSERVATIONS = {
    "AUTOMATIC_PRESENTATION_LOCKED", "EXPLICIT_RESUME_OBSERVED",
    "INSPECT_ORIGINAL_COMPANY_OBSERVED", "RESUME_REFUSED_OR_LOCKED",
    "INSPECT_ORIGINAL_COMPANY_REFUSED", "NO_AUTHORITY_FROM_PRESENTATION",
}
PROVISIONER_INSPECTION = {"NOT_APPLICABLE", "PROV-ENROLLED", "OPTIONAL_DIAGNOSTIC"}
HOLDER_BINDING_STATUS = {"NOT_APPLICABLE", "REQUIRED_POSITIVE", "OPENED_REQUIRED"}
BLOCKED_STATUS = {"NOT_APPLICABLE", "UNVERIFIED-PROVISIONER-BOUNDARY"}
GATE_IDS = {"G-CUSTODY-INDETERMINATE","G-PROVISIONER-DRAIN","G-REFRESH-REFUSAL-OBSERVATION",
    "G-REFRESH-BINDING", "G-REFRESH-SETTLED", "G-CLOSE-OWNER",
    "G-MASTER-OPEN", "G-CLIENT-CONNECT", "G-PROVISIONER-CLOSE", "G-PROVISIONER-OPEN", "G-RETIREMENT-OBSERVATION",
}
SPECIAL_NATIVE = {
    "NAT-POSITIVE", "NAT-HELD-BINDING", "NAT-HELD-CONNECT", "NAT-HELD-CONNECT-RETIRE",
    "B-NAT-MASTER-THROW-IMMEDIATE", "B-NAT-MASTER-THROW-HELD-RETIRE",
    "B-NAT-MASTER-THROW-OPTIONAL-TARGET-UNIT",
    "B-NAT-CLIENT-THROW-IMMEDIATE", "B-NAT-CLIENT-THROW-HELD-RETIRE",
    "B-NAT-CLIENT-THROW-MASTER-CLOSE-THROW",
    "P-NAT-NORMAL", "P-NAT-DENY-ISSUANCE-THROW", "P-NAT-DENY-HEAD-ISSUANCE-THROW",
    "P-NAT-CLOSE-HELD-UNIT", "P-NAT-CLOSE-THROW", "P-NAT-CLOSE-HELD-THROW",
    "P-NAT-LATE-NORMAL", "P-NAT-LATE-DENY-THROW", "P-NAT-LATE-CLOSE-THROW",
}
SETUP_IDS = {
    "SET-PRESENT-PRESENT", "SET-DEF-NULL-RECEIPT-PRESENT",
    "SET-DEF-PRESENT-RECEIPT-NULL", "SET-BOTH-NULL",
    "SET-TRANSITION-TO-BOTH-NULL", "R-NAT-SETUP-THROW",
}

# v8: the combined owner-close-or-withdrawal machinery is withdrawn. Its tokens are not
# accepted anywhere in active design data. New evidence tokens are test metadata only.
OBSERVATION_TOKENS -= {
    "OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED_RECORDED",
    "PROVISIONER_CLOSE_OUTCOME_RECORDED",
    "PROVISIONER_CLOSE_HELD_OBSERVED",
    "CLIENT_CLOSE_OUTCOME_RECORDED",
}
OBSERVATION_TOKENS |= {
    "PUBLICATION_NOT_APPLICABLE_RECORDED",
    "BOUNDARY_NOT_ENTERED_OBSERVED",
    "SETUP_BOUNDARY_NOT_ENTERED_OBSERVED",
}

WITHDRAWN_VARIANTS = {
    "E3RA-R4.V04-RETIRE-DURING-REFRESH",
    "E3RA-R5.V02-REFRESH-DURING-RETIREMENT",
    "E3RA-P1.V01-BOTH-DENIALS-CONFIRMED-CLOSE-UNIT",
    "E3RA-P3.V01-PROVISIONER-CLOSE-PENDING-UNIT",
    "E3RA-P4.V01-LATE-PROVISIONER-CONFIRMED",
}

# The only surviving conditional outcomes: eight positive R3 boundary/setup non-entry
# alternates. variant_id -> (condition, diagnostic, non-entry observation token).
SURVIVING_ALTERNATES = {
    "E3RA-R3.V01-TARGET-UNRESOLVED": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V02-TARGET-THROW": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V03-MASTER-UNRESOLVED": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V04-MASTER-THROW": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V05-MASTER-NONOPERATIONAL": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V07-CLIENT-NULL": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V08-CLIENT-THROW": ("BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE", "BOUNDARY-NOT-EXERCISED", "BOUNDARY_NOT_ENTERED_OBSERVED"),
    "E3RA-R3.V09-SETUP-THROW": ("OPTIONAL_SETUP_BOUNDARY_NOT_ENTERED", "SETUP-READ-NOT-EXERCISED", "SETUP_BOUNDARY_NOT_ENTERED_OBSERVED"),
}

V7_PARENT_PIN_DIGEST = "f6e4dc12394e78cf2d37ea4dabac12a34a7d7b82a1ecc5a95ca223141c338cb2"
EXPECTED_UNRESOLVED_REASONS = {
    "TARGET_CUSTODY_UNKNOWN", "CLIENT_CUSTODY_UNKNOWN", "INGRESS_DENIAL_UNVERIFIED",
    "TARGET_TRANSFER_UNKNOWN", "PROVISIONER_CLOSE_UNCONFIRMED",
}


def validate_v4_contract(validator, fixtures, inventory, corrections):
    """Requirements/public-contract checks added for independent review F1-F11."""
    check = validator.check
    expected_v2_pin_digest = 'bf126bc6d7edbf91f07312e9093f4592a48f4845c6f8e4bda26f495d9fbec9c9'
    expected_v3_pin_digest = 'ce6c3e66acc0d39c23c6d40489de8cecd266e92f23c4576eb1a5377703766a87'
    digest = lambda value: hashlib.sha256(json.dumps(value, sort_keys=True, separators=(",", ":")).encode()).hexdigest()
    check(digest(corrections.get("parent_file_pins", {})) == expected_v2_pin_digest, "v2 parent exact pin map differs")
    check(digest(corrections.get("reviewed_v3_parent_file_pins", {})) == expected_v3_pin_digest, "reviewed v3 exact pin map differs")
    check(set(fixtures.get("public_api_surface", [])) == {'close', 'materialAtOpen', 'openProvisioner', 'connectClient', 'readOriginalNativeBinding', 'denyNewIssuance', 'isCurrent', 'refreshOriginalStatus', 'LocalProvisionerOpenResult', 'LocalCompanyAuthorityResult', 'coordinates', 'withdrawClient', 'LocalProvisionerInspection', 'LocalMasterLifecycleMode', 'quiesceAndClose', 'readOriginalSetup', 'inspectOriginalCompany', 'companyAuthority', 'openMaster', 'reopenRetainedMaster', 'publishClient', 'requestRetirement', 'denyNewWork', 'openTarget', 'inspect', 'resumePresentation', 'inspectCompanyAuthority', 'readOriginalCompanyAndHeadAction', 'denyHeadIssuance', 'lockPresentation'}, "public API set differs from assigned declarations")
    check(len(fixtures.get("public_api_surface", [])) == len({'close', 'materialAtOpen', 'openProvisioner', 'connectClient', 'readOriginalNativeBinding', 'denyNewIssuance', 'isCurrent', 'refreshOriginalStatus', 'LocalProvisionerOpenResult', 'LocalCompanyAuthorityResult', 'coordinates', 'withdrawClient', 'LocalProvisionerInspection', 'LocalMasterLifecycleMode', 'quiesceAndClose', 'readOriginalSetup', 'inspectOriginalCompany', 'companyAuthority', 'openMaster', 'reopenRetainedMaster', 'publishClient', 'requestRetirement', 'denyNewWork', 'openTarget', 'inspect', 'resumePresentation', 'inspectCompanyAuthority', 'readOriginalCompanyAndHeadAction', 'denyHeadIssuance', 'lockPresentation'}), "duplicate public API declaration")
    check(fixtures.get("version") == inventory.get("version") == corrections.get("version") == "v8", "current v8 metadata mismatch")
    check(inventory.get("corrections", {}).get("source") == "corrections-v8.md", "current v8 correction source mismatch")
    for case in inventory.get("cases", []):
        cid = case["case_id"]
        for variant in case["variants"]:
            vid = variant["variant_id"]; obs = set(variant.get("required_observations", [])); gates = set(variant.get("gates", [])); cls = variant["expected_class"]
            def need(tokens):
                check(set(tokens) <= obs, vid + ": required observations missing " + str(sorted(set(tokens)-obs)))
            if cls == "REFRESH_SAME_ORIGINAL":
                need(["RECORD_READ", "BINDING_READ", "CURRENTNESS_OBSERVED", "CURRENTNESS_TRUE", "PUBLICATION_SINGLE_LIVE"])
                check(variant["presentation_profile"] == "VIEW-REFRESH-PUBLISHED", vid + ": positive final profile")
            if any(a.get("expected_class") == "REFRESH_SAME_ORIGINAL" for a in variant["alternate_outcomes"]):
                check(variant.get("alternate_publication_expectation") == "RETAINED_OR_REPLACEMENT_SINGLE_LIVE", vid + ": positive alternate publication")
                check(variant.get("alternate_presentation_profile") == "VIEW-REFRESH-PUBLISHED", vid + ": positive alternate presentation")
                check("PUBLICATION_SINGLE_LIVE" in variant.get("alternate_required_observations", []), vid + ": positive alternate single publication")
            if case["family"] == "REFRESH" and not vid.startswith(("E3RA-R5.V02", "E3RA-R5.V03")):
                check("G-REFRESH-SETTLED" in gates, vid + ": refresh settlement gate missing"); need(["REFRESH_SETTLEMENT_OBSERVED"])
            if cid == "E3RA-R1":
                check({"SETUP_READ", "LOCK_PRESENTATION_OBSERVED"} <= set(variant.get("optional_observations", [])), vid + ": optional setup/lock observations")
                check({"FRESH-NULLABLE-READ-NOT-EXERCISED", "LOCK-NOT-EXERCISED"} <= set(variant.get("conditional_diagnostics", [])), vid + ": unentered optional diagnostics")
                check(variant.get("lock_diagnostic") == fixtures["observation_domains"]["lock_diagnostic"], vid + ": lock status domain")
            if cid == "E3RA-R2":
                need(["TARGET_DISPOSITION_RECORDED"]); check(variant.get("target_disposition") == fixtures["observation_domains"]["target_disposition"], vid + ": target disposition domain")
            if cid == "E3RA-R4" and not vid.startswith("E3RA-R4.V04"): need(["RECORD_READ"])
            if vid.startswith("E3RA-R4.V04"):
                need(["POST_RETIREMENT_REFUSAL_OBSERVED"]); check(set(variant.get("post_retirement_refusal", [])) == {"RESUME_REFUSED_OR_LOCKED", "INSPECT_ORIGINAL_COMPANY_REFUSED"}, vid + ": post-retirement refusal")
            if vid.startswith("E3RA-R3.V10"):
                need(["CLIENT_HANDLE_ACCOUNTED", "NO_POSITIVE_CONNECTED_CLAIM", "NO_NEW_PUBLICATION"]); check(variant.get("client_handle_disposition") == fixtures["observation_domains"]["client_handle_disposition"], vid + ": Client handle disposition")
            if cls in {"RETIRED_CLOSED", "RETIRED_UNRESOLVED"}:
                need(["RETIREMENT_DEFERRED_OBSERVED", "NATIVE_CUSTODY_LEDGER_RECORDED"]); check("G-RETIREMENT-OBSERVATION" in gates, vid + ": independent retirement observation missing")
            if cls == "RETIRED_CLOSED":
                pub_evidence = "PUBLICATION_NOT_APPLICABLE_RECORDED" if case["family"] == "PROVISIONER" else "PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT"
                need(["ALL_CURRENT_OWNER_CONFIRMATIONS", "TRANSFER_ACCOUNTING_RECORDED", pub_evidence, "RETIREMENT_DEFERRED_NORMAL"]); check(variant["close_expectation"] == "ALL_CONFIRMED", vid + ": CLOSED without all close confirmations"); check(variant.get("retirement_deferred_observation") == ["NORMAL"], vid + ": CLOSED Deferred must be normal")
            if cls == "RETIRED_UNRESOLVED":
                need(["UNRESOLVED_REASON_RECORDED"]); check(bool(variant.get("unresolved_reason")), vid + ": unresolved reason missing"); check(variant.get("retirement_deferred_observation") == ["NORMAL", "EXCEPTIONAL", "PENDING_AT_OBSERVATION"], vid + ": actual Deferred observation domain")
            if cid == "E3RA-B1":
                need(["MASTER_OPEN_THROW_OBSERVED", "NO_MASTER_OR_CLIENT_HANDLE", "NO_NEW_PUBLICATION"])
                if vid.startswith("E3RA-B1.V03"):
                    need(["ACTUAL_TARGET_CLOSE_RECORDED"]); check(variant.get("actual_target_close") == ["NOT_ENTERED", "UNIT", "THROW"], vid + ": optional actual target close domain")
            if cid == "E3RA-B2":
                need(["CLIENT_OPEN_THROW_OBSERVED", "MASTER_CLOSE_ENTERED", "CLIENT_CUSTODY_UNKNOWN_RECORDED", "NO_NEW_PUBLICATION", "MASTER_CLOSE_TRUE" if variant["master_close_outcome"] == "TRUE" else "MASTER_CLOSE_THROW"]); check(variant["presentation_profile"] == "VIEW-UI-CLEARED-CLIENT-CUSTODY-UNKNOWN", vid + ": distinct known Master/unknown Client")
            if case["family"] == "PROVISIONER":
                native = variant["native_profile"]; issuance = "THROW" if native in {"P-NAT-DENY-ISSUANCE-THROW", "P-NAT-LATE-DENY-THROW"} else "UNIT"; head = "THROW" if native == "P-NAT-DENY-HEAD-ISSUANCE-THROW" else "UNIT"; close = "THROW" if native in {"P-NAT-CLOSE-THROW", "P-NAT-CLOSE-HELD-THROW", "P-NAT-LATE-CLOSE-THROW"} else "UNIT"
                need(["PROVISIONER_OPENED_CAPTURED", "PROVISIONER_CLOSE_ENTERED", "PROVISIONER_EXACT_OWNER_ACCOUNTED", "PROVISIONER_DENIAL_ISSUANCE_"+issuance, "PROVISIONER_DENIAL_HEAD_"+head, "PROVISIONER_CLOSE_"+close])
                check(variant.get("provisioner_denial_outcomes") == {"denyNewIssuance": issuance, "denyHeadIssuance": head}, vid + ": separate denial outcomes"); check(variant.get("provisioner_close_outcome") == close, vid + ": exact close outcome"); check(variant.get("transfer_accounting") == "NOT_APPLICABLE_NO_TRANSFER", vid + ": Provisioner has no target transfer")
                if issuance == "THROW" or head == "THROW": check(variant["presentation_profile"] == "VIEW-UI-CLEARED-INGRESS-UNVERIFIED" and variant.get("unresolved_reason") == "INGRESS_DENIAL_UNVERIFIED", vid + ": confirmed close separate from denial uncertainty")
                if cid == "E3RA-P1":
                    need(["ISSUANCE_PROBE_STATUS_RECORDED"]); check(variant.get("issuance_probe") == ["UNVERIFIED-ISSUANCE-PROBE", "ACTUAL_PROBE_REFUSED"], vid + ": truthful probe status"); check("UNVERIFIED-ISSUANCE-PROBE" in variant.get("conditional_diagnostics", []), vid + ": absent probe diagnostic")
    cases_md = (validator.design / "cases-addendum.md").read_text(encoding="utf-8")
    r1_text = cases_md.split("### E3RA-R1", 1)[1].split("### E3RA-R2", 1)[0]
    check("Final `VIEW-REFRESH-PUBLISHED`" in r1_text and "VIEW-RUN-PUBLISHED" not in r1_text, "R1 prose and positive machine presentation must agree")
    p2_text = cases_md.split("### E3RA-P2", 1)[1].split("### E3RA-P3", 1)[0]
    check("VIEW-UI-CLEARED-INGRESS-UNVERIFIED" in p2_text and "VIEW-UI-CLEARED-CLOSE-UNCONFIRMED" not in p2_text, "P2 prose distinguishes confirmed close from ingress uncertainty")
    b2_text = cases_md.split("### E3RA-B2", 1)[1].split("## 3.", 1)[0]
    check("VIEW-UI-CLEARED-CLIENT-CUSTODY-UNKNOWN" in b2_text and "VIEW-UI-CLEARED-CLOSE-UNCONFIRMED" not in b2_text, "B2 prose distinguishes known Master from unknown Client")
    positive = fixtures["presentation_profiles"].get("VIEW-REFRESH-PUBLISHED", {})
    check("localClientConnected=true on the exact same original current Client" in positive.get("required", []), "positive refresh must be connected")
    check("locked" in positive.get("recorded_actual", []), "positive refresh records actual explicit-user lock value")


def validate_v5_contract(validator, fixtures, inventory, corrections):
    """Static requirement consistency only; never runtime/native acceptance."""
    check = validator.check
    positive = fixtures['presentation_profiles'].get('VIEW-REFRESH-PUBLISHED', {})
    need_privacy = {
        'localClientConnected=true on the exact same original current Client',
        'exactly one live publication at settlement',
        'no private content/session/unlock/secret exposure',
        'no employee session, secret or authority granted by refresh',
        'automatic startup remains private/locked until explicit presentation resume',
    }
    check(need_privacy <= set(positive.get('required', [])), 'positive refresh generic privacy/current publication guards missing')
    check('locked' in positive.get('recorded_actual', []), 'explicit-user actual presentation lock must be recorded')
    domain_target = ['NOT_OPENED','HELD_PRE_TRANSFER','HELD_TRANSFER_UNKNOWN','TRANSFERRED','CLOSED_UNIT','CLOSE_THROW','CLOSE_PENDING','TARGET_CUSTODY_UNKNOWN']
    domain_client = ['NOT_OPENED','NO_HANDLE_RETURNED','HELD_CURRENT','HELD_CURRENTNESS_FALSE','HELD_CURRENTNESS_UNKNOWN','CLIENT_CUSTODY_UNKNOWN','CLOSED_UNIT','CLOSE_THROW','CLOSE_PENDING']
    domain_master = ['NOT_OPENED','HELD_CURRENT','TRANSFER_UNKNOWN_NO_HANDLE','CLOSED_TRUE','CLOSE_FALSE','CLOSE_THROW','CLOSE_PENDING','NATIVE_OWNER']
    old_owners = {
        'old_client':['PRESERVED_EXACT_OWNER','CLOSED_UNIT','CLOSE_THROW','CLOSE_PENDING'],
        'old_master':['PRESERVED_EXACT_OWNER','CLOSED_TRUE','CLOSE_FALSE','CLOSE_THROW','CLOSE_PENDING'],
        'old_publication':['PRESERVED_EXACT_PUBLICATION','WITHDRAWN_UNIT','WITHDRAW_THROW','WITHDRAW_PENDING'],
    }
    for key, values in [('target_disposition',domain_target),('client_handle_disposition',domain_client),('master_disposition',domain_master),('old_owner_accounting',old_owners)]:
        check(fixtures['observation_domains'].get(key) == values, 'custody domain incomplete: '+key)
    modes = fixtures['refresh']['mode_requirements']
    required_modes = {
        'REUSE_CURRENT_PUBLICATION': {'RECORD_READ','BINDING_READ','CURRENTNESS_TRUE','OLD_OWNER_LEDGER_RECORDED','PUBLICATION_SINGLE_LIVE'},
        'CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL': {'RECORD_READ','BINDING_READ','OLD_CLIENT_CLOSE_UNIT','TARGET_OPEN_MATCHING','MASTER_OPERATIONAL','CLIENT_CONNECT_NONNULL','CURRENTNESS_TRUE','PUBLICATION_SINGLE_LIVE','OLD_PUBLICATION_WITHDRAWN_UNIT','OLD_OWNER_LEDGER_RECORDED'},
    }
    check(set(modes)==set(required_modes), 'actual refresh modes must be explicit')
    for mode, tokens in required_modes.items():
        check(tokens <= set(modes.get(mode,{}).get('required_observations',[])), mode+': required mode evidence omitted')
    check(modes['CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL'].get('conditional_required_observations') == {'IF_OLD_MASTER_CLOSE_ENTERED':['OLD_MASTER_CLOSE_TRUE']}, 'entered old Master close must confirm true')
    check({'OPEN_TARGET','OPEN_MASTER','CONNECT_CLIENT','CLOSE_OLD_CLIENT','WITHDRAW_OLD_PUBLICATION','REPLACEMENT_PUBLICATION'} <= set(modes['REUSE_CURRENT_PUBLICATION'].get('forbidden_effects',[])), 'reuse cannot acquire/close/republish')
    r3_facts = {
        1:('TARGET_CUSTODY_UNKNOWN','NOT_OPENED','NOT_OPENED','TARGET_UNRESOLVED_NO_HANDLE'),
        2:('TARGET_CUSTODY_UNKNOWN','NOT_OPENED','NOT_OPENED','TARGET_THROW_NO_HANDLE'),
        3:('HELD_TRANSFER_UNKNOWN','TRANSFER_UNKNOWN_NO_HANDLE','NOT_OPENED','MASTER_UNRESOLVED_NO_TRANSFER_FACT'),
        4:('HELD_TRANSFER_UNKNOWN','TRANSFER_UNKNOWN_NO_HANDLE','NOT_OPENED','MASTER_THROW_NO_TRANSFER_FACT'),
        5:('TRANSFERRED','ACTUAL_KNOWN_OWNER_DISPOSITION','NOT_OPENED','MASTER_NONOPERATIONAL'),
        6:('ACTUAL_OPENED_OR_OLD_TRANSFERRED','ACTUAL_KNOWN_OWNER_DISPOSITION','ACTUAL_STALE_RETURNED_OR_HELD_CLIENT_DISPOSITION','CURRENTNESS_FALSE'),
        7:('TRANSFERRED','ACTUAL_KNOWN_OWNER_DISPOSITION','NO_HANDLE_RETURNED','CLIENT_NULL'),
        8:('TRANSFERRED','ACTUAL_KNOWN_OWNER_DISPOSITION','CLIENT_CUSTODY_UNKNOWN','CLIENT_THROW_NO_ABSENCE_FACT'),
        9:('ACTUAL_OPENED_OR_OLD_TRANSFERRED','ACTUAL_KNOWN_OWNER_DISPOSITION','ACTUAL_REACHED_CLIENT_DISPOSITION','SETUP_THROW'),
        10:('ACTUAL_OPENED_OR_OLD_TRANSFERRED','ACTUAL_KNOWN_OWNER_DISPOSITION','ACTUAL_CURRENTNESS_UNKNOWN_CLIENT_DISPOSITION','CURRENTNESS_THROW'),
    }
    r3_boundary = {1:'TARGET_OPEN',2:'TARGET_OPEN',3:'MASTER_OPEN',4:'MASTER_OPEN',5:'MASTER_OPEN',6:'CURRENTNESS_OBSERVED',7:'CLIENT_CONNECT',8:'CLIENT_CONNECT',9:'SETUP_READ',10:'CURRENTNESS_OBSERVED'}
    valid_reasons = {None,'TARGET_CUSTODY_UNKNOWN','CLIENT_CUSTODY_UNKNOWN','INGRESS_DENIAL_UNVERIFIED','TARGET_TRANSFER_UNKNOWN','PROVISIONER_CLOSE_UNCONFIRMED'}
    for case in inventory['cases']:
        cid=case['case_id']
        for variant in case['variants']:
            vid=variant['variant_id'];cls=variant['expected_class'];obs=set(variant.get('required_observations',[]));gates=set(variant.get('gates',[]))
            positive_alternate=any(a.get('expected_class')=='REFRESH_SAME_ORIGINAL' for a in variant.get('alternate_outcomes',[]))
            def require(tokens):check(set(tokens)<=obs,vid+': required evidence absent '+str(sorted(set(tokens)-obs)))
            check(variant.get('record_profile') == ('REC-READ-THROW' if vid.startswith('E3RA-R4.V03') else 'REC-CANONICAL-RUN'),vid+': invalid record profile')
            check(variant.get('unresolved_reason') in valid_reasons,vid+': unknown unresolved reason')
            if case['family']=='REFRESH':
                require(['OLD_OWNER_LEDGER_RECORDED'])
                check(variant.get('old_owner_accounting')==old_owners,vid+': exact old-owner evidence mandatory')
                if cls=='REFRESH_SAME_ORIGINAL' or positive_alternate:
                    require(['ACTUAL_REFRESH_MODE_RECORDED'])
                    expected=modes
                    check(variant.get('mode_required_observations')==expected,vid+': actual-mode requirements must bind per variant')
                    if cls=='REFRESH_SAME_ORIGINAL':check(variant.get('currentness_expected')=='TRUE',vid+': positive currentness must be true')
                    if positive_alternate:check({'OLD_OWNER_LEDGER_RECORDED','ACTUAL_REFRESH_MODE_RECORDED'}<=set(variant.get('alternate_required_observations',[])),vid+': positive alternate needs mode/old owners')
                if cls=='REFRESH_REFUSED_ACCOUNTED':check(variant.get('close_expectation')=='ACTUAL_ACCOUNTED',vid+': refusal requires actual close/preserved accounting')
            if cls=='RETIRED_CLOSED':
                check(variant.get('presentation_profile')=='VIEW-RETIRED',vid+': CLOSED must have retired presentation')
                check(variant.get('transfer_accounting') in ['ACTUAL_TRANSFER_ACCOUNTING_COMPLETE','NOT_APPLICABLE_NO_TRANSFER',['ACTUAL_TRANSFER_ACCOUNTING_COMPLETE','NOT_APPLICABLE_NO_TRANSFER']],vid+': CLOSED explicit transfer accounting')
                check(variant.get('close_expectation')=='ALL_CONFIRMED',vid+': CLOSED requires all confirmations')
            if cls=='RETIRED_UNRESOLVED':check(variant.get('close_expectation')=='UNRESOLVED',vid+': unresolved close must remain unresolved')
            if cid=='E3RA-R1':check(variant.get('close_expectation')=='NOT_APPLICABLE',vid+': R1 actual mode carries conditional close evidence')
            if cid=='E3RA-R3':
                n=int(vid.split('.V')[1][:2]);require([r3_boundary[n],'NATIVE_BOUNDARY_OUTCOME_RECORDED','NATIVE_CUSTODY_LEDGER_RECORDED','TARGET_DISPOSITION_RECORDED','MASTER_DISPOSITION_RECORDED','CLIENT_HANDLE_ACCOUNTED'])
                rule=variant.get('custody_requirements') or {};facts=dict(zip(['target','master','client','outcome'],r3_facts[n]))
                check(rule.get('applies_to')=='PRIMARY_WHEN_SCRIPTED_BOUNDARY_ENTERED' and rule.get('new_or_revalidated_owner_facts')==facts,vid+': primary boundary/custody facts incomplete')
                check(rule.get('old_owners')=='EXACT_PRE_ACTION_OWNERS_ACCOUNTED_SEPARATELY',vid+': old/new owner accounting distinct')
                check(rule.get('unentered_alternate')=='NO_FABRICATED_BOUNDARY_OR_OWNER; positive mode evidence mandatory',vid+': no false alternate boundary coverage')
                check(variant.get('target_disposition')==domain_target and variant.get('master_disposition')==domain_master and variant.get('client_handle_disposition')==domain_client,vid+': target/Master/Client disposition domains')
                if n in {3,4}:check(variant.get('unresolved_reason')=='TARGET_TRANSFER_UNKNOWN',vid+': unknown Master transfer retained')
                if n==8:check(variant.get('unresolved_reason')=='CLIENT_CUSTODY_UNKNOWN',vid+': unknown partial Client retained')
            if cid=='E3RA-R4' and vid.startswith(('E3RA-R4.V01','E3RA-R4.V02')):require(['RECORD_READ','BINDING_READ'])
            if cid=='E3RA-R5':
                if vid.startswith('E3RA-R5.V01'):
                    require(['SECOND_REFRESH_ACTION_OBSERVED','SECOND_REFRESH_REFUSED_OR_COALESCED','NO_SECOND_ACQUISITION','NO_SECOND_PUBLICATION'])
                    check(variant.get('currentness_expected')=='TRUE',vid+': positive repeat currentness')
                else:
                    require(['REFRESH_ACTION_OBSERVED','REFRESH_REFUSED_OBSERVED','NO_REFRESH_ACQUISITION','NO_REFRESH_PUBLICATION','NO_REFRESH_CLOSE'])
                    check('G-REFRESH-REFUSAL-OBSERVATION' in gates,vid+': actual refused invocation checkpoint')
                    if vid.startswith('E3RA-R5.V03'):
                        require(['LIFECYCLE_STAYS_CLOSED']);check(variant.get('close_expectation')=='NOT_APPLICABLE',vid+': refused refresh adds no close')
            if case['family']=='PROVISIONER':
                outcomes=variant['provisioner_denial_outcomes'];coverage='ONE_THREW' if 'THROW' in outcomes.values() else 'BOTH_CONFIRMED'
                check(variant.get('denial_coverage')==coverage,vid+': denial coverage must match exact outcomes')
                if cid=='E3RA-P4':
                    check('G-PROVISIONER-OPEN' in gates,vid+': actual late acquisition checkpoint required')
                    check('PROVISIONER-LATE-REFUSED' in variant.get('conditional_diagnostics',[]),vid+': late refused diagnostic missing')
    parent_v4_digest = hashlib.sha256(json.dumps(corrections.get('reviewed_v4_parent_file_pins', {}), sort_keys=True, separators=(',', ':')).encode()).hexdigest()
    check(parent_v4_digest == 'e8c8da0a0624535c4761c4d0c7c2d58bb336c30d8050b4153e0d56508eeeb9c2', 'reviewed v4 exact parent file pin map differs')
    pins=validator.strict_json(validator.design/'predecessor-pins.json')
    check(pins.get('generated_for')=='E3-002 review addendum v8 (Feature 15 / Epic 3 / Issue #72)','current generation metadata mismatch')


def validate_v6_contract(validator, fixtures, inventory, corrections):
    """Bounded semantic consistency of design DATA, not execution or acceptance."""
    check=validator.check
    modes=fixtures['refresh']['mode_requirements']
    reuse=modes['REUSE_CURRENT_PUBLICATION']
    check('CLOSE_OLD_MASTER' in reuse.get('forbidden_effects',[]),'reuse must forbid old Master close')
    preserved={'old_client':'PRESERVED_EXACT_OWNER','old_master':'PRESERVED_EXACT_OWNER','old_publication':'PRESERVED_EXACT_PUBLICATION'}
    check(reuse.get('old_owner_accounting')==preserved,'reuse must preserve exact old Client/Master/publication')
    expected_domains={'target_disposition':['NOT_OPENED','HELD_PRE_TRANSFER','HELD_TRANSFER_UNKNOWN','TRANSFERRED','CLOSED_UNIT','CLOSE_THROW','CLOSE_PENDING','TARGET_CUSTODY_UNKNOWN'],'master_disposition':['NOT_OPENED','HELD_CURRENT','TRANSFER_UNKNOWN_NO_HANDLE','CLOSED_TRUE','CLOSE_FALSE','CLOSE_THROW','CLOSE_PENDING','NATIVE_OWNER'],'transfer_accounting':['ACTUAL_TRANSFER_ACCOUNTING_COMPLETE','NOT_APPLICABLE_NO_TRANSFER']}
    for k,v in expected_domains.items():check(fixtures['observation_domains'].get(k)==v,'v6 exact semantic domain: '+k)
    no_target=fixtures['thrown_opens'].get('target_no_handle',{})
    check(no_target.get('target_disposition')=='TARGET_CUSTODY_UNKNOWN' and no_target.get('known_fact')=='NO_RETURNED_TARGET_HANDLE' and no_target.get('unresolved_reason')=='TARGET_CUSTODY_UNKNOWN','target failure must distinguish no returned handle from native absence')
    checkpoints={'G-CUSTODY-INDETERMINATE':'CUSTODY_INDETERMINATE_OBSERVED','G-PROVISIONER-DRAIN':'PROVISIONER_DRAIN_OBSERVED'}
    for gate,token in checkpoints.items():
        cp=fixtures.get('harness_checkpoints',{}).get(gate,{})
        check(cp.get('required_observation')==token and bool(cp.get('entry')) and bool(cp.get('meaning')),gate+': actual harness observation definition required')
    r3_profiles={1:'R-NAT-TARGET-UNRESOLVED',2:'R-NAT-TARGET-THROW',3:'R-NAT-MASTER-UNRESOLVED',4:'R-NAT-MASTER-THROW',5:'R-NAT-MASTER-POLICY-HELD',6:'R-NAT-CLIENT-STALE',7:'R-NAT-CLIENT-NULL',8:'R-NAT-CLIENT-THROW',9:'NAT-POSITIVE',10:'R-NAT-CLIENT-CURRENTNESS-THROW'}
    transfer_rule={'selection':'RECORD_ACTUAL_CUMULATIVE_CUSTODY_LEDGER','if_positive_transfer_observed':'ACTUAL_TRANSFER_ACCOUNTING_COMPLETE','otherwise':'NOT_APPLICABLE_NO_TRANSFER','correlation':'exact prior startup and refresh target/Master identities; a refused refresh implies no NEW transfer, not that no prior transfer existed','required_evidence':'TRANSFER_ACCOUNTING_RECORDED'}
    fallback={'condition':'REQUIRED_PUBLIC_PROVISIONER_BINDING_UNAVAILABLE','status':'UNVERIFIED-PROVISIONER-BOUNDARY','required_core':'NOT_SATISFIED','native_pass':False,'closed_claim':False}
    for case in inventory['cases']:
        cid=case['case_id']
        for row in case['variants']:
            vid=row['variant_id'];obs=set(row.get('required_observations',[]));gates=set(row.get('gates',[]))
            def require(tokens):check(set(tokens)<=obs,vid+': required v6 observations missing '+str(sorted(set(tokens)-obs)))
            # Every positive/alternate mode copy must preserve the complete requirements.
            if row.get('mode_required_observations') is not None:
                check(row['mode_required_observations']==modes,vid+': mandatory actual-mode evidence differs')
                check(row['mode_required_observations']['REUSE_CURRENT_PUBLICATION'].get('old_owner_accounting')==preserved,vid+': reuse old-owner accounting must preserve')
            if cid=='E3RA-R3':
                n=int(vid.split('.V')[1][:2]);check(row.get('native_profile')==r3_profiles[n],vid+': scripted boundary must match exact native profile')
                check(row.get('currentness_expected')==('FALSE' if n==6 else 'THROW' if n==10 else None),vid+': actual failure currentness semantics')
                if n in {1,2}:
                    check(row.get('unresolved_reason')=='TARGET_CUSTODY_UNKNOWN',vid+': unreturned target custody must remain unknown')
                    check((row.get('custody_requirements') or {}).get('new_or_revalidated_owner_facts',{}).get('target')=='TARGET_CUSTODY_UNKNOWN',vid+': target unknown acquisition ledger mandatory')
                if n==10:require(['CURRENTNESS_OBSERVED','CLIENT_HANDLE_ACCOUNTED','NO_POSITIVE_CONNECTED_CLAIM','NO_NEW_PUBLICATION'])
            if cid in {'E3RA-B1','E3RA-B2'}:
                require(['TARGET_DISPOSITION_RECORDED','MASTER_DISPOSITION_RECORDED','CLIENT_HANDLE_ACCOUNTED','NATIVE_CUSTODY_LEDGER_RECORDED'])
                if cid=='E3RA-B1':
                    facts={'target':'HELD_TRANSFER_UNKNOWN','master':'TRANSFER_UNKNOWN_NO_HANDLE','client':'NOT_OPENED'}
                    require(['CUSTODY_INDETERMINATE_OBSERVED']);check('G-CUSTODY-INDETERMINATE' in gates,vid+': settled unknown custody checkpoint missing')
                else:
                    close='CLOSE_THROW' if vid.startswith('E3RA-B2.V03') else 'CLOSED_TRUE'
                    facts={'target':'TRANSFERRED','master':close,'client':'CLIENT_CUSTODY_UNKNOWN'}
                    check(row.get('master_close_outcome')==('THROW' if close=='CLOSE_THROW' else 'TRUE'),vid+': known Master close outcome must match actual disposition')
                for k,value in facts.items():
                    field={'target':'target_disposition','master':'master_disposition','client':'client_handle_disposition'}[k]
                    check(row.get(field)==value,vid+': mandatory exact '+field)
                rule=row.get('custody_requirements') or {}
                check(rule.get('applies_to')=='REQUIRED_CORE' and rule.get('new_or_revalidated_owner_facts')==facts and bool(rule.get('exact_owner_correlation')),vid+': mandatory per-owner custody rule')
            if vid.startswith(('E3RA-R4.V04','E3RA-R5.V02')):
                require(['TRANSFER_ACCOUNTING_RECORDED'])
                check(row.get('transfer_accounting')==expected_domains['transfer_accounting'],vid+': actual observed transfer/no-transfer domain mandatory')
                check(row.get('transfer_accounting_rule')==transfer_rule,vid+': actual cumulative transfer selection/correlation mandatory')
            if case['family']=='PROVISIONER':
                check(row.get('blocked_status')=='NOT_APPLICABLE',vid+': primary binding cannot be simultaneously blocked')
                check(row.get('binding_fallback')==fallback,vid+': unavailable binding must not satisfy required core or claim native PASS/CLOSED')
            if cid=='E3RA-P4':
                require(['PROVISIONER_DRAIN_OBSERVED']);check('G-PROVISIONER-DRAIN' in gates,vid+': late captured owner drain checkpoint missing')
            check('CLIENT_CLOSE_OUTCOME_RECORDED' not in obs,vid+': general handle accounting is not a close outcome')
            check('TRANSFER_ACCOUNTING_COMPLETE' not in obs,vid+': truthful transfer-recorded token required')
    pinmap=corrections.get('reviewed_v5_parent_file_pins',{})
    check(hashlib.sha256(json.dumps(pinmap,sort_keys=True,separators=(',',':')).encode()).hexdigest()=='6fa5cb58ed1e9939cc79613a59e66f826f742aba8220513bf700114257cdba27','exact preserved reviewed v5 parent file map')
    for name in ['README.md','cases-addendum.md','coverage-addendum.md','corrections-v8.md']:
        check('v8' in (validator.design/name).read_text().splitlines()[0],name+': current title must say v8')


def validate_v8_contract(validator, fixtures, inventory, corrections):
    """Bounded v8 semantic checks: withdrawal, common evidence, close/publication split."""
    check = validator.check
    domains = fixtures.get('observation_domains', {})

    # Withdrawn alternate machinery must not survive in active data.
    check(set(domains.get('unresolved_reason', [])) == EXPECTED_UNRESOLVED_REASONS,
          'v8 explicit unresolved reason domain must exclude owner-close-or-withdrawal')
    rules = fixtures.get('refresh', {}).get('conditional_outcome_rules', {})
    expected_rules = {
        'BOUNDARY_NOT_ENTERED_AND_REUSE_CORE_POSITIVE': ('REFRESH_SAME_ORIGINAL', 'BOUNDARY-NOT-EXERCISED', 'BOUNDARY_NOT_ENTERED_OBSERVED'),
        'OPTIONAL_SETUP_BOUNDARY_NOT_ENTERED': ('REFRESH_SAME_ORIGINAL', 'SETUP-READ-NOT-EXERCISED', 'SETUP_BOUNDARY_NOT_ENTERED_OBSERVED'),
    }
    check(set(rules) == set(expected_rules), 'v8 alternate condition domain must be the two positive non-entry rules')
    for key, (cls, diagnostic, token) in expected_rules.items():
        rule = rules.get(key, {})
        check(rule.get('expected_class') == cls and rule.get('diagnostic') == diagnostic,
              key + ': exact positive alternate class/diagnostic')
        check(token in rule.get('required_common_evidence', []),
              key + ': observed non-entry must be required common evidence')
    check('OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED' not in rules,
          'withdrawn owner-close-or-withdrawal condition must not be an active rule')
    check('VIEW-UI-CLEARED-OWNER-OR-WITHDRAWAL-UNCONFIRMED' not in fixtures.get('presentation_profiles', {}),
          'withdrawn unresolved presentation profile must not be active')

    selected = fixtures.get('machine_observation_rules', {}).get('selected_outcome', '')
    check('All common admission' in selected and 'script/result mismatch' in selected,
          'selected alternate must retain common evidence and reject script/result mismatch')
    withdrawn_text = fixtures.get('machine_observation_rules', {}).get('withdrawn_unresolved_alternates', '')
    check('Withdrawn in v8' in withdrawn_text and 'checkpoint' in withdrawn_text,
          'withdrawal rule must state the checkpoint distinction')
    owner_vs_pub = fixtures.get('machine_observation_rules', {}).get('owner_close_vs_withdrawal', '')
    check('separately' in owner_vs_pub and 'PUBLICATION_NOT_APPLICABLE_RECORDED' in owner_vs_pub,
          'owner close and publication disposition must be separate')
    terminal = fixtures.get('machine_observation_rules', {}).get('terminal_retirement', '')
    check('checkpoint' in terminal and 'never terminal CLOSED' in terminal and 'never terminal unresolved' in terminal,
          'terminal retirement rule must reject checkpoint as outcome')
    provisioner_fixture = fixtures.get('provisioner', {})
    check('NOT_APPLICABLE' in provisioner_fixture.get('publication', ''),
          'provisioner publication must be NOT_APPLICABLE')

    positive = fixtures.get('presentation_profiles', {}).get('VIEW-REFRESH-PUBLISHED', {})
    check(sum('exactly one live publication' in x for x in positive.get('required', [])) == 1,
          'publication guard must be nonduplicate')
    check(positive.get('publication_count_scope') == 'exactly one live publication at the finite refresh settlement observation',
          'publication count scope at finite settlement')
    thrown = fixtures.get('thrown_opens', {}).get('client_throw', {})
    check(thrown.get('master_role_before_close') == 'NATIVE_OWNER' and 'master_disposition' not in thrown,
          'B2 pre-close role must differ from final disposition field')
    check('CLOSED_TRUE' in thrown.get('master_final_disposition', '') and 'CLOSE_THROW' in thrown.get('master_final_disposition', ''),
          'B2 explicit final disposition')
    binding = provisioner_fixture.get('inspection_observation_binding', {})
    check('inspectCompanyAuthority()' in binding.get('COMPANY_AUTHORITY_INSPECTION_RECORDED', ''),
          'first exact Provisioner inspection binding')
    check('readOriginalCompanyAndHeadAction()' in binding.get('ORIGINAL_COMPANY_HEAD_ACTION_RECORDED', ''),
          'second exact Provisioner inspection binding')

    withdrawn_record = fixtures.get('withdrawn_conditional_alternates', [])
    check(len(withdrawn_record) == 5 and {x.get('variant_id') for x in withdrawn_record} == WITHDRAWN_VARIANTS,
          'withdrawn alternate record must name exactly the five affected rows')
    check(all(x.get('constructibility') == 'UNCONSTRUCTIBLE_UNDER_EXISTING_SCRIPT' for x in withdrawn_record),
          'every withdrawn alternate must be recorded unconstructible')

    alt_counter = 0
    positive_count = 0
    unresolved_alt_count = 0
    seen_withdrawn = set()
    seen_surviving = set()
    for case in inventory['cases']:
        cid = case['case_id']
        for variant in case['variants']:
            vid = variant['variant_id']
            obs = set(variant.get('required_observations', []))
            aobs = set(variant.get('alternate_required_observations', []))
            alts = variant.get('alternate_outcomes', [])
            cls = variant['expected_class']

            def need(tokens, values=obs):
                check(set(tokens) <= values, vid + ': required selected evidence missing ' + str(sorted(set(tokens) - values)))

            # No row may carry the withdrawn combined token or profile, even historically in active data.
            check('OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED_RECORDED' not in obs | aobs,
                  vid + ': withdrawn combined owner/withdrawal token must not be active evidence')
            check('alternate_unresolved_reason' not in variant
                  and 'alternate_retirement_deferred_observation' not in variant,
                  vid + ': unresolved-only alternate fields must be removed from the schema')
            check(variant.get('alternate_presentation_profile') != 'VIEW-UI-CLEARED-OWNER-OR-WITHDRAWAL-UNCONFIRMED',
                  vid + ': withdrawn unresolved presentation profile must not be selected')

            if vid in WITHDRAWN_VARIANTS:
                seen_withdrawn.add(vid)
                check(alts == [] and aobs == set(), vid + ': withdrawn row must have no alternate evidence')
                check(all(variant.get(k) is None for k in [
                    'alternate_publication_expectation', 'alternate_presentation_profile',
                    'alternate_close_expectation']),
                    vid + ': withdrawn row cannot carry alternate-only fields')
                check(cls == 'RETIRED_CLOSED' and variant.get('close_expectation') == 'ALL_CONFIRMED',
                      vid + ': withdrawn row terminal outcome must remain RETIRED_CLOSED')
                check(variant.get('presentation_profile') == 'VIEW-RETIRED', vid + ': withdrawn row must present retired')
                check(variant.get('retirement_deferred_observation') == ['NORMAL'], vid + ': withdrawn row requires normal Deferred')
                check(variant.get('unresolved_reason') is None and 'UNRESOLVED_REASON_RECORDED' not in obs,
                      vid + ': CLOSED row cannot carry unresolved reason/evidence')
                need(['ALL_CURRENT_OWNER_CONFIRMATIONS', 'RETIREMENT_DEFERRED_NORMAL', 'TRANSFER_ACCOUNTING_RECORDED'])
                if cid in {'E3RA-R4', 'E3RA-R5'}:
                    need(['OLD_OWNER_LEDGER_RECORDED', 'PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT'])
                    check(variant.get('publication_expectation') in {'NO_PUBLICATION_AFTER_RETIREMENT', 'NO_PUBLICATION_CHANGE'},
                          vid + ': refresh retirement publication expectation')
                    check(variant.get('old_owner_accounting') == domains.get('old_owner_accounting'),
                          vid + ': exact old-owner ledger domain')
                if vid.startswith('E3RA-R4.V04'):
                    need(['BINDING_READ', 'REFRESH_SETTLEMENT_OBSERVED'])
                if case['family'] == 'PROVISIONER':
                    need(['PUBLICATION_NOT_APPLICABLE_RECORDED'])
                    check('PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT' not in obs,
                          vid + ': Provisioner publication cannot use a withdrawal token')
                    check(variant.get('publication_expectation') == 'NOT_APPLICABLE',
                          vid + ': Provisioner publication must be NOT_APPLICABLE')
                    check(variant.get('provisioner_close_outcome') == 'UNIT',
                          vid + ': scripted Provisioner close must be Unit')
                    check(variant.get('provisioner_denial_outcomes') == {'denyNewIssuance': 'UNIT', 'denyHeadIssuance': 'UNIT'},
                          vid + ': scripted both denials must be Unit')
                    check(variant.get('transfer_accounting') == 'NOT_APPLICABLE_NO_TRANSFER',
                          vid + ': Provisioner has no transfer')
                    if vid.startswith('E3RA-P3.V01'):
                        check('G-PROVISIONER-CLOSE' in variant.get('gates', []), vid + ': held close checkpoint gate')
                        check('PENDING-IS-NOT-TERMINAL' in variant.get('conditional_diagnostics', []),
                              vid + ': pending must remain a checkpoint')
                    if vid.startswith('E3RA-P4.V01'):
                        need(['PROVISIONER_DRAIN_OBSERVED'])
                        check('G-PROVISIONER-DRAIN' in variant.get('gates', []), vid + ': late-owner drain checkpoint')
                continue

            if cls == 'RETIRED_CLOSED':
                check(alts == [], vid + ': deterministic confirmed row cannot carry a terminal alternate')
                check(variant.get('close_expectation') == 'ALL_CONFIRMED', vid + ': CLOSED requires all confirmations')
                check(variant.get('retirement_deferred_observation') == ['NORMAL'], vid + ': CLOSED requires normal Deferred')
                check(variant.get('unresolved_reason') is None and 'UNRESOLVED_REASON_RECORDED' not in obs,
                      vid + ': CLOSED cannot carry unresolved evidence')
                check('ALL_CURRENT_OWNER_CONFIRMATIONS' not in aobs and 'RETIREMENT_DEFERRED_NORMAL' not in aobs,
                      vid + ': CLOSED-only confirmations cannot appear in an alternate')
            if cls == 'RETIRED_UNRESOLVED':
                check(alts == [] and aobs == set(), vid + ': unresolved outcome is primary-only')
                check(variant.get('close_expectation') == 'UNRESOLVED', vid + ': unresolved close expectation')
                check(variant.get('unresolved_reason') in EXPECTED_UNRESOLVED_REASONS,
                      vid + ': exact unresolved reason required')
                check(variant.get('retirement_deferred_observation') == ['NORMAL', 'EXCEPTIONAL', 'PENDING_AT_OBSERVATION'],
                      vid + ': actual independent Deferred observation domain')
                check('ALL_CURRENT_OWNER_CONFIRMATIONS' not in obs and 'RETIREMENT_DEFERRED_NORMAL' not in obs,
                      vid + ': unresolved row cannot assert all-confirmed/normal terminal facts')
            if not alts:
                check(all(variant.get(k) is None for k in [
                    'alternate_publication_expectation', 'alternate_presentation_profile',
                    'alternate_close_expectation']),
                    vid + ': no alternate cannot carry selected alternate outcome fields')
            if case['family'] == 'PROVISIONER':
                need(['PUBLICATION_NOT_APPLICABLE_RECORDED'])
                check('PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT' not in obs,
                      vid + ': Provisioner row cannot use a publication withdrawal token')
            if vid.startswith('E3RA-R4.V04'):
                need(['BINDING_READ', 'REFRESH_SETTLEMENT_OBSERVED'])

            if alts:
                alt_counter += 1
                check(vid in SURVIVING_ALTERNATES, vid + ': only the eight R3 positive alternates may exist')
                if vid in SURVIVING_ALTERNATES:
                    seen_surviving.add(vid)
                    expected_condition, expected_diagnostic, non_entry = SURVIVING_ALTERNATES[vid]
                    check(len(alts) == 1, vid + ': one flat alternate only')
                    alt = alts[0]
                    check(alt.get('condition') == expected_condition and alt.get('diagnostic') == expected_diagnostic
                          and alt.get('expected_class') == 'REFRESH_SAME_ORIGINAL',
                          vid + ': exact positive non-entry alternate')
                    positive_count += 1
                    need({'RECORD_READ', 'BINDING_READ', 'CURRENTNESS_OBSERVED', 'CURRENTNESS_TRUE',
                          'PUBLICATION_SINGLE_LIVE', 'OLD_OWNER_LEDGER_RECORDED',
                          'ACTUAL_REFRESH_MODE_RECORDED', 'REFRESH_SETTLEMENT_OBSERVED', non_entry}, aobs)
                    check('G-REFRESH-SETTLED' in variant.get('gates', []), vid + ': positive alternate finite settlement gate')
                    check(variant.get('alternate_presentation_profile') == 'VIEW-REFRESH-PUBLISHED',
                          vid + ': positive alternate presentation')
                    check(variant.get('alternate_publication_expectation') == 'RETAINED_OR_REPLACEMENT_SINGLE_LIVE',
                          vid + ': positive alternate single live publication')
                    check(variant.get('alternate_close_expectation') == 'ACTUAL_ACCOUNTED',
                          vid + ': positive alternate actual accounting')
                    check('alternate_unresolved_reason' not in variant
                          and 'alternate_retirement_deferred_observation' not in variant,
                          vid + ': unresolved-only alternate fields must be removed')
                    check(variant.get('old_owner_accounting') == domains.get('old_owner_accounting'),
                          vid + ': exact old-owner ledger mandatory')
                    check(variant.get('mode_required_observations') == fixtures['refresh']['mode_requirements'],
                          vid + ': actual-mode evidence must bind')
                    check(variant.get('publication_expectation') == 'NO_CHANGE_OR_ACCOUNTED_REFUSAL',
                          vid + ': primary refusal publication expectation')
                    check(variant.get('admission_profile') == 'UI-EXPLICIT-RESUME'
                          and {'AUTOMATIC_PRESENTATION_LOCKED', 'EXPLICIT_RESUME_OBSERVED', 'NO_AUTHORITY_FROM_PRESENTATION'} <= set(variant.get('admission_observations', [])),
                          vid + ': common admission/privacy evidence retained')
                    boundary = variant.get('boundary_under_test')
                    check(bool(boundary) and boundary in obs,
                          vid + ': primary must still observe the named boundary')
                    check(boundary not in aobs,
                          vid + ': alternate must not claim the unentered boundary')
                    check('NATIVE_BOUNDARY_OUTCOME_RECORDED' in obs,
                          vid + ': primary scripted boundary outcome remains required')
                    check(not ({'ALL_CURRENT_OWNER_CONFIRMATIONS', 'RETIREMENT_DEFERRED_NORMAL',
                                'PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT'} & aobs),
                          vid + ': primary CLOSED-only facts cannot be unioned into the alternate')
                    check('UNRESOLVED_REASON_RECORDED' not in aobs,
                          vid + ': positive alternate cannot carry unresolved evidence')

    check(alt_counter == 8 and positive_count == 8 and unresolved_alt_count == 0,
          'exact surviving alternates: eight positive, zero unresolved')
    check(seen_withdrawn == WITHDRAWN_VARIANTS, 'all five withdrawn rows must be visited')
    check(seen_surviving == set(SURVIVING_ALTERNATES), 'all eight surviving alternates must be present')
    check(inventory.get('counts', {}).get('conditional_alternate_variants') == 8,
          'inventory conditional alternate count must be 8')
    ca = inventory.get('corrections', {}).get('conditional_alternates', {})
    check(ca.get('v7_declared') == 13 and ca.get('withdrawn') == 5 and ca.get('surviving') == 8,
          'inventory must freeze the 13->8 alternate map')
    check(set(ca.get('withdrawn_variants', [])) == WITHDRAWN_VARIANTS,
          'inventory withdrawn variant set must be exact')

    # Exact owner-close versus unresolved-primary consistency.
    for case in inventory['cases']:
        for variant in case['variants']:
            vid = variant['variant_id']
            obs = set(variant.get('required_observations', []))
            if 'PUBLICATION_NOT_APPLICABLE_RECORDED' in obs:
                check(variant.get('publication_expectation') == 'NOT_APPLICABLE',
                      vid + ': publication-not-applicable token requires NOT_APPLICABLE expectation')
                check('PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT' not in obs,
                      vid + ': publication-not-applicable token cannot coexist with withdrawal evidence')
            all_obs = obs | set(variant.get('alternate_required_observations', []))
            for a, b, label in [
                ('PROVISIONER_CLOSE_UNIT', 'PROVISIONER_CLOSE_THROW', 'close'),
                ('PROVISIONER_DENIAL_ISSUANCE_UNIT', 'PROVISIONER_DENIAL_ISSUANCE_THROW', 'new-issuance denial'),
                ('PROVISIONER_DENIAL_HEAD_UNIT', 'PROVISIONER_DENIAL_HEAD_THROW', 'head-issuance denial'),
                ('MASTER_CLOSE_TRUE', 'MASTER_CLOSE_THROW', 'Master close'),
                ('ALL_CURRENT_OWNER_CONFIRMATIONS', 'UNRESOLVED_REASON_RECORDED', 'terminal retirement'),
            ]:
                check(not ({a, b} <= all_obs), vid + ': contradictory ' + label + ' tokens')
            master_close_tokens = {'MASTER_CLOSE_ENTERED', 'MASTER_CLOSE_TRUE', 'MASTER_CLOSE_THROW'}
            if master_close_tokens & all_obs:
                check(variant.get('master_close_outcome') is not None or 'MASTER_CLOSE_ENTERED' in obs,
                      vid + ': Master close evidence requires an actual scripted Master close')
            provisioner_close_tokens = {'PROVISIONER_CLOSE_ENTERED', 'PROVISIONER_CLOSE_UNIT', 'PROVISIONER_CLOSE_THROW'}
            if provisioner_close_tokens & all_obs:
                check(case['family'] == 'PROVISIONER', vid + ': Provisioner close evidence outside the holder scene')
            if variant.get('retirement_deferred_observation') == ['NORMAL']:
                check('RETIREMENT_DEFERRED_NORMAL' in obs, vid + ': normal Deferred observation token')
            if vid.startswith(('E3RA-B1.V01', 'E3RA-B1.V02', 'E3RA-B1.V03')):
                check(variant.get('unresolved_reason') == 'TARGET_TRANSFER_UNKNOWN'
                      and variant.get('target_disposition') == 'HELD_TRANSFER_UNKNOWN'
                      and variant.get('master_disposition') == 'TRANSFER_UNKNOWN_NO_HANDLE',
                      vid + ': B1 unknown target/Master custody')
            if vid.startswith(('E3RA-B2.V01', 'E3RA-B2.V02', 'E3RA-B2.V03')):
                expected_close = 'CLOSE_THROW' if vid.startswith('E3RA-B2.V03') else 'CLOSED_TRUE'
                check(variant.get('unresolved_reason') == 'CLIENT_CUSTODY_UNKNOWN'
                      and variant.get('client_handle_disposition') == 'CLIENT_CUSTODY_UNKNOWN'
                      and variant.get('master_disposition') == expected_close,
                      vid + ': B2 known Master/unknown Client custody')
            if vid.startswith(('E3RA-P2.V01', 'E3RA-P2.V02', 'E3RA-P4.V02')):
                check(variant.get('unresolved_reason') == 'INGRESS_DENIAL_UNVERIFIED'
                      and 'THROW' in variant.get('provisioner_denial_outcomes', {}).values(),
                      vid + ': exact unverified ingress denial')
            if vid.startswith(('E3RA-P3.V02', 'E3RA-P3.V03', 'E3RA-P4.V03')):
                check(variant.get('unresolved_reason') == 'PROVISIONER_CLOSE_UNCONFIRMED'
                      and variant.get('provisioner_close_outcome') == 'THROW',
                      vid + ': exact unconfirmed Provisioner close')

    # Exact v7 parent map plus preserved earlier maps.
    v6_map = corrections.get('reviewed_v6_parent_file_pins', {})
    check(len(v6_map) == 11, 'reviewed v6 parent map must remain eleven files')
    v6_digest = hashlib.sha256(json.dumps(v6_map, sort_keys=True, separators=(',', ':')).encode()).hexdigest()
    check(v6_digest == '6f96f069873d2696818e21b66a0b0d34a88d441a9f2ec26b697d69bd916a8876',
          'reviewed v6 parent map digest differs')
    v7_map = corrections.get('reviewed_v7_parent_file_pins', {})
    check(len(v7_map) == 11 and set(v7_map) == {
        'README.md', 'artifact-sha256.txt', 'cases-addendum.md', 'corrections-v7.md',
        'coverage-addendum.md', 'fixtures.json', 'inventory.json', 'predecessor-pins.json',
        'reviewed-corrections.json', 'static-result.txt', 'validate.py',
    }, 'exact reviewed v7 eleven-file parent map')
    actual = hashlib.sha256(json.dumps(v7_map, sort_keys=True, separators=(',', ':')).encode()).hexdigest()
    check(actual == V7_PARENT_PIN_DIGEST, 'reviewed v7 parent map digest differs')

    for name in ['README.md', 'cases-addendum.md', 'coverage-addendum.md', 'corrections-v8.md']:
        text = (validator.design / name).read_text(encoding='utf-8')
        check('v8' in text.splitlines()[0], name + ': current title must say v8')
    corrections_text = (validator.design / 'corrections-v8.md').read_text(encoding='utf-8')
    check('13. V8 correction' in corrections_text and 'Unconstructible' in corrections_text,
          'current correction record must state the v8 constructibility adjudication')
    check('the v2 directory' not in corrections_text, 'current correction record directory label')
    pins = validator.strict_json(validator.design / 'predecessor-pins.json')
    check('this v7' not in json.dumps(pins) and 'this v8' in pins.get('v1_addendum', {}).get('used_as', ''),
          'current v8 predecessor usage label')
    coverage_text = (validator.design / 'coverage-addendum.md').read_text(encoding='utf-8')
    check('corrections-v8.md` §9' in coverage_text,
          'coverage changed-expectation cross-reference must point to corrections-v8.md section 9')
    check('Eight R3 variants carry' in coverage_text,
          'coverage must state the exact eight surviving R3 alternates')


class Validator:
    def __init__(self, design: Path, repo: Path, inputs: Path | None, v1_input: Path | None) -> None:
        self.design = design
        self.repo = repo
        self.inputs = inputs
        self.v1_input = v1_input
        self.passed = 0
        self.errors: list[str] = []
        self.warnings: list[str] = []

    def check(self, condition: bool, message: str) -> None:
        if condition:
            self.passed += 1
        else:
            self.errors.append(message)

    def warn(self, message: str) -> None:
        self.warnings.append(message)

    def strict_json(self, path: Path) -> dict:
        def no_dupes(pairs):
            out = {}
            for key, value in pairs:
                if key in out:
                    raise ValueError(f"duplicate key {key!r} in {path}")
                out[key] = value
            return out

        with path.open("r", encoding="utf-8") as handle:
            return json.load(handle, object_pairs_hook=no_dupes)

    def git_show(self, commit: str, path: str) -> bytes | None:
        result = subprocess.run(
            ["git", "-C", str(self.repo), "show", f"{commit}:{path}"],
            capture_output=True,
            check=False,
        )
        if result.returncode == 0:
            return result.stdout
        return None

    def input_bytes(self, set_name: str, path: str) -> bytes | None:
        if self.inputs is None:
            return None
        candidate = self.inputs / set_name / Path(path).name
        if candidate.exists():
            return candidate.read_bytes()
        return None

    def pinned_bytes(self, set_name: str, commit: str, path: str) -> bytes | None:
        data = self.git_show(commit, path)
        if data is None:
            data = self.input_bytes(set_name, path)
        return data

    def ancestry(self, ancestor: str, descendant: str) -> bool | None:
        result = subprocess.run(
            ["git", "-C", str(self.repo), "merge-base", "--is-ancestor", ancestor, descendant],
            capture_output=True,
            check=False,
        )
        if result.returncode == 0:
            return True
        if result.returncode == 1:
            return False
        return None

    def talk(self, line: str) -> None:
        print(line)

    def run(self) -> int:
        self.talk("E3-002 review-addendum-v8 static validator")
        self.talk("layer: CONTROLLED-SHARED-COORDINATOR/JVM; application execution: NONE")

        for name in REQUIRED_ARTIFACTS:
            self.check((self.design / name).is_file(), f"missing required artifact {name}")

        pins = self.strict_json(self.design / "predecessor-pins.json")
        fixtures = self.strict_json(self.design / "fixtures.json")
        inventory = self.strict_json(self.design / "inventory.json")

        self.check(pins.get("status") == "NOT RUN", "pins status must be NOT RUN")
        self.check(fixtures.get("status") == "NOT RUN", "fixtures status must be NOT RUN")
        self.check(inventory.get("status") == "NOT RUN", "inventory status must be NOT RUN")

        accepted_main = pins.get("accepted_main", {}).get("commit", "")
        accepted_head = pins.get("accepted_main", {}).get("head", "")
        self.check(bool(re.fullmatch(r"[0-9a-f]{40}", accepted_main)),
                   "accepted main commit must be a full SHA-1")
        self.check(bool(re.fullmatch(r"[0-9a-f]{40}", accepted_head)),
                   "accepted main head must be a full SHA-1")

        immutable = pins.get("immutable_predecessors", [])
        accepted = pins.get("accepted_dependency", {})
        historical = pins.get("historical_proposal", {})
        v1_addendum = pins.get("v1_addendum", {})
        self.check(len(immutable) == 10,
                   f"expected 10 immutable predecessor files, got {len(immutable)}")
        self.check(len(accepted.get("files", [])) == 7,
                   "accepted v2 dependency must pin 7 files")
        self.check(len(historical.get("files", [])) == 7,
                   "historical v2 proposal must pin 7 files")
        self.check(len(v1_addendum.get("files", [])) == 9,
                   "v1 addendum must pin 9 files")
        self.check(pins.get("counts", {}).get("total_pinned_files") == 33,
                   "total pinned files must be 33")

        immutable_sets = Counter(item.get("set") for item in immutable)
        self.check(immutable_sets.get("v3") == 5, "v3 pin count must be 5")
        self.check(immutable_sets.get("v3-errata-v1") == 5, "v3-errata-v1 pin count must be 5")

        immutable_ok = 0
        for item in immutable:
            data = self.pinned_bytes(item.get("set", ""), item.get("commit", ""), item.get("path", ""))
            if data is None:
                self.errors.append(f"cannot read pinned predecessor {item.get('path')}")
                continue
            self.check(len(data) == item.get("bytes"),
                       f"byte count changed for {item.get('path')}")
            self.check(hashlib.sha256(data).hexdigest() == item.get("sha256"),
                       f"sha256 changed for {item.get('path')}")
            immutable_ok += 1
        self.check(immutable_ok == 10, f"immutable pins read: {immutable_ok}/10")

        accepted_ok = 0
        accepted_hashes = {}
        for item in accepted.get("files", []):
            data = self.pinned_bytes("v3-errata-v2-accepted", item.get("commit", ""), item.get("path", ""))
            if data is None:
                self.errors.append(f"cannot read accepted v2 file {item.get('path')}")
                continue
            self.check(len(data) == item.get("bytes"),
                       f"accepted v2 byte count changed for {item.get('path')}")
            digest = hashlib.sha256(data).hexdigest()
            self.check(digest == item.get("sha256"),
                       f"accepted v2 sha256 changed for {item.get('path')}")
            accepted_hashes[Path(item.get("path", "")).name] = digest
            accepted_ok += 1
        self.check(accepted_ok == 7, f"accepted v2 pins read: {accepted_ok}/7")

        historical_ok = 0
        historical_hashes = {}
        for item in historical.get("files", []):
            data = self.pinned_bytes("v3-errata-v2-historical-proposal", item.get("commit", ""), item.get("path", ""))
            if data is None:
                self.errors.append(f"cannot read historical v2 file {item.get('path')}")
                continue
            self.check(len(data) == item.get("bytes"),
                       f"historical v2 byte count changed for {item.get('path')}")
            digest = hashlib.sha256(data).hexdigest()
            self.check(digest == item.get("sha256"),
                       f"historical v2 sha256 changed for {item.get('path')}")
            historical_hashes[Path(item.get("path", "")).name] = digest
            historical_ok += 1
        self.check(historical_ok == 7, f"historical v2 pins read: {historical_ok}/7")

        if accepted_hashes and historical_hashes:
            differing = sorted(name for name in accepted_hashes
                               if accepted_hashes[name] != historical_hashes.get(name))
            self.check(differing == ["cases-errata-v2.md"],
                       f"accepted/historical v2 must differ only in cases-errata-v2.md, got {differing}")

        v1_ok = 0
        if self.v1_input is None:
            self.warn("v1 addendum snapshot not supplied; v1 hash pins skipped")
        else:
            for item in v1_addendum.get("files", []):
                candidate = self.v1_input / Path(item.get("path", "")).name
                if not candidate.exists():
                    self.errors.append(f"cannot read v1 addendum file {candidate.name}")
                    continue
                data = candidate.read_bytes()
                self.check(len(data) == item.get("bytes"),
                           f"v1 addendum byte count changed for {candidate.name}")
                self.check(hashlib.sha256(data).hexdigest() == item.get("sha256"),
                           f"v1 addendum sha256 changed for {candidate.name}")
                v1_ok += 1
            self.check(v1_ok == 9, f"v1 addendum pins read: {v1_ok}/9")

        self.check(accepted.get("status") == "MERGED-ACCEPTED",
                   "accepted v2 dependency status must be MERGED-ACCEPTED")
        self.check(historical.get("status") == "PROPOSED-HISTORICAL",
                   "historical v2 status must be PROPOSED-HISTORICAL")
        self.check(v1_addendum.get("status") == "FROZEN-LOCAL-PROPOSAL",
                   "v1 addendum status must be FROZEN-LOCAL-PROPOSAL")
        self.check(v1_addendum.get("merged") is False, "v1 addendum must be recorded as not merged")

        if accepted_main:
            for label, commit in [
                ("accepted v2", accepted.get("commit", "")),
                ("v3", immutable[0].get("commit", "") if immutable else ""),
                ("v3-errata-v1", immutable[5].get("commit", "") if len(immutable) > 5 else ""),
            ]:
                if not commit:
                    continue
                result = self.ancestry(commit, accepted_main)
                if result is True:
                    self.passed += 1
                elif result is False:
                    self.errors.append(f"{label} is not an ancestor of accepted main")
                else:
                    self.warn(f"could not test {label} ancestry")
            historical_ancestor = self.ancestry(historical.get("commit", ""), accepted_main)
            self.check(historical_ancestor == historical.get("ancestor_of_accepted_main"),
                       "historical proposal ancestry must be recorded truthfully")

        # Load predecessor effective inventory from the accepted commit.
        proposal_inventory = None
        for item in accepted.get("files", []):
            if item.get("path", "").endswith("inventory-v2.json"):
                data = self.pinned_bytes("v3-errata-v2-accepted", item["commit"], item["path"])
                if data is not None:
                    proposal_inventory = json.loads(data.decode("utf-8"))
                break
        self.check(proposal_inventory is not None, "cannot load accepted v2 inventory")
        predecessor_variant_ids: set[str] = set()
        predecessor_case_ids: set[str] = set()
        if proposal_inventory:
            self.check(proposal_inventory.get("case_count") == 41,
                       "accepted v2 inventory case_count must remain 41")
            self.check(proposal_inventory.get("variant_count") == 168,
                       "accepted v2 inventory variant_count must remain 168")
            for case in proposal_inventory.get("cases", []):
                predecessor_case_ids.add(case.get("case_id", ""))
                for variant in case.get("variants", []):
                    predecessor_variant_ids.add(variant[0])

        cases = inventory.get("cases", [])
        variants = [variant for case in cases for variant in case.get("variants", [])]
        self.check(inventory.get("case_count") == 11,
                   f"inventory case_count must be 11, got {inventory.get('case_count')}")
        self.check(inventory.get("variant_count") == 52,
                   f"inventory variant_count must be 52, got {inventory.get('variant_count')}")
        self.check(len(cases) == 11, f"actual case count must be 11, got {len(cases)}")
        self.check(len(variants) == 52, f"actual variant count must be 52, got {len(variants)}")
        self.check([case.get("case_id") for case in cases] == EXPECTED_CASE_IDS,
                   "case IDs/order differ from the frozen inventory")
        self.check(all(case.get("disposition") == "new" for case in cases),
                   "all supplemental cases must be disposition=new")

        seen_cases: set[str] = set()
        seen_variants: set[str] = set()
        for case in cases:
            case_id = case.get("case_id", "")
            self.check(bool(re.fullmatch(r"E3RA-[RBP]\d+", case_id)),
                       f"invalid case ID {case_id!r}")
            self.check(case_id not in seen_cases, f"duplicate case ID {case_id}")
            seen_cases.add(case_id)
            self.check(case_id not in predecessor_case_ids,
                       f"case ID collides with predecessor: {case_id}")
            self.check(case.get("variant_count") == len(case.get("variants", [])),
                       f"{case_id}: declared variant_count mismatch")
            self.check(case.get("variant_count") == EXPECTED_CASE_VARIANTS.get(case_id),
                       f"{case_id}: variant count differs from frozen value")
            family = case.get("family")
            self.check(family in EXPECTED_FAMILY_COUNTS, f"{case_id}: unknown family {family}")
            for ref in case.get("source_refs", []):
                self.check(ref in fixtures.get("source_refs", {}),
                           f"{case_id}: source_ref {ref} missing from fixtures")
            for variant in case.get("variants", []):
                vid = variant.get("variant_id", "")
                self.check(bool(re.fullmatch(r"E3RA-[RBP]\d+\.V\d+-[A-Z0-9_-]+", vid)),
                           f"{case_id}: invalid variant ID {vid!r}")
                self.check(vid.startswith(case_id + ".V"), f"{case_id}: variant prefix mismatch {vid}")
                self.check(vid not in seen_variants, f"duplicate variant ID {vid}")
                seen_variants.add(vid)
                self.check(vid not in predecessor_variant_ids,
                           f"variant ID collides with predecessor: {vid}")
                self.check(variant.get("status") == "NOT RUN", f"{vid}: status must be NOT RUN")
                self.check(variant.get("disposition") == "new", f"{vid}: disposition must be new")
                self.check(variant.get("expected_class") in EXPECTED_CLASS_COUNTS,
                           f"{vid}: unexpected expected_class {variant.get('expected_class')}")
                self.check(variant.get("refresh_mode") in REFRESH_MODES,
                           f"{vid}: unexpected refresh_mode {variant.get('refresh_mode')}")
                self.check(variant.get("retirement_profile") in RETIREMENT_PROFILES,
                           f"{vid}: unexpected retirement_profile {variant.get('retirement_profile')}")
                self.check(variant.get("denial_coverage") in DENIAL_COVERAGE,
                           f"{vid}: unexpected denial_coverage")
                self.check(variant.get("close_expectation") in CLOSE_EXPECTATION,
                           f"{vid}: unexpected close_expectation")
                self.check(variant.get("presentation_profile") in fixtures.get("presentation_profiles", {}),
                           f"{vid}: unknown presentation_profile")
                self.check(variant.get("close_diagnostic") in CLOSE_DIAGNOSTIC,
                           f"{vid}: unexpected close_diagnostic")
                self.check(variant.get("provisioner_scope") in PROVISIONER_SCOPES,
                           f"{vid}: unexpected provisioner_scope")
                self.check(variant.get("publication_expectation") in PUBLICATION_EXPECTATIONS,
                           f"{vid}: unexpected publication_expectation")
                self.check(variant.get("currentness_expected") in CURRENTNESS_EXPECTATIONS,
                           f"{vid}: unexpected currentness_expected")
                self.check(variant.get("master_close_outcome") in {None, "TRUE", "THROW", "FALSE", "PENDING_THEN_TRUE"},
                           f"{vid}: unexpected master_close_outcome")
                self.check(variant.get("admission_profile") in ADMISSION_PROFILES,
                           f"{vid}: unexpected admission_profile")
                self.check(variant.get("provisioner_inspection") in PROVISIONER_INSPECTION,
                           f"{vid}: unexpected provisioner_inspection")
                self.check(variant.get("holder_binding_status") in HOLDER_BINDING_STATUS,
                           f"{vid}: unexpected holder_binding_status")
                self.check(variant.get("blocked_status") in BLOCKED_STATUS,
                           f"{vid}: unexpected blocked_status")
                for obs in variant.get("admission_observations", []):
                    self.check(obs in ADMISSION_OBSERVATIONS,
                               f"{vid}: unknown admission observation {obs}")
                if variant.get("admission_profile") != "NOT_APPLICABLE":
                    self.check(bool(variant.get("admission_observations")),
                               f"{vid}: admission profile requires admission observations")
                for key in inventory.get("variant_columns", []):
                    self.check(key in variant, f"{vid}: missing column {key}")
                for obs in variant.get("required_observations", []):
                    self.check(obs in OBSERVATION_TOKENS, f"{vid}: unknown observation {obs}")
                for obs in variant.get("alternate_required_observations", []):
                    self.check(obs in OBSERVATION_TOKENS, f"{vid}: unknown alternate observation {obs}")
                for gate in variant.get("gates", []):
                    self.check(gate in GATE_IDS, f"{vid}: unknown gate {gate}")
                alts = variant.get("alternate_outcomes", [])
                self.check(isinstance(alts, list), f"{vid}: alternate_outcomes must be a list")
                for alt in alts:
                    self.check(alt.get("condition") in fixtures.get("refresh", {}).get("conditional_outcome_rules", {}),
                               f"{vid}: unknown alternate condition {alt.get('condition')}")
                    self.check(alt.get("expected_class") in EXPECTED_CLASS_COUNTS,
                               f"{vid}: alternate expected_class invalid")
                    self.check(bool(alt.get("diagnostic")), f"{vid}: alternate diagnostic missing")
                setup = variant.get("setup_profile")
                self.check(setup in SETUP_IDS, f"{vid}: unknown setup_profile {setup}")
                binding = variant.get("binding_profile")
                self.check(binding == "BND-AGREE" or
                           re.fullmatch(r"BND-CHANGED-\d{2}", binding or "") or
                           binding in {item.get("id") for item in fixtures.get("refresh", {}).get("binding_refusals", [])},
                           f"{vid}: unknown binding_profile {binding}")
                native = variant.get("native_profile")
                native_failure_ids = {item.get("id") for item in fixtures.get("refresh", {}).get("native_failure_profiles", [])}
                self.check(native in SPECIAL_NATIVE or native in native_failure_ids,
                           f"{vid}: unknown native_profile {native}")

        self.check(not (seen_cases - set(EXPECTED_CASE_IDS)), "unexpected supplemental cases")
        self.check(not (seen_variants & predecessor_variant_ids), "supplemental/predecessor ID collision")

        family_counts = Counter(case.get("family") for case in cases)
        self.check(dict(family_counts) == EXPECTED_FAMILY_COUNTS,
                   f"family counts {dict(family_counts)} != {EXPECTED_FAMILY_COUNTS}")
        class_counts = Counter(variant.get("expected_class") for variant in variants)
        self.check(dict(class_counts) == EXPECTED_CLASS_COUNTS,
                   f"expected-class counts {dict(class_counts)} != {EXPECTED_CLASS_COUNTS}")
        self.check(inventory.get("counts", {}).get("by_family") == EXPECTED_FAMILY_COUNTS,
                   "inventory by_family counts disagree with frozen values")
        self.check(inventory.get("counts", {}).get("by_expected_class") == EXPECTED_CLASS_COUNTS,
                   "inventory by_expected_class counts disagree with frozen values")
        self.check(inventory.get("counts", {}).get("conditional_alternate_variants") == 8,
                   "inventory conditional alternate count must be 8")

        # v1 stable-ID accounting.
        if self.v1_input is not None:
            v1_inventory_path = self.v1_input / "inventory.json"
            self.check(v1_inventory_path.is_file(), "v1 inventory snapshot is missing")
            if v1_inventory_path.is_file():
                v1_inventory = self.strict_json(v1_inventory_path)
                v1_variant_ids = {x.get("variant_id") for c in v1_inventory.get("cases", [])
                                  for x in c.get("variants", [])}
                self.check(len(v1_variant_ids) == 51, "v1 inventory must contain 51 variant IDs")
                self.check(v1_variant_ids <= seen_variants, "not all v1 variant IDs are carried")
                self.check(seen_variants - v1_variant_ids == {"E3RA-R3.V10-CLIENT-CURRENTNESS-THROW"},
                           "v2 must add exactly R3.V10 and no other variant ID")

        # Fixture structures and cross-references.
        refresh = fixtures.get("refresh", {})
        core = refresh.get("verification_core", {})
        for key in ("record", "binding", "currentness"):
            item = core.get(key, {})
            self.check(item.get("required_in_positive_modes") ==
                       ["REUSE_CURRENT_PUBLICATION", "CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL"],
                       f"refresh verification core {key} must be required in both positive modes")
        self.check(core.get("setup", {}).get("required_in_positive_modes") == [],
                   "setup read must not be required for a positive refresh")
        self.check(core.get("setup", {}).get("optional") is True,
                   "setup read must be optional")
        modes = refresh.get("mode_requirements", {})
        self.check(set(modes) == {"REUSE_CURRENT_PUBLICATION", "CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL"},
                   "refresh must define exactly the two positive modes")
        self.check(refresh.get("positive_modes") ==
                   ["REUSE_CURRENT_PUBLICATION", "CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL"],
                   "positive modes must be the two frozen modes")
        publication = refresh.get("publication_rule", {})
        self.check(publication.get("exactly_one_live_publication_at_settlement") is True,
                   "publication rule must require exactly one live publication")
        self.check(publication.get("overlap_forbidden") is True, "publication overlap must be forbidden")
        self.check(publication.get("duplicate_forbidden") is True, "duplicate publication must be forbidden")
        self.check("never before" in refresh.get("order_rule", ""),
                   "order rule must place settlement after verification/close")
        self.check(refresh.get("startup_drain_required_for_refresh") is False,
                   "refresh must not require a startup drain")
        gate_ids = {g.get("id") for g in refresh.get("race_gates", [])}
        self.check("G-REFRESH-BINDING" in gate_ids, "G-REFRESH-BINDING must be a refresh race gate")
        self.check("G-REFRESH-CONNECT" not in gate_ids, "G-REFRESH-CONNECT must not be required")
        self.check("G-REFRESH-VERIFY" not in gate_ids, "G-REFRESH-VERIFY must not be required")

        combos = refresh.get("nullable_setup_combinations", [])
        self.check(len(combos) == 4, "refresh must define exactly four nullable setup combinations")
        self.check(len({item.get("id") for item in combos}) == 4, "nullable setup IDs must be unique")
        self.check([(item.get("definition"), item.get("receipt")) for item in combos] ==
                   [("present", "present"), ("null", "present"), ("present", "null"), ("null", "null")],
                   "nullable setup combinations must cover all four present/null pairs")
        transition = refresh.get("setup_transition", {})
        combo_ids = {item.get("id") for item in combos}
        self.check(transition.get("initial") in combo_ids and transition.get("refresh") in combo_ids,
                   "setup transition must reference existing combinations")
        binding_changes = refresh.get("binding_changed_positions", [])
        self.check(len(binding_changes) == 12, "refresh must define twelve binding changes")
        self.check([item.get("index") for item in binding_changes] == list(range(1, 13)),
                   "binding change indices must be 1..12")
        self.check([item.get("coordinate") for item in binding_changes] == COORDINATES,
                   "binding change coordinates must follow the frozen twelve-coordinate order")
        self.check(len({item.get("alias") for item in binding_changes}) == 12,
                   "binding change aliases must be unique")
        refusals = refresh.get("binding_refusals", [])
        self.check([item.get("id") for item in refusals] ==
                   ["BND-UNAVAILABLE", "BND-DENIED", "BND-THROW"],
                   "binding refusals must be unavailable/denied/throw")
        native_ids = {item.get("id") for item in refresh.get("native_failure_profiles", [])}
        self.check(len(native_ids) == 10, "refresh must define ten native failure profiles")
        self.check("R-NAT-CLIENT-CURRENTNESS-THROW" in native_ids,
                   "refresh must define the currentness throw profile")
        currentness = {item.get("id"): item for item in refresh.get("currentness_outcomes", [])}
        self.check(set(currentness) == {"CUR-TRUE", "CUR-FALSE", "CUR-THROW"},
                   "currentness outcomes must be true/false/throw")
        self.check(currentness.get("CUR-THROW", {}).get("positive") is False,
                   "currentness throw must not be positive")
        self.check(len(refresh.get("record_mutations", [])) == 3,
                   "refresh must define three record mutations")

        thrown = fixtures.get("thrown_opens", {})
        master_throw = thrown.get("master_throw", {})
        self.check(master_throw.get("target_disposition") == "HELD_TRANSFER_UNKNOWN",
                   "master throw must freeze HELD_TRANSFER_UNKNOWN")
        self.check(master_throw.get("target_close_required") is False,
                   "master throw target close must not be required")
        self.check(master_throw.get("target_close") == "OPTIONAL_DIAGNOSTIC",
                   "master throw target close must be an optional diagnostic")
        client_throw = thrown.get("client_throw", {})
        self.check(client_throw.get("client_disposition") == "CLIENT_CUSTODY_UNKNOWN",
                   "client throw must freeze CLIENT_CUSTODY_UNKNOWN")
        self.check(client_throw.get("master_close") == "REQUIRED_CORE",
                   "client throw Master close must be required core")
        self.check(client_throw.get("master_close_safe") is True,
                   "client throw Master close must be adjudicated safe")
        self.check(client_throw.get("client_close") == "NOT_REQUIRED_NO_PUBLIC_HANDLE",
                   "client throw must not require a fabricated Client close")
        self.check(len(thrown.get("master_close_outcomes", [])) == 4,
                   "master close outcomes must cover true/false/throw/pending-true")
        self.check(len(thrown.get("target_optional_close", [])) == 3,
                   "target optional close must cover not-entered/unit/throw")

        presentation = fixtures.get("presentation_admission", {})
        self.check(presentation.get("ui_command_only") is True,
                   "LocalSetupController must be a UI command surface")
        self.check(presentation.get("mutation_rechecks_retained_native_action") is True,
                   "UI mutation must recheck the retained native action")
        self.check(presentation.get("automatic_reconnect_unlocks_private_presentation") is False,
                   "automatic reconnect must not unlock private presentation")
        self.check(presentation.get("explicit_resume_action") == "resumePresentation()",
                   "explicit presentation resume action must be resumePresentation()")
        self.check(presentation.get("resume_grants_native_authority") is False,
                   "presentation resume must not grant native authority")
        self.check(presentation.get("resume_grants_employee_session") is False,
                   "presentation resume must not grant an employee session")
        self.check(presentation.get("lock_cancels_native_work") is False,
                   "lockPresentation must not cancel native work")
        self.check(presentation.get("lock_closes_master") is False,
                   "lockPresentation must not close the Master")
        self.check(presentation.get("inspect_original_company_creates_on_missing_files") is False,
                   "inspectOriginalCompany must not create on missing files")
        self.check(presentation.get("retiring_or_closed_refusal") is True,
                   "retiring/closed presentation must refuse or stay locked")
        self.check(presentation.get("test_setters_allowed") is False,
                   "test setters must not be allowed")
        self.check(presentation.get("private_state_injection_allowed") is False,
                   "private-state injection must not be allowed")

        provisioner = fixtures.get("provisioner", {})
        self.check(provisioner.get("scope") == "SEPARATE_HOLDER_ONE_OWNER_REGRESSION",
                   "provisioner scope must be the separate holder regression")
        self.check(provisioner.get("simultaneous_master_client_required") is False,
                   "provisioner must not require a simultaneous Master/Client")
        self.check(bool(provisioner.get("binding_obligation")),
                   "provisioner binding obligation must be stated")
        open_result = provisioner.get("open_result", {})
        self.check(open_result.get("suspend") is True, "openProvisioner must be suspend")
        self.check("Opened(provisioner: LocalProvisioner)" == open_result.get("opened"),
                   "openProvisioner Opened shape must be declared")
        self.check("Unavailable(reason: SelfOwnedInstallationFailureV1)" == open_result.get("unavailable"),
                   "openProvisioner Unavailable shape must be declared")
        inspection = provisioner.get("inspection", {})
        self.check(inspection.get("method") == "suspend inspect()",
                   "provisioner inspection method must be suspend inspect()")
        self.check("Enrolled(company, originalAction?, originalGrantRetained)" in inspection.get("values", []),
                   "provisioner inspection must declare Enrolled")
        self.check("Unenrolled" in inspection.get("values", []),
                   "provisioner inspection must declare Unenrolled")
        self.check("FoundingPending(action)" in inspection.get("values", []),
                   "provisioner inspection must declare FoundingPending")
        self.check(bool(provisioner.get("positive_holder_requirements")),
                   "provisioner positive holder requirements must be stated")
        self.check(bool(provisioner.get("non_positive_holder")),
                   "provisioner non-positive holder consequence must be stated")
        self.check(bool(provisioner.get("non_positive_holder", {}).get("required_core")),
                   "provisioner non-positive holder required core must be stated")
        self.check(provisioner.get("required_owners") == ["PROVISIONER"],
                   "provisioner required owners must be the provisioner only")
        denial_methods = {item.get("id") for item in provisioner.get("denial_methods", [])}
        self.check(denial_methods == {"PROV-DENY-ISSUANCE", "PROV-DENY-HEAD-ISSUANCE"},
                   "provisioner denial methods must be the two declared operations")
        prof_ids = {item.get("id") for item in provisioner.get("profiles", [])}
        self.check(len(prof_ids) == 9, "provisioner must define nine profiles")
        self.check(prof_ids == {
            "PROV-NORMAL", "PROV-DENY-ISSUANCE-THROW", "PROV-DENY-HEAD-ISSUANCE-THROW",
            "PROV-CLOSE-HELD-UNIT", "PROV-CLOSE-THROW", "PROV-CLOSE-HELD-THROW",
            "PROV-LATE-NORMAL", "PROV-LATE-DENY-THROW", "PROV-LATE-CLOSE-THROW",
        }, "provisioner profile set changed")

        forbidden = fixtures.get("forbidden_effects", [])
        self.check(len(forbidden) >= 20, "forbidden_effects list is unexpectedly short")
        self.check(len({item.get("id") for item in forbidden}) == len(forbidden),
                   "forbidden effect IDs must be unique")
        forbidden_ids = {item.get("id") for item in forbidden}
        for required in ("DUPLICATE-PUBLICATION", "PUBLISH-WITHOUT-ACCOUNTED-WITHDRAWAL",
                         "CLAIM-CURRENTNESS-FROM-THROW", "USE-STARTUP-ONLY-GATE-FOR-REFRESH"):
            self.check(required in forbidden_ids, f"forbidden_effects missing {required}")
        public = set(fixtures.get("public_api_surface", []))
        for required in ("reopenRetainedMaster", "refreshOriginalStatus", "openTarget",
                         "materialAtOpen", "coordinates", "readOriginalNativeBinding",
                         "openMaster", "readOriginalSetup", "connectClient", "publishClient",
                         "withdrawClient", "requestRetirement", "openProvisioner",
                         "denyNewIssuance", "denyHeadIssuance", "quiesceAndClose", "isCurrent",
                         "inspectOriginalCompany", "lockPresentation", "resumePresentation",
                         "inspect", "inspectCompanyAuthority", "readOriginalCompanyAndHeadAction"):
            self.check(required in public, f"public API surface missing {required}")

        # Refresh positive/negative coverage.
        r1 = next(case for case in cases if case.get("case_id") == "E3RA-R1")
        r1_setups = [variant.get("setup_profile") for variant in r1["variants"]]
        self.check(all(combo in r1_setups for combo in combo_ids),
                   "R1 must include all four nullable combinations")
        self.check(transition.get("id") in r1_setups, "R1 must include the changed-combination transition")
        r1_v05 = next(variant for variant in r1["variants"] if variant["variant_id"].startswith("E3RA-R1.V05"))
        self.check("SETUP_READ" in r1_v05.get("optional_observations", []),
                   "R1.V05 must treat the setup read as optional")
        self.check("FRESH-NULLABLE-READ-NOT-EXERCISED" in r1_v05.get("conditional_diagnostics", []),
                   "R1.V05 must record the unentered nullable-read diagnostic")

        r2 = next(case for case in cases if case.get("case_id") == "E3RA-R2")
        changed = [variant.get("binding_profile") for variant in r2["variants"]
                   if str(variant.get("binding_profile", "")).startswith("BND-CHANGED-")]
        self.check(len(changed) == 12, f"R2 must include 12 binding changes, got {len(changed)}")
        for index, coordinate in enumerate(COORDINATES, start=1):
            expected = f"BND-CHANGED-{index:02d}"
            self.check(expected in changed, f"R2 missing binding change {expected} ({coordinate})")
        self.check({"BND-UNAVAILABLE", "BND-DENIED", "BND-THROW"} <=
                   {variant.get("binding_profile") for variant in r2["variants"]},
                   "R2 must include all three binding refusals")
        self.check(all("BINDING_READ" in variant.get("required_observations", [])
                       for variant in r2["variants"]),
                   "R2 must require the retained-binding read in every variant")

        r3 = next(case for case in cases if case.get("case_id") == "E3RA-R3")
        self.check(len(r3["variants"]) == 10, "R3 must have 10 variants")
        r3_ids = {variant["variant_id"] for variant in r3["variants"]}
        self.check("E3RA-R3.V10-CLIENT-CURRENTNESS-THROW" in r3_ids,
                   "R3 must include the currentness throw variant")
        r3_conditional = [variant for variant in r3["variants"]
                          if variant.get("alternate_outcomes")]
        self.check(len(r3_conditional) == 8, "R3 must have 8 conditional boundary variants")
        for variant in r3_conditional:
            expected_diag = ("SETUP-READ-NOT-EXERCISED"
                             if variant["variant_id"].startswith("E3RA-R3.V09")
                             else "BOUNDARY-NOT-EXERCISED")
            self.check(variant["alternate_outcomes"][0].get("diagnostic") == expected_diag,
                       f"{variant['variant_id']}: conditional diagnostic must be {expected_diag}")
            self.check(variant["alternate_outcomes"][0].get("expected_class") == "REFRESH_SAME_ORIGINAL",
                       f"{variant['variant_id']}: alternate must be REFRESH_SAME_ORIGINAL")
        for vid in ("E3RA-R3.V06-CLIENT-STALE", "E3RA-R3.V10-CLIENT-CURRENTNESS-THROW"):
            variant = next(x for x in r3["variants"] if x["variant_id"] == vid)
            self.check(variant.get("alternate_outcomes") == [], f"{vid}: currentness failure must be unconditional")
            self.check("CURRENTNESS_OBSERVED" in variant.get("required_observations", []),
                       f"{vid}: currentness observation must be required")

        r4 = next(case for case in cases if case.get("case_id") == "E3RA-R4")
        for variant in r4["variants"]:
            self.check("G-REFRESH-BINDING" in variant.get("gates", []) or
                       "RECORD_READ" in variant.get("required_observations", []),
                       f"{variant['variant_id']}: R4 must use G-REFRESH-BINDING or the record read")
            self.check("G-STARTUP-DRAIN" not in variant.get("gates", []),
                       f"{variant['variant_id']}: startup drain must not be required")
        r5 = next(case for case in cases if case.get("case_id") == "E3RA-R5")
        r5_v01 = next(x for x in r5["variants"] if x["variant_id"].startswith("E3RA-R5.V01"))
        self.check("G-REFRESH-BINDING" in r5_v01.get("gates", []),
                   "R5.V01 must hold G-REFRESH-BINDING")

        # Thrown-open cases.
        b1 = next(case for case in cases if case.get("case_id") == "E3RA-B1")
        b2 = next(case for case in cases if case.get("case_id") == "E3RA-B2")
        self.check(all(variant.get("expected_class") == "RETIRED_UNRESOLVED"
                       for variant in b1["variants"] + b2["variants"]),
                   "thrown-open cases must not claim CLOSED")
        b1_v03 = next(x for x in b1["variants"] if x["variant_id"].startswith("E3RA-B1.V03"))
        self.check(b1_v03.get("close_diagnostic") == "OPTIONAL_DIAGNOSTIC",
                   "B1.V03 target close must be optional diagnostic")
        self.check("TARGET-CLOSE-NOT-EXERCISED" in b1_v03.get("conditional_diagnostics", []),
                   "B1.V03 must record the unentered target-close diagnostic")
        for variant in b2["variants"]:
            self.check(variant.get("close_diagnostic") == "REQUIRED_CORE",
                       f"{variant['variant_id']}: B2 Master close must be required core")
        b2_v03 = next(x for x in b2["variants"] if x["variant_id"].startswith("E3RA-B2.V03"))
        self.check(b2_v03.get("master_close_outcome") == "THROW",
                   "B2.V03 must require the Master close throw")
        self.check("MASTER-CLOSE-ENTERED-THROW" in b2_v03.get("conditional_diagnostics", []),
                   "B2.V03 must record actual Master-close entry")

        # Presentation admission profiles.
        for case in cases:
            for variant in case["variants"]:
                vid = variant["variant_id"]
                if case["case_id"] in {"E3RA-R1", "E3RA-R2", "E3RA-R3", "E3RA-R4"} or vid.startswith("E3RA-R5.V01"):
                    self.check(variant.get("admission_profile") == "UI-EXPLICIT-RESUME",
                               f"{vid}: refresh admission must be UI-EXPLICIT-RESUME")
                elif vid.startswith(("E3RA-R5.V02", "E3RA-R5.V03")):
                    self.check(variant.get("admission_profile") == ("UI-RETIRED-REFUSAL" if vid.startswith("E3RA-R5.V03") else "UI-RETIRING-REFUSAL"),
                               f"{vid}: retiring/closed admission must be UI-RETIRING-REFUSAL")
                elif case["case_id"] in {"E3RA-B1", "E3RA-B2"}:
                    self.check(variant.get("admission_profile") == "UI-RETIRED-REFUSAL",
                               f"{vid}: retired admission must be UI-RETIRED-REFUSAL")

        # Provisioner cases.
        p_cases = [case for case in cases if case.get("family") == "PROVISIONER"]
        self.check(len(p_cases) == 4, "provisioner family must have 4 cases")
        for case in p_cases:
            for variant in case["variants"]:
                self.check(variant.get("provisioner_scope") == "SEPARATE_HOLDER_ONE_OWNER_REGRESSION",
                           f"{variant['variant_id']}: provisioner scope must be the separate holder")
                self.check(variant.get("provisioner_inspection") == ("OPTIONAL_DIAGNOSTIC" if case["case_id"] == "E3RA-P4" else "PROV-ENROLLED"),
                           f"{variant['variant_id']}: provisioner holder must require Enrolled inspection")
                self.check(variant.get("holder_binding_status") == ("OPENED_REQUIRED" if case["case_id"] == "E3RA-P4" else "REQUIRED_POSITIVE"),
                           f"{variant['variant_id']}: provisioner holder binding must be required")
                self.check(variant.get("blocked_status") == "NOT_APPLICABLE",
                           f"{variant['variant_id']}: holder block status must be recorded")
                self.check(("PROVISIONER_OPENED_CAPTURED" if case["case_id"] == "E3RA-P4" else "PROVISIONER_INSPECTION_ENROLLED") in variant.get("required_observations", []),
                           f"{variant['variant_id']}: provisioner inspection observation missing")
        p1 = next(case for case in p_cases if case["case_id"] == "E3RA-P1")
        p2 = next(case for case in p_cases if case["case_id"] == "E3RA-P2")
        p3 = next(case for case in p_cases if case["case_id"] == "E3RA-P3")
        p4 = next(case for case in p_cases if case["case_id"] == "E3RA-P4")
        self.check(all(v.get("denial_coverage") == "BOTH_CONFIRMED" for v in p1["variants"]),
                   "P1 must confirm both denial domains")
        self.check(all(v.get("expected_class") == "RETIRED_UNRESOLVED" for v in p2["variants"]),
                   "P2 denial throws must remain RETIRED_UNRESOLVED")
        self.check({v.get("native_profile") for v in p2["variants"]} ==
                   {"P-NAT-DENY-ISSUANCE-THROW", "P-NAT-DENY-HEAD-ISSUANCE-THROW"},
                   "P2 must cover each declared denial method throwing")
        self.check({v.get("native_profile") for v in p3["variants"]} ==
                   {"P-NAT-CLOSE-HELD-UNIT", "P-NAT-CLOSE-THROW", "P-NAT-CLOSE-HELD-THROW"},
                   "P3 must cover provisioner close unit/throw/pending-throw")
        self.check({v.get("native_profile") for v in p4["variants"]} ==
                   {"P-NAT-LATE-NORMAL", "P-NAT-LATE-DENY-THROW", "P-NAT-LATE-CLOSE-THROW"},
                   "P4 must cover late provisioner normal/denial-throw/close-throw")
        for case in (p1, p3, p4):
            for variant in case["variants"]:
                if variant.get("expected_class") == "RETIRED_CLOSED":
                    self.check(variant.get("denial_coverage") == "BOTH_CONFIRMED",
                               f"{variant['variant_id']}: CLOSED without both denials")

        # Human/machine cross-checks.
        cases_md = (self.design / "cases-addendum.md").read_text(encoding="utf-8")
        coverage_md = (self.design / "coverage-addendum.md").read_text(encoding="utf-8")
        readme = (self.design / "README.md").read_text(encoding="utf-8")
        corrections_md = (self.design / "corrections-v8.md").read_text(encoding="utf-8")
        found_case_ids = set(re.findall(r"E3RA-[RBP]\d+", cases_md))
        found_variant_ids = set(re.findall(r"E3RA-[RBP]\d+\.V\d+-[A-Z0-9_-]+", cases_md))
        self.check(found_case_ids == set(EXPECTED_CASE_IDS),
                   f"cases markdown case IDs differ: {sorted(found_case_ids)}")
        self.check(found_variant_ids == seen_variants,
                   "cases markdown variant IDs differ from inventory")
        for case in cases:
            self.check(f"### {case['case_id']}" in cases_md,
                       f"cases markdown missing heading for {case['case_id']}")
        for variant in variants:
            vid = variant["variant_id"]
            line = next((ln for ln in cases_md.splitlines() if vid in ln), "")
            self.check(bool(line), f"cases markdown missing variant row {vid}")
            if line:
                self.check(variant["expected_class"] in line,
                           f"cases markdown row {vid} does not show {variant['expected_class']}")
        for case in cases:
            self.check(case["case_id"] in coverage_md,
                       f"coverage markdown missing case {case['case_id']}")
        for ref in {ref for case in cases for ref in case.get("source_refs", [])}:
            self.check(ref in coverage_md, f"coverage markdown missing source ref {ref}")
        self.check("NOT RUN" in readme, "README must state NOT RUN")
        self.check("MERGED-ACCEPTED" in readme, "README must state the accepted v2 status")
        self.check("PROPOSED-HISTORICAL" in readme, "README must state the historical v2 status")
        self.check("FROZEN-LOCAL-PROPOSAL" in readme, "README must state the v1 status")
        for qid in ("Q-B1", "Q-B2", "Q-P2", "Q-P-OPEN", "Q-R-SETUP", "Q-R-CURRENT"):
            self.check(qid in coverage_md, f"coverage missing residual question {qid}")
        for number in range(1, 8):
            self.check(re.search(rf"## {number}\.", corrections_md),
                       f"corrections missing objection {number}")
        self.check("Stable identity" in corrections_md, "corrections must record stable IDs")
        self.check("resumePresentation" in cases_md, "cases must declare explicit presentation resume")
        self.check("inspectOriginalCompany" in cases_md, "cases must declare existing-only company inspection")
        self.check("Unavailable(reason" in cases_md, "cases must declare the provisioner refusal shape")
        self.check("Enrolled" in cases_md, "cases must declare positive provisioner inspection")
        self.check("test setter" in cases_md, "cases must forbid test setters")
        self.check("private-state injection" in cases_md, "cases must forbid private-state injection")
        self.check("Changed-expectation register" in corrections_md,
                   "corrections must record changed expectations")

        # Project focus: no personal execution policy or local machine path.
        forbidden_policy = "Publication" + " HOLD"
        local_root = "/" + "root/"
        for path in (self.design / "README.md", self.design / "coverage-addendum.md",
                     self.design / "cases-addendum.md", self.design / "corrections-v8.md",
                     self.design / "fixtures.json", self.design / "inventory.json",
                     self.design / "predecessor-pins.json", self.design / "validate.py"):
            text = path.read_text(encoding="utf-8")
            self.check(forbidden_policy not in text,
                       f"{path.name}: personal execution policy must not be a project artifact")
            self.check(local_root not in text, f"{path.name}: personal local path found")

        # Encoding/line-ending and path-collision checks.
        for path in sorted(self.design.glob("*")):
            if path.is_file() and path.name not in {"static-result.txt", "artifact-sha256.txt"}:
                data = path.read_bytes()
                self.check(b"\r\n" not in data, f"{path.name}: CRLF found")
                try:
                    data.decode("utf-8")
                except UnicodeDecodeError:
                    self.errors.append(f"{path.name}: not valid UTF-8")
                else:
                    self.passed += 1
        self.check("foundation-existing-only-startup-review-addendum-v1/" not in str(self.design),
                   "output directory must not be the v1 predecessor directory")

        # v3 bounded correction checks and exact v2 parent pins.
        reviewed = json.loads((self.design / "reviewed-corrections.json").read_text())
        self.check(reviewed.get("case_count") == 11 and reviewed.get("variant_count") == 52,
                   "supplement must preserve 11/52")
        self.check(set(reviewed.get("parent_file_pins", {})) == {
            "README.md", "corrections-v2.md", "cases-addendum.md", "coverage-addendum.md",
            "fixtures.json", "inventory.json", "predecessor-pins.json", "validate.py",
            "static-result.txt", "artifact-sha256.txt"}, "v2 parent must pin all ten files")
        for case in cases:
            for variant in case["variants"]:
                positive_core = {"RECORD_READ", "BINDING_READ", "CURRENTNESS_OBSERVED", "CURRENTNESS_TRUE"}
                if variant.get("expected_class") == "REFRESH_SAME_ORIGINAL":
                    self.check(positive_core <= set(variant.get("required_observations", [])),
                               "positive refresh must require record, binding and true currentness observations")
                if any(a.get("expected_class") == "REFRESH_SAME_ORIGINAL" for a in variant.get("alternate_outcomes", [])):
                    self.check(positive_core <= set(variant.get("alternate_required_observations", [])),
                               "positive alternate refresh must require the full observation core")
                if variant.get("admission_profile") == "UI-EXPLICIT-RESUME":
                    self.check("INSPECT_ORIGINAL_COMPANY_OBSERVED" not in variant["admission_observations"],
                               "optional inspection cannot become mandatory refresh admission")
                    self.check("INSPECT_ORIGINAL_COMPANY_OBSERVED" in variant.get("optional_admission_observations", []),
                               "optional admission observation must remain explicit")
                if case["case_id"] == "E3RA-P4":
                    self.check("PROVISIONER_OPENED_CAPTURED" in variant["required_observations"] and not {"PROVISIONER_INSPECTION_ENROLLED", "COMPANY_AUTHORITY_INSPECTION_RECORDED"} & set(variant["required_observations"]),
                               "late owner requires capture, not authority inspection")
                    self.check("COMPANY_AUTHORITY_INSPECTION_RECORDED" in variant["optional_observations"],
                               "actual optional authority observation remains separately reportable")
        self.check("unordered except for actual resource dependencies" in refresh["order_rule"],
                   "no global observations-before-close order")
        self.check("never delay denial/close" in fixtures["provisioner"]["late_inspection_rule"],
                   "late inspection cannot precede mandatory ingress protection")

        validate_v4_contract(self, fixtures, inventory, self.strict_json(self.design / "reviewed-corrections.json"))

        validate_v5_contract(self, fixtures, inventory, self.strict_json(self.design / "reviewed-corrections.json"))

        validate_v6_contract(self, fixtures, inventory, self.strict_json(self.design / "reviewed-corrections.json"))
        validate_v8_contract(self, fixtures, inventory, self.strict_json(self.design / "reviewed-corrections.json"))

        # Artifact hash file.
        hash_file = self.design / "artifact-sha256.txt"
        artifact_listed = set()
        if hash_file.is_file():
            for line in hash_file.read_text(encoding="utf-8").splitlines():
                line = line.strip()
                if not line:
                    continue
                parts = line.split()
                if len(parts) != 2:
                    self.errors.append(f"artifact-sha256.txt: malformed line {line!r}")
                    continue
                digest, name = parts
                candidate = self.design / name
                if not candidate.is_file():
                    self.errors.append(f"artifact-sha256.txt: missing file {name}")
                    continue
                actual = hashlib.sha256(candidate.read_bytes()).hexdigest()
                self.check(actual == digest, f"artifact hash mismatch for {name}")
                artifact_listed.add(name)
            if artifact_listed:
                expected_names = {p.name for p in self.design.glob("*")
                                  if p.is_file() and p.name != "artifact-sha256.txt"}
                self.check(artifact_listed == expected_names,
                           "artifact-sha256.txt must list every frozen artifact except itself")

        # Expected report.
        self.talk(f"accepted main: {accepted_main[:12]} (head {accepted_head[:12]})")
        self.talk(f"predecessor pins: 10 immutable; 7 accepted v2; 7 historical v2; 9 v1 addendum")
        self.talk(f"predecessor effective inventory: {len(predecessor_case_ids)} cases / "
                  f"{len(predecessor_variant_ids)} variants; no E3RA collision")
        self.talk(f"supplemental inventory: {len(cases)} cases / {len(variants)} variants; all NOT RUN")
        self.talk(f"expected classes: {dict(sorted(class_counts.items()))}")
        self.talk(f"conditional alternates: {inventory.get('counts', {}).get('conditional_alternate_variants')} (8 positive; 5 unresolved withdrawn)")
        self.talk(f"nullable refresh combinations: {len(combos)} + transition")
        self.talk(f"binding one-position changes: {len(changed)}; refusals: {len(refusals)}")
        self.talk("thrown-open: Master throw 3, Client throw 3; no CLOSED claim")
        self.talk("provisioner: normal 1, denial throws 2, close outcomes 3, late 3; separate holder")
        self.talk(f"checks passed: {self.passed}")

        if self.warnings:
            for warning in self.warnings:
                print(f"WARNING: {warning}")
        if self.errors:
            for error in self.errors:
                print(f"ERROR: {error}")
            print(f"ERRORS={len(self.errors)} WARNINGS={len(self.warnings)}")
            return 1
        print(f"ERRORS=0 WARNINGS={len(self.warnings)}")
        return 0


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--design", type=Path,
                        default=Path(__file__).resolve().parent,
                        help="directory containing the frozen addendum artifacts")
    parser.add_argument("--repo", type=Path, default=Path.cwd(),
                        help="Git repository used to read pinned predecessor design files")
    parser.add_argument("--inputs", type=Path, default=None,
                        help="optional predecessor snapshot directory")
    parser.add_argument("--v1-input", type=Path, default=None,
                        help="optional v1 addendum snapshot directory")
    args = parser.parse_args()
    validator = Validator(
        args.design.resolve(),
        args.repo.resolve(),
        args.inputs.resolve() if args.inputs else None,
        args.v1_input.resolve() if args.v1_input else None,
    )
    return validator.run()


if __name__ == "__main__":
    sys.exit(main())
