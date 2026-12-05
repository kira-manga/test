# Ordinary unpaid food checks after orderly Master close/reopen

**Version 1.1.0 · 6 November 2026 · FROZEN before source binding/execution · NOT RUN.**
[fixtures.json](fixtures.json) supplies the exact inputs, stable IDs and numeric oracles.

This bounded successor preserves unexecuted v1.0.0 expectations unchanged and
assigns fresh IDs 101–108. It covers ordinary unpaid non-empty checks, authorized
continuation, original edit retry and honest required-history failures. Broader
handoff, new kitchen and financial operations remain required outside this
increment, neither passed nor waived.

## Original references

Case citations use these source abbreviations and original section numbers.

| Key | Original source |
| --- | --- |
| A | [Acceptance scenarios, revision 1.2](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md): ownership, runtime/recovery and daily interface sections |
| O | [Operational specification, revision 1.2](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) |
| D | [Domain and contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) |
| P | [Production architecture, revision 3.2](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) |
| Q | [Test and quality plan, revision 1.0](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) |
| C | [Company policies and catalog, revision 1.1](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) |

[Owner independent-verification requirements](../../requirements/OWNER-DIRECTIVE.md)
and the [separate runtime campaign directive](../../requirements/OWNER-DEVICE-VERIFICATION.md)
apply throughout.

## Fixed seeds and common oracle

Every case/profile/variant starts independently with synthetic already-provisioned
local identity/configuration. Create business histories through actual production
services/storage and first assert the literal seed. Bind generated IDs, original
task/issue/actor/result/journal/outbox identities and starting revision r0 only;
never derive amounts, quantities, states or rejection oracles from implementation.

Both checks are Open, Owned by their original creator, Unpaid, refund None and
exception None. Quoted prices remain protected. Collection, command cash effect,
refund due, paid-sale finalizations and inventory restoration are zero. Money is
EGP, represented as integer minor-unit strings in fixtures. The zero-tax/discount/
service/delivery fixture is synthetic arithmetic configuration, with no fiscal
qualification claim.

| Profile | Exact non-empty check | Quantity states | Available stock after prior issues |
| --- | --- | --- | --- |
| Restaurant R | 2 burgers × 120 + 2 teas × 30 = **300 payable/outstanding**; quantity 4; two lines | Burger Preparing and Ready/Served; tea Queued and NotSent. Three issued portions/tasks | Bread 8/10; meat 1,200/1,500 g; tea leaf 98/100 g; cups 19/20 |
| Café C | 3 lattes × 80 + 2 toasts × 60 = **360 payable/outstanding**; quantity 5; two lines | Lattes Queued, Preparing, Ready; toasts Ready/Served and Ready/NotHandedOver. Five issued portions/tasks | Coffee 946/1,000 g; milk 4,400/5,000 ml; cups 17/20; bread 16/20; cheese 920/1,000 g |

Per portion: burger uses one bread/150 g meat; tea 2 g leaf/one cup; latte 18 g
coffee/200 ml milk/one cup; toast two bread/40 g cheese. Each issued portion has
one required station task; NotSent portions have none. Counts describe business
identities, not a mandated storage layout.

A **cold cycle** awaits actual production orderly runtime shutdown and confirmed
native storage close, discards runtime/in-memory domain state, and opens the same
durable store with fresh native handles. Device identity and epoch 7 stay active;
positive seeds have no intentional-stop, retirement or handover restriction.
Recover local state/current access before protected work. Cold UI authenticates
before restoring a protected view; backend recovery needs neither cashier login
nor WAN. A desktop window close with a surviving service is only a warm control.

Observe original results plus fresh authorized check, stock, task and custody/
history views. Retain unacknowledged prior work with original identities. While
Master is unavailable, preserve client drafts/pending IDs and show waiting/unknown
state; do not claim an independent commit. Current/expired cursors must repair
stale projections through pull/new authoritative snapshot.

**Every rejected/unresolved attempt has no command-specific business effects**:
no extra/changed check quantity, owner, table, stock/reservation, task, collection,
cash, refund or paid finalization. Prior evidence stays immutable; an independently
authorized denial/security audit append is allowed.

## Cases

**OFC-COLD-101 — Cold preservation.** For R and C, perform the cold cycle,
authenticate owner and retrieve list/direct-ID/fresh subscription projections.
Repeat with current and expired cursors; expiry explicitly requests a new snapshot.
Expect every seed identity, quantity, quote, commercial/preparation/fulfillment/
collection state, total, stock balance, actor, r0 and Master device/epoch unchanged.
No protected frame appears before validation. No new preparation/payment/stock
effect appears. References: A REL-01/03/04/07; Q Q-DB-02/04, Q-RES-09,
Q-NAV-06; O §§1,5,6; D §§3,4.4; P §§4.1,16,18.1,18.5,19.
Required L2/L3; L4/L6 separately.

**OFC-COLD-102 — Last edit immediately before close or followed by unrelated work.**
Append one new unsent tea (R, 30) or latte (C, 80) at r0 and await durable success.
Variant I closes without an intervening business mutation. Variant U first commits
an unrelated check on the same Master/branch, owned by the other cashier using
their own admitted session: two unsent teas for 60 (R), or two unsent lattes for
160 (C), with no task/issue/tender. Background metadata may progress under original
identities. After cold reopen, target R has three lines/quantity 5/**330**;
C three lines/quantity 6/**440**. Preserve every prior target identity/state/stock
balance; only the new line is NotSent. Variant U restores the unrelated check once
with its owner and amount; neither cashier gains ordinary access to the other's.
Both timing variants are mandatory. References: A REL-04, OWN-03; Q Q-DB-03,
Q-RES-09; O §§2,5,6; D §§3,4.4,5.2; P §§11,18.1,18.5; Q §2.
Required L1/L2/L3; L4 separately.

**OFC-COLD-103 — Ordinary permitted continuation.** Use current owner/grants and
expected revision. ADD cold-reopens the base and appends three unsent teas (R)
or two unsent lattes (C): three lines/quantity 7, payable/outstanding **390/520**.
EDIT independently prepares that ADD state before cold close, then after reopening
edits only the new wholly unsent/unpaid line: three teas to two, or two lattes to
one. Expect three lines/quantity 6 and **360/440**. No issued/started portion is
edited. MOVE independently cold-reopens the base and moves the check to the
available destination table in fixtures; only table changes, totals stay 300/360.
All variants preserve original identities, quotes, states, actors, stock and
issued portion/task counts, with zero tender/refund/finalization effects.
References: A OWN-03, REL-04; Q Q-DB-03, Q-RES-09; O §§2,3,5,6,6.3;
D §4.4; P §18.1. Required L1/L2/L3; L4 separately.

**OFC-COLD-104 — Original edit retry.** Submit case 103's ADD request, lose the reply
after genuine durable commit and retain OUTCOME_UNKNOWN/original request/r0.
Perform a cold cycle, authenticate the original active account, look up the
operation and resend it identically twice. Return the original COMMITTED
operation/result/actor/created IDs/committed revision; exactly one new line exists:
R 390/quantity 7; C 520/quantity 7, old stock/tasks unchanged. Reuse its ID with
quantity 4 (R) or 3 (C): OPERATION_PAYLOAD_MISMATCH with no effect. Reuse under the
other cashier: access denial/identity conflict, no protected original result,
retagging or new edit. References: A REL-04, OWN-02, UX-06; Q Q-DB-03,
Q-RES-02, Q-SEC-04/09; O §§2,5,6; D §§2.1,5.1–5.4; P §§7,8,18.1,18.5.
Required L1/L2/L3/L5; L4 separately.

**OFC-COLD-105 — Current authoritative access.** Independently persist original-
contract local states before cold reopen via already delegated administration:
other owner; wrong branch/company/organization; revoked/expired session; disabled
account; removed mutation permission; removed read permission; revoked client
device. Suppress hints, retain stale client allow grant/no ACK, then attempt
applicable list/direct/subscription/cache reads and a fresh one-tea/latte append
at r0. Unauthorized callers have no ordinary projection/protected frame or business
mutation. Old revoked/expired credentials remain denied. Removing mutation while
explicitly retaining own-read permits the read and denies append; removing read
clears private projections. Fresh local login requires active account/device and
current grants. Preserve prior committed evidence/actors; permitted result
recovery never grants unrestricted new work. References: A OWN-01/02/03, TAX-07,
REL-04; Q Q-SEC-01/03/04/06/09, Q-NAV-06; O §§1,2,5; D §§2.2,4.2,5.2,5.4;
P §§5,7,8,18.1; C §1. Required L1/L2/L3/L5; L4 separately. No central work.

**OFC-COLD-106 — Stale/concurrent continuation.** After cold reopen, send two
same-owner append commands at the same r0, one versus two unsent teas/lattes,
with distinct operation/new-line IDs. Run both serial orders and a recorded
concurrent barrier schedule. Exactly one commits; loser REVISION_CONFLICT has no
partial line/effect. One-unit winner yields R **330/quantity 5**, C **440/quantity 6**;
two-unit winner yields R **360/quantity 6**, C **520/quantity 7**; always three lines.
Retain seed stock, task/issue counts and actors. Retry winner using original ID/r0:
its original result only, with no merging of losing quantities.
References: A REL-04; Q Q-DB-03, Q-RES-01/02; O §5; D §§4.4,5.2,5.4; Q §§5,10.
Required L1/L2/L3/L5.

**OFC-COLD-107 — Required check/access history unavailable or inconsistent.**
After confirmed native close, preserve the clean seed and fault only a disposable
synthetic store/native read boundary: required correct line/quantity/state history
unreadable; represented burger quantity 3 versus declared 2, or latte 4 versus 3;
or required authoritative current session/activated permission evidence unreadable
while cached grant says allow. Reopen and attempt the dependent load/mutation.
Show actionable storage/recovery failure; no complete/empty normally usable
success, accepting defaults, unvalidated protected frame or dependent mutation
success. A permitted summary may be explicitly incomplete. No failed-attempt
business effect, evidence clearing, balance rewrite or destructive reset; preserve
readable evidence and clean seed. Do not prescribe whole-branch degraded policy.
References: A REL-04/10; Q Q-DB-02/06, Q-RES-09, Q-NAV-06, Q-SEC-06;
O §5; D §§3,4.4,5.2,5.4; P §§4.1,18.1; Q §2.
Required L2/L3/L5; L4 separately.

**OFC-COLD-108 — Unprovable earlier outcome remains unresolved.** Prepare case
104's actually committed ADD/lost-reply state. After orderly close, make all
conclusive authoritative evidence required to prove its result unavailable or
incoherent. Reopen and lookup/retry only the original operation under current
authorized recovery. Retain pending identity/evidence and explicit unknown/recovery
state; no fabricated success/conclusive absence, new ID/execution, duplicate line
or business effect. Restore access to coherent original evidence: recover the
same pre-fault COMMITTED operation/actor/created IDs/revision, exactly one new line,
R 390/quantity 7 or C 520/quantity 7 and unchanged stock/tasks. Another accessible
authoritative proof invalidates this fault setup rather than weakens this oracle.
References: A REL-04/10, UX-06; Q Q-DB-03/06, Q-RES-02/09; O §5; D §§5.2–5.4;
P §§18.1,18.5,19; C §8. Required L2/L3/L5; L4 separately.

## Execution layers, variants and explicit gaps

N1/N2 healthy-LAN/offline profiles are primary; apply N3 client-outage observations,
N4 duplicate/lost reply/concurrency and N5 native storage/history faults where
specified. Required **L1 unit and actual non-device production L2/L3/L5** include
protected one-device adapter, real official P2pKit LAN communication and every
applicable production native driver. Domain-only, in-memory or warm-window
evidence does not establish this increment.

Windows/macOS/Android/iPhone/iPad remain required Master/client platforms.
Reopen/authority/original retry/lifecycle require explicit relevant platform
variants. Record supported minimum OS, real driver/transport, prerequisites,
unchanged case/fixture version, source binding, revision, actual outcome and
per-variant evidence. Originals supply no exact minimum OS/device or named
cold-food-check scenario; the cited original rules supply these local obligations.

Production sources, native-close observers, callable procedures and runners
are not bound or reviewed here. Faults are observable history absence/incoherence,
not internal schemas/algorithms. Bind failure presentation to D §5.4's storage/
recovery/access contract. All tests remain NOT RUN.

Development closure requires integrated production/platform behavior, resolved
review findings and passing required unit/non-device integration. Missing code,
broken integration or failed required non-device tests remain development work.
Deferred emulator/simulator/physical/peripheral/owner runs stay separate and
individually NOT RUN/BLOCKED/FAIL until performed; physical iPhone/iPad claims need
actual devices. No compile/source-binding result is a behavioral PASS.

Central implementation/verification remains held; central-dependent N0 comparison
cannot be satisfied by a substitute. Handoff acceptance/reassignment, split/merge,
new kitchen send/start/ready/serve/cancellation/restoration/remake/printing, new
native payment/refund or approval/refusal policy, incident/write-off settlement,
replacement/full backup restore and complete 141-scenario acceptance remain
separately required outside this increment. Their preserved preparation/fulfillment
history is observed here; their broader obligations are not passed or waived.

