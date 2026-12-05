# Signing errata cases

**Status:** frozen static DATA cases. Every runtime, native, device, signature
and trust execution is **NOT RUN**. These cases adjudicate and correct the v3
`v2.signed_body` / `v2.signed_envelope` mutation rows; they do not add a
production workflow, API, key profile or native obligation.

The case IDs are new (`E3-008-SE-*`) so the v3 case IDs remain frozen. Vectors
are in [vectors.json](vectors.json); the exact old-to-new map is in
[corrections.md](corrections.md). All paths and IDs are DATA labels.

## E3-008-SE-001 — Canonical full-framed parents and v3 preservation

- **Refs:** CONTRACT v3 §1.3, §5.4, §5.5; cases v3 002 and 020; supplied
  legacy declaration via the v2 correction brief.
- **Layer:** L0 static DATA; no native layer.
- **Vectors:** `canonical_parents.preparations`, `.signed_bodies`,
  `.signed_envelopes`, `v3_pin`.
- **Actions:** Reconstruct the six canonical `native-preparation/v2` records
  from the public grammar and the frozen common/identity data. Reconstruct
  each signed body and envelope with `field(Q)` equal to the entire framed
  record. Compare to the v3 canonical `signed_body`/`signed_envelope` bytes and
  to the six v3 preparation vectors. Verify all 12 v3 files and the canonical
  42.
- **Expected:** Exact equality of bytes, lengths and SHA-256 for 6 preparations,
  6 signed bodies and 6 envelopes; 42 canonical vectors reconstructed; 12-file
  v3 pin matches; P1 still pending. No v3 byte changes.
- **Limits:** Static DATA only; no signature verification.

## E3-008-SE-002 — Corrected role and trailing rows on the full-framed parent

- **Refs:** CONTRACT v3 §2, §5.5, §9, §10; v3 cases 019/020.
- **Layer:** L0 parser/static; runtime NOT RUN.
- **Vectors:** the 12 `*-TAG` rows (6 signed-body + 6 envelope) and the 12
  `*-TRAILING` rows (6 + 6); `mutations`.
- **Actions:** Start from each canonical signed body or envelope. Change only
  `role_tag` to `OTHER`, or append exactly one `0x00`. Present each input to
  the independent parser under both stated validation orders.
- **Expected:** `REFUSE_ROLE` for every tag row and `REFUSE_TRAILING` for every
  trailing row, under both orders. The corrected input changes exactly one
  outer field. No accept and no fallback to a body-only shape.
- **Limits:** The old v3 inputs for these rows changed two fields and are
  historical only; they are not accepted variants.

## E3-008-SE-003 — Corrected signature, profile and domain rows

- **Refs:** CONTRACT v3 §2, §5.5, §9, §10; v3 cases 019/020.
- **Layer:** L0 parser/static; signature verification NOT RUN.
- **Vectors:** the 18 `V2-ENV-*-SIG*` rows, 6 `V2-ENV-*-PROFILE` rows and
  6 `V2-ENV-*-DOMAIN` rows; `mutations`.
- **Actions:** Start from each canonical envelope. Replace only the 64-byte
  signature with 63, 65 or zero bytes; replace only the outer profile with the
  v1 profile; or replace only the outer domain with `signed-document/v1`.
- **Expected:** `REFUSE_SIGNATURE_SHAPE` for every signature-shape row,
  `REFUSE_PROFILE_UNSUPPORTED` for every profile row and `REFUSE_DOMAIN` for
  every domain row, under both orders. Exactly one outer field changes.
  Synthetic signatures remain DATA-only; no cryptographic verification is
  claimed.
- **Limits:** The old v3 inputs also had an invalid body; their frozen codes
  required an unstated signature/trailing order for the 30 affected rows. The
  corrected rows remove that dependency.

## E3-008-SE-004 — Retained body-only and empty rows; profile-precedence caveat

- **Refs:** CONTRACT v3 §2, §5.5, §10; v3 cases 019/020.
- **Layer:** L0 parser/static; runtime NOT RUN.
- **Vectors:** the 12 `*-BODYONLY` and 12 `*-EMPTY` rows; `controls` body-only
  and empty controls.
- **Actions:** Replace the body field of a canonical signed body/envelope with
  the declared post-framing body, or with empty bytes. For the body-only case,
  also evaluate a profile-grammar-first parser to expose the NUL-profile
  ambiguity.
- **Expected:** Body-only rows refuse; the frozen v3 code is
  `REFUSE_PROFILE_UNSUPPORTED`; a profile-grammar-first consumer returns
  `REFUSE_ENCODING`. Both are refusals; neither is an accepting fallback. Empty
  rows are `REFUSE_BODY_EMPTY`. The one change is `body`.
- **Limits:** The body-only input is deliberately not a framed preparation
  record. The code ambiguity is recorded, not hidden. A grammar-valid
  wrong-profile control (`*-PROFILE`) is separate.

## E3-008-SE-005 — Independent full-framed controls with valid boundary parents

- **Refs:** CONTRACT v3 §2, §5.5, §9; v3 AUMID boundary vectors.
- **Layer:** L0 parser/static; runtime NOT RUN.
- **Vectors:** `controls`; boundary parents `ERR-PARENT-WIN-APP-MIN`,
  `ERR-PARENT-MAC-SVC-MAX`, `ERR-PARENT-IOS-MAX`.
- **Actions:** Build three valid full-framed boundary parents from the v3
  accepted boundary targets. Apply one change per control: wrong role
  (`OTHER`, `NOT_THE_ROLE`), empty/65-byte signature, two/three trailing bytes,
  empty body, or post-framing body.
- **Expected:** Two role controls `REFUSE_ROLE`; two signature controls
  `REFUSE_SIGNATURE_SHAPE`; two trailing controls `REFUSE_TRAILING`; two empty
  controls `REFUSE_BODY_EMPTY`; two body-only controls refuse, with the
  `REFUSE_PROFILE_UNSUPPORTED`/`REFUSE_ENCODING` caveat. Each control changes
  exactly one field (or appends trailing bytes) relative to a valid parent.
- **Limits:** Boundary parents are valid V2 preparations, not new canonical
  vectors and not native evidence. The iOS target remains subject to P1 for
  identity-bearing acceptance; parsing a signed DATA record does not accept it.

## E3-008-SE-006 — Defect reproduction and old-to-new adjudication

- **Refs:** CONTRACT v3 §5.5; v3 cases 019/020; v3 `vectors.json.mutations`.
- **Layer:** L0 static DATA; no runtime.
- **Vectors:** all 78 `mutations`; `v3_pin`; `corrections.md`.
- **Actions:** For every v3 signed mutation, reconstruct the old input from the
  declared body-only template and the declared change; compare to the v3
  `mutated_length`/`mutated_sha256`. Reconstruct the new input from the
  canonical full-framed parent and the same declared change. Compare structural
  changed fields and evaluate the expected code under the stated orders.
- **Expected:** All 78 old hashes match v3 exactly; 54 old inputs change two
  fields (`body` plus the declared field) and 54 corrected inputs change one;
  24 retained inputs change one (`body`) and have old = new. Thirty old rows
  have order-dependent codes (18 signature + 12 trailing); the corrected rows
  do not. No accept.
- **Limits:** This case proves the literal DATA inconsistency and the minimal
  correction. It does not prove any production parser behavior.

## Case index

| Case | Topic | Static status |
| --- | --- | --- |
| `E3-008-SE-001` | canonical parents / v3 preservation | frozen; checker PASS |
| `E3-008-SE-002` | corrected role/trailing | frozen; checker PASS |
| `E3-008-SE-003` | corrected signature/profile/domain | frozen; checker PASS |
| `E3-008-SE-004` | retained body-only/empty + caveat | frozen; checker PASS |
| `E3-008-SE-005` | independent boundary-parent controls | frozen; checker PASS |
| `E3-008-SE-006` | defect reproduction / old-to-new | frozen; checker PASS |

`Checker PASS` means the static DATA assertions in this packet hold. It is not
runtime, native, signature, security, contract or owner acceptance.


### V2 oracle binding for all six existing cases

All E3-008-SE-* IDs and input bytes are retained. In SE-002/003/004/005
assert membership in each active row/control `accepted_codes`; `expected` is
the preserved v3 reference, not a sole-code assertion. SE-004 has exactly twelve
active two-refusal rows; SE-005 has two. Historical SE-006 `old.codes` records
three diagnostic models, including grammar-first; no historical row earns
production coverage. All cases remain NOT_RUN.
