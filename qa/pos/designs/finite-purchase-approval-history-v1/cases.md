# Frozen cases — finite purchase approval history 1.0.0

Every case and listed variant is **NOT RUN**. Reset the synthetic fixture for each independent variant. `A0`, `M0` and `M1` are the observable assertions in [README.md](README.md); fixture values are in [fixtures.json](fixtures.json). Logical handles bind to genuine production originals and actual positive storage heads at fixture creation. They cannot be replaced with domain counters or accepting placeholders.

Citations: **F** = finite-purchase-approval-history.md, Required behavior bullets 1–6 and concluding compatibility paragraph; **M** = captured-invoice-matching.md, named headings; **P** = original POS_PURCHASING_AND_RECEIVING_DESIGN.md, numbered sections; **A** = original POS_ACCEPTANCE_SCENARIOS.md, scenario ID; **Q** = original POS_TEST_AND_QUALITY_PLAN.md, section or gate. Full source paths and hashes are frozen in the manifest.

| ID | Requirement mapping | Required layers |
| --- | --- | --- |
| FPH-001 | F bullets 1–2, 5; P §§2–3, 9; A PUR-04, REL-04 | L1, L2, L3, L5 |
| FPH-002 | F bullets 1–3; Q §6, Q-RES-12 | L1, L2, L5 |
| FPH-003 | F bullets 1–3; A REL-04, REL-10; Q Q-DB-03–04 | L1, L2, L5 |
| FPH-004 | F bullets 2–3, compatibility; A REL-08; Q Q-DB-02, Q-DB-06, Q-DB-08 | L0, L1, L2, L3 |
| FPH-005 | F bullets 2–3; P §§2–4; A CFG-02, PUR-10; Q Q-DB-10 | L1, L2, L3 |
| FPH-006 | F bullets 2, 5–6; M Authority and immutable sources; A CFG-02, CFG-05, CFG-08 | L1, L2, L3, L5 |
| FPH-007 | F bullets 3–5, compatibility; M Requests and results; A REL-04, REL-08; Q Q-DB-02, Q-DB-08, Q-RES-13 | L0, L2, L3, L5 |
| FPH-008 | F bullets 5–6; M Requests and results / Recognition display and settlement are different; P §§4–5; A PUR-03, PUR-07 | L1, L2, L3, L4 |
| FPH-009 | F bullet 6; M Authority and immutable sources / Requests and results; P §§3–5; A PUR-04, PUR-06, PUR-07, CAT-02 | L1, L2, L3 |
| FPH-010 | F bullets 3, 6; M Requests and results; A PUR-16; Q Q-RES-09 | L2, L3, L4 |
| FPH-011 | F bullet 6; M Authority and immutable sources / Requests and results; A PUR-04, REL-04; Q Q-RES-01–02 | L2, L3, L5 |
| FPH-012 | F bullets 1–3, 6; M Requests and results; P §9; A PUR-16, REL-10; Q Q-DB-03–04, Q-DB-06, Q-RES-09 | L2, L3, L5 |
| FPH-013 | F bullets 5–6; M Authority and immutable sources / Recognition display and settlement are different; P §§1–2, 5; A PUR-01, PUR-02, CFG-06 | L2, L3, L4 |

## FPH-001 — genuine original approval and later qualification

Create the original approval through the real protected production path using `order`, `approval_request`, active delegated authority and temporal variants `T-MID`, `T-START` and `T-LAST`. Retain the native evidence and original approval result; restart the same installation and load it both before the end and at `read_after_restart_ms` after the end. In N0/N1/N2, the exact original history qualifies. The approver, operation, semantic request, approved 24-unit terms, original deadline, result/version and original fulfillment remain unchanged. Apply A0. Mere passage of the end timestamp must not make this original matching source unavailable.

## FPH-002 — separate strict temporal predicates

Run every temporal row in `temporal_variants`. `T-BEFORE`, `T-EVAL-END` and `T-EVAL-LATE` cannot produce a successful new original approval. Evaluation at `validFrom` succeeds when the actual final fact is valid. Evaluation and final decision immediately below `validUntil` succeed. `T-FINAL-END` and `T-FINAL-LATE` fail despite valid early evaluation/preparation: no qualifying finite history or false success may be established. Apply A0.

Supporting predicate checks may supply independently fixed facts; native cases must observe the actual original action and actual retained final fact. A client-supplied timestamp cannot dictate that fact. Loading a known final decision at/after the original end while lookup time is earlier than the end still cannot qualify it. Loading a valid original while lookup time is much later preserves its historical qualification, subject to the existing current checks.

## FPH-003 — preparation and later completion do not replace final evidence

For `T-PREP-ONLY`, early evaluation/preparation and an audit timestamp at end minus 1 ms coexist with no required native final fact. History remains unavailable; A0 holds. For `T-DELAYED-COMPLETION`, the genuine final decision is end minus 1 ms, while durable completion and response are observed 5,000 and 10,000 ms after the end. With otherwise valid authority/sources, successful durable completion and the retained genuine fact, these later completion/response times alone cannot disqualify the original; restart/lookup recovers that original and permits its historical matching use. This asserts no disk-flush or delivery deadline. The native observation must distinguish the final decision from preparation, storage completion and response timestamps.

## FPH-004 — absent, corrupt and old finite evidence

Apply each `evidence_variants` entry to the original-history qualification boundary. Correct identifiers and an early scalar timestamp do not repair absent authentication, a missing final fact, wrong-key evidence, malformed/truncated history or a decoded order without its native authority. Old finite history lacking the fact remains unavailable; no new fact is generated, no accepting migration/default appears, and the retained original approval result stays unchanged. Apply A0. In matching, a finite source lacking qualified history follows FPH-010; native corruption remains uncertainty rather than an invented business refusal.

## FPH-005 — exact original bindings

Apply each `binding_variants` comparison independently with otherwise valid baseline facts. An installation/operation/request/terms/deadline mismatch cannot qualify the target original, even when both timestamps are early and the foreign evidence genuinely authenticates its own source. An end extended by 1 ms cannot replace the original end. Original supplier, branch, SKU/variant, quantity, unit conversion, cost, tax and validity remain fixed. Apply A0 and M0.

Native positives require actual valid evidence. Native negatives use authentic distinct originals where applicable or documented corruption of actual native material. Never assume an API can mint an authenticated arbitrary envelope. The foreign-installation case mismatches the expected **original** installation; it defines no new authorized-master-replacement policy.

## FPH-006 — current authority and unchanged source checks

With genuine qualified history, independently disable the current employee/session/device/writer, activate an explicit deny, or remove required current matching authority. For matching, an absent ceiling is not unlimited; the `C22` claim requires 55,000 minor units even for the first 12-unit/30,000 increment. `C24` requires its whole 60,000 claim even for a 22-unit/55,000 increment. Exact-limit authority passes; limit minus 1, missing limit, wrong original actor or wrong branch fails. Explicit company no-ceiling policy retains its documented behavior.

Change an original approval request, approved terms or selected source after a quote; the final action rechecks the actual current heads and source associations. History grants no permission and reserves no quantity. Apply A0/M0 to refused work; an independently authorized recovery projection retains the original actors and results. Test N7 activated changes and a revocation/commit race: either the permitted matching increment commits before revocation or no increment commits. No post-revocation fresh authority is inherited from history.

## FPH-007 — non-expiring and original-result compatibility

A genuine non-expiring original with no finite-deadline record retains its existing qualified behavior and permits otherwise eligible exact matching. Its foreign/corrupt/mismatched or unauthorized variants still fail the existing checks. No new finite fact is required.

For a qualified finite original and an old finite original without the new fact, retain the respective original successful approval results, actor, IDs, serialized versions and content across supported reload/upgrade paths. Qualification never rewrites either result. After a matching commit and lost response/restart, authorized lookup returns the original `purchasing.captured_invoice_matched_recognized` result, original full-claim financial requirement and source associations; it does not re-prepare or adopt another actor. Missing qualification for fresh work cannot turn an already retained original into a different terminal result. Every supported historical-format execution remains NOT RUN until its real format/version is identified.

## FPH-008 — finite history enables exact goods recognition

At `read_after_restart_ms`, match `C22`'s 22 units to the already posted accepted valued receipt using genuine qualified finite order history and all other current sources/authority. Expect `purchasing.captured_invoice_matched_recognized`, recognized net 55,000, tax 0, payable 55,000, unmatched claim 0, billed/matched quantity 22 and remaining accepted matching capacity 0. Capture remains `UNMATCHED_UNAPPROVED`; overlay is `MATCHED_RECOGNIZED`. With no charges/credits/payments, remaining due is 55,000 and settlement-eligible projection is true; no payment permission or money movement follows. Apply M1 and `physical_snapshot` exactly.

Reset and match 12 units, then a distinct eligible increment of 10. Intermediate recognized payable/due is 30,000, unmatched claim 25,000, remaining capacity 10, overlay `PARTIALLY_MATCHED_RECOGNIZED` and settlement-eligible false. Final values are the same as the one-step 22-unit match, using one invoice/payable and two distinct match identities.

Reset to `C24`. Match the eligible 22 units only: recognized payable/due 55,000, unmatched claim 5,000, two raw units unmatched, overlay `PARTIALLY_MATCHED_RECOGNIZED`, settlement-eligible false. Excess invoice quantity does not prevent that exact bounded part from matching. It does not produce another receipt, silent PO expansion or a payable for the two damaged units.

## FPH-009 — finite qualification preserves exact-goods gates

Use `matching_variants`. Selecting 23 units against 22 accepted units, damaged-held units, another SKU/lot/receipt line, altered historical conversion, price/tax variance or a foreign allocation cannot succeed merely because finite history qualifies. The original actual claim remains retained. An original document mismatch follows its existing `purchasing.original_revision_conflict` or `purchasing.original_association_mismatch` contract; a consistently missing original follows `purchasing.original_required`. A missing source or corrupt history follows the existing unavailability/uncertainty boundary.

Supply absent, non-positive, stale or domain-counter expected revisions in place of the required exact positive storage heads; they cannot bypass final validation. Initial progress/receipt-billing/payable absence is represented by null; after first acquisition, reusing null cannot overwrite an existing head. Apply M0 to every failed request. This case invents no variance, substitution or alternative acceptance policy.

## FPH-010 — unavailable history remains a recoverable source gap

For an intact `C22` original claim and receipt, provide finite order history with no required final fact, a mismatched original binding or a final decision at/after its end. Matching defers as `SOURCE_UNAVAILABLE`; no terminal business decision is retained. Retry after restarting with the same unavailable source adds nothing and preserves the captured original, raw claim and pending request. Corrupt/malformed native history or response remains uncertainty, with no invented `purchasing.original_required` refusal for an otherwise intact original. Apply M0. A later genuinely qualified source may resume the same still-uncommitted request under current authority; absence does not permanently cache a fabricated business outcome.

## FPH-011 — once-only recognition, retry and concurrency

Commit the `C22` 22-unit match; drop its reply, restart after expiry and retry the same operation/payload. Recover the exact original match result: total matched/billed 22, payable/due 55,000, one payable and no new effects. Same operation with changed quantity, source or actor cannot be adopted or apply another increment.

Race two distinct eligible 22-unit match requests against the same remaining 22-unit claim/accepted capacity. The aggregate is exactly one 22-unit/55,000 recognition, regardless of the permitted loser/recovery envelope; no second match increment or payable is created. Repeat with two partial candidates each requesting 12 units: no serial order can commit both against 22 remaining units; one 12-unit/30,000 increment leaves 10 units and 25,000 unmatched. The loser needs a new eligible bounded request and fresh heads. Use reproducible N4 schedules and independent ledger reads.

## FPH-012 — durability faults at the real boundaries

Kill after a successful original approval commit but before its reply; qualified history and the exact original result must survive restart after the end. Kill/fail storage before a required final fact is durably available: preparation/audit/scalars cannot manufacture a qualified finite source. If the original commit outcome is uncertain, preserve that uncertainty and retained evidence; do not claim original success or create receipt/money effects.

For matching, inject N5 failure at a known pre-commit boundary, at an uncertain commit boundary, and after commit/before response. A known pre-commit failure leaves `R0` and no success. An uncertain commit recovers either `R0` or the whole genuinely committed `R22`; reads must never expose a partial match/progress/billing/payable/result/audit/outbox set. After a committed increment, retry yields exactly 22/55,000 once. All paths preserve `physical_snapshot`, original capture and pending/retained identities. Use actual native persistence and production storage; process termination is distinct from physical power-loss evidence in L6.

## FPH-013 — source quote and history grant no new business authority

The actual version-2 source quote requires current `PURCHASING_READ`, `INVENTORY_QUANTITY_READ` and `INVENTORY_COST_READ` PERFORM grants. With all three, an exact qualified finite source is quotable; removing any one fails access. Quote does not reserve or recognize units, create payable or move money. Matching still separately requires `PURCHASING_INVOICE_MATCH_RECOGNIZE / PERFORM` against the whole immutable claim.

After qualification or a settlement-eligible matching projection, attempt new receiving or cash payment using only that historical qualification/projection and no independent current action authority. It cannot grant either action. Preserve the one receipt, 22 sellable units, 2 damaged-held units, 60,000 original PO commitment, recognized payable as applicable, 100,000 physical cash and original validity window. In N3 an isolated client cannot finalize matching from cached history. The actual UI preserves capture status and shows the numeric recognized/unmatched overlay; cost redaction may omit money but cannot alter raw quantities or completion.
