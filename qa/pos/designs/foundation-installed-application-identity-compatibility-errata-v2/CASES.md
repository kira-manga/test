# Compatibility erratum v2 — cases

All cases are **NOT RUN** at runtime, native, Keychain, trust, signature,
device and owner-acceptance layers. The L0/L1 literals and expected codes are
frozen and checked by `validate.py`; a static data pass is not case execution,
native evidence, contract acceptance or product readiness.

Case IDs are new (`E3-008-CE-*`) and do not reuse v3 case IDs. Cross-references
to v3 cases identify the topic extended here, not a replacement.

## E3-008-CE-001 — Legacy V1 label domain split preserves old-valid C1/Cf

- **Refs:** corrected lead compatibility declaration; v3 `CONTRACT.md` §2 and
  §4.3; OWNER-ANDROID-COMPATIBILITY lines 16–19; QUALITY Q-SEC-09/Q-SEC-10.
- **Layer/profile:** L0/L1 legacy V1 label parser; L2–L4 Android native adapter
  remains separate.
- **Vectors:** `L-001`…`L-020`, `L-124`…`L-128`; `L-TRIM-*`; `U-004`…`U-006`.
- **Actions:** Decode the canonical legacy record and the accepted labels
  containing U+0080, U+0085, U+200B, U+180E, U+FEFF, U+110BD, U+E0020 and
  U+1F600. Re-encode the retained label and compare exact bytes. Present the
  C1/`Cf` examples to a V2-only decoder as a negative control; note that
  old-valid non-control labels (for example U+1F600 or interior U+00A0) are
  also valid under V2.
- **Expected:** Every `ACCEPT` row in `legacy_label_vectors` (`L-001`…`L-020`,
  `L-125`…`L-127`) is accepted under
  `legacyBranchDisplayLabelV1`; exact bytes and identity are retained. C1 and
  `Cf` are not rejected by the legacy rule. The interior-C0 `L-124` is
  `REFUSE_ENCODING`; the single `U+00A0` `L-128` is `REFUSE_GRAMMAR`. A
  V2-only decoder refuses the C1/`Cf` examples under the V2 rule; it does not
  rewrite the V1 record. **0** normalisation, relabel, migration, key
  replacement or authority effect.
- **Limits:** The legacy native Android adapter is **NOT RUN**. This case is a
  DATA/contract distinction, not proof that a device persisted such labels.

## E3-008-CE-002 — Legacy UTF-16 and UTF-8 caps are distinct and exact

- **Refs:** corrected declaration; v3 §2/§4.3; `L-*` vectors.
- **Layer/profile:** L0/L1 legacy label and preparation parser.
- **Vectors:** `L-003`…`L-007`, `L-102`…`L-108`, `C-001`, `C-002`.
- **Actions:** Build 159, 160 and 161 ASCII units; 160 and 161 three-byte BMP
  units; 80 and 81 supplementary `U+1F600` code points; 213 three-byte units
  (639 bytes); 640 and 641 ASCII bytes; and 65,024/65,025-byte padded legacy
  preparation records.
- **Expected:** 160 UTF-16 units accept; 161 refuse `REFUSE_OVERSIZE`. 80
  supplementary code points accept; 81 refuse `REFUSE_OVERSIZE`. 160
  three-byte BMP units accept; 161 and 213 refuse `REFUSE_OVERSIZE`. 640 ASCII
  bytes (640 units) refuse `REFUSE_OVERSIZE`; 641 bytes refuse
  `REFUSE_OVERSIZE`. The 65,024-byte padded record refuses
  `REFUSE_TRAILING`; 65,025 refuses `REFUSE_OVERSIZE`. The 640-byte decoder
  cap is not used as the character cap.
- **Limits:** Static layout only; no Android or device execution.

## E3-008-CE-003 — Historical trim set is exact and only edge-trimmed

- **Refs:** Kotlin `Char.isWhitespace()`/`String.trim()` primary references;
  corrected declaration; `L-109`…`L-119`, `L-TRIM-*`, `L-008`/`L-009`.
- **Layer/profile:** L0/L1 legacy label decoder.
- **Vectors:** all twenty-eight `L-TRIM-XXXX-LEAD` probes; internal U+00A0 and
  U+2028 positives; leading/trailing examples.
- **Actions:** Put each of the twenty-eight frozen trim code points at the
  leading edge; put U+0020, U+00A0 and U+3000 at the trailing edge; put U+2028
  at the leading edge; place U+00A0 and U+2028 in the interior; place U+0085,
  U+200B, U+180E and U+FEFF at the edges.
- **Expected:** The nine `Cc` trim members (U+0009..U+000D, U+001C..U+001F) are
  `REFUSE_ENCODING` because the legacy C0 rule forbids them. The nineteen
  non-C0 trim members are `REFUSE_GRAMMAR` at an edge. The interior U+00A0 and
  U+2028 are accepted. U+0085, U+200B, U+180E and U+FEFF are accepted at an
  edge because none is in the historical trim set. No trim, substitution or
  normalisation is applied to the stored value.
- **Limits:** Exact set frozen; no new Unicode `Zs` character is added silently.

## E3-008-CE-004 — Legacy invalid UTF-8 is refused honestly

- **Refs:** strict UTF-8 requirement; v3 §2; `U-101`…`U-117`.
- **Layer/profile:** L0/L1 legacy label decoder.
- **Vectors:** overlong `C0 80`, `C0 AF`, `C1 A1`, `E0 80 AF`, `E0 80 80`,
  `F0 80 80 AF`, `F0 80 80 80`; surrogates `ED A0 80`/`ED BF BF`; above-max
  `F4 90 80 80`/`F5 80 80 80`/`FE`; truncated `C2`/`E2 82`; invalid
  continuation `E2 28 A1`; lone `80`.
- **Expected:** Every listed byte sequence is `REFUSE_ENCODING`; no
  replacement character, truncation or permissive decode. The exact input
  bytes are preserved only for the refusal record, never accepted as identity.
- **Limits:** Static parser only; no native decoder execution.

## E3-008-CE-005 — V2 label retains strict Cc/Cf grammar

- **Refs:** v3 §2/§5.4; `V2-L-*`.
- **Layer/profile:** L0/L1 V2 preparation parser.
- **Vectors:** `V2-L-001`…`V2-L-005` positives; `V2-L-101`…`V2-L-111`
  negatives; `U-001`…`U-003`, `U-102`…`U-107`, `U-109`, `U-111`…`U-117`.
- **Actions:** Build the canonical V2 preparation with 1, 640 and 641-byte
  labels; a 640-byte mixed three-byte label; a supplementary `U+1F600` label;
  an interior U+00A0 label; BMP C1/Cf and supplementary Cf labels; and the
  invalid UTF-8 inputs.
- **Expected:** 1 and 640 bytes accept; 641 `REFUSE_OVERSIZE`; empty
  `REFUSE_ENCODING`; NUL, C1, `U+200B`, `U+180E`, `U+FEFF`, `U+110BD` and
  `U+E0020` `REFUSE_ENCODING`; `U+1F600` and interior U+00A0 accept; invalid
  UTF-8 `REFUSE_ENCODING`. The V1 trim/nonblank rule is not imported into V2.
- **Limits:** Static V2 parser only; no native provider.

## E3-008-CE-006 — macOS signing identifier Cf boundary and supplementary positive

- **Refs:** v3 §5.3/§6.3; TN3127; `M-*`.
- **Layer/profile:** L0/L1 `MACOS_SERVICE_V1` target parser; E3-021 native
  observation remains separate.
- **Vectors:** `M-001`…`M-006` positives; `M-101`…`M-113` negatives;
  `U-007`, `U-110`, `U-111`.
- **Actions:** Build the canonical macOS service target with a 1-byte, 255-byte
  and canonical signing identifier; `A U+1F600 B`, `A U+10400 B`, `A U+00E9 B`;
  BMP `Cf` U+200B/U+180E/U+FEFF; supplementary U+110BD/E0020; C1 U+0080/U+0085;
  C0/NUL; quote/backslash; 256 bytes; empty; invalid UTF-8.
- **Expected:** The canonical, 1-byte, 255-byte, supplementary non-control and
  BMP non-control values accept. Empty, 256 bytes, quote, backslash, C0/C1 and
  both BMP/supplementary `Cf` refuse `REFUSE_GRAMMAR`. Invalid UTF-8 refuses
  `REFUSE_ENCODING`. A supplementary non-control is not rejected merely for
  being supplementary.
- **Limits:** E3-021 `SecCodeCopySelf`/anchor/Team-ID/DR observation is **NOT
  RUN**; a DATA target does not prove signer trust.

## E3-008-CE-007 — Role tag and strict UTF-8 across fields

- **Refs:** v3 §5.5; corrected full-framed boundary; `R-*`, `U-*`.
- **Layer/profile:** L0/L1 V2 signed-body/envelope parser.
- **Vectors:** `R-001`…`R-008`; `U-101`…`U-117`.
- **Actions:** Build signed-body/v2 and signed-document/v2 with an empty tag,
  `OTHER`, lowercase, 65 bytes and the exact tag. Build invalid UTF-8 in
  legacy/V2 labels and the macOS identifier.
- **Expected:** Empty/wrong/lowercase/65-byte tag → `REFUSE_ROLE`; exact tag
  accepts; invalid UTF-8 → `REFUSE_ENCODING`. The full framed preparation record
  remains the `bodyBytes` value; no body-only or post-framing fallback.
- **Limits:** Signature verification and native role authority are **NOT RUN**.

## E3-008-CE-008 — Complete factory platform/role/kind discrimination matrix

- **Refs:** v3 §5.2/§10/§11; `factory_matrix` and `special_factory_cells`.
- **Layer/profile:** L0/L1 target-kind discriminator; the native factories are
  E3-014/E3-021/E3-028.
- **Vectors:** 36 cells over six target kinds and six required factories;
  `UT-*`; extension and v1-context special cells.
- **Actions:** Present each of the six supported target kinds to each of the
  six factories. Present `OTHER`, `UNKNOWN`, empty, `ANDROID_V1`,
  `IOS_APP_CONTEXT_V1` and an iOS extension context.
- **Expected:** Only the exact platform/role/kind match yields
  `MATCH_TARGET_KIND`; iOS match additionally has policy gate
  `REFUSE_POLICY_PENDING`. Wrong platform is `REFUSE_PLATFORM_MISMATCH`;
  UI/service substitution is `REFUSE_ROLE_MISMATCH`; packaged/unpackaged
  service substitution is `REFUSE_TARGET_KIND`; unknown kinds are
  `REFUSE_TARGET_KIND`; v1 context is `REFUSE_NON_EXCLUSIVE_CONTEXT`; iOS
  extension is `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`. No accepting default.
- **Limits:** This is discrimination DATA, not native acceptance or authority.
  Native factory observation remains **NOT RUN**.

## E3-008-CE-009 — Cross-version consumers refuse at the exact layer

- **Refs:** v3 §10/§12 F-06; `cross_version`.
- **Layer/profile:** L0/L1 V1/V2 consumer boundary.
- **Vectors:** `X-01`…`X-12`.
- **Actions:** Present canonical V2 target and V2 preparation bytes to the
  legacy target matcher and legacy preparation parser; V1 target/preparation
  bytes to V2 target/preparation parsers; V2 target to V2 preparation parser
  and the reverse; V1 preparation to legacy target matcher; V1 target to legacy
  preparation parser.
- **Expected:** `X-01`/`X-03`/`X-11` `REFUSE_GRAMMAR`; `X-02`/`X-04`/`X-05`…
  `X-08`/`X-12` `REFUSE_PROFILE_UNSUPPORTED`; `X-09`/`X-10`
  `REFUSE_DOMAIN`. No ambiguous factory-level shortcut and no accepting
  default.
- **Limits:** Static DATA controls; no native consumer is executed.

## E3-008-CE-010 — Legacy preparation cap controls are literal DATA

- **Refs:** corrected legacy declaration; v3 §2/§4.3; `C-001`/`C-002`.
- **Layer/profile:** L0/L1 legacy preparation parser.
- **Actions:** Pad the canonical legacy record to exactly 65,024 and 65,025
  bytes and present each to the preparation parser.
- **Expected:** 65,024 → `REFUSE_TRAILING`; 65,025 → `REFUSE_OVERSIZE`. These
  are malformed-DATA length guards, not accepted records.
- **Limits:** The canonical legacy record and signed framing remain 168/1,043/
  1,116/1,190/1,262 bytes; no Android execution.

## E3-008-CE-011 — iOS different-bundle refusal precedes same-bundle P1

- **Refs:** v3 §6.4.7; P1-DECISION-RECORD; AP-KC-GROUPS, AP-BUNDLE;
  `IOS-001`…`IOS-015`.
- **Layer/profile:** L1 iOS decision oracle; L2–L4 E3-028 native observation
  remains separate.
- **Actions:** With the canonical iOS target, evaluate: same bundle with exact
  group/marker/key proof; the same in a case variant; a same-team
  different-bundle app explicitly granted the exact group; a different bundle
  with an omitted group; missing bundle; group mismatch; omitted group; marker
  not found/mismatch; read-time missing entitlement; key proof absent; an
  extension, App Clip, Mac Catalyst and background context.
- **Expected:** `IOS-001`/`IOS-002` → `REFUSE_POLICY_PENDING`;
  `IOS-003`/`IOS-004` → `REFUSE_IDENTITY_MISMATCH` (bundle before group/P1);
  `IOS-005`/`IOS-007`/`IOS-008`/`IOS-012`/`IOS-015` →
  `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE`;
  `IOS-006`/`IOS-009` → `REFUSE_KEYCHAIN_SCOPE`;
  `IOS-010` → `REFUSE_KEYCHAIN_AUTHORIZATION_UNRESOLVED`;
  `IOS-011` → `REFUSE_UNRESOLVED`; `IOS-013`/`IOS-014` →
  `REFUSE_UNSUPPORTED_CONTEXT`. No iOS identity-bearing acceptance is claimed
  while P1 is pending.
- **Limits:** The actual Bundle/Keychain/key-proof observations are **NOT RUN**;
  P1 remains an owner decision.

### CE-011 context-code adjudication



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


## E3-008-CE-012 — Omitted-group Keychain observation stays native NOT RUN

- **Refs:** v3 §6.4.3; E3-028; E3-008-012; `N-001`.
- **Layer/profile:** L2–L4 iOS native Keychain observation only.
- **Actions:** On the active full app, attempt an identity read with
  `kSecAttrAccessGroup` omitted; separately use the explicit group and observe
  success, `errSecItemNotFound`, `errSecMissingEntitlement` and mismatched
  `agrp`/value. Do not create a probe or modify the marker.
- **Expected:** The omitted-group read is ambiguous and cannot be a positive
  identity observation; it is `REFUSE_NATIVE_OBSERVATION_UNAVAILABLE` at the
  decision layer and remains native **NOT RUN**. Explicit-group success is the
  only positive path, still gated by key proof and P1. `errSecItemNotFound` is
  unresolved; read-time `errSecMissingEntitlement` is unresolved; group/value
  mismatch is `REFUSE_KEYCHAIN_SCOPE`. No common observation API is invented.
- **Limits:** Native Keychain behaviour and entitlement enforcement are **NOT
  RUN**.

## E3-008-CE-013 — v3 bytes, canonical forty-two and signed framing are preserved

- **Refs:** v3 `manifest.json`/`manifest.sha256`; `canonical42`; `preserved_v3`.
- **Layer/profile:** L0 preservation check.
- **Actions:** Recompute the twelve v3 file hashes and manifest hash; rebuild the
  five legacy canonical vectors, nineteen V2 targets, six V2 preparations and
  six signed-body/six signed-envelope vectors from the public declaration and
  target grammar; compare lengths and SHA-256.
- **Expected:** All 42 canonical vectors match; legacy bytes remain 168/1,043/
  1,116/1,190/1,262; V2 full-framed signing boundary unchanged; v3 manifest
  hash `d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`;
  P1 `PENDING_LEAD_OWNER_CONFIRMATION`; no v3 byte edited.
- **Limits:** Hash reconstruction is static; signatures are synthetic DATA and
  never claimed authorized.

## E3-008-CE-014 — DATA cannot acquire native authority; no invented observation API

- **Refs:** OWNER-DIRECTIVE; OWNER-MASTER-AUTHORITY; v3 §7/§9/§10;
  `native_observations`.
- **Layer/profile:** L0/L1 no-authority and observation-limit check; L2–L6
  separate native/owner campaigns.
- **Actions:** Supply a valid target/preparation/envelope, a valid macOS
  signing identifier, a valid iOS look-alike target and synthetic signatures to
  the common DATA paths. Attempt to make a parser open/create a Keychain item,
  token, file, namespace or storage handle; attempt to convert a match into
  employee/device/Master/SDK authority.
- **Expected:** DATA parse/match/framing only returns bytes and a decision; it
  acquires no native authority, creates no key/item/file/session, and grants no
  Master/employee/device/SDK/Room authority. The omitted-group Keychain fact is
  native-only and **NOT RUN**, not a new common API. Refusals preserve keys,
  history, operation IDs, actors, committed results and pending evidence with
  **0** new business effects.
- **Limits:** This is a contract oracle, not an execution result. Native,
  installed, device and owner acceptance remain **NOT RUN**.
