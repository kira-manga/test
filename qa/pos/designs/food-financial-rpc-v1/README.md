# FOOD financial RPC — version 1

This specification covers the explicitly selected `FOOD_CASH_FINANCIAL` remote
application lane for existing restaurant/café checks. It specifies expected
behavior; no case has been executed. [freeze.json](freeze.json) identifies the
immutable version, [cases.md](cases.md) contains 32 finite cases, and
[fixtures.json](fixtures.json) supplies independent numeric expectations.

The lane permits normalized BeginCollection and FinalizePaid through
`sales.food.stock` /2, ApplyOriginal through `sales.food.payment` /1, its bounded
protected reads, and exact original-result Lookup. The procedures are
`pos.food-cash-financial.read`, `.execute` and `.lookup`, version 1. Profile
selection is explicit and fixed to the actual original remote connection.
An existing `FOOD_CHECKS` attachment keeps its selected profile.

Draft/Add/Send, kitchen work, handoff, refunds, UNKNOWN resolution, approvals,
physical Start, caller RecordOriginal and legacy financial execution are outside
this lane. Existing preparations and genuinely retained native originals are
prerequisites, not artifacts this lane may reconstruct. Missing distributed
physical custody remains a missing production capability for remote fresh CASH
collection. A matching DTO, descriptor, digest or local file does not fill it.

## Source citations

Case citations use these identifiers and the specified source sections. The
acceptance register and quality plan provide original scenario/gate anchors;
the new contract defines this bounded lane. A reference means applicable coverage
within the lane, not completion of an entire original scenario or gate.

| ID | Source and relevant sections |
| --- | --- |
| CF | [FOOD financial RPC contract](../../contracts/LOCAL-FOOD-CASH-FINANCIAL-RPC.md): Fixed scope; Financial behavior and current Master authority; Journal and original-result continuity; Failure and verification boundaries |
| OP | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md): §2 ownership; §3 saved prices; §4 cash custody; §5 separate states; §6.1 ingredient timing; §7 preserved exceptions; §9 actual collection; §10 exact tax/receipt postings |
| DC | [Original domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md): §§4.4, 4.6–4.7 source/stock/money; §§5.1–5.4 canonical identity, atomic commit, recovery and safe errors; §6 protected projections; §§7–8 original recovery |
| AS | [Original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): named scenario IDs in each case |
| Q | [Original test/quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): §§2–6 invariants/layers/fixtures/variants/arithmetic; named Q-gates; §14 platform and peripheral qualification |
| TG | [Original technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md): §3 foundation P2pKit/atomic-operation gates; §8 real typed protected transport |
| CP | [Original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md): §§1–2 current grants and scoped financial/receipt visibility; §3 saved collection quotes; §8 localized recovery UX |
| MA | [Master-authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md): current employee/device/session/policy checks independent of Client state |
| DV | [Device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md): required non-device verification and distinct deferred device campaign |
| OD | [Independent-verification directive](../../requirements/OWNER-DIRECTIVE.md): independent frozen expectations, genuine integration and honest outcomes |
| KA | [Kitchen-availability decision](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md): blocked unpaid drafts do not authorize collection or sending |
| KE | [Empty-kitchen decision](../../requirements/OWNER-FOOD-EMPTY-KITCHEN-STATUS.md): authorized actual empty order reports `NO_UNSENT_WORK`, never proof from absent data |
| CI | [Current RPC identity](../../contracts/local-rpc-current-identity-v1.md): original credential, current authority, exact SDK association and credential cleanup |
| PS | [Physical-session contract](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md): exact authenticated lifetime, protected callbacks, retirement and preserved physical/business originals |
| BC | [Business bearer carrier](../../contracts/local-business-rpc-request-carrier.md): exactly 52 copied bytes |
| RC | [Request cleanup](../../contracts/local-business-rpc-request-cleanup.md): copy/borrow completion, single claim, 256 retained inputs, 30-second reaping and exact shutdown census |
| PV3 | [Current unpaid FOOD version 3](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE-V3.md): complete original item postings, ordinary sent/served work, unavailable states, version selection and no fallback |

F13 is the transport qualification reference in the assigned public RPC contracts.
Its original requirement anchors here are TG §§3/8 and Q-SEC-01/02/06/09; no
additional original scenario named F13 is invented.

## Fixtures and exact observations

Every case starts with an independent synthetic fixture reset, except its stated
ordered actions. Logical identities A/B, check, collection, attempt and operation
are distinct. Real native runs bind those names to actual admitted identities and
genuinely retained sources; the run records the exact association and revisions.
Synthetic descriptors/bearers alone are never qualified credentials or sources.
The JSON contains semantic fixture data, not a proposed wire schema.

All posted money uses EGP integer minor units. The mixed quote has net 50,011,
tax 7,002 and payable 57,013. Its saved batches specify their original rounded
postings. Three portions already issued three bread units and 450 g meat. Begin
reserves only the remaining two bread units and 300 g meat: on-hand remains
7 / 1,050 g, reserved becomes 2 / 300 g, available becomes 5 / 750 g. A genuine
original cash fact records 60,000 received and 2,987 actual change; applicable
collection is 57,013. One application makes the recorded drawer ledger 157,013
from opening 100,000. Finalize adds no cash or stock movement.

Observe the authoritative check/collection, original quote/batches, independent
stock and cash ledgers, original-payment identities/application, paid documents,
operation result, immutable business audit, journal/outbox and Client recovery
journal as applicable. Use a separately authorized verification view or fresh
persistence connection for assertions; an unauthorized RPC caller must never gain
these inspection rights. Do not use only a returned success flag or mocked calls.

For a refused operation, compare the complete pre/post business cut. Expect no
new collection lock, reservation/issue/restoration, payment capture/application,
cash movement, paid document, ownership transition or downstream business job.
Existing native facts, reservations, committed effects and unresolved journals
remain intact. A permitted security audit or durable rejection record is distinct
from a business effect. An opaque Master `UNAVAILABLE` response can satisfy a
safe denial; unauthorized payloads and false business success cannot.

Lookup outcomes distinguish exact recorded results, identity conflict,
writer-qualified absence and unavailable/deferred results. Transport failure is
never authoritative absence. In this never-reinvoke lane, even qualified absence
does not trigger automatic Stage, Submit, physical capture or a replacement ID.
An unsupported original refusal source remains unresolved and unavailable with
no false terminal acceptance or application ACK.

The behavior clarification for ApplyOriginal is explicit: a non-mutating
pending/already-applied outcome uses current CASH_READ and exact original
ownership/source. Retained-operation disclosure additionally requires current
original-recovery access. COLLECTION_ATTEST is required for new accounting, not
as an extra read gate merely because the outcome is reached through Execute.
This distinction does not qualify unsupported original refusal sources.

## Verification layers and variants

| Label | Meaning and permissible claim |
| --- | --- |
| S | Supporting non-device contract/controlled-port tests: exact canonical membership, immutable identities, permission decisions, bearer custody and deterministic barriers. DATA/descriptor fixtures establish these bounded observations only. |
| P | Required non-device production persistence/runtime tests: actual shared services, current-schema production storage and fresh-connection ledger/result/journal observations. Controlled native ports must be identified; they do not establish real native custody or admitted RPC. |
| R | Genuine admitted RPC/native integration: matching suitable official SDK, actual protected callback/lifetime, qualified device/employee/session storage, real original custody and authoritative durable commit/disclosure. A real non-device environment can satisfy R if it supplies all those facts. Missing production integration is development work. |
| U | Shared application behavior against the selected production lane and durable journal, in Arabic and English. Controlled service observations establish only the exercised presentation/journal boundary. |
| D | Installed emulator/simulator/physical/peripheral campaign. Use the same case inputs/expectations and record named OS/device, minimum supported OS, roles, topology, peripheral and source qualification. Physical iPhone and iPad are separate. |

N2 is the default: healthy LAN/master with WAN unavailable and no standby. Positive
financial cases also use N0/N1. Mutations require N4 duplicate/lost/reordered delivery
and N5 commit-boundary failure; authority cases use N7 activation; reconnect uses
N3. Coordinate races with observable barriers and recorded schedules, never sleeps.

Run applicable R/U/D cases for Windows, macOS, Android, iPhone and iPad master and
client roles, with critical permission/recovery/lifecycle pairings explicitly
recorded. One-device equivalence uses the protected same-device adapter; it is
not evidence of these new remote procedures. Minimum OS/device/peripheral facts
are not fixed by the assigned requirements and must be supplied by the supported
compatibility declaration before execution. Their absence is a recorded gap, not
permission to omit a platform. No live money, real customer data or central service
execution is required or authorized by this design.

An executor maps semantic inputs to public typed forms without changing their
keys, canonical variant, money, ownership, source relations, grants, assertions or
failure schedule. Runtime-issued credentials/revisions/native lifetime values are
recorded exactly and retained within their logical fixture binding. A missing
public shape requires contract clarification, not an implementation-derived oracle.

## Scope of coverage and outcome recording

| Cases | Required focus |
| --- | --- |
| FFRC-001–003 | Fixed profile, canonical body allowlist, compatible read selection and no fallback |
| FFRC-004–009 | Saved quote, unsent reservation, zero/positive permissions, genuine original accounting, coverage and finalization |
| FFRC-010–013 | Idempotence, complete identity, native source binding, missing/refusal preservation |
| FFRC-014–017 | Own protected observations, separately granted receipt lookup, exact discovery, complete current payable |
| FFRC-018–022 | Current authority at admission/commit/disclosure, activation, owner change and original recovery |
| FFRC-023–028 | Durable Stage/Submit/acceptance, lost reply, restart, physical lifetime and disconnected Client |
| FFRC-029–032 | Supported bearer, exact callback ownership, retained capacity/reaping and completed shutdown cleanup |

This is partial coverage of the broader original restaurant/collection/recovery
requirements. It does not complete fresh remote CASH capture, kitchen Send,
refund/return execution, supervisor recovery, fiscal qualification or all 141
scenarios. Central implementation and verification remain held. Device campaign
#63 and owner acceptance #61 remain separate; neither may absorb missing code or
failed required non-device tests. Application ACK observations do not establish
SDK transport Receipt ordering or resolve the separate P2pKit #543 dependency.

Each execution record must name the frozen case/version, tested revision,
actual layer, platform/minimum OS and roles, native/source qualification, network
profile, unchanged inputs, exact observed ledger/result/cleanup events and evidence.
Start every case as `NOT RUN`; use PASS/FAIL/BLOCKED/INVALIDATED distinctly and
retain failures. No execution result or implementation completion is claimed here.
