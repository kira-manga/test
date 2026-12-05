# E3-002 review addendum v8 — Refresh verification, publication accounting, thrown native opens and provisioner ingress

**Status:** frozen supplemental specification. Every case and variant is **NOT RUN**. This
directory contains no application result, no PASS, no independent review claim and no
native/device/owner acceptance.

**Issue/Epic:** E3-002 / Feature 15 / Epic 3 / Issue #72.
**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style failure/race scheduling under controlled public ports.

## 1. Purpose and relationship to v1

This is a corrected replacement proposal for
`foundation-existing-only-startup-review-addendum-v1`. The v1 directory is preserved
byte-for-byte and remains a frozen local proposal; it was never an effective merged
specification. This v8 carries every v1 supplemental case ID, every v1 variant ID and the
same three bounded families. It retains the v7 primary scripts and all 52 variant
IDs, and changes only what the independent v7 review and the lead's v8 adjudication
require. V7 was **NOT ACCEPTED**; its bytes and review are preserved. The current changes
are:

1. refresh verification is a defined observation core per positive mode, not "any one
   fresh read";
2. refresh publication and action/observation/settlement order are internally consistent;
3. race variants bind the actual finite refresh operation instead of forcing
   startup-only or reopen-only gates;
4. the provisioner family is a separate, constructible holder/one-owner regression, not a
   simultaneous Master/Client/Provisioner assumption;
5. required close coverage and optional native-close diagnostics are separate;
6. a thrown `isCurrent()` has a conservative required core and its own variant;
7. project artifacts remain project-focused and contain no personal execution policy,
   local machine path or operational history;
8. refresh admission uses the explicit `resumePresentation()` user action, and the
   P1–P3 holder binds `Opened` plus `inspect() == Enrolled`, while P4 binds exact late `Opened`, without test setters or
   private-state injection;
9. the five v7 `RETIRED_UNRESOLVED` conditional alternates are withdrawn because their
   scenes script every confirmation and normal Deferred settlement; the eight genuine R3
   positive non-entry alternates remain, with complete common evidence.

The v1 artifacts and all predecessor bytes are unchanged. The exact corrections and every
changed expectation are in `corrections-v8.md`.

## 2. Predecessors and status

| Input | Commit | Status |
| --- | --- | --- |
| accepted main | `7073fa14331815c3573bf136c1c58fd9b2ffbd1c` | accepted |
| v3 | `83dba361fc492de3f28c4c1334fde8a29ae73f91` | immutable, 5 files |
| v3-errata-v1 | `3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b` | immutable, 5 files |
| v3-errata-v2 | `7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (head `fe849297fb3c97908ab6b803cc4e3f2981faf532`) | **MERGED-ACCEPTED**, 7 files |
| v3-errata-v2 historical proposal | `3cfeefe7470f369049ca1a3a053d1fdf0f421b4f` | **PROPOSED-HISTORICAL**, 7 files |
| review addendum v1 | local frozen proposal, 9 files | **FROZEN-LOCAL-PROPOSAL**, not merged |
| review addendum v7 | local campaign candidate, 11 files | **NOT ACCEPTED**; superseded by v8 |

The accepted v3-errata-v2 differs from the historical proposal by one editorial
sequencing line in `cases-errata-v2.md`:
`target held/released → retirement request → target close entered` became
`target held → retirement request → release target → target close entered`. Its machine
inputs, assertions, IDs and results are unchanged. This addendum pins both byte sets:
the historical proposal remains recorded in the preserved v1 pins, while this v8 uses the
accepted bytes as its dependency. The accepted bytes are pinned in
`predecessor-pins.json`.

This addendum does not amend, renumber or reactivate any predecessor. It restates only the
custody rules it uses, so no cross-reference makes any unmerged v1 proposal effective.

## 3. Scope

Three supplemental families, 11 cases / 52 variants:

| Family | Cases | Variants | Purpose |
| --- | ---: | ---: | --- |
| Refresh after an existing-only reconnect | 5 | 37 | Explicit `resumePresentation()` precondition, explicit `refreshOriginalStatus()` action, all four nullable setup combinations, changed binding/currentness/native/setup failures, record mutation, single admission, retirement interaction |
| Retirement after thrown native Master/Client opens | 2 | 6 | Throw settles the call but not native custody; target/Client indeterminate custody; required Master-close core |
| Provisioner ingress denial during retirement | 4 | 9 | Separate holder regression; both denial domains; thrown denial; close outcomes; late owner |

The one added variant is `E3RA-R3.V10-CLIENT-CURRENTNESS-THROW`. The other 51 v1 variant
IDs are retained. No case or variant is removed.

## 4. Adjudications in brief

### 4.1 Refresh verification and allowed modes

A positive refresh must freshly observe all of:

- the canonical RUN record, still the same original and not STOP/foreign;
- the retained native binding, agreeing on all twelve coordinates;
- a true `isCurrent()` on the Client the refresh presents as connected.

Mode `REUSE_CURRENT_PUBLICATION` additionally requires the existing published Client to be
that current Client and adds no target/Master acquisition or publication.
Mode `CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL` additionally requires matching
`materialAtOpen.coordinates`, an `OPERATIONAL` Master, a non-null current returned Client,
and exactly one live publication at settlement after the old Client close is confirmed and
the old publication is withdrawn with `withdrawClient(oldOwner)` returning `Unit`.

A setup read is not mandatory for a positive refresh. If entered, its company must be
non-null and its `definition`/`receipt` may be any of the four combinations; a throw is a
refusal. If the setup boundary is not entered, `E3RA-R1.V05` does not claim fresh nullable
re-read coverage and records `FRESH-NULLABLE-READ-NOT-EXERCISED`. One unrelated fresh read
never counts as verification of an unentered binding/native/setup failure.

### 4.2 Publication and order

The action is followed by fresh observations and any required old-owner close in an order
determined only by real dependencies; both precede any replacement publication, and
settlement follows publication. Settlement is never observed before verification or close.
A replacement publication of the same original is allowed only after the old Client close
returns `Unit` and `withdrawClient(oldOwner)` returns `Unit`. Overlapping or duplicate live
publication is forbidden. A withdrawal throw is uncertainty, not proof of no effect.

### 4.3 Race conditionality

Refresh race variants hold `G-REFRESH-BINDING`, the retained-binding read required in both
positive modes. They do not force `G-REFRESH-CONNECT`, `G-REFRESH-VERIFY` or a
startup-only drain. If an implementation mode does not enter a mode-specific boundary, the
variant records `BOUNDARY-NOT-EXERCISED` and does not claim that boundary's coverage; a
correct reuse mode is not failed for lacking an optional reopen path. Retirement still
wins, and no publication occurs after retirement. Only the eight R3 positive non-entry
variants carry this conditional alternate; no unresolved retirement alternate exists.

### 4.4 Provisioner constructibility and holder inspection

Provisioner cases use a separate holder/one-owner regression. The only required
acquisition is `openProvisioner(originalOnly = true)`, which is `suspend` and returns
`Opened(provisioner)` or `Unavailable(reason: SelfOwnedInstallationFailureV1)`. No
simultaneous published Master/Client, new company, setup definition, installation,
acknowledgement or enrollment is required or permitted.

For P1–P3, a positive retained-authority precondition must actually observe `provisioner.inspect()` as
`Enrolled(company, originalAction?, originalGrantRetained)` with the arranged original
company/action and grant state. `Unenrolled` is not proof of historical absence or
installability; `FoundingPending(action)` is not permission to fabricate an original
action or resume it; `Unavailable(reason)` blocks the holder. The exact
`companyAuthority` object is captured, and `inspectCompanyAuthority()` /
`readOriginalCompanyAndHeadAction()` are recorded (a `Value` or an opaque `Unavailable`);
they are not used to choose an ID, generate a key or replace a credential. An inspection
throw is uncertainty, not a positive holder.

If the execution revision exposes no `Opened` owner, the provisioner family is
`UNVERIFIED-PROVISIONER-BOUNDARY`. Missing Enrolled inspection blocks only the P1–P3
precondition, never P4 or returned-owner cleanup; the refresh and thrown-open families remain
exercisable. This is an exact public-fact block, not a universal escape and not a reason to
widen a constructor.

### 4.5 Required close coverage versus optional diagnostics

- After a thrown `openMaster`, the target is `HELD_TRANSFER_UNKNOWN`. A target close is an
  optional handle-only diagnostic, never required and never native confirmation.
  `E3RA-B1.V03` earns target-close coverage only if the boundary is actually entered.
- After a thrown `connectClient`, the exact returned Master is the current native owner.
  Closing it once through `quiesceAndClose()` is required core and is safe: the target was
  already transferred, the Master is the owner-attributed native lifetime, and no public
  fact makes a possible partial Client a reason to leave it open. The unknown Client stays
  `CLIENT_CUSTODY_UNKNOWN`; no Client close is fabricated.
- A throwing Master close is coverage only when the required close is actually entered.
  An unentered throw cannot earn throwing-close coverage.

### 4.6 Thrown `isCurrent()`

A thrown Boolean observation never establishes `true`. The returned Client is accounted
`CLIENT_CURRENTNESS_UNKNOWN`; no publication or positive connected claim uses it; its
returned handle is closed at most once; a throw from that close is unresolved. The
refresh outcome is `REFRESH_REFUSED_ACCOUNTED`. No exception taxonomy is required and no
fallback to new setup is permitted.

### 4.7 Presentation admission

`resumePresentation()` is the explicit user presentation-resume action. The refresh
precondition is established by that genuine user action, not by a test setter or private
state injection. Automatic reconnect/startup must not unlock private presentation;
`lockPresentation()` locks presentation without cancelling native work or closing the
branch Master. No presentation action grants native authority or an employee session.

`inspectOriginalCompany()` is the existing-only P1 authority/pre-target recovery action and
is never a creating factory on missing files. It may be used to confirm the original
company precondition. Retiring/closed lifecycles must refuse or remain locked; this is
recorded before refresh/retirement refusal.

### 4.8 Project focus

These artifacts contain design scope, contract citations, test expectations and design
provenance only. Personal execution settings, local machine paths and operational history
are not part of the project files.

### 4.9 Terminal retirement and the v8 alternate withdrawal

A scripted close result is evidence only of that exact scripted outcome. A `Unit`/`true`
result confirms that owner's close; a throw/false/unknown leaves that owner unconfirmed. A
held close is a **checkpoint**: it is an entered call that has not returned yet, and it must
then return its scripted outcome. Pending is never terminal `RETIRED_CLOSED` and never
terminal `RETIRED_UNRESOLVED`. A normal independent `Deferred<Unit>` completion is required
for `RETIRED_CLOSED`, but a normal Deferred alone does not confirm an owner.

The five v7 conditional `RETIRED_UNRESOLVED` alternates are withdrawn. Their scenes script
all actual close confirmations and normal Deferred settlement; none arranges a terminal
throw/false/pending close, a second owner or a publication withdrawal. Retaining the
alternate would require inventing a failure or treating a checkpoint as an outcome. The
terminal class remains `RETIRED_CLOSED`. Genuine retirement uncertainty remains covered by
the primary unresolved cases: B1 (unknown target custody), B2 (unknown Client custody), P2
(denied ingress throw), P3.V02/V03 (close throw/pending-then-throw) and P4.V02/V03
(denial/close throw). The exact per-row rationale and v7→v8 map are in
`corrections-v8.md` §13.

The eight remaining conditional alternates are all positive R3 boundary/setup non-entry
outcomes. Each must observe the actual non-entry, the full positive record/binding/
currentness core, the actual mode, the old-owner ledger and finite settlement; it cannot
claim the unentered boundary. No alternate may waive a scripted result, common evidence or
normal Deferred settlement, and a script/result mismatch is a failure.

## 5. Residual external contract questions

| ID | Question | Frozen consequence |
| --- | --- | --- |
| `Q-B1` | Is there a documented public retained-target-custody observation after a thrown `openMaster`? | None supplied; B1 stays `RETIRED_UNRESOLVED`; optional target close is handle-only |
| `Q-B2` | Does `master.quiesceAndClose() == true` cover an unreturned partial Client, or what public observation proves no partial Client? | B2 closes the known Master as required core but stays `RETIRED_UNRESOLVED` until a public no-partial-Client observation exists |
| `Q-P2` | May retirement report CLOSED after a thrown provisioner denial when `provisioner.close()` returns `Unit`? | P2 stays `RETIRED_UNRESOLVED`; a documented answer requires a new version |
| `Q-P-OPEN` | Does a specific high-level existing-only lifecycle reach `Opened(provisioner)` with `inspect() == Enrolled`, given the declared `Unavailable(reason)` refusal? | The refusal shape is now declared; if the public holder path yields `Unavailable`/`Unenrolled`/`FoundingPending`, the affected P1–P3 precondition is `UNVERIFIED-PROVISIONER-BOUNDARY`; P4 requires only exact Opened capture and every returned owner still receives retirement cleanup; no constructor is widened |
| `Q-R-SETUP` | Is there a public invalid-content taxonomy for a non-null `LocalOriginalInstallationSetup` beyond the two nullable fields? | Only a thrown setup read is testable; nulls remain valid C9 inputs |
| `Q-R-CURRENT` | What exact exception shape does a throwing `isCurrent()` carry? | Behavior is adjudicated conservatively; only the shape is unknown, not the required core |

## 6. Files

| File | Purpose |
| --- | --- |
| `README.md` | Scope, status, adjudications, residual questions, non-claims |
| `corrections-v8.md` | Current v8 decisions and the preserved correction lineage |
| `reviewed-corrections.json` | Exact v2/v3/v4/v5/v6/v7 parent hashes and current v8 corrections |
| `cases-addendum.md` | Human-readable frozen cases and variant tables |
| `coverage-addendum.md` | Counts, clause trace, adjudications, static register, platforms, exclusions |
| `fixtures.json` | Refresh verification/publication, nullable/binding/thrown/provisioner fixtures |
| `inventory.json` | 11-case / 52-variant machine inventory, all `NOT RUN` |
| `predecessor-pins.json` | v1, v3/v1, accepted v2 and historical v2 file pins |
| `validate.py` | Reproducible static validator (no application execution) |
| `static-result.txt` | Actual validator output for this frozen directory |
| `artifact-sha256.txt` | Local hashes of the frozen artifacts |

Static reproduction from the repository root:

```text
python3 qa/pos/designs/foundation-existing-only-startup-review-addendum-v8/validate.py \
  --repo . --v1-input <v1-addendum-snapshot>
```

`--v1-input` is the retained v1 artifact snapshot. When omitted, the validator reports the
v1 snapshot pin check as skipped rather than inventing a pass. `--inputs` may supply the
immutable v3/v1 files and the accepted/historical v2 byte sets when the local Git object
database is unavailable, using subdirectories `v3/`, `v3-errata-v1/`,
`v3-errata-v2-accepted/` and `v3-errata-v2-historical-proposal/`.

## 7. Execution and acceptance boundary

A separate executor may wire these frozen cases to the real coordinator and controlled
ports after lead review. Each executed variant must record the exact source revision,
fixture version, real construction path, actual public-port inventory, deterministic
schedule, observation log, custody ledger, publication/close/denial counts, outcomes,
positive settlement binding, release/join evidence and limitations. No executor may weaken
or rewrite an expectation to fit observed behavior.

This is not L2/L3/L4/L6 evidence. Real persistence, RPC/LAN, installed app, emulator,
simulator, physical Android/iPhone/iPad/Windows/macOS, peripherals and owner acceptance
remain separate and **NOT RUN**. All five platforms and all master/client roles remain
required product obligations.

## 8. Freeze and non-claims

This directory is frozen as `foundation-existing-only-startup-review-addendum-v8`. Earlier
versions and predecessors are retained unchanged. V7 was not accepted; its 11 files are
pinned in `reviewed-corrections.json` and remain preserved. A further contract correction
requires a new independently derived version with its own rationale.

The underlying v2 cases were independently authored from requirements and public
declarations. The three v3 corrections follow those declarations and internal
prose/inventory consistency; they do not use observed runtime outcomes to select
expectations. No application, Gradle, native or device execution was performed
by this static validation. All cases and variants are `NOT RUN`; unrun, blocked, failed and
invalidated evidence never count as passing. The precise actual-read ledger is in the
ignored local provenance file.


## Inherited v3 review corrections

This v8 preserves the complete unaccepted v2 proposal by its ten file hashes in
`reviewed-corrections.json`; v1/v2 and accepted startup predecessors remain unchanged.
The machine inventory remains 11 cases / 52 variants, all NOT RUN. Three bounded
corrections apply wherever predecessor prose describes these observations:

1. Refresh observations and action-caused closes have only actual dependency order,
   with every required verification before a positive claim, confirmed old-owner
   closure/withdrawal before replacement publication, and settlement last.
2. `inspectOriginalCompany()` is optional in positive refresh preparation. An unentered
   optional inspection earns no coverage. Explicit `resumePresentation()` remains required.
3. P1–P3 retain their real Enrolled/authority-inspection precondition before retirement.
   P4 requires exact late `Opened` owner capture and immediate ingress denial/close,
   without a new mandatory late inspection or authority claim. Optional actual read-only
   inspection cannot delay cleanup. Any returned owner remains owned and receives
   retirement denial/close even if an inspection is unavailable, unenrolled or throws.

These corrections follow the supplied public behavior and internal prose/inventory
consistency. They use no implementation output and do not claim runtime acceptance.

## V4 correction of the independent full v3 review

V3 was not accepted; it remains preserved with the independent F1-F11 findings. V4
encodes those existing prose obligations in the machine inventory, separates confirmed
owner closes from ingress/partial-client uncertainty, and consistently distinguishes
P1-P3 Enrolled preconditions from late-P4 Opened capture. Positive explicit refresh must
end connected to the same original with exactly one live publication; actual lock is
recorded after the genuine user presentation-resume action. Automatic startup privacy
remains unchanged. V4 did not change its IDs or primary/alternate outcome classes.
All runtime remains NOT RUN. This candidate still requires independent acceptance.


## Prior V5 corrections retained with V6/V8 adjudication

V4 was not accepted by whole-contract review. V1–V4 are preserved historical proposals; only the current v8 obligations below are proposed for freezing. All 52 variant IDs and primary classes are unchanged. The five withdrawn unresolved alternates are the only conditional-outcome reduction; every runtime result remains NOT RUN.

`VIEW-REFRESH-PUBLISHED` retains **no private content/session/unlock/secret exposure**. A genuine explicit resume may change the setup presentation lock; record that actual value separately. Neither refresh nor presentation resume creates an employee session or grants access to private content, secrets or native authority. Automatic startup remains private/locked.

Every refresh variant must record `OLD_OWNER_LEDGER_RECORDED`: exact pre-action Client, Master and publication token; each is preserved with identity correlation or has its actual close/withdraw entry/outcome recorded. A close label is not evidence. Refusal does not excuse accounting; closure uncertainty forbids positive replacement. The inventory's `old_owner_accounting` domains are mandatory.

Every primary or alternate positive refresh must record `ACTUAL_REFRESH_MODE_RECORDED` and satisfy its inventory `mode_required_observations` for that actual mode. These per-variant mode requirements are mandatory, including conditional old Master close true if entered. Reuse forbids new acquisition/close/replacement. Close/reopen requires exact matching target, operational Master, non-null current Client, confirmed old Client close and old publication withdrawal before replacement, one live publication, and actual dependency order without overlapping native owners. Optional setup/lock diagnostics remain separate.

R3 primary failures must observe the scripted boundary/outcome and required target/Master/Client custody ledger. `custody_requirements` distinguishes new returned handles from exact old owners: Master Unresolved/throw leaves HELD_TRANSFER_UNKNOWN without a Master handle, positive transfer records TRANSFERRED to the exact Master, Client null records no returned handle, Client throw records CLIENT_CUSTODY_UNKNOWN, and returned stale/currentness-unknown Clients remain accounted by their actual held/close outcome. No unreturned close or false absence is invented. For a permitted positive alternate whose boundary is unentered, record the observed non-entry and enforce the full actual-mode positive evidence and exact old-owner ledger; do not claim the missing native boundary was exercised.

R5.V01 must actually invoke the second refresh while binding is held, observe refusal/coalescing and zero second-attributable acquisition/publication. R5.V02/V03 must actually invoke and observe refused refresh plus zero REFRESH-attributable acquisition/publication/close. The harness checkpoint `G-REFRESH-REFUSAL-OBSERVATION` observes after the real public call; it is not a new production API or a nonexistent operation Job. Retirement may itself close owners; distinguish its effects. V03 additionally observes lifecycle stays CLOSED.

CLOSED rows explicitly record actual transfer accounting or NOT_APPLICABLE_NO_TRANSFER, exact confirmations and normal independent retirement completion. P4 late refusal records PROVISIONER-LATE-REFUSED and the unentered late-owner path remains NOT EXERCISED/UNVERIFIED. P1–P3 inspection and P4 capture-only rules remain unchanged.

Static validators and malformed-DATA controls prove only the listed structural/semantic design assertions. They are not behavioral, native, runtime or independent acceptance evidence, and do not replace whole-contract review or execution.


## V6 correction adjudication (historical basis; retained normative rules)

V5 was NOT ACCEPTED. Its historical bytes and review remain preserved. V6 resolved the V5-F1–F9 objections without changing any of the 52 variant IDs or primary classes. All runtime remains NOT RUN. The V6 rules below remain normative in v8 except where the v8 withdrawal removes conditional unresolved-outcome machinery.

Reuse must preserve the exact old Master, Client and publication. `CLOSE_OLD_MASTER` is forbidden alongside every old Client close, withdrawal, acquisition and republication; the actual mode ledger must show `PRESERVED_EXACT_OWNER` for both owners. The general old-owner domains include close outcomes for other modes only.

A thrown or Unresolved target open supplies no target handle and no no-acquisition guarantee. R3.V01/V02 therefore record `TARGET_CUSTODY_UNKNOWN`, `NO_RETURNED_TARGET_HANDLE`, and the unknown-custody reason. No unreturned target close can be invented, no absence/positive replacement can be claimed, and any subsequent retirement remains unresolved without independent public custody evidence. This extends the common throw rule consistently to the target boundary and conservatively covers Unresolved too. The primary refresh remains refused/accounted with uncertainty explicitly retained; a genuine positive alternate can only take an unentered-boundary path and gets no boundary coverage.

B1 requires exact target `HELD_TRANSFER_UNKNOWN`, Master `TRANSFER_UNKNOWN_NO_HANDLE`, and Client `NOT_OPENED`. `G-CUSTODY-INDETERMINATE` observes these facts after the open call settles and before retirement close decisions. B2 requires exact target `TRANSFERRED` to the returned Master and Client `CLIENT_CUSTODY_UNKNOWN`; the exact Master's final disposition is `CLOSED_TRUE` or `CLOSE_THROW` according to the actually observed required close. Master true confirms only that owner. These per-owner fields and observations are mandatory, not diagnostic labels.

`TRANSFER_ACCOUNTING_RECORDED` is a recorded ledger, not proof that a transfer happened. R4.V04/R5.V02 select their actual cumulative accounting value: actual confirmed transfer with exact correlation, or `NOT_APPLICABLE_NO_TRANSFER` if no transfer exists. Prior startup transfer remains in the ledger even if refresh refuses without a new transfer. No selected static value asserts an unobserved transfer.

Every Provisioner primary has `blocked_status=NOT_APPLICABLE` and requires the genuine binding. The separate unavailable-binding fallback is `UNVERIFIED-PROVISIONER-BOUNDARY`, required core NOT SATISFIED, with no native PASS or CLOSED award. `G-PROVISIONER-DRAIN` and `PROVISIONER_DRAIN_OBSERVED` are required: retirement requested, late actual owner captured and both denial attempts recorded, acquisition drain observed, exact owner cleanup accounted, then independent settlement. They are harness observations of real dependencies; no new production API or late inspection is required.

`CLIENT_HANDLE_ACCOUNTED` means a truthful actual handle disposition. It does not assert that a close occurred. Actual closes retain their specific entry/outcome observations. Static semantic controls exercise these data rules with recomputed hashes; they are neither runtime evidence nor whole-contract acceptance.


## V7 selected conditional outcome evidence (historical; superseded by v8)

V7 was NOT ACCEPTED. It introduced five `OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED` conditional `RETIRED_UNRESOLVED` alternates. Their scenes script every actual close confirmation and normal independent Deferred settlement; none arranges a terminal throw/false/pending close, a second current owner or a publication withdrawal. A held close is a checkpoint, not a terminal outcome. V8 withdraws those five alternates. The exact constructibility rationale and v7→v8 map are in `corrections-v8.md` §13 and `fixtures.json.withdrawn_conditional_alternates`.

The eight v7 positive R3 alternates remain current. Each requires the actual boundary/setup non-entry, the full positive record/binding/currentness core, the actual mode, the old-owner ledger and finite settlement. R3.V06 requires `NO_NEW_PUBLICATION`; R2.V13/V14 separately record their actual opaque binding-refusal reason; V15 records the actual thrown binding read. P1–P3 require both `COMPANY_AUTHORITY_INSPECTION_RECORDED` (inspectCompanyAuthority) and `ORIGINAL_COMPANY_HEAD_ACTION_RECORDED` (readOriginalCompanyAndHeadAction) on the exact holder. This adds no P4 late-inspection obligation.

B2's `master_role_before_close=NATIVE_OWNER` describes initial custody; the final Master disposition remains the actual required close result, `CLOSED_TRUE` or `CLOSE_THROW`. The positive publication profile has one exactly-one-live-publication requirement, evaluated at finite refresh settlement. All 52 variants are NOT RUN.


## V8 correction adjudication (normative)

V7 was NOT ACCEPTED for the V7-F1–F5 findings. V8 preserves every variant ID and every primary expected class, and changes only the conditional outcome evidence, close/publication vocabulary and version metadata.

### V7-F1 — common evidence

The five v7 unresolved alternates are withdrawn rather than repaired. Their selected outcome sets omitted common evidence (R4 binding/settlement, R5 refused-refresh/zero-effect, P1 issuance probe) and they also retained primary confirmed-close facts. Withdrawal removes both the omission and the contradiction. The eight positive alternates retain a complete common set: record, binding, currentness, single live publication, old-owner ledger, actual mode and finite settlement, plus the observed non-entry. Variant-level admission/privacy/identity/gate/forbidden-effect obligations continue to apply and are not replaced by alternate fields.

### V7-F2 — constructibility and close consistency

A scripted `Unit`/`true` close confirms that exact owner. A held close is a checkpoint and must return its scripted outcome; pending is neither terminal CLOSED nor terminal unresolved. The five withdrawn rows script:
- R4.V04: all current-owner confirmations and normal Deferred; only the binding read is held.
- R5.V02: a current-owner close held only as a checkpoint, then confirmed; all owners confirm; normal Deferred; no post-retirement refusal is arranged.
- P1.V01: both denials `Unit`, exact close `Unit`, one owner, no publication.
- P3.V01: exact close held only at `G-PROVISIONER-CLOSE`, then `Unit`; all owners confirm.
- P4.V01: only the acquisition is held; late owner captured, both denials and exact close `Unit`.
Retaining a terminal `RETIRED_UNRESOLVED` alternate would require inventing a throw/false/pending terminal close, a second owner or a publication withdrawal. That is prohibited. The primary classes remain `RETIRED_CLOSED`.

### V7-F3 — owner close versus publication withdrawal

The combined `OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED` reason,
`OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED_RECORDED` token and
`VIEW-UI-CLEARED-OWNER-OR-WITHDRAWAL-UNCONFIRMED` profile are removed from active data.
Exact owner close outcomes are recorded by `old_owner_accounting` (refresh),
`master_disposition`/`client_handle_disposition` (thrown opens) and
`provisioner_close_outcome`/`provisioner_denial_outcomes` (provisioner). Publication
withdrawal or positive absence is recorded separately. Provisioner rows are
`publication_expectation=NOT_APPLICABLE` and require
`PUBLICATION_NOT_APPLICABLE_RECORDED`; they have no withdrawal or replacement. Genuine
unresolved primaries keep their exact reason and per-owner evidence.

### V7-F4 — validator and negative controls

The validator is rebound to the surviving eight alternates, the five withdrawn rows, common evidence, script/close consistency, exact unresolved items, publication expectations and contradictory-token rejection. The five reviewer controls that v7 incorrectly accepted are rerun on disposable recomputed-hash copies and rejected: bogus alternate publication value on R4.V04/P1.V01, and P1.V01 re-added alternate with an extra denial throw, close throw or Master close without a Master handle. Additional controls cover re-adding any withdrawn unresolved alternate, restoring the combined token/profile, a CLOSED row with unresolved evidence, a provisioner row with a withdrawal expectation, a positive alternate missing common evidence or non-entry, and contradictory close outcomes. Results are bounded design-data checks, not runtime or acceptance evidence.

### V7-F5 — version identity

Current titles, JSON versions and body labels say v8. V6 and V7 sections are explicitly historical; the current rules are restated here or in `corrections-v8.md`. The coverage changed-expectation register points to `corrections-v8.md` §9.

Every ID, every primary expected class and every predecessor byte remains preserved. All 52 variants are NOT RUN. V6 and V7 were not accepted and remain preserved unchanged.
