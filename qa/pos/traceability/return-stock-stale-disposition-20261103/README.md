# Stale return-stock disposition refusal — 3 November 2026

Scope: #53 → #27 → #5, inventory #19, history #51 and integration #59.
The code committed with this record builds on `bfc9eb2c`.
[Frozen RSDF v1](../../designs/return-stock-stale-disposition-refusal/README.md)
contains seven supporting cases; **all whole cases remain NOT RUN**, as do all
15 whole [RSD-v1 cases](../../designs/return-stock-disposition/README.md).

## Integrated implementation and review

A separate shared native-history route now reconstructs only
`DISPOSITION_REVISION_CHANGED`. It derives the successful live prefix from actual
already-joined BEFORE CASE, decision, immutable witnesses, qualification sources,
paid-sale/price/capture and disposition sources. It compares the actual CASE-owner
inventory requirement, canonical result and exact prepared resources. There is no
reconstructed read view, current grant, refund-state substitute or stock effect.

Founding original authentication and a distinct enrolled-employee event proof use
the same closed operation/journal/audit/outbox/branch footprint. Complete native
BEFORE dependencies, proof binding/census/cleanup, empty business effects and a
null final deadline are required. The candidate code alone supplies no proof.

The kernel discards the proposal spool first and allows recording only the exact
supported stale-result pair. **Every other RETURN refusal remains nonrecording
Deferred**, including expiry's PRECONDITION_EXPIRED path. Successful stock posting,
OwnerPrivate/explicit ANY_OWNER policy and separate physical payment remain unchanged.

Source review found omitted refusal-cut CASE decision/witness/qualification-source
checks. The correction reuses existing native CASE event joins and requires the
same original contribution/claim (or exact compatibility absence) plus the positive-
payable WORK_BEFORE witness. Literal row fields are compared; object identity or
today's mutable entitlement/work/locator cannot stand in for that evidence.
The corrected sales/kernel and core source review is accepted. Key sources:
[closed sales reconstruction](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalReturnStockRejectionProducer.kt),
[exact handler opt-in](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalReturnStockHandler.kt),
[native join](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeBusinessHistoryJoin.kt)
and [enrolled original proof](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeEmployeeReturnStockDispositionRejectionHistoryAuthorization.kt).

## Automated verification

Corrected-source focused checks were **BUILD SUCCESSFUL**. XML reports **94
selected JVM methods passed across compatible runs: nine new supporting methods
and 85 regressions**, with zero failures/errors/skips.

| Selection | Passed | Actual scope |
| --- | ---: | --- |
| New RSDF proposal slices | 4 | Stale-only scalar refusal, different identity still stale, explicitly refreshed remaining quantity/exhaustion, missing predecessor digest. Inert accepted input, not native acceptance. |
| New RSDF result/preparation slices | 2 | Canonical stale codec and exact opt-in; changed code, applied result, truncated/empty bytes cannot opt in. No durable result store or current grant. |
| New RSDF source/timing slices | 3 | Real missing-acceptance/dangling-state reader failures and exact inclusive 336-hour elapsed arithmetic. Controlled absence and supplied time are not authentic native evidence. |
| Sales regressions | 30 | 17 return-stock scalar/codec and 13 ordinary-return methods. |
| Database regressions | 55 | 28 retained-command codec, 18 cash-closing candidate DATA and nine real file-backed Room protected-read refusal/fault methods. The Room authority/history fixture is synthetic, not the new native RETURN route. |

Gradle task selections with JDK21, from the POS build:

```sh
./gradlew :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.returnstockrefusal.*' \
  --tests 'com.ukkera.pos.sales.store.independent.returnstockdisposition.*' \
  --tests 'com.ukkera.pos.sales.store.independent.ordinaryreturnqualification.*' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.AtomicMasterReadRefusalTest' \
  :adapters:sales-store:compileAndroidMain \
  :core:database:compileCommonMainKotlinMetadata \
  :adapters:sales-store:compileCommonMainKotlinMetadata

./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.CashClosingRejectionCandidateSlicesTest' \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
```

The initial wildcard for the cash-closing selection used its directory instead of
its declared package and matched no methods. The separate actual-class run passed
18 methods; it did not repeat the other 76. No failed assertion or expectation was
altered. Corrected sales and affected database JVM/Android compilation and common
metadata passed. The separate Android localTesting and Desktop application Kotlin compilation run was also **BUILD SUCCESSFUL**.

The new frozen proposal/codec/reader slices are supplemental only. All seven whole
RSDF cases and 15 whole RSD cases remain NOT RUN. Original numeric fixtures,
336-hour timing and unresolved acceptance/precedence boundaries are unchanged.

## Remaining development and acceptance

Supporting proposal/codec/missing-source tests do not establish positive native
refusal, atomic persistence, rollback/close, exact original-result recovery,
permission withdrawal, admitted RPC, race or restart behavior. Those remain #59.
The current-schema JVM prerequisite is #56: genuine native custody/key/installation
identity, owned Room driver and first/existing Master composition. The legacy JVM
[openers](../../../../apps/pos/core/database/src/jvmMain/kotlin/com/ukkera/pos/database/JvmLocalMasterService.kt)
are intentionally unable to construct the owned schema-7 profile under the
[legacy guard](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/ProtectedLocalSchema.kt); removing
that guard or seeding trusted originals would not fix the missing integration.

RSDF-002's exact other-acceptance assertion cannot currently be represented by this
harness. Its mixed-invalid first-error precedence remains unresolved, not guessed.
Missing evidence must remain unavailable rather than produce an authoritative CAS.
Other terminal RETURN phases, serialized restoration, supplier/waste routing,
carrying-policy decisions and the remaining remedies stay incomplete.

No Feature closure, APK refresh, installed runtime, iOS native compilation or product
acceptance is claimed. Device campaign #63 and owner acceptance #61 remain separate;
missing non-device implementation is not deferred manual testing. Central work stays held.
