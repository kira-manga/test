package com.ukkera.pos.app.gateway

import com.ukkera.pos.security.LocalMasterSdkProfileV1
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.LocalTrainingSdkProfileV1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Verifies that [ClientReadViewPurpose] produces compact, collision-free, domain-separated
 * key and head alias namespaces so full Windows CNG persisted key names stay well below the
 * 255-character Windows KSP limit across every live, training, and cohost binding.
 */
class ClientReadViewAliasLengthSupportingTest {

    @Test
    fun windowsCngHeadAliasLengthStaysWellUnder255AcrossAllProfiles() {
        val windowsNamespacePrefix = "ukkera.pos.client-journal.v1:"
        val uuid = "00000000-0000-0000-0000-000000000000"
        val seq = "0000000000000000"
        val sha256Hex = "0".repeat(64)

        val profiles = listOf(LocalMasterSdkProfileV1) +
            LocalTrainingCompositionSlot.entries.map(::LocalTrainingSdkProfileV1)

        val parentKeyNamespaces = mutableListOf(
            "com.ukkera.pos.desktop-master.client-journal.v1/",
            "com.ukkera.pos.desktop-master.client-journal.training.v1/",
            "com.ukkera.pos.desktop-master.employee-intent-journal.v1/",
            "com.ukkera.pos.desktop-master.employee-intent-journal.training.v1/",
        )
        val parentHeadNamespaces = mutableListOf(
            "com.ukkera.pos.desktop-master.client-journal-head.v1/",
            "com.ukkera.pos.desktop-master.client-journal-head.training.v1/",
            "com.ukkera.pos.desktop-master.employee-intent-journal-head.v1/",
            "com.ukkera.pos.desktop-master.employee-intent-journal-head.training.v1/",
        )
        for (profile in profiles) {
            parentKeyNamespaces += pairedAlias("com.ukkera.pos.paired-device-actor-intent-journal.v1/", profile)
            parentHeadNamespaces += pairedAlias("com.ukkera.pos.paired-device-actor-intent-journal-head.v1/", profile)
        }

        val compactKeys = parentKeyNamespaces.map { ClientReadViewPurpose.compactAliasNamespace("ukkera.rv.v1/", it) }
        val compactHeads = parentHeadNamespaces.map { ClientReadViewPurpose.compactAliasNamespace("ukkera.rvh.v1/", it) }

        assertEquals(parentKeyNamespaces.distinct().size, compactKeys.distinct().size, "Read-view key namespaces must remain distinct per parent binding")
        assertEquals(parentHeadNamespaces.distinct().size, compactHeads.distinct().size, "Read-view head namespaces must remain distinct per parent binding")
        assertTrue((compactKeys.toSet() intersect compactHeads.toSet()).isEmpty(), "Key and head namespaces must never collide")

        for (ns in compactKeys) {
            assertTrue(ns.startsWith("ukkera.rv.v1/") && ns.endsWith("/"))
            val fullDataKey = "$windowsNamespacePrefix$ns$uuid/$uuid"
            assertTrue(fullDataKey.length <= 230, "Data key alias too long (${fullDataKey.length}): $fullDataKey")
        }
        for (ns in compactHeads) {
            assertTrue(ns.startsWith("ukkera.rvh.v1/") && ns.endsWith("/"))
            val fullHeadKey = "$windowsNamespacePrefix$ns$uuid/$uuid/$seq/$sha256Hex"
            assertTrue(fullHeadKey.length <= 230, "Head key alias too long (${fullHeadKey.length}): $fullHeadKey")
        }
    }
}
