# Route-free FOOD recipe quotation capture

**Additive contract prerequisite for #28; durable Add and fulfillment are not enabled by this contract.**

Authority: original `POS_OPERATIONAL_SPECIFICATION.md` §§3, 5, 6.1 and 8,
`POS_COMPANY_POLICIES_AND_CATALOG.md` §§1–3 and 8, and
`requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`. Existing routed V1 formats,
form1/form2 Add, current authorization and original recovery remain unchanged.

## Shared public facts

`com.ukkera.pos.sales.store.LocalFoodRecipeQuotationV1` is a serializable immutable
fact snapshot, not an RPC request, capability, signed grant or fulfillment promise.
It contains:

- `quotationId`, `portionId`, `activity`, `channel`;
- `recipeId`, `recipeRevision`, `publicationId`, `outputSkuId`, `outputSkuRevision`;
- `choiceId`, exact ordered `modifierIds`, description, yield and per-serving quantities,
  `pricingSkuId`, exact ordered selected ingredients and signed symbolic `routeKeys`;
- exact canonical signed recipe publication and selected immutable publication references.

It has **no** branch route version, warehouse, station, reservation, issue, task or
payment field. IDs, revisions and quantities use existing public types; ingredients
and references use `LocalFoodIngredientV1` and `LocalFoodSourceReferenceV1`.

`LocalFoodQuotationProfileV1.quotationId(portionId, publicationId)` is the existing
FOOD domain-separated SHA-256 ID convention with kind `recipe-quotation`: input
UTF-8 `ukkera.local-food/v1/recipe-quotation/{portion UUID}/{publication UUID}`;
first 32 lowercase digest hex digits grouped 8-4-4-4-12. It is stable for the same
portion/publication, distinguishes either changed identity, and does not reuse the
route-dependent execution snapshot identity. Identity does not establish authority.

Structural validity requires RESTAURANT/CAFE and DINE_IN/COUNTER/TAKEAWAY/DELIVERY,
positive recipe/output/ingredient revisions and quantities, equal yield/serving
unit and scale (existing Quantity scale 0–6 and signed Long scaled representation; quotation inputs strictly positive), 1–16 uniquely identified ingredient components, 0–16 unique modifiers,
1–4 unique signed symbolic route keys and 2–32 unique source kind/ID pairs.
Distinct component IDs may refer to the same SKU; component identity, not SKU identity, is unique.
Each ingredient's required base amount is exactly quantity-per-yield times serving
quantity divided by yield; unit/scale must match and no rounding, truncation or
overflow substitute is allowed. Description retains the existing nonblank 323-character
bound/control restriction (Unicode length as Kotlin string characters, no U+0000–U+001F or U+007F, no trimming). Signed publication retains the existing nonempty 16,384-byte
UTF-8 bound and must not accept invalid Unicode. These are shape checks, not signature
verification. The publication references contain exactly one `local.food.publication`
with the selected publication ID, signing key and original operation ID, and otherwise
only `local.catalog.publication` entries with signing keys, no operation ID and positive
stored revisions. Actual source verification must prove complete selected SKU membership.

## Authentic installed-source preparation

A separate `TransactionFoodRecipeQuotationSourceV1.prepareQuotation(view, activity,
service, catalogRevision, portions)` returns a nullable `PreparedFoodRecipeQuotationBatchV1`.
No accepting default exists. Input is the existing typed selection, not caller recipes
or prices. The preparation exposes scope, recovery resources and pure
`quote(batchId, observedAt): LocalFoodRecipeQuotationBatchV1`; that result exposes the
existing `PricingSnapshot`, exact ordered `quotations`, and existing price provenance.

The actual catalog implementation captures current cursor, signed current recipe
and matching immutable publication, exact selected output/choice/modifiers/quantity,
all selected signed SKU publications and dimensional facts, and authentic company/branch
pricing. For well-typed input, invalid batch grouping, absent current sources or incompatible selected recipe/SKU/choice facts return null. Structurally invalid input can fail construction before preparation. Corruption and signature/I/O/lifetime failures
remain failures rather than becoming normal source absence. Missing route/warehouse/
station/execution alone does not prevent capture. Signed symbolic route keys are retained.
All source reads finish inside the supplied loan. Captured lists and pricing facts must
not be changed by later edits to caller lists or later source data; pure quoting cannot
read the view again. All selections, notes and list order remain exact.

Pricing uses the existing engine and summed homogeneous commercial-line serving quantity,
current effective time/channel/tier/company/branch rules, tax and rounding. A two-serving
line with effective unit 11,000 has original payable 22,000 minor EGP; a new capture at
unit 14,000 has 28,000. Earlier preparations and saved original batches remain unchanged.
No new calculation, zero/partial price fallback or implicit reprice is introduced.

This preparation is a source port, **not** the protected operation entry point.
The Master must independently authorize actual saved work and settlement. Preparation
alone cannot write an order, quotation row, price batch, stock or money; it cannot make
Send or BeginCollection available. Later durable Add needs its own explicit installed
profile, atomic storage/original producer and compatible current/history reads. Later
binding must retain original economics/recipe facts and require genuine route/support;
those paths are outside this prerequisite and must not be advertised as implemented.

## Compatibility and verification boundaries

The existing `LocalFoodRecipeSnapshotV1` and saved routed formats/IDs/bytes are unchanged;
missing routing under an old schema remains invalid. New capture support does not enable
form3 or publish a new stored profile. No eager migration, SDK fork or central work.

Independent constructor/identity/source-preparation checks are distinct from production
Master/persistence/RPC/native tests. A fabricated authority or borrowed-view bypass is not
integration evidence. Missing authentic source fixtures remain UNBOUND, not PASS.
