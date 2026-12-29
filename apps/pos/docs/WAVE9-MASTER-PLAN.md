# Ukkera POS — Wave 9 Master Plan

**Product branch:** `fix/pos-wave9-nav3-redesign-audit-notices` (from `ukkera/kmp-apps` `main` @ `428efac0267c43062c6e7109c2958b084fdd3d77`)  
**Mirror branch:** `test/wave9-nav3-redesign-audit-notices` (from `kira-manga/test` `main` @ `d45dd85788e9a35670581bb7500091a73dc7fe7d`)  
**Scope rule:** Strictly inside `apps/pos/` in `ukkera/kmp-apps` (`0` files outside `apps/pos/`); byte-for-byte `apps/pos/` parity in `kira-manga/test` with root `SOURCE-REVISION.txt`. Never touch `/root/projects/ukkera/kmp-apps-pos`, `PR #808`, or Queue.

---

## Workstream 1 — 100% Unique Coded Warnings/Errors & Automated CI Gate
- [x] **1.1** Assign a unique `POS-*-###` code + explicit `screen` tag to ALL remaining `193` uncoded caution/error `Notice(...)` call sites (and every warning/error banner/alert component in the redesigned UI) — **`0` `UNCODED` notices anywhere in the codebase**.
- [x] **1.2** Eliminate / calm down all unnecessary yellow `caution = true` banners on healthy screens (`Orders`, `Drawer`, `Catalog`, `Stock`, `Purchasing`, `Setup`, `People`, `Start`).
- [x] **1.3** Add an automated CI test gate (`CodedNoticesCompletenessGateTest`) that statically scans ALL non-test Kotlin UI sources under `apps/pos/ui/` and **fails CI** if:
  - any caution/error `Notice` (or replacement banner/alert composable) lacks an explicit `POS-*-###` code (inline or parameter) or `screen` tag, OR
  - any two distinct messages reuse the same code.

## Workstream 2 — Fix All 3 Live Wave 8 Bugs
- [x] **2.1** **macOS `INVENTORY` opening `Orders` → `POS-NET-02`:** Stop mapping `RpcFailureKind.Unauthorized` to `LocalServiceProblem.UNAVAILABLE` (`POS-NET-02`). Map `Unauthorized` cleanly to `LocalServiceProblem.DENIED` (dedicated permission-denied code, never a network error) AND hide/filter unauthorized destinations by role in navigation.
- [x] **2.2** **Windows Detailed Product Form (`catalog.full_form`) `statusLoaded=false` / `POS-CAT-14`:** Automatically load catalog publication status when opening the Detailed Product screen (with clean loading vs error feedback) so "Add New Product" enables immediately.
- [x] **2.3** **Windows Quick Add first-try `stage_uncertain` (`POS-CAT-08`) + stray `POS-NET-01` flashes on `workflow.live`:** Fix the root cause of `stageActivation` returning `Uncertain` on first submit and eliminate stray `POS-NET-01` flashes during normal local Master operations.

## Workstream 3 — Brand-New POS UI Redesign From Scratch (`Astra 6.3 Medium` + `Opus 5.6 High` continuation)
- [x] **3.1** Consult official `Navigation 3` (`Nav3` `1.1.2` / `1.1.7` + `lifecycle-viewmodel-navigation3 2.11.0`) documentation and implement navigation strictly by the book: typed `NavKey` routes, clean state-driven back stack, proper `entryProvider`, `rememberDecoratedNavEntries`, `rememberSaveableStateHolderNavEntryDecorator`, `rememberViewModelStoreNavEntryDecorator`, native `NavDisplay` + `NavigationBackHandler`, platform-native back handling across Android, iOS, macOS, Windows, and Linux — zero hacked manual back stacks or broken Back behavior.
- [x] **3.2** **Zero "Screen Inside a Screen" & Zero Overcrowded Screens:** Every screen has ONE clear, obvious job. Split every overloaded multi-card dashboard / nested tab / expandable technical wall into clean, dedicated separate `Nav3` screens:
  - Entry / Start / Branch Sign-In (reactive auto-unlock + non-blocking Reconnecting/Offline banner with inline Retry + "Update Master IP / Port", zero re-pairing)
  - Store Setup & Guided Pairing (strictly monotonic 5-step progress `0 → 1 → 2 → 3 → 4`, dedicated screens per step/tool, zero nested sub-screens)
  - Adaptive Workspace Shell (role-filtered destinations, Desktop top-bar Refresh without sign-out, clean language toggle EN/AR with full RTL parity)
  - Cashier Register (dedicated clean register screen; separate Nav3 screens for Shift/Drawer, Orders List, Order Detail, Food/Kitchen)
  - Catalog (Products List screen → separate pushed Nav3 screens for Quick Add Product, Detailed Product Form, Price Policy, Food/Kitchen Setup, Return Rights, Catalog Release, Serial Registration)
  - Inventory/Stock & Purchasing (dedicated list → detail/action Nav3 screens)
  - People, Devices, and Store Setup Closure (dedicated separate screens, zero multi-section walls or nested tabs)
  - Reports (dedicated screen)
- [x] **3.3** **Brand-New Modern Design System (`ui/design-system`):** Fresh, cohesive, non-technical visual language (typography, colors, spacing, cards, lists, buttons, banners) with zero developer/crypto/audit jargon anywhere in English or Arabic.
- [x] **3.4** **Built-In `PosDiag` Telemetry & Coded Notices:** Every screen open, navigation transition, button tap, disabled-button reason, and coded warning/error (`POS-*-###` + `screen`) emits structured `PosDiag` telemetry with zero PII/secret leakage.
- [x] **3.5** **Zero Extra RPC Fan-Out & Full Frozen Test Compatibility:** Preserve all Wave 7/8 latency/RPC call-count budgets (`Wave7RpcCallCountAndLatencyBudgetTest`, `Concurrent128ClientPollingBenchmarkTest`) and all frozen independent UI tests without weakening assertions.

## Workstream 4 — Dual Full-Project Deep Audit & Cross-Coordination (`Opus 5.6 High` + `Neon High`)
- [x] **4.1** Run independent end-to-end audits across all modules (`core/*`, `adapters/*`, `ui/*`, `apps/*`) by **Opus 5.6 High** and **Neon High** with active cross-communication between both auditors and the coordinator.
- [x] **4.2** Reconcile all findings into a concrete action list (appended below once audits complete) and feed all UI/Nav3/state recommendations into **Astra 6.3 Medium** / **Opus 5.6 High**.
- [x] **4.3** Fix every confirmed bug, race condition, silent error path, latency bottleneck, and unnecessary complexity/abstraction surfaced by both auditors, with regression tests.

## Workstream 5 — Remaining Real-Device Latency Targets
- [x] **5.1** **Android first-time `SIGN_IN` (`23.4 s` local `AndroidKeyStore` TEE enrollment churn on Kirin 710A):** Eliminate redundant TEE key generation/witness churn during initial client enrollment without weakening hardware key custody.
- [x] **5.2** **Windows Master `approve_device` (`5.4–12.1 s`) & cold `LOGIN` (`~785–1,070 ms`):** Bring cold `LOGIN` under `< 500 ms` and drastically speed up pairing approval (`approveMs` + `admitMs`).
- [x] **5.3** Verify `Wave7RpcCallCountAndLatencyBudgetTest` and `Concurrent128ClientPollingBenchmarkTest` remain 100% green.

## Workstream 6 — Mandatory Final "No Half-Done Work" Verification Loop
- [ ] **6.1** Spawn a fresh, independent final verification agent to audit the entire codebase and diff against every single item in this Master Plan:
  - `0` uncoded warnings/errors anywhere + CI gate actively enforces it
  - `0` "screen inside a screen" patterns or overcrowded screens; `Nav3` strictly by the book
  - Every `Opus 5.6 High` + `Neon High` finding fixed and tested
  - Latency targets verified
  - `0 P0, 0 P1, 0 P2`, zero regressions
- [ ] **6.2** Loop fixes + re-verification until the final verifier gives unambiguous **`PASS — 100% Complete, 0 P0, 0 P1, 0 P2`**.

## Workstream 7 — Full CI, Merge & Fresh 5-Platform Builds
- [ ] **7.1** All CI lanes 100% GREEN on `kira-manga/test` (`fast`, `platform` Desktop + Android, `ios-compile`, **27/27 component shards**, `CodedNoticesCompletenessGateTest`, `Nav3`/UI tests, latency & 128-client benchmarks).
- [ ] **7.2** Merge cleanly to `main` on both `ukkera/kmp-apps` and `kira-manga/test` with byte-for-byte `apps/pos/` parity.
- [ ] **7.3** Build fresh verified packages for all 5 platforms (Windows MSIX + Service MSI, macOS ARM64 Hardened-Runtime-verified + x64 DMG, Linux DEB, Android APK, iOS Release `.xcarchive`) and deliver final report + 2 ready-to-copy clean-install messages.

---

## Reconciled Findings Log (Opus 5.6 High + Neon High + Astra 6.3 Medium)

### P0 Core Foundations (Fix First — Prerequisite for Nav3 UI Rebuild)
- [x] **P0-1 (Transient `Busy`→Sign-Out):** `LocalEndpointBranchGateway.kt:552`, `DesktopMasterEmployeeGateway.kt:139-192`, `UkkeraRuntime.kt:570-624` — single `Busy` (`RETRY_LATER`) / `OperationUnavailable` check signs employee out and wipes drafts. Fix: preserve session & drafts with non-terminal `sessionReconnecting` state on `RETRY_LATER` / `OperationUnavailable`; keep fail-closed sign-out on authoritative `Denied`, `SESSION_ENDED`, `STORAGE_UNCERTAIN`, identity mismatch, or `UNAVAILABLE`.
- [x] **P0-2 (Guard Revision Wiping Workflow Page / Stray `POS-NET-01`):** `AppNavigator.kt:272-288` bumps `revision` on guard/draft changes (required by `NativeShellUiTest`), causing `LocalWorkflowController.kt:388, 653` to enter `discardStaleNavigation()` and flash `POS-NET-01`. Fix: add `structuralRevision` + `isStructurallyCurrent()` to `AppNavigator` and use it in `LocalWorkflowController` so guard changes never invalidate in-flight reads or erase forms.
- [x] **P0-3 (Tab Switch / Push Destroying Entry State):** `AppNavigator.kt:382, 418` calls `clearLocalEntry()` on `SelectArea` and `Push`, wiping controllers & drafts while entries remain in the back stack. Fix: add `beforeEntryPause` on `AppNavigator` for tab switches & pushes (pausing background polling & physical terminals without closing controllers/drafts), reserving `beforeEntryDeparture` (`clearLocalEntry`) for pop, root replacement, reconcile removal, exit, and close.
- [x] **Bug A (`INVENTORY` → `Orders` → `POS-NET-02`):** Remove `CATALOG_READ` from `AppArea.CASHIER`/`ORDERS` and `CASH_CONFIGURE` from `AppArea.DRAWER` (`LocalEndpointBranchGateway.kt:1245-1256`); add `LocalRpcChangesScope.unavailable` (`SERVICE_BUSY`) on Master (`LocalRpcMasterSessionIngress.kt:854`) so transient `UNAVAILABLE` never collapses into SDK `Unauthorized`; map `RpcFailureKind.Unauthorized` on a still-`Current` session in `LocalEndpointWorkflowGateway.kt:1203` to `LocalServiceProblem.DENIED` (`POS-AUTH-01`, never `POS-NET-02`).
- [x] **Bug B (`catalog.full_form` stuck on `POS-CAT-14`):** Explicit `Idle / Loading / Ready / Blocked / Failed(retry)` state machine owned in ViewModel/entry across all 6 publication screens; reads check entry ownership (not guard-sensitive revision); never show blocked before first status settles.
- [x] **Bug C (Quick Add `stage_uncertain` `POS-CAT-08` + Stray `POS-NET-01`):** Serialize `LocalCompanyBusinessPublications` with `RoomRuntimeHistoryOwner.serialPublicationLoan` via `AndroidOriginalLocalClient.serializeBusinessPublications` so `companyPublications` never races `room.roomFrame != null`; fix pre-write `stageActivation` catch blocks across all publication gateways to return `NotStaged` + log stage/reason; add `PosDiag.warn` logging in `DesktopMasterEmployeeGateway.kt` catch blocks.

### P1 Defects & Notice Format
- [x] **P1-1:** Update `EXISTING_CODE_REGEX` (`PosUiNoticeCodes.kt:84`) and `INLINE_POS_CODE_REGEX` (`PosPrimitives.kt:207`) from `\d{2}` to `[A-Z]{2,8}-\d{2,3}` so frozen 2-digit service codes AND new 3-digit presentation codes (`POS-*-###`) both work cleanly without `UNCODED` fallback.
- [x] **P1-2:** Mandatory coded warning/error presentation (`PosProblem` / `PosProblemBanner` + `CodedNoticesCompletenessGateTest`) with `0` `UNCODED` notices and calm healthy screens.
- [x] **P1-3:** Log caught exceptions in `PairedDeviceRemotePhysicalOwners.kt:349` and `DesktopMasterEmployeeGateway.kt:205-605`.
- [x] **P1-4:** Avoid holding `journal.requests` across network polling I/O in `LocalEndpointWorkflowGateway.readUpdates`.

### Real-Device Latency Fixes (Workstream 5)
- [x] **5A (Android First-Time `SIGN_IN` — 23.4s → < 1.5s):** Inspect hardware key once before & after `initializeCatalogue` / `createPhysicalSpool` batches in `AndroidPreallocatedPhysicalSpool` (cutting 260 KeyStore/KeyInfo Binder IPCs to 2 while preserving per-cell TEE `Cipher.doFinal()` + fresh IV + nonce uniqueness check); eliminate redundant `aliases()` scans & 130 empty-leaf `Os.fsync()` stalls in `AndroidDistributedRetailPhysicalRecording`; retain synchronous `retailPhysicalBinding?.attach(journal)` during `SIGN_IN` with `remote_physical_attach_completed` stage-timing telemetry to preserve all frozen LAN crash/offline/recovery invariants.
- [x] **5B (Windows `approve_device` & Cold `LOGIN` — ~1s → < 500ms):** Eliminate per-write `RegFlushKey` churn in `DesktopMasterClientJournalCustody` via owner-only DPAPI-key-AEAD `.heads.v2` sidecar with `FlushFileBuffers` + `MOVEFILE_WRITE_THROUGH` (plus atomic cache rollback on persistence failure); fix `SelfOwnedDesktopCompanyCustodyV2.signDevicePairingEndorsement` to use `preRead*` params while keeping fresh post-sign verification; eliminate double `records()` scans in `LocalDeviceAdmissionIntents`; invoke `SelfOwnedColdStartPrewarmer.prewarmOnce()` asynchronously on Desktop Master startup; add stage-timing `PosDiag` telemetry.
