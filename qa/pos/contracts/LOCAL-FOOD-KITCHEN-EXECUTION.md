# Local FOOD kitchen-execution admission

Scope: #14/#28/#30/#51; automated verification #42/#59. Supplements the original
FOOD requirements, `LOCAL-FOOD-ACTIVITY-AUTHORITY.md` and the owner directive
`OWNER-FOOD-KITCHEN-AVAILABILITY.md`. No original requirement is removed.

## Authority and exact work

Actual Master-owned execution support is required before newly reserving or
issuing unsent FOOD ingredients or authorizing their initial physical payment
instruction. It must cover the actual stored RESTAURANT/CAFE activity, service
channel and every required station/delivery route of that work. A recipe, active
configured station, company activity, client capability or caller flag does not
establish execution support. This is installed execution/lifecycle support, not a
requirement that each printer be online or synchronously acknowledge every send.

The same current Master employee/session/device/permission and recovery-resource
checks remain authoritative. After successful current authorization/resource
admission, unavailable execution support returns nonrecording
`CURRENT_SOURCE_UNAVAILABLE`, not a committed rejection or successful operation.
No accepting fallback, new operation identity or partial stock/money work is allowed.
Malformed retained evidence remains an explicit failure, not ordinary absence.

## Required ingress

- Both preparation Send command profiles: the complete selected unsent work.
- Both SendReserved profiles: the complete selected reserved-unsent work.
- Both BeginCollection profiles: **every unsent portion**, including mixed
  issued/unsent checks. A selected-subset or Send-only guard is insufficient.
- FOOD CASH Start against an existing locked unsent collection: before creating
  an attempt or acquiring fresh physical-recording capacity.
- Initial physical-instruction authorization for an already retained FOOD CASH
  Start: no fresh instruction when current support is unavailable. Preserve the
  committed Start, its identity and unresolved custody/evidence.

Collection of already-issued obligations is not newly reserving unsent work;
do not infer a blanket prohibition on later collection/reconciliation. Existing
unsupported old financial payment DTOs remain unsupported, not alternate routes.

## Permitted drafts and recovery

Authorized activity-protected empty drafts and quoted Add remain permitted when
only kitchen sending support is missing. They are unpaid/NOT_SENT and saving
alone creates no ingredient reservation, issue, kitchen job or cash effect. Their
actual activity, owner, revision, authenticated catalog/recipe and price rules
remain mandatory. Route-less quotations and complete blocked-state UI are separate
unfinished work, not accepting defaults.

Fresh legacy Create/Add cannot bypass current activity authority. Canonical old
payloads remain readable for original-first recovery; no new proof is retrofitted
onto an already recorded original. Missing current support must not rekey, requote
or re-execute a recorded original.

Do not attach fresh kitchen availability to original money-fact retention,
resolution, native import, application or paid finalization merely to discard an
already occurred financial fact. Preserve current authorization, reservations,
unknown attempts and reconciliation. No automatic refund, stock release,
fictional rollback or reassignment is implied.

## Current own-check diagnostic read

`sales.food.check-kitchen.read` v1 accepts the existing ORDER selector
(`type=ORDER`, `orderId`, optional `afterPortionId`, `limit` 1–8). Its result
wraps the unchanged legacy FOOD result as `food`, plus optional `kitchen`.
The legacy `sales.food.read` identity and emitted result schema stay unchanged.

The observation names the exact `orderId`, `orderStorageRevision`, whole-order
`unsentPortionCount` (0–32), and a status:

- `UNAVAILABLE`: current Master-owned kitchen support is unavailable for this
  nonempty unsent work. It is not a payment outcome.
- `NO_UNSENT_WORK`: the order has zero unsent work, including an empty check.
  The [owner clarification](../requirements/OWNER-FOOD-EMPTY-KITCHEN-STATUS.md)
  confirms this status for every authorized actual empty unpaid check regardless
  of sending support. This does not establish capability for items added later. Existing issued,
  cancelled and financial obligations keep their separate rules.
- `UNKNOWN`: this read does not establish execution capability. A missing
  observation or legacy-only server also means unknown, never positive support.

The check detail and observation come from one current protected Master cut
under the existing own-check permission. IDs, revisions and whole-order counts
must agree, including with visible page members. A failed advertised diagnostic
read must not fall back to a legacy read or cached capability.

Client presentation explains confirmed blocked unpaid drafts in English/Arabic,
keeps authorized Draft/Add reachable, and suppresses known-unavailable fresh Send
and BeginCollection for unsent work. Fresh staging rechecks current observation;
the Master still enforces the operation independently. Unknown capability is
not reported as available. Generic source refusal is not a kitchen-only diagnosis.
Refresh, permission/session loss and navigation retire old private observations;
pending originals and existing financial facts retain their recovery identity.

## Verification limits

The initial safe binding may deny unavailable execution, but cannot claim positive
kitchen delivery from configuration or proposed outbox jobs. Positive support
needs genuine production ownership and matching lifetime/source evidence before
it is enabled. Require independent frozen tests and actual Master/persistence/
admitted-RPC integration; standalone guards or compilation do not complete #30.
Native/platform/owner acceptance remains separate (#61). Central remains held.
Disable/draining and broader original-result disclosure policies remain unresolved.

## Local DISPLAY retained-intent binding

The bounded local DISPLAY adapter rejoins an immutable original outbox intent.
Its storage point selector is the exact branch scope, original operation ID and
one-based requested-job ordinal (1–32), not the current task revision. The required
kind is `local.kitchen.deliver-v1`; expected body is nonempty and at most 4096 bytes.
Stored body must be a BLOB of that bounded length; selector/kind/hash storage must
have their required scalar types. Scope, operation ID, kind and body hash use
SQLite TEXT; ordinal uses INTEGER. Scope is the 110-byte ASCII form
`organizationUuid/companyUuid/branchUuid`, each UUID 36 bytes; operation ID is a
36-byte UUID. Kind is 1–96 bytes. Body hash is the 64-character lowercase
hexadecimal SHA-256 digest. Stored body bytes must equal the original's
expected body and its stored SHA-256 digest. Missing, malformed or mismatched
retained intent is explicit integrity failure, not successful empty data or an
ordinary unavailable kitchen source. Never repair it using a newer valid intent.

This point reader is passive and repeatable: exact success, failure or a repeated
read changes no outbox row, original identity or business effect. A detached storage
point read cannot establish Master ownership, current permissions, authenticated
producer lineage, real task delivery or kitchen availability. Those remain required
at the surrounding production boundary. Opaque synthetic storage bytes may test
point equality/integrity in isolation; they are not valid FOOD tickets or originals.
Storage slices cannot qualify any whole KLD workflow. Ended ownership/lifetime
must prevent protected data release; cancellation must not become success.
