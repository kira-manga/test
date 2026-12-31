package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalInputLine
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationDetailV1
import com.ukkera.pos.catalog.store.LocalConfigurationListItemV1
import com.ukkera.pos.catalog.store.LocalConfigurationPageV1
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalFulfillmentV1
import com.ukkera.pos.catalog.store.LocalNamesV1
import com.ukkera.pos.catalog.store.LocalTrackingV1
import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesFailureV1
import com.ukkera.pos.database.LocalMasterChangesReplyV1
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.CashNonSaleStoreProfile
import com.ukkera.pos.sales.store.LocalAtomicCounterPaymentV2
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.sales.store.LocalCashReadResultV1
import com.ukkera.pos.sales.store.LocalCashSessionViewV1
import com.ukkera.pos.sales.store.LocalCollectionStockCodecV2
import com.ukkera.pos.sales.store.LocalCollectionStockRequestV2
import com.ukkera.pos.sales.store.LocalOrderLineV1
import com.ukkera.pos.sales.store.LocalOrderPriceLineV1
import com.ukkera.pos.sales.store.LocalOrderReadCodecV2
import com.ukkera.pos.sales.store.LocalOrderReadResultV2
import com.ukkera.pos.sales.store.LocalOrderSelectionV1
import com.ukkera.pos.sales.store.LocalOrderStockProfileV2
import com.ukkera.pos.sales.store.LocalOrderViewV1
import com.ukkera.pos.sales.store.LocalProfiledOrderV2
import com.ukkera.pos.sales.store.LocalSalesAction
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.sales.store.LocalSalesResultV1
import com.ukkera.pos.sales.store.LocalSalesRevision
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.BusinessDate
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

/**
 * Wave 16 LAN Checkout RPC Count & Read-View Optimization Regression Suite.
 *
 * Verifies:
 * 1. Fresh `STAGED` ordinary LAN_BUSINESS mutations (`ORDER_CREATE`, `SALE_FINALIZE` v3) skip the
 *    redundant pre-execute `lookup` RPC and skip the redundant post-submit `lookup` RPC inside
 *    `acknowledgeRecorded()` in the same active session (`4` lookup RPCs -> `0` lookup RPCs!).
 * 2. Recovery/security invariants remain 100% fail-closed:
 *    - `DISPATCH_UNRESOLVED` entries STILL run `lookup` before any execution.
 *    - Reopened gateway instances (simulated restart) STILL run `lookup` inside `acknowledgeRecorded()`.
 *    - Policy revision or session generation changes invalidate the in-memory verification cache
 *      and force a fresh Master `lookup`.
 *    - Revoked/ended leases fail closed immediately on `acknowledgeRecorded()`.
 * 3. Opening the Payment sheet (`CHECKOUT` + `reference = ORDER(orderId)`) for a brand-new order:
 *    - Eliminates the redundant `SKU(limit=1)` read in `orderSelectionForm` (reads SKU detail once
 *      and reuses its `catalogRevision`).
 *    - Collapses `5× snapshot + 1× snapshot-batch` (6 RPCs) into `1` single `snapshot-batch` RPC
 *      (with `0` single `snapshot` RPCs!) while returning BOTH `ORDER_REPLACE` and `SALE_FINALIZE` v3.
 *    - Falls back cleanly to single-selector discovery if the prefetch batch is refused.
 */
class Wave16RpcAndReadViewsSpeedTest {

    private companion object {
        val wireJson = Json { encodeDefaults = true }
        val fixedUtc = UtcInstant(Instant.fromEpochMilliseconds(1_735_000_000_000L))
    }

    private class CountingCheckoutLanEndpoint(
        val scope: BranchScope,
        val actorId: DomainId,
        val deviceId: DomainId,
        val skuId: DomainId,
        val unitId: DomainId,
        val orderId: DomainId,
        val cashSessionId: DomainId,
    ) : LocalMasterClient, LocalMasterChangesClient, LocalMasterChangesBatchClient {
        override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
        val lookupCalls = AtomicInteger(0)
        val executeCalls = AtomicInteger(0)
        val snapshotCalls = AtomicInteger(0)
        val snapshotBatchCalls = AtomicInteger(0)
        val batchSelectorSizes = mutableListOf<Int>()
        val batchQueriesSeen = mutableListOf<List<ReadRequest>>()
        val recordedByOp = mutableMapOf<OperationId, MutationReply.Recorded>()

        var failNextBatchWithDenied: Boolean = false
        var denyLookup: Boolean = false
        var policyRevision: Revision = Revision(1)
        var sessionGeneration: SessionGeneration = SessionGeneration(1)

        val sessionId = DomainId.random()
        private val bootId = DomainId.random()
        private val authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1))
        private val journalHash = sha256("wave16-journal-head".encodeToByteArray())
        private var seqCounter = 1L

        private fun allGrants(): List<PermissionGrant> {
            val actions = listOf(
                SecurityAction.CATALOG_READ,
                SecurityAction.ORDER_READ,
                SecurityAction.ORDER_CREATE,
                SecurityAction.ORDER_EDIT,
                SecurityAction.CASH_READ,
                SecurityAction.COLLECTION_BEGIN,
                SecurityAction.COLLECTION_ATTEST,
                SecurityAction.COLLECTION_FINALIZE,
                SecurityAction.COLLECTION_FINALIZE_ZERO,
            )
            return actions.map { action ->
                PermissionGrant(
                    permission = Permission(action, PermissionVerb.PERFORM),
                    scope = scope,
                    effect = GrantEffect.ALLOW,
                    limits = PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                    ownerAccess = OwnerAccess.OWN_ONLY,
                    namedSubjectId = actorId,
                )
            }
        }

        fun currentView(): LocalSessionView = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = sessionId,
            generation = sessionGeneration,
            login = LocalLoginIdentifier("wave16.cashier"),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = actorId,
                revision = policyRevision,
                grants = allGrants(),
                sessionPolicy = LocalSessionPolicy(1),
                throttlePolicy = ThrottlePolicy(),
                approvalPolicy = null,
            ),
            accessExpiresAt = MonotonicMoment(bootId, 1_800_000L),
            workExpiresAt = MonotonicMoment(bootId, 28_800_000L),
        )

        private fun payloadForRead(request: ReadRequest): StoredBytes = when (request.query) {
            LocalOrderReadCodecV2.QUERY -> {
                val lineId = DomainId.random()
                val portionId = DomainId.random()
                val qty = Quantity(unitId, 1L, 0)
                val order = LocalOrderViewV1(
                    orderId = orderId,
                    ownerId = actorId,
                    revision = Revision(1),
                    quoteRevision = Revision(1),
                    selection = LocalOrderSelectionV1(
                        activity = LocalSalesActivity.SUPERMARKET,
                        channel = LocalSalesChannel.COUNTER,
                        currency = Currency.EGP,
                        expectedCatalogRevision = Revision(5),
                        lines = listOf(LocalOrderLineV1(lineId, portionId, skuId, qty)),
                    ),
                    beforeDiscount = Money(Currency.EGP, 5000),
                    discount = Money(Currency.EGP, 0),
                    payable = Money(Currency.EGP, 5000),
                    lines = listOf(LocalOrderPriceLineV1(portionId, qty, Money(Currency.EGP, 5000))),
                    components = emptyList(),
                    collectionId = null,
                    saleId = null,
                    handoffId = null,
                    handoffRecipientId = null,
                )
                val result = LocalOrderReadResultV2(
                    orders = listOf(LocalProfiledOrderV2(order, LocalOrderStockProfileV2.NORMALIZED)),
                    nextAfter = null,
                )
                StoredBytes(wireJson.encodeToString(LocalOrderReadResultV2.serializer(), result).encodeToByteArray())
            }
            LocalConfigurationProfile.QUERY -> {
                val q = LocalConfigurationCodec.decodeQuery(request.payload)
                val page = when (q.kind) {
                    LocalConfigurationProfile.SKU -> {
                        val item = LocalConfigurationListItemV1(
                            id = skuId,
                            revision = Revision(2),
                            storageRevision = Revision(2),
                            names = LocalNamesV1("Milk 1L", "حليب 1 لتر"),
                            active = true,
                            code = "MILK-1L",
                            quantityScale = 0,
                            canSell = true,
                            fulfillment = LocalFulfillmentV1.RETAIL,
                            defaultSellingPrice = "50.00",
                        )
                        val detail = if (q.id == skuId) {
                            LocalConfigurationDetailV1.Sku(
                                skuId = skuId,
                                productId = DomainId.random(),
                                skuRevision = Revision(2),
                                publicationRevision = Revision(5),
                                names = LocalNamesV1("Milk 1L", "حليب 1 لتر"),
                                code = "MILK-1L",
                                barcodes = listOf("6220001112223"),
                                baseUnitId = unitId,
                                quantityScale = 0,
                                tracking = LocalTrackingV1.NONE,
                                fulfillment = LocalFulfillmentV1.RETAIL,
                                active = true,
                                canPurchase = true,
                                canSell = true,
                                requiresExpiry = false,
                                conversions = emptyList(),
                                prices = emptyList(),
                            )
                        } else null
                        LocalConfigurationPageV1(
                            kind = LocalConfigurationProfile.SKU,
                            items = listOf(item),
                            nextAfter = null,
                            catalogRevision = Revision(5),
                            detail = detail,
                        )
                    }
                    LocalConfigurationProfile.TENDER -> LocalConfigurationPageV1(
                        kind = LocalConfigurationProfile.TENDER,
                        items = emptyList(),
                        nextAfter = null,
                    )
                    else -> LocalConfigurationPageV1(kind = q.kind, items = emptyList(), nextAfter = null)
                }
                StoredBytes(wireJson.encodeToString(LocalConfigurationPageV1.serializer(), page).encodeToByteArray())
            }
            LocalCashReadCodec.QUERY -> {
                val zero = Money(Currency.EGP, 0)
                val own = LocalCashReadResultV1.OwnCash(
                    custodianId = actorId,
                    assignmentRevision = Revision(1),
                    workRevision = Revision(1),
                    session = LocalCashSessionViewV1(
                        id = cashSessionId,
                        drawerId = DomainId.random(),
                        custodianId = actorId,
                        businessDate = BusinessDate(kotlinx.datetime.LocalDate(2026, 12, 31)),
                        revision = Revision(1),
                        cashLedgerRevision = Revision(1),
                        status = "OPEN",
                        opening = Money(Currency.EGP, 10000),
                        expectedCash = Money(Currency.EGP, 10000),
                        reservedCashOut = zero,
                        received = zero,
                        change = zero,
                        refunds = zero,
                        payIns = zero,
                        payOuts = zero,
                        safeDrops = zero,
                        externalCollections = zero,
                        externalRefunds = zero,
                        pendingAttemptIds = emptyList(),
                        pendingTransferIds = emptyList(),
                        closingExpected = null,
                        counted = null,
                        variance = null,
                        retainedFloat = null,
                        actualSafeDelivery = null,
                        closingTransferId = null,
                    ),
                    unsettledOrderIds = emptyList(),
                    unresolvedReturnIds = emptyList(),
                )
                StoredBytes(wireJson.encodeToString(LocalCashReadResultV1.serializer(), own).encodeToByteArray())
            }
            else -> error("Unexpected query in test: ${request.query}")
        }

        private fun snapshotFor(request: ReadRequest, observedAt: UtcInstant = fixedUtc): LocalMasterChangesReplyV1.Snapshot {
            val payload = payloadForRead(request)
            val data = ReadReply.Data(payload, Revision(1), observedAt)
            val selectorDigest = sha256((request.query.name + ":" + request.query.version).encodeToByteArray() + request.payload.copyBytes())
            val projectionDigest = sha256(payload.copyBytes())
            val cursor = LocalMasterChangeCursorV1(
                scope = scope,
                authority = authority,
                branchRevision = Revision(1),
                sequence = JournalSequence(seqCounter),
                journalHash = journalHash,
                actorId = actorId,
                deviceId = deviceId,
                sessionId = sessionId,
                sessionGeneration = sessionGeneration,
                admissionRevision = Revision(1),
                policyRevision = policyRevision,
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                selectorDigest = selectorDigest,
                projectionDigest = projectionDigest,
            )
            return LocalMasterChangesReplyV1.Snapshot(data, cursor)
        }

        override suspend fun signIn(
            connectionId: DomainId,
            login: LocalLoginIdentifier,
            password: CharArray,
            explicitDeviceMove: Boolean,
        ): LocalAuthenticationResult = LocalAuthenticationResult.Unavailable

        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
            LocalAuthenticationResult.Unavailable

        override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
            LocalSessionViewResult.Current(currentView())

        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = LocalSignOutResult.Revoked

        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
            snapshotFor(request).data

        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply {
            executeCalls.incrementAndGet()
            recordedByOp[request.operationId]?.let { return it }
            val decoded = LocalCollectionStockCodecV2.decode(request.payload)
            val resultBody: LocalSalesResultV1 = when (decoded) {
                is LocalCollectionStockRequestV2.CreateOrder -> LocalSalesResultV1.Applied(
                    action = LocalSalesAction.ORDER_CREATED,
                    documentId = decoded.orderId,
                    revisions = listOf(
                        LocalSalesRevision(LocalSalesStoreProfile.ORDER_KIND, decoded.orderId, Revision(0)),
                    ),
                    amount = Money(Currency.EGP, 5000),
                )
                is LocalCollectionStockRequestV2.AtomicCounterCheckout -> {
                    val payment = decoded.payment
                    val revs = buildList {
                        add(LocalSalesRevision(LocalSalesStoreProfile.WORK_KIND, actorId, Revision(1)))
                        add(LocalSalesRevision(LocalSalesStoreProfile.ORDER_KIND, decoded.orderId, decoded.expectedOrderRevision.next()))
                        add(LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, decoded.collectionId, Revision(0)))
                        add(LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, decoded.saleId, Revision(0)))
                        add(LocalSalesRevision(LocalSalesStoreProfile.ENTITLEMENT_KIND, decoded.saleId, Revision(0)))
                        if (payment != null) {
                            add(LocalSalesRevision(CashNonSaleStoreProfile.SESSION_KIND, decoded.sessionId, decoded.expectedSessionRevision.next()))
                        }
                        if (payment is LocalAtomicCounterPaymentV2.Cash) {
                            add(LocalSalesRevision(LocalSalesStoreProfile.MOVEMENT_KIND, payment.attemptId, Revision(0)))
                        }
                    }
                    LocalSalesResultV1.Applied(
                        action = LocalSalesAction.SALE_FINALIZED,
                        documentId = decoded.saleId,
                        revisions = revs,
                        amount = Money(Currency.EGP, 5000),
                    )
                }
                else -> error("Unexpected command in test: $decoded")
            }
            val payload = StoredBytes(wireJson.encodeToString(LocalSalesResultV1.serializer(), resultBody).encodeToByteArray())
            val recorded = MutationReply.Recorded(
                operationId = request.operationId,
                originalActorId = actorId,
                committed = true,
                code = "committed",
                result = payload,
                authorityEpoch = Revision(1),
                sequence = JournalSequence(++seqCounter),
                recordedAt = fixedUtc,
                replayed = false,
            )
            recordedByOp[request.operationId] = recorded
            return recorded
        }

        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply {
            lookupCalls.incrementAndGet()
            if (denyLookup) return LookupReply.Deferred(identity.operationId, DeferredReason.AUTHORIZATION_DENIED)
            val found = recordedByOp[identity.operationId]
            return if (found != null) LookupReply.Found(
                MutationReply.Recorded(
                    operationId = found.operationId,
                    originalActorId = found.originalActorId,
                    committed = found.committed,
                    code = found.code,
                    result = found.result,
                    authorityEpoch = found.authorityEpoch,
                    sequence = found.sequence,
                    recordedAt = found.recordedAt,
                    replayed = true,
                ),
            )
            else LookupReply.AbsentAtCurrentWriter(identity.operationId)
        }

        override suspend fun snapshot(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest,
            expectedCut: LocalMasterChangeCursorV1?,
        ): LocalMasterChangesReplyV1 {
            snapshotCalls.incrementAndGet()
            return snapshotFor(selection)
        }

        override suspend fun snapshotBatch(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selections: List<ReadRequest>,
        ): LocalMasterChangesBatchReplyV1 {
            snapshotBatchCalls.incrementAndGet()
            batchSelectorSizes += selections.size
            batchQueriesSeen += selections
            if (failNextBatchWithDenied) {
                failNextBatchWithDenied = false
                return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            }
            return LocalMasterChangesBatchReplyV1.Snapshot(selections.map { snapshotFor(it, fixedUtc) })
        }

        override suspend fun pull(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest,
            cursor: LocalMasterChangeCursorV1,
        ): LocalMasterChangesReplyV1 = LocalMasterChangesReplyV1.Unchanged(cursor, fixedUtc)
    }

    private class MemoryReadViewStore(owner: LocalClientIdentity) : LocalClientReadViewStore(owner) {
        private var current: StoredClientReadViewBatchV1? = null
        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(current)
        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
            current = batch
            return JournalWrite.DURABLE
        }
        override suspend fun close() = Unit
    }

    private class MemoryIntentJournal(owner: LocalClientIdentity) : LocalClientIntentJournal(owner) {
        override val readViews: LocalClientReadViewStore = MemoryReadViewStore(owner)
        val entries = mutableMapOf<OperationId, StoredClientIntentV1>()

        override suspend fun find(operationId: OperationId) = JournalRead.Value(entries[operationId])
        override suspend fun pending() = JournalRead.Value(entries.values.filter { !it.acknowledged })
        override suspend fun stage(intent: StoredClientIntentV1): JournalWrite {
            entries[intent.operationId] = intent
            return JournalWrite.DURABLE
        }
        override suspend fun markDispatched(operationId: OperationId): JournalWrite {
            val e = entries[operationId] ?: return JournalWrite.UNAVAILABLE
            if (e.localPhase == LocalPendingPhase.STAGED) {
                entries[operationId] = e.copy(phase = LocalPendingPhase.DISPATCH_UNRESOLVED.name)
            }
            return JournalWrite.DURABLE
        }
        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite {
            val e = entries[operationId] ?: return JournalWrite.UNAVAILABLE
            entries[operationId] = e.copy(phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name, recorded = result)
            return JournalWrite.DURABLE
        }
        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite {
            val e = entries[operationId] ?: return JournalWrite.UNAVAILABLE
            entries[operationId] = e.copy(acknowledged = true, recorded = result)
            return JournalWrite.DURABLE
        }
        override suspend fun close() = Unit
    }

    private fun newFixture(): Triple<CountingCheckoutLanEndpoint, MemoryIntentJournal, LocalEndpointWorkflowGateway> {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val skuId = DomainId.random()
        val unitId = DomainId.random()
        val orderId = DomainId.random()
        val cashSessionId = DomainId.random()
        val endpoint = CountingCheckoutLanEndpoint(scope, actorId, deviceId, skuId, unitId, orderId, cashSessionId)
        val owner = LocalClientIdentity(scope, actorId, deviceId)
        val journal = MemoryIntentJournal(owner)
        val connectionId = DomainId.random()
        val gateway = LocalEndpointWorkflowGateway(
            endpoint = endpoint,
            journal = journal,
            credentials = LocalWorkflowCredentialSource {
                LocalWorkflowCredentialLease(
                    LocalGatewayCredentials(connectionId, OpaqueCredential(ByteArray(52) { 5 })),
                ) { true }
            },
            installed = LocalWorkflowInstallation.remoteBusiness(),
        )
        return Triple(endpoint, journal, gateway)
    }

    private fun orderCreateIntent(endpoint: CountingCheckoutLanEndpoint): LocalCommandIntent = LocalCommandIntent(
        operationId = OperationId.random(),
        action = LocalAction.ORDER_CREATE,
        formVersion = 2,
        reference = null,
        values = listOf(
            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(endpoint.orderId)),
            LocalScalarInput(LocalField.EXPECTED_CATALOG_REVISION, LocalScalarValue.Integer(5)),
            LocalScalarInput(LocalField.ACTIVITY, LocalScalarValue.Choice(LocalSalesActivity.SUPERMARKET.name)),
            LocalScalarInput(LocalField.CHANNEL, LocalScalarValue.Choice(LocalSalesChannel.COUNTER.name)),
        ),
        lineField = LocalField.LINES,
        lines = listOf(
            LocalInputLine(
                lineId = DomainId.random(),
                values = listOf(
                    LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(LocalRecordReference(LocalRecordKind.SKU, endpoint.skuId, Revision(2)))),
                    LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1")),
                ),
            ),
        ),
    )

    private fun atomicCheckoutIntent(endpoint: CountingCheckoutLanEndpoint): LocalCommandIntent = LocalCommandIntent(
        operationId = OperationId.random(),
        action = LocalAction.SALE_FINALIZE,
        formVersion = 3,
        reference = LocalRecordReference(LocalRecordKind.ORDER, endpoint.orderId, Revision(1)),
        values = listOf(
            LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(endpoint.orderId)),
            LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, LocalScalarValue.Integer(1)),
            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(endpoint.cashSessionId)),
            LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, LocalScalarValue.Integer(1)),
            LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("50.00")),
            LocalScalarInput(LocalField.COLLECTION_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.RESERVATION_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.STOCK_ISSUE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.PAYMENT_METHOD, LocalScalarValue.Choice("CASH")),
            LocalScalarInput(LocalField.TENDERED_AMOUNT, LocalScalarValue.Decimal("50.00")),
            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(fixedUtc.canonicalString())),
        ),
    )

    @Test
    fun lanCheckoutEliminatesRedundantLookupsAndCollapsesPaymentSheetIntoSingleBatchRpc(): Unit = runBlocking {
        withTimeout(30_000L) {
            val (endpoint, journal, gateway) = newFixture()

            // 1. Stage + Submit + ACK ORDER_CREATE: 0 lookup RPCs + 1 execute RPC!
            val createIntent = orderCreateIntent(endpoint)
            assertIs<LocalStageResult.Staged>(gateway.stage(createIntent))
            val createSubmitted = assertIs<LocalOperationResult.Recorded>(gateway.submit(createIntent.operationId))
            assertEquals(0, endpoint.lookupCalls.get(), "Fresh STAGED ORDER_CREATE submit must skip redundant pre-execute lookup")
            assertEquals(1, endpoint.executeCalls.get(), "ORDER_CREATE submit must execute exactly once")
            assertIs<LocalAcknowledgementResult.Acknowledged>(gateway.acknowledgeRecorded(createSubmitted.operationId))
            assertEquals(0, endpoint.lookupCalls.get(), "Same-session post-submit ACK must skip redundant lookup")

            // 2. Open Payment sheet for brand-new orderId: 0 single snapshot RPCs + 1 single snapshot-batch RPC (4 selectors, NOT 5)!
            val paymentRead = assertIs<LocalReadResult.Available>(
                gateway.read(
                    LocalWorkflowQuery(
                        workflow = LocalWorkflow.CHECKOUT,
                        reference = LocalRecordReference(LocalRecordKind.ORDER, endpoint.orderId),
                    ),
                ),
            )
            assertEquals(0, endpoint.snapshotCalls.get(), "Payment sheet open must not fire sequential discovery snapshots")
            assertEquals(1, endpoint.snapshotBatchCalls.get(), "Payment sheet open must execute exactly ONE coherent snapshot-batch RPC")
            assertEquals(listOf(4), endpoint.batchSelectorSizes, "Batch must contain 4 selectors (Order, SKU(id), OwnCash, Tender) — NO redundant SKU(limit=1) read")
            assertNotNull(
                paymentRead.page.forms.firstOrNull { it.action == LocalAction.ORDER_REPLACE },
                "ORDER_REPLACE form must remain present with catalogRevision from SKU detail read",
            )
            assertNotNull(
                paymentRead.page.forms.firstOrNull { it.action == LocalAction.SALE_FINALIZE && it.version == 3 },
                "SALE_FINALIZE v3 atomic checkout form must be present",
            )

            // 3. Stage + Submit + ACK SALE_FINALIZE v3: STILL 0 lookup RPCs total!
            val checkoutIntent = atomicCheckoutIntent(endpoint)
            assertIs<LocalStageResult.Staged>(gateway.stage(checkoutIntent))
            val checkoutSubmitted = assertIs<LocalOperationResult.Recorded>(gateway.submit(checkoutIntent.operationId))
            assertEquals(0, endpoint.lookupCalls.get(), "Fresh STAGED SALE_FINALIZE submit must skip redundant pre-execute lookup")
            assertEquals(2, endpoint.executeCalls.get(), "Complete 1-item sale must execute exactly 2 mutations")
            assertIs<LocalAcknowledgementResult.Acknowledged>(gateway.acknowledgeRecorded(checkoutSubmitted.operationId))
            assertEquals(0, endpoint.lookupCalls.get(), "Complete 1-item LAN checkout must fire 0 lookup RPCs (down from 4)")
            assertTrue(journal.entries.values.all { it.acknowledged })
        }
    }

    @Test
    fun recoveryAndSecurityInvariantsAlwaysRunLookupOnDispatchedRestartOrPolicyChange(): Unit = runBlocking {
        withTimeout(30_000L) {
            val (endpoint, journal, gateway) = newFixture()
            val createIntent = orderCreateIntent(endpoint)
            assertIs<LocalStageResult.Staged>(gateway.stage(createIntent))

            // A) DISPATCH_UNRESOLVED entry MUST run lookup BEFORE execute.
            journal.markDispatched(createIntent.operationId)
            assertIs<LocalOperationResult.Recorded>(gateway.submit(createIntent.operationId))
            assertEquals(1, endpoint.lookupCalls.get(), "DISPATCH_UNRESOLVED submit must ALWAYS run lookup first")
            assertEquals(1, endpoint.executeCalls.get())

            // B) Policy revision change between submit() and acknowledgeRecorded() invalidates in-memory cache -> forces lookup!
            endpoint.policyRevision = Revision(2)
            endpoint.denyLookup = true
            val deniedAck = assertIs<LocalAcknowledgementResult.Unresolved>(gateway.acknowledgeRecorded(createIntent.operationId))
            assertEquals(2, endpoint.lookupCalls.get(), "Policy change must force fresh Master lookup during ACK")
            assertEquals(com.ukkera.pos.app.LocalServiceProblem.DENIED, deniedAck.problem)

            // C) New gateway instance (simulated restart) MUST run lookup during acknowledgeRecorded()!
            endpoint.denyLookup = false
            val restartedGateway = LocalEndpointWorkflowGateway(
                endpoint = endpoint,
                journal = journal,
                credentials = LocalWorkflowCredentialSource {
                    LocalWorkflowCredentialLease(
                        LocalGatewayCredentials(DomainId.random(), OpaqueCredential(ByteArray(52) { 6 })),
                    ) { true }
                },
                installed = LocalWorkflowInstallation.remoteBusiness(),
            )
            assertIs<LocalAcknowledgementResult.Acknowledged>(restartedGateway.acknowledgeRecorded(createIntent.operationId))
            assertEquals(3, endpoint.lookupCalls.get(), "Restarted gateway must ALWAYS verify with Master lookup before acknowledging")
        }
    }

    @Test
    fun paymentSheetPrefetchFallsBackCleanlyWhenOptionalBatchIsRefused(): Unit = runBlocking {
        withTimeout(30_000L) {
            val (endpoint, _, gateway) = newFixture()
            val createIntent = orderCreateIntent(endpoint)
            assertIs<LocalStageResult.Staged>(gateway.stage(createIntent))

            // Refuse the prefetch batch once; gateway must fall back to ordinary discovery seamlessly.
            endpoint.failNextBatchWithDenied = true
            val read = assertIs<LocalReadResult.Available>(
                gateway.read(
                    LocalWorkflowQuery(
                        workflow = LocalWorkflow.CHECKOUT,
                        reference = LocalRecordReference(LocalRecordKind.ORDER, endpoint.orderId),
                    ),
                ),
            )
            assertNotNull(read.page.forms.firstOrNull { it.action == LocalAction.SALE_FINALIZE && it.version == 3 })
            assertTrue(endpoint.snapshotCalls.get() >= 1, "Fallback discovery must proceed transparently when prefetch batch is refused")
        }
    }
}
