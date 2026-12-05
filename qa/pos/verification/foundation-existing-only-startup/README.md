# Existing-only startup, refresh and retirement — controlled fixture

**Status:** frozen controlled-JVM qualification executed on the qualified source revision.
The accepted startup inventory (**41 cases / 168 variants**) and the accepted supplemental-v8
inventory (**11 cases / 52 variants**) and late-refresh-v3 (**4 cases / 9 variants**) execute against the real shared coordinator. This
is not a native, persistence, transport, installed-application, device or owner-acceptance
result. No product-readiness or merge acceptance is claimed here.

Owning work: E3-002, Issue #72, Feature #15, Epic #3. Owner/manual acceptance remains with
#61/#63. The independent whole-PR review and merge decision remain with the lead.

## Fixture and evidence boundary

The fixture constructs the real `LocalSetupCoordinator` and `LocalMasterLaunchRecord` only
through existing public API. Controlled `LocalSetupNativeServices`, launch-record storage,
target/Master/Client, Provisioner/company-authority and execution ports script native
outcomes and record actual calls, object identities, gates, owner ledgers, publications,
withdrawals and close/denial outcomes. No reflection, `Unsafe`, production test setter,
widened constructor, private-state injection or substitute coordinator is used.

Parsing fixture DATA or scripting a native outcome grants no native authority. The controlled
ports do not prove real native key/custody behavior, Room durability, P2pKit transport,
OS lifecycle, installed workflow or owner acceptance.

## Prerequisites and qualified revision

Repeat the command from the PR candidate containing this README and the corrected R5
lock/phase/no-new-job assertions; record its exact `git rev-parse HEAD` and worktree status.
Do not check out the earlier production source revision to reproduce later harness corrections.
The `f43e3918` independent review covers the preceding correction. The current R5
follow-up passed a new full gateway run: **1,253 methods / 143 suites / 0 failures /
0 errors / 0 skips**, including **218 methods / 13 focused classes** and **168/52/9**
selected outcomes. Test compilation and execution were observed. This run started from
`f43e3918` with the exact one-test/two-document working diff recorded, followed by result
documentation updates; it is not a clean run of the subsequent commit. The committed
test bytes match the executed file. Fresh independent follow-up review remains required.

- Qualified production source revision: **`65074b019b2760ab98573d2ae81246df9406099f`** on branch `verify/e3-002-existing-only-startup`
  (PR #77), based on accepted main `c4bc0504f4beee86bd8295e11b3d4dc7d594bc32`.
  This is the qualified production revision. The subsequent test/document correction
  passed a new full gateway run: 1,253 methods / 143 suites / 0 failures/errors/skips,
  including the 218-method focused set and 168/52/9 outcomes. Results are recorded in the
  current traceability addendum; that bounded correction was independently reviewed at
  `f43e3918`. The latest R5 follow-up still requires its own fresh review.
- Work from the current PR candidate described above. The tested node is the independent
  POS build in `apps/pos`; use its committed Gradle wrapper and official dependencies.
- JDK 21 and the Android SDK required by the checked-out build. The module declares
  compileSdk 37 / minSdk 24 on the qualified revision.
- Initial dependency download needs the configured official repositories.
- Synthetic fixture data only. No restaurant database, copied credential, payment, central
  service or physical device is required for the controlled JVM checks.

The JVM fixture can run on a supported Unix-like or Windows host. A JVM result here does not
establish Windows/macOS native composition or any iPhone/iPad role.

## Frozen specifications

- Accepted startup: v3 `83dba361fc492de3f28c4c1334fde8a29ae73f91` (5 files), errata-v1
  `3ac3a0cdebb5d4be93bf0d6f15bb9f447261284b` (5 files) and accepted errata-v2 at
  `7073fa14331815c3573bf136c1c58fd9b2ffbd1c` (7 files, MERGED-ACCEPTED). The immutable v3
  predecessor files and both overlays remain byte-pinned by the fixture loader.
- Supplemental v8: `qa/pos/designs/foundation-existing-only-startup-review-addendum-v8/`,
  eleven files, canonical manifest digest
  `e82410565f46c6c6eca0a688f26ce885580d20c0b1a3923e541e7565ac0c8e4d`.
  The fixture verifies every file byte count and SHA-256 and the eleven-file manifest digest
  before reading the inventory.
- Supplemental inventory: 11 cases / 52 variants, all frozen `NOT RUN`; 8 declared positive
  R3 non-entry alternates; 5 withdrawn unconstructible unresolved alternates. The five
  withdrawn rows remain terminal `RETIRED_CLOSED` with no alternate data.
- The accepted startup inventory is unchanged (41/168/35 templates; 34 launch-record
  vectors; 12+12 named coordinate profiles).

- Late refresh v3: `qa/pos/designs/foundation-existing-only-startup-late-refresh-v3/`,
  11 files / 478,248 bytes; canonical manifest
  `2258d5eb53c92415eb2a58bb1625d677d851a43073bccc2cd9018cfcf31a49a6`.
  Inventory: 4 cases / 9 variants / 6 conditional alternates / 10 branch outcomes /
  1 optional boundary diagnostic. Frozen statuses remain `NOT RUN`; execution evidence
  is recorded separately.

## Run the bounded qualification

From `apps/pos`:

```sh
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
```

On Windows PowerShell use `./gradlew.bat` and a single command line or PowerShell
line-continuation syntax. Compile the affected Android production source:

```sh
./gradlew :adapters:app-gateway:compileAndroidMain \
  --console=plain --no-daemon --max-workers=2 \
  -Dorg.gradle.jvmargs='-Xmx1536m -XX:MaxMetaspaceSize=768m' \
  -Pkotlin.compiler.execution.strategy=in-process
```

JUnit XML is under `adapters/app-gateway/build/test-results/jvmTest/`; the HTML entry point is
`adapters/app-gateway/build/reports/tests/jvmTest/index.html`. Preserve a failed report before
rerunning. `UP-TO-DATE`/`FROM-CACHE` is not a newly executed result; use `--rerun-tasks` only
with the same resource controls and after preserving prior reports.

## Expected outcomes and failure signals

Required core outcomes on the qualified revision:

- Startup: **41/168 PASS**, 0 FAIL, 0 required UNVERIFIED, 0 PARTIAL.
- Supplemental: **52/52 PASS** across all eleven cases. Primary class selection: 45 primary
  and 7 selected positive alternates. The eighth declared alternate (`E3RA-R3.V09-SETUP-THROW`)
  remained primary because production actually entered the optional setup read and observed
  the scripted throw; the alternate was not claimed.
- `ExistingOnlyStartupQualificationTest` 41 methods; `ExistingOnlyStartupFixtureIntegrityTest`
  4; `SupplementalV8QualificationTest` 11; `SupplementalV8FixtureIntegrityTest` 3;
  `LocalMasterLaunchRecordV2QualificationTest` 62;
  `LocalMasterLaunchRecordIndependentPolicyTest` 1; `ApplicationLanAttachmentCoordinatorTest`
  21; `EmployeePolicyAuthoringCoordinatorAdmissionTest` 6;
  `FreshDevicePairingWorkflowControlledTest` 23;
  `RetainedDeviceAdmissionWorkflowV1ControlledTest` 23;
  `UnsignedPairingContinuationControlledTest` 16. `LateRefreshV3QualificationTest` 4; `LateRefreshV3FixtureIntegrityTest` 3.
  Total **218 methods across 13 classes, 0 failures, 0 errors,
  0 skipped**.
- Every required non-PASS (FAIL, required UNVERIFIED or PARTIAL-equivalent) fails its JUnit
  method. Optional unentered diagnostics are reported separately and are not coverage.
- Supplemental selected evidence: positive refresh records the actual
  `REUSE_CURRENT_PUBLICATION` mode, fresh RUN read, fresh retained binding over the twelve
  coordinates, true currentness on the presented Client, the exact old publication and one
  live publication; refusals preserve the old publication and record the actual binding/
  record/currentness reason. R3 V01–V05, V07–V08 selected the positive non-entry alternate
  with `BOUNDARY-NOT-EXERCISED`; V06/V10 refused on false/thrown currentness without a
  publication or positive connected claim; V09 refused on the actual setup throw.
- B1 records target `HELD_TRANSFER_UNKNOWN`, no Master handle and no target-only CLOSED. The
  optional target-close diagnostic was not entered and is reported as
  `TARGET-CLOSE-NOT-EXERCISED`, not as native confirmation.
- B2 records target `TRANSFERRED`, exact Master `CLOSED_TRUE`/`CLOSE_THROW`, unreturned Client
  `CLIENT_CUSTODY_UNKNOWN`, no fabricated Client close and no false CLOSED.
- Provisioner P1 records both denial domains `Unit`, exact close `Unit`, normal independent
  Deferred and `PUBLICATION_NOT_APPLICABLE_RECORDED`. P2/P4.V02 keep the thrown denial
  unverified and are `RETIRED_UNRESOLVED`; P3.V02/V03 and P4.V03 keep an unconfirmed close.
  No positive public issuance probe exists, so P1 records `UNVERIFIED-ISSUANCE-PROBE`.
- Refresh during retirement/closed: the retiring/closed presentation resume, existing-company
  inspection and refresh action are refused with zero refresh-attributable acquisition,
  publication, withdrawal or close. Retirement-attributable withdrawal/close remains separately
  recorded.
- Android production compilation passes. Compilation is not native/device execution.

Failures that must stop a rerun:

- any frozen file byte/hash/manifest, overlay pin, count, ID, coordinate or reference mismatch;
- any required variant not PASS, any skipped required method, any filtered-out required class;
- a fabricated receipt/absence/close, publication of a changed installation, duplicate owner/
  publication/close, hint write, new setup/authority, unknown-retry, false currentness or
  false CLOSED; or a failed worker/waiter/late-gate join on either success or failure;
- a compile/test run that does not preserve earlier failures or that claims native/device/
  owner acceptance from controlled JVM evidence.

## Late-refresh-v3 selected outcomes and remaining coverage

At production head `65074b01`, all nine late outcomes passed: L1.V01 STOP, L1.V02 foreign
RUN and L1.V03 read throw selected primary refusal; L2.V01 withdrawal Unit, L2.V02 withdrawal
throw and L2.V03 foreign publication selected primary refusal; L3.V01 mode policy-held
selected primary refusal; L4.V01 selected the positive held control; L4.V02 selected the
positive `BRANCH_SETUP_READ_ENTERED` outcome. L2.V02 retains
`UNVERIFIED-LATE-PUBLICATION`; a thrown withdrawal never proves absence.

The six non-entry alternates for L1.V01–V03 and L2.V01–V03 remain unexercised. So do nine
branch outcomes: L2 NONE/OVERLAP for each of three variants; L3 mode-not-exposed;
L4.V01 settled-while-held; L4.V02 observed non-entry. Neither optional entry nor these
branches is forced. The correction to the fixture-integrity assertion verifies the frozen
non-entry DATA and earns no runtime branch coverage.

## Qualified result summary

| Item | Actual evidence |
| --- | --- |
| Frozen supplemental identity | eleven files, manifest `e8241056…`; 11 cases / 52 variants; 8 alternates; 5 withdrawn |
| Tested production revision | `65074b019b2760ab98573d2ae81246df9406099f`; test/document correction also rerun, 1,253/143/0/0/0 |
| Branch / PR | `verify/e3-002-existing-only-startup` / PR #77 |
| Host/JDK | Linux, JDK 21; Android SDK configured for the qualified build |
| JUnit | 218 methods / 13 classes, 0 failures, 0 errors, 0 skipped |
| Startup core | 168/168 PASS, 0 FAIL, 0 required UNVERIFIED, 0 PARTIAL |
| Supplemental core | 52/52 PASS; 45 primary + 7 alternates; no FAIL/UNVERIFIED/PARTIAL |
| Conditional diagnostics | 112 startup variants with at least one optional gap; 14 supplemental conditional/optional gaps (7 non-entry boundaries, 5 R1 lock-not-exercised, B1.V03 target-close not entered, P1 issuance probe unverified) |
| Worker/observer shutdown | core evidence snapshotted before teardown; test waiters and late gates released; all remaining workers canceled/joined; no remaining worker (startup harness also asserts no unclassified dispatched worker) |
| Android production compilation | `:adapters:app-gateway:compileAndroidMain` BUILD SUCCESSFUL |
| Static design repro | startup resolver exit 0, 1492 checks, 0 errors/0 warnings; supplemental validator exit 0, 6695 checks, 0 errors/0 warnings; byte-identical `static-result.txt` |
| Independent source/correction review | bounded source/JVM PASS at `65074b01`; correction delta PASS at `f43e3918`; current R5/document follow-up needs review; Apple compilation remains NOT RUN |
| Apple target compilation | NOT RUN; app-gateway iOS arm64 and simulator arm64 compiler checks remain required |
| Native/Room/RPC/device/owner acceptance | NOT RUN here; separate campaigns |

Use `REPORT-TEMPLATE.md` for a rerun report. Preserve local raw XML/HTML/logs; do not commit
generated binaries, credentials, databases or private machine configuration.
