package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.AndroidSelfOwnedRoomDriver
import com.ukkera.pos.security.DesktopFiles
import com.ukkera.pos.security.DesktopHandle
import com.ukkera.pos.security.DesktopOriginalOs
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.DesktopSelfOwnedOriginalPlatform
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.NativeDeviceAdmissionReadV1
import com.ukkera.pos.security.NativeRoomWorkBusyBeforeSubmission
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedInstallationOwnerCore
import com.ukkera.pos.security.SelfOwnedNativeHistoryCustody
import com.ukkera.pos.security.SelfOwnedNativeHistoryClaimResult
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.SelfOwnedOriginalPlatform
import com.ukkera.pos.security.SelfOwnedProcessPlatform
import com.ukkera.pos.security.readOriginalBusinessPublications
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.WRITE
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored OWNED-ROOM-STARTUP supporting cases. Actual shared Room/SQLite and Linux software-native custody. */
class OwnedRoomStartupNativeSupportingTest {
    @Test fun soleWriterAndReceiptIndexStayOwnedUntilActualNativeClose() = installed("exclusive-close") { root, expected ->
        val observed = ObservedRoomOwner()
        val entered = CountDownLatch(1)
        val proceed = CountDownLatch(1)
        val native = ReceiptCloseObserver(LanLinuxOriginalOs(root), beforeClose = {
            entered.countDown()
            check(proceed.await(12, TimeUnit.SECONDS))
        })
        val service = open(root, observed, os = native).operational()
        try {
            assertEquals(1, observed.drivers.get())
            assertEquals(1, observed.finished.get())
            assertOriginalCensus(service, expected)
            val index = receiptIndexes(root).single()
            assertBusy(root)

            native.armed.set(true)
            coroutineScope {
                val closing = async { service.quiesceAndClose() }
                try {
                    withContext(Dispatchers.IO) { assertTrue(entered.await(8, TimeUnit.SECONDS)) }
                    assertEquals(LocalMasterLifecycleMode.CLOSING, service.mode.value)
                    assertNull(service.client)
                    assertFalse(closing.isCompleted)
                    assertTrue(Files.isDirectory(index))
                    assertBusy(root)
                } finally { proceed.countDown() }
                assertTrue(closing.await())
            }
            assertEquals(LocalMasterLifecycleMode.CLOSED, service.mode.value)
            assertTrue(receiptIndexes(root).isEmpty())
        } finally { assertTrue(close(service)) }
        verifyFreshOpen(root, expected)
    }

    @Test fun builderFailureClosesTheCandidateWithoutReplacingTheOriginal() =
        installed("builder-failure") { root, expected ->
            val native = ObservedRoomOwner()
            val before = Files.readAllBytes(database(root))
            val result = open(root, native, beforeBuild = {
                assertEquals(1, native.drivers.get())
                assertEquals(0, native.finished.get())
                assertEquals(1, receiptIndexes(root).size)
                throw IllegalStateException("Controlled owned Room builder failure")
            })
            assertUnresolved(result)
            assertEquals(1, native.drivers.get())
            assertEquals(0, native.finished.get())
            assertTrue(receiptIndexes(root).isEmpty())
            assertContentEquals(before, Files.readAllBytes(database(root)))
            verifyFreshOpen(root, expected)
        }

    @Test fun cancelledStartupDoesNotPublishAndDrainsBeforeReacquisition() = installed("cancel-after-schema") { root, expected ->
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val observed = ObservedRoomOwner(afterFinish = {
            entered.complete(Unit)
            withContext(NonCancellable) { release.await() }
        })
        val published = AtomicBoolean(false)
        coroutineScope {
            val starting = launch {
                val result = open(root, observed)
                if (result is AndroidSelfOwnedMasterOpenResult.Opened) {
                    published.set(true)
                    assertTrue(close(result.service))
                }
            }
            try {
                withTimeout(15_000L) { entered.await() }
                assertEquals(1, observed.drivers.get())
                assertEquals(1, observed.finished.get())
                starting.cancel()
                assertFalse(starting.isCompleted)
                assertBusy(root)
                assertEquals(1, receiptIndexes(root).size)
            } finally {
                release.complete(Unit)
                starting.join()
            }
            assertTrue(starting.isCancelled)
        }
        assertFalse(published.get())
        assertTrue(receiptIndexes(root).isEmpty())
        verifyFreshOpen(root, expected)
    }

    @Test fun damagedOriginalDatabaseIsHeldBeforeRoomAcquisition() = installed("damaged-database") { root, _ ->
        val path = database(root)
        val originalSize = Files.size(path)
        assertTrue(originalSize > 4096)
        Files.copy(path, root.resolve("closed-before-storage-fault.db"))
        // Simulate incomplete storage after confirmed close of this synthetic original.
        FileChannel.open(path, WRITE).use { file ->
            file.truncate(originalSize / 2)
            file.force(true)
        }
        assertEquals(originalSize / 2, Files.size(path))
        verifyHeldBeforeDriver(root)
    }

    @Test fun unrecognizedSchemaIsHeldWithoutMigrationOrReplacement() = installed("unknown-schema") { root, _ ->
        val path = database(root)
        Files.copy(path, root.resolve("closed-before-schema-fault.db"))
        BundledSQLiteDriver().open(path.toString()).use { sql ->
            sql.prepare("PRAGMA user_version=99").use { assertFalse(it.step()) }
            sql.prepare("PRAGMA user_version").use {
                assertTrue(it.step())
                assertEquals(99L, it.getLong(0))
            }
        }
        verifyHeldBeforeDriver(root)
    }

    @Test fun busyRoomEntryDoesNotSubmitTheSecondInvocationOrRetireTheOwner() = installed("room-entry-busy") { root, expected ->
        val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(root), SelfOwnedNativeProfileV1.LIVE)).context
        val custody = try {
            assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context)).custody
        } catch (failure: Throwable) {
            withContext(NonCancellable) { context.close() }
            throw failure
        }
        try {
            coroutineScope {
                val entered = CompletableDeferred<Unit>()
                val release = CompletableDeferred<Unit>()
                val occupied = async {
                    custody.runRoomWork(block = {
                        entered.complete(Unit)
                        release.await()
                    }, discard = {})
                }
                try {
                    withTimeout(10_000L) { entered.await() }
                    val submitted = AtomicBoolean(false)
                    assertFailsWith<NativeRoomWorkBusyBeforeSubmission> {
                        custody.runRoomWork(block = { submitted.set(true) }, discard = {})
                    }
                    assertFalse(submitted.get())
                    assertFalse(occupied.isCompleted)
                } finally { release.complete(Unit) }
                occupied.await()
            }
            assertEquals(7, custody.runRoomWork(block = { 7 }, discard = {}))
        } finally { withContext(NonCancellable) { custody.close() } }
        verifyFreshOpen(root, expected)
    }

    private suspend fun verifyHeldBeforeDriver(root: Path) {
        val path = database(root)
        val heldBytes = Files.readAllBytes(path)
        val observed = ObservedRoomOwner()
        val outcome = open(root, observed)
        if (outcome is AndroidSelfOwnedMasterOpenResult.Opened) {
            try {
                assertEquals(LocalMasterLifecycleMode.UNRESOLVED, outcome.service.mode.value)
                assertNull(outcome.service.client)
            } finally { assertTrue(close(outcome.service)) }
        } else {
            assertUnresolved(outcome)
        }
        assertEquals(0, observed.drivers.get())
        assertEquals(0, observed.finished.get())
        assertTrue(receiptIndexes(root).isEmpty())
        assertContentEquals(heldBytes, Files.readAllBytes(path))
    }

    private class ObservedRoomOwner(
        private val afterFinish: suspend () -> Unit = {},
    ) : SelfOwnedMasterNativeOwner by DesktopSelfOwnedMasterNativeOwner {
        val drivers = AtomicInteger()
        val finished = AtomicInteger()

        override suspend fun openRoomDriver(custody: SelfOwnedNativeHistoryCustody): AndroidSelfOwnedRoomDriver {
            drivers.incrementAndGet()
            return DesktopSelfOwnedMasterNativeOwner.openRoomDriver(custody)
        }

        override suspend fun finishRoomOpen(custody: SelfOwnedNativeHistoryCustody, driver: AndroidSelfOwnedRoomDriver) {
            DesktopSelfOwnedMasterNativeOwner.finishRoomOpen(custody, driver)
            finished.incrementAndGet()
            afterFinish()
        }
    }

    // A separate JVM runs this case. The deliberately held lease must survive until that JVM exits.
    private fun closeFailureHoldsOwnership() = installed("unknown-close") { root, expected ->
        val lostReplies = AtomicInteger()
        val exclusions = AtomicInteger()
        val os = ReceiptCloseObserver(LanLinuxOriginalOs(root), afterClose = {
            lostReplies.incrementAndGet()
            throw IOException("Controlled receipt descriptor close acknowledgement loss")
        })
        val actual = DesktopSelfOwnedOriginalPlatform(os)
        val platform = object : SelfOwnedOriginalPlatform by actual {
            override val process: SelfOwnedProcessPlatform = object : SelfOwnedProcessPlatform by actual.process {
                override fun terminate(pid: Int) {
                    assertEquals(actual.process.pid(), pid)
                    exclusions.incrementAndGet()
                    throw IOException("Controlled unavailable process exclusion")
                }
            }
        }
        val observed = ObservedRoomOwner()
        val service = open(root, observed, os = os, openNative = {
            SelfOwnedInstallationOwnerCore.open(platform, SelfOwnedNativeProfileV1.LIVE)
        }).operational()
        assertOriginalCensus(service, expected)
        val original = Files.readAllBytes(database(root))
        val index = receiptIndexes(root).single()
        os.armed.set(true)
        assertFalse(close(service))
        assertEquals(LocalMasterLifecycleMode.UNRESOLVED, service.mode.value)
        assertNull(service.client)
        assertFalse(close(service))
        assertEquals(1, lostReplies.get())
        assertEquals(1, exclusions.get())
        assertTrue(Files.isDirectory(index))
        assertBusy(root)
        assertContentEquals(original, Files.readAllBytes(database(root)))
        println("OWNED-ROOM-STARTUP unresolved native close retained and competing writer refused")
    }

    private class ReceiptCloseObserver(
        native: DesktopOriginalOs,
        private val beforeClose: () -> Unit = {},
        private val afterClose: () -> Unit = {},
    ) : DesktopOriginalOs by native {
        val armed = AtomicBoolean(false)

        override val files: DesktopFiles = object : DesktopFiles by native.files {
            override fun openFile(path: String, write: Boolean): DesktopHandle {
                val file = native.files.openFile(path, write)
                if (Path.of(path).fileName.toString() != "blocks.data") return file
                return object : DesktopHandle by file {
                    override fun close() {
                        val observe = armed.compareAndSet(true, false)
                        if (observe) beforeClose()
                        file.close()
                        if (observe) afterClose()
                    }
                }
            }
        }
    }

    private fun installed(label: String, test: suspend (Path, NativeDeviceAdmissionReadV1) -> Unit) = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(150_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("owned-room-" + label)
            try {
                fixture.install()
                val original = fixture.data()
                fixture.master.close()
                test(fixture.root.resolve("master"), original)
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    private suspend fun open(
        root: Path,
        nativeOwner: ObservedRoomOwner,
        os: DesktopOriginalOs = LanLinuxOriginalOs(root),
        openNative: suspend () -> SelfOwnedNativeOpenResult = {
            DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE)
        },
        beforeBuild: () -> Unit = {},
    ): AndroidSelfOwnedMasterOpenResult {
        val native = when (val opened = openNative()) {
            is SelfOwnedNativeOpenResult.Opened -> opened
            is SelfOwnedNativeOpenResult.Unresolved -> return AndroidSelfOwnedMasterOpenResult.Unresolved(opened.reason)
        }
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            native.context.readOriginalBusinessPublications()).value
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications)
        val factory = DesktopSelfOwnedMasterServiceFactory(nativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val genuine = factory.owner.platform
        val observed = SelfOwnedMasterPlatform(databaseBuilder = { path ->
            assertEquals(database(root), Path.of(path))
            beforeBuild()
            genuine.databaseBuilder(path)
        }, nativeOwner = nativeOwner, diagnostics = genuine.diagnostics)
        return AndroidSelfOwnedMasterService.open(factory.owner, observed, native.context, registry.commands, registry.reads,
            UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports, registry.stockProjection,
            registry.historyProducer, installationOnly = false)
    }

    private suspend fun assertBusy(root: Path) {
        val competing = DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(root), SelfOwnedNativeProfileV1.LIVE)
        if (competing is SelfOwnedNativeOpenResult.Opened) competing.context.close()
        assertEquals(SelfOwnedInstallationFailureV1.BUSY, assertIs<SelfOwnedNativeOpenResult.Unresolved>(competing).reason)
    }

    private suspend fun verifyFreshOpen(root: Path, expected: NativeDeviceAdmissionReadV1) {
        val observed = ObservedRoomOwner()
        val service = open(root, observed).operational()
        try {
            assertEquals(1, observed.drivers.get())
            assertEquals(1, observed.finished.get())
            assertOriginalCensus(service, expected)
        } finally { assertTrue(close(service)) }
        assertTrue(receiptIndexes(root).isEmpty())
    }

    private suspend fun assertOriginalCensus(service: AndroidSelfOwnedMasterService, expected: NativeDeviceAdmissionReadV1) {
        val current = assertIs<LocalCompanyAuthorityResult.Value<NativeDeviceAdmissionReadV1>>(
            service.readDeviceAdmissionDataForReadmission(service.originalLocalClient())).value
        assertEquals(expected.originalRecordDigest, current.originalRecordDigest)
        assertEquals(expected.admissions.map { it.deviceId to it.revision }, current.admissions.map { it.deviceId to it.revision })
    }

    private suspend fun AndroidSelfOwnedMasterOpenResult.operational(): AndroidSelfOwnedMasterService =
        assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(this).service.also {
            val mode = it.mode.value
            if (mode != LocalMasterLifecycleMode.OPERATIONAL) assertTrue(close(it))
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, mode)
            assertNotNull(it.client)
        }

    private suspend fun assertUnresolved(result: AndroidSelfOwnedMasterOpenResult) {
        if (result is AndroidSelfOwnedMasterOpenResult.Opened) assertTrue(close(result.service))
        assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, assertIs<AndroidSelfOwnedMasterOpenResult.Unresolved>(result).reason)
    }

    private suspend fun close(service: AndroidSelfOwnedMasterService): Boolean =
        withContext(NonCancellable) { service.quiesceAndClose() }

    private fun database(root: Path): Path = root.resolve("native-data/ukkera-self-owned-target-v1/database/master.db")

    private fun receiptIndexes(root: Path): List<Path> = Files.list(root.resolve("native-data")).use { paths ->
        paths.filter { it.fileName.toString().startsWith("ukkera-native-receipt-data-v1-") }.toList()
    }

    companion object {
        @JvmStatic fun main(args: Array<String>) {
            check(System.getProperty("os.name") == "Linux")
            require(args.isEmpty())
            OwnedRoomStartupNativeSupportingTest().closeFailureHoldsOwnership()
        }
    }
}
