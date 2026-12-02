package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.security.DesktopKeyCustody
import com.ukkera.pos.security.LocalBranchInstallationWireV2
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored native ACK supporting case over Linux software keys and the real owned Master. */
class NativeInstallationAckResumeSupportingTest {
    @Test fun coldPendingOriginalSurvivesCallerCancellationAndConfirmsExactlyOnce() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(150_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-native-ack-resume-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("Native ACK SOFTWARE originals retained at " + root)
            val signature = AckSigningObservation()
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root, LanLinuxOriginalOs(root, signature::wrap))
            try {
                master.settleForAcknowledgement()
                val original = assertIs<LocalOriginalAcknowledgementRead.Observed>(master.service.awaitOriginalAcknowledgement())
                assertEquals(LocalOriginalAcknowledgementStatus.PENDING, original.status)
                assertEquals(LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING, master.service.mode.value)
                assertNull(master.service.client)
                assertEquals(0, signature.attempts.get())
                master.close()
                val installation = installationCensus(root)
                val keys = ownedKeyNames(root)
                assertEquals(1L, installation.getValue("protected_local_account"))
                assertEquals(1L, installation.getValue("runtime_history_event_v2"))

                master.openExisting()
                val service = master.service
                assertEquals(LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING, service.mode.value)
                assertNull(service.client)
                val cold = assertIs<LocalOriginalAcknowledgementRead.Observed>(service.readOriginalAcknowledgement())
                assertEquals(LocalOriginalAcknowledgementStatus.PENDING, cold.status)
                assertContentEquals(original.receipt.copyWireBytes(), cold.receipt.copyWireBytes())

                coroutineScope {
                    val delivered = AtomicBoolean(false)
                    val caller = launch {
                        service.resumeOriginalAcknowledgement()
                        delivered.set(true)
                    }
                    try {
                        withContext(Dispatchers.IO) { assertTrue(signature.entered.await(12, TimeUnit.SECONDS)) }
                        assertEquals(1, signature.attempts.get())
                        assertEquals(LocalMasterInstallationOutcome.Busy, service.resumeOriginalAcknowledgement())
                        assertEquals(LocalOriginalAcknowledgementRead.Busy, service.readOriginalAcknowledgement())
                        assertNull(service.client)
                        val waiter = async(start = CoroutineStart.UNDISPATCHED) { service.awaitOriginalAcknowledgement() }
                        assertFalse(waiter.isCompleted)
                        caller.cancelAndJoin()
                        assertFalse(delivered.get())
                        assertFalse(waiter.isCompleted)
                        signature.proceed.countDown()
                        val settled = assertIs<LocalOriginalAcknowledgementRead.Observed>(waiter.await())
                        assertEquals(LocalOriginalAcknowledgementStatus.CONFIRMED, settled.status)
                        assertContentEquals(original.receipt.copyWireBytes(), settled.receipt.copyWireBytes())
                    } finally { signature.proceed.countDown() }
                }
                assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
                assertNotNull(service.client)
                val recovered = assertIs<LocalMasterInstallationOutcome.Installed>(service.resumeOriginalAcknowledgement())
                assertContentEquals(original.receipt.copyWireBytes(), recovered.receipt.copyWireBytes())
                assertEquals(1, signature.attempts.get())
                master.close()

                master.openExisting()
                assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value)
                val confirmed = assertIs<LocalOriginalAcknowledgementRead.Observed>(master.service.readOriginalAcknowledgement())
                assertEquals(LocalOriginalAcknowledgementStatus.CONFIRMED, confirmed.status)
                assertContentEquals(original.receipt.copyWireBytes(), confirmed.receipt.copyWireBytes())
                assertEquals(1, signature.attempts.get())
                master.close()
                assertEquals(installation, installationCensus(root))
                assertEquals(keys, ownedKeyNames(root))
            } finally {
                signature.proceed.countDown()
                withContext(NonCancellable) { master.close() }
            }
        }
    }

    private class AckSigningObservation {
        private val prefix = run {
            val profile = LocalBranchInstallationWireV2.PROFILE.encodeToByteArray()
            val kind = "commit-acknowledgement".encodeToByteArray()
            ByteBuffer.allocate(2 * Int.SIZE_BYTES + profile.size + kind.size)
                .putInt(profile.size).put(profile).putInt(kind.size).put(kind).array()
        }
        val attempts = AtomicInteger()
        val entered = CountDownLatch(1)
        val proceed = CountDownLatch(1)

        fun wrap(custody: DesktopKeyCustody): DesktopKeyCustody = object : DesktopKeyCustody by custody {
            override fun signP256(alias: String, message: ByteArray): ByteArray {
                val signed = custody.signP256(alias, message)
                if (message.size < prefix.size || prefix.indices.any { prefix[it] != message[it] }) return signed
                attempts.incrementAndGet()
                entered.countDown()
                try { check(proceed.await(15, TimeUnit.SECONDS)) }
                catch (failure: Throwable) { signed.fill(0); throw failure }
                return signed
            }
        }
    }

    private fun installationCensus(root: Path): Map<String, Long> {
        val file = root.resolve("native-data/ukkera-self-owned-target-v1/database/master.db")
        return BundledSQLiteDriver().open(file.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { sql ->
            listOf("protected_local_account", "protected_effective_policy", "runtime_history_event_v2", "operation_result").associateWith { table ->
                sql.prepare("SELECT COUNT(*) FROM " + table).use { rows ->
                    assertTrue(rows.step())
                    rows.getLong(0)
                }
            }
        }
    }

    private fun ownedKeyNames(root: Path): Set<String> = Files.list(root.resolve("software-keys")).use { keys ->
        keys.map { it.fileName.toString() }.toList().toSet()
    }
}
