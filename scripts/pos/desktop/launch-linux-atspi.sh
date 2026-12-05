#!/usr/bin/env bash
# Reproducible local Linux supporting launch recipe for native AT-SPI accessibility
# tree qualification (#469, Linux supporting scope #98 / #294).
#
# Why this exists:
#   The stock jpackage Linux app image bundles a minimal JRE without `java.management`,
#   which `org.GNOME.Accessibility.AtkWrapper` (Java ATK Bridge) requires via
#   `java.lang.management.ManagementFactory`. This script launches the built desktop
#   distributable's application JARs on a full host JDK 21 with the Java ATK Bridge
#   enabled so AT-SPI tools (e.g., pyatspi / ui-test-actions) can inspect the live
#   native accessibility tree on an isolated Xvfb + D-Bus session.
#
# Distinction:
#   This is a Linux supporting qualification launcher only. It is NOT a production
#   Windows/macOS installer or owner-acceptance substitute.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"

APP_LIB_DIR="${UKKERA_POS_LINUX_APP_LIB:-$REPO_ROOT/apps/pos/apps/desktop/build/compose/binaries/main/app/UkkeraPOS/lib/app}"
JAVA_BIN="${UKKERA_POS_FULL_JDK_JAVA:-${JAVA_HOME:+$JAVA_HOME/bin/java}}"
JAVA_BIN="${JAVA_BIN:-$(command -v java || true)}"
ATK_JAR="${UKKERA_POS_ATK_JAR:-/usr/share/java/java-atk-wrapper.jar}"
ATK_LIB_DIR="${UKKERA_POS_ATK_LIB_DIR:-/usr/lib/x86_64-linux-gnu/jni}"
MAIN_CLASS="com.ukkera.pos.desktop.MainKt"

usage() {
  cat <<'EOF'
Usage: bash scripts/pos/desktop/launch-linux-atspi.sh [--check-only] [-- <app-args...>]

Environment overrides:
  UKKERA_POS_LINUX_APP_LIB   Path to built UkkeraPOS lib/app directory containing application JARs
  UKKERA_POS_FULL_JDK_JAVA   Path to full JDK 21 java binary (must include java.management)
  UKKERA_POS_ATK_JAR         Path to java-atk-wrapper.jar (default: /usr/share/java/java-atk-wrapper.jar)
  UKKERA_POS_ATK_LIB_DIR     Directory containing libatk-wrapper-jni.so (default: /usr/lib/x86_64-linux-gnu/jni)

Prerequisites:
  1. Build the Linux supporting distributable first:
       ./apps/pos/gradlew -p apps/pos :apps:desktop:createDistributable
  2. Install full JDK 21 and the Java ATK bridge (Debian/Ubuntu):
       openjdk-21-jdk libatk-wrapper-java libatk-wrapper-java-jni at-spi2-core dbus-x11 xvfb
  3. Run inside an isolated Xvfb + D-Bus session (for example):
       xvfb-run -a dbus-run-session -- bash scripts/pos/desktop/launch-linux-atspi.sh
EOF
}

CHECK_ONLY=0
APP_ARGS=()
while [[ $# -gt 0 ]]; do
  case "$1" in
    --check-only)
      CHECK_ONLY=1
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    --)
      shift
      APP_ARGS+=("$@")
      break
      ;;
    *)
      APP_ARGS+=("$1")
      shift
      ;;
  esac
done

fail() { echo "error: $*" >&2; exit 1; }

[[ -n "$JAVA_BIN" && -x "$JAVA_BIN" ]] || fail "full JDK 21 java executable not found (set JAVA_HOME or UKKERA_POS_FULL_JDK_JAVA)"
"$JAVA_BIN" --list-modules 2>/dev/null | grep -q '^java\.management@' \
  || fail "selected java ($JAVA_BIN) lacks java.management required by Java ATK Wrapper"
"$JAVA_BIN" --list-modules 2>/dev/null | grep -q '^java\.desktop@' \
  || fail "selected java ($JAVA_BIN) lacks java.desktop"
[[ -f "$ATK_JAR" ]] || fail "java-atk-wrapper.jar not found at $ATK_JAR (install libatk-wrapper-java or set UKKERA_POS_ATK_JAR)"
[[ -d "$ATK_LIB_DIR" ]] || fail "JNI directory for libatk-wrapper-jni.so not found at $ATK_LIB_DIR (install libatk-wrapper-java-jni or set UKKERA_POS_ATK_LIB_DIR)"

if [[ "$CHECK_ONLY" -eq 1 ]]; then
  echo "ok linux-atspi prerequisites: java=$JAVA_BIN (java.management+java.desktop), atk_jar=$ATK_JAR, atk_lib_dir=$ATK_LIB_DIR"
  exit 0
fi

[[ -d "$APP_LIB_DIR" ]] || fail "built desktop app library directory not found at $APP_LIB_DIR (run ./apps/pos/gradlew -p apps/pos :apps:desktop:createDistributable first)"

CLASSPATH="$ATK_JAR"
JAR_COUNT=0
while IFS= read -r -d '' jar; do
  CLASSPATH="$CLASSPATH:$jar"
  JAR_COUNT=$((JAR_COUNT + 1))
done < <(find "$APP_LIB_DIR" -maxdepth 1 -type f -name '*.jar' -print0 | sort -z)
[[ "$JAR_COUNT" -gt 0 ]] || fail "no application JARs found in $APP_LIB_DIR"

export ACCESSIBILITY_ENABLED=1
export GTK_MODULES="${GTK_MODULES:-gail:atk-bridge}"
export QT_ACCESSIBILITY=1

exec "$JAVA_BIN" \
  -Djpackage.app-version=0.1.0 \
  -Dcompose.application.resources.dir="$APP_LIB_DIR/resources" \
  -Dcompose.application.configure.swing.globals=true \
  -Dskiko.library.path="$APP_LIB_DIR" \
  -Djava.library.path="$ATK_LIB_DIR:${java_library_path:-}" \
  -Djavax.accessibility.assistive_technologies=org.GNOME.Accessibility.AtkWrapper \
  -Djavax.accessibility.screen_magnifier_present=false \
  -cp "$CLASSPATH" \
  "$MAIN_CLASS" \
  "${APP_ARGS[@]}"
