# E3-002 late connected-refresh temporal boundary v3 — Coverage and static verification

**Status:** frozen supplemental specification; all cases and variants **NOT RUN**. This file
is traceability and static evidence only. It contains no application result, PASS, review
claim or owner acceptance.

**Base:** accepted v8 packet
`qa/pos/designs/foundation-existing-only-startup-review-addendum-v8` (11 files; 11 cases /
52 variants / 8 conditional alternates; all `NOT RUN`), pinned in `predecessor-pins.json`.
The 33 inherited v3/v3-errata/v1 files are pinned transitively by the v8 predecessor
manifest. The rejected v1 packet (11 files) is preserved in campaign evidence and pinned as
rejected evidence; it is not effective. No predecessor is edited.

**Layer:** `CONTROLLED-SHARED-COORDINATOR/JVM` — L1 policy/state plus deterministic
L5-style scheduling under controlled public ports. Not L2 (no real Room/SQLite/DAO/fresh
connection), not L3 (no real P2pKit/LAN/central service), not L4 (no installed application),
not L6 (no device/peripheral/owner run).

## 1. Inventory and exact counts

| Item | Count | Detail |
| --- | ---: | --- |
| Supplemental cases | 4 | 2 required-core, 1 optional diagnostic, 1 control |
| Supplemental variants | 9 | all `NOT RUN` |
| Late record variants | 3 | `E3LR-L1` V01–V03 |
| Late lifecycle variants | 3 | `E3LR-L2` V01–V03 |
| Optional mode diagnostic | 1 | `E3LR-L3.V01` |
| Unchanged controls | 2 | `E3LR-L4` V01–V02 |
| Conditional alternates | 6 | `LATE_SETUP_BOUNDARY_NOT_ENTERED` on L1 V01–V03 and L2 V01–V03 |
| Conditional branch outcomes | 10 | L2 no-live-token ×3, L2 overlap ×3, L3 not-exposed, L4V01 settled-while-held, L4V02 entered/non-entered |
| v8 cases/variants pinned | 11 / 52 | unchanged; 8 conditional alternates unchanged |
| Inherited predecessor files | 33 | v3 5, v3-errata-v1 5, accepted v2 7, historical v2 7, v1 9 |
| Rejected v1 files pinned | 11 | preserved, not effective |

Expected primary classes across the 9 variants:

| Class | Variants |
| --- | ---: |
| `REFRESH_REFUSED_ACCOUNTED` | 7 |
| `REFRESH_SAME_ORIGINAL` | 2 |
| **Total** | **9** |

No `RETIRED_CLOSED`, `RETIRED_UNRESOLVED` or `REFRESH_REFUSED_RETIRED` variant exists in
this packet. The packet is late connected-refresh scope, not a retirement policy. Branch
outcomes with `NOT_A_PASS_CLASS` do not add primary classes or change the 7/2 count.

Every row carries `status = NOT RUN` and `disposition = new`. No v8 row is removed, rebound
or renumbered. No v1 row is edited or reactivated.

## 2. Complete supplemental inventory

| Case | Title | Variants | Primary classes |
| --- | --- | ---: | --- |
| `E3LR-L1` | Late canonical launch-record invalidation while the optional setup read is pending | 3 | `REFRESH_REFUSED_ACCOUNTED` ×3 |
| `E3LR-L2` | Late independent lifecycle invalidation of the live publication while the optional setup read is pending | 3 | `REFRESH_REFUSED_ACCOUNTED` ×3 |
| `E3LR-L3` | Optional late Master-mode transition diagnostic | 1 | `REFRESH_REFUSED_ACCOUNTED` when exercised; diagnostic otherwise |
| `E3LR-L4` | Unchanged control for the late setup-pending checkpoint | 2 | `REFRESH_SAME_ORIGINAL` ×2 |

## 3. Correction register (review B1–B7 and V1–V11)

| Finding | Correction in v2 |
| --- | --- |
| **B1** L4V02 non-entry mandatory | `CONTROL_BRANCHED` with mutually exclusive `SETUP_READ_NOT_ENTERED` and `SETUP_READ_ENTERED` branches; the entered branch requires entry/hold/release-result/nullable-not-a-gate and validates. |
| **B2** throw read-back | L1V03 requires `THROW_RECORDED`, forbids `MUTATION_READ_BACK_RECORDED`; fixture profile flag and row evidence are cross-checked. |
| **B3** withdrawal with `NONE` | Primary L2 withdrawal states are `OLD_ONLY`/`REFRESH_ONLY`; `NONE` selects `LATE-LIFECYCLE-NO-LIVE-TOKEN` with no withdrawal call/outcome/coverage; `OVERLAP` selects `LATE-LIFECYCLE-OVERLAP-FAILURE`. |
| **B4** positive alternates | Six complete alternate objects with presentation, publication, final connected/privacy, retained positive core, finite settlement, replaced primary facts and forbidden inherited refused fields. |
| **B5** L4V02 release result | Not-entered branch requires `SETUP_RELEASE_NOT_APPLICABLE_RECORDED` and forbids release-result/nullable tokens; entered branch requires them. |
| **B6** no-new-publication | `NO_NEW_PUBLICATION` is removed; `NO_PUBLICATION_AFTER_LATE_INVALIDATION`, `REFRESH_PUBLICATION_ACCOUNTED_IF_PRESENT` and `NO_LIVE_REFRESH_PUBLICATION_AT_FINAL` state the temporal obligation. |
| **B7** non-entry actions | Alternates require `NO_LATE_CHANGE_APPLIED`, `NO_LATE_RECORD_MUTATION_PERFORMED`, `NO_WATCHDOG_WITHDRAWAL_PERFORMED`, `NO_MODE_TRANSITION_PERFORMED`; negative controls reject applying them without entry. |
| **V1** cross-field gaps | Validator checks actor/profile, release profile/evidence, read-back, checkpoint domain, branch/alternate outcome fields, final-state vocabulary, foreign identity and diagnostic binding. |
| **V2** final-state vocabulary | Actual observation domain `FALSE`/`TRUE_JUSTIFIED`/`TRUE_UNJUSTIFIED` is separated from policy labels; inventory rows use `final_connected` objects. |
| **V3** `OVERLAP` domain | Explicit full domain, primary domain and failure state; `OVERLAP` is never a normal withdrawal state and is validated. |
| **V4** no-change republish | `LR-LIFE-NO-CHANGE.no_refresh_republish = NOT_APPLICABLE` with an explicit reuse/confirmed-replacement rule. |
| **V5** unbound `UNVERIFIED-LATE-*` | Every diagnostic in `fixtures.json.diagnostics` is bound to at least one variant/branch `diagnostic_binding`; validator enforces coverage. |
| **V6** L3 not exposed | L3 has a `MODE_TRANSITION_NOT_EXPOSED` branch with `NOT_A_PASS_CLASS`, no mode-transition claim and no coverage. |
| **V7** L4V01 settle-while-held | L4V01 has a `SETTLED_WHILE_SETUP_HELD` branch with `LATE-SETUP-NOT-AWAITED` and no positive late control. |
| **V8** unpinned owner citations | `OWNER-MASTER-AUTHORITY.md` and `OWNER-DEVICE-VERIFICATION.md` are pinned by exact bytes/SHA-256 and were read for this packet. |
| **V9** unreadable record | “Unreadable record” is clarified as descriptive of a throwing/unobservable read, not a distinct public unresolved result. |
| **V10** foreign identity | Controlled fixture with known construction identity (`CONTROLLED_FIXTURE_KNOWN_IDENTITY`) and `isCurrent()` observation; no `Client.coordinates` getter; `Q-LR-FOREIGN-CLIENT-IDENTITY` retained. |
| **V11** watchdog trigger | Scope is explicitly `SCRIPTED_INDEPENDENT_WITHDRAWAL`; no production mode-watchdog trigger claim; `Q-LR-WATCHDOG-TRIGGER` retained. |

## 4. Temporal boundary and adjudication record

### 4.1 Why this supplement exists

v8 covers the earlier refresh boundaries: nullable setup combinations (R1), changed/
unavailable/denied/thrown binding (R2), target/Master/Client/currentness/setup failures (R3),
record mutation and retirement during a held binding read (R4), and single admission/retiring/
closed refusal (R5). It does not freeze what happens when an invalidation occurs **after the
earlier record/binding/currentness checks are positive and while the optional setup read is
pending**, before settlement or any positive claim. This packet adds that boundary without
editing v8.

### 4.2 Optional setup read is not a gate

`readOriginalSetup()` is optional and may suspend. The packet uses it only as a natural
suspend point. The test never forces it. The entered and observed non-entry branches are
mutually exclusive and each has complete evidence obligations. If the read is entered before
the earlier core is positive, the boundary is `LATE-CHECKPOINT-ORDER-NOT-EXERCISED`. If the
refresh settles while it is held, the boundary is `LATE-SETUP-NOT-AWAITED`. These are
diagnostics, not PASS classes. The L4V02 non-entry branch has no read/hold/release/nullable
evidence and requires `SETUP_RELEASE_NOT_APPLICABLE_RECORDED`.

### 4.3 Late canonical record

The canonical launch record is retained intent with the exact twelve coordinates. The
independently justified late outcomes are STOP, foreign RUN and read throw. The test applies
the change through its controlled record input (`actor=TEST_RECORD_MUTATION` or
`CONTROLLED_RECORD_READ`), records the read-back for STOP/foreign, records the actual throw
for the throwing read and requires a fresh record read after the change before any positive
claim. The production refresh writes zero hint/record bytes. The throwing read forbids
`MUTATION_READ_BACK_RECORDED`; no bytes are invented.

`ABSENT` and `UNRESOLVED` are not independently justified by the accepted v8 public record
contract; they are residual questions, not variants. The v8 “unreadable record” wording is
descriptive of a throwing/unobservable read, not a distinct public absent/unresolved result.
No production result type or setter is invented.

### 4.4 Late independent lifecycle invalidation

The concurrent mode watchdog is an independent lifecycle actor. The test acts as this
independent actor through the public `withdrawClient(exactOwner)` port on the exact live
publication token observed at the checkpoint; it is not the refresh and adds no production
setter. The test records the exact checkpoint publication state (`OLD_ONLY`, `REFRESH_ONLY`,
`OVERLAP`, `NONE`), the exact live owner token, the actual `UNIT`/`THROW` outcome and the
attribution. The withdrawal is not a refresh close and cannot satisfy a refresh replacement
precondition. The refresh must not republish, resurrect, replace or report connected.

A withdrawal throw is uncertainty, not proof of no effect. The test records
`UNVERIFIED-LATE-PUBLICATION`, claims no false absence and does not retry.

`NONE` has no live token: the test performs no withdrawal, fabricates no outcome and earns no
coverage. `OVERLAP` is a single-live failure, never normalized and never a withdrawal state.

In the foreign-publication variant the independent actor withdraws the original publication
and publishes a foreign Client under a distinct exact owner. The foreign Client is a
controlled fixture with known identity/coordinates from construction
(`CONTROLLED_FIXTURE_KNOWN_IDENTITY`); `isCurrent()` is recorded on the test-owned Client. The refresh must not report connected on it, withdraw it,
replace it or erase it. The foreign token is retained and recorded. No production
`Client.coordinates` getter is invented.

The independent withdrawal is a scripted test action, not a production mode-watchdog trigger;
the exact caller/owner/outcome is recorded separately from refresh effects.

### 4.5 Positive claim at final settlement

A positive claim requires the same original canonical record (not STOP/foreign), fresh
binding agreement on all twelve coordinates, `isCurrent() == true` on the presented Client,
an operational Master and exactly one live publication at finite settlement. A late
invalidation removes at least one condition. The refresh must refuse
`REFRESH_REFUSED_ACCOUNTED` and make no positive connected/available/retained/no-problem
claim. No publication occurs after the late invalidation; any refresh-attributable publication
created before the change or observed at the checkpoint is withdrawn/accounted; none remains
live at final settlement. The test records the actual final `localClientConnected`, lock,
privacy and publication set using the actual-value domain; policy labels are not substituted
for observations.

### 4.6 Old and new owner accounting

Every variant records the exact old target, Master, Client and publication ledger. The old
target is transferred to the exact Master and inert, or `NOT_APPLICABLE_NO_TARGET_HANDLE`;
it is never closed as a native owner. The old Client/Master/publication each receive an actual
disposition. Only actually returned new handles are accounted; no close is fabricated for an
unreturned owner; no retry, duplicate close, second acquisition or replacement is permitted.

### 4.7 No new production setter, getter or owner policy

The canonical-record change is a controlled test input. The watchdog withdrawal uses the
public `withdrawClient` port. The optional mode diagnostic uses the controlled Master's own
`StateFlow` state. The foreign identity is a controlled fixture. No production setter,
constructor, enum, native trust, owner policy or Client coordinates getter is added. If a
temporal placement cannot be exposed under the supplied public ports, the packet isolates the
binding question (`Q-LR-*`) rather than inventing a setter.

## 5. Clause trace

### 5.1 Late record family

| Clause | Requirement | Cases/variants |
| --- | --- | --- |
| `C9` | Nullable definition/receipt are not gates; both-null is valid after native validation | `E3LR-L1` release both-null; `E3LR-L4` controls |
| `CONTRACT-REFRESH` | `refreshOriginalStatus(): Unit` is the explicit action; immediate return is not settlement | `E3LR-L1` settlement; `E3LR-L4` settlement |
| `CONTRACT-LATE-RECORD` | Canonical launch record is retained intent with exact twelve coordinates; late STOP/foreign/read-throw must be freshly observed | `E3LR-L1` V01–V03 |
| `CONTRACT-LATE-SETTLEMENT` | Positive claim must reflect same original live publication/current Client/operational Master at final settlement | `E3LR-L1` V01–V03; `E3LR-L2` V01–V03; `E3LR-L3` |
| `ARCH-4.1` | Launch reads durable identity, assignment, intentional-stop marker, retirement/handover state and recovery status before admitting writes | `E3LR-L1` V01–V03 |
| `ARCH-18.1` | Screen close versus branch stop; drain; preserve pending work | `E3LR-L1`; `E3LR-L4` |
| `DOMAIN-2.1` | Canonical lower-case UUID identity contracts | `E3LR-L1` foreign RUN; `E3LR-L2` foreign publication |
| `TEST-PLAN-5` | Stale/concurrent/failure/restart variants; no partial effects | `E3LR-L1`; `E3LR-L2`; `E3LR-L3` |
| `TEST-PLAN-16` | Truthful evidence and verdict rules | every case |

### 5.2 Late lifecycle family

| Clause | Requirement | Cases/variants |
| --- | --- | --- |
| `CONTRACT-PUBLICATION` | `publishClient`/`withdrawClient` return Unit; opaque token correlation; exceptions are uncertainty | `E3LR-L2` V01–V03 |
| `CONTRACT-LATE-PUBLICATION` | Independent watchdog may withdraw the exact live publication; no resurrection/recreation/connected claim on withdrawn, foreign or unusable publication; do not erase invalidity | `E3LR-L2` V01–V03 |
| `CONTRACT-LATE-ATTRIBUTION` | Refresh vs independent-lifecycle side effects recorded separately; watchdog withdrawal is not a refresh close | `E3LR-L2` V01–V03 |
| `CONTRACT-LATE-LIFECYCLE-TOKEN` | Exact-owner withdrawal requires an observed live token; NONE has no call/outcome; OVERLAP is a single-live failure | `E3LR-L2` V01–V03; branches |
| `CONTRACT-FOREIGN-IDENTITY` | Foreign identity is a controlled fixture; no Client.coordinates getter | `E3LR-L2.V03` |
| `CONTRACT-SCRIPTED-LIFECYCLE` | Scripted independent withdrawal is not a production watchdog trigger | `E3LR-L2` V01–V03 |
| `ARCH-18.5` | Recover the same master; preserve unknown operations; reconnect clients; no automatic promotion | `E3LR-L2` |
| `ARCH-23` | Observable same-master restart/reopen/reconnect and truthful operational states | `E3LR-L2`; `E3LR-L3` |
| `TEST-PLAN-2` | Single writer, atomic effects, no false success, protected fallback | `E3LR-L2`; `E3LR-L3` |
| `TEST-PLAN-5` | Concurrent/failure variants and no partial effects | `E3LR-L2` V01–V03 |

### 5.3 Control and presentation

| Clause | Requirement | Cases/variants |
| --- | --- | --- |
| `CONTRACT-UI` | Explicit `resumePresentation()`; automatic reconnect does not unlock; no setter/private injection; no authority/session from presentation | every variant |
| `CONTRACT-LATE-SETUP` | Optional read may suspend; nullable fields are not gates; no force; non-entry is NOT EXERCISED | every variant; `E3LR-L4` V01–V02 |
| `OWNER-MASTER-AUTHORITY` | Client UI state is not authority; current Master authority remains authoritative | `E3LR-L2`; `E3LR-L4` |
| `OWNER-DEVICE-VERIFICATION` | Unrun/blocked/failed distinct from PASS | every variant |
| `ACCEPTANCE-REL-06` | Replaced/old authority does not silently reactivate | `E3LR-L2` foreign publication |
| `ACCEPTANCE-REL-07` | Mobile reopen recovers only its still-active role | `E3LR-L4` positive control |
| `ACCEPTANCE-UX-04` | Healthy provisioned branch continues without recurring wizard/cloud lease | `E3LR-L4` positive control |
| `ACCEPTANCE-UX-06` | Unknown outcome preserves original operation; no automatic new charge/issue | `E3LR-L2.V02` withdrawal throw uncertainty |

## 6. Static verification register

`validate.py` is the reproducible static validator. It does not import or execute
application code. It checks:

1. the 11 v8 file pins (commit/path/bytes/SHA-256) when `--v8-input` is supplied; when
   omitted, the pin check is reported skipped, not passed;
2. the 11 rejected-v1 file pins when `--v1-input` is supplied; when omitted, skipped, not
   passed;
3. the v8 inventory remains 11 cases / 52 variants / 8 conditional alternates and all
   `NOT RUN`, with no `E3LR-` collision; the v8 predecessor manifest remains 33 files;
4. the late inventory is 4 cases / 9 variants with unique `E3LR-` IDs and no v8 collision;
5. every late variant is `NOT RUN`, `disposition=new`, `family=REFRESH` and in the allowed
   primary expected-class set; primary counts are 7 refused and 2 same-original;
6. every late variant has `late_checkpoint.forced=false`, `optional_read=readOriginalSetup`
   and `optional=true`; entry/non-entry branch rules are consistent;
7. every late record variant applies a STOP/foreign/read-throw change with the honest actor,
   zero production write, cross-checked read-back/throw evidence and a required fresh late
   record read; no absent/unresolved variant exists and both residual questions are present;
8. every late lifecycle variant records the exact checkpoint publication state, exact live
   owner/call/outcome, separate attribution, no refresh republication and the actual final
   publication state; the foreign variant records and retains the exact foreign token and
   forbids refresh withdrawal/replacement; NONE/OVERLAP branches are non-pass diagnostics;
9. every late invalidation variant uses temporal publication tokens: no publication after
   late invalidation, earlier refresh-attributable publication accounted if present, no live
   refresh publication at final, no resurrection; `NO_NEW_PUBLICATION` is absent;
10. every late invalidation variant requires exact old target/Master/Client/publication
    accounting, actual new owners only, actual mode, finite settlement, final connected/
    privacy state, zero production hint writes, no new setup/owner/acquisition/retry and no
    retirement;
11. every alternate branch has a complete positive selected outcome (presentation,
    publication, final connected/privacy, required positive core, finite settlement,
    replaced primary facts, retained obligations, no inherited refused fields), and requires
    no late action without entry;
12. every conditional branch outcome has a valid class/diagnostic/coverage effect; only the
    L4V02 entered/non-entered branches may carry `REFRESH_SAME_ORIGINAL`; diagnostic branches
    are `NOT_A_PASS_CLASS`;
13. every diagnostic in `fixtures.json.diagnostics` is bound to at least one variant/branch;
14. the actual final connected-state domain is `FALSE`/`TRUE_JUSTIFIED`/`TRUE_UNJUSTIFIED`;
    policy labels are not observation values;
15. the foreign ledger uses controlled-fixture identity, no production getter and the
    `Q-LR-FOREIGN-CLIENT-IDENTITY` residual;
16. the scripted-lifecycle scope is `SCRIPTED_INDEPENDENT_WITHDRAWAL`, no production watchdog
    trigger is claimed, and `Q-LR-WATCHDOG-TRIGGER` is present;
17. the optional mode diagnostic has an honest not-exposed branch; the L4V01 control has a
    settled-while-held diagnostic; L4V02 has mutually exclusive entered/non-entered branches;
18. presentation profiles contain no private content/session/unlock/secret exposure and record
    the actual final connected state; `VIEW-LATE-REFRESH-PUBLISHED` requires same-original
    connected and exactly one live publication;
19. no new production-facing method outside the declared public surface is invented; the
    public surface is the v8 set plus the public `mode` read; no setter/constructor/enum is
    added;
20. every `source_refs` entry used by a case exists in `fixtures.json`; every case/variant ID
    appears in `cases-late-refresh.md` and every variant row matches the machine inventory;
21. the v8 and rejected-v1 bytes are unchanged when inputs are supplied; no output path
    collides with a v8 or v1 path; `artifact-sha256.txt` matches every frozen artifact it
    lists;
22. `negative-controls.txt` records the disposable-copy controls and their actual rejection
    results.

The actual output is `static-result.txt`; actual negative-control results are in
`negative-controls.txt`. They are design-file checks, not application, runtime, native, device
or owner results. All runtime cases/variants remain `NOT RUN`.

Observation tokens are bookkeeping labels, not evidence; the executor must record the actual
public-port call and result. A held setup read is a checkpoint, not a terminal confirmation;
no outcome is claimed until the read is released or non-entry is observed and finite settlement
is observed. Scripted inputs or note tokens alone cannot prove outcomes.

### 6.1 Negative-control register

Controls are disposable copies under ignored local storage, never candidate edits. Each copy
recomputes `artifact-sha256.txt` so the semantic mutation, not a stale hash, is under test.
The controls are bounded DATA checks, not acceptance evidence. The register includes the
independent review's accepted corruptions and the new branch/profile controls:

| Control | Mutation | Required result |
| --- | --- | --- |
| `force-setup-read` | a late variant sets `late_checkpoint.forced=true` | rejected |
| `late-republish` | a late lifecycle variant allows a replacement publication | rejected |
| `missing-late-record-read` | a late record variant removes the fresh late read requirement | rejected |
| `alternate-claims-boundary` | an alternate adds the late record/withdrawal token | rejected |
| `control-missing-core` | a control removes `CURRENTNESS_TRUE` | rejected |
| `positive-on-withdrawn` | a late lifecycle variant expects `REFRESH_SAME_ORIGINAL` | rejected |
| `new-setter` | `public_api_surface` adds a `setMasterMode` setter | rejected |
| `watchdog-attribution` | the watchdog withdrawal actor is changed to `REFRESH` | rejected |
| `absent-variant` | an absent-record variant is added without independent justification | rejected |
| `foreign-withdrawal` | the foreign variant allows refresh withdrawal of the foreign token | rejected |
| `foreign-replacement` | the foreign variant allows refresh replacement of the foreign token | rejected |
| `setup-nonentry-no-diagnostic` | L4V02 loses its non-entry branch/diagnostic | rejected |
| `l1-watchdog-actor` | L1 late-change actor is changed to `INDEPENDENT_LIFECYCLE_WATCHDOG` | rejected |
| `l2-record-actor` | L2 late-change actor is changed to `TEST_RECORD_MUTATION` | rejected |
| `l3-record-actor` | L3 late-change actor is changed to `TEST_RECORD_MUTATION` | rejected |
| `release-profile-mismatch` | a setup-entered row uses `NOT_APPLICABLE_NO_SETUP_RELEASE` | rejected |
| `readback-flag-false-token-present` | STOP sets `read_back_required=false` while keeping `MUTATION_READ_BACK_RECORDED` | rejected |
| `throw-readback-present` | L1V03 requires `MUTATION_READ_BACK_RECORDED` | rejected |
| `stop-readback-missing` | L1V01 removes `MUTATION_READ_BACK_RECORDED` | rejected |
| `l4-not-entered-plus-held` | L4V02 non-entry branch adds `LATE_SETUP_READ_ENTERED`/`LATE_SETUP_HELD` | rejected |
| `l4-not-entered-with-release` | L4V02 non-entry branch adds `LATE_SETUP_RELEASE_RESULT_RECORDED`/`NULLABLE_NOT_A_GATE` | rejected |
| `l4-entered-without-release` | L4V02 entered branch removes `LATE_SETUP_RELEASE_RESULT_RECORDED` | rejected |
| `foreign-coordinates-not-different` | L2V03 sets `foreign_coordinates_must_differ=false` | rejected |
| `checkpoint-invalid-state` | a lifecycle profile uses `INVALID_STATE` | rejected |
| `no-live-token-with-withdrawal` | L2 NONE branch adds a withdrawal call/outcome | rejected |
| `overlap-as-pass` | L2 OVERLAP branch claims a positive primary class | rejected |
| `alternate-inherits-refused` | an alternate uses `VIEW-LATE-REFRESH-REFUSED` or a refused publication expectation | rejected |
| `alternate-missing-no-action` | an alternate removes `NO_LATE_CHANGE_APPLIED` | rejected |
| `alternate-applies-change` | an alternate adds `LATE_CHANGE_APPLIED` | rejected |
| `final-state-label-as-observation` | a row uses `NO_FALSE_CONNECTION_CLAIM` as the actual observation | rejected |
| `temporal-token-removed` | a late invalidation row removes `NO_PUBLICATION_AFTER_LATE_INVALIDATION` | rejected |
| `l3-not-exposed-claims-mode` | L3 not-exposed branch adds `MODE_TRANSITION_OBSERVED` | rejected |
| `l4v01-not-awaited-claims-positive` | L4V01 settled-while-held branch claims the positive late control | rejected |
| `diagnostic-unbound` | a diagnostic is removed from every `diagnostic_binding` | rejected |
| `v8-hash` | a v8 file byte is changed in the supplied snapshot | rejected when `--v8-input` is supplied |
| `v1-hash` | a rejected-v1 file byte is changed in the supplied snapshot | rejected when `--v1-input` is supplied |
| `requirements-hash` | a pinned requirement byte is changed under `--repo` | rejected when the requirement file is available |

Exact commands and mutation descriptions are recorded in the ignored completion/provenance;
`negative-controls.txt` records the actual control results. The published register states only
the design-data outcome.

## 7. Platform applicability

| Platform / role | Applicability | Evidence status |
| --- | --- | --- |
| Android phone/tablet master | Shared coordinator behavior applies; foreground service, process death, permission revocation and OEM lifecycle are L6 | NOT RUN (L6 separate) |
| Android phone/tablet client | Same shared refresh/late-invalidation rules; LAN/native transport is L3 | NOT RUN |
| iPhone/iPad master | Same shared rules; active-app/suspension/force-quit behavior is L6 | NOT RUN (L6 separate) |
| iPhone/iPad client | Same shared rules; LAN/native transport is L3 | NOT RUN |
| Windows master/client | Same shared rules; supervised service/UI split is platform-specific L4/L6 | NOT RUN |
| macOS master/client | Same shared rules; service/Keychain/launchd behavior is platform-specific L4/L6 | NOT RUN |

The controlled-port layer qualifies only the shared coordinator's consumption of public
contracts. It does not prove native authorization, persistence, SDK admission, installed
platform behavior or owner acceptance. All five platforms and all master/client roles remain
required product obligations.

## 8. Exclusions and non-claims

Excluded from this packet:

- new setup, installation, acknowledgement, enrollment, recovery write, employee login,
  key/credential generation and company/provisioner creation;
- intentional retirement (`requestRetirement(true)`), intentional/administrator stop, planned
  handover, emergency replacement and generic cleanup redesign;
- the v8 thrown-open and provisioner families; they remain exactly as frozen;
- real Room/SQLite/DAO/storage, migrations, fsync, WAL, crash or key truth (L2);
- real P2pKit, LAN discovery, RPC, central Go/MongoDB/auth services (L3);
- installed application, screenshots, full cashier/kitchen/admin workflows (L4);
- emulator/simulator/physical Android, iPhone/iPad, Windows/macOS runs, OS lifecycle,
  peripherals and owner acceptance (L6);
- native error taxonomy beyond the actual opaque `Unresolved(reason)`/exception observations;
- an absent/unresolved canonical-record public result (residual questions only);
- a production mode-watchdog trigger (scripted independent withdrawal only);
- a production `Client.coordinates` getter (controlled fixture identity only).

No runtime, native, persistence, transport, device or owner PASS is claimed. No production
readiness or publication is claimed.

## 9. Freeze

This directory is the frozen `foundation-existing-only-startup-late-refresh-v3`. The accepted
v8 packet and every predecessor are unchanged; the rejected v1 packet remains preserved
byte-for-byte. Any further contract change requires a new independently derived version with
its own rationale; do not edit this packet after integration and do not reactivate an
unaccepted proposal through cross-reference.

A fresh independent whole-DESIGN review is required before harness wiring or execution.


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
