# Frozen-intent cases — design v1, not yet lead-frozen

Stable IDs are ALCR-001–ALCR-032. Exact business values come from fixtures.md; shared variants and effect tuple E come from execution.md. A case's listed layers and fault variants are required. `ANDROID-SELF` means M1 with protected same-device adapter; `ANDROID-LAN` means a distinct admitted C11/C12 using real encrypted P2pKit. Both use production persistence. L6 always means named physical hardware, not an emulator claim.

Source keys are exact relative paths under `qa/pos/requirements/original/`: **A** = POS_ACCEPTANCE_SCENARIOS.md (named ID and its table section); **AR** = POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md; **O** = POS_OPERATIONAL_SPECIFICATION.md; **C** = POS_COMPANY_POLICIES_AND_CATALOG.md; **D** = POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md; **Q** = POS_TEST_AND_QUALITY_PLAN.md; **OD** = POS_OPEN_DECISIONS_REVIEW.md. **OWNER** = `qa/pos/requirements/OWNER-DIRECTIVE.md`. **PH** = `qa/pos/contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md` (named heading); **READ** = `qa/pos/contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md`. **SHORTCUT** and **CLARIFICATION** are retained verbatim in inputs-and-isolation.md. These aliases are citations, not implementation evidence.

## ALCR-001 — Blank-install choice and genuine authority provenance

Sources: C §7 steps 1–3/8 and final paragraph; D §1; AR §§5–6; OD §3; OWNER item 4; CLARIFICATION. Original UX-01/04 local setup duties. Gates ALCR-TQ-01, Q-SEC-01/03/09, Q-UX-06, Q-DB-05.

Layers/platform/profiles: L3-local/L4/L5, physical Android blank install, N2/N5/N7; V-AUTH/V-ID. Current applicability: **BLOCKED UNTIL QUALIFIED** for genuine trust origin. Limited native-local choice can be examined without crediting genuine enrollment.

Fixture/actions: empty M1 storage, no company, grants, master or employee. Inspect explicit NEW native-local company choice and existing-company join/recovery choices. Attempt to assert an existing C1 company ID/head name without authenticated authority. Try unsigned/truncated/changed-branch registration evidence; wrong head realm/company/device; replay another installation's approval; unknown origin or stale retired appointment. Later, only after ALCR-TQ-01 is independently qualified, perform the approved genuine establishment with synthetic C1/BA/H1/M1.

Expected: native-local company status never claims central registration, existing-company membership or recovery. Merely entering a head name/ID or creating a default administrator is not authority. Invalid/absent provenance cannot install an authoritative existing-company mapping, enable a branch writer, employee financial session, stock/cash records or expose existing-company data. Record a specific blocked corrective action. The qualified run must produce an auditable company/head/branch/device authority chain and an explicit original authenticated approval; otherwise it remains blocked. Offline ordinary operation after establishment is a different case. No supplied synthetic LQ fixture may pass this case.

## ALCR-002 — Real company/branch/device setup and separate first employee

Sources: C §7 steps 1–3/6/8; AR §§1,5–9; D §1/§4.1–4.2; O §2; SHORTCUT/CLARIFICATION. Original UX-01/04, OWN-01, TAX-07. Gates Q-SEC-01/04/05/09, Q-UX-06, Q-DB-05.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and pairing of C11, N2/N4/N5; V-AUTH/V-ID/V-RESTART. Prerequisite TQ; missing TQ blocks genuine setup acceptance.

Actions: H1 separately authenticates, establishes C1/BA settings EGP/Africa-Cairo/04:00 and synthetic legal/tax profile clearly labeled qualification-only; chooses M1 as master; creates A1 for BA; establishes A1's distinct local credential by activation. Leave P0 permissions empty, then explicitly review/install P1 through H1 approval. Pair C11 by the authorized admission procedure. Interrupt before approval once, then complete with a recorded responsible-user go-live acknowledgement. Attempt H1 administration session and admitted-only C11 as cashier, and A1 at BB/BC.

Expected: one C1/BA/M1 assignment and first A1 branch account/credential; no shared multi-branch employee identity or reused H1 login. Employee sign-in does not constitute company-head approval/install; H1 approval does not open D1 or collect money. Before explicit grants, A1 has no financial authority. Invalid realm/scope/device requests reject with E unchanged. C11 pairing allows minimal bootstrap/login only until a local employee authenticates. Cancelled unapproved setup remains an identifiable saved draft, no live authorized writer or automatic grants from it. Completed setup is auditable, preserves head versus employee attribution and is not rerun at every local login/restart. Optional standby absence does not block a valid one-device setup; actual missing mandatory capability is identified explicitly.

## ALCR-003 — Catalog/opening setup resumes without duplicate balances

Sources: C §§6–7 steps 4–5; O §§8,11; D §§2–3/4.3–4.5; A UX-01/02, CAT-01, STK-05. Gates Q-UX-06, Q-DB-03/06/09, Q-RES-02/09.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF, N2/N4/N5/N7; V-ID/V-PRE/V-POST/V-RESTART. Fixture: approved C1 catalog/setup authority; A1 receives an explicit bounded opening-stock setup grant for this case only, separate from P1 routine cashier rights.

Actions: dry-run a company-authorized import containing A/B/Z fixture rows plus a second SKU using barcode 0012345 and a whole-EA row with fractional 0.5 quantity. Inspect both errors before publication. Correct errors; publish the authenticated catalog and record counted opening A=10@20/B=6@30 under saved import/opening identities. Kill/reopen after catalog, after opening stock, and before setup response; repeat each original step. Separately open counted D1 float 1,000 via authorized cash.open, then retry setup and opening. Attempt company-head generic/direct stock overwrite and unauthorized A1 stock correction.

Expected: dry-run has no activated catalog/stock effect; collisions/invalid units cannot publish. Valid result is exactly three distinct SKUs with leading-zero barcodes, A=10/B=6/Z=0, released quantity 10/6/0, value=380.00, reservations zero; one original opening effect per input. Original opening identities and saved wizard stage survive; retries do not become purchases, supplier debt, revenue or cash collections. One separate D1 cash session/float 1,000.00, sales zero; no duplicate opening from wizard resume. Unauthorized overwrite/correction rejects with E unchanged. Any partial/truncated configuration leaves the last complete valid catalog usable and a specific error/pending status.

## ALCR-004 — Required training sample remains isolated from live records

Sources: C §7 steps 7–8; D §1/§3; A UX-02/03/04, RET-01, CASH-01/06. Gates Q-UX-06, Q-SEC-09, Q-RES-09.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N5; V-ID/V-RESTART. Fixture TRAIN with explicit training-only return/inspection/refund permissions; live starts separately at S0.

Actions: through production training-mode paths, open 1,000, sell one A for 114.00 cash, inspect/accept return of that A as sellable, actually observe cash refund 114.00, submit counted close 1,000. Retry sale/return/close identities, restart, then acknowledge live setup. Attempt to import/replay the training sale/payment/receipt/entitlement into live.

Expected: TRAIN arithmetic exactly as fixtures.md: immutable 114.00 sale and linked 114.00 refund, net settled amount zero, tax +14/-14, stock value restored to 380, drawer count 1,000, variance zero. Live has no training financial/stock/fiscal/outbox records or consumed receipt numbering, no implied live opening float, and no training credentials as live cashier authority. Replay rejects with live E unchanged. Missing sample return/closing/recoverable setup capability is a specific setup gap, never waived because checkout alone exists. This training-only sample is not general return qualification.

## ALCR-005 — First-employee shortcuts start without grants

Sources: SHORTCUT; C §1; AR §9; D §1/§4.1; A CFG-03/08, UX-01. Gates Q-SEC-05, Q-UX-04/06.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF, N2/N4; V-AUTH/V-ID. Fixture H1 authenticated, P0/A1 active credential, no installed shortcut policy.

Actions: open first-employee permission step, inspect initial selection and review. Continue without selecting optional shortcuts; separately sign A1 in. Attempt order creation, own sale finalization, cash opening/movement, report/export, policy grant and self-approval by UI and direct request. Return as H1 and select named own-order creation/editing, own sale collection/finalization, own drawer opening/closing and own receipt read/reprint. Inspect preview before confirmation.

Expected: opening/continuing the optional step or signing in confers zero default grants. No preselected grant or unreviewed role-template application. Denied direct calls leave E unchanged and disclose no private data. Preview names each actual action and its perform/read/etc. verb, company C1/branch BA, OWN_ONLY resource restriction, and money basis where relevant. It never silently includes other owners, company-wide reports, discount/refund, stock correction, policy administration, self-approval or master recovery. UI selection remains a proposal until explicit final H1 approval/install.

## ALCR-006 — Every monetary shortcut distinguishes missing, zero, finite and no ceiling

Sources: SHORTCUT; C §1 paragraphs on limits; AR §9; A CFG-08/03. Gates Q-SEC-05, Q-UX-06.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4; V-AUTH/V-ID. Fixture P-LIMIT; reset for each monetary action and each bound. Sale amount basis is gross payable, cash record basis is entered physical tender, opening basis is counted float, closing basis is counted cash; preview must declare each.

Actions: select each monetary action, omit ceiling, then enter 0, negative -0.01, malformed/overflow value, finite bound and explicit NO_CEILING separately. Select final sale ceiling 341.99 versus M-CART 342.00, then 342.00 equality. Test open float 1,000.00 versus 999.99/1,000.00 and cash tender 400.00 versus 399.99/400.00. For a 0.00 ceiling attempt positive 0.01 money on that action. Test explicit NO_CEILING against the otherwise permitted M-CART, not against an unauthorized owner/branch or insufficient stock. Leave unrelated optional discount limit absent while valid P1 checkout proceeds.

Expected: omitted value never installs unlimited authority; negative, malformed, excessive precision/overflow reject with no grant/business change. Zero is displayed/stored as zero and rejects every positive tested amount, not normalized to missing/unlimited. Finite bounds reject 0.01 above and accept equality when all other prerequisites hold; for sale=342.00 the accepted M-CART final tuple is exact. NO_CEILING requires its own explicit selection/preview; it cannot override scope, deny, current permissions, stock or custody. Each monetary action must resolve its own selection; choosing one ceiling does not grant another verb. Missing unrelated optional settings do not block valid routine checkout. Zero-money actions not otherwise specified are not invented here.

## ALCR-007 — Shortcuts preserve existing narrower and deny grants

Sources: SHORTCUT; C §1; AR §9 explicit denies/company ceilings; A CFG-03/08. Gates Q-SEC-05/06.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N7; V-AUTH/V-ID. Fixture P-LIMIT, company-wide ceiling separately 600.00, existing employee own-sale ceiling 100.00 or explicit deny.

Actions: propose sale ceiling 342.00 over existing 100.00; propose NO_CEILING over explicit deny; propose company report scope/self-approval/recovery through changed request fields or a stale UI. Review/install only through actual H1 authority. Read effective policy and attempt M-CART via fresh and existing A1 sessions.

Expected: existing 100.00 ceiling is not overwritten, widened or replaced by shortcut installation; M-CART 342.00 remains rejected. Explicit deny remains deny even with proposed NO_CEILING. Preview explains the preserved bound/conflict rather than falsely advertising granted authority. Safely rejecting a conflicting shortcut or retaining the original rule both satisfy preservation; neither can install broader authority. No scope escalation, self-approval or recovery grant can arise through the shortcut. Rejected grant/action has no business side effects. Historical facts retain original policy/actor; current policy revisions are truthful.

## ALCR-008 — Adding a selection invalidates review; head approval/install is distinct

Sources: SHORTCUT; C §1 approval binding/§7; AR §§7–9; D §5; A CFG-02/03, UX-07. Gates Q-SEC-05, Q-NAV-03/07.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF, N2/N4/N5; V-AUTH/V-ID/V-PRE/V-POST. Fixture P0/H1, proposed own order creation and opening float 1,000.00.

Actions: review/check consent for that exact proposal, then add own-sale finalization with ceiling 342.00. Attempt install using prior consent/approval. Sign A1 in and attempt to finalize installation. Repeat with changed amount, branch, employee, action verb or owner scope after review. Finally obtain current H1 review plus explicit approval/install for the final exact selection; duplicate the same install identity/lost response; sign A1 in separately afterwards.

Expected: added selection resets prior review consent and prevents install under the stale review. Changed material selection invalidates previous approval; no partial grant/wider policy, writer activation or financial effect. A1 sign-in is insufficient to approve/install company policy. H1 remains approver; A1 remains employee/collector; no implied master recovery or self-approval. Final approved installation creates one exact scoped policy revision and retains its audit; retries recover that revision, not a second installation. A1 must use its separate local credential; cash custody remains unopened unless its explicit cash.open later succeeds.

## ALCR-009 — Local login, expiry, refresh, logout and credential lifecycle

Sources: AR §§5–8; O §2; D §6 Bootstrap/auth; A OWN-01/02, REL-01, CASH-06. Gates Q-SEC-03/04/06, Q-RES-02/03.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N5/N7; V-AUTH/V-ID/V-RESTART. Fixture D0/P1, versioned declared auth timing/throttle configuration per ALCR-A-04.

Actions: cold-start without WAN, locally sign A1 in with valid activated credential; wrong credential at declared throttle boundary, then restart and retry; expired access token read/command followed by valid local refresh; race two refreshes and lose one response; logout then replay old access/refresh; disable/reset A1 locally and test old credentials/sessions plus the properly reactivated credential. Attempt A1 login at BB, H1/K1 token as employee and admitted-only access.

Expected: healthy local master authenticates/renews without WAN or wizard/cloud lease. Persistent declared throttle cannot reset by process restart. Valid refresh preserves A1/BA identity; no duplicate independent session from replay/lost response, and old rotated/revoked tokens confer no new authority; explicit local re-login is safe if recovery cannot renew. Disabled/reset/revoked/expired credentials deny protected data/actions. D1 remains one open 1,000 float with sales zero through login/logout/reset; no transfer/closure. Wrong scope/realm/admission has zero business effect and no private results. No credentials/tokens appear in receipts/diagnostics/evidence exports.

## ALCR-010 — Device move and A-to-B switch preserve custody and private recovery

Sources: AR §§5,8,10; O §§2,4.1; PH Public local interaction/recovery; READ current authorization/response context; A OWN-02/03, CASH-06, UX-06. Gates Q-SEC-04, Q-NAV-06/07, Q-DI-02.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, physical ANDROID-SELF/C11/C12, N2/N3/N4/N5; V-AUTH/V-PHYSICAL/V-RESTART.

Actions: A1 creates private M-CART draft; start retained pending original payment/query, hold old response. Move A1 explicitly to another admitted device under default one-interactive-session policy. Locally logout/switch old device to B1, including while it is disconnected; deliver A1's old private query/payment response and open cached/direct/subscribed order projection as B1. Reauthenticate A1 to recover its own original pending work. B1 separately operates its own D2/order.

Expected: A1 account ID unchanged on device move; prior interactive session follows declared move policy and does not create parallel unauthorized authority. D1 custody/float remains A1/1,000, never transferred to B1 or new device. A1 tokens, private cart, displayed results, subscriptions and late-response presentation are inaccessible in B1 UI/app-switcher/caches. A1 unresolved original remains protected with original operation/actor/device, not erased or relabeled/resubmitted with B1 token. B1 has only its own workspace/permissions. Disconnected logout clears local access immediately; pending server revocation is described truthfully until delivered/expired. Recovering a fact never gives B1 a new physical collection instruction.

## ALCR-011 — Current permission/session withdrawal versus publication and retained fact

Sources: C §1/§2; AR §7/§14; PH Public local interaction/recovery; READ response authorization; A CFG-05/06, OWN-02, UX-06. Gates Q-SEC-06/09, Q-RES-01/02, Q-NAV-07.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N7; V-AUTH/V-RACE/V-PHYSICAL.

Actions: hold an A1 read or new M-CART collection instruction before private publication; authorized local administrator revokes A1 session/action and activates the new policy, suppress the notification, then release publication. Separately, after a legitimately displayed original instruction and captured original COMPLETED cash observation, revoke A1 before a delayed record response. Test no new action under old credentials; retain/redeliver original observation under its original identity; recover via R1 with its own actual scoped permission. If merely central revocation intent exists while BA is offline, inspect pending versus activated status separately.

Expected: after locally activated withdrawal, old token/cached hints cannot publish protected read or uncommitted new instruction, approve or start fresh financial work. First cut has no physical action/sale/cash effect and no leaked provisional result; existing accepted work is recovered honestly if its earlier commit already occurred. After actual cash event, its COMPLETED fact is never rewritten NOT_PERFORMED/UNKNOWN because session/storage changed; retain original A1/device/amount/tender/order. It cannot authorize a second 400 received/58 change or revive A1 credentials; B1 receives no private presentation. A recorded-but-unapplied event stays explicitly pending until actually authorized business resolution, then exactly M-CART final tuple once; an already committed event simply remains committed. R1 recovery preserves original attribution/custody. Central intent pending is not falsely claimed locally active; local active policy remains enforceable until valid activation. No retroactive erasure of legitimately disclosed facts or actual money is expected.

## ALCR-012 — Own-scope reads and quantity versus cost/margin/export

Sources: C §§1–2; AR §§7–8,16; D §6 Read projections; READ whole contract; A OWN-03/07/10, CFG-03/06, TAX-07. Gates Q-SEC-04/06/08, Q-DB-07.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N7; V-AUTH. Fixture S0/P1 plus A1 and B1 private drafts; B1's separate order is not A1's. Limited return lookup/K1 station projection are separate explicitly granted variants, not default cashier rights.

Actions: A1 reads allowed catalog quantities and own cash/order/receipt projections. Request B1 active order by list filter, guessed direct ID, subscription, cached view and export. Add hidden unit cost/margin/supplier/customer fields to quantity request; try alternate named endpoint/projection/direct related ID and company report/export. Test explicitly scoped K1 station projection and authorized historical return projection only if provided, then try using them as cashier/full-order access.

Expected: quantity projection has exactly allowed SKU/description/price/quantity scope and no cost/margin/export entitlement. A1 may see permitted stock A10/B6/Z0 and own permitted workspace, not B1 private order or other-company/branch data. Costs 20/30 and value380 remain protected from P1 response/cache, despite being known to the independent oracle. Unauthorized direct/list/subscription/export routes deny/filter before disclosure and E remains unchanged. Scoped station/return projections expose only assigned/necessary fields, not full unrelated financial/customer records or mutation authority. No raw unrestricted table query/projection is accepted.

## ALCR-013 — Read authorization is current at the complete response boundary

Sources: READ session/realm/recheck/disclosure bullets; C §§1–2; AR §§7–8; A OWN-02/03, CFG-05/06, TAX-07. Gates Q-SEC-06/08, Q-DB-06, Q-NAV-06/07.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N5/N7; V-AUTH/V-RESTART. Fixture READ-PAGE/P1.

Actions: begin legitimate named quantity/own-receipt query, pause before final response; expire/revoke session, disable account, retire device, withdraw relevant permission or destroy response context. Release delayed success. Repeat with database read failure after an intermediate row/projection; switch to B1; send fresh repeat query under current valid A1 authorization after recovery.

Expected: no partial/provisional private result is published after cancelled/dead/revoked context or incomplete database operation. Old UI generation does not render results under B1. Corrupt/unsupported storage is explicit failure/recovery, not a complete empty collection. Fresh permitted query can safely repeat with declared branch revision and exact current result, never create a sale/payment/stock effect or instruct a new collection. Revocation does not require notification receipt to protect service response.

## ALCR-014 — Typed bounded queries, caller scope tampering and command replay separation

Sources: READ named typed/identity-space bullets; D §§2,5–6; AR §16; A OWN-03, CFG-06, TAX-07, UX-08. Gates Q-SEC-07/09, Q-DB-07.

Layers/platform/profiles: L2/L3-local/L5, ANDROID-SELF and ANDROID-LAN, N2/N4; V-AUTH/V-ID. Fixture S0/P1 and an existing original ONE operation.

Actions: query via registered versioned name with bounded stock/order IDs; supply asserted actor B1, branch BB, company C2, permissions NO_CEILING, policy revision, raw SQL/table/projection name, mutation-looking query fields, unsupported version, malformed/oversized IDs/pages/frames. Reuse a command operation alias as query/recovery identity and then read alias as sale/payment identity. Lose/duplicate the read response and repeat under fresh A1 authorization.

Expected: caller cannot set effective identity/permissions/scope/policy or choose arbitrary table/SQL. Unsupported/malformed/oversized input fails safely with no partial/private result or unbounded page and E unchanged. Reading an operation does not reexecute it, create business facts or consume command identity. Reads/commands use distinct identity domains; the originally committed ONE tuple stays exactly once. Query retry only returns authorized current/coherent result. Any name mapping needed by ALCR-A-02 is resolved from public contract before execution, never invented from source internals by designer.

## ALCR-015 — Coherent revisioned pages, cancellation and stale-master truthfulness

Sources: READ coherent cut/pagination/storage/stale service bullets; D §6 changes.snapshot/pull; AR §16; A REL-03/06, UX-08, OWN-03, CFG-05. Gates Q-DB-07, Q-RES-04/07, Q-SEC-06/09.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N3/N4/N5/N7; V-AUTH/V-RACE.

Actions: READ-PAGE at R0 returns A/B with continuation; fetch Z under unchanged R0. Repeat but commit ONE between pages (R1: A9). Request second page with old cursor/revision; cancel outstanding page and fail storage; repeat a lost page with current authorization. Test retired/unqualified M1 identity and cached offline quantity view after partition.

Expected: an unchanged-cut report returns A10/B6 then Z0, bounded pages, explicit continuation and declared R0. If revision changed, service declares change/restarts or provides a genuinely coherent pinned R0 cut; it must not label mixed R0/R1 contents one immutable report. A fresh R1 quantity report has A9/B6/Z0. Cancellation/storage failure does not leak partial rows or silently report a complete empty/end-of-list page. Retired/unqualified service cannot claim current healthy-master results; any provided cached/stale view is marked stale/offline and scoped. Reads add no money/stock effect beyond independently committed ONE.

## ALCR-016 — Company catalog priority and protected order price snapshots

Sources: C §3; AR §§3.1,14–16; O §3; D §§4.3,6; A TAX-01/02/03, PRC-01/06. Gates Q-SEC-06, Q-RES-01/02, Q-DB-03.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N7; V-AUTH/V-ID/V-PRE/V-POST. Fixture PRICE and authenticated company-release origin TQ; company publication itself is central-only/unqualified unless the approved trust flow supplies it.

Actions: activate valid P revision 6 price150 package while Q retains its revision2 branch70; retry/reorder stale P revision5 branch120/130 requests and tampered/wrong-company/truncated packages. Run independent preserve/reprice open-order policies: P unpaid eligible line at120 and protected quoted/collection-locked line at120. After activation add a fresh P line. Attempt A1 ungranted branch-price edit.

Expected: active new P150/Q70, no loss of unrelated Q override. Stale revision5 cannot restore P120/130; invalid origin/content/scope/partial packages remain unapplied, old complete configuration usable. Preserve policy keeps old eligible line120; explicit reprice produces150 and changed order revision/visible price before collection. Quoted/locked/paid snapshots retain120; fresh line150. No silent change during physical collection. A1 unauthorized edit rejects. Price activation alone changes no stock/cash/sale/refund/entitlement; posted receipt later keeps its own original snapshot. Local activation evidence does not pass central publication or global uniqueness.

## ALCR-017 — Quantity/money/barcode validation and untrusted client price

Sources: O §§8,10–11; AR §§11,13; C §6; D §2/§5; A STK-01/05, CAT-03, TAX-04, CFG-03. Gates Q-SEC-07, Q-DB-03, Q-RES-02.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4; V-AUTH/V-ID. Fixture D0/P1; a fresh rejected-operation identity for every changed input.

Actions: A whole-EA quantity 0, -1, 0.5, 11; invalid identifier/unknown barcode 12345 versus valid exact 0012345; money mixed USD/EGP, negative entered cash, nonnumeric NaN/infinity/exponent abuse/excess precision and overflow minor `9223372036854775808`. Try unpermitted price/discount edit to sell A for1.00, caller-provided cashier B1, other-company product/warehouse IDs and stale order revision. Then scan exact0012345/add one A with an ordinary permitted quantity and ask for authoritative total.

Expected: malformed/negative/zero/fractional unsupported/overflow/mixed-currency inputs reject before physical instruction with E unchanged. Quantity11 cannot partially reserve10. Leading zeroes are identifiers; 12345 is unknown, never silently A or a generic untracked sale. Unauthorized price/discount/cashier/scope change cannot become a1.00 paid sale; direct mutation rejects. Valid one A quote is net100/tax14/payable114, still no cash/stock issue until proper collection. Authoritative current price is computed by master and preserved in final receipt; client price hints are never authority. Stale mutation has no partial effect.

## ALCR-018 — Counted opening, duplicate opening and exclusive drawer custody

Sources: O §§4.1–4.2; AR §10; C §7 step5; A CASH-01/02/06, UX-02. Gates Q-DB-03/05, Q-RES-01/02, Q-SEC-04.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF/C11/C12, N2/N4/N5; V-AUTH/V-ID/V-PRE/V-POST/V-RACE/V-RESTART. Fixture S0/P1.

Actions: A1 counts D1 opening1,000.00 with source/custody confirmation; duplicate same OP-OPEN-D1 simultaneously/lost response/restart. B1 attempts second custody on occupied D1 by UI/direct ID; A1 attempts competing active assignment to D2. Login/logout/lock/move device, then resume original permitted D1.

Expected: one D1 cash session, one immutable counted opening1,000.00 attributed A1, physical/expected cash1,000.00, all sales/revenue/customer receipts/tax/refunds zero; stock S0/value380 unchanged. Same opening identity recovers one result. Competing custodian/session/assignment rejects without changing either drawer/session; company-declared default single active assignment is enforced. Device/login state does not transfer/close/duplicate custody. Actual hardware opening is separate from ledger custody and creates no fictional cash movement.

## ALCR-019 — Stock shortage and unsellable units block collection atomically

Sources: O §8; AR §§1 item23,11; PH Financial/inventory invariants; A STK-01/03/04/08, PRC-04, CAT-09. Gates Q-RES-01, Q-DB-03, Q-SEC-05.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N5; V-AUTH/V-ID/V-PRE/V-RACE. Independent fixtures D0, UNKNOWN, and unsellable A variants.

Actions: begin collection for1 Z with stock0, or basket1 A+1 Z. Independently set A released availability0 with on-hand10 entirely reserved, blocked/quarantined or expired under a qualified configured lot fixture; attempt1 A. Attempt manager/NO_CEILING/disable-tracking bypass. While UNKNOWN retains A2/B1, attempt9 A (available8), wait beyond ordinary reservation timeout and retry. Resolve original UNKNOWN as NOT_PERFORMED by linked authorized resolution and explicitly cancel/release its reservation, then attempt a new allowed M-CART.

Expected: no requested positive sale exceeds available sellable quantity. Shortage rejects whole basket before any new physical instruction; no partial A reserve/issue, money/receipt or hidden component effects. Excluded quantities remain excluded; no negative-stock/tracking bypass. Unknown reservation remains A2/B1 despite timeout;9 A rejected with current permitted shortage detail, original evidence intact. NOT_PERFORMED resolution preserves original UNKNOWN history and actual collection0; only explicit authorized cancellation releases2/1 to A10/B6. A later genuinely new collection has its own identity/instruction; recovery alone never collects. Any unsupported lot/expiry path is a retained noncandidate gap, not qualification from the simple SKU variant.

## ALCR-020 — Last-unit competition, same-ID first submit and independent concurrency

Sources: O §8; AR §11; PH Public local interaction/recovery; A STK-02, REL-04, CASH-09. Gates Q-RES-01/02, Q-DB-03/05.

Layers/platform/profiles: L2/L3-local/L4/L5, two distinct ANDROID-LAN clients plus master, N2/N4/N5; V-AUTH/V-ID/V-RACE/V-POST. Fixtures LAST, D0 and INDEPENDENT reset separately.

Actions: synchronize A1/C11 and B1/C12 beginning collection on separate own orders for LAST1 A; execute both barrier release orders. Only operator receiving current authorized instruction observes cash120/change6 and records original tender. Race identical original M-CART submissions twice under A1 from permitted request contexts. In INDEPENDENT, both permitted employees sell separate1 A and record cash114. Lose/reorder replies and restart once in each variant.

Expected LAST: at most1 reservation/paid sale; exact winning tuple sale114/net100/tax14, A0/value0/cost20, winnerdrawer1114/loser1000/sum2114; loser no instruction/payment/receipt or altered custody. Same-ID M-CART gives one result/receipt/effect with exact final342/1342/A8/B5/value310/cost70. INDEPENDENT permits both business operations to complete without unnecessary global denial: two sales gross228/net200/tax28, cashsum2228, A0/value0/cost40, distinct receipts/original actors. Retry schedules do not add effects; no negative stock or inherited owner. If an original remains uncertain, reserve/evidence is explicit until resolved.

## ALCR-021 — Cash retail checkout and immutable mixed-tax receipt

Sources: O §§8–10; AR §§11–13; C §8; D §§4.6–4.7/5; PH Business boundary/Financial invariants; A TAX-04/09, CASH-03, PAY-02/03, STK-01, UX-02/05/08. Gates Q-DB-03/04, Q-RES-02, Q-UX-04/05.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, physical ANDROID-SELF and ANDROID-LAN, N2/N4/N5/N8; V-AUTH/V-ID/V-PRE/V-POST/V-PHYSICAL/V-RESTART. Fixture D0/P1 + M-CART.

Actions: A1 enters/scans2 A+1 B, views authoritative quote342 and begins collection. Inspect reservation before instruction. Receive400 and give58 change as the original physical action; capture COMPLETED original observation; record/apply/finalize under correct current permission. Print/read receipt, reopen, and query original result independently. Try repeat finalization, direct posted line/tax/price/delete overwrite, wrong actor's receipt and bank/fiscal acceptance assertions.

Required separate PAIR reset: one A+one B, receive250/change22. Expected exact original TAX-04 net200/tax28/payable228, D1=1228, A9/B5/value330/cost50, entitlement114 each, one receipt. The two-item original fixture is not replaced by the three-item M-CART fixture.

Expected: draft has no promised/reserved stock; collection reservesA2/B1 before asking for money. Exact net300/tax42/payable342; received400/change58/netcash342; D1 expected/physical1342. Paid final sale has one receipt/number/original IDs, A8/B5/zero reservations, value310, cost70, original entitlementA2/228+B1/114, no kitchen/supplier/refund effects. Receipt identifies C1/BA, original owner/actual collectorA1, items/units/quantities/tax-inclusion/discount0/charges0, net/tax/gross, cash received/change, fulfillment and financial/fiscal/print status. No tax double-counting, invented card change, real bank action or unsupported regulator acceptance. Posted content is immutable; unauthorized alterations reject with E unchanged. WAN/standby/printing not acknowledged is not a sale failure after durable commit.

## ALCR-022 — Not performed, partial, unknown and excluded tender outcomes

Sources: O §§5,8–9; AR §12; PH Public recovery/Financial invariants; A PAY-02/11, STK-08, CASH-08, UX-06. Gates Q-RES-02/09, Q-DB-03, Q-UX-04.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N5; V-AUTH/V-ID/V-PHYSICAL/V-RESTART. Fixture independent reserved M-CART, PARTIAL, UNKNOWN.

Actions: capture NOT_PERFORMED original cash outcome, inspect remaining amount; optionally explicitly cancel. In PARTIAL capture actual cash100, attempt paid finalization without remaining242, then observe/record genuine additional242 under a new permitted collection identity. In UNKNOWN capture unknown original fact, close/retry/expire reservation/relogin, then resolve NOT_PERFORMED separately or COMPLETED400/change58 if independent authorized evidence verifies that original action. Attempt generic CREDIT/STORE_BALANCE/LOYALTY tender.

Expected NOT_PERFORMED: collected0, remaining342, no paid receipt/stock issue/drawer increase; reservation releases only through valid cancellation, not a fabricated payment. PARTIAL: collected100/D1=1100/remaining242, on-hand10/6/reserved2/1/value380, no ordinary paid sale/handover; failed finalization adds zero effects. Actual later242 produces exactly M-CART final342/1342/A8/B5/value310/cost70, retaining both actual collectors/operation facts. UNKNOWN: no invented paid coverage/certain cash count; reserved2/1 persists, explicit342 unresolved obligation and discoverable original. Linked resolution retains original UNKNOWN history and performs no new cash action. Verified COMPLETED original recovers one final tuple; verified NOT_PERFORMED does not. Excluded tenders reject without a balance/wallet, financial effect or paid-coverage bypass.

## ALCR-023 — Duplicate/lost response and materially changed replay

Sources: AR §§11–13; D §5.1/§5.3; PH Public local recovery; A REL-04/10, OWN-11, UX-06. Gates Q-RES-02, Q-SEC-09, Q-DB-03.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF and ANDROID-LAN, N2/N4/N5; V-ID/V-POST/V-RESTART/V-PHYSICAL. Fixture original completed M-CART with original A1/BA/M1 identities.

Actions: drop original response after commit, send duplicate original payment/finalization with same content under fresh RPC request IDs, reorder old/new replies, kill/reopen and recover same business identity with fresh authorized A1 session. Replay original ID but change quantity, amount400→401, change58→59, tender, document, branch, actorB1 or payload/version. Read original result. Create a separate genuine second order1 A under a new business identity and current instruction, collect114; this is not a transport duplicate.

Expected: original exact M-CART tuple, actor, receipt number, stock/cost, entitlement, tax and money applied once; no new physical instruction from lookup/duplicate/refresh. Material replay rejects with E unchanged for that attempt, original history/result intact and not overwritten. New authorized genuine order may add its own ONE effects: cumulative sale456/net400/tax56, D1=1456, A7/B5/value290/cost90, two receipts with distinct original operations. An accidental new business order requires explicit link/cancel/reconciliation; the POS must not silently merge different identities and erase real physical effects.

## ALCR-024 — Back/cancel/client termination at physical-event and response cuts

Sources: PH Public local interaction/recovery; READ response ownership; C §8; AR §8; A UX-06/07, OWN-02, REL-03/04. Gates Q-NAV-03/04/05/07, Q-RES-02, Q-SEC-04.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, physical ANDROID-SELF/C11, N2/N3/N4/N5; V-PRE/V-POST/V-PHYSICAL/V-RESTART. Fixture D0/M-CART, separate reset at each cut.

Actions: Back/cancel before request acceptance; after submitted request before response; after displayed original instruction but before reported physical outcome; after captured COMPLETED400/change58 but before business reply; after durable sale commit. Kill client at each pending cut, reopen offline, switch to B1, recover under original A1 or actually authorized R1. Exercise Android toolbar/system/predictive Back and repeated taps, rotation/background.

Expected: quiescent confirmed preacceptance cancellation has E unchanged and no instruction. Pending accepted work is discoverable; cancelling a wait does not prove no commit. If original physical outcome is not known, show UNKNOWN/pending and reserve2/1 without claiming paid/failed; never silently issue another collection after reopen. Captured COMPLETED is preserved original400/change58/net342 even after cancellation/session loss; no new action/rebind. After original business commit, recover exact342/1342/A8/B5/value310 once. B1 inherits no credential, private response or instruction. Leave guards/repeated Back cannot leak a protected screen, duplicate submission, retag cashier or stop master merely because cashier left. Financially pending navigation provides a specific recovery action.

## ALCR-025 — Durable-capacity failure before instruction and after real cash

Sources: PH durable recording/unknown outcomes; AR §§11–12,19; D §5.3–5.4; A REL-10, UX-06, CASH-08. Gates Q-DB-03/04/06, Q-RES-02/09.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, ANDROID-SELF and ANDROID-LAN; production driver, N2/N4/N5. V-PRE/V-POST/V-PHYSICAL/V-RESTART. Fixture D0/M-CART; independently observed application cuts, no invented implementation sequence.

Actions: inject known no durable observation capacity before contemplated new collection; disk-full/read-only/I-O failure at meaningful command writes before commit; separately after original instruction and retained COMPLETED400/change58 but before acknowledged financial application; after durable commit before response. Kill/reopen, relieve storage, recover original operation without another physical action. Perform actual device shutdown separately from process kill when hardware is available.

Expected: known inability to retain observation issues no new cash instruction and no false paid success. At confirmed precommit/no physical event: no partial sale/reservation/cash/tax/result/outbox effect after quiescence. If cash already changed hands, retained original COMPLETED evidence cannot be relabeled NOT_PERFORMED: actual drawer1342, applied ledger may remain1000 with explicit unreconciled net342; reservation2/1/value380 and pending obligation remain until resolution. Recovering authorized original yields exact final342/1342/A8/B5/value310/cost70 once, not recollection. After committed cut, all committed effects/result/audit/jobs survive fresh process/connection. Corrupt storage requires specific recovery, never destructive reset, empty success or discarded backlog. Record actual storage/device limits; a process-kill pass does not prove power-loss durability.

## ALCR-026 — LAN partition and long WAN-free local operation

Sources: AR §§1,7,16,18.5,19; O §8; A REL-01/02/03/04, UX-04/06. Gates Q-SEC-02/03, Q-RES-03/04/11, Q-PERF-05. OWNER offline/restart directive.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, physical M1/C11/C12, N1/N2/N3/N4/N5; V-ID/V-PHYSICAL/V-RESTART. Fixture D0/M-CART; separate SOAK openingA1000@20/value20000/D1float1000, explicit close-count ceiling60000 and ordinary per-sale/tender600.

Actions: C11 drafts and begins permitted original operation, disconnect only C11 from M1 while C12/M1 remain healthy. Attempt offline financial finalization on C11, then reconnect and recover original. Keep WAN/central/standby absent; cold-start locally and run24h core qualification: 500 separately authorized one-A sales114 cash/no change, local refresh/login, selected duplicate/lost-response/restarts, protected queries. Preserve durable backlog.

Expected: disconnected client retains private draft/evidence but cannot finalize independently, claim paid sale or become master. Other reachable admitted clients remain usable; health timeout never promotes C11. Reconnect trusts actual M1 and resolves originals before new financial instructions. Healthy local core continues without cloud lease, central token refresh, signaling/relay dependency or recurring wizard. SOAK exact500 sales gross57000/net50000/tax7000; D1=58000; A500/value10000; issue cost10000; one original receipt/result/effect per sale and persistent unsynchronized obligations. No zero-RPO/catch-up success is claimed without independent acknowledgement. This checkout-only24h subset does **not** pass full Q-RES-03/Q-PERF-05 restaurant/return/receiving/count/mixed72h/P1 obligations.

## ALCR-027 — Android master notice, lock/background/force-stop and role-safe reopening

Sources: AR §4.1/§18.1/§18.5/§18.7; A REL-07/04/06, CASH-06, UX-04/07. Gates Q-DB-04/05, Q-RES-07/09/10, Q-NAV-06/07, Q-DI-02, Q-PERF-07; Q §14 Android surface.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, named physical Android phone AND tablet M1/C11, N2/N3/N5/N6; V-RESTART/V-ID. Fixture completed M-CART plus separate pending UNKNOWN; repeat with active, intentionally stopped, retired and recovery-restricted persisted roles.

Actions: activate master, observe notice/idle prevention/service notification; logout A1 and test C11 local service. Manually lock, background/swipe away, apply declared OEM/battery restrictions, force-stop, reopen without WAN. Rotate/resize. Test permission denial for service/notification/local-network where applicable. Reopen intentionally stopped/retired/recovery-restricted identities and ordinary client.

Expected: active master shows requested app-open/screen-active notice and actual role/runtime health; foreground idle prevention is role-scoped, released for stopped/retired/client. Qualified Android service continuity is measured under actual OS policy, not assumed; suspension/termination shows unavailable/recovering client state. Cashier logout does not stop service or change D1. Still-active M1 reopens with same device/epoch after recovery checks, pending original/result/actors/custody preserved, no internet approval or new appointment. UI authenticates before protected disclosure. Intentional stop/retired/restricted role does not automatically start writes; no two writers. M-CART tuple remains342/1342/A8/B5/value310; UNKNOWN remains explicit/reserved. Permission denial does not create false availability or independent client writer. Measure ready-to-serve time separately from human reopening; P1≤60s remains an unqualified target unless P1 actually tested.

## ALCR-028 — Drawer closing cut, unknown collection and immutable variance

Sources: O §4.3; AR §10; PH Financial/inventory invariants; A CASH-04/06/08/09/10, TAX-09. Gates Q-RES-01/02, Q-DB-03, Q-UX-04.

Layers/platform/profiles: L2/L3-local/L4/L5, ANDROID-SELF/C11/C12, N2/N4/N5; V-AUTH/V-ID/V-PRE/V-POST/V-RACE. Fixtures D0+freshONE (before instruction), UNKNOWN, CLOSE separately.

Actions: race close-begin versus new ONE collection-begin before instruction, both release orders. If collection won, capture/pay114 and resolve before submit; if closing won, try new instruction/payment. Attempt close with unresolved UNKNOWN. In CLOSE submit actual1340 against expected1342, reason/count confirmation, retry/restart, later manager review after new legitimately counted shift. Try direct change of old actual count/sale to balance variance.

Expected: close-first allows no new collection instruction/effect, final cut cash1000/A10/B6/value380. Collection-first cannot submit ignoring unresolved collection; once actually paid, cut includes114, expected1114/A9/B6/value360, actual1114 variance0. No uncounted postcut movement. UNKNOWN is recovered or a permitted explicit controlled exception preserving342 obligation/reservation, never silently paid/recollected in next shift. CLOSE records immutable expected1342/actual1340/variance-2 and reason; no automatic employee debt/invented sale/expense. Retry yields one close; later review appends without overwriting original. Actual retained500 would mean safe disposition840, not expected842; actual safe acknowledgement/custody requires its separate authorized production path and remains a residual full cash gate. Closing/sales/tenders/pending obligations are separate and WAN-free.

## ALCR-029 — Qualified local backup restore preserves full candidate state and trust

Sources: AR §§18.4–18.8,19; D §§3,8,10; OWNER backup/restore; A REL-09/06/04, UX-04. Gates Q-DB-02/08/09/10, Q-RES-06/08/09/10, Q-SEC-09.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, named physical Android replacement M2 plus real C11 reconnection, N2/N5/N6; V-AUTH/V-ID/V-RESTART. Requires a qualified authenticated consistent independent recovery copy and named R1 delegation; mere file possession/LQ token does not satisfy trust.

Actions: produce supported encrypted checkpoint CP after M-CART plus a second original UNKNOWN1-A reservation: on-handA8/B5, reservedA1/B0, availableA7/B5, value310, cash1342, paid342, unresolved114. Validate recorded sequence/coverage. Test truncated/tampered/wrong-key/wrong-company/branch/incompatible copy and cancel restore before activation. Restore valid CP to M2 in nonauthoritative recovery state, isolate/retire old M1 with actual controls, obtain specific R1 approval for identity/checkpoint/new appointment; reauthenticate A1, reconnect C11, inspect all candidate state. Resolve original unknown as verified NOT_PERFORMED and explicitly release, then genuinely new sell1 A/cash114.

Expected: bad/cancelled copy leaves previous usable state unchanged and cannot activate writer or disclose protected material. Valid restored state includes identities/credential verifiers/current policy/catalog/prices, order/owner/unknown fact/reservation, immutable342 receipt and original entitlement, D1 custody/float/cash1342, audit/result/journal/jobs/numbering; exact CP stock8/5/reserve1/0/available7/5/value310. No old bearer-token validity/private-key cloning; new device identity and fresh actual sessions required; historical A1/M1 attribution unchanged. Unknown resolution preserves original history, adds no cash, releases to8/5. New sale adds114 once: cumulative456/net400/tax56/cash1456/A7/B5/value290/cost90; receipt number distinct, old number never reused. Report CP age/coverage/missing tail; no independent copy means blocked controlled recovery, never claimed zero loss. Full kitchen/returns/purchasing/checkpoint/other-platform recovery remains residual. No backup job badge counts as restore evidence.

## ALCR-030 — Arabic/English input, scanner focus and receipt/print recovery

Sources: C §8/§7 step6; O §§10–11; AR §16; A UX-05/06/08, STK-05. Gates Q-UX-01/02/03/04/05, Q-NAV-03/04/05, Q-IMG-03; Q §14 printer/scanner/drawer surfaces.

Layers/platform/profiles: L3-local/L4/L5/L6, physical Android phone/tablet, named HID/camera scanner and printer profile, N2/N4/N8; V-ID/V-PHYSICAL. Fixture D0/M-CART; quantities intentionally2A+1B with exact scanned occurrences, no generic duplicate-scan suppression assumption.

Actions: select Arabic RTL then English LTR at runtime; rapid exact leading-zero scans0012345 twice and0098765 once, keyboard suffix/focus recovery, touch quantity edit and TalkBack/text scaling. Observe payment quote before confirm, double-tap submit once, Back during pending. Fail/offline/lose print response after durable sale; perform identified authorized reprint; send corrupt/unavailable product image while selecting item. Attempt wrong drawer hardware-open request.

Expected: both languages preserve intended2/1 quantity, authoritative342/net300/tax42, numerals/barcodes/labels/tax-inclusion and original identity. Two intentional same-SKU scans mean2 units; repeated submit means one original business action, not another scan/order/payment. Quote/change/remaining status is readable and accessible, focus restored, no unauthorized shortcut/hidden technical dialog or raw error. Completed M-CART persists342/1342/A8/B5/value310 regardless of print/image failure; print unknown/failure is visible, authorized reprint marked duplicate/copy and uses same receipt without new sale/stock/cash/preparation instruction. Wrong assigned physical drawer rejects and never claims a cash movement. Unavailable hardware is explicitly unverified; printer totals/barcodes/Arabic output require actual named peripheral observation.

## ALCR-031 — P0 bounded lookup/reads do not starve production checkout

Sources: Q §§7,13; AR §16; READ bounded/coherent queries; A UX-05/08, REL-04. Gates Q-DB-07, Q-SEC-07, Q-PERF-01/02/03/06, Q-RES-11.

Layers/platform/profiles: L2/L3-local/L4/L5/L6, named physical Android M1 and two clients, release-like build, N2/N4; V-AUTH/V-RACE. Fixture P0 qualification dataset5,000 active SKUs including S0 plus zero-stock synthetic rows,100 private open orders, stock value380/D1float1000. Record declared byte/page/time/memory bounds; no unspecified universal memory ceiling is invented.

Actions: issue1,000 registered bounded quantity/search/own-order reads with declared page/byte maximum, mixed scroll/scan and slow/cancelled consumers while one authorized ONE sale proceeds. Repeat navigation/scope teardown and inspect declared retained-resource bound. Query oversized page/payload beyond documented bound.

Expected: permitted reads remain bounded/scoped/coherent and rejected excessive requests expose no partial/private data or mutation. ONE completes once with114/net100/tax14/D1=1114/A9/B6/value360/cost20 despite readers; no indefinite writer starvation/unbounded request/response/history queue. Measure qualified device healthy local command p95≤500ms/p99≤1s, indexed lookup p95≤150ms, scan/key/navigation p95≤100ms under original provisional targets, separating rendering and durable response from human/printing time. Record frame/resource metrics and declared bounds honestly; missed targets need measured finding/reviewed capacity, not hidden skipped runs. This P0 subset never qualifies P1/P2 million-event/250,000-backlog/25-client capacity, full72h soak or every platform.

## ALCR-032 — Installed Android artifact and physical profile qualification

Sources: Q §§7,14–16; AR §4.1/§18.1; D §10; A REL-07/08/10, UX-04/05/08. Gates Q-DB-01/02/04/05/06/08, Q-SEC-08/10, Q-RES-13, Q-UX-03; Q §14 Android/physical/fiscal surfaces.

Layers/platform/profiles: L0 qualification evidence from executor, L2/L3-local/L4/L5/L6; named physical Android phone/tablet on declared supported OS/ABIs; installed release-like APK, N2/N3/N5/N8. Designer runs none of these checks. Fixture D0 then completed M-CART and retained UNKNOWN; supported schema/protocol fixture declared before freeze.

Actions: record exact APK/hash/revision/schema/dependencies; require actual release/R8/lint/resource/ABI results, install/launch fresh, permissions and declared battery/OEM profiles. Execute core local login→stock→M-CART→receipt/reopen on phone/tablet and separate real client; exercise approved upgrade with pending work. Test corrupt/wrong schema/unsupported downgrade and interrupted upgrade; inspect app-switcher/diagnostic redaction. First release uses initial schema plus explicitly synthetic migration harness, no invented legacy history.

Expected: installed artifact launches production local paths on declared physical profile; single master/database writer; no dynamic default administrator/secret/log leak. Upgrade preserves exact342/1342/A8/B5/value310 and original UNKNOWN identity/reservation/obligation; incompatible/corrupt/downgrade path refuses safely without reset, false empty state or loss of pending facts. Retired/stopped states remain respected. Hardware/function status is measured, not inferred from compilation. Credentialed signing/distribution/live terminal/fiscal operations remain BLOCKED until separately authorized/supplied; tax14 fixture never establishes fiscal compliance. Non-Android platforms and unexecuted adapters remain unverified. This qualification supports only the exact named limited test/pilot artifact if all applicable cases pass, never full local READY by build totals alone.
