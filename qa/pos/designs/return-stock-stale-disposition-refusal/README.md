# Accepted return: stale disposition refusal and original-result recovery

Specification `RETURN-STOCK-STALE-DISPOSITION-REFUSAL`, frozen version **1**,
3 November 2026. Every case, variant and prerequisite is **NOT RUN**. This is a
supporting refinement of [return-stock-disposition v1](../return-stock-disposition/README.md),
especially RSD-010 and RSD-011(b). That whole frozen version and all its NOT RUN
results remain unchanged. No runtime, persistence, communication or acceptance
result is claimed here.

Start with CORE's **genuine already-accepted original two-unit return**. The sole
stale assertion in the principal case concerns CURRENT DISPOSITION, after another
valid operation posts one unit. The original acceptance remains correct. A refusal
cannot add stock, consume more accepted source, reopen eligibility or pay money.
An authorized retry of a retained refusal recovers that exact original result;
refreshed business work requires a distinct, explicitly selected operation.

## Requirement mapping

| Key | Permitted source and sections | Required observable behavior |
| --- | --- | --- |
| OPS | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §§2, 5, 8.1, 11–12 | Current owner/role and expected version; stable operation results; same-branch original source, inspected disposition and payout remain separate; original issued cost. |
| INV | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§4.5–4.6, 5.1–5.4, 8, 10 | Exact source allocation; operation/content/actor identity; retained deterministic rejection, typed conflict and authorized recovery; complete original history and compatible result readers. |
| POL | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§1–2, 5–6 | Current activated permission/approval, limited receipt/cost views, genuine underlying return evidence and immutable original terms. |
| SCN | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), RET-01/03/04/09/10/11/13, REL-04/08 | Offline source, conservation, stable duplicate/restart recovery, preserved accepted claim and historical allocations. |
| QA | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§2–7, 9–10 | Independent persisted views, stale/duplicate/race/failure variants, exact arithmetic, authority and honest unknown outcomes. |
| AUTH | [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md) | Current Master employee/session/device/permission enforcement; historical authority is not a fresh grant. |
| ORD | [Ordinary return qualification](../../contracts/LOCAL-ORDINARY-RETURN-QUALIFICATION.md), “Qualification, acceptance and conservation”, “Original history, compatibility and recovery” | Exact genuine acceptance, original owner and predecessor history; immutable decisions; stock and actual payout remain distinct. |
| OWN | [Local completion](../../requirements/OWNER-DIRECTIVE.md), [elapsed windows](../../requirements/OWNER-RETURN-ELAPSED-WINDOWS.md), [device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md) | Synthetic local work, inclusive elapsed deadline and immutable timely submission, honest unrun/deferred results; central held. |
| BASE | [Frozen RSD cases](../return-stock-disposition/cases.md), RSD-003, RSD-008–013 | Unchanged CORE quantities, one-unit stale competitor and original identity/source recovery. |

## Exact fixture and refusal oracle

[fixtures.json](fixtures.json) contains conceptual business facts, not API fields,
storage structures or a prescribed validation algorithm. `A-CORE` denotes the exact
genuine acceptance bound to the original sale/portion. `D0`, `D1` and `D2` denote
the actual observed CURRENT DISPOSITION revisions before, after one, and after
both one-unit posts. They are opaque labels; do not invent a counter value, derive
revision from time or substitute an acceptance, entitlement or whole-store revision.
All other required mutable assertions are current in the isolated stale case.

| CORE cut | Sellable quantity/value | Current accepted quantity already disposed/cost | Still awaiting disposition/cost | Availability |
| --- | --- | --- | --- | --- |
| C0: accepted/unposted, D0 | 2 / 80.00 | 0 / 0.00 | 2 / 40.00 | 2 |
| C1: one unit posted, D1 | 3 / 100.00 | 1 / 20.00 | 1 / 20.00 | 3 |
| C2: remaining unit posted, D2 | 4 / 120.00 | 2 / 40.00 | 0 / 0.00 | 4 |

At every cut, original accepted quantity is cumulatively 3, original unused return
entitlement is 1 unit/50.00, this accepted refund remains due 100.00, actual current
payout is 0.00 and drawer cash is 500.00. The original sale remains 4 units, paid
200.00 and issued cost 80.00. The earlier accepted/refunded/disposed one-unit return
at cost 20.00 and later acquisition of one unit at 60.00 remain joined. Each current
unit post adds exactly 1 EACH/20.00; it never reuses the unaccepted one-unit entitlement.

For **every refusal**, assert zero new disposition/source consumption, inventory
quantity/value, entitlement, refund/payment, cash, sale/tax/replacement, customer
credit or business journal/outbox effect. Previously committed acceptance,
inspection, stock, obligation and historical evidence remain. A permitted security
or refusal/recovery audit is distinct from a new business effect.

`R-STALE` is the durably retained original refusal for the unchanged stale request:
REJECTED, stale CURRENT DISPOSITION conflict, the original operation/actor/source,
asserted D0 and refusal-time D1 where these details are authorized, and no business
effects. Capture and compare its **exact immutable business result**, including its
stable code, permitted resolution details and result identity under the supported
result schema. Transient transport envelopes and newly authenticated credentials
do not redefine the original request or result. A separately authorized current
screen may show C2/D2; it must not replace R-STALE with new exhaustion details,
current revisions, a committed result or a recomputed refusal. If the public
projection omits a private field, verify it through an independently authorized
reader rather than granting extra rights to the retrying employee.

The timing support uses an authoritative customer receipt at
2026-10-01T10:00:00.250000Z, applicable captured/current ordinary periods of 14 days,
and exact expiry 2026-10-15T10:00:00.250000Z: **336 elapsed hours**. The immutable
original Master submission is exactly at expiry and is timely. Later qualification,
acceptance and disposition do not make it late. Those applicability and acceptance
facts must already be genuine; this refinement grants no eligibility, defect or
partial-delivery policy and does not choose a period from caller input.

## Remaining determinations and execution boundaries

| Item | Frozen boundary |
| --- | --- |
| U-ASSERTION-PRECEDENCE | The permitted requirements require correct original acceptance and current affected revision, but do not order those two checks for a fresh request that violates both. RSDF-002 freezes isolated acceptance-only and stale-only behavior, and no effects for the mixed request. It does not choose the mixed request's first error or invent a literal acceptance-error code. A precedence-specific oracle needs a separately versioned authoritative public clarification; the fixed conservation assertions remain required. |
| U-NATIVE-BINDING | An executor must bind CORE, its actual acceptance and earlier/partial disposition history to genuine original production reads and durable source reconstruction. A caller assertion, accepting controlled port or recreated balance does not do this. If binding or isolated revision input cannot be established, record the affected run as BLOCKED/NOT RUN with the actual verification or implementation gap. It cannot become an authoritative stale refusal, a mock PASS or automatically a new owner policy decision. |

Use actual production persistence (L2), the protected same-device adapter and real
admitted Client-to-Master LAN communication (L3). Required installed recovery and
authority journeys also use L4; deterministic races/faults use L5. Read result,
source, stock/value, entitlement, refund/cash and journal/outbox from fresh current
authorized readers. Controlled-port/domain observations are supplemental only.

Use healthy LAN, WAN-offline N1/N2, N3 partition/reconnect, N4 stale/duplicate/lost
reply/concurrent delivery, N5 process/storage failure and N7 activated permission
changes as specified per case. All required Windows, macOS, Android, physical
iPhone and physical iPad Master and Client roles remain applicable; record actual
platform/minimum OS, production driver, frozen version, tested revision, schedule,
prerequisites and evidence separately. Central implementation/verification remain
held. Emulator/simulator/physical-device and owner runs keep separate NOT RUN
results until actually executed. This refinement does not complete the full RSD,
return, recovery or platform register.
