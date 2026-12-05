# Warehouse directory RPC workflow — frozen design v1

Freeze: 4 November 2026. Version: warehouse-rpc-workflow/v1. All cases and all
variants are **NOT RUN**. This is a specification, not implementation or acceptance
evidence. Cases, fixture values and oracles must remain unchanged during wiring.
Corrections require a new independently derived version that preserves this one.

The bounded workflow is browse/detail → create or rename → durably retain the
immutable original → display the actual result or refusal → explicit original
recovery when delivery is uncertain → matching durable acknowledgement. Setting
active=false must produce **warehouse.controlled_retirement_required** with no
committed configuration effect. Stock movement, controlled retirement, purchasing,
approvals, financial workflows and complete backup/restore are separate obligations.
This design does not replace the 141 original scenarios or qualify their full scope.

Files: [cases](cases.md), [synthetic fixtures](fixtures.json) and
[frozen results](results.json). Results distinguish supporting checks from genuine
workflow qualification; a supporting PASS cannot promote the qualification status.
Before any execution, record the exact tested revision, concrete variants, platform,
minimum OS, production storage/transport and actual observations in an execution
record. No application revision has been tested by this design.

## Source references

Every case cites these requirement aliases and the applicable original scenario or
engineering gate. Scenario references denote the stated local portion only.

| Alias | Requirements/public source |
| --- | --- |
| W | [Local warehouse directory RPC workflow](../../contracts/local-warehouse-rpc-workflow.md), especially Shared and native boundaries; Current Master authority; Directory and command behavior; Original submission, recovery and acknowledgement |
| R | [Protected reads v1.1](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md), complete contract |
| S | [Supplier RPC workflow v1](../../contracts/local-supplier-rpc-workflow-v1.md), unchanged Identity and current authority; Data and persistence; Compatibility and verification |
| C | [Request ownership and completed cleanup](../../contracts/local-business-rpc-request-cleanup.md), complete contract |
| B | [Version-1 access carrier](../../contracts/local-business-rpc-request-carrier.md), complete contract |
| D | [Original domain/contracts blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 4.5, 5–6, 7 and 10 |
| P | [Original production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §§5–8, 11, 16 and 18.5 |
| K | [Original company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2 and 7–8 |
| O | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 11–12 |
| A | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02; CFG-02/03/05/06/07; REL-01/03/04/06/07/08/09/10; STK-04; UX-01/05/06/07/08 as individually cited |
| Q | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–4, 7, 9–12 and 15, with individually cited Q-gates |
| OD | [Local completion directive](../../requirements/OWNER-DIRECTIVE.md), local scope and mandatory independent verification |
| DV | [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), implementation obligations and separate deferred runtime testing |

The original archive inventory is
[original-manifest.json](../../requirements/original-manifest.json). The excluded
architecture review and generator-verification evidence are not design sources.

## Layers and observable barriers

**SUPPORT** means deterministic contract, codec, workflow-port, policy or cleanup
checks (L0/L1 and controlled portions of L5). They can verify the specified ordering
and data handling but cannot prove admitted identity, genuine custody, durability,
Master authority or an actual restart.

**QUALIFICATION** requires the real application/common workflow, exact native intent
and credential owners, production storage, current Master authorizer, the retained
original Host/Client and admitted RPC (L2/L3, with application behavior in L4 and
fault variants in L5). A same-device check uses the protected local adapter.
Instrumentation may pause an actual boundary; it must not replace that boundary
with a permissive port or authenticate synthetic bearer bytes. A test lacking a
required dependency remains NOT RUN or BLOCKED for that dependency.

Use event barriers and bounded completion deadlines. A delay or sleep does not
prove any of these milestones:

| Barrier | Observable event required before the next action |
| --- | --- |
| INTENT_STORED | Exact journal durably exposes the saved normalized original and digest |
| DISPATCH_STORED | Durable dispatch marker is visible; mutator invocation has not yet begun |
| PRECOMMIT | Accepted request is held before its protected commit decision; no warehouse effect has committed |
| MASTER_COMMITTED | Fresh committed read exposes the original effect, result, audit and outbox together; response remains held |
| READ_OUTPUT_HELD | Complete query has succeeded but private output has not crossed the protected disclosure boundary |
| RETENTION_HELD | Received outcome awaits genuine client-journal result retention |
| ACK_HELD | Matching acknowledgement write is held before commit, or its committed state is visible before response |
| BORROW_HELD | An accepted synchronous bearer borrow is active and its release is controlled |
| CLAIM_HELD | Exactly one callback has claimed the exact decoded request |
| ADMISSION_HELD | A specific decoded input is accepted while final retirement/census ordering is controlled |
| CLOSE_HELD | Original source close has been requested; actual completed cleanup/SDK close is separately observable |

If a harness cannot establish the real event, it cannot claim that race or fault
schedule ran. Revocation schedules order **completed local activation** against
the protected commit/output decision, rather than assuming a Client notification
or revocation request has already taken effect.

## Fixtures, variants and qualification limits

Each case starts from its own fixture reset. The 53-record fixture gives 50 + 3
records across a complete row-bounded traversal. Create gives 53 + 1 = 54;
rename preserves 53; rejected configuration gives 53 + 0 = 53. A directory
command changes none of the guard quantities, values, cash or physical evidence.
Revision assertions distinguish the pinned storage revision from the observed
branch revision; no undocumented numeric revision increment is invented.

All genuine happy paths include a healthy LAN with central services unavailable
and no standby (N2). Scope negatives use direct requests. Named cases also cover
partition (N3), duplicate/lost/truncated delivery (N4), I/O failure and process
restart (N5), and locally activated policy change (local portion of N7).
No central stack or fabricated central authority is part of this campaign.

Run applicable L2 cases on each genuine production storage driver and L3 on real
admitted communication. Apply the usable workflow and critical uncertainty,
authority and restart variants to Windows, macOS, Android API24+, iPhone and iPad
in their required Master/Client roles. Use risk-based platform pairs for this
directory workflow; this does not satisfy the original 25-pair checkout campaign.
Both explicitly supported native custody dispositions must be exercised.
Apple/desktop minimum OS and the public names of those dispositions must be
recorded before their runs; this design does not guess them.

Existing keyset ordering/cursor encoding, normalized command representation,
version-1 finite wire bounds and current original-result recovery selector must
be bound from approved public contracts before execution. These bindings may
identify representation; they cannot change fixture meaning or the oracles.
Undocumented behavior needs a requirements clarification, not an inferred oracle
from application source. No additional owner business decision is introduced here.

All native/platform, real RPC, persistence and restart qualification is unrun.
Emulator/simulator/installed-device campaigns belong in #63; owner acceptance is
#61. Missing production integration, failed required non-device checks and known
defects remain implementation work under W/DV. Power-loss durability, complete
backup/restore, physical peripherals, full warehouse retirement and central
implementation/verification are outside this bounded execution plan and remain
unverified; central work remains held.
