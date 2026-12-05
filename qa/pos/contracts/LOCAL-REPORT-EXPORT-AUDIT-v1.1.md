# Local report-page export audit v1 — public behavior

Original authority: `/root/projects/ukkera/ukkera-pos-agent-handoff-2026-10-21`,
company policies §2 (separate report/export grants, current access checks and
already-delivered files), blueprint §4.9/§6, CFG-05/06, TAX-09 and owner local-only
delivery/independent-testing instructions. Implementer: `/root`.

This is an additive local **audit** protocol, not a publication lease, master
proof of a client filesystem, whole-report aggregation, fiscal export, central
service or permission to publish data. Native file delivery is a separate actual
implementation. No test cases or expected example outcomes are authored here.

## Public procedures and durable identity

Package `com.ukkera.pos.sales.store`. `LocalBranchReportExportCodecV1.command`
creates `sales.branch-report-export/v1` mutations from a durably staged original
OperationId and one `LocalBranchReportExportRequestV1`:

- `Begin(exportId, query, nativeReceiptId, destination)`. Query is the existing
  `LocalBranchReportQueryV1`, delivery EXPORT, one of the five current-document
  sections, after cursor or null, limit1..5. Destination is DESKTOP_LOCAL_FILE or
  ANDROID_LOCAL_DOCUMENT, not a raw path/URI. NativeReceiptId identifies the
  concrete native delivery journal, not a boolean claiming successful storage.
- `Finish(exportId, expectedRevision, nativeReceiptId, outcome, file)`.
  Outcome is CLIENT_ATTESTED_PUBLISHED, CANCELLED_BEFORE_PUBLICATION, or
  PUBLICATION_OUTCOME_UNKNOWN. File is optional except PUBLISHED: an immutable
  `LocalBranchReportExportFileV1(sourceBranchRevision, sourceObservedAt,
  contentDigest, byteCount)` with1..65536 actual CSV bytes. These are explicitly
  **client-reported** source metadata and file digest, not master-certified
  generation, correct destination, fresh authorization, or proof of disclosure.

Actor/tenant are derived from the actual authenticated master boundary, never
request fields. Begin requires current local BRANCH_REPORT/EXPORT. This only
records a request and returns nonfinancial audit metadata. It does NOT grant
PERFORM or return report rows. NEW Finish mutations and the dedicated export-ID
metadata READ require current EXPORT and the same original actor. No delegated
fresh-action-approval or cross-actor export-ID metadata READ is provided. All report
data still comes from the existing fresh EXPORT read, which independently requires
**both** PERFORM and EXPORT in one actual transaction.

**Historical operation recovery is a different route.** An exact already-recorded
operation replay or operation-identity lookup returns only its original immutable
metadata result under the normal authorized recovery rules: a CURRENT enabled
original actor may resolve it after ordinary action grants change; another actor
needs the explicit OPERATION_RESULT_RECOVERY permission and a durable recovery audit.
An explicit recovery denial remains effective. Disabled/stale sessions are not a
recovery route. A mismatched actor/body/identity does not become a new command or
change original attribution. This exception is NOT permission for a new Begin or
Finish, the dedicated export-ID READ, fresh report data, file publication, or
republishing a recovered file. Recovering a previous acknowledgement cannot be used
as a current EXPORT grant or native publication lease.

This distinction preserves BLUEPRINT §5.2–5.3: matching retries return their retained
result without repeating effects; supervisor recovery is expressly permissioned and
audited and never relabels the original actor. Recoverable export results are opaque
audit IDs, report selector/cursor, destination category, logical stage/revision/times
and optional client-attested file digest/source cut/byte count—not report rows,
prices/costs, paths/URIs, credentials, or a usable native filesystem capability.

The master stores a bounded real aggregate, unique export identity, retained
operation result, audit and local outbox through its ordinary durable command
transaction. Exact operation/body retries use the original result; changed body
under the same OperationId conflicts. Reusing an ExportId under another operation
does not begin a second export. Missing/lost/cancelled responses retain the
original operation identity for normal authenticated operation-result lookup.
No successful mutation reply may precede durable commit. No stock/money/cash,
report source row, pricing, permission or file is changed by this audit service.

## States and bounded continuation

Begin creates revision0 / REQUESTED, meaning publication **NOT REPORTED**, not
proof that no file exists. It retains query, destination, native receipt and
original actor/operation. A valid initial Finish advances to revision1 with the
reported outcome. UNKNOWN may later advance once to PUBLISHED at revision2 when
the native implementation has independently recovered the exact completed file.
If UNKNOWN already named file metadata, that metadata cannot change. UNKNOWN
cannot turn into a cancellation merely because a destination is missing.
PUBLISHED and CANCELLED are terminal. Repeat UNKNOWN/no-op updates and stale
expected revisions do not rewrite or expand history. At most three retained
source operation identities belong to one export audit. A new export must be an
explicit new user action with new identities, never automatic failure recovery.

`LocalBranchReportExportCodecV1.read(exportId)` creates the metadata-only query
`sales.branch-report-export.read/v1`. Its result is Recorded(view) or NotFound;
another actor's export is not disclosed through this dedicated READ. The view contains export/owner/query,
native receipt/destination, logical audit revision/stage, original and latest
operation/timestamps, optional client-reported file metadata. No file path,
credentials, monetary report rows, costs or customer/staff private data.
Kernel authorization/storage failures remain normal typed unavailable replies.
This lookup is NEVER a publication authorization or proof that a file is absent.

## Required real application/native sequence

1. Explicitly select the supported LOCAL native destination. Durably retain
   ExportId, native receipt identity and original command identities before
   dispatch. Chooser cancellation performs no export; no cloud provider/upload.
2. Durably Begin and recover its original outcome if the response is uncertain.
3. Obtain a **fresh** existing report EXPORT read using the current interactive
   actor/session/master/connection. Validate the exact selected query and retain
   its OUTER branchRevision/observedAt with the returned page. Encode the bounded
   CSV using those values. This is a newly read current page, not necessarily the
   previously displayed cut; label that fact and retain the actual exported cut.
4. Use the real native durable spool/receipt and same-instance current-owner
   check immediately before disclosure. Cancellation, locking, changed session,
   lost master or uncertain filesystem results cannot become fabricated success.
   No overwrite, automatic open, send, upload or recovered automatic republish.
5. Finish with the genuine native observation. PUBLISHED is explicitly a client
   attestation of verified local completion. If a durable local file exists but
   Finish is lost/denied, show **saved locally; audit acknowledgement pending**
   and retain the original Finish identity/receipt. Never say no file was saved
   or claim that a role revocation recalled already-delivered bytes.

An audit mutation advances the global branch revision. Begin deliberately
precedes the source read: sourceBranchRevision is the source read's cut, not an
audit revision or the displayed page's revision. Later Finish never rewrites
that source cut. Local logical audit revision0..2, global branch revision and
operation epoch/sequence are separate coordinates.

The service cannot atomically fence a remote role change against client file IO.
The genuine fresh read and native current-owner boundary are required; no
long-lived or transferable permission token is invented. Process termination
leaves REQUESTED/UNKNOWN and the actual native journal for inspection, not an
inferred non-publication. Missing native/platform capability stays unavailable.

## Limits and remaining required scope

Canonical command body max4096 bytes; metadata read request max1024 bytes;
stored audit/read/result max16384 bytes; a file page max65536 bytes. No unbounded
file/job history or broad audit-list query. A new source profile is required for
larger reports, period snapshots, accounting exports or different destinations.
Current row-report and separate permission limits are unchanged. Windows/macOS/
Android/iPhone/iPad, scoped whole-report/export workflows and their real native
qualification remain required where applicable, not silently replaced by this
bounded desktop/Android profile. Central aggregation/provider services stay
HELD until owner testing and explicit approval. No hardware/platform run or
application acceptance is claimed by publishing this contract.

## Contract clarification v1.1

v1's phrase “Finish/lookup” failed to distinguish fresh export-ID reads from
authorized historical operation-result recovery. The former restrictions remain;
the latter follow the already-required immutable result-recovery policy described
above. The original v1 contract is preserved. No application source, frozen test
case, fixture, expected result or historical execution is changed by this document.
Independent designs must keep the two public routes distinct; unresolved behavior
questions remain explicit rather than being inferred from an implementation.
