# Normalized stock-transfer RPC — 4 November 2026

Scope: [#19](https://github.com/ukkera/kmp-apps/issues/19),
[#49](https://github.com/ukkera/kmp-apps/issues/49) and
[#50](https://github.com/ukkera/kmp-apps/issues/50), under #4/#16.
Source: the commit containing this record, based on
`dbf0d98509f7b3c2c4666692278e5029a48cef83`.

## Integrated source

Immutable STOCK_TRANSFERS selection connects existing normalized same-branch
transfers to shared inventory UI/workflows, original Master/selected-Client RPC
and Android custody composition. Fixed `pos.stock-transfer.read/1`,
`pos.stock-transfer.execute/1` and `pos.stock-transfer.lookup/1` reuse existing
bounded v1 carriers and NeverReinvoke. Supplier/warehouse/report defaults and
persisted identities remain unchanged; no Desktop/Apple native source changed.

Execute admits only the Transfer body of `stock.normalized.write/2`, with a
company-owned RELEASED source. Exact position/revision, positive available
quantity, active same-branch destination and existing safety rules remain.
Normalized storage authority is mandatory; no legacy fallback or initialization.
Warehouse configuration is read-only. Quantity does not grant cost access.
The adjustment permission targets the entered transfer document ID.

Original staging preserves exact actor/device/branch, operation, key and body.
Streamed stock originals use their existing kernel representation. Terminal
results must match the original transfer before durable remembrance and matching
ACK. Current original-result recovery and original source-SKU quantity-read govern
retained disclosure; no fresh adjustment grant or new proposal is required.
Post-ACK quantities are separate current reads, not purported recorded move
quantities. Costs remain separately authorized.

[Public contract](../../contracts/local-stock-transfer-rpc-workflow.md) ·
[Shared transfer boundary](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalStockTransferWorkflow.kt) ·
[Master authorization](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt).

## Review and actual verification

Source review found no concrete defect in the bounded profile, authority,
original custody/recovery, result/ACK, read selection and shared UI attachment.
Affected inventory/database/RPC JVM and Android compilation passed, followed by
app-gateway JVM/Android and Android/Desktop application Kotlin compilation.

Passed selections, zero failures/errors/skips:

| Selection | Distinct methods | Evidence class |
|---|---:|---|
| Full domain/inventory JVM | 189 | Regression |
| Inventory-store `Inventory*` JVM | 104 | Regression |
| Full local-rpc JVM | 184 | Regression |
| New database v1 procedure descriptor | 1 | Bounded support |
| New inventory-store v1 read/key checks | 4 | Bounded support |
| Unchanged supplier/warehouse/report gateway selections | 73 | Regression |
| New inventory-store v2 handler checks | 7 | Bounded support |
| New app-gateway v2 checks | 8 | Bounded support |

Across compatible selections, **570 distinct methods passed (550 regressions +20
supporting)**, zero failures/errors/skips. These establish neither actual Master
transactions nor complete frozen-case acceptance.

Commands from `apps/pos`:

```sh
./gradlew :adapters:inventory-store:compileKotlinJvm \
  :adapters:inventory-store:compileAndroidMain \
  :adapters:local-rpc:compileKotlinJvm :adapters:local-rpc:compileAndroidMain
./gradlew :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
./gradlew :domain:inventory:jvmTest :adapters:inventory-store:jvmTest \
  --tests 'com.ukkera.pos.inventory.store.Inventory*'
./gradlew :core:database:jvmTest --tests '*stocktransferrpcworkflowv1.*' \
  :adapters:inventory-store:jvmTest --tests '*stocktransferrpcworkflowv1.*' \
  :adapters:local-rpc:jvmTest
./gradlew :adapters:app-gateway:jvmTest --tests '*stocktransferrpcworkflow*' \
  --tests '*warehouserpcworkflowv1.*' --tests '*supplierrpcworkflow.*' \
  --tests '*reportrpcworkflowv1.*' --tests '*reportcompletev2.*' \
  :adapters:inventory-store:jvmTest --tests '*stocktransferrpcworkflowv2.*'
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*StockTransferRpcV2GatewaySupportingTest' \
  :adapters:inventory-store:jvmTest --tests '*stocktransferrpcworkflowv2.*'
```

The first gateway attempt failed compiling a supporting Warehouse-detail DTO.
After correcting that constructor, 73 unchanged regressions passed, but two new
checks failed: an inert pending marker had an empty summary, and a cost-reader
session incorrectly reused another actor's journal. Corrections supplied the
required nonempty summary and an independently owned cost-reader fixture,
preserving the original owner's refusal checks. No production guard or frozen
expectation changed. The final focused run passed all eight gateway and seven
handler methods; the already-passing unchanged regressions were not rerun.
Initial failures remain preserved rather than reclassified as passing.

### Supporting coverage boundaries

The procedure test covers exact descriptor names/carrier reuse only. Four v1
inventory checks cover key/profile normalization, malformed-read refusal and
quantity/cost/missing DTO separation. Seven v2 handler checks cover canonical
Transfer selection, all nine non-Transfer bodies, custody/legacy exclusions,
malformed input and exact original-digest/source-SKU requirement declarations.
Their contexts are unbound coordinates, not authentic custody or current grants.

Eight v2 gateway checks cover controlled exact-position/read/picker selection,
invalid-input refusal before save, missing/false-profile handling, immutable
save-before-dispatch/recovery without fresh reads, failed retention, mismatched
terminal carriers, matching/uncertain ACK and separately owned quantity/cost
readers. Controlled B1 filtering is not Master scope enforcement; visible-owner
refusal is not native custody qualification. Neither HELD fixture binding nor
notification ACK/installed gesture/cache behavior is established by these checks.

Supporting tests:
[procedure](../../../../apps/pos/core/database/src/commonTest/kotlin/com/ukkera/pos/database/independent/stocktransferrpcworkflowv1/StockTransferRpcV1ProcedureSupportingTest.kt),
[read/key](../../../../apps/pos/adapters/inventory-store/src/jvmTest/kotlin/com/ukkera/pos/inventory/store/independent/stocktransferrpcworkflowv1/StockTransferRpcV1ReadSupportingTest.kt),
[handler](../../../../apps/pos/adapters/inventory-store/src/jvmTest/kotlin/com/ukkera/pos/inventory/store/independent/stocktransferrpcworkflowv2/StockTransferRpcV2HandlerSupportingTest.kt),
[gateway](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/stocktransferrpcworkflowv1/StockTransferRpcV2GatewaySupportingTest.kt).

### Preserved fixture correction

[V1](../../designs/stock-transfer-rpc-workflow/README.md) froze the positive reason
as `Rebalance display stock`, incompatible with the existing reason-code grammar.
[V2](../../designs/stock-transfer-rpc-workflow-v2/README.md) explicitly supplies
`rebalance-display-stock`; only this value and version/freeze metadata changed.
All identities, arithmetic, ten cases and 67 variants are unchanged. V1 bytes and
its NOT RUN ledger remain preserved. No production validation was weakened or
input silently sanitized. Each version requires independently reset state.

Value-independent V1 support remains valid. Supporting slices do not promote
whole variants/groups: both frozen complete-result ledgers remain NOT RUN.
The earlier [local-inventory-transfer-v1 freeze](../../freezes/local-inventory-transfer-v1/)
and wider residual obligations remain mandatory.

## Android packaging, not runtime qualification

Ordinary signed app/instrumentation assembly passed. Application: 32,788,132
bytes, nondebuggable, `com.ukkera.pos.local.testing`; instrumentation: 2,515,340
bytes. Both declare minSdk24/targetSdk37, have matching single valid v2 signers
continuous with the prior pair, and pass `zipalign -c -P 16 4`. Instrumentation is
byte-identical to the previous verified pair and adds no runtime coverage.

Installation, launch, enrollment, authentication, persistence and restart are
**NOT RUN**. No connected Android device was available. ZIP alignment is not
ELF/runtime page-size qualification. Owner installation instructions remain in
[the Android candidate record](../android-report-installer-candidate-20261104/README.md).

## Unfinished development and deferred acceptance

Required genuine admitted RPC, current authority/commit/disclosure races,
atomic stock/result/audit/outbox persistence, original uncertainty recovery and
restart remain unqualified. Native current-schema owner/history/owned-driver
composition is #56 → #59 and #55/#57; the existing 20 lifetime-fixture failures
remain unresolved, not deferred device tests. Do not remove native/schema guards
or manufacture another platform's Android identity to run a fixture.

This attachment does not complete in-transit/cross-branch/partial receipts,
counts, reservations, supplier custody, opening, receiving, recall or cost
corrections. #19/#49/#50 remain open for unfinished scope and required integration.
Deferred runtime is [#63](https://github.com/ukkera/kmp-apps/issues/63); owner
acceptance is [#61](https://github.com/ukkera/kmp-apps/issues/61), both unpassed.
No owner-ready or complete-platform claim. Central work remains held.
