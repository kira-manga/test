#!/usr/bin/env bash
# Cross-build and assemble UkkeraPOS.app for macOS (arm64 or x64) on Ubuntu Linux.
#
# Uses matching Temurin JDK 21 Linux + macOS jmods for cross-jlink and extracts the
# official OpenJDK jpackageapplauncher Mach-O binary. Signing and UDIF .dmg creation
# are performed by ios-linux/darwinkit's actions/package-macos@v1.2.5.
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
  echo "Fetching matched Temurin JDK 21 Linux x64 and macOS ${TEMURIN_MAC_ARCH} builds from GitHub Releases..."
  REL_INFO="$(python3 - "$TEMURIN_MAC_ARCH" <<'PY'
import json, os, re, subprocess, sys

mac_arch = sys.argv[1]
api_url = "https://api.github.com/repos/adoptium/temurin21-binaries/releases/latest"
headers = ["-H", "Accept: application/vnd.github+json", "-H", "User-Agent: ukkera-pos-ci"]
tok = os.environ.get("GH_TOKEN") or os.environ.get("GITHUB_TOKEN") or ""
if tok:
    headers += ["-H", f"Authorization: Bearer {tok}"]

def fetch_text(url: str) -> str:
    return subprocess.check_output(["curl", "-fsSL", "--retry", "3", *headers, url], text=True)

try:
    rel = json.loads(fetch_text(api_url))
    tag = rel["tag_name"]
    by_name = {a["name"]: a["browser_download_url"] for a in rel.get("assets", [])}
    lin_pat = re.compile(r"^OpenJDK21U-jdk_x64_linux_hotspot_.*\.tar\.gz$")
    mac_pat = re.compile(rf"^OpenJDK21U-jdk_{re.escape(mac_arch)}_mac_hotspot_.*\.tar\.gz$")
    lin_name = next(n for n in sorted(by_name) if lin_pat.match(n))
    mac_name = next(n for n in sorted(by_name) if mac_pat.match(n))
    lin_url = by_name[lin_name]
    mac_url = by_name[mac_name]
    lin_sha = fetch_text(by_name[lin_name + ".sha256.txt"]).strip().split()[0]
    mac_sha = fetch_text(by_name[mac_name + ".sha256.txt"]).strip().split()[0]
except Exception as exc:
    # Deterministic pinned fallback to Adoptium jdk-21.0.13.1+2 official GitHub release
    print(f"WARN: GitHub Releases latest lookup failed ({exc}); using pinned jdk-21.0.13.1+2", file=sys.stderr)
    tag = "jdk-21.0.13.1+2"
    base = "https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2"
    lin_name = "OpenJDK21U-jdk_x64_linux_hotspot_21.0.13.1_2.tar.gz"
    mac_name = f"OpenJDK21U-jdk_{mac_arch}_mac_hotspot_21.0.13.1_2.tar.gz"
    lin_url = f"{base}/{lin_name}"
    mac_url = f"{base}/{mac_name}"
    lin_sha = subprocess.check_output(["curl", "-fsSL", "--retry", "3", f"{lin_url}.sha256.txt"], text=True).strip().split()[0]
    mac_sha = subprocess.check_output(["curl", "-fsSL", "--retry", "3", f"{mac_url}.sha256.txt"], text=True).strip().split()[0]

print(tag)
print(lin_url)
print(lin_sha)
print(mac_url)
print(mac_sha)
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

P2PKIT_NATIVE_ARGS=()
if [[ "$ARCH" == "arm64" && -n "${UKKERA_EXPECTED_TEAM_ID:-}" ]]; then
  P2PKIT_TAG="samples-v0.9.2"
  P2PKIT_DMG_NAME="P2pKit-samples-macos-arm64-be43395471a7.dmg"
  P2PKIT_CACHE="$JDK_CACHE_DIR/p2pkit-0.9.2-macos-arm64"
  P2PKIT_DYLIB="$P2PKIT_CACHE/libp2pkit_lan_socket.dylib"
  if [[ ! -s "$P2PKIT_DYLIB" ]]; then
    echo "Fetching official P2pKit 0.9.2 macOS ARM64 MacLanBinding dylib from ${P2PKIT_TAG}..."
    mkdir -p "$P2PKIT_CACHE"
    tmp_p2p="$(mktemp -d "$P2PKIT_CACHE/extract.XXXXXX")"
    trap 'rm -rf "$tmp_p2p"' EXIT
    BASE_URL="https://github.com/p2pKit/P2pKit/releases/download/${P2PKIT_TAG}"
    curl -fsSL --retry 3 "${BASE_URL}/SHA256SUMS" -o "$tmp_p2p/SHA256SUMS"
    curl -fsSL --retry 3 "${BASE_URL}/${P2PKIT_DMG_NAME}" -o "$tmp_p2p/${P2PKIT_DMG_NAME}"
    expected_sha="$(awk -v f="$P2PKIT_DMG_NAME" '$2 == f || $2 == ("*" f) { print $1; exit }' "$tmp_p2p/SHA256SUMS")"
    [[ -n "$expected_sha" ]] || { echo "error: ${P2PKIT_DMG_NAME} missing from ${P2PKIT_TAG} SHA256SUMS" >&2; exit 1; }
    printf '%s  %s\n' "$expected_sha" "$tmp_p2p/${P2PKIT_DMG_NAME}" | sha256sum -c -
    mkdir -p "$tmp_p2p/dmg"
    # 7z exits 2 when skipping the standard macOS DMG /Applications symlink; strict presence & Mach-O checks follow below.
    7z x -y -x'!*Applications' -o"$tmp_p2p/dmg" "$tmp_p2p/${P2PKIT_DMG_NAME}" >/dev/null || true
    # Handle both direct HFS+ extraction and nested .hfs partition images inside UDIF DMGs.
    found_dylib="$(find "$tmp_p2p/dmg" -type f -name 'libp2pkit_lan_socket.dylib' | head -n 1 || true)"
    if [[ -z "$found_dylib" ]]; then
      while IFS= read -r -d '' part; do
        rm -rf "$tmp_p2p/part"
        mkdir -p "$tmp_p2p/part"
        7z x -y -o"$tmp_p2p/part" "$part" >/dev/null || true
        found_dylib="$(find "$tmp_p2p/part" -type f -name 'libp2pkit_lan_socket.dylib' | head -n 1 || true)"
        [[ -n "$found_dylib" ]] && break
      done < <(find "$tmp_p2p/dmg" -type f \( -name '*.hfs' -o -name '*.hfsx' -o -name '*.img' \) -print0)
    fi
    [[ -n "$found_dylib" && -s "$found_dylib" ]] || { echo "error: libp2pkit_lan_socket.dylib not found inside ${P2PKIT_DMG_NAME}" >&2; exit 1; }
    cp "$found_dylib" "$P2PKIT_DYLIB"
    chmod 0755 "$P2PKIT_DYLIB"
    rm -rf "$tmp_p2p"
    trap - EXIT
  fi
  echo "Bundling P2pKit 0.9.2 MacLanBinding dylib ($P2PKIT_DYLIB) with policy=developer-id-v1..."
  P2PKIT_NATIVE_ARGS=(
    --p2pkit-mac-dylib "$P2PKIT_DYLIB"
    --p2pkit-mac-policy "developer-id-v1"
    --p2pkit-mac-team-id "$UKKERA_EXPECTED_TEAM_ID"
  )
fi

echo "Assembling UkkeraPOS.app for macOS ${ARCH}..."
python3 "$SCRIPT_DIR/assemble-macos-desktop.py" \
  --content "$CROSS_STAGE/content" \
  --launch "$CROSS_STAGE/launch.json" \
  --linux-jdk "$LINUX_JDK_DIR" \
  --mac-jdk "$MAC_JDK_DIR" \
  --out "$OUT_DIR/image" \
  "${P2PKIT_NATIVE_ARGS[@]}"

test -d "$OUT_DIR/image/UkkeraPOS.app"
test -x "$OUT_DIR/image/UkkeraPOS.app/Contents/MacOS/UkkeraPOS"
echo "Assembled macOS .app bundle at $OUT_DIR/image/UkkeraPOS.app"
