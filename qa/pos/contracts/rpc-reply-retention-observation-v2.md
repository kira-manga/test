# RPC reply retention and lifecycle — additive observation contract v2

This contract supports the independently versioned retention design authorized in
[the owner directive](../requirements/OWNER-RPC-RETENTION-ADDENDUM.md). It does not
replace, weaken, remove or skip any original frozen test or historical failure.
Transport-cache observations and durable POS operation recovery remain distinct.

## Eligible result and direct observation

- Use genuine official-SDK TCP communication. A completed retained result belongs
  to one Host incarnation, actual physical/session context and original wire request
  identity. Choose and record supported cache lifetime/capacity settings so the
  observation interval does not cross legitimate expiry or capacity eviction.
- A completed eligible reply whose application acceptance has not succeeded must
  remain recoverable as that same original reply within the required interval.
  Directly verify its exact typed content/bytes and identity, not solely equality
  of an aggregate shared-memory diagnostic.
- Same-original transport recovery uses the original live call's supported recovery
  route. Creating another call with a new wire identity is not retransmission.
  Recovering the retained reply must not invoke the business handler again.
- A temporarily denied initial Success disclosure may later recover through the
  same original call only after actual current access is permitted. Denial itself
  must disclose no protected reply and issue no substitute authority.

## Acceptance, acknowledgment and cleanup

- Hold application acceptance at an explicit barrier: no terminal Receipt may be
  accepted before actual required durable application retention completes.
  Cancellation, consumer failure or current-access denial must not promise durable
  acceptance or manufacture a terminal acknowledgment.
- An observed Receipt authorization attempt is distinct from successful protected
  application of that Receipt. Verify the exact result body remains retained when
  acknowledgment does not apply; verify its body is released after genuine applied
  acknowledgment, subject to actual remaining in-flight owners.
- Observe per-request actual cached-body ownership and release independently of
  unrelated allocations. Retained request metadata/tombstones are not retained
  result bodies. A global counter alone cannot attribute one result's cleanup.
- Concurrent distinct replies retain independent identities and lifecycles.
  Acknowledging one result cannot release another unacknowledged result. Shared
  temporary send allocations can change without changing either retained body.
- Read-only diagnostic observation of an unmodified official runtime may establish
  actual body/lease ownership and applied cleanup when public diagnostics cannot.
  It must not mutate fields, grant authority, substitute the transport, alter
  published SDK code or pin payloads to manufacture retention. Report instrumentation
  and its scheduling effects separately from ordinary uninstrumented execution.

## Reconnection, restart and authority

- A same-Host transport recovery must preserve original live call identity and
  genuine current authorization for the actual physical connection. Do not treat
  an explicit connection replacement that terminates calls as continuation.
- Host/process restart is not permission to reinvoke an uncertain financial action
  or to recreate an old transport capability. Recover a durably committed POS
  operation by its original business identity after fresh trusted authentication.
- Revocation, delivery loss and acknowledgment races retain the distinction between
  committed business result, protected disclosure, application durable retention
  and applied transport Receipt. No Client ACK grants Master authority.

## Discrepancy evidence

Keep the original shared-counter assertion and every actual outcome visible.
Separately record actual result-body ownership, the relevant temporary allocations,
their release and counter observation boundaries when testing the proposed counter
explanation. Arithmetic/source inference alone does not directly reproduce the
historical failure. A new passing lifecycle test alone does not resolve #88.

No additional cache expiry guarantee, replay API or latency SLA is invented here.
Unobservable or unsupported lifecycle variants remain explicit gaps until their
executor supplies genuine evidence, never inferred passes.
