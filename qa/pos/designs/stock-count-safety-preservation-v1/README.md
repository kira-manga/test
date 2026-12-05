# Stock-count safety preservation — v1

**Frozen 4 November 2026. Execution: NOT RUN. Tested revision: none.**

This is a narrow regression specification, not full STK/CAT acceptance. It covers
counts of already unsafe stock, existing reservation/collection claims, later
receipts of the same unsafe lot, and durable historical results. Expectations
come from original requirements, not a particular implementation.

- [Cases and source mapping](cases.md)
- [Exact synthetic fixtures](fixtures.json)

## Contract boundaries

1. Existing expired, recalled/blocked, quarantined and reserved quantities cannot
   become advertised or sold as available merely because a count was posted.
2. A count records a movement cut, actual observation and controlled adjustment;
   it reconciles later movements or requires recount. It does not rewrite a
   receipt, sale, earlier count or reservation to make totals agree.
3. Counting does not resolve an external payment, cancel a customer's claim,
   create a sale/refund, or silently expire an unknown-payment reservation.
4. The later-location fixture uses the **same qualified lot identity** with an
   expressly lot-wide active recall or an unchanged expired date. It does not
   assume that receipt-specific quarantine applies to every later receipt.
5. Exact completed-count outcomes apply after the authorized, verified count
   workflow posts. Necessary configured approvals must be supplied legitimately.
   This specification neither creates a count-review policy nor prescribes its
   thresholds, intermediate statuses, approval powers or release procedure.
6. The mixed-stock selection fixture specifies an already-established snapshot.
   It is not a claim that every count must leave otherwise safe stock released.
   Count-shortage hold policy and shortages conflicting with reserved claims are
   explicitly unresolved below; they must not be guessed from observed behavior.

Names in the JSON are symbolic business labels, not wire identifiers, tables or
API signatures. Map them consistently to valid identities without changing
quantities, relationships, quality scope or expected results. Money is EGP minor
units; quantities are exact base-unit decimal strings. Reserved quantities overlap
physical stock; they are not an additional physical bucket.

## Verification layers

| Layer | Required work |
| --- | --- |
| L1, bounded arithmetic/selection | Exercise the production quantity/selection planner where such a boundary exists, with the fixed inputs and independent expected numbers. The count matrix is four unsafe reasons × three counts, not an unbounded stress test. No device is needed for this arithmetic. A copied reference calculation alone is not production evidence. |
| L2, required non-device integration | Exercise real authorized master commands, the production planner, persistence and selected production SQLite driver. Check committed stock/history/results/obligations from a fresh connection, not only return objects. Establish fixtures with supported production workflows or documented synthetic provisioning; do not replace storage with an in-memory repository. |
| L3, local boundary | Exercise the protected same-device adapter and real local client/master communication. Use N2 (WAN unavailable, no standby) plus N4 duplicate/lost-response/stale-request variants. No central service is simulated or needed. |
| L5, durable failure/restart | Run SCS-D01 with real local persistence, process restart and supported local backup/restore. A planner test or re-created in-memory object does not satisfy this layer. |
| L4/L6, separate runtime campaign | Repeat applicable inventory/collection/read/retry workflows on Windows, macOS, Android, iPhone and iPad in required master/client roles, including actual lifecycle interruptions. Record the supported minimum OS and device/driver before execution; originals do not supply universal minimum versions. Physical shutdown is distinct from process kill. Unrun device cases remain unverified, not a reason to defer arithmetic or required non-device integration. |

The device/owner campaign is separate under OWNER-DEVICE-VERIFICATION.md. Missing
production code, known defects and failed non-device tests cannot be renamed
deferred device testing. Central implementation and verification remain held.

Keep a concise execution record: v1 case/fixture, tested revision, actual command,
environment/driver, observed quantities and obligations, outcome and remaining
gap. No execution is claimed here. Preserve v1 when making a separately justified
specification revision; do not weaken expectations while wiring tests.

## Requirement references

All original documents below are under `qa/pos/requirements/original/`.

- **ACC** — `POS_ACCEPTANCE_SCENARIOS.md`: STK-01/02/04/06/07/08,
  CAT-05, REL-01/03/04/08/09/10 and CFG-02/05/06.
- **OPS** — `POS_OPERATIONAL_SPECIFICATION.md`: §8 retail availability and
  unresolved collection; §11 inventory counting/valuation paragraphs; §12
  `stock.receive / count / adjust / transfer` command boundary.
- **CAT** — `POS_COMPANY_POLICIES_AND_CATALOG.md`: §1 scoped current grants,
  approvals and immutable history; §6 lot/expiry/recall capability.
- **DOM** — `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`: §2.1 exact scalars;
  §4.5 stock/lot/reservation/count invariants; §§5.2–5.4 atomic results, recovery
  and errors; §6 authorized read projections; §8 complete recovery state.
- **PUR** — `POS_PURCHASING_AND_RECEIVING_DESIGN.md`: §4 physical custody,
  lot validation and inspection/release; §6 linked corrections rather than
  deletion of used receipts.
- **Q** — `POS_TEST_AND_QUALITY_PLAN.md`: §§2–6 invariants, layers and command
  variants; Q-DB-02/03/04/06/09, Q-RES-01/02/04/09/12, §14 platform gates.
- Later assigned directive: `qa/pos/requirements/OWNER-DEVICE-VERIFICATION.md`;
  independent design/local-only scope: `qa/pos/requirements/OWNER-DIRECTIVE.md`.

## Specified versus unresolved

The safety/history/claim invariants above are specified. The following are **not**
new requirements or passing acceptance cases:

- **U1 — count below a reserved claim:** fixture F-CONFLICT observes 3 units
  against an unresolved claim for 4. Requirements do not choose between refusing
  an adjustment pending reconciliation and a controlled shortage/obligation
  transition. They do forbid deleting the claim, inventing stock/payment or
  silently reselling its allocation. See the bounded probe in cases.md.
- **U2 — new count-shortage holds:** originals do not specify whether a count
  creates an additional hold, which quantities/lots it covers, a disposition
  priority among mixed quality buckets, or how count review clears it. Existing
  independent recall/expiry/quarantine evidence must still be respected.
- **U3 — later receipts and hold scope:** no blanket propagation is asserted for
  a receipt/location-specific quarantine, a repeated supplier label that is a
  different qualified lot, or an unspecified count-review hold.
- **U4 — compatibility:** no legacy missing-field defaults, migration layout,
  historical status synthesis or version-specific count-result format is
  invented. Supported recovery must preserve facts; exact legacy fixtures need
  separately assigned behavior requirements.
- **U5 — valuation detail:** preserve the given historical sale cost exactly.
  This narrow design does not choose an undocumented count-loss cost-allocation
  policy or treat supplier claim value as an inventory adjustment oracle.
