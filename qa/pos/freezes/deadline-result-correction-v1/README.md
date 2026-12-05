# Deadline result correction freeze v1

- Freeze ID: `POS-DEADLINE-RESULT-CORRECTION-V1`
- Version: `deadline-result-correction-v1` (separately versioned correction; no frozen predecessor is edited)
- Status: **FROZEN** — cases and expected results were committed before inspecting the
  active test harness, application source, diffs, build logs, implementation reviews or
  execution results.
- Base revision: `f71044b872f815c83a498f6d31dab609fd016d77` (`f71044b8`).
- Successor pointer for active harness:
  `qa/pos/freezes/deadline-result-correction-v1` (`POS-DEADLINE-RESULT-CORRECTION-V1`).
- Superseded expectation: the active harness's prior deadline deferred-reason
  assertion that a proven transaction rollback at the final business deadline is
  `STORAGE_UNCERTAIN`. That prior expectation is preserved verbatim, with the
  historical failure evidence, in `predecessor-evidence.md`; it is not deleted or
  rewritten.

## Normative correction

1. **Proven deadline rollback is a deterministic rejection.** When the authoritative
   final business deadline for an operation has expired, and the writer transaction
   (including full outer-transaction ownership) is proven rolled back, the operation
   result is `PRECONDITION_EXPIRED`. It is not `STORAGE_UNCERTAIN`, not success, and
   not an unresolved storage outcome.
2. **No effects.** A `PRECONDITION_EXPIRED` deadline rejection appends no operation,
   journal, business mutation, audit, outbox or native-history event. It does not
   invalidate physical evidence or forget the Client's original request. It authorizes
   no fresh operation, reprice, source substitution or success response.
3. **Actual outer uncertainty remains uncertain.** If outer commit, storage or
   cleanup outcome is not proven — for example a failed rollback, a transaction
   borrowed from an already-open outer transaction, an I/O/storage fault across the
   commit boundary, process death without durable commit/rollback evidence, or a
   transport timeout/cancellation that is not proof of rollback — the result remains
   `STORAGE_UNCERTAIN`. No success and no deterministic business rejection may be
   fabricated.
4. **Proof requirement.** A thrown exception, a timeout, a cancellation, a harness
   wait or a transaction API returning are not rollback proof. Proof requires a
   fresh-connection/process read showing that no staged writes, operation result,
   journal, audit, outbox or native-history event from the attempted operation
   exists, with the transaction's outer ownership held and rollback completion
   established. The final business deadline is an authoritative business condition,
   not a transport/harness timeout and not a wall-clock inference.
5. **Commit wins before the deadline boundary.** If the durable business commit is
   already proven, a later deadline or separately dispatched cleanup/outbox failure
   does not retroactively reject or uncommit it. The original `COMMITTED` result
   stands and cleanup/outbox state is reported independently.

## Independent determination

The correction is independently supported. The original requirements require a
distinct classification of `Committed`, `Rejected` and unknown outcomes; a
deterministic business rejection with no effects; an honest unknown outcome only
where the committed result cannot be determined; and no fabricated success for an
uncommitted operation. A proven full-ownership rollback caused by the final business
deadline is therefore a deterministic business rejection, not a storage-uncertain
outcome.

The exact identifier `PRECONDITION_EXPIRED` is not named in the original handoff.
It is supplied by the assigned public behavior for `precondition.expired` refusals.
No original requirement found in the permitted inputs contradicts that identifier or
the classification. The original requirements are silent on the literal code name,
not in conflict with it.

The prior `STORAGE_UNCERTAIN` expectation conflated a proven no-effect business
rejection with an unknown commit/storage outcome. That would misstate the operation
as unresolved, invite unnecessary fencing/recovery, and contradict the required
separation between deterministic rejection and unknown outcome. `STORAGE_UNCERTAIN`
remains correct for the uncertainty cases enumerated below.

## Scope

In scope: deadline-caused admission/business rejection; proven rollback versus outer
commit/storage/cleanup uncertainty; state/no-write preservation; retry, replay and
recovery of the two distinct outcomes; the commit/deadline boundary; and the exact
expected reason for each. Cases are in `cases.md`.

Explicitly out of scope and unchanged:

- Security issuance, throttle and unrelated reason-code conflicts.
- Schema fixtures and migrations.
- An explicitly qualified closed refusal that must continue through the existing
  protected recording path with its current authorization, resources, native
  ownership and atomic-persistence requirements. This correction only defines the
  unqualified/expired hold path.
- Any production/source edit. This freeze changes no implementation.
- Any claim that a harness, build or execution has passed. No execution was performed
  for this design.

## Historical preservation

The prior expectation and any historical failure evidence are retained without
alteration in `predecessor-evidence.md`. The frozen oracle in `cases.md` is not
changed to fit an execution result. If a later owner decision requires a different
behavior, it must be a new separately designed and separately versioned freeze that
retains this version.

## Files

- `cases.md` — frozen cases, inputs/actions, observable assertions, exact expected
  results and source citations.
- `manifest.json` — machine-readable freeze metadata, case index and oracle.
- `provenance.md` — permitted inputs, isolation attestation and ownership separation.
- `verification-matrix.md` — required layers, platforms, network/failure variants and
  unresolved owner decisions.
- `predecessor-evidence.md` — added only after this freeze commit; exact prior source
  snippet/oracle and historical failure evidence, without changing the frozen cases.
- `bindings.md` — added only after this freeze commit; successor wiring map to the
  active harness.
