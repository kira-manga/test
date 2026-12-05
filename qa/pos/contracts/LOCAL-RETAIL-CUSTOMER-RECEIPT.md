# Local retail customer-receipt observations

## Scope and authority

This bounded increment records an authorized employee's explicit observation that
specified goods from a genuinely finalized same-branch retail sale reached the
customer at the counter. It is not a payment, stock issue, printed receipt,
courier handover, return decision or proof that a database observed a physical act.

Original authority: company policies §§5 and7; operational specification §§5,6,
8 and8.1; domain blueprint §§2.1–2.2,4.4,4.6 and5.2–5.4; RET-01/02/09/10/11/12/13.
All other local fulfillment/remedy requirements remain required. Unpaid exceptional
release, courier/delivery/COD, FOOD/service/pack fulfillment, corrections and
multi-date returned-quantity attribution are not completed by this increment.

## Public write contract

The new command is `sales.customer-receipt.write`, version1. A request contains
`saleId`, `expectedHeadRevision`, `receivedAt`, `receiptTimeZoneId`, `observation`
and `portions`. Each portion contains `portionId` and exact base-unit `quantity`.
The sole observation is `CUSTOMER_RECEIVED_AT_COUNTER`; the initial Egyptian
profile requires explicitly confirmed `Africa/Cairo`, as in setup §7 step1.
No device-default zone, caller-supplied producer/policy/authentication identity or
automatically inferred receipt time is accepted.

- The employee supplies the actual observed UTC receipt instant. This is retained
  as an employee attestation, separately from the Master commit instant. It must
  be at or after the genuine paid-retail Finalize instant and no later than the
  Master commit instant. Earlier unpaid releases need their separate evidence
  path; they must not be retimestamped to fit this profile.
- The exact observed time and zone are fixed before dispatch. Delayed dispatch,
  lost responses, retries and restart cannot replace them with the current time.
  A staff attestation is not a trusted client clock or automatic legal assessment.
- Original sold quantities and paid Finalize provenance are immutable receipt sources;
  later return-entitlement consumption must not rewrite them or make the original
  documentary receipt inaccessible solely because remaining rights changed.
- Only genuine normalized base-unit RETAIL originals are supported. Missing,
  corrupt, partial or unsupported original evidence is unavailable, not absence.
- Each request has1–32 distinct original portions sorted by canonical portion ID.
  Quantities must be positive and exactly match original unit and precision.
  Unknown portions, mismatched units/precision, overflow and cumulative receipt
  above original sold quantity refuse without business effects.
- A new sale-keyed head has revision0 before its first receipt. Each committed
  observation increments its head by one; its observed revision is independently
  compared at the authoritative transaction. Different operations with the same
  stale revision cannot both commit. Different IDs do not imply different physical
  handovers; staff must not create a new observation to recover a lost response.
- Store a separate immutable receipt event per accepted operation, preserving
  individual quantities/times/zones. A head's absence means no observation by this
  producer, not proof that goods were never received. No historical backfill.
- A head supports up to256 original portions and64 observation events. Request
  limit is8KiB; a stored aggregate is at most64KiB. Explicit capacity refusal must
  preserve every prior event, quantity and original operation. No evidence truncation.

The Master requires a separate current `CUSTOMER_RECEIPT_RECORD/PERFORM` grant,
bound to the original sale, observed head revision, operation and normalized
payload. The original collector is the ownership anchor; another employee needs
an explicit ANY_OWNER grant. Existing payment, handoff or return-lookup grants
do not imply this permission. No monetary ceiling or synthetic approval is used.
Current account/session/device/admission/policy and revocation are independently
enforced by the Master, including retries, stale clients and concurrent changes.

## Success, failure and recovery

Committed success returns the actual sale, event operation, new head revision,
original receivedAt/timezone and recordedAt. Success requires atomic durable
event/head/result/audit/outbox commit. It never changes stock, valuation, sale,
tenders, cash session, entitlement, return/refund or kitchen state.

Stable refusals distinguish revision conflict, unsupported/unavailable original,
invalid quantity, quantity exceeded, invalid observation time and capacity. Denied,
held, cancelled, unknown, missing or uncommitted responses are not success.
Replaying the original operation/body/actor yields its original committed result
without another event or changed receipt date. Reusing its identity with changed
content/actor conflicts. Original recovery requires current access; it never
instructs a second physical handover or silently creates a replacement operation.

## Protected read contract

The new query is `sales.customer-receipt.read`, version1. `Head(saleId)` exposes
the genuine original collector, paid Finalize instant and exact sold portion
quantities, alongside recorded cumulative quantities, head revision/event count
and latest event locator. A verified original with proved head absence returns
explicit `NotRecorded(original)`, allowing observed revision0; unavailable original
evidence or orphan/inconsistent head/event state must not take that path.
`Event(saleId, operationId)` exposes that exact immutable
observation and provenance needed for the receipt workflow, not unrestricted
payments, customer contacts, native credentials or another owner's live orders.
Own/ANY_OWNER `CUSTOMER_RECEIPT_RECORD/PERFORM` authorizes operational receipt reads;
limited documentary `RETURN_RECEIPT_LOOKUP/PERFORM` may read this receipt evidence.
Both queries select a closed access purpose: `RECORD` (default) or `RETURN_LOOKUP`.
This only selects the exact permission the Master must enforce; it grants nothing.
Denied RECORD reads never silently retry under a different permission.
Scope and current authorization are enforced before release. Missing head/event,
denied, malformed and unavailable are distinct; no zero/completed fallback.

## Required verification

### Shared application workflow

Paid-sale and authorized original-return-receipt pages link to actual counter
receipt observations. The head page shows original sold versus recorded receipt
quantities separately, with explicit no-observation wording and a bounded16-portion
page. Selecting an original portion opens a single-portion form only when the
current receipt-record permission/command/head capacity permit it. The form pins
sale/portion/unit/precision/head revision, requires a positive entered quantity,
an actual observed UTC time and explicit Cairo selection, with no automatic time
or zone confirmation. Other authorized documentary readers get read-only evidence.

Fresh staging rechecks the real head and original units without replacing the
observed CAS. The immutable original request is staged for separate submission;
original-operation recovery does not rebuild it from fresh dates/revisions. A
committed observation is labelled recorded evidence, not paid/fulfilled/qualified
return success. Rejected or mismatched results never display successful receipt.
Latest and explicitly identified historical observations remain inspectable.
English/Arabic labels distinguish observations, goods receipt and payment.
Orders/Checkout use the explicit RECORD purpose; the Returns receipt link and
receipt reads use RETURN_LOOKUP, with no recording editor. A denied RECORD read
never triggers documentary fallback. The existing search accepts
`customer-receipt:SALE` and `customer-receipt-event:SALE:ORIGINAL-OPERATION` for
bounded explicit original-ID inspection, not an unrestricted event roster.
Acknowledging a successful original observation may navigate to its exact immutable
event; it does not convert recorded evidence into an applied financial decision.
A success envelope must carry the canonical committed code as well as a matching
committed payload; inconsistent envelope/payload combinations are unavailable.

### Automated and owner checks

Independently derive/freeze positive, partial/multi-date, quantity/unit/boundary,
time/zone, original provenance, permission/revocation, duplicate/conflicting/concurrent,
lost-response/cancellation/retry, offline, termination/restart and backup/restore
checks. Exercise real production services/persistence/local communication for
integration obligations. A codec or controlled-port pass is not those obligations.
Preserve stock/money/entitlement values on both success and refusal. Owner/device
acceptance remains separate and unexecuted checks remain unverified.

This producer does not select a latest receipt date for an ambiguous partial return,
calculate14-/30-day deadlines, classify goods or install positive qualification.
Those are separate remaining requirements under #53; #31 owns fulfillment scope.
