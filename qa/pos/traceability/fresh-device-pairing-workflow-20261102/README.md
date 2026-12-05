# Fresh-device first-transfer application workflow — 2 November 2026

Scope: #49 → #16 → #3. This record applies to the production/test cut committed
with it, following `7197a40`. Central implementation and verification remain held.

## Connected production path

The shared coordinator and bilingual UI now connect explicit target input review,
native preparation, actual target-owned official SDK acquisition and canonical
identity I → original Master → challenge C → explicit target possession → response
P → matching native Master confirmation → separate retained-admission review.
Android supplies actual native/SDK delegates, private intent storage and bounded
binary Storage Access Framework document/lifecycle adapters. No production mock
or replacement Master is introduced.

- Exact acknowledged intents precede effect entry. Lost replies preserve attempted
  original work; recovery reads/re-exports the existing native original, without
  preparing, acquiring, signing or proving a replacement.
- Only matching source-confirmed `TARGET_PROVED` permits retained-review handoff.
  Handoff performs no head approval, admission, employee sign-in, RPC attachment or
  business operation.
- Public I/C/P retain their existing canonical formats and inclusive bounds of
  **16,384 / 2,113,536 / 2,048 bytes**. The private acquisition name is not public
  association DATA. Requested capability codes are descriptions, not permissions.
- The original Master deadline remains **300,000 ms** and operation watch
  **30,000 ms**. Target time cannot judge or renew Master expiry. The independent
  native **4-MiB** capacity may refuse a valid carrier; refusal is not possession.
- Existing installation/provisioner namespaces, including uncertain or corrupt
  originals, refuse fresh Android target work. Unknown factory/owned-close outcomes
  retain quarantine; absence or a saved label cannot establish native closure.

## Review and automated verification

Common/UI, Android delegation/lifecycle, journal and integrated source reviews
accepted this bounded path. Corrections preserve export diagnostics, show invalid
oversized edits rather than silently dropping them, compare journal acknowledgements
against privately retained expected bytes, and bind Master actions to the original
installation. The journal/input findings are source-review hardening, not reproduced
Android vulnerabilities. A test-wiring correction reconstructs an ordinary coordinates
class while changing only the intended installation mismatch; its review accepted
the unchanged refusal and valid-original assertions. The scoped work-watch fix
was separately accepted by source review: fresh work and its handoff/retirement
retain 30,000 ms; other setup work retains its existing 300,000 ms, and native
Master challenge expiry is untouched.

The twelve independently frozen FDPW cases/fixtures remain unchanged. Selected
controlled assertions are not whole-case acceptance.

**Current execution:** the corrected common metadata/gateway selection succeeded;
all **60 gateway methods passed**, zero failures/errors/skips. The previously
executed **26 security methods** remain compatible: no security source changed
between that run and the corrected gateway selection. Android gateway and
local-testing application Kotlin compilation succeeded. The initial executable gateway run had 59 passes and one production
watch failure; the corrected run preserves the same frozen inputs/assertions.

| Selection | Methods | Evidence boundary |
| --- | ---: | --- |
| `NativeSdkAssociationV1DataSlicesTest` | 19 passed | Existing typed synthetic DATA regressions |
| `NativeSdkAssociationV1CodecBufferSlicesTest` | 7 passed | Existing canonical codec/buffer regressions |
| `FreshDevicePairingWorkflowControlledTest` | 23 passed | Real shared coordinator/codecs with controlled ports; 48 source-mapped scenario setups |
| `LocalFreshDevicePairingIntentBoundaryTest` | 7 passed | Real validation/intent codec with controlled storage; 62 source-mapped input/intent subsets |
| `RetainedDeviceAdmissionWorkflowV1ControlledTest` | 23 passed | Existing retained-workflow coordinator regressions |
| `EmployeePolicyAuthoringCoordinatorAdmissionTest` | 6 passed | Existing policy coordinator regressions |
| `LocalMasterLaunchRecordIndependentPolicyTest` | 1 passed | Existing launch-policy regression |

Relevant standard selections, run sequentially:

```sh
cd apps/pos
./gradlew :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :core:security:jvmTest \
  --tests 'com.ukkera.pos.security.independent.sdkassociationv1.NativeSdkAssociationV1DataSlicesTest' \
  --tests 'com.ukkera.pos.security.independent.sdkassociationv1.NativeSdkAssociationV1CodecBufferSlicesTest' --console=plain
./gradlew :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow.FreshDevicePairingWorkflowControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow.LocalFreshDevicePairingIntentBoundaryTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.retaineddeviceadmissionworkflowv1.RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.employeepolicyauthoring.EmployeePolicyAuthoringCoordinatorAdmissionTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordIndependentPolicyTest' --console=plain
./gradlew :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin --console=plain
```

The initial common compilation failed on three missing explicit `Unit` return
types; those declarations were corrected. The corrected combined selection passed
common compilation and the 26 security methods, then its Gradle JVM was terminated
by an out-of-memory event before gateway tests or Android compilation. A separate
gateway selection then found the test-only use of nonexistent coordinates `copy()`;
the explicit reconstruction correction changes no frozen oracle or production API.
The subsequent executable gateway selection exposed the production work-watch
defect in `targetClockDoesNotAuthorizeMasterAndWatchCannotRenewOriginalChallenge`:
at the unchanged 30,000-ms boundary, expected CLOSING but observed
FRESH_DEVICE_PAIRING. Its inputs/assertions remain unchanged; the corrected
selection passes all 60 methods. Failures remain preserved; no unrun selection
is counted as passing.

## Unverified and unfinished

All **twelve whole FDPW cases remain NOT RUN**. The new selections use synthetic
native DATA/signature-shaped carriers and controlled application ports, not actual
Kit custody, keys/signatures, native history/current Master authority, SQLite
durability, SAF, installed lifecycle or real process restart. Injected capacity
refusal is not actual large-C signing/retention exhaustion. Factory-loss recovery
after real restart and actual native cleanup remain unverified. The test-folder
mapping lists the remaining mismatch, size, expiry and failure variants. Timed
retirement observation, a pending handoff after phase transition, and subsequent
legacy-work timing are source-reviewed but not exercised by timed assertions.

Known-unsigned retirement/continuation, admitted-device authentication and
changed/revoked-device histories, other native platforms, same-Master remote
attachment and scoped host/client/lifecycle remain unfinished #49/#50/#56/#57 work.
Required genuine non-device integration remains #59; installed tests #63 and owner
acceptance #61 are separate and pending. Official rc10 is consumed; factory-owned
RPC identity readback [P2pKit #540](https://github.com/p2pKit/P2pKit/issues/540) is a
protected RPC prerequisite, not a blocker for standalone I/C/P transfer or a
reproduced vulnerability. No Issue closure or owner-ready APK is claimed.

## Traceable sources

- [Shared coordinator](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalSetupCoordinator.kt),
  [intent journal](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalFreshDevicePairingIntents.kt)
  and [shared original holders](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalSetupFreshDevicePairingOriginal.kt).
- [Common UI](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/setup/LocalSetupFreshDevicePairingScreen.kt)
  and [Android document adapter](../../../../apps/pos/apps/android/src/main/kotlin/com/ukkera/pos/android/AndroidLocalSetupPairingDocuments.kt).
- [Contract](../../contracts/LOCAL-FRESH-DEVICE-PAIRING-WORKFLOW.md),
  [unchanged frozen cases](../../designs/fresh-device-pairing-workflow/cases.md),
  [fixtures](../../designs/fresh-device-pairing-workflow/fixtures.json) and
  [exact bounded method mappings](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/setup/independent/freshdevicepairingworkflow/README.md).
