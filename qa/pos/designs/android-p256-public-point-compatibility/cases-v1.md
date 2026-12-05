# Android P256 public-point adapter cases — version 1

Status: **FROZEN v1; NOT RUN**. References and runtime limits are in
[README.md](README.md). All byte inputs and numeric oracles are literal values in
[fixtures-v1.json](fixtures-v1.json).

## Shared procedure and assertions

Layer: focused production public-point decoder adapter/unit regression, with
native API24 and API31+ execution recorded independently. Network: absent; no WAN,
central service, enrollment or live account is needed. Fault profile: deterministic
input validation and signature mismatches only. A host/JVM execution is a separate
adapter result. Stable variant IDs are `<case>/<fixture-or-signature-variant>`.

Use each fixture's literal octets, including every leading zero, as input. Inspect
the returned key through its public crypto observation and use it directly in the
signature case. Do not rebuild an expected key through the decoder under test.
Compare integers with the independently frozen hex values interpreted unsigned;
compare re-observed SEC1 coordinates as two 32-byte values after prefix `04`.
An optional name/OID or successful signature alone cannot substitute for parameter
comparison. Required mathematical parameters are the prime field `p`, `a`, `b`,
both generator coordinates, subgroup order `n` and cofactor `h`; field size is 256.

Each decode attempt is independent. A rejection returns no usable key and issues
no signature or authorized state operation. Valid and rejected decode/verify calls
leave the caller's input octets unchanged and do not mutate an existing key,
identity or persisted format. Where the unit boundary has no durable/native-key
observation, record that limit and retain the linked frozen native obligations.
Error class/text is not an oracle; explicit rejection is the required outcome.

## P256-U01 — exact finite point and full secp256r1 parameters

- **Fixtures/variants:** F-G, F-NEG-G, F-4G, F-ZERO-X-FINITE and F-43G (5).
- **Action:** Decode each literal point. Observe finite affine coordinates and all
  public EC parameters, and reconstruct the fixed-width coordinate octets for
  comparison with that fixture.
- **Exact expected:** `DECODED_EXACT` for all five. x/y equal that fixture exactly;
  field type is prime, field size 256, and p/a/b/Gx/Gy/n/h equal `domain` exactly.
  F-NEG-G retains its high-bit y; F-4G retains both high-bit coordinates; F-43G
  retains its leading-zero y. F-ZERO-X-FINITE is finite and accepted, with all 32
  zero x octets retained. No point is changed to G, its negative, infinity or a
  different curve. Shared input/no-state assertions apply.
- **Anchors:** C; A bullets 1, 4, 6, 10; E1 §§2.3.3–2.3.4; E2 §2.4.2;
  Q-SEC-01/07/10. Native linkage: AC24-N02/N07/N15.

## P256-U02 — SHA256withECDSA known-answer interoperation

- **Fixtures/variants:** the five literal `ecdsa.variants`: V-LOW-S, V-HIGH-S,
  V-CHANGED-MESSAGE, V-CHANGED-SIGNATURE and V-WRONG-PUBLIC-KEY (5).
- **Action:** Decode the indicated F-G or F-4G point through the production
  boundary. Initialize `SHA256withECDSA` verification with that returned key,
  pass the exact message octets and verify the exact DER signature. Feed the
  message, not the already hashed digest, to `SHA256withECDSA`.
- **Exact expected:** V-LOW-S = true; V-HIGH-S = true;
  V-CHANGED-MESSAGE = false; V-CHANGED-SIGNATURE = false;
  V-WRONG-PUBLIC-KEY = false. Both valid signatures represent the same mathematical
  ECDSA signature up to s -> n-s; both are valid. The changed signature remains
  well-formed DER, so the expected mismatch is Boolean false. Returned keys retain
  the U01 coordinate/parameter assertions. No private key import/export or native
  identity generation is part of this known-answer fixture.
- **Anchors:** C; A bullets 1–4, 10; E1 §4.1.4; Q-SEC-01/10.
  Native linkage: AC24-N02.

## P256-U03 — exact length rejects truncation and suffixes

- **Fixtures/variants:** F-LEN-EMPTY (0 bytes), F-LEN-SHORT (64),
  F-LEN-LONG (66) (3).
- **Action:** Decode each literal byte array once. Follow each rejection with an
  independent F-G control through the same decoder boundary.
- **Exact expected:** Each malformed input = `REJECT`. No implicit padding,
  trailing-byte disregard, truncation or partial key succeeds. Each independent
  F-G control remains `DECODED_EXACT` with U01 parameters. Shared assertions apply.
- **Anchors:** C; E1 §§2.3.3–2.3.4; A bullet 4; Q-SEC-07.

## P256-U04 — only uncompressed SEC1 encoding is accepted

- **Fixtures/variants:** F-ENC-RAW (64-byte coordinates with no header),
  F-ENC-COMPRESSED (correct 33-byte compressed G), F-ENC-HYBRID (correct-parity
  65-byte hybrid G) and F-ENC-UNDEFINED (65 bytes, header 05) (4).
- **Action:** Decode each literal byte array.
- **Exact expected:** All = `REJECT`. Being a valid point in compressed/hybrid
  encoding does not satisfy the required uncompressed format. No header inference
  or alternative decoding returns a key. Shared assertions apply.
- **Anchors:** C; E1 §§2.3.3–2.3.4; A bullet 4; Q-SEC-07.

## P256-U05 — coordinate bounds are checked without reducing input

- **Fixtures/variants:** F-RANGE-X-P, F-RANGE-X-MAX, F-RANGE-Y-P and
  F-RANGE-Y-MAX (4).
- **Action:** Decode each literal 65-byte uncompressed representation.
- **Exact expected:** All = `REJECT`. Coordinates equal to p or to 2^256-1 are
  outside the field. In F-RANGE-X-P, reducing x modulo p would yield the valid
  F-ZERO-X-FINITE point; that outcome is specifically forbidden. Signed parsing,
  modular normalization, wrapping or clamping cannot make any fixture succeed.
  Shared assertions apply.
- **Anchors:** C; E1 §§2.3.4, 3.2.2.1; E2 §2.4.2; Q-SEC-01/07/10.

## P256-U06 — infinity and in-range off-curve points reject

- **Fixtures/variants:** F-INFINITY-SEC1, F-INFINITY-PADDED, F-CURVE-ZERO
  and F-CURVE-ALTERED (4).
- **Action:** Decode each literal input. F-INFINITY-SEC1 is standard infinity
  encoding 00; F-INFINITY-PADDED is its invalid zero-padded 65-byte form.
  F-CURVE-ZERO is uncompressed (0,0); F-CURVE-ALTERED changes only G's y by +1.
- **Exact expected:** All = `REJECT`, with no finite key or infinity placeholder.
  The two prefix-04 points have in-range coordinates but fail the curve equation.
  F-CURVE-ZERO has residual -b mod p, and F-CURVE-ALTERED has residual 2*Gy+1
  mod p; the exact nonzero residues are in the rationale. Shared assertions apply.
- **Anchors:** C; E1 §§2.3.4, 3.2.2.1; E2 §2.4.2; Q-SEC-01/07/10.

## Freeze and remaining gaps

Six base cases; 25 primary variants per execution environment. U03's F-G controls
are assertions within its three variants, not additional independent case IDs.
There is no unresolved owner choice concerning these input/result oracles. Exact
entrypoints, parameter-observation access and runnable environment are executor
bindings and remain unproved here. Missing bindings stay BLOCKED/NOT RUN. Native
private-key nonexportability and original identity/wire/credential preservation
retain the exact existing AC24-N02/N07/N08/N15 obligations; no broader workflow
case is created by this design.
