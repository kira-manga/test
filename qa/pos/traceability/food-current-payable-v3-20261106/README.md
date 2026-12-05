# Current unpaid FOOD V3 — 6 November 2026

Owners: [#28](https://github.com/ukkera/kmp-apps/issues/28),
[Epic #6](https://github.com/ukkera/kmp-apps/issues/6) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Source: the production/test changes committed with this record, based on
`bd079863d084b21ce25dc6becc5b8d7ea865252e`.

## Implemented and reviewed

- Additive `sales.food.check-kitchen.read/3` includes ordinary queued, preparing,
  ready and dine-in served portions in the current unpaid amount of an open,
  uncollected check. It sums the original saved item postings without repricing.
- Genuine never-sent cancellations are excluded; an eligible empty check is known
  zero. Financial, sent-cancellation/remedy and unsupported monetary states remain
  unavailable. The read does not collect money or mutate stock/preparation.
- The existing protected owner pipeline closes required whole-order price,
  portion, recipe/task and current-stock sources, including off-page members and
  otherwise unavailable-money cuts. Missing required history cannot become an
  accepting null. Current Master authorization remains mandatory.
- Production registration and the restricted `FOOD_CHECKS` profile include V3.
  Shared client selection is V3 → V2 → V1 → legacy before one request; failure,
  denial, malformed data or null never triggers fallback. Only decoded V3 enables
  prepared-work presentation. Earlier read/financial/storage formats are unchanged.
- Source and test reviews found no blocking defect. Fixed local profile membership
  is not peer negotiation or proof of admitted LAN operation.

Entry points: `FoodCurrentUnpaidPayable`, `LocalFoodReadHandler`,
`LocalFoodCheckKitchenReadHandlerV3`, `LocalBranchCommerceRegistry`,
`LocalMasterFoodCheckRpcKeysV1`, shared `foodRead` and `LocalFoodUiBody.Check`.
Paths are under `apps/pos/domain/sales`, `adapters/sales-store`,
`adapters/catalog-store`, `core/database`, `adapters/app-gateway` and `ui/app`.

## Frozen expectations

- [V3 cases and original fixtures](../../designs/food-current-payable-v3/cases.md):
  `FOOD-CURRENT-V3-CASES-1` / `FOOD-CURRENT-V3-FIXTURES-1`.
- [Posting-resolution variant](../../designs/food-current-payable-v3/posting-resolution-v1.0.0.cases.md):
  `FCP3-POSTING-1.0.0`, independently derived before execution from the
  [existing posting boundary](../../contracts/LOCAL-PRICING-POSTING-BOUNDARY.md).
  Configured prices, portions, batch boundaries and the original frozen files
  remain unchanged. MIX current/history become **19402/30802** EGP minor;
  ROUND net/tax/payable are **1325/187/1512**. These are synthetic expectations,
  not a change to pricing policy or legal tax qualification.
- The existing exact `FCRP-001` membership assertion is explicitly combined with
  `FCP3-009`: the old frozen read-key set plus only literal check-kitchen version 3.
  Exact set equality, commands/actions/procedures and exclusions remain checked.
  This is not an unchanged old-membership result.

## Automated verification

Selected FOOD JVM checks passed **57 methods**, including **39 new V3 methods**,
with zero failures, errors or skips in those methods:

| Module | Existing V2 | New V3 | Actual boundary |
|---|---:|---:|---|
| `domain:sales` | 5 | 13 | Actual pricing, stored posting round trips and pure unpaid amount/preparation behavior, including five posting-resolution methods. |
| `adapters:sales-store` | 4 | 6 | Real result codecs and compatibility/invalid-input checks, not native history admission. |
| `ui:app` | 4 | 8 | Shared UI models and formatting, not installed rendering or protected Master/RPC execution. |
| `adapters:catalog-store` | 1 | 1 | Actual registry/profile membership; not native authority or transport execution. |
| `adapters:app-gateway` | 4 | 11 | Actual shared selection/decoding/presentation over controlled protected responses; not admitted RPC or native source qualification. |

The domain selection used `:domain:sales:jvmTest`; the subsequent successful run
used `:adapters:sales-store:jvmTest` and `:ui:app:jvmTest`, each with
`--tests '*independent.foodcurrentpayablev2.*'` and
`--tests '*independent.foodcurrentpayablev3.*'`, under JDK 21.

The catalog and gateway selections used `:adapters:catalog-store:jvmTest` and
`:adapters:app-gateway:jvmTest` with the same V2/V3 filters. Shared
database/catalog/gateway JVM compilation passed. The gateway FOOD methods passed
within a broader 110-method command that failed one legacy supplier compatibility
test; that command was **not** an overall success. The supplier correction and
its focused rerun are recorded separately in the
[supplier record](../supplier-reference-v2-20261106/README.md).

Earlier interrupted commands and compiler failures remain preserved failures,
not extra passing results. Already-passed unchanged domain/store/UI selections
were not repeated. Affected Android production compilation subsequently passed
with `:apps:android:compileLocalTestingKotlin`. The native harness also compiled
with `:apps:android-runtime-tests:compileLocalTestingKotlin`, under JDK 21.
The first harness compilation exposed three invalid fixture `Code` constructor
calls and a missing enum import. Using the existing `Code.exact` factory and
public `NativeHistoryTableV2` import corrected those errors; separate review
confirmed that inputs and frozen assertions are unchanged. Neither compilation
task executes native tests or qualifies installed behavior.

The supporting tests distinguish actual pricing/stored-codec/pure preparation and
projection behavior from controlled response, lease, UI-model and formatter inputs.
The original MIX values retained in controlled tests do not prove a valid pricing
source. The 65,537-space negative establishes overlong malformed-input refusal,
not independent byte-bound enforcement. Translation substring checks are selected
copy smoke checks, not a complete localization oracle.

## Native cold fixture — source-reviewed, not run

The Android `ordinaryfoodcheckcoldv1` fixture now binds the selected Restaurant
or Café seed to the production setup, protected endpoint, actual owner close,
closed native census, fresh reopen/authentication and lookup-only original
recovery. It compares literal quantities, stock/tasks, original prices and current
amounts without reseeding or issuing a replacement mutation. The three selected
frozen assets are unchanged. [Scope, prerequisites and invocation arguments](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/ordinaryfoodcheckcoldv1/BINDING.md).

This is a bounded same-device backend leg, not a complete OFC-COLD-101 binding.
The independent closed and required **pre-close FOOD producer/source proofs**,
additional staff intent-journal integration, synchronization, production UI,
admitted LAN, crash and other-platform variants remain **UNBOUND**. Source review
corrected an erroneous fixture demand for a quoted-Add publication observation:
release-activation publication proof is not FOOD original-event/source proof.
Existing census/journal DATA do not supply either missing proof. No production
failure was reproduced, no dummy publication read was added, and the frozen proof
requirements remain unchanged. The fixture is source-reviewed and compiled, but
has not been executed; no native case, financial workflow or whole adjunct is
qualified by source review or compilation.

## Still required

- Genuine protected Master/Room/native-source and admitted-RPC execution, complete
  off-page/history faults, current authorization/revocation/concurrency and durable
  no-business-effect checks. No whole FCP3 case or runtime profile is qualified by
  supporting tests or compilation alone.
- Original recovery and actual close/reopen, process/network failure, native UI
  rendering, language/account transitions and supported-platform integrations.
- Ordinary FOOD cold fixtures use the separately selected
  [anchor-group identity variant](../../designs/ordinary-food-check-cold-v1/identity-only-v1.0.0.cases.md),
  not a silent substitution of original raw line UUIDs. The separately selected
  [catalog-coordinate variant](../../designs/ordinary-food-check-cold-v1/catalog-coordinate-v1.0.0.cases.md)
  pins CompanyCatalog release 5 separately from each actual quotation cursor.
  These are the fixture's selected bindings, not native execution qualification.
  The extended supplier-reference workload remains a separate prerequisite in
  #59; original cases stay unexecuted.
- Deferred device execution: [#63](https://github.com/ukkera/kmp-apps/issues/63).
  Owner acceptance: [#61](https://github.com/ukkera/kmp-apps/issues/61).
  The later [signed Android pair at `0df3e184`](../supplier-reference-v2-20261106/README.md#android-packaging-checkpoint)
  includes this source and the bounded fixture. It supplies no installed result,
  complete restaurant/café workflow or production-readiness claim. Central work remains held.
