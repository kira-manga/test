# Frozen supporting cases: stale disposition refusal v1

Every case, suffix variant and prerequisite is **NOT RUN**. Sources, C0/C1/C2,
R-STALE, no-business-effect assertions and unresolved determinations are defined
in [README.md](README.md); exact business inputs are in [fixtures.json](fixtures.json).
Begin from a fresh genuine CORE fixture unless a case explicitly continues its
operations. No case runs central services or moves real money.

| ID | Focus | Base mapping; original scenarios/gates | Layers/profiles | Result |
| --- | --- | --- | --- | --- |
| RSDF-001 | Isolated stale CURRENT DISPOSITION after one-unit posting | RSD-011(b)/003; RET-01/03/04; Q-DB-03, Q-RES-01 | L2/L3/L5; healthy LAN, N1/N2/N4 | NOT RUN |
| RSDF-002 | Wrong acceptance assertion alone and with stale disposition | RSD-010/011; RET-03/09/10; Q-DB-03, Q-SEC-05/09 | L2/L3; N2/N4; U-ASSERTION-PRECEDENCE | NOT RUN |
| RSDF-003 | Exact retained refusal through lost reply, later source change and restart | RSD-010/013; RET-03/04, REL-04/08; Q-DB-03/04, Q-RES-02/04 | L2/L3/L4/L5; N2/N3/N4/N5 | NOT RUN |
| RSDF-004 | Exact retry, changed same identity and explicitly different operation | RSD-010/011(b); RET-03/04; Q-DB-03, Q-RES-01/02 | L2/L3/L5; N2/N4/N5 | NOT RUN |
| RSDF-005 | Current Master owner/authority and permitted historical recovery | RSD-008/009/010; RET-01/03/10; Q-SEC-03–06/08/09 | L2/L3/L4/L5; N2/N3/N4/N7 | NOT RUN |
| RSDF-006 | Evidence/result unavailable or corrupt is distinct from proven business CAS | RSD-003/012/013; RET-01/03/10; Q-DB-02/03/06/10, Q-RES-02/08 | L2/L3/L5; N2/N4/N5 | NOT RUN |
| RSDF-007 | Genuine native binding prerequisite and truthful coverage | RSD-010/011; RET-01/03/04/11/13; QA §§2–5; AUTH/ORD/OWN | L2/L3/L4; healthy LAN, N1/N2; U-NATIVE-BINDING | NOT RUN |

## RSDF-001 — stale disposition, genuine unchanged acceptance

**Inputs/actions.** Obtain C0's genuine accepted original sale/portion and A-CORE,
actual configured sufficient inspection, original owner and observed D0. A valid
separate one-unit sellable operation commits C1 and advances CURRENT DISPOSITION
to D1. Keep A-CORE correct; make every other required mutable assertion current.
Explicitly submit one remaining unit with only disposition assertion D0 stale,
under O-STALE. Test a delayed competitor and the same ordered race with two admitted
Clients; the first unit must already be durably committed before the stale boundary.

**Expected.** O-STALE has a deterministic stale CURRENT DISPOSITION business
conflict and no new effects. C1 remains exactly 3 EACH/100.00, availability 3,
disposed current quantity/cost 1/20.00 and awaiting 1/20.00. Entitlement 1/50.00,
due 100.00, actual payout 0.00 and cash 500.00 remain. Neither the accepted two-unit
quantity nor the earlier one-unit return is reset. A retained refusal is R-STALE;
the old D0 request is never silently upgraded to D1. The claim's timely original
submission and genuine accepted status survive later stock processing after expiry.
If the sole stale assertion cannot be bound natively, retain the run gap under
RSDF-007 instead of reporting that some unrelated failure proved this case.

**Sources.** OPS §§5/8.1/11–12; INV §§4.5–4.6/5.1–5.4; QA §§2/5–6/10; OWN timing;
BASE RSD-003/011(b).

## RSDF-002 — acceptance binding and mixed-invalid refusal

**Inputs/actions.** At C1, obtain actual A-CORE and independently genuine A-OTHER
for a different accepted original sale/portion within the same permitted branch
and read scope. Preserve CORE's target and all other facts. (a) With current D1,
assert A-OTHER instead of A-CORE using a fresh operation. (b) In a separate fresh
operation, combine the wrong acceptance assertion with old disposition assertion
D0. Do not use missing/corrupt proof or revoked access to simulate either mismatch.

**Expected.** (a) The known wrong original-acceptance/source binding refuses the
stock action; (b) the mixed-invalid action also refuses with no effects. C1 and all
common quantity/value/money/history invariants remain exact. Neither request can
be repaired by treating CORE's claim, balance or eligible-but-unaccepted decision
as its accepted original. The isolated stale-only result is fixed by RSDF-001.
The first error of (b), and a literal acceptance-specific wire code, are not chosen
by these sources: U-ASSERTION-PRECEDENCE remains unresolved. Do not inspect runtime
ordering to invent this expectation. Once either actual deterministic refusal is
durably retained, its exact original result cannot change on matching recovery.

**Sources.** OPS §§5/8.1; INV §§4.6/5.1–5.4; ORD acceptance/history; QA §§2/5;
BASE RSD-010/011.

## RSDF-003 — retained original refusal survives source progress and restart

**Inputs/actions.** Continue RSDF-001 only after R-STALE is durably retained.
(a) Lose its response, duplicate/reorder the exact original request, cancel only
the UI wait, partition/reconnect, and query or retry the unchanged operation.
(b) Separately authorize a fresh D1 one-unit operation for the remaining original
source; commit C2/D2. Restart Master and Client/reopen the supported app, reauthenticate
the original actor or use an explicitly permitted historical recovery reader,
then recover O-STALE without changing its original request.

**Expected.** (a) Recovery returns exactly R-STALE, including original actor/source/
result and refusal-time details; C1 stays 3/100.00 and awaiting 1/20.00. Duplicates
share that original refusal, with no stock or business-effect set. (b) Fresh current
reads show C2: 4/120.00, availability 4 and awaiting 0/0.00. The separate remaining
post alone added 1/20.00. O-STALE still returns exactly R-STALE, not today's source
exhaustion, D2 details, recomputed totals or the other operation's committed result.
All cuts retain entitlement 1/50.00, due 100.00 and cash 500.00. Original acceptance,
inspection, first/second post, earlier return and original source identities remain
distinct. Cancellation or reconnection creates no fresh stock or physical-payment
instruction. Protected result readers survive the supported restart/compatibility
path; missing genuine retained proof follows RSDF-006, not fabricated recovery.

**Sources.** INV §§5.1–5.4/8/10; OPS §§5/8.1; ORD history; QA §§2/5/7/9–10;
SCN REL-04/08; BASE RSD-010/013.

## RSDF-004 — unchanged retry versus different business work

**Inputs/actions.** Begin at C1 with retained R-STALE. (a) Retry O-STALE with the
same original content, actor, source, inspection and D0; only legitimate transport
credentials/request delivery change. Separately reuse O-STALE after changing D0
to D1, quantity, route/destination, source, inspection evidence or originating
actor, one change per variant. (b) Explicitly submit a different identity with the
same still-stale D0 business assertions. (c) After protected refresh, explicitly
choose a new operation for exactly the remaining one unit at D1. Then try another
new operation to post any already consumed current accepted unit at C2.

**Expected.** (a) Exact matching retries recover R-STALE and leave C1 unchanged.
Changed same-identity semantics cause identity conflict/access denial without
mutation or alteration of R-STALE; refreshing D0 is a business-input change.
(b) The deliberately different stale operation has its own refusal and no effect;
it neither adopts R-STALE nor becomes valid because its ID is new. (c) The explicitly
new, correctly refreshed remaining-unit action commits exactly +1/+20.00 to C2
4/120.00 and source remainder 0. A new identity cannot reuse disposed units or the
unaccepted original entitlement; the additional repost refuses with C2 unchanged.
Old O-STALE remains its old refusal throughout. No transport timeout, mismatch or
conflict automatically generates weaker content, fresh consent or another ID.

**Sources.** INV §§5.1–5.4/10; OPS §§5/8.1; ORD history; QA §§2/5–6/10;
BASE RSD-010/011(b).

## RSDF-005 — owner and current Master authority remain independent

**Inputs/actions.** Use C1, correct A-CORE, current D1 and a fresh otherwise-valid
one-unit operation to isolate authority. (a) Directly invoke protected same-device
and separate Client paths as a non-owner, admitted-device-only/service identity,
wrong branch or ungranted employee. The actual authorized return owner may differ
from the original sale operator; no transfer of the original sale is required.
(b) Keep a Client's cached grant/live session; activate permission removal, account
disable or session/device revocation on the Master before the uncommitted protected
boundary, then reconnect/restart or release the deterministic waiting request.
(c) After retaining R-STALE, withdraw its employee's result-read access. Try recovery
from stale UI and then from a separately authorized current historical reader.

**Expected.** (a/b) No new post: C1 and common invariants remain unchanged. Client
grants, original acceptance/inspection and missed acknowledgements cannot confer
current owner/permission/session/device authority. Actual local activation controls
enforcement without central or Client acknowledgement. (c) Unauthorized recovery
cannot disclose private original result, customer/inspection or cost details;
shared-device UI clears protected prior-user state while retaining unresolved
operation identity for an allowed recovery route. The permitted reader obtains the
exact allowed projection of R-STALE with unchanged original actor and evidence;
supervisor recovery requires its existing explicit permission/audit. Withdrawal
does not erase the refusal, acceptance or prior stock and does not permit another
employee to execute the original actor's operation as new work.

**Sources.** AUTH; OPS §2/5/8.1; POL §§1–2; INV §§5.1–5.4; ORD history;
QA §§2/5/9–10; BASE RSD-008/009/010.

## RSDF-006 — unavailable proof is not an authoritative stale refusal

**Inputs/actions.** Use only supported synthetic failure preparation, preserving
existing trusted state. (a) Make essential original paid/accepted source, issued
cost, earlier return, inspection or BEFORE/resource reconstruction missing, corrupt,
unsupported or ambiguous. A caller's A-CORE/D1 label or current numeric balance
does not establish genuine source evidence. Attempt the stock request. (b) From a
separate genuinely retained R-STALE cut, make its required original-result evidence
unavailable/corrupt, and attempt query/retry after restart and later source change.
(c) Interrupt durable refusal recording before any conclusive result exists.

**Expected.** No new stock/money/source effects; last trusted C1 or C2 history and
accepted obligations are preserved. (a) Missing proof stays an explicit evidence/
recovery unavailable or held boundary, never invented acceptance, unused source,
original cost or an authoritative D0-versus-D1 business CAS refusal. (b) An
unrecoverable result is reported honestly; current state, cached text or fabricated
history cannot reconstruct the exact original R-STALE. Once genuine retained
evidence is available again, recover that exact result without changing the request
or repeating stock. (c) Unknown/not recorded/infrastructure state cannot be
permanently labeled the original deterministic refusal while a handler may still
resolve it. Retain the original operation for safe recovery; do not create a new
request or claim exact-result retention without a durable original. If unavailable
evidence prevents independent reads, those assertions remain pending until genuine
recovery, rather than displaying an invented known numeric projection.

**Sources.** OPS §8.1; INV §§5.2–5.4/8/10; ORD applicability/history;
QA §§2/5/7/10; BASE RSD-003/012/013.

## RSDF-007 — native binding and elapsed-source prerequisite

**Inputs/actions.** Before claiming L2/L3 stale/refusal evidence, bind the unchanged
CORE business sequence to genuine original production sale, full receipt history,
original ordinary terms/current applicable rule, immutable Master submission,
already-accepted two-unit decision, earlier return/refund/disposition and actual
inspection/source reconstruction. Obtain actual D0; commit the genuine first unit
to obtain D1 through each required same-device and LAN path. The timing fixture's
Master submission is exactly at the inclusive 336-hour expiry; stock processing
is later. Separately declare when no native fixture can bind these facts or expose
the isolated required assertion. Do not fabricate a previously accepted origin.

**Expected.** A bindable genuine fixture reproduces C0 then C1 exactly and enables
RSDF-001–005 with unchanged oracles. The already timely claim and its genuine
accepted obligation do not expire during later stock processing. No original
quantity, entitlement, source allocation or signed historical representation is
weakened to make the fixture runnable. An unbindable native fixture remains an
identified BLOCKED/NOT RUN verification or implementation prerequisite; it cannot
count as an authoritative rejection, an original-result recovery pass or native
coverage from controlled ports/mocked acceptance. An eligible or PENDING decision,
receipt photograph, claimed date or manually entered balance is insufficient.
Policy applicability, defective/partial-delivery cases and any missing exact-error
precedence keep their own unresolved status. Central and unexecuted platform/owner
results remain held or NOT RUN.

**Sources.** ORD scope/applicability/acceptance/history; OWN elapsed/device/local;
OPS §§5/8.1; INV §§4.5–4.6/5.2/8/10; QA §§2–5; BASE RSD-010/011.
