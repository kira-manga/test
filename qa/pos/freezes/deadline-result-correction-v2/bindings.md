# Harness bindings — deadline result correction v2

Successor pointer: `qa/pos/freezes/deadline-result-correction-v2`
(`POS-DEADLINE-RESULT-CORRECTION-V2`).

## Changed assertions

Only the deadline deferred-reason assertions at proven full-ownership rollbacks
were changed. Each carries the successor pointer in a comment.

| Case | Test | Location | Change |
| --- | --- | --- | --- |
| DRC-002 | `CheckoutAdmissionDeadlineIntegrationTest` / `checkoutAdmissionDeadline` | `commitOffset >= 0` branch, around line 118 | `STORAGE_UNCERTAIN` → `PRECONDITION_EXPIRED` |
| DRC-002 | `CheckoutAtomicityIntegrationTest` / `checkoutCommitDeadline` | `delta >= 0` branch, around line 310 | `STORAGE_UNCERTAIN` → `PRECONDITION_EXPIRED` |
| DRC-002 | `RoomCurrentLocalAuthorizationAtomicityTest` / `finalSuspendableProtectedReadsCannotMoveTheLastBusinessDeadlineCheckEarlier` | around line 163 | `STORAGE_UNCERTAIN` → `PRECONDITION_EXPIRED` |
| DRC-002 | `StoreRecoveryAdversarialTest` / `deadlineReachedAtFinalSuspendingBoundaryRollsBackInsteadOfAcknowledgingExpiredWork` | around line 397 | `STORAGE_UNCERTAIN` → `PRECONDITION_EXPIRED` |

No production source file was edited. No build or test execution was performed. The
current finalizer's existing typed rollback is consistent with the frozen oracle, but
the oracle is the public behavior in the freeze, not the implementation.

## Assertions intentionally left intact

- All state/no-write assertions around the changed reasons:
  full database-state equality, fresh-connection/reopen equality, absent retained
  command, absent operation rows/counter/claim, unchanged prior totals.
- `CheckoutAtomicityIntegrationTest` storage fault cases (around lines 154 and 189)
  remain `STORAGE_UNCERTAIN`, including the pre/post-commit driver cuts.
- `RoomCurrentLocalAuthorizationAtomicityTest` actual protected commit-failure case
  (around line 204) remains `STORAGE_UNCERTAIN`.
- `StoreRecoveryAdversarialTest` authorization/audit refusal case (around lines
  295–298) remains its existing `AUTHORIZATION_DENIED`/`STORAGE_UNCERTAIN`
  distinction; it is not a deadline rollback.
- All retry/replay assertions remain as written:
  - `CheckoutAdmissionDeadlineIntegrationTest` re-executes the same original request,
    records its current business rejection, and replays that recorded result.
  - `CheckoutAtomicityIntegrationTest` re-executes the same original request at the
    expired lease and expects the conclusive `Held` result, then retains it.
  - `StoreRecoveryAdversarialTest` re-executes the same original request, records the
    conclusive `precondition.expired` business rejection, and replays it.
  - `RoomCurrentLocalAuthorizationAtomicityTest` retains its state-equality proof.
  These are DRC-007B/DRC-011B re-evaluation outcomes, not replay of the transient
  deferred reason.

## Surface separation

- DRC-007A (nonrecording native hold) is already covered by the existing
  `NativeFoodRejectionAdmissionSupportingTest` selection cases; this wiring does not
  alter those cases or their oracle.
- DRC-007B/DRC-011B (deferred final-commit deadline) are bound by the four deadline
  tests above. The deferred reply is not treated as a durable `REJECTED`.

## Evidence status

No historical failure evidence was supplied or generated. The exact prior snippets
and oracle are in `predecessor-evidence.md`. Passing status remains unverified until
a separate executor runs the authorized non-device tests.
