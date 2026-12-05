# E3-002 review addendum v8 — Coverage and static verification

**Status:** frozen supplemental specification; all cases and variants **NOT RUN**. This
file is traceability and static evidence only. It contains no application result, PASS,
review claim or owner acceptance.

**Base:**

- accepted main `7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (head
  `fe849297fb3c97908ab6b803cc4e3f2981faf532`);
- immutable v3 `83dba361fc492de3f28c4c1334fde8a29ae73f91` (5 files);
- immutable v3-errata-v1 `3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b` (5 files);
- accepted v3-errata-v2 `7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (7 files);
- historical v3-errata-v2 proposal `3cfeefe7470f369049ca1a3a053d1fdf0f421b4f` (7 files),
  status **PROPOSED-HISTORICAL**;
- v1 addendum, local frozen proposal (9 files), status **FROZEN-LOCAL-PROPOSAL**.

The 33 file pins are in `predecessor-pins.json`. This addendum does not modify any
predecessor, does not alter any predecessor case/variant/expectation and does not make the
v1 proposal effective.

**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style failure/race scheduling under controlled public ports. Not L2 (no real
Room/SQLite/DAO/fresh connection), not L3 (no real P2pKit/LAN/central service), not L4 (no
installed application), not L6 (no device/peripheral/owner run).

## 1. Inventory and exact counts

| Item | Count | Detail |
| --- | ---: | --- |
| Supplemental cases | 11 | 5 refresh, 2 thrown-open, 4 provisioner |
| Supplemental variants | 52 | all `NOT RUN` |
| Refresh cases/variants | 5 / 37 | R1 5, R2 15, R3 10, R4 4, R5 3 |
| Thrown-open cases/variants | 2 / 6 | B1 3, B2 3 |
| Provisioner cases/variants | 4 / 9 | P1 1, P2 2, P3 3, P4 3 |
| Predecessor cases/variants pinned | 41 / 168 | v3 → v1 → accepted v2 effective inventory; unchanged |
| Pinned predecessor files | 33 | 10 immutable + 7 accepted v2 + 7 historical v2 + 9 v1 |

Expected primary classes across the 52 supplemental variants:

| Class | Variants |
| --- | ---: |
| `REFRESH_SAME_ORIGINAL` | 6 |
| `REFRESH_REFUSED_ACCOUNTED` | 28 |
| `REFRESH_REFUSED_RETIRED` | 1 |
| `RETIRED_CLOSED` | 5 |
| `RETIRED_UNRESOLVED` | 12 |
| **Total** | **52** |

Eight R3 variants carry a recorded conditional alternate: V01–V05, V07–V08 may be
`REFRESH_SAME_ORIGINAL` when the named mode-specific boundary is not entered and the reuse
core is positive, and V09 may be `REFRESH_SAME_ORIGINAL` when the optional setup read is not
entered. These alternates do not change the primary counts and never count as PASS for an
unentered diagnostic. The five v7 `RETIRED_UNRESOLVED` alternates are withdrawn because
their scenes script every confirmation and normal Deferred settlement; `RETIRED_UNRESOLVED`
is primary-only in v8. See §4.9 and `corrections-v8.md` §13.

Every row carries `status = NOT RUN` and `disposition = new`. No predecessor row is
removed, rebound or renumbered by this addendum.

## 2. Complete supplemental inventory

| Case | Title | Variants | Primary classes |
| --- | --- | ---: | --- |
| `E3RA-R1` | Refresh after existing-only reconnect preserves all four nullable original-detail combinations and verifies the same original | 5 | `REFRESH_SAME_ORIGINAL` ×5 |
| `E3RA-R2` | Refresh refuses changed, unavailable, denied or thrown retained binding without new setup | 15 | `REFRESH_REFUSED_ACCOUNTED` ×15 |
| `E3RA-R3` | Refresh refuses target, Master, Client, currentness and setup failures without fallback | 10 | `REFRESH_REFUSED_ACCOUNTED` ×10 |
| `E3RA-R4` | Refresh rechecks the changed record and joins retirement during a held binding verification | 4 | `REFRESH_REFUSED_ACCOUNTED` ×3, `RETIRED_CLOSED` ×1 |
| `E3RA-R5` | Refresh is single-admission and refuses while retiring or closed | 3 | `REFRESH_SAME_ORIGINAL`, `RETIRED_CLOSED`, `REFRESH_REFUSED_RETIRED` |
| `E3RA-B1` | Retirement after a thrown native Master open leaves target custody indeterminate | 3 | `RETIRED_UNRESOLVED` ×3 |
| `E3RA-B2` | Retirement after a thrown native Client open keeps known Master and unknown Client custody separate | 3 | `RETIRED_UNRESOLVED` ×3 |
| `E3RA-P1` | Retirement denies both provisioner ingress domains and closes the exact provisioner owner | 1 | `RETIRED_CLOSED` |
| `E3RA-P2` | A thrown provisioner denial is not a denial confirmation or a false CLOSED | 2 | `RETIRED_UNRESOLVED` ×2 |
| `E3RA-P3` | Provisioner close pending, throw and confirmation follow the owner-close rules | 3 | `RETIRED_CLOSED`, `RETIRED_UNRESOLVED` ×2 |
| `E3RA-P4` | A provisioner returned after retirement is captured, denied and closed without publication | 3 | `RETIRED_CLOSED`, `RETIRED_UNRESOLVED` ×2 |

## 3. Seven lead objections and their historical v2 resolution

| # | v1 problem | v2 resolution | Primary artifacts |
| ---: | --- | --- | --- |
| 1 | Refresh verification could be any one fresh read; R1.V05 required a fresh setup read | Positive core = record + binding + currentness; setup optional with `FRESH-NULLABLE-READ-NOT-EXERCISED`; mode-specific boundaries conditional | `cases-addendum.md` RA3-H-05, R1/R3; `fixtures.json` `refresh.verification_core`; `inventory.json` `required_observations` |
| 2 | Publication/order inconsistent; settlement before verification; old closes before the action; R4 omitted old-Master confirmation | Action → observations/old close in real-dependency order → replacement publication → settlement; single live publication; replacement only after close Unit + withdrawal Unit; old Master true if closed | `cases-addendum.md` RA3-H-04/06, R1–R5; `fixtures.json` `publication_rule`/`order_rule` |
| 3 | R4/R5 forced `G-REFRESH-CONNECT`/`G-REFRESH-VERIFY`/startup drain | Race gate is the required `G-REFRESH-BINDING`; mode-specific paths conditional; no startup-only gate for refresh | `cases-addendum.md` R4/R5; `fixtures.json` `race_gates`; `inventory.json` `gates` |
| 4 | Provisioner required a simultaneous Master/Client owner | Separate holder/one-owner regression; P1-P3 require existing-only Opened plus Enrolled/authority inspection; P4 needs exact late Opened capture only; every returned owner receives cleanup | `cases-addendum.md` §3; `fixtures.json` `provisioner.scope`/`binding_obligation`; `inventory.json` `provisioner_scope` |
| 5 | B1 optional/required target close ambiguous; B2 throw coverage ambiguous; Master close safety unstated | B1 target close optional/handle-only; B2 Master close required core and safe, true only Master, unknown Client separate; B2.V03 requires actual entry | `cases-addendum.md` B1/B2; `fixtures.json` `thrown_opens`; `inventory.json` `close_diagnostic`/`master_close_outcome` |
| 6 | Thrown `isCurrent()` left entirely UNVERIFIED | Conservative core adjudicated: no true, account, no publication, close returned handle at most once, refusal; new R3.V10 | `cases-addendum.md` RA3-H-08, R3.V10; `fixtures.json` `currentness_outcomes`; `inventory.json` R3.V10 |
| 7 | Project files required a personal execution policy string | Removed from README/coverage/validator; design-only status; no local paths or operational history | `README.md`, `coverage-addendum.md`, `validate.py` |

The full changed-expectation register is in `corrections-v8.md` §9.

## 4. Adjudication record

### 4.1 Refresh: required verification and allowed modes

Requirements do not impose a destructive close-first order. Both a safe refusal before any
destructive close and same-original close-then-revalidate are permitted. A **positive**
refresh, however, must verify the same original with more than a cached repaint:

- fresh canonical RUN read of the same original;
- fresh retained-binding read agreeing on all twelve coordinates;
- `isCurrent() == true` on the Client presented as connected.

Mode A (`REUSE_CURRENT_PUBLICATION`) applies the core to the existing published Client and
adds no acquisition/publication. Mode B (`CLOSE_CONFIRMED_AND_REOPEN_SAME_ORIGINAL`) adds
matching target coordinates, an `OPERATIONAL` Master, a non-null current returned Client and
a single live publication.

A setup read is not mandatory. If entered, company must be non-null and
definition/receipt remain independently nullable; a throw refuses. If it is not entered,
R1.V05 keeps the positive core but records `FRESH-NULLABLE-READ-NOT-EXERCISED` and does not
claim fresh nullable re-read coverage. One unrelated fresh read cannot cover an unentered
binding/native/setup failure; such a boundary is `BOUNDARY-NOT-EXERCISED`.

A refresh may not retire/CLOSED the branch master; retirement and refresh are different
actions (ARCH-18.1). If no real settlement binding exists, the affected variant is
`UNVERIFIED-SETTLEMENT`, not PASS.

### 4.2 Publication: single live publication and action order

`publishClient`/`withdrawClient` return `Unit`; exceptions are uncertainty, not no-effect
proof. A replacement publication of the same original is allowed only after the old Client
close returns `Unit` and `withdrawClient(oldOwner)` returns `Unit`. At settlement exactly
one live publication exists.
Overlapping publications, a second token while the old token is active, duplicate
publication and publication after retirement are forbidden.

The required order is action → fresh observations and any old-owner close in an order
determined only by real dependencies → any replacement publication → settlement → final
presentation. Settlement is never before verification or close. No other order is mandated.
Old-owner closes are action-caused, not arranged by the test before the action. If the old Master is closed before reopening,
`quiesceAndClose() == true` is required; a false/throw/pending old-Master close makes the
refresh non-positive.

### 4.3 Race conditionality

The race gate is `G-REFRESH-BINDING`, the retained-binding read required in every positive
mode. R4 holds it for hint mutation and retirement; R5.V01 holds it for the repeat-refresh
admission test. No refresh variant requires `G-REFRESH-CONNECT`, `G-REFRESH-VERIFY` or a
startup-only drain. If a mode-specific native boundary is not entered, the variant records
`BOUNDARY-NOT-EXERCISED`; a correct reuse mode is not failed for lacking an optional reopen
path, and the unentered boundary is not counted as covered. Retirement observation uses the
actual retirement operation, current-owner closes and the independently awaited
`Deferred<Unit>`.

### 4.4 Provisioner: separate constructible holder

The provisioner family no longer assumes a published Master/Client plus a simultaneous
Provisioner owner. It is a separate holder/one-owner regression whose only required
acquisition is `suspend openProvisioner(originalOnly = true)`, returning
`Opened(provisioner)` or `Unavailable(reason: SelfOwnedInstallationFailureV1)`. No new
company, setup, installation, acknowledgement, enrollment or login is permitted. The exact
provisioner and exact `provisioner.companyAuthority` are captured.

For P1–P3, a positive retained-authority precondition must actually observe `provisioner.inspect()` as
`Enrolled(company, originalAction?, originalGrantRetained)` with the arranged company/action
and grant state. `Unenrolled` is not proof of absence; `FoundingPending` is not permission
to fabricate or resume; `Unavailable` blocks the holder; an inspection throw is uncertainty.
`inspectCompanyAuthority()` and `readOriginalCompanyAndHeadAction()` are recorded as
`Value`/`Unavailable` and never used to choose an ID, generate a key or replace a credential.

If the execution revision exposes no `Opened` owner, the provisioner family is
`UNVERIFIED-PROVISIONER-BOUNDARY`. Missing Enrolled inspection blocks only the P1–P3
precondition, never P4 or returned-owner cleanup; the refresh and thrown-open families remain
exercisable. This is an exact public-fact block, not a universal runtime escape and not a
reason to widen a constructor or synthesize an owner. This scope is distinct from the
existing-only startup coverage in §1 and §2. The separate single holder has no publication
owner: every provisioner row is `publication_expectation=NOT_APPLICABLE` and requires
`PUBLICATION_NOT_APPLICABLE_RECORDED`, never a withdrawal or replacement result.

### 4.5 Thrown opens: required core versus optional diagnostics

`openMaster` throw: the target is `HELD_TRANSFER_UNKNOWN`; transfer can be neither
established nor excluded. No Master handle exists. A target close is an optional handle-only
diagnostic, never required and never native confirmation. B1 remains `RETIRED_UNRESOLVED`.
B1.V03 records whether the optional close was entered; only an actual entry earns the
diagnostic, and `Unit` is not native confirmation.

`connectClient` throw: the exact returned Master is the current native owner and the target
is `TRANSFERRED`. Closing the Master once through `quiesceAndClose()` is required core and
safe: the target was already transferred, the Master is the owner-attributed native
lifetime, and no public fact makes a possible partial Client a reason to leave the Master
open. `true` confirms only that Master. The Client remains `CLIENT_CUSTODY_UNKNOWN`; no
Client close is fabricated. B2 remains `RETIRED_UNRESOLVED` until a documented public
no-partial-Client observation exists.

A throwing Master close is coverage only when the required close is actually entered. An
unentered throw cannot earn throwing-close coverage.

### 4.6 Thrown currentness

A thrown `isCurrent()` never establishes `true`. The returned Client is
`CLIENT_CURRENTNESS_UNKNOWN`; no publication or positive connected claim uses it; its
returned handle is closed at most once; a close throw/pending is unresolved; the refresh is
`REFRESH_REFUSED_ACCOUNTED`; no new setup fallback. The exact exception shape is residual
(`Q-R-CURRENT`), not a reason to leave the required core unverified.

### 4.7 No new setup or authority

Refresh, thrown-open and provisioner cases never create a company, provisioner,
installation, setup definition, acknowledgement, enrollment, login, credential/key or
pending-write recovery. `openProvisioner(originalOnly)` is an existing-owner acquisition,
not a fallback. A missing hook is recorded `REVIEW-IF-ABSENT`/`UNVERIFIED`; no inert probe,
widened constructor or reflection is added.

### 4.8 Presentation admission

`LocalSetupController` is a UI command surface, not native proof or employee authority.
Every mutation rechecks the retained native action; a review ID only rejects stale UI.
`resumePresentation()` is the explicit user presentation-resume action; the test uses that
genuine action, not a setter or private-state injection, to establish the visible/
action-admitted precondition. Automatic reconnect/startup must not unlock private
presentation. `lockPresentation()` locks presentation without cancelling native work or
closing the branch Master. No presentation action grants native authority or an employee
session.

`inspectOriginalCompany()` is existing-only P1 authority/pre-target recovery and never a
creating factory on missing files. Retiring/closed lifecycles refuse `resumePresentation()`
/`inspectOriginalCompany()` or remain locked; the refusal is recorded before refresh or
retirement refusal.

### 4.9 Terminal retirement and conditional outcome withdrawal

A scripted `Unit`/`true` close confirms that exact owner; a throw/false/unknown leaves it
unconfirmed. A held close is a checkpoint: an entered call that must return its scripted
outcome. Pending is never terminal `RETIRED_CLOSED` and never terminal `RETIRED_UNRESOLVED`.
`RETIRED_CLOSED` requires actual all-owner confirmations, transfer accounting or
`NOT_APPLICABLE_NO_TRANSFER`, publication withdrawal/positive absence (or
`PUBLICATION_NOT_APPLICABLE_RECORDED` for a holder with no publication), and normal
independent Deferred completion.

The five v7 `RETIRED_UNRESOLVED` alternates (R4.V04, R5.V02, P1.V01, P3.V01, P4.V01) are
withdrawn. Their scenes script every actual close confirmation and normal Deferred
settlement; none arranges a terminal close/withdrawal failure, second owner or publication
withdrawal. Retaining the alternate would invent a failure or treat a checkpoint as terminal.
Genuine retirement uncertainty remains in the primary unresolved cases B1, B2, P2,
P3.V02/V03 and P4.V02/V03. The eight remaining R3 positive alternates require observed
non-entry and the complete positive common evidence.

## 5. Clause trace

### 5.1 Refresh family

| Clause | Requirement | Cases/variants |
| --- | --- | --- |
| `C9` | All four definition/receipt nullable combinations are valid after native validation | `E3RA-R1` V01–V04; V05 conditional fresh re-read; `E3RA-R3.V09` keeps thrown setup distinct |
| `CONTRACT-REFRESH` | `refreshOriginalStatus(): Unit` is the explicit close-and-verify action; immediate return is not settlement | `E3RA-R1` settlement; `E3RA-R4` held binding; `E3RA-R5` single admission |
| `CONTRACT-PUBLICATION` | publish/withdraw Unit; opaque token; exceptions uncertainty | `E3RA-R1` mode B; `E3RA-R2`–`R4` refusal accounting |
| `CONTRACT-UI` | explicit `resumePresentation()`; automatic reconnect does not unlock; `lockPresentation()` does not cancel native work/close Master; `inspectOriginalCompany()` is existing-only recovery | `E3RA-R1`–`R5` admission precondition; `E3RA-R5.V02/V03` retiring/closed refusal; `E3RA-B1/B2` retired refusal |
| `ARCH-1.14`, `ARCH-4.1` | Recover the same master/identity from durable state; launch checks role/stop/handover before writes | `E3RA-R1` V01–V05; `E3RA-R2` V01–V15; `E3RA-R4` |
| `ARCH-18.1`, `ARCH-18.5` | Screen close is not branch stop; reconnect/recover same authority; preserve pending operations | `E3RA-R1`; `E3RA-R2`; `E3RA-R3`; `E3RA-R4` |
| `ARCH-23` | Same-master restart and mobile reopen recover only the still-active role and report truthfully | `E3RA-R1`; `E3RA-R5.V02/V03` |
| `DOMAIN-2.1` | Canonical ordered identity values | `E3RA-R1`; `E3RA-R2` V01–V12 |
| `ACCEPTANCE-REL-01`, `ACCEPTANCE-REL-07`, `ACCEPTANCE-UX-04` | Local continuity; mobile reopen only its active role; no recurring wizard/cloud lease | `E3RA-R1`; `E3RA-R3`; `E3RA-R5` |
| `ARCH-18.7`, `ACCEPTANCE-REL-06` | Retired/replaced authority does not silently reactivate | `E3RA-R5.V02/V03` |

### 5.2 Thrown-open retirement family

| Clause | Requirement | Cases/variants |
| --- | --- | --- |
| `CONTRACT-THROW` | `openMaster`/`connectClient` may throw; no transfer-status field; no guarantee of created/returned/closed native custody | `E3RA-B1` V01–V03; `E3RA-B2` V01–V03; `E3RA-R3.V03/V04/V08` |
| `CONTRACT-CUSTODY` | target pre-transfer/inert after transfer; Master true confirms only its lifetime; stale target close handle-only | `E3RA-B1`; `E3RA-B2` |
| `CONTRACT-UI` | explicit presentation resume versus automatic-startup privacy; retiring/closed refusal | `E3RA-B1`; `E3RA-B2` |
| `V3-ERRATA-V2-ACCEPTED` | accepted target transfer accounting; `HELD_TRANSFER_UNKNOWN`; no required target close; Master/Client owner rules | `E3RA-B1` V01–V03; `E3RA-B2` V01–V03 |
| `ARCH-18.1`, `ARCH-18.5` | Drain in-flight handlers; recover same authority; preserve unknown work; no automatic replacement | `E3RA-B1`; `E3RA-B2` |
| `DOMAIN-8` | Exclusive local database/runtime ownership; retire/isolate old authority | `E3RA-B1`; `E3RA-B2` |
| `ACCEPTANCE-REL-06`, `ACCEPTANCE-UX-06` | Old authority does not reclaim; unknown outcome preserves original evidence and is not relabelled success | `E3RA-B1`; `E3RA-B2` |

### 5.3 Provisioner family

| Clause | Requirement | Cases/variants |
| --- | --- | --- |
| `CONTRACT-PROV` | `openProvisioner(originalOnly)`; two real ingress-denial operations, each immediate bounded denial only; `close()` suspend Unit and caller-cancellation-independent; throws possible; no substitution declaration | `E3RA-P1`–`P4` |
| `CONTRACT-PROV-HOLDER` | existing-only provisioner owner acquisition without a simultaneous published Master/Client | `E3RA-P1`–`P4` |
| `CONTRACT-PROV-INSPECT` | `Opened`/`Unavailable(reason)`; `inspect()` Unenrolled/FoundingPending/Enrolled/Unavailable; company-authority inspection | `E3RA-P1`–`P4` holder binding |
| `RA3-H-09` | Exact provisioner/companyAuthority correlation; both denial domains; no retry; no no-effect inference; separate holder scope | `E3RA-P1` V01; `E3RA-P2` V01/V02; `E3RA-P3`; `E3RA-P4` |
| `ARCH-18.1`, `ARCH-23` | Drain/preserve the intentional state and report truthful operational states; resolve in-flight work | `E3RA-P2` V01/V02; `E3RA-P4` V02/V03 |
| `ARCH-18.5`, `DOMAIN-8` | Close/retire old authority; preserve unresolved evidence; no replacement | `E3RA-P1`–`P4` |
| `ACCEPTANCE-UX-04` | Healthy provisioned branch continues without recurring setup | `E3RA-P1` |
| `TEST-PLAN-5` | Duplicate/concurrent/failure variants and no partial effects | `E3RA-P2`–`P4` |

### 5.4 Global requirements

`TEST-PLAN-1` evidence states, `TEST-PLAN-2` invariants (single writer, atomicity, no false
success, no destructive fallback), `TEST-PLAN-3` layers/deterministic harness,
`TEST-PLAN-4.3` platform roles, `TEST-PLAN-5` command variants and `TEST-PLAN-16` evidence
format apply to every case. `TECH-4`/`TECH-11` require real-boundary evidence and truthful
unavailable/skipped reporting. `OWNER-MASTER-AUTHORITY` keeps Client UI state and cached
grants non-authoritative. `OWNER-DEVICE-VERIFICATION` keeps unrun/blocked/failed distinct
from PASS. `RA3-H-15` makes terminal close results and checkpoints explicit: a scripted
`Unit`/`true` confirms only that owner, a held close must return its scripted outcome, and a
terminal unresolved outcome is primary-only with exact actual evidence.

## 6. Residual external contract questions

| ID | Question | Frozen consequence |
| --- | --- | --- |
| `Q-B2` | When `connectClient` throws after a known Master, does `master.quiesceAndClose() == true` cover an unreturned partial native Client, or what documented public observation proves that no partial Client exists? | `E3RA-B2` remains `RETIRED_UNRESOLVED`; a CLOSED variant requires a new version |
| `Q-B1` | Is there a documented public retained-target-custody observation after a thrown `openMaster`? | None supplied; B1 keeps `HELD_TRANSFER_UNKNOWN` and optional target close as handle-only |
| `Q-P2` | May retirement report CLOSED after a thrown provisioner denial when `provisioner.close()` returns Unit, or is confirmed denial of both ingress domains a prerequisite? | `E3RA-P2` remains `RETIRED_UNRESOLVED` |
| `Q-P-OPEN` | Does a specific high-level existing-only lifecycle reach `Opened(provisioner)` with `inspect() == Enrolled`, given the declared `Unavailable(reason: SelfOwnedInstallationFailureV1)` refusal? | The refusal shape is declared; if the public holder path yields `Unavailable`/`Unenrolled`/`FoundingPending`, the affected P1–P3 precondition is `UNVERIFIED-PROVISIONER-BOUNDARY`; P4 requires only exact Opened capture and every returned owner still receives retirement cleanup; no constructor is widened |
| `Q-R-SETUP` | Is there a public invalid-content taxonomy for a non-null `LocalOriginalInstallationSetup` beyond the two nullable fields? | Only a thrown setup read is testable; nulls remain valid C9 inputs |
| `Q-R-CURRENT` | What exact exception shape does a throwing `isCurrent()` carry? | Behavior is adjudicated conservatively; only the shape is unknown |

## 7. Static verification register

`validate.py` is the reproducible static validator. It does not import or execute
application code. It checks:

1. the 10 immutable predecessor pins, 7 accepted v2 pins, 7 historical v2 pins and 9 v1
   addendum pins (commit, path, byte count, SHA-256), from the repository object database
   and/or an explicitly supplied input snapshot;
2. strict JSON parsing with duplicate-key rejection for `fixtures.json`,
   `inventory.json` and `predecessor-pins.json`;
3. accepted-main ancestry and the accepted/historical v2 distinction;
4. 11 unique `E3RA-` cases / 52 unique variants and no collision with the predecessor
   effective variant IDs from `inventory-v2.json`;
5. every declared variant count, family count, primary expected-class count and the exact
   eight surviving conditional alternates;
6. every expected class is in the frozen allowed set and every variant is `NOT RUN`;
7. all four nullable combinations plus the changed-combination transition appear in R1;
8. all twelve binding-change positions appear exactly once, plus the three binding
   refusals;
9. the refresh positive core is record + binding + currentness, setup is optional, and
   R1.V05 records the unentered-setup diagnostic;
10. R3 has 10 variants, including the currentness throw, and the eight conditional
    mode-specific variants carry the `BOUNDARY-NOT-EXERCISED` alternate;
11. R4/R5 use `G-REFRESH-BINDING` and do not require startup-only or reopen-only gates;
12. B1 target close is optional; B2 Master close is required core and safe; B2.V03 requires
    actual entry; no thrown-open CLOSED claim;
13. P1–P4 use the separate holder scope and require no simultaneous Master/Client.
    P1–P3 bind Opened plus Enrolled and company-authority inspection before retirement;
    P4 binds exact late Opened without mandatory inspection. Both denial methods,
    denial throws, close Unit/pending/throw, late acquisition, exact owner correlation
    and no false CLOSED remain covered;
14. every `source_refs` entry used by a case exists in `fixtures.json`, and every case ID
    and source ref is mentioned in this coverage file;
15. every case/variant ID appears in `cases-addendum.md` and every variant row there matches
    the machine inventory; every v1 variant ID is carried and only R3.V10 is added;
16. no production-facing method outside the supplied public surface is invented in the
    inventory/fixtures; every machine status is `NOT RUN` and no runtime verdict is
    recorded;
17. predecessor files remain byte-identical to their pins and no output path collides with
    a predecessor path;
18. refresh preconditions use explicit `resumePresentation()`, automatic reconnect does not
    unlock, `lockPresentation()` does not cancel native work/close the Master, and no test
    setter/private-state injection is used; retiring/closed presentation refusal is recorded;
19. project files contain no personal execution policy or local machine path.
20. `artifact-sha256.txt` matches every frozen artifact it lists.

21. the five withdrawn rows (`R4.V04`, `R5.V02`, `P1.V01`, `P3.V01`, `P4.V01`) have no
    alternate, no alternate-only field, no unresolved reason and exactly the CLOSED
    evidence: all actual owner confirmations, normal Deferred, actual transfer accounting or
    `NOT_APPLICABLE_NO_TRANSFER`, and the correct publication disposition;
22. the eight surviving R3 alternates are the only conditional outcomes. Each requires the
    observed boundary/setup non-entry, full positive record/binding/currentness core, actual
    mode, old-owner ledger, single live publication and finite settlement; the alternate does
    not claim the unentered boundary;
23. no active artifact accepts the withdrawn condition, combined owner-close/withdrawal
    token, unresolved reason or presentation profile; a re-added `RETIRED_UNRESOLVED`
    alternate on any withdrawn row fails;
24. owner close and publication disposition are separate: refresh/thrown-open rows record
    exact owner outcomes and withdrawal/absence, while provisioner rows record
    `PUBLICATION_NOT_APPLICABLE_RECORDED` and never a withdrawal result. Contradictory
    confirmed/unconfirmed or CLOSED/unresolved tokens fail.

The actual output is `static-result.txt`. It is a design-file check, not an application,
runtime, native, device or owner result. All runtime cases/variants remain `NOT RUN`.

### 7.1 Negative-control register

Controls are disposable copies under ignored local storage, never candidate edits. Each
copy recomputes `artifact-sha256.txt` so the semantic mutation, not a stale hash, is under
test. The controls are bounded DATA checks, not acceptance evidence. The five controls that
v7 incorrectly accepted are re-run against v8:

| Control | Mutation | Required v8 result |
| --- | --- | --- |
| `alt-pub-bogus` | R4.V04 re-adds an alternate with `alternate_publication_expectation=TOTALLY_BOGUS` | rejected — withdrawn row/unknown publication value |
| `p1-alt-pub-bogus` | P1.V01 re-adds the same bogus alternate publication field | rejected — withdrawn row/unknown publication value |
| `p1-alt-add-denial-throw` | P1.V01 alternate adds `PROVISIONER_DENIAL_ISSUANCE_THROW` beside `…_UNIT` | rejected — withdrawn row/contradictory denial outcomes |
| `p1-alt-add-close-throw` | P1.V01 alternate adds `PROVISIONER_CLOSE_THROW` beside the confirmed close | rejected — withdrawn row/contradictory close outcomes |
| `p1-alt-add-master-closed` | P1.V01 alternate adds `MASTER_CLOSE_TRUE` with no Master handle | rejected — withdrawn row/irrelevant custody token |

Additional controls cover: re-adding any withdrawn `RETIRED_UNRESOLVED` alternate; restoring
`OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED` as a reason/token; restoring the removed
`VIEW-UI-CLEARED-OWNER-OR-WITHDRAWAL-UNCONFIRMED` profile; a CLOSED row carrying
`UNRESOLVED_REASON_RECORDED`; a provisioner row requiring a publication withdrawal; a
positive alternate missing record/binding/currentness/old-owner/settlement/non-entry
evidence; a positive alternate claiming the unentered boundary; a P3.V01 primary claiming a
terminal unresolved close while its checkpoint returns `Unit`; and contradictory
`PROVISIONER_CLOSE_UNIT` plus `PROVISIONER_CLOSE_THROW`. Exact commands, copy hashes and
results are recorded in the ignored completion/provenance; the published register states
only the design-data outcome.

## 8. Platform applicability

| Platform / role | Applicability | Evidence status |
| --- | --- | --- |
| Android phone/tablet master | Shared coordinator behavior applies; foreground service, process death, permission revocation and OEM lifecycle are L6 | NOT RUN (L6 separate) |
| Android phone/tablet client | Same shared refresh/thrown-open/provisioner rules; LAN/native transport is L3 | NOT RUN |
| iPhone/iPad master | Same shared rules; active-app/suspension/force-quit behavior is L6 | NOT RUN (L6 separate) |
| iPhone/iPad client | Same shared rules; LAN/native transport is L3 | NOT RUN |
| Windows master/client | Same shared rules; supervised service/UI split is platform-specific L4/L6 | NOT RUN |
| macOS master/client | Same shared rules; service/Keychain/launchd behavior is platform-specific L4/L6 | NOT RUN |

The controlled-port layer qualifies only the shared coordinator's consumption of public
contracts. It does not prove native authorization, persistence, SDK admission, installed
platform behavior or owner acceptance. All five platforms and all master/client roles
remain required product obligations.

## 9. Exclusions and non-claims

Excluded from this addendum:

- new setup, installation, acknowledgement, enrollment, recovery write, employee login,
  key/credential generation and company/provisioner creation;
- intentional retirement (`requestRetirement(true)`), intentional/administrator stop,
  planned handover, emergency replacement and generic cleanup redesign;
- real Room/SQLite/DAO/storage, migrations, fsync, WAL, crash or key truth (L2);
- real P2pKit, LAN discovery, RPC, central Go/MongoDB/auth services (L3);
- installed application, screenshots, full cashier/kitchen/admin workflows (L4);
- emulator/simulator/physical Android, iPhone/iPad, Windows/macOS runs, OS lifecycle,
  peripherals and owner acceptance (L6);
- business command/authority revocation beyond the supplied lifecycle and provisioning
  declarations;
- native error taxonomy beyond the actual opaque `Unresolved(reason)`/exception
  observations.

No runtime, native, persistence, transport, device or owner PASS is claimed. No production
readiness or publication is claimed.

## 10. Freeze

This directory is the frozen `foundation-existing-only-startup-review-addendum-v8`. The
v1 addendum and every v3/v1/v2/v7 predecessor are unchanged. V7 was not accepted and is
pinned by its 11 file hashes in `reviewed-corrections.json`. Any further contract change
requires a new independently derived version with its own rationale; do not edit this
addendum after integration and do not reactivate the v1 proposal through cross-reference.


## v3 review corrections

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

## 11. Prior review correction coverage (historical layers)

Independent v3 findings F1-F11 are corrected by explicit positive publication/presentation
fields, separate ingress and close/custody results, consistent P1-P3 versus late-P4 rules,
and machine-required observation/settlement fields. R1's nullable combinations describe
preserved pre-state; fresh setup reads and lock diagnostics earn coverage only when entered.
R2 records returned-target disposition. R3 conditional positives require single publication;
V10 accounts the returned Client. R4 records fresh record observations and post-retirement
refusal. B1 optional closes and P1 unavailable probes remain unverified diagnostics.
Actual Deferred state is recorded for every retirement; NORMAL plus all confirmations is
required only for CLOSED. Parent maps/public declarations are exact bounded inputs. Static
validation cannot establish any execution result. All 52 variants remain NOT RUN.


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

V7 was NOT ACCEPTED. It declared five `OWNER_CLOSE_OR_WITHDRAWAL_UNCONFIRMED`
`RETIRED_UNRESOLVED` alternates. Their scenes script every actual close confirmation and
normal independent Deferred settlement; none arranges a terminal throw/false/pending close,
a second current owner or a publication withdrawal. V8 withdraws those five alternates; the
per-row rationale and v7→v8 map are in `corrections-v8.md` §13. The eight positive R3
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

## V8 correction adjudication (normative)

V7 was NOT ACCEPTED for V7-F1–F5. V8 preserves every variant ID and primary expected class.
It withdraws the five unconstructible `RETIRED_UNRESOLVED` conditional alternates, retains
the eight genuine R3 positive non-entry alternates with complete common evidence, removes
the combined owner-close-or-withdrawal token/profile, marks Provisioner publication
`NOT_APPLICABLE`, and rebinds the validator and negative controls. Genuine retirement
uncertainty remains primary-only in B1, B2, P2, P3.V02/V03 and P4.V02/V03. All 52 variants
remain NOT RUN; static semantic controls are bounded design-data checks, not independent
acceptance or runtime evidence. V6 and V7 were not accepted and remain preserved unchanged.
