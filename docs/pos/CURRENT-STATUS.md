# POS current state

## Current status — 3 December 2026 (live GitHub backlog is authoritative)

- **Active branches**: Coordinate POS work on `development` and merge reviewed, qualified changes into `main` via pull requests (see root [AGENTS.md](../../AGENTS.md) and [REPOSITORY-STATUS.md](REPOSITORY-STATUS.md)). The older `implement/ukkera-pos-local` branch is retired.
- **Live tracking**: Check [manager overview #2](https://github.com/ukkera/kmp-apps/issues/2), [Daily Progress Log #378](https://github.com/ukkera/kmp-apps/issues/378), and [Weekly Progress Log #379](https://github.com/ukkera/kmp-apps/issues/379) for current open issues, merged PRs, and active blockers. Historical records below are preserved for attribution only and do not override GitHub issue state.
- **Closed historical item clarification**: [#107](https://github.com/ukkera/kmp-apps/issues/107) is **closed** on GitHub; superseded November 2026 notes below that previously listed it as open are retained solely as dated history.
- **Milestones & holds**:
  - **Central services (`#11`)**: Held pending actual local owner testing and separate explicit authorization.
  - **Hosted builds/tests/installers**: Executed in [`kira-manga/test`](https://github.com/kira-manga/test/actions).
  - **Development Complete / Owner Acceptance Complete**: Tracked separately on GitHub (`#61` owner acceptance, `#63` emulator/simulator/physical-device campaign).

---

## Historical status records (November 2026 — superseded by live GitHub backlog)

> The entries below preserve dated November 2026 integration checkpoints, source SHAs, test counts, and artifact references verbatim for historical traceability.

As of **18 November 2026**, the three installed-app integration blockers are fixed
and refreshed test installers are delivered. The delivered integration source is
**`e450ac51708ac9a2684187867e82467109b733d4`** on `implement/ukkera-pos-local`.
Windows uses that source, native run 39/MSIX 0.1.39.0. Android and both Mac packages
use **`825aafa79669efb20edbbf56b816ed076c5f1a96`**. The newer Windows package adds
Windows-specific access changes.
Exact sources/builds/downloads: [INSTALL-AND-TEST](INSTALL-AND-TEST.md).

**19 November readmission integration:** POS now consumes official P2pKit rc13 and
reloads the complete native trust store on the same running Host. #266/#359 and the
shared explicit-readmission capability #267 are reviewed and verified for their
named scopes. The unchanged genuine Master/two-Client pending-payment scenario
passed: unaffected Client2 stays Current through withdrawal and readmission;
Client1 uses a fresh binding/login and recovers its exact pending originals. Old
sessions remain revoked. One payout, exact cash 77,200, both automatic UI updates
and all three confirmed closes pass. Final combined checks: **2,126 passed, zero
failures/errors, 39 classified opt-in/native-OS skips**, plus Android and desktop
compilation. Two actual native trust/cold cases cover repeated reinstatement and
replacement. [Review, results and precise limits](checkpoints/2026-11-19-same-host-trust-readmission.md).
The subsequent **#278 shared mixed-ledger cold qualification** passes four stages:
exact paid-original recovery, live withdrawal with unaffected Client2, another
withdrawn-device restart, and wrong/missing original-SDK refusal with unchanged
original stores and all 30 SQL tables. All actual processes close; one payout and
cash 77,200 remain exact. [Cold checks and limits](checkpoints/2026-11-19-device-trust-cold-history.md).
Installed/hardware, whole frozen campaigns and owner acceptance are not claimed. Delivered installers
above predate this increment and are unchanged.

**Exact SDK session #268:** the genuine Master and two Clients passed a delayed
authentication and retirement sequence. The cancelled read left the original
session usable. The retired callback disclosed no private result and confirmed
close of the exact SDK object. A fresh same-key connection with the same observed
SDK generation used distinct lifetime and application scopes. Repeating old
retirement left both live Clients current. Both automatic UI updates and three
confirmed closes passed. **205 focused checks passed**. Production source `13103918`
was unchanged. [Scope and evidence](checkpoints/2026-11-19-exact-sdk-physical-session.md).

**Delegated enrollment #258:** cold replay now uses the original paired
creator's native admission. The previously failing Master reopened and returned
the original enrollment. Two fresh Master and two-Client scenarios passed
scoped discovery, exact retry, foreign denial, automatic updates and confirmed
close. The reply-loss variant recovered the same enrollment after an observed
Master commit and Client reopen. **28 focused tests passed.**
[Scope and evidence](checkpoints/2026-11-19-delegated-employee-enrollment.md).

**Explicit employee policy #259:** 66 frozen authoring and coordinator
methods, the real cohost activation ceremony and three native restart/damage
cases passed. Stale preparation, old receipt redispatch and an edited approval
were refused with unchanged history and business counts. Current permissions
and exact original lookup passed on the retained Master.
[Scope and evidence](checkpoints/2026-11-19-explicit-employee-policy-activation.md).

**Exact local approval #262:** 101 focused checks and the native current
approval case passed. The original approved synthetic pay-in applied once,
with exact recovery and no effects from changed input or stale approver
policy. The named self-approval rule was enforced.
[Scope and evidence](checkpoints/2026-11-19-exact-action-approval.md).

**Original device admission #265:** preparation and consumption now use the actual
complete native history when another retained device has been withdrawn or revised.
The new initial target is admitted once; old withdrawn rows and original receipts
survive retries and OPERATIONAL cold reopen. Three genuine initial cases and 93
focused compatibility methods passed on matching final source, with zero
failures/errors/skips; Android and desktop compilation passed.
[Fix, source review and precise limits](checkpoints/2026-11-19-original-device-admission.md).
This is separate from live Host trust refresh and does not qualify the whole frozen
admission or installed-device campaigns.

**Latest shared login qualification:** #255 passed 41 focused methods on current
production source, including two new native current/disabled-account cases and
four unchanged native authentication/history cases. Production code is unchanged;
refresh and exact SDK physical-session checks remain separate.
[Checks and precise limits](checkpoints/2026-11-19-employee-login-native-integration.md).

**Shared refresh qualification:** #256 passed one complete genuine Master/two-Client
TCP scenario: exact rotation/deadline, a reply cut after independently observed
commit, explicit same-original recovery/re-login, native UI refresh, both automatic
updates and three confirmed application closes. The 53 focused controls passed.
That refresh checkpoint did not explain the intermittent first UI query refusal.
The subsequent **#360 query-admission fix** reproduced global-epoch interference
from an unrelated Master write, then passed the unchanged genuine write-window /
three-round refresh-first-query case, both updates and all closes. 343 focused methods
passed with zero failures/errors/skips; Android and desktop compilation passed.
New query scopes receive a fresh native check after denial-only staging; current
revocation and permissions remain enforced. Historical04/05 exact guards were not
recorded, and installed campaigns remain separate.
[Refresh checkpoint](checkpoints/2026-11-19-session-refresh-tcp-integration.md) ·
[Query fix, evidence and limits](checkpoints/2026-11-19-first-query-admission.md).

**Latest native-family qualification:** employee/activated-policy history #277 at
**`ef01cab4`** passed three process variants across six actual JVMs, including
SIGKILL137/existing-only reopening and two damage refusals. Original accounts,
policy versions, first/staff journal ownership and current catalog permissions
survive without duplicate enrollment/activation. Production code passed unchanged.
[Exact cases and proof limits](checkpoints/2026-11-18-employee-policy-native-process-history.md).
This does not qualify production reply loss or the full six independent EPR
receipt/report cases; required campaign/platform gates remain open.

**Latest qualification:** authentication/throttle native cold replay #276 is reviewed
at **`fdbad1be`**: 39 focused methods passed, zero failures/errors/skips. Four new
native cases cover token generations/logout/cold identities, retained throttling
across a controlled boot change and missing/corrupt history denial. Existing
production code passed unchanged; frozen rollback/storage tests keep their own
controlled-observation limits.
[Exact source, checks and limits](checkpoints/2026-11-18-authentication-throttle-native-history.md).
Employee/policy, admission/revocation, approvals, growth and installed-device work
remain separately tracked.

**Latest runtime increment:** exchange refusal native history #216 is reviewed and
integrated at **`f0ea8fa2`**. Previously correct recorded refusals blocked cold
admission; the same frozen duplicate/stale/coverage scenario now recovers exact
originals through both native cold boots with no extra stock/cash effects. Final
database/sales/catalog: **2,255 passed, zero failures/errors, 15 existing TCP opt-in
skips**; Android and desktop compilation passed.
[Review, evidence and limits](checkpoints/2026-11-18-exchange-refusal-history.md).
The named three-family cold-original integration #218 is also reviewed: nine native
methods pass on matching source, including exact cold originals/no duplicate effects
and damage denials. [Evidence and precise limits](checkpoints/2026-11-18-cold-original-family-verification.md).
This is separate-fixture same-OS supporting qualification, not a mixed-family,
TCP/additional-device, installed-platform or owner campaign. Delivered installers
are unchanged.

**Earlier runtime increment:** deposit native history #217 is reviewed and integrated
at **`a8cbc7320aa37ed8203e288aa6063c2a6a011f18`**. Exact collection/refund and refused
originals recover after native reopening; original signed terms survive later catalog
changes, and four integrity-damage variants refuse operational admission. Final
database/sales/catalog regression: **2,252 passed, zero failures/errors and 15 existing
TCP opt-in skips**; Android and desktop compilation passed.
[Implementation, verification and limits](checkpoints/2026-11-18-deposit-native-history.md).
Delivered package sources above remain separate from these later runtime increments.

**Earlier runtime increment:** safe-float native history #86 is reviewed and integrated
at **`8fd5be0c2dcb081e205d1da879a77818427a3f4e`**. Successful and refused originals
survive genuine close/reopen, and seven damage variants refuse operational admission.
Final database/sales/catalog regression: **2,244 passed, zero failures/errors and 15
existing TCP opt-in skips**; Android and desktop compilation passed.
[Implementation, evidence and limits](checkpoints/2026-11-18-safe-float-native-history.md).
This later source increment is separate from the exact delivered packages above.

**Latest combined regression:** source `d990ef97` passed **5,832 methods**, with
zero failures/errors and **56 classified opt-in/platform skips** across 710 suites.
All selected JVM/common, desktop and UI test tasks executed afresh. This closes the
bounded regression deliverable #89; native/platform/device campaigns retain their
own gates. [Module counts and exact limits](checkpoints/2026-11-18-combined-jvm-regression.md).
The [durable journal-before-Receipt qualification](checkpoints/2026-11-18-native-journal-receipt.md)
also completed in #106. These changes affect tests/QA/documentation; package sources
above remain exact. Remaining native-history deliverables stay separately tracked
under #216 and #218.

| Deliverable | Verified state |
|---|---|
| Installed Android/Desktop Client payment journals | Actual native binding attached before the business gateway is published; existing recovery/reopen/cleanup owners reused |
| Desktop Master employee administration | Existing company/catalog/signing/setup/People/Devices/Sessions UI connected to the real service-owned gateway over local IPC |
| Windows normal-user console | Actual nonAdmin/nonElevated MEDIUM primary handshake passed; exact package-conditioned data access and read-only process/token queries; prohibited control rights denied |
| Focused implementation checks | 64 gateway methods passed; five desktop passed/one Windows-only skip on Linux, native access methods executed onWindows; Android/desktop compilation and Android lint passed |
| Genuine TCP payment supporting case | Master+2Clients, supplier UNKNOWN/original recovery, linked resolution, retries/foreign denial, one payout/cash 772.00 EGP, two live updates,three confirmed closes passed |
| Android installer | Retained signer/v2v3/nondebuggable/16-KiB ZIP and eight native ELF checks passed; fresh installed execution pending |
| Windows installer | Signed MSIX0.1.39.0 installation/identity/keys/journals/automatic LocalService/normal-user console passed; separate MSI unsigned |
| Mac ARM64 and Intel installers | Both signed source825 native jobs passed including actual LaunchAgent/console and key/journal reopening; not notarized |
| Installed nine-pair UI/device campaign | ALL nine Android/macOS/Windows Master→Client combinations pending owner execution; package probes are not that acceptance |
| Wider product | Remaining implementation/integration/platform/peripheral tasks stay in the live tracker; Development Complete and Owner Acceptance Complete are not claimed |
| Central services | Held (#11); separate explicit authorization remains required |

The [integration checkpoint](checkpoints/2026-11-18-installed-ui-integration.md)
records source changes, checks and limits. Linux SOFTWARE supporting cases are
self-authored, NOT independent and do not qualify complete financial or installed
hardware behavior. Existing sources/worktrees/failures/signers and earlier packages
remain preserved. No migration or full live-peer dashboard was added.

[Tracker #2](https://github.com/ukkera/kmp-apps/issues/2) remains authoritative for
priorities and granular task closure. Physical tests continue in their campaign;
other actionable product work is handled separately one deliverable at a time.

<details>
<summary>Historical status and evidence — earlier sources, not current installer readiness</summary>

# POS current state

**Active installed-app integration update:** B1 Client journal attachment, B2
desktop Master employee administration are implemented. B5's package-specific
Windows policy is under native primary-process verification. Focused checks,
genuine TCP supplier recovery, Android/desktop compilation and Android lint pass.
Both signed Mac architectures passed their actual native service/console checks;
Windows validation is still in progress. See the
[exact integration checkpoint](checkpoints/2026-11-18-installed-ui-integration.md).
The prior package/source summary below is historical until the refreshed delivery
is verified; no installed nine-pair acceptance is claimed.

As of **18 November 2026**. [Tracker #2](https://github.com/ukkera/kmp-apps/issues/2)
is the live backlog. New Android, Windows and macOS test installers contain reviewed
source **`46b89828ea133d9d5f7f802f2fa5546bbe3c31a6`** on `implement/ukkera-pos-local`.
Production code is unchanged since `70c87400`; later changes are test diagnostics
and documentation. All original sources, worktrees, signers and evidence remain preserved.

The [installed Local Backend audit](checkpoints/2026-11-18-installed-local-backend-audit.md)
found application wiring gaps: Android/desktop Client setup does not attach the
remote physical-payment binding, and the desktop Master's full cohost business/
administration gateway is not exposed to its employee UI. These are implementation
gaps beyond pending device tests. The Windows console pipe also restricts access
to administrator/service principals; its ordinary-user setup journey is unverified.
All nine Android/macOS/Windows installed LAN
combinations remain unverified. The audit includes the actual UI procedures,
lifecycle limits and connection-monitoring/role-transition limitations.

| Deliverable | Current state |
|---|---|
| Final combined verification | 2,924 passed, 15 existing opt-in skips, zero failures/errors; five genuine process scenarios passed |
| Stock history/read and exact results | #351/#111 closed; final two-Client TCP and existing-only native cold replay passed |
| Supervisor/device and foreign native catalogue | #108/#109 closed in their named supplier-purpose scope; actual foreign-Client native interruption/recovery/cold passed |
| FOOD/refusal/cold | #110 closed for the three unchanged original/Pending/AlreadyApplied native cases |
| Android test APK | Retained-signer package checks passed; fresh hosted installation/bounded startup passed API24/35/37 and API35 16-KiB. Full setup/native custody/business/owner runtime unverified |
| Windows test packages | New signed MSIX 0.1.29.0 and separate unsigned MSI; native installation/identity/key/journal/automatic LocalService probes passed |
| Mac ARM64 and Intel test packages | New signed DMGs; native signature/identity/key/journal/image/startup checks passed; not notarized |
| Supported cash/work ancestors #107 | Completed in its clarified scope; nonexistent production V1/V2 data recovery is not applicable |
| Development Complete | Not reached; other retained product scope and required verification remain |
| Owner Acceptance Complete | Not reached; installed-device/peripheral/owner campaigns #61/#63 remain |
| Central services | Held (#11) |

## Evidence and downloads

The [combined checkpoint](checkpoints/2026-11-17-combined-runtime-verification.md)
records fresh seven-module counts and the five sequential genuine process cases:
stock plus cold replay, supplier payment, concurrent cash, three-round automatic
updates, and financial SIGKILL/Client-Master restart recovery. Separate current
production metadata recovery, foreign native recovery and FOOD checks are linked
there. Linux SOFTWARE supporting fixtures are self-authored, NOT independent;
bounded passes do not imply every route, whole frozen case or installed platform.

The [installation guide](INSTALL-AND-TEST.md) and
[delivery checkpoint](checkpoints/2026-11-17-refreshed-test-installers.md) identify
new packages, source hashes, signers, native probe outcomes and exact limits.
The existing [native workflow](https://github.com/kira-manga/test/actions/runs/44199867134) passed all three jobs using auxiliary
snapshot `4139be6c93e63a6081c6a31278917d20004f1fcb` with POS/script blobs and modes matching reviewed source.
Existing workflows/packaging/signers were reused; the old `3d7b4ca4` delivery remains
preserved separately. Source/issues belong to ukkera/kmp-apps; kira-manga/test is
workflow execution/build-input snapshots/artifacts only.

## Remaining blockers and unverified scope

- **Development-only baseline confirmed:** the owner states there has never been
  a production deployment, real users, live payments or production payment data.
  #107 closes for the already implemented/verified supported ancestor joins;
  recovery of nonexistent production V1/V2 data is **not applicable**. Existing
  V1/V2 codecs and genuine development fixtures, current native V3 recovery and
  REL-08 supported upgrades remain required. See the
  [scope decision](planning/DEVELOPMENT-ONLY-COMPATIBILITY.md). No frozen expectation
  or unsupported history is relabeled as a pass.
- **Historical reconnect cause remains unproven:** current partition/catch-up,
  retained identities/current authority, Client/Master process restarts and financial
  recovery pass. The old intermittent POS post-partition `NotConnected` failure was
  not reproduced or diagnosed. Test-only bounded exception capture is ready; no
  speculative production transport fix or timeout increase was introduced.
- **Platform/owner checks:** Android hosted installation/bounded process startup now
  passes [four profiles](checkpoints/2026-11-18-android-startup-verification.md), with
  zero instrumentation methods. Full Android setup/native custody/login/business,
  Mac/Windows installed POS and cross-device workflows, iOS, peripherals and owner
  acceptance are not established by these checks. Mac notarization was not run.
- **Other retained product scope:** deposit gateway/UI #83 and history #86,
  return/disposition #85, exchange follow-ups #84, whole frozen LAN/retention
  campaigns #59/#88 and remaining iPhone/iPad composition/packaging keep their tasks.

<details>
<summary>Earlier source-specific checkpoints and status — preserved through the pre-delivery source</summary>

The text below is historical; the current summary and linked checkpoints above
control the present source and package state.

# POS current state

As of **17 November 2026**. [Tracker #2](https://github.com/ukkera/kmp-apps/issues/2)
is the live backlog. Reviewed LAN integration has advanced on
`implement/ukkera-pos-local`; see the [stock checkpoint](checkpoints/2026-11-17-normalized-stock-history.md) and [legacy-history progress](checkpoints/2026-11-17-legacy-original-ancestors.md).
Existing installers still contain **`3d7b4ca454426d8368b587d16d9a1cdbbc4f61bc`**.
No installers were rebuilt for this newer runtime integration.

| Milestone | State |
|---|---|
| Tracking restructure | Complete; all POS Issues are in ukkera/kmp-apps |
| Existing three-platform test installers | Android, Windows x64, Mac ARM64/Intel packaged from older `3d7b4ca4`; not the latest integration |
| Development Complete | Not reached; known runtime/code and broader integration work remains |
| Owner Acceptance Complete | Not reached; installed-device/peripheral and owner campaign #61/#63 remain |
| Central services | Held (#11) |

## Current packages

The [current installation guide](INSTALL-AND-TEST.md) identifies downloads, hashes,
signers and installation steps. The existing auxiliary
[native workflow](https://github.com/kira-manga/test/actions/runs/43874529324) passed Windows and both Mac jobs from
`3d7b4ca4` (auxiliary snapshot `b0e8b179`). Source and all issue tracking stay here;
`kira-manga/test` only executes the existing workflow and retains build artifacts.
No new signers/workflows, release or deployment were introduced.

Android assembly, lint, 16-KiB alignment and retained v2/v3 signature passed.
The host unit task was **NO-SOURCE**; Android installation/runtime was not executed.
Windows signed MSIX installed on the native runner and passed OS identity,
Client key/journal reopen and running automatic LocalService Master-host probes.
The MSI is separately unsigned. Mac ARM64/Intel passed strict signature/identity,
key/journal reopen, architecture, image and startup checks; service identity is
configured. Mac notarization and full installed POS workflows remain unverified.

## Current source verification

The **current POS partition/reconnect and Client/Master process-restart case**
passes fresh authentication, coherent catch-up, exact original lookup and all seven
native closes. A correctly timed14-second SDK control also reconnects, but the
historical intermittent `NotConnected` cause remains **unproven**. The
[investigation](checkpoints/2026-11-17-connection-refusal-investigation.md) records
the corrected experimental timing, distinct failure paths and test-only exception
capture. No speculative production network fix or timeout increase was made.

The **#110 FOOD original/Pending/AlreadyApplied cold checks** now pass all three
unchanged native supporting methods on `70c87400`, with zero failures/errors/skips.
Current supervisor authority, exact originals/retries, one-money-effect rules,
OPERATIONAL cold reopen and native closure hold. The
[checkpoint](checkpoints/2026-11-17-food-refusal-cold-verification.md) records cash
outcomes and distinguishes this SOFTWARE-key cohost verification from actual
OS/process restart, TCP/additional-device FOOD and other Pending causes. No source
fix or new installer build was needed for this verification task.

The **foreign-Client native resolution #109 and focused defects #355/#356** now
pass a genuine native-retention SIGKILL, existing-only same-ID two-Client recovery,
exact-result/denial/retry checks, all resumed process closes and a further native
Master cold reopen. Cash77,200 and one payout remain unchanged. Final database/RPC
verification passed **1,448 tests**, with 15 existing opt-in skips and zero
failures/errors; Android LocalTesting and desktop compilation passed. The
[checkpoint](checkpoints/2026-11-17-foreign-client-native-resolution.md) distinguishes
the supplier process proof, component checks, reproduced clock race and remaining
platform/FOOD/connection limitations. No new installers have been built.

The **founding additional-device supervisor proof #108** now passes a fresh
three-stage TCP/native check: the original supplier payment and both automatic SAFE
updates close successfully; existing-only Master/two-Client processes then retain
exact founding-account audited Review and AlreadyApplied results, reject the revoked
old token, and close; a fresh native Master opens OPERATIONAL and retrieves the same
originals. Cash77,200 and one payout remain unchanged. Full database/RPC verification
passed **1,441 tests**, with 15 existing opt-in skips and zero failures/errors.
The [checkpoint](checkpoints/2026-11-17-founding-supervisor-history.md) records the
separate registered proof and limits. This supplier-purpose software-custody check
is not foreign-catalogue takeover, broader FOOD or installed-platform acceptance.

The latest **#107 legacy-intake refund ancestry** passed 625 executed tests:
624 sales-store and a genuine native paid-sale → legacy RecordClaim/BindClaim/Accept
→ partial Exchange → remaining cash refund scenario. It preserves original results,
three same-ID retries, own authorization/wrong-digest/foreign denial and one
result/journal/audit/outbox for each of 13 selected operations. Two existing-only
cold boots remain OPERATIONAL with cash111,400, refunds11,400, ledger2, supplier
UNKNOWN hold3,000 and final stock9/value36,000/reserved0. The old intake creates no
CASE locator or contribution. A separate compatibility run passed 598 checks:
inventory183, catalogue401, database13 and native current-writer selection1.
Both runs have zero failures/errors/skips. This is self-authored software-custody
cohost support, not TCP/additional-device/platform or whole #107 completion.

The preceding **CASE refund fix #354 and #107 partial-offset ancestry** passed 625 tests:
624 sales-store and a genuine native partial-offset/remaining-refund case. The full
recovery set is retained within the unchanged 6-KiB domain/8-KiB frame limits, with
a V3 count allowance64. Refund11,400 is applied once; cash111,400, exact originals,
source authorization/denials and the supplier UNKNOWN hold survive two OPERATIONAL
cold boots. Stock ends at9/value36,000. These self-authored software-custody checks
do not complete other legacy families, combined TCP or platform verification.

The preceding **#107 whole exchange ancestry increment** passed 802 tests: inventory183,
sales-store618 and a genuine native paid-sale/return/offset/supplier-recovery scenario.
Two existing-only cold boots remain OPERATIONAL; exact originals, retries, access
denials and cardinalities hold, with cash122,800 and final stock9/value36,000.
Related catalogue/database/current-source compatibility passed 415 tests separately;
Gradle reused the unchanged domain161 results as up-to-date. Both executed runs have
zero failures/errors/skips. These are source-specific
software-custody cohost checks; other required legacy combinations
remain open, along with TCP/additional-device/platform verification.

The preceding **exchange snapshot fix #353** passed 161 sales-domain and 618 sales-store
tests, including 12 self-authored codec controls. The native Master committed the
offset and served both public snapshots with one original and no cash movement.
The complete native method failed later on a missing test-fixture acknowledgement;
its financial source/cold assertions remain unexecuted. This closes only the codec
defect, without claiming complete exchange history or integration verification.

The preceding **legacy return acceptance fix #352** passed **620 focused tests**:
618 sales-store and two genuine native return cases, with no failures/errors/skips.
One and two sequential legacy acceptances preserve public remaining rights and
accepted-return reads, exact originals, retries, money/stock totals and existing-only
cold recovery. The preceding run also passed the existing CASE/binding scenarios,
catalogue regressions and selected database controls. These overlapping runs are
self-authored software-custody support, not combined TCP or platform qualification.

The broad **#107 prerequisite checkpoint** passed **2,549 tests**, with 15 existing
opt-in skips and no failures/errors: 1,198 database, 613 sales-store, 401 catalogue,
183 inventory-store, 149 sales-domain and five native supporting scenarios. It
verifies a legacy order Create → cash opening → supplier UNKNOWN payment ancestry,
retained-result authorization before and after cold reopen, and wrong-digest refusal.
The native source graph also checks original point/page membership, publication
membership and read lifetime. This does not complete the remaining legacy families.

The preceding **#351/#111 stock checkpoint** passed 2,638 tests, with 15 existing
skips and no failures/errors, plus Android LocalTesting and desktop compilation.
Its genuine Master/two-Client stock case completed live delivery, exact originals,
contention, confirmed close and existing-only cold recovery. Scoped immutable
stock proof reuse removes the reproduced read bottleneck; no deadline or current
permission check was relaxed. These platform and TCP checks have not been rerun
against the later #107 change yet.

The [16-Nov integration](checkpoints/2026-11-16-lan-auth-and-restart-integration.md)
separately records three-round automatic updates, concurrent cash, supplier payment,
partition/catch-up and Client/Master restarts, including a killed Client with an
unresolved payment. Those source-specific results are preserved; the final combined
run and new installers remain downstream of the unfinished work below.

## Known current failures and unfinished scope

- **Stock #351/#111 are closed:** the previously failed normalized refusal cold
  replay and stock-read bottleneck are fixed and verified in the linked stock checkpoint.
- **Financial breadth #107 remains open:** the native source graph and whole
  configuration/pricing/legacy receipt/order Create programs now support the verified
  mixed ancestry. A follow-up passes all five positive legacy order subtypes,
  including separate-employee handoff and warm/cold financial recovery (763 focused
  checks). Legacy collection v1 reservation/finalization and zero-total stock/cash
  cold recovery also pass, with 614 final-source focused checks. Shared receipt,
  return-rights and all four CASE original programs now pass genuine signed-source,
  zero-price sale and exact-original warm/cold verification; compatibility passed
  2,219 tests with 15 existing opt-in skips. A missing commerce census forwarding
  was fixed without relaxing complete membership checks. Legacy pending-return
  intake WORK ancestry now also passes real warm/cold supplier recovery and 1,015
  focused checks. Legacy claim binding now also shares the genuine signed-source policy
  calculation and passes exact warm/cold originals and the unchanged CASE workflow
  (1,016 focused checks). Legacy acceptance now proves its actual native-selected
  writer instead of requiring CASE provenance that the old operation never wrote;
  one/two-return current reads and exact cold recovery pass (#352). Exchange snapshot
  round trips now preserve their existing logical-offset shape (#353). Whole positive
  exchange source/cold recovery and stock reads after an offset now also pass the
  paid native scenario above. A CASE/CASH partial offset followed by the real remaining
  refund now also passes original-source and two-cold verification; its complete
  resource set is retained after focused count-limit fix #354. The normalized
  legacy-intake variant now also passes actual native refund and two-cold recovery
  without inventing CASE provenance; refund preparation/instruction checks retain
  their installed whole-source service. Remaining legacy recording/observation/v2
  joins and other required paid/mixed-history verification are unfinished. Founding-account
  additional-device supervisor proof #108 is now implemented and verified in its named
  scope above. Foreign-Client native catalogue policy #109 and broader FOOD/refusal/cold
  qualification #110 remain separate open tasks.
- **Reconnect classification:** final metadata and supplier financial restart cases
  passed. Earlier intermittent NotConnected failures occurred on post-partition
  reconnect, not initial connection. Their POS-specific cause remains unproven;
  bounded reconnect success is not a root-cause diagnosis.
- **Other retained scope:** deposit gateway/UI #83 and history #86, return/disposition
  #85, exchange follow-ups #84, whole frozen LAN/retention campaigns #59/#88 and
  remaining iPhone/iPad native composition/packaging retain their owning tasks.

These are test installation/startup candidates, not whole POS or owner acceptance.
All original dirty work, worker handoffs and passing/failed evidence remain
preserved. The [delivery checkpoint](checkpoints/2026-11-16-test-installer-delivery.md)
records the older package inputs and their bounded checks;
[earlier status at3d7b4ca4](https://github.com/ukkera/kmp-apps/blob/3d7b4ca454426d8368b587d16d9a1cdbbc4f61bc/docs/pos/CURRENT-STATUS.md)
and [STATUS-HISTORY.md](STATUS-HISTORY.md) retain prior source-specific history.

</details>

</details>
