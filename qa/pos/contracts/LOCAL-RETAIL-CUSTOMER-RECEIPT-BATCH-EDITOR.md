# Shared counter receipt — multi-portion editor

This is an additive application input contract for the existing
[customer-receipt command](LOCAL-RETAIL-CUSTOMER-RECEIPT.md). Its Master authority,
1–32 sorted distinct portions, units/precision, quantities, original paid evidence,
explicit attested UTC time/Cairo zone, atomic head/event and no-business-effect
rules are unchanged. The existing single-portion form version1 remains available
and unchanged; each observation is a single original operation, never one request
per line. No central service is authorized.

The [public result-code binding](LOCAL-RETAIL-CUSTOMER-RECEIPT-RESULT-CODES.md)
clarifies the existing envelope literals without changing command/result formats.

## Shared public application inputs

`RETAIL_CUSTOMER_RECEIPT` form version2 uses root SALE_ID,
EXPECTED_CUSTOMER_RECEIPT_REVISION, CUSTOMER_RECEIVED_AT and
CUSTOMER_RECEIPT_TIME_ZONE, plus LINES containing 1–32 distinct rows. Each row
has its original PORTION_ID, UNIT and QUANTITY_SCALE, and explicitly entered
positive exact QUANTITY. Row identity is that original portion identity. Duplicate,
unknown, altered metadata, over-received, empty or excessive rows, unrelated extra
fields and mixed single/batch shapes do not create a staged operation. The current
head must match the explicitly observed revision before staging. No observation
time, zone, quantity or revised CAS is inferred.

Caller row order is selection order, not canonical wire order. Valid unique rows
may be supplied in any order; staging preserves their identities and quantities
and sorts the resulting command portions by canonical portion ID. Duplicate rows
are refused, not merged or silently removed.

A caller may stage supported multi-portion inputs through the actual application
workflow port; the real protected initiating journal must save the complete request
before submit. This contract does not expose or permit bypassing that journal.
The command and result stay version1; the new application form shape is version2.
Recovery reuses the exact durable operation/body/actor and does not reread/rebase
the body against a new head or change the observation time.

## Connected editor and paging

The current receipt head stays read-only. Its paged original-portion list offers
an explicit multi-portion editor link for the currently shown page if some goods
remain unobserved and a record-command/current-owner hint exists. The new
CUSTOMER_RECEIPT_BATCH reference uses the page's first original portion as id,
the sale as parentId and the observed head revision. Opening the editor must
revalidate that original and revision; missing evidence is unavailable, not an
empty head. The editor shows only that clearly identified page (up to16 originals),
not an undisclosed whole-sale selection. Other pages remain reachable through the
existing head pagination; there is no truncation of the sale's original directory.

Only remaining original portions on that page are prefilled, with readonly
identity/unit/precision and blank quantities. Staff remove portions they did not
observe, enter each chosen quantity and explicitly attest one time/Cairo zone.
There is no blank-row creation, duplicate row or implicit full-quantity handover.
The staged review summarizes every chosen quantity. A stale editor cannot change
its pinned revision to save. A page with no remaining goods or a full64-event head
offers no editor. RETURN_LOOKUP is documentary and never exposes either editor;
a denied RECORD request never retries under documentary permission.

All validation and staging behavior is shared across Android, Desktop and Apple.
Client hints improve presentation only; the Master independently enforces current
session/device/account/policy/owner access at execution. Scripted-port tests can
verify this input/presentation boundary, not native persistence or admitted RPC.
