# E3-002 late connected-refresh temporal boundary v3

**Status:** frozen supplemental DESIGN packet. Every case and variant is **NOT RUN**. This
directory contains no application result, no PASS, no independent review claim and no
native/device/owner acceptance. Static validation is structural design-data checking only.
This packet is a correction of the rejected late-refresh-v1 packet; it is **not
self-accepted** and requires a fresh independent whole-DESIGN review before harness wiring.

**Issue/Epic:** E3-002 / Feature 15 / Epic 3 / Issue #72.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style scheduling under controlled public ports. This is not L2/L3/L4/L6 and makes no
persistence, native, RPC, installed-device or owner-acceptance claim.

## 1. Purpose and correction lineage

This packet preserves the independently derived public-contract/test-design supplement and
applies the bounded v2 reviewer remedy mechanically (see the V3 correction record below)
for the **late temporal boundary of an explicit connected refresh**. It starts from the
accepted v8 design packet and adds only what v8 did not freeze: changes that occur **after
the earlier record/binding/currentness checks are positive and while the optional
`readOriginalSetup()` read is pending**, before finite refresh settlement or any positive
claim.

The rejected v1 packet and its independent whole-DESIGN review are preserved as campaign
evidence. The review returned **CHANGES REQUIRED** with seven blocking findings (B1–B7) and
eleven bounded findings (V1–V11). The inherited v2 correction keeps every v1 case ID, variant ID, primary class
intent and the six conditional alternates, and corrects the contract representation:

- **B1/B5:** `E3LR-L4.V02` now has two mutually exclusive observed branches. The not-entered
  branch has no read/hold/release/nullable evidence and requires
  `SETUP_RELEASE_NOT_APPLICABLE_RECORDED`; the entered branch requires entry/hold/release and
  nullable-not-a-gate obligations. The read is never forced.
- **B2:** the throwing late record read requires `THROW_RECORDED` and actual late-read
  evidence; it forbids `MUTATION_READ_BACK_RECORDED`. No read-back bytes are invented.
- **B3:** a withdrawal requires an observed exact live token. `NONE` selects a
  no-live-token diagnostic with no withdrawal coverage; `OVERLAP` is an explicit
  single-live-publication failure state, never normalized.
- **B4:** each of the six positive non-entry alternates has a complete selected outcome:
  presentation, publication, final connected/privacy, retained positive core and finite
  settlement, the primary late/refusal facts it replaces, and the obligations it retains.
  No inherited refused state masquerades as a positive outcome.
- **B6:** publication rules are temporal. No publication occurs **after** late invalidation;
  any refresh-attributable publication created before the change or observed at the
  checkpoint is recorded and withdrawn/accounted when appropriate; none remains live at
  final settlement. Actual publications are never erased or relabelled.
- **B7:** non-entry branches require `NO_LATE_CHANGE_APPLIED`,
  `NO_WATCHDOG_WITHDRAWAL_PERFORMED` and no mode transition. Applying the late action
  without entry is a failure, not merely an unclaimed label.

The bounded findings are addressed in the machine inventory, fixtures, cases, coverage,
static validator and negative controls (V2–V11), and the validator is strengthened for the
cross-field gaps in V1. The two review-returned residuals `Q-LR-WATCHDOG-TRIGGER` and
`Q-LR-FOREIGN-CLIENT-IDENTITY` are retained.

## 2. Relationship to v8 and v1; preservation

The accepted v8 packet is
`qa/pos/designs/foundation-existing-only-startup-review-addendum-v8` (11 files). Its exact
bytes are pinned in `predecessor-pins.json`:

- 11 files, byte counts and SHA-256 values;
- v8 inventory: **11 cases / 52 variants / 8 conditional alternates**, all `NOT RUN`;
- v8 predecessor manifest: **33** inherited files (v3 5, v3-errata-v1 5, accepted
  v3-errata-v2 7, historical v3-errata-v2 7, v1 addendum 9).

The rejected v1 packet is preserved byte-for-byte in the campaign evidence and pinned by
exact path/bytes/SHA-256 for all **11** files. It remains rejected evidence; this packet does
not edit, renumber, reactivate or reinterpret it. New IDs use the `E3LR-` prefix; there is no
`E3RA-`/`E3V3-`/`E3LR-` collision.

This packet is **additive only**. It does not edit, renumber, reactivate or reinterpret any
v8 case, variant, fixture, expectation, conditional alternate or predecessor. The v8
inventory counts and bytes are inputs, not outputs, of this packet.

## 3. Scope and precondition

The explicit refresh starts from a genuinely resumed, connected, originally authorized
existing-only RUN state:

- the canonical RUN record is the same original installation;
- the retained native binding agrees on all twelve ordered coordinates;
- the presented Client reports `isCurrent() == true`;
- the Master is operational;
- exactly one live publication of the same original exists;
- the exact old target, Master, Client and publication tokens are captured;
- `resumePresentation()` was a genuine explicit user action; automatic reconnect left
  presentation private/locked; no test setter or private-state injection is used;
- no retirement has been requested or pending.

A positive connected/available/retained/no-problem outcome must reflect that same original
live publication, current Client and operational Master **at the final claim/settlement
boundary**. A cached repaint, an earlier positive read, a cleared UI, a note token or a
scripted input alone is not that outcome.

## 4. Optional setup read: observed branches, never forced

`readOriginalSetup()` is **optional** and may suspend. The late checkpoint is the point where
the optional read is either actually entered or observed not entered; the test never forces
it and never fails a correct reuse refresh for not entering it.

The two branches are mutually exclusive:

### 4.1 Entered branch

- the read is actually entered;
- it is entered **after** the earlier record/binding/currentness observations are positive;
- the test holds it at the harness checkpoint `G-LATE-SETUP`;
- for late-invalidation variants, the late change is applied while it is held (the unchanged
  controls hold the same checkpoint without applying a late change);
- the refresh has not settled while it is held;
- the read is released with a scripted valid result (company non-null, definition/receipt
  both null or present/present);
- the entered branch requires `LATE_SETUP_READ_ENTERED`, `LATE_CHECKPOINT_ORDER_OBSERVED`,
  `LATE_SETUP_HELD`, `LATE_SETUP_RELEASE_RESULT_RECORDED` and `NULLABLE_NOT_A_GATE`.

### 4.2 Observed non-entry branch

- the optional read is **not** entered and that non-entry is observed;
- the branch requires `LATE_SETUP_BOUNDARY_NOT_ENTERED_OBSERVED` and
  `SETUP_RELEASE_NOT_APPLICABLE_RECORDED`;
- it has no read/hold/release/definition/receipt/nullable evidence and must not claim any;
- the late record/lifecycle coverage is not earned;
- a positive original-owner control may stand only with the full positive core, actual mode,
  old-owner ledger, single live publication, finite settlement and final connected/privacy
  observations.

A held setup read is a **checkpoint**, not a terminal result. No outcome is claimed until the
read is released (entered branch) or the actual non-entry is observed (not-entered branch),
and finite settlement is observed. Observation tokens in `inventory.json` are bookkeeping
labels, not evidence; the executor must record the actual public-port call and result.

Nullable `definition`/`receipt` are never gates. The entered release uses both-null so a
refusal cannot be explained by a nullable field. A thrown optional read is a refusal; it is
not a late-record/lifecycle observation.

If the read is entered before the earlier core is positive, the boundary is
`LATE-CHECKPOINT-ORDER-NOT-EXERCISED`. If the refresh settles while the read is held, the
boundary is `LATE-SETUP-NOT-AWAITED`. These are diagnostics, not PASS classes.

## 5. Late changes

### 5.1 Canonical launch record

The canonical launch record is retained intent with the exact twelve coordinates. A late
change is applied by the test's controlled record input, attributed
`actor=TEST_RECORD_MUTATION`; the production refresh writes zero hint/record bytes.

The independently justified late record outcomes are:

- `STOP` — an intentional stop marker;
- `FOREIGN_RUN` — a well-formed one-position foreign RUN;
- `READ_THROW` — the controlled canonical read throws at the next read.

A **fresh record read after the change** is required before any positive claim. A cached
earlier read cannot cover the late change. The refresh must refuse
`REFRESH_REFUSED_ACCOUNTED`, publish nothing **after the late invalidation**, and not report
connected.

For STOP/foreign, the test records the read-back equal to the mutated bytes. For the throw,
the actual `THROW_RECORDED` is the evidence; **no read-back bytes exist and
`MUTATION_READ_BACK_RECORDED` is forbidden**. The validator cross-checks the profile flag
against the required evidence.

Any refresh-attributable publication created before the late change or observed at the
checkpoint must be recorded with its exact owner and withdrawn/accounted when appropriate; no
live refresh publication may remain at final settlement. Actual publications are never erased
or relabelled.

`ABSENT` and `UNRESOLVED` canonical-record outcomes are **not independently justified** by
the accepted v8 public record contract. The v8 wording “unreadable record” is treated as
descriptive of a read that throws or cannot be observed, not as a distinct public result. They
are residual questions, not variants; no production result or setter is invented.

### 5.2 Independent lifecycle invalidation

A concurrent mode watchdog is an independent lifecycle actor. The test acts as this
independent actor through the public `withdrawClient(exactOwner)` port on the exact live
publication token observed at the late checkpoint; it is not the refresh and adds no
production setter.

The test records:

- the exact checkpoint publication state: `OLD_ONLY`, `REFRESH_ONLY`, `OVERLAP` or `NONE`;
- for a primary withdrawal, the state must be `OLD_ONLY` or `REFRESH_ONLY` and the exact
  observed live owner token;
- the actual withdrawal entry/outcome (`UNIT` or `THROW`);
- attribution `actor=INDEPENDENT_LIFECYCLE_WATCHDOG`;
- that the withdrawal is **not** a refresh close and cannot satisfy a refresh replacement
  precondition;
- that the refresh does not republish, resurrect, replace or report connected;
- that any refresh-attributable publication created before the change or observed at the
  checkpoint is withdrawn/accounted and no live refresh publication remains at final
  settlement;
- the actual final publication state: `ABSENT`, `FOREIGN_RETAINED`, `UNCERTAIN`,
  `REFRESH_ATTRIBUTABLE_ACCOUNTED` or `SAME_ORIGINAL_SINGLE` (control only).

`NONE` at the checkpoint has **no live token**. The variant selects the
`LATE-LIFECYCLE-NO-LIVE-TOKEN` diagnostic, performs no `withdrawClient` call, fabricates no
`UNIT`/`THROW` outcome, earns no withdrawal coverage and substitutes no primary class.
`OVERLAP` is a recorded failure of the single-live-publication rule; it is never normalized
as a normal withdrawal state, earns no withdrawal coverage, and selects the
`LATE-LIFECYCLE-OVERLAP-FAILURE` diagnostic.

A withdrawal throw is uncertainty, not proof of no effect. The test records
`UNVERIFIED-LATE-PUBLICATION`; it does not claim a false absence and does not retry.

In the foreign-publication variant the independent actor withdraws the original publication
and publishes a foreign Client under a distinct exact owner. The foreign Client is a
**controlled test fixture with known identity**; its coordinates are known from fixture
construction, not from a production `Client.coordinates` getter. `isCurrent()` is recorded on
the test-owned foreign Client. No production getter is invented; the residual
`Q-LR-FOREIGN-CLIENT-IDENTITY` is retained. The refresh must not report connected on the
foreign publication, must not withdraw it (it has no exact owner from the refresh), must not
replace it and must not erase the observed foreign token. The foreign publication is retained
and recorded.

The independent withdrawal is a **scripted test action**, not a production mode-watchdog
trigger. The exact caller/owner/checkpoint/outcome are recorded separately from refresh
effects; no production causal-path claim is made. The residual `Q-LR-WATCHDOG-TRIGGER` is
retained.

### 5.3 Optional late Master mode

`Master.mode` is a `StateFlow`. The optional diagnostic uses the controlled Master's own
state transition to a non-operational value (`POLICY_HELD` or another actual non-operational
value) while the setup read is held. The test records the actual mode; no production setter is
added. If the transition cannot be exposed under the controlled public port, the diagnostic
selects the `LATE-MODE-TRANSITION-NOT-EXERCISED` branch; it earns no coverage, claims no
`MODE_TRANSITION_OBSERVED`, records the actual refresh outcome separately and is not required
core.

## 6. Final claim and connected-state vocabulary

A positive claim requires all of:

- the same original canonical RUN record, not STOP/foreign;
- fresh retained binding agreement on all twelve coordinates;
- `isCurrent() == true` on the Client presented as connected;
- an operational Master at the final claim;
- exactly one live publication of the same original at finite settlement.

A late invalidation removes at least one condition. The refresh must refuse
`REFRESH_REFUSED_ACCOUNTED` and make no positive connected/available/retained/no-problem
claim. No publication occurs after the late invalidation; any refresh-attributable publication
created before the change or observed at the checkpoint is withdrawn/accounted; none remains
live at final settlement. The test records the actual `localClientConnected`, presentation
lock, privacy and exact publication set.

The actual observation domain is exactly `FALSE`, `TRUE_JUSTIFIED`,
`TRUE_UNJUSTIFIED`. Policy labels `NO_FALSE_CONNECTION_CLAIM` and
`SAME_ORIGINAL_CONNECTED` are **not** observation values. `TRUE_JUSTIFIED` requires the full
same-original live-publication/current-Client/operational-Master/fresh-record basis. A `true`
connected state without that basis is `TRUE_UNJUSTIFIED` and fails.

## 7. Cases and variants

Four cases, nine variants, all `NOT RUN`:

| Case | Title | Variants | Primary classes |
| --- | --- | ---: | --- |
| `E3LR-L1` | Late canonical launch-record invalidation while the optional setup read is pending | 3 | `REFRESH_REFUSED_ACCOUNTED` ×3 |
| `E3LR-L2` | Late independent lifecycle invalidation of the live publication while the optional setup read is pending | 3 | `REFRESH_REFUSED_ACCOUNTED` ×3 |
| `E3LR-L3` | Optional late Master-mode transition diagnostic | 1 | `REFRESH_REFUSED_ACCOUNTED` when exercised; diagnostic otherwise |
| `E3LR-L4` | Unchanged control for the late setup-pending checkpoint | 2 | `REFRESH_SAME_ORIGINAL` ×2 |

Expected primary classes: `REFRESH_REFUSED_ACCOUNTED` 7, `REFRESH_SAME_ORIGINAL` 2.
Conditional alternates: **6**, all `LATE_SETUP_BOUNDARY_NOT_ENTERED` positive non-entry
controls. Conditional branch outcomes: **10** (`L2` no-live-token ×3, `L2` overlap failure
×3, `L3` not-exposed ×1, `L4V01` settled-while-held ×1, `L4V02` entered/non-entered ×2).
Optional boundary diagnostics: **1** (late Master mode). The packet has no
`RETIRED_CLOSED`/`RETIRED_UNRESOLVED`/`REFRESH_REFUSED_RETIRED` variant and no retirement
policy. The historical `E3LR-L4.V02` ID suffix `SETUP-NOT-ENTERED` is preserved for lineage;
the variant is now the branched control and does not force non-entry.

The six positive alternates are complete selected outcomes, not evidence lists. Each has its
own `presentation_profile`, `publication_expectation`, `final_connected`,
`final_privacy_requirements`, `required_observations`, `replaces_primary_observations`,
`retained_primary_obligations`, `forbidden_effects` and `must_not_claim`. The alternate
replaces only the primary late/refusal facts that cannot exist without entry; it retains the
full positive original-owner core, actual mode, exact old-owner ledger, single live
publication, finite settlement, final connected/privacy and zero-hint/no-new-setup/no-
retirement obligations.

## 8. Required core, branches and diagnostics

### 8.1 Required core (late boundary exercised)

- earlier record/binding/currentness positive;
- optional setup read actually entered, ordered after the earlier core, held and released;
- late change observed by a fresh record read or exact publication/mode observation;
- no positive connected/available/retained claim;
- no publication after the late invalidation; any earlier refresh-attributable publication
  accounted and withdrawn when appropriate; no live refresh publication at final;
- no resurrection, no foreign withdrawal/replacement;
- exact old target/Master/Client/publication accounting; actual new owners only;
- actual mode and finite settlement observed;
- final connected/privacy state recorded with actual `localClientConnected` vocabulary;
- zero production hint writes; no new setup/owner/acquisition/retry; no retirement.

### 8.2 Optional diagnostics and branches (never PASS)

| Diagnostic / branch | Meaning |
| --- | --- |
| `LATE-SETUP-BOUNDARY-NOT-EXERCISED` | optional setup read observed not entered; positive original-owner control only |
| `LATE-CHECKPOINT-ORDER-NOT-EXERCISED` | read entered before the earlier core is positive |
| `LATE-SETUP-NOT-AWAITED` | refresh settled while the read was held |
| `LATE-RECORD-BOUNDARY-NOT-EXERCISED` | fresh late record boundary not reached |
| `LATE-LIFECYCLE-BOUNDARY-NOT-EXERCISED` | late lifecycle boundary not reached |
| `LATE-LIFECYCLE-NO-LIVE-TOKEN` | checkpoint state `NONE`; no withdrawal call or outcome |
| `LATE-LIFECYCLE-OVERLAP-FAILURE` | checkpoint state `OVERLAP`; single-live rule failed |
| `LATE-MODE-TRANSITION-NOT-EXERCISED` | controlled mode transition not exposed |
| `UNVERIFIED-LATE-SETTLEMENT` | no finite settlement binding |
| `UNVERIFIED-LATE-PUBLICATION` | publication liveness/withdrawal uncertain |
| `UNVERIFIED-LATE-ATTRIBUTION` | watchdog/refresh attribution not established |
| `UNVERIFIED-LATE-RECORD` | fresh late record read not established |

Every diagnostic is bound to at least one outcome record or branch in
`inventory.json`; a diagnostic is not a pass class. A non-entry boundary earns no coverage.
A correct reuse refresh is not failed for not entering the optional setup read; the unchanged
control stands only with the full positive core and observed non-entry.

## 9. Adjudications

### A. The late checkpoint is optional, not a new mandatory read

`readOriginalSetup()` is not a readiness gate and is not required for a positive refresh. It
is a natural suspend point. If it is not entered, the late boundary is not exercised; if it is
entered, the entered branch's entry/hold/release/nullable obligations apply. Neither branch is
forced and neither fabricates the other's evidence.

### B. Positive claim at final settlement

A positive claim requires the same original canonical record (not STOP/foreign), fresh binding
agreement on all twelve coordinates, `isCurrent() == true` on the presented Client, an
operational Master, exactly one live publication and a finite settlement. A late invalidation
removes at least one of these; the refresh must refuse and must not report a positive
connected/available/retained/no-problem outcome.

### C. Late record change requires a fresh late read

The earlier positive record read is not evidence after the change. The test observes the
fresh record read after the late mutation/throw. STOP/foreign record read-back is required;
a throwing read records the throw and forbids invented read-back bytes. If the refresh does
not perform the late read, the variant records
`LATE-RECORD-BOUNDARY-NOT-EXERCISED`/`UNVERIFIED-LATE-RECORD`; it does not award a positive
outcome.

### D. Watchdog withdrawal requires an observed live token

`withdrawClient(exactOwner)` by the watchdog is an independent lifecycle side effect. The test
attributes it separately and records the exact observed live token. A checkpoint state
`NONE` has no such token: no call, no outcome and no withdrawal coverage. `OVERLAP` is a
single-live failure, not a withdrawal state. The withdrawal cannot be counted as the
refresh's own old-publication withdrawal or as a refresh close.

### E. Foreign publication is retained, not erased

The refresh has no exact owner of the foreign publication. It must not withdraw, replace or
overwrite it, and must not report connected on it. The foreign Client is a controlled fixture
with known identity and `isCurrent()` recorded; no production coordinates getter is invented.
The test records the exact foreign token and final live state.

### F. Nullable setup is not a gate

The entered release uses both-null; a refusal caused by both-null is a violation of C9. The
late record/lifecycle invalidation is the expected refusal cause. A thrown setup read is a
separate refusal and does not earn late-boundary coverage.

### G. No new production setter, getter or owner policy

The canonical-record change is a controlled test input; the watchdog withdrawal uses the
public `withdrawClient` port; the mode diagnostic uses the controlled Master's own StateFlow
state; the foreign identity is a controlled fixture. No production setter, constructor, enum,
native trust, owner policy or Client coordinates getter is added. If the temporal placement
cannot be exposed, the packet isolates the binding question rather than inventing a setter.

### H. Absent/unresolved record is residual

The accepted v8 record contract supplies STOP, foreign RUN and read throw. Its “unreadable
record” wording is descriptive of a throwing/unobservable read, not a distinct public absent/
unresolved result. No variant is invented; the questions are `Q-LR-RECORD-ABSENT` and
`Q-LR-RECORD-UNRESOLVED`.

### I. Privacy and final state

The late refusal profile requires no private content/session/unlock/secret exposure and no
false connection claim. The test records the actual `localClientConnected`, lock and
publication set using the actual-value domain; policy labels are never substituted for
observations.

### J. Old target accounting

The exact old target is recorded as transferred to the exact Master and inert, or
`NOT_APPLICABLE_NO_TARGET_HANDLE`. It is never closed as a native owner by refresh or test.
The old Client, Master and publication each receive an exact actual disposition.

### K. Scripted lifecycle versus production watchdog

The independent withdrawal is a scripted test action through the declared public port. It
demonstrates observable independent withdrawal and separate attribution; it does not
demonstrate a production mode-watchdog trigger. `Q-LR-WATCHDOG-TRIGGER` records that
limitation.

## 10. Residual external contract questions

| ID | Question | Frozen consequence |
| --- | --- | --- |
| `Q-LR-SETUP-ENTRY` | Does the public refresh path actually enter `readOriginalSetup()` after the earlier core? | If not, the observed non-entry branch is selected; no forced read and no late coverage. The positive control stands only with the full core. |
| `Q-LR-PUBLICATION-LIVENESS` | What public observation proves a publication is live or withdrawn at settlement? | If none exists, a positive claim after a late withdrawal cannot be verified; record `UNVERIFIED-LATE-PUBLICATION` and refuse conservatively. No setter is invented. |
| `Q-LR-RECORD-ABSENT` | Is an absent canonical record a possible late read result for a connected existing-only RUN? | Not supplied; no absent variant. A documented answer requires a new version. |
| `Q-LR-RECORD-UNRESOLVED` | Is there a public unresolved record-read result beyond throw/unreadable? | “Unreadable” is treated as descriptive of the throw; no separate unresolved variant. |
| `Q-LR-MODE-EXPOSURE` | Can the controlled Master's `mode` StateFlow transition be observed mid-refresh without a production setter? | If not, the not-exposed branch applies; the diagnostic is optional and never blocks required core. |
| `Q-LR-WATCHDOG-ATTRIBUTION` | Does the public call ledger expose enough to attribute `withdrawClient(exactOwner)` to the watchdog rather than refresh? | The test records exact caller/owner/outcome; if attribution cannot be established, `UNVERIFIED-LATE-ATTRIBUTION` and no watchdog-withdrawal evidence. |
| `Q-LR-RECORD-MUTATION-EXPOSURE` | Can the test expose a canonical-record change at the late checkpoint without a production setter? | If not, `LATE-RECORD-BOUNDARY-NOT-EXERCISED`; no late record coverage and no setter invented. |
| `Q-LR-WATCHDOG-TRIGGER` | Does a production mode-watchdog path actually trigger `withdrawClient` at this checkpoint? | Not established; the withdrawal is a scripted independent test action. No production causal claim. |
| `Q-LR-FOREIGN-CLIENT-IDENTITY` | How is the foreign Client's identity/coordinates established without a `Client.coordinates` getter? | Controlled fixture with known construction identity and `isCurrent()` observation; no production getter invented. |

## 11. Files

| File | Purpose |
| --- | --- |
| `README.md` | Scope, status, branches, adjudications, residual questions, non-claims |
| `lineage.json` | Additive lineage from accepted v8 and rejected v1; correction record |
| `cases-late-refresh.md` | Human-readable frozen cases and variant/branch tables |
| `coverage-late-refresh.md` | Counts, clause trace, static register, platforms, exclusions |
| `fixtures.json` | Late record/lifecycle/mode/setup fixtures, branches and observation domains |
| `inventory.json` | 4-case / 9-variant machine inventory, all `NOT RUN` |
| `predecessor-pins.json` | Exact 11-file v8 and 11-file rejected-v1 pins, inherited 33-file reference, pinned requirements |
| `validate.py` | Reproducible static validator (no application execution) |
| `static-result.txt` | Actual validator output for this frozen directory |
| `negative-controls.txt` | Actual disposable-copy malformed-control results with recomputed manifests |
| `artifact-sha256.txt` | Local hashes of the frozen artifacts |

Static reproduction from the repository root:

```text
python3 qa/pos/designs/foundation-existing-only-startup-late-refresh-v3/validate.py \
  --repo . \
  --v8-input <accepted-v8-design-snapshot> \
  --v1-input <rejected-v1-proposal-snapshot> \
  --v2-input <rejected-v2-proposal-snapshot>
```

`--v8-input`, `--v1-input` and `--v2-input` are the retained campaign evidence directories. When omitted,
the corresponding pin check is reported skipped rather than inventing a pass.
`--negative-controls` runs the disposable-copy controls and prints their actual results.

## 12. Execution and acceptance boundary

A separate executor may wire these frozen cases to the real coordinator and controlled ports
after lead review and a fresh independent whole-DESIGN review. Each executed variant must
record the exact source revision, fixture version, real construction path, actual public-port
inventory, deterministic schedule, observation log, custody ledger,
publication/withdrawal/close counts, selected branch, outcomes, positive settlement binding,
release/join evidence and limitations. No executor may weaken, rewrite or relabel an
expectation to fit observed behavior. A script/result mismatch is a failure, not an alternate.

This is not L2/L3/L4/L6 evidence. Real persistence, RPC/LAN, installed app, emulator,
simulator, physical Android/iPhone/iPad/Windows/macOS, peripherals and owner acceptance
remain separate and **NOT RUN**. All five platforms and all master/client roles remain
required product obligations.

## 13. Freeze and non-claims

This directory is frozen as `foundation-existing-only-startup-late-refresh-v3`. The accepted
v8 packet and every predecessor remain unchanged; the rejected v1 packet remains preserved
byte-for-byte. All cases and variants are `NOT RUN`; unrun, blocked, failed and invalidated
evidence never count as passing.

A fresh independent whole-DESIGN review is required before any harness wiring or execution.
This packet does not self-approve, does not claim runtime behavior and does not claim product
readiness.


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
