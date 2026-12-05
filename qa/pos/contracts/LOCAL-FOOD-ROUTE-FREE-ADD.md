# Durable route-free FOOD Add

**Required additive behavior for #28/#6; this document is not an implementation or verification claim.**
Authority remains the original operational specification §§3, 5–6 and 8, company
catalog requirements, the owner kitchen-availability directive, and current Master
security/original-recovery rules. All other FOOD, production and kit scope remains.

## Compatibility and admission

- New FOOD_ADD form3 selects `ACTIVITY_PROTECTED_QUOTED_ADD` under the existing
  normalized `sales.food.stock` v2 command. Its `request` is the existing concrete
  Add payload: exact order ID, expected order/catalog revisions and ordered
  portion selections. No caller recipe, price, routing, activity certificate or
  permission field is accepted. Existing selection bounds/grouping/encoding apply.
- Form1/form2, old discriminators, canonical bytes, saved operation IDs/digests,
  actor/result recovery and old route-less refusals are unchanged. No upgrade
  rewrites a pending operation or silently downgrades form3.
- The application selects form3 only with the explicitly registered quotation
  installation profile, `sales.food.quotation.profile` read v1, and normalized
  FOOD support. Preview success and old FOOD registration do not imply this profile.
  Installation discovery is not an activity, employee, stock or execution grant.
- The actual Master independently checks current session/device/permission,
  applied RESTAURANT/CAFE activity, exact order owner/revision, unpaid/open state,
  no pending handoff and complete protected resource admission in the same writer.
  Stale cached grants or a missed notification cannot authorize saving.

## Authentic capture and durable representation

Capture current cursor, authentic signed current recipe/matching immutable
publication, selected output/choice/modifiers/serving quantities, complete selected
SKU publications/dimensions and actual pricing through the explicit quotation
source. Missing branch routing, warehouse, station or kitchen delivery alone must
not prevent a valid authorized unpaid Add. Missing or incompatible selection/price
facts still refuse; corrupt/I/O/lifetime failures never become available defaults.

- Each immutable sidecar uses kind `sales.food.recipe-quotation`, schema
  `sales.food.recipe-quotation/v1`, generation1, and a `RECIPE_QUOTATION` body
  containing exact order ID, price-batch ID and `LocalFoodRecipeQuotationV1`.
  Its ID is the quotation's distinct portion/publication-derived identity.
- The current portion retains its existing aggregate identity but uses explicit
  schema `sales.food.portion/quotation-v1` and a `QUOTED_PORTION` body containing
  order, unchanged raw selection, price batch, quotation ID and preparation state.
  Initial preparation is NOT_SENT/revision0 with no reservation, issue, tasks,
  financial collection or fulfillment. An old routed schema cannot contain this body.
- Existing immutable PRICE_BATCH stores the exact price snapshot and ordered price
  provenance. Every ordered selection/quotation/price member must agree; distinct
  ingredient components sharing a SKU are not collapsed. All order memberships
  and original operation/actor references must be exact, with no orphan sidecars.
- New lines use the Add's original recorded time and current effective pricing.
  Earlier batches remain unchanged. Two servings at11,000 minor EGP cost22,000;
  later unit14,000 gives28,000 only to a new quotation, not the old saved line.
- One atomic settlement writes batch, all quotation/portion pairs, revised order,
  claims, result, audit/outbox and full resources. Eight portions require18 FOOD
  aggregate writes. No prefix may commit on failure. There are zero stock actions,
  reservations/issues, kitchen jobs, collections, attempts, cash or sale effects.

The typed successful result remains `food.order.added`, with exact order, recorded
revision and added portion IDs in input order. It is released only after real
settlement. Retrying/lost response/restart recovers that original result and price;
no rekey, reprice, extra quotation, extra portion or duplicated business effect.

## New stored wire boundary

The existing FOOD envelope remains ordered `scope`, `kind`, `id`, `revision`,
`operationId`, `body`. Scope fields are `organizationId`, `companyId`, `branchId`.
All IDs are canonical UUID strings; revisions use existing canonical integer
strings. New bodies have discriminator `type` first, then these fields in order:

- `RECIPE_QUOTATION`: `orderId`, `priceBatchId`, `quotation` (the existing public
  immutable quotation field names and value encodings).
- `QUOTED_PORTION`: `orderId`, `selection` (the unchanged concrete selection),
  `priceBatchId`, `quotationId`, `preparation`.

Initial preparation fields, in order, are `portionId`, `revision`=`"0"`,
`status`=`"NOT_SENT"`, `fulfillment`=`"NOT_HANDED_OVER"`, `tasks`=`[]`,
`reservationId`=`null`, `issueId`=`null`, `issueRevision`=`null`, `sentAt`=`null`,
`cancellationReasonId`=`null`, `cancellationRequestedAt`=`null`, `servedAt`=`null`.
Default `pickedUpAt` is omitted under the existing compatibility rule.
No financial/routing fields are added to these bodies. Stored encoding uses the
existing strict bounded FOOD JSON convention, maximum28,672 UTF-8 bytes;
unknown/missing/inconsistent fields, wrong schema/body pair, noncanonical stored
bytes and invalid Unicode refuse. No eager rewrite or new database table is needed.

## Original ownership and reads

Complete current/historical reads verify the immutable sidecar, exact portion/order/
batch memberships, signed references and genuine original producer. The original
Add verifier consumes literal original activity, cursor, recipe/SKU/publication/
pricing sources at original recorded time; it closes every write, prior row, claim,
result and resource with actual original/native ownership and zero physical effects.
A signature, DTO, inferred current view or source verification result alone cannot
supply that custody. Missing/corrupt/incompatible originals refuse without repair.

Own-check detail exposes existing description/quantity/notes/preparation and original
commercial totals, not recipe/signature/warehouse/stock internals. Same-cut kitchen
summaries count the complete order, including unbound NOT_SENT work beyond the page.
Unavailable binding/support is clearly blocked, not a Send/payment permission.
Unpaid pre-send cancellation keeps quotation and original economics and has no
physical effects. Unsupported unbound handoff/station actions refuse before effects;
these broader workflows remain required work, not silently removed requirements.

## Later physical ingress

Genuine normalized Send binds selected unbound work to current applicable routing
for the same still-applicable original recipe. Whole-order BeginCollection binds
and reserves all unsent work, including mixed routed/unbound portions, atomically
before locking money. Both require actual execution support/current authority/full
stock, retain original economics and close their actual source/producer/native joins.
Missing support/routing/stock leaves no bindings, reservations, tasks or money lock.

Binding copies original recipe facts and adds only genuine route/warehouse/station
facts into the existing strict routed snapshot. The immutable sidecar is never
rewritten. BeginCollection binding advances preparation/storage revision once but
keeps NOT_SENT and no issue/tasks. SendReserved uses the pinned routed allocation;
it cannot switch warehouses/routes or reprice after reservation/payment.
Original paid/unknown recovery remains distinct from fresh ingress availability;
unavailability cannot fabricate a refund, release, cancellation or rollback.

## Verification obligations

Independently freeze codec, structural, source and business scenarios. Execute real
production persistence/RPC and permission/concurrency/retry/cancellation/restart/
fault/backup checks with synthetic data. Binding or native fixture gaps stay explicit,
not passes. Public/codec/unit checks alone do not complete durable Add or the Feature.
Owner/device acceptance remains separate in #61; central work remains held.
