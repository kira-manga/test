# Frozen cases v1

All cases are `NOT RUN`. Fixtures are in `fixtures.json`; source IDs resolve in
`README.md`. Each numbered case includes all its listed variants. An executor
must preserve these expectations and identify construction gaps before execution.

For every L2/L3 case apply the fresh before/after ledger and source-history checks
in README. Unless explicitly allowed, all stock, valuation, reservations,
quarantine, original sale/tender/cash, entitlement, refund and customer-balance
effects are exactly zero. Pending is not eligible, accepted, paid or restocked.
Do not invent a machine result code where the cited contract defines only behavior.

## RFSP-01 — Original promise bytes and descriptor binding

**Layers:** L0/L1 value; genuine capture separately requires L2/L3 (G1).
**Sources:** PROM ordered members/extension/digest; BP §§2.1, 10; POL §5;
AC/TR RET-09/13. **Fixtures:** `F-PROMISE`.

Serialize the literal-only and extended promises and descriptors. Assert exact
compact UTF-8 JSON, member order, literal English/Arabic text and the independently
calculated digests in the fixture. Hash exactly the public prefix plus one LF
and canonical original promise JSON. Absent day fields append no nulls and remain
unknown; do not parse the literal “30 days” into an authored period. Specified days
copy from the same bound original. Validate minima 14/30, paired defect fields,
resolution 1–7 and day upper bound 2147483647; reject the listed invalid variants.

A syntactically valid 64-character digest is insufficient trust. A descriptor
whose policy ID/revision/category/days or digest differs from its original is not
a complete source. Neither a correct computed digest nor model round-trip asserts
native signature, original sale capture, eligibility or a durable history result.

## RFSP-02 — Omitted entitlement is request information

**Layers:** L0/L1 wire; transaction effects in RFSP-08/09.
**Sources:** MR Request and compatibility; BP §2.1.
**Fixtures:** `F-QUALIFY-WIRE`.

Decode/re-encode the exact omitted and supplied-revision bodies. Omission retains
no entitlement expectation; supplied `"0"` is an actual zero expectation. Preserve
`"9223372036854775807"` exactly. Assert all revisions are canonical decimal JSON
strings and refuse explicit null, numeric tokens, noncanonical revision strings,
overflow and the listed field/order/type deviations. Preserve old supplied-form
bytes and operation identities. A codec pass proves no absence, entitlement,
current authorization or mixed-version compatibility. An old Master may fail
closed on the newly omitted form without business effects.

## RFSP-03 — Genuine paid originals and complete observation history

**Layers:** L1 source validation; L2/L3 genuine producer integration (G1).
**Sources:** REC Public write/Protected read/Success; BP §§3, 4.4, 4.6;
POL §5; AC/TR RET-01/09/11/13. **Fixtures:** `F-SALE`, `F-RECEIPT`.

Through the production retail workflow establish the paid same-branch original
with two exact 1 EA portions, immutable 5000-minor EGP allocations and original
promise revision 5. Before observations, its verified original and proved head
absence read as `NotRecorded(original)` and observed head revision 0. Record the
two pinned counter observations in order at expected head revisions 0 and 1.
Read the head and each exact immutable event under authorized RETURN_LOOKUP.

Assert head revision 2, event count 2, recorded total 2 EA, exact original sold
quantities 1/1, original collector/Finalize provenance, original observed timestamps
and separate Master commit timestamps. Each head/event must close to its genuine
original operation and durable result/audit/outbox. Observation success changes no
financial, stock or entitlement value: `F-SALE` sentinels remain exact. Staff
attestation is shown as recorded evidence; it does not prove a physical act by the
database, select a legal deadline or grant return qualification.

## RFSP-04 — Proved no observation differs from unavailable evidence

**Layers:** L1 source validation; L2/L3 protected reads and damaged-state variants.
**Sources:** REC Public write/Protected read; MR Authoritative outcome;
ACT Atomic persistence; OPS §8.1; Q Q-DB-02/06.
**Fixtures:** `F-SOURCE-DAMAGE` receipt variants.

For a verified original with no head, events or contradictory claims, require the
explicit no-observation result. Repeat with a missing/partial/corrupt/unsupported
original, orphan head, orphan event, missing latest event, wrong retained producer
or head/event totals that contradict original quantities. Every contradictory or
unavailable variant must fail/return unavailable, never `NotRecorded(original)`,
revision-0 permission, a zero/completed fallback or proved receipt absence.

A missing head describes this producer only; it is not proof of non-delivery.
A failed/denied lookup likewise cannot establish original-sale-receipt absence.
Read failures disclose no unauthorized facts, recreate nothing, truncate nothing
and leave the case and earlier sources/business effects unchanged.

## RFSP-05 — Exact portions, quantities and dates stay joined

**Layers:** L1 source validation; L2/L3 receipt commands/history.
**Sources:** REC Public write/Required verification; OW rules 3–4; BP §§2.1, 4.4;
AC/TR RET-11/13. **Fixtures:** `F-SALE`, `F-RECEIPT`, `F-MULTI-DATE`.

Refuse unknown/duplicate/mismatched original portions, wrong unit or precision,
zero/negative/excess quantity and checked overflow. In the two-portion fixture
cumulative observation above each original 1 EA is refused without another event
or any business effect. Missing or mismatched portion identity cannot be repaired
by a whole-sale “received” flag or a plausible total.

For complete observations on 20 and 25 October preserve each original portion's
date, quantity and zone independently. The 2 EA aggregate does not authorize using
25 October as the receipt date for both portions. A mixed/ambiguous partial-return
allocation stays pending until the applicable policy/allocation is approved; no
positive eligibility or deadline is invented. Preserve every prior event even
when a subsequent observation is refused or capacity is exhausted (32 requested
portions, 256 original portions, 64 events, 8 KiB request, 64 KiB aggregate limits).

## RFSP-06 — Original sale and promise survive current changes

**Layers:** L1 source validation; L2/L3 original-history reads (G1).
**Sources:** PROM digest binding; REC immutable originals; POL §§4–5;
OPS §8.1; BP §§3, 4.6, 10; AC/TR RET-01/02/09/13.
**Fixtures:** `F-SALE`, `F-PROMISE`, `F-SOURCE-DAMAGE` original variants.

After capture, activate a different current price/policy revision and later consume
one original entitlement portion through a separately genuine authorized workflow
when constructible. The original 5000/5000 paid allocations, total 10000, sold
1/1 quantities, receipt events and promised 30-day terms remain immutable and
readable under current authorized documentary access. Remaining 1 EA/5000 minor
cannot rewrite original sold 2 EA/10000 minor or reconstruct an observation date.

Refuse original references that join another sale/portion, selling branch/company,
promise policy/revision/category or bytes; UUID/digest syntax alone is insufficient.
Another branch cannot create or consume that original entitlement. Preserve the
selling-branch boundary and show the permitted selling-branch guidance. A current
14-day policy cannot silently replace the original 30-day promise. This case does
not itself assert a positive refund or qualification constructor (G1/G3).

## RFSP-07 — Rights absence, genuine history and unknown trust

**Layers:** L1 model/source validation; L2/L3 genuine native/Master/SQLite/RPC.
**Sources:** PUB Published definition/Authority; ACT Commands/Atomic persistence/
read results; BP §§2.1–2.2; AC/TR RET-01/09/13, CFG-05/06.
**Fixtures:** `F-RIGHTS`, `F-SOURCE-DAMAGE` activation variants.

Only a genuinely missing active pointer with no contradictory claims returns
`ABSENT`, activation null. An authorized first genuinely signed activation uses
expected active revision `"0"`, company revision `"0"`, then active storage revision
`"1"` and immutable materialization generation `"1"`. A replacement uses actual
active revision `"1"`, same policy ID and company revision `"1"`, becoming active
revision `"2"`. Historical publication 1 remains readable as `PUBLISHED` after
replacement; it need not equal the current pointer. Retain exact source URI/access
date, signed bytes, company/reference/key tuple and original activation producer.

Malformed/partial/producerless/wrong-scope/mismatched source or contradictory
pointer/claims is `SOURCE_UNAVAILABLE`, activation null, never initial absence.
Correct signature syntax or a bare source reference grants no trust. Tampered,
unknown-key/wrong-company or negative/unknown native trust cannot activate; the
documented unavailable hold cannot fabricate a durable signature refusal (G4).
Activation and `PUBLISHED` are documentary only, with no sale/promise, stock,
money, entitlement or eligibility effect. Stale CAS, version gaps, reused
publication IDs and changed duplicates preserve the earlier activation.

## RFSP-08 — Bound case plus genuinely absent original stays pending

**Layers:** L1 source/transition checks; L2/L3 real Master transaction (G2).
**Sources:** MR Authoritative outcome/Shared behavior; POL §5; OPS §8.1;
AC/TR RET-10/11; Q Q-DB-03. **Fixtures:** `F-CASE` absent-original recipe,
`F-QUALIFY-WIRE` omitted form.

Establish a currently authorized pending case with the exact binding and observed
case revision `"11"`. The Master must prove actual original receipt absence under
the protected transaction, including absence of contradictory original claims.
Submit the original omitted-entitlement QUALIFY body. Require
`ASSESSMENT_PENDING` / `PENDING`, reason `ORIGINAL_RECEIPT_REQUIRED`, review
`EVIDENCE_OR_POLICY_REVIEW`. Expected/observed entitlement revisions and entitlement
BEFORE digest remain absent. Persist one original pending assessment history and
its genuine operation/result/audit/outbox; do not invent its unspecified new case
revision or result representation.

No entitlement row/witness, eligibility, expiry, accepted return, stock, payment,
refund or physical-action effect is created. A missing binding instead refuses
`RECEIPT_BINDING_REQUIRED`; another owner, stale case revision or missing current
authority refuses without a pending-history or business mutation. An optional
lookup failure never replaces the Master's proof of actual absence.

## RFSP-09 — Present or newly present original requires exact revision

**Layers:** L1 source/transition checks; L2/L3 transactions/concurrency (G2).
**Sources:** MR Authoritative outcome/Shared behavior; BP §§5.2, 5.4;
Q Q-RES-01, Q-DB-03. **Fixtures:** `F-CASE` present-original recipe.

With genuine original receipt and entitlement revision `"7"`, omit the expectation:
require `REVISION_CONFLICT` and unchanged case/history/business effects. Supplying
`"0"` or stale `"6"` also conflicts. Supplying correct `"7"` retains existing
source-dependent qualification; when genuine qualification authority is missing,
require pending with `QUALIFICATION_SOURCE_REQUIRED`, no positive eligibility or
business effects. It does not manufacture authority from the expectation.

Coordinate an original becoming present between optional client lookup and Master
submission: omitted revision must conflict, never be silently filled in. Coordinate
a case revision change similarly. Partial/corrupt originals must fail rather than
becoming absent or pending-for-absence. For legacy supplied-form requests with no
genuine original, do not record the unused caller expectation as an observed
entitlement; their other existing behavior is unspecified here, not invented.

## RFSP-10 — Documentary completeness cannot resolve unknown policy

**Layers:** L1 source validation; L2/L3 pending workflow when G2 is constructible;
positive qualification constructor remains G3.
**Sources:** OW rules 4–5; PUB treatments/Authority; ACT scope/read results;
REC final paragraphs; PROM missing days; POL §5; AC/TR RET-10/11/12/13.
**Fixtures:** `F-REVIEW`, genuine `F-SALE`/receipt/rights recipes as applicable.

Exercise unknown category/applicability, missing authored promise days, missing
qualification authority, missing/untrusted receivedAt/timezone/submission evidence,
unresolved defect rules and unresolved multi-date/partial-delivery allocation.
Keep claims/evidence and requested remedies intact and pending for evidence/policy
review; use `QUALIFICATION_SOURCE_REQUIRED` only in the MR-defined missing-authority
condition. No unsupported result codes, executable periods, eligibility, accepted
return or expiry decision are invented. A customer's date or syntactically valid
documentary source URI is not authoritative receipt/submission or classification.

Exception-review rules affect only their exact change-of-mind reason/category.
Prepared/perishable, correctly supplied specified goods and verified opened hygiene
packaging cannot suppress defect, wrong-item or merchant-error claims. A policy
publication, activation, complete staff receipt or longer period alone grants no
positive qualification. Preserve continuing rights and more favorable original
promises; ordinary limits or elapsed ordinary windows cannot erase unresolved
claims or require deletion of their evidence. Attempting ACCEPT on a merely
pending case cannot create an accepted return or any business effect; exact eligible
decision and case/claim/entitlement revisions remain required.

## RFSP-11 — Timing derives from trustworthy facts, not labels

**Layers:** L1 value/source validation; L2/L3 pinned history checks (G1/G2).
**Sources:** OW rules 1–3/required tests; REC observed/commit times; POL §5;
BP §2.1; AC/TR RET-11. **Fixtures:** `F-TIME`, `F-RECEIPT`.

For the approved 20 October 12:00 UTC starting instant, independently assert 14
elapsed days = 336 hours = 1209600 seconds and expiry 3 November 12:00 UTC; 30
elapsed days = 720 hours = 2592000 seconds and expiry 19 November 12:00 UTC.
For the 14-day vector, 1 ms before and exactly at expiry are within; 1 ms after is
outside that configured window. Later processing cannot make a timely immutable
submission late. Order creation, payment/Finalize, current processing time, store
closing and business cutoff cannot replace the approved receipt/submission facts.

Compare authoritative UTC instants consistently across timezone/DST representations;
do not invent a timezone offset or ambiguous local timestamp resolution. Missing,
untrusted, before-Finalize or future observation timestamps cannot create valid
receipt evidence or positive qualification. Checked deadline overflow must refuse/
leave unresolved, never wrap to a later eligibility or truncate into a grant.
Timing facts neither establish legal classification nor resolve OW rule-4 cases.

## RFSP-12 — Immutable identities through duplicate and uncertain outcomes

**Layers:** L1 source/transition checks; L2/L3 N3/N4/N5 integration.
**Sources:** REC Recovery; ACT Atomic persistence/Recovery; MR Shared behavior;
BP §§2.1, 5.2–5.3, 10; AC REL-03/04/08; Q Q-RES-02, Q-DB-03.
**Fixtures:** Original `F-RECEIPT`, `F-RIGHTS`, `F-CASE` operations.

Drop a committed response, retry the identical original operation/body/actor,
restart and recover through current authorized access. Return the exact original
durable result; receipt head/event count, activation revision and pending-case
history gain no additional event/effect on replay. Original dates, bytes, actor,
binding and observed expectations remain pinned. Changed payload/date/actor under
the same operation conflicts or is denied; no replacement operation is generated
to recover a physical handover, signature or claim.

Cancelled/unknown/held/missing/uncommitted or mismatched success envelopes never
display successful receipt, activated policy, qualified return or paid refund.
Before-commit failure creates no committed result/effects; after-commit uncertainty
preserves the original committed evidence. Partitioned clients preserve original
pending work and cannot finalize against caches or another writer. Fresh staging
may recheck facts, but cannot rewrite the original CAS, time, body or operation.

## RFSP-13 — Current purpose, ownership and access remain mandatory

**Layers:** L1 access/source checks; L2/L3 direct protected requests and revocation
races; application workflow assertions when G2 is constructible.
**Sources:** REC Permission/Protected read/Shared workflow; ACT current-authority/
minimal recovery; MR Shared behavior; BP §§2.2, 5.2–5.3; POL §§1–2;
AC/TR RET-02/10, CFG-05/06; Q Q-SEC-01/04/06/09.

An authorized documentary return reader uses `RETURN_LOOKUP`, gets bounded receipt
evidence and no recording editor or unrestricted payment/customer/native secret
data. `RECORD` requires its exact current grant and original-owner/ANY_OWNER scope;
denied RECORD never silently retries under documentary permission. Policy-content
CURRENT/historical reads require current CATALOG_ACTIVATE/ADMINISTER authority.
An ID, old grant, admission alone or a cached screen grants nothing.

Activate revocation while read/QUALIFY/receipt/activation submission is paused:
the actual Master transaction/release must enforce the resulting current authority.
No new protected mutation/disclosure may pass after revocation. Previously committed
facts remain; separately permitted minimal activation-result recovery contains no
signed terms and permits no activation/content read. Denied/unavailable optional
receipt lookup preserves a successfully read case and never proves absence or
enables acceptance. Session end retires the workflow; cancellation propagates and
private source/case data never transfers to the next user.

## RFSP-14 — Authentic source closure survives crash and restore

**Layers:** L2/L3 genuine persistence/local recovery; L1 damaged-source validation.
**Sources:** ACT Atomic persistence/Recovery; REC Success/Recovery; MR original
history; BP §§3, 8, 10; OPS §8.1; AC REL-04/08/09;
Q Q-DB-02/03/04/09/10, Q-RES-08/09/10.

Inject failures at meaningful producer/event/head/pointer/result/audit/outbox writes
and at commit/response boundaries for receipt, activation and pending assessment.
From a fresh connection/process inspect either the entire genuine committed source
closure or no newly committed closure, never successful partial materialization.
Minimal operation recovery alone cannot expose full protected history or prove
authentic BEFORE originals; null alone cannot authenticate historical absence.

Restore a coherent synthetic local cut into its properly admitted compatible
non-authoritative target, following the separately authorized local recovery path.
After genuine activation/session setup, original sources, operation/result/effects,
timestamps and retained earlier policies/claims remain exact. With an incomplete,
truncated, corrupt, wrong-scope or missing-tail cut, disclose unavailable/recovery
exception and preserve evidence; do not fabricate absent original, zero entitlement,
fresh activation or positive return qualification. Re-establish current identity
and permissions; do not clone native device keys or resurrect old sessions.

## Required execution variants and limits

Run baseline local obligations with WAN/central unavailable and a healthy Master,
both with and without standby (N1/N2). This design calls no central service. Apply
N3 partition to RFSP-12; N4 concurrency/duplicate/lost-response to RFSP-05/07/09/12/13;
N5 storage failure/process restart to RFSP-04/07/08/09/12/14; N6 local restore to
RFSP-14; N7 delayed/revoked local activation to RFSP-06/07/13. Use deterministic
barriers/schedules and saved variant inputs; do not coordinate races by sleeps.

Shared value/source checks target supported JVM/native test targets. L2/L3 requires
each applicable production SQLite driver and protected adapter plus actual admitted
RPC. Windows/macOS/Android/iPhone/iPad master/client roles remain in scope; minimum
OS/architectures/models are not defined in these inputs (Q §14). Deferred runtime,
physical and owner acceptance use unchanged cases with recorded prerequisites and
actual platform results under DV. No unexecuted layer or construction gap is PASS.
