# Frozen cases — deadline result correction v2

Freeze: `POS-DEADLINE-RESULT-CORRECTION-V2`
Base revision: `f71044b8`
Status: frozen before harness assertion edits.

This version inherits v1 cases unchanged except DRC-007 and DRC-011. The v1 text is
preserved at `../deadline-result-correction-v1/cases.md`; it is not amended. Exact
definitions of final business deadline, proven rollback, outer uncertainty and the
no-write set are those in v1.

## Case index

| ID | Name | Status | Exact expected result |
| --- | --- | --- | --- |
| DRC-001 | Deadline already expired before any write | carry forward v1 | `PRECONDITION_EXPIRED`; no effects |
| DRC-002 | Proven rollback after staged writes at the deadline | carry forward v1 | `PRECONDITION_EXPIRED`; no effects |
| DRC-003 | Rollback failure at the deadline | carry forward v1 | `STORAGE_UNCERTAIN` |
| DRC-004 | Outer transaction ownership not held | carry forward v1 | `STORAGE_UNCERTAIN` |
| DRC-005 | Timeout/cancellation/process death without rollback proof | carry forward v1 | `STORAGE_UNCERTAIN` |
| DRC-006 | Commit proven before the deadline boundary | carry forward v1 | `COMMITTED`; cleanup independent |
| DRC-007A | Nonrecording native hold retry | revised (was part of v1 DRC-007) | `PRECONDITION_EXPIRED` on each evaluation; no effects |
| DRC-007B | Deferred final-commit deadline retry | revised (was part of v1 DRC-007) | initial `PRECONDITION_EXPIRED`; same-ID retry re-evaluates to a permitted non-success conclusion |
| DRC-007C | Changed payload under the same operation ID | carry forward from v1 DRC-007 | payload-mismatch rejection; no effects |
| DRC-008 | Recovery from `STORAGE_UNCERTAIN` | carry forward v1 | `COMMITTED` if present; otherwise bounded same-ID recovery |
| DRC-009 | Exact deadline boundary under concurrent delivery | carry forward v1 | exactly one of `COMMITTED` or `PRECONDITION_EXPIRED` |
| DRC-010 | Existing unsupported retained history stays held | carry forward v1 | `PRECONDITION_EXPIRED`; prior history unchanged |
| DRC-011A | Restart after a nonrecording hold | revised (was part of v1 DRC-011) | `PRECONDITION_EXPIRED`; no effects |
| DRC-011B | Restart after a deferred final-commit rollback | revised (was part of v1 DRC-011) | no rows from the attempt; same-ID retry per DRC-007B |

## DRC-007A — Nonrecording native hold retry

- Scenario/gates: assigned native-history admission for an unsupported
  `precondition.expired` refusal; Q-RES-02.
- Input/action: an original streamed FOOD/RETURN proposal has no explicitly supported
  native-history qualification path and its exact refusal is
  `precondition.expired`. The transient proposal is discarded. The same unchanged
  original refusal is presented again.
- Observable assertions:
  1. Each evaluation returns exactly `PRECONDITION_EXPIRED`.
  2. The no-write set is absent on every evaluation.
  3. The original Client request and physical evidence remain preserved.
  4. No fresh operation, reprice, source substitution or success response is
     authorized.
  5. Previously unsupported retained history remains held and is not repaired,
     reinterpreted or promoted.
- Exact expected result: `PRECONDITION_EXPIRED` for each unchanged unsupported
  refusal; no effects.
- Sources: assigned `contracts/native-food-rejection-admission.md:3-13,21-25`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:120`.

## DRC-007B — Deferred final-commit deadline retry

- Scenario/gates: final commit deadline finalizer; REL-10; Q-DB-03; Q-RES-02;
  Q-RES-09.
- Input/action: the handler produced an apply proposal and staged writes, but the
  authoritative final business deadline is reached at the final commit decision. The
  transaction performs a typed rollback and returns `MutationReply.Deferred` with
  `PRECONDITION_EXPIRED`. The same original operation ID and payload are then
  retried.
- Observable assertions:
  1. The initial reply is exactly `MutationReply.Deferred` with
     `PRECONDITION_EXPIRED`.
  2. The attempt appends no operation result, journal, business mutation, audit,
     outbox or native-history event, and prior durable state is unchanged.
  3. The deferred reply is not a durable `REJECTED` or `NOT_RECORDED` result and
     carries no stored business result.
  4. A same-ID retry re-evaluates the original request under current business state.
     Permitted conclusive outcomes are:
     - the same final-deadline condition recurs: `Deferred(PRECONDITION_EXPIRED)`
       again, still with no rows from the attempt; or
     - the handler produces a current business rejection: exactly one durable
       `Recorded(committed = false)` result with that current stable code and exactly
       one result/journal/audit/outbox record for the concluded operation; or
     - the handler produces a conclusive non-success held/business result: exactly
       one durable `Recorded` result with exactly the authorized effects of that
       result.
  5. A retry never creates a second operation identity, duplicates effects, or
     fabricates success. The deferred hold itself authorizes no success, reprice or
     fresh operation.
  6. Before retry, authoritative lookup may report absent-at-current-writer; "not
     found" is never permanently cached as a financial failure.
  7. The original actor and original request are retained.
- Exact expected result: initial `PRECONDITION_EXPIRED` deferred with no effects; a
  same-ID retry concludes only with one of the permitted non-success outcomes above.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:285,292-295`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:120,123,202,207`;
  assigned `contracts/native-food-rejection-admission.md:8-13`.

## DRC-007C — Changed payload under the same operation ID

- Scenario/gates: duplicate delivery with changed payload; Q-RES-02.
- Input/action: the original operation ID is submitted with a different payload.
- Observable assertions:
  1. The result is the existing payload-mismatch rejection
     (`OPERATION_PAYLOAD_MISMATCH` or existing equivalent), not silent acceptance,
     replay or re-execution.
  2. The no-write set is absent for the changed-payload attempt.
  3. The original request/evidence remains preserved.
- Exact expected result: payload-mismatch rejection; no effects.
- Sources: `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:279,285`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:120`.

## DRC-011A — Restart after a nonrecording hold

- Scenario/gates: process restart after an unsupported native hold; REL-04;
  Q-DB-03.
- Input/action: the unsupported `precondition.expired` refusal is evaluated and the
  transient proposal is discarded, then the process restarts. The same unchanged
  original request is presented while the native-history support is still absent.
- Observable assertions:
  1. The result is exactly `PRECONDITION_EXPIRED`.
  2. The no-write set is absent after restart.
  3. Prior durable state, the original Client request and physical evidence are
     preserved.
  4. No fresh operation, reprice, source substitution or success response occurs.
- Exact expected result: `PRECONDITION_EXPIRED`; no effects.
- Sources: assigned `contracts/native-food-rejection-admission.md:8-13`;
  `original/POS_TEST_AND_QUALITY_PLAN.md:122,124`;
  `original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md:147`.

## DRC-011B — Restart after a deferred final-commit rollback

- Scenario/gates: process termination/restart after the final-commit deadline
  rollback, before a response; REL-04; REL-10; Q-DB-03.
- Input/action: DRC-007B's first attempt rolled back at the deadline, then the process
  restarts before the client receives a response. The same original operation ID and
  payload are presented to the fresh process.
- Observable assertions:
  1. No operation result, journal, business mutation, audit, outbox or native-history
     event from the rolled-back attempt exists after restart.
  2. Prior durable state is unchanged.
  3. The same-ID retry follows DRC-007B's permitted non-success conclusions.
  4. No duplicate effects, fresh operation or fabricated success occurs.
  5. The original request/evidence is preserved.
- Exact expected result: no rows from the attempt; same-ID re-evaluation per DRC-007B.
- Sources: `original/POS_TEST_AND_QUALITY_PLAN.md:122-124`;
  `original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md:147`;
  `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:285`.
