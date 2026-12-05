# Shared Master database startup and close

The production startup sequence requires exact native admission and a complete
history read before it acquires the single original Room driver. It forces the
schema before making an operational service available. The reviewed code keeps
the receipt index and process lease under the same owner until terminal cleanup.

Five supporting tests use the actual Room driver, protected original history
and local receipt index on a Linux software-backed installation fixture.

- A second acquisition refuses while the original is open and while its native
  receipt-index descriptor close is pending. Confirmed close removes the index,
  and a fresh owner reads the same original admission census.
- Failed builder construction and cancellation after schema open discard the
  candidate before publication. Cleanup releases its index and a fresh open
  uses the same original.
- A damaged original and an unknown schema version remain held. Startup acquires
  zero Room drivers and preserves the files byte for byte.

A standalone JVM also loses the close acknowledgement after the actual test
descriptor closes and models an unavailable process exclusion signal. Both
close callers see unresolved, the endpoint is unavailable, the index stays
retained, and competing acquisition refuses. Only one physical close is issued.
This fixture leaves the lease held for the rest of its JVM.

All 28 selected JUnit checks and the standalone close-failure case passed.
The first fixture build lacked a test extension import. The first runtime
attempt to inject SQL corruption was refused by the existing immutability guard
before startup. Both attempts are preserved. The later mapping uses a separate
synthetic storage fault. Product code, schemas and original frozen designs are
unchanged. Installed OS custody and real process exclusion remain separate.

From `apps/pos`, run `./gradlew :core:database:jvmTest --tests
'*OwnedRoomStartupNativeSupportingTest'` and `./gradlew
:core:database:ownedRoomCloseFailureSupporting`. [Issue #233](https://github.com/ukkera/kmp-apps/issues/233)
· [Supporting mapping v1.0.2](../../../qa/pos/owned-room-startup-supporting-v1.0.2.json)
