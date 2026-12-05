# Current local branch-document reports v1

Author/implementer: `/root`. LOCAL ONLY, staging source; NOT compiled, integrated,
independently reviewed or executed. Original authority:
`/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`, Operations cash/report
separation, TAX-09, CFG-05/06. This bounded increment does **not** complete reporting.

## API and semantics

Package `com.ukkera.pos.sales.store`; `LocalBranchReportReadCodec.request(query)`
dispatches `sales.branch-report.read/v1` through the actual authenticated master
read service, real transaction and validated durable source/claim/companion readers.
`LocalSalesHandlers.reads` registers the handler; the sales service read allowlist
contains its query. No direct UI DAO, seed, in-memory report store or central call.

`LocalBranchReportQueryV1(section, after = null, limit = 5, delivery = VIEW)`:

- Sections: CASH_SESSIONS, COLLECTIONS, PAID_SALES, ACCEPTED_RETURNS, SAFE_TRANSFERS.
- Ascending durable document-ID keyset pagination; `limit` is 1..5. Omit `after`
  only to start a report. `nextAfter` is the last selected key when more remain.
- VIEW requires current local BRANCH_REPORT/PERFORM. EXPORT requires both that
  grant and BRANCH_REPORT/EXPORT. Every request rechecks actual current policy.
- The only response body is `LocalBranchReportResultV1.Page(section, delivery,
  after, rows, nextAfter)`. Retain the OUTER `ReadReply.Data.branchRevision` and
  `observedAt`, authenticated actor and exact master/connection lifetime.
- Missing or forbidden capability uses normal typed read-unavailability; no
  serialized protected data or default zero document is returned on denial.

Rows carry bounded IDs, logical document revision, optional related document/session,
stored status, an original CASH SESSION business date where applicable, pending
count, and closed named exact EGP Money metrics. No staff names, private reasons,
payer/reference/contact, costs, margins, raw source objects or credentials.

- Cash sessions: opening, received, change, refunds, pay-ins, pay-outs, safe drops,
  expected/reserved cash and external collection/refund totals. Closing expected,
  actual count/variance/retained float/safe delivery appear only when recorded.
- Collections: locked payable, actual applied collections, remaining amount,
  cash/external partitions and actual unresolved-attempt count. COVERED is not
  relabelled as a paid document; pending physical facts are not invented payments.
- Paid documents: immutable before-discount payable, advertised reduction, posted
  payable, and ITEM_NET/ITEM_TAX/CHARGE_NET/CHARGE_TAX after-discount components.
  Do not subtract the explanatory discount a second time.
- Accepted returns: original allocated accepted amount, actual applied refunds,
  remaining liability, cash/external refund partitions and original component
  allocations. Approval/acceptance is not treated as a physical refund.
- Safe transfers: actual transfer amount, status and acknowledgement-pending count.
  Never count a custody transfer or opening float as sales/revenue/expense.

## UI and export obligations

Display these as **current local document pages**, not day revenue, a complete
ledger aggregate, fiscal statements or company totals. There is no date filter in
this profile: old paid-document rows do not provide an authenticated posting-date
index, and using the cash-session date or current time would invent one.

Keep the selected section and cursor. Show current page plus next/reset controls;
do not show accumulated branch totals. On a master/actor/session change clear
private report views; on a branch-revision change during pagination require an
explicit restart instead of silently combining cuts. Normal session lifecycle and
reauthorization must also protect retained/cached display and export publication.

`LocalBranchReportCsvV1.encodePage(page, branchRevision, observedAt)` formats a
bounded UTF-8 CSV **page**, not a whole-report sum or export grant. It accepts only
an EXPORT-shaped page and includes section, cut/time/cursors and exact minor units.
An empty page retains metadata rather than emitting a fabricated zero document.
Obtain the EXPORT page freshly from the current master and verify delivery is
still bound to the same current interactive capability before writing it to an
explicitly owner-selected local destination. A file writer/chooser is a separate
platform capability; until real binding exists the UI must keep export unavailable,
not claim that bytes generated in memory are a saved file. Preserve cancellation
and uncertain-write handling; do not upload, auto-open or send exports externally.

## Remaining reporting scope (required, not silently deferred to central)

Period/shift/business-calendar posting indexes and historical migration/backfill;
complete same-cut aggregate snapshots; tender/terminal detail and reconciliation;
inventory quantity/cost/valuation/expiry with separately granted sensitive values;
purchasing invoices/payables/advances; kitchen waste/remake and incident reporting;
controlled adjustments/exchanges/deposits; local financial/account mappings;
actual platform file delivery and audited export lifecycle. New source profiles
must be added with their authentic provenance, not guessed values. Company-wide
central aggregation alone remains under the owner's central-phase hold.

Independent tests/expected results are NOT authored here. Existing requirements-based
frozen cases must be wired by a separate executor; no current source review or build
will be represented as business acceptance. Planned separate source reviewer must
assess field scope, arithmetic, durable-source links, pagination and CSV boundaries.
