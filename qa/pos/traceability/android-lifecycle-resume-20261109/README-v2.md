# Android lifecycle storage/binding/history — supplemental review v2

Status: **SOURCE REVIEW + JVM TESTS + ANDROID HARNESS COMPILATION ONLY.**
Native/installed execution is **NOT RUN**. No APSL case, whole workflow, device,
owner or production-readiness claim is made.

Source under review: `a0344127` (root correction on `d44fad6a` / source `fd464601`)
against inherited `51371e9e`. Frozen supplement:
[EXPECTATIONS-RECOVERY-V2.md](EXPECTATIONS-RECOVERY-V2.md), committed before test wiring at
`ddc8793b`. This review covers only the storage/binding/history delta; the 18 v1
JVM methods are being rerun separately at `a0344127` and are not claimed here as new
coverage.

## Test commits

| Commit | Content |
| --- | --- |
| `ddc8793b` | Frozen supplemental expectations v2 (no test code) |
| `5b31f8cd` | Predecessor intent-fixture recovery boundary; exact tree-equivalent fixture change to root `4ef4b35b`, no assertion or expected outcome changed |
| `7e04cd46` | New recovery/binding store, evidence-codec, and historical-Boolean tests |

## New focused JVM tests

| Test class | New methods | Result | Boundary |
| --- | ---: | --- | --- |
| `LocalMasterLifecycleRecoveryV2Test` | 6 | **PASS** | Real production intent codec/store; controlled storage namespace port; ALR2-S01–S03 |
| `RuntimeMasterLifecycleEvidenceV2Test` | 4 | **PASS** | Real production runtime-history evidence codec and protected event codec; ALR2-S04/S05 |
| `HistoricalLifecycleAuthorizationV2Test` | 3 | **PASS** | Real production historical Boolean evaluator; ALR2-S06 |
| **New total** | **13** | **0 failed, 0 skipped** | Controlled storage is not an Android/native result |

The focused app-gateway task also re-executed the seven predecessor
`LocalMasterLifecycleIntentSupplementalTest` methods to prove the fixture
compatibility change did not alter the v1 outcomes; they passed but are **not**
counted as new coverage. The full 18-method v1 rerun remains the separate root
a034 run.

## Commands (JDK 21)

From `apps/pos`:

```sh
./gradlew --no-daemon --max-workers=2 -Pkotlin.compiler.execution.strategy=in-process \
  :adapters:app-gateway:jvmTest \
    --tests '*LocalMasterLifecycleRecoveryV2Test' \
    --tests '*LocalMasterLifecycleIntentSupplementalTest' \
  :core:database:jvmTest --tests '*RuntimeMasterLifecycleEvidenceV2Test' \
  :core:security:jvmTest --tests '*HistoricalLifecycleAuthorizationV2Test' \
  :apps:android-runtime-tests:compileLocalTestingKotlin --console=plain
```

Final results: app-gateway **13/13** (6 new + 7 predecessor), database **4/4**,
security **3/3**, Android runtime harness compilation **BUILD SUCCESSFUL**. The
Android compile was repeated with `--no-build-cache` after removing only that
module's disposable build output.

Earlier failures preserved:

- At `a0344127`, `compileTestKotlinJvm` failed because the predecessor
  `ControlledIntentStorage` did not implement the two new storage methods. Root
  `4ef4b35b` / this review's `5b31f8cd` add the explicit unsupported boundary only.
- The first focused security run failed in the new reflection lookup: Kotlin
  value-class parameters mangle the JVM method name, so the exact unmangled name
  was absent. The test-side lookup was changed to the mangled-name prefix; no
  production code, expected result or frozen assertion was changed.

## Source review

Verified in current sources:

- **Intent recovery.** Ordinary intent read never promotes a `.new` remnant:
  non-empty names other than exactly `intent` fail closed, so the store reports
  `Unresolved`. Only `settleInterruptedWrite()` asks for the interrupted payload.
  It decodes one complete canonical `ukkera.local-master-lifecycle-intent/v1`
  record, calls `commitRecovered` with the exact verified bytes, and returns the
  decoded original request. The Android implementation re-reads and compares the
  `.new` bytes, forces the file, renames to the canonical name, forces the
  directory, verifies the final name set, and reads back exact bytes. Partial,
  foreign, tampered, unreadable, `.bak`, mixed `FILE`/`.new`/`.bak` or canonical-
  plus-`.new` states remain `Unresolved` and are not cleared or replaced. No
  fresh-ID path is entered. `settleInterruptedWrite` falls back to ordinary read
  only when no interrupted payload exists.
- **STOP binding.** `AndroidLocalSetupOwner` composes a second fixed private
  `ukkera.local-master-stop-binding.v1` store from the production platform
  adapter; no caller selects a path. The coordinator forces the exact STOP
  request/action/twelve-coordinate binding after the committed receipt and before
  `beginRetirement` writes the launch STOP. RESUME verifies the retained STOP
  binding before opening the pre-start lifecycle owner or authenticating. A
  verified-absent binding is the explicit `STOP_BINDING_UNSUPPORTED` result; a
  malformed/unresolved binding is uncertainty. The binding is cleared only after
  a forced RUN readback that matches the same twelve coordinates. Root `a0344127`
  additionally requires the current RUN projection itself to match the original
  coordinates before a different retained binding is replaced.
- **History evidence.** The writer captures `RuntimeMasterLifecycleEvidenceV1`
  in the same protected frame before the immutable lifecycle insert. The frame
  requires the exact actor/event/request, one auth-event INSERT, no operation ID
  or resources, matching scope/installation/coordinates and the exact single
  purpose. The evidence codec is separately profiled
  (`ukkera.runtime-master-lifecycle-evidence/v1`), canonical JSON, bounded at
  64 KiB and exact on re-encode. The scanner requires the evidence at both the
  event and lineage cuts, byte-exact event equality, non-null audit metadata,
  recomputed coordinate/request digests, exact intent request/actor/digest and no
  operation ID/resources. Historical first-original and enrolled-employee replays
  join the active session, actor/scope/device/generation, account revision and
  credential, admitted device/admission revision, issuance window/issuer/credential
  revision, policy revision and explicit `MASTER_LIFECYCLE`/`ADMINISTER` grant.
  A non-null field or self-consistent audit is not sufficient.
- **Historical Boolean.** `AuthorizationEvaluator.historicalLocalEmployeeAllows`
  returns primitive Boolean. It constructs only an ephemeral verified principal
  and snapshot and returns `evaluate(...) is AuthorizationDecision.Allowed`; no
  `AuthorizationDecision` or `AuthorizedAction` escapes. The scanner uses
  `... == true`, not an authority object. Exact session/credential/admission/
  issuer/access joins remain in the chronological replay.
- **Legacy null data.** The five-argument `LocalMasterLifecycleAudit` constructor
  remains source-compatible DATA and round-trips through the protected event
  codec with null device/generation/admission/issuer. It does not match full
  evidence and cannot enter the exact scanner join. No migration evidence or
  old-format acceptance is claimed; this profile is new and unmerged.

## Findings and residual limits

1. **Scanner evidence-map accounting is not explicit.** The new
   `masterLifecycleEvidence` map is scanner-level, keyed by event sequence, and
   is not charged to `RuntimeHistoryColdScanMemory`/`RuntimeHistoryColdMemory`
   and is not cleared by `EventScan.clear()`. It is bounded by the existing
   `MAX_EVENTS = 10_000_000` event ceiling, but at that ceiling it can retain a
   large number of small evidence objects beyond the 64 MiB cold-data budget.
   This is a memory/capacity residual, not a history-acceptance bypass.
2. **Service replay is null-field tolerant.** `RoomLocalMasterLifecycleService`
   same-ID `apply`/`lookup` replay matches scope/event/kind/installation/actor/
   action/digests but does not require the four new audit fields. An existing
   null-field event could therefore replay as `Committed` under current authority,
   while the exact-history scanner rejects it. No production writer uses the
   five-argument constructor and no migration is claimed; if this profile is
   ever migrated or reused, replay should require all four fields.
3. **`historicalLocalEmployeeAllows` ignores `credentialPresent`.** Its snapshot
   hardcodes `sessionActive = true` and does not consume the credential-present
   argument; callers must prove the live credential/session facts first. The
   JVM test covers only the pure grant/account/admission comparison.
4. **Foreign-original binding replacement is fail-closed.** A retained STOP
   binding for a different original fails the `matches(coordinates, ...)` check
   before the RUN-replacement check, so it blocks a new STOP for another original
   instead of replacing it. This is consistent with the single-original
   composition but remains an operational lockout if multiple originals are ever
   reachable on one device. Binding cleanup failure after RUN is swallowed and
   leaves the old record until the next STOP attempt; it does not gate RUN.
5. **Evidence codec is not the semantic validator.** `validate()` checks the
   profile and digest lengths but does not recompute the request digest from the
   event ID/action/coordinates. `hasProfile` is a bounded prefilter and accepts
   non-canonical JSON; `decode` rejects it by canonical re-encode. The scanner's
   independent `lifecycleCoordinatesDigest`/`lifecycleRequestDigest` checks are
   the semantic boundary.
6. **Storage interface source break.** `LocalMasterLifecycleIntentStorage` gained
   two abstract methods without defaults. The predecessor JVM fixture required an
   explicit unsupported boundary; external adapters must update. The production
   Android adapter and owner wiring compile.

## Limits

No actual Android `AtomicFile`/`Os` recovery, process death, force-stop, device
shutdown, installed app, real Master, admitted RPC client, physical phone/tablet,
native scanner, native-seeded chronological replay, exact native close count or
whole APSL-001/003/004/009/010/011 case is claimed. The coordinator binding
ordering, full-scanner evidence join and replay joins are source-reviewed, not
executed by these JVM tests. The Android runtime harness was compiled only; no
instrumentation was run. No E3/APSL/product-readiness completion is claimed.

## Integration follow-up at `1aecd7e6`

The integrated follow-up addresses replay completeness, eligibility inputs and
scanner cleanup:

- Service replay now refuses a retained lifecycle event unless its session/account
  metadata and all four device/generation/admission/issuer audit fields are present.
  It returns the original receipt only after current authorization and exact retained
  identity/digest checks. The nullable audit constructor remains a data/codec boundary;
  it no longer supplies an accepted service replay.
- The historical Boolean helper now refuses a missing credential and requires an
  explicit `sessionActive` input. Both genuine chronological callers supply the
  credential presence and active status from their joined historical account/session.
  The helper still returns only Boolean.
- Scanner teardown now clears `masterLifecycleEvidence` before releasing its memory
  accounting. Source reassessment does not reproduce the claim that cold lifecycle
  evidence was uncharged: `startEvent` reserves the conservative full event allowance,
  and `EventScan.finish` transfers every non-disposable security event's allowance into
  `RuntimeHistoryColdScanMemory` before lifecycle evidence decoding. `ROLE_TRANSITION`
  is such an event. The allowance is cumulative until scanner cleanup and includes
  decoded strings and collection nodes. Large security histories can still refuse
  capacity; no heap measurement or rolling-window implementation is claimed.

The returned ALR2 retirement fixture was adapted to the separate STOP-binding store
and explicit LIVE controller profile. Its seven test bodies remain byte-for-byte
unchanged. The historical helper fixture supplies the new required active-session
input while preserving its assertions. Interrupted writes are explicitly unsupported
in the retirement fixture and remain covered by the separate recovery fixture.

The recovery freeze was moved from `EXPECTATIONS-v2.md` to
`EXPECTATIONS-RECOVERY-V2.md` to avoid a case-insensitive checkout collision with the
retirement supplement's `EXPECTATIONS-V2.md`. Its bytes are unchanged, SHA-256
`c802d4efadc823bb4d0883391cb471959f1b7addd6423261fd24b253b2a9bc0b`.
Neither frozen expectation set was edited.

The combined focused integration check passed on November 9, 2026, against
production `1aecd7e6`, fixture adaptation `7578a22a` and documentation head
`ed7009ad`: **31 methods passed, zero failures/errors/skips**. These comprise
23 newly integrated independent methods and eight predecessor Room-service methods.
All three selected JVM test tasks executed; Android security/database compilation
and the Android runtime-test harness compilation also passed.

| Suite | Methods passed |
| --- | ---: |
| `HistoricalLifecycleAuthorizationV2Test` | 3 |
| `RuntimeMasterLifecycleEvidenceV2Test` | 4 |
| `RoomLocalMasterLifecycleServiceTest` | 8 |
| `RoomLocalMasterLifecycleDenialTest` | 3 |
| `LocalSetupLifecycleRetirementTest` | 7 |
| `LocalMasterLifecycleRecoveryV2Test` | 6 |
| **Total** | **31** |

The combined invocation used JDK 21, `--no-daemon --max-workers=2`, in-process
Kotlin compilation and JVM limits of `-Xmx1536m -XX:MaxMetaspaceSize=768m`.
It ran the six named classes through their modules' `jvmTest` tasks together with
`:core:security:compileAndroidMain`, `:core:database:compileAndroidMain` and
`:apps:android-runtime-tests:compileLocalTestingKotlin`.
Result: **BUILD SUCCESSFUL in 8m 39s**, 220 tasks (53 executed, 167 up-to-date).
The build log and all six result XML files were preserved locally with source/copy
SHA-256 verification and a manifest. Earlier failures and reviewer findings remain
historical evidence.

The follow-up's metadata-null rejection and explicit false-credential/session branches
have not received separate new independent regression cases in this integration.
Full native scanner execution, Android interrupted-write/process-death recovery,
coordinator crash cuts and platform/owner qualification remain **NOT RUN**.
This result does not close E3-006 or establish owner acceptance.
