# Predecessor evidence — prior database outcome oracle

Captured at base revision `27917704` before any harness assertion edit. These are
the exact predecessor expectations. They remain preserved here and in Git history;
the source files are edited only after this freeze commit.

## Predecessor source pins

| File | Git blob hash at base revision | Prior oracle |
| --- | --- | --- |
| `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/RoomLocalAccessIssuanceStoreTest.kt` | `9d938a4fa5f91d1515fe5b92bc8d114fa3ef0d1e` | `IllegalStateException("Protected local record unavailable")` |
| `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/RoomPersistentThrottleStoreTest.kt` | `96223df1ae2b669574d0caa8f1863f78337ff8e8` | `ThrottleReservation.Denied(STORE_UNAVAILABLE)` |
| `apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RoomLocalSecurityStore.kt` | `b727f741e55960b8c68abd9dc54814746d754c78` | DAO `operation` failures map to storage uncertainty |
| `apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RoomLocalSecurityBoundary.kt` | `e6c8947acb36a026fa749484a914685d7f331292` | SQL writer/cleanup failures map to storage uncertainty |

## Observed failure classification at the base revision

An owner-selected database regression run at `2026-11-09T18:06Z` on base
`27917704` recorded:

- `RoomLocalAccessIssuanceStoreTest`: 18 tests, 4 failures. The failing
  assertions were DBO-001, DBO-002, DBO-003 and DBO-004. Each failed as
  `expected:<[Protected local record unavailable]> but was:<[Local security storage
  outcome uncertain]>`.
- `RoomPersistentThrottleStoreTest`: 32 tests, 1 failure. DBO-005 failed with
  `RoomLocalStorageUncertain: Local security storage outcome uncertain` at the
  `reserve` call.

No passing claim is made for the corrected tests by this packet. The run is
evidence of the predecessor conflict, not a new acceptance result.

## Exact predecessor assertions

### RoomLocalAccessIssuanceStoreTest.kt — duplicate insert

```kotlin
    @Test fun duplicateInsertCannotExtendOrRebindEvenAnIdenticalExistingSession() = runTest {
        withCurrentFixture { f ->
            val before = f.snapshot()
            for (replacement in listOf(f.issuance(), f.issuance(duration = 3000),
                f.issuance(actorId = testId(9740)), f.issuance(generation = 6), f.issuance(issuerContextId = testId(9741)))) {
                assertIssuanceStorageUnavailable { f.protectedStore.transaction { it.insertIssuance(replacement) } }
                assertEquals(before, f.snapshot())
            }
        }
    }
```

### RoomLocalAccessIssuanceStoreTest.kt — caught duplicate

```kotlin
    @Test fun caughtDuplicateInsertPoisonsTheTransactionAndRollsBackAnEarlierDistinctIssuance() = runTest {
        withCurrentFixture { f ->
            val before = f.snapshot(); var caught = false
            assertIssuanceStorageUnavailable {
                f.protectedStore.transaction { tx ->
                    tx.insertIssuance(f.issuance(sessionId = testId(9742)))
                    try { tx.insertIssuance(f.issuance()) } catch (_: IllegalStateException) { caught = true }
                }
            }
            assertTrue(caught); assertEquals(before, f.snapshot())
        }
    }
```

### RoomLocalAccessIssuanceStoreTest.kt — raw `-1` rowid

```kotlin
                if (victimRowid == -1L) {
                    // SQLite's omitted NEW.rowid sentinel is -1. A deliberately raw -1 row is
                    // outside the normal Room insert path: conservative refusal beats deletion.
                    assertIssuanceStorageUnavailable { f.protectedStore.transaction { it.insertIssuance(f.issuance(sessionId = testId(9782))) } }
                    assertEquals(before, f.snapshot())
                } else {
```

### RoomLocalAccessIssuanceStoreTest.kt — foreign key

```kotlin
    @Test fun issuanceForeignKeyRequiresAnExistingBranchAndDoesNotProvisionIt() = runTest {
        withCurrentFixture { f ->
            val otherScope = TEST_SCOPE.copy(branchId = testId(9743)); val before = f.snapshot()
            assertIssuanceStorageUnavailable { f.protectedStore.transaction { it.insertIssuance(f.issuance(scope = otherScope)) } }
            assertEquals(before, f.snapshot())
        }
    }
```

### RoomLocalAccessIssuanceStoreTest.kt — predecessor helper

```kotlin
private suspend fun assertIssuanceStorageUnavailable(block: suspend () -> Any?) {
    val error = assertFailsWith<IllegalStateException> { block() }
    assertEquals("Protected local record unavailable", error.message); assertNull(error.cause)
}
```

This helper remains unchanged for deterministic missing/corrupt/provider refusals.
The revised cases use a separate storage-uncertain helper.

### RoomPersistentThrottleStoreTest.kt — enclosing writer

```kotlin
    @Test fun enclosingWriterTransactionCannotReturnProvisionalThrottleSuccess() = runTest {
        val fixture = LocalSecurityStoreFixture()
        try {
            fixture.seed()
            val attempt = capture(fixture)
            val before = fixture.rawBuckets()
            fixture.database.useWriterConnection { connection ->
                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                    assertEquals(ThrottleDenial.STORE_UNAVAILABLE,
                        assertIs<ThrottleReservation.Denied>(attempt.reserve(fixture.now(1001))).reason)
                }
            }
            assertEquals(before, fixture.rawBuckets())
        } finally { fixture.close() }
    }
```

## Relationship to the retired public factory failure

`StoreRecoveryAdversarialTest.publicFactoryDefaultsNeverAdmitNewWorkOrNegativeExistence`
fails earlier at the intentionally retired `openLocalMasterStore` entry with a
sanitized known `IllegalStateException`. That is a deterministic unsupported public
entry that creates no writer. It is a known refusal, not evidence that an actual
SQL DAO write failure or an enclosing writer transaction is a known no-effect
result. This packet does not edit that test; its default-reason successor remains
a separate root-owned contract.
