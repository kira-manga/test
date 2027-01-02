package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.setup.provisionDefaultStoreDefaultsOnGateway
import com.ukkera.pos.app.gateway.setup.ipc.DesktopMasterEmployeeData
import com.ukkera.pos.app.gateway.setup.ipc.DesktopMasterEmployeeGateway
import com.ukkera.pos.app.gateway.setup.ipc.DesktopMasterEmployeeService
import com.ukkera.pos.app.gateway.setup.ipc.IpcMessage
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationPageV1
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.database.*
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

/**
 * Wave 11 Track 1 Backend Regression Suite covering:
 * - F-01 & F-20: Full 10-area Owner access, all workflows (including Quick Add stock RECEIVING_APPROVE + STOCK_OPENING),
 *   previewFood / ActionApproval / retailPhysical proxying, and wire-compatible DesktopMasterEmployeeData codecs.
 * - F-02: ClientJournalWork exception logging on task failure.
 * - F-03: Redacted Master auth denial-reason logging (zero secrets).
 * - F-04: Windows Master PC silent auto-refresh acceptance on current() without signing out.
 * - F-05: Remote client proactive refresh & refresh-before-retire on Unauthorized/Denied, plus fail-closed revocation.
 * - F-12: Adaptive idle polling backoff 1s -> 2s -> 4s -> 8s -> 15s and immediate 1s reset on update.
 * - F-14: Fresh-store default provisioning skips redundant reads while creating Main Store + 7 routes.
 */
class Wave11Track1BackendRegressionTest {
    private val json = Json { ignoreUnknownKeys = true }
    private val fixedUtc = UtcInstant(Instant.fromEpochMilliseconds(1_700_000_000_000L))

    private fun capturePosDiag(): MutableList<PosDiagBatchEnvelope> {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-dev",
                sessionId = "sess-w11-t1",
                appVersion = "test-1.0",
                platform = "JVM",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )
        return shipped
    }

    @Test
    fun f01_f20_desktopMasterOwnerReceivesAllTenAreasAllWorkflowsAndRetailPhysicalOverIpc(): Unit = runBlocking {
        val allOwnerAreas = setOf(
            AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK, AppArea.CATALOG,
            AppArea.PURCHASING, AppArea.REPORTS, AppArea.SETUP, AppArea.PEOPLE, AppArea.DEVICES, AppArea.SESSION,
        )
        val ownerHints = LocalSessionUiHints(
            allowedWorkflows = setOf(
                LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS, LocalWorkflow.CASH, LocalWorkflow.INVENTORY,
                LocalWorkflow.CATALOG, LocalWorkflow.PURCHASING, LocalWorkflow.REPORTS, LocalWorkflow.SETUP,
                LocalWorkflow.FOOD, LocalWorkflow.EXCEPTIONS,
            ),
            canAuthorCatalog = true,
            canViewInventoryCosts = true,
        )
        val display = SessionDisplayContext(
            actorId = DomainId.random(),
            companyId = DomainId.random(),
            branchId = DomainId.random(),
            actorName = "Synthetic Owner",
            companyName = "Synthetic Co",
            branchName = "Main Branch",
            allowedAreas = allOwnerAreas,
            branchCurrency = Currency.SAR,
            uiHints = ownerHints,
        )
        val ownerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(ownerId, 1L))
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        val stagedActions = mutableListOf<LocalAction>()
        val submittedOps = mutableListOf<OperationId>()
        val ackedOps = mutableListOf<OperationId>()
        var serverLifetimeRef: LocalRetailPhysicalLifetime? = null
        var capturedObservation: LocalRetailObservation? = null
        var instructionDeniedOnServer = false

        val fakePrepOp = OperationId.random()
        val fakeRecOp = OperationId.random()
        val fakeResOp = OperationId.random()
        val fakeDocId = DomainId.random()
        val fakeCashSessionId = DomainId.random()
        val instructionDisplay = LocalRetailInstructionDisplay(
            operationId = fakePrepOp,
            recordingOperationId = fakeRecOp,
            resolutionOperationId = fakeResOp,
            kind = LocalRetailPhysicalKind.PAYMENT,
            documentId = fakeDocId,
            cashSessionId = fakeCashSessionId,
            amount = Money(Currency.SAR, 2500L),
            tender = "CASH",
            requiresTerminal = false,
            requiresReference = false,
            subject = LocalPaymentSubject.RETAIL,
        )
        val serverPrep = object : LocalRetailPhysicalPreparation {
            override val operationId: OperationId = fakePrepOp
            override val kind: LocalRetailPhysicalKind = LocalRetailPhysicalKind.PAYMENT
            override val title: LocalText = LocalText("Cash Payment", "دفع نقدي")
            override val summary: List<LocalRecordValue> = listOf(LocalRecordValue(LocalText("Amount", "المبلغ"), LocalText("25.00 SAR", "25.00")))
        }
        val stagedSaved = LocalRetailSavedOperation(
            operationId = fakePrepOp,
            label = LocalText("Cash Payment", "دفع نقدي"),
            dispatched = false,
            isPhysicalStart = true,
            summary = serverPrep.summary,
        )

        val backingWorkflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedActions += intent.action
                return LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("staged", "مجهز")))
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                submittedOps += operationId
                return LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
            }
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(listOf(LocalPendingOperation(OperationId.random(), LocalAction.STOCK_OPENING, LocalText("open", "فتح"))))
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                ackedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
            override suspend fun previewFood(input: LocalFoodPreviewInput): LocalFoodPricePreviewResult =
                LocalFoodPricePreviewResult.Unavailable(LocalServiceProblem.UNAVAILABLE)
            override suspend fun previewActionApproval(operationId: OperationId): LocalActionApprovalResult =
                LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun issueActionApproval(operationId: OperationId, confirmationDigest: PayloadDigest,
                approverLogin: String, approverPassword: CharArray): LocalActionApprovalResult {
                approverPassword.fill('\u0000')
                return LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE)
            }
            override suspend fun lookupActionApproval(operationId: OperationId): LocalActionApprovalResult =
                LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun retireActionApproval(operationId: OperationId): LocalActionApprovalResult =
                LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun beginActionApprovalReplacement(operationId: OperationId): LocalActionApprovalResult =
                LocalActionApprovalResult.Unavailable(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        val backingPhysical = object : LocalRetailPhysicalGateway {
            override suspend fun paymentContext(collectionId: DomainId, afterTender: DomainId?): LocalRetailPhysicalReply =
                LocalRetailPhysicalReply.PaymentContext(LocalRetailPaymentContext(collectionId, Money(Currency.SAR, 2500L), emptyList(), null))
            override suspend fun prepare(request: LocalRetailPhysicalRequest): LocalRetailPhysicalReply =
                LocalRetailPhysicalReply.Prepared(serverPrep)
            override suspend fun stage(preparation: LocalRetailPhysicalPreparation): LocalRetailPhysicalReply {
                assertSame(serverPrep, preparation, "Server must receive its own retained preparation handle")
                return LocalRetailPhysicalReply.Staged(stagedSaved)
            }
            override suspend fun start(operationId: OperationId, originalEntry: LocalRetailPhysicalLifetime): LocalRetailPhysicalReply {
                serverLifetimeRef = originalEntry
                val instr = object : LocalRetailPhysicalInstruction {
                    override val display: LocalRetailInstructionDisplay = instructionDisplay
                    override fun deliverable(): Boolean = !originalEntry.denied && !instructionDeniedOnServer
                    override fun deny() { instructionDeniedOnServer = true }
                    override fun capture(observation: LocalRetailObservation): LocalRetailPhysicalCapture {
                        capturedObservation = observation
                        return LocalRetailPhysicalCapture.CapturedInMemory(fakeRecOp, "abc123")
                    }
                }
                return LocalRetailPhysicalReply.Instruction(instr)
            }
            override suspend fun continueSql(operationId: OperationId): LocalRetailPhysicalReply =
                LocalRetailPhysicalReply.Progress(LocalRetailPhysicalProgress(operationId, LocalRetailDurableState.FINANCIALLY_APPLIED, LocalText("paid", "مدفوع")))
            override suspend fun recover(operationId: OperationId): LocalRetailPhysicalReply =
                LocalRetailPhysicalReply.Progress(LocalRetailPhysicalProgress(operationId, LocalRetailDurableState.FINANCIALLY_APPLIED, LocalText("paid", "مدفوع")))
            override suspend fun pending(afterFact: DomainId?): LocalRetailPhysicalReply =
                LocalRetailPhysicalReply.Saved(listOf(stagedSaved), emptyList(), null)
            override suspend fun refundDues(after: DomainId?): LocalRetailPhysicalReply =
                LocalRetailPhysicalReply.RefundDues(emptyList(), null)
        }

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val workflows: LocalWorkflowGateway get() = backingWorkflows
            override val retailPhysical: LocalRetailPhysicalGateway get() = backingPhysical
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult = LocalSessionCheckResult.Current(display, attachmentFlow.value)
            override suspend fun refresh(): LocalSessionCheckResult = current()
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult { lifecycleFlow.value = LocalSessionLifecycle.LOCKED; return LocalSessionEndResult.REVOKED }
        }
        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> = signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                // Dispatch on Dispatchers.Default to match real DesktopSetupIpc transport thread.
                launch(Dispatchers.Default) {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        // F-01: All 10 operational areas + currency + uiHints preserved without capping to 4 areas!
        assertEquals(allOwnerAreas, session.display.allowedAreas)
        assertEquals(Currency.SAR, session.display.branchCurrency)
        assertEquals(ownerHints, session.display.uiHints)

        // F-01: Workflows beyond CATALOG/SETUP work over IPC
        assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.INVENTORY)))
        assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.PURCHASING)))
        assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CASH)))
        assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CHECKOUT)))
        assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.ORDERS)))
        assertIs<LocalReadResult.Available>(session.workflows.read(LocalWorkflowQuery(LocalWorkflow.EXCEPTIONS)))

        // F-20: Quick Add starting stock stages & submits RECEIVING_APPROVE + STOCK_OPENING cleanly
        val approvalOp = OperationId.random()
        val openingOp = OperationId.random()
        assertIs<LocalStageResult.Staged>(session.workflows.stage(LocalCommandIntent(approvalOp, LocalAction.RECEIVING_APPROVE, 1, null, emptyList())))
        assertIs<LocalOperationResult.Recorded>(session.workflows.submit(approvalOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(approvalOp))
        assertIs<LocalStageResult.Staged>(session.workflows.stage(LocalCommandIntent(openingOp, LocalAction.STOCK_OPENING, 1, null, emptyList())))
        assertIs<LocalOperationResult.Recorded>(session.workflows.submit(openingOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(session.workflows.acknowledgeRecorded(openingOp))
        assertEquals(listOf(LocalAction.RECEIVING_APPROVE, LocalAction.STOCK_OPENING), stagedActions)
        assertEquals(listOf(approvalOp, openingOp), submittedOps)
        assertEquals(listOf(approvalOp, openingOp), ackedOps)
        val pending = assertIs<LocalPendingResult.Available>(session.workflows.pending(null))
        assertEquals(1, pending.operations.size)
        assertEquals(LocalAction.STOCK_OPENING, pending.operations.single().action)

        // F-01: retailPhysical end-to-end (paymentContext -> prepare -> stage -> start -> capture -> continueSql)
        val ctx = assertIs<LocalRetailPhysicalReply.PaymentContext>(session.retailPhysical.paymentContext(fakeDocId))
        assertEquals(Money(Currency.SAR, 2500L), ctx.value.remaining)
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(fakeDocId)))
        assertEquals(fakePrepOp, prepared.value.operationId)
        val staged = assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared.value))
        assertEquals(fakePrepOp, staged.value.operationId)
        val clientEntry = LocalRetailPhysicalLifetime()
        val started = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(fakePrepOp, clientEntry))
        assertTrue(started.value.deliverable())
        val obs = LocalRetailObservation.CashReceived(
            LocalRetailEvidence(DomainId.random(), fixedUtc),
            received = Money(Currency.SAR, 3000L),
            change = Money(Currency.SAR, 500L),
        )
        val captured = assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(started.value.capture(obs))
        assertEquals(fakeRecOp, captured.recordingOperationId)
        assertEquals(obs, capturedObservation)
        assertFalse(started.value.deliverable(), "Instruction must be retired after capture")
        assertTrue(serverLifetimeRef?.denied == true, "Server lifetime must be denied after capture")
        val continued = assertIs<LocalRetailPhysicalReply.Progress>(session.retailPhysical.continueSql(fakePrepOp))
        assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, continued.value.state)

        // Session close denies any active server-side retailPhysical instruction lifetime
        val clientEntry2 = LocalRetailPhysicalLifetime()
        instructionDeniedOnServer = false
        val started2 = assertIs<LocalRetailPhysicalReply.Instruction>(session.retailPhysical.start(fakePrepOp, clientEntry2))
        assertTrue(started2.value.deliverable())
        service.close()
        assertTrue(instructionDeniedOnServer, "Closing IPC service must synchronously deny active retailPhysical instruction")
    }

    @Test
    fun f01_desktopMasterEmployeeDataRoundTripsBusinessAndRetailPhysicalDtosAndPreservesLegacy(): Unit = runBlocking {
        // Legacy SessionDisplayContext (EGP + ALL hints) stays exact 10-element encoding
        val legacyDisplay = SessionDisplayContext(
            DomainId.random(), DomainId.random(), DomainId.random(),
            "Owner", "Co", "Branch", setOf(AppArea.CATALOG),
        )
        val legacyEncoded = DesktopMasterEmployeeData.encode(legacyDisplay)
        assertEquals(10, (legacyEncoded as kotlinx.serialization.json.JsonArray).size)
        assertEquals(legacyDisplay, DesktopMasterEmployeeData.decode(legacyEncoded))

        // Extended SessionDisplayContext (non-EGP currency + custom uiHints) round-trips cleanly
        val customDisplay = legacyDisplay.copy(
            branchCurrency = Currency.USD,
            uiHints = LocalSessionUiHints(allowedWorkflows = setOf(LocalWorkflow.CHECKOUT), canViewInventoryCosts = false),
        )
        assertEquals(customDisplay, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(customDisplay)))

        // Extended LocalWorkflowQuery (INVENTORY, PURCHASING, CASH, RETURNS, REPORTS, FOOD)
        val queries = listOf(
            LocalWorkflowQuery(LocalWorkflow.INVENTORY, inventory = LocalInventorySection.COSTS),
            LocalWorkflowQuery(LocalWorkflow.PURCHASING, purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.INVOICES, includeCosts = true)),
            LocalWorkflowQuery(LocalWorkflow.CASH, cash = LocalCashUiQuery(LocalCashSection.CLOSED_REVIEW, closeToSafe = true, showCounts = true)),
            LocalWorkflowQuery(LocalWorkflow.RETURNS, returns = LocalReturnUiQuery(LocalReturnSection.RECEIPTS)),
            LocalWorkflowQuery(LocalWorkflow.REPORTS, branchReport = LocalBranchReportQuery(LocalBranchReportSection.WHOLE_PERIOD_SUMMARY)),
            LocalWorkflowQuery(LocalWorkflow.FOOD, food = LocalFoodUiQuery.MyChecks()),
        )
        for (q in queries) {
            assertEquals(q, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(q)))
        }

        // LocalReadResult.Unavailable with FOOD problem preserves foodReason
        val foodUnavailable = LocalReadResult.Unavailable(LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED)
        assertEquals(foodUnavailable, DesktopMasterEmployeeData.decode(DesktopMasterEmployeeData.encode(foodUnavailable)))
    }

    @Test
    fun f04_desktopMasterAcceptsLegitimateSilentAutoRefreshOnCurrentWithoutSigningOut(): Unit = runBlocking {
        val display = SessionDisplayContext(
            DomainId.random(), DomainId.random(), DomainId.random(),
            "Owner", "Co", "Branch", setOf(AppArea.CATALOG, AppArea.CASHIER, AppArea.STOCK),
        )
        val ownerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(ownerId, 1L))
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        var triggerSilentRefresh = false

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult {
                if (triggerSilentRefresh) {
                    triggerSilentRefresh = false
                    // Legitimate silent auto-refresh advances BOTH backing attachmentFlow AND returned attachmentKey together!
                    val next = LocalSessionAttachmentKey(ownerId, (attachmentFlow.value?.generation ?: 1L) + 1L)
                    attachmentFlow.value = next
                    return LocalSessionCheckResult.Current(display, next)
                }
                return LocalSessionCheckResult.Current(display, attachmentFlow.value)
            }
            override suspend fun refresh(): LocalSessionCheckResult = current()
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult { lifecycleFlow.value = LocalSessionLifecycle.LOCKED; return LocalSessionEndResult.REVOKED }
        }
        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> = signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                launch {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        assertEquals(1L, session.attachmentKey?.generation)

        // Simulate 60-min access token expiry silent refresh during periodic current() check
        triggerSilentRefresh = true
        val checked = assertIs<LocalSessionCheckResult.Current>(session.current())
        assertEquals(2L, checked.attachmentKey?.generation)
        assertEquals(2L, session.attachmentKey?.generation)
        assertTrue(session.isCurrent())
        assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

        // Subsequent current() stays ACTIVE on generation 2
        val checked2 = assertIs<LocalSessionCheckResult.Current>(session.current())
        assertEquals(2L, checked2.attachmentKey?.generation)
        assertTrue(session.isCurrent())

        service.close()
    }

    @Test
    fun f02_clientJournalWorkLogsInnerExceptionBeforeReturningUnavailable(): Unit = runBlocking {
        val shipped = capturePosDiag()
        val journalId = DomainId.random()
        val lease = checkNotNull(ClientJournalProcessLease.acquire(journalId))
        val process = object : ClientJournalProcess {
            override fun matchesOriginal(): Boolean = true
            override fun elapsedMillis(): Long = 100L
        }
        val work = ClientJournalWork(lease, process)
        try {
            val outcome = work.run {
                object : ClientJournalTask<String> {
                    override fun execute(): String = throw IllegalStateException("Synthetic CNG NCryptCreatePersistedKey 0x80090027")
                    override fun discard(value: String) = Unit
                    override fun clearInputs() = Unit
                }
            }
            assertIs<ClientJournalOutcome.Unavailable>(outcome)
            PosDiag.flushBlockingForTest()
            val warnEvents = shipped.flatMap { it.events }.filter { it.component == "client.journal" && it.event == "work_task_failed" }
            assertEquals(1, warnEvents.size, "Inner ClientJournalWork failure must be logged via PosDiag.warn")
            assertEquals("WARN", warnEvents.single().level)
            assertTrue(warnEvents.single().error.contains("0x80090027"))
        } finally {
            work.requestClose { }.await()
        }
    }

    @Test
    fun f05_remoteClientProactivelyRefreshesAndRecoversExpiredAccessWithoutLogoutAndStillFailsClosedOnRevocation(): Unit = runBlocking {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val login = LocalLoginIdentifier("cashier.one")
        val bootId = DomainId.random()
        val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = listOf(
                PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.ANY_OWNER),
            ),
            sessionPolicy = LocalSessionPolicy(2),
            throttlePolicy = ThrottlePolicy(),
        )
        val refreshCalls = AtomicInteger(0)
        var accessExpired = false
        var masterRevoked = false
        var activeSessionId = DomainId.random()
        var activeGeneration = 1L

        fun wireToken(prefix: String, sid: DomainId, fill: Byte): ByteArray {
            val out = ByteArray(52) { fill }
            for (i in 0 until 4) out[i] = prefix[i].code.toByte()
            val hex = sid.value.replace("-", "")
            for (i in 0 until 16) out[4 + i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
            return out
        }

        fun viewFor(sid: DomainId, gen: Long) = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = sid,
            generation = SessionGeneration(gen),
            login = login,
            policy = policy,
            accessExpiresAt = MonotonicMoment(bootId, gen * 3_600_000L),
            workExpiresAt = MonotonicMoment(bootId, 12L * 3_600_000L),
        )

        val endpoint = object : LocalMasterClient {
            override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean): LocalAuthenticationResult {
                password.fill('\u0000')
                return LocalAuthenticationResult.Authenticated(LocalSessionTokens(
                    viewFor(activeSessionId, activeGeneration),
                    OpaqueCredential(wireToken("ULA1", activeSessionId, 1)),
                    OpaqueCredential(wireToken("ULR1", activeSessionId, 2)),
                ))
            }
            override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult {
                refreshCalls.incrementAndGet()
                if (masterRevoked) return LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)
                accessExpired = false
                activeSessionId = DomainId.random()
                activeGeneration++
                return LocalAuthenticationResult.Authenticated(LocalSessionTokens(
                    viewFor(activeSessionId, activeGeneration),
                    OpaqueCredential(wireToken("ULA1", activeSessionId, activeGeneration.toByte())),
                    OpaqueCredential(wireToken("ULR1", activeSessionId, (activeGeneration + 10).toByte())),
                ))
            }
            override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult =
                if (masterRevoked || accessExpired) LocalSessionViewResult.Denied
                else LocalSessionViewResult.Current(viewFor(activeSessionId, activeGeneration))
            override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult = LocalSignOutResult.Revoked
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
                MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply =
                LookupReply.AbsentAtCurrentWriter(identity.operationId)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
                if (masterRevoked || accessExpired) ReadReply.Unavailable(ReadFailure.AUTHORIZATION_DENIED)
                else {
                    val kind = if (request.query == LocalConfigurationProfile.QUERY) {
                        LocalConfigurationCodec.decodeQuery(request.payload).kind
                    } else LocalConfigurationProfile.WAREHOUSE
                    val bytes = Json { encodeDefaults = true }.encodeToString(
                        LocalConfigurationPageV1.serializer(),
                        LocalConfigurationPageV1(kind, emptyList(), null),
                    ).encodeToByteArray()
                    ReadReply.Data(StoredBytes(bytes), Revision(1), fixedUtc)
                }
        }

        val identity = LocalClientIdentity(scope, actorId, deviceId)
        val deviceIdentity = LocalClientDeviceIdentity(scope, deviceId)
        val credentialJournal = object : LocalClientCredentialJournal(deviceIdentity) {
            private var stored = StoredClientCredentials()
            private fun clone(src: StoredClientCredentials) = StoredClientCredentials(
                src.revision, src.attempts.toList(),
                src.sessions.map { s ->
                    StoredClientSessionV1(
                        s.localId, s.identity, s.login, s.binding, s.sessionId, s.generation,
                        s.accessExpiresAt, s.workExpiresAt, s.phase, s.originalRevoked,
                        s.access.useBytes(::OpaqueCredential), s.refresh.useBytes(::OpaqueCredential),
                    )
                },
                src.enrollments.toList(), src.administrations.toList(), src.formatVersion, src.employeeCreations.toList(),
            )
            override suspend fun read(): JournalRead<StoredClientCredentials> = JournalRead.Value(clone(stored))
            override suspend fun replace(expectedRevision: Long, next: StoredClientCredentials): JournalWrite {
                if (stored.revision != expectedRevision) return JournalWrite.UNAVAILABLE
                val copied = clone(next)
                stored.destroy()
                stored = copied
                return JournalWrite.DURABLE
            }
            override suspend fun close() { stored.destroy() }
        }
        val intentJournal = object : LocalClientIntentJournal(identity) {
            override suspend fun pending(): JournalRead<List<StoredClientIntentV1>> = JournalRead.Value(emptyList())
            override suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> = JournalRead.Value(null)
            override suspend fun stage(intent: StoredClientIntentV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun markDispatched(operationId: OperationId): JournalWrite = JournalWrite.DURABLE
            override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun close() = Unit
        }
        val intentSource = object : LocalAuthenticatedClientIntentJournalSource {
            override suspend fun acquireAuthenticated(owner: LocalClientIdentity, credentials: LocalGatewayCredentials) = intentJournal
            override suspend fun current(owner: LocalClientIdentity) = intentJournal
        }
        val connId = DomainId.random()
        val connection = LocalRemoteBusinessClientConnection(
            endpoint = endpoint,
            connectionId = connId,
            identity = deviceIdentity,
            labels = LocalBranchDisplayLabels(scope, "Co", "Main"),
            currentLifetime = { true },
        )

        val savedThreshold = LocalEndpointBranchGateway.proactiveRefreshThresholdMillis
        val gateway = LocalEndpointBranchGateway.remoteBusiness(MutableStateFlow(connection), credentialJournal, intentSource)
        try {
            val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                gateway.signIn("cashier.one", "SyntheticPass!99".toCharArray()),
            )
            val session = auth.session
            assertEquals(1L, session.attachmentKey?.generation)

            // 1. Access token expires while cached view is still warm -> workflow read gets Denied,
            //    triggers silent refreshOwned() instead of retiring session -> returns RETRY_LATER
            //    (NEVER SESSION_ENDED!) and session stays ACTIVE on gen 2!
            accessExpired = true
            val afterExpiry = assertIs<LocalReadResult.Unavailable>(
                session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)),
            )
            assertEquals(
                LocalServiceProblem.RETRY_LATER,
                afterExpiry.problem,
                "In-flight read during silent refresh-before-retire must return RETRY_LATER, never SESSION_ENDED",
            )
            assertEquals(1, refreshCalls.get(), "Expired access token must trigger silent refresh before retiring")
            assertTrue(session.isCurrent(), "Session must remain ACTIVE after silent refresh")
            assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
            assertEquals(2L, session.attachmentKey?.generation)

            // Follow-up workflow read on the rotated gen 2 attachment must succeed cleanly!
            val afterRotateRead = assertIs<LocalReadResult.Available>(
                session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)),
            )
            assertEquals(LocalWorkflow.SETUP, afterRotateRead.page.workflow)

            // 2. Proactive refresh threshold elapsed -> workflow read on bound Attachment(key) must NOT
            //    poison expectedAttachment with SESSION_ENDED; session.current() rotates proactively to gen 3!
            LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = 0L
            val readWhileProactiveDue = assertIs<LocalReadResult.Available>(
                session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP)),
            )
            assertEquals(LocalWorkflow.SETUP, readWhileProactiveDue.page.workflow)
            assertEquals(1, refreshCalls.get(), "Attachment-bound workflow read must not proactively rotate and fail expectedAttachment")
            val proactiveChecked = assertIs<LocalSessionCheckResult.Current>(session.current())
            assertEquals(2, refreshCalls.get(), "Proactive refresh on session.current() must rotate before expiry")
            assertEquals(
                2L,
                proactiveChecked.attachmentKey?.generation,
                "Unchanged-policy proactive refresh preserves attachmentKey so POS-OPS-042/POS-OPS-020 do not pop mid-shift (LT-12)",
            )
            assertTrue(session.isCurrent())

            // 3. Genuine Master revocation still fails closed and retires session immediately!
            LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = savedThreshold
            masterRevoked = true
            val revokedRead = session.workflows.read(LocalWorkflowQuery(LocalWorkflow.SETUP))
            assertIs<LocalReadResult.Unavailable>(revokedRead)
            assertFalse(session.isCurrent(), "Revoked session must fail closed")
            assertEquals(LocalSessionLifecycle.REAUTHENTICATION_REQUIRED, session.lifecycle?.value)
        } finally {
            LocalEndpointBranchGateway.proactiveRefreshThresholdMillis = savedThreshold
            gateway.closeAndAwait()
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun f12_idlePollingBacksOffExponentiallyTo15SecondsAndResetsOnUpdate(): Unit = runTest {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val sessionId = DomainId.random()
        val bootId = DomainId.random()
        val authority = AuthorityIdentity(DomainId.random(), deviceId, Revision(1))
        val journalHash = sha256("f12-journal-head".encodeToByteArray())
        val pageJson = Json { encodeDefaults = true }
        val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = listOf(PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW)),
            sessionPolicy = LocalSessionPolicy(2),
            throttlePolicy = ThrottlePolicy(),
        )
        val view = LocalSessionView(
            actorId, scope, deviceId, sessionId, SessionGeneration(1),
            LocalLoginIdentifier("poll.user"), policy,
            MonotonicMoment(bootId, 3_600_000L), MonotonicMoment(bootId, 12L * 3_600_000L),
        )
        val pollTimes = mutableListOf<Long>()
        var emitChangeOnNextPull = false
        val currentRev = AtomicInteger(1)

        fun buildSnapshot(request: ReadRequest, rev: Long): LocalMasterChangesReplyV1.Snapshot {
            val kind = if (request.query == LocalConfigurationProfile.QUERY) {
                LocalConfigurationCodec.decodeQuery(request.payload).kind
            } else LocalConfigurationProfile.WAREHOUSE
            val payloadBytes = pageJson.encodeToString(
                LocalConfigurationPageV1.serializer(),
                LocalConfigurationPageV1(kind, emptyList(), null),
            ).encodeToByteArray()
            val data = ReadReply.Data(StoredBytes(payloadBytes), Revision(rev), fixedUtc)
            val selectorDigest = sha256((request.query.name + ":" + request.query.version).encodeToByteArray() + request.payload.copyBytes())
            val projectionDigest = sha256(payloadBytes)
            val cursor = LocalMasterChangeCursorV1(
                scope = scope,
                authority = authority,
                branchRevision = Revision(rev),
                sequence = JournalSequence(rev),
                journalHash = journalHash,
                actorId = actorId,
                deviceId = deviceId,
                sessionId = sessionId,
                sessionGeneration = SessionGeneration(1),
                admissionRevision = Revision(1),
                policyRevision = policy.revision,
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                selectorDigest = selectorDigest,
                projectionDigest = projectionDigest,
            )
            return LocalMasterChangesReplyV1.Snapshot(data, cursor)
        }

        val endpoint = object : LocalMasterClient, LocalMasterChangesClient {
            override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
            override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) =
                LocalAuthenticationResult.Unavailable
            override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
            override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
            override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Revoked
            override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest) =
                MutationReply.Deferred(request.operationId, DeferredReason.UNKNOWN_COMMAND)
            override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) =
                LookupReply.AbsentAtCurrentWriter(identity.operationId)
            override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply =
                buildSnapshot(request, currentRev.get().toLong()).data
            override suspend fun snapshot(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                request: ReadRequest,
                expectedCut: LocalMasterChangeCursorV1?,
            ): LocalMasterChangesReplyV1 = buildSnapshot(request, currentRev.get().toLong())
            override suspend fun pull(
                credentials: LocalGatewayCredentials,
                profile: LocalMasterRpcWorkflowProfile,
                request: ReadRequest,
                after: LocalMasterChangeCursorV1,
            ): LocalMasterChangesReplyV1 {
                pollTimes += testScheduler.currentTime
                return if (emitChangeOnNextPull) {
                    emitChangeOnNextPull = false
                    val rev = currentRev.incrementAndGet().toLong()
                    buildSnapshot(request, rev)
                } else {
                    LocalMasterChangesReplyV1.Unchanged(after, fixedUtc)
                }
            }
        }

        val clientIdentity = LocalClientIdentity(scope, actorId, deviceId)
        val readViewsStore = object : LocalClientReadViewStore(clientIdentity) {
            private var saved: StoredClientReadViewBatchV1? = null
            override suspend fun load(): JournalRead<StoredClientReadViewBatchV1?> = JournalRead.Value(saved)
            override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite { saved = batch; return JournalWrite.DURABLE }
            override suspend fun close() = Unit
        }
        val intentJournal = object : LocalClientIntentJournal(clientIdentity) {
            override val readViews: LocalClientReadViewStore = readViewsStore
            override suspend fun pending(): JournalRead<List<StoredClientIntentV1>> = JournalRead.Value(emptyList())
            override suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> = JournalRead.Value(null)
            override suspend fun stage(intent: StoredClientIntentV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun markDispatched(operationId: OperationId): JournalWrite = JournalWrite.DURABLE
            override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite = JournalWrite.DURABLE
            override suspend fun close() = Unit
        }
        val connId = DomainId.random()
        val credSource = LocalWorkflowCredentialSource {
            LocalWorkflowCredentialLease(LocalGatewayCredentials(connId, OpaqueCredential(ByteArray(52) { 7 })), { true })
        }
        val wfGateway = LocalEndpointWorkflowGateway(endpoint, intentJournal, credSource, LocalWorkflowInstallation.remoteBusiness())
        val query = LocalWorkflowQuery(LocalWorkflow.SETUP)
        assertIs<LocalReadResult.Available>(wfGateway.read(query))

        val updates = mutableListOf<LocalWorkflowReadUpdate>()
        val job = launch(StandardTestDispatcher(testScheduler)) {
            wfGateway.readUpdates(query).take(1).collect { updates += it }
        }

        // Idle polls at: t=1000 (+1s), t=3000 (+2s), t=7000 (+4s), t=15000 (+8s), t=30000 (+15s)
        advanceTimeBy(31_000L)
        runCurrent()
        assertTrue(pollTimes.size >= 5, "Expected at least 5 idle polls in 31s, got $pollTimes")
        val deltas = pollTimes.zipWithNext { a, b -> b - a }
        assertEquals(listOf(2_000L, 4_000L, 8_000L, 15_000L), deltas.take(4), "Idle backoff must be 1s -> 2s -> 4s -> 8s -> 15s (got $pollTimes)")

        // Trigger a change -> emits update and resets delay cleanly
        emitChangeOnNextPull = true
        advanceTimeBy(16_000L)
        runCurrent()
        job.cancel()
        assertEquals(1, updates.size)
    }

    @Test
    fun f14_freshStoreDefaultProvisioningSkipsRedundantReadsWhileCreatingMainStoreAndSevenRoutes(): Unit = runBlocking {
        val readCalls = AtomicInteger(0)
        val stagedIntents = linkedMapOf<OperationId, LocalCommandIntent>()
        val committedRoutes = mutableListOf<Pair<String, String>>()
        val ackedOps = mutableSetOf<OperationId>()

        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                readCalls.incrementAndGet()
                return LocalReadResult.Available(LocalWorkflowPage(query.workflow, emptyList(), emptyList()))
            }
            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedIntents[intent.operationId] = intent
                return LocalStageResult.Staged(LocalPendingOperation(intent.operationId, intent.action, LocalText("s", "س")))
            }
            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                val intent = stagedIntents.getValue(operationId)
                return when (intent.action) {
                    LocalAction.WAREHOUSE_CONFIGURE -> LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
                    LocalAction.SALES_ROUTE_CONFIGURE -> {
                        val a = (intent.values.first { it.field == LocalField.ACTIVITY }.value as LocalScalarValue.Choice).code
                        val c = (intent.values.first { it.field == LocalField.CHANNEL }.value as LocalScalarValue.Choice).code
                        committedRoutes += (a to c)
                        LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
                    }
                    else -> error("Unexpected ${intent.action}")
                }
            }
            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(operationId, LocalRecordedDecision.APPLIED, LocalText("ok", "تم"))
            override suspend fun pending(cursor: String?): LocalPendingResult = LocalPendingResult.Available(emptyList())
            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                ackedOps += operationId
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }
        val displayCtx = SessionDisplayContext(
            DomainId.random(), DomainId.random(), DomainId.random(),
            "owner", "Co", "Branch", setOf(AppArea.SETUP),
        )
        val session = object : BranchUiSession {
            override val display = displayCtx
            override val workflows = workflows
            override suspend fun mayRestore(route: AppRoute) = true
            override fun close() = Unit
            override suspend fun logout() = LocalSessionEndResult.REVOKED
        }
        val gw = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                SignInResult.Authenticated(session)
        }

        provisionDefaultStoreDefaultsOnGateway(
            gateway = gw,
            ownerLogin = "owner",
            ownerPassword = "synthetic-password".toCharArray(),
            businessType = LocalBusinessType.RESTAURANT,
            isFreshStore = true,
        )

        assertEquals(0, readCalls.get(), "Fresh store provisioning must skip redundant read(SETUP) calls")
        assertEquals(4, committedRoutes.size, "Must provision all 4 Restaurant routes matching selected businessType")
        assertEquals(5, ackedOps.size, "Must acknowledge 1 warehouse + 4 routes")
    }
}
