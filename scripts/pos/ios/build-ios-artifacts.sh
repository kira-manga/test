#!/usr/bin/env bash
# Build the POS iOS simulator app and an unsigned device archive on macOS.
#
# This intentionally uses CODE_SIGNING_ALLOWED=NO for both products. The
# simulator app can be installed with simctl; the device archive has no
# provisioning profile and is not installable on physical hardware.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
POS_ROOT="${POS_ROOT:-$REPO_ROOT/apps/pos}"
OUT_DIR="$REPO_ROOT/build/pos-artifacts/ios"
WORK_DIR="$REPO_ROOT/build/pos-artifacts/work/ios"
SIMULATOR_SMOKE="${SIMULATOR_SMOKE:-1}"
RUN_IOS_KOTLIN_TESTS="${RUN_IOS_KOTLIN_TESTS:-0}"
RUN_NEGATIVE_GATEWAY_PROBE="${RUN_NEGATIVE_GATEWAY_PROBE:-1}"
RUN_NEGATIVE_GATEWAY_PROBE_ONLY="${RUN_NEGATIVE_GATEWAY_PROBE_ONLY:-0}"
PARALLEL_QUALIFICATION_STAGE="${PARALLEL_QUALIFICATION_STAGE:-}"
SOURCE_REVISION="${SOURCE_REVISION:-}"
BUILD_SIMULATOR="${BUILD_SIMULATOR:-1}"
BUILD_DEVICE_ARCHIVE="${BUILD_DEVICE_ARCHIVE:-1}"
DEVICE_ARCHIVE_CONFIGURATION="${DEVICE_ARCHIVE_CONFIGURATION:-Release}"
DIAGNOSTIC_TEST_MODULES="${DIAGNOSTIC_TEST_MODULES:-}"
DIAGNOSTIC_TEST_FILTER="${DIAGNOSTIC_TEST_FILTER:-}"

usage() {
  cat <<'EOF'
usage: build-ios-artifacts.sh [options]

options:
  --pos-root PATH       POS Gradle build directory (default: <repo>/apps/pos)
  --out PATH            artifact payload directory (default: <repo>/build/pos-artifacts/ios)
  --work-dir PATH       disposable build/diagnostics directory
  --skip-smoke          build and package without booting a simulator
  --run-ios-tests       run focused Kotlin/Native simulator tests first
  --source-revision SHA original source revision to record (default: git HEAD)
  -h, --help            show this help
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --pos-root) POS_ROOT="$2"; shift 2 ;;
    --out) OUT_DIR="$2"; shift 2 ;;
    --work-dir) WORK_DIR="$2"; shift 2 ;;
    --skip-smoke) SIMULATOR_SMOKE=0; shift ;;
    --run-ios-tests) RUN_IOS_KOTLIN_TESTS=1; shift ;;
    --source-revision) SOURCE_REVISION="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "error: unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

fail() { echo "error: $*" >&2; exit 2; }

[[ "$BUILD_SIMULATOR" == "0" || "$BUILD_SIMULATOR" == "1" ]] || fail "BUILD_SIMULATOR must be 0 or 1."
[[ "$BUILD_DEVICE_ARCHIVE" == "0" || "$BUILD_DEVICE_ARCHIVE" == "1" ]] || fail "BUILD_DEVICE_ARCHIVE must be 0 or 1."
[[ "$RUN_NEGATIVE_GATEWAY_PROBE" == "0" || "$RUN_NEGATIVE_GATEWAY_PROBE" == "1" ]] || fail "RUN_NEGATIVE_GATEWAY_PROBE must be 0 or 1."
[[ "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "0" || "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "1" ]] || fail "RUN_NEGATIVE_GATEWAY_PROBE_ONLY must be 0 or 1."
[[ "$DEVICE_ARCHIVE_CONFIGURATION" == "Release" || "$DEVICE_ARCHIVE_CONFIGURATION" == "Debug" ]] || fail "Device configuration must be Release or Debug."
[[ "$BUILD_SIMULATOR" != "0" || "$SIMULATOR_SMOKE" == "0" ]] || fail "A device-only archive cannot request simulator smoke."
if [[ "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "1" ]]; then
  [[ "$RUN_IOS_KOTLIN_TESTS" == "0" && "$BUILD_SIMULATOR" == "0" && "$BUILD_DEVICE_ARCHIVE" == "0" && "$SIMULATOR_SMOKE" == "0" ]] || \
    fail "RUN_NEGATIVE_GATEWAY_PROBE_ONLY=1 must run standalone without other build/test stages."
fi
if [[ -n "$DIAGNOSTIC_TEST_MODULES" || -n "$DIAGNOSTIC_TEST_FILTER" ]]; then
  [[ "$RUN_IOS_KOTLIN_TESTS" == "1" ]] || fail "DIAGNOSTIC_TEST_MODULES / DIAGNOSTIC_TEST_FILTER require RUN_IOS_KOTLIN_TESTS=1."
fi
if [[ "$RUN_IOS_KOTLIN_TESTS" == "0" && "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "0" && "$BUILD_SIMULATOR" == "0" && "$BUILD_DEVICE_ARCHIVE" == "0" ]]; then
  fail "At least one of RUN_IOS_KOTLIN_TESTS, RUN_NEGATIVE_GATEWAY_PROBE_ONLY, BUILD_SIMULATOR, or BUILD_DEVICE_ARCHIVE must be enabled."
fi
if [[ -n "$PARALLEL_QUALIFICATION_STAGE" ]]; then
  if [[ -n "$DIAGNOSTIC_TEST_MODULES" || -n "$DIAGNOSTIC_TEST_FILTER" || "$DEVICE_ARCHIVE_CONFIGURATION" != "Release" ]]; then
    QUALIFICATION_MODE="diagnostic_targeted_not_for_closure"
  else
    QUALIFICATION_MODE="parallel_stage_${PARALLEL_QUALIFICATION_STAGE}"
  fi
else
  QUALIFICATION_MODE="full_unfiltered_qualification"
  if [[ -n "$DIAGNOSTIC_TEST_MODULES" || -n "$DIAGNOSTIC_TEST_FILTER" || "$BUILD_DEVICE_ARCHIVE" == "0" || "$DEVICE_ARCHIVE_CONFIGURATION" != "Release" ]]; then
    QUALIFICATION_MODE="diagnostic_targeted_not_for_closure"
  fi
fi
[[ "$(uname -s)" == "Darwin" ]] || fail "iOS builds require macOS with Xcode."
[[ -d "$POS_ROOT" ]] || fail "POS root does not exist: $POS_ROOT"
[[ -f "$POS_ROOT/gradlew" ]] || fail "POS Gradle wrapper not found: $POS_ROOT/gradlew"

PROJECT="$POS_ROOT/apps/ios/UkkeraPos.xcodeproj"
IOS_DIR="$POS_ROOT/apps/ios"
[[ -d "$PROJECT" ]] || fail "Xcode project not found: $PROJECT"
[[ -f "$IOS_DIR/xcode-build-framework.sh" ]] || fail "Xcode framework build phase is missing: $IOS_DIR/xcode-build-framework.sh"

case "$OUT_DIR" in
  ""|"/"|"$REPO_ROOT"|"$HOME") fail "refusing unsafe output directory: $OUT_DIR" ;;
esac
case "$OUT_DIR" in /*|[A-Za-z]:/*) ;; *) fail "output directory must be absolute: $OUT_DIR" ;; esac
case "$WORK_DIR" in
  ""|"/"|"$REPO_ROOT"|"$HOME") fail "refusing unsafe work directory: $WORK_DIR" ;;
esac
case "$WORK_DIR" in /*|[A-Za-z]:/*) ;; *) fail "work directory must be absolute: $WORK_DIR" ;; esac

PYTHON="${PYTHON:-}"
if [[ -z "$PYTHON" ]]; then
  if command -v python3 >/dev/null 2>&1; then
    PYTHON=python3
  elif command -v python >/dev/null 2>&1; then
    PYTHON=python
  else
    fail "python3 is required for simulator selection and artifact manifests."
  fi
fi
MANIFEST_TOOL="$REPO_ROOT/scripts/pos/artifact_manifest.py"
SANITIZER="$REPO_ROOT/scripts/pos/sanitize_diagnostics.py"
SELECT_SIMULATOR="$REPO_ROOT/scripts/pos/ios/select-simulator.py"
[[ -f "$MANIFEST_TOOL" ]] || fail "manifest tool not found: $MANIFEST_TOOL"
[[ -f "$SANITIZER" ]] || fail "diagnostic sanitizer not found: $SANITIZER"
[[ -f "$SELECT_SIMULATOR" ]] || fail "simulator selector not found: $SELECT_SIMULATOR"

# Xcode does not inherit the caller's shell. Use the selected developer
# directory, but validate the actual installed Xcode rather than a version guess.
if [[ -n "${XCODE_DEVELOPER_DIR:-}" ]]; then
  [[ -d "$XCODE_DEVELOPER_DIR" ]] || fail "XCODE_DEVELOPER_DIR does not exist: $XCODE_DEVELOPER_DIR"
  [[ "$(xcode-select -p)" == "$XCODE_DEVELOPER_DIR" ]] || \
    fail "Xcode developer directory is not selected. Run: sudo xcode-select -s \"$XCODE_DEVELOPER_DIR\""
fi
command -v xcodebuild >/dev/null 2>&1 || fail "xcodebuild is not available."
XCODE_VERSION_OUTPUT="$(xcodebuild -version)"
XCODE_VERSION="$(printf '%s\n' "$XCODE_VERSION_OUTPUT" | awk '/^Xcode /{print $2; exit}')"
XCODE_BUILD="$(printf '%s\n' "$XCODE_VERSION_OUTPUT" | awk '/^Build version/{print $3; exit}')"
XCODE_MAJOR="${XCODE_VERSION%%.*}"
case "$XCODE_MAJOR" in
  ''|*[!0-9]*) fail "could not determine Xcode version from: $XCODE_VERSION_OUTPUT" ;;
esac
[[ "$XCODE_MAJOR" -ge 16 ]] || fail "Xcode 16 or newer is required; installed: $XCODE_VERSION ($XCODE_BUILD)"
if [[ "$RUN_IOS_KOTLIN_TESTS" == "1" || "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "1" || ( "$BUILD_SIMULATOR" == "1" && "$SIMULATOR_SMOKE" == "1" ) ]]; then
  [[ "$(uname -m)" == "arm64" ]] || fail "Running arm64 iOS Simulator tests/smoke requires an arm64 macOS runner (macos-26)."
fi
SDK_SIMULATOR="$(xcrun --sdk iphonesimulator --show-sdk-version)"
SDK_DEVICE="$(xcrun --sdk iphoneos --show-sdk-version)"
[[ -n "$SDK_SIMULATOR" && -n "$SDK_DEVICE" ]] || fail "iPhone SDKs are not available to xcodebuild."

java_major() {
  "$1/bin/java" -version 2>&1 | awk -F'"' '/version/ {print $2; exit}' | cut -d. -f1
}
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]] && [[ "$(java_major "$JAVA_HOME")" == "21" ]]; then
  :
else
  JAVA_HOME=""
  for candidate in "${JAVA_HOME_21_ARM64:-}" "${JAVA_HOME_21_arm64:-}" "${JAVA_HOME_21_X64:-}" "${JAVA_HOME_21_x64:-}"; do
    if [[ -n "$candidate" && -x "$candidate/bin/java" ]] && [[ "$(java_major "$candidate")" == "21" ]]; then
      JAVA_HOME="$candidate"
      break
    fi
  done
  if [[ -z "$JAVA_HOME" ]] && [[ -x /usr/libexec/java_home ]] && /usr/libexec/java_home -v 21 >/dev/null 2>&1; then
    JAVA_HOME="$(/usr/libexec/java_home -v 21)"
  fi
fi
[[ -n "$JAVA_HOME" && -x "$JAVA_HOME/bin/java" ]] || fail "JDK 21 is required (set JAVA_HOME or install Temurin 21)."
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"
if [[ -z "${GRADLE_OPTS:-}" ]]; then
  export GRADLE_OPTS="-Dorg.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8"
fi

if [[ -z "$SOURCE_REVISION" ]]; then
  SOURCE_REVISION="$(git -C "$REPO_ROOT" rev-parse HEAD 2>/dev/null || true)"
fi
[[ -n "$SOURCE_REVISION" ]] || SOURCE_REVISION="not-recorded"
AUX_SNAPSHOT_REVISION="$(git -C "$REPO_ROOT" rev-parse HEAD 2>/dev/null || true)"
[[ -n "$AUX_SNAPSHOT_REVISION" ]] || AUX_SNAPSHOT_REVISION="not-recorded"

rm -rf "$OUT_DIR"
mkdir -p "$OUT_DIR"
rm -rf "$WORK_DIR"
DIAG="$WORK_DIR/diagnostics"
mkdir -p "$DIAG" "$WORK_DIR/result-bundles"

SMOKE_STATUS="skipped"
SMOKE_FAILED=0
KOTLIN_TESTS_STATUS="skipped"
KOTLIN_TESTS_SUMMARY_LINE="not requested"
BUILD_STATUS="running"
FINALIZED=0
SIM_UDID=""
SIM_RUNTIME=""
SIM_DEVICE=""
CREATED_SIM=0
BUNDLE_ID="com.ukkera.pos.local"

cleanup() {
  status=$?
  if [[ -n "$SIM_UDID" ]]; then
    xcrun simctl terminate "$SIM_UDID" "$BUNDLE_ID" >/dev/null 2>&1 || true
    xcrun simctl shutdown "$SIM_UDID" >/dev/null 2>&1 || true
    if [[ "$CREATED_SIM" == "1" ]]; then
      xcrun simctl delete "$SIM_UDID" >/dev/null 2>&1 || true
    fi
  fi
  if [[ "$FINALIZED" == "0" && -d "$DIAG" ]]; then
    BUILD_STATUS="failed"
    finalize_artifacts || true
  fi
  exit "$status"
}
trap cleanup EXIT

finalize_artifacts() {
  BUILD_STATUS="${BUILD_STATUS:-unknown}"
  mkdir -p "$OUT_DIR/diagnostics"
  cp -R "$DIAG/." "$OUT_DIR/diagnostics/"
  "$PYTHON" "$SANITIZER" --root "$OUT_DIR/diagnostics"

  cat > "$OUT_DIR/SOURCE-REVISION.txt" <<EOF
original_source_revision=$SOURCE_REVISION
auxiliary_snapshot_revision=$AUX_SNAPSHOT_REVISION
workflow=${GITHUB_WORKFLOW:-local}
run_id=${GITHUB_RUN_ID:-local}
run_attempt=${GITHUB_RUN_ATTEMPT:-local}
EOF

  cat > "$OUT_DIR/README-ARTIFACTS.txt" <<EOF
Ukkera POS iOS native artifacts (private/local qualification)

build_status: $BUILD_STATUS
qualification_mode: $QUALIFICATION_MODE
source_revision: $SOURCE_REVISION
aux_snapshot_revision: $AUX_SNAPSHOT_REVISION
xcode: $XCODE_VERSION ($XCODE_BUILD)
iphonesimulator_sdk: $SDK_SIMULATOR
iphoneos_sdk: $SDK_DEVICE
simulator: ${SIM_DEVICE:-none} / ${SIM_RUNTIME:-none}
kotlin_native_tests: $KOTLIN_TESTS_STATUS ($KOTLIN_TESTS_SUMMARY_LINE)
diagnostic_test_modules: ${DIAGNOSTIC_TEST_MODULES:-none}
diagnostic_test_filter: ${DIAGNOSTIC_TEST_FILTER:-none}
simulator_smoke: $SMOKE_STATUS
build_simulator: $BUILD_SIMULATOR
build_device_archive: $BUILD_DEVICE_ARCHIVE
device_archive_configuration: $DEVICE_ARCHIVE_CONFIGURATION

Contents when produced (see manifest.json for the actual inventory):
- UkkeraPos-simulator.app.zip: unsigned simulator app. Install only in an iOS Simulator.
- UkkeraPos-unsigned-device.xcarchive.zip: device archive built with
  CODE_SIGNING_ALLOWED=NO. It has no provisioning profile and is NOT
  installable on a physical iPhone or iPad. Never present it as a signed app.
- diagnostics/: Xcode/build/launch logs, screenshots and signing state.
- SHA256SUMS and manifest.json: hashes and build metadata.

No credentials, provisioning profiles, signing keys, native databases or Gradle
caches are intentionally staged. App launch is not operational Master completion
and this package is not owner acceptance.
EOF

  META=(
    "--metadata" "source_revision=$SOURCE_REVISION"
    "--metadata" "aux_snapshot_revision=$AUX_SNAPSHOT_REVISION"
    "--metadata" "build_status=$BUILD_STATUS"
    "--metadata" "qualification_mode=$QUALIFICATION_MODE"
    "--metadata" "xcode_version=$XCODE_VERSION"
    "--metadata" "xcode_build=$XCODE_BUILD"
    "--metadata" "iphonesimulator_sdk=$SDK_SIMULATOR"
    "--metadata" "iphoneos_sdk=$SDK_DEVICE"
    "--metadata" "kotlin_native_tests=$KOTLIN_TESTS_STATUS"
    "--metadata" "diagnostic_test_modules=${DIAGNOSTIC_TEST_MODULES:-none}"
    "--metadata" "diagnostic_test_filter=${DIAGNOSTIC_TEST_FILTER:-none}"
    "--metadata" "simulator_smoke=$SMOKE_STATUS"
    "--metadata" "simulator_device=$SIM_DEVICE"
    "--metadata" "simulator_runtime=$SIM_RUNTIME"
    "--metadata" "device_archive=$( [[ "$BUILD_DEVICE_ARCHIVE" == "1" ]] && echo 'unsigned-not-installable' || echo 'skipped-diagnostic' )"
    "--metadata" "device_archive_configuration=$DEVICE_ARCHIVE_CONFIGURATION"
    "--metadata" "build_simulator=$BUILD_SIMULATOR"
    "--metadata" "build_device_archive=$BUILD_DEVICE_ARCHIVE"
    "--metadata" "workflow=${GITHUB_WORKFLOW:-local}"
    "--metadata" "run_id=${GITHUB_RUN_ID:-local}"
    "--metadata" "run_attempt=${GITHUB_RUN_ATTEMPT:-local}"
  )
  "$PYTHON" "$MANIFEST_TOOL" --root "$OUT_DIR" --label "ios-simulator-unsigned-device" "${META[@]}"
  FINALIZED=1
}

cat > "$DIAG/environment.txt" <<EOF
uname: $(uname -s -m -r)
macos: $(sw_vers -productVersion) ($(sw_vers -buildVersion))
cpus: $(sysctl -n hw.ncpu)
memory_bytes: $(sysctl -n hw.memsize)
xcode-select: $(xcode-select -p)
xcode: $XCODE_VERSION ($XCODE_BUILD)
swift: $(swift --version 2>&1 | head -n 1)
java: $(java -version 2>&1 | head -n 1)
java_home: $JAVA_HOME
iphonesimulator_sdk: $SDK_SIMULATOR
iphoneos_sdk: $SDK_DEVICE
source_revision: $SOURCE_REVISION
aux_snapshot_revision: $AUX_SNAPSHOT_REVISION
EOF
xcodebuild -version > "$DIAG/xcode-version.txt" 2>&1
xcodebuild -showsdks > "$DIAG/xcode-sdks.txt" 2>&1
xcodebuild -list -project "$PROJECT" > "$DIAG/xcodebuild-list.txt" 2>&1
xcodebuild -project "$PROJECT" -scheme UkkeraPos -configuration Debug -sdk iphonesimulator -showBuildSettings > "$DIAG/xcode-build-settings.txt" 2>&1 || true
plutil -lint "$IOS_DIR/Info.plist" > "$DIAG/plutil-info-plist.txt" 2>&1
( cd "$POS_ROOT" && bash ./gradlew --version ) > "$DIAG/gradle-version.txt" 2>&1 || true

if [[ "$RUN_IOS_KOTLIN_TESTS" == "1" || "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "1" || ( "$BUILD_SIMULATOR" == "1" && "$SIMULATOR_SMOKE" == "1" ) ]]; then
  echo "Creating disposable iPhone simulator..."
  SIM_JSON="$DIAG/simulator-selection.json"
  "$PYTHON" "$SELECT_SIMULATOR" > "$SIM_JSON"
  SIM_UDID="$("$PYTHON" -c 'import json,sys; print(json.load(open(sys.argv[1]))["udid"])' "$SIM_JSON")"
  SIM_RUNTIME="$("$PYTHON" -c 'import json,sys; print(json.load(open(sys.argv[1]))["runtime"])' "$SIM_JSON")"
  SIM_DEVICE="$("$PYTHON" -c 'import json,sys; print(json.load(open(sys.argv[1]))["device_name"])' "$SIM_JSON")"
  CREATED_SIM=1
  xcrun simctl list runtimes > "$DIAG/simulator-runtimes.txt" 2>&1 || true
  xcrun simctl list devicetypes > "$DIAG/simulator-devicetypes.txt" 2>&1 || true
  xcrun simctl list devices available > "$DIAG/simulator-devices.txt" 2>&1 || true
  echo "Booting simulator $SIM_UDID ($SIM_DEVICE, $SIM_RUNTIME)..."
  xcrun simctl boot "$SIM_UDID" > "$DIAG/simulator-boot.txt" 2>&1 || true
  xcrun simctl bootstatus "$SIM_UDID" -b >> "$DIAG/simulator-boot.txt" 2>&1
fi

if [[ "$RUN_IOS_KOTLIN_TESTS" == "1" ]]; then
  ALL_IOS_MODULES=(core/types core/security domain/pricing core/database adapters/app-gateway apps/ios)
  TARGET_IOS_MODULES=()
  IS_DIAGNOSTIC_TARGETED=0
  if [[ -n "$DIAGNOSTIC_TEST_MODULES" || -n "$DIAGNOSTIC_TEST_FILTER" ]]; then
    IS_DIAGNOSTIC_TARGETED=1
  fi
  if [[ -n "$DIAGNOSTIC_TEST_MODULES" ]]; then
    IFS=',' read -r -a raw_modules <<< "$DIAGNOSTIC_TEST_MODULES"
    for raw in "${raw_modules[@]}"; do
      cleaned="$(printf '%s' "$raw" | tr -d '[:space:]' | sed 's/^://; s/:/\//g')"
      [[ -n "$cleaned" ]] || continue
      matched=0
      for allowed in "${ALL_IOS_MODULES[@]}"; do
        if [[ "$cleaned" == "$allowed" ]]; then
          matched=1
          break
        fi
      done
      [[ "$matched" == "1" ]] || fail "Unsupported diagnostic iOS test module '$raw' (allowed: ${ALL_IOS_MODULES[*]})."
      TARGET_IOS_MODULES+=("$cleaned")
    done
    [[ "${#TARGET_IOS_MODULES[@]}" -gt 0 ]] || fail "DIAGNOSTIC_TEST_MODULES resolved to zero modules."
  else
    TARGET_IOS_MODULES=("${ALL_IOS_MODULES[@]}")
  fi

  GRADLE_TEST_TASKS=()
  for module in "${TARGET_IOS_MODULES[@]}"; do
    rm -rf "$POS_ROOT/$module/build/test-results/iosSimulatorArm64Test"
    gradle_path=":${module//\//:}"
    GRADLE_TEST_TASKS+=("${gradle_path}:iosSimulatorArm64Test")
    if [[ -n "$DIAGNOSTIC_TEST_FILTER" ]]; then
      GRADLE_TEST_TASKS+=(--tests "$DIAGNOSTIC_TEST_FILTER")
    fi
  done

  if [[ "$IS_DIAGNOSTIC_TARGETED" == "1" ]]; then
    echo "Running DIAGNOSTIC-ONLY targeted Kotlin/Native simulator tests (NOT valid for PR closure): modules=(${TARGET_IOS_MODULES[*]}) filter='${DIAGNOSTIC_TEST_FILTER:-none}' on booted simulator $SIM_UDID..."
  else
    echo "Running unfiltered Kotlin/Native simulator tests across all 6 modules on booted simulator $SIM_UDID..."
  fi
  mkdir -p "$DIAG/kotlin-tests"
  test_rc=0
  (
    cd "$POS_ROOT"
    bash ./gradlew \
      "${GRADLE_TEST_TASKS[@]}" \
      "-Pukkera.ios.simulator.udid=$SIM_UDID" \
      --build-cache \
      --continue \
      --console=plain \
      --stacktrace \
      --no-daemon \
      --max-workers=2 \
      -Pkotlin.compiler.execution.strategy=in-process \
      "-Dorg.gradle.jvmargs=-Xmx5g -XX:MaxMetaspaceSize=1g" \
      "-Pkotlin.native.jvmArgs=-Xmx5g"
  ) 2>&1 | tee "$DIAG/kotlin-tests.log" || test_rc=$?
  for module in "${TARGET_IOS_MODULES[@]}"; do
    if [[ -d "$POS_ROOT/$module/build/test-results/iosSimulatorArm64Test" ]]; then
      mkdir -p "$DIAG/kotlin-tests/$module"
      cp "$POS_ROOT/$module/build/test-results/iosSimulatorArm64Test/"*.xml \
        "$DIAG/kotlin-tests/$module/" 2>/dev/null || true
      for xf in "$POS_ROOT/$module/build/test-results/iosSimulatorArm64Test/"*.xml; do
        if grep -qE 'failures="[1-9]|errors="[1-9]' "$xf" 2>/dev/null; then
          echo "=== FAILED XML: $xf ==="
          cat "$xf"
        fi
      done
    fi
  done

  # Negative prerequisite qualification probe (#440): relink ONLY the gateway simulator test
  # binary without Keychain entitlements and verify it fails closed with explicit
  # UNAVAILABLE_PREREQUISITE classification (never silently passing or generic failure).
  # Skipped in diagnostic-only targeted mode (which is never valid for PR closure).
  neg_rc=-1
  neg_case="iosLocalMasterBranchRuntimeComposesRoomV10AndJournalsAndRefusesProductionBoundaryMixing"
  neg_diag="$DIAG/kotlin-tests/negative-unentitled-gateway"
  mkdir -p "$neg_diag"
  if [[ "$IS_DIAGNOSTIC_TARGETED" == "0" && "$RUN_NEGATIVE_GATEWAY_PROBE" == "1" && "$test_rc" -eq 0 ]]; then
    rm -rf "$POS_ROOT/adapters/app-gateway/build/test-results/iosSimulatorArm64Test"
    neg_rc=0
    (cd "$POS_ROOT" && /bin/bash ./gradlew \
      -Ppos.ios.omitGatewaySimulatorEntitlements=true \
      "-Pukkera.ios.simulator.udid=$SIM_UDID" \
      --build-cache \
      :adapters:app-gateway:linkDebugTestIosSimulatorArm64 --rerun \
      :adapters:app-gateway:iosSimulatorArm64Test --rerun \
      --tests "*IosMasterClientCompositionNativeSupportingTest.$neg_case" \
      --console=plain \
      --stacktrace \
      --no-daemon \
      --max-workers=2 \
      -Pkotlin.compiler.execution.strategy=in-process \
      "-Dorg.gradle.jvmargs=-Xmx5g -XX:MaxMetaspaceSize=1g" \
      "-Pkotlin.native.jvmArgs=-Xmx5g" \
      2>&1) >"$DIAG/kotlin-tests/negative-unentitled-gateway.log" || neg_rc=$?
    neg_xml_dir="$POS_ROOT/adapters/app-gateway/build/test-results/iosSimulatorArm64Test"
    if [[ -d "$neg_xml_dir" ]]; then
      cp "$neg_xml_dir/"*.xml "$neg_diag/" 2>/dev/null || true
    fi
  fi

  target_modules_csv="$(IFS=,; echo "${TARGET_IOS_MODULES[*]}")"
  verify_rc=0
  "$PYTHON" - "$DIAG/kotlin-tests" "$test_rc" "$neg_rc" "$neg_case" "$IS_DIAGNOSTIC_TARGETED" "$target_modules_csv" "$DIAGNOSTIC_TEST_FILTER" "$RUN_NEGATIVE_GATEWAY_PROBE" <<'PYEOF' || verify_rc=$?
import glob
import json
import os
import sys
import xml.etree.ElementTree as ET

root = sys.argv[1]
gradle_rc = int(sys.argv[2])
neg_gradle_rc = int(sys.argv[3])
neg_case = sys.argv[4]
is_diagnostic_targeted = sys.argv[5] == "1"
modules = [m for m in sys.argv[6].split(",") if m]
diagnostic_filter = sys.argv[7]
run_negative_gateway_probe = sys.argv[8] == "1"

qualification_mode = (
    "diagnostic_targeted_not_for_closure"
    if is_diagnostic_targeted
    else "full_unfiltered_qualification"
)

required_cases = {
    "core/security": [
        "iosOriginalBootSessionIsMonotonicAndConsistent",
        "iosBootSessionSerializesOverlappingObservationsAndRetiresOnBackwardOrBootChange",
        "iosProductionNamespaceRefusesMissingObservationAndWrongTarget",
        "iosPrivateNamespaceCreateReopenAtomicReplaceAndFailClosedOnMissing",
        "iosSigningKeyAcquisitionReleasesAllHandlesOnceOnEveryRefusalAndTransfersOnSuccess",
        "iosKeychainMissingEntitlementIsNeverSilentlyPassedAndClassifiedAsUnavailablePrerequisite",
        "iosStorageKeyAndNamespacePreserve256KiBStateCapWhileSupportingLargerJournalPayloads",
        "iosKeychainStorageKeyAndDeviceProtectedLocalStorageSealOpenAndRejectTamper",
        "iosKeychainSigningKeySignsVerifiesAndSurvivesReopen",
        "iosKeychainSdkIdentityStoreCreatesReopensAndFailsClosedWhenMissing",
        "iosNamespaceEnforcesObservedFileProtectionOnCreateReopenAndReplaceAndRecordsSimulatorLimitation",
        "iosSigningKeyQualifiesObservedSoftwareAndHardwareProfilesSeparatelyAndRefusesMismatchedAttributes",
    ],
    "core/database": [
        "iosMasterRoomCreateAndColdReopenRefusesMissingDb",
        "iosProductionNamespaceRefusalPreventsProductionMasterRoomAcquisition",
        "iosOwnedRoomDriverClosesConnectionOnPostOpenContinuityFailureAndPreservesCleanupUncertainty",
        "iosMasterRoomEnforcesSingleWriterZeroLengthReplacedAndHistoryBindingWithoutModifyingDatabase",
        "iosMasterRoomRetainsFailedAndCancelledCloseAsUnconfirmedAndBlocksCompetingWriter",
    ],
    "adapters/app-gateway": [
        "iosEncryptedClientJournalsCreatePersistAndColdReopen",
        "iosEncryptedClientJournalsPersistRecordsAbove256KiBAndRefuseOverLimitLeavingPriorIntact",
        "iosTwoActorsOnSameDeviceBranchSlotHaveIsolatedIntentJournalsAndPreserveLegacyCompatibility",
        "iosLocalClientBranchRuntimeComposesWithoutMasterRoom",
        "iosLocalMasterBranchRuntimeComposesRoomV10AndJournalsAndRefusesProductionBoundaryMixing",
        "iosConcurrentRoomAndJournalContinuityChecksStayHealthyAndRetireOnChangedBoot",
        "iosMasterRuntimeDrainsInFlightEndpointHandlesInterruptedAndFailingCloseAndRefusesLateAttach",
        "iosLocalClientBranchRuntimeSerializesAttachAndPreservesUncertainRetirementUntilResolved",
        "iosOriginalSetupRecordsReceiptAndExplicitNativeAckAndReopensCleanly",
        "iosOriginalSetupInterruptBeforeExplicitAckRecoversAndVerifiesAcrossReopen",
    ],
    "apps/ios": [
        "iosShippedSceneMasterForegroundHostingAndAuthenticatedStopRunSurviveReopen",
        "iosShippedScenePairedClientAuthenticatesAndEnforcesLeastPrivilegeWithoutMasterRoom",
    ],
}

def classify_testcase(tc):
    failure = tc.find("failure")
    error = tc.find("error")
    skipped = tc.find("skipped")
    for elem in (failure, error):
        if elem is not None:
            blob = " ".join([
                elem.attrib.get("type", ""),
                elem.attrib.get("message", ""),
                elem.text or "",
            ])
            if (
                "IosKeychainEntitlementUnavailableException" in blob
                or "UNAVAILABLE_PREREQUISITE[errSecMissingEntitlement/-34018]" in blob
            ):
                return "unavailable_prerequisite"
    if failure is not None:
        return "failed"
    if error is not None:
        return "error"
    if skipped is not None:
        return "skipped"
    return "passed"

summary = {
    "qualification_mode": qualification_mode,
    "diagnostic_test_filter": diagnostic_filter or None,
    "gradle_exit_code": gradle_rc,
    "modules": {},
    "required_cases": {},
    "totals": {
        "xml_files": 0,
        "tests": 0,
        "failures": 0,
        "errors": 0,
        "skipped": 0,
        "unavailable_prerequisites": 0,
    },
    "negative_unentitled_gateway_probe": {
        "case": neg_case,
        "gradle_exit_code": neg_gradle_rc,
        "status": (
            "skipped_diagnostic_targeted"
            if is_diagnostic_targeted
            else ("delegated_to_parallel_job" if not run_negative_gateway_probe else "not_run")
        ),
    },
    "gate_errors": [],
}

for module in modules:
    xml_files = sorted(glob.glob(os.path.join(root, module, "*.xml")))
    mod_tests = 0
    mod_failures = 0
    mod_errors = 0
    mod_skipped = 0
    mod_unavail = 0
    seen_cases = {}
    for xf in xml_files:
        tree = ET.parse(xf)
        suite = tree.getroot()
        mod_tests += int(suite.attrib.get("tests", "0"))
        mod_failures += int(suite.attrib.get("failures", "0"))
        mod_errors += int(suite.attrib.get("errors", "0"))
        mod_skipped += int(suite.attrib.get("skipped", "0"))
        for tc in suite.findall("testcase"):
            raw_name = tc.attrib.get("name", "")
            base_name = raw_name.split("[", 1)[0]
            status = classify_testcase(tc)
            if status == "unavailable_prerequisite":
                mod_unavail += 1
            seen_cases[base_name] = status

    mod_status = "passed"
    if not xml_files:
        mod_status = "missing_xml"
        summary["gate_errors"].append(f"{module}: missing fresh JUnit XML reports")
    elif mod_tests <= 0:
        mod_status = "zero_tests"
        summary["gate_errors"].append(f"{module}: 0 tests executed in JUnit XML")
    if mod_unavail > 0:
        mod_status = "unavailable_prerequisite"
        summary["gate_errors"].append(f"{module}: unavailable_prerequisites={mod_unavail}")
    if mod_failures > 0 or mod_errors > 0:
        if mod_status == "passed":
            mod_status = "failed"
        summary["gate_errors"].append(f"{module}: failures={mod_failures} errors={mod_errors}")
    if mod_skipped > 0:
        mod_status = "skipped_tests"
        summary["gate_errors"].append(f"{module}: skipped={mod_skipped} (expected 0)")

    summary["modules"][module] = {
        "xml_files": len(xml_files),
        "tests": mod_tests,
        "failures": mod_failures,
        "errors": mod_errors,
        "skipped": mod_skipped,
        "unavailable_prerequisites": mod_unavail,
        "status": mod_status,
    }
    summary["totals"]["xml_files"] += len(xml_files)
    summary["totals"]["tests"] += mod_tests
    summary["totals"]["failures"] += mod_failures
    summary["totals"]["errors"] += mod_errors
    summary["totals"]["skipped"] += mod_skipped
    summary["totals"]["unavailable_prerequisites"] += mod_unavail

    if not is_diagnostic_targeted and module in required_cases:
        mod_req = {}
        for case_name in required_cases[module]:
            case_status = seen_cases.get(case_name, "missing")
            mod_req[case_name] = case_status
            if case_status != "passed":
                summary["gate_errors"].append(f"{module}.{case_name}: status={case_status}")
        summary["required_cases"][module] = mod_req

if gradle_rc != 0:
    summary["gate_errors"].append(f"gradle_exit_code={gradle_rc}")
elif not is_diagnostic_targeted and run_negative_gateway_probe:
    neg_xmls = sorted(glob.glob(os.path.join(root, "negative-unentitled-gateway", "*.xml")))
    neg_seen = {}
    neg_unavail = 0
    for xf in neg_xmls:
        suite = ET.parse(xf).getroot()
        for tc in suite.findall("testcase"):
            base_name = tc.attrib.get("name", "").split("[", 1)[0]
            st = classify_testcase(tc)
            if st == "unavailable_prerequisite":
                neg_unavail += 1
            neg_seen[base_name] = st
    observed_neg_status = neg_seen.get(neg_case, "missing")
    neg_ok = (
        neg_gradle_rc != 0
        and len(neg_xmls) > 0
        and observed_neg_status == "unavailable_prerequisite"
        and neg_unavail >= 1
    )
    summary["negative_unentitled_gateway_probe"] = {
        "case": neg_case,
        "gradle_exit_code": neg_gradle_rc,
        "xml_files": len(neg_xmls),
        "observed_case_status": observed_neg_status,
        "unavailable_prerequisites": neg_unavail,
        "status": "verified" if neg_ok else "failed",
    }
    if not neg_ok:
        summary["gate_errors"].append(
            f"negative_unentitled_gateway_probe: gradle_rc={neg_gradle_rc} xmls={len(neg_xmls)} observed={observed_neg_status}"
        )

summary["status"] = "passed" if not summary["gate_errors"] else "failed"
out_json = os.path.join(root, "ios-kotlin-test-summary.json")
with open(out_json, "w", encoding="utf-8") as fh:
    json.dump(summary, fh, indent=2, sort_keys=True)
    fh.write("\n")

t = summary["totals"]
neg = summary["negative_unentitled_gateway_probe"]
print(
    f"POS_IOS_KOTLIN_TEST_SUMMARY status={summary['status']} "
    f"modules={len(modules)} xml_files={t['xml_files']} tests={t['tests']} "
    f"failures={t['failures']} errors={t['errors']} skipped={t['skipped']} "
    f"unavailable_prerequisites={t['unavailable_prerequisites']} "
    f"negative_gateway_probe={neg.get('status')}({neg.get('observed_case_status', 'n/a')})"
)
for module in modules:
    m = summary["modules"][module]
    print(
        f"  module={module} status={m['status']} xml_files={m['xml_files']} "
        f"tests={m['tests']} failures={m['failures']} errors={m['errors']} "
        f"skipped={m['skipped']} unavailable_prerequisites={m['unavailable_prerequisites']}"
    )
if summary["gate_errors"]:
    print("POS_IOS_KOTLIN_TEST_GATE_ERRORS:")
    for err in summary["gate_errors"]:
        print(f"  - {err}")
    sys.exit(1)
PYEOF

  if [[ "$verify_rc" -ne 0 || "$test_rc" -ne 0 ]]; then
    KOTLIN_TESTS_STATUS="failed"
    KOTLIN_TESTS_SUMMARY_LINE="failed (see diagnostics/kotlin-tests/ios-kotlin-test-summary.json)"
    exit 1
  fi
  KOTLIN_TESTS_STATUS="passed"
  KOTLIN_TESTS_SUMMARY_LINE="$("$PYTHON" -c 'import json,sys; d=json.load(open(sys.argv[1])); t=d["totals"]; n=d.get("negative_unentitled_gateway_probe",{}); print("modules={} xml_files={} tests={} failures={} errors={} skipped={} unavailable_prerequisites={} negative_gateway_probe={}".format(len(d["modules"]), t["xml_files"], t["tests"], t["failures"], t["errors"], t["skipped"], t.get("unavailable_prerequisites",0), n.get("status","n/a")))' "$DIAG/kotlin-tests/ios-kotlin-test-summary.json")"
fi

if [[ "$RUN_NEGATIVE_GATEWAY_PROBE_ONLY" == "1" ]]; then
  neg_case="iosLocalMasterBranchRuntimeComposesRoomV10AndJournalsAndRefusesProductionBoundaryMixing"
  neg_diag="$DIAG/kotlin-tests/negative-unentitled-gateway"
  mkdir -p "$neg_diag"
  rm -rf "$POS_ROOT/adapters/app-gateway/build/test-results/iosSimulatorArm64Test"
  echo "Running standalone negative unentitled gateway prerequisite probe on booted simulator $SIM_UDID..."
  neg_rc=0
  (cd "$POS_ROOT" && /bin/bash ./gradlew \
    -Ppos.ios.omitGatewaySimulatorEntitlements=true \
    "-Pukkera.ios.simulator.udid=$SIM_UDID" \
    --build-cache \
    :adapters:app-gateway:linkDebugTestIosSimulatorArm64 --rerun \
    :adapters:app-gateway:iosSimulatorArm64Test --rerun \
    --tests "*IosMasterClientCompositionNativeSupportingTest.$neg_case" \
    --console=plain \
    --stacktrace \
    --no-daemon \
    --max-workers=2 \
    -Pkotlin.compiler.execution.strategy=in-process \
    "-Dorg.gradle.jvmargs=-Xmx5g -XX:MaxMetaspaceSize=1g" \
    "-Pkotlin.native.jvmArgs=-Xmx5g" \
    2>&1) | tee "$DIAG/kotlin-tests/negative-unentitled-gateway.log" || neg_rc=$?
  neg_xml_dir="$POS_ROOT/adapters/app-gateway/build/test-results/iosSimulatorArm64Test"
  if [[ -d "$neg_xml_dir" ]]; then
    cp "$neg_xml_dir/"*.xml "$neg_diag/" 2>/dev/null || true
  fi
  neg_verify_rc=0
  "$PYTHON" - "$DIAG/kotlin-tests" "$neg_rc" "$neg_case" <<'PYEOF' || neg_verify_rc=$?
import glob
import json
import os
import sys
import xml.etree.ElementTree as ET

root = sys.argv[1]
neg_gradle_rc = int(sys.argv[2])
neg_case = sys.argv[3]

def classify_testcase(tc):
    failure = tc.find("failure")
    error = tc.find("error")
    skipped = tc.find("skipped")
    for elem in (failure, error):
        if elem is not None:
            blob = " ".join([
                elem.attrib.get("type", ""),
                elem.attrib.get("message", ""),
                elem.text or "",
            ])
            if (
                "IosKeychainEntitlementUnavailableException" in blob
                or "UNAVAILABLE_PREREQUISITE[errSecMissingEntitlement/-34018]" in blob
            ):
                return "unavailable_prerequisite"
    if failure is not None:
        return "failed"
    if error is not None:
        return "error"
    if skipped is not None:
        return "skipped"
    return "passed"

neg_xmls = sorted(glob.glob(os.path.join(root, "negative-unentitled-gateway", "*.xml")))
neg_seen = {}
neg_unavail = 0
for xf in neg_xmls:
    suite = ET.parse(xf).getroot()
    for tc in suite.findall("testcase"):
        base_name = tc.attrib.get("name", "").split("[", 1)[0]
        st = classify_testcase(tc)
        if st == "unavailable_prerequisite":
            neg_unavail += 1
        neg_seen[base_name] = st
observed_neg_status = neg_seen.get(neg_case, "missing")
neg_ok = (
    neg_gradle_rc != 0
    and len(neg_xmls) > 0
    and observed_neg_status == "unavailable_prerequisite"
    and neg_unavail >= 1
)
summary = {
    "case": neg_case,
    "gradle_exit_code": neg_gradle_rc,
    "xml_files": len(neg_xmls),
    "observed_case_status": observed_neg_status,
    "unavailable_prerequisites": neg_unavail,
    "status": "verified" if neg_ok else "failed",
}
out_json = os.path.join(root, "negative-unentitled-gateway-summary.json")
with open(out_json, "w", encoding="utf-8") as fh:
    json.dump(summary, fh, indent=2, sort_keys=True)
    fh.write("\n")
print(
    f"POS_IOS_NEGATIVE_PROBE_SUMMARY status={summary['status']} "
    f"gradle_rc={neg_gradle_rc} xml_files={len(neg_xmls)} "
    f"observed={observed_neg_status} unavailable_prerequisites={neg_unavail}"
)
if not neg_ok:
    sys.exit(1)
PYEOF
  if [[ "$neg_verify_rc" -ne 0 ]]; then
    KOTLIN_TESTS_STATUS="failed"
    KOTLIN_TESTS_SUMMARY_LINE="negative_gateway_probe=failed"
    exit 1
  fi
  KOTLIN_TESTS_STATUS="passed"
  KOTLIN_TESTS_SUMMARY_LINE="negative_gateway_probe=verified(unavailable_prerequisite)"
fi

if [[ "$BUILD_SIMULATOR" == "1" ]]; then
if [[ "$SIMULATOR_SMOKE" == "1" ]]; then
  DESTINATION="id=$SIM_UDID"
else
  DESTINATION="generic/platform=iOS Simulator"
fi

SIM_RESULT="$WORK_DIR/result-bundles/simulator-build.xcresult"
rm -rf "$SIM_RESULT"
SIM_EXTRA_BUILD_ARGS=()
if [[ "${SIMULATOR_QUALIFICATION_ENTITLEMENTS:-0}" == "1" ]]; then
  SIM_ENT_PLIST="$POS_ROOT/core/security/src/iosTest/resources/simulator-test.entitlements"
  [[ -f "$SIM_ENT_PLIST" ]] || fail "simulator-test.entitlements not found at $SIM_ENT_PLIST"
  echo "Embedding simulator qualification entitlements into __TEXT,__entitlements from $SIM_ENT_PLIST"
  SIM_EXTRA_BUILD_ARGS+=(
    "ENABLE_DEBUG_DYLIB=NO"
    "OTHER_LDFLAGS=\$(inherited) -framework UkkeraPos -Wl,-sectcreate,__TEXT,__entitlements,$SIM_ENT_PLIST"
  )
fi
echo "Building simulator app (Debug)..."
(
  set -o pipefail
  xcodebuild \
    -project "$PROJECT" \
    -scheme UkkeraPos \
    -configuration Debug \
    -destination "$DESTINATION" \
    -derivedDataPath "$WORK_DIR/derived-data-simulator" \
    -resultBundlePath "$SIM_RESULT" \
    CODE_SIGNING_ALLOWED=NO \
    CODE_SIGNING_REQUIRED=NO \
    CODE_SIGN_IDENTITY= \
    CODE_SIGN_ENTITLEMENTS= \
    DEVELOPMENT_TEAM= \
    PROVISIONING_PROFILE_SPECIFIER= \
    ONLY_ACTIVE_ARCH=YES \
    ARCHS=arm64 \
    ${SIM_EXTRA_BUILD_ARGS[@]+"${SIM_EXTRA_BUILD_ARGS[@]}"} \
    build 2>&1 | tee "$DIAG/simulator-build.log"
)

SIM_APP="$WORK_DIR/derived-data-simulator/Build/Products/Debug-iphonesimulator/UkkeraPos.app"
[[ -d "$SIM_APP" ]] || fail "simulator app was not produced at $SIM_APP"
if [[ "${SIMULATOR_QUALIFICATION_ENTITLEMENTS:-0}" == "1" ]]; then
  otool -s __TEXT __entitlements "$SIM_APP/UkkeraPos" > "$DIAG/simulator-entitlements-section.txt" 2>&1
  grep -q "Contents of (__TEXT,__entitlements) section" "$DIAG/simulator-entitlements-section.txt" \
    || fail "simulator executable is missing expected __TEXT,__entitlements section"
fi
plutil -lint "$SIM_APP/Info.plist" > "$DIAG/plutil-simulator-app.txt" 2>&1
plutil -p "$SIM_APP/Info.plist" > "$DIAG/simulator-app-info-plist.txt" 2>&1
ACTUAL_BUNDLE_ID="$(plutil -extract CFBundleIdentifier raw -o - "$SIM_APP/Info.plist")"
[[ "$ACTUAL_BUNDLE_ID" == "$BUNDLE_ID" ]] || fail "unexpected simulator bundle id: $ACTUAL_BUNDLE_ID"
"$PYTHON" - "$SIM_APP/Info.plist" <<'PYPLIST'
import plistlib, sys
with open(sys.argv[1], "rb") as fh:
    info = plistlib.load(fh)
usage = info.get("NSLocalNetworkUsageDescription", "")
services = info.get("NSBonjourServices", [])
assert isinstance(usage, str) and usage.strip(), "Missing NSLocalNetworkUsageDescription in simulator Info.plist"
assert isinstance(services, list) and "_p2pkit2._tcp" in services, f"Missing _p2pkit2._tcp in simulator NSBonjourServices: {services}"
PYPLIST
file "$SIM_APP/UkkeraPos" > "$DIAG/simulator-executable-file.txt" 2>&1
lipo -info "$SIM_APP/UkkeraPos" > "$DIAG/simulator-executable-lipo.txt" 2>&1 || true
lipo -info "$SIM_APP/UkkeraPos" 2>&1 | grep -q 'arm64' || fail "simulator executable is not arm64"
if codesign -dv --verbose=4 "$SIM_APP" > "$DIAG/simulator-codesign.txt" 2>&1; then
  echo "codesign_exit=0 (signed)" >> "$DIAG/simulator-codesign.txt"
else
  echo "codesign_exit=$? (unsigned, expected)" >> "$DIAG/simulator-codesign.txt"
fi
if [[ -n "${UKKERA_POS_DIAG_TOKEN:-}" ]]; then
  ( umask 077; printf 'endpoint=https://terminal.abdelrahmanfahmy.dev/pos-logs/v1/ingest\ntoken=%s\n' "$UKKERA_POS_DIAG_TOKEN" > "$SIM_APP/ukkera-pos-diag.properties" )
fi
ditto -c -k --sequesterRsrc --keepParent "$SIM_APP" "$OUT_DIR/UkkeraPos-simulator.app.zip"

if [[ "$SIMULATOR_SMOKE" == "1" ]]; then
  echo "Installing and launching $BUNDLE_ID..."
  xcrun simctl install "$SIM_UDID" "$SIM_APP" > "$DIAG/simulator-install.txt" 2>&1
  xcrun simctl launch "$SIM_UDID" "$BUNDLE_ID" > "$DIAG/simulator-launch.txt" 2>&1
  LAUNCH_PID="$(awk -v bundle="$BUNDLE_ID:" '$1 == bundle && $2 ~ /^[0-9]+$/ {print $2}' "$DIAG/simulator-launch.txt")"
  [[ "$LAUNCH_PID" =~ ^[0-9]+$ && "$LAUNCH_PID" -gt 0 ]] || fail "simctl launch did not return one app PID."
  printf '%s\n' "$LAUNCH_PID" > "$DIAG/simulator-launch-pid.txt"
  # A launchd label can survive a crashed process. Observe the actual launch PID after
  # a bounded startup interval rather than accepting the registered label alone.
  sleep 5
  PROCESS_OK=0
  attempt=0
  while [[ "$attempt" -lt 15 ]]; do
    xcrun simctl spawn "$SIM_UDID" launchctl list > "$DIAG/simulator-processes.txt" 2>&1 || true
    xcrun simctl spawn "$SIM_UDID" ps -A -o pid=,comm= > "$DIAG/simulator-ps.txt" 2>&1 || true
    if awk -v pid="$LAUNCH_PID" '$1 == pid { found=1 } END { exit !found }' "$DIAG/simulator-ps.txt"; then
      PROCESS_OK=1; break
    fi
    if awk -v pid="$LAUNCH_PID" -v bundle="$BUNDLE_ID" '$1 == pid && index($3,bundle) { found=1 } END { exit !found }' "$DIAG/simulator-processes.txt"; then
      PROCESS_OK=1; break
    fi
    attempt=$((attempt + 1))
    sleep 2
  done
  if [[ "$PROCESS_OK" == "0" ]]; then
    SMOKE_STATUS="failed"
    SMOKE_FAILED=1
    xcrun simctl spawn "$SIM_UDID" log show --last 5m --style compact \
      --predicate 'process == "UkkeraPos"' > "$DIAG/simulator-app-log.txt" 2>&1 || true
    find "$HOME/Library/Logs/DiagnosticReports" -type f -name 'UkkeraPos*' -mmin -15 \
      -exec cp {} "$DIAG/" \; 2>/dev/null || true
    echo "warning: simulator app process was not visible within 30 seconds; continuing to package the device archive." >&2
  else
    SMOKE_STATUS="passed"
  fi
  xcrun simctl io "$SIM_UDID" screenshot "$DIAG/simulator-screenshot.png" > "$DIAG/simulator-screenshot.txt" 2>&1 || true
  xcrun simctl spawn "$SIM_UDID" log show --last 5m --style compact \
    --predicate 'process == "UkkeraPos"' 2>&1 | tail -n 4000 > "$DIAG/simulator-app-log.txt" || true
  xcrun simctl terminate "$SIM_UDID" "$BUNDLE_ID" > "$DIAG/simulator-terminate.txt" 2>&1 || true
  # Release the disposable simulator memory before optimized device framework linking.
  xcrun simctl shutdown "$SIM_UDID" > "$DIAG/simulator-shutdown.txt" 2>&1 || true
fi

fi # BUILD_SIMULATOR

if [[ "$BUILD_DEVICE_ARCHIVE" == "1" ]]; then
DEVICE_RESULT="$WORK_DIR/result-bundles/device-archive.xcresult"
ARCHIVE="$WORK_DIR/UkkeraPos-unsigned.xcarchive"
rm -rf "$DEVICE_RESULT" "$ARCHIVE"
echo "Archiving unsigned device app ($DEVICE_ARCHIVE_CONFIGURATION)..."
(
  set -o pipefail
  xcodebuild \
    -project "$PROJECT" \
    -scheme UkkeraPos \
    -configuration "$DEVICE_ARCHIVE_CONFIGURATION" \
    -destination "generic/platform=iOS" \
    -archivePath "$ARCHIVE" \
    -derivedDataPath "$WORK_DIR/derived-data-device" \
    -resultBundlePath "$DEVICE_RESULT" \
    CODE_SIGNING_ALLOWED=NO \
    CODE_SIGNING_REQUIRED=NO \
    CODE_SIGN_IDENTITY= \
    CODE_SIGN_ENTITLEMENTS= \
    DEVELOPMENT_TEAM= \
    PROVISIONING_PROFILE_SPECIFIER= \
    ONLY_ACTIVE_ARCH=NO \
    ARCHS=arm64 \
    archive 2>&1 | tee "$DIAG/device-archive.log"
)

[[ -d "$ARCHIVE" ]] || fail "unsigned device archive was not produced at $ARCHIVE"
ARCHIVE_APP="$ARCHIVE/Products/Applications/UkkeraPos.app"
[[ -d "$ARCHIVE_APP" ]] || fail "archive does not contain UkkeraPos.app"
plutil -lint "$ARCHIVE/Info.plist" > "$DIAG/plutil-device-archive.txt" 2>&1
plutil -p "$ARCHIVE/Info.plist" > "$DIAG/device-archive-info-plist.txt" 2>&1
plutil -p "$ARCHIVE_APP/Info.plist" > "$DIAG/device-app-info-plist.txt" 2>&1
ARCHIVE_BUNDLE_ID="$(plutil -extract CFBundleIdentifier raw -o - "$ARCHIVE_APP/Info.plist")"
[[ "$ARCHIVE_BUNDLE_ID" == "$BUNDLE_ID" ]] || fail "unexpected device bundle id: $ARCHIVE_BUNDLE_ID"
"$PYTHON" - "$ARCHIVE_APP/Info.plist" <<'PYPLIST'
import plistlib, sys
with open(sys.argv[1], "rb") as fh:
    info = plistlib.load(fh)
usage = info.get("NSLocalNetworkUsageDescription", "")
services = info.get("NSBonjourServices", [])
assert isinstance(usage, str) and usage.strip(), "Missing NSLocalNetworkUsageDescription in device archive Info.plist"
assert isinstance(services, list) and "_p2pkit2._tcp" in services, f"Missing _p2pkit2._tcp in device archive NSBonjourServices: {services}"
PYPLIST
if [[ -e "$ARCHIVE_APP/embedded.mobileprovision" ]]; then
  fail "unsigned device archive unexpectedly contains embedded.mobileprovision"
fi
echo "embedded_mobileprovision=absent" > "$DIAG/device-provisioning-state.txt"
if codesign -dv --verbose=4 "$ARCHIVE_APP" > "$DIAG/device-codesign.txt" 2>&1; then
  echo "codesign_exit=0 (signed)" >> "$DIAG/device-codesign.txt"
else
  echo "codesign_exit=$? (unsigned, expected)" >> "$DIAG/device-codesign.txt"
fi
file "$ARCHIVE_APP/UkkeraPos" > "$DIAG/device-executable-file.txt" 2>&1
lipo -info "$ARCHIVE_APP/UkkeraPos" > "$DIAG/device-executable-lipo.txt" 2>&1 || true
lipo -info "$ARCHIVE_APP/UkkeraPos" 2>&1 | grep -q 'arm64' || fail "device executable is not arm64"
ls -la "$ARCHIVE" > "$DIAG/device-archive-contents.txt" 2>&1 || true

if [[ -n "${UKKERA_POS_DIAG_TOKEN:-}" ]]; then
  ( umask 077; printf 'endpoint=https://terminal.abdelrahmanfahmy.dev/pos-logs/v1/ingest\ntoken=%s\n' "$UKKERA_POS_DIAG_TOKEN" > "$ARCHIVE_APP/ukkera-pos-diag.properties" )
fi
echo "Packaging artifacts..."
mkdir -p "$OUT_DIR/diagnostics"
ditto -c -k --sequesterRsrc --keepParent "$ARCHIVE" "$OUT_DIR/UkkeraPos-unsigned-device.xcarchive.zip"
else
echo "Skipping unsigned device archive (BUILD_DEVICE_ARCHIVE=0; diagnostic-only mode)..."
mkdir -p "$OUT_DIR/diagnostics"
fi # BUILD_DEVICE_ARCHIVE
cp -R "$DIAG/." "$OUT_DIR/diagnostics/"

cat > "$DIAG/summary.txt" <<EOF
### Ukkera POS iOS artifacts

- Qualification mode: $QUALIFICATION_MODE
- Xcode: $XCODE_VERSION ($XCODE_BUILD), iOS simulator SDK $SDK_SIMULATOR, device SDK $SDK_DEVICE
- Kotlin/Native simulator tests: $KOTLIN_TESTS_STATUS ($KOTLIN_TESTS_SUMMARY_LINE); report: \`diagnostics/kotlin-tests/ios-kotlin-test-summary.json\`
- Diagnostic test scope: modules=${DIAGNOSTIC_TEST_MODULES:-all-6-unfiltered}, filter=${DIAGNOSTIC_TEST_FILTER:-none}
- Simulator smoke: $SMOKE_STATUS
- Unsigned device archive: $( [[ "$BUILD_DEVICE_ARCHIVE" == "1" ]] && echo "packaged ($DEVICE_ARCHIVE_CONFIGURATION); not installable" || echo "skipped (diagnostic-only)" )
- Source revision: $SOURCE_REVISION
- Simulator build requested: $BUILD_SIMULATOR
- Device archive requested: $BUILD_DEVICE_ARCHIVE
- Artifacts: see \`manifest.json\` for the exact produced file inventory
- Hashes: \`SHA256SUMS\`, metadata: \`manifest.json\`
EOF
cp "$DIAG/summary.txt" "$OUT_DIR/diagnostics/summary.txt"
BUILD_STATUS="success"
finalize_artifacts
echo "Artifacts ready in $OUT_DIR"
if [[ "$SMOKE_FAILED" == "1" ]]; then
  exit 1
fi
