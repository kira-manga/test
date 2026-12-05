# Captured supplier invoice: exact goods matching

Public local contract for #21/#22. This is a bounded stocked-goods workflow,
not a claim of completed purchasing, settlement or runtime verification. The
unchanged [CCM v1.0.1](../designs/supplier-captured-claim-matching-v1/README.md)
and [combined-action binding](../designs/supplier-captured-claim-matching-binding-v1/README.md)
retain their original expectations and outstanding execution requirements.

## Authority and immutable sources

- `local.purchasing.invoice.match-recognize`, version 2, combines one exact
  accepted-goods match with its incremental operational payable. Current Master
  permission is `PURCHASING_INVOICE_MATCH_RECOGNIZE / PERFORM`. Its monetary
  limit uses the **entire immutable supplier claim**, including unmatched goods
  and charges, not the selected increment, PO value or remaining due. An explicit
  company no-ceiling policy is supported; missing configuration is not unlimited.
- The completed primary original must match the captured claim's evidence ID,
  actual revision, branch, supplier, literal reference and date. Capture metadata,
  bytes, status, source qualification and original result never change.
- Every match retains the actual invoice/line, PO/allocation, accepted valued
  receipt/line, original document, exact historical units, versions and operation
  identity. One captured invoice currently supports one selected PO and one
  allocation per invoice line. Only exact goods terms are recognized. A quantity
  excess may remain unmatched while an otherwise eligible bounded part matches.
- Source quote `local.purchasing.invoice.match-recognize-source`, version 2,
  requires all three current `PERFORM` grants: `PURCHASING_READ`,
  `INVENTORY_QUANTITY_READ`, `INVENTORY_COST_READ`. A quote reserves nothing.
  Documentary metadata/bytes/export have separate existing documentary grants.
- Current admission, session, recovery and original-actor restrictions apply.
  A retained result uses the original combined financial requirement and full
  claim amount; lookup neither re-prepares the command nor adopts another actor.

## Requests and results

The mutation explicitly selects `matchId`, `invoiceId`, `invoiceLineId`,
`originalDocumentId`, `orderId`, `allocationId`, `receiptId`, `receiptLineId`,
positive exact base `quantity` and `reasonCode`. Expected invoice, original,
order, receipt, order-match and order-billing revisions are positive **storage
revisions**, not domain counters. Expected progress, receipt-billing and payable
revisions are nullable: null means observed absence before first acquisition.
The source quote carries the same source selections and returns current heads;
the final Master transaction checks them again.

Success is `purchasing.captured_invoice_matched_recognized`. The result binds the
original claim/revision, match identity, recognized quantity/net/tax and resulting
progress/payable revisions. Retrying the original adds nothing; later distinct
eligible allocations add only their own increments. The existing match, progress,
PO-match, PO-billing, receipt-billing and payable ledgers commit atomically with
the retained result, audit and outbox. Matching moves no stock, valuation or cash.

Consistent missing/incompatible originals use the separately bound
`purchasing.original_required`, `purchasing.original_revision_conflict` or
`purchasing.original_association_mismatch` refusal. Corrupt history and malformed
responses are uncertainty, not invented business refusals. An absent/unsupported
invoice source or a finite PO deadline without qualified deadline history defers
as `SOURCE_UNAVAILABLE`, without retaining a terminal decision.

## Recognition display and settlement are different

The original capture remains `UNMATCHED_UNAPPROVED`. Its separately linked
recognition overlay uses:

- `PARTIALLY_MATCHED_RECOGNIZED`: at least one raw goods quantity is not fully
  matched, even if that remainder has zero monetary value.
- `MATCHED_RECOGNIZED`: **all raw goods quantities** are matched. This status does
  not assert that separate invoice charges were recognized or settlement approved.

Those statuses and matched quantities are independent of cost visibility. A
cost-redacted projection omits monetary fields and charges, without changing
goods completion. An authorized cost projection separately shows raw claim,
recognized payable, unmatched claim, credits, payments, remaining due and reserved
amounts. Recognized payable plus unmatched claim equals the original raw claim;
remaining due plus credits and payments equals recognized payable.

In this bounded goods-only workflow, `settlementEligible` cannot be true until
every raw goods quantity and the entire raw claim are recognized **and no separate
unresolved charge remains**. A present zero-value charge is still an unresolved
charge; zero unmatched money is not proof of completed quantities or policy.
An eligible projection still grants no payment permission and moves no money.
No price/tax variance, service acceptance, charge-resolution, uncontested-payment
or no-PO approval policy is invented by this contract.

## Restricted client profile

`INVOICE_MATCHING` provides fixed `pos.invoice-matching.read`, `.execute` and
`.lookup` routes. It admits this one command, mixed-format invoice reads, PO reads,
the exact source quote and exact-ID documentary metadata. It excludes capture,
legacy matching, reference discovery, document scans/bytes/export, configuration,
credits, payables and physical-payment procedures. The common UI permits only
the matching form with scalar inputs and invoice-local line choices. Incompatible
saved originals remain retained and unavailable, not silently discarded or retried.
