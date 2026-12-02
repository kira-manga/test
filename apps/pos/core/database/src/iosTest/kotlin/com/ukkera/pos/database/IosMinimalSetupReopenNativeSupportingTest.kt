package com.ukkera.pos.database

import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.LocalSetupCompositionMode
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.types.DomainId
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Real iOS Simulator minimal genuine Room v10 setup & cold-reopen fixture (E3-030 / #250 & E3-034 / #254).
 *
 * Proves that [IosSelfOwnedMasterRoom] binds a genuine current-schema v10 Room database inside an
 * [IosSelfOwnedOriginalNamespace], refuses `openExisting` on a missing database without silently
 * creating an empty replacement, and survives a genuine close + cold namespace/database reopen.
 */
@OptIn(ExperimentalForeignApi::class)
class IosMinimalSetupReopenNativeSupportingTest {
    private fun syntheticAppIdentity(): SelfOwnedIosActiveAppIdentityV2 =
        SelfOwnedIosActiveAppIdentityV2(
            bundleIdentifier = "com.ukkera.pos.local",
            appIdGroup = "TEAM123456.com.ukkera.pos.local",
        )

    private fun freshContainerBase(): String {
        val path = "${NSTemporaryDirectory().trimEnd('/')}/ukkera-ios-room-${DomainId.random().value}"
        NSFileManager.defaultManager.createDirectoryAtPath(path, withIntermediateDirectories = true, attributes = null, error = null)
        return path
    }

    @Test
    fun iosMasterRoomCreateAndColdReopenRefusesMissingDb() {
        val expected = syntheticAppIdentity()
        val base = freshContainerBase()
        val slot = SelfOwnedIosCompositionNamespaceV1(
            LocalSetupCompositionMode.TRAINING,
            LocalTrainingCompositionSlot.TRAINING_1,
        )

        val ns1 = IosSelfOwnedOriginalNamespace.createNew(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
            requirePhysicalDeviceIdentity = false,
        )
        val dbPath: String
        try {
            // openExisting MUST refuse an empty database directory — never silently create.
            assertFailsWith<IllegalStateException> {
                IosSelfOwnedMasterRoom.openExisting(ns1)
            }
            val room1 = IosSelfOwnedMasterRoom.createNew(ns1)
            try {
                assertTrue(room1.createdThisLifetime)
                dbPath = room1.databasePath
                room1.assertActive()
                // Creating a second Room DB in the same namespace MUST fail closed.
                assertFailsWith<IllegalStateException> {
                    IosSelfOwnedMasterRoom.createNew(ns1)
                }
            } finally {
                room1.close()
            }
        } finally {
            ns1.close()
        }

        val ns2 = IosSelfOwnedOriginalNamespace.openExisting(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
            requirePhysicalDeviceIdentity = false,
        )
        try {
            val room2 = IosSelfOwnedMasterRoom.openExisting(ns2)
            try {
                assertFalse(room2.createdThisLifetime)
                assertEquals(dbPath, room2.databasePath)
                room2.assertActive()
            } finally {
                room2.close()
            }
        } finally {
            ns2.close()
        }
    }
}
