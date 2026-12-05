# Installed application/service identity signing errata v2

**Status:** frozen **ERRATUM PROPOSAL**, **NOT RUN** at every runtime, native,
device, signature-verification and trust layer. **P1 remains
`PENDING_LEAD_OWNER_CONFIRMATION`.**
**Erratum of:** `foundation-installed-application-identity-v3` (preserved
read-only; manifest SHA-256
`d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`).
**Scope:** the 78 literal `v2.signed_body` / `v2.signed_envelope` mutation rows
of the preserved v3 packet, plus independent full-framed negative controls.
This is a public DATA/requirements adjudication, not application source review,
implementation, native evidence or contract acceptance.

## 1. Targeted question

The v3 contract states that `bodyBytes` in `signed-body/v2` and
`signed-document/v2` is the **entire framed** `native-preparation/v2` record
`Q`, not the post-framing body (CONTRACT v3 §5.5; cases 019 and 020). It also
freezes 308 mutations, of which 78 are signed-body/signed-envelope rows, each
declaring a `base`, a single change, `mutated_length`, `mutated_sha256` and an
expected refusal code.

The targeted question is:

> Do all literal `v2.signed_body` / `v2.signed_envelope` mutations derive from
> their declared canonical parent full-framed `native-preparation/v2` record
> under one specified mutation, with exact bytes/length/SHA-256 and a
> requirement-derived refusal code?

This erratum answers **no for 54 of 78 rows** and provides a minimal additive
correction. It does not alter v3, the canonical 42 vectors, the target or
preparation profiles, native profiles, legacy bytes, trust policy or P1.

## 2. Adjudication result

### 2.1 The defect

For **54** of the 78 rows, the frozen v3 input was reconstructed from a signed
artifact whose `field(Q)` was the **post-framing** preparation body, not the
canonical full-framed record. The remaining **24** rows (`*-BODYONLY` and
`*-EMPTY`) are byte-consistent with a one-field body change. The 12 signed-body
rows already reference a canonical `V2-BODY-*` ID; the 12 envelope rows needed
their implicit `V2-ENV-*` parent reference made explicit.

The proof is arithmetic and structural, independent of any application source:

- The canonical signed body/envelope lengths are 1,243–1,341 / 1,315–1,413
  bytes. The post-framing body is 73 bytes shorter than the full framed record:
  `string(profileId)` is 48 bytes for the v2 profile and
  `string(native-preparation/v2)` is 25 bytes.
- For every one of the 54 corrected rows, the frozen `mutated_length` is
  exactly `canonical_parent_length - 73 + delta`, where `delta` is the length
  change of the declared field. For example, `V2-SIGN-WIN-APP-TAG` declares
  `base: V2-BODY-WIN-APP` (1,254 bytes), `field: role_tag`, `value: OTHER`
  (40 → 5 characters). A one-field replacement must be 1,219 bytes; v3 froze
  1,146 bytes. `1,254 - 73 - 35 = 1,146`.
- An independent reconstruction of the frozen bytes with
  `field(Q) = post-framing body` reproduces all 78 v3 `mutated_sha256` values
  exactly. Reconstructing from the canonical full-framed parent reproduces the
  same bytes only for the 24 `BODYONLY`/`EMPTY` rows.
- Structural comparison of the frozen 54 inputs against their canonical parent
  shows **two** changed fields: the declared field plus `body`. A one-field
  negative must change exactly one field.

The canonical 6 signed-body and 6 signed-envelope vectors themselves are
correct: each embeds the entire framed preparation record, and the 6 canonical
preparation records are the declared parents. The defect is confined to the
mutation table and its validator base constructor.

### 2.2 Refusal-code consequences in the frozen rows

Correcting the parent changes the literal input, not the intended refusal
category. The expected codes remain the requirement-derived ones and are
unchanged in this erratum. However, the frozen multi-field inputs have these
consequences:

The code column records the consequence of the frozen multi-field input. The
"order-dependent" entries assume the conservative model in which profile,
domain and role are validated first (CONTRACT §10 names them) but the nested
`Q` is parsed before the signature-shape/trailing checks. CONTRACT §10's phrase
"before using any field" can be read to require full outer-field validation
before nested parsing, but the contract does not state that order explicitly.
The corrected inputs remove the dependency by making `Q` valid.

| Frozen row family | Count | One-field isolate? | Code status in the frozen input |
| --- | ---: | --- | --- |
| `*-SIG63`, `*-SIG65`, `*-SIGEMPTY` | 18 | No: body + signature | **Order-dependent.** CONTRACT §10 does not order signature-shape validation against nested `Q` parsing. A consumer that parses `Q` first returns `REFUSE_PROFILE_UNSUPPORTED`; outer-first returns `REFUSE_SIGNATURE_SHAPE`. |
| `*-TRAILING` (sign and envelope) | 12 | No: body + trailing | **Order-dependent.** Trailing-byte validation is not ordered against nested `Q` parsing. |
| `*-TAG` (sign and envelope) | 12 | No: body + role tag | Code stable under CONTRACT §10, which names `role` before using any field; the row is still not a one-field negative. |
| `*-DOMAIN` | 6 | No: body + domain | Code stable under CONTRACT §10, which names `domain`; the row is still not a one-field negative. |
| `*-PROFILE` | 6 | No: body + profile | Code stable because the outer profile is checked first; the inner body-only profile has the documented grammar-first caveat. The row is still not a one-field negative. |
| `*-BODYONLY` | 12 | Yes: body only | Code `REFUSE_PROFILE_UNSUPPORTED` is the v3 §5.5 declared expectation, but the post-framing body's leading framed string is two NUL bytes. A consumer that checks printable-ASCII before registered-profile equality can return `REFUSE_ENCODING`. See §5. |
| `*-EMPTY` | 12 | Yes: body only | Unambiguous `REFUSE_BODY_EMPTY`. |

The static validator counts **30** frozen rows whose expected code depends on
that stated model (18 signature + 12 trailing). This count is a property of the
frozen multi-field inputs; the corrected single-field rows are order-independent.

### 2.3 Declared parent reference

The v3 envelope mutations declare `base: V2-ENV-<slug>`, but v3's
`v2.signed_envelope` vector group lists the six `V2-BODY-<slug>` objects; there
is no `V2-ENV-<slug>` object ID in the canonical inventory. The envelope is
stored as a field of the signed-body vector. The v3 validator resolves this by
an implicit `V2-ENV-*` → `V2-BODY-*` alias, so the declared parent is not
resolvable from the frozen DATA alone.

This erratum defines the six `V2-ENV-<slug>` parent records explicitly in
[vectors.json](vectors.json) and [pins.json](pins.json), with their full bytes
and hashes. Stable mutation IDs are retained.

## 3. What this erratum adds

- **54 corrected mutation inputs.** Each is rebuilt from the declared canonical
  full-framed parent by exactly one specified change. Stable IDs; explicit
  old → new length/SHA-256 map; old bytes preserved in `vectors.json`; full
  corrected bytes and hashes included.
- **24 retained mutation inputs.** Bytes unchanged; the one declared change is
  `body`; the parent reference is made explicit. Old and new hashes are equal.
- **10 independent full-framed controls** using valid boundary preparations
  derived from the accepted v3 boundary targets
  (`V2-TARGET-WIN-APP-MIN`, `V2-TARGET-MAC-SVC-MAX`, `V2-TARGET-IOS-MAX`):
  two role, two signature, two trailing, two empty and two body-only controls.
  These are new IDs. The two empty-body controls share bytes with retained empty rows because empty-body encoding is parent-independent; they do not add distinct byte coverage.
- **Explicit canonical parents.** Six preparation records, six signed bodies
  and six signed envelopes, with full bytes and SHA-256.
- **Pins.** All 12 v3 files, the v3 manifest and manifest.sha256, the 42
  canonical vectors, the legacy bytes and the three boundary parents.
- **Independent validator.** Standard library only; reads v3 read-only; verifies
  pins, the canonical 42, the 78 old/new rows and the 10 controls; proves
  one-field vs two-field structure; evaluates codes under the stated orders.
- **Exact old-to-new matrix** in [corrections.md](corrections.md).

No v3 byte is modified. The canonical 42 vectors, target/preparation grammar,
Windows/macOS/iOS/Android profiles, native obligations, legacy Android bytes,
trust policies and P1 are untouched. The v1/v2/v3 packets remain the historical
record.

## 4. Pins and preservation boundary

- v3 manifest SHA-256:
  `d0ca056f7104892a6b9ed47e76aab2c7d8adfda85e936785f2b45869d9a7c7d4`.
- v3 has 12 files: the 10 manifest files plus `manifest.json` and
  `manifest.sha256`. All 12 are pinned by bytes and SHA-256 in `pins.json`.
- Canonical 42: 5 legacy + 19 targets + 6 preparations + 6 signed bodies +
  6 signed envelopes. The validator reconstructs all 42 and compares them to
  the v3 vectors.
- Legacy target/body/record/signing/envelope bytes remain
  168/1,043/1,116/1,190/1,262 bytes with the v3 hashes. They are not touched.
- P1 remains `PENDING_LEAD_OWNER_CONFIRMATION`; the erratum does not choose it.
- The v3 packet's own static validator may continue to pass, because that
  validator reconstructs mutations from the same body-only template. A v3
  static pass is not evidence for this erratum.

## 5. Ambiguity register (no accepting fallback)

1. **Body-only code.** The post-framing body begins with
   `int(formatVersion) = 2`, so a framed read sees a 2-byte profile value of
   `00 00`. CONTRACT §5.5 declares the body-only negative
   `REFUSE_PROFILE_UNSUPPORTED`; CONTRACT §2 also requires profile/domain
   strings to be printable ASCII without controls. The contract does not state
   whether registered-profile equality or profile-string printability is
   checked first. The errata keeps the v3 declared code
   `REFUSE_PROFILE_UNSUPPORTED` for the frozen vector and records that a
   profile-grammar-first consumer can honestly return `REFUSE_ENCODING`. Both
   are refusals; neither is an accepting fallback. A consumer must not accept
   the body-only input under either order. A grammar-valid wrong-profile
   control (`V2-ENV-*-PROFILE`) is also present, so the wrong-profile refusal
   is proven independently of the NUL case.
2. **Signature/trailing order.** CONTRACT §10 names profile, domain, version,
   target kind, role and exact field grammar before using any field. It does
   not order signature-shape or trailing-byte checks against parsing the
   nested `Q`. The corrected inputs remove this dependency by making `Q`
   valid, so the only invalid field is the signature or the trailing byte.
3. **Old bytes.** The 54 old inputs are preserved as historical DATA, not as
   accepted or compatible variants. They are not a wire format and must never
   be accepted as v3 signed bodies/envelopes.
4. **No new authority.** A parsed target/preparation/envelope remains DATA. It
   does not grant native context, signer trust, key custody, Room authority,
   employee identity, device admission or SDK peer identity.

## 6. Assertions and expected results

| ID | Assertion | Expected |
| --- | --- | --- |
| A1 | The 12 canonical signed-body/envelope parents embed the full framed preparation record. | Reconstructed bytes/lengths/hashes equal v3. |
| A2 | Each corrected row is the canonical parent plus exactly one declared field change. | One changed outer field; new bytes/length/hash match `vectors.json`. |
| A3 | Each of the 54 old rows for a corrected mutation is the canonical parent plus two changes: the declared field and the body. | Old bytes/length/hash equal the v3 frozen values. |
| A4 | Each retained row is the canonical parent plus one body change. | Old = new; one changed field. |
| A5 | Expected refusal codes are evaluated under both stated orders. | Corrected/retained rows return the frozen code under both; no accept. |
| A6 | The 10 controls use valid boundary parents and one specified change. | Each refuses with its category code; body-only has the §5 caveat. |
| A7 | v3 bytes and the canonical 42 are unchanged. | 12-file pin and 42 reconstructions match. |
| A8 | P1 and runtime/native/signature layers are unchanged. | P1 pending; all runtime/native/signature results `NOT_RUN`. |

**Acceptance:** the static validator passes; a fresh independent review of this
erratum and the defect evidence is required before any wiring; no erratum row is
a production test result or a contract acceptance. The v3 packet remains frozen
until the lead decides how to adopt this additive erratum.

## 7. Reproduction

From this directory:

```sh
python3 validate.py --v3-dir <path-to-preserved-v3-proposal-directory>
```

The validator performs no production imports, Gradle, application, native,
device, emulator, signature-verification or network execution. It requires the
v3 directory only to read the pinned DATA. The exact environment and actual
result are recorded in [actual-static-result.json](actual-static-result.json).

## 8. Limits

- Design-only: no application source, tests, diffs, results, audits or
  implementation reviews were read.
- No runtime, native, device, emulator, simulator, Keychain, code-signing,
  certificate-trust or signature verification was performed.
- A static DATA pass is not contract acceptance, security acceptance, native
  evidence, owner acceptance or product readiness.
- The errata does not expand platform/native/key/SDK scope or design a new
  production API. It corrects literal mutation bases and adds independent
  negative controls only.


## 8. V2 machine-readable refusal oracle

This version corrects the independently identified B-01 coherence gap in v1.
It retains every input byte, operation, stable ID and v3 reference `expected` code.
The complete rejected nine-file v1 packet is pinned in `parent-pins.json`.

For every active mutation use `new.bytes_hex` and require the returned code to
belong to `accepted_codes`. For controls use `bytes_hex` and `accepted_codes`.
`expected` preserves the historical v3 reference code; it is **not** the sole
acceptance assertion. Every allowed result is a refusal. Twelve active body-only
rows and two body-only controls allow exactly `REFUSE_PROFILE_UNSUPPORTED` or
`REFUSE_ENCODING`, the alternatives already specified by independent v1 design
and its whole-contract review. All other active rows/controls have one allowed
code. No accepting fallback or caller-controlled policy is added.

Both `old.codes` and `new.codes` record `outer_first`, `nested_first`, and
`grammar_first`. Historical `old` rows are diagnostic metadata, not executable
acceptance fixtures. There are 54 corrected historical inputs containing an
incidental body-only error, 12 retained active body-only rows, and 30 historical
rows with the separate outer-first versus nested-first difference. Those counts
measure different properties and must not be combined. The recorded grammar-first
model is diagnostic and does not prescribe a new production validation order.

Run `python3 validate.py --v3-dir <preserved-v3> --v1-dir <preserved-v1>` from
any directory. The validator reconstructs DATA for this exact bounded packet.
Its inherited target grammar is not a general conformance oracle: publisher-ID
alphabet, canonical SID/range checks, generic branch bounds and unrelated
profile-printability precedence require their owning contract checks. Static
valid parsing is labeled `PARSED_VALID_DATA`; it grants no native identity,
cryptographic verification, key custody or Master authority.

`actual-static-result.json` is included in the content manifest. Its report
contains no hash of the manifest that hashes it, avoiding self-reference.
All runtime, native, signature, trust and owner layers remain NOT RUN; P1 pending.
