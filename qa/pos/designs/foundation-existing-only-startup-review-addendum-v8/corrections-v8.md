# E3-002 review addendum v8 — Corrections against the v1 lead review

**Status:** design-only correction record. All runtime cases and variants are **NOT RUN**.
This file explains exactly what changed from the preserved v1 proposal. It is not an
implementation result, a test result or an independent review.

## 0. Stable identity

| Item | v1 | v8 |
| --- | --- | --- |
| Case IDs | 11 `E3RA-*` | same 11, no additions or removals |
| Variant IDs | 51 | 51 retained plus `E3RA-R3.V10-CLIENT-CURRENTNESS-THROW` = 52 |
| Families | refresh 5, thrown-open 2, provisioner 4 | unchanged |
| Primary classes | 6 same-original, 28 refused-accounted, 1 refused-retired, 5 retired-closed, 12 retired-unresolved | unchanged |
| Conditional alternates | v7 declared 13 | 8 positive R3 non-entry alternates; 5 unconstructible unresolved alternates withdrawn |
| Predecessor cases/variants | 41 / 168 | unchanged; no predecessor ID redefined |

No v1 expectation is silently deleted. Every changed expectation is listed in §9.

## 1. Objection 1 — refresh verification was underspecified

**Lead point:** `RA-H-05` and `fixtures.refresh.fresh_verification_rule` allowed any one
read/currentness check to count as positive revalidation, while R1/R2/R3/R4 required the
retained binding, same-original coordinates, currentness and changed-record refusal.
R1.V05 specifically required a new nullable setup read. One unrelated fresh read could
not cover an unentered binding/native/setup failure.

**Resolution.** v2 replaces the one-read rule with a **positive verification core**:

1. fresh canonical RUN record read, same original, not STOP/foreign;
2. fresh retained-binding read agreeing on all twelve coordinates;
3. `isCurrent() == true` on the Client the refresh presents as connected.

The core is required in both positive modes. `REUSE_CURRENT_PUBLICATION` applies it to the
existing published Client and adds no acquisition/publication.
`CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL` applies it plus matching target coordinates, an
`OPERATIONAL` Master, a non-null current returned Client and a single live publication.

A setup read is **optional** for the positive core. If entered, company must be non-null;
`definition`/`receipt` remain independently nullable; a throw refuses. If the setup
boundary is not entered, R1.V05 keeps the positive core but records
`FRESH-NULLABLE-READ-NOT-EXERCISED` and does **not** claim fresh nullable re-read coverage.
The same conditional rule applies to R3 setup/native failures: an unentered boundary is
`BOUNDARY-NOT-EXERCISED`, not PASS and not a failure of a correct reuse mode.

**Changed artifacts:** `cases-addendum.md` RA3-H-05, R1, R3, R4; `fixtures.json`
`refresh.verification_core`, `refresh.mode_requirements`,
`refresh.conditional_outcome_rules`; `inventory.json` `required_observations`,
`boundary_under_test`, `alternate_outcomes`; `coverage-addendum.md` §4.1.

## 2. Objection 2 — refresh publication and order were inconsistent

**Lead point:** R1 permitted close/reopen and publication of a new returned current Client
but forbade a second publication without scoping; its partial order put settlement before
verification and close; R2/R3 put old closes before the action that causes them; R4 omitted
old-Master confirmation before reopening.

**Resolution.** v2 freezes:

- action → fresh observations and any old-owner close in an order determined only by real
  dependencies → any replacement publication → settlement → final presentation;
- settlement is never before verification or close;
- a replacement publication is allowed only after the old Client close returns `Unit` and
  `withdrawClient(oldOwner)` returns `Unit`;
- exactly one live publication at settlement; overlapping or duplicate publication is
  forbidden; a withdrawal throw is uncertainty, not no-effect proof;
- old-owner closes are caused by the action, not arranged by the test before it;
- if the old Master is closed before reopening, `quiesceAndClose() == true` is required;
  a false/throw/pending old-Master close makes the refresh non-positive.

**Changed artifacts:** `cases-addendum.md` RA3-H-04/RA3-H-06, R1–R5; `fixtures.json`
`refresh.publication_rule`, `refresh.order_rule`; `inventory.json`
`publication_expectation`.

## 3. Objection 3 — named race paths forced execution

**Lead point:** R4 required `G-REFRESH-CONNECT` and `G-STARTUP-DRAIN` even though
current-publication reuse is permitted; R5 selected an unspecified `G-REFRESH-VERIFY`.

**Resolution.** The race gate is now `G-REFRESH-BINDING`, the retained-binding read required
in every positive mode. R4 holds that read for hint mutation and retirement; R5.V01 holds it
for the repeat-refresh admission test. No refresh variant requires `G-REFRESH-CONNECT`,
`G-REFRESH-VERIFY` or a startup-only drain. Mode-specific native boundaries are conditional:
if not entered, the variant records `BOUNDARY-NOT-EXERCISED` and does not claim that
boundary's coverage. Retirement observation is through the actual retirement operation,
current-owner closes and the independently awaited `Deferred<Unit>`; no invented startup
gate is required.

**Changed artifacts:** `cases-addendum.md` R4/R5; `inventory.json`
`required_observations` and `gates`; `fixtures.json` `refresh.race_gates`;
`coverage-addendum.md` §4.3.

## 4. Objection 4 — provisioner constructibility was unresolved

**Lead point:** P1–P3 assumed a published Master/Client and a simultaneous Provisioner
owner, but the declarations provide separate native/Provisioner acquisitions, not a
demonstrated public sequence with both. Q-P-OPEN could not be a runtime escape that made
every required case unexercisable.

**Resolution.** The provisioner family is now a **separate holder/one-owner regression**:

- the only required acquisition is `openProvisioner(originalOnly = true)` returning
  `Opened(provisioner)` on an existing original;
- no simultaneous published Master/Client/target is required;
- no new company, setup definition, installation, acknowledgement, enrollment or login is
  permitted;
- the exact provisioner and exact `provisioner.companyAuthority` identity are captured;
- if the execution revision exposes no such existing-only acquisition, **only** the
  provisioner family is `UNVERIFIED-PROVISIONER-BOUNDARY`; the refresh and thrown-open
  families remain exercisable;
- the binding obligation is frozen in `cases-addendum.md` §3 and `fixtures.json`.

This distinguishes the existing-only startup coverage (refresh/thrown opens) from the
explicit provisioner-holder scope.

**Changed artifacts:** `cases-addendum.md` P1–P4; `fixtures.json`
`provisioner.scope`/`binding_obligation`; `inventory.json` `provisioner_scope`;
`coverage-addendum.md` §4.4.

## 5. Objection 5 — required versus conditional close coverage was ambiguous

**Lead point:** B1.V03 needed an actual optional target-close observation for that
diagnostic, but said an unentered required hook was optional. B2.V03 was named
Master-close-throw while its expectations only said at-most-once. The review asked which
safety core is required, which native-close diagnostic is conditional, and whether closing
a known Master with unknown Client custody is safe.

**Resolution.**

- **B1 target close is optional.** After `openMaster` throws, the target is
  `HELD_TRANSFER_UNKNOWN`; no target close is required. B1.V03 records `actual_target_close`
  as `NOT_ENTERED`, `UNIT` or `THROW`. Only an actual entry earns the diagnostic; `Unit` is
  handle-only, never native confirmation. B1 remains `RETIRED_UNRESOLVED`.
- **B2 Master close is required core and safe.** The exact returned Master is the current
  native owner; the target was transferred; closing the Master is the owner-attributed
  lifetime action. No public fact says a possible partial Client makes that close unsafe.
  The Master close is entered at most once; `true` confirms only that Master. The unknown
  Client is `CLIENT_CUSTODY_UNKNOWN` and is never fabricated or closed. B2 remains
  `RETIRED_UNRESOLVED` without a public no-partial-Client observation.
- **B2.V03 requires actual entry.** Because the Master close is required core, an
  unentered Master close is a required-core failure, not a conditional coverage gap. A
  throwing close is recorded only if entered.

**Changed artifacts:** `cases-addendum.md` B1/B2; `fixtures.json` `thrown_opens`;
`inventory.json` `close_diagnostic`, `master_close_outcome`; `coverage-addendum.md` §4.5.

## 6. Objection 6 — a thrown `isCurrent()` did not establish true

**Lead point:** no error taxonomy is needed to require no positive publication/currentness
claim, retained accounting and no unsafe fallback after a thrown Boolean observation; the
behavior should not remain entirely UNVERIFIED merely because an exception enum is absent.

**Resolution.** v2 adds `E3RA-R3.V10-CLIENT-CURRENTNESS-THROW` and a common rule:
a thrown `isCurrent()` is never `true`; the returned Client is
`CLIENT_CURRENTNESS_UNKNOWN`; no publication or positive connected claim uses it; its
returned handle is closed at most once; a close throw is unresolved; the refresh is
`REFRESH_REFUSED_ACCOUNTED`; no new setup fallback. The exact exception shape remains a
residual fact (`Q-R-CURRENT`), not a reason to leave the required core unverified.

**Changed artifacts:** `cases-addendum.md` RA3-H-08, R3.V10; `fixtures.json`
`refresh.currentness_outcomes`; `inventory.json` R3.V10; `coverage-addendum.md` §4.6.

## 7. Objection 7 — keep project artifacts project-focused

**Resolution.** v2 project files contain no personal execution policy, permission, local
machine path or operational history. The README states only design
status, scope, citations and non-claims. The validator does not require a policy string.
Honest predecessor status and all unrun limitations remain.

**Changed artifacts:** `README.md`, `coverage-addendum.md`, `validate.py`; ignored local
provenance only.

## 8. Supplemental public declarations integration (8 November 2026)

The assigned supplemental packet supplies the omitted public UI and Provisioner
declarations. It changes no v1 case or variant ID; it corrects admission and holder
constructibility:

- `resumePresentation()` is the explicit presentation-resume action. Refresh
  preconditions are established through that genuine user action, not a test setter or
  private-state injection. Automatic reconnect/startup must not unlock private
  presentation. `lockPresentation()` locks presentation without cancelling native work or
  closing the branch Master. Retiring/closed lifecycles refuse or stay locked.
- `inspectOriginalCompany()` is existing-only P1 authority/pre-target recovery, never a
  creating factory on missing files. It may confirm the original company precondition; it
  grants no native authority or employee session.
- `openProvisioner(originalOnly)` is `suspend` and returns `Opened(provisioner)` or
  `Unavailable(reason: SelfOwnedInstallationFailureV1)`. For P1-P3, a positive holder must observe
  `provisioner.inspect() == Enrolled(company, originalAction?, originalGrantRetained)` with
  the arranged company/action/grant. `Unenrolled` is not proof of absence or
  installability; `FoundingPending` is not permission to fabricate or resume an original
  action; `Unavailable` blocks the holder.
- `provisioner.companyAuthority` exposes `inspectCompanyAuthority()` and
  `readOriginalCompanyAndHeadAction()` returning `LocalCompanyAuthorityResult<T>`
  (`Value`/`Unavailable`). They are recorded as owner evidence, not used to choose an ID,
  generate a key or replace a credential. An inspection throw is uncertainty.
- `denyNewIssuance()` is an immediate bounded denial, not durable withdrawal or proof that
  native handles closed. `close()` is caller-cancellation-independent. The two denial
  surfaces remain separately required; a throwing one neither confirms nor eliminates the
  other.

The provisioner family remains a separate holder/one-owner regression. It does not assume
simultaneous provisioner and published Master/Client ownership. If the public holder path
yields `Unavailable`/`Unenrolled`/`FoundingPending`, only the P1-P3 Enrolled precondition is
`UNVERIFIED-PROVISIONER-BOUNDARY`; P4 requires only exact late Opened capture and every returned owner still receives denial/close; no constructor is widened and no setup/company is
created.

## 9. Changed-expectation register

| ID / area | v1 | v2 | Reason |
| --- | --- | --- | --- |
| `RA-H-05` | any one fresh read/currentness check | record + binding + currentness core; mode-specific additions; setup optional | Objection 1 |
| `refresh.fresh_verification_rule` | one fresh boundary | same core, with `BOUNDARY-NOT-EXERCISED` conditional | Objection 1 |
| `E3RA-R1` | positive mode A "at least one" non-custodial check; settlement before verification in partial order | required core; settlement after observations/publication; mode A/B exact observations | Objections 1–2 |
| `E3RA-R1.V05` | requires a new nullable setup read for positive | positive core stands without setup read; fresh nullable read only claimed if entered | Objection 1 |
| `E3RA-R2` | test arranges old Client close before action; "second publication" ambiguous | action-caused closes; binding read required; replacement publication only after confirmed close/withdrawal | Objections 1–2 |
| `E3RA-R3` | 9 variants, native failures demanded | 10 variants; V01–V05/V07–V09 conditional on boundary entry; V06/V10 unconditional | Objections 1, 3, 6 |
| `E3RA-R4` | `G-REFRESH-CONNECT`, `G-STARTUP-DRAIN` required | `G-REFRESH-BINDING`; no startup gate; retirement via actual owner closes/Deferred | Objections 2–3 |
| `E3RA-R5.V01` | `G-REFRESH-VERIFY` | `G-REFRESH-BINDING` | Objection 3 |
| `E3RA-B1.V03` | optional target close but unentered hook called optional required | `actual_target_close` recorded; optional diagnostic only; no coverage if unentered | Objection 5 |
| `E3RA-B2` | at-most-once Master close; throw variant ambiguous | Master close required core/safe; true only Master; unknown Client separate; V03 entry required | Objection 5 |
| `E3RA-P1`–`P4` | published Master/Client + simultaneous Provisioner owner | separate holder/one-owner regression; no simultaneous owners; binding obligation | Objection 4 |
| `Q-R-CURRENT` | all behavior UNVERIFIED | conservative core adjudicated; only exception shape residual | Objection 6 |
| `README`/validator | required a personal execution policy string | removed; project-focused design status only | Objection 7 |
| Refresh precondition | unspecified presentation admission | explicit `resumePresentation()`; automatic reconnect does not unlock; no test setter/private state | Supplemental declarations |
| `E3RA-R5.V02/V03` | refresh refusal only | explicit retiring/closed presentation/inspection refusal recorded before refresh refusal | Supplemental declarations |
| `P1`–`P4` holder | `Opened` assumed | P1-P3: `Opened` + `inspect() == Enrolled` + company-authority inspection; P4: exact late `Opened` capture only; inspection never delays cleanup or discards returned owners | Supplemental declarations |
| `Q-P-OPEN` | refusal shape unknown | refusal shape `Unavailable(reason: SelfOwnedInstallationFailureV1)` declared; remaining question is whether a high-level lifecycle reaches `Opened`/`Enrolled` | Supplemental declarations |

## 10. Predecessor status correction

The preserved v1 pins recorded v3-errata-v2 as `PROPOSED-NOT-MERGED` at
`3cfeefe7470f369049ca1a3a053d1fdf0f421b4f`. That was accurate at v1 freeze. After the
8 November 2026 merge, the dependency is `MERGED-ACCEPTED` at
`7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (head
`fe849297fb3c97908ab6b803cc4e3f2981faf532`). v2 pins both byte sets and distinguishes
them. The only byte difference is one editorial sequencing line in
`cases-errata-v2.md`; the other six files are identical. This is design provenance, not
runtime evidence.

## 11. Freeze

No runtime case or variant was executed. This correction record is frozen with the rest of
the current v8 directory. A later executor may bind the cases but may not weaken or rewrite an
expectation.


## v3 review corrections

This v3 preserves the complete unaccepted v2 proposal by its ten file hashes in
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

## 12. Independent v3 review corrections carried in v4

The independently reviewed v3 proposal was NOT ACCEPTED. This new version preserves
v3, its failed controls and F1-F11 report. It does not change any primary or alternate
class or any case/variant ID. Positive refresh now has an explicit connected/publication
profile while recording actual presentation lock after the genuine user resume action.
A confirmed Provisioner close is distinct from ingress-denial uncertainty; a confirmed
Master is distinct from unknown partial Client custody. Required observation fields make
existing prose obligations explicit, including independent Deferred state and current-owner
confirmations. Optional setup/lock/target-close/issuance observations remain conditional.
Parent proposal pin maps and the exact assigned public API set are checked, not merely
counted. All static checks concern contract structure; all runtime remains NOT RUN.


## Prior V5 corrections retained with V6/V8 adjudication

V4 was not accepted by whole-contract review. V1–V4 are preserved historical proposals; only the current v8 obligations below are proposed for freezing. All 52 variant IDs and primary classes are unchanged. The five withdrawn unresolved alternates are the only conditional-outcome reduction; every runtime result remains NOT RUN.

`VIEW-REFRESH-PUBLISHED` retains **no private content/session/unlock/secret exposure**. A genuine explicit resume may change the setup presentation lock; record that actual value separately. Neither refresh nor presentation resume creates an employee session or grants access to private content, secrets or native authority. Automatic startup remains private/locked.

Every refresh variant must record `OLD_OWNER_LEDGER_RECORDED`: exact pre-action Client, Master and publication token; each is preserved with identity correlation or has its actual close/withdraw entry/outcome recorded. A close label is not evidence. Refusal does not excuse accounting; closure uncertainty forbids positive replacement. The inventory's `old_owner_accounting` domains are mandatory.

Every primary or alternate positive refresh must record `ACTUAL_REFRESH_MODE_RECORDED` and satisfy its inventory `mode_required_observations` for that actual mode. These per-variant mode requirements are mandatory, including conditional old Master close true if entered. Reuse forbids new acquisition/close/replacement. Close/reopen requires exact matching target, operational Master, non-null current Client, confirmed old Client close and old publication withdrawal before replacement, one live publication, and actual dependency order without overlapping native owners. Optional setup/lock diagnostics remain separate.

R3 primary failures must observe the scripted boundary/outcome and required target/Master/Client custody ledger. `custody_requirements` distinguishes new returned handles from exact old owners: Master Unresolved/throw leaves HELD_TRANSFER_UNKNOWN without a Master handle, positive transfer records TRANSFERRED to the exact Master, Client null records no returned handle, Client throw records CLIENT_CUSTODY_UNKNOWN, and returned stale/currentness-unknown Clients remain accounted by their actual held/close outcome. No unreturned close or false absence is invented. For a permitted positive alternate whose boundary is unentered, record NOT EXERCISED and enforce the full actual-mode positive evidence and exact old-owner ledger; do not claim the missing native boundary was exercised.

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

V7 was NOT ACCEPTED. It declared five `OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED`
`RETIRED_UNRESOLVED` alternates. Their scenes script every actual close confirmation and
normal independent Deferred settlement; none arranges a terminal throw/false/pending close,
a second current owner or a publication withdrawal. V8 withdraws those five alternates. The
per-row constructibility rationale and v7→v8 map are in §13. The eight positive R3
alternates remain, each requiring observed non-entry and the full positive common evidence.
R3.V06 requires `NO_NEW_PUBLICATION`. R2.V13/V14 separately record their actual opaque
binding-refusal reason; V15 records the actual thrown binding read. P1–P3 require both
`COMPANY_AUTHORITY_INSPECTION_RECORDED` (inspectCompanyAuthority) and
`ORIGINAL_COMPANY_HEAD_ACTION_RECORDED` (readOriginalCompanyAndHeadAction) on the exact
holder. This adds no P4 late-inspection obligation.

B2's `master_role_before_close=NATIVE_OWNER` describes initial custody; the final Master
disposition remains the actual required close result, `CLOSED_TRUE` or `CLOSE_THROW`. The
positive publication profile has one exactly-one-live-publication requirement, evaluated at
finite refresh settlement. Every ID, every primary expected class and every predecessor byte
remains preserved. All 52 variants are NOT RUN.

## 13. V8 correction of the independent v7 review (V7-F1–F5)

V7 was **NOT ACCEPTED**. V8 preserves all **11 cases / 52 variant IDs** and all primary
expected classes. It makes one substantive conditional-outcome correction: the five
`RETIRED_UNRESOLVED` alternates are withdrawn as unconstructible under their existing
scripts. The surviving alternate count is **8**, all positive R3 boundary/setup non-entry
outcomes. No production method, public enum, constructor or native observation is added.
All runtime remains **NOT RUN**.

### 13.1 Constructibility test applied to each affected row

A `RETIRED_UNRESOLVED` terminal alternate is constructible only if, under the row's
existing arranged script and declared public ports, at least one actual current owner close
or publication withdrawal can end unconfirmed **and** the scene can reach its terminal
retirement observation without contradicting a scripted result. A scripted `Unit`/`true`
close confirms that owner. A held close is a checkpoint and must return its scripted outcome.
Pending is neither terminal CLOSED nor terminal unresolved. A scene with one owner and no
publication cannot produce a publication-withdrawal uncertainty; a scene that scripts all
confirmations and normal Deferred cannot produce a terminal unresolved alternate without
inventing a failure or a second owner/publication.

| Row | Existing script facts | Constructibility adjudication | v8 terminal outcome |
| --- | --- | --- | --- |
| `E3RA-R4.V04-RETIRE-DURING-REFRESH` | Only `G-REFRESH-BINDING` is held. `close_expectation=ALL_CONFIRMED`; `retirement_deferred_observation=["NORMAL"]`; `ALL_CURRENT_OWNER_CONFIRMATIONS`, `RETIREMENT_DEFERRED_NORMAL`, `PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT`, `OLD_OWNER_LEDGER_RECORDED` and `TRANSFER_ACCOUNTING_RECORDED` are required. The prose says this variant arranges confirmations. | **Unconstructible.** No close/withdraw throw, false or pending terminal outcome is arranged; no second owner, no held close and no publication failure. A pending retirement observation before release is a checkpoint. Selecting the alternate would contradict the arranged confirmations or fabricate a failure. | `RETIRED_CLOSED`; all-owner confirmations + normal Deferred + actual transfer/no-transfer + publication withdrawal/absence remain required. No alternate fields remain. |
| `E3RA-R5.V02-REFRESH-DURING-RETIREMENT` | `G-CLOSE-OWNER` holds a current-owner close; release returns the scripted confirmation. `close_expectation=ALL_CONFIRMED`; `retirement_deferred_observation=["NORMAL"]`; `post_retirement_refusal=null`; all-owner confirmations and publication withdrawal/absence required. | **Unconstructible.** The held close is a checkpoint, not a terminal outcome. The scene arranges no terminal close/withdrawal failure and no post-retirement refusal; the v7 alternate additionally required `POST_RETIREMENT_REFUSAL_OBSERVED`, which the primary does not arrange. Selecting it would contradict the script. | `RETIRED_CLOSED`; the refresh refusal/zero-effect evidence and the confirmed retirement remain primary. No alternate fields remain. |
| `E3RA-P1.V01-BOTH-DENIALS-CONFIRMED-CLOSE-UNIT` | `PROV-NORMAL`: both denials `Unit`, exact close `Unit`; one Provisioner owner; no held close; publication `NOT_APPLICABLE`; normal Deferred. | **Unconstructible.** Every actual owner confirms; there is no second owner and no publication to withdraw. A terminal unresolved alternate would require an invented close throw or a publication withdrawal that does not exist. P2/P3/P4 throw primaries already cover genuine failures. | `RETIRED_CLOSED`; both denials `Unit`, exact close `Unit`, `PUBLICATION_NOT_APPLICABLE_RECORDED`, normal Deferred. No alternate fields remain. |
| `E3RA-P3.V01-PROVISIONER-CLOSE-PENDING-UNIT` | `PROV-CLOSE-HELD-UNIT`: close entered, held at `G-PROVISIONER-CLOSE`, then `Unit`; both denials `Unit`; one owner; no publication; normal Deferred. The prose already says pending is not terminal. | **Unconstructible.** The held close is a checkpoint and must return the scripted `Unit`; after release every owner confirms. Selecting the alternate would treat the checkpoint as terminal or invent a throw contradicting the script. V02/V03 carry the genuine throw primaries. | `RETIRED_CLOSED`; the held checkpoint is observed, then exact close `Unit`, both denials `Unit`, `PUBLICATION_NOT_APPLICABLE_RECORDED`, normal Deferred. No alternate fields remain. |
| `E3RA-P4.V01-LATE-PROVISIONER-CONFIRMED` | `PROV-LATE-NORMAL`: only the acquisition is held at `G-PROVISIONER-OPEN`; late `Opened` captured; both denials `Unit`; exact close `Unit`; one owner; no publication; `PROVISIONER_DRAIN_OBSERVED`; normal Deferred. | **Unconstructible.** After late capture every scripted close confirms. There is no second owner, no held close and no publication. A terminal unresolved alternate would require an invented denial/close failure or an unreturned known handle; V02/V03 carry those genuine primaries. | `RETIRED_CLOSED`; late capture, drain, both denials `Unit`, exact close `Unit`, `PUBLICATION_NOT_APPLICABLE_RECORDED`, normal Deferred. No alternate fields remain. |

**Requirement basis for withdrawal.** `RA3-H-12` (`RETIRED_CLOSED` requires every current
resource owner close confirmed, transfer accounting recorded and normal independent
`Deferred<Unit>` completion; `RETIRED_UNRESOLVED` requires at least one actual current
owner/native or unknown custody unconfirmed, or a required ingress denial unverified);
`CONTRACT-RETIRE` (await current-owner confirmations and transfer accounting before CLOSED);
`ARCH-18.1`/`ARCH-18.5` (drain and preserve actual unknown work, not invented work);
`TEST-PLAN-2` (no false success or destructive fallback); `TEST-PLAN-16` (truthful evidence);
and the review brief's rule that a conservative alternate must be genuinely constructible
from permitted observations and must never fabricate failure, absence, owner or close. The
existing genuine throw/false/unknown cases retain retirement uncertainty safety: B1, B2, P2,
P3.V02/V03 and P4.V02/V03.

No row satisfies the constructibility test. V8 therefore declares no
`RETIRED_UNRESOLVED` conditional alternate for these five scenes and adds no
alternate-unconfirmed-owner item, alternate close field or new throwing/failing profile to
preserve the historical count of 13. The exact per-owner close/denial outcomes remain
primary fields, and every scene's terminal expectation remains `RETIRED_CLOSED`.

### 13.2 Exact v7→v8 map

| Area | v7 | v8 | Reason |
| --- | --- | --- | --- |
| `E3RA-R4.V04` | 1 unresolved alternate + alternate-only fields | `alternate_outcomes=[]`; alternate data absent | Unconstructible: arranged confirmations, normal Deferred, no terminal failure |
| `E3RA-R5.V02` | 1 unresolved alternate + alternate-only fields | `alternate_outcomes=[]`; alternate data absent | Unconstructible: held close is a checkpoint; no post-retirement refusal/failure arranged |
| `E3RA-P1.V01` | 1 unresolved alternate + alternate-only fields | `alternate_outcomes=[]`; alternate data absent | Unconstructible: close `Unit`, one owner, no publication |
| `E3RA-P3.V01` | 1 unresolved alternate + alternate-only fields | `alternate_outcomes=[]`; alternate data absent | Unconstructible: held close must return `Unit`; pending is a checkpoint |
| `E3RA-P4.V01` | 1 unresolved alternate + alternate-only fields | `alternate_outcomes=[]`; alternate data absent | Unconstructible: late acquisition held only; all closes `Unit` |
| Conditional alternate count | 13 (8 positive + 5 unresolved) | **8** (8 positive, 0 unresolved) | Withdrawal, not new failure profiles |
| R3 V01–V05, V07–V08 | positive alternate evidence | adds `BOUNDARY_NOT_ENTERED_OBSERVED` | Observable non-entry, no script/result mismatch |
| R3 V09 | positive alternate evidence | adds `SETUP_BOUNDARY_NOT_ENTERED_OBSERVED` | Observable optional-setup non-entry |
| Provisioner rows | generic `PUBLICATION_WITHDRAWAL_CONFIRMED_OR_ABSENT` on CLOSED rows | `PUBLICATION_NOT_APPLICABLE_RECORDED` on every P row; withdrawal token removed | Separate single holder has no publication owner |
| Combined owner/withdrawal token, reason, profile | active | removed from active data; withdrawal recorded in `fixtures.withdrawn_conditional_alternates` | No generic token may substitute for exact close/withdrawal evidence |
| All other rows | — | no ID or primary expected-class change | Preserve all 52 IDs/primary scripts; startup 41/168 core unchanged |

No v1–v7 snapshot, pin or prior candidate is edited. `reviewed-corrections.json` adds the
exact 11-file v7 parent map and preserves every earlier parent map byte-for-byte.

### 13.3 V7-F1–F5 disposition

| Finding | v8 disposition |
| --- | --- |
| **V7-F1** selected unresolved alternates dropped common evidence | **Fixed by withdrawal.** The contradictory/omitted unresolved branches no longer exist. Every surviving positive alternate must retain the full common set: record, binding, currentness, single live publication, old-owner ledger, actual mode, finite settlement and observed non-entry, with variant-level admission/privacy/identity/gate/forbidden-effect obligations unchanged. |
| **V7-F2** P1/P3/P4 unresolved alternates retained confirmed `UNIT`/unreachable close | **Fixed by withdrawal.** The five scenes keep their scripted `RETIRED_CLOSED` primary. Exact close outcomes remain primary fields; held closes remain checkpoints with scripted outcomes. Genuine throw primaries remain. |
| **V7-F3** combined owner-close/withdrawal token did not distinguish the unconfirmed item | **Fixed by removal.** Exact owner closes (`old_owner_accounting`, `master_disposition`, `client_handle_disposition`, `provisioner_close_outcome`) and publication withdrawal/absence are separate. Provisioner publication is `NOT_APPLICABLE` with its own recorded token. |
| **V7-F4** validator passed contradictory alternate data | **Fixed and bounded.** The validator rejects re-added withdrawn alternates, stale fields/tokens/profile, missing common evidence/non-entry, script/close contradictions, wrong publication expectations and CLOSED/unresolved token conflicts. The five v7 reviewer controls now reject on recomputed-manifest copies; additional controls are listed in `coverage-addendum.md` §7.1. Static results remain bounded DATA. |
| **V7-F5** stale labels/cross-reference | **Fixed.** Current titles/versions/body labels say v8; v6/v7 sections are explicitly historical; coverage points to `corrections-v8.md` §9. |

### 13.4 Negative controls

The five controls v7 incorrectly accepted are re-run on disposable copies with recomputed
`artifact-sha256.txt`: bogus alternate publication on R4.V04 and P1.V01; P1.V01 alternate
adding a denial throw, a close throw, or a Master close with no Master handle. All are
rejected. Additional controls re-add a withdrawn unresolved alternate, restore the combined
token/profile, put unresolved evidence on a CLOSED row, require publication withdrawal on a
Provisioner row, remove a positive alternate's common evidence or non-entry, or contradict
confirmed/unconfirmed close tokens. Exact commands/results are in the ignored provenance;
the validator's own result remains a design-data check, not runtime or acceptance evidence.

## 14. Freeze of v8

No runtime case or variant was executed. This correction record is frozen with the rest of
the current v8 directory. A later executor may bind the cases but may not weaken or rewrite
an expectation. V7 was not accepted and remains preserved unchanged.
