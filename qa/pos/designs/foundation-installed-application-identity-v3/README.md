# Foundation installed application/service identity — v3

**Design ID:** `foundation-installed-application-identity-v3`
**Owning task:** #78 (E3-008), Feature #12, Epic #3; platform owners #56/#57.
**Base:** preserved v2 proposal (nine files), reviewed against worktree revision
`afdd78b427017e7824c10c77a6385cb762a79801`; the v2 proposal's own base was
accepted `main` at `f381fe9183e5d544355e6c7518290e802a235e6b`.
**Status:** frozen design correction, **P1 pending**, **NOT RUN** at every
runtime/native/trust layer.
**Supersedes:** `foundation-installed-application-identity-v2` as the current
independent design. The v1 and v2 proposal bytes are preserved separately and
are not mutated.

This is an independent requirements/public-contract design. It was written
without reading the withheld source audit, application implementations, tests,
diffs, implementation reviews, results or algorithms. It does not claim
implementation, native provider wiring, installed execution, code-signing trust,
device qualification, owner acceptance or production readiness.

## Why v3 exists

The independent v2 contract review found six contract blockers and seven
precision/coverage gaps. v3 corrects all thirteen without changing legacy bytes
or canonical V2 bytes:

1. **macOS signer trust (F-01).** The v2 profile used
   `SecCodeCheckValidity(self, kSecCSDefaultFlags, NULL)`, which validates the
   signature but imposes no trusted anchor. v3 requires an explicit
   `identifier … and anchor apple generic and certificate leaf[subject.OU] = …`
   requirement. A self-signed code object with copied identifier/Team ID/DR is
   `REFUSE_SIGNER_TRUST` (case 029).
2. **P1 scope (F-02).** v2 asked about a same-team different-bundle app
   explicitly granted the App ID group, but that app fails the bundle comparison.
   v3 asks the actual residual: a same-team **same-bundle-ID**
   update/replacement. The different-bundle case is explicitly refused. P1
   remains pending; no policy is chosen.
3. **macOS process identity (F-03).** v3 requires the signed packaged launcher
   as the process main executable. A generic/shared JVM, child JVM or script
   interpreter is `REFUSE_PROCESS_IDENTITY_UNSUPPORTED` (case 030).
4. **Same-device restore (F-04).** v3 splits same-device restore (the
   `ThisDeviceOnly` marker may be restored; the key proof is separate) from
   other-device migration (marker not migrated; no key cloning) (case 033).
5. **AUMID grammar (F-05).** v3 enforces Microsoft's documented 20..129
   character AUMID minimum/maximum (constants include NUL), package-string
   reserved names, `con.`-style prefixes, `xn--`, `.xn--` and trailing dots.
   A 19-character AUMID is a literal negative (cases 018/034).
6. **Cross-version codes (F-06).** v3 defines the exact consumer layer: the
   legacy target matcher returns `REFUSE_GRAMMAR` for V2 target bytes, while the
   legacy preparation parser returns `REFUSE_PROFILE_UNSUPPORTED`; V2
   target/preparation domain mismatches return `REFUSE_DOMAIN` (cases 004/035).
7. **Coverage/manifest/wording (F-07–F-13).** `v2.preparations` is bound to case
   020; factory and cross-version mutations are in the preservation sweep;
   field-min/max and exact-cap controls are literal; wildcard, impersonation,
   same-device restore, self-signed macOS and AUMID-reserved negatives exist;
   `manifest.sha256` records the manifest hash outside the manifest; the
   transition fixture is complete; Windows install trust is explicit; the
   legacy-hash wording is precise; and the validator's limits are stated.

## Case ID stability

E3-008-001 through E3-008-028 retain their existing IDs and topics. The v3
corrections are recorded in place for 004 (cross-version layers), 005 (AUMID/
install trust), 009/010/022 (macOS anchor/launcher), 012/014/016/023 (iOS P1/
restore scope), 018/019/028 (AUMID/caps), 026 (factory/cross-version preservation
sweep) and 027 (coverage/P1). New cases E3-008-029 through E3-008-036 are
distinct: 029 macOS self-signed/copied-field, 030 macOS launcher/JVM, 031 Windows
impersonation, 032 Windows package trust, 033 iOS restore/migration, 034
AUMID/package-string boundaries, 035 cross-version consumers and 036 P1 policy.
No old case ID is reused for a different topic.

## What is frozen

- Truthful, explicitly discriminated installed application/service identity
  profiles for Windows, macOS and iOS, with Android V1 kept as its own exact
  legacy profile.
- The exact native facts that are identity-bearing versus version/build
  observations, their positive observation APIs, grammar, finite bounds,
  retained bytes and comparison semantics.
- An additive, explicitly versioned `v2` target/preparation/signing/envelope
  contract that does not reinterpret legacy Android V1.
- The corrected legacy full-framed signing boundary, with literal legacy target,
  preparation body, framed preparation record, signing-message and signed-
  envelope vectors and mutations.
- An explicit macOS Apple anchor and self-signed negative; an explicit Windows
  OS install trust boundary and process-token/thread-impersonation distinction;
  and a signed packaged launcher process rule.
- Independent positive, negative, boundary and cap cases with exact expected
  results.
- A static reconstruction/validation script that checks frozen bytes, lengths,
  SHA-256, counts, IDs, references, cap controls and mutation outcomes without
  importing production code.
- A concrete iOS P1 decision record, scoped to the actual same-bundle-ID
  residual and left pending for the owner.

## What is not frozen or implemented here

- Native provider implementations, key custody/protection, opened storage and
  namespace, OS boot/session, branch/company/device assignment, employee
  authentication and SDK peer identity.
- The final non-Android minimum OS/CPU/deployment matrix (preserved U1).
- Concrete Windows/macOS/iOS key tiers or assurance vocabulary (preserved U2).
- A universal boot/session or clock-rollback policy (preserved U3).
- Native namespace/file-identity representations (preserved U4).
- Protected-record/native-key/authority-history byte vectors for earlier formats
  (preserved U5).
- The exact setup persistence/failure cut (preserved U6).
- Any claim that a platform label, path, package/bundle name, configured Team ID,
  signer string or key-policy label proves native context, signer trust or
  readiness.
- App Attest as a mandatory identity anchor. It is evaluated as a public
  alternative and rejected for local mandatory use; a future central-assurance
  card may add it optionally.
- The P1 policy answer. The iOS profile is conditional on the owner accepting
  the same-team same-bundle-ID signing trust boundary.
- The separate Queue product, its release configuration and unrelated modules.
  This design touches only the E3-008 POS identity design directory.

## Files

| File | Purpose |
| --- | --- |
| [CONTRACT.md](CONTRACT.md) | Normative profiles, byte grammar, native observation rules, trust/process boundaries, transitions, refusal invariants, correction record |
| [PLATFORM-TRUST.md](PLATFORM-TRUST.md) | Explicit macOS anchor, Windows install trust, iOS residual, process-token distinction and policy register |
| [IOS-ADJUDICATION.md](IOS-ADJUDICATION.md) | iOS actual property, public alternatives, App Attest facts, chosen proof obligations, same-device restore and P1 context |
| [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md) | Concrete minimal owner decision record; status PENDING, no policy chosen |
| [cases.md](cases.md) | 36 independent cases with refs, layers, fixtures, actions and exact expected outcomes |
| [fixtures.json](fixtures.json) | Synthetic semantic fixtures, trust boundaries, observations, complete transition matrix, preservation sentinel and case index |
| [vectors.json](vectors.json) | 42 canonical vectors, 8 cap controls, 308 mutations, cross-version oracles, iOS observations and P1 record |
| [validate.py](validate.py) | Static-only independent reconstruction/validation |
| [STATIC-CHECKS.md](STATIC-CHECKS.md) | Actual static check command and result; runtime remains NOT RUN |
| [manifest.json](manifest.json) | Design counts and file SHA-256 values checked by `validate.py` |
| `manifest.sha256` | Separate manifest hash, outside manifest self-hash recursion |

## Platform and role preservation

| Platform | Profile(s) | Required roles preserved | Separate native observation |
| --- | --- | --- | --- |
| Windows | `WINDOWS_PACKAGED_APP_V1`, `WINDOWS_SERVICE_V1`, `WINDOWS_PACKAGED_SERVICE_V1` | UI/client; separately supervised service/Master runtime | Package identity, PFN/AUMID, service SID, account SID, AppContainer context, process/thread token, OS install trust |
| macOS | `MACOS_SERVICE_V1`, `MACOS_UI_V1` | Supervised service/Master runtime; UI/client | Code signature, explicit Apple anchor, Team ID, designated requirement, CDHash observation, signed packaged launcher |
| Android | Legacy `ukkera.installation/self-owned-local-p256/v1` | Master and Client, API 24+ | Exact legacy four-field target and corrected full-framed signing boundary; no V2 reinterpretation |
| iPhone | `IOS_ACTIVE_APP_V1` | Master while active; Client | Bundle ID + App ID keychain group marker; separate key proof; IDFV/device class/version/build; same-device restore vs migration; P1 pending |
| iPad | `IOS_ACTIVE_APP_V1` | Master while active; Client | Same identity profile; device class observation only; P1 pending |

Native observation obligations remain separately owned by E3-014 (Windows),
E3-021 (macOS) and E3-028 (iOS), with E3-009/010 for key custody; all are
**NOT RUN**. The design freezes identity profiles, not the 25 ordered
Master/Client pair runs. No platform or role is dropped. A profile that cannot
positively observe its identity-bearing facts refuses or remains explicitly
unresolved; it does not fall back to another platform, an `OTHER`/`UNKNOWN`
default, a guessed Android UID/signature/commitment, a path or a display label.

## Comparison-domain note

There is no blanket case-fold. Windows PFN comparison uses the documented runtime
API's case-insensitive domain; the manifest `Identity@Name` and `Publisher` are
case-sensitive at authoring and are not the compared fields. AUMID is exact in
this profile because the cited sources do not state a case-insensitive AUMID
rule. macOS code-signing identifiers are exact and are not `CFBundleIdentifier`
(TN3127); `CFBundleIdentifier` is a case-insensitive observation only. iOS bundle
IDs are case-insensitive identity comparisons; the App ID keychain access group
is exact and is not a Team ID, default group, custom group or entitlement-list
claim. Android V1 remains exact four-field equality. The full matrix is in
[CONTRACT.md](CONTRACT.md) §3 and §5.3.

## Versioning note

The wire profile remains `ukkera.installation/self-owned-local-p256/v2`. v3 is a
**design-contract correction**, not a third wire format: the v2 candidate was
reviewed but not accepted as the current contract. The canonical V2 bytes are
unchanged. The grammatical corrections remove only values that were never valid
under the official constants or are unsafe in the macOS requirement string
(AUMID/relative-ID bounds and package-string reserved names; `"` and `\` in the
signing identifier). A distinct V3 wire profile would imply a deployed v2
compatibility surface that does not exist. See [CONTRACT.md](CONTRACT.md) §5.6.
The legacy V1 format is never reinterpreted.

## iOS in one paragraph

The original requirements need a truthful installed-app/device identity, not a
new exclusive signer-introspection API. iOS has no public `SecCode`/`SecTask`
surface. v3 therefore uses the OS-enforced code-signing fact that the app belongs
to its **App ID keychain access group**: a durable non-secret marker item exists
in that exact group; a read-only query with the explicit group returns the item
with an identical `kSecAttrAccessGroup` and the fixed marker value;
`Bundle.main.bundleIdentifier` matches the target case-insensitively; and a
separate E3-009/010 key proof establishes a non-exportable installation key in
the same group and proves possession. A read miss is ambiguous and unresolved,
never "not authorized." Team ID, App ID prefix, entitlement lists and
default/custom groups are never claimed. App Attest is not mandatory because
`attestKey` needs an Apple server, `isSupported` varies, keys do not survive
reinstall/migration/restore and Apple requires an independent verifier. The
actual residual is **P1**: whether a same-team **same-bundle-ID** build (an
update/replacement that automatically has the same App ID group) is inside the
signing trust boundary. A same-team **different-bundle** app explicitly granted
the group is refused by the bundle comparison and is not P1. P1 remains pending;
while pending, iOS identity-bearing acceptance is `REFUSE_POLICY_PENDING`. If P1
is NO, iOS identity remains unresolved and no weaker fallback is accepted.
Details are in [IOS-ADJUDICATION.md](IOS-ADJUDICATION.md) and
[P1-DECISION-RECORD.md](P1-DECISION-RECORD.md).

## Source mapping

Original requirements are the unmodified archive recorded by
`qa/pos/requirements/original-manifest.json`. The design uses only the assigned
sections and the assigned owner directives.

| Key | Source and assigned use |
| --- | --- |
| OWNER | `qa/pos/requirements/OWNER-DIRECTIVE.md` — local scope, independent design separation, no fake central service, unrun evidence is not pass |
| MASTER | `qa/pos/requirements/OWNER-MASTER-AUTHORITY.md` — current Master authority is independent of native identity, client grants and cached state |
| DEVICE | `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md` — development completion vs deferred runtime; unrun/blocked/failed remain distinct |
| ANDROID | `qa/pos/requirements/OWNER-ANDROID-COMPATIBILITY.md` — API 24+, genuine AndroidKeyStore, truthful protection, no bypass/reset, protected file and lifecycle requirements |
| TECH | `POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md` §§1, 3, 4, 7, 8, 11 — shared rules/native adapters, foundation identity/storage spike, Windows/macOS/Android/iOS host rows, Room durability/encryption, P2pKit identity, completion evidence |
| ARCH | `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §§4–8, 18, 23 — platform deployment, mobile hosting, device vs employee identity, local auth, token enforcement, user switching, master lifecycle/recovery, observable states |
| BLUE | `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §§1, 2.1, 3, 4.2, 8 — authority/identity separation, UUID/scalar rules, persistence ownership, local auth records, authority/recovery records |
| QUALITY | `POS_TEST_AND_QUALITY_PLAN.md` §§1, 2, 3, 7, 9, 10, 16 — evidence states, invariants, test layers, storage gates, auth/tenancy gates, recovery matrix, evidence format |
| SETUP | `POS_COMPANY_POLICIES_AND_CATALOG.md` §7 — resumable setup, master/branch identity, local storage/users/recovery, go-live without recurring wizard/cloud lease |
| SCEN | `POS_ACCEPTANCE_SCENARIOS.md` OWN-01/02, REL-01/05/06/07, UX-01/03/04/06 — branch/account separation, offline one-device operation, handover/return, mobile lifecycle, setup resume/training/go-live, unknown-outcome preservation |
| TRACE | `POS_TEST_TRACEABILITY.csv` rows for the cited scenarios; all remain `NOT RUN` |
| PRIOR | Assigned `native-platform-identity-v1` design directory — U1–U6 preserved as unresolved exact facts, not accepted exact profiles |
| SDK | `qa/pos/contracts/LOCAL-NATIVE-SDK-ASSOCIATION.md` and `qa/pos/freezes/native-sdk-association-v1/` — boundary only; SDK association is not redefined here |
| V1/V2 | Preserved `foundation-installed-application-identity-v1`/`v2` proposals — historical inputs; v1's R1 boundary is corrected here, v2's findings are adjudicated here; their bytes are retained |

## Official platform/API references

These are references used to verify availability and semantics, not profile
choices copied from an implementation. Accessed 8 November 2026.

| Key | Official source |
| --- | --- |
| MS-PKG | Microsoft, [An overview of Package Identity in Windows apps](https://learn.microsoft.com/en-us/windows/apps/desktop/modernize/package-identity-overview) — 5-part identity, package strings, PFN/AUMID, runtime case rules, limits |
| MS-IDENTITY | Microsoft, [Identity element](https://learn.microsoft.com/en-us/uwp/schemas/appxpackage/uapmanifestschema/element-identity) — manifest `Name`/`Publisher` authoring semantics |
| MS-CONST | Microsoft, [Identity constants](https://learn.microsoft.com/en-us/windows/win32/appxpkg/identity-constants) — PFN/AUMID/relative-ID/full-name bounds, including NUL-terminator note |
| MS-FULL | Microsoft, [GetCurrentPackageFullName](https://learn.microsoft.com/en-us/windows/win32/api/appmodel/nf-appmodel-getcurrentpackagefullname) — packaged process and error semantics |
| MS-FAMILY | Microsoft, [GetCurrentPackageFamilyName](https://learn.microsoft.com/en-us/windows/win32/api/appmodel/nf-appmodel-getcurrentpackagefamilyname) |
| MS-AUMID | Microsoft, [GetCurrentApplicationUserModelId](https://learn.microsoft.com/en-us/windows/win32/api/appmodel/nf-appmodel-getcurrentapplicationusermodelid) |
| MS-DETECT | Microsoft, [Detect package identity and runtime context](https://learn.microsoft.com/en-us/windows/msix/detect-package-identity) — `ERROR_INSUFFICIENT_BUFFER` vs `APPMODEL_ERROR_NO_PACKAGE`; other values are errors |
| MS-SIGN | Microsoft, [Sign an MSIX package](https://learn.microsoft.com/en-us/windows/msix/package/signing-package-overview) — package must be signed and trusted; certificate chains to a trusted root; self-signed development signing; sideload/developer mode |
| MS-SID | Microsoft, [SERVICE_SID_INFO](https://learn.microsoft.com/en-us/windows/win32/api/winsvc/ns-winsvc-service_sid_info) — per-service SID types, token addition, `NT SERVICE\SvcName` |
| MS-TOKEN | Microsoft, [GetTokenInformation](https://learn.microsoft.com/en-us/windows/win32/api/securitybaseapi/nf-securitybaseapi-gettokeninformation) — token query semantics |
| MS-GROUPS | Microsoft, [TOKEN_GROUPS](https://learn.microsoft.com/en-us/windows/win32/api/winnt/ns-winnt-token_groups) — group SIDs and attributes |
| MS-OPENPROC | Microsoft, [OpenProcessToken](https://learn.microsoft.com/en-us/windows/win32/api/processthreadsapi/nf-processthreadsapi-openprocesstoken) — token associated with a process |
| MS-IMPERSONATE | Microsoft, [ImpersonateLoggedOnUser](https://learn.microsoft.com/en-us/windows/win32/api/securitybaseapi/nf-securitybaseapi-impersonateloggedonuser) — thread impersonation until thread exit/`RevertToSelf` |
| MS-APPC | Microsoft, [TOKEN_APPCONTAINER_INFORMATION](https://learn.microsoft.com/en-us/windows/win32/api/winnt/ns-winnt-token_appcontainer_information) — AppContainer SID |
| MS-SIDSTR | Microsoft, [ConvertSidToStringSid](https://learn.microsoft.com/en-us/windows/win32/api/sddl/nf-sddl-convertsidtostringsida) — canonical S-R-I-S-S… string form |
| MS-SID-DEF | Microsoft, [Security identifiers](https://learn.microsoft.com/en-us/windows/win32/secauthz/security-identifiers) — SID components |
| MS-SVC-PKG | Microsoft, [Convert an installer that includes services](https://learn.microsoft.com/en-us/windows/msix/packaging-tool/convert-an-installer-with-services) — MSIX service support from Windows 10 2004; packaged-service qualification remains explicit |
| AP-SELF | Apple, [SecCodeCopySelf](https://developer.apple.com/documentation/security/seccodecopyself(_:_:)) — code object for the code making the call; macOS/Mac Catalyst, not iOS |
| AP-INFO | Apple, [SecCodeCopySigningInformation](https://developer.apple.com/documentation/security/seccodecopysigninginformation(_:_:_:)) — signing information; retrieval does not validate; not iOS |
| AP-VALID | Apple, [SecCodeCheckValidity](https://developer.apple.com/documentation/security/seccodecheckvalidity(_:_:_:)) — dynamic validation; optional requirement; `NULL` imposes no additional conditions; macOS/Mac Catalyst, not iOS |
| AP-DR | Apple, [SecCodeCopyDesignatedRequirement](https://developer.apple.com/documentation/security/seccodecopydesignatedrequirement(_:_:_:)) — DR retrieval; does not validate the signature; not iOS |
| AP-REQ-DATA | Apple, [SecRequirementCopyData](https://developer.apple.com/documentation/security/secrequirementcopydata(_:_:_:)) — exact requirement blob; not iOS |
| AP-REQ | Apple, [TN2206: macOS Code Signing In Depth](https://developer.apple.com/library/archive/technotes/tn2206/_index.html) — trust is policy; signature validity vs designated requirement vs anchor; requirement-language table; self-signed/homemade CA behavior |
| AP-UNIQUE | Apple, [kSecCodeInfoUnique](https://developer.apple.com/documentation/security/kseccodeinfounique) — tied to current version, unlike stable identifier |
| AP-TEAM | Apple, [kSecCodeInfoTeamIdentifier](https://developer.apple.com/documentation/security/signing-information-dictionary-keys) — team identifier key |
| AP-TN3127 | Apple, [TN3127: Inside Code Signing: Requirements](https://developer.apple.com/documentation/technotes/tn3127-inside-code-signing-requirements) — code-signing identifier is signer-chosen, typically but not necessarily the bundle identifier |
| AP-TN2311 | Apple, [TN2311: Managing Multiple App ID Prefixes](https://developer.apple.com/library/archive/technotes/tn2311/_index.html) — legacy App ID prefixes vs Team ID; keychain access groups; prefix change effects |
| AP-QA1879 | Apple, [QA1879: Resolving App ID Prefix Mismatching](https://developer.apple.com/library/archive/qa/qa1879/_index.html) — App ID prefix is the 10-character prefix; sometimes equal to Team ID, not always |
| AP-BUNDLE | Apple, [CFBundleIdentifier](https://developer.apple.com/documentation/bundleresources/information-property-list/cfbundleidentifier) — alphanumeric/hyphen/period, reverse-DNS, case-insensitive |
| AP-KC-GROUPS | Apple, [Sharing access to keychain items among a collection of apps](https://developer.apple.com/documentation/security/sharing-access-to-keychain-items-among-a-collection-of-apps) — app ID as signed entitlement; access-group order; default/keychain groups; same-team explicit group grant; unauthorized-group no-match |
| AP-KC-ATTR | Apple, [kSecAttrAccessGroup](https://developer.apple.com/documentation/security/ksecattraccessgroup) — item access group, default group, explicit query, unauthorized-group no-match |
| AP-ERR-MISSING | Apple, [errSecMissingEntitlement](https://developer.apple.com/documentation/security/errsecmissingentitlement) — `SecItemAdd` failure for an unauthorized access group; access groups come from keychain-access-groups, app identifier and app groups |
| AP-KC-ACCESS | Apple, [Restricting keychain item accessibility](https://developer.apple.com/documentation/security/restricting-keychain-item-accessibility) — `WhenUnlockedThisDeviceOnly` can be restored to the same device but is not migrated to another device |
| AP-IDFV | Apple, [UIDevice.identifierForVendor](https://developer.apple.com/documentation/uikit/uidevice/identifierforvendor) — changes on vendor-app removal/reinstall; not stable authority |
| AP-SECTASK | Apple, [SecTaskCopyValueForEntitlement](https://developer.apple.com/documentation/security/sectaskcopyvalueforentitlement(_:_:_:)) — macOS/Mac Catalyst, not iOS |
| AP-APP-ATTEST | Apple, [DCAppAttestService](https://developer.apple.com/documentation/devicecheck/dcappattestservice) — iOS/iPadOS 14+; Secure Enclave key; Apple attestation; assertions |
| AP-APP-ATTEST-GUIDE | Apple, [Establishing your app's integrity](https://developer.apple.com/documentation/devicecheck/establishing-your-app-s-integrity) — `isSupported`; `attestKey` accesses a remote Apple server; keys do not survive reinstall/migration/restore |
| AP-APP-ATTEST-SERVER | Apple, [Validating apps that connect to your server](https://developer.apple.com/documentation/devicecheck/validating-apps-that-connect-to-your-server) — server verification, App ID hash, counter, assertion verification, receipt |
| AP-TEAM-ID | Apple, [Team ID glossary](https://developer.apple.com/help/glossary/team-id) — unique 10-character Team ID |
| AP-APPID | Apple, [Creating and Configuring App IDs](https://developer.apple.com/library/archive/documentation/ToolsLanguages/Conceptual/DevPortalGuide/CreatingandConfiguringAppIDs/CreatingandConfiguringAppIDs.html) — 10-character Team ID and bundle-ID search string |

## Engineering decisions for lead review

These are bounded choices needed to freeze a testable contract. They do not
grant authority or claim implementation.

| ID | Decision | Rationale / safety assumption | Affected cases/vectors |
| --- | --- | --- | --- |
| D1 | Legacy `bodyBytes` in `signed-body/v1` and `signed-document/v1` is the **entire framed** `native-preparation/v1` record. | Supplied public declaration; unchanged Android wins. The target/body/record stay identical; only the signing/envelope vectors are re-frozen. There is no body-only compatibility variant. | E3-008-002, 003 |
| D2 | `int`/`long` are nonnegative **signed** ranges; a high-bit-set encoding is refused. | Supplied declaration; not an open design choice. | E3-008-018/019 |
| D3 | macOS identity includes the SHA-256 of the exact designated-requirement blob; a DR change is identity-changing even if Team ID is unchanged. | The DR is the platform's own update-identity anchor and is stable across approved updates that keep the same signing authority; a renewed certificate that changes the DR is a principal transition. | E3-008-009, 022 |
| D4 | An unpackaged Windows UI/client has no identity-bearing profile and is explicitly unresolved; Windows UI/client identity requires packaging. | Windows exposes package identity for packaged processes; no public OS-enforced installed-app identity for an unpackaged UI process. Path, file version, Authenticode file check, account SID and signer string are not substitutes. | E3-008-008, 027 |
| D5 | iOS has a bounded `IOS_ACTIVE_APP_V1` target: bundle ID + exact App ID keychain access group, with a durable non-secret marker, exact observed `agrp`, separate key-custody proof and P1. | App ID is a code-signing-protected entitlement; the marker/read is OS-enforced; a foreign app cannot access the group. Conditional on P1. | E3-008-011–017, 033, 036 |
| D6 | A packaged Windows service requires both package identity and a per-service SID; actual packaged-service availability remains a native qualification obligation. | Package identity and service SID are distinct OS-enforced facts. If the packaged service context cannot expose a service SID, the profile remains unresolved rather than falling back to package identity alone. | E3-008-007 |
| D7 | App Attest is not a mandatory identity anchor and is not a target field. | `attestKey` needs an Apple server, `isSupported` varies, keys do not survive reinstall/migration/restore, and Apple requires an independent server verifier. Optional future central assurance only; no hidden network dependency. | E3-008-017 |
| D8 | V2 `bodyBytes` is the **entire framed** `native-preparation/v2` record. | Explicit additive choice; unambiguous, symmetric with the corrected V1 boundary, and domain-separated by `signed-body/v2`/`signed-document/v2`. | E3-008-019/020 |
| D9 | macOS trust is `anchor apple generic` plus the exact identifier/Team-ID requirement; a self-signed or homemade-CA code object is refused even with copied fields. | TN2206: signature validity is not trust; self-signed identities work by default for validity but not for an Apple-anchor policy. A non-Apple deployment needs a separate policy/profile. | E3-008-009, 022, 029 |
| D10 | macOS identity is observed in the signed packaged launcher process; a generic/shared JVM, child JVM or script interpreter is refused. | `SecCodeCopySelf` returns the code object for the code making the call, which for a process is the main executable. A JVM invocation is not the signed POS app. | E3-008-010, 022, 025, 030 |
| D11 | Windows package trust is the OS install signature/trusted-root policy; a locally trusted self-signed package is inside that boundary. | Microsoft requires a signed package trusted on the device; self-signed certificates are the development/sideload case. The runtime observes PFN/AUMID and does not claim Store/CA issuance. | E3-008-005, 007, 008, 021, 032 |
| D12 | iOS P1 is scoped to a same-team same-bundle-ID update/replacement, not a different-bundle explicit group grant. | Apple's different-bundle explicit grant fails the observed bundle comparison; the same-bundle update automatically has the same app ID group. P1 remains pending. | E3-008-014, 016, 023, 033, 036 |
| D13 | The V2 wire profile is retained; v3 is a design-contract correction. | The v2 candidate was reviewed but not accepted; this packet assumes no deployed V2 consumer; canonical V2 bytes are unchanged; a distinct V3 wire would add an unconsumed format. | E3-008-004, 018–020, 028, 035 |

## Preserved unresolved exact facts

U1–U6 from the assigned prior independent design remain unresolved and are not
silently converted into exact profiles:

- **U1:** final non-Android minimum OS/CPU/deployment profiles; exact approved
  identity-preserving install/update/account transitions beyond this contract.
- **U2:** Windows/macOS/iOS requested key-policy vocabulary, assurance tiers,
  evidence, availability/unlock and recovery transitions.
- **U3:** exact OS boot/user-session observation and session/clock-rollback policy.
- **U4:** native namespace/file-identity representations, alias/relocation rules,
  valid-name grammar and finite enumeration limits.
- **U5:** exact protected-record, native-key reference, canonicalization,
  schema/version, trust and authority-history byte vectors for earlier formats.
- **U6:** exact setup persistence/failure cut and incomplete native-key
  provisioning recovery.

**P1** is the only new owner policy decision. It is scoped to same-team
same-bundle-ID iOS updates/replacements and is **PENDING**. It is not a schema
choice and does not affect Windows, macOS or Android. If P1 is NO, iOS
identity-bearing preparation remains unresolved; no weaker fallback is accepted.
See [P1-DECISION-RECORD.md](P1-DECISION-RECORD.md).

## Execution and observation rules

- Layers follow QUALITY §3: L0 contract/static, L1 policy oracle, L2 genuine
  persistence/native runtime, L3 real protected boundary/P2pKit, L4 installed
  workflow, L5 failure/security, L6 physical lifecycle.
- All cases are **NOT RUN**. A static DATA check is not a native, installed,
  device, trust or owner-acceptance result.
- Native cases require the actual OS context named in the case; a JVM, simulator,
  controlled fixture, decoded descriptor or synthetic observation cannot stand in
  for native context, key custody, installed packaging, service supervision,
  code-signing trust or physical lifecycle.
- Use isolated synthetic data only. No live migration, real financial
  transaction, deployment, central service or production credential.
- Rejections preserve original keys, history, operation IDs, actors, committed
  results and pending evidence; no new roots, keys, grants or business effects.
- Unrun, blocked and failed are distinct; none is a pass.

## Acceptance and native dependencies

**Design/contract acceptance (separate from runtime):**

- independent contract review confirms F-01–F-13 are corrected;
- all static checks pass with the actual command/output recorded;
- every case retains its stable ID or has an explicit versioned correction
  rationale; new cases have distinct IDs;
- no legacy bytes, AAD, Android matching/history or canonical V2 bytes change;
- P1 remains explicitly pending, with the concrete decision record;
- U1–U6 and all five platforms/roles remain represented.

**E3-008 development completion (separate, not claimed here):**

- native providers for Windows/macOS/iOS identity observation implemented;
- non-device production integration tests pass;
- source review complete;
- P1 decided (if YES, iOS proceeds; if NO, the iOS identity scope is explicitly
  unresolved rather than silently dropped);
- macOS anchor/launcher, Windows install-trust/token and iOS marker/key
  obligations implemented and tested;
- no unfinished implementation or unresolved in-scope defect.

**Owner acceptance (separate):** real-device/peripheral/owner campaign #61;
external facts #60. Emulator/simulator/physical execution is **NOT RUN** here.

The static pass is not contract acceptance, native evidence, security acceptance
or product readiness.

## Isolation and provenance

The design was produced as a local-only design correction in a tool-prepared
isolated worktree. Only the assigned briefs, the independent v2 review, the
preserved v1/v2 proposals, permitted owner directives/original requirement
sections, the assigned prior design, SDK association boundary files and official
OS/API documentation were read. The source audit, application implementations,
implementation-derived tests, diffs, implementation reviews, results, algorithms,
unassigned designs and other workspace records were not read. No Gradle,
application, native, device, emulator, simulator, browser, Apple service or
network execution was performed for this design.

The allowed-read log, isolation attestation and raw local command/static output
are retained outside the repository in a local-only provenance directory. The
design directory contains only project-focused design material and no private
paths, operational configuration or personal execution record.

## Freeze boundary

Case IDs, profile/target kinds, field grammar/bounds, comparison rules,
transition classifications, fixture semantics, literal vectors, mutation
outcomes and static-check expectations are frozen as v3 before any wiring. A
further necessary correction requires a separately versioned rationale; this
version and its vectors/results remain. No earlier Android V1 format, frozen
expectation, SDK association freeze or protected artifact is superseded. The
legacy signing/envelope vectors are the only legacy bytes re-frozen, and they are
re-frozen to the declaration's full-framed protocol, not to a new implementation.
