# Exact-owner retirement and journal cleanup

The genuine Master and two authenticated Clients exercised the original
physical connection while its TCP adapter was closing. The original protected
callback disclosed no private result after revocation. Cancelling the first
waiter left the close running. A second observer saw the one successful
close. The same-key successor received a fresh scope, the other Client
kept its scope, and both observed the Master update. All three processes
confirmed close.

Both encrypted journal cases passed. A counted physical borrower first had
to release its loan. Cancelling a close waiter kept the original process lease
and file lock intact while the other journal closed. Confirmed release reopened
the same journal and recovered its original bytes. Injected release failure
kept the original lock and the same failure for repeat observers, with one
release attempt.

81 focused JVM checks passed and Desktop compiled. The real TCP fixture uses
Linux software-backed custody and a controlled original-close boundary.
Installed device qualification remains in #61. [Exact-owner cleanup #274](https://github.com/ukkera/kmp-apps/issues/274)

## SDK close failure

The failed-acknowledgement variant reached the same original authenticated
scope and the one real TCP close. After its delegate returned, the transport
decorator threw. On two runs the second observer returned success, and the
second run captured `closure=Closed; failure=none`. The expected SDK outcome
is `Incomplete` with the actual failure. The later sibling and whole-service
failure assertions in this variant remain unqualified. [P2pKit rc13 close contract](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc13/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/RpcPhysicalSession.kt)

In rc13, the secure connection records its closed latch before awaiting pump
and cipher cleanup. A concurrent close can return on that latch without
observing the cleanup result. The source permits this sequence. Runtime ordering
of the competing secure-close callers was unobserved. The remaining failed-close
qualification requires an official SDK that retains and propagates the outcome.
[P2pKit rc13 secure connection](https://github.com/p2pKit/P2pKit/blob/v0.8.0-rc13/library/p2p-core/src/commonMain/kotlin/dev/p2pkit/core/internal/security/noise/NoiseSecureRawConnection.kt)

## Reproduction

From `apps/pos`, use JDK 21 on a Linux host that supports disposable network
namespaces. The mappings preserve the existing #268 process fixture and add
self-authored supporting checks.

```sh
./gradlew :core:database:lanSdkRetirementConfirmedSupporting
./gradlew :core:database:lanSdkRetirementIncompleteSupporting
./gradlew :core:database:jvmTest --tests '*DesktopJournalOwnerCloseSupportingTest'
```

The incomplete variant exposes the observed failure on the pinned rc13 SDK.
Keep the exact outcome predicate when evaluating a corrected release.
