#!/usr/bin/env python3
"""Audit existing local sealed evidence and normalize references; never execute tests/code."""
import argparse
from collections import Counter, defaultdict
from datetime import datetime
import hashlib
import json
from pathlib import Path
import stat


QA = Path(__file__).resolve().parents[2]
OUT = QA / "executions/traceability-v1"
PACKETS = {
    "auth-v1": {
        "compile": "20261024T121355.111774Z-compile-8a5ad993babf4c4d92b4e9bd5d2b1c25",
        "execute": "20261024T121611.657589Z-execute-d32432281f9644279a78f159f189977d",
        "compile_sha": "348ea0c743bb7dbef6930c36bdb77768b267249ef276bddf9c9d1b2cd9e33e04",
        "execute_sha": "c1386a979a93e039baeab271ade4e9c1ce83127d733b4426ab4c0c0edc0fa665",
        "freeze_sha": "697f7732ac1b6f24bf7b854b9f605d3cf2b2c48c32b50db2285219fbe5f52018",
        "cases_sha": "e6fa22b836f7fd2c2face14d83544edd8554007faee6214c0ec36492a3c96100",
        "designer": "/root/qa_auth", "executor": "/root/backend",
    },
    "commerce-v1": {
        "compile": "20261024T121637.692329Z-compile-c86fc303e1f94b5c9cdddbbc060464e5",
        "execute": "20261024T121817.436937Z-execute-ac046465e8604449ad71e7dd63a02f22",
        "compile_sha": "e9c7c94c16c67fb0a2d1b3d8718bb229ee4acae085b914f646a971984ba4a132",
        "execute_sha": "ac2d9fab0eb9421facf5744fc009475a72d847d046aca1c27d780e3939201dcd",
        "freeze_sha": "45b4e5cdf94f73fb51726acacfe96f742ca4a61d167ad425d5637a277a2eec0d",
        "cases_sha": "755831e35d5fb93bc2f48828d891b34f4147b103549a97fb05e5ee9716ea9d04",
        "designer": "/root/qa_commerce", "executor": "/root/qa_auth",
    },
}
SOURCE_FINGERPRINT = "bc1708a6b8a8369261cfe2df084de6e88a7ed8dc68b4f8d305faac8409440bbe"


def encoded(value):
    return (json.dumps(value, ensure_ascii=False, sort_keys=True, indent=2) + "\n").encode()


def sha(data):
    return hashlib.sha256(data).hexdigest()


def need(condition, message):
    if not condition:
        raise ValueError(message)


def read_hash(path):
    before = path.lstat()
    need(stat.S_ISREG(before.st_mode), "Nonregular evidence file: " + str(path))
    h = hashlib.sha256()
    with path.open("rb") as stream:
        for data in iter(lambda: stream.read(1024 * 1024), b""):
            h.update(data)
    after = path.lstat()
    need((before.st_ino, before.st_size, before.st_mtime_ns) == (after.st_ino, after.st_size, after.st_mtime_ns), "Evidence changed during read: " + str(path))
    return {"bytes": after.st_size, "sha256": h.hexdigest()}


def ref(path):
    return {"path": str(path.relative_to(QA)), **read_hash(path)}


def write_once(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    if path.exists():
        need(path.read_bytes() == data, "Refusing to overwrite audit/normalization: " + str(path))
    else:
        with path.open("xb") as stream:
            stream.write(data)


def time_value(text):
    value = datetime.fromisoformat(text.replace("Z", "+00:00"))
    need(value.tzinfo is not None, "Naive evidence timestamp")
    return value.timestamp()


class Packet:
    def __init__(self, path, expected_sha=None):
        self.path = path
        need(path.is_relative_to(QA / "executions"), "Packet outside local QA executions")
        need(not any(p.is_symlink() for p in [path, *path.parents] if p.is_relative_to(QA)), "Symlink in packet root")
        self.manifest_ref = ref(path / "packet-manifest.json")
        if expected_sha:
            need(self.manifest_ref["sha256"] == expected_sha, "Pinned packet manifest hash changed")
        self.manifest = json.loads((path / "packet-manifest.json").read_bytes())
        self.sealed = self.manifest.get("sealed_at", self.manifest.get("sealed_utc"))
        seal_time = time_value(self.sealed) if self.sealed else None
        self.files = {}
        self.mtimes = {}
        pending = [path]
        while pending:
            for child in sorted(pending.pop().iterdir()):
                info = child.lstat()
                need(not stat.S_ISLNK(info.st_mode), "Symlink in sealed packet")
                if stat.S_ISDIR(info.st_mode):
                    pending.append(child)
                    continue
                if child == path / "packet-manifest.json":
                    continue
                name = str(child.relative_to(path))
                self.files[name] = read_hash(child)
                self.mtimes[name] = info.st_mtime
                if seal_time is not None:
                    need(info.st_mtime <= seal_time + .001, "Evidence mtime after seal: " + name)
        need(self.files == self.manifest["files"], "Sealed packet file membership/size/hash mismatch: " + str(path))

    def data(self, name):
        need(name in self.files, "Unsealed referenced file: " + name)
        raw = (self.path / name).read_bytes()
        need(sha(raw) == self.files[name]["sha256"], "Evidence changed after hash audit: " + name)
        return raw

    def json(self, name):
        return json.loads(self.data(name))

    def ref(self, name):
        need(name in self.files, "Unsealed evidence reference: " + name)
        return {"path": str((self.path / name).relative_to(QA)), **self.files[name]}

    def record(self):
        return {
            "packet_path": str(self.path.relative_to(QA)), "packet_manifest_ref": self.manifest_ref,
            "sealed_at": self.sealed, "verified_file_count": len(self.files),
            "verified_total_bytes": sum(v["bytes"] for v in self.files.values()),
            "all_membership_sizes_and_hashes_match": True, "no_file_mtime_after_seal": True if self.sealed else None,
            "immutability_limit_verbatim": self.manifest.get("immutability", "UNTIMESTAMPED_NON_POS_DIAGNOSTIC; manifest supplies file hashes but no seal time or immutability claim."),
            "binary_and_private_files": "Hashed only for seal integrity; not parsed, displayed, queried, executed or copied into normalized observations.",
        }


def source_record(packet, filename):
    source = packet.json(filename)
    payload = {k: v for k, v in source.items() if k not in ("sha256", "utc", "capture_purpose")}
    # Serialization is the archived local_fingerprint provenance format, not a new oracle.
    actual = sha(json.dumps(payload, sort_keys=True, separators=(",", ":")).encode())
    need(actual == source["sha256"], "Source manifest canonical fingerprint mismatch")
    need(actual == SOURCE_FINGERPRINT, "Unexpected source identity for the assigned sealed packet")
    for name, entry in source["files"].items():
        need(packet.files.get("source-inputs/" + name) == {"bytes": entry["bytes"], "sha256": entry["sha256"]}, "Archived source bytes do not match manifest: " + name)
    return {
        "manifest_ref": packet.ref(filename), "declared_canonical_fingerprint": actual,
        "canonical_fingerprint_reproduced": True, "archived_source_entry_count": len(source["files"]),
        "source_coverage_verbatim": {k: v for k, v in source.items() if k not in ("files", "sha256", "utc", "capture_purpose")},
        "capture_utc": source.get("utc", ""),
    }


def frozen_data(suite, packet):
    spec = PACKETS[suite]
    need(packet.files["frozen/FREEZE-MANIFEST.json"]["sha256"] == spec["freeze_sha"], "Frozen manifest mismatch")
    need(packet.files["frozen/cases.json"]["sha256"] == spec["cases_sha"], "Frozen cases mismatch")
    manifest = packet.json("frozen/FREEZE-MANIFEST.json")
    for f in manifest["files"]:
        expected = {"bytes": f["bytes"], "sha256": f["sha256"]}
        need(packet.files.get("frozen/" + f["path"]) == expected, "Frozen packet member mismatch")
        need(read_hash(QA / "freezes" / suite / f["path"]) == expected, "Current frozen input changed")
    need(read_hash(QA / "freezes" / suite / "FREEZE-MANIFEST.json")["sha256"] == spec["freeze_sha"], "Live freeze manifest changed")
    return packet.json("frozen/cases.json")


def frozen_ref(suite, ci, *tail):
    pointer = "/cases/" + str(ci) + "".join("/" + str(p).replace("~", "~0").replace("/", "~1") for p in tail)
    return {"path": "freezes/" + suite + "/cases.json", "sha256": PACKETS[suite]["cases_sha"], "json_pointer": pointer}


def runtime_record(compiled, executed):
    runtime = compiled.json("runtime-manifest.json")
    java = executed.json("java-invocation.json")
    need(java["runtime_manifest_sha256"] == compiled.files["runtime-manifest.json"]["sha256"], "Java runtime manifest link mismatch")
    for path, value in runtime["files"].items():
        need(compiled.files.get(path) == {"bytes": value["bytes"], "sha256": value["sha256"]}, "Runtime byte manifest mismatch")
    need(sum(v["bytes"] for v in runtime["files"].values()) == runtime["total_bytes"], "Runtime byte total mismatch")
    command = java["command"]
    index = command.index("-cp")
    paths = [str(compiled.path / p["archive"]) for p in runtime["classpath"] if p["archive"] is not None]
    need(command[index + 1].split(":") == paths, "Java classpath does not use the sealed archive in order")
    need(command[0] == runtime["java_executable"] and command[index + 2] == runtime["main_class"], "Java binary/main-class descriptor mismatch")
    return {"runtime_manifest_ref": compiled.ref("runtime-manifest.json"), "java_invocation_ref": executed.ref("java-invocation.json"),
            "archived_runtime_files": len(runtime["files"]), "archived_runtime_bytes": runtime["total_bytes"],
            "invoked_archived_classpath_entries": len(paths), "classpath_and_main_class_match": True,
            "main_class": runtime["main_class"], "java_executable": runtime["java_executable"],
            "java_language_version": runtime["java_language_version"],
            "toolchain_declared_checks": runtime["toolchain_checked_files"],
            "toolchain_coverage_limit_verbatim": runtime["toolchain_coverage_limit"],
            "current_external_toolchain_rechecked": False, "application_or_junit_execution_by_auditor": False}


def network_record(packet, filename, invocation, expected_hash, logname):
    proof = packet.json(filename)
    need(packet.files[filename]["sha256"] == expected_hash, "Network evidence hash mismatch")
    need(proof["invocation"] == invocation and proof["namespace"] != proof["parent_namespace"], "Network invocation/namespace identity mismatch")
    rows = [json.loads(line.split(" ", 1)[1]) for line in packet.data(logname).decode().splitlines() if line.startswith("UKKERA_NETWORK_PREFLIGHT ")]
    need(bool(rows) and all(r["invocation"] == invocation for r in rows), "Network log belongs to a different invocation")
    initial = next(r for r in rows if r["stage"] == "INITIAL_KERNEL_NETWORK_STATE")
    final = next(r for r in rows if r["stage"] == "FINAL_KERNEL_NETWORK_STATE")
    need(initial["facts"]["namespace"] == final["facts"]["namespace"] == proof["namespace"], "Network namespace trace mismatch")
    need(initial["facts"]["interfaces_and_addresses"] == proof["interface_address_observation_before"] and final["facts"]["interfaces_and_addresses"] == proof["interface_address_observation_after"], "Network interface evidence mismatch")
    need(initial["facts"]["routes"] == proof["route_observation_before"] and final["facts"]["routes"] == proof["route_observation_after"], "Network route evidence mismatch")
    for row in rows:
        if row["stage"] == "NUMERIC_CONNECT_RESULT":
            need(proof["numeric_external_connect_results"][row["facts"]["family"]] == row["facts"]["errno_name"], "Network refusal trace mismatch")
    return {"proof_ref": packet.ref(filename), "log_ref": packet.ref(logname), "own_invocation_bound": True,
            "borrowed_from_other_run": False, "recorded_proof_verbatim": proof,
            "qualification": "Evidence consistency only. No probe rerun, real LAN, P2pKit, hardware or hostile-code isolation claim."}


def ownership(suite):
    spec = PACKETS[suite]
    return {"designer": spec["designer"], "executor_wiring_author": spec["executor"], "actual_launcher": "/root",
            "launcher_provenance": "Explicit lead assignment/attestation; launcher is not independently named in native packet ownership.",
            "registered_observed_component_owners": ["/root", "/root/independent_review"] + (["/root/sales"] if suite == "commerce-v1" else []),
            "component_owner_basis": "Lead-approved core/endpoint, auth/security and (commerce only) cash/sales register, not new implementation inference.",
            "whole_case_implementer_applicability": "UNKNOWN for unbound/untested portions; do not substitute observed component owners for every case obligation."}


def base_observation(suite, ci, ai, case, identifier, evidence, remaining):
    return {"observation_id": identifier, "case_id": case["case_id"],
            "target_key": suite + ":" + case["case_id"] + "/assertions/" + str(ai),
            "frozen_ref": frozen_ref(suite, ci, "assertions", ai), "slice_scope": "COMPONENT",
            "execution_ownership": ownership(suite), "platform_profile_id": "",
            "network_profile": "ISOLATED_HOST_NO_EXTERNAL_NETWORK_NOT_REAL_LAN",
            "layer": "HOST_PRODUCTION_SERVICE_PERSISTENCE_COMPONENT_NOT_COMPLETE_REQUIRED_LAYER",
            "execution_mode": "DIRECT_LOCAL_ENDPOINT_AND_REAL_ROOM_WITH_SYNTHETIC_TRUST",
            "remaining_obligations": remaining, "remaining_frozen_case_ref": frozen_ref(suite, ci),
            "evidence_refs": evidence, "whole_assertion_pass": False, "whole_case_pass": False}


def auth_observations(packet, frozen):
    wiring = packet.json("wiring/wiring.json")
    native = packet.json("results.json")
    raw = [json.loads(line) for line in packet.data("observations.jsonl").decode().splitlines()]
    invocation = native["invocation"]
    need([r["sequence"] for r in raw] == list(range(1, len(raw) + 1)), "Auth observation sequence is not contiguous")
    need(all(r["invocation"] == invocation and r["schema"] == "independent-auth-observation/v1" for r in raw), "Auth observation invocation/schema mismatch")
    need(not native["malformed_evidence"], "Native auth report records malformed evidence")
    sources = {c["case_id"]: (ci, c) for ci, c in enumerate(frozen["cases"])}
    need(len(native["cases"]) == len(sources) and {c["case_id"] for c in native["cases"]} == set(sources), "Auth case identity inventory mismatch")
    targets, native_targets = {}, {}
    for c in native["cases"]:
        ci, original = sources[c["case_id"]]
        need(not c["full_case_verified"], "Unexpected native full-case acceptance")
        need(c["environment_obligations"] == original["environment"], "Auth environment requirements were changed")
        need(c["owner_decision_dependencies"] == original["owner_decision_dependencies"] and c["behavior_contract_dependencies"] == original["behavior_contract_dependencies"], "Auth dependency requirements were changed")
        need(len(c["assertions"]) == len(original["assertions"]), "Auth assertion inventory mismatch")
        for ai, (a, authored) in enumerate(zip(c["assertions"], original["assertions"])):
            need(a["assertion_id"] == authored["assertion_id"] and a["frozen_expected"] == authored["expected"] and not a["full_assertion_verified"], "Auth frozen assertion mismatch or acceptance overclaim")
            targets[a["assertion_id"]] = (ci, ai, original)
            native_targets[a["assertion_id"]] = a
        need(len(c["variants"]) == len(original["variants"]), "Auth variant inventory mismatch")
        for a, b in zip(c["variants"], original["variants"]):
            need(a["variant_id"] == b["variant_id"] and a["frozen_expected"] == b["expected"] and a["status"] == "NOT_RUN", "Auth variant identity/coverage changed")
    registry = {r["slice_id"]: r for r in wiring["slice_registry"]}
    slices = [r for r in raw if r["kind"] == "slice"]
    need(len(slices) == len(registry) and {r["id"] for r in slices} == set(registry), "Auth planned slice inventory does not match actual observations")
    normalized, mapped = [], defaultdict(list)
    for row in slices:
        declared = registry[row["id"]]
        need(row["assertion_ids"] == declared["assertion_ids"] and row["coverage"] == declared["coverage"] == "PARTIAL", "Auth slice binding changed")
        status = {"PASS_SLICE": "PARTIAL", "FAIL_SLICE": "FAIL"}.get(row["outcome"])
        need(status is not None, "Unknown auth slice outcome retained for review, not inferred")
        for aid in row["assertion_ids"]:
            ci, ai, case = targets[aid]
            native_a = native_targets[aid]
            mapped[aid].append({"slice_id": row["id"], "observation_sequence": row["sequence"], "outcome": row["outcome"], "coverage": row["coverage"]})
            obs = base_observation("auth-v1", ci, ai, case, row["id"] + "@" + aid,
                                   [packet.ref("observations.jsonl"), packet.ref("results.json"), packet.ref("wiring/wiring.json")],
                                   [native_a["remaining_obligations"], *native["global_not_run"]])
            obs.update({"status": status, "variant_id": "EXECUTOR_PARTIAL_SLICE:" + row["id"],
                        "observed_result": json.dumps(row["facts"], ensure_ascii=False, sort_keys=True),
                        "native_slice_id": row["id"], "native_observation_sequence": row["sequence"],
                        "native_assertion_id": aid, "native_outcome": row["outcome"],
                        "procedure_scope_verbatim": declared["procedure_scope"],
                        "native_observation_ref": {**packet.ref("observations.jsonl"), "line_one_based": row["sequence"]}})
            normalized.append(obs)
    for aid, a in native_targets.items():
        need(a["slices"] == mapped[aid], "Auth result slice index differs from raw evidence")
    actual_assertions = dict(Counter(a["status"] for a in native_targets.values()))
    actual_cases = dict(Counter(c["status"] for c in native["cases"]))
    need(actual_assertions == native["assertion_status_counts"] and actual_cases == native["case_status_counts"], "Auth supplied status totals mismatch")
    need(native["full_assertion_pass_count"] == native["full_case_pass_count"] == 0, "Auth complete-pass overclaim")
    return normalized, {"raw_observation_count": len(raw), "raw_observation_kinds": dict(Counter(r["kind"] for r in raw)),
                        "distinct_planned_observed_slices": len(slices), "normalized_assertion_slice_links": len(normalized),
                        "one_slice_may_link_multiple_assertions": True, "native_assertion_counts": actual_assertions,
                        "native_case_counts": actual_cases, "frozen_assertion_texts_preserved": len(targets),
                        "source_result_ref": packet.ref("results.json"), "remaining_obligations_verbatim": native["global_not_run"],
                        "runtime_observation_verbatim": raw[0]}, raw[0]["facts"]


def commerce_observations(packet, frozen):
    native = packet.json("verdict-inventory.after.json")
    summary = packet.json("summary.json")
    runtime_input = packet.json("runtime-input.json")
    binding = packet.json("wiring/BINDING-v1.json")
    run = packet.json("run.json")
    need(runtime_input["binding"] == binding and run["binding_sha256"] == packet.files["wiring/BINDING-v1.json"]["sha256"], "Commerce binding identity mismatch")
    need(native["frozen_cases_sha256"] == summary["frozen_cases_sha256"] == PACKETS["commerce-v1"]["cases_sha"], "Commerce native frozen hash mismatch")
    sources = {c["case_id"]: (ci, c) for ci, c in enumerate(frozen["cases"])}
    need(len(native["cases"]) == len(sources) and {c["case_id"] for c in native["cases"]} == set(sources), "Commerce case inventory mismatch")
    for c in runtime_input["cases"]:
        need(c == sources[c["case_id"]][1], "Commerce runtime case inputs were changed from the frozen design")
    indexed_components = defaultdict(list)
    normalized = []
    for component in native["components"]:
        ci, case = sources[component["case_id"]]
        ai = component["assertion_ordinal"] - 1
        need(0 <= ai < len(case["assertions"]), "Commerce component assertion ordinal not in frozen case")
        need(not component["whole_assertion_pass"], "Commerce component claims whole-assertion PASS")
        need(component["variant"] in packet.json("frozen/variant-matrix.json")["variants"], "Commerce component variant absent from frozen matrix")
        evidence = [packet.ref(name) for name in component["evidence"]]
        need(bool(evidence), "Commerce component has no sealed raw evidence")
        status = {"MATCHED_COMPONENT": "PARTIAL", "FAIL": "FAIL", "BLOCKED": "BLOCKED"}.get(component["status"])
        need(status is not None, "Unrecognized commerce component status, no inference")
        obs = base_observation("commerce-v1", ci, ai, case, component["id"], evidence + [packet.ref("verdict-inventory.after.json"), packet.ref("wiring/BINDING-v1.json")], component["remaining_obligations"])
        obs.update({"status": status, "variant_id": component["variant"] + ":COMPONENT_ONLY",
                    "observed_result": json.dumps(component["observed"], ensure_ascii=False, sort_keys=True),
                    "native_component_id": component["id"], "native_status": component["status"],
                    "native_assertion_ordinal_one_based": component["assertion_ordinal"],
                    "component_description_verbatim": component["description"],
                    "expected_from_frozen_handling": "Native executor comparator is preserved in native evidence, not adopted as a new oracle. Target expectation is the unchanged full frozen assertion.",
                    "native_component_ref": {**packet.ref("verdict-inventory.after.json"), "json_pointer": "/components/" + str(len(normalized))}})
        normalized.append(obs)
        indexed_components[(case["case_id"], ai)].append(component["id"])
    all_assertion_statuses = []
    for row in native["cases"]:
        ci, case = sources[row["case_id"]]
        # The archived executor uses sorted compact UTF-8 JSON for its case hash.
        case_hash = sha(json.dumps(case, ensure_ascii=False, sort_keys=True, separators=(",", ":")).encode())
        need(row["frozen_case_sha256"] == case_hash, "Commerce native canonical case hash mismatch")
        need(len(row["assertions"]) == len(case["assertions"]), "Commerce assertion count mismatch")
        for ai, a in enumerate(row["assertions"]):
            need(a["ordinal"] == ai + 1 and a["frozen_text"] == case["assertions"][ai], "Commerce frozen assertion ordinal/text mismatch")
            need(a["observations"] == indexed_components[(case["case_id"], ai)], "Commerce result component index mismatch")
            all_assertion_statuses.append(a["status"])
    case_counts = dict(Counter(c["status"] for c in native["cases"]))
    component_counts = dict(Counter(c["status"] for c in native["components"]))
    need(case_counts == {k: v for k, v in summary["case_status_counts"].items() if v}, "Commerce case status totals mismatch")
    need(component_counts == {k: v for k, v in summary["component_status_counts"].items() if v}, "Commerce component status totals mismatch")
    need(not native["any_case_pass"] and summary["complete_case_passes"] == summary["complete_assertion_passes"] == summary["original_scenario_passes"] == 0, "Commerce full-pass overclaim")
    return normalized, {"native_component_counts": component_counts, "normalized_assertion_component_links": len(normalized),
                        "native_case_counts": case_counts, "native_assertion_counts": dict(Counter(all_assertion_statuses)),
                        "frozen_assertion_texts_preserved": len(all_assertion_statuses),
                        "runtime_case_objects_byte_semantic_equal_to_frozen": len(runtime_input["cases"]),
                        "source_result_ref": packet.ref("verdict-inventory.after.json"), "summary_ref": packet.ref("summary.json"),
                        "binding_ref": packet.ref("wiring/BINDING-v1.json"), "remaining_obligations_verbatim": native["limitations"]}, {"os_name": "Linux", "runtime_descriptor_ref": packet.ref("java-invocation.json"), "platform_qualification": "NONE_HOST_COMPONENTS_ONLY"}


def audit_pair(suite):
    spec = PACKETS[suite]
    compiled = Packet(QA / "executions" / suite / spec["compile"], spec["compile_sha"])
    executed = Packet(QA / "executions" / suite / spec["execute"], spec["execute_sha"])
    need(compiled.sealed and executed.sealed, "Active execution/compile packet must have recorded seal time")
    frozen_data(suite, compiled)
    frozen = frozen_data(suite, executed)
    if suite == "auth-v1":
        cfinal, efinal = compiled.json("execution.json"), executed.json("execution.json")
        invocation = efinal["invocation"]
        before, after = "source-before.json", "source-after.json"
        compile_before, compile_after = before, after
        need(efinal["compiled_packet_manifest_sha256"] == compiled.manifest_ref["sha256"], "Auth compile seal link mismatch")
        phase = efinal["phases"][0]
        started, finished = phase["started_at"], phase["finished_at"]
        compile_start, compile_finish = cfinal["phases"][0]["started_at"], cfinal["phases"][0]["finished_at"]
        proof_name, log_name = "network-proof.json", "isolated.log"
        observation_files = ["observations.jsonl"]
        need(efinal["source_unchanged"] and efinal["independent_inputs_unchanged"], "Auth final metadata reports unstable inputs")
        need(executed.files["wiring/wiring.json"] == compiled.files["wiring/wiring.json"] and executed.files["wiring/README.md"] == compiled.files["wiring/README.md"], "Auth wiring changed between compile/execute")
        for group, prefix in (("freeze", "frozen/"), ("wiring", "wiring/")):
            for name, entry in efinal["independent_inputs_before"][group].items():
                need(executed.files[prefix + name] == {"bytes": entry["bytes"], "sha256": entry["sha256"]}, "Auth claimed independent-input capture differs from packet")
        normalized, mapping, runtime_facts = auth_observations(executed, frozen)
        need(efinal["status"] == "PARTIAL_AUTH_SLICES_NOT_APPLICATION_ACCEPTANCE" and phase["exit_code"] == 0, "Auth packet is not the assigned completed partial execution")
    else:
        cfinal, efinal = compiled.json("compile-result.json"), executed.json("execution-result.json")
        invocation = efinal["invocation"]
        before, after = "source-before-execution.json", "source-after-execution.json"
        compile_before, compile_after = "source-before-compile.json", "source-after-compile.json"
        phase = executed.json("execution.process.json")
        started, finished = phase["started_utc"], phase["finished_utc"]
        compile_start, compile_finish = cfinal["started_utc"], cfinal["finished_utc"]
        proof_name, log_name = "network-isolation.json", "execution.log"
        observation_files = [p for p in executed.files if p.startswith("observations/")]
        need(efinal["source_stable"] and efinal["runtime_stable"] and efinal["frozen_inputs_unchanged"], "Commerce final metadata reports unstable inputs")
        need(executed.files["wiring/BINDING-v1.json"] == compiled.files["wiring/BINDING-v1.json"], "Commerce binding changed between compile/execute")
        normalized, mapping, runtime_facts = commerce_observations(executed, frozen)
        need(efinal["status"] == "PARTIAL_COMMERCE_SLICES_NOT_APPLICATION_ACCEPTANCE" and phase["exit_code"] == 0, "Commerce packet is not the assigned completed partial execution")
    need(cfinal["status"] == "COMPILED_NOT_EXECUTED", "Preparation is not a completed compile packet")
    need(efinal["compiled_packet"] == str(compiled.path), "Execution points to a different compile packet")
    need(not efinal["application_acceptance"] and efinal["central_backend"] == "HELD_NOT_RUN", "Native acceptance/central-scope mismatch")
    sources = {"compile_before": source_record(compiled, compile_before), "compile_after": source_record(compiled, compile_after),
               "execution_before": source_record(executed, before), "execution_after": source_record(executed, after)}
    runtime = runtime_record(compiled, executed)
    network = network_record(executed, proof_name, invocation, efinal["network_proof_sha256"], log_name)
    need(compile_start <= compile_finish, "Compile phase timestamp order mismatch")
    need(time_value(compile_finish) <= time_value(compiled.sealed) <= time_value(started) <= time_value(finished) <= time_value(executed.sealed), "Compile/execute/seal temporal order mismatch")
    need(executed.files[log_name]["sha256"] == phase["log_sha256"], "Execution log hash mismatch")
    need(all(time_value(started) <= executed.mtimes[p] <= time_value(finished) for p in observation_files), "Observation file mtime outside the actual process interval")
    if suite == "auth-v1":
        need(runtime_facts["network_namespace"] == network["recorded_proof_verbatim"]["namespace"], "Auth JVM observation namespace mismatch")
    adapter_bytes = Path(__file__).read_bytes()
    adapter_sha = sha(adapter_bytes)
    adapter_snapshot = OUT / "audits/adapter-snapshots" / (adapter_sha + ".py.txt")
    write_once(adapter_snapshot, adapter_bytes)
    record = {
        "schema": "independent-sealed-execution-provenance-audit/v1", "audit_role": "Post-freeze evidence/traceability audit; not test design or application execution",
        "auditor": "/root/qa_scope", "suite": suite, "ownership": ownership(suite),
        "compile_packet": compiled.record(), "execution_packet": executed.record(), "source_integrity": sources,
        "runtime_integrity": runtime, "network_evidence": network, "frozen_identity_mapping": mapping,
        "timeline": {"compile_started": compile_start, "compile_process_finished": compile_finish, "compile_sealed": compiled.sealed,
                     "execution_process_started": started, "execution_process_finished": finished, "execution_sealed": executed.sealed,
                     "observation_files_in_process_interval": len(observation_files),
                     "observation_mtime_min": min(executed.mtimes[p] for p in observation_files), "observation_mtime_max": max(executed.mtimes[p] for p in observation_files),
                     "qualification": "Recorded local clocks and sealed file mtimes, not independent timestamp attestation; auth rows carry sequence IDs, not individual wall times."},
        "audit_discrepancies": [], "audit_status": "SEALED_METADATA_AND_FROZEN_IDENTITY_CONSISTENT_PARTIAL_ONLY",
        "full_assertion_case_scenario_passes": 0, "physical_status": "NOT_VERIFIED", "central_status": "DEFERRED_OWNER_GATE",
        "limitations": ["No test/self-test/probe/Java/Gradle or application code was executed by the auditor.",
                        "Packet sources were hashed for provenance; only archived provenance serialization/packet-format definitions were read, never imported or executed.",
                        "No new expected results are derived; native component comparators are not adopted as additional frozen oracles.",
                        "Component matches do not qualify whole assertions/cases/scenarios, real LAN/UI/hardware or every required failure variant.",
                        "No claim of hostile-root tamper resistance, complete external environment capture, or independently witnessed launcher identity."],
        "adapter_ref": ref(adapter_snapshot),
    }
    destination = OUT / "audits" / suite / executed.path.name / ("adapter-" + adapter_sha[:16])
    write_once(destination / "audit.json", encoded(record))
    write_once(destination / "compile-packet-manifest.json", (compiled.path / "packet-manifest.json").read_bytes())
    write_once(destination / "execution-packet-manifest.json", (executed.path / "packet-manifest.json").read_bytes())
    audit_ref = ref(destination / "audit.json")
    for row in normalized:
        row["evidence_refs"] += [executed.ref(proof_name), executed.ref("java-invocation.json"), audit_ref]
        row["provenance_audit_ref"] = audit_ref
    result = {
        "schema": "independent-execution-result/v1", "run_id": executed.path.name, "attempt_id": invocation,
        "executor": spec["executor"], "launcher": "/root", "designer": spec["designer"],
        "ownership_provenance": ownership(suite), "freeze_id": suite, "freeze_manifest_sha256": spec["freeze_sha"],
        "source": {"revision": "local-source-sha256:" + SOURCE_FINGERPRINT, "manifest_ref": executed.ref(before),
                   "after_manifest_ref": executed.ref(after), "canonical_fingerprint": SOURCE_FINGERPRINT,
                   "source_coverage_ref": audit_ref, "git_revision_claim": False},
        "environment": {"environment_id": suite + ":" + invocation + ":ISOLATED_HOST_COMPONENTS_ONLY",
                        "runtime_facts": runtime_facts, "runtime_manifest_ref": compiled.ref("runtime-manifest.json"),
                        "network_proof_ref": executed.ref(proof_name), "audit_ref": audit_ref,
                        "physical_platform_qualification": "NOT_VERIFIED", "central_status": "DEFERRED_OWNER_GATE"},
        "observations": normalized, "normalization": "Exact frozen addresses; native successful components/slices map only to PARTIAL. No extra case or oracle authored.",
        "native_execution_ref": executed.ref("execution.json" if suite == "auth-v1" else "execution-result.json"),
        "native_result_ref": mapping["source_result_ref"], "native_packet_manifest_ref": executed.manifest_ref,
        "paired_compile_packet_manifest_ref": compiled.manifest_ref,
    }
    write_once(destination / "normalized-result.json", encoded(result))
    return record, destination / "normalized-result.json"


def preserve_non_pos_history(suite):
    """Append immutable native metadata/diagnostics, never convert preparation into case results."""
    spec = PACKETS[suite]
    records = []
    root = QA / "executions" / suite
    for path in sorted(root.iterdir()):
        if not path.is_dir() or path.name >= spec["execute"]:
            continue
        packet = Packet(path) if (path / "packet-manifest.json").exists() else None
        status_path = next((path / n for n in ("execution.json", "compile-result.json", "execution-result.json", "run.json") if (path / n).exists()), None)
        if status_path is None:
            continue
        native = json.loads(status_path.read_bytes())
        snapshots = []
        for file in sorted(path.iterdir()):
            if not file.is_file() or file.suffix not in {".json", ".jsonl", ".log"}:
                continue
            meta = ref(file)
            blob = OUT / "audits" / "non-pos-evidence" / "snapshots" / (meta["sha256"] + file.suffix)
            raw = file.read_bytes()
            need(sha(raw) == meta["sha256"], "Native preparation metadata changed during preservation")
            write_once(blob, raw)
            snapshots.append({"original_ref": meta, "preserved_ref": ref(blob)})
        record = {"suite": suite, "run_path": str(path.relative_to(QA)), "invocation": native.get("invocation", ""),
                  "native_status": native.get("status", ""), "native_gate_reason": native.get("gate_reason", ""),
                  "classification": "NON_POS_PREPARATION_FAILURE_OR_ENVIRONMENT_DIAGNOSTIC",
                  "case_assertion_observations_imported": 0, "native_metadata_ref": ref(status_path),
                  "packet_integrity": packet.record() if packet else {"status": "UNSEALED_PLANNING_OR_ENVIRONMENT_METADATA_NO_EXECUTION_CREDIT"},
                  "snapshots": snapshots,
                  "preservation_note": "Earlier failures/source changes/blocked isolation and preparations retained separately, never overwritten by subsequent successful slices."}
        write_once(OUT / "audits" / "non-pos-evidence" / (suite + "--" + path.name + ".json"), encoded(record))
        records.append(record)
    index = {"schema": "independent-non-pos-evidence-register/v1", "suite": suite, "cutoff_before_execution": spec["execute"],
             "records": records, "count": len(records), "no_pos_case_acceptance": True}
    write_once(OUT / "audits" / "non-pos-evidence" / (suite + "-index.json"), encoded(index))
    return index


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--suite", required=True, choices=PACKETS)
    args = parser.parse_args()
    try:
        record, result_path = audit_pair(args.suite)
        history = preserve_non_pos_history(args.suite)
    except (OSError, ValueError, KeyError, TypeError) as error:
        problem = {"schema": "independent-sealed-evidence-audit-discrepancy/v1", "suite": args.suite,
                   "status": "AUDIT_STOPPED_NO_IMPORT_AUTHORIZED", "error_type": type(error).__name__, "detail": str(error),
                   "application_execution": False, "adapter_ref": ref(Path(__file__).resolve())}
        raw = encoded(problem)
        write_once(OUT / "audits/discrepancies" / (sha(raw) + ".json"), raw)
        print(json.dumps(problem, ensure_ascii=False, sort_keys=True))
        raise SystemExit(1)
    print(json.dumps({"suite": args.suite, "audit_status": record["audit_status"], "identity_mapping": record["frozen_identity_mapping"],
                      "normalized_result": str(result_path.relative_to(QA)), "non_pos_packets_preserved": history["count"],
                      "full_passes": 0, "application_execution_by_auditor": False}, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
