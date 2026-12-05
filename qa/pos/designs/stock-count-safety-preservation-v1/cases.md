# Frozen cases — stock-count safety preservation v1

Execution for every case: **NOT RUN**. Inputs and numbers are in fixtures.json.
Reference aliases and layer definitions are in README.md.

## Common assertions and setup

Use isolated synthetic branch stock with current valid local authority and
explicit count/adjustment grants, required approvals and reasons. Every positive
count is physically verified for its stated scope/cut. No safety clearance,
payment resolution, disposal or reservation cancellation accompanies a count.
The historical sale occurred before the lot became unsafe. No external bank
action or real money is performed.

For each successful adjustment, verify the counted observation, cut, signed
derived quantity adjustment, originating identities and distinct current stock.
Keep original receipt quantity 12, historical sale quantity 2, sale/confirmed
collection 1,000 minor and historical issued cost 400 minor unchanged. A count
creates **zero** new sales, collections, refunds, supplier settlements or stock
issues purporting to be a sale. A real count-loss adjustment is not such an issue.
Preserve preexisting safety evidence and its scope; a current remaining quantity
must not overwrite the original evidence/document quantity.

For a rejected command, assert zero new quantity/value adjustments, reservations,
sales, tender/refund/settlement effects and stock-changing outbox work. Existing
documents, claims and physical-payment evidence stay intact. A rejection result
or security audit may be recorded; do not require all audit row counts to stay
zero. Require a stable, safely scoped business error and resolution guidance,
not a transport exception or false success. DOM §5.4's codes are representative
error families, not an assumed current API spelling.

## SCS-P01 — bounded mixed-stock selection

**Sources:** ACC STK-01/02/04, CAT-05; OPS §8; DOM §4.5; Q §§3/6.
**Layers:** L1 production planner; L2/L3 for the corresponding eligible snapshot.
**Fixture:** F-SELECT; repeat for each of the four unsafe reasons.

Given unsafe lot U has 7 units and independently released, unexpired lot G has
6 units of which 2 are reserved, read available stock and request allocation:

| Independent request from the same initial snapshot | Exact outcome |
| --- | --- |
| Read quantities | Physical total 13; unsafe U 7; G reserved 2; available 4. Do not sum reserved units into physical stock. |
| Allocate 4 | All 4 come from G, zero from U; after reservation physical 13, total reserved 6, available 0. A planner returns this plan without committing it; the real command commits it once. |
| Allocate 5 | Reject shortage before asking for collection; zero effects. |
| Explicitly select 1 from U | Reject non-sellable lot; zero effects, even with manager approval. |

At L2, concurrent requests for the last 4 may have only one successful allocation
of 4; the other rejects with current shortage information. Snapshot states are
the fixture precondition, not a prescribed post-count review policy.

## SCS-C01 — a shortage must not clear a preexisting restriction

**Sources:** ACC STK-04/07, CAT-05; OPS §11; CAT §6; DOM §4.5; Q §§2/6.
**Layers:** L1 quantity/selection boundaries; L2/L3 completed count workflow.
**Fixture:** F-COUNT; each of RECALL, EXPIRED, BLOCKED and QUARANTINED independently.

Capture book quantity 10, physically verify 7 in the same lot/location, then
complete the authorized controlled adjustment with no intervening movements.
Expected: adjustment **-3**, current physical **7**, available **0**, reserved
**0**, and all surviving 7 still excluded by their preexisting safety reason.
Record the shortage/adjustment with provenance, not a receipt rewrite from 12 to
9 or a fictional sale of 3. Selecting one surviving unit rejects without effects.

The bounded quantity matrix independently substitutes observed counts **1, 7,
10**: adjustments **-9, -3, 0**; current physical **1, 7, 10**; available **0**
in all 12 reason/count combinations. For the zero-variance count, require no net
stock change; do not prescribe whether a zero-delta movement row exists. The
full durable workflow must at least cover the 10→7 case for each reason.

## SCS-C02 — preserve reserved claims and unknown-money evidence

**Sources:** ACC STK-04/07/08; OPS §8/§11; DOM §4.5/§5.3; Q-RES-12.
**Layers:** L1 plan invariants; L2/L3, then SCS-D01 restart.
**Fixture:** F-CLAIMS; four unsafe reasons × the two reservation variants.

A reservation of 4 was validly created while the lot was released; the lot later
became unsafe. Physical stock is 10. Verify a count of 8 and post adjustment -2.
Expected: physical **8**, unsafe physical **8**, claim/reservation **4** unchanged,
available **0**. The four reserved units are part of those eight, not twelve
physical units. Original order, allocation, actor, operation, collection lock,
quoted **2,000 minor** and evidence remain linked and recoverable.

- **Ordinary active reservation:** it has not reached its configured expiry;
  counting does not release it or begin/record a payment.
- **Unknown external collection:** its normal expiry time has passed. Count,
  passage of more time, retries and restart must not expire/resell the 4, record
  a new charge/refund, or infer paid/unpaid from absence of a reply. The attempt's
  requested amount remains 2,000; its actual outcome remains unknown. The prior
  unrelated confirmed 1,000-minor sale stays unchanged.

An attempted new allocation of 1 from this lot rejects with zero effects. This
case intentionally retains enough physical stock for the claim; U1 separately
identifies the unresolved stronger shortage, rather than inventing its policy.

## SCS-C03 — reconcile a later receipt; do not overwrite it with a count

**Sources:** ACC STK-06/07; OPS §11; DOM §4.5; PUR §4; Q-RES-01/02.
**Layers:** L1 bounded quantity plan; L2/L3 serializable command sequence.
**Fixture:** F-CUT; active lot-wide recall.

At cut K, book quantity is 10 and verified physical count is 7. After K, record
one physical receipt of 5 into the same counted location and unsafe lot; no
release occurs. Book quantity before count reconciliation is now **15**.

The originals explicitly permit these first-submission outcomes:

| Supported count handling | Exact outcome |
| --- | --- |
| Reconcile the verified cut and later +5 | One adjustment -3; current physical 12; available 0. |
| Require recount | Explicit recount required; no adjustment; current book quantity remains 15 and available 0. Recount physical 12 at the fresh cut, then complete one adjustment -3 to reach physical 12. |

After completed reconciliation, **12 + 5 - 2 - 3 = 12** units remain, all unsafe.
The original receipt is still 12, later receipt still 5, historical sale still 2.
The recorded first observation of 7 remains distinguishable from the later
observation/current quantity. Neither 7 (lost receipt) nor 17 (double receipt) is
a valid completed quantity. Retrying either receipt or count adds zero effects.

## SCS-C04 — the same unsafe lot at a previously empty location

**Sources:** ACC STK-04/06, CAT-05; CAT §6; DOM §4.5; PUR §4.
**Layers:** L1 lot eligibility at both positions; L2/L3 actual custody/release.
**Fixture:** F-LATER-LOCATION; run RECALL and EXPIRED separately.

Start after C01: 7 unsafe units at A. Record physical custody of 5 newly arrived
units at B, which had no position for this lot. Both receipts refer to the same
qualified company/SKU/lot and unchanged expiry. New receipt custody is held, not
silently released. Expected physical quantities: **A=7, B=5, total=12**;
sellable/available at **A=0, B=0, total=0**.

Attempt inspection release of the 5 with otherwise valid local permissions and
inspection evidence, while the lot-wide recall is still active or the expiry
has passed. Neither inspection nor count approval supplies a recall withdrawal
or a new expiry date. Reject release as non-sellable; no quantity/value change,
new receipt, reservation or payment. Selecting 1 specifically at B also rejects.
Retry physical receipt: B stays 5, not 10. Preserve the original safety evidence,
the original count of 7/-3 and the distinct later receipt of 5.

This is not a test of an unspecified propagation rule for count-review holds or
location-specific quarantine. A genuinely different qualified lot is outside
this case, even if a supplier reused a human-readable label.

## SCS-C05 — historical reads and duplicate commands are not recalculations

**Sources:** ACC STK-06/07, REL-04; OPS §11; DOM §§5.2–5.4/§6;
Q-DB-02, Q-RES-02/09.
**Layers:** L2/L3; repeat after true restart in D01.
**Fixture:** F-LATER-LOCATION completed, with C01's original operation retained.

1. Read the old receipt, sale, count, safety evidence and original operation via
   authorized historical projections. They retain receipt 12; sold 2; original
   amount/collection 1,000 minor; historical issued cost 400 minor; count cut
   quantity 10, observed 7 and adjustment -3. The current projection separately
   shows A=7, B=5, total=12, available=0.
2. Retry C01 using its original operation, actor and identical semantic payload,
   including original revisions. Recover the original result, not a fresh
   count/review or an adjustment based on today's total 12. New adjustments,
   quantity delta, money delta and safety releases are all **0**.
3. Reuse that operation with observed count changed to 6. Reject identity/payload
   conflict; current stock remains A=7, B=5. Do not overwrite the original result.
4. Repeat reads/retry after receiving the later receipt again. Quantities/history
   remain identical; transport request identities do not create new operations.

Assert semantic facts and stored original results, not byte-identical formatting
or a guessed legacy schema. Historical quantity-only access must not reveal cost
400 to an account without the separate cost grant (ACC CFG-06; CAT §1/§2).

## SCS-C06 — rejected count/safety operations have no business side effects

**Sources:** ACC STK-01/04, CFG-02/05/06; CAT §1; DOM §2.1/§5.4;
Q §5, Q-DB-03.
**Layers:** L1 validation where available; L2/L3 direct protected commands.
**Fixture:** independent copies of F-COUNT with RECALL, before adjustment.

Attempt the count of 7 under each invalid condition: missing count/adjustment
grant; revoked session; stale approval or target revision; another branch/company
lot reference; negative observed quantity -1; observed 7.5 with configured whole-
unit precision. Fail closed with the appropriate identity, approval, concurrency,
scope or input error. Physical stays **10**, unsafe **10**, reserved **0**,
available **0**; original 12/2 history and financial facts remain unchanged.

Also attempt to allocate 1 unsafe unit with a manager grant/override request.
Reject; configuration cannot legalize negative or unsafe sellable stock. An
authorized retry/result-recovery route must not let a different actor adopt the
old operation or grant that actor permission for a fresh count.

## SCS-D01 — real storage, process restart and local recovery

**Sources:** ACC REL-04/09/10, STK-06/07/08; DOM §5.2/§8;
Q-DB-02/03/04/06/09, Q-RES-02/09.
**Layers:** required L2/L5 non-device persistence/process tests; separate platform
shutdown/lifecycle repetitions in L4/L6. This is not satisfied by L1 tests.

Wire C01 (10→7), C02 (10→8, unknown claim 4), C03 and C04 to genuine production
storage. Save a bounded fault schedule at each meaningful transactional write.

| Failure boundary | Required fresh-process/read outcome |
| --- | --- |
| Before commit, including write/I/O failure | No completed adjustment. C01 remains 10; C02 remains 10 with unknown claim 4. For C03 after its already committed +5 receipt, remain 15. For C04 after its already committed count, a failed new receipt leaves A=7, B=0. No partial business/result/successful-audit/outbox combination. Existing unsafe facts and all old obligations remain. |
| After durable commit, before reply | C01 is 7/-3; C02 is 8/-2 with claim 4 and unknown 2,000 minor; C03 follows its exact committed cut/recount branch; C04 receipt leaves A=7, B=5. Recover the stored outcome and retry the same identity with zero additional effects. |
| Restart after a rejected release or mismatched retry | The respective unchanged C04/C05 quantities, original results and rejection semantics survive. No recovery-time release of unsafe stock. |

After a supported consistent local backup of the committed states, restore through
the supported recovery path and repeat C05 and C02's unknown-claim assertions.
Preserve the included journal cut, identities, safety history, stock, reservations,
money evidence and durable work. Disclose any tail absent from the backup; do not
pretend the backup included later receipt 5 if its checkpoint did not. This does
not exercise held central recovery implementation or invent legacy compatibility.

Run under N2. Add N4 lost/duplicated response and a client-master partition (N3):
client cannot independently finalize, retains the original request/evidence, then
queries/retries it on reconnect. Apply current permissions to reads/retries; use
the authorized recovery route for old obligations without retagging the actor.
Actual power/OS shutdown and supported mobile lifecycle variants remain separate
runtime evidence, with identical business expectations.

## U1 — bounded unresolved-policy probe, not an exact completion oracle

**Sources:** ACC STK-04/07/08; OPS §8/§11; DOM §4.5/§5.3.
**Fixture:** F-CONFLICT. Unsafe physical book quantity 10, unresolved reservation
and requested collection **4 / 2,000 minor**, verified physical count **3**.
The physical count is short of the claim by **1**; discrepancy from book is **7**.

The claim/evidence cannot silently become 3, 0, paid or refunded; available is 0
and a new sale from the unsafe lot must fail. Original history remains intact.
If adjustment is rejected/pending reconciliation, committed book quantity stays
10 with no adjustment. If a separately specified controlled policy posts physical
3, its quantity delta must be -7 and it must preserve the full original claim and
explicit unresolved discrepancy, not invent a fourth physical unit. These are
conditional arithmetic/safety constraints, **not approval of either workflow**.
Choose no policy from the implementation or from whichever result happens to
pass. An exact end-to-end transition/release oracle needs a separately versioned
requirements clarification; keep this gap visible.
