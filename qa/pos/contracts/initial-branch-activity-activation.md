# Initial local branch activity activation

Scope: the initial activation prerequisite in #14/#28/#51. This is a bounded
addition to the original company-profile and branch-applied-configuration
requirements, not their replacement or completion.

## Observable contract

- A branch with no activated activity profile may explicitly adopt one exact,
  authentic signed company activity publication from its own organization and
  company. RESTAURANT, CAFE, CLOTHING and SUPERMARKET remain distinct; an explicit
  empty set enables no activities. Publication or company-head login alone does
  not activate the branch.
- The Master requires current, explicit local employee activation permission,
  live session and admitted device state. Add an explicit local activity
  activation permission to the existing engine; do not infer it from catalog
  lookup, existing catalog activation grants or a native company signature.
  Authorization must serialize with the activation commit.
- Activation records the actual branch, exact original publication/profile and
  company revision, local applied revision, original operation, employee actor,
  activated permission-policy revision and recording time. A protected current
  read returns the applied state, not a later unactivated publication or a
  caller-created capability manifest.
- The initial current state and retained original evidence commit atomically.
  Identical retries of one original command recover its original outcome without
  repeating effects. A conflicting payload under that identity refuses. Concurrent
  initial activations cannot both establish different active profiles.
- Invalid signatures, wrong company/organization, malformed or noncanonical
  content, missing native trust, missing current permission/session/device and
  an already active branch do not activate or replace anything. Normal business
  refusal must not falsely retire the Master as a storage failure. Any durable
  refusal must retain a complete supported native restart/history proof; missing
  historical support is not repaired through an accepting fallback.
- This operation is **initial only**. It cannot replace a profile, reduce or
  disable activities, change channels or drain historical checks. A later signed
  publication remains unapplied. Those transitions require separate policy and
  implementation; existing-check behavior after disable remains an owner question.
- Successful activation creates no order, collection, reservation, stock issue,
  kitchen task, payment, cash posting, new employee grant or Master appointment.
  It does not assert kitchen execution support. Current and literal-original
  activity source joins and blocked-unpaid order lineage remain separate work.
- Loss of response, cancellation, process restart and protected recovery preserve
  the original operation/evidence. Permission revocation cannot grant fresh access
  or repeat a committed activation. Broader original-result disclosure after
  revocation is unresolved and must not be invented here.

## Authority and scope

Original production architecture proposal §3.1 and domain/contract blueprint
§4.1 govern company ownership and distinct branch application. Existing
Master/session/security/persistence requirements govern current authority and
atomicity. The owner kitchen directive permits clearly blocked unpaid Draft/Add
when only kitchen sending support is unavailable; it does not waive activity
activation or employee/session/device authority.

Required verification includes independent public-behavior cases, real production
Master/persistence/history and restart checks. Unit or codec results alone cannot
close the connected activation workflow. Owner/device acceptance remains #61;
central implementation and verification remain held. Native support is unavailable
where actual original-owner composition has not been provided.

## Additive local integration identities

These are the intended local v1 contracts, not completion evidence:

- Initial command: `local.branch.activity.activate-initial`, version 1; protected
  current read: `local.branch.activity.read-current`, version 1.
- Explicit appended permission: `BRANCH_ACTIVITY_ACTIVATE / ADMINISTER`, with a
  branch/query or original-operation binding. No borrowed action approval is
  accepted by this initial profile; it retains the direct employee actor.
- First local applied/storage revision is 1, independent of the company revision
  (which may be 0). There is no initial replacement/expected-successor option.
- Success code: `branch.activity.initial_activated`. The only ordinary durable
  refusal is `branch.activity.initial_already_activated`, requiring an authentic
  candidate and a fully proved prior activation. It does not replace any state.
- Missing trustworthy candidate/source evidence produces a nonrecording
  `CURRENT_SOURCE_UNAVAILABLE` deferral after current employee authorization and
  recovery-resource admission, before business evaluation or physical/streamed
  acquisition. This is a closed denial, not an accepting source proof or a storage
  error. Actual storage corruption, cancellation and uncertain native cleanup
  retain their existing failure behavior. Syntax failures remain malformed input.
- A deferral preserves the submitted original identity for client recovery but
  creates no durable outcome or reserved operation identity by itself. Do not
  describe it as a recorded refusal, completed command, or permanent absent/conflict
  certificate. Previously recorded originals still use their existing protected
  recovery route before fresh source preparation; changed bodies conflict there.
- Activation writes the initial active reference and the exact signed publication
  atomically with their original evidence. Both remain branch-scoped: another
  branch of the same company may independently apply the same authentic company
  publication. No company-wide consumed-publication claim is introduced.
