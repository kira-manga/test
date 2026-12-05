# Explicit setup delivery and go-live

The shared implementation keeps native installation, operational startup,
protected read, delivery acknowledgement and go-live as distinct actions.
The Master derives the actor, installation and current permission inside its
writer. The saved result, acknowledgement and go-live fact have separate
originals and audit identities.

A fresh software-backed native Master enrolled a read-only employee and
activated the responsible owner's exact setup policy through signed named-head
approval. Ordinary startup and read left both facts absent. The read-only
employee could read the original and could perform neither write. Go-live
deferred until the actual configuration, explicit no-import and zero-opening
checkpoints settled on the empty branch.

The responsible owner then went live before acknowledging delivery. A later
delivery acknowledgement preserved the original go-live and saved installation.
Each action retained its original actor, policy revision, timestamp and result.
Same-ID retries and a fresh lookup after confirmed close and cold reopen returned
both original results. Changed content conflicted, fresh duplicate identities
deferred, and the current read-only employee could not recover the owner's
operations through execute. The post-close census found one result, journal,
audit and outbox record per successful action and zero for the refused IDs.

Passed 32 catalog checkpoint checks, nine gateway checks, six result grammar
checks and the actual native scenario. Earlier attempts are preserved. The test
uses the shipped policy activation path because the frozen installation format
excludes the branch-activity grant. No production policy or format changed.

Run the supporting native case from `apps/pos` with `./gradlew
:core:database:jvmTest --tests '*SetupDeliveryGoLiveNativeSupportingTest'`.
The fixture retains settled replies for byte comparison. Transport reply loss,
whole independent SAS execution, installed UI and the unresolved native
delivery-envelope questions retain their own verification scope. [Shared issue #226](https://github.com/ukkera/kmp-apps/issues/226)
· [Supporting mapping v1.0.2](../../../qa/pos/setup-delivery-go-live-supporting-v1.0.2.json)
