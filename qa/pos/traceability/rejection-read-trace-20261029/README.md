# Closed rejection history: Apply-only trace correction

29 October 2026. **Source-reviewed, compiled and regression-tested; native history
acceptance remains unverified.** Owning work: #51/#12 and #52/#21.

## Correction

The core history dispatcher and purchasing-policy producer were passing rejected
originals to `StockReadEvidenceV1.read`, which requires a committed original.
Rejected originals must have no aggregate writes, claims or jobs, so that
Apply-only parser rejected them before the supported refusal join could complete.

The two shared-code callers now read that trace only for committed originals.
The parser itself is unchanged. Existing native dependency/source checks, original
employee authorization, canonical result/resources and the exact five non-domain
mutations still govern closed refusals. No permission, refusal code, schema or
wire format was added. Separate source review and integration review found no
blocking issue in this bounded correction.

- [Core dispatch](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeBusinessHistoryJoin.kt)
- [Purchasing producer](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPurchasingPolicyHistoryProducer.kt)
- [Unchanged parser](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/StockReadEvidenceV1.kt)

## Actual verification

| Check | Result |
| --- | --- |
| Database and catalog-store JVM compilation | Executed, passed |
| Database and catalog-store Android compilation | Executed, passed |
| Unchanged `RetainedCommandCodecTest`, Android host | **28 passed**, zero failures/errors/skips |
| Native refusal dispatch, persistence/restart, result recovery and admitted RPC | **NOT_RUN** |

The codec regressions exercise real retained-command parsing with synthetic
vectors, including rejection-with-no-effects rules. They do **not** execute the
new native-history branches or establish independent whole-case acceptance.
Source/test/configuration hashes matched before and after execution. Exact sources,
task outcomes and test results are in [EVIDENCE.json](EVIDENCE.json).

## Remaining limits

All `POLICY_UNAVAILABLE` histories remain held. Current envelope verification and
an old timestamp cannot distinguish original trust loss from a validity refusal;
the original trust/decision-stage witness is absent. No substitute witness or new
acceptance lane was introduced. Positive receiving/product/document authority,
policy catch-up and genuine native/RPC/restart verification remain incomplete.

The earlier [purchasing-history evidence](../purchasing-rejection-history-20261029/README.md)
is preserved, including its original source-review and compilation-only limits.
No Feature closure, owner-ready build, device acceptance or central authorization
is established by this correction.
