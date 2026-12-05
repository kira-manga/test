# Platform trust and process-identity boundaries — E3-008 v3

**Status:** design contract, **NOT RUN** at every native/trust layer.
This document records the explicit trust anchors and process/token boundaries
that the independent v2 review required (F-01, F-03, F-11 and the P1 re-scope).
It does not execute, observe or qualify any platform.

## 1. Trust is a per-subsystem policy, not a signature-validity claim

Apple's TN2206 states that trust is determined by policy; signature validity is
distinct from "satisfies its designated requirement" and from an explicit anchor
check. Microsoft's MSIX signing documentation similarly requires a package to be
signed and trusted on the device, with the certificate chaining to a trusted
root. The POS profile therefore names the trust policy for each platform instead
of treating "the signature is valid" as identity or trust.

| Platform | Frozen trust policy | What it proves | What it does not prove |
| --- | --- | --- | --- |
| Windows packaged UI/service | `OS_INSTALL_SIGNATURE_AND_TRUSTED_ROOT` | The package was signed and the device's install policy trusted its certificate chain and publisher identity | Store distribution, CA issuance, a runtime "trusted" bit, service supervision |
| macOS service/UI | `APPLE_GENERIC_ANCHOR` with an explicit identifier/Team-ID requirement | The current code object satisfies `anchor apple generic` and the exact target fields | Notarization, Gatekeeper distribution policy, a self-signed/homemade CA |
| iOS active app | `APP_ID_KEYCHAIN_GROUP` plus marker/key proof, conditional on `P1` | The running signed app belongs to the exact App ID keychain group and possesses the separate installation key | Team ID, App ID prefix, entitlement lists, exclusivity against a same-team same-bundle-ID replacement |

## 2. macOS — explicit Apple trusted anchor

### 2.1 Exact requirement

For a target with `signingIdentifier`, `teamIdentifier` and a designated
requirement blob, the trust check is:

```
identifier "<signingIdentifier>"
and anchor apple generic
and certificate leaf[subject.OU] = "<teamIdentifier>"
```

The requirement is compiled with `SecRequirementCreateWithString` and passed to
`SecCodeCheckValidity(self, kSecCSDefaultFlags, requirement)`, which must return
`errSecSuccess`. Signature validity alone is not enough. `SecCodeCheckValidity`
with a `NULL` requirement imposes no additional conditions and is **not** the
profile decision; it may be used only as a diagnostic control.

Apple's TN3127 states that `anchor apple generic` is satisfied by any code
signed with any code signing identity issued by Apple (unlike `anchor apple`,
which is Apple-as-Apple-code). It therefore admits Apple Development and Apple
distribution identities; the identifier, Team ID and DR checks still apply.
Developer-ID-only or notarization requirements are stricter deployment policies,
not this identity profile, and are not claimed here.

`SecCodeCopyDesignatedRequirement` retrieves the code's DR but explicitly does
not validate the signature. `SecRequirementCopyData` gives the exact blob whose
SHA-256 is the identity-bearing `designatedRequirementSha256`.

### 2.2 Self-signed/copied-field negative

TN2206 states that self-signed identities and homemade CAs work by default for
signature-validity checks, but an Apple-anchor policy does not trust them. A
self-signed code object can copy the legitimate signing identifier, Team ID and
DR blob and still be internally valid. Under this profile:

- the explicit `anchor apple generic` requirement fails;
- the result is `REFUSE_SIGNER_TRUST`;
- no identity, key, grant, Room or Master authority is produced.

A `NULL`-requirement control may report the signature as valid; that does not
change the identity decision. A deployment that genuinely uses a non-Apple
anchor (`anchor trusted` or a self-signed root) is a different deployment policy
and is not silently accepted by this profile. If the owner requires such a
deployment, it needs a separate explicit policy/profile variant.

### 2.3 Signed packaged launcher/process identity

`SecCodeCopySelf` returns the code object for the code making the call. For a
process this is the process main executable. The POS identity observation MUST
occur in the signed packaged launcher process, whose main executable is the POS
native launcher inside the signed `.app` bundle. Then `SecCodeCopySelf` returns
the app's code object.

A generic/shared JVM (`java`, `javaw`), a child JVM, a script interpreter or
another runtime process as the main executable is **not** the POS app identity:

- `java -jar` → main executable is the JVM → `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`;
- a spawned child JVM → main executable is the child JVM →
  `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`;
- a signed jpackage-style launcher that loads the JVM in-process → main
  executable is the signed launcher → eligible for the normal identity checks.

Executable path is an observation used to prove the launcher context, never
identity. E3-021 owns the native positive and negative tests. A signed JVM is
still not the app identity merely because it is validly signed or shares a Team
ID.

### 2.4 What this does not prove

- That the macOS service is correctly supervised or launched by the expected
  account.
- That the bundle is notarized or Gatekeeper-accepted.
- That a self-signed development build is an authorized production artifact.
- Keychain custody, entitlements, storage or Master authority.

## 3. Windows — package install trust and process-token identity

### 3.1 Package signing/trust

Microsoft documents that an MSIX package must be signed and trusted on the
device. The certificate must chain to one of the device's trusted roots; by
default Windows trusts most code-signing CAs. Self-signed certificates are the
development/local-testing option; sideload/developer mode permits certificates
the administrator trusts. The package manifest `Publisher` must match the
signing certificate subject, and the runtime PFN derives from that publisher.

Frozen policy:

- `WINDOWS_TRUST_POLICY = OS_INSTALL_SIGNATURE_AND_TRUSTED_ROOT`.
- A package signed by a locally trusted self-signed certificate can install and
  is inside the local deployment's OS install trust boundary by definition.
- The runtime observes PFN/AUMID; it does not observe "Store-signed" or
  "CA-issued". A runtime signer string, path or display name is not trusted
  identity.
- An untrusted self-signed package is refused by the OS and produces no
  identity.
- A stricter deployment policy (Store-only, pinned publisher certificate or
  thumbprint, specific CA) is a deployment decision outside this runtime
  identity contract. It must not be claimed as native identity evidence.

This is the Windows analogue of the P1 signing boundary, but Windows enforces
the package signature/trust at install time. It is not the same weak check as a
macOS `SecCodeCheckValidity(NULL)`.

### 3.2 Process token versus thread impersonation

The service identity MUST use the process token:

```
OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY)
GetTokenInformation(TokenUser)
GetTokenInformation(TokenGroups)
```

`OpenProcessToken` opens the token associated with the process.
`ImpersonateLoggedOnUser` changes the calling thread's security context until
thread exit or `RevertToSelf`; it does not change the process token.
`OpenThreadToken` returns the thread/impersonation token, which is not the
service identity.

Consequences:

- A client impersonation during one request does not change the service SID or
  account SID.
- A thread token that shows a different user is not accepted as a new identity.
- An implementation that reads `OpenThreadToken` or otherwise lets impersonation
  change the tuple must fail closed; it may not create a new preparation, key or
  grant.
- `SERVICE_SID_TYPE_NONE` has no service SID; the account SID alone is never
  accepted.
- A process hosting multiple services exposes multiple service SIDs; the current
  service cannot be identified, so the result is unresolved/refused.

### 3.3 What this does not prove

- That the package is installed, correctly packaged or actually running as a
  service.
- That the certificate is the production publisher or that Store ingestion
  occurred.
- Service supervision, AppContainer isolation, key custody, storage or Master
  authority.

## 4. iOS — App ID group, same-bundle residual and P1

### 4.1 What the group proof establishes

Apple documents that the app ID is formed from the App ID prefix and bundle ID,
is stored in a code-signing-protected entitlement, and is the app's default
keychain access group. An app is always in its own app ID group. A keychain item
belongs to exactly one access group. A read with an explicit
`kSecAttrAccessGroup` returns the item's OS-maintained group and value; success
proves the running signed app is entitled to that group. A read miss is
ambiguous and unresolved, never proof of non-membership.

### 4.2 Different-bundle explicit grant versus same-bundle replacement

- A same-team **different-bundle** app can be added to the target's app ID group
  through `keychain-access-groups`. It fails the observed bundle comparison and
  is `REFUSE_IDENTITY_MISMATCH`. It is not P1.
- A same-team **same-bundle-ID** build automatically has the same app ID group,
  passes the bundle comparison, and is an update/replacement of the same
  installed app. This is the actual residual and is **P1**.
- P1 is `PENDING_LEAD_OWNER_CONFIRMATION`. While pending, identity-bearing
  acceptance is `REFUSE_POLICY_PENDING`. If P1 is NO, iOS identity remains
  unresolved; no weaker fallback is accepted.

### 4.3 Same-device restore versus migration

Apple documents that a keychain accessibility value ending in `ThisDeviceOnly`
"can be restored to the same device that created a backup, but it isn't migrated
when restoring another device's backup data." Therefore:

- same-device restore may preserve the marker; the key proof is separate and may
  be absent; both are revalidated against the same coordinates; if key proof is
  absent, `REFUSE_UNRESOLVED`, no new identity and no replacement key;
- other-device migration does not migrate the marker; unresolved/recovery, new
  authorized preparation, no key cloning.

The marker alone is never key custody, and a restored marker is never assumed to
imply a restored Secure Enclave key.

### 4.4 What this does not prove

- Team ID, App ID prefix, entitlement list, default/custom group or exclusive
  signer identity.
- Key custody, Secure Enclave availability, device admission, employee identity
  or Master authority.
- P1. The owner decision is not made here.

## 5. Policy and decision register

| ID | Subject | Status | Owner / effect |
| --- | --- | --- | --- |
| P1 | Same-team same-bundle-ID iOS update/replacement inside the accepted local signing trust boundary | **PENDING_LEAD_OWNER_CONFIRMATION** | Lead/owner. Blocks iOS identity-bearing acceptance only; does not decide Windows, macOS, App Attest, keys, device admission, employee auth, Master or SDK identity |
| MAC-TRUST | macOS `anchor apple generic` + identifier/Team-ID requirement | Design decision D3, frozen | Excludes self-signed/homemade CA; a non-Apple deployment policy needs a separate variant |
| WIN-TRUST | Windows OS install signature/trusted-root policy | Design/deployment decision D-WIN, frozen | Includes locally trusted self-signed packages by definition; stricter deployment policy is outside the runtime profile |
| IOS-RESIDUAL | Same-team same-bundle-ID update/replacement | Part of P1; **PENDING** | Not a design choice while P1 is pending |
| D4 | Unpackaged Windows UI has no identity profile | Unresolved context, frozen | Requires packaging or remains unresolved |
| D6 | Packaged Windows service availability | Native qualification obligation | E3-014; no fallback to package identity alone |

The original U1–U6 facts remain unresolved:
U1 final non-Android OS/CPU/deployment matrix and exact approved transitions;
U2 key-policy vocabulary/tiers/recovery; U3 boot/session and clock-rollback;
U4 namespace/file identity; U5 protected-record/native-key/history vectors;
U6 setup persistence/failure cut. This document does not silently convert them
into exact profiles.

## 6. Native dependencies and NOT RUN status

| Card | Dependency |
| --- | --- |
| E3-014 (Windows) | Package identity/PFN/AUMID, service SID, account SID, AppContainer, process-vs-thread token, install trust execution |
| E3-021 (macOS) | `SecCodeCopySelf`, explicit anchor requirement, signing information, DR, CDHash, packaged launcher, generic/child JVM negatives |
| E3-028 (iOS) | Active-app bundle, marker creation/read, exact `agrp`/value, same-device restore/other-device migration, no extension/App Clip/Catalyst |
| E3-009/010 | Key custody/protection and iOS installation-key possession proof in the same app ID group |

All of the above are **NOT RUN**. A descriptor, a static vector, a configured
Team ID, a signer string, a marker label or a package/bundle name is not native
evidence.
