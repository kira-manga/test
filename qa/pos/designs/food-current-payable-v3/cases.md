# Current unpaid FOOD V3 — frozen acceptance cases

Specification `FOOD-CURRENT-V3-CASES-1`, frozen 6 November 2026, for #28/#6/#59.
Fixture version: `FOOD-CURRENT-V3-FIXTURES-1` in [fixtures.json](fixtures.json).
All execution statuses are **NOT RUN**; tested revision and execution evidence are
not yet assigned. Freeze applies to the inputs, actions, assertions and expected
outcomes below. An expectation correction requires a new version and rationale;
retain this version. This specification does not claim implementation closure,
device qualification or owner acceptance. Central work remains held.

## Requirement references

- **C3-B/R/P**: [V3 public contract](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE-V3.md),
  “Business boundary”, “Compatible protected read”, “Shared presentation and verification”.
- **C2-R/A/V**: [V2 public contract](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE.md),
  “Compatible protected read”, “Amount and presentation”, “Verification”.
- **O2/O3/O5/O6/O9/O10**: [original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md),
  §§2, 3, 5, 6, 9, 10 respectively.
- **B2/B4/B10**: [original domain contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
  §2.1 (scalars/rounding), §4.4 (order/portion/source identity), §10 (compatibility).
- **PC3/PC8**: [original company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md),
  §§3, 8 (saved prices and ordinary interface).
- Scenario IDs below refer to the [original acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md)
  and its [traceability register](../../requirements/original/POS_TEST_TRACEABILITY.csv).
  Q-gates refer to the [original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md).
- Layer and execution distinctions follow [owner independent verification](../../requirements/OWNER-DIRECTIVE.md)
  and [owner deferred device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md).

## Common fixture and observation rules

`fixtures.json` describes business inputs and exact observable postings; it is not
an invented wire schema, storage schema, admission mechanism or source validator.
Map its stable identities to the existing public selector and genuine production
records without altering the expected result. Each numerical scenario starts from
its own synthetic reset and recorded durable cut. Use currently enabled owner
credentials and admitted devices; do not use a company-admin/service identity as a
cashier. No live company, credentials, payment or central service is required.

The default read is `sales.food.check-kitchen.read`, explicitly selected version 3,
using the existing `LocalFoodQueryV1.Order`. Selector page size is 1–8; full order
membership is at most 32 portions; saved batches have 1–8 portions, at most 32
batches; an empty order has no batch. Other existing validation remains intact.
Pagination changes displayed membership only. The current amount, order revision,
portion/task/fulfillment observations and owner are one coherent current Master
read. “REFUSED” below means no successful protected read payload; it does not
invent an error enum or prescribe transport-specific text.

For successful known reads, Money is exactly `{ "currency":"EGP", "minor":"…" }`.
Successful `null` means unavailable/not applicable. A missing/corrupt/mismatched
required source produces refusal, including when the amount would otherwise be
null. No historical quote, page subtotal, local estimate or lower-version response
may substitute. Optional kitchen/delivery fields retain their existing meaning;
absence alone is not a reason to invent those observations.

Every production read, including unsuccessful and repeated reads, leaves the
recorded before/after business cut unchanged: original batch/portion identities,
net/tax/quote postings, owner/revision, stock quantities/value/reservations/issues/
reversals/waste, task/start/ready/printing work, collections/locks/attestations,
refunds and drawer cash. Inspect fresh durable records/ledger views, not only a
returned amount or mocked call count. Legitimate security/read diagnostics are
not new business effects.

## Layers and required execution

- **Supporting**: L0/L1 public codec, arithmetic, version selection and controlled
  presentation assertions. They establish these narrow contracts only.
- **Required non-device production integration**: L2/L3 and applicable L5 cases
  use actual registered production services, production durable storage, current
  authentication/source validation, the protected same-device adapter and a real
  admitted FOOD_CHECKS RPC connection. An in-memory repository, invented admission,
  demo app or scripted substitute is not a passing binding.
- **Separate device/owner campaign**: D01–D03 below apply unchanged expectations to
  installed applications, native communication and lifecycle. Record platform,
  minimum supported OS, actual OS/device, prerequisites, exact revision and result
  before claiming a run. No numerical minimum OS is supplied by the original
  requirements; use the established supported floor, never invent one or omit a
  platform. Unrun/blocked/failed remain distinct from PASS.

Use N1/N2 (WAN/central absent, LAN healthy; optional standby absent) for the required
local integration campaign. Healthy-LAN N0 is an additional baseline when the
existing isolated environment provides it, without activating central testing.
Failure schedules below specify N3/N4/N5/N7 as applicable. Run a successful
same-device protected read and admitted remote read for each required happy-path
fixture; use both paths for the security, complete-source and version boundaries.
Unavailable business states need real valid source custody to qualify integration.
If the installed profile cannot admit a particular state or interpretation, retain
its supporting expectation and record its integration gap; never fabricate an
admitted record or count a source refusal as proof of the successful-null branch.

## Frozen cases

### FCP3-001 — ordinary mixed work, complete order and historical quote

**Layer:** required L2/L3; L1 arithmetic is supporting. **Sources:** C3-B/R/P,
C2-A, O5/O6/O9/O10, B2/B4. **Scenarios/gates:** KIT-01/KIT-12, PAY-05,
TAX-04/TAX-09, Q-DB-02/Q-DB-07, Q-UX-07. **Variants:** N1/N2, both protected paths.

Load `MIX`: open, dine-in, zero collection, original six saved quantities. Live
A/B/C/D/E are respectively NotSent, Queued, Preparing, Ready/not handed over and
Ready/ordinarily Served. F is a genuinely never-sent unpaid cancellation with no
issue/task/reversal; its historical quote/quantity remain. Read displayed A/B,
then C/D/E, then a one-row page containing only F.

Each read succeeds at the fixture's current owned revision, with
`currentUnpaidPayable = EGP 19403` (194.03), independently of the page. The
historical original quote is EGP 30803; A/B alone total 15966. Neither 30803 nor
15966 is the current value. Live saved item net is 17020 and tax is 2383;
17020 + 2383 = 19403. Preparation/service does not mark the check paid or zero.
Bread remains 6, meat 900 g, four issued portions/tasks remain four, collection
remains zero and the fixture drawer remains EGP 100000. On an independently
reset all-ordinary-sent variant, the five live portions stay chargeable; V3 remains
19403. V2 is null for both mixed/sent variants (FCP3-008).

### FCP3-002 — saved item-net/tax rounding, never per-row repricing

**Layer:** supporting L1 and required L2/L3. **Sources:** C3-B, O10, B2.
**Scenarios/gates:** TAX-04, Q-DB-02, quality plan §6. **Variants:** N1/N2;
unchanged expectations on each supported production money/storage target.

Load `ROUND`: one three-portion saved batch at exclusive EGP 3.335 per quantity,
with original posted net 1001 and tax 140, plus one exclusive EGP 3.25 quantity
with posted net 325 and tax 46. Required ordinary NotSent/Queued/Preparing/Ready-
Served histories are complete. Read a page omitting at least one member of the
three-portion batch and then all pages.

Current and historical quoted amount are exactly EGP 1512; original net/tax
postings remain 1326/186. Independent half-up boundaries are 3 × 3.335 = 10.005
→ 10.01 net, 10.005 × 14% = 1.4007 → 1.40 tax, and 3.25 × 14% = 0.455 → 0.46.
Do not round each of the three unit prices and taxes afresh: 3 × (334 + 47)
would incorrectly turn that batch's 1141 into 1143. The read sums the saved
postings once. The standalone `MIX` inclusive 29.99 saves net 26.31/tax 3.68;
its inclusive tax is not added twice. Supporting baseline: inclusive 114 plus
exclusive 100 at illustrative 14% is net 20000, tax 2800, gross 22800, not 24200.
The rate is synthetic, not a selection of a universal legal tax rate.

### FCP3-003 — genuine never-sent cancellation, all-cancelled and empty zero

**Layer:** required L2/L3; supporting L1 state variants. **Sources:** C3-B/R,
C2-A, O3/O5/O6, B4. **Scenarios/gates:** KIT-03/KIT-09, TAX-03,
Q-DB-02, quality plan §§5–6. **Variants:** N1/N2; N4 duplicate read/reply.

Use the independent `PRE` fixture with all six quantities never sent. Before any
cancellation the current amount is EGP 30803. Apply one ordinary unpaid pre-send
cancellation of F through its genuine supported production workflow; retain its
original quantity/batch history. Read: current EGP 19403, historical EGP 30803.
Then reset and genuinely cancel every quantity before send. Read: known EGP 0,
historical EGP 30803, all six original identities retained. Stock stays bread 10
and meat 1500 g; no issue/task/reservation/reversal/collection/refund is created
by these unpaid pre-send cancellations or the reads.

A separate `EMPTY` open uncollected check has no portions or saved batch and reads
as known EGP 0, not null. V2 also returns the same known amounts for these proven
pre-send/empty fixtures. Contrast a valid sent-then-cancelled history: it is null
(FCP3-005), never treated as genuine never-sent removal just because its displayed
preparation state says cancelled. Inconsistent evidence refuses (FCP3-006).

### FCP3-004 — later catalog price activation preserves saved work

**Layer:** required L2/L3. **Sources:** C3-B, C2-A, O3/O10, PC3, B2/B4.
**Scenarios/gates:** TAX-01/TAX-03, KIT-09, Q-DB-02. **Variants:** N1/N2/N7.

Start with `MIX` and then activate the fixture's locally valid later price revision
for A: inclusive EGP 171 instead of 114. Read the existing check before and after
activation. Current remains EGP 19403 and historical quote EGP 30803; saved A
stays net 10000/tax 1400/gross 11400 with its original revision. F's cancelled
original batch remains present. No old saved quantity is silently repriced.

Use the same activated catalog to save a separate new check containing one A:
its new batch net/tax/gross are 15000/2100/17100 and its current amount is 17100.
This control demonstrates actual activation without rewriting the older check.
Read-only price display never creates an issue, reservation or collection lock.

### FCP3-005 — valid unavailable states preserve the actual obligation

**Layer:** supporting L1; required L2/L3 for each genuinely admitted valid state.
**Sources:** C3-B/R, C2-A, O5/O6/O9, B4. **Scenarios/gates:** KIT-03–07/KIT-10/
KIT-13, PAY-02/PAY-04/PAY-05/PAY-09/PAY-12, RET-08, TAX-09, Q-DB-02.
**Variants:** N1/N2. Reset each row; never combine independent states to hide a gap.

For an otherwise valid owned read with complete source/history closure, each
following variant succeeds with the mandatory `currentUnpaidPayable:null`:

| Variant | Preserved observation |
| --- | --- |
| U01 collection-locked | Existing locked payable/attempt/reservation remain authoritative |
| U02 partly paid | `PART300`: real collection 10000, original served obligation 30000, remaining 20000; no extra collection |
| U03 paid | Actual coverage/paid records remain; no new sale, stock issue or refund |
| U04 money outcome unknown | Original attempt/attestation and unknown outcome remain unknown |
| U05 closed check | Existing closure/incident/financial records remain unchanged |
| U06 actually picked up | Actual pickup and any payment/approved exceptional-release history remain; not ordinarily Served dine-in |
| U07 sent cancellation requested/unknown start | Actual issue and unresolved cancellation remain; no restock or guessed waiver |
| U08 sent then verified cancelled before start | Genuine original issue/reversal history remains; it is outside V3's never-sent exclusion |
| U09 discarded after start/waste | Previously issued ingredients remain consumed; no additional negative issue |
| U10 remake/compensation | Original and replacement/charge/approval links remain; no doubled charge or implicit resolution |
| U11 unresolved charge decision | Decision remains unresolved; a UI advisory cannot establish an amount |
| U12 unsupported monetary interpretation | Supporting projection of otherwise valid complete observations is null; do not invent an admitted charge/discount profile |

`PART300` begins as open ordinary Ready/Served with zero collection: V3 is known
30000. After genuine partial collection of 10000 its V3 value is null, although
the real remaining obligation is exactly 20000. Null is not either of those
numbers, zero, write-off or permission to collect. If a row cannot be constructed
through the installed genuine source/profile, record the required integration
case as unbound/blocked; supporting null alone is not integration evidence.
Unsupported or malformed stored records never bypass FCP3-006's source guards.

### FCP3-006 — complete genuine sources required, even off page or null

**Layer:** required L2/L3/L5, with controlled corruption only in disposable
synthetic data. **Sources:** C3-R, C2-R, B4. **Scenarios/gates:** OWN-03,
KIT-09, REL-10, Q-DB-02/Q-DB-06, Q-SEC-07. **Variants:** N1/N2/N5, both paths.

Begin from a successful `MIX` cut. Reset independently for these failures while
requesting only A/B: missing off-page original batch/quote; a portion linked to a
batch from another order/company; missing/duplicate/extraneous complete membership;
missing or mismatched required issued-portion/recipe/task/current-stock relation;
corrupt exact money posting or source identity. Also test a displayed never-sent
cancellation contradicted by its required original sent/issue history. Induce a
required source read failure before a successful payload can be released.

Every inconsistent/missing/corrupt required-history variant is REFUSED; it does
not succeed with null, 0, 15966 or the original 30803. Current amount, owned order
and kitchen/delivery observations cannot be assembled from separately trusted
pages or different cuts. No lower-version retry follows. Repeat a missing
required-history fault on an otherwise valid U01/U02 null fixture: it still
refuses, proving that financial unavailability cannot skip source/security checks.
Genuine valid sent-cancellation history is U08 null, not this contradiction case.
Existing synthetic records remain intact; a read failure does not repair history.

### FCP3-007 — unchanged bounded profile and page-independent total

**Layer:** supporting L0/L1 bounds; required L2/L3 admitted maximum fixtures and
source-failure variants. **Sources:** C3-R, B2/B4. **Scenarios/gates:** OWN-03,
Q-DB-07, Q-SEC-07. **Variants:** N1/N2, both paths.

`FULL32` has 32 portions in 32 one-portion saved batches, each original net 100,
tax 14, gross 114. All are ordinary open/uncollected work. Read page sizes 1 and
8 across the complete order: current and historical are EGP 3648 on every page;
a full eight-row page represents only 912. Reset to the alternative maximum
batch-size profile: the same 32 portions in four eight-portion batches, each
posted 800/112/912. It also reads 3648 on every page.

Selector page sizes 0 and 9 refuse with the existing validation; malformed/
oversized selectors and wrong owned IDs retain their previous refusal. Deliberate
stored-profile corruptions containing 33 portions, a 9-portion saved batch,
33 batches, an empty saved batch, or a batch on an empty order never produce a
known partial total. Exercise their existing source/bounds refusal, without
inventing an ordinary write that admits out-of-profile records. Exactly 32/8/32
is valid only with genuine complete history; the numeric limits are not source
proof. Missing a last off-page member refuses as in FCP3-006.

### FCP3-008 — strict V3 result and unchanged older wire observations

**Layer:** supporting L0/L1 codec; required L3 actual registered older reads.
**Sources:** C3-R/P, C2-R/A, B2/B10. **Scenarios/gates:** REL-08,
Q-SEC-07/Q-RES-13. **Variants:** native/JVM codec targets; production N1/N2.

For the same genuine fixture, use the installed public versioned codec/read,
never relabel a V2 response as V3. V3's exact top-level field names remain `food`,
optional `kitchen`, optional `delivery`, mandatory nullable
`currentUnpaidPayable`; valid null and EGP 19403 Money are accepted. Money uses
string minor units. Existing nested observations and their validation remain.

Independently replace only the current amount in a valid result with: missing
field; unknown extra top-level or Money field; non-object amount; missing currency
or minor; numeric rather than string minor; fractional minor string; 64-bit
overflow; mixed currency against the EGP order. Each malformed result refuses.
Malformed required `food`, malformed present kitchen/delivery, duplicate fields
and bounded-frame violations retain the existing refusal. An absent optional
field remains absent; do not fabricate its native custody or observation.

Version 1 and legacy retain their existing field shapes (no newly introduced
current amount), bounds, source/security validation and financial/preparation
observations. Version 2 retains its mandatory nullable amount: `PRE` after F's
cancellation = 19403, `EMPTY` = 0, `MIX`/ordinary sent work = null. No V3 change
widens the V2 current-amount boundary, clears genuine unresolved decisions in an
older read, or replaces its existing amount with a served-work estimate. The
route-free Add contract remains intact; this read extension adds no Add route.

### FCP3-009 — actual advertisement, one version selected, no fallback

**Layer:** supporting selection checks plus required registered L3 integration.
**Sources:** C3-R/P, C2-R. **Scenarios/gates:** REL-03/REL-08,
Q-SEC-01/Q-SEC-07/Q-RES-13. **Variants:** N1/N2/N3/N4, both protected paths.

The actual registry and restricted admitted FOOD_CHECKS profile explicitly
advertise version 3. Select the highest installed supported advertised read
before dispatch: available 3/2/1 → 3; 2/1 → 2; 1 → 1; only legacy → legacy.
An unsupported newer advertised version does not displace supported 3. Each
application read action dispatches one request with the selected version and
unchanged selector. The existence of a codec or UI hint is not advertisement.

Reset with advertised 3 plus available 2/1/legacy. On chosen 3's denial, transport
failure, malformed/truncated result or required-source unavailability, no 2/1/
legacy read is attempted and no historical/page/cached amount becomes current.
A successful version-3 null remains null. Version 3's absence permits choosing
2 before dispatch; failure of that selected 2 still does not retry 1/legacy.
For `MIX`, chosen 3 is 19403, chosen 2 is null, and chosen 1/legacy leaves current
unknown. Losing v3 advertisement at reconnect requires a fresh selection for a
new read action, never reinterpretation of an already chosen failed request.

### FCP3-010 — shared localized presentation preserves amount meaning

**Layer:** supporting controlled shared-presentation checks; genuine installed
application binding is separate D01. **Sources:** C3-P, C2-A, O10, PC8.
**Scenarios/gates:** UX-05, Q-UX-01/Q-UX-02/Q-UX-03, Q-NAV-07.
**Variants:** English LTR/Arabic RTL, compact/expanded, language switch.

An explicitly selected valid V3 `MIX` response shows current EGP 194.03 separately
from the clearly historical original EGP 308.03. Numeric/currency meaning is
unchanged in Arabic and after language/size changes. Do not use visible A/B's
159.66. With valid `EMPTY` show known 0.00; with U01/U02/V3 null show unknown or
not available in both languages, not 0.00 or 308.03. Approved localized wording
may vary; the frozen oracle is the distinct current/historical meaning and exact
Money value, not an invented literal translation.

V2 pre-send legacy presentation validation remains available for its known
194.03 response. V2 `MIX` null stays unavailable. Prepared-work presentation is
permitted only when selected version is explicitly 3; an unsolicited UI hint or
prepared V2-shaped response cannot enable it. Wrong order/revision, malformed or
refused input does not show a verified current amount. Logout/account switch/
permission removal clears owner-private current and historical values; rotation
or reentry does not dispatch a stock/payment action.

### FCP3-011 — current employee/session/device/owner and Master authority

**Layer:** required L2/L3/L5; UI isolation additionally D02.
**Sources:** C3-R/P, C2-R, O2, B4. **Scenarios/gates:** OWN-01–03/OWN-07,
TAX-07, CFG-05, Q-SEC-01/Q-SEC-03/Q-SEC-04/Q-SEC-06/Q-SEC-09.
**Variants:** N1/N2/N7; protected adapter and actual admitted RPC.

Owner A with current local employee session/device/grant reads `MIX` = 19403.
Independently repeat after employee disable, session revoke/expiry or device
retirement/admission removal, and with another owner, branch, company or
organization identity. Kitchen/courier assignment accounts, company-admin login,
admission-only identity and Master-service credentials do not acquire the
owner-private financial read. Each unauthorized request is refused without
successful owner/order/amount disclosure or business mutation. A guessed direct
order ID and altered client scope cannot bypass the check.

Activate a local permission revocation before the next disclosure/read and verify
both paths deny; refreshing/reconnecting does not resurrect the old session or
cached amount. An accepted handoff preserves historical actors; the previous
owner loses ordinary access and the newly authorized owner receives the same
current 19403. Discovery, stale cached capability and a returning retired Master
do not authorize the read or produce a verified amount. A current authenticated
caller reads only from the actual active Master, including one-device operation.

### FCP3-012 — one current cut under changes, no merged or stale result

**Layer:** required L2/L3/L5. **Sources:** C3-R, O2/O5, B4.
**Scenarios/gates:** OWN-04/OWN-05, KIT-06, Q-RES-01, Q-DB-02.
**Variants:** N1/N2/N4; deterministic bounded schedules, no timing sleeps.

Start `MIX` at revision 41, current 19403. Race the read with a genuine pre-send
cancellation of live A, which commits revision 42 and current 8003 while the
historical quote remains 30803. A read returns the complete permitted tuple
(41, A still NotSent, 19403) or (42, A genuinely cancelled, 8003), matching its
actual cut. It never pairs revision/owner/portion facts from one cut with an
amount or kitchen/delivery observation from another. Both results obey current
source closure and authorization for their cut.

In a separate ordinary preparation-only transition, an acknowledged B start
changes its task/order observations at the committed revision; the current
amount remains 19403. Read all pages after the committed cut and verify the
new observations/amount come from that cut, including off-page quantities.
Separate queries, a stale client quote or lower versions cannot complete a
partly failed response. A read itself does not advance either transition.

### FCP3-013 — real local RPC loss, partition, retry and source fault

**Layer:** required L3/L5. **Sources:** C3-R, C2-V, O5.
**Scenarios/gates:** REL-01/REL-03/REL-04, KIT-02,
Q-SEC-02/Q-RES-02/Q-RES-04. **Variants:** N1/N2/N3/N4/N5.

Use the real admitted FOOD_CHECKS connection with WAN/central and standby absent.
Ordinary `MIX` reads succeed as 19403 from the current Master. Lose or truncate
one reply; repeat the same read action explicitly at the selected version,
without lower-version fallback or a new kitchen/payment operation. Repeated read
of an unchanged cut gives 19403 with unchanged four issues/tasks and cash/stock.
An explicit later read is a fresh current read, not replay of a historical quote.

Partition the client from Master: no verified current value is estimated from
cache, page or UI; truthful unavailable/failure is shown. Another still-connected
client remains able to read. Reconnect with fresh current identity and read the
actual committed cut. A current required source/storage fault refuses as in
FCP3-006; it cannot masquerade as a successful null or trigger a lower version.
No signaling/relay/central dependency is invented for provisioned healthy LAN
reads. Failed native tools remain unrun/blocked variants, not supporting passes.

### FCP3-014 — restart and coherent local backup retain saved obligations

**Layer:** required L2/L3/L5; real OS termination/reopen is separate D02.
**Sources:** C3-R/P, C2-V, O3/O5, B10.
**Scenarios/gates:** REL-04/REL-08/REL-09/REL-10,
Q-DB-02/Q-DB-09/Q-DB-10, Q-RES-08/Q-RES-09/Q-RES-10.
**Variants:** N2/N5; approved local recovery only, no central phase.

After a successful `MIX` read, terminate/restart its production Master/service
and storage process through the supported local mechanism. Fresh authorized
sessions read 19403 and historical 30803 at the durable cut; all original
batch/portion/issue/task/actor relationships and the fixture stock/cash are
retained. A stopped Master produces unavailability, not cached current success.
The read creates no operation/stock/payment to make restart appear successful.

Create/restore a supported coherent synthetic local backup into an isolated
qualified target, with its own admitted identity and fresh sessions. Complete
cut restores `MIX` = 19403 and its original sources. A corrupt/truncated/mismatched
backup or an incomplete required source cut never yields a guessed amount or
claims a zero-loss restore; invalid restore retains the previously usable state
according to its established recovery contract. Old bearer sessions do not
resurrect. Record actual backup coverage and any unreplicated tail; no copied
live files or fake central service count as recovery integration.

### FCP3-015 — displaying a known amount grants no side effects or authority

**Layer:** required L2/L3; controlled UI hints are supporting.
**Sources:** C3-B/P, C2-A, O5/O6/O9.
**Scenarios/gates:** KIT-01/KIT-12, STK-01/STK-03, PAY-02,
Q-SEC-05/Q-DB-02. **Variants:** N1/N2; both protected paths.

Give a genuinely current owner the existing read grant while Send/collection/
stock/approval actions are denied by established permissions. Read `MIX`, request
different pages and refresh the shared current-amount presentation repeatedly.
The value is 19403; no ingredient reservation/issue/restoration, new task/start/
print instruction, financial lock, payment/refund or drawer movement appears.
An application hint that an amount is known cannot authorize a direct prohibited
Send/payment/stock action; those actual requests refuse with no business effect.
Do not create a collection just to display outstanding money. Route-free Add
and all original quantity/stock/current-approval rules remain authoritative.

## Separate unchanged device variants

### FCP3-D01 — installed localized owner check

Bind FCP3-001/003/005/008/009/010/015 in real installed shared applications using
genuine Master/persistence. Windows, macOS, Android phone/tablet, physical iPhone
and physical iPad must retain the same exact known/null/refused and version
semantics. Android emulator and iOS simulator are separately recorded early
runs; they do not replace physical iPhone/iPad evidence. Exercise English/Arabic,
compact/expanded/rotation, touch/keyboard where available and text scaling. Record
actual minimum OS/platform/device/build and current/historical semantic values.
No real terminal charge, printer action or drawer opening is needed to read.

### FCP3-D02 — device lifecycle and owner-private data

Bind FCP3-010/011/013/014 on required native Master/client roles: account switch,
logout/revoke, mobile background/manual lock/force-stop/reopen, and desktop UI
close/service restart under each supported hosting contract. Unavailable hosting
is shown truthfully; reopening authenticates and reads the current coherent cut.
No protected amount flashes for the next account and no read repeats stock/money
work. Record physical OS lifecycle observations; a simulated callback is only
supporting. Include Arabic/English native navigation without weakening security.

### FCP3-D03 — native admitted LAN interoperability and acceptance

Bind FCP3-001/006/009/011/013/015 across required Master and admitted client
platforms with central/WAN and optional standby absent. Record actual qualified
native P2pKit profile, roles and topology; verify explicit v3 advertisement,
current source authorization, one chosen version, off-page 19403 and no fallback.
Use supported risk-based platform pairings for this read extension; retain the
original wider 25-pair core-workflow campaign. Owner hands-on confirmation is
separate from automated/device evidence and does not turn unrun cases into PASS.

## Requirements questions and execution gaps

No unresolved business decision remains in the frozen supported V3 cases.
The public clarification selects null for otherwise valid complete observations
with unsupported monetary interpretation. Actual admission of a charge/discount,
picked-up exception, remake or other unsupported source shape is not promised by
this design; record any such unreachable production binding as a verification
gap, not a new supported fixture or a successful-null integration pass.

Before execution, record genuine fixture admission/bindings, supported OS floors,
exact production revision and appropriate runner/device capabilities. These are
execution prerequisites, not permission to change the expected business outcomes.
This focused extension does not replace the original 141 scenarios or Q-gates.
