# FOOD current unpaid payable — cases v1

All execution outcomes: **NOT_RUN**. References R1–R4 resolve through
[README.md](README.md). Case IDs and the inputs/expected amounts below are frozen.
UNBOUND details cannot be counted as completed checks.

## Fixed fixtures and shared assertions

Use isolated synthetic production fixtures. `O` is an unpaid, open FOOD order
owned by the authenticated employee, with current valid authority, no pending
handoff, and applied RESTAURANT activity; repeat applicable cases with CAFE.
Quotation support is explicitly installed. Routing, warehouse and station binding
are absent. No portion has been sent, reserved, issued or fulfilled. No collection,
attempt, sale, cash movement, refund or other monetary settlement exists.

The following are logical fixture identities, not proposed wire fields. Bind them
to stable canonical IDs and authentic production publications before execution;
preserve every membership, quantity, order and monetary relationship.

| Fixture | Frozen commercial facts |
| --- | --- |
| F0 | One original Add saves `P1` and `P2` in batch `A`, each one serving at final payable 11,000 minor EGP. `A` original payable = 22,000. |
| F1 | F0 plus a committed unpaid, never-sent cancellation of `P2`, using stable operation `C`. `P1` remains one serving. Current unpaid payable = 11,000; `A` remains 22,000. |
| F2 | F1 plus current effective unit price 14,000 and a later Add, operation `N`, saving `P3` and `P4` in batch `B`, each one serving. `B` original payable = 28,000. Current unpaid payable = 39,000. |

Amounts are integer minor EGP. Fixtures have no discounts, additional tax or
charges. Original recorded time, price provenance, quantity/unit and quotation
facts stay pinned to their genuine original Add. A catalog change is activated by
the Master before `N`; it has no retroactive effect on `A`.

Unless a case explicitly varies them, assertions apply to the owner-facing check
and the actual production Master/persistence/local-RPC projection together:

- The successful observation clearly distinguishes current unpaid payable from
  immutable original commercial totals, for the exact order and one committed
  cut. It uses the complete order rather than the visible portion page.
- All earlier quotation and price-batch commercial contents, identities, recorded
  times and original producer references remain unchanged. Cancellation can
  change current preparation/order state; it cannot rewrite those economics.
- Add, never-sent unpaid cancellation and reads create zero reservations, issues,
  stock movements, kitchen tasks, fulfillment, collections, attempts, sales,
  refunds or cash effects. Required operation results/audit are not money effects.
- Rejected mutations leave the order, portions, quotations, price batches, stock
  and settlement business state unchanged. Reads never repair originals or
  perform business mutations. Error codes and unprovided payload names remain
  UNBOUND; refusal and absence of business effects are firm expectations.

## FCUP-001 — initial current amount and original quote

**References:** R2 §§3, 5, 10; R3 authentic capture/original reads; R4 immutable quotation.
**Input/action:** Commit F0 through the authorized production Add, then read O's
owner check with the current catalog still at 11,000.
**Expected:** Current unpaid payable = **22,000 minor EGP**. Original `A` payable =
**22,000 minor EGP**; each original serving contributes 11,000. Both observations
are identifiable as separate economic meanings even while their values agree.
Preparation remains never sent; the shared zero-effect assertions hold.

## FCUP-002 — one never-sent unpaid serving cancelled

**References:** R2 §7 “Wrong order entered, not sent”, §§3, 5; R3 original reads.
**Input/action:** From F0, validly cancel only P2 with C; wait for the real durable
result, then read O.
**Expected:** Current unpaid payable = **11,000 minor EGP**. Original `A` payable
remains **22,000 minor EGP**, including P2's original 11,000 quotation. P1 retains
its original one-serving price; P2 is not current payable work. No stock or
settlement reversal is created because there was no prior issue or collection.

## FCUP-003 — cancellation to zero does not rewrite history

**References:** R2 §§5, 7, 9–10; R3 original reads.
**Input/action:** From F1, validly cancel the one remaining eligible serving P1.
**Expected:** Remaining eligible unpaid draft quantity is **zero**; its current
unpaid payable is **0 minor EGP**, never negative. Original `A` remains **22,000
minor EGP**. No cash receipt, paid receipt, refund or physical reversal is inferred
from zero alone.
**UNBOUND:** Whether the order changes commercial lifecycle or disappears from an
active-order list, and how its owner check is read after that transition. The
zero monetary result and preserved original economics do not depend on that choice.

## FCUP-004 — catalog refresh cannot reprice a retained old serving

**References:** R2 §3; R3 authentic capture, new-line price example.
**Input/action:** From F1, activate current effective unit price **14,000 minor EGP**.
Perform no new Add; refresh/reopen the owner check.
**Expected:** Current unpaid payable remains **11,000 minor EGP**; `A` remains
**22,000 minor EGP**. Neither 14,000 current payable nor 28,000 original `A` is
acceptable. Earlier publication/price provenance stays pinned.

## FCUP-005 — new price applies to new work only

**References:** R2 §§3, 6 incremental ordering, 7 draft correction; R3 authentic capture.
**Input/action:** After FCUP-004, execute N for two new one-serving portions P3/P4
at the current final unit payable 14,000, producing F2; read O.
**Expected:** New `B` payable = **28,000 minor EGP**. Preserved `A` payable =
**22,000 minor EGP**. Current unpaid payable = **11,000 + 28,000 = 39,000 minor
EGP**. P2's cancelled 11,000 contributes to historical `A`, and contributes zero
to current payable. A whole-history sum, if shown as such, is **50,000**; it cannot
be labelled current payable. Original times and prices of both batches are exact.

## FCUP-006 — economics survive bounded portion pagination

**References:** R2 §11 everyday usability; R3 original reads/complete-order summaries.
**Input/action:** Read F2 with an admitted page size of one, first on a page showing
P1 and then on pages showing P3 or P4; repeat supported small page sizes/cursors.
**Expected:** Every successful owner check reports current unpaid payable
**39,000 minor EGP**, with original contributions `A` **22,000** and `B` **28,000**.
The 11,000 or 14,000 visible portion amount does not replace the order total.
The returned portion list remains bounded. Unbound never-sent work outside the
page is included in the economic calculation and complete-order summaries.
**UNBOUND:** Literal page inputs and any empty-tail page behavior.

## FCUP-007 — retries and rejected over-cancellation do not reduce twice

**References:** R2 §5 operation identity/version/quantity/prior-state checks; R3 retry recovery.
**Input/actions:** (a) Replay original C after F2, including after a lost response.
(b) In F1, submit a fresh cancellation removing **two** eligible one-serving
quantities when only **one** remains. (c) In F2, request a new cancellation using
a stale expected order version.
**Expected:** (a) Recover C's original recorded result; current payable stays
**39,000**, `A` **22,000**, `B` **28,000**, with no extra cancellation or repricing.
(b) Refuse the excessive quantity; F1 stays current **11,000**, original `A`
**22,000**, with no effects. In particular, subtracting 22,000 to produce **−11,000**
is forbidden. (c) Refuse stale mutation; F2 remains current **39,000** and original
`A` **22,000**, `B` **28,000**. Current version numbers and cancellation invocation
encoding must be bound without changing these quantities or outcomes.

## FCUP-008 — durable recovery and atomic fault outcomes

**References:** R1 mandatory restart/lost-response/failure checks; R2 §§5, 12; R3 atomic capture/retry.
**Input/actions:** Inject a failure before the cancellation commit, then separately
lose its reply after commit; restart the actual production process and recover C.
Repeat before/after N's atomic settlement from the 14,000 catalog state of F1.
**Expected:** A precommit cancellation failure leaves F0: current **22,000**, `A`
**22,000**. A committed cancellation recovered after restart gives F1: current
**11,000**, `A` **22,000**, once. Precommit N failure leaves current **11,000**,
`A` **22,000**, and no `B`/P3/P4. Committed N recovered after restart gives F2:
current **39,000**, `A` **22,000**, `B` **28,000**, with exactly its original P3/P4.
No prefix, repair, replacement operation, reprice or financial effect is accepted.
**UNBOUND:** Native commit fault hooks and original-result fixture custody.

## FCUP-009 — concurrent reads observe complete committed economics

**References:** R1 concurrency; R2 §§5, 12; R3 atomic capture/same-cut original reads.
**Input/action:** Race owner-check reads with C's commit from F0; then race reads
with N's commit from the current-14,000 F1 state. Include small portion pages.
**Expected:** The cancellation race yields a coherent old cut **22,000 current /
22,000 A**, or new cut **11,000 current / 22,000 A**. The Add race yields a coherent
old cut **11,000 current / 22,000 A / no B**, or new cut **39,000 current / 22,000 A /
28,000 B**. Each successful response identifies its committed cut. Partial Add
payable **25,000** (11,000 plus only one new serving), or new-batch-only **28,000**,
is forbidden. A defined retry/refusal under contention may occur; a success with
mixed cuts may not.

## FCUP-010 — current payable remains owner-protected

**References:** R2 §2 owner access in queries/direct IDs/subscriptions/caches; R3 admission/own check.
**Input/action:** Read F2 as its current authorized owner. Repeat the direct-ID,
subscription/cache and client paths as another ordinary employee; repeat after
the original owner's applicable session/permission is revoked or ownership moves
through an authorized handoff. No manager/audit grant is supplied.
**Expected:** The currently authorized owner receives **39,000 current**, with
original `A` **22,000** and `B` **28,000**. An unauthorized employee or revoked
authority receives no protected order or monetary detail. An old cached grant or
subscription cannot authorize fresh disclosure. All reads have zero business
effects. This new observation does not grant Send, binding or payment authority.
**UNBOUND:** Concrete owner-check/cache invalidation bindings and refusal payloads.

## FCUP-011 — an unseen missing original cannot become a partial total

**References:** R3 authentic capture/original ownership and reads; R4 immutable source references.
**Input/action:** In an isolated F2 fault fixture, make a required original price/
quotation/source fact for P4 missing, corrupt or mismatched, while P1 and the first
portion page remain readable. Request the whole-order economic owner check.
**Expected:** Refuse the unverified complete economics. No successful current
payable of **25,000**, **11,000**, **0**, or an unproved cached **39,000** is accepted.
No source is repaired/recreated and no page-local fallback is substituted. The
fault does not change any other business records or create effects.
**UNBOUND:** Synthetic native corruption/I/O fixtures; preserved originals must
not be altered to execute this case.

## FCUP-012 — sent cancellation and collection are separate policy boundaries

**References:** R2 §§5–7 sent/started/waiver/unpaid-incident rows, §§8–9 refunds/collection; R3 later physical ingress.
**Input/action:** Use separate boundary fixtures containing sent cancellation,
an explicit charge-retain/waive decision, a refund obligation, collection locking,
partial/paid collection, or an unknown outcome. Inspect the current-payable read.
**Firm expected assertions:** Never classify these as never-sent, wholly unpaid
draft correction solely from a preparation flag. Preserve original quotation
economics and actual prior collections. The read creates no charge waiver,
refund, collection, reservation release, inventory reversal or fictional money.
**UNBOUND:** Each fixture's exact current-money amount and permitted presentation
requires its explicit charge/settlement contract. In particular, there is no
frozen assertion that cancelling a sent 11,000 portion automatically reduces
payable by 11,000, or that “current payable” means money already collected.

## FCUP-013 — nonnegative boundary and checked monetary bound

**References:** R2 §10 exact scaled calculations, bounded minor money/nonnegative payable; R3 atomic capture.
**Input/action:** Exercise the zero and excessive-cancellation inputs of FCUP-003
and FCUP-007. After the public monetary bound is supplied, let **M** be the largest
admissible current-payable minor amount. Use a genuine valid unpaid fixture at
**M minor EGP** and attempt to add final payable **1 minor EGP**.
**Expected:** Zero stays **0**; excessive cancellation refuses and leaves **11,000**.
For a contract explicitly bounded at M, **M + 1** cannot be a representable successful
total: refuse the overflowing Add atomically, preserve original/current **M**, and
create no new batch, portion or business effects. Wrapping, saturation, precision
loss, truncation or a negative total is forbidden.
**UNBOUND:** M, whether the quoted/current amount uses that bound, and admissible
price/quantity fixtures reaching it. Do not assume a machine type or introduce a
policy for legitimate negative adjustment documents outside this draft scope.

## FCUP-014 — currency is preserved, conversion policy is not inferred

**References:** R2 §§3, 10 exact saved money; R3 exact price snapshot/member agreement/incompatible original refusal.
**Input/action:** Read F2 across every successful projection/page/restart variant.
Separately, make an isolated original-pricing lookup resolve incompatible currency
facts while the genuine original batches remain denominated in EGP.
**Expected:** Valid F2 reports **39,000 minor EGP** current, `A` **22,000 minor EGP**,
and `B` **28,000 minor EGP**. No currency relabelling or implicit conversion is
accepted. Incompatible original pricing facts refuse rather than produce a
successful complete monetary projection; the read creates no business effects.
**UNBOUND:** Currency's exact public encoding and the admission/presentation rule
for an otherwise genuine new quotation denominated in another currency. Freeze
that rule separately before claiming rejection, conversion or aggregation of
mixed-currency valid facts.
