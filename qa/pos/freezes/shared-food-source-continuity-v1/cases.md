# Cases — shared food source continuity v1

Status of every case and variant: **NOT RUN**. Fixtures start independently.
Source abbreviations and original141 ordinals are defined in source-manifest.json.

## Common observable rules

An eligible continuation has the same employee, admitted device and branch,
current authorization, and an authoritative continuation of the original local
work session. A successful refresh issues a different authentication `sessionId`
and both replacement tokens while retaining the original work deadline. Matching
scope or a client hint alone is insufficient lineage evidence (SESSION, Existing
API contract; Authority and verification limits; ARCH §7; BLUEPRINT §4.2).

Original editable input is the exact quantity value, user-entered notes and
original selected/proposed business IDs captured before refresh. Current source
details include product/option names, amounts, recipe/price versions, recipient
labels/account/policy revisions and order projections. After the authorization or
session boundary, those prior details and confirmations cannot authorize fresh
work. Inaccessible protected details are absent from the active UI and replies;
accessible current details come from a fresh authorized read. Rebinding keeps
compatible original IDs and values; it never substitutes a lookalike/default ID.
The exact visual treatment of inert input is UNBOUND as described below.

An operation becomes an original operation when the normal workflow fixes its
operation ID, exact business body, originating actor and captured historical
session/evidence references. The operation body is separate from replaceable
transport authentication. Refresh, restoration, a read reply or navigation emits
**zero automatic business submissions**, including resubmission under the same
ID. A staged/unknown operation is not an editable form to rewrite. Recovery uses
the original ID/body and a currently permitted recovery route (BLUEPRINT §§4.2,
5.1–5.4; SESSION, Existing API contract).

For every read, blocked action or rejected request, independently compare the
Master business cut before/after: order lines/revision/owner; offers/decisions;
payments/drawer cash; reservations/ingredient quantities; kitchen tasks; business
documents and operation results. Expected business deltas are zero unless a
case explicitly permits one user-confirmed mutation. Required authentication,
access/rejection audit and read metadata are separate from business effects.
Do not assert that a legitimate refresh leaves authentication storage unchanged.

Use observable UI semantics/actions and independently read durable business and
authorization records. Capturing a request at the real gateway is supplementary;
it cannot replace Master readback. Every captured original value must be fixed at
the indicated checkpoint before the refresh/fault; expected equality with that
checkpoint is frozen and must not be replaced with the observed successor value.

## Executable boundaries and variants

| Boundary | Required observation | Binding status |
| --- | --- | --- |
| Client/common UI | Normal menu editing, recipient selection, confirmation, blocked/recovery presentation; exact input/ID equality and absence of stale protected details | Intended behavior bound; concrete UI semantics/controls need BG-01 |
| Protected same-device gateway | Current auth/read/mutation checks, original request capture and explicit outcome lookup using actual local production services | Required by BLUEPRINT §5.1 and QUALITY §4.3; native schemas need BG-02/BG-03 |
| Actual local RPC gateway | Same expectations over admitted LAN client/Master transport | Handoff directory request key/version bound by FOOD; remaining bindings BG-02/BG-03 |
| Durable Master integration | Fresh independent reads of session rotation lineage, current policy, order/offer/result and unchanged stock/money | Required; concrete provisioning/read/fault capabilities BG-04/BG-05 |
| Installed application | End-to-end menu/recipient/recovery journeys through actual services | Required for the linked application gates; no result is claimed |

Run each case on both same-device and LAN paths where supported. Required local
baseline is N1/N2: WAN/central unavailable, healthy local Master; repeat in N3
where a partition is specified, N4 for late/lost/reordered replies, and N7 for
activated policy/catalog change. SFC-07 also requires N5 client/Master restart.
Do not contact central services for a baseline or manufacture a central pass.

Run common behavior on the applicable shared targets, actual persistence paths
on each production storage driver, and application paths for ALL-CLIENT and
ALL-MASTER (Windows, macOS, Android, iPhone, iPad). Repeat SFC-01, SFC-02 and the
blocked SFC-04 path in Arabic/RTL and English/LTR with keyboard and touch. Use
native Back/Escape and lifecycle variants for SFC-06/SFC-07 when that boundary is
available. Physical iPhone/iPad observations remain separate from simulators.
Profile omissions are verification gaps, never inferred passes (QUALITY §§3–5,
11–12; ACCEPT UX-05/UX-06).

## SFC-01 — compatible menu input survives fresh authority

**Fixture:** MENU-A, AUTH-A. **Layers:** common UI; real gateways; L2/L3/L4.
**References:** ARCH §§7, 16, 18.5; BLUEPRINT §§4.2, 6; POLICY §§6, 8;
SESSION, both sections; ACCEPT REL-03, UX-05; Q-SEC-03/Q-SEC-06/Q-UX-04.

1. As owner A, open the menu line editor for MENU-A's selected product/variant.
   Enter quantity `2`, select the cheese option ID, and enter the exact notes in
   fixtures.json. Capture the original selected product/variant/option IDs and
   input. Obtain the initial authorized source details: unit payable 11,000 minor
   EGP; proposed two-portion payable 22,000. Do not stage or submit a save.
2. Exercise separately (a) local permission-snapshot refresh with unchanged
   effective grants and (b) successful transactional session renewal. In (b),
   observe actual durable rotation, same principal/device/branch, both tokens
   replaced and original work deadline unchanged. Leave current menu read pending.
3. Before fresh rebinding, attempt the old confirm path, including keyboard/touch
   activation. It produces no save/send/payment/offer. Prior source details and
   confirmation do not grant authority. Original editable input remains intact.
4. Complete a fresh authorized read for the original exact source. Confirm its
   current compatible IDs, versions, price and access. Quantity `2`, both note
   strings and all selected IDs still equal the checkpoint. No default option or
   first menu result replaces the selected IDs. Current unit/proposed amounts are
   11,000/22,000; no line has yet been persisted.
5. Perform a fresh explicit user confirmation. Exactly one line is saved on the
   original menu draft order, product/variant/option IDs unchanged, quantity `2`,
   exact notes, payable 22,000. Ingredients, reservations, tasks, cash, payments
   and offers remain unchanged. Opening/refreshing the form created no persisted
   business mutation or automatic submission; preallocating an unused ID is not
   a business submission.

This case requires continuity for the compatible input; a safe but silently empty
form does not satisfy it. The concrete save body is BG-02, not an invented route.

## SFC-02 — original recipient selected through multiple pages

**Fixture:** HANDOFF-A with 21 eligible recipients, AUTH-A. **Layers:** common UI;
`sales.food.handoff-directory` v2; real gateways; L2/L3/L4.
**References:** OPER §2; FOOD, Required business behavior and Intended public
discovery surface; ARCH §§7, 16; BLUEPRINT §§4.4, 6; ACCEPT OWN-04, UX-05;
Q-SEC-06/Q-UX-04/Q-UX-07.

1. Read `RECIPIENTS` for HANDOFF-A's exact order ID/revision. Follow every provided
   `nextRecipient` using `after`. At a stable authorized state, the union is
   exactly the fixture's 21 eligible IDs, without duplicate/omitted business
   items; each page has at most 20 items. Do not assume a page size or ordering.
   Empty intermediate pages with continuation do not mean completion.
2. Select P: one eligible ID first seen after at least one continuation was
   consumed. Fix P and its original parent order/revision at this checkpoint.
   Enter the exact handoff reason. Do not create an offer. This deterministic
   equality rule selects P without inventing directory order or a paging limit.
3. Refresh grants and renew the same-principal session in separate variants.
   While fresh discovery is pending, P and the reason remain original input;
   previous recipient details/cursor/confirmation do not permit an offer.
4. Requery the original order under current authority and follow the **fresh**
   continuation chain to completion. Do not use the old cursor as authorization.
   Rebind only P from the authorized result for the original order/revision.
   P is still selected even if it appears on a different page after refresh.
   Any noneligible/other-branch account is absent. Discovery changes no business
   record. No confirmation or refresh automatically offers or accepts.
5. Freshly confirm one offer to P. Its original request ID identifies one durable
   offer addressed to P for the original order/revision; owner remains A, creator
   and prior actors unchanged, no payment/stock/task change. Offering is not
   acceptance. This case does not settle the full paid-order handoff requirement.

## SFC-03 — compatible changed details require current rebinding

**Fixture variants:** MENU-A → MENU-A-CURRENT; HANDOFF-A → HANDOFF-A-RENAMED.
**Layers:** common UI; current source reads; real gateways; L2/L3/L4.
**References:** ARCH §§7, 15–16; POLICY §§1, 3, 6, 8; FOOD, Required business
behavior; BLUEPRINT §§4.2, 4.4, 5.2; ACCEPT TAX-03, CFG-02, CFG-05, PRC-01;
Q-SEC-05/Q-SEC-06/Q-UX-04.

| Variant/action | Exact expected result |
| --- | --- |
| Unstaged MENU-A input; compatible current product/variant/option IDs remain, name/price/recipe revisions change before refresh completes | Quantity `2`, notes and original IDs survive. Prior 22,000 proposed payable/old names/options/confirmation do not authorize fresh work. Fresh current source shows base 13,000 + cheese 1,000 per portion, unit 14,000 and proposed total **28,000**. Current recipe revision is 2. No save, ingredient issue or money effect occurs merely from refreshing. |
| User explicitly confirms that fresh menu source | One newly saved line has the original IDs/quantity/notes and current 28,000 payable. The initial order had no committed/quoted line, so this does not rewrite a protected historical price snapshot. |
| Selected P remains active, same-branch and eligible, with changed display label/account/policy revisions | Original P and typed reason survive; only a fresh directory response for the original order/revision supplies the current label/revisions. No equal-label account replaces P. A prior confirmation does not submit. Fresh explicit confirmation offers once to P under current eligibility. |

Record actual local catalog/policy activation, rather than treating pending
central intent as activation. Incompatible changes use SFC-04. No expected result
depends on a recipe/price algorithm or future ingredient issue.

## SFC-04 — revoked, missing or incompatible source blocks fresh work

**Fixtures:** the corresponding negative patches to MENU-A/HANDOFF-A.
**Layers:** common UI; real current source/mutation checks; L2/L3/L4.
**References:** ARCH §§7, 15–16; OPER §§2, 6; POLICY §§1, 6, 8; BLUEPRINT §§5.2–5.4,
6; FOOD, Required business behavior; ACCEPT OWN-03/OWN-05/CFG-05/TAX-03;
Q-SEC-06/Q-RES-01/Q-UX-04.

Capture the input without staging, apply one listed local change, then refresh
current authorization/source. Attempt confirmation through both the visible UI
and a direct request using the formerly selected IDs where that request exists.

| Change | Exact mandatory outcome |
| --- | --- |
| Current role loses menu/order-edit or handoff access; session/device is revoked or account disabled | Fail closed. Current protected read/mutation is denied; cached inaccessible source details and confirmation disappear from the active UI. No new operation is automatically sent and attempted protected mutation has no business effect. |
| Original menu variant archived/unavailable; a same-label different-ID variant exists | Original ID is not rebound to the alternate. No silent line deletion, substitute selection, save or send. Surface an explicit unavailable/resolution state. |
| Selected cheese option ID removed/incompatible for the original variant while another equal-label option exists | Do not turn the original option into the alternative or silently omit its price/recipe effect. Block this proposed line until a separately explicit user resolution. |
| P is disabled, loses required eligibility or is no longer in branch scope | Fresh eligible directory does not include P. Old P/label/confirmation cannot offer; an equal-label eligible account cannot inherit the proposal. |
| Original handoff order changes owner or revision while refresh is pending | Old order/source/proposed P cannot authorize an offer against the newer/different ownership state. Fresh discovery/mutation enforces current owner/version; reject/conflict or authorized resolution has zero effects from the stale attempt. |

If input is still compatible with the remaining authorized source, its quantity,
notes and original IDs survive. Retention/display of an incompatible **unstaged**
input checkpoint after access loss is UNBOUND (BG-06); this never permits leakage,
automatic substitution or submission. SFC-07's original-operation retention is
mandatory even when fresh edit permission is lost. Rejection reason spelling is
BG-03 except the named FOOD vocabulary; do not turn a financial-bound directory
limitation into a pass for original previously-paid-order handoff.

## SFC-05 — fresh but mismatched source cannot adopt original input

**Fixtures:** MENU-A/MENU-LOOKALIKE; HANDOFF-A/HANDOFF-LOOKALIKE; AUTH-OTHER.
**Layers:** common UI; actual current reads; gateway denial; L2/L3/L4.
**References:** ARCH §§7–8, 16; BLUEPRINT §§4.2, 4.4, 5.1, 6; FOOD, Required business
behavior; ACCEPT OWN-01/OWN-02/OWN-03/TAX-07; Q-SEC-04/Q-SEC-06/Q-NAV-03.

| Trigger after original input checkpoint | Exact expected result |
| --- | --- |
| Open a separate equal-label MENU-LOOKALIKE editor while MENU-A's fresh source read is pending, then deliver either source reply | MENU-A's quantity/options/notes do not become input for the different product/variant/order IDs. No reply binds one source's input to the other; only a user's separate explicit edit can create lookalike input. No command is submitted. This does not prescribe an intentional product-change workflow within one editor. |
| Change to HANDOFF-LOOKALIKE order with similar service/table/recipient names, then deliver the original directory reply | Original proposal remains tied to HANDOFF-A. No recipient reply/confirmation for that order authorizes an offer on the lookalike order. Parent order ID/revision and P are not rewritten or inferred from labels. |
| Another employee or different branch/company enters a fresh session | This is outside eligible same-principal continuation. Old private fields/details/confirmations do not enter the new active UI; protected originals remain correctly attributed for permitted recovery. Matching labels or a fresh authenticated reply do not prove original lineage. |

Optional restoration of an unstaged original checkpoint when intentionally
returning to its original source is BG-06. The no-cross-source/no-cross-principal
assertions are mandatory regardless of that choice.
An issuance naming a different admitted device also cannot establish the original
renewal lineage. Intentional same-account device moves require their own authorized
flow; this design does not invent an unstaged-draft restoration oracle for it.

## SFC-06 — stale renewal/source replies do not restore authority or old edits

**Fixtures:** MENU-A/HANDOFF-A, AUTH-A, locally activated revoke patch.
**Layers:** common UI; actual auth/source gateways; durable auth/policy; L2/L3/L4/L5.
**References:** ARCH §§7–8, 16; BLUEPRINT §§4.2, 6; SESSION, Authority and
verification limits; FOOD, Required business behavior; ACCEPT CFG-05/UX-06;
Q-SEC-03/Q-SEC-06/Q-NAV-03/Q-RES-04.

Use event barriers at observable request/reply boundaries; do not coordinate by
arbitrary sleep or invent a refresh attempt limit. Run these three schedules:

1. **Late previously authorized reply:** Hold an earlier refresh/source response.
   Activate local revocation/deny and observe the newer unavailable/current
   authorization result. Deliver the old response last. It does not restore
   protected names/amounts/options/source details, permission, selection authority
   or confirmation; zero auto submissions. Direct protected work remains denied.
2. **Later edits win:** Retain compatible original input and begin a fresh
   same-source read. Before the reply, explicitly change quantity to `3` and note
   to the fixture's later value (or replace the proposed recipient explicitly
   within the original authorized order). Deliver the read/renewal reply. It does
   not replace those newer user edits with the earlier checkpoint. Rebinding uses
   the still-current exact source and intended IDs, with zero auto submissions.
   For MENU-A the new proposed total is 33,000; persisted payable remains zero.
3. **Ambiguous/lost refresh reply:** Allow durable rotation but lose its reply,
   or make renewal unavailable. Do not count it as successful continuation based
   on matching scope, client hints or late replies. Present unavailable/recovery
   state, deny automatic operation repeat and preserve original operations. Local
   re-login is the allowed fallback; it requires current authorization and does
   not relabel original evidence. Unstaged draft restoration following fallback
   is optional/UNBOUND (BG-06), so this row has no invented positive oracle for it.

Actual session/rotation records must establish which issuance is current and the
unchanged deadline. A response's `sessionId` alone cannot pass the durable claim.
Required fault controls and ordering evidence are BG-05.

## SFC-07 — staged and unknown originals keep their ID/body

**Fixtures:** ORIGINALS, MENU-A/HANDOFF-A, AUTH-A or AUTH-P. **Layers:** common UI;
protected recovery gateway; actual durable result/pending journal; L2/L3/L4/L5.
**References:** ARCH §§7–8, 11, 18.4–18.5; BLUEPRINT §§4.2, 4.4, 5.1–5.4;
SESSION, Existing API contract; FOOD, Required business behavior;
ACCEPT OWN-04/REL-03/REL-04/UX-06; Q-RES-02/Q-RES-04/Q-SEC-04/Q-NAV-07.

At the normal staging/send checkpoint, fix O: operation ID, exact emitted business
body, actor, pinned source IDs/revisions and any captured historical session or
evidence references. ORIGINALS freezes required semantic inputs. The concrete
native body is BG-02/BG-03; tokens and transport request IDs are not substituted
for O's business identity. Never manufacture staging by private-state injection.

| Original/fault variant | Exact expected result across refresh, Back/reentry and restart |
| --- | --- |
| Menu save staged but not submitted | O is still staged/not submitted, same ID/body/actor/historical references. New source details/amounts cannot rewrite it. No line, payable, stock, money, task or result is created by restoration. A real pre-send staging/checkpoint boundary is required, otherwise record this variant BLOCKED. |
| Handoff offer staged; parent revision/eligibility subsequently changes | Exact original order/revision/P/body and original ID survive. No rebase to the successor revision, new recipient, session reference or new operation ID; no auto offer. Any separately explicit old request must meet current permission/version or reject without mutation. Corrected new input requires a separately explicit new operation, never silent alteration of O. |
| Menu save committed; response lost; current menu then changes | Before recovery, zero automatic save/resend. Permitted original-ID lookup recovers exactly one stored line with quantity `2`, original IDs/notes, committed 22,000 quoted payable and original actor. Current 28,000 proposal does not rewrite that committed line or create another line. Stock/reservations/tasks/payments/cash still have zero delta. |
| Offer committed; response lost | Recovery returns one original offer addressed to original P, old owner A still responsible, original ID/body/actor and expected revision preserved. No second offer, new recipient, new ownership transition or payment/stock/task effect. Lookup/repeated lookup is nonmutating. |
| Accept committed; response lost | As addressed P, recover the original accept and original offer. Exactly one acceptance/ownership transition to P exists. Creator A and historical actors/payment/stock facts remain unchanged. No new offer/accept, duplicate transition or changed operation body occurs. |

For unknown variants, terminate/restart the client and separately restart the
Master after its commit/before response; supported local recovery must retain O
and the durable outcome. Where original operation state is `IN_PROGRESS` or
`NOT_RECORDED`, show that original status and preserve O. It does not authorize
automatic resubmission. A separately explicit permitted retry can use only O's
exact original ID/body; changed input under that ID must reject without effects.

Loss of fresh edit permission does not delete O. Original-account or explicitly
scoped supervisor recovery is required; broad edit permission is not implied.
The concrete route/grant after revocation is BG-07. An inaccessible recovery
result stays explicit/blocked rather than becoming success or a new operation.

## Genuine binding gaps and optional product choices

| ID | Unbound fact/decision | Execution consequence; frozen minimum |
| --- | --- | --- |
| BG-01 | Concrete client/common UI controls, semantics, editable field names and visibility of original selected/proposed identity | Bind normal application actions/observations after freeze. Lack of an observable checkpoint is BLOCKED, not evidence of retention. Never expose implementation metadata in the customer workflow solely to satisfy a test. |
| BG-02 | Current menu read/save request schema and normal pre-send staging/pending-body observation | Original blueprint names are candidates, not asserted current routes. Bind real source/command boundaries without inventing a menu key or changing fixture meaning. If exact staged body cannot be observed, SFC-07 staged-menu remains BLOCKED. |
| BG-03 | Actual Offer/Accept/Cancel and operation-result wire schema; exact rejection codes beyond FOOD's directory vocabulary | Bind real operations to the frozen logical IDs/revisions/body and outcomes. The directory read alone cannot prove normal offer/accept/recovery. Missing producers or routes block those assertions. |
| BG-04 | Synthetic local provisioning, current policy/catalog activation and independent durable session/order/offer/result readback capability | Real production services/storage are required. A client hint, cached snapshot, return value or in-memory substitute cannot pass the durable assertion. |
| BG-05 | Actual request/reply barriers, pre-send staging, dropped refresh/commit replies and supported process-restart controls | Record exact achieved failure boundary. An unavailable fault hook blocks its variant; substituting a reducer event is not gateway/resilience proof. |
| BG-06 | Whether incompatible or inaccessible **unstaged** draft input is retained in a protected checkpoint, and whether explicit return/re-login offers restoration | Optional/UNBOUND. Do not settle it with an invented oracle. Compatible eligible continuation must retain input; inaccessible details never leak; cross-source input never migrates; staged/unknown originals always survive. Exact UI wording and inert-value styling are also unspecified. |
| BG-07 | Concrete scoped recovery route/permission for the original account after edit revocation or for an explicitly authorized supervisor | Required recovery behavior is bound by BLUEPRINT §5.3; actual grant/route is unbound. Record BLOCKED if unavailable. Never grant full edit rights, relabel actor, erase evidence or claim recovery succeeded. |

Neither menu paging order/size nor a renewal retry limit is specified here. The
recipient page cap comes solely from FOOD; SFC-02 requires a later-page selection
without assuming ordering. Exact confirmations/prompts may differ by product
design, but an old confirmation cannot authorize fresh work and a refresh cannot
submit. These gaps do not weaken any linked original expected result.
