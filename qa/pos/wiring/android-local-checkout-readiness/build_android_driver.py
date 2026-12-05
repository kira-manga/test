#!/usr/bin/env python3
"""Build one unsigned local QA APK; no signing, device execution or acceptance.

The lead owns execution under the shared POS build lock. This dedicated entry
binds a private copy of the existing process helpers to one exact QA guard/task;
the production verifier, guard and local profile files remain unchanged.
"""

import argparse
from datetime import datetime, timezone
import importlib.util
import json
import os
from pathlib import Path
import sys
import uuid

sys.dont_write_bytecode = True
WIRING = Path(__file__).absolute().parent
APP = WIRING.parents[3] / "apps/pos"
DRIVER = WIRING / "android-driver"
PROFILE = "android-local-checkout-driver-build-v1"
LABEL = "android-local-checkout-driver-assembly"
TARGET = ":qa:android-local-checkout-driver:assembleRelease"
GUARD = "../../qa/pos/wiring/android-local-checkout-readiness/android_driver_local_guard.gradle"
QA_EXCLUDED = {"build", ".gradle", ".kotlin", "__pycache__",
               "android-driver/build", "android-driver/.gradle", "android-driver/.kotlin"}


def command():
    return ["./gradlew", TARGET, "--offline", "--no-build-cache", "--console=plain",
            "--max-workers=1", "--no-daemon", "--no-configuration-cache",
            "--no-configure-on-demand", "--init-script", GUARD]


def load_primitives():
    spec = importlib.util.spec_from_file_location("android_driver_owned_primitives", APP / "tools/verify_local.py")
    local = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(local)
    return local


def harness_snapshot(local, archive=None):
    entries = {}
    for path in local.walk_files(WIRING, QA_EXCLUDED):
        name = path.relative_to(WIRING).as_posix()
        content, info = local.read_snapshot(path)
        entries[name] = local.file_record(content, info)
        if archive is not None:
            local.archive_bytes(archive / name, content)
    payload = {"root": str(WIRING), "files": entries, "excludedRoots": sorted(QA_EXCLUDED),
               "coverage": "EXACT_OPTIONAL_QA_WIRING_INPUTS_NOT_GENERATED_OUTPUTS"}
    return {"sha256": local.hash_bytes(json.dumps(payload, sort_keys=True, separators=(",", ":")).encode()),
            **payload}


def snapshot(local, archive=None):
    # Call while the private helper retains its ORIGINAL application registry.
    application = local.local_fingerprint(APP, archive=None if archive is None else archive / "application")
    harness = harness_snapshot(local, None if archive is None else archive / "harness")
    hashes = {"application": application["sha256"], "harness": harness["sha256"]}
    return {"sha256": local.hash_bytes(json.dumps(hashes, sort_keys=True).encode()),
            "application": application, "harness": harness}


def bind_owned_build(local):
    """An explicit one-command extension on a private import, never a file edit."""
    original_gate = local.require_permitted_command
    original_foreground = local.local_gradle_environment
    local.LOCAL_GUARD = GUARD

    def narrow_gate(label, requested, evidence):
        if (label != LABEL or requested != command() or
                evidence.get("harnessBuildProfile") != PROFILE or
                evidence.get("executionScope") != "UNSIGNED_QA_APK_BUILD_ONLY_NO_TESTS_SIGNING_DEVICE_OR_CENTRAL"):
            raise ValueError("Command is outside the exact Android driver build profile")
        # Preserve the old hold, fixed-stage, mixed-command and cache checks.
        original_gate(label, requested, evidence)

    def foreground(env, entry):
        if entry.get("label") != LABEL or entry.get("command") != command():
            raise ValueError("Foreground JVM options are bound only to the exact driver assembly")
        result = original_foreground(env, entry)
        recorded = entry["foregroundGradle"]
        options = recorded["jvmOptions"]
        if options.count("-Xmx768m") != 1:
            raise ValueError("The inherited foreground JVM profile changed; review the driver adapter")
        options = ["-Xmx1536m" if option == "-Xmx768m" else option for option in options]
        joined = " ".join(options)
        agent = recorded["instrumentationAgent"]
        recorded.update(jvmOptions=options, heapProfile="ANDROID_DRIVER_APK_1536M",
                        dedicatedGuard=GUARD, adapterProfile=PROFILE)
        result["JAVA_OPTS"] = joined + ' "-javaagent:' + agent + '"'
        result["GRADLE_OPTS"] = '"-Dorg.gradle.jvmargs=' + joined + '"'
        return result

    local.require_permitted_command = narrow_gate
    local.local_gradle_environment = foreground


def assemble(local, stage, run, evidence, stop, monitor):
    original_registry = local.registered_local_projects
    projects = {**original_registry(), ":qa": str(WIRING),
                ":qa:android-local-checkout-driver": str(DRIVER)}
    evidence["registeredBuildProjects"] = projects
    # Only build execution/its existing observer sees this exact QA registration.
    # Restore the original registry before either application source snapshot.
    local.registered_local_projects = lambda: dict(projects)
    try:
        local.run_local_stage(stage, run, evidence, stop, process_monitor=monitor)
    finally:
        local.registered_local_projects = original_registry


def capture_unsigned_apk(local, run, evidence):
    directory = DRIVER / "build/outputs/apk/release"
    content, info = local.read_snapshot(directory / "output-metadata.json")
    metadata = json.loads(content)
    if metadata.get("applicationId") != "com.ukkera.pos.independentqa.alcr" or metadata.get("variantName") != "release":
        raise ValueError("Unexpected QA APK identity")
    elements = metadata.get("elements", [])
    if len(elements) != 1 or elements[0].get("filters") != []:
        raise ValueError("The driver requires exactly one unfiltered unsigned release APK")
    filename = elements[0].get("outputFile", "")
    if not filename.endswith("-unsigned.apk") or Path(filename).name != filename:
        raise ValueError("Unexpected unsigned driver output path")
    apk, apk_info = local.read_snapshot(directory / filename)
    if not apk:
        raise ValueError("Empty unsigned driver APK")
    for name, data, stat_info in [("output-metadata.json", content, info), (filename, apk, apk_info)]:
        archive = "artifacts/" + name
        local.archive_bytes(run / archive, data)
        evidence["artifacts"][name] = {**local.file_record(data, stat_info), "archive": archive,
                                      "classification": "UNSIGNED_QA_BUILD_NOT_RUNTIME_OR_CASE_ACCEPTANCE"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--show-plan", action="store_true", help="Print the exact local command without execution")
    parser.add_argument("--expect-app-fingerprint", help="Require the lead-reviewed application source fingerprint")
    args = parser.parse_args()
    if args.expect_app_fingerprint and (len(args.expect_app_fingerprint) != 64 or
                                        any(c not in "0123456789abcdef" for c in args.expect_app_fingerprint)):
        parser.error("Expected application fingerprint must be 64 lowercase hexadecimal characters")
    if args.show_plan:
        print(json.dumps({"profile": PROFILE, "cwd": str(APP), "command": command(),
                          "target": TARGET, "attachScriptAppliedByGuard": str(WIRING / "attach.gradle"),
                          "heapMiB": 1536, "metaspaceMiB": 512, "memoryReserveGiB": 6,
                          "diskReserveGiB": 8, "status": "PLAN_ONLY_NO_BUILD_EXECUTED"}, indent=2))
        return 0
    if not sys.platform.startswith("linux"):
        parser.error("The shared resource/process ownership guard requires Linux")
    local = load_primitives()
    local.no_symlinks(APP)
    local.no_symlinks(WIRING)
    for name in ("JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS", "_JAVA_OPTIONS", "JAVA_OPTS", "GRADLE_OPTS"):
        os.environ.pop(name, None)
    os.environ.setdefault("JAVA_HOME", "/usr/lib/jvm/java-21-openjdk-amd64")
    os.environ.setdefault("ANDROID_HOME", "/opt/android-sdk")
    os.environ.setdefault("ANDROID_SDK_ROOT", os.environ["ANDROID_HOME"])
    os.environ["PATH"] = os.environ["JAVA_HOME"] + "/bin:" + os.environ["PATH"]
    os.environ["PYTHONDONTWRITEBYTECODE"] = "1"
    os.environ["UKKERA_ANDROID_DRIVER_BUILD_PROFILE"] = PROFILE
    os.environ["UKKERA_ANDROID_DRIVER_WIRING_ROOT"] = str(WIRING)
    bind_owned_build(local)
    invocation = uuid.uuid4().hex
    os.umask(0o077)
    run = APP / ".workspace/evidence/android-local-checkout-driver-build" / (
        datetime.now(timezone.utc).strftime("%Y%m%dT%H%M%S.%fZ") + "-" + invocation)
    stage = {"label": LABEL, "targets": [TARGET], "taskArguments": [TARGET], "command": command(),
             "timeoutSeconds": 1200, "classification": "UNSIGNED_QA_BUILD_ONLY_NOT_ACCEPTANCE",
             "permittedRequestedTaskOutcomes": ["EXECUTED", "UP-TO-DATE", "FROM-CACHE"]}
    evidence = {"profile": local.LOCAL_PROFILE, "harnessBuildProfile": PROFILE, "stagePlan": [stage],
                "executionScope": "UNSIGNED_QA_APK_BUILD_ONLY_NO_TESTS_SIGNING_DEVICE_OR_CENTRAL",
                "centralBackend": "HELD", "status": "RUNNING", "invocationId": invocation,
                "startedAt": datetime.now(timezone.utc).isoformat(), "phases": [], "gradle": {},
                "artifacts": {}, "failures": [], "tests": {}, "historicalRegressionTargets": [],
                "expectedApplicationSourceFingerprint": args.expect_app_fingerprint,
                "acceptance": "NOT_EXECUTED_BUILD_IS_NOT_A_CASE_OR_SETUP_LOGIN_CHECKOUT_PASS"}
    monitor = local.LocalBuildResources(APP, evidence)
    before = None
    with local.signal_latch() as stop, local.run_lock(APP):
        local.make_directory(run.parent)
        run.mkdir()
        print("EVIDENCE " + str(run), flush=True)
        try:
            monitor.before_launch()
            before = snapshot(local, run / "source-inputs")
            local.save(run / "source-before.json", before)
            evidence["sourceFingerprint"] = before["sha256"]
            evidence["applicationSourceFingerprint"] = before["application"]["sha256"]
            evidence["harnessSourceFingerprint"] = before["harness"]["sha256"]
            if args.expect_app_fingerprint and args.expect_app_fingerprint != evidence["applicationSourceFingerprint"]:
                raise ValueError("Application source fingerprint differs from the lead-reviewed build cut")
            local.save(run / "verification.json", evidence)
            assemble(local, stage, run, evidence, stop, monitor)
            stop.check()
            capture_unsigned_apk(local, run, evidence)
        except BaseException as error:
            evidence["failures"].append({"type": type(error).__name__, "message": str(error)})
        finally:
            try:
                after = snapshot(local)
                local.save(run / "source-after.json", after)
                evidence["sourcesUnchangedDuringRun"] = None if before is None else before == after
                if before is not None and before != after:
                    evidence["failures"].append({"type": "SOURCE_CHANGED_DURING_RUN"})
            except BaseException as error:
                evidence["sourcesUnchangedDuringRun"] = False
                evidence["failures"].append({"type": "AFTER_SNAPSHOT_FAILED", "message": str(error)})
            evidence["status"] = "FAIL" if evidence["failures"] else "PASS_UNSIGNED_QA_BUILD_ONLY_NOT_ACCEPTANCE"
            local.save(run / "resources.json", monitor.samples)
            local.finish_evidence(run, evidence, stop)
            local.save(run / "packet-manifest.json", {"files": {
                p.relative_to(run).as_posix(): {"sha256": local.digest(p), "bytes": p.stat().st_size}
                for p in sorted(run.rglob("*")) if p.is_file()}})
            for path in run.rglob("*"):
                if path.is_file():
                    path.chmod(0o444)
    print(json.dumps({"packet": str(run), "status": evidence["status"],
                      "applicationSourceFingerprint": evidence.get("applicationSourceFingerprint"),
                      "harnessSourceFingerprint": evidence.get("harnessSourceFingerprint"),
                      "failures": evidence["failures"], "prelaunchBlocker": evidence.get("prelaunchBlocker"),
                      "reserveStopReason": evidence.get("reserveStopReason")}, indent=2), flush=True)
    return 0 if evidence["status"].startswith("PASS_") else 1


if __name__ == "__main__":
    sys.exit(main())
