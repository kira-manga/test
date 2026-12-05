# FOOD CASH originals and current-state recovery

Owners: [#51](https://github.com/ukkera/kmp-apps/issues/51),
[#12](https://github.com/ukkera/kmp-apps/issues/12),
[#26](https://github.com/ukkera/kmp-apps/issues/26),
[Epic #6](https://github.com/ukkera/kmp-apps/issues/6) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).
The initial selector increment is `40f75d59`, based on `0df3e184`.
The owning Issues link the subsequent issued-custody integration revision.

## Implemented and reviewed

The shared cold-history selector now recognizes the existing FOOD payment pair:
`sales.food.payment/1` and native profile `sales.food-payment/v1`. Selection is
DATA handling only. The chronological scanner must still obtain the genuine
earlier Start authorization, exact native source/provenance, complete original
effects and all required dependencies. A matching descriptor grants no authority.

Current FOOD documents may now retain their genuine committed legacy payment
writer as well as the existing ordinary streamed FOOD writer. Every selected
current row and claim must match its original writer's complete literal writes
and acquired claims before the existing typed FOOD/stock closure runs. Legacy
financial manifests and immutable chunk membership remain mandatory. Native raw
observations are not financial writers; unrelated legacy commands and FOOD refund
writers are not accepted by this new selection.

Source review found no concrete blocker in this bounded change, including the
transitive earlier-original, current-writer and typed financial joins. Owner
lifetimes, cancellation/failed-close cleanup, current Master authorization and
shared accounting limits remain unchanged. No schema, public API, command/RPC
format, native adapter or SDK dependency was changed.

Implementation: [`RuntimeBusinessHistoryJoin.kt`](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeBusinessHistoryJoin.kt).
Existing typed financial closure: [`LocalFoodCurrentFinancialHistory.kt`](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodCurrentFinancialHistory.kt).

## Initial selector verification — `40f75d59`

Affected Android production dependencies and the separate Android runtime-harness
source **compiled successfully** with
`:apps:android-runtime-tests:compileLocalTestingKotlin`. The compiled source is
`0df3e184` plus this reviewed FOOD correction and the supplier-reference fixture.
Affected JVM production compilation also completed. The focused database test
selection did **not reach test execution**: the first attempt ended during an
inventory dependency compilation, and its targeted retry ended during
`:core:database:compileTestKotlinJvm`, both with `Gradle build daemon disappeared
unexpectedly`. There is no passing result for this selection or the new test
binding. The failed attempts are retained; no new APK, installation or native
execution result is claimed.

Requested selection (not a successful test result):

```text
:core:database:jvmTest
  --tests com.ukkera.pos.database.coldhistory.RuntimeHistoryCold*SupportingTest
  --tests com.ukkera.pos.database.independent.coldoriginalstartv1.Cold*InertDataTest
```

The new `ColdFoodCashInertDataTest` binds FCC-DATA-01's 14 frozen equality/change
vectors to the actual `RuntimeHistoryColdReplayTarget.selectNative` comparator.
It preserves exact requirement/observation bytes and unchanged original fields.
Its explicit command/profile/observation aliases are comparison DATA, **not** a
native CASH protocol, certificate or source. Source review accepted the binding;
its compilation/execution remains unverified. It does not directly exercise the
new FOOD command-domain selection or current-writer join.

The independent [FOOD CASH specification v1.0.0](../../designs/food-cash-cold-recovery-v1/README.md)
preserves Restaurant 228.00 EGP and Café 114.00 EGP full-CASH expectations, separate
instruction/observation/application, exact originals, current-state reads and
close/reopen behavior. It includes an explicitly inert descriptor comparison;
such comparison cannot qualify a native source, authorization or payment.

## Issued-stock payment continuation — 6 November 2026

The shared payment Start, publication and original-history paths now distinguish
reserved ingredients from ingredients genuinely issued before collection. Issued
work must retain its original reservation, allocation, recipe, quantity, value,
actor and time. The check performs no stock write or new reservation/issue.
Missing or misassociated sources remain refused. Ordinary queued, preparing,
ready and dine-in served portions are eligible; cancellation, waste, pickup,
handoff and transferred responsibility are not admitted by this continuation.

Publication rechecks current Master authority and custody. Ordinary kitchen
progress between Start and publication may advance the issue revision/started
stations, but cannot replace the original issue or move that history backwards.
The shared physical gateway also closes the whole current preparation roster
through protected, revision-matched pages before offering issued-stock payment.
The thin collection profile is not authority to transfer the original collector.
The existing reserved-unsent route remains separate and unchanged.

Reviewed production entry points:

- [`LocalStockPaymentObservations.kt`](../../../../apps/pos/adapters/inventory-store/src/commonMain/kotlin/com/ukkera/pos/inventory/store/LocalStockPaymentObservations.kt): mixed custody and exact original issue/source checks.
- [`LocalFoodPaymentHandler.kt`](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodPaymentHandler.kt),
  [`LocalFoodPaymentSources.kt`](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodPaymentSources.kt)
  and [`LocalFoodPaymentInteractiveAuthorization.kt`](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalFoodPaymentInteractiveAuthorization.kt): actual Start/publication authority and custody.
- [`LocalRetailPhysicalGateway.kt`](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalRetailPhysicalGateway.kt): client preparation selection; the Master remains authoritative.

No schema, command version or official SDK dependency changes. Fresh Start refusal
uses `food.payment.original_custody_required` instead of the earlier
`food.payment.unsent_original_custody_required`; successful reserved originals
retain their existing history rules. Source review accepted the bounded changes.

### Automated results

**30 selected JVM methods passed, no failures or skips:** four new
[`FoodCashCustodyDataTest`](../../../../apps/pos/adapters/sales-store/src/jvmTest/kotlin/com/ukkera/pos/sales/store/independent/foodcashcustodyv1/FoodCashCustodyDataTest.kt)
methods and 26 existing V2/V3 current-payable, quotation and routing methods.
The new methods call the actual inventory payment-custody observer with the
unchanged frozen Restaurant/Café data, reject missing/misassociated allocations,
and verify exact restoration. They are **supporting DATA tests**, not native
first-producer, Start/publication, financial, RPC or restart qualification.

```text
:adapters:sales-store:jvmTest
  --tests com.ukkera.pos.sales.store.independent.foodcashcustodyv1.FoodCashCustodyDataTest
  --tests com.ukkera.pos.sales.store.independent.foodcurrentpayablev3.*
  --tests com.ukkera.pos.sales.store.independent.foodcurrentpayablev2.*
  --tests com.ukkera.pos.sales.store.independent.foodquotationcompoundvaluesv1.*
  --tests com.ukkera.pos.sales.store.independent.foodroutingpreparationvaluesv2.*
```

**15 gateway V2/V3 read regression methods also passed**, no failures or skips,
using `:adapters:app-gateway:jvmTest` with the corresponding
`com.ukkera.pos.app.gateway.independent.foodcurrentpayablev2.*` and
`foodcurrentpayablev3.*` selections. They exercise shared read selection and
presentation with controlled responses, not the new physical Start/publication
or actual Master custody. Total for this increment: **45 passing methods, four
new**. Changed production dependencies compiled for JVM.

The first sales attempt stopped at a compiler heap failure before tests; the
corrected build completed and ran its selection. It does not supersede the
separate, unexecuted database selector tests recorded above. Affected Android
production dependencies and the native harness **compiled successfully** with
`:apps:android-runtime-tests:compileLocalTestingKotlin`. The first harness attempt
reported a test-only `Code.value` reference; the binding was corrected to the
actual `Code.original` property without changing its expected unit, and the retry
passed. No native test ran and no new APK was built.

### Sales-source custody checks — 6 November 2026

Two additional JVM methods **passed, zero failures/errors/skips**, against the
production implementation in `1946ebde`:

```text
:adapters:sales-store:jvmTest
  --tests com.ukkera.pos.sales.store.independent.foodcashcustodyv1.FoodCashSalesCustodySourceDataTest
```

The [new binding](../../../../apps/pos/adapters/sales-store/src/jvmTest/kotlin/com/ukkera/pos/sales/store/independent/foodcashcustodyv1/FoodCashSalesCustodySourceDataTest.kt)
uses the unchanged frozen Restaurant/Café amounts and actual FOOD/cash decoders,
`FoodPaymentSources.collection/finish`, `foodPaymentInitialPhysicalCustody`,
`requireFoodPaymentCustody` and the inventory payment-custody observer. It checks
complete issued/reserved ingredient membership, original quantities and values;
missing required portion and decoder-valid recipe/allocation mismatch refusals;
and preservation/restoration of every supplied input, source frame and payload.
Fixture decoding and inventory selection succeed outside the mismatch-refusal
assertion. Source review accepted this bounded binding; no production code,
frozen fixture or expected monetary/quantity result was changed.

These are **supporting source-DATA checks**, not genuine native source ownership,
Start/publication, financial effects, current authorization, first-producer
history, RPC or close/reopen execution. The Restaurant READY/SERVED timestamps
are frozen DATA, not native clock observations. They add two passes to the earlier
45-method checkpoint; they do not replace its results or the unexecuted database
selection. Whole FCC cases remain unqualified.

### Bounded Café native test binding

[`NativeCafeCashTest`](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/nativefoodcashcoldv1/NativeCafeCashTest.kt)
and its helpers are source-reviewed. They bind genuine native setup/publications,
exact valued opening stock, the two-latte quote, Begin/reservation, Start,
publication, one native capture, durable original import, separate Apply/Finalize,
and orderly close/reopen with fresh authorized original lookups. Protected current
reads assert paid-unsent state, 11,400 EGP minor coverage, drawer ledger 111,400,
unchanged opening values and reserved 36 g beans/400 ml milk with no stock issue.
The five frozen assets are byte-identical. See [invocation and exact scope](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/nativefoodcashcoldv1/BINDING.md).

**Not executed; whole FCC-C-01 remains NOT_QUALIFIED.** The fixture uses the
shared SQL workflow for the four journal-backed operations described below;
physical I/O/A remains direct-native. Full Branch authentication, physical
intent staging and installed UI are still unbound. Complete pre-close FOOD source
proof, typed claim-source qualification,
positive kitchen Send, retained branch calendar/tax date, actual cash handling,
RPC and failure/device variants remain unbound. Closed-row DATA comparisons do
not replace production history admission or prove financial behavior by themselves.

### Four SQL originals through the native employee journal

Draft v2, quoted Add v3, BeginCollection v1 and FinalizePaid v1 now use the actual
`LocalEndpointWorkflowGateway` and exact already-open original employee journal:
Stage → Pending → Submit → recorded Pending → explicit client acknowledgement.
The original canonical requests and frozen expectations are unchanged. After
reopen, public Lookup reads each saved journal original twice; no re-stage,
execute, physical capture or fallback is permitted.

Source review accepted the binding after correcting logout ordering: close/drain
the exact retained native journal view, separately await gateway-owned credential
cleanup, then log out. Caller cancellation alone is not native I/O completion.
Shared Master accepted work retains its separate lifetime; the fixture root still
owns Master close. No production capability or security API was widened for tests.
The final binding compiled and was packaged below. This is not full Branch or
physical staging, installed UI, native execution or whole FCC qualification.

### Android packaging checkpoint — 6 November 2026

Application production source is `1946ebde`. The test APK includes the reviewed
four-command journal binding on `44f5a0d0`, integrated by the revision linked from
the owning Issues. Later JVM-test/documentation changes do not alter application
inputs. Ordinary Gradle commands succeeded:

```text
:apps:android:assembleLocalTesting
:apps:android-runtime-tests:assembleLocalTesting
```

Fatal lint and final native-harness compilation passed. The initial application
attempt ended with `Gradle build daemon disappeared unexpectedly`; the normal
retry succeeded without changing source or weakening checks. The test-APK build
succeeded. Neither command ran instrumentation or installed the application.

| Artifact | Bytes | SHA-256 |
|---|---:|---|
| `android-localTesting.apk` | 33,656,520 | `c71809b56e22c14426783e030b8aee8d9b518027147f2f6507dcd770362be3b7` |
| `android-runtime-tests-localTesting.apk` | 4,389,321 | `c11dfa975dbb5a59ea6a8e8bcdcf484801a98366e8d16489e194fa5f34d728c9` |

Both APKs passed signature verification with the retained matching signer and
16-KiB ZIP alignment. Actual manifests declare minSdk 24 / targetSdk 37. The
application is nondebuggable; the separate debuggable instrumentation APK targets
`com.ukkera.pos.local.testing` through `AndroidJUnitRunner`. The pair includes the
supplier-reference fixture and latest Café journal binding, unlike `0df3e184`.
Previous packages and failed-build evidence remain preserved. Startup, native
payment/restart, installed UI and owner acceptance remain **NOT RUN** for this pair.

## Still required

- Bind and execute the actual cold FOOD payment/current-writer join with genuine
  Start/source owners, financial/stock/claim closure and current authority. The
  supporting DATA boundary alone does not exercise that join.
- Complete the frozen Restaurant/Café production bindings: genuine native
  contracts/identities, original clock observations, saved prices/recipes,
  kitchen/stock/cash reads, client intent ownership, application and recovery.
  Native times use the separately frozen [timestamp supplement v1.0.1](../../designs/food-cash-cold-recovery-v1/TIMESTAMP-BINDING-v1.0.1.md),
  retaining each actual original time exactly rather than inventing a native clock.
  Whole FCC workflows remain **NOT RUN**, not passed by compilation.
- Qualify the reviewed issued-stock Start/publication continuation with genuine
  original sources and financial/restart integration. The former unsent-only
  implementation gate is replaced by strict mixed-custody verification, not by
  accepting issued goods as reservations. Restaurant FCC-R-02/FCC-O-01 and the
  complete Café FCC-C-01 workflow remain unverified.
- Finish binding the existing shared Branch/physical presentation paths to genuine
  original-journal and native recovery tests. The four Café SQL originals are now
  journal-bound; Android's `AndroidLocalBranchRuntime` composes the broader paths,
  which this fixture still does not exercise.
  Separately implement admitted FOOD CASH RPC: FOOD_CHECKS supplies Draft/Add/read
  paths, not a remote financial/physical result carrier. Missing code or test
  bindings are development work, not deferred device execution.
- Finish required non-device native and admitted-RPC integration in #59/#56/#57.
  Upstream [P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543) continues to
  block only transport-Receipt-dependent behavior, not independent local work.
- FOOD refunds and unsupported approval/refusal families remain outside this
  increment. Missing or inconsistent sources stay unavailable; no accepting
  history defaults, new physical collection or rewritten original results.
- Deferred installed/emulator/device runs remain #63 and owner acceptance #61.
  Existing OFC source-proof/staff-journal gaps are not resolved by this change.

No whole Feature, native workflow, owner-ready build or Central authorization
is established by this increment.
