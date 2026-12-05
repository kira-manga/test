# Unpriced-Arrival Evidence Reconciliation and Checkout Report Provenance (#470)

This checkpoint publishes corrected, per-method JUnit evidence for the `#219` / `#335` unpriced-arrival policy and cold-recovery suite while preserving the immutable historical hosted artifacts cross-referenced below.

## Historical artifacts preserved (immutable)

- **PR #407 unpriced-arrival hosted run** (`ab2dfb6f112444f9ad129aafebce2df7369e1035`):
  - Run / job: [kira-manga/test#46889540934 / job 143489584861](https://github.com/kira-manga/test/actions/runs/46889540934/job/143489584861)
  - Artifact: [15609281147](https://github.com/kira-manga/test/actions/runs/46889540934/artifacts/15609281147)
  - Recorded defect (#470): `reopen-checkout.json` concatenated two adjacent top-level JSON objects (`Extra data: line 2 column 1`), mislabeled the second object with stale scope `"POS #37 (#193/#194/#195) seal-before-activation handover"`, and omitted per-class/per-method JUnit XML attribution. The underlying job exited `0` against `ab2dfb6f112444f9ad129aafebce2df7369e1035`.
- **PR #408 selected-suite summarizer regression**:
  - Run / job: [kira-manga/test#46891526556 / job 143496634386](https://github.com/kira-manga/test/actions/runs/46891526556/job/143496634386)
  - Artifact: [15609004913](https://github.com/kira-manga/test/actions/runs/46891526556/artifacts/15609004913)
  - Recorded defect (#470 comment): the selected database/gateway checkout checkpoint exited `0` in `520.348s`, then the summarizer failed on a hardcoded `core/recovery` zero-test assertion even though `core/recovery` was not in the selected run, leaving only `reopen-checkout.json.tmp`.

## Hosted CI provenance gate fix

Implemented on `kira-manga/test@main` in commit [`48da65c2fc6ae09f08bf35dc5759fa737278e152`](https://github.com/kira-manga/test/commit/48da65c2fc6ae09f08bf35dc5759fa737278e152):

- Added `scripts/pos/qualification/validate_checkout_report.py` and wired it into `scripts/pos/qualification/native.sh` (gated with `python3 -m json.tool` before artifact publication):
  - Rejects concatenated or multiple top-level JSON objects (`Extra data`), publishing a single validated `reopen-checkout.json` alongside a separate explicitly named `reopen-checkout-junit-xml.json` summary.
  - Verifies `source_revision` and `source_tree` against `POS-REVISION` / `POS-TREE` and verifies `scope` against `EXPECTED-SCOPE` / `POS_EXPECTED_SCOPE`, failing closed on stale or mismatched suite labels.
  - Derives required modules and selected classes/methods strictly from job selection inputs (`SELECTED-TESTS.json` or report selection fields — never hardcoding `core/recovery`), parses Gradle JUnit XML reports for per-module/class/method attribution, and fails closed when any requested module records zero tests or any selected method is missing.
- Unit regression suite `scripts/pos/qualification/test_validate_checkout_report.py`: **5/5 passed** (`0.010s`), covering:
  1. `#219` / `#335` positive JUnit XML class/method attribution.
  2. Double-JSON (`Extra data`) rejection matching artifact `15609281147`.
  3. Stale `#37` scope mismatch rejection.
  4. `#408` (`46891526556`) selected-module pass without `core/recovery`, plus negative zero-test rejection when `core/recovery` is requested.
  5. Missing selected method rejection.

## Corrected unpriced-arrival verification record

- **Source revision**: `dd8db1176c0fe396f091a6bd4cea13d898a7f4fe` (`ukkera/kmp-apps@main`)
- **Timestamp**: `2026-12-03T16:34:09.075Z`
- **Command**:
  ```sh
  ./gradlew :adapters:app-gateway:jvmTest --rerun \
    --tests "*UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest" \
    --max-workers=1 -Dorg.gradle.jvmargs="-Xmx2g -XX:MaxMetaspaceSize=768m" --console=plain
  ```
- **Module**: `adapters/app-gateway` (`jvmTest`)
- **Test class**: `com.ukkera.pos.app.gateway.supporting.resolver.UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest`
- **Test method**: `unpricedArrivalPolicySourcesFailClosedActivateRecordQualifyAndSurviveColdReopen[jvm]`
- **JUnit XML result**: `tests=1`, `failures=0`, `errors=0`, `skipped=0`, `time=23.017s` (`BUILD SUCCESSFUL`).

## Scope boundary

- This record reconciles evidence provenance and verifies the named JVM production-integration suite on Linux x64 (`#219` / `#335` / `#470`). Device and owner acceptance campaigns remain separately tracked under `#63` and `#61`.
