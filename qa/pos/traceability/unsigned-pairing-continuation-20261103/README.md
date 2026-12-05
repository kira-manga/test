# Known-unsigned pairing continuation — 3 November 2026

Scope: #49 → #16 → #3, following `e1f414b`. This record applies to the source
committed alongside it. Central implementation and verification remain held.

## Integrated application path

The shared coordinator, original-bound intent journal and bilingual setup now
connect explicit original-Master retirement → exact canonical retirement document
R → explicit same-target successor allocation → separately reviewed/prepared,
predecessor-linked I/C/P → separate retained-admission handoff. Android forwards
to the existing native Master/client and supplies native target/document adapters.
Recovery of the current successor allocation is read-only: it verifies retained
retirement bytes, original lineage, allocation completion and SDK identity DATA
without allocating, signing, constructing a Kit or writing snapshots.

- Acknowledged intents precede effects. Unknown or lost replies retain their
  exact attempt; recovery cannot redispatch or allocate a replacement.
- An actual recovered R is required to confirm retirement; cached phase labels
  and admission no-effect do not supply that evidence. Submitted admission or
  uncertain head/custody/signing state remains blocked.
- Known unsigned describes the Master endorsement. Target P may already exist.
  A genuinely retained empty initial allocation without signing intent can
  continue with exact no-P R; absent files or uncertain signing cannot.
- Additive response-cycle records retain the initial V1 records and all
  predecessors. Existing wire/storage formats remain unchanged. Bounds remain
  256 total allocations, 4 MiB native retention, 300,000 ms original Master
  deadline and 30,000 ms operation watch. R's inclusive document maximum is
  2,187,264 bytes; existing I/C/P limits are unchanged.
- Retirement/allocation never approve, admit, create sessions, attach RPC,
  revoke an admitted device or perform business/stock/money operations. Current
  authoritative native Master checks remain independent of client/UI state.

## Review and verification

Source review accepted the bounded common, native and document/UI changes after
corrections to no-P retirement, continuation failure presentation, R-review
preservation during P recovery, missing-cycle refusal and literal origin
comparison. The Android runtime forwarding correction was separately reviewed;
its exact-ID delegates preserve current-lifetime pre/post checks and stale
unavailable results. Frozen-wiring review preserves the v1/v2 distinction.

Common metadata compilation passed after replacing JVM-only `toSortedMap()` with
common-compatible sorted entries. Android gateway and local-testing application
Kotlin compilation passed after adding the missing retirement/recovery forwarders
through `AndroidLocalBranchRuntime`.

The first executable gateway selection completed 78 methods: 77 passed and one
handoff-journal assertion failed. Review confirmed a test-wiring error: explicit
retained handoff permits the matching successor's review-only identity metadata,
while forbidding approval/admission. The correction keeps pre-handoff journals
empty and checks that the handoff contains only that identity, with no authority,
attempt, terminal, event or unrelated call. Production and frozen expectations
were unchanged. The focused retry passed **all 16 continuation methods**, with
zero failures/errors/skips. Together with the earlier compatible **60 regressions
and two retirement-document methods**, **78 distinct methods have passing
outcomes**; this is not a single all-green 78-method run.

Relevant standard selections, run sequentially from `apps/pos`:

```sh
./gradlew :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin --console=plain
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.unsignedpairingcontinuation.*Test' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow.FreshDevicePairingWorkflowControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow.LocalFreshDevicePairingIntentBoundaryTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.retaineddeviceadmissionworkflowv1.RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.employeepolicyauthoring.EmployeePolicyAuthoringCoordinatorAdmissionTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordIndependentPolicyTest' --console=plain
```

The first compilation failed on the common-incompatible sorting call. A later
combined compilation failed from JVM GC thrashing before completing its requested
tasks. The retry completed common/Android library compilation, then application
compilation exposed the missing runtime forwarding methods.
The corrected targeted Android compilation passed. Prior failures are retained;
unfinished selections are not counted as successful.

The first test compilation also failed on a nonexistent view action-ID property.
The wiring correction compares the same expected ID against the selected view's
challenge; no frozen expectation or production code changed.

## Evidence boundary and remaining work

The [18 new methods and mappings](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/setup/independent/unsignedpairingcontinuation/README.md)
exercise common coordinator/journal/codecs with controlled ports and synthetic
DATA. Document specimens establish controlled bounds/copies, not SAF or genuine
R signatures. Restoration reuses in-memory retained state, not durable native
process restart. Finite-cycle checks cover only one original and one successor,
not the full 256-allocation or native capacity boundary. Unrelated port calls
and admission journals are observed; real stock/cash/audit values are not.

All ten whole UPRC-v1 cases and both whole UPRC-v2 cases remain **NOT RUN**.
V1's overbroad grouped absent-P refusal is not reported as passed; the separately
frozen v2 addendum distinguishes actual known-empty allocation from missing
sources/uncertain signing. Native signatures, SDK custody, current protected
authority/admission races, actual retention/SQLite/history and restart require
genuine integration in #59. Platform/document/lifecycle variants are in #63;
owner acceptance is #61. These boundaries remain unverified.

Additional-device authentication, affected-session withdrawal histories, protected
same-Master remote host/client composition and other native platforms remain
unfinished (#49/#50/#51/#56/#57). Official P2pKit rc10 is consumed; upstream
[#540](https://github.com/p2pKit/P2pKit/issues/540) remains open for factory-owned
RPC identity readback, not this standalone continuation. No #49 closure, runnable
owner-build or product-acceptance claim is made.

Sources: [public contract](../../contracts/LOCAL-UNSIGNED-PAIRING-CONTINUATION.md),
[unchanged v1](../../designs/unsigned-pairing-continuation/cases.md),
[v2 addendum](../../designs/unsigned-pairing-continuation/cases-v2.md), and the
source/test links in the mapped test record above.
