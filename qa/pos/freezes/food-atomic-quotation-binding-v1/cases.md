# FOOD atomic quotation binding cases v1

All cases are frozen and NOT RUN. UNBOUND means an authentic execution fixture or
public boundary still needs binding; it never means an accepting substitute is
allowed. This specification imports no existing frozen fixture.

## Sources and layers

The following short references name exact sections of the documents linked by
README.md. Original scenario IDs and quality gates in each case are additional
traceability, not a claim to complete the whole original scenario.

| Reference | Authoritative section |
| --- | --- |
| ADD-I | LOCAL-FOOD-ROUTE-FREE-ADD, Later physical ingress |
| ADD-A | LOCAL-FOOD-ROUTE-FREE-ADD, Authentic capture and durable representation |
| ADD-O | LOCAL-FOOD-ROUTE-FREE-ADD, Original ownership and reads |
| PREP | FOOD-QUOTATION-ROUTING-PREPARATION, Read-only current preparation |
| PROJ | FOOD-QUOTATION-ROUTING-PREPARATION, Pure original-fact projection |
| ORIG | FOOD-QUOTATION-ORIGINAL-ROUTING, Pure checked correspondence and Mandatory literal-original source verification |
| MEMBER | FOOD-ORIGINAL-QUOTATION-MEMBERSHIP, Exact structural batch and Complete current-history census |
| LOAD | FOOD-ORIGINAL-QUOTATION-LOADERS, Immutable batch origin and Current and literal-original closure |
| ALIAS | FOOD-ORIGINAL-QUOTATION-RESOURCES, Literal pair and Exact aliases |
| WIRE | FOOD-RECIPE-QUOTATION-WIRE, Immutable quotation, Existing public construction constraints, Recipe publication signature boundary |
| OP | Original operational specification §§1–3, 5–6.1, 8–9, 12 |
| CAT | Original company catalog requirements §§1, 3, 6, 8 |
| OWNER-K | OWNER-FOOD-KITCHEN-AVAILABILITY, owner decision and limitations |
| Q | Original quality plan §§2–6, 7, 9–10 |

Execution profiles:

- I: L2 production persistence plus L3 actual normalized local RPC and the
  protected same-device adapter. L4 exercises the corresponding cashier/kitchen
  workflow. Network N0, N1 and N2; a central or standby outage cannot become a
  local prerequisite.
- R: I plus L5 reproducible race/fault/restart work, N4/N5 and the explicitly
  stated N3/N7/N8 variants. Coordinate genuine boundaries with barriers or a
  deterministic supported scheduler, not sleeps or retry-until-green.
- V: the named public value/read-only boundary at L1 where applicable, and L2
  genuine stored current/literal-original source verification. Value-only
  refusal is reported separately from genuine native closure and never qualifies
  a Send/BeginCollection pass. Execute ingress consequences with I when bound.
- H: L6 named physical kitchen/OS/backup hardware, in addition to I/R. Simulator
  evidence cannot claim physical iPhone/iPad or printer qualification.

Every relevant production SQLite driver and required master platform remains in
scope: Windows, macOS, Android, physical iPhone and physical iPad. Run admitted
client and protected same-device variants; apply the original role/pair matrix.
Unexecuted platform, protocol and peripheral variants remain unverified.

## Fixed synthetic business inputs

The identifier function ID(n) is the canonical UUID
00000000-0000-0000-0000- followed by the twelve-digit zero-padded decimal n.
These identifiers label synthetic business facts; they are not authorization or
native-ownership proof.

| Symbol | Fixed input |
| --- | --- |
| S | Organization ID(1), company ID(2), branch ID(3); separate scopes have distinct IDs |
| O / employee | Order ID(200), creator/current owner ID(10), admitted device ID(11), current branch-local session and activated restaurant authority |
| Units | Serving ID(20), bread count ID(21), gram ID(22); all baseline quantities have scale 0 |
| Recipe | Recipe ID(110), definition revision 5, publication ID(111), output SKU ID(100) revision 3, pricing SKU ID(101), choice ID(112), description Burger |
| Ingredients | Ordered component ID(115): bread SKU ID(102), definition revision 2, 1 count per yield; component ID(116): meat SKU ID(103), definition revision 4, 150 g per yield |
| Recipe quantities | Yield = 1 serving; each portion = 1 serving; exact required quantities = 1 bread and 150 g meat |
| Raw selections | Portion IDs P1 = ID(301), P2 = ID(302), P3 = ID(303), P4 = ID(304); item/output and recipe/choice match; no baseline modifiers; itemNote = No salt, seatNote = Seat 2 |
| Batch B1 | ID(201); ordered P1,P2; shared commercial line P1; original Add operation ID(401); unit EGP 110.00 = 11,000 minor; original total 22,000 minor |
| Batch B2 | ID(202); ordered P3,P4; shared commercial line P3; later Add operation ID(402); unit EGP 140.00 = 14,000 minor; original total 28,000 minor |
| Commercial baseline | No charges, discounts or additional tax amount; independently fixed posted payables are the stated unit amount multiplied by servings. Pricing revision/provenance must be authentically produced and retained, not fabricated |
| T1 | Unpaid/open O containing B1 only; P1,P2 quoted, storage revision 1, preparation revision 0, NOT_SENT, no reservation/issue/tasks/collection/handoff |
| T4 | Unpaid/open O containing B1 and B2, in that order; four quoted portions; originalQuotedTotal = 50,000 minor |
| W1 routing | Symbolic key ID(120); route version ID(132), warehouse ID(140), active station ID(130) with positive station definition revision 3, mode DISPLAY |
| W2 routing | Same original symbolic key and recipe; later route version ID(133), warehouse ID(141), different active station ID(134), positive station revision 4, mode DISPLAY |
| Stock cut | Each named active test warehouse starts with 10 sellable bread and 1,500 g sellable meat, with no relevant reservation, quarantine or expiry unless the case states otherwise |
| Cash baseline | Drawer cash 100,000 minor; collected, sale, refund and tender effects zero. Ingress itself never changes this cash or reports an actual collection |
| Ingress identities | First fresh Send operation ID(501); BeginCollection ID(502); separate races/replays use fixed distinct ID(503), ID(504), etc. A replay uses the exact original canonical business payload and digest |

Actual recipe/catalog publications, signatures, trust, price provenance, native
producing operations, source rows, claims and original cuts are UNBOUND-F1.
Do not fill them with arbitrary signed strings, example digests, DTO authority
fields or guessed retained native frames. A genuine local synthetic fixture may
produce the fixed facts through authorized production paths; its source identities
and canonical bytes must be independently frozen before these cases execute.
All expected commercial/stock numbers above remain fixed.

Additional fixture variants:

- T-MIX: T4 plus a genuine legacy routed-origin, no-sidecar batch B0 = ID(203),
  portion P0 = ID(300), one serving at 9,000 minor. Total = 59,000 minor.
  P1 was genuinely sent by a separate prior committed operation; P2 remains
  quoted in the same B1; P3/P4 remain quoted; P0 is legacy routed NOT_SENT.
  Both original batch origins and P1 conversion are proven, not inserted as
  fabricated native history. The stock cut of 10/1,500 is after P1's prior issue.
  Thus four portions remain unsent. The prior P1 issue/tasks/results/outbox form
  protected baseline business work. This authentic mixture is UNBOUND-F2.
- T-TWO-STATIONS: two quoted servings with an authentic original quotation whose
  ordered keys are hot then finish, mapped to distinct active DISPLAY and PAPER
  stations. Original publication/identity differs lawfully from T1. Ingredients
  and prices equal T1; each portion requires one task at each of the two stations.
- T-SAME-SKU: an authentic original recipe with ordered components bread 1,
  meat 120 g, meat 30 g, where the last two have distinct component IDs but the
  same meat SKU/revision. Per-portion total meat = 150 g. Both component entries
  remain present and ordered after binding.
- T8: eight single-serving quotation-backed portions in one authentic ordered
  Add/batch, at 11,000 minor each. Original payable = 88,000 minor. Its original
  Add has exactly 18 FOOD aggregate writes under ADD-A; that fact does not define
  Send or BeginCollection's native frame count.

Lawful choice/modifier and publication variants need their genuine publication
fixtures frozen before execution. They must not mutate a signed T1 recipe into a
different supposedly authentic recipe.

### Exact quotation and snapshot identities

The following values are calculated from WIRE's SHA-256 identity rule independently
of application code. Quotation input is portion/publication; snapshot input adds
the selected route version. Native task/issue/reservation identity formulas are
not published and are not guessed.

| Portion | Immutable quotation ID | W1 snapshot ID | W2 snapshot ID |
| --- | --- | --- | --- |
| P1 | c761b406-9ac8-0562-e80d-eed027b30964 | 32cb4443-e35c-722e-976c-298759ff8fd2 | 5e21bfd6-2e68-0747-1f5a-f584bc22d4e9 |
| P2 | d07388f3-3f4c-882b-0040-74c4b766736b | 97443225-4072-3fff-b133-90e05531ee00 | f12c81b8-afea-1125-7caa-855906b6cd8d |
| P3 | bc025a12-8d5f-0667-95cc-b549ca765b66 | d1833244-f9f1-120a-cf72-1fa6c1990eda | a40ab8f5-752b-05d1-74f3-d2d1d9fdf930 |
| P4 | bb43596d-d371-834a-2d5a-6c2ecd8972d3 | d4ab3499-5699-945c-4037-7a5a1184573e | 62875c4d-ed6f-8ac0-60eb-8a4eafc9ab3b |

## Assertions applied to every case

**C1 — immutable original facts.** Sidecar generation-one canonical bytes, batch
generation-one quote bytes and ordered pricing provenance, quotation identity,
original producing operation/actor/result, original recorded time, description,
output/recipe/SKU revisions, choice, ordered quotation modifiers/components,
literal signed-publication bytes, quantities and ordered original sources remain
exactly unchanged. Raw itemNote/seatNote, modifier set, preparation identity,
order/batch/line membership and commercial allocation remain unchanged. A binding
does not reprice, replace a publication, move a line between batches or regenerate
the original quotation from current values.

**C2 — exact routed extension.** A newly routed portion retains its real existing
portion identity and uses the routed schema/body. Its snapshot has the fixed
derived identity for the route selected at the genuine binding cut. All original
facts and the complete ordered original source prefix are exact; the only additions
are the genuine route version, warehouse, exact ordered distinct stations, positive
station revisions/modes and their lawful native version references. There are no
extra/substituted original references, caller recipes or execution grants.
Snapshot/checked facts and resources are immutable across later caller mutation,
asynchronous verification, restart and current configuration changes.

**C3 — refusal/no partial business effects.** A rejected or unavailable operation
commits no new or rewritten FOOD business row, binding, price batch, sidecar,
stock movement/issue/reservation, kitchen task/execution job/delivery, collection
lock/attempt/tender, cash/sale/refund, fulfillment or cancellation. All targeted
preparations and original economics remain as at the legitimate pre-operation cut.
Pre-existing committed work, results, actors, unresolved physical evidence and
resource ownership survive unchanged. In a race, compare with the legitimate
winning commit; a loser cannot undo it. Operational rejection/audit bookkeeping,
where authorized by the existing contract, cannot masquerade as business success
or supply business producer/ownership claims.

**C4 — genuine settlement and identity.** A success is released only after one
real durable atomic settlement. Its actual operation ID/digest/actors, exact
before/after writes, prior rows, results, claims, source/producer/native joins,
stock and kitchen/financial complements agree. The admitted resource set includes
the complete authentic observed union and the exact ALIAS supplement below.
Read independently through committed ledger/history/result views and a fresh
connection. A returned DTO or successful pure check alone proves none of C4.

**C5 — correct physical/money timing.** Send issues each selected portion's full
ingredients once and creates exactly its required station tasks/delivery work.
It does not reserve or collect money for fresh unpaid work. BeginCollection
reserves all unsent requirements and locks the saved payable but makes no new
ingredient issue or task and takes no payment. Newly bound quoted members advance
preparation/storage revision exactly once during BeginCollection, retain NOT_SENT
and have no issue/tasks. Portion storage revision equals preparation revision
plus one; sidecar/batch revisions stay one. A fresh Send must have a real positive
preparation revision and no externally committed bind-only intermediate state;
no unpublished exact Send revision increment or wire status is assumed.

For a reported failure, do not infer a typed native/RPC error class or message
that is absent from the public contract. PREP's explicitly stated null versus
failure results are asserted at that source boundary. Other failures must reject
observably, provide no usable success/partial cut and meet C3.

## Business ingress cases

| ID | Fixture and inputs/actions | Exact expected observable result | Sources / original mapping / profile |
| --- | --- | --- | --- |
| FAQB-001 | T1; send only P2 with genuine current expected guards and operation ID(501) | Only P2 binds to W1 and issues 1 bread/150 g; W1 = 9 bread/1,350 g, one P2 task at station ID(130). P1 stays quoted revision 1/preparation 0 with no effects. B1 still contains ordered P1,P2 and unchanged total 22,000. P2 snapshot = 97443225-4072-3fff-b133-90e05531ee00. C1–C5 | ADD-I, MEMBER, LOAD, OP §6.1; KIT-01, STK-03; I |
| FAQB-002 | T1; explicitly send P1,P2 together | W1 = 8 bread/1,200 g; one complete ingredient issue allocation and one required station task per portion, two tasks total. Both bind to their fixed W1 snapshots in one settlement. No money/reservation effect; total 22,000 unchanged. C1–C5 | ADD-I, OP §6.1; KIT-01–02; I |
| FAQB-003 | T4; activate only later price 14,000 before sending P1,P2; then inspect both batches | Old B1 payable remains 22,000, new B2 payable 28,000, order total 50,000. Send issues 2 bread/300 g; W1 = 8/1,200. P3/P4 stay unbound. No current price/cursor/replacement publication changes P1/P2 or their original recorded time. C1–C5 | ADD-A/I, PREP, ORIG, CAT §3; TAX-03, KIT-09; I/N7 |
| FAQB-004 | T1 saved while the branch route claim pointed to W1; the saved quotation contains only its symbolic key. Activate lawful W2 route for the same original recipe/key before fresh Send P1,P2 | Both bind to W2 snapshot IDs in the fixed table. W2 = 8/1,200; W1 remains 10/1,500. Original quotation/source prefix/economics are unchanged; native routing extensions are those actually applicable at the binding cut. No old route is treated as a saved execution grant. C1–C5 | ADD-I, PREP, PROJ, ORIG; KIT-09, Q-RES-01; I/N7 |
| FAQB-005 | T-TWO-STATIONS; send both portions | Exactly four required tasks: hot and finish once for each portion, in their genuine station projections. Total issue is 2 bread/300 g, not twice that amount for two stations; W1 = 8/1,200. Ordered original keys/sources/ingredients and station correspondence are retained. C1–C5 | PROJ, ORIG, OP §§6.1–6.2; KIT-14; I, PAPER H |
| FAQB-006 | T-SAME-SKU; send two portions with 10 bread/1,500 g available | W1 = 8/1,200. Each snapshot retains distinct ordered meat components 120 g and 30 g; each portion consumes their sum 150 g. No component is collapsed, omitted or issued twice. Total 22,000. C1–C5 | ADD-A/I, PROJ, ORIG, WIRE; STK-03; I |
| FAQB-007 | T-MIX; Send selects P2 and unsent legacy P0 only | P2 binds; P0 follows its genuine existing routed path. New stock issue = 2 bread/300 g, cut becomes 8/1,200, two new single-station tasks. Prior P1 issue/tasks/route/result remain unchanged. P3/P4 remain quoted. B1 closes completely as real routed P1 plus original-backed P2; B0 remains genuine no-sidecar legacy. Total 59,000. C1–C5 | ADD-I, MEMBER, LOAD; KIT-12, OWN-08; I |
| FAQB-008 | T8; fresh Send all eight portions | W1 = 2 bread/300 g; eight complete portion issue allocations and eight single-station tasks in one settlement. All eight bind, original payable stays 88,000; no committed prefix of any size. Original Add's 18 FOOD writes remain authentic and unchanged. Do not invent an ingress native-frame count. C1–C5 | ADD-A/I, LOAD, OP §6.1; STK-03, Q-DB-03; I/R |
| FAQB-009 | T4; BeginCollection for O, with no selected-subset exception | All four unsent portions bind and reserve total 4 bread/600 g. On-hand stays 10/1,500; available becomes 6/900. Saved payable lock = 50,000. Each new quoted binding has preparation revision 1/storage revision 2, NOT_SENT, reservation linkage, no issue/tasks. No cash/tender/sale effect. C1–C5 | ADD-I, MEMBER, OP §§6.1,8–9; KIT-15, STK-01; I |
| FAQB-010 | T-MIX; BeginCollection for entire O | Unsent P0,P2,P3,P4 reserve 4 bread/600 g; on-hand = 10/1,500, available = 6/900, locked payable = 59,000. P2/P3/P4 each bind once to NOT_SENT revision 1/storage 2; P0 retains its genuine routed recipe/allocation rules. Prior P1 preparation/issue/tasks stay unchanged and are not reserved/issued again. Genuine financial membership may be attached as required, without altering old physical facts. C1–C5 | ADD-I, MEMBER, LOAD, OP §§6.1,9; KIT-12,15; I |
| FAQB-011 | T8; BeginCollection for entire order | Reserve 8 bread/1,200 g; on-hand = 10/1,500, available = 2/300; lock = 88,000. All eight bind once with NOT_SENT revision 1/storage 2; zero new issues/tasks/collections. No bind or lock prefix. C1–C5 | ADD-I, OP §§6.1,8–9; KIT-15, Q-DB-03; I/R |
| FAQB-012 | T4; own-check displays only first page containing P1/P2; P3/P4 remain outside page; BeginCollection | Page boundaries do not reduce the complete-order census. Reserve 4 bread/600 g, bind all four, lock 50,000 as FAQB-009. Unsent summary counts four before collection. A UI success for only the visible two is a failure. C1–C5 | ADD-O/I, LOAD; KIT-15, Q-DB-07; I/L4 |
| FAQB-013 | T1; genuine BeginCollection reserves both servings and locks 22,000. Record a synthetic configured external-tender collection 22,000 through genuine local payment, then SendReserved using the original reservation | Before SendReserved, on-hand 10/1,500, reserved 2/300, available 8/1,200; payment itself adds no issue and drawer cash stays 100,000. SendReserved converts exactly that reservation to one complete issue per portion: on-hand 8/1,200, reserved 0, available still 8/1,200, two station tasks. Total collected remains 22,000 with no new tender/cash effect from send. Same original quotation/economics and pinned W1 snapshots. C1–C5 | ADD-I, OP §6.1; KIT-12,15, STK-08; I/R |
| FAQB-014 | As FAQB-013; another genuine order reserves the remaining 8 bread/1,200 g in W1, so unreserved availability is zero. Change fresh route claim to W2 and current price to 14,000 while the pinned W1 execution path remains genuinely supported and authorized | SendReserved uses the original W1 allocation/station/snapshot and 22,000 payable. W1 on-hand becomes 8/1,200, the other order's reservation stays 8/1,200, available stays zero; W2 stays 10/1,500. Its own 2/300 reservation is converted once despite zero free stock. No new quotation or fresh binding. C1–C5 | ADD-I, OP §6.1; KIT-09,12,15; I/N7 |
| FAQB-015 | Existing paid or OutcomeUnknown reservation from FAQB-013; pinned kitchen support becomes unavailable; attempt SendReserved/recovery | No fabricated successful issue, fallback route, refund, release, cancellation or rollback. Reservation, original allocation/snapshot/identity, paid/unknown evidence and prior money effects remain durable and unavailable to another sale. Recovery availability is reported separately from fresh ingress. C1,C3,C4 | ADD-I, OWNER-K, OP §§6.1,8–9; STK-08, PAY-04, UX-06; I/R |

## Rejection, authority and atomic failure cases

Each refusal is a separate run from a restored authentic fixture. Do not reuse
one mutation's failure as evidence for another mutation.

| ID | Fixture and inputs/actions | Exact expected observable result | Sources / original mapping / profile |
| --- | --- | --- | --- |
| FAQB-016 | Genuine quotation installation/profile read succeeds, but execution support is absent; save authorized blocked unpaid T1 Add, then attempt fresh Send and BeginCollection separately | Blocked unpaid Add remains a valid durable prerequisite with zero physical/money effects. Both physical ingress operations refuse; P1/P2 remain quoted at original revisions and 22,000; zero new binding/reservation/issue/task/lock. Profile/preview/read-only preparation cannot authorize execution. C1,C3,C4 | OWNER-K, ADD-A/I, PREP; STK-01, Q-SEC-01; I/L4 |
| FAQB-017 | T1; independently remove current route claim, current station, current warehouse, or active configuration; also replace the applicable original recipe with a new recipe publication | PREP returns unavailable null for the explicitly ordinary unavailable conditions. Fresh Send and BeginCollection refuse observably with C3, original quoted state and 22,000 retained. Neither a guessed route nor current replacement recipe supplies a binding. C1,C3,C4 | PREP, ORIG, ADD-I; KIT-09, STK-01; V/I/N7 |
| FAQB-018 | T1; genuine dangling route claim, missing immutable publication/configuration version, corrupt original facts, I/O failure or expired source loan; each independent | PREP propagates failure rather than null/success/default; literal-original verification fails. Ingress receives no usable preparation or partial cut and meets C3. A prior successful DTO/cache entry cannot mask any failure. Error class/message is not fixed. C1,C3,C4 | PREP, ORIG, LOAD; REL-10, Q-DB-06; V/I/R |
| FAQB-019 | T1; original recipe/output/ingredient revision ceases to be applicable before ingress, while old signatures still verify; genuine current price alone is not the changed fact | Refuse both fresh operations; signatures do not prove current applicability. Do not substitute the new SKU/recipe revision or manufacture missing publication bytes. Quotation/batch/prior work unchanged. This is distinct from the price-only successful FAQB-003. C1,C3,C4 | PREP, ORIG, WIRE, CAT §6; KIT-09; I/N7 |
| FAQB-020 | T1; sellable meat 250 g, bread 10; Send P1,P2 requires 300 g | Refuse with shortage meat 50 g; no issue or binding of either portion, on-hand still 10/250. A later deliberate separate request selecting only P1 with a distinct operation ID can issue 1 bread/150 g, leaving 9/100 and P2 unbound. The rejected original operation is not rekeyed/reinterpreted. C1–C5 | OP §§6.1,8, ADD-I; STK-03, KIT-11; I |
| FAQB-021 | T-SAME-SKU; select two portions, meat available 250 g; separately use T1 with only expired, blocked, quarantined or others' reserved meat | Shared-SKU requirements aggregate to 300 g and reject with shortage 50 g even though 120 g and 30 g individually fit. Non-sellable/other-reserved stock contributes zero available quantity. No stock-negative override, service substitution or reservation borrowing. C1,C3,C4 | PROJ, OP §8, CAT §6; STK-01,03–04; I |
| FAQB-022 | T4; BeginCollection; complete-order meat available 599 g, bread 10; the displayed/selected-looking prefix would fit | Whole unsent order needs 600 g: refuse with meat shortage 1 g. On-hand/available remain 10/599; no portion binding/reservation or 50,000 lock. A missing stock position/required allocation similarly refuses before effects; missing is never interpreted as unlimited or zero-cost stock. C1,C3,C4 | ADD-I, OP §§6.1,8; STK-01,03; I/L4 |
| FAQB-023 | T1; stale expected order/preparation version, zero/excess selected quantity, duplicate selected portion, wrong order member, invalid recipe/choice/modifier facts, closed/unpaid-state conflict; each bound existing public-request variant | Reject the entire operation and meet C3; no partial selected subset, raw-note rewrite or silently updated expected version. Exact request framing/bounds must come from UNBOUND-C1, not guessed fields. C1,C3,C4 | OP §§5–6.1, ADD-I, MEMBER; OWN-09, STK-03, Q-SEC-07; I/R |
| FAQB-024 | T1; unauthenticated/admitted-only/kitchen-service caller, wrong owner/branch/company/org, disabled employee, expired/revoked session, unadmitted/retired device, absent/denied action permission, inactive/non-food company activity; each separate direct request | Master refuses before business effects even when UI/profile/prepared value says available. Owner/scope is authoritative, not caller-supplied. No hidden financial/customer projection is returned. Earlier Add and 22,000 remain unchanged. C1,C3,C4 | ADD-I, OWNER-K, OP §2, CAT §1; OWN-01–03,07, TAX-07, Q-SEC-01,03–06; I |
| FAQB-025 | T1; actual session/device/employee/permission/activity revocation or deny activation competes with binding commit; pause after read-only preparation, then schedule both writer orders | If revocation activates first: C3, stock 10/1,500, quoted 22,000, no lock. If genuine business settlement wins while authority is current: preserve its exact complete FAQB-002 or FAQB-009 result after revocation, with original actors/resources. No stale cached grant or missed notification decides the race. Revoked-caller access to a nonmonetary original result is not assumed; see UNBOUND-C2. C1–C5 | ADD-I, CAT §1, OP §5; CFG-05, Q-SEC-06, Q-RES-01; R/N7 |
| FAQB-026 | T1; duplicate same operation ID/payload concurrently, lose reply, reconnect/retry and restart; do separately for Send and BeginCollection | One original settlement. Send ends at 8/1,200 with the same two tasks/issue identities and 22,000. BeginCollection ends on-hand 10/1,500, reserved 2/300, available 8/1,200, lock 22,000 with exactly once-bound revision 1/storage 2. All retries recover the original result/actors/digest; no new operation, sidecar, binding, reservation, task or price. C1–C5 | ADD-I, OP §5, Q §2; KIT-02, REL-04, Q-RES-02; R |
| FAQB-027 | After FAQB-026, reuse its exact business operation ID with changed selected member/order/version/amount-bearing payload or other canonical business field | Payload mismatch is rejected, preserving the original committed result and effects byte-for-byte. It cannot reprice, extend the send, rebind to W2 or become a new collection. Transport delivery/request identity alone is not the durable key. C1,C3,C4 | OP §5, Q §2; KIT-02, Q-RES-02; R |
| FAQB-028 | N3 client-master partition before submit and after an uncertain submit; Back/logout/account switch/device move/reconnect | Before master submission there are no effects. After an unknown submit, the client preserves the original operation/digest/actor and queries/retries that operation; actual durable state is either the full original settlement or none. No independent client commit, new charge/send identity or relabelled actor. New user cannot inherit private original UI. C1,C3–C5 | OP §§2,5, CAT §8; OWN-02, REL-03, PAY-04, UX-06; R/N3 |
| FAQB-029 | Kill process before genuine settlement while binding/stock/task or reservation/lock work is in progress; restart with authentic unchanged originals | Fresh connection shows no prefix and no success. T1 remains quoted 22,000, stock 10/1,500, no lock/tasks/issues. Retrying the same unresolved original identity after the failure is cleared produces at most one full settlement; a durable refusal cannot be silently converted into a fresh operation. C1,C3–C5 | ADD-I, OP §5; REL-10, Q-DB-03–04, Q-RES-02; R |
| FAQB-030 | Kill after genuine commit before response; change only current price/route after restart, retaining original binding sources; recover original | Send result remains W1 snapshots, original operation/actors, two tasks/issues and stock 8/1,200. Collection result remains original W1 reservations and lock 22,000, on-hand 10/1,500, available 8/1,200. Literal original binding cut proves W1; no rebind/reprice on replay and no current-view backfill. C1–C5 | ORIG, LOAD, ADD-I; KIT-02, REL-04, Q-RES-02,09; R |
| FAQB-031 | Inject real storage/fault failure before/after every meaningful binding, stock, kitchen/financial, result, claim, audit and outbox settlement boundary; also T8; use supported production driver | Every observation is no business commit or the one complete specified commit. No bind-only state, partial component issue, partial selected portion, reservation without complete binding, lock without all unsent reservations, success without real durable result, or missing required native complement. Old committed work survives every failed new operation. Unknown physical evidence remains explicit. C1–C5 | ADD-I, LOAD, OP §5; REL-10, Q-DB-03–06; R |
| FAQB-032 | FAQB-002 commits; kitchen dispatch/printing reply is lost, printer unavailable or process ends during delivery; replay/reprint | Existing stock 8/1,200 and original two portion tasks/issue identities remain committed. Delivery/print uncertainty is explicit and recoverable under the same job/operation; no second issue/task/preparation instruction, automatic stock rollback or fresh binding. An allowed copy is identified as repeat. C1,C3–C5 | OP §§5–6.2, ADD-I; KIT-02,08, UX-08; R/N8/H |
| FAQB-033 | Two genuine unpaid two-portion orders compete for exactly 2 bread/300 g. Race Send/Send, BeginCollection/BeginCollection, and Send/BeginCollection | Exactly one entire order acquires stock; loser retains all original quoted state/economics and gets current shortages, with no bindings/lock/tasks. Send winner: on-hand/available 0/0, issued 2/300, reserved 0. Collection winner: on-hand 2/300, reserved 2/300, available 0/0, no new issue/tasks. No mixed winner across ingredients/portions. C1–C5 | ADD-I, OP §§6.1,8; STK-02–03, Q-RES-01; R |
| FAQB-034 | Same T1 selected P1,P2; two distinct fresh Send operation IDs compete from the same valid unsent state | At most one binding/issue of each selected quantity; complete winner stock = 8/1,200 and two tasks. Losing operation cannot re-execute those portions, alter the winning operation or create a second independent ticket. Record actual version conflict/rejection without inventing its wire name. C1,C3–C5 | OP §§5–6.1, ADD-I; KIT-02, STK-02, Q-RES-01; R |
| FAQB-035 | Same T1; fresh Send P1,P2 races whole-order BeginCollection, with genuine bound guards; execute both serial orders and overlapping schedule | Every concurrent result must equal a permitted observed guarded serial outcome. Send-first yields one issue 2/300, stock 8/1,200, two tasks; a later accepted collection reserves none of these issued ingredients and locks only original 22,000. Collection-first yields stock 10/1,500 with reservation 2/300 and lock 22,000; later physical issue uses that same pinned reservation through existing SendReserved semantics, never another free-stock issue. Any stale/locked fresh operation is a C3 refusal. No atomic binding prefix or duplicate stock ownership is permitted. Exact fresh-Send-after-lock admission is UNBOUND-C3; do not invent a fallback. C1–C5 | ADD-I, OP §§5–6.1,8–9; KIT-12,15, Q-RES-01; R |
| FAQB-036 | Genuine route/station/warehouse/recipe/SKU activation competes with source verification and settlement; additionally mutate caller-held routing collections during asynchronous verification | A successful fresh operation has one genuine applicable original cut and a complete matching W1 or W2 route/source/resource decision, never a hybrid. Inapplicable original recipe/revision or missing execution support yields C3. Caller mutation cannot replace checked facts, change admitted resources or change committed routing. Native original recovery retains that actual decision. C1–C5 | PREP, PROJ, ORIG, ADD-I; KIT-09, Q-RES-01; R/N7 |
| FAQB-037 | T1 with pending handoff; separately a genuine existing collection/closed order or paid/unknown reservation; attempt unsupported fresh quotation ingress | Pending handoff/illegal fresh state or authority refusal has C3. No automatic handoff, unlock, reassignment, cancellation, refund, reservation release or rollback. Prior actors and committed physical/financial facts remain intact; recovery is separate from fresh ingress admission. C1,C3,C4 | ADD-I, MEMBER, OP §§2,5,9; OWN-04–05, STK-08, PAY-04; I/R |

## Original membership, source shape and genuine closure

For negative native/source cases, corruption is performed only in a disposable
synthetic fixture via a separately bound real storage/source fault mechanism.
Original/frozen evidence is never edited. No guessed native frame or mock
certificate establishes that a native verifier was exercised.

| ID | Fixture and inputs/actions | Exact expected observable result | Sources / original mapping / profile |
| --- | --- | --- | --- |
| FAQB-038 | B1 all-quoted, mixed P1 routed/P2 quoted, and all-routed after genuine conversion; independently remove/add/duplicate/reorder/substitute a portion/sidecar or price line; wrong branch/order/batch; orphan sidecar; missing unselected P1 sidecar while selecting P2 | Complete structural join and genuine current/original read or ingress refuse, no partial batch/C3. Every sidecar-backed batch requires exactly one sidecar per original member even when all routed; legacy absence cannot excuse missing sidecars. Arrays are in exact original price-line order. C1,C3,C4 | MEMBER, LOAD, ADD-I; STK-03, Q-DB-02; V/I |
| FAQB-039 | Valid structural inputs; independently change original quantity/pricing SKU/commercial line/price revision/unit price/provenance, recipe/output/choice/modifier set, raw notes, literal signed bytes, ordered original source prefix, or snapshot component order/quantity; test valid raw modifier-set order difference separately | Any differing required original fact refuses before effects; raw notes require genuine transition continuity even when a pure join alone cannot prove it. Valid matching raw modifier set in a different order is allowed by MEMBER and does not reorder immutable quotation modifiers. No current-price/source regeneration is accepted. C1–C4 | MEMBER, ORIG, ALIAS, WIRE, LOAD; TAX-03, KIT-09, Q-DB-02; V/I |
| FAQB-040 | Apply each source/route/value mutation in matrix W below independently | Observable rejection occurs at public construction/admission or the relevant checked boundary, as required; no successful projection/preparation/ingress, input mutation or partial result. Record actual stage. A constructor refusal cannot be reported as genuine verifier or atomic-operation execution. Exception name/message is unconstrained. C1–C4 | WIRE, PROJ, ORIG, ALIAS; Q-SEC-07; V/I where representable |
| FAQB-041 | Lawful value shape and crypto; genuine source cases with wrong pinned company/key trust, current applicability mismatch at literal binding cut, substituted publication/version payload or producing operation, missing immutable original, source revision confused with definition revision, old Add cut substituted for binding cut, or reconstructed current view offered as original | Authentic original verification fails without default acceptance; no usable partial resources/batch or business effects. A valid signature/authority ID/DTO/Boolean/read-only prepared value cannot prove native custody or chosen original-cut applicability. Must execute genuine original source/native verification, not FAQB-040 construction. C1,C3,C4 | ORIG, PREP, LOAD, WIRE; Q-SEC-01,09, Q-DB-02; V/I/R |
| FAQB-042 | Actual generation-one B1 producer; missing, duplicate, contradictory/unknown profile, changed canonical original request/order/batch/member/line/quantity; all-routed sidecar-backed current rows with missing original quoted profile; genuine legacy B0 control | B1 can only classify as QUOTED_ADD with exactly one original ActivityProtectedQuotedAdd producer and complete native original membership. It cannot become legacy from routed bodies, a derived ID, missing observations or cache. Invalid origins refuse. Genuine B0 uses its separate routed-origin checks and needs no invented sidecar. Pure profile classification never proves custody. C1,C3,C4 | LOAD, MEMBER; REL-08, Q-DB-02; V/I |
| FAQB-043 | Real conversion producer/original cut: missing/extra/substituted before/after write, prior row, claim, result, kitchen/stock/financial/source complement or immutable sidecar/batch change; source proof succeeds but actual native conversion ownership is absent; queued whole-original proof never completes | Current/original acceptance and ingress refuse; full producer/native/writer census cannot be replaced by shape/source proof, unrelated Add ownership, an enqueued promise or unexplained observations hidden in cache. Missing observations fail rather than prove absence. C3 preserves earlier committed work and original operation identity. Each real mutation needs UNBOUND-F3, not invented frames. C1,C3,C4 | ADD-O/I, ORIG, MEMBER, LOAD; Q-DB-02–03, Q-RES-09; V/I/R |
| FAQB-044 | Lawful quoted, mixed and routed original pair/batch after complete batch proof; derive ALIAS supplement independently; change exposed/input collections or later routing; genuinely omit an admitted required source/native resource | The exact structural alias set is R below, retained immutably; quoted symbolic keys invent no station/warehouse/snapshot/allocation. Genuine operation additionally retains complete authentic observed resources and native/effect complement; omission causes refusal, not a smaller accepting set. An extra unexplained observation cannot be silently discarded. Pure alias success supplies no execution/native proof. C1–C4 | ALIAS, ORIG, LOAD, PREP; Q-DB-02, Q-RES-09; V/I |
| FAQB-045 | T-MIX current whole-order read with page excluding P2/P3/P4; selected original/station read for P2; repeated same-loan reads; missing outside-page member/sidecar or failed/in-progress cached join | Whole-order read closes all original-backed batches, returns commercial total 59,000 and complete unsent count 4, retaining actual mixed bodies. Selected original/station read closes complete B1 including P1, not merely P2; unrelated selected-legacy duties stay separate. No cache grants success until the exact join completes within its loan/budget. Missing required fact yields no usable partial cut. Own-check view exposes required business detail, not recipe/signature/warehouse/stock internals. C1,C3,C4 | ADD-O, MEMBER, LOAD; OWN-03,07, Q-DB-07; V/I/L4 |
| FAQB-046 | After genuine W1 conversion and later W2/price activation, restart and verify literal original result/history; separately original signed row, producer, native claim or observation becomes missing/corrupt/incompatible/expired | With authentic originals retained, return the exact original W1 routing/economics/operation/actors/effects. With missing/corrupt originals, refuse with no usable repaired/backfilled cut, no current-price/route substitution and no new identity. Existing paid/unknown physical/money evidence remains preserved even when fresh/history availability is blocked. C1,C3,C4 | ORIG, LOAD, ADD-O/I; REL-04,08, Q-RES-09; V/I/R |
| FAQB-047 | Supported consistent local backup containing mixed histories, original operations, stock/reservations/tasks and an unknown collection; restore/restart with fresh admitted device/session; separately corrupt/truncate/tamper or use wrong branch/key backup | Coherent supported restore retains exact covered original identities/actors/quotation/batch/economics/pinned route/stock and financial evidence and recovers the original outcomes once. No bearer/private-key cloning, silent reservation release, duplicate issue or fabricated missing tail. Invalid restore leaves prior usable state intact and reports gap/refusal. No central execution required or claimed. C1–C5 | OP §12, LOAD, ADD-I; REL-09–10, Q-DB-09–10, Q-RES-08–10; R/H |
| FAQB-048 | Owner/current permitted cashier and narrow kitchen account inspect mixed pending ingress; notification ACK/stale UI grant, Back/logout and post-revocation new session; recover unresolved original only with a genuinely authorized recovery path | Business details/preparation and original commercial totals remain accurate, clearly blocked when binding/support unavailable. Kitchen sees only its station tasks; sidecar/signature/source/warehouse/stock internals and unrelated private order/financial data do not leak. ACK/cached grant supplies no send/payment authority. Unresolved original operation remains attributed/protected; new user does not relabel/reissue it. Revoked-caller original-result policy remains UNBOUND-C2. C1,C3,C4 | ADD-O/I, OWNER-K, OP §2, CAT §8; OWN-02–03,07, CFG-07, UX-06–07, Q-SEC-04,06; I/L4/R |

### W — independent source/value mutation matrix

Each row is one parameterized FAQB-040 variant. Start from a lawful fixture;
change only the stated fact. If no lawful public value can represent the
mutation, the constructor/admission refusal is the expected observation and the
downstream verifier variant remains unexecuted. If it is representable, use the
actual checked boundary and record refusal there. Genuine storage/authentication
proofs remain FAQB-041–043 obligations.

| Variant | Independently changed fact | Required observable result |
| --- | --- | --- |
| W01 | Arbitrary quotation ID or snapshot ID instead of WIRE-derived identity | Reject |
| W02 | Portion/activity/channel/recipe/publication/output identity or definition revision differs from saved quotation | Reject |
| W03 | Different choice, ordered modifier facts, literal description, yield/portion/pricing SKU | Reject |
| W04 | Missing, extra, reordered or collapsed original ingredient component; changed SKU/revision/quantity | Reject |
| W05 | Nonrepresentable fractional ingredient requirement, silently rounded/rescaled quantity, incompatible unit/scale | Reject |
| W06 | Signed-publication bytes or exact ordered original source prefix replaced, omitted, duplicated, reordered or extended by an original-looking publication | Reject |
| W07 | Original reference has zero generation, absent signing key, absent FOOD producing operation, or non-null catalog producing operation | Reject |
| W08 | Source reference has missing mandatory authorizedBy/id, malformed UUID/digest or incompatible value encoding | Reject |
| W09 | Route keys missing/extra/reordered or a station substituted for a symbolic key | Reject |
| W10 | Two required routes use the same station or a station revision is zero | Reject |
| W11 | Missing/extra/substituted route version, station-version reference or nonmatching derived snapshot ID | Reject |
| W12 | Appended reference uses publication kind rather than local.food.configuration-version, zero storage generation, non-null signing key or absent original operation | Reject |
| W13 | Appended configuration operation ID differs from version ID | Reject |
| W14 | Appended source duplicates/replaces an original publication or another required native version | Reject |
| W15 | Quoted body appears under routed schema or routed body appears under quotation schema | Reject |
| W16 | Generation-one sidecar/batch operation mismatch, wrong pair/order/batch identity or generation | Reject |
| W17 | Sidecar-backed routed member pretends to be initial preparation revision zero | Reject |
| W18 | Portion storage revision disagrees with preparation revision plus one | Reject |
| W19 | Duplicate/grouping mismatch: no member portion equals shared commercial line, or shared-line raw item/choice/modifier/notes disagree | Reject |
| W20 | Any quoted member remains while order has handoff/collection/close; incompatible paid/issued state fabricated in a quoted body | Reject |

No W row fixes an exception type, message or implementation stage. Lawful
input/output collection mutation tests assert defensive retention under PROJ,
ORIG and ALIAS, not that mutable data is permitted to alter a checked result.

### R — exact resource supplement

For each actual original pair, let Q be its literal sidecar quotation, P its
actual quoted or routed portion, and B its genuine immutable price batch after
the complete batch join. Construct the expected set from these independently
frozen input fields, deduplicated by (kind, UUID):

- ORDER_CUSTODY: order, portion, immutable sidecar, price batch.
- AUTHORIZATION: recipe, recipe publication; each distinct output/pricing/
  ingredient SKU; every ordered original source's id, authorizedBy, optional
  signingKeyId and optional operationId as its same UUID; price provenance's
  company publication/rule and optional policy entry/publication/branch override.
- STOCK: each distinct output/pricing/ingredient SKU.
- For actual routed P additionally ORDER_CUSTODY: routed snapshot and each routed
  station; AUTHORIZATION and STOCK: actual warehouse; AUTHORIZATION: every routed
  station and each routed source's id, authorizedBy, optional signingKeyId and
  optional operationId. The original source prefix remains in that routed list.

This is exactly the ALIAS supplement. It invents no reservation, issue, task,
tender or financial alias. The full operation requires the separate genuine
order/owner/preparation, authority/signing/version, warehouse, route-definition,
product/tax, stock, snapshot and actual kitchen/financial/native observed union.
UNBOUND-F3 must bind that authentic complement and its before/after/result/claim
census before C4 can be exercised. A shape-only R assertion is not a full-resource
or native-ownership acceptance result.

## Unbound execution bindings and behavior questions

The business amounts, atomicity, immutable originals, current authority,
complete-order reservation and pinned SendReserved oracles above are frozen.
The following missing details cannot be invented by an executor.

| ID | Missing authentic fixture or observable contract | Required binding; current status |
| --- | --- | --- |
| UNBOUND-F1 | Genuine local synthetic signed recipe/SKU publication/pricing capture, trusted key/company and literal original Add producing cut | Produce the fixed business facts through real authorized local paths; freeze actual source IDs/row generations/digests/canonical bytes, producer operations and original ownership before execution. No borrowed old freeze or arbitrary signing DTO proves it. UNBOUND |
| UNBOUND-F2 | Genuine legacy, mixed and all-routed sidecar-backed histories plus existing paid/unknown reservations | Establish real original producer profiles and committed transition history satisfying the prerequisite oracles. No direct fake custody rows. UNBOUND |
| UNBOUND-F3 | Authentic conversion native frames, complete before/after/prior/write/claim/result/source/job/effect census, exact full resources, mutation/failure and source-loan fixtures | Bind actual retained production operations and public observable read/verification seams. Keep unpublished native identities relational to genuine originals; do not guess frames or use mock proof. UNBOUND |
| UNBOUND-F4 | Real supported local driver/process/fault barriers, normalized RPC replay/permission activation schedules, restart and consistent backup/restore harness | Independently bind production boundaries and reproducible scheduling; document platform/driver/lifetime limits. No build, harness or application execution is part of this freeze. UNBOUND |
| UNBOUND-C1 | Public normalized fresh Send and BeginCollection admission, request guards, capability discovery, success/rejection result framing and existing quantity bounds are not defined concretely by the assigned behavior files | Supply a behavior-only contract identifying the supported production boundary and canonical payload/result interpretation. Keep the frozen business oracles; do not guess new RPC discriminators, fields, schemas, native frames or exact Send revision increments. UNBOUND |
| UNBOUND-C2 | OWNER-K expressly leaves branch draining and nonmonetary original-result access after revocation unresolved | Owner behavior decision is needed before asserting a revoked caller may retrieve an old result. Preservation, current-authority refusal and authorized original recovery remain required now. UNBOUND |
| UNBOUND-C3 | Exact admission of a fresh Send arriving after a BeginCollection lock versus required SendReserved entry is not concretely specified here | Bind the existing public guarded serial behavior before the concurrency test executes. It must preserve original reservation, own-allocation accounting, pinned routing and one issue; cannot invent a free-stock fallback. UNBOUND |

Missing fixtures prevent execution, not requirements-based refusal assertions.
No case is PASS, no central work is activated, and no hardware/owner acceptance
is established by this document.
