package com.ukkera.pos.app

import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.CloseShiftSubmitRoute
import com.ukkera.pos.app.ui.PosDateRange
import com.ukkera.pos.app.ui.PosDateRangeBoundsResult
import com.ukkera.pos.app.ui.PosDateRangePreset
import com.ukkera.pos.app.ui.formatDrawerDateOrTimestamp
import com.ukkera.pos.app.ui.formatStoreInclusiveDateRange
import com.ukkera.pos.app.ui.formatWholePeriodRangeLabel
import com.ukkera.pos.app.ui.posDateRangeToUtcBoundsChecked
import com.ukkera.pos.app.ui.resolveCloseShiftSubmitRoute
import com.ukkera.pos.app.ui.utcBoundsToPosDateRange
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking

class Wave19DrawerAndReportsTest {

    private fun fixedClock(isoUtc: String): Clock = object : Clock {
        private val fixed = Instant.parse(isoUtc)
        override fun now(): Instant = fixed
    }

    private fun sampleOpenForm(drawers: List<LocalReferenceChoice>, currency: Currency): LocalActionForm =
        LocalActionForm(
            action = LocalAction.CASH_OPEN,
            version = 1,
            title = LocalText("Open shift", "فتح وردية"),
            fields = listOf(
                LocalFormField.Scalar(
                    field = LocalField.EXPECTED_CUSTODIAN_REVISION,
                    label = LocalText("Custodian revision", "إصدار العهدة"),
                    kind = LocalInputKind.INTEGER,
                    required = true,
                    initialValue = LocalScalarValue.Integer(0L),
                ),
                LocalFormField.Scalar(
                    field = LocalField.DRAWER_ID,
                    label = LocalText("Drawer", "الدرج"),
                    kind = LocalInputKind.REFERENCE,
                    required = true,
                    references = drawers,
                ),
                LocalFormField.Scalar(
                    field = LocalField.OPENING_FLOAT,
                    label = LocalText("Opening cash", "رصيد الافتتاح"),
                    kind = LocalInputKind.DECIMAL,
                    required = true,
                    help = LocalText("Amount in ${currency.name}", "المبلغ بـ ${currency.name}"),
                ),
            ),
        )

    private fun sampleForm(action: LocalAction, references: List<LocalReferenceChoice> = emptyList()): LocalActionForm =
        LocalActionForm(
            action = action,
            version = 1,
            title = LocalText(action.name, action.name),
            fields = if (references.isEmpty()) {
                emptyList()
            } else {
                listOf(
                    LocalFormField.Scalar(
                        field = LocalField.RECEIVING_CUSTODY_ID,
                        label = LocalText("Safe", "الخزنة"),
                        kind = LocalInputKind.REFERENCE,
                        required = true,
                        references = references,
                    ),
                )
            },
        )

    @Test
    fun inclusiveReportDateRangeFormattingNeverShowsTomorrowOrRawIso() {
        val cairoFrom = UtcInstant.parseCanonical("2026-04-14T22:00:00Z")
        val cairoThrough = UtcInstant.parseCanonical("2026-04-15T22:00:00Z")

        val enToday = formatWholePeriodRangeLabel(cairoFrom, cairoThrough, AppLanguage.ENGLISH, utcOffsetMinutes = 120)
        val arToday = formatWholePeriodRangeLabel(cairoFrom, cairoThrough, AppLanguage.ARABIC, utcOffsetMinutes = 120)
        assertEquals("15 Apr 2026", enToday)
        assertEquals("١٥ أبريل ٢٠٢٦", arToday)
        assertFalse(enToday.contains("16 Apr"), "Exclusive upper bound must not show tomorrow's date")
        assertFalse(enToday.contains("2026-04"), "Report date label must not show raw ISO YYYY-MM-DD")

        val riyadhWeekFrom = UtcInstant.parseCanonical("2026-04-08T21:00:00Z")
        val riyadhWeekThrough = UtcInstant.parseCanonical("2026-04-15T21:00:00Z")
        val enWeek = formatStoreInclusiveDateRange(riyadhWeekFrom, riyadhWeekThrough, AppLanguage.ENGLISH, utcOffsetMinutes = 180)
        val arWeek = formatStoreInclusiveDateRange(riyadhWeekFrom, riyadhWeekThrough, AppLanguage.ARABIC, utcOffsetMinutes = 180)
        assertEquals("9 Apr 2026 – 15 Apr 2026", enWeek)
        assertEquals("٩ أبريل ٢٠٢٦ – ١٥ أبريل ٢٠٢٦", arWeek)
        assertFalse(enWeek.contains("→"), "Must not use raw ISO arrow formatting")
    }

    @Test
    fun drawerDateOrTimestampFormatterPreservesTimeOfDayAndLocalizesDates() {
        assertEquals("15 Apr 2026", formatDrawerDateOrTimestamp("2026-04-15", AppLanguage.ENGLISH, utcOffsetMinutes = 120))
        assertEquals("١٥ أبريل ٢٠٢٦", formatDrawerDateOrTimestamp("2026-04-15", AppLanguage.ARABIC, utcOffsetMinutes = 120))

        val enEvidence = formatDrawerDateOrTimestamp("2026-04-15T12:30:00Z", AppLanguage.ENGLISH, utcOffsetMinutes = 120)
        val arEvidence = formatDrawerDateOrTimestamp("2026-04-15T12:30:00Z", AppLanguage.ARABIC, utcOffsetMinutes = 120)
        assertEquals("15 Apr 2026, 02:30 PM", enEvidence)
        assertTrue(arEvidence.contains("١٥ أبريل ٢٠٢٦") && arEvidence.contains("٠٢:٣٠"), "Arabic timestamp must preserve date and time: $arEvidence")
    }

    @Test
    fun invertedReportDateRangeIsRejectedAndNeverFallsBackToAllTime() {
        val inverted = PosDateRange(
            startDateIso = "2026-04-20",
            endDateIso = "2026-04-10",
            preset = PosDateRangePreset.CUSTOM,
        )
        assertIs<PosDateRangeBoundsResult.InvertedRange>(
            posDateRangeToUtcBoundsChecked(inverted, utcOffsetMinutes = 120),
        )

        val validCairoToday = PosDateRange(
            startDateIso = "2026-04-15",
            endDateIso = "2026-04-15",
            preset = PosDateRangePreset.TODAY,
        )
        val bounds = assertIs<PosDateRangeBoundsResult.Valid>(
            posDateRangeToUtcBoundsChecked(validCairoToday, utcOffsetMinutes = 120),
        )
        assertEquals(UtcInstant.parseCanonical("2026-04-14T22:00:00Z"), bounds.fromInclusive)
        assertEquals(UtcInstant.parseCanonical("2026-04-15T22:00:00Z"), bounds.throughExclusive)

        // At 00:30 AM Cairo (2026-04-14T22:30:00Z), those bounds round-trip to TODAY preset
        val nowCairoAfterMidnight = Instant.parse("2026-04-14T22:30:00Z").toEpochMilliseconds()
        val roundTripped = utcBoundsToPosDateRange(
            from = bounds.fromInclusive,
            through = bounds.throughExclusive,
            nowEpochMillis = nowCairoAfterMidnight,
            utcOffsetMinutes = 120,
        )
        assertEquals(PosDateRangePreset.TODAY, roundTripped.preset)
        assertEquals("2026-04-15", roundTripped.startDateIso)
        assertEquals("2026-04-15", roundTripped.endDateIso)
    }

    @Test
    fun supplierReasonAllowsSpacesAndArabicUnicodeWhileRejectingBlankAndControls() {
        assertTrue(supplierReason("Milk delivery"))
        assertTrue(supplierReason("فاتورة نقدية"))
        assertTrue(supplierReason("invoice_payment"))
        assertTrue(supplierReason("  Cash payout for bakery supplies  "))
        assertFalse(supplierReason(""))
        assertFalse(supplierReason("     "))
        assertFalse(supplierReason("Bad\u0007control"))
        assertFalse(supplierReason("Line1\nLine2"))
        assertFalse(supplierReason("a".repeat(129)))
    }

    @Test
    fun quickOpenCashShiftUsesLocalBranchTimezoneBusinessDateAfterMidnight(): Unit = runBlocking {
        val drawerChoice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.DRAWER, DomainId.random(), Revision(0)),
            label = LocalText("Main Counter", "الكاشير الرئيسي"),
        )
        val openForm = sampleOpenForm(listOf(drawerChoice), Currency.EGP)
        var stagedIntent: LocalCommandIntent? = null

        val gateway = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult =
                LocalReadResult.Unavailable(LocalServiceProblem.UNAVAILABLE)

            override suspend fun stage(intent: LocalCommandIntent): LocalStageResult {
                stagedIntent = intent
                return LocalStageResult.Staged(
                    LocalPendingOperation(intent.operationId, intent.action, LocalText("Open", "فتح")),
                )
            }

            override suspend fun submit(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Recorded(
                    operationId = operationId,
                    decision = LocalRecordedDecision.APPLIED,
                    message = LocalText("Opened", "تم الفتح"),
                    result = null,
                    replayed = false,
                )

            override suspend fun acknowledgeRecorded(operationId: OperationId): LocalAcknowledgementResult =
                LocalAcknowledgementResult.Acknowledged(operationId)

            override suspend fun pending(cursor: String?): LocalPendingResult =
                LocalPendingResult.Available(emptyList(), null)

            override suspend fun lookup(operationId: OperationId): LocalOperationResult =
                LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
        }

        // 2026-04-14T22:30:00Z is 2026-04-15 00:30 AM in Cairo (UTC+2) and 01:30 AM in Riyadh (UTC+3).
        val result = executeQuickOpenCashShift(
            workflows = gateway,
            openForm = openForm,
            drawer = drawerChoice,
            openingFloatMinor = 50000L,
            currency = Currency.EGP,
            clock = fixedClock("2026-04-14T22:30:00Z"),
            utcOffsetMinutes = 120,
        )
        assertIs<QuickOpenCashShiftResult.Opened>(result)
        val dateVal = assertIs<LocalScalarValue.Date>(
            stagedIntent!!.values.first { it.field == LocalField.BUSINESS_DATE }.value,
        )
        assertEquals("2026-04-15", dateVal.iso, "Cairo 00:30 AM shift must stamp local date 2026-04-15, not UTC 2026-04-14")
    }

    @Test
    fun cashShiftHelpersLocalizeDrawerNamesMatchActorIdAndDetectStructuredDuplicateCode() {
        assertEquals("Main Counter", defaultRegisterDrawerLabel(AppLanguage.ENGLISH))
        assertEquals("الكاشير الرئيسي", defaultRegisterDrawerLabel(AppLanguage.ARABIC))
        assertEquals("كاشير ٢", localizeDrawerName("Counter 2", AppLanguage.ARABIC))
        assertEquals("Counter 2", localizeDrawerName("كاشير ٢", AppLanguage.ENGLISH))

        val existing = listOf(
            LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, DomainId.random(), Revision(0)), LocalText("Main Counter", "الكاشير الرئيسي")),
            LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, DomainId.random(), Revision(0)), LocalText("Counter 2", "كاشير ٢")),
        )
        assertEquals("Counter 3", nextRegisterDrawerLabel(existing, AppLanguage.ENGLISH))
        assertEquals("كاشير ٣", nextRegisterDrawerLabel(existing, AppLanguage.ARABIC))

        val otherActorId = DomainId.random()
        val signedInActorId = DomainId.random()
        val pageWithOtherCustodian = LocalWorkflowPage(
            workflow = LocalWorkflow.CASH,
            records = listOf(
                LocalRecord(LocalRecordReference(LocalRecordKind.CUSTODIAN, otherActorId, Revision(0)), LocalText("Other", "آخر")),
                LocalRecord(LocalRecordReference(LocalRecordKind.DRAWER, DomainId.random(), Revision(0)), LocalText("Main Counter", "الكاشير الرئيسي")),
            ),
            forms = listOf(sampleForm(LocalAction.CUSTODIAN_CONFIGURE)),
        )
        val readiness = assertIs<CashShiftReadiness.NeedsCustodianSetup>(
            classifyCashShiftReadiness(pageWithOtherCustodian, Currency.EGP, actorId = signedInActorId),
        )
        assertTrue(readiness.canConfigure)

        val structuredDuplicate = LocalOperationResult.Recorded(
            operationId = OperationId.random(),
            decision = LocalRecordedDecision.REJECTED,
            message = LocalText("Already configured for this user.", "مُعد بالفعل لهذا المستخدم."),
            result = null,
            replayed = false,
            rejectionCode = "DUPLICATE_SOURCE_ALLOCATION",
        )
        assertTrue(isDuplicateAllocation(structuredDuplicate))
    }

    @Test
    fun closeToSafeNeverFallsThroughToPlainSubmitWhenDeliverFormOrSafeIsMissing() {
        val safeChoice = LocalReferenceChoice(
            reference = LocalRecordReference(LocalRecordKind.SAFE, DomainId.random(), Revision(0)),
            label = LocalText("Main Safe", "الخزنة الرئيسية"),
        )
        val deliverForm = sampleForm(LocalAction.CASH_DELIVER_COUNTED, listOf(safeChoice))
        val submitForm = sampleForm(LocalAction.CASH_SUBMIT_COUNTED)

        // Missing deliverForm with dropToSafe == true MUST abort, never fall through to SUBMIT_COUNTED
        assertEquals(
            CloseShiftSubmitRoute.ABORT_CLOSE_TO_SAFE_UNAVAILABLE,
            resolveCloseShiftSubmitRoute(
                dropToSafe = true,
                transferReceived = false,
                deliverForm = null,
                chosenSafe = safeChoice,
                hasValidDeliverInputs = true,
                submitForm = submitForm,
            ),
        )

        // Missing chosenSafe with dropToSafe == true MUST abort, never fall through to SUBMIT_COUNTED
        assertEquals(
            CloseShiftSubmitRoute.ABORT_CLOSE_TO_SAFE_UNAVAILABLE,
            resolveCloseShiftSubmitRoute(
                dropToSafe = true,
                transferReceived = false,
                deliverForm = deliverForm,
                chosenSafe = null,
                hasValidDeliverInputs = true,
                submitForm = submitForm,
            ),
        )

        // Complete close-to-safe inputs route to DELIVER_TO_SAFE
        assertEquals(
            CloseShiftSubmitRoute.DELIVER_TO_SAFE,
            resolveCloseShiftSubmitRoute(
                dropToSafe = true,
                transferReceived = false,
                deliverForm = deliverForm,
                chosenSafe = safeChoice,
                hasValidDeliverInputs = true,
                submitForm = submitForm,
            ),
        )

        // Plain close (dropToSafe == false) routes to SUBMIT_COUNTED
        assertEquals(
            CloseShiftSubmitRoute.SUBMIT_COUNTED,
            resolveCloseShiftSubmitRoute(
                dropToSafe = false,
                transferReceived = false,
                deliverForm = null,
                chosenSafe = null,
                hasValidDeliverInputs = false,
                submitForm = submitForm,
            ),
        )

        // Already received transfer routes to final SUBMIT_COUNTED
        assertEquals(
            CloseShiftSubmitRoute.SUBMIT_COUNTED,
            resolveCloseShiftSubmitRoute(
                dropToSafe = true,
                transferReceived = true,
                deliverForm = null,
                chosenSafe = null,
                hasValidDeliverInputs = false,
                submitForm = submitForm,
            ),
        )
    }
}
