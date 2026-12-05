# Current unpaid FOOD payable

Additive public integration contract for #28/#6. Original operational rules and
route-free Add remain authoritative; this does not change cancellation, waiver,
refund or collection policy.

## Compatible protected read

`LocalFoodCheckKitchenCodecV2` uses read key `sales.food.check-kitchen.read`,
version2, with the unchanged bounded `LocalFoodQueryV1.Order` selector. Version1
and the legacy FOOD read retain their exact wire shapes and behavior. The actual
registry advertises version2 explicitly; its absence leaves the current amount
unknown, never substituted from a historical quote. A failed advertised version2
read does not fall back to another version or combine separate cuts.

`LocalFoodCheckKitchenResultV2` retains the existing `food`, optional `kitchen`
and optional `delivery` fields, and adds mandatory nullable `currentUnpaidPayable`
using the existing Money representation. Missing/unknown/malformed fields refuse.
The amount belongs to the accompanying owned order and revision, from one current
Master read and the complete order, not a sum of its displayed portion page.
Current employee/session/device/owner authorization and genuine source/history
closure remain required before release.

## Amount and presentation

For an open uncollected check containing only never-sent unpaid portions,
`currentUnpaidPayable` is the current commercial amount after ordinary unpaid
pre-send cancellations. Immutable original quotation batches/prices remain intact;
current catalog replacement never reprices existing saved work. An empty eligible
check has a known zero amount. There are no reservation/issue/task/payment/refund
or financial-lock effects from this read.

Known eligible unpaid pre-send recomputation is not an unresolved charge decision.
Version2 may clear that advisory flag for this proven case; version1 remains
compatible. Sent work, collection-locked/paid/unknown money, closed work or an
unresolved charge decision is outside this narrow current-unpaid projection:
`currentUnpaidPayable:null` means unavailable/not applicable, not zero, waived,
refunded or permission to collect. Existing financial observations remain intact.

The shared owner check displays a known current amount separately from the
explicitly historical original quoted total, in English/Arabic. Unknown is shown
as unknown or not available; no platform estimates it from visible rows. The
amount is informational and does not authorize Send, collection, payment or stock.

## Verification

Freeze independent requirements-derived cases before execution. Public codec,
domain and controlled presentation checks remain separate from actual protected
Master/persistence/RPC workflows, revocation/retry/restart/fault/backup and owner
acceptance. Unexecuted or unbound cases are not passes. Central remains held.
