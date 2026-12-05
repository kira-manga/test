# Original quotation membership across quoted and routed FOOD portions

Behavior-only structural boundary for #28/#6. This does not activate a binding
writer, Send, collection, kitchen support or RPC. Original operational specification
§§3,5–6 and12, [route-free Add](LOCAL-FOOD-ROUTE-FREE-ADD.md#later-physical-ingress),
[wire values](FOOD-RECIPE-QUOTATION-WIRE.md) and
[original routing](FOOD-QUOTATION-ORIGINAL-ROUTING.md) remain authoritative.

## Exact structural batch

`foodOriginalQuotationBatch(order, portions, quotations, priceBatch)` takes actual
stored FOOD envelopes and returns the original `LocalFoodRecipeQuotationBatchV1`.
`foodQuotationBatch(...)` remains an explicitly all-quoted, unpaid/open wrapper.
These are internal store boundaries, available to same-module tests; no new wire
field or database schema is introduced. Their successful return is structural
correspondence, never source/native custody or permission.

- Order, portions, sidecars and batch have the same branch scope and exact order/
  batch membership. The immutable batch is present in the order's batch IDs;
  every member is present in its portion IDs. The supplied portion and sidecar
  arrays have exactly one member per original price line, in that exact order.
  Duplicate, missing, extra, substituted or reordered members reject.
- Batch quote bytes and ordered price provenance are retained, never recalculated.
  Sidecar quotations match price-line and provenance portion IDs, quantity, selected
  pricing SKU, scope, commercial line, price revision and effective unit price.
  Complete quotation fields and ordered original references are retained, not
  regenerated from current menu/prices. Original sidecars are generation one;
  their operation ID equals the immutable batch's operation ID.
- Actual `QUOTED_PORTION` uses its explicit quotation schema. Its exact quotation
  ID, order/batch IDs and selected output/recipe/revision/choice/modifier set,
  quantity and commercial line agree with its sidecar and original price line.
  Initial preparation revision zero requires the same original operation as
  sidecar/batch. Existing quoted preparation constraints remain unchanged.
- Actual routed `PORTION` uses its existing routed schema. It is not synthesized
  into a quoted body. Its selected facts agree with sidecar and price line as
  above; its routed snapshot passes complete original-fact correspondence with
  that sidecar, including ordered original source prefix. A sidecar-backed routed
  member has preparation revision at least one: binding is an actual transition,
  not an initial quotation masquerading as routed work. Its later operation ID
  is not required to equal the earlier Add operation. Native before/after proof,
  raw note continuity and original transition ownership remain separate duties.
- Selection grouping rules remain in force: distinct preparation IDs and one
  member whose portion ID equals each shared commercial-line ID; members
  sharing a commercial line must have matching item/recipe/choice/modifiers/notes.
  Immutable quotation modifiers may have a different order from raw selection;
  existing selection-to-quotation comparison is by modifier set, not a new policy.
- If any member remains quoted, the order has no pending handoff, collection or
  close. All-routed batches may coexist with independently proved collection/
  closed state; this structural function alone proves no money/stock authority.
- Each input keeps its actual body, identity and bytes. No input is mutated. Any
  invalid relation fails, never returns null or a partial batch. Exception type
  and text are not contractual. Current source/pricing/RPC reads are not involved.

Stored envelope fields/body names and selection quantities are defined in the wire
and route-free Add contracts. Routed body fields are `orderId`, `selection`,
`priceBatchId`, `recipe`, `preparation`, then compatible optional `originalIssue`,
`financialCollectionId`, `normalizedIssue`; omitted defaults retain their existing
encoding. Value-only fixtures may use lawful synthetic IDs/signed bytes, but cannot
establish publication authenticity, keys, a literal original cut or actual writes.

## Complete current-history census

The actual current-history validator uses this join over complete original-backed
current FOOD rows. A batch with any sidecar, or any quoted member, must contain
exactly one correct sidecar for every member, whether all-quoted, mixed or
all-routed. All provided sidecars must be linked exactly once across all batches.
No orphan, duplicate-use, wrong order/batch or partial-sidecar batch is accepted.
A legacy all-routed batch with no sidecars retains its separate existing checks;
legacy absence must not be used to excuse an incomplete sidecar-backed batch.

The validator still requires all existing genuine writer/source/native proofs,
stock/financial/task memberships and exact writer census. This join does not
supply those proofs or weaken them. Current-read loaders and original Add/
cancellation producers remain all-quoted until their own coherent mixed source/
native integration is implemented. Writer activation is not part of this increment.

## Construction shape for structural test bindings

These are field/type declarations, not fixtures, pricing algorithms or test oracles.
The same-module constructor types are `FoodEnvelopeV1(scope,kind,id,revision,
operationId,body)` and `FoodBodyV1.Order/QuotedPortion/Portion/RecipeQuotation/
PriceBatch`. Canonical lowercase UUIDs and quantity/revision encodings remain as
in the wire contract. `Money(currency,minor)` uses integer minor units;
`UnitPrice(currency,amount)` uses an exact decimal **major-unit** amount, constructible
with `UnitPrice.parse(currency,text)`. `Currency.EGP` uses two minor digits.

- `ORDER` kind `sales.food.order`; routed/ordinary schema `sales.food.order/stock-v2`.
  Body fields: `creatorId`, `ownerId`, `activity`, `service`, `portionIds`, `batchIds`,
  `originalQuotedTotal`, then optional `handoff`, `financialCollectionId`,
  `closedByOperationId`, `deliveryDetails`. A handoff has `id,from,to,offeredAt`.
  `financialCollectionId` is a UUID and `closedByOperationId` an operation UUID.
  Defaults are null; the last three defaults are omitted. Ordinary nonempty orders
  have storage revision at least one, distinct portion IDs (1–32) and batch IDs
  (1–32), restaurant/café activity and nonnegative EGP total. Closed implies a
  collection and no handoff; a handoff's from is current owner, to differs.
  DELIVERY requires existing delivery details; other channels omit them.
- `PRICE_BATCH` kind `sales.food.price-batch`, schema `sales.food.price-batch/stock-v2`.
  Body fields are `orderId,quote,sources`. Storage revision is one; `quote` is the
  canonical string produced by `StoredPricingSnapshotCodec.encode(PricingSnapshot)`.
  `snapshotId` equals batch ID, snapshot revision is zero, currency is EGP and
  charges/discounts are empty for this boundary. `sources` is the ordered
  `LocalSalesPriceSourceV2` array, one per original price-line/portion.
- `LocalSalesPriceSourceV2` constructor fields, in order: `scope,lineId,portionId,
  skuId,companyPublicationId,companyPriceRuleId,companyPriceRevision,
  companyPriceDigest,companyUnitPrice,effectiveUnitPrice,policyEntryId,
  policyEntryRevision,policyPublicationId,policyEntryDigest,branchOverrideEventId,
  branchOverrideRevision`. Revisions are `Revision`, digest is `PayloadDigest`,
  unit prices are `UnitPrice`; all other fields are IDs/scope. The four policy
  fields are all absent or all present; override ID/revision occur together and
  require policy. Without an override, company/effective prices agree. These
  lawful shapes do not authenticate pricing source identity.
- Public `PricingProfiles.LINEAR_PROTECTED_V2` is a string constant with exact value
  `linear-protected-components-half-up-lr/v2`. A constructor descriptor naming
  `LINEAR_PROTECTED_V2` denotes that constant, not an alternative stored literal.
- `PricingSnapshot` exposes `snapshotId,revision,currency,profile,taxPostingPolicy,
  promotionResolution,discountLimits,beforeDiscountPayable,payable,
  exactBeforeDiscountPayable,exactPayable,lines,charges,components,discounts`.
  It is factory-only: the public `OperationalPricingEngine.calculate(PricingRequest)`
  can construct a valid stored fixture from independently specified resolved
  inputs; expected amounts must be specified independently, never derived by it.
  `PricingRequest(snapshotId,revision,currency,lines)` has default empty charges/
  adjustments, no discount limits, `PricingProfiles.LINEAR_PROTECTED_V2`, `PromotionResolution.NONE`
  and `OPERATIONAL_COMPONENT_ALLOCATION`. A `ResolvedPriceLine` has
  `lineId,portionId,priceRevision,quantity,unitPrice,inclusion,tax,discountLimits`;
  `TaxSnapshot(policyId,revision,categoryCode,rate)` uses an exact percentage rate.
  Lines in the stored snapshot carry those fields plus exact original/current
  item net and posted payable. Stored encoding schema version is one. Full fixture
  JSON need not be an oracle if independently chosen resolved inputs, original
  canonical retention and fixed independent amounts are the specified assertions.
- The public pricing inclusion values are `TaxInclusion.INCLUSIVE` and
  `TaxInclusion.EXCLUSIVE`. `TaxSnapshot.policyId` is `DomainId`, `revision` is
  `Revision`, `categoryCode` is a nonblank string of at most 128 characters, and
  `rate` is `PercentageRate`, constructible with `PercentageRate.parse(text)`.
  The rate denotes a percentage (not a fraction); `"0"` is exactly zero percent.
  Pricing accepts nonnegative tax rates. Synthetic policy IDs, revisions and
  category labels in a pure value fixture do not authenticate a tax policy or
  imply any fiscal treatment. The independent fixture must choose and freeze
  these inputs; these declarations supply no expected amount or tax authority.
- Routed `PORTION` kind `sales.food.portion`, schema `sales.food.portion/stock-v2`.
  Preparation fields use the route-free Add contract's existing field order;
  at least one preparation revision distinguishes sidecar-backed binding from
  initial revision-zero quoted work. A valid unissued routed state may be
  NOT_SENT with no issue/reservation/tasks/times. Issued transitions require their
  genuine issue/task rules and cannot be manufactured as structural custody.
  Portion storage revision always equals preparation revision plus one.
- `LocalFoodRecipeQuotationBatchV1(quote,quotations,priceSources)` returns the
  decoded original `PricingSnapshot`, ordered literal immutable quotations and
  ordered original `LocalSalesPriceSourceV2` values. All three are retained; no
  new quote or current-source access is performed by the membership helper.

## Verification limits

Pure structural cases and actual current-history integration are separate layers.
No mock original/native proof may qualify current-history or persistence/RPC.
Original immutable sidecars/economics, exact native conversion effects/resources,
Master authority, atomic ingress, retries/restart/fault/backup and supported
platforms remain required. SendReserved remains pinned; central work remains held.
