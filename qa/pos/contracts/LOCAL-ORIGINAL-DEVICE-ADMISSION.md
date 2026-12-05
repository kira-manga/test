# Original local device admission

Scope: #49 → #16 → #3. This observable contract defines the first SDK-bound
one-new-device admission workflow; it is not an implementation or test-pass claim.
It supplements [native/SDK association](LOCAL-NATIVE-SDK-ASSOCIATION.md).
Authorities: original [T08](../requirements/original/POS_AGENT_TASKS.md#t08--device-admission-and-local-human-authentication),
[device enrollment](../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
[quality/security separation](../requirements/original/POS_TEST_AND_QUALITY_PLAN.md),
and [Master enforcement/completion policy](../../../docs/pos/planning/WORKFLOW.md).

## Entry and authority

- Start from the actual original operational branch Master and its current
  protected security/persistence owner. Do not create a second Master, accept a
  generic provisioning authority or infer ownership from copied public records.
- The initial supported admission has a new device identity, revision zero and
  the complete SDK-bound V2 pairing definition. It requires actual original
  target-key possession, exact native/SDK association and fresh named-head
  consent covering that complete original action before admission.
- An approval certificate is DATA, not a dispatch permit. Only its actual
  original native producer may authorize consumption. Legacy absent-association
  V1 pairing evidence remains unchanged and insufficient for this workflow.
- Require the original branch/root/installation/target/key/SDK/action/request,
  current head authority and existing original expiry. Wrong owner, changed
  facts, revoked authority or expiry must not produce a new admission. No
  replacement request, extended deadline or re-signing follows from a retry.
- The protected admission census must match the original approved definition;
  the new device/request and related identities must not collide with existing
  admissions, keys or original events. Concurrent authority/census changes
  cannot be ignored merely because the Client retains an old approval.

## Atomic protected effects

- Before admission effects, recapture and compare the complete original
  definition through the actual Master's protected transaction.
- A successful initial admission adds exactly the requested protected admission,
  a fresh per-device authentication throttle for every existing branch account,
  and one immutable `DEVICE_ADMITTED` audit event for the original request.
- Existing accounts, credentials, effective policies and throttle rows must not
  be replaced, reset or reinterpreted. No account/session/business permission,
  stock or financial effect is granted by this admission.
- Protected state, audit and native original-effect evidence must agree. A
  success response requires durable commit and confirmed original native/driver
  settlement, not SQL-row existence or a callback that claims cleanup occurred.
- Master authority is checked at the protected operation/final boundary.
  Withdrawal before admission wins must prevent effects. If admission durably
  wins first, later withdrawal does not erase history or authorize a duplicate;
  every subsequent use still checks current protected device/session/policy state.

## Retry, interruption and recovery

- The original dispatch/consumption is single-use. Concurrent or repeated calls
  cannot create duplicate rows/events or consume a new original implicitly.
- Persist original consumption intent before commit can become uncertain.
  Timeout, cancellation, exception, missing response or unknown cleanup must
  preserve the original and its uncertainty; none proves rollback or success.
- Report known no-effect only after actual unused/no-child or rollback settlement.
  Do not infer it from an absence query while a writer may still commit.
- Completed recovery is read-only: join the exact retained native final witness
  to complete chronological protected admission/event/throttle history. A
  witness, row, copied certificate or partial history by itself is insufficient.
- Restart preserves the original identifiers, authority context and retained
  outcome. It must not re-sign, renew authority, reset authentication penalties,
  create another dispatch or adopt another SDK identity.
- Missing/conflicting/ambiguous native or protected history stays unavailable
  without repair, deletion, accepting fallback or private RPC disclosure.

## Follow-on scope and verification

This workflow does not itself start LAN, attach a remote peer, authenticate an
employee or serve private RPC. Those steps must use this same original Master,
current protected admission and the exact official SDK physical-session context;
native P-256 admission and SDK X25519 transport identities remain distinct.

Independently specified unit and genuine non-device persistence/integration tests
are required. Controlled DATA/permits do not qualify native ownership, commit,
settlement or restart. Actual Android API24/API31+, Apple and Desktop runs belong
in #63 when corresponding adapters exist; owner acceptance is #61. Unknown or
unrun results remain explicit. Central implementation and verification are held.
