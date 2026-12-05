# Existing operational pricing posting boundary

Version 1.0.0 clarification for #23/#28/#59. This records the existing selected
policy; it neither changes prices nor introduces a new rounding profile.

The accepted [final plan §7.1](../../../docs/pos/plan-review/FINAL-PLAN.md)
specifies exact contributions, HALF_UP of the initial document payable, and
stable largest-remainder component postings. The original
[domain blueprint §2.1](../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
requires a named monetary boundary, exact conservation and stored original
allocations. These rules do not select independent HALF_UP net and tax subtotals.

## Initial item-only operational quote

For the selected `linear-protected-components-half-up-lr/v2` operational profile:

1. Preserve exact configured quantity, unit price and tax contributions. Inclusive
   prices already contain their tax; exclusive prices add the exact tax contribution.
2. Each individual portion has separate exact item-net and item-tax components.
   A shared commercial line does not combine its portions into one posting component.
3. Sum the exact components for this saved quote document. HALF_UP that payable at
   the currency's minor-unit boundary. Do not separately round every component,
   commercial line or tax subtotal and then use their sum as the document payable.
4. Floor each nonnegative exact component to minor units. Allocate the residual
   minor units needed to reach the posted document payable to components in
   descending fractional-remainder order, with ascending stable component key for
   ties. A component receives at most one residual minor unit at this boundary.
   Item keys are `p/<canonical-portion-UUID>/item/net` and
   `p/<canonical-portion-UUID>/item/tax`.
5. The saved component postings sum exactly to the saved payable. Net/tax summaries
   sum those postings; they are not independently rounded replacement totals.

This is the initial item-only boundary, not a specification of every discount,
charge or fiscal calculation. The accepted profile's separate protected-component
rules continue to govern later adjustments. Other fiscal boundaries require
their own qualified profile; this operational policy is not universal legal approval.

## FOOD read boundary

Each saved FOOD price batch retains its own original quote document and postings.
A later current-amount read sums the applicable original portion postings without
recalculating prices, rounding a new whole-check document or merging batches.
Historical validation must admit the original stored pricing profile; arbitrary
saved net/tax/gross values cannot replace genuine source evidence.

Existing frozen expectations remain unchanged. A fixture assuming a different
posting boundary requires an explicit, independently derived and separately
versioned resolution; it is not silently corrected or counted as an executed pass.
