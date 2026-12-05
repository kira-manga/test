# Retained employee-creation recovery presentation — 12 November 2026

**Source: `8136848544b796e2e00050554f363588cb54bd07`.** Five commonMain source files;
[exact blobs and hashes](source-files.json), [verification state](results.json).
**Compilation, tests, independent review and native execution: NOT RUN.**

## Connected production presentation

The Branch Employees screen now includes a recovery panel when the actual
administration gateway exposes the separate employee-creation port. Existing
providers inherit an unavailable port and do not display this panel. The panel
reads the current creator's retained local request, shows its exact request/creator/
recipient/content identity and historical phase, and supports protected lookup,
local stop, explicit protected cancellation and terminal local acknowledgement.
No employee password is requested, persisted or redispatched by this recovery UI.

Work shares the existing administration controller, request serialization,
navigation guard, activation fence and session monitor. There is no second guard
owner that could replace the administration entry's critical-operation guard.
Late replies are checked against the same attachment/activation/navigation ticket.
Denial hides private creation projections; session termination invokes the existing
root retirement. Attachment replacement retains the immutable original and any
explicit acknowledgement obligation, but drops the private projection until the
new attachment re-observes it under current access.

A local read cannot silently replace an unresolved original. Canonical bytes are
compared before adopting a selected retained/result projection, and the pending
projection's creator/company/branch must match the current presentation owner.
A protected NotObserved or missing local row retains negative recovery custody;
neither is a rollback, cancellation or redispatch conclusion. Cancellation requires
a displayed DISPATCHED record with an actual durable stop request. Previously
Applied results remain unchanged at the protected boundary.

Explicit acknowledgement retires only a terminal local record. If that response
is lost, a later current local read may retire the presentation selection only
when it observes no local record and the controller retains both the explicit ACK
attempt and the preceding terminal selection. No uncertain nonterminal original
is released by that rule. An uncertain local removal of prepared work remains
unresolved without a conclusive response; no server absence is inferred.

The application DATA constructors now enforce the expected phase for fresh
Inserted, Existing, NeedsRecovery and recovered Known outcomes. These checks do
not grant native/employee authority. English/Arabic messages and wrapping actions
are in source; no rendering or accessibility pass is claimed.

## Verification and remaining work

`git show --check --oneline 8136848544b796e2e00050554f363588cb54bd07` passed for patch whitespace
only. Call-site/source inspection is implementer inspection, not an independent
review or execution result. Shared build admission remains below its disk floor;
no new request or Gradle process was started. No old passing test result is applied
to this source, and no tests/frozen expectations were changed.

The complete new-original form still needs a protected definition-capture path:
the current application port accepts a complete immutable original, whose real
policy/configuration encodings and retained admission snapshot must be assembled
correctly. The UI must not invent those protected facts. Password-bearing first
submission presentation and remote creation RPC are also unfinished. Required
compilation/regression, independent focused lifecycle/recovery qualification,
journal-v4 compatibility and native cold-reopen/admission qualification remain
open. The prior required genuine-TCP retained-payload assertion failure remains
unresolved without a rerun or changed expectation.

[Application-gateway predecessor](../creation-application-gateway-20261112/README.md)
retains its exact source and limits. Persisted/wire layouts, signing/custody,
immutable originals, unknown outcomes and the unsplit 30,000-ms native budget are
unchanged. Current [owner packages](../owner-test-packages-20261112/README.md)
remain at `a00d8303` and exclude this work. The auxiliary repository remains PUBLIC.
No new Actions, package, installed/native/financial or central run occurred. Epic,
platform development and owner acceptance remain incomplete.
