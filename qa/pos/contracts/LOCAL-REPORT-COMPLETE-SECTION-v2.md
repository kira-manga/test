# Bounded complete-current-section CSV export v2

This additive public contract extends the current document-page export, not the
period-report, fiscal/accounting or company-aggregation requirements. Authority:
original TAX-09, CFG-05/06, company report/export permissions and blueprint
§4.9/§6. Existing [page](LOCAL-BRANCH-REPORT-PAGE-v1.md) and
[audit/recovery](LOCAL-REPORT-EXPORT-AUDIT-v1.1.md) contracts remain in force.

## Selection and compatibility

- PAGE remains the default: the exact selected section/cursor is freshly read.
  Existing canonical commands, audit metadata, native receipts and CSV page
  encodings must retain their original bytes and meaning.
- An explicit **complete current section** action selects the current section
  from its root, regardless of the displayed page cursor. It does not replace or
  reload the displayed VIEW page. It is unavailable without native file delivery.
- Optional coverage `COMPLETE_CURRENT_SECTION_V2` belongs to the selected query,
  immutable original Begin, retained audit view and native receipt. Null coverage
  means PAGE and is omitted from serialized legacy records. Complete coverage
  requires a null initial cursor; unsupported coverage must not become PAGE.
- Complete coverage applies to the existing current-document sections and their
  explicit projection profiles. It adds no source rows, period/date filters,
  aggregation, costs, margins or new permissions.

## Current authority and source completeness

Begin records metadata only. Data is read **after** its durable acknowledgement,
through the real current Master PERFORM+EXPORT boundary on each page. Employee,
session, device, policy and connection authority cannot come from the chooser,
Begin result, cached VIEW data or a previous successful page.

Start with a null cursor. Each next cursor equals the preceding page's last
document ID; IDs are unique and ascending across the chain. Stop only when the
source explicitly returns a terminal/null continuation. Every page retains the
same global branch revision, exact section/projection and its actual observation
time. A changed source revision requires an explicit new user action; never
silently restart, mix cuts or label an incomplete prefix complete.

After the terminal page, a fresh root EXPORT read must confirm the same revision
and root-page content. After durable private spooling, another current Master
EXPORT read must confirm that source before disclosure. PAGE also rechecks its
selected page after spooling. Revocation, ended authority, incompatible source or
cancellation prevents new publication; original identities and uncertain native
facts remain recoverable. A same-instance native current-owner gate is still
required immediately before publication. These distinct checks do **not** provide
atomic fencing of a remote role change against client filesystem IO.

## CSV container and bounds

The file is UTF-8 without a BOM, comma-delimited CSV with CRLF after every record.
Every field, including header and empty fields, is double-quoted; embedded quotes
are doubled. Emit the selected existing page
header once. Data records retain the existing profile, section, source revision,
actual per-page observation time and page cursors; all existing field meanings and
exact minor-unit amounts remain unchanged. Empty sections retain source metadata,
not a fabricated document or zero total. A nonempty document without exported
metrics is unavailable rather than silently omitted.

The existing non-FOOD header, in order, is: `profile`, `section`,
`branch_revision`, `observed_at_utc`, `page_after`, `next_after`, `document_id`,
`document_revision`, `related_document_id`, `cash_session_id`, `status`,
`cash_session_business_date`, `pending_count`, `metric`, `currency`, `minor_units`.
Its data profile is `current-local-documents-page/v1`. Optional absent values
are empty fields; IDs are canonical IDs, revisions/counts/minor units are exact
decimal integers, UTC times use their canonical representation, and each exported
metric produces one record. SAFE_TRANSFERS uses `TRANSFER_AMOUNT` in `EGP`,
`AWAITING_RECEIPT`/`RECEIVED` status, the receiving custody as related document,
the sender cash session, and pending count one/zero according to the actual
absence/presence of its receiving acknowledgement. These are custody values,
not revenue. Business date is absent for this projection. This field declaration
does not establish a byte-golden or native execution result.

An empty section emits exactly one existing page metadata record with its page
profile, section, source revision/time and empty root/terminal cursors in the
first six fields; all remaining document/metric fields are empty. The V2
completion record follows only after confirmation. Header and both metadata
records use the same quoting and CRLF rules.

A terminal, confirmed chain ends with a metadata-only record: `profile` is
`complete-current-section/v2`, `section` is the selected section,
`branch_revision` is the common source revision, `observed_at_utc` is the actual
pre-spool confirming read time, and all remaining header fields are empty. This
marker describes complete bounded current-document coverage, **not** an atomic
snapshot, period total, authorization token or Master-certified filesystem.

At most **128 data pages** may be read; the two confirming reads are separate.
The entire header/data/completion file must fit **65,536 bytes**. Exceeding either
bound refuses publication, never saves a truncated prefix as a success and never
allocates replacement original identities. Larger exports require a separately
qualified profile; they remain required scope, not an implicit central deferral.

## Durable delivery and recovery

Use the existing real native chooser, private spool, non-overwriting publication,
digest/byte-count verification, receipt and original Begin/Finish/recovery IDs.
The recorded file digest and byte count bind the whole container. Source metadata
uses the source revision and pre-spool confirming time; logical audit revisions,
global branch revisions and command epoch/sequence remain separate.

Preserve published, cancelled and unknown outcomes honestly. Lost/denied Finish
after verified delivery remains **saved locally; audit acknowledgement pending**.
Recovery inspects the exact original file/journal and reconciles original audit
operations; it never rereads/regenerates CSV, reopens a chooser, republishes or
changes original coverage. Permission revocation cannot recall delivered bytes.

The UI and history distinguish PAGE from complete current-section coverage and
explain the bounds/non-period semantics in English and Arabic. Missing native
capability remains unavailable. Real platform/RPC/restart checks and independent
automated expectations are required; this contract itself claims no test pass or
Feature completion. Central services remain held.
