# Installed application/service identity contract v3

**Design:** `foundation-installed-application-identity-v3`
**Status:** frozen design correction, **P1 pending**, **NOT RUN** at every
runtime/native/trust layer.
**Scope:** E3-008 / Issue #78. This is the installed native identity and public
preparation/data contract slice. It is not a native-provider implementation, a
key-custody contract, a storage/namespace contract, an OS boot/session contract,
an employee-authentication contract, an SDK peer-identity contract, a
signature/trust execution result, or a whole-platform qualification.

This document uses MUST, MUST NOT, SHOULD and MAY normatively. A decoded public
record is always DATA. It never proves native context, signatures, signer trust,
Keychain entitlement, installed packaging, employee/device authority or Master
authority.

## 0. Version rule and relationship to v1/v2

1. The legacy wire profile is `ukkera.installation/self-owned-local-p256/v1`.
   Its target, preparation body, framed preparation record, matching, AAD,
   protection/role vocabulary and retained history formats 2–6 are unchanged.
   Its signing-message and signed-envelope bytes are frozen at the full-framed
   boundary required by the supplied public declaration.
2. The additive wire profile remains `ukkera.installation/self-owned-local-p256/v2`
   with `native-target/v2`, `native-preparation/v2`, `signed-body/v2` and
   `signed-document/v2`. **v3 is a design-contract correction, not a third wire
   format.** The v2 candidate was reviewed but not accepted as the current
   contract; this packet assumes no deployed V2 consumer; the
   canonical target/preparation/signing bytes are unchanged by this correction.
   Tightening the AUMID grammar and the native/policy obligations does not
   reinterpret legacy V1 and does not create a silent V3 wire profile. A consumer
   that accepted the uncorrected candidate's 19-character AUMID is outside this
   contract; it is not a compatibility target.
3. The v1 and v2 proposal directories are preserved byte-for-byte. The v3 packet
   records all nine v2 file hashes, including the v2 manifest hash, outside its
   own manifest self-hash recursion.
4. All existing bootstrap/registry AAD, native intent/key/binding, target-only
   Android pairing, SDK association, master original and retained history
   formats 2–6 remain unchanged. New namespace, boot, native binding, SDK and
   history formats are dependent cards, not implicit changes here.
5. Windows, macOS, Android, iPhone and iPad remain required, each in its required
   Master and Client roles. No role or platform is dropped to simplify a profile.
6. The current Master remains the authority for protected operations. Native
   identity matching, a supplied public descriptor, a platform label, a path, a
   package/bundle name, a configured Team ID, a signer string or a key-policy
   label never grants authority or readiness.
7. Local setup and offline reopen MUST NOT acquire a new dependency on an
   external attestation server, WAN, cloud lease or central service. iOS App
   Attest is evaluated in `IOS-ADJUDICATION.md` but is not a mandatory identity
   anchor.

## 1. Preservation boundary

1. The legacy Android V1 profile identifier, domains, four-field target,
   preparation body, framed preparation record, role ordinals, protection
   ordinals, byte grammar, caps and exact-equality matcher remain unchanged.
2. The legacy target, preparation body and framed preparation record bytes are
   not re-encoded. The legacy signing-message and signed-envelope bytes are
   frozen under the corrected full-framed boundary (target 168, body 1,043,
   record 1,116, signing message 1,190, envelope 1,262 bytes). The v1 proposal's
   narrower 1,117/1,189-byte signing/envelope bytes remain historical and are
   not the protocol.
3. `bodyBytes` in `signed-body/v1` and `signed-document/v1` is the complete
   framed `native-preparation/v1` record: `string(profileId)`,
   `string("native-preparation/v1")`, then the preparation fields. It is **not**
   the post-framing body or the target bytes alone.
4. No legacy byte other than the corrected signing/envelope boundary is
   re-frozen. The target/body/record hashes are reconstructed from the supplied
   declaration and match the preserved v1 fixture; the signing/envelope hashes
   are re-frozen under the corrected full-record boundary. The legacy grammar
   does not itself declare synthetic fixture hashes (F-12).
5. Every v2 canonical target/preparation/signing/envelope vector is unchanged by
   this design correction. The only V2 data-grammar change is the corrected
   AUMID minimum/bounds and reserved-name enforcement; the canonical values were
   already inside the corrected grammar.

## 2. Common byte grammar

The legacy grammar is preserved exactly. V2 uses the same primitives and adds
only the explicit versioned fields below.

| Primitive | Encoding | Validation |
| --- | --- | --- |
| `profileId` | `string` | Exact registered profile string; no normalization |
| `domain` | `string` | Exact registered domain string; no normalization |
| `int` | exactly 4 big-endian bytes | Nonnegative **signed** range `0..2_147_483_647`; a high-bit-set encoding is refused as `REFUSE_NONNEGATIVE` |
| `long` | exactly 8 big-endian bytes | Nonnegative **signed** range `0..9_223_372_036_854_775_807`; a high-bit-set encoding is refused as `REFUSE_NONNEGATIVE` |
| `field(octets)` | `int(byteLength)` followed by exactly that many bytes | Length is bounded by the enclosing record cap; no truncation, padding or trailing bytes |
| `string` | `field(strict UTF-8)` | Strict UTF-8 only; reject overlong forms, surrogate code points, unpaired UTF-16 surrogates, embedded NUL where the field grammar forbids it; retain exact case and bytes |
| `bool` | one byte | Exactly `0x00` or `0x01`; any other byte is refused |
| `UUID string` | `string` | Exactly 36 bytes, canonical lower-case `8-4-4-4-12` hexadecimal with hyphens at positions 8, 13, 18 and 23; exact bytes retained |
| `digest64` | `string` | Exactly 64 lower-case hexadecimal characters; no `0x`, spaces, uppercase or truncation |
| `label` | `string` | 1..640 UTF-8 bytes; strict UTF-8; no NUL; no Unicode general-category `Cc` or `Cf` code point; exact bytes retained |
| `branchName` | `label` | Same 1..640-byte bound; ordinary branch label; exact bytes retained |

A framed record starts with `string(profileId)` then `string(domain)`. Every
record parser MUST consume exactly its declared fields and MUST refuse trailing
bytes. A field length that exceeds the remaining record, a partial integer, a
partial UTF-8 sequence, an unsupported version, a wrong profile, a wrong domain
or an unsupported discriminator is refused; it is never repaired, guessed or
normalized into an accepted record.

The `int`/`long` ranges are **not a new design choice**. The supplied declaration
says nonnegative and preserves the legacy signed 32/64-bit ranges. This version
records that fact normatively; it does not reinterpret a high-bit legacy value.

Caps:

| Item | Bound |
| --- | --- |
| Signed public document (whole envelope) | 65,536 bytes |
| Signed `bodyBytes` | 65,024 bytes, nonempty |
| V2 preparation record (full framed record) | 1..65,024 bytes when signed |
| V2 target record | 1..8,192 bytes |
| Legacy preparation record (full framed record) | 1..65,024 bytes when signed |
| Nonce | exactly 32 bytes |
| Signature | exactly 64 bytes |
| V2 role tag | 1..64 bytes, uppercase ASCII `A-Z`, `0-9`, `_` |
| Profile/domain strings | 1..128 bytes, printable ASCII without controls |

**Cap reality.** Every grammar-valid target is at most 559 bytes (the
`WINDOWS_PACKAGED_SERVICE_V1` max-field vector) and every grammar-valid
preparation is far below 65,024 bytes. The 8,192/65,024/65,536 caps are length
guards, not reachable accepted shapes. The v3 literal cap controls therefore
exercise the exact-cap predicate with padded malformed data and cap+1 with
`REFUSE_OVERSIZE`; they are not accepted-record positives. A static pass on
those controls is not proof that a native record of that size is useful or
expected.

## 3. Comparison domains are per field

There is no blanket case-fold. Each field is compared in its own documented
domain, and exact bytes are retained even when a comparison is case-insensitive.

| Field / fact | Comparison domain | Why |
| --- | --- | --- |
| Legacy Android V1 target | Exact bytes for all four fields | Supplied legacy declaration |
| Windows manifest `<Identity Name>` | Case-sensitive at manifest authoring; runtime package-string comparison is ordinal case-insensitive | Microsoft package identity overview: `Publisher` is case-sensitive; `Name`/`PublisherId`/PFN preserve case but compare case-insensitively. This profile compares runtime PFN, not the raw manifest attribute |
| Windows manifest `<Identity Publisher>` | Case-sensitive at manifest authoring | Microsoft package identity overview |
| Windows runtime `PackageFamilyName` | Ordinal ASCII case-insensitive | Documented runtime package-string rule; exact bytes retained |
| Windows runtime `PackageFullName` | Ordinal ASCII case-insensitive observation only | Same runtime rule; version/build/architecture observation, not identity |
| Windows `ApplicationUserModelId` | Exact bytes in this profile | The cited official sources do not state a case-insensitive AUMID comparison; exact is a conservative profile rule, not a claim that Windows globally case-folds AUMID |
| Windows service/account SID | Exact canonical SID strings | `ConvertSidToStringSid` canonical form; SIDs are values |
| macOS code signing identifier | Exact bytes | TN3127: signer-chosen string, typically but not necessarily the bundle identifier |
| macOS Team ID | Exact 10 uppercase alphanumeric characters | Apple Team ID |
| macOS designated-requirement SHA-256 | Exact | Hash of the exact `SecRequirementCopyData` blob |
| macOS `CFBundleIdentifier` | Case-insensitive observation only | Apple bundle IDs are case-insensitive; not the code-signing identifier and never identity-bearing here |
| iOS `CFBundleIdentifier` | Case-insensitive identity comparison | Apple bundle IDs are case-insensitive; observed running bundle identity |
| iOS App ID keychain access group | Exact signed entitlement string | App ID form `<10 alnum App ID prefix>.<bundle ID>`; not Team ID, not default/custom group, not an entitlement-list claim |
| iOS `identifierForVendor` | Observation only | Can change on reinstall/test/ad-hoc install; not stable authority |
| Legacy Android V1 | Exact four-field equality | Supplied declaration |

## 4. Legacy Android V1 profile — unchanged except the corrected signing frame

### 4.1 Identifiers and domains

- Profile identifier: `ukkera.installation/self-owned-local-p256/v1`.
- Preparation domain: `native-preparation/v1`.
- Signing-message domain: `signed-body/v1`.
- Signed-envelope domain: `signed-document/v1`.
- Role ordinals: `ROOT_ANNOUNCEMENT=1`, `ISSUER_DELEGATION=2`,
  `NATIVE_PREPARATION=3`. These ordinals are not extended, reordered or reused.
- The Android V1 target has **no** tag or version prefix. It is only valid as
  the Android target inside the legacy V1 preparation body. No other OS may be
  encoded with this layout.

### 4.2 Android V1 target

After the preparation body's earlier fields, the target is exactly:

```
string(applicationId)
int(applicationUid)
string(apkSignerSha256)
string(androidIdCommitment)
```

- `applicationId`: 1..255 characters from ASCII `A-Z a-z 0-9 . _`; no other
  restriction is added. Exact bytes retained.
- `applicationUid`: nonnegative `int`.
- `apkSignerSha256`: exactly 64 lower-case hexadecimal characters.
- `androidIdCommitment`: exactly 64 lower-case hexadecimal characters. It is a
  supplied original opaque digest in this contract, not fabricated native proof.
- Matching is exact equality of all four fields, byte for byte, with no case
  folding, trimming, normalization or fallback.

### 4.3 Legacy preparation body and framed record

The framed record is `string(profileId), string("native-preparation/v1")`
followed by this body, in this order:

1. `string(rootId)` — UUID string.
2. `string(rootDocumentDigest)` — digest64.
3. `string(issuerId)` — UUID string.
4. `string(delegationDigest)` — digest64.
5. `string(installerId)` — UUID string.
6. `long(installerRevision)`.
7. `long(delegationRevision)`.
8. Twelve coordinate UUID strings, in this exact order:
   `allocationId`, `organizationId`, `companyId`, `branchId`,
   `installationId`, `assignmentId`, `deviceId`, `storageInstanceId`,
   `storageKeyId`, `pepperKeyId`, `targetSigningKeyId`, `firstActorId`.
   All twelve MUST be distinct canonical UUID strings.
9. `long(serial)`.
10. `field(nonce)` — exactly 32 bytes.
11. Android V1 target (four fields above).
12. `string(branchName)` — bounded label, 1..640 UTF-8 bytes.
13. `int(protection)` — exactly `OS_ISOLATED=0`, `SECURE_HARDWARE=1` or
    `STRONGBOX=2`. No other value and no ordinal extension.
14. `string(preparationPurpose)` — exactly
    `PREPARE_ORIGINAL_NATIVE_KEYS_ONLY_NO_ROOM_AUTHORITY`.

No trailing bytes. The framed preparation record is nonempty and at most 65,024
bytes when used as signed `bodyBytes`. The Android native capture/protection
vocabulary and minimum API 24 are unchanged.

### 4.4 Legacy signing message and signed envelope — corrected full-framed boundary

Let `P` be the **entire** framed `native-preparation/v1` record from §4.3. `P`
includes its own `string(profileId)` and `string("native-preparation/v1")`; the
signing layer does not remove or re-add them.

Signing message:

```
string(profileId)                 # legacy v1 profile
string("signed-body/v1")
int(roleId)                       # 3 for NATIVE_PREPARATION in this slice
field(P)                          # nonempty, <= 65,024 bytes
```

Signed envelope:

```
string(profileId)                 # legacy v1 profile
string("signed-document/v1")
int(roleId)                       # 3
field(P)                          # nonempty, <= 65,024 bytes
field(signature64)                # exactly 64 bytes
```

No trailing bytes. The whole envelope is at most 65,536 bytes. Parsing this
shape never verifies a signature and never grants native or Room authority.
Synthetic signatures in the frozen vectors are fixed DATA-only bytes; they are
never claimed to be cryptographically authorized.

The canonical legacy fixture reconstructs:

| Vector | Length | SHA-256 |
| --- | ---: | --- |
| target | 168 | `9006cfba4a0087ee21354ac34513eec0e350aec10dcc945819ba7d16c3d78e39` |
| preparation body | 1,043 | `3c13fe30402701a2db6482c98f0aec17ab58c499cbb3e618229658c1b6366c36` |
| framed preparation record | 1,116 | `e97af57210dcddf2b39603e9e102d810746c018934cfa5aabd8a00b8df5b2286` |
| signing message (full record) | 1,190 | `59575f29c572e87fbf6a9d3d3b5d75c0611aaca41607fbb206ef73f1d9c8c85e` |
| signed envelope (full record) | 1,262 | `dcf2a737454e51999cd11f9c4df86fe0be2f4f13b0925236eb30b0baf7493ca1` |

The target, preparation body and framed preparation record are unchanged from
the preserved v1 fixture. The signing-message and envelope hashes are re-frozen
under the corrected full-record boundary. The legacy declaration supplies the
grammar, not these synthetic fixture hashes.

## 5. Additive V2 installed-identity profile

V2 is a new profile and does not reinterpret legacy Android. Android continues
to use the V1 profile above. V2 has no Android target kind.

### 5.1 Identifiers and domains

- Identity profile identifier: `ukkera.installation/self-owned-local-p256/v2`.
- Target domain: `native-target/v2`.
- Preparation domain: `native-preparation/v2`.
- Signing-message domain: `signed-body/v2`.
- Signed-envelope domain: `signed-document/v2`.
- Role tag: `INSTALLED_NATIVE_IDENTITY_PREPARATION_V2` (a new string namespace;
  legacy integer role ordinals are not extended or reused).

### 5.2 V2 target record

The target is a complete framed record:

```
string(profileId)                  # v2
string("native-target/v2")
int(formatVersion)                 # exactly 2
string(targetKind)
<identity-bearing fields for targetKind>
```

No trailing bytes. The record is 1..8,192 bytes. Unknown target kinds, `OTHER`,
`UNKNOWN`, `ANDROID_V1`, legacy target bytes presented as a V2 target, or a
target kind presented to the wrong platform/role factory are refused. There is no
accepting default and no fallback to another platform.

Target kinds and their identity-bearing fields, in exact order:

| `targetKind` | Identity-bearing fields | Native execution role |
| --- | --- | --- |
| `WINDOWS_PACKAGED_APP_V1` | `string(packageFamilyName)`, `string(applicationUserModelId)` | Windows packaged UI/client |
| `WINDOWS_SERVICE_V1` | `string(serviceSid)`, `string(serviceAccountSid)` | Windows separately supervised unpackaged service/Master runtime |
| `WINDOWS_PACKAGED_SERVICE_V1` | `string(packageFamilyName)`, `string(applicationUserModelId)`, `string(serviceSid)`, `string(serviceAccountSid)` | Windows separately supervised MSIX-packaged service/Master runtime |
| `MACOS_SERVICE_V1` | `string(signingIdentifier)`, `string(teamIdentifier)`, `string(designatedRequirementSha256)` | macOS supervised signed service/Master runtime |
| `MACOS_UI_V1` | `string(signingIdentifier)`, `string(teamIdentifier)`, `string(designatedRequirementSha256)` | macOS UI/client |
| `IOS_ACTIVE_APP_V1` | `string(bundleIdentifier)`, `string(appIdGroup)` | iPhone/iPad active application process, Master-while-active or Client |

`WINDOWS_PACKAGED_APP_V1` and `MACOS_UI_V1` are UI/client profiles;
`WINDOWS_SERVICE_V1`, `WINDOWS_PACKAGED_SERVICE_V1` and `MACOS_SERVICE_V1` are
service/Master-runtime profiles. A target kind cannot be used by the other role's
factory, even when the same Team ID, package publisher or device is involved.

`IOS_ACTIVE_APP_V1` is the single iOS application binary. The same target kind is
valid for the iOS Master-while-active role and the iOS Client role because the
role is an authority/session fact, not a second binary identity. It is never
accepted by Windows, macOS or Android factories, and it never grants Master
authority. Extensions, App Clips, Mac Catalyst, visionOS, watchOS and tvOS are
unsupported contexts and are refused.

There is no V2 target kind for an unpackaged Windows UI/client. That context has
no public OS-enforced installed-application identity in this contract and MUST
remain `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE` / unresolved (decision D4).

### 5.3 Identity field grammar and comparison

| Field | Grammar and bounds | Comparison | Identity-bearing? |
| --- | --- | --- | --- |
| `packageFamilyName` | `<packageName>_<publisherId>`. `packageName` 3..50 package-string chars; `publisherId` exactly 13 chars from `a-hj-km-np-tv-z0-9` (case-insensitive); total 17..64 chars. Package string = `A-Z a-z 0-9 . -`; prohibited exact values `.` `..` `con` `prn` `aux` `nul` `com1`–`com9` `lpt1`–`lpt9`; prohibited prefixes `con.` … `lpt9.` and `xn--`; prohibited substring `.xn--`; prohibited suffix `.` | Ordinal ASCII case-insensitive in the runtime API domain; exact bytes retained. Not the manifest `Name`/`Publisher` authoring domain | Yes |
| `applicationUserModelId` | `<packageFamilyName>!<relativeApplicationId>`. Relative application ID 1..64 package-string chars with the same reserved/prefix/trailing-dot rules. Total 20..129 chars. Microsoft constants: `APPLICATION_USER_MODEL_ID_MIN_LENGTH=21` and `MAX=130` include NUL; `PACKAGE_RELATIVE_APPLICATION_ID_MIN_LENGTH=2` and `MAX=65` include NUL | Exact bytes in this profile; the cited official sources do not state a case-insensitive AUMID comparison | Yes |
| `serviceSid` | `S-1-5-80-` followed by exactly five decimal subauthorities, each `0..4_294_967_295`, no leading zeros except `0`; 18..63 bytes | Exact canonical bytes | Yes |
| `serviceAccountSid` | Canonical SID string `S-1-<authority>-<subauthority>...`; authority `0..281_474_976_710_655`; 1..15 subauthorities each `0..4_294_967_295`; 7..184 bytes | Exact canonical bytes | Yes |
| `signingIdentifier` | 1..255 UTF-8 bytes; no NUL; no Unicode `Cc`/`Cf` control; no `"` and no `\` (requirement-language quoting metacharacters); signer-chosen string, not required to be a bundle identifier | Exact bytes; no case-fold and no bundle-ID grammar assumption | Yes |
| `teamIdentifier` | Exactly 10 characters `A-Z 0-9` | Exact uppercase bytes | Yes |
| `designatedRequirementSha256` | Exactly 64 lower-case hexadecimal characters, SHA-256 of the exact `SecRequirementCopyData` blob | Exact bytes | Yes |
| `bundleIdentifier` | 1..255 UTF-8 bytes; ASCII `A-Z a-z 0-9 - .`; no leading/trailing dot and no empty dot component | Case-insensitive (Apple bundle IDs are case-insensitive); exact bytes retained | Yes |
| `appIdGroup` | 12..266 bytes; exactly 10 ASCII alphanumeric App ID prefix, `.`, then a bundle-shaped suffix whose ASCII case-insensitive value equals `bundleIdentifier`; no `*`, no `group.` prefix, no whitespace/control | Exact signed-entitlement string; observed `kSecAttrAccessGroup` MUST equal it exactly | Yes |

A `packageFamilyName` or `applicationUserModelId` that the native factory cannot
positively validate is refused; it is not truncated, lower-cased into a new
identity, or replaced by a display name. The PFN comparison follows the runtime
API's documented case-insensitive domain; the manifest `Name` and `Publisher` are
case-sensitive at authoring and are not compared here. A `serviceSid` without the
service-SID prefix, a general SID used as a service SID, or an account SID used as
a service SID is refused. A macOS ad-hoc or unsigned code object has no Team ID/DR
and is refused. A macOS signing identifier that differs from `CFBundleIdentifier`
is not rejected merely for that difference; TN3127 makes them distinct concepts.

**AUMID minimum correction (F-05).** Microsoft's `Identity constants` page gives
`APPLICATION_USER_MODEL_ID_MIN_LENGTH=21` and `MAX=130`, with space for the NULL
terminator, i.e. 20..129 content characters. Component minima could produce a
19-character AUMID (17-character PFN + `!` + 1-character relative ID), but that
value is below the documented minimum and MUST be refused `REFUSE_GRAMMAR`. The
20-character minimum is an official-bound correction, not a profile-specific
conservative choice. The relative application ID is 1..64 content characters
(`PACKAGE_RELATIVE_APPLICATION_ID_MIN_LENGTH=2`, `MAX=65`, including NUL) and is a
package string: reserved names, `con.`-style prefixes, `xn--`, `.xn--` and a
trailing dot are refused. The validator applies the same rules; a 19-character
AUMID is a literal negative vector, not an untested edge.

For iOS, `bundleIdentifier` is the observed running bundle, not a sufficient
anchor by itself. `appIdGroup` is the **App ID keychain access group**, not a
custom keychain group, not an app group, not the default group merely because it
is first, and not a Team ID claim. The 10-character prefix is an App ID prefix;
Apple's TN2311 and QA1879 record that an App ID prefix is not always the Team ID.
The profile supports an explicit App ID only; wildcard App IDs (`PREFIX.*` or
`*.bundle`) are refused because they do not name one application.

### 5.4 V2 preparation body and framed record

The framed record is `string(profileId), string("native-preparation/v2")`
followed by:

1. `int(formatVersion)` — exactly 2.
2. `string(rootId)` — UUID string.
3. `string(rootDocumentDigest)` — digest64.
4. `string(issuerId)` — UUID string.
5. `string(delegationDigest)` — digest64.
6. `string(installerId)` — UUID string.
7. `long(installerRevision)`.
8. `long(delegationRevision)`.
9. The same twelve coordinate UUID strings, in the same order and distinctness
   rule as the legacy preparation.
10. `long(serial)`.
11. `field(nonce)` — exactly 32 bytes.
12. `field(targetRecordBytes)` — one complete `native-target/v2` record, parsed
    with the same profile/domain/version and no trailing bytes.
13. `string(branchName)` — bounded label, 1..640 UTF-8 bytes.
14. `string(preparationPurpose)` — exactly
    `BIND_INSTALLED_NATIVE_IDENTITY_ONLY_NO_KEY_OR_ROOM_AUTHORITY`.

No trailing bytes. The full framed preparation record is 1..65,024 bytes when
signed. V2 deliberately has **no** protection tier, key-policy field, namespace,
boot/session, employee or SDK field. Those remain E3-009/010/011/012/013 and later
native cards. A V2 body that carries a protection field, a legacy Android target
or an implicit key policy is refused as unsupported/trailing; it does not become a
V1 or a permissive V2.

### 5.5 V2 signing message and signed envelope — explicit full-framed boundary

Let `Q` be the **entire** framed `native-preparation/v2` record from §5.4. This is
an explicitly chosen additive V2 boundary. It is not inferred from an
implementation and does not reinterpret V1.

Signing message:

```
string(profileId)                  # v2
string("signed-body/v2")
string(roleTag)                    # exactly INSTALLED_NATIVE_IDENTITY_PREPARATION_V2
field(Q)                           # full framed V2 preparation record, nonempty <= 65,024
```

Signed envelope:

```
string(profileId)                  # v2
string("signed-document/v2")
string(roleTag)                    # exactly INSTALLED_NATIVE_IDENTITY_PREPARATION_V2
field(Q)                           # full framed V2 preparation record, nonempty <= 65,024
field(signature64)                 # exactly 64 bytes
```

No trailing bytes; whole envelope at most 65,536 bytes. Parsing is DATA only.
Signature verification is a separate layer and is **NOT RUN** in this design.
Synthetic signatures are fixed DATA-only bytes and are not cryptographically
authorized.

The full-record boundary is covered by positive vectors for every target kind and
by negative vectors that replace `Q` with the post-framing body; those are refused
with `REFUSE_PROFILE_UNSUPPORTED`, not accepted as the legacy or V2 shape.

### 5.6 Versioning decision record

The v2 wire profile identifier and domains are retained. Why this is honest:

- The v2 candidate was reviewed but **not accepted** as the current contract;
  this packet assumes no deployed V2 consumer.
- The canonical V2 bytes are unchanged and remain reproducible.
- The grammatical corrections remove only values that were never valid under the
  official Microsoft package-identity constants (AUMID/relative-ID bounds and
  package-string reserved names), plus `"` and `\` in the macOS signing
  identifier, which are excluded for requirement-string quoting safety. They do
  not reinterpret an accepted record.
- A distinct `v3` wire profile would imply a deployed v2 compatibility surface
  that does not exist and would add a third format without a consumer.

If the lead later requires a separate wire version for a deployed consumer, that
is a new additive profile with its own target/preparation/signing domains and
vectors; it is not this correction and must not mutate this packet. The legacy V1
format is never reinterpreted either way.

## 6. Native observation and validation

The native factory MUST observe the current OS context at the time of setup or
reopen. A caller-supplied target, preparation, envelope, Team ID, package name,
bundle ID, path or signer string is DATA. It cannot manufacture native evidence.
An incomplete or unavailable observation is unresolved; it is never a permissive
default.

### 6.1 Windows packaged UI/client — `WINDOWS_PACKAGED_APP_V1`

Positive observation:

1. `GetCurrentPackageFullName` with no buffer. `ERROR_INSUFFICIENT_BUFFER` means
   the process has package identity; `APPMODEL_ERROR_NO_PACKAGE` means it does
   not. Any other result is an error, not an unpackaged conclusion.
2. `GetCurrentPackageFamilyName` MUST return the current PFN; exact bytes are
   retained and compared under the documented runtime case-insensitive domain.
3. `GetCurrentApplicationUserModelId` MUST return the exact AUMID. A process with
   no application identity (`APPMODEL_ERROR_NO_APPLICATION`) is refused.
4. `GetCurrentPackageFullName` with a buffer returns the package full name. It
   is a version/build observation, not identity-bearing. It is retained exactly
   and may change on update or architecture change.
5. `OpenProcessToken` + `GetTokenInformation(TokenIsAppContainer)` gives a
   context observation. If true, `TokenAppContainerSid` gives an AppContainer
   SID observation. Neither is identity-bearing; an unavailable observation is
   reported as unresolved, not used to manufacture identity.

The identity tuple is exactly PFN + AUMID. The target is accepted only if the
observed PFN equals the target PFN under the documented runtime API's ordinal
ASCII case-insensitive comparison and the observed AUMID equals the target AUMID
exactly. The manifest `<Identity Name>` and `<Identity Publisher>` are
case-sensitive at authoring and are not the compared values; the runtime PFN
contains the derived `PublisherId`, not the case-sensitive `Publisher` string.
The AUMID is a distinct runtime application identifier; this profile does not
infer the PFN case rule for it. A missing, malformed or mismatched PFN/AUMID is
refused. There is no fallback to executable path, file version, display name,
Authenticode file signature, user SID, package full name alone or another
package.

**Windows package trust (F-11).** Package identity is an OS-enforced namespace,
but the OS install policy is the trust anchor. Microsoft documents that an MSIX
package must be signed and trusted on the device; the certificate must chain to a
trusted root, self-signed development certificates can be trusted for
development/sideload, and sideload/developer mode permits certificates the
administrator trusts. The profile therefore freezes:

- `WINDOWS_TRUST_POLICY = OS_INSTALL_SIGNATURE_AND_TRUSTED_ROOT`;
- a package signed by a locally trusted self-signed certificate can install and
  is inside the local deployment's OS install trust boundary by definition;
- the runtime observes only PFN/AUMID, never a "Store-signed" or CA-issuance bit;
- a stricter deployment policy (for example Store-only or a pinned publisher
  certificate/thumbprint) is a deployment decision outside this runtime
  identity contract. It must not be claimed as native identity evidence.

This is the Windows analogue of the macOS signing question, but Windows enforces
the signature/publisher at install time, whereas macOS `SecCodeCheckValidity`
with a `NULL` requirement does not establish a trust anchor. The two are not
equated.

### 6.2 Windows service — `WINDOWS_SERVICE_V1` / `WINDOWS_PACKAGED_SERVICE_V1`

Positive observation:

1. `OpenProcessToken(GetCurrentProcess(), TOKEN_QUERY)`.
2. `GetTokenInformation(TokenUser)` gives the service account SID.
3. `GetTokenInformation(TokenGroups)` is scanned for service SIDs with prefix
   `S-1-5-80-` and exactly five subauthorities. Exactly one such SID MUST be
   present. Zero means the service SID type is absent/unsupported; more than one
   means the process hosts multiple services and cannot identify the current
   service. Both are refused. The account SID alone is never accepted.
4. `TokenIsAppContainer` / `TokenAppContainerSid` are context observations, not
   identity-bearing.
5. If the process has package identity (`GetCurrentPackageFullName`,
   `GetCurrentPackageFamilyName`, `GetCurrentApplicationUserModelId`), the
   packaged-service kind is required and PFN + AUMID join the service SID and
   account SID as identity-bearing fields. If it has no package identity, the
   unpackaged service kind is required. A packaged service that cannot expose a
   service SID remains unresolved; it must not fall back to package identity
   alone or to an unpackaged-service profile.

The identity tuple is exactly service SID + service account SID for the
unpackaged service, and PFN + AUMID + service SID + account SID for the packaged
service. Service name, executable path, display name, signer string, service
account name and SCM label are not identity-bearing. A service must be installed
with a per-service SID (`SERVICE_SID_TYPE_UNRESTRICTED` or
`SERVICE_SID_TYPE_RESTRICTED`); `SERVICE_SID_TYPE_NONE` is refused, not silently
upgraded or replaced by the account SID.

**Process token versus thread impersonation (F-07/F-11).** `OpenProcessToken`
opens the token associated with the process; `GetCurrentProcess()` is the
process pseudo-handle. `ImpersonateLoggedOnUser` changes the calling thread's
security context until thread exit or `RevertToSelf`; it does not change the
process token. The service identity MUST be computed from the process token, not
`OpenThreadToken`, a thread impersonation token, a client request token or a
current-user display name. A service that impersonates a client for one request
still has the same service SID/account SID and the same identity. If the
implementation observes a thread token, the identity is outside this contract
and MUST fail closed. This distinction is a native observation obligation, not a
wire field.

### 6.3 macOS service and UI — `MACOS_SERVICE_V1` / `MACOS_UI_V1`

Positive observation in the actual signed packaged-launcher process:

1. `SecCodeCopySelf(kSecCSDefaultFlags, &self)` returns the code object for the
   code making the call. For a process this is the process's main executable.
2. Construct the explicit requirement from the target:
   `identifier "<signingIdentifier>" and anchor apple generic and certificate
   leaf[subject.OU] = "<teamIdentifier>"`. Compile it with
   `SecRequirementCreateWithString`; call
   `SecCodeCheckValidity(self, kSecCSDefaultFlags, requirement)` and require
   `errSecSuccess`. This is the trust decision. `SecCodeCheckValidity` with a
   `NULL` requirement validates the signature but imposes no anchor and MUST NOT
   be described as signer validation.
   The signing identifier is inserted into the quoted requirement string. The
   profile therefore rejects `"` and `\` in `signingIdentifier` as
   `REFUSE_GRAMMAR`; a native factory MUST also verify that the compiled
   requirement's identifier and Team ID are exactly the target values, so a
   malformed or ambiguous requirement string cannot silently weaken the anchor.
3. `SecCodeCopySigningInformation(self, kSecCSSigningInformation, &info)` MUST
   return `kSecCodeInfoIdentifier` and `kSecCodeInfoTeamIdentifier`. Ad-hoc,
   unsigned or missing-Team-ID code is refused. `kSecCodeInfoUnique` (CDHash) and
   `kSecCodeInfoFlags` are version/build observations, not identity-bearing.
4. `SecCodeCopyStaticCode` + `SecCodeCopyDesignatedRequirement` +
   `SecRequirementCopyData` give the exact designated-requirement blob; its
   SHA-256 is the update-stable `designatedRequirementSha256`. Failure to obtain
   it is refused/unresolved. `SecCodeCopyDesignatedRequirement` does not validate
   the signature; the explicit requirement in step 2 is the trust check.
5. `CFBundleIdentifier` is an observation only. It is case-insensitive per
   Apple's bundle-ID contract, but it is **not** the code-signing identifier and
   MUST NOT be equated with it. TN3127 states that the code-signing identifier is
   a signer-chosen string, typically the bundle identifier but not necessarily.
   A signing identifier that differs from `CFBundleIdentifier` is not rejected
   merely for that difference. The bundle identifier cannot accept or reject the
   identity target and is never identity-bearing here.

The identity tuple is exactly signing identifier + Team ID + DR SHA-256, accepted
only under the explicit Apple anchor. The service kind is accepted only by the
supervised service/runtime factory; the UI kind only by the UI/client factory. A
service target cannot be used by the UI and vice versa, even with the same Team
ID or signing identifier. `SecTask` and entitlements are macOS-public but are not
part of this identity tuple; Keychain access-group context is E3-009/010, not
E3-008.

**Trusted anchor and self-signed negative (F-01).** Apple's TN2206 states that
trust is determined by policy, that signature validity is distinct from a
trusted-anchor check, and that self-signed identities and homemade CAs work by
default for signature validity. This profile's policy is
`MACOS_TRUST_POLICY = APPLE_GENERIC_ANCHOR`: the code must chain to an Apple root
(`anchor apple generic`) and satisfy the explicit identifier/Team-ID requirement.
A self-signed or homemade-CA code object that copies the identifier, Team ID and
DR is `REFUSE_SIGNER_TRUST` even if its signature is internally valid. A
deployment that uses a non-Apple trust anchor is a different policy and is not
accepted by this profile; it must not be silently treated as this profile. The
same applies to `anchor trusted`: it is a system-trust policy, not the Apple
anchor frozen here. If the deployment genuinely needs a self-signed macOS
deployment, that is a separate owner/deployment decision and a separate profile
variant, not a permissive fallback.

`anchor apple generic` means "signed with a code signing identity issued by
Apple"; it admits Apple Development and Apple distribution identities, not only
Developer ID. The identifier/Team-ID/DR checks still apply. Distribution channel,
notarization and Gatekeeper policy are separate deployment facts and are not
claimed by this identity profile. This is deliberately broader than a
Developer-ID-only requirement but still excludes self-signed/homemade CAs; a
deployment that requires Developer ID only can add that as a stricter deployment
policy without changing the identity tuple.

**Packaged launcher/process identity (F-03).** `SecCodeCopySelf` returns the code
object for the code making the call, which for a process is the process main
executable. The identity observation MUST occur in the signed packaged POS
launcher process, where the main executable is the POS native launcher inside the
signed `.app` bundle. A generic/shared JVM (`java`, `javaw`), a child JVM, a
script interpreter or any other runtime process as the main executable is **not**
the POS app identity and is `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`. A signed
launcher that loads the JVM in-process is acceptable; a `java -jar` launch or a
spawned child JVM is not. Executable path is an observation used to prove the
launcher context, never identity. E3-021 owns the native proof of both the
positive launcher and the generic-JVM/child-JVM negatives.

### 6.4 iOS active application — `IOS_ACTIVE_APP_V1`

**Status:** bounded active-app profile, conditional on policy decision P1 in
`P1-DECISION-RECORD.md`. While P1 is pending, the factory MUST refuse
identity-bearing acceptance with `REFUSE_POLICY_PENDING`; there is no weaker
fallback. The profile defines what would be accepted if P1 is YES, but the design
does not choose P1. The profile is usable for iPhone and iPad while the full
application process is active.

#### 6.4.1 Actual required property

The original requirements require a genuine native device/application identity
that (a) admits the installed application within a qualified local threat model,
(b) separates that identity from employee authentication and Master authority,
and (c) protects installation keys/records from a foreign application context.
They do not by themselves require an exclusive runtime signer-introspection API.
Apple provides no iOS `SecCode`/`SecTask` signer-introspection surface; those APIs
are documented for macOS and Mac Catalyst, not iOS/iPadOS. The design therefore
uses an OS-enforced code-signing entitlement fact (the App ID keychain access
group) plus a pre-existing marker item and a separately proved key-custody fact.

#### 6.4.2 Identity-bearing fields

The target is exactly:

```
string(bundleIdentifier)   # observed running bundle; case-insensitive comparison
string(appIdGroup)         # exact App ID keychain access group; 10-char App ID prefix + "." + bundle
```

`bundleIdentifier` is observed with `Bundle.main.bundleIdentifier` in the active
full app. Missing or unreadable bundle identity is
`REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; a value that differs from the target
only in case is accepted (Apple bundle IDs are case-insensitive); any other
difference is `REFUSE_IDENTITY_MISMATCH`.

`appIdGroup` is a deployment selector and the exact value of the item's observed
`kSecAttrAccessGroup` attribute. It is the app's `application-identifier`
keychain access group, formed as a 10-character App ID prefix, a period, and the
bundle ID. It is not a custom keychain group, an app group (`group.*`), a
default-group assumption, a wildcard App ID, or a Team ID claim. The App ID
prefix is not necessarily the Team ID (TN2311/QA1879); the design never claims to
observe a Team ID or an entitlement list on iOS.

#### 6.4.3 Keychain marker and read-only capture

A durable, non-secret **identity marker** is created once by a separately
authorized installation identity card (E3-028) using `SecItemAdd` with an explicit
`kSecAttrAccessGroup` equal to the target `appIdGroup`:

- class: `kSecClassGenericPassword`;
- service: `ukkera.installation.identity.v1`;
- account: `ios-app-marker-v1`;
- value: `UKKERA_IOS_APP_ID_GROUP_MARKER_V1` (public and non-secret);
- accessibility: `kSecAttrAccessibleWhenUnlockedThisDeviceOnly`;
- synchronizable: false.

The marker is not a probe, key, credential, grant or authority. It is a durable
installation artifact whose only purpose is to make a later read-only
authorization observation possible. A transient probe that is created and deleted
to test entitlement is prohibited.

Creation results:

| `SecItemAdd` result | Outcome |
| --- | --- |
| success | marker established; later capture may read it |
| `errSecDuplicateItem` | read the existing marker; do not replace it or change its group |
| `errSecMissingEntitlement` | `REFUSE_KEYCHAIN_SCOPE`; the signed app does not belong to the declared group |
| any other failure | `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`; no marker claim |

Capture on setup/reopen is read-only:

1. Only the active full app on iPhone/iPad is supported. Extensions, App Clips,
   Mac Catalyst, visionOS, watchOS, tvOS, a Mac-hosted "Designed for iPad" app,
   background/suspended/terminated processes and ordinary clients using another
   platform are `REFUSE_UNSUPPORTED_CONTEXT` or
   `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`. A Mac-hosted iOS app is not an
   iPhone/iPad device qualification and is refused unless a later card
   separately qualifies that deployment.
2. `Bundle.main.bundleIdentifier` MUST be present and equal the target
   case-insensitively.
3. `SecItemCopyMatching` MUST use the explicit target `kSecClass`
   `kSecClassGenericPassword`, `kSecAttrAccessGroup`, service
   `ukkera.installation.identity.v1`, account `ios-app-marker-v1`,
   `kSecReturnAttributes=true`, `kSecReturnData=true` and
   `kSecMatchLimitOne`. It MUST NOT omit the group; an omitted group searches
   all allowed groups and is ambiguous. It MUST NOT create or modify an item.
4. On success, the returned `kSecAttrAccessGroup` MUST equal the target
   `appIdGroup` exactly and the returned data MUST equal the fixed non-secret
   marker value `UKKERA_IOS_APP_ID_GROUP_MARKER_V1` exactly. A group or value
   mismatch is `REFUSE_KEYCHAIN_SCOPE`.
5. `errSecItemNotFound` is ambiguous: the item may be absent, the declared group
   may not be authorized, or the OS may report no match. It is
   `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; it is **not** proof of
   non-membership. Do not infer `NOT_AUTHORIZED` from a read.
6. `errSecMissingEntitlement` on a read is
   `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`; fail closed. Apple documents
   `errSecMissingEntitlement` for `SecItemAdd` with an unauthorized group, and
   documents that a query for an unauthorized group matches no items (typically
   `errSecItemNotFound`). A read-time `errSecMissingEntitlement` variant is not
   used as a positive or negative identity oracle.
7. Any other error is `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED` or
   `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; never a permissive default.

#### 6.4.4 Separate key-custody proof

The identity target alone does not prove key custody. Before a device is admitted
as an installed native identity, the separate E3-009/010 key card MUST establish
a non-exportable installation key in the same `appIdGroup` (Secure Enclave P-256
or the qualified iOS key facility) and prove possession by a locally generated,
domain-separated challenge signature verified against the stored public key. If
the marker is present but the key proof is absent, unavailable or fails, the
result is `REFUSE_UNRESOLVED`; no key, identity adoption or Master authority is
manufactured. The identity contract does not freeze key accessibility, key
policy, key rotation, namespace or recovery; those remain dependent cards.
Marker presence and key-proof presence are separate observations: a restored
marker does not imply a restored key, and a missing key is not proof that the
marker was not restored.

#### 6.4.5 Non-identity observations

`identifierForVendor`, device class (`IPHONE`/`IPAD` only), app version/build, OS
version, active/foreground state, marker presence and key-proof status are
observations only. `identifierForVendor` can change on reinstall or vendor-app
removal; it is never stable identity. Device class does not change the target
identity; the preparation coordinates carry the installation/device binding.
No observation is signed into the target.

#### 6.4.6 Rejected substitutes

- `SecCodeCopySelf`, `SecCodeCheckValidity`, `SecCodeCopySigningInformation`,
  `SecTaskCreateFromSelf` and `SecTaskCopyValueForEntitlement` are not iOS APIs.
  Mac Catalyst availability does not make them iOS APIs. A supplied macOS-style
  signature, Team ID, DR or CDHash is DATA and is refused as iOS evidence.
- Bundle identifier alone, App Store receipt, `identifierForVendor`, device
  model, app display name, provisioning-profile file, `codesign` output captured
  at build time, a configured Team ID string, an access-group string alone, a
  default-group assumption, an entitlement list read from a build artifact, or a
  key-policy label are not sufficient native evidence.
- App Attest is not a mandatory dependency; see `IOS-ADJUDICATION.md`.
- There is no `OTHER`, `UNKNOWN`, `ANDROID_V1`, macOS, Windows, extension, App
  Clip or v1 `IOS_APP_CONTEXT_V1` fallback. A v1 context record presented as an
  identity target is `REFUSE_NON_EXCLUSIVE_CONTEXT`.

#### 6.4.7 Threat model and the actual P1 residual (F-02)

Apple documents that an app's App ID is formed from its App ID prefix and bundle
ID, is stored in a code-signing-protected entitlement, and is the app's default
keychain access group. An app is always in its own App ID group. Another app
signed by the same Apple Developer team can be added to that group through the
`keychain-access-groups` entitlement, but such an app normally has a **different
bundle ID**. This profile requires `Bundle.main.bundleIdentifier` to match the
target, so a same-team different-bundle app explicitly granted the group is
**refused by the bundle comparison** (`REFUSE_IDENTITY_MISMATCH`). It is not the
P1 residual.

The actual accepted same-team residual is a build with the **same bundle ID**:
it automatically has the same App ID group (no explicit keychain-group grant is
needed), passes the bundle comparison, can read the marker and can use the
group-scoped key. On iOS this is an update/replacement of the same installed app,
not a coexisting second app. That is policy decision **P1**, and P1 is pending.
If P1 is accepted, the profile is a bounded truthful iOS identity profile with a
separate key-custody proof. If P1 is rejected, no public iOS API can prove the
required exclusivity; the exact blocker and deployment implications are in
`P1-DECISION-RECORD.md`, and iOS identity remains unresolved rather than silently
weaker. The profile does not claim global exclusivity or an exclusive signer
identity.

### 6.5 Native-card observation obligations

This contract freezes the public identity/proof obligations; it does not
implement them. The actual native observations are separately owned and remain
**NOT RUN**:

| Native card | Required observation | Not proven by this contract |
| --- | --- | --- |
| E3-014 (Windows) | Package identity, PFN, AUMID, service SID, account SID, AppContainer context; packaged vs unpackaged service context; process token vs thread impersonation; install trust policy | Installed packaging, service supervision, token contents, actual PFN/AUMID/SIDs, certificate trust |
| E3-021 (macOS) | `SecCodeCopySelf`, explicit anchor requirement + `SecCodeCheckValidity`, signing information, designated requirement, CDHash/flags observations; signed packaged launcher; generic/child JVM negative | Installed signed code validity, anchor trust, Team ID/DR presence, actual service account/launch context, launcher packaging |
| E3-028 (iOS) | Active full-app bundle ID, App ID keychain group marker creation/read, exact `agrp`/value, device class/IDFV/version/build observations; same-device restore vs other-device migration; no extension/App Clip/Catalyst | Entitlement enforcement, Keychain behavior, active-app lifecycle, marker durability, same-device restore |
| E3-009/010 (all platforms) | Key custody/protection and iOS installation key possession proof in the same iOS app ID group | Actual key tier, nonexportability, availability, recovery |

A target/preparation/envelope or a synthetic observation fixture is not evidence
that any of these native observations has been implemented or passed.

### 6.6 Android V1

The Android native factory continues to observe the actual Android application
context for the legacy V1 target. It MUST use the exact V1 four-field equality
and the unchanged Android capture/protection vocabulary. It MUST NOT be satisfied
by a Windows/macOS/iOS descriptor, a guessed UID, a guessed signature, a guessed
commitment or a V2 target. API 24 remains the minimum; no new native capture
requirement is added here.

## 7. Identity versus other facts

The following are separate and are not proven by a matching installed-identity
target:

- Key custody, key protection, key availability, nonexportability, StrongBox or
  any Windows/macOS/iOS key tier (E3-009/010 and later native cards). The iOS
  key-custody proof in §6.4.4 is an explicit dependency, not part of the target.
- Opened storage object, namespace, file identity, relocation, alias and
  exclusive-writer state (E3-011 and later storage cards).
- OS boot, user session, process lifetime, wall-clock and reboot recovery
  (E3-012 and later lifecycle cards).
- Branch/company/device assignment, Master appointment, authority epoch,
  handover, retirement and recovery state.
- Employee authentication, session, role, permission, policy activation and
  action approval.
- SDK transport identity, AppId, PeerId, fingerprint, QR, pairing and
  authenticated callback identity (the SDK association contract and its freeze).

A matching target never grants any of these. Current Master-authoritative checks
remain required at every protected operation, including offline and same-device
paths. No local identity observation may depend on an external attestation
server or WAN.

## 8. Restart, update, reinstall, restore and principal transitions

An **identity-preserving** transition keeps the exact identity tuple of the
target kind. A **version/build observation** may change without changing
identity. An **identity-changing** transition changes an identity-bearing field
or the target kind; the old target is refused and a new authorized preparation
is required. The old keys, original history, committed results, actors,
operation IDs and pending/unresolved evidence are preserved in every case; no
transition silently replaces keys, resets a branch or rewrites historical
attribution.

| Transition | Identity effect | Required behavior |
| --- | --- | --- |
| Ordinary process restart | Same tuple | Reuse the same target; revalidate current OS facts; no new preparation, key or grant |
| Windows package update or architecture change | PFN/AUMID same; package full name/version observation changes | Identity-preserving; update observation; no new identity |
| Windows package reinstall | PFN/AUMID same; data may be removed | Identity-preserving only while original keys/history/pending evidence remain usable; otherwise explicit recovery/unresolved, never a silent new identity |
| Windows package name/publisher change (PFN) or AUMID change | Tuple changes | Identity-changing install/principal transition; refuse old target; new authorized preparation; preserve old evidence |
| Windows service account change | `serviceAccountSid` changes | Identity-changing principal transition; refuse; new preparation |
| Windows service SID change (rename/reinstall) | `serviceSid` changes | Identity-changing install transition; refuse; new preparation |
| Windows packaged ↔ unpackaged service | Target kind changes | Identity-changing context transition; refuse old target; new preparation |
| Windows same-PFN/AUMID update signed by a locally trusted certificate | No runtime identity field changes | Identity-preserving for runtime identity; the OS install trust boundary is a deployment fact, not a runtime identity transition |
| macOS approved update | Signing identifier/Team ID/DR/anchor same; CDHash changes | Identity-preserving; update CDHash observation |
| macOS certificate renewal that changes the DR | `designatedRequirementSha256` changes | Identity-changing signer transition; refuse old target; new authorized preparation; preserve evidence |
| macOS signing identifier, Team ID or anchor change | Tuple/trust changes | Identity-changing principal transition; refuse; new authorized preparation. A self-signed copied-field object is `REFUSE_SIGNER_TRUST` |
| macOS service ↔ UI role | Target kind changes | Identity-changing role/context transition; refuse; new preparation |
| macOS generic/shared JVM, child JVM or script interpreter as process main executable | Not the app identity | `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`; no adoption or fallback to the launcher identity |
| iOS ordinary restart or approved update | Bundle ID/app ID group same; marker/key proof revalidated | Identity-preserving; version/build/IDFV observations may change; no new preparation, key or grant |
| iOS reinstall with the same app ID group | App identity tuple unchanged; installation state is not assumed | The contract does not assume keychain marker/key persistence across reinstall. If the marker or key proof is absent, `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`/`REFUSE_UNRESOLVED` with recovery; no silent new identity, no replacement key |
| iOS App ID prefix change, app transfer, or app ID group change | `appIdGroup` changes; old keychain items may be inaccessible | Identity-changing principal/deployment transition; refuse old target; new authorized preparation; preserve old keys/history/pending evidence where accessible; do not equate the prefix with Team ID |
| iOS **same-device** restore | `ThisDeviceOnly` marker can be restored; key proof is separate | Revalidate the marker, key proof and the same installation/device coordinates. If both are present, identity may be preserved (subject to P1; current result `REFUSE_POLICY_PENDING`). If key proof is absent, `REFUSE_UNRESOLVED`; do not assume a new identity and do not replace the key |
| iOS **other-device** migration | `ThisDeviceOnly` marker is not migrated | Not identity-preserving; `REFUSE_UNRESOLVED`/recovery; a new authorized preparation is required for the new installation; no private key cloning |
| iOS same-team same-bundle-ID update/replacement | App identity tuple same; actual P1 residual | The build automatically has the same app ID group and passes the bundle comparison; current result is `REFUSE_POLICY_PENDING`. P1 decides the trust boundary; no acceptance is claimed while pending |
| iOS same-team different-bundle app explicitly granted the App ID group | Bundle mismatch | `REFUSE_IDENTITY_MISMATCH`; it is not P1 and is not accepted |
| iOS IDFV/version/build change on the same installation | Observations only | Identity preserved; no new target |
| iOS iPhone↔iPad or other device change | The app identity target may be the same, but the installation/device binding is separate | Revalidate the preparation coordinates and device/installation state; do not adopt another device's installation; unresolved/recovery if not authorized |
| iOS custom keychain group or default-group change | Does not change the App ID group or bundle ID | Not identity-bearing; no identity change; custom/default groups are never used for this identity |
| iOS extension/App Clip/Mac Catalyst/other idiom | Unsupported context | `REFUSE_UNSUPPORTED_CONTEXT`/`REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; no fallback |
| v1 `IOS_APP_CONTEXT_V1` presented as identity | Not an identity target | `REFUSE_NON_EXCLUSIVE_CONTEXT`; never grants identity or authority |
| Android V1 anything | V1 exact | Unchanged V1 bytes/matcher/signing boundary; no V2 reinterpretation |

"Approved update" means an update authorized by the existing update/authority
process; this contract does not define that authorization. It only decides
whether the native identity tuple changed. A version/build observation is not a
license to accept a changed identity tuple.

All iOS "identity-preserving" rows describe the tuple. While P1 is pending,
iOS identity-bearing acceptance still returns `REFUSE_POLICY_PENDING`; the
profile does not claim a current iOS acceptance merely because the tuple did not
change.

## 9. Refusal codes and side effects

Parsing and native observation return stable refusal categories:

`REFUSE_PROFILE_UNSUPPORTED`, `REFUSE_DOMAIN`, `REFUSE_VERSION`,
`REFUSE_TARGET_KIND`, `REFUSE_ROLE`, `REFUSE_ROLE_MISMATCH`,
`REFUSE_GRAMMAR`, `REFUSE_ENCODING`, `REFUSE_TRAILING`, `REFUSE_TRUNCATED`,
`REFUSE_OVERSIZE`, `REFUSE_BODY_EMPTY`, `REFUSE_NONNEGATIVE`,
`REFUSE_DUPLICATE_COORDINATE`, `REFUSE_IDENTITY_MISMATCH`,
`REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`, `REFUSE_UNRESOLVED`,
`REFUSE_KEYCHAIN_SCOPE`, `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`,
`REFUSE_NON_EXCLUSIVE_CONTEXT`, `REFUSE_UNSUPPORTED_CONTEXT`,
`REFUSE_PLATFORM_MISMATCH`, `REFUSE_SIGNATURE_SHAPE`,
`REFUSE_SIGNER_TRUST`, `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`,
`REFUSE_POLICY_PENDING`.

Every refusal preserves the original state:

- **0** new authoritative roots, Master appointments, epochs or branches.
- **0** replacement original native keys, adopted foreign identities or new
  grants.
- **0** new business effects, replayed outboxes, rewritten actors or erased
  committed results.
- Original keys, history, operation IDs, pending/unresolved evidence and
  authority state remain intact; an explicit refusal/recovery record may be
  added.

A syntactically valid but unsupported new variant must be rejected honestly by
every consumer. It must not be parsed as an older variant, upgraded, downgraded,
normalized, or used to manufacture native/Room/employee authority.

## 10. Consumer obligations and cross-version boundaries (F-06)

- Every V2 consumer MUST validate profile, domain, version, target kind, role and
  exact field grammar before using any field.
- Every V1 consumer MUST preserve the legacy four-field equality, the legacy
  role/protection ordinals and the corrected full-framed signing boundary. A V1
  consumer MUST NOT accept a V2 target, and a V2 consumer MUST NOT accept a V1
  Android target as a native profile.
- The cross-version result depends on the **consumer layer**, not on a single
  "V2 to Android V1" label:
  1. The legacy Android V1 **target matcher** consumes an unframed four-field
     target. V2 target bytes begin with `string(profileId)` whose first string
     is the V2 profile containing `/`; the legacy applicationId alphabet is
     `A-Z a-z 0-9 . _`, so the field-level grammar refuses `REFUSE_GRAMMAR`.
  2. The legacy Android V1 **preparation parser** consumes a framed record and
     sees the V2 profile first; it refuses `REFUSE_PROFILE_UNSUPPORTED`.
  3. The V2 **target** parser on V1 target bytes sees the legacy applicationId
     as a profile that is not `.../v2`; it refuses
     `REFUSE_PROFILE_UNSUPPORTED`.
  4. The V2 **preparation** parser on V1 target bytes or V1 preparation bytes
     refuses `REFUSE_PROFILE_UNSUPPORTED` by profile mismatch.
  5. A V2 target presented to the V2 preparation parser (or a V2 preparation
     presented to the V2 target parser) matches profile but not domain; it
     refuses `REFUSE_DOMAIN`.
  6. A V1 or V2 preparation presented to the legacy target matcher is also
     `REFUSE_GRAMMAR` because the framed profile is not a legacy applicationId;
     a V1 target presented to the legacy preparation parser is
     `REFUSE_PROFILE_UNSUPPORTED`. A V2 preparation to the legacy preparation
     parser is `REFUSE_PROFILE_UNSUPPORTED`; a V2 target to the legacy
     preparation parser is also `REFUSE_PROFILE_UNSUPPORTED`.
  There is no accepting default and no factory-level shortcut that would return
  a different code before parsing. The literal `v2.mutations.cross_version` and
  `legacy.mutations.cross_version` vectors freeze these outcomes.
- A platform factory MUST accept only its own target kinds and role. A Windows
  service factory does not accept a UI target; a macOS UI factory does not accept
  a service target; Windows/macOS factories do not accept an iOS target; Android
  V1 is Android-only.
- The iOS factory accepts `IOS_ACTIVE_APP_V1` for the active full app only and
  only after the §6.4 marker and separate key-proof obligations. It is valid for
  the iOS Master-while-active and Client authority roles; it grants neither.
  While P1 is pending it returns `REFUSE_POLICY_PENDING` for identity-bearing
  acceptance. It MUST NOT accept `IOS_APP_CONTEXT_V1`, an extension, an App Clip,
  a Mac Catalyst process or a macOS target.
- An iOS identity consumer MUST NOT interpret a Keychain read miss as
  non-membership, a default group, a Team ID, an App ID prefix proof, an
  entitlement list, or exclusive installed-app identity. It must fail closed on
  unknown or unsupported behavior.
- A decoded target/preparation/envelope is DATA. It cannot grant native context,
  signer trust, Room authority, employee identity, device admission or SDK peer
  identity.
- Existing Android display and existing legacy target/preparation bytes remain
  truthful and unchanged. The corrected legacy signing/envelope vectors are the
  protocol; the v1 proposal's narrower boundary is historical, not a compatible
  variant.
- A necessary contract correction requires a new version and retained old
  vectors; it must not silently change this frozen version.

## 11. Platform and role preservation

| Platform | Profile(s) | Required roles preserved | Separate native observation |
| --- | --- | --- | --- |
| Windows | `WINDOWS_PACKAGED_APP_V1`, `WINDOWS_SERVICE_V1`, `WINDOWS_PACKAGED_SERVICE_V1` | UI/client; separately supervised service/Master runtime | Package identity, PFN/AUMID, service SID, account SID, AppContainer context, process vs thread token, OS install trust |
| macOS | `MACOS_SERVICE_V1`, `MACOS_UI_V1` | Supervised service/Master runtime; UI/client | Code signature, explicit Apple anchor, Team ID, designated requirement, CDHash observation, packaged launcher process |
| Android | Legacy `ukkera.installation/self-owned-local-p256/v1` | Master and Client, API 24+ | Exact legacy four-field target and corrected full-framed signing boundary; no V2 reinterpretation |
| iPhone | `IOS_ACTIVE_APP_V1` | Master while active; Client | Bundle ID + app ID keychain group marker; separate key proof; IDFV/device class/version/build; same-device restore vs migration; P1 pending |
| iPad | `IOS_ACTIVE_APP_V1` | Master while active; Client | Same identity profile; device class observation only; P1 pending |

This design freezes identity profiles, not the 25 ordered Master/Client pair runs.
No platform or role is dropped. A profile that cannot positively observe its
identity-bearing facts refuses or remains explicitly unresolved; it does not
fall back to another platform, an `OTHER`/`UNKNOWN` default, a guessed Android
UID/signature/commitment, a path or a display label.

## 12. Correction record (F-01 through F-13) and preserved unresolved facts

This v3 design corrects the independent v2 contract review findings:

- **F-01 corrected:** macOS requires the explicit
  `identifier … and anchor apple generic and certificate leaf[subject.OU] = …`
  requirement with `SecCodeCheckValidity`, not a `NULL` requirement. A
  self-signed/homemade-CA code object with copied identifier/Team ID/DR is
  `REFUSE_SIGNER_TRUST`; E3-008-029 freezes the negative.
- **F-02 corrected:** P1 is re-scoped to a same-team **same-bundle-ID**
  update/replacement. A same-team different-bundle app explicitly granted the
  App ID group is refused by the bundle comparison and is not P1. P1 remains
  `PENDING_LEAD_OWNER_CONFIRMATION`; no policy is chosen.
- **F-03 corrected:** macOS identity is observed in the signed packaged
  launcher process; a generic/shared JVM, child JVM or script interpreter is
  `REFUSE_PROCESS_IDENTITY_UNSUPPORTED`. E3-021 owns the native positives and
  negatives; E3-008-030 freezes the observation case.
- **F-04 corrected:** Same-device restore is split from other-device migration.
  A `ThisDeviceOnly` marker can be restored to the same device; the separate key
  proof may be absent; both facts are revalidated. Migration to another device
  is unresolved/recovery with a new authorized preparation and no key cloning.
- **F-05 corrected:** AUMID minimum is 20 content characters (official constant
  21 including NUL), maximum 129 (constant 130 including NUL). Reserved package
  strings and relative-ID reserved names/trailing dots/`xn--` are enforced with
  literal boundary negatives; a 19-character AUMID is refused.
- **F-06 corrected:** Cross-version presentation is defined per consumer layer:
  the legacy target matcher returns `REFUSE_GRAMMAR` for V2 target bytes, while
  the legacy preparation parser returns `REFUSE_PROFILE_UNSUPPORTED`; V2
  target/preparation domain mismatches return `REFUSE_DOMAIN`. Literal
  cross-version vectors exist and the ambiguous factory-level expectation is
  removed.
- **F-07 corrected:** `v2.preparations` is bound to case 020; factory and
  cross-version mutations are included in the preservation sweep; literal
  field-min/max and exact-cap controls exist; wildcard App ID, Windows
  impersonation, same-device restore, self-signed macOS and AUMID minimum/
  reserved-name negatives are covered.
- **F-08 corrected:** `manifest.sha256` records the manifest hash outside the
  manifest; the manifest records all nine v2 predecessor hashes, including the
  v2 manifest hash, outside its own recursion.
- **F-09 corrected:** The fixture role text now states that iOS uses one active
  app binary for both roles; Windows/macOS/Android UI identity is distinct from
  the service identity.
- **F-10 corrected:** The transition fixture contains the full contract table
  (including iPhone↔iPad, custom/default group, extension/App Clip/Catalyst,
  v1 context, Android and the new restore/P1 rows); `CONTRACT.md §8` governs.
- **F-11 corrected:** Windows package trust is explicitly the OS install
  signature/trusted-root policy; a locally trusted self-signed package is inside
  that boundary by definition; the runtime does not claim Store/CA issuance.
  Process-token versus thread-impersonation semantics are explicit.
- **F-12 corrected:** The legacy hashes are described as reconstructed from the
  supplied declaration and matching the preserved v1 target/body/record fixture;
  the signing/envelope hashes are re-frozen under the corrected full-record
  boundary, not declared by the grammar.
- **F-13 corrected:** The validator checks data/index/reference/hash semantics,
  not case prose. The cases are contract prose checked by review; the static
  validator's limits are stated in `STATIC-CHECKS.md` and this document.

The original unresolved exact facts U1–U6 remain unresolved and are not silently
converted into exact profiles:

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

P1 is the only new owner policy decision. It is scoped to same-team
same-bundle-ID iOS updates/replacements. It does not decide Windows package
trust, the macOS Apple anchor, App Attest, key custody, device admission,
employee authentication, Master authority or SDK peer identity. See
`P1-DECISION-RECORD.md`.

## 13. Acceptance and static-check limits

The static validator reconstructs the literal legacy/V2 bytes and cap controls,
checks every mutation's expected code, checks IDs/references/counts and verifies
the manifest and `manifest.sha256`. It is substantive for DATA, but it does not
prove:

- case prose correctness or semantic agreement between prose and vectors;
- any native observation, service token content, code-signing anchor, Keychain
  entitlement, Secure Enclave custody or installed packaging;
- any signature verification or signer authorization;
- any OS lifecycle, restore/migration, device/peripheral or owner acceptance;
- the P1 decision.

A static pass is not contract acceptance, native evidence, security acceptance or
product readiness. The independent review of the contract and the native/
non-device test campaign remain separate. Native observation cards and key cards
remain **NOT RUN**.
