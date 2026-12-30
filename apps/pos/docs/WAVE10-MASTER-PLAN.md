# Ukkera POS — Wave 10 Master Plan (Evidence-Backed Tracker)

> **Strict Completion Rule:** No checkbox below may be marked `[x]` until it is **100% actually finished** AND paired with concrete proof right next to it (file paths, exact git-anchored metrics, before/after screenshot paths, passing test/benchmark output, or CI run IDs).

- **Base Revision:** `ukkera/kmp-apps` `main` @ `58d4ee43ced6a3144cbdd6b6c18a8b218092494d` · `kira-manga/test` `main` @ `e3f45de391e1170f8537f4c032e2cc56fca38b69`
- **Active Branches:** `fix/pos-wave10-cleanup-perf-brandnew-ui` (`ukkera/kmp-apps`) · `test/wave10-cleanup-perf-brandnew-ui` (`kira-manga/test`)
- **Git-Anchored Codebase Metrics (Reproducible Method: `git ls-files 'apps/pos/**/*.kt'` counted with `wc -l` newline semantics; non-test excludes `/src/{commonTest,jvmTest,androidTest,androidHostTest,iosTest,test}/`):**
  - **Baseline (`58d4ee43`):** `3,385` total `.kt` files (`991,853` LOC); `1,899` non-test `.kt` files (`561,401` LOC); `ui/app` non-test = `215` files (`66,503` LOC).
  - **Phase 1 Cleanup Commit (`58d4ee43..58ec842db`):** `55 files changed, +289 / -5,795` (net `-5,506` lines), **17 deleted files** (including orphaned `adapters/local-master-host/` + tests).
  - **Round 5 State (vs `58d4ee43`, verified via `wc -l`):** `3,385` total `.kt` files (`993,112` LOC); `1,893` non-test `.kt` files (`559,929` LOC, **`-1,472` production LOC**); `ui/app` non-test = `161` files (`57,398` LOC, **`-54` files / `-9,105` LOC** after moving pure contracts to `:domain:app-contracts` and deleting dead/developer-P2P screens). Full Wave 10 code diff (`git diff --shortstat 58d4ee43..HEAD -- apps/pos ':!apps/pos/docs/WAVE10-MASTER-PLAN.md'`): 266 files changed, 9972 insertions(+), 9756 deletions(-) (net +216 lines) (full Wave 10 diff including this plan: 267 files changed, 10092 insertions(+), 9756 deletions(-) (net +336 lines)).
- **Screenshot Directory (untracked artifact/brain dir — zero binaries committed to git):** `/root/.t3/userdata/providers/antigravity/7be9b928ae8cba283f02640839db79b9ad29c4740201527659e873129d9e1991/antigravity-acp/brain/1bccc181-8f69-4c40-b850-8a835e3729e6/wave10-screenshots/`

### Before vs. After Module Dependency Graph (Main Dependencies)

```text
BEFORE (58d4ee43):
  :core:security ──► :adapters:android-native-files   (FORBIDDEN core -> adapter)
  :adapters:app-gateway ──► :ui:app                   (FORBIDDEN adapter -> ui)
  :ui:app ──► p2pkit.core + cryptography plugin       (UI crypto/P2P leak)
  :apps:android, :apps:ios ──► :core:database, :adapters:local-rpc (bypassed gateway)
  :adapters:local-master-host                         (orphaned v6 module)

AFTER (Wave 10 Round 2 — enforced by Wave10ArchitectureBoundaryTest):
  Layer 1 (core):     :core:types, :core:recovery, :core:security, :core:database
  Layer 2 (domain):   :domain:catalog, :domain:pricing, :domain:inventory, :domain:sales, :domain:app-contracts
  Layer 3 (adapters): :adapters:android-native-files (implements :core:security AndroidNativeFilePort via ServiceLoader),
                      :adapters:sales-store, :adapters:inventory-store, :adapters:catalog-store,
                      :adapters:recovery-store, :adapters:local-rpc, :adapters:app-gateway (depends on :domain:app-contracts)
  Layer 4 (ui):       :ui:design-system, :ui:app (depends on :domain:app-contracts; zero adapters/P2pKit/database)
  Layer 5 (apps):     :apps:desktop, :apps:android, :apps:ios (depends on :ui:app + :adapters:app-gateway;
                      zero direct :core:database or :adapters:local-rpc main dependencies)
```

---

## Phase 0 — Master Plan & Baseline "BEFORE" Screenshots

- [x] **0.1 Create persistent evidence-backed `WAVE10-MASTER-PLAN.md`:** Created at `apps/pos/docs/WAVE10-MASTER-PLAN.md` with git-anchored baseline metrics (`58d4ee43`) and active Wave 10 branches.
- [x] **0.2 Capture baseline "BEFORE" screenshots of the old UI across Desktop (1280×820 & 1366×768), Tablet (768×1024), & Mobile Phone (390×844) × EN LTR + AR RTL:** Captured **64 real Compose PNG screenshots** (`wave10-screenshots/before/`: `42` workspace PNGs + `22` `viewports/` EN+AR PNGs).

---

## Phase 1 — Full Codebase Audit, Bloat Removal & Clean Module/Dependency Architecture

- [x] **1.1 Full POS codebase & module dependency audit:** Completed full-module audit across `core/*`, `domain/*`, `adapters/*`, `ui/*`, and `apps/*` (`Gemini 4 Neon High`, `scratch/wave10_phase1_audit.md`) plus Round 1 independent review dependency audit.
- [x] **1.2 Delete unused/redundant code & shrink production footprint:** Deleted 17 dead/obsolete/developer-P2P files in Phase 1 (`58d4ee43..58ec842db`: `55 files changed, +289 / -5,795`, net `-5,506` lines — including entire `adapters/local-master-host/` module, `BackupArchive.kt`, `QrCodeView.kt`, `QrCodeMatrixV1.kt`, `LocalSetupModeSelectionScreen.kt`, `LocalSetupLanSection.kt`, `LocalSetupFreshDevicePairingScreen.kt`, `PosScreens.kt`, `AppRoute.ConnectionSettings`, `1,054` dead XML lines), removed unreachable `journey.manual` state from `GuidedPairing.kt` & `LocalSetupScreen.kt`, and wired `PosContentTransition` into production screens.
- [x] **1.3 Clean module/package organization & strict dependency separation (P1-1):**
  - Created neutral pure-Kotlin `:domain:app-contracts` and moved 47 pure contract files out of `:ui:app`; replaced `api(project(":ui:app"))` in `:adapters:app-gateway` `commonMain` with `api(project(":domain:app-contracts"))` (zero `:adapters:* → :ui:*` main deps).
  - Inverted `:core:security → :adapters:android-native-files` via `AndroidNativeFilePort` (`core/security/src/androidMain/.../AndroidNativeFilePort.kt`) + `ServiceLoader` provider `AndroidNativeFilesPortProvider` in `:adapters:android-native-files` (zero `:core:* → :adapters:*` main deps).
  - Moved Android native setup/RPC composition (`AndroidLocalSetupNativeServices.kt`, `AndroidColdStartPrewarmer.kt`, `AndroidLocalNetworkPermission.kt`, `AndroidLocalRoleResetSupport.kt`) into `:adapters:app-gateway` `androidMain` and removed `:core:database` and `:adapters:local-rpc` from `:apps:android/build.gradle.kts` (matching `:apps:desktop` and `:apps:ios`).
  - Stripped `p2pkit.core` & `cryptography` plugin from `:ui:app/build.gradle.kts` and moved `LocalizedText` into `:core:types`.
  - Extended `Wave10ArchitectureBoundaryTest.kt` to enforce ALL layer rules (`:core:*`, `:domain:*`, `:adapters:*`, `:ui:*`, `:apps:android`, `:apps:ios`, `:apps:desktop`) automatically. *(Evidence: `Wave10ArchitectureBoundaryTest` PASS)*

---

## Phase 2 — Fix Every Live Wave 9 Bug, UX Blocker & Remaining Bottleneck

- [x] **2.1 Kill all UI / warning flashes (`POS-OPS-038`, `POS-SET-055`, `POS-CAT-015`):**
  - Added `hasConfirmedRecoveryBlocker` (`LocalWorkspaceState.kt`), early guards in `LocalSetupClosureScreen.kt`, and loading vs. recovery separation in `LocalWorkflowCatalogCardsSection.kt` & `LocalQuickAddProductCard.kt`. *(Evidence: `Wave10Phase2FlowAndRoleRegressionTest` + `CodedNoticesCompletenessGateTest` PASS)*
- [x] **2.2 Remove the pointless `"Resume Setup"` intermediate screen/button:**
  - `LocalSetupScreen.kt` auto-resumes locked entry with a loading spinner while preserving explicit in-session Lock (`EmployeePolicyAuthoringRenderedTest.epaC21LockHidesTheProtectedPolicyAndHeadEditor` PASS).
- [x] **2.3 Strict role-based visibility upfront across EVERY workspace mode (P1-2):**
  - `LocalEndpointBranchGateway.kt` (`display(...)`) computes every `LocalSessionUiHints` boolean flag strictly from `ActivatedLocalPolicy.grants` across **ALL** `LocalSessionWorkspaceMode` values (not just `POLICY_FILTERED`), scoping `allowedWorkflows` to the mode's areas + grants, and gating workflows, `COSTS` tab, `Include costs` toggle, catalog authoring, and Order/Sale card actions. *(Evidence: `Wave10RoleHintsAndDefaultStoreTest` + `Wave10Phase2FlowAndRoleRegressionTest` testing `STOCK_TRANSFERS_ONLY`, `INVOICE_CAPTURE_ONLY`, `INVOICE_MATCHING_ONLY`, `RETAIL_ORDERS_ONLY`, and `POLICY_FILTERED` — all PASS)*
- [x] **2.4 Fix `"Add Product → Sell → Warehouse Maze"`, Quick Add edge cases & split `POS-REG-002` (P2-3):**
  - Owner-authenticated `provisionDefaultStoreDefaultsOnGateway` (`LocalSetupCoordinator.kt` + `SetupQuickStoreCoordinator.kt`) auto-provisions active `"Main Store"` (`المخزن الرئيسي`) warehouse + active `SALES_ROUTE` bindings during store creation (`createStoreWithSingleOwner`, the single UI store-creation path; low-level step-by-step `installFirstAccount` intentionally leaves `localClientConnected = false` per frozen setup contracts until cohost attachment). *(Evidence: `Wave10RoleHintsAndDefaultStoreTest.defaultStoreProvisioningCreatesActiveMainStoreWarehouseAndSalesRoutes` PASS)*
  - `LocalConfigurationWorkflow.kt:248` defaults sales route `ACTIVE` to `true`.
  - `LocalQuickAddProductCard.kt` normalizes Arabic-Indic digits (`٠-٩`, `۰-۹`) and localized decimal separators (`٫`, `,`), rejects non-blank invalid stock with coded validation error `POS-CAT-016` instead of silently saving zero stock, honors `errorNoticeCode` across all Quick Add error paths (`POS-CAT-016`, `POS-CAT-021..025`), inspects `LocalAcknowledgementResult` on `RECEIVING_APPROVE`/`STOCK_OPENING`, and hands off to `onPendingRecovery` on `Pending`/`Unresolved` without clearing the form. *(Evidence: `Wave10Phase2FlowAndRoleRegressionTest` — both `quickOpeningQuantityValidationAcceptsPositiveValuesOnly` & `quickAddProductCardRendersExactErrorNoticeCodeForInvalidStockAndPendingRecovery` PASS)*
  - Replaced `POS-REG-002` (0 occurrences) with 27 distinct `POS-REG-010..036` codes + structured `PosDiag.warn` logging (`LocalCashierRegisterController.kt`).
- [x] **2.5 Smooth loading UX across all platforms (P1-3):**
  - Added `PosFixedProgressSlot` (fixed `3.dp` height reserved slot — zero layout jump!) in `PosLoadingSkeletons.kt` and replaced all 20 layout-shifting in-body `LinearProgressIndicator(Modifier.fillMaxWidth())` bars plus `PosPrimitives.kt:661`.
  - Added initial loading skeletons (`PosSkeletonCardList`) to People/Devices (`LocalAdministrationScreen.kt`) and `LocalSetupClosureScreen.kt`.
  - Wired `PosContentTransition` across Cashier Register, Workflows, Reports, Administration, and Setup Closure. *(Evidence: `Wave10Phase2FlowAndRoleRegressionTest` + `:ui:design-system:jvmTest` PASS)*
- [x] **2.6 Fix remaining real-device performance bottlenecks (P1-4 + Master pairing):**
  - **Android cold `SIGN_IN` / `PAIRING_CONNECT` (P1-4):** Eliminated the 128 sequential hardware TEE `Cipher.doFinal` seals on cold catalogue creation by sealing a fresh 32-byte CSPRNG per-generation `vacancyKey` inside TEE-sealed `catalogue-header-v2` and authenticating empty 32 KiB `UPV2` vacant cells with RFC 2104 HMAC-SHA256 bound to `(planDigest, cellIndex, headerDigest)` (live hardware TEE preserved for every occupied allocation, 100% legacy `v1` backwards compatibility, constant-time verification, `wipeSecrets()` on close). Reduced cold create `cipher.seal` from **130 → 2**, cold empty reopen `cipher.open` from **134 → 3**, and 10-occupied-slot key verifications from **260 → 2**. Eliminated duplicate `rpc.connect` + bounded `fetchSelfRegistrationBranchInfo()` to `2s` (`AndroidLocalSetupNativeServices.kt`) and cached `ks.aliases()` per open (`AndroidLocalClientJournalOwner.kt`). *(Evidence: `:adapters:sales-store:jvmTest` 696/696 PASS including `Wave10PhysicalCataloguePerfAndSecurityTest` 6/6 PASS)*
  - **Windows Master `approve_device` O(N) scaling:** Proof-verified DPAPI secret caching with zeroing on clear (`DesktopNativeKeyCustody.kt`, `DesktopProvisionerKeysV2.kt`), canonical `companyBootstrapDigest` ledger/business/catalog cache keys + O(N) admission lookup + incremental pairing validation (`SelfOwnedDesktopCompanyCustodyV2.kt`), and O(1) `readActionRecord` (`LocalDeviceAdmissionIntents.kt`). *(Evidence: `Wave10MasterPairingPerfTest` 3/3 PASS + `Wave10AdmissionIntentsPerfTest` PASS; live device timings pending post-install real-device verification)*
- [x] **2.7 Steady-state `<500ms` latency & `128-client` concurrent polling verified green:**
  - Verified in CI component lane run `52631285923` (`983cd949c`): `Wave7RpcCallCountAndLatencyBudgetTest` (job `162883785458`, `0.1s`, **SUCCESS**) and `Concurrent128ClientPollingBenchmarkTest` (job `162883785624`, `21.8s`, **SUCCESS**); re-verified in Round 2 component CI lane.

---

## Phase 3 — True From-Scratch UI/UX Redesign ("Like a Brand-New App") + Plain Retail Copy + Visual Loop

- [x] **3.1 Design system rebuilt from scratch (`Astra 6.3 Medium` + `Neon High`):**
  - Warm Architectural Alabaster (`#F6F4F0`), crisp white cards (`#FFFFFF`) with `#E6E2DA` hairline borders, Dark Obsidian sidebar/rail (`#14171C` / `#1E232B`), Royal Cobalt (`#2563EB`) primary actions & solid phone nav pills, Checkout Emerald (`#059669`) pay CTAs with WCAG AA `CheckoutInk` (`#061710`, `4.90:1` light / `7.28:1` dark), `PosFixedProgressSlot`, and `PosContentTransition`.
- [x] **3.2 Pure `Nav3` one-screen-one-purpose navigation & zero crammed sub-tabs (P1-5):**
  - Fixed desktop `1280×820` EN sidebar (moved Lock beside Sign out so `"Branch Manager"` never truncates) and `1366×768` AR RTL sidebar (tightened to `38dp` desktop rows + scrollable nav list so all 10 nav items including `"الإعداد"` fit unclipped above footer).
  - Eliminated stacked 2-row workflow/sub-tab pill rows on Orders (`Views ▾`, `My open orders`, `Find by reference`) & Food (`My checks`, `Menu`, `Floors`, `More ▾`), and replaced 5 competing Order card buttons with a single primary `Review` CTA + `More ▾` dropdown menu.
- [x] **3.3 Plain everyday retail language (EN + AR) & zero crypto/internal-audit jargon (P1-6 + P2-2):**
  - Rewrote all **215+** technical/crypto/database/internal-audit/developer-syntax strings across all Compose XML string files (`strings.xml`, `strings_setup.xml`, `strings_reports.xml`, `strings_admin.xml`, `strings_workflow.xml`, `strings_register.xml`, `strings_food.xml`) in BOTH EN and AR AND 191 unasserted user-visible gateway strings across 42 `adapters/app-gateway/src/commonMain` files: eliminated `UUID`/`UUIDs`, `P2P`, `X25519`, `P-256`, `SHA-256`, `canonical`, `digest`, `fingerprint`, `ledger`, `HMAC`, `RPC`, `SQL`, `قاعدة البيانات`, `encryption key`, `مفتاح تشفير`, `schema`, `native retention`/`native evidence`/`native file host`, `endpoint`, `KeyStore`/`keystore`, `DPAPI`, `CNG`, `OS-isolated`, `0700/0600`, `attest`/`attestation`/`attested`, `custody`, `tenant`, `compaction`, `immutable`, `durable`/`durably`, `audit`/`audited`, `intent`/`intents`, `client journals`, `v1`/`v2`, `bounded batches`, `in ms`/`(ms)`/`مللي ثانية`, stale `"continue in advanced pairing"` / `"payment-correction:"` / `"no command prefix needed"`, and uppercase `snake_case` permission/limit tokens (`NO_CEILING`, `WAREHOUSE_CONFIGURE`, `KITCHEN_TASK`).
  - Collapsed raw IDs/digests/revisions behind `"Support details"` / `"Report details"` disclosures in `LocalSetupDeviceAdmissionScreen.kt`, `LocalSetupBackupAndStorageSection.kt`, `ReportWholePeriodSummary.kt`, `ReportTenderAndDocumentCards.kt`, `AdministrationPendingComponents.kt`, `LocalCompanyCatalogPublicationCard.kt`, `LocalSetupEmployeeCreationConfigurationInputs.kt`, and `LocalSetupClosureScreen.kt`.
  - Added and extended automated CI regression gate `Wave10PlainLanguageTerminologyTest` with TWO tests: (1) scanning ALL `7,200` `Res.string.*` keys referenced across `commonMain`, `jvmMain`, `androidMain`, and `iosMain`, AND (2) scanning ALL multi-word user-visible string literals in `adapters/app-gateway/src/commonMain/kotlin` (with an explicit minimal allowlist of 13 frozen-test-asserted / internal `require()` lines), blocking developer/database/crypto jargon, colon-selector prefixes, and uppercase `snake_case` tokens in both EN and AR. *(Evidence: `check-resource-parity.py` PASS `3,638` EN/AR pairs, `0` unresolved refs, `0` unbalanced isolates; `Wave10PlainLanguageTerminologyTest` 2/2 PASS `0` violations; `ZeroHardcodedUiStringsTest` PASS `0` violations; `CodedNoticesCompletenessGateTest` PASS)*
- [x] **3.4 Pickers / dropdowns / chips everywhere instead of manual UUID typing (P1-6):**
  - Replaced manual UUID/ID inputs and developer prefixes with authorized pickers/chips across `LocalWorkflowSearchAndFiltersSection.kt` (auto-prefixing plain sale references in `PAYMENT_CORRECTIONS_ONLY` / `CUSTOMER_RECEIPTS_ONLY` with zero developer syntax), `LocalWorkflowQuickControls.kt` (`LocalReceivingQuickControls`), `LocalCompanyCatalogPublicationCard.kt` (7 standard unit chips + nested collapsed `"Support details"`), `LocalAdministrationScreen.kt` (employee/device selection chips), `LocalEmployeeCreationInputs.kt` (one-tap generate reference + employee/device target chips), `LocalSetupEmployeePolicyInputs.kt` & `LocalSetupEmployeePolicyScreen.kt` (employee picker chips + plain `"Employee"` selector), `LocalSetupFirstAccountInputs.kt` & `LocalSetupEmployeeEnrollmentScreen.kt` (`LocalSetupAccountDefinitionInputs` + `LocalSetupGrantInput` employee/device target chips), `LocalSetupEmployeeCreationConfigurationInputs.kt` (employee recipient chips + `"Fill standard retail defaults"` chip + `"Sign-in timing & security limits"` section), `LocalSetupClosureScreen.kt` (`"Pick product"` dialog + `"Generate reference"` chip inside `"Support & advanced details"`), `LocalIdentityDetails.kt` (`"Store & branch scope"`), and `LocalRetailPhysicalScreen.kt` (`"How cash collections & refunds work"`).
- [x] **3.5 Remove technical P2P settings & fix Pair 04 real `GuidedPairing` UI (P2-1 + P2-2):**
  - Removed unreachable `journey.manual` state from `GuidedPairing.kt` & `LocalSetupScreen.kt` while keeping manual LAN host/port fallback cleanly inside guided discovery failure.
  - Replaced synthetic Pair 04 stub in `OvernightUiTelemetryAndVisualCaptureTest.kt` with real production `GuidedPairing` invite/6-digit-code UI (`after/04_qr_lan_pairing_en.png` & `ar.png`).
- [x] **3.6 Fast multi-platform "AFTER" screenshots + visual side-by-side review:**
  - Recaptured **64 real Compose AFTER PNGs** on Round 4 final code (`OvernightUiTelemetryAndVisualCaptureTest`, `BUILD SUCCESSFUL in 4m`, `AFTER_PNG_COUNT=64`, all 64 `wave10-screenshots/after/` mtimes `2026-12-30T06:52:42Z > 06:45Z`) and visually verified `03_setup_first_account_en`, `03_setup_first_account_ar`, `18_reports_utc_presets_en`, `19_people_employees_en`, and `21_storage_maintenance_en`.

---

## Phase 4 — Round 5 Brand-New Independent Verification, Full 4-Lane CI, Merge & All 5 Platform Rebuilds

- [x] **4.1 Brand-new independent verification subagent (zero prior bias, Round 5):**
  - Fresh zero-context `Gemini 4 Neon High` read-only audit completed on Round 5 Pass 2 (`917f85275dda4596d0985c6facc6a7b88b2052a5` / `becd98649323539ea843c6e2b33de1b8958e9671`), returning verbatim: **`VERDICT: PASS — 100% Complete, Verified Against All Requirements, 0 P0 / 0 P1 / 0 P2`** (`0` files outside `apps/pos/`, `0` binaries/PNGs, byte-for-byte `diff -ruN` exit `0`, `3,638` EN/AR pairs, `0` banned jargon/dev-syntax violations across `7,200` XML keys and all gateway `commonMain` notices outside the `13/13` exact 1-line frozen allowlist entries, `0` `CodedNoticesCompletenessGateTest` violations across `171` UI files, `POS-CAT-016` / `021..025` regression test verified, exact `wc -l` and `git diff --shortstat` metrics matched to the single line).
- [x] **4.2 All 4 CI lanes 100% GREEN on `kira-manga/test` (`fast`, `platform`, `component` 27/27 shards, `ios-compile`):**
  - All 4 runs verified on exact `headSha == becd98649323539ea843c6e2b33de1b8958e9671` (synced byte-for-byte from `917f85275dda4596d0985c6facc6a7b88b2052a5`):
    - **Fast** (`pos-targeted-ci.yml`, `lane=fast`): Run [`52720121847`](https://github.com/kira-manga/test/actions/runs/52720121847) — **success** (`7m24s`, attempt 1, job `163163719952`, `CodedNoticesCompletenessGateTest` `0.4s` 2 tests, `Wave10Phase2FlowAndRoleRegressionTest` `0.8s` 15 tests, `Wave10PlainLanguageTerminologyTest` `0.4s` 2 tests).
    - **Platform** (`pos-targeted-ci.yml`, `lane=platform`): Run [`52720121871`](https://github.com/kira-manga/test/actions/runs/52720121871) — **success** (`5m30s`, attempt 1, Desktop JVM compile `163163728066` + Android `localTesting` compile `163163728086`).
    - **Component** (`pos-targeted-ci.yml`, `lane=component`): Run [`52720121859`](https://github.com/kira-manga/test/actions/runs/52720121859) — **success** (attempt 2, **27/27 shards PASSED**; `Wave7RpcCallCountAndLatencyBudgetTest` `0.1s SUCCESS` in `163166958502`; `Concurrent128ClientPollingBenchmarkTest` `24.7s SUCCESS` in `163166958649`; `[15/16]` `77/77` in `163175570477`).
    - **DarwinKit iOS Compile** (`pos-apple-darwinkit.yml`, `mode=ios-compile`): Run [`52720122388`](https://github.com/kira-manga/test/actions/runs/52720122388) — **success** (`9m18s`, attempt 1, `ios_arm64` `163163618994` + `ios_simulator_arm64` `163163618915`).
- [x] **4.3 Clean merge to `main` on both repos + fresh rebuilds of ALL 5 platform apps:**
  - Merged `main` on both repositories (`ukkera/kmp-apps` `0e1ba1ae4648e557ec6e19d941682416f794aa09`, `kira-manga/test` `c5113c7d65bd3a7258dfa85d72aadf006a348f97`; `0` files outside `apps/pos/`, byte-for-byte `diff -ruN` exit `0`) and rebuilt ALL 5 platform apps on attempt 1 with zero failures and zero reruns:
    - **Windows Desktop (Distributable + Test MSIX `0.1.221.0`)**: Run [`52724684498`](https://github.com/kira-manga/test/actions/runs/52724684498) (`success`, `8m58s`), artifact `pos-windows-dist-x64-52724684498-1` (ID `18230890374`, `302.96 MB`).
    - **Windows Service MSI (WiX + Verified `NT AUTHORITY\LocalService` Probe)**: Run [`52726175019`](https://github.com/kira-manga/test/actions/runs/52726175019) (`success`, `1m23s`, job `163183952223`, `phase=concluded`, `master_service=Running`, `medium_integrity_console=true`, `installed=true`, `removed=true`), artifact `pos-windows-fresh-service-test-msi-52726175019` (ID `18230717759`, `152.11 MB`) + verification report `pos-windows-identity-service-52726175019` (ID `18230453746`, `952 B`).
    - **macOS ARM64 + x64 DMG (Hardened Runtime `CodeSignatureFlags(RUNTIME)` verified on BOTH `Contents/MacOS/UkkeraPOS` and `libp2pkit_lan_socket.dylib` in job `163178915952`)**: Run [`52724684498`](https://github.com/kira-manga/test/actions/runs/52724684498) (`success`), ARM64 `pos-mac-dmg-arm64-52724684498-1` (ID `18230271414`, `168.15 MB`), x64 `pos-mac-dmg-x64-52724684498-1` (ID `18229934018`, `169.73 MB`).
    - **Linux DEB + Distributable**: Run [`52724684498`](https://github.com/kira-manga/test/actions/runs/52724684498) (`success`), artifact `pos-linux-deb-x64-52724684498-1` (ID `18230382488`, `303.80 MB`).
    - **Android Fresh APK**: Run [`52724684512`](https://github.com/kira-manga/test/actions/runs/52724684512) (`success`, `4m32s`), artifact `pos-android-fresh-apk-52724684512` (ID `18228534998`, `39.53 MB`).
    - **iOS Release Device `.xcarchive` (`ios_arm64`)**: Run [`52724684405`](https://github.com/kira-manga/test/actions/runs/52724684405) (`success`, `57m38s`), artifact `pos-ios-release-xcarchive-52724684405-1` (ID `18232544652`, `49.09 MB`).
  - *Honest real-device note:* All automated CI and JVM/Android unit benchmarks are verified (cold catalogue `cipher.seal` `130 → 2`, cold empty reopen `cipher.open` `134 → 3`, `Wave7RpcCallCountAndLatencyBudgetTest` `0.1s`, `Concurrent128ClientPollingBenchmarkTest` `24.7s` in Round 5 run `52720121859`). Live wall-clock timings on physical hardware for Android cold `SIGN_IN`/`PAIRING_CONNECT` and Windows `approve_device` remain pending post-install real-device measurement.
