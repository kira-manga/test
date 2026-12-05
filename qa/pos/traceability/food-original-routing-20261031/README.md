# Original FOOD quotation/routing correspondence

Bounded prerequisite for [#28](https://github.com/ukkera/kmp-apps/issues/28) /
[#6](https://github.com/ukkera/kmp-apps/issues/6), with automation in #42/#59.
**Development incomplete; owner acceptance separate in #61; central held.**
The source containing this record extends `6e247b54cf8a4f468b4caa278927092f95758000`.

## Implementation and review

The shared checker captures candidate collections before validating complete
original quotation/routing correspondence. Every original fact and ordered source
prefix must remain exact; the checked result is defensively retained.
Both actual catalog adapters implement a mandatory stronger source-verification
port, verify correspondence before suspended reads, then authenticate original
quotation and routing applicability on the same literal original cut. Returned
resources retain warehouse authority, source/version, station, stock and snapshot
aliases. No accepting default, repricing or borrowed source is introduced.

Separate source review found no in-scope blocking defect. Separate frozen-to-harness
review confirmed literal independent inputs and unchanged expected outcomes.
[Public contract](../../contracts/FOOD-QUOTATION-ORIGINAL-ROUTING.md) ·
[Frozen cases](../../freezes/food-original-routing-correspondence-v1/README.md) ·
[Shared checker](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/FoodRecipeRouting.kt).

## Actual automated results

**52 JVM methods passed, zero failures/errors/skips:** six new correspondence
methods, seven unchanged routing-value methods and 39 selected catalog
quotation/kitchen/serving regressions. [Executed methods](RESULTS.csv).
Fresh JUnit XML records the methods' full class names in `testcase.classname`;
report filenames and short suite names are not used to infer coverage.

[Observed correspondence stages](VARIANTS.csv): three lawful candidates accepted,
49 deltas rejected by the checker, and the armed capture-order assertion executed.
Nine other deltas were rejected by public construction before checker entry:
**their checker obligations remain UNBOUND, not PASS.** FORC-003/004/005 therefore
retain partial checker coverage. Aggregate method success does not erase that gap.
FORC-006 also passed its input/returned collection mutation assertions.

The coordinated ordinary Gradle batch completed successfully:

```text
:adapters:sales-store:jvmTest
  --tests '*independent.foodoriginalroutingcorrespondencev1.*'
  --tests '*independent.foodroutingpreparationvaluesv2.*'
:adapters:catalog-store:jvmTest
  --tests '*independent.foodrecipequotationv1.*'
  --tests '*independent.foodkitchenexecutionv1.*'
  --tests '*independent.foodservingquantityv1.*'
:adapters:app-gateway:compileAndroidMain
```

Affected sales/catalog/gateway Android compilation ran successfully. No full APK
assembly or Android runtime execution of this source increment was performed.
Earlier APK/runtime results remain tied to their own revisions.

## Remaining scope

FORC-N001/N002 genuine-source/native obligations remain **UNBOUND**. These methods
do not execute the mandatory catalog source port, genuine alias discovery,
persistence/RPC, stored sidecar/order/batch membership or native conversion.
Dummy signed bytes and IDs establish value correspondence only, not authenticity.

Mixed quoted/routed history, genuine atomic Send/whole-order BeginCollection,
kitchen/stock/collection effects, complete Master authority, restart/concurrency/
fault/backup and platform acceptance remain incomplete or unverified. Existing
writer/Send/collection holds are unchanged; SendReserved remains pinned.
Earlier incompatible freezes and their NOT_RUN/UNBOUND outcomes are preserved.
Official [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) remains an open
dependency for protected remote serving; independent local work continues.
