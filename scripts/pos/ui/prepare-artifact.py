"""Bind the downloaded application to its exact published package manifest."""
import hashlib
import json
import os
from pathlib import Path

work = Path(os.environ["RUNNER_TEMP"]) / "pos-ui"
target = os.environ["POS_UI_TARGET"]
if target == "android":
    apk = work / "ukkera-pos-testing.apk"
    fresh_sha = work / "apk.sha256"
    if fresh_sha.is_file():
        record = {"sha256": fresh_sha.read_text().strip()}
        rev = os.environ["POS_UI_REVISION"]
    else:
        manifest = json.loads((work / "apk-pair.json").read_text())
        record = manifest["app"]
        rev = manifest["source_revision"]
elif target == "windows":
    manifests = list((work / "artifact").rglob("manifest.json"))
    if manifests:
        manifest_path, = manifests
        manifest = json.loads(manifest_path.read_text())
        record, = [entry for entry in manifest["files"] if entry["path"].endswith(".msix")]
        apk = manifest_path.parent / record["path"]
        rev = manifest["metadata"]["source_revision"]
    else:
        apk, = (work / "artifact").rglob("UkkeraPOS-Test-Service.msi")
        sha_files = list((work / "artifact").rglob("msi.sha256"))
        if sha_files:
            record = {"sha256": sha_files[0].read_text().strip()}
            rev = os.environ["POS_UI_REVISION"]
        else:
            record = {"sha256": "1c4a98ac5586cc026f54fb7596f598afcc9571180a0180a52295f994b575980e"}
            rev = "e450ac51708ac9a2684187867e82467109b733d4"
else:
    manifest_path, = (work / "artifact").rglob("manifest.json")
    manifest = json.loads(manifest_path.read_text())
    record, = [entry for entry in manifest["files"] if entry["path"].endswith(".dmg")]
    apk = manifest_path.parent / record["path"]
    rev = manifest["metadata"]["source_revision"]
assert rev == os.environ["POS_UI_REVISION"]
with apk.open("rb") as f:
    assert hashlib.file_digest(f, "sha256").hexdigest() == record["sha256"]
(work / "pos-revision").write_text(rev + "\n")
(work / "package-path").write_text(str(apk) + "\n")
(work / "public" / "artifact.json").write_text(json.dumps({
    "pos_revision": rev, "package_sha256": record["sha256"], "target": target,
}, indent=2) + "\n")
