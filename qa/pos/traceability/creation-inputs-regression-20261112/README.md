# Employee-creation input and first-submit regression checkpoint

## Source and scope

The accumulated input capture, original-owned gateway and shared UI were compiled at
`f9b5c490c6755513bb046ef467b463ad9990c90e`. The new narrow service port and all recorded
regression/platform commands use clean source
`8ec1548d8958c95399a4bda8e1b288e52c42ed59`.

The narrow port separates context, definition capture, review, first execution,
cancellation and lookup from general employee/device administration. All missing
implementations remain unavailable. The actual endpoint inherits the port; no remote
RPC procedure or remote presentation composition is installed by this change.

This is a successor verification record. The earlier
[NOT_RUN record](../creation-inputs-first-submit-20261112/README.md) remains unchanged
and accurately describes verification available at its own revision. Its former
resource blocker no longer applies to this checkpoint.

Machine-readable [results and XML hashes](results.json) and [tested source bindings](source-files.json) accompany this record.

## Executed JVM regression

| Module/selection | Suites | Total | Passed | Failed/errors | Skipped |
|---|---:|---:|---:|---:|---:|
| core/security, full jvmTest selection | 45 | 447 | 423 | 0/0 | 24 |
| ui/app, full jvmTest selection | 72 | 577 | 577 | 0/0 | 0 |
| adapters/app-gateway, full jvmTest selection | 153 | 1,317 | 1,317 | 0/0 | 0 |
| adapters/local-rpc, full jvmTest selection | 26 | 208 | 208 | 0/0 | 0 |
| core/database, three focused classes | 3 | 10 | 10 | 0/0 | 0 |
| **Total** | **299** | **2,559** | **2,535** | **0/0** | **24** |

All five selected `jvmTest` tasks executed, rather than reporting UP-TO-DATE. The
command finished successfully in 11m 8s: 69 actionable tasks, 47 executed and 22
up-to-date. The 24 off-platform skips are not native passing results. The three
focused database classes are `RoomAdministrationClientRetirementFrozenSlicesTest`
(five tests), `RoomAuthenticationClientRetirementFrozenSlicesTest` (four) and
`AuthV1StoredServiceFrozenSlicesTest` (one). The selectors apply only to the database
task; this was not a full database campaign.

From `apps/pos`, with JDK 21 and the ordinary Gradle wrapper:

```sh
./gradlew :core:security:jvmTest :ui:app:jvmTest \
  :adapters:app-gateway:jvmTest :adapters:local-rpc:jvmTest \
  :core:database:jvmTest \
  --tests '*RoomAdministrationClientRetirementFrozenSlicesTest' \
  --tests '*RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --tests '*AuthV1StoredServiceFrozenSlicesTest' --continue
```

The preliminary compile at `f9b5c490` also completed successfully, in 5m 16s,
48 actionable tasks executed:

```sh
./gradlew :core:security:compileKotlinJvm :core:database:compileKotlinJvm \
  :adapters:app-gateway:compileKotlinJvm :ui:app:compileKotlinJvm
```

The affected sources were recompiled as dependencies of the later regression.
Machine-specific scheduling and raw logs remain local; public results contain
project-relative XML names and SHA-256 bindings only.

## Android and iOS source compilation

At the same fixed source `8ec1548d`, all seven selected tasks executed and the
command passed in **15m 59s**: 158 actionable tasks, 148 executed, five from cache
and five up-to-date. Application and test sources remained unchanged throughout.

```sh
./gradlew :apps:android:compileDebugKotlin \
  :ui:app:compileAndroidMain :adapters:app-gateway:compileAndroidMain \
  :ui:app:compileKotlinIosArm64 :adapters:app-gateway:compileKotlinIosArm64 \
  :ui:app:compileKotlinIosSimulatorArm64 \
  :adapters:app-gateway:compileKotlinIosSimulatorArm64 --continue
```

This includes Android application compilation and shared UI/gateway compilation
for iOS device and simulator architectures. It does not link an Apple framework,
run Xcode, produce a fresh owner package or execute a native application.

## Limits and remaining development

Existing regression passes are not independent focused qualification of creation
context/capture, the form, initial-password handling, first-dispatch ownership,
journal-v4 compatibility or native cold admission. No test cases, assertions,
fixtures or frozen expectations were changed for this checkpoint. Source review,
focused independent qualification and complete native/remote composition remain open.

The previously recorded required `Dra09TcpNamespaceSupportingTest` failure remains
unresolved and was not executed by the focused database selection. This checkpoint
does not supersede its failed evidence or claim that the full database suite passes.

No Xcode link, simulator/device execution, native storage/key/history qualification,
packaged launch, peripheral operation or owner acceptance is established by compiler
success. Mac/Windows still need genuine original/history/Room/Master/Client composition.
The installed creation-history family stays held until its own obligations are met.
Central remains held. The unsplit native budget, stored formats and original recovery
identities are unchanged.

Current owner packages remain at `a00d8303` and exclude these changes. No package
refresh or Actions run was performed here. `kira-manga/test` remains PUBLIC as ordered.
This is not Development Complete, Epic closure or full local-backend readiness.
