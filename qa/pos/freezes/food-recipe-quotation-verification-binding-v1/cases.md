# Frozen public verification cases — v1

Execution **NOT_RUN**; binding **UNBOUND_BEFORE_EXECUTION**. Exactly six families
and eighteen named variants in `fixtures.json` form this finite specification.
Every full message/publication/quotation input is frozen before any application
execution. Reset the stated source fixture for each variant; apply no extra
implicit cross product. No original scenario/gate IDs are assigned or invented.

Sources: `FOOD-RECIPE-QUOTATION-WIRE.md` — Immutable quotation; Recipe publication
signature boundary. `FOOD-RECIPE-QUOTATION.md` — Shared public facts; Compatibility
and verification boundaries. `FOOD-RECIPE-QUOTATION-KEY-IDENTITIES.md` — DomainId
identities. `FOOD-RECIPE-QUOTATION-ORIGINAL.md` — Separate source verification port;
Immutable recipe facts; Verification boundaries. Original operational §§3, 5,
6.1, 8 and company/catalog §§1–3, 6, 8 preserve the stock/money/authority boundary.
Owner directives preserve mandatory independent freeze, genuine evidence and
kitchen-support requirements. This coverage does not assert all 141 scenarios.

All business effects are zero. Structural/type evidence, signature evidence and
missing-source evidence are reported separately. Crypto inputs contain no private
material and establish no native/original authority. Original loans and whole
positive source/native/persistence/RPC/price-resource verification remain unbound.

## FQVB-01 — Production recipe canonical bytes, signature and decoded facts

Layer: BOUNDED_PUBLIC_FORMAT_CRYPTO_FACT. Variants: 1.

Input/action: productionRecipeVector. Load exact frozen inputs and perform only the stated public boundary check.

Exact observable outcome: Use the exact LocalSignedFoodRecipeV1 definition/wrapper field ordering, defaults, quantity/revision encodings and production prefix. Signature verifies with the explicitly pinned synthetic raw public key. Canonical definition/wrapper/message bytes, definition facts and digest equal the frozen exact bytes. This establishes no actual company/key activation or native custody.

Finite variants: `valid-production-recipe-vector`.

Execution NOT_RUN; binding UNBOUND_BEFORE_EXECUTION. Missing authentic acquisition stays unbound.

## FQVB-02 — Production signature boundary rejects altered inputs

Layer: BOUNDED_PUBLIC_FORMAT_CRYPTO. Variants: 4.

Input/action: Each full signedPublication and pinnedVerificationKeyHex in the variants. Load exact frozen inputs and perform only the stated public boundary check.

Exact observable outcome: All four vectors refuse signature validation with the production message prefix and selected pinned key. No altered input is treated as the valid baseline. This is bounded signature comparison, not Master or native authority.

Finite variants: `signature-bit-changed`, `definition-amount-changed-without-signing`, `signature-for-another-domain`, `wrong-pinned-public-key`.

Execution NOT_RUN; binding UNBOUND_BEFORE_EXECUTION. Missing authentic acquisition stays unbound.

## FQVB-03 — Exact typed quotation JSON, reference fields and literal description

Layer: BOUNDED_PUBLIC_TYPE_FORMAT_FACT. Variants: 2.

Input/action: Full quotationJson strings in variants. Load exact frozen inputs and perform only the stated public boundary check.

Exact observable outcome: Reference revision is exactly the storage-generation string 17/21/22/23/24, distinct from published recipe/SKU revisions 7/3/8/9. Sources have exactly kind,id,revision,digest,authorizedBy,signingKeyId,operationId in that order; catalog operationId:null is emitted. No fixture envelope, secondary generation or fixture digest field is present.

Finite variants: `baseline-typed-quotation`, `literal-description-spaces`.

Execution NOT_RUN; binding UNBOUND_BEFORE_EXECUTION. Missing authentic acquisition stays unbound.

## FQVB-04 — Exact amounts, typed IDs and reference structure refuse malformed facts

Layer: BOUNDED_PUBLIC_TYPE_STRUCTURE_FACT. Variants: 9.

Input/action: Full quotationJson strings in variants. Load exact frozen inputs and perform only the stated public boundary check.

Exact observable outcome: All nine complete quotation inputs refuse the identified public type/structural boundary. A type/constructor/shape refusal is recorded only at that boundary, never credited as historical source comparison or native integration. No rounding/truncation, duplicate component/route identity, fabricated operation or zero required revision succeeds.

Finite variants: `required-amount-is-one-scaled-unit-high`, `ingredient-division-not-representable`, `duplicate-component-identity`, `duplicate-symbolic-route-identity`, `free-text-route-key`, `catalog-reference-fabricated-operation`, `food-reference-operation-missing`, `recipe-definition-revision-zero`, `catalog-storage-generation-zero`.

Execution NOT_RUN; binding UNBOUND_BEFORE_EXECUTION. Missing authentic acquisition stays unbound.

## FQVB-05 — Well-typed signed quotation refuses missing immutable publication

Layer: BOUNDED_NORMAL_SOURCE_MISSING_REFUSAL. Variants: 1.

Input/action: Baseline public typed quotation; absent rows; valid normal loan binding required. Load exact frozen inputs and perform only the stated public boundary check.

Exact observable outcome: Acquire an actually valid normal source loan through the supplied normal provider and invoke the actual historical verification source port. The referenced food publication at id/revision/digest is absent despite a correctly signed literal publication in the quotation. The literal publication cannot replace the actual source row. Invalid/unacquired/constructed-native loans cannot pass this test; unavailable valid binding remains UNBOUND.

Finite variants: `selected-food-publication-absent`.

Execution NOT_RUN; binding UNBOUND_BEFORE_EXECUTION. Missing authentic acquisition stays unbound.

## FQVB-06 — Missing-source refusal has zero business and authorization effects

Layer: BOUNDED_ZERO_EFFECTS_WITH_GENUINE_PERSISTENCE_UNBOUND. Variants: 1.

Input/action: FQVB-05 action and zeroEffects assertions. Load exact frozen inputs and perform only the stated public boundary check.

Exact observable outcome: For the missing-source action, no source verification success/grant/new profile/durable Add/Send/BeginCollection is returned or enabled. All order, portion, quotation, price batch, operation result, stock reservation/issue/task/balance, collection/payment/money and migration deltas are exactly zero. Actual persistence observation is UNBOUND until genuinely bound; merely having no persistence adapter is not passing persistence evidence.

Finite variants: `missing-source-refusal-effect-boundary`.

Execution NOT_RUN; binding UNBOUND_BEFORE_EXECUTION. Missing authentic acquisition stays unbound.

