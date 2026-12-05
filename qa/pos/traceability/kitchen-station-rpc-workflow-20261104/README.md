# Kitchen station RPC checkpoint — 4 November 2026

Scope: [#30](https://github.com/ukkera/kmp-apps/issues/30) LF-KITCHEN-03,
[#49](https://github.com/ukkera/kmp-apps/issues/49) and
[#50](https://github.com/ukkera/kmp-apps/issues/50), under #6/#16.
Source: the commit containing this record, based on
`9dde768465134f1bfa5018d45aa933bc381b99e7`.

## Integrated source

Immutable KITCHEN selection connects the existing shared station board, fresh
Task review, separate Stage/Submit and original recovery/client acknowledgement
to the original Master/selected-Client routes and Android custody composition.
Fixed `pos.kitchen.{read,execute,lookup}/1` reuse the bounded v1 carriers and
NeverReinvoke. Existing profiles, formats and business transitions are unchanged;
no Desktop/Apple native implementation is added.

Reads admit only station-directory, FOOD STATION/TASK and exact station-profile
selectors. Discovery and task permissions stay separate. Writes admit only
legacy Station START/READY or normalized Preparation(Station START/READY), not
Send, cancellation, remakes, financial or other shared-key actions.

The exact retained resource session and registered physical audience travel
through the supervised endpoint into the protected writer. Native DISPLAY
ownership remains with the original Master; an admitted additional-device Client
is a separate audience. Current Master employee/session/device/policy, exact
station and current source/audience remain authoritative. Withdrawal denies
uncommitted effects/output without undoing already committed originals.
Canonical original-result requirements do not prepare a fresh transition against
progressed task revisions. Saved requests are not rewritten by fresh profile reads.

SDK activity is sampled before the protected final native clock. Subsequent
checks observe pure irreversible retirement state; native access/work expiry and
SDK outbound expiry remain separate. No shared SDK/native timebase is assumed.

[Public contract](../../contracts/local-kitchen-rpc-workflow.md) ·
[Shared workflow](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalKitchenWorkflow.kt) ·
[Protected writer](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/AtomicMasterStore.kt).

## Review and automated verification

Source review resolved the missing Client profile selection, a post-final-clock
SDK activity callback and two non-exhaustive generic configuration switches.
Both configuration switches explicitly exclude KITCHEN. Final source/harness
review found no remaining concrete defect in these bounded changes. This does
not qualify the unfinished production integration described below.

Affected database/business/RPC and app-gateway JVM/Android compilation passed;
Android application and Desktop Kotlin compilation passed. The focused JVM
batch passed 426 methods; 13 existing session-revocation methods passed in a
focused continuation. Across these compatible selections, **439 distinct
methods passed (29 new supporting +410 regressions)**, zero failures/errors/skips.

| Selection | Methods | New supporting methods |
|---|---:|---:|
| Database kitchen, authentication exchange and supplier resource/codec checks | 56 | 7 |
| Sales kitchen, original-resource and routing-correspondence checks | 22 | 8 |
| Catalog kitchen directory/execution checks | 4 | 2 |
| Inventory kitchen routing/profile and stock-transfer checks | 17 | 2 |
| Full local-rpc JVM suite | 184 | 0 |
| Gateway kitchen, supplier, warehouse, report and stock-transfer checks | 101 | 10 |
| Existing shared Kitchen board/controller/original-recovery checks | 42 | 0 |
| Existing selective/full RPC session revocation checks | 13 | 0 |

Commands from `apps/pos`:

```sh
./gradlew :adapters:sales-store:compileKotlinJvm :adapters:local-rpc:compileKotlinJvm
./gradlew :adapters:app-gateway:compileKotlinJvm \
  :adapters:app-gateway:compileAndroidMain :adapters:local-rpc:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
./gradlew :core:database:jvmTest --tests '*kitchenrpcworkflowv1.*' \
  --tests '*rpcsessionrevocation.*' --tests '*authenticationexchange.*' \
  --tests '*supplierworkflow.*' \
  :adapters:sales-store:jvmTest --tests '*kitchenrpcworkflowv1.*' \
  --tests '*foodoriginalresourcesv1.*' --tests '*foodoriginalroutingcorrespondencev1.*' \
  :adapters:catalog-store:jvmTest --tests '*kitchenrpcworkflowv1.*' \
  --tests '*foodkitchenexecutionv1.*' \
  :adapters:inventory-store:jvmTest --tests '*kitchenrpcworkflowv1.*' \
  --tests '*kitchenrouting.*' --tests '*stocktransferrpcworkflow*' \
  :adapters:local-rpc:jvmTest \
  :adapters:app-gateway:jvmTest --tests '*kitchenrpcworkflowv1.*' \
  --tests '*kitchenrouting.*' --tests '*kitchenhints.*' \
  --tests '*supplierrpcworkflow.*' --tests '*warehouserpcworkflowv1.*' \
  --tests '*reportrpcworkflowv1.*' --tests '*reportcompletev2.*' \
  --tests '*stocktransferrpcworkflow*' \
  :ui:app:jvmTest --tests '*independent.kitchenboard.*'
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSelectiveSessionInvalidationSupportingTest' \
  --tests 'com.ukkera.pos.database.LocalMasterRpcSessionRevocationSupportingTest'
```

The initial directory-based revocation filter matched no tests because those
two classes use the database root package. The explicit continuation ran all
13 methods; the already-passing selections were not repeated.

The first application compilation found the two configuration switches; their
explicit exclusions corrected the actual error before final compilation/tests.
No test guard or frozen expectation was weakened. Initial build failures remain
historical failures, not passing results.

### Supporting coverage, not whole-case acceptance

The six new test files contain 29 supporting methods: fixed procedure/carrier
selection, exact retained-session retirement, narrow typed selectors/bodies,
canonical original requirement declarations, and controlled gateway staging,
unchanged saved submission/recovery, malformed-result refusal and client-journal
acknowledgement. Controlled current views, endpoint replies and journal durability
answers do not prove genuine native authority, admitted RPC, business effects,
atomic persistence or restart. SDK Receipt/Host cache behaviour is absent from
the gateway ports.

The [supplementary v1 specification](../../designs/kitchen-station-rpc-workflow/README.md)
and original kitchen-board-actions-v1 expectations are preserved. All 40 whole
supplementary outcome rows remain NOT_RUN. Requirements review identified
acknowledgement-layer ambiguity, per-request audience clarification and missing
explicit SDK/native expiry oracles; whole-case qualification is not approved.
The bounded supporting oracles remain usable, not promoted to complete rows.

## Confirmed upstream durable-acknowledgement gap

Official P2pKit 0.8.0-rc11 decodes a terminal reply, attempts an automatic
transport Receipt, then returns to the POS bridge. POS binding checks, typed
validation and durable client remembrance follow that return. An accepted
Receipt can release the matching SDK private result body before application
acceptance. Separate durable POS business results/effects/history are not erased.

This is a source-confirmed missing supported integration seam, tracked in
[P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543) and POS #50/#59.
No runtime fault reproduction or exploitation is claimed. Evidence is pinned to
official tag commit `f4685604b726c0896711d437383accded235cba2`:
[Client ordering](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/internal/RpcClientEngine.kt#L402-L416),
[Host Receipt handling](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/internal/RpcHostEngine.kt#L464-L497),
[private-body release](https://github.com/p2pKit/P2pKit/blob/f4685604b726c0896711d437383accded235cba2/library/p2p-rpc/src/commonMain/kotlin/dev/p2pkit/rpc/internal/RpcHostEngine.kt#L806-L813).

KRPC-007 requires an official durability-controlled acceptance/Receipt path and
meaningful production integration. Client presentation acknowledgement is not
that Receipt. This requirement is unfinished development, not deferred device
testing. No SDK fork, security bypass or replacement receipt infrastructure is added.

## Remaining development and deferred acceptance

Complete Master Send/two-station effects, authentic source/audience cuts, original
lookup after progression, atomic result/effects/audit/outbox retention and
close/reopen remain unqualified in #59. Genuine current-schema native lifetime
remains #56 → #59 with #55/#57; earlier 20 lifetime-fixture failures are unresolved,
not rerun or reclassified here. Wider kitchen reservations/courses/cancellation/
remakes/PAPER and other #30 obligations are not completed by START/READY routing.
#30/#49/#50 remain open for actual unfinished scope/integration.

No APK assembly or installation/runtime run was repeated for this checkpoint.
Existing signed candidates remain bound to `9dde7684`, not these kitchen changes.
Deferred runtime is [#63](https://github.com/ukkera/kmp-apps/issues/63); owner
acceptance is [#61](https://github.com/ukkera/kmp-apps/issues/61), both unpassed.
Central implementation and verification remain held.
