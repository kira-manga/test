"""Unit tests for validate_checkout_report.py (#470 positive and negative regressions)."""

from __future__ import annotations

import json
from pathlib import Path
import tempfile
import unittest

from validate_checkout_report import (
    ReportValidationError,
    parse_single_json_object,
    validate_and_enrich_report,
)


def _write_junit_xml(source_root: Path, module_rel: str, fqcn: str, methods: list[tuple[str, str]]) -> None:
    xml_dir = source_root / module_rel / "build" / "test-results" / "jvmTest"
    xml_dir.mkdir(parents=True, exist_ok=True)
    failures = sum(1 for _, st in methods if st == "failed")
    errors = sum(1 for _, st in methods if st == "error")
    skipped = sum(1 for _, st in methods if st == "skipped")
    lines = [
        f'<testsuite name="{fqcn}" tests="{len(methods)}" failures="{failures}" errors="{errors}" skipped="{skipped}">'
    ]
    for name, st in methods:
        if st == "passed":
            lines.append(f'  <testcase classname="{fqcn}" name="{name}" time="22.499"/>')
        elif st == "failed":
            lines.append(f'  <testcase classname="{fqcn}" name="{name}" time="1.0"><failure message="boom"/></testcase>')
        elif st == "error":
            lines.append(f'  <testcase classname="{fqcn}" name="{name}" time="1.0"><error message="err"/></testcase>')
        elif st == "skipped":
            lines.append(f'  <testcase classname="{fqcn}" name="{name}" time="0.0"><skipped/></testcase>')
    lines.append("</testsuite>")
    (xml_dir / f"TEST-{fqcn}.xml").write_text("\n".join(lines) + "\n", encoding="utf-8")


class ValidateCheckoutReportTest(unittest.TestCase):
    def test_unpriced_arrival_positive_report_attaches_exact_class_and_method_xml(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            rev = "ab2dfb6f112444f9ad129aafebce2df7369e1035"
            (inputs / "POS-REVISION").write_text(rev + "\n", encoding="utf-8")
            scope = "POS #219/#335 unpriced-arrival cold recovery qualification"
            (inputs / "EXPECTED-SCOPE").write_text(scope + "\n", encoding="utf-8")
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({
                    "selected_modules": ["adapters/app-gateway"],
                    "selected_tests": [
                        "UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest"
                        ".unpricedArrivalPolicySourcesFailClosedActivateRecordQualifyAndSurviveColdReopen"
                    ],
                }),
                encoding="utf-8",
            )
            fqcn = (
                "com.ukkera.pos.app.gateway.supporting.resolver."
                "UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest"
            )
            _write_junit_xml(
                source,
                "adapters/app-gateway",
                fqcn,
                [("unpricedArrivalPolicySourcesFailClosedActivateRecordQualifyAndSurviveColdReopen", "passed")],
            )
            raw = root / "reopen-checkout.json.tmp"
            raw.write_text(json.dumps({"scope": scope, "source_revision": rev}), encoding="utf-8")
            out = root / "reopen-checkout.json"
            summary = root / "junit-xml-summary.json"

            result = validate_and_enrich_report(raw, source, inputs, out, xml_summary_path=summary)
            parsed = parse_single_json_object(out.read_text(encoding="utf-8"))
            self.assertEqual(parsed["scope"], scope)
            self.assertEqual(parsed["source_revision"], rev)
            mod = result["junit_xml_attribution"]["modules"]["adapters/app-gateway"]
            self.assertEqual(mod["totals"]["tests"], 1)
            self.assertEqual(
                mod["classes"][fqcn]["methods"][0]["name"],
                "unpricedArrivalPolicySourcesFailClosedActivateRecordQualifyAndSurviveColdReopen",
            )
            self.assertTrue(summary.is_file())

    def test_rejects_concatenated_double_json_from_artifact_15609281147(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            raw = root / "reopen-checkout.json.tmp"
            raw.write_text(
                '{"phase": "unpriced-arrival", "exit": 0, "seconds": 22.5}\n'
                '{"scope": "POS #37 (#193/#194/#195) seal-before-activation handover", "source_revision": "abc"}\n',
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ReportValidationError, "invalid JSON"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

    def test_rejects_stale_issue_37_scope_when_job_expects_unpriced_arrival(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            rev = "ab2dfb6f112444f9ad129aafebce2df7369e1035"
            (inputs / "POS-REVISION").write_text(rev + "\n", encoding="utf-8")
            (inputs / "EXPECTED-SCOPE").write_text("POS #219/#335 unpriced-arrival\n", encoding="utf-8")
            raw = root / "reopen-checkout.json.tmp"
            raw.write_text(
                json.dumps({
                    "scope": "POS #37 (#193/#194/#195) seal-before-activation handover",
                    "source_revision": rev,
                }),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ReportValidationError, "unexpected scope"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

    def test_pr408_selected_modules_pass_without_unrelated_core_recovery_and_reject_empty_selected_module(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            rev = "5d838c6280000000000000000000000000000000"
            (inputs / "POS-REVISION").write_text(rev + "\n", encoding="utf-8")
            (inputs / "EXPECTED-SCOPE").write_text("POS #408 database and gateway qualification\n", encoding="utf-8")
            # PR #408 selected core/database and adapters/app-gateway (NOT core/recovery).
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({
                    "selected_modules": ["core/database", "adapters/app-gateway"],
                    "selected_tests": ["FrozenProductionCasesRetainedServicesNativeSupportingTest"],
                }),
                encoding="utf-8",
            )
            _write_junit_xml(
                source, "core/database", "com.ukkera.pos.database.OwnedRoomStartupNativeSupportingTest",
                [("reopensOwnedRoom", "passed")],
            )
            _write_junit_xml(
                source,
                "adapters/app-gateway",
                "com.ukkera.pos.app.gateway.supporting.resolver.FrozenProductionCasesRetainedServicesNativeSupportingTest",
                [("frozenLanProductionCasesBindToGenuineRetainedServicesAndSurviveColdRestart", "passed")],
            )
            raw = root / "reopen-checkout.json.tmp"
            raw.write_text(
                json.dumps({"scope": "POS #408 database and gateway qualification", "source_revision": rev}),
                encoding="utf-8",
            )
            # Succeeds even though core/recovery has 0 XML files (was not selected).
            out = root / "reopen-checkout.json"
            result = validate_and_enrich_report(raw, source, inputs, out)
            self.assertNotIn("core/recovery", result["junit_xml_attribution"]["modules"])

            # Negative regression: if a module IS actually requested and has 0 tests, fail closed!
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({
                    "selected_modules": ["core/database", "core/recovery"],
                    "selected_tests": ["FrozenProductionCasesRetainedServicesNativeSupportingTest"],
                }),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ReportValidationError, "core/recovery.*zero executed tests"):
                validate_and_enrich_report(raw, source, inputs, out)

    def test_rejects_missing_selected_method(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            rev = "ab2dfb6f112444f9ad129aafebce2df7369e1035"
            (inputs / "POS-REVISION").write_text(rev + "\n", encoding="utf-8")
            (inputs / "EXPECTED-SCOPE").write_text("test\n", encoding="utf-8")
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({
                    "selected_modules": ["adapters/app-gateway"],
                    "selected_tests": ["UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest.missingMethod"],
                }),
                encoding="utf-8",
            )
            _write_junit_xml(
                source,
                "adapters/app-gateway",
                "com.ukkera.pos.app.gateway.supporting.resolver.UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest",
                [("otherMethod", "passed")],
            )
            raw = root / "reopen-checkout.json.tmp"
            raw.write_text(json.dumps({"scope": "test", "source_revision": rev}), encoding="utf-8")
            with self.assertRaisesRegex(ReportValidationError, "missing selected test"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

    def test_rejects_missing_job_inputs_and_never_trusts_report_self_selection(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            rev = "ab2dfb6f112444f9ad129aafebce2df7369e1035"
            raw = root / "reopen-checkout.json.tmp"
            raw.write_text(
                json.dumps({
                    "scope": "self-claimed-scope",
                    "source_revision": rev,
                    "selected_modules": ["adapters/app-gateway"],
                    "selected_tests": ["SomeTest"],
                }),
                encoding="utf-8",
            )
            # 1. Missing POS-REVISION fails closed.
            with self.assertRaisesRegex(ReportValidationError, "POS-REVISION"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

            # 2. Missing EXPECTED-SCOPE fails closed.
            (inputs / "POS-REVISION").write_text(rev + "\n", encoding="utf-8")
            with self.assertRaisesRegex(ReportValidationError, "expected scope"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

            # 3. Missing SELECTED-TESTS.json fails closed even though report carries selected_modules/tests.
            (inputs / "EXPECTED-SCOPE").write_text("self-claimed-scope\n", encoding="utf-8")
            with self.assertRaisesRegex(ReportValidationError, "SELECTED-TESTS.json"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

            # 4. Empty selected_modules/selected_tests fails closed.
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({"selected_modules": [], "selected_tests": []}),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ReportValidationError, "selected_modules"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

            # 5. Missing Gradle JUnit XML fails closed.
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({
                    "selected_modules": ["adapters/app-gateway"],
                    "selected_tests": ["SomeTest"],
                }),
                encoding="utf-8",
            )
            with self.assertRaisesRegex(ReportValidationError, "no Gradle JUnit XML"):
                validate_and_enrich_report(raw, source, inputs, root / "reopen-checkout.json")

    def test_rejects_selected_method_only_in_unselected_module_and_writes_no_output(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            source = root / "source"
            inputs = root / "inputs"
            inputs.mkdir()
            rev = "ab2dfb6f112444f9ad129aafebce2df7369e1035"
            (inputs / "POS-REVISION").write_text(rev + "\n", encoding="utf-8")
            (inputs / "EXPECTED-SCOPE").write_text("gateway-only\n", encoding="utf-8")
            (inputs / "SELECTED-TESTS.json").write_text(
                json.dumps({
                    "selected_modules": ["adapters/app-gateway"],
                    "selected_tests": ["TargetSuite.requiredMethod"],
                }),
                encoding="utf-8",
            )
            # Selected module ran only an unrelated method; requiredMethod appeared only in unselected core/database.
            _write_junit_xml(
                source,
                "adapters/app-gateway",
                "com.ukkera.pos.app.gateway.OtherSuite",
                [("unrelatedMethod", "passed")],
            )
            _write_junit_xml(
                source,
                "core/database",
                "com.ukkera.pos.database.TargetSuite",
                [("requiredMethod", "passed")],
            )
            raw = root / "reopen-checkout.raw.json"
            raw.write_text(json.dumps({"scope": "gateway-only", "source_revision": rev}), encoding="utf-8")
            out = root / "public" / "reopen-checkout.json"
            summary = root / "public" / "reopen-checkout-junit-xml.json"
            out.parent.mkdir()
            with self.assertRaisesRegex(ReportValidationError, "missing selected test"):
                validate_and_enrich_report(raw, source, inputs, out, xml_summary_path=summary)
            self.assertFalse(out.exists())
            self.assertFalse(summary.exists())


if __name__ == "__main__":
    unittest.main()
