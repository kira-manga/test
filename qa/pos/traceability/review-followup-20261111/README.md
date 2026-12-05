# Source review follow-up — 11 November 2026

Three independent source reviews inspected `59eb79f7559c1d5251a24bc11e651c74d7fb9a13`.
The security finding's file was unchanged through `418792d2`. The reviewers ran
no builds or runtime checks. Their selective coverage is not a full application
qualification. This record covers subsequent local changes based on `418792d2`;
source hashes bind the patch independently of its later integration commit.
The exact source is now integrated as `78fca83f`; see the
[authorized integration record](../authorized-review-integration-20261111/README.md).

| Review finding | Correction and limits |
| --- | --- |
| P1: undelivered native disposal renews the shared deadline | Disposal changes its diagnostic phase while retaining the admitted token and deadline. It requests the existing exclusion path if that deadline has expired. No new cleanup allowance, financial redispatch, lease release or inferred rollback. Native cancellation/late-return timing remains unexecuted. |
| P1: unsupported FOOD handoff can write stranded ownership/responsibility | Fresh offer, acceptance and cancellation requests return the kernel's nonrecording source-unavailable hold before handoff writes. Fully paid work is also held because the required original/current history is absent. Existing original/result recovery and current-history refusals are preserved. Complete handoff/funding support remains development work. |
| P2: setup authoritative session denial leaves private presentation attached | All setup read, mutation, lookup/resume and acknowledgement responses cross a shared observation boundary. `SESSION_ENDED` retires the exact session/root before response adoption. Ordinary `DENIED` retains its separate behavior; original operation identities survive retirement. |
| P2: setup header crowds reload action | Permission labels and reload action use a vertical layout, preserving the existing touch target. Narrow/Arabic/enlarged-text rendering remains unexecuted. |
| P2: artifact upload survives sanitation/hygiene failure | A separate public staging directory appears only after regular-file checks, strict diagnostic sanitization, hygiene validation and new manifests. Desktop/iOS upload and summary steps consume only that directory and require the validation step's success. Oversized, invalid UTF-8, unsupported and symlink content is withheld. The original candidate remains local. No existing exposure is asserted. Auxiliary repository remains public; these workflow changes have not been dispatched. |
| P2: cancelled documentary output loses failed cleanup holders | Runtime-owned negative custody retains the exact destination; native close/delete failures preserve handles and retry state. Cleanup cannot save an output or redispatch a financial original. Safe deletion retries retain exact ownership. A failed/consumed native close remains unresolved and is never retried as a raw descriptor. Pending cleanup prevents successor sign-in; root status and explicit cleanup retry reflect actual aggregate results. The final regression and six supporting frozen lifecycle slices passed; native failure interleavings remain unexecuted. |

The [first regression](initial-regression-results.json) passed Android security
compilation, all 585 sales-store JVM methods and all 546 UI JVM methods, zero
failures/errors/skips. It predates the document registry increment. Existing
assertions and frozen expectations were unchanged. These existing suites do not
supply dedicated independent qualification for every new failure interleaving.

The [final document regression and supporting lifecycle execution](document-cleanup-results.json)
passed 38 documentary gateway methods across six suites and all 546 existing UI
methods across 70 suites, with zero failures/errors/skips. Android and both iOS
UI Kotlin compilations passed in that run (`BUILD SUCCESSFUL in 5m 43s`). The
production sources were checked against the preserved invocation patch and are
unchanged. A subsequent focused execution passed all six new supporting L1
methods (`BUILD SUCCESSFUL in 1m 12s`), again with zero failures/errors/skips.

The six methods wire the existing independent frozen STC-S15 / F-STC-LIFECYCLE
outcomes. They cover conclusive cleanup, failure before release, partial release,
indeterminate cleanup, duplicate retirement during a held close, and successor
presentation/sign-in blocking until a conclusive retry. The implementer wrote
this harness; it is not a new independent test design or full STC-S15
qualification. Native outcomes and session projections are controlled DATA;
noncompletion is a deterministic barrier, not measured native timeout behavior.
[Pre-execution fixture and harness binding](frozen-cleanup-harness-binding.json).
The frozen design, cases and fixture bytes remain unchanged.

A subsequent [focused setup/session execution](setup-denial-results.json) passed
20 methods across two suites: eight existing setup methods, six new setup
terminal-response slices and the six document cleanup methods above. There were
zero failures/errors/skips (`BUILD SUCCESSFUL in 1m 12s`). The new setup methods
wire frozen STC-S10 presentation expectations: checkpoint reads, NotStaged and
Unresolved mutation responses, pending-original lookup, and recorded-result
acknowledgement retire private presentation on authoritative `SESSION_ENDED`;
ordinary `DENIED` preserves the unrelated current session and draft. Pending
original identities remain selected, and retired callbacks cannot redispatch.
[Pre-execution source/expectation binding](frozen-setup-denial-harness-binding.json).
This is implementer L1 wiring with controlled session/gateway DATA, not genuine
Master denial, persisted business-result, native cleanup or full STC-S10
qualification. Existing test assertions, frozen bytes and production sources
remain unchanged. The prior full UI result predates both six-method additions.

The [current full database/gateway regression](foundation-regression-results.json)
passed 1,067 database methods across 96 suites and all 1,291 gateway methods
across 149 suites, with zero failures/errors (`BUILD SUCCESSFUL in 3m 49s`).
The database run discovered 1,069 methods and explicitly skipped the two
`Dra09TcpNamespaceSupportingTest` methods because the disposable-namespace
executor was not enabled for that invocation. The skipped methods remain
unverified by that run; any separate enabled execution is recorded separately.
No test assertion or frozen expectation changed. These full JVM suites exercise
the current scalar/gateway source but do not establish native custody, installed
Master/Client composition, financial finalization or owner acceptance.

The packaging configuration validator passed again after the final workflow
Python-selection edit. [Local publication checks](publication-check-results.json)
passed all ten cases: one successful redaction/staging case and nine withheld
candidates covering oversized text, invalid UTF-8, NUL text, unsupported content,
symlinks, forbidden files, invalid PNG, missing manifest and missing diagnostics.
Rejected candidates produced no public output directory; their original bytes
were preserved. These are implementer staging checks, not independent frozen
qualification or complete secret scanning. The final helper also re-staged an
actual retained source `59eb79f7` iOS candidate: all 42 manifest and 43 checksum
entries verified, with package ZIP bytes unchanged. That staging check built no package and performed no workflow dispatch,
upload or repository-visibility change.

The [separate enabled namespace execution](foundation-tcp-results.json) passed
both previously skipped TCP methods and the eight preserved official-SDK memory
regressions: **10 tests, zero failures/errors/skips**, `BUILD SUCCESSFUL in 39s`.
Each TCP method used two actual JVM processes in two disposable network
namespaces with a veth pair and ordinary official rc12 JVM factories; strict
`OrganizationLan` remained unchanged. The second method invoked the real POS
bridge. Controlled identity stores, association/approval DATA and pre-established
trust pins remain test inputs. This is supporting wire/bridge evidence, not
native custody/enrollment, real financial/Room effects, installed platform,
crash/power-loss or owner acceptance. The preceding full run's two skipped counts
remain unchanged in its own record.

A [current-source Android testing APK](android-package-check-results.json) was
assembled and signed locally using the existing local-testing key. Assembly
passed in 9m 37s and the explicit fatal-lint invocation passed in 22s. Both APKs'
signatures and alignment verified; the new app has one signer and verified v2/v3
signatures, isolated package `com.ukkera.pos.local.testing`, nondebuggable flag,
minimum API24, target API37 and ARM64/ARMv7/x86/x86_64 libraries. The app is
34,267,822 bytes, SHA-256
`44788c95a45b8685724b401f781db0da42e7ab71b2fbe79ae6fba5b878c7c40e`.
The exact retained source51 executor (`3213c7a0…`) was copied and verified without
rebuilding or executing it. No signing material was regenerated or uploaded.

This APK is explicitly based on `418792d2` plus the uncommitted local patch and
common cleanup source; the record binds both. It was not installed, launched,
uploaded or used to redispatch any financial original. Published Actions packages
still contain source `59eb79f7`; no current-fix desktop/Apple package exists.
Preserve all prior unknown outcomes and retained packages. Packaging and fatal
lint do not establish native cleanup timing, setup workflow or owner acceptance.

The lead also inspected the complete local production/workflow diff, including
native close retention, original-deadline disposal, terminal setup observation,
pre-write handoff holds and staging/upload gating. This is implementer source
inspection, not an independent re-review. These corrections are integrated as
`78fca83f` on the authorized implementation branch; earlier execution descriptions
retain their original source boundaries.

The prior native financial application remains RECORDED and finalization remains
DISPATCH_PENDING after signal 9. Close/cold reopen remain unobserved. No rollback
or finalization completion is inferred. Epic #3, full native composition and owner
acceptance remain open; central implementation and verification remain held.


## Subsequent administrative permission-loss correction

The [administration follow-up](../administration-permission-retirement-20261111/README.md)
preserves exact original recovery through scoped denial and removes denied
operation/receipt presentation. Its full UI regression passed 564 methods across
72 suites (including all prior setup/document slices), zero failures/errors/skips;
Android and both iOS UI Kotlin compilations passed. It is a later local increment;
the 546-method results and Android package recorded above retain their original
source boundaries. Independent frozen requirements remain unchanged. Neither
increment establishes genuine native/owner acceptance or Epic completion.
