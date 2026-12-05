# Fulfillment handover presentation: bounded public behavior

This is a public-behavior input for independent test design, not an implementation
description or an assertion that the application currently satisfies it. Original
fulfillment, money/stock, access and navigation requirements remain authoritative.
This bounded presentation scope does not remove courier, COD, retail release,
incident, remittance, delivery, preparation or full business verification duties.

## Intended shared surface

The existing Fulfillment workspace offers owner-scoped food handover, using
`LocalWorkflow.FULFILLMENT` and these selectors:

- `LocalFoodUiQuery.MyChecks(after)` — the current employee's eligible checks.
- `LocalFoodUiQuery.Check(orderId, afterPortionId)` — a selected owned check.
- `LocalFoodUiQuery.Collection(collectionId)` — its financial/responsibility view.

The shared `LocalWorkflowGateway.read(LocalWorkflowQuery)` result carries the
selected workspace/query and the current company, branch, actor and observed
source revision/time. It is presentation data, not authorization to mutate.
The original FOOD workspace remains a separate, wider presentation surface.

## Observable handover rules

- Offer `FOOD_SERVE` only for a qualifying owned dine-in portion. Ordinary dine-in
  service may precede collection, as required by the original specification.
- Offer `FOOD_PAID_PICKUP` only for a qualifying owned counter/takeaway portion
  with the required finalized paid state. Do not offer ordinary Pickup for a
  dine-in check, an unpaid/part-paid order or an already handed-over portion.
- A collection selector cannot establish a different order's service channel or
  use an obsolete order/collection relationship. Unavailable, inconsistent,
  unauthorized or no-longer-current source facts must not leave an actionable
  pickup form. Permission/session loss is not a successful empty result.
- Food menus, stations, incoming responsibility offers, payments, refunds and
  claims are not additional Fulfillment commands or selectors. Genuine owner
  reads are still protected; a fulfillment-only role is not private-order access.
- The selected action is explicit. Browsing, refresh, pagination, reentry and
  background/foreground changes do not dispatch a handover or any financial act.
  Original operation/actor/portion identities and unknown outcomes remain intact
  through authorized retry and result recovery; the master always reauthorizes.
- Session/company/branch changes clear private presentation and reject obsolete
  responses and callbacks. This does not discard unresolved original operations,
  close a drawer or stop the master as a side effect of leaving a human workspace.

## Verification layers

Independent specifications may distinguish bounded client/gateway presentation
assertions using controlled public responses from complete business E2E and
genuine master/persistence/admitted-RPC assertions. A passing presentation slice
does not establish its enclosing business case, database effect, stock/money
conservation, native authority or real-device acceptance. Preserve those broader
requirements and report missing concrete bindings rather than inventing a pass.
