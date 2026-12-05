# Local session renewal — public identity contract

29 October 2026. Behavior-only clarification of the existing local authentication
API, not a new authentication design or verification result.

## Existing API contract

The `LocalAuthenticationService` contract has stated since
[e87c361a](https://github.com/ukkera/kmp-apps/commit/e87c361a):

> A refresh rotates BOTH tokens/session identity in one local transaction and retains the
> original work deadline. Lost replies fall back to explicit local re-login, never cloud login.

The returned session view's `sessionId` names that issued authentication-session
identity. It is not an immutable identifier for the entire work-session lineage.
The successor's employee, admitted device and branch remain bound to the original
authorized work session. A new issuance identity does not create an unrelated
work session or extend its original work deadline.

Original pending business requests retain their own exact operation, actor and
captured historical session/evidence references. Refresh does not rewrite those
records to the successor identity or repeat their business operations.

## Authority and verification limits

ARCH §7 and BLUEPRINT §4.2 require transactional rotation, original lineage and no
multiple independent/unrelated sessions after a lost response. A different ID,
matching scope, a client hint or an authenticated reply alone does not prove the
authoritative durable lineage. Relevant integration checks must observe the actual
Master's session/rotation records and current authorization.

The Master still validates current employee/session/device/policy state for every
protected operation. This contract supplies no additional recovery permission,
native fixture, fault hook, storage proof or test result. Unavailable or ambiguous
refresh is not successful renewal; it cannot authorize an automatic repeat.

Frozen earlier test designs remain preserved. This clarification can inform a
separately versioned independent specification; it does not rewrite a frozen
expectation or convert an unexecuted/failed check into a pass.
