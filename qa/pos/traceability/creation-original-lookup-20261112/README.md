# Exact employee-creation original lookup — 12 November 2026

Implementation `2225926b`, verified at clean **`d107526a`**, adds typed read-back
of one exact retained employee-creation original. **Employee creation remains
unavailable**; its native history family still holds unconditionally.

## Source behavior

`LocalAdministrationService.lookupEmployeeCreation` defaults to unavailable.
The Room implementation authenticates the current original creator and peer,
checks branch/operator association and uses the existing current target-bound
ADMINISTER authorized-read frame. Its zero-write transaction, protected dependency
checks, confirmed read close and post-transaction checks remain mandatory.

A receipt requires the exact immutable event request, scope, recipient, creator,
digest, `ACCOUNT_CREATED`, revision zero and a non-null historical creator session.
It reads that original event independently of today's target contents or changed
creation catalogues. The creator may authenticate with a replacement session;
lookup does not restore the old one. Receipt/status objects are DATA and do not
confer employee, native-origin or Master authority.

`NotObserved` means no matching event was observed in that protected read.
It grants no safe absence, rollback conclusion, cancellation or redispatch.
Mismatched event identities refuse. No writer, cancel mutation, RPC/UI creation
lane, schema/wire change or accepting history default was added.

## Existing regression and compilation evidence

The unchanged selection records **3,621 passed, 24 platform skips,
zero failures/errors** (3,645 methods). BUILD SUCCESSFUL in 17m 38s.

| Module | Passed | Skipped | Failures/errors | Task |
|---|---:|---:|---:|---|
| `core/security` | 423 | 24 | 0/0 | executed |
| `core/database` | 1096 | 0 | 0/0 | executed |
| `adapters/local-rpc` | 208 | 0 | 0/0 | executed |
| `adapters/app-gateway` | 1317 | 0 | 0/0 | executed |
| `ui/app` | 577 | 0 | 0/0 | executed |

[Per-suite outcomes, task execution/reuse and XML hashes](results.json) and
[three implementation files and hashes](source-files.json) bind these results.
All enabled actual TCP methods passed, with no database skips. Android and both
iOS database Kotlin compilations passed. Platform skips remain native Windows
DPAPI/original AES-GCM and macOS Keychain cases; skips are not native passes.
No tests, assertions or frozen expectations changed.

Commands from `apps/pos`:

```text
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64
```

Existing regressions do not establish focused creation-original lookup semantics.
**Independent focused lookup execution: NOT_RUN; native creation execution: NOT_RUN;
independent source review: not claimed.** Raw logs/XML, synthetic fixtures and
personal execution settings remain private. Kotlin compilation does not execute
Apple native services or installed behavior.

## Remaining implementation

Guarded all-INSERT creation writer/native final and child settlement/confirmed
close, complete creation-history closure, exact original cancel/restart, client
journal/RPC/shared UI and independent focused/native qualification remain unfinished.
Preserve the history hold and original unknown outcomes. The unsplit native budget
is unchanged. Owner packages have their separate earlier application source:
[download/readiness evidence](../owner-test-packages-20261112/README.md).
