# Predecessor evidence — prior deadline oracle and exact source snippets

Captured after the v1 freeze commit and before any harness assertion edit. These
snippets are the exact pre-correction source. They are retained, not deleted or
rewritten. File blob hashes are from the working tree at capture time.

| File | Blob hash | Prior oracle |
| --- | --- | --- |
| `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/CheckoutAdmissionDeadlineIntegrationTest.kt` | `1090137f2860fdd586f526ccfe3393b0416df102` | `DeferredReason.STORAGE_UNCERTAIN` |
| `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/CheckoutAtomicityIntegrationTest.kt` | `ffbfadad3396caa2a047097d39d705a52e2f7f1c` | `DeferredReason.STORAGE_UNCERTAIN` |
| `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/RoomCurrentLocalAuthorizationAtomicityTest.kt` | `3c1956c10bd1e4e55be02d237e45a31770734ab6` | `DeferredReason.STORAGE_UNCERTAIN` |
| `apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/StoreRecoveryAdversarialTest.kt` | `6590f691a3a1f431333780d16d40a4c9506951b0` | `DeferredReason.STORAGE_UNCERTAIN` |

The prior expectation was that a proven deadline rollback returns
`STORAGE_UNCERTAIN`. v1 corrected the core reason to `PRECONDITION_EXPIRED`; v2
clarifies that the deferred reply is not a durable rejection for retry/restart.

## CheckoutAdmissionDeadlineIntegrationTest.kt (lines 117–123)

```kotlin
            } else {
                checkoutDeferred(reply, DeferredReason.STORAGE_UNCERTAIN)
                // Exact cells in ALL seven tables, including branch head, original result, audit and
                // upload, must roll back. Neither an intent nor a planner's Held effect may survive.
                assertEquals(before, j.fixture.databaseState(), label)
                j.fixture.withView { assertNull(it.retainedCommand(request.operationId), label) }
                assertAdmissionAbsent(j, target, body, request, inventoryBefore, cashBefore, label)
```

## CheckoutAtomicityIntegrationTest.kt (lines 309–316)

```kotlin
        } else {
            checkoutDeferred(reply, DeferredReason.STORAGE_UNCERTAIN)
            assertEquals(before, j.fixture.databaseState())
            j.reopen()
            assertEquals(before, j.fixture.databaseState())
            // Same absent operation is freshly planned at the original expired lease; it must hold.
            assertIs<CheckoutResult.Held>(CheckoutFixtureCodec.decodeResult(request.command, j.execute(request).result))
            assertFinalShape(j.retained(request), false)
            assertEquals(checkoutMoney(600), j.cash().expectedCash)
        }
```

## RoomCurrentLocalAuthorizationAtomicityTest.kt (lines 161–164)

```kotlin
            val reply = assertIs<MutationReply.Deferred>(kernel.execute(localAuthorizationPrincipal(),
                f.request(input = CounterInput(deadline = deadline))))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, reply.reason)
            assertTrue(finalReadReached); assertEquals(before, f.snapshot())
```

The adjacent `exerciseProtectedCommitFailure` assertion at line 204 is an actual
pre/post-commit driver failure, not a deadline rollback, and remains
`STORAGE_UNCERTAIN`.

## StoreRecoveryAdversarialTest.kt (lines 396–407)

```kotlin
            val unknown = assertIs<MutationReply.Deferred>(slowCommit.execute(principal, request))
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, unknown.reason)
            f.assertNoCommandRows()
            f.assertCounterAbsent(testId(601))
            assertIs<LookupReply.AbsentAtCurrentWriter>(f.store().lookup(principal, f.identity(request)))

            // The same ID may now record its conclusive expired-precondition rejection;
            // the failed transaction itself did not persist either success or rejection.
            val rejected = assertIs<MutationReply.Recorded>(f.store().execute(principal, request))
            assertFalse(rejected.committed)
            assertEquals("precondition.expired", rejected.code)
```

## Historical failure evidence

No prior failed execution result was supplied to this designer and none was generated:
no builds or test runs were authorized. Historical failure/pass status therefore
remains unverified. If supplied later, the exact evidence must be appended verbatim
here without changing the frozen cases.
