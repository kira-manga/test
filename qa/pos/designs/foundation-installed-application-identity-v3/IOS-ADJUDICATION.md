# iOS identity adjudication — E3-008 v3

**Status:** design adjudication, **NOT RUN** on iOS or any device.
**Decision owner:** lead/owner for P1 only. All other statements are design
conclusions from the permitted original requirements and public Apple
documentation. P1 remains **PENDING**; this document does not choose it.

## 1. What the original requirements actually require

The permitted requirements ask for a genuine native installed-application/device
identity that:

1. admits the installed application/service and rejects a foreign application
   context within a qualified local threat model;
2. remains separate from employee authentication, device admission, key custody,
   storage/namespace, OS session and Master authority;
3. preserves original keys, history and pending evidence across supported
   restart/update paths and refuses rather than invents a new identity;
4. works during local setup and offline reopen without a recurring cloud lease,
   WAN or attestation-server dependency.

They do **not** require a new universal "exclusive runtime signer introspection"
API. They do require truthful native evidence, no accepting fallback and no
weaker identity/authority to obtain success. The absence of `SecCode`/`SecTask`
on iOS is not the whole conclusion: the App ID keychain access group is a
different public, code-signing-protected anchor, and §3 evaluates it.

## 2. Public alternatives evaluated

| Alternative | Public availability and actual fact | Verdict |
| --- | --- | --- |
| `SecCodeCopySelf`, `SecCodeCheckValidity`, `SecCodeCopySigningInformation`, `SecCodeCopyDesignatedRequirement`, `SecRequirementCopyData`, `SecTaskCreateFromSelf`, `SecTaskCopyValueForEntitlement` | Apple documents these for macOS and Mac Catalyst, not iOS/iPadOS. Mac Catalyst availability is not iOS availability. A macOS-style signature/Team ID/DR/CDHash supplied as iOS DATA is not native iOS evidence. | Rejected on iOS; still used on macOS. |
| `Bundle.main.bundleIdentifier` alone | Public and observable; Apple says bundle IDs are case-insensitive and uniquely identify a single app. But a string/Info.plist value alone is not an OS-enforced proof that the running binary is the admitted install. | Necessary observation, insufficient alone. |
| `UIDevice.identifierForVendor` | Public observation; Apple documents that it can change when the user deletes all vendor apps, and it is not a stable installation/authority identity. | Observation only; rejected as identity. |
| App Store receipt / `appStoreReceiptURL` | Not universal across development, ad-hoc/enterprise and store installs; receipt validation is a separate deployment procedure, not a runtime app-ID-keychain binding; no offline universal guarantee for all supported installs. | Rejected as the primary anchor. |
| DeviceCheck / device-level bits | Device-level, server-oriented service; not an installed-application principal and not a local identity proof. | Rejected. |
| Keychain access group alone, without an explicit group and existing item | A query that omits `kSecAttrAccessGroup` searches all allowed groups. The first configured keychain group may be the default, and a custom/shared group may be first. An app group can also be used as a keychain group. None of those facts proves the app ID. | Insufficient and ambiguous. |
| **App ID keychain access group + existing marker + exact observed `agrp`** | Apple: the app ID is the `application-identifier` entitlement, formed from the App ID prefix and bundle ID; it is protected by code signing. Apple also states that app IDs are unique across all apps and that the app ID group is private to the app, with the same-team explicit-grant caveat. An existing item in that exact group, read with an explicit group, returns an OS-maintained `kSecAttrAccessGroup`; success proves the running signed app belongs to the group. | **Chosen** as the signed principal/deployment binding, with a separate key-custody proof and P1. |
| App Attest | Apple: device support varies (`isSupported`); `generateKey` creates a Secure Enclave key; `attestKey` accesses a remote Apple server; assertions are local but verification is designed for a server that stores the attested public key and counter. Keys remain valid through app updates but do not survive app reinstallation, device migration or backup restore. Apple explicitly says an app cannot trust its own logic to verify the attestation. | Not mandatory. Evaluated and rejected as the local identity anchor; see §4. |

## 3. Chosen iOS identity property and proof obligations

### 3.1 Property

Under threat model P1, the running app is accepted as the admitted installed
application only when all of the following hold:

1. the active full app's observed bundle ID matches the signed target bundle ID
   (case-insensitive, per Apple);
2. a durable non-secret marker item exists in the exact App ID keychain access
   group named by the target, and a read-only query with that explicit group
   returns the item with an identical `kSecAttrAccessGroup` and the fixed marker
   value;
3. the separate E3-009/010 key custody proof establishes a non-exportable
   installation key in the **same** App ID group and proves possession by a
   local challenge signature.

The first two facts establish the signed app/deployment binding. The third
establishes key possession. None of them alone grants Master/employee/device
authority; current Master authority remains separate.

**Current status:** while P1 is pending, the identity factory returns
`REFUSE_POLICY_PENDING` even when all three facts are present. The property above
is the *conditional* property, not a current acceptance claim.

### 3.2 Why this is an OS-enforced fact, not a bundle-string claim

- The App ID group is part of the code-signed `application-identifier`
  entitlement. Apple's keychain documentation says the app ID is stored in an
  entitlement protected by code signing and that no other app can use it (the
  same-team explicit-add caveat is discussed below).
- A keychain item belongs to exactly one access group. A query with an explicit
  group either returns an item in that group or no item. The returned
  `kSecAttrAccessGroup` is OS-maintained; it is not a caller-supplied display
  string.
- A foreign app signed without that group cannot read the marker or key. A
  foreign app with a different bundle ID also fails the observed bundle
  comparison. On a non-compromised OS, two apps cannot coexist with the same
  bundle ID.
- The marker is not a probe: it is durable, versioned, non-secret and created
  once at installation. A transient probe would be a mutation and is
  prohibited. A read miss is ambiguous and unresolved, not "not authorized."

### 3.3 The actual residual (F-02)

Apple documents that another app signed by the **same team** can be added to the
app's default App ID group via the `keychain-access-groups` entitlement. Such an
app normally has a **different bundle ID**, and this profile requires the
observed bundle to match the target. Therefore:

- A same-team **different-bundle** app explicitly granted the target App ID
  group is **refused** by the bundle comparison
  (`REFUSE_IDENTITY_MISMATCH`). It is **not** the P1 residual.
- A same-team **same-bundle-ID** build automatically has the same App ID (no
  explicit group grant is needed), passes the bundle comparison, can read the
  marker and can use the group-scoped key. On iOS this is an update/replacement
  of the same installed app. **This is the actual P1 residual.**
- A different-team app cannot obtain the target App ID group (the group is tied
  to the app ID/prefix), so the group read fails even if the bundle comparison
  were bypassed. The exact team is not observed at runtime; the prefix is not
  equated with the Team ID.

The same-bundle-ID update is the iOS instance of the same signing-key/deployment
trust boundary used by Windows publisher updates and macOS Team ID updates. That
boundary may legitimately be accepted, but the owner question must be about the
actual accepted case, not about a different-bundle explicit grant that the
profile rejects.

### 3.4 Explicit limits

- No claim of Team ID, App ID prefix, entitlement list, default group, first
  group, custom group, app group or exclusive signer identity is made.
- The prefix is an App ID prefix; Apple's TN2311/QA1879 state it is not always
  the Team ID. The design never equates them.
- The app ID group can be granted to another same-team app by the deployment's
  own provisioning action; the different-bundle case is refused by the bundle
  comparison, and the same-bundle case is P1.
- Keychain read errors are precise: Apple documents `errSecMissingEntitlement`
  for `SecItemAdd` with an unauthorized group, while an unauthorized query
  matches no items (typically `errSecItemNotFound`). A read miss is unresolved;
  it is never treated as proof of non-membership or as an identity mismatch.
- Marker persistence across reinstall is not assumed. If the marker or key proof
  is absent after reinstall/restore/migration, the result is unresolved/recovery,
  not a silent new installation identity.
- The marker uses `WhenUnlockedThisDeviceOnly`. Apple documents that such an item
  "can be restored to the same device that created a backup, but it isn't
  migrated when restoring another device's backup data." Therefore **same-device
  restore** is not migration: the marker may be present; the key proof is a
  separate fact and may be absent; both are revalidated against the same
  installation/device coordinates. Only **other-device migration** is
  non-identity-preserving; no private keys are cloned.
- App Attest is not required and adds no hidden network dependency.

### 3.5 Same-device restore versus other-device migration (F-04)

| Outcome | Same-device restore | Other-device migration |
| --- | --- | --- |
| `ThisDeviceOnly` marker | Can be restored to the same device | Not migrated |
| Key proof | Separate; may be absent/unavailable | Separate; no cloning |
| Coordinates | Revalidate the same installation/device coordinates | Device/installation differ; do not adopt the old installation |
| Result with marker + key proof + same coordinates | May preserve identity, subject to P1; current `REFUSE_POLICY_PENDING` | Not applicable; marker absent |
| Result with marker present but key proof absent | `REFUSE_UNRESOLVED`; no new identity, no replacement key | `REFUSE_UNRESOLVED`/recovery |
| Result with marker absent | `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/`REFUSE_UNRESOLVED` with recovery | New authorized preparation required for the new installation |

The contract must never state a blanket "restore is not identity-preserving."
It distinguishes the two cases and the separate marker/key evidence.

## 4. App Attest — precise evaluation

Apple's public App Attest documentation establishes:

| Fact | Consequence for this design |
| --- | --- |
| `DCAppAttestService` is available on iOS/iPadOS 14+; `isSupported` can be false, and Apple says unsupported apps should gracefully bypass the service. | Cannot be a mandatory identity anchor across the supported iOS profile. |
| `generateKey` creates a hardware-based key in the Secure Enclave; the key ID must be persisted by the app. | Useful optional assurance, but the key is an app-instance key, not a general installed-app principal. |
| `attestKey` "accesses a remote Apple server"; `serverUnavailable` means retry later with the same key. | Initial attestation cannot be completed during an offline local setup. A mandatory use would add a new external-server prerequisite. |
| Attestation must be verified by a server, not trusted from app logic; Apple explicitly says a compromised app can falsify self-checks. | In a local-only POS, the relying party would be the same app/process, so local self-verification would not provide the intended guarantee without an independent verifier. |
| Assertions are generated locally, but verification requires the stored attested public key and a monotonic counter; the assertion's `rpId`/App ID hash and counter must be checked. | Offline assertion checks are possible after enrollment, but enrollment is not offline and the verifier must be independent. |
| Keys remain valid through regular app updates but do not survive app reinstallation, device migration or backup restore. | App Attest cannot be the stable installed identity across reinstall/migration; treating key loss as identity-changing would be an additional policy, not a local-only anchor. |
| App Attest uses the App ID and requires the app ID to be registered; the app clip uses the full app identifier. | It is an app-instance attestation, not a replacement for the local app-ID group + key-custody binding. |
| Apple recommends storing the verified public key and receipt server-side and using the receipt for fraud metrics. | A central verifier/telemetry path would be a new external dependency and is outside this local E3-008 slice. |

**Decision:** App Attest is **not** a mandatory dependency and is not a target
field. A future central-assurance card may add it as an optional, explicitly
networked assurance layer, with its own policy, availability handling, receipt
custody and privacy review. It must not be silently required for local setup or
offline reopen.

## 5. P1 — the only irreducible owner question

**Question P1:** Is a **same-team, same-bundle-ID** build of the installed iOS
app — an update/replacement that automatically has the same App ID keychain
access group — inside the accepted local signing trust boundary?

The separate decision record is [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md).
P1 remains **PENDING_LEAD_OWNER_CONFIRMATION**; this adjudication does not answer
it.

### Option A — YES (allows the bounded iOS profile)

- The deployment controls its Apple Developer team, certificates, provisioning
  profiles and entitlements. A same-team same-bundle-ID build is an authorized
  deployment artifact (an update/replacement), not a foreign coexisting app.
  Compromise of that signing account is outside the app's observable threat
  model. This is the same signing-key trust boundary already required by Windows
  publisher updates and macOS Team ID updates, not a new iOS-only requirement.
- `IOS_ACTIVE_APP_V1` is accepted with the exact obligations in §3.
- Residual risk is explicit: no public iOS API proves exclusivity against a
  same-team build with the same bundle ID. A same-team app with a **different**
  bundle ID is refused by the observed bundle comparison and is not this
  residual.

### Option B — NO (no honest public iOS identity profile)

- If the requirement is exclusivity against **any** same-team co-signed binary,
  no public iOS API can prove that exclusivity to a local-only verifier. The exact
  blocker is that the App ID keychain group can be used by another same-team
  same-bundle-ID build through the update/replacement path, and iOS exposes no
  public runtime API to enumerate the running app's entitlements, Team ID, App ID
  prefix or signer. App Attest can attest an app instance to an independent
  server, but that is a networked central-assurance path, not a local identity
  anchor and not proof against every same-team same-bundle binary.
- Deployment implication: isolate each deployment to a controlled Apple team and
  signing process; or accept that iOS identity-bearing preparation remains
  unresolved. Do not introduce a false exclusivity claim or a hidden server
  lease. The rest of the E3-008 contract and all other platforms remain
  independently specified.
- This option blocks only iOS identity-bearing acceptance, not unrelated POS
  work.

**Recommended answer:** none. The design deliberately does not choose for the
owner. Until the owner records the accepted threat model, the profile is
`BOUNDED_ACTIVE_APP_PROFILE_CONDITIONAL_ON_P1`, and identity-bearing acceptance
is `REFUSE_POLICY_PENDING`.

## 6. Deployment implications

- The iOS app must have an explicit App ID and an `application-identifier`
  entitlement; wildcard App IDs are refused for this profile.
- The App ID group must be provisioned consistently in the signing/provisioning
  process. The app does not read or claim the Team ID at runtime.
- A durable non-secret marker item must be created once by the authorized
  installation identity card; the marker is not a key or credential. Capture is
  read-only.
- The separate key card must provision a non-exportable installation key in the
  same group and prove possession. If the key/marker is unavailable, the device
  shows recovery/unresolved; no new identity, key replacement or Master
  authority.
- App transfer or App ID prefix change is identity-changing and may orphan old
  keychain items. Preserve old evidence where accessible; require a new
  authorized preparation; never equate the prefix with Team ID.
- **Same-device restore** can preserve the `ThisDeviceOnly` marker; revalidate
  the marker and the separate key proof and the same device coordinates. If the
  key proof is absent, unresolved/recovery; do not assume a new identity and do
  not replace the key. **Other-device migration** does not migrate the marker;
  treat it as a new authorized installation, never as a cloned identity.
- No recurring Apple-server call, employee cloud login, central lease or
  attestation service is required for ordinary local operation.
- App Attest, if ever added, is a separate optional assurance integration with a
  central verifier and explicit network/availability policy.

## 7. What remains unverified

All iOS native behavior is **NOT RUN**: active-app observation, Keychain marker
creation/read, error returns, Secure Enclave key custody/possession proof,
reinstall/same-device restore/other-device migration, iPhone/iPad differences,
background/termination, and any owner acceptance. This adjudication is a
requirements/public-contract design, not a device result. P1 is **PENDING** and
is not an implementation choice.
