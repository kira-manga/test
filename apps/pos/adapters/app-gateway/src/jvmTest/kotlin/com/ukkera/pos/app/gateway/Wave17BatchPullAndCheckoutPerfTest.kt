package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCashSection
import com.ukkera.pos.app.LocalCashUiQuery
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalFormField
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalRecordedDecision
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.FileLocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.defaultActionsForRolePreset
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationDetailV1
import com.ukkera.pos.catalog.store.LocalConfigurationListItemV1
import com.ukkera.pos.catalog.store.LocalConfigurationPageV1
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalFulfillmentV1
import com.ukkera.pos.catalog.store.LocalNamesV1
import com.ukkera.pos.catalog.store.LocalTrackingV1
import com.ukkera.pos.database.DeferredReason
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.database.LocalMasterChangeCursorV1
import com.ukkera.pos.database.LocalMasterChangesBatchClient
import com.ukkera.pos.database.LocalMasterChangesBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesClient
import com.ukkera.pos.database.LocalMasterChangesPullBatchClient
import com.ukkera.pos.database.LocalMasterChangesPullBatchReplyV1
import com.ukkera.pos.database.LocalMasterChangesPullItemV1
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
import com.ukkera.pos.sales.store.LocalCashQueryV1
import com.ukkera.pos.sales.store.LocalCashReadCodec
import com.ukkera.pos.sales.store.LocalCashReadResultV1
import com.ukkera.pos.sales.store.LocalCashSessionViewV1
import com.ukkera.pos.sales.store.LocalOrderLineV1
import com.ukkera.pos.sales.store.LocalOrderPriceLineV1
import com.ukkera.pos.sales.store.LocalOrderReadCodecV2
import com.ukkera.pos.sales.store.LocalOrderReadResultV2
import com.ukkera.pos.sales.store.LocalOrderSelectionV1
import com.ukkera.pos.sales.store.LocalOrderStockProfileV2
import com.ukkera.pos.sales.store.LocalOrderViewV1
import com.ukkera.pos.sales.store.LocalProfiledOrderV2
import com.ukkera.pos.sales.store.LocalSafeChoiceV1
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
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
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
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
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicInteger
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Wave 17 Track W17-2 verification tests:
 * 1. `sales.cash.close.list.read` v1 RBAC, OPEN/CLOSING exclusion, non-self-review filter,
 *    and CLOSED_REVIEW selectable shift listing -> detail review.
 * 2. `pos.changes.pull-batch` v1 multi-selector batching (1 RPC instead of K sequential pulls).
 * 3. `LocalWorkflow.CASH` cold-open prefetch (`OwnCash` + `SafeChoices` in 1 `snapshot-batch`).
 * 4. Root `CHECKOUT` read surfacing non-selectable `CLOSING` cash session status.
 * 5. `SALE_FINALIZE` v3 staging reusing retained read-view `orderRead` (0 redundant `read` RPCs).
 */
class Wave17BatchPullAndCheckoutPerfTest {

    private val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))

    private open class FakePullBatchLanEndpoint(
        val cashStatus: String = "OPEN",
    ) : LocalMasterClient, LocalMasterChangesClient, LocalMasterChangesBatchClient {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val sessionId = DomainId.random()
        val bootId = DomainId.random()
        val authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1))
        val skuId = DomainId.random()
        val baseUnitId = DomainId.random()
        val orderId = DomainId.random()
        val drawerId = DomainId.random()
        val cashSessionId = DomainId.random()
        val safeId = DomainId.random()
        val fixedNow = UtcInstant(Instant.parse("2026-04-20T10:00:00Z"))
        private val wireJson = kotlinx.serialization.json.Json { encodeDefaults = true }

        val readCalls = AtomicInteger(0)
        val snapshotCalls = AtomicInteger(0)
        val snapshotBatchCalls = AtomicInteger(0)
        val pullCalls = AtomicInteger(0)
        val pullBatchCalls = AtomicInteger(0)
        val batchSelectorSizes = mutableListOf<Int>()
        val pullBatchSizes = mutableListOf<Int>()

        private val sequence = AtomicInteger(1)
        override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)

        fun sessionView(): LocalSessionView {
            val actions = listOf(
                SecurityAction.CATALOG_READ,
                SecurityAction.ORDER_CREATE,
                SecurityAction.ORDER_EDIT,
                SecurityAction.ORDER_READ,
                SecurityAction.COLLECTION_BEGIN,
                SecurityAction.COLLECTION_ATTEST,
                SecurityAction.COLLECTION_FINALIZE,
                SecurityAction.COLLECTION_FINALIZE_ZERO,
                SecurityAction.CASH_READ,
                SecurityAction.CASH_TRANSFER,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            )
            val grants = actions.map { action ->
                PermissionGrant(
                    permission = Permission(action, PermissionVerb.PERFORM),
                    scope = scope,
                    effect = GrantEffect.ALLOW,
                    ownerAccess = if (action.ownerPrivate) OwnerAccess.OWN_ONLY else OwnerAccess.ANY_OWNER,
                    limits = PermissionLimits(Money(Currency.EGP, 10_000_000L), 10_000),
                )
            }
            return LocalSessionView(
                actorId = actorId,
                scope = scope,
                deviceId = deviceId,
                sessionId = sessionId,
                generation = SessionGeneration(1),
                login = LocalLoginIdentifier("cashier.w17"),
                policy = ActivatedLocalPolicy(
                    scope = scope,
                    actorId = actorId,
                    revision = Revision(1),
                    grants = grants,
                    sessionPolicy = LocalSessionPolicy(1),
                    throttlePolicy = ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                accessExpiresAt = MonotonicMoment(bootId, 1_800_000L),
                workExpiresAt = MonotonicMoment(bootId, 28_800_000L),
            )
        }

        private fun encodeResponse(request: ReadRequest): StoredBytes = when (request.query) {
            LocalOrderReadCodecV2.QUERY -> {
                val lineId = DomainId.random()
                val portionId = DomainId.random()
                val qty = Quantity(baseUnitId, 1L, 0)
                val order = LocalOrderViewV1(
                    orderId = orderId,
                    ownerId = actorId,
                    revision = Revision(0),
                    quoteRevision = Revision(1),
                    selection = LocalOrderSelectionV1(
                        activity = LocalSalesActivity.SUPERMARKET,
                        channel = LocalSalesChannel.COUNTER,
                        currency = Currency.EGP,
                        expectedCatalogRevision = Revision(5),
                        lines = listOf(LocalOrderLineV1(lineId, portionId, skuId, qty)),
                    ),
                    beforeDiscount = Money(Currency.EGP, 2500L),
                    discount = Money(Currency.EGP, 0L),
                    payable = Money(Currency.EGP, 2500L),
                    lines = listOf(LocalOrderPriceLineV1(portionId, qty, Money(Currency.EGP, 2500L))),
                    components = emptyList(),
                    collectionId = null,
                    saleId = null,
                    handoffId = null,
                    handoffRecipientId = null,
                )
                val result = LocalOrderReadResultV2(listOf(LocalProfiledOrderV2(order, LocalOrderStockProfileV2.NORMALIZED)), null)
                StoredBytes(wireJson.encodeToString(LocalOrderReadResultV2.serializer(), result).encodeToByteArray())
            }
            com.ukkera.pos.catalog.store.LocalConfigurationProfile.QUERY -> {
                val q = LocalConfigurationCodec.decodeQuery(request.payload)
                val page = when (q.kind) {
                    LocalConfigurationProfile.SKU -> {
                        val item = LocalConfigurationListItemV1(
                            id = skuId,
                            revision = Revision(1),
                            storageRevision = Revision(1),
                            names = LocalNamesV1("Coffee", "قهوة"),
                            active = true,
                            code = "W17-SKU",
                            quantityScale = 0,
                            canSell = true,
                            fulfillment = LocalFulfillmentV1.RETAIL,
                            defaultSellingPrice = "25.00",
                        )
                        val detail = if (q.id == skuId) {
                            LocalConfigurationDetailV1.Sku(
                                skuId = skuId,
                                productId = DomainId.random(),
                                skuRevision = Revision(1),
                                publicationRevision = Revision(5),
                                names = LocalNamesV1("Coffee", "قهوة"),
                                code = "W17-SKU",
                                barcodes = emptyList(),
                                baseUnitId = baseUnitId,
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
                        kind = LocalConfigurationProfile.TENDER, items = emptyList(), nextAfter = null,
                    )
                    else -> LocalConfigurationPageV1(kind = q.kind, items = emptyList(), nextAfter = null)
                }
                StoredBytes(wireJson.encodeToString(LocalConfigurationPageV1.serializer(), page).encodeToByteArray())
            }
            LocalCashReadCodec.QUERY -> {
                val q = wireJson.decodeFromString(LocalCashQueryV1.serializer(), request.payload.copyBytes().decodeToString())
                val zero = Money(Currency.EGP, 0L)
                val result: LocalCashReadResultV1 = when (q) {
                    LocalCashQueryV1.OwnCash -> LocalCashReadResultV1.OwnCash(
                        custodianId = actorId,
                        assignmentRevision = Revision(1),
                        workRevision = Revision(0),
                        session = LocalCashSessionViewV1(
                            id = cashSessionId,
                            drawerId = drawerId,
                            custodianId = actorId,
                            businessDate = BusinessDate(kotlinx.datetime.LocalDate(2026, 4, 20)),
                            revision = Revision(1),
                            cashLedgerRevision = Revision(1),
                            status = cashStatus,
                            opening = Money(Currency.EGP, 10_000L),
                            expectedCash = Money(Currency.EGP, 10_000L),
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
                            closingExpected = if (cashStatus == "CLOSING") Money(Currency.EGP, 10_000L) else null,
                            counted = null,
                            variance = null,
                            retainedFloat = null,
                            actualSafeDelivery = null,
                            closingTransferId = null,
                        ),
                        unsettledOrderIds = emptyList(),
                        unresolvedReturnIds = emptyList(),
                    )
                    is LocalCashQueryV1.SafeChoices -> LocalCashReadResultV1.SafeChoices(
                        safes = listOf(LocalSafeChoiceV1(safeId, "Main Safe", Currency.EGP, Revision(0), isOwnSafe = false)),
                        nextAfter = null,
                    )
                    else -> LocalCashReadResultV1.NotAvailable
                }
                StoredBytes(wireJson.encodeToString(LocalCashReadResultV1.serializer(), result).encodeToByteArray())
            }
            com.ukkera.pos.sales.store.LocalSafeFloatCodec.QUERY -> {
                StoredBytes(
                    wireJson.encodeToString(
                        com.ukkera.pos.sales.store.LocalSafeFloatPageV1.serializer(),
                        com.ukkera.pos.sales.store.LocalSafeFloatPageV1.NotAvailable,
                    ).encodeToByteArray(),
                )
            }
            else -> error("Unexpected query: ${request.query}")
        }

        private fun cursorFor(request: ReadRequest, payload: StoredBytes): LocalMasterChangeCursorV1 =
            LocalMasterChangeCursorV1(
                scope = scope,
                authority = authority,
                branchRevision = Revision(sequence.get().toLong()),
                sequence = JournalSequence(sequence.get().toLong()),
                journalHash = sha256("journal:${sequence.get()}".encodeToByteArray()),
                actorId = actorId,
                deviceId = deviceId,
                sessionId = sessionId,
                sessionGeneration = SessionGeneration(1),
                admissionRevision = Revision(0),
                policyRevision = Revision(1),
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                selectorDigest = sha256("${request.query.name}:${request.query.version}".encodeToByteArray() + request.payload.copyBytes()),
                projectionDigest = sha256(payload.copyBytes()),
            )

        override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean): LocalAuthenticationResult =
            LocalAuthenticationResult.Unavailable
        override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult = LocalAuthenticationResult.Unavailable
        override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult = LocalSessionViewResult.Current(sessionView())
        override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = LocalSignOutResult.Revoked

        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply {
            readCalls.incrementAndGet()
            val payload = encodeResponse(request)
            return ReadReply.Data(payload, Revision(sequence.get().toLong()), fixedNow)
        }

        override suspend fun snapshot(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest,
            expectedCut: LocalMasterChangeCursorV1?,
        ): LocalMasterChangesReplyV1 {
            snapshotCalls.incrementAndGet()
            val payload = encodeResponse(selection)
            return LocalMasterChangesReplyV1.Snapshot(
                ReadReply.Data(payload, Revision(sequence.get().toLong()), fixedNow),
                cursorFor(selection, payload),
            )
        }

        override suspend fun pull(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest,
            cursor: LocalMasterChangeCursorV1,
        ): LocalMasterChangesReplyV1 {
            pullCalls.incrementAndGet()
            return LocalMasterChangesReplyV1.Unchanged(cursor, fixedNow)
        }

        override suspend fun snapshotBatch(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            selections: List<ReadRequest>,
        ): LocalMasterChangesBatchReplyV1 {
            snapshotBatchCalls.incrementAndGet()
            batchSelectorSizes += selections.size
            val snapshots = selections.map { sel ->
                val payload = encodeResponse(sel)
                LocalMasterChangesReplyV1.Snapshot(
                    ReadReply.Data(payload, Revision(sequence.get().toLong()), fixedNow),
                    cursorFor(sel, payload),
                )
            }
            return LocalMasterChangesBatchReplyV1.Snapshot(snapshots)
        }

        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
            MutationReply.Deferred(request.operationId, DeferredReason.STORAGE_UNCERTAIN)

        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
            LookupReply.AbsentAtCurrentWriter(identity.operationId)
    }

    private class FakePullBatchCapableEndpoint(cashStatus: String = "OPEN") :
        FakePullBatchLanEndpoint(cashStatus = cashStatus),
        LocalMasterChangesPullBatchClient {
        override suspend fun pullBatch(
            credentials: LocalGatewayCredentials,
            profile: LocalMasterRpcWorkflowProfile,
            items: List<LocalMasterChangesPullItemV1>,
        ): LocalMasterChangesPullBatchReplyV1 {
            pullBatchCalls.incrementAndGet()
            pullBatchSizes += items.size
            return LocalMasterChangesPullBatchReplyV1.Results(
                items.map { LocalMasterChangesReplyV1.Unchanged(it.cursor, fixedNow) },
            )
        }
    }

    private class InMemoryReadViewStore(owner: LocalClientIdentity) : LocalClientReadViewStore(owner) {
        private var current: StoredClientReadViewBatchV1? = null
        override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(current)
        override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
            current = batch
            return JournalWrite.DURABLE
        }
        override suspend fun close() = Unit
    }

    private class InMemoryIntentJournal(owner: LocalClientIdentity) : LocalClientIntentJournal(owner) {
        override val readViews: LocalClientReadViewStore = InMemoryReadViewStore(owner)
        val entries = LinkedHashMap<OperationId, StoredClientIntentV1>()

        override suspend fun stage(intent: StoredClientIntentV1): JournalWrite {
            entries[intent.operationId] = intent
            return JournalWrite.DURABLE
        }
        override suspend fun markDispatched(operationId: OperationId) = JournalWrite.DURABLE
        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1) = JournalWrite.DURABLE
        override suspend fun find(operationId: OperationId) = JournalRead.Value(entries[operationId])
        override suspend fun pending() = JournalRead.Value(entries.values.filter { !it.acknowledged })
        override suspend fun close() = Unit
    }

    private data class StoreStack(
        val base: Path,
        val coordinator: LocalSetupCoordinator,
        val services: DesktopMasterSetupNativeServices,
    )

    private fun openLiveMasterStack(prefix: String): StoreStack {
        val base = Files.createTempDirectory(Path.of(System.getProperty("user.home")), prefix, ownerOnly)
        val setupRoot = Files.createDirectory(base.resolve("setup-master"), ownerOnly)
        val os = LinuxTestOs(base, N.binding(N.macIdentity))
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        val storages = DesktopSetupStorages(setupRoot)
        val headCustody = FileLocalMasterHeadCustody(setupRoot.resolve("master-head-custody.dat").toFile())
        val services = DesktopMasterSetupNativeServices(
            DesktopMasterSetupPlatform(
                openProvisioner = { originalOnly ->
                    DesktopSelfOwnedEnrollmentSource.open(os, profile, existingOriginal = originalOnly)
                },
                openTarget = { preparation ->
                    if (preparation) DesktopSelfOwnedInstallationOwner.prepare(os, profile)
                    else DesktopSelfOwnedInstallationOwner.open(os, profile)
                },
                factory = factory,
                identityStore = { os.openSdkIdentityStore(profile) },
                clientJournals = {
                    DesktopClientJournalStorages.masterService(
                        DesktopMasterClientJournalCustody.of(os, profile),
                    )
                },
            ),
            trainingSlot = null,
            headCustody = headCustody,
        )
        val coordinator = LocalSetupCoordinator(
            services = services,
            employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
            launchRecord = LocalMasterLaunchRecord(storages.launch),
            execution = DesktopLocalSetupExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            deviceAdmissionIntents = LocalDeviceAdmissionIntents(storages.deviceAdmission),
            freshDevicePairingIntents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster),
            lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
            stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            lanLaunchRecord = LocalLanLaunchRecord(storages.lanLaunch),
            headCustody = headCustody,
        )
        return StoreStack(base, coordinator, services)
    }

    private suspend fun LocalSetupCoordinator.settle(expected: LocalSetupPhase, step: String): LocalSetupView {
        val settled = withTimeoutOrNull(180_000L) { state.first { it.work == null } }
            ?: fail("$step did not settle: phase=${state.value.phase} work=${state.value.work}")
        if (settled.phase != expected) {
            fail("$step: expected $expected, was ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}")
        }
        return settled
    }

    @Test
    fun batchPullUsesSingleRpcAndCashColdOpenPrefetchesInOneBatchAndSaleFinalizeReusesRetainedOrderRead(): Unit = runBlocking {
        withTimeout(30_000L) {
            val endpoint = FakePullBatchCapableEndpoint(cashStatus = "OPEN")
            val owner = LocalClientIdentity(endpoint.scope, endpoint.actorId, endpoint.deviceId)
            val journal = InMemoryIntentJournal(owner)
            val connId = DomainId.random()
            val gateway = LocalEndpointWorkflowGateway(
                endpoint = endpoint,
                journal = journal,
                credentials = LocalWorkflowCredentialSource {
                    LocalWorkflowCredentialLease(
                        LocalGatewayCredentials(connId, OpaqueCredential(ByteArray(32) { 0x17 })),
                        currentLifetime = { true },
                    )
                },
                installed = LocalWorkflowInstallation.remoteBusiness(),
            )

            // 1. CASH cold-open prefetches OwnCash + SafeChoices in 1 snapshot-batch (0 single snapshot calls!)
            val cashPage = assertIs<LocalReadResult.Available>(
                gateway.read(LocalWorkflowQuery(LocalWorkflow.CASH, cash = LocalCashUiQuery(LocalCashSection.MY_CASH))),
            ).page
            assertTrue(cashPage.records.any { it.reference.kind == LocalRecordKind.CASH_SESSION })
            assertEquals(1, endpoint.snapshotBatchCalls.get(), "CASH cold-open must execute 1 snapshot-batch (discovery coalescing skips redundant 2nd batch)")
            assertEquals(
                1,
                endpoint.snapshotCalls.get(),
                "CASH cold-open with OPEN shift only fetches session-dependent SafeFloat after OwnCash+SafeChoices prefetch (2 total RPCs instead of 4)",
            )

            // 2. Background poll on multi-selector CHECKOUT(orderId) view uses 1 pullBatch RPC (0 single pull RPCs!)
            val access = GatewayAccess(
                endpoint = endpoint,
                lease = LocalWorkflowCredentialLease(
                    LocalGatewayCredentials(connId, OpaqueCredential(ByteArray(32) { 0x17 })),
                    currentLifetime = { true },
                ),
                view = endpoint.sessionView(),
                installed = LocalWorkflowInstallation.remoteBusiness(),
            )
            val coordinator = LocalWorkflowReadViewCoordinator(
                client = endpoint,
                store = journal.readViews,
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
            )
            val orderQuery = LocalWorkflowQuery(
                workflow = LocalWorkflow.CHECKOUT,
                reference = LocalRecordReference(LocalRecordKind.ORDER, endpoint.orderId),
            )
            coordinator.read(access, orderQuery) { a, q -> readLocalWorkflow(a, q) }
            val pullsBefore = endpoint.pullCalls.get()
            val pullBatchesBefore = endpoint.pullBatchCalls.get()
            coordinator.poll(access, orderQuery, ::readLocalWorkflow) { true }
            assertEquals(pullsBefore, endpoint.pullCalls.get(), "Multi-selector poll must NOT call single pull() when pullBatch is supported")
            assertEquals(pullBatchesBefore + 1, endpoint.pullBatchCalls.get(), "Multi-selector poll must execute 1 pullBatch RPC")
            assertTrue(endpoint.pullBatchSizes.last() > 1)

            // 3. SALE_FINALIZE v3 staging right after CHECKOUT(orderId) read reuses retained read-view (0 extra read RPCs!)
            assertIs<LocalReadResult.Available>(gateway.read(orderQuery))
            val readsBeforeStage = endpoint.readCalls.get()
            val checkoutIntent = LocalCommandIntent(
                operationId = OperationId.random(),
                action = LocalAction.SALE_FINALIZE,
                formVersion = 3,
                reference = LocalRecordReference(LocalRecordKind.ORDER, endpoint.orderId, Revision(0)),
                values = listOf(
                    LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(endpoint.orderId)),
                    LocalScalarInput(LocalField.EXPECTED_ORDER_REVISION, LocalScalarValue.Integer(0L)),
                    LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("25.00")),
                    LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(endpoint.cashSessionId)),
                    LocalScalarInput(LocalField.EXPECTED_SESSION_REVISION, LocalScalarValue.Integer(1L)),
                    LocalScalarInput(LocalField.COLLECTION_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.RESERVATION_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.SALE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.STOCK_ISSUE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.PAYMENT_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.PAYMENT_METHOD, LocalScalarValue.Choice("CASH")),
                    LocalScalarInput(LocalField.TENDERED_AMOUNT, LocalScalarValue.Decimal("25.00")),
                    LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                    LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(endpoint.fixedNow.canonicalString())),
                ),
            )
            assertIs<LocalStageResult.Staged>(gateway.stage(checkoutIntent))
            assertEquals(
                readsBeforeStage,
                endpoint.readCalls.get(),
                "SALE_FINALIZE v3 staging must reuse retained read-view orderRead without an extra read RPC",
            )
        }
    }

    @Test
    fun rootCheckoutReadSurfacesClosingCashSessionStatusAndHidesWhenOpen(): Unit = runBlocking {
        withTimeout(30_000L) {
            // Case A: CLOSING session -> non-selectable CASH_SESSION record with status="CLOSING" appended
            val closingEndpoint = FakePullBatchCapableEndpoint(cashStatus = "CLOSING")
            val closingJournal = InMemoryIntentJournal(
                LocalClientIdentity(closingEndpoint.scope, closingEndpoint.actorId, closingEndpoint.deviceId),
            )
            val closingGateway = LocalEndpointWorkflowGateway(
                endpoint = closingEndpoint,
                journal = closingJournal,
                credentials = LocalWorkflowCredentialSource {
                    LocalWorkflowCredentialLease(
                        LocalGatewayCredentials(DomainId.random(), OpaqueCredential(ByteArray(32) { 0x27 })),
                        currentLifetime = { true },
                    )
                },
                installed = LocalWorkflowInstallation.remoteBusiness(),
            )
            val closingPage = assertIs<LocalReadResult.Available>(
                closingGateway.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
            ).page
            assertTrue(closingPage.records.any { it.reference.kind == LocalRecordKind.SKU }, "SKU grid records must stay intact")
            val closingBanner = closingPage.records.singleOrNull { it.reference.kind == LocalRecordKind.CASH_SESSION }
            assertNotNull(closingBanner, "Root CHECKOUT must include non-selectable CASH_SESSION record when OwnCash is CLOSING")
            assertEquals("CLOSING", closingBanner.status?.english)
            assertFalse(closingBanner.selectable, "CLOSING cash session indicator record must be non-selectable")
            assertEquals(1, closingEndpoint.snapshotBatchCalls.get(), "Root CHECKOUT cold-open must prefetch SKU + OwnCash in 1 snapshot-batch")

            // Case B: OPEN session -> no CASH_SESSION record appended to root CHECKOUT
            val openEndpoint = FakePullBatchCapableEndpoint(cashStatus = "OPEN")
            val openJournal = InMemoryIntentJournal(
                LocalClientIdentity(openEndpoint.scope, openEndpoint.actorId, openEndpoint.deviceId),
            )
            val openGateway = LocalEndpointWorkflowGateway(
                endpoint = openEndpoint,
                journal = openJournal,
                credentials = LocalWorkflowCredentialSource {
                    LocalWorkflowCredentialLease(
                        LocalGatewayCredentials(DomainId.random(), OpaqueCredential(ByteArray(32) { 0x37 })),
                        currentLifetime = { true },
                    )
                },
                installed = LocalWorkflowInstallation.remoteBusiness(),
            )
            val openPage = assertIs<LocalReadResult.Available>(
                openGateway.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
            ).page
            assertTrue(openPage.records.any { it.reference.kind == LocalRecordKind.SKU })
            assertTrue(openPage.records.none { it.reference.kind == LocalRecordKind.CASH_SESSION })
        }
    }

    @Test
    fun cashCloseListReadEnforcesRbacExcludesOpenClosingAndSelfReviewAndListsSubmittedClosedThenReviewed(): Unit = runBlocking {
        val stack = openLiveMasterStack(".wave17-cash-review-")
        try {
            val ownerPass = "W17Owner#2026!"
            val cashierPass = "W17Cashier#2026!"
            stack.coordinator.createStoreWithSingleOwner(
                LocalSetupQuickBranchInput(
                    branchName = "Wave17 Branch",
                    businessType = LocalBusinessType.SUPERMARKET,
                    currencyCode = "EGP",
                    taxRatePercent = "14",
                    ownerDisplayName = "Owner W17",
                    ownerLogin = "owner.w17",
                    protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                ),
                ownerPass.toCharArray(),
            )
            val ready = stack.coordinator.settle(LocalSetupPhase.INSTALLATION_RETAINED, "createStore")
            assertTrue(ready.localClientConnected)

            // Enroll Cashier (no CASH_REVIEW permission) via self-registration + Owner approval
            val cashierActions = defaultActionsForRolePreset(LocalEmployeeRolePreset.CASHIER)
            stack.coordinator.submitClientEmployeeRegistration(
                displayName = "Cashier W17",
                login = "cashier.w17",
                password = cashierPass.toCharArray(),
                requestedRole = LocalEmployeeRolePreset.CASHIER,
                requestedActions = cashierActions,
                sourceDeviceName = "Front Counter",
            )
            val pendingView = withTimeoutOrNull(30_000L) {
                stack.coordinator.state.first { v ->
                    v.pendingEmployeeRegistrations.any { it.login == "cashier.w17" && it.status == LocalSelfRegistrationStatus.PENDING }
                }
            } ?: fail("Pending registration did not appear")
            val reg = pendingView.pendingEmployeeRegistrations.first { it.login == "cashier.w17" }
            stack.coordinator.approvePendingEmployeeRegistration(reg.requestId, cashierActions)
            withTimeoutOrNull(60_000L) {
                stack.coordinator.state.first { v ->
                    v.work == null && v.pendingEmployeeRegistrations.any {
                        it.requestId == reg.requestId && it.status == LocalSelfRegistrationStatus.APPROVED
                    }
                }
            } ?: fail("Approval did not settle")

            val nowIso = UtcInstant(Clock.System.now()).canonicalString()
            val today = nowIso.substring(0, 10)

            // Owner signs in -> creates a 2nd drawer ("Side Counter") and opens an OPEN shift (must NEVER appear in close list)
            val ownerSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w17", ownerPass.toCharArray()),
            ).session
            val ownerOpenSessionId = DomainId.random()
            val sideDrawerId = DomainId.random()
            try {
                withTimeoutOrNull(15_000L) {
                    while (stack.coordinator.pendingCashCustodianActorIds().isNotEmpty()) delay(100L)
                    true
                }
                runCashCommand(
                    ownerSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.DRAWER_CONFIGURE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Identifier(sideDrawerId)),
                            LocalScalarInput(LocalField.LABEL, LocalScalarValue.Text("Side Counter")),
                        ),
                    ),
                )
                val ownerCashPage = assertIs<LocalReadResult.Available>(
                    ownerSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val openForm = ownerCashPage.forms.single { it.action == LocalAction.CASH_OPEN }
                val scalars = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
                val sideDrawerRef = scalars.single { it.field == LocalField.DRAWER_ID }
                    .references.single { it.reference.id == sideDrawerId }.reference
                val custRev = scalars.single { it.field == LocalField.EXPECTED_CUSTODIAN_REVISION }.initialValue!!
                runCashCommand(
                    ownerSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_OPEN,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(ownerOpenSessionId)),
                            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(sideDrawerRef)),
                            LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, custRev),
                            LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date(today)),
                            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal("0.00")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                        ),
                    ),
                )
            } finally {
                ownerSession.logout()
            }

            // Cashier opens shift on Main Counter -> begins closing (CLOSING) -> submits close (SUBMITTED_CLOSED)
            val cashierSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("cashier.w17", cashierPass.toCharArray()),
            ).session
            val cashierClosedSessionId = DomainId.random()
            try {
                // Cashier lacks CASH_REVIEW -> CLOSED_REVIEW returns empty lookup control (never leaks shifts)
                val cashierReviewPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(
                        LocalWorkflowQuery(LocalWorkflow.CASH, cash = LocalCashUiQuery(LocalCashSection.CLOSED_REVIEW)),
                    ),
                ).page
                assertTrue(cashierReviewPage.records.isEmpty(), "Cashier without CASH_REVIEW must not list closed shifts")

                val cashPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val openForm = cashPage.forms.single { it.action == LocalAction.CASH_OPEN }
                val scalars = openForm.fields.filterIsInstance<LocalFormField.Scalar>()
                val mainDrawerRef = scalars.single { it.field == LocalField.DRAWER_ID }
                    .references.single { it.label.english == "Main Counter" }.reference
                val custRev = scalars.single { it.field == LocalField.EXPECTED_CUSTODIAN_REVISION }.initialValue!!

                runCashCommand(
                    cashierSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_OPEN,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashierClosedSessionId)),
                            LocalScalarInput(LocalField.DRAWER_ID, LocalScalarValue.Reference(mainDrawerRef)),
                            LocalScalarInput(LocalField.EXPECTED_CUSTODIAN_REVISION, custRev),
                            LocalScalarInput(LocalField.BUSINESS_DATE, LocalScalarValue.Date(today)),
                            LocalScalarInput(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal("0.00")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                        ),
                    ),
                )

                // Begin closing -> status becomes CLOSING
                val openPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val beginCloseScalars = openPage.forms.single { it.action == LocalAction.CASH_BEGIN_CLOSE }
                    .fields.filterIsInstance<LocalFormField.Scalar>()
                runCashCommand(
                    cashierSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_BEGIN_CLOSE,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashierClosedSessionId)),
                            LocalScalarInput(
                                LocalField.EXPECTED_REVISION,
                                beginCloseScalars.single { it.field == LocalField.EXPECTED_REVISION }.initialValue!!,
                            ),
                            LocalScalarInput(
                                LocalField.EXPECTED_WORK_REVISION,
                                beginCloseScalars.single { it.field == LocalField.EXPECTED_WORK_REVISION }.initialValue!!,
                            ),
                        ),
                    ),
                )

                // While CLOSING: verify root CHECKOUT surfaces non-selectable CLOSING cash session record!
                val checkoutWhileClosing = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)),
                ).page
                val closingIndicator = checkoutWhileClosing.records.singleOrNull { it.reference.kind == LocalRecordKind.CASH_SESSION }
                assertNotNull(closingIndicator, "Root CHECKOUT must surface CLOSING cash shift on real Master store")
                assertEquals("CLOSING", closingIndicator.status?.english)
                assertFalse(closingIndicator.selectable)

                // Record count + submit counted close (0 counted, 0 retained -> SUBMITTED_CLOSED)
                val closingPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val countScalars = closingPage.forms.single { it.action == LocalAction.CASH_RECORD_COUNT }
                    .fields.filterIsInstance<LocalFormField.Scalar>()
                val countEvidenceId = DomainId.random()
                runCashCommand(
                    cashierSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_RECORD_COUNT,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashierClosedSessionId)),
                            LocalScalarInput(
                                LocalField.EXPECTED_REVISION,
                                countScalars.single { it.field == LocalField.EXPECTED_REVISION }.initialValue!!,
                            ),
                            LocalScalarInput(LocalField.COUNTED_CASH, LocalScalarValue.Decimal("0.00")),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(countEvidenceId)),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                        ),
                    ),
                )
                val afterCountPage = assertIs<LocalReadResult.Available>(
                    cashierSession.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)),
                ).page
                val submitScalars = afterCountPage.forms.single { it.action == LocalAction.CASH_SUBMIT_COUNTED }
                    .fields.filterIsInstance<LocalFormField.Scalar>()
                runCashCommand(
                    cashierSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_SUBMIT_COUNTED,
                        formVersion = 1,
                        reference = null,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashierClosedSessionId)),
                            LocalScalarInput(
                                LocalField.EXPECTED_REVISION,
                                submitScalars.single { it.field == LocalField.EXPECTED_REVISION }.initialValue!!,
                            ),
                            LocalScalarInput(LocalField.CASH_COUNT_ID, LocalScalarValue.Identifier(countEvidenceId)),
                            LocalScalarInput(LocalField.COUNTED_CASH, LocalScalarValue.Decimal("0.00")),
                            LocalScalarInput(LocalField.RETAINED_FLOAT, LocalScalarValue.Decimal("0.00")),
                        ),
                    ),
                )
            } finally {
                cashierSession.logout()
            }

            // Owner signs in -> CLOSED_REVIEW lists Cashier's SUBMITTED_CLOSED shift (with "Main Counter" label)
            // and NEVER lists Owner's own OPEN shift!
            val ownerReviewSession = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                stack.services.localClient.signIn("owner.w17", ownerPass.toCharArray()),
            ).session
            try {
                val reviewListPage = assertIs<LocalReadResult.Available>(
                    ownerReviewSession.workflows.read(
                        LocalWorkflowQuery(LocalWorkflow.CASH, cash = LocalCashUiQuery(LocalCashSection.CLOSED_REVIEW)),
                    ),
                ).page
                assertEquals(1, reviewListPage.records.size, "Only Cashier's SUBMITTED_CLOSED shift must appear")
                val item = reviewListPage.records.single()
                assertEquals(LocalRecordKind.CASH_SESSION, item.reference.kind)
                assertEquals(cashierClosedSessionId, item.reference.id)
                assertEquals("Main Counter", item.title.english)
                assertEquals("SUBMITTED_CLOSED", item.status?.english)
                assertTrue(item.selectable)
                assertTrue(reviewListPage.records.none { it.reference.id == ownerOpenSessionId }, "OPEN shift must NEVER appear")

                // Selecting the item opens cashClosedWorkflow(review = true) with CASH_REVIEW_CLOSE form!
                val detailPage = assertIs<LocalReadResult.Available>(
                    ownerReviewSession.workflows.read(
                        LocalWorkflowQuery(
                            workflow = LocalWorkflow.CASH,
                            reference = item.reference,
                            cash = LocalCashUiQuery(LocalCashSection.CLOSED_REVIEW),
                        ),
                    ),
                ).page
                val reviewForm = detailPage.forms.singleOrNull { it.action == LocalAction.CASH_REVIEW_CLOSE }
                assertNotNull(reviewForm, "Selecting closed shift must open review form")
                val reviewScalars = reviewForm.fields.filterIsInstance<LocalFormField.Scalar>()
                runCashCommand(
                    ownerReviewSession,
                    LocalCommandIntent(
                        operationId = OperationId.random(),
                        action = LocalAction.CASH_REVIEW_CLOSE,
                        formVersion = 1,
                        reference = item.reference,
                        values = listOf(
                            LocalScalarInput(LocalField.SESSION_ID, LocalScalarValue.Identifier(cashierClosedSessionId)),
                            LocalScalarInput(
                                LocalField.EXPECTED_REVISION,
                                reviewScalars.single { it.field == LocalField.EXPECTED_REVISION }.initialValue!!,
                            ),
                            LocalScalarInput(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
                            LocalScalarInput(LocalField.OCCURRED_AT, LocalScalarValue.Text(nowIso)),
                            LocalScalarInput(LocalField.REASON, LocalScalarValue.Text("Verified zero-float shift")),
                        ),
                    ),
                )

                // Re-reading CLOSED_REVIEW now shows the shift with status REVIEWED
                val postReviewList = assertIs<LocalReadResult.Available>(
                    ownerReviewSession.workflows.read(
                        LocalWorkflowQuery(LocalWorkflow.CASH, cash = LocalCashUiQuery(LocalCashSection.CLOSED_REVIEW)),
                    ),
                ).page
                assertEquals(1, postReviewList.records.size)
                assertEquals("REVIEWED", postReviewList.records.single().status?.english)
            } finally {
                ownerReviewSession.logout()
            }
        } finally {
            withTimeoutOrNull(60_000L) { runCatching { stack.coordinator.requestRetirement().await() } }
            stack.base.toFile().deleteRecursively()
        }
    }

    private suspend fun runCashCommand(session: BranchUiSession, intent: LocalCommandIntent) {
        val staged = assertIs<LocalStageResult.Staged>(session.workflows.stage(intent))
        val submitted = assertIs<LocalOperationResult.Recorded>(session.workflows.submit(staged.operation.operationId))
        assertEquals(
            LocalRecordedDecision.APPLIED,
            submitted.decision,
            "Expected ${intent.action} to apply, got ${submitted.decision}: ${submitted.message.english}",
        )
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(submitted.operationId))
    }
}
