# Original setup readback — v1

Status: **FROZEN v1; NOT EXECUTED**. Date: 2026-11-05.

## Scope and terms

This is a small requirements-derived contract slice for observing the **original
durably installed local setup**, including after explicit acknowledgment of
delivery of its saved result. It is not a new setup, authentication, opening-ledger
or master-replacement campaign.

**Installation**, **result delivery**, and **business go-live** are different facts.
The cited original requirements specify resumable setup, trusted installed identities,
durable operation recovery and an auditable go-live acknowledgment. They do not
specify a native setup-result mailbox, its API, or its exact post-acknowledgment,
busy, canceled or closed return status. A delivery acknowledgment in these cases
means only acknowledgment of the original result; it is not the responsible
user's go-live decision.

The readback/acknowledgment actions below describe the observable
boundary under test, not invented procedure names. Native means the actual platform
storage/lifecycle boundary, not exclusively Kotlin/Native. Fixture keys are
descriptive facts, not a proposed database schema or wire format.

## Requirement references

All paths in this table are relative to `qa/pos/requirements/original/`.

| Ref | Exact source and relevant requirement |
| --- | --- |
| R1 | `POS_COMPANY_POLICIES_AND_CATALOG.md` §7, lines 123–136: resumable setup; selected master/branch, local storage/users/recovery; distinct opening records; responsible-user go-live acknowledgment/audit; no recurring wizard or cloud lease. |
| R2 | `POS_ACCEPTANCE_SCENARIOS.md`, “Setup, daily interface and training,” UX-01–UX-04, lines 206–209: saved checkpoints/stable import IDs, no duplicate opening effects, auditable live setup, already-provisioned offline operation. |
| R3 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §2.1, lines 31–32; §4.1, lines 97–102: stable domain/operation identity, device identity, setup checkpoints/import source IDs and go-live actor. |
| R4 | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§5.2–5.3, lines 279–297; `POS_ACCEPTANCE_SCENARIOS.md` REL-04 and REL-10, lines 134 and 140: recover original committed outcomes/actors, no repeated effects or false success; distinguish unknown from authoritative absence. The general command contract does not define a native setup lifecycle enum. |
| R5 | `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` §6, lines 113–125; `POS_ACCEPTANCE_SCENARIOS.md` UX-06, line 211: explicit lifetime ownership, preserved original actor, propagated cancellation except an established durable handoff, cancellation not success or proof of rollback, retained unresolved evidence. |
| R6 | `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §18, lines 459–479, and §18.5, lines 524–530: same authority on ordinary restart; separate UI closure, intentional stop and outage; safe drain, persisted stop and role checks; no authority from a health observation. |
| R7 | `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` §4, lines 81–88; `POS_ACCEPTANCE_SCENARIOS.md` REL-07, line 137: real Android/Apple/desktop hosting boundaries, honest unavailability, recovery only of the still-authorized role, no empty replacement branch on storage/key failure. |
| R8 | `POS_TEST_AND_QUALITY_PLAN.md` §7, Q-DB-02–Q-DB-06, lines 152–156; §10, Q-RES-02 and Q-RES-09, lines 207 and 214: preserved identities/results, real durable storage, one writer, recoverable faults and unresolved work. |
| R9 | `POS_TEST_AND_QUALITY_PLAN.md` §§3–4, lines 44–108; §5, lines 120–127; §14 platform table, lines 299–305: real layers/drivers, network/failure profiles, platform roles, retry/restart/session variants, separate physical qualification. |

`POS_TEST_TRACEABILITY.csv` rows keyed UX-01–UX-04, REL-04, REL-07 and REL-10
provide the original scenario-to-layer mapping. These cases cover only their
readback-related obligations, not complete satisfaction of those scenarios.

## Frozen safety and observable invariants

- **OSR-I1 — Original identity.** Installed organization/company/branch, selected
  master, setup operation, original actor and saved import/opening identities
  remain the fixture identities. Ordinary restart does not create a new authority
  epoch. An observation that identifies the original setup must not substitute a
  later native request or the current reader as its identity/actor. [R1–R4, R6]
- **OSR-I2 — Observation is nonmutating.** Reading is not installing, resuming a
  mutating wizard step, acknowledging delivery, going live, reprovisioning,
  starting/stopping hosting or executing pending work. Read-attributable changes
  to setup/business/security/authority facts and opening quantities/money are
  exactly zero. This is not a byte-for-byte filesystem, telemetry or read-audit
  prohibition. [R1–R5, R6; application to the read-only boundary]
- **OSR-I3 — Acknowledgment separation.** A delivery acknowledgment may affect
  delivery bookkeeping under its eventual contract, but does not erase installed
  state, change go-live, replace the go-live actor or resolve unrelated pending
  obligations. Go-live remains false in F1 and remains true with its original
  actor in F2/F3. Native result-envelope retention is OSR-U1, not a frozen
  requirement to retain or consume that envelope forever. [R1–R4]
- **OSR-I4 — Honest recovery.** A lost/canceled response does not undo a known
  durable installation. Native unavailability must not be represented as proof
  that the branch was never installed. Retained unresolved operation identity,
  actor, attestation and recovery state are not discarded, silently resolved or
  executed by readback/acknowledgment. No newly fabricated success or failure
  replaces the established durable business facts. [R4, R5, R7, R8]
- **OSR-I5 — Cancellation ownership.** Canceling only a waiting read's caller
  honors cancellation without manufacturing success, rolling back installation
  or canceling separately owned native work. The read itself has no new durable
  mutating handoff. Exact cancellation representation is OSR-U2. [R5]
- **OSR-I6 — Lifecycle/authority safety.** Contention and shutdown do not create a
  second writer, mix installed identities or let an observation revive stopped
  hosting. A separately authorized recovery may reopen a still-active role;
  an intentional stop is respected. Availability is reported honestly.
  [R6–R8]

## Native policy deliberately not decided here

| ID | UNDECIDED — not an exact pass/fail status oracle |
| --- | --- |
| OSR-U1 | Exact native readback availability/return value after durable installation and after delivery acknowledgment; lifetime/consumption of any saved native delivery envelope. Original setup/checkpoint and applicable committed-operation recovery invariants remain mandatory. |
| OSR-U2 | Cancellation return type/exception/callback and when a waiting observer is released. The general cancellation and no-false-success rules remain mandatory; no new timeout is specified. |
| OSR-U3 | Whether contending native readback waits or declines, relative ordering/priority, and exact busy status. No lock, queue, polling or scheduling algorithm is required by this freeze. |
| OSR-U4 | Exact closing/closed readback status, which non-hosting read facilities remain available, and how a native-owner close maps to the product's stop/restart events. This does not authorize readback to recreate hosting or erase persisted state. |

Do not fill these gaps by treating implementation behavior as the requirement.
A separately specified observable native lifecycle contract is needed before
freezing exact status assertions. Reporting an observed status is evidence, not
resolution of an undecided requirement.

## Execution mapping and boundaries

- Primary: **L2** real local persistence/native runtime, checked through an
  independent fresh authorized read; **L3** the real protected same-device
  boundary. L1-only or in-memory results do not establish these invariants.
- **L5**: controlled lost response, overlapping requests, cancellation and process
  shutdown/restart. Use reproducible observable event ordering, not assumed
  sleeps or a newly invented native scheduling policy.
- **L4**: confirm setup is not restarted and go-live is not silently changed.
  **L6**: actual OS/device shutdown and mobile hosting behavior remain separate.
- Apply to **ALL-MASTER**: Windows, macOS, Android, iPhone and iPad with each real
  platform provider. Shared/JVM or simulator checks do not qualify physical
  iPhone/iPad. Client-pair coverage and the larger scenario campaign are outside
  this slice.
- Use synthetic already-provisioned local fixtures only. N2 (central unavailable,
  no standby) is the baseline; N4/N5 apply as listed. No central implementation,
  central verification, real registration, live payment or external notification
  is exercised by this specification.

`cases.md` and `fixtures.json` are the versioned cases and concrete inputs.
All execution is **NOT RUN**. A future result must identify its actual revision,
platform/driver, boundary, event ordering and independent before/after evidence.
A missing waiting boundary is an unexercised variant, not a pass. Later oracle
changes require a new version and rationale; this version is retained.
