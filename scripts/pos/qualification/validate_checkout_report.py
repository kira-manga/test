"""Validate and enrich hosted checkout-reopen evidence before publication (#470).

Enforces:
1. Exactly one valid top-level JSON object in reopen-checkout.json (rejects
   concatenated timing+summary documents such as historical artifact 15609281147).
2. Exact source_revision / source_tree provenance against staged POS-REVISION/POS-TREE.
3. Exact scope provenance against job inputs (EXPECTED-SCOPE / POS_EXPECTED_SCOPE),
   rejecting stale copy-pasted suite identities (e.g. #37 on an unpriced-arrival job).
4. Actual Gradle JUnit XML attribution (module -> class -> method counts) derived from
   the job's selected modules/tests (never hardcoding unrelated modules such as
   core/recovery), failing closed if any requested module or selected method has
   zero tests, missing XML, failures, errors, or skipped cases.
"""

from __future__ import annotations

import argparse
import json
import os
from pathlib import Path
import sys
import xml.etree.ElementTree as ET


class ReportValidationError(ValueError):
    """Raised when a hosted checkout report fails schema or provenance checks."""


def parse_single_json_object(raw_text: str, source_label: str = "report") -> dict:
    """Strictly parse exactly one top-level JSON object; fail on extra data."""
    stripped = raw_text.strip()
    if not stripped:
        raise ReportValidationError(f"{source_label}: empty JSON input")
    try:
        parsed = json.loads(stripped)
    except json.JSONDecodeError as exc:
        raise ReportValidationError(
            f"{source_label}: invalid JSON (multiple concatenated objects or syntax error): {exc}"
        ) from exc
    if not isinstance(parsed, dict):
        raise ReportValidationError(
            f"{source_label}: expected a single top-level JSON object, got {type(parsed).__name__}"
        )
    return parsed


def collect_module_junit_xml(source_root: Path, module_rel: str) -> dict:
    """Parse all TEST-*.xml files under <source_root>/<module_rel>/build/test-results/jvmTest."""
    results_dir = source_root / module_rel / "build" / "test-results" / "jvmTest"
    totals = {"tests": 0, "failures": 0, "errors": 0, "skipped": 0, "suites": 0}
    classes: dict[str, dict] = {}
    if not results_dir.is_dir():
        return {"module": module_rel, "totals": totals, "classes": classes}

    for xml_path in sorted(results_dir.glob("TEST-*.xml")):
        root = ET.parse(xml_path).getroot()
        totals["suites"] += 1
        suite_name = root.attrib.get("name", xml_path.stem.removeprefix("TEST-"))
        for field in ("tests", "failures", "errors", "skipped"):
            totals[field] += int(root.attrib.get(field, 0))
        methods = []
        for case in root.findall("testcase"):
            status = "passed"
            if case.find("failure") is not None:
                status = "failed"
            elif case.find("error") is not None:
                status = "error"
            elif case.find("skipped") is not None:
                status = "skipped"
            methods.append({
                "classname": case.attrib.get("classname", suite_name),
                "name": case.attrib.get("name", ""),
                "status": status,
                "time_seconds": float(case.attrib.get("time", "0") or 0.0),
            })
        classes[suite_name] = {
            "xml_file": xml_path.name,
            "tests": int(root.attrib.get("tests", 0)),
            "failures": int(root.attrib.get("failures", 0)),
            "errors": int(root.attrib.get("errors", 0)),
            "skipped": int(root.attrib.get("skipped", 0)),
            "methods": methods,
        }
    return {"module": module_rel, "totals": totals, "classes": classes}


def discover_executed_modules(source_root: Path) -> list[str]:
    """Discover all POS sub-modules that produced JUnit XML under source_root."""
    modules: list[str] = []
    if not source_root.is_dir():
        return modules
    for xml_dir in sorted(source_root.glob("**/build/test-results/jvmTest")):
        if any(xml_dir.glob("TEST-*.xml")):
            module_rel = xml_dir.parent.parent.parent.relative_to(source_root).as_posix()
            modules.append(module_rel)
    return modules


def _matches_selected_entry(entry: str, class_name: str, method_name: str) -> bool:
    """Match simple class, FQCN, or Class.method / FQCN.method selector."""
    simple_class = class_name.rsplit(".", 1)[-1].removesuffix("[jvm]")
    clean_method = method_name.removesuffix("[jvm]")
    if entry == class_name or entry == simple_class:
        return True
    if "." in entry:
        target_cls, target_method = entry.rsplit(".", 1)
        if (target_cls == class_name or target_cls == simple_class) and clean_method == target_method:
            return True
    return False


def validate_and_enrich_report(
    raw_report_path: Path,
    source_root: Path,
    inputs_dir: Path,
    output_report_path: Path,
    xml_summary_path: Path | None = None,
    expected_scope: str | None = None,
    selected_modules: list[str] | None = None,
    selected_tests: list[str] | None = None,
) -> dict:
    """Validate raw probe output and write clean, XML-attributed JSON evidence."""
    report = parse_single_json_object(raw_report_path.read_text(encoding="utf-8"), str(raw_report_path))

    # 1. Require and verify source_revision (and source_tree when present) against staged immutable inputs.
    pos_rev_file = inputs_dir / "POS-REVISION"
    if not pos_rev_file.is_file():
        raise ReportValidationError(f"missing required job input: {pos_rev_file}")
    expected_rev = pos_rev_file.read_text(encoding="utf-8").strip()
    if not expected_rev:
        raise ReportValidationError(f"empty required job input: {pos_rev_file}")
    actual_rev = report.get("source_revision")
    if actual_rev != expected_rev:
        raise ReportValidationError(
            f"source_revision mismatch: expected {expected_rev!r} from POS-REVISION, got {actual_rev!r}"
        )
    pos_tree_file = inputs_dir / "POS-TREE"
    if pos_tree_file.is_file() and "source_tree" in report:
        expected_tree = pos_tree_file.read_text(encoding="utf-8").strip()
        if report["source_tree"] != expected_tree:
            raise ReportValidationError(
                f"source_tree mismatch: expected {expected_tree!r} from POS-TREE, got {report['source_tree']!r}"
            )

    # 2. Require job-owned scope from --expected-scope / POS_EXPECTED_SCOPE or EXPECTED-SCOPE.
    scope_file = inputs_dir / "EXPECTED-SCOPE"
    resolved_expected_scope = expected_scope.strip() if isinstance(expected_scope, str) else None
    if not resolved_expected_scope and scope_file.is_file():
        resolved_expected_scope = scope_file.read_text(encoding="utf-8").strip()
    if not resolved_expected_scope:
        raise ReportValidationError(
            "missing required job-owned expected scope (provide --expected-scope, POS_EXPECTED_SCOPE, or EXPECTED-SCOPE)"
        )
    actual_scope = report.get("scope")
    if actual_scope != resolved_expected_scope:
        raise ReportValidationError(
            f"unexpected scope: expected {resolved_expected_scope!r}, got {actual_scope!r}"
        )

    # 3. Require job-owned selected modules/tests strictly from job inputs (NEVER from the report itself).
    selection_file = inputs_dir / "SELECTED-TESTS.json"
    file_selection: dict | None = None
    if selection_file.is_file():
        file_selection = parse_single_json_object(
            selection_file.read_text(encoding="utf-8"), str(selection_file)
        )
    if selected_modules is None and selected_tests is None and file_selection is None:
        raise ReportValidationError(
            f"missing required job-owned selection input: {selection_file}"
        )

    raw_modules = (
        selected_modules
        if selected_modules is not None
        else (file_selection.get("selected_modules") if file_selection is not None else None)
    )
    raw_tests = (
        selected_tests
        if selected_tests is not None
        else (file_selection.get("selected_tests") if file_selection is not None else None)
    )
    if not isinstance(raw_modules, list) or not raw_modules or not all(isinstance(m, str) and m.strip() for m in raw_modules):
        raise ReportValidationError(
            "missing or empty required job-owned selected_modules list"
        )
    if not isinstance(raw_tests, list) or not raw_tests or not all(isinstance(t, str) and t.strip() for t in raw_tests):
        raise ReportValidationError(
            "missing or empty required job-owned selected_tests list"
        )
    req_modules = [m.strip() for m in raw_modules]
    req_tests = [t.strip() for t in raw_tests]

    discovered_modules = discover_executed_modules(source_root)
    if not discovered_modules:
        raise ReportValidationError(
            f"no Gradle JUnit XML files found under {source_root}"
        )
    modules_to_inspect = sorted(set(req_modules) | set(discovered_modules))

    xml_by_module: dict[str, dict] = {}
    selected_module_set = set(req_modules)
    selected_executed_pairs: list[tuple[str, str]] = []
    for mod in modules_to_inspect:
        mod_data = collect_module_junit_xml(source_root, mod)
        xml_by_module[mod] = mod_data
        if mod in selected_module_set:
            for cls_name, cls_info in mod_data["classes"].items():
                for m in cls_info["methods"]:
                    selected_executed_pairs.append((m["classname"] or cls_name, m["name"]))

    # Fail closed if any ACTUALLY REQUESTED module produced 0 tests or any failure/error/skip.
    for mod in req_modules:
        totals = xml_by_module[mod]["totals"]
        if totals["tests"] <= 0:
            raise ReportValidationError(
                f"requested module {mod!r} recorded zero executed tests in Gradle XML: {totals}"
            )
        if totals["failures"] or totals["errors"] or totals["skipped"]:
            raise ReportValidationError(
                f"requested module {mod!r} had failing/errored/skipped tests: {totals}"
            )

    # Also fail closed if any discovered JUnit XML module recorded failures/errors/skips.
    for mod, mod_data in xml_by_module.items():
        totals = mod_data["totals"]
        if totals["failures"] or totals["errors"] or totals["skipped"]:
            raise ReportValidationError(
                f"module {mod!r} recorded failing/errored/skipped tests in Gradle XML: {totals}"
            )

    # Fail closed if any selected class or method did not actually run in the SELECTED modules' JUnit XML.
    missing_selected: list[str] = []
    for selector in req_tests:
        if not any(_matches_selected_entry(selector, cls, meth) for cls, meth in selected_executed_pairs):
            missing_selected.append(selector)
    if missing_selected:
        raise ReportValidationError(
            f"missing selected test class/method in selected modules' Gradle JUnit XML: {missing_selected}"
        )

    xml_attribution = {
        "selected_modules": req_modules,
        "selected_tests": req_tests,
        "discovered_modules": discovered_modules,
        "modules": xml_by_module,
    }
    enriched = dict(report)
    enriched["junit_xml_attribution"] = xml_attribution

    rendered = json.dumps(enriched, indent=2, sort_keys=False) + "\n"
    # Final round-trip validation before writing/publishing.
    parse_single_json_object(rendered, str(output_report_path))
    output_report_path.write_text(rendered, encoding="utf-8")

    if xml_summary_path is not None:
        summary_text = json.dumps(xml_attribution, indent=2) + "\n"
        parse_single_json_object(summary_text, str(xml_summary_path))
        xml_summary_path.write_text(summary_text, encoding="utf-8")

    return enriched


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Validate hosted checkout-reopen JSON report")
    parser.add_argument("--raw-report", required=True, type=Path)
    parser.add_argument("--source-root", required=True, type=Path)
    parser.add_argument("--inputs-dir", required=True, type=Path)
    parser.add_argument("--output-report", required=True, type=Path)
    parser.add_argument("--xml-summary", type=Path, default=None)
    parser.add_argument("--expected-scope", default=os.environ.get("POS_EXPECTED_SCOPE") or None)
    args = parser.parse_args(argv)
    try:
        validate_and_enrich_report(
            raw_report_path=args.raw_report,
            source_root=args.source_root,
            inputs_dir=args.inputs_dir,
            output_report_path=args.output_report,
            xml_summary_path=args.xml_summary,
            expected_scope=args.expected_scope,
        )
    except ReportValidationError as exc:
        print(f"ERROR: checkout report validation failed: {exc}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
