# Terminal session cleanup — 1 November 2026

Scope: [#50](https://github.com/ukkera/kmp-apps/issues/50) under
[#14](https://github.com/ukkera/kmp-apps/issues/14). Tested production revision:
the commit containing this record, based on `fed8f546ac2970d592ef56c983f78ae6bca616d3`.

## Integrated changes

- Shared runtime/navigation fences old callbacks before replacement, clears private
  presentation despite cleanup errors and prevents authenticated replacement after
  failed cleanup. Shutdown retains exact failed root/entry/session cleanup for retry.
- Entry resources are explicitly closed through the retained root even if the
  external navigation-store owner removed its reference before failed disposal.
- Independent controller/draft cleanup continues after an earlier failure. Failed
  composed presentation callbacks remain retained; successful cleanup releases only
  the exact callback, not a distinct equal callback. Fatal errors stay observable.
- Shared negative lifetime drains retain custody until the whole overlapping cohort
  succeeds. Gateway sign-in/publication stays blocked while an original denial is
  running or has failed, including a late failure after another caller succeeded.
- Gateway shutdown fences delivery, retries retained originals, retires the active
  session and attempts worker cancellation while preserving failures. Credential
  buffers are destroyed even when unclaimed-session cleanup throws.

Sources: [runtime and retained entries](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/UkkeraRuntime.kt),
[navigator](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/navigation/AppNavigator.kt),
[presentation lifetime](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/ui/LocalConfigurationEntryLifetime.kt),
[negative lifetime](../../../../apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/LocalRetailPhysicalLifetime.kt),
[gateway](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalEndpointBranchGateway.kt).
Business commands, persisted/wire formats and original operation identities are unchanged.

## Review and actual results

Source review accepted terminal fencing, independent cleanup, exact failed-holder
retention/retry and concurrent-drain custody after corrections. The presentation
follow-up corrected equality-based removal to reference-based removal. Frozen-test
wiring review kept original expectations and distinguished attempted disposal from
completed resource release. Source conclusions do not establish native close.

JDK 21 focused JVM execution and affected Android production compilation passed:

| Module | Methods | Failures/errors/skips |
| --- | ---: | ---: |
| Shared UI | 66 | 0/0/0 |
| App gateway | 27 | 0/0/0 |
| **Total** | **93** | **0/0/0** |

Ten methods are new terminal-cleanup checks; 83 are selected regressions, including
two synthetic fault-schedule/disposal corrections described below. Exact method
results: [methods.csv](methods.csv). Frozen cases and bounded mappings:
[STC v1](../../freezes/session-terminal-cleanup-v1/README.md) and
[wiring](../../wiring/session-terminal-cleanup-v1/README.md).

Executed from `apps/pos`:

```sh
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.sessionterminalv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionnoaccessv1.*' \
  --tests 'com.ukkera.pos.app.independent.routerestorationv1.*' \
  --tests 'com.ukkera.pos.app.UkkeraRuntimeTest' \
  --tests 'com.ukkera.pos.app.navigation.AppNavigatorTest' \
  --tests 'com.ukkera.pos.app.FoodSourceContinuity*Test' \
  --tests 'com.ukkera.pos.app.FoodMenuCurrentSourceRestorationTest' \
  --tests 'com.ukkera.pos.app.independent.returnrightsauthoringv1.ReturnRightsAuthoringLifetimeTest'
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionterminalv1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionzeroaccessv2.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.sessionnoaccessv1.*' \
  :adapters:app-gateway:compileAndroidMain
```

### Failure history and corrections

- Initial UI execution: **61 PASS / 2 FAIL**. The new external-owner test exposed
  loss of a failed composed callback during later root retry. Production retention
  was corrected; the frozen test was not weakened. The older runtime test's original
  assertions passed, but final disposal encountered its permanent synthetic fault.
  Its fixture now resolves that same fault only in final disposal, after assertions.
- Next UI execution: **65 PASS / 1 FAIL**. The added return-rights regression's
  initial error/purge assertions passed; its later retirement correctly retried the
  still-failing callback. The unchanged RA-A15 freeze specifies no permanent fault;
  the harness now explicitly resolves the same synthetic fault after all initial
  failure/purge assertions and before its later retirement phase. No assertion,
  frozen input or production authority was reset or changed.
- Gateway harness initially failed compilation on an erased generic type check;
  `Authenticated<*>` preserves its boolean assertion. Earlier Android compilation
  also required qualifying two invariant calls as `kotlin.check`. These failed
  attempts are not passing test results. Final checks above passed after correction.

## What these checks establish — and do not

The new methods exercise real Runtime/Navigator/Koin/entry/controller code with
controlled session/private replies and negative cleanup faults. Four gateway methods
also close and reopen real encrypted client credential/intent-journal readers and
compare retained secret-free credential observations. Barrier schedules execute
actual shared denial paths, not genuine native physical-session closure.

The gateway intent journal is empty; UI pending-operation data is display metadata.
This is **not** original payment/physical-evidence preservation or zero-delta Master
ledger proof. Controlled sign-in/current replies do not establish genuine employee
admission, current Master permission, RPC disclosure or successor authentication.
Mounted navigation/rendered privacy surfaces, native provider close, independent
healthy-client continuity and positive business/restart recovery remain unverified.

All **22 complete shared STC groups and nine native/device groups remain NOT_RUN**;
passing bounded slices does not pass their remaining layers/variants. Required
non-device production integration remains #59. Genuine remote captured-peer/scoped
serving/exact-close integration remains #49, with official P2pKit
[#531](https://github.com/p2pKit/P2pKit/issues/531) open; missing Desktop/Apple
composition remains #56/#57. These are implementation dependencies, not deferred
manual tests. #50 is **not development-complete**.

Deferred installed/emulator/simulator/device cases are tracked in
[#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance in #61.
No new APK or owner-ready/full-local claim. Central implementation and verification remain held.
