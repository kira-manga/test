# Native employee-history origin extraction — 12 November 2026

Source **`66be469db2d47dda27d3636715cc0682ae394872`** moves the existing employee replay, registered proofs and
coordinator closure onto one sealed historical origin. **Actual delegated employee
creation remains unavailable.** The only implemented origin retains a genuine
native-selected company-head employee enrollment.

## Source behavior

The sealed origin has a private constructor and one private enrollment variant.
It retains the actual `NativeEmployeeEnrollmentHistorySource` object. Matching a
session uses the same reference-membership comparison with that session's genuine
native enrollment list. Separate replay scopes may wrap that same object; origin
identity compares the exact underlying reference, never actor IDs, child digests,
current rows or parsed definitions. No caller Boolean or callback supplies acceptance.

The per-actor authentication replay, registered command/refusal/supervisor proofs,
action-approval actor facts and serial accounting retain that origin. Scope,
cohost/actor, chronology, epoch/genesis, admission and policy comparisons remain.
Existing owner registration, exact captured-session checks, proof retirement and
original-prefix/earlier-target accounting remain required. The earlier replay
helper uses exact native-source identity through the wrapper.

The coordinator carries the same origin through its actor/sequence indexes,
current closure targets, source lineage images/events/plaintexts and final counter
settlement. Its fixed initial-image prepass and enrollment capsule/parent/absence
checks explicitly require the concrete company-head native source. The existing
native enrollment factory remains the only replay seed factory. No writer,
wire format, schema, library dependency, native budget or authority grant changes.

No delegated subtype, created actor or accepting history family is registered.
The existing creation-event comparison always keeps its unjoined-authorization
hold. A future creation origin must come from a private completed actual initial
event join, then satisfy all subsequent replay, lineage, relationship, current,
counter and cold-close obligations before the hold can be removed.

## Verification and limits

At clean source `66be469d` the existing selection records **3,621
passed, 24 platform skips, zero failures/errors** (3,645
methods). BUILD SUCCESSFUL in 12m 18s. [results.json](results.json) preserves exact
source, per-task execution/reuse and XML hashes. Compile refusals at `0a7e232f` and `89ab2ec0` identified concrete-source
references in the earlier-replay and additional-admission helpers. Corrections
`f17442cf` and `66be469d` retain the existing checked predicates through the origin.
Both failed attempts remain recorded and have no passing-test claim.

| Module | Passed | Platform skips | Failures/errors | Task |
|---|---:|---:|---:|---|
| `core/security` | 423 | 24 | 0/0 | reused |
| `core/database` | 1096 | 0 | 0/0 | executed |
| `adapters/local-rpc` | 208 | 0 | 0/0 | executed |
| `adapters/app-gateway` | 1317 | 0 | 0/0 | executed |
| `ui/app` | 577 | 0 | 0/0 | reused |

The database selection includes all 15 enabled actual TCP methods with no database
skips. Android and both iOS Kotlin compilation passed. Platform skips are Windows
DPAPI (10), Windows original AES-GCM (5) and macOS Keychain (9). **Independent focused
creation-origin execution: NOT_RUN; native creation execution: NOT_RUN; independent
source review: not claimed.** Existing regressions are bounded evidence for the
extraction; they do not qualify future creation behavior. No tests, assertions,
frozen designs or expected outcomes were changed.

Commands from `apps/pos`:

```text
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64
```

The actual TCP methods use the existing explicit disposable namespace fixture.
Raw logs, XML, execution settings and temporary fixtures stay private. Public
[source hashes](source-files.json) describe the changed source, not an independent
review or a build prerequisite. Kotlin compilation does not execute Apple native
storage, signing, lifetime or installed application behavior.

## Matching Android packages

Matching clean-source application/runtime-test packages passed assembly, fatal
lint, the same retained single signer, v2/v3 signatures, 16-KiB alignment and
package/SDK checks (min24/target37). App nondebuggable; test APK debuggable.
[Exact source, hashes, sizes and signer](android-package.json). **Not installed,
launched, instrumented or uploaded.** APK bytes and signing material stay local.

## Remaining development

Creation's genuine completed origin, dynamic actor/login census, chronological
admission binding, initial versions, subsequent actor replay and complete
current/tip/relationship/lineage/counter/cold closure remain unfinished. Earlier
ordinary and native-original replay must also support the genuine created origin.
Only then can the guarded all-INSERT writer, native child settlement/confirmed
close, exact original recovery/cancel/restart, durable client journal, RPC/shared
UI enable employee creation. Complete roles/defaults/delegation, opaque native
STORAGE/PEPPER and Desktop/Apple Master/Client composition remain implementation
work. These are not deferred device-test substitutes.

Retained financial application remains RECORDED, finalization DISPATCH_PENDING
then signal 9; renewal stays REFRESH_PENDING with `original_revoked=false`.
No rollback inference, financial redispatch or native-budget extension occurred.
#13/#59/#3/#2 stay open. No Development Complete, platform completion or owner
acceptance is claimed. Central stays held; auxiliary `kira-manga/test` stays PUBLIC.
No Actions, PR/release/deployment or repository visibility operation ran.
