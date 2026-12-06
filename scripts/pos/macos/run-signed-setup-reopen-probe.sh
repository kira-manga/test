#!/usr/bin/env bash
# Disposable hosted-runner E3-027 (#247 / #446) genuine macOS Developer-ID-signed .app setup/reopen fixture.
set -euo pipefail

if [[ "${GITHUB_REPOSITORY:-}" != "kira-manga/test" || "${RUNNER_OS:-}" != "macOS" ]]; then
  echo "This fixture requires the explicitly authorized disposable macOS auxiliary runner." >&2
  exit 2
fi

OUT_DIR="${1:?output directory required}"
SIGNING_ID="${2:-com.ukkera.pos.local.desktop}"
mkdir -p "$OUT_DIR"
OUT_ABS="$(cd "$OUT_DIR" && pwd)"

CP_FILE="$OUT_ABS/probe-classpath.txt"
if [[ ! -f "$CP_FILE" ]]; then
  echo "Missing probe-classpath.txt in $OUT_ABS" >&2
  exit 2
fi
CLASSPATH="$(tr -d '\r\n' < "$CP_FILE")"
rm -f "$CP_FILE"

if [[ -z "${POS_MAC_SIGNING_IDENTITY:-}" || -z "${POS_MAC_KEYCHAIN:-}" ]]; then
  echo "Missing POS_MAC_SIGNING_IDENTITY / POS_MAC_KEYCHAIN" >&2
  exit 2
fi

WORK_TMP="$(mktemp -d "${RUNNER_TEMP:-/tmp}/ukkera-mac-e3-027-XXXXXX")"
cleanup() {
  rm -rf "$WORK_TMP"
}
trap cleanup EXIT

APP="$WORK_TMP/UkkeraPosNativeSetupFixture.app"
mkdir -p "$APP/Contents/MacOS"

cat > "$WORK_TMP/launcher.c" <<'EOF'
#include <dlfcn.h>
#include <stdio.h>
#include <stdlib.h>

typedef int (*JLI_Launch_t)(
    int argc, char **argv,
    int jargc, const char **jargv,
    int appclassc, const char **appclassv,
    const char *fullversion,
    const char *dotversion,
    const char *pname,
    const char *lname,
    int javaargs,
    int cpwildcard,
    int javaw,
    int ergo);

int main(int argc, char **argv) {
    const char *java_home = getenv("JAVA_HOME");
    if (!java_home || !*java_home) {
        fprintf(stderr, "JAVA_HOME is not set\n");
        return 2;
    }
    char jli_path[4096];
    snprintf(jli_path, sizeof(jli_path), "%s/lib/libjli.dylib", java_home);
    void *handle = dlopen(jli_path, RTLD_NOW | RTLD_GLOBAL);
    if (!handle) {
        fprintf(stderr, "dlopen(%s) failed: %s\n", jli_path, dlerror());
        return 3;
    }
    JLI_Launch_t launch = (JLI_Launch_t)dlsym(handle, "JLI_Launch");
    if (!launch) {
        fprintf(stderr, "dlsym(JLI_Launch) failed: %s\n", dlerror());
        return 4;
    }
    return launch(
        argc, argv,
        0, NULL,
        0, NULL,
        "21", "21",
        "UkkeraPosNativeSetupFixture",
        "UkkeraPosNativeSetupFixture",
        0, 0, 0, 0
    );
}
EOF

clang -O2 -Wall -Wextra -o "$APP/Contents/MacOS/UkkeraPosNativeSetupFixture" "$WORK_TMP/launcher.c" -ldl

cat > "$APP/Contents/Info.plist" <<EOF
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>CFBundleDevelopmentRegion</key><string>en</string>
  <key>CFBundleExecutable</key><string>UkkeraPosNativeSetupFixture</string>
  <key>CFBundleIdentifier</key><string>${SIGNING_ID}</string>
  <key>CFBundleInfoDictionaryVersion</key><string>6.0</string>
  <key>CFBundleName</key><string>UkkeraPosNativeSetupFixture</string>
  <key>CFBundlePackageType</key><string>APPL</string>
  <key>CFBundleShortVersionString</key><string>1.0.0</string>
  <key>CFBundleVersion</key><string>1</string>
</dict>
</plist>
EOF

CODESIGN_ARGS=(--force --sign "$POS_MAC_SIGNING_IDENTITY" --keychain "$POS_MAC_KEYCHAIN" --identifier "$SIGNING_ID" --timestamp=none)
if [[ -n "${MACOS_PROVISIONING_PROFILE_BASE64:-}" ]]; then
  printf '%s' "$MACOS_PROVISIONING_PROFILE_BASE64" | base64 --decode > "$APP/Contents/embedded.provisionprofile"
  security cms -D -i "$APP/Contents/embedded.provisionprofile" > "$WORK_TMP/profile.plist"
  /usr/libexec/PlistBuddy -x -c "Print :Entitlements" "$WORK_TMP/profile.plist" > "$WORK_TMP/entitlements.plist"
  CODESIGN_ARGS+=(--entitlements "$WORK_TMP/entitlements.plist")
  printf 'provisioning_profile_present=true\n' > "$OUT_ABS/macos-provisioning.txt"
else
  printf 'provisioning_profile_present=false\nnote=macOS Data Protection Keychain requires an Apple-signed macOS provisioning profile authorizing keychain-access-groups\n' > "$OUT_ABS/macos-provisioning.txt"
fi
codesign "${CODESIGN_ARGS[@]}" "$APP"
codesign --verify --strict --verbose=2 "$APP" > "$OUT_ABS/codesign-verify.txt" 2>&1
codesign -dv --verbose=4 "$APP" > "$OUT_ABS/codesign-info.txt" 2>&1

set +e
"$APP/Contents/MacOS/UkkeraPosNativeSetupFixture" \
  -Xmx512m \
  -XX:ActiveProcessorCount=2 \
  -cp "$CLASSPATH" \
  com.ukkera.pos.app.gateway.setup.desktopmasterv2.MacOriginalSetupReopenNativeProbe \
  "$OUT_ABS" \
  "$SIGNING_ID" \
  > "$OUT_ABS/child-stdout.txt" 2> "$OUT_ABS/child-stderr.txt"
EXIT_CODE=$?
set -e
printf '%s\n' "$EXIT_CODE" > "$OUT_ABS/child-exit.txt"

if [[ "$EXIT_CODE" -ne 0 ]]; then
  echo "Native macOS E3-027 setup/reopen fixture failed (exit=$EXIT_CODE)" >&2
  cat "$OUT_ABS/child-stderr.txt" >&2 || true
  exit "$EXIT_CODE"
fi
if ! grep -q '^status=PASS$' "$OUT_ABS/setup-reopen-result.txt"; then
  echo "Missing positive macOS E3-027 result" >&2
  exit 1
fi
