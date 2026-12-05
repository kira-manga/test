# Frozen cases — database outcome classification correction v1

Freeze: `POS-DATABASE-OUTCOME-CLASSIFICATION-CORRECTION-V1`
Base revision: `27917704`
Status: frozen before harness assertion edits.

These cases correct only the **classification** of failures that occur in the
protected SQL writer/DAO path. Every no-write, rollback, sanitization and
one-use assertion from the predecessor tests remains in force. Known-refusal
cases for missing/corrupt protected records, invalid metadata, wrong keys or an
unqualified provider remain on the existing unavailable path and are not revised.

## Case index

| ID | Test | Status | Exact expected result |
| --- | --- | --- | --- |
| DBO-001 | `RoomLocalAccessIssuanceStoreTest.duplicateInsertCannotExtendOrRebindEvenAnIdenticalExistingSession` | revised classification | `RoomLocalStorageUncertain`; no row or existing-session change |
| DBO-002 | `RoomLocalAccessIssuanceStoreTest.caughtDuplicateInsertPoisonsTheTransactionAndRollsBackAnEarlierDistinctIssuance` | revised classification | inner failure is an `IllegalStateException` subtype; outer result is `RoomLocalStorageUncertain`; earlier distinct insert rolled back |
| DBO-003 | `RoomLocalAccessIssuanceStoreTest.issuanceForeignKeyRequiresAnExistingBranchAndDoesNotProvisionIt` | revised classification | `RoomLocalStorageUncertain`; missing branch not provisioned; no issuance row |
| DBO-004 | `RoomLocalAccessIssuanceStoreTest.implicitRowidConflictsCannotDeleteAnotherIssuanceThroughAnyAliasOrScope` (`-1` rowid arm) | revised classification | `RoomLocalStorageUncertain`; victim issuance unchanged |
| DBO-005 | `RoomPersistentThrottleStoreTest.enclosingWriterTransactionCannotReturnProvisionalThrottleSuccess` | revised classification | `RoomLocalStorageUncertain`; no permit/success; outer writer transaction remains active and unwritten |

## DBO-001 — Duplicate immutable issuance insert

- Scenario/gates: protected immutable issuance; Q-DB-02/03/06; blueprint §3
  protected persistence and §5.4 storage/unavailable honesty.
- Input/action: seed one valid issuance, then insert the same logical session
  identity under replacement payload variants.
- Observable assertions:
  1. Each insert attempt fails with exactly `RoomLocalStorageUncertain`.
  2. The sanitized message is exactly
     `Local security storage outcome uncertain`.
  3. The failure has no cause and no suppressed exceptions.
  4. No protected or ordinary row changes; the original issuance remains.
  5. No replacement, rebinding, update or second issuance becomes visible.
- Exact expected result: storage-uncertain refusal; no effects.
- Sources: `qa/pos/freezes/local-authentication-storage-v1/SPECIFICATION.md`
  (“never equate ... exception with confirmed rollback”),
  `qa/pos/contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md`
  (“Failure before commit ...; an indeterminate commit is reported as
  unresolved/storage-uncertain”),
  `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md` Q-DB-02/03/06,
  `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §5.4.

## DBO-002 — Caught duplicate insert poisons the writer

- Scenario/gates: protected immutable issuance; Q-DB-03; blueprint §5.2
  transaction boundary.
- Input/action: insert one distinct issuance, then attempt a duplicate insert and
  catch the sanitized `IllegalStateException` inside the transaction body.
- Observable assertions:
  1. The inner duplicate failure is caught as an `IllegalStateException`
     (`RoomLocalStorageUncertain` is a subclass).
  2. The caller cannot continue and commit the earlier distinct insert; the outer
     result is exactly `RoomLocalStorageUncertain`.
  3. The sanitized message/cause rules in DBO-001 hold.
  4. The complete pre-transaction snapshot is restored; no earlier distinct
     issuance survives.
- Exact expected result: storage-uncertain refusal; the writer is poisoned and
  the whole transaction rolls back.
- Sources: same as DBO-001, plus blueprint §5.2 (“transaction resolves concurrent
  first submissions; a separate pre-check is insufficient”).

## DBO-003 — Foreign-key failure cannot provision a branch

- Scenario/gates: protected immutable issuance; Q-DB-02/03/06; blueprint §2.2
  tenant foreign keys and §3 protected persistence.
- Input/action: insert an issuance whose branch scope has no existing branch row.
- Observable assertions:
  1. The failure is exactly `RoomLocalStorageUncertain`, not known refusal.
  2. The sanitized message/cause rules in DBO-001 hold.
  3. The missing branch is not created or provisioned implicitly.
  4. No issuance row is visible and the pre-state snapshot is unchanged.
- Exact expected result: storage-uncertain refusal; no effects or implicit
  provisioning.
- Sources: DBO-001 sources plus blueprint §2.2 and §3.

## DBO-004 — Raw implicit-rowid conflict preserves the victim

- Scenario/gates: protected immutable issuance; Q-DB-02/03; blueprint §3.
- Input/action: seed a deliberately raw protected row with rowid `-1`, then use the
  supported issuance insert path for a fresh identity. SQLite’s omitted
  `NEW.rowid` sentinel is `-1`.
- Observable assertions:
  1. The insert fails with exactly `RoomLocalStorageUncertain`.
  2. The sanitized message/cause rules in DBO-001 hold.
  3. The raw victim row and its protected content remain unchanged.
  4. No fresh issuance row is added.
- Exact expected result: storage-uncertain refusal; no deletion or replacement of
  the pre-existing row.
- Sources: DBO-001 sources.

## DBO-005 — Enclosing writer cannot return a provisional throttle success

- Scenario/gates: persistent throttle reserve; Q-SEC-03/09, Q-DB-03/05/06;
  public authentication contract (“cancellation/lost response does not prove
  absence”; successful completion is atomic) and frozen LTL-15/16/LTL-26 wording.
- Input/action: capture one throttle attempt, open an `IMMEDIATE` writer
  transaction, then call `reserve` from inside that enclosing transaction.
- Observable assertions:
  1. `reserve` fails with exactly `RoomLocalStorageUncertain`; it returns no
     `Allowed` permit and no provisional success.
  2. The sanitized message/cause rules in DBO-001 hold.
  3. The enclosing writer transaction is still active after the caught failure;
     the nested call performed no inner commit.
  4. Both throttle bucket rows are byte-for-byte unchanged after the outer
     transaction ends.
  5. A subsequent unborrowed use is not authorized by this failed call.
- Exact expected result: storage-uncertain refusal; no permit, no bucket change.
- Sources: `qa/pos/contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md`
  credential-attempt boundary; `qa/pos/freezes/local-throttle-lifecycle-v1/cases.md`
  LTL-02/LTL-15/LTL-16/LTL-26; `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`
  Q-SEC-03/09 and Q-DB-03/05/06; `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`
  §5.2–5.4.

## Unchanged known-refusal controls

The following remain known-refusal/unavailable cases and are not revised:

- missing issuance reads;
- malformed metadata, wrong schema/format/algorithm/key, oversized ciphertext;
- noncanonical or wrong-inner-identity AEAD payloads;
- unqualified key-context reads and inserts;
- returned/retained transaction after its owner closes;
- wrong store owner/provisioning identity.

These cases exercise deterministic protected-record/provider refusals before a
successful protected SQL mutation. They must not be converted to storage-uncertain
by this correction.
