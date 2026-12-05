# Master RPC remote-peer registry — frozen specification v2

Design ID: `master-rpc-remote-peer-registry`. Frozen version: `2`.
Freeze date: `2026-11-03`. Execution status: **NOT RUN** for every case and variant.
The inputs, actions, assertions and expected results in `cases.md` and
`fixtures.json` are frozen before harness wiring. There is no tested revision,
native qualification, transport result or product acceptance result in this
specification.

Version 2 adds the subsequently assigned current-employee self-session contract
without weakening the prior association/lifetime expectations. The exact prior
v1 texts are retained separately before this revision; neither version has
execution evidence.

## Scope and oracle

This bounded specification covers #49/#50 and the assigned contracts' F13
scope. A remotely authenticated SDK identity may resolve to an unchanged native
device only through the current, protected, settled admission owned by the
original operational Master. That association and an actual callback from the
retained original Host must both belong to the exact SDK physical lifetime.
Native P-256 identity, SDK X25519 identity, POS connection identity and employee
session identity remain distinct.

Association and physical binding do not issue an employee session or grant a
resource permission. Each sensitive use checks the current Master's protected
employee, session, admission, branch and policy state. Cached Client approvals,
discovery labels, request-body identities, copied records and successor
connections cannot establish those authorities.

The cases cover genuine association, refusing DATA and incomplete history,
publication races, wrong Host origin, same-key reconnects, independent current
Master authority, revocation, cancellation, exact retirement, restart,
cross-original isolation, unauthenticated pollution and redaction. They do not
implement central registration or qualify cross-lifetime recovery/private
delivery. Committed results and unresolved evidence remain governed by original
recovery requirements.

## Sources and original traceability

Each case cites these source keys and the relevant source section. F13 is a
scope label in the assigned public contracts; this design does not invent a
separate original F13 gate description.

| Key | Authoritative input and sections used |
| --- | --- |
| R1 | [Owner local completion directive](../../requirements/OWNER-DIRECTIVE.md), local scope and “Test-design separation (mandatory)” |
| R2 | [Owner runtime-testing directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), implementation closure, separate runtime evidence and retained requirements |
| R3 | [Original Master RPC peer association](../../contracts/master-rpc-peer-association-v1.md), “Observable requirements” and “Verification boundary” |
| R4 | [Exact RPC physical-session ownership](../../contracts/LOCAL-RPC-PHYSICAL-SESSION.md), “Observable requirements” and “Evidence boundary” |
| R5 | [Original device admission](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md), “Entry and authority”, “Atomic protected effects”, “Retry, interruption and recovery” and “Follow-on scope and verification” |
| R6 | [Original domain and contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.2, 3, 4.1–4.2, 5.2–5.4 and 6 |
| R7 | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 9–10 and 13–14; Q-SEC-01/02/03/04/06/07/08/09, Q-RES-02/04/07/09/10 and Q-PERF-06 |
| R8 | [Original business register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02/03/07, REL-01/03/04/06/07/09, CFG-05/06/07 and UX-07 |
| R9 | [Original task requirements](../../requirements/original/POS_AGENT_TASKS.md), T08 “Device admission and local human authentication” and T09 “Master hosting and RPC adapters” |
| R10 | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §2 “Accounts, ownership and everyday access” |
| R11 | [Original platform/transport guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md), §§1, 3–4, 6, 8 and 11 |
| R12 | [Local RPC current employee identity](../../contracts/local-rpc-current-identity-v1.md), supplied original credential, exact original session/lifetime, current invocation/handler/control/disclosure authority, self-result and credential ownership requirements |

These are partial proofs of the listed business scenarios, not replacements for
their complete workflow, UI, financial, peripheral or recovery variants.

## Evidence layers

Record a separate result for each required layer. Matching suitable official
P2pKit artifacts are prerequisites; record their exact coordinates/version in
the execution record. A substitute transport cannot supply Host or SDK proof.

| Suffix | Layer and evidence required | Claim allowed if executed successfully |
| --- | --- | --- |
| `S` | L1/L5 supporting checks with controlled DATA, currentness and capability fixtures | The specified refusal, cancellation or bounded adapter behavior under those controls |
| `N` | Genuine L2 original native admission and current-schema protected persistence, actual native/driver settlement and complete retained original history; inspect through an independent protected read after settlement | The unchanged native/SDK association is qualified for that original Master and request |
| `H` | Genuine L3 official SDK Host callback, authenticated peer identity, retained Host origin and SDK-owned scoped physical lifetime, including actual teardown outcome | The exact transport origin and lifetime, rather than a descriptor imitation |
| `I` | Genuine L2/L3 production composition of `N` and `H` with original local employee authentication, current Master state and protected RPC/read/storage boundaries | Integrated local refusal or authorized disclosure for the stated fixture |
| `D` | Installed emulator/simulator/physical platform repetition of the unchanged case and applicable lifecycle/network variants | Only the named platform/device result; simulator evidence is not physical qualification |

An `S` result, including shape/codec/redaction checks, cannot establish `N`, `H`
or `I`. A parsed certificate, supplied
admission, callback stand-in, mocked persistence, test-created “current” flag or
mocked gateway cannot satisfy a genuine layer. If native settlement, protected
history or genuine SDK context is unavailable, record the missing prerequisite
and retain **NOT RUN/BLOCKED** rather than treating DATA success as qualification.

The specification's authorized private probe is a quantity-only read against
real protected persistence. It establishes no stock/money commit proof. Actual
business-commit, full outcome-recovery and complete scenario integration remain
separately required; a read-only registry case cannot mark those obligations
passed.

The self-session probe supplies the original access credential anew; a matching
device or prior bound employee cannot replace an invalid/missing/revoked/expired
or different original credential. Current Master state controls invocation,
handler, control and disclosure. Its result is limited to the eight specified
identity groups and grants no permission or credential. Verification-end and
retirement credential release are observed without printing protected values.

## Fixtures, counts and rejected-operation checks

`fixtures.json` contains symbolic identifiers and independent count oracles.
Symbolic native/Host/session references must be obtained through the genuine
original workflow for `N/H/I`; serializing these fixture labels never produces
authority. No fixture contains a usable key or credential.

`F-BASE` starts with two enabled branch accounts, two fully qualified device
admissions and four existing account/device throttle rows. Genuine admission of
device A adds one admission and one throttle for each account:
`2 + 1 = 3` admissions and `4 + 2 = 6` throttle rows. Exactly one
`DEVICE_ADMITTED` event names A's original request. Its preexisting event count
is zero. Existing credentials, policies and throttle penalties retain their
values. Peer attachment/lookup is performed only after that settlement and has
**zero** additional admission, throttle, admission-event, employee-session,
stock and money effects.

Live qualified binding counts refer to known original physical routes that can
publish identity at the checkpoint, demonstrated with probes. They do not
assume an internal collection or require exposure of unauthenticated SDK
handshake records. Every rejected association/private-use attempt has zero
new qualified binding or unauthorized disclosure and zero stock/money effects.
Already authorized bindings, existing admission history and retained recovery
evidence are checked independently. Expected security or operation audit
records must be safe; no unspecified audit count is asserted.

## Platform, network and failure variants

All cases receive an isolated non-device `S` run where applicable. Required
`N/H/I` runs use the actual production native, storage and communication path;
none is waived by deferred installed-device testing.

Repeat the marked critical cases with Windows and macOS Desktop, Android
API24 and API31+, iPhone and iPad in the applicable Master/client role when the
corresponding supported adapters exist. The exact qualified minimum Apple and
Desktop OS/CPU and selected-stack compatibility must be recorded before those
runs; the original platform guide's provisional minima are not an executed
qualification. The system-wide 25 ordered Master/client platform-pair campaign
from R7 §4.3 remains separate and is not satisfied by one registry pair.

Use N0 for healthy LAN, N1/N2 for unavailable WAN/central (with/without standby),
N3 for partition/address change/reconnect, N4 for duplicate/reordered/lost
response, N5 for interruption/storage/OS failures, N6 for retirement/recovery
and N7 for atomic local permission activation. N0 does not authorize a central
service run in this design. Fault schedules use identified observable barriers
and bounded runner deadlines, not a timing guess. A runner deadline is not a
promised product teardown bound.

Installed-device campaign tracking is #63; owner acceptance is #61. Record
emulator, simulator, physical and owner outcomes separately. Central
implementation and verification remain held.

## Undefined observables requiring requirements clarification

| Decision | Observable gap and frozen treatment |
| --- | --- |
| U1 | The inputs define bounded work but no numeric qualified-peer capacity, supported limit-setting surface or overflow priority. RPR-023 has a conditional `C=2` fixture to express the arithmetic, not a new product limit. Its capacity-boundary assertions cannot be executed as an acceptance test until the intended public capacity behavior is specified in a separately versioned requirement/design. R7 P1/P2 are engineering workloads, not peer limits. RPR-022's zero pollution/refusal oracle is unconditional. |
| U2 | Registry-specific refusal/unavailable/cancellation codes are unspecified. Cases assert accepting versus unavailable/refused/cancelled behavior and safe details. They do not invent machine codes; business codes in R6 §5.4 retain their original meanings where actually applicable. |
| U3 | No exact owned teardown deadline or retained-resource measurement budget is specified. A finite execution deadline can leave a failed/incomplete result; it cannot prove confirmed closure or invent a success threshold. |
| U4 | Exact qualified Apple/Desktop minimum OS/CPU and native/provider compatibility are not established by these inputs. Record those prerequisites and defer the corresponding missing runtime evidence; do not remove a platform. |
| U5 | Duplicate attachment acknowledgement semantics are unspecified. RPR-013 tests repeated read-only lookup of one existing qualified original, and RPR-004 refuses duplicate association history. Neither silently defines a second attachment as idempotent success. |

Clarifications must specify externally observable behavior, not an algorithm.
Retain this version and record an independently derived revision/rationale for
any changed input, assertion or expected result.

## Execution record required later

For each `RPR-nnn/layer/platform/network/variant`, record this frozen version,
exact tested revision and dependency coordinates, fixture qualification,
platform/minimum OS/role, fault schedule, direct observed identity/safe result,
protected read comparison, native/Host evidence boundary and a distinct result
(`NOT RUN`, `BLOCKED`, `FAIL`, `PASS` or `INVALIDATED`). Preserve failures and
uncertainty. A test count, build or design-file check is not execution evidence.
