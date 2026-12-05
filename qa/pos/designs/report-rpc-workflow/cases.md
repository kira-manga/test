# Frozen cases — REPORT-RPC-WORKFLOW-v1

Every group and variant is **NOT RUN**. Reset its synthetic fixture and compare
pre/post source ledgers, audit/results and original journal records independently.
RRP-001..005 are portable support; RRP-006..020 are whole-workflow cases.
Requirement abbreviations and execution boundaries are defined in README.md.

Common expectations: zero export-caused money/cash/stock/source/policy changes;
no unauthorized row/metadata disclosure; no replacement originals, implicit
mutation replay, prefix publication or fabricated absence/cancellation. Deliberate
fixture/source/revocation changes are distinguished from export effects.
`R_B` denotes the authentic post-Begin source cut in production; logical audit
revision, source branch revision and operation epoch/sequence are distinct.
Cursors are bounded ascending document-ID keysets, not continuing permission
or assumed signed/minted tokens.

## RRP-001 — Fixed REPORTS selection and additive route limits

Layer: portable support. Fixtures: F-ROUTES. References: SCOPE, BP §6, Q-SEC-01/09.

Actions: construct trusted REPORTS selection, then present supported report keys,
supplier/warehouse keys, physical/configuration/other-business keys and untrusted
profile/routing hints. Compare independent legacy supplier/warehouse defaults.
Expected: only the three additive report route names and their fixed report
operations are selected. Valid FOOD projection stays within report reading.
Untrusted fields never replace trusted selection. Other request families refuse
with no business dispatch. Legacy defaults remain unchanged. Controlled selection
evidence alone does not prove actual SDK registration or admission.

## RRP-002 — Existing report types, omission and bounded inputs

Layer: portable support. Fixtures: F-API, F-EMPTY. References: API, PAGE, Q-SEC-07.

Actions: encode/decode allowed sections, root/next cursors, VIEW/EXPORT and null/
FOOD_REFUND_PAYOUT_V2 profile. Exercise limit 0/1/5/6, malformed IDs, unknown enum/
profile, and non-refund section with that profile. Check declared query, command,
metadata-query and metadata-result byte bounds. Decode empty pages.
Expected: limit1..5 only; profile extension only for FOOD_REFUND_OBLIGATIONS.
Empty page echoes section/delivery/cursor/profile and has no invented row/date.
Null profile/coverage retains legacy omission. Existing read/command keys and
versions remain exact. Invalid/oversized input refuses safely; no fallback
projection or newly accepting version. Enclosing v1 RPC bounds need an independent
binding; payload-bound checks alone do not qualify real ingress.

## RRP-003 — Exact original request/result identity and ACK selection

Layer: portable support. Fixtures: F-ORIGINAL, F-AUTH. References: SCOPE, BP §5/§10, AUDIT.

Actions: retain distinct Begin and Finish originals; classify unknown, cancelled,
absent and exact/mismatched Lookup replies. Attempt changed operation/body,
another owner/device, and ACK of a wrong operation/version/result.
Expected: original operation, command version and canonical body remain exact.
Unknown/absence schedules choose recovery and retain originals, never Execute
again. No invented export ID/body is added to an absent Lookup. Only the exact
retained authorized result may be acknowledged; mismatches cannot complete or
delete the original. Codec/decision checks prove neither native retention nor ACK
persistence.

## RRP-004 — Portable PAGE/complete traversal and container boundaries

Layer: portable support. Fixtures: F-SAFE-7, F-EMPTY, F-BOUNDS.
References: COMPLETE, FREEZE RE32-001..008, TAX-09, Q-SEC-07.

Actions: select displayed after=row005. PAGE returns row006/007; complete starts
root and walks 5+2 rows. Confirm root content/cut after terminal, then confirm it
again after spooling. Inject repeated/backward cursors, duplicate IDs, wrong
section/delivery/profile, changed cuts and unavailable confirmation. Replay the
preserved 128/129-data-page and exact 65,535/65,536/65,537-byte vectors.
Expected: PAGE keeps its cursor and legacy form. Complete contains row001..007
once, reaches terminal, performs both fresh confirmations and retains their
declared source-time semantics. Bad chains have no complete-prefix publication.
At most128 data pages; page129 is never requested. Entire file including metadata/
marker must fit65,536 UTF-8 bytes. Empty complete export is metadata-only.
Controlled responses/byte arithmetic do not prove authoritative traversal or IO.

## RRP-005 — Portable audit transitions and native uncertainty

Layer: portable support. Fixtures: F-AUDIT, F-NATIVE.
References: API, AUDIT, COMPLETE, REL-10.

Actions: drive Begin; initial published/cancelled/unknown Finish; exact-file
UNKNOWN-to-published recovery; stale revision/receipt/file mismatches; cancellation
of an unknown receipt with actual file count0 and1.
Expected: Begin REQUESTED/revision0; initial Finish revision1. Independently
verified exact-file UNKNOWN-to-published may reach revision2 once. At most three
source operation identities. Published/cancelled are terminal; UNKNOWN cannot
become cancellation because a destination is missing. Named file metadata stays
immutable. CLIENT_ATTESTED_PUBLISHED requires metadata, but proves no durable IO.
A controlled receipt is not a native authority owner.

## RRP-006 — Real admitted RPC registration, isolation and compatibility

Layer: genuine Master/SDK RPC. Fixtures: F-ROUTES, F-AUTH.
References: SCOPE, WF, TAX-07, Q-SEC-01/02/09. Variants: healthy LAN/WAN unavailable.

Actions: open actual authenticated REPORTS Client/Host selection; call each report
route with its allowed key. Directly request supplier/warehouse, configuration,
physical and unrelated business operations on those report routes; alter profile
and routing hints. Run separate existing supplier/warehouse route controls.
Expected: authenticated report operations reach only their registered report
services. Cross-profile requests refuse before unrelated business work or result
disclosure. Device-only/unauthenticated/wrong-branch peers gain no report access.
The existing supplier/warehouse defaults, wire meanings and protected operation
behavior remain compatible. No central signaling/service is needed for the
provisioned offline-LAN baseline. Controls do not qualify whole supplier/warehouse
business workflows.

## RRP-007 — Fresh Master authority, field scope and private-source filtering

Layer: genuine Master/production read/RPC. Fixtures: F-AUTH, F-SAFE-7, F-PRIVACY.
References: WF, BP §3/§6, POLICY §1/§2, CFG-05/06, TAX-07/09, Q-SEC-01/06/08/09.

Actions: read through normal UI and direct report RPC. Repeat with admitted-device
only, disabled employee, expired/revoked session, retired/unadmitted/wrong-branch
device, explicit report deny and wrong live/training scope. Activate a field-access
change locally while the client misses its notification. Use sources carrying
private canary values.
Expected: each read and release uses actual current protected state. Denied
requests disclose no protected row body, related private record or cached result.
Activated field restrictions take effect without trusting UI/token grants;
pending unactivated central intent is described as pending. Allowed output
contains only the declared projection, exact source values and authentic optional
provenance. No names/private reasons/payer references/contacts/cost/margin/
credentials appear. Missing dates never become current time or a cash-session
date. Synthetic provisioning cannot substitute for production read authority.

## RRP-008 — Actual current-document paging and existing FOOD profiles

Layer: genuine production read/RPC/application flow. Fixtures: F-SAFE-7, F-EMPTY,
F-EXISTING-SECTIONS. References: API, PAGE, BP §6, TAX-09, CFG-06.

Actions: browse F-SAFE-7 root(limit5), next after=row005, reset and section change.
Exercise all eight existing sections, empty sections and both permitted refund
projection choices using coherent original source fixtures. Preserve distinct
FOOD/retail documents with coinciding IDs. Change the source cut during browsing.
Expected: root keys row001..005/next=row005; next keys row006/007/terminal null.
Selection/cursors are preserved until explicit reset/change. Source-cut change
requires explicit fresh traversal; no merged period/branch aggregate. Empty
response preserves metadata. FOOD storageRevision/finalizedAt/originalPaidDocumentId
retain their authentic meaning when present; absent fields stay absent. Equal
FOOD/retail IDs do not merge sources. No new projection or posting-date policy.

## RRP-009 — VIEW, EXPORT and protected original-result authority

Layer: genuine Master/production authorization/RPC. Fixtures: F-AUTH, F-ORIGINAL.
References: SCOPE, POLICY §2, API, AUDIT, CFG-05/06, Q-SEC-06/09.

Actions: separately grant VIEW only, EXPORT only, both and neither. Invoke report
VIEW/EXPORT reads, Begin, Finish, export-ID metadata read and original operation
Lookup. Revoke EXPORT after a result commits; vary original-recovery deny,
different owner, stale session/device and known/absent operation.
Expected: VIEW never grants EXPORT. Export data needs viewing plus EXPORT.
Begin alone can record authorized export metadata without granting report data.
Fresh Finish/export-ID read obey current EXPORT and original owner restrictions.
Every REPORTS metadata/status/Lookup output requires current EXPORT plus current
original-result recovery/owner authority, including writer-qualified absence.
Different owner cannot adopt or read the original. No absence is synthesized from
an invented export ID/body, and no recovery response grants Execute/publication.
Committed originals remain preserved when disclosure is denied.

## RRP-010 — Actual journal/device custody before every mutation

Layer: genuine native custody/production Client/RPC. Fixtures: F-ORIGINAL, F-AUTH.
References: SCOPE, AUDIT native sequence, BP §3/§5, REL-03/10, Q-SEC-04/09.

Actions: explicitly acquire the supported native destination and authenticated
journal/device custody. Barrier before Begin and each Finish dispatch; independently
read their actual durable original records. Inject failed/unknown custody
acquisition, failed durable staging, mismatched account/device and unresolved
old-owner close. Cancel the chooser before staging.
Expected: every mutation dispatch is preceded by durable exact operation/body,
actor scope, export/native receipt/destination/coverage identity retention.
Failed/unproved staging or custody causes no dispatch. Chooser cancellation
creates no export command/file. Unknown close cannot publish a successor owner
or discard originals. A later account/device cannot adopt the prior custody.
Actual keys/journals are acquired by genuine native owners; fake ports do not pass.

## RRP-011 — Actual PAGE export and truthful file/audit completion

Layer: genuine report/export/RPC/native delivery. Fixtures: F-SAFE-7, F-ORIGINAL.
References: PAGE, AUDIT, COMPLETE, TAX-09, CFG-06, UX-08.

Actions: display after=row005 at an earlier cut; choose PAGE/native destination,
durably Begin, freshly EXPORT-read that same cursor, spool, freshly recheck its
selected content/cut/current authority, then publish and Finish. Independently
inspect destination bytes/digest and retained original results.
Expected: exactly row006/007 at the newly authenticated source cut, one legacy
PAGE file with no complete marker, no root traversal or accumulated total.
File/source metadata uses actual read revision/time, not displayed/audit/current
clock values. Genuine observed publication and audit acknowledgement are distinct.
Known success retains Begin rev0 and published Finish rev1; no source-ledger
effects. Unsupported native destination stays unavailable. Byte-golden assertions
wait for an independently frozen legacy reference.

## RRP-012 — Actual complete-current-section export from root

Layer: genuine production reads/RPC/native delivery. Fixtures: F-SAFE-7, F-EMPTY.
References: COMPLETE, FREEZE RE32-002, TAX-09, CFG-06, UX-08.

Actions: keep VIEW after=row005. Explicit complete export durably acknowledges
Begin, then reads root five rows and next two rows at R_B. Hold terminal root
confirmation, spool, then hold the second current root confirmation and immediate
same-instance native-owner check. Observe publication before/releasing barriers.
Repeat empty section and allowed existing FOOD profile.
Expected: no publication until terminal plus both same-cut/root-content checks
and actual current owner/authority gates succeed. All seven keys appear once;
minor amounts100..700 and pending1 remain exact. VIEW selection is not reloaded.
Completion marker uses the pre-spool confirming read time; file metadata retains
R_B separately from Finish. One bounded whole container, no invented sum/period/
atomic filesystem claim. Empty section has metadata and no fake zero document.

## RRP-013 — Actual cut, continuation and final freshness failures

Layer: genuine production reads/RPC/native flow. Fixtures: F-SAFE-7, F-AUTH.
References: COMPLETE, PAGE, FREEZE RE32-003..006, CFG-05, REL-03, Q-SEC-06/09.

Actions: after the first complete page, durably change the source cut. Separately
change it at terminal confirmation and post-spool confirmation. Partition the
Master or change actor/session/Master lifetime while retaining the same numerical
cut; directly submit malformed cursor/profile input. Save exact barriers.
Expected: stale/mixed cuts or unavailable current authority cannot complete or
publish a prefix. No automatic root regeneration, new export identity or cached
VIEW substitution. Invalid direct input refuses safely. Private spool/original
evidence stays protected. Numerical revision equality alone does not authorize a
changed Master/connection lifetime. Arbitrary syntactically valid keyset IDs are
not assumed forbidden without an existing scoped-contract restriction.

## RRP-014 — Commit/revocation and output/native-disclosure races

Layer: genuine Master transaction/RPC/native flow. Fixtures: F-AUTH, F-ORIGINAL.
References: WF, POLICY §1/§2, COMPLETE, CFG-05/06, Q-SEC-06.

Actions: race current revocation with Begin/Finish commit at actual transaction
barriers; separately hold report/metadata/Lookup release and revoke the required
session/device/export/recovery grant before release. Activate revocation before
the final native check and after a native call has already received bytes.
Expected: revocation winning before mutation admission produces no audit effect
from that operation. A previously durable commit remains exact and cannot duplicate;
release obeys current authority and may remain denied. Report/result payloads
cannot escape a denied release. Before final disclosure checks, observed loss
prevents new publication. Already handed-off/saved bytes cannot be recalled;
uncertain IO retains true uncertainty. No audit ACK is treated as an atomic
remote-policy/filesystem lease.

## RRP-015 — Lost replies, NeverReinvoke, bounded Lookup and exact ACK

Layer: genuine SDK RPC/production Client/Master/journal. Fixtures: F-ORIGINAL.
References: SCOPE, BP §5, AUDIT, REL-04/10, Q-SEC-09.

Actions: lose Begin's reply after commit, then independently lose Finish's reply.
Inject SDK duplicate/lost response delivery, cancellation and authoritative
writer-qualified absent/pending Lookup. Track actual Execute submissions and
durable audit/result identities. Recover then ACK; try wrong operation/version/
result or a result not retained in actual journal.
Expected: each original has one Client Execute submission; SDK NeverReinvoke and
application recovery issue no automatic repeat Execute/new original. Lookup uses
the unchanged operation identity and current EXPORT/recovery/owner authority.
Absent/pending/unknown is not a terminal no-file result and permits no mutation
replay. Only exact actually retained authorized results can be ACKed. Wrong/
unretained ACK cannot retire pending originals. The Master retains one matching
committed result/effect set even if an independent duplicate request arrives.

## RRP-016 — Genuine client/Master restart and original-only recovery

Layer: genuine production persistence/native custody/process restart/RPC.
Fixtures: F-ORIGINAL, F-NATIVE, F-AUTH.
References: AUDIT, COMPLETE, REL-04/07/08/10, Q-SEC-04/09.

Actions: actually terminate/reopen after Begin commit/reply loss, partial spool,
terminal spool, possible native publication, and Finish commit/reply loss.
Inspect real storage from a fresh process/connection. Authenticate current
original owner and contrast another owner, revoked EXPORT/recovery/device and
stale session. Recover only the retained original operation.
Expected: exact command/body/actor/coverage/receipt/results survive compatible
restart; protected source facts/audit remain coherent. No regenerated CSV,
chooser reopening, republication, adopted original or reinvocation. Current
authorized original owner may recover exact export-sensitive metadata; revoked
authority denies output without erasing evidence. Lookup absence has no invented
export body. A fresh successful login alone cannot prove missing native custody.

## RRP-017 — Genuine native cancellation, uncertainty and exact-file recovery

Layer: genuine native destination/receipt and protected export RPC.
Fixtures: F-NATIVE, F-AUDIT, F-ORIGINAL.
References: AUDIT, COMPLETE, FREEZE RE32-009/010, REL-10, UX-06/08.

Actions: cancel before disclosure; interrupt native publication once before any
file exists and once after exactly one file exists but callback is lost. After
verified delivery deny/lose Finish. Independently recover the exact already
completed file and, when currently permitted, stage a new resolving Finish.
Expected: proven pre-disclosure cancellation may record terminal cancelled rev1.
Both uncertain schedules retain UNKNOWN and their original actual0/1 file count;
missing destination alone never proves cancellation. Verified save with pending
Finish is saved locally/audit acknowledgement pending. UNKNOWN-to-published rev2
requires independently verified identical original bytes/digest/receipt and
immutable named metadata; no replayed file IO. Export receipt alone proves no
durability. Supported destinations do not overwrite, auto-open, upload or send.

## RRP-018 — Actual REPORTS_ONLY UI, lifecycle and sensitive cleanup

Layer: genuine application/session/native lifecycle; installed repeats in #63.
Fixtures: F-AUTH, F-ORIGINAL. References: SCOPE, PAGE, COMPLETE, WF,
CFG-05/06, REL-03/07, Q-SEC-04/06/08.

Actions: open REPORTS_ONLY with current report grants; use actual browse/PAGE/
complete/export history. Lock/logout, switch employee, revoke report-field/
EXPORT authority, disconnect Master and retire the session. Deliver stale late
read/Lookup callbacks after retirement. Repeat missing native capability.
Expected: only actual current-document report/export/lifecycle controls appear;
no configuration, physical or unrelated business action is enabled. Export mode/
bounds/current-document semantics are clear in English/Arabic. Native unavailable
means export unavailable, never a claimed saved in-memory file. Sensitive views/
cursors/temporary projections clear and late callbacks cannot republish them.
Protected unresolved originals/native evidence remain attributable and hidden
from a successor employee; cleanup does not reinvoke, republish or fabricate a
rollback. UI permission state never substitutes for Master checks.

## RRP-019 — Real ingress/result bounds, denial and resource cleanup

Layer: genuine SDK RPC/production Client/Master/native owners. Fixtures: F-API,
F-AUTH, F-ORIGINAL. References: SCOPE, Q-SEC-07/08, WF.

Actions: send malformed/oversized/incomplete/unknown-version or enum inputs at
actual report routes; exercise declared outer v1 framing bounds and unsupported
reply bodies. Cancel/retire while requests/results are in flight; verify actual
custody closes or retains incomplete cleanup without publishing another owner.
Expected: bounded safe refusal, no unrelated handler invocation, no protected
echo/body and no report/export side effects. Unsupported versions/profiles never
fallback. Actual request/result resources are cleaned on completed disposal;
incomplete native cleanup remains retained/retired rather than falsely closed.
No unauthorized late result/ACK completes a pending original. Portable decoder
tests alone do not qualify ingress admission, cleanup races or native lifetime.

## RRP-020 — Durable audit identity conflicts and nonfinancial invariants

Layer: genuine Master transaction/persistence/RPC. Fixtures: F-AUDIT, F-ORIGINAL,
F-SAFE-7. References: API, AUDIT, BP §5, TAX-09, REL-04/10.

Actions: deliberately duplicate an exact original on the Master; contrast changed
body under same operation, reused exportId with another Begin, stale Finish
revision, wrong receipt, changed named file metadata, terminal-state rewrite and
repeat UNKNOWN. Inspect fresh durable results/audit/outbox and source ledgers.
Expected: matching original returns its retained immutable result with no second
effect set. Changed original conflicts; export reuse returns EXPORT_ID_EXISTS;
stale revision REVISION_CONFLICT; wrong receipt NATIVE_RECEIPT_MISMATCH;
named-file conflict FILE_IDENTITY_CONFLICT; unsupported terminal/no-op transition
TERMINAL_OR_UNSUPPORTED_TRANSITION where applicable. Current output authorization
still applies. At most three retained export source operations; rejected attempts
do not expand that transition history. Source amounts/stock/cash/pricing/grants
are unchanged by export reads/audit. A duplicate injected independently for this
server check does not permit the Client to violate NeverReinvoke.
