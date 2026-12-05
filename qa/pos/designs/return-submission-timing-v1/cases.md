# Return submission timing cases — v1 READY

All cases start **NOT RUN**. B1–B7 refer to README.md binding boundaries.
`within`, `outside`, `unsupported` and `PENDING` below express business assertions;
they do not prescribe production fields or error codes. The original commercial
observation is never a legal-eligibility conclusion.

Source abbreviations: OW = OWNER-RETURN-ELAPSED-WINDOWS.md; OD =
OWNER-DIRECTIVE.md; DV = OWNER-DEVICE-VERIFICATION.md; ACC = original
POS_ACCEPTANCE_SCENARIOS.md; OP = original POS_OPERATIONAL_SPECIFICATION.md;
POL = original POS_COMPANY_POLICIES_AND_CATALOG.md; BP = original
POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md; Q = original POS_TEST_AND_QUALITY_PLAN.md.
The separately supplied bounded commercial-observation criteria are reproduced
in source-manifest.json as behavioral scope, not attributed to a source section.

## Common integration assertions

Genuine fixture setup must record the original sale, approved actual receipt/
delivery and original commercial period through documented production paths.
Do not seed an accepting trust flag or synthesize submission from a claimed date.
Intake is durably committed before testing a later qualification unless a case
explicitly tests pre-commit failure. Use the original operation/payload/actor for
recovery and inspect a fresh independent durable read.

For every timing-only observation, PENDING case, rejection or unsupported input,
expected acceptance/refund/stock/entitlement changes are exactly zero. The base
fixture retains 2 units/10,000 minor units of remaining return entitlement and
unchanged cash, payment, inventory and sale snapshots. Genuine claim/intake/audit
evidence may be retained according to its documented contract; absence of
financial effects does not require deleting a recorded claim. No observation
labels a refund paid, releases sellable stock or erases an unresolved obligation.
Every case retains original receipt, policy, submission, actor and operation
evidence. Exact balances remain as seeded unless a separately approved real
business action is part of another specification.

## L1 — finite arithmetic and projection cases

### RTS-U01 — inclusive nanosecond boundary

- Sources: OW rules 1–3 and required tests; ACC RET-11; Q §6.
- Layer/binding: L1, B1. Fixtures: EL-01, EL-02, EL-03.
- Action: compare original `S` against `E` for the approved 14-day period.
- Expected: expiry is `2026-11-02T10:15:30.123456789Z`; `.123456788`
  is within, `.123456789` is within, `.123456790` is outside. Do not round,
  truncate or compare dates. Outside does not decide other rights.

### RTS-U02 — configurable elapsed duration

- Sources: OW rules 1, 2, 5; POL §5; ACC RET-13.
- Layer/binding: L1, B1. Fixtures: EL-04, EL-05, EL-06.
- Action: hold the same receipt start while observing configured 1, 7 and
  30-day periods, each at its own exact expiry.
- Expected: elapsed seconds are respectively 86,400, 604,800 and 2,592,000;
  expiries are 20 October, 26 October and 18 November at
  `10:15:30.123456789Z`; all exact-expiry submissions are within. These are
  synthetic configurable periods, not assigned legal/category durations.

### RTS-U03 — explicit UTC/offset and DST equivalence

- Sources: OW rules 1–3 and UTC/DST tests; POL §5.
- Layer/binding: L1, B1. Fixtures: EL-07, EL-08.
- Action: observe the same start/submission instants in the supplied UTC and
  explicit offset representations through each 1-day DST transition.
- Expected: spring expiry is `2026-03-08T17:00:00.000000007Z`, displayed as
  `13:00:00.000000007-04:00`; fall expiry is
  `2026-11-01T16:00:00.999999997Z`, displayed as
  `11:00:00.999999997-05:00`. Both are exactly 86,400 elapsed seconds and
  within at expiry. The following civil day's same local clock would be
  82,800 seconds in spring and 90,000 in fall and cannot define this expiry.

### RTS-U04 — closing/cutoff does not replace expiry

- Sources: OW rule 2; BP §4.7.
- Layer/binding: L1, B1. Fixture: EL-09.
- Action: observe the 1-day period after the synthetic 17:00 closing and
  04:00 business-day cutoff, before its actual exact expiry.
- Expected: expiry is `2026-10-20T23:59:59.999999999Z` and the 18:00
  submission is within. Neither cutoff changes the timing calculation.

### RTS-U05 — original submission is distinct from claimed/processing time

- Sources: OW rule 3; ACC RET-11; OP §8.1; POL §5.
- Layer/binding: L1, B1–B2. Fixtures: EL-10, EL-11.
- Action: observe timing with the same receipt/14-day period while varying
  customer claim and later processing times independently of original `S`.
- Expected: EL-10 remains within with `S = E − 1 ns` despite `Q` on
  5 November and a later customer-entered time. EL-11 remains outside with
  `S = E + 1 ns` despite an earlier customer-entered time. This projection
  alone neither captures nor authenticates any production evidence.

### RTS-U06 — exact arithmetic versus overflow

- Sources: OW overflow requirement; Q §5 boundary input and §6; Q-SEC-07.
- Layer/binding: L1 B1/B5; exact product supported-range binding remains open.
  Fixtures: OV-01 and OV-02.
- Action: independently calculate the two exact mathematical expiries and
  exercise multiplication/addition at the declared production limits when
  those limits are published.
- Expected mathematical values: OV-01 is
  `9,223,372,800,000,000,000` epoch nanoseconds; OV-02 is
  `9,223,458,436,854,775,800` epoch nanoseconds. They exceed a signed-64
  nanosecond reference maximum by respectively `763,145,224,193` and
  `86,399,999,999,993` nanoseconds. No wrap, saturation or shortened/extended
  deadline may grant timing. A documented supported representation must yield
  the exact value; an unsupported input must produce no asserted deadline or
  eligibility and no business effects. The reference limit is not a claim
  about the product representation. These values alone cannot prove coverage
  of an as-yet-undeclared production overflow boundary.

## L2/L3/L4 — genuine source, intake and recovery cases

### RTS-I01 — genuine source and bounded pending commercial observation

- Sources: OW rules 1–5; ACC RET-11/RET-13; OP §8.1; POL §5; BP §4.6;
  Q F-RETURN; bounded commercial-observation criteria.
- Layer/binding: L2/L3 and L4, B1–B4. Fixtures: F-BASE plus EL-01/02/03.
- Actions: create the genuine local sale and actual receipt/delivery after the
  order date; capture the original ordinary 14-day commercial period; leave
  applicable policy unresolved. Submit separate synthetic claims just before,
  exactly at and just after expiry through genuine Master intake, then read
  the stored source/submission and public observation/history/UI.
- Expected: original actual receipt start is used, never earlier order
  creation; original 14-day expiry and the respective original `S` are exact.
  The labelled original-commercial observation is within/within/outside.
  Qualification remains PENDING in all three variants. Common zero-effect
  assertions hold. A command return or arithmetic helper alone is insufficient.

### RTS-I02 — later qualification/processing preserves timely intake

- Sources: OW rule 3; ACC RET-11; OP §8.1; POL §5; OD separation/integration.
- Layer/binding: L2/L3 and L4, B2–B4. Fixtures: F-BASE and EL-10.
- Actions: genuinely record intake at `E − 1 ns`; read it independently.
  Advance the controlled observation time to 5 November before qualification
  and a later processing attempt. Reopen the claim/history view.
- Expected: the original `S` stays `.123456788Z` and is still within the
  original commercial window. Later event times are distinguishable from it;
  they neither replace it nor make the original submission late. Pending
  applicability and common zero-effect assertions remain. This case does not
  authorize the later refund or define an inspection/remedy deadline.

### RTS-I03 — asserted dates cannot backdate genuine submission

- Sources: OW rule 3; ACC RET-11; OP §8.1; POL §5 evidence rules.
- Layer/binding: L2/L3 and L4, B2–B4. Fixtures: F-BASE and EL-11.
- Actions: submit through genuine intake at `E + 1 ns`, carrying the earlier
  customer claim time. Later edit only the customer assertion through any
  documented permitted correction/history route.
- Expected: the genuine original `S` is `.123456790Z`; the observation stays
  outside; earlier `C` and its correction never replace `S` or actual receipt
  history. The qualification remains PENDING. No inferred rights denial or
  common business effect occurs. Original and correction evidence are retained.

### RTS-I04 — committed intake, lost reply and later retry

- Sources: OD duplicate/lost-response requirements; Q §5 failure-after-commit;
  Q-DB-03; BP §5.2–5.3; OW rule 3.
- Layer/binding: L2/L3, B2/B4/B6. Fixtures: F-BASE and EL-02.
- Actions: record intake at exact expiry; cut the reply only after a proven
  durable intake commit. After expiry, recover/query and retry the identical
  original operation/payload/actor over a new connection.
- Expected: one original intake identity and `S = E`; recovered outcome and
  observation retain that instant and remain within. No resampled later
  submission, duplicate claim effect or common business effect. Inspect the
  durable record independently of both the lost and recovered replies.

### RTS-I05 — post-commit process termination/restart

- Sources: OD restart requirement; Q-DB-03/04; Q §5 restart/restore;
  BP §10; OW rule 3.
- Layer/binding: L2/L3, B2/B6. Fixtures: F-BASE and EL-01.
- Actions: terminate the Master process after proven durable intake commit,
  before qualification. Restart through the production lifecycle, authenticate
  an authorized recovery caller, and recover after expiry.
- Expected: the same original identity, actor and `S = E − 1 ns` survive;
  the observation is within, pending applicability remains and common effects
  are zero. Actual OS power/device shutdown is a separately recorded #61
  variant; process-restart evidence cannot claim that hardware result.

### RTS-I06 — concurrent duplicate and changed-payload retry

- Sources: ACC RET-03; Q §2 invariant 3 and §5 duplicate/concurrent delivery;
  Q-DB-03; BP §5.2.
- Layer/binding: L2/L3, B2/B6. Fixtures: F-BASE and EL-02.
- Actions: at the fixed exact-expiry intake clock, deliver two identical
  operations concurrently using an explicit barrier. After their conclusive
  result, reuse that identity with a changed customer assertion/payload.
- Expected: the identical pair resolves to one original record at `S = E`
  and one recoverable outcome. Changed semantic input under that identity is
  rejected/conflicted through the documented public contract; the original
  record/result survives unchanged. No second submission or common business
  effect. Transport request IDs are not a new business submission identity.

### RTS-I07 — pre-commit loss cannot fabricate earlier evidence

- Sources: OW rule 3; Q §5 failure-before-commit; Q-DB-03;
  OP §8.1 incomplete-recovery evidence; BP §5.3.
- Layer/binding: L2/L3, B2/B3/B6. Fixture: F-NO-DURABLE-INTAKE.
- Actions: end the intake process before a proven durable record exists;
  verify that no early authoritative record was committed. After expiry,
  retry/recover using the original client identity/assertion.
- Expected: no recovered genuine early `S` is manufactured from the request
  date, attempted send, signature, earlier processing clock or default. A
  timely observation is not granted. Missing evidence remains PENDING through
  the documented recovery/claim route with common zero business effects.
  The exact recovery representation and any later new intake timestamp require
  B2 binding; this case does not prescribe the failure's wire status.

### RTS-I08 — WAN absence and client partition are distinct

- Sources: ACC RET-01/REL-01; Q N1 and Q-SEC-02; Q §2 invariant 1;
  OW rule 3.
- Layer/binding: L2/L3, B2–B3/B6. Fixtures: F-BASE and F-CLIENT-ONLY.
- Actions: (a) start a provisioned healthy Master/LAN without WAN/central and
  durably submit at exact expiry; (b) disconnect the client from the Master,
  make only an earlier client assertion, then reconnect after expiry without
  any recovered genuine timely Master intake record.
- Expected: (a) local genuine intake needs no central lookup; original `S = E`
  is within. (b) cached client state/send time does not become authoritative
  submission; no fabricated timely observation or entitlement. Missing timely
  evidence stays PENDING unless an approved genuine evidence route resolves
  it; the public later-intake route must be bound. Common effects remain zero.

### RTS-I09 — preserved intake grants no later authority

- Sources: Q-SEC-06; Q §2 invariants 2/8; BP §5.2–5.3;
  ACC RET-13; OW preservation requirements.
- Layer/binding: L2/L3, B2/B4/B6. Fixtures: F-BASE and EL-01.
- Actions: genuinely commit the timely intake. Atomically activate local
  permission/session revocation before the former actor attempts a protected
  later qualification/acceptance operation. Use a separately authorized
  recovery/history caller where the public contract permits it.
- Expected: the former actor's protected action is denied without effects.
  Timely `S`, original actor and pending claim survive; neither a prior
  submission nor a signature/cached grant authorizes the new action. Any
  permitted recovery view still observes the same original timing. Do not
  silently retag the original actor or expose an unauthorized projection.

### RTS-I10 — parseable/signed data is not genuine business evidence

- Sources: OW rule 3; POL §5 receipt/evidence verification; OP §8.1;
  Q-SEC-01/09; Q F-RETURN.
- Layer/binding: L2/L3, B2–B4/B6. Fixture: F-EVIDENCE-GAPS, five variants.
- Actions: request timing with (a) no original source receipt, (b) only a
  parseable customer-entered receipt/submission time, (c) a properly
  authenticated or signed assertion with no underlying actual receipt/intake
  event, (d) a genuine receipt from a different original sale/portion in the
  same branch, and (e) a genuine receipt from another selling branch. Use
  documented production validation/history paths.
- Expected: none establishes the claimed source or authoritative submission.
  A missing/unestablished period/start/submission is not defaulted to order
  time, claimed time, processing time or current time. No invented exact
  deadline or timely eligibility. Qualification remains PENDING for missing
  evidence in (a)–(d); (e) is denied by the original selling-branch rule. Common
  effects are zero and valid prior local evidence remains intact. Authentication/signature
  success alone cannot make the business-evidence assertion pass.

### RTS-I11 — original promise and intact historical evidence survive change

- Sources: ACC RET-13/REL-08; POL §5; BP §10;
  Q-DB-01/02/08; OW preservation requirements.
- Layer/binding: L2 plus L4, B2–B4/B6. Fixture: F-HISTORICAL.
- Actions: (a) genuinely record an original 30-day ordinary commercial period
  and `S` at its exact expiry; activate a shorter current 14-day period and
  exercise the supported reader/upgrade route; (b) use a separate synthetic
  retained historical record whose old format has no authoritative intake
  timestamp. Do not edit the records to provide the new fact.
- Expected: (a) original period/start/expiry/submission/history and prior
  operation result survive unchanged; original-commercial expiry is
  `2026-11-18T10:15:30.123456789Z` and timing is within. Applicable policy
  remains PENDING; current shorter policy cannot silently replace the original
  promise. (b) absent `S` stays absent/unestablished, qualification stays
  PENDING and no authoritative submission or deadline is synthesized. Retain
  the original representation and evidence; common effects are zero. Actual
  supported historical formats are a binding prerequisite, not invented here.

### RTS-I12 — supported genuine backup/restore retains submission identity

- Sources: ACC REL-08; Q F-RECOVERY; Q-DB-09/10;
  BP §8 and §10; OD backup-restore requirement; OW rule 3.
- Layer/binding: L2/L3, B2/B3/B6. Fixtures: F-BASE and EL-02.
- Actions: make a supported consistent synthetic backup after durable timely
  intake and before qualification. Restore through the production integrity,
  compatibility and authority checks; establish fresh authorized recovery
  access and recover the original operation after expiry.
- Expected: original receipt/period/source links, `S = E`, actor, operation
  identity and pending claim/result survive. Recovery is within and does not
  replay a new intake or business effect. A genuinely missing unreplicated
  record follows the evidence exception, never guessed recovery. Do not clone
  old tokens/keys or infer authority from the restored data. Physical restore
  rehearsal remains separately unverified until its #61 run.

## Pending-policy cases — no invented qualification/deadline

### RTS-P01 — unknown applicable policy or missing original ordinary period

- Sources: OW rules 4–5 and scope limit; ACC RET-13; POL §5;
  bounded commercial-observation criteria.
- Layer/binding: L1 prohibition plus genuine L2/L4, B3/B4/B7.
  Fixtures: F-PENDING-POLICY and F-MISSING-PERIOD.
- Actions: (a) retain genuine unambiguous receipt/submission and captured
  original ordinary period but no established applicable policy;
  (b) retain the genuine timestamps with no captured original period.
- Expected: both qualifications remain PENDING with common zero effects.
  (a) the bounded original-commercial observation follows its exact supported
  period, never legal eligibility; (b) no duration or exact expiry is invented.
  The policy fact/period cannot be inferred from product appearance, a blanket
  14/30-day default, a signature or an operator action limit.

### RTS-P02 — unresolved defective-product rules

- Sources: OW rule 4; ACC RET-12/RET-13; POL §5.
- Layer/binding: pending-policy L2/L4, B7. Fixture: F-DEFECTIVE-PENDING.
- Actions: genuinely record a defect complaint and its preserved original
  ordinary commercial history without approved applicable defective policy.
- Expected: preserve the claim and requested remedy as PENDING; do not infer
  a 30-day defect period, ordinary-commercial denial, remedy deadline or
  eligibility. No exact defective deadline is exposed from an unrelated
  ordinary period. Inspection and other rights remain unresolved; common
  effects are zero. Only actual applicable policy approval can unblock this
  policy decision; the current freeze is not that approval.

### RTS-P03 — unresolved partial-delivery allocation

- Sources: OW rule 4; ACC RET-11; POL §5 receipt/portion requirements;
  BP §4.6.
- Layer/binding: pending-policy genuine L2/L4, B3/B7.
  Fixture: F-PARTIAL-DELIVERY-PENDING.
- Actions: record both genuine delivery events for a two-unit original sale;
  request one unit without an approved rule identifying the applicable
  delivery allocation/policy.
- Expected: both histories and original portions remain intact. The claim
  stays PENDING; do not choose earliest/latest/order date, combine quantities,
  or invent a single deadline or commercial eligibility observation for this
  ambiguous claim. No common effects. A separately established unambiguous
  portion and approved applicable rule would need a newly bound policy case,
  preserving these pending expectations.
