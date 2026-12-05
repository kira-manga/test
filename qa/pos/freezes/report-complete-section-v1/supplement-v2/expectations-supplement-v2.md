# Frozen supplemental expectations — RE32-SUPPLEMENT-v2.0

Authority: explicitly assigned LOCAL-REPORT-COMPLETE-SECTION-v2.md and final public
canonical/empty-format clarifications; inherited PAGE/AUDIT requirements and the
unchanged RE32-DESIGN-v1. No application-derived oracle is used.

S-R01. Null/omitted coverage means PAGE and the coverage field is omitted from
serialized legacy records. Explicit COMPLETE_CURRENT_SECTION_V2 is retained in
the selected root query, original Begin, audit view and native receipt. Unsupported
coverage never falls back to PAGE. Direct complete Begin with a non-null initial
cursor rejects. The explicit complete action leaves the displayed VIEW page/cursor
unchanged and does not reload it. Missing native delivery makes this action unavailable.

S-R02. Data starts only after durable Begin acknowledgement. Every data read is current
PERFORM+EXPORT; all pages use the same source revision/profile/section. IDs are unique,
ascending and each nonterminal next cursor is exactly its page's last document ID.
A terminal page is necessary. No automatic root restart or replacement identity.

S-R03. After terminal data, C1 is a fresh root EXPORT read confirming the same revision
and root-page content. After durable private spooling, C2 again confirms that source
through current Master EXPORT before disclosure. Root content equality includes keys,
document revisions, related/session IDs, status, pending count, metrics and continuation;
it excludes the naturally new outer observedAt and transient transport correlations.
C1/C2 append no data records. Both require current authorization and the native
same-instance current-owner gate remains necessary. These are not an atomic remote lease.

S-R04. The canonical CSV has exactly the public ordered 16-column non-FOOD header, once.
Every header/data/empty field is quoted; embedded quotes are doubled; comma separators,
CRLF after every record, UTF-8 with no BOM. Each source metric produces one record,
retaining source page profile, section, revision, actual page time and after/next cursors.
SAFE_TRANSFERS uses TRANSFER_AMOUNT/EGP; pending transfers are AWAITING_RECEIPT/count1,
acknowledged transfers RECEIVED/count0; related ID is receiving custody, cash session
is sender's, business date absent. Custody is never reported as revenue. A nonempty
document with no exported metric rejects rather than disappearing.

S-R05. The last record is metadata only: complete-current-section/v2, selected section,
common source revision, C1 actual observedAt, then twelve empty fields. It is 114 bytes
for these literal ASCII fixture values and 16 quoted columns. Source file metadata also
uses C1, not C2, displayed/audit time or local current time. Empty output is exactly one
header, one existing page metadata record (first six source/page fields, remaining empty),
then the confirmed V2 marker. Zero business documents does not produce a zero-money row.

S-R06. Whole-container byte count/digest includes header, every data/source metadata
record and final marker. The F12 reference is 4,154 bytes; F0 is 477. Positive boundary
references are 65,535 and 65,536 bytes; 65,537 rejects without publishing a prefix.
No byte/row/marker truncation or replacement identity. These are independent normative
reference bytes; actual legacy equality still needs observed pre-existing goldens.

S-R07. At most128 data pages. C1/C2 are separate: F128 has128+2=130 Master EXPORT reads.
F129 is refused at nonterminal data page128, before page129; no confirmations/publication.
F128/F129 source amounts/revisions/status/metric/related/session values are now explicit
in the final annex. They are not extrapolated from application code.

S-R08. Common I32 remains exact. Separate production case RE32-S207 captures actual
chooser-generated originals in durable records before dispatch/failure, then asserts
exact equality across original-operation recovery. Capture every Begin/Finish body/digest
before its dispatch, retain original actor/root coverage/native receipt, and never reopen
the chooser, reread/regenerate CSV, assign replacement originals or auto-republish.
No observable durable capture/native binding means NOT RUN. This is an additive case,
not a pass claim or weakening of a fixed-I32 v1 vector.

S-R09. A production time-binding variant may use actual authentic page/C1/C2 observations
captured before publication and independently format expected CSV from the public schema.
It keeps money/status/source expectations fixed and is separate from the literal common
time-vector run. Production digest representation remains unbound until public binding.

All v1 cancellation/UNKNOWN/recovery-grant/no-business-effects requirements remain.
Known local save with lost Finish stays saved locally; audit acknowledgement pending.
Historical metadata recovery is never authority to fetch rows or publish/re-publish.

Required proof: common reference/codec assertions do not prove production Room/SQLite,
authenticated same-device/RPC, durable receipt, real native IO or restart. Use a separate
executor and actual boundaries. This supplement adds no native platform qualification.
Current source/time/native bindings and legacy goldens remain open; all runs NOT RUN.
