# FOOD quotation routing preparation

Bounded local increment for [#28](https://github.com/ukkera/kmp-apps/issues/28) /
[#6](https://github.com/ukkera/kmp-apps/issues/6), with automation in #42/#59.
**Development incomplete; owner acceptance remains separate in #61.** Central
implementation and verification remain held.

## Implemented boundary

The source containing this record extends `64a1870ffa75001b429da497a6be3e19330dcdd2`.
The shared read-only routing port and both actual catalog adapters authenticate
original saved quotation facts, then capture current route/warehouse/station
applicability without a new price, catalog cursor or replacement publication.
The immutable projection preserves every original scalar, ordered component,
modifier/source reference, exact quantity and signed-publication byte. Returned
resources include observed authority, warehouse authority, configuration versions,
stock, station and snapshot aliases. No borrowed read survives preparation.

The existing routed selection capture uses the same route-only helper, preserving
its previous reference order and resource union. Missing ordinary current
configuration is unavailable; missing immutable or dangling claimed sources,
corruption, I/O and expired-loan failures are not converted into acceptance.
Preparation grants no permission, native ownership, kitchen execution or stock.
Send and whole-order BeginCollection holds, stored schemas and RPC activation
remain unchanged. SendReserved remains pinned.

[Public contract](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md) ·
[Shared projection](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/FoodRecipeRouting.kt) ·
[Actual route helper](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalCatalogFoodRouting.kt).

A separate static Android diagnostic marks return from bootstrap retention before
company-state retention. Its catch covers logging only; deadlines, KDF, custody,
retention order and security checks are unchanged. This is not a runtime fix.
[Preserved Android outcomes](../android-api24-compatibility-20261031/README.md).

## Review and verification

Separate scoped source review found no blocking defect in the read-only routing
preparation, route extraction or diagnostic marker. Actual source/persistence/RPC
behavior remains unverified. The separate frozen-to-harness review preserved all
seven v2 cases, eight activity/channel pairs and14 rejection variants.

**46 focused JVM methods passed: seven new bounded value methods and39 selected
catalog quotation/kitchen/serving regressions; zero failures/errors/skips.**
[Exact executed methods](RESULTS.csv). The seven FRPV v2 value cases passed only
their explicitly bounded value assertions; no native/source authenticity follows.

The ordinary coordinated command selected:

```text
:adapters:sales-store:jvmTest --tests '*independent.foodroutingpreparationvaluesv2.*'
:adapters:catalog-store:jvmTest --tests '*independent.foodrecipequotationv1.*'
  --tests '*independent.foodkitchenexecutionv1.*' --tests '*independent.foodservingquantityv1.*'
:apps:android:assembleLocalTesting :apps:android-runtime-tests:assembleLocalTesting
```

The batch passed with affected JVM/Android compilation and signed Android
app/test assembly. Standard APK checks passed: both signatures verify with the
same single signer; both isolated packages declare minSdk24 and the application
is nondebuggable. Test-package output was reused by Gradle unchanged.

- Application APK SHA256: `6fc5a74d06cb5f1d812206e56f54ca15151538ed6ec2e7a2131edc699ed9885f`.
- Standalone test APK SHA256: `c16e85827426e017b8db4a6c1bb6270aa9dc6e5879385740af7955b7c170392a`.

No installation/runtime run of this pair is included in this checkpoint.
Compilation, packaging and bounded value/regression tests are not production
persistence/RPC, native setup/business/restart or owner acceptance.

## Frozen cases and limitations

- [Lawful values v2](../../freezes/food-routing-preparation-values-v2/README.md):
  seven FRPV cases, passed at the public value layer in this checkpoint. Dummy
  signatures/payloads test value preservation, not authentic publication or native producer ownership.
- [Preserved values v1](../../freezes/food-routing-preparation-values-v1/README.md):
  all seven NOT_RUN/UNBOUND. Its null authority references conflict with the public
  non-null reference type. v2 has independently specified lawful synthetic IDs;
  v1 is neither edited nor reported as executed.
- [Earlier preparation v1](../../freezes/food-routing-preparation-v1/README.md):
  24 cases remain NOT_RUN. Its positive value fixture conflicts with existing
  quotation identity, description and quantity-scale constraints. Genuine source
  adapter cases/resources/native fixtures remain UNBOUND.
- [Whole physical ingress](../../freezes/food-quotation-routing-v1/README.md):
  all24 cases remain NOT_RUN/UNBOUND.

Literal-original quotation-to-routing decision proof, mixed quoted/routed history
with immutable sidecars, genuine owned kitchen/native joins and atomic selected
Send/whole-order BeginCollection remain required. Current Master authorization,
real production persistence/admitted RPC, retry/concurrency/restart/fault/backup
and complete platform/owner workflows remain unverified. Official P2pKit
[#531](https://github.com/p2pKit/P2pKit/issues/531) remains open; no bypass or maintained
POS library fork is introduced. No Feature/Epic closure or owner-ready prototype
is established by this increment.
