# FOOD CASH financial and original-recovery RPC

Behavioral integration contract for #26/#59. This defines a bounded application
lane, not evidence of implementation, physical capability or a passing workflow.

## Fixed scope

`FOOD_CASH_FINANCIAL` is selected explicitly for one actual original remote
connection. It does not upgrade or replace an attached `FOOD_CHECKS` profile.
The procedures are `pos.food-cash-financial.read`,
`pos.food-cash-financial.execute` and `pos.food-cash-financial.lookup`, version 1.
They use the existing bounded business carrier and never-reinvoke retry policy.
The registered procedure fixes the profile; request data cannot select it.

| Command key | Only admitted canonical bodies |
|---|---|
| `sales.food.stock` /2 | `Financial(BeginCollection)` and `Financial(FinalizePaid)` |
| `sales.food.payment` /1 | `ApplyOriginal` |

No other body under these shared keys is admitted. In particular this lane does
not create drafts, Add, Send, issue kitchen work, hand off responsibility, refund,
resolve UNKNOWN, grant approvals, Start physical cash or accept caller-created
`RecordOriginal`. Legacy `sales.food.financial` /1 is not a fallback. A normal
RPC result cannot carry or reconstruct a native physical Start capability.

| Read key | Admitted canonical selection / current authority |
|---|---|
| `sales.food.read` /1 | Own checks and exact owned Order; `ORDER_READ` |
| `sales.food.check-kitchen.read` /1, /2, /3 | Exact owned Order with its compatible kitchen/current-payable projection; `ORDER_READ` |
| `stock.normalized.profile` /2 | Exact empty discovery request; existing `INVENTORY_QUANTITY_READ` |
| `sales.food.financial.read` /1 | Own Collection with `ORDER_READ`; bounded paid Receipt with the separate explicit scoped `RETURN_RECEIPT_LOOKUP` permission |
| `sales.food.payment.read` /1 | Own AttemptRecording, Original and OwnPending; `CASH_READ` |

Paid Receipt lookup need not belong to the requesting cashier when that cashier
has the separate receipt permission. It must not disclose original cashier,
custody or payer identities excluded from the existing receipt projection.
`ORDER_READ` alone does not grant receipt or payment-original access. Unavailable
observations do not become successful empty pages, zero amounts or proof that no
human/native action occurred. No menu, station, claim or resolution read is
implicitly enabled by sharing a read key.

## Financial behavior and current Master authority

- Begin uses the saved complete original quote and exact order/session revisions.
  It locks collection and reserves previously unsent ingredients without issuing
  them; already-issued ingredients must not be reserved or issued a second time.
  Existing ownership, drawer, activity, stock and kitchen requirements still apply.
  `COLLECTION_BEGIN` is not authority to perform physical cash collection.
- Apply uses an already genuinely retained original native fact and its immutable
  order, collection, session, attempt, original actor and recording identity.
  No request DTO, repeated callback or source absence manufactures that fact.
  Successful accounting retains the existing `COLLECTION_ATTEST` monetary and
  owner requirements; an already-applied/pending read outcome retains its relevant
  current disclosure requirements, not a new charge or rollback.
- Finalize uses exact original collected coverage, not a Client-supplied paid
  flag. Positive payable requires `COLLECTION_FINALIZE`; zero payable requires
  `COLLECTION_FINALIZE_ZERO`. The two permissions are not interchangeable.
  Finalization itself does not move money or issue stock again.
- Current Master employee, device admission, session and activated policy govern
  admission, business settlement and protected result disclosure independently of
  Client notifications or cached grants. A revocation winning before commit
  prevents the operation; a later revocation does not undo a durable original.
  It can prevent disclosure until access is properly re-established.

## Journal and original-result continuity

Fresh operations retain the existing form versions and canonical payloads.
Review and durable Stage precede separate Submit; a validated terminal result
must be durably remembered before application acknowledgement. Reconnect and
Lookup preserve branch, original actor, operation, command/version, canonical
body and semantic digest. Lookup is read-only and cannot refresh preparations,
substitute current prices/revisions, re-stage, capture cash, execute again or
allocate a replacement identity.

Retained-result disclosure requires current original-recovery access and
source-bound original business rights. Today's order/collection owner is not
the original source. A physically captured original remains owned by its genuine
native lifetime even when the requesting coroutine or connection disappears.
Missing or unqualified retained sources, including an unsupported original
refusal source, remain unavailable. They cannot be invented, acknowledged as
success or used to erase the unresolved original.

## Failure and verification boundaries

Unsupported local read/command keys are refused without dispatch. Unsupported
canonical bodies, stale authorization and mismatched identities never produce
business success or private payload disclosure. The existing carrier distinguishes
recorded outcomes, identity conflict, writer-qualified absence and unavailable/
deferred outcomes; transport failure is never authoritative absence. A Master
business authorization failure may be the existing opaque `UNAVAILABLE` error.
Exact incidental error wording is not a replacement for these invariants.

Required automated checks cover canonical membership, current authorization,
copy/cleanup, original identity, durable settlement and no duplicate financial/
stock effects at the layer actually exercised. A controlled-port or DATA check
does not qualify actual native storage, admitted RPC or close/reopen behavior.
The separate distributed physical companion remains required for remote fresh
CASH collection. P2pKit [#543](https://github.com/p2pKit/P2pKit/issues/543) concerns
durable application acceptance before transport Receipt; application ACK is not
evidence of that ordering. Pending device execution belongs in #63; owner
acceptance in #61. Missing production integration remains development work.
