package com.ukkera.pos.database

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Regression tests for [classifyPhysicalRpcResponseStage] ensuring terminal `START_HELD` and
 * `START_UNCERTAIN` outcomes are never shadowed by a stale completed native stage such as
 * `RESERVE_CLIENT` (which previously caused remote physical starts to spin 128 polls / ~41s).
 */
class LocalMasterRpcPhysicalRegistryClassificationTest {
    @Test
    fun terminalStartHeldAndUncertainOverrideStaleNativeStages() {
        val staleStages = listOf(
            null,
            LocalMasterPhysicalNativeStageV1.RESERVE_CLIENT,
            LocalMasterPhysicalNativeStageV1.RECHECK_CLIENT,
            LocalMasterPhysicalNativeStageV1.RETAIN_START,
            LocalMasterPhysicalNativeStageV1.RETAIN_RESOLUTION,
        )
        for (stale in staleStages) {
            assertEquals(
                LocalMasterPhysicalNativeStageV1.HELD,
                classifyPhysicalRpcResponseStage(
                    entryDenied = false,
                    phase = LocalMasterRpcPhysicalPhase.START_HELD,
                    stage = stale,
                ),
                "START_HELD must return HELD even when stale stage=$stale is present",
            )
            assertEquals(
                LocalMasterPhysicalNativeStageV1.UNCERTAIN,
                classifyPhysicalRpcResponseStage(
                    entryDenied = false,
                    phase = LocalMasterRpcPhysicalPhase.START_UNCERTAIN,
                    stage = stale,
                ),
                "START_UNCERTAIN must return UNCERTAIN even when stale stage=$stale is present",
            )
        }
    }

    @Test
    fun deniedAlwaysReturnsRecoveryOnlyAndActivePhasesPreserveStage() {
        assertEquals(
            LocalMasterPhysicalNativeStageV1.RECOVERY_ONLY,
            classifyPhysicalRpcResponseStage(
                entryDenied = true,
                phase = LocalMasterRpcPhysicalPhase.START_HELD,
                stage = LocalMasterPhysicalNativeStageV1.RESERVE_CLIENT,
            ),
        )
        assertEquals(
            LocalMasterPhysicalNativeStageV1.RESERVE_CLIENT,
            classifyPhysicalRpcResponseStage(
                entryDenied = false,
                phase = LocalMasterRpcPhysicalPhase.STARTING,
                stage = LocalMasterPhysicalNativeStageV1.RESERVE_CLIENT,
            ),
        )
        assertEquals(
            LocalMasterPhysicalNativeStageV1.RETAIN_START,
            classifyPhysicalRpcResponseStage(
                entryDenied = false,
                phase = LocalMasterRpcPhysicalPhase.START_RETAINED,
                stage = LocalMasterPhysicalNativeStageV1.RETAIN_START,
            ),
        )
        assertEquals(
            LocalMasterPhysicalNativeStageV1.PUBLICATION,
            classifyPhysicalRpcResponseStage(
                entryDenied = false,
                phase = LocalMasterRpcPhysicalPhase.PUBLICATION_TAKEN,
                stage = LocalMasterPhysicalNativeStageV1.PUBLICATION,
            ),
        )
        assertEquals(
            LocalMasterPhysicalNativeStageV1.PENDING,
            classifyPhysicalRpcResponseStage(
                entryDenied = false,
                phase = LocalMasterRpcPhysicalPhase.STARTING,
                stage = null,
            ),
        )
    }
}
