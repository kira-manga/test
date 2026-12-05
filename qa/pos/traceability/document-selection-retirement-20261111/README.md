# In-flight documentary selection retirement — 11 November 2026

The shared purchasing-document cleanup owner now retains save-picker calls from
admission until their actual return. Root retirement, shutdown and cleanup retry
cannot report the owner clear while an output-selection call remains in flight. The
existing runtime's successor-sign-in gate therefore also covers these calls.
A late output transfers into the exact retained destination before the in-flight
call obligation is released; failed abort remains pending until conclusive retry.
A returned imported snapshot is destroyed if the caller was cancelled or its
captured entry/root ownership ended before delivery. Detached source-data replies
continue to allow the existing supported account-switch schedule; a source reply
cannot adopt the successor's ownership. Confirmed native input closure remains
separate unfinished scope.

The prior implementation tracked returned destinations only. A retained failed
baseline exposed missing pending-output custody and undelivered-snapshot disposal.
This is a common presentation/resource correction; it changes no Master
authorization, credential journal, original financial identity, persisted/wire
format, native signing/custody or operation budget.

## Frozen expectation and source bindings

The four added supporting methods use unchanged
[STC-S03, STC-S08, STC-S12 and STC-S15](../../freezes/session-terminal-cleanup-v1/cases.md)
and the existing private-media/lifecycle fixture's late-response and
failure-then-success schedules. Six prior methods and their helpers remain
byte-identical. No frozen input or expectation changed. This is implementer
harness wiring and source inspection, with no new independent design or review.

- [Baseline binding](preexecution-binding-baseline.json): parent `18d193b2`,
  added harness, unchanged production source.
- [Corrected focused binding](preexecution-binding-focused.json): same harness
  and frozen files, corrected common cleanup owner.
- [First full regression binding](preexecution-binding-full.json): identical to
  the first focused source binding; this attempt failed one existing method.
- [Corrected full successor binding](preexecution-binding-full-successor.json):
  bounded output-selection ownership plus late imported-snapshot disposal,
  with the original documentary account-switch tests and fixtures unchanged.
- [Execution results and XML hashes](results.json): failed baseline and later
  executions remain separate. Raw reports and exact exercised sources remain
  retained locally; private operational configuration is not published.

From `apps/pos`, the focused command is:

```sh
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.sessionterminalcleanupv1.DocumentCleanupFrozenLifecycleSlicesTest' \
  --console=plain
```

The full verification command is:

```sh
./gradlew :ui:app:jvmTest :ui:app:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :ui:app:compileKotlinIosSimulatorArm64 \
  --console=plain
```

## Execution

The baseline ran ten methods: six passed and the four new methods failed, with
zero errors/skips (`BUILD FAILED in 1m 15s`). The first source correction passed
all ten methods (`BUILD SUCCESSFUL in 2m 13s`), but the subsequent full regression
ran 568 methods and failed one existing documentary method (`BUILD FAILED in
2m 46s`). Platform compilation tasks did not execute after that failed JVM task.
All of these results and exact sources remain retained.

That first implementation treated every unfinished import reply as an exclusive
cleanup obligation. The existing DI2-021/N04 controlled fixture deliberately
holds a detached source-data reply across A logout/X login; it has no retained
native output. The broad gate prevented that fixture's X activation, and its
teardown exposed the still-pending import. The final correction retains exclusive
blocking for output selection, and retains negative destruction/refusal for late
or cancelled source snapshots. No old documentary test, fixture or assertion
changed. Three newly added pending-resource assertions were removed from the
retired-import supporting slice; it now claims only late-snapshot disposal and
refusal. This narrows that slice rather than changing any independent frozen
expectation or declaring native input closure qualified. Both versions of the
new harness are source-bound and preserved.

The final full successor passed **568 methods / 72 suites**, with **zero
failures/errors/skips**, and completed Android, iOS device and iOS simulator UI
Kotlin compilation (`BUILD SUCCESSFUL in 6m 30s`). All ten lifecycle
methods and the unchanged documentary late-callback method passed. Source/frozen
hashes stayed unchanged during every recorded execution. No package was rebuilt;
previous signed artifacts retain their own source boundaries.

## Limits and remaining work

These are supporting L1 common registry/runtime slices. Native file outcomes,
completion barriers and employee-session projections are controlled test data;
the runtime's actual successor gate and cleanup owner execute. The tests do not
perform stored authentication, RPC, financial work, a real native picker, file
provider or descriptor close. They do not qualify complete frozen cases, native
cancellation/dismissal, native cleanup after a cancelled call has returned,
process restart, all private-resource classes or owner acceptance. Kotlin
compilation does not establish native execution or an installable package.

Broader exact-owner confirmed-close/replacement and platform composition remain
open in #14/#50/#59 and Epic #3. The prior unresolved renewal and financial
records retain their own evidence boundaries. Central work remains held; the
auxiliary repository remains PUBLIC, and the unsplit 30,000-ms native budget
is unchanged.
