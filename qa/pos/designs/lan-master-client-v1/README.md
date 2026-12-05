# LAN Master and simultaneous Clients — frozen design 1.0.0

This is a requirements-derived test specification. **All 68 cases and every native,
automated, capacity and owner variant are NOT RUN.** No application code has been
executed for this design. This is neither an independent review/acceptance claim
nor evidence of implementation completion.

The executable expectations are the `actions`, `expected`, finite `variants`,
fixtures, dependency references and source citations in [cases.json](cases.json).
[fixtures.json](fixtures.json) fixes the independently calculated arithmetic.
[contract-questions.md](contract-questions.md) separates remaining observable
questions from specified behavior. [manual-plan.md](manual-plan.md) is the owner
campaign. [freeze.json](freeze.json) records this version's artifact/input identities.
The machine-readable files contain specifications, not runnable application tests.

## Requirement precedence and scope

The 15 November owner LAN directive requires one authoritative Master with at
least two independent simultaneously connected Clients, actual setup/admission,
current authentication, genuine production business/UI paths, automatic affected
view updates, conflict safety, durable progress, recovery and restarts. Android,
Windows and macOS roles are required. Its automatic recovery requirement applies
to the new application orchestration scope; the historical one-attempt attachment
contract's retained ownership, original trust, exact cleanup and current-auth
constraints still apply to every connection lifetime. Reconnect cannot adopt a
different original, reset uncertain custody or revive an old physical binding.

Original requirements remain authoritative. Their shared snapshot/pull semantics
are bound to the additionally assigned behavior-only
[synchronization](../../contracts/lan-master-client-synchronization-v1.md) and
[discovery](../../contracts/lan-master-discovery-v1.md) contracts. A typed-view
replacement is an authorized read at a coherent cut, not whole-database replication
or replay of the underlying business command. Applicable original scenario and
engineering-gate references are recorded per case, without claiming full coverage
of all 141 original business scenarios. Broader iPhone/iPad implementation,
25 ordered five-platform core-flow pairs, replacement/backup, peripherals and
central gates remain separate obligations; no LAN case waives them.

Central implementation/verification, real financial operations and deployment
remain held. Primary automation is N2 (WAN unavailable, no standby), with N1 and
the applicable N3/N4/N5/N7 faults where genuinely available. Do not call it original
N0 central-reachable execution while central remains held. Initial setup that
requires central registration stays blocked at that boundary; a transparently
identified, genuinely authenticated synthetic local provisioning fixture may
qualify existing local behavior, never real central registration. A synthetic
admission/authentication substitute cannot qualify the positive LAN cases.

## Dependency organization

| Cases | Required result before a dependent claim |
| --- | --- |
| LAN-S01–S09 | Original Master setup, two genuine device ceremonies, exact trusted selection, network configuration, discovery lifetime and safe custody |
| LAN-A01–A08 | Genuine current session/authentication, exact physical lifetime, scope/realm/owner isolation, persistent throttling, renewal, privacy and withdrawal ordering |
| LAN-B01–B09 | Real UI/service business commits and automatic authorized propagation for retail, supermarket, restaurant, cafe, transfer, receiving, return, ownership and activated configuration |
| LAN-C01–C16 | Coherent typed cuts, stable paging, atomic durable Client adoption, missed-hint repair, scope-bound progress, explicit expiry and uncertainty, exact catch-up budgets |
| LAN-D01–D12 | Serializable stock/edit/payment/return/kitchen/cash/ownership races, duplicate identity, changed payload, lost reply and deterministic crash cuts |
| LAN-R01–R08 | One-Client isolation, automatic same-Master recovery, restarts, explicit stop/retirement, native service/UI lifecycle and finite offline workload |
| LAN-L01–L06 | Bounded input/retention, CURRENT v2, compatibility, finite original P1/P2/capacity/soak gates and truthful redacted evidence |

Dependencies identify qualification obligations. Every case/variant starts from
its own fixed synthetic fixture and known ledger cut, so successful earlier cases
do not donate hidden mutable state or real user data. A blocked production
prerequisite blocks the dependent claim, while independently executable tests
continue. A controlled seam or codec test is supporting evidence only.

## Genuine boundary and evidence

Required non-device integration uses one Master and **two separate actual OS
Client processes** with independent durable storage, native keys, SDK identities,
admission, credential custody and application lifetimes, communicating over real
TCP through the production stack. Three objects/coroutines, in-memory storage,
shared Client token/key owners, copied consumed approvals, substitute Master
authorities and accepting mock services do not qualify. Record process/native
boundaries; a JVM build on Linux cannot be labelled native Windows or macOS.
The Master local UI uses its protected supported same-device adapter, not an
unsupported SDK loopback shortcut.

The executor may bind fixture aliases to genuinely produced originals and named
public typed selectors, wire production services/drivers and inject deterministic
faults. It must not derive expected values from production calculators, alter
the saved body/actor to suit progressed state, replace a frozen refusal with
success, weaken a race assertion or bypass admission to obtain green evidence.
No real credential values are stored in this specification. Native artifacts and
wire identities must be genuine; logical correlations are not authenticated bytes.

For every business success inspect independent durable read/ledger views from a
fresh observation context as well as the response and actual UI semantic state.
Capture affected quantities/value, payable/tax, actual cash/change/refund,
entitlement, owner/tasks, original actor/result and durable journal/outbox.
Rejected operations have zero domain effects as defined in `F-BASE`; retain
existing permitted rejection/security/auth-audit behavior without inventing an
extra rejection event. A committed operation followed by revocation retains its
business/history result while unauthorized later disclosure is prevented.

For automatic updates keep affected permitted views continuously mounted; do
not press Refresh, navigate away/back, manually resubscribe or invoke pull from
the harness to manufacture convergence. Observe application-driven polling,
reconnect/snapshot/pull and final semantic state. Suppressed notifications must
still repair automatically. Assertions do not require another cashier to see
private orders, cash or customer data merely because a shared quantity changes.

## Finite execution and timing

Cases enumerate their finite role/origin, mismatch, barrier and failure variants.
For route-inventory checks freeze the public procedure/selector bindings before
execution; the required classes are login/refresh/current/logout; self-identity;
typed snapshot/pull; protected list/detail/own-order/station/quantity/cost/report;
original execute/lookup; and export where actually specified. A missing required
production binding is BLOCKED, not a reason to silently omit the class. Any extra
route discovered in a capability inventory receives the same current-authority
invariants before it can support a production-completeness claim.

Use barriers/latches and observed commit/close/authorization events to coordinate
races. Never use elapsed sleeps as proof of serialization. For ordinary healthy
functional observation, the harness may stop after 120 s following the explicit
durable-commit and healthy/current-connection barrier; recovery may use 180 s
after its actual restart/reconnect trigger. These are **harness timeouts, not an
owner update/reconnect latency SLA**. A timeout records the state and an unmet
observation, preserves the failure/unknown original, and never becomes PASS or
proves rollback. Declare any environment-specific timeout adaptation before the
run, retain its rationale and never retry-until-green or erase the first result.

The original performance gates are separate and remain required: command p95
500 ms/p99 1 s under stated nominal conditions, P1 restart target 60 s,
24-hour N2 continuity, 72-hour P1 soak, P2 load, measured platform budgets and
250,000-event destination-specific backlog catch-up. `F-SOAK24` and `F-SCALE`
freeze finite business workloads and exact expected totals; their clocked target
misses cannot be reinterpreted as merely optional functional timeouts. Central-only
backlog execution stays held and is not proved by a typed-view fresh snapshot.

## Platform and role matrix

Run shared production semantics on each available genuine non-device platform
runner. Then qualify the following native rigs, each with at least three
independent processes; the owner physical campaign uses three actual devices.

| Rig | Master | Client 1 | Client 2 |
| --- | --- | --- | --- |
| A-W-M | Android | Windows | macOS |
| W-A-M | Windows | Android | macOS |
| M-A-W | macOS | Android | Windows |
| A-A-A | Android | Android | Android |
| W-W-W | Windows | Windows | Windows |
| M-M-M | macOS | macOS | macOS |

This covers all nine ordered Android/Windows/macOS Master–Client platform pairs
and two simultaneous independent Clients. Rotate C1/C2 fault and business origins
as frozen in each case. Run the functional setup/auth/business/snapshot/race/
restart suite on every applicable rig; native-specific R06/R07 use their named
roles. P1/P2 use one native Master on each of the three required platforms with
the specified 10/25 genuinely independent Clients; record Client platform
composition before execution. The four business-activity workloads are separate
reset runs. Unavailable capacity/hardware never silently reduces those counts.

Do not invent minimum OS/architecture support. Record exact supported runtime,
packaging, dependency qualification, device/runner and native storage/key
provider before claiming the corresponding variant. Android API24 and API31+
are required qualification profiles where genuinely supported by the actual
official adapters; their presence in an earlier contract is not proof of support.
Windows/macOS supported minimum OS/CPU architecture remain explicit evidence gaps
until supplied. These facts do not block independent shared semantic verification,
or authorize deleting the native role.

## Freeze and results

This version is frozen only when `freeze.json` has been written after all design
artifacts and their consistency checks. No executor is wired by this design.
Freeze the concrete input mappings before running a case, retaining the genuine
generated originals and their correlations without publishing secrets. A later
observable-contract correction receives a separately derived/versioned rationale
and preserves this version and earlier outcomes; wiring alone cannot edit oracles.
Local private provenance records allowed reads and actual design isolation,
including the shared-workspace limitation and separate design/implementation/
execution ownership. It is outside these published project artifacts.

Per result record case/version, exact source revision and installable artifact
identity, input fixture mapping, platform/OS/architecture/native providers,
processes, network/fault schedule, expected versus actual observations and evidence.
Use PASS, FAIL, BLOCKED, NOT_RUN and SKIPPED distinctly. Record physical/device/
owner evidence separately from build or non-device integration. No unrun,
central-held, skipped or blocked assertion counts as passing or owner acceptance.
