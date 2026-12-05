# Retail cash refund original recovery — additive frozen v1

All cases are UNRUN. This separate additive v1 preserves the existing collection
COS and inert-original-DATA v1 files unchanged. Scope is **one already-authorized,
durably accepted same-branch retail cash refund obligation** and its actual captured
cash payout. There is no new return-right decision, return/stock disposition,
supplier workflow, food workflow, exchange or unknown-outcome resolution.

[Refund fixtures](retail-cash-refund-original-fixtures-v1.json) fix the business
inputs/checkpoints. [Inert refund DATA fixtures](supporting-inert-refund-data-fixtures-v1.json)
fix the separate supporting comparisons. Field/checkpoint labels are test semantics,
not production types, an API, wire schema or an accepting proof mechanism.

## Sources and exact boundary

- **P**: [physical behavior v1](../../contracts/LOCAL-PHYSICAL-OBSERVATION-BEHAVIOR-v1.md)
  §§Business boundary, Public local interaction and recovery semantics, Financial
  and inventory invariants, Verification boundary: genuine original authorization,
  durable contemplated action, immutable captured outcome, independent observation/
  application, retention after session loss, exact retry and current disclosure.
- **M**: [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), all bullets:
  current authoritative permission/session checks; history is not a current grant.
- **O**: [operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
  §§4.1–4.2 and 8.1–8.3: actual cash payout reduces today's paying drawer; original
  sale/tender allocation/remaining entitlement; refund due is a liability; accepted
  return and stock disposition are separate from actual payout; same branch only.
- **D**: [domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
  §§2.2–3, 5.1–5.3, 6–8: scoped original sources/actors, durable operation results,
  exact semantic retry, authorized recovery and original immutable history.
- **A/Q**: [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md)
  CASH-07, OWN-02, RET-01/03/04/09, REL-01/04/10, CFG-05/06;
  [quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§4–5,
  Q-DB-02/03/04/06, Q-SEC-02/03/04/06/09, Q-NAV-06/07.
- **DATA**: the existing [independent inert-original comparison contract](supporting-inert-original-data-v1.md):
  complete identical original descriptors match; changing any bound descriptor does
  not match; agreement/disposal grants no authority or execution.
- [Device verification policy](../../requirements/OWNER-DEVICE-VERIFICATION.md)
  preserves required non-device integration while installed campaigns are separate.

The original sale is two units at EGP 60.00: historical sold quantity 2, gross/paid
120.00, tax/discount/charges zero, actual prior cash received 150.00/change 30.00/net
120.00. The verified accepted return is one original unit/60.00, already consuming
its entitlement and reserving its original cash refund allocation. One further
unit/60.00 of sale entitlement remains; paying this existing obligation must not
consume it again. Today's different drawer has counted cash 1,000.00. One actual
60.00 payout yields expected cash 940.00. No new collection, change or sale occurs.

The original accepted return's stock/valuation snapshot is a setup prerequisite.
Its disposition is not selected here. Payout and every recovery step have **exactly
zero additional stock quantity/value delta** and preserve that snapshot and the
original sale snapshots. A refund is never automatic restocking.

## Genuine integration prerequisites

1. An actual supported local qualification origin, one active Master, durable
   protected storage and real branch employee/device/session. The employee has
   current scoped payout/drawer authority and appropriate amount/target limits.
   Synthetic labels, public account rows or permission hints are not authority.
2. Actual currently authorized production reads verify the original local sale,
   receipt, original cash allocation, accepted return, remaining entitlement and
   outstanding cash refund obligation. The return/obligation must have been
   produced by supported genuine business paths, not inserted as an accepting row
   or asserted by a fixture Boolean. Existing legally/configured authorized
   acceptance is required; this design does not decide deadlines, reason rights,
   receiptless eligibility, approval policy or inspection/valuation disposition.
3. The actual original collecting/closed cash session and today's paying session
   are distinct, with verified counted opening and sufficient actual/recorded cash.
   The earlier closing record is immutable. No inferred cash or new money custody.
4. A supported original physical refund instruction/observation path durably retains
   the contemplated action before showing it, then captures the employee's actual
   successful payout under its genuine native original identity. No copied
   certificate/source, arbitrary principal or accepting callback substitutes for it.
5. A real capture-only boundary establishes R2 (captured-success, application
   pending) separately from R3 (durably applied payout). Actual original/native
   history, protected reads and required native completion/current-closure evidence
   must be available. Missing bindings block the affected case rather than proving
   it with scalar DATA, a success flag, a row count or a simulated native owner.
6. Actual production financial application atomically records the original payout,
   cash effect, liability settlement, durable result and required journal/audit/
   outbox facts. Its read/result-recovery path authorizes private release currently.
7. Close actual UI/runtime/native/database owners and reopen the same retained
   origin/storage twice. No retained callback/principal, copied installation, new
   Master or replacement epoch supplies recovery. Reauthenticate before any private
   frame; original attributed facts stay outside a new employee's ordinary UI.

Use actual production services/SQLite and the protected same-device adapter for
required non-device integration. Add an admitted separate client over genuine
local communication and the high-level production UI journey where those layers
are claimed. Controlled DATA evidence does not replace any prerequisite above.

## CRF-001 — captured cash payout, then application, across two cold reopens

**Sources:** P/O/D; A CASH-07, RET-01/03/04, REL-01/04; Q Q-DB-02/03/04,
Q-SEC-02/09, Q-NAV-06. **Fixture:** F-REFUND-ORIGINAL. **Layer:** required genuine
non-device native/persistence/business integration, plus local communication/UI
variants. **Network:** N2 WAN unavailable/no standby, repeat N1; N4 lost reply and
N5 cold owner close/reopen. All installed variants remain UNRUN/deferred.

1. Verify R0: one genuine accepted return/obligation for 6,000 minor, no actual
   payout/application, today's drawer 100,000 minor. Capture the complete original
   request/source IDs, original entitlement/stock snapshot and earlier closing cut.
2. Through current genuine interactive payout authority, durably retain the
   contemplated action and show one original instruction (R1). The instruction is
   bound to this operation/obligation/return, EGP 6,000, CASH, employee/device,
   paying cash session/drawer and actual presentation.
3. The operator physically pays 6,000 once and reports SUCCESS through the actual
   original path. Establish R2: that successful observation is durably captured,
   actual financial application deliberately still pending. Cancel a UI wait or
   lose its response; neither creates a rollback or another payout instruction.
4. **Cold reopen 1:** release all owners and reopen offline. Retain/redeliver only
   that original captured observation and use an actual currently authorized
   original-recovery projection. Do not apply or pay in this recovery-only step.
5. Under actual current authority and the supported original application path,
   apply the already-observed original payout once, without another physical
   instruction. Establish the durable R3 result; lose the final response variant.
6. **Cold reopen 2:** release all owners again, reopen the same storage offline,
   authenticate/authorize the projection currently and recover the exact original
   R3 request/outcome/result. Repeat the same lookup/retry twice.

**Expected after reopen 1:** One original instruction and successful observation,
observed cash paid 6,000, application count zero, expected drawer ledger 100,000,
recognized unpaid refund obligation 6,000. The unapplied observed outgoing payout
is explicit; it is not “not performed,” an instruction to pay again, a paid
application or a zero liability. Exact original source/request/employee/device/
presentation and successful outcome persist. No additional entitlement, stock,
sale/return/receipt/tax/cash-ledger effect is caused by retention or lookup.

**Expected after application and reopen 2:** Exactly one original payout
application/cash effect of -6,000; today's expected drawer 94,000, actual applied
refund 6,000, this obligation remaining zero. Its original authorized amount stays
6,000. Original sold quantity 2/gross 12,000 and accepted return quantity 1/amount
6,000 remain; further sale entitlement remains quantity 1/amount 6,000. Earlier
closing cash 112,000 stays unchanged. The captured successful payout and original
result/linked document/source IDs are identical to the retained original; no
second payout, liability settlement, allocation, return, receipt or stock effect.
Required read/security audits may occur and are not another business effect.

## CRF-002 — retained refund is not current private-release authority

**Sources:** P/M/D; A OWN-02, CFG-05/06; Q Q-SEC-03/04/06/09, Q-NAV-06/07.
**Fixture:** separately reset R2 and R3 of F-REFUND-ORIGINAL. **Variants:** N2/N5/N7;
revoked original session, removed projection permission, missed notification/stale
client state and a different employee with no scoped recovery permission.

1. After the genuinely authorized captured payout, withdraw current interactive
   session/projection authority. Close/reopen twice without changing the original
   payout or applying R2 during these recovery-only variants.
2. Request private original result under the stale session or unauthorized next
   user. Also test withdrawal after a currently permitted read starts but before
   its private response is published.
3. Use a genuine separately permitted recovery inspector to observe retained facts;
   do not infer a grant from the original DATA or the inspector's job title.

**Expected:** No private/partial result or protected frame under withdrawn/absent
current authority, even with a retained original, old Client grant or live RPC
connection. Retention/redelivery of the existing physical fact survives the old
interactive session's loss without reviving it. R2 remains exact R2; R3 remains
exact R3. The new employee receives no old instruction/credentials/private
presentation and does not become the payer. No new payout or business effect.
Withdrawal cannot erase an already legitimate disclosure or undo physical cash.

## CRF-003 — changed refund content cannot be the original retry

**Sources:** P/D; A REL-04, RET-03, OWN-02; Q §5 duplicate/wrong scope,
Q-SEC-09. **Fixture:** F-REFUND-ORIGINAL at R3, two cold reopens.
**Variants:** one-field changes in refund fixtures; N2/N4/N5.

1. Recover the exact original with fresh currently permitted authority; it returns
   the same successful 6,000 payout/result without a new instruction or effect.
2. Independently reuse its operation identity while changing original amount,
   currency, tender, obligation/return/source, original actor/device/presentation,
   paying drawer/session or captured payout descriptor. Use the actual protected
   path; these requests do not create a separately authorized new payout.

**Expected:** Changed original content is rejected/conflicting or access denied,
never a second payout or accepting original. Exact R3 facts remain unchanged;
denied scope releases no private result. Reconnect/token refresh or a genuinely
permitted recovery projection does not by itself change business content or rewrite
the original payer/device/presentation/cash custody. No production machine code is
guessed. Native proof/history unavailability stays explicit, not manufactured
known absence, new payment authority or a zero obligation.

## Separate supporting inert-refund DATA cases

The existing independent DATA comparison contract applies to immutable original
refund descriptors just as it does to collection: equality is DATA agreement,
not current authority or native proof. Preserve its eight bound descriptor groups
and every nested original field in the supplied refund fixture. This adds no
tender certificate, production API or native provider. Supporting comparison
results cannot pass CRF-001/002/003, CASH-07, RET/REL scope or monetary acceptance.

### CRF-DATA-001 — complete identical refund DATA match

Compare D-REFUND-A with itself and a separately constructed complete identical
copy. **Expected:** MATCH for both, preserving actor, operation, command, source,
captured Start, certificate, requirement and outcome descriptors. MATCH creates
no authority, original native consumption, physical instruction or execution.

### CRF-DATA-002 — any changed bound descriptor does not match

For each of the eight independent top-level one-field changes, compare the changed
complete candidate against unchanged D-REFUND-A. **Expected:** DOES_NOT_MATCH for
every variant; reference unchanged; zero authority/instruction/execution.

### CRF-DATA-003 — every nested refund source/instruction/outcome field is bound

Independently change each nested field listed in the inert fixture, retaining all
others and the original operation ID. Then compare a fresh identical copy again.
**Expected:** DOES_NOT_MATCH for each change; the unchanged copy still MATCHES.
Changing original source cut/sale/receipt/return/obligation/allocation, payer/device/
presentation, amount/tender/document/version, cash drawer/session or payout outcome
cannot be ignored. The original SUCCESS/paid 6,000/net effect -6,000 DATA remain
unchanged. No comparison authorizes or applies a refund.

### CRF-DATA-004 — matching, mismatch and disposal have no authority/effect

Repeat the identical and changed DATA comparisons; where the existing comparison
context supports close/dispose, dispose it. **Expected:** Supported comparisons
retain their MATCH/DOES_NOT_MATCH results; matching, mismatch, repetition and
disposal create no session/approval/admission, dispatch permit, native consumption,
new payout instruction or business execution. Disposal is not native settlement/
current-closure proof; post-disposal comparison behavior is not specified. These
fixtures are explicitly inert, not genuine accepted payout evidence.

## Exact gaps and execution split

Genuine native setup/current sessions, protected original receipt/entitlement/
obligation reads, already-authorized acceptance, cash-session custody, actual
original payout capture/retention, R2 boundary, application/recovery and owner
close/reopen bindings are prerequisites. None is supplied by the inert DATA.
Missing bindings are BLOCKED/UNRUN. Numerical native history/resource limits and
machine codes are not defined here. Legally/configured accepted-return rights and
pre-existing stock disposition must be established upstream; they are not guessed
or claimed qualified by this one payout scenario.

Required non-device production integration remains required. Installed Android,
iPhone/iPad, simulator/emulator, Windows/macOS packaged and owner/peripheral
variants have separate UNRUN/deferred campaigns; declare supported platform/minimum
OS and exact revision/links/data/observed evidence per case before running. Existing
foundation candidates are not support claims. No central or real bank operation.
Refund alternatives, supplier/food flows, unknown resolution and broader legal
rights/restore/platform campaigns remain outside this bounded additive version.

Freeze this v1 and its two new fixtures before execution. Retain every prior COS,
COS-DATA and refund version; corrections require independently derived separate
versions/rationales rather than changed expected outcomes to fit software.
