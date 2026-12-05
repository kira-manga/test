#!/usr/bin/env python3
"""Synthetic frozen-case slices; no producer, build, signals or qualification."""

import argparse
from contextlib import contextmanager
from copy import deepcopy
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import stat
import sys

sys.dont_write_bytecode = True


def digest(content):
    return hashlib.sha256(content).hexdigest()


def encoded(value):
    return json.dumps(value, sort_keys=True, indent=2, ensure_ascii=False).encode() + b"\n"


def seal(root, expected):
    observed = {name: digest((root / name).read_bytes()) for name in expected}
    if observed != expected:
        raise ValueError("Input seal mismatch; no execution is permitted")
    return observed


def exclusive(path, content):
    path.parent.mkdir(mode=0o700, parents=True, exist_ok=True)
    with path.open("xb") as stream:
        stream.write(content)
    path.chmod(0o444)


class SyntheticDescriptors:
    """Only the filesystem protocol consumed by the production Capture class."""

    @staticmethod
    def no_symlinks(path):
        path = Path(path).absolute()
        if any(node.is_symlink() for node in (path, *path.parents)):
            raise ValueError("Synthetic fixture has a symlink")
        return path

    @staticmethod
    @contextmanager
    def parent_descriptor(path):
        descriptor = os.open(path.parent, os.O_RDONLY | os.O_DIRECTORY | os.O_NOFOLLOW | os.O_CLOEXEC)
        try:
            yield descriptor
        finally:
            os.close(descriptor)

    @staticmethod
    def metadata(info):
        return (info.st_dev, info.st_ino, info.st_mode, info.st_uid, info.st_gid,
                info.st_nlink, info.st_size, info.st_mtime_ns, info.st_ctime_ns)


class Fixture:
    def __init__(self, directory, specification, binding, schedule=False):
        self.directory = directory
        self.root = directory / "synthetic"
        self.root.mkdir(mode=0o700, parents=True)
        self.binding = binding
        self.semantic = next(item for item in specification["fixtures"] if item["id"] == "F-SEMANTIC")
        self.schedule = next(item for item in specification["fixtures"] if item["id"] == "F-SCHEDULE")
        self.artifacts = {item["label"]: item for item in self.semantic["artifacts"]}
        self.paths = {}
        for label, artifact in self.artifacts.items():
            content = artifact["exact_utf8_bytes"].encode("utf-8")
            if len(content) != artifact["byte_count"]:
                raise ValueError("Frozen artifact byte count disagrees with its exact input")
            path = self.root / "artifacts" / (label + ".bin")
            exclusive(path, content)
            self.paths[label] = path
        self.run_id = "1" * 32
        self.kind = "producer"
        self.prefix = (".workspace/sdk-builds/" + binding.SOURCE_RECIPE +
                       "/preparation/" + self.run_id + "/")
        inventory = self.schedule["resolutions"] if schedule else self.semantic["resolutions"]
        resolutions = [self.resolution(index, item, android=not schedule)
                       for index, item in enumerate(inventory, 1)]
        self.observation = {
            "schema": 4, "protocol": binding.PRODUCER_ARTIFACT_PROTOCOL,
            "sourceRecipeSha256": binding.SOURCE_RECIPE, "kind": self.kind,
            "runId": self.run_id, "coverage": deepcopy(binding.PRODUCER_ARTIFACT_COVERAGE),
            "resolutions": resolutions,
            "drain": {"complete": True, "startedOccurrenceCount": len(resolutions),
                      "drainedOccurrenceCount": len(resolutions), "activeCallbackCount": 0},
        }
        self.candidate = {
            "schema": 2, "protocol": binding.INPUT_PROTOCOL,
            "sourceRecipeSha256": binding.SOURCE_RECIPE, "kind": self.kind,
            "runId": self.run_id, "complete": True, "failure": None,
            "finishedAtNs": 10, "context": {"processId": 501, "ownedProcessGroup": 501,
                                           "verifierOwner": 401},
            "artifactObservation": self.observation,
            "observerFinalization": {"schema": 1, "protocol": binding.PRODUCER_FINALIZATION_PROTOCOL,
                "status": "NONACCEPTING_CANDIDATE",
                "journalPath": self.prefix + self.kind + "-resolution-events.jsonl"},
        }
        self.process_exit = {
            "schema": 1, "protocol": binding.PRODUCER_FINALIZATION_PROTOCOL,
            "sourceRecipeSha256": binding.SOURCE_RECIPE, "kind": "producer",
            "runId": self.run_id, "status": "OWNED_PROCESS_GROUP_TERMINATED", "exitCode": 0,
            "ownedProcessGroup": 501, "verifierOwner": 401, "remainingLiveProcesses": [],
            "exitObservedAtNs": 12, "securityManagerPolicy": "disallow",
        }
        self.original_hashes = {}
        self.invocation_started = False

    def invoke(self, action, *args, **kwargs):
        self.invocation_started = True
        return action(*args, **kwargs)

    @staticmethod
    def component(label):
        if label == "P-C":
            return "PROJECT:fixture.p-c"
        if label == "L-D":
            return "COMPONENT:fixture.local.l-d"
        return "fixture.sdk:" + label.lower() + ":1"

    def module_record(self, label, configuration, path=None):
        path = path or self.paths[label]
        content = path.read_bytes()
        return {"path": str(path), "component": self.component(label), "artifactName": path.name,
                "configuration": configuration, "sha256": digest(content), "bytes": len(content), "mode": 0o444}

    @staticmethod
    def view(name, component_filter, attributes, modules, others):
        return {"name": name, "requestedAttributes": deepcopy(attributes),
                "componentFilter": component_filter, "lenient": True, "variantReselection": False,
                "enumerationComplete": True, "resolvedArtifactCount": len(modules) + len(others),
                "resolvedModuleArtifactCount": len(modules), "resolvedOtherArtifactCount": len(others),
                "resolvedModuleFiles": modules, "resolvedOtherComponents": sorted(others),
                "artifactFailureCount": 0, "artifactFailures": []}

    def resolution(self, index, item, android):
        labels = item["required_artifacts"]
        module_labels = [label for label in labels if label not in ("P-C", "L-D")]
        others = [self.component(label) for label in labels if label in ("P-C", "L-D")]
        role = "COMPILE_CLASSPATH" if item.get("occurrence") == "C1" else "RUNTIME_CLASSPATH"
        if android:
            name = "fixtureCompileClasspath" if role == "COMPILE_CLASSPATH" else "fixtureRuntimeClasspath"
            configuration = ":p2p-core:" + name
            attributes = {"com.android.build.api.attributes.AgpVersionAttr": "9.3.1",
                "org.jetbrains.kotlin.platform.type": "androidJvm",
                "org.gradle.usage": "java-api" if role == "COMPILE_CLASSPATH" else "java-runtime"}
            identity = {"owner": ":p2p-core", "variant": "fixture", "pluginId": "com.android.kotlin.multiplatform.library",
                "androidPluginVersion": "9.3.1", "componentApi": "com.android.build.api.variant.KotlinMultiplatformAndroidVariant",
                "configuration": name, "configurationRole": role, "configurationIdentityChecked": True,
                "canBeResolved": True, "canBeConsumed": False, "attributes": deepcopy(attributes)}
        else:
            caller = "alpha" if item["caller"] == "Caller-Alpha" else "beta"
            configuration = ":fixture-" + caller + ":" + item["display_name"]
            attributes, identity = {}, None
        modules = [self.module_record(label, configuration) for label in module_labels]
        modules.sort(key=lambda entry: entry["path"])
        if android:
            views = [self.view("ORIGINAL_NONPROJECT_ARTIFACTS", "NONPROJECT_COMPONENTS", attributes,
                               modules, [other for other in others if other.startswith("COMPONENT:")]),
                     self.view("ANDROID_NONMODULE_CLASSES_JAR", "NONMODULE_COMPONENTS",
                               {**attributes, "artifactType": "android-classes-jar"}, [], others)]
        else:
            views = [self.view("DEFAULT_ALL_ARTIFACTS", "ALL_COMPONENTS", attributes, modules, others)]
        root = "PROJECT:fixture.root"
        components = sorted({root, *(self.component(label) for label in labels if label != "L-D")})
        resolved = []
        relation = item.get("dependency_relation")
        if relation is not None:
            if (relation not in {"M-A depends on M-B", "M-A depends on M-B; M-E is runtime-only"} or
                    not {"M-A", "M-B"} <= set(labels)):
                raise ValueError("Frozen dependency relation has no supported synthetic mapping")
            # Only the stated frozen relation is projected. These attribute
            # values are declared synthetic inputs, not original variant proof.
            resolved = [{"fromComponent": self.component("M-A"), "requested": self.component("M-B"),
                "selectedComponent": self.component("M-B"), "constraint": False,
                "selectedVariantAttributes": deepcopy(attributes)}]
        return {"index": index, "configuration": configuration, "configurationAttributes": attributes,
                "rootComponent": root, "androidComponent": identity,
                "viewPolicy": "RECORDED_OBSERVER_VIEWS_CALLER_CONFIGURATION_UNCHANGED",
                "optionalCinterop": None, "complete": True, "status": "RESOLVED_OBSERVER_VIEW_NOT_TASK_CONSUMPTION",
                "selectedComponents": components, "resolvedArtifactCount": len(modules) + len(others),
                "resolvedModuleArtifactCount": len(modules), "resolvedOtherArtifactCount": len(others),
                "resolvedModuleFiles": modules, "resolvedDependencies": resolved,
                "unresolvedDependencyCount": 0, "unresolvedDependencies": [],
                "views": views, "missingProjectComponents": [], "missingLocalComponents": [], "drained": True}

    @staticmethod
    def sync_counts(resolution):
        for view in resolution["views"]:
            view["resolvedModuleArtifactCount"] = len(view["resolvedModuleFiles"])
            view["resolvedOtherArtifactCount"] = len(view["resolvedOtherComponents"])
            view["resolvedArtifactCount"] = view["resolvedModuleArtifactCount"] + view["resolvedOtherArtifactCount"]
            view["artifactFailureCount"] = len(view["artifactFailures"])
        original, selected = resolution["views"][0], resolution["views"][-1]
        resolution["resolvedModuleFiles"] = original["resolvedModuleFiles"]
        resolution["resolvedModuleArtifactCount"] = original["resolvedModuleArtifactCount"]
        resolution["resolvedOtherArtifactCount"] = selected["resolvedOtherArtifactCount"]
        resolution["resolvedArtifactCount"] = resolution["resolvedModuleArtifactCount"] + resolution["resolvedOtherArtifactCount"]
        resolution["unresolvedDependencyCount"] = len(resolution["unresolvedDependencies"])

    def omit_module(self, label):
        resolution = self.observation["resolutions"][0]
        resolution["views"][0]["resolvedModuleFiles"] = [entry for entry in resolution["resolvedModuleFiles"]
                                                          if entry["component"] != self.component(label)]
        self.sync_counts(resolution)

    def omit_nonmodule(self, label):
        resolution = self.observation["resolutions"][0]
        resolution["views"][-1]["resolvedOtherComponents"].remove(self.component(label))
        key = "missingProjectComponents" if label == "P-C" else "missingLocalComponents"
        resolution[key] = [self.component(label)]
        resolution.update(complete=False, status="UNRESOLVED_VIEW_NOT_ACCEPTABLE")
        self.sync_counts(resolution)

    def aggregate(self):
        files, selected = {}, set()
        for resolution in self.observation["resolutions"]:
            selected.update(resolution["selectedComponents"])
            for entry in resolution["resolvedModuleFiles"]:
                files[entry["path"]] = entry
        self.candidate["dependencyFiles"] = [files[path] for path in sorted(files)]
        self.candidate["selectedComponents"] = sorted(selected)

    def projection(self):
        resolutions = self.observation["resolutions"]
        return {"recorded_resolution_occurrences": len(resolutions),
                "recorded_aggregate_artifact_occurrences": sum(row["resolvedArtifactCount"] for row in resolutions),
                "recorded_module_artifact_occurrences": sum(len(row["resolvedModuleFiles"]) for row in resolutions),
                "recorded_module_occurrence_bytes": sum(entry.get("bytes", 0) or 0
                    for row in resolutions for entry in row["resolvedModuleFiles"]),
                "nonmodule_exact_bytes": "NOT_ATTESTED_BY_PUBLIC_FORMAT",
                "recorded_resolved_dependency_occurrences": sum(len(row["resolvedDependencies"]) for row in resolutions),
                "resolved_dependency_relationships": {
                    "input_origin": "EXPLICIT_FROZEN_RELATION_SYNTHETIC_MAPPING_ONLY",
                    "original_graph_and_selected_variant_authority": "UNBOUND",
                    "occurrences": [{"index": row["index"], "edges": deepcopy(row["resolvedDependencies"])}
                                    for row in resolutions]}}

    def reference(self, name, content):
        return {"path": self.prefix + name, "sha256": digest(content), "bytes": len(content), "mode": 0o444}

    def materialize(self):
        self.aggregate()
        candidate_name = self.kind + "-observer-candidate.json"
        candidate_content = encoded(self.candidate)
        self.candidate_reference = self.reference(candidate_name, candidate_content)
        header = {"protocol": self.binding.PRODUCER_JOURNAL_PROTOCOL,
            "sourceRecipeSha256": self.binding.SOURCE_RECIPE, "kind": self.kind, "runId": self.run_id,
            "processId": 501, "ownedProcessGroup": 501, "verifierOwner": 401,
            "persistence": "FORCED_START_SNAPSHOT_DRAIN_TERMINAL_RECORDS",
            "writeFailure": "ISOLATED_JVM_HALT_86", "securityManagerPolicy": "disallow"}
        events = [("OBSERVER_STARTED", header)]
        for row in self.observation["resolutions"]:
            index = row["index"]
            events.extend([("RESOLUTION_STARTED", {"index": index, "configuration": row["configuration"], "afterSeal": False}),
                           ("GRAPH_SNAPSHOTTED", {"index": index}),
                           ("ARTIFACTS_OBSERVED", {"index": index, "record": row})])
        count = len(self.observation["resolutions"])
        events.append(("OBSERVER_CANDIDATE_WRITTEN", {
            "candidate": {key: self.candidate_reference[key] for key in ("path", "sha256", "bytes")},
            "complete": True, "startedOccurrenceCount": count, "drainedOccurrenceCount": count, "activeCallbackCount": 0}))
        self.events = [{"schema": 1, "sequence": sequence, "event": name, "payload": payload}
                       for sequence, (name, payload) in enumerate(events, 1)]
        self.journal = b"".join(json.dumps(event, sort_keys=True, separators=(",", ":")).encode() + b"\n"
                                for event in self.events)
        journal_name = self.kind + "-resolution-events.jsonl"
        exit_name = "producer-process-exit.json"
        exit_content = encoded(self.process_exit)
        self.finalized = deepcopy(self.candidate)
        self.finalized["observerFinalization"] = {"schema": 1, "protocol": self.binding.PRODUCER_FINALIZATION_PROTOCOL,
            "status": "ACCEPTED_AFTER_OWNED_PROCESS_EXIT", "candidateReference": self.candidate_reference,
            "journalReference": self.reference(journal_name, self.journal),
            "processExitReference": self.reference(exit_name, exit_content), "journalEventCount": len(self.events)}
        contents = {candidate_name: candidate_content, journal_name: self.journal, exit_name: exit_content}
        for name, content in contents.items():
            exclusive(self.root / (self.prefix + name), content)
            original = self.directory / "original-evidence" / name
            exclusive(original, content)
            self.original_hashes[original.relative_to(self.directory).as_posix()] = digest(content)
        for label, path in self.paths.items():
            original = self.directory / "original-evidence" / (label + ".bin")
            exclusive(original, path.read_bytes())
            self.original_hashes[original.relative_to(self.directory).as_posix()] = digest(path.read_bytes())

    @staticmethod
    def damaged_copy(path, content):
        path.chmod(0o600)
        path.write_bytes(content)
        path.chmod(0o444)

    def finalize(self, observed=None):
        cap = self.binding.Capture(SyntheticDescriptors(), None)
        return self.invoke(self.binding.producer_observer_finalization, cap, self.root,
                           self.finalized if observed is None else observed, self.kind)


# Expected outcomes below are frozen case projections, not current-code outcomes.
# Assertion numbers are one-based indexes into the unchanged case specification.
SLICES = [
    ("001-counts", "SDK-OBS-001", "synthetic count projection", "ACCEPT", [1]),
    ("001-finalization", "SDK-OBS-001", "synthetic finalization grammar control", "ACCEPT", [1, 3]),
    ("002-no-observation", "SDK-OBS-002", "A: no graph or byte observation", "REJECT", [1]),
    ("002-no-bytes", "SDK-OBS-002", "B: graphs without required observations", "REJECT", [1]),
    ("002-c1-only", "SDK-OBS-002", "C: C1 only; no invented R1 callback", "REJECT", [1, 2]),
    ("003-omit-project", "SDK-OBS-003", "single C1 P-C omission", "REJECT", [1, 2]),
    ("003-omit-local", "SDK-OBS-003", "single C1 L-D omission", "REJECT", [1, 2]),
    ("003-omit-module", "SDK-OBS-003", "single C1 transitive M-B omission", "REJECT", [1, 2]),
    ("003-smaller-module", "SDK-OBS-003", "C1 M-A smaller byte substitute", "REJECT", [1, 3]),
    ("003-changed-caller", "SDK-OBS-003", "changed observed C1 caller usage", "REJECT", [3]),
    ("004-unsupported", "SDK-OBS-004", "C1 M-B missing supported byte fields", "REJECT", [1, 3]),
    ("004-unknown-added", "SDK-OBS-004", "one added required unknown identity", "REJECT", [2, 3]),
    ("006-multiplicity", "SDK-OBS-006", "four-occurrence count projection only", "ACCEPT", [1, 2]),
    ("007-unfinished", "SDK-OBS-007", "A: R1 started but unfinished", "REJECT", [1]),
    ("007-unknown-failure", "SDK-OBS-007", "B: unclassified required R1 failure", "REJECT", [2]),
    ("008-failure-envelope", "SDK-OBS-008", "synthetic retained observer failure envelope only", "REJECT", [1, 2]),
    ("009-before-exit", "SDK-OBS-009", "finalization before observed producer exit", "REJECT", [1]),
    ("009-late", "SDK-OBS-009", "new L1 proof after original terminal record", "REJECT", [2, 3]),
    ("010-partial-candidate", "SDK-OBS-010", "C1-only nonaccepting candidate envelope", "REJECT", [1, 2]),
    ("010-complete-candidate", "SDK-OBS-010", "complete-looking nonaccepting candidate envelope", "REJECT", [1, 2]),
    ("011-missing", "SDK-OBS-011", "missing candidate evidence copy", "REJECT", [1]),
    ("011-prefix", "SDK-OBS-011", "proper journal byte-prefix", "REJECT", [1]),
    ("011-no-terminal", "SDK-OBS-011", "absent final completeness proof", "REJECT", [1]),
    ("011-artifact-byte", "SDK-OBS-011", "one altered M-A byte against original record", "REJECT", [1, 3]),
    ("011-evidence-byte", "SDK-OBS-011", "one altered candidate evidence byte", "REJECT", [1, 3]),
    ("012-completion-first", "SDK-OBS-012", "A: completion proof moved ahead", "REJECT", [1]),
    ("012-swap", "SDK-OBS-012", "B: swap two original proof units", "REJECT", [1]),
    ("012-duplicate-unit", "SDK-OBS-012", "C: repeat same-occurrence proof", "REJECT", [1, 2]),
    ("012-duplicate-run", "SDK-OBS-012", "D: append a complete duplicate proof", "REJECT", [1, 2]),
    ("013-json-B", "SDK-OBS-013", "JSON parser bytes exactly B", "ACCEPT", [1]),
    ("013-json-B-plus-one", "SDK-OBS-013", "JSON parser bytes exactly B+1", "REJECT", [2]),
    ("014-source", "SDK-OBS-014", "different candidate source identity", "REJECT", [1]),
    ("014-run", "SDK-OBS-014", "different candidate run identity", "REJECT", [1]),
    ("014-process", "SDK-OBS-014", "different declared producer outcome identity", "REJECT", [1, 2]),
    ("015-exit-one", "SDK-OBS-015", "declared producer exit 1", "REJECT", [1]),
    ("015-exit-seven", "SDK-OBS-015", "declared producer exit 7", "REJECT", [1]),
    ("015-terminated", "SDK-OBS-015", "declared signal termination", "REJECT", [1]),
    ("015-not-observed", "SDK-OBS-015", "no observed producer outcome", "REJECT", [1]),
    ("015-wrapper-zero", "SDK-OBS-015", "zero wrapper around nonzero producer", "REJECT", [1, 2]),
    ("015-live-writer", "SDK-OBS-015", "declared remaining owned writer", "REJECT", [1, 2]),
    ("017-old-schema", "SDK-OBS-017", "older artifact schema cannot be fresh proof", "REJECT", [1]),
]


def entry_for(identifier):
    if identifier in {"001-counts", "006-multiplicity"}:
        return "producer_artifact_observation"
    if identifier.startswith("013-json-"):
        return "json_object"
    if identifier == "011-artifact-byte":
        return "Capture.file"
    return "producer_observer_finalization"


def exercise(identifier, fixture, mapping):
    binding = fixture.binding
    rows = fixture.observation["resolutions"]
    if identifier == "002-no-observation":
        fixture.candidate["artifactObservation"] = None
        fixture.observation["resolutions"] = []
        fixture.observation["drain"].update(complete=False, startedOccurrenceCount=0, drainedOccurrenceCount=0)
    elif identifier == "002-no-bytes":
        for row in rows:
            for view in row["views"]:
                view["resolvedModuleFiles"], view["resolvedOtherComponents"] = [], []
            row["missingProjectComponents"] = [fixture.component("P-C")]
            row.update(complete=False, status="UNRESOLVED_VIEW_NOT_ACCEPTABLE")
            fixture.sync_counts(row)
    elif identifier in {"002-c1-only", "010-partial-candidate"}:
        fixture.observation["resolutions"] = rows[:1]
        fixture.observation["drain"].update(startedOccurrenceCount=1, drainedOccurrenceCount=1)
        if identifier == "010-partial-candidate":
            fixture.candidate["complete"] = False
            fixture.process_exit = None
    elif identifier == "010-complete-candidate":
        fixture.process_exit = None
    elif identifier == "003-omit-project":
        fixture.omit_nonmodule("P-C")
    elif identifier == "003-omit-local":
        fixture.omit_nonmodule("L-D")
    elif identifier == "003-omit-module":
        fixture.omit_module("M-B")
    elif identifier == "003-smaller-module":
        substitute = fixture.root / "artifacts" / "smaller-M-A.bin"
        exclusive(substitute, fixture.artifacts["M-A"]["exact_utf8_bytes"].encode()[:1])
        modules = rows[0]["views"][0]["resolvedModuleFiles"]
        modules[:] = [fixture.module_record("M-A", rows[0]["configuration"], substitute)
                      if entry["component"] == fixture.component("M-A") else entry for entry in modules]
        modules.sort(key=lambda entry: entry["path"])
        fixture.sync_counts(rows[0])
    elif identifier == "003-changed-caller":
        rows[0]["configurationAttributes"]["org.gradle.usage"] = "java-runtime"
        rows[0]["androidComponent"]["attributes"]["org.gradle.usage"] = "java-runtime"
        for view in rows[0]["views"]:
            view["requestedAttributes"]["org.gradle.usage"] = "java-runtime"
    elif identifier == "004-unsupported":
        next(entry for entry in rows[0]["resolvedModuleFiles"] if entry["component"] == fixture.component("M-B")).pop("sha256")
    elif identifier == "004-unknown-added":
        rows[0]["views"][-1]["resolvedOtherComponents"].append(None)
        fixture.sync_counts(rows[0])
    elif identifier == "007-unfinished":
        fixture.observation["drain"].update(complete=False, drainedOccurrenceCount=1, activeCallbackCount=1)
        rows[1].update(drained=False, complete=False)
        for view in rows[1]["views"]:
            view["resolvedModuleFiles"], view["resolvedOtherComponents"] = [], []
            view["enumerationComplete"] = False
        rows[1].update(rootComponent=None, selectedComponents=[], resolvedDependencies=[])
        fixture.sync_counts(rows[1])
    elif identifier == "007-unknown-failure":
        failure = {"failureClass": "fixture.UnknownRequiredFailure", "message": "Unclassified required input failure",
                   "stackTrace": "fixture.UnknownRequiredFailure: Unclassified required input failure\n"}
        rows[1]["unresolvedDependencies"] = [{"fromComponent": rows[1]["rootComponent"],
            "requested": fixture.component("M-E"), "attempted": fixture.component("M-E"),
            "constraint": False, "failure": failure}]
        for view in rows[1]["views"]:
            view["resolvedModuleFiles"], view["resolvedOtherComponents"] = [], []
        rows[1]["views"][0]["artifactFailures"] = [failure]
        rows[1]["missingProjectComponents"] = [fixture.component("P-C")]
        rows[1].update(complete=False, status="UNRESOLVED_VIEW_NOT_ACCEPTABLE")
        fixture.sync_counts(rows[1])
    elif identifier == "008-failure-envelope":
        fixture.candidate["failure"] = {"failureClass": "fixture.ObserverException",
                                        "message": "Retained synthetic observer failure"}
    elif identifier in {"009-before-exit", "015-not-observed"}:
        fixture.process_exit = None
    elif identifier == "014-source":
        fixture.candidate["sourceRecipeSha256"] = "2" * 64
    elif identifier == "014-run":
        fixture.candidate["runId"] = "2" * 32
    elif identifier == "014-process":
        fixture.process_exit["ownedProcessGroup"] = 502
    elif identifier in {"015-exit-one", "015-exit-seven", "015-terminated", "015-wrapper-zero"}:
        fixture.process_exit["exitCode"] = {"015-exit-one": 1, "015-exit-seven": 7,
                                             "015-terminated": -9, "015-wrapper-zero": 7}[identifier]
        if identifier == "015-wrapper-zero":
            fixture.candidate["wrapperOutcome"] = {"exitCode": 0}
    elif identifier == "015-live-writer":
        fixture.process_exit["remainingLiveProcesses"] = [501]
    elif identifier == "017-old-schema":
        fixture.observation["schema"] = 2

    fixture.materialize()
    if identifier.startswith("013-json-"):
        bound = next(item["maximum"] for item in mapping["bounds"] if item["measure"] == "JSON input bytes")
        content = encoded(fixture.semantic)
        size = bound + (identifier == "013-json-B-plus-one")
        content += b" " * (size - len(content))
        exclusive(fixture.directory / "parser-input.json", content)
        return fixture.invoke(binding.json_object, content)
    if identifier in {"010-partial-candidate", "010-complete-candidate"}:
        return fixture.finalize(fixture.candidate)
    if identifier == "011-missing":
        (fixture.root / fixture.candidate_reference["path"]).unlink()
        return fixture.finalize()
    if identifier in {"011-prefix", "011-no-terminal"}:
        content = fixture.journal[:-1] if identifier == "011-prefix" else b"".join(fixture.journal.splitlines(keepends=True)[:-1])
        path = fixture.root / fixture.finalized["observerFinalization"]["journalReference"]["path"]
        fixture.damaged_copy(path, content)
        return fixture.finalize()
    if identifier == "011-artifact-byte":
        path = fixture.paths["M-A"]
        original_record = fixture.module_record("M-A", rows[0]["configuration"])
        content = path.read_bytes()
        fixture.damaged_copy(path, b"Z" + content[1:])
        return fixture.invoke(binding.Capture(SyntheticDescriptors(), None).file, path, original_record, protected=True)
    if identifier == "011-evidence-byte":
        path = fixture.root / fixture.candidate_reference["path"]
        content = path.read_bytes()
        position = content.index(b'"complete": true') + len(b'"complete": ')
        fixture.damaged_copy(path, content[:position] + b"T" + content[position + 1:])
        return fixture.finalize()
    if identifier.startswith("012-"):
        units = fixture.journal.splitlines(keepends=True)
        if identifier == "012-completion-first":
            units = [units[0], units[-1], *units[1:-1]]
        elif identifier == "012-swap":
            units[2], units[3] = units[3], units[2]
        elif identifier == "012-duplicate-unit":
            units.insert(4, units[3])
        elif identifier == "012-duplicate-run":
            units += units[:]
        altered = b"".join(units)
        exclusive(fixture.directory / "altered-proof.jsonl", altered)
        path = fixture.root / fixture.finalized["observerFinalization"]["journalReference"]["path"]
        fixture.damaged_copy(path, altered)
        return fixture.finalize()
    if identifier == "009-late":
        path = fixture.root / "artifacts" / "L1-F.bin"
        exclusive(path, b"F\n")
        fixture.paths["M-F"] = path
        record = fixture.resolution(3, {"occurrence": "L1", "caller": "Caller-Alpha", "display_name": "late",
                                        "required_artifacts": ["M-F"]}, android=False)
        late = [("RESOLUTION_STARTED", {"index": 3, "configuration": record["configuration"], "afterSeal": True}),
                ("GRAPH_SNAPSHOTTED", {"index": 3}), ("ARTIFACTS_OBSERVED", {"index": 3, "record": record})]
        content = fixture.journal + b"".join(json.dumps({"schema": 1, "sequence": len(fixture.events) + offset,
            "event": event, "payload": payload}, sort_keys=True, separators=(",", ":")).encode() + b"\n"
            for offset, (event, payload) in enumerate(late, 1))
        exclusive(fixture.directory / "late-proof.jsonl", content)
        path = fixture.root / fixture.finalized["observerFinalization"]["journalReference"]["path"]
        fixture.damaged_copy(path, content)
        # The frozen variant explicitly supplies later producer-origin records.
        # The earlier candidate bytes/reference are preserved; no new candidate
        # is created to turn this invalidated run into a fresh successful run.
        fixture.finalized["observerFinalization"]["journalReference"] = fixture.reference(path.name, content)
        fixture.finalized["observerFinalization"]["journalEventCount"] += len(late)
        return fixture.finalize()
    if identifier in {"001-counts", "006-multiplicity"}:
        result = fixture.invoke(binding.producer_artifact_observation, fixture.observation, kind=fixture.kind, run_id=fixture.run_id)
        totals = fixture.schedule["independent_totals"] if identifier == "006-multiplicity" else fixture.semantic["independent_totals"]
        projection = fixture.projection()
        if (projection["recorded_resolution_occurrences"] != totals["required_resolution_occurrences"] or
                projection["recorded_aggregate_artifact_occurrences"] != totals["required_artifact_observation_occurrences"]):
            raise AssertionError("Recorded occurrence projection does not match the frozen count assertion")
        return result
    return fixture.finalize()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--design", type=Path, required=True)
    parser.add_argument("--app-root", type=Path, required=True)
    parser.add_argument("--results", type=Path, required=True)
    args = parser.parse_args()
    own_root = Path(__file__).absolute().parent
    mapping_content = (own_root / "mapping.json").read_bytes()
    mapping = json.loads(mapping_content)
    design, app, output = args.design.resolve(), args.app_root.resolve(), args.results.resolve()
    design_seal = seal(design, mapping["design_sha256"])
    source_seal = seal(app, mapping["source_sha256"])
    specification = json.loads((design / "cases.json").read_bytes())
    required_ids = {f"SDK-OBS-{number:03}" for number in range(1, 19)}
    if (specification["version"] != mapping["frozen_version"] or specification["case_count"] != 18 or
            {case["id"] for case in specification["cases"]} != required_ids):
        raise ValueError("Unexpected frozen case inventory")
    for _, case_id, _, _, assertions in SLICES:
        case = next(case for case in specification["cases"] if case["id"] == case_id)
        if any(index < 1 or index > len(case["observable_assertions"]) for index in assertions):
            raise ValueError("Invalid frozen assertion mapping")
    if output.exists() or not output.parent.is_dir():
        raise ValueError("Results must name a new directory beneath an existing private parent")
    consumed_root = app / ".workspace" / "sdk-builds"
    if (output == app or output in app.parents or output == consumed_root or consumed_root in output.parents or
            output == design or design in output.parents):
        raise ValueError("Results cannot use the real SDK source/preparation/output tree")
    if app in output.parents and output.relative_to(app).parts[0] != ".workspace":
        raise ValueError("In-application results must use a private ignored workspace directory")
    for node in (output.parent, *output.parent.parents):
        if node.is_symlink() or node.stat().st_mode & 0o022:
            raise ValueError("Results ancestor custody is unavailable")
    output.mkdir(mode=0o700)
    module_spec = importlib.util.spec_from_file_location("frozen_sdk_collector", app / "tools/p2pkit_compile_binding.py")
    binding = importlib.util.module_from_spec(module_spec)
    module_spec.loader.exec_module(binding)
    report = {
        "schema": 1, "frozen_version": specification["version"],
        "started_at": datetime.now(timezone.utc).isoformat(), "data": "SYNTHETIC_ONLY",
        "artifact_observation_schema": mapping["representation"]["artifact_schema"],
        "artifact_observation_protocol": mapping["representation"]["artifact_protocol"],
        "design_sha256": design_seal, "source_sha256": source_seal, "mapping_sha256": digest(mapping_content),
        "common_assertions": specification["common_assertions"],
        "scope": specification["scope"], "slices": [], "cases": [],
        "qualification": {name: "NOT_ESTABLISHED" for name in
            ("original_dependency_observation", "whole_sdk", "rpc", "native_provider_package_device", "application_business")},
        "central_implementation": "HELD", "central_verification": "HELD",
        "producer_processes_started": 0, "signals_sent": 0,
    }
    for identifier, case_id, variant, expected, assertions in SLICES:
        case = next(case for case in specification["cases"] if case["id"] == case_id)
        fixture = Fixture(output / "variants" / identifier, specification, binding, identifier == "006-multiplicity")
        result = {"id": identifier, "case": case_id, "variant": variant, "expected_projection": expected,
                  "tested_entry": entry_for(identifier),
                  "layer": "component" if identifier.startswith("011-") or "collector" not in case["layers"] else "collector",
                  "frozen_assertion_indexes": assertions,
                  "frozen_assertions": [case["observable_assertions"][index - 1] for index in assertions],
                  "coverage": "ASSERTION_SLICE_ONLY_NOT_COMPLETE_CASE",
                  "acceptance_claim": "NO_RECEIPT_ISSUED_SELECTED_COMPONENT_VALIDATION_ONLY",
                  "input_origin": "POST_PRODUCTION_COPY_DAMAGE_TRUSTED_REFERENCES_UNCHANGED" if identifier.startswith(("011-", "012-"))
                      else "EXPLICIT_PRODUCER_ORIGIN_LATE_APPEND_EARLIER_CANDIDATE_UNCHANGED" if identifier == "009-late"
                      else "SYNTHETIC_PRODUCER_OBSERVATION_OR_PARSER_CONTROL"}
        try:
            exercise(identifier, fixture, mapping)
            outcome = "ACCEPT"
        except (ValueError, FileNotFoundError) as error:
            outcome = "REJECT"
            result["diagnostic_class"] = type(error).__name__
            result["diagnostic"] = str(error).replace(str(fixture.directory), "<synthetic-variant>")
            if not fixture.invocation_started or isinstance(error, FileNotFoundError) and identifier != "011-missing":
                outcome = "ERROR"
        except Exception as error:
            outcome = "ERROR"
            result["diagnostic_class"] = type(error).__name__
            result["diagnostic"] = str(error).replace(str(fixture.directory), "<synthetic-variant>")
        result["observed_projection"] = outcome
        result["slice_status"] = "PASS" if outcome == expected else "ERROR" if outcome == "ERROR" else "FAIL"
        if outcome == "ACCEPT" and expected == "REJECT":
            result["failure_interpretation"] = ("Selected synthetic finalization validation accepted a frozen unqualified projection. "
                "Original-operation acceptance is not mapped: this is an observed coverage/binding gap, "
                "not a confirmed whole-collector defect or an issued receipt.")
        totals = fixture.schedule["independent_totals"] if identifier == "006-multiplicity" else fixture.semantic["independent_totals"]
        extra_artifact = identifier in {"004-unknown-added", "009-late"}
        result["known_required_inventory"] = {
            "resolution_occurrences": totals["required_resolution_occurrences"] + (identifier == "009-late"),
            "artifact_observation_occurrences": totals["required_artifact_observation_occurrences"] + extra_artifact,
            "qualification_counts": "NOT_FULLY_VERIFIED_DENOMINATOR_RETAINED_FROM_FROZEN_INPUTS"}
        result["recorded_projection"] = fixture.projection()
        result["preserved_reference_sha256"] = fixture.original_hashes
        result["original_evidence_preserved"] = bool(fixture.original_hashes) and all(
            digest((fixture.directory / name).read_bytes()) == value for name, value in fixture.original_hashes.items())
        if not result["original_evidence_preserved"]:
            result["slice_status"] = "ERROR"
        result["fixture_input_sha256"] = {path.relative_to(fixture.directory).as_posix(): digest(path.read_bytes())
            for path in sorted(fixture.directory.rglob("*")) if path.is_file()}
        report["slices"].append(result)
        exclusive(fixture.directory / "slice-result.json", encoded(result))
        print(identifier + " " + result["slice_status"] + " (" + outcome + ")", flush=True)
    for case in specification["cases"]:
        slices = [item for item in report["slices"] if item["case"] == case["id"]]
        remaining = next(item["remaining"] for item in mapping["cases"] if item["id"] == case["id"])
        status = "NOT_RUN/BLOCKED" if not slices else "FAILED/PARTIAL" if any(item["slice_status"] != "PASS" for item in slices) else "PARTIAL"
        report["cases"].append({"frozen_case": case, "case_status": status,
            "assertions": [{"index": index, "assertion": assertion, "status": "NOT_FULLY_VERIFIED",
                            "slice_ids": [item["id"] for item in slices if index in item["frozen_assertion_indexes"]]}
                           for index, assertion in enumerate(case["observable_assertions"], 1)],
            "layers": {layer: "PARTIAL" if any(item["layer"] == layer for item in slices) else "NOT_RUN/BLOCKED"
                       for layer in case["layers"]}, "remaining": remaining})
    report["design_sha256_after"] = seal(design, design_seal)
    report["source_sha256_after"] = seal(app, source_seal)
    report["finished_at"] = datetime.now(timezone.utc).isoformat()
    report["whole_cases_passed"] = 0
    report["failed_or_error_slices"] = sum(item["slice_status"] != "PASS" for item in report["slices"])
    exclusive(output / "results.json", encoded(report))
    print("Whole cases PASS: 0; real process/Gradle layers NOT_RUN; qualification NOT_ESTABLISHED", flush=True)
    return 1 if report["failed_or_error_slices"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
