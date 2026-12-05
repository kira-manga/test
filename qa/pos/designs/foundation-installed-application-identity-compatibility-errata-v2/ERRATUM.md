# Compatibility erratum v2 — legacy branch labels and shared negative boundaries

**Design ID:** `foundation-installed-application-identity-compatibility-errata-v2`
**Relationship:** additive erratum to `foundation-installed-application-identity-v3`.
**Status:** frozen design correction; **P1 pending**; **NOT RUN** at every runtime,
native, trust, Keychain, device and owner-acceptance layer.
**Scope:** E3-008 / Issue #78. This document does not implement, wire or qualify
anything and does not modify the twelve accepted v3 files.

This erratum uses MUST, MUST NOT, SHOULD and MAY normatively. A decoded public
record is DATA. It never proves native context, signer trust, Keychain
authorisation, installed packaging, employee identity, device admission or
Master authority.

Every expectation in this packet is derived from the corrected declaration, the
v3 public contract and official primary references. No application output,
implementation behaviour, test result or source review was used to select an
expected value.

## 1. Decisions in one page

1. **The legacy V1 `branchName` is not the v3 generic `label` type.** It is the
   historical type `legacyBranchDisplayLabelV1` defined in §3. The v3
   `label` type remains the V2 `branchName` grammar defined in §4.
2. This is a **domain split**, not a new wire format. The V1 profile, domains,
   field order, role ordinals, target bytes, preparation body, framed record and
   signed framing do not change. The existing bootstrap/registry AAD, native
   intent/key/binding, target-only Android pairing, master original, retained
   history formats 2–6 and the four-field exact-equality matcher do not change.
   The V2 profile, domains, role tag, target kinds, canonical forty-two vectors
   and signed framing do not change either.
3. A legacy label that contains non-ASCII C1 controls (`U+0080..U+009F`) or
   Unicode `Cf` code points is **valid and MUST remain byte-preserved** when it
   otherwise satisfies §3. The strict `Cc`/`Cf` exclusion applies to the V2
   `label`, the macOS `signingIdentifier` and every other v3 field that
   explicitly requires it — not to the legacy V1 display label.
4. The legacy `1..160` bound is a **UTF-16 code-unit** bound. The 640-byte value
   is a decoder safety cap, not an alternative validity criterion. A 640-byte
   label of 640 ASCII units is invalid; a 480-byte label of 160 three-byte BMP
   units is valid.
5. The historical Kotlin common trim whitespace set is frozen to the exact
   twenty-eight code points in §3.2. The label MUST be unchanged by leading and
   trailing trim under that set and nonblank after that trim.
6. The macOS `signingIdentifier` retains the strict v3 rule: BMP and
   supplementary `Cf` code points are refused; a genuine supplementary
   non-control is valid; invalid UTF-8 is refused before field grammar.
7. The V2 role tag is exactly `INSTALLED_NATIVE_IDENTITY_PREPARATION_V2`; an
   empty tag is `REFUSE_ROLE`, not a permissive default.
8. The iOS bundle comparison precedes the Keychain group/marker/key-proof and
   P1 policy gates. A same-team different-bundle app explicitly granted the
   group is `REFUSE_IDENTITY_MISMATCH`; a same-team same-bundle-ID
   update/replacement remains `REFUSE_POLICY_PENDING` while P1 is pending.
9. No common DATA observation API is introduced for omitted-group Keychain
   reads. That observation remains a native **NOT RUN** binding to E3-028.
10. This erratum does not read, modify or depend on the concurrently authored
    signing-mutation erratum. Overlap is recorded in §12 without editing it.

## 2. Why the v3 generic label rule cannot govern legacy V1

v3 §2 lists a single `label` row (`1..640` UTF-8 bytes, strict UTF-8, no NUL,
no `Cc`/`Cf`) and v3 §4.3 applies it to the legacy `branchName`. The corrected
lead compatibility declaration supplies the actual historical preservation
boundary. The two are not equivalent:

| Question | v3 generic `label` | Corrected legacy `legacyBranchDisplayLabelV1` |
| --- | --- | --- |
| Bound | 640 UTF-8 bytes | 1..160 UTF-16 code units; 640-byte decoder cap |
| C1 controls | refused (`Cc`) | allowed |
| `Cf` code points | refused | allowed |
| Trim/blank | no rule | unchanged by the historical trim set and nonblank |
| Old records | some old-valid labels would be refused | old-valid labels remain usable |

Applying the generic row to V1 would narrow historical validity by rejecting
old-valid `Cf`/C1 labels, and would broaden it by accepting a 161..640-byte
label that is over the 160 UTF-16 unit bound. Neither is permitted. The legacy
wire bytes are immutable; the correct repair is a separately scoped
`legacyBranchDisplayLabelV1` decoder, not a rewrite of existing records.

The generic `label` row is therefore the **new-profile** rule. It continues to
govern V2 `branchName` exactly as v3 states. This erratum does not add a trim,
blank or `Cf` rule to V2 §4.

The earlier lead statement that mentioned only a 640-byte decoder cap and an
ordinary label grammar is incomplete, not an alternative grammar. This erratum
does not treat it as permission to accept any label up to 640 bytes, and does
not use it to narrow historical validity by excluding C1/`Cf`. The corrected
declaration in §3 is the preservation boundary.

## 3. Normative legacy V1 branch display label

### 3.1 Validity

`legacyBranchDisplayLabelV1` is the `string(branchName)` field in the legacy
`native-preparation/v1` body. It is valid only if all of the following hold, in
the precedence order of §3.4:

1. The decoded UTF-8 byte length is `1..640` (the decoder safety cap).
2. The bytes are strict UTF-8. Overlong forms, surrogate code points, code
   points above `U+10FFFF`, truncated sequences and invalid continuation bytes
   are invalid.
3. The decoded string is structurally valid Unicode. It has no unpaired UTF-16
   surrogate; the strict UTF-8 decoder already excludes encoded surrogates.
4. The string is `1..160` UTF-16 code units. A supplementary code point counts
   as two UTF-16 code units.
5. No code point is in `U+0000..U+001F` or is `U+007F`.
6. The string is unchanged by leading and trailing trim under the historical
   Kotlin common whitespace set (§3.2) and the trimmed string is nonempty.
7. The exact UTF-8 bytes are retained. There is no NFC/NFD/NFKC/NFKD
   normalisation, case folding, trimming for storage, replacement character or
   silent relabel.

C1 controls and `Cf` code points are **not** excluded by rules 5 or 6. They are
valid when the other rules hold. A label may contain an interior U+0020,
U+00A0 or other trim-set character; trim applies only at the edges. A leading
or trailing trim-set character makes the label invalid, even if the trimmed
result would be nonempty. Conversely, a single `Cf` such as U+200B or a single
C1 U+0085 is not "blank" under the historical trim predicate and is valid if
the other rules hold; a single U+00A0 is trim-empty and invalid. This is a
literal consequence of the corrected declaration, not a new display-quality
rule.

### 3.2 The exact historical Kotlin trim whitespace set

The frozen set is exactly these twenty-eight code points:

```
U+0009..U+000D   (5 Cc)
U+001C..U+001F   (4 Cc)
U+0020
U+00A0
U+1680
U+2000..U+200A   (11 Zs)
U+2028
U+2029
U+202F
U+205F
U+3000
```

Equivalently, the set is Unicode general categories `Zs`, `Zl` and `Zp`,
plus the `Cc` ranges `U+0009..U+000D` and `U+001C..U+001F`. It is **not**
Unicode `White_Space` verbatim:

- `U+0085` (NEL) is `Cc` but is **not** in this set.
- `U+001C..U+001F` are `Cc` and **are** in this set.
- `U+180E` (Mongolian vowel separator), `U+200B` (zero width space) and
  `U+FEFF` (zero width no-break space) are `Cf` and are **not** in this set.
- `U+00A0`, `U+2007` and `U+202F` are `Zs` and **are** in this set even
  though some JVM whitespace predicates treat non-breaking spaces specially.

Primary references: Kotlin standard library
`kotlin.text.Char.isWhitespace()` documentation (common/JS/JVM/Native), which
defines whitespace as `Space_Separator`, `Line_Separator`,
`Paragraph_Separator`, or `Cc` in `U+0009..U+000D` / `U+001C..U+001F`; the JVM
actual is `Character.isWhitespace(c) || Character.isSpaceChar(c)`;
`kotlin.text.String.trim()` removes leading/trailing characters matching that
predicate. The legacy V1 profile is the Android/JVM profile, so this erratum
freezes the Android/JVM `String.trim()` set as literals; a different host's
runtime table is not substituted into a legacy V1 decode. Unicode
general-category values are the Unicode Character Database values (the static
packet pins UCD 15.0.0 for its test expectations). The twenty-eight literals
above are the frozen compatibility set; a later Unicode version that adds a new
`Zs`/`Zl`/`Zp` character does not silently change this historical V1 decoder. If
a future contract wants the newer character, it is a separately versioned
decision.

### 3.3 Decoder cap versus character cap

The 640-byte value is a pre-decode safety cap. It is not the validity grammar
and it does not replace the 160 UTF-16 unit bound. The maximum UTF-8 byte length
of any string of 160 UTF-16 units is 480 bytes (160 three-byte BMP units), so
every valid legacy label is smaller than 640 bytes. The byte cap still exists
so a malformed field cannot force an unbounded decode. A label of 213 three-byte
BMP units is 639 bytes but is invalid; a test that only enforces 640 bytes would
wrongly accept it.

### 3.4 Precedence and refusal codes

For the legacy label field alone, the first applicable row wins:

| Order | Condition | Code |
| --- | --- | --- |
| 1 | Byte length > 640 | `REFUSE_OVERSIZE` |
| 2 | Byte length = 0 | `REFUSE_ENCODING` |
| 3 | Invalid strict UTF-8 (including overlong/surrogate/truncated) | `REFUSE_ENCODING` |
| 4 | UTF-16 code units > 160 | `REFUSE_OVERSIZE` |
| 5 | Any `U+0000..U+001F` or `U+007F` | `REFUSE_ENCODING` |
| 6 | Leading/trailing trim change, or trim-empty | `REFUSE_GRAMMAR` |
| 7 | Otherwise | accept and retain exact bytes |

This table is field-local. Profile, domain, version, role, target-kind,
truncation and trailing-byte checks occur at their own record layers. A field
that is both over 160 units and contains a forbidden C0 code point takes the
`REFUSE_OVERSIZE` row; the test vectors do not rely on mixed failures except
where the table says so.

## 4. V2 `branchName` — strict new-profile rule unchanged

V2 `branchName` remains the v3 `label`:

- `1..640` UTF-8 bytes;
- strict UTF-8;
- no NUL and no code point whose Unicode general category is `Cc` or `Cf`
  (this includes C1 and supplementary `Cf`, e.g. `U+110BD` and `U+E0020`);
- exact bytes retained; no normalisation.

There is no V1 trim/nonblank rule in V2. This erratum does not add one. A V2
label is governed only by the v3 byte/Unicode grammar; if a future product
wants a nonblank V2 rule, that is a separately versioned V2 grammar revision,
not a silent transplant of the legacy display-label rule. The canonical V2
vectors are unchanged; none of them contains a `Cf`/C1 code point.

Refusal codes for the V2 label field:

| Order | Condition | Code |
| --- | --- | --- |
| 1 | Byte length > 640 | `REFUSE_OVERSIZE` |
| 2 | Byte length = 0 | `REFUSE_ENCODING` |
| 3 | Invalid strict UTF-8 | `REFUSE_ENCODING` |
| 4 | NUL or any `Cc`/`Cf` code point | `REFUSE_ENCODING` |
| 5 | Otherwise | accept and retain exact bytes |

## 5. macOS `signingIdentifier` — strict `Cf` boundary

The v3 rule stands without relaxation: `signingIdentifier` is `1..255` UTF-8
bytes, strict UTF-8, no NUL, no `Cc` or `Cf` code point, no `"` and no `\`;
exact bytes are retained. The field is signer-chosen and is not required to
equal `CFBundleIdentifier`.

Boundary facts frozen by DATA:

- BMP `Cf` such as `U+200B`, `U+180E` and `U+FEFF` → `REFUSE_GRAMMAR`.
- Supplementary `Cf` `U+110BD` and `U+E0020` → `REFUSE_GRAMMAR`.
- Genuine supplementary non-controls such as `U+1F600` and `U+10400` are valid
  and accepted when the other rules hold.
- C1 `Cc` (`U+0080`, `U+0085`) → `REFUSE_GRAMMAR`.
- Invalid UTF-8, including an encoded surrogate or an overlong form, →
  `REFUSE_ENCODING` at the string layer, before the field grammar.
- Empty, 256 bytes, quote or backslash → `REFUSE_GRAMMAR`.

A DATA vector does not prove that `SecCodeCopySelf` or `SecCodeCopySigningInformation`
returns that string in a real process. That remains E3-021 **NOT RUN**.

## 6. Strict UTF-8 and the role tag

Every `string` field uses a strict UTF-8 decoder. It rejects:

- overlong encodings (for example `C0 80`, `C1 A1`, `E0 80 AF`, `F0 80 80 AF`);
- encoded surrogate code points (`ED A0 80`, `ED BF BF`);
- code points above `U+10FFFF` (`F4 90 80 80`, `F5 80 80 80`, `FE`);
- truncated sequences (`C2`, `E2 82`);
- invalid continuation bytes (`E2 28 A1`, lone `80`).

The decoder never substitutes `U+FFFD`, never truncates and never normalises.
Invalid UTF-8 returns `REFUSE_ENCODING` before any field-specific grammar.
Valid UTF-8 with a forbidden code point returns the field's own code (for
example `REFUSE_GRAMMAR` for a macOS Cc, `REFUSE_ENCODING` for a V2 label Cc).

The V2 signed-body and signed-document role tag is a `string` field. It is
exactly `INSTALLED_NATIVE_IDENTITY_PREPARATION_V2`, `1..64` bytes, uppercase
ASCII `A-Z`, `0-9`, `_`. An empty tag, `OTHER`, a lowercase tag or a 65-byte tag
is `REFUSE_ROLE`; invalid UTF-8 is `REFUSE_ENCODING`. The tag is not a new role
ordinal and does not extend or reuse the legacy `1/2/3` ordinals.

## 7. Caps that must be literal DATA

The packet freezes explicit expected codes, not codes inferred from vector IDs:

| Item | At cap | Over cap |
| --- | --- | --- |
| Legacy label UTF-16 units | 160 → accept | 161 → `REFUSE_OVERSIZE` |
| Legacy label UTF-8 bytes | 640 bytes but >160 units → `REFUSE_OVERSIZE` | 641 → `REFUSE_OVERSIZE` |
| Legacy label supplementary units | 80 × `U+1F600` = 160 units → accept | 81 → `REFUSE_OVERSIZE` |
| Legacy preparation record | 65,024 padded → `REFUSE_TRAILING` | 65,025 → `REFUSE_OVERSIZE` |
| V2 label | 640 → accept | 641 → `REFUSE_OVERSIZE` |

The 640-byte legacy row is deliberately invalid at the exact byte cap when the
content is 640 ASCII units; it demonstrates that the byte cap is not the
character cap. The 639-byte / 213-unit row demonstrates the same thing without
reaching the byte cap.

The eight v3 cap controls (target 8,192/8,193; preparation 65,024/65,025; body
field 65,024/65,025; whole document 65,536/65,537) remain unchanged and are
pinned with the v3 packet. Their expected codes are explicit DATA in the pinned
v3 vectors; this erratum does not re-infer them from vector names or alter
them.

## 8. iOS ordering: bundle before group and P1

The iOS decision order is contract-derived and normative for this packet:

1. Active full-app iPhone/iPad context; extensions, App Clips, Mac Catalyst,
   background/suspended/terminated contexts are unsupported or unavailable.
   For the frozen DATA oracles, an extension or background context is
   `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; an App Clip or Mac Catalyst
   context is `REFUSE_UNSUPPORTED_CONTEXT`.
2. `Bundle.main.bundleIdentifier` present; missing/unreadable →
   `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`.
3. Bundle comparison is case-insensitive. A different bundle →
   `REFUSE_IDENTITY_MISMATCH`. This happens **before** the Keychain group,
   marker, key proof and P1 gates.
4. Exact observed `kSecAttrAccessGroup`; omitted group or read miss →
   `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; wrong group or marker value →
   `REFUSE_KEYCHAIN_SCOPE`; read-time `errSecMissingEntitlement` →
   `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`.
5. Marker value exact; separate key proof present. Key proof absent/failed →
   `REFUSE_UNRESOLVED`.
6. **P1 PENDING** → `REFUSE_POLICY_PENDING`. No iOS identity-bearing acceptance
   is claimed. A same-team same-bundle-ID update/replacement remains the P1
   residual. A same-team different-bundle app explicitly granted the group is
   refused by step 3 and is not P1.

The DATA oracles in `vectors.json` are decision precedence controls, not native
observations. The actual bundle, `agrp`, marker, key proof and P1 policy remain
native/owner **NOT RUN**.


### Explicit adjudication of the preserved v3 context-code conflict

The preserved v3 literals conflict: `vectors.json` mutation `IOS-OBS-EXTENSION`
groups “extension or App Clip context” under
`REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`, while `fixtures.json` transition
`T-IOS-CONTEXT` groups extension/App Clip/Mac Catalyst/other idiom under
`REFUSE_UNSUPPORTED_CONTEXT`. The v3 CONTRACT §6.4.3 and §8 permit either code
for that combined context family. This is an exact-refusal ambiguity, not
permission to accept an unsupported context.

This compatibility erratum explicitly adjudicates that conflict for its
existing exact DATA oracles: extension and background/suspended/terminated
contexts return `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`; App Clip and Mac
Catalyst return `REFUSE_UNSUPPORTED_CONTEXT`. This is the normative mapping
for IOS-012/013/014/015, applicable special-factory cells and CE-011 when
executing this erratum. It makes the already independently designed v1 split
explicit; no vector input or expected value is changed in v2. Historical v3
literals remain preserved; their broader combined-family code is not an
additional alternative to this erratum's exact context oracle.

All twelve v3 files and all 42 canonical vector bytes are unchanged. No v3
vector is edited, no unsupported iOS context becomes accepting, no common
native-observation API is invented, and P1 remains pending. Actual native
context capture remains NOT_RUN in the owning native task.

## 9. Omitted-group Keychain observation — native only

v3 §6.4.3 requires `SecItemCopyMatching` to use an explicit
`kSecAttrAccessGroup`. An omitted group searches every allowed group and is
ambiguous. It is **not** a valid positive identity observation and cannot be
used to infer non-membership.

This erratum does not invent a common observation API, a DATA field, a parser
mode or a cross-platform Keychain abstraction for that fact. The obligation is
bound to:

- E3-028 (iOS native observation);
- E3-008-012 (marker/read error case);
- packet case `E3-008-CE-012`;
- packet native binding `N-001-OMITTED-GROUP-KEYCHAIN`.

The binding is native **NOT RUN**. A read success is a positive **marker
observation** only when the explicit group and exact marker value are returned;
it does not by itself establish key custody or iOS identity acceptance, which
still require the separate key proof and the P1 policy gate.
`errSecItemNotFound` is unresolved; read-time `errSecMissingEntitlement` is
unresolved; no probe is created and no item is created, modified or deleted
during capture.

## 10. Producer, decoder and display interoperability

### 10.1 Producers

- A legacy V1 producer MUST validate a candidate `branchName` with §3 before
  writing the record. It MUST write the exact UTF-8 bytes without trimming,
  normalisation, case folding, replacement or escaping into the wire value.
- A legacy producer MUST NOT apply the V2 `Cc`/`Cf` rule to a V1 label. It MUST
  NOT reject a valid old-format U+0080..U+009F or `Cf` label merely because a
  newer profile would reject it.
- A V2 producer MUST apply §4. It MUST NOT copy a V1 label that is invalid
  under §4 into a V2 preparation by silently stripping `Cf`/C1, truncating,
  normalising or replacing characters. If a V2 preparation needs a label that
  §4 cannot represent, the producer MUST refuse or require a new explicit
  user-supplied V2 label; the old V1 record remains untouched.
- Moving from V1 to V2 is a new preparation, not a migration of an existing V1
  record. "No silent migration" means the old V1 bytes remain and no V2 record
  is manufactured behind the user's back.

### 10.2 Decoders

- Dispatch on the framed `profileId` and `domain` first. A V1
  `native-preparation/v1` record uses §3; a V2 `native-preparation/v2` record
  uses §4. A decoder MUST NOT use one profile's branch grammar for the other.
- A V1 decoder MUST accept every label valid under §3, including C1 and `Cf`,
  and MUST retain the exact bytes. It MUST refuse a label that is invalid under
  §3 with the §3.4 code; it MUST NOT trim, truncate or normalise into
  acceptance.
- A V2 decoder MUST enforce §4; it MUST NOT accept a V1 record by falling back
  to the legacy label rule, and a V1 decoder MUST NOT accept a V2 record by
  falling back to the V2 rule.
- A V1 record valid under §3 MUST NOT be refused merely because the same string
  would be invalid under V2 or a newer profile. The old record's bytes and
  identity remain usable; a new V2 preparation is a separate artifact.
- A V1 decoder that encounters a record outside §3 (for example a label a
  non-conforming producer emitted above 160 units) MUST refuse honestly. This
  contract does not retroactively validate bytes that were never valid under
  the corrected declaration. If such persisted bytes are found in a real
  deployment, that is a recovery/migration question, not a licence to widen
  this decoder or to rewrite history.

### 10.3 Display

- The displayed semantic label MUST be the retained exact string. A UI MUST NOT
  feed a trimmed, normalised, case-folded or replacement-character form back
  into storage, matching or preparation.
- A UI MAY use an explicit presentation escape for C1/`Cf`/invisible code
  points (for example a visible `U+XXXX` form or a "show invisibles" mode) to
  prevent terminal control, bidi spoofing or confusion. Such a presentation
  MUST be visibly distinguishable from the stored label and MUST NOT become the
  identity value.
- A UI MUST NOT silently drop a valid `Cf`/C1 code point from the label. Doing
  so would change the retained identity and would violate the old-record
  preservation boundary.
- Display code MUST NOT interpret a branch label as markup, a path, a URL or a
  format string. It is a display string, not an instruction.

## 11. Factory matrix and no-authority boundary

The packet freezes the complete `6 target kinds × 6 required factories`
discrimination matrix as DATA. `MATCH_TARGET_KIND` means only that the kind,
platform and role/context discriminator matched; it is **not** identity
acceptance, native evidence or authority. Every match still requires the
platform-specific native observation in v3 §6 and the current Master authority
for protected operations.

The matrix distinguishes:

- wrong platform → `REFUSE_PLATFORM_MISMATCH`;
- UI/client kind at a service factory or service kind at a UI factory →
  `REFUSE_ROLE_MISMATCH`;
- packaged-service kind at the unpackaged-service factory or vice versa →
  `REFUSE_TARGET_KIND` (distinct context kind, not a role substitution);
- unknown/empty/`OTHER`/`UNKNOWN`/`ANDROID_V1` → `REFUSE_TARGET_KIND`;
- v1 `IOS_APP_CONTEXT_V1` as identity → `REFUSE_NON_EXCLUSIVE_CONTEXT`;
- iOS extension → `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`;
- iOS active-app match → `MATCH_TARGET_KIND` plus policy gate
  `REFUSE_POLICY_PENDING`.

All 36 supported-kind × required-factory cells are frozen; no discrimination
combination is omitted. What is not tested is the native observation behind a
match, not the matrix shape.

Cross-version presentation retains the v3 layer-exact codes in §10 of v3. The
legacy target matcher returns `REFUSE_GRAMMAR` for framed V2/V1 preparation
bytes; the legacy preparation parser returns `REFUSE_PROFILE_UNSUPPORTED` for a
wrong profile; V2 target/preparation domain swaps return `REFUSE_DOMAIN`.

No common DATA parser, matcher, framer or decoder may:

- open, create, acquire, mutate or delete a native key, Keychain item, file,
  namespace, service token, code object or storage handle;
- grant employee, device, Master, SDK-peer or Room authority;
- treat a supplied target, Team ID, package/bundle name, path, signer string or
  key-policy label as native evidence;
- turn a parsed match into a session, admission, grant or business effect.

These are behaviour-level limits. The packet does not add reflection
method-name evidence or a new production API for testing.

## 12. Preservation, overlaps and residual questions

### 12.1 Preserved predecessors

The twelve v3 files are pinned by byte length and SHA-256 in `manifest.json`;
the v3 manifest hash is
`d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`.
The v1/v2 predecessor manifest hashes are also pinned. The forty-two canonical
vectors, the corrected legacy signed framing (168/1,043/1,116/1,190/1,262
bytes), the V2 full-framed signing boundary, P1 and all native profiles remain
unchanged.

### 12.2 Separate signing-mutation erratum

A separate concurrently authored signing-mutation erratum is a different
contract question. This packet does not read its files, modify them or depend
on its conclusions. The only overlap is that both may discuss signed
framing or signing-related negatives; this packet's overlap is limited to the
canonical signed-body/signed-envelope preservation pins and the role-tag /
empty-tag vectors. No file from that erratum is edited or cited as authority
here.

### 12.3 Residual questions

- **P1** remains `PENDING_LEAD_OWNER_CONFIRMATION`; this packet chooses no iOS
  policy and claims no iOS native positive.
- Whether V2 should add a nonblank/trim rule is **not** decided here. It would
  be a separately versioned V2 grammar revision; this packet only records that
  the V1 trim rule does not apply to V2.
- A real deployment that already persisted a label outside the corrected
  historical declaration is a recovery/migration question. This packet does
  not select a repair policy from application behaviour and does not widen the
  decoder to make such bytes valid.
- Native observations (E3-014 Windows, E3-021 macOS, E3-028 iOS, E3-009/010
  key custody) are **NOT RUN**. Static DATA checks are not native evidence.
- The exact non-Android minimum OS/CPU/deployment matrix (U1), key-policy
  vocabulary (U2), boot/session/clock policy (U3), namespace/file identity
  (U4), protected-record/native-key/history bytes (U5) and setup
  persistence/failure cut (U6) remain unresolved and are not silently decided
  by this erratum.
