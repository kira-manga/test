# Ukkera POS — Wave 8 Master Plan

**Branch (product):** `fix/pos-wave8-ux-android-macos-refresh` (from `main` @ `737841719`)  
**Branch (CI/packaging mirror):** `test/wave8-ux-android-macos-refresh` (from `main` @ `28fe1357`)

## Workstream 1 — Add Product Disabled-Button Fix & Clean Dedicated Catalog Views
- [x] **1.1** Fixed `LocalQuickAddProductCard` disabled-button root cause (removed unnecessary `state.page != null` gating, normalized comma/dot decimals, added explicit plain-language inline blockers with `[POS-CAT-..]` codes + one-click Refresh on pending recovery).
- [x] **1.2** Fixed `LocalCompanyCatalogPublicationCard` defaults (`14% VAT Included` pre-selected on Add New Product + explicit `[POS-CAT-10]` missing-field checklist so users never guess why Save is disabled).
- [x] **1.3** Replaced the cluttered Catalog "Advanced Tools" multi-card pile with clean, dedicated full-screen sub-tabs (**Products**, **Add Product**, plus only configured authoring tabs) hiding unavailable tabs and focusing the selected tool cleanly.

## Workstream 2 — Windows Master Top Refresh Sign-Out Bug
- [x] **2.1** Fixed `DesktopMasterEmployeeService.checked(explicitRefresh = true)` to accept valid `s.refresh()` attachment rotations (`ownerId` unchanged, `generation` incremented) instead of closing the session.
- [x] **2.2** Fixed `DesktopMasterEmployeeGateway.Session.checkCurrent("refresh")` to propagate the rotated `LocalSessionAttachmentKey` into `key.value` instead of calling `deny()`.
- [x] **2.3** Added `DesktopMasterEmployeeRefreshTest` proving explicit refresh rotates `attachmentKey` cleanly and foreign `ownerId` still fails closed.

## Workstream 3 — Android Local `AndroidKeyStore` TEE Churn Fix (`< 500 ms` Actions)
- [x] **3.1** Optimized `AndroidClientJournalEnvironment.requireCurrent()` (60s TTL full observation + fast `myUid()` + `user.isUserUnlocked` hot path, eliminating 15+ Binder IPCs per journal op).
- [x] **3.2** Cached immutable `inspectClientJournalKey()` results, `SecretKey` handles, and `keyNames()` aliases per open `AndroidClientJournalNative` instance + added `slow_keystore_op` `PosDiag` logging.
- [x] **3.3** Added nanosecond-stat-verified read-through cache in `ProtectedClientReadViews` (`BACKGROUND_POLL` local `< 5 ms`), app-private atomic `.rvh` head markers for `READ_VIEWS_V1`, and hardware-backed `AndroidKeyStore` AES-256-GCM AEAD-authenticated `.heads` sidecars for `CREDENTIALS`/`INTENTS`/`ACTOR_ALLOCATIONS` (owner-approved speed-first mobile `< 500 ms` trade-off: eliminates per-write TEE KeyGen/DeleteKey churn while retaining hardware-backed AEAD authenticity, atomic fsync anti-rollback, post-lock loading with `fstat == lstat` verification, and seamless one-time Wave 7 migration).

## Workstream 4 — Cold `LOGIN` Under `< 500 ms` Across All Platforms
- [x] **4.1** Eliminated redundant post-PBKDF2 `requireDataNative()` DPAPI/CNG state read in `AndroidSelfOwnedLocalSecurity.verifyPassword()` + added `slow_verify` `PosDiag` telemetry.

## Workstream 5 — macOS `CompetingActiveInterfaces` / `macNativePolicy` Fix (`P2pKit 0.9.2`)
- [x] **5.1** Wired P2pKit `0.9.2` (`samples-v0.9.2` SHA-256 verified) official macOS ARM64 `MacLanBinding` (`libp2pkit_lan_socket.dylib`, `developer-id-v1` + `expectedTeamId`) into `build-macos-desktop-linux.sh`, `assemble-macos-desktop.py`, and `pos-desktop-native.yml` with post-signing `rcodesign` Team ID verification.

## Workstream 6 — Full-Project UI/UX Simplification & Plain-Language Coded Warnings
- [x] **6.1** Added centralized `PosUiNoticeCodes` (`[POS-CAT-..]`, `[POS-AUTH-..]`, `[POS-NET-..]`, `[POS-SET-..]`, `[POS-STR-..]`, `[POS-SYS-..]`, etc.) and wired `Notice(...)` + `localProblem(...)` + `localReadProblem(...)`.
- [x] **6.2** Rewrote developer/cryptographic/audit jargon across `strings.xml`, `strings_setup.xml`, `strings_admin.xml`, `strings_food.xml`, and `strings_workflow.xml` into clear everyday shop-employee English & Arabic copy.
- [x] **6.3** Simplified `LocalSetupClosureScreen` (removed spammy caution pills on healthy screens, tucked 8 SHA-256/UUID fields behind collapsed "Support & technical details").

## Workstream 7 — 100% Comprehensive Structured `PosDiag` Logging
- [x] **7.1** Wired `PosNoticeTelemetry` (every displayed caution/error/coded `Notice` streams to `PosDiag`), `ui.nav.route_changed` in `AppNavigationHost`, `ui.session.*` in `UkkeraRuntime`, `ui.workflow.*` in `LocalWorkflowController`/`WorkflowLiveReadCoordinator`, `catalog.quick_add.*` / `catalog.full_form.*`, `desktop.ipc.*`, `security.password.slow_verify`, and `android.journal.native.slow_keystore_op`.

## Workstream 8 — Verification, Dual-Specialist Review Loop & 5-Platform Delivery
- [x] **8.1** Added `DesktopMasterEmployeeRefreshTest` and `Wave8UiCatalogAndNoticesTest`.
- [ ] **8.2** Run dual independent adversarial review loop (**Agent 2: Code/Security/Latency** + **Agent 4: UI/UX & Warnings/Logging**) until BOTH pass with `0 P0, 0 P1, 0 P2`.
- [ ] **8.3** Run **Agent 3 (DeepSeek V4.1 Flash)** across all 4 CI lanes (`fast`, `platform`, `ios-compile`, `component` 27/27 shards) until 100% GREEN.
- [ ] **8.4** Merge to `main`, build all 5 platform apps, and deliver final report + clean-install messages.
