#!/usr/bin/env bash
# Package a fresh iOS Simulator UkkeraPos.app bundle on Ubuntu 24.04 using DarwinKit
# (xtool + Swift Linux toolchain + rcodesign + Gradle-linked UkkeraPos.framework).
#
# Zero macOS runners required. Produces UkkeraPos.app and UkkeraPos-simulator.app.zip
# ready for Linux DarwinKit x86sim execution and ui-test-actions v5.9.0 live E2E.
set -euo pipefail
umask 077

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../../.." && pwd)"
POS_ROOT="${POS_ROOT:-$REPO_ROOT/apps/pos}"

FRAMEWORK_DIR="${FRAMEWORK_DIR:-$POS_ROOT/apps/ios/build/bin/iosSimulatorArm64/debugFramework/UkkeraPos.framework}"
IOS_SRC_DIR="${IOS_SRC_DIR:-$POS_ROOT/apps/ios}"
COMPOSE_RESOURCES_DIR="${COMPOSE_RESOURCES_DIR:-}"
ENTITLEMENTS_PLIST="${ENTITLEMENTS_PLIST:-$POS_ROOT/core/security/src/iosTest/resources/simulator-test.entitlements}"
OUT_DIR="${OUT_DIR:-$RUNNER_TEMP/ios-sim-app-out}"
WORK_DIR="${WORK_DIR:-$RUNNER_TEMP/ios-sim-host}"
BUNDLE_ID="${BUNDLE_ID:-com.ukkera.pos.local}"
APP_ID_PREFIX="${APP_ID_PREFIX:-TEAM123456.}"
IOS_MIN="${IOS_MIN:-15.0}"

usage() {
  cat <<'EOF'
usage: build-ios-sim-app.sh [options]

options:
  --framework-dir PATH         Path to Gradle-linked UkkeraPos.framework
  --ios-src-dir PATH           Path to apps/pos/apps/ios (default: <pos>/apps/ios)
  --compose-resources-dir PATH Optional path containing compose-resources/
  --entitlements PATH          Simulator entitlements plist (default: simulator-test.entitlements)
  --out-dir PATH               Output directory for UkkeraPos.app and UkkeraPos-simulator.app.zip
  --work-dir PATH              Disposable build staging directory
  --bundle-id ID               CFBundleIdentifier (default: com.ukkera.pos.local)
  --app-id-prefix PREFIX       UkkeraAppIdentifierPrefix (default: TEAM123456.)
  --ios-min VER                Minimum iOS deployment target (default: 15.0)
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --framework-dir) FRAMEWORK_DIR="$2"; shift 2 ;;
    --ios-src-dir) IOS_SRC_DIR="$2"; shift 2 ;;
    --compose-resources-dir) COMPOSE_RESOURCES_DIR="$2"; shift 2 ;;
    --entitlements) ENTITLEMENTS_PLIST="$2"; shift 2 ;;
    --out-dir) OUT_DIR="$2"; shift 2 ;;
    --work-dir) WORK_DIR="$2"; shift 2 ;;
    --bundle-id) BUNDLE_ID="$2"; shift 2 ;;
    --app-id-prefix) APP_ID_PREFIX="$2"; shift 2 ;;
    --ios-min) IOS_MIN="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "error: unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

fail() { echo "FATAL: $*" >&2; exit 1; }

[[ -d "$FRAMEWORK_DIR" ]] || fail "UkkeraPos.framework not found at $FRAMEWORK_DIR"
[[ -s "$FRAMEWORK_DIR/UkkeraPos" ]] || fail "UkkeraPos.framework binary missing at $FRAMEWORK_DIR/UkkeraPos"
[[ -f "$IOS_SRC_DIR/Info.plist" ]] || fail "Info.plist not found at $IOS_SRC_DIR/Info.plist"
[[ -f "$ENTITLEMENTS_PLIST" ]] || fail "Simulator entitlements plist not found at $ENTITLEMENTS_PLIST"

# Collect Swift host sources (supports both apps/pos/apps/ios/*.swift and apps/pos/apps/ios/iosApp/**/*.swift)
SWIFT_SOURCES=()
while IFS= read -r -d '' sf; do
  SWIFT_SOURCES+=("$sf")
done < <(find "$IOS_SRC_DIR" -maxdepth 3 -type f -name '*.swift' ! -path '*/build/*' ! -path '*/.build/*' -print0 | sort -z)
[[ "${#SWIFT_SOURCES[@]}" -gt 0 ]] || fail "No Swift host source files found under $IOS_SRC_DIR"

echo "Building iOS Simulator UkkeraPos.app on Linux:"
echo "  Framework:    $FRAMEWORK_DIR"
echo "  Swift files:  ${SWIFT_SOURCES[*]}"
echo "  Entitlements: $ENTITLEMENTS_PLIST"
echo "  Bundle ID:    $BUNDLE_ID (prefix: $APP_ID_PREFIX)"
echo "  iOS min:      $IOS_MIN"

rm -rf "$WORK_DIR" "$OUT_DIR"
mkdir -p "$WORK_DIR/Sources/UkkeraPosLauncher" "$WORK_DIR/Frameworks/UkkeraPos.xcframework/ios-arm64-simulator" "$OUT_DIR"

for sf in "${SWIFT_SOURCES[@]}"; do
  cp "$sf" "$WORK_DIR/Sources/UkkeraPosLauncher/$(basename "$sf")"
done

# Wrap the static Kotlin/Native UkkeraPos.framework into a valid Apple XCFramework
cp -a "$FRAMEWORK_DIR" "$WORK_DIR/Frameworks/UkkeraPos.xcframework/ios-arm64-simulator/UkkeraPos.framework"
cat > "$WORK_DIR/Frameworks/UkkeraPos.xcframework/Info.plist" <<'EOF'
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
    <key>AvailableLibraries</key>
    <array>
        <dict>
            <key>BinaryPath</key>
            <string>UkkeraPos.framework/UkkeraPos</string>
            <key>LibraryIdentifier</key>
            <string>ios-arm64-simulator</string>
            <key>LibraryPath</key>
            <string>UkkeraPos.framework</string>
            <key>SupportedArchitectures</key>
            <array>
                <string>arm64</string>
            </array>
            <key>SupportedPlatform</key>
            <string>ios</string>
            <key>SupportedPlatformVariant</key>
            <string>simulator</string>
        </dict>
    </array>
    <key>CFBundlePackageType</key>
    <string>XFWK</string>
    <key>XCFrameworkFormatVersion</key>
    <string>1.0</string>
</dict>
</plist>
EOF

# Resolve Info.plist placeholders cleanly with Python plistlib
python3 - "$IOS_SRC_DIR/Info.plist" "$WORK_DIR/Info.plist" "$BUNDLE_ID" "$APP_ID_PREFIX" "$IOS_MIN" <<'PY'
import plistlib
from pathlib import Path
import sys

src, dst, bundle_id, app_id_prefix, ios_min = sys.argv[1:6]
info = plistlib.loads(Path(src).read_bytes())

replacements = {
    "$(PRODUCT_BUNDLE_IDENTIFIER)": bundle_id,
    "$(EXECUTABLE_NAME)": "UkkeraPosLauncher",
    "$(PRODUCT_NAME)": "UkkeraPos",
    "$(AppIdentifierPrefix)": app_id_prefix,
}

def resolve(obj):
    if isinstance(obj, str):
        out = obj
        for k, v in replacements.items():
            out = out.replace(k, v)
        return out
    if isinstance(obj, list):
        return [resolve(x) for x in obj]
    if isinstance(obj, dict):
        return {k: resolve(v) for k, v in obj.items()}
    return obj

resolved = resolve(info)
resolved["CFBundleIdentifier"] = bundle_id
resolved["CFBundleName"] = "UkkeraPos"
resolved["CFBundleExecutable"] = "UkkeraPosLauncher"
resolved["UkkeraAppIdentifierPrefix"] = app_id_prefix
resolved["MinimumOSVersion"] = ios_min
resolved["DTPlatformName"] = "iphonesimulator"
resolved["DTSDKName"] = "iphonesimulator"
resolved["UIDeviceFamily"] = [1, 2]
resolved["CADisableMinimumFrameDurationOnPhone"] = True
resolved["UkkeraSimulatorQualificationE2E"] = True

raw_xml = plistlib.dumps(resolved, fmt=plistlib.FMT_XML)
assert b"$(" not in raw_xml, f"Unresolved Xcode placeholder remained in Info.plist:\n{raw_xml.decode()}"
assert resolved.get("NSLocalNetworkUsageDescription"), "Missing NSLocalNetworkUsageDescription"
assert "_p2pkit2._tcp" in (resolved.get("NSBonjourServices") or []), "Missing _p2pkit2._tcp in NSBonjourServices"
Path(dst).write_bytes(raw_xml)
print("Resolved Info.plist successfully.")
PY

# Create SwiftPM + xtool project manifest linking static UkkeraPos.framework + simulator entitlements
ENT_ABS="$(cd "$(dirname "$ENTITLEMENTS_PLIST")" && pwd)/$(basename "$ENTITLEMENTS_PLIST")"
IOS_MAJOR="${IOS_MIN%%.*}"
cat > "$WORK_DIR/xtool.yml" <<EOF
version: 1
bundleID: ${BUNDLE_ID}
product: UkkeraPosLauncher
infoPath: Info.plist
EOF

cat > "$WORK_DIR/Package.swift" <<EOF
// swift-tools-version: 5.10
import PackageDescription

let package = Package(
    name: "UkkeraPos",
    platforms: [
        .iOS(.v${IOS_MAJOR}),
    ],
    products: [
        .library(name: "UkkeraPosLauncher", targets: ["UkkeraPosLauncher"]),
    ],
    targets: [
        .binaryTarget(
            name: "UkkeraPos",
            path: "Frameworks/UkkeraPos.xcframework"
        ),
        .target(
            name: "UkkeraPosLauncher",
            dependencies: ["UkkeraPos"],
            path: "Sources/UkkeraPosLauncher",
            linkerSettings: [
                .linkedLibrary("c++"),
                .linkedLibrary("sqlite3"),
                .linkedLibrary("z"),
                .linkedLibrary("iconv"),
                .linkedFramework("UIKit"),
                .linkedFramework("Foundation"),
                .linkedFramework("SwiftUI"),
                .linkedFramework("Combine"),
                .linkedFramework("CoreGraphics"),
                .linkedFramework("Metal"),
                .linkedFramework("QuartzCore"),
                .linkedFramework("Security"),
                .linkedFramework("Network"),
                .linkedFramework("CryptoKit"),
                .linkedFramework("CoreText"),
                .linkedFramework("UniformTypeIdentifiers"),
                .linkedFramework("SystemConfiguration"),
                .linkedFramework("CFNetwork"),
                .linkedFramework("AVFoundation"),
                .linkedFramework("CoreMedia"),
                .linkedFramework("AudioToolbox"),
                .linkedFramework("Accelerate"),
                .unsafeFlags([
                    "-Xlinker", "-ObjC",
                    "-Xlinker", "-sectcreate",
                    "-Xlinker", "__TEXT",
                    "-Xlinker", "__entitlements",
                    "-Xlinker", "${ENT_ABS}",
                ]),
            ]
        ),
    ]
)
EOF

# Ensure Swift is on PATH if installed in standard runner location
if ! command -v swift >/dev/null 2>&1 && [[ -x /usr/share/swift/usr/bin/swift ]]; then
  export PATH="/usr/share/swift/usr/bin:$PATH"
fi

BUILT_APP=""
if command -v xtool >/dev/null 2>&1; then
  echo "Building UkkeraPosLauncher via xtool dev build --triple arm64-apple-ios-simulator ..."
  if (cd "$WORK_DIR" && TERM=dumb xtool dev build --triple arm64-apple-ios-simulator </dev/null); then
    BUILT_APP="$(find "$WORK_DIR/xtool" -maxdepth 3 -type d -name '*.app' | head -n 1 || true)"
  else
    echo "::warning::xtool dev build exited non-zero; attempting direct swiftc + ld64.lld fallback"
  fi
fi

APP_BUNDLE="$OUT_DIR/UkkeraPos.app"
if [[ -n "$BUILT_APP" && -d "$BUILT_APP" ]]; then
  echo "xtool produced app bundle: $BUILT_APP"
  cp -a "$BUILT_APP" "$APP_BUNDLE"
else
  # Direct swiftc + ld64.lld fallback targeting arm64-apple-ios${IOS_MIN}-simulator
  command -v swiftc >/dev/null 2>&1 || fail "Neither xtool build succeeded nor swiftc is available on PATH"
  SIM_SDK="${IPHONESIMULATOR_SDKROOT:-${SDKROOT:-}}"
  [[ -n "$SIM_SDK" && -d "$SIM_SDK" ]] || fail "IPHONESIMULATOR_SDKROOT / SDKROOT is required for direct swiftc fallback"
  echo "Compiling Swift host directly via swiftc against $SIM_SDK ..."
  mkdir -p "$APP_BUNDLE"
  XCODE_SWIFT_SIM_LIB=""
  if [[ -n "${XCODE_APP:-}" && -d "$XCODE_APP/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/lib/swift/iphonesimulator" ]]; then
    XCODE_SWIFT_SIM_LIB="$XCODE_APP/Contents/Developer/Toolchains/XcodeDefault.xctoolchain/usr/lib/swift/iphonesimulator"
  fi
  LD_ARGS=()
  if [[ -n "${LD64_LLD:-}" && -x "${LD64_LLD}" ]]; then
    LD_ARGS+=("-use-ld=${LD64_LLD}")
  elif command -v ld64.lld >/dev/null 2>&1; then
    LD_ARGS+=("-use-ld=lld")
  fi
  SWIFT_LIB_ARGS=()
  if [[ -n "$XCODE_SWIFT_SIM_LIB" ]]; then
    SWIFT_LIB_ARGS+=("-L" "$XCODE_SWIFT_SIM_LIB")
  fi
  swiftc \
    -target "arm64-apple-ios${IOS_MIN}-simulator" \
    -sdk "$SIM_SDK" \
    -parse-as-library \
    -module-name UkkeraPosLauncher \
    -F "$WORK_DIR/Frameworks/UkkeraPos.xcframework/ios-arm64-simulator" \
    -F "$SIM_SDK/System/Library/Frameworks" \
    -L "$SIM_SDK/usr/lib" \
    -L "$SIM_SDK/usr/lib/swift" \
    "${SWIFT_LIB_ARGS[@]}" \
    "${LD_ARGS[@]}" \
    -framework UkkeraPos \
    -framework UIKit -framework Foundation -framework SwiftUI -framework Combine \
    -framework CoreGraphics -framework Metal -framework QuartzCore -framework Security \
    -framework Network -framework CryptoKit -framework CoreText -framework UniformTypeIdentifiers \
    -framework SystemConfiguration -framework CFNetwork -framework AVFoundation \
    -framework CoreMedia -framework AudioToolbox -framework Accelerate \
    -lc++ -lsqlite3 -lz -liconv \
    -Xlinker -ObjC \
    -Xlinker -sectcreate -Xlinker __TEXT -Xlinker __entitlements -Xlinker "$ENT_ABS" \
    -Xlinker -rpath -Xlinker @executable_path/Frameworks \
    -o "$APP_BUNDLE/UkkeraPosLauncher" \
    "$WORK_DIR"/Sources/UkkeraPosLauncher/*.swift
  cp "$WORK_DIR/Info.plist" "$APP_BUNDLE/Info.plist"
fi

# Bundle loose iOS AppIcon PNGs from Assets.xcassets/AppIcon.appiconset into UkkeraPos.app/
# BEFORE Info.plist reconciliation and rcodesign sign so Linux x86sim (without actool/Assets.car)
# renders the branded Ukkera POS icon on SpringBoard (ukkera/kmp-apps#873).
APP_ICON_SET="$IOS_SRC_DIR/Assets.xcassets/AppIcon.appiconset"
if [[ -d "$APP_ICON_SET" ]]; then
  bundled_icons=0
  for icon_png in \
    "AppIcon60x60@2x.png" \
    "AppIcon60x60@3x.png" \
    "AppIcon76x76@2x.png" \
    "AppIcon83.5x83.5@2x.png"; do
    if [[ -f "$APP_ICON_SET/$icon_png" ]]; then
      cp -f "$APP_ICON_SET/$icon_png" "$APP_BUNDLE/$icon_png"
      bundled_icons=$((bundled_icons + 1))
    fi
  done
  [[ -s "$APP_BUNDLE/AppIcon60x60@3x.png" ]] || fail "AppIcon.appiconset exists at $APP_ICON_SET but AppIcon60x60@3x.png was not bundled into $APP_BUNDLE"
  echo "Bundled $bundled_icons loose iOS AppIcon PNG(s) into $APP_BUNDLE (AppIcon60x60@3x.png verified)."
fi

# Reconcile Info.plist inside UkkeraPos.app so CFBundleIdentifier, CFBundleExecutable,
# UkkeraAppIdentifierPrefix, CFBundleIcons, and local network keys are 100% consistent.
python3 - "$APP_BUNDLE" "$WORK_DIR/Info.plist" "$BUNDLE_ID" "$APP_ID_PREFIX" "$IOS_MIN" <<'PY'
import copy
import os
import plistlib
from pathlib import Path
import sys

app_dir = Path(sys.argv[1])
template_plist = Path(sys.argv[2])
bundle_id, app_id_prefix, ios_min = sys.argv[3:6]

target_plist = app_dir / "Info.plist"
template_data = plistlib.loads(template_plist.read_bytes())
merged = copy.deepcopy(template_data)
if target_plist.is_file():
    existing = plistlib.loads(target_plist.read_bytes())
    # Preserve executable name produced by xtool if present
    exe = existing.get("CFBundleExecutable")
    merged.update(existing)
    if exe:
        merged["CFBundleExecutable"] = exe

# Preserve CFBundleIcons and CFBundleIcons~ipad from template_plist so xtool never drops them
for icon_key in ("CFBundleIcons", "CFBundleIcons~ipad"):
    if icon_key in template_data:
        merged[icon_key] = copy.deepcopy(template_data[icon_key])

# When Assets.car is absent (Linux cross-build without actool) and loose AppIcon60x60@3x.png is
# bundled, strip CFBundleIconName from CFBundlePrimaryIcon while keeping CFBundleIconFiles and
# setting UIPrerenderedIcon = True so iOS SpringBoard / IconServices renders the loose PNG icon.
if not (app_dir / "Assets.car").is_file() and (app_dir / "AppIcon60x60@3x.png").is_file():
    default_icon_files = {
        "CFBundleIcons": ["AppIcon60x60"],
        "CFBundleIcons~ipad": ["AppIcon60x60", "AppIcon76x76", "AppIcon83.5x83.5"],
    }
    for icon_key, fallback_files in default_icon_files.items():
        icons_dict = merged.get(icon_key)
        if not isinstance(icons_dict, dict):
            if icon_key == "CFBundleIcons" or (app_dir / "AppIcon76x76@2x.png").is_file() or (app_dir / "AppIcon83.5x83.5@2x.png").is_file():
                icons_dict = {}
                merged[icon_key] = icons_dict
            else:
                continue
        primary = icons_dict.get("CFBundlePrimaryIcon")
        if not isinstance(primary, dict):
            primary = {}
            icons_dict["CFBundlePrimaryIcon"] = primary
        primary.pop("CFBundleIconName", None)
        if not primary.get("CFBundleIconFiles"):
            primary["CFBundleIconFiles"] = list(fallback_files)
        primary["UIPrerenderedIcon"] = True
    merged["UIPrerenderedIcon"] = True
    print(f"Reconciled loose bundle AppIcon keys (no Assets.car): CFBundleIcons={merged.get('CFBundleIcons')} CFBundleIcons~ipad={merged.get('CFBundleIcons~ipad')}")

# Enforce critical Ukkera POS keys
merged["CFBundleIdentifier"] = bundle_id
merged["UkkeraAppIdentifierPrefix"] = app_id_prefix
merged["MinimumOSVersion"] = ios_min
merged["CADisableMinimumFrameDurationOnPhone"] = True
# Stamp simulator-only qualification opt-in BEFORE rcodesign embeds simulator-test.entitlements
# so Keychain entitlements are never stripped by post-build Info.plist re-signing.
merged["UkkeraSimulatorQualificationE2E"] = True
merged.setdefault("NSLocalNetworkUsageDescription", "Ukkera POS connects to the approved local branch Master and paired POS devices on your local network.")
merged.setdefault("NSBonjourServices", ["_p2pkit2._tcp"])

exe_name = merged.get("CFBundleExecutable") or "UkkeraPosLauncher"
exe_path = app_dir / exe_name
if not exe_path.is_file():
    # Find the Mach-O executable in the bundle root
    candidates = [
        p for p in app_dir.iterdir()
        if p.is_file() and os.access(p, os.X_OK) and not p.name.endswith((".plist", ".png", ".car", ".nib"))
    ]
    assert candidates, f"No executable found in {app_dir}"
    exe_path = candidates[0]
    merged["CFBundleExecutable"] = exe_path.name

target_plist.write_bytes(plistlib.dumps(merged, fmt=plistlib.FMT_XML))
print(f"Final bundle Info.plist verified: CFBundleIdentifier={merged['CFBundleIdentifier']} CFBundleExecutable={merged['CFBundleExecutable']}")
PY

# Copy Compose Multiplatform resources into UkkeraPos.app/compose-resources preserving the exact
# `composeResources/<packageOfResClass>/values/*.cvr` layout expected by Compose iOS runtime!
RES_DEST="$APP_BUNDLE/compose-resources"
rm -rf "$RES_DEST"
mkdir -p "$RES_DEST"
copied_res=0

# 1) Prefer already-aggregated iOS simulator resources (contains composeResources/<pkg>/...)
for cand in \
  "${COMPOSE_RESOURCES_DIR:+$COMPOSE_RESOURCES_DIR/compose-resources}" \
  "$POS_ROOT/apps/ios/build/compose/ios/UkkeraPos/compose-resources" \
  "$POS_ROOT/apps/ios/build/generated/compose/resourceGenerator/aggregatedResources/iosSimulatorArm64" \
  "$POS_ROOT/apps/ios/build/compose/cocoapods/compose-resources"; do
  if [[ -n "$cand" && -d "$cand/composeResources" ]]; then
    echo "Copying aggregated Compose resources from $cand -> $RES_DEST"
    cp -a "$cand/." "$RES_DEST/"
    copied_res=1
    break
  fi
done

# 2) Also locate every compiled module composeResources/<pkg> or preparedResources/commonMain/composeResources
# and place :ui:app resources explicitly under composeResources/com.ukkera.pos.app.resources/
UI_RES_PKG_DIR="$RES_DEST/composeResources/com.ukkera.pos.app.resources"
if [[ -z "$(find "$RES_DEST" -path '*/com.ukkera.pos.app.resources/*' -name '*.cvr' -print -quit 2>/dev/null)" ]]; then
  for src_dir in \
    "$POS_ROOT/apps/ios/build/generated/compose/resourceGenerator/preparedResources/commonMain/composeResources" \
    "$POS_ROOT/ui/app/build/generated/compose/resourceGenerator/preparedResources/commonMain/composeResources" \
    "$POS_ROOT/ui/app/build/compose/ios/compose-resources/composeResources/com.ukkera.pos.app.resources"; do
    if [[ -d "$src_dir" && -n "$(find "$src_dir" -name '*.cvr' -print -quit 2>/dev/null)" ]]; then
      echo "Copying :ui:app Compose resources from $src_dir -> $UI_RES_PKG_DIR"
      mkdir -p "$UI_RES_PKG_DIR"
      cp -a "$src_dir/." "$UI_RES_PKG_DIR/"
      copied_res=1
      break
    fi
  done
fi

# 3) Copy :ui:design-system Compose resources (bundled Noto Sans Arabic TTF fonts, etc.)
# explicitly under composeResources/com.ukkera.pos.designsystem.resources/ so PosTheme never
# throws MissingResourceException on iOS when switching to Arabic (kira-manga/test#26).
DS_RES_PKG_DIR="$RES_DEST/composeResources/com.ukkera.pos.designsystem.resources"
if [[ -z "$(find "$RES_DEST" -path '*/com.ukkera.pos.designsystem.resources/*' -name '*.ttf' -print -quit 2>/dev/null)" ]]; then
  for ds_dir in \
    "$POS_ROOT/ui/design-system/build/generated/compose/resourceGenerator/preparedResources/commonMain/composeResources" \
    "$POS_ROOT/ui/design-system/build/compose/ios/compose-resources/composeResources/com.ukkera.pos.designsystem.resources"; do
    if [[ -d "$ds_dir" && -n "$(find "$ds_dir" -type f -print -quit 2>/dev/null)" ]]; then
      echo "Copying :ui:design-system Compose resources from $ds_dir -> $DS_RES_PKG_DIR"
      mkdir -p "$DS_RES_PKG_DIR"
      cp -a "$ds_dir/." "$DS_RES_PKG_DIR/"
      copied_res=1
      break
    fi
  done
fi

# 4) Copy any other aggregated module packages if present in apps/ios/build
while IFS= read -r -d '' agg_dir; do
  if [[ -d "$agg_dir/composeResources" ]]; then
    cp -an "$agg_dir/composeResources/." "$RES_DEST/composeResources/" 2>/dev/null || true
    copied_res=1
  fi
done < <(find "$POS_ROOT/apps/ios/build" -type d -name '*Resources*' -maxdepth 6 -print0 2>/dev/null || true)

echo "Bundled Compose resource layout under UkkeraPos.app/compose-resources:"
find "$RES_DEST" -maxdepth 4 -type f | sort | head -n 60
cvr_count="$(find "$RES_DEST/composeResources/com.ukkera.pos.app.resources" -name '*.cvr' 2>/dev/null | wc -l | tr -d ' ')"
font_count="$(find "$RES_DEST/composeResources/com.ukkera.pos.designsystem.resources" -name 'noto_sans_arabic_*.ttf' 2>/dev/null | wc -l | tr -d ' ')"
res_count="$(find "$RES_DEST" -type f | wc -l | tr -d ' ')"
echo "Bundled Compose resource files in UkkeraPos.app/compose-resources: $res_count (cvr_in_pkg=$cvr_count arabic_fonts=$font_count copied_res=$copied_res)"
[[ "$cvr_count" -gt 0 ]] || fail "Expected compiled *.cvr files under $RES_DEST/composeResources/com.ukkera.pos.app.resources"
[[ "$font_count" -ge 4 ]] || fail "Expected 4 bundled noto_sans_arabic_*.ttf fonts under $RES_DEST/composeResources/com.ukkera.pos.designsystem.resources (found $font_count)"

# Ad-hoc sign UkkeraPos.app with rcodesign (embedding simulator entitlements)
command -v rcodesign >/dev/null 2>&1 || fail "rcodesign is required to ad-hoc sign UkkeraPos.app"
echo "Ad-hoc signing $APP_BUNDLE with rcodesign ..."
if ! rcodesign sign --entitlements-xml-path "$ENT_ABS" "$APP_BUNDLE"; then
  echo "::warning::rcodesign --entitlements-xml-path failed; falling back to plain ad-hoc rcodesign sign"
  rcodesign sign "$APP_BUNDLE"
fi

# Verify final Mach-O header (arm64 + iOS Simulator platform 7)
EXE_NAME="$(python3 -c 'import plistlib,sys; print(plistlib.load(open(sys.argv[1],"rb"))["CFBundleExecutable"])' "$APP_BUNDLE/Info.plist")"
EXE_PATH="$APP_BUNDLE/$EXE_NAME"
[[ -s "$EXE_PATH" ]] || fail "Executable missing after packaging: $EXE_PATH"
file "$EXE_PATH" || true

python3 - "$EXE_PATH" <<'PY'
import struct
import sys
from pathlib import Path

data = Path(sys.argv[1]).read_bytes()
assert len(data) >= 32, "Binary too small"
magic, cputype, _, filetype, ncmds, _ = struct.unpack_from("<6I", data, 0)
assert magic == 0xFEEDFACF, f"Expected 64-bit little-endian Mach-O (0xFEEDFACF), got {hex(magic)}"
assert cputype == 0x0100000C, f"Expected arm64 cputype (0x0100000C), got {hex(cputype)}"
assert filetype == 2, f"Expected MH_EXECUTE (2), got {filetype}"
platforms = []
off = 32
for _ in range(ncmds):
    cmd, cmdsize = struct.unpack_from("<II", data, off)
    if cmd == 0x32:  # LC_BUILD_VERSION
        plat = struct.unpack_from("<I", data, off + 8)[0]
        platforms.append(plat)
    off += cmdsize
assert 7 in platforms, f"Expected LC_BUILD_VERSION platform=7 (IOSSIMULATOR), found {platforms}"
print(f"Mach-O verified: arm64 MH_EXECUTE platforms={platforms} ({len(data)} bytes)")
PY

READOBJ="$(command -v llvm-readobj-20 || command -v llvm-readobj || true)"
if [[ -n "$READOBJ" ]]; then
  "$READOBJ" --file-headers --macho-version-min "$EXE_PATH" | head -n 45 || true
fi

# Package UkkeraPos-simulator.app.zip
ZIP_OUT="$OUT_DIR/UkkeraPos-simulator.app.zip"
(
  cd "$OUT_DIR"
  zip -r -y -q "$ZIP_OUT" "UkkeraPos.app"
)
[[ -s "$ZIP_OUT" ]] || fail "Failed to create $ZIP_OUT"
ls -lh "$ZIP_OUT"
echo "Successfully built and packaged $ZIP_OUT"
