# Guarded quoted FOOD additions

Scope: #14/#28/#25/#50/#51. Supplements the original FOOD requirements and
`LOCAL-FOOD-ACTIVITY-AUTHORITY.md`; no original acceptance requirement is removed.

## Observable behavior

- Authorized restaurant/café staff can add a quoted selection to their unpaid
  check when only kitchen sending support is unavailable. The actual Master's
  current employee/session/device/permission and exact applied activity still
  govern admission. A client-supplied activity or cached capability is no authority.
- Addition uses the actual order's exact RESTAURANT/CAFE activity, existing owner,
  expected storage revision, service details and current authentic catalog/recipe
  selection. Quantity, preparation identities, notes and authoritative pricing
  retain their existing meanings. No reservation, stock issue, kitchen task,
  collection or cash effect occurs merely by saving an addition.
- The new bounded profile preserves the existing quoted recipe snapshot's real
  route/warehouse/station prerequisites. It does not claim support for a route-less
  quote. Broader draftable catalog evidence and kitchen/payment capability guards
  remain required separately.
- Missing/disabled/untrusted current activity source yields nonrecording
  `CURRENT_SOURCE_UNAVAILABLE` after current authorization/resource admission.
  Malformed or inconsistent retained evidence is not ordinary absence.

## Additive public representation

- `ACTIVITY_PROTECTED_ADD` under existing FOOD stock command v2 contains `request`
  with the existing quoted Add payload: order ID, expected order/catalog revisions
  and exact portion selections. It is not another wrapper, an arbitrary FOOD
  action, an empty-draft payload or a caller-provided activity certificate.
- Current FOOD_ADD form2 stages this representation for both empty and nonempty
  supported unpaid checks. Explicit legacy form1 retains its old canonical
  representation. A saved form version, payload, actor, operation identity and
  digest do not change on retry/reconstruction because capabilities changed.
- Fresh unprotected legacy Add routes cannot bypass current activity authority.
  Their already-recorded originals remain recoverable without retroactively
  requiring newly introduced activity evidence or restaging a new operation.
- New guarded originals retain the exact activity rows, claims and complete earlier
  activation original in addition to existing order, recipe and pricing lineage.
  Verification uses literal original sources, not today's activity configuration.
- Existing typed Add result, revision and follow-up semantics remain unchanged.
  No operation is dispatched by staging or by merely rendering a stored result.

### Public payload fields

The outer JSON discriminator field is `type`; current value is
`ACTIVITY_PROTECTED_ADD`. Its concrete `request` object fields are, in canonical
order, `orderId`, `expectedOrderRevision`, `expectedCatalogRevision`, `portions`.
IDs are canonical UUID strings; revisions encode as canonical nonnegative decimal
integer **JSON strings**, not numeric JSON tokens.
There is no nested request discriminator or activity field. A legacy normalized
stock Add uses outer `PREPARATION` and its polymorphic request discriminator `ADD`.
Legacy `sales.food.write` v1 keeps its existing `ADD` representation where selected.

Each portion has existing fields, in canonical order, `portionId`, `itemId`, `recipeId`,
`expectedRecipeRevision`, `choiceId`, `modifierIds`, `quantity`, `itemNote`,
and optional `lineId`/`seatNote`. `quantity` has, in canonical order, `unitId`,
`scaled`, `scale`: UUID string, canonical decimal integer JSON string, and a JSON
integer in 0–6 respectively. Empty `modifierIds` is `[]`; empty `itemNote` is `""`
and remains present. Null `lineId` and empty `seatNote` are omitted; nondefault
values are present after `itemNote` in the listed order.
One command contains 1–8 distinct preparation IDs; exact quantities are positive.
The existing optional commercial-line and seat-note compatibility rules remain
unchanged: each commercial line is anchored to a preparation ID present in the
same selection batch. Members of one line have the same explicit lineId, item,
recipe/version, choice, modifier set, per-serving quantity and item/seat notes.
The normalizing command codec enforces these selection bounds as well as wire
encoding. Public DTO serialization alone establishes field representation, not
normalizing acceptance or executable business admission. A successful typed Add
result is `food.order.added`; it is distinct
from the common committed-envelope code `committed` and does not itself prove a
Master commit when supplied only as renderer input. Guarded successful result
details name the exact saved order, actual recorded revision and selected portion
IDs in order; all added portions are NOT_SENT with null issue IDs. Matching
recorded rejection codes offer no follow-up. Mismatched codes or foreign/missing
details offer no follow-up or new operation. A renderer-input revision alone is
not independent evidence of an authoritative order revision.

Advisory preview accepts current Add form2 as well as legacy Add form1. Existing
Create remains form1. The preview does not stage an operation or authorize a
business commit, and preserves exact version/selection identity and invalidation.

## Verification boundary

Require independent frozen expectations, focused shared tests and genuine
Master/persistence/admitted-RPC workflow verification. Codec/client slices alone
do not establish stock/money consistency, permission races, restart durability
or complete original acceptance. Owner/manual acceptance is separate (#61).
Central implementation and verification remain held. Existing disable/draining
and original-result-disclosure policy questions remain unresolved.
