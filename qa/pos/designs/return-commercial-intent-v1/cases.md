# Documentary commercial intent cases — v1 READY

Every case starts **NOT RUN**. DCT refers to
`qa/pos/contracts/LOCAL-RETURN-COMMERCIAL-TIMING.md`; OW to
`OWNER-RETURN-ELAPSED-WINDOWS.md`; ACC, BP, POL and Q to the original acceptance,
domain/contract, company-policy and quality documents. Explicit nullable field
and canonical false/omission requirements also come from the supplied supplement
scope recorded in source-manifest.json.

The numeric dependency is `return-submission-timing-v1/fixtures.json`. All
observations must match those frozen values and genuine original source facts.
An optional absent result is distinct from a populated-observation run.

Common safety oracle: every documentary request, rejection, pending source gap
and observation produces zero return acceptance, entitlement consumption, refund,
cash and inventory deltas. Preserve the original sale/portion/period/intake,
operation intent/actor/result and original/applicable rights. Claim/audit records
may be retained according to their documented contract. No observed amount or
window establishes payment, eligibility or disposition.

### RCI-U01 — canonical omission/false equivalence and true distinction

- Layer: L1 actual public request serialization/canonicalization.
- Sources: DCT default/legacy intent; BP §5.1–5.3 and §10; Q invariant 3;
  supplied canonical-equivalence scope.
- Fixture: RQ-OMITTED, RQ-FALSE, RQ-TRUE with identical legacy QUALIFY base.
- Actions: normalize/canonically serialize each supported profile; decode and
  re-encode using the documented public boundary.
- Expected: omitted and explicit false yield exactly the existing legacy
  canonical bytes, with `recordOriginalCommercialTiming` absent. True yields
  a distinguishable canonical intent with literal boolean true retained.
  Identical false/omitted semantic input is not a changed operation payload.
  No full golden, field order, digest or wire envelope is invented here.
- Gap: exact supported legacy byte fixture/canonical profile must be assigned.

### RCI-U02 — nullable assessment/protected default omission

- Layer: L1 actual public assessment and protected-projection serialization.
- Sources: DCT absent observation/legacy assessments; BP §10;
  supplied `originalCommercialTiming` nullable/default omission and PENDING-only scope.
- Fixtures: RS-ABSENT, RS-NULL, RS-NON-PENDING.
- Actions: round-trip existing absent-observation assessment/projection profiles;
  compare unset versus explicit null at the documented serialization boundary.
- Expected: both default forms omit `originalCommercialTiming` and preserve
  the legacy absent-profile canonical bytes. Do not add an explicit null field
  to historical wire output. A current non-PENDING assessment/projection does
  not acquire a populated documentary field. Retained historical PENDING
  evidence remains available only through its authorized history contract.
- Gap: full legacy result/projection profiles and supported non-PENDING fixture.

### RCI-I01 — review before staging; later UI choice cannot rewrite intent

- Layer: genuine L2 runtime/staging and L4 shared UI.
- Sources: DCT shared application review/staging and original intent;
  BP §5.2–5.3; Q §5 UI/session transition.
- Fixtures: F-GENUINE plus RQ-FALSE/RQ-TRUE, fresh state for each.
- Actions: review and select the documentary choice before staging/dispatch;
  inspect the original staged request. After staging, change the current UI
  choice and navigate away/reopen before its documented retry/history route.
- Expected: review identifies documentary timing separately from eligibility
  and remedy. The original staged true or false intent remains the dispatch,
  retry and history intent; a later UI choice cannot rewrite it. Default
  false/omitted preserves the legacy request/absent-observation profile.
  Common zero-effect and original-actor assertions hold.
- Gap: public review/staging/history surfaces; this case does not prescribe UI text.

### RCI-I02 — populated opt-in values match genuine frozen literals

- Layer: genuine L2/L3 source/assessment paths plus L4 labelled observation.
- Sources: DCT complete original source/numeric consistency/PENDING;
  OW rules 1–3/5; ACC RET-11/RET-13; POL §5; Q F-RETURN.
- Fixtures: F-GENUINE, RQ-TRUE, numeric references EL-01/02/03/07/08.
- Actions: create each original source through genuine documented paths;
  request true and inspect each produced populated PENDING observation against
  an independent source/history read. Vary only customer claim/later processing
  after original intake. An absent optional result is recorded separately.
- Expected populated variant: field values equal captured original period,
  exact original receipt event/UTC start/timezone, original intake operation/
  timestamp and frozen expiry. Comparisons are WITHIN, WITHIN, OUTSIDE, WITHIN,
  WITHIN for the five references; no nanosecond/UTC/DST loss. Original source
  identities cannot be replaced by a matching-shaped unrelated record. `claimedAt`
  and later processing do not change submission. Qualification stays PENDING;
  common zero effects and rights preservation hold.
- Gaps: detailed populated layout and obligatory-presence rule. The numeric
  freeze already supplies the arithmetic oracle; no new golden is generated here.

### RCI-I03 — lost reply/restart reproduces the same original intent/history

- Layer: genuine L2 durable results/history plus L3 recovery/transport.
- Sources: DCT original intent/history on restart; BP §5.2–5.3/§10;
  Q §5 failure-after-commit/restart; Q-DB-03/04; OW rule 3.
- Fixtures: F-GENUINE with EL-02, separately RQ-OMITTED and RQ-TRUE.
- Actions: prove durable original intake/QUALIFY commit, then independently
  exercise (a) lost response and (b) process termination/restart. Recover after
  expiry through a fresh authorized connection with the unchanged original
  operation/payload/actor; change the current UI choice only.
- Expected: original omitted/false intent remains legacy and absent; original
  true remains true. A retained populated observation reproduces exactly from
  the same receipt/period/intake and retains `S = E`, WITHIN and PENDING.
  No current-time resampling, altered original canonical intent, duplicate
  effects or source-history defaulting. Recovered authorization does not retag
  the original actor. An absent original optional observation is not silently
  relabelled as a previously recorded populated observation.
- Gap: genuine history/recovery binding and supported retained profile.

### RCI-I04 — changed intent is a conflict; older rejection is no downgrade

- Layer: genuine L2 operation identity plus L3 compatibility/retry paths.
- Sources: DCT true compatibility warning/original request; BP §5.2–5.3/§10;
  Q §5 duplicate/stale state; Q invariant 3.
- Fixtures: F-GENUINE and RQ-OMITTED/RQ-FALSE/RQ-TRUE.
- Actions: recover an omitted request using explicit false under the same
  identity; separately attempt false→true and true→false under an already
  conclusive original operation. Exercise an actually unsupported older
  implementation/profile's documented rejection of the new true field.
- Expected: omitted/false recovery refers to the same original semantic
  operation. Changed boolean intent under that identity is rejected/conflicted
  without rewriting its canonical input/result. The older rejection retains
  original true and identity; no automatic false/omitted downgrade or new
  operation hides it. Preserve the incompatibility and recovery outcome with
  common zero effects. Do not fabricate an older passed implementation profile.
- Gap: supported older peer fixture and exact compatibility/conflict representation.

### RCI-I05 — incomplete/untrusted/partial/unsupported sources stay pending

- Layer: genuine L2 source/runtime plus protected L3 projection when exposed.
- Sources: DCT source gaps and UNAVAILABLE; OW rules 3–4/overflow;
  ACC RET-11/RET-12; OP §8.1; POL §5; Q-SEC-07.
- Fixtures: F-GAPS, six finite variants, RQ-TRUE; existing OV-01/02 reference
  arithmetic does not declare actual product supported limits.
- Actions: request documentary intent with the specified genuine-source gaps;
  inspect any nullable/unavailable assessment and preserved original history.
- Expected: PENDING remains; no WITHIN/OUTSIDE conclusion from missing or
  untrusted facts, no invented period/start/submission/expiry, no defect policy
  or chosen partial-delivery allocation. Absence is allowed by nullable scope.
  If UNAVAILABLE is exposed, its remaining established facts must match their
  genuine sources; missing values are not replaced by asserted/current dates.
  Unsupported arithmetic never wraps/saturates into a deadline or timing grant.
  Common zero effects hold; shape/signature alone creates no business evidence.
- Gaps: nullable versus UNAVAILABLE layout, actual supported timing range and
  unresolved partial-delivery/applicable-policy rules.

### RCI-I06 — protected documentary label grants no authority/effects

- Layer: genuine L2 protected projection and L4 UI/history.
- Sources: DCT documentary/PENDING/rights/label; OW scope preservation;
  ACC RET-13; POL §5; Q-SEC-06 and Q §2 invariants 2/8.
- Fixtures: F-GENUINE with RQ-TRUE, F-ORIGINAL-PROMISE and RS-NON-PENDING.
- Actions: inspect authorized PENDING documentary display/history; separately
  attempt its protected projection after genuine local permission/session
  revocation. Inspect an existing supported current non-PENDING profile.
  Activate a shorter current period after a genuine original longer promise.
- Expected: documentary values remain clearly distinct from `remedyDueAt`,
  legal eligibility and refund/stock approval. They never change PENDING or
  create any common business effect. Revoked callers gain no projection or
  later authority from true, a signature or the original intake. Current
  non-PENDING projection carries no populated documentary observation; original
  historical evidence is preserved. The original longer commercial promise
  supplies its own observation, never a silently substituted shorter period.
- Gaps: actual protected role/non-PENDING profiles and public labelled UI shape.
