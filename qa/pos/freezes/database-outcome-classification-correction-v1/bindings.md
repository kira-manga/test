# Harness bindings and focused execution

Independent freeze: `ca6c735a` (cherry-pick of `76b25b6b`). Harness wiring:
`4bbf4ec5`. No production source changed.

| Frozen ID | Active method |
| --- | --- |
| DBO-001 | `RoomLocalAccessIssuanceStoreTest.duplicateInsertCannotExtendOrRebindEvenAnIdenticalExistingSession` |
| DBO-002 | `RoomLocalAccessIssuanceStoreTest.caughtDuplicateInsertPoisonsTheTransactionAndRollsBackAnEarlierDistinctIssuance` |
| DBO-003 | `RoomLocalAccessIssuanceStoreTest.issuanceForeignKeyRequiresAnExistingBranchAndDoesNotProvisionIt` |
| DBO-004 | `RoomLocalAccessIssuanceStoreTest.implicitRowidConflictsCannotDeleteAnotherIssuanceThroughAnyAliasOrScope` (`-1` insert arm only) |
| DBO-005 | `RoomPersistentThrottleStoreTest.enclosingWriterTransactionCannotReturnProvisionalThrottleSuccess` |

The exact uncertain type, sanitized message, absent cause and empty suppressed
exceptions are asserted. All existing snapshot, rollback, immutable issuance,
one-use and no-provisional-success assertions remain. Known corrupt, malformed,
wrong-key/provider and stale retained-view cases still use the prior known-refusal
helper.

On 9 November 2026 the two complete classes executed at `4bbf4ec5`:

```text
./gradlew :core:database:jvmTest \
  --tests com.ukkera.pos.database.RoomLocalAccessIssuanceStoreTest \
  --tests com.ukkera.pos.database.RoomPersistentThrottleStoreTest
```

| Class | Tests | Failures | Errors | Skipped |
| --- | ---: | ---: | ---: | ---: |
| RoomLocalAccessIssuanceStoreTest | 18 | 0 | 0 | 0 |
| RoomPersistentThrottleStoreTest | 32 | 0 | 0 | 0 |
| Total | 50 | 0 | 0 | 0 |

`BUILD SUCCESSFUL`. Actual XML and the command log are retained locally. This is
file-backed bundled SQLite/Room JVM evidence with synthetic cryptographic and
authorization fixtures, not native original/custody, login or owner acceptance.
The earlier full database run at `8dbefc45` remains **1,060 tests / 7 failures**;
it is preserved. This focused pass does not claim a succeeding full database run
or resolve the two historical opener/migration coverage conflicts.

Retained result XML SHA-256:

