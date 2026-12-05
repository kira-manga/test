# FOOD quotation physical ingress — frozen v1

Frozen 31 October 2026. Every case and every named variant is **NOT_RUN**.
Native fixture, wire, source-custody and execution bindings are **UNBOUND**.
There is no tested revision, observed outcome or verification claim yet.

This freeze covers converting genuinely saved, route-free FOOD quotations into
physical work through normalized Send and whole-order BeginCollection, followed
by the existing reserved-send flow. A quotation is neither a stock allocation nor
authority to execute. Fresh ingress requires genuine execution support, current
Master authority, an applicable original recipe, actual routing and full stock.
Original committed-operation recovery has its own preserved authority and cannot
be replaced with a fresh ingress decision.

## Authority and mapping

The assigned feature references are **#28/#6**, as named by the public FOOD
contracts. They are not invented original business-scenario numbers. Exact
original scenario and engineering-gate index binding remains **UNBOUND** because
that index is not among the supplied inputs.

| Reference | Permitted requirement and sections |
| --- | --- |
| OD | [OWNER-DIRECTIVE](../../requirements/OWNER-DIRECTIVE.md), local completion and mandatory test-design separation |
| RF | [Durable route-free FOOD Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md), Compatibility and admission; Authentic capture; Original ownership and reads; Later physical ingress; Verification obligations |
| W | [FOOD quotation wire types](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md), Immutable quotation; Recipe publication signature boundary; Proposed quotation storage |
| CP | [Current unpaid FOOD payable](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE.md), Compatible protected read; Amount and presentation |
| O2–O7, O9–O12 | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2–7 and §§9–12 only |

Cases cite these sections directly. The numeric oracle below is independently
calculated from the public quantity, pricing, reservation and issue rules.

## Scope and evidence

The required test layer is the actual local Master, durable production storage,
protected original/source reads and normalized command paths. Local client/Master
RPC must exercise the same business transitions. Published codec or domain-only
results cannot mark these integration cases passed. Required source/result/audit,
stock and kitchen effects must be observed from one consistent committed cut.

The primary environment is a synthetic, already-provisioned RESTAURANT branch;
CAFE is a named activity variant. WAN is disconnected and no central service is
substituted. The executor must bind the supported local platform(s), persistent
database, communication boundary and genuinely acquired fixture before running.
Physical device, kitchen display/printing and owner acceptance remain distinct;
an unexecuted variant stays NOT_RUN or UNBOUND, never PASS.

This is an ingress freeze, not a replacement for durable Add or current-payable
verification. Add supplies the genuine starting history. Broader station start,
ready/served, before-start issue restoration, after-start waste, remakes, fiscal
and refund workflows retain their original scope. They are not declared complete
here. Central execution and owner acceptance are not implied.

## Fixed synthetic fixture relationships

Fixture names below are semantic aliases, **not** wire IDs. Actual IDs must be
canonical UUIDs acquired through the genuine supported fixture path. Literal
source bytes, digests, signatures, native producer/resource joins, operation IDs,
recorded times and exact revision values must be frozen in a binding before any
execution. A DTO, generated signature or hand-written database row cannot supply
missing original ownership.

The owner, employee session and enrolled device have genuine current branch-local
permission for the particular command. An open drawer belongs to the collecting
owner where collection is exercised. No handoff is pending. All applicable
stock, recipe, SKU and unit facts are genuine and compatible. The recipe and
pricing facts are captured by the original route-free Add; later routing is
acquired separately. Currency is EGP, prices are integer minor units, and this
synthetic fixture has zero tax, discounts, service, delivery and packaging charges.
That fixture choice does not select production tax or charge policy.

The original recipe has a yield of four servings and a one-serving portion.
It contains these ordered, distinct components:

| Component | SKU | Quantity per yield | Required for one serving | Required for two servings |
| --- | --- | ---: | ---: | ---: |
| C1 | A | 1,000 g | 250 g | 500 g |
| C2 | A | 200 g | 50 g | 100 g |
| C3 | B | 400 g | 100 g | 200 g |

Quantities use exact scaled integers: servings at scale 0 and grams at scale 0.
Thus one serving requires 300 g of A and 100 g of B; two servings require 600 g
of A and 200 g of B. C1 and C2 remain distinct original recipe/quotation members
even though inventory availability totals their common SKU. No rounding is needed.

The mixed open order **M** has three portions in this order:

| Portion | Initial representation | Servings | Original unit price | Original line amount | Required A / B |
| --- | --- | ---: | ---: | ---: | ---: |
| Q2 | Saved route-free quoted portion | 2 | 11,000 | 22,000 | 600 g / 200 g |
| Q1 | Saved route-free quoted portion | 1 | 11,000 | 11,000 | 300 g / 100 g |
| R1 | Genuine existing routed portion | 1 | 11,000 | 11,000 | 300 g / 100 g |
| **M total** | All unpaid and NOT_SENT | **4** | | **44,000** | **1,200 g / 400 g** |

Q2 and Q1 have distinct quotation identities, exact order/batch membership and
original Add operation/result/actor custody. R1 has genuine original routed
ownership and is not manufactured by converting a quotation fixture. Each
original quotation has ordered symbolic route keys K1 and K2. Acquire M by saving
Q2/Q1 while physical routing is absent, then genuinely activate Route A and append
R1 through the compatible original routed Add path before any price change.
All initial quoted preparation fields are exactly the
RF initial state: NOT_SENT/revision 0, no reservation, issue, tasks or fulfillment.

**Route A** is made genuinely applicable after the original quotation Add to the
same still-applicable original recipe. It resolves K1/K2 to required stations S1/S2 and allocations in
warehouse W1. The fixture has only one eligible sellable lot per SKU in W1, so
the required allocation is unambiguous. **Route B** resolves the same keys to
different stations S3/S4 in W2; it is activated only in the pinning variant.
The pinned Route A resources and original native sources remain valid for its
already reserved work. Routing changes never substitute a different original
recipe or price.

| Stock variant | W1 on hand A / B | Unrelated reservations | Initial available A / B |
| --- | ---: | ---: | ---: |
| BASE | 2,000 g / 1,000 g | 0 / 0 | 2,000 g / 1,000 g |
| EXACT | 1,200 g / 400 g | 0 / 0 | 1,200 g / 400 g |
| SEND_SHORT | 899 g / 300 g | 0 / 0 | 899 g / 300 g |
| WHOLE_SHORT | 1,199 g / 400 g | 0 / 0 | 1,199 g / 400 g |
| RESERVED_SHORT | 2,000 g / 1,000 g | 801 g A / 0 B | 1,199 g / 1,000 g |

When used, W2 has 5,000 g of A and 5,000 g of B, without reservations. It cannot
rescue a missing W1 allocation silently or replace a paid reserved allocation.
The synthetic drawer starts at 100,000 minor EGP. One actual cash collection of
44,000 with no change yields 144,000; BeginCollection alone leaves 100,000.

## Common observable oracle

Before each variant, capture the actual owned order/revision, complete portion
membership, preparation/fulfillment, original quotation and PRICE_BATCH bytes,
original Add/result/actor/resources, current support/authority/routing sources,
inventory on hand/reserved/available by allocation, tasks/issues, financial state,
payment/cash/sale/refund records and business outbox effects.

A refused fresh ingress must create **no** binding, reservation, issue, kitchen
task or kitchen-delivery job, money lock, collection, cash movement, sale, refund,
fulfillment or change to original economics. Existing records remain unchanged.
A legitimate rejected-operation/audit record is not a business success and is
not forbidden by this oracle. A failed transaction cannot commit a prefix of its
intended business writes. A success has one complete durable operation settlement
with actual actor/result, audit/outbox and native resource ownership; its response
is released only after that settlement.

For every named duplicate, retry or lost-response variant, compare the exact
original recorded result and business identities, not only equal totals. Never
create another operation to resolve an unknown outcome. Transport cancellation,
printer failure, missing fresh support or an unavailable response cannot fabricate
domain cancellation, rollback, release or refund.

## Explicit UNBOUND items and execution record

| Item | Binding needed before execution; semantic oracle remains frozen |
| --- | --- |
| Starting history | Real original Add/pricing/recipe/SKU publication inputs, signatures, storage generations, original producer and native joins for Q2/Q1; genuine original routed custody for R1 |
| Fresh authority | Real execution installation/registry, command-specific grants, current authenticated branch activity/owner/order cut and actual routing producer/resources |
| Command wire | Exact existing normalized Send, BeginCollection, SendReserved and original recovery command versions, payload fields, bounds and success/refusal encodings; these are not supplied by the quotation wire contract |
| Bound storage wire | Exact existing strict routed schema/body and source fields; do not invent a new routed body or place QUOTED_PORTION under an old schema |
| Physical sources | Actual unit/SKU compatibility, lot/allocation and reservation/issue native identities, task/station projection and delivery ownership |
| Current recipe applicability | A genuine source proving that the original recipe still applies, and a genuinely incompatible fixture. A newer publication alone is not declared invalidating by these supplied rules |
| Fault/recovery setup | Real atomic-settlement, local communication, process-stop and backup boundaries, with independently observable before/after committed cuts |
| Coverage index/platforms | Exact original scenario/gate mapping and supported local platform/hardware variants |

The quotation field order, stored generation/revision distinction and original
custody requirements are already frozen in the cases. Native binding supplies
literal bytes and identities; it cannot change quantities, prices, required lack
of effects, compatibility, atomicity or pinning to fit implementation behavior.
If the specified fixture cannot be acquired genuinely, record UNBOUND and the
missing binding. Do not fabricate sources or mark a reduced substitute passed.

Each execution row must retain frozen version, case/variant ID, fixture binding,
tested revision, environment/layer, actual result, evidence reference and remaining
gap. A specification correction requires a separately versioned independent
rationale retaining v1 and its results. All 24 cases below start NOT_RUN.
