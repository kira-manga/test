# Frozen supplemental cases — RE32-SUPPLEMENT-v2.0

All cases NOT RUN. Reset isolated synthetic data per variant. Exact fixtures and
reference SHA-256 hashes are in fixtures-supplement-v2.json plus the additive
fixtures-final-binding-v2.json. SHA-256 here is an independent reference-artifact
hash; do not invent the production contentDigest representation.

## RE32-S201 — explicit coverage remains original and displayed page stays

Mapping: v1 RE32-001/002/009; S-R01/S-R08; CFG-06; L0/L1 plus actual L2/L3/L4.
F12 displayed VIEW is after=row006, rows007..011. Explicit complete selection produces
SAFE_TRANSFERS/root-null/limit5/EXPORT/COMPLETE_CURRENT_SECTION_V2. Check selected query,
durable original Begin, audit view and receipt all retain complete coverage while VIEW
keys/cursor remain unchanged, with no VIEW reload. Default/null coverage stays PAGE and
serialized legacy coverage is absent. Unsupported coverage and direct non-root complete
Begin reject safely, with no successful Begin/data/publication or fallback PAGE. Mutating
original coverage under the same operation conflicts. Native absence stays unavailable.
Exact legacy compatibility byte comparison remains unbound; no invented B_LEGACY.

## RE32-S202 — all data plus two distinct root confirmations and C1 timestamp

Mapping: v1 RE32-002/006; S-R02/S-R03/S-R05; TAX-09, CFG-05/06; L1 plus L2/L3/L4.
F12 exact pages: root rows001..005/time12:00:01Z/next005; after005 rows006..010/
time12:00:02Z/next010; after010 rows011..012/time12:00:03Z/terminal. All source cut7009.
C1 fresh root returns original root content at12:00:30Z; spool; C2 root confirms
same content at12:00:50Z; native current-owner check follows. Exactly3 data+2 confirms.
Before C1, no complete marker; before C2/current native gate, no publication.
No confirmation rows are appended. Final file equals complete-F12-reference-v2.csv,
4,154 bytes, fourteen CSV records; source metadata/footer time is C1, never C2.
One known valid publication, original identities/coverage retained, no ledger effects.

## RE32-S203 — literal source fields, empty container and metricless refusal

Mapping: v1 RE32-002/008; S-R04/S-R05; TAX-09, CFG-06; L0/L1 plus actual read/CSV/native.
F12 fields are the exact ordered public16 columns: revision1, receiving custody IDs
310...ordinal, sender session320...001, AWAITING_RECEIPT, absent business date, pending1,
TRANSFER_AMOUNT/EGP, exact minor100..1200. One header and one amount record per source.
All fields quoted/escaped, CRLF, no BOM; final marker's other12 fields are empty.
F0 root empty at12:00:01Z, terminal, C1 empty at12:00:30Z, spool, C2 empty at12:00:50Z:
exact file complete-F0-reference-v2.csv,477 bytes, header+one source metadata+marker,
zero business/zero-money rows. Separate nonempty row006 with no metric refuses output;
it is never silently omitted. Native acceptance remains NOT RUN until actual binding.

## RE32-S204 — confirmations validate content and cursor, not revision alone

Mapping: v1 RE32-003/004/005/006; S-R02/S-R03; CFG-05/06; Q-DB-07/Q-SEC-06; L1+L2/L3.
At each C1/C2 barrier independently keep revision7009 but change one root key, metric,
related/session/status/pending value, projection/section, or next cursor; also test current
read unavailability. Refuse publication and preserve originals; C2 failure cannot publish
the already private spool. Naturally differing authentic confirming time alone succeeds
and must not replace C1 footer time. Data cursor advancing to row006 while last is row005
rejects before that continuation; duplicate row005 on page2 rejects, never deduplicates
a missing source document into claimed complete coverage. No prefix publication/regeneration.
Literal new error tokens remain unbound; the no-publication outcome is fixed.

## RE32-S205 — exact full-container bytes and digest boundaries

Mapping: v1 RE32-008/009; S-R04/S-R05/S-R06; Q-SEC-07/Q-DB-06; L1 plus bound L4.
Use independently frozen canonical F12 and boundary files. F12 hash is
b099ea125d4a8aa8a50b1f406a6ce0d2ccc30bbbbba4383653a29bb195d630ac.
Replacing only C1 footer time with C2 changes that hash while length remains4,154;
the negative reference cannot substitute for the genuine source-time container.
Under/equal/over fixtures have189 source records over38 pages and exact legal positive
minor-unit amounts in the draft fixture table. Final sizes65,535/65,536 may publish all
bytes once after valid confirmations/native checks;65,537 rejects with no prefix saved.
The completion marker contributes114 bytes: prefixes65,421/65,422/65,423 respectively.
Retain exact file/source identity; no dropping metadata/row or regenerating after failure.
These literal CSV references are independently frozen. Coherent real source/time/native
bindings remain prerequisites; reference generation itself does not prove production.

## RE32-S206 — fully specified128-page source and separate confirmation budget

Mapping: v1 RE32-007; S-R03/S-R07; Q-DB-07/Q-SEC-07; L1 plus bound L2/L3/L4.
Final annex F128 specifies128 rows: every revision1/AWAITING_RECEIPT/pending1/
TRANSFER_AMOUNT/EGP/minor1; receiving custody310...ordinal, sender320...001, no date.
Limit1 makes each page one row; next equals that row except page128 terminal.
After128 data pages, C1/C2 root each returns row001/next001 at their exact annex times;
130 total EXPORT reads, no appended confirmation rows. One valid known publication
equals complete-F128-limit1-reference-v2.csv; source minor sum128 unchanged.
F129 has identical first128 source values and explicit row129 minor1; page128 remains
nonterminal next128. Refuse before page129, confirmations0/publication0. A production
paging/clock/source fixture that cannot bind these vectors remains NOT RUN.

## RE32-S207 — actual generated native originals survive failure

Mapping: v1 RE32-009/010; S-R08/S-R09; REL-04, UX-06; Q-DB-04/Q-RES-02; actual L2/L3/L4/L5.
This new production variant uses actual chooser-generated J_ORIGINAL, captured durably
before Begin dispatch and each original Finish dispatch, not injected common I32.
Capture export/receipt/actor/coverage/root query/destination/operation IDs and canonical
bodies/digests. Inject lost response/restart at original durable/native barriers. After
recovery every captured original field remains exactly unchanged; no fresh chooser,
source read/regeneration, replacement Begin/Finish original or automatic republication.
Known save counts0/1 stay their independently observed native truth; UNKNOWN/missing
destination never becomes invented cancellation. Historical lookup is metadata-only
and never supplies current EXPORT authority. Actual read observations bind the data
times and C1 footer time, never C2/audit time. Common I32 stays untouched. No durable
capture/native capability means NOT RUN; a spy/volatile copy is insufficient proof.
