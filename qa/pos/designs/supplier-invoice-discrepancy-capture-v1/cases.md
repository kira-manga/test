# Frozen behavior cases — supplier invoice discrepancy capture 1.0

All cases are **NOT RUN**. The README's common oracle and fixture-binding rules
apply to every variant, including unsuccessful submissions. Reset the fixture for
each variant unless a case explicitly requires a sequence.

## Source abbreviations

- **P**: `POS_PURCHASING_AND_RECEIVING_DESIGN.md`, revision 1.1: §2 authority and
  local duplicate invoices; §3 distinct documents and invoice-before-arrival;
  §4 exact product-specific conversions and explicit substitution; §5 preserve
  actual claims and separate approval/settlement; §9 guarded commands/recovery.
- **C**: `POS_COMPANY_POLICIES_AND_CATALOG.md`, revision 1.1: §1 current permissions,
  §6 exact units/identity, §8 shared interface and pending-work recovery.
- **B**: `POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, revision 1.0: §2.1 scalars/IDs,
  §§2.2–2.3 tenant constraints, §3 snapshots, §4.8 purchasing, §5 atomic command and
  result contracts, §8 recovery, §10 compatibility.
- **O**: `POS_OPERATIONAL_SPECIFICATION.md`, revision 1.2: §2 branch identity,
  §11 separate receipt/invoice/payment effects.
- **Q**: `POS_TEST_AND_QUALITY_PLAN.md`, revision 1.0. Gate IDs below are scoped
  contributions, not claims that an entire cross-feature gate is satisfied.
- Original scenario IDs refer to `POS_ACCEPTANCE_SCENARIOS.md`, revision 1.2.

## SIDC-01 — Explicit actual purchase unit and conversion survive capture

**References:** PUR-02/PUR-07, CAT-02/CAT-03; P §§3–5,9; C §6; B §§2.1,3,4.8;
Q §§5–6, Q-UX-02/Q-UX-10 (capture portion).
**Profiles:** S supporting; I required; D separate. N1/N2; English/Arabic input.

**Inputs/actions:** Seed `BASE`. In the shared application select the known PO as
the documentary context, then deliberately enter the actual goods from
`OTHER_UNIT` or `CHANGED_CONVERSION`, independently. No approved mapping, receipt,
variance approval or payment is supplied. Save once and reopen an authorized
invoice read from fresh persistence.

**Expected:** `OTHER_UNIT` preserves A, TRAY, 6 EA/TRAY, 5 TRAY, EGP 50.25/TRAY,
30 EA and EGP 251.25 claimed. `CHANGED_CONVERSION` preserves A, CARTON,
10 EA/CARTON, 3 CARTON, EGP 90.25/CARTON, 30 EA and EGP 270.75 claimed. Preserve
each literal supplier and supplier-item reference. Neither line becomes 12 units
per pack or EGP 120 because those were the ordered terms. The original PO remains
A, 2 CARTON at 12 EA/CARTON and EGP 120/CARTON: 24 EA and EGP 240.00.
The actual claim is durable and visibly unmatched/unapproved; neither the excess
6 billed EA nor changed terms amend the approved order or authorize receiving.

## SIDC-02 — Different item and unallocated goods are evidence, not substitutions

**References:** PUR-02/PUR-06/PUR-07; P §§3–5; B §§2.2,4.8; Q-UX-10 (capture).
**Profiles:** S supporting; I required; D separate. N1/N2.

**Inputs/actions:** From `BASE`, enter `UNALLOCATED_MIXED`: B, 2 CARTON at
12 EA/CARTON and EGP 120/CARTON; C, 2.5 KG at 1,000 G/KG and EGP 40/KG.
Run (a) with a documentary reference to PO-A but no selected matching line or
allocation and (b) with no PO context at all. Neither line has an accepted receipt.
Capture and independently reopen the result.

**Expected:** B remains B, even though its 24 EA and EGP 240.00 equal PO-A's
numeric quantities/value for A. C remains C, 2.5 KG / 2,500 G and EGP 100.00.
The invoice total is exactly EGP 340.00. Both actual lines survive and remain
unmatched/unapproved. No PO line, allocation or item mapping is manufactured;
variant (b) must not choose PO-A simply because it is available. If a reference
is represented for (a), it is distinguishable from a fulfilled/billable allocation.
Missing allocation is not an error demanding a fictional receipt or replacement
of B/C with A. No rejected/excess physical custody is invented merely from a bill.

## SIDC-03 — Invalid typed conversion and foreign references never become valid claims

**References:** CAT-03, PUR-10 (local boundary only); P §§2,4,9; C §6;
B §§2.1–2.3,5; Q §5, Q-SEC-01/Q-SEC-07.
**Profiles:** S supporting; I required through protected direct requests as well
as shared input validation; D separate. N1/N2.

**Inputs/actions:** Submit each `INVALID_INPUTS` variant independently with a new
durable operation identity and otherwise valid local authority. Each action is
specifically an attempt to save a **valid converted goods line**, not a separate
unconverted attachment/source-document workflow.

**Expected:** Zero quantity, zero conversion denominator, incompatible KG-to-EA
conversion and quantity beyond the fixture's declared precision are rejected with
the relevant safe input problem; no rounding, unit replacement or PO fallback.
A product/supplier from the other company or allocation from the other branch is
rejected without exposing its protected details or consuming it. Nothing creates
an authoritative invoice line, receipt, approval, allocation or payment. The
application preserves the employee's correctable input rather than reporting
success. This does not prohibit retaining raw supplier evidence separately; it
prohibits labelling an invalid typed conversion as a valid one.

## SIDC-04 — The current master decides capture authority, not the open screen

**References:** CFG-05/CFG-06, REL-03; P §§2,9; C §§1–2; O §2;
B §§1,5.2–5.4; Q-SEC-01/Q-SEC-03/Q-SEC-06, Q-RES-01.
**Profiles:** S supporting; I required, with controlled activation/commit order;
D separate. N2/N3/N7.

**Inputs/actions:** Open `OTHER_UNIT` under the granted capture account. Record the
actual active policy revision and separately exercise: (a) capture permission
revoked and activated before commit; (b) session revoked/account disabled;
(c) device admission withdrawn; (d) unadmitted client or retired writer target.
Exercise a capture-versus-revocation race in both controlled orderings. Also show
a pending, not activated policy change while the current local grant remains valid.

**Expected:** (a)–(d) cannot make a new invoice or business effect; the UI grant and
cached policy do not authorize the request. Sensitive reads/views are rechecked
after activation. If commit precedes revocation, retain exactly that committed
claim with original actor/policy/result; revocation does not erase or relabel it.
If revocation wins, no new claim commits. Record the actual winning revisions,
not a predicted revision increment. Pending central intent alone does not revoke
the still-active local grant; a healthy local master may save within that grant
without waiting for the internet. It still cannot amend/receive/approve/pay, since
the fixture never grants those actions. Resolve earlier committed work only via
an explicitly authorized lookup; a denied new capture is not permission to erase it.

## SIDC-05 — Immutable retry and local supplier-reference duplicate protection

**References:** PUR-09 (local only), REL-04; P §§2,9; B §§2.1,5;
Q-RES-02, Q §5 duplicate/concurrent delivery.
**Profiles:** S supporting; I required; D separate. N2/N4/N5.

**Inputs/actions:** Capture `CHANGED_CONVERSION`, retaining the original request
identity, actor, exact values and assigned result IDs/revisions. Lose its response,
then retry the identical operation concurrently from the permitted originating
context and query its result. Under that same operation identity separately change
quantity, item, conversion or supplier reference; attempt a different actor.
Finally submit the original supplier invoice/reference/date as a distinct operation.

**Expected:** Identical retries recover one original invoice/result with the same
assigned identities, original result revisions, supplier evidence and actor; no
additional business posting. Changed semantic content under the same ID is a
conflict, not a new invoice or an edit. An unauthorized actor cannot adopt or read
the operation. A permitted supervisor lookup preserves the original actor.
The distinct-operation duplicate is blocked or explicitly identified as the same
local claim, never a second active supplier claim/payment. Use the exact same
reference for this test: no invented normalization rule is needed. A duplicate
warning cannot delete receipts or create compensation. No company-wide offline
uniqueness or central conflict handling is claimed.

## SIDC-06 — Lost request, commit failure and local recovery preserve the boundary

**References:** PUR-16, REL-03/REL-04/REL-09/REL-10;
P §9; B §§5,8; Q-DB-03/Q-DB-06/Q-DB-09, Q-RES-02/Q-RES-09/Q-RES-10.
**Profiles:** S supporting; I required with real persistence/reopen; D separate
for actual lifecycle/power interruption. N2/N3/N4/N5; prepared local N6 variant.

**Inputs/actions:** Use `UNALLOCATED_MIXED`. Independently interrupt (a) before
request reaches master, (b) before durable commit, including a storage failure,
(c) after durable commit before reply. Restart/reconnect with appropriate current
authentication and recover the original operation. Separately restore a supported
consistent local backup containing a committed capture and its unresolved state
into an authorized recovery environment. No central service is involved.

**Expected:** (a)–(b) never show saved-at-branch success without a commit. While the
outcome is uncertain, preserve the original pending identity and input; do not
invent another request identity or locally finalize from the client cache. Once
the absence of a commit is authoritatively established, retrying that same command
may create exactly one claim. (c) returns the existing claim with exactly B/C,
EGP 340.00, original actor and assigned IDs/revisions. No partial line/result/audit
bundle is accepted. Committed result and required durable journal/outbox survive
reopen; outbox delivery failure is not a business rejection or approval.
The complete backup restores the same invoice facts, identity and unresolved
status, with current authorized sessions rather than resurrected bearer tokens.
If a supported backup lacks the operation, disclose the missing coverage and
require reconciliation; never report successful recovery of absent evidence.
No retry/restore creates stock, payment, PO amendment or silent variance approval.

## SIDC-07 — Later changes and screen transitions cannot rewrite captured evidence

**References:** CAT-02, UX-05/UX-06, CFG-05; P §§4–5,9; C §§6,8;
B §§3,5,10; Q-SEC-04/Q-SEC-06, Q-NAV-03/Q-NAV-04/Q-NAV-07.
**Profiles:** S supporting; I required for shared workflow/state boundaries;
D separate for Back/rotation/background and locale behavior. N2/N3/N5/N7.

**Inputs/actions:** Save `CHANGED_CONVERSION`. Through a separately authorized
fixture transition, activate a later catalog pack definition/name/price and an
approved later PO revision; record their actual assigned revisions and then reread
the earlier PO snapshot and invoice. Also exercise: leaving an unsent draft with
explicit keep/discard choice; Back/reentry or repeated submit while result is
unknown; logout and a different user opening the application; localized resize or
recreation. Changes to an unresolved submitted payload are not a retry of it.

**Expected:** The old PO snapshot stays 12 EA/CARTON, 2 CARTON, EGP 240.00;
the invoice stays 10 EA/CARTON, 3 CARTON, EGP 270.75. New product/PO definitions
do not recalculate either original document or authorize a substitution. No fixed
revision increment is assumed for the later records. Unsent kept drafts preserve
their explicit supplier terms; an explicitly discarded unsent draft creates no
claim. Unknown submissions retain original identity/content and offer recovery,
not silent edits or another claim. The next user sees neither private prior input
nor unauthorized invoice values and cannot become its originating actor. A later
authorized reread still resolves the original evidence. Locale/layout changes
cannot swap units/amount meaning or cause a submit.

## SIDC-08 — The ordinary conforming PO-entry path remains usable

**References:** PUR-02, PUR-07; P §§3,5,9; B §§4.8,10; O §11;
Q-UX-10 (capture), Q-DB-02/Q-RES-13 where supported retained versions apply.
**Profiles:** S supporting; I required; D separate. N1/N2.

**Inputs/actions:** In `BASE`, use the supported ordinary PO-conforming invoice
entry. The employee deliberately selects/reviews PO-A's A, 2 CARTON,
12 EA/CARTON and EGP 120/CARTON, with `CONFORMING`'s supplier reference. Do not
add a fake discrepancy, actual-term override, receipt, payment or approval merely
to make the ordinary path usable. Save, reopen and recover an identical retry.
If retained request/snapshot versions are supported, exercise this same behavior
using their documented representation; record the actual version, not a made-up one.

**Expected:** One invoice for A / 24 EA / EGP 240.00 retains the terms the employee
intentionally selected. It remains unmatched before arrival; entering an invoice
does not mark goods received, approve the invoice or mark it paid. The new actual-term capability
does not force otherwise conforming entries into false substitution errors or
change their established operation identity on retry. Conversely, this intentional
selection must never serve as a default for SIDC-01/02's different or absent terms.
Preserved earlier supported snapshots/results retain their actual IDs, revisions
and semantics. Unsupported contracts fail safely rather than inventing accepting
history defaults. This case does not claim a passed migration or test an entire
quick-receive/payment composite.
