# Complete local employee-policy authoring — public behavior

This contract describes the local application's entry point to the existing
complete employee-policy change. Original permissions, authentication, session
limits, named-head authority, native history and recovery requirements remain
unchanged. It is not a central policy distribution feature or a new role engine.

## User journey

On the original local setup connection, an operator can explicitly enter one
existing employee's complete replacement policy: exact branch/employee and expected
policy revision, grants and their bounds, session cap, throttle and approval policy.
No hidden grant, implicit role, additional device admission, employee credential or
token-lifetime change is introduced. A complete replacement is not a grant delta;
the review must make its full content and target visible in English and Arabic.
An explicit target/revision input is not current authority: the Master/native
owner must independently validate the real predecessor and exact complete data.

Preparing retains one original request/action and opens its exact review; it does
not sign or activate anything. Named company-head approval belongs to this exact
purpose/action/definition and does not sign the head in as a local employee.
Approval and activation are separate explicit user decisions. Activation uses the
original approved complete policy; no edited or newer definition may be silently
substituted. An exact original lookup is distinct from a fresh activation.

The Master remains authoritative for every protected operation. Actual current
employee/session/device state and policy revision control activation and later
business operations; an old Client grant or missing notification cannot override
revocation. Existing compatible original results remain recoverable without
repeating committed effects. Concurrent changes retain expected-version semantics.

## Failure and recovery

Unavailable/stale/wrong-owner data cannot open or confirm a different review or
produce success. Once preparation, approval or activation may have started, keep
its original identity and outcome uncertainty. Inspection/recovery selects that
same original; it cannot allocate a replacement request, re-sign, silently submit,
renew authority or infer completion from local UI state. Native retained history
and actual lookup decide what can safely be resumed.

Navigation, presentation locking, session/native connection retirement and late
replies cannot leak a target policy or head secret into another employee/owner's
view. Caller secret buffers are cleared on every accepted/rejected path; no secret
is stored in presentation, saved state, a policy definition, pending metadata or
logs. Locking presentation does not invent cancellation of already owned native
work or silently close the authoritative branch writer.

## Verification

Independently verify exact complete review, separate preparation/approval/activation,
wrong identity/revision/definition, denied/unavailable paths, explicit confirmation,
unknown/lost-response original lookup, lifecycle/late replies and secret cleanup.
Shared controlled-controller tests and genuine Master/native persistence/local
communication must be distinguished. Real restart, revocation/activation races,
session-cap changes and original history require production integration. Installed
language/accessibility and physical platform acceptance remain separately tracked.
No build, port interface or controlled success establishes native completion.

## Existing public policy fields

A complete policy carries `scope`, `actorId`, `revision`, the complete `grants`
list, `sessionPolicy`, `throttlePolicy` and nullable `approvalPolicy`. A requested
replacement revision is exactly one greater than its expected predecessor; zero
is not a replacement revision and an exhausted predecessor cannot wrap around.
Both expected predecessor and requested replacement must be clear in review.
Revision values are nonnegative signed64-bit integers; the maximum is
9,223,372,036,854,775,807.
Grant structure and monetary/percentage/ownership limits retain their existing
public meaning; this journey introduces no new permission names or limit units.

- `sessionPolicy.maximumConcurrentSessions`: 1–16.
- `throttlePolicy.freeFailures`: 0–5.
- `throttlePolicy.initialDelayMillis`: 1,000–60,000.
- `throttlePolicy.maximumDelayMillis`: at least the initial delay, at most86,400,000.
- `throttlePolicy.attemptTimeoutMillis`: 1,000–300,000.
- A present `approvalPolicy` contains `validForMillis` (1–600,000) and the exact
  `namedSelfApprovalActions` set (at most256 existing action names). Absence means
  no such policy, not a wildcard approval or inherited default.
- At most1,024 grants; grant tenant and any named subject must match the complete
  policy's existing tenant/subject rules.

These are compatibility-sensitive public value constraints, not a new throttle
algorithm or an instruction to reset outstanding attempts on policy change.
Exact supplied policy content must survive preparation/review/recovery unchanged.

### Scope and grant value representation

`BranchScope` has `organizationId`, `companyId`, `branchId`; `CompanyScope` has
`organizationId`, `companyId`. IDs are exact identifiers, not authentication.
A grant has `permission` (existing action + verb), `scope`, `effect` (ALLOW/DENY),
`limits`, `ownerAccess` (OWN_ONLY/ANY_OWNER), nullable `namedSubjectId`, nullable
`targetIds` and nullable `delegationCeiling`. A non-null target set has1–256 IDs.
Null target/subject values retain their existing meaning; they are not new role
wildcards or proof of authority. Lists/sets must be bound losslessly.

`PermissionLimits` contains nullable `maximumAmount`, nullable
`maximumPercentageBasisPoints` (0–10,000) and nullable `noMonetaryCeiling`.
A finite amount and explicit no-ceiling cannot both be present. Finite maximum
amount is nonnegative. No ceiling is explicit and currency-specific; omitted
amount bounds do not imply infinity. Money is represented by `currency` and exact
integer `minor` units; the current public currency value is EGP, with two fraction
digits. Percentage bounds are basis points, not floating-point fractions.

Existing suitable permission names include ORDER_CREATE/PERFORM (no amount limit),
DISCOUNT/PERFORM (amount and percentage limits), CASH_OPEN/PERFORM (amount limit)
and ORDER_READ/PERFORM. These identify public vocabulary, not grants automatically
added by this journey, not fixture expected outcomes, and not a wire encoding.
