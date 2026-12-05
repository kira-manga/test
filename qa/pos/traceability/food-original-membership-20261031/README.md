# Original FOOD quotation membership

Bounded prerequisite for [#28](https://github.com/ukkera/kmp-apps/issues/28) /
[#6](https://github.com/ukkera/kmp-apps/issues/6), with automation in #42/#59.
The commit containing this record extends `711278b4b958270eb62208d99e648c7c5668af62`.
**Development incomplete; owner acceptance separate in #61; central held.**

## Implementation and review

Shared storage closes exact ordered original quotation/price membership across
actual quoted, mixed and all-routed sidecar-backed batches. Routed members must
retain every original quotation fact and source prefix, with a real preparation
transition. The existing all-quoted wrappers remain restrictive. Complete current
history now links every supplied sidecar exactly once, refusing partial batches
and orphans; legacy routed/no-sidecar history remains a separate path.

Separate source review found no bounded blocking defect. Separate frozen-to-harness
review confirmed literal inputs, independent amounts and unchanged expectations.
[Contract](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md) ·
[Frozen cases](../../freezes/food-original-quotation-membership-v1/README.md) ·
[Storage](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodQuotationStorage.kt) ·
[Current-history integration](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodCurrentHistory.kt).

## Actual automated results

**37 JVM methods passed, zero failures/errors/skips:** ten new membership methods,
six correspondence, seven routing-value, four current-payable codec and ten empty
check regressions. [Exact methods](RESULTS.csv) were extracted from fresh JUnit
`testcase.classname` fields, not shortened report filenames.

[Observed stages](VARIANTS.csv): **140 actual boundary calls**, nine accepted and
131 refused, each with immediate full input-preservation assertions. Nine separate
malformed candidates were refused by public construction before boundary entry;
their membership obligations remain **UNBOUND**, not PASS. FQM-006 therefore has
partial boundary coverage. [Case status](CASE-STATUS.csv).

The fixed economics are independently specified: two quantities of 1.50 at
EGP110.00 per unit, 16,500 minor units per member / 33,000 total. Canonical original
price bytes, complete provenance, original identities, ordered facts and actual
bodies remain unchanged. Synthetic signed bytes establish correspondence only,
not authenticity.

Ordinary JDK21 Gradle verification:

```text
:adapters:sales-store:compileKotlinJvm
:adapters:sales-store:compileAndroidMain
:adapters:sales-store:jvmTest
  --tests '*independent.foodoriginalquotationmembershipv1.*'
  --tests '*independent.foodoriginalroutingcorrespondencev1.*'
  --tests '*independent.foodroutingpreparationvaluesv2.*'
  --tests '*independent.foodcurrentpayablev2.*'
  --tests '*independent.foodemptycheckv1.*'
```

Production JVM/Android compilation ran successfully before harness execution;
the focused test task subsequently executed successfully. No full APK rebuild,
installed test, Apple build or production persistence/RPC run verified this increment.

## Remaining obligations

FQM-008 genuine current-history/native integration is **UNBOUND**. These methods
do not execute the complete current-history validator, original producer/source
custody, signed publication validation, persistence or admitted RPC. Original/current
loaders still require coherent mixed-sidecar integration and explicit genuine
observation/legacy classification; missing observation is not proved absence.

Native quotation conversion, atomic Send/whole-order BeginCollection, kitchen/
stock/collection effects, current Master authority, retries/concurrency/restart/
fault/backup and supported-platform workflows remain incomplete or unverified.
No writer, Send or collection hold is lifted; SendReserved remains pinned. No
Feature/Epic closure or owner-ready prototype follows from this structural result.
Official [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) remains open
for dependent protected remote serving; independent local development continues.
