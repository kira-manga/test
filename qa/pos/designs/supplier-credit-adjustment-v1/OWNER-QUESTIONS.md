# Requirement decisions for supplier financial adjustments

These questions come only from the allowed original requirements. They are not implementation findings, permission requests, or proposals to reduce scope. Recommended options are requirements-only recommendations, not authorized decisions. The lead records owner clarification and separately versions affected assertions before execution; the executor must not choose an option from observed code behavior.

## Q-SCAD-01 — Direction, issuer and input sign of “DEBIT”

**Original basis:** Purchasing §1 line 18 and §6 lines 77–79; blueprint §4.8 line 222 defines agreed credit/debit value, while purchasing §5 line 71 explicitly demonstrates only a credit reducing payable. Blueprint §2.1 line 35 permits signed Money. Supplier-issued debit and buyer-issued debit terminology can describe opposite obligations.

**Decision:** Is the UI/type from the branch's payable perspective, and does it take a positive magnitude plus direction, or an explicitly signed agreed amount? What is the permitted zero correction behavior?

**Recommended option:** Explicitly label decrease/increase in what the branch owes; CREDIT decreases and DEBIT increases, positive entered magnitude, signed ledger effect derived from the agreement. Require the issuer/source, reject zero as a financial correction unless a separately identified evidence-only record is intended. Alternative: retain issuer-specific note labels but also require explicit obligation direction; never infer direction from an ambiguous label alone.

**Affected:** SCAD-02 input label/type and SCAD-06 two-minor-unit upward correction/sign/zero variants. Numeric meaning remains explicit: after CORE credit100, agreed increase60 leaves due260; 299.96−99.97+0.02 leaves due200.01. No ambiguity permits a cash/stock effect or historical edit.

## Q-SCAD-02 — Excess credit, negative balances and already settled invoices

**Original basis:** Purchasing §5 line 67 explicitly keeps overpayment, supplier credit and unapplied allocations separate; §6 lines 77–79 separates agreed credit from actual refund. Blueprint §4.8 line 220 says allocation cannot exceed source funds/payable, but does not specify representation of an agreed credit exceeding remaining due.

**Decision:** Should excess agreed credit be recognized as an unapplied supplier-credit/refund obligation with invoice due zero, or as a typed signed supplier balance? What review/allocation/refund rules apply when the invoice is already fully paid?

**Recommended option:** Cap invoice allocation at its remaining due while retaining the entire residual in an explicit supplier-credit/refund obligation. A later invoice allocation or actually evidenced supplier refund consumes it once. Alternative: signed supplier balance with an equally explicit recoverable-credit component and source allocation history. A review gate may delay recognition, but must preserve all agreed source/evidence and visibly pending allocation; silent rejection, clamping/discarding, fake purchase or fictional refund cannot satisfy original scope.

**Affected:** SCAD-12 excess and fully settled variants. Exact source400 at current due300 must preserve residual100; refund40 then allocate60 to later invoice200 yields later due140, original due0, actual drawer inflow40. The core credit100/due200 and exact credit300/due0 assertions are not blocked by this decision.

## Q-SCAD-03 — Capture and allocation before invoice/receipt matching

**Original basis:** Purchasing §5 lines 63–67 retains actual unmatched/disputed claims, allows explicit credit allocations and separates supplier credit. Blueprint §4.8 lines 219/222 permit invoice/claim sources, and line 226 retains invoice-before-arrival without invented receipt. Recognition timing and credit allocation to an unapproved amount are not fully specified.

**Decision:** Can an agreed source-linked credit reduce a recorded but unmatched/disputed invoice immediately without approving it, or is the credit retained as pending/unapplied until authorized matching/allocation? Can an agreed claim credit be retained before any invoice exists?

**Recommended option A:** Capture the complete agreed credit locally, and allow a permitted invoice allocation while preserving matching/approval status independently. Recorded invoice1000 with agreed credit100 has adjusted claim900 but zero approved settlement eligibility in the no-receipt fixture. If there is no invoice, preserve the identified claim/source as unapplied credit until explicit allocation.

**Alternative option B:** Preserve credit100 as separately pending/unapplied against original unmatched claim1000 until an authorized matching/allocation transition. Both options must produce due900 with one credit100 after valid matching; neither creates stock, actual payment, implicit variance approval or a second payable. Rejecting the ability to capture a legitimate claim requires an explicit owner scope decision rather than an executor shortcut.

**Affected:** SCAD-08 before-arrival and pre-invoice variants. Accepted-return credit300 and its separate250 carrying value/50 variance already have explicit original numeric requirements.

## Q-SCAD-04 — Agreed-source evidence and duplicate note identity

**Original basis:** Purchasing §§2/5/6/8 lines 33,65,67,77–79,99; blueprint §2.1 line41, §4.8 line222 and §5.4 line308. Invoice duplicate normalization is explicit; the exact natural-key policy and compulsory evidence fields for supplier notes are not.

**Decision:** What identifies an agreed note/claim independently of transport operation ID, which original reference/date/issuer/evidence is required, and what constitutes the same note under case/spacing/reference variants? Which evidence must be captured locally before posting under company policy?

**Recommended option:** A retained immutable agreed-source identity scoped to company/supplier and designated posting authority, preserving original note reference, issuer/date, amount/currency, reason, approval and invoice/claim relationship. Apply a versioned reference-duplicate policy analogous to the original invoice policy; unresolved cross-branch discoveries remain controlled reconciliation, not prior global uniqueness. Source allocations/refunds may never consume more than its agreed amount. Two distinct agreements of equal amount are valid distinct sources.

**Affected:** SCAD-03 missing evidence, SCAD-05 note-reference-only duplicates, SCAD-07 source-consumption race. Replay of the same already-identified source and changed payload under the same operation ID is unambiguous and must not double post regardless of this decision.

## Q-SCAD-05 — Financial correction versus cost/tax correction

**Original basis:** Purchasing §§6/7 lines 79,85–91, operational §11 line290, blueprint §4.8 lines222–232, company policy §3 line45. A credit affects financial claims, while explicit acquisition-cost correction has separate remaining/consumed value treatment; tax uses original invoice/credit allocation. Launch fiscal classifications remain external facts in original open-decisions §3 lines77–82.

**Decision:** Which agreed source reasons also require an explicitly linked acquisition-cost/variance transition, and which net/tax/gross supplier credit fields and original-rule allocations are mandatory? Confirm any configured percentage approval denominator if such a supplier-adjustment ceiling is enabled; it is not selected in this suite's fixed-amount fixture.

**Recommended option:** Preserve financial source/allocation independently of stock quantity, physical settlement and sale-price publication. Require any necessary valuation/consumed-cost correction to be an explicit traceable linked effect using pinned original cost, with one total variance and no historical rewrite. Preserve agreed original net/tax/gross shares; qualify real company tax/fiscal rules separately. Do not derive a purchase credit's tax from today's retail tax checkbox or current sale price. If percentage ceilings are enabled, define their original-document/amount basis explicitly and enforce them with the amount ceiling.

**Affected:** SCAD-06 tax variant and SCAD-08 claim/cost recognition timing; the agreed-return original example requires 300 credit distinct from250 carrying value with50 explicit variance. CORE intentionally requests no cost adjustment, so its stock quantity/value and selling-price cuts remain unchanged. This question does not authorize a full general ledger or a central/fiscal implementation phase.
