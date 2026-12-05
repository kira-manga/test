# Installed application/service identity v3 — cases

All cases are **NOT RUN**. Source keys and profile definitions are in
[README.md](README.md), [CONTRACT.md](CONTRACT.md), [PLATFORM-TRUST.md](PLATFORM-TRUST.md),
[IOS-ADJUDICATION.md](IOS-ADJUDICATION.md) and [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md).
Fixtures are in [fixtures.json](fixtures.json); literal byte vectors, cap controls
and mutation oracles are in [vectors.json](vectors.json). A scenario reference
identifies the identity portion exercised here, not full scenario coverage.

Layers follow QUALITY §3: L0 contract/static, L1 policy oracle, L2 genuine
persistence/native runtime, L3 real protected boundary/P2pKit, L4 installed
workflow, L5 failure/security, L6 physical lifecycle. A static DATA check cannot
satisfy L2–L6. Network/failure shorthand follows QUALITY §4.2: **N2** is a healthy
local Master/LAN and **N5** is process/restart/storage/OS failure; these are design
labels, not executed profiles. Every native case requires the actual named OS
context. All runtime, native, device, signature-verification, trust and
owner-acceptance results are **NOT RUN**.

The inventory is 36 cases, 24 fixtures, 42 canonical vectors, 8 cap controls and
308 mutations. The static validator checks IDs, references, literal bytes, lengths,
SHA-256 and frozen expected outcomes. It does not validate case prose semantics,
native observations, Keychain behavior, code-signing trust or signatures.

Case IDs 001–028 are retained from the v2 line with the same topics; the v3
corrections are recorded in place where needed. Cases 029–036 are new and cover
the previously missing macOS trust/launcher, Windows impersonation/install trust,
iOS restore, AUMID boundary, cross-version consumer and P1-policy oracles.

## E3-008-001 — Legacy Android V1 target is exact four-field equality

- **Refs:** BLUE §1, §3; TECH §7.1; QUALITY Q-DB-02, Q-SEC-09; SCEN OWN-01;
  ANDROID lines 16–19.
- **Layer/profile:** L0/L1 vector and matcher; L2–L4 genuine Android adapter;
  Android Master and Client; API 24+.
- **Fixtures/vectors:** F-LEGACY-ANDROID, F-VECTORS;
  `legacy.target.canonical`, `legacy.mutations.target`,
  `legacy.mutations.comparison`.
- **Actions:** Present the canonical Android V1 target
  (`com.ukkera.pos.synthetic`, UID 10123, signer `a1…`, commitment `b2…`).
  Separately change exactly one of applicationId, applicationUid,
  apkSignerSha256 and androidIdCommitment; present each changed target to the
  same legacy matcher. Also exercise empty/invalid/oversized applicationId,
  uppercase/short digests, high-bit UID and trailing/truncated target bytes.
- **Expected:** Canonical target is accepted by the Android V1 matcher and its
  exact bytes/length/SHA-256 equal the frozen vector (168 bytes,
  `9006cfba4a0087ee21354ac34513eec0e350aec10dcc945819ba7d16c3d78e39`). Each
  one-field change is `REFUSE_IDENTITY_MISMATCH`; grammar/encoding/range failures
  use their frozen codes. There is no case folding, trimming, normalization,
  fallback or “closest match.” **0** new roots, keys, grants or business effects.
  The target has no tag/version prefix and is not accepted as another OS.
- **Limits:** The commitment is a supplied opaque digest, not fabricated native
  proof. API 24 and the Android capture/protection vocabulary are unchanged.

## E3-008-002 — Legacy V1 target/preparation bytes are unchanged; signing uses the entire framed record

- **Refs:** TECH §7.2; BLUE §8; QUALITY Q-SEC-10, Q-RES-10; ANDROID; supplied
  legacy public declaration.
- **Layer/profile:** L0/L1 static vectors; signature verification is a separate
  NOT RUN layer.
- **Fixtures/vectors:** F-LEGACY-ANDROID, F-VECTORS; `legacy.preparation`,
  `legacy.signing_message`, `legacy.signed_envelope`.
- **Actions:** Independently reconstruct the legacy target, preparation body,
  framed preparation record, signing message (`signed-body/v1`, role 3) and
  signed envelope (`signed-document/v1`, role 3, 64-byte synthetic signature).
  Compare target/body/record with the preserved v1 fixture. Then replace the
  signed `bodyBytes` with the **post-framing body only** (the v1 proposal
  boundary) and present it to the v3 reader.
- **Expected:** Target 168 bytes
  `9006cfba4a0087ee21354ac34513eec0e350aec10dcc945819ba7d16c3d78e39`;
  body 1,043 bytes
  `3c13fe30402701a2db6482c98f0aec17ab58c499cbb3e618229658c1b6366c36`;
  framed preparation record 1,116 bytes
  `e97af57210dcddf2b39603e9e102d810746c018934cfa5aabd8a00b8df5b2286`.
  The corrected signing message is 1,190 bytes
  `59575f29c572e87fbf6a9d3d3b5d75c0611aaca41607fbb206ef73f1d9c8c85e` and
  the signed envelope is 1,262 bytes
  `dcf2a737454e51999cd11f9c4df86fe0be2f4f13b0925236eb30b0baf7493ca1`. The
  target, body and record are unchanged; only the signing/envelope boundary is
  corrected. The body-only variant is `REFUSE_PROFILE_UNSUPPORTED`, not a
  compatible variant. Synthetic signature bytes are never claimed
  cryptographically authorized; no signature-validation result is claimed.
  Role ordinals 1–3 and protection ordinals 0–2 are unchanged.
- **Limits:** The v1 proposal is preserved; it is not the protocol. No body-only
  legacy signing variant is accepted. The target/body/record hashes are
  reconstructed from the supplied declaration and match the preserved v1
  fixture; the signing/envelope hashes are re-frozen under the corrected
  full-record boundary. They are not declared by the legacy grammar itself.

## E3-008-003 — Legacy framing, role, domain, caps and nonnegative integers refuse honestly

- **Refs:** BLUE §2.1; QUALITY Q-SEC-07, Q-SEC-10; TECH §7.2.
- **Layer/profile:** L0/L1 parser; legacy V1.
- **Fixtures/vectors:** F-LEGACY-ANDROID, F-VECTORS;
  `legacy.mutations.framing`, `legacy.mutations.grammar`.
- **Actions:** Mutate profile, preparation/signing/envelope domain, role,
  protection, purpose, branch label, nonce length, coordinate distinctness,
  installerRevision high bit, trailing bytes, truncation and signature length.
  Include the corrected full-record signing/envelope shape.
- **Expected:** Exact refusal codes from the frozen vectors:
  `REFUSE_PROFILE_UNSUPPORTED`, `REFUSE_DOMAIN`, `REFUSE_ROLE`,
  `REFUSE_GRAMMAR`, `REFUSE_ENCODING`, `REFUSE_OVERSIZE`, `REFUSE_TRUNCATED`,
  `REFUSE_TRAILING`, `REFUSE_NONNEGATIVE`, `REFUSE_DUPLICATE_COORDINATE`,
  `REFUSE_SIGNATURE_SHAPE`. No partial parse, repair, reset, body-only fallback
  or fallback to another platform. **0** side effects.
- **Limits:** Native execution is NOT RUN; static checks are DATA-only.

## E3-008-004 — V2 target kinds discriminate platform and role; cross-version refusal is layer-exact

- **Refs:** TECH §1, §4; ARCH §§4–5; QUALITY Q-SEC-01; SCEN OWN-01/02; MS-PKG.
- **Layer/profile:** L0/L1 target discriminator; L2–L4 native factories;
  Windows/macOS/iOS; Android V1 separate.
- **Fixtures/vectors:** F-V2-PROFILES, F-CROSS-VERSION, F-VECTORS;
  `v2.targets`, `v2.mutations.kind`, `v2.mutations.cross_version`,
  `legacy.mutations.cross_version`.
- **Actions:** Present each supported V2 target kind to its matching factory;
  present `OTHER`, `UNKNOWN`, `ANDROID_V1`, an empty kind, a Windows target to
  macOS, a macOS target to Windows, an iOS target to Windows/macOS, a service
  target to a UI factory (and vice versa), and a v1 `IOS_APP_CONTEXT_V1` to the
  iOS identity factory. Separately present bytes across the exact V1/V2 consumer
  boundaries: a V2 target to the legacy **target matcher**, a V2 target to the
  legacy **preparation parser**, a V2 preparation to the legacy target matcher
  and to the legacy preparation parser, a V1 target to the V2
  target/preparation parsers, and a V2 target to the V2 preparation parser (and
  the reverse).
- **Expected:** Only the exact supported kind reaches its matching platform/role
  factory. Unknown/empty/`OTHER`/`ANDROID_V1` is `REFUSE_TARGET_KIND`;
  cross-platform is `REFUSE_PLATFORM_MISMATCH`; service/UI mismatch is
  `REFUSE_ROLE_MISMATCH`; v1 context as identity is
  `REFUSE_NON_EXCLUSIVE_CONTEXT`. Cross-version codes are **layer-exact**:
  V2 target bytes to the unframed legacy target matcher are `REFUSE_GRAMMAR`
  (the first string is the V2 profile, whose `/` is outside the legacy
  applicationId alphabet); V2 target/preparation bytes to the framed legacy
  preparation parser are `REFUSE_PROFILE_UNSUPPORTED` (profile mismatch); V1
  target/preparation bytes to the V2 target or preparation parser are
  `REFUSE_PROFILE_UNSUPPORTED`; V2 target to V2 preparation and V2 preparation
  to V2 target are `REFUSE_DOMAIN`. There is no accepting default, no
  factory-level "V2 is unsupported" shortcut, and no guessed Android
  UID/signature/commitment. **0** new roots/keys/grants.
- **Limits:** Parsing a kind is DATA; it does not prove native context. iOS
  identity is bounded by §6.4 and P1.

## E3-008-005 — Windows packaged UI observes PFN + AUMID and the OS install trust boundary

- **Refs:** TECH §4 (Windows row); ARCH §4, §18; QUALITY Q-SEC-01, Q-DB-05;
  SCEN OWN-01, REL-01; MS-PKG, MS-CONST, MS-FAMILY, MS-AUMID, MS-DETECT,
  MS-SIGN.
- **Layer/profile:** L2–L4 installed Windows packaged UI/client; N2/N5.
- **Fixtures:** F-WIN-PACKAGED-UI, F-AUMID-BOUNDARY, F-OBSERVATIONS.
- **Actions:** Run the packaged UI in its actual process. Observe packaged
  identity, PFN, AUMID and package full name. Compare with
  `WINDOWS_PACKAGED_APP_V1`. Change only the package full name/version or
  architecture observation; then run an unpackaged UI. Verify the installed
  package signature/publisher trust is the OS install decision; do not attempt
  to observe a runtime "Store-signed" bit.
- **Expected:** Identity is exactly PFN + AUMID. PFN comparison is ordinal ASCII
  case-insensitive; AUMID is exact. AUMID is 20..129 characters and the relative
  application ID is 1..64 package-string characters; a 19-character AUMID is
  `REFUSE_GRAMMAR` even though the component minima could produce 19, because
  Microsoft's documented minimum is 20 content characters. The package
  full name/version/architecture is a version/build observation and may change
  without changing identity. An unpackaged UI is
  `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/unresolved; executable path, file
  version, display name, Authenticode file signature, user SID and package full
  name alone are not substitutes. A package that the device's install policy
  trusts is inside the OS install trust boundary; a locally trusted self-signed
  package is inside that boundary by definition, and the runtime makes no
  stronger Store/CA claim. **0** new roots/keys/grants.
- **Limits:** Installed Windows execution is NOT RUN. The install-trust decision
  is OS/deployment evidence, not a runtime identity field.

## E3-008-006 — Windows service requires a per-service SID from the process token, not an account or thread token

- **Refs:** TECH §4 (Windows row); ARCH §18.1; QUALITY Q-SEC-01, Q-SEC-09,
  Q-RES-04; SCEN REL-05/07; MS-SID, MS-TOKEN, MS-GROUPS, MS-OPENPROC,
  MS-IMPERSONATE.
- **Layer/profile:** L2–L4 supervised Windows service/Master runtime; N2/N5.
- **Fixtures:** F-WIN-SERVICE, F-WIN-TRUST, F-OBSERVATIONS.
- **Actions:** Run the service with a per-service SID. Observe `TokenUser` and
  `TokenGroups` from `OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY)`; find
  the service SID. Separately run a service configured with
  `SERVICE_SID_TYPE_NONE`, and a process hosting two services. Restart the same
  service without changing its account or service SID. While the service is
  running, impersonate another user on one thread and re-observe: the process
  token user/service SID must not change. Also open the thread token with
  `OpenThreadToken` as a negative control and confirm it is not used for
  identity.
- **Expected:** Exactly one `S-1-5-80-…` service SID plus the service account SID
  forms `WINDOWS_SERVICE_V1`. Zero service SIDs or more than one is
  `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/refused; the account SID alone is never
  accepted. Thread impersonation does not change `GetCurrentProcess()` identity;
  the process token remains authoritative and the identity is unchanged. If an
  implementation observes a thread/impersonation token instead, it is outside
  this contract and must fail closed. Ordinary restart preserves the same tuple;
  no new preparation, key or grant. Service name, path, display name and signer
  string are not identity.
- **Limits:** Actual service token inspection and impersonation are NOT RUN.

## E3-008-007 — Windows packaged service needs package identity and a service SID

- **Refs:** TECH §4; ARCH §4; QUALITY Q-SEC-01, Q-SEC-09; MS-SVC-PKG, MS-SIGN.
- **Layer/profile:** L2–L4 MSIX-packaged supervised Windows service; N2/N5.
- **Fixtures:** F-WIN-PACKAGED-SERVICE, F-WIN-TRUST, F-OBSERVATIONS.
- **Actions:** Run a packaged service that exposes both package identity and a
  per-service SID. Separately run a packaged service whose context does not
  expose a service SID, and a context with package identity but no service
  identity. Confirm the package install trust is the OS signature/trusted-root
  decision.
- **Expected:** `WINDOWS_PACKAGED_SERVICE_V1` requires PFN + AUMID + service SID
  + account SID. Missing service SID remains `REFUSE_UNRESOLVED`; package
  identity alone or an unpackaged-service fallback is refused. **0** new
  roots/keys/grants. Packaged-service availability is a native qualification
  obligation, not a descriptor claim. A locally trusted self-signed package is
  inside the OS install boundary; the runtime does not claim more.
- **Limits:** D6; packaged-service native capture is NOT RUN.

## E3-008-008 — Unpackaged Windows UI/client is explicitly unresolved

- **Refs:** TECH §4; ARCH §4; QUALITY Q-SEC-01; SCEN OWN-02, REL-01; MS-PKG,
  MS-SIGN.
- **Layer/profile:** L2–L4 ordinary unpackaged Windows UI/client; N2/N5.
- **Fixtures:** F-WIN-UNPACKAGED-UI, F-WIN-TRUST, F-OBSERVATIONS.
- **Actions:** Run an unpackaged UI. Present its executable path, file version,
  Authenticode file signature, user/account SID, display name, window title and
  a configured signer string as claimed identity facts. Present a locally
  trusted self-signed package as a separate positive install-trust case.
- **Expected:** `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/unresolved; no
  `WINDOWS_PACKAGED_APP_V1` target is manufactured. None of the supplied facts
  is accepted as OS-enforced installed-application identity. The UI may still be
  an authenticated client through its separate local IPC/employee path; that is
  not an E3-008 identity profile and grants no Master authority. A locally
  trusted self-signed package is a different, packaged context and is inside the
  OS install trust boundary; it does not make the unpackaged UI identity-bearing.
  **0** new roots/keys/grants.
- **Limits:** D4; the product may choose packaging for Windows UI identity.

## E3-008-009 — macOS service identity is signed code + explicit Apple anchor + DR, not a signer label

- **Refs:** TECH §4 (macOS row), §7.2; ARCH §4; QUALITY Q-SEC-01, Q-SEC-10;
  SCEN REL-05/07; AP-TN2206, AP-TN3127, AP-SELF, AP-VALID, AP-INFO, AP-DR,
  AP-REQ.
- **Layer/profile:** L2–L4 supervised signed macOS service/Master runtime; N2/N5.
- **Fixtures:** F-MAC-SERVICE, F-MAC-TRUST, F-OBSERVATIONS.
- **Actions:** Run the service in its actual signed packaged-launcher process.
  Observe `SecCodeCopySelf`, the explicit requirement
  `identifier "<signingIdentifier>" and anchor apple generic and certificate
  leaf[subject.OU] = "<teamIdentifier>"` with `SecCodeCheckValidity`, signing
  identifier, Team ID, designated requirement and CDHash. Contrast ad-hoc,
  unsigned, modified, missing-Team-ID, missing-DR and self-signed code that
  copies the identifier/Team ID/DR. Present a configured Team ID/signer string
  as claimed identity.
- **Expected:** Valid Apple-anchored signed code yields `MACOS_SERVICE_V1`
  identity = signing identifier + Team ID + DR SHA-256. The explicit requirement
  must succeed; `SecCodeCheckValidity(self, kSecCSDefaultFlags, NULL)` is not a
  trust decision and does not establish the anchor. Ad-hoc/unsigned/modified/
  missing-Team-ID/missing-DR is refused/unresolved. A self-signed or
  homemade-CA code object with copied fields is `REFUSE_SIGNER_TRUST`, even when
  its signature is internally valid and identifier/Team ID/DR match. A
  configured Team ID or signer string is not evidence. The signing identifier is
  signer-chosen and is not required to equal `CFBundleIdentifier`; a differing
  bundle identifier is an observation, not a mismatch (TN3127). CDHash is a
  version/build observation and may change on update without changing identity.
  The service target is accepted only by the service factory. **0** new
  roots/keys/grants.
- **Limits:** Actual service code-signature observation, anchor validation and
  self-signed negative are NOT RUN; Keychain custody is E3-009/010.

## E3-008-010 — macOS UI and service identities cannot substitute; both use the signed launcher process

- **Refs:** TECH §4; ARCH §5; QUALITY Q-SEC-01; SCEN OWN-01; AP-SELF,
  AP-VALID, AP-TN2206.
- **Layer/profile:** L2–L4 macOS UI/client and supervised service; N2/N5.
- **Fixtures:** F-MAC-UI, F-MAC-SERVICE, F-MAC-TRUST, F-OBSERVATIONS.
- **Actions:** Run the signed UI and the signed service through their packaged
  launchers. Compare their signing identifiers, Team IDs and DRs. Present the
  service target to the UI factory and the UI target to the service factory,
  including when the Team ID is equal. Observe a generic `java`/child-JVM
  invocation as a negative process context.
- **Expected:** Each factory accepts only its own target kind. UI identity is
  `MACOS_UI_V1`; service identity is `MACOS_SERVICE_V1`. A same-Team or
  same-identifier target of the other role is `REFUSE_ROLE_MISMATCH`; no
  substitution, promotion or shared identity. A generic/shared JVM or child JVM
  is not the app identity and is `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`. **0** new
  roots/grants.
- **Limits:** Installed macOS UI/service execution is NOT RUN.

## E3-008-011 — iOS active app has a bounded target: bundle ID + App ID group marker

- **Refs:** TECH §4 (iPhone/iPad row); ARCH §4.1; QUALITY Q-SEC-01, Q-SEC-02;
  SCEN REL-07, UX-04; AP-KC-GROUPS, AP-KC-ATTR, AP-BUNDLE, AP-TN2311, AP-QA1879.
- **Layer/profile:** L2–L4 iPhone and iPad active full app, Master while hosting
  or Client.
- **Fixtures/vectors:** F-IOS-ACTIVE-APP, F-VECTORS; `ios.target`, `v2.targets`.
- **Actions:** Run the active full app on iPhone and iPad. Observe
  `Bundle.main.bundleIdentifier`. Read the durable non-secret marker item
  (`ukkera.installation.identity.v1` / `ios-app-marker-v1`) with the explicit
  target `kSecClass=kSecClassGenericPassword`, `kSecAttrAccessGroup`,
  `kSecReturnAttributes=true`, `kSecReturnData=true` and
  `kSecMatchLimitOne`. Compare the returned
  `kSecAttrAccessGroup` with `appIdGroup` and the returned data with the fixed
  marker value. Supply the separate key-custody proof (E3-009/010).
- **Expected:** The target is `IOS_ACTIVE_APP_V1` with exactly
  `string(bundleIdentifier)`, `string(appIdGroup)` and the frozen 168-byte target
  vector. Bundle ID comparison is case-insensitive; the observed `agrp` is
  exact. The app ID group is the signed `application-identifier` group; the
  10-character prefix is an App ID prefix, not a Team ID claim. With marker,
  exact group, exact marker value and key proof, and **only if P1 is accepted**,
  the active app identity is accepted; while P1 is pending the factory returns
  `REFUSE_POLICY_PENDING`. iPhone and iPad are both accepted (`IPHONE`/`IPAD`);
  IDFV/version/build/device class are observations only. `IOS_APP_CONTEXT_V1`
  is not a target. **0** new roots, keys, grants or authority.
- **Limits:** D5/P1; actual Keychain queries, active-app hosting and key custody
  are NOT RUN.

## E3-008-012 — iOS marker/read errors are precise and fail closed

- **Refs:** QUALITY Q-SEC-01, Q-SEC-09; AP-KC-GROUPS, AP-KC-ATTR,
  AP-ERR-MISSING, AP-KC-ACCESS.
- **Layer/profile:** L2–L4 iPhone/iPad active app; Keychain marker creation and
  read.
- **Fixtures/vectors:** F-IOS-ACTIVE-APP, F-IOS-NEGATIVE, F-OBSERVATIONS;
  `ios.observations`, `ios.negative`.
- **Actions:** Create the marker with `SecItemAdd` and an explicit group;
  separately make `SecItemAdd` return `errSecMissingEntitlement`, duplicate and
  an unknown error. On reopen, read with the explicit group; separately return
  success with exact/mismatched `agrp`, success with the exact/mismatched marker
  value, `errSecItemNotFound`, `errSecMissingEntitlement` and an unknown error.
  Omit the group in a negative control.
- **Expected:** Add success establishes the marker; duplicate reads the existing
  marker; add `errSecMissingEntitlement` is `REFUSE_KEYCHAIN_SCOPE`; other add
  failures are `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`. Read success with
  exact `agrp` and exact marker value is the only positive, and only if P1 is
  accepted; while P1 is pending it is `REFUSE_POLICY_PENDING`. A returned group
  or value mismatch is `REFUSE_KEYCHAIN_SCOPE`; `errSecItemNotFound` is
  `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE` and is **not** proof of
  non-membership; a read-time `errSecMissingEntitlement` is
  `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`; other errors fail closed. Capture
  never creates a probe, never omits the group for identity and never deletes/
  replaces the marker. **0** new roots/keys/grants.
- **Limits:** Apple documents `errSecMissingEntitlement` for `SecItemAdd`;
  a read-time variant remains unresolved and is not used as an authorization
  oracle. All iOS Keychain behavior is NOT RUN.

## E3-008-013 — iOS rejects foreign contexts and non-identity substitutes

- **Refs:** TECH §4; QUALITY Q-SEC-01, Q-SEC-10; SCEN REL-07; AP-SELF, AP-INFO,
  AP-VALID, AP-SECTASK, AP-IDFV, AP-BUNDLE.
- **Layer/profile:** L0/L1 availability and L2–L4 iOS factory.
- **Fixtures/vectors:** F-IOS-NEGATIVE, F-OBSERVATIONS; `ios.negative`.
- **Actions:** Attempt to use `SecCodeCopySelf`, `SecCodeCheckValidity`,
  `SecCodeCopySigningInformation`, `SecTaskCreateFromSelf` or
  `SecTaskCopyValueForEntitlement` in the iOS factory. Present a macOS-style
  signature/Team ID/DR/CDHash, bundle ID alone, IDFV, App Store receipt, display
  name, provisioning-profile text, a build-time `codesign` output or a configured
  Team ID as iOS identity facts. Run an extension, App Clip, Mac Catalyst,
  visionOS/watchOS/tvOS process or a background/suspended app. Present a v1
  `IOS_APP_CONTEXT_V1` as a target.
- **Expected:** The iOS factory does not call macOS-only APIs and does not infer
  one platform from another. Supplied macOS-style DATA is not native iOS
  evidence; it is refused/ignored as identity evidence. Bundle ID alone, IDFV,
  receipt, display name, profile text, build-time output and configured Team ID
  are insufficient. Extension/App Clip/Catalyst/other idiom/background is
  `REFUSE_UNSUPPORTED_CONTEXT`/`REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; v1 context
  as identity is `REFUSE_NON_EXCLUSIVE_CONTEXT`. No private/undocumented API,
  spoofed runtime Team ID or permissive unsupported-provider path. **0** new
  roots/keys/grants.
- **Limits:** Availability is from official Apple documentation; actual iOS
  compilation/runtime is NOT RUN.

## E3-008-014 — iOS group/default/custom/Team ID distinctions and the actual P1 residual

- **Refs:** QUALITY Q-SEC-01, Q-SEC-09; AP-KC-GROUPS, AP-KC-ATTR, AP-TN2311,
  AP-QA1879, AP-KC-ACCESS; [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md).
- **Layer/profile:** L0/L1 policy and L2–L4 iOS factory.
- **Fixtures/vectors:** F-IOS-ACTIVE-APP, F-IOS-ADJUDICATION, F-P1,
  F-OBSERVATIONS; `ios.observations`, `ios.transitions`, `policy.p1`.
- **Actions:** Configure no custom keychain groups, a custom group before the app
  ID, an app group, a shared group and a default-group-only query. Compare the
  app ID group, the first/default group, a custom group and a `group.*` group.
  Present a same-team app with a **different bundle ID** explicitly granted the
  app ID group. Present a same-team app with the **same bundle ID** as an
  update/replacement. Vary the App ID prefix while keeping the bundle ID and
  compare with the configured Team ID.
- **Expected:** Only the exact app ID group `<10-char App ID prefix>.<bundle ID>`
  is identity-bearing. The first/default group is not assumed to be the app ID;
  a custom/shared/app group is not the app ID group; `group.*` is refused by the
  grammar; wildcard App IDs are refused. The prefix is an App ID prefix, not a
  Team ID; the design never observes or claims a Team ID/prefix/entitlement list.
  A same-team **different-bundle** app explicitly granted the target group is
  refused by the observed bundle comparison (`REFUSE_IDENTITY_MISMATCH`) and is
  **not** the P1 residual. The actual residual is a same-team **same-bundle-ID**
  build (an update/replacement that automatically has the same app ID group);
  while P1 is pending its acceptance is `REFUSE_POLICY_PENDING`. **0** new
  roots/keys/grants.
- **Limits:** P1 is a lead/owner policy decision and remains pending. Actual
  entitlement/keychain behavior is NOT RUN.

## E3-008-015 — iOS restart/update preserves identity; key proof remains separate

- **Refs:** TECH §7.2; ARCH §18; QUALITY Q-DB-01, Q-DB-02, Q-DB-10, Q-RES-13;
  SCEN REL-05/06/07; AP-KC-ACCESS.
- **Layer/profile:** L2–L5 iPhone/iPad active app; N2/N5.
- **Fixtures/vectors:** F-IOS-ACTIVE-APP, F-TRANSITIONS, F-PRESERVE,
  F-OBSERVATIONS; `ios.transitions`, `ios.observations`.
- **Actions:** Restart the app; apply an approved update changing version/build
  and IDFV; reopen offline. Repeat with the marker present and the separate key
  proof present. Then make the key proof absent/unavailable.
- **Expected:** Ordinary restart and approved update preserve the bundle ID/app
  ID group identity; version/build/IDFV are observations; no new preparation,
  key or grant. The marker is read-only and unchanged. The separate key proof
  must still establish the same non-exportable installation key in the same
  group; if key proof is absent/unavailable, `REFUSE_UNRESOLVED`, no new key or
  identity. Even when everything is present, identity acceptance is
  `REFUSE_POLICY_PENDING` until P1 is decided. Original keys, history, actors,
  committed results and pending evidence remain. **0** new business effects on
  refusal.
- **Limits:** D5/P1; actual iOS restart/update/Keychain/key custody is NOT RUN.

## E3-008-016 — iOS reinstall, prefix change, same-device restore and migration are distinct

- **Refs:** ARCH §18; BLUE §8; QUALITY Q-DB-10, Q-RES-10; SCEN REL-07,
  UX-01/04; AP-TN2311, AP-QA1879, AP-KC-ACCESS.
- **Layer/profile:** L2–L5 iPhone/iPad; N2/N5.
- **Fixtures/vectors:** F-IOS-NEGATIVE, F-IOS-RESTORE, F-TRANSITIONS,
  F-PRESERVE; `ios.transitions`, `ios.negative`.
- **Actions:** Reinstall with the same app ID group and marker present; reinstall
  with the marker absent; change the App ID prefix/app ID group; restore a backup
  to the **same device** with marker present and key proof present; repeat with
  marker present and key proof absent; migrate a backup to **another device**;
  change only IDFV, version/build or a custom/default keychain group. Present the
  old target to the new context and the new target to the old context.
- **Expected:** Reinstall with the same app ID group does not itself change the
  app identity tuple, but persistence of the marker/key is **not assumed**; if
  the marker or key proof is absent, `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/
  `REFUSE_UNRESOLVED` with recovery, not a silent new identity or replacement
  key. An App ID prefix/group change is `IDENTITY_CHANGING_REQUIRES_NEW_
  PREPARATION`: old target refused, new preparation required, old keys/history/
  pending evidence preserved where accessible; the prefix is not equated with
  Team ID. **Same-device restore** is not the same as migration: a
  `ThisDeviceOnly` marker can be restored to the same device; revalidate the
  marker and the separate key proof and the same installation/device
  coordinates. If both are present, identity may be preserved (subject to P1);
  if the key proof is absent, `REFUSE_UNRESOLVED`; do not assume a new identity
  and do not replace the key. **Other-device migration** does not migrate the
  `ThisDeviceOnly` marker; it is not identity-preserving, requires
  unresolved/recovery and a new authorized preparation, and never clones keys.
  IDFV/version/build/custom/default-group changes are observations only. **0**
  new roots, keys, grants or business effects on refusal.
- **Limits:** Actual reinstall/prefix change/restore/migration is NOT RUN.

## E3-008-017 — App Attest is evaluated, not mandated

- **Refs:** QUALITY Q-SEC-01, Q-SEC-02, Q-SEC-10; SCEN REL-07, UX-04;
  AP-APP-ATTEST, AP-APP-ATTEST-GUIDE, AP-APP-ATTEST-SERVER.
- **Layer/profile:** L0/L1 policy; L2–L4 optional future assurance; N2 (offline).
- **Fixtures/vectors:** F-APP-ATTEST, F-IOS-ADJUDICATION, F-IOS-NEGATIVE;
  `ios.appattest`.
- **Actions:** Read `DCAppAttestService.isSupported`; run `generateKey`; attempt
  `attestKey` with no Apple network; verify an assertion after a previously
  stored attestation; reinstall/migrate/restore the app and retry the old key.
  Present App Attest as a mandatory iOS identity prerequisite.
- **Expected:** App Attest is not a mandatory dependency and is not a target
  field. `isSupported == false` does not fall back to a weaker identity; it is
  unsupported/unresolved for that optional layer. `attestKey` unavailable without
  Apple servers is not converted into local success; no hidden WAN prerequisite
  for local setup/offline reopen. Attestation verification requires an
  independent server and the stored public key/counter; local self-verification
  is not claimed. Keys do not survive reinstall/device migration/backup restore;
  the design does not treat that as identity-preserving or silently generate a
  replacement identity. A future central-assurance card may add App Attest
  optionally with its own policy. **0** new roots/keys/grants.
- **Limits:** No App Attest runtime, Apple-server call or central verifier is
  implemented or executed. All runtime NOT RUN.

## E3-008-018 — V2 field grammar, documented AUMID bounds and comparison domains are exact

- **Refs:** BLUE §2.1; QUALITY Q-SEC-07, Q-SEC-09; MS-PKG, MS-CONST, MS-IDENTITY,
  AP-TN3127, AP-BUNDLE, AP-TN2311.
- **Layer/profile:** L0/L1 parser and comparison matrix; L2–L4 native factories.
- **Fixtures/vectors:** F-V2-PROFILES, F-AUMID-BOUNDARY, F-IOS-ACTIVE-APP,
  F-VECTORS; `v2.targets.boundary`, `v2.mutations.grammar`,
  `v2.mutations.comparison`, `v2.cap_controls`.
- **Actions:** Exercise minimum/maximum PFN (17/64), package name (3/50),
  publisher ID (13), AUMID (20/129), relative application ID (1/64), service SID
  (18/63), account SID (7/184), signing/bundle ID (1/255), App ID group (12/266)
  and branchName (1/640) lengths; invalid characters; embedded NUL; Unicode
  `Cc`/`Cf` controls; invalid UTF-8/overlong/surrogate encodings; empty and
  over-bound values; uppercase/short digests; noncanonical UUIDs; `"` and `\`
  in the macOS signing identifier (requirement-language quoting metacharacters).
  Exercise
  reserved package strings (`con`, `prn`, `aux`, `nul`, `com1`–`com9`,
  `lpt1`–`lpt9`), reserved prefixes (`con.` etc., `xn--`), trailing dots and
  `.xn--`. Change case only in PFN, AUMID, SIDs, macOS signing identifier/Team
  ID/DR, iOS bundle ID and App ID group. Compare a macOS signing identifier that
  differs from `CFBundleIdentifier`.
- **Expected:** Boundary-valid values are accepted only if every other rule
  holds; invalid/oversized/encoding values are `REFUSE_GRAMMAR`,
  `REFUSE_ENCODING` or `REFUSE_OVERSIZE`. PFN is case-insensitive; AUMID is exact;
  SIDs exact canonical; macOS signing identifier/Team ID/DR exact and the
  signing identifier is not equated with the bundle ID; a macOS signing
  identifier containing `"` or `\` is `REFUSE_GRAMMAR` because it is a
  requirement-language quoting metacharacter; iOS bundle ID is
  case-insensitive; iOS App ID group is exact. A 19-character AUMID is
  `REFUSE_GRAMMAR`; a 20-character AUMID is accepted; a 129-character AUMID is
  accepted; a 130-character AUMID is refused. A 1-character relative ID is
  accepted when the PFN keeps the total AUMID at least 20 characters; a
  65-character relative ID is refused. Reserved relative IDs (`con`, `con.x`,
  `xn--…`) and trailing dots are refused. Wildcard App IDs
  (`PREFIX.*`, `*.bundle`) are refused. No trimming, case normalization,
  replacement character, truncation or permissive default. **0** side effects.
- **Limits:** Native field observation is NOT RUN; static vector checks are
  DATA-only.

## E3-008-019 — V2 framing, trailing, partial, integer and exact cap boundaries

- **Refs:** BLUE §2.1; QUALITY Q-SEC-07, Q-SEC-10; TECH §7.2.
- **Layer/profile:** L0/L1 parser; V2.
- **Fixtures/vectors:** F-V2-PROFILES, F-VECTORS; `v2.mutations.framing`,
  `v2.mutations.caps`, `v2.mutations.boundary`, `v2.cap_controls`.
- **Actions:** Append trailing bytes; truncate a field/record; use a partial
  integer/long; use wrong profile/domain/version; encode high-bit `int`/`long`;
  duplicate a coordinate; use an empty/oversized body; use a 63/65-byte
  signature; use an empty/wrong role tag; replace the signed full record with the
  post-framing body. Construct exact 8,192/8,193-byte target records,
  65,024/65,025-byte preparation and body fields, and 65,536/65,537-byte
  documents.
- **Expected:** Exact refusal codes: `REFUSE_TRAILING`, `REFUSE_TRUNCATED`,
  `REFUSE_GRAMMAR`, `REFUSE_PROFILE_UNSUPPORTED`, `REFUSE_DOMAIN`,
  `REFUSE_VERSION`, `REFUSE_NONNEGATIVE`, `REFUSE_DUPLICATE_COORDINATE`,
  `REFUSE_BODY_EMPTY`, `REFUSE_OVERSIZE`, `REFUSE_SIGNATURE_SHAPE`,
  `REFUSE_ROLE`. The post-framing-body variant is
  `REFUSE_PROFILE_UNSUPPORTED`; it is not accepted as V2. The exact-cap
  controls are length guards: no grammar-valid target/preparation reaches the
  8,192/65,024 caps because every field is far smaller, so the at-cap bytes are
  padded and fail the inner trailing check; cap+1 fails `REFUSE_OVERSIZE`. The
  65,536 whole-document cap is similarly unreachable with a valid body (the body
  cap is stricter); the literal controls are still frozen. No partial parse,
  repair, reset or fallback. **0** side effects.
- **Limits:** D2/D8; native execution NOT RUN. The exact-cap vectors are
  malformed-DATA controls, not accepted records.

## E3-008-020 — V2 signing and envelope carry the entire framed preparation record

- **Refs:** Supplied legacy declaration boundary; QUALITY Q-SEC-10; BLUE §8;
  TECH §7.2; SCEN REL-05/06.
- **Layer/profile:** L0/L1 static V2 shape; signature verification NOT RUN.
- **Fixtures/vectors:** F-V2-PROFILES, F-VECTORS; `v2.preparations`,
  `v2.signed_body`, `v2.signed_envelope`, `v2.mutations.boundary`.
- **Actions:** For every V2 target kind, reconstruct the full framed
  `native-preparation/v2` record `Q`, the signing message
  (`signed-body/v2`, role tag, `field(Q)`) and the envelope
  (`signed-document/v2`, role tag, `field(Q)`, 64-byte synthetic signature).
  Replace `Q` with the post-framing body and present it to the V2 reader. Bind
  the six literal `v2.preparations` vectors to this case, not only the prose
  reconstruction.
- **Expected:** Canonical V2 preparation, signed-body and envelope lengths and
  SHA-256 match `vectors.json` for all six target kinds. The old body-only
  boundary is `REFUSE_PROFILE_UNSUPPORTED`, not a compatible variant. `Q` is the
  entire framed record; the V2 domain separation and role tag are exact.
  Synthetic signatures are DATA-only and never claimed authorized; signature
  verification remains **NOT RUN**. Parsing grants no native/Room/employee
  authority.
- **Limits:** No actual key, signer or signature-validation result is claimed.

## E3-008-021 — Windows restart/update/reinstall preserves PFN + AUMID identity

- **Refs:** ARCH §18.1, §23; QUALITY Q-DB-01, Q-DB-02, Q-RES-13;
  SCEN REL-05/06; MS-SIGN.
- **Layer/profile:** L2–L5 Windows packaged UI/service; N2/N5.
- **Fixtures/vectors:** F-WIN-PACKAGED-UI, F-WIN-TRUST, F-OBSERVATIONS,
  F-TRANSITIONS, F-PRESERVE; `v2.targets`, `observations.windows`.
- **Actions:** Restart the process; apply an approved update changing package
  full name/version or architecture; reinstall with original keys/history/pending
  evidence available; reinstall with that evidence absent. Re-sign the same
  PFN/AUMID with a locally trusted certificate and reinstall.
- **Expected:** Same PFN + AUMID preserves identity; package full name/version/
  architecture observations update; no new preparation, key or grant. Reinstall
  with original evidence preserves identity and the sentinel opening (100000
  minor EGP, sales 0, one committed result, actor A, pending outbox). Reinstall
  without evidence is `REFUSE_UNRESOLVED`, never a silent new identity. A
  re-signed package inside the OS install trust boundary does not add or change
  a runtime identity field; the trust decision is the OS install policy.
  **0** new business effects on refusal.
- **Limits:** Actual Windows install/update execution is NOT RUN.

## E3-008-022 — macOS restart/update preserves identity; DR, identity or process change does not

- **Refs:** TECH §7.2–7.3; ARCH §18; QUALITY Q-DB-01, Q-DB-02, Q-DB-08,
  Q-RES-13; SCEN REL-05/06; AP-TN2206, AP-VALID.
- **Layer/profile:** L2–L5 macOS service/UI; N2/N5.
- **Fixtures/vectors:** F-MAC-SERVICE, F-MAC-TRUST, F-OBSERVATIONS,
  F-TRANSITIONS, F-PRESERVE; `v2.targets`, `observations.macos`.
- **Actions:** Restart; apply an approved update that changes CDHash but keeps
  signing identifier/Team ID/DR/anchor; renew the certificate so the DR changes;
  change signing identifier or Team ID; replace the signed packaged launcher
  with a generic JVM invocation.
- **Expected:** Same signing identifier + Team ID + DR under the explicit Apple
  anchor preserves identity; CDHash observation updates; sentinel opening/actor/
  pending evidence preserved. A DR, identifier or Team ID change is
  identity-changing: refuse the old target, require a new authorized preparation,
  preserve old keys/history/pending evidence, **0** new effects. A self-signed
  code object with copied fields is `REFUSE_SIGNER_TRUST`; a generic JVM is
  `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`. No silent re-signing/adoption.
- **Limits:** D3; actual macOS signing/update/anchor execution is NOT RUN.

## E3-008-023 — Identity-changing principal/install/context transitions refuse the old target

- **Refs:** ARCH §18; BLUE §8; QUALITY Q-DB-10, Q-SEC-09, Q-RES-10;
  SCEN REL-05/06/07.
- **Layer/profile:** L2–L5 all native profiles; N2/N5.
- **Fixtures/vectors:** F-TRANSITIONS, F-WIN-TRUST, F-MAC-TRUST, F-IOS-RESTORE,
  F-PRESERVE; `ios.transitions`, `v2.targets`.
- **Actions:** Change a Windows PFN/AUMID, service SID or account SID, or
  packaged/unpackaged context; change a macOS signing identifier/Team ID/DR/
  anchor or service/UI role, or replace the launcher with a generic JVM; change
  an iOS App ID group/prefix or bundle ID; restore to the same device; migrate to
  another device. Present the old target to the new context and the new target
  to the old context.
- **Expected:** Windows/macOS identity-bearing changes are
  `IDENTITY_CHANGING_REQUIRES_NEW_PREPARATION`: old target refused, new target
  refused by the old context, no cross-adoption. A new authorized preparation is
  required; old keys, history, operation IDs, actors, committed results and
  pending evidence are preserved. iOS App ID group/prefix changes are
  identity-changing; same-device restore revalidates marker/key/coordinates and
  is not the same as migration; other-device migration is not identity-
  preserving. A same-team same-bundle-ID update is `REFUSE_POLICY_PENDING` while
  P1 is pending. No iOS context record is accepted as an identity target. **0**
  new roots, keys, grants or business effects; no reset/replacement.
- **Limits:** Update authorization and recovery mechanics are separate cards.

## E3-008-024 — Public DATA cannot manufacture native, signer-trust or Master authority; offline has no attestation dependency

- **Refs:** MASTER lines 5–19; BLUE §1; QUALITY Q-SEC-02, Q-SEC-09;
  SCEN REL-01, UX-04; AP-TN2206, MS-SIGN.
- **Layer/profile:** L0/L1 policy; L2–L5 native/offline; all platforms.
- **Fixtures/vectors:** F-V2-PROFILES, F-IOS-ACTIVE-APP, F-PRESERVE,
  F-TRANSITIONS, F-P1; `v2.targets`, `ios.target`, `policy.p1`,
  `v2.mutations.observations`.
- **Actions:** Supply a syntactically valid target/preparation/envelope without a
  matching native observation. Reopen a configured branch offline with no WAN,
  Apple attestation server or central service. Attempt a protected operation with
  a stale client grant while the Master has revoked the session. Supply an iOS
  target without the marker or key proof. Supply a self-signed macOS-style
  DATA tuple with copied fields.
- **Expected:** Decoded DATA never grants native identity, signer trust, Room
  authority, employee identity, device admission or SDK peer identity. Local
  setup/reopen uses only local OS facts; no WAN/attestation dependency is
  acquired. Current Master authority still rejects stale/revoked protected
  access; a matching target does not freeze or restore grants. An iOS target
  without marker/key proof is `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/
  `REFUSE_UNRESOLVED`; with all proof it is still `REFUSE_POLICY_PENDING` while
  P1 is pending. A self-signed macOS tuple does not become trusted from DATA.
  **0** unauthorized admissions, roots, keys, grants or business effects.
- **Limits:** Native/offline execution is NOT RUN; this is a contract oracle.

## E3-008-025 — Service/UI lifecycle, launcher process and iOS active-app hosting preserve roles

- **Refs:** TECH §4; ARCH §4.1, §18.1; QUALITY Q-SEC-03; SCEN REL-07, UX-04;
  AP-SELF.
- **Layer/profile:** L2–L6 installed lifecycle; Windows/macOS service and UI;
  iPhone/iPad active app; N2/N5.
- **Fixtures/vectors:** F-WIN-SERVICE, F-WIN-PACKAGED-UI, F-MAC-SERVICE,
  F-MAC-UI, F-IOS-ACTIVE-APP, F-TRANSITIONS; `observations.windows`,
  `observations.macos`.
- **Actions:** Restart the Windows/macOS service; close/reopen the UI; on iOS
  move the app to background, lock, suspend, force-stop and reopen. On macOS,
  compare the signed packaged launcher process with a generic/shared JVM and a
  child JVM.
- **Expected:** Service restart preserves the service identity; UI close does not
  stop a configured service and does not change service identity; UI identity is
  separate. macOS identity is observed only in the signed packaged launcher
  process; a generic/shared JVM or child JVM is not the app identity. iOS
  identity is available only while the full app is active; suspension/
  termination makes hosting unavailable, not a new identity. Reopening recovers
  only the still-active role and only if original keys/history/pending evidence
  remain; no claim that a terminated app reopens itself. iOS Master/Client roles
  share the one active-app identity but neither role is granted by the target.
  **0** new roots/keys/grants.
- **Limits:** Actual OS lifecycle/physical runs are NOT RUN.

## E3-008-026 — Refusals preserve keys, history, actors, results and pending evidence

- **Refs:** QUALITY Q-DB-02, Q-DB-10, Q-RES-04, Q-RES-10; MASTER; OWNER.
- **Layer/profile:** L2–L5 all profiles; N2/N5.
- **Fixtures/vectors:** F-REFUSAL, F-PRESERVE, F-VECTORS; all 40 legacy
  mutations, all 220 V2 target/preparation/signing mutations, all 11 factory
  mutations, all 12 cross-version mutations and the 14 hard iOS negatives.
- **Actions:** Apply every frozen invalid/mismatched/unsupported variant to the
  preservation fixture. Retry the sentinel operation with the same payload and
  with a changed payload. Attempt recovery with a wrong identity/evidence and
  with an absent iOS marker/key proof.
- **Expected:** Every refusal returns its exact code and **0** new authoritative
  roots, Master appointments, replacement keys, grants or business effects. The
  sentinel remains one opening, 100000 minor EGP, sales 0, one committed result,
  actor A and pending outbox. Same-payload retry adds **0** effects; changed
  payload rejects without mutation. No actor rewrite, outbox replay or evidence
  erasure. Explicit refusal/recovery records may be added. This case binds the
  factory and cross-version mutations too; it is not limited to the legacy/V2
  base mutations.
- **Limits:** The sentinel is synthetic; actual persistence/restart is NOT RUN.

## E3-008-027 — All five platforms/roles remain represented; Android display stays truthful

- **Refs:** QUALITY §2 invariant 10; TECH §4; ARCH §4; SCEN OWN-01/02,
  REL-01/05/06/07, UX-01/03/04/06.
- **Layer/profile:** L0 coverage matrix; L2–L6 separate platform qualification.
- **Fixtures/vectors:** F-COVERAGE, F-LEGACY-ANDROID, F-V2-PROFILES,
  F-IOS-ACTIVE-APP, F-P1; `legacy.target.canonical`, `v2.targets`, `ios.target`,
  `policy.p1`.
- **Actions:** Check the profile/role matrix for Windows, macOS, Android, iPhone
  and iPad Master/Client. Inspect existing Android V1 display and V2 consumers.
  Present a V2 target to Android V1, a V1 target to V2, and an iOS target to
  Windows/macOS.
- **Expected:** All five platforms and both roles are represented; no platform or
  role is dropped. Android V1 display remains truthful and unchanged; V2 does not
  reinterpret it. V2 has no Android target kind. iOS roles are represented by the
  bounded `IOS_ACTIVE_APP_V1` profile (conditional on P1); it is accepted only by
  the iOS active-app factory and grants no Master/Client authority. Cross-version/
  platform presentation is refused honestly at the exact layer codes in case 004.
  The design does not claim 25 executed Master/Client pairs. P1 remains pending.
- **Limits:** Platform qualification and physical runs are NOT RUN.

## E3-008-028 — V2 caps, role tag and synthetic signature shape

- **Refs:** Supplied legacy public declaration; QUALITY Q-SEC-10; BLUE §8;
  TECH §7.2; SCEN REL-05/06.
- **Layer/profile:** L0/L1 static V2 shape; signature verification is NOT RUN.
- **Fixtures/vectors:** F-VECTORS, F-V2-PROFILES; `v2.signed_body`,
  `v2.signed_envelope`, `v2.mutations.caps`, `v2.cap_controls`.
- **Actions:** Construct V2 preparation/body/envelope at the caps; use the
  synthetic 64-byte signature; mutate role tag, signature length, body length and
  whole-document length; attempt to verify the synthetic signature.
- **Expected:** The full framed preparation record is nonempty and ≤65,024
  bytes; signature exactly 64 bytes; whole envelope ≤65,536 bytes; role tag
  exactly `INSTALLED_NATIVE_IDENTITY_PREPARATION_V2`. Wrong tag/length/oversize
  is refused with the vector's exact code. Synthetic signatures are DATA-only and
  never claimed cryptographically authorized; signature verification remains
  **NOT RUN**. Parsing grants no native/Room/employee authority.
- **Limits:** No actual key, signer or signature-validation result is claimed.

## E3-008-029 — macOS self-signed/copied-field code object is not a trusted signer

- **Refs:** F-01; AP-TN2206 (trust is policy; self-signed identities work by
  default for signature validity but not for an Apple-anchor policy),
  AP-VALID, AP-REQ; QUALITY Q-SEC-01, Q-SEC-10; SCEN REL-05/07.
- **Layer/profile:** L5 security/native; actual signed macOS service/UI process.
- **Fixtures/vectors:** F-MAC-TRUST, F-MAC-SERVICE, F-OBSERVATIONS;
  `observations.macos`.
- **Actions:** Build a self-signed code object whose signing identifier, Team ID
  and designated-requirement blob copy the legitimate target values. Run it in
  the service context. Call `SecCodeCheckValidity` with the explicit
  `identifier … and anchor apple generic and certificate leaf[subject.OU] = …`
  requirement. Also call it with a `NULL` requirement as a control. Present the
  copied fields as DATA.
- **Expected:** Signature validity alone is not trust. The `NULL` requirement
  control may report the signature as valid, but it does not establish an anchor
  and is not the profile decision. The explicit Apple requirement fails for the
  self-signed object, producing `REFUSE_SIGNER_TRUST`; no identity, key, grant or
  Room/Master authority is manufactured. A genuinely Apple-issued Developer ID/
  Mac App Store code object with the same target fields succeeds the requirement
  and may proceed to identity matching. **0** new roots/keys/grants.
- **Limits:** Actual self-signed code creation and `SecCode` execution are NOT
  RUN. This is a native observation case; it is not representable as wire DATA.

## E3-008-030 — macOS packaged launcher/process identity; a generic JVM is not the app

- **Refs:** F-03; AP-SELF (code object for the code making the call; a process is
  separately identifiable code), AP-TN2206 (code signing does not sign a JVM
  invocation as the app); TECH §4; QUALITY Q-SEC-01.
- **Layer/profile:** L2–L4 macOS UI/service; packaged launcher and negative JVM
  contexts.
- **Fixtures/vectors:** F-MAC-TRUST, F-MAC-SERVICE, F-OBSERVATIONS;
  `observations.macos`.
- **Actions:** Run the POS through its signed packaged launcher; confirm the
  process main executable is the launcher inside the signed `.app` and that
  `SecCodeCopySelf` returns the launcher's code object. Separately launch the
  same JAR with `java -jar` and via a child JVM; observe the code object. Use the
  executable path only as an observation, never as identity.
- **Expected:** Only the signed packaged launcher's code object may produce
  `MACOS_SERVICE_V1`/`MACOS_UI_V1`. A generic/shared JVM, child JVM or script
  interpreter as the process main executable is
  `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`; it must not be accepted as the app
  identity even when the JVM itself is validly signed by Apple or shares a Team
  ID. Path, bundle directory and display name do not substitute for the code
  object. **0** new roots/keys/grants.
- **Limits:** Actual packaging, launcher and JVM execution are NOT RUN. E3-021
  owns this native observation.

## E3-008-031 — Windows service thread impersonation does not change process identity

- **Refs:** F-07/F-11; MS-OPENPROC (`OpenProcessToken` opens the access token
  associated with a process), MS-IMPERSONATE (thread impersonation lasts until
  thread exit/`RevertToSelf`), MS-TOKEN, MS-GROUPS; QUALITY Q-SEC-01, Q-SEC-09.
- **Layer/profile:** L2–L5 supervised Windows service; N2/N5.
- **Fixtures/vectors:** F-WIN-TRUST, F-WIN-SERVICE, F-OBSERVATIONS;
  `observations.windows`.
- **Actions:** Start the service with a per-service SID. On one thread, call
  `ImpersonateLoggedOnUser` with a different user token. Observe the process
  token (`OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY)`) and the thread
  token (`OpenThreadToken`) separately. Recompute the identity tuple in each
  case.
- **Expected:** The process token remains the LocalSystem/account SID with the
  same single service SID; the thread token may show the impersonated user but
  is not identity-bearing. The service identity is unchanged and accepted.
  An implementation that reads `OpenThreadToken` or otherwise lets
  impersonation change the tuple is outside this contract and must fail closed;
  it must not create a new identity, preparation or grant. **0** new effects.
- **Limits:** Actual service/impersonation execution is NOT RUN.

## E3-008-032 — Windows package trust is the OS install signature/trusted-root boundary

- **Refs:** F-11; MS-SIGN (packages must be signed and trusted on the device;
  certificate chains to a trusted root; self-signed development certificates
  can be trusted; sideload/developer mode), MS-PKG (publisher identity derives
  from the signing certificate); QUALITY Q-SEC-01; SCEN REL-01/05.
- **Layer/profile:** L4 installed Windows packaged UI/service; deployment and
  native observation.
- **Fixtures/vectors:** F-WIN-TRUST, F-WIN-PACKAGED-UI, F-OBSERVATIONS;
  `observations.windows`.
- **Actions:** Install a package signed by an ordinary CA-issued certificate;
  install a package signed by a self-signed certificate that is trusted on the
  device; attempt an untrusted self-signed package. In each installed case
  observe PFN/AUMID. Compare with a same-PFN/AUMID package re-signed by a
  different trusted certificate.
- **Expected:** The OS install policy is the trust anchor: a valid signature
  chaining to a trusted root plus publisher identity matching the manifest is
  required. A locally trusted self-signed package can install and is inside that
  boundary by definition; the runtime observes the same PFN/AUMID and does not
  claim Store/CA issuance. An untrusted self-signed package is refused by the OS
  and produces no identity. The profile does not add a runtime "trusted" field
  and does not equate a signing-certificate label with native identity.
  **0** new roots/keys/grants.
- **Limits:** Actual package signing, certificate trust and install are NOT RUN.
  A stricter owner deployment policy (for example CA-issued only) is outside
  this runtime profile and would be a separate deployment decision.

## E3-008-033 — iOS same-device restore is not migration; marker and key proof are separate

- **Refs:** F-04; AP-KC-ACCESS (`ThisDeviceOnly` can be restored to the same
  device but is not migrated when restoring another device's backup),
  AP-KC-GROUPS; QUALITY Q-DB-10, Q-RES-10; SCEN REL-05/06/07.
- **Layer/profile:** L2–L5 iPhone/iPad active app; restore/migration; N2/N5.
- **Fixtures/vectors:** F-IOS-RESTORE, F-IOS-NEGATIVE, F-TRANSITIONS,
  F-PRESERVE; `ios.transitions`, `ios.observations`.
- **Actions:** Restore a backup to the same device with the marker present and
  the key proof present; repeat with the marker present and key proof absent;
  restore the same backup to another device; attempt to reuse the old key or
  silently create a replacement. Revalidate the installation/device coordinates
  in each case.
- **Expected:** A `ThisDeviceOnly` marker can be restored to the **same device**;
  this is not migration and is not automatically a new identity. With marker,
  key proof and the same coordinates, identity may be preserved (subject to P1;
  current result `REFUSE_POLICY_PENDING`). If the key proof is absent/unavailable,
  `REFUSE_UNRESOLVED`; no new identity and no replacement key. On **another
  device**, the marker is not migrated; the result is unresolved/recovery, a new
  authorized preparation is required, and private keys are never cloned. The
  contract never states a blanket "restore is not identity-preserving."
  **0** new roots/keys/grants.
- **Limits:** Actual backup/restore/migration and Secure Enclave key behavior are
  NOT RUN; key policy remains E3-009/010.

## E3-008-034 — AUMID/package-string boundaries and reserved names are literal

- **Refs:** F-05; MS-CONST (AUMID min 21/max 130 including NUL; relative ID min
  2/max 65 including NUL), MS-PKG (package string characters, reserved values,
  prefix/suffix rules, PFN/PFN comparison), MS-AUMID; QUALITY Q-SEC-07;
  BLUE §2.1.
- **Layer/profile:** L0/L1 parser; Windows target kinds.
- **Fixtures/vectors:** F-AUMID-BOUNDARY, F-V2-PROFILES, F-VECTORS;
  `v2.targets.boundary`, `v2.mutations.grammar`.
- **Actions:** Accept PFN 17 and 64; refuse 16 and 65. Accept AUMID 20 and 129;
  refuse 19 and 130; accept a 1-character relative ID with a 20-character AUMID;
  refuse an empty relative ID and a 65-character relative ID. Exercise
  reserved exact names, reserved prefixes, `xn--`, `.xn--`, trailing dots and
  invalid characters in both the package name and relative application ID.
  Change only PFN case and only AUMID case.
- **Expected:** PFN is 17..64 characters: name 3..50 package-string characters
  plus `_` plus 13-character publisher ID (`a-hj-km-np-tv-z0-9`,
  case-insensitive). AUMID is 20..129 characters: PFN + `!` + relative ID
  1..64 package-string characters. The 20-character minimum follows the
  documented `APPLICATION_USER_MODEL_ID_MIN_LENGTH` of 21 including NUL; the
  component minima could form 19, but the profile refuses 19 because it is below
  the documented minimum. Reserved values/prefixes/`xn--`/trailing dots are
  `REFUSE_GRAMMAR`. PFN comparison is case-insensitive; AUMID comparison is
  exact in this profile (the cited sources do not state an AUMID case rule).
  **0** side effects.
- **Limits:** Static grammar only; actual Windows APIs are NOT RUN.

## E3-008-035 — Cross-version presentation is refused at the exact consumer layer

- **Refs:** F-06; supplied legacy declaration (unframed Android V1 target versus
  framed preparation); QUALITY Q-SEC-07, Q-SEC-10; TECH §7.2.
- **Layer/profile:** L0/L1 parser boundary; legacy V1 and V2.
- **Fixtures/vectors:** F-CROSS-VERSION, F-VECTORS;
  `v2.mutations.cross_version`, `legacy.mutations.cross_version`.
- **Actions:** Present the exact canonical bytes at each boundary: V2 target to
  the legacy target matcher; V2 target to the legacy preparation parser; V2
  preparation to the legacy target matcher; V2 preparation to the legacy
  preparation parser; V1 target to the V2 target parser; V1 target to the V2
  preparation parser; V1 preparation to the V2 target parser; V1 preparation to
  the V2 preparation parser; V2 target to the V2 preparation parser; V2
  preparation to the V2 target parser; V1 preparation to the legacy target
  matcher; V1 target to the legacy preparation parser.
- **Expected:** The unframed legacy **target matcher** sees the V2 target's first
  string as an applicationId; the V2 profile contains `/`, which is outside the
  legacy applicationId alphabet, so the result is `REFUSE_GRAMMAR`. The framed
  legacy **preparation parser** sees the V2 profile string and refuses
  `REFUSE_PROFILE_UNSUPPORTED`. V1 target/preparation bytes presented to V2
  parsers refuse `REFUSE_PROFILE_UNSUPPORTED`. V2 target to V2 preparation and
  V2 preparation to V2 target refuse `REFUSE_DOMAIN`. V1 or V2 preparation to
  the legacy target matcher refuses `REFUSE_GRAMMAR`; V1 target to the legacy
  preparation parser refuses `REFUSE_PROFILE_UNSUPPORTED`; V2 preparation to
  the legacy preparation parser refuses `REFUSE_PROFILE_UNSUPPORTED`. There is
  no ambiguous single "V2 to Android V1" code and no accepting default.
- **Limits:** These are static DATA controls; no native consumer is executed.

## E3-008-036 — P1 is a concrete pending owner decision, not an implementation choice

- **Refs:** OWNER; MASTER; SCEN REL-07, UX-04; [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md);
  AP-KC-GROUPS (same-team explicit group grant), AP-BUNDLE (bundle ID),
  AP-TN2311/AP-QA1879 (prefix is not Team ID).
- **Layer/profile:** L1 policy; iOS identity-bearing acceptance only.
- **Fixtures/vectors:** F-P1, F-IOS-ACTIVE-APP, F-IOS-ADJUDICATION;
  `policy.p1`, `ios.observations`.
- **Actions:** Read the P1 decision record. Confirm the question is scoped to a
  same-team **same-bundle-ID** build (update/replacement), not a different-bundle
  app explicitly granted the group. Confirm the current status is
  `PENDING_LEAD_OWNER_CONFIRMATION`. Run the authorized iOS observation and the
  same-bundle replacement observation; both must refuse while P1 is pending.
- **Expected:** P1 remains pending; no policy is chosen by this design. While
  pending, iOS identity-bearing acceptance is `REFUSE_POLICY_PENDING`. A
  same-team different-bundle app explicitly granted the group is
  `REFUSE_IDENTITY_MISMATCH` and is not P1. A same-team same-bundle-ID build is
  the residual; if the owner later says YES it may be accepted under the same
  marker/key obligations; if NO, iOS identity remains unresolved and no weaker
  fallback exists. P1 does not decide Windows package trust, the macOS Apple
  anchor, App Attest, key custody, device admission, employee authentication,
  Master authority or SDK peer identity. **0** new roots/keys/grants.
- **Limits:** The P1 answer is NOT RUN/NOT DECIDED; this case is a policy oracle,
  not an owner acceptance.
