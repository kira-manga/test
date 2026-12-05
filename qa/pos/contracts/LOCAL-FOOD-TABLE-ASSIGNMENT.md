# Local DINE_IN table assignment and movement

Public behavior for the bounded #29 / LF-ORDER-03 workflow. Original requirements
remain authoritative; this contract does not claim implementation or verification.
Floor layout/occupancy, guests/seats and compatible split/merge remain separate
unfinished requirements. Central work remains held.

## Protected observation and explicit command

An owner observes the current existing restaurant/café DINE_IN check and its real
optional typed table binding through a protected Master read. Free-text service
references and seat notes never establish a managed table association. An absent
binding must be a genuine absence, not an error interpreted as unassigned.

Only an explicit command assigns or moves a check. Browsing a floor/table,
refreshing, restoring navigation or opening a form never changes the association.
The Master independently enforces current ORDER_EDIT/PERFORM, the actual current
owner and current employee/session/device/policy state. Directory access retains
its own protected read permission; configuration administration is not borrowed.

The command binds the exact order and observed order storage revision, destination
floor/table and their observed storage revisions, and optional observed assignment
storage revision. No assignment expectation means first assignment only; an
existing binding requires its observed revision. Stale order/binding/destination
observations cannot silently become fresh command expectations.

## Eligible operation and destination

The check must be an existing, not work-closed DINE_IN restaurant/café check with
no pending ownership handoff. Other channels, unavailable/other-owner checks,
closed work and pending handoffs cannot be used to create or move an association.
No additional payment state transition or collection is part of table movement;
existing collection/financial identities and values must remain untouched.

The destination table must actually belong to the selected same-branch floor;
both definitions must be current, active and match the selected revisions. A
retired source table does not prevent moving its existing check to a valid active
destination. Missing/invalid destination or source proof must fail safely.

Tables are not implicitly exclusive: this workflow introduces no one-check-per-
table capacity policy or inferred free/occupied state. The first binding has storage revision 1; every successful replacement has the
observed assignment revision plus 1. A distinct explicit command to the same valid
destination records that next association revision; it cannot
repeat preparation or financial actions. An exact duplicate operation retains its
original result rather than allocating another association revision.

## Conservation, history and recovery

A successful command changes only the typed table binding and its required durable
operation/audit/history records. It does not rewrite the food order, free-text
service reference or seat notes, transfer ownership, alter quantities/price/tax/
charges/collections, issue or return stock, recreate portions, or send/remake
kitchen tasks. Existing immutable kitchen/receipt records retain their originals.

Command outcome and binding effects commit atomically. Retry/restart uses the
same original operation and request; a lost reply is unknown until original-result
recovery, not permission to create a new command. Lock/logout/revocation clears
private presentation without discarding unresolved identity or claiming rollback.
Original request, authoritative authorization, actual BEFORE sources/resources and
exact mutation/result closure are required by the existing history/recovery rules.
No accepting history default or self-attested native authority is allowed.

## Verification boundary

Verify real handler and gateway behavior with independent frozen expectations,
including stale/revoked/concurrent variants and conservation. Genuine non-device
native persistence/restart integration stays #59; unavailable emulator/simulator/
installed platform runs stay #63 and owner acceptance #61. Missing implementation
or failed required automation is not deferred manual acceptance.
