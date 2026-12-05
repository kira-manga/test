# Android original ACK — native acquisition failure

[Run 42701569005](https://github.com/kira-manga/test/actions/runs/42701569005)
executed two existing frozen selectors on separate fresh API 35 emulators using the
retained, same-signer nondebuggable application and standalone test APK pair.
**Each selector ran one test and failed before reaching its ACK branch.**
The source/pair identities, selected outcomes and retained output hashes are in
[initial-results.json](initial-results.json).

The fixture completed genuine company/head founding and original branch issuance,
then failed opening its original native context. The unresolved acquisition guard
subsequently refused to claim confirmed cleanup. Its exception retains the original
acquisition exception as suppressed. Neither read-repeat nor close/reopen ACK
assertions were reached; this is not a pending/confirmed ACK behavior result.

The old fixture discarded `SelfOwnedNativeOpenResult.Unresolved.reason` behind a
generic message. Test diagnostic `6bec2af6` preserves that typed reason in the
exception and the local evidence event. The runner retains only that event's
nonsecret refusal and preparation flag, alongside existing selected evidence.
Acquisition/close flags, native owners, inputs and expected outcomes are unchanged.
A changed diagnostic APK permits a focused successor execution to identify the
actual refusal; it does not make the previous failures pass.

No production cause is established from the generic failure. No BUSY, schema,
identity, custody or key-policy workaround is authorized by this record. The
profile explicitly requests OS_ISOLATED and makes no hardware-protection claim.

## Typed refusal successor

[Run 42703697288](https://github.com/kira-manga/test/actions/runs/42703697288)
used diagnostic test source `6bec2af6` with the same retained application.
The standalone test APK built successfully (263 tasks, 33 executed); the source,
exact APK pair and output hashes are in [diagnostic-results.json](diagnostic-results.json).
Both one-test selectors again failed before ACK, with the typed native refusal
**STATE_UNCERTAIN** during preparation. This does not establish BUSY or a
particular native persistence/key failure. The unresolved-ownership refusal is
preserved.

Production already emits bounded static source-location and errno diagnostics
through `UkkeraNativeOwner` and `UkkeraEnrollment`. The runner now retains those
specific tags alongside crash logs. A successor using the same APK pair can
therefore locate the refusing guard without modifying native behavior or the
frozen expectations. No private records or exception messages are added to that
native diagnostic stream.

## Located production defect and correction

[42704638944](https://github.com/kira-manga/test/actions/runs/42704638944)
retained the existing diagnostics: both selectors failed during cipher
initialization with `InvalidAlgorithmParameterException`. Its first four frames
were framework-only. Production diagnostic `4430c74d` retains bounded static POS
caller locations too, without messages, arguments, paths or key data.

The one-selector source-location run
[42706185506](https://github.com/kira-manga/test/actions/runs/42706185506)
located the exception at `AndroidSelfOwnedHistoryAnchor.writeRecord`, line 645
of that exact source, while `initializeOriginalCompanion` was creating the first
history companion. One test failed before ACK; no setup completion is claimed.
[Exact locations and output hashes](native-location-results.json) preserve both
runs.

The history writer supplied a caller IV to the original AndroidKeyStore AES key,
which requires randomized encryption. Production `6e00be27` now lets Keystore
supply that IV, checks its exact 12-byte size and 128-bit GCM parameters, signs
and persists the actual IV, and preserves ciphertext-size checks, authenticated
readback, ownership, original-intent requirements and every wire/record version.
The original key restriction stays enabled. No raw/wrapped key or fallback is
introduced. Android app compilation, lint and packaging passed: 372 tasks,
46 executed. Native successor verification remains required.

Earlier interrupted originals remain unresolved. The correction does not adopt,
replace, erase or retry their missing companion. Validation uses a fresh,
explicitly disposable installation and the unchanged frozen selector.

## Provider-generated IV successor

Run [42707855427](https://github.com/kira-manga/test/actions/runs/42707855427)
used corrected application `6e00be27` and the unchanged diagnostic test APK.
The single installation-only method **failed later**, at the fixture's
`installOriginal` result check. The original native context acquisition and
reviewed definition preparation returned; the prior cipher exception was absent.
This supports progress past the corrected acquisition boundary, not successful
installation or ACK qualification. [Source-bound outcome](provider-iv-successor.json)
retains the pair and output hashes.

The production service currently converts the installation exception to the
retained unresolved outcome without a source location. A bounded diagnostic
now records only its exception type and up to six static POS source locations.
It excludes messages, arguments, paths and protected values and leaves every
installation, ownership, cleanup and unresolved-outcome decision unchanged.

## Room-open delivery refusal

Diagnostic run [42710239681](https://github.com/kira-manga/test/actions/runs/42710239681)
built successfully (372 tasks, 42 executed) and ran the same single selector.
It failed before ACK with `SelfOwnedFailureV1` at the final `runRoom` delivery
guard after its body completed. [Exact pair/outcome hashes](room-open-refusal.json)
are retained. The original body exception was not retained by the static
diagnostic because open-failure cleanup had already retired data use. This
is neither a Room schema diagnosis nor a successful setup.

The successor diagnostic records the original Room body's exception type,
static caller locations and typed native-refusal enum before that cleanup masks
the source at delivery. It logs no messages, arguments, paths, record data or key
values. Result publication, native retirement, watchdog deadlines, actual close
and unknown outcomes are unchanged.

## Pinned Room coordination-file compatibility correction

Run [42712033236](https://github.com/kira-manga/test/actions/runs/42712033236)
retained the originating `STATE_UNCERTAIN` at the exact database-directory
filename census, before its cleanup retired the owner. One method failed before
ACK. [Exact pair, diagnostic hashes and official dependency binding](room-coordination-lock.json)
preserve this failure.

Inspection of the pinned official Room3 3.0.3 Android artifact establishes that
`BaseRoomConnectionManager.openLocked` passes the resolved database path through
`ExclusiveMutex` to `FileLock`. That implementation appends `.lck`, opens it with
`FileOutputStream`, and closes without deleting it at unlock. POS omitted the
resulting exact `master.db.lck` from its database-directory footprint. The failure
is consistent with this omitted mandatory library sidecar; a native successor
must verify the correction. The pinned AAR and classes-JAR digests are recorded.

The production footprint now recognizes only that exact file. It must satisfy the
existing regular-file, private-mode, application-UID, single-link and same-device
checks and an additional zero-length requirement. All other unknown names still
refuse. The file is optional coordination metadata, never original ownership,
absence, history, admission or recovery evidence. The existing independent native
namespace lease remains authoritative. No original record, SQLite schema,
identity hash, ciphertext format, historic failure or frozen expectation changes.


The correction at `de272bc0` passed Android app compilation, lint, retained-key
signing and packaging (372 tasks, 56 executed). Its clean-source APK SHA-256 is
`3117441928e9eb025345de25d328bb1d2e0e011061035e4bfad8acd12b4086c2`.
The unchanged instrumentation APK remains bound separately to `6bec2af6`.
Run [42714970663, attempt 1](https://github.com/kira-manga/test/actions/runs/42714970663/attempts/1)
failed while downloading the emulator system image, before boot or instrumentation;
**zero tests executed**. [Infrastructure record](room-lock-infrastructure.json)
preserves the exact source/pair identity and artifact. A fresh runner attempt uses
the same pair; it is not an application failure or a passing native successor.


Attempt 2 booted API35 and started the unchanged selector. The process terminated
before any method completion; the Java crash buffer was empty and retained
evidence remained `STARTED_NOT_RUN`. Later native installation actions occurred
without the earlier filename-census refusal, but no successful original setup or
ACK result is established. [Exact pair, summary and retained output hashes](room-lock-process-termination.json)
preserve this unsuccessful attempt. A bounded OS exit-reason observer is added
to the executor; it records only numeric/reason fields, excluding descriptions,
traces and paths. The next diagnostic keeps the same APK pair. No process-death
cause, watchdog repair or native qualification is inferred from missing logs.


Run [42716837460](https://github.com/kira-manga/test/actions/runs/42716837460)
used the same `de272bc0` application and unchanged test APK with the OS exit
observer. One method started; none completed. Android records `SIGNALED`,
status `9`, with an empty Java crash buffer. [Exact exit record and source/output
bindings](room-signal-exit.json) do not identify the signal sender. Neither low
memory nor a particular native watchdog/custody defect is inferred.

The diagnostic successor records at most 192 first-Room stage observations per
owner, with static source locations, coroutine implementation class names and
context-shape booleans. No SQL text, arguments, exception messages, paths, job
identities, records or key values are logged. It observes transitions before
the potentially failing checks; original fault/retirement, PID exclusion, native
ownership, SQL authorization and the 30-second deadline are unchanged. The
original watchdog remains independently scheduled during worker logging.


## Actual driver/schema transition diagnostic

[Run 42719743883](https://github.com/kira-manga/test/actions/runs/42719743883)
used clean-source app `8ac11e57` and the unchanged test APK. Packaging passed
compilation/lint/signing (372 tasks). One method started and none completed;
the OS again records signal 9. The bounded stages positively reached the actual
bundled SQLite driver return and production schema callbacks. They then exhausted
the 192-observation budget in repeated schema statements; they do not identify
the later failing transition. [Exact source/pair/output binding](room-stage-saturation.json)
preserves this unsuccessful result.

The successor samples only the first eight schema prepare/step observations,
leaving room for later context/drain stages. The first actual coroutine/native
fault additionally records its exception type and six static POS locations before
the existing exclusion path; no exception messages, SQL, arguments, identities or
protected values are logged. Ownership, SQL admission, retirement, native close,
original watchdog and 30-second deadline decisions are unchanged. This is
diagnostic preparation, not a successful setup or a claimed defect correction.


## Capture image metadata collision

[Run 42722144115](https://github.com/kira-manga/test/actions/runs/42722144115)
used clean-source application `f98ffda7` and the unchanged test APK. One method
started; none completed. The preserved static fault is `SQLException` at
`OwnedConnection.prepare`, reached from `installCaptureSpool`. Android still
records `SIGNALED/status 9`; the signal sender is not established.
[Exact pair, static fault and retained output hashes](capture-spool-failure.json)
preserve the unsuccessful native run.

A disposable SQLite diagnosis using the actual compiled production
`NativeHistoryOwnedSqlV2.captureObjects` DDL found duplicate `ordinal` columns in
`__rh_image_7` (OUTBOX) and `__rh_image_22` (JOURNAL_FRAGMENT). Each table already
has an application `ordinal` column, colliding with TEMP image metadata.

The correction gives TEMP metadata reserved `__rh_ordinal`, `__rh_side` and
`__rh_rowid` names, rejects application-column collisions with those names, and
updates the source-fixed census and image reads consistently. Application column
names, order and positional capture values remain intact. Persistent schema,
historical row encoding and native ownership/deadline/exclusion requirements
are unchanged. Corrected JVM compilation, SQL diagnostic and native successor
results are recorded separately when executed; this failure is not a pass.

The corrected source passed `:core:security:compileKotlinJvm` and
`:core:database:compileKotlinJvm` (`BUILD SUCCESSFUL in 2m17s`, 12 tasks).
A disposable SQLite 3.45.1 check using the actual corrected compiled production
DDL created all 22 TEMP image tables without error, and all 70 capture tables
and triggers against the 49 Room-generated schema objects. The original
application `ordinal` columns remain present in tables 7 and 22.
[Source blobs and bounded diagnostic result](capture-spool-correction.json)
identify the exact correction. This is SQL/compilation evidence; it does not
establish native original ownership, full capture behavior, setup or ACK.

On **10 November 2026 UTC**, clean-source `fb43f2e0` Android packaging passed
compilation, lint and retained-key signing (`BUILD SUCCESSFUL in 8m50s`,
372 tasks, 62 executed). [Exact package identity](capture-spool-package.json)
records SHA-256 `51bcf374e67059ffb22feb0fdca8130b0e97b75d7df495c556fb72e0d7968f14`.
The unchanged test APK remains bound to `6bec2af6`. This packaging result does
not establish installed setup/ACK. A supporting disposable-SQLite observation
also confirms the actual capture triggers retain application ordinals 41/73
separately from capture ordinals 1/2; it is not native protocol qualification.

The affected security/database iOS device and simulator klibs also compiled:
`:core:security:compileKotlinIosArm64`,
`:core:security:compileKotlinIosSimulatorArm64`,
`:core:database:compileKotlinIosArm64` and
`:core:database:compileKotlinIosSimulatorArm64` all ran successfully
(`BUILD SUCCESSFUL in 2m21s`, 24 tasks). This is compilation, not Xcode linking,
Simulator execution or positive iOS signing/Keychain acceptance.

The unchanged cold-history JVM selection passed **25 methods, zero failures,
errors or skips** (`BUILD SUCCESSFUL in 4m45s`). [Exact suite/XML bindings](capture-spool-jvm-regression.json)
retain its supporting DATA/scan-memory scope.

[Native successor 42725284334](https://github.com/kira-manga/test/actions/runs/42725284334)
ran one unchanged method on API35: **one failed, zero passed**. It progressed
through native TEMP installation and the first actual Room return into the C1
writer. The original installation then returned the public protected-data
unavailable outcome; the fixture recorded actual owned cleanup confirmation.
The prior capture-spool `SQLException` and signal-9 termination were not observed.
[Exact pair, outcome and output hashes](capture-spool-native-successor.json)
preserve the failed successor. Setup and ACK remain unqualified.

A diagnostic successor reports only the original failure type and at most eight
static POS source locations immediately before the existing protected boundary
normalizes the body failure. Messages, arguments, values, paths and key material
remain excluded. It rethrows the same exception, preserves ordinary rollback and
public refusal mapping, and changes no attempt, approval or watchdog deadline.

The diagnostic source compiled for JVM, iOS device and iOS simulator
(`:core:database:compileKotlinJvm`, `compileKotlinIosArm64`,
`compileKotlinIosSimulatorArm64`; `BUILD SUCCESSFUL in 2m33s`, 32 tasks,
10 executed). Android compilation and installed execution remain pending
for this diagnostic successor. This is compilation evidence only.

The diagnostic Android successor packaged from clean source `9661ea8e` with
compilation, lint and retained-key signing (`BUILD SUCCESSFUL in 8m26s`,
372 tasks, 51 executed). [Exact package identity](original-body-diagnostic-package.json)
binds it to the unchanged instrumentation input and native run
[42729325201](https://github.com/kira-manga/test/actions/runs/42729325201).
This package alone does not establish setup or ACK.

That native successor started one method and completed none. The original-body
witness reaches the generated `MasterDao_Impl.insertBranch`; the SQL operation
becomes `RoomLocalStorageUncertain`, followed by an OS-recorded signal-9 exit.
[Exact inputs, witness and output bindings](original-body-diagnostic-native.json)
retain the failed run. This does not establish the underlying SQL exception.
Inspection of the pinned Room3 runtime separately identifies generated DAO
savepoints as incompatible with the driver's unconditional nested-transaction
refusal. A real-Room controlled compatibility regression will establish that
mechanism before a correction is selected. No deadline change is selected.

The [frozen real-Room compatibility selection](../../freezes/room-native-dao-savepoint-v1/README.md)
passed **7 methods, zero failures/errors/skips** before Android wiring changed.
It reproduces the predecessor failure at generated DAO SAVEPOINT, proves no
success escapes an outer rollback, and retains actual outer commit as the only
committed outcome. The Android candidate now admits only Room's one fixed DAO
scope on the same existing foreground financial actor/invocation/frame. Deeper
nesting, nested public entry, premature COMMIT and post-inner-rollback work refuse.
Release does not change native disposition; outer finalization, deadlines,
actual cleanup and unknown-outcome rules remain enforced. Android execution and
independent review of this candidate remain pending. Original SQL failures also
receive the same bounded static diagnostic before uncertainty normalization.

## DAO-scope candidate native successor — 10 November 2026

Clean-source app `9fb78928` passed Android compilation, fatal lint and retained-key
packaging (372 tasks; 61 executed). The unchanged test APK and signer are bound in
[the exact successor record](room-dao-native-results.json).
[Run 42733549632](https://github.com/kira-manga/test/actions/runs/42733549632)
completed **one method, one failed, zero passed**, with actual owned cleanup
confirmed. The refusal is the native installation-commit phase/parent/pending/
issuer/boot/deadline guard. This check runs **before** the branch insert, so this
run does not execute/qualify the new DAO scope. The exact refusing conjunct is
unresolved; elapsed-time expiry is a hypothesis, not an established defect.
The earlier signal-9 exit was not observed in this run.

An optional runner-only AOT condition compiles both installed APKs before test
entry. It preserves their exact bytes, frozen assertions, OS_ISOLATED policy,
30-second native-operation bound and signed attempt deadline. The compiler
commands/outcomes and requested condition enter retained provenance. A successor
under that condition will isolate compilation overhead without refreshing an
expired attempt or claiming the predecessor passed. No AOT/native pass yet.

The combined native observation check now uses separate static source locations
for database-bound phase, absent parent/pending, issuer identity, boot identity,
lower elapsed bound and the original upper deadline. All predicates and their
order remain enforced; no observed value, identity or private record is logged.
Affected Android security compilation passed (13 tasks; 3 executed). This is a
diagnostic change, not an expiry repair or a native passing result. The first
AOT run uses the unchanged `9fb78928` APK pair to isolate that runner condition.

## AOT successor final-currentness refusal — 10 November 2026

[Run 42734920182](https://github.com/kira-manga/test/actions/runs/42734920182)
used the exact unchanged `9fb78928` application and `6bec2af6` test APKs.
Both optional speed-compilation commands returned `Success`. The single
method completed and failed; zero passed. Initial native commit observation
returned, and setup writes and protected seed verification reached the final
`RoomSelfOwnedBranchInstallationFrame.requireCurrent` check. That combined
issuer/boot/lower-elapsed/upper-deadline check refused before normal return.
Actual owned cleanup was confirmed. [Exact inputs, diagnostics and output
hashes](room-dao-aot-native-results.json) retain the result. No final outer
commit, original installation or ACK success is established.

The retained timing suggests original signed deadline expiry but does not
identify the refusing predicate. Each final check now has a separate static
source location, preserving order and all conditions without logging values.
The deadline remains the originally issued deadline; no renewal, skipped
protected reread or replacement attempt is added.

The final-check diagnostic compiled for database JVM, iOS device and iOS
simulator targets (`compileKotlinJvm`, `compileKotlinIosArm64`,
`compileKotlinIosSimulatorArm64`): `BUILD SUCCESSFUL in 2m35s`,
32 tasks, 10 executed. No new test execution or native success is claimed.

Clean-source Android diagnostic `fac0cf70` passed compilation, fatal lint and
retained-key signing/packaging (`BUILD SUCCESSFUL in 3m10s`, 372 tasks,
42 executed). APK SHA-256:
`fb5d0029672476cf3b2472c86a63c3941bd3fded3ca2d80c5c2beaf8d9b98f9b`.
This is the separated final-currentness diagnostic, not a native passing result.

## Installed output observed, next closed native cut interrupted — 10 November 2026

[Run 42737203959](https://github.com/kira-manga/test/actions/runs/42737203959)
used clean-source `fac0cf70` and the unchanged test APK with AOT. One method
started and none completed: **zero passing or completed failing methods**.
Instrumentation reported `Process crashed`; the OS retained signal 9.
[Exact pair, events and output hashes](final-currentness-native-results.json)
are preserved. The fixture obtained `Installed`, verified the retained original
setup and confirmed actual owner cleanup. These are observed substeps, not a
passing setup/ACK case. Its setup-delivery ACK remains explicitly unexecuted.

The unchanged selector next calls `readAosfNativeCut` before opening its
installation-only service. The new original owner entered watched work for that
independent closed native cut, then produced no later retained stage. This
therefore does not yet identify a Room reopen defect. The earlier final
currentness refusal was not observed. Fixed, bounded native-read stage labels
now distinguish reader acquisition, pin/SQLite open, schema pages, row metadata
and cell chunks. All existing guards, reads, deadlines and cleanup decisions
remain unchanged; no protected values enter these diagnostics.

Affected Android security compilation passed for the native-read diagnostic:
`:core:security:compileAndroidMain`, `BUILD SUCCESSFUL in 1m18s`,
13 tasks, 3 executed. No new native result is established by compilation.

## Proven initial attempt expiry and fixed journal-read verification — 10 November

Clean source `ea63cc8a` passed Android compilation, fatal lint and retained-key
packaging (372 tasks, 55 executed). Its exact APK SHA-256 is
`9fc1838cd51e07e8eacc9573e012b0896476fc74f2ef5ff68109a3725b225ec3`.
[Run 42740181296](https://github.com/kira-manga/test/actions/runs/42740181296)
used it with unchanged test source `6bec2af6` and AOT compilation. **One method
completed and failed, zero passed.** Actual cleanup was confirmed. The new
storage-read stages were not reached: the initial installation commit observation
refused at the strict `elapsedMillis < facts.deadlineElapsedMillis` check
(`AndroidSelfOwnedInstallationOwner.kt:1767` at `ea63cc8a`). Initial signed-attempt
expiry is proven for this run; the earlier independent closed-read interruption
remains unresolved. [Exact source, inputs and hashes](closed-read-diagnostic-native-results.json)
retain the failed result without changing its expectation.

The candidate journal-read implementation consolidates repeated private signing
helpers into one fixed, non-suspending operation. A fresh original signing-key
possession proof and native metadata checks bracket the entire authenticated
read. It retains the exact original intent, source-chain signatures/digests,
envelope signature, AES-GCM decrypt and native storage-key checks, canonical
state encoding, exact binding-body comparison and binding signature. Both native
data keys are additionally checked at the end. The enclosing namespace reread
and every caller's before/after data guard remain. The private point is copied
from the intent whose exact native key was proved, never from the untrusted
state, and cannot escape the method. Transient plaintext/point buffers clear on
all exits; no proof or accepting callback is exposed or cached between calls.
Standalone signing/binding entry points retain their own native checks. No
wire/schema/key-protection/watchdog/attempt-deadline/cleanup behavior changes.

Affected Android security compilation passed (13 tasks, 3 executed). This is a
source/performance candidate, not proof of native setup/ACK success. A clean
package and unchanged frozen native successor remain required; independent review
is pending. No revised test expectation or passing variant was authored.


## Closed-read watchdog located after journal proof consolidation — 10 November

Clean source `58543b48` passed Android compilation, fatal lint and retained-key
packaging (372 tasks, 56 executed). APK SHA-256:
`545bb090de220ab00c7d42f1a5b4aac8ccf872573d8f17c08da722db0cbab10d`.
[Run 42742505029](https://github.com/kira-manga/test/actions/runs/42742505029)
used that app and unchanged test source `6bec2af6` with AOT enabled on API 35.
**One method started; zero completed; zero passed.** It obtained `Installed`,
reobserved original setup and confirmed actual owned cleanup. These are observed
substeps, not a passing setup/ACK case.

The next independent closed native cut opened the original read-only SQLite
source and progressed through schema, row metadata and cell reads. Its retained
native log explicitly records `ACTIVE_DEADLINE_REACHED`, phase
`room-jobs-through-native-settlement-and-delivery`, with elapsed and deadline both
`194654`, before the OS-recorded signal-9 exit. The 192-message diagnostic budget
was exhausted during cell traversal roughly four seconds after opening. Whether
traversal, close or re-observation was running at the deadline remains unresolved;
no exact blocked cell or close defect is claimed.
[Inputs, provenance, counters and evidence hashes](journal-proof-native-results.json)
retain this interrupted result separately from the preceding proven initial
signed-attempt expiry.

The next candidate removes two duplicate STORAGE possession proofs inside this
same fixed journal read: decryption already proves that original native key both
before and after AES-GCM. Fresh SIGNING and PEPPER checks still bracket the whole
authenticated read; exact source, canonical envelope/binding, namespace continuity
and all original deadlines remain. Standalone binding validation checks its
original source before native point acquisition. Repetitive schema/row/cell
messages are sampled within a separate bounded budget, with fixed terminal
traversal/actual-close/re-observation labels. Diagnostics do not select authority,
change execution or expose protected values. Native qualification and independent
review remain pending for this candidate.

Affected Android security compilation for this successor passed:
`:core:security:compileAndroidMain`, `BUILD SUCCESSFUL in 1m17s`, 13 tasks,
3 executed. Packaging configuration validation also passed. No passing native
result or independent review is established by these source/configuration checks.

Clean source `31023e6d` subsequently passed full Android packaging including fatal
lint: `BUILD SUCCESSFUL in 8m9s`, 372 tasks, 55 executed. The exact retained APK
SHA-256 is `f5428496dc072a5f48d228229649c856617c5630aac86ef21f277ec47ef1ec15`
(34,202,286 bytes, clean-tree provenance). [Native run 42745166708](https://github.com/kira-manga/test/actions/runs/42745166708)
used that app with unchanged test source `6bec2af6`, AOT enabled and API 35.
**One method started, zero completed/passed.** Installed/setup readback and actual
cleanup were again observed. The next closed read progressed through cells until
sample step 31, within the 192-message budget, then the OS recorded signal 9.
No traversal-end, actual-close or re-observation marker was retained. This run
also did not retain an explicit native exclusion-cause line: its signal-9 cause
must not be promoted to proven watchdog expiry from the preceding run's evidence.
[Exact inputs, counters and hashes](journal-role-proof-native-results.json).

A bounded comparison is prepared on the supported `macos-15-intel` Android
emulator host, retaining these exact application/test bytes, OS_ISOLATED policy,
API 35, AOT and frozen selector. The workflow keeps Ubuntu as its default, gates
KVM setup to Linux, and supplies GNU shell utilities on macOS. Host identity is
added to result provenance. This is a changed execution environment; no speedup
or passing result is assumed, no native deadline is extended, and prior failed
runs remain preserved.


## Existing-only native key lookup candidate — 10 November

The original P2 signing/data-key loaders previously asked `containsAlias` and
then immediately performed `getKey` for the same alias. The candidate removes
that Boolean precheck only inside these concrete original-key loaders. The
actual existing-only lookup still refuses missing/wrong-kind entries. Every
caller still checks native role/metadata and exact original possession evidence,
including the post-use reloads. Full original alias-namespace census, creation
and orphan checks, the ordinary public Android key-adapter error mapping, journal
rereads, encrypted state, deadlines and custody remain unchanged. No key/proof
cache, creation fallback or caller-selected key is introduced. The same-byte
Intel-host comparison continues to use the preceding `31023e6d` app; it does not
qualify this source candidate.

Correctly scoped POS Android security compilation passed for this candidate:
`:core:security:compileAndroidMain`, `BUILD SUCCESSFUL in 1m12s`, 13 tasks,
3 executed. Native execution and independent review are pending.

Clean source `ecc42c63` passed full retained-key Android packaging/fatal lint:
`BUILD SUCCESSFUL in 1m50s`, 372 tasks, 45 executed. Exact APK SHA-256:
`609b1d8429bab6aa50d55cbfc643f4493ccdb99efa52cbb273b99bb5c0f3108c`
(34,202,286 bytes; clean-tree provenance). The new process-startup slice is
packaging automation, executes no instrumentation methods, and does not qualify
this native original-key path. Its workflow/script configuration checks passed;
actual startup results and original-read qualification remain pending.


## Intel-host comparison stopped before native execution — 10 November

[Run 42746725676](https://github.com/kira-manga/test/actions/runs/42746725676)
retained exact `31023e6d` application/test inputs on `macos-15-intel`. Its emulator
boot completed after 649,050 ms. APK installation then failed with package-service
`Broken pipe (32)` before AOT or instrumentation. **Zero methods started,
completed or passed.** This is unavailable execution due to the environment/install
failure, not another observed Android native-read failure or a performance result.
[Input provenance and exact evidence hashes](intel-host-install-results.json).
The unchanged macOS attempt will not be repeated. The changed-source Linux result is recorded below for the clean `ecc42c63` package.

The runner's failure trap now collects a bounded crash-buffer observation and,
only if absent, the process-exit record for installation failures. This is enabled
only after explicit disposable-emulator confirmation and preserves any earlier
canonical exit record. It changes no APK, test, authority decision or deadline.
Shell/packaging configuration validation passed; no successful install or native
execution is retroactively claimed for the failed comparison.


### Existing-only native key lookup — actual API35 result

Clean source `ecc42c63`, unchanged frozen runtime-test bytes, AOT and the Linux
API35 host were executed in [42748880993](https://github.com/kira-manga/test/actions/runs/42748880993).
Installed/setup readback and actual owned cleanup were observed. The next
independent closed read progressed into schema/row/cell traversal, with the last
retained sample at step 31 (`history-cell-chunk-before-custody`), then the OS
recorded signal 9. **One method started, zero completed/passed.** No traversal-end,
actual-close or re-observation marker, or explicit exclusion cause was retained.
This remains a failed native run; another run's deadline cause is not assigned to it.
[Exact inputs, process exit and evidence hashes](existing-key-lookup-native-results.json).

The identical APK separately passed bounded activity/process startup on API24,
35 and 37. [Startup execution](../android-bounded-startup-20261110/README.md)
contains no instrumentation or setup/ACK acceptance claim. No unchanged native
read repetition is planned without a concrete changed condition.

### Actual API24 x86 architecture comparison

After unchanged native I/O and startup passed on this runtime, the same APK pair
executed `INSTALLATION_ONLY_CONFIRMED_READ_REPEAT` with AOT on actual SDK24/x86:
[42752638428](https://github.com/kira-manga/test/actions/runs/42752638428), artifact
`13734561668`. **One method started, zero completed/passed**; instrumentation
reported `Process crashed.` Native setup/company phases were observed, but this
run retained no Installed/setup-readback event, confirmed owned-cleanup event,
parsed OS exit record or explicit exclusion/deadline cause. The API35 result and
its observation depth are not attributed to this run. [Exact inputs and retained
hashes](legacy-x86-native-results.json). This changed-environment comparison does
not qualify original-history/setup/ACK and will not be repeated unchanged.

### Immutable source-chain verification candidate

The retained native signing owner now reuses only a successful pure signature/
digest verification of its **exact same `SelfOwnedNativeSourceV1` object**. That
class retains immutable signed documents with defensive byte copies. The first
observation, a new parsed source object (even equal bytes), another native owner
or a process restart must verify all three documents independently. A failure
never installs the cache value. Publication follows the existing guard.

This removes repeated public-key verification of invariant bytes from the
repetitive full history traversal; it is not a cache of native or employee
authority. Every invocation still reads the original intent through the actual
namespace check, compares its target, and executes the current environment/work/
journal guard. Journal-state signatures, canonical binding equality, GCM,
signing/storage/pepper metadata and possession proofs, post-use reloads, file
census/pins, complete cell traversal, cleanup and the original unsplit deadline
are unchanged. Imported documents gain no origin/approval from this optimization.
No cached state survives the concrete signing-owner lifetime.

Status at implementation: **compile/package and unchanged native-selector run
pending**. No speedup, successful full read, independent review or acceptance is
claimed. The earlier native failures and all frozen inputs/assertions remain.

## Immutable-source candidate execution — 10 November 2026

Clean source `5b6cefe7ca104a833d224d53b72740bbb3b59f2d` passed Android security
compilation and full retained-signer packaging/fatal lint: **372 tasks, 55 executed**.
[Run 42756872774](https://github.com/kira-manga/test/actions/runs/42756872774),
API35/x86_64 with AOT, used APK SHA-256
`c785cd3bd42ffe6c4da05ebbe88d9ff2a6408bece593055f1e604b87ba8d06e2`
and the unchanged runtime-test APK. **One method started, zero completed/passed**.
The selector observed Installed/original setup readback and actual owned close,
then the next independent schema/row/cell read ended in OS signal 9. No terminal
read marker or explicit exclusion cause was retained. Source verification caching
has no established native performance or complete-read result. Fresh native key,
metadata, currentness, journal/census and original deadlines remain enforced.

[Exact input/result/evidence hashes](immutable-source-native-results.json).
The earlier dispatch `42756828072` had a mistyped source SHA; it was cancelled
before instrumentation and replaced, rather than counted as a production run.
No unchanged repetition is scheduled. Full native read, setup/ACK and independent
review remain open; this failure is not converted into owner acceptance.

## Fixed namespace observation bracket — 10 November 2026

Source `b17b063163173c481b7cc2bc49368c78a8098418` brackets each fixed, synchronous
namespace-continuity operation with fresh installed-app/deadline observations.
This removes nested duplication (**six observations to two**), while keeping
both native ancestry/descriptor/volume passes, full name/snapshot census and
independent standalone acquisition/write observation boundaries. Native key
proofs, signed journal/source checks and the original deadline remain enforced.
Android security compilation and clean signed packaging/fatal lint passed;
[exact package and check metadata](namespace-observation-results.json) are retained.
The unchanged selector ran once on API35/x86_64 with AOT in
[42761046054](https://github.com/kira-manga/test/actions/runs/42761046054).
It observed original setup readback and actual owned close, then native
schema/row/cell stages. The process exited with signal 9, PID 3816:
**one method started, zero completed/passed**. No terminal read marker or explicit
exclusion cause was retained. This does not establish a performance improvement
or a deadline cause; no native performance, full read/setup/ACK or independent
review pass is claimed. The exact failed artifact and evidence hashes are in the
linked result record. No unchanged repetition is warranted.

## Adjacent observation duplication — 10 November 2026

Source `66207b668c763ba8ededefd079e0e7a0bb6788a7` removes a standalone
installed-app observation immediately before a journal intent or namespace
continuity check in three native guard paths. Those same namespace checks
already make fresh observations before and after their native operations.
All actual key metadata/possession, alias, source/binding, post-use and original
deadline checks remain. There is no observation cache or deadline renewal.

Security Android compilation (13 tasks, 3 executed) and clean signed packaging
with fatal lint (372 tasks, 45 executed) passed. The unchanged closed-read selector
was dispatched once in
[42763653305](https://github.com/kira-manga/test/actions/runs/42763653305),
API35/x86_64 with AOT. **One method started, zero completed/passed**.
Original setup readback and actual owned close were observed, followed by
schema/row/cell traversal. PID 4371 then exited with OS reason 2 (`SIGNALED`),
status 9. No terminal read marker or explicit exclusion cause was retained. No
performance improvement or deadline cause is inferred.
[Exact source/package/check metadata](adjacent-observation-results.json).

## Bounded custody-stage observations — 10 November 2026

The timing-only candidate `5b55e0e9`, packaged at clean source `33fc47cd`, passed
assembly/fatal lint (372 tasks, 56 executed). Its one unchanged native selector in
[42767063563](https://github.com/kira-manga/test/actions/runs/42767063563) again
started one method and completed/passed zero. Original setup/readback and owned
close were observed, then traversal ended in signal 9 without a terminal read
marker or retained explicit exclusion cause. [Exact evidence](custody-stage-results.json).

The first four data-currentness calls per owner sampled authenticated-journal
work at 15–26 ms, with namespace/census stages at 0–1 ms. These **early samples** do
not identify the later traversal cost: later repetitive read stages were farther
apart, outside that sampling window. A bounded successor also samples calls
17, 65, 129 and 257, preserving every native check and the original deadline.
No native read or performance pass is claimed.


## Later custody samples — 10 November 2026

[42769899865](https://github.com/kira-manga/test/actions/runs/42769899865), clean
source `8b576383`, ran the unchanged confirmed-read selector on API35/x86_64 with
AOT. **One method started, zero completed/passed**; the OS retained signal 9.
Original setup/readback, owned close and subsequent schema/row/cell traversal were
observed. Sampled journal checks were 13–32 ms and the other sampled custody
stages were 0–3 ms. No terminal read or explicit exclusion cause was retained.
Sparse traversal log intervals span multiple calls and cannot establish individual
call duration. [Exact outcome, samples and evidence hashes](late-custody-stage-results.json).
A bounded reader-local diagnostic now times existing-context, data-custody,
database-pin and active-work stages without changing their checks or deadline.


### Reader-local guard timing — 10 November 2026

The unchanged confirmed-repeat-read selection at `6c1412e8`,
[42772215058](https://github.com/kira-manga/test/actions/runs/42772215058), failed:
**one method started, zero completed/passed**. Original setup/readback and actual
owned close preceded subsequent schema/row/cell traversal. The OS recorded signal
9; no terminal read result or explicit exclusion cause was retained. The cause
is not established by that record.

The reader's sampled data-custody checks took **30–53 ms**; the other sampled
reader guard stages took **0–2 ms**. These are individual sampled guard-stage
observations, unlike intervals between sparse traversal labels.
[Exact observations and retained-output hashes](reader-guard-stage-results.json).
Earlier failures remain unchanged. No native acceptance or performance-improvement
claim is made.


### Synchronous intent observation — 10 November 2026

At `0ef8ab1f`, the native signing and data-key guards return their freshly observed
immutable intent to the immediate synchronous caller. This removes a second
adjacent `intent()` lookup with no intervening key operation or suspension.
The post-use namespace observations, original key metadata/possession checks,
installed-app checks and original shared deadline remain enforced. No intent,
key or custody acceptance is cached across operations.

Clean signed packaging and fatal lint passed: **372 tasks, 55 executed**.
[Package identity and retained output hashes](guarded-intent-package.json).
The unchanged frozen test APK/selector is executing in run `42774981408`;
no native result or performance improvement is claimed yet.


The run completed with **one method started, zero completed/passed**. Its OS exit
record is signal 9; no explicit exclusion cause was retained. Traversal reached
reader-guard observation 1025. Sampled data-custody checks were 19–30 ms, the other
sampled reader stages 0–1 ms. Cross-run sample differences do not establish a general
performance improvement or a successful full read.
[Exact result and retained-output hashes](guarded-intent-results.json).


### Exact immutable binding verification

The next source increment reuses only a previously verified full tuple of original
intent object, public point, canonical binding body and signature. Any changed
object or byte requires full expected-body construction and signature verification.
The single private entry owns immutable defensive copies and is published only
after the fresh native checks return. It stores no decrypted journal revision,
ceremony flag, key handle, currentness, custody or permission.

The actual current encrypted journal envelope is still read, signature-verified,
decrypted and canonically decoded each time. Original-source/current-namespace
validation and native signing/STORAGE/PEPPER metadata and possession checks still
run, including the post-use observations and original shared deadline. This is a
pure immutable-DATA verification optimization; no speed or native-read pass is
claimed before execution. Separate review of this increment remains pending.

## Immutable original-binding verification candidate — 10 November 2026

Source `978cc2fa8c4aad3d70aa63524ef280d6d268dc21` reuses pure canonical/signature
verification only for the same immutable original object and complete matching
public point, body and signature. Every encrypted journal envelope is still
verified/decrypted/decoded; current namespace/app/work, native key metadata,
possession and post-use observations remain. The original shared deadline is
unchanged. No decrypted state, native handle, lifetime or permission is cached.
This change awaits native result and independent review.

Clean signed Android packaging and fatal lint passed: 372 tasks, 56 executed,
316 up-to-date, 9m32s. APK: 34,202,286 bytes, SHA256
`099f21e03cd35431fe298cfba5035adb3d015dafbd584630c6c680dca038c119`.
[Exact package record](immutable-binding-package.json).
The unchanged runtime-test APK (`41c1cb6e…12c9b3`) is paired with this app in
auxiliary snapshot `62d8d77313c8cdd34eaf4e337d283f27a8b2b68e`.
The unchanged repeat-read selector was dispatched as run `42777498691`; no
runtime result or speed improvement is claimed by packaging.

Run `42777498691` completed with **FAILURE**: one method started, zero completed
or passed. Original setup/readback and actual owned close were observed; the
subsequent schema/row/cell traversal reached guard observation 1025, but no terminal
read marker was retained. The OS recorded PID 4070, reason 2/SIGNALED, status 9.
The sampled data-custody guards took 20–31 ms; other sampled stages took 0–2 ms.
No explicit exclusion cause was retained. Signal 9 does not establish its cause,
and these samples do not establish a general performance improvement. The
immutable-binding candidate has therefore **not** solved complete native read.
[Exact outcome, samples and evidence identities](immutable-binding-results.json).
The original shared budget, native checks and frozen selector remain unchanged.
