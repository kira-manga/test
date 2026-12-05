# Renewable local RPC CURRENT reads — version 2

Additive behavior contract for #49/#50. It does not change
[version 1](local-rpc-authentication-exchange-v1.md) or qualify an implementation.

## Compatibility and scope

`pos.auth.exchange/2` accepts **CURRENT only**. Its request/response fields, byte
limits and explicit non-reinvoking retry policy match version 1. LOGIN, REFRESH
and LOGOUT continue using version 1 and its physical-lifetime original tombstones.
Version 2 rejects those actions; it cannot issue, rotate or revoke credentials.
A missing version 2 procedure is unavailable, not an automatic version 1 fallback.

An exact admitted physical connection, original exchange UUID and complete request
body identify a read within its version. Versions cannot borrow each other's scope,
response, replay marker or capacity. A live original executes at most once, including
duplicate delivery, cancellation and lost output. Changed bodies/actions cannot
adopt an existing original.

## Bounded renewal

Version 2 has a separate finite retention quota. Expired reads may release their
slot only after their actual accepted native work has settled, their handler has
finished, exact SDK scope revocation has completed and owned private buffers have
been cleared. A reply, watchdog timeout, caller cancellation or disconnected hint
does not by itself prove native completion. Running, unresolved and failed-cleanup
entries remain held; overload is unavailable, not an accepting eviction.

Native work includes private authority checks in scope callbacks, not just the
CURRENT handler. Live owned decoded inputs are private retention too. Expiry must
not clear a claimed callback's input or discard its unresolved native work.

A known-clean CURRENT, denied or busy read can be reclaimed after those conditions.
An unavailable/uncertain result is not proof of clean settlement. An admitted scope
whose handler never started may be reclaimed only after expiry and confirmed scope
revocation, with no CURRENT execution and with every accepted scope-native check
known-clean and settled. A cleanup/revocation failure denies further
use and preserves the unresolved retention; it cannot report successful renewal.

After completed reclamation, a later request, even with a former UUID, is a **new
read**, not recovery of the expired response. It requires a new exact scope and fresh
Master authentication. This expressly renewable rule applies only to version 2;
version 1 originals never gain time-based reissuance.

## Current authority and stale callbacks

Old exact scope objects never authorize, execute, recover or disclose through a
replacement entry, even when UUID/body/physical coordinates match. Expiry, retirement,
revocation or replacement during suspended work prevents late publication. Private
view output still requires the current authoritative employee/session/device/policy
state at its protected release boundary. Device admission and Client hints alone
never authorize private output or business operations.

## Verification boundaries

Independent automation covers version/action routing, live duplicate/body binding,
quota renewal beyond its limit, running/uncertain work, expiry/revocation/cleanup
cuts, stale exact scopes, cancellation and unchanged version 1 retention.
Controlled descriptor/state checks are supporting evidence, not genuine admitted
RPC or protected native persistence. Required production integration remains with
#49/#50/#59; installed runs remain in #63 and owner acceptance in #61.
