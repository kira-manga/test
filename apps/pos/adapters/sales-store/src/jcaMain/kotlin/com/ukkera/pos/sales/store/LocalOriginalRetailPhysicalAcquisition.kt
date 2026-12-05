package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.OriginalPhysicalEmployeeEnrollment
import com.ukkera.pos.database.belongsTo
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalEmployeeEnrollmentProfileV1
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import java.security.MessageDigest
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Original physical owner action of the actual same-device original cohost (Android and desktop Master). */
public enum class AndroidOriginalRetailPhysicalAction {
    /** Explicit once-only admission on the actual acknowledged, untouched original C1. */
    ENROLL_ORIGINAL,
    /** Existing protected catalogues/journals only; no missing path or file is created. */
    REOPEN_EXISTING,
}

/**
 * Platform native namespace of ONE original physical acquisition: bounded private provisioning
 * (enrollment) or a complete existing-only hold (reopen) of the fixed catalogue layout, the
 * platform's own currentness checks and the exact native file census of each role directory.
 * It owns any temporary directory handles and their (possibly uncertain) close. Nothing is
 * unlinked, repaired or adopted.
 */
internal interface OriginalPhysicalNativeNamespace : PhysicalJournalNativePreparation {
    fun prepare()
    fun requireCurrent()
    fun requireCensus(owner: LocalPhysicalCatalogueBinding, census: LocalPhysicalCatalogueNativeCensus)
    /** Null keeps the platform's exhaustive path. False means the pinned tip may have moved. */
    fun nextGenerationAbsent(owner: LocalPhysicalCatalogueBinding, tip: Int, limit: Int): Boolean? = null
    fun requireSelectedCensus(
        owner: LocalPhysicalCatalogueBinding,
        census: LocalPhysicalCatalogueNativeCensus,
        generations: Set<Int>,
        tip: Int,
        limit: Int,
    ) { error("physical.original.selected_census") }
}

/** Fixed per-platform profile: catalogue ID derivation domain and the native storage profile. */
internal class OriginalPhysicalRecordingProfile(
    val catalogueIdDomain: String,
    val storageProfile: LocalPhysicalSpoolStorageProfileV1,
)

/**
 * Shared original cohost acquisition used by the Android application and the desktop Master
 * service. Platforms supply only their genuine native namespace and catalogue factory, the
 * catalogue key ID they actually hold, and the exact host-ownership predicate. The original
 * identity, consumed employee history, receipt-bound catalogue IDs, complete existing census,
 * per-journal reopen check and the master/client receipt pairing are identical on every platform.
 */
internal object LocalOriginalRetailPhysicalAcquisition {
    suspend fun acquire(
        original: AndroidOriginalLocalClient,
        backend: LocalOriginalPhysicalJournalBackend,
        enroll: Boolean,
        profile: OriginalPhysicalRecordingProfile,
        keyId: DomainId,
        stillOwned: () -> Boolean,
        namespace: (owners: List<LocalPhysicalCatalogueBinding>, history: List<OriginalPhysicalEmployeeEnrollment>) ->
            OriginalPhysicalNativeNamespace,
        openCatalogue: (owner: LocalPhysicalCatalogueBinding) -> LocalPhysicalCatalogueOpen,
        openShadowDiscoveryIndex: ((LocalPhysicalAllocationCatalogue, LocalPhysicalAllocationCatalogue) ->
            Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad>)? = null,
        preflightDiscoveryIndex: ((LocalPhysicalCatalogueBinding, LocalPhysicalCatalogueBinding) ->
            Pair<LocalPhysicalDiscoveryIndexStore?, LocalPhysicalDiscoveryIndexLoad>)? = null,
        openCatalogueWithSealed: ((LocalPhysicalCatalogueBinding, Map<Int, PayloadDigest>, Int?) -> LocalPhysicalCatalogueOpen)? = null,
    ): Boolean {
        currentCoroutineContext().ensureActive()
        val coordinates = original.material.coordinates
        val master = LocalPhysicalCatalogueBinding(coordinates.scope, coordinates.installationId,
            coordinates.deviceId, originalPhysicalCatalogueId(original, "master", profile.catalogueIdDomain),
            LocalPhysicalSpoolRole.MASTER, keyId)
        val client = LocalPhysicalCatalogueBinding(coordinates.scope, coordinates.installationId,
            coordinates.deviceId, originalPhysicalCatalogueId(original, "client", profile.catalogueIdDomain),
            LocalPhysicalSpoolRole.CLIENT, keyId)
        val identity = OriginalAndroidPhysicalOwnerIdentity(master, client,
            AuthorityIdentity(coordinates.assignmentId, coordinates.deviceId, original.receipt.core.authorityEpoch),
            coordinates.firstActorId, original.receipt.digest, original)
        val history = when (val consumed = original.originalConsumedPhysicalEmployees()) {
            is LocalCompanyAuthorityResult.Value -> consumed.value
            // Preserve the exact founding path. Missing actual history cannot census an
            // employee allocation or qualify an employee; no account/SDK/row fallback exists.
            is LocalCompanyAuthorityResult.Unavailable -> emptyList()
        }
        if (history.size > LocalEmployeeEnrollmentProfileV1.MAXIMUM_ACTIONS ||
            history.map { it.actorId }.distinct().size != history.size ||
            history.map { it.originalActionId }.distinct().size != history.size ||
            !history.all { it.belongsTo(original) }) return false

        // Held internal opt-in ONLY: Phase-1 O(1) monotonic pin + A/B root preflight and live
        // settled-ancestry verification OUTSIDE backend mutex before opening/verifying catalogues.
        // Any refusal or mismatch closes the preflight store and falls back cleanly to exhaustive reopen.
        var preflightStore: LocalPhysicalDiscoveryIndexStore? = null
        var preflightTransferred = false
        var preflightAncestryVerified = false
        var preflightCloseUncertain = false
        if (!enroll && backend.authoritativeArchiveReopenOptIn &&
            preflightDiscoveryIndex != null && openCatalogueWithSealed != null && stillOwned()) {
            val (openedStore, openedLoad) = try {
                preflightDiscoveryIndex(master, client)
            } catch (_: Exception) {
                null to LocalPhysicalDiscoveryIndexLoad.Unmatched.uncertainClose(
                    LocalPhysicalDiscoveryRefusalReason.IO_OR_LOCK_UNAVAILABLE)
            }
            if (openedStore == null) {
                if ((openedLoad as? LocalPhysicalDiscoveryIndexLoad.Unmatched)?.cleanupUncertain == true) {
                    backend.markUnreturnedDiscoveryOwner()
                    return false
                }
            } else {
                if (openedStore.needsAncestryVerification) {
                    val query = openedStore.buildAncestryQuery()
                    val verification = if (query != null) {
                        try {
                            original.verifySettledOriginalAncestry(query)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            if (closeDiscoveryStore(openedStore) != LocalPhysicalSpoolClose.CLOSED) {
                                withContext(NonCancellable) { backend.retainUncertainDiscoveryIndex(openedStore) }
                            }
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    } else null
                    val applied = if (verification != null) {
                        openedStore.applyAncestryVerification(verification, original)
                    } else null
                    if (applied is LocalPhysicalDiscoveryIndexLoad.Loaded && !openedStore.needsAncestryVerification && !openedStore.isUncertain) {
                        preflightStore = openedStore
                        preflightAncestryVerified = true
                    } else if (closeDiscoveryStore(openedStore) != LocalPhysicalSpoolClose.CLOSED) {
                        backend.retainUncertainDiscoveryIndex(openedStore)
                        return false
                    }
                } else if (openedLoad is LocalPhysicalDiscoveryIndexLoad.Loaded && !openedStore.isUncertain) {
                    preflightStore = openedStore
                    preflightAncestryVerified = true
                } else if (closeDiscoveryStore(openedStore) != LocalPhysicalSpoolClose.CLOSED) {
                    backend.retainUncertainDiscoveryIndex(openedStore)
                    return false
                }
            }
        }

        val enrolled = try {
            backend.installOriginalAndroidOwners(identity, history) { attempt ->
                if (!stillOwned() || (enroll && !original.permitsFirstEnrollment())) return@installOriginalAndroidOwners false
                val owners = listOf(master, client)
                val prepared = namespace(owners, history)
                // Capture the preparation owner before its first mkdir/open/fsync. The same gate
                // mutex serializes master close, including cleanup of partial native acquisition.
                attempt.nativePreparation = prepared
                prepared.prepare()
                val preflight = preflightStore?.takeIf { preflightAncestryVerified && !it.isUncertain }
                val sealedDescriptors = preflight?.preflightSealedGenerationDescriptors()
                val cut = preflight?.root
                val masterTail = if (cut != null && !sealedDescriptors.isNullOrEmpty()) {
                    readCatalogueTail(prepared, master, cut.watermark.masterMaxGeneration,
                        allowSuccessor = cut.pendingAppend?.let { it.masterVacantFrame == null } == true)
                } else null
                val clientTail = if (cut != null && !sealedDescriptors.isNullOrEmpty()) {
                    readCatalogueTail(prepared, client, cut.watermark.clientMaxGeneration,
                        allowSuccessor = cut.pendingAppend?.let { it.clientVacantFrame == null } == true)
                } else null
                val directTail = masterTail?.maximum != null && clientTail?.maximum != null
                val activePreflight = preflight?.takeIf {
                    sealedDescriptors != null && masterTail?.matched != false && clientTail?.matched != false
                }
                if (preflight != null && activePreflight == null) {
                    if (closeDiscoveryStore(preflight) != LocalPhysicalSpoolClose.CLOSED) {
                        attempt.discoveryIndex = preflight
                        preflightTransferred = true
                        return@installOriginalAndroidOwners false
                    }
                    preflightStore = null
                    attempt.discoveryIndexLoad = LocalPhysicalDiscoveryIndexLoad.Unmatched(
                        if (sealedDescriptors == null) LocalPhysicalDiscoveryRefusalReason.PIN_MISMATCH
                        else LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
                }
                val sealedToDefer = if (activePreflight != null && sealedDescriptors != null) {
                    val candidateRoot = activePreflight.root
                    val activeReferenced = candidateRoot.activeEntries.flatMap {
                        listOf(it.masterGeneration, it.clientGeneration)
                    }.toSet()
                    sealedDescriptors.filterKeys { it !in activeReferenced }
                } else emptyMap()

                attempt.unreturnedNativeOwner = true
                val first = if (sealedToDefer.isNotEmpty() && openCatalogueWithSealed != null) {
                    openCatalogueWithSealed(master, sealedToDefer.mapValues { it.value.masterGenerationRootDigest },
                        masterTail?.maximum?.takeIf { directTail })
                } else openCatalogue(master)
                if (first !is LocalPhysicalCatalogueOpen.Opened) {
                    if (first === LocalPhysicalCatalogueOpen.Busy) attempt.unreturnedNativeOwner = false
                    return@installOriginalAndroidOwners false
                }
                attempt.master = first.catalogue
                // The master is now captured; reserve this same uncertainty slot for the client.
                attempt.unreturnedNativeOwner = true
                val second = if (sealedToDefer.isNotEmpty() && openCatalogueWithSealed != null) {
                    openCatalogueWithSealed(client, sealedToDefer.mapValues { it.value.clientGenerationRootDigest },
                        clientTail?.maximum?.takeIf { directTail })
                } else openCatalogue(client)
                if (second !is LocalPhysicalCatalogueOpen.Opened) {
                    if (second === LocalPhysicalCatalogueOpen.Busy) attempt.unreturnedNativeOwner = false
                    return@installOriginalAndroidOwners false
                }
                attempt.client = second.catalogue
                attempt.unreturnedNativeOwner = false
                val verifier = OriginalPhysicalCatalogueVerifier(original, owners, history, enroll, profile, prepared)

                var usedAuthoritativeFastPath = false
                if (activePreflight != null) {
                    val (mMax, mTip) = first.catalogue.catalogueWatermark()
                    val (cMax, cTip) = second.catalogue.catalogueWatermark()
                    val actualWatermark = LocalPhysicalDiscoveryCatalogueWatermark(
                        masterMaxGeneration = mMax,
                        masterTipRootDigest = mTip,
                        clientMaxGeneration = cMax,
                        clientTipRootDigest = cTip,
                        masterTipEntriesDigest = first.catalogue.catalogueTipEntriesDigest(),
                        clientTipEntriesDigest = second.catalogue.catalogueTipEntriesDigest(),
                    )
                    val before = activePreflight.root
                    val pending = before.pendingAppend
                    val recovered = if (pending != null) readPairedAppend(before, pending, actualWatermark,
                        first.catalogue, second.catalogue) else null
                    val confirmed = when {
                        pending == null -> activePreflight.confirmCatalogueWatermark(actualWatermark)
                        recovered != null -> null
                        else -> LocalPhysicalDiscoveryIndexLoad.Unmatched(LocalPhysicalDiscoveryRefusalReason.CATALOGUE_WATERMARK_MISMATCH)
                    }
                    val verifiedRoot = recovered?.root ?: if (confirmed is LocalPhysicalDiscoveryIndexLoad.Loaded)
                        activePreflight.verifiedRootOrNull() else null
                    if (verifiedRoot != null) {
                        val masterReceipts = verifier.verifyAuthoritativeActive(first.catalogue, verifiedRoot, isMaster = true,
                            attempt = attempt, directTail = directTail && sealedToDefer.isNotEmpty(),
                            allocatedOnly = recovered?.partialMaster ?: recovered?.entry?.masterAllocationId)
                        val clientReceipts = verifier.verifyAuthoritativeActive(second.catalogue, verifiedRoot, isMaster = false,
                            attempt = attempt, directTail = directTail && sealedToDefer.isNotEmpty(),
                            allocatedOnly = recovered?.entry?.clientAllocationId)
                        val partial = recovered?.partialMaster
                        requireMatchingOriginalPhysicalReceipts(masterReceipts.filterNot { it.binding.allocationId == partial }, clientReceipts)
                        val admitted = when {
                            recovered == null -> confirmed
                            partial != null -> activePreflight.retainRecoveredMasterAppend(
                                before, actualWatermark, recovered.partialClientEmptySlot0Frame)
                            else -> activePreflight.finishRecoveredAppend(before, actualWatermark, recovered.entry)
                        }
                        check(admitted is LocalPhysicalDiscoveryIndexLoad.Loaded && admitted.root == verifiedRoot)
                        first.catalogue.confirmDeferredArchiveLeaseCut(sealedToDefer.mapValues { it.value.masterGenerationRootDigest })
                        second.catalogue.confirmDeferredArchiveLeaseCut(sealedToDefer.mapValues { it.value.clientGenerationRootDigest })
                        attempt.discoveryIndex = activePreflight
                        attempt.discoveryIndexLoad = admitted
                        preflightTransferred = true
                        usedAuthoritativeFastPath = true
                    } else {
                        // Watermark mismatch or uncertainty: close the preflight store cleanly
                        // before falling back to exhaustive verification; if close is HELD, retain
                        // the tracked store on attempt and abort so service close stays HELD.
                        if (closeDiscoveryStore(activePreflight) != LocalPhysicalSpoolClose.CLOSED) {
                            attempt.discoveryIndex = activePreflight
                            preflightTransferred = true
                            return@installOriginalAndroidOwners false
                        }
                        preflightStore = null
                        check(first.catalogue.materializeAllDeferredGenerations() &&
                            second.catalogue.materializeAllDeferredGenerations()) { "physical.original.materialize" }
                        attempt.discoveryIndexLoad = confirmed
                    }
                }
                if (!usedAuthoritativeFastPath) {
                    val masterReceipts = verifier.verify(first.catalogue, attempt)
                    val clientReceipts = verifier.verify(second.catalogue, attempt)
                    requireMatchingOriginalPhysicalReceipts(masterReceipts, clientReceipts)
                    if (openShadowDiscoveryIndex != null && attempt.discoveryIndexLoad == null) {
                        val (shadowStore, shadowLoad) = openShadowDiscoveryIndex(first.catalogue, second.catalogue)
                        attempt.discoveryIndex = shadowStore
                        attempt.discoveryIndexLoad = shadowLoad
                        if (shadowStore == null &&
                            (shadowLoad as? LocalPhysicalDiscoveryIndexLoad.Unmatched)?.cleanupUncertain == true) {
                            attempt.unreturnedNativeOwner = true
                            return@installOriginalAndroidOwners false
                        }
                    }
                }
                if (!stillOwned() || (enroll && !original.permitsFirstEnrollment())) return@installOriginalAndroidOwners false
                if (prepared.close() != LocalPhysicalSpoolClose.CLOSED) return@installOriginalAndroidOwners false
                attempt.nativePreparation = null
                true
            }
        } finally {
            if (!preflightTransferred) {
                preflightStore?.let { store ->
                    if (closeDiscoveryStore(store) != LocalPhysicalSpoolClose.CLOSED) {
                        preflightCloseUncertain = true
                        withContext(NonCancellable) { backend.retainUncertainDiscoveryIndex(store) }
                    }
                }
            }
        }
        currentCoroutineContext().ensureActive()
        if (enrolled && !preflightCloseUncertain && openShadowDiscoveryIndex != null && !preflightTransferred && stillOwned()) {
            // Outside backend mutex and nativePreparation: verify persisted settled entries
            // against the live native history owner's current settled checkpoint state tree.
            backend.verifyShadowDiscoveryAncestry(original) { query ->
                original.verifySettledOriginalAncestry(query)
            }
        }
        return enrolled && !preflightCloseUncertain && stillOwned() && history.all { it.belongsTo(original) }
    }

    private fun closeDiscoveryStore(store: LocalPhysicalDiscoveryIndexStore): LocalPhysicalSpoolClose =
        try { store.close() } catch (_: Exception) { LocalPhysicalSpoolClose.HELD }

    /** Receipt-bound fixed identities, never fresh random IDs chosen after a failed open. */
    fun originalPhysicalCatalogueId(original: AndroidOriginalLocalClient, role: String, domain: String): DomainId {
        val coordinates = original.material.coordinates
        val body = listOf(domain,
            coordinates.scope.organizationId.value, coordinates.scope.companyId.value, coordinates.scope.branchId.value,
            coordinates.deviceId.value, coordinates.installationId.value, coordinates.storageKeyId.value,
            coordinates.firstActorId.value, original.receipt.core.originalRequestId.value, original.receipt.digest.value, role)
            .joinToString("\n").encodeToByteArray(throwOnInvalidSequence = true)
        return try {
            val hash = MessageDigest.getInstance("SHA-256").digest(body)
            try {
                val hex = buildString(32) {
                    for (index in 0 until 16) {
                        val value = hash[index].toInt() and 255
                        append("0123456789abcdef"[value ushr 4]); append("0123456789abcdef"[value and 15])
                    }
                }
                DomainId("${hex.take(8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-${hex.substring(16, 20)}-${hex.substring(20)}")
            } finally { hash.fill(0) }
        } finally { body.fill(0) }
    }

    private class ObservedPendingAppend(
        val root: LocalPhysicalDiscoveryRootV1,
        val entry: LocalPhysicalDiscoveryActiveEntry?,
        val partialMaster: DomainId? = null,
        val partialClientEmptySlot0Frame: PayloadDigest? = null,
    )

    private data class ObservedCatalogueTail(val maximum: Int?, val matched: Boolean)

    private fun readCatalogueTail(
        namespace: OriginalPhysicalNativeNamespace,
        owner: LocalPhysicalCatalogueBinding,
        parent: Int,
        allowSuccessor: Boolean,
    ): ObservedCatalogueTail {
        val limit = LocalPhysicalJournalFormatV2.MAX_CATALOGUE_GENERATIONS
        return when (namespace.nextGenerationAbsent(owner, parent, limit)) {
            null -> ObservedCatalogueTail(null, true)
            true -> ObservedCatalogueTail(parent, true)
            false -> if (allowSuccessor && parent + 1 < limit &&
                namespace.nextGenerationAbsent(owner, parent + 1, limit) == true)
                ObservedCatalogueTail(parent + 1, true) else ObservedCatalogueTail(null, false)
        }
    }

    private fun readPairedAppend(
        before: LocalPhysicalDiscoveryRootV1,
        pending: LocalPhysicalDiscoveryPendingAppendV1,
        actual: LocalPhysicalDiscoveryCatalogueWatermark,
        master: LocalPhysicalAllocationCatalogue,
        client: LocalPhysicalAllocationCatalogue,
    ): ObservedPendingAppend? {
        val watermark = before.watermark
        val partial = pending.partialClientSuccessor
        val mVacancy = pending.masterVacantFrame?.let { pending.masterSlot to it }
        val cVacancy = pending.clientVacantFrame?.let { pending.clientSlot to it }
        val masterReceipt = master.readPendingAppend(LocalPhysicalCatalogueAppendPlan(master.binding, pending.masterAllocationId,
            watermark.masterMaxGeneration, watermark.masterTipRootDigest, watermark.masterTipEntriesDigest, mVacancy))
        if (partial != null && (actual.clientMaxGeneration != watermark.clientMaxGeneration + 1 ||
                actual.clientTipRootDigest != partial.clientTipRootDigest)) return null
        val clientReceipt = if (partial != null) {
            client.readPendingAppend(LocalPhysicalCatalogueAppendPlan(client.binding, pending.clientAllocationId,
                watermark.clientMaxGeneration + 1, partial.clientTipRootDigest, partial.clientTipEntriesDigest,
                0 to partial.clientSlot0VacantFrame))
        } else {
            client.readPendingAppend(LocalPhysicalCatalogueAppendPlan(client.binding, pending.clientAllocationId,
                watermark.clientMaxGeneration, watermark.clientTipRootDigest, watermark.clientTipEntriesDigest, cVacancy))
        }
        // The Client catalogue is opened for allocation only after the Master receipt lands.
        // Once a partial Client-empty successor cut was durably pinned, Master already landed and
        // pending may never be cleared as absent.
        if (masterReceipt == null && (partial != null || clientReceipt != null ||
                actual.clientMaxGeneration != watermark.clientMaxGeneration)) return null
        if (masterReceipt != null) {
            val requirement = masterReceipt.binding.requirement
            check(requirement.intentOperationId == pending.intentOperationId &&
                retailJournalDigestV3(requirement.canonicalBytes) == pending.requirementDigest)
            if (partial != null && (actual.masterTipRootDigest != partial.masterTipRootDigest ||
                    actual.masterTipEntriesDigest != partial.masterTipEntriesDigest)) return null
            if (clientReceipt == null) {
                if (partial != null) {
                    if (actual != pending.observedPartialWatermark(watermark)) return null
                    return ObservedPendingAppend(before, null, pending.masterAllocationId)
                }
                if (actual.clientMaxGeneration == watermark.clientMaxGeneration) {
                    return ObservedPendingAppend(before, null, pending.masterAllocationId)
                }
                if (pending.clientVacantFrame == null && actual.clientMaxGeneration == watermark.clientMaxGeneration + 1) {
                    val slot0Frame = client.emptySuccessorSlot0VacantFrame(
                        watermark.clientMaxGeneration, watermark.clientTipRootDigest, watermark.clientTipEntriesDigest)
                        ?: return null
                    val rebased = pending.withPartialClientSuccessor(
                        LocalPhysicalDiscoveryPartialClientSuccessorV1(
                            masterTipRootDigest = actual.masterTipRootDigest,
                            masterTipEntriesDigest = actual.masterTipEntriesDigest,
                            clientTipRootDigest = actual.clientTipRootDigest,
                            clientTipEntriesDigest = actual.clientTipEntriesDigest,
                            clientSlot0VacantFrame = slot0Frame,
                        ),
                    )
                    return ObservedPendingAppend(
                        before.withTransition(indexGeneration = before.indexGeneration + 1L, pendingAppend = rebased),
                        null, pending.masterAllocationId, slot0Frame,
                    )
                }
                return null
            }
        }
        val entry = if (masterReceipt != null && clientReceipt != null) {
            requireMatchingOriginalPhysicalReceipts(listOf(masterReceipt), listOf(clientReceipt))
            LocalPhysicalDiscoveryActiveEntry(
                clientAllocationId = pending.clientAllocationId,
                masterAllocationId = pending.masterAllocationId,
                masterGeneration = actual.masterMaxGeneration,
                clientGeneration = actual.clientMaxGeneration,
                masterSlotIndex = pending.masterSlot,
                clientSlotIndex = pending.clientSlot,
                requirementDigest = pending.requirementDigest,
                state = LocalPhysicalDiscoveryActiveState.ALLOCATED_PRE_START,
                allocationKind = pending.kind,
            )
        } else null
        val entries = if (entry == null) before.activeEntries else
            (before.activeEntries + entry).sortedBy { it.clientAllocationId.value }
        return ObservedPendingAppend(before.withTransition(
            indexGeneration = before.indexGeneration + 1L,
            watermark = actual,
            activeEntries = entries,
            pendingAppend = null,
        ), entry)
    }

    private fun requireMatchingOriginalPhysicalReceipts(master: List<LocalPhysicalJournalReceipt>,
        client: List<LocalPhysicalJournalReceipt>) {
        val left = master.associateBy { it.binding.requirement.masterAllocationId }
        val right = client.associateBy { it.binding.requirement.masterAllocationId }
        check(left.size == master.size && right.size == client.size && left.keys == right.keys)
        for ((id, receipt) in left) {
            val paired = checkNotNull(right[id])
            check(receipt.binding.requirement.canonicalBytes == paired.binding.requirement.canonicalBytes &&
                receipt.binding.allocationId != paired.binding.allocationId &&
                receipt.nativeIdentity.fileIdentity != paired.nativeIdentity.fileIdentity &&
                receipt.nativeIdentity.directoryIdentity != paired.nativeIdentity.directoryIdentity)
        }
    }
}

/** Complete existing-only verification of one opened original catalogue. */
private class OriginalPhysicalCatalogueVerifier(
    private val original: AndroidOriginalLocalClient,
    private val owners: List<LocalPhysicalCatalogueBinding>,
    private val employees: List<OriginalPhysicalEmployeeEnrollment>,
    private val enroll: Boolean,
    private val profile: OriginalPhysicalRecordingProfile,
    private val namespace: OriginalPhysicalNativeNamespace,
) {
    /** Selectors come from the authenticated catalogue; filesystem bytes never supply a receipt. */
    fun verify(catalogue: LocalPhysicalAllocationCatalogue,
        attempt: PhysicalJournalGateOwnerAttempt): List<LocalPhysicalJournalReceipt> {
        namespace.requireCurrent()
        check(catalogue.binding in owners && catalogue.storageProfile == profile.storageProfile)
        val selectors = catalogue.retainedAllocationSelectors() ?: error("physical.original.catalogue")
        check(selectors.size <= LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES *
            catalogue.maxGenerations && selectors.distinct().size == selectors.size)
        val authority = AuthorityIdentity(original.material.coordinates.assignmentId,
            original.peer.deviceId, original.receipt.core.authorityEpoch)
        val receipts = ArrayList<LocalPhysicalJournalReceipt>(selectors.size)
        for (id in selectors) {
            namespace.requireCurrent()
            val receipt = catalogue.readExpectedReceipt(id) ?: error("physical.original.catalogue_receipt")
            val requirement = receipt.binding.requirement
            val foundingActor = requirement.originalActorId == original.material.coordinates.firstActorId
            val employee = if (foundingActor) null else employees.singleOrNull { witness ->
                witness.actorId == requirement.originalActorId && witness.belongsTo(original) &&
                    witness.authority == authority &&
                    witness.receiptDigest == original.receipt.digest && witness.firstActorId == original.material.coordinates.firstActorId &&
                    witness.installationId == catalogue.binding.installationId && witness.scope == requirement.scope &&
                    witness.deviceId == requirement.clientDeviceId
            }
            check(receipt.binding.owner == catalogue.binding && (foundingActor || employee != null) &&
                requirement.scope == original.peer.scope && requirement.masterDeviceId == original.peer.deviceId &&
                requirement.clientDeviceId == original.peer.deviceId &&
                requirement.masterStorageProfile == catalogue.storageProfile && requirement.clientStorageProfile == catalogue.storageProfile)
            val domain = localPhysicalDomainOwners(requirement)
            check((domain.domain === LocalRetailPaymentJournalDomain || domain.domain === LocalRetailRefundJournalDomain ||
                    domain.domain === LocalFoodCashJournalDomain || domain.domain === LocalFoodRefundCashJournalDomain ||
                    domain.domain === LocalSupplierCashJournalDomain) &&
                domain.authority == authority &&
                domain.master == owners.single { it.role == LocalPhysicalSpoolRole.MASTER } &&
                domain.client == owners.single { it.role == LocalPhysicalSpoolRole.CLIENT })
            attempt.unreturnedNativeOwner = true
            val opened = catalogue.openExisting(id, domain.domain)
            if (opened !is LocalPhysicalJournalOpen.Opened) {
                if (opened !== LocalPhysicalJournalOpen.Held) attempt.unreturnedNativeOwner = false
                error("physical.original.journal")
            }
            attempt.journals.add(opened.journal)
            attempt.unreturnedNativeOwner = false
            val snapshot = (opened.journal.readOriginal() as? LocalPhysicalOriginalRead.Read)?.snapshot
                ?: error("physical.original.journal_origin")
            check(opened.journal.receipt.sourceCommitment == receipt.sourceCommitment && snapshot.receipt.sourceCommitment == receipt.sourceCommitment)
            // A readable ALLOCATED/Started cell without an observation is still exactly that
            // retained state. It never becomes NOT_PAID, unused return rights or another instruction.
            check(opened.journal.close() == LocalPhysicalSpoolClose.CLOSED) { "physical.original.journal_close" }
            check(attempt.journals.remove(opened.journal))
            receipts.add(receipt)
        }
        check(receipts.size == selectors.size)
        namespace.requireCensus(catalogue.binding, catalogue.nativeFileCensus())
        if (enroll) check(receipts.isEmpty())
        namespace.requireCurrent()
        return receipts
    }

    /**
     * Authoritative O(active + unresolved) verification invoked ONLY after monotonic parity pin,
     * live provider-issued settled ancestry proof, and exact master+client catalogue watermarks
     * have all matched. Verifies EVERY entry in [verifiedRoot.activeEntries] plus any allocation
     * in opened unsealed generations not explicitly proven in [verifiedRoot.recentSettled], AND
     * still runs full directory census over every slot directory (including sealed generations).
     */
    fun verifyAuthoritativeActive(
        catalogue: LocalPhysicalAllocationCatalogue,
        verifiedRoot: LocalPhysicalDiscoveryRootV1,
        isMaster: Boolean,
        attempt: PhysicalJournalGateOwnerAttempt,
        directTail: Boolean,
        allocatedOnly: DomainId? = null,
    ): List<LocalPhysicalJournalReceipt> {
        namespace.requireCurrent()
        check(catalogue.binding in owners && catalogue.storageProfile == profile.storageProfile)
        val provenSettledIds = verifiedRoot.recentSettled.map {
            if (isMaster) it.identity.masterSource.allocationId else it.identity.clientSource.allocationId
        }.toSet()
        val activeIds = verifiedRoot.activeEntries.map {
            if (isMaster) it.masterAllocationId else it.clientAllocationId
        }
        val openedSelectors = catalogue.openedUnsealedAllocationSelectors(verifiedRoot)
        val selectors = LinkedHashSet<DomainId>(activeIds.size + 16).apply {
            addAll(activeIds)
            for (id in openedSelectors) {
                if (id !in provenSettledIds) add(id)
            }
        }.toList()
        check(allocatedOnly == null || allocatedOnly in selectors)
        val authority = AuthorityIdentity(original.material.coordinates.assignmentId,
            original.peer.deviceId, original.receipt.core.authorityEpoch)
        val receipts = ArrayList<LocalPhysicalJournalReceipt>(selectors.size)
        for (id in selectors) {
            namespace.requireCurrent()
            val receipt = catalogue.readExpectedReceipt(id) ?: error("physical.original.catalogue_receipt")
            val requirement = receipt.binding.requirement
            val foundingActor = requirement.originalActorId == original.material.coordinates.firstActorId
            val employee = if (foundingActor) null else employees.singleOrNull { witness ->
                witness.actorId == requirement.originalActorId && witness.belongsTo(original) &&
                    witness.authority == authority &&
                    witness.receiptDigest == original.receipt.digest && witness.firstActorId == original.material.coordinates.firstActorId &&
                    witness.installationId == catalogue.binding.installationId && witness.scope == requirement.scope &&
                    witness.deviceId == requirement.clientDeviceId
            }
            check(receipt.binding.owner == catalogue.binding && (foundingActor || employee != null) &&
                requirement.scope == original.peer.scope && requirement.masterDeviceId == original.peer.deviceId &&
                requirement.clientDeviceId == original.peer.deviceId &&
                requirement.masterStorageProfile == catalogue.storageProfile && requirement.clientStorageProfile == catalogue.storageProfile)
            val domain = localPhysicalDomainOwners(requirement)
            check((domain.domain === LocalRetailPaymentJournalDomain || domain.domain === LocalRetailRefundJournalDomain ||
                    domain.domain === LocalFoodCashJournalDomain || domain.domain === LocalFoodRefundCashJournalDomain ||
                    domain.domain === LocalSupplierCashJournalDomain) &&
                domain.authority == authority &&
                domain.master == owners.single { it.role == LocalPhysicalSpoolRole.MASTER } &&
                domain.client == owners.single { it.role == LocalPhysicalSpoolRole.CLIENT })
            attempt.unreturnedNativeOwner = true
            val opened = catalogue.openExisting(id, domain.domain)
            if (opened !is LocalPhysicalJournalOpen.Opened) {
                if (opened !== LocalPhysicalJournalOpen.Held) attempt.unreturnedNativeOwner = false
                error("physical.original.journal")
            }
            attempt.journals.add(opened.journal)
            attempt.unreturnedNativeOwner = false
            val snapshot = (opened.journal.readOriginal() as? LocalPhysicalOriginalRead.Read)?.snapshot
                ?: error("physical.original.journal_origin")
            check(opened.journal.receipt.sourceCommitment == receipt.sourceCommitment && snapshot.receipt.sourceCommitment == receipt.sourceCommitment)
            if (id == allocatedOnly) {
                check(snapshot.state == LocalPhysicalJournalState.ALLOCATED)
                val resolution = opened.journal.readResolution()
                check(resolution is LocalPhysicalResolutionRead.Read && resolution.resolution == null)
            }
            check(opened.journal.close() == LocalPhysicalSpoolClose.CLOSED) { "physical.original.journal_close" }
            check(attempt.journals.remove(opened.journal))
            receipts.add(receipt)
        }
        check(receipts.size == selectors.size)
        if (directTail) {
            val (census, generations) = catalogue.selectedNativeFileCensus()
            namespace.requireSelectedCensus(catalogue.binding, census, generations, catalogue.catalogueWatermark().first,
                catalogue.maxGenerations)
        } else namespace.requireCensus(catalogue.binding, catalogue.nativeFileCensus())
        if (enroll) check(receipts.isEmpty())
        namespace.requireCurrent()
        return receipts
    }
}
