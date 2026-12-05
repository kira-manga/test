# Original action-approval history — v1

Requirements-only, synthetic specification for existing #13/#51/#59. Status:
**FROZEN / NOT RUN**. This packet covers genuine local approval issuance,
single-use consumption and original-history joins, including refusal when the
required proof is missing or changes. It does not claim implementation, a usable
API, native qualification, historical migration goldens or a passing run.

`cases.md` contains eight cases. `fixtures.json` fixes their semantic inputs,
identities, digests, schedules and observable outcomes. `FREEZE.json` identifies
the frozen bytes. Every matrix row starts from an independent synthetic reset.
An executor must retain these inputs and expectations; a specification correction
requires a new version and rationale while preserving v1.

## Source map

All paths in this table are relative to `qa/pos/requirements/`.

| Ref | Requirements source and exact section | Relevant original scenarios/gates |
| --- | --- | --- |
| S1 | `original/POS_COMPANY_POLICIES_AND_CATALOG.md`, §1, especially separate/named self-approval, bound grants and activated-policy paragraphs | CFG-01–05 |
| S2 | `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, §§2.1–2.2, 4.2, 4.9, 5.1–5.4, 7 | Stable identities, content-hash version, own approver authentication, original pending actor, current checks, durable result/audit/outbox, historical recovery |
| S3 | `original/POS_ACCEPTANCE_SCENARIOS.md`, “Company permissions, report scope and approvals”; “Identity, order ownership…”; “Runtime, synchronization and recovery”; “Payments…”; “Returns…” | CFG-01–05; OWN-01/02; REL-03/04/09/10; PAY-04; RET-04; RET-10 |
| S4 | `original/POS_TEST_AND_QUALITY_PLAN.md`, §§2–5, 9–10, 12, 14 | Q-SEC-03/04/05/06/09; Q-RES-01/02/04/08/09/10; Q-UX-05; layers L1–L6 and N0–N8 |
| S5 | `original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`, §§6–8, 11–12, 18.5–18.7 | Separate device/employee/service trust; current Master enforcement without notification ACK; committed history and unresolved physical evidence |
| S6 | `original/POS_OPERATIONAL_SPECIFICATION.md`, §§2, 5, 8.1, 9, 12 | Inline own-identity approval, stable operation, unresolved refund and unused-entitlement checks |
| S7 | `original/POS_TEST_TRACEABILITY.csv`, rows keyed CFG-01–05, OWN-01/02, REL-03/04/09/10, PAY-04, RET-04 | Original layer/platform/network expansion; original rows are NOT RUN |
| S8 | `OWNER-MASTER-AUTHORITY.md`, complete clarification | Current authoritative employee/session checks, stale/disconnected Client, in-progress requests, historical authority does not grant current access |
| S9 | `OWNER-DIRECTIVE.md`, local scope and mandatory test-design separation; `OWNER-DEVICE-VERIFICATION.md`, complete directive | Genuine persistence/communication; required non-device checks; deferred runtime campaign; central hold |
| S10 | `original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md`, §4 platform minimum/qualification paragraphs and §10 practical UI | Provisional platform profiles, inline approval without cashier logout, exact command binding, expiry and duplicate-submit prevention |
| OC1 | Owner clarification assigned to this specification, 1 November 2026 | Serialize revocation with commit; preserve genuinely committed outcomes, original approval identity and unresolved evidence. Consumption is action/operation/document/content/scope/actor-bound and single-use; recovered history gives no present permission. |

S2 §4.2 allows “single-use or explicitly bounded.” OC1 selects **single-use**
here; no reusable/bounded-grant variant is accepted by this packet. S1 establishes
the behaviors called **Separate** and **NamedSelf** below. These are fixture labels,
not claims that production defines enums with those names. Company-head grants
are synthetic already-provisioned local prerequisites; their central publication,
delivery and verification remain held.

## Required observations and lanes

Successful issuance must come from the actual authorized local approval flow.
`AP-*` names are aliases for its returned, persisted approval identity, never
preinserted approval records or signed proofs. Session aliases likewise capture
sessions established by genuine local authentication; fixture UUIDs do not create
tokens or native key material. Consumption uses that issued identity. Read the
original issuance, consumption, business result, audit and
logical journal/outbox effects through fresh authorized independent persistence
views; UI labels or a command response alone cannot prove their join.

Required L1 checks cover exact arithmetic, binding and permission/state decisions.
Required non-device L2/L3 checks must exercise production approval/authentication,
Master business handlers, real durable storage and the protected same-device
adapter plus genuine supported local RPC. Use BASE-OFFLINE (N0/N1/N2), N3 partition,
N4 retries and N5 restart/failure, with N7 activated-policy changes as assigned in
each case. Local obligations remain required even when original rows also contain
CENTRAL. No mock central service, in-memory persistence substitute or invented
transport capability satisfies these boundaries.

Runtime application/native/device variants remain separate **NOT RUN** entries
under #63; owner acceptance is #61. They include all five Master and Client roles
(Windows, macOS, Android, iPhone, iPad), actual in-flow authentication/session
isolation, secure native proof/key/session storage, native-driver recovery and
critical role-change/recovery platform pairs. Product minimum OS/CPU remains
**UNBOUND**. S10 supplies starting candidates, not qualification: Windows 10
x86-64, macOS 13 arm64, Android API 24+ arm64, iPhone/iPad iOS 15 arm64. Record the
actual supported minimum, driver, runtime and device before each eventual run.
Missing implementation or failed required non-device integration cannot be
relabeled deferred device testing. Central implementation and verification stay
held pending owner local testing and separate explicit authorization.

## Unbound contracts and unresolved proof details

- Actual approval request/consume/history APIs, authorization/error projections,
  serialized mode names and schema/digest codecs are **UNBOUND**. Original proposed
  procedure/model names are requirements, not callable APIs. Fixture SHA-256
  digests use the declared `fixture-semantic-v1` representation; do not assert
  that these bytes are a production signature or wire canonicalization. Bind to
  an independently approved behavior-only contract before execution, preserving
  every same/different comparison and field meaning.
- Proof-generation, tamper/recovery-artifact injection and native storage hooks
  are **UNBOUND**. Create genuine originals, then affect disposable synthetic
  fault copies only. Do not forge valid authentication material, manufacture a
  native result or edit original historical evidence to satisfy a case.
- S1/S2 require the approver's own valid local authentication at issuance and
  current operating permission/session/device at consumption. They do not define
  whether an issuing approver's session must remain open after an otherwise valid
  grant is issued. No such session-continuity oracle is invented here. Explicit
  grant revocation/invalidation is tested independently of that open question.
- The public representation of incomplete historical proof and scoped supervisor
  recovery is **UNBOUND**. The fixed behavior is refusal to reconstruct approval
  authority without proof, preservation of an independently proved committed
  result, and an explicit unresolved lane for an unproved outcome. No accepting
  default, synthetic approver or automatic new execution is allowed.
- Actual fiscal/accounting treatment and live external-refund evidence are not
  supplied by these fixtures. Synthetic external observations are attestations;
  they do not prove a bank refund. Applicable external qualification remains open.

The absence of a callable binding means the affected lane is NOT RUN or BLOCKED,
never PASS. No application or central code is executed to produce this packet.
