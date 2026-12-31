package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalPendingPhase
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.gateway.peripherals.LocalPeripheralByteTransport
import com.ukkera.pos.app.gateway.peripherals.LocalPeripheralHardwareDriverBase
import com.ukkera.pos.app.gateway.peripherals.LocalSerialReadOutcome
import com.ukkera.pos.app.peripherals.LocalPeripheralActionResult
import com.ukkera.pos.app.peripherals.LocalPeripheralDriverCapabilities
import com.ukkera.pos.app.peripherals.LocalPeripheralStationConfig
import com.ukkera.pos.catalog.ScannerDecodeResultV1
import com.ukkera.pos.catalog.ScannerLineTerminatorV1
import com.ukkera.pos.catalog.ScannerProtocolV1
import com.ukkera.pos.catalog.store.LocalFoodMenuCodecV1
import com.ukkera.pos.catalog.store.LocalFoodMenuQueryV1
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.sales.store.LocalBranchReportAmountV1
import com.ukkera.pos.sales.store.LocalBranchReportMetricV1
import com.ukkera.pos.sales.store.LocalBranchReportRetailTenderPaymentV3
import com.ukkera.pos.sales.store.LocalBranchReportRowV1
import com.ukkera.pos.sales.store.LocalBranchReportSectionV1
import com.ukkera.pos.sales.store.LocalCollectionStockCodecV2
import com.ukkera.pos.sales.store.LocalCollectionStockRequestV2
import com.ukkera.pos.sales.store.LocalSalesAction
import com.ukkera.pos.sales.store.LocalSalesResultV1
import com.ukkera.pos.sales.store.LocalSalesRevision
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.sales.store.LocalTenderViewV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.types.Barcode
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class Wave13AppGatewayWorkflowHardeningTest {

    private val testScope = BranchScope(
        DomainId("11000000-0000-4000-8000-000000000001"),
        DomainId("11000000-0000-4000-8000-000000000002"),
        DomainId("11000000-0000-4000-8000-000000000003"),
    )
    private val testOwner = LocalClientIdentity(
        scope = testScope,
        actorId = DomainId("11000000-0000-4000-8000-000000000010"),
        deviceId = DomainId("11000000-0000-4000-8000-000000000020"),
    )
    private val recordedAt = UtcInstant.parseCanonical("2026-06-01T12:00:00Z")

    private fun encodeAppliedSalesResult(applied: LocalSalesResultV1.Applied): String =
        journalJson.encodeToString(LocalSalesResultV1.serializer(), applied).encodeToByteArray().useWiped(::encodeHex)

    private fun lanEntryWithRecorded(
        action: LocalAction,
        formVersion: Int,
        lanRequest: LocalCollectionStockRequestV2,
        applied: LocalSalesResultV1.Applied,
    ): StoredClientIntentV1 {
        val opId = OperationId.random()
        val request = MutationRequest(opId, LocalCollectionStockCodecV2.COMMAND, LocalCollectionStockCodecV2.encode(lanRequest))
        val intent = LocalCommandIntent(
            operationId = opId,
            action = action,
            formVersion = formVersion,
            reference = null,
            values = listOf(LocalScalarInput(LocalField.ORDER_ID, LocalScalarValue.Identifier(DomainId.random()))),
        )
        val staged = StoredClientIntentV1.staged(
            owner = testOwner,
            intent = intent,
            request = request,
            label = text("LAN collection", "تحصيل محلي"),
            summary = listOf(recordValue(text("Action", "الإجراء"), literal(action.name))),
        )
        return staged.copy(
            phase = LocalPendingPhase.RECORDED_UNACKNOWLEDGED.name,
            recorded = StoredKernelResultV1(
                operationId = opId,
                originalActorId = testOwner.actorId,
                committed = true,
                code = "committed",
                payloadHex = encodeAppliedSalesResult(applied),
                authorityEpoch = Revision(1),
                sequence = JournalSequence(1L),
                recordedAt = recordedAt,
            ),
        )
    }

    @Test
    fun lanCollectionWorkflowAcceptsNonEgpCurrenciesForBeginFinalizeAndAtomicCheckout() {
        val orderId = DomainId.random()
        val sessionId = DomainId.random()
        val collectionId = DomainId.random()
        val reservationId = DomainId.random()
        val saleId = DomainId.random()
        val issueId = DomainId.random()
        val workId = DomainId.random()

        for (currency in listOf(Currency.SAR, Currency.USD, Currency.KWD)) {
            val beginReq = LocalCollectionStockRequestV2.Begin(
                orderId = orderId,
                expectedOrderRevision = Revision(1),
                sessionId = sessionId,
                expectedSessionRevision = Revision(2),
                collectionId = collectionId,
                reservationId = reservationId,
            )
            val beginApplied = LocalSalesResultV1.Applied(
                action = LocalSalesAction.COLLECTION_LOCKED,
                documentId = collectionId,
                revisions = listOf(
                    LocalSalesRevision(LocalSalesStoreProfile.ORDER_KIND, orderId, Revision(2)),
                    LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, collectionId, Revision(0)),
                ),
                amount = Money(currency, 15_500L),
            )
            assertEquals(beginReq, savedLanCollectionRequest(lanEntryWithRecorded(LocalAction.COLLECTION_PREPARE, 2, beginReq, beginApplied)))

            val finalizeReq = LocalCollectionStockRequestV2.Finalize(
                orderId = orderId,
                expectedOrderRevision = Revision(2),
                collectionId = collectionId,
                expectedCollectionRevision = Revision(0),
                reservationRevision = Revision(1),
                saleId = saleId,
                issueId = issueId,
            )
            val finalizeApplied = LocalSalesResultV1.Applied(
                action = LocalSalesAction.SALE_FINALIZED,
                documentId = saleId,
                revisions = listOf(
                    LocalSalesRevision(LocalSalesStoreProfile.ORDER_KIND, orderId, Revision(3)),
                    LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, collectionId, Revision(1)),
                    LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, saleId, Revision(0)),
                    LocalSalesRevision(LocalSalesStoreProfile.ENTITLEMENT_KIND, saleId, Revision(0)),
                    LocalSalesRevision(LocalSalesStoreProfile.WORK_KIND, workId, Revision(1)),
                ),
                amount = Money(currency, 15_500L),
            )
            assertEquals(finalizeReq, savedLanCollectionRequest(lanEntryWithRecorded(LocalAction.SALE_FINALIZE, 2, finalizeReq, finalizeApplied)))

            val atomicReq = LocalCollectionStockRequestV2.AtomicCounterCheckout(
                orderId = orderId,
                expectedOrderRevision = Revision(1),
                sessionId = sessionId,
                expectedSessionRevision = Revision(2),
                collectionId = collectionId,
                reservationId = reservationId,
                saleId = saleId,
                issueId = issueId,
                payment = null,
            )
            val atomicApplied = LocalSalesResultV1.Applied(
                action = LocalSalesAction.SALE_FINALIZED,
                documentId = saleId,
                revisions = listOf(
                    LocalSalesRevision(LocalSalesStoreProfile.ORDER_KIND, orderId, Revision(2)),
                    LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, collectionId, Revision(0)),
                    LocalSalesRevision(LocalSalesStoreProfile.SALE_KIND, saleId, Revision(0)),
                    LocalSalesRevision(LocalSalesStoreProfile.ENTITLEMENT_KIND, saleId, Revision(0)),
                    LocalSalesRevision(LocalSalesStoreProfile.WORK_KIND, workId, Revision(1)),
                ),
                amount = Money(currency, 0L),
            )
            assertEquals(atomicReq, savedLanCollectionRequest(lanEntryWithRecorded(LocalAction.SALE_FINALIZE, 3, atomicReq, atomicApplied)))
        }

        // Sanity check: negative amount is still rejected with STORAGE_UNCERTAIN
        val negativeBeginReq = LocalCollectionStockRequestV2.Begin(
            orderId = orderId,
            expectedOrderRevision = Revision(1),
            sessionId = sessionId,
            expectedSessionRevision = Revision(2),
            collectionId = collectionId,
            reservationId = reservationId,
        )
        val negativeApplied = LocalSalesResultV1.Applied(
            action = LocalSalesAction.COLLECTION_LOCKED,
            documentId = collectionId,
            revisions = listOf(
                LocalSalesRevision(LocalSalesStoreProfile.ORDER_KIND, orderId, Revision(2)),
                LocalSalesRevision(LocalSalesStoreProfile.COLLECTION_KIND, collectionId, Revision(0)),
            ),
            amount = Money(Currency.USD, -1L),
        )
        val failure = assertFailsWith<GatewayFailure> {
            savedLanCollectionRequest(lanEntryWithRecorded(LocalAction.COLLECTION_PREPARE, 2, negativeBeginReq, negativeApplied))
        }
        assertEquals(LocalServiceProblem.STORAGE_UNCERTAIN, failure.problem)
    }

    @Test
    fun singleFlightOwnedWorkerHasZeroSequentialRaceAndRejectsConcurrentCalls() = runTest {
        val closed = MutableStateFlow(false)
        val workScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val worker = SingleFlightOwnedWorker(workScope, closed, "test.worker", maxConcurrent = 1)
            // 50 immediate back-to-back sequential calls must never spuriously fail with unavailable
            for (i in 1..50) {
                var finishedRan = false
                val result = worker.run(
                    unavailable = { -1 },
                    finished = { finishedRan = true },
                    block = { i },
                )
                assertEquals(i, result, "Sequential call #$i must not race with permit release")
                assertTrue(finishedRan, "finished() must complete before caller resumes on call #$i")
            }

            // Concurrent second call while single-flight slot is held returns unavailable immediately
            val entered = CompletableDeferred<Unit>()
            val release = CompletableDeferred<Unit>()
            val first = async {
                worker.run(unavailable = { "BUSY" }) {
                    entered.complete(Unit)
                    release.await()
                    "FIRST_DONE"
                }
            }
            entered.await()
            val second = worker.run(unavailable = { "BUSY" }) { "SECOND_DONE" }
            assertEquals("BUSY", second)
            release.complete(Unit)
            assertEquals("FIRST_DONE", first.await())

            // Closed worker rejects immediately
            closed.value = true
            assertEquals("CLOSED", worker.run(unavailable = { "CLOSED" }) { "SHOULD_NOT_RUN" })
        } finally {
            workScope.cancel()
        }
    }

    @Test
    fun requireSortedPageCoordinatesValidatesOrderingCursorExactIdAndFilteredNextAfter() {
        val id1 = DomainId("00000000-0000-4000-8000-000000000001")
        val id2 = DomainId("00000000-0000-4000-8000-000000000002")
        val id3 = DomainId("00000000-0000-4000-8000-000000000003")
        val id4 = DomainId("00000000-0000-4000-8000-000000000004")

        // Valid cases
        requireSortedPageCoordinates(listOf(id2, id3), after = id1, nextAfter = id3, limit = 2)
        requireSortedPageCoordinates(listOf(id2), after = null, nextAfter = null, limit = 1, exactId = id2)
        requireSortedPageCoordinates(emptyList(), after = id1, nextAfter = null, limit = 10)
        requireSortedPageCoordinates(listOf(id2), after = id1, nextAfter = id4, limit = 10, allowFilteredNextAfter = true)
        requireSortedPageCoordinates(emptyList(), after = id1, nextAfter = id4, limit = 10, allowFilteredNextAfter = true)

        // Invalid cases -> GatewayFailure(UNAVAILABLE)
        fun assertUnavailable(block: () -> Unit) {
            val ex = assertFailsWith<GatewayFailure>(block = block)
            assertEquals(LocalServiceProblem.UNAVAILABLE, ex.problem)
        }
        assertUnavailable { requireSortedPageCoordinates(listOf(id3, id2), after = null, nextAfter = null, limit = 10) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id2, id2), after = null, nextAfter = null, limit = 10) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id1, id2), after = id1, nextAfter = null, limit = 10) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id1, id2, id3), after = null, nextAfter = null, limit = 2) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id1, id2), after = null, nextAfter = id3, limit = 10) }
        assertUnavailable { requireSortedPageCoordinates(emptyList(), after = null, nextAfter = id2, limit = 10) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id1), after = null, nextAfter = id1, limit = 10, exactId = id1) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id2), after = null, nextAfter = null, limit = 10, exactId = id1) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id2), after = id1, nextAfter = id1, limit = 10, allowFilteredNextAfter = true) }
        assertUnavailable { requireSortedPageCoordinates(listOf(id3), after = id1, nextAfter = id2, limit = 10, allowFilteredNextAfter = true) }
    }

    @Test
    fun inputValuesQuantityParsesValidValuesAndMapsIllegalArgumentAndArithmeticErrorsToInvalidInput() {
        val unitId = DomainId.random()

        val positive = InputValues(listOf(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("2.50"))))
        assertEquals(Quantity(unitId, 250L, 2), positive.quantity(LocalField.QUANTITY, unitId, 2))
        positive.finish()

        val zeroAllowed = InputValues(listOf(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("0"))))
        assertEquals(Quantity(unitId, 0L, 2), zeroAllowed.quantity(LocalField.QUANTITY, unitId, 2, positiveOnly = false))
        zeroAllowed.finish()

        val zeroRejected = InputValues(listOf(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("0"))))
        val zeroFailure = assertFailsWith<GatewayFailure> {
            zeroRejected.quantity(LocalField.QUANTITY, unitId, 2, positiveOnly = true)
        }
        assertEquals(LocalServiceProblem.INVALID_INPUT, zeroFailure.problem)
        assertEquals(LocalField.QUANTITY, zeroFailure.field)

        val excessScale = InputValues(listOf(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("1.234"))))
        val scaleFailure = assertFailsWith<GatewayFailure> {
            excessScale.quantity(LocalField.QUANTITY, unitId, 2)
        }
        assertEquals(LocalServiceProblem.INVALID_INPUT, scaleFailure.problem)
        assertEquals(LocalField.QUANTITY, scaleFailure.field)

        val negative = InputValues(listOf(LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal("-1"))))
        val negFailure = assertFailsWith<GatewayFailure> {
            negative.quantity(LocalField.QUANTITY, unitId, 2, positiveOnly = false)
        }
        assertEquals(LocalServiceProblem.INVALID_INPUT, negFailure.problem)
        assertEquals(LocalField.QUANTITY, negFailure.field)
    }

    @Test
    fun decodeFlatReadSelectorAcceptsCanonicalFlatObjectAndRejectsNestedOrOversizedPayloads() {
        val query = LocalFoodMenuQueryV1(recipeId = null, after = DomainId.random(), limit = 10)
        val encoded = LocalFoodMenuCodecV1.read(query).payload
        assertEquals(query, decodeFlatReadSelector(encoded, LocalFoodMenuQueryV1.serializer()))

        // Nested object rejected before serializer builds object graph
        assertFailsWith<IllegalArgumentException> {
            decodeFlatReadSelector(
                StoredBytes("""{"recipeId":null,"nested":{"a":1}}""".encodeToByteArray()),
                LocalFoodMenuQueryV1.serializer(),
            )
        }
        // Array rejected
        assertFailsWith<IllegalArgumentException> {
            decodeFlatReadSelector(
                StoredBytes("""{"recipeId":[],"limit":10}""".encodeToByteArray()),
                LocalFoodMenuQueryV1.serializer(),
            )
        }
        // Oversized payload rejected
        val oversized = StoredBytes(("{" + " ".repeat(2_050) + "}").encodeToByteArray())
        assertFailsWith<IllegalArgumentException> {
            decodeFlatReadSelector(oversized, LocalFoodMenuQueryV1.serializer())
        }
    }

    @Test
    fun storedClientEnrollmentEqualityComparesByteArrayByContent() {
        val requestId = DomainId.random()
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val base = StoredClientEnrollmentV1(
            version = 2,
            requestId = requestId,
            scope = testScope,
            actorId = actorId,
            login = "cashier.one",
            grants = emptyList(),
            maximumConcurrentSessions = 1,
            freeFailures = 3,
            initialDelayMillis = 1_000L,
            maximumDelayMillis = 30_000L,
            attemptTimeoutMillis = 5_000L,
            approvalLifetimeMillis = null,
            namedSelfApprovalActions = emptySet(),
            accessLifetimeMillis = 60_000L,
            workLifetimeMillis = 300_000L,
            admittedDeviceIds = setOf(deviceId),
            credentialWasProvided = true,
            employeeCreationConfigurationV1 = byteArrayOf(1, 2, 3, 4),
        )
        val sameBytesDifferentInstance = base.copy(employeeCreationConfigurationV1 = byteArrayOf(1, 2, 3, 4))
        val differentBytes = base.copy(employeeCreationConfigurationV1 = byteArrayOf(1, 2, 3, 5))
        val nullBytes = base.copy(version = 1, employeeCreationConfigurationV1 = null)

        assertEquals(base, sameBytesDifferentInstance)
        assertEquals(base.hashCode(), sameBytesDifferentInstance.hashCode())
        assertNotEquals(base, differentBytes)
        assertNotEquals(base, nullBytes)
    }

    @Test
    fun peripheralHardwareDriverFramesStrippedSerialLinesAndParsesBaudSuffix() = runTest {
        var observedDevice: String? = null
        var observedBaud: Int? = null
        val transport = object : LocalPeripheralByteTransport {
            override suspend fun sendTcp9100(host: String, port: Int, payload: ByteArray, connectTimeoutMs: Int, writeTimeoutMs: Int) =
                LocalPeripheralActionResult.FailedBeforeDispatch("unused")
            override suspend fun sendUsb(deviceEndpoint: String, payload: ByteArray, writeTimeoutMs: Int) =
                LocalPeripheralActionResult.FailedBeforeDispatch("unused")
            override suspend fun sendBluetooth(deviceAddress: String, payload: ByteArray, writeTimeoutMs: Int) =
                LocalPeripheralActionResult.FailedBeforeDispatch("unused")
            override suspend fun readSerialLine(devicePath: String, baudRate: Int, timeoutMs: Int, pollCommand: ByteArray?): LocalSerialReadOutcome {
                observedDevice = devicePath
                observedBaud = baudRate
                // Simulate platform transport returning a barcode line with CR/LF stripped
                return LocalSerialReadOutcome.Line("0012345678905".encodeToByteArray())
            }
        }
        val driver = LocalPeripheralHardwareDriverBase(
            capabilities = LocalPeripheralDriverCapabilities(
                platformFamily = PlatformFamily.DESKTOP,
                supportsTcpEscPos = false,
                supportsUsbEscPos = false,
                supportsBluetoothEscPos = false,
                supportsSerialScanner = true,
                supportsSerialScale = false,
                transportNotes = text("test", "اختبار"),
            ),
            transport = transport,
            initialConfig = LocalPeripheralStationConfig(
                scannerEnabled = true,
                scannerProtocol = ScannerProtocolV1.SERIAL_ASCII_CDC,
                scannerTerminator = ScannerLineTerminatorV1.CRLF,
                scannerSerialDevice = "/dev/ttyACM0@115200",
            ),
        )

        val decoded = assertIs<ScannerDecodeResultV1.Decoded>(driver.readSerialScannerLine())
        assertEquals(Barcode.exact("0012345678905"), decoded.barcode)
        assertEquals("/dev/ttyACM0", observedDevice)
        assertEquals(115200, observedBaud)
    }

    @Test
    fun validateBranchReportRowsAndReportTenderBucketsSupportNonEgpBranchCurrencies() {
        for (currency in listOf(Currency.SAR, Currency.USD, Currency.KWD)) {
            val transferRow = LocalBranchReportRowV1(
                id = DomainId.random(),
                revision = Revision(1),
                status = "RECEIVED",
                amounts = listOf(
                    LocalBranchReportAmountV1(LocalBranchReportMetricV1.TRANSFER_AMOUNT, Money(currency, 25_000L)),
                ),
            )
            // Valid when expectedCurrency matches the branch's configured non-EGP currency
            validateBranchReportRows(
                section = LocalBranchReportSectionV1.SAFE_TRANSFERS,
                rows = listOf(transferRow),
                observedAt = recordedAt,
                profile = null,
                expectedCurrency = currency,
            )
            // Rejected when default expectedCurrency (Currency.EGP) does not match
            val defaultMismatch = assertFailsWith<GatewayFailure> {
                validateBranchReportRows(
                    section = LocalBranchReportSectionV1.SAFE_TRANSFERS,
                    rows = listOf(transferRow),
                    observedAt = recordedAt,
                    profile = null,
                )
            }
            assertEquals(LocalServiceProblem.UNAVAILABLE, defaultMismatch.problem)

            // Rejected when row uses EGP on a non-EGP branch
            val egpRow = transferRow.copy(
                amounts = listOf(
                    LocalBranchReportAmountV1(LocalBranchReportMetricV1.TRANSFER_AMOUNT, Money(Currency.EGP, 25_000L)),
                ),
            )
            val branchMismatch = assertFailsWith<GatewayFailure> {
                validateBranchReportRows(
                    section = LocalBranchReportSectionV1.SAFE_TRANSFERS,
                    rows = listOf(egpRow),
                    observedAt = recordedAt,
                    profile = null,
                    expectedCurrency = currency,
                )
            }
            assertEquals(LocalServiceProblem.UNAVAILABLE, branchMismatch.problem)
        }

        val cardTenderId = DomainId("22000000-0000-4000-8000-000000000001")
        val cashTender = LocalTenderViewV1(kind = "CASH")
        val cardTender = LocalTenderViewV1(kind = "CARD", tenderId = cardTenderId, policyRevision = Revision(1))
        val payments = listOf(
            LocalBranchReportRetailTenderPaymentV3(
                paymentAttemptId = DomainId.random(),
                amount = Money(Currency.SAR, 1_500L),
                originalClassification = cashTender,
                reconciledClassification = cashTender,
                latestCorrectionId = null,
                correctionCount = 0L,
                latestCorrectionRecordedAt = null,
            ),
            LocalBranchReportRetailTenderPaymentV3(
                paymentAttemptId = DomainId.random(),
                amount = Money(Currency.SAR, 2_250L),
                originalClassification = cashTender,
                reconciledClassification = cardTender,
                latestCorrectionId = DomainId.random(),
                correctionCount = 1L,
                latestCorrectionRecordedAt = recordedAt,
            ),
        )

        val originalBuckets = reportTenderBuckets(payments, reconciled = false)
        assertEquals(1, originalBuckets.size)
        assertEquals(Money(Currency.SAR, 3_750L), originalBuckets.single().amount)
        assertEquals(null, originalBuckets.single().tenderId)

        val reconciledBuckets = reportTenderBuckets(payments, reconciled = true)
        assertEquals(2, reconciledBuckets.size)
        assertEquals(cardTenderId, reconciledBuckets[0].tenderId)
        assertEquals(Money(Currency.SAR, 2_250L), reconciledBuckets[0].amount)
        assertEquals(null, reconciledBuckets[1].tenderId)
        assertEquals(Money(Currency.SAR, 1_500L), reconciledBuckets[1].amount)
    }
}
