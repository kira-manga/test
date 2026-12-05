# Closed native food-check refusal profile

This is a requirements contract for a narrow extension of
[native refusal admission](native-food-rejection-admission.md), not evidence that
its production implementation or native verification is complete.

Only the existing `sales.food.stock` command version 2 is in scope:

- `ActivityProtected` Draft/form 2: a genuinely present existing ORDER, with its
  corresponding source claim and exact earlier original, permits the ordinary
  refusal `food.stock.rule.duplicate_source_allocation`.
- `ActivityProtectedQuotedAdd` Add/form 3: a genuinely present open ORDER and
  complete corresponding source/owner-index facts, whose actual revision differs
  from the request's expected revision, permits
  `food.stock.rule.revision_conflict`.

These are refusal paths, never creation, item addition, success or stock proof.
Canonical request validation, current Master employee/session/device/policy and
activity checks, native ownership and exact original recording remain required.
After those gates, a proven scalar refusal does not require unrelated downstream
stock/recipe preparation. Other requests/refusals retain their existing behavior
and unsupported native-history paths remain nonrecording holds.

The original requirement must be compared in full, including action, target,
revision, operation/digest binding, reason and owner-private audience. Draft uses
ORDER_CREATE, revision 0 and the original creating actor, even when the conflicting
ORDER belongs to somebody else. Add uses ORDER_EDIT, the requested revision and
the actual owner from the rejected operation's genuine BEFORE ORDER. The requested
revision must not select that BEFORE source. Neither today's header, request actor,
Client data nor an unavailable source may substitute for missing original facts.

A supported retained rejection preserves the original compatible result bytes,
operation/actor/scope/digest and exact native authorization capture. Its closed
recording may advance only the existing command operation/journal/audit/upload/
branch bookkeeping; it adds no domain write, claim, business job, approval use,
native import, deadline decision, kitchen work, collection, payment or stock effect.
Current retained disclosure still requires the exact native original and fresh
Master authorization. Captured historical requirements are not current grants.

Missing, malformed, contradictory or incomplete native/source proof cannot
qualify either refusal. Absent/closed/unsupported source states are not invented
successful empty cuts. Existing unsupported history is not repaired or reinterpreted.
Founding and enrolled employee provenance remain distinct.

Required verification includes meaningful scalar/source tests and genuine native
recording/history/disclosure/rollback/restart integration. Controlled support or
source fixtures alone do not establish those native outcomes. Track implementation
in #28/#51/#59, device execution in #63 and owner acceptance in #61.
