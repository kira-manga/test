# Frozen cases — version 1

All 12 cases are NOT RUN. Reference keys, evidence boundaries, platform scope and
fixture notation are in [README.md](README.md); exact aliases are in
[fixtures.json](fixtures.json).

Common baseline: stock 10 units; drawer cash EGP 100,000 minor units; order A
revision 7/gross 10,000 minor units; zero posted discount, committed sale, recorded
external payment, business submission and replacement approval issuance.
The prospective confirmed discount is 1,000 minor units, so the preview is exactly
9,000 minor units; it is not posted. Count retirement dispatch, lookup, approval
request/reissue, replacement and business submission separately. Operational
diagnostics are permitted; rejected/non-admitted requests add no business effect.

Every saved-state assertion includes equality of original input, actor/session/drawer,
issuance receipt, confirmation and prior I0 history, except the explicitly permitted
completion/fresh-invocation addition. All cases map to CFG-01–08, REL-01–10 and/or
UX-01–08 through B §11 without changing their original expectations.

## ARNA-01 — Public reply and gateway classification

- Sources: R2/R3/R5/RL; B §5.1–5.4; Q L0/L3, Q-SEC-07, Q-RES-13.
  Boundary: public representation and controlled gateway; supported serializers;
  N3/N4/N5 failure variants.
- Input/actions: independently round-trip/deliver each reply_class_catalog row through
  existing public DTO/serializer/gateway behavior. Include incomplete invocation
  evidence only if an existing representation can express it.
- Expected: only actually received exact no-admission remains a distinct no-admission
  result. Accepted, generic denial, busy, unavailable, storage uncertainty, transport
  failure, cancellation, lost/truncated reply, lookup absence and unconsumed issuance
  cannot become it. Exact permanent-retirement/consumption receipts keep their own
  authoritative meanings. Post-commit release failure never becomes no-admission.
  Invalid/incomplete evidence rejects safely or remains nonconclusive.
- Limit: supplied/round-tripped replies do not prove endpoint origin or late fencing.

## ARNA-02 — Fresh saved invocation precedes handoff; duplicate tap is lookup

- Sources: R1/R4/R6; B §3/§4.2/§5.1; Q L2, Q-DB-03/06, Q-NAV-03.
  Boundary: controller + real client journal; N1/N2/N4/N5.
- Input/actions: binding A, no current invocation, retained I0. Explicitly retire
  once; hold reply. Observe a fresh durable I1 through a new connection before
  handoff. Tap retirement once again, then drain the scheduler.
- Expected: I1 differs from I0 and has exact A approval/business/command/confirmation.
  Retirement dispatch count is 1; repeated tap starts authorized lookup and adds
  0 dispatch. I1 stays unresolved/lookup-only; baseline and original evidence match.
- Failed-save row: fail the initial invocation write without commit. Expected
  dispatch count 0; original evidence/history remain saved, with no falsely reported
  durable completion. Wrapper-only faults do not prove native I/O behavior.

## ARNA-03 — Exact received completion is durable and narrowly presented

- Sources: R1–R4/R6; B §3/§4.2/§5.1; P §8;
  Q L2/L4, Q-DB-02/04, Q-NAV-07. N1/N2/N5; Arabic/English.
- Input/actions: saved I1; receive a dedicated negative associated with exact I1/D1.
  Process and commit completion; destroy/reopen journal and controller with a fresh
  production connection and allowed original-actor recovery.
- Expected: only I1 completes as request not accepted. It is not retired, consumed,
  expired, usable, business absent or replacement approved. Recovery offers separate
  explicit retirement retry or authorized lookup. Original evidence/history and
  baseline remain equal. Reopen causes 0 retirement/reissue/replacement/business.
- Boundary: real client journal + controlled exact reply is core evidence. Actual
  endpoint origin and native process/power-loss variants remain separately UNBOUND.

## ARNA-04 — Wrong invocation or binding cannot release waiting I1

- Sources: R1–R3; B §4.2/§5.1; P §1;
  Q L0/L2, Q-SEC-05/09, Q-RES-02. N4; supported serializers.
- Input/actions: saved I1. Independently deliver each mismatch_catalog row through
  the existing reply/request association; reopen saved state.
- Expected for every row: I1 remains unresolved/lookup-only with unchanged original
  evidence/baseline and 0 new retirement/reissue/replacement/business.
- Required rows: I0/I2 have all A business coordinates equal but are another
  invocation. A response attributable only to D2 may copy every A/I1 coordinate,
  but cannot finish D1's waiting invocation. Missing origin association has no
  accepting default. Coordinate equality cannot stand in for exact response origin.
- Limit: if provenance cannot be supplied at the existing boundary, record that
  row UNBOUND; do not replace it with a coordinate-equality assertion.

## ARNA-05 — Same-phase ABA preserves a newer invocation

- Sources: R1/R3/R4; B §4.2/§5.1; Q L2/L4, Q-RES-02, Q-NAV-03. N4/N5.
- Input/actions: start I1, process its exact negative and retain an old duplicate.
  Explicitly retry once as fresh I2 with identical A coordinates; hold I2's reply.
  Deliver I1's old response while the UI again says retirement pending. Reopen;
  finally deliver the exact I2 negative.
- Expected: before the final reply, I2 remains unresolved/lookup-only and I1 complete.
  Phase equality cannot release I2. Dispatch count exactly 2, each from a separate
  explicit action; old delivery/reopen add 0. Final reply completes only I2.
  I0/I1 history, original evidence and baseline remain equal.
- Boundary: controlled controller + real journal; no claim live transport emits
  duplicate callbacks.

## ARNA-06 — Older unresolved record has no accepting identity default

- Sources: R3/R5/RL; B §3/§4.2/§10;
  Q L0/L2, Q-DB-01/02/08, Q-RES-13. N5.
- Input/actions: supported legacy L1 has A evidence but no invocation identity.
  Restore/migrate through its supported path, reopen, deliver coordinate-equal I1
  no-admission, then perform one permitted lookup.
- Expected: legacy uncertainty/evidence survive non-destructively. No fabricated
  identity/default accepts the reply; no saved not-accepted completion or fresh
  dispatch. Continue lookup-only unless an existing exact authoritative terminal
  receipt separately resolves it. Baseline remains equal.
- Boundary: bounded public-record behavior is core; a real supported migration
  needs an identified old representation and remains UNBOUND if unavailable.

## ARNA-07 — Failed completion persistence preserves uncertainty

- Sources: R3/R5/R6; B §3/§4.2; Q L2, Q-DB-03/06. N5.
- Input/actions: durable unresolved I1 plus exact received negative. Independently
  fail before the completion write or roll back a staged write, with no commit.
  Reopen a fresh journal connection; tap retirement once and drain.
- Expected: I1 stays durably unresolved, preserving original evidence/baseline.
  No saved not-accepted presentation or new dispatch is authorized by the failure.
  Tap performs lookup; new retirement/reissue/replacement/business counts are 0.
- Limit: a failure after an actual commit is a different observed state; inspect
  durable facts. A failure-returning wrapper alone is not native durability proof.

## ARNA-08 — Reopen and nonconclusive outcomes stay safe

- Sources: R1/R3–R6/RL; B §3/§4.2/§5.2–5.4; P §8;
  Q L2, Q-DB-03/04, Q-RES-02/04/09, Q-NAV-06/07. N3/N4/N5.
- Input/actions: independently reopen C1 (saved before handoff), C2 (handoff with no
  completion saved), C3 (exact completion committed), and each nonconclusive reply
  row while I1 is unresolved. Reauthenticate for allowed original-actor recovery,
  drain once, then tap retirement once.
- Expected C1/C2 and nonconclusive rows: I1 remains unresolved/lookup-only; tap
  performs lookup, never fresh retirement. Generic denial/busy/unavailable/storage/
  transport/cancellation/lost reply/current absence/unconsumed issuance are not
  non-admission evidence. C3 remains not accepted; no automatic action, and only
  a new separate explicit retry or lookup is offered. Every row preserves original
  evidence/history and adds 0 automatic reissue/replacement/business.
- Accepted/post-commit rows: accepted work may still finish after caller cancellation;
  a release failure after commit does not become no-admission. Preserve exact
  authoritative terminal evidence when separately recovered. Actual endpoint
  cancellation/commit schedules remain UNBOUND; supplied replies check client safety.

## ARNA-09 — Controller completion does not launch another workflow

- Sources: R2–R4/R7; B §4.2/§5.3; P §8;
  Q L4, Q-NAV-03/04/07. N1/N2/N4/N5; Arabic/English, touch/keyboard.
- Input/actions: durably complete I1 with exact negative. Drain once; duplicate
  the old response once; leave/reenter once; restart collectors once; recreate
  controller once. Background/resume is separately unverified if unavailable.
- Expected: request-not-accepted meaning and separate explicit retirement retry
  or authorized lookup remain. Automatic retirement, approval request/reissue,
  replacement, original/new business submission counts are all 0. No usable,
  retired, expired, consumed, business-absent or replacement-authorized implication.
  Original evidence/history and baseline remain equal.
- Boundary: actual controller + real journal; this finite schedule does not replace
  navigation capacity, OS lifecycle or physical gesture qualification.

## ARNA-10 — Explicit retry is fresh; local completion grants no authority

- Sources: R1/R3/R4/R7; B §4.2/§5.1–5.3; P §1/§4; OM;
  Q L2/L3, Q-SEC-03–06, Q-RES-01. N1/N2/N7.
- Input/actions: completed I1. Explicitly retry once, saving fresh I2 before handoff;
  tap again while unresolved. Independently use real current Master state for valid,
  revoked-session, disabled-account and removed/denied retirement-grant rows.
  Separately attempt existing protected REQUEST/APPROVE/PERFORM paths under explicit
  current denies; PERFORM uses the original bounded discount input.
- Expected: I2 differs from I0/I1 with preserved A command/confirmation; history
  unchanged. Repeated tap is lookup, with no second dispatch. Current denied
  operations cannot commit protected effects from stale client grants. Generic
  denial remains unresolved; an actual exact negative may finish only I2.
  No completion lifts REQUEST/APPROVE/PERFORM denies or supplies replacement
  authorization. No automatic reissue/replacement/business and no baseline delta.
- Boundary: controller/journal fresh-retry core; current-Master direct-path rows
  require real supported checks and remain UNBOUND if unavailable. Fresh authorized
  recovery cannot retag origin; unrelated ungranted recovery discloses no private input.

## ARNA-11 — Terminal evidence and another operation survive old callbacks

- Sources: R3/R6/R7; B §3/§4.2/§5.1/§5.3; P §1/§8; OM;
  Q L2/L4, Q-DB-02, Q-SEC-04, Q-RES-02, Q-NAV-03/07. N4/N5.
- Input/actions: operation B/I3 now pending; retained A/I1 callback. Independently
  retain exact consumption/original-result evidence for A or exact permanent
  retirement with original-business noncommit unresolved. Include an observed local
  retired presentation where supported. Deliver A's old negative, older unconsumed
  issuance and stale completion after navigation/account transition to B; reopen.
- Expected: B/I3 keeps its exact unresolved binding/input. A's witnessed terminal
  receipt, result/attestation and history remain equal under their existing public
  representation. Presentation cannot erase consumed evidence or establish
  noncommit; old callbacks cannot mutate B or retag actor/drawer. Permanent retirement
  with unresolved noncommit does not authorize replacement; even satisfied existing
  prerequisites require a separate explicit ceremony. No replay or new business.
- Boundary: supplied terminal fixtures check preservation, not authentic endpoint,
  positive native business acceptance or a successful replacement campaign.

## ARNA-12 — UNBOUND endpoint/replay/lost-negative guard schedules

- Sources: R1–R3/R5/R7/RL; B §5.1–5.4; Q L3/L5, Q-RES-01/02/04.
  N3/N4/N5. Native/endpoint schedules are UNBOUND in this increment.
- Received-refusal row: establish no prior accepted copy; actually refuse I1/D1
  before admission, deliver exact negative, then release the refusal and queued
  activity. Expected no later accepted/executable retirement for D1, no business
  effects and only exact saved completion. Idle, busy or a supplied DTO cannot prove it.
- Accepted-copy row: D1 is already accepted/live; lose reply and trigger one
  reconnect. Expected no silent D2 resend. A later negative for D2, even with
  identical A/I1 coordinates, cannot fence D1 or finish the waiting invocation.
  Keep lookup-only until exact D1 terminal evidence; preserve that evidence.
- Lost-negative row: endpoint refusal exists but its reply is lost before receipt.
  Reopen/reconnect; observe current absence and unconsumed issuance; tap once.
  Expected unresolved/lookup-only, total retirement dispatch remains 1, no new
  reissue/replacement/business. Durable lost-negative recovery/late fence remain
  NOT VERIFIED; request/invocation IDs do not supply them.
- Existing controlled boundaries may verify these safe client observations only.
  Do not add infrastructure or report whole/native/replay/lost-negative completion.
