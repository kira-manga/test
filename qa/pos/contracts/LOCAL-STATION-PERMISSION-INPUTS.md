# Station permission display inputs — public declarations

This supplements [station behavior](LOCAL-KITCHEN-STATION-BEHAVIOR.md) for
independent input/shape checks. Baseline:
`0bad9aac797a64b504b3761a3f9a782343496cd8`. These display inputs do not establish
an admitted device, employee, session or authoritative Master decision.

`Permission(action: SecurityAction, verb: PermissionVerb)` is the exact permission
coordinate. `PermissionGrant` exposes:

| Field | Declaration / default |
| --- | --- |
| `permission` | `Permission` |
| `scope` | `TenantScope` |
| `effect` | `GrantEffect`: `ALLOW` or `DENY` |
| `limits` | `PermissionLimits()` |
| `ownerAccess` | `OwnerAccess.OWN_ONLY` |
| `namedSubjectId` | `DomainId? = null` |
| `targetIds` | `Set<DomainId>? = null`; a supplied set must contain 1–256 IDs. |
| `delegationCeiling` | `PermissionLimits? = null` |

An empty supplied target set is an invalid input, not an admitted grant with zero
assignments. A null target set is representable but does not satisfy the explicit
station assignment required by `KITCHEN_TASK`. A station ID is an input, not a
grant. Matching explicit denies remain authoritative; another actor's named grant
or another company's/branch's grant cannot authorize this station action.

`LocalSessionView` declares actor, branch scope, device/session IDs, session
generation, login, activated policy and access/work expiry moments. It is a
display/capability view only: every protected operation still requires current
Master authorization. Input/shape or action-hint tests must be reported separately
from real authentication, persistence, admitted-RPC and business acceptance.

No authority factory, new wire field, permission algorithm or executed result is
introduced by this declaration supplement.
