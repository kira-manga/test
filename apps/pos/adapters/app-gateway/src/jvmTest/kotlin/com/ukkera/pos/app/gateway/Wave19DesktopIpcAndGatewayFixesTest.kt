package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.setup.ipc.DesktopRemoteSetupController
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcConnection
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcDocuments
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcEndpoint
import com.ukkera.pos.app.gateway.setup.ipc.DesktopSetupIpcServer
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.LocalSetupController
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.LocalMasterClient
import com.ukkera.pos.database.LocalMasterEndpointHealth
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadFailure
import com.ukkera.pos.database.ReadReply
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.store.LocalLotRecallRequest
import com.ukkera.pos.inventory.store.LocalStockCommands
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockStoreProfile
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.io.PipedInputStream
import java.io.PipedOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json

class Wave19DesktopIpcAndGatewayFixesTest {

    private class StubSetupController : LocalSetupController {
        override val compositionProfile: LocalCompositionSdkProfileV1 = LocalMasterSdkProfileV1
        override val state: StateFlow<LocalSetupView> =
            MutableStateFlow(LocalSetupView(phase = LocalSetupPhase.CHOOSE_ROUTE, locked = false))
        override fun chooseNewLocalCompany() = Unit
        override fun inspectOriginalCompany() = Unit
        override fun resumeOriginalCompany() = Unit
        override fun inspectOriginalInstallation() = Unit
        override fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) = Unit
        override fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) = Unit
        override fun prepareOriginalBranch(branchName: String) = Unit
        override fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) = Unit
        override fun prepareOriginalNativeTarget() = Unit
        override fun openOriginalFirstAccount() = Unit
        override fun prepareFirstAccount(input: LocalSetupFirstAccountInput) = Unit
        override fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) = Unit
        override fun resumeOriginalInstallationAcknowledgement() = Unit
        override fun refreshOriginalStatus() = Unit
        override fun lockPresentation() = Unit
        override fun resumePresentation() = Unit
    }

    private fun pipePair(): Pair<DesktopSetupIpcConnection, DesktopSetupIpcConnection> {
        val c2sIn = PipedInputStream(64 * 1024)
        val c2sOut = PipedOutputStream(c2sIn)
        val s2cIn = PipedInputStream(64 * 1024)
        val s2cOut = PipedOutputStream(s2cIn)
        val clientConn = object : DesktopSetupIpcConnection {
            override val input: InputStream = s2cIn
            override val output: OutputStream = c2sOut
            override fun close() {
                runCatching { c2sOut.close() }
                runCatching { s2cIn.close() }
            }
        }
        val serverConn = object : DesktopSetupIpcConnection {
            override val input: InputStream = c2sIn
            override val output: OutputStream = s2cOut
            override fun close() {
                runCatching { s2cOut.close() }
                runCatching { c2sIn.close() }
            }
        }
        return clientConn to serverConn
    }

    @Test
    fun desktopIpcLiveRefreshPushesBranchSequenceAndTriggersReadUpdatesAutomatically(): Unit = runBlocking {
        withTimeout(15_000L) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val display = SessionDisplayContext(
                actorId = DomainId.random(),
                companyId = DomainId.random(),
                branchId = DomainId.random(),
                actorName = "Synthetic Owner",
                companyName = "Synthetic Store",
                branchName = "Main Branch",
                allowedAreas = setOf(AppArea.SETUP, AppArea.CATALOG),
            )
            val ownerId = DomainId.random()
            val attachment = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(ownerId, 1L))
            val lifecycle = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
            val masterCommitSeq = MutableStateFlow(1L)
            val readCounter = AtomicInteger(0)

            val backingWorkflows = object : LocalWorkflowGateway {
                override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                    val count = readCounter.incrementAndGet()
                    val rec = LocalRecord(
                        reference = LocalRecordReference(LocalRecordKind.WAREHOUSE, DomainId.random(), Revision(count.toLong())),
                        title = LocalText("Read #$count", "قراءة #$count"),
                    )
                    return LocalReadResult.Available(LocalWorkflowPage(query.workflow, listOf(rec), emptyList()))
                }
                override suspend fun stage(intent: LocalCommandIntent): LocalStageResult =
                    LocalStageResult.NotStaged(LocalServiceProblem.NOT_IMPLEMENTED)
                override suspend fun submit(operationId: OperationId): LocalOperationResult =
                    LocalOperationResult.Unresolved(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
                override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                    LocalOperationResult.Unresolved(operationId, LocalServiceProblem.NOT_IMPLEMENTED)
                override suspend fun pending(cursor: String?): LocalPendingResult =
                    LocalPendingResult.Available(emptyList())
            }

            val backingSession = object : BranchUiSession {
                override val display: SessionDisplayContext = display
                override val lifecycle: StateFlow<LocalSessionLifecycle> = lifecycle
                override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> = attachment
                override val branchChangeSequence: StateFlow<Long> = masterCommitSeq
                override val workflows: LocalWorkflowGateway = backingWorkflows
                override fun isCurrent(): Boolean = lifecycle.value == LocalSessionLifecycle.ACTIVE
                override suspend fun current(): LocalSessionCheckResult =
                    LocalSessionCheckResult.Current(display, attachment.value)
                override suspend fun refresh(): LocalSessionCheckResult =
                    LocalSessionCheckResult.Current(display, attachment.value)
                override suspend fun mayRestore(route: AppRoute): Boolean = true
                override fun close() { lifecycle.value = LocalSessionLifecycle.LOCKED }
                override suspend fun logout(): LocalSessionEndResult {
                    lifecycle.value = LocalSessionLifecycle.LOCKED
                    return LocalSessionEndResult.REVOKED
                }
            }

            val backingGateway = object : BranchUiGateway {
                override val configured: Boolean = true
                override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                    signIn(account, secret, false)
                override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                    secret.fill('\u0000')
                    return SignInResult.Authenticated(backingSession)
                }
            }

            val (clientConn, serverConn) = pipePair()
            val accepted = AtomicBoolean(false)
            val closedLatch = CountDownLatch(1)
            val listener = object : DesktopSetupIpcEndpoint {
                override fun accept(): DesktopSetupIpcConnection {
                    if (accepted.compareAndSet(false, true)) return serverConn
                    closedLatch.await(10, TimeUnit.SECONDS)
                    throw IOException("Listener closed")
                }
                override fun close() {
                    closedLatch.countDown()
                    serverConn.close()
                }
            }

            val server = DesktopSetupIpcServer(
                controller = StubSetupController(),
                documents = DesktopSetupIpcDocuments(),
                scope = scope,
                employeeGateway = backingGateway,
            )
            server.serve(listener)
            val remote = DesktopRemoteSetupController.connect(clientConn, null, scope)
            try {
                val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    remote.employeeGateway.signIn("owner", "SyntheticPass!99".toCharArray()),
                )
                val session = auth.session
                val seqFlow = assertNotNull(
                    session.branchChangeSequence,
                    "DesktopMasterEmployeeGateway.Session must expose branchChangeSequence",
                )
                val liveViews = assertIs<LocalWorkflowLiveViews>(
                    session.workflows,
                    "DesktopMasterEmployeeGateway workflowsPort must implement LocalWorkflowLiveViews",
                )

                // Wait until the initial branch sequence (1L) arrives over IPC after signIn + observeEmployeeChangesV1.
                seqFlow.first { it >= 1L }

                // Start collecting readUpdates() on SETUP; then advance Master commit sequence.
                val firstUpdate = CompletableDeferred<LocalWorkflowReadUpdate>()
                val collector = launch {
                    val update = liveViews.readUpdates(LocalWorkflowQuery(LocalWorkflow.SETUP)) { true }.first()
                    firstUpdate.complete(update)
                }
                delay(50L)
                masterCommitSeq.value = 2L

                assertEquals(2L, seqFlow.first { it >= 2L }, "IPC must push incremented Master commit sequence")
                val emitted = firstUpdate.await()
                val available = assertIs<LocalWorkflowReadUpdate.Available>(emitted)
                assertEquals(1, available.page.records.size)
                assertTrue(readCounter.get() >= 1, "readUpdates must execute an authorized read after Master commit")
                collector.cancel()
            } finally {
                remote.close()
                server.closeAndJoin()
                scope.cancel()
            }
        }
    }

    @Test
    fun extractRecordedRejectionFieldsDecodesStockInvalidLotAndReplyCode() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val owner = LocalClientIdentity(scope, DomainId.random(), DomainId.random())
        val opId = OperationId.random()
        val skuId = DomainId.random()
        val lotId = DomainId.random()
        val intent = LocalCommandIntent(
            operationId = opId,
            action = LocalAction.STOCK_RECALL,
            formVersion = 1,
            reference = null,
            values = listOf(LocalScalarInput(LocalField.LOT_ID, LocalScalarValue.Identifier(lotId))),
        )
        val request = LocalStockCommands.recall(
            opId,
            LocalLotRecallRequest(skuId, lotId, Revision(1), "lot.recall"),
        )
        val entry = StoredClientIntentV1.staged(
            owner = owner,
            intent = intent,
            request = request,
            label = LocalText("Recall stock lot", "سحب تشغيلة مخزون"),
            summary = listOf(LocalRecordValue(LocalText("Lot", "التشغيلة"), LocalText(lotId.value, lotId.value))),
        )
        val wireJson = """{"kind":"REJECTED","documentId":"${lotId.value}","items":[],"failure":"INVALID_LOT"}"""
        val payload = StoredBytes(wireJson.encodeToByteArray())
        val reply = MutationReply.Recorded(
            operationId = opId,
            originalActorId = owner.actorId,
            committed = false,
            code = "stock.invalid_lot",
            authorityEpoch = Revision(1),
            sequence = JournalSequence(5),
            recordedAt = UtcInstant(Instant.fromEpochMilliseconds(1_798_891_200_000L)),
            result = payload,
            replayed = false,
        )

        val fields = extractRecordedRejectionFields(entry, reply)
        assertEquals(LocalAction.STOCK_RECALL.name, fields["action"])
        assertEquals(LocalStockStoreProfile.RECALL.name, fields["command"])
        assertEquals("stock.invalid_lot", fields["replyCode"])
        assertEquals(LocalStockFailure.INVALID_LOT.name, fields["stockFailure"])
    }

    @Test
    fun configurationWorkflowPopulatesTypedSkuMetadataAndLocalizedProductDetails(): Unit = runBlocking {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val bootId = DomainId.random()
        val skuId = DomainId.random()
        val productId = DomainId.random()
        val unitId = DomainId.random()
        val ruleId = DomainId.random()
        val categoryId = DomainId.random()
        val now = UtcInstant(Instant.fromEpochMilliseconds(1_798_891_200_000L))

        val skuDetail = LocalConfigurationDetailV1.Sku(
            skuId = skuId,
            productId = productId,
            skuRevision = Revision(2),
            publicationRevision = Revision(1),
            names = LocalNamesV1("Fresh Milk 1L", "حليب طازج ١ لتر"),
            code = "MILK-1L",
            barcodes = listOf("6221234567890"),
            baseUnitId = unitId,
            quantityScale = 2,
            tracking = LocalTrackingV1.LOT,
            fulfillment = LocalFulfillmentV1.RETAIL,
            active = true,
            canPurchase = false,
            canSell = true,
            requiresExpiry = true,
            conversions = emptyList(),
            prices = listOf(
                LocalPriceV1(
                    ruleId = ruleId,
                    revision = Revision(1),
                    channel = null,
                    priority = 1,
                    minimumQuantity = Quantity.parse(unitId, "1", 2),
                    effectiveFrom = now,
                    unitPrice = UnitPrice(Currency.EGP, ExactDecimal.parse("45.00")),
                    inclusion = TaxInclusion.INCLUSIVE,
                    tax = TaxSnapshot(
                        policyId = DomainId.random(),
                        revision = Revision(1),
                        categoryCode = "VAT",
                        rate = PercentageRate(ExactDecimal.parse("14")),
                    ),
                ),
            ),
            productDefinition = LocalPublishedProductV1(
                id = productId,
                revision = Revision(3),
                names = LocalNamesV1("Fresh Milk", "حليب طازج"),
                status = LocalProductStatusV1.ACTIVE,
                categoryIds = listOf(categoryId),
                variantAxes = emptyList(),
                attributes = listOf(
                    LocalProductAttributeV1(Code.exact("FAT"), LocalProductAttributeValueV1.Text(Code.exact("3.5%"))),
                    LocalProductAttributeV1(Code.exact("CHILLED"), LocalProductAttributeValueV1.Flag(true)),
                ),
            ),
            variantValues = emptyList(),
        )
        val listItem = LocalConfigurationListItemV1(
            id = skuId,
            revision = Revision(2),
            storageRevision = Revision(3),
            names = skuDetail.names,
            code = skuDetail.code,
            active = true,
            barcodes = skuDetail.barcodes,
        )
        val configPage = LocalConfigurationPageV1(
            kind = LocalConfigurationProfile.SKU,
            items = listOf(listItem),
            nextAfter = null,
            detail = skuDetail,
        )
        val wireJson = Json { encodeDefaults = true }
        val configPayload = StoredBytes(
            wireJson.encodeToString(LocalConfigurationPageV1.serializer(), configPage).encodeToByteArray(),
        )

        val endpoint = object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply = when (request.query) {
                LocalConfigurationProfile.QUERY -> ReadReply.Data(configPayload, Revision(10), now)
                else -> ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
            }
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
                error("unexpected execute")
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
                error("unexpected lookup")
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean): LocalAuthenticationResult =
                error("unexpected signIn")
            override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult =
                error("unexpected refresh")
            override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
                error("unexpected current")
            override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult =
                error("unexpected logout")
        }

        val sessionView = LocalSessionView(
            scope = scope,
            actorId = actorId,
            deviceId = deviceId,
            sessionId = DomainId.random(),
            generation = SessionGeneration(1),
            login = LocalLoginIdentifier("owner.test"),
            policy = ActivatedLocalPolicy(
                scope = scope,
                actorId = actorId,
                revision = Revision(1),
                grants = listOf(
                    PermissionGrant(
                        permission = Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                        scope = scope,
                        effect = GrantEffect.ALLOW,
                        limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000),
                        ownerAccess = OwnerAccess.ANY_OWNER,
                        namedSubjectId = actorId,
                    ),
                ),
                sessionPolicy = LocalSessionPolicy(1),
                throttlePolicy = ThrottlePolicy(),
                approvalPolicy = null,
            ),
            accessExpiresAt = MonotonicMoment(bootId, 1_800_000L),
            workExpiresAt = MonotonicMoment(bootId, 28_800_000L),
        )
        val installed = LocalWorkflowInstallation(
            commands = emptySet(),
            reads = setOf(LocalConfigurationProfile.QUERY, LocalPricingProfile.QUERY),
        )
        val lease = LocalWorkflowCredentialLease(
            LocalGatewayCredentials(DomainId.random(), OpaqueCredential(ByteArray(52) { 1 })),
            currentLifetime = { true },
        )
        val access = GatewayAccess(endpoint, lease, sessionView, installed)
        try {
            val page = configurationWorkflow(
                access,
                LocalWorkflowQuery(
                    workflow = LocalWorkflow.CATALOG,
                    reference = LocalRecordReference(LocalRecordKind.SKU, skuId, Revision(2)),
                ),
            )
            val controls = assertNotNull(page.priceControls)
            assertEquals(skuId, controls.skuId)
            assertEquals(unitId, controls.unitId)
            assertEquals(2, controls.quantityScale)
            assertEquals("LOT", controls.trackingCode)
            assertTrue(controls.requiresExpiry)
            assertFalse(controls.canPurchase)
            assertEquals(ruleId, controls.activePriceRuleId)

            val skuRecord = page.records.first { it.reference.kind == LocalRecordKind.SKU }
            val metaRow = skuRecord.values.first { it.label.english.startsWith("Product metadata") }
            assertFalse(metaRow.value.english.contains("الفئات"), "English product metadata must not mix Arabic text")
            assertTrue(metaRow.value.english.contains("TEXT / 3.5%"), "English product metadata must preserve canonical TEXT attribute format")
            assertTrue(metaRow.value.english.contains("FLAG / true"), "English product metadata must preserve canonical FLAG attribute format")
            assertFalse(metaRow.value.arabic.contains("Categories"), "Arabic product metadata must not mix English headings")
            assertTrue(metaRow.value.arabic.contains("الفئات"), "Arabic product metadata must contain localized Arabic headings")
            assertTrue(metaRow.value.arabic.contains("القيم المختارة"), "Arabic product metadata must localize section headings")
        } finally {
            lease.destroy()
        }
    }

    @Test
    fun cashCustodianAlreadyConfiguredRejectionMatchesStructuredCodeEvenWithLocalizedProse() {
        val localizedRejection = LocalOperationResult.Recorded(
            operationId = OperationId.random(),
            decision = LocalRecordedDecision.REJECTED,
            message = LocalText(
                english = "This employee is already registered as a cash custodian.",
                arabic = "هذا الموظف مسجل بالفعل كأمين صندوق.",
            ),
            rejectionCode = "DUPLICATE_SOURCE_ALLOCATION",
        )
        assertTrue(
            isAlreadyConfiguredRejection(localizedRejection),
            "Structured rejectionCode DUPLICATE_SOURCE_ALLOCATION must match even when English prose is localized",
        )

        val legacyProseRejection = LocalOperationResult.Recorded(
            operationId = OperationId.random(),
            decision = LocalRecordedDecision.REJECTED,
            message = LocalText(
                english = "Recorded rejection: DUPLICATE_SOURCE_ALLOCATION",
                arabic = "رفض مسجل: DUPLICATE_SOURCE_ALLOCATION",
            ),
            rejectionCode = null,
        )
        assertTrue(
            isAlreadyConfiguredRejection(legacyProseRejection),
            "Legacy English prose fallback must remain compatible",
        )

        val unrelatedRejection = LocalOperationResult.Recorded(
            operationId = OperationId.random(),
            decision = LocalRecordedDecision.REJECTED,
            message = LocalText("Cash session is closed", "الجلسة النقدية مغلقة"),
            rejectionCode = "SESSION_CLOSED",
        )
        assertFalse(isAlreadyConfiguredRejection(unrelatedRejection))
    }
}
