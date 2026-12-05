# Frozen cases: return stock disposition v1

All cases and variants: **NOT RUN**. Source keys, layers, platform and network
requirements are defined in [README.md](README.md). Fixtures are business facts in
[fixtures.json](fixtures.json). Each case begins from a fresh fixture unless its
steps explicitly continue a prior operation. No case authorizes real bank action,
live customer data or central execution.

For every rejected operation, assert no new business disposition/source allocation,
inventory quantity/value, entitlement, refund/payment, cash, sale/tax/replacement
or business outbox effect. A permitted rejection/security audit is not a business
effect. Retain the original accepted claim and any previously committed inspection.
For every committed operation, inspect authoritative persisted read/ledger views
as well as the original result and stable source/effect identities.

| ID | Focus | Fixtures | Original scenarios; applicable gates | Required layers/profiles | Result |
| --- | --- | --- | --- | --- | --- |
| RSD-001 | Accepted return, inspection and posting are distinct | CORE | LF-RETURN-03 cross-reference; STK-09; RET-04/11/13; Q-SEC-06 | L2/L3/L4; healthy LAN, N1/N2/N7 | NOT RUN |
| RSD-002 | Exact inspected-sellable original-cost restoration | CORE | RET-01/04/09; Q-DB-03; QA §§2/6 | L2/L3/L4; healthy LAN, N1/N2 | NOT RUN |
| RSD-003 | Partial source consumption and history prerequisites | CORE | RET-03/04/10; Q-DB-02/03 | L2/L3; N2/N4 | NOT RUN |
| RSD-004 | Quarantine and waste stay unavailable | CORE, ROUTES | STK-09; RET-04/08; CAT-05; QA §6 | L2/L3/L4; N2/N4; U-DISPOSITION | NOT RUN |
| RSD-005 | Supplier route is not supplier credit/dispatch | CORE, ROUTES | STK-09; RET-04; INV §§4.5/4.8; QA §6 | L2/L3; N2/N4; U-DISPOSITION | NOT RUN |
| RSD-006 | Original price/tax, unit, lot and measured quantity | TAX, PACK, MEASURE | RET-09; CAT-05; QA §§5/6; Q-SEC-07 | L2/L3; N2/N4/N7; U-TRACKING when enabled | NOT RUN |
| RSD-007 | Original sold serial and whole-unit limits | SERIAL | CAT-04; RET-03/09; Q-SEC-07 | L2/L3; N2/N4; U-TRACKING | NOT RUN |
| RSD-008 | Direct authority/scope/ownership and protected reads | CORE | RET-02/10; Q-SEC-01/04/05/08/09 | L2/L3/L4/L5; N2/N3/N7 | NOT RUN |
| RSD-009 | Stale Client and in-progress revocation | CORE | RET-01/03; AUTH; Q-SEC-03/06; Q-RES-01 | L2/L3/L4/L5; N3/N4/N7 | NOT RUN |
| RSD-010 | Duplicate/reused identity and source repost | CORE | RET-03/04; Q-RES-02; Q-DB-03 | L2/L3/L5; N4/N5 | NOT RUN |
| RSD-011 | Competing dispositions and independent progress | CORE | RET-03; Q-RES-01; Q-DB-03 | L2/L3/L5; N4 | NOT RUN |
| RSD-012 | Storage failure before commit | CORE | RET-01/04; Q-DB-03/04/06 | L2/L3/L5; N2/N5 | NOT RUN |
| RSD-013 | Lost response, cancellation, restart and supported restore | CORE | RET-01/03/04; REL-04/08; Q-RES-02/04/08; Q-DB-02/08/09/10 | L2/L3/L4/L5; N2/N3/N4/N5 | NOT RUN |
| RSD-014 | Payout and linked exchange remain independent | CORE, CARD-CORE | RET-04/05/06/07; OBS; QA §2 | L2/L3/L4; N2/N4 | NOT RUN |
| RSD-015 | Prepared food and non-stock services create no ingredient stock | FOOD | RET-08/12; STK-09; OPS §§5–8.1; QA §6 | L2/L3/L4; N2/N4/N5 | NOT RUN |

## RSD-001 — accepted state and actual inspection

**Inputs/actions.** (a) Open CORE immediately after its valid two-unit acceptance,
before explicit stock posting, without WAN. Inspect the actual returned goods and
the protected accepted-return/stock views. (b) Append a customer's statement that
the goods are “new/sealed”; do not treat it as a physical employee inspection.
(c) Retain/select the actual policy-sufficient employee inspection, including its
evidence identity and literal reported time, separately from the Master-recorded
actor/operation time. If a separate inspection-only action exists, exercise it
without requesting stock posting. (d) Perform stock processing after the original
timely claim's deadline or later policy change; do not reclassify the original
claim or erase its already accepted obligation.

**Expected.** Before explicit posting, pool quantity/value is 2/80.00, availability
2, current accepted source awaiting disposition 2/cost 40.00, original remaining
entitlement 1/50.00, refund due 100.00 and cash 500.00. Acceptance and customer text
alone do not restore stock. An inspection-only fact does not claim posting or
payout. A composite inspection/post action is allowed only when posting was also
explicitly requested and all posting assertions hold. Original customer reason/
text and earlier qualifying inspection remain unchanged; a later condition
finding is linked rather than overwriting them. Actual actor/time and literal
reported inspection time remain distinct and auditable. Accepted claim/deadline/
policy history and pending payout survive later processing. No automatic new
eligibility or preparation reversal is introduced. Missing required inspection
proof holds the stock action, with the above business state unchanged.

**Sources.** OPS §§8.1/11–12; POL §5; ORD scope/acceptance/history; AUTH; OWN timing.

## RSD-002 — sellable return into a changed average-cost pool

**Inputs/actions.** With the actual required inspection, current Master authority,
original accepted source and a configured eligible branch sellable destination,
explicitly post both CORE accepted units. Read fresh inventory/valuation, source,
original receipt, refund, drawer, audit and result/journal projections.

**Expected.** Exact delta is +2 EACH and +40.00 original issued value. Pool becomes
4 EACH/120.00, moving average 30.00 and availability 4. The returned units retain
the original SKU/base unit/source. New return stock-source remainder is 0/0.00;
the earlier one-unit disposition remains separate and unchanged. Cumulative
accepted original quantity is still 3, original remaining entitlement still
1/50.00, refund due still 100.00 and cash still 500.00. Original sale quantity 4,
paid snapshot 200.00 and issued-cost snapshot 80.00 remain immutable. Returned
original cost is 20.00 earlier plus 40.00 now, leaving 20.00 associated with the
unreturned original unit. Neither current average 40.00, purchase cost 60.00 nor
current price/discount/tax changes can set the return cost or refund amount.
Result, business effects, actor and journal/outbox identity are durably consistent.

**Sources.** OPS §§8.1/11; INV §§4.5–4.6/5.2; QA §§2/6.

## RSD-003 — exact partial consumption and source history

**Inputs/actions.** (a) Post one of the two accepted CORE units, then post exactly
the remaining one using a separate valid operation and refreshed state. (b) From
a reset fixture request three units, or after both valid posts request another
unit under a new identity. (c) Supply another receipt/return/portion or history
which omits the earlier accepted/disposed/refunded one-unit return. (d) Make
required original paid, issued-cost, inspection or predecessor evidence missing,
corrupt or ambiguous through a synthetic incomplete-history fixture; do not
replace it with caller-entered numbers or a “current balance” assertion.

**Expected.** First post produces quantity/value 3/100.00 and stock-source remainder
1/cost 20.00. The second produces 4/120.00 and source remainder 0/0.00. Both leave
entitlement 1/50.00, due 100.00 and cash 500.00. The accepted two-unit source is
consumed only once, independently of the remaining unaccepted original one-unit
entitlement. Excess/post-exhaustion requests reject with no partial allocation.
Earlier history is joined, never reset to original entitlement 4/200.00. Wrong or
insufficient source proof cannot grant stock availability or invented original
cost: the affected action is rejected/held as an explicit evidence exception,
with all existing accepted obligations and posted history retained.

**Sources.** OPS §8.1; INV §§4.5–4.6/5.2–5.4/8; ORD acceptance/history; QA §§2/5–6.

## RSD-004 — quarantine and waste

**Prerequisite.** U-DISPOSITION must supply the actual permitted destination,
inspection and ownership/value policy. Quantity/money assertions below do not
approve an invented valuation rule.

**Inputs/actions.** (a) Actually inspect both CORE accepted units as damaged and
post them to the permitted quarantine destination. Attempt to reserve/sell them
using direct business requests, including while refund remains due and after an
otherwise valid payout. (b) In a reset fixture, record the permitted waste
disposition for the actually discarded two units. (c) Try to repost the already
disposed original two units to sellable with a new identity. A separately
authorized downstream quarantine-release action, where supported, is a distinct
source-bound transfer/release rather than another customer-return restoration.

**Expected.** Quarantine branch: released positions remain 2, quarantine increases
exactly 2, availability stays 2, source remainder becomes 0; both held units remain
unavailable to sale/reservation. Waste branch: exactly 2 returned units have the
approved waste disposition and are not added to reusable sellable stock;
availability stays 2. Do not deduct the unrelated pre-existing sellable two units
to label already issued/returned units as waste. Both branches preserve original
returned-cost lineage 40.00 exactly once and the sale's immutable original cost
80.00. Entitlement 1/50.00, due 100.00 and cash 500.00 remain unchanged by disposition.
Repost cannot add another two units; later release must not duplicate the original
return's quantity/cost restoration. An expired, blocked, recalled or unsafe lot
cannot be made available by the return action. Exact non-sellable carrying-value
pool/recognition expectations remain UNRESOLVED until the approved policy is
frozen in a new version; no full valuation pass is possible without them.

**Sources.** STK-09; OPS §8.1; INV §4.5; POL §§5–6; CAT-05; QA §6.

## RSD-005 — supplier-return disposition boundary

**Prerequisite.** U-DISPOSITION must define the permitted customer-return custody
route and its ownership/value treatment; do not create a supplier rule by default.

**Inputs/actions.** Route the actual accepted CORE two units to the approved
non-sellable supplier-return disposition. Inspect custody, available stock,
original source and both customer/supplier financial projections. Retry and try
to claim that customer acceptance/payout or a supplier credit alone proves actual
supplier dispatch. Actual later supplier dispatch/credit/receipt is outside this
focused posting action and requires its own original authorized evidence.

**Expected.** Exactly the two selected returned units have one supplier-return
disposition/custody record; availability remains 2 and source remainder is 0.
Original returned quantity/cost lineage 2/40.00 is retained. No deduction of the
unrelated available two units, invented supplier-owned rejected receipt, supplier
credit/payment, replacement receipt or completed dispatch occurs. Customer refund
due 100.00, entitlement 1/50.00 and cash 500.00 are unchanged. Dispatch, if separately
authorized and actually performed, must use its eligible current custody and
declared carrying-value allocation; supplier credit is a separate financial claim,
never today's refund amount or reversal of an old receipt price. Non-sellable
value recognition remains UNRESOLVED as in RSD-004.

**Sources.** OPS §§8.1/11; INV §§4.5/4.8; POL §5; QA §6; STK-09/RET-04.

## RSD-006 — immutable identity, conversions and exact numeric inputs

**Inputs/actions.** (a) Post TAX's one accepted unit after current price/discount/
tax changes. (b) Post PACK's accepted original one pack after a later controlled
pack-version change. (c) Post MEASURE's accepted 0.25 KG. (d) Attempt zero, negative,
excess and unsupported-precision quantities: CORE 0, -1 or 3 EACH; MEASURE 0.00,
-0.01, 0.26 or 0.251 KG. Attempt an incompatible unit, wrong physical SKU/variant,
wrong original tracked lot or missing required provenance. Exercise an exact
oversized quantity of 9999999999999999999999999999999999999999 EACH and the
configured input/arithmetic bounds; do not silently round, wrap or grant an
allocation.

**Expected.** TAX: original unit refund 44.00, original returned cost 12.00; pool
5/108.00, average 21.60; due 44.00/cash 500.00 unchanged by posting. Original sale
base 100.00, discount 20.00, net 80.00, tax 8.00, paid 88.00 and cost 24.00 persist;
today's hypothetical 84.00 per unit is irrelevant. PACK: original one pack means
3 EACH, not today's 5; add 3/30.00 to make pool 8/130.00 and average 16.25, keeping
original lot L-P1 and unit-conversion version. Remaining original entitlement is
one original pack/3 EACH/45.00; due 45.00/cash 500.00 are unchanged. MEASURE: add
0.25 KG/10.00 to produce 1.00 KG/55.00, average 55.00 per KG; original entitlement
remaining 0.50 KG/50.00 and current due 25.00/cash 500.00 remain unchanged. Invalid
inputs reject atomically with no side effects. Required original tracking proof
cannot be synthesized or relabeled using the current catalog.

**Sources.** OPS §§8.1/10–11; INV §§4.5–4.6; POL §§5–6; CAT-05; QA §§5–6.

## RSD-007 — serial identity

**Prerequisite.** A genuinely configured serialized product and qualified original
local sold-serial history; U-TRACKING cannot be replaced by fabricated capability.

**Inputs/actions.** Post SERIAL's inspected accepted whole unit S-RSD-001. From
reset fixtures attempt another physical serial, a missing/duplicate serial,
fractional 0.5 unit, or the original serial already returned into branch custody.
Retry the valid original operation, then attempt a different operation to consume
the same sold serial again.

**Expected.** Valid post adds exactly serial S-RSD-001, 1 EACH/value 30.00, with
availability 1 and source remainder 0. Original cost 30.00 and sold identity remain
unchanged; refund due CARD 80.00 and cash 500.00 do not move. Invalid identity or
fractional quantity cannot release stock; no second active identity/stock position
or source consumption is created. Identical retry recovers the valid original
result; different source repost rejects. Unsupported actual capability remains
UNRESOLVED/BLOCKED, not a pass using untracked units or newly assigned serials.

**Sources.** CAT-04; OPS §8.1; INV §4.5; POL §6; QA §§5–6.

## RSD-008 — direct Master authority, source ownership and privacy

**Inputs/actions.** Exercise the protected same-device and separate Client paths
with unauthenticated, admitted-device-only, service/admin-only, wrong employee
role, wrong company/branch, wrong return owner and absent/invalid required approval.
Attempt another branch's receipt even within the same company and guessed related
source/destination IDs. A legitimate return operator differs from the original
sale operator; use the permitted original receipt projection without transferring
the original sale. Exercise allowed inventory posting without a purchase-cost
read grant, and another user taking over the shared Client.

**Expected.** Every unauthorized posting fails independently on the Master, even
if Client UI/cached grants permit it. CORE stays 2/80.00, available 2, disposition
remainder 2/40.00, entitlement 1/50.00, due 100.00 and cash 500.00. A cross-branch
return identifies the selling branch only in a permitted projection and never
mutates either branch's entitlement or stock. Authorized source lookup does not
grant general access to another owner's orders or costs. No protected private
result, inspection/customer detail or cost is disclosed to a new user without
current read authority. Posting attribution belongs to the actual handling
employee; original seller/order owner and prior inspection attribution remain
unchanged. A manager or service identity is not an implicit owner/limit bypass.

**Sources.** OPS §§2/8.1/8.3; POL §§1–2/5; AUTH; QA §§2/5/9.

## RSD-009 — revocation and stale/in-flight requests

**Inputs/actions.** (a) Keep a Client with an old permitted screen, grant and live
RPC session; disconnect it while the Master activates employee permission removal,
account disable or session/device revocation. Reconnect/restart with stale state
and directly submit the stock action. (b) At a deterministic barrier before the
uncommitted protected posting boundary, activate withdrawal then release the
handler. (c) Withdraw access after a legitimate durable commit. Recover the
original result through a separately authorized route without retagging its actor.

**Expected.** (a/b) No new posting: CORE remains 2/80.00 and all accepted/money state
unchanged; a historical Client grant or earlier inspection grants no current
stock-post permission. Missing notification/acknowledgement does not defer Master
enforcement. (c) The already committed state remains 4/120.00, source remainder 0,
due 100.00 and cash 500.00; revocation cannot undo the committed effect or an actual
physical observation. Unauthorized result reads/UI state are suppressed. Recovery
preserves the original actor/evidence/operation and cannot grant a fresh posting
or physical payout. For the race, the durable authority/commit order is recorded:
only wholly-before-withdrawal commit or wholly-rejected-after-withdrawal is valid,
never a stale-grant commit after withdrawal or a partial quantity/value effect.

**Sources.** AUTH; POL §1; ORD inspection/history; OBS recovery; QA §§5/9–10.

## RSD-010 — duplicate and materially changed identity

**Inputs/actions.** Submit CORE's two-unit sellable post twice sequentially and
concurrently under the same original identity/content, lose/reorder delivery,
and retry after restart. Then reuse that identity with changed quantity,
disposition/destination, source, evidence or originating actor. Finally use a new
identity to post the already consumed original units.

**Expected.** One original effect set adds 2/40.00; final pool is 4/120.00, source
remainder 0, entitlement 1/50.00, due 100.00 and cash 500.00. Matching retries return
the same original outcome, source/effect/result identities and actor without new
stock, audit-as-new-business, outbox or money effects. Materially changed identity
is conflict/access denial with no mutation and cannot be silently retried as a
weaker operation. A new identity cannot consume the exhausted source again. A
missing response or transport-level “not found” is not proof that earlier work
cannot still commit.

**Sources.** INV §§5.2–5.4; OPS §§5/8.1; ORD history; OBS identity; QA §§2/5/10.

## RSD-011 — competing accepted-stock allocations

**Inputs/actions.** (a) Two currently authorized handlers at a deterministic
barrier each attempt all two remaining CORE units under distinct identities.
(b) Two one-unit requests start with the same observed affected revision. Apply
the required stale-state conflict; refresh the loser and submit its still-valid
one-unit action with a new original identity. (c) Post two independent accepted
returns for different SKUs/sources/destinations while one Client is delayed; use
an independently identified copy of CORE's inventory/source facts for each SKU.
(d) If both routes are approved, race sellable and quarantine postings for the
same two units; no mixed double allocation is permitted.

**Expected.** (a) Exactly one two-unit consumption commits: pool 4/120.00; the loser
is rejected/conflicted, source remainder 0. (b) First valid one-unit commit makes
3/100.00 and remainder 1/20.00; stale competing state does not add a second effect.
After refresh, the exact remaining one-unit action makes 4/120.00 and remainder 0.
(c) Independent valid sources can both progress; each reaches its own 4/120.00,
without shared-source interference or duplicate money. (d) Exactly one chosen
route consumes the two-unit source; winner determines availability 4 (sellable)
or 2 with quarantine 2. No four-unit restoration or simultaneous duplicate route
is possible. In all CORE races entitlement remains 1/50.00, due 100.00 and cash
500.00. Preserve earlier accepted/disposed history and all original cost fragments.

**Sources.** RET-03; INV §§4.5–4.6/5.2; AUTH; QA §§2/5–6/10.

## RSD-012 — failure before durable commit

**Inputs/actions.** Inject bounded production-storage failures before each
meaningful business write/commit boundary of CORE's post: allocation, inventory
quantity/value, immutable result, audit and journal/outbox. Include storage
unavailable/full and failed durable write. Terminate/reopen through the supported
same-Master path and recover the same original identity. A previously committed
physical inspection is retained independently of a later failed stock posting.

**Expected.** Before any durable post, every business view remains CORE 2/80.00,
available 2, source remainder 2/40.00, entitlement 1/50.00, due 100.00 and cash 500.00.
No committed-success response, orphan disposition, consumed source without stock,
stock without original result, or partial value/journal effect is permitted.
Recoverable/unknown infrastructure state is shown honestly; a same-ID retry may
later make the one valid 4/120.00 state exactly once. A real prior inspection is
not falsely labeled never performed because the stock write failed. Known inability
to retain required new evidence cannot produce an unrecorded new-action promise.

**Sources.** INV §5.2; OBS observation/failure semantics; QA §§2/5/7/10.

## RSD-013 — after-commit uncertainty, lifecycle and supported restore

**Inputs/actions.** (a) Commit CORE's post, lose the reply, cancel the UI wait,
partition/reconnect and query/retry the original operation. Restart Master/Client
or reopen the mobile app without WAN. (b) Restart after acceptance but before any
stock post; separately restart after one partial stock post. (c) Restore an
actually supported consistent local synthetic backup containing each selected cut
(accepted/unposted, partially posted, fully posted) through its existing protected
compatibility path. Try incomplete/corrupt/wrong-branch evidence without resetting
the old usable state. This case does not design a new backup system or central
recovery service.

**Expected.** (a) Recovery shows the same 4/120.00 committed state, original result/
actor/source identities, remainder 0, entitlement 1/50.00, due 100.00, cash 500.00 and
durable required journal/outbox. Cancelling a wait is not business cancellation or
permission to post/pay again. Other connected Clients remain independently usable;
the partitioned Client cannot finalize against cached stock. (b/c) An accepted-only
cut reconstructs 2/80.00 and awaiting 2/40.00, a partial cut reconstructs 3/100.00 and
awaiting 1/20.00, and a full cut reconstructs 4/120.00 and awaiting 0. All preserve
the earlier return, accepted entitlement/100.00 pending obligation, original
receipt/cost/inspection history and stable operations. Continue only exact remaining
work. A missing tail/unsupported/corrupt source is explicit unavailable/reconciliation,
never invented unused entitlement, silent reset, replayed stock or zero-loss claim.
New-user UI/recovery does not inherit the prior user's private inspection, credentials
or physical instructions. Record actual recovery coverage and platform limitations.

**Sources.** INV §§5.2–5.4/8/10; ORD history; OBS recovery; QA §§5/7/9–10.

## RSD-014 — pending/unknown refund and linked exchange

**Inputs/actions.** (a) Post stock while CORE's CASH refund 100.00 is due; run the
same stock case with CARD-CORE's external refund pending/unknown. (b) After the
valid stock post, use the existing separately authorized observed payout workflow
to record an actual CASH refund 100.00. (c) For an already valid linked exchange,
retain its existing original return value 100.00 and replacement price 130.00 or
80.00 before/after stock posting. If replacement is unavailable/collection fails,
do not fabricate completion. Full offset/reservation/payout execution belongs to
the independent exchange/refund workflow, not this stock action.

**Expected.** (a) Stock reaches 4/120.00 and source remainder 0 while the original
100.00 due/unknown status remains truthful and recoverable; no actual payout,
external-success attestation, new physical instruction or cash delta is generated
by stock posting. Cash remains 500.00, including the CARD case. (b) Only the actual
authorized cash payout changes cash to 400.00 and due to 0.00; inventory stays
4/120.00 with source remainder 0 and entitlement 1/50.00. (c) Stock action cannot
change the linked allocation/actual financial facts: original restricted offset
100.00 against 130.00 leaves 30.00 actual collection, offset 80.00 against 80.00
leaves 20.00 actual refund from return value 100.00. No spendable balance or invented
replacement stock/sale results. Failed replacement preserves accepted return and
its unresolved financial obligation. Reports/UI distinguish stock completed from
payout/exchange pending; retry/recovery never instructs a repeated physical action.

**Sources.** OPS §§8.1–8.2; INV §4.6; RET-04–07; OBS; QA §§2/5–6.

## RSD-015 — no prepared-food ingredient restoration

**Prerequisite.** FOOD represents a genuinely approved accepted remedy from its
separate applicable policy workflow; this design does not grant food eligibility.

**Inputs/actions.** Attempt to use retail inspected-return posting to restore
FOOD's already prepared/served portion as original ingredients, using either the
old recipe or today's recipe. Retry, refund separately, and restart. Exercise a
non-stock service with an already valid accepted refund. Suitable packaged retail
goods retain their separate configured positive path; the food boundary is not
a blanket rejection of every food-related customer remedy.

**Expected.** No ingredient restoration: flour remains 1.00 KG/value 40.00 and oil
0.50 L/value 30.00. Original flour issue 0.20 KG/8.00 plus oil issue 0.05 L/3.00 and
total prepared cost 11.00 remain in historical evidence; any permitted waste/cost
reclassification happens once, without another negative issue or fictional stock.
Accepted food refund due 60.00 and cash 500.00 are unchanged by rejected stock
restoration; actual separately recorded cash refund 60.00 would make cash 440.00
without changing ingredients. Non-stock service refund creates no physical SKU/
ingredient movement. A stocked finished product, kit or prepared batch does not
implicitly authorize disassembly into ingredients/components. Customer claim,
requested remedy and approved obligation remain visible, including merchant-fault
and continuing-rights handling.

**Sources.** RET-08/12; OPS §§5–8.1/11; INV §§4.5–4.6; POL §§5–6; QA §6.
