# Source-backed stale return CASE history — 3 November 2026

Scope: [#53](https://github.com/ukkera/kmp-apps/issues/53) → #27 → #5, with
original native history under #51. This record applies to the source committed
alongside it. Central implementation and verification remain held.

## Implemented boundary

Shared history now has a separate lane for an original source-backed QUALIFY
refusal caused by a **strictly earlier CASE revision**. It requires an actual
owned, bound PENDING CASE, genuine initial return entitlement, V2 original policy
capture and nonnull historical source preparation. Missing or mismatched sources
remain unsupported; refusal cannot fall back to the unavailable-source profile.
Existing committed PENDING/no-source compatibility is preserved.

The original employee requirement, canonical refusal/result, complete source and
recovery resources and absence of a new CASE event are compared. Founder and
enrolled-employee original authentication remain separate. Core closes five
distinct nonbusiness mutations, native operation/journal/audit/upload/branch
images, original read dependencies, proof ownership and all event/mutation counts.
Apply, approval, native import, streamed originals and other refusals cannot use
this lane. No schema, wire format, platform contract, eligibility, stock, refund
or entitlement-consumption change is introduced.

## Review and automated verification

Source and seven-method test-wiring reviews accepted the corrected production
change. Review caught a missing rejection marker in the all-dependency original
join; the correction preserves original joins for every aggregate/claim
resource, including those not favorably consumed by the producer.

On that corrected source, common metadata, Android and JVM production
compilation passed for database and sales-store. **67 selected JVM methods
passed**, with zero failures/errors/skips: 28 retained-command codec, 10 PENDING
profile compatibility, 2 snapshot, 4 commercial serialization, 6 submission
numeric, 8 factual validation, 7 new stale-CASE shared slices and 2 assessment
methods. The new native history lane itself remains unexecuted.

```sh
cd apps/pos
./gradlew :core:database:compileCommonMainKotlinMetadata \
  :core:database:compileAndroidMain \
  :core:database:jvmTest --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  :adapters:sales-store:compileCommonMainKotlinMetadata \
  :adapters:sales-store:compileAndroidMain \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.returnpendingprofilecompatibilityv1.ReturnPendingProfileCompatibilityFrozenDataTest' \
  --tests 'com.ukkera.pos.sales.store.independent.returnpendinghistoryv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnfactualsourcepending.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returnsubmissiontimingv1.*Test' \
  --tests 'com.ukkera.pos.sales.store.independent.returncommercialintentv1.*Test' \
  --console=plain
```

Test filters belong to the immediately preceding test task. JVM production
compilation is a prerequisite of the selected JVM tests.

The first compilation stopped with Gradle's garbage-collector-thrashing error
while compiling Android sales-store. Its failed result is preserved. No source
error or passing overall build is inferred from that attempt.

## Test coverage and remaining work

The seven new shared methods cover captured RECORD/APPEND CASE revisions,
stale rejection before assessment, unchanged synthetic inputs/results and
supplementary retained-DATA profile exclusions. The exact stale-CASE code is not
an independently specified oracle: predicate agreement uses the shared producer's
captured refusal. Repeated pure evaluation is **not durable retry**.

Stored rows, retained evidence and prepared-source sentinels are controlled DATA,
not genuine native sources or capabilities. These tests do not execute the new
native history lane, authentic entitlement/preparation, authorization, SQLite,
admitted RPC, restart or independent stock/money balances. Whole RPH/RFSP cases
remain **NOT RUN**. Required genuine integration stays in #59; it is missing
development integration, not deferred manual testing. The earlier unresolved
legacy owned-profile fixture failures are not repaired by these focused checks.

Positive QUALIFY, Accept, advanced entitlements, other refusal histories,
protected policy applicability, scalable receipt indexing and the remaining
stock/refund/exchange/remedy workflow remain #53/#27 work. Unapproved defect and
multi-delivery rules are not inferred. Installed tests stay in #63 and owner
acceptance in #61. No implementation-Issue closure or product-acceptance claim.

[Frozen RFSP cases](../../designs/return-factual-source-pending-v1/cases.md#rfsp-09--present-or-newly-present-original-requires-exact-revision)
· [Public v3 contract](../../contracts/LOCAL-RETURN-MISSING-RECEIPT-ASSESSMENT-v3.md)
· [New shared test](../../../../apps/pos/adapters/sales-store/src/commonTest/kotlin/com/ukkera/pos/sales/store/independent/returnpendinghistoryv1/ReturnSourceStaleCaseQualificationSharedSlicesTest.kt).
