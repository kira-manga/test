# Retained original admission application cases v1

**PROPOSED; NOT FROZEN. All 16 cases are NOT RUN.** See [scope, observations and
source aliases](README.md) and [fixed fixtures](fixtures.json). Counts below are
effectful producer entries from an independently reset case baseline. All
cases are controlled application-port cases; their native, storage and installed
counterparts remain unrun requirements.

## RDAW-001 — Select and review DATA without effects

- Sources: W bullets 1–3; N Two distinct identities/Complete original context;
  B §§1, 4.1–4.2; Q-SEC-01/05.
- Fixture/actions: list eligible retained `A` and `B`; select/review `A`, refresh,
  select/review `B`, then return to `A`. Repeat with cached approval DATA present.
- Expect: review/action context identifies the exact selected original, including
  its original target/context. Every displayed supported field matches that
  original; equal labels cannot substitute `B` for `A`. Approval entries = 0,
  admission entries = 0, newly retained effect intents = 0. Neither selection,
  review, refresh nor cached approval performs an explicit ceremony.

## RDAW-002 — No eligible retained original refuses fresh work

- Sources: W bullets 1–3/7; O Entry and authority; N Complete original context/
  Additive V2 descriptor profile; Q-SEC-01/07/09.
- Fixture/actions: independently use each `unavailableOriginalVariants` item.
  Attempt selection/review and invoke approval/admission directly as well as
  through offered UI actions. For each `originalMismatchFields` item, use its
  fixed `mismatchReplacementValues` value to change only that fact from `A`
  while the actual controlled retained producer remains bound to `A`; make its
  eligibility response unavailable.
- Expect: unavailable/refused action state; approval entries = 0 and admission
  entries = 0. No replacement original. Public
  DATA, matching labels, a supplied fingerprint, a generic pairing approval,
  incomplete/legacy evidence or `B` cannot create an eligible original.

## RDAW-003 — Explicit named-head approval retains exact intent first

- Sources: W bullets 2–4/8; O Entry and authority; N Complete original context/
  Persistence and recovery; B §§2.1, 4.2; Q-SEC-05/08; UX-07 (approval separation).
- Fixture/actions: review target-proved `A`; explicitly approve using the named
  synthetic head context. Hold the approval-intent retention acknowledgement,
  then acknowledge the exact `approvalA` intent; return approval DATA.
- Expect: while retention is unacknowledged, approval entries = 0. At approval
  entry the retained intent equals `approvalA`, including `A`'s full original
  context and original deadline. Approval entries = 1 for `A`; admission
  entries = 0. Public state may report approval DATA, never admission completion
  or employee authority. Refresh/restoration does not submit admission. Head
  secrets are absent after the ceremony and absent from retained intent/public
  state/diagnostics throughout.

## RDAW-004 — Refused approval-intent storage prevents approval

- Sources: W bullets 4/8; N Persistence and recovery; B §§2.1, 5.4;
  Q-DB-06, Q-SEC-08; REL-10 (storage/no false success).
- Fixture/actions: explicitly approve `A`; independently refuse, report
  unavailable, throw or cancel before the retention acknowledgement.
- Expect: approval entries = 0, admission entries = 0, no reported successful
  approval or admission. The storage/control failure is visible safely; the
  original remains `A`, with no deadline/identity replacement. Leaving or
  restoring the failed flow cannot automatically invoke either effect.

## RDAW-005 — Uncertain approval preserves original without re-signing

- Sources: W bullets 3–4/8; N Persistence and recovery; O Retry, interruption
  and recovery; Q-RES-02/13, Q-NAV-03/07; REL-04/07, UX-06.
- Fixture/actions: retain `approvalA`; enter the approval producer, then lose
  its reply, throw or cancel after entry. Refresh, leave/reenter, lock and
  restore the application using the retained original.
- Expect: the one approval attempt remains tied to `A`; no automatic second
  approval, signing ceremony, admission or replacement. Unknown approval is
  not displayed as confirmed. Original identity/context/deadline survive;
  head secrets do not. No native approval-recovery API is invented here.

## RDAW-006 — Admission needs its own explicit action and prior intent

- Sources: W bullets 3–6; O Entry and authority/Retry, interruption and
  recovery; B §§2.1, 4.2; Q-RES-02, Q-SEC-05.
- Fixture/actions: start with approval DATA for `A`, admission unattempted.
  Review/refresh/restore, then separately invoke admission. Delay retention of
  `admissionA`, acknowledge it, and allow admission entry.
- Expect: before the explicit action, admission entries = 0. While retention
  is unacknowledged, admission entries = 0. At producer entry, acknowledged
  retained intent equals `admissionA`; its action differs from `approvalA`
  while its full original definition remains exactly `A`. Admission entries
  = 1 for `A`; new approval entries = 0. Returned admission DATA alone cannot
  set `ORIGINAL_ADMISSION_CONFIRMED`; outcome lookup supplies completion.

## RDAW-007 — Refused admission-intent storage prevents admission

- Sources: W bullet 4; O Retry, interruption and recovery; B §§2.1, 5.4;
  Q-DB-06; REL-10.
- Fixture/actions: approved DATA for `A`; explicitly admit; independently
  refuse, report unavailable, throw or cancel before retention acknowledges.
- Expect: admission entries = 0, approval entries = 0, no reported admission
  completion. Preserve `A` and prior retained evidence; report the storage
  failure safely. Refresh/leave/restoration does not turn failure into a call.
  This case makes no claim that storage refused durably in production.

## RDAW-008 — Every attempted admission failure recovers by lookup only

- Sources: W bullets 5–6/8; O Retry, interruption and recovery;
  Q-RES-02/04, Q-NAV-03; REL-04, UX-06.
- Fixture/actions: retain `admissionA` and enter admission once. Independently
  return each `admissionReplyVariants` outcome. Trigger recovery, refresh,
  repeated admission action, leave/reenter and restoration. Supply an
  unavailable or apparent-absence original lookup while resolution is pending.
- Expect: total admission entries = 1 for `A`, no second entry for any original,
  approval entries = 0. Recovery uses only exact-original outcome lookup for
  `A`; no lookup of `B`. Failure, exception, lost reply or apparent absence
  remains `OUTCOME_UNRESOLVED` until a conclusive matching original outcome.
  No retry, re-signing, renewal or inferred rollback follows from the reply.

## RDAW-009 — Busy and duplicate actions cannot enqueue another effect

- Sources: W bullets 3/5/8; O Retry, interruption and recovery;
  Q-NAV-03, Q-RES-01/02.
- Fixture/actions: independently hold approval entry or admission entry for
  `A` pending. Issue repeated/reentrant explicit actions, refresh and leave/
  reentry callbacks before release. Then finish or lose the pending reply.
- Expect: approval variant has approval entries = 1 and admission entries = 0;
  admission variant has admission entries = 1 and approval entries = 0.
  No deferred duplicate effect occurs after release. Busy/error state keeps
  the original identity, and any attempted-admission recovery remains lookup
  only for `A`. The producer's real single-use enforcement is separate proof.

## RDAW-010 — Restoration resolves the attempted original, not latest DATA

- Sources: W bullets 3/5/8; O Retry, interruption and recovery; N Persistence
  and recovery; Q-RES-02/09/13, Q-NAV-06/07; OWN-02, REL-04/07, UX-06.
- Fixture/actions: restore `restorationA` after an admission attempt. List/review
  now offers `B` as latest/same-label DATA and retains stale UI approval for it.
  Restore again; request outcome recovery without another approval/admission.
- Expect: restored unresolved identity remains exactly `A`, including original
  action/request and authority context. All recovery lookup identities equal
  `A`; lookup of `B` = 0. New approval/admission entries = 0. No renewed expiry,
  new SDK identity, replacement intent or automatic admission. Head secrets
  are absent and unresolved identity cannot leak into another user's authority.

## RDAW-011 — Terminal journal labels cannot establish native completion

- Sources: W bullets 5–6; O Atomic protected effects/Retry, interruption and
  recovery; B §§5.3–5.4; Q-DB-03/04, Q-RES-02; REL-04/10.
- Fixture/actions: independently restore attempted `A` with each
  `journalLabelVariants` label. Supply missing/unavailable/conflicting original
  outcome lookup; include a journal success label plus public admission-success
  DATA and a journal no-effect label plus apparent absence.
- Expect: no `ORIGINAL_ADMISSION_CONFIRMED` or confirmed-no-effect conclusion
  from journal/DATA/absence. State remains `OUTCOME_UNRESOLVED`, native lookup
  stays bound to `A`, and new approval/admission entries = 0. No deletion,
  repair, relabeling or replacement is used to hide the unresolved outcome.

## RDAW-012 — Matching native-original lookup alone resolves display

- Sources: W bullets 5–7; O Atomic protected effects/Retry, interruption and
  recovery; N Current authority and exact physical lifetime; B §§1, 5.3;
  Q-RES-02, Q-SEC-09; REL-04.
- Fixture/actions: independently restore attempted `A`; supply controlled
  lookup facts `confirmedAdmittedA` or `confirmedNoEffectA`. Then review,
  refresh, restore and invoke the old admission action again.
- Expect: matching authoritative-original admitted outcome displays
  `ORIGINAL_ADMISSION_CONFIRMED` for `A`; matching authoritative-original
  unused/no-child or settled-rollback outcome displays
  `ORIGINAL_NO_EFFECT_CONFIRMED`, never admitted. New approval/admission entries
  = 0 in both variants, including after no-effect confirmation. No session,
  permission or remote trust is created. Controlled outcome facts do not prove
  actual native witness/history/commit/settlement in production.

## RDAW-013 — Mismatched native outcome cannot replace the unresolved original

- Sources: W bullets 1/5–7; O Entry and authority/Retry, interruption and
  recovery; N Complete original context/Persistence and recovery;
  Q-SEC-01/09, Q-RES-02.
- Fixture/actions: restore attempted `A`; supply apparently completed lookup
  DATA for `B`. Independently change each `originalMismatchFields` fact in an
  otherwise apparently completed `A` response using its fixed replacement
  value. Also make retained `A`
  unavailable while a matching-label `B` is available.
- Expect: `A` remains `OUTCOME_UNRESOLVED`/unavailable for completion; no false
  admission/no-effect conclusion and no adoption of `B`. New approval/admission
  entries = 0. Queries do not switch to `B`; original identifiers/context/
  deadline remain preserved without repair or re-signing.

## RDAW-014 — Stale displayed approval cannot bypass producer refusal

- Sources: W bullets 2–3/7; O Entry and authority/Atomic protected effects;
  N Complete original context; B §§4.2, 5.2; Q-SEC-01/05/06/09;
  CFG-02 (stale approval invariant).
- Fixture/actions: show approved DATA for `A`; explicitly admit after retention.
  Independently have the actual controlled producer refuse for current head
  revocation, original expiry, wrong Master/owner, changed original definition,
  changed protected census or already-used original. Resolve only by original
  lookup, supplying conclusive no-effect only when the lookup actually does so.
- Expect: admission entries = 1 for `A`; no bypass/replacement call or reapproval.
  A refusal response alone is unresolved; matching settled original no-effect
  lookup may resolve it as no effect. No admission completion/employee authority
  follows from stale UI DATA. This verifies propagation/application control,
  not that production actually checks authority, census or settlement.

## RDAW-015 — Ceremony cleanup preserves unresolved identity

- Sources: W bullet 8; N Persistence and recovery; B §§3, 4.2, 5.4;
  Q-SEC-03/04/08, Q-NAV-04/07; OWN-02, REL-07, UX-06/07.
- Fixture/actions: supply an ephemeral synthetic head secret only through the
  ceremony input; independently finish successfully, refuse, throw or cancel.
  Repeat lock/Back/account-switch/restoration with an uncertain approval or
  attempted admission. Observe public state, retention records, route data
  and safely captured diagnostics without recording the secret itself.
- Expect: after ceremony exit/lock/session transition, retained head-secret
  presence = false; public/intent/route/diagnostic secret presence = false at
  all times. Original `A` and its unresolved context remain retained, attributed
  and recoverable through authorized controls. No automatic effect follows
  cleanup or reentry; attempted-admission recovery queries only `A`.
  This does not qualify platform key stores, memory erasure or crash reporting.

## RDAW-016 — Conflicting retained context refuses repair or fresh work

- Sources: W bullets 1/4–8; O Retry, interruption and recovery;
  N Complete original context/Persistence and recovery; B §§5.4, 10;
  Q-DB-02/06, Q-RES-13.
- Fixture/actions: restore a recognizable original `A` with conflicting saved
  original/intent context, unsupported retained data, or a failed intent read.
  Offer eligible `B`, refresh, leave/reenter and directly request approval or
  admission against the conflicting recovery flow.
- Expect: unavailable/unresolved state, new approval entries = 0, new admission
  entries = 0. Preserve the recognized unresolved identifiers/evidence unchanged;
  no deletion, accepting fallback, overwrite, identity adoption, renewal or
  repair makes fresh work available. No native completion is displayed. This
  case neither invents recovery for unreadable identity nor proves corruption
  handling of a real persistence format.
