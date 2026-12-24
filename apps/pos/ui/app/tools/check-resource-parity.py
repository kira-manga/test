#!/usr/bin/env python3
"""Local static resource validation. No network, artifact upload, or build invocation."""
from pathlib import Path
import re
import xml.etree.ElementTree as ET

module = Path(__file__).resolve().parents[1]
root = module.parents[1]
values_dir = module / "src/commonMain/composeResources/values"
xml_files = sorted(values_dir.glob("strings*.xml"))
assert len(xml_files) >= 8, f"Expected modular strings*.xml files in {values_dir}, found {len(xml_files)}"

all_values: dict[str, str] = {}
base_values: dict[str, str] = {}
for xml_file in xml_files:
    resources = ET.parse(xml_file).getroot()
    for entry in resources:
        if entry.tag != "string":
            continue
        name = entry.attrib["name"]
        text = entry.text or ""
        assert name not in all_values, f"Duplicate resource name across XML files: {xml_file.name}:{name}"
        assert text.strip(), f"Empty resource value: {xml_file.name}:{name}"
        assert "\\'" not in text and '\\"' not in text, (
            f"Compose XML strings must not contain Android-style backslash quote escapes: {xml_file.name}:{name}"
        )
        all_values[name] = text
        if xml_file.name == "strings.xml":
            base_values[name] = text

english = {name[:-3] for name in all_values if name.endswith("_en")}
arabic = {name[:-3] for name in all_values if name.endswith("_ar")}
assert english == arabic, f"Missing translation across {len(xml_files)} XML files: {english ^ arabic}"

placeholders = lambda text: sorted(re.findall(r"%[0-9]+\$[sd]", text))
base_english = {name[:-3] for name in base_values if name.endswith("_en")}
for name in base_english:
    assert placeholders(base_values[name + "_en"]) == placeholders(base_values[name + "_ar"]), (
        f"Placeholder mismatch in strings.xml: {name}"
    )

copy_bindings = (module / "src/commonMain/kotlin/com/ukkera/pos/app/ui/Copy.kt").read_text()
copy_bound = set(re.findall(r"Res\.string\.([a-z0-9_]+)", copy_bindings))
assert copy_bound == set(base_values), f"Copy.kt binding mismatch: {copy_bound ^ set(base_values)}"

ui_roots = [
    root / "ui/design-system/src",
    root / "ui/app/src",
    root / "apps/desktop/src",
    root / "apps/android/src",
    root / "apps/ios/src",
]
ref_pattern = re.compile(r"\bRes\.string\.([a-zA-Z0-9_]+)\b")
missing_refs: list[str] = []
for ui_root in ui_roots:
    if not ui_root.is_dir():
        continue
    for kt_file in sorted(ui_root.rglob("*.kt")):
        rel = kt_file.relative_to(root).as_posix()
        if "/build/" in rel or "Test/" in rel or "/test/" in rel:
            continue
        for key in ref_pattern.findall(kt_file.read_text()):
            if key not in all_values:
                missing_refs.append(f"{rel} -> Res.string.{key}")
assert not missing_refs, f"Unresolved Res.string.* references: {missing_refs[:20]}"

for relative in [
    "apps/android/src/main/AndroidManifest.xml",
    "apps/android/src/main/res/values/strings.xml",
    "apps/android/src/main/res/values-ar/strings.xml",
    "apps/ios/Info.plist",
    "apps/ios/UkkeraPos.xcodeproj/xcshareddata/xcschemes/UkkeraPos.xcscheme",
]:
    ET.parse(root / relative)

print(
    f"PASS: {len(xml_files)} Compose XML files, {len(english)} Arabic/English pairs "
    f"({len(base_english)} Copy.kt bindings verified), 0 unresolved Res.string refs, 5 native XML files"
)
