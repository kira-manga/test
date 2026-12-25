#!/usr/bin/env bash
# Pull the private GHCR Apple SDK package (default: ghcr.io/kira-bots/darwinkit-apple-sdk:xcode-26)
# onto an ubuntu-24.04 runner, verify SHA-256 digests when present, unpack Xcode.app with 0700
# permissions, and export XCODE_APP + DARWINKIT_INPUTS_DIR to GITHUB_ENV (and GITHUB_OUTPUT).
set -euo pipefail
umask 077

ORAS_VERSION="1.4.0"
ORAS_LINUX_AMD64_SHA256="d8e1dce2fd8ce996f1d901845b688eb0cf505a6082897606f053825bb47935d1"

IMAGE_REF="${1:-ghcr.io/kira-bots/darwinkit-apple-sdk:xcode-26}"
DEST_ROOT="${2:-/mnt/darwinkit}"
KEEP_SYSTEM_RESOURCES="${KEEP_SYSTEM_RESOURCES:-true}"
UNPACK_XCODE="${UNPACK_XCODE:-true}"
SDK_SOURCE="${SDK_SOURCE:-ghcr}"

if [[ ! -d "$DEST_ROOT" ]]; then
  sudo install -d -m 700 -o "$(id -u)" -g "$(id -g)" "$DEST_ROOT"
fi
chmod 700 "$DEST_ROOT"

TOOLS_DIR="$DEST_ROOT/tools"
INPUTS_DIR="$DEST_ROOT/inputs"
XCODE_APP="$DEST_ROOT/Xcode.app"
mkdir -m 700 -p "$TOOLS_DIR" "$INPUTS_DIR" "$XCODE_APP"

ORAS_BIN="$(command -v oras || true)"
if [[ -z "$ORAS_BIN" ]]; then
  ORAS_BIN="$TOOLS_DIR/oras"
  if [[ ! -x "$ORAS_BIN" ]]; then
    ORAS_TGZ="$TOOLS_DIR/oras_${ORAS_VERSION}_linux_amd64.tar.gz"
    curl -fsSL --retry 3 \
      "https://github.com/oras-project/oras/releases/download/v${ORAS_VERSION}/oras_${ORAS_VERSION}_linux_amd64.tar.gz" \
      -o "$ORAS_TGZ"
    echo "${ORAS_LINUX_AMD64_SHA256}  ${ORAS_TGZ}" | sha256sum -c - >/dev/null
    tar -xzf "$ORAS_TGZ" -C "$TOOLS_DIR" oras
    rm -f "$ORAS_TGZ"
    chmod 700 "$ORAS_BIN"
  fi
fi

rm -rf "$INPUTS_DIR"
mkdir -m 700 -p "$INPUTS_DIR"

if [[ "$SDK_SOURCE" == "url" ]]; then
  if [[ "$UNPACK_XCODE" == "true" ]]; then
    [[ -n "${XCODE_SDK_URL:-}" ]] || { echo "FATAL: XCODE_SDK_URL is required for SDK_SOURCE=url" >&2; exit 1; }
    curl -fsSL --retry 3 "$XCODE_SDK_URL" -o "$INPUTS_DIR/xcode-sdk-input.tar.zst"
  fi
  if [[ "$KEEP_SYSTEM_RESOURCES" == "true" && -n "${XCODE_SYS_RES_URL:-}" ]]; then
    curl -fsSL --retry 3 "$XCODE_SYS_RES_URL" -o "$INPUTS_DIR/XcodeSystemResources.pkg"
  fi
else
  AUTH_TOKEN="${GHCR_TOKEN:-${DARWINKIT_GHCR_TOKEN:-${GITHUB_TOKEN:-}}}"
  if [[ -z "$AUTH_TOKEN" ]]; then
    echo "FATAL: DARWINKIT_GHCR_TOKEN / GHCR_TOKEN is required to pull private package $IMAGE_REF" >&2
    exit 1
  fi
  AUTH_USER="${GITHUB_ACTOR:-x-access-token}"
  REG_CFG="$DEST_ROOT/oras-reg.json"
  trap 'rm -f "$REG_CFG"; "$ORAS_BIN" logout ghcr.io >/dev/null 2>&1 || true' EXIT
  printf '%s\n' "$AUTH_TOKEN" | "$ORAS_BIN" login --registry-config "$REG_CFG" ghcr.io -u "$AUTH_USER" --password-stdin >/dev/null
  "$ORAS_BIN" pull --registry-config "$REG_CFG" --no-tty "$IMAGE_REF" -o "$INPUTS_DIR" >/dev/null
  rm -f "$REG_CFG"

  if [[ "$SDK_SOURCE" == "ghcr-age" ]]; then
    [[ -n "${AGE_IDENTITY:-}" ]] || { echo "FATAL: AGE_IDENTITY required for ghcr-age" >&2; exit 1; }
    id_file="$DEST_ROOT/age.key"
    printf '%s\n' "$AGE_IDENTITY" > "$id_file"
    chmod 600 "$id_file"
    age_file="$(find "$INPUTS_DIR" -maxdepth 2 -type f -name '*.age' | head -n 1)"
    [[ -n "$age_file" ]] || { echo "FATAL: No .age file found in $IMAGE_REF" >&2; rm -f "$id_file"; exit 1; }
    dec_out="$INPUTS_DIR/decrypted.bin"
    age --decrypt --identity "$id_file" --output "$dec_out" "$age_file"
    rm -f "$id_file" "$age_file"
    if file "$dec_out" | grep -qi 'zip archive'; then
      unzip -q "$dec_out" -d "$INPUTS_DIR"
      rm -f "$dec_out"
    else
      mv "$dec_out" "$INPUTS_DIR/xcode-sdk-input.tar.zst"
    fi
  fi
fi

(
  cd "$INPUTS_DIR"
  if [[ -f sdk.sha256 ]]; then
    sha256sum -c sdk.sha256
  fi
  if [[ -f package.sha256 ]]; then
    sha256sum -c package.sha256
  fi
)

RESOLVED_XCODE_APP=""
if [[ "$UNPACK_XCODE" == "true" ]]; then
  rm -rf "$XCODE_APP"
  mkdir -m 700 -p "$XCODE_APP"
  archive=""
  if [[ -f "$INPUTS_DIR/xcode-sdk-input.tar.zst" ]]; then
    archive="$INPUTS_DIR/xcode-sdk-input.tar.zst"
  else
    archive="$(find "$INPUTS_DIR" -maxdepth 2 -type f \( -name '*.tar.zst' -o -name '*.tar.gz' -o -name '*.tar.xz' \) | head -n 1)"
  fi
  [[ -n "$archive" ]] || { echo "FATAL: No SDK archive found in $INPUTS_DIR" >&2; ls -la "$INPUTS_DIR" >&2; exit 1; }
  case "$archive" in
    *.tar.zst) tar --warning=no-unknown-keyword --zstd -xf "$archive" -C "$XCODE_APP" ;;
    *.tar.gz)  tar --warning=no-unknown-keyword -xzf "$archive" -C "$XCODE_APP" ;;
    *.tar.xz)  tar --warning=no-unknown-keyword -xJf "$archive" -C "$XCODE_APP" ;;
  esac
  rm -f "$archive"
  dev_dir="$(find "$XCODE_APP" -maxdepth 4 -type d -path '*/Contents/Developer' | head -n 1)"
  [[ -n "$dev_dir" ]] || { echo "FATAL: Could not locate Contents/Developer in unpacked Xcode SDK" >&2; exit 1; }
  RESOLVED_XCODE_APP="$(cd "$dev_dir/../.." && pwd)"
else
  rm -f "$INPUTS_DIR"/*.tar.zst "$INPUTS_DIR"/*.tar.gz "$INPUTS_DIR"/*.tar.xz 2>/dev/null || true
fi

if [[ "$KEEP_SYSTEM_RESOURCES" != "true" ]]; then
  rm -f "$INPUTS_DIR/XcodeSystemResources.pkg"
fi

if [[ -n "${GITHUB_ENV:-}" ]]; then
  {
    [[ -n "$RESOLVED_XCODE_APP" ]] && echo "XCODE_APP=$RESOLVED_XCODE_APP"
    echo "DARWINKIT_INPUTS_DIR=$INPUTS_DIR"
  } >> "$GITHUB_ENV"
fi

if [[ "${WRITE_GITHUB_OUTPUT:-false}" == "true" && -n "${GITHUB_OUTPUT:-}" ]]; then
  {
    [[ -n "$RESOLVED_XCODE_APP" ]] && echo "xcode_app=$RESOLVED_XCODE_APP"
    echo "inputs_dir=$INPUTS_DIR"
  } >> "$GITHUB_OUTPUT"
fi

if [[ -f "$INPUTS_DIR/manifest.json" ]]; then
  cat "$INPUTS_DIR/manifest.json"
fi
