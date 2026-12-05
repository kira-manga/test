# Android authenticated STOP/RESUME qualification — 9 November 2026

Status: **SOURCE REVIEW + JVM TESTS + ANDROID HARNESS COMPILATION ONLY.**
Native/installed execution is **NOT RUN**. No APSL case, whole workflow, device,
owner or production-readiness claim is made.

Source under review: `dcd3b05682c04c7dcec612879e1fbe7085020bb5`
(`e4a9b15f` + `37342beb` + `24874eaf` + `dcd3b056`).
Frozen supplemental expectations: [EXPECTATIONS.md](EXPECTATIONS.md), committed
before the new tests were written/run (`5617b395`). The inherited APSL v2 design
packet remains at `5d8d96c4` and was not edited. This review is new and independent;
the producer’s evidence was compile-only.

## New focused JVM tests

| Test class | Methods | Result | Boundary |
| --- | ---: | --- | --- |
| `LocalMasterLifecycleIntentSupplementalTest` | 7 | **PASS** | Real production intent codec/store; controlled intent-storage port; ALR-S01–S04 |
| `LocalMasterLifecycleEventCodecTest` | 3 | **PASS** | Real production protected auth-event codec; plaintext only inside test; ALR-S05 |
| `RoomLocalMasterLifecycleServiceTest` | 8 | **PASS** | Real production Room lifecycle service/store/source over schema-7 SQLite with a controlled peer and synthetic writer-frame seed; ALR-S06/S07 |
| **Total** | **18** | **0 failed, 0 skipped** | Controlled ports are named controlled; not native, device or admitted RPC |

The Room service fixture uses the real schema-v7 owned Room database and production
protected codecs. Because the owned schema guards require an original writer frame
and a native history owner, the TEST fixture inserts its explicit synthetic rows with
the guards lifted, restores every guard, and installs one explicit synthetic frame row
before the real service/store writes. The service, transaction, authorization, codec
and canonical event insert are production code; the frame/peer/storage/principal
inputs are controlled test ports. No native master was started.

Android runtime wiring changes (test-only):

- `ApslFixturePlan` adds the explicit synthetic `MASTER_LIFECYCLE`/`ADMINISTER`
  grant to the first actor; it is not inherited from setup, cashier or UI state.
- `ApslServiceDriver` now invokes `authenticateAndStopLocalMaster` and
  `authenticateAndResumeLocalMaster`; it no longer calls
  `requestRetirement(intentional = true)` to create STOP.
- `STOP_RESUME` / `LOCK_BACKGROUND_REOPEN` / `STOP_CLOSE_ACCOUNTING` wire wrong-password
  STOP denial, authenticated STOP, durable-STOP refusal, wrong-password RESUME denial,
  authenticated same-original RESUME, repeat-stop/repeat-resume refusal and cached
  retirement observation. No native run was performed.

## Commands (JDK 21)

From `apps/pos`, the affected Gradle tasks were:

```sh
./gradlew --no-daemon --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process \
  :adapters:app-gateway:jvmTest --tests '*LocalMasterLifecycleIntentSupplementalTest' \
  :core:database:jvmTest --tests '*LocalMasterLifecycleEventCodecTest' \
  --tests '*RoomLocalMasterLifecycleServiceTest' \
  :apps:android-runtime-tests:compileLocalTestingKotlin --console=plain
```

Final results: app-gateway **7/7**, database **11/11**, Android runtime harness
compilation **BUILD SUCCESSFUL**. Earlier focused runs failed on a wrong frozen test
vector and then on test-fixture access/frame setup; those failures are preserved in
Gradle test-result XML and were corrected in the test harness only.

Test-only build change: `apps/pos/core/database/build.gradle.kts` adds a
`compileTestKotlinJvm` friend path to `:core:security` so the database test can
construct the production internal coordinate value. It does not add a production
dependency, provider or runtime path.

## Source review

Verified in current sources:

- `RoomLocalMasterLifecycleService` authenticates the current employee/peer, reads
  current account/session/admission/policy facts inside `store.transaction`, evaluates
  `MASTER_LIFECYCLE`/`ADMINISTER` with the full-twelve request digest/operation ID and
  writes the immutable lifecycle event in the same concrete `localSecurityLane`/store
  transaction used by session revocation. It rechecks the peer after the commit.
- `LocalAuthEvent`/`LocalMasterLifecycleAudit` are immutable, separately profiled
  (`ukkera.local-master-lifecycle-event/v1`), and bind action, installation, coordinates
  digest, request digest, policy revision, actor/session and account revision. Replay
  requires exact scope/kind/installation/actor/action/coordinates/request identity.
- The coordinator force-retains a canonical intent (request ID, action, all twelve
  coordinates, both digests) before pre-start authentication/owner dispatch. A retained
  non-terminal intent is reused exactly; terminal clearing is bound to an observed
  terminal launch projection; unresolved/foreign/different-action records fail closed.
- RESUME requires a durable STOP, uses the real installation-only owner, commits the
  audit, requires STOP to remain current, closes the held owner successfully, forces
  and reads back RUN, then clears the intent and only then reopens/publishes the same
  original.
- Ordinary service destruction, `ACTION_RETIRE_SETUP`, binder `retireSetup()` and
  non-intentional coordinator retirement pass `intentional=false`; only the
  authenticated UI ingress reaches intentional retirement.
- `AndroidSelfOwnedMasterService.quiesceAndClose()` retains one cached completion and a
  second observer joins it. The lifecycle authentication slot is released in `finally`.
- `RuntimeHistoryScanner`’s ROLE_TRANSITION lane joins the exact twelve-coordinate/
  request/action digest, operator, purpose tag, intent request/actor/digest and requires
  no operation ID/resources.

## Independent source findings at `dcd3b056`

These findings preserve the reviewed revision. Later source corrections are recorded
separately below; they do not change the original review or test expectations.

1. **Authorization refusal is collapsed to `Unavailable`.** `RoomLocalMasterLifecycleService.kt:168-177`
   catches `RoomCurrentLocalAuthorizationDenied` and returns the caller-supplied
   `unavailable` value. No production path returns `Denied(NOT_AUTHORIZED)` (or
   `SERVICE_BUSY`); the UI maps the denial to `NATIVE_UNAVAILABLE` instead of
   `ORIGINAL_ACTION_REQUIRED`. The effect is still fail-closed and appends no event.
2. **The public coordinator still exposes a STOP/retirement bypass.**
   `LocalSetupCoordinator.kt:3467-3474` lets any same-process caller invoke
   `requestRetirement(intentional = true)`, which writes the launch STOP before checking
   the cached retirement. The production authenticated STOP is the only in-tree caller
   at line 400, and the tests no longer use the bypass, but the public API is not
   proof-carrying. Make it internal/private or require an authenticated intent proof.
3. **STOP accepts a `Committed` receipt without exact binding checks.**
   `LocalSetupCoordinator.kt:398-405` does not verify `receipt.action`, `eventId`,
   installation, coordinates digest or request digest before writing STOP/retiring.
   RESUME at lines 470-475 checks action/installation/coordinates but not eventId or
   request digest. The current trusted service constructs these correctly, but a stale
   or defective port could redirect a STOP/RUN transition.
4. **Repeat intentional retirement is not a pure observer.**
   `LocalSetupCoordinator.kt:3471-3481` rewrites STOP before returning the cached
   `retirement`; if that rewrite fails, it returns a fresh failed `CompletableDeferred`
   instead of the cached completion. The one-close cache is preserved, but repeat-stop
   semantics are not exactly observational.
5. **Interrupted lifecycle-intent writes have no authorized settlement.**
   `AndroidLocalMasterLifecycleIntentStorage` refuses `.new`/`.bak` remnants and
   `LocalMasterLifecycleIntentStore.clear()` verifies absence. A crash during the first
   atomic write can therefore leave a permanently `Unresolved` namespace with no
   supported reconcile/clear route. This is fail-closed, not an accepting default.
6. **STOP has no durable original-coordinate binding.** `LocalMasterLaunchRecord`’s STOP
   record is only the profile plus `STOP`; resume derives the “same original” from the
   current existing-only native target before creating the full-twelve intent. The fresh
   single-original test does not exercise multiple reachable originals. This is a
   residual same-original discrimination limit, not a proven cross-original exploit.
7. **Scanner actor/session and policy-revision joins are incomplete.**
   `RuntimeHistoryScanner.kt:368-378` checks the exact original/request/action digests,
   operator ID, purpose and intent request/actor/digest. It requires `sessionId` and
   `policyRevision` to be non-null but does not join them to the account/session or
   policy lineage. A protected self-consistent lifecycle row with an unrelated session
   ID or policy revision is not rejected by this lane. Protected AEAD/custody remains a
   prerequisite.
8. **The event codec is not the semantic action validator.**
   `LocalAuthenticationCodec` round-trips a lifecycle event by canonical bytes and
   profile/kind, but does not recompute the action/request digest. A self-consistent
   action mutation (with matching audit/request digest fields) is rejected by the
   service replay and the scanner, not by `decodeEvent` alone. This is defense-in-depth,
   not a normal write-path bypass.

## Limits

No native/Android run, installed APK, OS force-stop/process death/shutdown, physical
phone/tablet, admitted C11/RPC client, real Master, LCR-R1/R2 sale arithmetic, native
close attempt/confirmation count, whole APSL-001/003/004/009/010/011 case or owner
acceptance is claimed. The scanner and coordinator close-before-RUN ordering are
source-reviewed, not executed by these JVM tests. APSL BQ-06 now has a compiled
authority surface, but its decision/qualification still requires native execution.

## Integration check at `979ac34d`

The integrated source adds four corrections to the reviewed lifecycle paths:

- Public `requestRetirement(intentional = true)` refuses a new intentional retirement.
  Only the private path reached after authenticated STOP can retain STOP. Existing
  retirement observers receive the cached completion before any write is considered.
- STOP and RESUME compare the returned event/request ID, action, installation,
  coordinates digest and request digest with the retained exact-original intent.
- The private STOP path rechecks the retained native target binding before writing
  the launch projection.
- A current-authorization refusal returns `Denied(NOT_AUTHORIZED)` for apply and
  lookup instead of a generic unavailable result.

The same 18 independently authored JVM methods were rerun at `979ac34d`: **18 passed,
0 failures, 0 errors, 0 skipped**. The integrated Android runtime harness compiled
successfully. This is a rerun of the existing 18 methods, not 18 additional tests.
Independent regression coverage of the new retirement/receipt checks is recorded in
the ALR2 supplement below.

Interrupted lifecycle-intent writes, durable STOP-to-original binding and historical
session/account/policy joins remain implementation findings. The codec boundary in
finding 8 remains as described. Native/device/Apple/P1 execution is **NOT RUN**.

The APSL v2 packet at `5d8d96c4` identifies itself as **CONDITIONAL DESIGN v2 — NOT
FROZEN** and is not an ancestor of this integration. It is an external design input,
not a frozen or accepted whole-case oracle. The separately frozen supplemental
expectations support only the bounded source/JVM checks named above.

## ALR2 retirement/receipt supplement at `979ac34d`

The narrow supplement [EXPECTATIONS-V2.md](EXPECTATIONS-V2.md) (`ALR2-v1`) was frozen
at `cbdec621` before the new regressions were written or run. It is separately
versioned from `ALR-S01`–`ALR-S10` and does not replace them. Regression commit:
`5d6540a7`. No production source was changed by this work.

| Test class | Methods | Result | Boundary |
| --- | ---: | --- | --- |
| `LocalSetupLifecycleRetirementTest` | 7 | **PASS** | Real production coordinator, launch record and lifecycle-intent store; controlled native target/material, lifecycle-master and receipt ports |
| `RoomLocalMasterLifecycleDenialTest` | 3 | **PASS** | Real production Room lifecycle service/store/source over schema-7 SQLite; controlled current peer/issuer facts |
| **New total** | **10** | **0 failed, 0 skipped** | Controlled ports are named controlled; not native, device or admitted RPC |

The coordinator methods cover:

- unauthorized public `requestRetirement(intentional = true)` refusal with no launch
  write, intent, retirement callback, withdrawal or master close;
- cached completion identity and observational stability for repeated intentional and
  non-intentional observers, with one close/withdrawal and no `STOP` write;
- exact authenticated STOP acceptance plus five single-field receipt mismatches
  (event/request identity, action, installation, coordinates digest, request digest),
  each leaving `STOP` unwritten, the intent retained and no retirement;
- exact authenticated RESUME acceptance plus the same five mismatches, each closing the
  pre-start owner while leaving durable `STOP`, the intent and no `RUN`/master open;
- coordinator mapping of `Denied(NOT_AUTHORIZED)` to `ORIGINAL_ACTION_REQUIRED` with no
  `STOP`, intent clear, retirement or close.

The Room methods exercise an absent lifecycle grant, a current policy that replaces the
grant, and a revoked employee session. Apply and lookup both return
`Denied(NOT_AUTHORIZED)`; no lifecycle event row is appended.

Final focused command from `apps/pos` (JDK 21):

```sh
./gradlew --no-daemon --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process \
  '-Dorg.gradle.jvmargs=-Xmx1536m -XX:MaxMetaspaceSize=768m' \
  :adapters:app-gateway:jvmTest --tests '*LocalSetupLifecycleRetirementTest' \
  :core:database:jvmTest --tests '*RoomLocalMasterLifecycleDenialTest' \
  :apps:android-runtime-tests:compileLocalTestingKotlin --console=plain
```

Result: `BUILD SUCCESSFUL`; app-gateway **7/7**, database **3/3**, Android runtime-test
harness compilation successful. The predecessor 18 methods were not rerun by this
supplement; their recorded result above remains the predecessor evidence. Two earlier
harness attempts failed only in test wiring (private nested controlled-services
visibility, then the locked presentation after automatic reopen); both were corrected
in the test harness with no production change, and the Gradle XML evidence is retained
locally.

Review conclusion for this narrow scope: the four corrections at `979ac34d` are present
and the new regressions pass. Original findings 5–7 (interrupted intent settlement,
durable STOP-to-original binding, scanner history joins) remain unchanged and are not
implemented or qualified here; finding 8 (codec semantic validation) also remains.
A source-review note outside the frozen tests: if a concurrent non-intentional
retirement begins while authenticated STOP is awaiting its receipt, `continueWork()`
returns before `beginRetirement`, so the committed audit can temporarily lack the
launch `STOP` projection while the retained STOP intent remains for retry. This is
fail-closed and not a new authority or cross-original result; it is recorded for the
producer's lifecycle-settlement work, not approved as part of E3-006.

No native/Android run, installed APK, OS force-stop/process death/shutdown, physical
phone/tablet, admitted RPC client, real Master, native close attempt/confirmation count,
whole APSL case or owner acceptance is claimed. The exact-path coordinator methods are
controlled-port logic checks; they are not native engine or device evidence.
