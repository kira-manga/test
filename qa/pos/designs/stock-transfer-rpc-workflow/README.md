# Stock-transfer RPC workflow supplement

Design version: `stock-transfer-rpc-workflow-v1`. Freeze state: FROZEN.
Frozen at `2026-11-04T08:40:51Z`; expectations must be preserved before execution.
All cases and required variants are **NOT RUN**. This is a requirements-derived
specification, not implementation, review or runtime evidence.

This supplement covers the closed `STOCK_TRANSFERS` attachment for the original
Master and selected Client: route/profile/body selection, permitted reads,
shared inventory navigation, exact retained intent, result Lookup and durable
ACK. It preserves the [local-inventory-transfer-v1](../local-inventory-transfer-v1/)
freeze by reference. It neither replaces that freeze nor claims to restate its
full valuation, transfer or recovery coverage.

Only the existing normalized same-branch, company-owned RELEASED warehouse
Transfer is in scope. Opening stock, receiving, counting, inspection, recall,
supplier custody, cross-branch transfer, cost correction and migration remain
excluded from this attachment. Their required original workflows remain in
scope elsewhere; excluding them here does not make them optional.

The three supporting groups may use deterministic contract or UI probes. Their
success would prove only the named support assertions. Four production groups
require complete application paths with genuine Master authority, authenticated
selected-Client communication, production persistence and original intent-journal
custody. An in-memory substitute, UI screenshot, JVM support test or compilation
cannot qualify a native production group.

| Group | Cases | Evidence boundary |
| --- | --- | --- |
| ST-RPC-GS1 | S01–S02 | Closed profile/routes/body/read contract support |
| ST-RPC-GS2 | S03–S04 | Original retained intent, uncertainty and ACK support |
| ST-RPC-GS3 | S05–S06 | Shared navigation/editor/destination and disclosure support |
| ST-RPC-GP1 | P01 | Whole production attachment transfer and its narrow refusals |
| ST-RPC-GP2 | P02 | Whole production authority, custody and current disclosure |
| ST-RPC-GP3 | P03 | Whole production uncertainty, durable restart and ACK |
| ST-RPC-GP4 | P04 | Production unavailability and unchanged legacy compatibility |

The full stable IDs use the `ST-RPC-` prefix. [cases.md](cases.md) holds the
normative steps and assertions; [fixtures.json](fixtures.json) fixes independent
synthetic data, exact arithmetic, variants and input recipes;
[results.json](results.json) starts with no observed outcome or tested revision.

## Requirement sources

`A` means [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md),
revision 1.2. `B` means [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md).
`Q` means [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).
`C` means [POS_COMPANY_POLICIES_AND_CATALOG.md](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md).
`O` means [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md).
`T` means [POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md).
`W` means the expressly assigned behavior-only
[local-stock-transfer-rpc-workflow.md](../../contracts/local-stock-transfer-rpc-workflow.md),
including its current source-SKU quantity-read requirement for retained-result
disclosure. `W` citations name its exact headings.

| Original IDs | Exact source sections | Supplement purpose |
| --- | --- | --- |
| STK-04, CAT-05, STK-05, STK-06, PUR-13 | A: “Sellable stock, receiving and counts”; “Product capabilities, identity and production”; “Purchasing, receiving and supplier settlement”. B §2.1 “Required scalar contracts”, §4.5 “Stock, custody, counts and transfers”. O §8 “Retail, stock availability, returns and exchanges”, §11 “First-release feature baseline”. | Exact available position, unit/lot/serial identity, duplicate transfer, independent quantity/value assertions |
| OWN-01, OWN-02, CFG-05, CFG-06, CFG-07 | A: “Identity, order ownership and table/bill operations”; “Company permissions, report scope and approvals”. C §2 “Reports, exports and operational alerts”. B §4.2 “Local authentication and approvals”, §6 “Procedure groups and read contracts”. | Branch/actor/device isolation, current activation, distinct quantity/cost access, non-authoritative notification ACK |
| REL-03, REL-04, REL-08, REL-10, UX-06 | A: “Runtime, synchronization and recovery”; “Setup, daily interface and training”. B §5.1–§5.4 “Command envelope, transaction result and error contracts”, §7 “Journal, sync, idempotency and central ingestion”, §10 “Versioning, migrations and compatibility”. C §8 “Everyday interface and operational recovery”. | Original identity, unknown outcome, restart, compatibility and honest failure |
| Q-DB-03, Q-DB-04, Q-DB-06; Q-SEC-01, Q-SEC-02, Q-SEC-04, Q-SEC-06, Q-SEC-07, Q-SEC-09; Q-RES-01, Q-RES-02, Q-RES-04, Q-RES-13 | Q §7 “Room, storage and crash consistency gates”, §9 “Authentication, tenancy and transport security”, §10 “Fault, race, recovery and reconciliation matrix”. T §8 “P2pKit and typed transport integration”. | Actual persistence/communication, current authority and failure/race proofs |
| Q-NAV-01, Q-NAV-03, Q-NAV-04, Q-NAV-05, Q-NAV-06, Q-NAV-07; Q-UX-01, Q-UX-02, Q-UX-03, Q-UX-04, Q-UX-05 | Q §11 “Navigation 3, Koin, Coil and application behavior”, §12 “Localized simple UX and business rehearsals”. C §8 “Everyday interface and operational recovery”. | Shared workflow, immutable review, guarded navigation and account isolation |

These are coverage contributions, not passes or closure of the original scenario
rollups. STK-06 also requires receiving/inter-branch custody and shortage behavior
outside this attachment. PUR-13's original receipt example is not replaced by this
supplement's transfer arithmetic.

## Execution and residual coverage

Apply Q §4.2 network profiles, §4.3 platform roles and §5 command expansion.
Required production runs include N1/N2 provisioned local operation with no central
or optional standby dependency, N3 partition, N4 duplicate/lost/reordered delivery,
N5 failures/restart and N7 local policy activation as assigned in cases.md.
Use isolated synthetic provisioning; do not claim central registration or run
central implementation/verification. Central work remains held.

Record a separate result for each required layer, adapter, fault schedule,
language and platform. L2/L3 non-device production automation remains required in
#59. Native composition remains in #55/#56/#57. Windows, macOS, Android, iPhone
and iPad must each retain their agreed Master and Client obligations. A one-device
run uses the protected local adapter; a multi-device run uses actual selected-
Client RPC. Native package/driver, OS lifecycle and hardware observations cannot
be inferred from supporting probes. Pending emulator/simulator/physical-device
runs belong to #63; owner acceptance remains #61. Unrun, failed and blocked cases
are distinct from PASS and none establishes product readiness.

Q §14 requires recording the final supported minimum OS, CPU and actual model
before a platform run. T §4 gives starting candidates—Android API 24+ arm64,
iPhone/iPad arm64 with iOS 15 candidate, Windows x86-64 and macOS arm64—rather than
final product minima. Use the documented final matrix; if unavailable, record
that specific prerequisite as missing without dropping the platform.

## Bounded uncertainties

1. W does not enumerate every existing read key, legacy route/command identity,
   carrier byte encoding or pinned body/count/depth limit. Fixed test input
   recipes select the existing published public identities and limits at run
   setup and compare unchanged identities/bytes. If no authoritative public
   baseline exists, the affected variant remains blocked; do not invent names,
   sizes or accepting defaults.
2. Existing production rules determine precise refusal codes, safe audit behavior,
   rounding and reason validation. This supplement fixes no-effects, identity and
   disclosure invariants; it does not add a reason policy or a new audit record
   requirement for refused operations. Arithmetic deliberately has no rounding
   ambiguity. Preserve the earlier independent transfer freeze for wider quantity,
   lot/serial, cost, concurrency and final-unit residual cases; this supplement
   adds no duplicate campaign for them.
3. Retained-result disclosure expressly needs current source-SKU quantity-read,
   current original-result recovery and exact original retained identity/profile;
   it needs no fresh mutation grant. W does not separately define how removal of
   a grant affects ACK authorization or terminal-result presentation already on
   screen beyond current disclosure and matching durable ACK. Test the defined
   boundaries; do not infer automatic clearance, retention deletion, a new grant
   or unrestricted recovery. Any stronger policy needs a separately versioned
   observable clarification.
4. A new support pass cannot waive complete transfer/security/restart execution,
   the preserved independent freeze, real platform composition, device testing
   or owner acceptance. No execution occurs while authoring this specification.
