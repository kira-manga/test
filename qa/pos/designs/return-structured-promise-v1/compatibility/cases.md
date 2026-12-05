# Frozen model compatibility cases v1

Status of every case: `NOT RUN`. Layer: L0/L1 model and codec only. Network and
failure profiles: not applicable to these pure byte/digest oracles. Run on the
available shared JVM/native targets; one target's outcome establishes only that
target's model behavior. No native authority, signed-host, persistence, quote
transaction, restart or platform-acceptance PASS follows from these cases.

Inputs and exact expected outputs are in [goldens.json](goldens.json). Base roles
come from the preserved original v1 fixture. The high revision comes from its
frozen `F-REVISION-JS-PRECISION` value. No application source or current production
output was used to derive a golden.

## Assertions common to all four cases

1. Construct/read the original model using the vector's unchanged identity,
   category, bilingual terms, revision string and specified/absent extension.
   Canonical emitted UTF-8 JSON must equal `expectedPromiseJson` byte for byte,
   including member order, literal Arabic, exact spaces inside terms, scalar
   spelling and absence of a trailing newline.
2. Calculate the promise digest over `domainPrefix` UTF-8 bytes plus those exact
   canonical original-promise bytes. The result must equal
   `expectedPromiseDigest`, exactly 64 lowercase hexadecimal characters. The
   prefix ends in exactly one LF. The promise bytes have no added newline.
3. Derive the captured model descriptor from that same original. Its emitted
   UTF-8 JSON must equal `expectedDescriptorJson` byte for byte. Identity,
   revision, category, digest and any specified days must match the same
   original; no terms or scope IDs are added to the descriptor.
4. Decode model output where the public model reader is available and verify
   revision as a string retaining every digit. Specified periods retain integer
   values; absent extension members remain unspecified. A round trip must retain
   the same canonical model bytes and expected digest.
5. Producing/reading these model values creates no sale, claim, return,
   entitlement consumption, stock, tender, refund, drawer movement, customer
   balance, physical action or signature. There is no permission or authority
   claim from a syntactically valid digest.

The exact member/scalar/escaping/domain boundary comes from
`LOCAL-RETAIL-RETURN-PROMISE.md` lines 7–32. The wider verification limitation
comes from its lines 34–37. Original requirement mapping is company-policy §5:80,
blueprint §2.1:31–34 and §10:389–393, and RET-13:111. This is partial
model-compatibility coverage of those requirements.

| Stable case ID | Golden vector/input | Exact distinguishing expectation |
| --- | --- | --- |
| RSP-MC-V1-01 | `G-LITERAL-R5`; `F-BASE`, revision `"5"`, all new periods absent | Promise has exactly five base members; descriptor has exactly four base members. Neither has a new period/null member. Exact original literal-only model bytes and domain digest match the golden. No period is inferred from literal terms or category. |
| RSP-MC-V1-02 | `G-EXPLICIT-R5`; `F-BASE`, revision `"5"`, `45`/`60`/`3` | Promise has exactly eight members; descriptor has exactly seven, with specified day members appended after the respective base members. Both retain exact integer `45`/`60`/`3`. Digest matches the full extended original bytes and differs from `G-LITERAL-R5`'s expected digest. |
| RSP-MC-V1-03 | `G-LITERAL-RJS`; same base values, revision `"9007199254740993"`, all new periods absent | Promise and descriptor preserve all 16 revision digits as a quoted JSON string. Literal-only member counts/omission remain unchanged. Exact model bytes and domain digest match this revision's separate golden. |
| RSP-MC-V1-04 | `G-EXPLICIT-RJS`; same base values, revision `"9007199254740993"`, `45`/`60`/`3` | Revision remains the exact quoted string while each day remains an integer. Exact extended promise/descriptor bytes and domain digest match the golden. Digest differs from both the same-revision literal-only golden and revision-5 explicit golden. |

An executor records actual codec paths, tested revision, target and results
separately. `NOT RUN`, `UNBOUND`, failed or blocked wider layers are not PASS.
Any specification correction requires a separate independent version and freeze;
the original v1 design and this frozen profile remain preserved.
