# FOOD kitchen-execution admission — specification candidate

Version: `1.0.0-candidate`. Specification state: **READY FOR FREEZE**.
Every case and integration family is **NOT_RUN**. Freeze identity, tested revision,
environment, observed results and evidence are unset. This candidate has not been
frozen and establishes no implementation or readiness verdict.

This focused specification covers unavailable execution at the Master paths that
can reserve or issue unsent FOOD work or authorize its first physical cash
instruction. It also preserves authorized blocked drafts/additions, compatible
original recovery and already occurred money facts. Original positive kitchen
acceptance remains required. Configuration, a recipe, client flags or proposed jobs
cannot stand in for installed production execution ownership.

The companion [cases](cases.md) define eight boundary cases and four production
integration families. [fixtures](fixtures.json) supplies independent synthetic
inputs and exact stock/money cuts. Its labels describe test data and observations;
they do not declare production DTOs, storage schemas or native APIs.

## Requirement sources

All paths below are relative to `qa/pos`.

| Source key | Requirement and sections |
| --- | --- |
| KEXEC | `contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md`: Authority and exact work; Required ingress; Permitted drafts and recovery; Verification limits |
| ACTIVITY | `contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md`: Current authority; Drafts and kitchen capability; Original evidence and compatibility; Initial guarded empty-draft integration |
| ADD | `contracts/LOCAL-FOOD-GUARDED-ADD.md`: Observable behavior; Additive public representation; Public payload fields; Verification boundary |
| OWNER-KITCHEN | `requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`: authorized blocked, unpaid drafts/additions and sending prerequisite |
| OWNER-LOCAL | `requirements/OWNER-DIRECTIVE.md`: local scope; Test-design separation (mandatory) |
| ACCEPTANCE | `requirements/original/POS_ACCEPTANCE_SCENARIOS.md`: Kitchen, inventory issue and cancellations; Payments, unpaid service and delivery; Identity, order ownership and table/bill operations; Runtime, synchronization and recovery |
| OPERATIONAL | `requirements/original/POS_OPERATIONAL_SPECIFICATION.md`: §§2, 5, 6–6.1, 8, 9 and 11 |
| BLUEPRINT | `requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: §§4.4–4.7, 5.1–5.4, 8 and 10 |
| ARCHITECTURE | `requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`: §§3.1, 7 and 11–13 |
| QUALITY | `requirements/original/POS_TEST_AND_QUALITY_PLAN.md`: §§2–5, 7, 9–10, 14 and 16 |

The original archive is identified by `requirements/original-manifest.json`.
Case mappings are focused obligations of the cited original scenarios; they do not
claim complete coverage of those scenarios or of the 141-scenario register.

## Bound expectations and unbound details

For a fresh request that has passed current Master authorization and the applicable
recovery/resource admission, unavailable execution returns nonrecording
`CURRENT_SOURCE_UNAVAILABLE`. It creates neither a successful original nor a
committed rejection. The client retains the same operation identity and canonical
intent. Stock, reservations, preparation jobs, locks, attempts, recording-capacity
claims and cash remain at the applicable fixture cut.

Both preparation Send profiles, both SendReserved profiles and both BeginCollection
profiles must be bound separately. BeginCollection considers every unsent portion
on the authoritative check. FOOD CASH Start on an existing unsent lock is guarded
before a new attempt or fresh physical-recording capacity. A retained committed
Start is recovered as its original; its first physical-instruction authorization
is a separate guarded boundary. These observations must come from the admitted
production paths and durable reads, rather than a guard return value alone.

Current employee/session/device/permission, exact branch-applied RESTAURANT/CAFE
activity, ownership, revision and authentic quotation prerequisites remain in
force. A failure of these prerequisites must not be disguised as a kitchen-only
unavailability. Corrupt retained evidence is an explicit failure and is preserved.
Original recovery uses its literal retained evidence under authorized recovery
rules; today's source must not be retrofitted onto an original.

The following are **UNBOUND**, rather than invented expectations:

- Exact Send/SendReserved/BeginCollection wire shapes and the mapping of their two
  profiles; Start, physical-instruction and financial result schemas; native
  money-evidence/import interfaces; platform fixture provisioning interfaces.
- Error codes and recording dispositions for authorization, invalid evidence,
  resource failure, fresh prohibited legacy requests and unsupported old financial
  DTOs, except where the assigned contracts explicitly bind
  `CURRENT_SOURCE_UNAVAILABLE`. Such failures still have exact no-business-effects
  and evidence-preservation assertions.
- Successful revision increments. Draft/Add results must equal the independently
  read actual recorded revision; refused requests must leave the known input
  revision unchanged. Fixture revision numbers are input cuts, not increment rules.
- Intermediate ledger-posting points inside retention/import/resolution. After
  valid application and paid finalization, the exact net cash and collected totals
  are bound. No intermediate stage may discard or rewrite the original money fact.
- Route-less quotations, complete blocked-state UI details, activity/channel
  disable or replacement/draining policy, broader nonmonetary original disclosure
  after read revocation, or any refund/reassignment/stock-release policy not supplied
  by the requirements.
- Positive execution, partial-scope execution and lifecycle transitions until a
  genuine production owner, matching lifetime/source evidence and a suitable real
  harness exist. A configured station does not bind these cases.

## Exact independent arithmetic

One burger requires one bread and 150 g meat. Each burger costs EGP 150.00; the
fixture has no tax, discount, service/delivery charge or tip. Opening drawer cash is
EGP 1,000.00. Posted money is integer EGP minor units, with 100 minor units per EGP.

| Cut | Physical bread / meat g | Reserved bread / meat g | Available bread / meat g | Collected minor / recorded drawer minor |
| --- | --- | --- | --- | --- |
| Two quoted unsent portions | 10 / 1500 | 0 / 0 | 10 / 1500 | 0 / 100000 |
| Two unsent portions reserved | 10 / 1500 | 2 / 300 | 8 / 1200 | 0 / 100000 |
| One issued, one unreserved unsent | 9 / 1350 | 0 / 0 | 9 / 1350 | 0 / 100000 |
| One issued, one reserved unsent | 9 / 1350 | 1 / 150 | 8 / 1200 | 0 / 100000 |
| Two portions issued | 8 / 1200 | 0 / 0 | 8 / 1200 | 0 / 100000 |
| Valid cash fact applied to two reserved unsent portions | 10 / 1500 | 2 / 300 | 8 / 1200 | 30000 / 130000 |

Two burgers require `2 × 1 = 2` bread and `2 × 150 = 300` g meat. Saving them
quotes `2 × 15000 = 30000` minor without reserving or issuing anything. Adding two
to one existing unsent burger quotes `3 × 15000 = 45000` minor. Cash received
`40000` less change `10000` gives one net movement `30000`; drawer cash after
application is `100000 + 30000 = 130000`. Change must not be subtracted again.

## Execution and evidence boundary

Freeze a version of these inputs/actions/assertions before any application
execution. Wiring may identify real APIs and native fixture builders, but must
preserve the business inputs, source scope, original bytes, identities and exact
expected cuts. Missing wiring is UNBOUND and remains NOT_RUN. A changed oracle
requires a separate version and requirements-derived rationale preserving this
candidate.

The primary boundary cases require meaningful shared verification plus L2 actual
production persistence and L3 protected same-device/admitted local RPC coverage.
L4 application behavior, L5 faults/races and the supported native/platform matrix
are required integration families. Use synthetic data only. N2 is the local
baseline: healthy active Master, no central connectivity and no standby. N4/N5
retry/concurrency/restart variants are mandatory at the relevant boundaries.
Central-only verification remains deferred; it is not a pass. Physical/owner
qualification remains separate and unverified.

For each run record the frozen identity, tested revision, configuration/protocol
and schema identity, platform/master-client roles, driver, fixture/profile, actual
commands, observations, exact deltas, outcome and evidence. Compare independent
durable order/stock/cash/result/evidence views after reopening a native connection.
Also inspect the actual attempt/instruction and resource-lifecycle boundary where
applicable. Compilation, codec success or counts of tests do not replace these
observations. No run or result is reported by this specification.
