# Frozen cases — FOOD quotation physical ingress v1

All cases and named variants: **NOT_RUN**. Native bindings: **UNBOUND**.
Authority, fixtures and the common no-effects/settlement oracle are defined in
[README](README.md). Feature mapping is #28/#6; exact original scenario/gate index
mapping remains UNBOUND. No unlisted Cartesian product of variants is required.

Layers: **P** = actual protected Master command plus durable production storage;
**R** = actual local client/Master RPC; **S** = strict stored-wire and protected
current/historical source reads; **U** = actual owner or kitchen presentation.
P/R cases require genuine source custody, not a domain-only fixture.

## FQR-001 — Send binds only explicitly selected quoted work

**Refs:** RF Later physical ingress; RF Original ownership; O2, O5, O6.1, O12.
**Layer:** P/R/S. **Fixture:** M, BASE, Route A, original recipe still applicable.
**Variants:** RESTAURANT/DINE_IN; CAFE/COUNTER.

Submit one genuine normalized Send for Q2 only, with a stable operation identity
and the current expected order/portion versions. Observe the committed result
and then the complete order and stock cut.

Q2 has a strict routed snapshot preserving all original recipe/selection facts
and original 22,000 commercial amount, with genuine Route A/W1/S1/S2 facts. Issue
allocation is C1 500 g A, C2 100 g A, C3 200 g B from the sole eligible W1 lots.
On hand/available become A 1,400 g and B 800 g; reservations remain zero. Kitchen
work covers both required stations, with genuine issue/task/delivery identities
and the existing queued preparation state. No customer collection, money lock,
cash, sale, refund or fulfillment occurs. Q1 remains unbound NOT_SENT and R1
remains routed NOT_SENT without physical effects. Original total remains 44,000.
No absent displayed row or unrelated portion is implicitly sent. Q2's immutable
quotation and original price batch remain byte-for-byte unchanged.

## FQR-002 — Whole-order BeginCollection binds and reserves a mixed order

**Refs:** RF Later physical ingress; O5, O6.1, O9, O12.
**Layer:** P/R/S. **Fixture:** M, BASE, Route A, COUNTER/prepaid flow.
**Variant:** the owner's displayed page contains Q2 only, while Q1 and R1 are
also genuine members of the same complete order.

BeginCollection for the whole current order. Q2/Q1 are bound to strict routed
snapshots using original recipes and current genuine Route A. All three unsent
portions have their complete allocations reserved: A 1,200 g, B 400 g. On hand
stays A 2,000 g/B 1,000 g, and available becomes A 800 g/B 600 g. The financial
lock is exactly 44,000 against the committed payable/order version; it cannot
lock only the visible 22,000. Q2/Q1 each advance preparation/storage revision once,
from 0/1 to 1/2, and keep NOT_SENT/NOT_HANDED_OVER, with no issue or tasks. R1
uses its genuine compatible existing routed history without a manufactured
quotation. There is no issue, kitchen dispatch, actual payment, sale, refund or
cash effect; the drawer remains 100,000. Binding, all reservations and the money
lock are one settlement with no externally readable committed prefix.

## FQR-003 — Whole-order collection does not reissue already sent work

**Refs:** RF Later physical ingress; O5, O6.1, O9, O12.
**Layer:** P/R/S. **Fixture:** M, BASE, Route A; R1 has first been genuinely sent.

R1's first Send issues A 300 g/B 100 g, leaving on hand A 1,700 g/B 900 g.
BeginCollection on the new current whole-order version binds and reserves only
Q2/Q1, totaling A 900 g/B 300 g. On hand remains 1,700 g/900 g; available becomes
800 g/600 g. Lock all original chargeable work at 44,000. R1's original issue,
allocation, tasks and preparation are unchanged; there is no second reservation
or deduction for R1. No payment is inferred from its preparation or fulfillment.

## FQR-004 — Pure quoted and existing routed orders retain their contracts

**Refs:** RF Compatibility and admission; RF Later physical ingress; O5, O6.1.
**Layer:** P/R/S. **Variants:** QUOTED_ONLY; ROUTED_ONLY; LEGACY_ROUTELESS_REFUSAL.

QUOTED_ONLY consists of Q2/Q1, three servings, original payable 33,000 and required
A 900 g/B 300 g. Whole-order BeginCollection reserves all of it, leaves BASE on
hand unchanged, makes available A 1,100 g/B 700 g, and locks exactly 33,000 while
keeping NOT_SENT/no tasks/issues.

ROUTED_ONLY is a genuine legacy routed R1, one serving, payable 11,000, with no
quotation sidecar. Send still issues A 300 g/B 100 g once, and on BASE leaves
1,700 g/900 g; a separate reset variant of BeginCollection reserves 300 g/100 g,
leaves on hand unchanged and available 1,700 g/900 g, locking 11,000 without issue.
No legacy row is rewritten into a quoted body or denied solely for lacking a
new quotation sidecar. Legacy commands, canonical bytes, operation identities,
digests and actor/result recovery retain their existing compatibility contract.

LEGACY_ROUTELESS_REFUSAL uses genuine form1/form2 Add commands with missing routing.
Their original route-less refusal remains unchanged, with no quotation sidecar,
portion, stock or financial effect. Existing pending/saved legacy operations keep
their literal bytes and original recovery behavior; they are not upgraded to form3.

## FQR-005 — Binding preserves the original price and applicable recipe

**Refs:** RF Authentic capture and Later physical ingress; W Immutable quotation;
O3, O6.1, O10, O11.
**Layer:** P/R/S. **Variants:** PRICE_ONLY; ORIGINAL_INAPPLICABLE.

PRICE_ONLY activates an authentic later unit price of 14,000 after M was saved,
with the original recipe still applicable. Send Q2 must still issue its original
600 g A/200 g B and retain 22,000, not 28,000. Whole-order BeginCollection in a
reset M reserves 1,200 g/400 g and locks 44,000, not 56,000. Original price/source
bytes remain unchanged. A genuinely new two-serving quotation at the later price
may cost 28,000; it is not used to replace or rekey Q2.

ORIGINAL_INAPPLICABLE supplies an authentic current authority that makes the
saved original recipe incompatible with fresh ingress. Both Send and whole-order
BeginCollection refuse with the common no-effects oracle; neither silently uses
a newer recipe, substitutes ingredients, reprices, repairs or cancels saved work.
The exact genuine applicability binding is UNBOUND. A merely newer publication
is not itself specified here as invalidating an original recipe.

## FQR-006 — Missing execution or any required routing blocks the whole ingress

**Refs:** RF Compatibility and admission; RF Later physical ingress; O5, O6.1.
**Layer:** P/R/U. **Fixture:** M, BASE. **Variants:** QUOTATION_PROFILE_ONLY;
MISSING_WAREHOUSE; MISSING_REQUIRED_STATION.

For QUOTATION_PROFILE_ONLY, genuine route-free Add/quotation discovery is present
but actual normalized execution support is absent. For the other variants,
execution support exists but Route A lacks its warehouse or one required station.
Attempt Send Q2 and whole-order BeginCollection separately from the same reset cut.
Each is blocked/refused before business effects. No partial binding to a surviving
route, issue to another warehouse, one-station task set or money lock is allowed.
The saved quotation/economics survive. The owner sees unavailable execution as a
blocked action; preview or quotation/profile discovery cannot grant execution.

## FQR-007 — Full stock is required; only a new explicit smaller Send may proceed

**Refs:** RF Later physical ingress; O5, O6.1, O7, O11–O12.
**Layer:** P/R. **Variants:** SEND_SHORT; WHOLE_SHORT; RESERVED_SHORT.

SEND_SHORT sends Q2/Q1 together: demand A 900 g/B 300 g against 899 g/300 g.
Refuse the full batch with shortage A 1 g and no bindings/issues/tasks. A separately
selected, fresh Q2-only Send may then issue 600 g/200 g, leaving 299 g/100 g; Q1
must remain unsent/unbound. Do not silently shrink the rejected original batch.

WHOLE_SHORT attempts whole-order BeginCollection against 1,199 g/400 g. Demand is
1,200 g/400 g: shortage A 1 g. No portion is bound or reserved, no money is locked,
and no partial collection of the 44,000 order is substituted.

RESERVED_SHORT has on hand A 2,000 g/B 1,000 g but A 801 g reserved to unrelated
work. Available A 1,199 g is insufficient for M. Refuse whole-order collection
without disturbing the unrelated reservation. Never use on hand alone, consume
another reservation, use unsuitable stock or create negative availability.

## FQR-008 — Paid SendReserved consumes the pinned allocation, including zero free stock

**Refs:** RF Later physical ingress; O5, O6.1, O9, O11–O12.
**Layer:** P/R/S. **Fixture:** M, EXACT, Route A, COUNTER/prepaid; W2 abundant.

BeginCollection reserves A 1,200 g/B 400 g in W1 and locks 44,000. On hand remains
1,200 g/400 g; available is zero. Genuinely record one cash collection of 44,000
with no change and complete the existing paid flow. Payment/finalization does not
issue ingredients; drawer is 144,000, reservations remain 1,200 g/400 g, and the
unsent preparation remains explicit. Activate Route B and the later 14,000 price.

SendReserved Q2 uses the existing reserved W1 lots and Route A/S1/S2, retaining
22,000. It succeeds using its own reservation despite zero unreserved availability.
After its conversion, W1 on hand and remaining reserved both equal A 600 g/B 200 g;
available remains zero. SendReserved Q1/R1 converts the remaining 600 g/200 g once,
leaving on hand/reserved/available zero. W2 stays 5,000 g/5,000 g, S3/S4 receive no
work, and paid total/drawer stay 44,000/144,000. No extra payment, sale, refund,
stock deduction or second issue is caused by final checkout or retries.

## FQR-009 — Binding never rewrites immutable original quotation custody

**Refs:** RF Authentic capture, New stored wire boundary, Original ownership and
Later physical ingress; W Immutable quotation and Proposed quotation storage.
**Layer:** S/P. **Variants:** successful Send Q2; successful whole-order BeginCollection.

Compare complete pre/post current and historical reads. Quotation sidecars remain
kind/schema sales.food.recipe-quotation / sales.food.recipe-quotation/v1, generation
1, with identical stored bytes, identities, original operation/actor references,
selection, ordered C1/C2/C3 facts, symbolic K1/K2, signed publication and sources.
PRICE_BATCH and all original economics/provenance are byte-for-byte intact. Order,
portion, quotation and price memberships remain exact; no orphan, extra quote,
replacement batch or rekey is created. The current bound portion may change only
through the genuine routed transition, retaining selection and original commercial
snapshot and adding genuine physical facts. Current/historical reads close both
the original Add and the new binding/stock producer/native ownership, not merely
the original signed publication.

## FQR-010 — Corrupt or incomplete original ownership cannot be repaired by binding

**Refs:** RF Original ownership and reads; RF Later physical ingress;
W Immutable quotation and Recipe publication signature boundary; O2, O12.
**Layer:** P/R/S. **Variants:** MISSING_QUOTATION_OR_BATCH_MEMBER;
WRONG_ORIGINAL_PRODUCER; BROKEN_ORIGINAL_SOURCE_BYTES.

Use genuine originally saved work, then introduce the named corruption through
an explicitly bound fault fixture. Test Send Q2 and whole-order BeginCollection.
Both refuse, preserving stock/financial state and the other original records.
Wrong order/company/portion membership, a copied valid signature with another
producer, or a reference digest that does not match actual original stored bytes
cannot be accepted. Genuine signed references alone are insufficient without
original native custody. No eager repair, inference from current catalog, new
publication, synthetic source/default or quote recreation is permitted. Even if
current support, routing, price and stock are otherwise complete, the corrupt
original is not made executable.

## FQR-011 — Current authority and exact versions are checked at the Master

**Refs:** RF Compatibility and admission; RF Later physical ingress; O2, O5, O12.
**Layer:** P/R/U. **Fixture:** M, BASE, Route A; stale client cache says permitted.
**Variants:** REVOKED_SESSION; REVOKED_DEVICE; REVOKED_COMMAND_GRANT; OTHER_OWNER;
CROSS_BRANCH_ACCOUNT; HANDOFF_PENDING; STALE_ORDER_VERSION;
ACTIVITY_NOT_RESTAURANT_OR_CAFE.

Each named variant changes one authoritative fact before fresh ingress. Attempt
Send Q2 and BeginCollection separately; both refuse with the common no-effects
oracle. REVOKED_COMMAND_GRANT revokes the tested command's grant in each reset
variant. Command-specific permission is required: a collection grant does not
substitute for Send and a Send grant does not grant collection. A supplied branch
ID, cached grant or missed notification cannot override the actual account/device,
activity, owner and version cut. A pending handoff has not transferred ownership
and cannot bypass the no-pending-handoff ingress guard. The actual actor is never
relabelled as the original creator, a kitchen service account or a previous owner.

## FQR-012 — Quoted wire and source generations cannot be aliased into routed work

**Refs:** RF New stored wire boundary and Original ownership; W all sections.
**Layer:** S/P. **Variants:** STRICT_QUOTED_BASELINE; WRONG_SCHEMA_OR_GENERATION;
FORGED_BINDING_FACTS.

STRICT_QUOTED_BASELINE confirms the ordered envelope scope/kind/id/revision/
operationId/body; quotation and QUOTED_PORTION body orders; canonical UUIDs and
integer strings; strict bounded 28,672-byte UTF-8; initial portion envelope 1 and
preparation 0; initial null/empty fields; and compatibility omission of default
pickedUpAt, lineId and seatNote as specified by RF/W. The quotation's complete
ordered field list, ordered source fields and literal signed-publication bytes
match W. Source revision is actual immutable storage generation, never a recipe
or SKU definition revision. Source signing key/FOOD producer operation requirements
and catalog publication operationId:null remain exact.

WRONG_SCHEMA_OR_GENERATION uses a quoted body under an old routed schema or an
explicitly distinct definition revision incorrectly substituted for storage
generation. Strict protected reads/fresh ingress refuse without effects or rewrite.
FORGED_BINDING_FACTS supplies fabricated route/warehouse/station facts or replaced
original ingredient/price facts at the bound boundary. Only genuine current route
facts joined to genuine original facts can be released or executed. Exact normalized
command and strict routed bytes remain UNBOUND; no unspecified field name or
internal algorithm is invented by this case.
Scope must match the authenticated organization/company/branch and owned order;
another branch's valid warehouse, station or source cannot authorize this binding.

## FQR-013 — Duplicate Send and lost response recover one original issue

**Refs:** RF Later physical ingress; O5, O6.1, O7 lost reply, O12; OD separation.
**Layer:** P/R. **Fixture:** FQR-001. **Variants:** SEQUENTIAL_DUPLICATE;
SIMULTANEOUS_DUPLICATE; COMMITTED_REPLY_LOST.

Use the same accepted operation ID and exact request bytes for Q2. Repeated or
simultaneous requests, or retry after intentionally losing the committed response,
recover the exact first recorded result, order revision, portion, issue, tasks,
allocations and actor. Total business effect stays A 600 g/B 200 g, W1 on hand
1,400 g/800 g, zero reservations and no money/cash effects. Original sidecars and
prices remain identical. No response is fabricated before settlement and no client
retry creates a fresh operation or another issue/kitchen dispatch identity.

## FQR-014 — Duplicate BeginCollection and lost response recover one full reservation

**Refs:** RF Later physical ingress; O5, O6.1, O9, O12.
**Layer:** P/R/S. **Fixture:** FQR-002. **Variants:** SEQUENTIAL_DUPLICATE;
SIMULTANEOUS_DUPLICATE; COMMITTED_REPLY_LOST.

Repeat the exact whole-order operation. Recover its original recorded result and
the same money-lock, reservation, allocation, order/preparation/storage revisions
and original actor. Reserved remains A 1,200 g/B 400 g and available 800 g/600 g;
on hand remains 2,000 g/1,000 g. Q2/Q1 binding advances are not repeated. Money lock
stays 44,000; no duplicate collection attempt, payment, cash, issue or task results.
Lost response is an unknown original outcome until protected recovery resolves it,
not permission to begin another independent collection.

## FQR-015 — Reusing an operation with changed intent cannot create a second effect

**Refs:** RF preserved operation IDs/digests and original recovery; O5, O12.
**Layer:** P/R. **Variants:** SEND_CHANGED_SELECTION; COLLECTION_CHANGED_ORDER.

After a successful operation, resubmit its operation identity with different
selected work or a different order. The changed intent is not executed or folded
into the old result. Original operation digest/result/actor stay intact, and the
target changed work/order has no new binding, reservation, issue, lock or money
effect. Exact refusal/conflict wire is UNBOUND. A new authorized business intent
must use its own current expected versions; that does not resolve an old unknown
financial operation.

## FQR-016 — Recovery is not reevaluated as fresh physical ingress

**Refs:** RF Later physical ingress, original paid/unknown recovery;
RF Compatibility and admission; O2, O5, O7, O9, O12.
**Layer:** P/R/S. **Variants:** committed Send with lost reply;
committed BeginCollection with lost reply; paid reserved work.

After the committed original action, make fresh applicable routing unavailable or
fresh stock insufficient. Through the preserved legitimate original actor/result
recovery boundary, recover the original recorded operation and its complete effects.
Do not retry it as a newly priced/routed ingress or replace its successful result
with a fresh shortage. The Send issue stays issued; the BeginCollection lock and
reservations stay durable. Paid/unknown work is never represented as unpaid or
cancelled solely because current ingress is unavailable. If a separate recovery
authority/path is unavailable, expose unresolved/unavailable recovery and preserve
the committed state; do not manufacture refund, release, cancellation or rollback.
Unauthorized users cannot use recovery to browse another owner's original work.

## FQR-017 — Send and whole-order BeginCollection serialize on one order

**Refs:** RF atomic Later physical ingress; O5, O6.1, O9, O12.
**Layer:** P/R. **Fixture:** M, BASE, Route A. **Variants:** SEND_WINS;
COLLECTION_WINS, each using different stable operations and the same expected cut.

Race Send Q2 against whole-order BeginCollection. Exactly one transition may
succeed against that cut; the loser cannot commit a prefix.

SEND_WINS leaves the FQR-001 issue/binding and stock 1,400 g/800 g with no lock.
The stale BeginCollection has no new reservations/binding. A separately authorized
fresh BeginCollection at the new version reserves only Q1/R1, A 600 g/B 200 g,
leaves on hand 1,400 g/800 g and available 800 g/600 g, and locks 44,000.

COLLECTION_WINS leaves FQR-002's full 1,200 g/400 g reservation and 44,000 lock,
NOT_SENT/no issues/tasks. The stale ordinary Send cannot issue again, bypass the
collection lock or replace the reservation allocation. Later preparation follows
the genuine existing reserved-send/payment guards. There is no readable committed
cut with only some quoted members bound or only some reservations before the lock.

## FQR-018 — Competing orders cannot both take the same sellable ingredients

**Refs:** RF full stock/atomic ingress; O5, O6.1, O7, O11–O12.
**Layer:** P/R. **Fixture:** two separately owned genuine M-equivalent orders,
both needing 1,200 g A/400 g B; shared W1 EXACT stock, distinct operations.
**Variants:** SEND_V_SEND; BEGIN_V_BEGIN; SEND_V_BEGIN.

Run the two actions concurrently. At most one full demand succeeds. A winning
full Send issues 1,200 g/400 g, leaving on hand/available zero and no reservation.
A winning BeginCollection reserves 1,200 g/400 g, leaving on hand unchanged and
available zero, and locks only its own 44,000 order. The losing order has no
bindings/physical or money effects and receives the applicable shortage/conflict.
Totals never become negative; no order uses the other order's reservation or
receives a successful lock for stock it did not reserve. Do not serialize only
each order while ignoring the shared stock resource.

## FQR-019 — Ordinary unpaid cancellation excludes cancelled work without erasing its quote

**Refs:** RF Original ownership/unpaid pre-send cancellation; O5, O7 wrong unsent
order, O9; CP Amount and presentation.
**Layer:** P/R/S. **Fixture:** M, BASE, Route A. **Variants:** CANCEL_THEN_INGRESS;
CANCEL_V_BEGIN.

CANCEL_THEN_INGRESS genuinely cancels unsent unpaid Q1. Its quotation and original
11,000 price remain intact, without reservation, issue, task, collection or refund.
Fresh Send explicitly selecting cancelled Q1 refuses without effects. A fresh
whole-order BeginCollection binds/reserves the remaining Q2/R1 only: A 900 g/B
300 g, on hand unchanged, available 1,100 g/700 g, money lock 33,000. The original
44,000 quotation total is not rewritten. No cancellation of sent/start work or
stock restoration design is exercised by this case.

CANCEL_V_BEGIN races that cancellation against whole-order BeginCollection at one
expected order cut. If cancellation wins, the stale begin has no effects and the
fresh result is the 33,000/900 g/300 g result above. If begin wins, its 44,000 lock
and full reservation survive; a stale cancellation cannot silently reduce the
locked amount or release stock. Any later cancellation/refund is an explicit
authorized original workflow, never a transport or availability inference.

## FQR-020 — Client cancellation and process stop cannot invent domain rollback

**Refs:** RF original paid/unknown recovery; O5, O6.1, O7, O9, O12; OD failure coverage.
**Layer:** P/R. **Variants for Send and BeginCollection:** CANCEL_BEFORE_SUBMISSION;
STOP_BEFORE_COMMIT; STOP_AFTER_COMMIT_BEFORE_REPLY.

Cancellation before submission has no operation or business effect. For an actual
submitted operation, interrupt/stop at the bound precommit and postcommit failure
boundaries, restart actual durable services, and recover using the original intent.
STOP_BEFORE_COMMIT leaves untouched original M with no intended effects;
STOP_AFTER_COMMIT_BEFORE_REPLY leaves the complete FQR-001/FQR-002 settlement.
A complete committed effect is never compensated merely because the
client cancelled or did not receive the reply. Recover the exact original result
when committed; a genuinely noncommitted retry may execute it once with its original
identity and applicable current guards. No binding-only, reservation-only, lock-only,
stock-only or task-only committed state is permitted.

## FQR-021 — Source I/O and settlement faults refuse or preserve one complete cut

**Refs:** RF corrupt/I/O/lifetime failures and atomic settlement; RF Later physical
ingress; O5, O6.1, O12.
**Layer:** P/R/S. **Variants for Send and BeginCollection:** ROUTING_SOURCE_IO;
EXPIRED_OR_CLOSED_SOURCE_LIFETIME; BUSINESS_WRITE_FAILURE; RESULT_AUDIT_OUTBOX_FAILURE.

Inject each named failure through genuine production boundaries from M/BASE.
Source I/O or lifetime failure cannot become available routing/stock/permission
defaults; refuse with the common no-effects oracle. The named business/result/
audit/outbox write faults are bound before commit and leave old M with no intended
effects. Postcommit lost/unknown responses are covered separately in FQR-013,
FQR-014 and FQR-020 and must recover a complete committed success. No prefix,
orphan quote linkage, unowned native movement, successful lock without reservation,
or issue without matching tasks/result/audit/outbox is allowed. Do not infer pass
from an exception alone; compare the full durable resource and financial cut.

## FQR-022 — Kitchen delivery/printing failure does not undo a committed Send

**Refs:** RF physical producer/native joins; O5, O6.1–O6.2, O7, O12.
**Layer:** P/R/U. **Fixture:** committed FQR-001 with a genuine delivery failure.
**Variants:** DELIVERY_REPLY_LOST; PRINTER_OR_DISPLAY_UNAVAILABLE.

The issue remains A 600 g/B 200 g and stock 1,400 g/800 g. Persisted tasks and
their original identities remain pending/unknown/retryable under the existing
delivery projection; stock cannot be restored merely because no ticket is visible.
Retry delivery/recover Send without creating another issue or another business
task identity. A repeated physical print is not a second ingredient issue. Surface
printing/communication state honestly; never claim acknowledged kitchen start,
ready, fulfillment, payment or cancellation from a print attempt. Any genuine
later before-start confirmation/restoration remains a separate original workflow.

## FQR-023 — Restart and local backup restore preserve both original and physical history

**Refs:** RF original/native closure and Verification obligations; O5, O11–O12;
OD restart/backup coverage.
**Layer:** P/R/S. **Variants:** POST_ADD_CUT; POST_SEND_CUT; POST_PAID_RESERVATION_CUT.

Capture an acknowledged genuine local backup at each named consistent cut and
restore it into an isolated synthetic local environment using the real restore
path. Compare complete order/quote/price/actor/source/native/stock/money histories
at that cut, then use the genuine supported continuation or original recovery.
POST_ADD can bind once using currently genuine routing; original 44,000 and Add
custody persist. POST_SEND recovers exactly FQR-001 with stock 1,400 g/800 g, no
second issue or repricing. POST_PAID_RESERVATION uses FQR-008's EXACT cut before
SendReserved: W1 on hand/reserved 1,200 g/400 g, zero available, paid 44,000 and
drawer 144,000; continue with the pinned Route A even after Route B activation.
Restoration never manufactures missing originals, rewrites publication references,
drops paid reservations or resets operations to permit duplicate effects. If the
real backup/native-source binding is unavailable, this case is UNBOUND, not passed.

## FQR-024 — Shared presentation and discovery expose saved work without granting ingress

**Refs:** RF Original ownership and reads; RF Compatibility and admission;
CP Compatible protected read/Amount and presentation; O2, O5, O11.
**Layer:** P/R/U. **Variants:** UNBOUND_BLOCKED; BOUND_SEND; BOUND_RESERVED.

The owner sees the complete same-cut order's description, quantity, notes and
preparation in the supported English/Arabic views. An unbound NOT_SENT portion
outside the displayed page still contributes to the kitchen summary. Recipe,
signature, warehouse and stock internals are not exposed as ordinary check detail.
UNBOUND_BLOCKED retains saved commercial history and clearly unavailable Send/
collection when support/routing is missing; neither preview, quotation discovery
nor an informational current amount authorizes a command. BOUND_SEND shows actual
queued work without inferring payment/fulfillment. BOUND_RESERVED shows NOT_SENT
reserved pending work with its distinct collection state, without claiming issue
or kitchen tasks. No UI action silently downgrades form3 or rewrites saved legacy
operations. Current-payable wire/arithmetic verification remains its separate
freeze; this case tests only ingress authorization and state presentation.
