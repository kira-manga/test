# Supplier cash payment original recovery — additive frozen v1

All cases are **UNRUN**. This additive v1 preserves every prior COS, supporting
DATA and retail-refund frozen file unchanged. Scope is one **genuinely accepted,
currently authorized, unchanged same-branch EGP supplier inventory payable** and
its one original cash payout. It does not decide invoice approval/matching,
credit/advance/return/dispute policy, shared settlement authority, stock release,
valuation corrections, foreign currency or unknown-outcome resolution.

[Business fixtures](supplier-cash-payment-original-fixtures-v1.json) fix the
numeric source and checkpoints. [Supporting inert supplier DATA](supporting-inert-supplier-payment-data-fixtures-v1.json)
fix only comparisons under the existing independent DATA contract. Labels and
checkpoint fields are test semantics, not production types, a wire schema, API,
native machine profile, accepting proof producer or evidence of present support.

## Sources and bounded coverage

- **P**: [physical observation behavior v1](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md),
  §§Business boundary, Public local interaction and recovery semantics, Verification
  boundary: durable contemplated action, original employee/device/presentation,
  retained observation independent from application, exact retry, current release,
  and genuine production integration. Purchasing cash authority below supplies the
  supplier-payment business precondition; no new native capability is inferred.
- **S**: [original purchasing specification](../../requirements/original/POS_PURCHASING_AND_RECEIVING_DESIGN.md),
  §§1–2, 5, 8–9: separate receipt/invoice/actual settlement, designated posting
  branch, delegated limits, actual assigned-drawer cash, one allocation, no second
  stock/expense, protected supplier reporting and durable original recovery.
- **O**: [operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md),
  §§4.1–4.3, 11–12: counted/exclusive cash custody, one purpose-classified pay-out,
  sufficient physical/recorded cash, immutable close and atomic result/audit/outbox.
- **D**: [domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md),
  §§2.2–3, 4.7–4.8, 5.1–5.3, 6–8: scoped original sources, supplier remaining
  allocation, unchanged stored result, fresh authorized recovery and no actor/custody
  adoption. Candidate procedure names are not claims about implemented interfaces.
- **M**: [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets:
  current authoritative permission/session state, including delayed private release.
- **A/Q**: [acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md),
  CASH-03/06/12, PUR-01/08/16, REL-04/10 and CFG-05/06;
  [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2, 4–5,
  Q-DB-02/03/04/06, Q-SEC-02/03/04/06/09, Q-RES-02/09 and Q-NAV-06/07.
- **DATA**: [independent inert-original DATA contract](supporting-inert-original-data-v1.md):
  complete equal descriptors match; any changed bound descriptor does not; match,
  mismatch and disposal confer no authority or execution.
- [Device verification split](../../requirements/OWNER-DEVICE-VERIFICATION.md):
  required non-device integration is not waived; installed/device runs stay separate.

These cases cover only the supplier cash-payment/original-recovery **slice** of
PUR-01/08/16 and the cited cash/reliability gates. They do not qualify quick receiving,
the original invoice-1,000/advance-200/payment-500/credit-100 example, receipt
inspection, disputes, central restore or full scenario/platform acceptance.

## Fixed admitted source and independent arithmetic

The already recognized, uncontested original invoice is ten base units at EGP
35.00 = **350.00**, with tax, discount and other charges zero. Genuine upstream
receipt/acceptance/matching and authorization already establish its lawful payable
350.00, with no prior payment, advance or credit. The original receipt/invoice
allocation and current stock snapshot are ten units/carrying value 350.00. This
is a pre-payout snapshot, not permission to recognize stock or debt from a fixture.

Today's genuinely assigned drawer opens with counted/available cash **1,000.00**;
all other cash movements are zero. One original physical payout is **350.00**.
After financial application, expected drawer cash is **650.00** and remaining
recorded supplier due is **0.00**. The original authorized/source invoice amount
stays 350.00. A distinct earlier closed cash record of 840.00 stays immutable.

At **S2**, the successful 35,000-minor outflow has genuinely been captured but is
not financially applied: expected physical cash after that observation is 65,000,
recorded drawer ledger is still 100,000, recorded supplier due is still 35,000,
and unapplied observed outgoing is explicitly 35,000. This is not “not paid,” a
new instruction to pay, an applied settlement or a silently zeroed obligation.
At **S3**, one original application posts cash -35,000 and supplier payable
settlement -35,000, yielding ledger 65,000/due zero and one linked allocation.

Every payout, retention, lookup/retry and reopen has **zero additional stock
quantity/value, receipt, invoice, receipt-billing allocation, acquisition cost,
operating expense, new supplier payable, credit or advance effect**. Only the one
permitted financial application settles the existing payable. Paying inventory is
not recognizing another expense or purchasing the same goods again. Statutory
account/tax mappings and any original acceptance policy remain prerequisites.

## Genuine execution prerequisites

1. A supported qualified local origin with one active Master, actual protected
   durable storage, admitted device and current employee/session. Real payout,
   amount/target/supplier/branch and assigned-drawer authority are checked at the
   Master; public role rows, copied labels and permission hints are not grants.
2. Supported genuine business paths have already produced the original accepted
   receipt/invoice/payable and approved uncontested cash settlement basis. Actual
   currently permitted complete reads verify supplier identity, original document
   and amounts/versions, receipt-invoice allocation, designated same posting branch,
   outstanding payable and no previous advance/payment/credit. No fixture Boolean,
   inserted accepting row or assumed invoice policy substitutes for these facts.
3. Genuine counted opening, current exclusive custodian/open drawer session and
   sufficient actual/recorded cash. No new cash source, automatic replenishment,
   reassignment, safe acknowledgement or old closing record supplies money/authority.
4. An actually supported original supplier physical-payout path durably retains the
   contemplated action before its one instruction, then captures the operator's
   genuine SUCCESS observation under the original native identity. Arbitrary
   certificate/source copies, invented profiles or fake authenticated producers are
   not accepting evidence. This design does not assert that a provider exists.
5. A real capture-only boundary establishes S2 independently from S3. Original/native
   history, protected observation/result projections, required original completion/
   current-closure facts and actual owner release/reopen bindings must be observable.
   Missing evidence is BLOCKED/UNRUN, not a zero history/count or inferred success.
6. Actual financial application atomically links one supplier settlement/allocation
   and cash movement with the durable result, audit, journal and outbox. Its recovery
   projection uses current private-release authority and preserves original payer,
   device, presentation, supplier target, source and cash custody.
7. Close actual UI/runtime/native/database owners and reopen the same retained
   origin/storage **twice**. Reauthenticate before any protected frame. No retained
   callback/principal, copied installation, new Master/epoch or simulated native
   owner supplies either cold reopen. Original pending facts stay outside a new
   employee's ordinary UI.

Required non-device cases use actual production services/SQLite and the protected
same-device adapter. Add an admitted separate client over genuine local communication
and a high-level production UI journey where those layers are claimed. Synthetic
local fixture/rehearsal money is used; no real supplier or bank funds are moved.
Inert DATA comparison does not replace any prerequisite.

## CSP-001 — one supplier cash payout across observation/application and two reopens

**Sources:** P/S/O/D; A PUR-01/08/16 payment/recovery slice, CASH-03/06, REL-04/10;
Q Q-DB-02/03/04, Q-SEC-02/09, Q-RES-02/09, Q-NAV-06.
**Fixture:** F-SUPPLIER-CASH-ORIGINAL. **Layer:** genuine required non-device native/
persistence/business integration; separate local-communication and UI variants.
**Profiles:** N0/N1/N2, N4 lost/duplicate reply and N5 actual cold owner reopen.

1. Verify **S0** through currently authorized original-source and independent cash/
   supplier views: admitted payable 35,000, ledger/available cash 100,000, no payout,
   observation or applied settlement/financial application. Capture original identities,
   receipt/invoice/stock snapshots and the earlier immutable close.
2. With genuine current original payout authority, retain the contemplated action
   durably and display exactly one original 35,000 EGP CASH instruction (**S1**).
   It is bound to supplier, invoice/payable/allocation/version, original actor/device/
   presentation and paying drawer/session. No invoice/stock recognition is repeated.
3. Record one successful cash outflow through that actual original path. Establish
   **S2**, captured SUCCESS and application deliberately pending. Cancel a UI wait
   or lose its response without treating the real outflow as absent or undone.
4. **Cold reopen 1:** release every actual owner, reopen the retained origin offline
   and authenticate current private-release authority. Recover/redeliver only the
   exact original captured observation. Do not instruct another payout or apply it
   in this recovery-only step. Independently verify exact S2.
5. Under actual current application authority, financially apply the already-observed
   original once, with no second physical instruction. Establish **S3**; exercise a
   lost-final-response variant and inspect independent committed cash/supplier facts.
6. **Cold reopen 2:** release the actual owners again, reopen/authenticate currently
   and recover the same original request/outcome/result and linked IDs. Repeat exact
   lookup/retry twice through the protected path.

**Expected:** S2 retains one instruction/physical payout/SUCCESS observation,
application and applied settlement/allocation/cash-movement counts zero, observed outgoing
35,000, unapplied observed outgoing 35,000, expected physical cash 65,000,
recorded ledger 100,000/due 35,000. S3 has exactly one original financial
application, linked settlement/allocation/cash movement of 35,000, signed cash/
payable effects -35,000, ledger/expected physical cash 65,000 and due zero.
Original authorized amount/source document remain 35,000, stock remains ten units/
value 35,000 and earlier close remains 84,000. No second payout, new invoice/payable,
receipt/cost/expense/credit/advance or rewritten original fact. Read/security audits
may occur and are not duplicate business effects. WAN/standby acknowledgement is
not the ordinary local completion gate. Missing genuine boundaries block the case.

## CSP-002 — retained supplier payout is not current release or payment authority

**Sources:** P/M/D/S §8; A CASH-06, CFG-05/06, REL-04; Q Q-SEC-03/04/06/09,
Q-NAV-06/07. **Fixture:** separately reset S2 and S3. **Profiles:** N2/N5/N7;
revoked original session, withdrawn projection permission, missed/stale notification,
a different unauthorized employee and withdrawal during a pending private response.

1. After a genuinely authorized captured payout, withdraw the current interactive
   session/projection authority. Close/reopen actual owners twice, retaining the
   original observation/result; do not apply S2 during these recovery-only variants.
2. Request private supplier/payment/result details under stale or absent authority,
   including direct request paths and an already started response whose permission
   is withdrawn before its private publication.
3. Use a genuine separately permitted recovery inspector to observe retained facts.
   Its actual current grant, not job title or old DATA, permits only its projection.

**Expected:** No private/partial result or protected frame is released to an
unauthorized caller, even with live RPC/old Client hints. Retention/redelivery of
the already captured original survives originating-session loss without reviving
credentials or authorizing another financial action. S2 stays S2; S3 stays S3.
The next employee inherits no instruction, credential/private presentation or
payer/cash custody. No new payout/application/business effect. Withdrawal cannot
recall already legitimate disclosure or undo actual cash movement.

## CSP-003 — exact supplier original retry versus materially changed content

**Sources:** P/D/S §9/M; A PUR-16 and REL-04 recovery slice; Q §5 duplicate/wrong
scope, Q-SEC-09 and Q-RES-02. **Fixture:** S3 after two cold reopens, independently
reset for each supplied one-field changed-original variant. **Profiles:** N2/N4/N5.

1. With fresh actual recovery authority, retrieve/retry the exact original twice.
2. Under the genuine supported protected original retry/capture/recovery paths,
   independently change original amount/currency/tender, supplier/invoice/payable/
   receipt-allocation/source cut/branch, document version, payer/device/presentation,
   paying drawer/session, purpose or captured outcome while reusing the operation ID.
   A candidate is not separately authorized to create a new payout. Do not invent an
   input setter, native proof producer or accepting interface to submit these cases;
   unavailable real bindings remain explicit gaps.

**Expected:** Exact original returns the identical S3 request/outcome/result with
no new instruction or effect. Materially changed original is refused/conflicting
or access denied, never a new accepting original or second payment. S3 facts and
all source/stock/cost/earlier-close snapshots stay exact; denied scope releases no
private result. Fresh connection/token/routing state or a genuinely authorized
recovery inspector may change without rewriting the original payer/presentation/
custody or original semantic content. No machine/error code is guessed. DATA
mismatch is supporting comparison only, not execution of this protected case.

## CSP-004 — pre-payout cash, current-authority and durable-recording guards

**Sources:** S §§2/5, O §§4.1–4.2, P/M; A CASH-12, REL-10; Q §5 wrong actor/failure
before commit, Q-DB-06, Q-SEC-06. **Fixture:** independently reset S0 for each
`pre_payout_guard_variants` condition. **Layer:** genuine production guard boundary;
N2/N5/N7 as applicable. No physical action has occurred in these variants.

1. Keep the genuinely accepted/authorized payable at 35,000. Independently establish:
   cash physically/recordedly available only 34,999; original session revoked;
   payout permission withdrawn; or known inability to retain the required original
   observation/action before any instruction. Use actual current checks/faults,
   not a fixture permission flag. For storage failure, require a genuine known
   pre-instruction failure boundary; an ambiguous post-action fault is not this case.
2. Attempt the original payout through the protected request path. Use a separately
   currently permitted inspector for evidence unavailable to the rejected caller.

**Expected:** No new instruction/physical payout/captured successful payout,
application/applied settlement/allocation/cash movement or falsely paid success. Recognized
due remains 35,000; cash remains 34,999 for insufficient-cash variant and 100,000
for the other variants. Zero new payable/stock/value/receipt/cost/expense effect.
Insufficient cash requires actual permitted replenishment/alternative outside this
case, not fabricated cash or a negative drawer. Missing durable capacity/binding
blocks new instructions, not unrelated safe work; no numeric capacity is invented.
This pre-payout expectation must not erase/reclassify an already performed S2 event.

## Separate useful inert supplier-original DATA comparisons

The existing independent DATA contract is applicable because supplier identity,
original invoice/payable/receipt allocation, purpose and paying cash custody are
new bound original fields in this additive input. Its eight descriptor groups are
preserved only as inert fixture semantics; no tender certificate/native machine is
introduced. These cases cannot pass CSP-001–004, PUR/cash/reliability gates, native
cold reopen, SQLite/RPC/UI integration or monetary acceptance. Missing an existing
comparison boundary is BLOCKED; stronger evidence is never manufactured.

### CSP-DATA-001 — complete identical supplier DATA match

Compare D-SUPPLIER-A with itself and a separately constructed complete identical
copy. **Expected:** MATCH for both, retaining actor, operation, command, source,
captured Start, certificate, requirement and outcome descriptors. No authority,
authenticity, instruction, native consumption, payout or financial application.

### CSP-DATA-002 — every original group and nested supplier field is bound

For each of eight independent top-level changes and each supplied nested change,
start from a fresh complete copy, change only that field and compare against the
unchanged reference. Then compare a fresh identical copy again. **Expected:**
DOES_NOT_MATCH for every changed candidate; unchanged copy MATCHES. No supplier/
invoice/payable/settlement target/source/branch, original amount/tender/purpose,
payer/device/presentation, drawer/session or physical outcome may be ignored
because operation ID agrees. The original SUCCESS/35,000 payout DATA stay exact.
No comparison accepts a payable or executes cash/debt/stock/expense effects.

### CSP-DATA-003 — match, mismatch, repetition and disposal remain inert

Repeat the complete match/mismatch inputs; where an existing comparison context
supports disposal, dispose it. **Expected:** supported comparisons retain MATCH/
DOES_NOT_MATCH results. None creates current session/approval/admission/dispatch
permission, consumes a native original, exposes a new private grant, instructs/
executes a payout or applies supplier allocation, debt, stock/value or expense.
Comparison/disposal is not native settlement/current-closure proof. Post-disposal
comparison behavior is not specified. Opaque DATA are not genuine accepted payout.

## Unknown prerequisites, policy limits and execution split

Genuine accepted payable/complete protected source reads, lawful matched receipt/
invoice basis/current approvals, designated same-branch settlement authority,
current cash custody, actual original payout capture/retention and capture-only
S2, financial application/recovery, native protected history/closure and two real
owner reopens remain prerequisites. They are not supplied by this specification.
Missing bindings are BLOCKED/UNRUN. No invoice/credit/return policy, machine profile,
history size, resource limit, timeout or capability is chosen to fit a provider.
If a qualification limit is needed, declare its actual supported behavior and
approved bounded execution plan before running; absence is not a passing result.

Required non-device production integration remains required. Installed Android,
iPhone/iPad, simulator/emulator, Windows/macOS packaged and owner/peripheral
campaigns remain separately UNRUN/deferred; name supported platform/minimum OS,
revision/links/data and actual observed evidence per case. Native foundation
candidates are not support claims. Central work remains held. This bounded payment
does not qualify supplier credit/advance/dispute/return, procurement sharing,
foreign currency, full statutory accounting or broader native/platform campaigns.

Freeze this v1 and its two new fixtures before execution. Retain every prior
frozen version; any correction requires an independently derived separate version
and rationale, not changed expected outcomes to accommodate implementation.
