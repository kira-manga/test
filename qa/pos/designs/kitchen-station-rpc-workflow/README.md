# Kitchen station RPC — supplementary frozen specification v1

Specification **kitchen-station-rpc-workflow/v1** supplements #30
LF-KITCHEN-03 and #49/#50. The actual UTC freeze time and artifact hashes are
recorded in [freeze-manifest.json](freeze-manifest.json). All eight cases and
all outcome rows are `NOT_RUN`; production bindings and tested revision are
`UNBOUND`. This is a requirements specification, not execution evidence.

Reuse the immutable [kitchen-board-actions/v1](../../freezes/kitchen-board-actions-v1/README.md)
cases and fixtures by reference. Their inputs and expectations remain unchanged.
This packet adds only fixed KITCHEN RPC selection, narrow station access,
genuine current DISPLAY source/audience checks, original-command retention,
progressed-original lookup and durable result acknowledgement. The existing
Master Send is a qualification prerequisite; remote Send, sales/payment,
cancellation, remakes, PAPER and central workflows are outside this supplement.

| Reference | Authoritative source section |
| --- | --- |
| RPC-F | [local-kitchen-rpc-workflow.md](../../contracts/local-kitchen-rpc-workflow.md), Fixed application selection |
| RPC-A | Same contract, Genuine source and current audience |
| RPC-O | Same contract, Existing station workflow and original recovery |
| RPC-V | Same contract, Verification boundaries |
| BOARD | [LOCAL-KITCHEN-BOARD-ACTIONS.md](../../contracts/LOCAL-KITCHEN-BOARD-ACTIONS.md), Scope; Public selectors and identities; Verification obligations |
| KEX | [LOCAL-FOOD-KITCHEN-EXECUTION.md](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md), Authority and exact work; Permitted drafts and recovery; Verification limits; Local DISPLAY retained-intent binding |
| AUTH | [OWNER-MASTER-AUTHORITY.md](../../requirements/OWNER-MASTER-AUTHORITY.md), current Master checks at protected boundaries; stale Client grants; historical authority |
| AVAIL | [OWNER-FOOD-KITCHEN-AVAILABILITY.md](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md), unchanged authorization and unresolved draining/disclosure |
| OWNER | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), points 2–4; Test-design separation |
| DEVICE | [OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md), complete production integration and required non-device tests; separate deferred runtime |
| OP | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 narrow kitchen projections; §5 stable Master transitions; §§6.1–6.2 issue identity and multi-station readiness |
| DOM | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §4.4 identities/invariants; §5.1 original semantic identity; §§5.3–5.4 recovery and errors; §6 redacted reads; §7 durable original results/effects |
| SC | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), exact scenario IDs cited in cases |
| Q | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–5, 7, 9–10 and 14; exact gates cited in cases |
| OS | [POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §4 candidate platform/OS floors and native hosting obligations |

[cases.md](cases.md) fixes actions and observable oracles;
[fixtures.json](fixtures.json) fixes synthetic semantic inputs;
[outcomes.csv](outcomes.csv) freezes the initial `NOT_RUN` outcomes;
[bindings.json](bindings.json) identifies missing production bindings.
Keep actual run bindings/outcomes in separate evidence records, preserving the
frozen initial files and their hashes.
Fixture descriptions are public semantic inputs, not a replacement wire schema.
Before execution, record the unchanged canonical v1 carrier mapping, exact staged
original bytes, production revision, selected release/package links, driver,
transport, platform/minimum OS and deterministic failure schedule. A binding
must preserve this specification; a changed expectation needs a separately
versioned requirements rationale and must retain v1 and its results.

L0 carrier/route checks and L1 controlled staging observations establish only
their bounded layer. Each L3 run requires actual production Master authority,
durable production storage read through a fresh connection, genuine native
Master-owned DISPLAY composition and admitted local RPC; an opaque storage slice,
stand-in service or transport connection cannot substitute for that boundary.
The unchanged KBA L2 and protected same-device L3 obligations remain separate.
Each bundle outcome is PASS only if every named observation in that row actually
passes; record failures and missing variants individually in its evidence.
This bounded supplement does not close entire original scenario rows or fill
any unchanged KBA layer/variant outcome without its own actual execution.

Required whole non-device integration belongs to #59, with genuine native
composition #55/#56/#57. Missing composition, persistence/RPC integration,
known defects or failed required non-device checks remain implementation gaps.
Installed/emulator/simulator/physical runs belong to #63; owner acceptance is
#61. For KRPC-008's runtime rows, retain every Windows/macOS/Android/iPhone/iPad
Master and Client role through a recorded risk-based pairwise mapping; critical
mobile lifetime and original-recovery variants retain their separate physical
rows. Simulator success cannot fill a physical row. Minimum OS/package binding
is presently `UNBOUND`: OS gives starting candidates, not a verified final matrix.

Use synthetic provisioned local accounts/data, never copied credentials or a
fake central. N2 is healthy LAN with WAN unavailable and no standby; N3 is a
Client/Master partition; N4 is duplicate/lost/reordered communication and
concurrency; N5 is commit/restart/storage failure; N7 is a current permission or
policy change. No central run is authorized by this packet.

Nonmonetary original-result disclosure after revocation and branch-disable/
draining remain unresolved owner policies. These cases require retained originals,
current protected access and no unauthorized output/effects. They establish no
fresh grant, historical exemption, automatic refund, reassignment or stock release.
No additional owner decision is needed to freeze these bounded requirements.
