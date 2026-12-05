# Training/live composition profile — independent review and supporting tests

Date: 2026-11-09. Scope: root commit `e8f94368` (parent `8932e6f7`) integrating source
commit `2a0b2684` (`feat(pos): wire isolated training setup into production stack`).
`2a0b2684` is not an ancestor of `e8f94368`; it was reviewed as source and the root
corrections in `e8f94368` were reviewed against it.

## Verdict

**Not a whole-design, native, device or acceptance PASS.** Source review found one
failing frozen JVM regression, one legacy-live compatibility risk and one
security-default concern; these block declaring the training/live composition
implementation complete. No production source was edited by this review.

## Executed evidence

### 1. Targeted JVM tests — FAILED as a suite

Command (from `apps/pos`):

```text
./gradlew :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.trainingliveprofilev1.*' \
  --tests 'com.ukkera.pos.security.independent.masterboundpairing.MasterBoundDevicePairingFrozenDataSupportTest'
```

Result: **14 tests completed, 13 passed, 1 failed, 0 errors, 0 skipped.** Build failed
because of the one failure.

The two classes were also rerun separately to preserve unambiguous counts:

- New `TrainingLiveCompositionProfileSupportingTest`: **BUILD SUCCESSFUL in 18 s**,
  9 actionable tasks, **5/5 passed** (TLP-01–TLP-05 profile, retained-label,
  wrong-namespace and root-name codec slices).
- Existing `MasterBoundDevicePairingFrozenDataSupportTest`: **BUILD FAILED in 16 s**,
  9 actionable tasks, **9 tests, 1 failed**, the same `mbp02` exception-contract
  failure. The failure is deterministic and not caused by test ordering.
  `mbp02_masterDataRefusesWrongNamespaceAndEveryReservedAcquisitionCollision` expected
  `IllegalArgumentException` for a wrong SDK AppId but received
  `IllegalStateException: Master SDK AppId is neither the live nor a training
  composition namespace`.

The failure is a production-codec contract regression in
`LocalMasterSdkOriginalV1.MasterSdkOriginalFieldsV1` (`error(...)` produces
`IllegalStateException`). The frozen test is unchanged and was not weakened. The
corrective production action is to use a rejecting `require`/`IllegalArgumentException`
(or an explicit documented exception) while keeping the same no-original-produced
behavior. This review is test-only and did not apply that fix.

### 2. Gated production compilation — PASSED

Command (from `apps/pos`):

```text
./gradlew \
  :core:security:compileKotlinJvm :core:security:compileAndroidMain \
  :core:database:compileKotlinJvm :core:database:compileAndroidMain \
  :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain \
  :ui:app:compileKotlinJvm :ui:app:compileAndroidMain \
  :apps:android:compileDebugKotlin \
  :apps:android-runtime-tests:compileLocalTestingKotlin
```

Result: **BUILD SUCCESSFUL in 7m 48s**, 223 actionable tasks (146 executed, 73 from
cache, 4 up-to-date). This includes compilation of the new source-only Android
`T1`/`T2` class through the existing runtime-test harness module. Compilation is not
execution.

## Source-review findings

### Blocker 1 — wrong-AppId rejection changed exception type

`LocalMasterSdkOriginalV1.kt` now derives a composition profile from the retained
AppId. An AppId that is neither LIVE nor a supported training namespace calls
`error("Master SDK AppId is neither the live nor a training composition namespace")`.
The existing frozen namespace-collision test requires `IllegalArgumentException`.
The decoded original is still not produced, so this is a failure-contract/regression
defect rather than an accepting path. It must be corrected before the affected suite
can be reported passing.

### Blocker 2 — historical `matchesOriginalSetup` also refuses legacy live records

`RuntimeBusinessHistoryJoin.matchesOriginalSetup` now requires
`native.masterSdkOriginal?.compositionProfile?.mode == LIVE` before checking the
receipt/definition. `masterSdkOriginal` is absent from legacy record formats below
`MASTER_SDK_ORIGINAL_RECORD_FORMAT` (6). A legacy live setup-result record with a
valid receipt/definition but no format-6 SDK original would therefore be refused,
although it is not training. The narrow correction required here is to refuse an
*explicit TRAINING* profile, not to require the newer SDK-original field for every
live legacy record. The frozen `TLN-I8` legacy-live compatibility rule applies. This
is a source-review finding; the native historical join cannot be executed on JVM
without the native history owner, and no fake owner was supplied.

### Blocker/concern 3 — accepting LIVE defaults on internal controller seams

`SelfOwnedNativeContextController.compositionProfile` and
`SelfOwnedNativeHistoryController.compositionProfile` both default to
`LocalMasterSdkProfileV1` (LIVE). The only current production implementation
(`AndroidSelfOwnedInstallationLifetime`) overrides the property correctly, so no
current Android path was found that reads a training owner as LIVE. However, this is
an accepting security default: a future/partially wired owner that forgets the
override is silently treated as LIVE by the gateway/custody/journal gates. It
conflicts with frozen `TLN-I7` (no accepting default). The profile should be required
explicitly (abstract or a non-default constructor/parameter), and test harness owners
should declare LIVE explicitly. `AndroidSelfOwnedEnvironment.capture` /
`captureExistingOriginal` also retain a default LIVE profile parameter; their current
non-test callers are live-only pairing, but the same principle applies.

### Reviewed root corrections

- **Retained SDK decoding no longer requires the generated device label.** Verified in
  source and by the passing retained-live/retained-training label slices. The exact
  label remains DATA; it does not select the profile. This is the intended correction.
- **`savedOriginalSetup` is LIVE-only.** Source returns null when the writer's actual
  composition profile is not LIVE. It is not a training-to-live read path. Not
  executable on JVM without the native history owner; source-review only.
- **Historical `matchesOriginalSetup` is LIVE-only.** Source returns false unless the
  retained master SDK original is LIVE; null also returns false, which is the legacy
  compatibility risk recorded above. Source-review only.
- **Gateway withholds installation/binding in training.** `AndroidLocalBranchRuntime`
  passes a null `installationId`/`setupOriginalBinding` for non-LIVE compositions and
  disables physical retail/publication participants. The source check also compares
  the caller's training flag with the actual native profile. Source-review only.
- **Caller/native-mode agreement.** `openOriginalMaster` and `connectOriginal` use
  `check` to fail closed on disagreement. This prevents silent cross-mode use but is a
  thrown contract failure, not a controlled unavailable result; no partial acquisition
  precedes the check.
- **T1/T2 namespace/profile separation.** Training targets, provisioners,
  launch records, intent suffixes, P1/P2 key prefixes, Keystore aliases and SDK
  AppIds/names are mode- and slot-separated by construction. Client-journal roots and
  key/head prefixes are mode-level only; slot separation relies on journal/key IDs
  derived from installation/receipt identity. No collision or cross-adoption path was
  found in source, but native evidence for two coexisting training compositions was
  not run.

## Residual observations (not claimed as separate test results)

- **Training UI guards are presentation-only.** `LocalSetupScreen` hides LAN,
  lifecycle, fresh pairing and device-admission controls when passed
  `compositionMode = TRAINING`, and its default is LIVE. The training native services
  still expose `openInstalledLifecycle` and `retainLanHost`; fresh target/device
  admission return unavailable and the coordinator's training owner has no pairing
  documents. No live-root access was found through these paths, but a future caller
  that omits the UI mode or invokes the controller directly would get training-profile
  operations with live-shaped controls rather than an explicit training refusal.
- **Physical spool alias remains LIVE-only.** `AndroidPreallocatedPhysicalSpool`
  contains a fixed `ukkera.local.v1/...` alias. Training currently disables physical
  participants, so this is not exercised; enabling training physical recording later
  would need a profile-aware alias or an explicit refusal.
- **T1/T2 journals share a mode-level root name.** `AndroidClientJournalBinding`
  switches journal roots/key/head prefixes only between LIVE and TRAINING, not between
  `TRAINING_1` and `TRAINING_2`. Journal/key IDs include installation, receipt and
  actor identity, and `requireCoordinates` rejects another original's ID. No collision
  was found, but native coexistence of T1/T2 is unverified and the design's
  journal-separation claim needs that evidence.
- **Official SDK storage/transport isolation is unverified.** The source selects the
  training AppId/device label through the official SDK, but the SDK's own persistent
  identity storage and transport behavior under alternating LIVE/TRAINING creation are
  native facts. The global provisioner lease currently serializes acquisition; this is
  not proof of SDK storage separation.

## Boundaries

- **Source review:** all 42 changed paths inspected; the retained-label correction,
  LIVE-only setup reads, gateway withholding, profile checks and UI entry were
  reviewed. The findings above are source/contract findings.
- **JVM:** 5 new profile/codec/name-validation methods passed; 1 existing frozen
  regression failed as recorded. This is not a native composition.
- **Android compilation:** all requested production modules and the existing runtime
  test harness compiled, including the source-only T1/T2 class. The class is **NOT
  RUN**.
- **Native/device:** P1/P2 roots, Keystore custody, real journals, launch/intent files,
  Room history, numbering, outbox/transport, current authority, close/reopen and UI
  behavior are **NOT RUN**. No native success is simulated.
- **Known unfinished scope remains unfinished:** one global provisioner process lease
  can block entry while a LIVE owner is held; training pairing/RPC host-client,
  physical recording/retail participants, report/document adapters, lifecycle intent,
  foreground service and non-Android providers are not complete. These are not
  runtime-only deferrals.

## Integration correction at `bf8c0626`

The integration corrects the three findings above without changing frozen
expectations or persisted formats:

- Wrong-AppId decoding again throws `IllegalArgumentException`; the unsupported
  namespace still produces no original.
- Historical setup matching rejects explicit non-LIVE originals. Missing SDK-original
  data is permitted only for native record formats before format 6, where the field
  did not exist; format 6 and later still require it. The existing receipt, definition,
  attempt, genesis and installation checks remain required. This historical-native
  branch is source-reviewed and compilation-qualified only, not executed here.
- Both internal native controller interfaces now require an explicit composition
  profile. Android environment capture also requires a profile argument; the existing
  pairing callers pass LIVE explicitly. Five controlled JVM fixture owners now declare
  their existing LIVE profile. No assertions or expected outcomes changed.

The two affected security JVM suites at this correction passed **14/14 methods,
0 failures, 0 errors, 0 skipped**: five training profile methods and all nine existing
frozen master-pairing methods, including the previously failing `mbp02`. This reruns
those same fourteen methods; it does not add fourteen new tests. The original failed
run above remains evidence of the regression and is not replaced.

Integration compilation passed: **BUILD SUCCESSFUL in 9m 11s**, 214 actionable
tasks (50 executed, 164 up-to-date). The check included security Android, database
JVM/Android, gateway JVM test-source and Android runtime harness compilation. Compilation does not execute the native historical join or the
Android T1/T2 segments.

Training remains incomplete: the global provisioner lease, training device pairing
and RPC attachment, physical recording/retail participants, report/document adapters,
lifecycle and foreground-service integration, and non-Android providers still require
implementation or qualification. Native/device/Apple/P1 execution remains **NOT RUN**;
no whole E3-007 development or owner acceptance is claimed.
