# Frozen-input candidate cases — opening-inventory-v1

All cases are **NOT RUN**. `DB`, `LOCAL`, `APP`, `PHYS`, `OFF`, `RETRY`, `RACE`, `FAIL` and `POLICY` refer to the finite requirements in README. Inputs use fixtures.json, including its exact IDs, role grants, EGP arithmetic policy and per-case operation-ID scheme. Every case inherits README's six observable invariants. Read through production persistence/services and independent authorized ledgers; use installed application flows wherever APP is listed. Evidence must label complete local workflows separately from slices.

## OI-001 — Catalog preview, valid variant selection and import identity

**Scope/source:** Local setup/catalog slice; A UX-01, CAT-01, STK-05; C §6 and §7 step 4; B §§2.1–2.3/4.1/4.3; Q Q-UX-01/02/06, Q-RES-02.

**Requirements:** DB + LOCAL + APP; OFF; variants `PREVIEW`, `COMMIT-RESUME`, `ARABIC`. Fixture: F-CATALOG-EMPTY with a fresh allocated QAOPEN-A catalog namespace; SETUP_A, admitted client. Input: `catalogLogicalInput`, selected shirt combinations only, explicit import field mapping; save the batch manifest/per-row source IDs before commit.

**Actions/oracle:** Dry-run the six rows: preview six stocked variants and exactly two shirt variants; preserve barcode `000012340001` as a string. No stock/value/cash/debt/sale or catalog publication occurs during preview. Confirm the authorized local import/staging action, record its result IDs/checkpoint, terminate/reopen and reauthenticate, then resume/retry the same batch. The same six SKU/row identities and two selected shirt combinations remain; neither M/BLUE nor L/BLACK appears. Name/Arabic text/unit/price/flags equal the fixture; quantities and every financial ledger remain zero. Persisted manifest/source IDs and completed setup item remain identical. Arabic/English switch preserves values, selected combinations and mappings.

**Blockers:** B01 for template binding; H-CENTRAL-01 for genuine company publication if no allocated local namespace path exists. Correct pending company publication is a partial local result, not complete published-catalog acceptance. OI-002/004 remain specified using already approved catalog.

## OI-002 — Genuine counted stock and carrying value by pool

**Scope/source:** Complete ordinary local opening-inventory operation; A UX-02, STK-04/05, CAT-02/04/05; C §7 step 5; O §11; B §§2.1/4.5; Q Q-DB-03/04, Q-UX-06.

**Requirements:** DB + LOCAL + APP; OFF; variants `FULL`, `CLOTHING`, `SUPERMARKET`, `RESTAURANT`, `CAFE`. Fixtures: F-EMPTY → F-OPEN for FULL, F-ACTIVITIES for independent activity variants. SETUP_A acts only in RETAIL_A; SETUP_FOOD_A acts only in FOOD_A. Record exact counted rows and valuation through the role-aware opening workflow, confirm and read from a new connection.

**Oracle:** FULL produces the seven exact `expectedPools`: shirt M SHOP 10/value 200/average 20; shirt M STORE 5/value 150/average 30; shirt L SHOP 4/value 100; cheese 2.500 kg/value 200; bottles 24/value 30; two unique serialized kettles/value 200; milk owned 10/value 100 and available 4. Total carrying value is **EGP 980**; warehouse costs remain separate and lot picking does not invent FIFO valuation. Clothing/supermarket/restaurant/cafe independent opening totals are respectively **450/530/200/270**, with their exact quantities in the fixture. Every accepted opening row has one stable source/effect lineage and an immutable actor/value snapshot.

**Absences:** Sales, revenue, customer collections, issued cost, cash movements, new supplier invoices, goods receipts and purchases are zero. Opening ingredients do not create preparation or consumption; catalog selling price is not acquisition cost.

**Blockers:** None for ordinary positive valued, already-provisioned local input. B03 concerns zero/missing-value/alternate entry representations only; B08 concerns physical scale/peripheral qualification, not the exact manual input.

## OI-003 — Separate opening supplier debt and counted drawer float

**Scope/source:** Complete local opening debt/custody boundary, not full procurement; A UX-01/02, CASH-01/02/06, TAX-09; C §7 step 5; O §§4.1/4.2; B §§2.3/4.1/5.2; P §1; Q Q-UX-06, Q-RES-02.

**Requirements:** DB + LOCAL + APP; OFF + RETRY; variants `FIRST-CUSTODY`, `RETRY`, `LOGOUT-RECOUNT`. Fixture: F-EMPTY plus already posted F-OPEN. SETUP_A records F-SUPPLIER source/reference/debt **750**. CASHIER_A records F-FLOAT five EGP 200 notes, source and custody **1,000**, and opens the first permitted drawer A session. Retry both original operations after a lost reply.

**Oracle:** F-FULL: inventory **980**, explicit opening supplier debt **750**, drawer A actual custody/session opening/expected pre-trade closing **1,000**. Debt source `QA-OPEN-LEDGER-2026/0001` and float source are unique and distinguishable from purchases/tenders. The first session has one cashier and immutable opening count; no retry creates another session. Lock/logout/relogin resumes the same custody. A later legitimate counted reuse of the same retained float may create a new count/session after closure, but actual source money is still 1,000.

**Absences:** Sales/revenue/customer receipts/card receipts/additional pay-ins/new purchase receipts/new invoices/actual supplier payments remain zero. Inventory, debt and float cannot be added into one sales/collection total. Recounting float is not a new receipt of 1,000.

**Blockers:** B05 for whether setup stages or immediately opens custody; assertions apply after initial custody/session confirmation. B04 does not change the explicit positive debt fixture; arbitrary migrated advances/credits remain undecided.

## OI-004 — Opening → real receiving/value → actual sales/settlement/close

**Scope/source:** **Complete local business E2E workflow**, with central/fiscal portions separately held; A UX-02, PUR-01/13, CASH-01, TAX-09, REL-01; C §7 steps 5–8; O §§4.1–4.3/11; B §4.5 and §§5.2–5.4; P §§1/3/7/9; Q L2/L3-local/L4, Q-UX-06, Q-RES-02.

**Requirements:** DB + LOCAL + APP; OFF; variants `ONE-DEVICE`, `PEER`, `INVOICE-RETRY`. Fixture: F-WAC, initially unposted; SETUP_A posts counted **12 at cost 20**, F-SUPPLIER, then CASHIER_A accepts F-FLOAT. All sale prices are illustrative tax-zero EGP 100, with no discount/charges. Use real installed setup, receiving, invoice, cashier, supplier payment and close screens.

**Actions and exact oracle:**

| Action | Required state after durable commit |
| --- | --- |
| Counted opening and float/debt | Stock 12/value 240/average 20; debt 750; cash 1,000; purchases/sales/revenue/collections/issued cost zero |
| CASHIER_A sells 2, physically receives cash 200, no change | Stock 10/value 200; first immutable sale cost 40; sales/collections 200; cash 1,200 |
| RECEIVING_A confirms actual arrival/accepted release of 10 at 30 | Stock 20/value 500/average 25, one genuine receipt; cash/collections unchanged; unbilled receipt value 300 identifiable |
| Record actual supplier invoice QA-SUP-INV-001 for 300; retry it | Same stock 20/value 500, one invoice; explicit opening-plus-invoiced obligation 1,050; first sale cost still 40; no payment |
| CASHIER_A sells 4 and physically receives cash 400 | Stock 16/value 400/average 25; second immutable sale cost 100; total sales/collections 600; total issued cost 140; cash 1,600 |
| Obtain required local approval; CASHIER_A actually pays that invoice cash 300 from drawer A | Stock/value/sales/collections/issue snapshots unchanged; physical cash 1,300; remaining identified supplier obligation 750; one settlement/allocation |
| Count/submit close at 1,300; actually transfer 1,300 to safe and acknowledge same transfer ID | Expected and actual closing 1,300, variance 0; retained 0; drawer after transfer 0, safe receives 1,300; original close immutable |

Check `240 + 300 = 400 + 40 + 100`, `1,000 + 600 - 300 = 1,300`, `750 + 300 - 300 = 750`. Authorized quantity/valuation, cash, sales/collections and supplier reports reconcile separately. Invoice retry cannot increase quantity/value or pay twice; safe receipt is not revenue. Before the genuine arrival, purchases/invoices are absent despite real positive opening inventory. No part requires central/standby acknowledgement. Receipts/outboxes describe truthful local commit/pending delivery.

**Blockers:** None for provisioned local positive workflows. H-CENTRAL-01/02 and B06/B08 block real onboarding/central ingestion/fiscal/hardware launch claims only. Unbilled accruals, if reported, must be labelled separately; they cannot fabricate another invoice/opening debt.

## OI-005 — Exact measured opening and future pack conversion

**Scope/source:** Local opening/conversion and first-sale slice; A UX-02, STK-05, CAT-02/03; C §6; O §11; B §§2.1/4.3/4.5; P §§4/7; Q Q-UX-02/03, Q-RES-02.

**Requirements:** DB + LOCAL + APP; OFF; variants `MEASURED-AR-EN`, `PACK-REVISION`, `SCANNER`. Fixture: post only cheese/bottle rows from F-OPEN plus F-FLOAT. Permit manual measured entry explicitly; no inferred scale driver or kg/litre conversion.

**Actions/oracle:** CHEESE starts 2.500 kg/value 200. CASHIER_A enters/scans barcode `000012340003` and sells **0.375 kg at 120/kg**; payable/actual cash collection **45**, immutable issue cost **30**, remaining **2.125 kg/value 170**, drawer **1,045**. Preserve decimal meaning when switching Arabic/English or using touch/keyboard entry. SCANNER runs that same measured sale with one SKU scan and duplicate key/touch confirmation of its same operation; one 45 collection/30 issue only. PACK-REVISION independently starts with both opening rows unchanged: BOTTLE two revision-1 cartons is **24 units/value 30**, not 2 units or 24 cartons. Through the authorized future company/catalog definition workflow, change only future conversion to revision 2 = 10 units/carton. Original opening remains 24/value 30 and retains revision 1. Actually receive one revision-2 carton at base-unit cost 1.25: current bottle pool **34/value 42.50**, average **1.25**, one real receipt, no invoice/payment unless explicitly entered.

**Absences:** No silent quantity rounding, leading-zero loss, old opening reinterpretation, extra sale/issue, automatic supplier invoice/payment or fictional opening purchase. Scanner repeat on a submit control cannot create another operation.

**Blockers:** H-CENTRAL-01 for actual central authoring of the future pack revision. Its positive local application can be exercised using an already-approved synthetic revision through production activation, separately labelled. B08 for actual scanner/scale adapters; manual exact input remains required.

## OI-006 — Opening unavailable owned lots and valid serials

**Scope/source:** Local opening/availability slice; A UX-02, STK-01/04, CAT-04/05; C §6; B §4.5; Q Q-RES-01, Q-SEC-07.

**Requirements:** DB + LOCAL + APP; OFF; variants `MILK-EXHAUSTION`, `FORCED-LOT`, `SERIAL-RETRY`. Fixture: F-OPEN milk and kettle rows plus F-FLOAT. MILK owned 10/value 100, available 4; kettle two distinct whole-unit serials/value 200.

**Actions/oracle:** Sell four released milk units at 25: one sale/collection **100**, cost **40**, remaining owned milk **6/value 60**, available **0**, drawer **1,100**. Attempt one more unit and separately force each expired/blocked/quarantined lot ID through the actual request path, including a manager bypass flag. Reject before collection; milk remains 6/value 60, unavailable positions remain 2/1/3, paid sale/collection remains 100, cash 1,100. Retrying valid kettle opening returns the original two serial/provenance identities; attempting a new source with existing local `QA-SER-0001` or fractional serial count 0.5 rejects with kettle still 2/value 200.

**Absences:** Unavailable owned cost is not erased because availability is zero; no negative stock, invented charge, automatic inspection release or duplicate serial. Local tests do not claim prior company-wide serial uniqueness across disconnected branches.

**Blockers:** None for locally known identities. Cross-branch/global registration proof is H-CENTRAL-01/02; expiry fixtures are far from their boundary and require no guessed grace period.

## OI-007 — Opening carrying value survives last-unit rounding

**Scope/source:** Local valuation/first-sale slice; A UX-02, STK-01, PUR-13; O §11; B §§2.1/4.5 and final-unit rule; Q §6, Q-DB-03, Q-RES-02.

**Requirements:** DB + LOCAL + APP; OFF + RETRY; variants `SEQUENTIAL`, `RESTART-BETWEEN-ISSUES`. Fixture: F-ROUND, explicit original default half-up monetary boundary. Post 3 units at exact cost 0.33333333; aggregate opening value is **1.00 EGP (100 minor)**, not zero from component truncation. CASHIER_A sells one unit for EGP 1 in each of three separate operations; restart/recover original operations between issues in the second variant.

**Oracle:** The exact current-pool allocations are **33, 34, 33 minor**: after issues, `(quantity,valueMinor)` is `(2,67)`, `(1,33)`, `(0,0)`. Total issued cost 100 minor, sales/actual collections 300 minor, drawer 100,300 minor. Old issue snapshots remain 33/34/33 after restart/retry. A fourth one-unit sale rejects before collection; zero quantity/value and all totals remain unchanged. No floating tolerance or residual-cost deletion substitutes for this oracle.

**Blockers:** None for the declared default rule. A different validated/fiscal rule needs a separately designed version, not executor-adjusted expectations. B03 concerns alternate total-value entry only.

## OI-008 — Resume each completed setup checkpoint without reposting

**Scope/source:** **Complete local resumable setup boundary** through remaining local checklist items, not real central enrollment; A UX-01/02/04, REL-04/07; C §7 and §8; B §§2.1/4.1/4.2/5.2/8; Q Q-UX-06, Q-DB-02, Q-RES-02/09.

**Requirements:** DB + LOCAL + APP + PHYS; OFF + FAIL; variants `CATALOG-DONE`, `STOCK-DONE`, `SUPPLIER-DONE`, `FLOAT-CUSTODY-DONE`. Each variant starts independently and commits the preceding listed inputs. Save selected company/branch/activity, locale, mappings, manifest/source/operation IDs and completed setup items; kill/reopen, authenticate locally and continue from the first incomplete required item.

| Stop after confirmed durable operation | State immediately after reauthentication/resume |
| --- | --- |
| OI-001 authorized local catalog import/staging | Same six SKU/source identities; stock/value/debt/cash/sales zero; publication pending if central-only |
| F-OPEN counted stock | Stock exact F-OPEN/value 980; supplier opening 0; custody cash 0; sales/revenue 0 |
| F-SUPPLIER after stock | Value 980; explicit supplier opening 750; cash 0; sales/revenue 0 |
| F-FLOAT initial custody after stock/debt | F-FULL: value 980/debt 750/cash 1,000; sales/revenue 0 |

Completing remaining local steps yields F-FULL once, saved configuration/checklist and responsible-actor acknowledgement/audit. Restarting an already live provisioned branch opens local authentication/ordinary work without repeating import/opening/wizard. Every earlier actor, original result, row/source ID and pending delivery remains intact.

**Absences:** No second SKU, stock, debt, float receipt, purchase, training document or recurring cloud lease. No historical opening overwritten just to mark the resumed wizard complete.

**Blockers:** B01/H-CENTRAL-01 for catalog staging/publication-specific variant; B06 for genuine go-live capabilities. Stock/supplier/initial custody resume remains required independently.

## OI-009 — Stable operation and source identities across delivery failures

**Scope/source:** Local protected operation integration slice; A UX-01/02, STK-06, PUR-16, REL-03/04; O §§5/12; B §§2.1–2.3/4.1/5.2–5.4/7; Q Q-RES-02/04, Q-SEC-09, Q-DB-03.

**Requirements:** DB + LOCAL; OFF + RETRY; fixed targets `CATALOG`, `OPENING`, `SUPPLIER`, `FLOAT`, `RECEIPT`, each on a reset. Inputs/results: catalog six rows/zero financial effects; F-SINGLE 10/value 200; F-SUPPLIER 750; F-FLOAT 1,000; F-WAC after first sale then receipt 10 at 30 producing 20/value 500. Use the genuine authorized actor per target.

**Actions/oracle:** Durably save original command/source IDs, drop first request, retry same ID; then drop post-commit reply, disconnect client, restart master/client and recover same ID through a new transport request. Send two simultaneous byte/semantic-identical deliveries. Observe one original business result, affected IDs, actors, stock/value/debt/custody quantities and logical event identity. Different transport request IDs never alter semantic identity. Same operation ID with changed quantity/cost/debt/float or originating actor rejects/conflicts/denies and leaves the original outcome intact. For OPENING, change 10 to 11/value 220 under original ID: stock remains 10/value 200. For SUPPLIER/FLOAT, change 750→751/1,000→1,001: debt/cash remains 750/1,000. Retry an unchanged import/opening source with a new command ID: recover/link the original source or return duplicate-source rejection; it cannot post another source effect.

**Absences:** No stock 20/value 400 from duplicated F-SINGLE, debt 1,500, cash 2,000, second receipt or silently adopted actor. An unresolved lookup cannot be permanently cached as absence while an original handler can still commit.

**Blockers:** B01 for native catalog format only; B02 for a deliberately changed new source/update workflow, which is not a transport retry. Central receiver replay is H-CENTRAL-02, not a pass from local outbox inspection.

## OI-010 — Concurrent first openings and occupied drawer

**Scope/source:** Local concurrency slice; A UX-01/02, CASH-01/02, CAT-01, REL-04; B §§2.3/4.1/5.2; Q Q-RES-01/02, Q-DB-03/05.

**Requirements:** DB + LOCAL + APP; OFF + RACE; variants `SAME-IMPORT`, `SAME-POOL`, `DRAWER`, `FORGED-DRAWER`. Use distinct admitted clients and enabled accounts SETUP_A/SETUP_A2 for stock, CASHIER_A/CASHIER_B for drawer; never assume a second default session for one account. DRAWER explicitly overrides the qualification policy to make both accounts eligible incoming users of currently unoccupied drawer A, with neither having another active assignment; eligibility does not permit simultaneous custody. FORGED-DRAWER uses the ordinary A/B assignment policy. Barrier before authoritative identity/revision/custody validation.

**Actions/oracle:** SAME-IMPORT submits the same six-row manifest/source identities twice; one catalog set with six variants/two shirt combinations, no duplicates/financial effects. SAME-POOL submits F-SINGLE twice with distinct command IDs, identical stable source, both pinning the same freshly captured initial revision/absence: a matching original source result or one valid commit plus conflict/rejection; final stock **10/value 200**, never 20/value 400. DRAWER makes both eligible cashiers count the same actual identified 1,000 float in drawer A before either gets custody: one winning cashier/session and one rejected competitor, cash **1,000**, one actual source/custodian. The accepted result retains whichever original actor wins. FORGED-DRAWER has B supply A's assignment under the ordinary policy: deny B; only A may open. A duplicate valid opening recovers the same session. Confirm failures from independent reads, not only the UI.

**Absences:** No duplicate opening fact, partial SKU group, second drawer custodian, inflated float or reassigned original actor. Distinct real opening corrections are not silently deduplicated by SKU alone.

**Blockers:** B01 for batch transaction units and B02 for deliberate new correction documents; the stable-source/expected-revision and custody races stay specified.

## OI-011 — Stock count cut after opening cannot resurrect sold units

**Scope/source:** Local inventory integration slice; A UX-02, STK-07; O §11; B §4.5 StockCount/StockAdjustment; Q Q-RES-01, Q-DB-03.

**Requirements:** DB + LOCAL + APP; OFF + RACE + RETRY; variants `COUNT-10`, `COUNT-9`, `RECEIPT-AFTER-CUT`. Fixture: post F-COUNT opening/float. RECEIVING_A, with the explicit count/correction grant, captures the journal/movement cut with ledger quantity 10/value 200 and counted quantity 10 or 9; reason/required SUPERVISOR_A approval is bound to the count. After the cut, CASHIER_A sells 2 for 200 before count submission.

**Oracle:** Current before count completion is **8/value 160**, cash **1,200**, sales **200**. COUNT-10 applies verified subsequent delta −2 with adjustment 0: final **8/value 160**; or requires an explicit recount and leaves the current 8/value 160 unchanged until counted again at 8. COUNT-9 applies the verified −2 after the cut and one authorized loss adjustment −1/value −20: final **7/value 140**, cash/sales unchanged; or requires recount and leaves 8/value 160 until the operator counts actual 7 and posts the same explicit adjustment. Duplicate submission creates no second adjustment. RECEIPT-AFTER-CUT instead receives 2 at cost 20 after counted 10: final **12/value 240**, or explicit recount with that current state preserved; never overwrite to 10.

**Absences:** No sale invented to explain missing stock, hidden balance overwrite, receipt/issue repeated, ignored reservation, cash effect, stale approval acceptance or historical opening mutation.

**Blockers:** None for permitted cut/delta-or-recount alternatives, both explicitly allowed by STK-07. If no actual count workflow can bind a cut/recount, mark blocked/failed rather than replacing it with a direct balance set.

## OI-012 — Invalid/duplicate import and opening data has no rejected effects

**Scope/source:** Local validation/security slice; A UX-01/02, CAT-01/03/04/08, PUR-06, STK-05; C §6/§7 step 4; B §§2.1–2.3/4.3/4.5/5.4; Q §5, Q-SEC-07, Q-DB-03/06.

**Requirements:** DB + LOCAL + APP; OFF; each row below is an independent stable subcase and one selected invalid command/dry-run. Use F-EMPTY for unpublished/new inputs and committed F-FULL for collision with existing local records. Run validation on UI and the actual direct request path; identify the offending source row/field with safe actionable error.

| Variant suffix | Exact invalid input |
| --- | --- |
| QNEG | Counted physical F-SINGLE quantity −1 |
| QPREC | CHEESE quantity 0.0001 when SKU allows three fractional digits |
| COSTPREC | Unit cost 0.123456789 for an eight-fractional-digit cost contract |
| SERIAL-FRACTION | KETTLE quantity 0.5 |
| SERIAL-MISSING | F-OPEN kettle row 6 has no required serial |
| SERIAL-DUP | Two kettle rows both use `QA-SER-0001`, or new local opening source reuses its already registered identity |
| LOT-MISSING | CHEESE row omits its required lot/expiry |
| UNIT-MISSING | F-SINGLE omits base/input unit |
| DIMENSION | CHEESE uses litre→kg without an explicit supported product-specific conversion/evidence |
| SKU-DUP | Two selected catalog rows have exact same company SKU `QAOPEN-A-SHIRT-M-BLACK` |
| BARCODE-DUP | SHIRT_L_BLUE uses SHIRT_M_BLACK barcode `000012340001` in the same namespace |
| BAD-ID | Related variant DomainId or operation ID is literal `not-a-uuid` |
| DECIMAL-NAN | Quantity decimal string `NaN` |
| DECIMAL-INF | Quantity decimal string `Infinity` |
| DECIMAL-EXP | Quantity decimal string `1e1000000` |
| MONEY-OVERFLOW | Monetary minor input `9223372036854775808` |
| AGGREGATE-OVERFLOW | Quantity `9223372036854775807` and unit cost `9223372036854775807` multiplied into an out-of-range posting |
| MIXED-CURRENCY | One selected release-one opening command supplies EGP and USD valuation rows |
| CAPABILITY-CYCLE | New recipe/kit A refers to B and B to A |
| CAPABILITY-SERIAL | Serialized stocked capability with fractional base unit |
| CSV-TRUNCATED | One-row CSV with an unterminated quoted name and no complete valid data row |
| FOREIGN-REF | RETAIL_A stock row references FOOD_A SKU or RETAIL_B warehouse |

**Oracle/absences:** Preview posts no catalog or financial/stock effects. Rejected selected command has no stock/value/debt/cash/sale/purchase/invoice/settlement or partial related-record mutation. F-EMPTY remains all-zero; F-FULL remains value 980/debt 750/cash 1,000 and exact pools/identities, with sales/revenue 0. Safe rejection result/audit/draft is allowed. Existing valid catalog remains usable after failure. No silent rounding, identifier numeric casting, guessed conversion, default valuation from selling price or generic SKU fallback.

**Blockers:** B01 governs formats and explicitly committed valid prefixes of larger imports: do not assert unprovided whole-batch atomicity, but every rejected operation is side-effect-free and every committed prefix is visible/stable. B03 leaves zero counts/free costs/missing-cost resolution undecided; do not turn those into invented rejection cases. B08 records actual bounded payload limits before adding limit±1 cases.

## OI-013 — Back/cancel preserves committed effects and pending identity

**Scope/source:** Local setup/navigation recovery slice; A UX-01/02/06, REL-03/04; C §§7/8; B §§4.1/4.2/5.3; Q Q-NAV-03–07/10, Q-UX-06.

**Requirements:** DB + LOCAL + APP + PHYS; OFF + RETRY; variants `DRAFT-DISCARD`, `DRAFT-KEEP`, `INFLIGHT`, `COMMITTED-LOST-REPLY`, `IMPORT-CANCEL`. Fixture: F-EMPTY with F-SINGLE draft or catalog/opening manifest. Exercise toolbar Back, Android system/predictive Back, iOS swipe, Desktop Escape/Back, dialog cancel; repeat each twice, switch account/rotate/background where applicable.

**Oracle:** DRAFT-DISCARD leaves no submitted business effect and an explicit disposition; DRAFT-KEEP recovers the exact draft values/mappings/source identities. Dirty/pending work has the stated leave guard/recovery path. INFLIGHT preserves original operation ID/actor with truthful pending/unknown status; another user's UI cannot adopt it. COMMITTED-LOST-REPLY recovers **10/value 200** under the original ID, not a rollback/new opening. IMPORT-CANCEL stops unsent work safely and displays its exact saved incomplete/committed manifest status; all already committed command effects/source IDs remain intact. Resume the same uncommitted identities, finish once and obtain the applicable exact fixture result. No cancellation is presented as successful if the outcome is unknown.

**Absences:** No automatic reverse of committed opening, duplicate retry under a fresh ID, hidden partial mutation, sensitive screen exposure, new purchase/sale/receipt, or reassignment to the account that pressed Back.

**Blockers:** B01/B02/B09 for exact per-chunk cancellation/discard/reversal policy and available explicit draft disposition. Original requirements do not promise an atomic rollback of an entire multi-command import. Those policy variants need clarification; committed/pending conservation and ordinary positive resume remain mandatory.

## OI-014 — Atomic opening/receipt facts under storage failure and process death

**Scope/source:** Local durability/fault integration slice; A UX-01/02, PUR-16, REL-04/08/10; B §§5.2/7/8/10; O §12; Q Q-DB-01–06/08/09, Q-RES-02/09/13.

**Requirements:** DB + LOCAL + APP + PHYS; OFF + FAIL; fixed command targets `CATALOG-ROW`, `OPENING`, `SUPPLIER`, `FLOAT`, `RECEIPT`. CATALOG-ROW uses F-CATALOG-EMPTY and catalog row 1 with only its selected M/BLACK shirt combination, explicit fields and source ID; one supported catalog command/manifest checkpoint is the selected transaction unit. Other fresh fixtures respectively F-SINGLE, F-SUPPLIER, F-FLOAT, F-WAC after first sale before actual receipt. New command IDs/actors follow the fixture; no live data or real supplier/cash transaction is used by automation.

**Finite cuts:** `C0` before request send; `C1` after receive/authentication before validated transaction; `C2` after validation before business writes; `C3` after a business fact/projection write but before complete result/audit/journal/outbox transaction; `C4` immediately before durable commit; `C5` immediately after durable commit before response; `C6` after response preparation before client receipt. Inject process termination at each cut. Independently inject disk-full/I/O failure at C3/C4 and after a completed C5 commit; run an actual PHYS shutdown/power-loss boundary separately. A supported migration/reopen variant starts from a sealed synthetic supported earlier schema with a pending command, never an invented production legacy database.

**Oracle:** C0–C4 before any conclusive commit: no business effects/result success; authoritative retry of the same original command may then commit exactly once after storage recovery. C5/C6: CATALOG-ROW one original SKU/combination/barcode/source/manifest checkpoint with no financial effects; OPENING 10/value 200; SUPPLIER 750; FLOAT custody/session 1,000; RECEIPT stock 20/value 500 (original sale cost 40, cash 1,200) recover with original result/effect/source IDs/actor. At a physically ambiguous C4 shutdown, exactly one complete committed bundle or none is acceptable after real durable recovery—never partial or a fabricated success. Retain counted goods/float and actual arrival evidence as pending/incomplete when unposted; zero ledger effects do not mean the physical goods or money disappeared. Record the measured boundary, not a false zero-loss promise. Audit, operation result, journal and destination jobs are either with committed business facts or absent with uncommitted ones. Outbox delivery stays pending during central outage. Migration/reopen preserves all original stable identities and monetary/quantity snapshots; unsupported schema refuses without resetting usable data.

**Absences:** No orphan value/stock/cash/debt, silent cleared import/backlog, new retry ID, destructive migration/reset, falsely paid supplier, missing committed actor or replayed cash custody.

**Blockers:** B01/H-CENTRAL-01 for the actual supported catalog transaction unit/publication path; ordinary stock/supplier/float/receipt targets remain specified. B07 for an actual supported migration path; B08 for physical shutdown/driver/OS evidence. A process-kill pass cannot qualify power loss or another platform. H-CENTRAL-02 for real central ACK/receiver faults; local durable pending effects stay required.

## OI-015 — Current local actor/device/master scope guards every opening

**Scope/source:** Local authorization/authority integration slice; A UX-01/02, OWN-01, TAX-07, CFG-03/04, REL-03; C §1; O §2/§12; B §§2.2/5.2/5.4; Q Q-SEC-01/03/05/09, Q-DB-05, Q-RES-04.

**Requirements:** DB + LOCAL + APP; OFF; variants `UNAUTHENTICATED`, `DEVICE-ONLY`, `UNADMITTED`, `WRONG-ROLE`, `BRANCH-B`, `FOOD-COMPANY`, `OTHER-ORG`, `CENTRAL-PRINCIPAL`, `RETIRED-WRITER`, `PARTITION`, `SECOND-PROCESS`. Inputs: F-SINGLE/F-SUPPLIER/F-FLOAT direct protected commands, ordinary UI controls and alternate generic/bulk/related paths.

**Actions/oracle:** Anonymous/admitted-only/expired/revoked token and unadmitted-device callers cannot post. CASHIER_A/QUANTITY_A lack opening stock/cost/debt correction grants; same-human B account cannot act in A by supplying A's ID. Separate FOOD_A/OUTSIDER or a company central principal cannot become A's branch actor. Forged action permissions, manager recovery status or negative-stock override do not expand grants. A retired master/second writer process cannot commit into the branch, and wrong branch storage identity cannot appoint a writer. In PARTITION, disconnect an admitted client from its master before submit: preserve private draft/pending ID and show waiting/unavailable, no independent financial finalization. A healthy connected authorized client may still commit; after reconnect the original caller must revalidate/recover and cannot duplicate that source.

**Absences:** All rejected F-EMPTY commands leave zero stock/value/debt/cash/sales; rejected commands against F-FULL leave 980/750/1,000 and original actors/authority unchanged. No cross-company projection, manager self-elevation, central CRUD fallback, second operational writer or unprotected local loopback bypass.

**Blockers:** None for local production guards. The valid CENTRAL-PRINCIPAL variant is H-CENTRAL-01 unless a genuine previously provisioned qualification principal is available; do not fabricate a central token or service. Rejecting a forged central-role payload is only a local tampering slice, not proof of the valid central identity boundary.

## OI-016 — Activated role change, stale approval and disabled-actor recovery

**Scope/source:** Local policy/session/approval recovery slice; A UX-01/02/06/07, CFG-02–05/08, REL-04; C §1/§2; B §§4.2/5.2/5.3; Q Q-SEC-03–06/09, Q-RES-01/02.

**Requirements:** DB + LOCAL + APP + PHYS; OFF + POLICY + RACE + RETRY; variants `ACTIVATION-RACE`, `STALE-APPROVAL`, `CEILING`, `MISSING-CEILING`, `DISABLED-PENDING`. Use authenticated production activation of already-provisioned synthetic grants; do not mock a permission result.

**Actions/oracle:** ACTIVATION-RACE revokes SETUP_A opening/cost/debt rights in a valid revision-2 package while F-SINGLE is waiting at the authoritative transition. Before local activation, current valid local rights apply and remote intent is visibly pending; after atomic activation all new writes/queries/caches recheck. The race yields one valid order: either original opening commits **10/value 200** before activation or rejection leaves **0/value 0** after activation. No stale cached grant allows a later fresh command. STALE-APPROVAL explicitly requires SUPERVISOR_A approval of SETUP_A opening document 10 at 20/value **200**, then changes it to 11/value **220** under the old grant; reject before effects until a new bound approval. Preserve separate requestor/approver identity. CEILING on independent empty resets accepts explicitly approved 50 at 20/value **1,000**, rejects 51/value **1,020** beyond the fixture ceiling; omitted ceiling is not unlimited. MISSING-CEILING shows setup/action resolution and leaves the affected opening unposted, while an already provisioned cashier on a separate F-WAC reset still performs routine sale.

DISABLED-PENDING commits F-FULL with SETUP_A's reply unknown, then disables/revokes A. A's fresh work/token is rejected. QUANTITY_A cannot adopt or expose A's pending financial operation. SUPERVISOR_A authenticates with the explicit scoped recovery grant and recovers original committed 980/750 source result; cashier custody remains CASHIER_A/1,000. Original IDs/actors persist; fresh authorization never re-executes already committed source facts.

**Absences:** No self-approval universal bypass, stale approval, role cache bypass, result leak, retagged opening/cash custodian, new purchase/cash receipt or default unrestricted limit. An explicit denied right overrides delegated allow.

**Blockers:** No ambiguity about settled current-policy/approval semantics. H-CENTRAL-01/02 for genuine online authoring/delivery, separately held. If no scoped pending-result recovery route exists after disable, record a blocker/failure; do not grant broad access or silently drop the obligation.

## OI-017 — Quantity access does not reveal opening valuation or supplier debt

**Scope/source:** Local protected read/export slice; A UX-02, CFG-05/06, TAX-07; C §§1/2; B §§2.2/4.1/6; Q Q-SEC-04/06/08.

**Requirements:** DB + LOCAL + APP + PHYS; OFF + POLICY; variants `QUANTITY-ONLY`, `DIRECT-EXPORT`, `CACHE-SWITCH`, `REVOKE`. Fixture: committed F-FULL; SETUP_A/SUPERVISOR_A have explicit cost/supplier scope, QUANTITY_A only quantities/expiry, CASHIER_A only own cash/permitted sales.

**Actions/oracle:** An authorized cost projection reports exact opening value 980 and supplier source debt 750. QUANTITY_A sees permitted SKU/location/available quantities (milk available 4 versus owned 10), not unit costs 20/30/etc., pool/aggregate value 980, margin or supplier balance 750. Exercise direct ID, related record, list/filter, subscription, alternate export and prior scoped cursor; field redaction/deny occurs before serialization. Reading permitted quantities does not grant export. Load cost view as A, switch to QUANTITY_A and revisit Back/cache/notification; no A-sensitive frame/projection is exposed. Activate a local policy revoking cost/export while the same session is open: protected queries/subscriptions/cursors/cached views recheck; public selling prices/barcodes remain their permitted values, not distorted to conceal a leak.

**Absences:** No stock/cash/debt changes, unrelated tenant data, cost-derived total in an alternate endpoint, sensitive app-switcher/notification display or old cursor authorization. Previously authorized exported files are not assumed remotely erasable; future exports are denied under current policy.

**Blockers:** B08 for physical app-switcher/OS qualification. Actual company report/freshness/central export enforcement remains H-CENTRAL-02; local filtering cannot count as its pass.

## OI-018 — Platform restart/offline/lifecycle retains openings and honest authority

**Scope/source:** Local runtime/UI lifecycle slice; A UX-01/02/04/06/07, CASH-06, REL-01/03/04/07; C §§7/8; D §§1–4 T08/T13; Q Q-RES-03/04/12, Q-NAV-03/04/06/07/10, Q-DI-02, Q-UX-01–03/06.

**Requirements:** DB + LOCAL + APP + PHYS; OFF; variants `DESKTOP-UI-CLOSE`, `MOBILE-LOCK`, `FORCE-STOP`, `ROTATE-REOPEN`, `EXPLICIT-STOP`, `24H-OFFLINE`, `CLOCK-ROLLBACK`. Fixture: locally live F-FULL, no standby and central disconnected; pending original operation/source IDs retained.

**Actions/oracle:** Desktop cashier logout/UI close leaves master service available to another admitted client; reopen authenticates and recovers stock 980/debt 750/cash 1,000 with no recurring wizard. Mobile hosting shows the required notice/active idle policy; manual lock/background/force-stop reports actual availability, preserving drafts/pending operations on clients without alternative finalization. Reopen authenticates locally and recovers only the still-active authorized master role. If explicitly stopped/retired, reopening does not restart a writer. Resize/rotation/language/Back duplicates preserve the same checkpoint, quantities and operation, with no second submit. After an actual 24-hour central outage, local login/refresh/restart still succeeds; first new one-shirt sale from SHOP at 100 yields SHOP **9/value 180**, full opening pools total **960**, sales/collections **100**, cash **1,100**, supplier opening **750**. CLOCK-ROLLBACK moves clock back one hour around a lost-reply retry; identity cannot be reused or authority sorted by wall time, and no source is reposted.

**Absences:** No forced cloud renewal/setup reset, false online master indicator, client promotion by timeout, closed/reopened cash custody from logout, old bearer-token resurrection or doubled stock/cash source.

**Blockers:** B08 for actual platform/device lifecycle. This 24-hour opening/first-sale slice does not pass the broader Q-RES-03 mixed kitchen/return/count/receiving workload. All five required platform roles remain unverified until actually run.

## OI-019 — Training/live transition preserves genuine openings

**Scope/source:** **Complete local training-to-live boundary**, not launch onboarding/fiscal acceptance; A UX-01–04, TAX-09; C §7 steps 5–8; B §4.1/§8; Q Q-UX-06, Q-SEC-09, local portion of Q-BE-08.

**Requirements:** DB + LOCAL + APP; OFF + RETRY; variants `TRAINING-REPLAY`, `LIVE-ACK-RETRY`, `OPTIONAL-STANDBY`, `REQUIRED-CAPABILITY-MISSING`. Fixture: F-TRAIN with two explicit environment roots, live F-FULL and separate training F-WAC opening; genuine production auth/runtime/storage for both, not an in-memory demo.

**Actions/oracle:** In training, sell 2 for cash 200, accept one same-branch sellable return/refund 100 using original snapshot, then count/close at 1,100. Training stock **11/value 220**, original sale 200/return 100, actual collection 200/refund 100, closing expected/actual 1,100/variance 0. Exit training and perform remaining applicable local checks; responsible SETUP_A acknowledges live configuration once, with auditable actor/environment/checkpoints. Live remains exact F-FULL: stock value **980**, cash **1,000**, supplier opening **750**, sales/revenue/returns/collections/refunds **0**. Retry acknowledgement/restart never reposts openings. Attempt to replay training command/event/source into live via direct request/outbox/export/recovery paths: fail environmental scope with no live effects; zero training records/jobs are eligible for live sync/fiscal submission, receipts are clearly training.

OPTIONAL-STANDBY has no configured standby and may go locally live when actual required capabilities are satisfied. REQUIRED-CAPABILITY-MISSING removes a required local user/recovery/role capability: show precise corrective action and do not falsely complete go-live, while unrelated already-provisioned local work is preserved.

**Absences:** No training stock/cash/debt/fiscal job in live, copied receipts presented as live sales, implicit central success, fictional opening purchase, second float or recurring wizard.

**Blockers:** B06 for genuine initial registration/legal/fiscal go-live prerequisites; no waiver is implied. Actual central training rejection is H-CENTRAL-02, not passed by local event exclusion.

## OI-020 — Coherent supported local restore retains opening identities

**Scope/source:** Local backup/recovery integration slice; A UX-01/02, REL-04/08–10, PUR-16; B §§7/8/10; Q Q-DB-02/04/08–10, Q-RES-08–10/14, Q-SEC-09.

**Requirements:** DB + LOCAL + APP + PHYS; OFF + FAIL; variants `COHERENT-CUT`, `RESUMABLE-INCOMPLETE`, `OLDER-CUT-TAIL`, `INVALID-PACKAGE`, `WRONG-SCOPE`. Use the actual supported consistent local backup/optional standby mechanism with authenticated prepared credentials; no central service work, raw live-file copy or invented backup format.

**Actions/oracle:** COHERENT-CUT captures F-FULL after its local commit while an original opening reply is lost, including required database/WAL/journal cut, setup/manifest/source IDs, protected users/grants, custody/debt/carrying pools, results and pending jobs. Restore to an admitted non-authoritative target, validate coherence/schema/authority, then perform the specifically delegated activation with fresh sessions. Read exact **980/750/1,000**, sales/revenue **0**, original actors/source/result IDs and truthful pending delivery. Recover/retry original operations: no effect changes or duplicate sources. RESUMABLE-INCOMPLETE restores the OI-008 STOCK-DONE cut (980/debt 0/cash 0) and resumes supplier/float once to F-FULL.

OLDER-CUT-TAIL takes the F-FULL cut, then before loss sells one SHOP shirt for actual cash 100 without replicating its tail: newer true state was total stock **960**, cash **1,100**, sales **100**. Restoring the old coherent cut yields 980/1,000/sales 0 locally and must disclose checkpoint/missing tail and reconcile provided physical/operation evidence. No claim of zero loss, second collection, blind old outbox replay, new sale ID or automatic absent-outcome execution is permitted. INVALID-PACKAGE independently tests truncation, corruption, tampered manifest, wrong key and unsupported schema; WRONG-SCOPE tests another branch/company and training→live package. Reject before replacing the currently usable target state, retaining its exact ledger/identity. Never revive copied bearer tokens or clone old device private keys.

**Absences:** No recreated purchases/openings/cash receipts, reset-to-zero recovery, hidden missing tail, unauthorized activation or corrupted old-state overwrite. A backup-job success/checksum is not restore evidence.

**Blockers:** B07/B08 for actual mechanism/driver/device/schema qualification. Obtaining/authenticating new central recovery data is H-CENTRAL-03; prepared local restore remains required. No supported local recovery demonstration means unverified/blocked, not passed.

## OI-021 — Opening history is immutable; a real recount is a linked adjustment

**Scope/source:** Local inventory correction slice; A UX-02, STK-07, CAT-09; O §11/§12; B §4.5 and §5.4; Q Q-SEC-05, Q-DB-03, Q-RES-02.

**Requirements:** DB + LOCAL + APP; OFF + RETRY; variants `DIRECT-REWRITE`, `AUTHORIZED-COUNT`, `TRACKING-BYPASS`. Fixture: F-FULL with original opening rows committed. RECEIVING_A has an explicit perform-stock-count/correction grant up to 100 and SUPERVISOR_A approves required count/action/reason; no implied role grant.

**Actions/oracle:** Attempt direct/generic/bulk deletion or rewrite of original SHOP shirt opening from 10/value 200 to 100/value 10,000; deny immutable/protected mutation and retain F-FULL. Through the genuine authorized count/cut/reason workflow, physically count SHOP shirt M as **9** with no concurrent movements, reason `QA physical recount: one missing unit`, approved value loss **20**. Append one linked quantity adjustment **−1**/carrying-value adjustment **−20**; current SHOP pool **9/value 180**, total inventory value **960**, other pools exact; opening remains immutable **10/value 200**. Retry the same correction yields original adjustment ID/results. Stock tracking cannot be casually disabled or base unit changed to bypass exhausted/used SKU history.

**Absences:** No fictional sale/revenue/payment/purchase, cash/debt change (still 1,000/750), duplicate loss, deleted opening or rewritten historical cost/cash close. Quantity access alone cannot perform this correction.

**Blockers:** B02 for an intentional post-opening edit UX; the required controlled count/append-only adjustment and denial of direct rewrite remain specified. This packet does not invent a late acquisition-cost correction policy for an opening without a supplier receipt.

## OI-022 — Two clients cannot sell beyond genuine opening stock

**Scope/source:** Local availability/payment-custody integration and business slice; A UX-02, STK-01/02, CASH-01/02; O §11; B §4.5/§5.2; Q Q-RES-01/02, Q-DB-03.

**Requirements:** DB + LOCAL + APP; OFF + RACE + RETRY; variants `LAST-UNIT`, `LOST-WINNER-REPLY`, `RESERVATION-CANCEL`. Fixture: F-LAST with exactly one genuine opening shirt/value 20 and two separately counted 1,000 floats, two exclusive cashier accounts/drawers/clients. Barrier both attempts at reservation/availability validation before either requests physical collection.

**Oracle:** LAST-UNIT allows at most one reservation/fulfillment: winner physically collects **100** and commits once; stock **0/value 0**, sales/collections **100**, issued cost **20**, winner drawer **1,100**, loser drawer **1,000**, total drawer cash **2,100**. Loser receives current shortage information before collection and has zero sale/issue/tender/cash effect; manager negative-stock flag also fails. LOST-WINNER-REPLY recovers the same sale/issue/payment/result IDs/actor/custody after master restart, not another opening or charge. RESERVATION-CANCEL cancels an unpaid/unfulfilled winner reservation before physical collection: no sale/issue/cash, physical stock/value remains **1/20** and explicit release restores availability once; then the other cashier can sell the unit once with the same final conservation. An unknown paid/collection outcome cannot release stock merely by timeout; it remains protected for resolution.

**Absences:** No negative available/on-hand quantity, loser payment request, fictional opening purchase, cost residual at zero, duplicated winning collection/issue, cash merged across custodians or automatic reservation release during unknown payment.

**Blockers:** None for provisioned local stock/reservation/payment paths. External bank verification/real charges are not required or authorized by this synthetic case; physical tender/peripheral qualification is separately B08.
