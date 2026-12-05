# Empty FOOD status and bounded RETURN pending history — 31 October 2026

**Development incomplete; owner acceptance pending; central held.**
Source: base `e43960837f9dd158fda69119f4c220bdeef21c68` plus the production and
harness files introduced by this integration commit. No subsequent source change
is covered implicitly. Normal Gradle reports supplied the [method results](methods.csv).

## Integrated scope and review

- The [owner empty-check decision](../../requirements/OWNER-FOOD-EMPTY-KITCHEN-STATUS.md)
  is implemented in shared `LocalFoodCheckKitchenRead.kt`: an actual authorized
  check with zero unsent work reports `NO_UNSENT_WORK` before querying execution
  support. Nonempty/unbound/DELIVERY restrictions, current Master authorization,
  original evidence, result identity and compatible wire/storage formats remain.
- Shared RETURN production/history now attempts exact **no-source-equivalent
  PENDING** reconstruction using native BEFORE sale/quote/capture and initial
  entitlement originals, or proved absence. A persisted profile is not proof that
  historical source preparation returned null; byte/resource-equivalent pending
  metadata can match the same complete comparison. Positive qualification, Accept,
  additional-source/non-equivalent pending and advanced histories remain held.
- Source and independently frozen harness reviews accepted the bounded changes.
  Integration inspection corrected a missing database import before compilation;
  no security requirement or frozen expected outcome changed.

## Actual automated results

From `apps/pos`, JDK 21, cached dependencies:

```sh
./gradlew :adapters:sales-store:jvmTest :adapters:sales-store:compileAndroidMain --offline --console=plain
```

**PASS:** JVM/Android production compilation and 260 sales-store JVM methods,
zero failures/errors/skips, build exit 0. This includes 235 existing regressions,
23 new FOOD methods and two new RETURN assessment-field methods.

FOOD covers 55 supplied scalar status variants: 48 empty activity/channel/support
premises, two quoted, four issued/cancelled and one paid-reserved. Status comes
from the actual classifier; IDs/revisions/counts are separately supplied and
retained by actual public constructors/codecs. Fixed revisions 7/13/17/19/21
remain unchanged. V1/V2 consistency, invalid values and optional absence are
bounded public-value checks; invalid-count refusals do not isolate a single guard.
Synthetic support labels are not verified native installations.

RETURN RPH-V01/V02 verifies only the actual helper's PENDING/reason/review route
and returned source/date absence. Authorization, revisions 37/73, action/stage,
write/effects and original provenance are not inputs verified by that helper.

A separate focused run passed **24 app-gateway JVM methods**, zero failures/
errors/skips, build exit 0: four new shared-consumer methods plus 20 existing
empty-check, blocked-unpaid and current-payable regressions. The command was:

```sh
./gradlew :adapters:app-gateway:jvmTest --tests '*FoodEmptyKitchenStatusFrozenConsumerTest*' --tests '*FoodEmptyCheckFrozenGatewaySlicesTest*' --tests '*FoodBlockedUnpaidFrozenGatewaySlicesTest*' --tests '*FoodCurrentPayableFrozenGatewaySlicesTest*' --offline --console=plain
```

The visible-NOT_SENT/count-zero negative first decodes successfully, then refuses
in actual shared `foodRead`. Hidden count-two/empty-page and exact empty controls
retain their fields; nonzero work against a zero-member summary refuses at the
actual decoder/constructor boundary. These use controlled reply DTOs and existing
JVM test friendship only, not Master authentication or real communication.

Across the two runs: **29 new bounded methods + 255 existing regressions passed**.
They do not qualify complete endpoint, native history or persistence/RPC cases.

## Frozen acceptance and remaining work

- [FOOD freeze v1](../../freezes/food-empty-kitchen-status-v1/README.md): all 15
  whole FEKS endpoint/business cases remain NOT_RUN. Actual whole-order counting,
  authentic quotation/history closure, Master/persistence/admitted RPC, read
  passivity, stock/money/task effects, revocation/races/restart/fault/backup,
  application UI/localization and native/platform variants remain unverified.
- [RETURN freeze v1](../../freezes/return-pending-history-v1/README.md): all 14
  whole RPH cases remain UNBOUND/NOT_RUN; V03/V04 remain UNBOUND. Native original
  joins, durable original-result recovery, current authorization and business
  effect census did not run. Absent-receipt expected-entitlement revision binding
  is unresolved (G2); no sentinel is invented.
- Original 141 scenarios and all applicable requirements remain in the
  [requirement map](../../../../docs/pos/planning/REQUIREMENT-ISSUE-MAP.csv).
  Earlier FAQB/FQKO and other frozen outcomes are unchanged; these partial
  assertions do not complete an original scenario, Feature or Epic.
- No new APK, installed/native POS workflow or owner-ready build is established
  by this batch. Manual acceptance remains #61. Central implementation and
  verification remain held; official P2pKit callback-lifetime support #531
  remains an independent integration dependency.

Tracking: #28/#6 (FOOD), #53/#51/#27 (RETURN), #42/#59/#10 (verification).
