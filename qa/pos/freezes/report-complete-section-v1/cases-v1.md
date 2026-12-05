# Independent cases — RE32-DESIGN-v1

All cases and variants: FROZEN / NOT RUN. Reset to the stated isolated synthetic
fixture before each variant. Use stable identity tuple I32; never reuse it across
unreset production environments. Fixtures and independent arithmetic are in
fixtures-v1.json. Each variant inherits CA-01..CA-07 where applicable.

Exact public selector: SAFE_TRANSFERS. No inventory source profile or full report
aggregate is invented. F12's rows are coherent actual safe-custody transfers with
receiving acknowledgements absent, not fake payments or report repository rows.

## RE32-001 — legacy PAGE default and byte/wire compatibility

References: R01/R02/R03/R12; PAGE API/CSV; TAX-09, CFG-06; L0 serializer compatibility,
L2/L3 read path, L4 native page delivery; N1/N2.

Fixture/actions: F12. Display and freshly export query (SAFE_TRANSFERS,
after=row006, limit=5, delivery=EXPORT). Independently frozen legacy reference
query/reply/CSV bytes for this exact input form are B_LEGACY_006. Invoke omitted
mode, then explicit PAGE in a separately reset run. Repeat after=row011 and with
F0 empty section. Retain exact source outer revision/time. Exercise the old public
consumer's decoding of the new PAGE reply.

Expected: first PAGE keys row007..row011 exactly, nextAfter=row011, after=row006,
five rows; second keys [row012], nextAfter=null; empty keys=[], metadata retained
and no fabricated zero transfer. Omitted-mode legacy wire/file forms equal their
respective B_LEGACY byte fixtures exactly; no V2 marker/schema is added to PAGE.
Fresh EXPORT reads require both grants. No unrequested root traversal or whole
section/period sum occurs. Native known success, if supported/selected and fresh,
publishes exactly one matching legacy page; source ledgers unchanged.

Binding gap: B_LEGACY literal bytes absent from permitted inputs. Byte-equality
and old-consumer compatibility remain NOT RUN until an independent legacy
behavior fixture is frozen; semantic rows are fully specified.

## RE32-002 — selected section from root, every page, terminal proof

References: R02/R03/R04/R06/R07/R09/R12; PAGE, AUDIT native sequence;
TAX-09, CFG-06, UX-08; L1 + real L2/L3/L4; N1/N2.

Fixture/actions: F12, UI currently displaying after=row006. Explicitly select a
supported local native destination and V2. Durably stage I32 and Begin. At its
post-Begin cut R_B, data read1 after=null returns rows001..005, next=row005;
read2 after=row005 returns rows006..010, next=row010; read3 after=row010 returns
rows011..012, next=null. Hold confirmation at a barrier after complete spooling;
inspect public completion/publication state. Release a fresh EXPORT confirming
read at R_B with current actor/master/connection; it adds no data rows. Recheck
current native owner/authorization/freshness, publish, then Finish with true
native file metadata. Reset and repeat F0 root [] / terminal null.

Expected: before terminal or while confirmation blocked, complete marker=0 and
destination publication=0. After valid confirmation/native checks, final V2 source
keys are exactly row001..row012 once (all 12, never only displayed five); transfer
minor values 100..1200 and pending counts1 remain exact. No other section/branch,
period sum or company completeness claim. SourceBranchRevision=R_B, after Begin,
retained independently of Finish. Begin audit REQUESTED/revision0; genuine known
publish Finish gives PUBLISHED/revision1, one file and two retained source
operation identities. F0 complete export contains metadata and zero data rows,
not a zero business document. Completion is scoped to selected current section.

V2 literal metadata/bytes and actual native bindings remain explicit prerequisites.

## RE32-003 — malformed, repeated or backward cursor rejects prefix

References: R04/R05/R06/R12; PAGE ascending keyset; BLUEPRINT §6;
CFG-06; Q-DB-07, Q-SEC-07; L1 negative fixtures + L2/L3 validation; N1/N4.

Fixture/actions: F12, V2 root, first response rows001..005 / next=row005. Reset
for each schedule: (a) second response next=row005 repeats the request cursor;
(b) second response next=row004 moves backward; (c) after next=row010 a following
response next=row005 revisits a prior cursor; (d) a returned next cursor is the
literal "not-a-domain-id", and/or direct Master EXPORT query uses that malformed
after; (e) a follow-up read returns public CURSOR_EXPIRED. Each schedule retains
only its previously accepted source prefix.

Expected: a/b reject before dispatching the repeated/backward next cursor; c
rejects before dispatching a second occurrence of row005. No unbounded cursor
walk, root restart or data-page budget violation. Malformed/expired request
returns safe typed unavailability/rejection and no protected row body. For every
variant: destination publication=0, complete marker=0, no truncated prefix file,
no new export identity, no business source/ledger effects. The native spool may
be retained privately; it cannot be relabelled as complete.

Common faulted Page responses prove orchestration rejection only. Real L3 must
exercise direct malformed/expired request authorization; an arbitrary valid UUID
not previously issued is not assumed forbidden by the published keyset contract.

## RE32-004 — branch revision changes between data pages

References: R03/R04/R06/R08; PAGE UI obligations; CFG-05, TAX-09;
Q-DB-07, Q-SEC-06; L1 + real L2/L3; N1/N3/N7.

Fixture/actions: F12. Accept first five rows at R_B. At the barrier before data
read2, a separate authorized synthetic action records an acknowledgement or other
valid source change, making authoritative branch cut R_NEW != R_B. Keep export
identity fixed and actor otherwise enabled. The next response is either a
fresh R_NEW Page or a stale-cut/freshness unavailability, as the public transport
permits. Separate variant: master/authority lifetime changes with the same
numeric revision and the prior connection is stale.

Expected: neither new-cut rows nor historical R_B rows obtained without current
freshness can complete the original export. No mixed-cut V2 file; complete
marker=0, native publication=0, no automatic root regeneration/replacement
ExportId. Original identities/source prefix remain protected for explicit
resolution. A new master/lifetime is not accepted solely because its revision
number matches. Only the intentional acknowledgement/source change affects
source ledgers; export itself has zero business effects.

## RE32-005 — every EXPORT data read checks current grants/session

References: R03/R08/R10; POLICY §1–2; PAGE API; AUDIT;
CFG-05/06; Q-SEC-04/06/08; L1 + real L2/L3 direct routes; N1/N7.

Fixture/actions: F12. Run four reset variants: (a) PERFORM allowed, EXPORT denied
before the first data read; (b) PERFORM+EXPORT initially allowed, accept page1,
then atomically activate EXPORT deny before read2; (c) both initially allowed,
then revoke/expire the interactive session before read2 without treating its old
token as authority; (d) an already-provisioned synthetic central revocation intent
is marked pending but is not activated locally, then activate that local release
at a later read barrier. Exercise direct RPC and same-device adapter, independent
of disabled UI controls.

Expected: a returns no protected rows/no publication even though VIEW works.
b/c return current unavailable/permission/session denial with no protected page;
prior grant/page/Begin does not authorize the new request. For d, current local
grants remain effective while intent is genuinely pending; after atomic local
activation the next protected read denies and retained sensitive view is
invalidated. Intent alone is not mislabelled as applied. No partial file or
complete marker after denial, no identity regeneration, no money/stock/source
effects. Authorization must be demonstrated through production direct paths;
a revision-conflict assertion alone is not evidence that grants were rechecked.

No central service is executed or mocked as production completion.

## RE32-006 — post-spool confirmation and native disclosure recheck

References: R03/R04/R06/R07/R08/R13; AUDIT native sequence;
CFG-05/06, REL-03/07, UX-06; Q-SEC-04/06, Q-RES-04;
L1 + real L2/L3/L4/L5 and platform lifecycle; N1/N3/N5/N7.

Fixture/actions: F12, all three data pages spooled, terminal seen. Reset for:
(a) revision changes before confirming read; (b) EXPORT revoked before confirmation;
(c) valid confirmation at R_B, then revoke EXPORT or expire session before the
native disclosure boundary; (d) valid confirmation, then authoritative branch
revision/master lifetime changes before native disclosure; (e) lose Master
connection or lock/log out/switch to U2 before either final check.

Expected: a/b cannot produce a complete marker or native publication. c/d/e
cannot publish even with a terminal spool or earlier valid confirmation; final
native current check must fail closed. Destination publication=0, no success
attestation, no automatic regeneration/retry under new actor, same original
identity and protected source bytes retained. A common current-capability spy
alone is insufficient: real production auth/RPC and actual native owner/lifecycle
boundary must be exercised. Typed state can be blocked/pending/rejected as public
binding specifies; it must truthfully report absence of verified completion.

The service does not provide an atomic distributed publication lease. Coordinate
the revoked/stale fixture before the public native boundary; do not invent a
guarantee about a remote change occurring after that boundary or recall a file.

## RE32-007 — data-page budget accepts128 and rejects129

References: R05/R06/R12; PAGE-BUDGET; PAGE limit1..5;
Q-DB-07, Q-SEC-07; L1 budget fixture + real L2/L3 where publicly controllable;
N1/N2.

Fixture/actions: F128: 128 ascending SAFE_TRANSFERS rows, page-query limit=1.
Data page i returns [row i]; for i<128 next=row i; page128 next=null. All are R_B,
and a separately bound valid final CSV is <=65,536 bytes. Confirm with a separate
fresh EXPORT read at R_B and current native check. Reset with F129: same sequence
through page128, but its next=row128 is nonterminal because row129 remains.

Expected: F128 permits all 128 data pages plus separate confirmation, exactly
128 keys once, then one known valid local publication. Confirmation is not
deducted from the 128 data-page budget. F129 rejects after data page128 reveals
nonterminal continuation; data page129 is never dispatched, complete marker=0,
destination publication=0 and no 128-row truncated file. No automatic continuation
under a fresh export or new identity. Data pages remain bounded by query limit;
no source/financial effects.

Common budget sequence is exact even if a native/public application binding
cannot expose page size1. Real 128-page acceptance additionally needs a publicly
controllable legal paging fixture and valid final bytes below the byte bound.
Without either binding, record that production variant NOT RUN, not PASS.

## RE32-008 — final UTF-8 bytes include metadata and marker

References: R05/R06/R12; ASSIGNMENT-32; AUDIT max65536;
Q-SEC-07, Q-DB-06; L1 independent arithmetic + actual L4 native buffer/CSV checks;
N1/N5.

Fixture/actions: Use F_BYTES_UNDER/EQUAL/OVER arithmetic vectors. A 256-byte
metadata/marker block plus data blocks of 65,279 / 65,280 / 65,281 bytes gives exact
final sizes 65,535 / 65,536 / 65,537. Data contains multibyte "é"; character count
is not byte count. All semantic source pages are terminal, confirmed and current.
Separate variant: spooled data length65,536 plus metadata256 gives65,792 final
bytes. In actual production freeze valid V2 report CSVs at the same final byte
boundaries, then use native observation and independent UTF-8 byte/digest reading.

Expected: UNDER and EQUAL may publish exactly all their final bytes once when
every other check passes; final file byteCount is respectively65,535 and65,536.
OVER and metadata-crossing reject before publication: publication=0, no prefix
file, no dropping metadata/marker/last row or character-based acceptance. Complete
data spooling does not permit final-byte overflow. No business source effects.

The M/é mathematical buffers are not valid production report CSV and cannot count
as business/native acceptance. Exact valid V2-byte binding is unresolved and must
be frozen independently; executor cannot reduce required metadata to make it fit.

## RE32-009 — lost responses/native UNKNOWN across real restart

References: R08/R09/R10/R12/R13; AUDIT v1.1 identity/recovery/states;
REL-04/10, UX-06/08; Q-DB-03/04, Q-RES-02/09/13, Q-SEC-04/06;
L1 schedules + actual L2/L3/L4/L5/L6; N1/N4/N5.

Fixture/actions: F12 and I32. Freeze full validated spool F_COMPLETE, source R_B,
digest H_COMPLETE, destination category, native receipt and canonical Begin/
Finish bodies before the respective dispatch. Reset for:
(a) Begin commits but response is lost; kill/restart before source generation;
(b) native publication result UNKNOWN before external save effect (fixture count0);
(c) native saves the exact F_COMPLETE once but callback/response is lost (count1);
(d) native verified one saved file, PUBLISHED Finish commits but its reply is lost.
Inspect restarted durable runtime/native journal from a fresh process, before
any explicit new export action. Lookup/replay only the exact original metadata
operation. For b/c, genuine unknown observation may be recorded UNKNOWN/revision1.
For d preserve the original PUBLISHED Finish identity.

Expected: automatic recovery makes no fresh source generation, replacement Begin,
new identity or native republication. a retains original REQUESTED Begin result;
its exact replay has zero duplicate audit/result/outbox effects, native count0.
b retains count0 and uncertainty; missing destination does not turn UNKNOWN into
CANCELLED. c retains exactly the same one file/bytes/digest and uncertainty until
independent receipt recovery; only explicit permitted Finish may resolve that
exact file to PUBLISHED/revision2, with third retained original source operation.
d shows saved locally/audit acknowledgement pending until original Finish is
recovered, then original PUBLISHED/revision1; never reports no file, never creates
a second Finish operation/file. Identity tuple, original actor and body/digest
remain exact. Same OperationId with changed cursor/digest conflicts; reused
ExportId under a different Begin cannot create a second export.

Revoke EXPORT after commit: current enabled original actor's authorized historical
operation recovery still returns only original opaque metadata. Fresh Begin/
Finish/export-ID READ/report read/native publication remain denied. U2 cannot
adopt the original actor; only explicit OPERATION_RESULT_RECOVERY plus durable
recovery audit permits its metadata recovery. Disabled/stale sessions are denied.
Recovery acknowledgement is never a publication grant.

Common replay/spy evidence does not establish real persistence, process survival,
transport loss or native file existence; execute those production variants.

## RE32-010 — cancellation preserves identity and truthful native outcome

References: R08/R09/R11/R12/R13; AUDIT native sequence/states;
REL-03/07, UX-06; Q-SEC-04, Q-RES-02/04;
L1 schedules + actual L2/L3/L4/L5 native chooser/lifecycle; N1/N3/N5.

Fixture/actions: F12; reset for cancellation barriers:
(a) chooser cancels before durable Begin/dispatch;
(b) after durable Begin, before first data page;
(c) after page1 response, before dispatch of page2;
(d) after terminal spool, before native disclosure;
(e) while native outcome is UNKNOWN, once with actual file count0 and once count1;
(f) after verified local save but before/lost Finish acknowledgement.
Original actor remains enabled/current except a separate post-cancel Finish-denied
variant which revokes EXPORT after proven cancellation.

Expected: a creates no export, no Begin/source read/native receipt publication or
audit command, and no business effects. b/c/d retain original I32; no subsequent
data generation after the fixed barrier, publication=0, no complete-file success.
Under current Finish authorization, proven no-disclosure cancellation records
CANCELLED_BEFORE_PUBLICATION/revision1 under the original staged Finish identity;
terminal cancellation cannot be rewritten. If Finish is denied, actual cancelled
native receipt and original pending command remain protected for resolution;
do not fabricate an acknowledged audit cancellation.

e preserves original UNKNOWN identity and controlled native count0/1 respectively;
cancel/Back/account switch never infers cancellation or new export/file generation.
UNKNOWN cannot become CANCELLED merely because a destination is missing.
f retains the same one verified saved file and original Finish identity, shows
saved locally/audit acknowledgement pending, and does not erase/recall or republish
bytes. Relaunch never automatically starts a replacement export in any variant.
Source rows/custody amounts remain unchanged.

