# Frozen arrival cases — version 2

All eight cases are NOT RUN. Source keys and boundaries are in [README.md](README.md).
[fixtures.json](fixtures.json) supplies exact aliases, original bytes and numbers.

Common invariant: preserve the exact unapproved requester-origin Record A, original
actor/session/drawer, selected Separate rule/publication, original approval issuance,
confirmation, original document bytes and current original-history coordinates,
24-unit observation, delivery/line/source/custody identities and prior retirement I0.
No price or inspection success is invented. Retirement adds no Record/Qualify/Reject/
Dispatch, sellable units, valuation, invoice/payable/payment/cash or PO allocation.
The isolated baseline has no earlier submitted Record; this is fixture setup, not a
business-absence conclusion drawn from a negative reply. Preserve any separately
witnessed terminal result; no client state may erase it.

All cases support PUR/CFG/REL/UX families referenced in README; none closes a whole
original scenario or gate. Count retirement, lookup, approval/reissue, replacement
and each arrival business action independently.

## ARRNA-01 — Persist exact requester-origin Record binding before retirement

- Sources: R1/R3; A Authorization; PR §§2–4/8; B §§3/4.2/5.1;
  Q L2, Q-DB-03, Q-NAV-03. N1/N2/N4.
- Actions: start from captured Record A and I0 history. Explicitly retire selected
  approval A once; hold response. Observe fresh durable I1 before handoff, then
  tap retirement once again and drain the controlled scheduler.
- Expected: I1 differs from I0 and binds the exact Record, selected approval,
  Separate rule and confirmed preview. Dispatch count is 1; repeated tap starts
  authorized lookup and adds 0 dispatch. I1 stays unresolved/lookup-only.
  Common invariants hold, including 2 × 12 = 24 and the unchanged original bytes.
- Boundary: real client journal/controller; actual endpoint origin is separate.

## ARRNA-02 — Exact received negative completes only this invocation and reopens

- Sources: R2–R4/R6; A Physical meaning/Authorization; PR §§1/4/8;
  O §§4/11; B §§3/4.2; Q L2/L4, Q-DB-02/04. N1/N2/N5.
- Actions: receive a dedicated negative attributable to exact I1/D1, persist its
  completion, destroy/reopen journal and controller through a fresh production
  connection and authorized original-requester recovery.
- Expected: only I1 completes as request not accepted. It is not permanent
  retirement, consumption, expiry, usable approval, business absence or replacement
  permission. The recovery state offers separate explicit retirement retry or
  authorized lookup. Original Record/approval/rule/confirmation/originals/history
  and all common observations remain equal. Reopen adds 0 retirement or business.
- Boundary: controlled exact reply + real journal; no native Record acceptance
  or production endpoint refusal/fence claim.

## ARRNA-03 — Generic, accepted, cancelled, lost and lookup replies stay uncertain

- Sources: R2/R3/R5/RL; A Consistency; B §§5.2–5.4; P §8;
  Q L0/L2/L3, Q-RES-02/04. N3/N4/N5.
- Actions: independently deliver each nonconclusive outcome_catalog row through
  the existing public representation/gateway; reopen and tap retirement once.
- Expected: generic denial, busy, unavailable, storage uncertainty, transport
  failure, cancellation, lost/truncated reply, current lookup absence and unconsumed
  issuance leave I1 unresolved/lookup-only. Tap performs lookup, never new dispatch.
  Accepted work may still execute after cancellation; post-commit release failure
  never becomes no-admission. Preserve separately recovered exact terminal receipts.
  Original physical evidence is neither deleted nor newly qualified; common
  invariants hold for this fixture's unsubmitted Record.
- Limit: controlled replies prove client handling only. Lost-negative terminal
  disposition/fencing and actual accepted-work lifecycle remain UNBOUND.

## ARRNA-04 — Another invocation or changed arrival binding cannot release I1

- Sources: R1–R3/R6; A Authorization; PR §§2/4/8; B §§4.2/5.1;
  Q L0/L2, Q-SEC-05/09, Q-RES-02. N4.
- Actions: with I1 saved, independently deliver every mismatch_catalog row using
  its original request/reply association; reopen the journal.
- Expected for every row: I1 and exact Record A remain unresolved/unchanged,
  lookup-only, with common invariants and 0 new retirement/business/reissue/replacement.
  Another invocation with every A coordinate equal still cannot finish I1.
  A D2-only refusal that copies A/I1 cannot fence earlier accepted D1. Coordinate
  equality or absent association has no accepting default.
- Changed rows include approval/business identity, Record quantity/conversion,
  custody/source identity or generation, supplier, original bytes/history,
  Separate rule/publication and confirmed preview. No changed row can substitute
  Direct authorization or rewrite the captured 24 units.
- Limit: unavailable dispatch-origin binding is UNBOUND, not a weaker equality test.

## ARRNA-05 — Same-phase ABA retains a fresh later retirement invocation

- Sources: R1/R3/R4; A Consistency; B §§4.2/5.1;
  Q L2/L4, Q-RES-02, Q-NAV-03. N4/N5.
- Actions: start I1 and durably process its exact negative. Retain an old duplicate.
  Explicitly retry once as fresh I2 with identical Record A/rule/originals/preview.
  Hold I2 reply; deliver the old I1 response while UI again says retirement pending;
  reopen. Finally deliver exact I2 negative.
- Expected: old response/reopen leave I2 unresolved/lookup-only and I1 complete.
  Dispatch count exactly 2, both from explicit actions; phase equality releases
  neither invocation. Final exact reply completes only I2. I0/I1 history, selected
  Separate route, original 24-unit document/input and common observations remain equal.

## ARRNA-06 — Legacy arrival pending record has no accepting invocation default

- Sources: R3/R5/RL; A Consistency; B §§3/4.2/10;
  Q L0/L2, Q-DB-01/02/08, Q-RES-13. N5.
- Actions: restore/reopen a supported older unresolved Record A journal representation
  L1 that retains original evidence but has no invocation identity. Deliver an I1
  negative with equal arrival coordinates; perform one permitted status lookup.
- Expected: L1 stays unresolved/lookup-only, retaining exact original input/evidence.
  No fabricated identity, generation or accepting default finishes it, changes
  Separate to Direct, posts arrival/stock/money or enables fresh retirement.
- Boundary: bounded record handling is core; a shipped migration variant requires
  an identified supported old representation and is UNBOUND if unavailable.

## ARRNA-07 — Save failures preserve arrival evidence and prevent dispatch

- Sources: R1/R3/R5/R6; A Authorization; PR §8; B §§3/4.2;
  Q L2, Q-DB-03/06. N5.
- Initial-save row: fail the fresh invocation write with no commit before handoff.
  Expected retirement dispatch 0; captured Record A, originals, confirmation and I0
  remain durable, with no falsely reported saved completion.
- Completion-save rows: begin with saved unresolved I1 and exact received negative.
  Independently fail before the completion write or roll back a staged write.
  Reopen; tap retirement once. Expected I1 unresolved/lookup-only, preserved originals
  and unchanged common observations; tap performs lookup, adding 0 dispatch.
- Limit: require known uncommitted failure. An error after actual commit is a
  different durable observation. Wrapper-only failures are not native I/O proof.

## ARRNA-08 — Controller requires separate retry and current authority

- Sources: R3/R4/R6/R7; A Authorization/Consistency; PR §§2/8/9;
  O §2; P §§1/8; OM; Q L2/L4, Q-SEC-04/06, Q-NAV-03/07. N1/N2/N4/N7.
- Passive actions: after exact I1 completion, drain once, replay its old response
  once, leave/reenter once and recreate controller from the real journal once.
  Expected automatic retirement, approval/reissue, replacement and Record/Qualify/
  Reject/Dispatch counts all 0; common invariants hold.
- Explicit retry: select retirement retry once, durably saving fresh I2 with exact
  original Record/Separate rule/confirmation before handoff. Tap again while
  unresolved. Expected fresh I2 distinct from I0/I1; repeated tap is lookup.
  Existing current Master session/account/permission checks still apply. Generic
  denial stays unresolved; only an exact I2 negative may finish I2. A no-admission
  completion grants no REQUEST/APPROVE/PERFORM or Direct fallback.
- Stale other-entry row: select Record B/I3, then deliver A/I1's old completion.
  Expected B/I3's own 12-unit input/originals remain unchanged and unresolved; A
  history and any separately witnessed exact terminal receipt are preserved.
  Original actor/session/drawer cannot be adopted by another ungranted user.
- Boundary: actual controller + real journal core; current-Master/native business
  authenticity requires its own bound evidence and stays UNBOUND if unavailable.

## Version 2 fixture binding

All eight case IDs, actions and expected results above are retained from v1.
The exact originals are now the complete distinct bytes of original-A.pdf (A only,
24 units) and original-B.pdf (B only, 12 units), with media application/pdf and
counts/digests in fixtures.json. Read the files themselves; extracted text is not
an original-byte replacement. Preserve each exact ordered selection/history.

Completed I0 and, after its exact response, completed I1 both belong to approval A
and business-Record-A. Retain both before an explicit I2 retry. PDF compatibility
does not grant authority, erase history, fence another invocation or prove native
source/history authenticity. All previous UNBOUND limitations remain.
