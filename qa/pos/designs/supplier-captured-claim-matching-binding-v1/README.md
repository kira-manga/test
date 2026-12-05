# Captured invoice matching — binding clarification v1

**Version 1.0.0**, frozen **5 November 2026**. This separately versioned clarification supplements the unchanged **CCM v1.0.1**, cases **CCM-01–CCM-11**. Every application result remains **NOT RUN**. This is a public behavior proposal and independent requirements consistency assessment, not implementation or execution evidence.

## Consistency conclusion

The proposed bounded stocked-goods action is consistent with PUR §§1–5/9, DOM §§2/4.8/5/7–8, INTAKE authority/state/preservation, UNIT immutable history, POL §1 and the frozen CCM expectations, with the following explicit distinctions:

- Source qualification is a new invoice-source association decision. Original capture stays `CAPTURED_AT_BRANCH` with documentary-only unqualified selectors; exact bytes, metadata and original result never change. Qualification does not authenticate the supplier, approve physical receipt/inspection evidence or grant settlement.
- Every successful partial command recognizes only its new accepted billable allocation. One invoice identity can have several distinct incremental allocations. A retry adds none; the invoice guard cannot block legitimate remaining quantity merely because the same invoice already has a partial allocation, or allow another full recognition through another captured-file identity.
- The finite ceiling tests the full immutable supplier claim amount, including unmatched lines, not PO-agreed value, selected match amount or remaining unpaid value. POL §1's explicit company-head no-ceiling option remains supported. Missing permission/limit configuration is not unlimited. Other applicable current company action/scope/category/approval constraints remain enforced.
- Recognized operational obligation is distinct from raw claim, dispute classification and settlement eligibility. A recognized exact portion may still await the company's separately configured permission to settle before a dispute is resolved. No policy is selected for price/tax/quantity variances.

A universally mandatory finite ceiling would conflict with POL §1's explicit no-ceiling option. The clarification preserves that option and therefore does not require a change to the original policy.

## Bounded public binding

| Surface | Binding |
| --- | --- |
| Mutation | `local.purchasing.invoice.match-recognize`, version2. Current `PURCHASING_INVOICE_MATCH_RECOGNIZE / PERFORM`, with the full-original-claim ceiling rule, is required at the serialized Master commit. No matching-only operation is introduced. |
| Success | `purchasing.captured_invoice_matched_recognized`; one exact new matched quantity/value and one incremental payable allocation commit with original result/audit/journal/outbox. |
| Source read | `local.purchasing.invoice.match-recognize-source`, version2. All three current grants are necessary: `PURCHASING_READ / PERFORM`, `INVENTORY_QUANTITY_READ / PERFORM`, `INVENTORY_COST_READ / PERFORM`. A cached grant or combined mutation permission does not replace them. No original bytes are returned. |
| Documentary access | Original browsing/bytes/export remain under INTAKE's independent document-read/export grants. New mutation/source-read grants do not imply original-byte read or export. |
| Original source gate | An explicitly selected actual completed primary original, its actual revision, trusted branch/supplier, exact literal reference/date and saved claim `sourceEvidenceId` must agree. Absence stays absence; no trimming/case folding or substituted date repairs this association. |
| Original failures | `purchasing.original_required`, `purchasing.original_revision_conflict`, `purchasing.original_association_mismatch`. Use isolated single-failure variants. Cross-scope denial, corrupt history, malformed bodies and precedence among simultaneous failures remain subject to the separately published full source contract; these codes cannot fabricate a known outcome. |
| Separate immutable event | Retain actual original/revision, claim/line, approved PO/revision/allocation, accepted receipt/line/revision, exact historical quantities/conversions, actor/current authority, new payable allocation and original operation/result. No source document or saved claim is overwritten. |

For new work, the Master independently rechecks current admission/session, this grant/limit and all relevant source/allocation heads in the controlled transaction. Source qualification, accepted billing allocation, payable increment, durable result/audit/journal/outbox are atomic. Revocation-before-commit refuses; commit-before-revocation preserves the historical result while refusing new work. Existing explicitly scoped original-result recovery is independent of fresh command/source-read authority and never adopts the original actor.

## Relation to frozen CCM and remaining dependencies

B-02 is clarified for the combined action/source read; B-03 is clarified for the exact stocked-goods recognition point. A CCM “match” mutation in this bound profile invokes the combined financially authoritative action. Capture remains documentary-only. The frozen matching-only alternative in CCM-08 is not exposed here: an actor lacking the new combined grant is refused.

B-01's full request/source contract still must bind exact fields, bounds, durable identity/digest, expected-head shape, result projections and failure precedence. B-05's actual existing invoice-identity version/normalization remains a required public/runtime binding, not a claim that a guard has been inspected or implemented. B-04's material-discrepancy/tolerance/variance/settlement policy and B-06 native prerequisites remain unresolved. This clarification adds no default tolerance, lesser-price rule, service acceptance, no-PO basis, general ledger, tax/rounding, payment or retention policy. Those original workflow requirements are not waived.

The same supporting L0/L1, required real non-device L2/L3/L5 and applicable L4, and separately deferred native/owner profiles from CCM remain NOT RUN. Tests must use actual production persistence, protected local adapter and admitted Client–Master communication. No central implementation/verification or fake central substitute is authorized.

## Sources and preservation

References: [PUR](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md) §§1–5/9; [DOM](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§2/4.8/5/7–8; [POL](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§1–2; [INTAKE](../../contracts/purchasing-documentary-intake.md) authority, states and preservation; [UNIT](../../contracts/LOCAL-CATALOG-UNIT-AUTHORITY.md) authoritative history; [Master directive](../../requirements/OWNER-MASTER-AUTHORITY.md); [device directive](../../requirements/OWNER-DEVICE-VERIFICATION.md); [unchanged CCM v1.0.1](../supplier-captured-claim-matching-v1/README.md).

The exact public binding input is retained in `fixtures.json`. `source-manifest.json` pins all four CCM v1.0.1 files and this clarification's three other files. No CCM byte/outcome is modified. Any later clarification retains this version and needs a separately versioned requirements rationale before execution.
