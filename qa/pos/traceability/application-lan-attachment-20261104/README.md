# Application LAN attachment — 4 November 2026

Scope: [#49](https://github.com/ukkera/kmp-apps/issues/49) and
[#50](https://github.com/ukkera/kmp-apps/issues/50), under #16/#14/#3.
This is shared/Android source integration and bounded automated verification,
not complete remote employee/business RPC or native/platform acceptance.

## Integrated sources and review

- Shared explicit LAN input, numeric endpoint, role/status and controller actions:
  `apps/pos/ui/app/src/commonMain/kotlin/com/ukkera/pos/app/setup/LocalSetupLanContract.kt`.
- Official P2pKit 0.8.0-rc11 LAN parsing and immutable exact-selection comparison:
  `apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/setup/LocalSetupLanPlatform.kt`.
- Shared coordinator retains the exact Master or fresh target/original action before
  native work, fences old target ceremonies, presents only observed endpoints,
  prevents retarget/recreation, and awaits terminal attachment cleanup separately
  from Master shutdown. Original-status reads preserve the retained Master.
- Android opaque adapters use the actual original Host/selected-Client owners.
  Host retention precedes suspended original-client acquisition; one retained
  acquisition captures actual custody before publication and awaits it on close.
  A cancelled acquisition cannot hide a returned Host from cleanup.
- Common English/Arabic setup UI has explicit review/actions and no inferred network
  defaults. Android hosting presentation observes LISTENING separately from cohost
  publication. Transport grants no admission, employee session or business authority.

Source review covered common ownership, transfer/publication/retirement, native
wrappers and UI. Corrections resolved enabled terminal-state Refresh, the stale
pairing-context notice after deliberate Client transfer, and a compile-discovered
suspend call in synchronous native retention. Review found no further concrete
in-scope defect. This does not establish native behavior or rendered UI execution.

## Verification

JDK 21; official P2pKit 0.8.0-rc11. These affected compilation tasks passed:

```sh
./gradlew :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileDebugKotlin :apps:desktop:compileKotlin --console=plain
```

**108 focused JVM methods passed, zero failures/errors/skips:** 29 new controlled
methods (8 mapper +21 coordinator) and 79 setup regressions. The initial test
compilation found recursive property inference in the harness; explicit property
types resolved it without changing inputs, assertions or expectations. The subsequent
focused run passed. Production sources were unchanged between the successful
compilation and this test-only wiring correction.

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*applicationlanattachment.*' \
  --tests '*FreshDevicePairingWorkflowControlledTest' \
  --tests '*LocalFreshDevicePairingIntentBoundaryTest' \
  --tests '*NewDeviceBranchNamespaceSupportingTest' \
  --tests '*UnsignedPairingContinuationControlledTest' \
  --tests '*UnsignedPairingRetirementDocumentBoundaryTest' \
  --tests '*RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests '*LocalMasterLaunchRecordIndependentPolicyTest' --console=plain
```

| Test class | Passed methods |
|---|---:|
| ApplicationLanAttachmentSettingsTest | 8 |
| ApplicationLanAttachmentCoordinatorTest | 21 |
| FreshDevicePairingWorkflowControlledTest | 23 |
| LocalFreshDevicePairingIntentBoundaryTest | 7 |
| NewDeviceBranchNamespaceSupportingTest | 7 |
| UnsignedPairingContinuationControlledTest | 16 |
| UnsignedPairingRetirementDocumentBoundaryTest | 2 |
| RetainedDeviceAdmissionWorkflowV1ControlledTest | 23 |
| LocalMasterLaunchRecordIndependentPolicyTest | 1 |

The new checks cover verbatim official-parser matrices and refusal/no-effect
boundaries, exact shared Host retention and conflicts, observation-only endpoint
publication, subscriber cancellation/presentation lock, terminal unknown/close,
awaited setup drain, no transport authority or saved launch consent, and shared
unapproved-Client refusal/terminal cleanup. Their script events are controlled,
not real SDK/native results.
Effective expectations: unchanged [v1 cases/fixtures](../../designs/application-lan-attachment/README.md)
plus independently frozen [v1.1 corrections](../../designs/application-lan-attachment/README-v1.1.md).
Four harness sources are in the gateway JVM test package
`com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment`.

## Evidence boundaries and remaining work

The harness uses the real coordinator/official mapper with controlled native ports.
Its scripted original/factory/LAN events are **not** execution of those native/SDK
components. No approved-Master capability is fabricated. Nullable omissions use
existing empty/blank input carriers, not a newly verified nullable API.

- Mapper matrices and common Host retention/status/conflict/lock/close/refusal slices
  are supporting checks, not whole-case native qualification.
- The C10-labelled test exercises full **setup** retirement, which legitimately closes
  the Master; it does not pass frozen C10's LAN-only retirement/no-Master-teardown scope.
- C04 checks shared pre-transfer refusal and exact unapproved-source terminal setup
  cleanup. Native original read failures, genuine approval/transfer and successful
  Client reconstruction are unbound. Its auxiliary Host-shaped conflict changes
  two Client input fields, so it does not verify frozen single-field Client conflicts
  or target/action conflicts.
- Whole ALAN-V01–V04/C01–C13 cases and native/LAN/restart qualifications Q01–Q05
  remain NOT RUN unless separately qualified with all required variants.
- Required genuine current-schema/native authority, persistence, race, RPC and restart
  integration remains [#56](https://github.com/ukkera/kmp-apps/issues/56) →
  [#59](https://github.com/ukkera/kmp-apps/issues/59). Apple adapters #57 and Android
  founding #55 remain separate unfinished work.
- Remote sign-in/refresh, protected business/resource RPC and permission-sensitive
  commit/disclosure remain implementation work. #49/#50 cannot close on this increment.
- Deferred Android API24/API31+, desktop and iPhone/iPad execution belongs in #63;
  owner acceptance remains #61. No APK refresh, installed pass or product readiness
  is claimed. Central implementation and verification remain held.
