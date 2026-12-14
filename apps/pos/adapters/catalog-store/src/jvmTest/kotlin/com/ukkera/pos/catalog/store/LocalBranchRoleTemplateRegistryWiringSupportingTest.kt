package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.LocalBranchRoleTemplateProfileV1
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies #715 / #300 production composition wiring: [LocalBranchCommerceRegistry] registers
 * both the Branch-Manager-editable role-template command handler and read handler with unique
 * keys across Android, Desktop, and iOS Master runtimes.
 */
class LocalBranchRoleTemplateRegistryWiringSupportingTest {

    @Test
    fun branchCommerceRegistryRegistersRoleTemplateCommandAndReadHandlers() {
        val registry = LocalBranchCommerceRegistry(
            signatures = UnavailableCompanyPublicationSignatureVerifier,
            returnPolicy = UnavailableSalesReturnPolicy,
            recordingCapacity = UnavailableSalesRecordingCapacity,
            physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
        )
        assertTrue(
            LocalBranchRoleTemplateProfileV1.WRITE_COMMAND in registry.commandKeys,
            "LocalBranchCommerceRegistry must register ${LocalBranchRoleTemplateProfileV1.WRITE_COMMAND}",
        )
        assertTrue(
            LocalBranchRoleTemplateProfileV1.WRITE_COMMAND in registry.historyProducer.commands,
            "LocalBranchCommerceRegistry.historyProducer must register ${LocalBranchRoleTemplateProfileV1.WRITE_COMMAND}",
        )
        assertTrue(
            registry.reads.any { it.key == LocalBranchRoleTemplateProfileV1.READ_QUERY },
            "LocalBranchCommerceRegistry must register ${LocalBranchRoleTemplateProfileV1.READ_QUERY}",
        )
        assertEquals(registry.commands.size, registry.commandKeys.size, "Command keys must remain unique")
        assertEquals(registry.reads.size, registry.reads.map { it.key }.toSet().size, "Read keys must remain unique")
    }
}
