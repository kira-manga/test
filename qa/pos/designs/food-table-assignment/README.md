# FOOD table assignment — frozen specification

Version: FTA-v1, frozen 3 November 2026. Every case is NOT RUN. No tested
implementation revision or application outcome is asserted.

This specifies the bounded #29 / LF-ORDER-03 workflow, under #6: explicitly
assign an existing eligible restaurant/café DINE_IN check to a genuine active
same-branch table under its active floor, and move that check between such
tables. The check's food order remains unchanged. Its separately typed table
association is the only business state changed by this command.

Configured tables do not imply free/occupied status. This specification introduces
no exclusive occupancy, guest-count, seat-allocation, split/merge, legal or payment
policy. Those original requirements retain their own coverage obligations.
Central implementation and verification remain held.

## Authoritative sources

References below identify observable requirements, not execution evidence.

| Reference | Source and section |
| --- | --- |
| TA-OBS | [Table assignment contract](../../contracts/LOCAL-FOOD-TABLE-ASSIGNMENT.md), “Protected observation and explicit command”: protected current check/binding observation; genuine absence; explicit action; current owner and ORDER_EDIT/PERFORM |
| TA-EXPECT | Same contract, “Protected observation and explicit command”: exact observed order, optional binding, floor and table storage revisions |
| TA-ELIG | Same contract, “Eligible operation and destination”: existing restaurant/café DINE_IN check, not work-closed, no pending handoff |
| TA-DEST | Same section: actual same-branch membership, active/current destination, valid move off a retired source, safe source/destination proof |
| TA-REV | Same section: first binding revision 1; each successful replacement, including a distinct same-destination command, is observed binding revision + 1; exact retry retains the original |
| TA-CONS | Same contract, “Conservation, history and recovery”: association-only mutation, immutable food order/reference/seat notes, preserved financial/preparation identities, atomic closure |
| TA-REC | Same section: original operation/request recovery, private-state retirement, actual authoritative authorization and BEFORE sources/resources |
| TA-CLIENT | FTA-037–FTA-040 acceptance refinement of TA-EXPECT/TA-REC and BLUE-5: validate typed results before retention/ACK/pending changes, exact saved form version 1 and equality-only restoration pins |
| FD-READ | [Floor directory contract](../../contracts/LOCAL-FOOD-FLOOR-DIRECTORY.md), “Read and application behavior” and “Public application binding”: protected reads, one response's current parent, ID/revision selection, no bill/owner/financial projection |
| FD-CONFIG | Same contract, “Observable configuration” and “Mutation and authority”: stable definitions, fixed table floor, active parent, current permissions, explicit atomic retirement |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory independent verification/retry/concurrency/fault/permission/restore coverage |
| MASTER | [Master authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets: current authoritative employee/session/device/policy checks, stale Clients and in-progress revocation |
| DEVICE | [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), all bullets: required non-device integration remains distinct from deferred device/owner acceptance |
| OP-2 | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 “Accounts, ownership and everyday access” |
| OP-5 | Same source, §5 “Order, preparation, fulfillment and settlement are separate” |
| OP-6 | Same source, §6 and §6.1: restaurant/café channels and original kitchen issues/reservations |
| OP-11 | Same source, §11 restaurant/café baseline |
| BLUE-4 | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §4.4: versioned owned order, table moves preserve preparation/order identity, separate collection lock |
| BLUE-5 | Same source, §§5.1–5.4: original semantic operation, authoritative transaction, durable result/recovery, safe error taxonomy |
| BLUE-6 | Same source, §6: explicit protected projections and current authorization |
| BLUE-8 | Same source, §8: coherent complete recovery cut, fresh target identity/sessions, preserved historical actors |
| POLICY | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §1 and §8: activated current grants, scoped authority, truthful localized recovery |
| T15 | [Original task catalog](../../requirements/original/POS_AGENT_TASKS.md), T15 “Orders, ownership and bill structure”, including table/order selection/move and leave guards |
| SCENARIO | [Acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), listed stable scenario IDs |
| QUALITY | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, §7, §9–12, §14 and the listed Q-gates |
| PLATFORM | [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §4 platform host qualification; QUALITY §4.3/§14 |

## Fixed fixture and observation rules

[fixtures.json](fixtures.json) fixes the synthetic identities, decimal integers,
source-state variants, operation IDs and case manifest. [cases.md](cases.md)
fixes actions, schedules and expected observations. Each variant starts from its
own isolated reset; cases never depend on a previous case's execution.

The primary check's quoted values are EGP minor units: three portions each net
10,000 plus illustrative tax 1,400; merchandise net 30,000, tax 4,200, gross
34,200. The pinned service charge is net 3,000 plus tax 420, gross 3,420. Payable
is 37,620; confirmed cash is 10,000; remaining payable is 27,620. The previous
collector's drawer contains opening 100,000 + actual collection 10,000 = 110,000.
The current owner's separate drawer remains 50,000. These are synthetic pinned
amounts, not a new tax or service-charge policy.

Two burger portions have already issued exactly two bread units and 300 g meat.
From opening bread 10/meat 1,500 g, available balances are bread 8/meat 1,200 g.
One burger task is preparing and one is queued; the tea portion is unsent. There
are exactly three original portion IDs and two original task IDs. Assignment
does not add a task, portion, send, issue, reversal, reservation, collection,
refund, cash movement or receipt. Paid-unsent and uncertain-collection variants
have their own exact frozen balances.

All success and rejection cases apply conservation oracle C0: the entire food
order, its storage revision, creator/current owner, service reference/seat notes,
line/portion IDs and quantities, price/tax/charge snapshots, collection locks and
attestations, previous actors/custody, preparation/fulfillment and existing
stock/money/receipt history are unchanged by assignment. Existing durable source
records remain immutable. Success creates/replaces the typed binding and the
required operation/audit/history closure only. A permitted association outbox
cannot cause financial or preparation replay.

Oracle R0 for refusal is no association or unrelated business effect from the
refused command. A normal durable rejected-command result may be retained; it
does not constitute a business effect. In races, explicitly scheduled independent
commands may make their own listed changes. R0 does not erase those changes.

Use fresh protected reads and fresh production database connections after commit
and reopen to compare all of these observations. A return value, fake gateway,
pure reducer or self-attested source record does not prove persistence, admitted
RPC, authoritative authorization or source provenance. Seed pre-existing state
through qualified synthetic provisioning/production paths and obtain actual
required BEFORE sources. In particular, F-ASSIGNED's original revision-1 binding
must be produced by the original seed command, not an accepting history default.
If the frozen state/source cannot be established, record BLOCKED.

## Traceability and frozen case IDs

Every listed original scenario and gate is covered only for its relevant table
assignment invariant/variant. This does not close its whole original trigger,
the restaurant rehearsal, #29, #6, or the 141-scenario register.

| Cases | Requirement references | Original scenario links | Relevant engineering gates |
| --- | --- | --- | --- |
| FTA-001, FTA-008, FTA-024 | TA-OBS, FD-READ, BLUE-6, OP-2 | OWN-03 | Q-SEC-06, Q-NAV-06 |
| FTA-002–FTA-007 | TA-ELIG, TA-DEST, TA-REV, TA-CONS, OP-5, OP-6, BLUE-4, T15 | OWN-03, KIT-01, KIT-02, KIT-09, TAX-03, PRC-01 | Q-DB-03, Q-RES-02, Q-UX-07 |
| FTA-009–FTA-013 | TA-ELIG, TA-DEST, FD-CONFIG, OP-2, BLUE-5 | OWN-01, OWN-03, TAX-07 | Q-SEC-01, Q-SEC-07, Q-SEC-09 |
| FTA-014–FTA-019 | TA-OBS, TA-ELIG, MASTER, OP-2, POLICY | OWN-01, OWN-03, OWN-04 | Q-SEC-03, Q-SEC-04, Q-SEC-06, Q-RES-01 |
| FTA-020–FTA-023 | TA-EXPECT, TA-DEST, TA-REV, MASTER, FD-CONFIG | OWN-03 | Q-RES-01, Q-DB-03 |
| FTA-025–FTA-029 | TA-REC, TA-CONS, BLUE-5, OWNER | KIT-02, REL-03, REL-04, REL-10, PAY-04 | Q-RES-02, Q-RES-04, Q-DB-03, Q-DB-04, Q-DB-06 |
| FTA-030–FTA-031 | TA-REC, MASTER, OP-2, T15, POLICY | OWN-02, CASH-06, REL-03, REL-04 | Q-SEC-04, Q-NAV-03–Q-NAV-07, Q-UX-05 |
| FTA-032–FTA-034 | TA-OBS, TA-CONS, PLATFORM, POLICY, DEVICE | REL-01, REL-03, REL-07, UX-04 | Q-SEC-02, Q-RES-03, Q-RES-04, Q-UX-01–Q-UX-04, Q-NAV-10 |
| FTA-035–FTA-036 | TA-REC, TA-DEST, BLUE-8, BLUE-5, DEVICE | REL-04, REL-09 | Q-DB-09, Q-DB-10, Q-RES-08–Q-RES-10, Q-SEC-09 |
| FTA-037–FTA-040 | TA-CLIENT, TA-EXPECT, TA-REC, BLUE-5, OWNER | REL-03, REL-04, OWN-02 | Q-RES-02, Q-SEC-07, Q-NAV-03, Q-NAV-06, Q-NAV-07 |

## Layers, platforms and network variants

L2 uses genuine production persistence and command/authentication handling. L3
uses admitted real P2pKit and the protected same-device gateway, with the same
business and authorization checks. L5 applies saved fault/race schedules to those
real paths. L4/L6 observe the actual application/installed platform behavior.
Supporting L0/L1 checks never replace these obligations.

ALL-MASTER and ALL-CLIENT include Windows, macOS, Android, iPhone and iPad. Run the
critical workflow on each required master and across risk-based Client pairs;
record each actual pair. One-device runs use the protected local adapter. Apply
each relevant native production SQLite driver, not a JVM stand-in. Device and
installed-platform evidence remains separate: genuine non-device native
persistence/restart integration is #59; pending emulator/simulator/installed runs
are #63; owner acceptance is #61. NOT RUN, BLOCKED, FAIL and PASS remain distinct.

N0 = healthy LAN; N1 = WAN unavailable/LAN healthy; N2 = WAN unavailable/no
standby; N3 = Client-Master partition/reconnect; N4 = duplicate/reordered/lost
delivery/concurrency; N5 = process/storage/lifecycle failure; N7 = local activated
permission/configuration changes. Restoration uses a genuine supported local
coherent backup or optional standby. Do not execute central services or central
verification to satisfy this design.

## Explicit pre-execution binding gaps

| ID | Status | Missing exact binding and required treatment |
| --- | --- | --- |
| U-API | UNBOUND | Actual protected association read, mutation/recovery DTOs, codec signatures, command/form identifiers, registered gateway endpoints and result shape. Map the frozen semantic inputs to a supplied public contract; do not infer an API from implementation internals. |
| U-ERROR | UNBOUND | Exact stable success/refusal codes, localized keys/arguments and protocol refusal shape. Cases fix success/refusal and effects; actual code assertions need a public binding. Representative blueprint errors are not selected assignment codes. |
| U-WIRE | UNBOUND | Exact versioned canonical request/result bytes and semantic-digest fixtures, including retry/session/authority compatibility. Names alone do not provide golden bytes. |
| U-HISTORY | UNBOUND | Exact durable mutation/history closure, actual producer/BEFORE resource proofs and native retained-history format, including malformed source fixtures for FTA-036. Source attestation or a permissive default cannot satisfy this. |
| U-RUNTIME | UNBOUND | Actual independently executable production database/admission/restart/fault/consistent-local-restore bindings and recordable tested revision. An unavailable required non-device path is BLOCKED, not deferred device acceptance. |
| U-OS | UNBOUND | Final supported minimum OS/CPU matrix and actual runner/device identities. Original qualification candidates are recorded in fixtures; candidates do not certify product support or authorize dropping a required platform. |

The supplied public contract resolves the bounded business policy: permission,
owner/eligibility, exact revision comparison, retired-source movement,
same-destination commands, nonexclusive tables and immutable order/financial
values. No further owner business decision is required for these frozen cases.
The gaps above block their corresponding exact binding/execution claims.

FTA-v1 freezes cases, inputs, assertions and expectations before execution. Binding
notes and outcomes must identify this version and the actual tested revision.
An expectation correction requires an independently derived new version with a
rationale and preserved FTA-v1 results; never weaken a refusal/conservation oracle
to fit observed code. No case has been executed by this specification.
