# iOS P1 approved implementation addendum

**Design:** `foundation-installed-application-identity-v3`
**Status:** implementation addendum, **runtime NOT RUN** on iOS or any device.
**Implementation base:** `37f8285b`; selectively integrated at `aa1934c2` on top of
`dd68534e`, retaining `611e064f` owner approval and Android permission changes.
**Owner decision:** the root integration records the 9 November 2026 conditional
approval in [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md). This addendum does
not edit or reinterpret that record. It records the additive implementation
boundary and the precise native proof/limitations.

## 1. Preserved historical boundary

The frozen V2 contract and its independent tests remain unchanged. In
particular, `SelfOwnedInstalledIdentityV2.accept*`,
`SelfOwnedInstalledTargetBindingV1.accept*` and
`SelfOwnedInstalledTargetBindingWireV1.decode` still return
`REFUSE_POLICY_PENDING` for the historical iOS path. They are not rewritten to
claim that the old oracle always meant approval.

The owner-approved implementation is a separate, additive policy boundary:

| Surface | Historical behavior | Approved P1 behavior |
| --- | --- | --- |
| `SelfOwnedInstalledIdentityV2` | iOS identity-bearing paths remain `REFUSE_POLICY_PENDING` | Not changed |
| `SelfOwnedInstalledIdentityIosPolicyV1` | Not present historically | Accepts iOS target/preparation DATA only with native evidence and the exact expected target |
| `SelfOwnedInstalledTargetBindingV1` | iOS binding remains `REFUSE_POLICY_PENDING` | `acceptApprovedIos*` creates an iOS binding from native evidence |
| `SelfOwnedInstalledTargetBindingWireV1` | iOS binding decode remains `REFUSE_POLICY_PENDING` | `decodeApprovedIos` requires the exact expected target and fresh native evidence before returning an approved binding |
| `IosInstalledApplicationIdentity` | Marker observation only; accepted identity still refused | Adds native evidence and production acceptance/binding entry points |

No V2 target, preparation, signing-message or signed-envelope byte changes. No
legacy Android V1 byte, AAD, history format, SDK association, employee/device
authority or Master authority changes.

## 2. Approved policy identity

`SelfOwnedInstalledIdentityIosPolicyV1` is the additive policy object:

- `POLICY_ID = ukkera.installation/ios-active-app-approved/v1`
- `POLICY_VERSION = 1`
- `OWNER_DECISION = P1_APPROVED_SAME_APPLE_TEAM_SAME_BUNDLE_ID_UPDATE_OR_REPLACEMENT`
- `NATIVE_PROOF = OS_ENFORCED_CODE_SIGNING_APP_ID_KEYCHAIN_ACCESS_GROUP`

It is a policy/API boundary, not a third wire profile. The accepted target is
still exactly the frozen `IOS_ACTIVE_APP_V1` target:

```
string(bundleIdentifier)   # observed active full-app bundle; case-insensitive
string(appIdGroup)         # exact App ID keychain access group
```

The policy accepts only `SelfOwnedIosActiveAppIdentityV2`. There is no
`OTHER`, `UNKNOWN`, Android, macOS, Windows, extension, App Clip, Catalyst,
simulator or caller-supplied Boolean path. The only accepted native proof is a
`SelfOwnedIosNativeCodeSignatureEvidenceV1` created by the iOS observer after
all observation conditions pass.

## 3. What “native code-signature verification” means on iOS

iOS does not expose the macOS `SecCode`/`SecTask` signer-introspection surface.
A macOS-style signature, Team ID, designated requirement, CDHash, entitlement
list or build-time `codesign` output is DATA and is not iOS runtime evidence.
The approved implementation uses the public iOS facts that Apple does enforce:

1. **OS launch/install code-signing enforcement.** Apple states that iOS and
   iPadOS require all executable code to be signed using an Apple-issued
   certificate; third-party code must be validated and signed, and the system
   performs code-signature validation at launch. Apple's provisioning-profile
   technote states that Apple platforms other than macOS will not run arbitrary
   third-party code, that all third-party execution must be authorized by an
   Apple provisioning profile, and that the device checks the profile and that
   the app meets its criteria.
2. **Code-signing-protected keychain entitlements.** Apple documents that the
   `application-identifier` entitlement is added during code signing, is formed
   from the App ID prefix and bundle ID, and is the app's default keychain
   access group. It also documents that Keychain Access APIs call the
   `securityd` daemon, which queries the app's keychain-access-groups,
   application-identifier and application-group entitlements, and that the
   prefix requirement and application-group uniqueness are enforced through
   code signing, provisioning profiles and the Apple Developer Program.
3. **Runtime consequence observed with public APIs.** A query with an explicit
   `kSecAttrAccessGroup` succeeds only when the running process belongs to that
   group. An unauthorized group matches no items (typically
   `errSecItemNotFound`); adding to an unauthorized group returns
   `errSecMissingEntitlement`. The returned `kSecAttrAccessGroup` is
   OS-maintained, not a caller-supplied display string.

The native observer therefore performs the strongest public iOS verification
available in this profile:

- it checks the active full-app iPhone/iPad context and the observed bundle ID;
- it reads the existing marker with the exact explicit App ID group, class,
  service, account, `kSecReturnAttributes`, `kSecReturnData` and
  `kSecMatchLimitOne`;
- it requires the returned `kSecAttrAccessGroup` to equal the target exactly,
  the returned value to equal `UKKERA_IOS_APP_ID_GROUP_MARKER_V1`, the
  accessibility to equal `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`, and
  synchronization to be false;
- only then does it create `SelfOwnedIosNativeCodeSignatureEvidenceV1`.

This is a genuine OS-enforced code-signing consequence, not synthetic signing
or a caller assertion. It proves that the running signed app belongs to the
exact App ID keychain group. It does **not** re-verify the Mach-O signature in
process, and it does **not** prove the Team ID, App ID prefix, signer
certificate, entitlement list, exclusive signer identity or key custody.

## 4. Conditions and refusals

The observer/provider keeps the frozen refusal vocabulary:

| Condition | Result |
| --- | --- |
| Extension, App Clip, Mac Catalyst, iOS app on Mac, simulator, non-iPhone/iPad idiom, background/suspended/terminated process, non-main-thread observation | `REFUSE_UNSUPPORTED_CONTEXT` or `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE` |
| Missing/unreadable `Bundle.main.bundleIdentifier` | `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE` |
| Observed bundle differs from the expected bundle other than case | `REFUSE_IDENTITY_MISMATCH` |
| Marker read succeeds with wrong `agrp`, wrong value, wrong accessibility or synchronizable true | `REFUSE_KEYCHAIN_SCOPE` |
| Marker read `errSecItemNotFound` | `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; unresolved, not proof of non-membership |
| Marker read `errSecMissingEntitlement` or other Keychain error | `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED` |
| Missing/foreign native evidence, wrong proof kind | `REFUSE_SIGNER_TRUST` |
| Evidence target differs from expected bundle/group | `REFUSE_IDENTITY_MISMATCH` |
| Non-iOS target presented to the iOS policy boundary | `REFUSE_PLATFORM_MISMATCH` |

Capture is existing-only. It never creates a transient probe, never deletes or
replaces a marker, and never omits the access group for identity. Marker
creation remains the separate `establishMarkerForInstallation` ceremony
(E3-028), which also refuses simulator/extension/Catalyst/unknown contexts.

The same-team different-bundle case is still refused by the observed bundle
comparison. The accepted same-team same-bundle-ID update/replacement is the
explicit P1 residual; the policy does not claim exclusivity against it.

### 4.1 Case mapping under the approved boundary

| Case | Approved-boundary result |
| --- | --- |
| E3-008-011 | Target/preparation DATA may be accepted only with native code-signature evidence and exact marker/bundle/group; separate key proof remains required for admission |
| E3-008-012 | Marker read errors remain precise and fail closed; success produces evidence only when the explicit group/value/accessibility checks pass; creation remains the separate E3-028 ceremony |
| E3-008-014 | Same-team different-bundle is still `REFUSE_IDENTITY_MISMATCH`; same-team same-bundle update/replacement is the approved P1 residual |
| E3-008-015 | Restart/update preserves the bundle/group target observation; key proof remains separate; version/build/IDFV stay observations |
| E3-008-016 | Reinstall/prefix change/restore/migration classifications are unchanged; a missing marker or key proof is unresolved, never a new identity |
| E3-008-024 | A decoded target/preparation remains DATA; it cannot manufacture key custody, device admission, employee authority or Master authority |
| E3-008-036 | The historical P1-pending oracle and frozen expectations are unchanged; the approved boundary is the separate policy object |

## 5. Production integration

Implemented in `apps/pos/core/security`:

- `SelfOwnedInstalledIdentityIosPolicyV1` — approved target/preparation/signed
  body/signed document acceptance with native evidence and exact expected-target
  checks.
- `SelfOwnedIosNativeCodeSignatureEvidenceV1` and
  `SelfOwnedIosNativeCodeSignatureProofV1` — internal-constructor native
  evidence; no caller Boolean or synthetic provider.
- `IosInstalledApplicationIdentity.verifyActiveAppCodeSignature` — native
  observation producing evidence.
- `IosInstalledApplicationIdentity.acceptActiveAppTarget` — production
  observation → policy → accepted target DATA.
- `IosInstalledApplicationIdentity.acceptActiveAppTargetBinding` — production
  observation → policy → iOS installed-target binding DATA.
- `SelfOwnedInstalledTargetBindingV1.acceptApprovedIos`,
  `acceptApprovedIosTarget` and `decodeApprovedIos` — binding/wire integration.
- iOS branches in the shared binding platform enum and the Windows/macOS native
  key-profile guards. iOS is deliberately not accepted by
  `SelfOwnedNativeInstalledTargetBindingV1`, `SelfOwnedPreparationPacketV2` or
  the native key/journal profile.

The approved signed-body/document functions are DATA-only. They do not verify
the preparation document's signature and do not grant key custody. The native
key possession proof, non-exportable installation key, recovery and any native
Master/Client composition remain E3-009/010 and later cards. An accepted iOS
identity target or binding is never device admission, employee authentication,
Master authority or SDK peer identity.

## 6. Key custody and Master separation

The approved policy does not manufacture key custody. The existing contract
still requires a separate non-exportable installation key in the same App ID
group and a local possession challenge before admission. This addendum
deliberately does not add a key, a software-key fallback, a Secure Enclave
claim or a native owner. If the marker is present but key proof is absent,
unavailable or fails, the separate E3-009/010 layer remains unresolved; this
policy cannot turn that into admission.

The same separation applies to Master authority. The iOS active app may be a
Master-while-active or Client role only after the existing independent
authority/session checks; the identity target does not choose or grant a role.

## 7. Verification status and limitations

**Runtime NOT RUN.** No simulator or physical iPhone/iPad test, Keychain
entitlement test, reinstall/update/restore/migration test, key-custody test or
owner acceptance was executed. The affected common/JVM source and test source
compile, and the iOS source compiles to Kotlin/Native klibs for
`iosSimulatorArm64` and `iosArm64` on the Linux build host. Compilation is not a
native, signature, Keychain or device result.

Precise limitations:

- iOS has no public runtime API to enumerate the running app's Team ID, App ID
  prefix, signer certificate, entitlement list or code-signature blob.
- The proof is the OS-enforced keychain entitlement consequence described
  above; it is not an in-process re-verification of the Mach-O signature.
- The policy accepts the same-team same-bundle-ID update/replacement residual
  explicitly approved by P1; it does not prove exclusivity against that
  replacement.
- The marker must already exist. A read miss is unresolved, not a negative
  membership oracle.
- `identifierForVendor`, device class, app/OS version, active state, marker
  presence and key-proof status remain observations only.
- No App Attest, cloud lease, attestation server, WAN or private API is used.
- Key custody, recovery, same-device restore versus other-device migration and
  all Master/Client runtime composition remain unverified dependencies.

## 8. Primary references

- Apple, [App code signing process in iOS, iPadOS, tvOS, visionOS, and
  watchOS](https://support.apple.com/guide/security/app-code-signing-process-sec7c917bf14/web)
  — mandatory Apple-issued code signing; launch-time code-signature validation.
- Apple, [TN3125: Inside Code Signing: Provisioning
  Profiles](https://developer.apple.com/documentation/technotes/tn3125-inside-code-signing-provisioning-profiles)
  — third-party code authorization by profile; device checks profile and app;
  `application-identifier` is App ID prefix + bundle ID; restricted
  `keychain-access-groups` entitlement prevents impersonation.
- Apple, [Sharing access to keychain items among a collection of
  apps](https://developer.apple.com/documentation/security/sharing-access-to-keychain-items-among-a-collection-of-apps)
  — app ID as a code-signing-protected entitlement and default access group;
  explicit group queries; unauthorized groups match no items; same-team grant.
- Apple, [kSecAttrAccessGroup](https://developer.apple.com/documentation/security/ksecattraccessgroup)
  — item's one access group; explicit query; default/first group distinction.
- Apple, [Keychain data
  protection](https://support.apple.com/guide/security/keychain-data-protection-secb0694df1a/web)
  — `securityd` queries keychain-access-groups, application-identifier and
  application-group entitlements; prefix/uniqueness enforced by code signing,
  provisioning profiles and the Apple Developer Program.
- Apple, [errSecMissingEntitlement](https://developer.apple.com/documentation/security/errsecmissingentitlement)
  — `SecItemAdd` failure for an unauthorized access group.
- Apple, [CFBundleIdentifier](https://developer.apple.com/documentation/bundleresources/information-property-list/cfbundleidentifier)
  — bundle IDs are case-insensitive and identify a single app.
- Apple, [kSecAttrAccessibleWhenUnlockedThisDeviceOnly](https://developer.apple.com/documentation/security/ksecattraccessiblewhenunlockedthisdeviceonly)
  — same-device restore may retain the item; other-device migration does not.

## Integration review corrections — 9 November 2026

The first independent review identified a data-decoding bypass and stale evidence.
`decodeApprovedIos` now requires both the expected target and native evidence; a
crafted wire record alone cannot create its accepted result. Every policy acceptance
re-observes the existing marker through the native reader, including active full-app,
main-thread, exact bundle/group, unlock/accessibility and non-synchronizable checks.
A retained observation does not preserve a past native context. There is no public
revalidation callback or accepting default. The single proof discriminator describes
the observation kind; it is not an independent signer-verification test.

The App ID prefix is not described as a literal observed Team ID. The approved P1
profile uses exact App ID group plus observed bundle and OS-enforced signing/Keychain
entitlements, as specified in the decision record's original question and residual.
No signer certificate, Team ID string, Mach-O verification API or replacement-build
exclusivity is claimed. No application/setup or original-owner composition is added
by this API increment, and native custody/preparation refusal remains intact.

The review's parent-tree objection does not describe the integrated tree: the root
cherry-picked the change, retaining its existing Android permission change and owner
approval. Review of the original child commit is not review of the final root head.
The corrected boundary requires separate focused tests and final-head review; neither
is inferred from the earlier compilation result. Commands and actual outcomes are
recorded in integration traceability rather than treating source claims as evidence.
