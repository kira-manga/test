# Local opening supplier documentary behavior

This additive text-document intake is a bounded local part of the original
opening supplier-obligation requirement (Blueprint §4.8, company policies §7.5,
UX-01/02). It does not complete generic attachments, PDF/image intake, import,
settlement, or all opening setup.

## Observable contract

- Each opening debt requires its original evidence UUID, a nonblank original
  source identity (at most 128 characters, no control characters), and the actual
  original plain-text documentary content. An arbitrary UUID, file path or
  invented summary alone does not constitute a captured document.
- This intake accepts valid UTF-8 `text/plain` originals of 1–4,096 bytes. It must
  retain their exact content, including legitimate whitespace, newlines and
  Unicode, with the separately entered source reference/date/amount/terms.
  Unsupported or malformed content is refused safely; bounds do not authorize
  truncation or normalization of the original document.
- The Master derives content digest and byte size, capture actor/time/operation,
  posting scope, evidence/obligation/supplier ownership, purpose, original-retention
  and financial-access classification. Capture status is separate from asynchronous
  upload. Required local evidence and the debt/result/audit/journal/outbox commit
  together before a success is exposed.
- Branch-local permanent source/evidence identity guards prevent another posting
  of the same original under another operation or obligation UUID. Distinct
  originals for one supplier remain allowed. This does not promise alias-aware
  or disconnected-company-wide duplicate detection.
- Shared entry, saved-intent review, authorized readback and original recovery
  preserve the full document. Presentation may divide it into ordered readable
  parts, but joining those parts must reproduce the exact original. Unicode
  characters may not be damaged or replaced. Language change must not alter data.
- Changing any opening-debt draft field withdraws the previous confirmation;
  confirmation and save do not themselves post financial effects. Back/cancel
  before submission creates no debt. After submission, uncertainty retains the
  same immutable operation rather than authorizing a new debt or a fictional undo.
- Protected reads require current purchasing and inventory-cost access at the
  authoritative Master. A no-cost view does not read existing debt or infer zero.
  Create, read and recovery authority remain distinct; cached Client hints do not
  grant permission. Current session/permission loss retires private presentation
  without rewriting the original result or resolving uncertain business effects.

Positive frozen A/B/C amounts remain **1,250.75 + 552.70 + 996.55 = 2,800.00 EGP**,
with no purchase, goods receipt, sale, revenue, stock or cash movement from debt
entry/read/retry. These are requirements, not executed results.
