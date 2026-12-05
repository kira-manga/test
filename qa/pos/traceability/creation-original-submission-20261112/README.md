# Creation-original submission and cancellation boundary — 12 November 2026

Source **`0eab5b16`**, parent `8604edd4`, adds the shared service contract,
queued Master forwarding and internal client-journal consumer for original-owned
employee creation and cancellation. **Compilation/tests NOT_RUN.** The actual Room
coordinator remains internal, its public service inherits unavailable defaults,
and the creation history family remains held. No public UI/RPC consumer or usable
production creation/cancellation flow is enabled by this increment.

## Shared service and work ownership

`LocalAdministrationService.executeEmployeeCreation` and `cancelEmployeeCreation`
accept the complete immutable original and default to Unavailable. The result types
separate fresh Inserted/Recorded from an Existing terminal original. Existing Applied
does not claim that a password supplied by this invocation was installed. A prior
Applied result can win cancellation and is preserved. Results are DATA, not native
settlement capabilities or employee/session/history authority.

`LocalMasterEndpoint` forwards both methods through its existing operational queue,
service health checks, bounded workers, watchdog and uncertainty retirement. Submission
validates the credential-presence flag and password length before copying credentials
and the password. The queued work owns and clears these copies on normal completion
or rejection; loss of the caller's wait does not cancel an accepted work item. A missing
provider remains Unavailable and queue saturation remains Busy. No additional native
budget or independent cleanup allowance is introduced.

## Durable first dispatch and exact terminal result association

The internal `submitEmployeeCreationOriginal` checks the attached original creator,
scope and current account-management area grant. It re-observes the actual session,
generation and policy before its durable first-dispatch claim, after the claim and
after the protected service reply. Only the memory-only FirstDispatch result of that
invocation's durable PREPARED-to-DISPATCHED transition can reach the submission call.
Reopening/repeating an already DISPATCHED original returns NeedsRecovery; it does not
rearm the row or dispatch the password again. A local terminal result is Existing.

The gateway owns a detached memory-only password and wipes it in finally. Passwords,
hashes and native authority never enter the journal. Fresh Inserted is delivered only
after the exact receipt is durably associated with the original in the encrypted
journal. Existing outcomes record their exact terminal association separately. Unknown
returns, session loss, cancellation and input refusal after dispatch preserve the
original. Refusal is not a durable cancellation or a safe replacement identity.

The internal `cancelDispatchedEmployeeCreationOriginal` verifies complete canonical
original equality and requires DISPATCHED before contacting the server. It durably
records the local stop request first. PREPARED work remains a local stop/remove
operation; a client wait cancellation is not a server tombstone. Recorded cancellation
and Existing Applied/Cancelled/conflict are associated with the exact retained original.
Unknown outcomes retain the stop flag and original; no password or redispatch occurs.

## Verification, source binding and remaining development

`git show --check --oneline 0eab5b163dac5ec3093d260377fb710e9926d776` passed for patch
whitespace only. The source delta is five commonMain files. [Exact source blobs and
hashes](source-files.json) and [verification state](results.json) bind this record.
Shared resource admission remains unavailable; no Gradle process or repeat build
request was started. No earlier passing run, independent review or focused-case
qualification is attributed to this source. No test/frozen expectation changed.
The previous genuine-TCP retained-payload assertion failure remains unresolved.

Required compilation/regression, independent focused submission/cancellation cases,
journal v4 lifecycle/compatibility, complete cold creation/cancellation-family closure,
actual native coordinator exposure and public original-owning recovery UI/RPC remain
development work. These are not deferred owner/device-only obligations.

[Previous preparation/local control](../creation-original-control-20261112/README.md)
and [queued lookup/replay](../creation-original-endpoint-20261112/README.md) retain
their own bindings. Persisted/wire layouts, native signing/custody, immutable originals,
unknown outcomes and the unsplit 30,000-ms budget are unchanged by this delta.
Existing [owner packages](../owner-test-packages-20261112/README.md) stay at application
source `a00d8303` and exclude these changes. The auxiliary repository stays PUBLIC.
No new Actions, package/native/installed/financial/central execution occurred. Epic,
platform development and owner acceptance remain incomplete.
