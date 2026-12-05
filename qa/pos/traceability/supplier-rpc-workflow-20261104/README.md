# Supplier RPC integration — 4 November 2026

Implementation owners: #21/#49/#50; production integration: #59. The original
4 November record follows `2faeced6`; the dated correction below follows
`de42bc88`. Each result applies only to its identified source. This does **not** establish
whole-workflow completion, an owner-ready APK, device acceptance or central authorization.

## Supplier revision/result correction — 5 November 2026

The shared directory gateway now applies the existing normalized storage contract
to supplier pages as well as warehouse pages: storage revision must equal domain
revision plus one, without overflow. Supplier committed results must match the
original create/update revision and the canonical production result bytes before
retention, display, pending recovery or acknowledgement. Duplicate JSON fields
cannot be accepted merely because their decoded values match. This changes no
wire or persisted format and adds no authority to a client response.

Source review accepted the correction and confirmed unchanged warehouse guards,
original-operation identity and uncertainty handling. The supporting fixture's
arbitrary revision carriers were made internally consistent with the existing
store format; this is not a new independent numeric oracle for unresolved Q02.
The already-frozen SWF-044/F-WIRE duplicate-field variant now runs through the
existing malformed-result submit, lookup, pending and acknowledgement checks.
Frozen inputs with requirement significance and expected outcomes are unchanged.

**55 focused JVM methods passed; zero failures, errors or skips:**

| Supporting class | Passed methods |
|---|---:|
| `SupplierRpcGatewaySupportingTest` | 30 |
| `WarehouseRpcV1ProtocolSupportingTest` | 6 |
| `WarehouseRpcV1ConfigurationBoundarySupportingTest` | 6 |
| `WarehouseRpcV1GatewaySupportingTest` | 13 |

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*supplierrpcworkflow.*' \
  --tests '*warehouserpcworkflowv1.*' --console=plain
```

These exercise real shared gateway code through controlled ports, **not** genuine
native custody, Room transactions, admitted RPC or restart. They are not added to
the historical 595-method total below. The affected Android compilation attempt
terminated before completion; Android compatibility for this correction remains
unverified. No APK, installed run or whole supplier-workflow pass is claimed.

## Implemented and reviewed

- Fixed supplier Read/Execute/Lookup RPC routes use the actual original Host and
  selected-original Client, official P2pKit 0.8.0-rc11 and a database-owned bridge.
  Bounded typed request/reply codecs retain original operation/actor correlation;
  decoded requests own disposable bearer custody. Other business profiles and
  physical-start certificates are not installed by this attachment.
- The actual Master endpoint borrows the protected writer's current employee,
  session, device, policy and resource authorization. Effective-policy writes
  revoke affected resource SDK sessions independently of surviving identity/status
  sessions. Business commit still uses the existing authoritative transaction path.
- Original supplier Lookup requires the current recovery grant and exact original
  actor/body/profile. It does not require a new supplier-administration grant.
  The historical non-profile recovery contract is unchanged.
- Explicit common LAN selection installs supplier-only application/session/workflow
  services. Android acquires protected device credentials and a separate actor
  allocation ledger before original-target transfer; fresh actual Current precedes
  actor INTENTS acquisition and final interactive publication. Credential storage
  is not used as an intent journal. Reopen/recovery does not create missing history.
- Supplier results are qualified before retention, cursor filtering, display and
  acknowledgement. Unsupported/corrupt retained originals cannot disappear behind
  a caller cursor. Retirement denies publication/work before owned drain and close.

Source and harness review corrected an unsupported `RpcCallContext` member access,
Lookup's extra administration requirement, ownership-only recovery acceptance,
untrusted normalization inside the writer, full-login business-session retention,
and incomplete retained-result qualification. Business sessions now expire within
120 seconds or their shorter employee lifetime; this is source review, not an
executed capacity/lifetime qualification. SDK terminal acknowledgement alone does
not release that session census.

## Compilation

JDK 21; matching official P2pKit 0.8.0-rc11. The initial unsupported context member
references failed compilation and were corrected without removing the fixed typed
registration or authorization-context procedure checks. The corrected run passed:

```sh
./gradlew :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain \
  :adapters:catalog-store:compileKotlinJvm :adapters:catalog-store:compileAndroidMain \
  :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --console=plain
```

The final retained-result correction followed that run. Its affected gateway
JVM/Android compilation is recorded separately below; the Android/Desktop entry
points and shared contracts were unchanged by that private validation correction.
No Apple compilation or installed application run is claimed.

## Automated verification

**595 distinct focused JVM methods passed across compatible runs. Twenty existing
database fixture methods failed before their behavioral assertions and remain
unresolved. The overall integration campaign is not green.** Counts come from
actual JUnit XML, not annotations or earlier checkpoints; corrected methods are
counted once.

| Module | Passed methods | Unresolved failures |
|---|---:|---:|
| core/security | 46 | 0 |
| core/database | 118 | 20 |
| adapters/local-rpc | 167 | 0 |
| adapters/app-gateway | 209 | 0 after the fixture-only correction below |
| ui/app | 55 | 0 |
| **Total** | **595** | **20** |

New supporting checks comprise 11 current-recovery-grant methods, 11 resource
session-cutoff methods, 22 typed wire/custody methods and 30 controlled gateway
methods. They exercise the actual shared helper/codec/session/workflow code but
do not supply genuine native authority, an admitted RPC exchange or a committed
supplier database transaction. The RPC module's full JVM suite passed, as did
the final corrected gateway's JVM/Android compilation.

Security scope: `CurrentSupplierRecoveryGrantSupportingTest`,
`ProjectionAndRecoveryTest`, `AuthorizationTest` and `PrincipalAndSessionTest`.
Database scope: `LocalMasterRpcSupplierResourceSessionCutoffSupportingTest`,
`LocalMasterRpcSupplierWireCodecSupportingTest`, selective session invalidation,
session revocation, authentication-exchange fencing and
`ProtectedLocalSecurityCodecTest`; the failed lifetime fixture is described below.
The wire-only corrected run passed all 22 methods. The separate
`:adapters:local-rpc:jvmTest` run passed all 167 methods.

Gateway/UI focused scope:

```sh
./gradlew :adapters:app-gateway:jvmTest --tests '*supplierrpcworkflow.*' \
  --tests '*applicationauthenticationattachment.*' \
  --tests '*sessionpresentationv1.*' --tests '*sessionzeroaccessv2.*' \
  --tests '*sessionterminalv1.*' --tests '*sessionnoaccessv1.*' \
  --tests '*applicationlanattachment.*' \
  --tests '*FreshDevicePairingWorkflowControlledTest' \
  --tests '*LocalFreshDevicePairingIntentBoundaryTest' \
  --tests '*NewDeviceBranchNamespaceSupportingTest' \
  --tests '*UnsignedPairingContinuationControlledTest' \
  --tests '*UnsignedPairingRetirementDocumentBoundaryTest' \
  --tests '*RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests '*LocalMasterLaunchRecordIndependentPolicyTest' \
  :ui:app:jvmTest --tests '*CredentialEntryFrozenSupportTest' \
  --tests '*CredentialEntryFrozenRuntimeSlicesTest' \
  --tests '*SessionSensitivePresentationFrozenSlicesTest' \
  --tests '*SessionRuntimeFrozenPolicySlicesTest' \
  --tests '*SessionRuntimeFrozenNoAccessSlicesTest' \
  --tests '*RouteRestorationRuntimeFrozenSlicesTest' \
  --tests '*TerminalUiFrozenSlicesTest' --tests '*UkkeraRuntimeTest' --console=plain
```

The first gateway run passed 208 of 209 methods; UI tasks did not run after that
failure. The wrong-scope Current fixture constructed an internally inconsistent
policy, triggering `Effective grant is outside the policy tenant` before sign-in.
Reconstructing its grants at the same foreign scope fixed only the DTO binding:
the response still has the wrong scope and must be rejected before acquisition.
Source review confirmed all refusal/custody assertions and frozen expectations
are unchanged. A targeted rerun of that single method, followed by the above UI
selection, passed **1 gateway +55 UI methods**. No production changes accompanied
either harness correction; successful unchanged methods were not rerun merely
to obtain a green aggregate.

The first focused run passed 46 security methods and 117 database methods. It
also failed one new wire-harness assertion because JSON encoding wraps a destroyed
request's unavailable-bearer exception in `SerializationException`; changing only
that exception binding preserves the frozen refusal and ownership assertions.
Twenty existing `RoomCurrentLocalAuthorizationLifetimeTest` methods failed at
`requireLegacyMasterRoomProfile`, before fixture seeding or behavioral assertions:
`Legacy master opener cannot construct the owned history profile; original native startup required`.
That existing #56/#59 prerequisite remains unresolved; it is not a supplier
behavior pass, an emulator problem or deferred manual acceptance. No guard or
frozen expected outcome was weakened. RPC tasks did not execute in that failed run.
The source-only fixture review confirms a plain-driver substitution cannot fix
this: the owned schema also requires original writer frames for protected writes.
The existing JVM fixture has neither genuine native custody nor its owned driver.
See the [earlier native prerequisite](../employee-policy-native-prerequisite-20261101/README.md).

## Remaining development and acceptance

All **52 whole supplier-workflow cases remain NOT RUN** in the unchanged
[design](../../designs/supplier-rpc-workflow/README.md),
[cases](../../designs/supplier-rpc-workflow/cases.md) and
[fixtures](../../designs/supplier-rpc-workflow/fixtures.json).
The [observable contract](../../contracts/local-supplier-rpc-workflow-v1.md)
remains authoritative. Supporting automation cannot qualify native custody,
actual activated-policy writes, authoritative positive persistence, admitted
RPC, output/commit races, original recovery or restart.

- #59 requires genuine STORE/RPC/APP integration and the current-schema native
  authority fixture; #56/#57 retain missing Desktop/Apple native composition.
- Native ENROLL/REOPEN/RECOVER, actor allocation/reopen, process exclusion, key/head
  continuity, actual selected-original delivery, finite-session exhaustion and
  cancellation/close failures remain unqualified. Conditional delegated recovery
  is not supplied by this original-actor-only supplier Lookup.
- Frozen questions Q01–Q05 remain explicit: special name semantics, numeric
  storage-revision/no-op behavior, exact pagination rules, remaining wire/lifetime
  parameters and Desktop/Apple OS/protection profiles. No policy is invented here.
- Installed/emulator/simulator/physical variants belong in #63; owner acceptance
  is #61. Missing production integration and failed required non-device tests
  remain development work. Other purchasing/POS workflows are not enabled by this
  supplier-only attachment. #49/#50 are not development-complete.
- Android founding #55 remains separate unfinished work. No new APK, runtime pass
  or owner-ready claim; central implementation and verification remain held.
