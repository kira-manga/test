# E3-002 existing-only automatic startup — controlled qualification

## Current late-refresh-v3 qualification and review correction

The earlier sections below preserve the supplemental-v8 qualification history. The current
production source revision is `65074b019b2760ab98573d2ae81246df9406099f` against
accepted main `c4bc0504f4beee86bd8295e11b3d4dc7d594bc32`. Its focused run is **218 methods /
13 classes / 0 failures / 0 errors / 0 skips**; its full gateway run is **1,253 methods /
143 suites / 0 failures / 0 errors / 0 skips**. The subsequent test/document correction was rerun on the same production source: **1,253
methods / 143 suites / 0 failures / 0 errors / 0 skips**, including **218 methods / 13
focused classes**, **168 startup / 52 supplemental / 9 late outcomes PASS**. JVM test
compilation and `jvmTest` executed. No production or frozen packet byte changed. The new
assertions passed, including the lock/phase refusal and setup-boundary sequence checks.
Independent correction review at `f43e3918c295e5c49d15a85cd57a1f20d4d8c3aa` accepted
the bounded test/document delta and production/packet continuity. Its small follow-up
strengthens the analogous R5 resume assertion and clarifies repeat-run labels. A new
full gateway run of this follow-up passed **1,253 methods / 143 suites / 0 failures /
0 errors / 0 skips**, including **218 methods / 13 focused classes** and **168 startup /
52 supplemental (45 primary + 7 alternates) / 9 late outcomes PASS**. Test compilation
and `jvmTest` executed. The run started at `f43e3918` with the exact one-test/two-document
working diff recorded; it is not a clean run of the subsequent commit. The committed
test file matches the executed bytes; only result documentation was updated afterward.
The R5 retiring-resume lock/phase/no-new-job checks passed. Apple compilation and fresh
independent review of this follow-up remain outstanding.

Late packet: `qa/pos/designs/foundation-existing-only-startup-late-refresh-v3/`, 11 files /
478,248 bytes, canonical manifest
`2258d5eb53c92415eb2a58bb1625d677d851a43073bccc2cd9018cfcf31a49a6`.
It adds 4 cases / 9 variants; the two new classes are `LateRefreshV3QualificationTest`
(4 methods) and `LateRefreshV3FixtureIntegrityTest` (3 methods). Frozen packet bytes and
statuses remain unchanged.

| Late variant | Selected outcome at the production baseline |
| --- | --- |
| L1.V01 STOP | PRIMARY / REFRESH_REFUSED_ACCOUNTED |
| L1.V02 foreign RUN | PRIMARY / REFRESH_REFUSED_ACCOUNTED |
| L1.V03 read throw | PRIMARY / REFRESH_REFUSED_ACCOUNTED; no invented read-back |
| L2.V01 exact-owner withdrawal Unit | PRIMARY / REFRESH_REFUSED_ACCOUNTED |
| L2.V02 withdrawal throw | PRIMARY / REFRESH_REFUSED_ACCOUNTED; UNVERIFIED-LATE-PUBLICATION |
| L2.V03 foreign publication | PRIMARY / REFRESH_REFUSED_ACCOUNTED; foreign publication retained |
| L3.V01 late mode policy-held | PRIMARY / REFRESH_REFUSED_ACCOUNTED |
| L4.V01 unchanged setup held | PRIMARY / REFRESH_SAME_ORIGINAL |
| L4.V02 unchanged actual entry | BRANCH_SETUP_READ_ENTERED / REFRESH_SAME_ORIGINAL |

All 168 startup, 52 supplemental and 9 selected late outcomes passed at that baseline.
Six positive non-entry alternates (L1.V01–V03, L2.V01–V03) remain unexercised. Nine
branch outcomes remain unexercised: NONE/OVERLAP for each L2 variant, L3 mode-not-exposed,
L4.V01 settled-while-held, and L4.V02 setup-read-not-entered. The optional read is never
forced. L2.V02 earns no confirmed-withdrawal/absence coverage. Supplemental qualification
records 14 conditional/optional gaps: seven boundary non-entry, five R1 lock-not-exercised,
B1.V03 target-close non-entry and P1 issuance probe unverified.

The independent review accepted bounded source/JVM behavior and required two assertion
corrections: retiring/closed resume must actually preserve lock/phase, and fixture integrity
must check the frozen L4.V02 non-entry publication and observation rules. The harness now
asserts those requirements; this does not execute the unselected non-entry runtime branch.
Positive final record/currentness/mode observations must occur after the observed setup gate.
The original run evidence remains unchanged. The eight-file phase-1/late source manifest
covers that increment only. Its `39394469..65074b01` reconciliation diff includes accepted
main changes and is not the PR-authored diff; the actual PR base is `c4bc0504`.

Apple target compilation of the changed common coordinator remains **NOT RUN** and is a
required development/merge check. Bounded source/JVM acceptance does not establish whole-card
Development Complete. Native, persistence, device, trust and owner acceptance remain separate;
P1 is unchanged. Use the current [verification instructions](../../verification/foundation-existing-only-startup/README.md)
and [rerun template](../../verification/foundation-existing-only-startup/REPORT-TEMPLATE.md).

## Earlier supplemental-v8 qualification record

**Status:** controlled shared coordinator/record qualification executed against the accepted
v3-errata-v2 custody design and the independently accepted supplemental-v8 contract. The
effective startup inventory **41 cases / 168 variants / 35 templates** and the supplemental
inventory **11 cases / 52 variants** both execute against the real coordinator. Final
qualification: **168/168 startup variants PASS** and **52/52 supplemental variants PASS**,
with 0 required FAIL, 0 required UNVERIFIED and 0 PARTIAL. Optional conditional diagnostics
remain separately recorded and are not counted as passing coverage. This is not a whole-PR,
native, device, owner-acceptance or product-readiness claim. Independent whole-PR review and
merge of PR #77 remain separate lead decisions.

- Owning work: Issue #72, parent Feature #15, Epic #3.
- PR #77 tested source: `10614277dc7c9edddd149bccb19f07e35385558d` (focused update to
  `verify/e3-002-existing-only-startup`).
- Accepted main / PR #79 design integration: `7073fa14331815c3573bf136c1c58fd9b2ffbd1c`
  (head `fe849297fb3c97908ab6b803cc4e3f2981faf532`).
- Accepted base before PR #79: `f381fe9183e5d544355e6c7518290e802a235e6b`.
- Immutable v3: `qa/pos/designs/foundation-existing-only-startup-v3/` at
  `83dba361fc492de3f28c4c1334fde8a29ae73f91`.
- Immutable errata v1: `qa/pos/designs/foundation-existing-only-startup-v3-errata-v1/` at
  `3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b`.
- Accepted errata v2: `qa/pos/designs/foundation-existing-only-startup-v3-errata-v2/` in
  accepted main. The seven accepted files are byte-identical to the reviewed local candidate:
  README `c0b446ad…`, cases `5249b940…`, coverage `dd7f8637…`, inventory `023579d6…`,
  overlay `c4174fde…`, resolve.py `5d9e3e68…`, static-result `919a5a9f…`. Full byte counts
  and SHA-256 values are pinned in the executor fixture loader.
- Supplemental v8: `qa/pos/designs/foundation-existing-only-startup-review-addendum-v8/`,
  eleven exact reviewed files, canonical manifest digest
  `e82410565f46c6c6eca0a688f26ce885580d20c0b1a3923e541e7565ac0c8e4d`. It preserves
  11 cases / 52 variants, all 52 frozen `NOT RUN`, eight declared R3 positive non-entry
  alternates and the five withdrawn unconstructible unresolved alternates. The fixture pins
  every file before reading the inventory; the static validator reproduces 6695 checks.
- Editorial correction provenance: candidate commit
  `3cfeefe7470f369049ca1a3a053d1fdf0f421b4f` plus the single prose-only D8-03 Sequence
  correction (`target held → retirement request → release target → target close entered`).
  Its original `cases-errata-v2.md` hash was `51e5b7f1…`; the accepted/reviewed hash is
  `5249b940…`. The correction changes no machine fixture, ID, assertion or expected result.
- Layer: `CONTROLLED-SHARED-COORDINATOR/JVM` (L1 policy/state plus deterministic L5-style
  failure/race scheduling under controlled public ports).

## What actually executes

The real `LocalSetupCoordinator` and `LocalMasterLaunchRecord` from the accepted source are
constructed only through existing public API. Controlled `LocalSetupNativeServices`,
`LocalMasterLaunchStorage`, target context, Master, Client, retirement callback and
`LocalSetupExecution` provide scripted results and record the actual calls, exact object
identities and outcomes. No substitute coordinator/parser, widened constructor, production
test setter, reflection, `Unsafe`, forged native capability or replacement admission is used.

Startup settlement is bound to the real finite startup `Job` dispatched by the coordinator's
`LocalSetupExecution.dispatcher`; every startup controlled-port call records
`coroutineContext[Job]` and asserts it is that same job. Scheduler idleness, a timeout or a
held close is not used as settlement proof. Retirement settlement is the independent
`Deferred<Unit>` outcome plus the actual owner close confirmations.

The executor applies the accepted resolution order before any behavior:

1. verifies all five v3 and all five v1 predecessor files against the pins in
   `overlay-v2.json.base`;
2. applies the 119 v1 operations and then the 172 v2 operations, with every `test`
   precondition and every immediate same-path precondition for `replace`/`remove`;
3. verifies all seven accepted v2 files against pinned byte counts/SHA-256 values;
4. resolves 41 cases / 168 variants / 35 templates and checks the complete inventory
   (base template, custody class, withdrawal profile, presentation profile, close expectation,
   expected class and NOT RUN status);
5. rebuilds all 34 launch-record vectors, their lengths and SHA-256 values;
6. checks both 12-coordinate vectors, all 12 target and 12 binding profile indices, the exact
   one-position deltas, and each named profile coordinate; and
7. derives the custody-class census independently from scene shapes and compares it with
   `inventory-v2.json`: 84 `MASTER_NATIVE_TARGET_STALE`, 28 `NO_NATIVE_OWNER`, 7 `NO_TARGET`,
   8 `TARGET_CUSTODY_INDETERMINATE`, 41 `TARGET_NATIVE_PRE_TRANSFER`.

The accepted v2 overlay and inventory are now tracked source in accepted main; they are not
working-tree-only inputs. The executor still pins their exact bytes so that a later local
edit fails fixture initialization.

## Custody, staged races and local F4–F10 corrections

- **Staged races.** The executor understands the accepted `race.stages` structure. D8-03
  V01/V04 and D7-07 V04/V05 are driven through positive `G-TARGET` entry, retirement request,
  `G-TARGET` release, then `G-CLOSE-TARGET` entry/release. Unknown race keys, unknown stage
  keys, mixed flat/staged races and unimplemented staged scripts fail closed.
- **F4 named coordinates.** The driver compares each `TGT-FOREIGN-XX` observed coordinate
  with the frozen canonical/foreign vectors and the named index; each `BND-CHANGED-XX`
  binding digest is matched against all twelve controlled reference bindings and must match
  only the named coordinate. Static profile-index and certificate checks also run before any
  behavior.
- **F5 worker census.** Test teardown first snapshots core notes/traces/ledger/conditional
  status, then releases late gates, cancels and joins test waiters, cancels and joins every
  remaining dispatched coordinator worker, and records a before/after job census. The
  client-observer Jobs from published `RET-NONE` scenes and the coordinator watchdog
  registration are reported separately. The core snapshot now asserts exactly one active
  client observer for each published `RET-NONE` scene and records its exact alias; the
  watchdog registration is not a Job and cannot satisfy that census. Teardown-made release is
  fixture shutdown, not native production evidence, and cannot turn a core result into PASS.
- **F6 fresh observations.** Launch-record reads and Master mode reads are instrumented.
  D6-01 asserts a test mutation is logged with actor `TEST` and a later production read
  returns the mutated bytes/digest before no-publication, not merely that some read occurred.
  D6-02 asserts a fresh mode read after the held-connect mutation. Flat and staged race steps
  are both parsed; no arbitrary total read count is imposed.
- **F7 initial privacy.** `VIEW-INITIAL-NO-OWNER` now also asserts that every private view
  field is absent.
- **F8 repeat cleanup.** Repeat entry/retirement helpers snapshot withdrawal and close counts;
  when cleanup is already settled or the view is CLOSED, they assert no new withdrawal or
  close entry. They do not forbid a first close that the frozen D8-04 schedule permits.
- **F9 predecessor/errata pins.** v3/v1 predecessor files and all seven accepted v2 files are
  byte/hash pinned before use, including the editorial-only case hash provenance.
- **F10 JUnit binding.** Every case has a JUnit method; each variant ID appears in assertions
  and output. Any required core FAIL, UNVERIFIED or PARTIAL fails the JUnit method. Optional
  conditional gaps stay in the separate conditional channel and do not rewrite the core class.
- **F12 cleanup.** The unused `closeProfileFor` helper was removed; no production-only fields
  were changed.

F2, F3 and F11 are now implemented and source-integrated in the tested revision:

- **F2 — connected manual refresh.** `refreshOriginalStatus()` now revalidates a connected
  existing-only original through a fresh canonical RUN read, a fresh retained-binding read
  over all twelve coordinates, true currentness on the presented Client and a fresh record
  recheck. The qualified production mode is `REUSE_CURRENT_PUBLICATION`: the exact published
  Client, Master and publication token are preserved with no acquisition, close, withdrawal
  or second publication, and no launch-hint write. Nullable definition/receipt remain valid
  after native identity; a failed revalidation refuses without destroying the working
  connection. Admission still requires the genuine explicit `resumePresentation()` action;
  automatic reconnect remains private/locked. The separately permitted confirmed
  close/reopen mode is not selected by this implementation.
- **F3 — thrown native opens.** A thrown `openMaster`/`connectClient` settles the call but
  not native custody. `openMaster` throw/Unresolved records the target
  `HELD_TRANSFER_UNKNOWN` with no Master handle and no target-only CLOSED. A thrown
  `connectClient` closes the exact returned Master once when the required retirement runs,
  while the unreturned Client remains `CLIENT_CUSTODY_UNKNOWN`; no Client close or safe
  absence is fabricated. The retirement Deferred remains exceptional and never becomes a
  false CLOSED.
- **F11 — Provisioner ingress domains.** `Provisioner.denyOwnedHandles` now gives
  `denyNewIssuance()` and `companyAuthority.denyHeadIssuance()` independent exact-owner
  lifetime attempts, so a throw in the first does not skip the second. Failure retention,
  at-most-once close and independent Deferred settlement are preserved.

The supplemental-v8 execution also records `E3RA-R3.V01–V05,V07–V08` through their declared
positive non-entry alternate because the actual production mode was reuse. `E3RA-R3.V09`
remains the primary setup-throw refusal because production actually entered the optional
setup read. `E3RA-B1.V03` did not enter the optional target-close diagnostic; it remains a
separate `TARGET-CLOSE-NOT-EXERCISED` gap, not native confirmation. `E3RA-P1` records
`UNVERIFIED-ISSUANCE-PROBE` because no positive public issuance operation is exposed; both
denial domains and the exact Provisioner close are still asserted.

## Commands and environment

Required environment: Linux development computer, JDK 21, configured Android SDK, ordinary
Git/Gradle caches. Heavy commands were run one at a time through the shared build gate with
the POS project lock, `--no-daemon --max-workers=2`,
`-Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m'` and
`-Pkotlin.compiler.execution.strategy=in-process`. No emulator, simulator or physical device
was used.

From `apps/pos`:

```bash
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.existingonlystartup.*' \
  --tests 'com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordV2QualificationTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecordIndependentPolicyTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.applicationlanattachment.ApplicationLanAttachmentCoordinatorTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.employeepolicyauthoring.EmployeePolicyAuthoringCoordinatorAdmissionTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.freshdevicepairingworkflow.FreshDevicePairingWorkflowControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.retaineddeviceadmissionworkflowv1.RetainedDeviceAdmissionWorkflowV1ControlledTest' \
  --tests 'com.ukkera.pos.app.gateway.setup.independent.unsignedpairingcontinuation.UnsignedPairingContinuationControlledTest' \
  --console=plain --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m' \
  -Pkotlin.compiler.execution.strategy=in-process

./gradlew :adapters:app-gateway:compileAndroidMain \
  --console=plain --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m' \
  -Pkotlin.compiler.execution.strategy=in-process
```

Expected failure conditions for a developer rerun:

- a hash/byte-count/overlay/reference/count/coordinate-profile mismatch fails fixture
  initialization before any case executes;
- a `FAIL` line identifies the exact variant and failed frozen observation; do not weaken the
  assertion or convert it to PASS;
- a required `UNVERIFIED`/`PARTIAL` now also fails its JUnit method; an optional conditional
  gap stays in `conditional=` and is not passing coverage;
- Android compilation is a production-source compilation check, not native/device execution.

## Results

Final focused run (Linux, JDK 21, Android SDK, ordinary caches, accepted v2 + supplemental v8,
tested source `10614277dc7c9edddd149bccb19f07e35385558d`):

- `ExistingOnlyStartupQualificationTest`: **41 methods, 0 failed, 0 errors, 0 skipped**;
  **168 PASS / 0 FAIL / 0 UNVERIFIED / 0 PARTIAL** startup core variants.
- `ExistingOnlyStartupFixtureIntegrityTest`: **4 methods passed** (41/168/35 inventory,
  34 launch-record vectors, named coordinate/profile and custody checks, C9/defensive/optional
  diagnostics).
- `SupplementalV8QualificationTest`: **11 methods, 0 failed, 0 errors, 0 skipped**;
  **52 PASS / 0 FAIL / 0 UNVERIFIED / 0 PARTIAL** supplemental core variants; 45 primary and
  7 selected positive alternates.
- `SupplementalV8FixtureIntegrityTest`: **3 methods passed** (eleven exact hashes/manifest,
  11/52 counts, class census, eight surviving alternates, five withdrawn rows, human/machine
  row agreement).
- Existing `LocalMasterLaunchRecordV2QualificationTest`: **62 passed**.
- Existing `LocalMasterLaunchRecordIndependentPolicyTest`: **1 passed**.
- Existing `ApplicationLanAttachmentCoordinatorTest`: **21 passed**.
- Existing `EmployeePolicyAuthoringCoordinatorAdmissionTest`: **6 passed**.
- Directly affected lifecycle regressions (specific source reason: the shared `OwnedNative`
  denial/token split also serves `FreshDeviceTarget`):
  `FreshDevicePairingWorkflowControlledTest` **23**, `RetainedDeviceAdmissionWorkflowV1ControlledTest`
  **23**, `UnsignedPairingContinuationControlledTest` **16** — all passed.
- Combined eleven-class run: **211 methods, 0 failures, 0 errors, 0 skipped**.
- `:adapters:app-gateway:compileAndroidMain`: **BUILD SUCCESSFUL**.
- Supplemental validator recheck: exit 0, **6695 checks, 0 errors, 0 warnings**, byte-identical
  to the frozen `static-result.txt`.
- Accepted startup static resolver recheck: exit 0, **1492 checks, 0 errors, 0 warnings**
  (41 cases / 168 variants / 35 templates; 34 records; 12+12 coordinate deltas).

### Per-case execution map

| Case | Variants | Core result |
| --- | ---: | --- |
| E3V3-D1-01 | 20 | 20 PASS |
| E3V3-D1-02 | 12 | 12 PASS |
| E3V3-D1-03 | 5 | 5 PASS |
| E3V3-D2-01 | 1 | 1 PASS |
| E3V3-D2-02 | 2 | 2 PASS |
| E3V3-D2-03 | 2 | 2 PASS |
| E3V3-D2-04 | 2 | 2 PASS |
| E3V3-D3-01 | 1 | 1 PASS |
| E3V3-D3-02 | 13 | 13 PASS |
| E3V3-D3-03 | 15 | 15 PASS |
| E3V3-D4-01 | 1 | 1 PASS |
| E3V3-D4-02 | 8 | 8 PASS |
| E3V3-D4-03 | 4 | 4 PASS |
| E3V3-D4-04 | 1 | 1 PASS |
| E3V3-D4-06 | 3 | 3 PASS |
| E3V3-D5-01 | 1 | 1 PASS |
| E3V3-D5-02 | 1 | 1 PASS |
| E3V3-D5-03 | 1 | 1 PASS |
| E3V3-D5-04 | 1 | 1 PASS |
| E3V3-D5-05 | 1 | 1 PASS |
| E3V3-D6-01 | 3 | 3 PASS |
| E3V3-D6-02 | 8 | 8 PASS |
| E3V3-D6-03 | 1 | 1 PASS |
| E3V3-D6-04 | 1 | 1 PASS |
| E3V3-D7-01 | 8 | 8 PASS |
| E3V3-D7-02 | 2 | 2 PASS |
| E3V3-D7-03 | 1 | 1 PASS |
| E3V3-D7-04 | 1 | 1 PASS |
| E3V3-D7-05 | 1 | 1 PASS |
| E3V3-D7-06 | 3 | 3 PASS |
| E3V3-D7-07 | 5 | 5 PASS |
| E3V3-D7-08 | 2 | 2 PASS |
| E3V3-D8-01 | 2 | 2 PASS |
| E3V3-D8-02 | 2 | 2 PASS |
| E3V3-D8-03 | 10 | 10 PASS |
| E3V3-D8-04 | 4 | 4 PASS |
| E3V3-D8-05 | 5 | 5 PASS |
| E3V3-D8-06 | 3 | 3 PASS |
| E3V3-C7-01 | 4 | 4 PASS |
| E3V3-C7-02 | 5 | 5 PASS |
| E3V3-C7-03 | 2 | 2 PASS |

### Supplemental-v8 execution map

| Case | Variants | Core result |
| --- | ---: | --- |
| E3RA-R1 | 5 | 5 PASS (`REFRESH_SAME_ORIGINAL`, actual reuse mode) |
| E3RA-R2 | 15 | 15 PASS (`REFRESH_REFUSED_ACCOUNTED`) |
| E3RA-R3 | 10 | 10 PASS: V01–V05/V07–V08 selected the declared positive non-entry alternate; V06/V10 primary currentness refusals; V09 primary setup-throw refusal |
| E3RA-R4 | 4 | 3 `REFRESH_REFUSED_ACCOUNTED`, 1 `RETIRED_CLOSED` |
| E3RA-R5 | 3 | `REFRESH_SAME_ORIGINAL`, `RETIRED_CLOSED`, `REFRESH_REFUSED_RETIRED` |
| E3RA-B1 | 3 | 3 `RETIRED_UNRESOLVED`; target `HELD_TRANSFER_UNKNOWN`; optional target close not entered |
| E3RA-B2 | 3 | 3 `RETIRED_UNRESOLVED`; exact Master close true/throw; Client custody unknown |
| E3RA-P1 | 1 | `RETIRED_CLOSED`; both denial domains and exact close Unit |
| E3RA-P2 | 2 | 2 `RETIRED_UNRESOLVED`; one thrown denial unverified |
| E3RA-P3 | 3 | 1 `RETIRED_CLOSED`, 2 `RETIRED_UNRESOLVED` |
| E3RA-P4 | 3 | 1 `RETIRED_CLOSED`, 2 `RETIRED_UNRESOLVED`; late owner captured/denied/closed |

Supplemental conditional/optional evidence (not passing coverage for unentered hooks):

- 7 declared positive non-entry alternates were selected with `BOUNDARY-NOT-EXERCISED`;
- `E3RA-R3.V09` did not select its setup alternate because the actual setup read was entered
  and threw (primary refusal), so that throw coverage was exercised;
- `E3RA-B1.V03` did not enter the optional target close: `TARGET-CLOSE-NOT-EXERCISED`;
- `E3RA-P1` records `UNVERIFIED-ISSUANCE-PROBE` because no positive public issuance operation
  is exposed; this is not denied/refused issuance coverage.

The changed D7/D8 core evidence includes:

- pre-transfer target-only `E3V3-D8-03.V01/04/07`, `E3V3-D8-05.V02/V05`: zero
  `openMaster` calls, target `NATIVE_OWNER`, exactly one target close entry after `G-TARGET`
  release, Unit/throw observed as scripted, no Master/Client owner invented.
- post-transfer `E3V3-D8-03`, `E3V3-D8-05`, `E3V3-D8-01/02/04`: former target reference
  `TRANSFERRED` to the exact Master, Master `NATIVE_OWNER`, Client `CLIENT_RESOURCE`;
  target close is not required and is not counted as native confirmation.
- `E3V3-D8-06`: `openMaster` `Unresolved`, target `HELD_TRANSFER_UNKNOWN`, no Master close,
  no target-only CLOSED, exceptional retirement Deferred. V01/V02 optional target-close
  hooks were not entered and are separate `NOT EXERCISED/UNVERIFIED` diagnostics; V03 is the
  required no-close core.

### Conditional-path and worker census

The per-variant line reports optional conditional coverage separately from the core expected
class:

- 56 variants exercised their selected path with no conditional gap;
- 90 `WD-CONDITIONAL` variants had zero defensive withdrawal calls; that optional path is
  `NOT EXERCISED`/`UNVERIFIED` and is not counted as passing coverage;
- 22 UI-cleared variants record native withdrawal/close confirmation separately, as v2
  requires;
- the two optional D8-06 target-close diagnostics (`CLOSE-TARGET-OPTIONAL-UNIT`,
  `CLOSE-TARGET-OPTIONAL-THROW`) were not entered and remain separately
  `NOT EXERCISED/UNVERIFIED`; their core `HELD_TRANSFER_UNKNOWN` result is PASS;
- 112 variants have at least one conditional gap; no conditional gap changes a core status.
- Supplemental-v8: 9 variants have an optional/alternate gap (7 unentered named boundaries,
  B1.V03 optional target close, P1 issuance probe). `R3.V09` exercised the setup throw and is
  primary, not an alternate.

Teardown records a before/after job census. Published `RET-NONE` variants had one live client
observer at the core observation, and the driver now asserts exactly one active observer and
records its exact alias for every such scene; the watchdog registration is not an observer.
Teardown canceled and joined observers as fixture shutdown and recorded that separately.
Normal retirement canceled/joined the observer in production;
exceptional retirement left the watchdog registered but no child worker. Every recorded
startup/retirement/observer worker was completed or joined by teardown; no unclassified
dispatched worker remained. `WATCH-REGISTERED` is the coordinator watchdog callback, not a
client observer Job, and is reported separately.

## Failed attempts and corrections (not passes)

Failed compile/test logs are preserved. The first correction compile exposed a fixture
builder type error (`binding(canonical)` vs the coordinate object). The first integrity run
exposed an inventory column containing the `changed` array and a `NONE` target profile in the
custody derivation; the next two integrity runs exposed custody-class derivation for
`STALE_REJECTED`/D6 scenes. The first qualification run exposed C7-02's unnamed mismatch
profile and the D8-06 `HELD_TRANSFER_UNKNOWN` condition being misread as a missing unconfirmed
close; the second exposed only the C7-02 profile-index path. Each was corrected in the
executor without changing any frozen expectation. The failed console logs remain under the
local evidence `failed-runs/` directory. Gradle rewrote the JUnit XML files on each rerun;
the preserved failed-run evidence is the console logs, not reconstructed XML.

For the supplemental-v8 increment, the first compile pass exposed an unavailable
`Read.Running.coordinates` access and several test-only signature/initialization issues; the
first qualification pass exposed the `NAT-HELD-BINDING` fixture mapping for R4/R5 and the
second exposed an over-strict R5.V02 assertion that counted retirement's own withdrawal as a
refresh effect. All were corrected in the executor/assertion wiring only: no frozen expected
class, observation set, alternate condition or inventory row was changed. Failed compile/test
console logs are preserved with the local evidence; the final run is the one reported above.

## Remaining gaps and non-claims

- F2 connected manual refresh, F3 thrown-open custody and F11 Provisioner denial coverage are
  implemented in the tested revision and qualified through the supplemental-v8 inventory. The
  whole PR still requires an independent whole-diff source review and the lead's qualified
  merge decision; no full-PR qualification is claimed here.
- The 90 optional defensive-withdrawal paths, the two optional D8-06 target-close hooks and
  the supplemental optional target-close/issuance-probe hooks remain not exercised; no passing
  coverage is claimed for them.
- The close/reopen refresh mode is permitted by the accepted supplement but was not selected
  by this implementation; all qualified positive refresh variants record the actual
  `REUSE_CURRENT_PUBLICATION` mode. No unexercised close/reopen result is claimed.
- No native, Room/SQLite, P2pKit/LAN, installed application, emulator, simulator, physical
  device, peripheral or owner-acceptance run was performed. Those remain under #67/#61/#63.
- No central implementation/verification, deployment, release, live migration, real
  financial transaction or GitHub Actions run was performed.
- Android compilation is not native execution; Apple compilation requires macOS/Xcode.
- Controlled ports, compilation and these results do not imply product readiness or owner
  acceptance.

## Evidence and repeat commands

Historical local evidence for the supplemental-v8 increment is retained in the
ignored campaign evidence directory; generated XML/logs are not published in the PR:

- `jvm-xml/` — final eleven-class JUnit XML with 211 methods, 0 failures/errors/skips and
  220 per-variant lines (168 startup + 52 supplemental);
- `junit-summary.json` — class/method/variant counts parsed from those XML files;
- `e3-v8-pos-full-required.log` — final focused JVM console log;
- `e3-v8-pos-android-compile.log` — Android production compilation log;
- `compile-test-success.log` — successful JVM test-source compilation log;
- `supplement-tests-failed-1.log` and `supplement-tests-failed-2.log` — preserved
  supplemental failures (unknown holder profile mapping; over-strict retirement-withdrawal
  attribution), not passes;
- `e3-v8-pos-supplement-r5.log` — focused R5 rerun after correcting the assertion.

The exact repeat commands are the two gated Gradle invocations above. Run them from
`apps/pos` with JDK 21, the same project lock and the same in-process Kotlin strategy.
