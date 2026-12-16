package com.ukkera.pos.app.ui

import com.ukkera.pos.app.AppDependencies
import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalAcknowledgementResult
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalInventorySection
import com.ukkera.pos.app.LocalOperationResult
import com.ukkera.pos.app.LocalPendingResult
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalRecord
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalRecordReference
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalStageResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkflowGateway
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.PlatformCapabilities
import com.ukkera.pos.app.PlatformFamily
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class LocalWorkflowQuickControlsTest {
    private val sampleId1 = "11000000-0000-4000-8000-000000000001"
    private val sampleId2 = "22000000-0000-4000-8000-000000000002"
    private val sampleId3 = "33000000-0000-4000-8000-000000000003"
    private val sampleId4 = "44000000-0000-4000-8000-000000000004"

    @Test
    fun orderModeSelectorBuildsValidPrefixesAndRejectsMalformedIds() {
        assertEquals("", buildOrderModeSelector(OrdersLookupMode.MY_OPEN_ORDERS, "anything"))
        assertEquals("handoff:$sampleId1", buildOrderModeSelector(OrdersLookupMode.INCOMING_HANDOFF, " $sampleId1 "))
        assertEquals("manager:$sampleId1", buildOrderModeSelector(OrdersLookupMode.MANAGER_REVIEW, sampleId1))
        assertEquals("reassign:$sampleId1", buildOrderModeSelector(OrdersLookupMode.REASSIGN_ORDER, sampleId1))
        assertEquals("payment-correction:$sampleId1", buildOrderModeSelector(OrdersLookupMode.PAYMENT_CORRECTION, sampleId1))
        assertEquals("customer-receipt:$sampleId1", buildOrderModeSelector(OrdersLookupMode.GOODS_RECEIPT, sampleId1))
        assertNull(buildOrderModeSelector(OrdersLookupMode.MANAGER_REVIEW, "not-a-uuid"))
    }

    @Test
    fun receivingSelectorsBuildExactGatewaySyntaxWithoutUserDsl() {
        assertEquals("arrival2-new:$sampleId1/$sampleId2", buildReceivingNewArrivalSelector(sampleId1, sampleId2, "", ""))
        assertEquals(
            "arrival2-new:$sampleId1/$sampleId2/$sampleId3",
            buildReceivingNewArrivalSelector(sampleId1, sampleId2, sampleId3, ""),
        )
        assertEquals(
            "arrival2-new:$sampleId1/$sampleId2/-/$sampleId4",
            buildReceivingNewArrivalSelector(sampleId1, sampleId2, "", sampleId4),
        )
        assertEquals(
            "arrival2-new:$sampleId1/$sampleId2/$sampleId3/$sampleId4",
            buildReceivingNewArrivalSelector(sampleId1, sampleId2, sampleId3, sampleId4),
        )
        assertNull(buildReceivingNewArrivalSelector("bad", sampleId2, "", ""))
        assertNull(buildReceivingNewArrivalSelector(sampleId1, sampleId2, "", "bad-doc"))
        // Gateway allows at most 2 unique supplier document manifests
        assertEquals(
            "arrival2-new:$sampleId1/$sampleId2/-/$sampleId3,$sampleId4",
            buildReceivingNewArrivalSelector(sampleId1, sampleId2, "", "$sampleId3, $sampleId4"),
        )
        assertNull(buildReceivingNewArrivalSelector(sampleId1, sampleId2, "", "$sampleId4,$sampleId4"))
        assertNull(buildReceivingNewArrivalSelector(sampleId1, sampleId2, "", "$sampleId1,$sampleId3,$sampleId4"))

        assertEquals("", buildReceivingLookupSelector(ReceivingLookupMode.ALL_DELIVERIES, ""))
        assertEquals("arrivals2", buildReceivingLookupSelector(ReceivingLookupMode.UNPRICED_ARRIVALS, ""))
        assertEquals("arrival2:$sampleId1", buildReceivingLookupSelector(ReceivingLookupMode.FIND_ARRIVAL, sampleId1))
        assertEquals("arrival2-serial:$sampleId2", buildReceivingLookupSelector(ReceivingLookupMode.FIND_SERIAL, sampleId2))
    }

    @Test
    fun inventoryLookupSelectorsBuildCleanly() {
        assertEquals("", buildInventoryLookupSelector(InventoryLookupMode.BROWSE, ""))
        assertEquals("sku:$sampleId1", buildInventoryLookupSelector(InventoryLookupMode.FIND_SKU, sampleId1))
        assertEquals("transfer:$sampleId2", buildInventoryLookupSelector(InventoryLookupMode.FIND_TRANSFER, sampleId2))
        assertNull(buildInventoryLookupSelector(InventoryLookupMode.FIND_SKU, "bad"))
    }

    @Test
    fun reportPeriodPresetsProduceExactHalfOpenUtcDayBounds() {
        val now = UtcInstant.parseCanonical("2026-12-16T15:42:10Z")
        assertEquals(null to null, buildReportPeriodPresetBounds(ReportPeriodPreset.ALL_TIME, now))
        assertEquals(
            UtcInstant.parseCanonical("2026-12-16T00:00:00Z") to UtcInstant.parseCanonical("2026-12-17T00:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.TODAY_UTC, now),
        )
        assertEquals(
            UtcInstant.parseCanonical("2026-12-10T00:00:00Z") to UtcInstant.parseCanonical("2026-12-17T00:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.LAST_7_DAYS, now),
        )
        assertEquals(
            UtcInstant.parseCanonical("2026-11-17T00:00:00Z") to UtcInstant.parseCanonical("2026-12-17T00:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.LAST_30_DAYS, now),
        )

        // Leap-year and year-rollover boundaries
        val leapDay = UtcInstant.parseCanonical("2024-02-29T23:59:59Z")
        assertEquals(
            UtcInstant.parseCanonical("2024-02-29T00:00:00Z") to UtcInstant.parseCanonical("2024-03-01T00:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.TODAY_UTC, leapDay),
        )
        val newYearsEve = UtcInstant.parseCanonical("2026-12-31T20:00:00Z")
        assertEquals(
            UtcInstant.parseCanonical("2026-12-31T00:00:00Z") to UtcInstant.parseCanonical("2027-01-01T00:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.TODAY_UTC, newYearsEve),
        )
        assertEquals(
            UtcInstant.parseCanonical("2026-12-25T00:00:00Z") to UtcInstant.parseCanonical("2027-01-01T00:00:00Z"),
            buildReportPeriodPresetBounds(ReportPeriodPreset.LAST_7_DAYS, newYearsEve),
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun applyQuickSelectorClearsSelectedReferenceAndRespectsInventoryOpeningGuard() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val recordedQueries = mutableListOf<LocalWorkflowQuery>()
        val orderRef = LocalRecordReference(LocalRecordKind.ORDER, DomainId(sampleId1), Revision(1))
        val skuRef = LocalRecordReference(LocalRecordKind.SKU, DomainId(sampleId3), Revision(1))
        val workflows = object : LocalWorkflowGateway {
            override suspend fun read(query: LocalWorkflowQuery): LocalReadResult {
                recordedQueries += query
                val records = when (query.workflow) {
                    LocalWorkflow.ORDERS -> listOf(LocalRecord(orderRef, LocalText("Order 1", "طلب 1")))
                    LocalWorkflow.INVENTORY -> listOf(LocalRecord(skuRef, LocalText("SKU 1", "صنف 1")))
                    else -> emptyList()
                }
                return LocalReadResult.Available(LocalWorkflowPage(query.workflow, records, emptyList()))
            }
            override suspend fun stage(intent: LocalCommandIntent) = LocalStageResult.NotStaged(LocalServiceProblem.DENIED)
            override suspend fun submit(operationId: OperationId) = LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun acknowledgeRecorded(operationId: OperationId) = LocalAcknowledgementResult.Acknowledged(operationId)
            override suspend fun lookup(operationId: OperationId) = LocalOperationResult.Unresolved(operationId, LocalServiceProblem.UNAVAILABLE)
            override suspend fun pending(cursor: String?) = LocalPendingResult.Available(emptyList())
        }
        val display = SessionDisplayContext(
            actorId = DomainId(sampleId1),
            companyId = DomainId(sampleId2),
            branchId = DomainId(sampleId3),
            actorName = "Supervisor",
            companyName = "Ukkera",
            branchName = "Main",
            allowedAreas = setOf(AppArea.ORDERS, AppArea.STOCK),
        )
        val session = object : BranchUiSession {
            override val display = display
            override val workflows = workflows
            override fun isCurrent(): Boolean = true
            override suspend fun current() = LocalSessionCheckResult.Current(display)
            override suspend fun refresh() = LocalSessionCheckResult.Current(display)
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() {}
        }
        val gateway = object : BranchUiGateway {
            override val configured = true
            override suspend fun signIn(account: String, secret: CharArray) = SignInResult.Authenticated(session)
        }
        val runtime = UkkeraRuntime(AppDependencies(branchGateway = gateway, platform = PlatformCapabilities(PlatformFamily.DESKTOP)))
        var controller: LocalWorkflowController? = null
        try {
            runtime.openSignIn(company = false, token = runtime.navigator.token())
            runtime.signIn("sup", "secret".toCharArray(), runtime.navigator.token())
            runCurrent()
            runtime.navigate(NavigationAction.SelectArea(AppArea.ORDERS), runtime.navigator.token())
            val token = runtime.navigator.token()
            val ctrl = LocalWorkflowController(runtime, session, token, backgroundScope).also { controller = it }
            ctrl.activate(LocalWorkflow.ORDERS)
            runCurrent()

            // Select an ORDER record, then invoke applyQuickSelector for SALE payment-correction
            ctrl.selectRecord(orderRef, token)
            runCurrent()
            assertNotNull(ctrl.state.value.reference)

            ctrl.applyQuickSelector("payment-correction:$sampleId2", token)
            runCurrent()
            assertNull(ctrl.state.value.reference)
            assertEquals("payment-correction:$sampleId2", ctrl.state.value.search)
            assertNull(recordedQueries.last().reference)
            assertEquals("payment-correction:$sampleId2", recordedQueries.last().search)

            // Switch to Inventory -> OPENING: applyQuickSelector must be ignored
            ctrl.selectWorkflow(LocalWorkflow.INVENTORY, token)
            runCurrent()
            ctrl.selectInventory(LocalInventorySection.OPENING, token)
            runCurrent()
            val countBeforeOpeningQuick = recordedQueries.size
            ctrl.applyQuickSelector("sku:$sampleId3", token)
            runCurrent()
            assertEquals(countBeforeOpeningQuick, recordedQueries.size)
            assertEquals("", ctrl.state.value.search)

            // Switch to QUANTITIES, select SKU, then applyQuickSelector("transfer:...") must clear reference
            ctrl.selectInventory(LocalInventorySection.QUANTITIES, token)
            runCurrent()
            ctrl.selectRecord(skuRef, token)
            runCurrent()
            assertNotNull(ctrl.state.value.reference)

            ctrl.applyQuickSelector("transfer:$sampleId4", token)
            runCurrent()
            assertNull(ctrl.state.value.reference)
            assertNull(recordedQueries.last().reference)
            assertEquals("transfer:$sampleId4", recordedQueries.last().search)
        } finally {
            try {
                controller?.close()
                runtime.close()
                runCurrent()
            } finally {
                Dispatchers.resetMain()
            }
        }
    }
}
