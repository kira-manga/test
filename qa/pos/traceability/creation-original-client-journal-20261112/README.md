# Creation-original encrypted client journal — 12 November 2026

**Internal source implemented; compilation and tests NOT_RUN.** Current source
`8997bd85` adds a post-write cancellation fence to the initial journal sources. The verification
request at clean `7861f0bc` timed out at the shared resource gate before Gradle
started. Public employee creation remains unavailable. No public service, RPC or
UI dispatch is enabled, and the native creation-family history hold is unchanged.

## Original ownership and restart behavior

`LocalEmployeeCreationOriginalJournal` uses the existing actual encrypted client
credential-journal custody and its shared request mutex. It retains the complete
immutable `LocalDelegatedEmployeeCreationV1`, original creator, branch and device.
It accepts no password, credential hash, key, approval or native capability. One
retained original per creator and unique request IDs are checked. Request IDs are
also disjoint from retained enrollment and ordinary administration originals;
those two preparation paths now check the creation namespace before writing.
Another session can recover the same creator's local entry; the entry never
restores an interactive session, current authority or a native owner.

A prepared original is persisted before the first-dispatch transition. Only a
DURABLE PREPARED-to-DISPATCHED replacement returns the component's memory-only
FirstDispatch result. Reads, retries and reopen return retained DATA; they cannot
recreate that result. Cancellation during/after the write may leave DISPATCHED
without a delivered handoff. A post-DURABLE cancellation check withholds the
handoff from a cancelled caller while preserving the written phase. It stays lookup-only; no absence or timeout implies
rollback or permission to use a replacement original. The handoff itself grants no
Master authorization: a future consumer still needs genuine current native,
session, employee, policy and target checks.

Stopping a still-PREPARED entry removes it locally under the same journal mutex.
This is explicitly RemovedPrepared, never a Master cancellation tombstone. Once
DISPATCHED, a stop request persists stopRequested and retains the entire original
for lookup/server cancellation. It cannot undo a committed result or discard an
unresolved entry. A terminal APPLIED entry preserves its exact receipt even when
stop was requested. IDENTITY_CONFLICT is retained distinctly. Explicit terminal
acknowledgment can forget only those terminal states; unresolved work stays.

Recording Applied requires an exact scope/request/original-creator/recipient/digest
receipt. A protected prior result can be recorded from PREPARED before any first
dispatch; this is lookup data, not an assertion that a newly supplied password was
installed. Contradictory terminal observations do not overwrite the retained
result. These correlation checks authenticate no public DATA: the future service
consumer must first validate its actual currently authorized protected response.
Journal absence is NotRetained and grants no Master absence or redispatch permit.

## Additive encrypted framing

The credential journal selects profile v4 only when creation entries are added,
and preserves v4 after they are removed. Existing v1-v3 defaults and their field
layout remain in source. V4 keeps v3's explicit Master/remote attachment tags,
then appends the bounded creation-entry table. Android uses explicit ACC4 framing;
JVM uses version integer 4. Unknown versions/tails and noncanonical encodings
refuse. No downgrade, truncation or silent entry eviction is added.

Each shared entry has version-one canonical metadata (owner, phase and stop flag)
and the exact original binary bytes, both length-delimited. The original is not
expanded into a JSON byte array. Decode checks lengths before allocation, the
original's own bounds, owner/scope/creator association, valid phases and canonical
re-encoding. Temporary encoding/decoding byte arrays are wiped. The existing
4-MiB total credential-journal cap and native AEAD/file/force/rename/custody gates
remain; 64 is a count ceiling, not reserved byte capacity. No-capacity/uncertain
writes never produce FirstDispatch. A failed write remains unresolved.

[Seven source files, Git blobs and SHA-256 hashes](source-files.json).
[Static comparison of both old encoder bodies](legacy-encoder-source-comparison.json)
confirms that removing only the v4-only additions restores each predecessor
encoder source. This is source inspection, **not executed historical binary-golden,
round-trip, v4 framing or upgrade qualification**. Native identity/custody, rollback
protection and admitted storage ownership remain their separate requirements.
JVM POSIX custody does not qualify Windows storage; iOS native journal composition
is not supplied by this shared component.

## Actual verification

The following unchanged checks were requested at clean **`7861f0bc`**:

```text
./gradlew :adapters:app-gateway:jvmTest \
  :adapters:app-gateway:compileAndroidMain \
  :adapters:app-gateway:compileKotlinIosArm64 \
  :adapters:app-gateway:compileKotlinIosSimulatorArm64
```

The later post-write cancellation fence at `8997bd85` has no execution
result either; the shared disk gate remains below its floor. No identical
request was retried without a changed admission condition.

The shared gate timed out below its disk free-space floor, exit **75**, before
starting Gradle. **No compile or test executed**, and no older XML is attributed
to this revision. [Requested tasks and actual outcome](results.json). No test,
frozen expectation or assertion was changed. Focused independent creation-journal
cases and execution remain absent; independent review is not claimed. This source
is not a verified or enabled production creation lane.

The [earlier coordinator run](../creation-original-coordinator-20261112/README.md)
at `979fa62a` retains its 2,303 passes, one unresolved DR-A09 TCP failure and 24
platform skips; its unreached gateway check remains NOT_RUN. No failing assertion
was retried or changed here.

## Remaining integration

Public original-owning service dispatch, server cancellation/tombstone native
history, complete creation cold-history closure, client RPC/journal/UI composition,
and direct restart/cancellation/custody/native-settlement qualification remain
unfinished. The journal's stop request does not supply a server tombstone. Missing
code and failed/unexecuted required non-device checks remain development work;
no Epic, platform, Development Complete or owner acceptance claim is made.

The current owner inspection downloads retain application tree `a00d8303`; this
journal is not included. No package rebuild, installation, Actions dispatch,
visibility change, financial redispatch or deployment occurred. The auxiliary
repository stays PUBLIC by the owner's later instruction; central remains held.
Prior financial/renewal unknowns, native custody and the unsplit 30,000-ms native
budget remain unchanged.
