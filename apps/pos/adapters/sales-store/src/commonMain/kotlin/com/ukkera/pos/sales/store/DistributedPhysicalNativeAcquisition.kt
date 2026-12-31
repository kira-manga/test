package com.ukkera.pos.sales.store

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job

/** The selection is explicit. Existing-only reopening never creates a missing key or file. */
public enum class DistributedPhysicalNativeAction { ENROLL_ORIGINAL, REOPEN_EXISTING }

/** Shared close lifecycle for partial/complete distributed physical acquisitions. */
internal suspend fun closeDistributedAcquisitionResources(
    work: Deferred<*>,
    root: Job,
    closeOwnerProvider: () -> (suspend () -> LocalPhysicalSpoolClose)?,
    unreturnedNativeOwner: () -> Boolean,
    journals: List<LocalPhysicalJournal>,
    catalogue: () -> LocalPhysicalAllocationCatalogue?,
    namespace: OriginalPhysicalNativeNamespace,
    releaseQualification: (() -> Boolean)? = null,
    onClosed: () -> Unit,
): LocalPhysicalSpoolClose {
    val outcome = try {
        work.start()
        work.join()
        val closeOwner = closeOwnerProvider()
        if (closeOwner != null) {
            val closed = closeOwner()
            val qualificationReleased = releaseQualification == null || releaseQualification()
            if (closed == LocalPhysicalSpoolClose.CLOSED && qualificationReleased)
                LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD
        } else {
            var complete = !unreturnedNativeOwner()
            for (journal in journals) {
                if (journal.close() != LocalPhysicalSpoolClose.CLOSED) complete = false
            }
            // Always close catalogue and namespace unconditionally to avoid leaking FDs/locks;
            // only gate custody-qualification release on full clean close.
            if (catalogue()?.close() == LocalPhysicalSpoolClose.HELD) complete = false
            if (namespace.close() != LocalPhysicalSpoolClose.CLOSED) complete = false
            if (complete && releaseQualification != null && !releaseQualification()) complete = false
            if (complete) LocalPhysicalSpoolClose.CLOSED else LocalPhysicalSpoolClose.HELD
        }
    } catch (_: Exception) {
        LocalPhysicalSpoolClose.HELD
    }
    if (outcome == LocalPhysicalSpoolClose.CLOSED) {
        root.cancel()
        onClosed()
    }
    return outcome
}

/** One process owner per actual fixed original namespace, including partial/unknown acquisition. */
internal class DistributedPhysicalAcquisitionRegistry<T : Any>(
    private val start: (T) -> Unit,
) {
    private val lock = createPhysicalSyncLock()
    private val attempts = HashMap<LocalPhysicalCatalogueBinding, T>()

    fun release(binding: LocalPhysicalCatalogueBinding, owner: T) {
        lock.withLock {
            if (attempts[binding] === owner) attempts.remove(binding)
        }
    }

    fun retain(binding: LocalPhysicalCatalogueBinding, prepare: () -> T): T? = lock.withLock {
        // Do not adopt a previous failed/unknown attempt or silently select a new disposition.
        if (attempts.containsKey(binding) || attempts.size >= 128) return@withLock null
        prepare().also { attempts[binding] = it; start(it) }
    }
}

internal fun distributedPhysicalId(originalCommitment: String, actor: DomainId, journal: DomainId,
    domain: String, role: String): DomainId {
    val input = listOf("ukkera.distributed-physical-native-id/v1", originalCommitment, actor.value, journal.value, domain, role)
        .joinToString("\n").encodeToByteArray(throwOnInvalidSequence = true)
    val digest = try { sha256(input).value } finally { input.fill(0) }
    return DomainId("${digest.take(8)}-${digest.substring(8, 12)}-${digest.substring(12, 16)}-${digest.substring(16, 20)}-${digest.substring(20, 32)}")
}

/** Shared client-catalogue receipt and per-journal verification (hoists namespace currentness outside loop). */
internal fun verifyDistributedClientCatalogue(
    actual: LocalPhysicalAllocationCatalogue,
    binding: LocalPhysicalCatalogueBinding,
    storageProfile: LocalPhysicalSpoolStorageProfileV1,
    originalActorId: DomainId,
    actorIntentJournalId: DomainId,
    masterDeviceId: DomainId,
    masterAssignmentId: DomainId,
    enrollOnly: Boolean,
    namespace: OriginalPhysicalNativeNamespace,
    journals: MutableList<LocalPhysicalJournal>,
    setUnreturnedNativeOwner: (Boolean) -> Unit,
) {
    check(actual.binding == binding && actual.storageProfile == storageProfile)
    val ids = actual.retainedAllocationSelectors() ?: error("physical.remote.catalogue")
    check(ids.size <= LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES * LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS &&
        ids.distinct().size == ids.size)
    namespace.requireCurrent()
    for (id in ids) {
        val receipt = actual.readExpectedReceipt(id) ?: error("physical.remote.receipt")
        val requirement = receipt.binding.requirement
        val domain = localPhysicalDomainOwners(requirement)
        val foreign = LocalPhysicalForeignResolutionDomain.fromRequirement(requirement)
        val refs = foreign?.references(requirement)
        check(receipt.binding.owner == binding && domain.client == binding && requirement.scope == binding.scope &&
            (if (refs != null) refs.resolverActorId == originalActorId && refs.resolverIntentJournalId == actorIntentJournalId
                else requirement.originalActorId == originalActorId) && requirement.clientDeviceId == binding.deviceId &&
            requirement.clientStorageProfile == storageProfile && requirement.masterDeviceId == masterDeviceId &&
            domain.authority.deviceId == masterDeviceId && domain.authority.assignmentId == masterAssignmentId)
        setUnreturnedNativeOwner(true)
        val existing = actual.openExisting(id, domain.domain)
        if (existing !is LocalPhysicalJournalOpen.Opened) {
            if (existing !== LocalPhysicalJournalOpen.Held) setUnreturnedNativeOwner(false)
            error("physical.remote.journal")
        }
        journals.add(existing.journal)
        setUnreturnedNativeOwner(false)
        check(existing.journal.receipt.sourceCommitment == receipt.sourceCommitment)
        if (foreign != null) {
            check(existing.journal.readForeignResolution() is LocalForeignResolutionRead.Read)
        } else {
            val snapshot = (existing.journal.readOriginal() as? LocalPhysicalOriginalRead.Read)?.snapshot
                ?: error("physical.remote.original")
            check(snapshot.receipt.sourceCommitment == receipt.sourceCommitment)
        }
        check(existing.journal.close() == LocalPhysicalSpoolClose.CLOSED)
        check(journals.remove(existing.journal))
    }
    namespace.requireCurrent()
    namespace.requireCensus(binding, actual.nativeFileCensus())
    if (enrollOnly) check(ids.isEmpty())
}

/** Shared master-catalogue receipt and per-journal verification (hoists namespace currentness outside loop). */
internal fun verifyDistributedMasterCatalogue(
    actual: LocalPhysicalAllocationCatalogue,
    binding: LocalPhysicalCatalogueBinding,
    storageProfile: LocalPhysicalSpoolStorageProfileV1,
    authority: AuthorityIdentity,
    enrollOnly: Boolean,
    namespace: OriginalPhysicalNativeNamespace,
    journals: MutableList<LocalPhysicalJournal>,
    setUnknownOpen: (Boolean) -> Unit,
) {
    check(actual.binding == binding && actual.storageProfile == storageProfile)
    val ids = actual.retainedAllocationSelectors() ?: error("physical.remote.master-census")
    check(ids.size <= LocalPhysicalJournalFormatV1.CATALOGUE_ENTRIES * LocalPhysicalJournalFormatV1.MAX_CATALOGUE_GENERATIONS &&
        ids.distinct().size == ids.size)
    namespace.requireCurrent()
    for (id in ids) {
        val receipt = actual.readExpectedReceipt(id) ?: error("physical.remote.master-receipt")
        val requirement = receipt.binding.requirement
        val domain = localPhysicalDomainOwners(requirement)
        check(receipt.binding.owner == binding && domain.master == binding && domain.authority == authority &&
            requirement.scope == binding.scope && requirement.masterDeviceId == binding.deviceId &&
            requirement.clientDeviceId != binding.deviceId && requirement.masterStorageProfile == storageProfile)
        setUnknownOpen(true)
        val retained = actual.openExisting(id, domain.domain)
        if (retained !is LocalPhysicalJournalOpen.Opened) {
            if (retained !== LocalPhysicalJournalOpen.Held) setUnknownOpen(false)
            error("physical.remote.master-journal")
        }
        journals.add(retained.journal)
        setUnknownOpen(false)
        val snapshot = (retained.journal.readOriginal() as? LocalPhysicalOriginalRead.Read)?.snapshot
            ?: error("physical.remote.master-origin")
        check(snapshot.receipt.sourceCommitment == receipt.sourceCommitment &&
            retained.journal.receipt.sourceCommitment == receipt.sourceCommitment)
        check(retained.journal.close() == LocalPhysicalSpoolClose.CLOSED)
        check(journals.remove(retained.journal))
    }
    namespace.requireCurrent()
    namespace.requireCensus(binding, actual.nativeFileCensus())
    if (enrollOnly) check(ids.isEmpty())
}
