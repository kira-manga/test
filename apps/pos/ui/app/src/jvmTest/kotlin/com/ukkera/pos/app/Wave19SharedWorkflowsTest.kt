package com.ukkera.pos.app

import com.ukkera.pos.app.files.LocalDocumentPickerSlot
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.peripherals.LocalDecodedScanV1
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.app.peripherals.LocalScanInputCoordinatorV1
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.ReportPeriodPreset
import com.ukkera.pos.app.ui.buildReportPeriodPresetBounds
import com.ukkera.pos.app.ui.formatRecordValueDisplay
import com.ukkera.pos.app.ui.isTechnicalRecordValue
import com.ukkera.pos.app.ui.localWorkflows
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.splitSyncMetadataNotice
import com.ukkera.pos.catalog.ScaleProtocolV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.security.InteractiveSessionFence
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import java.util.concurrent.Callable
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class Wave19SharedWorkflowsTest {

    @Test
    fun globalPendingCoordinatorDoesNotAcknowledgeRejectedWorkflowOrUncommittedSetupAndChecksAckResult() = runTest {
        val rejectedWfOp = OperationId.random()
        val ackFailWfOp = OperationId.random()
        val rejectedSetupOp = OperationId.random()
        val appliedSetupOp = OperationId.random()

        val wfAckCalls = mutableListOf<OperationId>()
        val setupAckCalls = mutableListOf<OperationId>()
        var branchMutatedCount = 0

        val wfPending = mutableListOf(
            LocalPendingOperation(
                operationId = rejectedWfOp,
                action = LocalAction.STOCK_OPENING,
                label = LocalText("Opening stock", "مخزون افتتاحي"),
                submitAllowed = true,
                phase = LocalPendingPhase.STAGED,
            ),
            LocalPendingOperation(
                operationId = ackFailWfOp,
                action = LocalAction.WAREHOUSE_CONFIGURE,
                label = LocalText("Warehouse update", "تحديث المخزن"),
                submitAllowed = true,
                phase = LocalPendingPhase.STAGED,
            ),
            LocalPendingOperation(
                operationId = rejectedSetupOp,
                action = LocalAction.SETUP_CONFIGURATION_RECORD,
                label = LocalText("Setup config", "إعدادات التجهيز"),
                submitAllowed = true,
                phase = LocalPendingPhase.STAGED,
            ),
            LocalPendingOperation(
                operationId = appliedSetupOp,
                action = LocalAction.SETUP_BUSINESS_GO_LIVE,
                label = LocalText("Go live", "بدء التشغيل"),
                submitAllowed = true,
                phase = LocalPendingPhase.STAGED,
            ),
        )

        val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(wfPending.toList())

            override suspend fun submit(operationId: OperationId): LocalOperationResult = when (operationId) {
                rejectedWfOp -> LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.REJECTED,
                    message = LocalText("Insufficient stock for adjustment", "المخزون غير كافٍ للتسوية"),
                )
                ackFailWfOp -> LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Applied", "تم التطبيق"),
                )
                else -> LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                wfAckCalls += operationId
                return LocalAcknowledgementResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }
        }

        val setupClosure = object : LocalSetupClosureUiGateway by UnavailableLocalSetupClosure {
            override suspend fun resume(operationId: OperationId): LocalSetupMutationResult = when (operationId) {
                rejectedSetupOp -> LocalSetupMutationResult.Recorded(
                    operationId = operationId,
                    kind = LocalSetupOperationKind.CONFIGURATION,
                    committed = false,
                    code = "REJECTED_PRECONDITION",
                )
                appliedSetupOp -> LocalSetupMutationResult.Recorded(
                    operationId = operationId,
                    kind = LocalSetupOperationKind.GO_LIVE,
                    committed = true,
                    code = "COMMITTED",
                )
                else -> LocalSetupMutationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            }

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                setupAckCalls += operationId
                wfPending.removeAll { it.operationId == operationId }
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }

        val display = SessionDisplayContext(
            actorId = DomainId.random(),
            companyId = DomainId.random(),
            branchId = DomainId.random(),
            actorName = "Owner",
            companyName = "Test Co",
            branchName = "Main Branch",
            allowedAreas = setOf(AppArea.STOCK, AppArea.SETUP),
        )
        val session = object : BranchUiSession {
            override val display = display
            override val workflows = workflows
            override val setupClosure = setupClosure
            override fun isCurrent() = true
            override suspend fun mayRestore(route: AppRoute) = true
            override fun close() = Unit
        }

        val coordinator = GlobalPendingOperationsCoordinator(
            scope = backgroundScope,
            activeSession = { session },
            isOperationalSession = { true },
            onSessionMutated = {},
            onNavigateToOrigin = { _, _, _ -> },
            onBranchDataMutated = { branchMutatedCount++ },
        )

        coordinator.refreshAll()
        runCurrent()
        assertEquals(4, coordinator.state.value.totalCount)

        // 1. REJECTED workflow op must NOT be acknowledged; must surface rejection message with error = true
        coordinator.submitAndClearWorkflowOp(rejectedWfOp)
        runCurrent()
        assertFalse(rejectedWfOp in wfAckCalls, "REJECTED workflow op must never be auto-acknowledged")
        assertTrue(coordinator.state.value.feedbackError, "REJECTED workflow op must set feedbackError = true")
        assertEquals("Insufficient stock for adjustment", coordinator.state.value.feedback?.english)
        assertEquals("المخزون غير كافٍ للتسوية", coordinator.state.value.feedback?.arabic)
        assertEquals(0, branchMutatedCount)

        // 2. APPLIED workflow op whose acknowledgeRecorded returns Unresolved must NOT report success
        coordinator.submitAndClearWorkflowOp(ackFailWfOp)
        runCurrent()
        assertTrue(ackFailWfOp in wfAckCalls)
        assertTrue(coordinator.state.value.feedbackError, "Unresolved ACK must set feedbackError = true")
        assertEquals(1, branchMutatedCount)

        // 3. Uncommitted (rejected) setup closure op must NOT call setupClosure.acknowledgeRecorded
        coordinator.submitAndClearWorkflowOp(rejectedSetupOp)
        runCurrent()
        assertFalse(rejectedSetupOp in setupAckCalls, "Uncommitted setup closure op must never be auto-acknowledged")
        assertTrue(coordinator.state.value.feedbackError, "Uncommitted setup closure op must set feedbackError = true")
        assertEquals(1, branchMutatedCount)

        // 4. Committed setup closure op calls setupClosure.acknowledgeRecorded and clears cleanly
        coordinator.submitAndClearWorkflowOp(appliedSetupOp)
        runCurrent()
        assertTrue(appliedSetupOp in setupAckCalls, "Committed setup closure op should be acknowledged")
        assertFalse(coordinator.state.value.feedbackError)
        assertEquals(2, branchMutatedCount)
        assertEquals(3, coordinator.state.value.totalCount)
    }

    @Test
    fun globalPendingCoordinatorSingleFlightLockPreventsRapidDoubleTapCancellation() = runTest {
        val opId = OperationId.random()
        val submitCalls = AtomicInteger(0)
        val ackCalls = AtomicInteger(0)
        val submitGate = CompletableDeferred<Unit>()
        val pendingList = mutableListOf(
            LocalPendingOperation(
                operationId = opId,
                action = LocalAction.STOCK_OPENING,
                label = LocalText("Opening stock", "مخزون افتتاحي"),
                submitAllowed = true,
                phase = LocalPendingPhase.STAGED,
            ),
        )
        val workflows = object : LocalWorkflowGateway by UnavailableLocalWorkflows {
            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(pendingList.toList())

            override suspend fun submit(operationId: OperationId): LocalOperationResult {
                submitCalls.incrementAndGet()
                submitGate.await()
                return LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Applied", "تم"),
                )
            }

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult {
                ackCalls.incrementAndGet()
                pendingList.removeAll { it.operationId == operationId }
                return LocalAcknowledgementResult.Acknowledged(operationId)
            }
        }
        val session = object : BranchUiSession {
            override val display = SessionDisplayContext(
                actorId = DomainId.random(),
                companyId = DomainId.random(),
                branchId = DomainId.random(),
                actorName = "Owner",
                companyName = "Test Co",
                branchName = "Main Branch",
                allowedAreas = setOf(AppArea.STOCK),
            )
            override val workflows = workflows
            override fun isCurrent() = true
            override suspend fun mayRestore(route: AppRoute) = true
            override fun close() = Unit
        }
        val coordinator = GlobalPendingOperationsCoordinator(
            scope = backgroundScope,
            activeSession = { session },
            isOperationalSession = { true },
            onSessionMutated = {},
            onNavigateToOrigin = { _, _, _ -> },
        )

        coordinator.refreshAll()
        runCurrent()

        // Rapid double-tap BEFORE any coroutine starts running
        coordinator.submitAndClearWorkflowOp(opId)
        assertNotNull(coordinator.state.value.busyItemId, "busyItemId must be acquired synchronously before coroutine launch")
        coordinator.submitAndClearWorkflowOp(opId)
        runCurrent()

        assertEquals(1, submitCalls.get(), "Second tap must be ignored and never cancel or duplicate the first submit")
        assertNotNull(coordinator.state.value.busyItemId)

        // Third tap while in-flight must also be ignored
        coordinator.submitAndClearWorkflowOp(opId)
        runCurrent()
        assertEquals(1, submitCalls.get())

        submitGate.complete(Unit)
        runCurrent()

        assertEquals(1, submitCalls.get())
        assertEquals(1, ackCalls.get())
        assertNull(coordinator.state.value.busyItemId)
        assertEquals(0, coordinator.state.value.totalCount)
    }

    @Test
    fun workflowRecordComponentsAutoFormatsIsoTimestampsAndPreservesHumanUnits() {
        val instantEntry = LocalRecordValue(
            label = LocalText("Created", "تاريخ الإنشاء"),
            value = LocalText("2026-04-12T10:15:00Z", "2026-04-12T10:15:00Z"),
        )
        val enInstant = formatRecordValueDisplay(instantEntry, AppLanguage.ENGLISH)
        val arInstant = formatRecordValueDisplay(instantEntry, AppLanguage.ARABIC)
        assertEquals("12 Apr 2026, 10:15 AM", enInstant)
        assertFalse(enInstant.contains("2026-04-12"), "Raw ISO date leaked in EN: $enInstant")
        assertTrue(arInstant.contains("١٢ أبريل ٢٠٢٦"), "Expected localized Arabic date in AR: $arInstant")
        assertFalse(arInstant.contains("2026-04-12"), "Raw ISO date leaked in AR: $arInstant")
        assertFalse(arInstant.contains("T10:15"), "Raw ISO time leaked in AR: $arInstant")

        val dateOnlyEntry = LocalRecordValue(
            label = LocalText("Expiry", "الانتهاء"),
            value = LocalText("2026-04-12", "2026-04-12"),
        )
        assertEquals("12 Apr 2026", formatRecordValueDisplay(dateOnlyEntry, AppLanguage.ENGLISH))
        assertEquals("١٢ أبريل ٢٠٢٦", formatRecordValueDisplay(dateOnlyEntry, AppLanguage.ARABIC))

        val utcSpaceEntry = LocalRecordValue(
            label = LocalText("Updated", "التحديث"),
            value = LocalText("2026-04-12 05:30:00 UTC", "2026-04-12 05:30:00 UTC"),
        )
        val enUtcSpace = formatRecordValueDisplay(utcSpaceEntry, AppLanguage.ENGLISH)
        val arUtcSpace = formatRecordValueDisplay(utcSpaceEntry, AppLanguage.ARABIC)
        assertEquals("12 Apr 2026, 05:30 AM", enUtcSpace)
        assertFalse(arUtcSpace.contains("UTC"), "Raw UTC leaked in AR: $arUtcSpace")
        assertTrue(arUtcSpace.contains("١٢ أبريل ٢٠٢٦"))

        val embeddedEntry = LocalRecordValue(
            label = LocalText("Window", "الفترة"),
            value = LocalText("2026-04-12T10:15:00Z – 2026-05-01T14:00:00Z", "2026-04-12T10:15:00Z – 2026-05-01T14:00:00Z"),
        )
        val embeddedEn = formatRecordValueDisplay(embeddedEntry, AppLanguage.ENGLISH)
        assertTrue(embeddedEn.contains("12 Apr 2026") && embeddedEn.contains("1 May 2026"), "Unexpected embedded format: $embeddedEn")
        assertFalse(embeddedEn.contains("2026-04-12") || embeddedEn.contains("2026-05-01"))

        // Human business units stay visible; UUID units remain hidden as technical
        assertFalse(
            isTechnicalRecordValue(LocalRecordValue(LocalText("Unit", "الوحدة"), LocalText("kg", "كجم"))),
            "Human unit 'kg' must not be hidden as technical",
        )
        assertFalse(
            isTechnicalRecordValue(LocalRecordValue(LocalText("Base unit", "الوحدة الأساسية"), LocalText("piece", "قطعة"))),
            "Human base unit 'piece' must not be hidden as technical",
        )
        assertTrue(
            isTechnicalRecordValue(
                LocalRecordValue(
                    LocalText("Unit", "الوحدة"),
                    LocalText("550e8400-e29b-41d4-a716-446655440000", "550e8400-e29b-41d4-a716-446655440000"),
                ),
            ),
            "UUID-valued unit must remain hidden as technical",
        )
    }

    @Test
    fun syncMetadataNoticeLocalWorkflowsReportBoundsAndNullArgFormattingWork() {
        val syncEn = splitSyncMetadataNotice("Synced · rev 42 · 2026-04-12 05:30:00 UTC", AppLanguage.ENGLISH)
        assertNotNull(syncEn)
        assertEquals("12 Apr 2026, 05:30 AM", syncEn.formattedTimestamp)
        assertFalse(syncEn.formattedTimestamp.contains("UTC"))

        val syncAr = splitSyncMetadataNotice(
            "محدّث · المراجعة \u206642\u2069 · \u20662026-04-12 05:30:00 UTC\u2069",
            AppLanguage.ARABIC,
        )
        assertNotNull(syncAr)
        assertTrue(syncAr.formattedTimestamp.contains("١٢ أبريل ٢٠٢٦"))
        assertFalse(syncAr.formattedTimestamp.contains("UTC"))
        assertFalse(syncAr.formattedTimestamp.contains("2026-04-12"))

        // localWorkflows returns emptyList() when allowedWorkflows excludes all workflows for the area
        assertEquals(
            emptyList(),
            localWorkflows(
                area = AppArea.STOCK,
                workspaceMode = LocalSessionWorkspaceMode.POLICY_FILTERED,
                allowedWorkflows = setOf(LocalWorkflow.CHECKOUT),
            ),
        )

        // buildReportPeriodPresetBounds respects branch local UTC offset (Cairo +02:00)
        val lateUtc = UtcInstant.parseCanonical("2026-04-15T23:30:00Z") // 2026-04-16 01:30+02:00
        assertEquals(
            UtcInstant.parseCanonical("2026-04-15T22:00:00Z") to UtcInstant.parseCanonical("2026-04-16T22:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.TODAY_UTC, now = lateUtc, utcOffsetMinutes = 120),
        )

        // PosStrings.normalizeFormatArgs never emits literal "null"
        val formattedNull = posResolvedText(
            AppLanguage.ENGLISH,
            Res.string.pos_w19_shared_serial_predecessor_en,
            Res.string.pos_w19_shared_serial_predecessor_ar,
            null,
        )
        assertFalse(formattedNull.contains("null"), "Null format arg must not produce 'null': $formattedNull")
    }

    @Test
    fun localScanInputCoordinatorLocalizesValidationErrorsInEnglishAndArabic() {
        val scaleCoordinator = LocalScanInputCoordinatorV1(
            LocalPeripheralStationConfig(
                scannerEnabled = true,
                scannerProtocol = ScannerProtocolV1.HID_KEYBOARD_WEDGE,
                scannerTerminator = ScannerLineTerminatorV1.CR_OR_LF,
                scannerEnforceBurstTiming = true,
                scannerMaxInterKeystrokeMillis = 40L,
                scaleEnabled = true,
                scaleProtocol = ScaleProtocolV1.EAN13_EMBEDDED_WEIGHT_LABEL,
                scaleLabelPrefix = "20",
            ),
        )

        // 1. Empty input & invalid whitespace character
        val empty = assertIs<LocalDecodedScanV1.Rejected>(scaleCoordinator.decodeSubmittedInput("\r\n"))
        assertEquals("EMPTY_FRAME", empty.code)
        val emptyAr = empty.localizedMessage(AppLanguage.ARABIC)
        assertTrue(emptyAr.any { it in '\u0600'..'\u06FF' }, "Expected Arabic message: $emptyAr")
        assertFalse(emptyAr.contains("EMPTY_FRAME") || emptyAr.contains("Scan input"), "Leaked raw English/code in AR: $emptyAr")

        val invalidChar = assertIs<LocalDecodedScanV1.Rejected>(scaleCoordinator.decodeSubmittedInput("ABC\u0007\r\n"))
        assertEquals("INVALID_CHARACTER", invalidChar.code)
        val invalidCharAr = invalidChar.localizedMessage(AppLanguage.ARABIC)
        assertTrue(invalidCharAr.any { it in '\u0600'..'\u06FF' }, "Expected Arabic invalid-char message: $invalidCharAr")
        assertFalse(invalidCharAr.contains("INVALID_CHARACTER"), "Leaked raw code in AR: $invalidCharAr")

        // 2. Bad EAN-13 check digit
        val body12 = "200041201250"
        val badCheck = (LocalScanInputCoordinatorV1.computeEan13CheckDigit(body12) + 1) % 10
        val badEan = assertIs<LocalDecodedScanV1.Rejected>(scaleCoordinator.decodeSubmittedInput("$body12$badCheck"))
        assertEquals("INVALID_EAN13_CHECK_DIGIT", badEan.code)
        val badEanAr = badEan.localizedMessage(AppLanguage.ARABIC)
        assertTrue(badEanAr.any { it in '\u0600'..'\u06FF' }, "Expected Arabic check-digit error: $badEanAr")
        assertFalse(badEanAr.contains("Scale label") || badEanAr.contains("INVALID_EAN13"), "Leaked English/code in AR: $badEanAr")

        // 3. Zero scale payload
        val zero12 = "200041200000"
        val zeroEan = "$zero12${LocalScanInputCoordinatorV1.computeEan13CheckDigit(zero12)}"
        val zeroRejected = assertIs<LocalDecodedScanV1.Rejected>(scaleCoordinator.decodeSubmittedInput(zeroEan))
        assertEquals("ZERO_SCALE_PAYLOAD", zeroRejected.code)
        val zeroAr = zeroRejected.localizedMessage(AppLanguage.ARABIC)
        assertTrue(zeroAr.any { it in '\u0600'..'\u06FF' }, "Expected Arabic zero-payload error: $zeroAr")
        assertFalse(zeroAr.contains("ZERO_SCALE") || zeroAr.contains("Scale label"), "Leaked English/code in AR: $zeroAr")

        // 4. Slow burst timing via HID wedge
        assertNull(scaleCoordinator.onHidKeystroke('1', 100L))
        assertNull(scaleCoordinator.onHidKeystroke('2', 400L))
        val slowRejected = assertIs<LocalDecodedScanV1.Rejected>(scaleCoordinator.onHidKeystroke('\r', 410L))
        assertEquals("BURST_TIMING_TOO_SLOW", slowRejected.code)
        val slowAr = slowRejected.localizedMessage(AppLanguage.ARABIC)
        assertTrue(slowAr.any { it in '\u0600'..'\u06FF' }, "Expected Arabic burst-timing error: $slowAr")
        assertFalse(slowAr.contains("BURST_TIMING") || slowAr.contains("slowly"), "Leaked English/code in AR: $slowAr")
    }

    @Test
    fun scopedSessionMediaCacheAndDocumentPickerSlotAreThreadSafe() {
        val fence = InteractiveSessionFence()
        val cache = ScopedSessionMediaCache(fence = fence, maxEntries = 16, maxBytes = 4096, maxEntryBytes = 512)
        val scopeA = ScopedMediaScope(
            companyId = DomainId.random(),
            branchId = DomainId.random(),
            actorId = DomainId.random(),
        )
        val ticket = cache.bind(scopeA)

        val threadCount = 8
        val pool = Executors.newFixedThreadPool(threadCount)
        val gate = CountDownLatch(1)
        try {
            val futures = (0 until threadCount).map { worker ->
                pool.submit(
                    Callable {
                        assertTrue(gate.await(5, TimeUnit.SECONDS))
                        repeat(150) { i ->
                            val key = "media-${worker}-${i % 12}"
                            val payload = ByteArray(64) { ((worker + i) and 0xFF).toByte() }
                            cache.put(ticket, scopeA, key, "image/png", payload)
                            val fetched = cache.getAsset(ticket, scopeA, key)
                            if (fetched != null) {
                                assertEquals(64, fetched.bytes.size)
                            }
                            assertTrue(cache.entryCount <= cache.maxEntries)
                            assertTrue(cache.usedBytes <= cache.maxBytes)
                        }
                    },
                )
            }
            gate.countDown()
            futures.forEach { it.get(15, TimeUnit.SECONDS) }
            assertTrue(cache.entryCount <= cache.maxEntries)
            assertTrue(cache.usedBytes <= cache.maxBytes)
            cache.clearAndInvalidate()
            assertEquals(0, cache.entryCount)
            assertEquals(0, cache.usedBytes)

            // Concurrent LocalDocumentPickerSlot reserve contention: strictly one winner
            val slot = LocalDocumentPickerSlot<String>()
            val slotGate = CountDownLatch(1)
            val winners = AtomicInteger(0)
            val slotFutures = (0 until 16).map { idx ->
                pool.submit(
                    Callable {
                        assertTrue(slotGate.await(5, TimeUnit.SECONDS))
                        if (slot.tryReserve("req-$idx")) {
                            winners.incrementAndGet()
                        }
                    },
                )
            }
            slotGate.countDown()
            slotFutures.forEach { it.get(15, TimeUnit.SECONDS) }
            assertEquals(1, winners.get(), "Strictly one thread may reserve the picker slot")
            val currentWinner = assertNotNull(slot.current())
            assertTrue(slot.releaseCompleted(currentWinner))
            assertNull(slot.current())
        } finally {
            pool.shutdownNow()
        }
    }
}
