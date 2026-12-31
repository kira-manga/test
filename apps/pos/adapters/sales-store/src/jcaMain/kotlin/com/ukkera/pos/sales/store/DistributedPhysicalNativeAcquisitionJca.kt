package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.LocalMasterPhysicalRpcClientV1
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.PairedDeviceCredentialJournalCustody
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Retained native acquisition, published before its first directory/key/file operation. The
 * actual platform factories alone construct it. Cancelling await only abandons delivery;
 * the independently owned worker and every returned/uncertain native resource remain here.
 */
public class DistributedPhysicalClientNativeAcquisition internal constructor(
    private val nativeOriginal: PairedDeviceCredentialJournalCustody,
    private val rpc: LocalMasterPhysicalRpcClientV1,
    public val originalActorId: DomainId,
    public val actorIntentJournalId: DomainId,
    public val binding: LocalPhysicalCatalogueBinding,
    private val action: DistributedPhysicalNativeAction,
    private val purpose: DistributedPhysicalClientPurpose,
    private val storageProfile: LocalPhysicalSpoolStorageProfileV1,
    private val qualification: PhysicalJournalExternalCustodyOwnership,
    private val namespace: OriginalPhysicalNativeNamespace,
    openCatalogue: () -> LocalPhysicalCatalogueOpen,
) {
    private val root = SupervisorJob()
    private val scope = CoroutineScope(root + physicalAcquisitionIoDispatcher)
    private var catalogue: LocalPhysicalAllocationCatalogue? = null
    private val journals = mutableListOf<LocalPhysicalJournal>()
    private var unreturnedNativeOwner = false
    private var owner: DistributedPhysicalClientJournalOwner? = null
    private val closeMutex = Mutex()
    private var closing: CompletableDeferred<LocalPhysicalSpoolClose>? = null
    private val work: Deferred<DistributedPhysicalClientJournalOwner?> = scope.async(start = CoroutineStart.LAZY) {
        acquireOwned(openCatalogue)
    }

    /** Data coherence only. The actual native owner is acquired and checked separately. */
    private fun originalMatches(): Boolean = rpc.scope == binding.scope && rpc.originalDeviceId == binding.deviceId &&
        rpc.hasOriginal(nativeOriginal.sdkOriginal, nativeOriginal.approvedOriginal)

    internal fun start() { work.start() }

    public suspend fun await(): DistributedPhysicalClientJournalOwner? {
        currentCoroutineContext().ensureActive()
        val result = work.await()
        currentCoroutineContext().ensureActive()
        return result.takeIf { originalMatches() && rpc.isCurrent() && !qualification.lifetimeDenied }
    }

    private fun acquireOwned(openCatalogue: () -> LocalPhysicalCatalogueOpen): DistributedPhysicalClientJournalOwner? {
        try {
            check(originalMatches() && rpc.isCurrent() && !qualification.denied &&
                (purpose == DistributedPhysicalClientPurpose.INTERACTIVE || action == DistributedPhysicalNativeAction.REOPEN_EXISTING))
            namespace.prepare()
            unreturnedNativeOwner = true
            val opened = openCatalogue()
            if (opened !is LocalPhysicalCatalogueOpen.Opened) {
                if (opened === LocalPhysicalCatalogueOpen.Busy) unreturnedNativeOwner = false
                return null
            }
            catalogue = opened.catalogue // Own before any further read, comparison or census.
            unreturnedNativeOwner = false
            val master = nativeOriginal.approvedOriginal.masterSdkOriginal.allocation.coordinates
            verifyDistributedClientCatalogue(
                actual = opened.catalogue,
                binding = binding,
                storageProfile = storageProfile,
                originalActorId = originalActorId,
                actorIntentJournalId = actorIntentJournalId,
                masterDeviceId = master.deviceId,
                masterAssignmentId = master.assignmentId,
                enrollOnly = action == DistributedPhysicalNativeAction.ENROLL_ORIGINAL,
                namespace = namespace,
                journals = journals,
                setUnreturnedNativeOwner = { unreturnedNativeOwner = it },
            )
            check(originalMatches() && rpc.isCurrent() && !qualification.denied)
            // Transfer the actual namespace owner too. In particular Windows retains its
            // real protected-DACL directory handles; each actual cipher/native cut rechecks
            // those SAME handles/path identities. No prepared owner is silently discarded.
            val admitted = DistributedPhysicalClientJournalOwner(opened.catalogue, rpc, originalActorId, actorIntentJournalId,
                namespace, purpose, physicalAcquisitionIoDispatcher, physicalAcquisitionIoDispatcher)
            owner = admitted
            // A raw recovery child has no separate successful actor intent owner. Keep
            // its actual allocation-journal loan until this native child certainly closes.
            if (purpose == DistributedPhysicalClientPurpose.INTERACTIVE)
                check(qualification.releaseAfterNativeCleanup())
            return admitted
        } catch (failure: Exception) {
            com.ukkera.pos.database.reportLocalMasterRpcReadFailure(
                com.ukkera.pos.database.LocalMasterRpcReadStage.PHYSICAL_CLIENT_NATIVE_ACQUIRE, failure)
            // The same acquisition retains its attempted namespace, real FDs and unknown IO.
            return null
        }
    }

    public suspend fun close(): LocalPhysicalSpoolClose = withContext(NonCancellable) {
        val (deferred, isCloser) = closeMutex.withLock {
            closing?.let { return@withLock it to false }
            CompletableDeferred<LocalPhysicalSpoolClose>().also { closing = it } to true
        }
        if (isCloser) {
            val outcome = closeDistributedAcquisitionResources(
                work = work,
                root = root,
                closeOwnerProvider = { owner?.let { o -> { o.close() } } },
                unreturnedNativeOwner = { unreturnedNativeOwner },
                journals = journals,
                catalogue = { catalogue },
                namespace = namespace,
                releaseQualification = { qualification.releaseAfterNativeCleanup() },
                onClosed = { DistributedPhysicalClientNativeAcquisitions.release(binding, this@DistributedPhysicalClientNativeAcquisition) },
            )
            deferred.complete(outcome)
        }
        deferred.await()
    }

    override fun toString(): String = "DistributedPhysicalClientNativeAcquisition([REDACTED])"
}

/** Existing-only immutable native evidence, with no method exposing an interactive owner.
 * The actual owner's closed purpose independently rejects begin even inside this module. */
public class DistributedPhysicalRawRecoveryAcquisition internal constructor(
    private val acquisition: DistributedPhysicalClientNativeAcquisition,
    private val rpc: LocalMasterPhysicalRpcClientV1,
) {
    public suspend fun redeliver(): Map<DomainId, com.ukkera.pos.database.LocalMasterPhysicalOriginalRetentionV1>? {
        val native = acquisition.await() ?: return null
        native.denyNewWork()
        return native.redeliverOriginals(rpc)
    }
    public suspend fun close(): LocalPhysicalSpoolClose = acquisition.close()
    override fun toString(): String = "DistributedPhysicalRawRecoveryAcquisition([REDACTED])"
}

/** One process owner per actual fixed original namespace, including partial/unknown acquisition. */
internal object DistributedPhysicalClientNativeAcquisitions {
    private val registry = DistributedPhysicalAcquisitionRegistry<DistributedPhysicalClientNativeAcquisition> { it.start() }
    fun release(binding: LocalPhysicalCatalogueBinding, owner: DistributedPhysicalClientNativeAcquisition) =
        registry.release(binding, owner)
    fun retain(binding: LocalPhysicalCatalogueBinding,
        prepare: () -> DistributedPhysicalClientNativeAcquisition): DistributedPhysicalClientNativeAcquisition? =
        registry.retain(binding, prepare)
}

/** Genuine Master-role catalogue custody; no remote Client-role FD is created or substituted. */
public class DistributedPhysicalMasterNativeAcquisition internal constructor(
    private val original: AndroidOriginalLocalClient,
    private val registeredOwner: LocalPhysicalJournalExecutionOwner,
    public val binding: LocalPhysicalCatalogueBinding,
    private val storageProfile: LocalPhysicalSpoolStorageProfileV1,
    private val enroll: Boolean,
    private val namespace: OriginalPhysicalNativeNamespace,
    openCatalogue: () -> LocalPhysicalCatalogueOpen,
) {
    private val nativeRoot = SupervisorJob()
    private val nativeScope = CoroutineScope(nativeRoot + physicalAcquisitionIoDispatcher)
    private var catalogue: LocalPhysicalAllocationCatalogue? = null
    private val journals = mutableListOf<LocalPhysicalJournal>()
    private var unknownOpen = false
    private var owner: DistributedPhysicalMasterJournalOwner? = null
    private val closeMutex = Mutex()
    private var closing: CompletableDeferred<LocalPhysicalSpoolClose>? = null
    private val work = nativeScope.async(start = CoroutineStart.LAZY) {
        try {
            check(original.physicalEndpoint(registeredOwner) != null && (!enroll || original.permitsFirstEnrollment()))
            namespace.prepare()
            unknownOpen = true
            val opened = openCatalogue()
            if (opened !is LocalPhysicalCatalogueOpen.Opened) {
                if (opened === LocalPhysicalCatalogueOpen.Busy) unknownOpen = false
                return@async null
            }
            catalogue = opened.catalogue
            unknownOpen = false
            val authority = AuthorityIdentity(original.material.coordinates.assignmentId, binding.deviceId,
                original.receipt.core.authorityEpoch)
            verifyDistributedMasterCatalogue(
                actual = opened.catalogue,
                binding = binding,
                storageProfile = storageProfile,
                authority = authority,
                enrollOnly = enroll,
                namespace = namespace,
                journals = journals,
                setUnknownOpen = { unknownOpen = it },
            )
            check(original.physicalEndpoint(registeredOwner) != null && (!enroll || original.permitsFirstEnrollment()))
            DistributedPhysicalMasterJournalOwner(registeredOwner, opened.catalogue, original.material.coordinates.assignmentId,
                namespace, physicalAcquisitionIoDispatcher).also { owner = it }
        } catch (_: Exception) { null }
    }
    internal fun start() { work.start() }
    public suspend fun await(): DistributedPhysicalMasterJournalOwner? {
        currentCoroutineContext().ensureActive()
        return work.await().takeIf { original.physicalEndpoint(registeredOwner) != null }
    }
    public suspend fun close(): LocalPhysicalSpoolClose = withContext(NonCancellable) {
        val (deferred, isCloser) = closeMutex.withLock {
            closing?.let { return@withLock it to false }
            CompletableDeferred<LocalPhysicalSpoolClose>().also { closing = it } to true
        }
        if (isCloser) {
            val result = closeDistributedAcquisitionResources(
                work = work,
                root = nativeRoot,
                closeOwnerProvider = { owner?.let { o -> { o.close() } } },
                unreturnedNativeOwner = { unknownOpen },
                journals = journals,
                catalogue = { catalogue },
                namespace = namespace,
                releaseQualification = null,
                onClosed = { DistributedPhysicalMasterNativeAcquisitions.release(binding, this@DistributedPhysicalMasterNativeAcquisition) },
            )
            deferred.complete(result)
        }
        deferred.await()
    }
    override fun toString(): String = "DistributedPhysicalMasterNativeAcquisition([REDACTED])"
}

internal object DistributedPhysicalMasterNativeAcquisitions {
    private val registry = DistributedPhysicalAcquisitionRegistry<DistributedPhysicalMasterNativeAcquisition> { it.start() }
    fun release(binding: LocalPhysicalCatalogueBinding, actual: DistributedPhysicalMasterNativeAcquisition) =
        registry.release(binding, actual)
    fun retain(binding: LocalPhysicalCatalogueBinding, prepare: () -> DistributedPhysicalMasterNativeAcquisition):
        DistributedPhysicalMasterNativeAcquisition? = registry.retain(binding, prepare)
}
