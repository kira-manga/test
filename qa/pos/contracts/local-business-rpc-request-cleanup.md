# Local business RPC request ownership and completed cleanup

Behavior contract for the existing #49/#50 Read, Execute and Lookup request
owners. All three `pos.business.*` procedures remain version 1 with unchanged
fields, limits, original identities and `NeverReinvoke` behavior. This contract
does not enable additional business capabilities or qualify native/RPC behavior.

## Bearer ownership

A request owns a copy of its caller's access bearer. A synchronous borrowed copy
remains intact until its borrow returns, including when retirement is requested
during the borrow. The borrowed copy is cleared before that borrow finishes.
Retirement immediately denies new borrows and callback claims. Owned bearer
cleanup completes only after all accepted borrows have returned and both the
borrowed copies and the request's retained bearer have been cleared.

The existing version-1 `isDestroyed` indicator retains its terminal/no-further-use
meaning. It is not proof that an already accepted borrow or buffer clearing has
finished. `isCleanupComplete` and successful `awaitCleanup()` specifically mean
completed owned-buffer cleanup. Waiting is cancellable; cancellation of a waiter
must not cancel the owner's cleanup. Repeated retirement and completed waits are
safe. Caller credentials and independently captured requests remain unaffected.

## Exact callback ownership

At most one callback claims a decoded request. Expiry can retire an unclaimed
request, but cannot take a successfully claimed request from its owner. A callback
that fails to claim must refuse without destroying another callback's request.
Every successful claimant must finish its exact request cleanup, including when
admission is denied, capacity is unavailable, work throws or its caller is
cancelled. No later claim, borrowed use or private disclosure becomes permitted
because of cleanup or another request with the same coordinates.

## Retained decoder and shutdown

The decoder retains requests until completed cleanup, not merely until terminal
invalidation. Its existing capacity is **256 retained decoded requests** across the
three business procedures; terminal-but-incomplete requests still occupy capacity.
Ordinary reaping may retire only unclaimed requests aged **at least 30 seconds**.
Completed cleanup may release retention sooner; age alone cannot release an
incomplete claimed/borrowed request. Capacity remains fail-closed. Retirement denies
new retained inputs before shutdown waits. Final shutdown keeps an exact retained
census, requests unclaimed cleanup, and awaits every exact request's completed
cleanup before reporting successful release. It must not force-clear an active
claimed/borrowed input or lose a concurrently admitted input. Incomplete or failed
cleanup remains retained and cannot be reported as successfully drained.

Accepted callback accounting includes its noncancellable owned cleanup; a drain
cannot finish before that cleanup. Refused successful claims still own their
cleanup. Current Master authorization, exact SDK scope revocation, protected
business commit/disclosure fences and durable original-result recovery remain
unchanged. Cleanup is not rollback, new authority, or permission to retry a write.

## Verification boundaries

Independently specified supporting tests cover the three request types, copy and
borrow behavior, claim/refusal ownership, disposal ordering, cancellation, retained
capacity and exact-census shutdown. Concurrent callback/custody checks must use
observable barriers, not timing guesses. Required genuine admitted RPC, native
authority, persistence and restart checks remain with #49/#50/#59. Deferred
installed-device runs remain #63 and owner acceptance remains #61. Unexecuted or
controlled checks do not establish genuine end-to-end security qualification.
