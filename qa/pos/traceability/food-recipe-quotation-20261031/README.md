# Route-free FOOD recipe quotation capture

31 October 2026. Additive prerequisite for [#28](https://github.com/ukkera/kmp-apps/issues/28)
and [Epic#6](https://github.com/ukkera/kmp-apps/issues/6), extending `86f0463`.
**Development incomplete; no route-less durable Add or fulfillment is enabled.**

## Implementation

Shared `LocalFoodRecipeQuotationV1` records original recipe/choice/ingredient facts,
exact quantities, signed symbolic route-key identities and immutable publication
references without branch route, warehouse or station fields. It has a separate
stable domain-separated ID and defensively copied read-only collections, including
serialization. Construction validates shape only; it does not establish a signature,
installation, permission or fulfillment grant.

Both real catalog adapters implement the explicit quotation-preparation port.
Current signed source capture and the existing pricing engine/provenance are reused;
caller selections are copied before suspended reads. Advisory, quotation and strict
routed preparations remain distinct. No saved profile, form3, sidecar/portion writes,
stock reservation/issue, kitchen task, collection or payment is introduced.
Existing routed snapshots, pricing and original/history contracts remain unchanged.

Separate source review found no blocking finding for this bounded capture stage.
Complete quotation custody and literal-original/current storage closure are still
required before saved Add can be enabled.

## Independent specifications and binding limits

- [Original v1](../../freezes/food-recipe-quotation-v1/README.md): 26 cases;
  content identity `787d3fd17389cbf6beec2192fe0fc5b9ce19397a7bb526c7eb5bd6403c6da2a9`.
- [Separate key-binding supplement](../../freezes/food-recipe-quotation-key-binding-v1/README.md):
  content identity `df1f4dc642cae470c56c2fee6e16de5bdde76fb5638f60d50cdde2b83e6c96be`.

The original fixture supplied route labels where public fields require DomainId UUIDs.
Its frozen bytes and literal expectations remain unchanged/UNBOUND. The independently
versioned supplement supplies only the explicit UUID subassertions; it is not a
retroactive pass. Constructor-only unit aliases and mandatory inert reference fields
are documented in the harness binding map, not presented as installed source authority.
The fixture's `"{}"` publication establishes shape only.

The original ordered selection names a commercial-line anchor absent from its
portion members. It is not remapped to claim successful source capture. Bounded
empty/duplicate/original-line null-with-no-read observations cannot identify a unique
refusal cause, qualify a legitimate loan or prove durable zero effects.

## Verification

Affected production compilation executed successfully:

```sh
./gradlew :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :adapters:catalog-store:compileKotlinJvm --console=plain
```

Separate harness review accepted the unchanged frozen inputs and bounded bindings.
**PASS:88 JVM methods, zero failures/errors/skips** on the production/harness sources
committed with this record:31 new quotation methods (25 original PUBLIC, three
separately frozen key-binding PUBLIC, three exact-input null/no-access guards)
and57 unchanged relevant FOOD regressions. Each guard exercised both actual adapters.

[Actual method outcomes](METHOD-RESULTS.csv), [case/subassertion map](TEST-MAP.csv)
and [constructor-only bindings/limits](BINDING-LIMITS.md) separate these observed
checks from unqualified whole cases. No complete original/supplemental case or
positive source/native/RPC journey is claimed. Expected values were not weakened.
Earlier source-specific advisory results remain preserved; the relevant57 methods
were actually rerun against this changed capture implementation.

```sh
./gradlew :adapters:catalog-store:jvmTest \
  --tests '*FoodRecipeQuotationFrozenPublicSlicesTest' \
  --tests '*FoodRecipeQuotationKeyBindingFrozenPublicSlicesTest' \
  --tests '*FoodRecipeQuotationFrozenEarlyRefusalSlicesTest' \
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

No new signed app/test assembly or native/platform execution was performed for
this capture increment. Android compilation is not installed/runtime evidence.

## Remaining scope

Positive authentic signed-source capture/pricing, complete selected publication
membership and genuine transaction lifetime remain unqualified. Real Master/current
permission checks, production SQLite/admitted RPC, zero effects, original/history,
retry/concurrency/cancellation/restart/fault/backup and native platform checks remain
UNBOUND or unexecuted. Compilation/public shape results are not whole-case acceptance.

Durable blocked-unpaid Add needs its additive stored profile, immutable sidecar,
explicit unbound portion, atomic original-price persistence, complete current/original
producer/resource closure and app integration. Later Send and whole-order collection
must genuinely bind/check routing and support without repricing or duplicate effects.
Owner/manual acceptance remains#61; central implementation and verification stay held.
