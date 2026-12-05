# Direct unpriced arrival integration — 1 November 2026

Work: [#52](https://github.com/ukkera/kmp-apps/issues/52),
[#21](https://github.com/ukkera/kmp-apps/issues/21),
[#13](https://github.com/ukkera/kmp-apps/issues/13),
[#51](https://github.com/ukkera/kmp-apps/issues/51) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Baseline: `acbe087`. The commit containing this record includes the tested changes.

## Integrated code and source review

- Additive shared v2 Record, Qualify, Reject and Dispatch handlers, reads, typed
  selections, gateway forms/navigation and immutable custody originals are wired
  into the actual branch registry. Existing v1 routes and persisted identities
  remain separate. The complete typed selection contributes to client intent
  identity; null selections preserve the earlier digest framing.
- Direct evidence preparation now calls the shared complete-rule comparator with
  current supplier/product/catalog/policy sources, original document selections,
  requester revision and explicit retention. Immutable action-use/retention
  effects are combined with custody in the protected mutation. The registry
  installs the same authority instance as the stock documentary codec.
- Native original recovery derives the actual BEFORE physical/source cut and
  prospective effects/resources; it does not reconstruct an employee grant or use
  current custody as historical evidence. Shared normal-source/serial and receiving
  interlocks authenticate actual originals and permanent claims.
- Retained v1-only receiving observations remain literal v1-only observations.
  Additive v2 negative profiles require their complete relevant set, and native
  recovery separately checks real v2 BEFORE rows/claims. Missing legacy v2 frames
  do not become a fabricated proof of absence.
- `StockItemAbsent` adds source discriminator 9 for normalized ITEM absence only.
  Existing discriminators 1–8 are unchanged. Missing position/value members are
  not empty stock. Generic streamed producers/history explicitly refuse this
  unsupported profile. Authorized reads exceeding their complete hydration bound
  return the minimal unavailable projection, without partial metadata.

Bounded production and test-wiring source reviews were accepted after corrections.
Review found a missing serial-origin Current row in the reconstructed native stock
trace; the genuine BEFORE origin and both claims are now included. The food history
consumer now explicitly refuses item absence. Review is not runtime verification.

## Actual automated verification

**157 focused JVM methods passed; zero failures, errors or skips.**

| Module | New bounded methods | Selected regressions | Total |
|---|---:|---:|---:|
| inventory-store | 32 transport/authorization/physical-reducer slices | 48 receipt translation/companion/pair methods | 80 |
| catalog-store | 9 exact document byte/manifest/selection slices | 26 unit/publication/history methods | 35 |
| app-gateway | 6 complete-carrier input-identity methods | 0 | 6 |
| database | 8 item-absence codec/range methods | 28 retained-command codec methods | 36 |

Commands from the POS Gradle root, using JDK 21:

```sh
./gradlew :adapters:inventory-store:jvmTest \
  --tests 'com.ukkera.pos.inventory.store.independent.unpricedarrivaldirectv2.*' \
  --tests 'com.ukkera.pos.inventory.store.InventoryReceiptTranslationTest' \
  --tests 'com.ukkera.pos.inventory.store.InventoryReceiptCompanionCodecTest' \
  --tests 'com.ukkera.pos.inventory.store.InventoryReceiptPairValidationTest' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.unpricedarrivaldirectv2.*' \
  --tests 'com.ukkera.pos.catalog.store.independent.catalogunitsv3.*' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.unpricedarrivaldirectv2.*' \
  :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.independent.arrivalstockitemabsence.*'
```

An initial production compilation stopped at the missing food-history branch;
no tests executed in that attempt. The corrected command passed the first 121
methods, then database test compilation failed on a generic list type-inference
error. An explicit `List<StockIndexRecordV2>` annotation preserved the same two
positions, order and full equality assertion. The focused database continuation
then passed all 36 methods; the other modules were not needlessly rerun. Frozen
inputs, assertions and expected outcomes are unchanged. Earlier failures remain
failures, not passing checkpoints.

Affected Android production compilation **passed**, including database,
inventory-store, sales-store and catalog-store dependencies and all requested
integration tasks:

```text
:adapters:app-gateway:compileAndroidMain
:ui:app:compileAndroidMain
:apps:android:compileLocalTestingKotlin
```

The final Android invocation completed successfully in 4m15s. Compilation does
not establish installation, startup or any business/runtime result.

## Evidence boundaries and remaining development

The 55 new methods exercise real shared codecs, public evaluators/reducers and
input framing with supplied synthetic facts. They do not execute a protected
arrival command, native authority, SQLite business commit, original recovery,
retention use, revocation/commit race or admitted RPC. A successful pure physical
reducer journey is not a stored inventory/cash/payable conservation result.

- All seven complete [UAD2 cases](../../designs/unpriced-arrival-direct-workflow-v2/cases.md)
  remain **NOT_RUN**; genuine native/commit/race/RPC bindings remain **UNBOUND**.
- All whole [ASIA groups](../../designs/arrival-stock-item-absence/cases.md) remain
  **NOT_RUN**. [The binding inventory](../../designs/arrival-stock-item-absence/WIRING.md)
  separates eight representation slices from real loan/activation/absent-row,
  native-original membership, generation-zero source and historical-golden gaps.
- Separate and NamedSelf approval consumption/issuance/original-history paths
  remain unfinished. The direct route refuses them; it cannot complete their scope.
- Configuration still has no genuine serial-registration original producer;
  required known-serial source/history stays unavailable, not a fabricated grant.
- Positive non-device production integration remains #59. Genuine Desktop/Apple
  native ownership/composition remains #56/#57; no legacy schema guard is bypassed.
  The known uncertain Android company-founding failure remains #55/#51.
- Official P2pKit #531 blocks applicable protected remote integration only. There
  is no POS-maintained SDK fork; unrelated same-device development can continue.

No #52/#21/#51 Feature closure, current owner-ready APK or full-local completion is
claimed. No APK assembly, emulator, simulator or physical-device run occurred in
this checkpoint. Deferred device execution remains #63, owner acceptance #61;
central implementation and verification remain held.
