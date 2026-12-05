# Historical tender basis — frozen supplemental cases, version 2

Frozen **4 November 2026**. Execution: **NOT RUN**. All data is synthetic;
all amounts are EGP and the fixtures use integer minor units. This supplement
resolves only PCR-DEC-01's two-view presentation choice. Retain the unchanged
version 1 cases, fixtures and outcomes; no earlier case becomes a passing test.

## Scope and complete-source contract

The primary delivery scope is one explicitly selected immutable normalized retail
paid-sale document per request. Its complete-source cases below do not require a
scan/filter or claim whole-session/period delivery. PCR-BASIS-03/04 preserve
separate broader-scope arithmetic; their session/multiple-document variants are
outside this delivery slice and remain NOT RUN.

Historical reports must expose a distinguishable original recorded breakdown and
a clearly labeled reconciled historical breakdown for their declared scope and
actual source checkpoint. The two breakdowns describe the same original money;
their totals are not added together as new collections. Exact label wording is
not prescribed; Arabic and English must identify the basis without relying on
color, an unexplained icon or the reader guessing from changed numbers.

A complete **immutable paid-sale document** requires its immutable paid amount,
all original tender parts, original collector/custody and linked original close,
and all applicable committed linked classification records through the declared
checkpoint. A complete document does not establish that its cash session or any
reporting period is
complete. The supplemental document fixtures explicitly stipulate full original
payment membership; a sale ID or one corrected payment alone cannot prove it.

A complete **closed-session breakdown** additionally requires verified membership
of every original collection in that session and the applicable linked records.
The frozen session arithmetic below applies only to those complete source sets.
A complete **period breakdown** additionally requires an explicit period/calendar
contract and verified membership of all qualifying sources. Neither complete
document sources nor a complete individual close prove whole-period coverage.
The period population, index and cutoff inputs remain unknown as listed below.

Sources may be paged, but an incomplete page or unverifiable source chain cannot
be represented as a complete reconciled result. Original information that is
independently complete and authorized may remain visible with its own scope and
checkpoint; do not silently narrow the requested scope to obtain a success claim.
Exact wire error names and checkpoint encodings are not invented by this design.

**Sources:** `OWNER-HISTORICAL-TENDER-REPORTS.md`, “Required behavior” and “Limits
of this decision”; original operational specification §§4.2/4.3/9; domain
blueprint §§4.6/4.7/4.9/6; company policies §§1/2/8. Acceptance references are
PAY-10, CASH-03/04/10, TAX-09, CFG-05/06 and REL-09/10. Exact mappings are in
`basis-sources-v2.json`.

## Execution requirements

Each case starts independently. L2 means actual local persistence with fresh
durable rereads; L3 means protected same-device and authenticated admitted LAN
read paths; L4 means application behavior; L5 means the specified fault/security
variants. Required reporting evidence uses those production paths rather than
arithmetic-only or mocked responses. N1/N2 cover local operation with WAN and
standby unavailable; N3 partitions client/master; N4 duplicates/reorders/loses
delivery; N5 covers restart/storage faults; N7 covers local policy activation.

Apply applicable Windows, macOS, Android, iPhone and iPad client/master roles.
Record actual platforms separately; unrun native/device checks remain unverified.
Required non-device production integration is #59, deferred device testing #63,
and owner acceptance #61. Central implementation and verification remain held.

Fixtures describe observable source facts and already valid committed
classification histories. They do not define new correction/reversal command
names, eligibility rules, posting calendars or an implementation algorithm. If
the public source contract cannot establish a required scope/cut, record that
case as an unresolved verification gap instead of inventing a binding.

Apply every version 1 `common_assertions` zero-effect assertion, plus version 2's
explicit zero new transfers, at each read, retry, denied request and classification
step. Verify original documents, financial/custody ledgers and stock independently.
Safe rejection audit evidence may append without being a money or stock effect.

## PCR-BASIS-00 — complete original cash document without a correction

**Sources:** owner required behavior; PAY-03/10, CASH-03, TAX-09; operations
§§4.1/4.2/9; blueprint §§4.6/4.7/4.9. **Layers/profiles:** L2/L3/L4,
N1/N2. **Fixture:** `PCR-BASIS-F-DOC-CASH4600-NO-CORRECTION`.

1. Select the explicitly complete immutable **4,600.00** retail paid-sale
   document. It has one original cash payment: received **5,000.00**, actual
   change **400.00**, net collection **4,600.00**. Its current declared cut has
   verified complete coverage with **0** applicable classification records.
2. Both required labeled document bases are cash **4,600.00**, card **0.00**,
   wallet **0.00**, total **4,600.00**. Original paid-sale count **1**, original
   collection count **1**, linked record count **0**. Do not subtract the 400.00
   change again, invent card change or omit the reconciled label because equal
   amounts currently make the two bases numerically identical.
3. The selected source ID, original collector/custody/attestation and current
   complete checkpoint are traceable. Verified absence of a correction is distinct
   from an unavailable latest-classification source. Missing, damaged or
   unsupported source information cannot be defaulted to this specified zero-record
   baseline. Original close expected **2,350.00**, count **2,360.00**, variance
   **+10.00** and all v1 figures remain unchanged. Apply common zero effects.

## PCR-BASIS-01 — complete historical cash source document

**Sources:** owner required behavior bullets 1–4; PAY-10, CASH-03/04/10, TAX-09;
operations §§4.2/4.3/9; blueprint §§4.6/4.7. **Layers/profiles:** L2/L3/L4,
N1/N2. **Fixture:** `PCR-BASIS-F-DOC-CASH10`, retaining `PCR-F-CASH10`.

1. Obtain the complete immutable 10.00 paid-sale source before its correction,
   then read the same document after the linked 10.00 card→cash correction is
   included at the actual committed checkpoint.
2. Original document breakdown: cash **0.00**, card **10.00**, wallet **0.00**,
   total **10.00**, one original collection. Reconciled document breakdown:
   cash **10.00**, card **0.00**, wallet **0.00**, total **10.00**. Before the
   correction, both breakdowns equal the original and linked record count is **0**;
   after it, the traceable linked record count is **1**. Both bases are required.
3. Scope identifies this paid-sale document, rather than claiming all session or
   period tenders. Preserve the original payment, sale, collecting session,
   collector, custody and cashier attestation. Identify the correction actor and
   later record independently; the actor received **0.00** new money.
4. Durably reread the frozen original close: expected **2,350.00**, count
   **2,360.00**, variance **+10.00**, original session classification cash
   **4,600.00**/card **4,000.00**, retained float **500.00**, safe transfer
   **1,860.00**, and unchanged ledger cut. The full close is not replaced by
   the document's 10.00 breakdown. Its original attestation/count are unchanged.
5. Where its authorized explanation is shown, **10.00 − 10.00 = 0.00** is an
   explanatory residual; submitted variance remains **+10.00**. Next-session
   opening/expected cash remains **500.00**, actual new collections **0.00**.
   Apply all common zero effects and both-basis UI label checks.

## PCR-BASIS-02 — complete split-tender document with fractional amounts

**Sources:** owner required behavior; PAY-01/03/10, TAX-09; operations §§4.1/4.2/9;
blueprint §4.6; quality plan §2 invariants 3/5/6. **Layers/profiles:** L2/L3/L4,
N1/N2. **Fixture:** `PCR-BASIS-F-DOC-SPLIT9999`, retaining `PCR-F-EXT2735`.

1. Verify the immutable **99.99** paid-sale document and complete original
   payment membership: two card parts **72.64** and **27.35**. Apply its linked
   **27.35** card→wallet classification record and reread both bases.
2. Original document: cash **0.00**, card **99.99**, wallet **0.00**, total
   **99.99**. Reconciled document: cash **0.00**, card **72.64**, wallet **27.35**,
   total **99.99**. Delta: cash **0.00**, card **−27.35**, wallet **+27.35**,
   sum **0.00**. Original collection count stays **2**; linked record count **1**.
3. The other original cash sale **125.50** and wallet sale **5.01** are outside
   this document scope. Their omission is not proof of a complete session report.
   The original close remains expected/count **625.50**, variance **0.00**;
   the next session remains opening/expected **100.00**, new collections **0.00**.
4. Preserve all original document/tender-part identities and original attestation.
   No new provider charge/refund, bank-approval claim, cash/change, refund due,
   sold quantity or stock effect exists. Both bases are mandatory even when the
   reconciled delta affects only external methods. Apply common zero effects.

## PCR-BASIS-03 — complete closed-session source sets are separate oracles

**Sources:** owner required behavior and limits; CASH-03/04/10, PAY-10, TAX-09;
operations §§4.2/4.3/9; blueprint §§4.7/4.9. **Layers/profiles:** L2/L3/L4,
N1/N2. **Fixtures:** version 1 `PCR-F-CASH10` and `PCR-F-EXT2735`, separately.

1. Establish full source membership for the requested original collecting
   session, complete applicable linked records, authorized original close and
   declared cut. Record how the public contract establishes this scope. Complete
   document-only sources are insufficient for this step.
2. Cash session: original cash **4,600.00**, card **4,000.00**, wallet **0.00**,
   total **8,600.00**; reconciled cash **4,610.00**, card **3,990.00**, wallet
   **0.00**, total **8,600.00**. Original collections **3**, sales **3**, one
   linked classification record. Preserve every original close figure in v1,
   including expected **2,350.00**, count **2,360.00**, variance **+10.00**.
3. External session: original cash **125.50**, card **99.99**, wallet **5.01**,
   total **230.50**; reconciled cash **125.50**, card **72.64**, wallet **32.36**,
   total **230.50**. Original collections **4**, sales **3**, one linked record;
   expected/count **625.50**, variance **0.00** remain unchanged.
4. These are source-complete session oracles, not newly chosen report-period
   allocation rules. If only the corrected sale is complete, PCR-BASIS-01/02 can
   be verified but this case remains unverified. Never relabel a document total
   as a complete session or period total. Apply common zero effects.

## PCR-BASIS-04 — sum comparisons conserve each explicitly verified scope

**Sources:** owner required behavior; PAY-03/10, TAX-09; operations §4.2;
quality plan §6. **Layers/profiles:** L2/L3/L4, N1/N2. **Fixture:**
`PCR-BASIS-F-COMPOSED`, with the two independently complete document sources.

1. Select exactly the two complete documents from PCR-BASIS-01/02, with both
   corrections included. Original: cash **0.00**, card **109.99**, wallet
   **0.00**, total **109.99**. Reconciled: cash **10.00**, card **72.64**,
   wallet **27.35**, total **109.99**. Original sales **2**, original payment
   parts **3**, linked records **2**. Do not report **219.98** as money collected
   by adding the two comparison totals.
2. In a separate variant, establish exactly the two complete session source
   sets from PCR-BASIS-03. Original: cash **4,725.50**, card **4,099.99**, wallet
   **5.01**, total **8,830.50**. Reconciled: cash **4,735.50**, card **4,062.64**,
   wallet **32.36**, total **8,830.50**. Delta: **+10.00/−37.35/+27.35**, total
   **0.00**; sales **6**, original collections **7**, linked records **2**.
3. Two original closes retain their individual original expected/count/variance;
   no reconciled tender figure substitutes for either physical count. This
   variant does not assign the sessions to a shared reporting period. If the
   requested source population is not established, do not claim this subtotal is
   complete. All new financial/stock/custody effects remain **0**.

## PCR-BASIS-05 — declared as-of cut and freshness govern applicable records

**Sources:** owner required behavior bullet 4 and limits; PAY-10, REL-03/04/09;
blueprint §§4.9/6; quality plan Q-RES-04/08/12/14. **Layers/profiles:**
L2/L3/L4/L5, N1/N2/N3/N4. **Fixture:** `PCR-BASIS-F-DOC-CASH10` and its cuts.

1. At the complete cut before the correction, both document breakdowns are
   **0.00/10.00/0.00**, total **10.00**, with **0** linked records. Capture
   that view and its actual source checkpoint. A complete historical view of
   that declared cut can be valid without including later records.
2. Commit the correction at the later cut and drop the update to this client.
   Its old numbers remain tied to the earlier cut; it cannot claim a complete
   current or later-cut reconciliation. Requested freshness and actual source
   coverage must remain distinguishable. A client-master partition grants no
   independent financial finalization or authority to claim a newer checkpoint.
3. On authenticated refresh to the complete later cut, original remains
   **0.00/10.00/0.00** and reconciled becomes **10.00/0.00/0.00**, total **10.00**,
   with exactly **1** linked record. No mixed-cut pair or duplicate adjustment
   may be presented as a complete result. Replay old notifications/cached data
   after that refresh: do not advertise them as a fresher source.
4. If explicit earlier-as-of reads are supported, verify step 1's exact earlier
   result with its actual earlier cut after the later commit. Do not infer cutoff
   membership from wall-clock time, file creation time, lexical checkpoint order
   or receipt of a notification. The wire as-of parameter and equal-boundary
   inclusion rule remain unresolved until their public contract is supplied.
5. Complete session scopes, when separately established, use the corresponding
   v1 before/after amounts; document freshness does not establish their coverage.
   Apply common zero effects throughout.

## PCR-BASIS-06 — subsequent valid classification findings retain the chain

**Sources:** owner required behavior; PAY-10, CASH-10, TAX-09; blueprint §4.6
prior-record references and §4.9; operations §§4.3/9. **Layers/profiles:**
L2/L3/L4/L5, N1/N2/N4. **Fixture:** `PCR-BASIS-F-DOC-CHAIN9999`.

1. Use the independent synthetic complete 99.99 document with unchanged card
   parts **72.64/27.35**. The valid committed source chain stipulates first
   card→wallet **27.35**, then a subsequent wallet→cash finding for that same
   **27.35** part. These are documentary findings, not two actual receipts.
2. At cut 0: original and reconciled **0.00/99.99/0.00**, total **99.99**,
   linked record count **0**. At cut 1: original unchanged, reconciled
   **0.00/72.64/27.35**, count **1**. At cut 2: original unchanged, reconciled
   **27.35/72.64/0.00**, count **2**. Every reconciled sum is **99.99**.
3. Keep both linked identities, their original payment/sale/close/custody links,
   prior-record relationship and separately attributed actors traceable. Do not
   apply the first correction twice, treat the second as a new original payment,
   or replace the original card attestation. The source chain's committed order
   is a supplied fact; no wall-clock or report-index ordering policy is assumed.
4. Only when complete session membership is independently established, its cut 2
   reconciled totals are cash **152.85**, card **72.64**, wallet **5.01**, total
   **230.50**; original **125.50/99.99/5.01** remains separate. Expected/count
   **625.50**, variance **0.00**, next-session expected **100.00** are unchanged.
   Apply common zero effects at each cut.

## PCR-BASIS-07 — reversing findings does not erase documentary history

**Sources:** owner required behavior; PAY-10, CASH-10, TAX-09; operations
§§4.3/9; blueprint §§4.6/4.9; quality plan §2 invariants 3/5.
**Layers/profiles:** L2/L3/L4/L5, N1/N2/N4/N5. **Fixture:** chain from
PCR-BASIS-06, with its already valid linked reversal records.

1. At cut 3, a linked cash→wallet **27.35** record reverses the second finding.
   Original remains **0.00/99.99/0.00**; reconciled is **0.00/72.64/27.35**,
   total **99.99**; traceable linked record count **3**.
2. At cut 4, a linked wallet→card **27.35** record reverses the first finding
   after step 1. Both breakdowns now equal **0.00/99.99/0.00**, total **99.99**,
   but traceable linked record count is **4**, not zero. Both basis labels and
   all four original/prior/reversal relationships remain available within grants.
3. Repeated report reads, duplicate/reordered notifications and restart cannot
   double a reversal, delete an earlier record or turn zero net classification
   delta into proof that no correction occurred. Original payment parts **2**,
   paid-sale count **1**, amount **99.99** and original actors remain unchanged.
4. For an independently complete session, cut 3 matches **125.50/72.64/32.36**;
   cut 4 matches the original **125.50/99.99/5.01**, total **230.50**. Every
   original closing and next-session figure remains unchanged. Apply all common
   zero effects. These cases do not choose a general reversal-admission policy.

## PCR-BASIS-08 — incomplete sources cannot satisfy a broader reconciliation

**Sources:** owner required behavior bullet 4 and limits; TAX-09, REL-09/10;
blueprint §§4.6/4.9/6; quality plan Q-RES-08/09/14, §2 invariants 3/5/11.
**Layers/profiles:** L2/L3/L4/L5, N1/N2/N3/N4/N5. **Fixtures:**
`incomplete_source_variants` in `basis-fixtures-v2.json`; reset each variant.

1. Request each fixture's stated scope/cut. Independently establish the missing
   or unverifiable source: an original payment part; required original payment
   or close; unsupported/damaged original; unverifiable latest classification;
   predecessor finding; reversal target; required page; unresolved commit/tail;
   or sources outside the complete corrected document but inside the requested
   session. Do not repair it with guessed values, zero defaults or a repeated
   original charge. Test each stated variant.
2. Expected for the incomplete requested reconciliation: **0 complete reconciled
   breakdowns/success claims** for that scope and cut, an explicit coverage or
   verification gap, and no fabricated authoritative total. A report may refuse
   or expose an explicitly incomplete partial view; neither is a passing complete
   reconciliation. Original complete information remains separately qualified.
   A missing/unsupported/damaged original, close or latest-classification source
   is unavailable, not an empty report, a zero tender amount or a silently
   omitted correction. A stale cached result cannot repair that source evidence.
   A mismatched selected sale ID, tender membership summing to **99.98** against
   immutable **99.99**, or a **27.36** correction against a **27.35** source part
   is also unavailable for complete reconciliation; preserve the original facts
   and do not round, fill or borrow from another part to obtain success.
3. When the split document is fully complete but unrelated session sources are
   missing, its **0.00/99.99/0.00** original and **0.00/72.64/27.35** reconciled
   document totals can be complete for **99.99**. Complete-session claims remain
   **0**; neither **99.99** nor a guessed **230.50** proves session coverage.
   A missing period population contract likewise yields **0** complete-period
   claims even if documents and individual sessions are complete.
4. A source only complete at an older cut may show that actual older cut honestly;
   it cannot satisfy a request for a complete newer cut without the missing tail.
   A dangling or wrong-scope link must not expose protected related IDs or fields.
   Private-canary occurrences in denied or summary-only surfaces remain **0**.
5. Rejections, partial views and attempts to fetch missing sources have **0** new
   collections, refunds, transfers, sales or stock effects; original close/count/
   expected/variance and any already committed documentary records remain intact.

## PCR-BASIS-09 — current Master grants apply to both bases and source links

**Sources:** owner required behavior bullet 4; OWN-02/03/07, TAX-07, CFG-03/05/06;
company policies §§1/2; blueprint §6; quality plan Q-SEC-01/03/04/06/08,
Q-NAV-06/07. **Layers/profiles:** L2/L3/L4/L5, N1/N2/N7. **Fixtures:**
version 1 authorization facts and both supplemental document fixtures.

1. The granted reconciliation reader sees both required document bases, their
   actual cut and authorized linked summary. Populate every v1 private canary in
   its stated source field. Serialized reports, drilldowns, updates, safe errors,
   cached views and ordinary sharing contain **0** denied private-canary values.
   A second basis cannot become a route around original-field redaction.
2. Pending policy 2 is visibly pending; currently activated policy 1 remains
   local authority. After local policy 2 activates its report revocation, direct
   requery, both-basis drilldown, old cursor, subscription, captured link and
   cached/restored route provide **0** newly protected frames/amounts or private
   canaries. Stale client grants cannot authorize either basis.
3. Reset and independently expire/revoke the session, disable the account, retire
   the device, switch users, or supply the v1 unauthenticated/kitchen/wrong-branch/
   company/organization variants. No protected historical document/session view,
   linked identity or identifying error is delivered without its current grant.
   The next cashier's own authorized session remains **500.00** or **100.00**
   expected/opening, with **0.00** new collections; it grants no historical scope.
4. Previously committed records retain their original attribution. Business
   effects of read denial/revocation are **0**. Both basis labels, scope and source
   checkpoint must apply only to authorized data. Apply common zero effects.

## PCR-BASIS-10 — export is separately authorized and preserves scope/cut

**Sources:** owner required behavior bullet 4; CFG-06, TAX-07/09; company
policies §§1/2; blueprint §§4.9/6; quality plan Q-SEC-06/08.
**Layers/profiles:** L2/L3/L4/L5, N1/N2/N7. **Fixture:** v1 reader plus
`supplemental_export_authorization` (a separate explicitly granted synthetic user).

1. The v1 summary reader has no export/bulk grant. Direct or UI requests to export
   original, reconciled or combined views deliver **0** protected export payloads
   and **0** private canaries. Knowing a report/correction ID or reading the first
   basis never supplies an export grant.
2. The separately granted document-scope exporter receives only those complete
   authorized document sources, one explicitly selected document per request,
   with original/reconciled labels, exact PCR-BASIS-
   00/01/02/14 amounts and actual source cut. Export does not imply complete session/
   period coverage or private payment-evidence access. Recheck current Master
   grants for related records before serialization.
3. After independent local activation removes only this user's export grant,
   fresh read access retains its explicitly granted document bases, while new
   exports deliver **0** protected payloads. Session/account/device revocation
   prevents both new reads and exports. An already delivered authorized export
   is preserved evidence; do not claim it was remotely made unreadable.
4. Export and denied export create **0** collections, refunds, transfers, sales
   or stock effects; they do not change counts, attestation or documentary chains.

## PCR-BASIS-11 — delivery, restart and restore retain basis and coverage

**Sources:** owner required behavior; PAY-10, REL-01/02/03/04/09/10;
blueprint §§4.9/6; quality plan Q-RES-02/04/08/09/14.
**Layers/profiles:** L2/L3/L4/L5, N1/N2/N3/N4/N5. **Fixtures:** cash document,
split document and independent chain; reset for each schedule.

1. With WAN and standby unavailable, current local reports at complete committed
   cuts provide both bases and the exact applicable amounts. Local source
   completeness and pending remote synchronization are distinguished; no central
   acknowledgement or provider call gates the local read.
2. Drop/duplicate/reorder responses, pages and update notifications; retry reads,
   reconnect and restart with fresh authentication. Exactly one set of applicable
   source identities is counted: **1** cash/split correction, or **4** chain
   records at cut 4. No duplicated original tender part, correction or reversal.
   An incomplete or mixed-cut page sequence cannot claim a complete result.
3. For supported local backup/restore, a complete cash after-cut restores original
   document **0.00/10.00/0.00**, reconciled **10.00/0.00/0.00**, total **10.00**,
   linked count **1**, with unchanged close and original actors. A complete chain
   cut 4 restores both **0.00/99.99/0.00**, linked count **4**.
4. A cash before-cut backup restores its actual earlier **0** linked records and
   both **0.00/10.00/0.00** breakdowns, with explicit missing-later-tail coverage
   relative to a current request. A partial/unverified copy fails complete-source
   acceptance. Restore does not resurrect old bearer sessions or rerun original
   payments. Unsupported/unrun restore variants remain verification gaps.
5. Original cash-close arithmetic, current custody, money and stock are durably
   reread independently. Apply common zero effects; recovery/read success alone
   is not proof of complete current source coverage.

## PCR-BASIS-13 — selected document persists through view/export/recovery

**Sources:** owner required behavior and limits; OWNER-DIRECTIVE.md mandatory
duplicate/lost-response/restart and current-permission coverage; PAY-10,
REL-04, CFG-05/06; blueprint §§4.6/4.9/6; quality plan Q-RES-02,
Q-SEC-06/08. **Layers/profiles:** L2/L3/L4/L5, N1/N2/N4/N5/N7.
**Fixtures:** the cash and split documents, with independent export authorization.

1. Explicitly select document A, the corrected **10.00** cash source. View reports
   that exact sale ID and its complete actual cut: original **0.00/10.00/0.00**,
   reconciled **10.00/0.00/0.00**, each total **10.00**. Document B, the split
   **99.99** source, remains available only when explicitly selected separately.
2. A fresh export of selected A rechecks current grants and complete sources at
   its actual current cut. It retains A's exact source ID, both labels and the
   applicable A amounts; it cannot silently choose B, omit A, scan another scope
   or export an earlier cached cut as current. If current sources or grants are
   unavailable, no complete fresh export is delivered.
   In an independent schedule, capture A before the correction (both bases
   **0.00/10.00/0.00**), commit the correction, then fresh-export selected A.
   Its original is **0.00/10.00/0.00**, reconciled **10.00/0.00/0.00**, each
   total **10.00**, at the actual complete after-cut. Cached before-cut amounts
   cannot substitute for the fresh export.
3. Complete an authorized A export, then lose its response. Change the visible
   selection to B, restart and authenticate afresh, and recover the original A
   export by its original stable identity. With current A recovery grants, its
   recovered source ID, original exported checkpoint and exported basis amounts
   still match A's original completed export. Recovery does not make a new B
   export or silently refresh an immutable A export to a different cut.
4. Changed selected document B under the same original export identity is not
   the original request: reject identity conflict with **0** protected B payloads
   from that recovery. Repeated recovery of the original request preserves the
   same A result. An explicit fresh B request, with current grants and complete
   sources, produces only B's **0.00/99.99/0.00** original and
   **0.00/72.64/27.35** reconciled breakdowns, each total **99.99**.
5. Repeat VIEW, fresh EXPORT and original export recovery after active report/
   export revocation, expired/revoked session, disabled account and retired device.
   No stale grant, cached source or previously completed operation authorizes
   new protected disclosure. Protected payload/frame and private-canary counts
   are **0** for denied operations. Preserve the original already committed
   export/source identities and all business data; apply common zero effects.

## PCR-BASIS-14 — genuine zero payable is distinct from an absent source

**Sources:** owner required behavior; blueprint §4.6 `Sale` paid coverage or
authorized zero payable and §4.9 immutable source; operations §§4.2/4.3;
TAX-09; quality plan §2 invariants 3/5. **Layers/profiles:** L2/L3/L4/L5,
N1/N2/N4/N5. **Fixture:** `PCR-BASIS-F-DOC-ZERO-PRESENT`, separate from v1.

1. Select the genuine present immutable retail paid-sale document with an
   authorized full discount: original line amount **10.00**, discount **10.00**,
   tax/charges **0.00**, posted payable/paid total **0.00**, original sale count
   **1**. Its complete original payment membership is explicitly empty (**0**
   payment parts), with a verified **0** applicable classification records at
   its actual complete current source cut.
2. Original and reconciled bases are both present and clearly labeled, each with
   **0** tender classification entries and total **0.00**. The exact selected
   sale ID and real original snapshot/close remain traceable. No fictional
   zero-value payment record, correction, provider approval or collection is
   invented to make the empty classification look nonempty.
3. Original close opening/expected/count remain **100.00**, variance **0.00**,
   retained float **100.00**, safe transfer **0.00**. Original stock issue **1**
   unit at cost **2.00** and remaining stock **9** units/value **18.00** remain
   unchanged; zero customer payable did not erase original fulfilled cost.
4. Independently reset with the selected original absent, unsupported, damaged,
   or with its empty payment membership/latest-classification coverage unverified.
   Expected: unavailable source and **0** complete document reconciliation claims;
   no successful synthetic empty/zero replacement. These are distinct from
   steps 1–2's affirmative complete, present zero-payable document.
5. Fresh view/export and permitted original export recovery preserve the selected
   zero-payable document and current grants under the same rules as PCR-BASIS-
   09/10/13. Apply common zero effects; previously issued stock, original close
   and original authorized discount remain preserved.

## PCR-BASIS-12 — unresolved period/index/cutoff inputs remain explicit

**Sources:** owner “Limits of this decision”; operations §4; blueprint §§4.7/4.9/6;
quality plan Q-RES-12/14. **Layers:** L2/L3/L4 when a contract is supplied.
**Fixture:** `unresolved_inputs`; status **UNKNOWN INPUT / NOT RUN**.

| Stable input ID | Still required for whole-period acceptance |
| --- | --- |
| PCR-BASIS-INPUT-01 | Public report population/source-membership contract: qualifying original documents/collections/sessions and how their completeness is established. |
| PCR-BASIS-INPUT-02 | Public period/calendar/timezone/cutoff contract and equal-endpoint inclusion, including changed settings. The existing v1 04:00 Cairo example remains fixture-specific. |
| PCR-BASIS-INPUT-03 | Public report index/ordering and as-of checkpoint contract, including how complete source-chain membership is verified. No identifier sort or wall-clock ordering is assumed. |
| PCR-BASIS-INPUT-04 | Any posting/adjustment-period allocation contract beyond the approved original/reconciled historical presentation. No new posting date or legal mapping is selected. |

Preserve v1 cash timestamps: original payment **2026-11-03 03:59:58 +02:00**,
submitted close **03:59:59**, next opening **04:00:00**, correction **04:00:01**;
its source business day **2026-11-02**, correction posting business day
**2026-11-03**, and actual/tax date **2026-11-03** remain original fixture facts.
These do not define another store's calendar or a new report's boundary rule.

Expected now: the mandatory two-view basis is frozen; unresolved inputs remain
**UNKNOWN**, complete whole-period acceptance remains **UNVERIFIED**, and there
is **0** evidence of a passing period test. Once a behavior-only contract resolves
an input, preserve this supplement and derive separately versioned exact boundary
and population cases before execution. Defect-return and partial-delivery policy
are outside this decision and are not chosen here.

## Completion record

For each executed variant record case/version, tested revision, actual platform/
role, authenticated grants and activated policy, requested scope/cut, observed
complete source membership, actual checkpoint/freshness, original and reconciled
amounts, linked identities, durable original-document/ledger/stock observations,
result and remaining gaps. Keep document, session and period results separate.
All fifteen cases are **NOT RUN**; JSON/arithmetic checks of this specification are
not application verification. Frozen expectations cannot be weakened while wiring.
