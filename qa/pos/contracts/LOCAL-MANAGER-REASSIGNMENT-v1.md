# Explicit manager reassignment of unpaid retail responsibility

Scope: #25, LF-ORDER-02 and the **unpaid retail portion** of original OWN-06.
Original operational ownership rules and full OWN-06 remain authoritative. Paid,
partially collected, unresolved-payment, food and supervised transfer workflows
are not removed; they remain separate incomplete development.

## Observable contract

- Existing `manager:ORDER_ID` stays strictly read-only. New explicit
  `reassign:ORDER_ID` is an Orders action page, not a cashier/payment route.
  It must not activate physical payment/refund controls or owner-edit actions.
- A separately installed target-bound `sales.order.reassignment` v1 read identifies
  supported current candidates. Existing stock v2 installation alone does not
  establish the new capability. No old-host, owner-read or legacy-handoff fallback.
- Only a proven normalized clothing/supermarket order with no collection, paid
  sale or live handoff is a candidate. Missing or damaged original source evidence
  never becomes an empty/default eligible order or a new quote. The read does not
  grant commit permission or predict a future successful mutation.
  "No collection" means no currently attached/live collection or unresolved
  physical lock. Fully resolved zero-payment history is not a permanent exclusion;
  its original actors and operation identities remain unchanged.
- A fresh explicit `REASSIGN_ORDER` request on `sales.collection.stock` v2 contains
  order ID, expected order revision, previous owner ID, distinct recipient ID,
  reason code and manager evidence ID/attested UTC time. Its stable operation ID
  and complete canonical bytes are durably staged before separate submission.
  Existing request variants/keys and historical encodings remain unchanged.
- Reason is mandatory, preserved exactly and bound to the operation/audit. The
  existing authorization reason-code format is 1–128 letters/digits/`._-`, without
  spaces. No constant event label, missing reason or lossy Unicode substitution
  replaces the manager's explicit reason. Attested time is not Master commit time.
- The Master independently enforces current interactive manager/session/device/
  policy authority for exact-target `ORDER_REASSIGN/PERFORM`. It checks current
  order revision/previous owner and genuine current enabled receiving eligibility,
  closing/capacity and recovery/physical fences in the committing transaction.
  Client hints, cached permissions, successful earlier reads and notifications
  cannot grant authority. The absent old owner need not be impersonated or logged in.
- Success changes only current order responsibility and the old/new work indexes
  atomically, with one order revision advance and immutable manager/prior-owner/
  recipient/reason/evidence audit. Original creator, complete stored pricing,
  selections/source references, stock demand, earlier payment actors and cash/
  drawer custody remain unchanged. No fake ordinary handoff acceptance is created.
- Stale/changed owner, wrong current permission/session/device, inactive/ineligible
  recipient, same owner/recipient, closing/capacity, live offer, collection/sale,
  uncertain physical outcome or missing original/history evidence cannot partially
  move responsibility. No accepting historical authority snapshot is permitted.
- Same original ID/body recovers the recorded result without repeating the transfer;
  conflicting content under that ID cannot become a new operation. Lost replies,
  cancellation, permission changes and restart preserve original request identity,
  uncertainty and already committed effects. A retry never becomes fresh preparation.

## Verification and retained scope

Independent requirements-only cases must freeze before execution. Controlled
page/domain/handler seams are unit evidence, not actual Master/native authority.
Real production transaction/persistence/history, duplicate/concurrency/revocation,
restart and admitted RPC checks remain required for development completion.
Unavailable automation is unverified, not manual acceptance or a passing result.

Original OWN-06 includes prior collected cash and broader supervised ownership;
this bounded path alone cannot pass the whole scenario or close #25. Owner/device/
peripheral acceptance stays separately in #61. Central implementation and
verification remain held.
