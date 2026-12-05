# Master RPC session revocation — frozen design v1

This design covers the local Master authority and exact SDK-session lifetime
boundaries in #49/#50 and the F13 scope named by the assigned public contracts.
It is a bounded security and recovery specification, not acceptance of the whole
RPC host, native admission, or business feature inventory.

**Version:** 1. **Execution:** NOT RUN. The accompanying freeze manifest fixes
the cases, fixtures, assertions and outcomes before executor wiring. Unspecified
overlapping transport behavior remains pending below. No application execution
or passing result is represented by this design.

## Authoritative acceptance clarification

The acceptance requirement for this design is:

> The Master must independently validate authorization for protected operations
> using the current authoritative permission and session state.

It includes outdated Client permissions, disconnected revocations, missed
notifications, an existing RPC session after permissions change, requests in
progress, and reconnection/restart with stale state. Revocation is serialized
with business commit. Previously durably committed effects/results remain;
unresolved physical evidence persists. A successful identity check does not
create a permanent operation or disclosure grant.

This clarification does not define an SDK admission ticket, an atomic transport
commit primitive, receipt semantics, or rollback behavior for an uncommitted
security change.

## Requirement references

Use these stable reference IDs in [cases-v1.md](cases-v1.md). Section citations
refer to requirements or behavior contracts, not implementation.

| Reference | Required observable behavior and source |
| --- | --- |
| R-AUTHORITY | The acceptance clarification above; [original architecture §7](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md#7-tokens-and-permission-enforcement): current Master policy and session checks on every protected operation/read; lost notices preserve no revoked rights; previously committed work remains attributed and audited. |
| R-ACTIVATION | [Original company policy §1](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md#1-company-head-delegation-and-configurable-limits), [architecture §9](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md#9-administration-defined-roles-with-useful-defaults), CFG-05 and Q-SEC-06: only validated atomic local activation changes local authority; isolated central intent remains pending. Explicit denies and company ceilings win. |
| R-BUSINESS-CUT | The acceptance clarification above; [quality plan §2 and §5](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md#2-non-negotiable-invariants), Q-RES-01/Q-RES-02: financial effects, result, audit and outboxes commit atomically; a competing change produces a valid serializable outcome; retry preserves the original operation. |
| R-DISCLOSURE | [Current identity contract](../../contracts/local-rpc-current-identity-v1.md), [company policy §2](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md#2-reports-exports-and-operational-alerts), CFG-06/CFG-07 and Q-SEC-06/Q-SEC-08: current state controls invocation, handler, control and disclosure; reports/exports are separately scoped; an acknowledgement supplies no access. An already delivered export cannot be made unreadable by a role change. |
| R-ORIGINAL-IDENTITY | [Identity binding, Required behavior](../../contracts/LOCAL-RPC-IDENTITY-v1.md#required-behavior), [current identity contract](../../contracts/local-rpc-current-identity-v1.md): freshly validate the original credential and complete original context; different employee/session/generation/device/branch/admission refuses rather than rebinds. Finite SDK lifetime and qualified native currentness are independent requirements. |
| R-PHYSICAL | [Physical session, Observable requirements](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md#observable-requirements), [peer association, Observable requirements](../../contracts/master-rpc-peer-association-v1.md#observable-requirements): trusted native admission and actual retained Host callback bind the exact original SDK lifetime. Same-key/same-generation successors cannot adopt it. |
| R-RETIRE | [Physical session, Observable requirements](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md#observable-requirements), [current identity contract](../../contracts/local-rpc-current-identity-v1.md): local retirement is irreversible, clears owned credentials, revokes the original SDK application session, and closes/awaits the exact captured lifetime. Failed/incomplete cleanup stays unavailable; caller cancellation does not interrupt owned cleanup. |
| R-HOST | [Host handoff requirements 3–6](../../contracts/master-rpc-host-handoff-v1.md): Host close denies new publication, retains uncertain cleanup and drains the exact resource; yielding SDK ownership does not close the authoritative Master or erase native history. |
| R-RECOVERY | REL-03/REL-04/REL-09, OWN-02, UX-06/UX-07; [architecture §8](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md#8-switching-users-without-data-leakage-or-misattribution); [blueprint §4.2](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md#42-local-authentication-and-approvals): revalidate on reconnection, preserve original operation/actor and unresolved evidence, ignore a predecessor's late UI responses, and never resurrect old bearer tokens. Q-RES-04/Q-RES-09/Q-RES-10 and Q-SEC-09 retain authorized durable recovery as a separate resource check. |
| R-FLOAT | CASH-01/CASH-06, UX-02; [architecture §10](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md#10-cash-sessions-are-separate-from-login-sessions), [operational specification §4](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md#4-cash-drawers-cashier-sessions-and-business-days): one counted opening of 1,000, one custodian, sales/revenue zero; human-session transitions do not close or transfer cash custody. |
| R-EVIDENCE | [Owner directive, Test-design separation](../../requirements/OWNER-DIRECTIVE.md#test-design-separation-mandatory), [deferred runtime directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), [quality plan §3/§4/§9/§10/§16](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): independent frozen expectations, genuine persistence/communication, deterministic races, platform-specific results, and unrun/failed/pending checks kept separate from PASS. Central implementation and verification remain held. |

Original scenario definitions are in the
[acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md);
Q-gate definitions are in the
[quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).
Mappings below are bounded coverage contributions, not completion of entire
scenario or gate rows.

| Case | Original scenarios | Engineering gates |
| --- | --- | --- |
| MRSR-01 | OWN-01, OWN-02, CFG-03, CFG-06 | Q-SEC-01, Q-SEC-03, Q-SEC-04, Q-SEC-08 |
| MRSR-02 | CFG-03, CFG-05, CFG-06, CFG-07 | Q-SEC-06, Q-SEC-08 |
| MRSR-03 | OWN-01, OWN-02, CFG-06, CFG-07 | Q-SEC-01, Q-SEC-03, Q-SEC-06, Q-SEC-08 |
| MRSR-04 | CASH-01, CASH-06, REL-04 | Q-RES-01, Q-RES-02, Q-SEC-06 |
| MRSR-05 | CFG-05, CFG-06, CFG-07, OWN-02, REL-04 | Q-SEC-04, Q-SEC-06, Q-SEC-08, Q-RES-02 |
| MRSR-06 | OWN-02, REL-03, REL-04, REL-09, UX-06 | Q-SEC-03, Q-SEC-04, Q-SEC-09, Q-RES-04, Q-RES-09, Q-RES-10 |
| MRSR-07 | CASH-06, OWN-02, REL-04, UX-07 | Q-SEC-03, Q-SEC-04, Q-DI-02, Q-RES-09 |
| MRSR-08 | CASH-01, CASH-06, CFG-05, REL-10 | Q-SEC-03, Q-SEC-06, Q-RES-01, Q-DI-02 |

## Layer and platform obligations

| Layer | Evidence required by these cases |
| --- | --- |
| L1 supporting contracts | Controlled original-principal/currentness/lifetime and cancellation fixtures. These establish the adapter's bounded refusal and ownership behavior only. |
| L2 production persistence | Real current-schema Master, qualified native storage, production SQLite driver and transactions. Read business result, ledger and authority from an independent fresh committed view. |
| L3 production communication | Actual official matching scoped SDK Host callback, authenticated LAN peer, genuine protected native admission and original application/physical sessions. A descriptor, mock handler, in-memory authority or unscoped route does not replace this boundary. |
| L5 races and failure | Observable receive/check/commit/publication/cleanup boundaries, deterministic barriers, saved schedules and bounded deadlines. Never coordinate races by sleeping or retrying until success. |
| L4/L6 platform/runtime | Installed Windows, macOS, Android, iPhone and iPad Master/Client roles, local network, lifecycle and account-switch behavior. Android API24 and API31+ Host profiles are explicitly named by R-HOST; other minimum OS/architecture facts must be recorded before execution. Unexecuted emulator/simulator/physical checks remain NOT RUN. |

Required non-device L2/L3/L5 production integration is separate from supporting
L1 evidence. Installed-device runtime testing belongs in #63; owner hands-on
acceptance is #61. Required non-device failures or missing production boundaries
cannot be moved into a deferred device lane.

The baseline is synthetic provisioned LAN operation with WAN and standby
unavailable (N2). Add client-master partition/reconnect (N3), lost/duplicated/
reordered notices and replies (N4), storage failure and restart (N5), and pending/
rejected/activated local policy changes (N7) where specified. Central intent is
synthetic documentary input only; this suite does not execute central services.
The protected same-device adapter supplies a Master-authority baseline but
cannot substitute for an actual physical SDK lifetime.

Use each supported production storage/native transport target. Record the exact
Master/Client platform pair per run; shared JVM or simulator results do not
establish every native target. Full 25-pair business qualification is outside
this bounded suite and remains an original campaign obligation.

## Pending behavior and policy

| ID | Unspecified boundary | Frozen treatment |
| --- | --- | --- |
| P-TRANSPORT-CUT | A successful fresh check or outbound authorization starts before M, but SDK admission, buffered-frame transmission or irreversible output commitment completes after M. The permitted inputs define no transport ticket, commitment unit, or atomicity guarantee for that overlap. | Exercise and record the overlap separately. Known post-M authorization must deny and business commit must obey R-BUSINESS-CUT. Do not claim all-or-nothing delivery, cancellation of already admitted SDK work, or recall of an earlier delivered export. The overlapping transport cell has no invented final-output oracle and stays PENDING. |
| P-FAILED-MUTATION | A security transaction fails before durable activation, with no separately observed local retirement. The requirements do not say that attempted intent permanently retires the SDK login or that a rollback reopens one. | Preserve the actual authoritative state. MRSR-08 tests no revival only after retirement has independently become observable. Whether an attempted security mutation itself initiates retirement, and its atomic relation to storage failure, needs an observable contract before that extra production schedule is executable. |
| P-AUTO-CLOSE | A permission-only reduction leaves the original principal/native context qualified. The inputs do not require every permission change to close the whole physical connection or define a cleanup deadline/error encoding. | Require current operation/disclosure denial. Identity success is tested only when self-read eligibility and nonretired original currentness remain. Assert exact-lifetime cleanup when retirement/Host close is invoked or observed; do not invent mandatory whole-connection closure on every role edit. Public denial/cleanup encoding must be documented before byte-level assertions are added. |

The pending cells do not excuse a known post-activation acceptance, an
unauthorized business commit, revival of an already retired binding, loss of
committed results, or closure of a successor lifetime.

## Freeze and executor handoff

The frozen inputs are [cases-v1.md](cases-v1.md) and
[fixtures-v1.json](fixtures-v1.json), with this requirements mapping.
[freeze-v1.json](freeze-v1.json) records their content digests and statuses.
An executor may map symbolic fixtures to real production interfaces and attach
results; it may not rewrite an oracle to fit available code or activate an
unqualified private serving route.

No concrete wire method, serializer shape, SDK internal algorithm, database
layout or automatically delivered receipt is inferred here. Use the actual
documented public interface and record prerequisites that cannot be satisfied.
One user's committed cash opening does not authorize another user's lookup.
Recovery through a fresh lifetime is a new current-resource authorization, not
adoption of a retired SDK session.

Corrections require a separately justified version that retains v1 and any
earlier results. Record implementation revision, official dependency versions,
schema/driver, platform pair, fixture variant, authority/commit order, observed
output boundary, cleanup state, independent business reads and unresolved
physical evidence for each actual run. Empty run fields mean NOT RUN.
