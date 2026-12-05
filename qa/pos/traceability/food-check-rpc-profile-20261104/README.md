# Shared unpaid FOOD-check RPC — 4 November 2026

## Implementation and review scope

This increment, based on `38b7b721`, connects the explicitly selected
`FOOD_CHECKS` / `FOOD_CHECKS_ONLY` profile to the existing owner unpaid Draft/form2
and activity-protected quoted Add/form3. The fixed Read/Execute/Lookup procedures
admit only the specified canonical command/read bodies. Shared setup, Orders,
exact check selection, bounded menu, Add preview, Stage, separate Submit and
original recovery use the application services; platform code supplies custody.
This profile exposes no Send, station, handoff, cancellation, stock issue,
collection/payment or floor editor.

Retained access uses the original canonical operation on the same Master writer
loan. Successful Add ownership comes from the fully qualified original BEFORE
ORDER and owner index, not today's owner or Client fields. The two finite
refusals have a separate native literal-source reader and installed FOOD/catalog
qualification. Literal retention is explicitly **UNQUALIFIED** business data
until the complete typed proof succeeds. The full derived requirement must equal
the captured requirement; missing markers, sources or activity support stay held.
Current Master authorization remains separate from this original-source proof.

Source review found and corrected the UI rejection-code/action whitelist and
ambiguous field/group handling. The enum companion-initialization compilation
error was corrected without changing its codes or public signature. Review of
the final source-provider, original row/claim qualification, catalog companion
activation, gateway recovery and closed UI found no additional specific defect
in that bounded scope. This is source review, not native/runtime acceptance.

## Automated results

| Selection | Actual outcome | Scope |
|---|---|---|
| Database refusal profile + existing refusal admission | **18 PASS**; zero failures/errors/skips | 15 new bounded SUPPORT methods +3 unchanged admission methods |
| Full local-RPC JVM test source set | **184 PASS**; zero failures/errors/skips | Existing authentication/session/profile regressions; no new admitted FOOD runtime claim |
| UI closed profile + selected receipt/kitchen regressions | **18 PASS**; zero failures/errors/skips | 10 new bounded SUPPORT methods +8 unchanged regressions |
| Sales refusal source + selected kitchen/receipt regressions | **20 PASS**; zero failures/errors/skips | 8 new bounded SUPPORT methods +12 unchanged regressions |
| Gateway closed profile + selected kitchen/receipt regressions | **45 PASS**; zero failures/errors/skips | 26 new bounded SUPPORT methods +19 unchanged regressions |

Affected production JVM and Android Kotlin compilation passed for database,
local-RPC, UI, sales, catalog and gateway. Android local-testing and Desktop
application Kotlin compilation also passed. Total: **285 passing JVM methods**,
including **59 new bounded SUPPORT methods** and **226 selected regressions**.
No full application build, Apple compilation or installed run is claimed.

The focused database/UI/gateway/sales selections use bounded test-source include
lists and unchanged fixture helpers. The database selection removes unused
**test-only** reverse project edges; production sources and dependencies are
unfiltered. These are not default whole-repository regression results. JDK21/JVM
and Android compilation are distinct from Apple compilation or OS execution.

Earlier unsuccessful attempts remain preserved separately. The enum initialization
compilation defect was corrected without changing public codes or signatures.
Interrupted compilation attempts did not execute the pending tests. One focused
gateway test compilation failed because its selected source set omitted an
unchanged fixture helper; the corrected 45-method execution passed without
changing production code, test expectations or selectors. No failed or interrupted attempt is reported
as a pass.

## Frozen cases and outstanding integration

- [Main v1 design](../../designs/food-check-rpc-profile/README.md): **59 whole cases
  remain NOT_RUN/UNBOUND**, comprising 20 SUPPORT and 39 GENUINE families.
- [Native admission](../../designs/food-check-rpc-profile/native-admission-cases.md):
  **5 whole cases remain NOT_RUN**, comprising 3 SUPPORT and 2 GENUINE cases.
- [Native refusal supplement](../../designs/food-check-rpc-profile/native-refusal-profile-README-v1.md):
  **14 whole cases remain NOT_RUN**, comprising 8 SUPPORT and 6 GENUINE cases.

A passing bounded method is not a whole-case pass. `F_ADD_TWO` and its actual
revision bindings remain NON_EXECUTABLE; no successful revision or generation+1
acceptance oracle was manufactured. Controlled DTOs, source-null tests and
scripted journal responses do not qualify native/current authority, real Room
persistence, admitted RPC, atomic result/business/audit/outbox effects, restart
or restore. Those required production fixtures remain development work in #59.

Official P2pKit `0.8.0-rc11` is unchanged. Upstream
[#543](https://github.com/p2pKit/P2pKit/issues/543) remains an unresolved terminal
transport Receipt ordering dependency; durable application remembrance/ACK does
not satisfy that separate SDK requirement. No maintained SDK fork or bypass is
introduced. Native Desktop/Apple composition remains #56/#57; device execution
is separate in #63 and owner acceptance in #61. Central implementation and
verification remain held.

No new APK is established by this record. The delivered pair remains source
`50752833`, not this later source increment. Wider #28/#30/#49/#50/#51/#59 scope
is unfinished; this record does not establish Feature/Epic closure or an
owner-ready/production-ready build.

## Source and test references

- [Public workflow contract](../../contracts/local-food-check-rpc-workflow.md)
  and [native refusal contract](../../contracts/native-food-check-refusal-profile.md).
- `core/database`: `RoomFoodCheckRejectedOriginalSources`,
  `RuntimeHistoricalFoodCheckRejectedSources`, `RuntimeBusinessHistoryJoin`,
  `AtomicMasterStore` and `LocalMasterClientRpcBridgeV1`.
- `adapters/sales-store`: `LocalFoodCheckRefusalSupport`, `LocalFoodStockHandler`
  and `LocalFoodReadBudget`; `adapters/catalog-store`:
  `LocalCatalogFoodCheckRefusalSupport` and `LocalBranchCommerceRegistry`.
- `adapters/app-gateway`: `LocalFoodCheckMembership`, `LocalFoodCheckOriginals`,
  `LocalFoodCheckWorkflow` and the existing endpoint gateways.
- `ui/app`: `LocalFoodCheckUiProfile`, `LocalWorkflowController`, setup and navigation.
- New tests: database/sales `independent/nativefoodcheckrefusal` and gateway/UI
  `independent/foodcheckrpcprofilev1`. Existing selected admission, kitchen and
  receipt tests are unchanged.

## Verification selections

Execution used JDK21, Gradle and the actual production modules. Passing Kotlin
compilation tasks: affected `compileKotlinJvm` / `compileAndroidMain`,
`:apps:android:compileLocalTestingKotlin` and `:apps:desktop:compileKotlin`.

Behavioral executions used `jvmTest` with these selections:

- Database: `NativeFoodCheckRefusalProfileSupportingTest` and
  `NativeFoodRejectionAdmissionSupportingTest`.
- Local RPC: its complete current JVM test source set.
- Gateway: `independent.foodcheckrpcprofilev1.*`,
  `KitchenRpcGatewaySupportingTest` and `CounterReceiptRpcGatewaySupportingTest`.
- UI: `independent.foodcheckrpcprofilev1.*` plus the selected unchanged kitchen
  board and customer-receipt controller regressions.
- Sales: `NativeFoodCheckRefusalSourceSupportingTest` plus the selected unchanged
  kitchen-handler and customer-receipt checks.

Focused test-source selections retain unchanged fixture dependencies. These
results apply to this integrated FOOD increment, not to a default full-project
test run or a later changed implementation. Frozen whole-case outcomes above
remain unchanged.
