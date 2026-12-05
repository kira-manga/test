# Current unpaid FOOD V3 — posting-boundary resolution

**Version 1.0.0 · 6 November 2026 · FROZEN before execution · NOT RUN.**
Variant `FCP3-POSTING-1.0.0` maps to the existing **FCP3-001–015/D01–D03** in
[cases.md](cases.md), version `FOOD-CURRENT-V3-CASES-1`, and [fixtures.json](fixtures.json),
version `FOOD-CURRENT-V3-FIXTURES-1`. The original files, values and unexecuted status
remain unchanged. [This small posting overlay](posting-resolution-v1.0.0.fixtures.json)
is a separately versioned variant, not a silent replacement or an execution claim.

## Requirement and correction rationale

[LOCAL-PRICING-POSTING-BOUNDARY.md, version 1.0.0](../../contracts/LOCAL-PRICING-POSTING-BOUNDARY.md),
“Initial item-only operational quote” and “FOOD read boundary”, clarifies the
existing selected profile `linear-protected-components-half-up-lr/v2`.
The original [domain blueprint §2.1](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
and [operational specification §§5–6/10](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
require an explicit exact monetary boundary, conservation and original allocations.
The [V3 contract](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE-V3.md), “Business boundary”
and “Compatible protected read”, requires the applicable original batch/portion
postings, complete current source custody and unchanged preparation/money separation.

The original fixture assumed independently HALF_UP-rounded net/tax subtotals.
That is not the selected boundary: sum each saved quote document's **exact**
individual portion item-net and item-tax contributions, HALF_UP the document
payable, floor each component and distribute residual minor units by largest
fractional remainder, then ascending canonical component key for ties. Each
component gets at most one residual unit. Summaries sum those stored postings.
A commercial group does not combine its portions into one component.

This variant corrects only expected postings and values derived from them.
Configured prices, tax modes/rate 14%, quantities, every distinct portion identity,
preparation/fulfillment/cancellation state and **original saved-batch boundaries**
are unchanged. No catalog reprice, new portion, merged batch, different profile,
stock/payment operation or broader test scope is introduced. Original records or
protected evidence are not rewritten. Construct the revised synthetic variant
through genuine supported pricing/source paths before executing the mapped cases.

## MIX: one saved document per original one-portion batch

All values below are integer EGP minor units. A/B/C/E/F retain their original
postings. Only D's independent rounding assumption changes.

| Saved batch | Original net/tax/gross | Selected-profile net/tax/gross |
| --- | --- | --- |
| A | 10000 / 1400 / 11400 | 10000 / 1400 / 11400 |
| B | 4005 / 561 / 4566 | 4005 / 561 / 4566 |
| C | 2631 / 368 / 2999 | 2631 / 368 / 2999 |
| D | 334 / 47 / 381 | **333 / 47 / 380** |
| E | 50 / 7 / 57 | 50 / 7 / 57 |
| F | 10000 / 1400 / 11400 | 10000 / 1400 / 11400 |

D's unchanged exclusive 3.335 has exact net **333.5**, tax **46.69** and gross
**380.19** minor units. The saved document HALF_UP payable is 380. Floors are
333 + 46 = 379; the one residual goes to tax's .69 rather than net's .5.
The saved component postings are therefore 333/47, not 334/47. For comparison,
B's .7 tax remainder receives its document residual; inclusive C's net remainder
40/57 exceeds its tax remainder 17/57, preserving C's 2631/368/2999.

The unchanged genuinely never-sent cancellation of F excludes its original 11400
from current amount, retaining F and its quote/quantity identity. Exact new values:

| Observation | Preserved original variant | Posting-resolution variant |
| --- | --- | --- |
| MIX current item net / tax | 17020 / 2383 | **17019 / 2383** |
| MIX current payable | 19403 | **19402** |
| MIX historical original quote | 30803 | **30802** |
| Visible A/B subtotal | 15966 | **15966** |
| MIX after genuine cancellation of A | 8003 | **8002** |
| PRE before cancellation / after F | 30803 / 19403 | **30802 / 19402** |
| PRE historical at all cuts | 30803 | **30802** |
| PRE all cancelled / EMPTY current | 0 / 0 | **0 / 0** |

All six saved documents conserve original net/tax/gross totals
27019 + 3783 = 30802; live A–E conserve 17019 + 2383 = 19402.
PRICE's existing MIX values become current 19402/historical 30802; original A
remains 10000/1400/11400 and the separate newly priced A remains
15000/2100/17100. Stock, task/issue counts, drawer cash and authorization remain
exactly those in the original fixture. Ordinary prepared/served V3 MIX is 19402;
V2's sent-work amount remains null, with corrected proven PRE known amount 19402.

## ROUND: separate portion components inside the same saved batch

R1 still has three distinct portions R1a/R1b/R1c at exclusive 3.335, all in the
same original saved quote document. Each has exact net 333.5 and tax 46.69 minor
units. Its exact document payable is 3 × 380.19 = **1140.57**, HALF_UP **1141**.
Six component floors sum to 3 × (333 + 46) = **1137**; allocate four residual units:
three tax components receive one each (.69), then one net component receives one
(.5). The net winner is the portion with the lowest bound canonical UUID,
using `p/<canonical-portion-UUID>/item/net`; every other net remains 333.

| R1 component/summary | Exact selected-profile posting |
| --- | --- |
| Tax for each of R1a/R1b/R1c | 47 |
| Net for lowest canonical-UUID portion | 334 |
| Net for each other portion | 333 |
| Gross for lowest / each other portion | 381 / 380 |
| R1 saved net / tax / gross | **1000 / 141 / 1141** |

The original uses symbolic R1a/R1b/R1c without literal canonical UUIDs. Preserve
those three distinct symbolic identities. Preserve any already recorded
one-to-one canonical binding; if none exists, an initial identity-only mapping
of each symbol to a distinct synthetic canonical UUID is permitted. Record that
mapping before fixture creation or execution. This supplies the missing record
representation, not a new portion or a replacement of an already bound identity.
**Do not exchange labels, merge portions, change a recorded binding to select a
winner, or derive the binding from observed production postings.** The complete
exact oracle is: tax 47 for all; net 334 only for the minimum canonical key and
333 for the other two. This frozen rule supplies exact per-portion expectations
for the pre-recorded mapping without guessing a winner. Batch totals do not
depend on the unspecified UUID ordering.

R2 remains its own separate one-portion document at exclusive 3.25: exact net
325 and tax 45.5, HALF_UP document 370.5 → 371; floor total 370 and the one
residual belongs to tax. Its 325/46/371 postings are unchanged. Full ROUND is
therefore **net 1325, tax 187, current/historical 1512** (old net/tax 1326/186).
The 1512 payable alone cannot prove correct stored component allocation.

Do not combine R1/R2 for a later read: exact whole-check contributions
1140.57 + 370.5 = 1511.07 would round to **1511**, whereas the two preserved
saved documents total **1512**. Do not independently round each portion's net/tax:
3 × (334 + 47) + 371 gives the already rejected **1514**. Combining R1's portions
into net/tax subtotal components would give old 1001/140 even with gross 1141;
that also fails this selected-profile component oracle.

## Mapped assertions, layers and freeze

- **FCP3-001/003/004:** use the exact revised MIX/PRE/PRICE values above.
- **FCP3-002:** use R1's per-portion allocation and revised ROUND net/tax; its
  current/historical 1512 and synthetic inclusive-114/exclusive-100 baseline
  20000/2800/22800 remain unchanged.
- **FCP3-005/007:** valid-null/unavailable results, PART300 30000/10000/20000,
  EMPTY zero and FULL32 3648/page 912 remain unchanged. A revised MIX-derived
  valid source uses these corrected original postings; this does not edit an
  actual financial lock/attestation or turn malformed history into valid null.
- **FCP3-006/008–015:** all fixture-derived MIX known values become 19402,
  historical values 30802 and the cancel-A cut 8002. FCP3-012's coherent tuples
  are (41, A NotSent, 19402) or (42, A genuinely cancelled, 8002). English/Arabic
  presentation distinguishes current **194.02**, historical **308.02** and the
  unchanged visible subtotal **159.66**. Generic Money wire validation is unchanged.
- **FCP3-D01/D02/D03:** retain their separate campaign and mapped revised values;
  no emulator/simulator/native/owner result is claimed by this document.

Require exact conservation at every saved document and component, deterministic
stable-key residuals, one residual at most per component, unchanged distinct
portion/batch memberships, and current sum of applicable original stored postings.
Read-page order, grouping, retry, restart and price changes cannot rerun allocation
or move a saved residual between original portions. In FCP3-006 a claimed selected-
profile record with inconsistent/missing genuine original component evidence
refuses even if its aggregate payable happens to match; arbitrary corrected money
cannot be substituted for actual source proof. Original null/source/security/
no-fallback/no-business-effect assertions and all test layers/network/device
requirements remain unchanged.

All mapped cases in variant `FCP3-POSTING-1.0.0` are **NOT RUN**. The public pricing
boundary resolves the posting-policy question. Initial identity-only canonical-key
bindings for unbound symbolic ROUND identities (or preservation of bindings already
recorded) and genuine production source/driver/RPC/device bindings are recorded
prerequisites, not permission to alter business inputs or expected outcomes.
No application test has run for this adjunct; document arithmetic is not a PASS.
Retain original versions and this version before any later correction. Central
implementation and verification remain held.
