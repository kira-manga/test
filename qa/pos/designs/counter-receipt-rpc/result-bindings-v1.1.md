# Counter receipt result-envelope binding — frozen v1.1 supplement

This supplements frozen v1 without changing its cases, fixtures, assertions or
expected business outcomes. Execution remains NOT_RUN. It resolves only the
previously unassigned public envelope literals.

Authority: [`LOCAL-RETAIL-CUSTOMER-RECEIPT-RESULT-CODES.md`](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT-RESULT-CODES.md),
“Counter receipt — public result-code binding,” bullets1–3 and final paragraph.
The binding expressly applies to command/result version1 and both single-portion
and multi-portion application forms.

| Recorded result | Exact envelope | Required matching payload |
| --- | --- | --- |
| Applied observation | `committed = true`, code `committed` | Existing documented Applied payload, satisfying original operation/actor, sale, head revision, observed time/Cairo and recordedAt contract |
| Durable ordinary receipt refusal | `committed = false`, code `sales.customer_receipt.refused` | Existing documented Refused payload |

The generic original `COMMITTED` outcome name is not the exact receipt envelope
code. Code/flag alone, case-altered code, wrong payload type, missing payload or
identity/provenance mismatch never shows successful receipt. Permission,
transport, cancellation and unknown-outcome failures retain their distinct
meaning; they are not converted into either recorded result.

The companion `result-bindings-v1.1.json` freezes ten focused envelope vectors.
Their primary existing oracle is CRRPC-V1-019. Apply this binding wherever the
following unchanged cases inspect a recorded Applied result:
015,016,020–028,031–032. The ordinary recorded-refusal binding also supports
017–018,021,025–026 where those variants yield a durable ordinary Refused result.
These are CRRPC-V1 IDs; it does not force pre-dispatch validation, authentication,
operation-identity conflicts or malformed transport failures into that result type.
ACK/result gating in028 and genuine workflow032 use the same exact success gate.
Original replay/recovery retains the original result/code; current authority and
all v1 no-effect/identity/durability oracles still apply independently.

CRRPC-V1-019's exact positive success-code prerequisite is now resolved by this
supplement. The stored/request byte-accounting and exact valid byte edges in
025–026, and the exact257-original refusal binding in026, remain unresolved.
The newly assigned document does not define those items. It does not establish
native custody, persistence, admitted RPC, upstream durability or any executed
integration/device outcome.

`freeze-manifest-v1.1.json` binds this document and companion vectors to the
unchanged v1 manifest. Retain both versions. No application execution, passing
POS result or altered v1 oracle is claimed.
