#!/usr/bin/env bash
# Lightweight validation for the POS native packaging configuration.
# This does not build the app; it catches script/YAML/project syntax mistakes
# before a macOS or Windows runner is spent.
#
# Usage:
#   bash scripts/pos/validate-config.sh
#     Validates local source-tree packaging checks. If .github/workflows/*.yml
#     exists in this checkout it validates them too; otherwise it explicitly
#     reports that auxiliary workflow checks were NOT executed.
#   bash scripts/pos/validate-config.sh --workflows-dir <path>
#     Jointly validates local source-tree checks AND mandatory auxiliary
#     workflows under <path>/.github/workflows/*.yml (or <path>/*.yml if
#     <path> is already the workflows directory).
#   bash scripts/pos/validate-config.sh --require-workflows
#     Requires workflow YAML files to be present and validated; fails if none exist.
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
cd "$REPO_ROOT"

fail() { echo "error: $*" >&2; exit 1; }

WORKFLOWS_DIR=""
REQUIRE_WORKFLOWS=0
while [[ $# -gt 0 ]]; do
  case "$1" in
    --workflows-dir)
      [[ $# -ge 2 ]] || fail "--workflows-dir requires a path argument"
      WORKFLOWS_DIR="$2"
      REQUIRE_WORKFLOWS=1
      shift 2
      ;;
    --require-workflows)
      REQUIRE_WORKFLOWS=1
      shift
      ;;
    -h|--help)
      sed -n '2,18p' "${BASH_SOURCE[0]}"
      exit 0
      ;;
    *)
      fail "unknown argument: $1"
      ;;
  esac
done

echo "== shell syntax =="
while IFS= read -r -d '' script; do
  bash -n "$script"
  echo "ok shell: $script"
done < <(find scripts/pos apps/pos/apps/ios -type f -name '*.sh' -print0)

[[ -f apps/pos/apps/ios/xcode-build-framework.sh ]] || fail "iOS framework build phase is missing"

echo "== python syntax =="
while IFS= read -r -d '' script; do
  PYTHONDONTWRITEBYTECODE=1 python3 -m py_compile "$script"
  echo "ok python: $script"
done < <(find scripts/pos -type f -name '*.py' -print0)

echo "== xml/plist/project =="
command -v xmllint >/dev/null 2>&1 || fail "xmllint is required"
xmllint --noout apps/pos/apps/ios/Info.plist
xmllint --noout apps/pos/apps/ios/UkkeraPos.entitlements
xmllint --noout apps/pos/apps/ios/UkkeraPos.xcodeproj/xcshareddata/xcschemes/UkkeraPos.xcscheme

python3 - <<'PY'
import re
import plistlib
from pathlib import Path

project = Path("apps/pos/apps/ios/UkkeraPos.xcodeproj/project.pbxproj").read_text()
entitlements = plistlib.loads(Path("apps/pos/apps/ios/UkkeraPos.entitlements").read_bytes())
if entitlements != {"keychain-access-groups": ["$(AppIdentifierPrefix)$(PRODUCT_BUNDLE_IDENTIFIER)"]}:
    raise SystemExit("iOS entitlements must contain only the exact profile-prefix + bundle Keychain group")
if project.count("CODE_SIGN_ENTITLEMENTS = UkkeraPos.entitlements;") != 2:
    raise SystemExit("both iOS configurations must reference the exact Keychain entitlements file")

if project.count("{") != project.count("}"):
    raise SystemExit("project.pbxproj has unbalanced braces")
target_ids = re.findall(r"^\s*([A-F0-9]{24}) = \{\n\s*isa = PBXNativeTarget;", project, re.M)
if len(target_ids) != 1:
    raise SystemExit(f"expected one PBXNativeTarget, found {target_ids}")
target_id = target_ids[0]
scheme = Path("apps/pos/apps/ios/UkkeraPos.xcodeproj/xcshareddata/xcschemes/UkkeraPos.xcscheme").read_text()
if not re.search(rf'BlueprintIdentifier\s*=\s*"{re.escape(target_id)}"', scheme):
    raise SystemExit("shared scheme does not reference the native target")
if "container:UkkeraPos.xcodeproj" not in scheme:
    raise SystemExit("shared scheme has an unexpected project reference")
print(f"ok project: native target {target_id} is referenced by the shared scheme")
PY

echo "== gradle packaging config =="
grep -q 'TargetFormat.Dmg' apps/pos/apps/desktop/build.gradle.kts || fail "desktop DMG target missing"
grep -q 'TargetFormat.Msi' apps/pos/apps/desktop/build.gradle.kts || fail "desktop MSI target missing"
grep -q 'upgradeUuid' apps/pos/apps/desktop/build.gradle.kts || fail "stable MSI upgradeUuid missing"
grep -q 'bundleID' apps/pos/apps/desktop/build.gradle.kts || fail "macOS bundle ID missing"
echo "ok desktop packaging DSL"

echo "== workflows =="
WORKFLOW_SEARCH_DIR=""
if [[ -n "$WORKFLOWS_DIR" ]]; then
  if [[ -d "$WORKFLOWS_DIR/.github/workflows" ]]; then
    WORKFLOW_SEARCH_DIR="$WORKFLOWS_DIR/.github/workflows"
  elif [[ -d "$WORKFLOWS_DIR" ]]; then
    WORKFLOW_SEARCH_DIR="$WORKFLOWS_DIR"
  else
    fail "workflows directory does not exist: $WORKFLOWS_DIR"
  fi
elif [[ -d "$REPO_ROOT/.github/workflows" ]]; then
  WORKFLOW_SEARCH_DIR="$REPO_ROOT/.github/workflows"
fi

WORKFLOW_FILES=()
if [[ -n "$WORKFLOW_SEARCH_DIR" ]]; then
  while IFS= read -r -d '' wf; do
    WORKFLOW_FILES+=("$wf")
  done < <(find "$WORKFLOW_SEARCH_DIR" -maxdepth 1 -type f -name '*.yml' -print0 | sort -z)
fi

WORKFLOWS_VALIDATED=0
if [[ ${#WORKFLOW_FILES[@]} -eq 0 ]]; then
  if [[ "$REQUIRE_WORKFLOWS" -eq 1 ]]; then
    fail "no workflow YAML files found (expected under ${WORKFLOW_SEARCH_DIR:-.github/workflows}); workflow validation is mandatory"
  fi
  echo "unexecuted: workflow and public-upload-boundary checks (no .github/workflows/*.yml in this source checkout; pass --workflows-dir <auxiliary-checkout> for mandatory workflow validation)"
else
  command -v ruby >/dev/null 2>&1 || fail "ruby (psych) is required for YAML validation"
  POS_WORKFLOW_FILES=()
  for workflow in "${WORKFLOW_FILES[@]}"; do
    ruby -ryaml -e 'YAML.load_file(ARGV[0])' "$workflow"
    if grep -qE '^\s*(push|pull_request|schedule):' "$workflow"; then
      fail "workflow must be manual workflow_dispatch only: $workflow"
    fi
    grep -q 'workflow_dispatch:' "$workflow" || fail "workflow_dispatch missing: $workflow"
    grep -q 'kira-manga/test' "$workflow" || fail "auxiliary-repository guard missing: $workflow"
    echo "ok workflow: $workflow"
    if [[ "$(basename "$workflow")" == pos-*.yml ]]; then
      POS_WORKFLOW_FILES+=("$workflow")
    fi
  done

  echo "== public upload boundaries =="
  if [[ ${#POS_WORKFLOW_FILES[@]} -eq 0 ]]; then
    fail "no pos-*.yml workflows found in $WORKFLOW_SEARCH_DIR for publication boundary validation"
  fi
  ruby scripts/pos/validate_publication_workflows.rb "${POS_WORKFLOW_FILES[@]}"
  WORKFLOWS_VALIDATED=1
fi

echo "== artifact hygiene =="
python3 - <<'PY'
import contextlib
import importlib.util
import io

spec = importlib.util.spec_from_file_location("manifest", "scripts/pos/artifact_manifest.py")
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
for forbidden in ("local.properties", "store.p12", "history.sqlite", "id_rsa"):
    try:
        with contextlib.redirect_stderr(io.StringIO()):
            module.check_path(forbidden, False)
    except SystemExit:
        continue
    raise SystemExit(f"artifact hygiene did not reject {forbidden}")
print("ok artifact hygiene rejects credentials, keys and native databases")
PY

find scripts/pos -type d -name __pycache__ -prune -exec rm -rf {} +

if [[ "$WORKFLOWS_VALIDATED" -eq 1 ]]; then
  echo "All POS native packaging configuration and auxiliary workflow checks passed."
else
  echo "Local POS source-tree packaging checks passed (auxiliary workflow checks NOT executed)."
fi
