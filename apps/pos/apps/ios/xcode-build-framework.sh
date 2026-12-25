#!/usr/bin/env bash
# Xcode build phase: build/link the Kotlin/Native framework used by the Swift app.
#
# Xcode does not inherit a login shell. Resolve a JDK 21 explicitly, keep the
# framework task on the POS Gradle wrapper, and apply the shared build limits.
set -euo pipefail

if [[ -z "${SRCROOT:-}" ]]; then
  SRCROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
fi
POS_ROOT="$(cd "$SRCROOT/../.." && pwd)"

if [[ -z "${CONFIGURATION:-}" || -z "${SDK_NAME:-}" ]]; then
  echo "error: CONFIGURATION and SDK_NAME must be set. Run this script from an Xcode build phase." >&2
  exit 2
fi

if [[ ! -f "$POS_ROOT/gradlew" ]]; then
  echo "error: POS Gradle wrapper not found at $POS_ROOT/gradlew" >&2
  exit 2
fi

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

if [[ -z "$JAVA_HOME" || ! -x "$JAVA_HOME/bin/java" ]]; then
  echo "error: JDK 21 is required to build the UkkeraPos framework." >&2
  echo "       Install Temurin 21 (or set JAVA_HOME to a JDK 21 home) and rebuild." >&2
  exit 2
fi
export JAVA_HOME
export PATH="$JAVA_HOME/bin:$PATH"

if [[ -z "${GRADLE_OPTS:-}" ]]; then
  export GRADLE_OPTS="-Dorg.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=768m -Dfile.encoding=UTF-8"
fi

echo "Ukkera POS Xcode framework phase"
echo "  POS root:    $POS_ROOT"
echo "  Java:        $JAVA_HOME"
echo "  Xcode SDK:   $SDK_NAME"
echo "  Config:      $CONFIGURATION"
echo "  ARCHS:       ${ARCHS:-unset}"

# Linking the full local Master/Client Kotlin/Native framework (security, Room
# database, app-gateway, P2pKit RPC, Compose UI) exceeds 1536 MiB in-process;
# keep the default JVM heap bounded at 5120 MiB so 7 GiB macOS runners leave
# headroom for macOS + LLVM native memory without disk swap thrashing.
if [[ "$CONFIGURATION" == "Release" ]]; then
  DEFAULT_HEAP_MB="${POS_IOS_RELEASE_HEAP_MB:-5120}"
else
  DEFAULT_HEAP_MB="${POS_IOS_DEBUG_HEAP_MB:-5120}"
fi
[[ "$DEFAULT_HEAP_MB" =~ ^[0-9]+$ && "$DEFAULT_HEAP_MB" -ge 1536 && "$DEFAULT_HEAP_MB" -le 12288 ]] || {
  echo 'error: POS_IOS_DEBUG_HEAP_MB / POS_IOS_RELEASE_HEAP_MB must be between 1536 and 12288.' >&2; exit 2;
}
export GRADLE_OPTS="-Xmx${DEFAULT_HEAP_MB}m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8"
FRAMEWORK_JVM_ARGS=(
  "-Dorg.gradle.jvmargs=-Xmx${DEFAULT_HEAP_MB}m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8"
  "-Pkotlin.native.jvmArgs=-Xmx${DEFAULT_HEAP_MB}m"
)
WORKERS="${POS_GRADLE_WORKERS:-$(sysctl -n hw.ncpu 2>/dev/null || nproc 2>/dev/null || echo 4)}"
[[ "$WORKERS" =~ ^[0-9]+$ && "$WORKERS" -ge 1 ]] || {
  echo 'error: POS_GRADLE_WORKERS must be a positive integer.' >&2; exit 2;
}
GRADLE_ARGS=(
  :apps:ios:embedAndSignAppleFrameworkForXcode
  --build-cache
  --console=plain
  --stacktrace
  --no-daemon
  --max-workers="$WORKERS"
  -Pkotlin.compiler.execution.strategy=in-process
)
if [[ "$WORKERS" -gt 1 ]]; then
  GRADLE_ARGS+=(--parallel)
fi
GRADLE_ARGS+=("${FRAMEWORK_JVM_ARGS[@]}")
cd "$POS_ROOT"
exec /bin/bash ./gradlew "${GRADLE_ARGS[@]}"
