# Retail customer-receipt batch editor — design v1.1

State: **READY_FOR_REVIEW**. Expectations are proposed version 1.1 and are held
stable for review. This is not an execution result or a freeze approval.

This focused design covers the additive `RETAIL_CUSTOMER_RECEIPT` version2 input
and the connected page-specific multi-portion editor. An accepted selection is
one immutable `sales.customer-receipt.write` version1 operation containing all
chosen portions. The single-portion application form version1 stays compatible.

All fixtures are synthetic. Every execution outcome is `NOT_RUN`; every concrete
execution binding is `UNBOUND`. No application revision, native driver, admitted
RPC result, installed-device result or owner acceptance is asserted.

## Sources and citation keys

| Key | Normative source and sections |
| --- | --- |
| B-INPUT | [Batch editor contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT-BATCH-EDITOR.md), introduction and **Shared public application inputs**, including caller selection order and canonical command order |
| B-EDITOR | [Batch editor contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT-BATCH-EDITOR.md), **Connected editor and paging** |
| R-WRITE | [Customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), **Scope and authority** and **Public write contract** |
| R-RESULT | [Customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), **Success, failure and recovery** |
| R-READ | [Customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), **Protected read contract** |
| R-APP | [Customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md), **Required verification / Shared application workflow** |
| O-SCALAR | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2 |
| O-COMMAND | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§5.1–5.4 |
| O-RETAIL | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2,5,8,8.1,8.3 |
| O-POLICY | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§5–7, especially §7 step1 |
| O-SCENARIO | [Acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), cited stable RET, REL, CFG and UX IDs |
| O-QUALITY | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–7,10–12,16 and cited Q-gates |
| O-OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), **Test-design separation**; [Master authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md) |

RET-01/02/09/10/11/12/13 supply relevant original-receipt, scope, immutable
evidence and actual receipt-date obligations. These cases cover the counter
observation portion of those requirements. They do not decide a return, apply
14-/30-day rules, allocate an ambiguous partial return to a date, record earlier
unpaid release, complete delivery/COD or satisfy the whole return scenario.

## Artifacts and layers

- [cases.md](cases.md) contains stable case IDs, variants, actions and oracles.
- [fixtures.json](fixtures.json) contains frozen candidate logical inputs, exact
  quantities, boundary mutations and deterministic directory recipes.
- [bindings.md](bindings.md) states the required concrete execution boundaries.
- [outcomes.json](outcomes.json) records only unrun outcomes and missing bindings.

Cases labelled `L1_SCRIPTED` observe shared input, presentation and staging with
controlled ports. Their assertions are limited to that boundary. They cannot
prove a native initiating journal, a Master transaction, current authoritative
permission checks, durable recovery or admitted RPC.

Cases labelled `L2_NATIVE + L3_REAL` require separate executions against the
production persistence path and protected same-device adapter, and against a
genuinely admitted local RPC client and authoritative Master. Read durable facts
from a fresh connection after commit/restart. Installed workflow checks are
`L4_APP`; named physical platform/owner checks are `L6_DEVICE` and stay separate.
Central services remain deferred and are not replaced by a synthetic service.

The target matrix is Android, Windows, macOS, iPhone and iPad in applicable
Master/client roles. Shared Android/Desktop/Apple behavior, each production
SQLite driver and each required real platform role need their own evidence.
Simulator or scripted evidence cannot qualify physical Apple devices.

## Common expected invariants

For the main fixture, original sold quantities are **8 unit** and **6.500 kg**.
Recorded quantities before the new observation are **1 unit** and **1.250 kg**.
Submitting **3 unit** and **2.375 kg** once yields **4 unit**, **3.625 kg**, head
revision **3**, and event count **3**. Remaining unobserved quantities are
**4 unit** and **2.875 kg**. Neither row's quantity is applied to the other row.
Quantity assertions compare exact value and original unit/scale. The frozen
initiating request stays exactly identical during recovery.

Every accepted observation preserves sale, original paid Finalize evidence,
stock, valuation, tenders, drawer, entitlement, return/refund and kitchen state.
Every refused or unstaged operation adds zero receipt events and changes none
of those business facts. A durable rejection/result audit, when specified by
the command contract, is not a receipt event or a business effect.

Success requires the matching canonical committed envelope and immutable result;
denied, stale, held, cancelled, missing, malformed and unknown outcomes never
display receipt success. Recovery retains the original operation, body, actor,
observed head revision, time and Cairo confirmation. It never requests a second
physical handover or creates a replacement operation.

## Version 1.1 clarification

The committed-result oracle contains the documented actual sale, original event
operation, new head revision, original receivedAt/Cairo zone and recordedAt,
with the canonical committed envelope (R-RESULT, R-APP). The all-row staged
review uses B-EDITOR; exact event quantities, cumulative head quantities and
unchanged business facts are inspected through protected reads and durable
observations (R-READ, R-WRITE). These are separate observations.

At the64-event cap every original event remains retained. Authorized inspection
uses the latest event locator or explicitly known original operation IDs
(R-READ, R-APP); this does not introduce an unrestricted event roster.
All numeric, immutable-request, refusal, authority and native obligations
are retained.

## Concrete gaps retained for execution

The behavior-only inputs do not define a production test API, exact serialized
form wrapper, native journal inspection interface, storage byte accounting,
admitted RPC fixture or the literal customer-receipt committed result code.
These are `UNBOUND` in the binding register. Binding must implement the stated
logical fixtures and oracles without changing them. A codec-dependent boundary
that cannot be constructed must be reported as an explicit gap, not passed.

No new business or owner decision is needed for the numeric or ordering oracles.
The design does not invent error precedence when one input violates several
rules; such cases must refuse without effects, while the stable refusal family
is asserted only where the fixture isolates the corresponding rule.
