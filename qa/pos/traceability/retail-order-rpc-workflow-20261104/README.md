# Retail quoted-order RPC integration — 4 November 2026

Scope: #25, #49 and #50. This checkpoint connects the existing own unlocked
retail quote editor and original recovery; it does not complete a paid sale,
handoff, reassignment, customer receipt, FOOD, return or refund workflow.

## Integrated application source

Immutable `RETAIL_ORDERS` selects fixed
`pos.retail-order.{read,execute,lookup}/1`, reusing the existing bounded v1
carriers and NeverReinvoke. Shared configuration reads admit only SKU selectors;
order reads admit only Order/OwnOrders. The actual Master classifies the shared
command keys and admits only legacy Create/ReplaceUnlocked or normalized
CreateOrder/ReplaceUnlockedOrder. Other shared-key actions are excluded.

Shared setup, sign-in, workspace selection, item picking, own-order browsing,
separate Stage/Submit and original-result recovery are wired to the selected
Master/Client profile. Android adds only its native attachment mapping. No new
Desktop/Apple native composition or database/wire migration is introduced.

Existing-order editing uses the advertised storage-profile discriminator and
installed writer. An unavailable advertised v2 read cannot trigger legacy
fallback; an absent discriminator cannot select an edit writer. New-order
creation retains the existing installed-writer selection; the frozen new-create
profile variant is not qualified by this checkpoint.

The original actor/device/branch/key/version/body/operation is retained before
dispatch. Both original formats retain their exact order-target permission hint
on continuation. Master-side current authority remains independent of the hint.
Retained Execute and Lookup use the authentic legacy/streamed original reader,
current original-resource ORDER_READ/OwnerPrivate and recovery access, without
preparing a new mutation or repricing against progressed order/catalog state.

Terminal association and typed quote outcome validation precede client
remembrance, presentation and application acknowledgement. Failed terminal
remembrance remains unresolved rather than showing success. An unlocked quote
is not stock reservation, issued stock, collected money or a paid sale.

[Behavior contract](../../contracts/local-retail-order-rpc-workflow.md) ·
[Shared restricted workflow](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalRetailOrderWorkflow.kt) ·
[Protected writer](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt).

## Review and automated verification

Focused source review identified and resolved two integration defects:
mandatory durable terminal remembrance initially omitted the retail profile,
and legacy continuation initially omitted its exact saved order target.
Subsequent focused gateway review found no further blocking finding; the backend
canonical classification and authentic-original recovery paths were also reviewed.
These conclusions do not qualify genuine native/RPC/persistence behavior.

Affected database/catalog/sales/local-RPC JVM compilation passed. Gateway JVM,
gateway/local-RPC Android, Android local-testing application and Desktop Kotlin
compilation passed. Apple native compilation was not executed.

**384 distinct focused JVM methods passed (22 new bounded SUPPORT +362 selected
regressions)**, zero failures/errors/skips in the final compatible selections:

| Module | Passing methods | New retail SUPPORT |
|---|---:|---:|
| Database | 34 | 5 |
| Sales store | 5 | 5 |
| Local RPC | 184 | 0 |
| Catalog store | 19 | 3 |
| Application gateway | 104 | 9 |
| Shared UI | 38 | 0 |

New checks cover fixed carriers/keys, narrow canonical selectors, explicit
existing-order profile/refusal, immutable saved originals, target-bound
continuation and typed rejection remembrance before application ACK. They do not
qualify actual quote arithmetic or a successful exact-revision Applied result.

The first remaining batch terminated before gateway/UI verification completed;
its completed 19 catalog outcomes were retained. The unfinished selections were
rerun. Six manager-controller regressions then failed before their assertions:
the reflection fixture omitted the actual display mapper's explicit workspace
mode. The helper now binds `POLICY_FILTERED`; all six unchanged tests passed the
focused rerun, together with the 38 previously unrun UI methods. Original failed
results remain historical; no frozen input or assertion was weakened.

Commands from `apps/pos`:

```sh
./gradlew :core:database:compileKotlinJvm \
  :adapters:catalog-store:compileKotlinJvm :adapters:sales-store:compileKotlinJvm \
  :adapters:local-rpc:compileKotlinJvm
./gradlew :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain :adapters:local-rpc:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
./gradlew :core:database:jvmTest --tests '*retailorderrpcworkflowv1.*' \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSelectiveSessionInvalidationSupportingTest' \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSessionRevocationSupportingTest' \
  --tests '*authenticationexchange.*' \
  :adapters:sales-store:jvmTest --tests '*retailorderrpcworkflowv1.*' \
  :adapters:local-rpc:jvmTest
```

```sh
./gradlew :adapters:catalog-store:jvmTest --tests '*retailorderrpcworkflowv1.*' \
  --tests '*kitchenrpcworkflowv1.*' --tests '*foodcurrentpayablev2.*' \
  --tests '*foodfloordirectoryv1.*' \
  :adapters:app-gateway:jvmTest --tests '*retailorderrpcworkflowv1.*' \
  --tests '*warehouserpcworkflowv1.*' --tests '*stocktransferrpcworkflowv1.*' \
  --tests '*kitchenrpcworkflowv1.*' --tests '*managerorderpresentation.*' \
  --tests '*manageroriginalquotev1.*' \
  :ui:app:jvmTest --tests '*sessionpresentationv1.*' \
  --tests '*routerestorationv1.*' --tests '*SessionRuntimeFrozenNoAccessSlicesTest' \
  --tests 'com.ukkera.pos.app.navigation.AppNavigatorTest'
```

After the initial batch termination, only the unfinished gateway/UI selections
above were rerun. After the manager fixture correction, only its six tests and
the still-unrun UI selection were executed:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*managerorderpresentation.ManagerOrderPresentationControllerTest' \
  :ui:app:jvmTest --tests '*sessionpresentationv1.*' \
  --tests '*routerestorationv1.*' --tests '*SessionRuntimeFrozenNoAccessSlicesTest' \
  --tests 'com.ukkera.pos.app.navigation.AppNavigatorTest'
```

## Frozen expectations and limits

The independent [v1 supplement](../../designs/retail-order-rpc-workflow/README.md)
contains nine SUPPORT and three production L3 cases. All complete-case baseline
outcomes remain NOT_RUN. Passing a bounded assertion slice does not change them.
Controlled current views, journal replies and endpoint ports do not establish
native authority, business effects, atomic durability, actual RPC or restart.

Requirements review found no approved source for v1's first-create revision 1
and derived replacement revision 2. The separate
[v2 revision clarification](../../designs/retail-order-rpc-workflow/revision-clarification-v2.md)
preserves v1 and marks those exact result oracles unresolved. No implementation
value was substituted; positive exact result-revision acceptance is not claimed.
Independent quote arithmetic is preserved, not qualified by selector/port tests.

## Remaining development and deferred testing

- Official P2pKit 0.8.0-rc11 still attempts terminal transport Receipt before POS
  typed validation/durable remembrance. [Upstream #543](https://github.com/p2pKit/P2pKit/issues/543)
  owns the API gap; it is source-confirmed, not runtime-reproduced. Client-journal
  ACK is not SDK Receipt, and neither erases independently durable POS business
  results/effects/history. No maintained SDK fork or security bypass is introduced.
- Required genuine admitted-RPC/native/durable integration remains #50/#59.
  Native composition #55/#56/#57 and the earlier 20 lifetime-fixture failures
  remain unresolved. This checkpoint neither fixes nor reruns those fixtures.
- Broader retail carts/variants, parking, handoff/reassignment, collection,
  payment and complete paid-sale workflows remain #25/#26 and related owners.
- No new APK or installed test was produced for this retail source. The ordinary
  Android assembly was terminated during lint analysis before completion; the
  previous output does not qualify this source. The latest
  signed exported candidate remains kitchen revision `638e711e`; it cannot
  verify the new retail attachment. Deferred platform runs stay #63 and owner
  acceptance #61, both unpassed. Central implementation/verification remains held.

No Feature closure, owner-ready prototype or product acceptance is claimed.
