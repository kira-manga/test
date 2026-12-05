# Purchasing documentary intake v1

This contract binds the local capture, retrieval, supplemental evidence and linked
correction workflow in #52 under #21. It does not grant receiving, inspection,
invoice, settlement or retention disposal authority. All application verification
remains unreported by this contract.

## Authority and access

The active branch Master derives the company, branch and employee from current
trusted admission and session state. It checks current grants at the serialized
command commit or protected read boundary. The following dedicated actions are
appended to the existing permission vocabulary:

| Operation | Required permission |
| --- | --- |
| Begin, transfer and complete a primary original or linked correction | `PURCHASING_DOCUMENT_CAPTURE / PERFORM` |
| Begin, transfer and complete a supplemental file | `PURCHASING_DOCUMENT_ATTACH / PERFORM` |
| Browse captured originals, view their details and view original bytes | `PURCHASING_DOCUMENT_READ / PERFORM` |
| Download/export original bytes | Both `PURCHASING_DOCUMENT_READ / PERFORM` and `PURCHASING_DOCUMENT_READ / EXPORT` |
| Resolve an existing command's outcome | Existing `OPERATION_RESULT_RECOVERY` rules, with its explicit scope and original actor |

Existing purchasing approval, quantity, cost, report, device, service or central
permissions do not imply these grants. No grant is installed by capture. There is
no separate approval route for this documentary-only profile. A completed original
can be read by employees with explicitly sufficient current branch/document access;
an incomplete capture and its transfer progress belong to the initiating employee.
Another employee cannot continue or adopt that pending identity, even with capture
or attachment grants. A result-recovery grant does not authorize a new transfer.

## Public requests and identities

All public types are version 1 in `com.ukkera.pos.catalog.store`.
`LocalPurchasingDocumentCodecV1` produces ordinary `MutationRequest` and
`ReadRequest` objects. Scope, actor and semantic digests are never client fields.
The client durably retains every step's operation ID and exact body before sending
it. Repeating the same operation/body recovers its original result. Changing a
body under an existing operation ID conflicts; a transport ID is not an operation ID.

| Request | Fields and behavior |
| --- | --- |
| `LocalBeginPurchasingDocumentV1` | `documentId`, `supplierId`, `expectedSupplierRevision`, exact `supplierReferenceOriginal`, optional `documentDate`, `purpose`, `media`, `originalFileName`, `byteLength`, `exactBytesDigest`, ordered `chunkDigests`; optional `parentOriginalId`, or optional `correctionOf` with `correctionReason`. A primary original needs an already usable supplier in the trusted branch/company. A supplemental file resolves its actual completed parent and supplier. A correction resolves its actual completed same-scope, same-supplier primary original. Parent and correction links are mutually exclusive. |
| `LocalWritePurchasingDocumentChunkV1` | `documentId`, `beginOperationId`, zero-based `chunkIndex`, `chunkHex`. Only the Begin employee can write the exact declared slot. The lowercase hexadecimal body must have the slot's full expected length and SHA-256. |
| `LocalCompletePurchasingDocumentV1` | `documentId`, `beginOperationId`, optional `expectedParentAttachmentsRevision`. This revision is required for a supplemental file and absent for a primary original. Completion verifies every exact slot, the complete byte length, full-file SHA-256 and declared media signature before exposing a completed original. |
| `LocalPurchasingDocumentQueryV1` | Optional `documentId` for detail, otherwise a five-row primary-original page with optional `after`. `pendingDocumentId` selects only the current initiating employee's transfer status; it is mutually exclusive with detail/paging fields. |
| `LocalPurchasingDocumentChunkQueryV1` | `documentId`, zero-based `chunkIndex`, `forExport`. It retrieves a completed primary or supplemental file. Export additionally requires the explicit export grant. |

The installed command keys are `purchasing.document.begin/v1`,
`purchasing.document.chunk/v1`, `purchasing.document.complete/v1`. Read keys are
`purchasing.document.read/v1` and `purchasing.document.bytes/v1`.
Their mutation reasons are respectively `document.begin`, `document.chunk` and
`document.complete`; reasons are fixed server contract values.

`documentId` is the stable capture/file identity. The first Begin operation is the
capture origin and remains attached to every chunk and completed representation.
Each transfer step and completion has its own durable operation identity. Chunk
storage slots are deterministic for the capture and index. A complete original
retains the initiating employee, Begin operation, completing operation, exact
supplier snapshot/reference/date/purpose, trusted scope and original commit time.
Its native result, journal/audit and authority origin are retained by the actual
Master command/history owner, not manufactured by the client.

## Results and states

`LocalPurchasingDocumentResultV1` returns a stable `code`, `documentId`,
`beginOperationId` when known, `state`, and the actual storage revision when
applicable. Completed primary results can include bounded local duplicate candidate
IDs and a flag for additional candidates. Completion returns the original full
file length/hash and the actual parent attachment revision when applicable.

`LocalPurchasingDocumentReadResultV1` returns a page or
`LocalPurchasingDocumentIntakeViewV1` detail, and optional
`LocalPurchasingDocumentPendingV1` for authorized pending progress.
`LocalPurchasingDocumentChunkReadResultV1` returns the stable document identity,
original full length/hash/media, exact slot length/hash and lowercase `chunkHex`.
The receiver validates each slot and full reconstructed length/hash before calling
its local output an original download. No preview or source URI replaces these bytes.

| State | Meaning |
| --- | --- |
| `INCOMPLETE` | Begin and possibly some verified slots are durable at the branch. No completed original/evidence reference exists. The initiating employee can inspect and resume its missing slots. |
| `CAPTURED_AT_BRANCH` | The complete exact bytes and immutable metadata/result/history have committed. This is availability and integrity only. |

All captured representations explicitly retain `UNQUALIFIED_SELECTORS` or an
equivalent documentary-only unqualified state. There is no `RECEIVED`, `PAID`,
`INVOICE_RECOGNIZED` or `EVIDENCE_ACCEPTED` result. Later-copy/network state is
separate from branch capture; no WAN or standby is required for this local workflow.

The closed inventory of known domain refusal codes is:
`purchasing.document.identity_already_used`,
`purchasing.document.supplier_required`,
`purchasing.document.original_required`,
`purchasing.document.begin_operation_mismatch`,
`purchasing.document.original_actor_required`,
`purchasing.document.chunk_out_of_range`,
`purchasing.document.chunk_length_mismatch`,
`purchasing.document.chunk_integrity_mismatch`,
`purchasing.document.chunk_already_used`,
`purchasing.document.incomplete_original`,
`purchasing.document.integrity_mismatch`,
`purchasing.document.media_mismatch`,
`purchasing.document.stale_revision`,
`purchasing.document.attachment_capacity`, and
`purchasing.document.correction_source_required`.
The success codes are `purchasing.document.begun`,
`purchasing.document.chunk_stored`, `purchasing.document.captured` and
`purchasing.document.attachment_captured` for Begin, slot transfer, primary
completion and supplemental completion respectively.

For a well-formed request with usable history, the first refusal is selected in
this order (all codes below have the `purchasing.document.` prefix):

- Begin: `identity_already_used`; `supplier_required` for a missing/inactive
  supplier; `stale_revision` for a changed supplier selection; `original_required`
  for a missing or wrong-supplier completed parent; `correction_source_required`
  for a missing or wrong-supplier completed primary correction source.
- Chunk: `original_required`; `begin_operation_mismatch`; `original_actor_required`;
  `chunk_out_of_range`; `chunk_already_used`; `chunk_length_mismatch`;
  `chunk_integrity_mismatch`. Once a slot is accepted, any **new** operation
  targeting that slot is refused without replacing it, even with identical bytes.
  Its original operation/body still recovers the original result.
- Complete: `original_required`; `begin_operation_mismatch`;
  `original_actor_required`; `stale_revision` for an already completed file,
  inappropriate primary/supplemental revision-field shape, or changed Begin
  supplier source; `incomplete_original`; `integrity_mismatch`; `media_mismatch`;
  `stale_revision` for a changed parent attachment head; `attachment_capacity`.

Malformed requests and missing/corrupt/unsupported durable producer/history
components use the existing unavailable/uncertain families. They are never a
fabricated complete record or a convenient known original refusal.

## Explicit bounded profile

The finite application profile is `purchasing-document-capture/v1`. It is a local
implementation ceiling, not an activated company receiving/retention rule.

| Bound | Value |
| --- | --- |
| Declared media | Existing `PurchasingEvidenceMediaV1`: JPEG, PNG, PDF |
| Purpose | Existing `PurchasingEvidencePurposeV1` values; purpose does not grant its later action |
| Primary original bytes | 1 through 524,288 (512 KiB), inclusive |
| Each supplemental file | 1 through 262,144 (256 KiB), inclusive |
| Committed supplemental files per primary original | At most 4 |
| Committed supplemental bytes per primary original | At most 1,048,576 (1 MiB) |
| Binary transfer slot | 8,192 bytes; final slot has its exact remaining length |
| Slots per primary / supplemental file | At most 64 / 32 |
| Mutation input / protected output | At most 32,768 bytes each |
| Metadata page | 5 originals; no silent unbounded directory load |
| Supplier reference / filename / correction reason | At most 192 / 192 / 256 characters; exact supplied text is retained, controls are rejected |
| Hash | SHA-256 over exact original bytes, lowercase 64-character digest |
| Hash format | `purchasing-document-exact-bytes/v1` |

The Begin slot digests bind transfer integrity before a slot is stored. Corrupted
or short slot submissions create no complete slot. An authorized valid retry can
use the same document and slot identity; a changed rejected command body requires
a new operation ID after resolving the earlier outcome. Begin metadata and accepted
slots are immutable. A false declared full hash cannot be repaired by rewriting
Begin: it remains incomplete and a corrected capture has a new identity.

Declared media must match a recognized file signature; signature/hash checks do
not authenticate the supplier, approve its claims or promise that a renderer can
interpret every file. Original bytes are never transcoded or normalized. Supplier
reference lookup uses a separate versioned exact-reference/date grouping;
duplicate candidates are local warnings, not invoice uniqueness. Distinct capture
identities retain both originals, even with identical bytes/references.

The declared purpose vocabulary is `SUPPLIER_DELIVERY`, `OWNERSHIP_ATTESTATION`,
`INSPECTION`, `PURCHASE_AGREEMENT`, `SUPPLIER_INVOICE`, `SUPPLIER_DISPATCH` and
`CLAIM_SUPPORT`. These are documentary selectors only, never approval or authenticity.
Local duplicate candidates group completed primary originals by the exact trusted
scope, supplier, supplied reference text and supplied date (including absence),
under `purchasing-document-exact-reference/v1`. No trimming, case folding or text
normalization merges references. Candidate IDs exclude the selected original and
are returned in ascending document-ID order, at most five, with the additional-
candidate flag when more exist. No candidate is silently discarded or merged.

Supplemental capacity is serialized against an actual parent attachment revision.
Only completed children consume that capacity. A winning retry adds no second
child; a losing concurrent completion leaves the parent and existing children
unchanged. This four-file capture ceiling does not expand a signed receiving
policy's own maximum evidence count or manifest matching rules.

## Preservation and non-effects

There is no overwrite/delete/purge API and no guessed retention deadline.
Unresolved retention and later evidence qualification remain unresolved. A linked
correction adds a new immutable primary original and reason while earlier bytes,
references, actors and historical links stay intact. Supplemental failure or
cancellation does not undo a captured parent. Missing or corrupt components after
restart/restore are explicit integrity/history gaps; summaries never replace them.

Capture, chunk transfer, completion, attachment, correction, denial, retry and
recovery change only documentary, audit and recovery records. They change no
stock, custody, reservations, purchase-order quantity, physical receipt, recognized
invoice/payable, allocation, credit, advance, settlement, drawer/safe balance,
valuation or selling price. Platform input and output must use actual native
sources/storage; a path, URI, mock service or successful compilation proves none
of these capture/reopen/recovery behaviors.
