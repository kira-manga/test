package com.ukkera.pos.sales.store

import com.ukkera.pos.security.LocalTrainingCompositionSlot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AndroidDistributedKeyNamespaceSupportingTest {
    @Test
    fun distributedAliasesCannotAppearInAnOriginalOrOtherCompositionCensus() {
        val profiles = listOf(AndroidPhysicalCompositionNamespaceV1.LIVE) +
            LocalTrainingCompositionSlot.entries.map(AndroidPhysicalCompositionNamespaceV1::training)
        val selections = profiles.map { it.forDistributedKeys() }
        assertEquals(profiles.size, selections.map { it.keyAliasPrefix }.toSet().size)
        for ((profile, selected) in profiles.zip(selections)) {
            assertEquals(profile.mode, selected.mode)
            assertEquals(profile.slot, selected.slot)
            assertEquals(profile.journalDirectoryName, selected.journalDirectoryName)
            // Existing catalogue IDs derive from the exact profile description.
            assertEquals(profile.toString(), selected.toString())
            val alias = "${selected.keyAliasPrefix}/derived-installation/storage/derived-key"
            assertFalse(profiles.any { alias.startsWith("${it.keyAliasPrefix}/") })
            assertTrue(alias.startsWith("${selected.keyAliasPrefix}/"))
        }
    }
}
