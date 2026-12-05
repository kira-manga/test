# FOOD quotation wire types

Behavior-only clarification of the public quotation and proposed stored-body
contracts. This supplies field types and ordering, not test inputs, signatures,
expected test results or proof of native acquisition. Earlier freezes remain
unchanged; incompatible earlier fixture encodings remain unbound.

## Immutable quotation

`LocalFoodRecipeQuotationV1` serializes these fields in order, without a type
discriminator:

1. `quotationId`, `portionId` — UUIDs.
2. `activity`, `channel` — existing enum names (`RESTAURANT`/`CAFE` and
   `DINE_IN`/`COUNTER`/`TAKEAWAY`/`DELIVERY`).
3. `recipeId`, `recipeRevision`, `publicationId`, `outputSkuId`,
   `outputSkuRevision`, `choiceId`.
4. `modifierIds` — ordered UUID array; `description` — literal string.
5. `yieldQuantity`, `portionQuantity`, `pricingSkuId`.
6. `ingredients` — ordered array; each element has `componentId`, `skuId`,
   `skuRevision`, `quantityPerYield`, `requiredBaseQuantity`, in that order.
7. `routeKeys` — ordered symbolic UUID array, not branch station/route names.
8. `signedPublication` — literal canonical signed-publication JSON string.
9. `sources` — ordered array of objects with `kind`, `id`, `revision`, `digest`,
   `authorizedBy`, `signingKeyId`, `operationId`, in that order. Nullable defaults
   are emitted in stored FOOD JSON. Immutable quotation references require a
   signing key. FOOD publication references require the actual producing
   operation; catalog publication references have `operationId: null`.

All DomainId/OperationId values are canonical lowercase UUID strings. Revisions
are canonical nonnegative integer strings. A quantity object is ordered `unitId`,
`scaled`, `scale`: UUID, canonical signed integer string, numeric integer 0–6.
Digests are 64 lowercase hexadecimal characters of actual stored payload bytes.
Reference `revision` is the immutable row's storage generation, **not** the
published SKU/recipe definition revision. There is no second reference generation
or fixture-digest field. A fixture with distinct generation/revision values needs
an explicit separately frozen binding, not an implicit alias.

The quotation contains output SKU revision; `LocalFoodPortionSelectionV1` does
not. Selection fields remain `portionId`, `itemId`, `recipeId`,
`expectedRecipeRevision`, `choiceId`, `modifierIds`, `quantity`, `itemNote`,
`lineId`, `seatNote`. Default `itemNote` is emitted; default `lineId: null` and
default `seatNote: ""` are omitted. No generic `note` field exists. Service fields
are `channel`, nonblank literal `reference`, `seatNote` (default empty, emitted).

## Existing public construction constraints

These are compatibility constraints of the existing quotation/snapshot values,
not a new routing policy or a change to earlier frozen expectations.

- Quotation identity is the existing `recipe-quotation` identity of portion and
  publication; routed identity is `recipe-snapshot` of portion, publication and
  route version. For each, SHA-256 hashes UTF-8
  `ukkera.local-food/v1/<kind>/<slash-separated UUID values>`; the first 32 lowercase
  digest hex digits are grouped 8-4-4-4-12. Arbitrary quotation IDs are not valid.
- Description is nonblank, at most 323 characters, with no U+0000–U+001F or
  U+007F. Notes are separate fields; a literal LF is not a lawful description.
- Recipe, output and ingredient definition revisions are positive. Yield and
  portion use the same unit and scale and are positive. Each ingredient's per-yield
  and required quantities use the same unit and scale, are positive, and satisfy
  the exact per-yield × portion / yield ratio at that scale. Nonrepresentable
  fractional requirements refuse; inputs are not rounded or silently rescaled.
- Original references are distinct positive signed publication generations:
  exactly one `local.food.publication` for the quotation publication with its
  original operation, and `local.catalog.publication` references with null
  operation IDs. All original references have signing-key IDs.
- Routing references use `local.food.configuration-version`, positive storage
  generations, null signing-key IDs and operation IDs equal to version IDs. There
  is one chosen route version and one distinct station version per route. Modes
  use the existing `DISPLAY`/`PAPER` station delivery enum. These shapes do not
  authenticate a source or prove ownership.

Earlier fixtures conflicting with these existing public value constraints remain
unbound; they must not be silently edited or reported as successful projections.
A separately frozen lawful-value supplement may test a narrower boundary without
claiming to execute those earlier fixtures or native integration.

## Recipe publication signature boundary

`LocalSignedFoodRecipeV1` is ordered `definition`, `signingKeyId`, `signatureHex`.
`definition` is ordered `company`, `publicationId`, `recipeId`, `revision`,
`outputSkuId`, `outputSkuRevision`, `yieldQuantity`, `portionQuantity`, `choices`,
`active`. `company` is ordered `organizationId`, `companyId`.

A choice is ordered `id`, `names`, `modifierIds`, `ingredients`, `routeKeys`,
`pricingSkuId`; `names` is ordered `english`, `arabic`. Each ingredient definition is
ordered `componentId`, `skuId`, `skuRevision`, `quantityPerYield`. The signature
message is UTF-8 `ukkera.company-food-recipe/v1\n` followed by compact canonical
JSON for `definition`, with defaults emitted and the declared field ordering.
The detached Ed25519 signature is 128 lowercase hexadecimal characters.
The signed-publication string itself is compact JSON of the signed wrapper.
Fixture-only domain prefixes/envelopes are not interchangeable with this format.
Actual pinned company/key trust and original publication custody remain separate
requirements; valid fixture crypto cannot manufacture either.

## Proposed quotation storage

The portion kind remains exactly `sales.food.portion`; its new explicit schema
is `sales.food.portion/quotation-v1`. The immutable sidecar kind/schema are
`sales.food.recipe-quotation` / `sales.food.recipe-quotation/v1`.
Both initial envelope revisions are `"1"`; initial portion preparation revision
is `"0"`. The envelope revision tracks preparation revision plus one for the
portion, while the sidecar remains generation one. These distinctions never
permit a new body under an old routed schema. See
`LOCAL-FOOD-ROUTE-FREE-ADD.md` for outer framing, body order and atomic ownership.
This clarification does not enable the writer or advertise installation support.
