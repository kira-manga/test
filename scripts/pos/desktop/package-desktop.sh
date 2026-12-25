#!/usr/bin/env bash
# Package the POS Compose desktop launcher as a local test DMG or MSI.
#
# DMG is built only on macOS and MSI only on Windows. Explicit macOS signing
# configuration is observed and verified; MSI remains unsigned. Package signatures,
# native identity probes, notarization and full application acceptance are distinct.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
POS_ROOT="${POS_ROOT:-$REPO_ROOT/apps/pos}"
OUT_DIR="$REPO_ROOT/build/pos-artifacts/desktop"
WORK_DIR="$REPO_ROOT/build/pos-artifacts/work/desktop"
FORMAT=""
ARCH=""
SMOKE="${DESKTOP_SMOKE:-0}"
SOURCE_REVISION="${SOURCE_REVISION:-}"

usage() {
  cat <<'EOF'
usage: package-desktop.sh [options]

options:
  --pos-root PATH       POS Gradle build directory (default: <repo>/apps/pos)
  --out PATH            artifact payload directory
  --work-dir PATH       disposable build/diagnostics directory
  --format dmg|msi|deb  package format (default: host platform)
  --arch arm64|x64      expected host architecture (default: host)
  --smoke               launch the packaged app with --smoke-exit after packaging
  --source-revision SHA original source revision to record
  -h, --help            show this help
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --pos-root) POS_ROOT="$2"; shift 2 ;;
    --out) OUT_DIR="$2"; shift 2 ;;
    --work-dir) WORK_DIR="$2"; shift 2 ;;
    --format) FORMAT="$2"; shift 2 ;;
    --arch) ARCH="$2"; shift 2 ;;
    --smoke) SMOKE=1; shift ;;
    --source-revision) SOURCE_REVISION="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "error: unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

fail() { echo "error: $*" >&2; exit 2; }

case "$(uname -s)" in
  Darwin) HOST_OS=macos ;;
  Linux) HOST_OS=linux ;;
  MINGW*|MSYS*|CYGWIN*) HOST_OS=windows ;;
  *) fail "desktop packaging is supported on macOS (dmg), Linux (deb), and Windows (msi), not $(uname -s)." ;;
esac

if [[ -z "$FORMAT" ]]; then
  if [[ "$HOST_OS" == "macos" ]]; then FORMAT=dmg
  elif [[ "$HOST_OS" == "linux" ]]; then FORMAT=deb
  else FORMAT=msi
  fi
fi
case "$FORMAT" in
  dmg)
    [[ "$HOST_OS" == "macos" ]] || fail "DMG packaging requires macOS."
    GRADLE_TASK=packageDmg
    COMPOSE_DIR=dmg
    EXT=dmg
    ;;
  deb)
    [[ "$HOST_OS" == "linux" ]] || fail "DEB packaging requires Linux."
    GRADLE_TASK=packageDeb
    COMPOSE_DIR=deb
    EXT=deb
    ;;
  msi)
    [[ "$HOST_OS" == "windows" ]] || fail "MSI packaging requires Windows."
    GRADLE_TASK=packageMsi
    COMPOSE_DIR=msi
    EXT=msi
    ;;
  *) fail "--format must be dmg, deb, or msi." ;;
esac

if [[ -z "$ARCH" ]]; then
  case "$(uname -m)" in
    arm64|aarch64) ARCH=arm64 ;;
    x86_64|amd64) ARCH=x64 ;;
    *) fail "unsupported host architecture: $(uname -m)" ;;
  esac
fi
case "$ARCH" in
  arm64|x64) ;;
  *) fail "--arch must be arm64 or x64." ;;
esac
HOST_ARCH="$(uname -m)"
case "$HOST_ARCH" in
  arm64|aarch64) HOST_ARCH=arm64 ;;
  x86_64|amd64) HOST_ARCH=x64 ;;
esac
[[ "$ARCH" == "$HOST_ARCH" ]] || fail "cross-architecture packaging is not supported: requested $ARCH on $HOST_ARCH."

DEFAULT_OUT="$REPO_ROOT/build/pos-artifacts/desktop-$HOST_OS-$ARCH"
if [[ "$OUT_DIR" == "$REPO_ROOT/build/pos-artifacts/desktop" ]]; then
  OUT_DIR="$DEFAULT_OUT"
fi
case "$OUT_DIR" in
  ""|"/"|"$REPO_ROOT"|"$HOME") fail "refusing unsafe output directory: $OUT_DIR" ;;
esac
case "$OUT_DIR" in /*|[A-Za-z]:/*) ;; *) fail "output directory must be absolute: $OUT_DIR" ;; esac
case "$WORK_DIR" in
  ""|"/"|"$REPO_ROOT"|"$HOME") fail "refusing unsafe work directory: $WORK_DIR" ;;
esac
case "$WORK_DIR" in /*|[A-Za-z]:/*) ;; *) fail "work directory must be absolute: $WORK_DIR" ;; esac

[[ -d "$POS_ROOT" ]] || fail "POS root does not exist: $POS_ROOT"
[[ -f "$POS_ROOT/gradlew" ]] || fail "POS Gradle wrapper not found: $POS_ROOT/gradlew"
[[ -f "$POS_ROOT/apps/desktop/build.gradle.kts" ]] || fail "desktop build file not found."

PYTHON="${PYTHON:-}"
if [[ -z "$PYTHON" ]]; then
  if command -v python3 >/dev/null 2>&1; then
    PYTHON=python3
  elif command -v python >/dev/null 2>&1; then
    PYTHON=python
  else
    fail "python3 is required for artifact manifests."
  fi
fi
MANIFEST_TOOL="$REPO_ROOT/scripts/pos/artifact_manifest.py"
SANITIZER="$REPO_ROOT/scripts/pos/sanitize_diagnostics.py"
[[ -f "$MANIFEST_TOOL" ]] || fail "manifest tool not found: $MANIFEST_TOOL"
[[ -f "$SANITIZER" ]] || fail "diagnostic sanitizer not found: $SANITIZER"

java_major() {
  "$1/bin/java" -version 2>&1 | awk -F'"' '/version/ {print $2; exit}' | cut -d. -f1
}

# Git Bash receives JAVA_HOME as a Windows path. Normalize it so shell tests,
# the Gradle wrapper and jpackage resolution use the same executable.
if [[ "$HOST_OS" == "windows" && -n "${JAVA_HOME:-}" ]] && command -v cygpath >/dev/null 2>&1; then
  JAVA_HOME="$(cygpath -u "$JAVA_HOME")"
fi
if [[ -n "${JAVA_HOME:-}" && -x "$JAVA_HOME/bin/java" ]] && [[ "$(java_major "$JAVA_HOME")" == "21" ]]; then
  :
else
  JAVA_HOME=""
  for candidate in "${JAVA_HOME_21_X64:-}" "${JAVA_HOME_21_x64:-}" "${JAVA_HOME_21_ARM64:-}" "${JAVA_HOME_21_arm64:-}"; do
    if [[ "$HOST_OS" == "windows" && -n "$candidate" ]] && command -v cygpath >/dev/null 2>&1; then
      candidate="$(cygpath -u "$candidate")"
    fi
    if [[ -n "$candidate" && -x "$candidate/bin/java" ]] && [[ "$(java_major "$candidate")" == "21" ]]; then
      JAVA_HOME="$candidate"
      break
    fi
  done
  if [[ -z "$JAVA_HOME" && "$HOST_OS" == "macos" && -x /usr/libexec/java_home ]] && /usr/libexec/java_home -v 21 >/dev/null 2>&1; then
    JAVA_HOME="$(/usr/libexec/java_home -v 21)"
  fi
fi
[[ -n "$JAVA_HOME" && -x "$JAVA_HOME/bin/java" ]] || fail "JDK 21 is required (set JAVA_HOME or install Temurin 21)."
[[ -x "$JAVA_HOME/bin/jpackage" ]] || fail "JDK 21 jpackage was not found under $JAVA_HOME."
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
mkdir -p "$DIAG"

PACKAGE=""
SMOKE_STATUS="skipped"
SIGNING_STATUS="unsigned-local-test"
BUILD_STATUS="running"
FINALIZED=0
MOUNT_POINT=""
LINUX_PROBE_TMP=""

cleanup() {
  status=$?
  if [[ -n "$MOUNT_POINT" && -d "$MOUNT_POINT" ]]; then
    hdiutil detach "$MOUNT_POINT" >/dev/null 2>&1 || hdiutil detach "$MOUNT_POINT" -force >/dev/null 2>&1 || true
  fi
  if [[ -n "$LINUX_PROBE_TMP" && -d "$LINUX_PROBE_TMP" ]]; then
    rm -rf "$LINUX_PROBE_TMP" || true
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
  if [[ -d "$POS_ROOT/apps/desktop/build/compose/logs" ]]; then
    mkdir -p "$DIAG/compose-tool-logs"
    cp -R "$POS_ROOT/apps/desktop/build/compose/logs/." "$DIAG/compose-tool-logs/" || true
  fi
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
Ukkera POS desktop test package

build_status: $BUILD_STATUS
host: $HOST_OS / $HOST_ARCH
format: $FORMAT
source_revision: $SOURCE_REVISION
aux_snapshot_revision: $AUX_SNAPSHOT_REVISION
java: $(java -version 2>&1 | head -n 1)
package: ${PACKAGE:-not-produced}
desktop_smoke: $SMOKE_STATUS
signing: $SIGNING_STATUS

Contents:
- The $FORMAT package (when produced).
- diagnostics/: Gradle/package verification logs and signing state.
- SHA256SUMS and manifest.json: hashes and build metadata.

The signing value above records this package's observed signature state.
macOS notarization is not performed here. Windows MSI signing is separate from
the signed test MSIX, whose own summary and certificate are included when built.
Package/startup checks do not establish full POS workflows or owner acceptance.
No credentials, signing keys, native databases or Gradle caches are intentionally
staged.
EOF

  META=(
    "--metadata" "source_revision=$SOURCE_REVISION"
    "--metadata" "aux_snapshot_revision=$AUX_SNAPSHOT_REVISION"
    "--metadata" "build_status=$BUILD_STATUS"
    "--metadata" "host_os=$HOST_OS"
    "--metadata" "host_arch=$HOST_ARCH"
    "--metadata" "format=$FORMAT"
    "--metadata" "package=$PACKAGE"
    "--metadata" "desktop_smoke=$SMOKE_STATUS"
    "--metadata" "signing=$SIGNING_STATUS"
    "--metadata" "workflow=${GITHUB_WORKFLOW:-local}"
    "--metadata" "run_id=${GITHUB_RUN_ID:-local}"
    "--metadata" "run_attempt=${GITHUB_RUN_ATTEMPT:-local}"
  )
  "$PYTHON" "$MANIFEST_TOOL" --root "$OUT_DIR" --label "desktop-$HOST_OS-$ARCH-unsigned-$FORMAT" "${META[@]}"
  FINALIZED=1
}

cat > "$DIAG/environment.txt" <<EOF
host_os: $HOST_OS
host_arch: $HOST_ARCH
uname: $(uname -s -m -r)
java_home: $JAVA_HOME
java: $(java -version 2>&1 | head -n 1)
jpackage: $("$JAVA_HOME/bin/jpackage" --version 2>&1 | head -n 1)
source_revision: $SOURCE_REVISION
aux_snapshot_revision: $AUX_SNAPSHOT_REVISION
EOF
bash "$POS_ROOT/gradlew" --version > "$DIAG/gradle-version.txt" 2>&1 || true
"$JAVA_HOME/bin/jpackage" --version > "$DIAG/jpackage-version.txt" 2>&1 || true

PKG_LOG="$DIAG/package.log"
DIST_DIR="$POS_ROOT/apps/desktop/build/compose/binaries/main/$COMPOSE_DIR"
rm -rf "$DIST_DIR"

echo "Building $FORMAT with :apps:desktop:$GRADLE_TASK ..."
(
  cd "$POS_ROOT"
  MAC_SIGNING_ARGS=()
  if [[ "$FORMAT" == "dmg" && -n "${POS_MAC_SIGNING_IDENTITY:-}" ]]; then
    # Developer ID signing (owner-provided certificate in a throwaway runner keychain).
    MAC_SIGNING_ARGS=(-Pcompose.desktop.mac.sign=true
      "-Pcompose.desktop.mac.signing.identity=$POS_MAC_SIGNING_IDENTITY"
      "-Pcompose.desktop.mac.signing.keychain=$POS_MAC_KEYCHAIN")
  fi
  if [[ "$FORMAT" == "dmg" && -n "${UKKERA_EXPECTED_TEAM_ID:-}" && -n "${POS_MAC_DESIGNATED_REQUIREMENT_SHA256:-}" ]]; then
    # Expected Master service identity (DesktopMacServiceIdentity) from the owner's certificate.
    MAC_SIGNING_ARGS+=("-Pukkera.mac.signing.teamIdentifier=$UKKERA_EXPECTED_TEAM_ID"
      "-Pukkera.mac.signing.designatedRequirementSha256=$POS_MAC_DESIGNATED_REQUIREMENT_SHA256")
  fi
  # Keep this array nonempty: the system Bash on macOS treats an empty array
  # expansion as unbound under set -u.
  GRADLE_TARGET_ARGS=(":apps:desktop:$GRADLE_TASK")
  if [[ "$FORMAT" == "deb" ]]; then
    GRADLE_TARGET_ARGS+=(":apps:desktop:createDistributable")
  fi
  if [[ "$FORMAT" == "msi" ]]; then
    # Actual Windows AccessCheck rejects an unpackaged non-administrator token.
    # The MSIX installation probe separately tests the matching packaged token.
    GRADLE_TARGET_ARGS+=(:apps:desktop:test --tests '*DesktopMasterConsoleAccessSupportingTest')
  fi
  bash ./gradlew \
    "${GRADLE_TARGET_ARGS[@]}" \
    "${MAC_SIGNING_ARGS[@]}" \
    --console=plain \
    --stacktrace \
    --no-daemon \
    --build-cache \
    --parallel \
    "--max-workers=${POS_GRADLE_WORKERS:-4}" \
    ${POS_INCLUDE_ANDROID:+"-Ppos.includeAndroid=$POS_INCLUDE_ANDROID"} \
    "-Dorg.gradle.jvmargs=${POS_GRADLE_JVMARGS:--Xmx4096m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8}" \
    -Pkotlin.compiler.execution.strategy=in-process
) 2>&1 | tee "$PKG_LOG"

PACKAGE_PATH="$(find "$DIST_DIR" -type f -name "*.$EXT" -print 2>/dev/null | sort | head -n 1)"
[[ -n "$PACKAGE_PATH" && -f "$PACKAGE_PATH" ]] || fail "no .$EXT package was produced under $DIST_DIR"
COUNT="$(find "$DIST_DIR" -type f -name "*.$EXT" -print | wc -l | tr -d ' ')"
[[ "$COUNT" == "1" ]] || fail "expected one .$EXT package, found $COUNT under $DIST_DIR"
PACKAGE="$(basename "$PACKAGE_PATH")"
cp "$PACKAGE_PATH" "$OUT_DIR/$PACKAGE"
FINAL_PACKAGE="$OUT_DIR/$PACKAGE"
echo "package=$FINAL_PACKAGE" > "$DIAG/package-path.txt"

if [[ "$FORMAT" == "dmg" ]]; then
  hdiutil verify "$FINAL_PACKAGE" > "$DIAG/dmg-verify.txt" 2>&1
  MOUNT_POINT="$WORK_DIR/dmg-mount"
  mkdir -p "$MOUNT_POINT"
  hdiutil attach -nobrowse -readonly -mountpoint "$MOUNT_POINT" "$FINAL_PACKAGE" > "$DIAG/dmg-attach.txt" 2>&1
  APP_PATH=""
  for candidate in "$MOUNT_POINT"/*.app; do
    if [[ -d "$candidate" ]]; then APP_PATH="$candidate"; break; fi
  done
  [[ -n "$APP_PATH" && -d "$APP_PATH" ]] || fail "DMG does not contain an .app bundle."
  plutil -p "$APP_PATH/Contents/Info.plist" > "$DIAG/dmg-app-info-plist.txt" 2>&1
  DMG_BUNDLE_ID="$(plutil -extract CFBundleIdentifier raw -o - "$APP_PATH/Contents/Info.plist")"
  [[ "$DMG_BUNDLE_ID" == "com.ukkera.pos.local.desktop" ]] || fail "unexpected DMG bundle id: $DMG_BUNDLE_ID"
  file "$APP_PATH/Contents/MacOS/UkkeraPOS" > "$DIAG/dmg-executable-file.txt" 2>&1
  # Service mode: the LaunchAgent template must be bundled for DesktopMacServiceAgent.
  AGENT_FOUND=0
  for jar in "$APP_PATH"/Contents/app/*.jar; do
    LISTING="$(unzip -l "$jar" 2>/dev/null || true)"
    if grep -q 'com\.ukkera\.pos\.master\.plist\.template$' <<<"$LISTING"; then AGENT_FOUND=1; break; fi
  done
  [[ "$AGENT_FOUND" == "1" ]] || fail "DMG app does not bundle the Master LaunchAgent template."
  echo "launch_agent_template=bundled" > "$DIAG/dmg-service-agent.txt"
  if grep -q 'ukkera.mac.signing.designatedRequirementSha256' "$APP_PATH"/Contents/app/*.cfg 2>/dev/null; then
    echo "service_identity=configured" >> "$DIAG/dmg-service-agent.txt"
  else
    echo "service_identity=not-configured (service mode will refuse)" >> "$DIAG/dmg-service-agent.txt"
  fi
  lipo -info "$APP_PATH/Contents/MacOS/UkkeraPOS" > "$DIAG/dmg-executable-lipo.txt" 2>&1 || true
  if [[ "$ARCH" == "arm64" ]]; then EXPECTED_MACHO_ARCH=arm64; else EXPECTED_MACHO_ARCH=x86_64; fi
  lipo -info "$APP_PATH/Contents/MacOS/UkkeraPOS" 2>&1 | grep -q "$EXPECTED_MACHO_ARCH" || \
    fail "DMG executable architecture does not match $ARCH"
  if codesign -dv --verbose=4 "$APP_PATH" > "$DIAG/dmg-codesign.txt" 2>&1; then
    SIGNING_STATUS="signature-present-not-verified"
    echo "codesign_exit=0 (signed)" >> "$DIAG/dmg-codesign.txt"
  else
    echo "codesign_exit=$? (unsigned, expected)" >> "$DIAG/dmg-codesign.txt"
  fi
  if spctl --assess --type execute --verbose=4 "$APP_PATH" > "$DIAG/dmg-spctl.txt" 2>&1; then
    echo "spctl_exit=0 (accepted)" >> "$DIAG/dmg-spctl.txt"
  else
    echo "spctl_exit=$? (not accepted; see assessment details)" >> "$DIAG/dmg-spctl.txt"
  fi
  if [[ -n "${UKKERA_EXPECTED_TEAM_ID:-}" ]]; then
    if codesign --verify --deep --strict --verbose=2 "$APP_PATH" > "$DIAG/dmg-codesign-verify.txt" 2>&1; then
      SIGNING_STATUS="signed-verified"
      echo "verify_exit=0" >> "$DIAG/dmg-codesign-verify.txt"
    else
      mac_verify_status=$?
      SIGNING_STATUS="signature-invalid"
      echo "verify_exit=$mac_verify_status" >> "$DIAG/dmg-codesign-verify.txt"
      fail "Configured macOS signature verification failed."
    fi
    # Native identity: Apple anchor + Team ID trust and actual designated requirement (DATA only).
    "$APP_PATH/Contents/MacOS/UkkeraPOS" "--identity-probe=$DIAG/mac-identity-probe.txt" > "$DIAG/mac-identity-probe.log" 2>&1 \
      && echo "probe_exit=0" >> "$DIAG/mac-identity-probe.log" || echo "probe_exit=$?" >> "$DIAG/mac-identity-probe.log"
    sed -i '' -E 's/team=[A-Z0-9]{10}/team=[TEAM]/' "$DIAG/mac-identity-probe.txt" 2>/dev/null || true
    # In-app Client target (TRAINING_2, synthetic scope) and journal custody in the login Keychain.
    for probe in client-target client-journal; do
      "$APP_PATH/Contents/MacOS/UkkeraPOS" "--$probe-probe=$DIAG/mac-$probe-probe.txt" > "$DIAG/mac-$probe-probe.log" 2>&1 \
        && echo "probe_exit=0" >> "$DIAG/mac-$probe-probe.log" || echo "probe_exit=$?" >> "$DIAG/mac-$probe-probe.log"
    done
    # Exercise the same LaunchAgent install and setup-controller handshake as the Master UI.
    # Use a real copy out of the mounted DMG; never leave launchd pointing into a disk image.
    CONSOLE_APP_PATH="$WORK_DIR/master-console/UkkeraPOS.app"
    mkdir -p "$(dirname "$CONSOLE_APP_PATH")"
    ditto "$APP_PATH" "$CONSOLE_APP_PATH"
    codesign --verify --deep --strict "$CONSOLE_APP_PATH" > "$DIAG/mac-master-console-signature.txt" 2>&1
    if "$CONSOLE_APP_PATH/Contents/MacOS/UkkeraPOS" "--master-console-probe=$DIAG/mac-master-console-probe.txt" \
      > "$DIAG/mac-master-console-probe.log" 2>&1; then
      grep -q '^DATA platform=macos console=true nativeAgent=true$' "$DIAG/mac-master-console-probe.txt" || \
        fail "Master console probe did not confirm the native service/UI handshake."
    else
      for f in "$HOME/Library/Logs/com.ukkera.pos.master/"*; do
        [[ -f "$f" ]] && { echo "=== $(basename "$f") ==="; tail -n 80 "$f"; } >> "$DIAG/mac-master-service-agent.log" 2>&1 || true
      done
      fail "Native macOS Master console probe failed; see its fixed-phase diagnostic."
    fi
  fi
  if [[ "$SMOKE" == "1" ]]; then
    echo "Launching packaged macOS app with --smoke-exit ..."
    if "$PYTHON" - "$APP_PATH/Contents/MacOS/UkkeraPOS" "$DIAG/dmg-smoke.log" <<'PY'
import subprocess
import sys

executable, log_path = sys.argv[1], sys.argv[2]
try:
    with open(log_path, "w", encoding="utf-8") as log:
        result = subprocess.run(
            [executable, "--smoke-exit"],
            stdout=log,
            stderr=subprocess.STDOUT,
            timeout=60,
        )
    print(f"exit_code={result.returncode}")
    raise SystemExit(0 if result.returncode == 0 else 1)
except subprocess.TimeoutExpired:
    print("timeout=60s")
    raise SystemExit(124)
PY
    then
      SMOKE_STATUS="passed"
    else
      SMOKE_STATUS="failed"
      fail "packaged macOS app did not exit successfully for --smoke-exit."
    fi
  fi
  hdiutil detach "$MOUNT_POINT" > "$DIAG/dmg-detach.txt" 2>&1 || hdiutil detach "$MOUNT_POINT" -force > "$DIAG/dmg-detach.txt" 2>&1
  MOUNT_POINT=""
elif [[ "$FORMAT" == "deb" ]]; then
  [[ "$(uname -s)" == "Linux" ]] || fail "DEB verification requires Linux."
  APP_IMAGE_DIR="$POS_ROOT/apps/desktop/build/compose/binaries/main/app/UkkeraPOS"
  [[ -d "$APP_IMAGE_DIR" ]] || fail "Linux createDistributable did not produce $APP_IMAGE_DIR."
  TARBALL="UkkeraPOS-linux-$ARCH.tar.gz"
  tar -czf "$OUT_DIR/$TARBALL" -C "$(dirname "$APP_IMAGE_DIR")" "$(basename "$APP_IMAGE_DIR")"
  echo "tarball=$OUT_DIR/$TARBALL" >> "$DIAG/package-path.txt"
  dpkg-deb -I "$FINAL_PACKAGE" > "$DIAG/deb-info.txt" 2>&1
  dpkg-deb -c "$FINAL_PACKAGE" > "$DIAG/deb-contents.txt" 2>&1
  EXTRACT_DIR="$WORK_DIR/deb-extract"
  mkdir -p "$EXTRACT_DIR"
  dpkg-deb -x "$FINAL_PACKAGE" "$EXTRACT_DIR"
  ELF_PATH="$(find "$EXTRACT_DIR" -type f -name 'UkkeraPOS' -print -quit)"
  [[ -n "$ELF_PATH" && -x "$ELF_PATH" ]] || fail "DEB extraction did not contain executable UkkeraPOS binary."
  file "$ELF_PATH" > "$DIAG/deb-executable-file.txt" 2>&1
  LINUX_PROBE_TMP="$(mktemp -d /tmp/ukpos-XXXXXX)"
  chmod 0700 "$LINUX_PROBE_TMP"
  mkdir -p -m 0700 "$LINUX_PROBE_TMP/data" "$LINUX_PROBE_TMP/run"
  # Native Linux custody, client target, client journal, and Master console Unix-IPC probes.
  for probe in identity client-target client-journal; do
    if XDG_DATA_HOME="$LINUX_PROBE_TMP/data" XDG_RUNTIME_DIR="$LINUX_PROBE_TMP/run" \
      "$ELF_PATH" "--$probe-probe=$DIAG/linux-$probe-probe.txt" > "$DIAG/linux-$probe-probe.log" 2>&1; then
      echo "probe_exit=0" >> "$DIAG/linux-$probe-probe.log"
      grep -q '^DATA ' "$DIAG/linux-$probe-probe.txt" || fail "Linux $probe probe did not emit DATA."
    else
      rc=$?
      echo "probe_exit=$rc" >> "$DIAG/linux-$probe-probe.log"
      fail "Linux $probe probe failed ($rc); see diagnostics/linux-$probe-probe.txt."
    fi
  done
  # Run --master-console-probe in the real user session environment (matching macOS) so a
  # systemd --user managed service and the probe share the same XDG_RUNTIME_DIR / XDG_DATA_HOME.
  if "$ELF_PATH" "--master-console-probe=$DIAG/linux-master-console-probe.txt" > "$DIAG/linux-master-console-probe.log" 2>&1; then
    echo "probe_exit=0" >> "$DIAG/linux-master-console-probe.log"
    grep -q '^DATA platform=linux console=true nativeAgent=true$' "$DIAG/linux-master-console-probe.txt" || \
      fail "Linux Master console probe did not confirm native service/UI IPC handshake."
  else
    rc=$?
    echo "probe_exit=$rc" >> "$DIAG/linux-master-console-probe.log"
    echo "xdg_runtime_dir=${XDG_RUNTIME_DIR:-<unset>} xdg_data_home=${XDG_DATA_HOME:-<unset>}" >> "$DIAG/linux-master-console-probe.log"
    (systemctl --user show-environment 2>&1 || true) | head -n 20 >> "$DIAG/linux-master-console-probe.log"
    (journalctl --user -u ukkera-pos-master.service -n 40 --no-pager 2>&1 || true) >> "$DIAG/linux-master-console-probe.log"
    [[ -f "$HOME/.local/share/ukkera-pos/master-service.log" ]] && tail -n 40 "$HOME/.local/share/ukkera-pos/master-service.log" >> "$DIAG/linux-master-console-probe.log"
    fail "Linux Master console probe failed ($rc); see diagnostics/linux-master-console-probe.txt."
  fi
  if [[ "$SMOKE" == "1" ]]; then
    echo "Launching packaged Linux app with --smoke-exit ..."
    if XDG_DATA_HOME="$LINUX_PROBE_TMP/data" XDG_RUNTIME_DIR="$LINUX_PROBE_TMP/run" \
      "$PYTHON" - "$ELF_PATH" "$DIAG/deb-smoke.log" <<'PY'
import shutil
import subprocess
import sys

executable, log_path = sys.argv[1], sys.argv[2]
cmd = [executable, "--smoke-exit"]
if shutil.which("xvfb-run"):
    cmd = ["xvfb-run", "-a"] + cmd
try:
    with open(log_path, "w", encoding="utf-8") as log:
        result = subprocess.run(
            cmd,
            stdout=log,
            stderr=subprocess.STDOUT,
            timeout=60,
        )
    print(f"exit_code={result.returncode}")
    raise SystemExit(0 if result.returncode == 0 else 1)
except subprocess.TimeoutExpired:
    print("timeout=60s")
    raise SystemExit(124)
PY
    then
      SMOKE_STATUS="passed"
    else
      SMOKE_STATUS="failed"
      fail "packaged Linux app did not exit successfully for --smoke-exit."
    fi
  fi
else
  [[ "$(uname -s)" == MINGW* || "$(uname -s)" == MSYS* || "$(uname -s)" == CYGWIN* ]] || fail "MSI verification requires Windows."
  MSI_WIN="$(cygpath -w "$FINAL_PACKAGE")"
  MSI_PATH="$(cygpath -w "$FINAL_PACKAGE")" powershell.exe -NoProfile -NonInteractive -Command \
    '$sig = Get-AuthenticodeSignature -LiteralPath $env:MSI_PATH; "Status=" + $sig.Status; "StatusMessage=" + $sig.StatusMessage' \
    > "$DIAG/msi-signature.txt" 2>&1 || true
  EXTRACT_DIR="$WORK_DIR/msi-admin"
  mkdir -p "$EXTRACT_DIR"
  EXTRACT_WIN="$(cygpath -w "$EXTRACT_DIR")"
  MSI_LOG_WIN="$(cygpath -w "$DIAG/msi-admin-install.log")"
  if ! MSYS_NO_PATHCONV=1 msiexec.exe /a "$MSI_WIN" /qn TARGETDIR="$EXTRACT_WIN" /l*v "$MSI_LOG_WIN" > "$DIAG/msi-admin-stdout.txt" 2>&1; then
    echo "administrative MSI extraction failed; trying 7z fallback..." >> "$DIAG/msi-admin-stdout.txt"
    if ! 7z x -y -o"$EXTRACT_DIR" "$FINAL_PACKAGE" >> "$DIAG/msi-admin-stdout.txt" 2>&1; then
      fail "could not extract the MSI for verification; see diagnostics/msi-admin-stdout.txt"
    fi
  fi
  # Windows Installer writes its native verbose log as BOM-marked UTF-16.
  # Normalize this known text producer; the public sanitizer remains strict UTF-8
  # and still withholds malformed, NUL-bearing, oversized or unsupported files.
  "$PYTHON" - "$DIAG/msi-admin-install.log" <<'PYLOG'
from pathlib import Path
import sys

path = Path(sys.argv[1])
if path.is_file():
    data = path.read_bytes()
    if data.startswith((b"\xff\xfe", b"\xfe\xff")):
        text = data.decode("utf-16", errors="strict")
        if "\x00" in text:
            raise ValueError("invalid Windows Installer text log")
        path.write_text(text, encoding="utf-8", newline="\n")
PYLOG
  EXE_PATH="$(find "$EXTRACT_DIR" -type f -name 'UkkeraPOS.exe' -print -quit)"
  [[ -n "$EXE_PATH" && -f "$EXE_PATH" ]] || fail "MSI extraction did not contain UkkeraPOS.exe."
  file "$EXE_PATH" > "$DIAG/msi-executable-file.txt" 2>&1
  EXE_PATH="$(cygpath -w "$EXE_PATH")" powershell.exe -NoProfile -NonInteractive -Command \
    '$v=(Get-Item -LiteralPath $env:EXE_PATH).VersionInfo; "FileVersion=" + $v.FileVersion; "ProductVersion=" + $v.ProductVersion; "ProductName=" + $v.ProductName' \
    > "$DIAG/msi-executable-version.txt" 2>&1 || true
  if [[ "$SMOKE" == "1" ]]; then
    echo "Launching packaged Windows app with --smoke-exit ..."
    if "$PYTHON" - "$EXE_PATH" "$DIAG/msi-smoke.log" <<'PY'
import subprocess
import sys

executable, log_path = sys.argv[1], sys.argv[2]
try:
    with open(log_path, "w", encoding="utf-8") as log:
        result = subprocess.run(
            [executable, "--smoke-exit"],
            stdout=log,
            stderr=subprocess.STDOUT,
            timeout=60,
        )
    print(f"exit_code={result.returncode}")
    raise SystemExit(0 if result.returncode == 0 else 1)
except subprocess.TimeoutExpired:
    print("timeout=60s")
    raise SystemExit(124)
PY
    then
      SMOKE_STATUS="passed"
    else
      SMOKE_STATUS="failed"
      fail "packaged Windows app did not exit successfully for --smoke-exit."
    fi
  fi
fi

cat > "$DIAG/summary.txt" <<EOF
### Ukkera POS desktop $FORMAT package

- Host: $HOST_OS / $HOST_ARCH
- Java: $(java -version 2>&1 | head -n 1)
- Package: $PACKAGE
- Desktop smoke: $SMOKE_STATUS
- Signing: $SIGNING_STATUS
- Source revision: $SOURCE_REVISION
- Hashes: \`SHA256SUMS\`, metadata: \`manifest.json\`
EOF
BUILD_STATUS="success"
finalize_artifacts
echo "Artifacts ready in $OUT_DIR"
