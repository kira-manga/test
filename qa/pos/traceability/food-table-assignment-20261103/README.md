# DINE_IN table assignment — 3 November 2026

Scope: [#29](https://github.com/ukkera/kmp-apps/issues/29), LF-ORDER-03, under
[#6](https://github.com/ukkera/kmp-apps/issues/6). Applies to the production source
committed with this record. Central implementation and verification remain held.

## Implemented

An explicit shared command and protected read manage an independent, order-keyed
table binding. Eligible existing restaurant/café DINE_IN checks require the current
Master's employee/session/device/policy authority, ORDER_EDIT/PERFORM and actual
owner. Order, assignment, destination floor and table revisions are exact CAS
expectations. First assignment is revision 1; distinct replacements advance that
revision, including the same destination. Original-operation retry uses existing
result recovery, not another assignment.

The command changes exactly the binding and its immutable operation-version
aggregate. FOOD order bytes, service labels, seat notes, ownership, quantities,
price/tax/charges, collections, stock, portions and kitchen tasks are not rewritten.
Retired source tables do not block moves to active valid destinations. No occupancy
or table-exclusivity policy is inferred.

The catalog bridge proves current and historical BEFORE floor/table definitions
and immutable originals. Binding replay checks complete version census, exact
original result/writes/resources, source chronology and prior binding links. The
closed rejection lane derives actual BEFORE sources and preserves existing
nonbusiness history checks; missing/corrupt/unsupported proof stays unavailable.

Shared navigation obtains the actual protected binding, carries pinned check and
assignment coordinates through destination selection, and requires explicit
confirmation. Configuration browsing does not assign a check. Saved form version
is exactly 1; destination/binding revisions are equality-only restoration pins.
Typed results are validated before retention, publication and original-result ACK.

## Review and verification

Source review identified and corrected command canonicalization, typed-result
validation boundaries, form-restoration revision pins and saved-version validation.
The first integration compilation failed because `snapshotFood` lacked the new
sealed-body branch; the explicit immutable snapshot branch was added. Historical
failure evidence is preserved; it is not a passing result.

Final affected common metadata/JVM/Android compilation passed, including the
catalog, sales-store and application gateway dependency chain and Android/Desktop
application Kotlin compilation. The earlier compatible core database production
compilation passed. These are compilation results, not native runtime outcomes.

The first focused JVM selection stopped at test compilation: the older cash
owner-null fixture enumerated every current profile and had no branch for the new
owner-required table profile. The reviewed compatibility correction pins its
original ten owner-null profiles and explicitly excludes cash/table profiles,
preserving the original control inputs and assertions. No test executed in that
failed attempt. The corrected selection passed across compatible focused runs. The initial
sales run then had three fixture failures: its synthetic principal swapped device
and session coordinates, so the actual evaluator denied before the intended
refusal assertions. Named identity fields repaired only that wiring; the evaluator,
frozen identities/grants and original assertions remained unchanged. All five sales
methods passed on the focused rerun. Earlier failures are retained, not counted
as passes.

**155 distinct selected JVM methods passed: 17 new +138 regressions**, zero final
failures/errors/skips, across the corrected sales selection and compatible earlier
core/catalog/gateway results—not a second full all-green combined run.

| Module / selected class | Methods passed |
| --- | ---: |
| Core: protected security codec / retained-command codec / cash-rejection controls | 56 / 28 / 18 |
| Catalog: floor directory / native-CAS supporting slice | 12 / 1 |
| Sales: new table assignment / empty-food storage regressions | 5 / 6 |
| Gateway: new table assignment / floor directory / receipt-envelope regressions | 12 / 7 / 10 |

The new methods cover exact request expectations, association-only pure proposal,
lawful refusing handlers, staging, conflicting typed results before retention/ACK,
original recovery, reconstruction/account switch and form/version revision guards.
They do not test the new native history join or independently freeze its exact
core candidate shape. JDK 21 and the repository Gradle wrapper were used; actual
JUnit XML method outcomes govern the counts.

Affected compilation commands and initial focused selection (only the sales
selection was rerun after its fixture correction; gateway ran separately):

```sh
cd apps/pos
./gradlew :core:database:compileCommonMainKotlinMetadata \
  :core:database:compileKotlinJvm :core:database:compileAndroidMain
./gradlew :adapters:catalog-store:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:compileCommonMainKotlinMetadata \
  :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileDebugKotlin :apps:desktop:compileKotlin
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.CashClosingRejectionCandidateSlicesTest' \
  --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  --tests 'com.ukkera.pos.database.ProtectedLocalSecurityCodecTest' \
  :adapters:catalog-store:jvmTest \
  --tests 'com.ukkera.pos.catalog.store.independent.foodfloordirectoryv1.*Test' \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.foodtableassignment.*' \
  --tests 'com.ukkera.pos.sales.store.independent.foodemptycheckv1.EmptyFoodDraftFrozenStorageSlicesTest' \
  :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.foodtableassignment.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.foodfloordirectoryv1.FoodFloorDirectoryFrozenGatewaySlicesTest' \
  --tests 'com.ukkera.pos.app.gateway.RetailCustomerReceiptFrozenV1GatewayEnvelopeTest'
```

[Sales harness](../../../../apps/pos/adapters/sales-store/src/commonTest/kotlin/com/ukkera/pos/sales/store/independent/foodtableassignment/README.md) ·
[Gateway harness](../../../../apps/pos/adapters/app-gateway/src/commonTest/kotlin/com/ukkera/pos/app/gateway/independent/foodtableassignment/README.md).

## Limits and remaining work

[Frozen FTA-v1](../../designs/food-table-assignment/README.md) has 40 whole cases,
all NOT RUN. Proposal/DATA and controlled gateway checks do not establish genuine
native FOOD originals, current Master enforcement, SQLite/history/RPC effects,
races, persistence, restart, or installed-platform behavior.

The primary frozen fixture's null service reference is not representable in the
existing mandatory nonblank legacy FOOD service format. Do not invent a reference,
change the freeze, or claim that fixture ran. Exact wire/history golden bindings
and unavailable native origins remain explicit coverage gaps.

Floor/table occupancy/status, optional guests/seats and compatible conserving
split/merge remain unfinished #29 requirements. Genuine required non-device native
integration remains #59, including missing owned-schema desktop composition #56;
this is missing implementation, not deferred manual testing. Installed-platform
campaigns are separate in #63 and owner acceptance in #61. This increment does not
close #29/#6 or refresh the signed Android application/test pair.
