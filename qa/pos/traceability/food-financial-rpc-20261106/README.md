# FOOD CASH financial RPC — 6 November 2026

Owners: [#26](https://github.com/ukkera/kmp-apps/issues/26) /
[#59](https://github.com/ukkera/kmp-apps/issues/59). Source: base
`a190924af2c8b220dc0da3f82d6bfd273436b484` plus the production and test changes
committed with this record. The GitHub Issues link that integrated commit.

**Status: source-integrated, reviewed, compiled and supporting-tested; not a
complete native/admitted-RPC financial workflow.** The independent
[FFRC-001–032 specification](../../designs/food-financial-rpc-v1/cases.md), frozen
version **1.0.0**, remains unchanged. No whole FFRC case is qualified by the
supporting results below.

## Integrated scope

- Explicit, connection-fixed `FOOD_CASH_FINANCIAL` selection and version-1
  `pos.food-cash-financial.read`, `.execute` and `.lookup` procedures. An existing
  `FOOD_CHECKS` attachment is not upgraded.
- Only normalized `sales.food.stock` /2 BeginCollection and FinalizePaid, and
  `sales.food.payment` /1 ApplyOriginal. Physical Start, caller RecordOriginal,
  resolution, refunds, approvals, Draft/Add/Send and legacy financial fallback
  are excluded.
- Bounded own check/collection/payment reads, compatible check-kitchen /1–3 and
  exact empty normalized-stock discovery. Paid Receipt retains its separate
  scoped `RETURN_RECEIPT_LOOKUP`; it is not incorrectly restricted to its cashier.
- Current Master admission and retained-result authorization use the installed
  command/source providers. Lookup preserves the original identity and does not
  reprepare, execute, capture cash or infer old ownership from current rows.
- Shared gateway, restricted workspace, review/Stage/Submit, pending/original
  recovery and durable client-result-before-application-ACK handling. Existing
  form1 journal formats remain unchanged; Apply stores its canonical recording
  selector, not a fabricated native capability or a new journal sidecar.
- Android LAN setup maps the explicit selection to the shared profile. This
  increment does not supply new Apple/Windows native composition.

[Behavioral contract](../../contracts/LOCAL-FOOD-CASH-FINANCIAL-RPC.md) defines
the complete allowlist, permissions and failure boundaries.

### Main source entry points

Paths are relative to `apps/pos`.

| Boundary | Source |
|---|---|
| Shared protocol and Master | `core/database`: `LocalMasterFoodCashFinancialRpcProtocolV1`, `LocalMasterRpcBusinessAccess`, `AtomicMasterStore` |
| Actual RPC registration/selection | `adapters/local-rpc`: `LocalRpcMasterSessionIngress`, `LocalRpcRemoteDirectoryClient` |
| Original business-source authorization | `adapters/sales-store`: `LocalFoodCashFinancialRpcRetainedSourcesV1`, `LocalFoodStockBridge`, `LocalFoodPaymentHandler` |
| Shared client workflow | `adapters/app-gateway`: `LocalFoodCashFinancialWorkflow`, `LocalFoodCashFinancialMembership`, `LocalFoodCashFinancialOriginals`, `LocalEndpointWorkflowGateway` |
| Shared presentation and setup | `ui/app`: `LocalFoodCashFinancialContracts`, `LocalFoodCashFinancialUiProfile`, `LocalWorkflowController`, `LocalSetupLanContract` |

## Review and corrections

Source review covered the closed selectors, immutable original-source joins,
current authorization, canonical form/journal compatibility, result validation,
private-state cleanup and restricted continuation handling.

- Zero-payable Finalize accepts its authentic initial **domain revision 0**;
  positive Finalize and Begin retain their applicable revision bounds. Storage
  generation is not substituted for domain revision.
- Historical Attempt read DATA does not require today's device to equal the
  original device; original requirement/device/target/allocation consistency
  remains mandatory.
- Cross-module nullable pending-page fields use stable local values; ordering
  and frontier comparisons are unchanged.
- One transport DATA test used inaccessible internal lookup constructors. It
  now uses public response carriers with the same assertions; production
  visibility and security checks were not widened.

## Actual verification

Gradle root: `apps/pos`; JVM toolchain: JDK 21. All results apply to the stable
source delta identified above, not to future edits.

| Selection | Result | What it establishes |
|---|---|---|
| Sales-store FOOD financial supporting tests | **25 passed** | Installed canonical membership, read declarations and missing/foreign original-source denial subsets |
| Inventory discovery plus existing stock-transfer read selection | **7 passed**: 3 new, 4 existing | Exact empty discovery opt-in and preservation of other profile restrictions |
| Local-RPC FOOD financial supporting tests | **19 passed** | Real carrier/custody APIs, exact identity bytes, single claim, bounded retention, expiry and shutdown cleanup with controlled identity ports |
| Gateway supporting tests | **13 passed** | Actual shared gateway and encrypted JVM client-file journal close/reopen, immutable original recovery and durable-before-ACK ordering with controlled Master replies |
| Shared UI supporting tests | **11 passed** | Restricted selectors, review/Stage/Submit and recovery/lifecycle gates with controlled gateway replies; not rendered/device behavior |
| Existing FOOD_CHECKS compatibility tests | **36 passed**: 26 gateway, 10 UI | Existing closed-profile membership, original recovery and inert incompatible input remain intact |

**Focused batch: 75 tests, zero failures, errors or skips.** Of these, 71 methods
are new; four are existing inventory regressions. These are supporting tests,
not genuine native Master settlement, admitted RPC or full business-effect cuts.
The separate existing-profile regression batch also passed with no failures,
errors or skips: **111 distinct passing methods overall** (71 new, 40 existing).

Executed selections:

```text
:adapters:sales-store:jvmTest --tests 'com.ukkera.pos.sales.store.independent.foodcashfinancialrpcv1.*'
:adapters:inventory-store:jvmTest --tests 'com.ukkera.pos.inventory.store.independent.foodcashfinancialrpcv1.*' --tests 'com.ukkera.pos.inventory.store.independent.stocktransferrpcworkflowv1.StockTransferRpcV1ReadSupportingTest'
:adapters:local-rpc:jvmTest --tests 'com.ukkera.pos.rpc.independent.foodfinancialrpcv1.*'
:adapters:app-gateway:jvmTest --tests 'com.ukkera.pos.app.gateway.independent.foodfinancialrpcv1.*'
:ui:app:jvmTest --tests 'com.ukkera.pos.app.independent.foodfinancialrpcv1.*'
```

Existing-profile regression selections:

```text
:adapters:app-gateway:jvmTest --tests 'com.ukkera.pos.app.gateway.independent.foodcheckrpcprofilev1.*'
:ui:app:jvmTest --tests 'com.ukkera.pos.app.independent.foodcheckrpcprofilev1.*'
```

Production compilation passed for `:adapters:sales-store:compileKotlinJvm`,
`:adapters:catalog-store:compileKotlinJvm`, `:adapters:local-rpc:compileKotlinJvm`,
`:adapters:app-gateway:compileKotlinJvm` and `:apps:android:compileDebugKotlin`.
The first gateway attempt failed on nullable smart casts; the corrected source
compiled. The later combined batch completed Android production compilation but
failed at transport test compilation; it was **not** an overall successful batch.
The corrected tests subsequently compiled and passed in the focused batch above.

No new APK packaging, installation, emulator, native or Apple-platform run was
performed. The retained [signed Android pair](../cold-history-20261106/food-cash-original.md#android-packaging-checkpoint--6-november-2026)
predates this increment and does not contain the new financial profile.

## Remaining development and verification

- [x] Implement/review/compile the explicit nonphysical profile and shared client
  workspace; execute the new supporting selections.
- [ ] Supply qualified immutable original BEFORE/source support for scalar
  financial refusals and non-mutating pending/already-applied Apply outcomes.
  These currently remain unavailable/null rather than reconstructed or falsely
  acknowledged. `CASH_READ` is the relevant non-mutating read permission; current
  original-recovery access is additionally required for retained disclosure.
- [ ] Complete genuine source/authority, Master persistence, financial/stock
  effects, concurrency, revocation, restart and admitted-RPC bindings and tests
  from the frozen specification. A controlled reply is not such evidence.
- [ ] Implement the separate genuine distributed physical companion for fresh
  remote CASH. Generic RPC must not serialize or manufacture physical Start.
- [ ] Complete the remaining Branch/physical presentation and Restaurant/native
  source bindings under #26/#51/#59.

Official P2pKit remains **0.8.0-rc11**. Upstream
[#543](https://github.com/p2pKit/P2pKit/issues/543) was still open on 6 November:
application acceptance before terminal transport Receipt is a separate dependency,
not proof that the application-side gaps above are implemented.

Required non-device implementation/integration remains development work. Deferred
device runs are [#63](https://github.com/ukkera/kmp-apps/issues/63); owner acceptance
is [#61](https://github.com/ukkera/kmp-apps/issues/61). Neither #26 nor #59 is closed
by this increment. Central implementation and verification remain held.
