package com.ukkera.pos.database

import androidx.sqlite.SQLiteConnection
import androidx.sqlite.SQLiteDriver
import androidx.sqlite.SQLiteStatement
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.security.IosSelfOwnedOriginalNamespace
import com.ukkera.pos.security.IosSimulatorFixtureNamespace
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
 * Real iOS Simulator minimal genuine Room v10 setup & cold-reopen fixture (E3-030 / #250,
 * E3-034 / #254, #462, #466).
 *
 * Proves that [IosSelfOwnedMasterRoom] binds a genuine current-schema v10 Room database inside an
 * isolated simulator fixture without exposing fixture controls in production APIs (#462), closes
 * newly opened SQLite connections if post-open continuity verification fails (#466), refuses
 * `openExisting` on a missing database, and survives close + cold reopen.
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

        val ns1 = IosSimulatorFixtureNamespace.createNew(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
        )
        val dbPath: String
        try {
            // openExisting MUST refuse an empty database directory — never silently create.
            assertFailsWith<IllegalStateException> {
                IosSelfOwnedMasterRoom.openExistingForSimulatorFixture(
                    databaseDirectoryPath = ns1::databaseDirectoryPath,
                    verifyContinuity = ns1::assertContinuity,
                )
            }
            val room1 = IosSelfOwnedMasterRoom.createNewForSimulatorFixture(
                databaseDirectoryPath = ns1::databaseDirectoryPath,
                verifyContinuity = ns1::assertContinuity,
            )
            try {
                assertTrue(room1.createdThisLifetime)
                assertTrue(room1.isSimulatorFixture)
                dbPath = room1.databasePath
                room1.assertActive()
                // Creating a second Room DB in the same namespace MUST fail closed.
                assertFailsWith<IllegalStateException> {
                    IosSelfOwnedMasterRoom.createNewForSimulatorFixture(
                        databaseDirectoryPath = ns1::databaseDirectoryPath,
                        verifyContinuity = ns1::assertContinuity,
                    )
                }
            } finally {
                room1.close()
            }
        } finally {
            ns1.close()
        }

        val ns2 = IosSimulatorFixtureNamespace.openExisting(
            expectedTarget = expected,
            composition = slot,
            baseContainerPath = base,
        )
        try {
            val room2 = IosSelfOwnedMasterRoom.openExistingForSimulatorFixture(
                databaseDirectoryPath = ns2::databaseDirectoryPath,
                verifyContinuity = ns2::assertContinuity,
            )
            try {
                assertFalse(room2.createdThisLifetime)
                assertTrue(room2.isSimulatorFixture)
                assertEquals(dbPath, room2.databasePath)
                room2.assertActive()
            } finally {
                room2.close()
            }
        } finally {
            ns2.close()
        }
    }

    @Test
    fun iosProductionNamespaceRefusalPreventsProductionMasterRoomAcquisition() {
        val expected = syntheticAppIdentity()
        val slot = SelfOwnedIosCompositionNamespaceV1(
            LocalSetupCompositionMode.TRAINING,
            LocalTrainingCompositionSlot.TRAINING_1,
        )
        // Production namespace creation refuses on simulator / missing native observation (#462),
        // so no production IosSelfOwnedOriginalNamespace can be supplied to production Room APIs.
        assertFailsWith<IllegalStateException> {
            val productionNamespace = IosSelfOwnedOriginalNamespace.createNew(expected, slot)
            try {
                IosSelfOwnedMasterRoom.createNew(productionNamespace)
            } finally {
                productionNamespace.close()
            }
        }
        assertFailsWith<IllegalStateException> {
            val productionNamespace = IosSelfOwnedOriginalNamespace.openExisting(expected, slot)
            try {
                IosSelfOwnedMasterRoom.openExisting(productionNamespace)
            } finally {
                productionNamespace.close()
            }
        }
    }

    @Test
    fun iosOwnedRoomDriverClosesConnectionOnPostOpenContinuityFailureAndPreservesCleanupUncertainty() {
        val base = freshContainerBase()
        val expectedPath = "$base/master.db"
        val realDelegate = BundledSQLiteDriver()

        class TrackingConnection(
            private val inner: SQLiteConnection,
            private val failOnClose: Throwable? = null,
        ) : SQLiteConnection {
            var closeCount: Int = 0
            override fun prepare(sql: String): SQLiteStatement = inner.prepare(sql)
            override fun close() {
                closeCount += 1
                inner.close()
                if (failOnClose != null) throw failOnClose
            }
        }

        val opened = mutableListOf<TrackingConnection>()
        var nextCloseFailure: Throwable? = null
        val trackingDelegate = object : SQLiteDriver {
            override fun open(fileName: String): SQLiteConnection {
                val wrapped = TrackingConnection(realDelegate.open(fileName), nextCloseFailure)
                opened += wrapped
                return wrapped
            }
        }

        // 1. Foreign path is refused before delegate.open.
        val foreignDriver = IosSelfOwnedMasterRoom.IosOwnedRoomDriver(
            expectedPath = expectedPath,
            verifyContinuity = {},
            delegate = trackingDelegate,
        )
        assertFailsWith<IllegalStateException> { foreignDriver.open("$base/foreign.db") }
        assertEquals(0, opened.size)

        // 2. Normal open transfers ownership without closing the connection.
        val okDriver = IosSelfOwnedMasterRoom.IosOwnedRoomDriver(
            expectedPath = expectedPath,
            verifyContinuity = {},
            delegate = trackingDelegate,
        )
        val okConnection = okDriver.open(expectedPath) as TrackingConnection
        assertEquals(1, opened.size)
        assertEquals(0, okConnection.closeCount, "Successful handoff must leave connection open for Room")
        okConnection.close()
        assertEquals(1, okConnection.closeCount)

        // 3. Post-open continuity failure MUST close the newly opened connection exactly once (#466).
        var checkCalls = 0
        val postOpenFailDriver = IosSelfOwnedMasterRoom.IosOwnedRoomDriver(
            expectedPath = expectedPath,
            verifyContinuity = {
                checkCalls += 1
                if (checkCalls == 2) error("post-open continuity lost")
            },
            delegate = trackingDelegate,
        )
        val postOpenFailure = assertFailsWith<IllegalStateException> {
            postOpenFailDriver.open(expectedPath)
        }
        assertEquals("post-open continuity lost", postOpenFailure.message)
        assertEquals(2, opened.size)
        assertEquals(1, opened[1].closeCount, "Connection opened before failed post-open check must be closed once")

        // 4. If closing the connection also throws, preserve original failure + suppressed cleanup error.
        val closeFault = IllegalStateException("simulated sqlite close fault")
        nextCloseFailure = closeFault
        var checkCallsWithCloseFault = 0
        val closeFaultDriver = IosSelfOwnedMasterRoom.IosOwnedRoomDriver(
            expectedPath = expectedPath,
            verifyContinuity = {
                checkCallsWithCloseFault += 1
                if (checkCallsWithCloseFault == 2) error("post-open continuity lost during close fault")
            },
            delegate = trackingDelegate,
        )
        val failureWithSuppressed = assertFailsWith<IllegalStateException> {
            closeFaultDriver.open(expectedPath)
        }
        assertEquals("post-open continuity lost during close fault", failureWithSuppressed.message)
        assertEquals(3, opened.size)
        assertEquals(1, opened[2].closeCount)
        assertTrue(
            failureWithSuppressed.suppressedExceptions.any { it === closeFault },
            "Original failure must retain connection cleanup exception as suppressed",
        )
    }
}
