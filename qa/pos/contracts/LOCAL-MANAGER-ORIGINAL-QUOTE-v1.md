# Original manager retail quote — v1

Behavior contract for #25 / LF-ORDER-02 / OWN-06. This extends read-only
manager review, not reassignment eligibility or monetary authority.

## Protected read and compatibility

- `sales.order.manager-quote` version 1 accepts exactly the same single typed
  order selector and strict 2,048-byte canonical input as version 1. Existing
  manager-review version 1, unsupported manager-review version 2, and ordinary owner versions 1/2 remain unchanged.
- Use the same actual retail order/source joins, explicit stock profile and
  current Master `ORDER_REASSIGN/PERFORM` requirement, bound to the exact target,
  stored business revision, request digest and `order.manager-review` purpose.
  Cached client permission is only early refusal, never authority.
- The response contains zero or one original-quote entry, no continuation. Each
  present entry includes the existing profiled target, its actual original creator,
  and the complete stored pricing snapshot using the existing pricing snapshot
  serialization. No fresh catalog lookup, tax selection, recomputation or business
  mutation is performed. Genuine absence requires authorized empty disclosure;
  an invalid, incomplete, oversized or incompatible source is not empty success.
- The original retail snapshot ID must equal the selected order ID, preserving the
  existing retail quote identity contract. The full snapshot must agree with the target's quote revision, currency, totals,
  portions, quantities and posted components. Reject conflicting identity,
  duplicate/missing portions and contradictory amounts instead of showing mixed
  quotes. The existing 65,536-byte sales response fence remains; no truncation or
  fallback to a partial version-1 success after an original-quote failure.

## Shared application behavior

- Explicit `manager:ORDER_ID` in Orders prefers the installed original-quote read. If only
  manager-review version 1 is installed, retain the existing clearly incomplete read-only view;
  missing both reads is NOT_IMPLEMENTED. Original-quote denial/failure never retries
  owner or version-1 readers.
- Show actual original creator separately from current owner. Show stored quote
  identity/revision, operational pricing/posting profile, original unit prices,
  inclusion mode, tax policy/revision/category/rate, exact original and discounted
  item-net amounts, original posted component amounts, charges and discount
  allocations. Preserve exact rational amounts as ratios rather than approximating
  them or deriving a new net discount from payable reduction.
  If a ratio exceeds one display field's 2,048-character limit, show separately
  labeled complete numerator and denominator fields; never truncate or approximate
  it, or reject an otherwise supported quote solely for this display length.
- Component postings are already discounted. Allocations are explanations, not
  another deduction. Fixed/percentage charge definitions and refund treatment
  remain distinct from item prices and discounts. Show all supplied supported
  entries, without silently clipping the 100-record general page limit.
- Original item/variant/modifier human-readable names are not present in this
  pricing snapshot. Do not replace them with current names or claim they are
  supplied. Creator identity alone is not a complete ownership/collector history.
- Both English and Arabic distinguish complete pricing data from missing human
  selection descriptions, previous collectors, native cash custody and unresolved
  payment facts. Read-only cards remain nonselectable with no mutation/recovery/
  physical controls; existing unresolved original operations remain preserved.
- Retired attachment replies cannot publish private content. Cancellation,
  uncertainty and denial are not empty success. Accepted snapshots own their
  nested display lists, preserving existing controller lifetime behavior.

## Verification obligations

Independently freeze public-input, compatibility, exact authorization, stored
snapshot preservation, contradictory/empty/oversized response, version selection,
failure/no-fallback and read-only/session-isolation cases. Use original tax and
discount fixtures for independently calculated economics. Keep controlled unit
checks distinct from genuine Master/persistence/RPC/restart integration and
installed English/Arabic UI execution. Full OWN-06, native recovery and original
human-readable selection history remain required and are not implemented by this
read. Central work remains held.
