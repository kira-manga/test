# Receipt membership DATA — frozen v1

Design ID: receipt-membership-data-v1. Four supporting cases, specified and **NOT RUN**.
This matrix concerns semantic copied DATA only. It does not establish native receipt
existence/completeness, authorization, durable commit, financial effects or readiness.
Existing cold-history-bounded-workspace-v1 cases and expectations remain unchanged.

## Contract and limits

The public read contract is `Head(saleId)` and explicitly identified
`Event(saleId, operationId)`. No public list procedure, accepting membership proof,
private persisted encoding, index layout or storage algorithm is specified here.
The expected member roster is comparison DATA only; never supply it to production
as authority or as proof that missing history is complete.

Layer: L1 DATA support, platform-neutral; no network, native session or real business
command is exercised by this matrix. Wire only an existing nonaccepting DATA boundary
that can represent the stated inputs. Record unsupported variants as UNBOUND/NOT RUN;
do not invent a validator or authority path merely to obtain a pass. Logical labels
must map one-to-one to canonical UUIDs before execution, preserving all identities,
relationships and expected values. Freeze that binding without changing this oracle.

DATA equality below is equality of the complete semantic member set, not a promised
iteration order. Latest means the exact locator declared by the head. Preserve each
original event's sale, operation, quantity, actor and observed/recorded instants.
A DATA comparison result is not `COMMITTED`, proved absence or native acceptance.

## Small shared fixture

- Target sale **S** has one original whole-base-unit portion **A**, sold quantity **65**,
  original collector **O**, and paid Finalize instant `2026-08-01T08:00:00.000Z`.
  An already accepted partial return of **1** leaves entitlement **64**. Original
  sold quantity remains **65**. These are comparison facts, not native capabilities.
- **E1…E64** are distinct original receipt operations for S. Each records A **1**,
  observation `CUSTOMER_RECEIVED_AT_COUNTER`, zone `Africa/Cairo`, actor O,
  receivedAt = Finalize + **i seconds**, recordedAt = receivedAt + **100 ms**,
  expected prior head revision **i−1** and original resulting head revision **i**,
  for Ei. All originals stay immutable.
- The small baseline has exactly **{E1, E2, E3}**, head revision/event count **3**,
  recorded cumulative A **3**, latest **E3**, and original sold A **65**.
- Unrelated growth uses **0, 65, 1,000** distinct same-branch sales Uj. Each has its
  own distinct original operation Qj and one receipt event for its own sold unit.
  No Uj/Qj is S/Ei. Each unrelated head has only one event.
- Empty control **Z** is a different sale with an original sold unit and a declared
  empty expected receipt roster. Empty DATA alone does not prove genuine absence.
- For the count-boundary case, all other published limits must be satisfied:
  1–32 request portions, at most 256 original portions, 8 KiB request and 64 KiB
  aggregate. This matrix freezes no private byte format or platform memory budget.

## Cases

### RMD-D01 — Complete target membership survives unrelated growth

Sources: R1–R5. Original anchors: REL-01/04, local receipt-source part of RET-01/04;
gates Q-DB-02/04/07, Q-RES-09.

At each growth value, compare all three target members, their originals and the
target head. Present the target DATA in both E1/E2/E3 and E3/E1/E2 input orders.
Expected: exactly {E1, E2, E3}, count/revision 3, cumulative A 3 and latest E3 every
time; no unrelated member, lost earlier member or shortened complete result.
Original sold A is 65, not remaining entitlement 64. Growth above 64 in other
sales does not consume S's per-head 64-event allowance. Native discovery of the
complete roster and genuine paid-original/return provenance require integration.

### RMD-D02 — Immutable event identity is unique, not a row count

Sources: R1–R3. Original anchors: REL-04/10; gates Q-DB-03/04, Q-SEC-09, Q-RES-02.

Keep the baseline head and originals fixed. Independently replace E2 with a second
E1, replace E2 with Q1 from U1, or present E2 with receivedAt changed by +100 ms
while its unchanged original operation/result still names the original instant.
Expected: none is complete target membership, even when entry count and quantities
still total 3. Refuse the inconsistent DATA; never accept a shortened/deduplicated
replacement as complete or rewrite the earlier original. A matching original
operation replay denotes the same one event, not a new membership increment; its
original result is revision 1 for E1, not the latest revision 3. Actual exactly-once
replay, content-conflict handling and protected event reads require integration.

### RMD-D03 — Exactly 64 unique events; excess cannot truncate originals

Sources: R1–R2. Original anchor: REL-10; gates Q-DB-03/04/06, Q-RES-02.

Use S with exactly {E1…E64}. Expected count/revision 64, cumulative A 64, latest E64,
and every earlier original unchanged. This satisfies the event-count boundary;
it is not proof of native acceptance. Independently supply a candidate adding E65,
a new operation for A 1. It would total 65, equal to original sold quantity, so
original-quantity exhaustion is not the reason to reject the 65th event.
Expected: explicit excess refusal, never an accepting 65-event or truncated 64-event
replacement. Preserve the prior exact 64 members/head/originals. Genuine command
capacity refusal and atomic preservation of event/head/result/audit/outbox require
workflow/native integration; DATA support cannot qualify those transactions.

### RMD-D04 — Unavailable evidence is not absence

Sources: R1–R3. Original anchors: RET-01, REL-04/10; gates Q-DB-02/06, Q-RES-08/09.

Independently omit E2 while retaining the baseline head, omit the head while a
copied committed receipt operation remains, or provide a missing/corrupt/partial/
unsupported original at a documented evidence-status boundary.
Expected: incomplete/inconsistent/unusable evidence, never complete shortened
membership, revision-zero/completed fallback or `NotRecorded(original)`.
The Z control has no expected receipt members, but only a genuinely verified
original AND proved head absence may produce `NotRecorded(original)`, revision 0.
DATA alone cannot prove Z's absence, wholesale deletion, actual corruption or native
evidence status. Unsupported fault/status bindings remain unrun, not synthesized.

## Effects and qualification boundary

Every read, refusal and original recovery must preserve stock, valuation, sale,
tenders/cash, entitlement, return/refund and kitchen state. Receipt writes may add
only their specified durable receipt/head/result/audit/outbox records. A known
committed event cannot disappear because a later operation was rejected, cancelled,
unknown or uncommitted. DATA comparisons cannot establish these business effects.
Actual current Master access, commit-or-no-effects, unknown-outcome recovery,
cancellation, close/restart and native completeness remain integration obligations;
reuse the applicable existing CHB-I01/I02/I03/I04/I06/I08 expectations. No new native
fault seam, deletion API, platform profile or financial/return campaign is authorized.

## Requirement citations

- **R1:** [Customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md),
  “Public write contract”: immutable sold provenance, exact quantities, separate
  immutable event per accepted operation, per-head 64 events and no truncation.
- **R2:** Same contract, “Success, failure and recovery”: atomic durable success,
  zero unrelated business effects, original-operation/result recovery and conflicts.
- **R3:** Same contract, “Protected read contract” and “Required verification”:
  Head/explicit Event, original sold quantities, current access, proved absence
  distinct from unavailable/inconsistent evidence, canonical committed success.
- **R4:** [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
  §§2.1–2.2, 4.6, 5.3; [technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md),
  structured-concurrency cancellation paragraph and §§7.1–7.2, 8; [operational
  specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §8.1:
  stable original identities, immutable snapshots, exact remaining entitlement,
  explicit committed/rejected/unknown outcomes and recovery without replay effects.
- **R5:** Existing assigned [cold-history design](../cold-history-bounded-workspace-v1/cases.md),
  common oracle and CHB-I01/I02; its citations C7 record the assigned requirement
  that unrelated cumulative history cannot shorten complete usable history.
- [Owner directive](../../requirements/OWNER-DIRECTIVE.md), independent verification;
  [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets;
  [verification boundary](../../requirements/OWNER-DEVICE-VERIFICATION.md), all bullets:
  production/native integration and current access cannot be replaced by DATA passes.

Scenario/gate IDs refer to the [original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md)
and [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).
These are partial obligation mappings, not complete scenario or gate qualification.

Freeze status: all four cases NOT RUN. Concrete DATA bindings and actual outcomes
must be recorded separately. Preserve v1 if a later clarification is necessary.
