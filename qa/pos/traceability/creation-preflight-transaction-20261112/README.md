# Same-transaction employee-creation preflight — 12 November 2026

Clean source **`a00d830336e21ecd4d251845646b6eef91c8b3f8`** binds the creation input census to the actual
live zero-write Room transaction. **Employee creation remains unavailable.** The
existing scanner still unconditionally holds this family; this increment adds no
writer, native child settlement, original recovery, client journal, RPC mutation
or account-creation UI.

## Source behavior

The authenticated no-effect review now borrows a privately constructed input
comparison. It reads the creator's actual account/policy/admission/issuance on
that transaction and derives its snapshot from those protected records. Its producer performs the same current grant/transfer-ceiling and
company-defined configuration review, regenerates complete real policy/configuration
and admission bytes, checks target/login/request/throttle absence, and enumerates
the complete bounded protected account census. The authenticated creator must
occur in that census. Zero-write checks bracket these reads.

The comparison retains the exact transaction, actor census, original/creator
identity, revisions, original access window and four protected dependency hashes.
It retains no verifier or plaintext account.
A `finally` retires the transaction/census when the callback returns, throws or is
cancelled. A reference returned or retained outside that callback cannot be reused.
The public `InputsChecked` response remains read-time DATA and contains no comparison.

The separate, still-unwired creation capture now consumes this comparison once
before accepting preflight census data. It checks the same actual transaction,
request/recipient/digest, creator/session/device/generation, account/credential/
policy/admission revisions, original issuer/issuance/deadline and all four actual
protected account/policy/admission/issuance dependency hashes, then checks that the transaction is still current with zero writes.
Atomic consumption retires the comparison before any suspension, including on mismatch
or cancellation. Supplying actor IDs or a public review response cannot seed it.
Original access-window checks remain separate and do not renew the native budget.

This input comparison is neither authority nor an effect permit. Current final
employee/peer dependencies, guarded all-INSERT sealing, actual native final/child
settlement, confirmed close and exact original-first recovery remain mandatory
unfinished integration. No schema, persisted wire, library or native-budget change
is introduced. The completed historical-origin connections retain their
[earlier exact evidence](../created-employee-history-origin-20261112/README.md).

## Executed checks

At clean `a00d8303`, the unchanged existing selection records **3,621 passed,
24 platform skips, zero failures/errors** (3,645 methods). BUILD SUCCESSFUL in 12m 13s.
The preceding clean `752cca08` passed the same selection separately. Both results
are retained; these are two runs of the same methods, not additional case coverage.
All 15 enabled actual TCP methods passed, with no database skips. Android and both
iOS Kotlin compilations passed.

| Module | Passed | Skipped | Failures/errors | Task |
|---|---:|---:|---:|---|
| `core/security` | 423 | 24 | 0/0 | reused |
| `core/database` | 1096 | 0 | 0/0 | executed |
| `adapters/local-rpc` | 208 | 0 | 0/0 | executed |
| `adapters/app-gateway` | 1317 | 0 | 0/0 | executed |
| `ui/app` | 577 | 0 | 0/0 | reused |

[Per-suite outcomes, task execution/reuse and XML hashes](results.json) and
[four source files and hashes](source-files.json) bind the results. No test,
assertion, frozen design or expected outcome changed. Existing regressions do not
qualify successful scoped preflight, proof retirement, mismatch/cancellation,
repeated consumption or a native creation writer. **Focused independent preflight
execution: NOT_RUN; native creation execution: NOT_RUN; independent source review:
not claimed.** Platform skips remain Windows DPAPI 10, Windows original AES-GCM 5
and macOS Keychain 9; they are not native passes.

Commands from `apps/pos`:

```text
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64
```

Actual TCP tests use the existing disposable namespace fixture. Raw logs, XML,
synthetic fixtures and personal execution settings remain private. Kotlin
compilation does not execute Apple native services or installed behavior.

## Matching Android packages

The clean-source application/runtime-test pair passed assembly, fatal lint,
retained single-signer equality, v2/v3 signatures, 16-KiB alignment and package/SDK
checks (min24/target37). Application nondebuggable; test APK debuggable.
[Source, hashes, sizes, signer and limits](android-package.json). **Not installed,
launched, instrumented or uploaded.** APK bytes and signing material stay local;
earlier public downloads keep their separate bindings.

## Remaining development

Complete created-actor cold/replay/current/tip/lineage/relationship/counter
qualification, guarded writer/native settlement/confirmed close, original
lookup/cancel/restart, durable client journal, RPC/shared UI and independent
focused verification remain development work. Complete roles/defaults/delegation,
opaque native STORAGE/PEPPER and Desktop/Apple Master/Client composition remain
unfinished. No Development Complete, platform/Epic completion or owner acceptance
is claimed. #13/#59/#3/#2 stay open; central stays held; auxiliary repository stays
PUBLIC. Financial application RECORDED/finalization DISPATCH_PENDING then signal9
and renewal REFRESH_PENDING with `original_revoked=false` remain unresolved.
No financial redispatch, rollback inference, Actions or visibility operation ran.
