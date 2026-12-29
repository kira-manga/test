# Wave 7 Master Execution Plan — `< 500 ms` End-to-End, 128-Client Scalability, Reconnect UX & UI Fixes

> **Branch:** `fix/pos-wave7-sub500ms-128clients-ux` (strictly scoped to `apps/pos/`)
> **Hard Target:** `< 500 ms` end-to-end per complete user-facing action (UI trigger → client orchestration → LAN transport → Master auth/DB → response → UI settle) across Windows, macOS, Linux, Android (including mid-range ARMv8), and iOS — with up to **128 concurrent active clients** polling automatically without throttling or crippling background refresh.

---

## Status Legend
- `[ ]` Pending
- `[~]` In Progress
- `[x]` Implemented & Verified

---

## 0. Upstream Transport Coordination (`p2pKit/P2pKit#671`)
- [x] **0.1** Filed upstream issue [p2pKit/P2pKit#671](https://github.com/p2pKit/P2pKit/issues/671) with verified `0.9.1` (`1b3d99188`) evidence.
- [x] **0.2** P2pKit agent merged PR `#672` (`be43395471a7b9983379c11658070949e7ff1f4e`, auto-closing `#671`), verified `< 15 ms` median RTT under 200 ms simulated Windows JDK 17 OS snapshots, and published official `io.github.p2pkit:*:0.9.2` to Maven Central (run `52391602227`).
- [x] **0.3** Consumed official `io.github.p2pkit:*:0.9.2` in `apps/pos/gradle/libs.versions.toml` across all 5 platforms.

---

## 1. End-to-End Latency (`< 500 ms`) & 128-Client Concurrent Scalability
- [x] **1.1** Eliminated redundant `CURRENT` calls during Sign-In (`LocalEndpointBranchGateway` `REMOTE_BUSINESS` + `UkkeraRuntime` 15s initial monitor delay).
- [x] **1.2** Eliminated redundant `CURRENT` calls on screen/tab switches & background polls (`EndpointSession.freshCachedView` 15s TTL + `onInvalidateCachedView` on `DENIED`/`SESSION_ENDED`/`CURSOR_EXPIRED`).
- [x] **1.3** Eliminated double `snapshot` + `snapshot-batch` RPCs on cold tab opens (`LocalWorkflowReadViewCoordinator` consumes coherent single-cut discovery snapshots directly).
- [x] **1.4** Eliminated double Room query on `LAN_BUSINESS` reads/snapshots/pulls (`LocalMasterChangesBatch`, `AtomicMasterChangefeedReader`, `LocalRpcSessionRegistry`, `LocalRpcMasterSessionIngress` generation+clock-fenced prefetch handoff).
- [x] **1.5** Switched Android API 26+ PBKDF2 to native C/ARMv8 Conscrypt/BoringSSL (`AndroidNativePasswordKeyDerivation.kt`).
- [x] **1.6** 128-client concurrent polling scalability (`workers = 8`, `maximumQueuedRequests = 512`, `maximumConcurrentAuthentication = 256`, `maxSessions = 512`, `accessVerificationWaiters = 256`, ingress caps `256`/`512`).
- [x] **1.7** **Tier 2A** generation-fenced, secret-free RAM verified session cache (`RoomLocalSecurityStore`, `RoomLocalAuthenticationService`, `RoomLocalAccessPrincipalVerifier`, `LocalMasterSecurity`) cleared before/after every security write and gated on `currentHistoryGeneration` + monotonic clock expiry.
- [x] **1.8** **Tier 2B** interactive employee password KDF lowered to `100,000` PBKDF2 iterations (`Password.kt`) while preserving backwards compatibility with existing `600,000`-iteration hashes and updating boundary tests.

---

## 2. Pairing, Connect & Account-Creation Speedups
- [x] **2.1** Eliminated duplicate `pos.registration.branch-info` RPC per connect (`LocalRpcOriginalClientOwner` per-factory cache).
- [x] **2.2** Decoupled Master pairing/admission from background polling contention (`workers = 8`, RAM session cache, 128-client ingress headroom).
- [x] **2.3** Adaptive fast initial self-registration status polling (`500 ms` first 30s, then `1,500 ms` in `SetupSelfRegistrationCoordinator`).

---

## 3. Reconnect, Sleep Resilience & LAN IP-Change UX (Plan A–F)
- [x] **3.1** Reactive `SignInScreen` auto-unlock via `BranchUiGateway.configuredFlow` (`AppDependencies`, `LocalClientPublication`, `LocalEndpointBranchGateway`, `EntryScreens.kt`).
- [x] **3.2** Android Master `PARTIAL_WAKE_LOCK` + `WifiLock` (`AndroidManifest.xml`, `AndroidMasterHostingWakeLockOwner.kt`, `AndroidLocalBranchService.kt`).
- [x] **3.3** Fast foreground-resume liveness probe (`probeLanClientLiveness()` in `SetupLanAttachmentCoordinator`, wired to Android `MainActivity.onResume` & iOS `IosPosSceneHost.resumeForForeground`).
- [x] **3.4** Non-blocking Reconnecting / Offline banner with inline Retry + "Update Master IP / Port" dialog (`UkkeraApp.kt`, Android/iOS/Desktop hosts).
- [x] **3.5** Mid-write drop auto-verification extended to `NotConnected` / `Closed` when `executionEvidence in {MayHaveExecuted, HandlerFinished}` via read-only `lookup(operationId)` (`LocalEndpointWorkflowGateway.kt`).
- [x] **3.6** Master LAN IP/Port change recovery without re-pairing (`recoverLanClientWithEndpoint` across `LocalSetupContract`, `LocalSetupCoordinator`, `SetupLanAttachmentCoordinator`, `LocalSetupLanSection`, `UkkeraApp`).

---

## 4. UI Navigation & Setup Progress Fixes
- [x] **4.1** Top Back button & Android `BackHandler` fixed across Manage Devices, Add Employee, Staff Permissions, and Guided/Advanced Pairing so Back returns cleanly to the previous screen / Setup instead of Entry.
- [x] **4.2** 5-step strictly monotonic Setup Wizard progress (`quickStoreProgressStep` in `LocalSetupContract` / `SetupQuickStoreCoordinator` + fallback work mapping in `LocalSetupWizardSteps` + high-water guard in `LocalSetupScreen`).

---

## 5. End-to-End Full-Action Tracing & Deep Diagnostics
- [x] **5.1** Multiplatform `PosActionTrace` (`action.trace`) wired across `SIGN_IN`, `TAB_READ`, `WRITE_SUBMIT` and every control & business RPC client call (`LocalRpcFactoryOwner`, `LocalMasterClientRpcBridgeV1`).
- [x] **5.2** Master ingress `rpc.master.ingress.slow_stage` (`>= 200 ms`) across session, auth, business, and self-registration ingress callbacks.

---

## 6. Automated Regression Gates & Stress Benchmarks
- [x] **6.1** `Concurrent128ClientPollingBenchmarkTest` (128 simultaneous polling clients + live interactive Login/Read/Write/Revocation, asserting 0 failures and `< 500 ms` p95).
- [x] **6.2** `Wave7RpcCallCountAndLatencyBudgetTest` (exact RPC counts for Sign-In, cold tab, warm tab, revocation invalidation, `PosActionTrace`, and `< 500 ms` budget).
- [x] **6.3** `Wave7ReconnectAndEndpointRecoveryTest` + `Wave7UiBackStackAndReactiveSignInTest.signInScreenReactivelyUnlocksWhenConfiguredFlowBecomesTrueAfterReconnect`.
- [x] **6.4** `LanClientNetworkReselectionRecoveryTest` Scenario 3B (`recoverLanClientWithEndpoint` without re-pairing + `probeLanClientLiveness()`).
- [x] **6.5** `AndroidMasterHostingWakeLockOwnerTest` (CPU + Wi-Fi WakeLock acquisition, idempotency, and guaranteed exception-safe release).
- [x] **6.6** `Wave7UiBackStackAndReactiveSignInTest` (rendered Compose tests for top Back on Manage Devices, Add Employee, Staff Permissions).
- [x] **6.7** `Wave7UiBackStackAndReactiveSignInTest.quickStoreFiveStepWizardProgressIsStrictlyMonotonicAcrossAllPhases`.

---

## 7. Multi-Pass Independent Verification Loop & Final Builds
- [x] **7.1** 10-pass independent verification loop complete on P2pKit `0.9.2` (`84c3f9e6e` / `6b116b67`):
  - Independent Adversarial Review (Agent 2I): `PASS — 0 P0, 0 P1, 0 P2 | High-impact remaining latency bottlenecks: NONE`
  - Fast lane (`52413541750`): 491/491 suites GREEN
  - Platform lane (`52413541321`): Desktop JVM + Android `localTesting` GREEN
  - Apple iOS compile (`52413541329`): `ios_arm64` + `ios_simulator_arm64` GREEN
  - Full 27-shard Component lane (`52416203930` attempt 2): 27/27 shards GREEN (including `FrozenLanD03D08R04ThreeProcessNativeSupportingTest` 3/3 & `LocalMasterRpcPhysicalRegistryClassificationTest` 2/2)
  - 128-Client Concurrent Benchmark (`52392257352`): `clients=128 totalPolls=314 failures=0 currentP50=6ms currentP95=49ms pullP50=6ms pullP95=180ms interactiveLogin=100ms interactiveRead=83ms interactiveWrite=75ms`
- [~] **7.2** Merge to `main` and build all 5 platform apps (Windows Service MSI, macOS arm64/x64 DMG, Linux DEB, Android APK, iOS Release `.xcarchive`).
