# Received no-admission retirement response

Bounded local behavior for #13/#52; supplemental to the original approval and
unknown-outcome requirements. This does not change permanent retirement,
replacement authorization, business recovery or the original frozen scenarios.

## Observable requirements

1. Before handing an explicit retirement request to the Master, the client durably
   records a fresh invocation identity, bound to the selected approval, original
   business operation, exact unapproved command and confirmed preview. A repeated
   tap while that invocation is unresolved performs lookup, not another dispatch.
2. A separate received no-admission response may report only that this invocation
   was not accepted by the endpoint and cannot execute later. It is not an approval
   receipt, current usability determination, permanent retirement, expiry finding,
   proof of business absence or replacement authorization.
3. Only the exact matching response may durably finish that pending invocation.
   Preserve the original input, actor/session/drawer, issuance receipt, confirmation
   and prior retirement history. A stale, duplicate, mismatched or older-cycle
   response cannot release a newer pending invocation. Older unresolved records
   without an invocation identity have no accepting compatibility default. A
   response from a different invocation cannot finish the waiting invocation even
   when its supplied coordinates are equal. Coordinate equality alone is not a
   replay fence; a transport must not silently resend this request and then treat
   a later rejected copy as proof that an earlier accepted copy cannot execute.
4. After that durable completion the UI identifies the request as not accepted and
   offers only a separate explicit retirement retry or status lookup. It must not
   automatically retry, reissue, start replacement or submit business. Retirement
   retry starts a fresh invocation with ordinary current Master checks. This state
   does not itself authorize ordinary business submission.
5. Generic denial, busy, unavailable, storage uncertainty, transport failure,
   cancellation, lost replies and lookup absence are not no-admission evidence.
   Accepted work survives caller cancellation. An observed unconsumed issuance
   receipt does not fence a pending retirement. These cases remain unresolved and
   lookup-only. A post-commit release failure must never become no-admission.
6. Failed local persistence of the received completion leaves the saved invocation
   unresolved. A retired local presentation cannot erase witnessed terminal
   evidence or authorize a stale callback to change another operation.
7. Permanent retirement/consumption still resolve through their existing exact
   authoritative receipts. Only permanent retirement plus the existing Master
   noncommit checks can permit a separate replacement ceremony. No client state
   change grants REQUEST, APPROVE or PERFORM authority.

## Explicit remaining limitation

This increment covers an actually received response before queue admission only.
Recovery of a lost negative response requires a genuinely durable per-invocation
terminal disposition and late-execution fence; it is not supplied by a request ID,
unconsumed receipt or current absence. Do not report that broader gap as complete.

## Requirement references

- `requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: stable operation
  identity, client pending records, one durable result and recovery.
- `requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`: current authority,
  bound approvals and original-operation recovery.
- `requirements/original/POS_TEST_AND_QUALITY_PLAN.md`: retry, uncertainty,
  persistence, restart, security and navigation verification.
- `requirements/OWNER-MASTER-AUTHORITY.md` and
  `requirements/OWNER-DEVICE-VERIFICATION.md`: authoritative Master and separate
  device acceptance. Central implementation and verification remain held.
