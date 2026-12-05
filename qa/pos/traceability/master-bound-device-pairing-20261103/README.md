# Master-bound device-pairing identification

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49), under #16/#3.
This record applies to the source committed with it, following `cf3847b0`.
Central implementation and verification remain held.

## Integrated source

- New inner definition V3 includes the complete original Master SDK DATA from
  authenticated record6. Original V1/V2 encodings, outer V2 purposes, consent,
  endorsement ceremony, admission semantics and deadlines are preserved.
- Shared definition/origin checks and protected Room recapture retain the complete
  value. The actual native Master compares exact original bytes before protected
  advancement and relevant readback. Complete allocation comparisons use values,
  not coordinate object identity; Master acquisition identifiers remain reserved.
- Android target import joins its already retained native challenge/possession to
  the original approved certificate and root announcement. Common policy defines
  exact allocation/identity/root joins and fixed signature messages; native code
  verifies both root-document and endorsement signatures and current native custody.
- Two bounded immutable evidence files reference the existing C/P. Identical completed
  import is existing-only; incomplete/unknown retention is not repaired or retried.
  Approved or uncertain import blocks contradictory unsigned retirement. The existing
  actual-retained-byte capacity and native close rules are unchanged.
- Shared setup and bilingual UI connect original approval/root export, DATA-only
  import/review, explicit native verification and existing-only recovery. Android
  supplies native calls and bounded binary document I/O. Verified selection alone
  grants no admission, employee session, network or business permission.
- Client handoff now checks acquiring/current ownership before publishing a newly
  returned original. Previously captured descriptive originals are not erased.

Bounded source review accepted the common/database, native producer, target
import/readback, transfer/application and test-wiring scopes. The first Android
compilation found `ILLEGAL_DECLARATION_IN_WHEN_SUBJECT` in the new wrapper. Changing
it to an ordinary block with `val result` and `return when (result)` preserved task
ownership and mapping; corrected compilation passed. No security gate was bypassed.

## Automated results

Affected common/JVM/Android module compilation completed **BUILD SUCCESSFUL**:

```sh
./gradlew :adapters:local-rpc:compileCommonMainKotlinMetadata \
  :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain \
  --console=plain
```

The focused security and local-RPC selection completed **BUILD SUCCESSFUL**;
JUnit reports **56 methods, zero failures/errors/skips**:

| Suite | Passed | Evidence boundary |
|---|---:|---|
| `MasterBoundDevicePairingFrozenDataSupportTest` | 9 | New descriptive Master/V3/challenge preservation, full coordinate/commitment and identifier/namespace refusal; malformed/empty/total-over-bound transfer rejection. |
| `LocalMasterOriginalDataSupportingSlicesTest` | 7 | Existing Master namespace and malformed-input support. |
| `NativeSdkAssociationV1DataSlicesTest` | 19 | Existing target association DATA regressions. |
| `NativeSdkAssociationV1CodecBufferSlicesTest` | 7 | Existing target codec/buffer regressions. |
| `LocalRpcOriginalClientHandoffSupportingTest` | 5 | Existing refusal/cancellation/drain support; no successful original is returned. |
| `LocalRpcOriginalHostHandoffSupportingTest` | 9 | Existing common Host refusal/lifetime support. |

```sh
./gradlew :core:security:jvmTest \
  --tests '*MasterBoundDevicePairingFrozenDataSupportTest*' \
  --tests '*NativeSdkAssociationV1DataSlicesTest*' \
  --tests '*NativeSdkAssociationV1CodecBufferSlicesTest*' \
  --tests '*LocalMasterOriginalDataSupportingSlicesTest*' \
  :adapters:local-rpc:jvmTest \
  --tests '*LocalRpcOriginalClientHandoffSupportingTest*' \
  --tests '*LocalRpcOriginalHostHandoffSupportingTest*' --console=plain
```

Android local-testing application Kotlin compilation completed **BUILD SUCCESSFUL**:

```sh
./gradlew :apps:android:compileLocalTestingKotlin --console=plain
```

The initial gateway selection ran **78 methods: 62 passed and 16 failed**.
All failures stopped at initial `SDK_IDENTITY` export: the old continuation fixture
requested `ukkera.pos.synthetic.continuation`, which the earlier new-device branch
namespace requirement rejects before new setup. The new approved-Master import
was not reached. The original failed result is retained.

The independently frozen [UPRC-v3 namespace supplement](../../designs/unsigned-pairing-continuation/README-v3.md)
preserves all six v1/v2 files and the continuation/refusal expectations. The executor
changed only the fresh fixture's shared AppId to its independently derived canonical
branch value plus version comments; production security checks and assertions were
not relaxed. Separate fixture-wire source review accepted the minimal correction. The focused
rerun completed **BUILD SUCCESSFUL: 16 methods passed, zero failures/errors/skips**:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*UnsignedPairingContinuationControlledTest*' --console=plain
```

The earlier 62 passing gateway methods are unchanged by that isolated fixture edit:
`FreshDevicePairingWorkflowControlledTest` (23),
`LocalFreshDevicePairingIntentBoundaryTest` (7),
`UnsignedPairingRetirementDocumentBoundaryTest` (2),
`RetainedDeviceAdmissionWorkflowV1ControlledTest` (23), and
`NewDeviceBranchNamespaceSupportingTest` (7). Their initial selection was:

```sh
./gradlew :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:jvmTest \
  --tests '*FreshDevicePairingWorkflowControlledTest*' \
  --tests '*LocalFreshDevicePairingIntentBoundaryTest*' \
  --tests '*UnsignedPairingRetirementDocumentBoundaryTest*' \
  --tests '*UnsignedPairingContinuationControlledTest*' \
  --tests '*RetainedDeviceAdmissionWorkflowV1ControlledTest*' \
  --tests '*NewDeviceBranchNamespaceSupportingTest*' \
  :apps:android:compileLocalTestingKotlin --console=plain
```

That command failed on the sixteen old-fixture methods and did not complete its
Android application task; the separate Android command above did. Across the
compatible focused runs, **134 distinct methods passed (56 security/RPC +78
gateway)**. This is bounded DATA/controlled workflow evidence, not genuine native
Master/admission, cryptographic signature, persistence or operational RPC acceptance.
The whole UPRC-v3 cases and native layers remain NOT RUN.

## Verification limits and remaining development

The [independently frozen Master-bound v1.0.0 cases](../../designs/master-bound-device-pairing/README.md)
MBP-01–10 remain **NOT RUN as whole cases**. The nine new tests use descriptive,
synthetic DATA only; they create no authenticated record6, genuine approval/root,
native signature/custody or qualified approved-Master capability. They do not
verify a valid approval/root transfer roundtrip, either signature, native force,
unknown-outcome recovery, actual close, persistence, restart or rendered application.
Early construction refusals do not isolate later native gates; malformed B+1 DATA
does not independently isolate the total-size guard or establish unchanged component caps.

The [Client publication cases](../../designs/client-original-publication/README.md)
remain unverified for a successfully returned original. The five existing refusal
tests do not exercise the changed successful-return publication fence; wiring needs
a legitimate original producer, not an accepting factory or reflection workaround.

Still unfinished in #49/#50: Client SelectedHosts consuming qualified native Master
readback, application Host/Client attachment, configured operational LAN and
protected same-Master business ingress/disclosure. Genuine current-schema native
composition and persistence/admission/RPC/restart automation remain #56 → #59;
their absence is development work, not deferred manual acceptance.

Installed Android API24/API31+, Desktop and Apple variants stay pending in [#63](https://github.com/ukkera/kmp-apps/issues/63);
owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).
No refreshed APK, runtime pass, Issue closure or production-readiness claim.
Official P2pKit 0.8.0-rc11 is unchanged; no library fork or SDK build was introduced.

## References

- [Behavior contract](../../contracts/master-bound-device-pairing-v1.md).
- [Shared native-verification policy](../../../../apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalDevicePairingApprovedMaster.kt)
  and [DATA transfer](../../../../apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/LocalDevicePairingMasterTransfer.kt).
- [Android target](../../../../apps/pos/core/security/src/androidMain/kotlin/com/ukkera/pos/security/AndroidDevicePairingTarget.kt),
  [shared setup](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalSetupCoordinator.kt)
  and [supporting tests](../../../../apps/pos/core/security/src/jvmTest/kotlin/com/ukkera/pos/security/independent/masterboundpairing/).
