# Frozen case specification — FOOD quotation original v1

Execution: **NOT_RUN**. Binding: **UNBOUND**. Cases use `fixtures.json` without
changing their logical inputs, order, assertions or outcomes. The explicit
variant arrays there are the finite matrix; no extra implicit cross product is
claimed. Each variant starts from an isolated reset of the fixed original fixture.
Apply only its stated mutation/state/failure. Every case includes the zero-effect
oracle in the fixture, and genuine platform/RPC evidence remains separately required.

The stable `FQO-*` IDs are design case IDs. No original scenario or gate IDs were
assigned or invented. Original requirement section citations below are authoritative
business mappings, not claims that original scenario coverage has been executed.

Actions for the source methods:

- `requireHistoricalQuotation`: use a valid normal source loan and each fixed
  quotation; inspect signature/exact facts/member closure and forbidden reads.
- `requireOriginalHistoricalQuotation`: use literal original sources; require the
  exact immutable facts and complete original immutable resource set.
- `requireOriginalQuotation`: pass fixed activity/service/catalog revision, ordered
  typed selections and original quoted batch; rederive at `sources.recordedAt`.
- Preparation/pure quote comparisons use installed typed selection sources inside
  their loan, close the loan, then quote only from captured immutable facts.

Success means the documented comparison completes with the exact stated result;
it never means authority, saved Add, native custody, payment or whole integration.
Failure/refusal means no successful method result/resource set/normal absence or
new-price substitute. No exception class is invented where the public contract
only mandates a failure. Structural rejection and source rejection are reported
separately; constructor-only evidence cannot replace source/integration checks.

Before execution, retain the frozen hashes. During later binding record the actual
public types/encodings, actual source/native acquisition and tested revision without
editing the oracle. No accepting default, fake original constructor or borrowed
present-time view is an integration substitute. Native/RPC/old-format cases with
missing authentic bindings stay UNBOUND.

## FQO-01 — Exact immutable publication and selected facts

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Separate source verification port; Immutable recipe facts; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries.

Layer: BOUNDED_SOURCE_COMPARE. 2 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Both baseline quotations verify exact signed immutable facts. No source absence, current reprice or authority grant is returned. Original-historical returns the complete six logical immutable resources; the three ordered ingredient components remain distinct. Signature/fixture-format assertions remain unbound to the production format.

Variants: `normal-historical`, `literal-original-historical`.

Required binding gaps: G1, G2. Execution NOT_RUN; binding UNBOUND.

## FQO-02 — Signature, company and canonical publication equality

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Immutable recipe facts; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries.

Layer: BOUNDED_CRYPTO, BOUNDED_SOURCE_COMPARE. 8 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Every variant fails/refuses; no successful source verification or nullable normal-absence substitute. A valid signature for another company/key cannot replace the exact original publication/reference. A differently encoded quotation publication cannot replace exact source bytes.

Variants: `altered-signature-bit`, `altered-payload-without-resigning`, `valid-other-company-signature`, `valid-alternative-key-with-original-reference`, `missing-signature`, `signer-row-missing`, `same-key-material-cross-company-binding`, `canonical-publication-byte-difference`.

Required binding gaps: G1, G2. Execution NOT_RUN; binding UNBOUND.

## FQO-03 — Exact recipe and selected quotation facts

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Immutable recipe facts; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; FOOD-RECIPE-QUOTATION-KEY-IDENTITIES.md.

Layer: BOUNDED_SOURCE_COMPARE. 26 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Every altered quotation fails against the unchanged original recipe publication. Shape-valid alternatives must reach and fail immutable fact comparison; a shape rejection must be recorded separately and cannot be credited as that source comparison. Do not sort, trim, substitute or approximate.

Variants: `recipe-id`, `recipe-revision`, `publication-id`, `output-sku-id`, `output-sku-revision`, `choice-id`, `modifier-order`, `modifier-removed`, `modifier-added`, `description-trimmed`, `description-content`, `pricing-sku`, `yield-with-exact-recalculated-ingredients`, `per-serving-with-exact-recalculated-ingredients`, `route-key-order`, `route-key-removed`, `route-key-added`, `route-key-replaced`, `ingredient-order`, `ingredient-component-missing`, `ingredient-component-id`, `ingredient-sku-id`, `ingredient-sku-revision`, `ingredient-exact-altered-amount`, `ingredient-unit-with-matching-scale`, `ingredient-scale-with-exact-representation`.

Required binding gaps: G1, G2. Execution NOT_RUN; binding UNBOUND.

## FQO-04 — Complete and exact immutable reference closure

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Immutable recipe facts; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries.

Layer: BOUNDED_STRUCTURE, BOUNDED_SOURCE_COMPARE. 37 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Every variant refuses. Exactly one selected food publication carries its original producer operation; exactly the selected SKU catalog publications carry signing keys, positive stored revisions and no fabricated operation. All generations/digests/authors/key identities equal actual rows. Duplicates/extras/missing members never yield partial success.

Variants: `reference-0-generation`, `reference-0-row_fixture_sha256`, `reference-0-author_id`, `reference-0-signing_key_id`, `reference-1-generation`, `reference-1-row_fixture_sha256`, `reference-1-author_id`, `reference-1-signing_key_id`, `reference-2-generation`, `reference-2-row_fixture_sha256`, `reference-2-author_id`, `reference-2-signing_key_id`, `reference-3-generation`, `reference-3-row_fixture_sha256`, `reference-3-author_id`, `reference-3-signing_key_id`, `reference-4-generation`, `reference-4-row_fixture_sha256`, `reference-4-author_id`, `reference-4-signing_key_id`, `catalog-reference-1-fabricated-operation`, `catalog-reference-1-revision`, `catalog-reference-2-fabricated-operation`, `catalog-reference-2-revision`, `catalog-reference-3-fabricated-operation`, `catalog-reference-3-revision`, `catalog-reference-4-fabricated-operation`, `catalog-reference-4-revision`, `food-reference-operation`, `reference-0-missing`, `reference-1-missing`, `reference-2-missing`, `reference-3-missing`, `reference-4-missing`, `extra-unselected-catalog-reference`, `duplicate-kind-id-reference`, `wrong-reference-kind`.

Required binding gaps: G1, G2. Execution NOT_RUN; binding UNBOUND.

## FQO-05 — Selected SKU union and dimensional exactness

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Immutable recipe facts; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8.

Layer: BOUNDED_CRYPTO, BOUNDED_STRUCTURE, BOUNDED_SOURCE_COMPARE. 24 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Signed active original SKU revisions/unit/scale/tracking must agree with the selected recipe. The only positive variant retains both flour components. All signed negative SKU variants and nonexact/overflow/duplicate-component variants refuse; no partial references or rounded quantities. Validly signed fixture alternatives must preserve deliberate field differences through binding.

Variants: `28000000-0000-4000-8000-00000000001e:active`, `28000000-0000-4000-8000-00000000001e:sku_revision`, `28000000-0000-4000-8000-00000000001e:unit_id`, `28000000-0000-4000-8000-00000000001e:scale`, `28000000-0000-4000-8000-00000000001e:tracking`, `28000000-0000-4000-8000-00000000001f:active`, `28000000-0000-4000-8000-00000000001f:sku_revision`, `28000000-0000-4000-8000-00000000001f:unit_id`, `28000000-0000-4000-8000-00000000001f:scale`, `28000000-0000-4000-8000-00000000001f:tracking`, `28000000-0000-4000-8000-000000000020:active`, `28000000-0000-4000-8000-000000000020:sku_revision`, `28000000-0000-4000-8000-000000000020:unit_id`, `28000000-0000-4000-8000-000000000020:scale`, `28000000-0000-4000-8000-000000000020:tracking`, `28000000-0000-4000-8000-000000000021:active`, `28000000-0000-4000-8000-000000000021:sku_revision`, `28000000-0000-4000-8000-000000000021:unit_id`, `28000000-0000-4000-8000-000000000021:scale`, `28000000-0000-4000-8000-000000000021:tracking`, `shared-sku-components-positive`, `nonrepresentable-ingredient-division`, `signed-long-overflow`, `duplicate-component-id`.

Required binding gaps: G1, G2. Execution NOT_RUN; binding UNBOUND.

## FQO-06 — Immutable history ignores today replacements and routing

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Immutable recipe facts; Literal-original capture and economics; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; OWNER-FOOD-KITCHEN-AVAILABILITY.md.

Layer: BOUNDED_SOURCE_COMPARE. 14 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: The unchanged immutable original verifies in every variant. Original-historical still returns exactly the six fixture resources. Any read of today replacement/route/warehouse/station/price/employee-permission/stock/execution data fails this case. Source verification grants no protected operation permission.

Variants: `today-replacement-recipe-requireHistoricalQuotation`, `today-replacement-recipe-requireOriginalHistoricalQuotation`, `today-current-recipe-absent-requireHistoricalQuotation`, `today-current-recipe-absent-requireOriginalHistoricalQuotation`, `today-current-SKU-replaced-requireHistoricalQuotation`, `today-current-SKU-replaced-requireOriginalHistoricalQuotation`, `today-price-14000-requireHistoricalQuotation`, `today-price-14000-requireOriginalHistoricalQuotation`, `today-permission-revoked-requireHistoricalQuotation`, `today-permission-revoked-requireOriginalHistoricalQuotation`, `routing-and-stock-absent-requireHistoricalQuotation`, `routing-and-stock-absent-requireOriginalHistoricalQuotation`, `kitchen-read-would-fail-requireHistoricalQuotation`, `kitchen-read-would-fail-requireOriginalHistoricalQuotation`.

Required binding gaps: G1, G2. Execution NOT_RUN; binding UNBOUND.

## FQO-07 — Literal original cursor, recipe, SKU joins and pricing

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Literal-original capture and economics; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8.

Layer: BOUNDED_ORIGINAL_COMPARE. 2 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Original rederivation uses catalog revision 31 at 2026-10-30T12:00:00Z, exact original cursor/current recipe and four matching current SKU rows. Ordered quotations equal the supplied originals. The two servings price together: company quantity tier 10000, eligible branch override 11000, net/payable 22000 EGP minor, tax/discount/charges 0. Original snapshot bytes and price-source order equal the genuine original baseline. Return all 17 logical source resources, with actual native identity closure remaining unbound.

Variants: `baseline-original-recorded-time`, `same-original-after-today-replacement`.

Required binding gaps: G1, G2, G3, G4. Execution NOT_RUN; binding UNBOUND.

## FQO-08 — Literal joins cannot be repaired from current or immutable aliases

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Literal-original capture and economics; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries.

Layer: BOUNDED_ORIGINAL_COMPARE. 24 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Every absent/mismatched original cursor/current recipe/current SKU variant throws/refuses. Immutable publications alone, today aliases and the current cursor cannot repair literal-original joins. No nullable normal absence, reprice or inferred resource is accepted.

Variants: `original-cursor-missing`, `original-cursor-revision`, `original-cursor-company`, `original-cursor-branch`, `original-current-recipe-missing`, `original-current-recipe-id`, `original-current-recipe-revision`, `original-current-recipe-publication`, `original-current-sku-0-missing`, `original-current-sku-0-sku_revision`, `original-current-sku-0-publication_id`, `original-current-sku-0-active`, `original-current-sku-1-missing`, `original-current-sku-1-sku_revision`, `original-current-sku-1-publication_id`, `original-current-sku-1-active`, `original-current-sku-2-missing`, `original-current-sku-2-sku_revision`, `original-current-sku-2-publication_id`, `original-current-sku-2-active`, `original-current-sku-3-missing`, `original-current-sku-3-sku_revision`, `original-current-sku-3-publication_id`, `original-current-sku-3-active`.

Required binding gaps: G1, G2, G4. Execution NOT_RUN; binding UNBOUND.

## FQO-09 — Exact selection/order and same-batch commercial anchors

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Literal-original capture and economics; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries.

Layer: BOUNDED_STRUCTURE, BOUNDED_ORIGINAL_COMPARE. 11 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Every variant refuses the supplied baseline batch. A foreign anchor cannot establish a homogeneous line. Selection order and quotation order remain exact, each quantity/recipe/choice/modifier/portion identity agrees, and quote IDs use the fixed portion/publication convention. Do not infer prior portion/order custody merely from successful source comparison.

Variants: `foreign-commercial-anchor`, `reverse-selections-only`, `reverse-quotations-only`, `first-serving-quantity-only`, `heterogeneous-group-output`, `selected-recipe-revision`, `selected-choice`, `selected-modifier-order`, `quote-portion-id-only`, `quote-identity-only`, `quote-observed-time-only`.

Required binding gaps: G1, G2, G3, G4, G8. Execution NOT_RUN; binding UNBOUND.

## FQO-10 — Original-time economics, price provenance and exact bytes

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Literal-original capture and economics; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8.

Layer: BOUNDED_PRICE_COMPARE, BOUNDED_ORIGINAL_COMPARE. 15 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Only the explicitly positive fresh-capture comparison succeeds with payable 28000. All changes to the supplied original economics/provenance fail original validation. Missing original pricing never substitutes zero, partial price, company-only 20000, per-portion 24000 or today 28000. Fixed original total is 22000; exact snapshot bytes/source order remain relationally frozen until genuine encoding is bound.

Variants: `today-new-capture-positive`, `original-base-price-row-missing`, `original-branch-override-missing`, `original-price-activation-missing`, `original-tax-policy-missing`, `original-charge-policy-missing`, `branch-base-revision-mismatch`, `original-price-effective-time-ineligible`, `original-channel-ineligible`, `original-group-priced-per-portion`, `snapshot-current-reprice`, `snapshot-byte-only-difference`, `price-source-facts-order-only`, `price-source-fact-identity-only`, `original-tax-or-charge-substitution`.

Required binding gaps: G1, G2, G3, G4. Execution NOT_RUN; binding UNBOUND.

## FQO-11 — Every required original resource missing, corrupt or unreadable

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Separate source verification port; Immutable recipe facts; Literal-original capture and economics; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries.

Layer: BOUNDED_ORIGINAL_COMPARE. 69 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Each enumerated required-row failure throws/refuses with its source failure preserved as a failure. No success resource set, null-normal-absence result, accepting constructor/default, newly priced original or synthesized source resource. Zero business effects for all 69 variants.

Variants: `original-capture-fixture.catalog-current-cursor-28000000-0000-4000-8000-000000000064-missing`, `original-capture-fixture.catalog-current-cursor-28000000-0000-4000-8000-000000000064-corrupt-row`, `original-capture-fixture.catalog-current-cursor-28000000-0000-4000-8000-000000000064-source-IO-failure`, `original-capture-fixture.catalog-current-recipe-28000000-0000-4000-8000-000000000065-missing`, `original-capture-fixture.catalog-current-recipe-28000000-0000-4000-8000-000000000065-corrupt-row`, `original-capture-fixture.catalog-current-recipe-28000000-0000-4000-8000-000000000065-source-IO-failure`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000066-missing`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000066-corrupt-row`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000066-source-IO-failure`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000067-missing`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000067-corrupt-row`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000067-source-IO-failure`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000068-missing`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000068-corrupt-row`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000068-source-IO-failure`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000069-missing`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000069-corrupt-row`, `original-capture-fixture.catalog-current-sku-28000000-0000-4000-8000-000000000069-source-IO-failure`, `original-capture-local.food.publication-28000000-0000-4000-8000-00000000003c-missing`, `original-capture-local.food.publication-28000000-0000-4000-8000-00000000003c-corrupt-row`, `original-capture-local.food.publication-28000000-0000-4000-8000-00000000003c-source-IO-failure`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000046-missing`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000046-corrupt-row`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000046-source-IO-failure`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000047-missing`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000047-corrupt-row`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000047-source-IO-failure`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000048-missing`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000048-corrupt-row`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000048-source-IO-failure`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000049-missing`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000049-corrupt-row`, `original-capture-local.catalog.publication-28000000-0000-4000-8000-000000000049-source-IO-failure`, `original-capture-fixture.company-signing-key-28000000-0000-4000-8000-00000000005a-missing`, `original-capture-fixture.company-signing-key-28000000-0000-4000-8000-00000000005a-corrupt-row`, `original-capture-fixture.company-signing-key-28000000-0000-4000-8000-00000000005a-source-IO-failure`, `original-capture-fixture.company-price-context-28000000-0000-4000-8000-00000000006e-missing`, `original-capture-fixture.company-price-context-28000000-0000-4000-8000-00000000006e-corrupt-row`, `original-capture-fixture.company-price-context-28000000-0000-4000-8000-00000000006e-source-IO-failure`, `original-capture-fixture.branch-price-override-28000000-0000-4000-8000-00000000006f-missing`, `original-capture-fixture.branch-price-override-28000000-0000-4000-8000-00000000006f-corrupt-row`, `original-capture-fixture.branch-price-override-28000000-0000-4000-8000-00000000006f-source-IO-failure`, `original-capture-fixture.price-policy-activation-28000000-0000-4000-8000-000000000070-missing`, `original-capture-fixture.price-policy-activation-28000000-0000-4000-8000-000000000070-corrupt-row`, `original-capture-fixture.price-policy-activation-28000000-0000-4000-8000-000000000070-source-IO-failure`, `original-capture-fixture.tax-policy-28000000-0000-4000-8000-000000000071-missing`, `original-capture-fixture.tax-policy-28000000-0000-4000-8000-000000000071-corrupt-row`, `original-capture-fixture.tax-policy-28000000-0000-4000-8000-000000000071-source-IO-failure`, `original-capture-fixture.charge-policy-28000000-0000-4000-8000-000000000072-missing`, `original-capture-fixture.charge-policy-28000000-0000-4000-8000-000000000072-corrupt-row`, `original-capture-fixture.charge-policy-28000000-0000-4000-8000-000000000072-source-IO-failure`, `original-historical-local.food.publication-28000000-0000-4000-8000-00000000003c-missing`, `original-historical-local.food.publication-28000000-0000-4000-8000-00000000003c-corrupt-row`, `original-historical-local.food.publication-28000000-0000-4000-8000-00000000003c-source-IO-failure`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000046-missing`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000046-corrupt-row`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000046-source-IO-failure`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000047-missing`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000047-corrupt-row`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000047-source-IO-failure`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000048-missing`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000048-corrupt-row`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000048-source-IO-failure`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000049-missing`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000049-corrupt-row`, `original-historical-local.catalog.publication-28000000-0000-4000-8000-000000000049-source-IO-failure`, `original-historical-fixture.company-signing-key-28000000-0000-4000-8000-00000000005a-missing`, `original-historical-fixture.company-signing-key-28000000-0000-4000-8000-00000000005a-corrupt-row`, `original-historical-fixture.company-signing-key-28000000-0000-4000-8000-00000000005a-source-IO-failure`.

Required binding gaps: G1, G2, G3, G4. Execution NOT_RUN; binding UNBOUND.

## FQO-12 — Genuine source-loan lifetime and native original acquisition

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Separate source verification port; Verification boundaries; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; OWNER-DIRECTIVE.md — Test-design separation.

Layer: GENUINE_ORIGINAL_NATIVE_REQUIRED. 6 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Expired/wrong/substituted real original loans refuse before any credited original verification. Constructor-only or signature-only bounded comparisons are explicitly UNBOUND as integration, even if their comparison returns success. Actual ownership/lifetime evidence is required and not invented.

Variants: `expired-normal-loan`, `expired-original-loan`, `wrong-native-original-owner`, `borrowed-current-view-presented-as-original`, `constructed-original-data-only`, `signatures-without-original-loan`.

Required binding gaps: G2, G4, G5, G7. Execution NOT_RUN; binding UNBOUND.

## FQO-13 — Captured original facts survive edits and pure re-quotation

Sources: FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; FOOD-RECIPE-QUOTATION-ORIGINAL.md — Literal-original capture and economics; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8.

Layer: BOUNDED_PREPARATION_COMPARE. 7 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: After authentic preparation completes its loan, edits to caller/source lists/notes do not alter the captured facts. quote(same batchId, original observedAt) returns the original exact ordered capture and 22000; it performs zero source reads after the loan. The captured note remains No cutlery. No old-capture reprice or mutable-list alias.

Variants: `caller-modifier-list-edited`, `caller-selection-list-reversed`, `caller-note-edited`, `caller-ingredient-list-edited`, `caller-source-reference-list-edited`, `today-source-data-replaced`, `loan-closed-before-pure-requote`.

Required binding gaps: G1, G2, G3, G8. Execution NOT_RUN; binding UNBOUND.

## FQO-14 — Recovery resources include every actual original dependency

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Separate source verification port; Literal-original capture and economics; Verification boundaries.

Layer: BOUNDED_RESOURCE_COMPARE, GENUINE_ORIGINAL_NATIVE_REQUIRED. 3 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: The bounded fixture returns exact resource identities/generations/digests/authors/signing references: six for original-historical and seventeen for original capture. Genuine binding must prove complete actual read-dependency/native-resource closure. An incomplete or fabricated DTO resource list cannot pass integration. No route/warehouse/station/stock/payment resource is inferred.

Variants: `original-historical-six-resources`, `original-capture-seventeen-resources`, `shared-signing-dependency-deduplicated`.

Required binding gaps: G1, G2, G3, G4, G5. Execution NOT_RUN; binding UNBOUND.

## FQO-15 — Read-only success/refusal cannot write or authorize business work

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Separate source verification port; Literal-original capture and economics; Verification boundaries; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8; OWNER-FOOD-KITCHEN-AVAILABILITY.md.

Layer: BOUNDED_ZERO_EFFECTS, GENUINE_PERSISTENCE_REQUIRED. 6 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Before/after every business row and state is identical: order/portion/quotation/price batch/operation result/audit-outbox/stock reservation/issue/task/collection/payment/money effects each delta 0. Source success yields no authority grant and does not enable Send/BeginCollection. Separate Master protected operations must enforce current permission; source success cannot bypass them.

Variants: `historical-success`, `original-historical-success`, `original-capture-success`, `signature-failure`, `literal-original-fact-failure`, `current-operation-permission-revoked`.

Required binding gaps: G2, G4, G5, G7. Execution NOT_RUN; binding UNBOUND.

## FQO-16 — Old routed contracts and installed operation availability remain stable

Sources: FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; FOOD-RECIPE-QUOTATION-ORIGINAL.md — Verification boundaries.

Layer: GENUINE_COMPATIBILITY_REQUIRED. 5 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Old authenticated routed snapshot/original bytes and IDs stay byte-for-byte equal to their authoritative baseline. Old missing-routing facts remain invalid; existing form1/form2 refusals are unchanged. Source checks publish no new stored profile, enable no form3/durable Add and perform no eager migration. Missing old-format goldens remain UNBOUND.

Variants: `old-routed-valid-golden-bytes-preserved`, `old-routed-missing-route-still-invalid`, `existing-form1-refusal-unchanged`, `existing-form2-refusal-unchanged`, `no-form3-stored-profile-or-eager-migration`.

Required binding gaps: G4, G6, G7. Execution NOT_RUN; binding UNBOUND.

## FQO-17 — Actual production source/native original paths on each platform

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Verification boundaries; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; OWNER-DIRECTIVE.md — Test-design separation; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8.

Layer: GENUINE_ORIGINAL_NATIVE_REQUIRED, GENUINE_PERSISTENCE_REQUIRED. 10 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Using actual production installed catalog/signing/pricing and real native durable original acquisition, the fixed logical fixture verifies the proper boundary; original capture retains 22000 and complete actual recovery resources after today replacement. Preserve every logical input and rejection oracle. Synthetic signing/DTO/in-memory substitute does not pass this layer. Untested platform remains UNBOUND.

Variants: `Windows-normal-source-loan`, `Windows-literal-original-source-loan`, `macOS-normal-source-loan`, `macOS-literal-original-source-loan`, `Android-normal-source-loan`, `Android-literal-original-source-loan`, `iPhone-normal-source-loan`, `iPhone-literal-original-source-loan`, `iPad-normal-source-loan`, `iPad-literal-original-source-loan`.

Required binding gaps: G1, G2, G3, G4, G5. Execution NOT_RUN; binding UNBOUND.

## FQO-18 — Restart, offline, lost reply, concurrent replacement and cancellation

Sources: FOOD-RECIPE-QUOTATION-ORIGINAL.md — Verification boundaries; FOOD-RECIPE-QUOTATION.md — Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries; OWNER-DIRECTIVE.md — Test-design separation; POS_OPERATIONAL_SPECIFICATION.md §§3, 5, 6.1, 8, 10; POS_COMPANY_POLICIES_AND_CATALOG.md §§1–3, 6, 8.

Layer: GENUINE_PERSISTENCE_REQUIRED, GENUINE_LOCAL_RPC_REQUIRED. 6 explicit variants; each is listed with its complete mutation/state/failure in `fixtures.json` → `case_matrix`.

Input/action: reset the fixed original fixture, acquire the applicable source boundary, apply the named variant, call the assigned method/capture or perform the stated genuine recovery/compatibility action. Preserve exact selection order and same-batch anchor.

Observable expected result: Recovered genuine original capture is the exact original 22000 snapshot and ordered facts/resources. A race cannot mix today rows into original capture. Lost reply/retry/cancellation produces zero new business effects and no forged success/authority. Local disconnect keeps unavailable protected work unavailable. A production RPC binding is required where communication is asserted; no new endpoint is invented.

Variants: `durable-source-restart`, `central-internet-absent`, `local-client-disconnected`, `lost-local-response-and-retry`, `concurrent-current-publication-activation`, `original-source-read-cancellation`.

Required binding gaps: G2, G3, G4, G5, G7. Execution NOT_RUN; binding UNBOUND.

