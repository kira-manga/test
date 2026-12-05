# Food handoff owner-facing qualification checklist (design only)

**Every box is NOT_RUN.** Execute only after lead freeze, using the normal installed app and exact synthetic fixtures; not demo/in-memory or direct storage mutations. See `cases.json` for all integration/fault cases and mandatory invariants. Record each platform/network/language/input variant separately.

All amounts below are exact EGP minor units unless described otherwise. UI amounts must be equivalent EGP decimal values. Do not mark a box from a screenshot or a command status alone; verify authorized independent owner/history/cash/stock reads.

## [ ] FHD-001 — Restaurant waiter -> recipient discovery -> original acceptance -> split-tender collection

Fixture: `{"base": "FHD-R", "start": "R-EMPTY"}`. Profile: `E2E`.

1. R-WAIT creates R-O3 in the normal table flow: two plain bowls and one extra-chicken bowl, required grilled choice and table/seat notes.
2. Send R-P1/R-P3 then R-P2; R-KDS starts/readies each; R-WAIT records service.
3. Open handoff picker with current order revision. Select R-CASH-B and submit one original Offer operation.
4. Before recipient acceptance, inspect owner display and try R-CASH-B ordinary order edit/payment. R-WAIT remains responsible.
5. As R-CASH-B open incoming offers, inspect authorized responsibility, accept the exact original offer once with its current expected revision.
6. R-CASH-B collects cash received 20000 minor, change 4872, plus synthetic external tender 25000; finalize paid receipt. Reopen owner/receipt/drawer/kitchen read views.

Required observations:
- [ ] `FHD-001-A01` Before payment payable is exactly 40128 minor: item net 32000, item tax 4480, service net 3200, service tax 448. No takeaway/delivery fee or duplicated inclusive tax.
- [ ] `FHD-001-A02` First kitchen send consumes rice300g/chicken300g/oil20ml; balances5700/5700/980, cost8600. Second consumes150g/120g/10ml; balances5550/5580/970, total cost12300. Three original portion identities only.
- [ ] `FHD-001-A03` Offer is pending for R-CASH-B; owner remains R-WAIT and creator remains R-WAIT. Pre-accept ordinary edit/payment by recipient is rejected with no additional effects.
- [ ] `FHD-001-A04` Incoming summary matches original offer/order/from/recipient IDs, DINE_IN/RESTAURANT, portion count3, authoritative storage revision and original timestamp. Exactly one acceptance moves owner to R-CASH-B.
- [ ] `FHD-001-A05` After acceptance old owner cannot ordinarily read/edit/collect the active order via UI/direct ID/cache; authorized historical actor evidence remains. Recipient can perform current-owner work.
- [ ] `FHD-001-A06` Cash coverage15128 + external25000 =40128; receipt records received20000/change4872. R-DRAW-B=85128, R-DRAW-A=100000; outstanding0. Receipt collector is R-CASH-B, creator R-WAIT; prior kitchen actors remain R-KDS/R-WAIT.
- [ ] `FHD-001-A07` Payment and all handoff reads/commands create no new ingredient issue, stock reservation, preparation duplicate or second paid sale. Inventory stays5550/5580/970 and cost12300.

Trace: OWN-03, OWN-04, OWN-07, KIT-01, KIT-02, KIT-12, PAY-01, PAY-03, TAX-04, TAX-06, CASH-06, UX-05; gates Q-UX-07, Q-UX-01, Q-UX-02, Q-UX-03, Q-DB-03, Q-SEC-02.

## [ ] FHD-002 — Already fully paid cafe order, still unsent: transfer responsibility without recollection or reservation loss

Fixture: `{"base": "FHD-C", "start": "C-PAID-UNSENT"}`. Profile: `E2E`.

1. Inspect the cash receipt/paid-unsent state and reservations independently. Open ordinary handoff journey and select C-CASH-B.
2. Offer, review incoming/responsibility, and accept original offer. If v2 discovery returns NOT_PRECOLLECTION, use the required original local handoff/recovery path; absence of any usable path is an unmet local obligation, not a passed limitation case.
3. Wait 24h synthetic business time with WAN absent, restart/re-authenticate, then C-CASH-B sends both paid portions once and records pickup only after readiness.
4. Retry original acceptance and kitchen-send IDs after lost-response simulation.

Required observations:
- [ ] `FHD-002-A01` Acceptance transfers owner C-CASH-A -> C-CASH-B exactly once while creator remains C-WAIT and all12540 prior cash remains attributed to C-CASH-A/C-DRAW-A.
- [ ] `FHD-002-A02` Before send: on-hand1800g coffee/18000ml milk/100cups, reserved45/360/2, available1755/17640/98, inventory value160000. Transfer/restart/time delay cannot expire paid reservations or issue ingredients.
- [ ] `FHD-002-A03` No new collection, refund or sale is created by transfer; C-DRAW-A62540 and C-DRAW-B40000 remain exact, paid12540/outstanding0. Prior receipt immutable.
- [ ] `FHD-002-A04` Send converts reservations once: on-hand1755/17640/98, reserved0, available unchanged, cost3650, inventory value156350. No second issue on payment recovery or handoff retry.
- [ ] `FHD-002-A05` Normal UI exposes actual paid/pending-preparation/owner state and recovery. NOT_PRECOLLECTION may validate one response shape only; it cannot satisfy this business case.

Trace: OWN-04, OWN-06, KIT-15, KIT-02, REL-04, REL-08, CASH-06, UX-06; gates Q-UX-07, Q-RES-02, Q-RES-03, Q-DB-02.

## [ ] FHD-003 — Restaurant settled partial payment can hand off; later collector receives only the remainder

Fixture: `{"base": "FHD-R", "start": "R-PARTPAID"}`. Profile: `E2E`.

1. R-CASH-A opens recipient discovery and offers original R-O3 to R-CASH-B.
2. R-CASH-B reviews limited responsibility and accepts through original handoff, using supervised resolution first only if required to clear an actual collection lock. Do not relabel the old payment.
3. R-CASH-B collects remaining25128 as cash received12000/change2000 (net10000) plus external15128. Finalize and read independent ledgers/receipts.

Required observations:
- [ ] `FHD-003-A01` Before transfer: paid15000, remaining25128; R-DRAW-A115000, R-DRAW-B70000; creatorR-WAIT, ownerR-CASH-A.
- [ ] `FHD-003-A02` After acceptance: ownerR-CASH-B; original15000 payment ID, actorR-CASH-A, session/drawer and timestamp unchanged. No actual cash moves at acceptance.
- [ ] `FHD-003-A03` Final paid40128; cash25000 (old15000+new10000), external15128; outstanding0. R-DRAW-A115000; R-DRAW-B80000; combined cash195000 = openings170000+cash25000.
- [ ] `FHD-003-A04` All3 fulfilled portions and original issues survive; stock5550/5580/970, total issued cost12300. No new sale/issue for the old15000.
- [ ] `FHD-003-A05` A blanket rejection because any payment exists does not meet this case. A genuinely in-progress payment needs controlled resolution, not erasure of settled history.

Trace: OWN-04, OWN-05, OWN-06, PAY-02, PAY-03, PAY-06, CASH-06, TAX-09; gates Q-UX-07, Q-DB-03, Q-RES-02.

## [ ] FHD-004 — Cafe prepaid delivery: recipient responsibility differs from courier assignment

Fixture: `{"base": "FHD-C", "start": "C-DELIVERY"}`. Profile: `E2E`.

1. Offer C-CASH-A -> C-CASH-B. Open incoming and responsibility as recipient, as courier, and as an unrelated employee.
2. Before acceptance attempt ordinary order access, recipient-directory query and payment mutation with courier credentials.
3. Accept as C-CASH-B; record delivery through the permitted assignment flow, keeping original external payment and collector facts.

Required observations:
- [ ] `FHD-004-A01` Order snapshot net13000/tax1820/payable14820: original item12540 plus explicit delivery2280. External collection14820 by C-CASH-A, cash delta0.
- [ ] `FHD-004-A02` C-CASH-B incoming item identifies C-O delivery alias, original offer/from/recipient, DELIVERY/CAFE,2 portions and revision/time. No ordinary owner rights are conferred until acceptance.
- [ ] `FHD-004-A03` Courier sees necessary assignment/contact/task details only; no unrelated order, other customer, hidden cost/margin, cashier session or unrestricted payment/receipt record. All unauthorized read/mutation attempts have FHD-G01 zero unauthorized business effect.
- [ ] `FHD-004-A04` Acceptance changes owner only. Delivery, customer payment and remittance are independent: no new collection/remittance is invented merely by accepting or marking delivered.
- [ ] `FHD-004-A05` Stock remains1755g coffee/17640ml milk/98cups; issue cost3650. Prior external attestation/collector and preparation actors immutable.

Trace: OWN-03, OWN-04, OWN-07, PAY-08, PAY-09, TAX-06; gates Q-SEC-04, Q-SEC-06, Q-UX-07.

## [ ] FHD-005 — Normal Offer -> Cancel UI cancels the offer, not the food order

Fixture: `{"base": "FHD-R", "start": "R-PARTIAL-SEND"}`. Profile: `E2E`.

1. Offer to R-CASH-B, observe incoming summary, then R-WAIT cancels that exact pending offer with a durable cancellation ID and current expected revision.
2. Recipient refreshes incoming and attempts stale Accept by direct original ID.
3. Return to table/kitchen/order screens. Reoffer intentionally with a new Offer ID only after cancellation is conclusive.

Required observations:
- [ ] `FHD-005-A01` Cancelled offer remains in audited history with original from/to/time and cancellation actor; owner never left R-WAIT.
- [ ] `FHD-005-A02` Stale acceptance cannot revive cancelled offer or transfer owner; no new payment, reservation, ingredient reversal, waste or kitchen cancellation.
- [ ] `FHD-005-A03` The3-portion order remains payable40128, stock5700/5700/980 and issued cost8600; two sent portions remain pending preparation and one unsent.
- [ ] `FHD-005-A04` Cancelled offer absent from pending incoming. Explicit reoffer is a new business offer, not a retry of cancellation; old IDs cannot accept the new offer.
- [ ] `FHD-005-A05` UI distinguishes cancelling a handoff from cancelling food or abandoning unknown outcomes; Back alone is not an implicit cancellation.

Trace: OWN-04, OWN-05, KIT-02, KIT-03, UX-06; gates Q-NAV-04, Q-NAV-07, Q-UX-04, Q-RES-02.

## [ ] FHD-006 — Account switch and device move cannot leak incoming offers or adopt unresolved commands

Fixture: `{"base": "FHD-R", "start": "R-OPEN-3"}`. Profile: `E2E`.

1. As R-CASH-B submit Accept and drop response; lock/logout without pretending the command was cancelled.
2. Login R-OTHER on the same device and navigate Back, recent routes, incoming, direct known order/offer IDs and operation-result lookup.
3. Move R-CASH-B to another admitted device using the explicit session-move flow; resolve original acceptance using its original operation ID, with scoped supervisor recovery if needed.

Required observations:
- [ ] `FHD-006-A01` R-OTHER sees none of R-CASH-B private incoming, responsibility, command payload, cached order, tokens or protected screen frames, and cannot accept or recover as the old actor.
- [ ] `FHD-006-A02` Accepted before loss -> original committed ownerB/result recovered; not committed -> same original command may safely complete once. Neither route creates a second handoff identity or changes actor.
- [ ] `FHD-006-A03` Old moved session is denied on further reads/commands. Cash custody and all money/stock values remain as initial R-OPEN-3 (40128 unpaid, no ingredient issue).
- [ ] `FHD-006-A04` Local master continues serving other authorized sessions when its cashier UI logs out; no central login/lease needed for recovery.

Trace: OWN-02, OWN-03, OWN-04, CASH-06, REL-03, REL-04, UX-06, UX-07; gates Q-SEC-04, Q-NAV-06, Q-NAV-07, Q-DI-02, Q-RES-02.

## [ ] FHD-007 — Arabic/English recipient and incoming review are operable without duplicate confirmation

Fixture: `{"base": "FHD-D", "start": "D43"}`. Profile: `E2E`.

1. Open recipient picker; navigate multiple pages using keyboard-only and touch; change runtime language LTR->RTL while a selection is pending.
2. Offer to D-CAND-021. Recipient opens incoming, reads summary and confirmation using assistive technology.
3. Press Accept via key repeat, simultaneous touch/key and repeated Back/close; complete exactly one confirmed action. Exercise back/swipe cancellation before submission separately.

Required observations:
- [ ] `FHD-007-A01` All43 exact candidates remain reachable; selected employee ID remains D-CAND-021 regardless of displayed language or page index. Labels are intelligible and match IDs/revisions.
- [ ] `FHD-007-A02` At most20 recipients/page and8 incoming/page; continuation-driven navigation does not stop on an empty intermediate page. Amounts/order IDs and count1 never swap meaning under RTL.
- [ ] `FHD-007-A03` Before confirmation/back cancellation, no Offer/Accept/Cancel was silently dispatched; after confirmation at most one original acceptance and one owner.
- [ ] `FHD-007-A04` Touch/keyboard shortcuts obey identical permission/version/confirmation rules. No protected prior screen is revealed during cancelled gestures or account changes.
- [ ] `FHD-007-A05` Error/unavailable/recovery messages have explicit accessible state and next action, not color-only cues or raw stack traces. Translation/assistive/device variants remain unverified if not executed.

Trace: OWN-04, OWN-03, UX-05, UX-06; gates Q-UX-01, Q-UX-02, Q-UX-03, Q-UX-05, Q-NAV-03, Q-NAV-04, Q-NAV-05, Q-NAV-10.

## [ ] FHD-008 — Lost Offer/Accept/Cancel response exposes original-result recovery, not new intent

Fixture: `{"base": "FHD-R", "start": "R-OPEN-3"}`. Profile: `E2E`.

1. For Offer, Accept and Cancel separately drop the committed response, then navigate Back/resize/background/reopen.
2. Use normal recovery UI and same original ID; repeat recovery once after process restart.
3. After conclusive recovery inspect incoming, owner/history and drawer/stock views.

Required observations:
- [ ] `FHD-008-A01` Unknown state is explicitly shown; original actor, target and operation ID survive. UI never creates a replacement offer or retries under a fresh ID automatically.
- [ ] `FHD-008-A02` Offer variant: exactly one pending offer, ownerR-WAIT; Accept variant: exactly one ownership transition toB and original accepted offer; Cancel variant: one cancelled offer, ownerR-WAIT.
- [ ] `FHD-008-A03` R-O3 unpaid40128; stock6000/6000/1000, issue0; drawers100000/70000. No payment/order/kitchen side effects in any variant.
- [ ] `FHD-008-A04` Recovery respects current authorization and permitted supervisory route; new user cannot adopt the prior command.

Trace: OWN-02, OWN-04, REL-04, UX-06, UX-07; gates Q-RES-02, Q-NAV-07, Q-DB-03.

## [ ] FHD-009 — Unknown cafe payment blocks ordinary transfer and can be resolved locally with bounded supervision

Fixture: `{"base": "FHD-C", "start": "C-PAYMENT-UNKNOWN"}`. Profile: `E2E`.

1. Attempt ordinary Accept/reassignment while collection unresolved; offering may be rejected or remain pending, but must not bypass the collection lock.
2. Use C-MANAGER own authenticated scoped recovery approval bound to original payment/order/revision/amount/reason. Query original operation first; complete only that original recorded outcome if needed.
3. Once conclusive12540 external settlement is resolved, offer/accept C-CASH-A -> C-CASH-B through original workflow; inspect journals and reservations.

Required observations:
- [ ] `FHD-009-A01` Ordinary acceptance cannot transfer while payment is unresolved; no lock/reservation release, receipt relabel, fabricated reversal or second charge. Manager title alone does not bypass supervision.
- [ ] `FHD-009-A02` Recovery yields exactly one original external collection12540, original actorC-CASH-A and approval actorC-MANAGER distinguished; no actual cash movement.
- [ ] `FHD-009-A03` After resolution and transfer: ownerC-CASH-B, creatorC-WAIT; C-DRAW-A50000/C-DRAW-B40000; paid12540/remaining0; on-hand1800/18000/100 and reserved45/360/2 until send.
- [ ] `FHD-009-A04` No central/provider verification prerequisite. The user is never instructed to pay again because a POS response timed out. A separately authorized supervised transfer of unresolved recovery responsibility may be a valid alternative, but it must preserve original financial actor/obligation and cannot masquerade as ordinary transfer.

Trace: OWN-05, OWN-06, PAY-04, STK-08, CASH-08, UX-06, UX-07; gates Q-SEC-05, Q-RES-01, Q-RES-02, Q-DB-03.

## [ ] FHD-010 — Audited absent-owner reassignment is distinct from ordinary recipient acceptance

Fixture: `{"base": "FHD-R", "start": "R-PARTPAID"}`. Profile: `E2E`.

1. As R-AUDITOR or unrelated cashier try to reassign known order ID; try self-asserted manager actor in request.
2. As R-MANAGER perform explicit audited reassignment to enabled R-CASH-B, with current order revision and reason; do not pretend recipient accepted an offer.
3. Read history, original receipt, active owner views and drawer totals.

Required observations:
- [ ] `FHD-010-A01` Unauthorized attempts rejected with zero ownership/offer/payment/stock/document effects and no leaked order detail. Directory/branch-report visibility grants no mutation power.
- [ ] `FHD-010-A02` Authorized path records manager actor, originalownerA/newownerB, reason and version; exactly one reassignment. It does not invent a B acceptance or consume a nonexistent offer.
- [ ] `FHD-010-A03` CreatorR-WAIT and prior collectorR-CASH-A retained; R-DRAW-A115000/R-DRAW-B70000, paid15000/remaining25128, stock5550/5580/970, cost12300.
- [ ] `FHD-010-A04` If a real payment is still unresolved, an ordinary reassignment grant is insufficient; follow FHD-009 supervised recovery.

Trace: OWN-06, OWN-03, CASH-06, CFG-03, CFG-04; gates Q-SEC-05, Q-SEC-06, Q-UX-07.

## [ ] FHD-011 — Shift close does not silently transfer cash or unpaid responsibility

Fixture: `{"base": "FHD-R", "start": "R-PARTPAID"}`. Profile: `E2E`.

1. Begin counted close for A; expose remaining25128 on owned order rather than copying it to B.
2. A explicitly offersB; beforeB acceptance inspect responsibility. B accepts. A closes with actual count115000, zero variance, then an explicitly recorded/acknowledged115000 custody transfer to R-SAFE(initial0); retain0 in closed physical drawerA. This money movement is a close action, never a handoff effect.
3. B collects remaining25128 cash with exact amount and no change; close B at95128 if no other movements.

Required observations:
- [ ] `FHD-011-A01` Until acceptance ownerA; no automatic sale/payment/handoff because close began. Unknown payment would block uncontrolled close, not disappear.
- [ ] `FHD-011-A02` After accepted handoff earlier15000 remains attributed to closedA cash session. A immutable closing count115000 and variance0; after explicit closing safe transfer physicalA drawer0/safe115000. B opening70000 plus actual remaining25128 ->95128.
- [ ] `FHD-011-A03` Actual collection40128 across two sessions plus opening170000 -> total branch custody210128, comprising safe115000 and B drawer95128 after explicit close transfer. CreatorR-WAIT, both collection actors and handoff history preserved; safe receipt is not a second collection.
- [ ] `FHD-011-A04` No extra stock issues, sale copies, fictional cash transfer, paid flag before actual coverage or automatic employee debt. Original quantities/cost12300 unchanged.

Trace: CASH-08, CASH-09, CASH-06, OWN-04, OWN-06, PAY-06, TAX-09; gates Q-UX-07, Q-RES-01.

## [ ] FHD-012 — New owner cancels food by original portion facts; handoff itself never reverses ingredients

Fixture: `{"base": "FHD-R", "start": "R-CANCEL-MIX"}`. Profile: `E2E`.

1. Capture ingredient/issue/cost snapshot immediately after handoff.
2. B requests cancellation P2; R-KDS confirms before-start cancellation.
3. B requests cancellation P1 after start; manager approves charge waiver and records waste; keep P3. Requery original recipes/tasks and bill.

Required observations:
- [ ] `FHD-012-A01` At handoff: stock5550/5580/970, cost12300; no movement is attributable merely to owner change.
- [ ] `FHD-012-A02` Before-start P2 reverses exactly original150g rice/120g chicken/10ml oil and3700 cost: stock5700/5700/980.
- [ ] `FHD-012-A03` Started P1 causes no extra issue/restock; stock remains5700/5700/980. Waste3700 + P3 work-in-progress4900 = retained issued8600; original12300 - reversal3700 =8600.
- [ ] `FHD-012-A04` Charge waiver for P1 plus cancellation P2 removes25080 gross; remaining P3 net13200/tax1848/payable15048. Cash0; no refund fabricated.
- [ ] `FHD-012-A05` Creator/initial send/start/confirmation/manager actors remain original. New owner cancellation cannot relabel earlier kitchen acts or substitute a current recipe for the pinned original.

Trace: OWN-04, KIT-03, KIT-04, KIT-05, KIT-09, KIT-13, TAX-09; gates Q-UX-07, Q-DB-03.

## [ ] FHD-051 — Physical mobile/desktop lifecycle retains pending handoff and reports actual master availability

Fixture: `{"base": ["FHD-R", "FHD-C"], "start": ["R-OPEN-3 plus pending W->B", "C-PAID-UNSENT plus pending A->B"]}`. Profile: `PHYSICAL`.

1. During picker/incoming/unknownAccept apply app background/manual lock/rotation/resize/OS termination or desktop UI logout/close as appropriate. Deny local-network permission in an independent mobile run.
2. Use second client to observe actual availability, never elect another writer on timeout. Reopen authorized same master and authenticate original actors.
3. Recover original decision and continue paid-unsent preparation once. Perform iPhone/iPad RTL/LTR slow/cancelled swipe and tablet keyboard/multitasking variants.

Required observations:
- [ ] `FHD-051-A01` Platform does not promise uninterrupted iOS background/terminated serving; actual unavailability is shown, drafts/unknowns remain safe and no cache/central independent finalization occurs.
- [ ] `FHD-051-A02` Reopening checks persisted active role and recovers original pending/accepted/cancelled identities; no duplicateowner or foreign private-screen flash.
- [ ] `FHD-051-A03` Cafe prior12540/C-DRAW-A62540/B40000 and reservations45/360/2 survive; send afterward issues3650 exactly once. Restaurant unpaid40128/zeroissue remains.
- [ ] `FHD-051-A04` Desktop cashier logout/UI-close does not stop required master backend; service behavior actually measured. Network permission denial produces actionable unavailable state, no trust bypass.
- [ ] `FHD-051-A05` Unexecuted hardware/OS/gesture/peripheral variants remain NOT_PASS. Simulator/JVM/source evidence cannot satisfy physical iPhone/iPad.

Trace: REL-07, REL-03, REL-04, OWN-02, OWN-04, UX-05, UX-06, UX-07; gates Q-NAV-04, Q-NAV-06, Q-NAV-07, Q-NAV-10, Q-DB-04, Q-SEC-02, Q-DI-02.

