# Retained original device-admission application workflow — 2 November 2026

Scope: #49 → #16 → #3. Results apply to the production/test cut committed with this record, following `da4a516`.

## Implemented boundary

- Shared setup lists and fully reviews actual retained SDK-bound originals; approval and admission are separate explicit actions.
- The common intent journal binds the complete exact original before either effectful attempt. Failed acknowledgement prevents entry; later uncertainty uses original-only recovery without replacement, re-signing or redispatch.
- A direct `Applied` admission reply and saved terminal labels cannot establish completion. Exact original native/protected outcome lookup must confirm it.
- Android delegates to the same original operational Master/client and native owner. Fixed private-file namespaces provide platform storage; workflow/recovery rules and bilingual UI remain common Kotlin.
- Head secrets are cleared after the ceremony. Admission creates neither employee sessions nor business permission, remote attachment or RPC readiness.

## Review and automated verification

Common/UI, native delegation, journal and integrated source reviews accepted the supported retained-original lane. Separate frozen-wiring review accepted the diagnostic-safety correction without weakening exact equality predicates. A later failed recovery test identified a terminal-label restoration barrier defect; its source correction was separately reviewed. An additional source-mapped regression preserves the same unresolved original when another approved target is offered.

The three v1 proposal files were frozen unchanged before wiring. Their preserved proposal status is historical; this record reports only actually executed assertions, not whole-case acceptance.

The corrected gateway selection executed **30 methods**, all passing with zero failures, errors or skips. The unchanged database selection reused **6 passing methods** through Gradle's compatible UP-TO-DATE result. Total selected coverage is **36 methods**, not 36 newly executed tests.

| Test class | Methods | Boundary |
| --- | ---: | --- |
| `RetainedDeviceAdmissionWorkflowV1ControlledTest` | 23 | Shared application routes, controlled originals/ports and intent ordering; 70 independently reset source-mapped iterations, not 70 complete cases. |
| `EmployeePolicyAuthoringCoordinatorAdmissionTest` | 6 | Existing shared policy-authoring coordinator regressions. |
| `LocalMasterLaunchRecordIndependentPolicyTest` | 1 | Existing launch-record policy regression. |
| `ApprovalRetirementNoAdmissionEndpointSchedulingTest` | 6 reused | Existing refusal-only endpoint scheduling over disposable file-backed Room; no positive native/business operation. |

Shared gateway common metadata, affected JVM/Android production compilation and Android local-testing application compilation **passed** in the same corrected checkpoint. This was compilation, not APK installation, native execution or Apple framework linking.

```sh
cd apps/pos
./gradlew :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.approvalretirementnoadmission.ApprovalRetirementNoAdmissionEndpointSchedulingTest' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.retaineddeviceadmissionworkflowv1.RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.employeepolicyauthoring.EmployeePolicyAuthoringCoordinatorAdmissionTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordIndependentPolicyTest' \
  :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin --console=plain
```

The first executed gateway selection failed one of 22 methods: restored `APPARENT_SUCCESS_TERMINAL` with unavailable original lookup produced no selected recovery original. The production correction requires same-owner exact native confirmation before a saved terminal label can remove recovery barriers. A separately reviewed regression covers both terminal labels with only another approved target offered; the corrected 23-method selection passes without changing earlier assertions or frozen expected results.

Initial common metadata attempts failed before tests: first a coroutine cancellation type import; then missing SDK identity types in the UI classpath and the existing navigation decorator metadata mismatch. The subsequent selection reached tests after those dependency corrections; the final compilation outcome is recorded above. The original decorator behavior was retained, using official AndroidX lifecycle-navigation3 2.11.0 common metadata and the direct official SDK identity dependency.

## Coverage limits and remaining work

The new coordinator methods use real shared routes with controlled application ports, not genuine native authority, AndroidKeyStore, SQLite, official SDK callbacks or LAN/RPC. The separate endpoint scheduling regression uses disposable file-backed Room with refusal-only services; it does not establish positive admission or native settlement. Source-mapped fresh iterations are not separate complete JUnit cases.

Only 4/11 unavailable-original variants and 4/30 reference mismatches are represented. Completed outcome mismatches expose request/event ID only; 3/4 journal-label variants are represented. Logical named-head/token/device-label fields, account switching, real network/reordered delivery, native signing/settlement and installed restart remain unverified. Multiple available terminal originals are recovered one at a time, but distinct per-original completed outcomes are not covered by the controlled harness. Several missing-native originals remain safely blocked; their recovery UX is incomplete. No whole RDAW case is declared passed.

Fresh target acquisition/proof transfer, new-device authentication and changed/revoked-device histories, same-Master remote attachment and scoped hosting remain unfinished #49/#50 development. Required genuine non-device production integration is #59. Installed/device variants are #63; owner acceptance is #61. #49 stays open; no owner-ready APK or complete-platform claim. Central implementation and verification remain held.

## Traceable sources

- [Shared coordinator](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalSetupCoordinator.kt), [exact intent journal](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalDeviceAdmissionIntents.kt) and [common review UI](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/setup/LocalSetupDeviceAdmissionScreen.kt).
- [Workflow contract](../../contracts/LOCAL-RETAINED-DEVICE-ADMISSION-WORKFLOW.md), [unchanged frozen cases](../../freezes/retained-device-admission-workflow-v1/cases.md), [fixtures](../../freezes/retained-device-admission-workflow-v1/fixtures.json) and [controlled test source](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/setup/independent/retaineddeviceadmissionworkflowv1/RetainedDeviceAdmissionWorkflowV1ControlledTest.kt).

Duplicate KLIB unique-name warnings were observed while processing common/iOS metadata in the selected dependency graph. Apple framework linking and runtime behavior remain unverified; successful metadata processing does not settle that compatibility concern.
