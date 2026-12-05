# Accepted retail return: inspected stock disposition

Specification `RETURN-STOCK-DISPOSITION`, frozen version **1**, 3 November 2026.
Every case and execution variant is **NOT RUN**. No application, platform,
communication, persistence or owner acceptance result is claimed.

This is a focused origin-branch workflow for goods whose original return has
already been validly accepted. The employee can inspect the actual returned goods
and explicitly post their permitted stock disposition. Acceptance, inspection,
inventory posting and actual refund are distinct facts, including when a UI
conveniently records more than one fact in an explicit authorized transaction.
Pending or unknown payout does not prevent an otherwise valid stock disposition.

The workflow must obtain the accepted original sale/portion and its remaining
stock-source allocation from authoritative local history. It preserves the
original SKU/variant, base unit and historical conversion, lot/serial when tracked,
quantity and issued cost. Posting returned stock cannot accept another return,
consume refund entitlement again, mark money as paid, create customer credit,
complete a replacement sale or restore prepared-food ingredients.

## Authoritative sources

| Key | Original source sections and required behavior |
| --- | --- |
| OPS | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §§2, 5, 8.1–8.3, 10–12: new return ownership, same-branch local history, cumulative entitlement, independent inspected disposition and payout, original snapshots and moving-average valuation. |
| INV | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§4.5–4.6, 5.2–5.4, 8, 10: source-bound quantity/value, sellable availability, original customer-return cost, atomic result/audit/outbox, operation identity and supported recovery. |
| POL | [Company policies and catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§1–2, 5–6, 8: current delegated authority, limited receipt/cost views, actual inspection, lot/expiry/serial and immutable unit history, continuing rights. |
| SCN | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): STK-09, RET-01–13, CAT-04–05, REL-04/08. |
| QA | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§2–6, 7, 9–10: independent ledgers, exact arithmetic, duplicate/race/fault/session/recovery variants; Q-DB-02–04/06/08–10, Q-SEC-03–09, Q-RES-01/02/04/08. |
| AUTH | [Master-authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md): current Master employee, session, device and permission enforcement, including stale clients and in-progress revocation. |
| ORD | [Ordinary return qualification behavior](../../contracts/LOCAL-ORDINARY-RETURN-QUALIFICATION.md), “Scope and truthful claim intake”, “Qualification, acceptance and conservation”, “Original history, compatibility and recovery”: actual inspection evidence, exact already-accepted quantity, immutable sources and separate stock/payout. |
| OBS | [Physical observation behavior](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md), “Business boundary”, “Public local interaction and recovery semantics”, “Financial and inventory invariants”: employee observations, unknown outcomes, original identity and no repeated physical payment. |
| OWN | [Local completion](../../requirements/OWNER-DIRECTIVE.md), [elapsed windows](../../requirements/OWNER-RETURN-ELAPSED-WINDOWS.md), [device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md): synthetic local verification, preserve already-approved timely claims, central held and honest deferred runtime results. |

`LF-RETURN-03` is an assigned cross-reference, also referenced collectively by ORD.
Its literal definition was not found in the permitted original archive. The
behavior above derives from OPS §8.1 and the cited original inventory/scenario
requirements; this document does not invent an additional LF definition.

## Workflow and conservation oracle

1. Load the already accepted return through a protected local read. Show the
   original goods, accepted quantity, earlier dispositions, exact quantity still
   awaiting disposition, inspection state and independent payout state.
2. Retain a real employee's source-bound inspection and the actual condition of
   the selected physical quantity. Customer assertions alone are insufficient.
   Preserve original claim text/reason, earlier inspection and their attribution.
   An already retained qualifying inspection may satisfy the configured stock
   inspection rule; a universal second physical inspection is not required here.
3. The currently authorized employee explicitly selects a permitted disposition
   for the original accepted goods and exact still-undisposed quantity. Current
   Master authority, ownership/approval, branch, evidence, source history and
   applicable revisions are checked at the posting boundary.
4. Commit the disposition and its exact source allocation, inventory quantity/
   value effects, immutable result, audit and required local journal/outbox
   atomically. Same original operation recovers the original result. A different
   operation cannot reuse already disposed source quantity.

For the current accepted return, `disposed base quantity + remaining disposition
quantity = accepted base quantity`. It is independent of `all accepted original
return quantities + remaining original return entitlement = original eligible
quantity`. This equality is applied to every original allocation, not just a
whole-document total. Original issued value is allocated at most once across its
returned quantities. An inspected sellable customer return adds its referenced
original issued value to the current eligible pool; today's sale price, supplier
cost or moving average does not determine that addition.

Sellable means released, unexpired, unblocked owned quantity less reservations.
Quarantine, waste and supplier-return routing cannot become sellable because a
refund was accepted or paid. Selecting supplier return is not evidence of actual
dispatch, agreed supplier credit or replacement receipt. The customer return must
not be relabeled as supplier-owned rejected purchase custody.

## Frozen fixtures and boundaries

[fixtures.json](fixtures.json) uses conceptual business facts and exact decimal
strings, **not an API, database schema, request field set or storage assumption**.
Money is synthetic EGP with a 0.01 posted minor unit. Quantities use the explicitly
configured base-unit precision. Expected pool quantity and total carrying value
are exact; no floating-point tolerance is allowed. Display rounding for a
nonterminating average is not a new policy chosen by this design.

The primary fixture sold four units at 50.00 and issued cost 20.00 each. One earlier
return was already accepted, refunded and restocked. One later unit was acquired
at 60.00. Immediately before disposition there are two sellable units/value 80.00;
the new accepted two-unit return owes 100.00 and leaves original entitlement one
unit/50.00. Posting those two units adds original cost 40.00, producing four units/
120.00 and average 30.00, with drawer cash still 500.00 and refund still due 100.00.
The original four-unit sale cost remains 80.00 in its historical snapshot.

| Unresolved item | Required resolution; do not infer an answer |
| --- | --- |
| U-DISPOSITION | Actual configured branch destinations and inspection/approval requirements for quarantine, waste and supplier-return routing; ownership/custody, valuation-pool inclusion and value recognition for each non-sellable route. Original requirements name these routes but do not supply every destination or accounting policy. The exact quantity, availability, original-cost lineage and independent-money assertions remain fixed. A full non-sellable value oracle requires a separately versioned approved policy; the missing policy cannot become a passing valuation result. |
| U-TRACKING | Whether the configured goods and the offered workflow can actually preserve and validate the original lot/expiry/serial capability. Serialized originals require whole quantities, matching sold serials and local identity uniqueness. Unsupported or missing capability remains UNRESOLVED/BLOCKED for that fixture, never fabricated identity, a generic untracked substitute, or permission to drop the original requirement. |
| U-ALLOCATION | A declared supported exact-cost/remainder allocation rule is needed before adding unequal issued-cost fragments or fractional minor-unit residual fixtures. This version deliberately uses exact simple source amounts. It does not select a new allocation rule or permit silent quantity rounding. |

These are bounded policy/capability prerequisites. Missing runtime support is an
implementation gap, not automatically a new owner policy decision. Defective or
partial-delivery qualification, receiptless enabling policy, deposit returns,
full exchange execution, downstream quarantine release/supplier settlement and
backup-system implementation retain their own requirements. They are not expanded
into new workflows here. This specification starts with a genuine accepted return
and cannot manufacture eligibility or waive missing original evidence.

## Execution and coverage contract

[cases.md](cases.md) freezes stable IDs RSD-001–015. Every row and suffix variant
starts NOT RUN; policy and capability prerequisites also start NOT RUN. A separate
run record must identify frozen version, actual tested revision, layer, platform/
minimum OS, network/fault schedule, prerequisite policy, result and evidence.
Unrun, blocked, failed and central-deferred observations never count as PASS.

Required layers are L2 actual production persistence/runtime and L3 both the
protected same-device path and real admitted Client-to-Master LAN communication.
Critical positive, permission, retry and pending-payout journeys also need L4
installed application behavior; race/fault cases require L5. Read committed
inventory, source allocations, receipt/entitlement, refund/cash, result and audit/
journal projections from fresh authorized readers. A pure reducer, return value,
mock storage or controlled data port is supplemental evidence only.

Use healthy local LAN plus N1/N2 WAN-offline profiles; add N3/N4 partition, duplicate,
reordering and concurrency; N5 process/storage failure; and N7 activated authority
changes as listed per case. Central subparts of original N0 and all central
implementation/verification remain held; local healthy-LAN behavior remains
required and must not depend on a fake central service or standby acknowledgement.
Windows, macOS, Android, physical iPhone and physical iPad remain required Master
and Client roles. Record actual supported minimum OS and SQLite driver. Simulator,
emulator, physical-device/peripheral and owner runs retain separate NOT RUN results
until executed; a non-device integration pass cannot imply those results.

RET-01–04 and RET-09–10 map directly to origin/source/conservation boundaries here.
RET-05–07 map to preservation of an already linked exchange's independent stock
and obligations. RET-08/12 map to the no-ingredient-restoration boundary. RET-11/13
map to preserved accepted claim/policy history and later processing. This focused
design does **not** claim to complete the entire RET-01–13, platform, recovery or
stock-release scenario register. Subsequent correction needs a separately derived
version and rationale retaining this frozen version and any earlier results.
