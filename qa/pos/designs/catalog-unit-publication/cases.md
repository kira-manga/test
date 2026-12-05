# Product units and pack conversions — candidate cases v1

Status: **candidate, not frozen; every case NOT_RUN**. Sources and original gates
are defined in [requirements-mapping.md](requirements-mapping.md). Fixture labels
and the mathematical ratio convention are defined in [fixtures.json](fixtures.json).
No application command, DTO, endpoint, enum or UI label is assumed.

## Common observations and execution variants

`Qbase = Qentered × numerator / denominator`, evaluated exactly. A displayed or
serialized decimal is a value assertion, not an invented canonical wire spelling.
Compare quantities, inventory value and posted money exactly; no floating tolerance.
For a rejected operation or review-only action, the business-state delta is zero:
active definition/revision, stock/custody/reservations, inventory value, receipts,
sales, supplier liabilities and cash stay unchanged. Safe rejection/audit/operation
records are allowed and are distinct from business effects.

Layers retain the originals' meaning: L1 is bounded arithmetic/data/editor behavior;
L2 uses actual durable production storage and a fresh connection; L3 uses protected
same-device and admitted-client production command/read paths; L4 is the actual CMP
workflow; L6 covers physical lifecycle/peripherals. L1 evidence cannot satisfy L2–L4.

Apply each case's profiles on Windows, macOS, Android, iPhone and iPad as applicable
to `ALL-MASTER`, `ALL-CLIENT` and `CMP-ADMIN` in T §4.3. Each production SQLite driver
needs its own L2 evidence; native and physical results remain separate. N0 is the
healthy baseline; N1/N2 are WAN outage with/without standby and healthy local master;
N3 is client/master partition; N4 is duplication, reorder, lost reply and concurrency;
N5 is termination/storage failure; N6 is stale/replaced authority; N7 is staged
configuration/permission delay, invalidity or revocation. Physical scale/scanner and
OS power-loss variants require named actual devices and never follow from L1 success.

Where a mutating boundary is used, repeat its applicable direct wrong-scope,
duplicate, stale-state, failure-before/after-commit and restart variants. CUP-10–15
provide this specification's exact business oracles; a generic repository pass is
insufficient. Binding and supported failure injection points are unknown.

## CUP-01 — review and preview a pack definition without business effects

**Sources:** C §6–7; A CAT-02, CAT-03; T §12 Q-UX-09.  
**Layer/profiles:** L1 editor/data and L4 preview UI; N0, N1/N2 for permitted local drafts.  
**Fixture:** F-CUP-COUNT; active carton revision 1 is 12 bottles, on-hand zero.

Review a draft carton definition and preview a positive quantity of two cartons.
For the 12/1 draft the exact result is 24 bottles. Change only the future draft ratio
to 10/1 and review again: the exact prospective result is 20 bottles. The review must
preserve the selected product, entered unit, base unit and ratio/revision distinction;
the exact quantity must be legible. No specific screen layout or label is required.
Closing/discarding the review leaves active revision 1 at 12/1 and on-hand zero.
Repeated preview does not publish/apply a company release, create a receipt, reserve
or create inventory, or post money. Review/application UI binding is unknown.

## CUP-02 — the conversion belongs to the selected product and company

**Sources:** C §6; D §2.2, §4.3; A CAT-02, CAT-03; T §5 wrong actor/scope.  
**Layer/profiles:** L1, then L2/L3 and L4 product selection; N0, N1/N2, N4.  
**Fixtures:** F-CUP-COUNT and F-CUP-SECOND-PRODUCT.

For two cartons, product A's 12/1 conversion gives 24 bottles and product B's 6/1
conversion gives 12 pieces. Their common display label `carton` does not select a
universal conversion. Selecting B after A must use B's conversion. A direct request
linking A to B's conversion or an unauthorized other-company product must fail
without business mutation or leaking that other company's record. Exact scope
identifiers and the public reference/error binding are unknown.

## CUP-03 — exact supported same-dimension quantities

**Sources:** C §6; D §2.1, §4.3; A CAT-03, STK-05; T §6.  
**Layer/profiles:** L1, L2/L3 consuming document and L4 quantity entry; N0, N1/N2.  
**Fixtures:** F-CUP-MASS, F-CUP-LENGTH and F-CUP-VOLUME.

Preview, then use a permitted production quantity path for each independent input:
1,125 grams at 1/1,000 gives exactly 1.125 kilograms; 250 centimetres at 1/100 gives
exactly 2.5 metres; 1,250 millilitres at 1/1,000 gives exactly 1.25 litres. A production
document must preserve entered quantity/unit and the applicable product conversion
snapshot. Preview alone has zero business delta. Posting a receipt/sale is a separate
authorized command with only that command's documented stock/money effects.

## CUP-04 — ratios cannot produce zero/negative quantities or divide by zero

**Sources:** D §2.1; C §6; A CAT-03, CAT-08; T §5 boundary input, §6.  
**Layer/profiles:** L1 validation; L2/L3 direct request and staged-definition validation;
L4 field correction; N0, N4/N7.  
**Fixture:** F-CUP-INVALID-RATIOS; entered quantity two.

Reject denominator zero. Reject a zero business conversion ratio, which would map
two positive units to zero, and negative business ratios, which would map them to
negative base quantity. No silent absolute-value conversion, replacement with one,
or fallback to the previous ratio may make the invalid input appear accepted.
The active 12/1 definition and all business state remain unchanged. Valid positive
12/1 still gives 24. The allowed signed numerator/denominator encoding, normalization
of equivalent ratios and numeric bounds are binding questions; this case does not
declare a mathematically positive double-negative representation invalid.

## CUP-05 — dimensions and product-specific mass/volume evidence

**Sources:** C §6; D §4.3; A CAT-03, CAT-08; P §4.  
**Layer/profiles:** L1 validation; L2/L3 authorized definition/quantity paths; L4 review;
N0, N1/N2 for activated local behavior, N7.  
**Fixtures:** F-CUP-MASS, F-CUP-LENGTH and F-CUP-DENSITY.

Reject converting flour grams into metres. Reject kilograms/litres inferred from a
universal rule or another product's density evidence. For product O with its explicit
approved synthetic evidence that one litre is 0.8 kilograms, 1.25 litres at 4/5 gives
exactly one kilogram. That evidence does not authorize the same mapping for product W.
An unsupported or unevidenced proposal cannot replace a usable active definition or
create stock. The positive mass/volume path is a local original requirement; its
evidence format/approval and inclusion in a bounded same-dimension editor are unknown.
Lack of that editor binding is a verification gap, not central-only deferral.

## CUP-06 — integer and declared precision checks precede posting

**Sources:** C §6; D §2.1, §4.3; A CAT-03, CAT-04, CAT-08; P §4; T §5–6.  
**Layer/profiles:** L1, L2/L3 direct quantity/definition paths and L4 correction; N0, N4/N7.  
**Fixtures:** F-CUP-PRECISION and F-CUP-SERIAL.

- A whole-unit/serial product rejects 1.5 pieces; no fractional serial or stock effect.
- A carton unit explicitly allowing zero fractional digits rejects 0.5 cartons even
  though multiplying by 12 would produce six whole bottles. Validate the entered
  unit's precision as well as the destination SKU's precision.
- For kilogram base precision six and gram input precision three, 0.001 grams at
  1/1,000 gives exactly 0.000001 kilograms and is supported. Input 0.0001 grams exceeds
  the declared gram precision and would need a seventh kilogram digit: reject it.
- At declared kilogram precision three, 1.125 kilograms is supported and 1.0001 is
  rejected. Do not silently post 1.000 or 1.001.
- An exact converted result of 1/3 kilograms cannot be represented within six decimal
  places; reject that quantity rather than storing 0.333333. Whether such a ratio can
  be defined for other exactly representable quantities is a separate binding question.

Every rejection leaves all business state unchanged; unsupported precision returns
a specific validation result. Exact application codes and ratio storage limits are
unknown. Do not import a monetary rounding rule into stock conversion.

## CUP-07 — authorized staged application changes catalog, not stock

**Sources:** C §6–7; D §1, §3, §4.1, §5.2/5.4; A CAT-08; T §4.2 N7.  
**Layer/profiles:** L2/L3 actual master application and L4 status/review; N0, N4/N5/N7.  
**Fixtures:** F-CUP-COUNT, F-CUP-RELEASES; stock zero, no posted transactions.

With authenticated, complete, authorized staged revision 2, apply future carton 10/1
through the active branch master. A fresh read reports active revision 2 and a new
two-carton preview is 20; stock/custody/reservations/value remain zero and no receipt,
sale, liability or cash effect is created. A review/draft alone cannot produce that
applied state. Review data, application result and active definition must agree.

Reset to revision 1. Attempt a package with the invalid gram-to-metre definition,
missing dependency, incompatible schema or out-of-order required dependency. Reject
activation as a whole: active revision 1 remains 12/1 and usable. A valid field in the
same package is not partially activated. For pre-commit failure the result cannot
claim application; after durable commit but lost reply, lookup/retry recovers revision
2 without applying it again. The package/status/read API binding is unknown.

## CUP-08 — the original 12-unit receipt survives future 10-unit definition

**Sources:** A CAT-02; C §6; D §3, §4.3, §4.8, §10; P §3–4; T §6.  
**Layer/profiles:** L2/L3 production receiving and L4 receiving/history; N0, N1/N2,
with CUP-10/12 N4/N5 extensions.  
**Fixtures:** F-CUP-RECEIVE, F-CUP-RELEASES.

From zero stock, receive and release two cartons under approved revision 1, all units
accepted, at EGP 2 per base bottle, with no invoice or actual settlement. Receipt R1
records two cartons, 12/1 revision 1 and **24 base bottles**. Stock is 24 and inventory
value EGP 48; supplier invoice/settlement and physical cash have zero delta.

Apply the approved future carton revision 2 (10/1). The application creates no stock
or value. R1 still records 24 bottles and its original 12/1 snapshot/revision. A new
approved receipt R2 for two revision-2 cartons records **20 base bottles**, value EGP
40. Total on-hand is 44 and inventory value EGP 88. R1 is not rewritten as 20 or 22,
and R2 does not use the old 12 ratio. Inspect history from a fresh connection and after
restarting; references to current catalog do not replace the original line snapshot.
These are local purchase/receiving obligations even while central work is held.

## CUP-09 — protected quoted/sold quantities retain the captured conversion

**Sources:** C §3, §6; D §3, §4.4, §5.2; O §8; A CAT-02, STK-05, PRC-01; T §6.  
**Layer/profiles:** L2/L3 actual quote/collection/finalization and L4 cashier/receipt;
N0, N1/N2; N4/N5 extensions must preserve this same oracle.  
**Fixture:** F-CUP-SALE; 24 available bottles, carton revision 1, EGP 5 per base bottle;
no tax, discount, charge or alternate price rule.

Quote one carton: 12 bottles and EGP 60. Enter collection with that quoted quantity
and amount locked; reserve 12, leaving physical on-hand 24 and available 12. Activate
future carton revision 2 (10/1). The protected order/collection keeps 12 bottles,
12/1 revision 1 and EGP 60; activation does not release, resize or issue its reservation.
A new order line of one current carton quotes 10 bottles and EGP 50, with no draft
stock issue. Finalize the original order after one actual EGP 60 cash collection:
exactly 12 bottles issue, on-hand becomes 12, remaining inventory value EGP 24,
recorded sales/collections are EGP 60 and sold base quantity is 12. Receipt/history
keeps the original conversion and allocations. Do not convert the old order into 10
bottles or use a new price to reinterpret the original payment. Quote/editor evidence
alone does not satisfy this production workflow.

## CUP-10 — duplicate and lost-response recovery post one converted receipt

**Sources:** D §2.1, §5.2–5.4, §7; P §4, §9; A STK-06, REL-04; T Q-RES-02, Q-DB-03.  
**Layer/profiles:** L2/L3 production receipt/result recovery; L4 pending/resume; N4/N5.  
**Fixture:** F-CUP-RECEIVE; stock zero; one stable operation and original actor.

Submit R1 (two 12-unit cartons), duplicate the request, drop its response after durable
commit, and recover/resubmit the original identity and semantic payload. All successful
recovery returns the original authoritative receipt/result: stock 24, value EGP 48,
one R1 and one logical stock increase. No second invoice/cash effect exists. Reuse
that identity with quantity three (would imply 36) or a different semantic conversion:
reject mismatch, retaining R1 at 24. A different actor cannot adopt it. A permitted
recovery route may return the prior result; it must preserve the original actor.
After future revision 2 activates, recovering R1 still returns 24 and revision 1,
not a re-execution producing 20. No particular recovery procedure name is assumed.

## CUP-11 — concurrent last-pack competition uses exact base quantity

**Sources:** O §8; D §5.2; A STK-01, STK-02; T §5, Q-RES-01.  
**Layer/profiles:** L2/L3 concurrent collection/reservation and L4 shortage; N0/N4.  
**Fixture:** F-CUP-LAST-PACK; active 10/1 carton, 10 available bottles, EGP 5 per bottle.

Two admitted authorized clients concurrently begin collection for one carton each,
using different operation IDs. At most one reserves 10 bottles. The loser receives
permitted current shortage information and is not asked to collect payment for
unavailable stock. Before finalization: on-hand 10, reserved 10, available zero.
After the winner's single EGP 50 collection/finalization: on-hand/value zero, sold
base quantity 10, sales/collections EGP 50, one stock issue. No outcome with 20 sold,
negative available stock or a second collection is valid. Both possible winner
identities are permitted, with original actor/result retained for the winner.

## CUP-12 — termination and durable restart retain the chosen conversion

**Sources:** D §5.2–5.3, §7–8, §10; A REL-04, REL-08; P §4; T Q-DB-03/04/06, Q-RES-02/09.  
**Layer/profiles:** L2/L3 fresh-process receipt recovery; L4 honest state; L6 physical
shutdown is separate; N5.  
**Fixture:** F-CUP-RECEIVE.

For R1, interrupt before the business/result commit: no committed R1, no stock/value
increase and no success claim. Resolve/resubmit the same original operation safely;
a later actual commit may then produce 24/EGP 48 exactly once. Independently interrupt
after durable commit and before the reply: restart the still-active master, recover
R1/result/actor/conversion 12/1 revision 1, stock 24 and EGP 48 with no second increase.
Required audit/journal/outbox work survives that committed result. Storage failure
cannot leave a successful receipt with only some effects or discard unresolved work.
Restored/restarted lookup after future carton 10 activation still returns R1 at 24.
Compatible backup/restore must preserve the same snapshot and stable operation;
missing/incomplete recovery data is disclosed, not interpreted as permission to repost.

## CUP-13 — activation and a new collection have a coherent serial outcome

**Sources:** D §4.1, §5.2; C §3; A CAT-02, PRC-01; T §5, Q-RES-01.  
**Layer/profiles:** L2/L3 concurrent actual activation/collection; L4 amount review;
N4/N7.  
**Fixture:** F-CUP-SALE, F-CUP-RELEASES; start with revision 1 and stock 24.

Race authorized revision-2 application against beginning a new one-carton collection.
If collection commits using revision 1 first, its locked result is 12 bottles/EGP 60,
reserved 12, available 12. If activation wins and the new collection uses revision 2,
its locked result is 10 bottles/EGP 50, reserved 10, available 14. The applicable public
contract may instead reject an explicitly stale expected-version request: then its
business delta is zero, stock stays 24 and no collection is requested. Bind that
stale-input variant explicitly; do not allow arbitrary failure as a race success.
After successful application the active definition is revision 2 (10/1). No mixed
12-bottle/EGP-50 or 10-bottle/EGP-60 result, partial release, double reservation or
subsequent silent change to a locked result is valid. Each run must identify which
permitted serial outcome occurred and assert all its exact quantities.

## CUP-14 — current local authority is rechecked at application/consumption

**Sources:** C §1; D §1, §4.1–4.2, §5.2–5.4, §8; A CFG-05, REL-03/06; T Q-SEC-06/09.  
**Layer/profiles:** L2/L3 direct production mutation plus L4 permission/recovery state;
N0/N3/N6/N7.  
**Fixtures:** F-CUP-AUTHORITY, F-CUP-RELEASES, F-CUP-RECEIVE.

With an admitted device, active master and current explicitly granted branch session,
perform the authorized staged application/receipt using the exact preceding oracle.
For new operations, independently test an expired/revoked session, disabled employee,
removed permission activated before commit, unadmitted device, other-branch/company
reference, central-administration identity used as a local employee, retired master
or stale authority. Reject with no business mutation; cached UI grants do not suffice.

If revocation becomes active before a new business commit, it prevents that commit.
If a valid command committed first, revocation cannot erase/relabel its existing
24-bottle receipt/result. Authorized recovery preserves it without granting new work.
Central revocation still pending at a disconnected branch is shown as pending; its
intent alone is not treated as local activation. Error/projection bindings are unknown.

## CUP-15 — local conversion continues offline; a disconnected client stays pending

**Sources:** D §1; C §6, §8; O §8; A REL-01, REL-03, STK-05; T §4.2, Q-RES-04.  
**Layer/profiles:** L2/L3 protected same-device and admitted-client paths; L4 truthful
draft/pending/freshness; N1/N2/N3/N7.  
**Fixtures:** F-CUP-COUNT, F-CUP-RECEIVE, F-CUP-SALE, F-CUP-RELEASES.

On an already provisioned healthy local master with WAN absent and optional standby
absent, active 12/1 quantities still preview as 24 for two cartons; authorized local
receiving and sale/quote cases retain their exact CUP-08/09 expectations without a
cloud lease or checkout request. Already staged authenticated complete releases may
be applied only with the actual local authority/grants described in CUP-07/14.

Partition one client from the master. Its draft/review may remain available, but a
new authoritative application/receipt/collection cannot report committed effects from
its cache. Preserve pending operation/actor; reconnect to current authority and resolve
the original result before resubmission. Company-global edits remain local drafts or
pending company publication, and publication intent is distinct from application at
the branch. This does not excuse missing local product-conversion integration.

## CUP-16 — casual base-unit or tracking edits cannot rewrite posted quantity

**Sources:** C §6; D §4.3, §10; A CAT-09; P §6; T §6, Q-DB-02.  
**Layer/profiles:** L1 review/validation, L2/L3 direct mutation, L4 history; N0/N7.  
**Fixture:** F-CUP-RECEIVE after R1; on-hand 24, value EGP 48, original 12/1 snapshot.

Attempt an ordinary catalog edit that changes the used SKU's base stock unit or
tracking method and would reinterpret the posted receipt. Reject the casual change;
R1 stays 24 original base bottles, on-hand stays 24 and value stays EGP 48. Disabling
tracking is not an exhausted-stock bypass. The original requirements allow a separately
controlled conversion/versioning workflow with reconciled balances or a new SKU;
its public contract has not been assigned, so this case asserts the guard and history
preservation without inventing a migration algorithm or acceptance result.
