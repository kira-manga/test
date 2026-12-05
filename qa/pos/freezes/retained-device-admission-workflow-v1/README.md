# Retained original device-admission workflow — proposed design v1

Scope: the bounded #49 application workflow over genuinely retained originals.
Status: **PROPOSED; NOT FROZEN; every case NOT RUN**. [Cases](cases.md) and
[fixtures](fixtures.json) must be frozen unchanged before execution. This proposal
contains no implementation review or test result.

## Observable scope

The application lists/reviews an exact retained original, accepts a separate
explicit named-head approval action, and accepts a separate explicit admission
action. It retains the exact intent before either effectful call. After an
admission attempt, it resolves only that original through outcome lookup. Approval
DATA and journal labels confer no authority or proof of admission completion.

These are controlled application-port assertions. A controlled producer reporting
an eligible retained original supplies a test prerequisite; a fixture token,
fingerprint, public certificate or decoded descriptor does not establish that
prerequisite in production.

This is not complete device management. Target acquisition/transfer, new-device
authentication and history, genuine native/SDK attachment, remote RPC and the
other #49 implementation obligations remain unfinished implementation scope.
Central implementation and verification remain held. Owner acceptance is separate.

## Requirements and traceability

| Alias | Permitted source and relevant sections |
| --- | --- |
| W | [Retained application workflow](../../contracts/LOCAL-RETAINED-DEVICE-ADMISSION-WORKFLOW.md#observable-behavior), Observable behavior bullets 1–8; Verification limits |
| O | [Original admission](../../contracts/LOCAL-ORIGINAL-DEVICE-ADMISSION.md), Entry and authority; Atomic protected effects; Retry, interruption and recovery; Follow-on scope and verification |
| N | [Native/SDK association](../../contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md), Two distinct identities; Complete original context; Persistence and recovery; Current authority and exact physical lifetime; Additive V2 descriptor profile; Boundaries requiring a separate concrete profile |
| B | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§1, 2.1, 3, 4.1–4.2, 5.1–5.4, 10–11 |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–5, 7, 9–11, 16; gates named in each case |
| A | [Acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-02, REL-04/07/10, CFG-02, UX-06/07 and Completion evidence |
| D | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), Test-design separation; [device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md) |

The original register has no dedicated retained-admission application scenario.
The linked business rows supply identity, approval and recovery invariants;
these cases cover only their applicable admission-workflow aspects. They do not
complete those rows or the security/storage gates.

## Controlled observations

Each case starts independently with the fixed fixture cut. Observe public review
and action state, application intent retention acknowledgements/snapshots, calls
entering the approval/admission producer, exact identities of outcome lookups,
and cleanup of supplied head-secret material. A recorded call counts as attempted
even if it throws, is cancelled or returns a refusal. Count effects from the
fixture baseline, rather than counting arbitrary internal read/refresh calls.

The retention control can delay, refuse or fail its acknowledgement. At entry to
an effectful producer call, the independently observed retained intent must
already match the selected original and the intended action. This proves
application ordering against the controlled boundary, not a SQLite commit.

`A` and `B` are different fixed originals for the same branch and have equal
device display labels. Exact context includes their full captured original
definition and the identifiers/SDK facts in the fixture. Each intent binds its
own action and the same original definition, original expiry and named-head
context. It cannot adopt another original or extend the deadline.

Status words in the fixture/cases are semantic assertions, not prescribed API
enums or localized UI strings. `ORIGINAL_ADMISSION_CONFIRMED` requires a matching
actual-original outcome supplied by the controlled lookup boundary. A return
value from admission, public DATA or a journal label alone is insufficient.

All cases require zero implicit target acquisition/transfer, replacement-original
creation, SDK-identity adoption, employee-session creation, permission grants,
LAN attachment or private RPC. Existing intent/original identifiers are not
deleted, repaired, renewed or rewritten to hide uncertainty. Additional reads
may occur, but every recovery lookup must target the exact retained original;
lookup of `B` while resolving `A` is forbidden.

## Layers and execution variants

| Layer | What these cases can establish | Status and remaining proof |
| --- | --- | --- |
| Controlled shared application ports | Selection/review, explicit action separation, intent ordering, single admission attempt, exact-original recovery, public state and secret cleanup | RDAW-001–016: NOT RUN; no production integration claim |
| Genuine non-device integration (#59) | Native producer/custody/association, official SDK identity, real retained history, current original Master authority, production protected transactions/SQLite durability, admission/audit/throttle/settlement agreement | NOT RUN; required separate genuine production wiring and evidence |
| Installed platform campaign (#63) | Real lifecycle, storage/key/SDK adapters and restart on Android API24/API31+, Apple and Desktop profiles | NOT RUN; exact Apple/Desktop minimum OS, device/architecture and prerequisites must be recorded before execution |
| Owner acceptance (#61) | Usable integrated local workflows and supervised operational acceptance | NOT RUN; separate campaign |

Controlled runs use deterministic suspension/release of port boundaries. Repeat
the applicable cases with N4 duplicate/reordered/lost replies and N5 retention
failure/cancellation/restoration. Run the application scope with N0 and with
N1/N2 WAN/central/standby unavailable, asserting the same local controls and no
fallback authority. These controls do not prove real offline transport or OS
process/power-loss behavior. Installed and genuine persistence failures require
their own unchanged expectations and actual environment/result records.

## Unspecified boundaries

The source contracts do not specify the native proof envelope, retention layout,
expiry duration or unknown-outcome API. This design fixes a synthetic original
deadline without choosing a production lifetime and asserts semantic outcomes
without inventing native status APIs. Those concrete profiles must be specified
before their native boundary cases can be fully verified. No owner decision is
needed to specify the bounded application controls here.

Local provenance records permitted reads and isolation. Execution must retain
this version, exact tested revision, fixture/variant, observed outcomes and gaps.
A specification change needs a separately versioned requirements rationale;
an unrun or blocked case never becomes PASS.
