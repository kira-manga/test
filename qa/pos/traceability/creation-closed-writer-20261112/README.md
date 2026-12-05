# Closed delegated-creation writer component — 12 November 2026

The internal staging component now connects the complete protected creation input
census to the actual ordered encrypted INSERTs and native capsule preparation.
**Employee creation remains unavailable.** No public service, RPC/UI mutation or
accepting native history family was enabled. The chronological scanner's explicit
creation hold remains unchanged. This component is not a complete creation operation.

## Source behavior

`RoomLocalEmployeeCreationFrame.stage` checks the same source/store/database,
current original creator and peer, target-bound ADMINISTER permission, and the
complete company-defined grant/configuration/absence/census review on one live
zero-write transaction. A supplied credential must bind the exact new actor at
revision zero. The borrowed comparison is consumed once before any write.
Refused input reviews attach the existing zero-write administration observation
frame, preserving final dependency/currentness and normal-close checks. Both staged
and refused handles require post-return checking before a future caller may
present an outcome.

The closed staging body inserts ACCOUNT, POLICY, CONFIGURATION, account/device
THROTTLEs and the exact ACCOUNT_CREATED audit in canonical D+5 order, where D
is the number of retained device admissions. Every retained device, including revoked devices, receives its initial bucket. It adds
no new device admission, login session, token or approval. Original IDs and digests
are retained; caller-supplied hashes or a public read response cannot replace
actual seal observations.

The same transaction owns a dedicated finalization frame. It checks the exact
write count, unchanged current creator dependencies and all retained admissions,
the full resulting account census, exact login target and complete canonical
read-back hashes of all inserted records. Captured native SQL mutations must be
ordered INSERTs with absent BEFORE rows, exact table/keys, revision zero, the
real storage key and matching protected metadata. Unfinished captures, extra images,
wrong counts and overlapping effect families refuse. Capture begin/completion
requires the exact attached creation frame; another module-visible capture cannot
replace that live owner.

Native preparation retains the canonical original, dependencies, image commitments
and distinct creation evidence. The branch's command/role/recovery commitments stay
unchanged. The actual owner receives the existing protected-final declaration with
the original access window; current peer/source checks bracket final preparation
and post-return. There is no new deadline or separate cleanup allowance.

A staged handle is provisional. It grants no receipt, authority or redispatch.
The future original-owning service still must prove native final/child settlement,
normal outer COMMIT and confirmed close before presenting a result. Failed frames
remain failed through transaction finalization; close drops the borrowed owner,
census, image lists/expected manifest and canonical request buffer. The frame
retains commitments, not the new credential or plaintext seed account.

## Verification

Implementation `25734d88` initially failed JVM/Android compilation because a parent
history counter (Long) was accessed through `.value`. `e9010f5e` corrects that
comparison. The pre-follow-up attempt at clean `e9010f5e` passed the same existing
selection.
`25377d34` adds the refusal finalizer, exact frame binding and terminal manifest
release. All three attempts and their source/log/XML hashes are retained; the failed
attempt is not a database pass or additional coverage.

At clean **`25377d34`**, the unchanged five-module selection
records **3,621 passed, 24 platform skips, zero failures/errors**
(3,645 methods). BUILD SUCCESSFUL in 12m 10s.

| Module | Passed | Skipped | Failures/errors | Task |
|---|---:|---:|---:|---|
| `core/security` | 423 | 24 | 0/0 | reused |
| `core/database` | 1096 | 0 | 0/0 | executed |
| `adapters/local-rpc` | 208 | 0 | 0/0 | executed |
| `adapters/app-gateway` | 1317 | 0 | 0/0 | executed |
| `ui/app` | 577 | 0 | 0/0 | reused |

All **15 actual TCP methods passed**, with no database skips. Android and both
iOS database Kotlin compilations passed. [Per-suite outcomes/task reuse/XML hashes](results.json)
and [four source files/hashes](source-files.json) bind the results. No tests,
assertions, frozen expectations, schema or compatibility-sensitive wire changed.
Native Windows/macOS platform skips remain unverified native cases.

Commands from `apps/pos`:

```text
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64
```

These are unchanged regressions and compilation checks. They do **not** execute or
qualify a successful creation batch, new frame failure interleavings, native
creation/cold rejoin, settlement or close. **Independent focused staging execution:
NOT_RUN; native creation execution: NOT_RUN; independent source review: not claimed.**
Raw logs, XML, synthetic fixtures and personal execution settings remain private.

## Remaining integration

Full native creation-history closure/qualification, the original-owning public
service and guarded dispatch, original cancel/restart, native settlement/confirmed
close, client journal/RPC/shared UI and focused independent qualification remain
unfinished. Keep the history hold. Current owner downloads retain their earlier
application source `a00d8303` and do not include this component.
[Package/readiness record](../owner-test-packages-20261112/README.md).
