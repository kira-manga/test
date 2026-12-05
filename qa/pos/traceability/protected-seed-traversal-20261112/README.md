# Chronological native protected-seed traversal — 12 November 2026

Source **`c036935731afb52f6db45cd21db13051a088dca6`** adds actual Android traversal and shared scanner validation
for every initial protected INSERT at its recorded event. **Delegated employee
creation remains unavailable.** This does not register a creation origin or accepting
history family, enable a writer, or complete original/recovery/RPC/UI integration.

The native source retains its existing mutable ACCOUNT AFTER traversal. It also
opens every version-one protected INSERT selected by the actual native mutation:
mutable seeds use the exact stored image slice; immutable seeds use the exact
retained AFTER row ID. Original key/AAD/native operation ownership remain in the
same reader. No caller SQL, path, key, callback or current-row fallback is added.

The shared scanner admits that additional row grammar only when the actual
internal native controller advertises it together with the existing ACCOUNT
traversal. It requires the next exact table/key/row ID/digest/revision and the
immediate native plaintext. A retained immutable seed additionally requires its
exact one-row group end. Another mutation, chunk or boundary cannot pass an
unopened or unclosed seed. Old controllers preserve the earlier grammar.
Existing ACCOUNT credential candidates and authorization/replay rules are retained.

Images stream one at a time. Cold scanning charges non-ACCOUNT images as transient
work instead of accumulating every historical audit or session seed in memory.
Existing ACCOUNT plaintext retention stays charged; protected row decoding also
receives a transient allowance. No memory/capsule/history/dataset
ceiling, persisted schema, purpose tag or wire bytes are changed. Complete original
event/ciphertext lineage, current/tip/census and actual close checks still apply;
additional decoded seed DATA creates no custody, permit, principal or approval.

See the [implementation behavior contract](../../contracts/local-delegated-employee-creation-seeds-v1.md)
and [earlier creation seed groundwork](../delegated-employee-creation-seeds-20261112/README.md).
These are implementation records, not independent test expectations.

## Verification

At clean source `c0369357`, the existing five-module selection recorded
**3,621 passed, 24 platform skips, zero failures/errors**
(3,645 methods). BUILD SUCCESSFUL in 16m 58s.
All five test tasks executed on this source.
Exact task execution/reuse and XML hashes are in [results.json](results.json).

| Module | Passed | Platform skips | Failures/errors |
|---|---:|---:|---:|
| `core/security` | 423 | 24 | 0/0 |
| `core/database` | 1096 | 0 | 0/0 |
| `adapters/local-rpc` | 208 | 0 | 0/0 |
| `adapters/app-gateway` | 1317 | 0 | 0/0 |
| `ui/app` | 577 | 0 | 0/0 |

Database includes the enabled 15 actual TCP methods, with no database skips.
Android and both iOS Kotlin target compilation passed. The 24 platform skips
are Windows DPAPI (10), Windows original AES-GCM (5) and macOS Keychain (9).
These existing regression checks do **not** execute the new Android native
reader grammar on Linux. **Independent focused/native protected-seed execution:
NOT_RUN. Independent source review: not claimed.** Existing tests, assertions
and frozen designs remain unchanged. This is not installed/native qualification.

Commands from `apps/pos`:

```text
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64
```

The TCP executors use their existing explicit disposable namespace fixture.
Raw logs, XML, local operational settings and fixture details remain private;
public records retain source/command/outcome/XML hashes and meaningful limits.
Kotlin target compilation is not an Apple framework link or runtime execution.

## Retained Android pair

A matching app/runtime-test pair passed assembly, fatal lint, the identical single
retained signer, v2/v3 signatures, alignment and package/SDK checks. Min API24,
target API37; application nondebuggable, runtime-test APK debuggable.
[Exact source, sizes, hashes and certificate](android-package.json).
**Not installed, launched, instrumented or uploaded.** APK bytes and signing
material remain local; earlier packages retain their earlier source bindings.

## Remaining development

The delegated seed helper remains unregistered. It still requires the actual
chronological creator/census and complete initial-image semantic join, a distinct
native origin, subsequent per-actor replay and complete cold closure. The guarded
creation writer, prepared-child settlement, original lookup/cancel/restart recovery,
client journal, RPC and shared creation UI are unfinished. Complete administration/
role/delegation/defaults and native STORAGE/PEPPER/Desktop/Apple composition remain
required. Those are implementation obligations, not deferred-device substitutes.

Retained financial/original application remains RECORDED with finalization
DISPATCH_PENDING followed by signal 9; renewal remains REFRESH_PENDING with
`original_revoked=false`. This work does not rerun/resolve those records, infer a
rollback or redispatch a financial original. The original unsplit 30,000-ms native
budget remains unchanged. #13/#59/#3/#2 remain open. No development/platform/owner
acceptance is claimed. Central stays held; `kira-manga/test` stays PUBLIC.
No Actions, PR/release/deployment or visibility operation ran.
