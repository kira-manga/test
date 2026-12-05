# Fulfillment handover public contract binding

Partial binding for `FUL-HPR-G01`–`FUL-HPR-G05`. This describes public declarations and their documented meanings. It does not define test expected results, freeze cases, or claim execution or acceptance. Exact source snapshots and hashes are recorded separately.

`B` means **Fulfillment handover presentation: bounded public behavior**, §Intended shared surface (lines 9–21), §Observable handover rules (23–43), and §Verification layers (45–52). Those requirements remain authoritative. Declaration excerpts below omit bodies and unrelated members explicitly; they add no fields or behavior.

Source abbreviations:

| Ref | Public declaration source |
| --- | --- |
| W | `com.ukkera.pos.app/LocalWorkflowContracts.kt` |
| F | `com.ukkera.pos.app/LocalFoodWorkflowContracts.kt` |
| A | `com.ukkera.pos.app/AppDependencies.kt` |
| O | `com.ukkera.pos.sales.store/LocalFoodReadsV1.kt` |
| C | `com.ukkera.pos.sales.store/LocalFoodFinancialReadsV1.kt` |
| S | `com.ukkera.pos.sales.store/LocalFoodContractV1.kt` |
| P | `com.ukkera.pos.sales.store/LocalFoodFinancialContractV1.kt` |
| H | `com.ukkera.pos.sales.store/LocalFoodHandoffContractV2.kt` |
| R | `com.ukkera.pos.database/ReadContract.kt` |
| D | `com.ukkera.pos.sales/FoodPreparation.kt`; `FoodFinancial.kt` |

## G01 — queries, responses, identifiers and observation boundaries

The concrete UI selectors, all nested in `LocalFoodUiQuery`, are (F:10–25):

```kotlin
data class MyChecks(val after: DomainId? = null) : LocalFoodUiQuery
data class Check(val orderId: DomainId, val afterPortionId: DomainId? = null) : LocalFoodUiQuery
data class Collection(val collectionId: DomainId) : LocalFoodUiQuery
```

The public call is `suspend fun read(query: LocalWorkflowQuery): LocalReadResult` (W:539). A concrete bounded input is `LocalWorkflowQuery(workflow = LocalWorkflow.FULFILLMENT, food = LocalFoodUiQuery.Check(orderId, afterPortionId))`; the other two selectors occupy the same `food` parameter. `LocalWorkflowQuery` declares `workflow: LocalWorkflow`, `search: String = ""`, `reference: LocalRecordReference? = null`, `cursor: String? = null`, and `food: LocalFoodUiQuery? = if (workflow.usesFoodQueries) LocalFoodUiQuery.MyChecks() else null` (W:361–375). `FULFILLMENT.usesFoodQueries` is true. Its food query requires empty `search`, null `reference`, null generic `cursor`, null `pricePreview`, and null `branchReport` (W:391–392).

The UI response declaration excerpts are (W:398–438; F:118–127,154–156):

```kotlin
data class Available(val page: LocalWorkflowPage) : LocalReadResult
data class Unavailable(val problem: LocalServiceProblem,
    val foodReason: LocalFoodUnavailable? = foodUnavailableReason(problem)) : LocalReadResult

// LocalWorkflowPage members relevant to this surface:
val workflow: LocalWorkflow
val records: List<LocalRecord>
val forms: List<LocalActionForm>
val notice: LocalText? = null
val nextCursor: String? = null
val food: LocalFoodUiPage? = null

data class LocalFoodUiPage(val query: LocalFoodUiQuery, val companyId: DomainId, val branchId: DomainId,
    val actorId: DomainId, val branchRevision: Revision, val observedAt: UtcInstant,
    val body: LocalFoodUiBody, val next: LocalFoodUiQuery? = null)

// LocalFoodUiBody alternatives relevant to this surface:
data class Checks(val checks: List<LocalFoodUiCheck>) : LocalFoodUiBody
data class Check(val check: LocalFoodUiCheck, val portions: List<LocalFoodUiPortion>,
    val originalQuotedTotal: Money, val chargeResolutionRequired: Boolean,
    val financial: LocalFoodUiFinancial? = null) : LocalFoodUiBody
data class Financial(val query: LocalFoodUiQuery, val groups: List<LocalFoodFinancialGroup>,
    val links: List<LocalFoodFinancialLink>) : LocalFoodUiBody
```

Constructor constraints keep food pages separate from generic records/cursors: `records` is empty, `nextCursor` is null, and `food` is present in this workspace. `forms` has at most 32 distinct actions. `Checks` has at most 20 distinct orders; `Check.portions` has at most `minOf(8, check.portionCount)` distinct portions. `MyChecks.next` is another `MyChecks` with a nonnull, changed `after`; `Check.next` preserves `orderId` and has a nonnull, changed `afterPortionId`. Collection has no permitted `next` alternative. These are declared DTO bounds, not a mandated fetch count or a claim of one coherent multi-page cut (W:409–417; F:122–127,176–189).

Relevant `LocalServiceProblem` values are `NOT_CONFIGURED`, `NOT_IMPLEMENTED`, `DENIED`, `SESSION_ENDED`, `UNAVAILABLE`, `STORAGE_UNCERTAIN`, `INVALID_INPUT`, `RETRY_LATER`, `FOOD_TARGET_UNAVAILABLE`, `FOOD_CAPACITY_REQUIRED`, `FOOD_NOT_PRECOLLECTION`, and `FOOD_PAYMENT_UNRESOLVED` (W:424–431). `foodReason` is constrained to the declared `foodUnavailableReason(problem)` mapping (W:434–436; F:49–56):

| Problem | `LocalFoodUnavailable` value |
| --- | --- |
| `FOOD_TARGET_UNAVAILABLE` | `TARGET_UNAVAILABLE` |
| `FOOD_CAPACITY_REQUIRED` | `CAPACITY_REQUIRED` |
| `FOOD_NOT_PRECOLLECTION` | `NOT_PRECOLLECTION` |
| `FOOD_PAYMENT_UNRESOLVED` | `PAYMENT_UNRESOLVED` |
| Other problem | `null` |

`Available` and `Unavailable` are distinct public alternatives. B:30–36 supplies the failure-versus-empty and protected-owner-read meaning; no fixed failure text is declared here. `LocalText` contains `english: String` and `arabic: String`, each bounded to 2048 characters (W:8–10).

Scalar dependencies are concrete public types in `com.ukkera.pos.types`: `DomainId(public val value: String)` and `OperationId(public val value: String)` admit canonical lowercase UUID strings; these are distinct types, not grants. `Revision(public val value: Long)` requires a nonnegative value; its serializer represents the counter as a scalar decimal string. `UtcInstant(public val value: kotlin.time.Instant)` exposes `parseCanonical(text: String)` and `canonicalString(): String`; canonical parsing requires a UTC `Z` representation of at most 64 characters. `Money(currency: Currency, minor: Long)` uses exact minor units, with the declared currency `EGP(2)`. `Quantity(unitId: DomainId, scaled: Long, scale: Int)` retains an explicit unit/precision snapshot. Food UI portions require `quantity.scaled > 0`. These scalar serializers do not establish a serialized wire schema for the UI DTOs (`Identifiers.kt`:18–40,59–65,90–101; `BusinessTime.kt`:22–38; `Money.kt`:13–25; `Quantity.kt`:21–37; F:85).

The UI gateway's returned `LocalWorkflowPage.forms` and `food.body` provide a concrete controlled-response inspection boundary. The assigned declarations do not expose a rendered-form inspection API or a workflow-entry consumer/callback association. That consumer binding remains absent from G01.

The protected endpoint is a separate observation layer (O:16–21,57–61; C:12–14,79–87; S:18; P:21; R:12–24,45–58):

| Boundary | Exact public binding |
| --- | --- |
| Owner/order endpoint | `LocalFoodProfileV1.QUERY = ReadKey("sales.food.read", 1)`; `LocalFoodQueryV1.Own(after: DomainId? = null, limit: Int = 20)` / `Order(orderId: DomainId, afterPortionId: DomainId? = null, limit: Int = 8)`; serial names `OWN` / `ORDER` |
| Financial endpoint | `LocalFoodFinancialProfileV1.QUERY = ReadKey("sales.food.financial.read", 1)`; `LocalFoodFinancialQueryV1.Collection(collectionId: DomainId)`; serial name `COLLECTION` |
| Request | `ReadRequest(public val query: ReadKey, public val payload: StoredBytes)`; actor, branch and permission claims are not request fields |
| Outer success | `ReadReply.Data` has an internal constructor and public `payload: StoredBytes`, `branchRevision: Revision`, `observedAt: UtcInstant` |
| Outer failure | `ReadReply.Unavailable(public val reason: ReadFailure)`; values `AUTHORIZATION_DENIED`, `WRONG_SCOPE`, `UNKNOWN_QUERY`, `MALFORMED_REQUEST`, `WRITER_NOT_QUALIFIED`, `STORAGE_UNCERTAIN`, `SERVICE_BUSY` |
| Order payload | `LocalFoodReadResultV1(orders: List<LocalFoodOrderSummaryV1> = emptyList(), detail: LocalFoodOrderDetailV1? = null, tasks: List<LocalFoodStationTaskViewV1> = emptyList(), nextAfter: DomainId? = null, unavailable: LocalFoodReadUnavailableV2? = null)`; unavailable values `TARGET_UNAVAILABLE`, `CAPACITY_REQUIRED`, with all result data/cursor absent when unavailable |
| Collection payload | `LocalFoodFinancialReadResultV1.Collection(value: LocalFoodCollectionViewV1)` or `Unavailable(reason: LocalFoodFinancialUnavailableV1)`; serial names `COLLECTION` / `UNAVAILABLE`; unavailable values `TARGET_UNAVAILABLE`, `CAPACITY_REQUIRED` |

The endpoint declarations establish typed payloads and source metadata. They do not establish a UI field, a protected admission fixture, a public constructor for `ReadReply.Data`, or a complete RPC transport/harness binding. B §Verification layers keeps those observation layers separate.

## G02 — owner, portion, service and paid-state evidence

The exact relevant UI DTO constructors are (F:63–85):

```kotlin
data class LocalFoodUiService(val channel: String, val reference: String, val seatNote: String)
data class LocalFoodUiCheck(val orderId: DomainId, val ownerId: DomainId, val orderStorageRevision: Revision,
    val activity: String, val service: LocalFoodUiService, val portionCount: Int,
    val handoffId: DomainId?, val recipientId: DomainId?, val workClosed: Boolean = false,
    val collectionId: DomainId? = null)
data class LocalFoodUiPortion(val portionId: DomainId, val description: String, val quantity: Quantity,
    val itemNote: String, val preparationDomainRevision: Revision, val preparation: LocalFoodPreparation,
    val fulfillment: LocalFoodFulfillment, val started: Boolean, val cancellationRequested: Boolean)
data class LocalFoodUiFinancial(val collectionId: DomainId, val collectionDomainRevision: Revision,
    val status: String, val collected: Money, val remaining: Money, val refundDue: Money?,
    val pendingClaimCount: Int, val paymentUnresolved: Boolean)
```

| Evidence | Exact declared values/meaning |
| --- | --- |
| Ownership | `MyChecks` requires every `check.ownerId == page.actorId`; `Check` requires `check.orderId == query.orderId` and `check.ownerId == page.actorId` (F:159–160). This is response association; the current master still authorizes the protected read (B:35–40). |
| Activity/channel | `activity` admits `RESTAURANT`, `CAFE`; `service.channel` admits `DINE_IN`, `COUNTER`, `TAKEAWAY`. These are strings with closed constructor sets (F:71–80). |
| Preparation | `LocalFoodPreparation`: `NOT_SENT`, `QUEUED`, `PREPARING`, `READY`, `CANCEL_PENDING`, `CANCELLED_BEFORE_START`, `WASTE_AFTER_START` (F:57). |
| Handover | `LocalFoodFulfillment`: `NOT_HANDED_OVER`, `SERVED`, `PICKED_UP` (F:58). No inferred handover from preparation readiness is declared. |
| Financial status | `status` admits `LOCKED_UNPAID`, `PART_PAID`, `OUTCOME_UNKNOWN`, `COVERED`, `FINALIZED_PAID`, `CANCELLED_REFUND_OBLIGATION`; money amounts shown here are nonnegative, `pendingClaimCount` is `0..64` (F:66–68). `COVERED` and `FINALIZED_PAID` are distinct declared values. |
| Action availability | `LocalWorkflowPage.forms: List<LocalActionForm>` is the public form surface. Its declaration comment says a form is returned only for a known, actually wired handler after current authorization of the read (W:326–340); it is not a master mutation grant (B:18–20). |

The endpoint also exposes `LocalFoodOrderSummaryV1.ownerId`, `LocalFoodServiceV1.channel: LocalSalesChannel`, and `FoodPreparationState.status`, `fulfillment`, `revision`, `servedAt`, `pickedUpAt`, and `cancellationRequestedAt` (O:32–44; S:43–51; D `FoodPreparation.kt`:55–70). The domain handover enum uses the same three names; `FoodCollectionStatus` contains the same six financial status names (D `FoodPreparation.kt`:10–16; `FoodFinancial.kt`:94). These are separate public types, not an implicit conversion rule.

**Still absent:** B:25–29 requires a *qualifying* owned portion but does not state a complete qualifier. These declarations supply no necessary-and-sufficient combination of preparation, cancellation, work-closed, payment, relationship and current permission facts for offering either handover form. There is no public `qualified`, `canServe`, `canPickup` or action-grant field. Readiness, zero remaining money, a paid-status string, or a constructor default cannot independently fill that requirement. G02 remains partial.

## G03 — Collection-to-Order/channel/revision association

At the UI layer, `LocalFoodUiBody.Financial` has exactly `query`, `groups` and `links`. `LocalFoodFinancialGroup(key: String, title: LocalText, values: List<LocalRecordValue>)` uses display keys; `LocalFoodFinancialLink(title: LocalText, query: LocalFoodUiQuery)` is navigation. `LocalRecordValue(label: LocalText, value: LocalText)` contains text. None declares a structured Collection owner, order ID, service channel or Order storage revision (F:108–120; W:221). `LocalFoodUiCheck.collectionId` and `Check.financial.collectionId/collectionDomainRevision` are available on the owned Check response; that does not add them to a Collection financial body (F:63–85,125–127).

The protected endpoint offers these exact relation-bearing DTO declarations (C:26–44; O:32–44):

```kotlin
public data class LocalFoodCollectionViewV1(public val collectionId: DomainId, public val orderId: DomainId,
    public val collectionStorageRevision: Revision, public val collectionDomainRevision: Revision,
    public val orderStorageRevision: Revision, public val lockedCommercialStorageRevision: Revision,
    public val status: String, public val originalPayable: Money, public val collected: Money,
    public val unpaidRemaining: Money, public val saleId: DomainId?, public val cancellationRefundId: DomainId?,
    public val workClosed: Boolean, public val portions: List<LocalFoodFinancialPortionWorkV1>,
    public val attempts: List<LocalFoodPaymentAttemptViewV1>, public val refundLiabilityDue: Money,
    public val unresolvedClaimIds: List<DomainId>, public val executionProfile: String = "NONPHYSICAL_ONLY")
public data class LocalFoodOrderSummaryV1(public val orderId: DomainId, public val ownerId: DomainId,
    public val revision: Revision, public val activity: LocalSalesActivity, public val service: LocalFoodServiceV1,
    public val portionCount: Int, public val handoffId: DomainId?, public val intendedRecipientId: DomainId?,
    public val financialCollectionId: DomainId? = null, public val workClosed: Boolean = false)
public data class LocalFoodFinancialPortionWorkV1(public val portionId: DomainId,
    public val originalQuantity: Quantity, public val preparationDomainRevision: Revision,
    public val preparationStatus: FoodPreparationStatus, public val fulfillment: FoodFulfillmentStatus,
    public val stockOrigin: FoodStockOrigin, public val reservationStatus: String,
    public val chargeDecisionRequired: Boolean)
```

The summary's `financialCollectionId` and `workClosed` are annotated to omit their defaults on serialization (O:35–36). The Collection payload has an explicit Order ID and separately named Collection domain/storage, Order storage and locked-commercial storage revisions. It has no service/channel field or owner ID. Its `status: String` has no closed-value constraint in this DTO. The owned Order payload supplies `ownerId` and `service.channel`; `LocalFoodServiceV1` permits only `DINE_IN`, `COUNTER`, `TAKEAWAY` (S:43–51). `summary.revision` is declared generically as `Revision`; these excerpts do not publicly specify its equivalence to `collection.orderStorageRevision`.

**Still absent at the UI layer:** a structured, current selected-owned-Order/channel association for a Collection financial response. A display value or navigation link does not define it. **Still absent from the declarations alone:** a complete public rule for reconciling the separate endpoint reads, their revision semantics and current relationship. No extra lookup, automatic selection, snapshot merge or fabricated UI property follows from these fields. B:30–33 supplies the current-association requirement; endpoint observations may bind their own cases without pretending to be UI projection observations. G03 remains partial.

## G04 — session, explicit action and original-operation recovery

The actual public session declarations are in A, rather than standalone files named `LocalBranchRuntime.kt` or `LocalBranchSessionContracts.kt`:

| Public type/port | Relevant exact declarations |
| --- | --- |
| `SessionDisplayContext` | `actorId: DomainId`, `companyId: DomainId`, `branchId: DomainId?`, `actorName: String`, `companyName: String`, `branchName: String?`, `allowedAreas: Set<AppArea>`, `localDraftEpochs: LocalSessionDraftEpochs? = null` (A:29–38). Display projection, never principal/token/financial owner. |
| `LocalSessionAttachmentKey` | `ownerId: DomainId`, `generation: Long`; generation is positive. Presentation identity, never credential/permission/native lifetime (A:92–95). |
| `LocalSessionCheckResult` | `attachmentKey: LocalSessionAttachmentKey?`; `Current(display: SessionDisplayContext, attachmentKey: LocalSessionAttachmentKey? = null)` / `Unavailable(problem: LocalServiceProblem, attachmentKey: LocalSessionAttachmentKey? = null)` (A:97–114). The key is captured with the checked result; a replacing adapter must bind it. |
| `LocalSessionLifecycle` | `ACTIVE`, `LOCKED`, `REAUTHENTICATION_REQUIRED`, `AUTHORITY_UNAVAILABLE`, `STORAGE_UNCERTAIN` (A:90). |
| `BranchUiSession` | `display: SessionDisplayContext`, `workflows: LocalWorkflowGateway`, `lifecycle: StateFlow<LocalSessionLifecycle>?`, `attachmentUpdates: StateFlow<LocalSessionAttachmentKey?>?`, `attachmentKey: LocalSessionAttachmentKey?`, `fun isCurrent(): Boolean`, `suspend fun current(): LocalSessionCheckResult`, `suspend fun refresh(): LocalSessionCheckResult`, `suspend fun mayRestore(route: AppRoute): Boolean`, `fun close()`, `suspend fun logout(): LocalSessionEndResult` (A:128–166). Each protected operation independently reauthorizes. Null monitoring is not proof of currentness. |

`LocalAction.FOOD_SERVE` and `FOOD_PAID_PICKUP` have declared primary workflow `FOOD`. The public `fun canAppearIn(target: LocalWorkflow): Boolean` also admits each in `FULFILLMENT`; this is a presentation registry, not permission. `LocalFoodUiQuery.canAppearIn(target)` admits only `MyChecks`, `Check` and `Collection` in Fulfillment (W:22,62,68,84–92; F:32–35; B:34–40). Other existing generic Fulfillment actions remain outside this bounded food binding.

`LocalActionForm` declares `action: LocalAction`, `version: Int`, `title: LocalText`, `fields: List<LocalFormField>`, `explanation: LocalText? = null`, `confirmation: LocalText? = null`, `reservedOperationId: OperationId? = null`, and `openingAllocations: LocalOpeningAllocationPage? = null`. Version is `1..1000`, fields are at most 32 and distinct. The reserved ID is documented as a financial-observation ID, not a newly invented collection/payout ID (W:327–340).

The concrete command/recovery declarations are (W:441–564):

```kotlin
class LocalCommandIntent(
    val operationId: OperationId, val action: LocalAction, val formVersion: Int,
    val reference: LocalRecordReference?, values: List<LocalScalarInput>,
    val lineField: LocalField? = null, lines: List<LocalInputLine> = emptyList())
// Public intent inspection properties: val values: List<LocalScalarInput>; val lines: List<LocalInputLine>.
data class LocalScalarInput(val field: LocalField, val value: LocalScalarValue)
data class LocalPendingOperation(val operationId: OperationId, val action: LocalAction, val label: LocalText,
    val summary: List<LocalRecordValue> = emptyList(), val submitAllowed: Boolean = false,
    val phase: LocalPendingPhase = LocalPendingPhase.STAGED, val recordedDecision: LocalRecordedDecision? = null)
```

| Result family | Exact nested alternatives/parameters |
| --- | --- |
| `LocalStageResult` | `Staged(operation: LocalPendingOperation)`; `NotStaged(problem: LocalServiceProblem, field: LocalField? = null)`; `Uncertain(operationId: OperationId)` |
| `LocalOperationResult` | `Recorded(operationId: OperationId, decision: LocalRecordedDecision, message: LocalText, result: LocalRecord? = null, replayed: Boolean = false, food: LocalFoodOperationDetails? = null)`; `Pending(operation: LocalPendingOperation)`; `Unresolved(operationId: OperationId, problem: LocalServiceProblem)` |
| `LocalPendingResult` | `Available(operations: List<LocalPendingOperation>, nextCursor: String? = null)`; `Unavailable(problem: LocalServiceProblem)` |
| `LocalAcknowledgementResult` | `Acknowledged(operationId: OperationId)`; `Unresolved(operationId: OperationId, problem: LocalServiceProblem)` |

`LocalPendingPhase` values are `STAGED`, `DISPATCH_UNRESOLVED`, `RECORDED_UNACKNOWLEDGED`; `LocalRecordedDecision` values are `APPLIED`, `REJECTED`, `RECORDED_ONLY`. Pending pages hold at most 100 distinct operation IDs; nonnull pending cursors have length `1..512`. Recorded-unacknowledged pending metadata has a nonnull decision and `submitAllowed == false` (W:467–525).

The recorded food metadata exposes these exact fields (F:193–202):

```kotlin
data class LocalFoodRecordedPortion(val portionId: DomainId, val preparationDomainRevision: Revision,
    val preparation: LocalFoodPreparation, val originalIssueId: DomainId?)
data class LocalFoodOperationDetails(val code: String, val orderId: DomainId?, val orderStorageRevision: Revision?,
    val portions: List<LocalFoodRecordedPortion>, val followUp: LocalFoodUiQuery?)
```

The gateway declares `stage(intent: LocalCommandIntent): LocalStageResult`, `submit(operationId: OperationId): LocalOperationResult`, `lookup(operationId: OperationId): LocalOperationResult`, `pending(cursor: String? = null): LocalPendingResult`, and `acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult`, all suspend functions (W:552–564). Its public contract says staging persists the same immutable ID/action/body without business mutation; submit uses the stored original actor/body, and authenticated lookup/pending preserve unknown outcomes. `NotStaged` certifies no staging or dispatch; `Unresolved` is not a durable rejection or authoritative absence. Acknowledgement is client presentation archival, not deletion of master/financial evidence (W:529–537,487–525,555–564; B:37–43).

The separate public wire commands are (S:96–98; P:93–97):

```kotlin
// LocalFoodRequestV1; @SerialName("SERVE")
public data class Serve(public val orderId: DomainId, public val expectedOrderRevision: Revision,
    public val portionId: DomainId, public val expectedPortionRevision: Revision) : LocalFoodRequestV1
// LocalFoodFinancialRequestV1; @SerialName("PAID_PICKUP")
public data class PaidPickup(public val orderId: DomainId, public val expectedOrderRevision: Revision,
    public val collectionId: DomainId, public val portionId: DomainId,
    public val expectedPortionRevision: Revision) : LocalFoodFinancialRequestV1
```

The PaidPickup declaration comment states: “Ready is not pickup. This explicit transition checks actual finalized paid food coverage.” It supplies no UI qualification predicate. `LocalRecordReference.revision: Revision? = null` is explicitly the owning service's domain revision, never an inferred storage generation (W:213–220).

**Still absent:** an action-specific public UI form version/field schema, the form-to-wire field/revision mapping, a structured original-actor field for pending/result inspection, and a rendered explicit-action/portion-callback consumer binding. The generic port, pending/result identities and recorded portion metadata are concrete; their existence does not fill those facts or establish native/master authorization. G04 remains partial.

## G05 — response context, source revision and obsolete association

`LocalFoodUiPage` supplies the exact selected `query`, company, branch, actor, `branchRevision` and `observedAt`; the enclosing `LocalWorkflowPage` supplies `workflow`. Check response constraints associate Order and owner to that response. A Collection body associates `body.query == page.query`, but supplies no structured selected-Order/channel relation (F:154–175). B:18–20 defines these as observed presentation provenance, not mutation authority.

The endpoint's `ReadReply.Data` supplies `branchRevision` and `observedAt`. Server-derived `ReadContext(scope: BranchScope, actorId: DomainId, key: ReadKey, semanticDigest: PayloadDigest)` has an internal constructor and is not an operation ID or reusable authority (R:18–24,50–58). Those context properties are not fields of `ReadReply.Data`. The generic source-revision type is not the Order storage revision, Collection domain revision, or portion preparation domain revision merely because each uses `Revision`.

`LocalSessionCheckResult.attachmentKey` associates a *session-check* result with its captured attachment. `LocalOperationResult.operationId` associates original-command recovery. Neither is a declared property of a workflow read result. The supplied UI read declarations have no attachment key, navigation-entry identity, request nonce, obsolete flag, callback-generation field, read/callback association token, or source-age cutoff.

**Still absent:** a public presentation-consumer contract for associating each asynchronous read/form callback with its active entry/session/selection and observing that an old completion is rejected. B:41–43 supplies the required behavior, but no timestamp cutoff, latest-request algorithm, exact read count or prefetch policy follows from it. Identical queries across reentry or session replacement do not gain an entry identity from these DTOs. G05 remains partial.

## Remaining facts needed before freezing dependent cases

| Gap | Concrete facts now bound | Remaining public facts |
| --- | --- | --- |
| G01 | UI selectors/defaults, gateway read, payload/result/error alternatives, typed cursors/IDs; separate protected endpoint DTOs/read keys | Public presentation consumer/render inspection and full protected RPC harness binding, if those layers are required |
| G02 | Owner association, service values, portion preparation/handover states, financial status values, returned form surface | Complete qualifying predicate and current action-grant/paid-coverage evidence rule |
| G03 | Owned Check's Collection link; endpoint Collection Order ID and named revisions; endpoint Order owner/service | Structured UI Collection-to-selected-Order/channel/currentness evidence; public rule joining separate endpoint observations and defining generic Order-summary revision semantics |
| G04 | Session/attachment/lifecycle contracts, explicit intent, original-ID stage/submit/lookup/pending/ack results, separate wire Serve/PaidPickup DTOs | Exact handover UI form field/version/revision mapping and consumer/action/actor/portion observation |
| G05 | Query/workspace/company/branch/actor/source metadata; captured session-check key and original command IDs | Public entry/attachment/read/callback association and obsolete-completion observation |

These are binding gaps, not implementation or test results. B §Verification layers preserves the full business, persistence, admitted-RPC, native and owner obligations.
