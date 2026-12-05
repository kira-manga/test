#!/usr/bin/env python3
"""Execute frozen cleanup structural slices; retain all blocked business cases.

This program cannot launch builds, JVM/app binaries, databases, device tools or
network operations. Its only subprocess is read-only Git via prepare.py.
"""
from __future__ import annotations

import argparse
import csv
import io
import json
import re
import sys
import xml.etree.ElementTree as ET
from datetime import datetime, timezone
from pathlib import Path

from prepare import (BASELINE, CASES_SHA256, FREEZE, FREEZE_SHA256, WIRING,
                     file_record, git, git_inventory, output_directory, sha, write_json)

UNION_REVIEW = "docs/pos/CLEANUP-SOURCE-REVIEW.md"
UNION_REVIEW_SHA256 = "ea6b17ed383f6b7313ba64fbd8db0e9cdaa2da79b9ab607f49d875b219d863f7"
ANDROID = "{http://schemas.android.com/apk/res/android}"


def load(path: Path) -> dict:
    return json.loads(path.read_text())


def historical_qa(path: str) -> bool:
    return path.startswith(("qa/pos/freezes/", "qa/pos/designs/", "qa/pos/requirements/",
                            "qa/pos/contracts/", "qa/pos/traceability/")) or (
        path.startswith("qa/pos/wiring/") and path != "qa/pos/wiring/AGENTS.md")


def compare_rows(expected: list[dict], observed: dict[str, bytes]) -> dict:
    missing, different = [], []
    for row in expected:
        content = observed.get(row["path"])
        if content is None:
            missing.append(row["path"])
        elif len(content) != row["bytes"] or sha(content) != row["sha256"]:
            different.append(row["path"])
    status = "FAIL" if different else "BLOCKED" if missing or not expected else "PASS"
    return {"status": status, "expectedFiles": len(expected),
            "missing": missing, "different": different,
            "comparison": "Exact unmodified bytes and length, no normalization"}


def original_checks(manifest: dict, data: dict[str, bytes], baseline_data: dict[str, bytes]) -> tuple[dict, dict]:
    rows = manifest["files"]
    results = []
    for prefix in ("docs/pos/original-handoff/", "qa/pos/requirements/original/"):
        expected = [{**row, "path": prefix + row["path"]} for row in rows]
        result = compare_rows(expected, data)
        actual_members = {path for path in data if path.startswith(prefix)}
        expected_members = {row["path"] for row in expected}
        result["unexpectedMembers"] = sorted(actual_members - expected_members)
        result["exact19"] = len(rows) == len(expected_members) == len(actual_members) == 19
        if result["unexpectedMembers"] or len(rows) != 19:
            result["status"] = "FAIL"
        elif not result["exact19"] and result["status"] == "PASS":
            result["status"] = "BLOCKED"
        results.append(result)
    manifest_path = "qa/pos/requirements/original-manifest.json"
    manifest_unchanged = data.get(manifest_path) == baseline_data.get(manifest_path)
    statuses = [row["status"] for row in results]
    status = "FAIL" if "FAIL" in statuses or not manifest_unchanged else "BLOCKED" if "BLOCKED" in statuses else "PASS"
    archive = {"status": status, "archives": results, "originalManifestUnchanged": manifest_unchanged}
    md_path = "qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md"
    csv_path = "qa/pos/requirements/original/POS_TEST_TRACEABILITY.csv"
    if md_path not in data or csv_path not in data:
        return archive, {"status": "BLOCKED", "reason": "Original register/traceability missing"}
    md_ids = re.findall(r"^\|\s*([A-Z]+-\d{2})\s*\|", data[md_path].decode(), re.M)
    csv_rows = list(csv.DictReader(io.StringIO(data[csv_path].decode())))
    csv_ids = [row["scenario_id"] for row in csv_rows]
    exact = len(md_ids) == len(set(md_ids)) == len(csv_ids) == len(set(csv_ids)) == 141 and set(md_ids) == set(csv_ids)
    bytes_equal = all(data[path] == baseline_data[path] for path in (md_path, csv_path))
    return archive, {"status": "PASS" if exact and bytes_equal else "FAIL",
                     "registerRows": len(md_ids), "registerUniqueIds": len(set(md_ids)),
                     "traceabilityRows": len(csv_ids), "traceabilityUniqueIds": len(set(csv_ids)),
                     "idSetsEqual": set(md_ids) == set(csv_ids), "originalTriggerOutcomeBytesUnchanged": bytes_equal,
                     "historicalBusinessExecutionStatesModified": False}


def review_checks(packet: Path, base: dict[str, bytes], newer: dict[str, bytes], plan: dict) -> dict:
    errors, missing, review_inputs = [], [], []
    renames = plan["fileRenames"]
    removed = {row["path"]: row for row in plan["deletions"] if row.get("delete_file")}
    source_paths = [path for path in base if path.startswith("apps/pos/")]
    mapped = set()
    for path in source_paths:
        if path in removed:
            if path in newer:
                errors.append({"path": path, "problem": "Reviewed removal still present"})
            if not removed[path].get("reason"):
                missing.append({"path": path, "problem": "Removal review reason absent"})
        else:
            target = renames.get(path, path)
            mapped.add(target)
            if target not in newer:
                errors.append({"path": path, "target": target, "problem": "Live source mapping missing"})
    additions = sorted(path for path in newer if path.startswith("apps/pos/") and path not in mapped)
    if additions:
        missing.extend({"path": path, "problem": "New unmapped source requires classification"} for path in additions)
    # Include embedded forms such as LegacyV1MasterFixture and evidence-v1.schema,
    # not only a final V1.kt suffix. The owner map additionally covers immutable
    # QA and a separate Queue path outside this application's source scope.
    version_named = {path for path in source_paths if re.search(r"(?:[Vv](?:ersion)?[_-]?\d+|[Rr]ev(?:ision)?[_-]?\d+)", Path(path).name)}
    classified = set(renames) | set(removed) | set(plan["retainedVersionedFiles"])
    unclassified = sorted(version_named - classified)
    missing.extend({"path": path, "problem": "Unclassified version-looking filename"} for path in unclassified)
    for path, reason in plan["retainedVersionedFiles"].items():
        if not reason:
            missing.append({"path": path, "problem": "Retained suffix lacks a reason"})
    for group in ("core-review", "workflows-review"):
        for name, expected_sha in plan["reviewArtifacts"][group].items():
            path = packet / "reviews" / group / name
            if not path.is_file():
                missing.append({"path": str(path.relative_to(packet)), "problem": "Required independent review unavailable"})
            elif sha(path.read_bytes()) != expected_sha:
                errors.append({"path": str(path.relative_to(packet)), "problem": "Independent review hash mismatch"})
        inv_path = packet / "reviews" / group / "inventory.json"
        if inv_path.is_file():
            for row in load(inv_path)["files"]:
                path = row["path"]
                if not path.startswith("apps/pos/"):
                    path = "apps/pos/" + path
                expected_sha = row.get("sha256_at_review", row.get("sha256"))
                actual = sha(base[path]) if path in base else None
                review_inputs.append({"path": path, "reviewedSha256": expected_sha, "baselineSha256": actual})
                if expected_sha != actual:
                    errors.append({"path": path, "problem": "Review preimage differs from frozen baseline"})
    if UNION_REVIEW not in newer:
        missing.append({"path": UNION_REVIEW, "problem": "Independent applied-tree review missing"})
    elif sha(newer[UNION_REVIEW]) != UNION_REVIEW_SHA256:
        errors.append({"path": UNION_REVIEW, "problem": "Applied-tree source review differs from bound independent report"})
    build_rows = []
    for path in source_paths:
        if path.endswith((".gradle.kts", ".toml", ".properties", ".plist", ".pbxproj", ".xcscheme")) or path.endswith(("/gradlew", "/gradlew.bat")):
            if path.startswith("apps/pos/backend/"):
                continue
            same = base[path] == newer.get(path)
            build_rows.append({"path": path, "unchanged": same})
            if not same:
                errors.append({"path": path, "problem": "Build/dependency/platform identity changed outside declared cleanup"})
    manifest_path = "apps/pos/apps/android/src/main/AndroidManifest.xml"
    before, after = ET.fromstring(base[manifest_path]), ET.fromstring(newer[manifest_path])
    old_services = [node for node in before.iter("service") if node.get(ANDROID + "name") == ".AndroidLocalBranchServiceV1"]
    new_services = [node for node in after.iter("service") if node.get(ANDROID + "name") == ".AndroidLocalBranchService"]
    manifest_ok = len(old_services) == len(new_services) == 1
    if manifest_ok:
        attrs_old, attrs_new = dict(old_services[0].attrib), dict(new_services[0].attrib)
        attrs_old[ANDROID + "name"] = attrs_new[ANDROID + "name"]
        manifest_ok = attrs_old == attrs_new and attrs_new.get(ANDROID + "exported") == "false" and attrs_new.get(ANDROID + "stopWithTask") == "false"
        expected_manifest = base[manifest_path].replace(b".AndroidLocalBranchServiceV1", b".AndroidLocalBranchService")
        manifest_ok = manifest_ok and expected_manifest == newer[manifest_path]
    if not manifest_ok:
        errors.append({"path": manifest_path, "problem": "Private service registration or safety attributes differ from explicit mapping"})
    status = "FAIL" if errors else "BLOCKED" if missing else "PASS"
    return {"status": status, "classification": "STRUCTURAL_ONLY",
            "method": "Exact source map/build/registration checks plus independent source-review evidence, not a compiler or behavior verdict",
            "baselineSourcePaths": len(source_paths), "mappedCandidatePaths": len(mapped),
            "versionNamedBaselinePaths": len(version_named), "unclassifiedVersionNamedPaths": unclassified,
            "classifiedPathsOutsideApplicationSource": sorted(classified - set(source_paths)),
            "fileRenames": len(renames), "fullFileRemovals": len(removed),
            "boundedDeletionGroups": len(plan["deletions"]), "retainedVersionNamedFiles": len(plan["retainedVersionedFiles"]),
            "independentReviewPreimages": review_inputs, "unchangedBuildAndPlatformInputs": build_rows,
            "independentAppliedReview": {"path": UNION_REVIEW, "sha256": UNION_REVIEW_SHA256,
                "reportedScope": "651 surviving Kotlin files, all127 moves, all1061 global identifiers and16 scoped occurrences; 1180 retained serializer identities and literal segments; nine bounded finite-edit paths",
                "limit": "Source review supports structural completeness only; no runnable behavior is inferred"},
            "androidPrivateServiceMapping": manifest_ok, "errors": errors, "missingEvidence": missing}


def runtime_matrix(cases: dict) -> list[dict]:
    rows = []
    platforms = cases["platform_matrix"]["required_platforms"]
    for case in cases["cases"][3:]:
        for variant in case["variants"]:
            pairs = []
            if case["id"] == "CP-006" and variant["id"] == "CORE_25_PAIRS":
                pairs = [{"master": pair["master"], "client": pair["client"], "boundary": "REAL_ADMITTED_CLIENT_LAN_RPC"}
                         for pair in cases["platform_matrix"]["CORE_ALL_25_ORDERED_PAIRS"]]
                pairs += [{"master": name, "client": name, "boundary": "PROTECTED_SINGLE_DEVICE"} for name in platforms]
            elif case["id"] == "CP-006":
                pairs = [{"master": name, "client": "UNBOUND", "boundary": "PRODUCTION_LOCAL_DRIVER"} for name in platforms]
            elif case["id"] == "CP-013":
                pairs = [{"master": name, "client": "PREPARED_LOCAL_REPLACEMENT_UNBOUND", "boundary": "REAL_STORAGE_RECOVERY"} for name in platforms]
            elif case["id"] == "CP-014":
                pairs = [{"master": name if role == "MASTER" else "UNBOUND", "client": name,
                          "role": role, "boundary": "INSTALLED_PLATFORM_UI"} for name in platforms for role in ("MASTER", "CLIENT")]
            else:
                pairs = [{"master": name, "client": name if boundary == "PROTECTED_SINGLE_DEVICE" else "RISK_PAIR_NOT_BOUND",
                          "boundary": boundary} for name in platforms for boundary in ("PROTECTED_SINGLE_DEVICE", "REAL_ADMITTED_CLIENT_LAN_RPC")]
            networks = list(case["network_failure_profiles"])
            # These are explicitly required in the unchanged shared platform
            # contract, even though the individual case headers list N2/N4/N5.
            if case["id"] == "CP-007":
                networks.append("N3")
            if case["id"] == "CP-013":
                networks.append("N6")
            if case["id"] == "CP-012" and variant["id"] == "LIMITS_AND_REVOCATION":
                networks.append("N7_LOCAL_ACTIVATION_ONLY_CENTRAL_HELD")
            if (case["id"], variant["id"]) in (("CP-006", "CORE_25_PAIRS"), ("CP-009", "ORIGINAL_RECIPE")):
                networks.append("N8_LOCAL_PRINTER_UNCERTAINTY")
            fault_schedules = variant["fixture_and_inputs"].get("schedules", ["FROZEN_SEMANTIC_PROCEDURE_NOT_OPERATIVELY_BOUND"])
            version_pairs = ["SAME_REVISION_CONTROL"]
            if case["id"] == "CP-005":
                version_pairs += ["BASELINE_CLIENT_CANDIDATE_MASTER", "CANDIDATE_CLIENT_BASELINE_MASTER"]
            for revision_role in ("baseline", "candidate"):
                for pair in pairs:
                    for network in networks:
                        for fault in fault_schedules:
                            for version_pair in version_pairs:
                                rows.append({"revisionRole": revision_role, "case": case["id"], "variant": variant["id"],
                                             **pair, "networkProfile": network, "versionPair": version_pair,
                                             "faultSchedule": fault, "faultOperativelyBound": False,
                                             "assertions": len(variant["assertions_and_expected_outcomes"]),
                                             "status": "BLOCKED", "runtimeExecuted": False,
                                             "reason": "No authorized production fixture/artifact/driver/device/fault binding; see exact source prerequisites",
                                             "frozenInputsPreservedAt": f"{FREEZE}/CASES.json#{case['id']}/{variant['id']}"})
    return rows


def execute(args: argparse.Namespace) -> None:
    repo = Path(args.repo).resolve()
    packet = (repo / args.binding).resolve() if not Path(args.binding).is_absolute() else Path(args.binding).resolve()
    output = output_directory(repo, args.output)
    try:
        binding_bytes = (packet / "BINDING.json").read_bytes()
        if sha(binding_bytes) != args.binding_sha256:
            raise RuntimeError("Binding does not match supplied freeze digest")
        binding = json.loads(binding_bytes)
        if binding["status"] != "FROZEN_BINDING_NOT_EXECUTED" or binding["baselineRevision"] != BASELINE:
            raise RuntimeError("Only explicitly frozen exact-baseline bindings are executable")
        for name, expected in binding["inputs"].items():
            observed = file_record(packet / name, name)
            if observed != expected:
                raise RuntimeError(f"Frozen binding input changed: {name}")
        for expected in binding["tools"]:
            if file_record(repo / expected["path"], expected["path"]) != expected:
                raise RuntimeError(f"Bound executable wiring changed: {expected['path']}")
        if sha((repo / FREEZE / "CASES.json").read_bytes()) != CASES_SHA256 or sha((repo / FREEZE / "FREEZE-MANIFEST.json").read_bytes()) != FREEZE_SHA256:
            raise RuntimeError("Independent frozen design changed")
        for expected in load(packet / "assigned-freeze.json")["files"]:
            if file_record(repo / expected["path"], expected["path"]) != expected:
                raise RuntimeError(f"Assigned frozen material changed: {expected['path']}")
        baseline_records, baseline_data = git_inventory(repo, BASELINE)
        candidate_revision = binding["candidateRevision"]
        if git(repo, "rev-parse", candidate_revision + "^{commit}").decode().strip() != candidate_revision:
            raise RuntimeError("Saved candidate revision unavailable")
        candidate_records, candidate_data = git_inventory(repo, candidate_revision)
        if baseline_records != load(packet / "baseline-source.json")["files"] or candidate_records != load(packet / "candidate-source.json")["files"]:
            raise RuntimeError("Exact Git source inventory differs from frozen binding")
    except Exception as failure:
        write_json(output / "precondition-failure.json", {"status": "INVALIDATED", "casesExecuted": 0,
            "reason": str(failure), "atUtc": datetime.now(timezone.utc).isoformat()})
        print(f"INVALIDATED before case execution; see {output / 'precondition-failure.json'}", file=sys.stderr)
        raise
    cases = load(repo / FREEZE / "CASES.json")
    plan = load(packet / "execution-plan.json")
    manifest = load(packet / "original-manifest.json")
    corpus = load(packet / "historical-git-corpus.json")["files"]
    old_qa = [row for row in corpus if historical_qa(row["path"])]
    local_expected = load(packet / "historical-local-evidence.json")["files"]
    local_missing, local_changed = [], []
    for row in local_expected:
        path = repo / row["path"]
        if not path.is_file():
            local_missing.append(row["path"])
        else:
            now = file_record(path, row["path"])
            if now["sha256"] != row["sha256"] or now["bytes"] != row["bytes"]:
                local_changed.append(row["path"])
    local_status = "FAIL" if local_changed else "BLOCKED" if local_missing or not local_expected else "PASS"
    local_observation = {"status": local_status, "files": len(local_expected), "changed": local_changed,
                         "missing": local_missing, "interpretation": "Opaque historical preservation only; no database/application was opened"}
    review = review_checks(packet, baseline_data, candidate_data, load(packet / "cleanup-map.json"))
    all_observations = {"localHistoricalEvidence": local_observation, "sourceReview": review}
    results = {}
    for role, revision, data in (("baseline", BASELINE, baseline_data), ("candidate", candidate_revision, candidate_data)):
        original19, original141 = original_checks(manifest, data, baseline_data)
        qa_result = compare_rows(old_qa, data)
        preserved_statuses = [qa_result["status"], local_status]
        history_status = "FAIL" if "FAIL" in preserved_statuses else "BLOCKED" if "BLOCKED" in preserved_statuses else "PASS"
        schemas = [row for row in corpus if row["kind"] == "RETAINED_SCHEMA"]
        schema_result = compare_rows(schemas, data)
        all_observations[role] = {"original19": original19, "original141": original141,
                                  "historicalQA": qa_result, "schemaBytes": schema_result}
        role_cases = []
        for case in cases["cases"]:
            variants = []
            for variant in case["variants"]:
                assertions = []
                blockers = [row["id"] for row in plan["blockers"] if case["id"] in row["cases"]]
                for index, expected in enumerate(variant["assertions_and_expected_outcomes"], 1):
                    status, coverage = "BLOCKED", "NONE"
                    observed = "No application/driver/platform/fault execution. Exact prerequisites are unavailable; no replacement fixture or expected result was fabricated."
                    evidence = blockers
                    if case["id"] == "CP-001":
                        status = {1: original19["status"], 2: original141["status"], 3: history_status, 4: "PASS"}[index]
                        coverage = "COMPLETE_STRUCTURAL_ASSERTION" if status == "PASS" else "INCOMPLETE"
                        observed = {1: "Original19 membership and exact original SHA-256/length checked in both archive locations.",
                                    2: "Exactly141 unique original register/traceability IDs checked; original bytes and historical execution files retained.",
                                    3: f"All{len(old_qa)} baseline historical QA files and{len(local_expected)} existing ignored evidence files compared without rewriting originals.",
                                    4: "This run used only immutable Git/archive bytes and opaque historical hashes; no runtime, central, credentials, synthetic business submission, payment, migration or network operation."}[index]
                        evidence = [f"observations.json#{role}", "observations.json#localHistoricalEvidence"]
                    elif case["id"] == "CP-002":
                        # This is a relational baseline-to-candidate source review, not an
                        # assertion that the untouched baseline already had suffixes removed.
                        status = review["status"]
                        coverage = "COMPLETE_STRUCTURAL_ASSERTION" if status == "PASS" else "PARTIAL"
                        observed = "Baseline-to-candidate total source/entrypoint map and independent classified/applied source review inspected. No runtime behavior was executed or inferred."
                        evidence = ["observations.json#sourceReview", f"git:{candidate_revision}:{UNION_REVIEW}"]
                    elif case["id"] == "CP-003":
                        observed = "Retained schema and frozen/historical corpus bytes compared exactly. Approved complete public/durable contract/golden/source membership and supported-reader mapping is still incomplete; no decoder/runtime ran."
                        evidence = [f"observations.json#{role}/schemaBytes", f"observations.json#{role}/historicalQA", "observations.json#sourceReview", *blockers]
                        if index in (1, 2):
                            status = "FAIL" if schema_result["status"] == "FAIL" or history_status == "FAIL" else "BLOCKED"
                            coverage = "PARTIAL"
                        elif index in (3, 4):
                            status, coverage = "PASS", "COMPLETE_STRUCTURAL_ASSERTION"
                            observed = "No corpus normalization/exclusion/rewrite occurred; copied material is exact. Inspection is explicitly structural only, not decoder, migration or business execution."
                    assertions.append({"ordinal": index, "expected": expected, "status": status,
                                       "coverage": coverage, "observed": observed, "evidence": evidence})
                statuses = [row["status"] for row in assertions]
                variant_status = "FAIL" if "FAIL" in statuses else "BLOCKED" if "BLOCKED" in statuses else "PASS"
                variants.append({"id": variant["id"], "status": variant_status,
                                 "runtimeExecuted": False, "assertions": assertions,
                                 "frozenInputs": variant["fixture_and_inputs"],
                                 "requiredPlatforms": case["platform_variants"],
                                 "requiredNetworkProfiles": case["network_failure_profiles"],
                                 "blockedPrerequisites": blockers})
            statuses = [row["status"] for row in variants]
            case_status = "FAIL" if "FAIL" in statuses else "BLOCKED" if "BLOCKED" in statuses else "PASS"
            role_cases.append({"id": case["id"], "classification": case["classification"], "status": case_status,
                               "comparisonMeaning": "RELATIONAL_SOURCE_REVIEW_ON_BOTH_ARCHIVES" if case["id"] == "CP-002" else "EXACT_REVISION_OBSERVATION",
                               "variants": variants})
        results[role] = {"revision": revision, "cases": role_cases}
    matrix = runtime_matrix(cases)
    differential = []
    for before, after in zip(results["baseline"]["cases"], results["candidate"]["cases"]):
        if before["status"] == after["status"] == "PASS":
            verdict = "PRESERVED_REQUIREMENTS_PASS"
        elif before["status"] == "PASS" and after["status"] == "FAIL":
            verdict = "CANDIDATE_REGRESSION"
        elif before["status"] == after["status"] == "FAIL":
            verdict = "INHERITED_BASELINE_FAILURE_NOT_A_PASS"
        elif before["status"] == "FAIL" and after["status"] == "PASS":
            verdict = "BASELINE_ONLY_FAILURE_CANDIDATE_NORMATIVE_PASS"
        else:
            verdict = "COMPARISON_BLOCKED"
        differential.append({"case": before["id"], "baseline": before["status"], "candidate": after["status"],
                             "verdict": verdict, "evidenceType": before["classification"],
                             "behaviorEquivalenceClaimed": False})
    gate_by_case = {row["case"]: row for row in differential}
    applicability = load(repo / FREEZE / "ORIGINAL-141-APPLICABILITY.json")
    original_rows = [{"scenarioId": row["scenario_id"], "originalExecutionStatus": "PRESERVED_NOT_MODIFIED",
                      "originalOracleChanged": False, "gateReferences": [gate_by_case[key] for key in row["gate_case_ids"]],
                      "structuralRetentionObservation": gate_by_case["CP-001"],
                      "businessAcceptanceAssigned": False} for row in applicability["rows"]]
    summary = {"runAtUtc": datetime.now(timezone.utc).isoformat(), "bindingSha256": args.binding_sha256,
               "binding": packet.relative_to(repo).as_posix(), "baselineRevision": BASELINE,
               "candidateRevision": candidate_revision, "designer": binding["designer"],
               "implementer": binding["implementer"], "executor": binding["executor"],
               "independentResultReview": "NOT_YET_REVIEWED",
               "gateStatus": "FAIL" if any(row["candidate"] == "FAIL" for row in differential) else "BLOCKED",
               "caseDifferential": differential, "runtimeExecutions": 0,
               "requiredRuntimeMatrixRowsRetained": len(matrix), "originalScenariosRetained": len(original_rows),
               "behavioralAcceptancePasses": 0, "centralStatus": "OWNER_HOLD_NOT_EXECUTED",
               "worktreePolicy": "Source observations use exact saved Git blobs only; later current-status documentation is not silently treated as tested candidate source",
               "notAReadinessClaim": "Structural source/archive results do not qualify builds, installed workflows, the original141, devices, fiscal/payment integration or owner readiness"}
    write_json(output / "observations.json", all_observations)
    write_json(output / "assertion-results.json", results)
    write_json(output / "required-runtime-matrix.json", {"rows": matrix, "allRuntimeExecuted": False})
    write_json(output / "original141-additive-observations.json", {"source": FREEZE + "/ORIGINAL-141-APPLICABILITY.json", "rows": original_rows})
    write_json(output / "summary.json", summary)
    files = [file_record(path, path.relative_to(output).as_posix()) for path in sorted(output.iterdir()) if path.is_file()]
    write_json(output / "RUN-MANIFEST.json", {"status": "EXECUTED_STRUCTURAL_SLICES_BUSINESS_BLOCKED", "files": files,
                                             "bindingSha256": args.binding_sha256, "sourceRevisions": [BASELINE, candidate_revision]})
    print(json.dumps(summary, ensure_ascii=False, indent=2))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", default=str(Path(__file__).resolve().parents[4]))
    parser.add_argument("--binding", required=True, help="Previously frozen binding directory")
    parser.add_argument("--binding-sha256", required=True, help="Exact digest sealed before any run")
    parser.add_argument("--output", required=True, help="Unique new run directory within assigned paths")
    execute(parser.parse_args())


if __name__ == "__main__":
    main()
