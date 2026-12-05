# PENDING return-history compatibility — 3 November 2026

Scope: #53 → #27 → #5, on the source committed alongside this record.
Central implementation and verification remain held.

## Integrated correction

The shared historical QUALIFY producer now selects an exact original
no-source-equivalent PENDING profile **before** preparing newer sources. The
selector also requires its canonical source-resource list to equal the original
capture resources derived from the genuine native BEFORE cut. Older originals
therefore retain their original result/dependencies instead of acquiring newly
available policy/receipt references. Source-bound PENDING, including an
empty-reference source with additional dependencies, still requires matching
historical preparation. Missing or conflicting preparation never retries the
legacy profile.

The full original request/identity, genuine case and initial-entitlement BEFORE,
new-event absence, authorization requirement, canonical result, ordered effects
and native resource comparisons remain unchanged. No schema/wire change,
backfill, new rights, refund/stock effect or accepting history default was added.

Source review identified and resolved an overly broad resource selector before
integration; the corrected two-file source was accepted. Test-wiring review
accepted the independently frozen RPHC-v1 subsets without changing expectations.

## Actual verification

Common metadata, Android and JVM sales-store compilation passed. **32 selected
JVM methods passed**, zero failures/errors/skips:

| Class | Methods |
| --- | ---: |
| ReturnPendingProfileCompatibilityFrozenDataTest | 10 new |
| ReturnPendingAssessmentFrozenTest | 2 |
| ReturnPendingSnapshotValuesFrozenTest | 2 |
| ReturnFactualSourcePendingFrozenValidationSlicesTest | 8 |
| ReturnSubmissionTimingFrozenNumericSlicesTest | 6 |
| ReturnCommercialIntentFrozenSerializationSlicesTest | 4 |

Run from `apps/pos`:

```sh
./gradlew :adapters:sales-store:compileCommonMainKotlinMetadata \
  :adapters:sales-store:compileAndroidMain :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.returnpendingprofilecompatibilityv1.ReturnPendingProfileCompatibilityFrozenDataTest' \
  --tests 'com.ukkera.pos.sales.store.independent.returnpendinghistoryv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnfactualsourcepending.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnsubmissiontimingv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returncommercialintentv1.*Test' \
  --console=plain
```

## Evidence boundary and remaining work

The ten new methods execute real persisted-profile predicates with inert synthetic
retained DATA, exact literal resource comparisons and serialization. They do
**not** execute actual historical dispatch/source-preparation suppression,
genuine BEFORE resource derivation, whole native/core joins, signatures/current
Master authority, SQLite, restart, admitted communication or business balances.
Generated current serialization is not an authentic historical byte golden.
Test-only internal DTO constructor suppression has a compiler compatibility
warning; no production or security capability is exposed.

All four whole **RPHC-01–04 cases remain NOT RUN**. Required genuine historical
writer/retention/persistence/source/recovery integration remains #59, not deferred
manual testing. Installed platform variants remain #63; owner acceptance #61.
Positive qualification/Accept/advanced/refusal history, protected applicability,
scalable receipt indexing and remaining refund/stock/exchange/remedy work remain
#53/#27. Defect/partial-delivery policy is not inferred. No implementation-Issue
closure, full return workflow or product-acceptance claim is made.

[Frozen cases](../../designs/return-pending-profile-compatibility-v1/cases.md) ·
[Fixtures](../../designs/return-pending-profile-compatibility-v1/fixtures.json) ·
[Test mapping](../../../../apps/pos/adapters/sales-store/src/commonTest/kotlin/com/ukkera/pos/sales/store/independent/returnpendingprofilecompatibilityv1/README.md).

Production sources:
`LocalReturnCaseHistoryProducer.kt` and `LocalReturnCaseHistorySources.kt`, under
`apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/`.
