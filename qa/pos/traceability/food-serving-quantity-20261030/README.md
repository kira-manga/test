# Shared restaurant/café commercial quantity

30 October 2026. **Bounded source integration and focused verification passed.**
Owning work: [#25](https://github.com/ukkera/kmp-apps/issues/25), #28/#40/#50/#51;
independent automated integration remains #42/#59. Local development and owner
acceptance are incomplete. Central implementation and verification remain held.

## Integrated behavior and compatibility

The common menu editor separates configured per-serving quantity from an editable
whole serving count and a line-specific seat note. Two configured servings form
one commercial line with two distinct preparation identities. Additional IDs are
allocated on explicit edits, retained through eligible refresh, and included in
immutable staged input. Duplication copies a whole commercial line with new IDs.
The gateway expands and sorts fresh members, enforces eight members per command
and 32 per order, and preserves journal-first original request recovery.

Shared selection grouping requires an anchor in the same new batch and matching
item/recipe/revision/choice/modifiers/configured quantity and exact line notes.
Current catalog preparation and literal-original quote reconstruction resolve
price tiers using the summed commercial quantity. The existing pricing engine
still allocates money per preparation member. Preparation/stock/cancellation
identities and configured recipe quantities are not merged or doubled. Existing
batches are not repriced when a new batch is added.

Owner, station and durable delivery projections retain the line-specific note.
A complete same-response owner read may display one summed commercial line;
partial pages explicitly cannot claim its whole quantity. Header service notes
remain separate. The serving-count helper uses existing Arabic/Persian numeric
normalization. Business logic stays in commonMain; no platform-specific workflow
or accepting authority/history adapter was added.

Optional serialized line identity/seat-note fields omit their legacy defaults.
Legacy selections retain their original portion-as-commercial-line identity and
canonical request/delivery bytes. No database migration or command identity change
is introduced. New grouping does not authorize stock restoration, refund or
post-cancellation/post-send repricing.

Separate source review accepted the bounded store/catalog/UI/gateway joins.
Menu help was corrected to describe whole-line duplication; localized count
parsing was corrected and separately reread. Source review is not runtime or
native original-history qualification.

## Independent expectations and actual test bounds

[Immutable FQ v1](../../freezes/food-serving-quantity-v1/README.md), identifier
`6e94c7fc496387a213c195f21767345287986dccc811afac2f02b2b0d9008282`.
Five specification members matched their frozen lengths/digests before execution;
no expected result was changed.

The frozen result remains **one commercial line, quantity 2**, exact item note
`no salt / بدون ملح`, exact **line-level** seat note `Seat 02 / المقعد 02`, and
original/current payable **22000/28000 minor EGP**. Two commercial-line substitutes,
header-only notes or quantity-one with doubled price do not satisfy it.

Actual bounded checks cover grouping/command/read/delivery codecs and legacy
bytes; real price resolution/calculation and stored-snapshot arithmetic; current
catalog rejection-before-read guards; controlled common controller input,
refresh/refusal/confirmation; sorted gateway preparation, original-intent recovery,
semantic mismatch and complete/partial owner/station projections.

The price calculation uses a synthetic combination-price SKU; it is not genuine
catalog activation or modifier-price composition. Positive current catalog
preparation and core-bound literal-original reconstruction were not executed.
Controlled session/read replies and volatile journals are not Master authority,
SQLite, admitted RPC, real renewal, restart or durable commercial saves. Gateway
22000/28000 read values are supplied projections; only the separate pricing slices
calculate those values. Preparation/task projections do not prove stock issue,
physical acknowledgment, collection or cancellation.

## Executed results

Source base: `a196fc55a4dd5c65639d08996ad381646b6bd8be`; production, independent
harness and this evidence are integrated together in the containing commit.
Environment: JDK 21, ordinary Gradle, JVM host tests; affected Android/Desktop
compilation. No SDK fork or custom build-copy workflow was used.

| JVM module | New bounded FQ methods | Unchanged focused regressions | Compatible final total | Failures / errors / skips |
|---|---:|---:|---:|---|
| adapters/sales-store | 9 | 10 | 19 | 0 / 0 / 0 |
| adapters/catalog-store | 6 | 0 | 6 | 0 / 0 / 0 |
| ui/app | 11 | 14 | 25 | 0 / 0 / 0 |
| adapters/app-gateway | 14 | 10 | 24 | 0 / 0 / 0 |
| **Total** | **40** | **34** | **74** | **0 / 0 / 0** |

[RESULTS.csv](RESULTS.csv) enumerates exact unique methods from actual JUnit XML.
References identify bounded assertions, not passing whole cases or variants.
The 14 unchanged UI methods passed before the isolated harness correction; their
production source/configuration and test inputs remained unchanged. They were
not unnecessarily rerun. The corrected 11 new UI methods were executed again.

Ordinary coordinated commands, from the POS Gradle root:

```sh
./gradlew :adapters:sales-store:jvmTest --tests '*Food*' \
  :adapters:catalog-store:jvmTest --tests '*FoodServingQuantity*' \
  :ui:app:jvmTest --tests '*Food*' \
  :adapters:sales-store:compileAndroidMain :adapters:catalog-store:compileAndroidMain \
  :ui:app:compileAndroidMain :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --offline --console=plain
./gradlew :adapters:app-gateway:jvmTest --tests '*Food*' \
  :adapters:sales-store:compileAndroidMain :adapters:catalog-store:compileAndroidMain \
  :ui:app:compileAndroidMain :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --offline --console=plain
./gradlew :ui:app:jvmTest --tests '*FoodServingQuantity*' --offline --console=plain
```

The first invocation failed: store/catalog passed; five of the 25
UI methods failed at the pending-input fixture's readonly ORDER_ID map lookup.
Platform tasks had not been reached. [INITIAL-FAILURES.csv](INITIAL-FAILURES.csv)
preserves those actual failures; they are not relabelled as initial passes.

The executor corrected a representation-specific harness assumption: the original
readonly order coordinate is retained in the public menu selector, not editable
input.values. The pending assertion now checks the exact original selector/order/
revision there, adds exact retained product/modifier/configured-quantity checks,
and keeps count, both notes, preparation IDs, revision pin and fresh/staged
order equality unchanged. No state was injected or production security weakened.
Frozen FQ01/FQ02 clauses and representation-neutral requirements were unchanged.

The independent gateway/platform invocation succeeded, including
24 gateway methods and executed affected Android, Android localTesting and Desktop
compilation. The targeted corrected UI invocation exited **0**,
with all 11 methods passing. Earlier passing store/catalog tests were reused only
for their unchanged compatible sources/inputs. No full-suite result is claimed.

## Confirmed authority prerequisite and remaining work

Source inspection followed the actual installed Android registry, current Room
permission/session/device reader, original history owner and normalized empty
Create/Add path. **Company FOOD activity/execution capability is not bound there.**
The security policy cannot supply it:
[ActivatedLocalPolicy](../../../../apps/pos/core/security/src/commonMain/kotlin/com/ukkera/pos/security/ProtectedLocalStorage.kt)
contains grants/session/throttle/approval, not company activity/support state.
[CatalogExecutionManifest](../../../../apps/pos/domain/catalog/src/commonMain/kotlin/com/ukkera/pos/catalog/CatalogActivation.kt)
and BranchCatalogPolicy are pure validation inputs, not installed durable
capability authority. Scoped recipe/warehouse/station routes and command presence
are not substitutes. Actual enabled/disabled company state was not determined.

The current/original
[FOOD bridge](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodStockBridge.kt)
checks genuine original actor, work admission, rows/resources and request identity,
but observes no company capability dependency for empty creation. Authentic
signed SKU/recipe publication trust currently has no activity-profile domain.
This is a local POS integration gap under #14/#28/#50, not a requirement to start
central work or modify P2pKit.

Required next boundary: explicit applicable company/branch activation authority,
authentic operation-specific support, same-transaction Master enforcement and
real original-source retention. Future qualified requests need compatible
history discrimination; old originals cannot gain invented absent-field authority
or be rewritten. Whether missing kitchen execution also blocks empty Create/Add,
branch restriction/draining of existing checks and nonmonetary post-revocation
result access need explicit policy resolution; preserved history and protected
current disclosure are mandatory regardless.

**All ten whole FQ cases, 55 named variants and eight shared expansions remain
NOT_RUN.** The seven whole EFD and seven whole SFC cases also remain NOT_RUN.
Native SQLite/current Master/admitted RPC, installed application, real commit/
retry/conflict/restart/fault/backup, stock/value/money/effect census, original
recipe reversal and Apple/platform/physical checks remain unverified or unbound.
Post-cancellation/post-send customer charge/settlement policy remains UNBOUND;
no 11000/33000 payable or automatic refund is inferred.

**No APK was assembled for this increment.** Earlier signed artifacts do not
verify this source. No Feature/Epic closure, owner-ready prototype, full local
completion or production readiness is established. Manual acceptance remains #61.
