#!/usr/bin/env bash
# Cross-build and assemble UkkeraPOS.app for macOS (arm64 or x64) on Ubuntu Linux.
#
# Uses matching Temurin JDK 21 Linux + macOS jmods for cross-jlink and extracts the
# official OpenJDK jpackageapplauncher Mach-O binary. Signing and UDIF .dmg creation
# are performed by ios-linux/darwinkit's actions/package-macos@v1.1.11.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
POS_ROOT="${POS_ROOT:-$REPO_ROOT/apps/pos}"
ARCH="${1:?usage: build-macos-desktop-linux.sh arm64|x64 OUT_DIR}"
OUT_DIR="${2:?usage: build-macos-desktop-linux.sh arm64|x64 OUT_DIR}"

case "$ARCH" in
  arm64) TEMURIN_MAC_ARCH="aarch64" ;;
  x64) TEMURIN_MAC_ARCH="x64" ;;
  *) echo "error: arch must be arm64 or x64 (got '$ARCH')" >&2; exit 2 ;;
esac

mkdir -p "$OUT_DIR"
OUT_DIR="$(cd "$OUT_DIR" && pwd)"

# Resolve exact Temurin 21 release tag from Adoptium API (or cached dir).
JDK_CACHE_DIR="${POS_TEMURIN_CACHE_DIR:-$RUNNER_TEMP/temurin21-cache}"
mkdir -p "$JDK_CACHE_DIR"

LINUX_JDK_DIR="$JDK_CACHE_DIR/linux-x64"
MAC_JDK_DIR="$JDK_CACHE_DIR/mac-${TEMURIN_MAC_ARCH}"

if [[ ! -x "$LINUX_JDK_DIR/bin/jlink" || ! -d "$MAC_JDK_DIR/Contents/Home/jmods" ]]; then
  echo "Fetching matched Temurin JDK 21 Linux x64 and macOS ${TEMURIN_MAC_ARCH} builds..."
  REL_INFO="$(python3 - "$TEMURIN_MAC_ARCH" <<'PY'
import json, sys, urllib.request

mac_arch = sys.argv[1]
url = "https://api.adoptium.net/v3/assets/latest/21/hotspot?image_type=jdk&vendor=eclipse"
req = urllib.request.Request(url, headers={"User-Agent": "ukkera-pos-ci"})
with urllib.request.urlopen(req, timeout=30) as resp:
    assets = json.load(resp)

by_release = {}
for item in assets:
    rel = item.get("release_name")
    b = item.get("binary", {})
    os_name = b.get("os")
    arch = b.get("architecture")
    pkg = b.get("package", {})
    if os_name == "linux" and arch == "x64":
        by_release.setdefault(rel, {})["linux"] = (pkg["link"], pkg["checksum"])
    elif os_name == "mac" and arch == mac_arch:
        by_release.setdefault(rel, {})["mac"] = (pkg["link"], pkg["checksum"])

for rel, pair in sorted(by_release.items(), reverse=True):
    if "linux" in pair and "mac" in pair:
        print(rel)
        print(pair["linux"][0])
        print(pair["linux"][1])
        print(pair["mac"][0])
        print(pair["mac"][1])
        sys.exit(0)
sys.exit("Could not find matched Temurin 21 Linux x64 + macOS " + mac_arch + " release")
PY
  )"
  mapfile -t REL_LINES <<<"$REL_INFO"
  REL_TAG="${REL_LINES[0]}"
  LINUX_URL="${REL_LINES[1]}"
  LINUX_SHA="${REL_LINES[2]}"
  MAC_URL="${REL_LINES[3]}"
  MAC_SHA="${REL_LINES[4]}"
  echo "Matched Temurin 21 release: $REL_TAG"

  if [[ ! -x "$LINUX_JDK_DIR/bin/jlink" ]]; then
    tmp_lin="$(mktemp "$JDK_CACHE_DIR/linux-jdk.XXXXXX.tar.gz")"
    curl -fsSL --retry 3 "$LINUX_URL" -o "$tmp_lin"
    printf '%s  %s\n' "$LINUX_SHA" "$tmp_lin" | sha256sum -c -
    rm -rf "$LINUX_JDK_DIR"
    mkdir -p "$LINUX_JDK_DIR"
    tar -xzf "$tmp_lin" --strip-components=1 -C "$LINUX_JDK_DIR"
    rm -f "$tmp_lin"
  fi
  if [[ ! -d "$MAC_JDK_DIR/Contents/Home/jmods" ]]; then
    tmp_mac="$(mktemp "$JDK_CACHE_DIR/mac-jdk.XXXXXX.tar.gz")"
    curl -fsSL --retry 3 "$MAC_URL" -o "$tmp_mac"
    printf '%s  %s\n' "$MAC_SHA" "$tmp_mac" | sha256sum -c -
    rm -rf "$MAC_JDK_DIR"
    mkdir -p "$MAC_JDK_DIR"
    tar -xzf "$tmp_mac" --strip-components=1 -C "$MAC_JDK_DIR"
    rm -f "$tmp_mac"
  fi
fi

export JAVA_HOME="$LINUX_JDK_DIR"
export PATH="$JAVA_HOME/bin:$PATH"

CROSS_STAGE="$OUT_DIR/stage"
rm -rf "$CROSS_STAGE"

GRADLE_SIGN_PROPS=()
if [[ -n "${UKKERA_EXPECTED_TEAM_ID:-}" && -n "${POS_MAC_DESIGNATED_REQUIREMENT_SHA256:-}" ]]; then
  GRADLE_SIGN_PROPS+=(
    "-Pukkera.mac.signing.teamIdentifier=$UKKERA_EXPECTED_TEAM_ID"
    "-Pukkera.mac.signing.designatedRequirementSha256=$POS_MAC_DESIGNATED_REQUIREMENT_SHA256"
  )
fi

echo "Staging :apps:desktop jars and macOS ${ARCH} Skiko runtime via Gradle..."
(
  cd "$POS_ROOT"
  bash ./gradlew \
    -I "$SCRIPT_DIR/stage-macos-desktop-jars.init.gradle" \
    :apps:desktop:stageMacOsDesktopCrossContent \
    "-Pukkera.macos.cross.arch=$ARCH" \
    "-Pukkera.macos.cross.out=$CROSS_STAGE" \
    "${GRADLE_SIGN_PROPS[@]}" \
    --console=plain \
    --build-cache \
    --parallel \
    "--max-workers=${POS_GRADLE_WORKERS:-4}" \
    --no-daemon \
    -Dorg.gradle.vfs.watch=false \
    -Ppos.includeAndroid=false \
    "-Dorg.gradle.jvmargs=${POS_GRADLE_JVMARGS:--Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8}" \
    -Pkotlin.compiler.execution.strategy=in-process
)

echo "Assembling UkkeraPOS.app for macOS ${ARCH}..."
python3 "$SCRIPT_DIR/assemble-macos-desktop.py" \
  --content "$CROSS_STAGE/content" \
  --launch "$CROSS_STAGE/launch.json" \
  --linux-jdk "$LINUX_JDK_DIR" \
  --mac-jdk "$MAC_JDK_DIR" \
  --out "$OUT_DIR/image"

test -d "$OUT_DIR/image/UkkeraPOS.app"
test -x "$OUT_DIR/image/UkkeraPOS.app/Contents/MacOS/UkkeraPOS"
echo "Assembled macOS .app bundle at $OUT_DIR/image/UkkeraPOS.app"
