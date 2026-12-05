# FOOD quotation immutable and literal-original source verification

Shared prerequisite for [#28](https://github.com/ukkera/kmp-apps/issues/28) and
[#6](https://github.com/ukkera/kmp-apps/issues/6). Development remains incomplete;
owner acceptance is separate in #61. Central implementation and verification held.

## Implemented boundary

Both actual catalog adapters implement the mandatory
`TransactionFoodRecipeQuotationVerificationSourceV1` port. Immutable checks match
canonical signed recipe facts, ordered quotation projection and complete selected
SKU publications/dimensions. Literal-original checks use the original cursor,
current and immutable source records, original recorded-time pricing, exact quote
bytes/provenance and source resources. They do not replace sources with current
recipes, prices or branch routing. Quotation-only publication dependencies were
added; existing routed original verifiers remain unchanged.

Separate source review found no blocking defect in this bounded increment.
Resource parity is inspection evidence, not executed native qualification.

## Actual verification

The integrated source cut for this record includes the mandatory verification
methods and the inactive storage representation. Separate source/harness review
accepted their bounded scopes.

```sh
./gradlew :adapters:sales-store:compileAndroidMain \
  :adapters:catalog-store:compileAndroidMain \
  :adapters:catalog-store:jvmTest \
  --tests '*FoodRecipeQuotationVerificationBindingV1Test' \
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
  --tests '*FoodServingQuantityFrozenContractSlicesTest' --console=plain
```

**PASS:104 JVM methods; zero failures/errors/skips**, in 2m43s:16 new
public-format/Ed25519/type/structural variants plus88 unchanged quotation/FOOD
regressions. Affected sales/catalog Android and JVM compilation passed. The new
16 methods call real codecs, the production JVM verifier with synthetic public
pins, and public quotation construction. **None calls the three mandatory source
verification methods.** They do not qualify installed trust, native sources,
literal-original pricing/resources or durable Add. The earlier88 results remain
source-specific; their rerun here adds regression evidence, not new business cases.

An earlier build of the three verification files, **before the storage additions**,
succeeded for catalog JVM and signed app/standalone-test assembly. Matching single
API24-compatible signers, minSdk24, packages/runner, nondebuggable target, x86_64
libraries and unchanged frozen retail asset bytes were checked. The resulting
pair installed once on a fresh stable API24 runtime, but package AOT reached its
180-second host bound with guest completion unknown. Baseline instrumentation was
**NOT_RUN**. This supplies no new startup/enrollment/phase/caller or POS result;
see [Android runtime record](../android-api24-compatibility-20261031/README.md).
That APK does not represent or verify the later storage additions.

## Inactive quotation storage

Explicit `RECIPE_QUOTATION` and `QUOTED_PORTION` bodies, isolated strict
schema/kind/generation/canonical UTF-8 codec and structural order/portion/sidecar/
batch comparison are present. The codec retains the28,672-byte ceiling and admits
only unbound NOT_SENT0 or terminal pre-send cancellation1. Pair comparison checks
complete expected price bytes, ordered provenance and quotation bytes.

**No registration, discovery, writable kind, resource derivation, stored
reader/writer or durable Add is enabled.** The generic old validator refuses
these bodies; the new helpers are uncalled. Compilation is established above;
the separate focused storage run below verifies representation only, not the
mandatory source methods or business Add.

```sh
./gradlew :adapters:sales-store:jvmTest \
  --tests '*FoodRouteFreeAddStoredCodecTest' \
  --tests '*EmptyFoodDraftFrozenStorageSlicesTest' --console=plain
```

**PASS:34 JVM methods; zero failures/errors/skips**, in35s:28 new independently
specified C10–C14 stored-codec methods plus six unchanged empty-draft storage
regressions. The new harness preserves exact golden bytes, omitted defaults,
schema exclusivity, canonical UTF-8/Unicode and28,672/28,673-byte boundaries.
Its28 methods cover43 codec invocations (three positive fixtures and40 refusals),
not43 passing business cases. Baseline construction occurs outside refusal catches;
VM/linkage errors are not accepted as a successful refusal.

This is execution against the real isolated production codec, not a database,
source-verifier, Master, native or RPC workflow. No whole route-free Add case is
passed. The persisted-order generation0/native order0→1 premises and all genuine
source/current/original custody, complete effects, retry/restart/fault/backup and
physical ingress obligations remain UNBOUND/NOT_RUN. Frozen expectations are
unchanged.

## Frozen expectations and binding limits

[Original verification specification](../../freezes/food-recipe-quotation-original-v1/README.md):
18 families /275 explicit variants, freeze
`6ce5f846b458880e9e27d5fce88f5912506afcc829353769079c22d29a82f8c9`.
All remain **NOT_RUN/UNBOUND**. The fixture uses its own signing envelope/domain;
its reference generation/definition revision/fixture digests do not establish the
actual stored-row representation. No original fixture was re-signed, aliased or
reported as a source pass. Genuine original loans, original price/provenance,
native resources and production business-state observations require real binding.

[Public wire clarification](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md) supplies
actual type/encoding boundaries without changing old expectations. The separately frozen
[verification supplement](../../freezes/food-recipe-quotation-verification-binding-v1/README.md)
contains6 families/18 variants, identity
`8c9b6ab33eff8bf74ee098d4dc2fe4e428a2afd2d5b32ec571e9c6ab149304bf`.
FQVB-01–04's16 public variants passed; FQVB-05–06 remain **UNBOUND/NOT_RUN**,
without genuine normal-loan/persistence acquisition. Their signed choice names
project to `Synthetic serving / Synthetic serving`, while the frozen quotation
description is `Synthetic serving`; a later valid loan alone would not reach the
intended missing-row boundary. No earlier rejection is credited to that assertion.
No fixture was changed, re-signed or aliased. The supplement does not pass the
original275 variants or manufacture native authority.

[Route-free Add expectations](../../freezes/food-route-free-add-v1/README.md)
are separately frozen:75 cases, base identity
`0c586c149c5bc95af8d9d380dda1c3f798dd04cef4b94dab70cc8f4697f7a266`.
The additive [binding qualification](../../freezes/food-route-free-add-v1/binding-status-v1.1.json)
retains the unresolved persisted-order generation0 premise. A syntactic Revision0
is not proof of an existing saved order; business order0→1 cases remain UNBOUND.
C10–C14's stored-codec expectations are separate from that native/business gap.

## Still required

Durable route-free Add, explicit installation discovery, quotation sidecars and
unbound portion storage/current-original-native custody, full atomic writer/result
closure and later genuine Send/collection binding are not enabled by this source
increment. Actual Master authorization, production persistence/RPC, positive
source acquisition, restart/fault/backup and platform qualification remain missing.
No whole-case, Feature/Epic completion or owner-ready prototype is claimed.
