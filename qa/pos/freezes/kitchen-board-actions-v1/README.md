# Kitchen board action review — specification v1

Frozen specification: **kitchen-board-actions/v1**, 1 November 2026.
All 16 whole cases and 77 layer/variant outcomes remain `NOT_RUN`; production
bindings and tested source revision remain `UNBOUND`. Freeze-ready requirements
review accepted the candidate without oracle corrections. Preserve this version
when independently correcting an expectation.

The station board opens the existing Start or Ready review from an exact selected
task. Selection requires a fresh protected Task read and leaves operation identity,
preparation, stock and money unchanged. Review, confirmation, Stage, Submit and
original-result acknowledgement remain explicit steps. The two state pairs govern
the new shortcuts; Open task preserves legitimate existing task-detail workflows.

Files: [cases.md](cases.md) contains stable cases and exact oracles;
[fixtures.json](fixtures.json) contains synthetic semantic inputs;
[outcomes.csv](outcomes.csv) records separate layer outcomes;
[bindings.json](bindings.json) reserves actual production bindings.
Fixture records describe public behavior and do not prescribe a wire schema.

| Reference | Requirements source and section |
| --- | --- |
| B-S | [LOCAL-KITCHEN-BOARD-ACTIONS.md](../../contracts/LOCAL-KITCHEN-BOARD-ACTIONS.md), Scope: eligible shortcuts; exact fresh read; explicit review/confirmation/Stage/Submit; Open task clarification; lifetime, station return and original recovery |
| B-I | Same contract, Public selectors and identities |
| B-V | Same contract, Verification obligations |
| AUTH | [OWNER-MASTER-AUTHORITY.md](../../requirements/OWNER-MASTER-AUTHORITY.md), current Master permissions/session state at reads and commit; stale or disconnected Clients; historical authority |
| OWNER | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), points 2–4 and Test-design separation: real local integration, durable recovery, platform evidence and held central phase |
| AVAIL | [OWNER-FOOD-KITCHEN-AVAILABILITY.md](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md), authorized blocked unpaid drafts; sending support; unchanged current authority and unresolved draining/disclosure |
| EMPTY | [OWNER-FOOD-EMPTY-KITCHEN-STATUS.md](../../requirements/OWNER-FOOD-EMPTY-KITCHEN-STATUS.md), actual authorized empty-order observation grants no permission |
| KEX | [LOCAL-FOOD-KITCHEN-EXECUTION.md](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md), Authority and exact work; Permitted drafts and recovery; Current own-check diagnostic read; Verification limits |
| OP-2 | [POS_OPERATIONAL_SPECIFICATION.md](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2: branch/session/actor identity and narrow assigned kitchen projections |
| OP-5 | Same original, §5: Master versions, stable operations, separate preparation/settlement and no timeout rekey |
| OP-6 | Same original, §§6.1–6.2: one ingredient issue; acknowledged start; multi-station preparation/ready; stale cancelled work |
| DOM-4 | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §4.4: task/portion/station identity, actors and preparation invariants |
| DOM-5 | Same original, §§5.1–5.4: original semantic identity, transactional current authority, result recovery and errors |
| DOM-7 | Same original, §7: durable original-result/journal/outbox identity across restart |
| SC | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), scenario IDs cited per case |
| Q | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–5, 7, 9–12 and 14; named Q-gates cited per case |
| TRACE | [POS_TEST_TRACEABILITY.csv](../../requirements/original/POS_TEST_TRACEABILITY.csv), the cited scenario rows' layers, platforms and network/failure obligations |
| T18 | [POS_AGENT_TASKS.md](../../requirements/original/POS_AGENT_TASKS.md), T08–T10, T18 and T30: real protected transport, KDS workflows, stale tickets, duplicate taps, narrow access and physical qualification |

L1 observes the shared controller through controlled public read, navigation,
staging and submission boundaries. Its result applies only to that layer. L2 uses
the production Master and durable SQLite path, read back from a fresh connection.
L3 adds the protected same-device adapter and admitted local RPC. L4 uses installed
screens with the real Master. L6 uses named physical devices and OS lifecycle.
Each outcome row is independent; success in one layer cannot fill another row.

Use deterministic reply barriers and saved schedules, not sleeps. Run each listed
variant individually without Cartesian expansion. L2 covers each production
driver; L3 covers both admitted RPC and the protected same-device adapter. For
L4 choose a reviewed pairwise mapping covering every ALL-MASTER and ALL-CLIENT
role (Windows, macOS, Android, physical iPhone, physical iPad). Mobile lifecycle,
permission changes and original recovery retain their explicit critical variants.
Record each actual platform/driver/transport/network run separately; missing runs
remain `NOT_RUN`. This bounded design does not close entire original scenario rows.

Positive production fixtures require genuine Master-owned task/execution lineage.
Recipe/station configuration, a fake delivery source, a diagnostic status or an
opaque retained storage slice cannot qualify kitchen delivery. These cases use
already issued work; the owner draft/empty-check decisions add no Start/Ready
grant. Central integration, physical printing, broader kitchen acceptance and
the owner's manual acceptance keep their separate required outcomes. Central
execution remains held. Nonmonetary original disclosure after revocation and
branch-disable/draining policies remain unresolved; preserve originals while
denying unauthorized current data/actions, without inventing access or remedies.
