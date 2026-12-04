"""Reconstruct the exact POS tree from the reviewed snapshot and a sealed delta."""
import base64
import hashlib
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tarfile


REQUIRED_GATEWAY_DESIGNS = (
    "qa/pos/designs/immutable-sales-documents/fixtures.json",
    "qa/pos/designs/report-rpc-workflow/fixtures.json",
    "qa/pos/designs/return-rights-authoring-v1/fixtures.json",
    "qa/pos/designs/warehouse-rpc-workflow/fixtures.json",
)


def require_sha(value, size):
    if not re.fullmatch(rf"[0-9a-f]{{{size}}}", value):
        raise SystemExit("Invalid checked input digest")
    return value


def stage_required_gateway_designs(inputs: Path, source: Path, git_add_fn=None) -> dict[str, str]:
    """Stage all required authoritative gateway frozen design fixtures and verify exact SHA-256 (#453)."""
    manifest = inputs / "GATEWAY-DESIGNS-SHA256"
    if not manifest.is_file():
        raise SystemExit("Missing required GATEWAY-DESIGNS-SHA256 manifest in sealed inputs")
    expected_digests: dict[str, str] = {}
    for raw_line in manifest.read_text(encoding="utf-8").splitlines():
        line = raw_line.strip()
        if not line:
            continue
        parts = line.split(None, 1)
        if len(parts) != 2:
            raise SystemExit(f"Malformed GATEWAY-DESIGNS-SHA256 entry: {line!r}")
        digest, rel = parts[0], parts[1].strip()
        expected_digests[rel] = require_sha(digest, 64)

    missing_manifest = [rel for rel in REQUIRED_GATEWAY_DESIGNS if rel not in expected_digests]
    if missing_manifest:
        raise SystemExit(f"GATEWAY-DESIGNS-SHA256 missing required design entries: {missing_manifest}")

    verified: dict[str, str] = {}
    for rel in REQUIRED_GATEWAY_DESIGNS:
        src_file = inputs / rel
        if not src_file.is_file():
            raise SystemExit(f"Missing required frozen gateway design file in sealed inputs: {rel}")
        actual_sha = hashlib.sha256(src_file.read_bytes()).hexdigest()
        if actual_sha != expected_digests[rel]:
            raise SystemExit(f"Frozen gateway design digest mismatch for {rel}")
        dst_file = source / rel
        dst_file.parent.mkdir(parents=True, exist_ok=True)
        shutil.copy2(src_file, dst_file)
        if hashlib.sha256(dst_file.read_bytes()).hexdigest() != actual_sha:
            raise SystemExit(f"Staged frozen gateway design verification failed for {rel}")
        if git_add_fn is not None:
            git_add_fn(rel)
        verified[rel] = actual_sha
    return verified


def main() -> None:
    stage = Path(os.environ["RUNNER_TEMP"]) / "pos-qualification"
    marker = stage / "bundle.xz"
    if sys.argv[1] == "chunk":
        stage.mkdir(mode=0o700, exist_ok=True)
        start = int(sys.argv[2])
        stop = int(sys.argv[3])
        optional_tail = sys.argv[4:] == ["optional-tail"]
        absent_tail = False
        with marker.open("xb" if start == 0 else "ab") as output:
            for number in range(start, stop):
                name = f"POS_INPUT_{number:02}"
                chunk = os.environ.pop(name, "")
                if not chunk:
                    if optional_tail:
                        absent_tail = True
                        continue
                    raise SystemExit(f"Sealed input part {number} is missing")
                if absent_tail:
                    raise SystemExit(f"Sealed input part {number} follows an empty tail slot")
                output.write(base64.b64decode(chunk, validate=True))
        sys.exit(0)

    expected = require_sha(os.environ["EXPECTED_BUNDLE"], 64)
    with marker.open("rb") as source_bundle:
        if hashlib.file_digest(source_bundle, "sha256").hexdigest() != expected:
            raise SystemExit("Sealed input digest mismatch")
    with tarfile.open(marker, "r:xz") as bundle:
        if not all(member.isfile() or member.isdir() for member in bundle.getmembers()):
            raise SystemExit("Sealed input must contain only files and directories")
        bundle.extractall(stage / "inputs", filter="data")
    marker.unlink()
    inputs = stage / "inputs"
    expected_rev = require_sha(os.environ["EXPECTED_REVISION"], 40)
    if (inputs / "POS-REVISION").read_text().strip() != expected_rev:
        raise SystemExit("Unexpected POS revision")

    repo = Path(os.environ["GITHUB_WORKSPACE"])
    source = stage / "source"
    source.mkdir(mode=0o700)
    git_env = {
        **os.environ,
        "GIT_DIR": str(repo / ".git"),
        "GIT_WORK_TREE": str(source),
        "GIT_INDEX_FILE": str(stage / "source-index"),
        "GIT_CONFIG_NOSYSTEM": "1",
        "GIT_CONFIG_GLOBAL": os.devnull,
    }

    def git(*args, data=None):
        # Git's diff error can contain private filenames. Keep it out of the public log.
        result = subprocess.run(
            ["git", "-c", "core.sparseCheckout=false", "-c", "core.autocrlf=false", "-c", "core.longpaths=true", *args],
            cwd=source,
            env=git_env,
            input=data,
            capture_output=True,
            check=False,
        )
        if result.returncode:
            raise SystemExit(f"POS source verification failed at {args[0]}")
        return result.stdout.decode("utf-8").strip()

    git("update-index", "-z", "--index-info", data=(inputs / "base-index").read_bytes())
    base_tree = git("write-tree")
    if git("rev-parse", f"{base_tree}:apps/pos") != require_sha((inputs / "BASELINE-TREE").read_text().strip(), 40):
        raise SystemExit("Installed baseline tree mismatches")
    git("apply", "--cached", "--binary", str(inputs / "pos.patch"))
    pos_tree = git("rev-parse", f"{git('write-tree')}:apps/pos")
    if pos_tree != require_sha((inputs / "POS-TREE").read_text().strip(), 40):
        raise SystemExit("Final POS tree mismatches")
    git("checkout-index", "--all")
    git("add", "--all", "--", "apps/pos")
    if git("rev-parse", f"{git('write-tree')}:apps/pos") != pos_tree:
        raise SystemExit("Actual workspace differs from the verified POS tree")
    frozen = "qa/pos/designs/cold-history-bounded-workspace-v1"
    shutil.copytree(inputs / frozen, source / frozen)
    git("add", "--all", "--", frozen)
    if git("rev-parse", f"{git('write-tree')}:{frozen}") != require_sha((inputs / "FROZEN-TREE").read_text().strip(), 40):
        raise SystemExit("Frozen specification tree mismatches")
    stage_required_gateway_designs(inputs, source, git_add_fn=lambda rel: git("add", "--all", "--", rel))
    catalog_tree = inputs / "CATALOG-FREEZE-TREE"
    if catalog_tree.is_file():
        catalog = "qa/pos/freezes/catalog-unit-authoring-v1"
        shutil.copytree(inputs / catalog, source / catalog)
        git("add", "--all", "--", catalog)
        if git("rev-parse", f"{git('write-tree')}:{catalog}") != require_sha(catalog_tree.read_text().strip(), 40):
            raise SystemExit("Frozen catalog unit-authoring tree mismatches")
    print(f"POS_SOURCE_VERIFIED revision={expected_rev} tree={pos_tree}")


if __name__ == "__main__":
    main()
