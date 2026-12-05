# Frozen cases — return-finance-read-integrity-v1

All nine cases and all named variants are **NOT RUN**. No application, production
service, platform or device has been executed for this design.

`fixtures.json` defines reusable inputs and exact normalized outputs. References to
shared facts and snapshots are part of the frozen input, not permission to generate
new expected numbers. A variant's replacement/removal operations apply only to its
named snapshot. Expected money uses EGP integer minor-unit strings and two-decimal
display values. Unknown/unavailable actual amounts are null, not zero. The canonical
labels are meanings; localization cannot exchange their financial roles.

For every read below, compare the pre/post business state. New acceptance,
entitlement consumption, refund attempt, payout instruction, financial application,
cash/stock movement, receipt/fiscal/kitchen effect and customer credit all have zero
delta. Read/access-denial audit and private UI invalidation are allowed; neither is
a money or stock effect. A separate exogenous snapshot may contain already committed
business changes, but reading it creates none of them.

| ID | Class / layer | Frozen inputs / outputs | Status |
| --- | --- | --- | --- |
| RFRI-S-001 | Support / L0–L1 | UNPAID → O_UNPAID | NOT RUN |
| RFRI-S-002 | Support / L0–L1 | PARTIAL → O_PARTIAL; SETTLED → O_SETTLED; UNPAID_LOW_CASH → O_UNPAID | NOT RUN |
| RFRI-S-003 | Support / L0–L1 | FAILED, UNKNOWN, LOCAL_SUCCESS, ACK_SUCCESS → their named outputs | NOT RUN |
| RFRI-S-004 | Support / L0–L1 | Recovery variants and RECOVERED → O_RECOVERED | NOT RUN |
| RFRI-S-005 | Support / L0–L1 | M01–M10 → O_UNAVAILABLE | NOT RUN |
| RFRI-S-006 | Support / L0–L1 | A01–A08 → their named outputs | NOT RUN |
| RFRI-P-001 | Whole production read boundary / L2–L3, L5 read faults | Valid finance snapshots; exact outputs and zero read effects | NOT RUN |
| RFRI-P-002 | Whole production read boundary / L2–L3, L5 privacy faults | M01–M10 and A01–A08; unavailable/denied projections | NOT RUN |
| RFRI-R-001 | Whole installed runtime read boundary / L4, relevant L6 | UNKNOWN → account switch/reopen → RECOVERED | NOT RUN |

## RFRI-S-001 — accepted due uses original allocations

Input/action: an authorized current origin-branch employee with finance-read access
but no new-payout grant opens UNPAID. Use the current return, never the earlier
return or remaining sale entitlement as the target. Current catalog values differ.

Exact result: O_UNPAID. Accepted quantity is 2; original obligation 216.00 EGP;
cash obligation 72.00 and external obligation 144.00. Recorded/applied payout is
0.00; ledger liability is 216.00. Earlier accepted quantity 1/value 108.00 and
remaining original quantity 1/value 108.00 remain distinct. No paid/settled badge,
new payout instruction, store credit or stock-restored inference is permitted.

Sources: OPS §§8.1, 9, 10; POL §§3–5; DOM §§2.1, 4.6; PHYS Financial and inventory
invariants; ORD Qualification, acceptance and conservation. Original scenarios:
RET-01, RET-04, RET-09, TAX-05, PRC-03. Gates: Q §§2, 5–6; read portion of Q-DB-02.
Profiles: controlled DATA only; N0/N1/N2 semantics do not constitute network runs.

## RFRI-S-002 — actual payout and tender conservation

Input/action: independently read PARTIAL, SETTLED and UNPAID_LOW_CASH. These are
supplied existing states; the reader does not pay their difference.

Exact results: O_PARTIAL has current recorded/applied payout 80.00 EGP, cash 30.00
and external 50.00; liability 136.00, cash 42.00 and external 94.00. O_SETTLED has
recorded/applied payout 216.00, cash 72.00 and external 144.00; liability 0.00 in
each tender and settlement supported by those original records. Previous-return
payout 108.00 is never added to the current payout or subtracted twice.

The current drawer is 900.00 in PARTIAL and 858.00 in SETTLED; external records do
not enter cash. Each read preserves its own starting drawer and historical closing
report. The earlier closed drawer report stays 700.00. UNPAID_LOW_CASH has current
drawer cash 50.00 against the original cash obligation 72.00; O_UNPAID still shows
liability 216.00, recorded/applied payout 0.00 and the unchanged original allocation.
Browsing cannot claim actual payment or automatically choose another tender.

Sources: OPS §8.1; POL §5; DOM §§4.6–4.7; PHYS Financial and inventory invariants.
Original scenarios: CASH-07, CASH-12, RET-04, TAX-09. Gates: Q §§2, 5–6. Profiles:
controlled DATA; existing financial application is not payout execution evidence.

## RFRI-S-003 — failed, unknown and unapplied observations stay distinct

Input/action: read each of FAILED, UNKNOWN, LOCAL_SUCCESS and ACK_SUCCESS without
starting or resubmitting a refund. Existing cash/card successes stay unchanged.

| Snapshot | Exact additional attempt fact | Aggregate recorded / applied / liability EGP | Required interpretation |
| --- | --- | --- | --- |
| FAILED | External 20.00, acknowledged NOT_PERFORMED | 80.00 / 80.00 / 136.00 | Attempted amount is not actual payout; this attempt's actual amount is 0.00 |
| UNKNOWN | External 40.00, locally retained UNKNOWN, lookup OUTCOME_UNKNOWN | 80.00 / 80.00 / 136.00 | Actual amount for this attempt is unknown/null; potential amount 40.00 is explicit |
| LOCAL_SUCCESS | Original UNKNOWN plus linked locally retained SUCCESS resolution 40.00 | 80.00 / 80.00 / 136.00 | Retained report says success; Master acknowledgement/application pending; do not relabel not-performed |
| ACK_SUCCESS | Original UNKNOWN preserved; linked SUCCESS 40.00 acknowledged, application pending | 120.00 / 80.00 / 136.00 | Recorded-success awaiting application is 40.00; the ledger liability includes that overlap |

Every row keeps its original operation, attempt, observation, document, tender,
amount, currency, employee and device. ACK_SUCCESS's external recorded amount is
90.00 while applied is 50.00 and ledger liability 94.00. Neither a terminal reference
nor an acknowledged lookup proves bank verification or licenses another payout.
Do not compute due by subtracting attempted, unknown or merely retained amounts.

Sources: PHYS Business boundary and Public local interaction/recovery semantics;
OPS §§8.1, 9; DOM §§4.6, 5.3; ORD Original history, compatibility and recovery.
Original scenarios: RET-04, PAY-04, CASH-08, UX-06. Gates: Q §§2, 5–6;
Q-RES-02 and Q-NAV-07 meaning only. Profiles: controlled DATA, pending/failed/unknown
states; no physical action or recovery command execution.

## RFRI-S-004 — original-result recovery does not manufacture settlement

Input/actions: start with UNKNOWN. Supply each frozen original-attempt lookup
result OUTCOME_UNKNOWN, IN_PROGRESS, NOT_RECORDED or REJECTED. Re-deliver an identical
read response. Then supply ACK_SUCCESS and RECOVERED, representing independently
committed acknowledgement/application evidence. Repeat RECOVERED after a new login
and a read by the explicitly scoped recovery supervisor.

Exact results: all noncommitted lookup variants remain O_UNKNOWN, differing only
in the preserved lookup status. NOT_RECORDED is not NOT_PERFORMED; REJECTED does
not prove the physical event was undone. ACK_SUCCESS stays O_ACK_SUCCESS. RECOVERED
is O_RECOVERED: recorded/applied payout 120.00, liability 96.00 (cash 42.00, external
54.00), current drawer 900.00. Original UNKNOWN observation remains in history and
the SUCCESS resolution links to it. The applied 40.00 uses the original operation
and attempt; no new attempt identity, employee rebind or repeated effect appears.
Fresh reader/session/supervisor identity does not replace original actors.

Sources: DOM §§2.1–2.2, 5.3–5.4; PHYS Public local interaction/recovery semantics;
ORD Original history, compatibility and recovery. Original scenarios: RET-04,
REL-04, REL-08, REL-09, OWN-02, UX-06. Gates: Q-RES-02, Q-RES-09, Q-SEC-09,
Q-NAV-07. Profiles: controlled DATA; original-result evidence is supplied, not native
result/history reconstruction proof. No expectation of a bank call.

## RFRI-S-005 — malformed read evidence cannot become money or status

Input/actions: use PARTIAL and apply exactly one frozen M variant. Validate/render
without repairing amounts, changing currencies, inventing missing proof or writing
a corrected record. M10 starts from RECOVERED, as specified in fixtures.json.

Exact result for every variant: O_UNAVAILABLE. The independently valid accepted
header remains accepted; the affected finance slice has no authoritative obligation,
payout, applied amount, liability, tender totals or settlement badge. No invalid
attempt outcome becomes authoritative. Display an evidence-unavailable/recovery
meaning and retain authorized original target identity. Do not turn unavailable into
zero, pending into paid, corruption into an adjusted amount or an unknown event into
not-performed. Preserve the unchanged business state.

| Variant | Failure represented |
| --- | --- |
| M01 | Unsupported finance evidence version |
| M02 | Mixed EGP/USD tender evidence |
| M03 | Declared obligation does not equal original tender sum |
| M04 | Declared liability does not equal remaining tender sum |
| M05 | Negative liability |
| M06 | Minor-unit value beyond signed 64-bit |
| M07 | Fractional monetary string where integer minor units are required |
| M08 | Actual/applied external payout exceeds its original 144.00 allocation |
| M09 | Refund fact names a different obligation |
| M10 | Linked success/application loses its original UNKNOWN observation proof |

Sources: DOM §§2.1–2.2, 4.6, 5.4, 6; OPS §8.1; PHYS Financial and inventory
invariants; ORD Original history, compatibility and recovery. Original scenarios:
RET-03, RET-04, RET-09, REL-09, REL-10. Gates: Q §§2, 5–6; Q-SEC-07; read portions
of Q-DB-02, Q-DB-06, Q-RES-13. Profiles: controlled malformed DATA only.

## RFRI-S-006 — current read authority and private result isolation

Input/actions: apply A01–A08 to UNKNOWN. Use the frozen active local policy and
authenticated/admitted identities; a displayed menu hint is not a grant.

| Variant | Exact projection expectation |
| --- | --- |
| A01 | Authorized read with no new-payout/export/cost grant: O_UNKNOWN, necessary projection only |
| A02 | Finance-read grant absent: O_DENIED |
| A03 | Requested target is another branch: O_DENIED, no private related records |
| A04 | Requested target is another company: O_DENIED |
| A05 | Device-service identity without an employee read authorization: O_DENIED |
| A06 | Read grant revoked and activated before publication: O_DENIED; late old response cannot publish |
| A07 | Switch to another employee without the read grant: O_PRIVATE_CLEARED; protected original recovery identity survives outside the new employee's presentation |
| A08 | Central revocation intent pending offline, not activated locally: O_UNKNOWN with pending-policy meaning; once activated, O_DENIED |

No output contains synthetic private contact/margin/unrelated-order canaries,
credential fields or unrestricted records. Original receipt lookup may expose
necessary original sale/return/attempt details and display-safe original actors;
it does not grant another cashier's active orders, export or a new physical refund.
Revocation clears private views/cursors/cache and forbids later publication. It does
not claim to recall already legitimately disclosed information or erase obligations.

Sources: POL §§1–2, 5; DOM §§2.2, 5.3–5.4, 6; PHYS Public local interaction/recovery
semantics; ORD Original history, compatibility and recovery. Original scenarios:
OWN-02, OWN-03, OWN-07, OWN-10, CFG-05, CFG-06, CFG-07, TAX-07. Gates: Q-SEC-04,
Q-SEC-06, Q-SEC-08; Q-NAV-06–07. Profiles: controlled authorization DATA only;
real protected route/cursor/serialization enforcement remains RFRI-P-002.

## RFRI-P-001 — genuine protected finance read and zero business effects

Prerequisites: a separate executor identifies the exact production revision,
storage driver, protected read producer/profile and fixture setup. The synthetic
accepted return, original receipt/entitlement, prior return, attempts and applications
must exist through genuine integrated production paths. Supplying controlled DATA
or substituting an in-memory repository cannot PASS this case. Setup itself does
not establish full Accept or payout workflow qualification.

Actions: independently read UNPAID, PARTIAL, UNKNOWN, ACK_SUCCESS, RECOVERED and
SETTLED from fresh protected production reads. Exercise both protected same-device
access and a separately admitted client with actual local communication. Use N0,
N1 and N2; repeat the same read after response loss/re-delivery under N4. Partition
one client under N3, then reconnect and recover the same original attempt result.
Cancelling a read wait changes no business outcome; no automatic refund command
is sent when a read returns, retries or reconnects.

Exact assertions: the corresponding frozen output; original IDs/actors and
per-tender conservation; before/after committed ledger, cash, entitlement and stock
read from an independent connection with zero read-caused deltas. Offline local
reads have no central/standby/bank prerequisite. A partitioned client's inability
to obtain current evidence is unavailable/unknown, with no independent financial
finalization; its last view cannot masquerade as a fresh authoritative snapshot.

Sources/scenarios: S-001–S-004 mappings plus REL-01, REL-03–04. Gates: Q-DB-02,
Q-DB-04, Q-SEC-02, Q-RES-02, Q-RES-04, Q §3. Class: whole **read boundary** L2–L3/L5,
not whole return/payment/stock acceptance. Record selected platform roles; unrun
driver/platform variants stay NOT RUN.

## RFRI-P-002 — production denial, invalid evidence and delayed publication

Prerequisites: same real boundary as P-001, actual currently activated local grants,
and isolated synthetic malformed/unsupported read-source variants. No application
source-derived expected amount or fake authorization service is permitted.

Actions: exercise M01–M10 and A01–A08 through each exposed accepted-return finance
list/direct read, related attempt/result lookup and subscription/cache restoration
surface. Test only actual exposed surfaces; do not invent a new export/deep link.
Read permission alone never enables any existing export or money-mutating surface.
Pause delivery before publication, activate revocation or switch accounts, then
deliver the old successful response. Repeat through the same-device and admitted
client boundaries. Use N7, N4 and N3 as applicable.

Exact assertions: unavailable/denied outputs, field filtering before serialization,
zero private-field canary exposure, no protected frame after authority withdrawal,
cache/cursor invalidation and protected original recovery identity preservation.
An old callback cannot restore the old user's finance view or credentials. Denied
or malformed reads have zero business effects; any already legitimate prior
disclosure is recorded as prior disclosure, not retroactively undone.

Sources/scenarios: S-005–S-006 mappings. Gates: Q-SEC-04, Q-SEC-06–08,
Q-NAV-06–07; read portions of Q-DB-06/Q-RES-13. Class: whole read boundary L2–L3/L5.
Meaningful missing production protection/integration is a defect or dependency,
not a deferred-device PASS.

## RFRI-R-001 — installed read/recovery survives navigation and session changes

Prerequisites: P-001/P-002 production preconditions; an installed app with a named
OS/minimum OS/device/role; ordinary synthetic accounts, not production credentials.
List emulator/simulator runs separately from physical iPhone/iPad and other hardware
evidence. Inherit the original platform campaign rather than creating a replacement
campaign here.

Actions: open UNKNOWN as the original authorized employee. Leave via toolbar Back
and that platform's applicable system/gesture/key Back, reopen and refresh, with
one read response delayed. Switch to the denied employee and deliver the old
response. Lock/background or terminate/reopen as applicable; authenticate afresh.
The denied employee sees O_PRIVATE_CLEARED. Reauthenticate the original authorized
employee or explicitly scoped recovery supervisor, reopen offline, and read the
original UNKNOWN/ACK_SUCCESS/RECOVERED sequence. Change English/Arabic and compact/
expanded presentation while viewing the same data. No payout is performed.

Exact assertions: O_UNKNOWN, O_ACK_SUCCESS or O_RECOVERED only for the matching
authorized source snapshot; original identity and history persist; private UI clears
without erasing the obligation; no protected frame for the denied account; identical
currency/amount meaning in LTR/RTL; no fresh instruction, stock or money mutation.
Reopening obtains current authorized evidence and reports real master availability.
Delayed recovery never rebinds the original attempt to the new reader.

Sources: PHYS Public local interaction/recovery semantics; ORD Original history,
compatibility and recovery; OWNER directives. Original scenarios: OWN-02, RET-04,
REL-04, REL-07–08, UX-05–07. Gates: Q-NAV-04, Q-NAV-06–07, applicable Q-NAV-10,
Q-SEC-04/06, Q-UX-01–03, Q §14. Profiles: N1/N2, N4/N5/N7. Class: whole installed
read boundary L4/relevant L6 only. Native source reconstruction, full recovery,
actual payout/stock, hardware and owner acceptance remain separate NOT RUN scope.
