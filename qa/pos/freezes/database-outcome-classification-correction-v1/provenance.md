# Provenance — database outcome classification correction v1

## Ownership and sequence

- This is an independent test/security-owner adjudication of the Epic 3 database
  regression conflict at base revision `27917704`.
- Original immutable requirements, the existing local-authentication/throttle
  freezes, the active tests and the protected-storage implementation were read
  before deciding. The decision is therefore not represented as source-blind.
- The freeze files were committed before any harness assertion was edited. The
  predecessor snippets and blob hashes are preserved in
  `predecessor-evidence.md`.
- No production source was edited. No build or test was executed by this
  designer; the root owner retains all run authority.

## Basis for the decision

The frozen authentication design requires that a storage-uncertain outcome remain
distinguishable from success and from a confirmed pre-commit failure, and states
that a timeout, cancellation or **exception** must not be equated with confirmed
rollback (`qa/pos/freezes/local-authentication-storage-v1/SPECIFICATION.md`).
The public contract requires failure-before-commit rollback and reserves
unresolved/storage-uncertain reporting for an indeterminate commit
(`qa/pos/contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md`). The quality plan
requires honest storage-failure behaviour rather than fabricated success or a
silently discarded result (`POS_TEST_AND_QUALITY_PLAN.md` Q-DB-02/03/06 and
Q-SEC-03/09).

The protected-storage implementation follows that boundary:

- deterministic record/content/provider checks call `refuse()` and surface the
  sanitized known `IllegalStateException("Protected local record unavailable")`;
- SQL writer/DAO failures call `uncertain()` and surface
  `RoomLocalStorageUncertain("Local security storage outcome uncertain")`;
- an unsupported nested/borrowed writer entry is rejected by the writer guard and
  mapped to storage uncertainty rather than returning a value that could outlive
  the outer transaction.

The predecessor tests used the known-refusal helper for SQL `INSERT` constraints
and expected a typed denial for the nested writer. That conflated the two
boundaries. The successor oracle changes only the failure classification. It does
not weaken any state, rollback, one-use, sanitization or no-provisional-success
assertion.

## Why no production fix

Turning a generic DAO exception into a known refusal would require distinguishing
constraint failures from other SQL failures across bundled JVM/native SQLite and
platform drivers. The frozen boundary does not require that distinction, and the
independent authentication design explicitly forbids treating an exception as
confirmed rollback. A production change would broaden the blast radius into
unrelated SQL-read/write paths and the verifier’s storage-uncertain mapping while
the existing conservative result already satisfies the security obligations.
The narrow, independently justified correction is therefore the test oracle.

## Scope and preservation

- Revised expectations: DBO-001 through DBO-005 only.
- Known-refusal controls for missing, corrupt, malformed, wrong-key and
  unqualified-provider records remain unchanged.
- `StoreRecoveryAdversarialTest.publicFactoryDefaultsNeverAdmitNewWorkOrNegativeExistence`
  is explicitly out of scope. Its retired-entry known refusal does not change the
  SQL-writer/borrowed-writer boundary; the root owner will arrange its separate
  successor contract.
- No immutable prior packet, requirement or contract is edited.
- No failure is relabelled as a pass. The observed failure is recorded, and the
  corrected tests remain unexecuted until the root owner runs them.

## Source inputs

Pinned in `manifest.json`, including:

- `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`;
- `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`;
- `qa/pos/contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md`;
- `qa/pos/freezes/local-authentication-storage-v1/SPECIFICATION.md`;
- `qa/pos/freezes/local-throttle-lifecycle-v1/cases.md`;
- the predecessor test blobs listed in `predecessor-evidence.md`.
