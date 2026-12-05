# Frozen behavioral expectations v1

Version: RE32-DESIGN-v1. Status: FROZEN / NOT RUN.

## Required public behavior

| ID | Frozen requirement | Authority |
| --- | --- | --- |
| RE32-R01 | Omitted mode remains PAGE; existing PAGE query/read/CSV/audit forms remain wire and byte compatible. One PAGE has 0..5 actual source rows. | ASSIGNMENT-32; PAGE API/CSV |
| RE32-R02 | COMPLETE_CURRENT_SECTION_V2 exports only the selected one of CASH_SESSIONS, COLLECTIONS, PAID_SALES, ACCEPTED_RETURNS, SAFE_TRANSFERS. Start after=null regardless of a displayed next-page cursor. It is a current-document section, with no invented date filter, period sum, fiscal statement or company-wide completeness claim. | ASSIGNMENT-32; PAGE UI obligations |
| RE32-R03 | Every data and confirming Master read is a fresh EXPORT read requiring current BRANCH_REPORT/PERFORM AND BRANCH_REPORT/EXPORT, current enabled interactive actor/session, admitted branch and active master/connection. Previous VIEW, Begin, audit result, cached page or cursor is insufficient. | ASSIGNMENT-32; PAGE API; POLICY §1–2; AUDIT |
| RE32-R04 | All source pages belong to one current authoritative OUTER branchRevision. Never mix cuts, actors, sections, sessions or master/connection lifetimes. A revision/authority/freshness change rejects completeness. | ASSIGNMENT-32; PAGE UI obligations; BLUEPRINT §6 |
| RE32-R05 | At most 128 data pages. Confirmation reads are separate. Maximum final bytes is 65,536, including required metadata and complete marker. Overflow rejects; it never publishes a prefix, truncates rows or declares incomplete data complete. | ASSIGNMENT-32; PAGE-BUDGET; AUDIT limits; Q-SEC-07 |
| RE32-R06 | A terminal nextAfter=null and a successful current confirming read at the same source cut are both necessary before declaring complete. A partial spool or last nonterminal page cannot produce a complete marker or publication. | ASSIGNMENT-32 |
| RE32-R07 | Immediately before native disclosure, recheck the same-instance current owner/capability, authorization and authoritative freshness. Locking, logout, account/session/master change, stale cut or unavailable current check prevents publication. No old acknowledgement is a publication lease. | ASSIGNMENT-32; AUDIT native sequence; PAGE UI obligations |
| RE32-R08 | Stage and retain original ExportId, nativeReceiptId, original actor, each original OperationId and canonical body/digest before dispatch. Cancellation/lost response/uncertainty/restart preserves them. Automatic recovery does not regenerate rows, assign replacement identities or republish a file. | ASSIGNMENT-32; AUDIT identity/native sequence; BLUEPRINT §5 |
| RE32-R09 | Begin is durable REQUESTED at logical audit revision0, not proof that no file exists. Initial Finish is revision1 with the genuine native outcome. UNKNOWN may become PUBLISHED at revision2 only on independent recovery of the exact already completed file; named file metadata cannot change. PUBLISHED/CANCELLED are terminal; UNKNOWN cannot become cancellation from missing destination alone. At most three retained source command identities belong to an export. | AUDIT states |
| RE32-R10 | Exact historical operation replay/lookup is metadata-only and preserves original actor/outcome. Current enabled original actor can use authorized result recovery after EXPORT changes; a different actor needs explicit OPERATION_RESULT_RECOVERY and its own recovery audit. Fresh Begin/Finish, export-ID READ, report data or publication still need their current grants; recovery is not an export grant. | AUDIT v1.1; BLUEPRINT §5.2–5.3 |
| RE32-R11 | Chooser cancellation before dispatch performs no export. Proven cancellation before native disclosure may be recorded CANCELLED_BEFORE_PUBLICATION under current Finish permission. A possibly disclosed file stays uncertain or saved locally/audit pending, never fabricated cancellation or absence. | AUDIT native sequence/states; ASSIGNMENT-32 |
| RE32-R12 | Export audit and reads change no source report rows, money, cash, stock, pricing or permission. Intentional test setup/revocation is distinguished from export effects. Exact retries do not repeat audit mutations/results/outboxes. | AUDIT durable identity; SCENARIOS TAX-09; BLUEPRINT §5 |
| RE32-R13 | Publication is only to an explicitly selected supported local native destination; no overwrite, automatic open, upload, sending or cloud provider. Missing native binding stays unavailable. Already delivered bytes are not recalled by later permission changes. | PAGE UI obligations; AUDIT native sequence; POLICY §2 |
| RE32-R14 | Common-only assertions, mocks, compilation and unrun/platform-deferred checks are not production-path or owner acceptance. All execution records start NOT RUN; central-only work is held. | DESIGN; OWNER; QUALITY §3 |

No literal V2 metadata field names or new error enum names are invented. Where
the public contract gives a code, it can be asserted (e.g. SESSION_EXPIRED,
PERMISSION_DENIED, CURSOR_EXPIRED, OPERATION_PAYLOAD_MISMATCH). Otherwise assert
the frozen observable rejection/freshness category and no publication; bind a
literal message/code only from a later authorized behavior specification.

## Common assertions, applied to every applicable case

CA-01. Read expectations concern the actual selected query: correct section,
delivery=EXPORT, limit1..5, root after=null for V2, then ascending source document
keyset cursors. A VIEW response or mismatched section/delivery is not accepted.
Record each response's authentic outer branchRevision and observedAt, actor,
master instance and connection lifetime.

CA-02. The complete exported source-key multiset is exactly the fixture's selected
keys, each once. Exact transfer amounts and acknowledgement-pending counts are
unchanged. No other section, branch, tenant, staff name, private reason,
payer/reference/contact, cost/margin, raw source object or credential appears.
No sum of all section rows is presented as day/period/company revenue.

CA-03. Prior to successful terminal+confirmation, complete marker count=0.
Prior to all current native disclosure checks, destination publication count=0.
Rejection at either barrier leaves destination publication count=0. A private
marker generated after valid terminal+confirmation does not grant publication.
A successful first known publication has count=1 with exactly the final bytes.
Private spool existence is not a published file and may survive safely for
protected recovery.

CA-04. Begin precedes fresh source reads. The source cut R_B is the branch revision
AFTER Begin, not the earlier displayed cut or the export aggregate's logical
revision. All pages/confirmation use R_B. Later Finish's global/audit revisions
never rewrite sourceBranchRevision. Legacy observedAt is exactly its source
read's value. V2 sourceObservedAt binding is unresolved if several authentic
source times differ; never substitute local current time or an audit timestamp.

CA-05. For retries/restarts, compare the original identity tuple and canonical
body/digest byte-for-byte with its pre-failure durable record. A replay returns
the original immutable metadata and causes zero additional export effects.
A changed body under the original OperationId conflicts. A reused ExportId
under a different Begin operation does not create a second export.

CA-06. The baseline selected safe-transfer source amounts are 100..1200 minor EGP,
pending count1 each; the sending/receiving source total is 7,800 minor EGP.
This sum is a ledger invariant only, not an exported report/period total. Export
does not change it or any financial/stock/source row. Audit writes/revisions and
deliberate test grant/source mutations are the only permitted differences.

CA-07. No claim of exactly-once physical IO comes from the command result. For
controlled unknown-before-save and unknown-after-save schedules, the independent
native observation is respectively 0 or 1 published file. Recovery preserves
that known fixture truth; a missing/unknown destination alone proves neither
cancellation nor absence.

## Production verification layers

| Layer | Valid evidence | Limit |
| --- | --- | --- |
| L0/L1 common | Deterministic public query/page fixtures, independent expected keys/minor units, cursor/budget schedules, publication spy and exact byte arithmetic. | Does not prove real DAO/auth/RPC/spool/restart/native IO. |
| L2 production persistence/runtime | Actual Room/SQLite production schema/driver and authenticated command/read service; complete durable source/claim/companion fixtures; inspect result, audit, journal/outbox and protected native pending records from a fresh process/connection. | No stand-in repository for the boundary tested. Synthetic setup may seed coherent production fixtures but may not replace report readers. |
| L3 local communication | Actual protected same-device adapter and real admitted/authenticated P2pKit Master RPC; direct denied/expired/malformed request paths. | No fake central service, unsecured identity, loopback substitute or assumed transport from common tests. |
| L4 installed application/native | Genuine selected-mode UI, explicit local chooser, real durable native spool/receipt and observed destination bytes. | In-memory bytes or an audit PUBLISHED attestation alone is insufficient. |
| L5/L6 recovery/platform | Saved barrier/fault schedules, actual process kill/relaunch, fresh storage connection and real native provider/file-system observation on named OS/hardware. | Simulator/JVM evidence does not qualify physical iPhone/iPad, or another native destination. |

Run local baseline N1/N2 (healthy LAN, WAN unavailable, no central prerequisite),
with N3 partition, N4 lost/duplicate RPC, N5 kill/storage/OS lifecycle and local
N7 permission activation as each case specifies. Central updates in these cases
are already-provisioned synthetic local activation or explicitly pending fixture
intent; do not implement or run central services.

Qualify supported Windows/macOS DESKTOP_LOCAL_FILE and Android
ANDROID_LOCAL_DOCUMENT separately. Original required iPhone/iPad native workflows
remain unverified until their actual public binding exists and is run. Test
one-device mode through the protected same-device adapter, and client mode
through actual local RPC. Record native hardware/platform and master/client roles.

## Open behavior/binding decisions

1. Literal legacy wire/CSV goldens: independently frozen black-box legacy reference
   required; no format supplied in permitted inputs.
2. Literal V2 CSV/version/completeness metadata, exact valid final-byte fixtures
   and sourceObservedAt selection: not supplied. Invariant completeness/cut
   oracles remain frozen; schema binding must be independently specified.
3. Literal SAFE_TRANSFERS status and metric header names: semantic state/value
   fixed; public literal binding needed without candidate-derived expectations.
4. Native adapters/provider choices and real restart inspection on each OS,
   especially iPhone/iPad: unbound/unverified.
5. Exact rejected-state/error surface for invalid/repeating cursor, page overflow
   and failed final freshness: rejection/no file is fixed; do not invent tokens.
