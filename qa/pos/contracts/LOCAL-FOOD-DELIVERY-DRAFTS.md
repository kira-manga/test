# Local FOOD delivery drafts and quoted items

Scope: #31/#28/#51, parent #6. This specifies the bounded delivery Draft/Add
portion of the original restaurant/café requirements and FKEX-01; it does not
complete dispatch, prepaid delivery, COD, courier custody, charges or remittance.
Original operational §§5–6, 9–11, domain blueprint §4 and PAY-08 remain required.
Central implementation and verification remain held.

## Current permitted workflow

An authorized current RESTAURANT/CAFE employee may explicitly save an empty
DELIVERY check with recipient, contact and address, then add quoted items under
the existing activity-protected flow. Assignment is required before operational
dispatch, not fabricated when saving an unpaid draft. Delivery is not TAKEAWAY.
Saving/adding creates no ingredient reservation/issue, kitchen job, collection
lock/attempt, payment instruction, cash or delivery fact. Current Master authority,
original identity, immutable existing quotes and exact recipe/channel routes remain
mandatory. Fresh delivery preparation/collection/instruction remains unavailable
until its actual execution and fulfillment prerequisites are implemented; route
configuration or positive kitchen support alone must not enable it.

The captured item quotation is not evidence that delivery charges/tax, final
fulfillment eligibility or payment have been resolved. Display this limitation.
Recorded money and original recovery retain their separate current authorization;
no automatic refund, release, deletion, rekeying or fictional rollback is implied.

## Metadata and public input

`deliveryDetails` is an optional object on the existing current empty-draft input:
`recipient`, `contact`, `address`. It is required exactly when service channel is
DELIVERY; it must be absent for other channels. Each is nonblank, valid Unicode,
with no ASCII control characters (U+0000–001F or U+007F). Technical string limits
are 160 UTF-16 code units for recipient/contact and 600 for address, within the
existing request/response byte limits. Contact is not restricted to E.164 or
phone-only. Preserve entered values; do not infer a customer account or normalize
another identity from them.

Current form2 exposes DELIVERY and the three conditional fields. The UI's scalar
field identities are FOOD_DELIVERY_RECIPIENT, FOOD_DELIVERY_CONTACT and
FOOD_DELIVERY_ADDRESS. It validates them before staging, but Master validation is
independent. Inapplicable fields cannot silently enter a non-delivery request.
Service `channel/reference/seatNote` remains labels-only. A missing DELIVERY
reference may use the allocated order ID as a neutral label; no extra user-entered
reference is mandatory. Never copy recipient/contact/address into kitchen-visible
service labels, item notes or seat notes. Old quoted Create is not a delivery entry.

Exact dedicated fields remain visible in explicit owner-private immutable-request
confirmation. Generic pending-operation cards show identity/status/recovery controls,
not delivery intake values; they must not erase the stored request or its review.

## Durable and current-read contract

The exact typed details persist with the owned order. Add preserves them, the
existing activity/service and historical item quotes. Original draft reconstruction
uses its saved details, not current form text. Duplicates and lost responses recover
one unchanged original rather than another order or replacement address.

The current own-check wrapper may include optional `delivery`:
`orderId`, `orderStorageRevision`, `details` (the three fields above). It accompanies
one protected current order cut; IDs/revision must exactly match the check.
A DELIVERY check requires this observation; other channels must not carry it.
Missing, malformed or mismatched delivery data is unavailable, not a usable check,
empty metadata or permission for a failed-read fallback. The client keeps it in the
existing private check page and retires it on current denial/session/attachment/
navigation changes. It must not restore another employee's stale details.

Legacy FOOD read/result fields remain unchanged; existing non-delivery serialized
bytes omit new nullable metadata. Owner-only delivery details do not enter station,
list, incoming handoff/responsibility or generic service projections. A new owner
uses a fresh authorized own-check read. Unsupported older clients may refuse new
delivery data; do not relax strict decoding, discard pending intents or promise
safe downgrade with new records. No Room migration is implied by this contract.

## Existing command and selector binding

The protected empty draft uses command `sales.food.stock` version 2. Its canonical
JSON payload is `{"type":"ACTIVITY_PROTECTED","request":{...}}`; request fields
are ordered `orderId`, `activity`, `service`, then non-null `deliveryDetails`.
`service` retains ordered labels-only fields `channel`, `reference`, `seatNote`.
`deliveryDetails` has ordered `recipient`, `contact`, `address`. Domain IDs are
canonical UUID strings; nullable new metadata is absent, never an emitted null.
This defines the public representation, not permission or a storage seed API.

The own-check diagnostic read key is `sales.food.check-kitchen.read` version 1.
Its selector remains `{"type":"ORDER","orderId":"<UUID>",
"afterPortionId":null,"limit":8}` at the root. Pagination IDs remain exact
selectors, not a merged current cut. The wrapper retains `food`, optional
`kitchen`, then optional `delivery`. Delivery observation fields are ordered
`orderId`, `orderStorageRevision`, `details`; revisions serialize as decimal
strings. Missing optional observations are omitted, not silently synthesized.

## Completion evidence

Require independently frozen tests, meaningful shared unit/production persistence
and RPC integration, original/canonical compatibility and privacy/recovery checks.
Bounded codecs, controlled replies and compilation alone do not complete #31.
Operational assignment/dispatch/delivered/failed states, actual collection/change/
remittance, delivery fees/tax/refunds and installed platform acceptance remain
separate unfinished requirements, not inferred from the draft.
