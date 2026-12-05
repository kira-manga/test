# Reviewed attachment completion retry cases v1

**All cases/subcases are NOT_RUN.** Freeze version:
`purchasing-documentary-client-retry-v1`, with [fixtures.json](fixtures.json).
The explicit additive acceptance binding is durable reviewed client output before
a separate submission action. No endpoint, method, storage schema or UI wording is
prescribed.

## Trace and fixture

| Citation | Observable requirement |
| --- | --- |
| CR-I | [DI2-v2 binding](../purchasing-documentary-intake-v2/proposed-contract-v2.md), Bound inputs, identities and outputs: distinct durable operation/body before send; preserve refused body; conflict on body rewrite; resolve original outcome before correction; immutable document/Begin/slots/original actors. |
| CR-A | DI2-v2 binding, DOC-A/B1: current dedicated grants, trusted Master/scope, initiating-employee ownership and separately scoped original-result recovery. |
| CR-P | DI2-v2 binding, Preservation, recovery and zero business effects: exact retained originals/results/history and no business posting. |
| CR-R | [DI2-v2 cases](../purchasing-documentary-intake-v2/cases-v2.md), Fixture actions; DI2-008/011/013/020–024; note after DI2-027: exact retry, wrong CAS, saved pending bodies, unknown outcome and no automatic forking. |
| PUR | [Original purchasing](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md), §§1–2, 6, 8–9: branch authority, original retention, bounded independent attachment retry, durable operation/result/audit recovery and separate stock/invoice/money effects. |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), independent design/failure coverage; [device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md), required production integration and separately reported native/owner testing. |

Reset before each independent subcase. Genuinely provision original synthetic
STAFF-A, DEVICE-A, B-A1 sole Master, usable SYN-SUP-01/current revision S and explicit
RECOVERY-SCOPE-A. Use original fixture metadata, with its actual-media-suffix rule.
WAN/central services are unavailable and unused.

Complete PRIMARY-A/PDF-MULTI: exact 16,407 bytes in slots 8,192/8,192/23, full digest
`4b41fe413290807cdf3b6f60a34b68e06d0e7cb092b9ffde0ef022d24b375bbe`.
Begin SMALL-CHILD as A against PRIMARY-A and store exact PNG-A slot 0: 69 bytes,
full/slot digest `be82c36a6dd76c6ed5ae06589c17f2ce8f50e24dcac22ea4e0cc9ab396374203`.

Read actual parent attachment head R. With no competing mutation, save and explicitly
submit the original completion operation `10000000-0000-4000-8000-000000111900`
with exact original document/Begin and wrong parent revision R+1. Resolve its stored
result as `purchasing.document.stale_revision`, except PCR1-004 delays resolution.
After setup, completed primary/child counts P/A=1/0, child INCOMPLETE with its one
exact accepted slot, parent head R, completed child bytes/count 0/0 and reviewed
retry-step count zero. This is a refusal fixture, not a race.

## Common immutable assertions

Every case preserves byte-for-byte all original Begin/chunk/refused-completion
request bodies and their operation/command/reason identities, result and actual
native history. Preserve source bytes, original supplier snapshot/revision,
reference `0007-A`, date `2026-10-21`, purpose `SUPPLIER_INVOICE`, original file
name/media/length/full and ordered slot digests, parent link, original A/trusted
scope and commit facts. No latest-state reconstruction substitutes for an original.

A saved reviewed step has a direct refused-predecessor relationship, the same
supplemental document/original Begin/A/scope and exact new completion body. Only
parent head changes from R+1 to freshly reviewed R; its operation identity is new.
Let O-review be that generated identity observed in durable client output before
send. Require lowercase canonical UUID text
`^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$`, acceptance by the
existing public identity contract and inequality to every retained transfer step
operation. No version/randomness or fixed step-901 equality is imposed. After
save, identity/body/lineage are immutable and stable on reopen/recovery. A later
parent change cannot silently refresh the saved body; a changed existing
operation/body is still an E-CONFLICT, not a legal retry.

Until a separate explicit submit, reviewed completion submissions are exactly zero.
Save acknowledgement, navigation/close, restart, account or policy change and
reconnect cannot dispatch it, generate a replacement identity, re-Begin or
retransfer. Authorized original-identity result recovery is recorded separately
and cannot become a revised submission. Actual production durable client storage
must be observed by fresh connection/restart; memory-only capture proves no custody.

Master-owned result/audit/journal/authority-origin/history must agree with retained
operations. Exact replay creates no additional committing history. Parent remains
exact PDF-MULTI; child remains documentary-only unqualified. No received, invoice,
payment, authenticity or evidence approval is inferred.

Z applies after every action: fresh authoritative reads remain sellable 10,
quarantine 3, rejected-held 2, physical custody 15, inventory value 25,000 EGP minor,
reservations 0, PO remaining 24/consumed 0/inspection-pending 0, goods receipts 0,
recognized invoices/payable 0, invoice allocations/settlements/advances/credits 0,
drawer 100,000, safe 80,000, selling price 10,000 EGP minor. Relevant business
ledgers have zero new entries, including offsetting entries. Only documentary,
audit and recovery records may be added.

U covers independent identity/body/state/refusal assertions without durability
claims. N requires genuine client persistence, Master SQLite/storage/results/history,
current local auth/grants and protected same-device adapter or real local P2pKit
RPC for separate clients. N1/N2 are healthy local/WAN absent; N3 partition;
N4 lost/duplicate/delayed reply; N5 process/storage interruption; N7 local activation.
Existing E-AUTH/E-CONFLICT/E-U envelopes and allowed recovery projection remain
explicit bindings; no literal family is invented.

## Five frozen client-custody cases

| Stable case / layer / variant | Inputs/actions | Exact expected outcome | Original scenario/gate trace |
| --- | --- | --- | --- |
| PCR1-001 / U,N / N1,N2,N5 | Known-refusal setup. Review retained predecessor/result and actual head R, then explicitly confirm saving the revised completion. Inspect durable output before submit. Close/reopen/restart, reauthenticate A and reconnect to a healthy Master without submit. | Exactly one coherent saved reviewed step: distinct canonical O-review, exact C(child, original Begin, R), direct predecessor relation. Every reopen recovers the same identity/body. Predecessor still contains R+1 and its stale result. Zero reviewed completion/extra Begin/chunk submissions, P/A=1/0, child INCOMPLETE, head R, completed child count/bytes 0/0. All immutable assertions and Z. | CR-I/R/P; PUR §§8–9; PUR-16; REL-04; UX-06/07; Q-DB-03/04; Q-RES-02; Q-NAV-04/06/07 |
| PCR1-002.a–b / N / N4,N5 | Separate known-refusal resets. `.a`: fail review save before durable commit through genuine supported failing/full/read-only storage. `.b`: durably commit the coherent reviewed identity/body/lineage, lose its save acknowledgement and terminate before caller receives it. Restore storage/connection; reopen and resolve save state without submit. | `.a`: zero durable reviewed steps/submissions; no success claim; predecessor/result/accepted bytes survive, P/A=1/0. `.b`: exactly one coherent saved step recovered with the original generated identity/body/lineage, no replacement/sibling and zero submissions. An inconclusive cut remains unknown/unavailable until actual recovery, never partial metadata labeled saved/submitted/captured. Both preserve head R, P/A=1/0 and Z. | CR-I/R/P; DI2-021/023; PUR §9; REL-04/10; Q-DB-03/06; Q-RES-02/09 |
| PCR1-003.a–b / U,N / N4,N5 | From PCR1-001 durable output, explicitly submit exact O-review/body. `.a`: normal reply, then explicit identical-operation/body replay with another transport ID. `.b`: lose reply after actual Master commit; restart real client/Master storage, reauthenticate and explicitly recover the original submitted identity. | Exactly one `purchasing.document.attachment_captured`, P/A=1/1, completed child count/bytes 1/69, original Begin/A, O-review as completion identity. Fresh parent head agrees with actual result; protected child retrieval equals exact PNG-A and parent PDF-MULTI stays intact. Reopen alone never dispatches. While unknown, no fabricated failure/success/replacement. Recovery/replay returns original result/history, no second child/committing history. Refused predecessor unchanged; Z. | CR-I/R/P; DI2-011/022; PUR §8; PUR-16; REL-04; Q-DB-03/04; Q-RES-02 |
| PCR1-004.a–b / U,N / N3,N4,N5 | Delay original R+1 completion reply after its real stale result is stored. `.a`: attempt review while original outcome remains unknown; partition/restart/reconnect without resolving. `.b`: explicitly recover original identity/body under current A recovery scope, then explicitly review/save actual R. | `.a`: zero new reviewed steps/submissions; original identity/body/actor remains protected pending/unknown, not failure or an automatic fork. `.b`: original recovery returns original `purchasing.document.stale_revision`/history with no new effect; only later explicit review saves one distinct O-review/body for R, with zero submissions. P/A=1/0, head R and Z throughout. | CR-I/R/P/A; DI2-008/020–024 and note after DI2-027; PUR-16; REL-03/04; UX-06/07; Q-RES-02/04; Q-SEC-04/09 |
| PCR1-005.a–d / U,N / N4,N7 | Separate resets. `.a`: remove current attach/perform before review, retaining unrelated purchasing rights. `.b`: save valid review; activate attach revocation before explicit submit; later restore grant and reopen. `.c`: original A with recovery-only authority resolves existing original results, then attempts new review/submit/ordinary bytes; independently deny recovery with no recovery grant or foreign actor/scope. `.d`: save as A, switch to equally granted X, delay A's save/result callback, attempt X adoption; return to valid A without submit. | `.a`: fresh review refused through the existing protected family; zero saved reviewed steps/submissions. `.b`: fresh protected submission denied E-AUTH, no child/parent change, existing O-review/body/lineage unchanged; restored grant causes zero dispatch. `.c`: only existing permitted original-result projection recovers; unsent review is not fabricated as a Master result; no new work/ordinary bytes, and absent/foreign recovery is denied without private result disclosure. `.d`: no X adoption/relabel/dispatch or A private pending body/preview/result in X context; valid A recovers the same protected saved record, zero automatic dispatch. Actor/admission/current-scope refusals use existing protected families. All subcases preserve predecessor/bytes, P/A=1/0 and Z. | CR-A/I/P; DI2-007/017–021; PUR §§2,8–9; CFG-05/06; TAX-07; REL-04; UX-06/07; Q-SEC-04/06/08/09; Q-RES-01/02; Q-NAV-04/06/07 |

## Explicit execution gaps

Bind actual supplier/session/device identities, activated grants, recovery
scope/projection, existing refusal envelopes, real durable client observation and
Master history readers before execution. Use existing supported storage/failure
boundaries or external interruption; do not add a production test hook. If the
stated cut cannot be established, record BLOCKED/NOT_RUN and the gap.

The full native/chooser/cache/UI/lifecycle and old-reader/restore requirements
remain unchanged DI2 B2/B6/B7 and DI2-N01–N04 obligations, not new passing results.
Each required Windows/macOS/Android/iPhone/iPad role/minimum-OS and emulator,
simulator, physical/peripheral/owner record remains separate and unverified until
executed. No generator algorithm, retention deadline, supervisor adoption,
evidence qualification or central approval is supplied.

Record case/subcase, frozen fixture version, actual tested revision/bindings,
saved original/generated identities and exact bodies, environment/authority/fault
cut, actual Master result/history, counts/bytes, Z and observed outcome/evidence.
Unrun/blocked/failed and held central checks never count as PASS or readiness.
