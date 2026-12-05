# Creation-original endpoint and retained replay — 12 November 2026

Source **`3f541913`**, parent `96a9cc71`, connects the existing protected
creation-original lookup to the actual operational Master endpoint queue and keeps
a successfully joined creation reducer for the full cold traversal. **Compilation
and tests NOT_RUN.** No public creation/cancellation dispatch or accepting creation
history family is enabled.

## Protected lookup through the retained endpoint

`LocalMasterEndpoint` previously inherited `LocalAdministrationService`'s default
`Unavailable` for `lookupEmployeeCreation`, despite having the corresponding Room
service implementation and an internal client-recovery caller. The new explicit
override copies the caller's credentials into an `EmployeeCreationLookupWork` and
uses the same bounded operational `submit` queue as existing administration reads.
The immutable complete original is passed unchanged; no request or target is
reconstructed from current account state.

The existing submission boundary requires active operational ingress. Missing
providers return Unavailable and queue saturation returns Busy. The actual Room
service authenticates the current creator/peer, requires matching scope and original
operator, and performs the original's exact target-bound administration read.
Applied, Cancelled, IdentityConflict and NotObserved retain their separate meanings.
The Work clears only its copied bearer on refusal or actual cleanup; it uses the
existing watchdog, caller-abandonment and storage-uncertainty retirement behavior.
A lookup returns DATA; it cannot create an account, cancel work, settle a pending
native child or recreate a first-dispatch handoff. The [internal journal recovery
caller](../creation-original-client-recovery-20261112/README.md) still has no public
recovery UI/RPC consumer.

## Completed creation reducer and explicit hold

After `creationSeed` proved the exact completed creator/native-final/initial-image
join, the scanner previously called `holdUnjoinedAuthorization` unconditionally.
That helper cleared the founding replay and abandoned all employee reducers,
including the newly completed creation origin. The successful branch now preserves
those reducers for the existing complete independent lineage/plaintext/current/
session/tip and mutation-count traversals. A failed join still invokes the original
abandon helper. Both branches retain
`NON_INSTALLATION_CAPTURED_AUTHORIZATION_FACTS_UNJOINED`.

This does not relax the private completed-origin construction, chronological actor
registration, exact seed comparison, current census or closure equations. It does
not remove a hold, expose a writer capability or admit creation. Public
original-owning dispatch/recovery composition and required qualification remain
unfinished. The separate [cancellation replay](../creation-cancellation-replay-20261112/README.md)
continues to retain its own explicit hold.

## Verification and remaining scope

- `git show --check --oneline 3f541913ec690116100628cb1cfede2c4b47f009` passed for patch whitespace.
- All Kotlin compilation and tests are **NOT_RUN**: shared resource admission
  remains unavailable. No repeat build request or bypass, old-result reuse, frozen
  test/input/oracle change, independent review or focused-case execution is claimed.
- The prior DR-A09 genuine-TCP retained-payload assertion failure remains unresolved.
  No rerun for a passing variant occurred. Native recovery/restart and journal v4
  compatibility remain unqualified.
- Public original-owning creation/cancellation dispatch, recovery UI/RPC and full
  creation-family closure/qualification remain development work. Actual native
  ownership, signing/custody and the unsplit 30,000-ms budget remain required.

[Exact source hashes](source-files.json) and [verification state](results.json)
bind this record. [Owner inspection downloads](../owner-test-packages-20261112/README.md)
still use application tree `a00d8303` and exclude this source. Desktop trusted
setup/Master/Client and Android employee creation remain unavailable. The auxiliary
repository stays PUBLIC; no new Actions, packaging, installed execution, central
work or financial redispatch occurred. Epic/platform/owner acceptance is incomplete.
