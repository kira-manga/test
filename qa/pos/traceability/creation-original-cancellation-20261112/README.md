# Original-bound employee-creation cancellation — 12 November 2026

Source **`e0529db5`**, parent `8e921292`, implements a distinct internal cancellation
writer/profile and retained-client outcome. **Compilation and tests NOT_RUN.**
This is source implementation, not native cancellation or recovery qualification.
Public creation/cancellation dispatch and creation-family cold admission remain held.

## Same-original writer and outcome

`RoomLocalAdministrationService.cancelEmployeeCreationOnOriginal` requires the actual
operational native history owner, the original creator's current interactive
credentials, actual peer binding and target-bound administration authority. Inside
that same owned writer it reads the original auth-event key again. A matching
Applied or Cancelled event wins; a conflicting event remains IdentityConflict.
Those prior outcomes use the zero-write protected observation frame and produce
no fresh tombstone or child. Current target contents never replace the original.

Only absence on that writer allows one `ACCOUNT_CREATION_CANCELLED` auth-event
INSERT at the original request ID, retaining the original creator, recipient,
digest and actual current creator session. That session is neither issued nor
revoked. No target account, policy, configuration, credential, throttle, admission
or session row is inserted/changed. Cancellation and creation therefore contend
on the same immutable event key; the creation preflight/final-writer original read
now recognizes the cancellation outcome and cannot reinterpret it as absence.
No cancellation undoes an Applied creation or represents an unused password as
installed. No password is accepted, hashed or retained by this path.

The protected audit uses its own plaintext event profile. Existing event kinds
and encodings stay on their previous branches. Physical-instruction invalidation
fences only the cancellation request resource; it does not infer a target account
or retire the creator's unrelated instructions. No Room schema change or 6-to-7
migration is added.

## Native preparation and actual settlement

`RuntimeEmployeeCreationCancellationEvidenceV1` contains the complete bounded
canonical original, the actual creator authorization snapshot/observation and
exact one-audit plaintext image commitment. Its separate versioned capsule and
dependencies cannot stand for ordinary administration cancellation or creation.
Decode checks canonical framing, scope/creator association, the access window,
exact INSERT/table/key/revision and exact expected cancellation-event digest.
These checks produce DATA, not proof of historical authority or native custody.

The observation frame rechecks the actual protected operator facts, one-write
count, exact event read-back and currentness before native return, then checks
currentness after the owned loan settles. The runtime frame captures the actual
AEAD plaintext image and checks the native trigger mutation/key/after image,
no prior lineage, exact single change and unchanged command/role/recovery cut.
The typed cancellation cannot mix with other captures. It prepares the existing
native protected-final lane using the original request/digest and retains the
actual prepared intent digest.

A fresh Recorded response requires this same frame's actual OUTER native
COMMITTED disposition, exact original lifetime/allocation, no pending child,
exact prepared next child with unchanged command/role/recovery commitments,
and matching original intent plus protected-final declaration. A callback value,
calculated receipt or copied current row cannot supply that settlement. The owner
keeps its existing unknown-frame exclusion and confirmed-loan-return behavior.
No separate cleanup allowance or native deadline renewal is added.

Cold scanning recognizes the separate canonical profile, verifies its original
intent/dependencies and binds any supplied native protected-final declaration to
that evidence, then explicitly records an unjoined-authorization hold. Complete chronological operator replay, actual
image/lineage/current/count closure and qualification are **not implemented by
this increment**. It is not an accepting cancellation family. The existing
creation-family hold is also retained.

## Retained client DATA

Exact protected lookup now distinguishes Cancelled from Applied/conflict. The
internal client recovery can durably record a matching Cancelled response against
the queried complete original. Both receipt correlation and exact canonical
original comparison happen under the existing journal mutex. A late response
cannot terminalize a replacement entry. Applied, Cancelled and identity-conflict
terminal states cannot overwrite one another.

The additive v4 journal retains the complete original and stop flag with a
separate CANCELLED phase. Existing phases keep their encodings; an older reader
must refuse an unknown phase, never downgrade it. A local stop, NotObserved,
unavailable storage or uncertain response cannot fabricate this phase. Existing
post-durable cancellation fencing still withholds delivery from a cancelled
caller, and no read/reopen reconstructs a first-dispatch handoff. Binary/framing
compatibility and these lifecycle/race properties remain **unexecuted**.

## Evidence and remaining work

[Sixteen source files, exact Git blobs and SHA-256 values](source-files.json).
[Actual verification state](results.json). Patch whitespace checks passed;
**Kotlin compilation, existing suites and focused/new native cases did not run**.
The shared resource gate remains unavailable. No repeated build request or gate
bypass, no old result reuse, new oracle/frozen assertion change, or independent
review claim. The earlier journal's pre-Gradle timeout and the earlier unresolved
DR-A09 TCP retained-byte assertion remain preserved; neither is reclassified.

The new writer and client recovery entry points remain internal without public
service/RPC/UI dispatch. Original-owning public creation/cancellation, complete
creation and cancellation chronological history, client presentation/composition,
STORAGE/PEPPER contracts/providers, Desktop/Apple native original/Master/Client
composition and other Epic scope remain unfinished. Required failed/unrun
non-device checks and missing code are development work, not device-test deferrals.

Existing inspection packages retain application tree `a00d8303`; this source is
not included. No Actions, package rebuild, installation, real financial operation,
central work or repository visibility change. The auxiliary repository remains
PUBLIC as explicitly requested. Authority, signing, custody, original IDs, unknown
outcomes and the unsplit 30,000-ms native budget remain separate requirements.
No Development Complete, Epic/platform completion or owner acceptance is claimed.
