# Ukkera POS — Wave 10 Master Plan (Evidence-Backed Tracker)

> **Strict Completion Rule:** No checkbox below may be marked `[x]` until it is **100% actually finished** AND paired with concrete proof right next to it (file paths, deleted bloat counts, before/after screenshot paths, passing test/benchmark output, or log proof).

- **Base Revision:** `ukkera/kmp-apps` `main` @ `58d4ee43ced6a3144cbdd6b6c18a8b218092494d` · `kira-manga/test` `main` @ `e3f45de391e1170f8537f4c032e2cc56fca38b69`
- **Active Branches:** `fix/pos-wave10-cleanup-perf-brandnew-ui` (`ukkera/kmp-apps`) · `test/wave10-cleanup-perf-brandnew-ui` (`kira-manga/test`)
- **Baseline Codebase Metrics (`58d4ee43`):**
  - Total Kotlin files: **3,385 files** (**991,853 LOC**)
  - Production (`main`) Kotlin files: **1,861 files** (**555,586 LOC**), of which `ui/app` main = **214 files / 66,414 LOC**, `ui/design-system` main = **10 files / 2,122 LOC**, `adapters/app-gateway` main = **251 files / 82,615 LOC**.
  - Screenshot directory (untracked artifact/brain dir — zero binaries committed to git): `/root/.t3/userdata/providers/antigravity/7be9b928ae8cba283f02640839db79b9ad29c4740201527659e873129d9e1991/antigravity-acp/brain/1bccc181-8f69-4c40-b850-8a835e3729e6/wave10-screenshots/`

---

## Phase 0 — Master Plan & Baseline "BEFORE" Screenshots

- [x] **0.1 Create persistent evidence-backed `WAVE10-MASTER-PLAN.md`:** Created at `apps/pos/docs/WAVE10-MASTER-PLAN.md` with baseline codebase metrics (`3,385` `.kt` files / `991,853` LOC) and active Wave 10 branches created from `origin/main` (`58d4ee43` / `e3f45de3`).
- [x] **0.2 Capture baseline "BEFORE" screenshots of the old UI across Desktop (1280×820 & 1366×768), Tablet (768×1024), & Mobile Phone (390×844) × EN LTR + AR RTL:** Captured **64 real Compose PNG screenshots** in 1m 2s (`:ui:app:jvmTest --tests "*OvernightUiTelemetryAndVisualCaptureTest*"`, `BUILD SUCCESSFUL`) saved at `/root/.t3/userdata/providers/antigravity/7be9b928ae8cba283f02640839db79b9ad29c4740201527659e873129d9e1991/antigravity-acp/brain/1bccc181-8f69-4c40-b850-8a835e3729e6/wave10-screenshots/before/` (`42` workspace PNGs + `22` `viewports/` desktop/tablet/phone EN+AR PNGs). Visually inspected key baseline screens (`01_welcome_en.png`, `05_cashier_fast_register_en.png`, `08_orders_quick_controls_en.png`, `11_catalog_guided_stepper_en.png`, `13_inventory_quick_lookup_en.png`, `19_people_employees_en.png`, `phone_390_03_cashier_en.png`, `phone_390_05_orders_en.png`).

---

## Phase 1 — Full Codebase Audit, Bloat Removal & Clean Module/Dependency Architecture (BEFORE Touching UI)

- [x] **1.1 Full POS codebase & module dependency audit:** Completed independent full-module audit across `core/*`, `domain/*`, `adapters/*`, `ui/*`, and `apps/*` (`Gemini 4 Neon High`, saved at `scratch/wave10_phase1_audit.md`), cataloging orphaned module `adapters/local-master-host` (`1,208 LOC`), dead files (`BackupArchive.kt`, `QrCodeView.kt`, `QrCodeMatrixV1.kt`, `LocalSetupModeSelectionScreen.kt`, `PosScreens.kt`), developer/P2P UI (`LocalSetupLanSection.kt`, `LocalSetupFreshDevicePairingScreen.kt`, `LocalSetupFreshPairingActions.kt`, `LocalSetupFreshPairingDetails.kt`, `AppRoute.ConnectionSettings`), duplicate helpers (`CompanyBusinessPublicationPhase.authoringLabel()`), `1,054` dead XML resource lines, and Gradle dependency leaks (`:ui:app` pulling `p2pkit.core` + `cryptography` plugin + duplicate iOS framework; `:apps:ios` pulling `:core:database` + `:adapters:local-rpc` in main).
- [x] **1.2 Delete unused/redundant code & shrink codebase:** Deleted 15 dead/obsolete/developer-P2P files (including entire `adapters/local-master-host/` module), removed dead symbols (`PosInfoBanner`, `CompanyInputs`, 12 dead `Copy.kt` keys, `prewarmPosStringCache`, `localGatewayManagerAuthVerifier`, `invoiceCaptureUiSections`, `fixCommand`, `AppRoute.ConnectionSettings`), consolidated `CompanyBusinessPublicationPhase.authoringLabel()` into `PublicationStatusState.kt`, and swept `1,054` dead XML string lines. **Verified metrics:** `53 files changed, +118 / -5,795 lines` (`-5,677` net lines); total `.kt` files `3,385 → 3,371` (`991,853 → 987,527 LOC`, `-4,326` net Kotlin LOC); `ui/app` main `214 files / 66,414 LOC → 208 files / 63,759 LOC`. Verified via `check-resource-parity.py` (`PASS: 12 Compose XML files, 3589 EN/AR pairs, 0 unresolved refs`) and `./gradlew :ui:design-system:jvmTest :ui:app:jvmTest :adapters:app-gateway:compileKotlinJvm :apps:desktop:compileKotlin` (`BUILD SUCCESSFUL in 6m 37s`).
- [x] **1.3 Clean module/package organization & strict dependency separation:** Unhooked `adapters:local-master-host` from `settings.gradle.kts`; stripped `p2pkit.core`, `cryptography` plugin, and duplicate iOS framework from `ui/app/build.gradle.kts`; stripped unused `:core:database` and moved `:adapters:local-rpc` to `iosTest` in `apps/ios/build.gradle.kts`; added automated architecture boundary test `ui/app/src/jvmTest/kotlin/com/ukkera/pos/app/Wave10ArchitectureBoundaryTest.kt` asserting `:ui:app` has zero P2pKit/cryptography/storage-adapter dependencies, zero `ConnectionSettings`/developer-P2P routes, and zero `local-master-host` references (passed inside `:ui:app:jvmTest`).

---

## Phase 2 — Fix Every Live Wave 9 Bug, UX Blocker & Remaining Bottleneck

- [x] **2.1 Kill all UI / warning flashes (`POS-OPS-038`, `POS-SET-055`, `POS-CAT-015`):**
  - Added `hasConfirmedRecoveryBlocker` to `LocalWorkspaceState.kt` (keeping `recoveryRequired` fail-closed for mutation guards) and wired it into `LocalWorkflowScreens.kt` & `LocalWorkflowResultsAndRecordsSection.kt` — eliminating the `46×` `POS-OPS-038` yellow warning flash on initial `!pendingLoaded` frames.
  - Moved `if (!active) return` to the top of `LocalSetupClosureScreen.kt` and guarded transient null session/attachment frames — eliminating `POS-SET-055` flashes during transitions/sign-out.
  - Treated `!pendingLoaded && !hasConfirmedRecoveryBlocker` as loading (not recovery) in `LocalWorkflowCatalogCardsSection.kt` and suppressed `POS-CAT-015` notice when `loadingOnlyBlocker == true` in `LocalQuickAddProductCard.kt` — eliminating save-transition warning flashes.
  *(Evidence: verified in `Wave10Phase2FlowAndRoleRegressionTest.initialPendingLoadDoesNotTriggerConfirmedRecoveryBlocker` + `CodedNoticesCompletenessGateTest` passing)*
- [x] **2.2 Remove the pointless `"Resume Setup"` intermediate screen/button:**
  - Updated `LocalSetupScreen.kt` to track `unlockedInComposition` and automatically call `controller.resumePresentation()` on entry when returning to a locked setup screen (rendering a centered progress indicator instead of `"Setup paused / Resume setup"`), while still honoring explicit in-session Lock actions (`EmployeePolicyAuthoringRenderedTest.epaC21LockHidesTheProtectedPolicyAndHeadEditor` passes).
  *(Evidence: verified in `Wave10Phase2FlowAndRoleRegressionTest.setupScreenAutoResumesLockedEntryWithoutShowingResumeSetupButton` + `EmployeePolicyAuthoringRenderedTest` passing)*
- [x] **2.3 Strict role-based visibility upfront (zero unauthorized tabs/sub-tabs/actions):**
  - Added presentation-only `LocalSessionUiHints` to `SessionDisplayContext` (`AppDependencies.kt`), populated strictly from `ActivatedLocalPolicy.grants` in `LocalEndpointBranchGateway.kt` (`display(...)`).
  - Wired `uiHints` across all visibility surfaces: `WorkflowPresentationMappings.kt` (`localWorkflows`), `LocalWorkflowScreens.kt`, `LocalWorkflowCatalogCardsSection.kt` (`canAuthorCatalog`), `LocalWorkflowSearchAndFiltersSection.kt` (`SetupClosure`, `RETURNS`, `PURCHASING` sections & `Include costs`, `ORDERS`/`RECEIVING`/`INVENTORY`/`CASH`), `LocalWorkflowQuickControls.kt` (including `LocalOrdersRecordQuickActions` on Order/Sale cards), `LocalWorkflowResultsAndRecordsSection.kt`, and `LocalCashControls.kt`.
  *(Evidence: verified in `Wave10Phase2FlowAndRoleRegressionTest.roleHintsHideUnauthorizedWorkflowsUpfrontForCashier` + `ordersRecordQuickActionsHideUnauthorizedButtonsForCashier` + `Wave9Nav3AndRoleAccessTest` passing)*
- [x] **2.4 Fix `"Add Product → Sell → Warehouse Maze"` & split `POS-REG-002`:**
  - Added genuine Owner-authenticated `provisionDefaultStoreDefaults` in `LocalSetupCoordinator.kt` / `SetupQuickStoreCoordinator.kt` (`localBranchGateway()` exposed on Desktop/Android/iOS `LocalSetupClient`) auto-provisioning active `"Main Store"` (`المخزن الرئيسي`) warehouse + active `SALES_ROUTE` bindings for all 4 `LocalSalesActivity` values on `COUNTER` plus the store's primary activity on `TAKEAWAY`/`DELIVERY` (`DINE_IN` for food).
  - Fixed `LocalConfigurationWorkflow.kt:248` sales route `ACTIVE` default `false → true`.
  - Added optional **Starting stock quantity** (with `10`/`50`/`100` quick chips) + auto-selected **Warehouse picker** directly inside `LocalQuickAddProductCard.kt`, orchestrating genuine `RECEIVING_APPROVE` + `STOCK_OPENING` after SKU activation.
  - Replaced catch-all `POS-REG-002` / `errorBanner: LocalText?` in `LocalCashierRegisterController.kt`, `LocalCashierRegisterScreen.kt`, and `RegisterCheckoutDialogs.kt` with typed `RegisterErrorBanner(PosRegisterErrorReason, LocalText)` across 27 distinct `POS-REG-010..036` codes (including `POS-REG-031` `ORDER_STOCK_OR_ROUTE_UNAVAILABLE` & `POS-REG-032` `SALE_INSUFFICIENT_STOCK`) with structured `PosDiag.warn("cashier.register", "error_banner", ...)` logging.
  *(Evidence: verified in `Wave10Phase2FlowAndRoleRegressionTest`, `CashierRegisterHoldParkAndDiscountTest`, and `CodedNoticesCompletenessGateTest` passing)*
- [x] **2.5 Smooth loading UX across all platforms:**
  - Created `ui/design-system/src/commonMain/kotlin/com/ukkera/pos/app/ui/PosLoadingSkeletons.kt` (`PosSkeletonBlock`, `PosSkeletonCardList`, `PosSkeletonGrid`, `PosContentTransition`) and wired skeletons into `LocalCashierRegisterScreen.kt` (desktop & phone grids), `LocalWorkflowScreens.kt` (initial workflow list load), and `LocalBranchReportScreen.kt` (initial report load).
  *(Evidence: verified in `Wave10Phase2FlowAndRoleRegressionTest.loadingSkeletonsRenderCleanly` + `:ui:design-system:jvmTest` passing)*
- [x] **2.6 Fix remaining real-device performance bottlenecks:**
  - **Android first-time `SIGN_IN` & `PAIRING_CONNECT`:** Batched `open()` via `activeBatchKey` in `AndroidPreallocatedPhysicalSpool.kt`; wrapped `PhysicalCatalogueGeneration.readEntries()` in `withVerifiedKeyBatch` and eliminated duplicate 2nd `readEntries()` + 2nd `force()` on `create = true` via single-pass `establishInitialized` readback verification in `LocalPhysicalAllocationCatalogue.kt`; eliminated redundant 2nd `rpc.connect` on newly created `connecting` deferred, bounded `fetchSelfRegistrationBranchInfo()` to `2_000ms` with `PosDiag` stage timings in `AndroidLocalSetupNativeServices.kt`; cached single `ks.aliases()` snapshot per open in `AndroidLocalClientJournalOwner.kt`.
  - **Windows Master `approve_device` O(N) growth:** Wired verified DPAPI secret caching (`*WithCheckProof`, `symmetricCheck*Verified`, `hmacVerified`) in `DesktopNativeKeyCustody.kt` & `DesktopProvisionerKeysV2.kt` (wiped on `clearTransientSessionMaterial()`); fixed `SelfOwnedCompanyFactsV1` reference-equality cache-miss bug & head-throttle invalidation by keying `VerifiedLedgerIdentity`, `VerifiedBusinessIdentity`, and `VerifiedCatalogBatchIdentity` on canonical `companyBootstrapDigest(bootstrap)` + immutable `LedgerCompanyValidationKey` and comparing canonical `companyBootstrapDigest(postBootstrap) == companyBootstrapDigest(company)` in `retainDevicePairings`/`retainDeviceAdmissions` (`SelfOwnedDesktopCompanyCustodyV2.kt`); replaced O(N²) `singleOrNull` in `validateDeviceAdmissions` with O(N) `HashMap`; added incremental O(1) validation + post-rename cache population in `retainDevicePairings`/`retainDeviceAdmissions`; added O(1) single-action `readActionRecord` in `LocalDeviceAdmissionIntents.kt`.
  *(Evidence: `:core:security:jvmTest --tests "*Wave10MasterPairingPerfTest*"` incl. full 5-phase `retainDevicePairings` + `retainDeviceAdmissions` + tamper regression, `:adapters:sales-store:jvmTest`, `:adapters:app-gateway:jvmTest --tests "*Wave10AdmissionIntentsPerfTest*"` all `BUILD SUCCESSFUL`)*

---

## Phase 3 — True From-Scratch UI/UX Redesign ("Like a Brand-New App") + Fast Multi-Platform Screenshot Loop

- [x] **3.1 Design system rebuilt from scratch (`Astra 6.3 Medium` + `Neon High` auto-fallback):**
  - Rebuilt `UkkeraTokens.kt`, `PosTheme.kt`, `PosPrimitives.kt`, `PosChrome.kt`, `PosLoadingSkeletons.kt`, `AppNavigationChrome.kt`, `UkkeraApp.kt`, `RegisterTicketComponents.kt`, and `LocalWorkflowSearchAndFiltersSection.kt` (Pass 1 rebuilt cleanly under `Gemini 4 Neon High` while Astra hit its ChatGPT usage cap at 22:07Z; Astra 6.3 Medium resumed at 22:36Z and applied 6 finishing UI refinements: exact warm hairline borders `#E6E2DA` & sidebar `#1E232B`, accessible `CheckoutInk` `#061710` on emerald CTAs `>= 4.91:1`, pill chips, sidebar/rail store identity + lock controls, single-row hairline receipt ticket items, solid cobalt phone nav pill, and horizontally scrollable workflow pills).
  *(Evidence: `UkkeraDesignSystemTokensTest` 27 WCAG 2.2 AA contrast checks + `:ui:design-system:jvmTest` PASS)*
- [x] **3.2 Pure `Nav3` one-screen-one-purpose navigation (zero nested screens, zero crammed sub-tabs):**
  - Preserved pure `Nav3` back-stack architecture (`AppRoute` + `AppNavigationHost`), zero nested screens, zero internal back-button traps, and replaced bulky stacked sibling workflow buttons with clean role-filtered segmented pills and top-level navigation.
  *(Evidence: `Wave9Nav3AndRoleAccessTest` + `Wave10Phase2FlowAndRoleRegressionTest` PASS)*
- [x] **3.3 Minimal buttons & minimal plain-language text (EN + AR):**
  - Replaced the verbose Welcome marketing wall with a spacious centered sign-in card; hid idle `"Pending operations — look up by ID"` and `"Advanced lookup by ID"` developer boxes behind subtle muted footer links (`Lookup operation` / `Lookup by ID`) on Catalog, Orders, Stock, Drawer, Purchasing, and People; collapsed secondary Catalog authoring tools under `More catalog tools` behind a single bold `+ Add Product` CTA; 100% EN+AR parity and 100% coded warnings/errors.
  *(Evidence: `check-resource-parity.py` PASS `3,598` EN/AR pairs, `0` unresolved refs; `CodedNoticesCompletenessGateTest` PASS)*
- [x] **3.4 Pickers / dropdowns / chips everywhere instead of manual typing:**
  - Upgraded `WorkflowRecordComponents.kt` (`ScalarEditor`) to render `CHOICE` and `MULTI_CHOICE` fields (`<= 8` choices) as tappable `PosChip` selectors in a `FlowRow`; added quick-tap stock chips (`10`, `50`, `100`) and auto-selected warehouse picker chips in `LocalQuickAddProductCard.kt`; preserved chip pickers across units, tax rules, cash tenders, report presets, and roles.
  *(Evidence: `WorkflowRecordComponents.kt`, `LocalQuickAddProductCard.kt`, `:ui:app:jvmTest` PASS)*
- [x] **3.5 Remove / hide technical settings normal users cannot understand:**
  - Removed `AppRoute.ConnectionSettings`, `ConnectionSettingsScreen`, `LocalSetupLanSection`, `LocalSetupFreshDevicePairingScreen`, and raw CLI `repairCommand` terminal blocks completely; normal Settings & Phone More sheet contain only `Station hardware` (printers/scanners/drawers).
  *(Evidence: `Wave10ArchitectureBoundaryTest` PASS + verified visually in `after/viewports/phone_390_04_more_sheet_en.png` & `after/20_peripherals_settings_en.png`)*
- [x] **3.6 Fast multi-platform "AFTER" screenshots + visual side-by-side review:**
  - Captured **64 real Compose AFTER PNG screenshots** across Desktop (1280×820 & 1366×768), Tablet (768×1024), and Phone (390×844) in both EN LTR and AR RTL (`OvernightUiTelemetryAndVisualCaptureTest` + `Wave4UiPolishAccessibilityTest` `BUILD SUCCESSFUL in 2m 57s`), saved at `/root/.t3/userdata/providers/antigravity/7be9b928ae8cba283f02640839db79b9ad29c4740201527659e873129d9e1991/antigravity-acp/brain/1bccc181-8f69-4c40-b850-8a835e3729e6/wave10-screenshots/after/`.
  - Visually inspected 18+ AFTER screenshots side-by-side against BEFORE (`01_welcome_en`, `02_branch_signin_en`, `05_cashier_fast_register_en`, `06_cashier_pay_cash_modal_en`, `07_cashier_completed_receipt_en`, `08_orders_quick_controls_en`, `10_cash_drawer_controls_en`, `11_catalog_guided_stepper_en`, `13_inventory_quick_lookup_en`, `14_purchasing_en`, `16_food_dining_en`, `18_reports_utc_presets_en`, `19_people_employees_en`, `20_peripherals_settings_en`, `viewports/desktop_1366_01_cashier_ar`, `viewports/tablet_768_01_cashier_ar`, `viewports/phone_390_03_cashier_en`, `viewports/phone_390_04_more_sheet_en`, `viewports/phone_390_05_orders_en`, `viewports/phone_390_07_people_ar`), caught & fixed two real micro-polish issues (1366×768 sidebar vertical density + phone bottom-bar focus ring inset), and re-verified updated PNGs.

---

## Phase 4 — Mandatory Brand-New Independent Verification, Full 4-Lane CI, Merge & All 5 Platform Builds

- [ ] **4.1 Brand-new independent verification subagent (zero prior bias):**
  - Audits EVERY requirement, `WAVE10-MASTER-PLAN.md`, BEFORE vs. AFTER screenshots, full diff, scope (`0` files outside `apps/pos/`), byte-for-byte mirror parity, and CI results; loops until **`PASS — 100% Complete, Verified Against All Requirements, 0 P0 / 0 P1 / 0 P2`**.
  *(Evidence: verbatim PASS verdict + SHA)*
- [ ] **4.2 All 4 CI lanes 100% GREEN on `kira-manga/test` (`fast`, `platform`, `component` 27/27 shards, `ios-compile`):**
  *(Evidence: all 4 GitHub Actions run IDs, URLs, `headSha`, and 27/27 shard confirmation)*
- [ ] **4.3 Clean merge to `main` on both repos + fresh builds of ALL 5 platform apps:**
  - Windows Service MSI + Windows Distributable/Test MSIX, macOS ARM64 (Hardened Runtime `0x10000` verified) + x64 DMG, Linux DEB, Android Fresh APK, iOS Release Device `.xcarchive`.
  *(Evidence: merged `main` SHAs + all 5 platform artifact IDs/URLs + verification logs)*
