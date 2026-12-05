# Session-wide retirement after child cleanup failure — 10 November 2026

Source `f87668ee` ensures terminal child cleanup cannot skip runtime session
retirement. The administration lifecycle monitor and session-ended result path
now independently attempt controller deactivation and runtime retirement. Retail
and supplier physical-result paths likewise attempt runtime retirement after a
failed original denial. The report lifecycle monitor independently attempts
export-lifetime denial, work cancellation and runtime retirement, while clearing
its private report view. A generic failed read clears its private view and applies
session failure even when supplier deactivation throws; failed cleanup cannot
reactivate supplier interaction.

The first cleanup error remains primary and later errors are suppressed through
the existing `LocalSessionCleanup`. Exact failed native/physical holders and
durable original requests remain retained; the change grants no permission,
replays no original, replaces no actor and claims no native close. Master-side
current employee/session/device/policy checks remain unchanged. This is shared
`commonMain` behavior with no wire/schema migration.

**Focused result:** the existing frozen session-denial, terminal-cleanup and
sensitive-presentation selections passed **20 methods, zero failures/errors/skips**.
Affected `:ui:app:compileAndroidMain` also passed in the same run.
[Exact command, XML identities and limits](focused-results.json).

**Full shared UI regression:** **537 methods, 70 suites, zero failures/errors/skips**,
Linux/JDK21 with Xvfb, 2m47s. [Full XML identities and limits](full-results.json).
No test source, frozen input or expectation was changed. These results are
source-specific regression evidence; direct injected errors at every changed
controller call site, installed/native closure, genuine original custody/
Master/Room/RPC and owner acceptance are not established. Independent source
review and broader Feature #14/#50 integration remain open.

## Physical-child permission denial and explicit end

Source `9d8a522c` makes retail and supplier `DENIED` cleanup independent of
private presentation clearing. A failed exact holder remains retained, while its
activation is fenced, work cancellation is attempted and private instructions,
selected results and summaries are cleared. Successful denial retains the existing
explicit recovery behavior. Two execution methods wire the unchanged frozen
STC-S12/S10 and LSP-002 schedule directly through the real child denial entrypoints
before the existing parent assertions; no frozen expectation is rewritten.
The full shared UI run at this source passed **539 methods, 70 suites, zero
failures/errors/skips**, with affected Android compilation in the same run.
[Exact source and XML identities](physical-denial-full-results.json).

The follow-up `21f74de0` applies the same failed-holder presentation fence inside
the private original-denial function, so explicit instruction end, capture and
stale-reply callers cannot skip it. Failed holders and original lookup IDs remain;
no native close or terminal business outcome is inferred. Two more execution
methods bind the same frozen failure schedule to the existing explicit end API.
Its full shared UI regression and affected Android compilation passed:
**541 methods, 70 suites, zero failures/errors/skips**, 4m49s.
[Exact source and XML identities](all-physical-cleanup-full-results.json).
The newly bound child DENIED/end slices passed; direct native capture and
stale-reply cleanup-fault injection are not separately qualified.


## Stale-navigation disposal after a physical-holder cleanup failure

Two additional execution methods bind the unchanged STC-S12/S10 and LSP-002
private-erasure/independent-cleanup expectations directly to the stale-navigation
disposal entrypoint. The predecessor body was extracted unchanged from `run`'s
`finally`; both methods reproduced the defect: the old private page remained
when retail or supplier cleanup threw. An expanded predecessor selection retained
**16 methods, two failures**, before the actual correction. Neither run is hidden
or treated as passing.

The corrected disposal independently attempts both physical children and document
cleanup, clears private views while preserving the original lookup identity, and
retires the attachment on any cleanup failure before reactivation. The first error
remains primary; failed holders remain retained. The same focused selection then
passed **16 methods, zero failures/errors/skips**. [Exact results and provenance](stale-navigation-focused-results.json).

These are controlled negative UI slices delivered directly into the actual
production disposal method. They do not qualify an asynchronous navigation race,
actual native cleanup, physical evidence, Master/Room/RPC or any full frozen case.
Independent review remains pending; no new authority or native close is inferred.


The full shared UI run at `88e55da1` passed **543 methods, 70 suites, zero
failures/errors/skips**, with affected Android UI compilation in the same run.
[Source-bound full results](stale-navigation-full-results.json). This does not
extend the bounded controlled-entrypoint evidence into native or race qualification.
