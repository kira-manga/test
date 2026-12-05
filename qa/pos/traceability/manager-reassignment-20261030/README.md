# Manager reassignment and original recipient history — 30 October 2026

Bounded local implementation for #25 / OWN-06 / LF-ORDER-02, with native history
under #51, shared UI under #40 and production integration under #59.
**Implemented and source-reviewed; production integration unverified.**
This does not complete the Feature or establish an owner-ready build.

## Integrated behavior

- Explicit Orders `reassign:ORDER_ID` page and separate protected
  `sales.order.reassignment` v1 read. `manager:ORDER_ID` remains read-only.
  The query is registered through the same commerce repository wrapper and exact
  service whitelist. The gateway requires both the new query and collection v2.
- Additive `REASSIGN_ORDER` on unchanged `sales.collection.stock` v2. Required
  original operation ID/body, expected revision, prior owner, recipient, exact
  reason and manager evidence. Fresh preparation re-reads the target; saved
  requests are not re-prepared, automatically submitted or retargeted on retry.
- The existing authoritative writer independently checks the current manager,
  account/session/device/policy, actual order/prior owner, protected receiving
  eligibility and both closing/work-capacity cuts. No impersonation or accepting
  cached permission is introduced. Only normalized, unlocked, unpaid clothing/
  supermarket orders are supported by this bounded command.
- Atomic proposed order/old-work/new-work updates and operation-keyed create-only
  manager audit preserve creator, original quote/context/source references,
  stock demand, collection/payment records and cash custody. Unknown physical
  states require their existing resolution paths; no new financial action occurs.
- Core original-recipient projection uses genuine C1 and event-activated enrollment
  origins, strictly before the registered command, with complete native lineage,
  active callback/coroutine fencing, exact handoff grants/deny precedence and the
  existing shared history budget. Null is proven absence/ineligibility; missing
  origins or unsupported history remain unavailable. No credential or recipient
  principal is returned, and no recipient login/device session is required.
- The installed native applied producer requires this recipient-before observation
  **before** full stock/business accounting. Historical dependencies must already
  complete their own native joins. Live consumers rely separately on the current
  protected writer and contiguous native settlement; they do not invent an
  already-completed historical scan for a newly committed command.
- Closed ordinary rejection replay independently derives the first refusal from
  genuine original-before sources and closes exact original manager authorization,
  result/resources/dependencies and native operation/journal/audit/outbox/branch
  mutations. Missing sources and technical encoding/stock/capacity failures roll
  back/defer as uncertainty, not fabricated business refusals. The explicit
  recipient work limit remains a deterministic refusal.
- Common UI retires stale selector/page/form capabilities, prevents physical or
  owner-only actions in manager contexts, preserves Arabic input and keeps the
  original saved/result coordinates during refresh, cancellation and lost replies.

Separate source review covered the domain, gateway/UI, core timeline, closed
refusal lane and actual startup/writer/service registration boundaries. The
self-owned Android factory pairs the same database, protected security, native
owner/verifier, stock projection and business producer. Existing startup retains
all-capture/source/lineage/resource closure and actual native read close.

[Business contract](../../contracts/LOCAL-MANAGER-REASSIGNMENT-v1.md) ·
[Historical API contract](../../contracts/LOCAL-HISTORICAL-RECIPIENT-v1.md) ·
[Command/writer](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalCollectionStockHandler.kt) ·
[Native refusal producer](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalOrderReassignmentRejectionProducer.kt) ·
[Recipient timeline](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeHistoricalLocalHandoffRecipientTimeline.kt) ·
[Gateway](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalManagerReassignmentWorkflow.kt).

## Verification scope

[Frozen reassignment v1](../../freezes/manager-reassignment/cases-v1.json) contains
29 cases and 13 fixtures. [Frozen historical recipient v1](../../freezes/historical-recipient/cases-v1.json)
contains 12 cases and eight fixtures. Neither freeze was weakened or rewritten.
[Case/slice map and remaining obligations](CASE-STATUS.csv) keeps every whole
case **NOT_RUN**; controlled slices are not whole-case or native/RPC passes.

The domain slice binds public create → offer → separate accept revisions 1/2/3
for semantic R16/R17/R18, rather than manufacturing numeric revision 17. UI-created
IDs are observed original UI coordinates, not falsely equated with deterministic
command fixtures. The frozen payable oracle remains **29640 minor EGP**.

Controlled app tests exercise real codecs/gateway/controller with scripted session/
transport replies and a unit journal. Its staging enum is **not** durable storage.
Domain tests exercise pure production transitions with controlled authorization.
No current native manager/recipient proof, committed transfer, native closed refusal,
RPC request or restart was executed by these slices.

## Executed checks and retained failures

The commit containing this record identifies the integrated production/test source.
The final production sources were unchanged after the following coordinated run:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*managerreassignmentv1.*' --tests '*manageroriginalquotev1.*' \
  --tests '*managerorderpresentation.*' --tests '*managerorderreviewv1.*' \
  :adapters:sales-store:jvmTest :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --offline --console=plain
```

**Exit 0, 3m35s: 84 gateway and 56 sales-store methods passed**, zero failures,
errors or skips. Gateway/commerce JVM and affected Android library compilation
executed. Android entry and Desktop were compatible/up-to-date; both compiled
successfully in the preceding source-compatible checkpoint.

Earlier `:domain:sales:jvmTest` passed **81 methods** (six new independent domain
slices and 75 unchanged regressions). Earlier `:ui:app:jvmTest` passed **68 unchanged
UI regressions**. Their production/test inputs remain unchanged; these are distinct
results, not another full-system run. The domain/core JVM and core Android source
also compiled. [All 289 method results across the applicable runs](METHOD-RESULTS.csv)
include **22 new controlled reassignment slices**, not 22 complete business cases.

Two initial failures are preserved separately: cross-module use of an internal
`StoredAggregate` constructor prevented compilation; the correction reads actual
retained writes without exposing a constructor or fabricating native rows. Then
an initial gateway run had **49 PASS / 1 FAIL**: the wrong-page test selected a
second order without granting that target, receiving correct DENIED before its
intended page-binding assertion. Only that controlled setup now grants both exact
targets, while retaining the same wrong-page UNAVAILABLE assertion and strengthening
actual-selector/no-write checks. Frozen inputs/business outcomes, default grant
fixtures and distinct denial tests remain unchanged. Neither failure is retroactively
counted as a pass. The corrected pre-connection gateway run passed 84 methods;
only the final run above is used for the connected source.

**NOT_RUN:** genuine native reassignment/recipient timeline/refusal history,
production durability/restart/RPC, new APK installation and Apple execution.
No build, unit count or source review substitutes for those outcomes.

## Remaining requirements and compatibility

- Genuine current native authoring, both applied and refused history, subsequent
  source consumption, duplicates/conflicts, concurrency, revoke/commit ordering,
  cancellation/lost replies, restart, permissions/private access and backup restore
  require production persistence/admitted-RPC execution. Native harness compilation
  or a historical signed APK cannot supply those results.
- Historical receiving currently supports unchanged origin-bound policy/configuration.
  Missing origins, unsupported policy/configuration changes and old census-only
  controllers are unavailable, never accepting defaults. Apple integrations must
  supply genuine chronological account/native lifecycle support before qualifying
  this behavior. Safe older-binary downgrade/reopen is unverified.
- Timeline storage shares the existing 64 MiB history workspace; near-capacity
  compatibility and cancellation/resource reclamation remain unmeasured.
- The additive audit kind uses existing aggregate storage, not a new Room entity;
  no Room schema, native table/tag or existing command/journal format was changed.
- Paid, partly collected, unknown-payment, food and broader supervised ownership,
  full creator/collector/cash history and all other original POS scope remain required.
  This bounded path does not pass all of OWN-06 or close #25/#51.
- Official P2pKit 0.8.0-rc8 is consumed. [Upstream #531](https://github.com/p2pKit/P2pKit/issues/531)
  remains the supported physical callback/lifetime/exact-close dependency at the
  recorded check; no library fork or serving bypass is introduced.
- [Android runtime attempt](../native-retail-baseline-host-20261030/RUNTIME.md)
  established no installed/native business result. Manual owner/device/RTL checks
  remain separate in #61. Central implementation **and verification remain held**.
