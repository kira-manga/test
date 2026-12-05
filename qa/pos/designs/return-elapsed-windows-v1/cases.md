# Elapsed return-window cases v1

All cases are frozen and **NOT RUN**. Source keys and oracle-label semantics are in
`README.md`; exact input/output tuples are in `fixtures.json`. Fixture clock control
sets synthetic instants; it does not establish customer delivery or legal authority.

## Common observable assertions

**C-TIME:** preserve exact approved start, authoritative submission, computed expiry,
original receipt zone, policy identity/version and submission provenance. Show or
read the timing basis distinctly from processing/recording instants. No date-only,
whole-second, device-zone, business-day, closing-time or processing-time substitute.

**C-EFFECT:** a timing read/assessment, pending case or refused operation must not
post/reserve a return entitlement, refund, cash movement, stock/valuation change,
replacement sale or fulfilled/paid state. `history_full`'s unchanged business
baseline is remaining quantity 2 and EGP 20000 minor, cash 40000 minor, sellable
quantity 10/value 50000 minor, refund due/paid 0, quarantine 0. Verify independent
durable views. Authorized claim/submission/audit recording may add its own immutable
document, result, journal and outbox atomically; it does not prove acceptance.

**C-HISTORY:** original sold quantities/allocations and paid Finalize provenance,
each individual receipt event, approved policy/starting basis and immutable
submission survive later entitlement consumption, policy changes, retry, restart
and supported restore. Preserve unavailable evidence as unavailable, not zero,
NotRecorded, a current timestamp or fictional authority.

**C-AUTH:** enforce current admitted device/session/employee/selling branch/Master
and applicable activated permission at the real protected boundary. A timely result,
cached grant, publication signature, notification ACK or customer statement grants
no posting or disclosure authority. Check direct requests as well as UI controls.

## Pure timing and evidence guards

These cases are L1 requirements-domain assertions. Their arithmetic does not join
production evidence. Durations are explicit approved timing inputs; the tests do
not assign a product category or make a duration a legal eligibility decision.

| Case | Fixture/vector group | Inputs/actions and exact observable result | Original scenarios/gates and citations |
| --- | --- | --- | --- |
| RTE-U01 | `configurable_periods` | Evaluate the same start for 14/21/30/45/90 days. Exact hours are 336/504/720/1080/2160. The common submission at 15 elapsed days is OUTSIDE_WINDOW for 14 and WITHIN_WINDOW for 21/30/45/90. No fixed 14/30 default or current-policy substitution. | RET-11/13; Q-RES-12; OW1/5, CP§5, OP§8.1, RP Published definition |
| RTE-U02 | `millisecond_boundary` | Compute the 14-day expiry with start fractional part .250. Submit E−1 ms, E, E+1 ms. Results: WITHIN_WINDOW, WITHIN_WINDOW, OUTSIDE_WINDOW. Preserve all fractional digits and C-TIME. | RET-11; Q-RES-12; OW1/2 and required tests, DB§2.1 |
| RTE-U03 | `nanosecond_boundary` | Compute a start/expiry ending .123456789. Submit E−1 ns, E, E+1 ns with exact results WITHIN_WINDOW, WITHIN_WINDOW, OUTSIDE_WINDOW. Flooring, ceiling or floating conversion must not grant the after vector or deny the before vector. G-PRECISION governs production representation. | RET-11; Q-SEC-07, Q-RES-12; OW required subsecond tests, DB§2.1 |
| RTE-U04 | `fractional_carry` | Start/expiry ends .999999999. The next whole second is E+1 ns and OUTSIDE_WINDOW. Exact expiry remains WITHIN_WINDOW. Carry must preserve epoch-second/nanosecond identity rather than resetting the fraction. | RET-11; Q-RES-12; OW1/2 and subsecond tests, DB§2.1 |
| RTE-U05 | `calendar_crossings` | Calculate 24-hour periods across month end, the 2024 leap day and a 365-day interval. Assert exact UTC timestamps and durations; do not add civil months, count touched dates or use the end of the civil expiry date. | RET-11; Q-RES-12; OW1/2, OP§4, DB§2.1 |
| RTE-U06 | `dst_utc_invariance` | Apply identical UTC tuples under UTC, Cairo and changed device-display zones. Spring/fall fixtures have 1,209,600 elapsed seconds for 14 days and the listed unchanged UTC expiry. For the repeated-wall-time probe, two inputs with the same literal local clock reading but explicitly different offsets are 3600 seconds apart; use their exact UTC instants. No local-date/offset arithmetic changes the deadline. | RET-11; Q-RES-12; OW1/3, OP§4, DB§2.1; G-DST-DISPLAY |
| RTE-U07 | `closing_cutoff` | Re-evaluate before/exactly/after the same expiry with synthetic close 20:00 and cutoff 04:00, then change both settings. The listed expiry and timing results do not change. Being closed may delay staff processing; it cannot shorten or extend E. | RET-11; Q-RES-12; OW2/3, OP§4 |
| RTE-U08 | `later_processing` | Use separate authoritative T and later qualification/processing P. For T=E−1 ms and T=E, P=E+2 days yields WITHIN_WINDOW. For T=E+1 ms, the same P yields OUTSIDE_WINDOW. Preserve T and P separately. | RET-11/13; OW3, CP§5, OP§8.1, DB§4.6 |
| RTE-U09 | `evidence_guards` | Missing/untrusted approved start or authoritative submission, missing original/zone, or a customer-entered date alone yields PENDING_EVIDENCE and no positive timing/qualification result. No automatic now, paid/order date or device zone fills an absent value. An unresolved applicable policy yields PENDING_POLICY. The independently specified invalid wire examples are refused without C-EFFECT changes. | RET-10/11; Q-SEC-07; OW3/4, CP§5, CR Public write/read, RP retained sources |
| RTE-U10 | `published_period_bounds` | For a published RECEIPT_WINDOW period, 0, −1 and 2147483648 violate the positive signed-32 contract. Refuse invalid input; do not coerce/default/clamp to a usable duration or activate it. Valid 14/30 applicability still needs the category/reason join. | RET-11/13; Q-SEC-07; OW5/overflow, RP Version-one public wire boundary |
| RTE-U11 | `overflow_exact_seconds`, `overflow_checked_ticks` | Exact 24856-day seconds exceed signed-32 seconds yet remain a mathematically finite interval; assert the listed exact UTC deadline and before/at/after results when the declared representation supports them. A declared signed-64 nanosecond conversion of the maximum allowed published day count and a deadline beyond a declared signed-64 tick maximum produce ARITHMETIC_RANGE_ERROR, no computable positive gate or C-EFFECT changes. The exact maximum-representable deadline is inclusive. Every tuple declares its representation/range; no production storage range is inferred. | RET-11; Q-SEC-07, Q-RES-12; OW overflow requirement, DB§2.1, RP positive signed-32 periods; G-RANGE |
| RTE-U12 | `promised_period` | Given an explicitly approved original promise of 30 elapsed days, T at 20 days is within its exact 30-day E; substituting later 14-day terms would be outside and is forbidden. Retain both identities. This fixture does not parse a literal promise, compute a universal max over unrelated rights or grant legal acceptance. | RET-09/13; OW5/final preservation paragraph, CP§5, OP§8.1, RP Scope/retained sources; G-POLICY |

Pure boundary groups include explicit before/exactly/after values. Applicable L1
platform variants preserve decimal integer fields through each supported public
serialization boundary. If a supported representation changes the result, fail it;
if the representation is unspecified/unsupported, record G-PRECISION/G-RANGE and
leave the dependent integration assertion unverified. Numeric-oracle validation is
not an application timing-test result.

## Genuine production source/history integration

These scenarios require L2/L3 production paths and the named L4/L5 variants. Each
uses synthetic data and independent reads; no mock receipt, forged classification,
accepting trust root or direct insertion of a deemed-qualified state qualifies as
execution. The executor must report any public-contract/wiring gap without choosing
unapproved delivery or submission policy.

Binding state for this production/native set is **UNBOUND**. The genuine receipt
producer is specified, but the permitted inputs do not bind a complete approved
submission/qualification workflow. Freeze the required behavior now; bind the actual
production sources separately before execution. No UNBOUND case counts as passing.

### RTE-I01 — approved start joined to genuine original and complete receipt

- **Layers/profiles:** L2/L3, L4 presentation; N0/N1/N2. ALL-MASTER/ALL-CLIENT,
  including the protected one-device adapter.
- **Sources:** RET-01/09/11; Q-DB-03/04, Q-SEC-02, Q-RES-12; OW1–3/5, CP§5,
  OP§8.1, DB§§4.4/4.6/5.2, CR Public write/read, RP retained sources.
- **Fixture:** `history_full`, using the `millisecond_boundary` vectors. Build the
  paid sale through the genuine normal local sale path at the listed Finalize
  instant. Record its two units with real `sales.customer-receipt.write` v1, pinned
  head revision 0, actual observed S, explicit Africa/Cairo and the original actor.
  Inspect `Head`/exact `Event` through current permitted access. The fixture's start
  approval is a separate explicit prerequisite; the receipt attestation alone is
  not a legal classification or trusted clock.
- **Action:** use the genuine audited submission and real qualification read/path
  for E−1 ms/E/E+1 ms, separately processing at P. Inspect original/source locators,
  exact quantities/times/zones, policy identity, submission record and fresh ledgers.
- **Expected:** the three timing results are within/within/outside, with exact E
  `2026-10-15T12:34:56.250000000Z`. Neither earlier order/paid time nor later receipt
  recordedAt becomes S. Original quantities remain 2, individual receipt time stays
  fixed and C-TIME/C-EFFECT/C-HISTORY hold. Outside does not erase continuing rights.
- **Gap:** G-SUBMISSION/G-START/G-POLICY/G-ACCEPT for any prerequisite without a
  genuinely approved producer/join. An unjoined source remains pending, not success.

### RTE-I02 — absent, unavailable and customer-entered evidence stay distinct

- **Layers/profiles:** L2/L3, L4 messages; N0/N1/N2, N4 stale/changed request and
  N5 corrupt/incomplete local source. Direct requests plus UI. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-10/11; Q-DB-02, Q-SEC-07; OW3, CP§5, OP§8.1,
  DB§§5.3–5.4, CR Protected read/Success-failure, RP retained sources.
- **Fixture/action:** variants of `history_full`: verified original with proved
  head absence; missing original; corrupt/partial/orphaned receipt event/head;
  missing submission; only a customer claimed receipt/submission date; only a client
  draft/dispatch time; missing/invalid receipt zone; signed publication without the
  original-sale/portion/classification join. Attempt the protected assessment.
- **Expected:** Head absence remains explicit NotRecorded(original), not proof of
  non-delivery. Unavailable sources never turn into NotRecorded or zero entitlement.
  Missing/untrusted timing evidence is pending and grants no eligibility. Invalid
  receipt writes refuse under CR without a new receipt event/head revision. No
  synthesized now, paid date, automatic Cairo confirmation or caller authority.
  C-EFFECT/C-HISTORY hold; a claim can be recorded/routed under its real permission.
- **Gap:** G-SUBMISSION/G-PRECISION where the public representation is unspecified.

### RTE-I03 — multi-date or partial delivery does not choose a favorable start

- **Layers/profiles:** L2/L3, L4 documentary history; N0/N1/N2, N4 lost response/
  duplicate observations and N5 restart. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-01/11; Q-RES-02/09; OW4, CP§5, OP§5/8.1,
  DB§4.4/4.6, CR Public write/Required verification final paragraph.
- **Fixture:** `history_multi_date`. Genuine original sold 2 units; two immutable
  receipt events of 1 unit each at S1/S2. Submit 1 unit at T between E1 and E2 with
  no approved allocation identifying which received unit is being returned.
  Also test `history_partial`: only 1 of 2 sold units is recorded received.
- **Expected:** the conditional pure intervals are exactly E1/E2 in the fixture,
  but the claim remains PENDING_POLICY/PENDING_EVIDENCE for allocation as applicable.
  Do not choose the latest date to grant, earliest date to deny all rights, combine
  both quantities under one date, date undelivered units or infer delivery from head
  absence. Preserve both events/quantities/zones and original sold quantity 2.
  Returning or exhausting entitlement cannot rewrite the documentary receipt.
  C-EFFECT/C-HISTORY hold. G-START remains unresolved; no new start policy is created.

### RTE-I04 — timely authoritative submission survives later processing

- **Layers/profiles:** L2/L3, L4 claim/deadline display; N0/N1/N2 and N3 delayed staff
  processing/reconnect. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-11/13; Q-RES-12; OW2/3, CP§5, OP§8.1, DB§4.6.
- **Fixture/action:** genuine approved source of authoritative T=E−1 ms and T=E
  from `later_processing`; qualify/inspect/process at P=E+2 days. Keep the original
  submission record auditable with operation, original actor and timestamp source.
  Compare a genuine authoritative T=E+1 ms. Separately delay the *initial dispatch*
  beyond E when only a customer date/client draft alleges a timely submission.
- **Expected:** the genuine timely cases stay within, the authoritative late case
  stays outside, and P never replaces T. Qualification/inspection/payment are
  separate; a time pass cannot fabricate their completion. Customer/draft evidence
  alone cannot turn delayed dispatch into a timely authoritative submission; it
  remains pending for evidence. Do not choose Master commit as T without the approved
  submission contract. C-TIME/C-EFFECT/C-HISTORY hold.
- **Gap:** G-SUBMISSION defines first authoritative submission; passage of time or
  eventual dispatch cannot resolve it.

### RTE-I05 — lost reply, replay, cancellation and restart preserve submission

- **Layers/profiles:** L2/L3/L5 and L4 recovery; N4 lost response/duplicate/changed
  body, N5 failure/restart and UI cancellation/logout. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-11, REL-03/04/10; Q-DB-03/04/06, Q-RES-02/09;
  OD mandatory retry/recovery variants, OW3, DB§§2.1/5.2–5.4, CR recovery semantics.
- **Fixture/action:** persist one genuine authoritative submission at exact E,
  lose its response and restart before client acknowledgement. Recover with the
  same durable operation/body/actor at E+2 days and current access. Reuse that
  identity with changed timestamp/body/actor. Cancel/restart before a conclusive
  commit in a separate fixture with no other authoritative submission evidence.
- **Expected:** committed replay returns the original durable result and exact T/E,
  with one submission history entry and no additional business effects. Changed
  content/actor conflicts or is denied; no history rewrite, regenerated date, second
  physical-return instruction or retagged actor. A failed/uncommitted/unknown
  response is not success; no absent durable evidence becomes a timely submission.
  Preserve the original operation and unresolved evidence for permitted recovery.
  Failure before/after each meaningful write gives atomic result/history/audit/
  outbox behavior at that producer's real boundary. C-EFFECT/C-HISTORY/C-AUTH hold.
- **Gap:** G-SUBMISSION: if a separate approved ingress already durably recorded T,
  preserve that record even when downstream acceptance fails; do not erase it to
  match a command's later commit. This design does not choose the ingress policy.

### RTE-I06 — supported restore retains evidence; incomplete restore stays pending

- **Layers/profiles:** L2/L3/L5, N5/N6; prepared local consistent backup/restore,
  N1/N2 after recovery. ALL-MASTER/ALL-CLIENT; central recovery execution deferred.
- **Sources:** RET-01/11/13, REL-08/09/10; Q-DB-01/02/08/09/10,
  Q-RES-08/09/10/13; OW3/5, CP§5 retention, OP§8.1, DB§§2.2/5.3.
- **Fixture/action:** backup a coherent local cut containing genuine original,
  full immutable receipt events, approved policy/start and timely exact-E submission;
  restore through the supported production compatibility path at E+2 days. Query
  original operation/history with fresh current identity. Separate incomplete,
  corrupt and wrong-scope backup variants omit a receipt/submission/entitlement fact.
- **Expected:** complete supported recovery preserves exact S/T/E, actor, policy
  identity, event quantities and original outcome. No duplicate claim/return/refund.
  Incomplete recovery discloses missing evidence/tail and leaves dependent eligibility
  pending; never invent zero prior returns or a new delivery/submission time. Wrong-
  scope/corrupt imports refuse without replacing usable state. Unresolved claims and
  their evidence are not deleted because the ordinary window passed. C-HISTORY holds.

### RTE-I07 — a timely result grants no current authority or remaining entitlement

- **Layers/profiles:** L2/L3/L5, L4 cache/session transitions; N0/N1/N2/N7,
  revocation serialized with the business boundary. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-02/03/04/10/13, CFG-05/06; Q-SEC-04/05/06/09,
  Q-RES-01; OW preservation paragraph, CP§5, OP§8.1/8.3,
  DB§§2.2/4.6/5.2, CR access purposes, RP activation/authority.
- **Fixture/action:** retain exact-E timely submission. Revoke the employee's
  applicable local grant before processing/acceptance, expire the session, retire
  the device/Master, submit wrong branch/company/owner or use a stale cached grant.
  Separately use `history_remaining_one` then exhaust its remaining quantity through
  a genuine separate accepted return before this operation is evaluated.
- **Expected:** protected operations recheck current authority and exact remaining
  entitlement. No timing result bypasses denial or consumes already-used units;
  authorized original historical receipt remains based on sold 2/recorded 2 even
  when remaining entitlement becomes 0. Same-branch technical scope is enforced
  without claiming all legal remedies are erased. Unauthorized reads do not leak
  another scope or silently select a different access purpose. C-EFFECT/C-HISTORY
  hold for refused work. Preserve permitted recovery/claim routing separately.
- **Gap:** G-ACCEPT for unspecified qualification/posting permission and command;
  do not substitute CUSTOMER_RECEIPT_RECORD or RETURN_RECEIPT_LOOKUP as refund authority.

### RTE-I08 — original favorable promise and later rights remain traceable

- **Layers/profiles:** L2/L3, L4 policy/claim display; N0/N1/N2/N7 and N4 activation
  retries/stale views. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-09/11/13; Q-RES-12; OW5/preservation paragraph, CP§5,
  OP§8.1, DB§4.6, RP Scope and Authority/activation/retained sources.
- **Fixture/action:** a genuine original sale retains the 30-day promise identity
  in `promised_period`; later protected company publication/activation carries a
  14-day ordinary period. Submit at 20 elapsed days. Inspect original literal
  promise, immutable source/version, current policy and assessment basis separately.
- **Expected:** retain the original more favorable promise and applicable later
  rights. Where the 30-day applicability/start are explicitly approved, its exact
  timing gate is within and E is the listed 30-day timestamp. If only literal or
  unresolved applicability evidence exists, keep the claim pending/escalated rather
  than silently applying 14 days or parsing/backfilling the literal promise. Current
  operator approval limits may restrict posting, but must not erase the submitted
  claim/obligation. Publication/activation itself changes no sale, entitlement,
  stock, money or refund. G-POLICY remains explicit; C-HISTORY/C-AUTH hold.

### RTE-I09 — unresolved defect/merchant-fault claims preserve pending remedies

- **Layers/profiles:** L2/L3, L4 claim/reason/deadline display; N0/N1/N2/N4/N5.
  ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-11/12/13; OW4, CP§5, OP§8.1,
  DB§4.6, RP reason/treatment distinctions and retained sources.
- **Fixture/action:** `unresolved_defect` with known documentary receipt and
  claimed defective/merchant-fault reason, but unapproved classification/policy or
  partial-delivery allocation. Record the claim near the conditional 30-day
  boundary and process later. Include change-of-mind exception publication with a
  separate defect/merchant-error allegation; include after-ordinary-window complaint.
- **Expected:** exact conditional 30-day timing numbers are preserved as conditional
  numbers only. Qualification remains pending for unresolved policy/evidence; a
  30-day rule alone grants nothing. Record and retain claim/evidence/obligation.
  A change-of-mind exception does not suppress the distinct allegation; ordinary
  elapsed expiry does not erase warranty/continuing rights. Do not invent resolution
  starting time, defective-product rules or ingredient restoration. C-EFFECT holds.
  G-START/G-POLICY remain unresolved. Inspection/payment later cannot overwrite T.

### RTE-I10 — concurrent later acceptance cannot reuse original entitlement

- **Layers/profiles:** genuine separate acceptance L2/L3/L5, L4 pending refund;
  N0/N1/N2/N4/N5. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-01/03/04/09/11; Q-DB-03/04, Q-RES-01/02/09;
  OW preservation paragraph, OP§8.1, DB§4.6/5.2.
- **Fixture:** `history_remaining_one`. Original sold/received 2, already accepted
  1 with EGP 10000 minor refund due; remaining quantity 1/amount 10000. Two genuinely
  authoritative timely submissions each request 1 remaining unit. All non-timing
  applicability, inspection/disposition and current grants must be independently
  approved. Use the configured quarantine disposition and genuine physical-return
  evidence from the fixture, not a timing-derived restock.
- **Action:** process both after expiry, release a deterministic barrier at the
  authoritative entitlement commit, lose the winner's reply and retry it unchanged.
- **Expected:** both original submissions retain their timely timing evidence.
  At most one new acceptance consumes the remaining unit; the loser cannot post a
  second one. On the valid one-winner run, total accepted quantity is 2/amount 20000,
  remaining quantity/amount 0, total refund due 20000, actual paid refund 0, cash
  40000, sellable stock 10/value 50000, quarantine 2/value 10000. Retry adds nothing.
  Original sale/receipt/actor/price/allocated-cost snapshots remain immutable and
  pending refund prevents reuse. An authorization failure before both commits may
  legitimately produce no winner; use I-07, not this all-prerequisites-valid fixture.
- **Gap:** G-ACCEPT/G-POLICY/G-START. If the real separate path or approved prerequisite
  is unavailable, report the dependent case unverified; a domain-only race is not
  this result. Timing qualification alone must not be mistaken for acceptance.

### RTE-I11 — UTC/zone/cutoff and immutable history through UI and clock changes

- **Layers/profiles:** L2/L3/L4/L5; N0/N1/N2/N5; controlled wall-clock jumps and
  changed device-default timezone. ALL-MASTER/ALL-CLIENT, English/Arabic UI.
- **Sources:** RET-11; Q-RES-12; OW1–3, OP§4/8.1, DB§2.1,
  CR explicit actual observed UTC time/Cairo requirement.
- **Fixture/action:** use `dst_utc_invariance` and `closing_cutoff` with a genuinely
  approved Cairo receipt/start. Change device zone to UTC/New York/Auckland and
  advance/roll back current display/processing clock after the immutable submission;
  change store close/cutoff settings without rewriting the original timestamps.
- **Expected:** exact S/T/E and original Cairo zone are unchanged. The audited T is
  not replaced by a jumped clock; sequence/operation identity orders history. The
  exact expiry is inclusive even when staff process after closing/cutoff or a DST
  change. Display timing, evidence/policy pending state, receipt observation and
  return/refund outcome distinctly; no date-only or success/paid/fulfilled fallback.
  Qualify local projections against actual timezone data, retaining UTC oracles.
  G-DST-DISPLAY/G-SUBMISSION/G-PRECISION apply; unrun native/device checks stay unverified.

### RTE-I12 — overflow/invalid period cannot change authority or grant eligibility

- **Layers/profiles:** L2/L3/L5, direct request/serialization and fresh durable reads;
  N0/N1/N2/N4/N5/N7. ALL-MASTER/ALL-CLIENT.
- **Sources:** RET-11/13; Q-SEC-07, Q-RES-12; OW overflow requirement,
  DB§2.1/5.4, RP positive signed-32 periods and activation refusal rules.
- **Fixture/action:** invalid published periods from `published_period_bounds`,
  exact wide-second vectors and independently concretized public production instant
  limits from `overflow_checked_ticks`. Submit/activate through the real compatible
  protected paths, including round-trip serialization and retry of invalid content.
- **Expected:** invalid periods and unrepresentable computations fail explicitly,
  preserving the previous active policy, original promises/history and C-EFFECT
  baseline. No wrapped/saturated/maximum/default/now deadline grants eligibility.
  If a valid supported wide range can represent the exact mathematical deadline,
  it must use the exact frozen value and comparison, not a narrow intermediate.
  A supported exact boundary remains inclusive; an out-of-range input is not a
  representable at-boundary submission. G-RANGE/G-PRECISION require fresh independent
  concrete limit fixtures before execution; no unsupported vector is counted passing.

## Coverage and limits

All owner-required timing groups are mapped above. The integration set adds the
original authoritative source, history, permission/entitlement and recovery duties;
it does not claim to cover every RET scenario or close #53/#27. The original AS/TR
requirements still include the broader returns/remedies and all platform campaigns.
Central work and owner acceptance remain deferred/unverified. No production source,
test harness, application execution or completion result is asserted by this freeze.
