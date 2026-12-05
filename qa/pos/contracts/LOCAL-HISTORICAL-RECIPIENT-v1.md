# Historical receiving eligibility for recorded retail reassignment

Scope: original OWN-06, LF-ORDER-02, #25 and native history/restart #51.
This is an inert verification contract, not current authorization or a login API.

## Public behavior

`RuntimeHistoricalCommand.localHandoffRecipientBefore(orderId, recipientId)`
returns an inert historical recipient projection (actor ID, login label, account
revision, policy revision), null for proven absence/ineligibility, or an explicit
unavailable failure. Unavailable is never converted into known absence or success.

- Evaluate the receiving employee at the recorded command's original before-cut,
  not today's rows or the end of later history. Caller input cannot select another
  scope, epoch, assignment, history sequence, policy or session.
- Receiving needs an actual enabled same-branch account, non-exhausted generation,
  credential presence and matching activated policy/configuration. Evaluate the
  exact order's `ORDER_HANDOFF/PERFORM` grant with explicit-deny precedence.
  An active receiving session/device is not required by this predicate; the
  initiating manager's original authority is a separate mandatory check.
- Use only genuine original native account/enrollment facts and supported complete
  chronological history. A current-census candidate, audit flag, supplied policy
  or private bearer cannot substitute for original receiving facts.
- A later enrollment does not make an employee exist before enrollment. Later
  account/credential/session events do not rewrite earlier receiving observations.
  Known earlier enabled and later disabled states remain distinct. Observed account
  and policy revisions and labels must belong to the same selected original cut.
- Missing origin, unsupported/unknown security changes, damaged or incomplete
  native history and capacity exhaustion remain unavailable. Never truncate history
  and silently treat a missing needed version as an eligible or absent employee.
- Queries are limited to the genuine active installed producer callback after
  complete lineage. Retained objects, another callback/coroutine, cancellation,
  abandoned or closed scans cannot borrow that authority. No result exposes
  credentials, account bytes, tokens, or an authenticated recipient principal.
- This predicate alone accepts no recorded command. Exact original manager
  authorization, full business sources/effects/resources, native completion and
  current-closure checks all remain mandatory. It grants no current writer access.

## Verification

Derive and freeze expected behavior before execution. Controlled projections are
unit evidence only. Genuine native history/restart, protected persistence and
admitted RPC integration remain required and unverified until actually executed.
Preserve the 29-case reassignment freeze and all original OWN-06 scope. Central
implementation and verification remain held.
