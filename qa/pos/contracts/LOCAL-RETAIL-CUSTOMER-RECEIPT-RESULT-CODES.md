# Counter receipt — public result-code binding

This clarifies the existing version1 command/result contract; it introduces no
new business behavior or authority. It applies equally to single-portion and
multi-portion application forms.

- Applied receipt result: the recorded envelope has `committed = true` and exact
  code `committed`, together with the documented matching Applied payload.
- Durable ordinary receipt refusal: the recorded envelope has `committed = false`
  and exact code `sales.customer_receipt.refused`, together with its Refused payload.
- A committed flag or code alone does not establish receipt success. Original
  operation/actor, sale, head revision, observed time/Cairo zone and recordedAt
  must satisfy the existing result contract. Mismatches remain unavailable and
  never show successful receipt.

These literals describe the existing public envelope produced by the atomic
command service. Transport, permission, cancellation and unknown-outcome failures
are not converted into durable receipt refusal or success.
