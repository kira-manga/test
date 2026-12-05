# Account throttle across admitted devices — 12 November 2026

Status: **PASS within the supporting scope below**. Clean `164d772f` passed the
corrected TCP method and affected close/reopen method: **2 tests, zero failures,
errors or skips**, `BUILD SUCCESSFUL in 1m 55s`. Eight other unchanged methods
passed in the preceding run. Latest outcomes cover **10 distinct passing methods
across two source runs**, not one ten-method green run. The first failure remains
retained. [Exact source, methods, result/report hashes and observations](results.json).

## Frozen expectations and actual execution

This is executor wiring for unchanged [REMP-R04](../../designs/remote-employee-authentication/cases.md)
and its [fixtures](../../designs/remote-employee-authentication/fixtures.json).
The [pre-execution binding](preexecution-binding.json) preserves their hashes,
auth-v1 inputs, the existing lifecycle freeze and selected executor sources.
No new independent design or review is claimed. Production sources, independent
expectations and all existing captured-attempt tests remain unchanged.

The existing test-only executor uses the actual grouped Room authentication
service, real JVM password verifier, production v1 authentication codecs and
P2pKit `0.8.0-rc12` strict `OrganizationLan` TCP in separate disposable JVM network
namespaces. Account A is provisioned for both admitted devices; SDK peers A and B
are distinct. Native-admission-to-SDK mapping, provisioning, ephemeral JCA keys
and monotonic time remain **synthetic**, with no production native ingress or
registry capability manufactured.

At each of the five nonzero frozen delays, it now invokes LOGIN for the same
account with its **valid password through device B**, at the same controlled
instant one millisecond before eligibility. The checks require:

- The exact public `THROTTLED` refusal, no new expensive verifier invocation,
  no session issuance and no active captured attempt.
- Fresh protected Room observations retaining the account failure count and its
  one-millisecond remaining hold. Device A's retained failed-attempt protection
  also remains intact; device B's provisioned bucket keeps its prior failures
  and delay, with no active attempt. Storage revisions may advance on a denied
  observation; unchanged revisions are not an oracle.
- Unchanged unrelated B/M protected account facts and device admissions, retained
  historical audit, and the existing business-table preservation checks.
- Exactly five switched observations before the final valid device-A match. The
  existing six failure delays, equality eligibility and valid-match reset checks
  remain in place. Confirmed grouped-service close follows the actual TCP slice.

The passing TCP fixture retains five distinct switched protected snapshots and
one `REAL_GROUPED_SERVICE_CLOSED` record. `results.json` records observation and
database hashes. Raw logs, databases, keys and operational paths remain local;
ephemeral JCA keys mean retained ciphertext is not a reusable native-restart fixture.

Seven **unchanged** `RoomPersistentThrottleStoreTest` methods also passed in the
first run. They cover distinct equal-scalar/foreign captures, concurrent reserve,
credential-change recapture, same-context reserve reentry, reused IDs with newer
or identical times, and another database. They preserve exact bucket/dependency
assertions and use the genuine captured verifier lifecycle. These are bounded
storage regressions supporting existing [LTL-13/14](../../freezes/local-throttle-lifecycle-v1/cases.md)
observables; they do not execute session/approval/audit issuance or qualify those
whole cases. The other REMP-R10 close/reopen method also passed unchanged.

## Actual first failure and correction

At clean `d21b1355`, **10 methods ran: 9 passed, one failed**, with zero errors or
skips; `BUILD FAILED in 2m 4s`. The new TCP/device-switch method, seven captured-
attempt methods and clock-rollback/new-boot reopen method passed. The existing
retained-delay/relogin reopen method failed because the executor put its new
five-switch count assertion into the shared `matched` helper: that reopen scenario
correctly performs no device switching, so its actual count was zero.

The correction moves that **same five-observation assertion** into an explicit
`switching-complete` command called by the TCP scenario. Shared match assertions,
production and frozen expectations remain unchanged. Only the two affected
methods were rerun at `164d772f`; both passed. No production defect or expectation
change was established. [Failure and before/after source binding](executor-correction-binding.json).

## Reproduction

Use JDK 21 and the configured POS toolchain. The TCP executor additionally needs
Linux network namespaces/veth permissions and explicit
`POS_DISPOSABLE_TCP_NAMESPACE=true`; absent that opt-in it skips. Run from
`apps/pos` through the normal shared build gate. Exact private machine settings
are retained locally, not published.

First selection (at `d21b1355`, failed as above):

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest.rempR04_frozenPasswordDelayScheduleOverTcpAndRoom' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationReopenFrozenSlicesTest' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.foreignEqualScalarCaptureCannotConsumePermitOrMutateAuthenticPair' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.concurrentCapturesSerializeExactlyOneReservationWithoutEqualizingBuckets' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.recapturingAfterCredentialChangeCannotAdoptAnOldStillMatchingPermit' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.oneCapturedContextPublishesAtMostOnePermitUnderConcurrentReserveReentry' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.oldUncompletedPermitCannotClearReusedSameIdWithNewerStartWhileCurrentPermitWorks' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.retiredCompletionCannotClearReusedIdEvenAtIdenticalMonotonicTick' \
  --tests 'com.ukkera.pos.database.RoomPersistentThrottleStoreTest.identicalIdsInAnotherDatabaseCannotAdoptAnIssuedPermit' \
  --console=plain
```

Corrected affected selection (at `164d772f`, both passed):

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest.rempR04_frozenPasswordDelayScheduleOverTcpAndRoom' \
  --tests 'com.ukkera.pos.database.RoomAuthenticationReopenFrozenSlicesTest.rempR10_retainedDelayAuditAndOldBearersAcrossServiceReopen' \
  --console=plain
```

## Remaining scope

This does not close full REMP-R03/R04/R10, native authentication ingress/registry,
original Host/Client ownership, client credential-journal adoption, populated
business/custody preservation, storage/commit ambiguity, verifier-unavailability
variants, OS process reboot/crash, native keys/clocks, installed platform behavior
or owner acceptance. The selected captured-attempt storage checks do not prove
end-to-end duplicate issuance prevention. The full throttle test class and all
34 lifecycle cases are not claimed passing.

Desktop/Apple original/history/runtime and STORAGE/PEPPER providers, financial
capacity and remaining employee/permission workflows remain implementation work.
#13/#49/#50/#59 and Epic #3 remain OPEN; central remains held. Original unknown
financial/native outcomes and the unsplit 30,000-ms budget are preserved. The
auxiliary repository remains PUBLIC; no Actions, device runs or new subagents
were used for this increment.
