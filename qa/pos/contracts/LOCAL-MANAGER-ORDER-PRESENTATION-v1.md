# Manager retail target presentation — v1

Shared application connection for the protected target-review prerequisite in
[#25](https://github.com/ukkera/kmp-apps/issues/25), LF-ORDER-02 and OWN-06.
Read alongside [the Master read contract](LOCAL-MANAGER-ORDER-REVIEW-v1.md).
This does not implement manager reassignment or supervised money transfer.

## Observable behavior

- In the existing Orders workspace, `manager:ORDER_ID` explicitly requests one
  manager retail review. The identifier must be valid; a conflicting selected
  record or a continuation cursor is invalid. The mode is not accepted in Checkout
  or other workspaces. Ordinary `order:`, own-order and `handoff:` routes retain
  their existing authorization and behavior.
- The route requires the actual installed `sales.order.manager-review` v1 read.
  A missing read is NOT_IMPLEMENTED; never fall back to owner-private readers or
  infer absence. A current client permission hint must permit ORDER_REASSIGN /
  PERFORM for that target. A manager title, ORDER_READ or ORDER_HANDOFF alone is
  insufficient. This hint is only early refusal; the Master independently checks
  current authority on the real read, including when cached hints are stale.
  ORDER_REASSIGN / PERFORM alone can expose the existing Orders navigation area;
  an unrelated owner-read, catalog or handoff grant is not required to reach it.
- The request contains exactly the typed target. It supplies no claimed owner,
  permission, revision, recipient or authority. Returned target/singleton/no-cursor
  bindings are validated using the separate Master read contract.
- A valid present response may belong to another employee. Show its actual order
  summary, current owner and business revision, explicit stock profile and recorded
  quote/line quantities and values. Do not reprice it or load fresh catalog labels
  as if they were the original quote. The review is read-only: no edit, handoff,
  collection/payment, reassignment or other mutation forms. Reviewed records are
  nonselectable, so selecting them cannot silently switch into an owner route.
  Exactly one order-level target summary may be accompanied by nonselectable
  portion-detail records; the singleton target does not limit detail-card count.
  Show all supplied supported portions without truncation. Clearing a prior
  selected target is permitted: it clears that selection only, keeps the explicit
  manager search and does not acknowledge/delete original operation identities.
- A genuine authorized empty response shows no target records or forms and clearly
  reports that no retail target is available. Invalid/incomplete response, Master
  denial/unavailability/uncertainty or a retired session is not an empty success.
- Explain in English and Arabic that review is not transfer eligibility; creator,
  earlier cash collectors/custody and unresolved-payment facts are not supplied.
  No mutation, command staging or client-journal write is initiated by review.
  Automatic pending recovery and physical/mutation controls must not run inside
  this read-only mode. Existing durable originals remain available for separate
  recovery after leaving review; hiding controls must not erase those originals.
- Existing credential lifetime/current-attachment guards remain in force. A reply
  arriving after the lease is retired must not publish private review content.
  Cancellation is propagated, not turned into a successful empty page.

## Recorded payable-summary semantics

The order summary's **Before discount** is the original total payable before
discounts, including the original posted taxes and charges. **Advertised discount**
is the reduction in that total payable, not necessarily the merchandise-net
discount. **Exact payable** is the original final total. For exclusive tax,
a merchandise-net discount can also reduce tax; do not compare its net amount
directly with the payable-reduction field or treat a merchandise subtotal as the
before-discount payable. Display stored values without fresh repricing. Full
merchandise-net discounts and tax-component allocations remain distinct required
quote details, not replaced by these summary fields.

## Verification and limits

Independently derive/freeze positive foreign-owner, exact dispatch, malformed or
conflicting target/cursor/workspace, missing installation/grant, stale-hint Master
denial, invalid result, empty result, retired lifetime and cancellation checks.
Controlled reply tests are not current Master authorization, native persistence,
admitted RPC or complete OWN-06 acceptance. Genuine integration and the separate
reason-bearing, audited manager transition remain required. Central work is held.
