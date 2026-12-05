# Frozen cases — SCD v1.0.0

All cases and variants start **NOT RUN**. Source abbreviations and precise section
bindings are in `source-manifest.json`. PUR references identify original business
scenarios; this extension covers only their stated matching/display obligations.

## Shared assertions and fixture preparation

Each fixture starts independently. Its approved PO/line allocations, accepted valued
receipt and immutable raw invoice have the same supplier, branch, goods, exact
historical unit terms, net price and tax snapshot. The selected completed primary
original has the invoice's exact evidence ID, literal reference and date. A
separate executor must prepare these sources through qualified production paths
for SCD-05 and native execution, then bind their observed actual storage revisions.
The priced and free lines use their distinct fixed allocation/receipt-line IDs
under the one selected PO; every match retains that exact line selection.
The frozen image bytes are synthetic documentary evidence, not supplier
authentication or receiving approval.

At each matching/read/retry/restart boundary, compare the independent committed
stock, valuation and cash views with `unchangedLedgers`: every quantity and amount
is exactly unchanged, and there is no new receipt, stock issue, valuation posting,
cash payout or payment allocation. The raw invoice's lines/charges/amounts and
`UNMATCHED_UNAPPROVED` status remain exact. The completed documentary original's
bytes, ID, literal reference/date, `CAPTURED_AT_BRANCH` state,
`UNQUALIFIED_SELECTORS` qualification, storage revision, original result and
historical actor/operation remain unchanged. Matching adds only its separately
linked recognition/payable and allocation history, with result/audit/outbox.

For an authorized cost projection, assert exactly:

- Per line: raw quantity = recognized quantity + unmatched quantity.
- Raw claim = recognized payable + unmatched claim, including unresolved charges.
- Recognized payable = remaining due + credits + payments. Reserved amounts are
  shown separately; the fixture reserve is zero.
- Status depends on all raw goods quantities, independently of money and access.
- `settlementEligible` is false for every supplied fixture, for its stated reason.

Contradictory counterparts are independent mutations of the fixture's semantic
source/projection fields. They must not be accepted or exposed as trusted valid
projections. A validation failure or explicit unavailable/uncertain observation is
acceptable; the public contract supplies no new business refusal code. Preserve
the raw original and all committed effects; never manufacture missing goods,
erase charges or silently declare settlement approved to repair a contradiction.

## SCD-01 — all goods, positive unresolved charge

Fixture **SCD-F1**. Goods are 5 each at EGP 100.00 net and illustrative 14% tax:
net 500.00, tax 70.00, total 570.00. The separate unresolved charge is 50.00 with
zero tax. Match all 5 goods exactly and read the linked overlay with cost access.

Expected: raw/recognized/unmatched goods quantities **5/5/0**; raw claim
**620.00**, recognized payable **570.00**, unmatched claim **50.00**, credits
**0.00**, payments **0.00**, remaining due **570.00**, reserved **0.00**.
Overlay is exactly `MATCHED_RECOGNIZED`; `settlementEligible=false`. The unresolved
charge remains present and raw capture stays `UNMATCHED_UNAPPROVED`.

Invalid counterparts: classify goods as partial solely because the charge is
unresolved; declare unmatched claim zero despite the 50.00 charge; or declare
eligibility true; or declare a source allocation of 4 while the projection still
claims all 5 recognized. Test each independently using SCD-01-I1–I4.

Sources: M/Recognition display and settlement are different; M/Requests and
results; P/§§1,5,8; D/§4.8; PUR-02, PUR-07. Supporting L1; required production
repeat in SCD-05. Network: deterministic supporting input; N2 and N4 in integration.

## SCD-02 — all goods, present zero-value unresolved charge

Fixture **SCD-F2**. The same 5 goods are completely matched. A separate handling
charge remains present, unresolved, with net/tax/total **0.00/0.00/0.00**.

Expected: quantities **5/5/0**; raw claim **570.00**, recognized payable **570.00**,
unmatched claim **0.00**, credits/payments/reserved **0.00**, remaining due
**570.00**. Overlay is exactly `MATCHED_RECOGNIZED`; `settlementEligible=false`.
The authorized cost view retains the charge's identity and unresolved presence,
even at zero; a zero amount cannot be substituted for an absent charge.

Invalid counterparts: `settlementEligible=true` based on the money equality, or
an authorized cost projection's empty charge collection when the raw source
contains that zero-value charge (SCD-02-I1–I2). Cost redaction's intentional
omission of charges is tested separately in SCD-04.

Sources: M/Recognition display and settlement are different; P/§§1,5,8;
D/§4.8; PUR-02, PUR-07. Supporting L1; production repeat in SCD-05, N2/N4.

## SCD-03 — partially matched zero-priced goods

Fixture **SCD-F3**. Match the priced line's 5 each and only 1 of the free line's
3 each. The free line's approved historical price and all raw/recognized/unmatched
net and tax amounts are exactly zero. No separate charge exists.

Expected per line: priced goods **5/5/0**, free goods **3/1/2**. Same-unit summary
is **8/6/2**. Raw claim and recognized payable are both **570.00**, unmatched
claim **0.00**, credits/payments/reserved **0.00**, remaining due **570.00**.
Overlay is exactly `PARTIALLY_MATCHED_RECOGNIZED`; `settlementEligible=false`.
The two unmatched free units remain visible. Money equality is not completion.

Invalid counterparts: mark the invoice `MATCHED_RECOGNIZED`, drop the free line's
two unmatched units while retaining raw 3 and recognized 1, or mark eligibility
true (SCD-03-I1–I3). Each counterpart differs independently from the valid fixture.

Sources: M/Authority and immutable sources; M/Recognition display and settlement
are different; P/§§4,5; D/§§2.1,4.8; PUR-07. Supporting L1; production repeat in
SCD-05, including the positive-quantity, zero-money increment, N2/N4.

## SCD-04 — cost visibility preserves goods status

For **all three fixtures**, read the same committed invoice overlay first as a
currently authorized cost reader, then as an authorized quantity/purchasing reader
without cost authority. Purchasing and quantity access remain granted; documentary
access is independently granted when reading the original. The first view must
match every fixture amount, quantity, status and charge fact. In the second view,
all line prices/costs/net/tax/totals, aggregate raw/recognized/unmatched claim,
credit/payment/remaining/reserved amounts and charge records are **omitted** before
serialization. Zero monetary values are omitted too, rather than substituted or
shown as permitted zero balances. Goods identities/quantities and the exact overlay
status remain equal to the cost view; eligibility remains false.

Repeat after the Master activates cost revocation while the Client still has an
old grant and missed the notification. A current protected read cannot disclose
costs; the Client clears the formerly permitted sensitive view when it learns the
change. A source quote requires all three current PERFORM grants and must fail
closed without cost authority; quote access is not implied by a redacted invoice
read. No read or visibility transition changes any business ledger.

Invalid counterparts: any monetary field in the cost-redacted response, charge
records in that response (including the zero charge), or status/quantities altered
because costs were omitted (SCD-04-I1–I3). This checks payload semantics as well as
visible UI text; a hidden widget is insufficient redaction.

Sources: M/Recognition display and settlement are different; M/Authority and
immutable sources; C/§§1,2; D/§6; A/current Master authority;
Q-SEC-06, Q-SEC-08, Q-UX-02. Supporting projection/access observations are L1
only; SCD-05 must establish actual Master read authority. Native variants include
Arabic RTL and English, compact/expanded layouts, and the same values/omissions.

## SCD-05 — durable Master matching and independent reads

Required non-device L2/L3/L5 follow-up, using **SCD-F1–F3** and SCD-01–04's
unchanged assertions. Run actual production Master services with the production
SQLite driver, real transaction/history owners and fresh independent read
connections. Cover the protected same-device route and real local RPC route;
an in-memory repository, controlled port, pure reducer or a successful build
cannot satisfy this case. Record concrete routes, driver, revision and outcomes.

1. With WAN unavailable, LAN/Master healthy and no standby (N2), prepare the
   qualified synthetic sources. An admitted current employee has matching PERFORM
   and an explicit full-claim monetary ceiling of **620.00** for F1 or **570.00**
   for F2/F3. The source-quote actor has the three current read PERFORM grants.
   Observe actual storage heads; quoting reserves nothing and changes no ledger.
2. Submit `local.purchasing.invoice.match-recognize` v2 with a durably retained
   operation ID, exact selections, positive quantity, configured reason and those
   observed source heads. F1/F2 select quantity **5**. F3 uses separate operations
   for priced quantity **5** and free quantity **1**; the latter adds **0.00**.
   Expected success is `purchasing.captured_invoice_matched_recognized`. Its retained
   result binds the original invoice/revision, match identity, each incremental
   quantity/net/tax and resulting actual progress/payable revisions.
3. Lose the final successful reply (N4), resolve/retry the exact original operation
   and body, then stop/restart the Master and reopen independent reads. Each
   operation has exactly one retained result, match/allocation increment,
   result/audit/outbox identity and payable increment. All required match, progress,
   PO-match, PO-billing, receipt-billing and payable records are committed together.
   The final projections equal the fixture exactly; every original/non-effect
   assertion still holds. Recovery adds nothing and grants no fresh permission.
4. Repeat SCD-04 through actual Master reads with cost permission revoked at the
   serialized read boundary and a stale Client grant. The current response is
   redacted, and the protected source quote cannot succeed. Observe the original
   raw record and independent stock/cash views, without relying only on a returned
   status or mocked authorization callback.
5. In a separately reset isolated corruption variant, introduce each contradictory
   semantic source/projection counterpart at the boundary under test. Establish
   that actual protected reads do not publish it as trustworthy matched/eligible
   or leak a redacted cost. Preserve uncertainty and existing evidence; there is
   no new match, payment, stock or known business-refusal result. Document the
   representation used without changing the frozen contradiction.

Sources: M/Authority and immutable sources; M/Requests and results; I/Results and
states, Preservation and non-effects; P/§§5,9; A; Q/§§2,3,5–7;
PUR-02, PUR-07, PUR-16; Q-DB-03, Q-DB-04, Q-SEC-06, Q-RES-09.
Native/owner repetitions retain the same valid fixture steps and expectations,
record actual OS/minimum OS/device and native storage/lifecycle, and remain
**NOT RUN** independently of all non-device results. No central service is run.
