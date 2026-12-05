# Local manager order review — v1

Protected target-review prerequisite for #25 / LF-ORDER-02 / OWN-06. This is
not manager reassignment, supervised collection or transfer eligibility.

## Public behavior

- Separate read key `sales.order.manager-review`, version 1; it does not extend
  or reinterpret `sales.order.read` versions 1 or 2.
- Input is one typed `orderId`, not a caller-supplied employee, owner, branch,
  role, permission or recipient. It is canonicalized with the existing strict
  sales serialization, with a 2,048-byte input bound.
- The Master uses its current trusted local employee/session/device/policy and
  branch scope. Disclosure requires `ORDER_REASSIGN / PERFORM`, bound to this
  exact target, its actual stored order business revision (the existing order
  view's `revision`, not the driver's raw storage generation), normalized request digest and
  `order.manager-review` purpose. A manager title or `ORDER_READ`/`ORDER_HANDOFF`
  grant alone does not authorize this separate read.
- This action is not owner-private: an explicitly authorized manager may review
  another employee's target. Normal owner and intended-recipient reads remain
  unchanged; the new permission does not grant general owner-private access.
- For a present, valid retail order, the result contains exactly one existing
  `LocalProfiledOrderV2`, using the actual stored source and its explicit
  `LEGACY_BOUNDED` or `NORMALIZED` discriminator. The result has no continuation.
  Names, selection, original quote components, current owner/revision and existing
  collection/sale/handoff references are not fabricated or repriced.
- A genuinely absent retail target produces the same result shape with no orders
  or continuation, only after target-bound authorization at revision zero. Invalid,
  incomplete, incompatible or unjoined sources fail closed rather than appearing
  absent, legacy, eligible or repaired.
- A FOOD-only identifier is not a retail order. This route does not expose FOOD
  records or claim a cross-activity manager review implementation.
- The read emits no command, order/owner revision, handoff, payment, stock, cash,
  journal, business audit or outbox mutation. Ordinary security-denial recording
  remains the existing Master's responsibility.

## Limits and completion

The reused projection does not supply creator history, prior collectors, native
cash custody or unknown-payment facts. A present result is **not** eligibility
or permission to reassign or resolve money. OWN-06 still requires the separate
current-authorized, reason-bearing, audited transition and genuine persistence,
retry/revocation/restart integration. No accepting history or security default is
permitted. The current service read roster must install this handler through the
same stock-loan facade as the existing retail reads.

Verify canonical input/result contracts, exact current authorization binding,
foreign-owner review, unchanged old read restrictions, absence versus invalid
sources, both explicit stock profiles and no business writes. Required production
persistence and RPC checks remain separate from controlled handler/unit slices.
Use synthetic local data only; central work remains held.
