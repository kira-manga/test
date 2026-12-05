# Local FOOD activity authority and unavailable kitchen support

Scope: #14, #28, #25 and #50. This contract preserves the original company
profile, branch application, FOOD stock timing and Master authority requirements.
It supplements, rather than replaces, the original acceptance scenarios.

## Current authority

- RESTAURANT and CAFE are distinct enabled activities. A company publication,
  recipe, configured station, cached menu or client capability flag alone never
  enables either activity at a branch. The actual branch-applied authentic company
  profile must enable the exact requested activity.
- Fresh protected business requests require the Master's current employee,
  session, admitted device and applicable operation permission. Activity authority
  is an additional prerequisite, not an employee grant or substitute permission.
- Missing/untrusted applied activity evidence cannot authorize a fresh FOOD
  operation. Absent state, explicitly applied empty state and an applied profile
  enabling only another activity remain distinct observations. Corrupt or
  inconsistent retained evidence is not interpreted as ordinary absence.
- Current authorization and business commit must share the existing protected
  Master serialization. A stale or disconnected client cannot bypass revocation.
  Refusal/unavailability must not partially create orders, stock or money effects.

## Drafts and kitchen capability

- The owner's kitchen directive permits authorized staff to save clearly blocked,
  unpaid drafts and add items **when only kitchen sending support is unavailable**.
  It does not waive activity authority, current authorization, authentic catalog
  selection, exact quantities or pricing requirements for quoted additions.
- An explicit empty draft has no quotation, preparation work, reservation, stock
  issue, kitchen task, payment or cash posting. An addition must not issue stock,
  reserve ingredients or take payment merely because it saved a quoted selection.
- Kitchen execution availability is separate from branch activity enablement.
  A valid activity publication does not assert that sending is supported.
- A blocked draft cannot Send or begin payment collection through an alternative
  route. Beginning collection can reserve unsent ingredients; guarding only Send
  or the client UI is insufficient. The Master must enforce the required kitchen
  capability before the relevant reservation/physical-operation paths.

## Original evidence and compatibility

- New activity-protected FOOD operations must retain enough exact original source
  evidence to establish which branch-applied profile authorized that operation.
  Original verification must use literal, native-selected source evidence from
  that operation, not today's configuration or a fabricated historical read view.
- Identical retries recover their committed original without repeating stock,
  money or kitchen effects. New activity checks must not silently rekey an existing
  pending request or prevent recovery solely because a current source is unavailable.
- Historical commands, schemas and retained evidence must remain compatible.
  Do not retroactively demand a new proof from an older format, or permit fresh
  requests through a legacy route to evade current restrictions.
- Existing physical recording, cancellation, unresolved payment and native cleanup
  invariants remain mandatory. No accepting trust/history fallback is allowed.

## Explicitly unresolved policy

This increment does not decide activity/channel disable or replacement behavior
for existing unpaid unsent checks, or broader original-result disclosure after
read permission revocation. Preserve these as owner decisions, not inferred policy.

## Initial guarded empty-draft integration

The first bounded connection uses an explicit `ACTIVITY_PROTECTED` request
discriminator under the existing FOOD stock command v2. Its `request` field is
the existing empty-draft payload (order ID, exact FOOD activity and service details),
not a recursive wrapper or a caller capability certificate. Its success code
remains `food.order.draft_created`.

A committed result uses the common recorded envelope code `committed` and the
immutable typed FOOD business result `food.order.draft_created`. The client must
validate these distinct meanings, the exact saved order identity, actual recorded
revision and empty portions before offering the follow-up check. A recorded
rejection retains matching envelope/business rejection codes and no follow-up;
malformed or inconsistent details never authorize replay or a new operation.

The current empty-draft form is version 2 and stages this explicit discriminator.
Legacy form-version-1 inputs may still stage their unchanged `CREATE_DRAFT` bytes;
they do not gain permission to execute a fresh legacy draft. The form version is
part of the saved client intent identity and must not be silently changed during
retry or restoration. Both canonical original representations remain readable.

The Master requires the exact current branch activity source before recording
this new draft; genuine original verification consumes the captured applied
activity/publication rows, claims and their complete earlier activation original.
Missing/disabled/untrusted source produces a nonrecording
`CURRENT_SOURCE_UNAVAILABLE` after current authorization/resource admission.
No new employee activation grant is required just to create an authorized draft.

The old `CREATE_DRAFT` shape remains normalizable for original recovery and
historical verification, but cannot create a fresh draft through a legacy bypass.
Current restrictions do not rekey or re-execute its already-recorded originals.
Other legacy FOOD actions, guarded quoted additions and the complete kitchen/
collection/payment guards remain separate unfinished integration; this bounded
profile does not claim they are implemented.

## Authority and verification

Sources: original `POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` §3.1 and §§5–7;
`POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` §4.1, §4.4–4.5 and §10; original FOOD,
configuration, ownership, retry and recovery acceptance requirements; and
`requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`.

Require independent frozen cases and meaningful common tests plus real production
Master/persistence/RPC integration. Source existence, codec tests and compilation
do not establish connected workflow completion. Owner/device acceptance remains
separate (#61); central implementation and verification remain held.
