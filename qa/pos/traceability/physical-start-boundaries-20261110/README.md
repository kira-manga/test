# Physical Start uncertainty boundary diagnostics — 10 November 2026

The preserved normalized-collection Android run
[42915474141](https://github.com/kira-manga/test/actions/runs/42915474141)
completed one method with one failure. Native acquisition and the Start commit
call returned; the public reply was `Deferred(STORAGE_UNCERTAIN)`. Final cleanup
ran but native close was not confirmed. No normalized legacy-getter exception
was reported. The actual SQL commit/rollback and native release are unresolved;
[the exact pair, request progress and evidence hashes](../normalized-collection-core-20261110/android-native-results.json)
remain preserved.

Production `bc1407ae` adds observational markers for a commit-level storage
uncertainty and the post-commit native recheck, start persistence and release
boundaries. Existing generic exception catches also report only the exception
class, closed native failure reason and static POS source locations on Android.
No exception message, submitted operation, arguments, paths, records or secrets
are projected. JVM/iOS diagnostics remain no-ops. Existing protected refusals,
catch/cancellation behavior, authority/custody checks, transaction/cleanup order,
formats and the original unsplit shared30,000-ms native work budget remain.
This is a diagnostic increment, not a claimed resolution of the unknown outcome.

The next native execution is one bounded diagnostic run with unchanged frozen
inputs, executor bytes, assertions and pass gates. It may locate a production
failure; it cannot turn an unknown original into a rollback, permit a replacement
or establish whole COS-001, platform/Epic completion or owner acceptance.

[Existing database regressions and target compilation](check-results.json)
passed at the exact clean source: **1,067 passed**, two explicit namespace skips,
zero failures/errors. Android and both iOS core klibs compiled. Signed app/executor
packaging and fatal lint passed. [App metadata](package-metadata.json),
[unchanged executor metadata](executor-metadata.json), [exact pair](apk-pair.json)
and [packaging checks](package-check-results.json) bind the actual files.
The app SHA-256 is `7a750a0489485e88f669a8fe7b5fa92d1d9e24782ca91fab914743d99abc5d86`;
executor SHA-256 remains `3213c7a0ef87e8c736bbcab99f58e9899dfa59d762312c8365d296f584bb9240`.
A separate DEX preparation task used the previously demonstrated bounded build
resources before ordinary packaging; no native application budget changes.

One [Android API35/x86_64/AOT diagnostic run42921427334](https://github.com/kira-manga/test/actions/runs/42921427334)
is dispatched from auxiliary snapshot `70b4cc5a0eac0bb373f58e9b2ee8f39f7dd841d2`.
[Exact dispatch identity](native-dispatch.json). The [collected result](android-native-results.json)
started one method and completed none: Start returned `RECORDED` after native
acquisition, SQL execution, recheck, persistence and release returned. The process
then ended with signal9 before a genuine instruction adoption, financial outcome
or final cleanup was observed. No static physical-failure exception was reported.
Signal9 alone does not establish watchdog expiry, timeout, rollback or safe
recovery; this original and every preceding unknown original remain unresolved.
The predecessor uncertainty is preserved and is not resolved by this different
run. Exact app/executor bytes, signer and source/snapshot provenance matched.
No unchanged Apple stock test/package campaign was repeated for these diagnostics.
Auxiliary visibility remains public under the latest owner instruction.
