# Local normalized stock-transfer RPC workflow

Scope: #19/#49/#50. Connect the existing normalized same-branch warehouse
transfer to the actual original Master/selected-Client attachment. This is not
opening stock, receiving, counting, inspection, recall, cross-branch transfers,
supplier-custody transfers, linked cost corrections or a migration.

## Fixed selection and existing identities

Trusted composition selects one immutable STOCK_TRANSFERS profile and separate
`pos.stock-transfer.read/1`, `pos.stock-transfer.execute/1` and
`pos.stock-transfer.lookup/1` procedures. Reuse the original bounded version-1
RPC carriers and NeverReinvoke behavior. Existing supplier, warehouse and report
routes, normalized command identities and retained formats remain unchanged.
Request data cannot select a profile or turn a shared key into broader authority.

Read admits only existing stock item/quantity/exact-position/cost/transfer-detail/
transfer-cost reads, normalized profile/value-history reads and the configuration
query restricted to warehouses. Quantity does not grant cost access. Destination
selection returns only active warehouses in the original branch and excludes the
source. A missing item is not an invented zero balance. A refused or malformed
read is not a successful empty result.

Execute admits `stock.normalized.write/2` **only for its Transfer body**, with
company-owned RELEASED source. Legacy transfer commands and other bodies on the
same normalized key are excluded. A missing normalized-storage authority remains
unavailable: no legacy fallback, automatic initialization or adoption.

## Business and current Master authority

Inventory item -> exact current position -> active destination -> quantity/reason
-> immutable review -> original submission -> original result Lookup/ACK ->
refreshed quantities and separately authorized costs use shared workflows.
The actual Master independently enforces current employee/session/admitted-device/
activated-policy state at protected operation, commit and disclosure boundaries.
Cached Client permission, a transport connection or notification ACK grants
nothing. Revocation does not undo committed effects or authorize a replacement.

Preserve exact source revision, positive exact quantity, same-branch destination,
original lot/custody/qualified serial identity and conserved original value.
Reserved, held, expired, unsafe, unqualified serial and unavailable sources cannot
be transferred. Failure has no stock/value/business effects. Existing production
rules decide precise refusal and audit behavior; this attachment changes no
rounding, ownership or financial policy.

### Existing reason-code input

The existing Transfer request carries a reason **code**, not free-form prose.
It is 1–96 characters, each a lowercase ASCII letter, digit, `.`, `_` or `-`.
The shared editor describes that format. Preserve the exact entered code in the
saved original and recovery; do not silently lowercase, trim or replace an invalid
reason. This documents the existing request contract, not a new reason policy or
a change to retained wire formats.

## Original recovery and custody

Authenticate the original actor/device/branch intent-journal custody separately
from device transport. Save the exact normalized operation before dispatch.
Lost reply, cancellation, failed retention and restart preserve uncertainty and
the same original actor/body/key/operation. Never reclassify a retained retry as a
fresh transfer. Another actor, device or same-coordinate successor cannot adopt
the original. Retained transfer-result disclosure requires current quantity-read
permission for the original source SKU as well as current original-result recovery
and exact retained identity/profile. It does not require permission to submit a
new adjustment and never prepares a new business proposal. Lookup neither
proposes nor replays business work. ACK clears only
the displayed genuinely retained terminal result after matching durable ACK.
Stock effects, retained result, audit and outbox commit atomically before success.

## Verification limits

Preserve the existing independent `local-inventory-transfer-v1` freeze and all
residual obligations. New route/application support is not whole-workflow native
qualification. Required genuine production integration stays in #59; native
composition stays in #55/#56/#57. Deferred device tests stay in #63 and owner
acceptance in #61. Unrun, failed and blocked are distinct from passing. Central
implementation and verification remain held.
