# Recorded payable-summary supplement — v3

This independently derived supplement covers only the unchanged legacy, normalized and many-portions v2 fixtures. It adds expected summary values, no tests. All v1/v2 bytes remain unchanged; no application execution or implementation inspection occurred.

The permitted presentation contract's “Recorded payable-summary semantics” (lines 52–60) defines Before discount as the original payable including original taxes/charges, Advertised discount as its payable reduction, and Exact payable as the original final total. Merchandise-net discount and tax allocations remain distinct required quote details. Original TAX-03/04/05 (acceptance register lines 119–121) retain protected recorded pricing, illustrative 14% tax and exact discount/allocation expectations.

All three frozen quotes explicitly state exclusive 14% tax and zero other charges. Their original prices/quantities and merchandise-net discounts therefore bind the following arithmetic without current catalog values:

| Frozen fixture | Merchandise subtotal | Merchandise-net discount | Final posted tax | Before discount | Advertised discount | Exact payable |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| legacy | 315.00 | 15.00 | 42.00 | 359.10 | 17.10 | 342.00 |
| normalized | 190.00 | 0.00 | 26.60 | 216.60 | 0.00 | 216.60 |
| many_portions | 310.00 | 0.00 | 43.40 | 353.40 | 0.00 | 353.40 |

Legacy: original merchandise before discount is 2 × 120.00 + 75.00 = 315.00. Original pre-discount tax is 315.00 × 14% = 44.10, so Before discount is 359.10. The frozen merchandise-net discount 15.00 reduces its taxed base to 300.00; final posted tax stays 42.00 and final payable stays 342.00. Payable reduction is 359.10 − 342.00 = 17.10: merchandise reduction 15.00 plus tax reduction 2.10. This does not change quote.discount_minor from 1500 to 1710, quote.subtotal_minor from 31500 to 35910, or final quote.tax_minor from 4200 to 4410. Frozen line payables remain 256.50 and 85.50; their final tax allocations remain 31.50 and 10.50.

Normalized: 1.250 × 80.00 + 2 × 45.00 = 190.00; zero discount means original and final tax both 26.60, and both payable totals are 216.60. Frozen line payables remain 114.00 and 102.60. Many portions: 31 × 10.00 = 310.00; zero discount means tax stays 43.40 and both payable totals are 353.40. All 31 line/portion payables stay 11.40 each, with final tax 1.40 each.

The pre-discount tax amounts here are independently derived expected components using the already frozen original tax basis; they are not substitute final-tax fields or instructions to reprice/repair a review response. Stored summary values must have these meanings. The lead binds concrete fields later. If an actual binding lacks the original tax/charge facts or reliable recorded summary, mark it unbound rather than use current catalog/tax/charge configuration. No v1/v2 detailed requirement is replaced or weakened.
