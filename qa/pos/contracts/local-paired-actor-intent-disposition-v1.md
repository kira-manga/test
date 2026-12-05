# Explicit paired-device actor-intent disposition

Behavior contract for the supplier attachment in #49/#50. Device credentials,
device allocation history and each employee's business intents remain separate.
This clarifies opening selection; it does not supply native custody or authority.

## Independent immutable selections

The Client explicitly reviews its device credential action and its actor-intent
action before attachment. Each action is ENROLL, REOPEN or RECOVER. Reopening or
recovering an already admitted device may be combined with explicit ENROLL for an
employee who has no original allocation in that device's qualified complete ledger.
Device REOPEN/RECOVER never creates a missing device ledger or credential history.

The selections are immutable for the retained attachment. Changing either is a
different selection, not a refresh of the old lifetime. Supplier attachment refuses
an absent selection. Authentication-only attachment installs no actor-intent source.
Existing source callers that omit the additive actor action keep their prior
device-coupled action; the interactive UI requires a separate explicit review.

## Opening and refusal rules

- **ENROLL + no actor allocation:** allocate one new original, within the existing
  finite device-ledger capacity. Persist and read back the complete immutable
  allocation before attempting that actor's first key, file, lock or head.
- **ENROLL + existing allocation:** refuse. Do not replace, recover, rename or erase
  that original, even if its actor file is missing or its outcome is uncertain.
- **REOPEN/RECOVER + existing allocation:** attempt only that exact original using
  the selected existing-open/recovery semantics. No automatic new allocation.
- **REOPEN/RECOVER + no allocation:** refuse without creating actor storage.
- At allocation capacity, existing originals may still reopen/recover; new ENROLL
  is refused. Invalid counts or contradictory allocation observations are refused.

Classification in common code is non-authoritative data. Real native code must
first authenticate the complete protected ledger and obtain fresh actual Master
Current on the same retained approved original connection. Caller actor fields,
cached grants, a missing file or an interface callback do not prove absence or
identity. Missing, corrupt, conflicting, unknown or retired custody is unavailable.

Fresh authentication and exact actor/device/branch checks still precede journal
acquisition and final session publication. A successfully published live owner may
be reused for that same actor within the same selected attachment; this does not
permit a second enrollment of a retained original after restart or uncertainty.
Cancellation retains accepted work until it settles; confirmed native close and
original-result recovery rules remain unchanged. No automatic login or redispatch.

## Verification

Independent tests cover all action/allocation combinations, capacity boundaries,
invalid observations, backward-compatible selection and immutable selection
comparison. Native cases separately exercise genuine ledger absence, write
uncertainty, original keys/files, fresh Current, employee switching and restart.
Host policy tests cannot qualify native custody or real RPC/STORE behavior.
Installed execution remains in #63; owner acceptance remains in #61.

This contract preserves supplier workflow requirements and original operation
identity/security rules in [the supplier contract](local-supplier-rpc-workflow-v1.md).
It neither enables another business profile nor changes persisted/wire formats.
