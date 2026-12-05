# Focused batch editor cases — v1.1

All case and variant outcomes are `NOT_RUN`. Concrete bindings are `UNBOUND`.
Citation keys resolve in [README.md](README.md). Inputs are logical public
application fields, not an invented serialized application wrapper.

`S0` is the synthetic sale/state in [fixtures.json](fixtures.json). Its head is
revision2/event count2; unit cumulative1, kg cumulative1.250. `I2` chooses unit3
and kg2.375, with explicit observed UTC time and `Africa/Cairo`. `UNCHANGED`
means the entire before-state business vector is identical, with zero added
receipt events. Unless a case says otherwise, start each variant from a fresh S0.

`L1_SCRIPTED` uses controlled application ports and deterministic time/IDs,
on shared Android/Desktop/Apple targets as available. `L2_NATIVE + L3_REAL`
requires actual production native storage and protected local execution plus a
separate admitted RPC execution, on each applicable Master/client profile.
N1/N2 mean healthy local Master with WAN unavailable; N3 is Client/Master
partition; N4 covers duplicate/stale/lost delivery; N5 covers restart/storage
failure; N7 covers activated permission/session/policy changes.

## RCBE-001 — Two independently entered portions, one staged request

**Layer/profile:** L1_SCRIPTED, normal local port. **Fixture:** S0/I2.
**Sources:** B-INPUT, B-EDITOR, R-WRITE, R-APP; UX-05, Q-UX-09.

Open the current head's batch link. Verify its sale, first original portion and
revision2. Identity/unit/scale are readonly; both quantity fields, time and zone
confirmation start blank. Enter kg2.375 first and unit3 second, attest the time
and Cairo zone, and stage once. Repeat with the selection order reversed.

Expected: each successful stage contains exactly one version1 command/operation,
two portions in ascending canonical ID order, unit quantity3/scale0 and kg
quantity2.375/scale3. Sale, CAS2, observation time and zone are unchanged.
The all-row staged review matches I2.expected.stagedReview and displays both
exact independent quantities. Staging does not submit a
request or add an event; it never produces one operation per row.

## RCBE-002 — Atomic real two-portion observation

**Layer/profile:** L2_NATIVE + L3_REAL, N1 and N2. **Fixture:** S0/I2.
**Sources:** B-INPUT, R-WRITE, R-RESULT, R-READ, O-COMMAND §§5.2–5.3; RET-01,
Q-DB-03, Q-RES-02.

Stage through the real workflow and protected initiating journal. Confirm the
complete one-operation request is durable before its first submit. Submit once;
read the committed result, head, immutable event, audit and outbox from a fresh
connection and protected query. Inspect the before/after business vector.

Expected: one new event, original operation and collector, head3/event count3;
unit cumulative4, kg cumulative3.625; unit remaining4, kg remaining2.875.
The protected Event(saleId, originalOperationId) read matches
I2.expected.protectedEvent: unit3 and kg2.375, observed time/Cairo zone and
independent Master recordedAt. Head and fresh durable observations match
I2.expected.postCommit, separately from the typed committed result. The
PROTECTED-EVENT-QUANTITIES variant asserts these exact event quantities through
the protected read and durable evidence; it does not require a result-payload
quantity field. Event/head/result/audit/outbox commit together. Every component
of the no-business-effect vector is unchanged; no payment, fulfillment, return
qualification or financial application is asserted.

## RCBE-003 — Closed root shape and pinned root values

**Layer/profile:** L1_SCRIPTED. **Fixture:** S0/I2 root mutations.
**Sources:** B-INPUT, R-WRITE, O-SCALAR, O-COMMAND §5.4; Q-NAV-01.

For each fixture variant, attempt staging from otherwise valid I2. Missing or
blank SALE_ID, revision, observed time or zone; malformed/negative/out-of-range
revision; unrelated extra root field; forged producer/actor/policy field; and
mixed single-portion/batch root shapes must produce no staged operation and
zero submits. Root sale/revision cannot be silently taken from a different
reference, defaulted to zero or replaced with a fresh revision. UNCHANGED.

## RCBE-004 — Closed line shape, identity and original metadata

**Layer/profile:** L1_SCRIPTED. **Fixture:** S0/I2 line mutations.
**Sources:** B-INPUT, R-WRITE, O-SCALAR; Q-UX-09.

Attempt missing LINES, non-list LINES, empty LINES, missing/blank portion ID,
quantity/unit/scale, unrelated extra line field, unknown original portion,
duplicate original ID (equal and unequal quantities), altered unit and altered
scale. No variant stages or submits; duplicates are refused, never merged or
removed. Original identity is not recreated from a display row index. UNCHANGED.

## RCBE-005 — Exact quantity and remaining-quantity boundaries

**Layer/profile:** L1_SCRIPTED. **Fixture:** S0 plus numeric variants.
**Sources:** B-INPUT, R-WRITE, O-SCALAR §2.1, O-QUALITY §6; Q-UX-09.

| Variant | Entered quantity | Expected stage result |
| --- | --- | --- |
| Q-UNIT-LAST | unit7 | Stages exact unit7; independently projected cumulative8, remaining0; no mutation yet |
| Q-UNIT-OVER | unit8 | Refuses; projected9 exceeds sold8 |
| Q-KG-LAST | kg5.250 | Stages exact kg5.250; independently projected cumulative6.500, remaining0 |
| Q-KG-OVER | kg5.251 | Refuses; projected6.501 exceeds sold6.500 |
| Q-ZERO / Q-NEGATIVE | unit0 / kg-0.001 | Refuses positive-quantity violation |
| Q-FRACTIONAL-UNIT | unit1.5 at original scale0 | Refuses; no rounding to1 or2 |
| Q-PRECISION | kg2.3751 at original scale3 | Refuses; no rounding to2.375 |
| Q-NAN / Q-INFINITY / Q-EXPONENT | NaN, Infinity, 1e3 | Refuses noncanonical exact input |
| Q-OVERFLOW | the frozen very large positive decimal | Refuses bounded arithmetic/input; no wrap or partial stage |
| Q-BLANK | retain a row with blank quantity | Refuses; no implicit full remaining quantity |

For every refusal: no staged operation/submission and UNCHANGED. Exact numeric
comparison and preservation are required; floating point tolerances are absent.

## RCBE-006 — Direct input bound versus connected editor bound

**Layer/profile:** L1_SCRIPTED. **Fixture:** D32/D33 directory recipes.
**Sources:** B-INPUT, B-EDITOR, R-WRITE; Q-NAV-01, Q-UX-09.

Call the actual shared workflow port with one valid original row, then32
distinct valid rows (each unit1 from sold2 and cumulative0), in reverse order.
Each stages one command with exactly1 or32 canonically ordered portions.
Thirty-three rows, zero rows and a repeated ID among32 rows refuse and submit
nothing. The connected editor exposes at most the current16-original page;
the larger direct-input bound does not add hidden rows to that editor.

## RCBE-007 — Explicit time and explicitly confirmed Cairo zone

**Layer/profile:** L1_SCRIPTED for explicit input/confirmation; L2_NATIVE +
L3_REAL for authoritative temporal boundaries. **Fixture:** S0 and time mutations.
**Sources:** B-INPUT, R-WRITE, O-POLICY §7 step1, O-SCALAR Time; RET-11,
Q-RES-12.

Blank time, malformed instant, absent/unconfirmed zone and explicitly selected
UTC/another zone refuse without staging. A configured device Cairo default is
not confirmation. For otherwise valid time inputs, equality with original paid
Finalize and equality with the deterministic Master commit instant are allowed;
one second before Finalize or one second after commit is refused by the temporal
rule. Bind the authoritative commit-time boundary as described in bindings.md;
a scripted port cannot establish the actual Master-time check. Delay dispatch
and change the device clock/zone: staged time/Cairo confirmation never changes.

## RCBE-008 — Genuine original absence versus unavailable evidence

**Layer/profile:** L1_SCRIPTED. **Fixture:** O0 and original-state variants.
**Sources:** B-EDITOR, R-WRITE, R-READ; RET-09/10/11/13, O-RETAIL §8.1.

A verified normalized same-branch paid retail original with proved producer-head
absence shows explicit no-observation wording and observed revision0. Its editor
may stage valid explicitly attested rows. Missing/corrupt/partial/unsupported
original, unpaid sale, wrong branch, orphan head/event or inconsistent head never
becomes an empty directory, revision0 or completed receipt. Opening/staging from
those variants is unavailable/refused, never a successful observation. No original
sold quantity or paid Finalize provenance is rewritten. UNCHANGED.

## RCBE-009 — Current head revalidation never rebases stale editor

**Layer/profile:** L1_SCRIPTED, stale controlled read. **Fixture:** S0/I2.
**Sources:** B-INPUT, B-EDITOR, R-WRITE, R-APP; Q-NAV-01/03.

Open a reference pinned at revision2 while the fresh head returns revision3;
then separately open at2, edit quantities, and change the fresh head to3 before
stage. Both refuse a stale operation; the pinned revision stays2. A failed fresh
read or missing original cannot reuse cached evidence as a fresh zero head.
Changing original unit/scale in the fresh response also refuses rather than
rewriting the input metadata. No stage/submission and UNCHANGED.

## RCBE-010 — Page identity, readonly head and complete original directory

**Layer/profile:** L1_SCRIPTED. **Fixture:** P33.
**Sources:** B-EDITOR, R-READ, R-APP; Q-DB-07, Q-NAV-01, Q-UX-09.

Traverse the33-original head: page sizes16,16,1, with every original seen once.
The first original of page1 is already fully observed, but its ID is still the
page1 batch reference ID; parent is the sale and revision is the observed1.
Page1's editor prefills only its one remaining original (kg), with blank quantity;
page2 prefills its16 remaining originals; page3 its one original. Identities,
units and scales are readonly and the displayed page is explicit. Removing a
row removes it from the selection without creating a blank row or duplicate.
The head stays readonly. A page with all originals fully observed has no editor.
No page includes undisclosed originals from the other pages; pagination remains
reachable and the directory is not truncated at16 or32.

## RCBE-011 — Sixty-four-event presentation cap

**Layer/profile:** L1_SCRIPTED. **Fixture:** E63/E64 with remaining goods.
**Sources:** B-EDITOR, R-WRITE, R-READ, R-APP; Q-DB-07, Q-UX-09.

At63 events, a currently authorized page with remaining goods may offer an editor
if other capacity checks permit it. At64 it offers neither single nor batch
editor and does not stage a new observation. Remaining goods stay visible and
all64 immutable events remain retained. Authorized evidence inspection uses the
head's latest event locator or an explicitly known original operation ID,
including the fixture's known historical ID. These bounded reads retain their
current authorized purpose; no unrestricted event roster is exposed. Native
retention obligations are specified separately by RCBE-018/021/022. Capacity is not shown as
full receipt. A missing command/current-owner hint suppresses the editor even
when the numeric cap is free. Documentary readers are covered by RCBE-012.

## RCBE-012 — Documentary purpose and denied RECORD have no fallback

**Layer/profile:** L1_SCRIPTED. **Fixture:** auth/purpose variants of S0.
**Sources:** B-EDITOR, R-READ, R-APP, O-RETAIL §2, O-OWNER; CFG-06.

Open from the Returns receipt link under RETURN_LOOKUP: head/event reads carry
RETURN_LOOKUP and evidence is readonly, with neither editor. Orders/Checkout
links use RECORD. When a RECORD read is denied while RETURN_LOOKUP would be
allowed, observe exactly the denied RECORD request and zero automatic
RETURN_LOOKUP retries, editors, stages or submits. Explicit event inspection
retains the selected purpose and original operation ID. A purpose value is not
a grant; missing/denied/unavailable are distinct from an empty/completed head.

## RCBE-013 — Existing version1 single-portion input remains compatible

**Layer/profile:** L1_SCRIPTED. **Fixture:** established single-form control S1.
**Sources:** B-INPUT introduction, R-APP, O-COMMAND stable original operations; REL-08.

Use the existing version1 single form for unit3 with the same sale, revision,
observed time and Cairo confirmation. It stages one version1 command with one
unit portion and preserves its established validation/recovery behavior. The
version2 I2 form stages two portions but uses command/result version1. Version1
with LINES or version2 mixed with legacy single-portion root fields refuses.
Bind the established single-form adapter without inventing its absent wrapper.

## RCBE-014 — Committed result and exact original event navigation

**Layer/profile:** L1_SCRIPTED. **Fixture:** controlled committed-result variants.
**Sources:** R-RESULT, R-APP, O-COMMAND §§5.3–5.4; UX-05/06, Q-UX-01/02.

Feed the matching version1 committed payload from I2.expected.committedResult
with the canonical committed envelope. It identifies the actual sale, original
event operation, new head revision3, original observed time/Cairo zone and
Master recordedAt. Verify matching values and recorded-observation presentation.
Acknowledge and navigate, if offered, to that exact sale/original operation
through the protected event-read workflow.

Feed noncommitted status, unknown/missing result, wrong canonical code, changed
sale/operation/new revision/original receivedAt/Cairo zone, and conflicting
envelope/payload combinations: none displays receipt success or applied
financial success.
English/Arabic meaning distinguishes payment, goods receipt and recorded
observation; no label implies a return qualification decision.

The all-row staged review is asserted by RCBE-001. Exact immutable event
quantities, cumulative quantities and business facts are independently asserted
by RCBE-002 and the native recovery/capacity cases. The committed payload oracle
contains only its documented result fields; these other observations are not
result-payload or committed-result-renderer quantity requirements.

## RCBE-015 — Scripted recovery reuses the original staged request

**Layer/profile:** L1_SCRIPTED, N3/N4 controlled failures.
**Fixture:** staged I2 and frozen original operation/actor.
**Sources:** B-INPUT, R-RESULT, R-APP, O-COMMAND; UX-06, Q-RES-02.

After stage, model lost reply, cancelled response, reconnect, Back and account
switch, with fresh head3 and a later clock. Recover/resubmit the original request
through the designated workflow path. The staged sale, CAS2, unit3/kg2.375,
time/Cairo, operation and actor are byte-for-byte/semantic-body identical at the
binding's declared comparison boundary. There is no rebase, new time, new actor,
replacement operation, extra per-row request or second physical-handover prompt.
Current denial preserves unresolved evidence and does not display success.

## RCBE-016 — Real lost-response, termination and original-result recovery

**Layer/profile:** L2_NATIVE + L3_REAL, N4/N5; L5 fault variants.
**Fixture:** S0/I2, fresh process/connection after failure.
**Sources:** B-INPUT, R-RESULT, R-READ, O-COMMAND, O-OWNER; REL-04/08/10,
Q-DB-03/04/06, Q-RES-02/09.

Interrupt before journal save, after save/before submit, before Master commit,
and after durable commit/before reply. Preserve the saved original operation,
body, actor and attestation where save completed. Before a conclusive commit,
no false success or partial receipt effects is allowed; recovery must establish
the original outcome before any safe same-operation retry. After commit, restart
both sides and recover with current access: return the exact original committed
result from I2.expected.committedResult. Independently inspect the protected head,
event and durable observations: head3/count3, one added event, unit4/kg3.625.
Repeat the request several times;
totals remain4/3.625 and dates/actors do not change. Reuse the same operation with
unit4 instead of3, a different otherwise valid observed instant, and a different
currently authorized actor: conflict/access refusal, zero extra events, original
result unchanged. New clocks, new connections and outbox retries add zero events.
All business-vector values remain unchanged.

In a separate variant, record a genuinely new later observation of unit1 and
kg0.500 at CAS3: current head4/count4, unit5/kg4.125. Recover the original
operation again: its immutable committed result still reports its actual sale,
original operation, own committed head3, time/Cairo and recordedAt. The original
event, initiating request and durable provenance retain the original quantities
and actor. The current head stays4/count4 and unit5/kg4.125. Historical recovery
adds zero events.

## RCBE-017 — One invalid portion rejects the whole real operation

**Layer/profile:** L2_NATIVE + L3_REAL, N1/N4 direct protected requests.
**Fixture:** S0, otherwise valid two-portion version1 command.
**Sources:** R-WRITE, R-RESULT, O-COMMAND §5.2; Q-DB-03, O-QUALITY §6.

Bypass UI presentation only through the actual protected request boundary,
using a valid unit3 alongside each isolated kg failure: quantity5.251 (exceeds),
unit mismatch, scale mismatch, unknown ID; also duplicate ID and noncanonical
command order. Expected: stable relevant refusal, head2/count2, unit1/kg1.250,
no added event and UNCHANGED. A valid first row never commits by itself. This
case does not authorize bypassing the initiating journal in ordinary app use.

## RCBE-018 — Authoritative CAS and event cap under concurrent execution

**Layer/profile:** L2_NATIVE + L3_REAL, N4; L5 deterministic barrier.
**Fixture:** S0 for CAS race; E63 for cap race; frozen operation A/B.
**Sources:** R-WRITE, R-RESULT, O-OWNER; Q-RES-01, Q-DB-03.

Race two different operations using CAS2, each unit3/kg2.375. Exactly one commits:
head3/count3, unit4/kg3.625; the loser has revision conflict and no event. Two
different operation IDs are not evidence of two physical handovers. Race two
otherwise valid operations from the63-event head: exactly one can become event64;
the other refuses stale/capacity as appropriate, without deleting any event.
An already64-event head refuses a new direct request and preserves all64.
No retry rebases or creates an extra operation automatically.

## RCBE-019 — Current Master record/recovery authority

**Layer/profile:** L3_REAL plus production persistence, N7/N4; L5 race.
**Fixture:** admitted synthetic account/device/session variants of S0.
**Sources:** R-WRITE, R-READ, R-RESULT, O-OWNER, O-RETAIL §2; CFG-05/06.

Exercise own CUSTOMER_RECEIPT_RECORD/PERFORM; another collector without and with
explicit ANY_OWNER; only payment/handoff/return-lookup permission; current revoked
or expired session, disabled account, unadmitted/retired device and activated
policy deny. Protected writes/RECORD reads require the exact current grant and
independent trusted scope. Stale UI hints or a missed revocation notification
do not authorize a request. Denied fresh requests have no receipt/business
effects. Serialize permission change against commit: only a current authorized
commit or refusal is valid. Original-result recovery also requires current
access, preserves original actor/content and never substitutes documentary access.

## RCBE-020 — Real partition preserves pending operation and local authority

**Layer/profile:** L3_REAL plus production journal, N2/N3/N4.
**Fixture:** durable staged I2 before partition.
**Sources:** B-INPUT, R-RESULT, O-QUALITY §§2,4.2; REL-01/03/04,
Q-RES-04.

Partition Client/Master before first submit and separately after an uncertain
submit. No Client/cache/central writer records a receipt independently. Preserve
the original pending request and display pending/unknown distinctly. Reconnect
to the same authoritative local Master, revalidate current access, and resolve
or safely resubmit the original request: at most one event and the exact original
attestation. A healthy one-device protected adapter can complete locally under
N2; ordinary completion never depends on WAN or standby acknowledgement.

## RCBE-021 — Original-directory and encoded capacity refusal preserves evidence

**Layer/profile:** L2_NATIVE + L3_REAL, N1/N5.
**Fixture:** D256/D257; codec-sized candidates in fixtures.json.
**Sources:** R-WRITE, R-RESULT, R-READ; Q-DB-06/07, O-QUALITY §6.

A genuine directory of256 originals is within the portion-directory bound;257
cannot be treated as a silently truncated256-original head. Attempt requests
at the8KiB limit and one byte above, and stored aggregate candidates at64KiB
and one byte above, using the declared production codec/accounting boundary.
Within-limit otherwise valid requests may commit if all other constraints hold;
crossing a limit explicitly refuses without truncation, partial append or lost
original result. Preserve every preexisting event, quantity, locator, operation
and the business vector. Encoded-size construction/accounting is UNBOUND until
the concrete codec and reachable valid candidates are identified; absence of
such candidates is a recorded gap, never a capacity pass.

## RCBE-022 — Real restore retains original journal, event and result

**Layer/profile:** L2_NATIVE + L3_REAL, N5/N6; L5 restore.
**Fixture:** committed I2 coherent supported local backup plus pending-journal cut.
**Sources:** R-RESULT, O-OWNER, O-QUALITY §7; REL-09,
Q-DB-09/10, Q-RES-08/09/10.

Restore a supported consistent synthetic local backup that includes the committed
observation and original initiating request. With fresh admitted identity/current
session, recover the original operation: head3/count3, unit4/kg3.625, exact event
quantities/time/Cairo/original collector and original result. Repeated recovery
adds zero events. For an incomplete cut, missing original/head/event is an
explicit evidence/recovery exception; it never fabricates absence, zero recorded
quantity or a replacement observation. Wrong-branch/corrupt backup preserves
the previous usable state and does not resurrect authority or tokens.

## RCBE-023 — Installed shared editor and actual journal workflow

**Layer/profile:** L4_APP against real local Master/storage/RPC where applicable;
L6_DEVICE for each named physical profile. **Fixture:** S0 and P33, English/Arabic.
**Sources:** B-EDITOR, R-APP; UX-05/06, Q-UX-01/02/03/09, Q-NAV-04/07.

On Android, Windows, macOS, iPhone and iPad, exercise page link, readonly metadata,
row removal, explicit per-row quantities, time/Cairo confirmation, full staged
review, separate submit and exact event inspection. Repeat touch/keyboard and
available assistive navigation, resize/rotation/Back/background/account switch.
Expect the RCBE-001/002/010/012/015 semantic results through the real protected
journal with no duplicate submission or lost unresolved request. Record actual
device/driver/network evidence individually. A scripted or simulator result
does not satisfy the unexecuted installed/physical/owner variants.

## RCBE-024 — Original documentary observation survives entitlement changes

**Layer/profile:** L2_NATIVE + L3_REAL, N1/N2.
**Fixture:** committed I2 plus separately supported synthetic return activity.
**Sources:** R-WRITE, R-READ, R-RESULT, O-POLICY §5, O-RETAIL §8.1;
RET-01/09/11/13.

Consume some original return entitlement through its authorized separate path
and then read/recover the earlier counter observation under current access.
Original sold unit8/kg6.500, paid Finalize evidence, receipt head3/count3,
recorded unit4/kg3.625 and every event time/quantity stay unchanged and accessible.
The counter observation itself still changes no entitlement, return/refund,
stock or money fact. Changed remaining rights do not erase documentary evidence
or make a previously recorded observation qualify a new return automatically.
