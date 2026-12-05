# Held approval-retirement status lookup

Implementation owners: [#13](https://github.com/ukkera/kmp-apps/issues/13),
[#52](https://github.com/ukkera/kmp-apps/issues/52) and
[#21](https://github.com/ukkera/kmp-apps/issues/21).
This increment follows `dad9bf0`; the earlier results remain source-specific.

## Production change and review

The shared client now releases its journal handoff mutex only across the one direct
retirement dispatch. Preparation reloads the exact live entry under that mutex,
checks current access and saves the fresh invocation before handoff. A queued tap
against an older entry performs status lookup instead of allocating another retry.
Completion still requires the same live invocation and whole-entry CAS.

A repeated controller retirement/retry tap or explicit status lookup while the
original response is held starts one separately tracked protected read. It does
not cancel or replace the primary job, dispatch another retirement, change the
original input or clear the primary busy guard. Duplicate read taps are suppressed
while that read is active. Status lookup acquires its own credential lease; cached
primary authorization is not reused.

Exact terminal status can win its journal CAS. A later negative cannot overwrite
it. Delayed auxiliary replies cannot regress a newer completed presentation or a
different operation; activation, navigation, approval epoch and exact primary-job
ownership fence delivery and cleanup. Session/lifecycle end cancels both jobs and
clears their ephemeral presentation, not durable originals. Source review resolved
an obsolete primary finalizer that could otherwise cancel a newer primary's read
following same-controller reactivation.

The separate Android change skips an unused extra POLICY key-point acquisition
only when the retained policy collection is empty. Mandatory enrollment/native
possession/root-signature checks and every nonempty-policy verification remain.
Separate source review accepted this bounded optimization; no deadline, password,
key policy, serialization or native exclusion rule changed.

## Verification

Affected JVM/Android production compilation, including the Android local-testing
application, passed. The coordinated final host run passed **55 distinct methods:
six new held-lookup methods and 49 selected regressions, zero failures/errors/skips**.

| Suite | Passed methods |
|---|---:|
| New held lookup / terminal / delayed delivery / lifecycle slices | 6 |
| Previous no-admission gateway + controller slices | 10 +4 |
| Arrival gateway + controller regressions | 8 +8 |
| Safe-replacement gateway + controller regressions | 10 +9 |

The terminal-conservation assertion was tightened to exact unresolved I1 equality
before gateway test compilation. No frozen expectation was changed, and no failed
execution was erased or reclassified. Core code was unchanged; its earlier
refusal-only scheduling results were not needlessly rerun or counted as new results.
The six new methods use real encrypted journal storage/reopen and the actual shared
gateway/controller, with controlled endpoint authority/status observations. They
verify the bounded held-tap slice, not whole native/Master/business acceptance.

From the POS Gradle root using JDK21:

```sh
./gradlew :core:security:compileAndroidMain :ui:app:compileKotlinJvm \
  :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.independent.arrivalapprovalclient.*' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.approvalretirementnoadmission.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.approvalsafereplacement.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.arrivalapprovalclient.*'
```

## Frozen behavior and boundaries

The held-tap slice comes from [ARRNA v2 cases 01 and 08](../../designs/arrival-retirement-no-admission-v2/cases.md)
and the [public retirement contract](../../contracts/LOCAL-APPROVAL-RETIREMENT-NO-ADMISSION.md).
Exact A/B PDF originals and all frozen expectations remain unchanged. Controlled
historical status DTOs only test client preservation; they do not create native
approval, current Master authority or business effects.

Lost-negative durable terminal disposition, late-execution/transport replay fencing,
genuine native issuance/consumption/business/stock/race/restart and positive non-device
production integration remain unfinished in #59. No whole frozen case or Feature
closure, new APK, owner-ready prototype or local completion is established.

The Android optimization has no measured speedup or company-founding repair result.
The original self-exclusion and durable company outcome remain uncertain in #55.
Two independent 600,000-iteration password derivations remain required and unchanged;
API26+ already uses the platform factory, API24/25 the compatible provider. Deferred
installed/native tests remain #63; owner acceptance remains #61. Central implementation
and verification stay held.
