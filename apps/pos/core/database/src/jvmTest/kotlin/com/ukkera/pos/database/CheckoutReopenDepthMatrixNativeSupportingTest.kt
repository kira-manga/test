package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxPosixTestFiles
import com.ukkera.pos.types.*
import dev.p2pkit.core.security.JvmSecureIdentityStore
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.datetime.LocalDate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.math.roundToLong
import kotlin.test.*
import kotlin.time.Clock
import kotlin.time.DurationUnit
import kotlin.time.TimeSource

/**
 * Open, reproducible Room v10 checkout-reopen depth matrix supporting harness for #280.
 *
 * Uses genuine `DesktopSelfOwnedInstallationOwner`, `DesktopSelfOwnedMasterServiceFactory`,
 * `DesktopOriginalPhysicalJournalExecutionGate`, `DesktopLocalBranchRuntime`,
 * `LocalBranchCommerceRegistry`, and real SQLite/Room v10 files on POSIX storage.
 *
 * Supports:
 * - Warm, same-process reopen (`distinct_processes = 1`), and genuinely fresh child-JVM reopen
 *   (`distinct_processes = 2`, verified distinct OS PIDs) at configurable `(priorPaidSales, priorSettledRefunds)` depths.
 * - Full 7-stage retail checkout (`create`, `begin`, `start`, `capture`, `apply`, `finalize`, `receipt/1`)
 *   with separate `open_and_sign_in_ms` timing, exact finalization replay verification (`lookup` +
 *   `execute` replayed + 4-table `operationCounts == {1}`), customer receipt head/event integrity,
 *   cash session totals, stock quantity & carrying value conservation, `database_bytes`, and
 *   `closed_wal_bytes == 0`.
 * - Resumable persisted checkpoint directories (`depth-checkpoint.json`) for sharded multi-run
 *   seeding at 10,000+ transaction depths without altering production security or durability.
 */
class CheckoutReopenDepthMatrixNativeSupportingTest {
    private fun cfg(prop: String, env: String, default: String? = null): String? =
        System.getProperty(prop)?.takeIf { it.isNotBlank() }
            ?: System.getenv(env)?.takeIf { it.isNotBlank() }
            ?: default

    private fun cfgBool(prop: String, env: String, default: Boolean = false): Boolean =
        cfg(prop, env)?.equals("true", ignoreCase = true) ?: default

    @Test
    fun checkoutReopenControlTenSalesWarmSameAndFreshPassAllInvariants(): Unit = runBlocking {
        assumeTrue("Linux POSIX test OS required", System.getProperty("os.name") == "Linux")
        val enforceSla = cfgBool("pos.checkoutDepth.enforceSla", "POS_CHECKOUT_DEPTH_ENFORCE_SLA", false)
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-checkout-depth-ctrl10-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        try {
            val report = CheckoutReopenDepthEngine.executeMatrix(
                workRoot = root,
                storeDir = root.resolve("store"),
                targetPaidSales = 10,
                targetSettledRefunds = 0,
                modes = listOf("same", "warm", "fresh"),
                seedOnly = false,
                preserveStore = false,
                scope = "checkout-reopen-control-10",
                sourceRevision = cfg("pos.checkoutDepth.sourceRevision", "POS_CHECKOUT_DEPTH_SOURCE_REVISION", "local")!!,
                sourceTree = cfg("pos.checkoutDepth.sourceTree", "POS_CHECKOUT_DEPTH_SOURCE_TREE", "local")!!,
                logProgress = false,
            )
            assertEquals(3, report.matrix.size)
            val byMode = report.matrix.associateBy { it.mode }
            assertEquals(1, byMode.getValue("warm").distinctProcesses)
            assertNull(byMode.getValue("warm").openAndSignInMs)
            assertEquals(1, byMode.getValue("same").distinctProcesses)
            assertNotNull(byMode.getValue("same").openAndSignInMs)
            assertEquals(2, byMode.getValue("fresh").distinctProcesses)
            assertNotNull(byMode.getValue("fresh").openAndSignInMs)
            assertNotEquals(byMode.getValue("fresh").parentPid, byMode.getValue("fresh").probePid)
            for (row in report.matrix) {
                assertTrue(row.exactFinalizationReplayVerified, "${row.mode}: replay verification failed")
                assertTrue(row.receiptVerified, "${row.mode}: receipt verification failed")
                assertTrue(row.cashSessionTotalsVerified, "${row.mode}: cash totals verification failed")
                assertTrue(row.stockTotalsVerified, "${row.mode}: stock totals verification failed")
                assertEquals(0L, row.closedWalBytes, "${row.mode}: expected closed_wal_bytes == 0")
                assertTrue((row.databaseBytes ?: 0L) > 0L, "${row.mode}: expected database_bytes > 0")
            }
            if (enforceSla) {
                assertTrue(report.allWithin3Seconds, "10-sale control exceeded 3s SLA: $report")
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun checkoutReopenSettledRefundAndStockValuationReadsPassAllInvariants(): Unit = runBlocking {
        assumeTrue("Linux POSIX test OS required", System.getProperty("os.name") == "Linux")
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-checkout-depth-refund-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        try {
            val report = CheckoutReopenDepthEngine.executeMatrix(
                workRoot = root,
                storeDir = root.resolve("store"),
                targetPaidSales = 4,
                targetSettledRefunds = 1,
                modes = listOf("same"),
                seedOnly = false,
                preserveStore = false,
                scope = "checkout-reopen-refund-valuation-regression",
                sourceRevision = cfg("pos.checkoutDepth.sourceRevision", "POS_CHECKOUT_DEPTH_SOURCE_REVISION", "local")!!,
                sourceTree = cfg("pos.checkoutDepth.sourceTree", "POS_CHECKOUT_DEPTH_SOURCE_TREE", "local")!!,
                logProgress = false,
            )
            val row = report.matrix.single()
            assertEquals("same", row.mode)
            assertEquals(4, row.priorPaidSales)
            assertEquals(1, row.priorSettledRefunds)
            assertTrue(row.exactFinalizationReplayVerified, "replay verification failed")
            assertTrue(row.receiptVerified, "receipt verification failed")
            assertTrue(row.cashSessionTotalsVerified, "cash totals verification failed")
            assertTrue(row.stockTotalsVerified, "stock totals verification failed")
            assertEquals(0L, row.closedWalBytes, "expected closed_wal_bytes == 0")
            assertTrue((row.databaseBytes ?: 0L) > 0L, "expected database_bytes > 0")
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun checkoutReopenSettledCheckpointOperationalWarmSameAndFreshPassAllInvariants(): Unit = runBlocking {
        assumeTrue("Linux POSIX test OS required", System.getProperty("os.name") == "Linux")
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-checkout-depth-settled-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        try {
            val report = CheckoutReopenDepthEngine.executeMatrix(
                workRoot = root,
                storeDir = root.resolve("store"),
                targetPaidSales = 4,
                targetSettledRefunds = 1,
                modes = listOf("same", "warm", "fresh"),
                seedOnly = false,
                preserveStore = false,
                scope = "checkout-reopen-settled-checkpoint-operational",
                sourceRevision = cfg("pos.checkoutDepth.sourceRevision", "POS_CHECKOUT_DEPTH_SOURCE_REVISION", "local")!!,
                sourceTree = cfg("pos.checkoutDepth.sourceTree", "POS_CHECKOUT_DEPTH_SOURCE_TREE", "local")!!,
                logProgress = false,
                settledCheckpointOperational = true,
            )
            assertEquals(3, report.matrix.size)
            val byMode = report.matrix.associateBy { it.mode }
            assertEquals(1, byMode.getValue("warm").distinctProcesses)
            assertEquals(1, byMode.getValue("same").distinctProcesses)
            assertEquals(2, byMode.getValue("fresh").distinctProcesses)
            assertNotEquals(byMode.getValue("fresh").parentPid, byMode.getValue("fresh").probePid)
            for (row in report.matrix) {
                assertTrue(row.exactFinalizationReplayVerified, "${row.mode}: replay verification failed")
                assertTrue(row.receiptVerified, "${row.mode}: receipt verification failed")
                assertTrue(row.cashSessionTotalsVerified, "${row.mode}: cash totals verification failed")
                assertTrue(row.stockTotalsVerified, "${row.mode}: stock totals verification failed")
                assertEquals(0L, row.closedWalBytes, "${row.mode}: expected closed_wal_bytes == 0")
                assertTrue((row.databaseBytes ?: 0L) > 0L, "${row.mode}: expected database_bytes > 0")
            }
            // Tampering branch_authority on disk must fail closed under fromSettledCheckpointOperational.
            val storeDir = root.resolve("store")
            val dbFile = Files.walk(storeDir).use { paths ->
                paths.filter { it.fileName.toString() == "master.db" }.toList()
            }.single()
            BundledSQLiteDriver().open(
                dbFile.toString(),
                androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE or androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW,
            ).use { raw ->
                raw.prepare("BEGIN IMMEDIATE").use { it.step() }
                try {
                    val triggers = raw.prepare(
                        "SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name='branch_authority' ORDER BY name",
                    ).use { stmt -> buildList { while (stmt.step()) add(stmt.getText(0) to stmt.getText(1)) } }
                    for ((name, _) in triggers) {
                        raw.prepare("DROP TRIGGER `" + name.replace("`", "``") + "`").use { it.step() }
                    }
                    raw.prepare(
                        "INSERT INTO branch_authority " +
                            "SELECT ?,assignmentId,deviceId,epoch,revision,sequence,journalHash,writable,recoveryJson " +
                            "FROM branch_authority LIMIT 1",
                    ).use {
                        it.bindText(1, "${DomainId.random().value}/${DomainId.random().value}/${DomainId.random().value}")
                        it.step()
                    }
                    for ((_, ddl) in triggers) raw.prepare(ddl).use { it.step() }
                    raw.prepare("COMMIT").use { it.step() }
                } catch (failure: Throwable) {
                    raw.prepare("ROLLBACK").use { it.step() }
                    throw failure
                }
            }
            assertTrue(
                CheckoutReopenDepthEngine.tryOpenSettledCheckpointOperationalReturnsUnresolved(storeDir),
                "Tampered branch_authority must fail closed under fromSettledCheckpointOperational",
            )
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun atomicCounterCheckoutControlTenSalesWarmSameAndFreshPassAllInvariants(): Unit = runBlocking {
        assumeTrue("Linux POSIX test OS required", System.getProperty("os.name") == "Linux")
        val root = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-atomic-checkout-depth-ctrl10-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        try {
            val report = CheckoutReopenDepthEngine.executeMatrix(
                workRoot = root,
                storeDir = root.resolve("store"),
                targetPaidSales = 10,
                targetSettledRefunds = 1,
                modes = listOf("same", "warm", "fresh"),
                seedOnly = false,
                preserveStore = false,
                scope = "atomic-counter-checkout-control-10",
                sourceRevision = cfg("pos.checkoutDepth.sourceRevision", "POS_CHECKOUT_DEPTH_SOURCE_REVISION", "local")!!,
                sourceTree = cfg("pos.checkoutDepth.sourceTree", "POS_CHECKOUT_DEPTH_SOURCE_TREE", "local")!!,
                logProgress = false,
                settledCheckpointOperational = true,
                atomicCounterCheckout = true,
            )
            assertEquals(3, report.matrix.size)
            val byMode = report.matrix.associateBy { it.mode }
            assertEquals(1, byMode.getValue("warm").distinctProcesses)
            assertEquals(1, byMode.getValue("same").distinctProcesses)
            assertEquals(2, byMode.getValue("fresh").distinctProcesses)
            assertNotEquals(byMode.getValue("fresh").parentPid, byMode.getValue("fresh").probePid)
            for (row in report.matrix) {
                assertTrue(row.exactFinalizationReplayVerified, "${row.mode}: replay verification failed")
                assertTrue(row.receiptVerified, "${row.mode}: receipt verification failed")
                assertTrue(row.cashSessionTotalsVerified, "${row.mode}: cash totals verification failed")
                assertTrue(row.stockTotalsVerified, "${row.mode}: stock totals verification failed")
                assertEquals(0L, row.closedWalBytes, "${row.mode}: expected closed_wal_bytes == 0")
                assertTrue((row.databaseBytes ?: 0L) > 0L, "${row.mode}: expected database_bytes > 0")
            }
        } finally {
            root.toFile().deleteRecursively()
        }
    }

    @Test
    fun checkoutReopenDepthConfiguredMatrix(): Unit = runBlocking {
        assumeTrue("Linux POSIX test OS required", System.getProperty("os.name") == "Linux")
        assumeTrue(
            "Opt-in via -Dpos.checkoutDepth.run=true or POS_CHECKOUT_DEPTH_RUN=true",
            cfgBool("pos.checkoutDepth.run", "POS_CHECKOUT_DEPTH_RUN", false),
        )
        val targetPaidSales = cfg("pos.checkoutDepth.priorPaidSales", "POS_CHECKOUT_DEPTH_PRIOR_PAID_SALES", "10")!!.toInt()
        val targetSettledRefunds = cfg("pos.checkoutDepth.priorSettledRefunds", "POS_CHECKOUT_DEPTH_PRIOR_SETTLED_REFUNDS", "0")!!.toInt()
        val seedOnly = cfgBool("pos.checkoutDepth.seedOnly", "POS_CHECKOUT_DEPTH_SEED_ONLY", false)
        val preserveStore = cfgBool("pos.checkoutDepth.preserveStore", "POS_CHECKOUT_DEPTH_PRESERVE_STORE", false)
        val enforceSla = cfgBool("pos.checkoutDepth.enforceSla", "POS_CHECKOUT_DEPTH_ENFORCE_SLA", true)
        val freshMaxMs = cfg("pos.checkoutDepth.freshMaxMs", "POS_CHECKOUT_DEPTH_FRESH_MAX_MS", "4000")!!.toDouble()
        val settledCheckpointOperational = cfgBool(
            "pos.checkoutDepth.settledCheckpointOperational",
            "POS_CHECKOUT_DEPTH_SETTLED_CHECKPOINT_OPERATIONAL",
            true,
        )
        val modes = cfg("pos.checkoutDepth.modes", "POS_CHECKOUT_DEPTH_MODES", "same,warm,fresh")!!
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        val explicitStore = cfg("pos.checkoutDepth.storeDir", "POS_CHECKOUT_DEPTH_STORE_DIR")?.let(Path::of)
        val reportPath = cfg("pos.checkoutDepth.reportPath", "POS_CHECKOUT_DEPTH_REPORT_PATH")?.let(Path::of)
        val scope = cfg("pos.checkoutDepth.scope", "POS_CHECKOUT_DEPTH_SCOPE")
            ?: "checkout-reopen-depth-${targetPaidSales}paid-${targetSettledRefunds}refund"
        val atomicCounterCheckout = cfgBool(
            "pos.checkoutDepth.atomicCounterCheckout",
            "POS_CHECKOUT_DEPTH_ATOMIC_COUNTER_CHECKOUT",
            false,
        ) || scope.contains("atomic", ignoreCase = true)
        val sourceRevision = cfg("pos.checkoutDepth.sourceRevision", "POS_CHECKOUT_DEPTH_SOURCE_REVISION", "local")!!
        val sourceTree = cfg("pos.checkoutDepth.sourceTree", "POS_CHECKOUT_DEPTH_SOURCE_TREE", "local")!!

        val tempWorkRoot = Files.createTempDirectory(
            Path.of(System.getProperty("user.home")),
            "pos-checkout-depth-work-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        )
        val storeDir = explicitStore ?: tempWorkRoot.resolve("store")
        try {
            val report = CheckoutReopenDepthEngine.executeMatrix(
                workRoot = tempWorkRoot,
                storeDir = storeDir,
                targetPaidSales = targetPaidSales,
                targetSettledRefunds = targetSettledRefunds,
                modes = modes,
                seedOnly = seedOnly,
                preserveStore = preserveStore,
                scope = scope,
                sourceRevision = sourceRevision,
                sourceTree = sourceTree,
                logProgress = true,
                settledCheckpointOperational = settledCheckpointOperational,
                atomicCounterCheckout = atomicCounterCheckout,
            )
            val json = CheckoutReopenDepthEngine.prettyJson.encodeToString(DepthMatrixReport.serializer(), report)
            if (reportPath != null) {
                reportPath.parent?.let { Files.createDirectories(it) }
                Files.writeString(reportPath, json + "\n")
            }
            if (!seedOnly) {
                for (row in report.matrix) {
                    assertTrue(row.exactFinalizationReplayVerified, "${row.mode}: replay verification failed")
                    assertTrue(row.receiptVerified, "${row.mode}: receipt verification failed")
                    assertTrue(row.cashSessionTotalsVerified, "${row.mode}: cash totals verification failed")
                    assertTrue(row.stockTotalsVerified, "${row.mode}: stock totals verification failed")
                    assertEquals(0L, row.closedWalBytes, "${row.mode}: expected closed_wal_bytes == 0")
                    assertTrue((row.databaseBytes ?: 0L) > 0L, "${row.mode}: expected database_bytes > 0")
                    if (row.mode == "fresh") {
                        assertEquals(2, row.distinctProcesses)
                        assertNotEquals(row.parentPid, row.probePid)
                    }
                }
                if (enforceSla) {
                    assertTrue(report.matrix.isNotEmpty(), "Checkout depth matrix produced no probe rows:\n$json")
                    for (row in report.matrix) {
                        val budgetMs = if (row.mode == "fresh") freshMaxMs else 3_000.0
                        assertTrue(
                            row.checkoutMs <= budgetMs,
                            "Checkout depth matrix mode=${row.mode} exceeded ${budgetMs}ms SLA (${row.checkoutMs}ms):\n$json",
                        )
                    }
                }
            }
        } finally {
            tempWorkRoot.toFile().deleteRecursively()
        }
    }
}

@Serializable
internal data class DepthRefundableSaleRef(
    val saleId: String,
    val portionAId: String,
    val originalPaymentId: String,
)

@Serializable
internal data class DepthCheckpointState(
    val organizationId: String,
    val companyId: String,
    val branchId: String,
    val deviceId: String,
    val firstActorId: String,
    val unitId: String,
    val warehouseId: String,
    val drawerId: String,
    val cashSessionId: String,
    val skuAId: String,
    val skuBId: String,
    val openingUnitsA: Long,
    val openingUnitsB: Long,
    val openingValueA: Long,
    val openingValueB: Long,
    val openingCashMinor: Long,
    val stableVolumeId: String,
    val bootSequence: Long,
    val priorPaidSales: Int,
    val priorSettledRefunds: Int,
    val priorDurableCommands: Long,
    val refundableSales: List<DepthRefundableSaleRef>,
)

@Serializable
internal data class DepthStagesMs(
    val create: Long,
    val begin: Long,
    val start: Long,
    val capture: Long,
    val apply: Long,
    val finalize: Long,
    @SerialName("receipt/1") val receipt1: Long,
)

@Serializable
internal data class DepthProbeRow(
    @SerialName("prior_paid_sales") val priorPaidSales: Int,
    @SerialName("prior_settled_refunds") val priorSettledRefunds: Int,
    @SerialName("prior_durable_commands") val priorDurableCommands: Long,
    val mode: String,
    @SerialName("checkout_ms") val checkoutMs: Double,
    @SerialName("open_and_sign_in_ms") val openAndSignInMs: Double?,
    @SerialName("within_1_to_3_seconds") val within1To3Seconds: Boolean,
    @SerialName("stages_ms") val stagesMs: DepthStagesMs,
    @SerialName("distinct_processes") val distinctProcesses: Int,
    @SerialName("parent_pid") val parentPid: Long,
    @SerialName("probe_pid") val probePid: Long,
    @SerialName("database_bytes") val databaseBytes: Long?,
    @SerialName("closed_wal_bytes") val closedWalBytes: Long,
    @SerialName("exact_finalization_replay_verified") val exactFinalizationReplayVerified: Boolean,
    @SerialName("receipt_verified") val receiptVerified: Boolean,
    @SerialName("cash_session_totals_verified") val cashSessionTotalsVerified: Boolean,
    @SerialName("stock_totals_verified") val stockTotalsVerified: Boolean,
)

@Serializable
internal data class DepthMatrixReport(
    val classification: String,
    val scope: String,
    @SerialName("source_revision") val sourceRevision: String,
    @SerialName("source_tree") val sourceTree: String,
    val matrix: List<DepthProbeRow>,
    @SerialName("all_within_3_seconds") val allWithin3Seconds: Boolean,
)

/**
 * Genuine POSIX + persistent software key custody test OS supporting deterministic boot-session
 * rollover on every reopen using real unmodified kernel `(st_dev, st_ino)` file identities.
 */
private class DepthLinuxOriginalOs(
    root: Path,
    private val stableVolumeId: String,
    private var bootSequence: Long,
) : DesktopOriginalOs {
    private val data = LanProcessNativeSupport.privateDirectory(root.resolve("native-data"))
    private val linuxFiles = LinuxPosixTestFiles(data.toString())
    override val files: DesktopFiles = object : DesktopFiles by linuxFiles {
        override fun volumeUuid(handle: DesktopHandle): String = stableVolumeId
        override fun openDirectory(path: String): DesktopHandle {
            val retained = linuxFiles.openDirectory(path)
            return object : DesktopHandle by retained {
                override fun sync() {
                    java.nio.channels.FileChannel.open(
                        Path.of(path),
                        java.nio.file.StandardOpenOption.READ,
                        java.nio.file.LinkOption.NOFOLLOW_LINKS,
                    ).use { it.force(true) }
                }
            }
        }
    }
    override val platform = SelfOwnedNativePlatformV2.MACOS
    override val custody: DesktopKeyCustody = LanPersistentSoftwareCustody(root.resolve("software-keys"))
    override val keySecurity = SelfOwnedNativeSecurityV1.SOFTWARE
    override val supportedProtections = setOf(SelfOwnedKeyProtectionV1.OS_ISOLATED)
    private val identities = LanPersistentIdentityStore(root.resolve("sdk-identities"))

    fun currentBootSequence(): Long = bootSequence
    fun nextBoot(): Long = ++bootSequence

    override fun observeInstalledTarget(): SelfOwnedNativeInstalledTargetBindingV1 = when (val binding =
        SelfOwnedInstalledTargetBindingV1.accept(
            SelfOwnedInstalledIdentityFactoryV2.MACOS_SERVICE,
            LanProcessNativeSupport.masterIdentity,
        )) {
        is SelfOwnedInstalledIdentityResultV2.Data -> binding.value as? SelfOwnedNativeInstalledTargetBindingV1
            ?: error("Native installed identity required")
        is SelfOwnedInstalledIdentityResultV2.Refused -> error("Invalid test installed identity")
    }

    override fun observeBootSession(): SelfOwnedNativeBootSessionV2 =
        SelfOwnedNativeBootSessionV2.Mac(
            UUID.nameUUIDFromBytes("pos-checkout-depth-boot:$stableVolumeId:$bootSequence".toByteArray()).toString(),
        )

    override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.MacUid(files.ownerName.toInt())
    override fun elapsedMillis(): Long = elapsedRealtimeNanos() / 1_000_000
    override fun elapsedRealtimeNanos(): Long = LanProcessNativeSupport.elapsedNanos()
    override fun info(message: String) {}
    override fun warn(message: String) {}
    override fun openSdkIdentityStore(profile: SelfOwnedNativeProfileV1): JvmSecureIdentityStore = identities
}

internal object CheckoutReopenDepthEngine {
    val prettyJson = Json {
        prettyPrint = true
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    private const val HEAD_LOGIN = "head.one"
    private const val HEAD_PASSWORD = "synthetic-head-pass-2026"
    private const val INSTALLER_LOGIN = "installer.one"
    private const val INSTALLER_PASSWORD = "synthetic-installer-pass-2026"
    private const val OWNER_LOGIN = "owner.one"
    private const val OWNER_PASSWORD = "synthetic-owner-pass-2026"
    private const val PRICE_A_STR = "12"
    private const val PRICE_B_STR = "3.50"
    private const val PRICE_A_MINOR = 1_200L
    private const val PRICE_B_MINOR = 350L
    private const val SALE_PAYABLE_MINOR = PRICE_A_MINOR + 2L * PRICE_B_MINOR // 1_900
    private const val CASH_RECEIVED_MINOR = 2_000L
    private const val CASH_CHANGE_MINOR = 100L
    private const val UNIT_COST_A_MINOR = 500L
    private const val UNIT_COST_B_MINOR = 100L
    private const val OPENING_UNITS_A = 200_000L
    private const val OPENING_UNITS_B = 400_000L
    private const val OPENING_VALUE_A = OPENING_UNITS_A * UNIT_COST_A_MINOR
    private const val OPENING_VALUE_B = OPENING_UNITS_B * UNIT_COST_B_MINOR
    private const val OPENING_CASH_MINOR = 1_000_000_000L
    private const val CHECKPOINT_FILE = "depth-checkpoint.json"
    private val effectiveFrom = UtcInstant.parseCanonical("2026-08-01T00:00:00Z")

    private val OWNER_ACTIONS = setOf(
        SecurityAction.CATALOG_READ,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.INVENTORY_COST_READ,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_CLOSE,
        SecurityAction.CASH_CONFIGURE,
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_READ,
        SecurityAction.ORDER_EDIT,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.OPERATION_RESULT_RECOVERY,
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
        SecurityAction.DEVICE_ADMINISTRATION,
        SecurityAction.CATALOG_ACTIVATE,
        SecurityAction.WAREHOUSE_CONFIGURE,
        SecurityAction.OPENING_INVENTORY_APPROVE,
        SecurityAction.INVENTORY_ADJUST,
        SecurityAction.RETURN_RECEIPT_LOOKUP,
        SecurityAction.RETURN_CLAIM,
        SecurityAction.RETURN_ACCEPT,
        SecurityAction.CUSTOMER_RECEIPT_RECORD,
        SecurityAction.REFUND_RECORD,
        SecurityAction.REFUND_RESOLVE,
    )

    private class OpenedMaster(
        val storeRoot: Path,
        val os: DepthLinuxOriginalOs,
        val factory: DesktopSelfOwnedMasterServiceFactory,
        val service: AndroidSelfOwnedMasterService,
        val runtime: DesktopLocalBranchRuntime,
        val publications: LocalCompanyBusinessPublications,
        val endpoint: LocalMasterClient,
        var tokens: LocalSessionTokens,
        var credentials: LocalGatewayCredentials,
        var uiSession: BranchUiSession,
    ) {
        suspend fun refreshSessions() {
            val connectionId = checkNotNull(service.localConnectionId)
            try { endpoint.logout(credentials) } catch (_: Throwable) {}
            try { tokens.destroy() } catch (_: Throwable) {}
            try { uiSession.logout() } catch (_: Throwable) {}
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(connectionId, LocalLoginIdentifier(OWNER_LOGIN), OWNER_PASSWORD.toCharArray()),
            )
            tokens = auth.tokens
            credentials = LocalGatewayCredentials(connectionId, auth.tokens.access)
            val uiSignIn = assertIs<SignInResult.Authenticated<*>>(
                runtime.branchGateway.signIn(OWNER_LOGIN, OWNER_PASSWORD.toCharArray(), false),
            )
            uiSession = uiSignIn.session as BranchUiSession
        }

        suspend fun close() {
            withContext(NonCancellable) {
                var closeError: Throwable? = null
                try { endpoint.logout(credentials) } catch (t: Throwable) { closeError = t }
                try { uiSession.logout() } catch (_: Throwable) {}
                try { tokens.destroy() } catch (t: Throwable) { if (closeError == null) closeError = t }
                try { runtime.close() } catch (t: Throwable) { if (closeError == null) closeError = t }
                val quiesced = service.quiesceAndClose()
                assertTrue(quiesced, "Native master quiesceAndClose must succeed (priorCloseError=$closeError)")
                if (closeError != null) throw closeError
            }
        }
    }

    private fun round3(ms: Double): Double = (ms * 1000.0).roundToLong() / 1000.0
    private fun id(): DomainId = DomainId.random()
    private fun op(): OperationId = OperationId.random()
    private fun money(minor: Long): Money = Money(Currency.EGP, minor)
    private fun qty(unit: DomainId, units: Long): Quantity = Quantity(unit, units, 0)
    private fun now(): UtcInstant = UtcInstant(Clock.System.now())

    private fun committed(reply: MutationReply): MutationReply.Recorded {
        val reason = (reply as? MutationReply.Deferred)?.reason
        val recorded = assertIs<MutationReply.Recorded>(reply, "Expected Recorded mutation reply, got: $reply (deferredReason=$reason)")
        assertTrue(recorded.committed, "Mutation rejected: code=${recorded.code}, body=${recorded.result.copyBytes().decodeToString()}")
        return recorded
    }

    private fun checkpointFile(storeRoot: Path): Path = storeRoot.resolve(CHECKPOINT_FILE)

    internal fun readCheckpoint(storeRoot: Path): DepthCheckpointState =
        prettyJson.decodeFromString(DepthCheckpointState.serializer(), Files.readString(checkpointFile(storeRoot)))

    private fun writeCheckpoint(storeRoot: Path, state: DepthCheckpointState) {
        Files.writeString(checkpointFile(storeRoot), prettyJson.encodeToString(DepthCheckpointState.serializer(), state) + "\n")
    }

    private fun measureStorageBytes(storeRoot: Path): Pair<Long, Long> {
        var dbBytes = 0L
        var walBytes = 0L
        if (!Files.exists(storeRoot)) return 0L to 0L
        Files.walk(storeRoot).use { stream ->
            stream.filter { Files.isRegularFile(it) }.forEach { path ->
                val name = path.fileName.toString()
                val size = Files.size(path)
                when {
                    name.endsWith("-wal") -> walBytes += size
                    name.endsWith(".db") -> dbBytes += size
                }
            }
        }
        return dbBytes to walBytes
    }

    private fun findMasterDatabaseFile(storeRoot: Path): Path {
        Files.walk(storeRoot).use { stream ->
            return stream
                .filter { Files.isRegularFile(it) && it.fileName.toString() == "master.db" }
                .sorted(Comparator.comparingLong<Path> { Files.size(it) }.reversed())
                .findFirst()
                .orElseThrow { IllegalStateException("No master.db Room SQLite file found under $storeRoot") }
        }
    }

    private fun queryOperationCountsAndMaxSequence(storeRoot: Path, operationId: OperationId): Pair<Map<String, Long>, Long> {
        val dbFile = findMasterDatabaseFile(storeRoot)
        val connection = BundledSQLiteDriver().open(dbFile.toString())
        try {
            val counts = linkedMapOf<String, Long>()
            for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
                connection.prepare("SELECT COUNT(*) FROM $table WHERE operationId = ?").use { stmt ->
                    stmt.bindText(1, operationId.value)
                    assertTrue(stmt.step())
                    counts[table] = stmt.getLong(0)
                }
            }
            val maxSeq = connection.prepare("SELECT COALESCE(MAX(sequence), 0) FROM operation_result").use { stmt ->
                assertTrue(stmt.step())
                stmt.getLong(0)
            }
            return counts to maxSeq
        } finally {
            connection.close()
        }
    }

    private fun queryMaxSequence(storeRoot: Path): Long {
        val dbFile = findMasterDatabaseFile(storeRoot)
        val connection = BundledSQLiteDriver().open(dbFile.toString())
        try {
            return connection.prepare("SELECT COALESCE(MAX(sequence), 0) FROM operation_result").use { stmt ->
                assertTrue(stmt.step())
                stmt.getLong(0)
            }
        } finally {
            connection.close()
        }
    }

    private fun <T> withProvisioner(os: DepthLinuxOriginalOs, block: (SelfOwnedDesktopProvisionerV2) -> T): T {
        val profile = SelfOwnedNativeProfileV1.LIVE
        val platform = DesktopSelfOwnedOriginalPlatform(os)
        val work = AndroidOwnedInstallationWork(
            checkNotNull(AndroidProvisionerProcessLease.acquire(profile)),
            platform.process,
        )
        try {
            val environment = platform.captureEnvironment(work, profile, preparation = true)
            val registry = platform.provisionerRegistry(environment, work)
            registry.openNative()
            try {
                return block(
                    SelfOwnedDesktopProvisionerV2(
                        environment,
                        registry as SelfOwnedProvisionerRegistryStoreV2,
                        platform.provisionerKeys(environment, registry, work),
                        work,
                    ),
                )
            } finally {
                registry.closeNative()
            }
        } finally {
            runBlocking { withTimeout(30_000L) { work.requestClose { }.await() } }
        }
    }

    private suspend fun installFreshStore(storeRoot: Path): DepthCheckpointState {
        LanProcessNativeSupport.privateDirectory(storeRoot)
        val stableVolumeId = UUID.randomUUID().toString()
        val os = DepthLinuxOriginalOs(storeRoot, stableVolumeId, bootSequence = 1L)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)

        val founding = LocalCompanyFoundingFactsV1(
            SelfOwnedCompanyFactsV1("Synthetic Depth Company", "Synthetic Installer", INSTALLER_LOGIN, SelfOwnedKeyProtectionV1.OS_ISOLATED),
            "Synthetic Head",
            HEAD_LOGIN,
            LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
            LocalCompanyHeadPurposeV1.entries.toSet(),
        )
        val company = withProvisioner(os) { p ->
            p.completeNewCompanyAndHead(
                p.prepareNewCompanyAndHead(founding),
                INSTALLER_PASSWORD.toCharArray(),
                HEAD_PASSWORD.toCharArray(),
            )
        }
        withProvisioner(os) { p ->
            p.issueOriginalPreparation(
                p.prepareOriginalBranch("Synthetic Depth Branch", company.rootFingerprint),
                INSTALLER_LOGIN,
                INSTALLER_PASSWORD.toCharArray(),
            )
        }
        val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
        val coordinates = prepared.context.materialAtOpen.coordinates
        prepared.context.close()

        val original = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(original.context)).service
        val grants = OWNER_ACTIONS.flatMap { action ->
            listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                PermissionGrant(
                    Permission(action, verb),
                    coordinates.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 10_000_000_000L), 10_000),
                    OwnerAccess.OWN_ONLY,
                    coordinates.firstActorId,
                )
            }
        }
        val account = LocalAccountProvisioning(
            coordinates.firstActorId,
            LocalLoginIdentifier(OWNER_LOGIN),
            ActivatedLocalPolicy(
                coordinates.scope,
                coordinates.firstActorId,
                Revision(0),
                grants,
                LocalSessionPolicy(4),
                ThrottlePolicy(),
                approvalPolicy = null,
            ),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            setOf(coordinates.deviceId),
        )
        val definition = installing.prepareOriginalDefinition(account, Revision(1)).definition
        var outcome = installing.installOriginal(
            definition,
            HEAD_LOGIN,
            HEAD_PASSWORD.toCharArray(),
            OWNER_PASSWORD.toCharArray(),
        )
        if (outcome == LocalMasterInstallationOutcome.AcknowledgementPending) {
            outcome = installing.resumeOriginalAcknowledgement()
        }
        assertIs<LocalMasterInstallationOutcome.Installed>(outcome)
        assertTrue(installing.quiesceAndClose())

        val unitId = id()
        val warehouseId = id()
        val drawerId = id()
        val cashSessionId = id()
        val skuAId = id()
        val skuBId = id()
        val opened = openOperational(storeRoot, os, enrolled = false)
        try {
            val compScope = CompanyScope(coordinates.scope.organizationId, coordinates.scope.companyId)
            val returnPromise = LocalRetailReturnPromiseV1(
                id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
            )
            suspend fun publish(proposal: CompanyBusinessPublicationProposal): CompanyBusinessPublicationOutput {
                val prep = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                    opened.publications.prepare(proposal),
                ).value
                val rev = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
                    opened.publications.review(prep.originalActionId),
                ).value
                return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
                    opened.publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray()),
                ).value
            }
            suspend fun cfg(req: LocalConfigurationRequestV1) = committed(
                opened.endpoint.execute(
                    opened.credentials,
                    MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(req)),
                ),
            )

            committed(opened.endpoint.execute(opened.credentials, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "depth.init")))
            for ((sku, code, price) in listOf(Triple(skuAId, "DEPTH-SKU-A", PRICE_A_STR), Triple(skuBId, "DEPTH-SKU-B", PRICE_B_STR))) {
                val pub = LocalPublishedSkuV1(
                    compScope, id(), sku, id(), Revision(1), Revision(1),
                    LocalNamesV1(code, "صنف اختبار"), code, emptyList(), unitId, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            id(), Revision(1), null, 0, qty(unitId, 1), effectiveFrom = effectiveFrom,
                            unitPrice = UnitPrice.parse(Currency.EGP, price), inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(unitId, Code.exact("EA"), UnitDimension.COUNT, 0)),
                    returnPromise = returnPromise,
                )
                val signed = publish(
                    CompanyBusinessPublicationProposal(
                        compScope, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                        pub.publicationId, sku, LocalConfigurationCodec.canonicalPublication(pub),
                    ),
                ).readNativeCompanySku()
                cfg(LocalConfigurationRequestV1.InstallCompanySku(signed))
            }
            val rights = LocalPublishedReturnRightsPolicy(
                compScope, id(), id(), Revision(1), "EG",
                "https://cpa.gov.eg/en-us/Consumer-Rights", "2026-11-14",
                listOf(LocalReturnRightsRule("SYNTHETIC", LocalReturnRightsReason.CHANGE_OF_MIND, LocalReturnRightsTreatment.RECEIPT_WINDOW, receiptWindowDays = 14)),
                "Synthetic continuing rights", "حقوق مستمرة اختبار",
            )
            val signedRights = publish(rights.toNativeCompanyReturnRightsProposal()).readNativeCompanyReturnRightsPolicy()
            committed(
                opened.endpoint.execute(
                    opened.credentials,
                    LocalReturnRightsActivationCodecV1.activate(
                        op(),
                        LocalActivateReturnRightsV1(Revision(0), LocalReturnRightsPublicationCodec.signedPublication(signedRights)),
                    ),
                ),
            )
            cfg(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Depth WH", "مخزن"), true)))
            cfg(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.CLOTHING, LocalSalesChannel.COUNTER, warehouseId, true)))
            val basis = id()
            val allowA = id()
            val allowB = id()
            cfg(
                LocalConfigurationRequestV1.ApproveReceiving(
                    LocalReceivingApprovalV1(
                        basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null,
                        listOf(
                            LocalApprovedStockLineV1(allowA, skuAId, warehouseId, qty(unitId, OPENING_UNITS_A), money(OPENING_VALUE_A), false),
                            LocalApprovedStockLineV1(allowB, skuBId, warehouseId, qty(unitId, OPENING_UNITS_B), money(OPENING_VALUE_B), false),
                        ),
                    ),
                ),
            )
            committed(
                opened.endpoint.execute(
                    opened.credentials,
                    LocalStockRelationalCommandsV2.opening(
                        op(),
                        LocalGoodsReceiptRequest(
                            id(), basis, Revision(0),
                            listOf(LocalStockItemVersion(skuAId, null), LocalStockItemVersion(skuBId, null)),
                            listOf(
                                LocalGoodsReceiptLine(id(), allowA, id(), skuAId, warehouseId, qty(unitId, OPENING_UNITS_A), null, null, null, LocalReceiptDisposition.RELEASED, money(OPENING_VALUE_A)),
                                LocalGoodsReceiptLine(id(), allowB, id(), skuBId, warehouseId, qty(unitId, OPENING_UNITS_B), null, null, null, LocalReceiptDisposition.RELEASED, money(OPENING_VALUE_B)),
                            ),
                            "depth.opening",
                        ),
                    ),
                ),
            )
            for (cashCmd in listOf(
                LocalCashRequestV1.ConfigureDrawer(drawerId, "Depth drawer", Currency.EGP),
                LocalCashRequestV1.ConfigureCustodian(coordinates.firstActorId),
                LocalCashRequestV1.Open(cashSessionId, drawerId, Revision(0), Revision(0), BusinessDate.parseCanonical("2026-08-01"), id(), money(OPENING_CASH_MINOR), LocalCashEvidenceV1(id(), now())),
            )) {
                committed(opened.endpoint.execute(opened.credentials, LocalSalesCommands.cash(op(), cashCmd)))
            }
        } finally {
            opened.close()
        }

        val (_, walAfterInit) = measureStorageBytes(storeRoot)
        assertEquals(0L, walAfterInit, "Expected closed_wal_bytes == 0 after store initialization")
        val maxSeq = queryMaxSequence(storeRoot)
        val initialState = DepthCheckpointState(
            organizationId = coordinates.scope.organizationId.value,
            companyId = coordinates.scope.companyId.value,
            branchId = coordinates.scope.branchId.value,
            deviceId = coordinates.deviceId.value,
            firstActorId = coordinates.firstActorId.value,
            unitId = unitId.value,
            warehouseId = warehouseId.value,
            drawerId = drawerId.value,
            cashSessionId = cashSessionId.value,
            skuAId = skuAId.value,
            skuBId = skuBId.value,
            openingUnitsA = OPENING_UNITS_A,
            openingUnitsB = OPENING_UNITS_B,
            openingValueA = OPENING_VALUE_A,
            openingValueB = OPENING_VALUE_B,
            openingCashMinor = OPENING_CASH_MINOR,
            stableVolumeId = stableVolumeId,
            bootSequence = os.currentBootSequence(),
            priorPaidSales = 0,
            priorSettledRefunds = 0,
            priorDurableCommands = maxSeq,
            refundableSales = emptyList(),
        )
        writeCheckpoint(storeRoot, initialState)
        return initialState
    }

    internal suspend fun tryOpenSettledCheckpointOperationalReturnsUnresolved(storeRoot: Path): Boolean {
        val state = readCheckpoint(storeRoot)
        val os = DepthLinuxOriginalOs(storeRoot, state.stableVolumeId, state.bootSequence)
        os.nextBoot()
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val reopened = when (val open = DesktopSelfOwnedInstallationOwner.open(os, profile)) {
            is SelfOwnedNativeOpenResult.Opened -> open
            is SelfOwnedNativeOpenResult.Unresolved -> return true
        }
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            reopened.context.readOriginalBusinessPublications(),
        ).value
        val purchasingPolicies = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPurchasingPolicies>>(
            reopened.context.readOriginalPurchasingPolicies(),
        ).value
        val signatures = NativeCompanyPublicationSignatureVerifier(publications.trust)
        val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
        val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
        val registry = LocalBranchCommerceRegistry(
            signatures,
            LocalCatalogReturnPolicySource(signatures),
            UnavailableSalesRecordingCapacity,
            UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical,
            purchasingPolicyTrust = purchasingPolicies.trust,
            nativePublications = publications,
        )
        return when (
            val opened = factory.fromSettledCheckpointOperational(
                reopened.context,
                registry.commands,
                registry.reads,
                physical,
                registry.nativeOriginalImports,
                registry.stockProjection,
                registry.historyProducer,
            )
        ) {
            is AndroidSelfOwnedMasterOpenResult.Unresolved -> true
            is AndroidSelfOwnedMasterOpenResult.Opened -> {
                val mode = opened.service.mode.value
                opened.service.quiesceAndClose()
                mode == LocalMasterLifecycleMode.UNRESOLVED
            }
        }
    }

    private suspend fun openOperational(
        storeRoot: Path,
        os: DepthLinuxOriginalOs,
        enrolled: Boolean,
        settledCheckpointOperational: Boolean = false,
    ): OpenedMaster {
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            reopened.context.readOriginalBusinessPublications(),
        ).value
        val purchasingPolicies = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPurchasingPolicies>>(
            reopened.context.readOriginalPurchasingPolicies(),
        ).value
        val signatures = NativeCompanyPublicationSignatureVerifier(publications.trust)
        val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
        val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
        val registry = LocalBranchCommerceRegistry(
            signatures,
            LocalCatalogReturnPolicySource(signatures),
            UnavailableSalesRecordingCapacity,
            UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical,
            purchasingPolicyTrust = purchasingPolicies.trust,
            nativePublications = publications,
        )
        val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
            if (settledCheckpointOperational) {
                factory.fromSettledCheckpointOperational(
                    reopened.context,
                    registry.commands,
                    registry.reads,
                    physical,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                )
            } else {
                factory.fromOriginalContext(
                    reopened.context,
                    registry.commands,
                    registry.reads,
                    physical,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                )
            },
            "Operational open failed",
        )
        assertEquals(LocalMasterLifecycleMode.OPERATIONAL, opened.service.mode.value, "Master must open in OPERATIONAL mode")
        val runtime = checkNotNull(
            DesktopLocalBranchRuntime.connectOriginal(
                factory.owner,
                opened.service,
                if (enrolled) LocalOriginalClientJournalAction.REOPEN_EXISTING else LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT,
                storage,
            ),
        )
        val endpoint = checkNotNull(opened.service.client)
        val connectionId = checkNotNull(opened.service.localConnectionId)
        val auth = assertIs<LocalAuthenticationResult.Authenticated>(
            endpoint.signIn(connectionId, LocalLoginIdentifier(OWNER_LOGIN), OWNER_PASSWORD.toCharArray()),
        )
        val credentials = LocalGatewayCredentials(connectionId, auth.tokens.access)
        val uiSignIn = assertIs<SignInResult.Authenticated<*>>(
            runtime.branchGateway.signIn(OWNER_LOGIN, OWNER_PASSWORD.toCharArray(), false),
        )
        return OpenedMaster(
            storeRoot = storeRoot,
            os = os,
            factory = factory,
            service = opened.service,
            runtime = runtime,
            publications = publications,
            endpoint = endpoint,
            tokens = auth.tokens,
            credentials = credentials,
            uiSession = uiSignIn.session as BranchUiSession,
        )
    }

    private suspend fun stagePhysical(session: BranchUiSession, request: LocalRetailPhysicalRequest): OperationId {
        val prepared = assertIs<LocalRetailPhysicalReply.Prepared>(session.retailPhysical.prepare(request))
        return assertIs<LocalRetailPhysicalReply.Staged>(session.retailPhysical.stage(prepared.value)).value.operationId
    }

    private data class ExecutedCheckout(
        val saleId: DomainId,
        val portionA: DomainId,
        val portionB: DomainId,
        val originalPaymentId: DomainId,
        val finalizeRequest: MutationRequest,
        val finalizeReply: MutationReply.Recorded,
        val receiptRequest: MutationRequest?,
        val receiptBody: LocalRetailCustomerReceiptRequestV1?,
        val receiptReply: MutationReply.Recorded?,
        val lastSequence: Long,
        val checkoutMs: Double,
        val stagesMs: DepthStagesMs,
    )

    private suspend fun executeAtomicCounterCheckout(
        opened: OpenedMaster,
        state: DepthCheckpointState,
        catalogRevision: Revision,
        recordPostCheckoutReceipt: Boolean,
    ): ExecutedCheckout {
        val unit = DomainId(state.unitId)
        val skuA = DomainId(state.skuAId)
        val skuB = DomainId(state.skuBId)
        val cash = DomainId(state.cashSessionId)
        val orderId = id()
        val collectionId = id()
        val reservationId = id()
        val saleId = id()
        val issueId = id()
        val attemptId = id()
        val portionA = id()
        val portionB = id()

        val currentCashRev = assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(
                assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload,
            ),
        ).session.revision

        val totalMark = TimeSource.Monotonic.markNow()

        // 1. create
        val mCreate = TimeSource.Monotonic.markNow()
        val selection = LocalOrderSelectionV1(
            LocalSalesActivity.CLOTHING,
            LocalSalesChannel.COUNTER,
            Currency.EGP,
            catalogRevision,
            listOf(
                LocalOrderLineV1(id(), portionA, skuA, qty(unit, 1)),
                LocalOrderLineV1(id(), portionB, skuB, qty(unit, 2)),
            ),
        )
        committed(opened.endpoint.execute(opened.credentials, LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(orderId, selection))))
        val createMs = mCreate.elapsedNow().toLong(DurationUnit.MILLISECONDS)

        // 2. atomic counter checkout (reserve + cash attestation + cash session + issue + PaidSale + Entitlement)
        val mAtomic = TimeSource.Monotonic.markNow()
        val atomicReq = LocalCollectionStockCodecV2.command(
            op(),
            LocalCollectionStockRequestV2.AtomicCounterCheckout(
                orderId = orderId,
                expectedOrderRevision = Revision(0),
                sessionId = cash,
                expectedSessionRevision = currentCashRev,
                collectionId = collectionId,
                reservationId = reservationId,
                saleId = saleId,
                issueId = issueId,
                payment = LocalAtomicCounterPaymentV2.Cash(
                    attemptId = attemptId,
                    received = money(CASH_RECEIVED_MINOR),
                    change = money(CASH_CHANGE_MINOR),
                    evidence = LocalCashEvidenceV1(id(), now()),
                ),
            ),
        )
        val atomicReply = committed(opened.endpoint.execute(opened.credentials, atomicReq))
        val atomicMs = mAtomic.elapsedNow().toLong(DurationUnit.MILLISECONDS)

        val totalMs = round3(totalMark.elapsedNow().toDouble(DurationUnit.MILLISECONDS))

        // Optional post-checkout receipt verification (outside the 2-commit counter checkout timing).
        var receiptReq: MutationRequest? = null
        var receiptBody: LocalRetailCustomerReceiptRequestV1? = null
        var receiptReply: MutationReply.Recorded? = null
        var lastSeq = atomicReply.sequence.value
        if (recordPostCheckoutReceipt) {
            val sortedPortions = listOf(
                LocalRetailCustomerReceiptPortionV1(portionA, qty(unit, 1)),
                LocalRetailCustomerReceiptPortionV1(portionB, qty(unit, 2)),
            ).sortedBy { it.portionId.value }
            val body = LocalRetailCustomerReceiptRequestV1(
                saleId, Revision(0), now(), "Africa/Cairo",
                LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
                sortedPortions,
            )
            val req = LocalRetailCustomerReceiptCodec.command(op(), body)
            val reply = committed(opened.endpoint.execute(opened.credentials, req))
            receiptReq = req
            receiptBody = body
            receiptReply = reply
            lastSeq = reply.sequence.value
        }

        return ExecutedCheckout(
            saleId = saleId,
            portionA = portionA,
            portionB = portionB,
            originalPaymentId = attemptId,
            finalizeRequest = atomicReq,
            finalizeReply = atomicReply,
            receiptRequest = receiptReq,
            receiptBody = receiptBody,
            receiptReply = receiptReply,
            lastSequence = lastSeq,
            checkoutMs = totalMs,
            stagesMs = DepthStagesMs(createMs, 0L, 0L, 0L, 0L, atomicMs, 0L),
        )
    }

    private suspend fun executePaidSaleCheckout(
        opened: OpenedMaster,
        state: DepthCheckpointState,
        catalogRevision: Revision,
    ): ExecutedCheckout {
        val unit = DomainId(state.unitId)
        val skuA = DomainId(state.skuAId)
        val skuB = DomainId(state.skuBId)
        val cash = DomainId(state.cashSessionId)
        val orderId = id()
        val collectionId = id()
        val reservationId = id()
        val saleId = id()
        val portionA = id()
        val portionB = id()

        val currentCashRev = assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(
                assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload,
            ),
        ).session.revision

        val totalMark = TimeSource.Monotonic.markNow()

        // 1. create
        val mCreate = TimeSource.Monotonic.markNow()
        val selection = LocalOrderSelectionV1(
            LocalSalesActivity.CLOTHING,
            LocalSalesChannel.COUNTER,
            Currency.EGP,
            catalogRevision,
            listOf(
                LocalOrderLineV1(id(), portionA, skuA, qty(unit, 1)),
                LocalOrderLineV1(id(), portionB, skuB, qty(unit, 2)),
            ),
        )
        committed(opened.endpoint.execute(opened.credentials, LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.CreateOrder(orderId, selection))))
        val createMs = mCreate.elapsedNow().toLong(DurationUnit.MILLISECONDS)

        // 2. begin
        val mBegin = TimeSource.Monotonic.markNow()
        committed(
            opened.endpoint.execute(
                opened.credentials,
                LocalCollectionStockCodecV2.command(op(), LocalCollectionStockRequestV2.Begin(orderId, Revision(0), cash, currentCashRev, collectionId, reservationId)),
            ),
        )
        val beginMs = mBegin.elapsedNow().toLong(DurationUnit.MILLISECONDS)

        // 3. start + 4. capture + 5. apply
        val lifetime = LocalRetailPhysicalLifetime()
        val startMs: Long
        val captureMs: Long
        val applyMs: Long
        val startOp: OperationId
        val applyOp: OperationId
        try {
            val mStart = TimeSource.Monotonic.markNow()
            startOp = stagePhysical(opened.uiSession, LocalRetailPhysicalRequest.Payment(collectionId))
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(
                opened.uiSession.retailPhysical.start(startOp, lifetime),
            ).value
            assertEquals(money(SALE_PAYABLE_MINOR), instruction.display.amount)
            val recordingOp = instruction.display.recordingOperationId
            startMs = mStart.elapsedNow().toLong(DurationUnit.MILLISECONDS)

            val mCapture = TimeSource.Monotonic.markNow()
            val observation = LocalRetailObservation.CashReceived(
                LocalRetailEvidence(id(), now()),
                money(CASH_RECEIVED_MINOR),
                money(CASH_CHANGE_MINOR),
            )
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(instruction.capture(observation))
            withTimeout(90_000L) {
                while (true) {
                    val prog = opened.uiSession.retailPhysical.recover(recordingOp)
                    if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(10)
                }
            }
            captureMs = mCapture.elapsedNow().toLong(DurationUnit.MILLISECONDS)

            val mApply = TimeSource.Monotonic.markNow()
            applyOp = stagePhysical(opened.uiSession, LocalRetailPhysicalRequest.Apply(recordingOp, LocalRetailObservationPhase.ORIGINAL))
            val paid = assertIs<LocalRetailPhysicalReply.Progress>(opened.uiSession.retailPhysical.continueSql(applyOp)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, paid.state)
            applyMs = mApply.elapsedNow().toLong(DurationUnit.MILLISECONDS)
        } finally {
            lifetime.deny()
        }

        // 6. finalize (uses the exact order/collection/reservation revisions established by create/begin/start/apply)
        val mFinalize = TimeSource.Monotonic.markNow()
        val finalizeReq = LocalCollectionStockCodecV2.command(
            op(),
            LocalCollectionStockRequestV2.Finalize(
                orderId, Revision(1), collectionId, Revision(2),
                Revision(1), saleId, id(),
            ),
        )
        val finalizeReply = committed(opened.endpoint.execute(opened.credentials, finalizeReq))
        val finalizeMs = mFinalize.elapsedNow().toLong(DurationUnit.MILLISECONDS)

        // 7. receipt/1 (both original issue portions in deterministic sorted order)
        val mReceipt = TimeSource.Monotonic.markNow()
        val sortedPortions = listOf(
            LocalRetailCustomerReceiptPortionV1(portionA, qty(unit, 1)),
            LocalRetailCustomerReceiptPortionV1(portionB, qty(unit, 2)),
        ).sortedBy { it.portionId.value }
        val receiptBody = LocalRetailCustomerReceiptRequestV1(
            saleId, Revision(0), now(), "Africa/Cairo",
            LocalRetailCustomerReceiptObservationV1.CUSTOMER_RECEIVED_AT_COUNTER,
            sortedPortions,
        )
        val receiptReq = LocalRetailCustomerReceiptCodec.command(op(), receiptBody)
        val receiptReply = committed(opened.endpoint.execute(opened.credentials, receiptReq))
        val receiptMs = mReceipt.elapsedNow().toLong(DurationUnit.MILLISECONDS)

        val totalMs = round3(totalMark.elapsedNow().toDouble(DurationUnit.MILLISECONDS))

        // Post-checkout UI workflow acknowledgements (outside the 7 checkout stages).
        assertIs<LocalAcknowledgementResult.Acknowledged>(opened.uiSession.workflows.acknowledgeRecorded(startOp))
        assertIs<LocalAcknowledgementResult.Acknowledged>(opened.uiSession.workflows.acknowledgeRecorded(applyOp))

        val paidSale = assertIs<LocalCollectionReadResultV1.PaidSale>(
            LocalCollectionReadCodec.decode(
                assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalCollectionReadCodec.request(LocalCollectionQueryV1.PaidSale(saleId)))).payload,
            ),
        ).value
        val originalPaymentId = paidSale.tenders.single().originalPaymentId

        return ExecutedCheckout(
            saleId = saleId,
            portionA = portionA,
            portionB = portionB,
            originalPaymentId = originalPaymentId,
            finalizeRequest = finalizeReq,
            finalizeReply = finalizeReply,
            receiptRequest = receiptReq,
            receiptBody = receiptBody,
            receiptReply = receiptReply,
            lastSequence = receiptReply.sequence.value,
            checkoutMs = totalMs,
            stagesMs = DepthStagesMs(createMs, beginMs, startMs, captureMs, applyMs, finalizeMs, receiptMs),
        )
    }

    private suspend fun executeSettledRefund(
        opened: OpenedMaster,
        state: DepthCheckpointState,
        target: DepthRefundableSaleRef,
    ): Long {
        val unit = DomainId(state.unitId)
        val saleId = DomainId(target.saleId)
        val portionAId = DomainId(target.portionAId)
        val originalPaymentId = DomainId(target.originalPaymentId)
        val caseId = id()
        val returnId = id()

        val claimedAt = now()
        val facts = LocalReturnCaseFactsV1(
            LocalReturnClaimFactsV1(saleId, portionAId, qty(unit, 1), null, claimedAt, "depth.return", LocalCashEvidenceV1(id(), claimedAt)),
            "UNCHANGED", LocalReturnRequestedRemedyV1.REFUND, "Africa/Cairo", LocalReturnClaimReasonV1.CHANGE_OF_MIND,
        )
        committed(opened.endpoint.execute(opened.credentials, LocalReturnCaseCommandCodecV1.command(op(), LocalReturnCaseRequestV1.Record(caseId, facts))))
        committed(
            opened.endpoint.execute(
                opened.credentials,
                LocalReturnCaseCommandCodecV1.command(
                    op(),
                    LocalReturnCaseRequestV1.AppendReceiptEvidence(
                        caseId, Revision(0),
                        LocalReturnCaseReceiptBindingV1(saleId, portionAId, qty(unit, 1), LocalCashEvidenceV1(id(), now())),
                    ),
                ),
            ),
        )
        val inspectedAt = now()
        val qualifyCmd = LocalReturnCaseCommandCodecV1.command(
            op(),
            LocalReturnCaseRequestV1.Qualify(
                caseId, Revision(1), Revision(0),
                ordinaryInspection = LocalReturnOrdinaryInspectionV1(LocalReturnInspectionConditionV1.UNCHANGED, LocalCashEvidenceV1(id(), inspectedAt), inspectedAt.canonicalString()),
            ),
        )
        committed(opened.endpoint.execute(opened.credentials, qualifyCmd))
        committed(
            opened.endpoint.execute(
                opened.credentials,
                LocalReturnCaseCommandCodecV1.command(
                    op(),
                    LocalReturnCaseRequestV1.Accept(
                        caseId, Revision(2), qualifyCmd.operationId, Revision(0), Revision(0),
                        returnId, LocalReturnDispositionV1.INSPECTED_SELLABLE, LocalCashEvidenceV1(id(), now()),
                    ),
                ),
            ),
        )
        val returnStock = assertIs<LocalReturnStockReadResultV1.Original>(
            LocalReturnStockReadCodecV1.decode(
                assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalReturnStockReadCodecV1.request(LocalReturnStockQueryV1(saleId, caseId, returnId)))).payload,
            ),
        )
        val allocId = returnStock.allocations.single().allocationId
        val stockReply = committed(
            opened.endpoint.execute(
                opened.credentials,
                LocalReturnStockCodecV1.request(
                    op(),
                    LocalReturnStockRequestV1(
                        saleId = saleId, caseId = caseId, returnId = returnId,
                        expectedCaseRevision = returnStock.caseRevision,
                        expectedDispositionRevision = returnStock.dispositionRevision,
                        acceptedQuantity = returnStock.acceptedQuantity,
                        expectedPostedQuantity = returnStock.postedQuantity,
                        issueId = returnStock.issueId,
                        expectedIssueRevision = returnStock.issueRevision,
                        restorationId = id(),
                        selections = listOf(LocalReturnStockSelectionV1(allocId, qty(unit, 1), LocalReturnStockCustodyV1.RELEASED)),
                        inspectionEvidence = LocalCashEvidenceV1(id(), now()),
                    ),
                ),
            ),
        )

        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val refundOp = stagePhysical(opened.uiSession, LocalRetailPhysicalRequest.Refund(saleId, caseId, returnId, originalPaymentId))
            val instruction = assertIs<LocalRetailPhysicalReply.Instruction>(
                opened.uiSession.retailPhysical.start(refundOp, lifetime),
            ).value
            val recOp = instruction.display.recordingOperationId
            assertIs<LocalRetailPhysicalCapture.CapturedInMemory>(
                instruction.capture(LocalRetailObservation.CashPaid(LocalRetailEvidence(id(), now()))),
            )
            withTimeout(90_000L) {
                while (true) {
                    val prog = opened.uiSession.retailPhysical.recover(recOp)
                    if (prog is LocalRetailPhysicalReply.Progress && prog.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) break
                    delay(10)
                }
            }
            val applyOp = stagePhysical(opened.uiSession, LocalRetailPhysicalRequest.Apply(recOp, LocalRetailObservationPhase.ORIGINAL))
            val applied = assertIs<LocalRetailPhysicalReply.Progress>(opened.uiSession.retailPhysical.continueSql(applyOp)).value
            assertEquals(LocalRetailDurableState.FINANCIALLY_APPLIED, applied.state)
            assertIs<LocalAcknowledgementResult.Acknowledged>(opened.uiSession.workflows.acknowledgeRecorded(refundOp))
            assertIs<LocalAcknowledgementResult.Acknowledged>(opened.uiSession.workflows.acknowledgeRecorded(applyOp))
        } finally {
            lifetime.deny()
        }
        return stockReply.sequence.value
    }

    private suspend fun verifyProbeInvariants(
        opened: OpenedMaster,
        state: DepthCheckpointState,
        executed: ExecutedCheckout,
        totalPaidSalesNow: Int,
        totalRefundsNow: Int,
    ): List<Boolean> {
        val scope = BranchScope(DomainId(state.organizationId), DomainId(state.companyId), DomainId(state.branchId))
        val actor = DomainId(state.firstActorId)
        val unit = DomainId(state.unitId)
        val skuA = DomainId(state.skuAId)
        val skuB = DomainId(state.skuBId)
        val cash = DomainId(state.cashSessionId)

        // 1. Exact finalization replay via lookup + idempotent execute.
        val finIdentity = OperationIdentity(
            scope.branchId,
            executed.finalizeRequest.operationId,
            actor,
            1,
            semanticDigest(scope, actor, executed.finalizeRequest.command, executed.finalizeRequest.payload).value,
        )
        val found = assertIs<LookupReply.Found>(opened.endpoint.lookup(opened.credentials, finIdentity)).result
        val replayed = committed(opened.endpoint.execute(opened.credentials, executed.finalizeRequest))
        val replayOk = found.sequence == executed.finalizeReply.sequence &&
            found.result == executed.finalizeReply.result &&
            replayed.replayed &&
            replayed.sequence == executed.finalizeReply.sequence &&
            replayed.result == executed.finalizeReply.result

        // 2. Customer receipt head & event integrity (both portions verified).
        val receiptReq = checkNotNull(executed.receiptRequest)
        val receiptBody = checkNotNull(executed.receiptBody)
        val head = assertIs<LocalRetailCustomerReceiptReadResultV1.Head>(
            LocalRetailCustomerReceiptReadCodec.decode(
                assertIs<ReadReply.Data>(
                    opened.endpoint.read(opened.credentials, LocalRetailCustomerReceiptReadCodec.request(LocalRetailCustomerReceiptQueryV1.Head(executed.saleId))),
                ).payload,
            ),
        ).value
        val event = assertIs<LocalRetailCustomerReceiptReadResultV1.Event>(
            LocalRetailCustomerReceiptReadCodec.decode(
                assertIs<ReadReply.Data>(
                    opened.endpoint.read(
                        opened.credentials,
                        LocalRetailCustomerReceiptReadCodec.request(LocalRetailCustomerReceiptQueryV1.Event(executed.saleId, receiptReq.operationId)),
                    ),
                ).payload,
            ),
        ).value
        val receiptOk = head.headRevision == Revision(1) &&
            head.eventCount == 1 &&
            head.recordedPortions == receiptBody.portions &&
            head.original.portions == receiptBody.portions &&
            event.sourceOperationId == executed.finalizeRequest.operationId &&
            event.portions == receiptBody.portions

        // 3. Cash session totals across ALL paid sales & settled refunds.
        val session = assertIs<LocalCashReadResultV1.Session>(
            LocalCashReadCodec.decode(
                assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalCashReadCodec.request(LocalCashQueryV1.Session(cash)))).payload,
            ),
        ).session
        val expectedReceived = totalPaidSalesNow.toLong() * CASH_RECEIVED_MINOR
        val expectedChange = totalPaidSalesNow.toLong() * CASH_CHANGE_MINOR
        val expectedRefunds = totalRefundsNow.toLong() * PRICE_A_MINOR
        val expectedCash = state.openingCashMinor + totalPaidSalesNow.toLong() * SALE_PAYABLE_MINOR - expectedRefunds
        val cashOk = session.expectedCash == money(expectedCash) &&
            session.received == money(expectedReceived) &&
            session.change == money(expectedChange) &&
            session.refunds == money(expectedRefunds)

        // 4. Stock quantities & carrying values across ALL paid sales & settled refunds.
        val expectedUnitsA = state.openingUnitsA - totalPaidSalesNow.toLong() + totalRefundsNow.toLong()
        val expectedUnitsB = state.openingUnitsB - 2L * totalPaidSalesNow.toLong()
        val qtyA = LocalStockQueries.decodeQuantities(
            assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalStockCommands.quantities(skuA))).payload,
        ).rows.single()
        val qtyB = LocalStockQueries.decodeQuantities(
            assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalStockCommands.quantities(skuB))).payload,
        ).rows.single()
        val costA = LocalStockQueries.decodeCosts(
            assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalStockCommands.costs(skuA))).payload,
        ).rows.single()
        val costB = LocalStockQueries.decodeCosts(
            assertIs<ReadReply.Data>(opened.endpoint.read(opened.credentials, LocalStockCommands.costs(skuB))).payload,
        ).rows.single()
        val stockOk = qtyA.onHand == qty(unit, expectedUnitsA) &&
            qtyA.reserved == qty(unit, 0) &&
            qtyB.onHand == qty(unit, expectedUnitsB) &&
            qtyB.reserved == qty(unit, 0) &&
            costA.quantity == qty(unit, expectedUnitsA) &&
            costA.carryingValue == money(expectedUnitsA * UNIT_COST_A_MINOR) &&
            costB.quantity == qty(unit, expectedUnitsB) &&
            costB.carryingValue == money(expectedUnitsB * UNIT_COST_B_MINOR)

        return listOf(replayOk, receiptOk, cashOk, stockOk)
    }

    private suspend fun readCatalogRevision(opened: OpenedMaster): Revision = checkNotNull(
        LocalConfigurationCodec.decodePage(
            assertIs<ReadReply.Data>(
                opened.endpoint.read(opened.credentials, ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))),
            ).payload,
        ).catalogRevision,
    )

    internal suspend fun seedStoreToTarget(
        storeRoot: Path,
        targetPaidSales: Int,
        targetSettledRefunds: Int,
        logProgress: Boolean,
        settledCheckpointOperational: Boolean = false,
        atomicCounterCheckout: Boolean = false,
    ): DepthCheckpointState {
        require(targetSettledRefunds <= targetPaidSales) {
            "targetSettledRefunds ($targetSettledRefunds) cannot exceed targetPaidSales ($targetPaidSales)"
        }
        var state = if (Files.isRegularFile(checkpointFile(storeRoot))) {
            readCheckpoint(storeRoot)
        } else {
            installFreshStore(storeRoot)
        }
        if (state.priorPaidSales >= targetPaidSales && state.priorSettledRefunds >= targetSettledRefunds) {
            return state
        }

        val os = DepthLinuxOriginalOs(storeRoot, state.stableVolumeId, state.bootSequence)
        os.nextBoot()
        val opened = openOperational(storeRoot, os, enrolled = true, settledCheckpointOperational = settledCheckpointOperational)
        val seedMark = TimeSource.Monotonic.markNow()
        var sessionMark = TimeSource.Monotonic.markNow()
        var paidDone = state.priorPaidSales
        var refundsDone = state.priorSettledRefunds
        val refundableQueue = state.refundableSales.toMutableList()
        try {
            val catalogRev = readCatalogRevision(opened)
            val remainingRefunds = targetSettledRefunds - refundsDone
            val refundInterval = if (remainingRefunds > 0) {
                maxOf(1, (targetPaidSales - paidDone) / remainingRefunds)
            } else {
                Int.MAX_VALUE
            }
            var salesSinceLastRefund = 0

            while (paidDone < targetPaidSales || refundsDone < targetSettledRefunds) {
                if (sessionMark.elapsedNow().inWholeMinutes >= 20) {
                    opened.refreshSessions()
                    sessionMark = TimeSource.Monotonic.markNow()
                }
                if (paidDone < targetPaidSales) {
                    val willQueueForRefund = refundsDone < targetSettledRefunds &&
                        refundableQueue.size < (targetSettledRefunds - refundsDone)
                    val checkout = if (atomicCounterCheckout) {
                        executeAtomicCounterCheckout(
                            opened,
                            state,
                            catalogRev,
                            recordPostCheckoutReceipt = willQueueForRefund,
                        )
                    } else {
                        executePaidSaleCheckout(opened, state, catalogRev)
                    }
                    paidDone++
                    salesSinceLastRefund++
                    if (refundsDone < targetSettledRefunds && refundableQueue.size < 64) {
                        refundableQueue += DepthRefundableSaleRef(
                            checkout.saleId.value,
                            checkout.portionA.value,
                            checkout.originalPaymentId.value,
                        )
                    }
                }
                if (refundsDone < targetSettledRefunds &&
                    refundableQueue.isNotEmpty() &&
                    (salesSinceLastRefund >= refundInterval || paidDone >= targetPaidSales)
                ) {
                    val target = refundableQueue.removeAt(0)
                    executeSettledRefund(opened, state, target)
                    refundsDone++
                    salesSinceLastRefund = 0
                }
                val completed = paidDone + refundsDone
                val targetTotal = targetPaidSales + targetSettledRefunds
                if (logProgress && (completed % 25 == 0 || completed == targetTotal)) {
                    val (dbBytes, walBytes) = measureStorageBytes(storeRoot)
                    val elapsedS = round3(seedMark.elapsedNow().toDouble(DurationUnit.SECONDS))
                    val doneThisRun = (paidDone - state.priorPaidSales) + (refundsDone - state.priorSettledRefunds)
                    val rateS = if (doneThisRun > 0) round3(elapsedS / doneThisRun) else 0.0
                    val remMin = if (doneThisRun > 0) round3(((targetTotal - completed) * rateS) / 60.0) else 0.0
                    System.err.println(
                        "POS_DEPTH_SEED paid=$paidDone/$targetPaidSales refunds=$refundsDone/$targetSettledRefunds " +
                            "db_bytes=$dbBytes wal_bytes=$walBytes elapsed_s=$elapsedS rate_s_per_tx=$rateS eta_min=$remMin",
                    )
                }
            }
        } finally {
            opened.close()
        }

        val (_, walAfterSeed) = measureStorageBytes(storeRoot)
        assertEquals(0L, walAfterSeed, "Expected closed_wal_bytes == 0 after seeding")
        val maxSeq = queryMaxSequence(storeRoot)
        state = state.copy(
            bootSequence = os.currentBootSequence(),
            priorPaidSales = paidDone,
            priorSettledRefunds = refundsDone,
            priorDurableCommands = maxSeq,
            refundableSales = refundableQueue.takeLast(64),
        )
        writeCheckpoint(storeRoot, state)
        return state
    }

    internal suspend fun probeSameAndWarmOnDirectory(
        storeRoot: Path,
        runSame: Boolean,
        runWarm: Boolean,
        parentPid: Long,
        settledCheckpointOperational: Boolean = false,
        atomicCounterCheckout: Boolean = false,
    ): List<DepthProbeRow> {
        val state = readCheckpoint(storeRoot)
        val os = DepthLinuxOriginalOs(storeRoot, state.stableVolumeId, state.bootSequence)
        os.nextBoot()
        val openMark = TimeSource.Monotonic.markNow()
        val opened = openOperational(storeRoot, os, enrolled = true, settledCheckpointOperational = settledCheckpointOperational)
        val openAndSignInMs = round3(openMark.elapsedNow().toDouble(DurationUnit.MILLISECONDS))
        val sessionMark = TimeSource.Monotonic.markNow()

        var sameExecuted: ExecutedCheckout? = null
        var sameInvariants: List<Boolean> = emptyList()
        var warmExecuted: ExecutedCheckout? = null
        var warmInvariants: List<Boolean> = emptyList()
        var paidCount = state.priorPaidSales
        val priorCommandsBeforeSame = state.priorDurableCommands
        var priorCommandsBeforeWarm = state.priorDurableCommands
        val refundableQueue = state.refundableSales.toMutableList()
        try {
            val catalogRev = readCatalogRevision(opened)
            if (runSame) {
                val exec = if (atomicCounterCheckout) {
                    executeAtomicCounterCheckout(opened, state, catalogRev, recordPostCheckoutReceipt = true)
                } else {
                    executePaidSaleCheckout(opened, state, catalogRev)
                }
                paidCount++
                sameInvariants = verifyProbeInvariants(opened, state, exec, paidCount, state.priorSettledRefunds)
                sameExecuted = exec
                priorCommandsBeforeWarm = exec.lastSequence
                refundableQueue += DepthRefundableSaleRef(exec.saleId.value, exec.portionA.value, exec.originalPaymentId.value)
            }
            if (runWarm) {
                if (sessionMark.elapsedNow().inWholeMinutes >= 20) {
                    opened.refreshSessions()
                }
                if (!runSame) {
                    val warmup = if (atomicCounterCheckout) {
                        executeAtomicCounterCheckout(opened, state, catalogRev, recordPostCheckoutReceipt = false)
                    } else {
                        executePaidSaleCheckout(opened, state, catalogRev)
                    }
                    paidCount++
                    priorCommandsBeforeWarm = warmup.lastSequence
                    refundableQueue += DepthRefundableSaleRef(warmup.saleId.value, warmup.portionA.value, warmup.originalPaymentId.value)
                }
                val exec = if (atomicCounterCheckout) {
                    executeAtomicCounterCheckout(opened, state, catalogRev, recordPostCheckoutReceipt = true)
                } else {
                    executePaidSaleCheckout(opened, state, catalogRev)
                }
                paidCount++
                warmInvariants = verifyProbeInvariants(opened, state, exec, paidCount, state.priorSettledRefunds)
                warmExecuted = exec
                refundableQueue += DepthRefundableSaleRef(exec.saleId.value, exec.portionA.value, exec.originalPaymentId.value)
            }
        } finally {
            opened.close()
        }

        val (dbBytes, closedWalBytes) = measureStorageBytes(storeRoot)
        val maxSeqAfter = queryMaxSequence(storeRoot)
        writeCheckpoint(
            storeRoot,
            state.copy(
                bootSequence = os.currentBootSequence(),
                priorPaidSales = paidCount,
                priorDurableCommands = maxSeqAfter,
                refundableSales = refundableQueue.takeLast(64),
            ),
        )
        val rows = mutableListOf<DepthProbeRow>()
        val probePid = ProcessHandle.current().pid()
        sameExecuted?.let { exec ->
            val (counts, _) = queryOperationCountsAndMaxSequence(storeRoot, exec.finalizeRequest.operationId)
            val replayExact = sameInvariants[0] && counts.values.toSet() == setOf(1L)
            rows += DepthProbeRow(
                priorPaidSales = state.priorPaidSales,
                priorSettledRefunds = state.priorSettledRefunds,
                priorDurableCommands = priorCommandsBeforeSame,
                mode = "same",
                checkoutMs = exec.checkoutMs,
                openAndSignInMs = openAndSignInMs,
                within1To3Seconds = exec.checkoutMs <= 3_000.0,
                stagesMs = exec.stagesMs,
                distinctProcesses = 1,
                parentPid = parentPid,
                probePid = probePid,
                databaseBytes = dbBytes,
                closedWalBytes = closedWalBytes,
                exactFinalizationReplayVerified = replayExact,
                receiptVerified = sameInvariants[1],
                cashSessionTotalsVerified = sameInvariants[2],
                stockTotalsVerified = sameInvariants[3],
            )
        }
        warmExecuted?.let { exec ->
            val (counts, _) = queryOperationCountsAndMaxSequence(storeRoot, exec.finalizeRequest.operationId)
            val replayExact = warmInvariants[0] && counts.values.toSet() == setOf(1L)
            rows += DepthProbeRow(
                priorPaidSales = paidCount - 1,
                priorSettledRefunds = state.priorSettledRefunds,
                priorDurableCommands = priorCommandsBeforeWarm,
                mode = "warm",
                checkoutMs = exec.checkoutMs,
                openAndSignInMs = null,
                within1To3Seconds = exec.checkoutMs <= 3_000.0,
                stagesMs = exec.stagesMs,
                distinctProcesses = 1,
                parentPid = parentPid,
                probePid = probePid,
                databaseBytes = dbBytes,
                closedWalBytes = closedWalBytes,
                exactFinalizationReplayVerified = replayExact,
                receiptVerified = warmInvariants[1],
                cashSessionTotalsVerified = warmInvariants[2],
                stockTotalsVerified = warmInvariants[3],
            )
        }
        return rows
    }

    internal suspend fun probeFreshSingleModeInCurrentJvm(
        storeRoot: Path,
        parentPid: Long,
        settledCheckpointOperational: Boolean = false,
        atomicCounterCheckout: Boolean = false,
    ): DepthProbeRow {
        val state = readCheckpoint(storeRoot)
        val os = DepthLinuxOriginalOs(storeRoot, state.stableVolumeId, state.bootSequence)
        os.nextBoot()
        val openMark = TimeSource.Monotonic.markNow()
        val opened = openOperational(storeRoot, os, enrolled = true, settledCheckpointOperational = settledCheckpointOperational)
        val openAndSignInMs = round3(openMark.elapsedNow().toDouble(DurationUnit.MILLISECONDS))

        val executed: ExecutedCheckout
        val invariants: List<Boolean>
        try {
            val catalogRev = readCatalogRevision(opened)
            executed = if (atomicCounterCheckout) {
                executeAtomicCounterCheckout(opened, state, catalogRev, recordPostCheckoutReceipt = true)
            } else {
                executePaidSaleCheckout(opened, state, catalogRev)
            }
            invariants = verifyProbeInvariants(opened, state, executed, state.priorPaidSales + 1, state.priorSettledRefunds)
        } finally {
            opened.close()
        }

        val (dbBytes, closedWalBytes) = measureStorageBytes(storeRoot)
        val (counts, maxSeqAfter) = queryOperationCountsAndMaxSequence(storeRoot, executed.finalizeRequest.operationId)
        val refundableQueue = (state.refundableSales + DepthRefundableSaleRef(
            executed.saleId.value,
            executed.portionA.value,
            executed.originalPaymentId.value,
        )).takeLast(64)
        writeCheckpoint(
            storeRoot,
            state.copy(
                bootSequence = os.currentBootSequence(),
                priorPaidSales = state.priorPaidSales + 1,
                priorDurableCommands = maxSeqAfter,
                refundableSales = refundableQueue,
            ),
        )
        val replayExact = invariants[0] && counts.values.toSet() == setOf(1L)
        val probePid = ProcessHandle.current().pid()
        return DepthProbeRow(
            priorPaidSales = state.priorPaidSales,
            priorSettledRefunds = state.priorSettledRefunds,
            priorDurableCommands = state.priorDurableCommands,
            mode = "fresh",
            checkoutMs = executed.checkoutMs,
            openAndSignInMs = openAndSignInMs,
            within1To3Seconds = executed.checkoutMs <= 3_000.0,
            stagesMs = executed.stagesMs,
            distinctProcesses = if (probePid != parentPid) 2 else 1,
            parentPid = parentPid,
            probePid = probePid,
            databaseBytes = dbBytes,
            closedWalBytes = closedWalBytes,
            exactFinalizationReplayVerified = replayExact,
            receiptVerified = invariants[1],
            cashSessionTotalsVerified = invariants[2],
            stockTotalsVerified = invariants[3],
        )
    }

    private fun launchFreshChildJvmProbe(
        storeRoot: Path,
        workRoot: Path,
        settledCheckpointOperational: Boolean = false,
        atomicCounterCheckout: Boolean = false,
    ): DepthProbeRow {
        val parentPid = ProcessHandle.current().pid()
        val resultFile = workRoot.resolve("fresh-probe-result.json")
        val logFile = workRoot.resolve("fresh-probe.log").toFile()
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val cmd = listOf(
            javaBin,
            "-Xmx1536m",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-Dpos.checkoutDepth.settledCheckpointOperational=$settledCheckpointOperational",
            "-Dpos.checkoutDepth.atomicCounterCheckout=$atomicCounterCheckout",
            "-cp",
            System.getProperty("java.class.path"),
            CheckoutReopenDepthFreshJvmRunner::class.java.name,
            storeRoot.toAbsolutePath().toString(),
            parentPid.toString(),
            resultFile.toAbsolutePath().toString(),
        )
        val process = ProcessBuilder(cmd)
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
        val freshTimeoutMinutes = (
            System.getProperty("pos.checkoutDepth.freshTimeoutMinutes")
                ?: System.getenv("POS_CHECKOUT_DEPTH_FRESH_TIMEOUT_MINUTES")
            )?.trim()?.toLongOrNull()?.coerceAtLeast(10L) ?: 120L
        val finished = process.waitFor(freshTimeoutMinutes, TimeUnit.MINUTES)
        if (!finished) {
            process.destroyForcibly()
            val tail = if (logFile.isFile) logFile.readText().takeLast(4000) else "(no log)"
            fail("Fresh child JVM probe timed out after $freshTimeoutMinutes minutes:\n$tail")
        }
        if (process.exitValue() != 0) {
            val tail = if (logFile.isFile) logFile.readText().takeLast(4000) else "(no log)"
            fail("Fresh child JVM probe exited with ${process.exitValue()}:\n$tail")
        }
        return prettyJson.decodeFromString(DepthProbeRow.serializer(), Files.readString(resultFile))
    }

    internal suspend fun executeMatrix(
        workRoot: Path,
        storeDir: Path,
        targetPaidSales: Int,
        targetSettledRefunds: Int,
        modes: List<String>,
        seedOnly: Boolean,
        preserveStore: Boolean,
        scope: String,
        sourceRevision: String,
        sourceTree: String,
        logProgress: Boolean,
        settledCheckpointOperational: Boolean = false,
        atomicCounterCheckout: Boolean = false,
    ): DepthMatrixReport {
        val state = seedStoreToTarget(storeDir, targetPaidSales, targetSettledRefunds, logProgress, settledCheckpointOperational, atomicCounterCheckout)
        val totalTx = state.priorPaidSales + state.priorSettledRefunds
        if (seedOnly) {
            return DepthMatrixReport(
                classification = "Seeded Room v10 checkpoint at $totalTx completed transactions (${state.priorPaidSales} paid sales, ${state.priorSettledRefunds} settled refunds, ${state.priorDurableCommands} durable commands)",
                scope = scope,
                sourceRevision = sourceRevision,
                sourceTree = sourceTree,
                matrix = emptyList(),
                allWithin3Seconds = true,
            )
        }

        val parentPid = ProcessHandle.current().pid()
        val rows = mutableListOf<DepthProbeRow>()
        val wantSame = "same" in modes
        val wantWarm = "warm" in modes
        val wantFresh = "fresh" in modes

        // Always reopen the genuine original installation directory in-place (never copy/clone,
        // respecting DesktopSelfOwnedInstallationOwner's path/inode anti-clone protection).
        if (wantSame || wantWarm) {
            rows += probeSameAndWarmOnDirectory(
                storeDir,
                runSame = wantSame,
                runWarm = wantWarm,
                parentPid = parentPid,
                settledCheckpointOperational = settledCheckpointOperational,
                atomicCounterCheckout = atomicCounterCheckout,
            )
        }
        if (wantFresh) {
            rows += launchFreshChildJvmProbe(storeDir, workRoot, settledCheckpointOperational, atomicCounterCheckout)
        }

        val orderedRows = listOf("warm", "same", "fresh").mapNotNull { m -> rows.firstOrNull { it.mode == m } }
        return DepthMatrixReport(
            classification = "Open native Room v10 checkout-reopen matrix at $totalTx completed transactions (${state.priorPaidSales} paid sales, ${state.priorSettledRefunds} settled refunds) across ${orderedRows.joinToString("/") { it.mode }}",
            scope = scope,
            sourceRevision = sourceRevision,
            sourceTree = sourceTree,
            matrix = orderedRows,
            allWithin3Seconds = orderedRows.isNotEmpty() && orderedRows.all { it.within1To3Seconds },
        )
    }
}

/** Genuine fresh child OS JVM entry point for `fresh` mode (`distinct_processes = 2`). */
internal object CheckoutReopenDepthFreshJvmRunner {
    @JvmStatic
    fun main(args: Array<String>): Unit = runBlocking {
        require(args.size == 3) { "Expected <storeRoot> <parentPid> <resultFile>" }
        val storeRoot = Path.of(args[0])
        val parentPid = args[1].toLong()
        val resultFile = Path.of(args[2])
        val settledCheckpointOperational =
            System.getProperty("pos.checkoutDepth.settledCheckpointOperational")?.equals("true", ignoreCase = true) == true
        val atomicCounterCheckout =
            System.getProperty("pos.checkoutDepth.atomicCounterCheckout")?.equals("true", ignoreCase = true) == true
        val row = CheckoutReopenDepthEngine.probeFreshSingleModeInCurrentJvm(
            storeRoot,
            parentPid,
            settledCheckpointOperational = settledCheckpointOperational,
            atomicCounterCheckout = atomicCounterCheckout,
        )
        Files.writeString(
            resultFile,
            CheckoutReopenDepthEngine.prettyJson.encodeToString(DepthProbeRow.serializer(), row) + "\n",
        )
    }
}
