package com.ukkera.pos.sales.store

import com.ukkera.pos.database.AndroidOriginalLocalClient
import com.ukkera.pos.database.NativeOriginalSettledAncestryQuery
import com.ukkera.pos.database.NativeOriginalSettledAncestryVerification
import com.ukkera.pos.database.OriginalPhysicalEmployeeEnrollment
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

/** Thin JCA adapter binding [AndroidOriginalLocalClient] to [LocalOriginalRetailPhysicalAcquisitionCommon]. */
internal object LocalOriginalRetailPhysicalAcquisition {
    private fun contextOf(original: AndroidOriginalLocalClient): OriginalPhysicalLocalClientContext =
        object : OriginalPhysicalLocalClientContext {
            override val ownerToken: Any get() = original
            override val scope: BranchScope get() = original.material.coordinates.scope
            override val peerScope: BranchScope get() = original.peer.scope
            override val installationId: DomainId get() = original.material.coordinates.installationId
            override val deviceId: DomainId get() = original.material.coordinates.deviceId
            override val peerDeviceId: DomainId get() = original.peer.deviceId
            override val assignmentId: DomainId get() = original.material.coordinates.assignmentId
            override val storageKeyId: DomainId get() = original.material.coordinates.storageKeyId
            override val firstActorId: DomainId get() = original.material.coordinates.firstActorId
            override val originalRequestId: DomainId get() = original.receipt.core.originalRequestId
            override val receiptDigest: PayloadDigest get() = original.receipt.digest
            override val authorityEpoch: Revision get() = original.receipt.core.authorityEpoch
            override suspend fun originalConsumedPhysicalEmployees(): LocalCompanyAuthorityResult<List<OriginalPhysicalEmployeeEnrollment>> =
                original.originalConsumedPhysicalEmployees()
            override fun permitsFirstEnrollment(): Boolean = original.permitsFirstEnrollment()
            override suspend fun verifySettledOriginalAncestry(
                query: NativeOriginalSettledAncestryQuery,
            ): NativeOriginalSettledAncestryVerification = original.verifySettledOriginalAncestry(query)
        }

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
    ): Boolean = LocalOriginalRetailPhysicalAcquisitionCommon.acquire(
        original = contextOf(original),
        backend = backend,
        enroll = enroll,
        profile = profile,
        keyId = keyId,
        stillOwned = stillOwned,
        namespace = namespace,
        openCatalogue = openCatalogue,
        openShadowDiscoveryIndex = openShadowDiscoveryIndex,
        preflightDiscoveryIndex = preflightDiscoveryIndex,
        openCatalogueWithSealed = openCatalogueWithSealed,
    )

    fun originalPhysicalCatalogueId(original: AndroidOriginalLocalClient, role: String, domain: String): DomainId =
        LocalOriginalRetailPhysicalAcquisitionCommon.originalPhysicalCatalogueId(contextOf(original), role, domain)
}
