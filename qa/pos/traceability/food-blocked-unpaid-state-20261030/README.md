# Current blocked unpaid FOOD state

Scope: #28/#30/#51, with automated acceptance in #42/#59 and owner/device
acceptance separately in #61. Central implementation and verification remain held.

## Integrated behavior

The shared own-check diagnostic uses the new `sales.food.check-kitchen.read` v1
identity. It returns check detail and whole-order unsent observation from one
protected Master cut. Legacy FOOD query bytes/result schema remain unchanged.
The client prefers the advertised diagnostic, validates exact order/revision and
page-consistent counts, and does not fall back after a failed advertised read.
UNKNOWN and missing observations do not establish capability; NO_UNSENT_WORK
means zero current work, including an empty check, never future kitchen support.

English/Arabic notices explain blocked unpaid drafts without losing authorized
Draft/Add. Known-unavailable unsent work suppresses fresh Send/BeginCollection
forms and is checked again during Send/SendReserved/BeginCollection staging.
The Master independently retains its command admission gates. Current original
money evidence, issued-only collection and existing obligations remain separate;
no automatic refund, stock release or fictional rollback is introduced.

The observation is part of the existing private page, not a second cache.
Existing controller refresh, navigation, permission/session-loss and late-reply
retirement therefore apply without adding another lifecycle or authority engine.

## Independent expectations and results

[Freeze](../../freezes/food-blocked-unpaid-state-v1/FREEZE.md),
[24 cases](../../freezes/food-blocked-unpaid-state-v1/cases.md),
[synthetic fixtures](../../freezes/food-blocked-unpaid-state-v1/fixtures.json)
and [whole-case status](case-status.csv) preserve the independent expectations.
The fixed production family contains 24 reset journeys plus fault/revocation
extensions. **All 24 whole cases and whole production journeys remain NOT_RUN.**
Bounded checks cannot qualify genuine Master/native SQLite/admitted RPC or
installed platform behavior.

Separate source review accepted the bounded implementation and empty-zero-work
correction with no unresolved concrete source defect. Review covered same-cut
current authority, unchanged legacy serializers, no failed-query fallback,
whole-order/page correlation, fresh gating, financial separation and existing
private-page/original lifecycle. Source review is not runtime acceptance.

### Executed regression checkpoint

**152 selected JVM methods passed**, zero failures/errors/skips: 85 app-gateway,
34 sales-store and 33 UI app methods. These are existing FOOD and source-continuity
regressions, not the new FBU harness or whole business acceptance.
[Exact executed methods](regression-method-results.csv).

```sh
./gradlew --no-daemon --max-workers=1 \
  :adapters:app-gateway:jvmTest --tests '*Food*' \
  :adapters:sales-store:jvmTest --tests '*Food*' \
  :ui:app:jvmTest \
  --tests '*FoodPricePreviewFrozen*' \
  --tests '*FoodServingQuantity*' \
  --tests '*FoodMenu*' \
  --tests '*FoodSourceContinuity*' \
  :adapters:app-gateway:compileAndroidMain --offline --console=plain
```

JDK21; exit0, BUILD SUCCESSFUL in 4m36s. The final production changes, including
empty NO_UNSENT_WORK validation, were compiled for JVM and affected Android
modules. Source base: `68064ebbe35b49091e51fd0e096abe28d749f892`; this record's
commit integrates the reviewed increment. No APK or native assertions ran.
### Executed independent assertion slices

**25 new JVM methods passed**, zero failures/errors/skips: six sales-store
codec/diagnostic methods, ten gateway controlled-reply methods and nine UI
notice/controller methods. [Exact methods, frozen-case mapping and assertion
boundaries](slice-method-results.csv). Separate harness review preceded execution;
the frozen inputs and expected outcomes were not changed.

```sh
./gradlew --no-daemon --max-workers=1 \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.foodblockedunpaidstatev1.*' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.foodblockedunpaidstatev1.*' \
  :ui:app:jvmTest --tests '*FoodBlockedUnpaidFrozen*' \
  --offline --console=plain
```

JDK21; exit0, BUILD SUCCESSFUL in 57s. The six new harness files were integrated
after the regression run; production was unchanged between the two runs.
These assertions use controlled DTO/client/presentation seams. They do not execute
real Master transactions, native persistence, admitted RPC, physical effects or
complete business journeys. **All 24 whole FBU cases remain NOT_RUN.**
[Review conclusions and limits](REVIEW.md).

## Correction and compatibility

Independent frozen input EMPTY_NO_UNSENT_WORK exposed an unnecessary
nonempty-only validation rule. Production wrapper/UI/gateway validation was
corrected to accept an exact empty check/count0 NO_UNSENT_WORK observation.
Frozen expected results were not changed. Actual real empty-draft adapters still
report UNAVAILABLE; null support remains UNKNOWN, not a positive capability.

## Remaining development and verification

Positive kitchen ownership/lifetime/delivery, route-less quotation and required
DELIVERY service-channel integration remain unfinished. Real Master/native
history, current permissions, persistence/RPC, retry/restart/races, stock/money
and backup-restoration workflows remain unverified. Official P2pKit's outstanding
physical-provenance/exact-session-closure requirement blocks dependent admitted
RPC integration; it is not bypassed. No new APK, Apple execution, Feature closure,
owner-ready prototype or production acceptance is established by this increment.
