# Source-present omitted-entitlement return history — 3 November 2026

Scope: [#53](https://github.com/ukkera/kmp-apps/issues/53) → #27 → #5;
native history #51 and genuine production integration #59. This record applies
to the source committed alongside it. Central implementation and verification
remain held.

## Implemented

Shared history recognizes one additional initial-entitlement QUALIFY rejection:
exact original CASE revision and omitted entitlement expectation. Genuine bound
PENDING CASE, original sale, V2 capture and initial entitlement are required.
It preserves the live pre-assessment dispatch, producing the exact original
`REVISION_CONFLICT` without source preparation/assessment. It cannot substitute
receipt absence or retry a failed source preparation.

The previous stale-CASE lane retains its separate revision/preparation checks.
The existing production derives the complete original requirement, result and
resources; the unchanged core rejection lane closes founder/enrolled original
authority and five nonbusiness mutations. No schema, wire/platform contract,
positive qualification, entitlement/stock/refund effect or accepting fallback
is introduced. Database changes only clarify these two closed routes in comments.

## Automated verification

Source and test-wiring reviews accepted this bounded change without a blocking
finding.

Sales-store common metadata, JVM and Android production compilation passed.
One focused JVM run passed **101 methods: 13 new +88 regressions**, with zero
failures, errors or skips.

| Selected coverage | Passing methods |
| --- | ---: |
| New omitted-expectation codec / shared DATA projections | 4 / 9 |
| Existing stale-CASE / PENDING assessment / snapshot projections | 7 / 2 / 2 |
| Omitted-expectation v3 codec / revision guards | 45 / 4 |
| Original PENDING-profile compatibility | 10 |
| Factual-source literal validation | 8 |
| Commercial-intent serialization / submission-time arithmetic | 4 / 6 |

Project tasks and filters used:

```sh
cd apps/pos
./gradlew :adapters:sales-store:compileCommonMainKotlinMetadata \
  :adapters:sales-store:compileKotlinJvm \
  :adapters:sales-store:compileAndroidMain --console=plain
./gradlew :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.returnsourceomittedexpectation.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnpendinghistoryv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnabsentexpectationv3.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnpendingprofilecompatibilityv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnfactualsourcepending.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returncommercialintentv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnsubmissiontimingv1.*Test' \
  --console=plain
```

## Evidence limits and remaining work

The new codec tests preserve the exact frozen command/revisions and canonical
omission. Other new methods exercise the actual scalar guard, prepared-null
shared production and closed DATA selector, including changed commands/results,
owner/scope mismatches, added writes/claims/jobs, CASE drift and missing capture.
Their input/resource snapshots are inert DATA, not genuine native originals.
Repeated pure proposals are not durable retry; invoking a prepared-null producer
is not a history/live-dispatch call-count test. The CASE-12 projection does not
isolate CASE-CAS enforcement from the independent omitted-entitlement guard.

[Frozen RSE-v1](../../designs/return-source-omitted-expectation/cases.md) retains
10 families /42 variants. Its execution statuses are the pre-execution freeze
snapshot; this record reports the later bounded run. Only family 01 has complete
L0/L1 binding. The frozen
current-entitlement-seven native fixture remains unestablished; the separate
initial-zero DATA projection does not satisfy it. Whole native/history/RPC/
authorization/restart cases remain **NOT RUN**. Internal DATA-constructor access
also emits the pinned Kotlin compiler's visibility-suppression warning; these
fixtures are not a native integration substitute.

Required genuine BEFORE/effect/resource/current-authority/SQLite/RPC/restart
integration stays #59, not deferred manual testing. Earlier legacy owned-profile
fixture failures are not repaired by this run. Advanced entitlement, positive
QUALIFY/Accept, protected policy applicability and complete remedies remain #53/#27.
Original sale-ID lookup is already indexed; the separate customer-receipt EVENT
census needs scalable same-cut live/historical completeness. Defect and unresolved
multiple-delivery policies are not inferred.

Installed tests stay #63 and owner acceptance #61. No return Feature closure,
APK rebuild, installed result, native founding repair or product-acceptance claim.

[Behavior contract](../../contracts/LOCAL-RETURN-MISSING-RECEIPT-ASSESSMENT-v3.md)
· [Shared tests](../../../../apps/pos/adapters/sales-store/src/commonTest/kotlin/com/ukkera/pos/sales/store/independent/returnsourceomittedexpectation/).
