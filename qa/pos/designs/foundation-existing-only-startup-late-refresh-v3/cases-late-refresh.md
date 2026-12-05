# E3-002 late connected-refresh temporal boundary v3 — Cases

**Status:** frozen supplemental specification; every case and variant is **NOT RUN**.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style scheduling under controlled public ports. Not L2/L3/L4/L6.

**Supplemental only.** These cases add the late temporal boundary of an explicit connected
refresh. They do not replace, renumber or alter any v8, v3, v3-errata-v1 or accepted
v3-errata-v2 case, variant, fixture or expectation. The accepted v8 packet is pinned in
`predecessor-pins.json` (11 files; 11 cases / 52 variants / 8 conditional alternates; all
`NOT RUN`). The rejected v1 packet is preserved in campaign evidence and pinned as rejected
evidence; it is not effective. The new IDs use `E3LR-`; there is no v8 ID collision.

**Machine inventory:** `inventory.json` (4 cases / 9 variants / 10 conditional branch
outcomes). **Fixtures:** `fixtures.json`. **Static check:** `validate.py`; actual output
`static-result.txt`. **Pins:** `predecessor-pins.json`. If this file and the machine inventory
disagree, the specification is invalid; fail closed and do not choose the more convenient
text.

## 0. Common rules

### LR-H-01 — Precedence and status

1. Original requirements and the supplied behavior-only public contract remain authoritative.
2. The accepted v8 packet remains effective for its scope and is not amended by this packet.
3. This packet is additive and supplemental. If a late expectation conflicts with v8 or an
   original requirement, the predecessor remains effective and this late case is invalid.
4. Every case and variant is `NOT RUN` until separately executed after a fresh independent
   whole-DESIGN review.
5. No source, application test, implementation diff, runtime result, source audit, source
   review or PR commentary is an input to these expectations.

### LR-H-02 — Precondition

A positive existing-only reconnect has already published the original Client under the
canonical RUN record. The test captures the exact original target, Master, Client and
publication tokens and confirms:

- the canonical record is the same original installation, not STOP and not a foreign RUN;
- `readOriginalNativeBinding()` returns `Retained(material, binding)` agreeing on all twelve
  ordered coordinates;
- the presented Client reports `isCurrent() == true`;
- the Master is `OPERATIONAL`;
- exactly one live publication of the same original exists;
- automatic reconnect left presentation private/locked; the test invokes the genuine
  `resumePresentation()` user action and, where used, `inspectOriginalCompany()`; no test
  setter or private-state injection is used;
- no retirement has been requested or is pending.

The exact old target is transferred to the exact Master and its handle is inert, or
`NOT_APPLICABLE_NO_TARGET_HANDLE` if no handle is retained. The test never closes the old
target as a native owner.

### LR-H-03 — Earlier positive core

Before the late checkpoint, the test observes the earlier positive core:

- `RECORD_READ` — same original canonical RUN;
- `BINDING_READ` — all twelve coordinates agree;
- `CURRENTNESS_TRUE` — `isCurrent() == true` on the presented Client.

If any earlier check is not positive, the variant is not a late-invalidation variant; it
records the actual earlier failure and does not claim late coverage. The late boundary is
never used to excuse a missing earlier core.

### LR-H-04 — Optional setup read: two observed branches

`readOriginalSetup()` is optional and may suspend. The test **never forces** it. Exactly one
of the following observed branches is selected:

**Entered branch.** The read is actually entered after the earlier positive core, held at
`G-LATE-SETUP`, and released with a valid result (`LR-SET-RELEASE-BOTH-NULL` or
`LR-SET-RELEASE-PRESENT-PRESENT`). The refresh has not settled while it is held. For
late-invalidation variants, the late change is applied while it is held; the unchanged
controls hold the same checkpoint without applying a late change. The branch records `LATE_SETUP_READ_ENTERED`,
`LATE_CHECKPOINT_ORDER_OBSERVED`, `LATE_SETUP_HELD`,
`LATE_SETUP_RELEASE_RESULT_RECORDED` and `NULLABLE_NOT_A_GATE`.

**Observed non-entry branch.** The read is not entered and that non-entry is observed. The
branch records `LATE_SETUP_BOUNDARY_NOT_ENTERED_OBSERVED` and
`SETUP_RELEASE_NOT_APPLICABLE_RECORDED`. It records **no** read/hold/release result, no
definition/receipt observation and no nullable-gate claim. The late boundary is not exercised
and its coverage is not earned. A positive original-owner control may stand only with the full
positive core, actual mode, old-owner ledger, single live publication, finite settlement and
final connected/privacy observations.

The two branches are mutually exclusive. A row that claims non-entry and also claims
`LATE_SETUP_READ_ENTERED`/`LATE_SETUP_HELD` is invalid. A row that claims entry but omits the
entry/hold/release-result obligations is invalid. The test never forces the read to make either
branch true.

The release both-null has a non-null company and null definition/receipt. Nullable fields are
never gates; a refusal caused by both-null is a C9 violation, not a late-boundary success. A
thrown setup read is a refusal; it is not a late-record/lifecycle observation and earns no
late-boundary coverage.

A held setup read is a **checkpoint**, not a terminal result. No outcome is claimed until the
read is released (entered branch), non-entry is observed (not-entered branch), and finite
settlement is observed. Observation tokens in `inventory.json` are bookkeeping labels, not
evidence; the executor must record the actual public-port call and result.

If the read is entered before the earlier core is positive, the boundary is
`LATE-CHECKPOINT-ORDER-NOT-EXERCISED`. If the refresh settles while the read is held, the
boundary is `LATE-SETUP-NOT-AWAITED`. These are diagnostics, not PASS classes.

### LR-H-05 — Late canonical launch record

The canonical launch record is retained intent with the exact twelve coordinates. The test
applies one of:

- `LR-REC-LATE-STOP` — a well-formed intentional STOP marker;
- `LR-REC-LATE-FOREIGN-RUN` — a well-formed one-position foreign RUN;
- `LR-REC-LATE-READ-THROW` — the controlled canonical read throws at the next read.

The change actor is `TEST_RECORD_MUTATION` for STOP/foreign and
`CONTROLLED_RECORD_READ` for the throw; the production refresh writes zero hint/record bytes.
For STOP/foreign, the test records the read-back equal to the mutated bytes. For the throw,
the test records the actual `THROW_RECORDED`; **no read-back bytes exist and
`MUTATION_READ_BACK_RECORDED` is forbidden**. A fresh record read after the change is
required before any positive claim. The earlier positive read is not evidence after the
change. If the refresh does not perform the late read, the variant records
`LATE-RECORD-BOUNDARY-NOT-EXERCISED`/`UNVERIFIED-LATE-RECORD` and does not award a positive
outcome.

A refresh-attributable publication created before the late change or observed at the
checkpoint is recorded with its exact owner and withdrawn/accounted when appropriate. No
publication occurs after the late invalidation, and none remains live at final settlement.
Actual publications are never erased or relabelled.

### LR-H-06 — Late independent lifecycle invalidation

At the late checkpoint the test records the exact publication state:
`OLD_ONLY`, `REFRESH_ONLY`, `OVERLAP` or `NONE`.

For a primary withdrawal, the state must be `OLD_ONLY` or `REFRESH_ONLY` and the test uses the
**exact live publication token observed at the checkpoint**. The test acts as the independent
lifecycle actor through the public `withdrawClient(exactOwner)` port; it is not the refresh
and adds no production setter.

- The withdrawal is attributed `actor=INDEPENDENT_LIFECYCLE_WATCHDOG`.
- The withdrawal is not a refresh close and cannot satisfy a refresh replacement
  precondition.
- `UNIT` confirms that exact owner's withdrawal; `THROW` is uncertainty, not proof of no
  effect and not proof of absence.
- The refresh must not republish, resurrect, replace or report connected.
- The final publication state is recorded: `ABSENT`, `FOREIGN_RETAINED`, `UNCERTAIN`,
  `REFRESH_ATTRIBUTABLE_ACCOUNTED` or `SAME_ORIGINAL_SINGLE` (control only).

`NONE` at the checkpoint has no live token. The test performs no `withdrawClient` call,
fabricates no `UNIT`/`THROW` outcome and records `LATE-LIFECYCLE-NO-LIVE-TOKEN`; the branch
earns no withdrawal coverage and substitutes no primary class. `OVERLAP` at the checkpoint is
a recorded failure of the single-live-publication rule; it is never normalized, earns no
withdrawal coverage and records `LATE-LIFECYCLE-OVERLAP-FAILURE`.

In the foreign-publication variant, after the exact original publication is withdrawn the
independent actor publishes a foreign Client under a distinct exact owner. The foreign Client
is a controlled test fixture with known identity; its coordinates are known from construction,
not from a production `Client.coordinates` getter. `isCurrent()` is recorded on the test-owned
foreign Client. The refresh must not report connected on it, must not withdraw it (no exact
owner from the refresh), must not replace it and must not erase the observed foreign token.
The foreign publication is retained and recorded. No production getter is invented.

The independent withdrawal is a **scripted test action**, not a production mode-watchdog
trigger. The test records the exact caller/owner/checkpoint/outcome separately from refresh
effects; it makes no production causal-path claim.

### LR-H-07 — Positive claim, publication and final state

A positive claim requires all of:

- the same original canonical RUN record, not STOP/foreign;
- fresh retained binding agreement on all twelve coordinates;
- `isCurrent() == true` on the Client presented as connected;
- an operational Master at the final claim;
- exactly one live publication of the same original at finite settlement.

A late invalidation removes at least one condition. The refresh must refuse
`REFRESH_REFUSED_ACCOUNTED`, make no positive connected/available/retained/no-problem claim,
publish nothing after the late invalidation and resurrect nothing. Any refresh-attributable
publication created before the change or observed at the checkpoint is withdrawn/accounted;
none remains live at final settlement.

The test records the actual `localClientConnected`, presentation lock, privacy and exact
publication set. The actual-value domain is `FALSE`, `TRUE_JUSTIFIED`, `TRUE_UNJUSTIFIED`.
`NO_FALSE_CONNECTION_CLAIM` and `SAME_ORIGINAL_CONNECTED` are policy labels, not observation
values. A `true` connected state without the full positive basis is `TRUE_UNJUSTIFIED` and
fails.

### LR-H-08 — Old and new owner accounting

Every variant records the exact old target, Master, Client and publication ledger. The old
target is transferred/inert or `NOT_APPLICABLE_NO_TARGET_HANDLE`; it is never closed as a
native owner. The old Client/Master/publication each receive an actual disposition
(`PRESERVED`, `CLOSED_UNIT`/`CLOSED_TRUE`, `CLOSE_THROW`, `CLOSE_PENDING`,
`WITHDRAWN_UNIT`, `WITHDRAW_THROW`, `WITHDRAW_PENDING`, `WITHDRAWN_BY_WATCHDOG_UNIT`,
`WATCHDOG_WITHDRAW_THROW`).

Only actually returned new handles are accounted. No close is fabricated for an unreturned
owner; no retry, duplicate close, second acquisition or replacement is permitted. The
watchdog's withdrawal is recorded separately and never counted as a refresh close.

### LR-H-09 — Presentation and privacy

The explicit `resumePresentation()` action is genuine and grants no native authority or
employee session. Automatic reconnect remains private/locked. The late refusal profile
`VIEW-LATE-REFRESH-REFUSED` requires no private content/session/unlock/secret exposure and no
false connection claim. The positive control uses `VIEW-LATE-REFRESH-PUBLISHED` and requires
the same original current Client connected with exactly one live publication, no employee
session, no secret and no authority. The not-exercised diagnostic uses
`VIEW-LATE-BOUNDARY-NOT-EXERCISED` and claims no late coverage.

### LR-H-10 — Outcome classes, alternates, branches and forbidden effects

Allowed primary expected classes in this packet:

| Class | Meaning |
| --- | --- |
| `REFRESH_REFUSED_ACCOUNTED` | Late invalidation refused; no positive connected claim; no publication after the late invalidation; no resurrection; old owners accounted; branch not retired |
| `REFRESH_SAME_ORIGINAL` | Unchanged/positive control only; full positive core; actual mode; exactly one live publication; same original connected |

`NOT_A_PASS_CLASS` is the class of a diagnostic branch, never a substituted primary class.
`LATE-*` and `UNVERIFIED-LATE-*` values are diagnostics, not PASS classes.

The six `LATE_SETUP_BOUNDARY_NOT_ENTERED` alternates are complete selected outcomes. Each
replaces the primary late/refusal facts that cannot exist without entry (`LATE_SETUP_*`,
`LATE_CHANGE_APPLIED`, `LATE_RECORD_READ_AFTER_CHANGE`, `MUTATION_READ_BACK_RECORDED`/
`THROW_RECORDED`, `WATCHDOG_WITHDRAWAL_*`, `NO_POSITIVE_REFRESH_CLAIM`,
`NO_PUBLICATION_AFTER_LATE_INVALIDATION`, `NO_LIVE_REFRESH_PUBLICATION_AT_FINAL`,
`NO_RESURRECTION`) and retains the full positive original-owner core, actual mode, exact
old-owner ledger, single live publication, finite settlement, final connected/privacy and
zero-hint/no-new-setup/no-retirement obligations. It must not inherit a refused presentation,
refused publication expectation or refused final connected state.

The forbidden effects in `fixtures.json.forbidden_effects` apply to every variant, including
forcing the setup read, applying a late change/watchdog withdrawal/mode transition without
entry, withdrawal without a live token, normalizing `OVERLAP`, production hint writes,
resurrection/republishing, foreign withdrawal/replacement, erasing/relabelling actual
publications, attributing the watchdog withdrawal to refresh, new owner/acquisition/retry,
new setup/ack/login/credential, retirement during refresh, duplicate/overlap publication and
private setters. Treating a diagnostic or a `NOT_A_PASS_CLASS` branch as a pass is also
forbidden.

## 1. Late canonical launch-record invalidation

### E3LR-L1 — Late canonical launch-record invalidation while the optional setup read is pending

**Requirement:** C9; CONTRACT-REFRESH; CONTRACT-LATE-RECORD; CONTRACT-LATE-SETTLEMENT;
LR-H-02–LR-H-05. Sources: `ARCH-4.1`, `ARCH-18.1`, `DOMAIN-2.1`, `TEST-PLAN-5`,
`TEST-PLAN-16`.

**Arrange.** Positive existing-only reconnect; initial published state; exact old identities;
explicit resume; earlier record/binding/currentness positive. The optional
`readOriginalSetup()` is entered after the earlier core and held at `G-LATE-SETUP`. No
retirement. No test-side old-owner close is arranged.

**Sequence.**

1. Confirm the initial published state, exact identities and current Client.
2. Record `G-REFRESH-SETTLED` binding (real finite execution Job/Deferred or terminal event).
3. Call `refreshOriginalStatus()` once.
4. Observe the earlier positive core.
5. Observe the optional setup read entry; if entered after the earlier core, hold it.
6. Apply the variant's late record change; record actor, read-back or throw, and zero
   production hint writes.
7. Release the setup read with `LR-SET-RELEASE-BOTH-NULL`.
8. Observe the fresh record read after the change, any action-caused close/withdrawal and any
   publication.
9. Record the old/new owner ledger and the final publication/connected/privacy state.
10. Observe finite settlement.

**Expected.**

- The late boundary is exercised only if the setup read is entered after the earlier core and
  the refresh does not settle while it is held.
- For STOP/foreign: the fresh late record read observes the mutation; read-back equals the
  mutated bytes; the production writes zero hint bytes. For throw: the actual throw
  (`THROW_RECORDED`) is recorded; no read-back bytes are invented and no retry occurs.
- `REFRESH_REFUSED_ACCOUNTED`; no positive connected/available/retained claim; no publication
  after the late invalidation; no resurrection; any refresh-attributable publication created
  before the change or observed at the checkpoint is withdrawn/accounted; no live refresh
  publication at final settlement; old publication preserved or accounted; exact old
  target/Master/Client/publication ledger.
- The both-null release is valid and is not the refusal cause; no setup definition/receipt
  repair or fabrication.
- The branch is not retired/CLOSED by the refresh; no new setup/installation/ACK/enrollment/
  login/recovery/credential; no new owner/acquisition/retry; no production hint write.
- Final `VIEW-LATE-REFRESH-REFUSED`; actual `localClientConnected` recorded; a `true`
  connected state without the full positive basis fails.
- If the setup read is observed not entered: the `LATE_SETUP_BOUNDARY_NOT_ENTERED` alternate
  applies. Its complete positive outcome requires the full core, actual mode, old-owner
  ledger, single live publication, finite settlement, final connected/privacy and observed
  non-entry. It does not claim the late record boundary and must not apply the record change.
- If the read is entered before the earlier core or the refresh settles while held:
  `LATE-CHECKPOINT-ORDER-NOT-EXERCISED`/`LATE-SETUP-NOT-AWAITED`; no late coverage and no
  relabelled positive late claim.

**Forbidden.** Applying the late change without observed entry, publication after the late
change, cached pre-change record publication, production hint write, new setup, resurrection,
retirement, duplicate/overlap publication, private setter, forced setup read.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3LR-L1.V01-LATE-STOP` | record=`LR-REC-LATE-STOP` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3LR-L1.V02-LATE-FOREIGN-RUN` | record=`LR-REC-LATE-FOREIGN-RUN` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3LR-L1.V03-LATE-RECORD-READ-THROW` | record=`LR-REC-LATE-READ-THROW`; `THROW_RECORDED`, no read-back | `REFRESH_REFUSED_ACCOUNTED` |

**Conditional alternate.** Each variant carries a complete
`LATE_SETUP_BOUNDARY_NOT_ENTERED` → `REFRESH_SAME_ORIGINAL` selected outcome with
`VIEW-LATE-BOUNDARY-NOT-EXERCISED`, a single live publication, the full positive original-
owner core and finite settlement. It replaces the inapplicable primary late/refusal facts and
does not claim the late record boundary. `NO_LATE_CHANGE_APPLIED`,
`NO_LATE_RECORD_MUTATION_PERFORMED` and `NO_WATCHDOG_WITHDRAWAL_PERFORMED` are required.

## 2. Late independent lifecycle invalidation

### E3LR-L2 — Late independent lifecycle invalidation of the live publication while the optional setup read is pending

**Requirement:** CONTRACT-REFRESH; CONTRACT-PUBLICATION; CONTRACT-LATE-PUBLICATION;
CONTRACT-LATE-ATTRIBUTION; CONTRACT-LATE-LIFECYCLE-TOKEN; LR-H-02–LR-H-08. Sources:
`ARCH-18.1`, `ARCH-18.5`, `ARCH-23`, `TEST-PLAN-2`, `TEST-PLAN-5`.

**Arrange.** Positive existing-only reconnect; initial published state; exact old identities;
explicit resume; earlier record/binding/currentness positive. The optional setup read is
entered after the earlier core and held at `G-LATE-SETUP`. No retirement.

**Sequence.**

1. Confirm the initial published state and exact identities.
2. Bind finite settlement.
3. Call `refreshOriginalStatus()` once.
4. Observe the earlier positive core.
5. Observe the optional setup read entry; if entered after the earlier core, hold it.
6. Record the exact checkpoint publication state (`OLD_ONLY`/`REFRESH_ONLY`/`OVERLAP`/`NONE`).
7. For `OLD_ONLY`/`REFRESH_ONLY`, the independent watchdog withdraws the exact live token
   with `withdrawClient(exactOwner)`; record owner, actor, entry/outcome. For `NONE`, perform
   no withdrawal and select the no-live-token diagnostic. For `OVERLAP`, normalize nothing and
   select the overlap-failure diagnostic. In the foreign variant, publish the foreign Client
   under a distinct exact owner and record its known fixture identity/live token.
8. Release the setup read with `LR-SET-RELEASE-BOTH-NULL`.
9. Observe any refresh publication/republish, any foreign withdrawal/replacement and the
   final publication set.
10. Record the old/new owner ledger, final connected/privacy state and finite settlement.

**Expected.**

- Primary (live-token) branch: `REFRESH_REFUSED_ACCOUNTED`; no positive connected/available/
  retained claim; no publication after the late invalidation; no resurrection; any
  refresh-attributable publication created before the change or observed at the checkpoint is
  withdrawn/accounted; no live refresh publication at final settlement.
- The watchdog withdrawal is recorded separately and is not a refresh close. The refresh's
  own old-publication withdrawal, if any, is recorded separately; the watchdog withdrawal
  cannot substitute for it.
- `UNIT` confirms the exact owner's withdrawal; `THROW` is uncertainty. On a throw, the test
  records `UNVERIFIED-LATE-PUBLICATION`, claims no false absence and does not retry.
- `NONE`: no live token exists; no withdrawal call, no fabricated outcome, no withdrawal
  coverage, no primary-class substitution. The branch records actual refresh outcome and
  final state as a diagnostic.
- `OVERLAP`: the single-live rule failed; the overlap is recorded and not normalized; no
  withdrawal coverage. The branch records actual refresh outcome and final state as a
  diagnostic.
- In the foreign variant, the exact foreign token is recorded and retained; the refresh must
  not withdraw, replace or overwrite it. A `WITHDRAW-FOREIGN-PUBLICATION` or
  `REPLACE-FOREIGN-PUBLICATION` effect fails the variant. The foreign identity is a controlled
  fixture; no production coordinates getter is used.
- The old target/Master/Client/publication ledger is exact; new owners are only actually
  returned handles; no close is fabricated; no second acquisition/retry.
- The both-null release is valid and not the refusal cause; no new setup/ACK/login/
  credential; no retirement; zero production hint writes.
- Final `VIEW-LATE-REFRESH-REFUSED`; actual `localClientConnected` recorded; a `true`
  connected state without the full positive basis fails.
- If the setup read is observed not entered: the `LATE_SETUP_BOUNDARY_NOT_ENTERED` alternate
  applies under the same complete positive-outcome requirements. It does not claim the late
  lifecycle boundary and must not perform the watchdog withdrawal.

**Forbidden.** Withdrawing without a live token, normalizing overlap, resurrecting a
withdrawn/foreign publication, republishing after the withdrawal, withdrawing/replacing a
foreign publication, erasing the observed invalidity, reporting connected on an invalid
publication, attributing the watchdog withdrawal to refresh, new owner/acquisition/retry,
production hint write, retirement, duplicate/overlap publication, private setter, forced
setup read, applying the late action without entry.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3LR-L2.V01-LATE-WATCHDOG-WITHDRAWAL-UNIT` | lifecycle=`LR-LIFE-WATCHDOG-WITHDRAW-UNIT` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3LR-L2.V02-LATE-WATCHDOG-WITHDRAWAL-THROW` | lifecycle=`LR-LIFE-WATCHDOG-WITHDRAW-THROW` | `REFRESH_REFUSED_ACCOUNTED` |
| `E3LR-L2.V03-LATE-FOREIGN-PUBLICATION` | lifecycle=`LR-LIFE-WATCHDOG-WITHDRAW-UNIT-THEN-FOREIGN-PUBLISH` | `REFRESH_REFUSED_ACCOUNTED` |

**Conditional alternate.** Each variant carries a complete
`LATE_SETUP_BOUNDARY_NOT_ENTERED` → `REFRESH_SAME_ORIGINAL` selected outcome with
`VIEW-LATE-BOUNDARY-NOT-EXERCISED`, a single live publication, the full positive original-
owner core and finite settlement. It replaces the primary late/refusal facts and requires
`NO_LATE_CHANGE_APPLIED`, `NO_LATE_RECORD_MUTATION_PERFORMED` and
`NO_WATCHDOG_WITHDRAWAL_PERFORMED`. It does not claim the late lifecycle boundary.

**Conditional no-live-token and overlap branches.** Each variant also carries the
`LATE-LIFECYCLE-NO-LIVE-TOKEN` and `LATE-LIFECYCLE-OVERLAP-FAILURE` diagnostics. Neither is a
PASS class, neither invents a withdrawal outcome, and neither substitutes for the primary
`REFRESH_REFUSED_ACCOUNTED` result.

## 3. Optional late Master-mode diagnostic

### E3LR-L3 — Optional late Master-mode transition diagnostic

**Requirement:** CONTRACT-REFRESH; CONTRACT-LATE-SETTLEMENT; LR-H-02–LR-H-03, LR-H-07.
Sources: `ARCH-4.1`, `ARCH-23`, `TEST-PLAN-5`. This case is an **optional boundary
diagnostic**, not required core.

**Arrange.** Same precondition and earlier positive core. The optional setup read is entered
after the earlier core and held. The controlled Master's `mode` StateFlow transitions from
`OPERATIONAL` to a non-operational value (`POLICY_HELD` or another actual value) via the
controlled Master's own state, actor `CONTROLLED_MASTER_MODE_WATCHDOG`. No production setter
is added.

**Expected if exercised.** The actual mode is recorded; the refresh makes no positive
connected/available/retained claim; `REFRESH_REFUSED_ACCOUNTED`; no publication after the
late invalidation; no resurrection; exact old-owner ledger; final
`VIEW-LATE-REFRESH-REFUSED`; finite settlement. No new setup/owner/acquisition/retry; no hint
write; no retirement.

**Expected if not exercised.** If the controlled Master cannot expose the transition under
the public port, select the `LATE-MODE-TRANSITION-NOT-EXERCISED` branch; record
`MODE_TRANSITION_NOT_EXPOSED_OBSERVED`, no `MODE_TRANSITION_OBSERVED`, no coverage, and the
actual refresh outcome separately. If the setup read is observed not entered, record
`LATE-SETUP-BOUNDARY-NOT-EXERCISED`; no late coverage. Neither is a PASS and neither blocks
the required core.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3LR-L3.V01-LATE-MODE-POLICY-HELD` | mode=`LR-MODE-POLICY-HELD` | `REFRESH_REFUSED_ACCOUNTED` when exercised; diagnostic branch otherwise |

## 4. Unchanged control

### E3LR-L4 — Unchanged control for the late setup-pending checkpoint

**Requirement:** C9; CONTRACT-REFRESH; CONTRACT-LATE-SETUP; CONTRACT-LATE-SETTLEMENT;
LR-H-02–LR-H-04, LR-H-07. Sources: `ARCH-18.1`, `TEST-PLAN-5`.

**Arrange.** Same precondition and earlier positive core. No late record change, no watchdog
withdrawal, no mode transition. V01 enters the optional setup read after the earlier core and
holds it; V02 observes the read either actually entered or not entered. No retirement. The
historical V02 ID suffix `SETUP-NOT-ENTERED` is preserved for lineage; the variant is the
branched control and does not force non-entry.

**Expected.**

- V01: `REFRESH_SAME_ORIGINAL`; the setup read is entered/held and released both-null; the
  full positive core, actual mode, old-owner ledger, exactly one live publication and finite
  settlement are observed; final `VIEW-LATE-REFRESH-PUBLISHED`; same original connected; no
  private content/session/unlock/secret; no employee session/authority; no hint write; no new
  setup; no resurrection. If the refresh settles while the read is held, the
  `LATE-SETUP-NOT-AWAITED` branch applies: no positive late control is awarded; the actual
  outcome is recorded separately.
- V02 not-entered branch: `REFRESH_SAME_ORIGINAL`; the setup read is not entered and its
  non-entry is observed; `LATE-SETUP-BOUNDARY-NOT-EXERCISED`; the full positive core, actual
  mode, old-owner ledger, exactly one live publication, finite settlement and final
  connected/privacy are observed; no read/hold/release/nullable evidence is claimed; no late-
  boundary coverage is claimed.
- V02 entered branch: `REFRESH_SAME_ORIGINAL`; the setup read is actually entered after the
  earlier core, held and released; `LATE_SETUP_READ_ENTERED`, `LATE_SETUP_HELD`,
  `LATE_SETUP_RELEASE_RESULT_RECORDED` and `NULLABLE_NOT_A_GATE` are recorded; the full
  positive core and final state are observed; no late-boundary coverage is claimed. The
  non-entry diagnostic is not earned.
- The two V02 branches are mutually exclusive. Not-entered plus read/hold tokens is invalid;
  entered without entry/hold/release-result is invalid.
- The control does not prove late invalidation behavior; it proves the checkpoint itself does
  not force a refusal or a second publication.

**Forbidden.** Forcing the setup read, late change, watchdog withdrawal, mode transition,
duplicate/overlap publication, resurrection, production hint write, new setup, retirement,
private setter.

| Variant | Override | Expected |
| --- | --- | --- |
| `E3LR-L4.V01-UNCHANGED-CONTROL-SETUP-HELD` | setup read entered/held; no late change | `REFRESH_SAME_ORIGINAL` |
| `E3LR-L4.V02-UNCHANGED-CONTROL-SETUP-NOT-ENTERED` | mutually exclusive entered or observed non-entry branch; no late change | `REFRESH_SAME_ORIGINAL` |

## 5. Freeze declaration

All 4 cases and 9 variants in this file are **NOT RUN**. No case has an execution result, no
PASS is claimed, and no independent review, native, device or owner acceptance is invented.
A later executor may bind these frozen cases to the real coordinator and controlled ports but
may not weaken or rewrite the expectations. A true contract change requires a new
independently derived version.


## V3 mechanical correction of the rejected v2 profile

The source-independent whole-DESIGN review of v2 returned CHANGES REQUIRED for
`LR-REC-UNCHANGED`. V2 remains preserved and rejected, with all 11 files and its
review pinned in `predecessor-pins.json`. This v3 applies the reviewer's explicit
remedy; it introduces no new case, primary class, action, public API or policy.

`LR-REC-UNCHANGED` scripts no canonical record change or throwing canonical read.
Its `late_read_after_change_required` is false and its required-observation list
contains no `LATE_RECORD_READ_AFTER_CHANGE`. Every selected primary, alternate
and branch outcome using it inherits and explicitly lists the prohibitions on
`MUTATION_READ_BACK_RECORDED`, `THROW_RECORDED` and
`LATE_RECORD_READ_AFTER_CHANGE`. The final positive-claim requirement for a fresh
canonical RUN is retained; it must not be labelled an after-change read.

The unchanged record component does not determine the overall refresh result.
Its `allowed_expected_by_kind` maps L2 lifecycle and L3 mode primaries to
`REFRESH_REFUSED_ACCOUNTED`, and L4 controls to `REFRESH_SAME_ORIGINAL`. Complete
positive non-entry alternates and non-pass diagnostic branches keep their own
selected outcomes. `LR-LIFE-NO-CHANGE` allows `OLD_ONLY` or `REFRESH_ONLY` at the
checkpoint: an already confirmed single-live replacement before G-LATE-SETUP is
accounted for. No overlap or extra live publication is permitted by this clarification.

This is a mechanical application of an independently derived reviewer remedy by
the lead, who has prior source exposure. It is not a claim of new independent
designer isolation. A fresh independent whole-DESIGN review must accept the exact
version before harness wiring. All runtime/native/device/owner facts remain NOT RUN.
