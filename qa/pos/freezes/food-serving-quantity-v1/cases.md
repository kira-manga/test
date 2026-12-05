# Cases — editable menu quantity two v1

Every whole case, named variant and matrix cell: **NOT_RUN**. Inputs/oracles are
frozen by `freeze.json`. `fixtures.json` enumerates variant IDs/statuses;
`crosswalk.md` maps original scenarios/gates. B abbreviations below mean
`FQ-V1-Bxx`; source citations use the hashed input files in `source-manifest.json`.

## Shared fixture and observation rules

Reset every variant independently. Baseline: supplied existing SFC empty, unpaid,
unlocked, unsent order owned by A, revision `7`; no saved/quoted line, payable `0`,
reservation/issue/task/payment/offer. Stock is `20 bread / 4000 g meat / 20 cheese`,
carrying value `7000`, drawer cash `100000` minor EGP. Tax/discount/charges are `0`.
Revision `7` is a supplied existing synthetic precondition, not seven manufactured
edits. A newly created native check uses its actual creation ID/current revision,
fixed before menu editing. Provisioning this cut is not an empty-check test result.

Fix original order/product/variant/cheese IDs and input before refresh. Both exact
notes belong to the **commercial line**: item `no salt / بدون ملح` and seat
`Seat 02 / المقعد 02`. Header-only seat readback fails; note storage/display
representation stays open. The recipe output `1 burger` is a supplied fixture,
not a food-wide integer rule. Exact declared SKU/UOM precision remains required
(BLUEPRINT §2.1:36–44). No grouping, per-serving commercial-line scheme, schema,
API signature, splitting algorithm or numeric revision increment is prescribed.

Fix the business cut after each setup event and compare independently before/
after the attempted action: order IDs/owner/revision; line quantities/quotes/notes;
available/reserved/issued/returned ingredient quantities and original allocations/
value; preparation/task/fulfillment quantities; payments/cash/offers/documents/
operation results. Only the stated explicit successful action may change it.
Authentication rotation, denial audit, read metadata and rejection results are
legitimate separate records (SFC-CASE:34–46). Historical requested/sent quantities
and current commercial charge disposition are distinct observations; cancellation
must not rewrite history to conceal a quantity.

Use normal public checkpoints to fix native bindings and original operation body/
ID/actor/references. Fix generated task/portion/issue/result identities durably
before their relevant fault or later edit. Successor values cannot redefine
expected equality. No manufactured staging/private-state injection is allowed.

## Required paths and frozen expansions

L4 installed-app actions, L3 actual protected same-device and admitted LAN RPC,
and L2 fresh independent durable Master readback are required. L5 covers saved
controlled fault/race schedules; L6 covers applicable physical devices/printers.
L1 arithmetic supplements but cannot replace these paths (QUALITY §3:49–54).

Local baseline is N1/N2: WAN/central unavailable, healthy local Master, no standby
dependency. Add N3 partitions where specified; N4 duplicate/stale/lost replies and
races; N5 supported client/Master restart; N7 actual local policy/catalog activation;
N8 paper/peripheral/cash uncertainty. Bind ALL-CLIENT/ALL-MASTER on Windows,
macOS, Android, physical iPhone/iPad and each production native storage driver.
Repeat cases 01–03 in Arabic RTL/English LTR with keyboard/touch. At recovery
boundaries include supported native Back/Escape, account switch and lifecycle.
Simulators/domain stand-ins do not qualify physical/native obligations. Central/N0
verification remains deferred (QUALITY §4:91–108; SFC-CASE:58–70).

Each applicable mutator also receives the eight shared NOT_RUN variants in
`fixtures.json`: wrong scope; invalid/unsupported declared input; stale state/
approval; exact duplicate and altered semantics under original ID; before-commit
failure; after-commit/lost reply; supported restart; UI/session transition. Invalid/
wrong/stale/before-commit attempts have zero committed business effects; matching
recovery preserves one original result/effect/actor; changed semantics conflict or
are denied. UI/session transitions submit nothing and retain protected unresolved
originals. Use actual barriers and saved schedules, not sleeps/mock state events.
Missing hooks block assertions; these focused checks do not complete the original
engineering gates (QUALITY §5:116–125).

## FQ-V1-01 — editable `2` saves one original-source commercial line

**L2/L3/L4**, L5 pending-reply schedules; **N1/N2/N7**. **B01/02/03/05**.
**Sources:** OPER §11:268–269; SFC-CASE:79–101; SFC-FIX:309–324;
ACCEPT UX-05:210; POLICY §8:140.

Variants: ENTER-REFRESH, EDIT-REFRESH, ENTER-RENEW, EDIT-RENEW. ENTER enters
literal `2`; EDIT explicitly sets the unsaved selection to synthetic `1`, then
changes to `2`. It assumes no UI default; neither entry auto-submits. REFRESH
activates unchanged grants at policy `11`; RENEW is successful same-principal renewal.

1. Open normal editor, choose original variant/cheese, enter `2` and both exact
   line notes. Fix original input/IDs. Authorized unit/total is `11000/22000`;
   nothing has been saved or otherwise mutated.
2. Refresh/renew and hold fresh menu read pending. Renewal independently proves
   same A/device/branch, durable original lineage, new issued session identity,
   both credentials rotated and unchanged `2026-10-30T17:00:00Z` deadline;
   credential values never enter evidence. Old confirm via keyboard/touch cannot
   save/send/collect. Compatible original input remains exact.
3. Fresh authorized original-source read retains `2`, all original IDs and both
   line notes; unit/total `11000/22000`. No default/lookalike substitution or auto-save.
4. Fresh explicit confirmation saves exactly **one** commercial line, original
   order/product/variant/option identities and fixed line binding, quantity `2`,
   both exact line notes, line/order payable `22000`. Stock/value remain
   `20/4000/20`, `7000`; reservations/tasks/payments/offers zero; cash `100000`.
   Record actual returned revision without assuming an increment.

Quantity `1` with doubled price, two quantity-`1` commercial lines, silently empty
eligible input, header-only seat note or return-value-only proof fails. Save-only
permits no physical ingredient issue, reservation or collection.

## FQ-V1-02 — compatible fresh source saves `28000`

**L2/L3/L4/L5; N1/N2/N4/N7. B01/02/03/05.**
**Sources:** OPER §3:42–50; POLICY §3:41–47; SFC-CASE:145–153;
SFC-FIX:327–359; ACCEPT TAX-03:119 / PRC-01:159.

REFRESH and RENEW use the unsaved original `2`/IDs/line-notes checkpoint, payable
still `0`. Before fresh read completes, locally activate compatible base revision
`6`, base `13000`, cheese `1000`, recipe `2` (`160 g` meat/burger), same exact IDs
and option compatibility. Pending central intent alone is not activation.

Old confirm cannot save. Fresh authorized preview retains exact original input,
unit `14000`, total `28000`, zero tax/discount/charges. Refresh has zero business
deltas. Fresh explicit confirmation saves one original-identity quantity-`2` line,
both exact line notes, payable `28000`; stock/value/tasks/payments/cash remain at
the initial cut. This uncommitted fixture cannot rewrite a protected historical quote.

## FQ-V1-03 — values or equal labels cannot authorize stale work

**L2/L3/L4/L5; N1/N2/N4/N7**, N3 partition/late delivery.
**B01/02/03/05; optional choice B06.**
**Sources:** ARCH §7:216–222 / §8:228–241 / §15:405; SFC-CASE:163–218;
ACCEPT OWN-02/03:31–32, TAX-07:123, CFG-05:150; QUALITY Q-SEC-04/06:190/192.

Each row starts from unstaged original quantity-`2` input. Prefix variants with
`FQ-V1-03-`; independently exercise every listed denial/source/scope change.

| Variants | Setup/action | Exact mandatory result |
| --- | --- | --- |
| EDIT-REVOKED; SESSION-REVOKED; DEVICE-REMOVED; ACCOUNT-DISABLED | Locally activate denial; try old confirm and real direct former-ID request; deliver an earlier authorized response last. | Protected read/mutation denied; inaccessible source details/confirmation absent from active UI/replies. Late response restores no authority. No save/send/payment/auto-submit or business delta; protected originals remain correctly attributed. |
| VARIANT-UNAVAILABLE; OPTION-INCOMPATIBLE | Archive original variant or invalidate chosen cheese; distinct equal-label alternatives remain. | No substitution, silent deletion or cheese price/recipe omission. Explicit unavailable/resolution state; save/send blocked until separate explicit resolution; business deltas zero. |
| LOOKALIKE-SOURCE; OTHER-EMPLOYEE; OTHER-BRANCH; OTHER-COMPANY; OTHER-DEVICE | Open separate lookalike editor or fresh mismatched principal/scope/device while original read is pending; deliver original reply. | Original `2`/options/line notes/confirmation do not become new context input/authority. No command. Matching labels/scope do not establish lineage. Intentional device moves need their own authorized flow, not inferred restoration. |
| STALE-REVISION; CHANGED-OWNER | Another authorized action changes original order revision/owner; fix new cut, then attempt old edit. | Current authority/version enforced; stale action rejects/conflicts with zero deltas from new cut. No assumed revision increment, silent rebase, automatic new operation or relabelled actor. |

Compatible input within remaining current authorization stays exact. Inaccessible/
incompatible **unstaged** retention/display/later restoration is B06/UNBOUND,
not a positive or deletion oracle. Leakage, migration, substitution and auto-submit
are forbidden regardless of that choice.

## FQ-V1-04 — original committed save survives lost response and new price

**L2/L3/L4/L5; N1/N2/N4/N5/N7. B01/02/03/05.**
**Sources:** BLUEPRINT §2.1:32 / §§5.1–5.3:272–297;
SFC-CASE:246–270, especially 256; SFC-FIX:575–597; ACCEPT REL-04:134 / UX-06:211.

1. Freshly confirm original `22000` save. At normal original-operation checkpoint,
   fix native body/ID/A, order/line/product/variant/cheese IDs, `2`, both line notes,
   revisions and historical references. Transport credentials cannot replace them.
2. Real Master commits; lose reply, then activate compatible current menu and
   refresh. Exercise Back/reentry and separate CLIENT-RESTART and MASTER-RESTART
   commit-before-response schedules. Independently prove boundary. Before explicit
   recovery, automatic save/resend count is `0`.
3. Authorized original-ID lookup returns one original saved line, identity/actor,
   quantity `2`, exact line notes and quoted **`22000`**, not `28000`. Initial stock/
   value/reservations/tasks/payments/cash unchanged. Repeated lookup and EXACT-RETRY
   preserve that result without another line/effect.
4. Independently try MISMATCH-QUANTITY (`1`), MISMATCH-NOTE (alter either line note),
   MISMATCH-SOURCE (different source ID), MISMATCH-PAYABLE (`28000` semantics),
   where the actual command carries that input. Same ID with changed native
   semantics conflicts/is denied; original result intact, business delta zero.
   Do not invent a payable field or relabel actor.

STAGED-NOT-SUBMITTED uses only a real normal pre-send checkpoint: original body/
ID/actor/references stay staged, unsubmitted and unrewritten through refresh/reentry;
no line/stock/money/task/result. If unavailable, UNBOUND, not manufactured staging
or a pass. Losing fresh edit rights never deletes O; bind actual scoped recovery.

## FQ-V1-05 — two burgers issue once; later collection issues nothing

**L2/L3/L4/L5; N1/N2/N4/N5**, N8 actual cash evidence. **B02/03/04/05.**
**Sources:** OPER §6.1:134–138; BLUEPRINT §4.4:140–146;
ACCEPT KIT-01/02/12:46–47/57; QUALITY §6:138–140.

SEND-ORIGINAL and SEND-CURRENT save one quantity-`2` line from their respective
fresh sources. Save-only has no issue/reservation/collection. Explicitly send both
burger quantities: sent/queued `2`, not-sent `0`, started `0`, **two durable portion
tasks** linked to original line in the basic one-required-station fixture. Fix
original portion/task/issue/recipe/lot/warehouse/quantity/value references before faults.

| Issued source | Total issue bread / meat g / cheese | Stock after send | Carrying / issued value |
| --- | --- | --- | --- |
| Original recipe `1` | `2 / 300 / 2` | `18 / 3700 / 18` | `6400 / 600` |
| Already-current recipe `2` | `2 / 320 / 2` | `18 / 3680 / 18` | `6380 / 620` |

Reservations stay zero; send has no payment/cash effect. RETRY-ORIGINAL and
RETRY-CURRENT lose committed reply and exercise supported restart; explicit
original-operation recovery/retry retains same task/issue IDs, quantity/value and
one independent preparation instruction, without reissue. Printing state is separate.

COLLECT-ORIGINAL/COLLECT-CURRENT require an actual provisioned A-owned cash session
and current grant. Explicitly receive `22000`/`28000`, zero change: one actual
cash payment, remaining payable `0`, drawer `122000`/`128000`; original line `2`.
Ingredient quantities/value/issue IDs have zero additional delta at finalization.
Unbound/unexecuted collection remains NOT_RUN, not a paid result inferred from send.
No real external money movement is authorized by the specification.

KIT-01's two-task oracle for this fixture mandates no commercial grouping,
issue-record count or task-array schema. Its original 10-bread/1500-g seed is unchanged.

## FQ-V1-06 — partial send conserves `2`; invalid/short batches reject

**L2/L3/L4/L5; N1/N2/N4/N5. B02/03/04/05/08.**
**Sources:** OPER §5:122–124 / §6.1:134–136; BLUEPRINT §2.1:36–44;
ACCEPT STK-03:68; QUALITY §5:116–125.

PARTIAL-THEN-REMAINDER saves original one-line `2`/`22000`, then explicitly sends
selected `1`: sent/queued `1`, not-sent `1`, started `0`, stock `19/3850/19`, value
`6700`, issue `1/150/1`, value `300`. Fix task/issue IDs. Commercial requested `2`,
payment/cash unchanged. Separately send remaining `1` with its own operation:
total sent `2`, not-sent `0`, stock `18/3700/18`, value `6400`. New preparation ID
is distinct; original history preserved and no quantity counted twice.

EXHAUSTED tries a fresh send from zero unsent entitlement. ZERO (`0`), NEGATIVE
(`-1`) and EXCEEDS-SELECTED (`3`) start at independent appropriate checkpoints.
Each rejects with no stock/task/quantity/payable/cash deltas, clipping, hidden
partial send or automatic commercial addition.

SHORTAGE-TWO: cheese `1`, bread `20`, meat `4000`, value `6050`, saved requested `2`.
Send selected `2` rejects atomically: stock/value unchanged, sent/issues/tasks `0`,
not-sent `2`. SHORTAGE-EXPLICIT-ONE separately sends selected `1`: stock `19/3850/0`,
value `5750`, sent `1`, not-sent `1`. Rejected larger send never issues bread/meat
alone. Other precision/upper-bound assertions need declared SKU/UOM binding; this
fixture never implies a blanket fractional-food prohibition.

## FQ-V1-07 — unstarted reversal uses the original allocation

**L2/L3/L4; N1/N2/N7**, shared retry/restart expansions. **B02/03/04/07.**
**Sources:** OPER §6.2:144–150; BLUEPRINT §4.5:170–172;
ACCEPT KIT-03/09:48/54; QUALITY §6:138.

Send two original-recipe quantities, verify both unstarted and fix original issue/
recipe/lot/warehouse/allocation/value: each `1 bread / 150 g meat / 1 cheese`,
value `300`. Only then activate recipe `2` (`160 g`) and renamed catalog.

ONE-RETURN explicitly requests/confirms-before-start cancellation for one identified
quantity. Restore original `1/150/1`, value `300`, linked to original allocation—not
current `160 g`. Stock `19/3850/19`, value `6700`; one before-start cancelled,
one queued. Original requested/sent `2` remains accounted once. EXACT-RETRY adds no
restoration. REMAINING-RETURN separately cancels other verified unstarted quantity:
stock/value `20/4000/20`, `7000`, no outstanding preparation.

UNSAFE-RETURN uses authorized unsafe classification of all selected returned
components: original `1/150/1`, value `300`, goes to quarantine/approved disposition,
not automatic sellable availability. Sellable stock/value stays `18/3700/18`, `6400`;
other original issue retained. Quantity/value conserved across sellable/issued/
return-disposition pools. Bind actual disposition readback; no unsafe resale.

No payment/refund/cash action. Final charge is B07/UNBOUND, not a calculated `11000`.

## FQ-V1-08 — started, unstarted, unknown and multistation results differ

**L2/L3/L4/L5**, L6 paper; **N1/N2/N4/N8. B02/03/04/05/07.**
**Sources:** OPER §5:122 / §6.2:142–150; ACCEPT KIT-04/05/07/14:49–50/52/59;
QUALITY §6:138.

Each variant starts with two original issues, fixed history, stock `18/3700/18`,
value `6400`, no payment. Prefix names with `FQ-V1-08-`.

| Variant | Action | Exact oracle |
| --- | --- | --- |
| MIXED | Acknowledge one started; verify other unstarted; explicitly cancel both with required confirmation/decision. | Restore only unstarted `1/150/1`, value `300`: stock `19/3850/19`, value `6700`. One before-start cancellation and one started disposition account for original `2`; started cost `300` retained/classified once, no second negative issue. |
| BOTH-STARTED | Acknowledge both started; cancel both. | Restore `0`; stock `18/3700/18`, value `6400`; original issued cost `600` retained/disposed once, no second negative issue. |
| UNKNOWN-PAPER | Print/start uncertain; request cancellation without required kitchen/authorized confirmation. | Cancellation-pending, restoration `0`, stock/value `18/3700/18`, `6400`. Printed/lost-response ticket proves neither unstarted work nor uncommitted issue. Later verified resolution alone selects the correct branch. |
| MULTI-STATION | Two required station work obligations/burger; start one selected quantity's task while another is queued; attempt whole-recipe reversal/readiness after one station ready. | Selected burger started: no whole-recipe restoration; stock/value `18/3700/18`, `6400`, one recipe allocation/burger. Not ready until every required station ready; physical quantity `2`. No station-row representation is mandated. |

Stock/cost and charge dispositions are separate. No fictional payment/refund/cash
delta; exact final customer charge remains B07/UNBOUND.

## FQ-V1-09 — start/cancel race has one quantity-valid winner

**L2/L3/L4/L5; N1/N2/N4**, supported restart expansion. **B02/03/04/05/07.**
**Sources:** OPER §6.2:142; ACCEPT KIT-06:51; QUALITY Q-RES-01:206 / §6:140.

From two original queued quantities, fix one target's original issue/quantity and
current applicable state/version; exclude the other. At actual barriers race valid
acknowledged start against verified-before-start cancellation in both saved orders:

- CANCEL-FIRST: target cancelled-before-start; stock `19/3850/19`, value `6700`;
  stale start fails with no effects.
- START-FIRST: target started; stock `18/3700/18`, value `6400`;
  stale before-start restoration fails with no effects.

Exactly one incompatible first transition succeeds; other burger stays queued.
No started-and-sellably-restored target, over-cancel, second issue, dual success or
hidden cash. Later after-start cancellation needs a separate explicit valid action.

## FQ-V1-10 — post-send quantity edits cannot rewrite issued history

**L2/L3/L4/L5; N1/N2/N4/N5/N7. B01/02/03/04/05/07/08.**
**Sources:** OPER §6.1:136 / §6.3:154–158; BLUEPRINT §4.4:140–147;
ACCEPT KIT-11/13:56/58, CFG-02:147.

Start with original one-line quantity `2`, two recipe-`1` issues, fixed original
portion/task/issue/recipe/quantity/value history, stock `18/3700/18`, value `6400`.
Use normal supported post-send workflow; prefix names with `FQ-V1-10-`.

| Variant | Explicit change/work | Exact original-history and stock oracle |
| --- | --- | --- |
| ADD-ONE | Request permitted `2 → 3`; explicitly create/send added preparation `1` with unchanged declared recipe `1` and current grants. | New work checks stock/new preparation ID. Added issue `1/150/1`, value `300`; cumulative `3/450/3`, value `900`; stock `17/3550/17`, value `6100`. Original two-quantity issue history unchanged. |
| ADD-SHORTAGE | Independent cheese-`2` seed; send original `2`, then explicitly try added preparation `1` at cheese `0`. | Rejected added send leaves original post-send cut `18/3700/0`, value `5500`, unchanged. No new task/issue, hidden partial components or negative stock. A separately saved commercial intention's presentation is not decided here. |
| REMOVE-UNSTARTED | Request permitted `2 → 1`, explicit cancellation/replacement of one verified unstarted quantity. | Reverse original `1/150/1`, value `300`: stock `19/3850/19`, value `6700`; original send not rewritten to pretend it was initially `1`. |
| REMOVE-STARTED | Request permitted `2 → 1`, explicit cancellation/replacement for one acknowledged started quantity. | Restore `0`; stock `18/3700/18`, value `6400`; selected issued cost `300` retained/disposed once, other original work conserved. No second negative issue or inferred refund. |
| STALE-APPROVAL | Try changed quantity/amount beyond an earlier grant's bound values/version. | Old grant cannot authorize changed work; command rejects/conflicts with zero deltas from its cut until separately valid grant/action. |

Accepted edit requires explicit additional/cancellation/replacement work and cannot
rewrite old issue/recipe, implicitly issue/restock/waive/refund, or reuse an out-of-
bounds approval. Grouping/new-line representation and **exact post-send commercial
payable remain UNBOUND**. No `33000`, `11000` or universal refund. Any paid difference
needs an actual explicit authorized settlement path.

## Unresolved public bindings and decisions

All are **UNBOUND** at freeze, not implementation findings. Prefix with `FQ-V1-`.

| ID | Needed public binding/decision | Frozen minimum |
| --- | --- | --- |
| B01 | Normal editor, exact line-note/ID checkpoint, fresh confirm and one-line readback. | Observe actual line `2` and both line notes; no private injection or header-only substitute. |
| B02 | Current command/read/result/recovery schemas, scoped grants, safe errors. | Bind actual boundaries/original native semantics, not candidate routes/invented fields/broad edit rights. |
| B03 | Synthetic local provisioning, native IDs/current revisions, local activation and independent durable authorization/order/stock/value/cash/result views. | Durable truth, not cache/hint/return/in-memory stand-in; supplied `7` is no new-check rule; no central work. |
| B04 | Partial/station actions, acknowledgement/confirmation, original issue/lot/warehouse/value/waste/disposition links. | Exact selected quantity/history observable; no mandated row grouping/per-serving commercial lines/algorithm. |
| B05 | Real request/commit/reply barriers, partitions, restart, native Back/lifecycle. | Record achieved schedule; missing hooks block variant, never a simulated resilience pass. |
| B06 | Inaccessible/incompatible unstaged retention/display/restoration/inert styling. | Optional choice; compatible eligible input retained, no leakage/migration/substitution/auto-submit; staged/unknown originals preserved. |
| B07 | Cancellation/post-send charge/quote/approval policy, paid difference/refund and disposition readback. | Bind explicit conditions before charge/refund assertion; no automatic money or duplicate cost. Physical-only checks do not qualify complete money-dependent coverage. |
| B08 | SKU precision/limits, recipe portion/yield/UOM, post-send edit capability. | Synthetic `1 burger`/`2` does not imply integer-only food, single serving/line or mandatory grouping; unsupported declared input fails without rounding/clipping. |

Missing required bindings block dependent assertions and a whole-case PASS.
Partial checks cannot qualify unrun variants, charge decisions, devices/hardware,
native drivers or linked full scenarios/gates. Every current status remains NOT_RUN.
