# Route-independent FOOD advisory selection preview

**31 October 2026 — implemented; source-reviewed; behavioral verification incomplete.**

This increment extends `39f1653` under [#28](https://github.com/ukkera/kmp-apps/issues/28)
and [#6](https://github.com/ukkera/kmp-apps/issues/6). It is not Feature completion,
runtime qualification or owner acceptance. Central work stays held.

## Shared implementation

The installed catalog source now has an explicit advisory preparation port. It
captures current signed recipe/publication, SKU and selected ingredient/unit facts
and uses the existing price preparation and operational pricing engine. Advisory
pricing no longer requires a configured branch route, warehouse or station.
The immutable projection retains no borrowed transaction view.

The public `sales.food.selection-preview` v1 query, exact Create/Add bytes,
normalized request digest, target/owner/revision checks, Master authorization,
existing refusal codes and price-only reply remain unchanged. No order, saved
quote, stock reservation/issue, station task, payment or outbox is created.

Saved quotation still uses its original routed preparation. Its route/version,
warehouse/stations, immutable recipe sources, price provenance and original-history
verification remain unchanged. **Route-less durable Add is not implemented here**;
it needs an additive compatible stored contract, not fabricated route data.
Advisory success grants neither kitchen support nor collection permission.

Changed production boundaries, relative to `apps/pos`:

- `adapters/sales-store/.../LocalFoodContractV1.kt` — abstract advisory port.
- `adapters/catalog-store/.../LocalCatalogFoodSource.kt` — shared authentic capture
  and pricing, separate fulfillment prerequisites.
- `adapters/catalog-store/.../LocalCatalogSalesQuoteSource.kt` — actual source delegation.
- `adapters/sales-store/.../LocalFoodSelectionPreview.kt` — advisory-only preparation.
- `adapters/sales-store/.../LocalFoodSelectionGroups.kt` — equivalent commercial-line anchors.
- `adapters/sales-store/.../LocalSalesWire.kt` — preview-only formatting normalization; strict persisted decoder unchanged.

No platform-specific business implementation, database migration or SDK fork is added.

## Actual review and compilation

Separate source review accepted the four-file diff: authenticity, immutable capture,
Master authorization/delivery, grouped quantity/channel/time/tax pricing, saved routed
sources/resources and wire/persisted compatibility had no concrete source blocker.
This is source review, not proof of runtime behavior.

```sh
./gradlew :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain --console=plain
```

**PASS:** affected Android main compilation executed successfully. An earlier signed
assembly preceded the two follow-up corrections below and is not evidence for them.
After those corrections and the 57-method execution, both signed localTesting targets
were assembled successfully again on the source committed with this record:

```sh
./gradlew :apps:android:assembleLocalTesting \
  :apps:android-runtime-tests:assembleLocalTesting --console=plain
```

**PASS:** final corrected-source app/test assembly; valid matching single v2 signers,
package/runner/target, minSdk24, main nondebuggable/test debuggable, four expected native
ABIs and exact unchanged original retail assets. This is build/package evidence,
not startup, enrollment, business workflow or owner-ready qualification. Apple
execution was not performed.

## Verification and remaining work

[Independent version1 expectations](../../freezes/food-advisory-route-independent-v1/README.md)
freeze seven cases /40 named variants and four bounded slices. Their exact
`freeze.json` identity is
`f0c55817f20bc218c760d8ca7ddbb3ca0a9146748bd95ab4dfa4aa5bf3e12dda`.
Expectations were frozen before executable test wiring; their NOT_RUN records
remain preserved. Current outcomes belong in this execution record, not in the freeze.

### First focused execution and corrections

The first JVM invocation executed **16 catalog methods: 11 PASS, 5 FAIL**, zero
errors/skips. The 13 selected sales methods did not execute because Gradle stopped
at the catalog failure. Five new public checks failed at the same prerequisite:
`food.line.incompatible_portions`. The remaining three new constructor checks and
eight existing catalog regressions passed. This is not a full case pass.

The independently specified fixture uses an implicit first-serving anchor and an
explicit reference to that same commercial line from the second serving. Shared
grouping incorrectly compared the raw nullable IDs despite already grouping by
`commercialLineId`. The correction removes only that redundant comparison;
same-batch anchor, exact selection/notes/quantity and overflow guards remain.
No IDs, canonical bytes, list order or expected results are rewritten.

Source review separately identified fresh preview formatting whitespace being
rejected by the strict stored/mutation decoder. That whitespace assertion was
**not reached** before the grouping failure. The correction parses bounded original
JSON before comparing formatting-only canonical bytes and applies only to fresh
selection-preview normalization. Stored/history/mutation decoding remains strict;
blind pre-parse token compaction is not used.

### Corrected-source focused execution

**PASS: 57 JVM methods, zero failures/errors/skips** on the corrected application
and harness sources committed with this record: 30 new public methods (8 FAR,
22 FPN) and 27 selected unchanged regressions. Separate source and harness review
accepted the changes. The initial five failures remain preserved; frozen inputs
and expected results were not weakened.

[All 63 frozen variants](TEST-MAP.csv) distinguish passing bounded assertions from
unexecuted required whole acceptance. [The 57 actual method outcomes](METHOD-RESULTS.csv)
are extracted from JUnit results, not inferred from compilation or specification.
Neither genuine Available digests nor positive authentic source pricing, immutable
prepared capture, Master/SQLite/RPC or durable saved/history effects were exercised.
Those assertions remain UNBOUND; no complete case, Feature or Epic is closed.

```sh
./gradlew :adapters:catalog-store:jvmTest \
  --tests '*FoodAdvisoryFrozenPublicSlicesTest' \
  --tests '*FoodPreviewNormalizationSafetyFrozenPublicSlicesTest' \
  --tests '*FoodServingQuantityFrozenCatalogSlicesTest' \
  --tests '*FoodKitchenExecutionFrozenCatalogSlicesTest' \
  :adapters:sales-store:jvmTest \
  --tests '*FoodBlockedUnpaidFrozenDiagnosticSlicesTest' \
  --tests '*FoodKitchenExecutionFrozenDraftClassifierSlicesTest' \
  --tests '*FoodPricePreviewFrozenContractArithmeticSlicesTest' \
  --tests '*FoodServingQuantityFrozenContractSlicesTest' --continue --console=plain
```

Existing frozen FQP, GFA and FBU expectations
remain unchanged. [Supplemental normalization safety v1](../../freezes/food-preview-normalization-safety-v1/README.md)
is independently frozen as four cases /23 variants, identity
`549edef4a2cd4262cf114949dee0ba762f3a74131e497f7b3a146662eceb57dd`.
Its historical-formatting variant remains UNBOUND; no acceptance/refusal policy
was invented. The follow-up focused batch contains 30 new public methods and
27 selected unchanged regressions. Their bounded results are included in the 57-method total above.

A positive real-source binding needs a genuine owned endpoint/read loan containing
committed signed recipe, SKU/publication, catalog cursor and pricing state with its
actual retained producer evidence. Existing common source fixtures cannot supply
that binding. Synthetic authority placeholders or inaccessible constructor bypasses
are not native integration evidence.

Genuine Master/persistence/admitted-RPC, current authority/revocation, cancellation,
no-business-effects census, retry/restart/fault/backup and installed-platform behavior
remain unverified. Protected remote serving also depends on
[P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531).
Whole original scenarios, complete FOOD workflows and platform acceptance are not
passed by compilation or bounded test slices. Manual acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).

## Android diagnostic boundary

The pre-correction assembled pair was reserved for one further API24 retail-entry
diagnostic. The software runtime reached boot_completed=1, unlocked user and
responsive ADB/package-manager observations, but stopped before the required
stable samples after a SystemUI TIME_TICK broadcast ANR. **No APK was installed;
no retail test was invoked.** This is runtime-environment evidence, not an
application crash or result. Earlier successful native-key slices and earlier
incomplete retail self-SIG9 remain distinct source-specific outcomes.
