# Local food handoff discovery — public behavior contract v1

Requirements/public-interface input for **independent test design**, not source,
implementation reasoning, execution evidence or a completion claim.

Authority: original operational specification §2, §6 and everyday cashier
workflows; original acceptance scenarios, company policies, domain blueprint and
test/quality plan. Those originals take precedence. Restaurants and cafés are
the focus of this additional contract; clothing/supermarket ownership and every
other original obligation remain required, not removed by this focus.

## Required business behavior

- A currently authenticated, authorized branch employee can discover eligible
  recipients for an order they may hand off. Identity, active account, current
  permissions, branch scope and current order/version must be respected.
  Station/delivery projections do not grant ordinary owner access.
- An addressed recipient can discover their pending incoming offers, inspect
  the limited responsibility information they are authorized to receive, and
  accept an original offer. Ordinary unrelated employees must not acquire order
  details by direct ID, pagination, stale state or cached UI.
- Offering is not accepting. The old owner remains responsible until atomic
  acceptance. Durable original request IDs, expected versions, duplicate/lost
  response recovery and audited history follow the original specification.
  Acceptance cannot produce two owners. Cancellation does not transfer ownership.
- Transfer does not relabel creator, prior cashier/payment actors or prior stock,
  money and fulfillment facts. Settled prior payments are not the same as a
  payment in progress: preserve the original specification's transfer and
  supervised-recovery rules, rather than banning all previously paid orders.
- Manager reassignment and ordinary recipient acceptance are distinct authorized
  paths. Directory visibility does not confer mutation authority. Permission,
  session or device changes must be enforced again when an operation occurs.
- Discovery, inspection, pagination, expired cursors and rejected requests must
  not mutate offers, ownership, payments, stock or business documents. Required
  read/access audit behavior is separate from those business effects.
- Durable pending offers and completed decisions survive process restart and
  local-only operation. A lost continuation requires a refresh, not recreating
  an offer or changing its identity. Existing valid persisted offers cannot be
  silently lost merely because discovery protocols evolve.

## Intended public discovery surface

This describes requests and observable responses only. It prescribes no storage
layout, algorithm, indexes, cryptographic construction or producer machinery.

- Request key: `sales.food.handoff-directory`, version `2`.
- `RECIPIENTS`: `orderId`, `expectedOrderRevision`, optional `after` employee ID.
  Response contains at most **20** recipient items and optional `nextRecipient`.
  A recipient item exposes employee ID, display label and account/policy revisions.
- `INCOMING`: optional opaque continuation (`phase`, `after`). Public encoding
  permits phases `INDEXED` or `LEGACY` and a 64-character lowercase hexadecimal
  handle. Clients must treat it as opaque, not infer business identity from it.
  Response contains at most **8** incoming items and optional `nextIncoming`.
  An incoming item exposes order/offer/from/recipient IDs, order storage revision,
  service/activity, portion count and offer timestamp, subject to current access.
- A response does not mix nonempty recipient and incoming lists. Returned IDs
  are unique within a page. Continuations must allow the authorized client to
  discover the complete eligible result at a stable state without duplicate or
  silently omitted business items. Empty intermediate pages do not imply final
  completion when a continuation is present.
- An unavailable result carries no recipient/incoming items or continuation.
  Public reason vocabulary is `TARGET_UNAVAILABLE`, `NOT_PRECOLLECTION`,
  `CAPACITY_REQUIRED`, `CURSOR_EXPIRED`. These labels are not permission to call an
  unmet original workflow complete: notably, a limitation on financial-bound
  orders does **not** satisfy the required previously-paid-order handoff behavior.
- Normal application journeys also offer recipient selection, incoming review,
  original Offer/Accept/Cancel and result recovery. Arabic/English, RTL,
  keyboard/touch navigation and explicit unavailable/recovery presentation remain
  subject to the original UI and accessibility requirements.

## Independent design boundary

Derive cases and expected outcomes from these behaviors and the allowed original
requirements only. Do not inspect implementation, diffs, reviews, implementation
tests, existing independent designs, logs or implementer discussions. Do not
infer how the application works. The lead has not supplied test cases or oracles.

Specify complete synthetic food fixtures independently: branch/activity, people,
roles, products/recipes/modifiers/prices/taxes/stock, service/order and financial
states actually needed by each case. Calculate numeric expected outcomes
independently. If an original requirement is ambiguous, state the owner question
and a proposed separately identified assumption; do not silently repair another
suite's fixture. Missing producer or execution capability is later an executor
blocker, not permission to change expected behavior.

Include business/E2E and actual-service/persistence integration layers. Distinguish
each platform/network/failure variant and every assertion's obligations. Local
portions of mixed cases remain local; central services are deferred, never passed.
Cases here are an additive versioned design, not amendments to any existing
frozen case. The lead must freeze the design before a separate executor uses it.
