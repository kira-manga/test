#!/usr/bin/env python3
"""Local post-freeze metadata assembler. Does not execute POS code or test designs."""
from __future__ import annotations

import argparse
import collections
import csv
import hashlib
import io
import json
import os
from pathlib import Path
import re
import sys


SCHEMA = "independent-execution-traceability/v1"
RESULT_SCHEMA = "independent-execution-result/v1"
OWNER_SCHEMA = "independent-execution-owners/v1"
QA_ROOT = Path(__file__).resolve().parents[2]
OUTPUT = QA_ROOT / "executions/traceability-v1"
PINNED_MANIFESTS = {
    "auth-v1": "697f7732ac1b6f24bf7b854b9f605d3cf2b2c48c32b50db2285219fbe5f52018",
    "commerce-v1": "45b4e5cdf94f73fb51726acacfe96f742ca4a61d167ad425d5637a277a2eec0d",
    "scope-v1": "cb924bdf1c216bdcd8508044ad9e715b550ef3098356a58bd28263da6d1441bf",
}
CASE_FILES = {"auth-v1": "cases.json", "commerce-v1": "cases.json", "scope-v1": "resilience-cases.json"}
HASH_RE = re.compile(r"^[a-f0-9]{64}$")
RESULT_STATUSES = {"PASS", "FAIL", "PARTIAL", "BLOCKED", "NOT_RUN", "ERROR"}


def digest(data):
    return hashlib.sha256(data).hexdigest()


def json_bytes(value):
    return (json.dumps(value, ensure_ascii=False, indent=2, sort_keys=True) + "\n").encode()


def pointer(*parts):
    return "".join("/" + str(p).replace("~", "~0").replace("/", "~1") for p in parts)


def resolve_pointer(document, ptr):
    if ptr == "":
        return document
    if not ptr.startswith("/"):
        raise ValueError("JSON pointer must start with /")
    value = document
    for part in ptr[1:].split("/"):
        part = part.replace("~1", "/").replace("~0", "~")
        value = value[int(part)] if isinstance(value, list) else value[part]
    return value


def blank_execution():
    return {
        "execution_status": "NOT_RUN", "hardware_status": "NOT_VERIFIED",
        "run_refs": [], "tested_revision": "", "tested_source_manifest": "",
        "actual_evidence": "", "observed_result": "", "execution_environment": "",
    }


def aggregate(statuses):
    """Never infer complete assertion/case/requirement acceptance from slices."""
    statuses = set(statuses)
    if "FAIL" in statuses:
        return "FAIL"
    if "ERROR" in statuses:
        return "ERROR"
    if statuses & {"PASS", "PARTIAL"}:
        return "PARTIAL"
    if "BLOCKED" in statuses:
        return "BLOCKED"
    return "NOT_RUN"


def central_status(row):
    return "DEFERRED_OWNER_GATE" if row.get("classification") in {"MIXED", "CENTRAL_ONLY"} or row.get("central_deferred_obligations") else "NOT_APPLICABLE"


class Frozen:
    def __init__(self, root):
        self.root = root
        self.documents = {}
        self.files = {}
        self.freezes = []
        for freeze_id, expected_hash in PINNED_MANIFESTS.items():
            base = root / "freezes" / freeze_id
            raw = (base / "FREEZE-MANIFEST.json").read_bytes()
            if digest(raw) != expected_hash:
                raise ValueError(f"Pinned freeze manifest changed: {freeze_id}")
            manifest = json.loads(raw)
            if manifest["freeze_id"] != freeze_id:
                raise ValueError("Freeze identity mismatch")
            items = []
            for entry in manifest["files"]:
                rel = Path(entry["path"])
                if rel.is_absolute() or ".." in rel.parts:
                    raise ValueError("Unsafe frozen file path")
                path = base / rel
                if path.is_symlink():
                    raise ValueError("Frozen input may not be a symlink")
                data = path.read_bytes()
                if len(data) != entry["bytes"] or digest(data) != entry["sha256"]:
                    raise ValueError(f"Frozen input bytes/hash mismatch: {path}")
                item = {"path": str(path.relative_to(root)), "bytes": len(data), "sha256": digest(data)}
                items.append(item)
                self.files[(freeze_id, str(rel))] = item
                if path.suffix == ".json":
                    self.documents[(freeze_id, str(rel))] = json.loads(data)
            self.freezes.append({
                "freeze_id": freeze_id, "designer": manifest["designer"],
                "manifest_ref": {"path": str((base / "FREEZE-MANIFEST.json").relative_to(root)), "bytes": len(raw), "sha256": digest(raw)},
                "files": items, "all_file_bytes_and_hashes_verified": True,
                "frozen_at_utc": manifest["frozen_at_utc"],
                "source_status_preserved": manifest.get("source_status_preserved", ""),
                "authority": "Lead freeze manifest; stale draft/NOT_EXECUTED text is retained without alteration.",
            })
        self.designers = {f["freeze_id"]: f["designer"] for f in self.freezes}

    def doc(self, freeze, name):
        return self.documents[(freeze, name)]

    def ref(self, freeze, name, *parts):
        ptr = pointer(*parts)
        resolve_pointer(self.doc(freeze, name), ptr)
        item = self.files[(freeze, name)]
        return {"path": item["path"], "sha256": item["sha256"], "json_pointer": ptr}


def apply_ownership(cases, owners):
    if owners and (owners.get("schema") != OWNER_SCHEMA or owners.get("approved_by") != "/root"):
        raise ValueError("Owner mapping requires recognized schema and explicit lead approval metadata")
    known = {c["case_key"] for c in cases}
    overrides = owners.get("case_overrides", {})
    if set(overrides) - known:
        raise ValueError("Owner map references unknown cases")
    for c in cases:
        mapping = dict(owners.get("suite_defaults", {}).get(c["freeze_id"], {}))
        mapping.update(overrides.get(c["case_key"], {}))
        implementers = mapping.get("implementers", ["UNKNOWN"])
        if not isinstance(implementers, list) or not implementers or any(not isinstance(v, str) or not v for v in implementers):
            raise ValueError("Implementers must be a nonempty list of identities")
        c["implementers"] = sorted(set(implementers))
        c["executor"] = mapping.get("executor", "UNKNOWN")
        c["ownership_status"] = "CASE_MAPPING_APPROVED" if c["case_key"] in overrides else "COMPONENT_REGISTER_ONLY_CASE_APPLICABILITY_UNREVIEWED" if owners else "UNKNOWN"
        c["component_ids"] = mapping.get("component_ids", [])


def build(root=QA_ROOT, owners=None):
    owners = owners or {}
    frozen = Frozen(root)
    cases, assertions, oracles, variants, boundary_targets = [], [], [], [], []
    for freeze_id, filename in CASE_FILES.items():
        doc = frozen.doc(freeze_id, filename)
        for ci, source in enumerate(doc["cases"]):
            key = freeze_id + ":" + source["case_id"]
            fields = {name: frozen.ref(freeze_id, filename, "cases", ci, name) for name in source}
            c = {
                "case_key": key, "case_id": source["case_id"], "family_id": source.get("family_id", ""),
                "freeze_id": freeze_id, "freeze_manifest_sha256": PINNED_MANIFESTS[freeze_id],
                "designer": frozen.designers[freeze_id], "title": source["title"],
                "scenario_ids": source["scenario_ids"], "gate_ids": source.get("gate_ids", source.get("engineering_gate_ids", [])),
                "source_requirements": source.get("source_requirements", source.get("requirements", [])),
                "frozen_case_ref": frozen.ref(freeze_id, filename, "cases", ci), "frozen_field_refs": fields,
                "frozen_classification": source.get("classification", "NOT_CLASSIFIED_AT_CASE_LEVEL"),
                "frozen_layers": source.get("test_layers", [source["layer"]] if "layer" in source else []),
                "frozen_source_status": source.get("execution_status", source.get("status", "")),
                "central_phase_status": "DEFERRED_OWNER_GATE",
                "central_scope_rule": "Global central work is held. This is not a deferral of any mandatory local case obligation; consult frozen coverage_limit/scope/central_deferred_obligations.",
                "assertion_keys": [], "supplementary_oracle_keys": [], "variant_keys": [], "boundary_target_keys": [],
                "variant_inventory_status": "EXECUTOR_APPLICABILITY_AND_BOUNDARY_MAPPING_REQUIRED",
                "completeness_review_status": "NOT_REVIEWED_NO_AUTOMATIC_PASS",
                **blank_execution(),
            }
            assertion_field = "observable_assertions" if freeze_id == "scope-v1" else "assertions"
            for ai, authored in enumerate(source[assertion_field]):
                akey = key + pointer(assertion_field, ai)
                expectation = authored["expected"] if isinstance(authored, dict) else authored
                a = {
                    "assertion_key": akey, "case_key": key, "freeze_id": freeze_id,
                    "frozen_assertion_id": authored.get("assertion_id", "") if isinstance(authored, dict) else "",
                    "array_index_zero_based": ai, "expected_verbatim": expectation,
                    "frozen_ref": frozen.ref(freeze_id, filename, "cases", ci, assertion_field, ai),
                    "reference_kind": "AUTHORED_EXPLICIT_ASSERTION_ARRAY_ENTRY",
                    "id_note": "Working key is an address, not a newly authored test ID. Empty frozen_assertion_id means the frozen entry has no ID.",
                    **blank_execution(),
                }
                assertions.append(a)
                c["assertion_keys"].append(akey)
            for name in ("numeric_expected", "rejected_operation_assertion", "historical_assertion", "rejection_oracle"):
                if name not in source:
                    continue
                entries = list(source[name].items()) if isinstance(source[name], dict) else [(None, source[name])]
                for subkey, value in entries:
                    parts = (name,) if subkey is None else (name, subkey)
                    okey = key + pointer(*parts)
                    oracles.append({"oracle_key": okey, "case_key": key, "kind": name, "value_verbatim": value,
                                    "frozen_ref": frozen.ref(freeze_id, filename, "cases", ci, *parts), **blank_execution()})
                    c["supplementary_oracle_keys"].append(okey)
            if freeze_id == "auth-v1":
                for vi, value in enumerate(source["variants"]):
                    vkey = key + pointer("variants", vi)
                    variants.append({"variant_key": vkey, "case_key": key, "kind": "AUTH_AUTHORED_CASE_VARIANT",
                                     "frozen_variant_id": value["variant_id"], "value_verbatim": value,
                                     "frozen_ref": frozen.ref(freeze_id, filename, "cases", ci, "variants", vi)})
                    c["variant_keys"].append(vkey)
            if freeze_id == "commerce-v1":
                for vi, value in enumerate(source["specific_variants"]):
                    vkey = key + pointer("specific_variants", vi)
                    variants.append({"variant_key": vkey, "case_key": key, "kind": "COMMERCE_AUTHORED_SPECIFIC_VARIANT",
                                     "frozen_variant_id": value.get("name", ""), "value_verbatim": value,
                                     "frozen_ref": frozen.ref(freeze_id, filename, "cases", ci, "specific_variants", vi)})
                    c["variant_keys"].append(vkey)
                for bi, value in enumerate(source["per_command_variant_targets"]):
                    bkey = key + pointer("per_command_variant_targets", bi)
                    boundary_targets.append({"boundary_target_key": bkey, "case_key": key, "value_verbatim": value,
                                             "frozen_ref": frozen.ref(freeze_id, filename, "cases", ci, "per_command_variant_targets", bi),
                                             "variant_keys": ["commerce-v1:shared:" + v for v in value["required_variants"]],
                                             "actual_atomic_boundary_mapping": "", "mapping_status": "NOT_BOUND_NOT_EXECUTED"})
                    c["boundary_target_keys"].append(bkey)
                c["shared_variant_library_ref"] = frozen.ref("commerce-v1", "variant-matrix.json")
                c["shared_variant_application_rule_ref"] = frozen.ref("commerce-v1", "variant-matrix.json", "application")
                c["baseline_variant_key"] = "commerce-v1:shared:V-VALID"
            cases.append(c)
    for vid, value in frozen.doc("commerce-v1", "variant-matrix.json")["variants"].items():
        variants.append({"variant_key": "commerce-v1:shared:" + vid, "case_key": "", "kind": "COMMERCE_SHARED_VARIANT_DEFINITION",
                         "frozen_variant_id": vid, "value_verbatim": value,
                         "frozen_ref": frozen.ref("commerce-v1", "variant-matrix.json", "variants", vid)})
    apply_ownership(cases, owners)
    case_by_key = {c["case_key"]: c for c in cases}
    auth = frozen.doc("auth-v1", "cases.json")
    coverage = frozen.doc("commerce-v1", "coverage.json")
    coverage_by_scenario = {s["scenario_id"]: i for i, s in enumerate(coverage["coverage"])}
    requirement_tables = {"scenarios": [], "features": [], "gates": []}
    specs = (("scenarios", "SCENARIO", "traceability.json", "scenarios", "scenario_id"),
             ("features", "FEATURE", "feature-register.json", "features", "feature_id"),
             ("gates", "GATE", "feature-register.json", "engineering_gates", "gate_id"))
    links = {}
    for table, kind, filename, array, id_field in specs:
        for i, source in enumerate(frozen.doc("scope-v1", filename)[array]):
            rid = source[id_field]
            rkey = kind + ":" + rid
            r = {
                "requirement_key": rkey, "requirement_id": rid, "kind": kind,
                "classification": source["classification"], "designer": "/root/qa_scope",
                "source_requirements": source.get("requirements", [source["source"]] if "source" in source else []),
                "frozen_ref": frozen.ref("scope-v1", filename, array, i),
                "frozen_field_refs": {name: frozen.ref("scope-v1", filename, array, i, name) for name in source},
                "local_obligations_verbatim": source["local_obligations"],
                "central_deferred_obligations_verbatim": source["central_deferred_obligations"],
                "assigned_areas": source["assigned_areas"],
                "local_applicable": source.get("local_applicable", source["classification"] != "CENTRAL_ONLY"),
                "central_status": central_status(source), "case_keys": [],
                "implementers": ["UNKNOWN"], "executors": [], "case_linkage_is_execution_or_complete_coverage": False,
                "completeness_review_status": "NOT_REVIEWED_NO_AUTOMATIC_PASS", **blank_execution(),
            }
            for name in ("name", "label", "trigger", "required_observable_result", "required_checks_verbatim", "required_layers", "required_platform_roles", "network_failure_profiles", "required_variants", "feature_ids", "scenario_ids", "engineering_gate_ids", "task_ids", "required_when"):
                if name in source:
                    r[name] = source[name]
            requirement_tables[table].append(r)
            if kind == "FEATURE":
                continue
            for c in cases:
                case_field = "scenario_ids" if kind == "SCENARIO" else "gate_ids"
                if rid not in c[case_field]:
                    continue
                frozen_case_field = case_field if c["freeze_id"] != "scope-v1" or kind == "SCENARIO" else "engineering_gate_ids"
                basis_refs = [c["frozen_field_refs"][frozen_case_field]]
                if c["freeze_id"] == "auth-v1":
                    covfield = "scenario_coverage" if kind == "SCENARIO" else "gate_coverage"
                    if rid in auth[covfield]:
                        basis_refs.append(frozen.ref("auth-v1", "cases.json", covfield, rid))
                if c["freeze_id"] == "commerce-v1" and kind == "SCENARIO" and rid in coverage_by_scenario:
                    basis_refs.append(frozen.ref("commerce-v1", "coverage.json", "coverage", coverage_by_scenario[rid]))
                lkey = rkey + "->" + c["case_key"]
                links[lkey] = {
                    "link_key": lkey, "requirement_key": rkey, "case_key": c["case_key"],
                    "derivation": "FROZEN_CASE_REQUIREMENT_ID_REFERENCE", "via_requirement_keys": [], "basis_refs": basis_refs,
                    "assertion_keys": c["assertion_keys"], "supplementary_oracle_keys": c["supplementary_oracle_keys"],
                    "assertion_mapping_precision": "CASE_LEVEL_CANDIDATE_REFERENCES_NOT_PER_ASSERTION_COVERAGE",
                    "complete_coverage_claim": False,
                }
                r["case_keys"].append(c["case_key"])
    direct_lookup = {r["requirement_key"]: r for table in ("scenarios", "gates") for r in requirement_tables[table]}
    for f in requirement_tables["features"]:
        via = ["SCENARIO:" + x for x in f["scenario_ids"]] + ["GATE:" + x for x in f["engineering_gate_ids"]]
        for rkey in via:
            if rkey not in direct_lookup:
                raise ValueError(f"Unknown feature requirement reference: {rkey}")
            for ckey in direct_lookup[rkey]["case_keys"]:
                lkey = f["requirement_key"] + "->" + ckey
                if lkey not in links:
                    c = case_by_key[ckey]
                    links[lkey] = {
                        "link_key": lkey, "requirement_key": f["requirement_key"], "case_key": ckey,
                        "derivation": "INDIRECT_FROZEN_FEATURE_TO_SCENARIO_OR_GATE_TO_CASE", "via_requirement_keys": [],
                        "basis_refs": [f["frozen_ref"]], "assertion_keys": c["assertion_keys"],
                        "supplementary_oracle_keys": c["supplementary_oracle_keys"],
                        "assertion_mapping_precision": "INDIRECT_CANDIDATE_REFERENCES_NOT_FEATURE_ASSERTION_COVERAGE",
                        "complete_coverage_claim": False,
                    }
                links[lkey]["via_requirement_keys"].append(rkey)
        f["case_keys"] = sorted({links[k]["case_key"] for k in links if links[k]["requirement_key"] == f["requirement_key"]})
    for rows in requirement_tables.values():
        for r in rows:
            linked = [case_by_key[k] for k in r["case_keys"]]
            r["implementers"] = sorted({owner for c in linked for owner in c["implementers"]}) or ["UNKNOWN"]
            r["executors"] = sorted({c["executor"] for c in linked})
    profiles = []
    scope = frozen.doc("scope-v1", "resilience-cases.json")
    for field, kind, anchor in (("required_role_pairs", "ORDERED_DISTINCT_DEVICE_PHYSICAL_PAIR", "RSC-002"), ("protected_one_device_profiles", "PROTECTED_SAME_DEVICE_PROFILE", "RSC-003")):
        for i, source in enumerate(scope[field]):
            profiles.append({
                "profile_id": source.get("pair_id", "SAME-DEVICE-" + source.get("platform", "")),
                "kind": kind, "frozen_profile_id": source.get("pair_id", ""),
                "platform": source.get("platform", ""), "master": source.get("master", ""), "client": source.get("client", ""),
                "distinct_devices": source.get("distinct_devices", False), "frozen_physical_required": source.get("physical_required", None),
                "required_network_profiles": source.get("required_network_profiles", []),
                "protected_same_device_required": source.get("protected_same_device_required", False),
                "frozen_ref": frozen.ref("scope-v1", "resilience-cases.json", field, i),
                "explicit_case_anchor": "scope-v1:" + anchor,
                "applicability_note": "Anchor is not exhaustive case applicability. Preserve suite/case platform contracts; do not substitute same-device for a two-device same-platform pair.",
                **blank_execution(),
            })
    original_path = root / "requirements/original-manifest.json"
    original_bytes = original_path.read_bytes()
    result = {
        "schema": SCHEMA, "assembly_id": "traceability-v1", "assembler": "/root/qa_scope",
        "purpose": "Regenerable post-freeze execution metadata, not new independent design, POS test evidence, or acceptance.",
        "phase_transition": {"previous_role": "scope-v1 requirements-only designer; design phase CLOSED",
                             "new_role": "Traceability assembler authorized by /root after complete freeze",
                             "previous_design_manifest_sha256": PINNED_MANIFESTS["scope-v1"],
                             "design_or_freeze_edits": False, "application_source_read_by_assembler": False,
                             "application_execution": False, "central_services": False, "network": False,
                             "delegation": False, "authorizes_source_blind_design_amendment": False},
        "generator": {"path": "wiring/traceability-v1/assemble.py", "sha256": digest(Path(__file__).read_bytes())},
        "frozen_inputs": frozen.freezes,
        "original_requirement_manifest_ref": {"path": str(original_path.relative_to(root)), "sha256": digest(original_bytes), "bytes": len(original_bytes)},
        "original_requirement_manifest_verification": "Manifest bytes hashed; archived requirement contents are referenced through the unchanged frozen designs, not reinterpreted or rerun.",
        "ownership": owners,
        "policy": {
            "central_phase_status": "DEFERRED_OWNER_GATE", "physical_platform_status": "NOT_VERIFIED",
            "case_links_are_complete_coverage": False, "builds_are_case_evidence": False,
            "automatic_whole_assertion_case_or_requirement_pass": False,
            "successful_slices_roll_up_as": "PARTIAL", "failure_history": "FAIL survives later unrelated PASS/PARTIAL and source/revision changes; no latest-result-wins.",
            "scope": "All local obligations remain mandatory. CENTRAL_ONLY deferral and mixed central portions never defer local behavior.",
            "variant_expansion": "Keep authored declarations verbatim. Executors must separately freeze concrete applicable platform/layer/network/atomic-command expansions; no synthetic Cartesian run count is inferred here.",
            "frozen_reference_format": "QA-root-relative path + exact sha256 + RFC6901 json_pointer. Manifest SHA is separately pinned by freeze_id.",
            "result_identity": "Preserve run_id, attempt_id, observation_id, exact source manifest, revision, executor, environment and artifact hashes; never pool different identities into PASS.",
        },
        "cases": cases, "assertions": assertions, "supplementary_oracles": oracles,
        **requirement_tables, "requirement_case_links": [links[k] for k in sorted(links)],
        "variant_definitions": variants, "boundary_targets": boundary_targets, "platform_profiles": profiles,
        "suite_contract_refs": {
            "auth-v1": [frozen.ref("auth-v1", "cases.json", name) for name in ("execution_contract", "interpretation_rules", "not_covered_or_deferred", "owner_dependency_interpretation", "fixtures")],
            "commerce-v1": [frozen.ref("commerce-v1", name) for name in ("variant-matrix.json", "fixtures.json", "numerical-oracles.json", "ids.json", "coverage.json", "open-questions.json")],
            "scope-v1": [frozen.ref("scope-v1", "resilience-cases.json", name) for name in ("execution_contract", "scope_rules", "fixtures")],
        },
    }
    validate_inventory(result, frozen)
    result["counts"] = inventory_counts(result)
    return result


def inventory_counts(m):
    return {
        "cases": len(m["cases"]), "cases_by_freeze": dict(collections.Counter(c["freeze_id"] for c in m["cases"])),
        "explicit_assertions": len(m["assertions"]), "explicit_assertions_by_freeze": dict(collections.Counter(a["freeze_id"] for a in m["assertions"])),
        "supplementary_oracle_references_not_new_assertion_ids": len(m["supplementary_oracles"]),
        "scenarios": len(m["scenarios"]), "features": len(m["features"]), "engineering_gates": len(m["gates"]),
        "scenario_classifications": dict(collections.Counter(r["classification"] for r in m["scenarios"])),
        "feature_classifications": dict(collections.Counter(r["classification"] for r in m["features"])),
        "gate_classifications": dict(collections.Counter(r["classification"] for r in m["gates"])),
        "scenarios_with_case_anchors_not_coverage": sum(bool(r["case_keys"]) for r in m["scenarios"]),
        "local_or_mixed_gates_with_case_anchors_not_coverage": sum(r["local_applicable"] and bool(r["case_keys"]) for r in m["gates"]),
        "ordered_distinct_device_physical_pairs": sum(p["kind"] == "ORDERED_DISTINCT_DEVICE_PHYSICAL_PAIR" for p in m["platform_profiles"]),
        "protected_same_device_profiles": sum(p["kind"] == "PROTECTED_SAME_DEVICE_PROFILE" for p in m["platform_profiles"]),
        "variant_definitions": len(m["variant_definitions"]),
        "variant_definition_kinds": dict(collections.Counter(v["kind"] for v in m["variant_definitions"])),
        "commerce_authored_command_targets_not_concrete_atomic_boundaries": len(m["boundary_targets"]),
        "requirement_case_links_not_complete_coverage": len(m["requirement_case_links"]),
        "frozen_files_verified": sum(len(f["files"]) for f in m["frozen_inputs"]), "freeze_manifests_verified": len(m["frozen_inputs"]),
    }


def validate_inventory(m, frozen):
    expected = {"cases": 411, "assertions": 1403, "scenarios": 141, "features": 105, "gates": 79, "platform_profiles": 30}
    for table, count in expected.items():
        if len(m[table]) != count:
            raise ValueError(f"Inventory count changed for {table}: {len(m[table])} != {count}")
    for table, key in (("cases", "case_key"), ("assertions", "assertion_key"), ("supplementary_oracles", "oracle_key"), ("variant_definitions", "variant_key"), ("boundary_targets", "boundary_target_key"), ("platform_profiles", "profile_id")):
        values = [r[key] for r in m[table]]
        if len(values) != len(set(values)):
            raise ValueError(f"Duplicate working address in {table}")
    scenario_ids = {r["requirement_id"] for r in m["scenarios"]}
    gate_ids = {r["requirement_id"] for r in m["gates"]}
    for c in m["cases"]:
        if set(c["scenario_ids"]) - scenario_ids or set(c["gate_ids"]) - gate_ids:
            raise ValueError(f"Unknown case requirement reference: {c['case_key']}")
    for r in m["scenarios"] + m["gates"]:
        if r["local_applicable"] and not r["case_keys"]:
            raise ValueError(f"Local requirement lost its frozen case anchor: {r['requirement_key']}")
    pairs = [p for p in m["platform_profiles"] if p["kind"] == "ORDERED_DISTINCT_DEVICE_PHYSICAL_PAIR"]
    platforms = {"WINDOWS", "MACOS", "ANDROID", "IPHONE", "IPAD"}
    if {(p["master"], p["client"]) for p in pairs} != {(a, b) for a in platforms for b in platforms} or not all(p["distinct_devices"] for p in pairs):
        raise ValueError("25 ordered distinct-device pairs were not preserved")
    if {p["platform"] for p in m["platform_profiles"] if p["kind"] == "PROTECTED_SAME_DEVICE_PROFILE"} != platforms:
        raise ValueError("Five protected same-device profiles were not preserved")
    variants = {v["variant_key"] for v in m["variant_definitions"]}
    for b in m["boundary_targets"]:
        if set(b["variant_keys"]) - variants:
            raise ValueError("Unknown frozen command variant reference")
    documents_by_path = {frozen.files[k]["path"]: (v, frozen.files[k]["sha256"]) for k, v in frozen.documents.items()}

    def visit(value):
        if isinstance(value, dict):
            if {"path", "sha256", "json_pointer"} <= value.keys():
                doc, sha = documents_by_path[value["path"]]
                if sha != value["sha256"]:
                    raise ValueError("Frozen reference hash mismatch")
                resolve_pointer(doc, value["json_pointer"])
            for item in value.values():
                visit(item)
        elif isinstance(value, list):
            for item in value:
                visit(item)
    visit(m)
    for a in m["assertions"]:
        doc, _ = documents_by_path[a["frozen_ref"]["path"]]
        authored = resolve_pointer(doc, a["frozen_ref"]["json_pointer"])
        if a["expected_verbatim"] != (authored["expected"] if isinstance(authored, dict) else authored):
            raise ValueError("Assertion text changed")


def valid_artifact_ref(ref):
    if not isinstance(ref, dict) or not isinstance(ref.get("path"), str) or not HASH_RE.fullmatch(str(ref.get("sha256", ""))):
        return False
    path = Path(ref["path"])
    return not path.is_absolute() and ".." not in path.parts and len(path.parts) > 1 and path.parts[0] in {"executions", "wiring"} and "://" not in ref["path"]


def join_results(matrix, artifacts):
    """artifacts = (registry item, exact bytes). Unknown/invalid formats are kept, never guessed."""
    case_index = {c["case_key"]: c for c in matrix["cases"]}
    targets = {a["assertion_key"]: a for a in matrix["assertions"]}
    targets.update({o["oracle_key"]: o for o in matrix["supplementary_oracles"]})
    profiles = {p["profile_id"]: p for p in matrix["platform_profiles"]}
    reports, joined, seen_observations, seen_runs = [], [], {}, {}
    for meta, raw in artifacts:
        report = {**meta, "join_status": "UNJOINED", "errors": [], "joined_observation_count": 0}
        reports.append(report)
        try:
            result = json.loads(raw)
        except (UnicodeDecodeError, json.JSONDecodeError) as e:
            report["errors"].append("INVALID_JSON: " + type(e).__name__)
            continue
        if not isinstance(result, dict) or result.get("schema") != RESULT_SCHEMA:
            report["errors"].append("UNRECOGNIZED_SCHEMA_REQUIRES_EXPLICIT_RESULT_MAPPING")
            continue
        required = ("run_id", "attempt_id", "executor", "freeze_id", "freeze_manifest_sha256", "source", "environment", "observations")
        if any(k not in result for k in required):
            report["errors"].append("MISSING_RESULT_IDENTITY_FIELDS")
            continue
        if not all(isinstance(result[k], str) and result[k] for k in ("run_id", "attempt_id", "executor", "freeze_id")):
            report["errors"].append("INVALID_RUN_OR_EXECUTOR_IDENTITY")
            continue
        freeze = result["freeze_id"]
        if PINNED_MANIFESTS.get(freeze) != result["freeze_manifest_sha256"]:
            report["errors"].append("UNKNOWN_OR_CHANGED_FROZEN_DESIGN")
            continue
        source = result["source"]
        environment = result["environment"]
        if not isinstance(source, dict) or not valid_artifact_ref(source.get("manifest_ref")) or not isinstance(source.get("revision"), str) or not source["revision"]:
            report["errors"].append("EXACT_SOURCE_MANIFEST_REFERENCE_AND_REVISION_REQUIRED")
            continue
        if not isinstance(environment, dict) or not isinstance(environment.get("environment_id"), str) or not environment["environment_id"] or not isinstance(result["observations"], list):
            report["errors"].append("ENVIRONMENT_ID_AND_OBSERVATIONS_REQUIRED")
            continue
        run_key = (result["run_id"], result["attempt_id"])
        identity = {k: result[k] for k in ("executor", "freeze_id", "freeze_manifest_sha256", "source", "environment")}
        if run_key in seen_runs and seen_runs[run_key] != identity:
            report["errors"].append("RUN_ATTEMPT_ID_REUSED_WITH_DIFFERENT_SOURCE_ENVIRONMENT_OR_OWNER")
            continue
        seen_runs[run_key] = identity
        for oi, obs in enumerate(result["observations"]):
            errors = []
            if not isinstance(obs, dict):
                report["errors"].append({"observation_index": oi, "errors": ["OBSERVATION_MUST_BE_OBJECT"]})
                continue
            ckey = freeze + ":" + str(obs.get("case_id", ""))
            target_key = obs.get("target_key", "")
            target = targets.get(target_key) if isinstance(target_key, str) else None
            status = obs.get("status")
            if ckey not in case_index or not target or target["case_key"] != ckey:
                errors.append("UNKNOWN_CASE_OR_ASSERTION_OR_ORACLE_ADDRESS")
            elif obs.get("frozen_ref") != target["frozen_ref"]:
                errors.append("EXACT_FROZEN_EXPECTATION_REFERENCE_MISMATCH")
            if not isinstance(status, str) or status not in RESULT_STATUSES:
                errors.append("INVALID_OBSERVATION_STATUS")
            if not isinstance(obs.get("observation_id"), str) or not obs.get("observation_id"):
                errors.append("OBSERVATION_ID_REQUIRED")
            if not isinstance(obs.get("slice_scope"), str) or obs.get("slice_scope") not in {"COMPONENT", "ASSERTION_AT_NAMED_VARIANT"}:
                errors.append("SLICE_SCOPE_REQUIRED_NO_WHOLE_CASE_PASS")
            if not isinstance(obs.get("observed_result"), str) or not obs.get("observed_result"):
                errors.append("OBSERVED_RESULT_OR_BLOCKER_REQUIRED")
            for field in ("variant_id", "execution_mode", "layer", "network_profile"):
                if not isinstance(obs.get(field), str) or not obs[field]:
                    errors.append(field.upper() + "_REQUIRED_USE_EXPLICIT_NOT_EXERCISED_IF_UNRUN")
            if not isinstance(obs.get("remaining_obligations"), list):
                errors.append("REMAINING_OBLIGATIONS_LIST_REQUIRED")
            evidence = obs.get("evidence_refs")
            if not isinstance(evidence, list) or not all(valid_artifact_ref(e) for e in evidence) or (isinstance(status, str) and status in {"PASS", "PARTIAL"} and not evidence):
                errors.append("LOCAL_HASHED_EVIDENCE_REFS_REQUIRED_FOR_SUCCESSFUL_SLICES")
            profile = obs.get("platform_profile_id", "")
            if not isinstance(profile, str) or (profile and profile not in profiles):
                errors.append("UNKNOWN_PLATFORM_PROFILE")
            observation_key = (*run_key, obs.get("observation_id", "")) if isinstance(obs.get("observation_id", ""), str) else None
            if observation_key in seen_observations and seen_observations[observation_key] != obs:
                errors.append("OBSERVATION_ID_REUSED_WITH_DIFFERENT_RESULT_FAILURES_CANNOT_BE_REPLACED")
            if errors:
                report["errors"].append({"observation_index": oi, "reported_status": status, "case_key": ckey, "errors": errors})
                continue
            if observation_key in seen_observations:
                continue
            seen_observations[observation_key] = obs
            joined.append({
                "run_id": result["run_id"], "attempt_id": result["attempt_id"], "executor": result["executor"],
                "freeze_id": freeze, "freeze_manifest_sha256": result["freeze_manifest_sha256"],
                "source": source, "environment": environment, "case_key": ckey,
                "artifact_sha256": meta["sha256"], "artifact_observation_index": oi,
                "observation": obs, "aggregate_contribution": aggregate([status]),
                "evidence_verification": "REFERENCE_ONLY_NOT_INDEPENDENTLY_EXECUTED_OR_QUALIFIED_BY_ASSEMBLER",
            })
            report["joined_observation_count"] += 1
        report["join_status"] = "JOINED_WITH_ERRORS" if report["errors"] and report["joined_observation_count"] else "UNJOINED" if report["errors"] else "JOINED"
    by_case, by_target = collections.defaultdict(list), collections.defaultdict(list)
    for j in joined:
        by_case[j["case_key"]].append(j)
        by_target[j["observation"]["target_key"]].append(j)
    for key, target in targets.items():
        rows = by_target[key]
        target["execution_status"] = aggregate(r["observation"]["status"] for r in rows)
        target["run_refs"] = [{"run_id": r["run_id"], "attempt_id": r["attempt_id"], "observation_id": r["observation"]["observation_id"], "artifact_sha256": r["artifact_sha256"], "source_manifest_sha256": r["source"]["manifest_ref"]["sha256"]} for r in rows]
    for c in matrix["cases"]:
        rows = by_case[c["case_key"]]
        c["execution_status"] = aggregate(r["observation"]["status"] for r in rows)
        c["run_refs"] = [{"run_id": run_id, "attempt_id": attempt_id, "source_manifest_sha256": sha} for run_id, attempt_id, sha in sorted({(r["run_id"], r["attempt_id"], r["source"]["manifest_ref"]["sha256"]) for r in rows})]
        c["result_executor_identities"] = sorted({r["executor"] for r in rows})
        c["execution_ownership_discrepancies"] = [x for x in c["result_executor_identities"] if c["executor"] not in {"UNKNOWN", "UNASSIGNED", x}]
    for table in ("scenarios", "features", "gates"):
        for r in matrix[table]:
            r["execution_status"] = aggregate(case_index[c]["execution_status"] for c in r["case_keys"])
            r["run_refs"] = [dict(zip(("run_id", "attempt_id", "source_manifest_sha256"), key)) for key in sorted({(run["run_id"], run["attempt_id"], run["source_manifest_sha256"]) for c in r["case_keys"] for run in case_index[c]["run_refs"]})]
    # A platform observation is a slice, not qualification of the whole pair/profile.
    for profile in matrix["platform_profiles"]:
        observations = [r for r in joined if r["observation"].get("platform_profile_id") == profile["profile_id"]]
        profile["execution_status"] = aggregate(r["observation"]["status"] for r in observations)
        profile["run_refs"] = [{"run_id": r["run_id"], "attempt_id": r["attempt_id"], "artifact_sha256": r["artifact_sha256"]} for r in observations]
        profile["hardware_status"] = "NOT_VERIFIED"
    groups = collections.defaultdict(list)
    for r in joined:
        groups[(r["case_key"], r["source"]["manifest_ref"]["sha256"], r["environment"]["environment_id"])].append(r)
    result_index = {
        "schema": "independent-execution-result-index/v1", "artifact_reports": reports, "observations": joined,
        "case_source_environment_slices": [{"case_key": k[0], "source_manifest_sha256": k[1], "environment_id": k[2], "execution_status": aggregate(r["observation"]["status"] for r in v), "observation_count": len(v)} for k, v in sorted(groups.items())],
        "raw_artifact_count": len(reports), "joined_observation_count": len(joined),
        "artifacts_with_join_errors": sum(bool(r["errors"]) for r in reports),
        "automatic_complete_passes": 0,
    }
    matrix["result_summary"] = {k: result_index[k] for k in ("raw_artifact_count", "joined_observation_count", "artifacts_with_join_errors", "automatic_complete_passes")}
    matrix["execution_counts"] = {table: dict(collections.Counter(r["execution_status"] for r in matrix[table])) for table in ("cases", "assertions", "scenarios", "features", "gates", "platform_profiles")}
    return result_index


def csv_bytes(rows, fields):
    stream = io.StringIO(newline="")
    writer = csv.DictWriter(stream, fieldnames=fields, lineterminator="\n", extrasaction="ignore")
    writer.writeheader()
    for row in rows:
        writer.writerow({k: json.dumps(row.get(k, ""), ensure_ascii=False, sort_keys=True) if isinstance(row.get(k), (list, dict)) else row.get(k, "") for k in fields})
    return stream.getvalue().encode()


def outputs(matrix, results):
    validation = {
        "schema": "independent-execution-metadata-validation/v1", "scope": "Metadata inventory, references and frozen bytes ONLY; no POS assertions executed.",
        "validation_status": "VALID", "counts": matrix["counts"], "execution_counts": matrix["execution_counts"],
        "result_summary": matrix["result_summary"], "frozen_expectations_rewritten": False,
        "application_build_or_execution": False, "scenario_pass_count": 0,
        "partial_never_promoted_to_pass": True, "central_status": "DEFERRED_OWNER_GATE", "physical_status": "NOT_VERIFIED",
    }
    result = {"matrix.json": json_bytes(matrix), "results.json": json_bytes(results), "validation.json": json_bytes(validation)}
    result["cases.csv"] = csv_bytes(matrix["cases"], ["case_key", "case_id", "family_id", "freeze_id", "designer", "implementers", "executor", "ownership_status", "title", "scenario_ids", "gate_ids", "frozen_layers", "execution_status", "central_phase_status", "hardware_status", "frozen_case_ref", "freeze_manifest_sha256", "assertion_keys", "supplementary_oracle_keys", "variant_keys", "boundary_target_keys", "variant_inventory_status", "run_refs", "tested_revision", "tested_source_manifest", "actual_evidence"])
    for table in ("scenarios", "features", "gates"):
        result[table + ".csv"] = csv_bytes(matrix[table], ["requirement_key", "requirement_id", "kind", "classification", "local_applicable", "designer", "implementers", "executors", "execution_status", "central_status", "hardware_status", "local_obligations_verbatim", "central_deferred_obligations_verbatim", "source_requirements", "frozen_ref", "case_keys", "case_linkage_is_execution_or_complete_coverage", "run_refs", "tested_revision", "tested_source_manifest", "actual_evidence"])
    result["assertions.csv"] = csv_bytes(matrix["assertions"], ["assertion_key", "case_key", "freeze_id", "frozen_assertion_id", "array_index_zero_based", "expected_verbatim", "frozen_ref", "execution_status", "run_refs"])
    result["supplementary-oracles.csv"] = csv_bytes(matrix["supplementary_oracles"], ["oracle_key", "case_key", "kind", "value_verbatim", "frozen_ref", "execution_status", "run_refs"])
    result["requirement-case-links.csv"] = csv_bytes(matrix["requirement_case_links"], ["link_key", "requirement_key", "case_key", "derivation", "via_requirement_keys", "basis_refs", "assertion_keys", "supplementary_oracle_keys", "assertion_mapping_precision", "complete_coverage_claim"])
    result["platforms.csv"] = csv_bytes(matrix["platform_profiles"], ["profile_id", "kind", "platform", "master", "client", "distinct_devices", "protected_same_device_required", "required_network_profiles", "explicit_case_anchor", "frozen_ref", "execution_status", "hardware_status", "run_refs"])
    result["variant-definitions.csv"] = csv_bytes(matrix["variant_definitions"], ["variant_key", "case_key", "kind", "frozen_variant_id", "value_verbatim", "frozen_ref"])
    result["command-boundary-targets.csv"] = csv_bytes(matrix["boundary_targets"], ["boundary_target_key", "case_key", "value_verbatim", "variant_keys", "frozen_ref", "actual_atomic_boundary_mapping", "mapping_status"])
    result["observations.csv"] = csv_bytes(results["observations"], ["run_id", "attempt_id", "executor", "freeze_id", "case_key", "source", "environment", "artifact_sha256", "observation", "aggregate_contribution", "evidence_verification"])
    output_hashes = [{"path": path, "bytes": len(data), "sha256": digest(data)} for path, data in sorted(result.items())]
    result["OUTPUT-MANIFEST.json"] = json_bytes({"schema": "independent-execution-metadata-output-manifest/v1", "files": output_hashes, "manifest_self_hash_excluded": True})
    return result


def write_atomic(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_name(path.name + ".tmp")
    with temporary.open("wb") as stream:
        stream.write(data)
        stream.flush()
        os.fsync(stream.fileno())
    temporary.replace(path)


def archive_input(path, category, registry):
    path = path.resolve()
    allowed = (QA_ROOT / "executions", QA_ROOT / "wiring")
    if not any(path.is_relative_to(base) for base in allowed):
        raise ValueError("Execution/owner input must be local under QA executions or wiring")
    raw = path.read_bytes()
    sha = digest(raw)
    relative = str(path.relative_to(QA_ROOT))
    entries = registry[category]
    if category == "results":
        for entry in entries:
            if relative in entry["source_paths"] and entry["sha256"] != sha:
                raise ValueError("Previously imported result path changed; preserve each attempt in a new unique run/artifact path: " + relative)
    blob = OUTPUT / "inputs" / category / (sha + ".json")
    blob.parent.mkdir(parents=True, exist_ok=True)
    if blob.exists():
        if blob.read_bytes() != raw:
            raise ValueError("Archived immutable blob changed")
    else:
        with blob.open("xb") as stream:
            stream.write(raw)
    entry = next((e for e in entries if e["sha256"] == sha), None)
    if entry:
        entry["source_paths"] = sorted(set(entry["source_paths"] + [relative]))
    else:
        entry = {"sha256": sha, "bytes": len(raw), "source_paths": [relative], "snapshot_path": str(blob.relative_to(QA_ROOT))}
        entries.append(entry)
    return raw, sha


def load_archived(entry):
    path = QA_ROOT / entry["snapshot_path"]
    if not path.resolve().is_relative_to((OUTPUT / "inputs").resolve()):
        raise ValueError("Unsafe snapshot path")
    raw = path.read_bytes()
    if digest(raw) != entry["sha256"] or len(raw) != entry["bytes"]:
        raise ValueError("Archived result/owner evidence changed; refusing regeneration")
    return raw


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--result", action="append", default=[], type=Path, help="Append immutable local result artifact; unknown schemas remain unjoined")
    parser.add_argument("--owner-map", type=Path, help="Lead-approved owner metadata; previous mappings retained")
    parser.add_argument("--check", action="store_true", help="Read-only comparison against regenerated metadata")
    args = parser.parse_args(argv)
    if args.check and (args.result or args.owner_map):
        parser.error("--check cannot import new inputs")
    OUTPUT.mkdir(parents=True, exist_ok=True)
    # Single metadata writer only; this does not reserve or use the lead's app-build slot.
    import fcntl
    with (OUTPUT / ".assemble.lock").open("a+b") as lock:
        fcntl.flock(lock, fcntl.LOCK_EX)
        registry_path = OUTPUT / "input-registry.json"
        registry = json.loads(registry_path.read_bytes()) if registry_path.exists() else {"schema": "independent-execution-input-registry/v1", "results": [], "owners": [], "active_owner_sha256": ""}
        if args.owner_map:
            raw = args.owner_map.read_bytes()
            value = json.loads(raw)
            if value.get("schema") != OWNER_SCHEMA or value.get("approved_by") != "/root":
                raise ValueError("Only lead-approved owner mapping may be activated")
            _, registry["active_owner_sha256"] = archive_input(args.owner_map, "owners", registry)
        owners = {}
        if registry["active_owner_sha256"]:
            entry = next(e for e in registry["owners"] if e["sha256"] == registry["active_owner_sha256"])
            owners = json.loads(load_archived(entry))
        matrix = build(owners=owners)
        for path in args.result:
            archive_input(path, "results", registry)
        artifacts = [(entry, load_archived(entry)) for entry in registry["results"]]
        # Commit the append-only input ledger before derived views. An interrupted
        # view refresh must not make an already imported failure disappear later.
        if not args.check:
            write_atomic(registry_path, json_bytes(registry))
        results = join_results(matrix, artifacts)
        matrix["input_registry_sha256"] = digest(json_bytes(registry))
        files = outputs(matrix, results)
        files["input-registry.json"] = json_bytes(registry)
        if args.check:
            mismatches = [name for name, raw in files.items() if not (OUTPUT / name).exists() or (OUTPUT / name).read_bytes() != raw]
            if mismatches:
                raise ValueError("Regenerated output mismatch: " + ", ".join(mismatches))
        else:
            for name, raw in files.items():
                write_atomic(OUTPUT / name, raw)
        print(json.dumps({"mode": "CHECK" if args.check else "ASSEMBLE", "metadata_validation": "VALID", "counts": matrix["counts"], "execution_counts": matrix["execution_counts"], "results": matrix["result_summary"], "application_execution": False}, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    try:
        main()
    except (ValueError, KeyError, OSError, TypeError) as error:
        print("Traceability assembly stopped: " + str(error), file=sys.stderr)
        sys.exit(1)
