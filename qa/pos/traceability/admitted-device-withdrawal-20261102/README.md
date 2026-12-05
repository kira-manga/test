# Additional-device withdrawal and admission history — 2 November 2026

## Implemented source boundary

The shared production writer has a separate V2 evidence profile for withdrawal
of a distinct revision-zero admitted device by a currently authorized employee
on the original cohost. It captures the complete account census and exact actual
protected sealing images: target admission UPDATE, every affected account UPDATE,
and the original audit INSERT. Zero affected accounts is supported. Predictions
and a target BEFORE digest are declarations, not native admission origins or grants.
The V1 self-cohost profile, codec and predicates are unchanged.

The native-history scanner supports the first withdrawal with **no ACTIVE target
sessions**. It requires an earlier, already reduced genuine CONSUMED admission,
the current original-cohost operator/session/policy proof, a matching native final
decision and the complete chronological account census. Its actual admission
predecessor, literal target AFTER and original audit must close through native
EVENTS, LINEAGE and current census. Original admission INSERTs, immutable completion
and original throttle images remain independently required. The target UPDATE
changes its current tip without adding another admission key; the operator audit
is counted separately. An unexplained successor or target-session history remains
held; no effect is silently dropped.

Source: `apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/`:
`RuntimeDeviceRevocationEvidenceV2.kt`, `RoomLocalDeviceRevocationFrame.kt`,
`RoomRuntimeHistoryFrame.kt`, `RuntimeDeviceAdmissionHistoryJoin.kt`,
`RuntimeEmployeeEnrollmentHistoryJoin.kt`, the original/employee authentication
replays and `RuntimeHistoryScanner.kt`.

## Verification

**Source review accepted.** No concrete defect was found in the bounded producer,
V1 separation, zero-target-session consumer, pass ordering, literal closure or
mutation/image/tip accounting. This is source review, not native execution.

Common metadata and Android database compilation passed. Focused JVM execution
completed across 2–3 November 2026: **93 methods passed**, zero failures, errors or
skips:

| Selection | Actual result | Evidence scope |
| --- | --- | --- |
| Additional-device V2 supplementary methods | 15 passed | Controlled declaration/profile and pure preservation slices only |
| Protected security codec regressions | 56 passed | Existing protected payload codec checks |
| Access issuance codec regressions | 20 passed | Existing immutable issuance codec checks |
| Policy-activation audit value regressions | 2 passed | Existing complete canonical audit-value DATA checks |

The V1 evidence source is unchanged from `e970b92`; V1 rejects V2 bytes in the
new selection. This is not exhaustive native V1 revocation/restart acceptance.
No failed test or production correction was needed in these two verification
runs. No APK assembly, emulator or device run was performed for this increment.

Commands from the POS Gradle root, using JDK 21 and the configured Android SDK:

```sh
./gradlew :core:database:compileCommonMainKotlinMetadata :core:database:compileAndroidMain --console=plain
./gradlew :core:database:jvmTest \
  --tests com.ukkera.pos.database.independent.admitteddevicewithdrawal.AdmittedDeviceWithdrawalV2SupplementaryTest \
  --tests com.ukkera.pos.database.ProtectedLocalSecurityCodecTest \
  --tests com.ukkera.pos.database.LocalAccessIssuanceCodecTest \
  --tests com.ukkera.pos.database.independent.policyaudithistoryvaluev2.RuntimePolicyActivationAuditValueFrozenTest \
  --console=plain
```

The [supplementary test mapping](../../../../apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/independent/admitteddevicewithdrawal/README.md)
explicitly distinguishes substituted identity/policy declarations, pure account
preservation and profile/sequence checks from actual native authority, protected
sealing, SQL settlement or restart.

## Remaining verification and implementation

All eight [ADAH frozen v1 cases](../../designs/admitted-device-authentication-history/README.md)
remain **NOT RUN**. No genuine admission → withdrawal → settlement → confirmed
close/full reopen → original lookup test has executed. No native-origin,
complete-history, current-authority/race, target login, RPC, installed/device or
owner-acceptance PASS is claimed by the supplementary checks.

Required genuine non-device production integration remains #59 work. The legacy
JVM test opener does not implement the current owned Room schema/native custody
composition; it must not be made accepting merely to run this boundary. Native
JVM/iOS composition remains #56/#57. Histories with affected target sessions need
their genuine earlier authentication/transport and complete effect joins before
acceptance; additional-device login and same-Master remote serving remain
#49/#50/#51. Official P2pKit factory-owned RPC identity readback remains upstream
[#540](https://github.com/p2pKit/P2pKit/issues/540); it does not block this same-cohost
withdrawal source path. No SDK fork is introduced.

Deferred installed/device runs remain #63; owner acceptance remains #61. This
increment does not close the broader implementation Issues or qualify the product.
Central implementation and verification remain held.
