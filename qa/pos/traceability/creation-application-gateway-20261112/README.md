# Exact-original employee creation application gateway — 12 November 2026

**Source: `886532385aa5d890943f37a14ee27b5e61bc4a0a`.** Nine commonMain files changed;
[exact source binding](source-files.json) and [verification state](results.json).
**Compilation, tests, independent review and native execution: NOT RUN.**

## Implemented source boundary

The administration application port now exposes a separate employee-creation port.
An actual `LocalEndpointAdministrationGateway` installs the adapter; other providers
inherit an explicitly unavailable implementation. There is no default accepting
creation/history service and no employee-creation screen or remote RPC wiring in
this increment.

The adapter maps actual internal coordinator/journal results for retained-original
read, preparation, first submission, protected lookup, local stop, explicit server
cancellation and terminal acknowledgement. The local pending read uses the existing
request mutex and current protected session/account-area checks; it makes no server
absence or dispatch claim. Terminal projections validate exact receipt association.
No password enters the projection or journal. Submission clears the supplied
transient password in `finally`, including cancellation before the coordinator takes
its mutex; the underlying coordinator retains its separately owned copy/cleanup.

Distinct Inserted, Existing and NeedsRecovery results are preserved. Existing Applied
does not claim that this invocation installed its password. A dispatched refusal
remains unresolved work; protected NotObserved and local NoLocalOriginal do not
license redispatch, rollback, replacement identity or server cancellation. Stop is
separate from protected server cancellation. Terminal acknowledgement removes only
the exact local record and leaves the Master's original intact.

Protected recovery now accepts the complete immutable original, checks creator and
scope, then compares canonical bytes with the retained journal entry before selecting
its server lookup. A delayed caller cannot select a replacement by request ID alone.
The existing protected session checks before/after suspended work, exact terminal
journal recording, durable first-dispatch handoff and native settlement rules remain.
Presentations still need their own private-state/session-retirement integration.

## Verification and remaining development

`git show --check --oneline 886532385aa5d890943f37a14ee27b5e61bc4a0a` passed for patch whitespace
only. Repository call-site inspection found only the new adapter calling the changed
internal recovery signature. Neither observation is compilation or behavioral evidence.
Shared resource admission remains unavailable; no new request or Gradle process was
started. No prior passing result or independent review is attributed to this source.
No tests or frozen expectations changed.

Required compilation/regression, independent focused cases/review, public creation
form and recovery presentation, remote RPC composition, journal v4 lifecycle/
compatibility, and complete native cold-reopen/admission qualification remain
unfinished. The prior required genuine-TCP retained-payload assertion failure remains
unresolved without changed expectations or retry.

[Native service/cold candidate predecessor](../creation-native-service-closure-20261112/README.md)
retains its own source and NOT_RUN limits. Persisted/wire layouts, native signing/
custody, immutable originals, unknown outcomes and the unsplit 30,000-ms native
budget are unchanged by this delta. Existing [owner packages](../owner-test-packages-20261112/README.md)
remain at application source `a00d8303` and exclude these changes. The auxiliary
repository remains PUBLIC. No new Actions, package, installed/native/financial or
central execution occurred. Epic/platform development and owner acceptance remain
incomplete.
