# Retained original device-admission application workflow

Scope: #49, supplementing [original admission](LOCAL-ORIGINAL-DEVICE-ADMISSION.md)
and [native SDK association](LOCAL-NATIVE-SDK-ASSOCIATION.md). This is the
application workflow over genuinely retained originals, not target acquisition,
remote attachment, employee authentication or complete device management.

## Observable behavior

- List/review selects one exact genuinely retained SDK-bound original for the
  current branch. Selection and displayed status are DATA; they do not approve,
  admit or dispatch. Missing, mismatched or unsupported originals stay unavailable.
- A target-proved original can receive a separate explicit named-head approval
  ceremony. Review shows the original target/context. Cached UI state, a generic
  pairing approval or a supplied fingerprint cannot replace native authority.
- Approval and admission are distinct explicit actions. Neither review, refresh,
  successful approval nor application restoration automatically submits admission.
  Approval DATA grants no dispatch or employee authority.
- Before an effectful application approval/admission attempt, durably retain its
  exact original intent. Failed/unavailable retention prevents that call. Intent
  identifiers must continue to identify the selected original, not a replacement.
- Once the application has attempted admission for an original, uncertain,
  unavailable, failed or lost replies and subsequent application restoration use
  original-only outcome lookup. They must not issue another admission. Apparent
  absence, a journal label or an exception does not prove no effects.
- Actual native original outcome lookup, not a journal terminal label, determines
  displayed admission completion. Conflicting or unavailable lookup remains
  unresolved; it cannot be repaired, retried or silently shown as completed.
- The actual producer remains authoritative for eligibility and single use.
  All current Master authority, native/source/history, original settlement and
  protected transaction checks remain required, even when UI or intent data is
  stale. No employee session or permission is created by this application flow.
- Clear head-authentication secrets after the ceremony. Busy/error/lock/restart
  cannot discard unresolved original identity or turn recovery into fresh work.

## Verification limits

Controlled application ports can verify selection, review, durable-intent
ordering, action separation, once-only dispatch and exact-original recovery.
They cannot establish native authority, actual retention/SQLite commit, SDK
possession, admission settlement, current Master permissions or remote RPC.
Those require real production integration (#59); installed variants are #63.
Owner acceptance remains #61. All broader #49 development obligations remain.
Central implementation and verification are held.
