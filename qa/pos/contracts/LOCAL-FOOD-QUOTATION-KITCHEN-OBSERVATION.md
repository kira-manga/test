# Saved quotation kitchen observation

Additive behavior contract for #28/#30. It supplements the current own-check
diagnostic in [kitchen execution](LOCAL-FOOD-KITCHEN-EXECUTION.md) and
[later quotation ingress](LOCAL-FOOD-ROUTE-FREE-ADD.md#later-physical-ingress).
It does not introduce a positive capability status or change the wire schema.

## Nonempty unsent work

The protected observation covers the whole stored order, including members beyond
the selected detail page. Saved quoted portions are unsent work, not permanently
unavailable work merely because their stored representation has no concrete route.

After closing their complete authentic original quotation batches, the read may
prepare current routing for those exact saved quotations. Such preparation requires
the installed quotation-binding path, genuine FOOD producer/history support and
the same protected Master loan. It neither rewrites a portion nor substitutes a
projected routed value for its original stored row.

- When binding support or applicable routing is unavailable, report `UNAVAILABLE`.
- When the exact combined quoted/routed unsent work lacks applicable kitchen
  execution support, report `UNAVAILABLE`. Configuration alone is insufficient.
- When both preparation boundaries are satisfied, report `UNKNOWN`, not
  `UNAVAILABLE` solely because the portions are quoted. This diagnostic still
  grants no permission or promise that a subsequent mutation will succeed.
- Missing/corrupt original evidence, I/O, cancellation, expired ownership and
  authorization failure remain failures, not ordinary configuration absence.
- DELIVERY fulfillment remains unavailable until its required execution path is
  supported. Genuine local DISPLAY support does not supply DELIVERY or PAPER.

Preserve exact order identity, storage revision and whole-order unsent count.
Preparation never reprices, binds storage, reserves/issues stock, creates tasks,
locks collection money or changes any business row. The Master independently
rechecks all relevant authority and source conditions at mutation commit.

## Unchanged boundaries

Zero-unsent observations retain the existing contract. The later
[owner empty-check decision](../requirements/OWNER-FOOD-EMPTY-KITCHEN-STATUS.md)
resolves the earlier ambiguity: an authorized actual empty unpaid check reports
`NO_UNSENT_WORK` with count zero regardless of kitchen sending support. This is
not a positive sending capability or permission; existing Draft/Add gates remain.
Cancelled, issued, paid, pending-original and reconciliation obligations keep
their existing identities and recovery rules. No legacy fallback, positive UI
authorization or client-acknowledgement requirement is introduced.

Independent whole production persistence/RPC tests remain required; source,
projection or codec checks alone do not establish development completion.
