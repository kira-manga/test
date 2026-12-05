# Local RPC employee authentication exchange — version 1

Additive application protocol for #49/#50; not an implementation or test result.
The existing `pos.session.current/1` identity-only contract remains unchanged.

## Exchange

`pos.auth.exchange/1` has four explicit actions: LOGIN, REFRESH, CURRENT and LOGOUT.
Each request carries one original UUID exchange ID. LOGIN carries an exact local
login identifier, a password and explicit device-move consent. Other actions carry
one bearer; they carry no login, password or device-move consent. No request supplies
an actor, device, branch, connection identity, permission or trusted peer.

The Master derives the connection from the exact admitted physical callback. An
exchange is a short-lived device-authenticated request/response boundary, not an
employee session or business permission. Only the actual authentication service
can issue credentials, return a current view or confirm revocation. The response
preserves actual service denials, unavailability and storage uncertainty.

Successful LOGIN/REFRESH returns the issued access/refresh pair and session view.
CURRENT returns the current display view, without credentials. LOGOUT confirms
revocation only after the authoritative revocation transaction settles. Policy
snapshots and Master monotonic deadlines are display data; neither authorize a
business action nor establish a deadline on the Client's unrelated clock.

## Ownership, renewal and uncertainty

An original exchange cannot invoke authentication work more than once. Duplicates
or lost delivery do not authorize reissuance. A transport failure does not prove
that a login, rotation or revocation rolled back. Login/refresh reply loss requires
explicit local re-login, not automatic retry, refresh repetition or cloud login.
Logout uncertainty remains a pending revocation intent while the Client locks.

Renewal rotates both secrets and the issued session identity while retaining the
original employee/device/branch, work lineage and work deadline. Its successor may
establish a separately freshly authenticated employee application binding on the
same still-current physical connection; reconnect is not inherently required.
The old immutable binding must never adopt the successor. Existing business
operation identities and unresolved evidence are not rewritten or resubmitted.

Both decoded request instances and response-owned secret buffers require cleanup.
Caller-owned secrets must remain unchanged. Abandoned or never-serialized results
must release their owned secrets; diagnostics must not render them. Runtime/codec
immutable intermediate strings cannot be claimed to have been securely erased.

## Disclosure and acceptance

Current native admission gates every exchange control and output. Successful
credential/private-view output additionally requires its exact issued employee,
session and current Master state. Revocation winning before output commitment
must prevent disclosure; output committed first is not a remote receipt and is not
undone by later revocation. Device-only exchange authority cannot serve business
procedures or turn a denied login into an employee principal.

Required automation includes meaningful production service/RPC/persistence
integration. Controlled codec or lifecycle checks are supporting evidence only.
Installed platform/emulator/device runs remain in #63 and owner acceptance in #61.
