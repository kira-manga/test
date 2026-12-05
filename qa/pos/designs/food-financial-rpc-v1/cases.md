# Frozen FOOD financial RPC cases — version 1

All 32 cases start at `NOT RUN`. Source/layer/profile abbreviations, complete
business-cut assertions and runtime identity binding rules are in
[README.md](README.md); numeric data are in [fixtures.json](fixtures.json).
Each listed mutation or schedule is a required finite variant. No test execution
or stronger qualification is implied by this specification.

## FFRC-001 — Explicit profile selection stays fixed

**Sources:** CF Fixed scope; PS exact lifetime; TG §8; AS REL-03; Q-SEC-01/02.
**Layers/profiles:** S, R, U, D; N2, N3.

Attach the ordinary `FOOD_CHECKS` profile to actual connection L1. Open financial
UI/navigation and restore a stored financial journal entry. Neither action may
change L1's profile or make its financial Execute/Lookup callable. Explicitly
select `FOOD_CASH_FINANCIAL` for a separate actual connection with proper current
admission. Observe its named version-1 Read/Execute/Lookup business procedures and
the CF key/variant allowlist. Supply a conflicting profile assertion in request
data: the registered procedure's fixed profile wins. Reconnect/restore cannot
silently upgrade the old attachment or supply native Start through a normal result.
Expect no business mutation from profile discovery or refused selection.

## FFRC-002 — A shared command key does not admit another canonical body

**Sources:** CF Fixed scope and Failure; DC §§5.1/5.4; AS PAY-11; Q-SEC-07/09.
**Layers/profiles:** S, P, R; N2, N4.

Use an otherwise authorized owner and complete valid sources. Confirm the admitted
membership is exactly `sales.food.stock` /2 with `Financial(BeginCollection)` or
`Financial(FinalizePaid)`, and `sales.food.payment` /1 with `ApplyOriginal`.
Submit a well-formed canonical `RecordOriginal` under the shared payment /1 key;
then the shared stock /2 canonical Draft, Add and Send bodies. They must be refused
before business dispatch even though their key/version is shared with an admitted
body. Repeat RecordOriginal with an operation ID already used by ApplyOriginal:
it cannot adopt the original result or capture another payment. Also refuse
`sales.food.financial` /1 and direct excluded handoff/refund/UNKNOWN-resolution/
approval/physical-Start requests. Expect the full unchanged business cut and no
private result, manufactured native source or accepting fallback.

## FFRC-003 — Select one advertised read version without fallback

**Sources:** CF read table; PV3 Compatible protected read; AS REL-08, UX-06;
Q-RES-13, Q-SEC-07.
**Layers/profiles:** S, P, R, U; N2, N3, N4.

With MIXED uncollected and read versions 1/2/3 advertised, issue one kitchen read
using /3 and observe current payable 57,013. With only 1/2 advertised select /2;
with only /1 select /1, preserving each older shape/meaning. For chosen /3,
separately cause denial, transport failure, malformed output, unavailable required
source and a valid null amount. Observe zero lower-version requests, zero legacy
financial calls and no replacement of null by a historical or /2 amount. The
same rule applies after reconnect. Unsupported versions are safely refused and
cannot mutate stock, collection or payment.

## FFRC-004 — Begin locks the complete saved quote and reserves only unsent work

**Sources:** CF Financial behavior; OP §§3, 5, 6.1, 9–10; DC §4.4;
AS KIT-12/15, TAX-03/04; Q-DB-03, Q-RES-02.
**Layers/profiles:** P, R, U, D; N0, N1, N2, N4.

Start MIXED with current owner A, open cash session CA, applicable kitchen support
and current COLLECTION_BEGIN. Activate later catalog prices of 15,000 per portion;
keep its saved original quote unchanged. Review and submit the exact original
order/session revisions through stock /2 Financial(BeginCollection).
Expect one collection lock for net 50,011, tax 7,002, payable 57,013. On-hand
remains bread 7/meat 1,050 g; reservation becomes 2/300 g; available becomes
5/750 g. The three original issued portions, issue IDs and tasks remain unchanged.
Expect no payment fact/cash movement/new kitchen task or issue, and no native
Start capability in the reply. In NEVER_SENT_CANCELLED, payable is 45,606 and
reservation is exactly 1/150 g; the excluded original P5/MD history remains intact.

## FFRC-005 — Shortage and unavailable kitchen cannot produce a partial lock

**Sources:** CF Financial behavior; KA; OP §6.1; AS STK-01/02/03/04, KIT-15;
Q-DB-03, Q-RES-01.
**Layers/profiles:** S, P, R, D; N2, N4.

SHORTAGE has one available bread unit but two unsent portions need two; meat is
sufficient. Submit Begin. Expect no lock or new reservation, no partial meat
reservation, unchanged bread on-hand/available 1 and meat 1,050 g, and no capture.
Repeat with otherwise sufficient MIXED stock but unavailable applicable kitchen
execution support: previously allowed blocked drafts do not authorize collection.
For LAST_UNIT, A/B each own a distinct valid one-portion check and concurrently
Begin against bread 1/meat 150 g. Exactly one may lock/reserve 1/150 g; available
becomes 0/0 while on-hand remains 1/150 g. The other check stays unlocked/unpaid
without partial effects. Explicit deny/manager permissions cannot bypass shortage.

## FFRC-006 — Positive and zero finalization permissions are distinct

**Sources:** CF Financial behavior; OP §§7, 9; DC §4.6; AS PAY-02, KIT-15;
Q-SEC-06, Q-DB-03.
**Layers/profiles:** S, P, R, U, D; N2, N7.

Use the genuinely authorized nonempty ZERO saved quote and, independently, fully
covered positive MIXED. Complete valid Begin prerequisites before varying only
finalization grants. For each quote run four grant sets: positive only, zero only,
both, neither. ZERO succeeds exactly when COLLECTION_FINALIZE_ZERO is current;
MIXED succeeds exactly when COLLECTION_FINALIZE is current. The other permission
does not substitute. ZERO creates one truthful zero-payable paid document, no
payment fact or cash effect, and retains unsent reservation 2/300 g with on-hand
10/1,500 g and available 8/1,200 g. Its stock cost is not erased. Refusals leave
their pre-existing lock, reservation, payment and cash cut unchanged. A Client paid
flag or claimed zero cannot change the saved positive quote's permission class.

## FFRC-007 — Apply exactly one genuinely retained original cash fact

**Sources:** CF Financial behavior; OP §§4, 9; DC §§4.6–4.7; AS PAY-03/04,
CASH-06, KIT-12; Q-DB-03, Q-RES-02.
**Layers/profiles:** P, R, D; N0, N1, N2, N4.

MIXED is collection-locked. A genuine L1 native source already retains RM/AM for
M/CM/CA/A: received 60,000, actual change 2,987, usable confirmed collection
57,013. With current COLLECTION_ATTEST and exact original ownership/source,
submit ApplyOriginal. Expect one application/allocation of 57,013 and one source-
linked net cash movement 57,013; recorded drawer becomes 157,013. Preserve original
received/change, actor, recording, attempt and cash custody identities. Expect
zero fresh Start/RecordOriginal/provider calls, no cash-change double subtraction,
no extra stock/task effects and no paid document until valid Finalize. Repeated
native notification cannot make a new original or application. DATA fixtures
cannot establish that this source was genuinely native-retained.

## FFRC-008 — Partial, not-paid and unknown facts do not cover a paid sale

**Sources:** CF Financial behavior and Failure; OP §§5, 7, 9; AS PAY-02/04/05,
STK-08; Q-RES-09, Q-DB-03.
**Layers/profiles:** S, P, R, U, D; N2, N4, N5.

PARTIAL owes 30,000. Apply its genuine confirmed original received 12,000/change
2,000: collected is 10,000, remaining 20,000, recorded drawer 110,000. Finalize
must not create a paid document. Sent stock remains bread 9/meat 1,350 g; this
lane creates no incident, restoration or second issue. Current unpaid-payable /3
is null after partial collection; Collection still shows the actual remaining
20,000. Separately use a not-paid and an unknown original outcome: neither can
be upgraded to confirmed 30,000; usable confirmed coverage is zero, remaining
30,000, no paid document or fictional cash. Preserve original physical evidence
and unresolved reservation. An unsupported outcome/refusal source stays unavailable
with no false ACK; this lane never resolves UNKNOWN or requests another charge.

## FFRC-009 — Finalize actual coverage without new money, issue or fulfillment

**Sources:** CF Financial behavior; OP §§5, 6.1, 9–10; AS KIT-12/15,
PAY-02/03, TAX-03/04/09; Q-DB-03.
**Layers/profiles:** P, R, U, D; N0, N1, N2, N4.

After one MIXED original application, independently observe exact confirmed
coverage 57,013 and current positive finalization permission. Submit the exact
normalized Financial(FinalizePaid). Expect one paid document with net 50,011,
tax 7,002, gross 57,013 and five original chargeable portions. Original quote,
tax rounding, collector/custody attribution and payment received/change remain
unchanged. Finalize cash delta is zero; drawer remains 157,013. Stock remains
on-hand 7/1,050 g, reserved 2/300 g, issued 3/450 g. Unsent preparation stays
pending, and existing preparation/served states are not invented or repeated.
No implicit fiscal success, delivery, refund, Send or stock release is asserted.

## FFRC-010 — Duplicates and concurrent same-original submissions conserve effects

**Sources:** CF Journal continuity; DC §§5.1–5.3; OP §5; AS REL-04,
KIT-12/15, PAY-04; Q-RES-02, Q-DB-03.
**Layers/profiles:** S, P, R, U; N4, N5.

For each of Begin, ApplyOriginal and FinalizePaid run two identical sequential
deliveries, then an independent pair of identical concurrent deliveries coordinated
before first settlement. Preserve each operation ID, original actor, full canonical
body and digest. Expect one original authoritative result per operation, one lock,
one unsent reservation 2/300 g, one application/net movement 57,013, one paid document
and unchanged original issues. Fresh connections observe drawer 157,013 after the
full sequence. Lost replies/restart cannot add effects. Two genuinely different
operation IDs are not automatically transport duplicates: the current business
lock/source consumption must prevent a second application or repeated finalization.

## FFRC-011 — Retained recovery requires the complete original semantic identity

**Sources:** CF Journal continuity; DC §§5.1/5.4; TG §8; AS OWN-01/02,
REL-04/08; Q-RES-02, Q-SEC-09.
**Layers/profiles:** S, P, R, U; N2, N4, N5.

Commit each admitted command, then Lookup its exact original identity. Independently
change one coordinate: branch/company/organization, original actor A to B, operation
ID, command/version, form version, canonical target/body, original target/session
revision, or semantic digest. A different operation ID can only return its own
qualified absence/unavailability; changed content under the committed original ID
is conflict/denial, never adoption. Specifically change Begin to Finalize under the
same stock /2 key: shared key equality does not establish original-body identity.
Expect no original private payload for wrong identities and zero write/capture/
Stage/fallback calls. A properly rotated current credential can change transport
authentication only when genuine original-source continuity remains qualified;
it cannot change the original actor/body or adopt another native lifetime.

## FFRC-012 — Payment source coordinates and native custody are indivisible

**Sources:** CF Financial behavior and Journal continuity; PS; CI; DC §§4.6, 5.4;
AS OWN-02/03, PAY-04; Q-SEC-01/04/09.
**Layers/profiles:** S, P, R; N2, N3, N4.

From the valid retained MIXED original, independently substitute another order,
collection, cash session, attempt, recording identity, original actor or native
source/lifetime. Also provide a byte-for-byte equal DTO/digest from local storage,
a descriptor-only peer, an unscoped callback and same-key successor L2 with a
repeated generation. None qualifies RM owned by genuine L1. Expect no accounting,
cash capture, private original/result payload or accepting identity repair.
The genuine source remains retained, unapplied and attributed to A/CA/RM. Supplying
A's IDs from B's current session cannot inherit A's authority. Current admitted
device identity by itself cannot replace the original employee credential.

## FFRC-013 — Missing and unsupported refusal originals remain unresolved

**Sources:** CF Journal continuity and Failure; PS evidence boundary; AS PAY-04,
REL-10, UX-06; Q-RES-09, Q-DB-06.
**Layers/profiles:** S, P, R, U; N2, N3, N5.

Use three distinct source states: absent, present but unqualified, and a retained
original refusal whose source cannot be qualified by the supported carrier.
Attempt ApplyOriginal and exact retained Lookup. Expect unavailable/deferred
observations, zero business dispatch that accounts money, zero replacement source/
preparation/identity, zero validated terminal acceptance and zero application ACK.
Preserve the exact unresolved journal, native fact/refusal evidence and any existing
lock/reservation. Do not return a successful empty pending list, guessed zero,
NOT_RECORDED from transport failure or a delivered refusal merely because it has
matching DTO fields. A supported, genuinely qualified original is a separate
positive fixture, not grounds to weaken this case's absent-source expectations.

## FFRC-014 — Own reads and non-mutating originals use their current read rights

**Sources:** CF read table and Financial behavior; MA; OP §2; CP §§1–2;
AS OWN-03/07, CFG-06; Q-SEC-06.
**Layers/profiles:** S, P, R, U; N2, N7.

With ORDER_READ only, A may read own checks/exact Order, compatible kitchen and
own Collection. Payment AttemptRecording/Original/OwnPending and paid Receipt are
denied without their separate grants. Add CASH_READ: own exact payment projections
are allowed, with no other owner's originals. A non-mutating pending/already-applied
ApplyOriginal outcome uses current CASH_READ and exact original ownership/source;
disclosing a retained operation also requires current original-recovery access.
It does not require COLLECTION_ATTEST merely because the entry is Execute.
Actual new accounting still requires COLLECTION_ATTEST. Remove CASH_READ while
leaving COLLECTION_ATTEST: private read outcomes are denied. B's broad grants do
not reveal A's check, collection, attempt, pending originals or retained operation
by list/direct ID. All successful reads are side-effect free; unavailable is not
a successful empty list. Unqualified original outcomes retain FFRC-013 behavior.

## FFRC-015 — Receipt authority is separately scoped and minimizes identities

**Sources:** CF read table; OP §2; DC §6; CP §2; AS OWN-10, TAX-07,
CFG-06; Q-SEC-04/09.
**Layers/profiles:** S, P, R, U, D; N2, N7.

Use MIXED's immutable paid receipt. B has explicitly scoped R1 RETURN_RECEIPT_LOOKUP
but no ORDER_READ/CASH_READ for A's resources. The bounded Receipt selector may
return its necessary immutable receipt items/net/tax/gross 50,011/7,002/57,013.
It excludes original cashier, custody and payer identities. B still cannot read
A's active check, Collection, Original/OwnPending or retained operation. Remove the
receipt grant while keeping ORDER_READ: Receipt is denied. Keep the grant but
change its branch/company scope, request another organization, or exceed the
bounded projection: deny without disclosure. Revocation before serialization
prevents receipt publication. This case executes no return or refund.

## FFRC-016 — Discovery and read membership stay narrow under shared keys

**Sources:** CF read table and Failure; DC §6; AS CFG-06, OWN-07;
Q-SEC-07, Q-SEC-06.
**Layers/profiles:** S, P, R; N2.

With current INVENTORY_QUANTITY_READ, an exactly empty
`stock.normalized.profile` /2 discovery request may return its scoped profile.
Missing grant, a nonempty selector/body or incompatible version is refused without
dispatch or private data. Under each shared FOOD read key submit an otherwise
valid canonical menu, station, claim or resolution selector rather than an admitted
own Order/Collection/Receipt/AttemptRecording/Original/OwnPending selector. Shared
key equality cannot enable it. Observe zero business side effects and no hidden
cost, other-owner financial data, native capability or implicit write authority
from successful discovery. Malformed/oversized input cannot widen the selector.

## FFRC-017 — Current unpaid observations require complete original sources

**Sources:** PV3 Business boundary and Compatible read; KE; OP §§3, 5–6, 10;
AS TAX-03/04, KIT-12, OWN-03; Q-DB-02, Q-SEC-07.
**Layers/profiles:** S, P, R, U; N2, N4.

Read MIXED /3 with page size 1 displaying P1: current payable remains 57,013 across
all five portions, including queued/preparing/ready/served and off-page unsent work.
V2 still yields null for this sent order; V1 retains its old shape. Valid
NEVER_SENT_CANCELLED yields 45,606 while historical MD is retained. Locked,
part-paid and paid reads yield null, never a collection grant. A valid complete
unsupported charge interpretation yields null while other valid observations
remain available. Missing/corrupt/mismatched P5 or batch/source/stock history
refuses the read, not an accepting null or page subtotal. Enforce page 1–8 and
whole-order 32/batch bounds without partial totals. Actual authorized EMPTY gives
NO_UNSENT_WORK/count 0/current 0 with support present or absent; missing/denied
empty evidence cannot give zero. All observations come from one current Master cut
and create no lock, reservation, issue, payment or physical work.

## FFRC-018 — Cached identity and grants cannot pass current admission

**Sources:** MA; CI; PS; CF current Master authority; CP §1;
AS OWN-01/02/03, CFG-05; Q-SEC-01/03/06/09.
**Layers/profiles:** S, P, R; N2, N3, N7.

For each admitted command, each protected read family and exact Lookup, separately
use a missing/expired/revoked credential, disabled employee, unadmitted/retired
device, revoked/different original session, wrong branch/company/organization,
wrong owner for own-only paths, or missing relevant current grant. For Receipt,
vary its explicit scoped grant rather than treating another cashier's receipt as
an ownership denial. Maintain stale Client success/grant
and an existing RPC attachment. Expect refusal before protected execution/
disclosure, unchanged business cut and no safe-error identity leakage. Body actor,
policy revision, device ID, connection label and prior notification ACK do not
repair admission. For mutations, a draining/retired/non-authoritative writer also
cannot settle new effects. A syntactically valid 52-byte bearer is not proof of
authentication. Current identity success alone grants none of these business reads.

## FFRC-019 — Revocation winning before settlement prevents effects

**Sources:** MA; CF current Master authority; OP §5; CP §1;
AS CFG-05, CASH-09, PAY-04; Q-SEC-06, Q-RES-01, Q-DB-03.
**Layers/profiles:** S, P, R; N7 with N4 barriers.

For Begin, ApplyOriginal and Finalize independently hold settlement after valid
admission. Activate an authoritative denial/revocation and observe its completion
before releasing the operation. Expect no new operation effects. Begin cannot
reserve or lock. Apply cannot allocate or post cash; its previously retained
genuine native RM and physical evidence remain unapplied and unresolved.
Finalize cannot create a paid document; previously applied cash 57,013, drawer
157,013 and reservations remain preserved. Run session, employee permission and
device revocation schedules separately. Record the serial outcome using observable
barriers; an admitted callback or stale UI is not permission to commit after the
revocation wins. Cancellation/refusal does not reverse an actual physical payment.

## FFRC-020 — Post-commit revocation protects disclosure and preserves originals

**Sources:** CF current Master authority and Journal continuity; MA; DC §5.3;
AS PAY-04, REL-04, CFG-05; Q-DB-03, Q-SEC-06.
**Layers/profiles:** S, P, R, U; N4, N7.

For each command, observe its durable commit through an independent authorized
view, hold protected result publication, then complete revocation. Expect no
private reply/retained-result disclosure after revoked access and no false Client
ACK. The committed lock/application/paid document, original actor, cash/stock,
audit and outbox remain unchanged; they are not rewritten as a rejection or rolled
back. The Client retains exact unresolved recovery identity. Re-establish proper
current access deliberately and supply a genuinely qualified exact original source:
Lookup may recover the original result without Stage, new Submit, preparation,
capture or settlement. If original source is unavailable, preserve FFRC-013
behavior rather than inventing a result from current records.

## FFRC-021 — Local policy activation wins with a disconnected or stale Client

**Sources:** MA; CF current authority; CP §§1–2, 8; AS CFG-05/07,
OWN-02, UX-06; Q-SEC-04/06, Q-NAV-07.
**Layers/profiles:** S, P, R, U, D; N3, N7.

A disconnects or misses permission notifications while keeping its original
attachment, cached grants and financial screen. Activate removal locally on Master;
deliver no Client ACK. Reconnected/stale requests must be checked against the
new current policy at invocation, settlement and disclosure. Denied commands do
not mutate; denied reads/Lookup reveal no protected payload. A merely pending
unactivated central intention is not fabricated as a locally applied policy.
Once the shared UI knows removal, Arabic/English actions stop offering forbidden
work and sensitive state clears appropriately. Back/account switch never flashes
A's private payment to B or reattributes its unresolved journal. Client defensive
UX and notification acknowledgement are supplemental observations, not authority.

## FFRC-022 — Current ownership changes do not replace the original recovery source

**Sources:** CF Journal continuity; MA; DC §§5.1/5.3, 7; OP §2;
AS OWN-02/05/06, REL-04; Q-RES-02, Q-SEC-09.
**Layers/profiles:** S, P, R, U; N2, N4, N7.

Commit MIXED under A, preserving its genuine original source. Through an independent
authorized prerequisite transition, change current owner to B/current revision or
close the order; activate later catalog prices. A loses ordinary current order
access, but has current permitted original-recovery access and applicable
source-bound original rights. Exact Lookup returns the original authorized
committed outcome/totals/identity, without rebuilding preparation or using today's
owner, price, revision or collection snapshot. B's current ownership cannot adopt
A's original operation/payment. Remove A's current recovery/source rights: deny
disclosure despite historical authority. In all schedules, original net 50,011,
tax 7,002, cash 57,013 and source actor/custody stay immutable; no re-execution or
new charge occurs. No handoff is executed through this profile.

## FFRC-023 — Review and durable Stage precede the first Submit

**Sources:** CF Journal continuity; TG §8; DC §5.1; AS PAY-04, UX-06;
Q-DB-06, Q-NAV-03/07.
**Layers/profiles:** P, U; N2, N5.

Prepare an admitted action from complete current genuine observations. The shared
application's Review retains exact form version, original actor, target/session
revisions, canonical body and operation/digest. Fail durable Stage storage:
observe zero Submit and no Master effect; never allocate a replacement identity
behind the UI. With Stage durable, first Submit uses exactly that staged identity.
Back, process recreation and duplicate taps retain the same pending action rather
than re-preparing/restaging it. A remote fresh CASH action without the separately
required native physical companion remains awaiting that capability; Review/Stage
cannot manufacture a native original or turn Begin permission into physical Start.
Direct Master authorization remains mandatory independently of this Client flow.

## FFRC-024 — Durable terminal acceptance must precede application ACK

**Sources:** CF Journal continuity and Failure; OD; AS PAY-04, REL-04/10,
UX-06; Q-DB-03/06, Q-RES-02.
**Layers/profiles:** P, R, U; N4, N5.

Receive a valid, source-qualified committed result for an exact staged operation.
Hold/fail the Client journal's durable terminal-result write. Observe no application
ACK or false accepted/completed UI, while Master effects remain committed and the
Client original stays recoverable. Restart, use exact qualified Lookup, validate
the same identity/result, durably remember it, and only then ACK. Independently
use a malformed/wrong-identity result and FFRC-013 unsupported refusal source:
neither is acknowledged as a valid terminal outcome. Record the order of durable
acceptance and application ACK events, not a timing guess. This application test
does not establish SDK transport Receipt ordering or resolve P2pKit #543.

## FFRC-025 — Lost response and Lookup never re-invoke a staged write

**Sources:** CF Journal continuity and Failure; DC §5.3; PS; TG §8;
AS PAY-04, REL-03/04, UX-06; Q-RES-02/04.
**Layers/profiles:** S, P, R, U, D; N3, N4.

For all three commands, lose the first reply and reconnect. Preserve branch,
original actor/operation, command/form versions, canonical body, related revisions
and digest. Lookup is read-only. With qualified source/result it returns that
original; with writer-qualified absence it reports absence only; with transport
failure/missing source it stays unknown/unavailable. In every variant observe zero
automatic Review refresh, Stage, second Submit, current-price substitution, fresh
Start/RecordOriginal, fallback legacy/profile/version call or replacement ID.
Bounded repeated Lookup preserves the same identity. Existing physical evidence,
server effects and exact Client original are retained; absence does not prove
that physical cash collection did not occur.

## FFRC-026 — Restart preserves durable settlement without inventing source continuity

**Sources:** CF Journal continuity; PS evidence boundary; DC §§7–8;
AS REL-04/08/10, PAY-04; Q-DB-02/03/04, Q-RES-09/10.
**Layers/profiles:** P, R, U, D; N5, N3.

Commit the MIXED sequence, terminate/reopen the same Master before original reply
acceptance, and inspect its current-schema production storage from a fresh
connection. Expect the same operation IDs/results, source actor/custody, drawer
157,013, paid document 1, stock/reservation 7/1,050 and 2/300, audit and durable
outbox. Reopen must load current authority before admitting writes. Test two
distinct recovery source fixtures: genuinely qualified exact original continuity,
and absent/unqualified continuity. The first can disclose the authorized stored
result without executing; the second stays unavailable with original Client
journal retained/no ACK, even if local durable records look equal. A descriptor,
local copy or successor lifetime is not the first fixture. P storage proof alone
cannot claim R native close/reopen recovery; unavailable production capability is
recorded explicitly, not relabeled a device-only pending run.

## FFRC-027 — Physical lifetime retirement cannot adopt a same-key successor

**Sources:** PS all observable requirements; CI cleanup; CF Journal continuity;
AS PAY-04, REL-07, OWN-02; Q-SEC-01/04, Q-RES-09.
**Layers/profiles:** S, R, D; N3, N5.

Retain native original work under genuine L1, then cancel its requesting coroutine
and retire the login. New publication/borrows are denied before owned cleanup.
L2 appears with the same peer key and repeated generation. Unscoped/L2 callbacks
cannot execute/control/disclose L1's private original or reconstruct physical Start
from an RPC result. Retirement revokes/closes only captured L1; cancellation does
not abandon owned cleanup or unresolved native work. Run confirmed close and
failed/incomplete close schedules: failure remains failed/unavailable and cannot
revive identity, claim confirmed closure or close L2 on a retry. Already committed
money/stock is preserved; physical closure is not proof of no delivery/no capture.

## FFRC-028 — A disconnected Client cannot finalize its cached check

**Sources:** CF Financial behavior; OP §5; TG §8; AS REL-01/03/04,
PAY-04, UX-06; Q-RES-04.
**Layers/profiles:** P, R, U, D; N1, N2, N3, N4.

With local Master healthy and WAN/standby absent, admitted ordinary lane work is
still local. Partition only A's Client: first before its Submit reaches Master,
then independently after Master commit/before reply. Client cached quote/paid
flag cannot finalize locally, use a central writer or instruct a new capture.
Before receipt there are no new Master effects; after commit the original effects
remain durable despite Client uncertainty. Preserve exact original journal and
genuine native physical work; neither screen cancellation nor partition reverses
it. Reconnect only through current admission and read-only exact recovery under
FFRC-025. Other admitted Clients may continue their independently authorized work.

## FFRC-029 — All request types copy 52 bytes and complete owned cleanup

**Sources:** BC; RC Bearer ownership; CI cleanup; AS OWN-02;
Q-SEC-03/08.
**Layers/profiles:** S; deterministic barriers, no authentication claim.

For Read/Execute/Lookup use the complete BEARER52 pattern. Construct a request,
mutate its caller buffer, and observe its owned/borrowed bytes still match the
original 52-byte pattern. An independently captured request is unaffected.
Lengths 0/51/53 are rejected, never padded/truncated/accepted by a synthetic path.
Hold an accepted synchronous borrow, retire, and cancel one cleanup waiter:
new borrows/claims are denied immediately, terminal invalidation may be true,
but cleanupComplete is false and the borrow's bytes remain intact until return.
On return the borrowed copy clears before borrow completion; then the retained
copy clears and awaitCleanup succeeds. Caller buffers remain as the caller left
them. Repeated retirement/waits are safe, and diagnostics print no bearer bytes.

## FFRC-030 — Only one callback owns cleanup, including every refusal path

**Sources:** RC Exact callback ownership and Accepted accounting; CF Failure;
Q-SEC-07, Q-DI-02.
**Layers/profiles:** S; recorded deterministic concurrent barriers.

For each request type race two callback claims. Exactly one owns the decoded
request; the loser refuses without retiring/clearing the winner's borrow.
Independently let expiry race before and after the successful claim: expiry may
retire an unclaimed input, never seize a claimed one. Run successful-claim paths
with admission denial, capacity refusal, work exception and caller cancellation.
Each exact claimant finishes its noncancellable owned cleanup before accepted
callback accounting drains. Cancellation of a waiter cannot cancel that cleanup.
Different requests with matching coordinates remain separate owners; cleanup
does not authorize later claims, private disclosure or replay of a write.

## FFRC-031 — Capacity counts incomplete cleanup; reaping uses the exact threshold

**Sources:** RC Retained decoder; BC; Q-SEC-07, Q-RES-11.
**Layers/profiles:** S; deterministic clock/barriers.

Retain 85 Read + 85 Execute + 86 Lookup requests, all using 52 bytes. Hold claimed
borrows. Capacity is exactly 256; request 257 is fail-closed. Retire one held
request: terminal invalidation does not release its slot while cleanup is incomplete.
Advancing time beyond 30 seconds cannot reap those claimed inputs. Release the
exact held borrow and finish cleanup: census becomes 255, permitting exactly one
replacement to reach 256. In a separate unclaimed fixture, age 29,999 ms does not
permit ordinary reaping; age 30,000 ms does. Completed cleanup can release sooner;
age alone cannot force-clear an active claim/borrow. Expect no leaked credentials,
lost retained owner or unbounded admission.

## FFRC-032 — Shutdown awaits the exact retained census and preserves business facts

**Sources:** RC Retained decoder/shutdown and Accepted accounting; PS retirement;
CF Journal continuity; AS PAY-04, REL-04; Q-DI-02, Q-RES-09.
**Layers/profiles:** S, P, R; deterministic admission/borrow/cleanup barriers.

Retain claimed borrowed and unclaimed inputs. Race one accepted admission just
before shutdown retirement and one after retirement. The former belongs to the
exact census; the latter is denied. Shutdown requests unclaimed cleanup and awaits
every exact accepted owner, including refused successful claims and noncancellable
callback cleanup. While any borrow/cleanup is held, no successful drained release
is reported and no forced clearing occurs. Cancel a caller/waiter without cancelling
owned cleanup; release barriers and observe all borrowed/retained buffers clear,
census zero and only then successful release. A failed/incomplete cleanup remains
retained/unavailable, never a false successful drain. Existing committed money,
stock, original native facts and unresolved staged journals are not rollback or
garbage-collection targets of request shutdown. Native physical closure needs its
separate exact-lifetime evidence.
