package com.ukkera.pos.app.ui

import com.ukkera.pos.types.UtcInstant
import kotlin.test.Test
import kotlin.test.assertEquals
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
    }
}
