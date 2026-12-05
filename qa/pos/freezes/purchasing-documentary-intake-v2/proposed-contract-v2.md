# Purchasing documentary intake — requirements binding v2

This separately versioned design binds the approved [public intake contract
v1](../../contracts/purchasing-documentary-intake.md) for #52 under #21. Its
[cases](cases-v2.md) and [exact synthetic fixtures](fixtures-v2.json) have
application execution status **NOT_RUN**. Design version 2 does not change the
version 1 public types, command/read keys or application profile. The earlier
[v1 proposal](proposed-contract-v1.md), cases and fixtures remain preserved.

## Sources and scope

| Citation | Source sections and observable requirement |
| --- | --- |
| DOC-A | [Public contract](../../contracts/purchasing-documentary-intake.md), Authority and access: trusted branch Master, current dedicated grants, initiating-employee pending ownership and scoped result recovery. |
| DOC-I | Public contract, Public requests and identities: exact public requests, stable document/Begin/step identities, immutable metadata and native Master-owned results/history. |
| DOC-R | Public contract, Results and states: success/refusal codes and precedence, incomplete versus captured, protected exact-byte retrieval and documentary qualification state. |
| DOC-B | Public contract, Explicit bounded profile: byte/slot/page/text bounds, JPEG/PNG/PDF, seven purpose values, exact SHA-256 and exact-reference/date duplicate grouping. |
| DOC-P | Public contract, Preservation and non-effects: immutable corrections, no disposal route, complete retained components and zero stock/money effects. |
| PUR | [Purchasing and receiving](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), §§1–2, 6, 8–9: supplier claims, separate stock/invoice/settlement effects, local authority, immutable links and independently retried evidence. |
| POL | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§1–2, 8: activated authority, independent cost/export access and private recovery. |
| BLUE | [Domain and contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.3, 3, 4.9, 5, 7–8, 10: exact retained bytes/scalars, operation identities, original actors, typed refusal/uncertainty, durable native history and supported recovery readers. |
| ARCH | [Production architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md), §§4.1, 7–8, 11, 18.4–18.7, 19: local admission/session enforcement, account switching, pending identities, native lifecycle and coherent local recovery. |
| SCEN | [Acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): documentary local portions of PUR-02/06/07/09/16, REL-03/04/09/10, CFG-05/06/08, TAX-07, UX-05/06/07. These cases do not close an entire mixed scenario. |
| QUAL | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§3–5, 7, 9–12, 14: actual L2/L3 boundaries, N1–N5/N7, Q-DB-02/03/04/06/09, Q-SEC-04/06/07/08/09, Q-RES-02/04/08/09/13, Q-NAV-04/06/07, Q-UX-01/02/03. |
| OWNER | [Owner verification directive](../../requirements/OWNER-DIRECTIVE.md), test-design separation and failure coverage; [device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md): required unit/non-device integration, separately reported runtime/owner testing and held central work. |

An already usable supplier and genuinely provisioned synthetic local employee,
device and policy state are prerequisites. Supplier creation/publication, invoice
recognition/matching, receipt posting, inspection qualification, money movements,
central behavior and disposal remain outside this documentary workflow.

## Resolved v1 bindings and retained questions

The v1 text/plain corpus and 128/64-byte, two-file/96-byte limits were expressly
synthetic unresolved inputs. V2 uses the approved media and application profile;
it retains the original integrity, preservation, authority and non-effect oracles.
No earlier result is reclassified and no v1 expected result is edited.

| V1 binding | Resolution supported by the public contract | Remaining dependent binding |
| --- | --- | --- |
| B1 | Capture/correction: `PURCHASING_DOCUMENT_CAPTURE / PERFORM`. Supplemental transfer: `PURCHASING_DOCUMENT_ATTACH / PERFORM`. Completed browse/detail/view bytes: `PURCHASING_DOCUMENT_READ / PERFORM`. Export requires that grant plus `PURCHASING_DOCUMENT_READ / EXPORT`. No capture approval route or installed grant. Pending transfer belongs to its Begin employee. | Actual synthetic identity/supplier mappings and existing explicit `OPERATION_RESULT_RECOVERY` scope, permitted projection, denial/unavailability families and any separately authorized supervisor route. No recovery grant is invented. |
| B2 | `LocalPurchasingDocumentCodecV1`, version 1 request/result types, the corrected `LocalPurchasingDocumentIntakeViewV1` detail identity, fixed command/read keys/reasons, SHA-256 exact bytes and `purchasing-document-exact-bytes/v1`, JPEG/PNG/PDF, success/refusal predicates and precedence are bound. Seven public purposes are bound below. | Native source/output adapters, migration compatibility and the complete supported old-producer/result/history-reader inventory. A current v1 corpus proves none of those. |
| B3 | Finite `purchasing-document-capture/v1` application ceiling: primary 524,288 bytes; child 262,144; four completed children; 1,048,576 child bytes; 8,192-byte slots; 32,768-byte mutation/output; five originals/page; text 192/192/256. | An activated receiving/evidence/retention policy remains separate. The application ceiling does not supply a missing company rule. |
| B4 | All seven purposes retain unqualified documentary selectors; capture/attachment never approves a later action. Missing later evidence cannot erase a captured original. | Action-specific evidence rules, qualification/approval authority, authenticity and current policy/history prerequisites for each later consumer remain unresolved. |
| B5 | No overwrite/delete/purge route or guessed retention deadline. Earlier originals and unresolved history remain intact. | Retention duration, legal holds, accessible archives and any separately authorized redaction/disposal procedure remain unresolved. |
| B6 | Current v1 metadata/pending/chunk reads are bound. `purchasing-document-exact-reference/v1` groups completed primaries by trusted scope, supplier, exact original reference and supplied date including absence. No trimming/folding/normalization. Ascending candidate IDs exclude self, return at most five and disclose more. | Complete retained native-history/read and old-schema compatibility bindings; later invoice uniqueness/reconciliation and cross-branch central conflict behavior. Metadata summaries cannot substitute for those components. |
| B7 | All five platforms and master/client roles remain required. Captured bytes must survive source changes and authorized reopen; account switching must protect pending bytes and native output. | Actual minimum OS/architecture, native chooser/camera combinations, source permission behavior, protected storage/cache/output, consistency/backup coverage and recorded runtime prerequisites. Each emulator/simulator/physical variant stays separately NOT_RUN until executed. |

## Bound inputs, identities and outputs

All public types reside in `com.ukkera.pos.catalog.store` and remain version 1.
The codec produces ordinary `MutationRequest`/`ReadRequest` objects. Clients do
not supply trusted scope, actor, semantic digest, journal/audit, authority origin
or a fabricated native result.

| Public request | Required observable binding |
| --- | --- |
| `LocalBeginPurchasingDocumentV1` / `purchasing.document.begin/v1` / `document.begin` | Stable `documentId`; already usable supplier and exact current supplier revision; original reference, optional date, purpose/media/name; exact file length/hash and ordered slot hashes. Optional completed same-supplier parent, or completed same-supplier primary correction source plus reason; those links are mutually exclusive. |
| `LocalWritePurchasingDocumentChunkV1` / `purchasing.document.chunk/v1` / `document.chunk` | Stable document and original Begin operation; index and exact lowercase hex. The original Begin employee owns the transfer. A new operation targeting an accepted slot is refused even for identical bytes. |
| `LocalCompletePurchasingDocumentV1` / `purchasing.document.complete/v1` / `document.complete` | Stable document and original Begin operation. Parent attachment revision is required only for a supplemental file. Every exact slot, full length/hash, signature and current source/revision must be valid before the complete representation is exposed. |
| `LocalPurchasingDocumentQueryV1` / `purchasing.document.read/v1` | Detail `documentId`, or five-row primary page with optional `after`, or initiating-employee `pendingDocumentId`. Pending selection is mutually exclusive with detail/page fields. |
| `LocalPurchasingDocumentChunkQueryV1` / `purchasing.document.bytes/v1` | Completed primary/child identity, zero-based index and `forExport`. `false` needs current read/perform; `true` additionally needs current read/export. |

Each request step has a distinct durably retained operation ID and exact body
before send. Identical operation/body recovers the original stored result; a new
transport ID does not create a new operation. Changing any body under an existing
operation ID conflicts. A rejected body is preserved; correction uses a new step
operation after its original outcome is resolved. The document and accepted slots
remain immutable. A false Begin full-file hash needs a new document/Begin identity.

The initiating employee and first Begin remain the capture origin. Completion
retains its distinct completing operation, original supplier snapshot/text/date/
purpose, trusted scope and original Master commit time. Later supplier/account/
policy edits or recovery do not rewrite them. Every stored step result and its
actual durable Master-owned history must agree; a client assertion is insufficient.

## States, content and finite capacity

Begin returns `purchasing.document.begun` and accepted slots return
`purchasing.document.chunk_stored`; the file stays `INCOMPLETE`. Such a file has
no completed original or usable evidence reference. Primary completion returns
`purchasing.document.captured`; child completion returns
`purchasing.document.attachment_captured`; the complete representation is
`CAPTURED_AT_BRANCH`, with `UNQUALIFIED_SELECTORS` or equivalent explicit
documentary-only qualification. It never has a received, invoice-recognized,
paid or evidence-accepted result.

Public purposes are `SUPPLIER_DELIVERY`, `OWNERSHIP_ATTESTATION`, `INSPECTION`,
`PURCHASE_AGREEMENT`, `SUPPLIER_INVOICE`, `SUPPLIER_DISPATCH` and `CLAIM_SUPPORT`.
None implies an inspection, agreement, ownership or authenticity finding.

SHA-256 covers exact original bytes and exact binary slots, represented by
lowercase 64-character hashes. No transcoding, text normalization, URI, thumbnail
or rendering substitutes for an original. The receiver validates each slot and
the reconstructed full length/hash before describing output as an original.
Signature acceptance establishes declared media only, not renderer support.

The three-slot fixture is exactly 16,407 bytes: 8,192 + 8,192 + 23. Primary and
supplemental maxima require 64 and 32 complete slots respectively. A one-byte
length lies inside the byte range but cannot be claimed as an accepted JPEG/PNG/PDF
without a recognized signature; the one-byte negative fixture must fail completion.

Only completed children consume capacity. Three maximal children consume
786,432 bytes; a fourth consumes exactly 1,048,576. With four-file and per-file
ceilings enforced, a separately reachable aggregate-only overflow is impossible:
4 × 262,144 = 1,048,576. The cases check both maximum count and total bytes rather
than inventing a larger allowed file or weakening a bound. Concurrent completion
uses the actual parent attachment revision, retains one winning child, and leaves
the loser incomplete with no parent/child overwrite.

Metadata paging stays at five primary originals; children do not become primaries.
Each mutation input and protected output remains at most 32,768 encoded bytes.
An 8,192-byte binary slot has exactly 16,384 lowercase hex characters. Larger
payloads and malformed enum/hash/hex/text/field combinations fail closed through
the existing unavailable/uncertain contract family, never through fabricated
capture success. The exact existing family bindings remain recorded as gaps.

## Preservation, recovery and zero business effects

A correction adds a new immutable primary and reason, linked to a completed
same-supplier original in the trusted scope. Earlier bytes, references, actors,
history and existing links remain unchanged. Incomplete/failed/cancelled children
cannot undo a completed parent. Missing or corrupt stored bytes, producers,
results or history after restart/restore are explicit integrity/history gaps;
summary metadata never fills them in. Supported recovery preserves every original
step identity and actor, and never replays capture as new stock or money.

Every case checks the fixture's complete unchanged business vector from fresh
authoritative reads, including ledger entry counts. Documentary/audit/recovery
records are the only intended additions. Sellable/quarantined/rejected/physical
custody, inventory value, reservations, PO remaining/consumed/pending quantities,
goods receipts, recognized invoices/payables, invoice allocations, settlements,
advances, credits, drawer/safe funds and selling prices have exactly zero delta.
An offsetting pair of forbidden ledger postings fails even if balances cancel.

Required unit and non-device production integration expectations are frozen in
[cases-v2.md](cases-v2.md). Native UI/source/storage/cache/lifecycle variants and
emulator/simulator/physical/owner outcomes have separate records. Pending runtime
execution does not establish implementation completeness; missing platform code,
known defects or failed required non-device checks remain implementation gaps.
Central implementation and verification remain held. All outcomes in this design
remain **NOT_RUN**.
