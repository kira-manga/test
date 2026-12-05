# Frozen cases — cold original cash collection v1

All cases are UNRUN. Stable IDs and checkpoint meanings are fixed in v1. Semantic
classifications below are expected behavior, not invented production result codes.
Every case uses fresh synthetic data; none mutates preserved evidence.

## Sources and shared assertions

- **P**: [physical observation v1](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md)
  §§Business boundary, Public local interaction and recovery semantics, Financial
  and inventory invariants, Verification boundary.
- **M**: [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets.
- **A**: [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md),
  referenced stable scenario IDs.
- **O**: [operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
  §§4.1–4.2 (cash custody/change), 8 (retail reservation/finalization), 9 (payment).
- **D**: [domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
  §§2.2–3 (original actors, scoped durable state), 4.1 (real account enrollment),
  4.6 (valuation), 5.1–5.3 (same original command/result), 6–8 (reads/recovery).
- **Q**: [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md)
  §§4–5, Q-DB-02/03/04/06, Q-SEC-01/02/03/04/06/07/09,
  Q-NAV-03/06/07 and Q-PERF-06.
- **R**: [protected read v1.1](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md),
  bullets 5–11.

Layer **I** means required actual production integration with durable SQLite and
real native origin/history, plus the supported protected local adapter; **L** adds
admitted-client real local communication and **U** the high-level production UI.
Installed variants of I/L/U remain in the separate device campaign described in
README.md. Pure/controlled cases cannot substitute for I.

Freeze the exact original request before its instruction: operation, payable
document/version, amount EGP 12,000 minor, cash tender, original employee/device
and actual interactive presentation. Capture genuine producer-issued identities
and display-safe original snapshots at their named checkpoints. Such captured
identities must compare exactly equal after recovery; labels/copies are not proof.
Do not bind a retained observation to the recovering person's identity.

Checkpoint C0 is before collection; C1 is the durably retained contemplated action
and stock reservation followed by one legitimately displayed original instruction;
C2 is a durably captured outcome with financial application deliberately still
pending; C3 is the acknowledged paid retail result. Use a real supported boundary
to establish each checkpoint. If C2 cannot be established, its cases are blocked,
not simulated by an accepting fake callback. Exact totals are in fixtures.json.

At C3 require one sale, one receipt, one original collection application, received
15,000/change 3,000/net cash 12,000, drawer 112,000, stock 3, no remaining reservation,
carrying value 6,000 and original sale cost 4,000. The original gross/paid amount is
12,000, tax/discount/charges zero and remaining payable zero. Observe costs only
through a separately authorized cost projection. Recovery adds zero money,
stock, allocation, liability, sale, receipt, tax or kitchen effects. Necessary
security/read audits may occur; they are not a second business effect.

Cold close/reopen means release the actual UI/runtime/native and database owners,
then reopen the same retained local storage without an old object, principal,
callback or private cache supplying authority. Do not clone another installation
or assign a new authority epoch. On process recreation authenticate before any
protected frame; current permitted recovery is required for private disclosure.

## COS-001 — founding employee, committed original after cold reopen

**Sources:** P interaction/recovery; O §§4.2, 8–9; D §§5, 7; A CASH-01/03/06,
PAY-03, REL-01/04/07; Q Q-DB-04, Q-SEC-02/09, Q-NAV-06. **Layers:** I/L/U.
**Fixture:** F-FOUNDING. **Variants:** N2 baseline; N1, N3 reconnect and N4 lost
final reply. Same-master close/reopen is N5; native/device variants are deferred.

1. Use the genuine founding employee, admitted device, current local session and
   own drawer/order grants. Drive C0 → C1 → captured successful C2 → C3 once.
2. Save the complete original request, observed success and acknowledged public
   result/linked identities. Close every owner and reopen offline.
3. Authenticate the same employee afresh and use the supported currently permitted
   original-recovery path for that exact request. Repeat recovery before and after
   a second cold reopen; reconnect/refresh may change current transport credentials.

**Expected:** The original employee, device, presentation, request, successful
outcome and committed document/receipt/result identities remain exact. C3 totals
remain exact; there is one original instruction, one captured successful fact and
one collection application. Recovery shows the existing record and offers no new
physical receipt/change instruction. No stale bearer or cache is accepted as
current authority; no internet or new master appointment is required.

## COS-002 — later-enrolled employee has a real earlier source

**Sources:** P original authority/identity/retention; M; D §§2.2, 3, 4.1, 5;
A OWN-01/02, REL-04; Q Q-DB-02, Q-SEC-03/04/09. **Layers:** I/L/U.
**Fixture:** F-ENROLLED. **Variants:** N2/N5, with N7 later account/policy changes.

1. Establish native origin without ACTOR-E, then create ACTOR-E through supported
   actual enrollment and activate its scoped collection/cash/recovery grants.
2. ACTOR-E performs C0 → C3. Capture its original source identity, account/policy
   cut and display-safe actor snapshot. Later supported account changes may alter
   today's label or remove its permission; retain those changes chronologically.
3. Cold reopen and recover using a genuinely currently authorized permitted route
   (same employee where allowed; separately authorized recovery otherwise).

**Expected:** The original ACTOR-E enrollment precedes its original instruction.
Recovery uses that actual earlier source and exact original cut/snapshot, retains
ACTOR-E attribution and C3 totals, and issues no physical instruction. Today's
census/name/permissions cannot replace the earlier source or rewrite it. Original
permission and current private-release permission remain separate facts.

## COS-003 — no original authorization; later rights do not invent it

**Sources:** P new-instruction/current-authority and exact-original semantics; M;
D §§4.1, 5; A OWN-01, CFG-03, STK-01; Q §5 wrong-actor/scope, Q-SEC-01/03/06/09.
**Layers:** I/L/U. **Fixture:** F-FOUNDING at C0; F-ENROLLED before enrollment.
**Variants:** unauthenticated, admitted-device-only, original account disabled,
revoked session, explicit local deny, other branch account, ACTOR-E not yet enrolled.

1. Attempt the instruction through the actual protected request path for each
   independently reset negative variant; do not rely only on a disabled UI control.
2. Later legitimately enroll/enable/grant and authenticate where applicable.
   Use recovery/history-only for the earlier denied request or a caller-claimed
   earlier physical success; do not submit a separate new authorized instruction.

**Expected:** No original instruction, captured authorized success, paid result,
cash application, receipt, stock reservation or sale was created by the denied
attempt. C0 totals remain exact. A later current grant cannot manufacture an
authorized earlier source or turn claimed scalar data into an original success.
Unauthorized scope discloses no private result. A genuinely new permitted action
is outside this recovery-only step and must not be silently synthesized.

## COS-004 — Master withdrawal wins before original admission

**Sources:** P current new-action authority and withdrawal; M; O §8; A CFG-05/06;
Q §5 stale state, Q-SEC-06. **Layers:** I/L/U. **Fixture:** F-FOUNDING or F-ENROLLED
at C0. **Variants:** N7 activated permission deny, account disable or session
revocation, with N3/N4 missed notification and retained client RPC session.

1. Let the client retain its old permission hint and request. Before authoritative
   instruction admission, apply the real local withdrawal and observe activation.
2. Release that request, then cold reopen and repeat its history/recovery lookup.

**Expected:** The Master denies the new instruction even if the client missed the
change or holds an existing connection. C0 money/stock/documents remain exact;
no physical instruction or successful captured original exists. Reopening cannot
resurrect the stale grant. Security denial audit, where required, is allowed.

## COS-005 — captured success survives loss of its interactive session

**Sources:** P captured outcome retention, application/observation separation and
new-user isolation; M; D §§3, 5; A OWN-02, CASH-06/08, PAY-04, STK-08, UX-06;
Q Q-DB-02/03, Q-SEC-03/04, Q-NAV-07. **Layers:** I/L/U.
**Fixture:** F-FOUNDING/F-ENROLLED at C2-SUCCESS. **Variants:** N2/N5; original
session revoked, account disabled or collection permission removed (N7).

1. After the genuine authorized instruction and durable successful physical
   observation, keep financial application pending at the supported C2 boundary.
2. Withdraw the original interactive session/permission, close and reopen, then
   log a different employee into the UI. Exercise supported retention/redelivery
   of the already captured original and separately authorized recovery inspection.
3. This step performs recovery/retention only; it does not apply the collection or
   ask anybody to handle cash again.

**Expected:** The original success, received 15,000/change 3,000 and original
request/employee/device/presentation are retained exactly. C2-SUCCESS ledger
totals remain exact: expected drawer 100,000, stock 5/reserved 2, no sale/receipt or
financial application, payable 12,000. The pending observed net cash 12,000 is
explicit; the POS cannot report the physical action as not performed or the sale
as paid. Retention needs no revived interactive session; private disclosure and
any separate application need their actual authorization. The new user's UI gets
no old instruction, private presentation, credentials or automatic cash action.

## COS-006 — valid historical original is not current private-release authority

**Sources:** P original retention and withdrawal boundaries; M; R bullets 6/10/11;
D §§5.3, 6; A CFG-05/06, OWN-02/03, REL-04; Q Q-SEC-06/09, Q-NAV-06.
**Layers:** I/L/U. **Fixture:** either origin at C3. **Variants:** N2/N5/N7; revoke
session or deny the requested recovery projection; omit notification (N3/N4).

1. Preserve a valid original C3 instruction, outcome and business result. Close and
   reopen with genuine history. Attempt release under the old session/current deny.
2. In a separate variant, start a currently permitted recovery read, then activate
   withdrawal before its private response is published; release the blocked read.
3. Use an actual separately permitted recovery route and authorized inspector to
   establish that original business facts remain unchanged.

**Expected:** The stale/withdrawn read exposes no private or partial result, even
one protected frame. Historical verification cannot create current login,
financial permission or a private release grant. C3 and the exact original success
remain retained and recoverable through the permitted route, with zero duplicated
effects and no new instruction. Withdrawal does not erase a prior disclosure or
claim that earlier physical cash was undone.

## COS-007 — success, not-performed and unknown stay distinct when reopened

**Sources:** P physical outcome distinctions and financial invariants; O §§8–9;
A PAY-02/04, CASH-08, STK-08, REL-04; Q §5 restart/UI transition, Q-DB-02/03.
**Layers:** I/L/U. **Fixture:** independently reset C2-SUCCESS,
C2-NOT-PERFORMED and C2-UNKNOWN. **Variants:** N2/N4/N5, wait cancellation.

1. Capture each genuine original outcome once at C2. Successful observation is
   received 15,000/change 3,000; not-performed is received/change zero; unknown has
   no confirmed received/change/net amount.
2. Close/reopen and perform only supported original retention/recovery. Cancel a
   UI wait and recover again using the same original identity.

**Expected:** All three original classifications are exact and durable, never
collapsed into success, absence or not-performed. No C2 variant becomes a paid
sale by lookup alone: drawer ledger 100,000, stock on-hand 5, carrying value 10,000,
application/sale/receipt zero, payable 12,000. Success-pending and unknown retain
their C2 reservation of 2; unknown retains explicit uncertainty and a timeout cannot
credit 12,000 or infer actual drawer cash. Known-not-performed reservation
settlement is not specified by the public contract and is an explicit blocked
subvariant pending separate behavior clarification; no automatic release/retention
transition is invented. Recovery issues no replacement instruction. Any later
unknown resolution must be linked without overwriting the original; that later
resolution is remaining campaign scope.

## COS-008 — storage, lost response and cancellation preserve the real cut

**Sources:** P durable-before-instruction, failure honesty and recovery; O §8;
D §§5.2–5.3; A REL-04/10, PAY-04, STK-08, UX-06; Q §5 failure cuts,
Q-DB-03/04/06. **Layers:** I/L/U. **Fixtures and separately reset variants:**

| Injected boundary | Frozen expected state after cold reopen/recovery |
| --- | --- |
| Known durable-recording failure before C1 admission | No instruction; exact C0 business state; no fabricated success or history reset |
| Captured C2-SUCCESS durable, response lost or UI wait cancelled | Exact original C2-SUCCESS retained; explicit application pending; no fresh instruction or forced rollback |
| C3 durable, final response lost or UI wait cancelled | Exact original C3 recovered once; zero additional money/stock/receipt/application effects |
| Commit cannot be determined from available retained evidence | Explicit unresolved/storage-uncertain boundary; neither success nor proven absence; original request/observation retained and no new physical action |

Use a supported deterministic fault barrier, then release all actual owners and
reopen (N2/N4/N5). A missing reply or close callback is not evidence of rollback,
commit or native completion. Repairing availability must not reset credentials,
retained penalties, original identity or history. The indeterminate variant has
no invented exact ledger cut until genuine recovery establishes C0/C2/C3; that
uncertainty itself is its exact expected result.

## COS-009 — missing or contradictory original source stays unavailable

**Sources:** P genuine original identity/current authority and uncertainty;
D §§2.2–3, 4.1, 5–8; A REL-04/09/10; Q Q-DB-02/06/10, Q-SEC-09.
**Layers:** I/L. **Fixture:** genuine F-FOUNDING/F-ENROLLED C3 in disposable synthetic
storage; intact authorized reference observation remains available separately.
**Variants:** missing original account/native origin, missing actual ACTOR-E
enrollment, missing required original instruction/outcome/effect source, damaged/
truncated/unsupported or contradictory original history, unavailable protected
read, wrong origin/branch. Current rows and permission hints may still look valid.

1. Make the selected source unavailable through a supported fault boundary in that
   disposable instance. Do not edit protected retained evidence or supply fake
   original bytes, principals or flags to fill the gap.
2. Cold reopen and request exact original recovery. Present a copied observation,
   existing business row or today's enabled census as a purported substitute.

**Expected:** No verified original success, accepting fallback, fabricated known
absence, current grant or new instruction. Report an explicit unavailable/conflict/
uncertain classification appropriate to the observable fault; no machine code is
invented. Reference C3 amounts, original attribution and documents are not repaired,
deleted or duplicated by this read. No business write, private leak or truncation
to an apparently complete history is permitted. Missing native/protected fault
binding leaves the variant blocked, never passed with a stand-in.

## COS-010 — exact retry versus changed original identity/content

**Sources:** P instruction identity, exact-original retry and immutable outcome;
D §§5.1–5.3; A REL-04, OWN-01/02, PAY-03/04; Q §5 duplicate/wrong scope,
Q-SEC-01/04/09. **Layers:** I/L/U. **Fixture:** F-FOUNDING C3.
**Variants:** N2/N4/N5; independent one-field changes in fixtures.json.

1. Cold reopen and retry/recover the exact original request with fresh valid
   current authority: it returns the retained C3 result without new action.
2. Reuse the original identity while claiming changed amount, currency, tender,
   document/version, quantity, original actor/device/presentation or captured cash
   outcome. Use the direct protected path, not only UI validation.

**Expected:** Changed semantic original content is rejected/conflicting or access
denied; C3 and the original successful received/change fact remain exact. No new
instruction or additional effects. Another employee cannot adopt the original by
reusing its operation ID; denied scope exposes no private result. A permitted
recovery from a fresh connection/session is not itself changed business content,
and does not rewrite the original employee/device/presentation. This case does not
forbid a separately authorized historical projection on another admitted device.

## COS-011 — 100,000 retries do not multiply the original or lose its source

**Sources:** P exact retry/capacity/retention; D §§3, 5–7; Q Q-NAV-03,
Q-SEC-07, Q-PERF-06, Q-DB-07. **Layers:** I/L/U. **Fixture:** either C3 origin;
the supported native and UI resource/history bounds must be declared before run.
**Variants:** N2/N4/N5; cold reopen after attempts 1, 1,000 and 100,000.

1. Submit exactly 100,000 duplicate/recovery inputs for the same original request
   through supported production paths, with fresh current authorization after each
   reopen. Repeated/delayed callbacks from a closed presentation must not start work.
2. Observe quiescent native scan/queue, presentation and entry-owned retained
   resources at each checkpoint, and recover the original request again.
3. At a declared supported capacity boundary, exercise refusal/unavailability.
   No numerical capacity or resource ceiling is guessed by this design.

**Expected:** One original instruction, one successful observation, one collection
application, one sale and one receipt remain; C3 totals and original identities
are exact after all 100,000 inputs. Each repeated input adds zero business effects.
Transient/pending/duplicate history and owned resources stay within the declared
bound after teardown, rather than growing with every input. Mandatory retained
financial evidence and separately required access audits are not disposable queue
history. Capacity failure is explicit and cannot prune a needed original source,
manufacture success/absence or reset history. An unpublished bound/fault binding
leaves that capacity subvariant blocked; passing arithmetic/count-only tests does
not qualify native restart or production boundedness.

## COS-012 — independent permitted work survives original duplicate recovery

**Sources:** P independent concurrency and no duplicated effects; O §§4.1–4.2, 8;
D §§2.3, 5.2; A CASH-02, STK-02, REL-04; Q §5 concurrent delivery, Q-DB-03/05.
**Layers:** I/L/U. **Fixture:** F-CONCURRENT; ACTOR-F and genuinely enrolled ACTOR-E
have independent current sessions, two drawers and two own orders.
**Variants:** N2/N4/N5; same original duplicate delivery and independent operation
arrive concurrently through an explicit barrier, not timing sleeps.

1. Finish/recover ACTOR-F's original operation while repeatedly delivering its
   duplicate. Concurrently perform ACTOR-E's distinct permitted two-unit order
   (the same independently fixed 120.00/150.00/30.00 tender values).
2. Cold reopen, authorize both recovery projections and recover each exact original.

**Expected:** Both distinct valid operations resolve under the original stock and
cash serialization rules; the duplicate is not a third sale. Four units sold,
stock 1, reservations zero, carrying value 2,000, total sale cost 8,000; two sales,
two receipts and two collection applications. Each own drawer is 112,000 and each
bill has gross/paid 12,000, received 15,000/change 3,000. Original actors, devices,
presentations, operation/receipt identities and cash custody remain distinct.
Recovery instructs no repeated cash action; neither employee inherits the other's
private UI or fresh authority. Progress is measured against declared supported
timeouts; no arbitrary elapsed-time success threshold is introduced.
