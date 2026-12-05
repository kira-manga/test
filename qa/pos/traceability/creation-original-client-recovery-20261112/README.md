# Retained creation-original client recovery — 12 November 2026

Source **`32183e09`**, parent `5111aa85`, connects the internal encrypted creation
journal to the actual bound administration endpoint's existing protected
`lookupEmployeeCreation`. This is source implementation, **not executed recovery
qualification**. Public employee creation and its native history family remain held.

## Implemented boundary

The internal administration-gateway entry point recovers only the requested ID
from the original creator/device's retained immutable entry. It acquires the actual
current credential lease and uses the gateway's existing session observations,
connection/lease fences and negative-only retirement sink. The protected Master
lookup independently checks current target-bound authority. The actual session
is re-observed after lookup and before journal recording, then again before
return. A terminal session denial follows the existing attachment retirement path;
an ordinary scoped denial leaves the original unresolved.

Applied receipts are checked against the queried original's exact scope, request,
creator, recipient and digest before any journal row is selected. Both Applied
and identity-conflict recording compare the full current canonical original bytes
with the queried original under the shared journal mutex. A delayed result cannot
terminalize a different original that replaced a locally removed PREPARED entry,
even when its request ID was reused. Contradictory terminal states remain refused.

Only an exact journal-confirmed terminal result becomes Known DATA. The existing
durable-write cancellation fence still withholds delivery after cancellation;
written terminal data remains retained. No journal lock spans the protected
lookup or session observation. Local absence remains NoLocalOriginal. Master
NotObserved retains PREPARED/DISPATCHED and any stop request; it grants no safe
absence, redispatch, rollback or cancellation conclusion. NotObserved against an
already terminal local entry is reported unresolved rather than clearing it.
Denied, Busy, Unavailable, uncertainty, miscorrelation and local storage failure
retain the original. No passwords enter this recovery component.

These DATA results authenticate no native key, settle no pending native close and
restore no login. This method remains internal and has no UI/RPC recovery
consumer. It does not add creation dispatch, manufacture a server tombstone,
undo an applied result, forget an original or mint a first-dispatch handoff.

## Verification and evidence

[Exact source revision, Git blobs and SHA-256 values](source-files.json).
[Actual verification state](results.json): **compilation and tests NOT_RUN**.
The shared resource gate remains below its admission floor, with no active build.
No repeated build request was submitted under that unchanged condition. The
[earlier journal attempt](../creation-original-client-journal-20261112/README.md)
timed out before Gradle; its exit code is not attributed to this source. A patch
whitespace check passed; this is not Kotlin compilation or behavioral evidence.
No new test/oracle was authored, no frozen expectation changed, and no independent
review or focused lifecycle/race/cancellation execution is claimed. Existing task
results are not reused as evidence for this source.

## Remaining development

Actual server creation cancellation needs a distinct original-bound native
history profile; ordinary administration tombstones cannot substitute for it.
Public original-owning dispatch, complete creation cold-history closure,
service/RPC/UI composition, native settlement/confirmed close and focused
independent verification remain unfinished. Encrypted v4 compatibility and
lifecycle checks remain unrun. The earlier DR-A09 TCP assertion failure remains
unresolved and unchanged. Missing code and required failed/unrun non-device
checks remain development work, not owner/device acceptance deferrals.

The owner inspection packages retain application tree `a00d8303`; this change is
not included. No Actions, new packages, installations, financial redispatch,
central execution or visibility change occurred. The auxiliary repository stays
PUBLIC by the owner's explicit instruction. The unsplit 30,000-ms native budget,
authority/custody requirements and previously recorded unknown outcomes remain.
No Development Complete, Epic/platform closure or owner acceptance is established.
