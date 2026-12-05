# Shared FOOD floor/table directory foundation

Scope: [#29](https://github.com/ukkera/kmp-apps/issues/29), LF-ORDER-03, under
[#6](https://github.com/ukkera/kmp-apps/issues/6). This is a bounded configuration
increment, not Feature completion or owner-ready prototype evidence.

## Integrated behavior

The shared actual commerce registry installs floor/table configuration commands,
protected definition pages/detail and committed/rejected original-history joins.
Per-definition CAS, dedicated current configuration/read permissions, fixed table
parents, disabled retained definitions and literal EN/AR names are preserved.
The shared UI exposes explicit stable-ID editors and configuration-only notices;
refresh starts at the first keyset page. No new platform-specific business copy.

Current Master authorization remains independent of navigation/UI hints. New
permission tags are appended without default grants or rewriting old signed bytes.
Original operation/input/actor identity survives staging and recovery; saved
results must match the original target, revision and decision. History source
review is not genuine native history qualification.

[Behavior contract](../../contracts/LOCAL-FOOD-FLOOR-DIRECTORY.md) ·
[Source and harness review](REVIEW.md) ·
[Independent frozen expectations](../../freezes/food-floor-directory-v1/FREEZE.md).

## Actual automated verification

Source and frozen-harness reviews completed; all identified bounded must-fixes
were corrected. **24 new bounded JVM methods + 339 selected existing regressions
passed**, with zero failures/errors/skips across compatible source-specific runs.
These are 363 unique method identities, not complete acceptance scenarios:

| Module | New directory methods | Existing regressions |
|---|---:|---:|
| catalog-store | 12 | 8 |
| app-gateway | 7 | 125 |
| UI app | 5 | 89 |
| core security | 0 | 33 |
| core database codecs | 0 | 84 |

[Exact slice results/bindings](slice-method-results.csv) and
[regression identities](regression-method-results.csv) record actual outcomes.
Catalog checks invoke real codecs/handlers with a labeled synthetic read view
and journal; gateway/controller checks use controlled presentation/transport
inputs. They do not qualify real Master authority, native persistence or RPC.
The same-input stale supporting fragment does **not** represent FFD-010's
required different-second-replacement action.

Source base: `862a3fdef2dec18d93020675bf5192ee7396c266`; this record's commit
integrates the reviewed production/test changes. JDK 21, ordinary Gradle.

```sh
./gradlew :adapters:catalog-store:jvmTest \
 --tests '*FoodFloorDirectoryFrozenCatalogSlicesTest' \
 --tests '*FoodKitchenExecutionFrozenCatalogSlicesTest' \
 --tests '*FoodServingQuantityFrozenCatalogSlicesTest' \
 :adapters:app-gateway:jvmTest \
 --tests '*FoodFloorDirectoryFrozenGatewaySlicesTest' \
 --tests '*Food*Frozen*Test' --tests '*SessionGatewayFrozen*Test' \
 :ui:app:jvmTest --tests '*Food*Test' --tests '*SessionRuntimeFrozen*Test' \
 --tests '*SessionSensitivePresentationFrozenSlicesTest' --tests '*UkkeraRuntimeTest' \
 --no-daemon --max-workers=1 --console=plain --continue

./gradlew :core:security:jvmTest --tests '*AuthorizationTest' \
 --tests '*CurrentIdentityTest' --tests '*PrincipalAndSessionTest' \
 --tests '*SecurityScalarWireTest' :core:database:jvmTest \
 --tests '*RetainedCommandCodecTest' --tests '*ProtectedLocalSecurityCodecTest' \
 --no-daemon --console=plain

./gradlew :adapters:catalog-store:compileKotlinJvm \
 :adapters:app-gateway:compileKotlinJvm :apps:android:compileLocalTestingKotlin \
 :apps:desktop:compileKotlin --no-daemon --console=plain
```

All three commands completed successfully. Android/Desktop production compilation
is applicable to the unchanged production inputs; neither installed application
behavior nor Apple compilation/execution was established.

## Native supplement and remaining development

A separately specified, independently reviewed
[native supplement](../../freezes/native-food-floor-directory-v1/FREEZE.md)
preserves genuine allocated native scope/actors and the exact 28 BASE producers.
Its five cases remain **NOT_RUN**. The original literal-scope freeze is unchanged;
no injected scope/history or accepting native substitute resolves its fixture gap.

All **29 whole FFD cases remain NOT_RUN** ([register](case-status.csv)). Required
production persistence/history, current-authority races, admitted RPC, stock/money
consistency, retry/restart/fault/backup and installed/Apple checks remain unexecuted.
A genuine owned JVM native fixture and an eligible Android runtime are still
missing. [P2pKit #531](https://github.com/p2pKit/P2pKit/issues/531) remains the
remote callback-bound provenance/closure dependency, not a blocker on unrelated
same-device work. No maintained SDK fork or security bypass is introduced.

Managed occupancy, order assignment/moves, optional guests/seats and compatible
conserving split/merge remain unfinished #29 scope. Positive kitchen and full
delivery/COD remain separate unfinished workflows. Owner/device acceptance stays
in #61. Central implementation **and verification** remain held. No new APK,
Feature closure, production-readiness or full local-completion claim.
