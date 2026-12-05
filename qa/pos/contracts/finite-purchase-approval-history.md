# Finite purchase-order approval history

Scope: [#21](https://github.com/ukkera/kmp-apps/issues/21), with original-history
integration in [#51](https://github.com/ukkera/kmp-apps/issues/51) and
[#59](https://github.com/ukkera/kmp-apps/issues/59). This specifies the next bounded
implementation; it is not a passing result or a change to retained evidence.

The original [purchasing requirements](../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md)
keep approved terms, actual receipt, invoice and settlement separate. An order's
approval must remain bound to its original authority, sources and validity window.

## Required behavior

- The approval evaluation must be at or after `validFrom` and strictly before
  `validUntil`. Separately, the retained final deadline decision must be strictly
  before the original `validUntil`. Preparation before expiry alone does not
  establish that final decision. This is not a claim that disk synchronization or
  response delivery finished before the deadline.
- A successful original approval may qualify after restart only when the existing
  native history authenticates its exact original installation, operation,
  request, approved terms and deadline, and records a final decision strictly
  before that deadline. The original current-permission and source checks still
  apply; a timestamp or a decoded order by itself is not authority.
- Missing, corrupt, foreign, mismatched, expired or otherwise unqualified final
  evidence must not be accepted. Never invent evidence from an audit timestamp,
  the current time, a different operation or an accepting default. Old finite
  histories without the required fact remain unavailable, not silently migrated.
- Non-expiring orders retain their existing behavior and do not acquire a new
  requirement for a finite-deadline record.
- Qualifying an original approval does not extend its validity, authorize a new
  receipt, grant a permission, rewrite an invoice, or move stock or money.
- Captured-goods matching may consume a genuinely qualified finite-order history
  instead of rejecting it solely because an end timestamp exists. Its current
  combined authority, immutable original claim, exact accepted-goods capacity,
  once-only recognition and all other source checks remain unchanged. Unqualified
  order history remains unavailable; no new terminal business result is invented
  merely to hide missing history.

Existing signed/wire/history formats and original results must remain compatible.
Required native/persistence/RPC/restart verification remains distinct from
supporting unit checks and the deferred device campaign in #63.
