# Local pricing original workflow — cases v1

Status: **DRAFT, NOT FROZEN, NOT RUN**. Source keys resolve to precise original
sections in [README.md](README.md#requirement-source-citations). Fixture names and
exact numeric expectations resolve to [fixtures.json](fixtures.json).

## Shared observations and expansion

`current source` means the logical company, branch, product/variant, price context,
eligible rule, relevant company revision and, when applicable, accepted branch
override identity/base revision, exact unit amount and tax interpretation. These
are observable facts, not a requested storage schema. The effective amount alone
is insufficient: a branch price equal to the company price still has a distinct
source until it is reset or superseded. A current query must not choose the last
history row by arrival order or wall time.

Versioned source labels `C-STD-5`/`C-STD-6` refer to revisions5/6 of the same
stable COMP-FOOD/P-RED/V-RED/STANDARD company rule/context. The suffix is a fixture
version label, not a requirement to change stable rule/context identity. Bind
the two source versions to that same relevant identity for supersession; distinct
unrelated contexts cannot satisfy LP-01/04's revision-invalidation oracle.

For each applicable local mutator — receipt, activation, branch set/reset, manual
discount, and the sale/return sentinel — independently run valid, wrong
actor/scope, unsupported boundary, stale revision/approval, identical duplicate,
changed-payload duplicate, concurrency, cancellation, lost-response, pre-commit
failure and post-commit restart variants. Coordinate races by bounded barriers,
not sleeps or retry-until-green. N0/N1/N2 are the baseline; add N3/N4/N5/N7 as
specified below. All integrated observations come from production reads/results
and a fresh storage connection, rather than only the command reply.

Price administration itself changes no sale, collection, refund entitlement,
inventory quantity/value, reservation, kitchen issue, cash/custody movement or
historical paid document. Receipt may retain inbox/status metadata; rejection may
retain a safe refusal/audit/result. Those facts are not successful price activation
or downstream business effects. A price mutator's permitted positive changes are
its one price/configuration transition, immutable original result/audit/history
and applicable durable synchronization/change work. Observe each against a saved
baseline, including after restart and delayed job dispatch.

For every refusal in this document assert the old active source/configuration,
old relevant snapshots and all prohibited business-effect deltas remain exactly
unchanged. No success job, price publication, sale number, charge, stock issue,
refund or cash movement may appear later from that refused command. Unauthenticated
input need not gain a durable business-operation record or reveal private history.
LP-14 covers a conclusive **recorded** business refusal, rather than caching a
transient infrastructure/authentication error as a permanent financial outcome.

## Portable unit and required non-device integration cases

### LP-01 — Receipt is not activation; valid activation is complete

**Sources/scenarios/gates:** S-ACT, S-REV, S-AUTH, S-OP; TAX-01, TAX-03, CFG-05;
N7, Q-DB-03, Q-RES-01. **Layer:** L1 transition contract; L2/L3-local real receipt,
validation, activation and query paths. **Profiles:** N0, N1/N2, N4/N5/N7.
**Fixtures/bindings:** F-BASE, F-REVISION, F-ATOMIC; B-RELEASE/B-PUBLIC/B-DRIVER.

1. Establish company standard 100/r5 and the accepted branch override 120/r5.
   Save the current source, active policy and business-effect baseline.
2. Deliver the legitimate complete 150/r6 release. Pause at the supported receipt
   or staged-but-not-activated boundary. Read from a second admitted client and
   fresh local connection. Repeat with only partial download available.
3. Permit the actual production activation transition, including automatic
   activation where supported. Deliver the same receipt/activation identity twice
   and lose its acknowledgement. Read final state and recover original outcomes.
4. Repeat with the combined price/policy F-ATOMIC release and concurrent readers.

**Exact oracle:** Before activation, the effective price/source remains branch
120 based on company r5; active policy is r5. Receipt/staging is visibly pending,
not applied. A new two-unit unprotected quote at that cut is 240.00. After valid
activation, current source is company standard 150/r6, active release is r6 and
the old 120 override cannot remain effective. Its original facts/results survive.
Combined activation exposes only a complete old price/policy pair or complete new
pair; no mixed price/policy revision. One successful activation transition and
one original result per identity; repeated delivery/ACK failure cannot create a
second transition. Healthy local service stays usable under its complete active
configuration without WAN/standby. No new manual cashier approval is required
merely because connectivity returns. Price administration's business-effect
deltas are zero. Receipt/authentication integration stays UNBOUND without a
qualified real validation input; the arithmetic and state oracle do not change.

### LP-02 — Invalid, incomplete, out-of-order or wrong-source release

**Sources/scenarios/gates:** S-ACT, S-AUTH, S-NUM, S-OP; TAX-01, TAX-07, CFG-03;
N7, Q-SEC-07, Q-DB-03/06. **Layer:** L1, L2, L3-local.
**Profiles:** N0/N1/N2, N4/N5/N7. **Fixtures:** F-BASE/F-REVISION, F-INVALID.
**Bindings:** B-RELEASE/B-PUBLIC/B-DRIVER.

Deliver each distinct invalid fixture using its own identity: another company's
release, another branch's scoped release, unsupported schema, unsupported unit
precision, missing required dependency, conflicting reused receipt identity,
unvalidated source and truncated/incomplete download. Deliver r7 before its
required r6 dependency; then deliver an old r5 package after r6 is already active.
Request activation where the production path allows such a request; retry and
restart each definitive refusal. Do not invent authentication bytes or an invalid
signature algorithm to manufacture the test.

**Exact oracle:** An invalid candidate is unapplied with a safe specific recorded
reason/recovery route. On F-BASE the complete active state is still company r5,
branch effective 120, policy r5. If r6 already activated it remains company 150/r6.
No old or out-of-order arrival silently rolls it back, no unrelated valid override
is removed, and the local service remains usable. An out-of-order dependency is
pending or explicitly refused with missing-data/fresh-manifest guidance, never
declared applied with an incomplete configuration. Same receipt identity with
changed content is a conflict; legitimate repeated identical content has one
original status. Retained refusal/inbox metadata is allowed; positive effects and
later automatic application of the definitively refused candidate are absent.

### LP-03 — Branch set, equal-value override and inheritance/reset

**Sources/scenarios/gates:** S-REV, S-RESET, S-AUTH, S-OP; TAX-01/02/07, CFG-03;
Q-DB-03, Q-RES-02. **Layer:** L1, L2, L3-local. **Profiles:** N0/N1/N2/N4/N5.
**Fixtures:** F-BASE, F-REVISION; B-PUBLIC/B-DRIVER.

Starting with company 100/r5 and no branch override, E-A1 sets standard 120
against r5. Query company base, branch A1/A2, unrelated product/context/variant
and original history/result. Reset that context through the production inheritance
entry point. Separately set an override of exactly 100/r5 and query its source
before and after reset. Activate company 150/r6, set 160 against r6, then reset.

**Exact oracle:** Set120 gives A1 source `O-STD-5`/base r5/120; company base and
A2 remain 100/r5. Reset gives A1 company standard 100/r5 without erasing the
accepted original 120 facts/result. Equal-value override remains a branch-source
100/r5 until reset, after which its source is company r5. Set160 after r6 gives
source `O-STD-6`/base r6/160; reset returns company 150/r6, never the obsolete
120/r5. P-OTHER remains branch60/r2 and V-BLUE branch90/r4. Distinct accepted
mutations have distinct identities; identical retry preserves its original result
and creates no duplicate history or other business effects.

### LP-04 — Only the exact relevant company revision invalidates an override

**Sources/scenarios/gates:** S-REV, S-RESET, S-CONTEXT, S-ACT; TAX-01/02,
PRC-01; Q-RES-01/02. **Layer:** L1, L2, L3-local. **Profiles:** N0/N1/N2/N4/N7.
**Fixtures:** F-REVISION/F-SCOPE, F-CONTEXTS; B-RELEASE/B-PUBLIC.

Activate the standard P-RED r6 company150 update on A1 only. Attempt a delayed
offline edit of 125 based on r5 with a **new** operation ID. Independently change
an unrelated product name or policy field without publishing a relevant price
revision. Then publish/activate a price update for only one enabled context or
variant, repeating the fixture's context/variant rows.

**Exact oracle:** Standard P-RED becomes company150/r6. The late r5 edit is a
stale-revision refusal and cannot restore120 or apply125. P-OTHER remains60,
V-BLUE remains90, and P-RED delivery override140/base delivery-r3 remains140
when only standard changes. A1's override never changes A2's effective price;
A2 remains its own activated100/r5 until its own valid activation. An unrelated
name/policy change does not reset any valid context override. For each isolated
context update, only its exact company/product-or-variant/context revision
supersedes the matching override. Original source/result facts are retained.

### LP-05 — All configured context classes select an exact current source

**Sources/scenarios/gates:** S-CONTEXT, S-REV, S-NUM; PRC-01, TAX-02/04/06.
**Layer:** L1, L2, L3-local query/quote. **Profiles:** N0/N1/N2/N4.
**Fixture:** F-CONTEXTS/F-TAX; B-PUBLIC.

For every `context_queries` row, run administrative preview, activate the valid
fixture, then query/quote using its channel, quantity, product/variant and instant.
Repeat with reversed input/rule-storage order, a refreshed session and a second
admitted device. Verify exact source plus competing-rule explanation, not only
the payable. Run the default channel phase before explicitly enabling optional
channel prices. The fixture's semantic priority is declared, not inferred from
which numeric priority value a production API happens to use.

**Exact oracle:** Default dine-in/takeaway/delivery each use standard100/r5.
Explicit enabled contexts select dine-in110, takeaway90 and delivery130 with the
fixture's exact context/revision. Five units at the declared tier95 total475.00;
four standard units total400.00. A dated rule queried strictly inside its period
uses75, while strictly before/after it uses100. Declared product-over-category
priority selects100; the expressly higher-priority V-BLUE rule selects85.
All source identities/revisions in the fixture match preview and runtime. A
context with no eligible channel rule uses configured standard fallback, rather
than an arbitrary neighboring context. Mixed-tax fixture rows produce net200,
tax28, payable228.00, preserving inclusion separately from tax rate/category.
No hidden takeaway delivery charge is introduced. Endpoint inclusivity and an
otherwise tied rule's exact winning source are confined to LP-06/B-ORDER.

### LP-06 — Stable preview, declared precedence and incompatible overlaps

**Sources/scenarios/gates:** S-CONTEXT, S-ACT, S-SNAPSHOT; PRC-01/02,
TAX-03; Q-RES-02, Q-SEC-07. **Layer:** L1/L2; L3-local activation when bound.
**Profiles:** N0/N1/N2/N4/N7. **Fixture:** F-PREVIEW; B-ORDER/B-RELEASE.

Permute an eligible category90 rule and an explicitly higher-priority product100
rule, with a protected original quote120. Preview and activate the valid declared
precedence. Preview the separately declared incompatible overlap fixture. For
two eligible otherwise tied100 rules, query repeatedly through retries/devices
and input order changes; execute the exact-source tie assertion only after the
public rule-ID ordering is independently bound and separately frozen.

**Exact oracle:** Valid declared precedence always selects product100 and its
exact source, explains the competing category90, and keeps protected quote120.
The incompatible overlap is visibly flagged in preview; a candidate failing the
published required validation rule remains unapplied with old healthy state.
Do not classify every overlap as incompatible or invent a global optimizer.
Equal eligible tie rules always give100 and one stable source across permutations,
but the exact source winner is **UNBOUND** until B-ORDER supplies documented
direction. A production result cannot be used to author that expected winner.
Likewise, date endpoint variants remain UNBOUND until original/public semantics
are supplied; non-boundary LP-05 arithmetic is already concrete.

### LP-07 — Company authority and local employee permission are separate

**Sources/scenarios/gates:** S-AUTH, S-ACT, S-REV, S-SEC, S-OP; TAX-07,
CFG-03/05/06/08; Q-SEC-01/04/06/09. **Layer:** L1/L2/L3-local.
**Profiles:** N0/N1/N2/N4/N7. **Fixture:** F-AUTH/F-BASE; B-PUBLIC/B-RELEASE.

Run each `authority_matrix` row through the direct production set/reset,
activation/receipt and protected history/read paths where applicable. Test a
valid admitted device without a branch user, expired/disabled local session,
wrong branch/company, company admin with no separate branch account, generic
manager without an explicit action grant, explicit company deny despite employee
grant, company allow without employee grant, out-of-scope context and an attempt
to elevate the author's own policy. A local branch grant does not authorize
company publication. Client-supplied actor/scope values cannot enlarge authority.

**Exact oracle:** Only company-policy-allowed **and** appropriately granted local
branch actors perform the local action. Trusted admission/session determine scope.
The legitimate company release source is independently validated; a cashier or
manager cannot manufacture it. A central admin title is not a local employee
account. Each denial has a safe stable error/resolution and zero positive effects;
foreign histories/current sources/private fields are not serialized or cached.
Unknown grants/omitted ceilings do not become unlimited permission. Current local
policy remains enforceable offline; a merely pending central revocation is not
reported as already applied. Valid ordinary checkout remains available to an
otherwise enabled cashier even when an optional admin limit is unresolved.

### LP-08 — Price reduction authorization, both ceilings and bound approvals

**Sources/scenarios/gates:** S-AUTH, S-NUM, S-CONTEXT, S-SEC; CFG-01/02/03/04/08,
PRC-02; Q-SEC-05, Q-RES-01. **Layer:** L1/L2/L3-local.
**Profiles:** N0/N1/N2/N4/N7. **Fixture:** F-LIMITS/F-APPROVAL; B-PUBLIC.

Use one unpromoted, tax-free unit with effective current price100 and no charges.
Run every ceiling row on a fresh quote/operation. Exercise direct manual entry,
approval and permitted keyboard/touch entry through the same authorization path.
Test missing limit versus explicitly company-authorized no monetary ceiling.
Approve the original one-line discount20/requestor E-A1/version Q1; then change
amount, affected line, requestor, branch, action, reason or document version.
Test M-A1 approving another actor and named S-A1's self-approval for only the
expressly granted manual-line-discount action.

**Exact oracle:** Discount20 gives amount20 and20%, payable80.00 and one original
allocation. At ceilings20/20 it is allowed;20.01 is refused. Discount16 at
amount ceiling15/percentage20 is refused despite16% being below20%; discount11
at amount20/percentage10 is refused despite amount11 being below20. Both limits
apply to request and approval. Missing configuration never means unlimited;
explicit no-ceiling permission still requires action/scope authority. Any changed
approval-bound fact invalidates the grant and leaves the prior quote unchanged.
The valid action records E-A1 as actor and M-A1 as approver without switching
identity or cash custody. Named self-approval authorizes only its bounded action;
it cannot approve company policy, branch-price administration or master recovery.
Manual entry cannot evade a promotion cap or stacking permission. This original
discount fixture does not claim a universal formula for increases or branch
override deviations; that additional exact oracle is B-DEVIATION, not guessed.

### LP-09 — Activated policy and price races have one permitted ordering

**Sources/scenarios/gates:** S-ACT, S-AUTH, S-REV, S-SEC, S-OP; TAX-01/03,
CFG-05; Q-RES-01, Q-DB-03, Q-SEC-06. **Layer:** L1/L2/L3-local.
**Profiles:** N0/N1/N2/N4/N5/N7. **Fixture:** F-ATOMIC/F-REVISION.
**Bindings:** B-RELEASE/B-PUBLIC/B-DRIVER.

Race E-A1's branch125/base-r5 operation against atomic activation of company
150/r6 with policy r6 disabling branch set. Barrier readers at the old, proposed
write and new configuration cuts. Keep E-A1's prior session active and its old
private query cursor/cache open. Repeat with both deliveries duplicated and a
lost reply. Separately race reset against a relevant company activation.

**Exact oracle:** The edit either commits before activation, with original
result125/base-r5 preserved and later current company150/r6, or it is refused
after activation without a successful override125. Current final source after
activation is company150/r6 in both permitted orderings. Readers see a complete
old state (120 or a preceding accepted125, policy5) or complete new state
(150, policy6), never new price/old permission or old price/new permission.
Old tokens do not retain branch-edit authority after activation. Protected
queries/subscriptions/caches/cursors revalidate access. Reset before r6 returns
its original company100/r5 result, with later current150/r6; reset after r6, if
still authorized, returns150/r6. A refusal cannot erase prior valid originals.

### LP-10 — Protected snapshots, eligible repricing and collection locks

**Sources/scenarios/gates:** S-SNAPSHOT, S-REV, S-OP, S-ACT; TAX-03,
PRC-01/04; Q-RES-01/02. **Layer:** L1/L2/L3-local; actual displayed amount
verified separately by LP-N02/N04. **Profiles:** N0/N1/N2/N4/N5/N7.
**Fixture:** F-ORDERS/F-REVISION; B-RELEASE/B-PUBLIC.

Create the fixture's two-unit120 lines through actual order paths. Exercise
default preserve policy and explicitly enabled eligible-open-order repricing
separately. Activate company150/r6. Query customer-committed quote, collection
lock, partially collected order, posted sale and eligible unpaid unlocked
draft/parked order. Add a new150 line to the permitted protected open order.
Race the eligible draft's collection lock against activation/repricing.

**Exact oracle:** Protected two-unit line/lock/paid original remains240.00 with
the old exact120 source, quantity/unit, tax/discount/charge interpretation and
original actor. Default preserved draft remains240.00. Explicitly eligible
repricing gives two-unit300.00, a new order revision and recoverable visible
change before collection; prior original facts are retained. New one-unit line
uses150/r6; preserved old240 plus new150 totals390.00. A stale client cannot
silently collect240 after its eligible payable becomes300. The lock race permits
locked240 protected from later activation, or reprice300 followed by lock300;
it never silently replaces an existing lock240 with300. No posted or partially
collected document is rewritten or money moved by price activation itself.

### LP-11 — Original paid price controls one same-branch return

**Sources/scenarios/gates:** S-RETURN, S-SNAPSHOT, S-OP, S-REV; RET-09,
TAX-03, REL-04; Q-DB-03, Q-RES-02/09. **Layer:** L1/L2/L3-local production
sale/return/refund paths; physical custody is LP-N04. **Profiles:** N0/N1/N2/N4/N5.
**Fixture:** F-SALE-RETURN; B-PUBLIC/B-DRIVER.

From synthetic stock10/value400 and synthetic recorded opening cash1000, sell
two units at branch120/r5 with recorded cash240 and original unit cost40.
Activate company150/r6. An authorized same-branch operator accepts one unit
under the fixture's permitted return policy, records successful inspection and
one actual synthetic cash-refund outcome120. Retry the original refund identity
after lost response/restart. Query the original receipt, retained unit entitlement,
new return/refund, stock/cost and recorded drawer independently.

**Exact oracle:** Original sale payable/collection240.00, unit120 and source r5
remain unchanged; original sale cost80 is not recalculated. The returned unit's
refund is120.00, not150.00; remaining entitlement is one unit/120.00. Sale stock
is8/value320; released inspected return gives9/value360. Recorded drawer becomes
1000+240−120=1120.00, one refund cash movement only. Return acceptance alone
does not assert actual refund cash or release uninspected stock. The new return
actor does not relabel the sale. Cross-branch return or a second independent
refund consuming the same already-used entitlement is refused with zero effects.
Synthetic cash ledger evidence does not prove real cash possession.

### LP-12 — Exact precision, authoritative weighted price and supplier cost

**Sources/scenarios/gates:** S-NUM, S-WEIGHT-COST, S-REV, S-OP; STK-05,
CAT-03, PRC-06, TAX-04; Q-SEC-07, Q-DB-03. **Layer:** L1/L2, L3-local quote
and validation; raw barcode/peripheral binding is LP-N04.
**Profiles:** N0/N1/N2/N4/N5. **Fixture:** F-NUMERIC/F-WEIGHT-COST/F-TAX.

Run supported exact-price/quantity fixtures and independently reject excessive
precision, nonfinite input and posted minor-unit overflow before mutation. Quote
decoded0.250000 kg at current100 and again after150/r6 activation. Supply a
price-encoded old amount25 without a company-approved embedded-price context.
Change approved supplier unit cost40→50 without publishing a selling-price
release; query current source and historical sale snapshot again.

**Exact oracle:** Price100.00500000 at quantity1 posts100.01 under the fixture's
default half-up monetary boundary while retaining exact unit price; price
100.00000001 posts100.00 without losing its original exact source amount.
Nine fractional unit-price digits, seven quantity fractional digits, NaN,
infinity and max signed64 minor+1 are explicit validation refusals, not silent
rounding/overflow. 0.250000×100=25.00 and0.250000×150=37.50. An old encoded25
cannot finalize a new current37.50 sale: require the original explicit validated
context or relabel/reweigh resolution; never treat it as a free-form override.
Supplier cost50 leaves selling source150/r6 and old posted price/cost unchanged;
no automatic company price release/branch override is created. TAX-04 remains
net200, tax28, payable228.00. Actual raw barcode/checksum format is UNBOUND until
the approved production format is supplied; the decoded arithmetic is concrete.

### LP-13 — Original successful operation survives newer current state

**Sources/scenarios/gates:** S-OP, S-REV, S-RECOVERY, S-SEC; TAX-01,
REL-04/08/09; Q-RES-02, Q-SEC-04/09. **Layer:** L1/L2/L3-local.
**Profiles:** N0/N1/N2/N3/N4/N5/N6. **Fixture:** F-OPERATIONS/F-REVISION.

Run each bound receipt/activation/set/reset operation to a known committed
result, retain its original semantic input/actor/result identity, then make the
fixture's later valid price transition. Retry/query the original ID with the same
input after session refresh, reconnect, restart and a supported schema restore.
Where a separately approved authority change already occurred, recover from the
coherent checkpoint through fresh authorized admission/session. Then reuse the
ID with a changed amount, target context/revision or originating actor.

**Exact oracle:** Original set120/r5 stays the original120 result even when
current150/r6; original reset-to100/r5 stays100 even when current150/r6. Original
activation r6 stays the originalr6 result after a newer activation. Source/result
IDs, affected original revisions, actor and original numeric/snapshot versions
remain unchanged; independent current query truthfully returns the newer state.
Same identity/input has one successful business transition and no new downstream
effects. Changing transient transport identity or an approved routing epoch is
not changed business input. Different semantic input/actor is conflict/access
denial and cannot overwrite/adopt the original. An authorized supervisor's recovery
projection, when allowed, retains the original actor and does not grant fresh
unrelated work. Missing unreplicated outcome stays an explicit gap/reconciliation
state; it is not evidence that a new operation may repeat the old effect.

### LP-14 — A recorded original refusal never becomes later business success

**Sources/scenarios/gates:** S-OP, S-AUTH, S-REV, S-SEC; CFG-01/02/03/05,
TAX-01; Q-RES-02, Q-DB-03. **Layer:** L1/L2/L3-local.
**Profiles:** N0/N1/N2/N4/N5/N7. **Fixture:** F-REFUSAL/F-BASE.

Obtain a conclusive recorded business REJECTED result for an admitted authorized
originator's limit-exceeding/stale business request. Save its original identity,
semantic input, safe error/result and baseline. Make a separately valid policy
or revision change so the business value could now be accepted under a **fresh**
request. Retry/query the original refusal ID after restart and delayed jobs. Then
refresh state and submit the legitimate revised request using a new ID. Repeat a
changed input under the original ID.

**Exact oracle:** The original conclusive recorded refusal remains the same
original refusal; it never gains an override, discount, activation, sale or other
business effect. Original safe error/result identity is not rewritten to reflect
today's permissions/price. No successful job appears later from that ID. A
changed payload under it is a mismatch, not a repair. A newly authorized request
with a new ID may commit once under current policy and has distinct attribution/
history. A pre-conclusion transient failure/NOT_RECORDED is instead recoverable
with the same ID under LP-15; do not manufacture a permanent refusal from an
unknown transport outcome.

### LP-15 — Failure, cancellation, restart and coherent local recovery

**Sources/scenarios/gates:** S-OP, S-RECOVERY, S-SEC, S-ACT; REL-03/04/08/09/10;
Q-DB-03/04/06/09/10, Q-RES-02/08/09/10/13. **Layer:** L2/L3-local production
runtime/driver; pure transition variants L1. **Profiles:** N0/N1/N2/N3/N4/N5.
**Fixture:** F-OPERATIONS/F-RECOVERY; B-DRIVER/B-PUBLIC/B-RELEASE.

For receipt, activation, set/reset and the sentinel, inject a bounded supported
fault before durable commit and separately after commit/before response. Cancel
the requester or close/log out its UI after submission; restart the actual local
runtime and reconnect. Resolve through original operation identity, then dispatch
durable jobs. Create/restore a supported coherent local checkpoint containing
active/pending price/policy dependencies, old results/refusals, history and locks.
Reject truncated/corrupt/wrong-scope/unsupported restore inputs using the actual
qualified recovery contract without modifying preserved old evidence.

**Exact oracle:** Pre-commit failure has no successful effect or success response;
no conclusive result/unknown state authorizes a new identity. Healing and retrying
the original ID may produce one valid commit. Post-commit failure recovers the
same original result/actor exactly once. Price/source, operation result, applicable
audit/history and durable change/sync work are all present or absent together at
the commit boundary. Cancellation/user switch cannot retag or duplicate it, nor
expose its private data to the next user. Coherent restore retains both current
source and original results/history/snapshots, with fresh sessions and target
identity; no old bearer-token resurrection or private-device-key cloning.
Invalid restore leaves the old usable state intact and reports a specific gap.
Unsupported historic readers cannot fabricate current-format originals. A
checkpoint missing a tail reports the exact missing coverage; no zero-loss claim.
Physical shutdown/flush behavior and native lifecycle remain LP-N03/N05.

### LP-16 — Retained price history has a fixed authorized cut and exact source

**Sources/scenarios/gates:** S-READ, S-REV, S-RESET, S-OP, S-RECOVERY;
TAX-01/02, REL-04; Q-DB-07, Q-RES-02. **Layer:** L1 projection invariants,
L2/L3-local real query/snapshot/pagination. **Profiles:** N0/N1/N2/N4/N5.
**Fixture:** F-HISTORY; B-HISTORY/B-PUBLIC/B-DRIVER.

Create the fixture's logical retained facts H1–H4 through valid production
price transitions. Capture the consistent authorized history snapshot/cut after
H4, request a page with row budget2, then commit H5 reset before requesting the
remaining page at that original cut. Query current source separately and obtain
a fresh consistent cut. Repeat the original page/cursor request, restart between
pages and add unrelated company/branch/context history. Use the published stable
indexed ordering; the fixture's chronology follows authoritative sequence, not
arrival/time. Non-price audit/status records are separately classified.

**Exact oracle:** At the H4 cut the selected logical retained price facts are
exactly H1/H2/H3/H4, each once, with unchanged original amounts100/120/150/160
and revisions/source identities. In ascending sequence pages are H1,H2 then
H3,H4; in a published descending sort they are H4,H3 thenH2,H1. H5 cannot leak
into that fixed cut or cause a duplicate/gap. Repeated page/cursor delivers the
same selected records. A cut-associated source after H4 is branch160/base-r6;
the live independent current source after H5 is company150/r6, and a fresh cut
includes H1–H5. Their freshness/cut distinction is explicit. The reset preserves
old120 and160 results/history; current source is not selected from a superseded
record, time order, unrelated product or the numerically largest override. Bound
production row kinds may include safe extra non-price audit metadata; they cannot
replace, duplicate or omit any of the five selected price facts.

### LP-17 — Empty/boundary pages, scope, expiry and exact cut arithmetic

**Sources/scenarios/gates:** S-READ, S-NUM, S-AUTH, S-SEC; TAX-07,
CFG-05/06; Q-DB-07, Q-SEC-06/07/09. **Layer:** L1/L2/L3-local.
**Profiles:** N0/N1/N2/N4/N7. **Fixture:** F-HISTORY-BOUNDS; B-HISTORY/B-RETENTION.

For zero, one, two and three selected retained records, request row budget2 and
the bound supported byte budget. Request a next page at the captured cut and
verify termination/repeated-page behavior. Query with foreign company/branch,
unrelated variant/context and a guessed cursor. Activate a read permission
revocation while an old authorized cursor/cache/subscription is held. Exercise
the published expired-journal-cursor route separately from retained-price
record retention. Round-trip/compare the exact fixture sequence values around
2^53 and the signed64 bound in the production public serialization contract.

**Exact oracle:** Selected record counts are0/1/2/3, with no duplicate/gap, page
rows never above2 and serialized response bytes never above the requested
supported budget. Zero/terminal page does not repeat an infinite non-progressing
cursor. Oversized inputs/results fail safely or use the declared bounded route;
never silently truncate an original. Other scope/context is absent; after
revocation a saved cursor is not continuing authority and private cached data
is removed/revalidated. Expired journal cursor gives CURSOR_EXPIRED with a fresh
authorized snapshot route rather than silently incomplete history. Expiry does
not itself authorize deleting retained receipts/results or unresolved evidence.
9007199254740992 and9007199254740993 remain distinct and ordered by one;
9223372036854775807 is exact, its increment is refused before writing, and wall
clock cannot substitute for sequence ordering. Actual retention duration is
B-RETENTION, not an invented short price-history TTL.

### LP-18 — Indexed retained-history reads remain bounded at original P2 scale

**Sources/scenarios/gates:** S-READ, S-SCALE, S-REV, S-OP; TAX-01/02,
PRC-01, REL-04; Q-DB-07, Q-PERF-01/02/06, Q-RES-11.
**Layer:** L2/L3-local actual production storage/query and controlled load.
**Profiles:** N1/N2/N4/N5; no central or SDK operations are required by the design.
**Fixture:** F-SCALE; B-HISTORY/B-DRIVER/B-PUBLIC.

Provision the original synthetic P2 shape through qualified fixture setup:
100,000 active SKUs, one million retained journal events and250,000 locally
queued events, including the fixture's target price facts and isolated decoys.
Measure actual scoped history/current-price/product queries and query plans,
iterate the target fixed cut with bounded rows/bytes, cancel/resume a reader and
restart between pages. While a long reader remains active, submit an authorized
foreground current-revision price command or order/quote mutation with bounded
coordination and inspect its durable outcome. Use all production durability
settings. No artificial unbounded export is needed to inspect a page.

**Exact oracle:** Target company100/r5,640 accepted target overrides
100.01…106.40 and one reset are retained as642 selected logical price facts,
each once at the final captured cut, without decoy leakage. The current source
is company100/r5; original first override result remains100.01. Each page respects
both published count/byte budgets; memory/resource counts return to their bound
after warm-up and repeated cancellation/teardown rather than retaining total
history. Actual query plans/measured paths demonstrate justified scoped indexes
at P2; the design prescribes no particular schema/index columns. The foreground
writer commits a permitted exact result without indefinite reader starvation or
replayed jobs. Record actual elapsed time/resource usage. Original provisional
lookup p95≤150ms and local-command p95≤500ms/p99≤1s apply only under their
qualified measurement profiles; no new universal history-query latency is
invented. Lower capacity or missing indexes is a gap/failure, not a PASS obtained
by deleting retention or reducing the original P2 workload.

## Separate native/device/custody campaign

All rows below start **NOT RUN / B-NATIVE UNBOUND**. Before execution record exact
candidate revision/build, named device, OS version and **supported minimum OS**,
driver/adapter, master/client role, authenticated local accounts/package fixture,
network profile and unchanged expected result. Windows/macOS/Android/iPhone/iPad
apply in all required roles; physical iPhone/iPad qualification requires physical
devices. Owner/device acceptance is separately tracked under S-DIRECTIVE.

### LP-N01 — CMP administration status and the local/central boundary

**Sources/scenarios/gates:** S-ACT, S-AUTH, S-PLATFORM, S-DIRECTIVE;
TAX-01/02, CFG-05, UX-05, Q-UX-10. **Layer:** L4/L6.
**Platforms/minimum OS:** CMP-ADMIN on Windows/macOS/Android/iPhone/iPad;
each minimum OS UNBOUND. **Profiles:** N1/N2/N7.

With qualified preprovisioned local inputs, inspect price preview/source,
received/staged/active status and the branch editor's set/reset workflow through
the installed CMP UI. Work offline in company administration and create a local
draft using the existing authorized UI. Switch between separate company-admin
and branch-local accounts and inspect privacy/status. Expectations are unchanged
LP-01/03/05/07 amounts, revisions and denials; staged/draft is visibly pending,
not published/applied. Ordinary company administration needs no developer console.
No manual cashier approval is added just for reconnect. Real central publication,
central acceptance and remote reporting portions remain CENTRAL-DEFERRED; a
synthetic local package cannot prove them.

### LP-N02 — Actual adapters, supported pairings and displayed collection amount

**Sources/scenarios/gates:** S-PLATFORM, S-SNAPSHOT, S-AUTH, S-OP;
TAX-01/03, PRC-01, REL-01/03, Q-SEC-02/04, Q-UX-05.
**Layer:** L3/L4/L6. **Platforms/minimum OS:** All required master/client
Windows/macOS/Android/iPhone/iPad pairings, minimum OS per role UNBOUND.
**Profiles:** N1/N2/N3/N4/N7.

Run LP-01/03/07/09/10/13 through protected one-device access and authenticated
real LAN transport, with one client partitioned while another remains connected.
Exercise duplicate taps/key repeats, Back, logout/user switch and reconnect.
Expected displayed and durable prices are120 before r6 activation,150 afterward;
protected two-unit240 and eligible repriced300 are shown before collection.
The locked quote is unchanged under LP-10's race alternatives. No partitioned
client independently finalizes or creates a new financial writer. Pending
original operations survive UI/session changes without another submit/effect,
and wrong-scope paths expose no private source/history. Simulator-only evidence
does not qualify physical devices or missing pairings.

### LP-N03 — Actual mobile/desktop lifecycle and shutdown durability

**Sources/scenarios/gates:** S-RECOVERY, S-PLATFORM, S-OP; REL-04/07/10,
Q-DB-04/06, Q-RES-02/09. **Layer:** L4/L6.
**Platforms/minimum OS:** Desktop supervised master and Android/iPhone/iPad
master/client, minimum OS and hosting policy UNBOUND. **Profiles:** N2/N4/N5.

With an actual submitted price/activation/reset identity, exercise supported
window closure, lock/background, force-stop/OS termination and reopening;
separately perform actual device shutdown at the supported durable fault cuts.
Use LP-15's exact old-state/no-commit or original-state/one-commit alternatives.
Report actual service availability under each OS policy. Reopening resumes only
its still-active role; logout/window closure must not incorrectly retire a
supervised desktop master. No native lifecycle event changes original actor,
silently activates an invalid package or grants another client writer authority.
Record actual device/storage flush limitations; JVM process tests are separate.

### LP-N04 — Arabic/English, real scale/barcode and cash/receipt custody

**Sources/scenarios/gates:** S-PLATFORM, S-WEIGHT-COST, S-SNAPSHOT, S-RETURN;
UX-05, CAT-03, STK-05, RET-09, Q-UX-02/03/05/09.
**Layer:** L4/L6. **Platforms/minimum OS:** Supported named UI targets and
selected scale/scanner/receipt/drawer hardware, all bindings/minimum OS UNBOUND.
**Profiles:** N1/N2/N4/N7/N8.

Execute the unchanged0.250000 kg25→37.50 and old encoded25 refusal from LP-12
using the approved raw barcode format and real named peripheral. Verify Arabic
RTL/English LTR amounts, tax inclusion/source/competing-rule preview, price
history paging, scanner focus, keyboard/touch/assistive paths and receipt text.
With witnessed synthetic cash1000, receive actual240, accept/inspect one return
and physically refund120 once under LP-11; interrupt printer/scale/refund paths
and recover the original identity. Witnessed remaining cash is1120, original
receipt remains unit120/total240 and return amount120 despite current150.
Return acceptance/print status alone is not physical refund proof; uncertain
physical outcome remains unresolved rather than automatically refunded again.
No untranslated fallback, changed numeral interpretation, hidden source change
or keyboard bypass of authorization is accepted.

### LP-N05 — Native local restore with preserved originals and truthful gaps

**Sources/scenarios/gates:** S-RECOVERY, S-OP, S-SEC, S-DIRECTIVE;
REL-04/08/09/10, Q-DB-09/10, Q-RES-08/09/10/13.
**Layer:** L4/L6. **Platforms/minimum OS:** Each required native production
driver/recovery target, minimum OS and qualified backup custody UNBOUND.
**Profiles:** N2/N5; N6 only after separately approved genuine role transfer.

Create a qualified coherent **local** checkpoint of LP-13/14/15/16, with
current150/r6, original set120/r5, original reset-to100/r5, recorded refusal,
pending legitimate package/lock and retained history. Restore using actual native
production recovery and fresh admitted sessions, preserving existing evidence.
Expect unchanged original results/snapshots and current150 source as in the
portable cases. Test corrupt/truncated/wrong-scope/old-supported-schema inputs;
invalid restore cannot discard the old usable state. A deliberately incomplete
independent checkpoint discloses its exact cut and possible missing tail without
inventing success/repeating unknown effects. No private-device-key cloning, old
token resurrection or automatic activation of a replacement writer is accepted.
Central recovery implementation/verification remains CENTRAL-DEFERRED.
