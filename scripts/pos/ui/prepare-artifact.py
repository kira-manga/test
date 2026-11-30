"""Bind the downloaded application to its exact published package manifest."""
import hashlib
import json
import os
from pathlib import Path

work = Path(os.environ["RUNNER_TEMP"]) / "pos-ui"
target = os.environ["POS_UI_TARGET"]
if target == "android":
    apk = work / "ukkera-pos-testing.apk"
    manifest = json.loads((work / "apk-pair.json").read_text())
    record = manifest["app"]
    rev = manifest["source_revision"]
elif target == "windows" and os.environ.get("POS_UI_WINDOWS_INPUT") != "service-source-msix":
    # The same signed MSI was installed, verified and removed in the earlier
    # Windows-hosted control. Verify its actual artifact bytes again here.
    apk, = (work / "artifact").rglob("UkkeraPOS-Test-Service.msi")
    record = {"sha256": "101acf2234cbcac38d601f1d0fe264db65ef1e65518da08e0b658d3b2c18eab2"}
    rev = "e450ac51708ac9a2684187867e82467109b733d4"
else:
    manifest_path, = (work / "artifact").rglob("manifest.json")
    manifest = json.loads(manifest_path.read_text())
    ending = ".msix" if target == "windows" else ".dmg"
    record, = [entry for entry in manifest["files"] if entry["path"].endswith(ending)]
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
