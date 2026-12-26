#!/usr/bin/env bash
# Ephemeral-keychain macOS Developer ID P12 signing helper for Ukkera POS.
#
# Imports a Developer ID Application PKCS#12 certificate from either
# POS_MAC_CERT_P12_PATH or POS_MAC_CERT_P12_BASE64 (unlocked with
# POS_MAC_CERT_P12_PASSWORD) into a private disposable keychain, extracts the
# Developer ID signing identity and 10-character Apple Team ID, runs either
# `codesign`, Gradle with Compose macOS signing properties, or a caller-supplied
# command with signing env vars exported, and unconditionally shreds the
# temporary keychain and any decoded P12 material on EXIT.
set -euo pipefail
umask 077

fail() {
  echo "error: $*" >&2
  exit 2
}

usage() {
  cat <<'EOF'
usage:
  sign-with-p12.sh --codesign <app-or-dmg-path> [--entitlements <plist>]
  sign-with-p12.sh --gradle <gradlew-path> [gradle-args...]
  sign-with-p12.sh -- <command> [args...]

required environment (strictly one P12 source plus password):
  POS_MAC_CERT_P12_PATH       Path to an existing PKCS#12 (.p12) file
  POS_MAC_CERT_P12_BASE64     Base64-encoded PKCS#12 (.p12) payload
  POS_MAC_CERT_P12_PASSWORD   Password for the PKCS#12 archive

optional environment:
  POS_MAC_SIGNING_IDENTITY    Exact Developer ID identity to select if multiple exist
  POS_MAC_SIGNING_PREFIX      Optional signing prefix passed to Compose macOS signing
  POS_MAC_DESIGNATED_REQUIREMENT_SHA256
                              Optional 64-hex designated requirement digest for
                              ukkera.mac.signing.designatedRequirementSha256

exported to child commands in `-- <command>` mode:
  POS_MAC_SIGNING_IDENTITY
  POS_MAC_KEYCHAIN
  UKKERA_EXPECTED_TEAM_ID
EOF
}

MODE=""
CODESIGN_TARGET=""
ENTITLEMENTS_PATH=""
GRADLEW_PATH=""
EXEC_ARGS=()

if [[ $# -eq 0 ]]; then
  usage >&2
  exit 2
fi

case "$1" in
  -h|--help)
    usage
    exit 0
    ;;
  --codesign)
    MODE="codesign"
    shift
    [[ $# -ge 1 ]] || fail "--codesign requires a target path."
    CODESIGN_TARGET="$1"
    shift
    while [[ $# -gt 0 ]]; do
      case "$1" in
        --entitlements)
          [[ $# -ge 2 ]] || fail "--entitlements requires a plist path."
          ENTITLEMENTS_PATH="$2"
          shift 2
          ;;
        *)
          fail "unknown --codesign option: $1"
          ;;
      esac
    done
    ;;
  --gradle)
    MODE="gradle"
    shift
    [[ $# -ge 1 ]] || fail "--gradle requires a gradlew path."
    GRADLEW_PATH="$1"
    shift
    if [[ $# -gt 0 ]]; then
      EXEC_ARGS=("$@")
    fi
    ;;
  --)
    MODE="exec"
    shift
    [[ $# -ge 1 ]] || fail "-- requires a command to execute."
    EXEC_ARGS=("$@")
    ;;
  *)
    fail "unknown mode: $1 (expected --codesign, --gradle, or --)"
    ;;
esac

[[ "$(uname -s)" == "Darwin" ]] || fail "sign-with-p12.sh requires macOS (Darwin), not $(uname -s)."

for required_tool in security codesign openssl mktemp; do
  command -v "$required_tool" >/dev/null 2>&1 || fail "required macOS tool not found: $required_tool"
done

HAS_PATH=0
HAS_B64=0
[[ -n "${POS_MAC_CERT_P12_PATH:-}" ]] && HAS_PATH=1
[[ -n "${POS_MAC_CERT_P12_BASE64:-}" ]] && HAS_B64=1

if [[ "$HAS_PATH" -eq 1 && "$HAS_B64" -eq 1 ]]; then
  fail "set either POS_MAC_CERT_P12_PATH or POS_MAC_CERT_P12_BASE64, not both."
fi
if [[ "$HAS_PATH" -eq 0 && "$HAS_B64" -eq 0 ]]; then
  fail "set POS_MAC_CERT_P12_PATH or POS_MAC_CERT_P12_BASE64."
fi
[[ -n "${POS_MAC_CERT_P12_PASSWORD:-}" ]] || fail "POS_MAC_CERT_P12_PASSWORD must be non-empty."

if [[ "$HAS_PATH" -eq 1 ]]; then
  [[ -f "$POS_MAC_CERT_P12_PATH" && -r "$POS_MAC_CERT_P12_PATH" ]] || fail "P12 file is not readable: $POS_MAC_CERT_P12_PATH"
fi

if [[ "$MODE" == "codesign" ]]; then
  [[ -e "$CODESIGN_TARGET" ]] || fail "codesign target does not exist: $CODESIGN_TARGET"
  if [[ -n "$ENTITLEMENTS_PATH" ]]; then
    [[ -f "$ENTITLEMENTS_PATH" && -r "$ENTITLEMENTS_PATH" ]] || fail "entitlements plist not readable: $ENTITLEMENTS_PATH"
  fi
fi

if [[ "$MODE" == "gradle" ]]; then
  [[ -f "$GRADLEW_PATH" ]] || fail "gradlew not found: $GRADLEW_PATH"
fi

WORK_DIR="$(mktemp -d "${TMPDIR:-/tmp}/ukkera-mac-p12-sign.XXXXXX")"
chmod 700 "$WORK_DIR"

KEYCHAIN_PATH="$WORK_DIR/ukkera-signing.keychain-db"
TEMP_P12_PATH=""
KEYCHAIN_CREATED=0
KEYCHAIN_LIST_MODIFIED=0
PREV_KEYCHAINS=()

shred_file() {
  local target="$1"
  if [[ -n "$target" && -f "$target" ]]; then
    local size
    size="$(wc -c < "$target" 2>/dev/null | tr -d ' ' || echo 0)"
    if [[ "$size" =~ ^[0-9]+$ && "$size" -gt 0 ]]; then
      dd if=/dev/zero of="$target" bs=1 count="$size" conv=notrunc >/dev/null 2>&1 || true
    fi
    rm -f "$target" >/dev/null 2>&1 || true
  fi
}

cleanup() {
  local status=$?
  set +e
  if [[ "$KEYCHAIN_LIST_MODIFIED" -eq 1 ]]; then
    if [[ "${#PREV_KEYCHAINS[@]}" -gt 0 ]]; then
      security list-keychains -d user -s "${PREV_KEYCHAINS[@]}" >/dev/null 2>&1 || true
    fi
  fi
  if [[ "$KEYCHAIN_CREATED" -eq 1 ]]; then
    security delete-keychain "$KEYCHAIN_PATH" >/dev/null 2>&1 || true
  fi
  shred_file "$TEMP_P12_PATH"
  shred_file "$KEYCHAIN_PATH"
  rm -rf "$WORK_DIR" >/dev/null 2>&1 || true
  unset KEYCHAIN_PASSWORD POS_MAC_CERT_P12_PASSWORD POS_MAC_CERT_P12_BASE64 || true
  exit "$status"
}
trap cleanup EXIT

while IFS= read -r line; do
  cleaned="$(printf '%s' "$line" | sed -e 's/^[[:space:]]*"//' -e 's/"[[:space:]]*$//')"
  if [[ -n "$cleaned" ]]; then
    PREV_KEYCHAINS+=("$cleaned")
  fi
done < <(security list-keychains -d user)

IMPORT_P12_PATH=""
if [[ "$HAS_B64" -eq 1 ]]; then
  TEMP_P12_PATH="$WORK_DIR/signing-cert.p12"
  if printf '%s' "$POS_MAC_CERT_P12_BASE64" | base64 -D > "$TEMP_P12_PATH" 2>/dev/null; then
    :
  elif printf '%s' "$POS_MAC_CERT_P12_BASE64" | base64 -d > "$TEMP_P12_PATH" 2>/dev/null; then
    :
  else
    fail "failed to decode POS_MAC_CERT_P12_BASE64."
  fi
  chmod 600 "$TEMP_P12_PATH"
  [[ -s "$TEMP_P12_PATH" ]] || fail "decoded P12 payload is empty."
  IMPORT_P12_PATH="$TEMP_P12_PATH"
else
  IMPORT_P12_PATH="$POS_MAC_CERT_P12_PATH"
fi

KEYCHAIN_PASSWORD="$(openssl rand -hex 24)"
security create-keychain -p "$KEYCHAIN_PASSWORD" "$KEYCHAIN_PATH"
KEYCHAIN_CREATED=1
chmod 600 "$KEYCHAIN_PATH"
security set-keychain-settings -lut 21600 "$KEYCHAIN_PATH"
security unlock-keychain -p "$KEYCHAIN_PASSWORD" "$KEYCHAIN_PATH"

if [[ "${#PREV_KEYCHAINS[@]}" -gt 0 ]]; then
  security list-keychains -d user -s "$KEYCHAIN_PATH" "${PREV_KEYCHAINS[@]}"
else
  security list-keychains -d user -s "$KEYCHAIN_PATH"
fi
KEYCHAIN_LIST_MODIFIED=1

security import "$IMPORT_P12_PATH" \
  -k "$KEYCHAIN_PATH" \
  -P "$POS_MAC_CERT_P12_PASSWORD" \
  -T /usr/bin/codesign \
  -T /usr/bin/security \
  -T /usr/bin/productbuild >/dev/null

security set-key-partition-list \
  -S apple-tool:,apple:,codesign: \
  -s \
  -k "$KEYCHAIN_PASSWORD" \
  "$KEYCHAIN_PATH" >/dev/null

# Immediately shred the decoded temporary P12 once imported into the ephemeral keychain.
if [[ -n "$TEMP_P12_PATH" ]]; then
  shred_file "$TEMP_P12_PATH"
  TEMP_P12_PATH=""
fi

IDENTITIES=()
while IFS= read -r identity_line; do
  if [[ "$identity_line" == *'"Developer ID Application:'* ]]; then
    identity_name="$(printf '%s' "$identity_line" | sed -n 's/.*"\(Developer ID Application:[^"]*\)".*/\1/p')"
    if [[ -n "$identity_name" ]]; then
      IDENTITIES+=("$identity_name")
    fi
  fi
done < <(security find-identity -v -p codesigning "$KEYCHAIN_PATH")

if [[ "${#IDENTITIES[@]}" -eq 0 ]]; then
  fail "no valid 'Developer ID Application' code-signing identity found in P12."
fi

SELECTED_IDENTITY=""
if [[ -n "${POS_MAC_SIGNING_IDENTITY:-}" ]]; then
  for candidate in "${IDENTITIES[@]}"; do
    if [[ "$candidate" == "$POS_MAC_SIGNING_IDENTITY" ]]; then
      SELECTED_IDENTITY="$candidate"
      break
    fi
  done
  [[ -n "$SELECTED_IDENTITY" ]] || fail "requested POS_MAC_SIGNING_IDENTITY was not found in the imported P12."
else
  if [[ "${#IDENTITIES[@]}" -gt 1 ]]; then
    fail "multiple Developer ID Application identities found in P12; set POS_MAC_SIGNING_IDENTITY explicitly."
  fi
  SELECTED_IDENTITY="${IDENTITIES[0]}"
fi

TEAM_ID="$(printf '%s' "$SELECTED_IDENTITY" | sed -n 's/.*(\([A-Z0-9]\{10\}\))$/\1/p')"
if [[ -z "$TEAM_ID" || ! "$TEAM_ID" =~ ^[A-Z0-9]{10}$ ]]; then
  fail "failed to extract valid 10-character Apple Team ID from identity: $SELECTED_IDENTITY"
fi

case "$MODE" in
  codesign)
    CODESIGN_CMD=(
      codesign
      --force
      --options runtime
      --timestamp
      --sign "$SELECTED_IDENTITY"
      --keychain "$KEYCHAIN_PATH"
    )
    if [[ -n "$ENTITLEMENTS_PATH" ]]; then
      CODESIGN_CMD+=(--entitlements "$ENTITLEMENTS_PATH")
    fi
    CODESIGN_CMD+=("$CODESIGN_TARGET")
    "${CODESIGN_CMD[@]}"
    codesign --verify --deep --strict --verbose=2 "$CODESIGN_TARGET"
    ;;
  gradle)
    GRADLE_CMD=(
      bash "$GRADLEW_PATH"
      -Pcompose.desktop.mac.sign=true
      "-Pcompose.desktop.mac.signing.identity=$SELECTED_IDENTITY"
      "-Pcompose.desktop.mac.signing.keychain=$KEYCHAIN_PATH"
      "-Pukkera.mac.signing.teamIdentifier=$TEAM_ID"
    )
    if [[ -n "${POS_MAC_SIGNING_PREFIX:-}" ]]; then
      GRADLE_CMD+=("-Pcompose.desktop.mac.signing.prefix=$POS_MAC_SIGNING_PREFIX")
    fi
    if [[ -n "${POS_MAC_DESIGNATED_REQUIREMENT_SHA256:-}" ]]; then
      GRADLE_CMD+=("-Pukkera.mac.signing.designatedRequirementSha256=$POS_MAC_DESIGNATED_REQUIREMENT_SHA256")
    fi
    if [[ "${#EXEC_ARGS[@]}" -gt 0 ]]; then
      GRADLE_CMD+=("${EXEC_ARGS[@]}")
    fi
    export POS_MAC_SIGNING_IDENTITY="$SELECTED_IDENTITY"
    export POS_MAC_KEYCHAIN="$KEYCHAIN_PATH"
    export UKKERA_EXPECTED_TEAM_ID="$TEAM_ID"
    "${GRADLE_CMD[@]}"
    ;;
  exec)
    export POS_MAC_SIGNING_IDENTITY="$SELECTED_IDENTITY"
    export POS_MAC_KEYCHAIN="$KEYCHAIN_PATH"
    export UKKERA_EXPECTED_TEAM_ID="$TEAM_ID"
    "${EXEC_ARGS[@]}"
    ;;
esac
