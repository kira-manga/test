package com.ukkera.pos.database

import com.ukkera.pos.security.*

/** Shared JVM/Android driver/builder adapters for shared original-history startup and owned Room open.
 * Native driver acquisition and DATABASE_BOUND remain on the same retained invocation.
 * Shared hold/ACK decisions never create a driver or grant another writer. */
internal object AndroidRuntimeHistoryStartup {
    sealed interface Selection {
        class Allocation(val original: OriginalNativeHistorySnapshot): Selection
        class Opened(val owner: RoomRuntimeHistoryOwner): Selection
        class AcknowledgementPending(val original: OriginalNativeHistorySnapshot): Selection
        class Held(
            val holds: Set<RuntimeHistoryReadHold>,
            val heldFinitePurchaseApprovalSource: RuntimeHistoryHeldSourceSnapshot? = null,
        ): Selection
    }
    suspend fun select(platform: SelfOwnedMasterPlatform,custody: SelfOwnedNativeHistoryCustody,
        producer: RuntimeHistoryBusinessProducer? = null, stockCodec: StockCanonicalProjectionV2? = null): Selection {
        return when(val selected=RuntimeHistoryStartup.select(custody,producer,stockCodec)) {
            is RuntimeHistoryStartup.Selection.Allocation -> Selection.Allocation(selected.original)
            is RuntimeHistoryStartup.Selection.Ready -> Selection.Opened(openDatabase(platform,custody,selected.admission))
            is RuntimeHistoryStartup.Selection.AcknowledgementPending -> Selection.AcknowledgementPending(selected.original)
            is RuntimeHistoryStartup.Selection.Held -> {
                try { platform.diagnostics.warn("Original history startup held: " +
                    selected.holds.map { it.name }.sorted().joinToString(",")) }
                catch (_: Throwable) { /* Fixed enum diagnostics never change admission. */ }
                Selection.Held(selected.holds, selected.heldFinitePurchaseApprovalSource)
            }
        }
    }
    /** HELD internal settled-checkpoint retail cashier preview; [select] stays the default.
     * Ready opens the one-shot native driver/Room exactly as the regular route. */
    suspend fun selectSettledCheckpointRetailCashierPreview(platform: SelfOwnedMasterPlatform,
        custody: SelfOwnedNativeHistoryCustody, producer: RuntimeHistoryBusinessProducer?,
        stockCodec: StockCanonicalProjectionV2?): Selection {
        return when (val selected = RuntimeHistoryStartup.selectSettledCheckpointRetailCashierPreview(custody, producer, stockCodec)) {
            is RuntimeHistoryStartup.Selection.Ready -> {
                check(selected.admission.retailCashierPreview)
                // The service checks the opened owner only after it has taken Room ownership,
                // so a mismatch still drains and closes the actual pool rather than leaking it.
                Selection.Opened(openDatabase(platform, custody, selected.admission))
            }
            is RuntimeHistoryStartup.Selection.Held -> {
                try { platform.diagnostics.warn("Original history cashier preview held: " +
                    selected.holds.map { it.name }.sorted().joinToString(",")) }
                catch (_: Throwable) { /* Fixed enum diagnostics never change admission. */ }
                Selection.Held(selected.holds)
            }
            // The preview selector never returns these; refuse rather than translate.
            is RuntimeHistoryStartup.Selection.Allocation,
            is RuntimeHistoryStartup.Selection.AcknowledgementPending -> error("Cashier preview selection unavailable")
        }
    }
    /** Explicit O(1) settled-checkpoint operational startup (#681 / #280); [select] stays the default. */
    suspend fun selectSettledCheckpointOperational(platform: SelfOwnedMasterPlatform,
        custody: SelfOwnedNativeHistoryCustody, producer: RuntimeHistoryBusinessProducer?,
        stockCodec: StockCanonicalProjectionV2?): Selection {
        return when (val selected = RuntimeHistoryStartup.selectSettledCheckpointOperational(custody, producer, stockCodec)) {
            is RuntimeHistoryStartup.Selection.Allocation -> Selection.Allocation(selected.original)
            is RuntimeHistoryStartup.Selection.Ready -> {
                check(!selected.admission.retailCashierPreview)
                Selection.Opened(openDatabase(platform, custody, selected.admission))
            }
            is RuntimeHistoryStartup.Selection.AcknowledgementPending -> Selection.AcknowledgementPending(selected.original)
            is RuntimeHistoryStartup.Selection.Held -> {
                try { platform.diagnostics.warn("Original history settled operational startup held: " +
                    selected.holds.map { it.name }.sorted().joinToString(",")) }
                catch (_: Throwable) { /* Fixed enum diagnostics never change admission. */ }
                Selection.Held(selected.holds, selected.heldFinitePurchaseApprovalSource)
            }
        }
    }
    suspend fun openFirst(platform: SelfOwnedMasterPlatform,custody: SelfOwnedNativeHistoryCustody): RoomRuntimeHistoryOwner {
        RuntimeHistoryStartup.requireFirstRoomOpen(custody)
        return openDatabase(platform,custody,null)
    }
    internal suspend fun openAdmitted(platform: SelfOwnedMasterPlatform, custody: SelfOwnedNativeHistoryCustody,
        admission: RoomOriginalHistoryAdmission): RoomRuntimeHistoryOwner = openDatabase(platform, custody, admission)
    private suspend fun openDatabase(platform: SelfOwnedMasterPlatform,custody: SelfOwnedNativeHistoryCustody,
        admission: RoomOriginalHistoryAdmission?): RoomRuntimeHistoryOwner {
        try {
            return custody.runRoomWork(block = {
                try {
                    val driver=platform.nativeOwner.openRoomDriver(custody)
                    openOwnedRuntimeHistoryRoom(custody, admission, driver,
                        builder = { platform.databaseBuilder(driver.databasePath) },
                        finishNativeOpen = { platform.nativeOwner.finishRoomOpen(custody, driver) })
                } catch (failure: Throwable) {
                    parkRuntimeHistoryAdmissionDuringOpenFailure(custody, admission, failure)
                    throw failure
                }
            }, discard = { owner ->
                // The genuine constructor retained the sole actual Room close. This disposal
                // only denies output and parks independent DATA; terminal close must first
                // drain this very invocation and must never be awaited from its own body.
                owner.discardOpenedOutput()
            })
        } catch (failure: Throwable) {
            // runRoomWork has returned/failed here. Its original tasks and output disposal
            // remain native-owned; terminal cleanup may now await that actual drain safely.
            disposeRuntimeHistoryAdmissionAfterOpenFailure(custody, admission, failure)
            throw failure
        }
    }
}
