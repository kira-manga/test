# Requirement crosswalk — editable menu quantity two v1

Status: **FROZEN / NOT_RUN**. Citations use exact lines of the hashed inputs in
`source-manifest.json`. Original scenario/gate links are focused and additive;
no linked original scenario or gate is claimed complete.

| Key | Requirements input |
| --- | --- |
| OWNER | `qa/pos/requirements/OWNER-DIRECTIVE.md` |
| OPER | `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md` |
| ACCEPT | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md` |
| BLUEPRINT | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` |
| POLICY | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md` |
| ARCH | `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md` |
| QUALITY | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md` |
| SFC-CASE | Assigned `qa/pos/freezes/shared-food-source-continuity-v1/cases.md` |
| SFC-FIX | Assigned `qa/pos/freezes/shared-food-source-continuity-v1/fixtures.json` |

SFC is an assigned frozen behavioral refinement, not an implementation input.
Its indirectly referenced SESSION/FOOD contracts are not independent inputs to
this v1 and establish no current schemas here. Blueprint entity/procedure names
are original requirements candidates, not asserted current tables/requests.

| Stable requirement | Exact requirement/scenario/gate references | Firm observable oracle | Cases (`FQ-V1-`) |
| --- | --- | --- | --- |
| FQ-V1-R01 — editable commercial quantity | OPER §11:268–269; BLUEPRINT §4.4:140–141; SFC-CASE:79–101; SFC-FIX:309–324; ACCEPT UX-05:210; QUALITY Q-UX-04/05:258–259 | One selected menu input saves one quantity-`2` commercial line, original IDs and both exact line notes, `22000`. A doubled quantity-`1` price or two quantity-`1` commercial lines fails the assigned fixture. Opening/refreshing submits nothing. | 01 |
| FQ-V1-R02 — input is not authority | OPER §5:124; POLICY §1:21–25; ARCH §7:216–222; SFC-CASE:8–32,79–101,145–153; ACCEPT CFG-02/05:147/150; QUALITY Q-SEC-05/06:191–192 | Current locally activated permission/source and fresh explicit confirmation are required. Eligible same-A/device/branch continuation preserves original compatible input; successful renewal has durable lineage, rotated issuance/credentials and unchanged deadline. Old confirm/late response cannot authorize fresh work. | 01–03 |
| FQ-V1-R03 — current proposal versus original quote | OPER §3:42–50; POLICY §3:41–47; ARCH §15:394–405; SFC-CASE:145–153,256; SFC-FIX:262–359,626–634; ACCEPT TAX-03:119 / PRC-01:159 | New uncommitted quantity two: original unit/total `11000/22000`, freshly compatible unit/total `14000/28000`, zero tax/discount/charges. Changed current source cannot rewrite a committed `22000` original quote. | 01,02,04 |
| FQ-V1-R04 — identity, scope and stale rejection | OPER §2:26–34; POLICY §6:119; ARCH §8:228–241 / §15:405; SFC-CASE:163–218; ACCEPT OWN-01/02/03:30–32, TAX-07:123, CFG-05:150; QUALITY Q-SEC-04/06:190/192 | No equal-label substitution, cheese omission, cross-source/principal input migration, protected leakage or stale-version mutation. Reject attempted protected work without business deltas. Optional inaccessible unstaged restoration is not an invented oracle. | 03 |
| FQ-V1-R05 — original-operation recovery | BLUEPRINT §2.1:32 / §§5.1–5.3:272–297; OPER §5:124; SFC-CASE:246–270; SFC-FIX:575–597; ACCEPT KIT-02:47, REL-03/04:133–134, UX-06:211; QUALITY Q-RES-02/04:207/209 | Stable original body/ID/actor/history; matching duplicate returns one original result/effect, changed semantic payload/actor rejects. No refresh/navigation auto-resend. Save recovery is one original quantity-`2` line at `22000`; send recovery preserves issue/task identities. | 04,05 and shared expansions |
| FQ-V1-R06 — exact atomic send and no checkout reissue | OPER §6.1:134–138; BLUEPRINT §4.4:140–146; ACCEPT KIT-01/02/12:46–47/57; QUALITY §2:32–34 / §6:138–140 | Two burger quantities produce two durable portion tasks in the basic one-station fixture and one set of exact issue effects. Original recipe total `2/300 g/2`, value `600`; current recipe `2/320 g/2`, value `620`. Later actual collection adds no ingredient issue. | 05,06,10 |
| FQ-V1-R07 — partial quantity and rejection conservation | OPER §5:116–124 / §6.1:134–136; BLUEPRINT §2.1:36–44 / §4.4:140–146; ACCEPT STK-03:68 / KIT-05:50; QUALITY §5:116–125 | Selected partial `1 + 1` never exceeds original requested `2` or duplicates old preparation. Zero/negative/excess/short selected batch rejects without hidden issue; explicit smaller batch may succeed. Quantity precision is SKU-declared, not a food-wide integer rule. | 06–09 |
| FQ-V1-R08 — original verified reversal | OPER §1:17 / §6.2:144–150; BLUEPRINT §4.4:145–146 / §4.5:170–172; ACCEPT KIT-03/07/09/14:48/52/54/59; QUALITY §6:138–139 | Only verified unstarted selected quantities restore exact original recipe/lot/warehouse/value. Later `160 g` recipe cannot replace original `150 g` reversal. Unsafe return remains unavailable in quarantine/disposition. Unknown paper/start remains pending; any required station start prevents whole-recipe reversal. | 07,08 |
| FQ-V1-R09 — started/race/post-send history | OPER §5:122 / §6.2:142–148 / §6.3:154–158; BLUEPRINT §4.4:140–147; ACCEPT KIT-04/05/06/11/13:49–51/56/58, CFG-02:147; QUALITY Q-RES-01:206 / §6:138–140 | Start/cancel has one valid quantity-scoped winner. Started work retains issued cost and records disposition once without a second negative issue. Post-send edits require explicit additional/cancellation/replacement work, stock checks and preserved original history. Customer charge/refund is a separate explicit policy/settlement decision. | 08–10 |
| FQ-V1-R10 — real paths and honest unrun coverage | OWNER:13–21; QUALITY §2:39–42 / §3:49–54 / §§4–5:91–125 / Q-UX-07:261; SFC-CASE:34–70,272–288; ACCEPT UX-05/06:210–211 | L2 durable Master plus actual L3 protected same-device/LAN and L4 application actions. Fault/physical/platform variants need independent actual outcomes. Missing bindings and partial checks cannot pass whole cases. No central/full-scenario/full-rehearsal completion inferred. | All |

## Frozen scope clarifications

Both exact bilingual notes are **line-level** requirements; an order-header-only
seat note is not a substitute. This clarifies the assigned menu-line input scope,
without dictating note storage, UI rows or serialization. The synthetic `1 → 2`
entry variant is an explicitly set starting fixture, not an inferred UI default.
The recipe `portionQuantity = 1 burger` likewise supplies arithmetic, not a
universal integer-only-food restriction. Existing revision `7` is a provided
precondition; a newly created check uses its actual ID/current revision.

Original KIT-01/03/04 retain their own 10-bread/1500-g examples. V1's SFC-derived
20-bread/4000-g/20-cheese numbers are supplemental, not weakened replacements.
No post-send/cancellation payable is derived as `11000` or `33000`; no refund
occurs without the separately explicit authorized money workflow.

Bill split/merge also conserves original preparation/stock/charge/collection
identity (OPER §11:269; BLUEPRINT §4.4:151; ACCEPT OWN-08/09:37–38). This focused
quantity specification does not add a bill-split suite or complete those scenarios.
