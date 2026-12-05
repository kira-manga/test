# Foundation launch-intent v2 — controlled JVM qualification

**Task:** [#66](https://github.com/ukkera/kmp-apps/issues/66) under
[#3](https://github.com/ukkera/kmp-apps/issues/3).
**Frozen oracle:** immutable v2 at `6b6f9e2ba66ae62d986f619a276003a27dbca18e`
plus [errata v1](https://github.com/ukkera/kmp-apps/blob/dfb0349d51359880988b4fbe02356db3ef9fdb52/qa/pos/designs/foundation-launch-intent-v2-errata-v1/README.md),
merged through [#69](https://github.com/ukkera/kmp-apps/pull/69) at base
`4af7f1d2206cf2aa42e33a815824798ff8d3f5d1`.
**Tested source:** `e8bfdefdc7ba60d4977b13322c64e5c7a5ac0a88` (final test-source commit).
**Result:** **62/62 new JUnit tests passed; 1/1 unchanged STOP regression passed;
0 failures, 0 errors, 0 skips.** Android production compilation passed.
This is controlled-policy evidence only. Native storage, device, owner and
product acceptance remain separate and pending.

## 1. Scope

The fixture binds all 60 effective case definitions to the real production
`LocalMasterLaunchRecord` and a controlled `LocalMasterLaunchStorage`:

- 28 read/classification cases;
- 6 running-match cases;
- 23 explicit-retention cases;
- 3 single-object concurrency cases.

The effective union replaces historical `FLI2-CONC-002`/`CS-002` with
`FLI2E-CONC-001`/`CS-002-CORRECTED`. The historical definition stays unchanged in
the v2 files and is not executed as an oracle.

The fixture reconstructs and validates the effective corpus from the frozen
builder registry:

| Item | Effective count |
|---|---:|
| Inherited v2 records | 114 |
| Added duplicate-value records | 12 |
| Effective records | 126 |
| Coordinate vectors | 15 |
| Matching comparisons | 21 |
| Retention scenarios | 31 (13 success, 18 non-success) |
| Effective concurrency scenarios | 3 (`CS-001`, `CS-003`, `CS-002-CORRECTED`) |
| Effective case definitions | 60 |

No production source was changed. `LocalMasterLaunchRecord.kt`, its public API,
the compatible V1 bytes, the frozen files, build configuration and existing tests
remain unchanged.

## 2. Commands and environment

Environment used: Linux x86-64, JDK 21.0.12, configured Android SDK
(`compileSdk = 37`, `minSdk = 24`), Gradle wrapper 9.7.0. The fixture is a JVM
test and does not run on a phone.

From `apps/pos`:

```sh
./gradlew :adapters:app-gateway:jvmTest --rerun \
  --tests com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordIndependentPolicyTest \
  --tests com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordV2QualificationTest \
  --console=plain --no-daemon

./gradlew :adapters:app-gateway:compileAndroidMain --rerun --console=plain --no-daemon
```

The JVM command forces the test task to execute with `--rerun`; dependencies use
ordinary Gradle caching. The Android command forces the gateway production
compilation with `--rerun` and reuses completed prerequisites. The successful invocation also used a local
JVM heap override, as described below. No generated output or historical
evidence needed to be deleted. Use the unmodified production source; the temporary
negative control described below is verification evidence, not part of the
runnable fixture.

## 3. Actual results

| Class | Tests | Failures | Errors | Skips |
|---|---:|---:|---:|---:|
| `LocalMasterLaunchRecordV2QualificationTest` | 62 | 0 | 0 | 0 |
| `LocalMasterLaunchRecordIndependentPolicyTest` | 1 | 0 | 0 | 0 |
| **Total** | **63** | **0** | **0** | **0** |

The 62 new methods comprise the 60 effective case methods plus two
fixture-integrity checks. A case method may execute several frozen variants; the
counts above are JUnit methods, not record counts.

Pass criteria are all of the following: both classes run with the exact counts
above, zero failures/errors/skips; every frozen classification, write/verification
count, attempted/final byte sequence, event trace and matching comparison agrees;
all 126 record lengths/hashes and fixture references resolve; and
`compileAndroidMain` succeeds. A missing fixture, any assertion failure, an
unexpected classification or retention outcome, an interleaving/retry/extra
write, a skipped case or an Android compilation error is a failure. There are no
skipped cases in this fixture.

Android production compilation completed successfully:

```text
> Task :adapters:app-gateway:compileAndroidMain
BUILD SUCCESSFUL
```

The compiler emitted existing warnings in unrelated gateway sources; there were
no compilation errors. No Android test, emulator, simulator or physical-device run
was performed.

### 3.1 Build recovery

An earlier `compileAndroidMain --rerun-tasks` attempt stopped during dependency
compilation because the Gradle daemon exhausted its heap and began GC thrashing.
It reported no source compilation error. The final focused invocation used a
larger local JVM heap, reused completed prerequisite outputs and forced the
gateway compiler to execute. No production source or committed build setting
changed. The failed attempt and exact local invocation are retained in local
verification records.

### 3.2 Final concurrency observations

Each concurrency case ran two controlled trials, one per caller order. The first
caller reached write ordinal 1 and paused outside the storage double's mutex.
Before releasing it, the harness positively observed the second caller blocked
inside the real record by that first caller. It then checked the actual storage
trace, both invocation results and final bytes. A start signal or elapsed timeout
alone cannot satisfy this contention check.

| Case | Trials | Actual observation |
|---|---:|---|
| `FLI2-CONC-001` | 2 | STOP pair then RUN-A pair once; RUN-A pair then STOP pair once. Both callers succeeded in both trials; final bytes matched the last pair. |
| `FLI2-CONC-003` | 2 | RUN-A pair then RUN-B pair once; reverse order once. Both callers succeeded; final bytes and matching agreed with the last pair. |
| `FLI2E-CONC-001` | 2 | `ORD-01` and `ORD-02` once each. Each had a failed first write before bytes, a successful second write and one verification; final bytes matched the successful caller. |

Both corrected failure assignments were executed. Assignment names came from the
actual first write attempt and event trace, rather than an assumption about
submission order.

A separate temporary negative control removed only the two retention operations'
outer record locks, leaving `read()` locking intact. All three targeted
concurrency tests failed with the direct assertion that a second write entered
storage while the first transition was paused (`W=2`, expected `W=1`); there were
zero errors or skips. The production file was restored byte-for-byte before the
final 63-test run. This demonstrates detection of that specific missing-lock
fault, not exhaustive proof against every possible concurrency defect.

## 4. Complete effective case binding

The executable method names are the public JUnit methods in
`LocalMasterLaunchRecordV2QualificationTest`. Every row below passed against the
real record. `F:` is a frozen record, `V:` a frozen coordinate vector, `S:` a
storage scene and `RS-*`/`CS-*` the frozen retention/concurrency scenarios.

### 4.1 Read and classification (28)

| Case | Executable method | Frozen inputs | Actual observation |
|---|---|---|---|
| `FLI2-READ-001` | `fli2Read001ObservedMissingIsAbsent` | `S:OBSERVED-MISSING` | Absent; one read; no write/create; remains absent. |
| `FLI2-READ-002` | `fli2Read002ValidStop` | `F:STOP-VALID` | Stop; no write; bytes unchanged. |
| `FLI2-READ-003` | `fli2Read003ValidRunA` | `F:RUN-A-VALID`, `V:V-A` | Run; exact V-A match; no write. |
| `FLI2-READ-004` | `fli2Read004ReversedRunB` | `F:RUN-B-REVERSED-VALID`, `V:V-B-REVERSED` | Run; exact V-B match; V-A false; no write. |
| `FLI2-READ-005` | `fli2Read005ReadExceptionIsUnresolvedNotAbsent` | `S:THROW-READ` | Unresolved, not Absent; one read; no write. |
| `FLI2-READ-006` | `fli2Read006EmptyIsUnresolved` | `F:EMPTY` | Unresolved; no write; bytes unchanged. |
| `FLI2-READ-007` | `fli2Read007MalformedUtf8` | `UTF8-01`…`UTF8-05` | All five Unresolved; no write; bytes unchanged. |
| `FLI2-READ-008` | `fli2Read008BomNulAndValidNonAscii` | BOM, two NUL, valid non-ASCII disposition | All four Unresolved; no write. |
| `FLI2-READ-009` | `fli2Read009CrLfAndCrOnly` | CRLF, CR-only | Both Unresolved; no write. |
| `FLI2-READ-010` | `fli2Read010MissingFinalLf` | STOP/RUN without final LF | Both Unresolved; no write. |
| `FLI2-READ-011` | `fli2Read011ExtraFinalLf` | STOP/RUN with extra final LF | Both Unresolved; no write. |
| `FLI2-READ-012` | `fli2Read012ExtraAndBlankFields` | extra STOP field, extra RUN UUID, blank line | All three Unresolved; no write. |
| `FLI2-READ-013` | `fli2Read013UnknownVersion` | `v0`, `v2` | Both Unresolved; no write. |
| `FLI2-READ-014` | `fli2Read014UnknownDisposition` | `HALT`, `START` | Both Unresolved; no write. |
| `FLI2-READ-015` | `fli2Read015CaseChanges` | header uppercase, STOP lowercase, RUN lowercase | All three Unresolved; no write. |
| `FLI2-READ-016` | `fli2Read016WhitespaceChanges` | five header/disposition space variants | All five Unresolved; no write. |
| `FLI2-READ-017` | `fli2Read017HeaderOnly` | `F:HEADER-ONLY` | Unresolved; no write. |
| `FLI2-READ-018` | `fli2Read018UppercaseCoordinateInEveryPosition` | 12 uppercase-position records | All 12 Unresolved; no write; bytes unchanged. |
| `FLI2-READ-019` | `fli2Read019LeadingSpaceCoordinateInEveryPosition` | 12 leading-space-position records | All 12 Unresolved; no write. |
| `FLI2-READ-020` | `fli2Read020TrailingSpaceCoordinateInEveryPosition` | 12 trailing-space-position records | All 12 Unresolved; no write. |
| `FLI2-READ-021` | `fli2Read021NonCanonicalUuidForms` | six non-canonical UUID forms | All six Unresolved; no write. |
| `FLI2-READ-022` | `fli2Read022MissingCoordinateInEveryPosition` | 12 missing-field records | All 12 Unresolved; no write. |
| `FLI2-READ-023` | `fli2Read023DuplicateFieldLineInPlace` | 12 thirteen-field in-place duplicates | All 12 Unresolved; no write. |
| `FLI2-READ-024` | `fli2Read024AppendedDuplicateFieldLine` | two appended-field records | Both Unresolved; no write. |
| `FLI2-READ-025` | `fli2Read025SizeBoundaries` | 1023, 1024, 1025 and 1 MiB inputs | All four Unresolved; no write; bytes unchanged. |
| `FLI2-READ-026` | `fli2Read026MixedNoRepairAndAbsent` | STOP, RUN-A, truncated STOP, observed missing | Stop, Run(V-A), Unresolved, Absent respectively; every read had zero writes and unchanged/absent bytes. |
| `FLI2-READ-027` | `fli2Read027CurrentReadAfterStorageChanges` | RUN-A → RUN-B → STOP on one record object | Run(V-A), Run(V-B), Stop in order; 3 reads; zero writes; no stale value. |
| `FLI2E-READ-001` | `fli2eRead001ExactTwelveFieldDuplicateValues` | `DUP-VALUE-DEST-01`…`-12` | All 12 Unresolved; 12 reads; zero writes; bytes unchanged; no matches call on an Unresolved read. |

### 4.2 Running match (6)

| Case | Executable method | Frozen inputs | Actual observation |
|---|---|---|---|
| `FLI2-MATCH-001` | `fli2Match001ExactVectorComparisons` | `F:RUN-A-VALID`; all 15 matching expectations | All 15 true/false comparisons as frozen; zero writes. |
| `FLI2-MATCH-002` | `fli2Match002EveryCoordinateDeltaIsFalse` | `V:V-DELTA-01`…`-12` | Every one-coordinate delta false; zero writes; bytes unchanged. |
| `FLI2-MATCH-003` | `fli2Match003ReversedVectorComparisons` | `F:RUN-B-REVERSED-VALID`; 3 expectations | V-B true, V-A and swap false; zero writes. |
| `FLI2-MATCH-004` | `fli2Match004ChangingStorageObservations` | RUN-A then RUN-B on one record object | A/true, B/true, A against B false; zero writes. |
| `FLI2-MATCH-005` | `fli2Match005SwapPermutation` | RUN-A then RUN-SWAP on one record object | A: swap false/A true; swap: swap true/A false/B false; zero writes. |
| `FLI2-MATCH-006` | `fli2Match006ReturnToPreviousVectorUsesCurrentValue` | RUN-A → RUN-B → RUN-A on one record object | true, false, true; 3 current reads; zero writes. |

The three `matching[]` tables total 21 comparisons (15 + 3 + 3), all executed.

### 4.3 Explicit retention (23)

| Case | Executable method | Frozen scenarios | Actual observation |
|---|---|---|---|
| `FLI2-RETAIN-001` | `fli2Retain001AbsentToStop` | `RS-001` | Success after exact STOP write and verification; final Stop. |
| `FLI2-RETAIN-002` | `fli2Retain002RunAToStop` | `RS-002` | Success; old RUN replaced; final Stop. |
| `FLI2-RETAIN-003` | `fli2Retain003IdempotentStop` | `RS-003` | Success; exact STOP rewritten and verified. |
| `FLI2-RETAIN-004` | `fli2Retain004InvalidToStop` | `RS-004`, `RS-010`, `RS-029` | All success; exact STOP; invalid/oversized bytes replaced only by explicit retention. |
| `FLI2-RETAIN-005` | `fli2Retain005AbsentToRunA` | `RS-005` | Success; exact 478-byte RUN-A; final Run A. |
| `FLI2-RETAIN-006` | `fli2Retain006RunAToRunB` | `RS-006` | Success; exact RUN-B; final B; A false. |
| `FLI2-RETAIN-007` | `fli2Retain007StopToRunA` | `RS-007` | Success; exact RUN-A; final Run A. |
| `FLI2-RETAIN-008` | `fli2Retain008InvalidToRunA` | `RS-008`, `RS-030`, `RS-031` | All success; exact RUN-A over invalid/oversized/truncated bytes. |
| `FLI2-RETAIN-009` | `fli2Retain009IdempotentRunA` | `RS-009` | Success; exact RUN-A rewritten and verified. |
| `FLI2-RETAIN-010` | `fli2Retain010WriteThrowsBeforeBytes` | `RS-011`, `RS-012` | Both non-success; one write, zero verifications; old RUN or absence remains; no retry. |
| `FLI2-RETAIN-011` | `fli2Retain011WriteThrowsAfterPartialPrefix` | `RS-013`…`RS-018` | All non-success; one write, zero verifications; modeled partial prefix remains; later read Unresolved. |
| `FLI2-RETAIN-012` | `fli2Retain012WriteThrowsAfterFullBytes` | `RS-019`, `RS-020` | Both non-success; one write, zero verifications; full STOP/RUN bytes may remain but no success. |
| `FLI2-RETAIN-013` | `fli2Retain013VerificationObservedMissing` | `RS-021` | Non-success; one write, one verification; modeled STOP remains; later read Stop. |
| `FLI2-RETAIN-014` | `fli2Retain014VerificationReturnsOldRun` | `RS-022` | Non-success; one write, one verification returning old RUN-A; modeled STOP remains; later read Stop. |
| `FLI2-RETAIN-015` | `fli2Retain015VerificationTruncated` | `RS-023` | Non-success; verification returned truncated STOP; modeled STOP remains. |
| `FLI2-RETAIN-016` | `fli2Retain016VerificationReturnsOtherRun` | `RS-024` | Non-success; verification returned RUN-B for intended RUN-A; modeled RUN-A remains. |
| `FLI2-RETAIN-017` | `fli2Retain017VerificationThrows` | `RS-025` | Non-success; one write, one throwing verification; modeled RUN-A remains. |
| `FLI2-RETAIN-018` | `fli2Retain018VerificationWrongDispositionOversizeAndCase` | `RS-026`, `RS-027`, `RS-028` | All non-success; wrong STOP, 1 MiB and uppercase verification responses; modeled RUN-A remains. |
| `FLI2-RETAIN-019` | `fli2Retain019FailureMatrixHasNoRetryOrExtraWrite` | `RS-011`…`RS-028` | Every operation non-success; exactly one write attempt; verification count 0 for write failures and 1 for verification failures; no retry/repair/extra write. |
| `FLI2-RETAIN-020` | `fli2Retain020SuccessRequiresVerification` | `RS-001`, `RS-005` | Both success only with trace `W(intended)` then `V(intended)`; normal write alone is not success. |
| `FLI2-RETAIN-021` | `fli2Retain021ExactRetainedBytes` | `RS-001`, `RS-005`, `RS-006` | Written bytes exact 35-byte STOP / 478-byte RUN fixtures; no BOM/case/trim/extra newline. |
| `FLI2-RETAIN-022` | `fli2Retain022ReadThenExplicitStopThenRead` | `RS-010` | First read Unresolved without repair; `retainStop()` wrote/verified STOP; independent third read Stop. |
| `FLI2-RETAIN-023` | `fli2Retain023OldOrFullBytesNeverReportSuccess` | `RS-011`, `RS-013`, `RS-014`, `RS-019`, `RS-022` | All non-success despite surviving old RUN or full STOP bytes; no rollback claim. |

For every retention scenario the test also asserts the attempted bytes, write and
verification counts, modeled final bytes and one independent later observation.
The later observation is not counted as retention verification.

### 4.4 Single-object concurrency (3)

| Case | Executable method | Frozen scenario | Actual observation |
|---|---|---|---|
| `FLI2-CONC-001` | `fli2Conc001BothSuccessSerializedTransitions` | `S:CS-001` | 2/2 both success; both non-interleaved pair orders executed; final state matched the last completed pair. |
| `FLI2-CONC-003` | `fli2Conc003TwoRunningVectorsSerialized` | `S:CS-003` | 2/2 both success; both pair orders executed; final bytes and matching matched the last completed pair. |
| `FLI2E-CONC-001` | `fli2eConc001FirstWriteOrdinalFaultReleasesQueuedInvocation` | `S:CS-002-CORRECTED` | 2/2 exactly one success/one failure, W=2/V=1, failed write before bytes, later verification exact; final state matched the successful caller. Both ORD-01 and ORD-02 executed (see §3.2). |

## 5. Synchronization and storage double

`ControlledLaunchStorage` provides caller-owned byte copies, observed absence,
read exceptions, one write fault, injected verification responses, write/read
counts and transition traces. Its mutex protects only its own bookkeeping and
byte snapshot per call. It deliberately does **not** hold a lock across a
record's write-and-verification or serialize the record transitions being
tested.

Each concurrency trial uses:

- a first-write latch and release gate, invoked after individual storage
  bookkeeping has released its mutex, including the before-bytes failure path;
- a second invocation on a separate worker while the first remains paused;
- JVM `ThreadMXBean` evidence that the second worker is waiting or blocked
  inside `LocalMasterLaunchRecord` on a lock owned by the first worker;
- assertions that no second write, read or completed invocation has escaped
  during that pause;
- bounded latch/future/termination timeouts as failure guards, plus `finally`
  release, shutdown and join on every path.

The storage double does not wait for the second writer, hold its mutex across
write and verification, or otherwise supply record serialization. Missing
production locking lets the second writer enter and fails the test directly.
After positive contention is observed, releasing the first writer permits the
record's normal success or injected failure to release the queued caller. Final
trace assertions still require each complete write/verification transition.

This JVM harness relies on observable JVM lock ownership, covering both intrinsic
monitors and ownable synchronizers without accessing a private lock field or
requiring a particular lock class. A future synchronization mechanism whose
ownership the JVM cannot report would require a harness adaptation; this check
fails explicitly rather than treating the absence of evidence as a pass. These
are single-object JVM observations, not native or cross-process atomicity.

## 6. Fixture integrity checks

The two additional tests are fixture setup/static checks, not runtime cases:

- `frozenCorpusReconstructsAllEffectiveRecordsAndReferences` rebuilds all 126
  records from the frozen builder rules and checks every declared length and
  SHA-256, plus the 15/21/31/60 inventory and reference closure. It also proves
  all non-partial inherited records are read by a read/match case and the six
  partial-write records are exercised by retention.
- `frozenDuplicateValuePlanCoversEveryDestinationPosition` checks all twelve
  `DUP-VALUE-DEST-*` records: 478 bytes, exact hash, twelve canonical lowercase
  UUID fields, one changed destination, one duplicate pair, eleven distinct
  values and the frozen `donor(d) = (d mod 12) + 1` rule.

Fixture construction is not a production parser result; every runtime
classification above still comes from the real `LocalMasterLaunchRecord.read()`.

## 7. Limitations and explicitly unrun work

- Controlled storage cannot prove native force/fsync, atomic replacement, key
  custody, truthful adapter durability, process death, OS restart or service
  lifetime.
- The test uses the real shared record but no native file/Room implementation,
  setup coordinator flow, ACK, login, employee/session/device/policy authority,
  protected-command admission or LAN path. Reading/matching RUN grants no
  authority.
- No Android host test, emulator, simulator or physical-device execution was
  performed. Android production compilation is not an installed run.
- No iPhone, iPad, Windows or macOS build/runtime result. Apple native runs
  require a real macOS/Xcode toolchain and remain unrun.
- No Android/iOS/Desktop native STOP, reopen or owner-acceptance result. Those
  remain pending in [#67](https://github.com/ukkera/kmp-apps/issues/67),
  [#61](https://github.com/ukkera/kmp-apps/issues/61) and
  [#63](https://github.com/ukkera/kmp-apps/issues/63).
- No whole LCR-004 or ALCR-027 pass, Epic completion, product readiness,
  deployment, release or central authorization is claimed. Bounded task
  development/verification status is tracked in #66; owner acceptance is separate.
- No GitHub Actions workflow was run. No frozen file, production API or
  historical evidence was modified.

## 8. Owner run report

On a suitable development computer, run the two commands in §2 and report:

```text
Build/source revision:
Command(s):
JVM tests: LocalMasterLaunchRecordV2QualificationTest ___/62 passed, __ failures, __ errors, __ skips
JVM regression: LocalMasterLaunchRecordIndependentPolicyTest ___/1 passed
Android production compilation: PASS / FAIL
First redacted failing test (if any):
Case/record/scenario/trial from the assertion message:
Notes/limitations:
```

A passing controlled run means each effective frozen case was bound to the real
shared record and the specified controlled observations passed. It is not native,
platform, device or owner acceptance.
