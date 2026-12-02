package com.ukkera.pos.database.coldhistory

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.database.LanGenuineProcessEndpoint
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.LookupReply
import com.ukkera.pos.database.MutationReply
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.LocalCashCommandCodec
import com.ukkera.pos.sales.store.LocalCashRequestV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored supporting cut at the actual native cold-spill threshold. */
class NativeColdHistoryThresholdSupportingTest {
    @Test fun originalReopensAt256And257CommittedCommands() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(360_000L) {
            val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-history-threshold-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
            println("Native history SOFTWARE threshold original retained at " + root)
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root)
            val requests = (1..257).map { number ->
                val index = number.toString(16).padStart(12, '0')
                MutationRequest(OperationId("2a000001-0000-4000-8000-$index"), LocalSalesStoreProfile.CASH_COMMAND,
                    LocalCashCommandCodec.encode(LocalCashRequestV1.ConfigureDrawer(
                        DomainId("2a000002-0000-4000-8000-$index"), "Synthetic drawer $number", Currency.EGP)))
            }
            val recorded = mutableListOf<MutationReply.Recorded>()
            try {
                master.installAndOpen()
                val receipt = master.service.originalLocalClient().receipt.copyWireBytes()
                for (count in listOf(256, 257)) {
                    master.withOwner { endpoint, credentials ->
                        for (index in recorded.size until count) {
                            val result = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, requests[index]),
                                "Append ${index + 1}")
                            assertTrue(result.committed)
                            assertFalse(result.replayed)
                            assertEquals((index + 1).toLong(), result.sequence.value)
                            recorded += result
                            if ((index + 1) % 64 == 0 || index + 1 == count) println("Committed commands " + (index + 1))
                        }
                    }
                    master.close()
                    assertExactEffects(root, count)
                    master.openExisting()
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value, "Cold history $count")
                    assertContentEquals(receipt, master.service.originalLocalClient().receipt.copyWireBytes())
                    val original = master.coordinates
                    master.withOwner { endpoint, credentials ->
                        for (index in listOf(0, count - 1)) {
                            val request = requests[index]
                            val identity = OperationIdentity(original.scope.branchId, request.operationId, original.firstActorId,
                                1, semanticDigest(original.scope, original.firstActorId, request.command, request.payload).value)
                            val recovered = assertIs<LookupReply.Found>(endpoint.lookup(credentials, identity)).result
                            assertEquals(recorded[index].result, recovered.result)
                            assertEquals(recorded[index].recordedAt, recovered.recordedAt)
                            assertEquals(recorded[index].sequence, recovered.sequence)
                            assertEquals(recorded[index].originalActorId, recovered.originalActorId)
                        }
                    }
                    println("Recovered cold history " + count)
                }
                master.close()
                assertExactEffects(root, 257)
            } finally { withContext(NonCancellable) { master.close() } }
        }
    }

    private fun assertExactEffects(root: Path, expected: Int) {
        val path = root.resolve("native-data/ukkera-self-owned-target-v1/database/master.db")
        BundledSQLiteDriver().open(path.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { sql ->
            for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
                sql.prepare("SELECT COUNT(*) FROM " + table + " WHERE operationId LIKE ?").use { rows ->
                    rows.bindText(1, "2a000001-0000-4000-8000-%")
                    assertTrue(rows.step())
                    assertEquals(expected.toLong(), rows.getLong(0), table)
                }
            }
        }
    }
}
