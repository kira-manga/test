#!/usr/bin/env python3
"""Freeze local cleanup execution bindings. Inventory only: does not run cases.

Uses Python's standard library and read-only Git plumbing. No Gradle, JVM,
application, database, network, installation, or secret loading is performed.
Each invocation creates a new directory; existing evidence is never replaced.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
import platform
import re
import shutil
import subprocess
from datetime import datetime, timezone
from pathlib import Path

BASELINE = "068fac7d5504072f63e78b6e7ef1975088fe1aaa"
FREEZE = "qa/pos/freezes/cleanup-preservation-v1"
CASES_SHA256 = "69dea7cda0f1eabc13a5c641331949eff096a6c454399974a0b0502bb79e5495"
FREEZE_SHA256 = "fea27429e5fbb77e072e23eef2491463ab67fcd998ccef4946f3170dc2951340"
WIRING = "qa/pos/wiring/cleanup-preservation"
RAW = "apps/pos/.workspace/cleanup-20261026/executor"
REVIEW_ROOT = "apps/pos/.workspace/cleanup-20261026"


def sha(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def canonical(data: object) -> bytes:
    return json.dumps(data, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode()


def file_record(path: Path, relative: str) -> dict:
    # Stream historical binaries as opaque bytes; never parse/open them as stores.
    digest = hashlib.sha256()
    before = path.stat()
    with path.open("rb") as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(block)
    after = path.stat()
    if (before.st_size, before.st_mtime_ns, before.st_ino) != (
        after.st_size, after.st_mtime_ns, after.st_ino
    ):
        raise RuntimeError(f"Input changed during inventory: {relative}")
    return {"path": relative, "bytes": after.st_size, "sha256": digest.hexdigest()}


def write_json(path: Path, value: object) -> None:
    with path.open("x", encoding="utf-8") as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write("\n")


def git(repo: Path, *args: str) -> bytes:
    env = dict(os.environ, GIT_OPTIONAL_LOCKS="0")
    return subprocess.run(
        ["git", "-C", str(repo), *args], check=True, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, env=env, timeout=90,
    ).stdout


def source_in_scope(path: str) -> bool:
    return path.startswith(("apps/pos/", "qa/pos/", "docs/pos/")) or "/" not in path


def git_inventory(repo: Path, revision: str) -> tuple[list[dict], dict[str, bytes]]:
    tree = git(repo, "ls-tree", "-r", "-z", "--full-tree", revision)
    entries = []
    for entry in tree.split(b"\0"):
        if not entry:
            continue
        metadata, name = entry.split(b"\t", 1)
        mode, kind, object_id = metadata.decode().split()
        path = name.decode()
        if source_in_scope(path):
            if kind != "blob" or mode == "120000":
                raise RuntimeError(f"Non-regular source needs explicit binding: {path}")
            entries.append((path, mode, object_id))
    # --batch is read-only. Sequential bounded reads avoid buffering a huge blob pipe.
    env = dict(os.environ, GIT_OPTIONAL_LOCKS="0")
    process = subprocess.Popen(
        ["git", "-C", str(repo), "cat-file", "--batch"], stdin=subprocess.PIPE,
        stdout=subprocess.PIPE, stderr=subprocess.PIPE, env=env,
    )
    records, data = [], {}
    try:
        for path, mode, object_id in entries:
            process.stdin.write((object_id + "\n").encode())
            process.stdin.flush()
            header = process.stdout.readline().decode().split()
            if len(header) != 3 or header[:2] != [object_id, "blob"]:
                raise RuntimeError(f"Invalid Git object header for {path}")
            size = int(header[2])
            if size > 64 * 1024 * 1024:
                raise RuntimeError(f"Oversized source input needs separate binding: {path}")
            content = process.stdout.read(size)
            if len(content) != size or process.stdout.read(1) != b"\n":
                raise RuntimeError(f"Truncated Git object: {path}")
            records.append({"path": path, "mode": mode, "gitBlob": object_id,
                            "bytes": size, "sha256": sha(content)})
            data[path] = content
        process.stdin.close()
        if process.wait(timeout=30) != 0:
            raise RuntimeError("git cat-file failed")
    finally:
        if process.poll() is None:
            process.kill()
            process.wait()
    return records, data


def output_directory(repo: Path, value: str) -> Path:
    path = Path(value)
    if not path.is_absolute():
        path = repo / path
    path = path.resolve()
    if not any(path.is_relative_to((repo / root).resolve()) for root in (WIRING, RAW)):
        raise RuntimeError("Writes are restricted to assigned wiring/executor directories")
    if path.exists():
        raise RuntimeError(f"Refusing to overwrite existing packet: {path}")
    path.mkdir(parents=True)
    return path


def artifact_kind(path: str) -> str:
    if path.startswith("docs/pos/original-handoff/") or path.startswith("qa/pos/requirements/"):
        return "ORIGINAL_REQUIREMENT"
    if path.startswith("qa/pos/freezes/"):
        return "FROZEN_QA_MATERIAL"
    if path.startswith("qa/pos/designs/"):
        return "BASELINE_DESIGN_BYTES_ONLY"
    if path.startswith("qa/pos/traceability/"):
        return "HISTORICAL_TRACEABILITY_BYTES_ONLY"
    if path.startswith("qa/pos/wiring/"):
        return "BASELINE_WIRING_BYTES_ONLY"
    if "/schemas/" in path:
        return "RETAINED_SCHEMA"
    if path.startswith("apps/pos/backend/") or path.startswith("apps/pos/tools/backend/"):
        return "HELD_CENTRAL_OPAQUE_ARCHIVE_ONLY"
    if re.search(r"(?:fixture|golden|snapshot|migration|contract)", path, re.I):
        return "CONTRACT_CORPUS_CANDIDATE_NOT_AUTOMATICALLY_AN_APPROVED_GOLDEN"
    return "SOURCE_OR_CONFIGURATION"


def local_history(repo: Path) -> list[dict]:
    root = repo / "qa/pos/executions"
    records = []
    for path in sorted(root.rglob("*")):
        if path.is_symlink():
            raise RuntimeError(f"Historical symlink needs explicit handling: {path}")
        if path.is_file():
            record = file_record(path, path.relative_to(repo).as_posix())
            record["use"] = "PRESERVATION_HASH_ONLY_NOT_A_BASELINE_FIXTURE_OR_NEW_RESULT"
            records.append(record)
    return records


def source_map(baseline: list[dict], candidate: list[dict], plan: dict) -> dict:
    newer = {row["path"]: row for row in candidate}
    renames = plan.get("fileRenames", {})
    deleted = {row["path"]: row for row in plan.get("deletions", []) if row.get("delete_file")}
    mapped, targets = [], set()
    for row in baseline:
        path = row["path"]
        if not path.startswith("apps/pos/"):
            continue
        target = renames.get(path, path)
        if path in deleted:
            target, classification = None, "PROPOSED_UNREACHABLE_REMOVAL_REQUIRES_REVIEW"
        else:
            classification = "INTERNAL_RENAME" if target != path else "RETAINED_PATH"
            targets.add(target)
        mapped.append({"baselinePath": path, "candidatePath": target,
                       "classification": classification, "baselineSha256": row["sha256"],
                       "candidateSha256": newer.get(target, {}).get("sha256"),
                       "deletionRecord": deleted.get(path)})
    added = [row for row in candidate if row["path"].startswith("apps/pos/") and row["path"] not in targets]
    return {"description": "Total source-path inventory, not an equivalence verdict",
            "baselinePaths": mapped, "candidatePathsWithoutBaselineTarget": added}


def prepare(args: argparse.Namespace) -> None:
    repo = Path(args.repo).resolve()
    baseline = git(repo, "rev-parse", BASELINE + "^{commit}").decode().strip()
    if baseline != BASELINE:
        raise RuntimeError("Cannot substitute another baseline")
    candidate = None
    if args.candidate:
        candidate = git(repo, "rev-parse", args.candidate + "^{commit}").decode().strip()
    if args.freeze and not candidate:
        raise RuntimeError("Lead-supplied saved candidate is required before freezing")
    freeze_path = repo / FREEZE
    if sha((freeze_path / "CASES.json").read_bytes()) != CASES_SHA256:
        raise RuntimeError("Assigned frozen case bytes changed")
    if sha((freeze_path / "FREEZE-MANIFEST.json").read_bytes()) != FREEZE_SHA256:
        raise RuntimeError("Assigned freeze receipt changed")
    cases = json.loads((freeze_path / "CASES.json").read_text())
    base_records, base_data = git_inventory(repo, baseline)
    candidate_records, candidate_data = git_inventory(repo, candidate) if candidate else ([], {})
    plan_path = "docs/pos/CLEANUP-MAP.json"
    plan_bytes = candidate_data.get(plan_path) if candidate else (repo / plan_path).read_bytes()
    if not plan_bytes:
        raise RuntimeError("Saved candidate must contain the cleanup map")
    plan = json.loads(plan_bytes)
    output = output_directory(repo, args.output)
    inputs = {}

    def save(name: str, value: object) -> None:
        write_json(output / name, value)
        inputs[name] = file_record(output / name, name)

    save("baseline-source.json", {"revision": baseline, "files": base_records})
    save("candidate-source.json", {"revision": candidate, "files": candidate_records,
                                    "status": "SAVED_SOURCE_BOUND" if candidate else "UNBOUND"})
    save("source-map.json", source_map(base_records, candidate_records, plan))
    save("cleanup-map.json", plan)
    save("historical-git-corpus.json", {
        "revision": baseline,
        "membershipRule": "Every baseline tracked QA path, original19, local schema and contract/fixture/golden/snapshot/migration candidate; no selected old fixture omitted",
        "files": [{**row, "kind": artifact_kind(row["path"])} for row in base_records
                  if row["path"].startswith(("qa/pos/", "docs/pos/original-handoff/"))
                  or artifact_kind(row["path"]) in {"RETAINED_SCHEMA", "CONTRACT_CORPUS_CANDIDATE_NOT_AUTOMATICALLY_AN_APPROVED_GOLDEN", "HELD_CENTRAL_OPAQUE_ARCHIVE_ONLY"}],
    })
    schema_rows = []
    for row in base_records:
        if "/schemas/" in row["path"] and row["path"].endswith(".json"):
            value = json.loads(base_data[row["path"]])
            schema_rows.append({**row, "formatVersion": value.get("formatVersion"),
                                "databaseVersion": value.get("database", {}).get("version"),
                                "roomIdentityHash": value.get("database", {}).get("identityHash"),
                                "qualification": "RETAINED_SCHEMA_BYTES_NOT_RUNTIME_OPEN_OR_MIGRATION"})
    save("schema-inventory.json", {
        "baselineSchemas": schema_rows,
        "declaredCurrentProfileSource": "apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeHistoryProfileV2.kt",
        "supportedRuntimeReaderWriterRange": "NOT_BOUND; source schema declarations do not establish an executable approved upgrade range",
        "sameSchemaOpening": "NOT_EXECUTED", "migrationExecution": "NOT_EXECUTED",
        "unsupportedVersionAndFaultInputs": "NOT_ALLOCATED; require a genuine supported runtime path and independent binding before submission",
    })
    save("historical-local-evidence.json", {
        "membershipRule": "All existing files under qa/pos/executions, including raw historical outputs as opaque hashes. No historical DB is opened or substituted as H-RETAIL.",
        "files": local_history(repo),
        "notPortable": "Ignored original raw bytes remain machine-local. A fresh clone missing them is BLOCKED for that preservation slice; do not invent replacement evidence.",
    })
    save("original-manifest.json", json.loads(base_data["qa/pos/requirements/original-manifest.json"]))
    save("assigned-freeze.json", {"files": [file_record(p, p.relative_to(repo).as_posix())
                                            for p in sorted(freeze_path.iterdir()) if p.is_file()]})
    review_inventory = []
    refs = output / "reviews"
    refs.mkdir()
    for group in ("core-review", "workflows-review"):
        (refs / group).mkdir()
        for name in ("REVIEW.md", "inventory.json", "rename-candidates.json"):
            path = repo / REVIEW_ROOT / group / name
            if path.is_file():
                target = refs / group / name
                shutil.copyfile(path, target)
                relative = target.relative_to(output).as_posix()
                inputs[relative] = file_record(target, relative)
                review_inventory.append({**inputs[relative], "originalPath": path.relative_to(repo).as_posix()})
    union = repo / REVIEW_ROOT / "union-safety-review.md"
    if union.is_file():
        target = refs / "union-safety-review.md"
        shutil.copyfile(union, target)
        inputs["reviews/union-safety-review.md"] = file_record(target, "reviews/union-safety-review.md")
        review_inventory.append(inputs["reviews/union-safety-review.md"])
    save("review-inventory.json", {"files": review_inventory,
                                  "limitation": "Source-review provenance only; not a business oracle or runtime result"})
    plan_input = repo / WIRING / "execution-plan.json"
    if plan_input.is_file():
        execution_plan = json.loads(plan_input.read_text())
        save("execution-plan.json", execution_plan)
        base_index = {row["path"]: row for row in base_records}
        candidate_index = {row["path"]: row for row in candidate_records}
        boundary_rows = []
        for boundary in execution_plan["sourceBindings"]:
            paths = []
            for path in [boundary["baselinePath"], *boundary.get("relatedBaselinePaths", [])]:
                target = plan.get("fileRenames", {}).get(path, path)
                paths.append({"baselinePath": path, "baselineSha256": base_index.get(path, {}).get("sha256"),
                              "candidatePath": target, "candidateSha256": candidate_index.get(target, {}).get("sha256"),
                              "sourceRole": "READ_FOR_WIRING_OR_PREREQUISITE; NOT_A_TEST_ORACLE"})
            boundary_rows.append({**boundary, "exactSourceBindings": paths})
        save("production-boundary-map.json", {"status": "SOURCE_WIRING_ONLY_NOT_EXECUTED", "boundaries": boundary_rows})
    elif args.freeze:
        raise RuntimeError("Execution plan with explicit unavailable prerequisites is required")
    save("assertion-register.json", {
        "origin": FREEZE + "/CASES.json", "sha256": CASES_SHA256,
        "cases": [{"case": case["id"], "classification": case["classification"],
                   "variants": [{"variant": variant["id"], "expected": variant["assertions_and_expected_outcomes"],
                                 "jsonPointer": f"/cases/{ci}/variants/{vi}/assertions_and_expected_outcomes",
                                 "status": "NOT_RUN"} for vi, variant in enumerate(case["variants"])]}
                  for ci, case in enumerate(cases["cases"])],
        "original141": "No historical original execution status is read as an oracle, reset, or promoted",
    })
    tools_bound = []
    (output / "tooling").mkdir()
    for name in ("prepare.py", "execute.py", "execution-plan.json"):
        path = repo / WIRING / name
        if path.is_file():
            tools_bound.append(file_record(path, path.relative_to(repo).as_posix()))
            target = output / "tooling" / name
            shutil.copyfile(path, target)
            inputs["tooling/" + name] = file_record(target, "tooling/" + name)
    if args.freeze and len(tools_bound) != 3:
        raise RuntimeError("Both portable scripts and exact execution plan required for freeze")
    binding = {
        "status": "FROZEN_BINDING_NOT_EXECUTED" if args.freeze else "PREPARATION_NOT_EXECUTABLE",
        "createdUtc": datetime.now(timezone.utc).isoformat(),
        "baselineRevision": baseline, "candidateRevision": candidate,
        "designer": "/root/cleanup_test_design", "implementer": "/root", "executor": "/root/cleanup_executor",
        "sourceReviewers": plan.get("sourceReviewers"), "resultReviewer": "UNASSIGNED_NO_SELF_APPROVAL",
        "design": {"path": FREEZE, "casesSha256": CASES_SHA256, "freezeReceiptSha256": FREEZE_SHA256},
        "inputs": inputs, "tools": tools_bound,
        "environment": {"hostSystem": platform.system(), "hostArchitecture": platform.machine(),
                        "python": platform.python_version(), "runtimeExecution": "NOT_AUTHORIZED_BY_THIS_BINDING",
                        "applicationArtifacts": [], "artifactStatus": "BLOCKED_NO_BASELINE_CANDIDATE_RUNTIME_ARTIFACTS_BOUND",
                        "syntheticFixturesSubmitted": 0, "credentialsLoaded": 0,
                        "defaultClockRequiredByDesign": cases["shared_fixture_rules"]["default_clock"],
                        "uuidAssignments": "NONE_NO_RUNTIME_SUBMISSION; required before a separately bound runtime run",
                        "faultSchedules": "SEMANTIC_FROZEN_CASES_ONLY; no operative fault control or expiry bound",
                        "network": "NO_RUNTIME_OR_NETWORK; central implementation/testing held",
                        "requiredPlatforms": cases["platform_matrix"]["required_platforms"]},
        "comparison": {"historicalBytes": "EXACT_SHA256_AND_LENGTH_NO_NORMALIZATION",
                       "contractIdentityExclusions": [],
                       "runtimeDifferential": "BLOCKED until real baseline/candidate execution exists",
                       "notApplicable": "None preapproved; same-schema source declarations are not downgrade/migration execution"},
        "exclusions": [
            {"scope": "Queue product and non-POS source outside root-level metadata", "reason": "Separate product outside local POS cleanup; no reads/edits/execution or inferred qualification"},
            {"scope": "apps/pos/**/build, .gradle, .kotlin, dependency caches, local.properties", "reason": "Generated/transient/machine-private; not saved production source or approved old corpus. No application artifact is being executed or qualified"},
            {"scope": "apps/pos/.workspace except six assigned source-review files and union review", "reason": "Paused stages and other ignored workspaces are not candidate source, approved QA corpus or test oracles; retained without edits"},
            {"scope": "Uncommitted active designs, including food-before-start-restoration-v1", "reason": "Unfrozen source-blind work must remain isolated; not part of earlier baseline QA corpus; neither read nor modified"},
            {"scope": "Central backend executable behavior", "reason": "Owner hold; historical/original metadata preserved opaquely, no service/test/fixture created"},
        ],
        "rules": ["Inventory creation is not case execution", "A missing corpus or mapping is BLOCKED, never an empty PASS",
                  "No oracle alteration, candidate-generated goldens, fake enrollment or in-memory substitutes",
                  "Scripts never launch Gradle/application/runtime tools; lead owns the heavy build slot",
                  "All run packets append under unique directories; failures are retained",
                  "Only explicitly supported structural slices may run from this binding; business observations remain unverified"],
    }
    write_json(output / "BINDING.json", binding)
    (output / "BINDING-SHA256.txt").write_text(sha((output / "BINDING.json").read_bytes()) + "  BINDING.json\n")
    print(json.dumps({"status": binding["status"], "path": output.relative_to(repo).as_posix(),
                      "baseline": baseline, "candidate": candidate,
                      "bindingSha256": sha((output / "BINDING.json").read_bytes()),
                      "baselineFiles": len(base_records), "candidateFiles": len(candidate_records),
                      "casesExecuted": 0}, indent=2))


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", default=str(Path(__file__).resolve().parents[4]))
    parser.add_argument("--candidate", help="Exact saved candidate revision supplied by lead")
    parser.add_argument("--output", required=True, help="New unique assigned metadata directory")
    parser.add_argument("--freeze", action="store_true", help="Seal after lead supplies candidate, before any execution")
    prepare(parser.parse_args())


if __name__ == "__main__":
    main()
