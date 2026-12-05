# Commerce / inventory independent manual checklist — v1

**NOT RUN.** Owner local-only qualification. Do not mark any item passed from this design, compilation, domain-only tests, fake repositories or screenshots alone. Freeze/version with the lead before execution.

## Before every run
- [ ] Record named implementer, executor and independent reviewer separately from designer; exact candidate/build/schema/protocol/config/driver/fixture hashes.
- [ ] Provision only isolated synthetic already-authorized local branch/accounts/devices. No default production administrator, live customer data, central backend or real charges.
- [ ] Validate the relevant supplied configuration and resolve listed ambiguity before the affected variant; missing policy is not unlimited permission.
- [ ] Use actual installed CMP, protected same-device master adapter AND admitted-client LAN/P2pKit path; actual persistent production driver. Disable WAN before startup; repeat with no standby.
- [ ] Snapshot independent source ledgers/custody/entitlements/history at a known cut. Map semantic command labels to actual public bindings without changing expected outcomes.
- [ ] Run duplicate/same-ID-different-body/actor, stale state, denied scope, relevant race, pre/postcommit, cancel/logout/restart/partition/restore variants from variant-matrix.json at EVERY persistent boundary.
- [ ] Never repeat a synthetic physical payment because the reply was lost; recover the original operation/actor/reservation.

## Feature-by-feature business checks
For each row perform the E case via CMP and I case via both real integration routes. Detailed fixtures/inputs/exact assertions and failure variants are in cases.json. A checkbox is a run record pointer, not a conclusion.

| Done / evidence | Scenario or family | Check and first exact observable |
|---|---|---|
| [ ] evidence: ____ | CASH-01 | Counted opening is custody, not a sale — Exactly one open session SA binds A and DA; immutable opening movement is 100000 minor units. |
| [ ] evidence: ____ | CASH-02 | Exclusive drawer and default cashier assignment — Reject occupied DA; A remains its only custodian with 100000 minor; B acquires no session/cash. |
| [ ] evidence: ____ | CASH-03 | Exact net cash, external tenders separate — 100000+500000-40000-20000+10000-15000-300000=235000 minor in DA. |
| [ ] evidence: ____ | CASH-04 | Counted variance stays an actual fact — Report cut expected 235000, actual 236000, overage +1000 minor. |
| [ ] evidence: ____ | CASH-05 | Closing custody uses actual count — Actual closing disposition 236000 = SAFE 186000 + retained DA 50000 minor; not a 185000 transfer derived from expected cash. |
| [ ] evidence: ____ | CASH-06 | Authentication changes never move a till — SA stays open, attached to A/DA with 100000 minor; zero close, transfer or new opening. |
| [ ] evidence: ____ | CASH-07 | Old receipt refund pays from today, not yesterday — Today DB decreases 20000 to 30000 minor; old report bytes, original operator, count and cash cut remain unchanged. |
| [ ] evidence: ____ | CASH-08 | Unknown collection cannot disappear at close — Until conclusive recovery, retain operation ID, external attestation, actor A/session SA, payable lock and one reserved unit; no new charge instruction. |
| [ ] evidence: ____ | CASH-09 | Close/payment admits only a valid cut — Payment-before-cut branch: exactly one 10000 cash receipt before cut, expected and actual 110000. |
| [ ] evidence: ____ | CASH-10 | Review appends without rewriting earlier shift — One linked review event preserves SA count 236000/expected235000/variance1000; attempted overwrite rejects. |
| [ ] evidence: ____ | CASH-11 | Lost safe ACK is one unresolved transfer — Sender balance 70000; unresolved transfer custody 30000 until receiving confirmation; branch conserved total100000. |
| [ ] evidence: ____ | CASH-12 | Insufficient cash keeps refund/payment due — First attempt cannot claim paid: DA remains5000, refund due10000, no cash negative or artificial alternative tender. |
| [ ] evidence: ____ | OWN-01 | Same person requires distinct branch account — All A-on-B2 attempts deny; no B2 session/order/cash event or B1 data leakage. |
| [ ] evidence: ____ | OWN-02 | Switch user retains protected original operation — B sees neither A private UI nor tokens/customer detail/attestation; operation lookup/reuse denies without relabeling. |
| [ ] evidence: ____ | OWN-03 | Owner-private orders enforced on every read and edit — PRIVATE absent from B list and all direct/subscription/cache paths deny or redact all protected data; no transient private-screen flash. |
| [ ] evidence: ____ | OWN-04 | Handoff accepts once without moving earlier cash — Before acceptance A is sole owner; after acceptance B is sole owner exactly once. |
| [ ] evidence: ____ | OWN-05 | Handoff/payment and competing offers serialize — If collection lock wins, A/SA and reserved stock remain locked; ordinary B acceptance rejects until explicit resolution. |
| [ ] evidence: ____ | OWN-06 | Absent owner reassignment needs bounded grant — B becomes owner with M reason/approval audit; creator A and prior10000 collector A/SA stay unchanged; remaining20000. |
| [ ] evidence: ____ | OWN-07 | Kitchen and courier receive necessary projections only — K sees assigned portions/modifiers/allergens/notes/routes and task state, not payment/tender/customer contact/margins unless task-required explicitly scoped. |
| [ ] evidence: ____ | OWN-08 | Split/merge preserves money, weighted slices and original issues — Split CH1 payable15500/collected7000/due8500; CH2 payable19500/collected7000/due12500. Totals35000/14000/21000 exactly. |
| [ ] evidence: ____ | OWN-09 | Cross-scope and incompatible split/merge are atomic denials — All requests reject without moving a quantity, fee, reservation, payment or owner and without exposing remote/private bill contents. |
| [ ] evidence: ____ | OWN-10 | Return operator gets limited historical receipt, new linked return — Lookup exposes only necessary immutable lines/tender allocation/remaining entitlement; active private order remains denied. |
| [ ] evidence: ____ | OWN-11 | Independent mistaken order is not a transport retry — Two independent operation IDs originally create two real issues/attestations, not silently deduplicated by similar bodies. |
| [ ] evidence: ____ | KIT-01 | Kitchen send issues ingredients once for selected portions — Bread10-2=8; meat1500-300=1200g; remaining ingredient value11200 minor, issued/WIP2800. |
| [ ] evidence: ____ | KIT-02 | Lost send result never duplicates ticket/stock — Recovered original portion/task/issue IDs and original2800 cost; bread8/meat1200; no second issue or independent prep instruction. |
| [ ] evidence: ____ | KIT-03 | Verified unstarted cancellation restores original one portion — Exactly P1 original issue reversed: bread9, meat1350g, ingredient value12600; P2 WIP1400. |
| [ ] evidence: ____ | KIT-04 | Started cancellation is waste, not a second issue — Bread8/meat1200 stay; no original ingredient reversal and no second negative ingredient movement. |
| [ ] evidence: ____ | KIT-05 | Mixed started quantities restore only verified remainder — Restore3 bread/450g/value4200 only; ending bread8/meat1200/ingredient11200; started waste2800. |
| [ ] evidence: ____ | KIT-06 | Start/cancel race cannot restore consumed food — Cancellation wins: bread10/meat1500/value14000, one reversal1400, zero later valid start; stale KDS start denied. |
| [ ] evidence: ____ | KIT-07 | Printed is not proof of unstarted — Unverified confirmation rejects; cancellation pending, bread9/meat1350 and issued1400 retained, zero reversal. |
| [ ] evidence: ____ | KIT-08 | Printer outage does not roll back a sent order — Committed bread8/meat1200, two portions and issue2800 survive print failure/restart. |
| [ ] evidence: ____ | KIT-09 | Issued recipe/modifier/lot snapshots are historical — P1 restores exactly1 bread/150g/value1400 to original allocation, not2/200 from v2; stock9/1350, remaining WIP1400. |
| [ ] evidence: ____ | KIT-10 | Merchant remake costs new stock but not new customer sale — Two actual issues total2800: original waste1400 plus replacement fulfilled cost1400. Bread8/meat1200. |
| [ ] evidence: ____ | KIT-11 | Remake cannot bypass last component shortage — New send rejects full batch: bread1/meat149 unchanged, no partial bread issue or negative1g, no extra prep task marked started. |
| [ ] evidence: ____ | KIT-12 | Paying sent portions does not issue ingredients again — Cash120000, sale/payable20000, original issue2800 unchanged, bread8/meat1200. |
| [ ] evidence: ____ | KIT-13 | Started customer change needs explicit charge decision — Original paid10000 is not silently edited; linked adjustment/allowed settlement allocation plus additional3000 yields customer net13000. |
| [ ] evidence: ____ | KIT-14 | Any station start blocks whole-recipe reversal — ASSEMBLY unstarted report cannot reverse whole recipe after GRILL starts: zero reversal, bread9/meat1350. |
| [ ] evidence: ____ | KIT-15 | Paid-unsent keeps reservation until one issue or refund — Before send: physical10 bread/1500g/value14000; reserved2/300g; available8/1200; drawer120000; paid20000, explicit unsent state. Reservation survives delay/restart. |
| [ ] evidence: ____ | PAY-01 | Offline external terminal attestation completes locally — External10000 covers payable10000; sale finalizes with one stock issue1/value4000, drawer stays100000. |
| [ ] evidence: ____ | PAY-02 | Partial and not-paid cannot finalize a paid sale — NOT_PAID creates no usable30000 payment; first finalize rejects with due30000. |
| [ ] evidence: ____ | PAY-03 | Split tender permits only actual cash change — Coverage10000+15000-2200=22800; one net cash+12800 gives drawer112800, external10000 separate. |
| [ ] evidence: ____ | PAY-04 | Physical external payment before uncertain storage retains evidence — Durably preserve original semantic payload/ID, actor A/SA, terminal attestation, payable revision, one reservation and unknown status. |
| [ ] evidence: ____ | PAY-05 | Served300 minus actual100 is incident200 — Fulfilled amount30000, actual collection10000, outstanding incident20000 with owner/original line snapshots. |
| [ ] evidence: ____ | PAY-06 | Later incident collection belongs to current shift — Incident20000 ->0 once; DB50000->70000, current collection20000. |
| [ ] evidence: ____ | PAY-07 | Write-off is not cash and does not erase supply — Remaining incident0 with linked approved writeoff20000; original fulfilled30000, actual collected10000, stock/cost4200 remain. |
| [ ] evidence: ____ | PAY-08 | COD delivery, customer pay and courier remittance are distinct — After delivered only: customer due30000, no payment; after customer pays courier holds50000 including own20000 float, net collection30000, SAFE80000. |
| [ ] evidence: ____ | PAY-09 | Failed delivery preserves food cost or inspects sealed returns — Food ingredients remain consumed14.00; waste1400, actual refund12000, no returned recipe stock. |
| [ ] evidence: ____ | PAY-10 | Wrong tender correction after close invents no current cash — Append correction10000 referring to original event and explaining historical overage; preserve original attestation and closing expected100000/actual110000/variance10000. |
| [ ] evidence: ____ | PAY-11 | Excluded customer value types cannot satisfy coverage — Unsupported/release-excluded tenders deny in UI AND direct command; no10000 coverage, wallet, debt-sale or loyalty redemption. |
| [ ] evidence: ____ | PAY-12 | Abandoned pickup stays unfulfilled with explicit settlement — Fulfillment remains abandoned/not-picked-up; original ingredient14.00 remains consumed then waste; no false delivered/picked-up event. |
| [ ] evidence: ____ | PAY-13 | Later dispute appends, not silently reverses sale — Original sale10000, original attestation/actor/session and cost4000 remain; append dispute and external reversal10000, not a retroactive deletion. |
| [ ] evidence: ____ | PAY-14 | Exceptional retail release issues once while unpaid — Release reduces physical stock2->0 with cost8000 and fulfilled obligation20000; zero payment at release. |
| [ ] evidence: ____ | RET-01 | Offline partial return uses local receipt and entitlement — Local receipt alone supports1 unit/refund5000, remaining entitlement2/value10000; no central lookup. |
| [ ] evidence: ____ | RET-02 | Other branch cannot redeem receipt — Reject branch mismatch and identify selling branch without exposing unnecessary private data. |
| [ ] evidence: ____ | RET-03 | Remaining return quantity and amount serialize atomically — Exactly one new accepted quantity1/value5000, remaining0; total lifetime accepted2/value10000 including prior return. |
| [ ] evidence: ____ | RET-04 | Accepted return reserves entitlement during unknown refund — Acceptance consumes entitlement1/10000 immediately; second return rejects even while refund still due/unknown. |
| [ ] evidence: ____ | RET-05 | More-expensive exchange uses restricted offset and only difference cash — Return10000/new sale13000 linked; offset10000+actual3000=13000, drawer103000. |
| [ ] evidence: ____ | RET-06 | Cheaper exchange refunds residual, not store balance — Offset8000 + actual refund2000 = original return10000. Replacement sale8000 covered with no new cash collection; drawer98000. |
| [ ] evidence: ____ | RET-07 | Exchange failure retains accepted return and true settlement — Unavailable replacement rejects; no completed replacement/sale, old return remains accepted with refund due10000 and its quarantined custody1. |
| [ ] evidence: ____ | RET-08 | Prepared food money return does not recreate ingredients — Refund10000 changes current drawer50000->40000; original bread9/meat1350 remains, no recipe reversal. |
| [ ] evidence: ____ | RET-09 | Historical sale allocations and original cost survive current changes — Refund original5130 = net4500+tax630, not current price/rate; remaining refundable quantity1/gross5130. |
| [ ] evidence: ____ | RET-10 | Receiptless exception is disabled until explicit policy and evidence — Both attempts reject: no accepted entitlement, refund liability/payout, stock increase or generic manager bypass. |
| [ ] evidence: ____ | RET-11 | Receipt date drives remedy eligibility; claim deadline survives payout delay — Ordinary claim12 days23h after receipt is not rejected as31 days23h after order. Defect claim29 days after receipt is captured within applicable30-day path. |
| [ ] evidence: ____ | RET-12 | Food change-of-mind exception does not eliminate merchant-fault remedy — Correct merchant-error/quality remedy path remains available despite ordinary change-of-mind exception; accepted refund due10000 or explicit replacement remedy, no blanket denied claim. |
| [ ] evidence: ____ | RET-13 | Promised policy and valid claim outlive ordinary operator ceiling — Preserve more favorable promised30-day policy for earlier receipt; current14 cannot erase claim. |
| [ ] evidence: ____ | TAX-01 | Relevant company revision defeats old branch price — Before activation effective12000; after relevant r6 activation effective15000. Late r5 edit conflicts/superseded and cannot restore12000. |
| [ ] evidence: ____ | TAX-02 | Unrelated price update preserves valid other override — P15000 effective; Q6000 still effective against Qr3. No company-wide reset of unrelated override. |
| [ ] evidence: ____ | TAX-03 | Catalog update respects protected order quote/collection lock — Paid/locked/committed original lines stay10000 each; DRAFT becomes15000 with displayed reprice before customer collection. |
| [ ] evidence: ____ | TAX-04 | Mixed inclusive/exclusive14 percent totals228 — L1 gross11400 ->net10000+tax1400; L2 net10000+tax1400 ->gross11400; net20000/tax2800/payable22800. |
| [ ] evidence: ____ | TAX-05 | Advertised gross discount and partial return conserve mixed taxes — Initial gross30000; discounts1140/1140/720 sum3000; paid allocations10260/10260/6480 sum27000. |
| [ ] evidence: ____ | TAX-06 | Channel-specific fees/tax/tip are explicit — Dine-in: item net10000/tax1400 + service1000/tax140 =payable12540; total net11000/tax1540. |
| [ ] evidence: ____ | TAX-07 | Company boundary includes caches, related IDs and local config — C1 session cannot link/query/activate C2 resources; no financial/stock effects or cross-company cached price/customer leaks. |
| [ ] evidence: ____ | TAX-08 | Local fiscal/document status truthful while external phase held — One stable local document/source identity and number with exact22800 gross; any required fiscal job/payload stays durable with truthful not-configured/pending state, never submitted/accepted. |
| [ ] evidence: ____ | TAX-09 | Reports reconcile supply, paid sales, collection and custody independently — D1 supplied gross70000; fully paid sales40000; actual collections50000= cash20000+external30000; outstanding20000. Do not falsely label70000 as paid or50000 as sales. |
| [ ] evidence: ____ | PRC-01 | Price precedence is declared, previewed and stable — Preview explains rule-A winner80.00 each and alternatives; total24000, deterministic across devices/retry/request ordering. |
| [ ] evidence: ____ | PRC-02 | One best exclusive reduction; stacking only explicit — Default eligible best offer B reduction5000 wins over4000; basket15000, allocations7500 each; not11000/10000 by automatic double consumption. |
| [ ] evidence: ____ | PRC-03 | Bundle return refunds original50, not repriced retained unit — Receipt visibly allocates5000 refundable to each unit, not misleading free/0 on one. |
| [ ] evidence: ____ | PRC-04 | Offer cannot award missing stock or mutate locked payable — Collection begins only after full2 availability; with1 available rejects without tender request or partial hidden stock reservation/issue. |
| [ ] evidence: ____ | PRC-05 | Offline campaign never promises unsupported global single use — Unsupported global promise rejected/pending coordination, not silently reduced to independent one-use-per-branch while claiming global uniqueness. |
| [ ] evidence: ____ | PRC-06 | Purchase cost does not publish selling price — Inventory20/value50000/average25.00; selling base10000 and eligible campaign8000 unchanged. |
| [ ] evidence: ____ | STK-01 | Zero stock blocks before physical collection — Collection guard rejects INSUFFICIENT_STOCK with authorized shortage1; no ask-to-pay, reservation, sale, fulfillment, cash/tender or negative quantity. |
| [ ] evidence: ____ | STK-02 | Last unit reservation is a real transactional race — Exactly one reservation1, other command sees shortage1 and no tender request. Winner consumes1/value4000 once; endingphysical0/reserved0/available0/value0. |
| [ ] evidence: ____ | STK-03 | Component shortage rejects full recipe/kit batch — Two-burger send rejects entire batch: bread10/meat299g unchanged; no hidden bread issue/task/outbox for only available components. |
| [ ] evidence: ____ | STK-04 | Expired, held and reserved are not available — Initial physical11/value11000 but available0; payment rejects without consuming expiry/blocked/quarantine/reserved stock. |
| [ ] evidence: ____ | STK-05 | Weighted/pack barcode conversion and price are exact — Valid code identifies00123, weight1.250kg;80*1.25=10000 payable; stock3.750kg/value15000, issue cost5000. |
| [ ] evidence: ____ | STK-06 | Transfer preserves source carrying value and unresolved shortage — After dispatch source6/value15000, transit4/value10000, destination4/value8000; combined quantity14/value33000 unchanged. |
| [ ] evidence: ____ | STK-07 | Count uses movement cut rather than overwriting concurrent work — After real sale/receipt, book13/value26000 and original reserved2; cut-adjusted actual9-1+4=12, correction-1/value-2000 ->physical12/value24000/available10. |
| [ ] evidence: ____ | STK-08 | Unknown collection reservation cannot expire and resell — A reservation remains1 with original actor/operation/attestation/payable; B sees available0 and rejects, never allocates same last unit. |
| [ ] evidence: ____ | STK-09 | Money refund does not make damaged returns sellable — Accepted returned1 enters quarantine/value4000, available0; refund10000 does not release stock. |
| [ ] evidence: ____ | CAT-01 | Only selected variant combinations with distinct stock/barcodes — Preview and activated fixture contain exactly3 valid SKUs/barcodes, never Cartesian fourthS-RED; rerun import no duplicates. |
| [ ] evidence: ____ | CAT-02 | Pack definition revisions do not rewrite base quantities — First receipt remains24/value4800 and12-unit snapshot; second10/value2000; total34/value6800, not30 or28. |
| [ ] evidence: ____ | CAT-03 | Scale/weighted formats reject ambiguity and invalid dimensions — Stable net1.250kg ->10000 payable. Ambiguous format, incompatible kg/litre without explicit evidenced product conversion, invalid/unstable reading deny with no guessed amount/stock. |
| [ ] evidence: ____ | CAT-04 | Serial identity is whole-unit and return-specific — Receipt2 distinct identities; duplicate S0001 receiving adds0. Sale issuesS0001 only. Fractional return and wrong unsold S0002 deny without entitlement/stock/refund effect. |
| [ ] evidence: ____ | CAT-05 | Released expiry lots selected once, quarantine release retains provenance — Sale chooses only2 unreserved GOOD units: physical7/value14000, GOOD1 still reserved; expired2/quarantine4 unchanged. |
| [ ] evidence: ____ | CAT-06 | Production creates actual finished stock; later sale consumes output — Before send planned10 is unavailable. Send issues500g flour/value1000 +100g butter/value1000=2000 WIP; remaining flour500/butter400/value5000. |
| [ ] evidence: ____ | CAT-07 | Virtual combo preserves component timing; stocked kit uses output — Virtual begin reserves required components; burger send issuesbread1/meat150g once; finalization issuesbottle1 only; service stock delta0. |
| [ ] evidence: ____ | CAT-08 | Invalid capability graphs fail before activation — Each invalid graph/dimension/serial/yield/ratio fails explicit validation; active validversion1 unchanged and usable. |
| [ ] evidence: ____ | CAT-09 | Exhausted tracked SKU cannot turn into untracked bypass — Casual tracking/base-unit conversion/delete rejects; sale still blocked with0 available; no generic service fallback. |
| [ ] evidence: ____ | CAT-10 | Container deposits are receipt liabilities, not reusable balances — Sale customer coverage8000 = beverage6000 + deposit liability2000; net cash8000 ->drawer108000, beverage stock8/cost issue2000; containers held8/outstanding2. |
| [ ] evidence: ____ | PUR-01 | Quick receive links real receipt, bill and one actual payout — Separate linked receipt5/value10000, supplier invoice10000, actual settlement10000/cash payout-10000; drawer90000, supplier due0, stock5/value10000. |
| [ ] evidence: ____ | PUR-02 | Invoice before goods is claim, not receipt — Actual supplier claim20000 saved as unmatched/invoice-not-received; no false received/approved status. |
| [ ] evidence: ____ | PUR-03 | Delivered24 separates accepted22 and rejected supplier custody2 — Initially held24=owned accepted22+supplier-owned rejected2; available22/value22000, rejected value outside purchased pool0. |
| [ ] evidence: ____ | PUR-04 | Last approved PO quantity and source receipt are serialized — One actual receipt3/value6000 and approved allocation3 consumed; other operation source/revision conflict; no duplicate billable allocation. |
| [ ] evidence: ____ | PUR-05 | Partial then excess delivery records real custody but zero tolerance — After first receipt accepted4/value8000, approved outstanding6. |
| [ ] evidence: ____ | PUR-06 | Missing inspection/identity keeps arrivals non-sellable — Held2 visible with pending identity/inspection and allocated PO quantity2 pending, available0; release/substitution attempts reject. |
| [ ] evidence: ____ | PUR-07 | Invoice mismatch retains claim; only permitted uncontested payment — Save claim22000; uncontested16000, disputed6000 = received price variance8*2=1600 + unreceived2*22=4400. |
| [ ] evidence: ____ | PUR-08 | Supplier advance, cash and credit allocate once — Invoice100000 - advance20000 - new cash50000=due30000; subsequent credit10000 leavesdue20000. |
| [ ] evidence: ____ | PUR-09 | Local duplicate invoice guarded; cross-branch uniqueness not invented — B1 local duplicate protected transactionally: one invoice10000 retains original+normalized reference; duplicate does not duplicate payable/payment/receipt. |
| [ ] evidence: ____ | PUR-10 | Offline branch cannot spend another PO allowance — Wrong B2 allocation rejects scope. B1 request2 exceeds own remaining1 and cannot consume unallocated shared quantity/spend. |
| [ ] evidence: ____ | PUR-11 | Supplier return checks availability and separates book/claim value — Dispatch removes current carrying value25000, not30000 original receipt claim; physical0/value0 exactly, never zero quantity/value-5000. |
| [ ] evidence: ____ | PUR-12 | Credit alone moves no goods; replacement is one new receipt — Credit-only primary: supplier claim10000->8000; physical5/value10000 unchanged by financial credit command. Any eligible inventory cost correction is a separate explicit source-linked command, not hidden quantity effect. |
| [ ] evidence: ____ | PUR-13 | Moving average, original-cost returns and final-unit residuals — After receipt quantity20/value50000/current average25.00; sale1 removes2500, leaves19/value47500. Old historical18.00 cost remains unchanged. |
| [ ] evidence: ____ | PUR-14 | Landed cost allocates only eligible goods, payable once — Goods A receives1500 andB1500; each value11500; service remains10000 with0 freight allocated. |
| [ ] evidence: ____ | PUR-15 | Late cost split adjusts remaining value and consumed variance — Allocate30*(6/10)=18.00 remaining inventory and30*(4/10)=12.00 consumed-cost variance. Remainingqty6/value13800/avg23; original sale cost8000 stays, adjusted consumed report9200 via linked1200. |
| [ ] evidence: ____ | PUR-16 | Receipt/settlement crashes and restore preserve unresolved disputes — Each transaction yields all original effects/result/audit/outbox or no new target effects; completed earlier stages are not replayed as a whole purchase. |
| [ ] evidence: ____ | X-RESTAURANT-REHEARSAL | Full restaurant/cafe shift: table through incident recovery and counted custody — Initial ingredient140.00 = remaining98.00 + sold cost28.00 + original-remake waste14.00. Ending bread7/meat1050g. CancelledP2 restored its original1/150; no other restock or repeated issue. |
| [ ] evidence: ____ | X-CLOTHING-REHEARSAL | Full clothing shift: variant scan, discount, original-price exchange and close — Original pair paid180.00 alloc90 each, first cash200-20=180; return/exchange uses original90 despite current150, then actual additional40 only. |
| [ ] evidence: ____ | X-SUPERMARKET-REHEARSAL | Full supermarket shift: pack/scale/promo/return/partial receiving/count/last unit — Milk14/value28, cheese3.750/value150, snack5/value50 ->ending inventory228.00. Initial258 +actual receipt60 -net customer issue cost80 -count shortage10=228. |
| [ ] evidence: ____ | X-PROCUREMENT-REHEARSAL | Full procurement/admin local rehearsal with disputed goods and truthful reports — Final owned22/value242.00 including freight22; rejected custody0 after actual dispatch; PO accepted22+shortclosed2=24, no replacement allowance2 left. |
| [ ] evidence: ____ | X-SETUP-OPENINGS | Resumable setup/import keeps openings and training separate — Dry-run error changes no live stock/catalog; corrected resume recovers prior opening source, not another10 units. |
| [ ] evidence: ____ | X-COMMERCIAL-GRANTS | Discount/approval ceilings are simultaneous and version-bound — 60 on1000=6% fails amount50;40 on200=20% fails percentage10;40 on1000=4% passes both and total960.00. |
| [ ] evidence: ____ | X-ALERT-REPORT-SCOPE | Local alerts deduplicate but acknowledgements do not resolve obligations — One local low-stock occurrence, deduplicated delivery identity, stock2 not increased by ACK. Payment ACK leaves unknown100.00/reservation1 unresolved. |
| [ ] evidence: ____ | X-PROCUREMENT-PLANNING | Reorder proposal/PO edits and billable allocations do not invent stock — Proposal and expected5 receipts are not sellable stock or supplier payment; inventory/cash remain unchanged before actual commands. |
| [ ] evidence: ____ | X-SUPPLIER-ADVANCE-OVERPAY | Supplier advance/unapplied excess is not a second purchase or customer wallet — Actual source12000 preserved, invoice10000 paid, unapplied supplier amount2000 remains explicitly recoverable; no purchase/receipt invented to use20. |
| [ ] evidence: ____ | X-RECEIPT-CORRECTION | Posted receiving correction cannot rewind downstream sale/reservation — Full10 reversal/delete reject: sold4/history80.00 and reserved2 survive; no negative stock or erased receipt/payment/serial provenance. |
| [ ] evidence: ____ | X-EXACT-SCALARS | Exact scalar limits and deterministic residuals at real wire/storage boundaries — Opening minor9007199254740993 remains exact through actual protected/LAN cash command and production SQLite/read; opening revenue0. Never9007199254740992 due floating conversion; no fake echo service as substitute. |
| [ ] evidence: ____ | X-RECEIPT-PRINT | Sale commit, printed copy and local receipt recovery are independent — One sale22800/net20000/tax2800, cash+22800 ->122800; stock source identities unchanged despite paper failure. |
| [ ] evidence: ____ | X-BUSINESS-DAY | Operational day cut and fiscal instant are not rewritten by clock changes — Operational Feb1 gets1000, Feb2 gets2000 under declared cutoff, actual UTC instants separately01:59:59Z/02:00:00Z; cash total3000 regardless report grouping. |
| [ ] evidence: ____ | X-CAFE-MODIFIERS-HOLD | Cafe required choices, substitution, hold/fire and table/pickup identity — Missing/multiple required milk selection rejects without recipe/payment/stock effects. Held valid line consumes0 until actual fire; table move preserves original order/line/owner and emits no extra preparation. |
| [ ] evidence: ____ | X-NONSTOCK-SERVICE | Measured service charges and unperformed refund have no fictional stock — 0.75*80=60.00; original refunded0.25*80=20.00; netperformed40.00, drawer1040.00. |
| [ ] evidence: ____ | X-OFFLINE-SOAK | 24-hour genuine local commerce workload without WAN/standby lease — Net retail stock eachcycle+9: final12960/value259200.00. Retail net sold qty1440/cost28800.00. Initial ingredients20160.00 entirely consumed by1440 burgers, endingbread0/meat0; kitchen issue cost20160.00. |
| [ ] evidence: ____ | X-PAYMENT-CONCURRENCY | Concurrent collection cannot overallocate or erase a second physical payment — Prospective primary: only one permitted10000 coverage/physical collection, drawer110000, sale10000/stock issue1/value4000. Other intent cannot allocate same remaining payable again or charge automatically. |
| [ ] evidence: ____ | X-ORIGINAL-TENDER-REFUNDS | Repeated partial refunds respect original tender allocations while one remains unknown — After two accepted returns, remaining entitlementU3 quantity1/value5000/cash2000/external3000. U1 unknown external3000 does not make U1 reusable. |
| [ ] evidence: ____ | X-WEIGHTED-PARTIAL-RETURN | Weighted discounted partial return restores exact original quantity/value into quarantine — Original paid90/1.250=72.00 per kg allocation;0.375*72=27.00 refund, remaining0.875kg/value63.00; current price would37.50 but must not be used. |

## Required full business rehearsals
- [ ] Restaurant/cafe: X-RESTAURANT-REHEARSAL plus X-CAFE-MODIFIERS-HOLD. Verify table ownership, per-portion cancellation/remake, actual stock cost, split/merge/partial payments, later incident collection and separate counted custody.
- [ ] Clothing: X-CLOTHING-REHEARSAL. Verify selected variant, barcode, allocated discount, inspection, historical return/exchange and only actual tender difference.
- [ ] Supermarket: X-SUPERMARKET-REHEARSAL. Verify actual scan/scale/pack/expiry/promotion, last-unit race, partial receipt and movement-cut count.
- [ ] Purchasing/admin: X-PROCUREMENT-REHEARSAL. Verify local draft/import + authentic activation, actual accepted/held goods, disputed invoice, actual supplier payout/credit/freight and scoped fresh/stale reports.
- [ ] 24h N2: X-OFFLINE-SOAK actual elapsed workload and exact217000.00 ending drawer; no cloud lease expiry, duplicated operations or unbounded backlog.

## Platform matrix: cannot be replaced by one green platform
- [ ] Perform login → available-stock check → sale → same-branch partial return → exact drawer close for each ordered master/client pair below, using each production SQLite driver.

| Master \ client | Windows | macOS | Android | physical iPhone | physical iPad |
|---|---|---|---|---|---|
| Windows | [ ] | [ ] | [ ] | [ ] | [ ] |
| macOS | [ ] | [ ] | [ ] | [ ] | [ ] |
| Android | [ ] | [ ] | [ ] | [ ] | [ ] |
| physical iPhone | [ ] | [ ] | [ ] | [ ] | [ ] |
| physical iPad | [ ] | [ ] | [ ] | [ ] | [ ] |

- [ ] On each required master: one-device protected adapter, no standby; mobile manual lock/background/force-stop/reopen truthfulness; desktop UI/logout does not stop backend.
- [ ] Unknown payment/refund, revocation and original-actor recovery on each critical platform; save actual negative results and blocked hardware.
- [ ] Physical printer/KDS Arabic/English copies, paper out/lost ACK; do not claim exactly-once paper.
- [ ] Physical scanner leading zeros/weighted checksum and focus; scale tare/zero/stability/units/disconnect; assigned cash drawer jam/retry has no fictional cash.
- [ ] Real terminal/fiscal sandbox/signing credentials only after explicit authorization; currently HELD/BLOCKED, never automated live charge.

## Close-out and evidence
- [ ] Reconcile each case numeric_expected against a fresh durable database read AND UI/report; stock/cost/cash/refund due/custody/actors/source operation/outbox must agree.
- [ ] Original receipts/counts/price/tax/discount/cost/actors remain unchanged; later corrections linked.
- [ ] Save each platform/profile/variant result independently (NOT RUN/PASS/FAIL/BLOCKED/INVALIDATED); no retry-until-green or overwritten failure.
- [ ] Keep central-only parts and mixed central remainders HELD_NOT_RUN until owner hands-on approval; local subset never becomes full production readiness.
- [ ] Give owner exact tested revisions, setup/accounts/synthetic-data manifests and remaining hardware/policy/central gaps.
