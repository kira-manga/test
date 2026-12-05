# Empty restaurant/café check — assigned behavior contract v1

Assigned 30 October 2026 as behavior-only input for this increment. This is a
chosen, permissible workflow refinement, not evidence that the original
requirements mandate a durable empty check before every menu journey.

## Assigned contract

1. An authorized employee explicitly confirms opening an empty restaurant/café
   check with user-selected `DINE_IN`, `COUNTER` or `TAKEAWAY`, a nonblank service
   reference and an optional seat note. These are labels, not managed occupancy.
2. The current Master determines owner and current access.
3. The created check is durable, unpaid, unlocked and unsent, with zero portions,
   quotes, payable, stock effects, tasks, collection, payment and drawer effects.
   Service labels are retained exactly.
4. Opening or refreshing a form never submits.
5. Recovery of the same original operation and an identical duplicate have at
   most one original check. A semantic mismatch cannot change the original.
6. A subsequent authorized explicit first menu save uses the actual current order
   and source, not a fabricated revision `7`.

## Boundary

This contract establishes observable behavior. It does not establish wire keys,
storage objects, control names, native enum serialization, numeric initial
revision/increments, automatic retry policy outside the form boundary, managed
table/counter/pickup occupancy, universal cancellation pricing, or an automatic
empty-check creation on menu opening. The existing SFC empty order at revision
`7` remains a separate frozen fixture. Missing public UI/schema/readback/fault
bindings remain `UNBOUND`; they do not weaken any firm assertion.
