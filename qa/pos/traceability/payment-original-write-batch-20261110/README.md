# Selected payment-original write batching — 10 November 2026

Source `088ba505` groups the finite stock records selected by a retained payment
observation by their actual original operation. Each producer is still obtained
from the active original source and fully qualified. The producer's complete
retained stream is then traversed once to match all selected keys, rather than
once per selected record. Both original-stock entry points use this path.

Acceptance still requires exact producer identity, key, generation, schema,
payload and digest; duplicate matching writes and missing selected writes refuse.
The traversal must return normally after its complete stream. Scope, committed
owner, ordering, full producer proof and cumulative ancestor bounds remain.
No proof is cached across reads or native/Room lifetimes. Storage formats,
authority, custody, currentness, business results, frozen test inputs/assertions
and the original unsplit shared30,000-ms native work budget are unchanged.

The source also inherits `9db5397d` fixed instruction-submission, authentication,
core-entry, native-prepare, authorization, retained-read, domain-prepare and release
phase markers. Existing generic failure catches report only static safe locations
and exception classes on Android. No submitted or stored values are projected.
That diagnostics-only parent passed1,067 existing database methods, two explicit
namespace skips, zero failures/errors, plus Android and both iOS database klibs.
It was superseded before packaging or native dispatch.

At the exact clean batching source, existing JVM regressions passed **1,835
methods**, two namespace-dependent methods explicitly skipped, zero failures or
errors: inventory183/0 skips, sales585/0 skips, database1,067/2 skips. Android and
both iOS inventory klibs compiled. [Exact checks and XML hashes](check-results.json).
No existing assertion, test source or frozen expectation was edited.

This reduces repeated source work; it does not establish the cause of the
predecessor signal9 or prove a native correction. The predecessor
[42921427334](https://github.com/kira-manga/test/actions/runs/42921427334) returned
recorded Start before signal9 with no instruction adoption, financial outcome or
confirmed final cleanup. Its original and all earlier unknown originals remain
unresolved. Dedicated independent negative-case qualification and source review
remain open, as do complete native workflow, platform/Epic and owner acceptance.

Signed app/executor packaging and fatal lint passed. [App metadata](package-metadata.json),
[executor metadata](executor-metadata.json), [exact pair](apk-pair.json) and
[packaging checks](package-check-results.json) bind the retained bytes. App SHA-256:
`2219b41bc189bb6bb11ab2b9fec562e8244ca9a4c5edb782c32a2d50a06e87ca`.
Executor SHA-256 remains
`3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`.
The separate DEX preparation task passed before ordinary packaging.
[Parent diagnostics checks](instruction-boundary-check-results.json) were preserved.

One changed-source [Android API35/x86_64/AOT run42927423739](https://github.com/kira-manga/test/actions/runs/42927423739)
and one affected [Apple stock simulator run42927432298](https://github.com/kira-manga/test/actions/runs/42927432298)
were dispatched from auxiliary snapshot `c6d6acb1d0ab2222847f68955d8640e4924ec4a6`.
[Exact dispatch identities](native-dispatches.json). Both outcomes were collected on
11 November 2026. [Android evidence](android-native-results.json) verified the exact
app/executor bytes, signer and source/snapshot provenance. One method started;
zero completed/passed. Start returned `RECORDED`. Instruction submission,
authentication, native preparation and retained Start read returned. The final
observed phase entered domain authorization preparation, which did not return
before OS-recorded signal9. No instruction adoption, financial outcome or final
cleanup was observed. No static physical-failure exception was reported. The
last phase narrows progress; it does not establish timeout, watchdog cause,
rollback or safe recovery. This and every earlier unknown original remain
unresolved. No unchanged Android rerun is authorized by this result.

[Apple evidence](apple-native-results.json) passed **562 existing inventory/sales
iOS Simulator methods**, zero failures/errors/skips. All74 manifest entries and
75 checksum entries matched. This is stock regression evidence, not installed
identity/custody/setup or native financial-original acceptance.
