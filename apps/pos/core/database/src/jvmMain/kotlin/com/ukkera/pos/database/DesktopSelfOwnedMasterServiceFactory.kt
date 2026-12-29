package com.ukkera.pos.database

import androidx.room3.Room
import com.ukkera.pos.security.SelfOwnedColdStartPrewarmer
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext

/**
 * Opaque desktop Master host owner. Only [DesktopSelfOwnedMasterServiceFactory] constructs it;
 * the shared service compares it by identity only and it confers no authority by itself.
 */
public actual open class SelfOwnedMasterHostOwner internal constructor(
    internal val platform: SelfOwnedMasterPlatform,
) {
    override fun toString(): String = "SelfOwnedMasterHostOwner([REDACTED])"
}

internal actual fun selfOwnedMasterPlatform(owner: SelfOwnedMasterHostOwner): SelfOwnedMasterPlatform = owner.platform

/**
 * Desktop (Windows/macOS JVM) composition skeleton over the SAME shared self-owned Master open
 * path used by Android. Every binding is required; there is no default builder, owner or logger.
 * Desktop native custody is NOT provided here: [nativeOwner] must delegate to the desktop
 * platform's genuine original installation owner in `core:security`. The Room builder is the
 * module-owned context-free JVM builder for the exact path of the driver that owner returns
 * (the shared open installs that driver); callers cannot supply another database.
 *
 * One factory instance is one desktop host identity: clients opened through it satisfy
 * `belongsTo(factory.owner)` and nothing else.
 */
public class DesktopSelfOwnedMasterServiceFactory(
    nativeOwner: SelfOwnedMasterNativeOwner,
    diagnostics: SelfOwnedMasterDiagnostics,
) {
    public val owner: SelfOwnedMasterHostOwner =
        SelfOwnedMasterHostOwner(SelfOwnedMasterPlatform(
            databaseBuilder = { path -> Room.databaseBuilder<MasterRoomDatabase>(path, factory = MasterRoomConstructor::initialize) },
            nativeOwner = nativeOwner, diagnostics = diagnostics))

    /** Real first-account installation or held lifecycle open without business ingress (same path as Android). */
    public suspend fun forOriginalInstallation(
        context: SelfOwnedLocalSecurityContext,
        stockProjection: StockCanonicalProjectionV2? = null,
        historyProducer: RuntimeHistoryBusinessProducer? = null,
    ): AndroidSelfOwnedMasterOpenResult =
        AndroidSelfOwnedMasterService.forOriginalInstallation(owner, context, stockProjection, historyProducer)

    /** Operational open from the same native setup host; all business inputs are explicit. */
    public suspend fun fromOriginalContext(context: SelfOwnedLocalSecurityContext,
        handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
        physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
        stockProjection: StockCanonicalProjectionV2?, historyProducer: RuntimeHistoryBusinessProducer?,
    ): AndroidSelfOwnedMasterOpenResult {
        warmDesktopCheckoutClasses(handlers + reads + nativeOriginalImports + listOf(physical, stockProjection, historyProducer))
        warmDesktopMasterRoomDaos()
        prewarmDesktopCryptoAsync()
        return AndroidSelfOwnedMasterService.fromOriginalContext(owner, context, handlers, reads, physical,
            nativeOriginalImports, stockProjection, historyProducer)
    }

    /**
     * Explicit O(1) settled-checkpoint operational open for clean, settled, issuer-acknowledged
     * RUN stores (#681 / #280). Every business/stock read verifies against the OS-signed
     * RuntimeStateTreeRootV1 Merkle root; uninitialized or purchasing-order stores fall back
     * cleanly to the full audited startup scan.
     */
    public suspend fun fromSettledCheckpointOperational(context: SelfOwnedLocalSecurityContext,
        handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
        physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
        stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
    ): AndroidSelfOwnedMasterOpenResult {
        warmDesktopCheckoutClasses(handlers + reads + nativeOriginalImports + listOf(physical, stockProjection, historyProducer))
        warmDesktopMasterRoomDaos()
        prewarmDesktopCryptoAsync()
        return AndroidSelfOwnedMasterService.fromSettledCheckpointOperational(owner, context, handlers, reads, physical,
            nativeOriginalImports, stockProjection, historyProducer)
    }

    internal suspend fun fromSettledCheckpointRetailCashierPreview(context: SelfOwnedLocalSecurityContext,
        handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
        physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
        stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
        nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1? = null,
    ): AndroidSelfOwnedMasterOpenResult {
        warmDesktopCheckoutClasses(handlers + reads + nativeOriginalImports + listOf(physical, stockProjection, historyProducer))
        warmDesktopMasterRoomDaos()
        return AndroidSelfOwnedMasterService.fromSettledCheckpointRetailCashierPreview(
            owner, context, handlers, reads, physical, nativeOriginalImports, stockProjection, historyProducer,
            nativeDeadlineArchive)
    }

    /** Held real-fixture timed native deadline archive qualification; never public startup. */
    internal suspend fun fromOriginalContextDeadlineArchiveQualification(context: SelfOwnedLocalSecurityContext,
        handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
        physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
        stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
        nativeDeadlineArchive: RuntimeNativeDeadlineArchiveProfileV1,
    ): AndroidSelfOwnedMasterOpenResult {
        warmDesktopMasterRoomDaos()
        return AndroidSelfOwnedMasterService.fromOriginalContextDeadlineArchiveQualification(
            owner, context, handlers, reads, physical, nativeOriginalImports, stockProjection, historyProducer,
            nativeDeadlineArchive)
    }

    /** Held real-fixture issue-cut qualification only (SETTLED_WRITER_CUT_HELD); never public startup. */
    internal suspend fun fromOriginalContextIssueCutQualification(context: SelfOwnedLocalSecurityContext,
        handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
        physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
        stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
        retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile = RetailReturnEntitlementWitnessProfile.NONE,
        retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile = RetailReturnEntitlementReplayProfile.FULL_WALK,
    ): AndroidSelfOwnedMasterOpenResult {
        warmDesktopMasterRoomDaos()
        return AndroidSelfOwnedMasterService.fromOriginalContextIssueCutQualification(
            owner, context, handlers, reads, physical, nativeOriginalImports, stockProjection, historyProducer,
            retailReturnEntitlementWitness, retailReturnEntitlementReplay)
    }

    /** Held real-fixture issue-cut qualification of the settled cashier reopen; never public startup. */
    internal suspend fun fromSettledCheckpointRetailCashierIssueCutQualification(context: SelfOwnedLocalSecurityContext,
        handlers: List<MasterCommandHandler>, reads: List<MasterReadHandler>,
        physical: PhysicalRecordingExecutionGate, nativeOriginalImports: List<NativeOriginalImportInterpreter>,
        stockProjection: StockCanonicalProjectionV2, historyProducer: RuntimeHistoryBusinessProducer,
        retailReturnEntitlementWitness: RetailReturnEntitlementWitnessProfile = RetailReturnEntitlementWitnessProfile.NONE,
        retailReturnEntitlementReplay: RetailReturnEntitlementReplayProfile = RetailReturnEntitlementReplayProfile.FULL_WALK,
    ): AndroidSelfOwnedMasterOpenResult {
        warmDesktopMasterRoomDaos()
        return AndroidSelfOwnedMasterService.fromSettledCheckpointRetailCashierIssueCutQualification(
            owner, context, handlers, reads, physical, nativeOriginalImports, stockProjection, historyProducer,
            retailReturnEntitlementWitness, retailReturnEntitlementReplay)
    }

    /** Receipt-only original attach through the same shared owner as Android. */
    public suspend fun attachOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
        OriginalInstallationReceiptOwnerCore.attachOriginal(owner.platform.nativeOwner, context)

    override fun toString(): String = "DesktopSelfOwnedMasterServiceFactory([REDACTED])"

    private fun prewarmDesktopCryptoAsync() {
        Thread({
            try { SelfOwnedColdStartPrewarmer.prewarmOnce() } catch (_: Throwable) { /* best effort */ }
        }, "ukkera-desktop-prewarm").apply {
            isDaemon = true
            start()
        }
    }
}
