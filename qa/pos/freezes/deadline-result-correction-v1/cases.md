# Frozen cases — deadline result correction v1

Freeze: `POS-DEADLINE-RESULT-CORRECTION-V1`
Base revision: `f71044b8`
Status: frozen before harness/source inspection.

All reasons below are exact public result values, not localized messages. A rejected
operation must have no committed effects from the attempted command. `PRECONDITION_EXPIRED`
is a deterministic business rejection; `STORAGE_UNCERTAIN` is an honest unknown
outcome. Neither is success. Neither implies that external physical evidence was
reversed.

## Definitions used by every case

- **Final business deadline** — the authoritative business condition after which the
  operation may not be admitted or finalized under its governing policy (the
  `precondition.expired` refusal class). It is not a transport timeout, a test/harness
  wait, or an inference from the local wall clock alone.
- **Proven rollback** — the attempted writer transaction, including outer ownership,
  is established to have rolled back: a fresh connection/process reads no staged
  writes and no operation result, journal, business mutation, audit, outbox or
  native-history event from the attempt; prior durable state is unchanged.
- **Outer uncertainty** — any residual doubt about whether the outer commit, storage
  or cleanup outcome committed. This includes failed rollback, a transaction borrowed
  from an already-open outer transaction, I/O/storage failure across the commit
  boundary, process death without durable commit/rollback evidence, and a timeout or
  cancellation that is not proof of rollback.
- **No-write set** — operation/result row, journal, domain/business mutation, audit,
  outbox and native-history event. The attempted operation appends none of these on a
  `PRECONDITION_EXPIRED` or otherwise rejected deadline path.

## DRC-001 — Deadline already expired before any write

- Scenario/gates: deadline admission; REL-10 pre-commit failure; Q-DB-03.
- Input/action: a syntactically valid operation whose authoritative final business
  deadline is already expired when admitted. No writer mutation is attempted.
- Observable assertions:
  1. The observable operation result is exactly `PRECONDITION_EXPIRED`.
  2. The no-write set is absent.
  3. Prior committed business, journal, audit, outbox and native-history state is
     unchanged.
  4. The Client's original request and any physical evidence remain preserved and are
     not invalidated.
  5. No fresh operation, reprice, source substitution or success response is
     authorized.
- Exact expected result: `PRECONDITION_EXPIRED`; no effects.
- Sources: assigned public behavior `contracts/native-food-rejection-admission.md:8-13`;
  `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:278-280,292`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:119,122`.

## DRC-002 — Proven rollback after staged writes at the deadline (corrected case)

- Scenario/gates: deadline crosses after the writer stages work; full-ownership
  transaction aborts and rollback is proven; REL-10; Q-DB-03; Q-DB-04.
- Input/action: an operation begins before the final business deadline, performs
  representative staged writes, then the deadline becomes final and the writer
  transaction aborts. Rollback completes and a fresh connection/process proves the
  no-write set is absent and prior durable state is unchanged.
- Observable assertions:
  1. The observable operation result is exactly `PRECONDITION_EXPIRED`.
  2. It is **not** `STORAGE_UNCERTAIN`, not `COMMITTED`, not success and not a
     transport/localized failure.
  3. The fresh-read no-write proof holds for every member of the no-write set.
  4. Prior committed rows and totals are unchanged.
  5. The Client's original request and any physical evidence remain preserved.
  6. No fresh operation, reprice, source substitution or success response occurs.
  7. No fence or recovery-only state is required solely because of this proven
     rejection.
- Exact expected result: `PRECONDITION_EXPIRED`; no effects.
- Prior active expectation (preserved, not frozen): `STORAGE_UNCERTAIN`.
  Correction rationale: a proven no-effect rollback caused by the final business
  deadline is a deterministic business rejection, not an unknown commit/storage
  outcome.
- Sources: assigned public behavior `contracts/native-food-rejection-admission.md:8-13`;
  `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:280-285,287-295,299-311`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:122,149-157,202`;
  `original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md:145-147,169`;
  `original/POS_ACCEPTANCE_SCENARIOS.md:140`.

## DRC-003 — Rollback itself fails at the deadline

- Scenario/gates: deadline abort, rollback failure; Q-DB-03; Q-DB-06; REL-10.
- Input/action: the deadline makes the operation inadmissible after staged writes; the
  rollback attempt throws or otherwise fails, so the writer cannot establish that the
  staged state was removed and cannot establish the outer commit outcome.
- Observable assertions:
  1. The observable result is exactly `STORAGE_UNCERTAIN`.
  2. It is not `PRECONDITION_EXPIRED`, not `COMMITTED` and not success.
  3. No returned payload or authoritative totals claim success, and no assertion is
     made that rolled-back data was restored.
  4. Protected subsequent work is fenced as uncertain according to the existing
     recovery contract.
  5. The Client's original request and physical evidence remain preserved for
     operation-ID recovery.
  6. A later successful recovery may resolve the outcome; at decision time it remains
     uncertain.
- Exact expected result: `STORAGE_UNCERTAIN`; no fabricated success or rejection.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:285,292,295,309`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:122-123,153,156,202`;
  `original/POS_ACCEPTANCE_SCENARIOS.md:140`;
  `original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md:303,726`.

## DRC-004 — Outer transaction ownership is not held

- Scenario/gates: deadline abort inside a loan from an already-open outer transaction;
  Q-DB-03; Q-DB-04; REL-10.
- Input/action: the deadline abort occurs on a transaction borrowed from an
  already-open outer transaction. The local rollback succeeds, but the outer
  transaction's commit/cleanup outcome is not owned or proven by the deadline path.
- Observable assertions:
  1. The observable result is exactly `STORAGE_UNCERTAIN`.
  2. It is not `PRECONDITION_EXPIRED` and not `COMMITTED`.
  3. No claim is made that the whole transaction rolled back or that staged outer
     state was safely restored.
  4. Protected work remains fenced until the outer outcome is resolved.
  5. The original request and physical evidence remain preserved.
- Exact expected result: `STORAGE_UNCERTAIN`.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:280,309`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:153,202`;
  `original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md:145-147`;
  `original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md:303,498`.

## DRC-005 — Timeout, cancellation or process death without rollback proof

- Scenario/gates: lost response / interruption at the deadline; Q-RES-02; REL-04;
  REL-10; Q-DB-03.
- Input/action: the deadline elapses while the operation is in flight; the caller sees
  a timeout/cancellation, or the process terminates before durable commit/rollback
  evidence is available. Rollback is not proven.
- Observable assertions:
  1. The observable result is exactly `STORAGE_UNCERTAIN`.
  2. It is not `PRECONDITION_EXPIRED`; a timeout or cancellation is not treated as
     rollback.
  3. No success or deterministic rejection is fabricated.
  4. The original command/attestation, operation identity and physical evidence are
     preserved for lookup/retry.
  5. Recovery queries the same operation identity; no duplicate charge, stock,
     kitchen issue, ticket or settlement occurs.
- Exact expected result: `STORAGE_UNCERTAIN` (transport-level
  `OUTCOME_UNKNOWN`/lookup behavior does not change the public uncertain
  classification).
- Sources: `original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md:303,498`;
  `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:285,294-295`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:202-207`;
  `original/POS_ACCEPTANCE_SCENARIOS.md:134,140`.

## DRC-006 — Commit proven before the deadline boundary (guard against over-correction)

- Scenario/gates: durable commit before response; REL-04; failure after commit/before
  response; Q-RES-02.
- Input/action: the business transaction commits durably before the final deadline is
  checked or before the response is prepared. The deadline later passes, or a
  separately dispatched cleanup/outbox job fails after commit.
- Observable assertions:
  1. The observable result is the original durable `COMMITTED` result.
  2. It is not `PRECONDITION_EXPIRED` and not `STORAGE_UNCERTAIN`.
  3. The committed business effects, operation result, audit, journal and required
     outbox work remain durable and are not retracted.
  4. Cleanup/outbox state is reported independently and retried idempotently.
  5. Retry/lookup returns the same committed result without repeating effects.
- Exact expected result: `COMMITTED` with the original stored result; independent
  cleanup state. A proved commit is never retroactively rejected by a later deadline.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:282-283,291`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:123`;
  `original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md:301-303,584,726`;
  `original/POS_OPERATIONAL_SPECIFICATION.md:150,298`;
  `original/POS_IMPLEMENTATION_PLAN.md:41-42`.

## DRC-007 — Retry/replay after `PRECONDITION_EXPIRED`

- Scenario/gates: duplicate delivery, lost response and restart after rejection;
  Q-RES-02; Q-DB-03.
- Input/action: the same original operation ID and payload are replayed after a DRC-002
  rejection; separately, the same ID is submitted with a changed payload.
- Observable assertions:
  1. Same ID and unchanged payload returns exactly `PRECONDITION_EXPIRED` again.
  2. The no-write set remains absent and no duplicate or compensating effect occurs.
  3. Same ID with changed payload is rejected as `OPERATION_PAYLOAD_MISMATCH` (or the
     existing equivalent payload-mismatch code), not silently accepted or re-executed.
  4. The original request/evidence remains preserved; no fresh operation identity is
     created by the retry.
- Exact expected result: same `PRECONDITION_EXPIRED`; changed-payload replay is a
  payload-mismatch rejection. No effects in either branch.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:279,285`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:120,207`.

## DRC-008 — Recovery from `STORAGE_UNCERTAIN`

- Scenario/gates: operation-ID recovery after uncertain outcome; REL-04; Q-RES-02;
  Q-RES-09.
- Input/action: a DRC-003/DRC-004/DRC-005 uncertain outcome is queried by the original
  operation identity after reconnect/restart.
- Observable assertions:
  1. If the original operation committed, recovery returns its original `COMMITTED`
     result and does not repeat effects.
  2. If no committed/known record exists while an earlier handler could still commit,
     the system does not infer failure and does not permanently cache "not found" as
     a financial outcome.
  3. Only a safe retry of the same original operation identity is offered.
  4. No fresh operation, second charge, duplicate stock issue, kitchen issue or
     settlement occurs.
  5. The original actor, attestation and evidence remain intact.
- Exact expected result: `COMMITTED` original result if present; otherwise bounded
  same-ID recovery, never a fabricated rejection or fresh execution.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:279,285,293-295`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:123,202,207,214`;
  `original/POS_IMPLEMENTATION_PLAN.md:151`.

## DRC-009 — Exact deadline boundary under concurrent delivery

- Scenario/gates: concurrent delivery at the deadline; Q-RES-01; Q-DB-03.
- Input/action: two conflicting deliveries race at the final business deadline
  boundary: one may linearize a durable commit before expiry; the other may linearize
  a deadline rejection before commit with a proven rollback.
- Observable assertions:
  1. Exactly one valid outcome is observed: either `COMMITTED` (if the durable commit
     linearized before the deadline) or `PRECONDITION_EXPIRED` (if the rejection
     linearized before commit and rollback is proven).
  2. Both outcomes are never observed, and no partial effect exists.
  3. If the outcome is `PRECONDITION_EXPIRED`, the no-write set is absent.
  4. If the outcome is `COMMITTED`, the effects are exactly those of the original
     command and retry returns the same result.
- Exact expected result: one serializable outcome, `COMMITTED` or
  `PRECONDITION_EXPIRED` per the linearization above; never both, never a partial.
- Sources: `original/POS_TEST_AND_QUALITY_PLAN.md:121,153`;
  `original/POS_ACCEPTANCE_SCENARIOS.md:21`;
  `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:280-283`.

## DRC-010 — Existing unsupported retained history stays held

- Scenario/gates: native-history admission boundary; assigned public behavior.
- Input/action: an already retained original unsupported history exists, and a new
  unqualified deadline refusal is handled through the nonrecording hold.
- Observable assertions:
  1. The existing unsupported retained history is not repaired, reinterpreted,
     rewritten or promoted by the new rejection.
  2. The new `PRECONDITION_EXPIRED` path appends no operation, journal, business
     mutation, audit, outbox or native-history event.
  3. Physical evidence and the Client's original request remain preserved.
  4. No source substitution, reprice, fresh operation or success response occurs.
- Exact expected result: `PRECONDITION_EXPIRED` for the new refusal; prior unsupported
  history remains exactly as held.
- Sources: assigned public behavior `contracts/native-food-rejection-admission.md:8-13,21-25`.

## DRC-011 — Restart after a proven rejection before the response

- Scenario/gates: process termination/restart after rejection, before response;
  REL-04; REL-10; Q-DB-03.
- Input/action: DRC-002's rollback and rejection decision complete, but the process
  terminates before the client receives the response. The same original request is
  presented after restart while the authoritative deadline remains expired.
- Observable assertions:
  1. The same unchanged request yields `PRECONDITION_EXPIRED`.
  2. No operation result, journal, business mutation, audit, outbox or native-history
     event from the rejected attempt exists after restart.
  3. Prior durable state is unchanged, and the original request/evidence is preserved.
  4. No fresh operation, reprice, source substitution or success response occurs.
- Exact expected result: `PRECONDITION_EXPIRED`; no effects.
- Sources: `original/POS_TEST_AND_QUALITY_PLAN.md:122,124`;
  `original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md:147`;
  assigned public behavior `contracts/native-food-rejection-admission.md:8-13`.
