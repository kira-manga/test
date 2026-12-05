# Master-owned local kitchen DISPLAY increment

Scope: #30/#28/#51; automation #59; parent #6. **Development incomplete;
owner acceptance pending separately (#61); central held.** This commit extends
`0a6bf0f86b3ff62153e0ff25ddf80ca47f0fa4cd`; it does not create an owner-ready build.

## Production changes and review

- [Actual owned DISPLAY ingress](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/MasterLocalDisplayDelivery.kt)
  binds the same self-owned Room, history, kernel, operational endpoint and local
  peer. Current Master authorization and one-way lifetime withdrawal remain
  independent of the client. Public/copied/unowned views cannot mint support.
- [FOOD original-intent join](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodDisplayDelivery.kt)
  rejoins the first Send's exact operation/job ordinal/PREPARE bytes, validating
  retained normalized frames or bounded literal legacy before-images. Editable
  service labels do not rekey the immutable original ticket.
- The registered `sales.food.read` v1 STATION/TASK consumer validates mandatory
  retained BLOB/scalar metadata, body/hash/identity and original bytes. Reads are
  passive: no dequeue, physical ACK, Start, stock issue or monetary effect.
- [Catalog admission](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalCatalogFoodSource.kt)
  supports only actual current RESTAURANT/CAFE DINE_IN/COUNTER/TAKEAWAY all-DISPLAY
  work on that local owner. PAPER, DELIVERY-channel execution and remote/unowned
  positive support remain unavailable. Original reconciliation rules are unchanged.
- CASH Start validates the current kitchen/catalog cut before the compatible
  STOCK/FOOD/cash evidence capture, then reobserves exact payment inputs through
  a fresh wrapper on the same transaction. The exact census is not broadened.

Separate source review accepted the corrected increment. Corrections preserve
legal post-Send label edits, earlier authority/resource/conflict refusals, the
closed cash census and unowned zero-trust/read refusal. No schema migration,
command identity or wire-format change was introduced.

## Actual bounded verification

The final payment-correction run passed **17 unchanged sales JVM methods**, zero
failures/errors/skips, and affected sales Android compilation. The compatible
earlier catalog run passed **12 unchanged catalog JVM methods**, zero
failures/errors/skips, and affected catalog Android compilation. Thus 29 distinct
existing methods passed; these are regression slices, not positive kitchen/payment
workflow evidence. The first invocation's task-option placement failure remains
a failed attempt; the corrected invocation succeeded.

```sh
./gradlew :adapters:sales-store:jvmTest \
  --tests '*FoodKitchenExecutionFrozen*' --tests '*FoodBlockedUnpaid*' \
  :adapters:sales-store:compileAndroidMain --console=plain

./gradlew :adapters:catalog-store:jvmTest \
  --tests '*FoodKitchenExecutionFrozen*' --tests '*InitialBranchActivity*' \
  :adapters:catalog-store:compileAndroidMain --console=plain
```

Independent [full KLD expectations](../../freezes/kitchen-local-display-v1/FREEZE.md)
and the [20-variant storage-point supplement](../../freezes/kitchen-display-point-integrity-v1/FREEZE.md)
were frozen before wiring/execution. Separate source/mapping review accepted the
[three test files](../../../../apps/pos/core/database/src/jvmTest/kotlin/com/ukkera/pos/database/independent/kitchenlocaldisplayv1/).
**All 20 new real-file-backed Room point methods passed**, zero failures/errors/skips.
Actual malformed storage classes were retained, not coerced or skipped. Cases
check exact bounds/selectors/body/hash/type faults, passive repeat reads and the
failure/success/success/failure/failure newer-intent schedule. Complete unfiltered
raw typed outbox cuts are unchanged after every read. [Case map](TEST-MAP.csv) and
[actual method outcomes](method-results.csv) distinguish these supporting slices
from whole workflows. Production/test sources were unchanged after their runs.

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.KitchenDisplayPointIntegrityFrozenDaoSlicesTest' \
  --console=plain
```

These tests use the actual generated production Room/DAO/helper and disposable
SQLite files, not an authenticated Master. Matching raw FK parents carry invalid,
unwritable metadata and prove no authority. The helper returns Unit; successful
bytes are observed by a separate actual DAO read after validation. They are not a
production reply or proof of an atomic protected projection. Fixture preparation
rejection/coercion would be UNBOUND, not PASS; this run had none. Native lifecycle,
authorization, producer/source and admitted-RPC behavior remain untested here.

## Remaining obligations

All ten whole KLD families and native/RPC/platform qualifications remain NOT_RUN.
Positive Send/SendReserved/BeginCollection/CASH instruction workflows, exact
stock/money/task consistency, native producer/current authority/lifetime races,
retry/concurrency/cancellation/fault/restart/backup and installed application
behavior remain unverified. Detached SQLite integrity slices cannot qualify them.
PAPER, DELIVERY/COD, wider cancellation/remakes and full floor/seat/split/merge
remain incomplete. No eligible running API31+ target is established. Official
P2pKit 0.8.0-rc8 remains subject to upstream #531 for protected remote provenance.
No Feature/Epic completion, production readiness or central authorization is claimed.
