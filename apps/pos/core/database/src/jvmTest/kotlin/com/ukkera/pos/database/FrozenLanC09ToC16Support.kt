package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.P2pKit
import dev.p2pkit.core.TransportKind
import dev.p2pkit.core.dsl.P2pKitBuilder
import dev.p2pkit.core.dsl.TransportsBuilder
import dev.p2pkit.core.dsl.jvmSecureIdentityStore
import dev.p2pkit.core.security.JvmSecureIdentityStore
import dev.p2pkit.core.transport.DataTransport
import dev.p2pkit.core.transport.HasLocalTcpEndpoint
import dev.p2pkit.core.transport.InternalPeer
import dev.p2pkit.core.transport.RawConnection
import dev.p2pkit.core.transport.TransportCapability
import dev.p2pkit.core.transport.TransportContext
import dev.p2pkit.core.transport.TransportDescriptor
import dev.p2pkit.core.transport.TransportFactory
import dev.p2pkit.core.transport.TransportPair
import dev.p2pkit.provisioning.desktop.jvm
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcExecutionEvidence
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.rpc.RpcFailurePhase
import dev.p2pkit.rpc.RpcPlatform
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.serialization.Serializable
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.test.*
import kotlin.time.Clock

@Serializable
internal data class B11FPagesFixturePayload(
    val skuIds: List<String>,
)

internal object Batch11Support {
    const val HEAD_LOGIN = "head.admin"
    const val HEAD_PASSWORD = "Head#Password2026"
    const val INSTALLER_PASSWORD = "Installer#Password2026"
    const val MASTER_LOGIN = "master.owner"
    const val MASTER_PASSWORD = "Master#Password2026"
    const val CASHIER_A_PASSWORD = "CashierA#Password2026"
    const val CASHIER_B_PASSWORD = "CashierB#Password2026"

    val effectiveFrom: UtcInstant = UtcInstant.parseCanonical("2026-01-01T00:00:00Z")

    private val MASTER_ADMIN_ACTIONS = setOf(
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
        SecurityAction.DEVICE_ADMINISTRATION,
        SecurityAction.INVENTORY_ADJUST,
        SecurityAction.CATALOG_ACTIVATE,
        SecurityAction.WAREHOUSE_CONFIGURE,
        SecurityAction.SUPPLIER_ADMINISTRATION,
        SecurityAction.PURCHASING_APPROVE,
        SecurityAction.OPENING_INVENTORY_APPROVE,
        SecurityAction.TENDER_CONFIGURE,
        SecurityAction.CASH_CONFIGURE,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_CLOSE,
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_EDIT,
        SecurityAction.ORDER_READ,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_RESOLVE,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.INVENTORY_COST_READ,
        SecurityAction.CATALOG_READ,
    )

    private val MASTER_ACTIONS = MASTER_ADMIN_ACTIONS + setOf(
        SecurityAction.OPERATION_RESULT_RECOVERY,
        SecurityAction.PURCHASING_READ,
        SecurityAction.RETURN_RECEIPT_LOOKUP,
    )

    val READ_ONLY_CATALOG_STOCK_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.CATALOG_READ,
        SecurityAction.INVENTORY_QUANTITY_READ,
    )

    val CASHIER_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_EDIT,
        SecurityAction.ORDER_READ,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_RESOLVE,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_CLOSE,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.CATALOG_READ,
        SecurityAction.OPERATION_RESULT_RECOVERY,
    )

    fun id(): DomainId = DomainId.random()
    fun op(): OperationId = OperationId.random()
    fun money(minor: Long): Money = Money(Currency.EGP, minor)
    fun qty(unit: DomainId, value: Long): Quantity = Quantity(unit, value, 0)
    fun now(): UtcInstant = UtcInstant(Clock.System.now())

    fun committed(reply: MutationReply): MutationReply.Recorded {
        val rec = assertIs<MutationReply.Recorded>(
            reply,
            "Expected Recorded(committed=true) but got $reply (reason=${(reply as? MutationReply.Deferred)?.reason})",
        )
        assertTrue(rec.committed, "Expected committed=true but got code=${rec.code}")
        return rec
    }

    suspend fun <T> retryOnBusyAuthority(label: String, block: suspend () -> LocalCompanyAuthorityResult<T>): T =
        withTimeout(15_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCompanyAuthorityResult.Value -> return@withTimeout r.value
                    is LocalCompanyAuthorityResult.Unavailable -> {
                        if (r.nativeReason?.name == "BUSY") {
                            delay(25)
                            continue
                        }
                        fail("$label failed: $r")
                    }
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("unreachable")
        }

    suspend fun retryOnBusyAdmin(label: String, block: suspend () -> LocalCredentialAdministrationResult) {
        withTimeout(15_000L) {
            while (true) {
                when (val r = block()) {
                    is LocalCredentialAdministrationResult.Applied -> return@withTimeout
                    LocalCredentialAdministrationResult.Busy -> {
                        delay(25)
                        continue
                    }
                    else -> fail("$label failed: $r")
                }
            }
        }
    }

    fun createPrivateTestRoot(prefix: String): Path {
        val home = Path.of(System.getProperty("user.home"))
        return Files.createTempDirectory(
            home,
            prefix,
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
        ).toRealPath()
    }

    fun deleteTree(path: Path) {
        if (!Files.exists(path)) return
        Files.walk(path).sorted(Comparator.reverseOrder()).forEach { runCatching { Files.deleteIfExists(it) } }
    }

    fun destroyIfAlive(proc: Process) {
        if (proc.isAlive) {
            proc.destroyForcibly()
            proc.waitFor(5, TimeUnit.SECONDS)
        }
    }

    data class JournalEnvelopeStats(
        val rowCount: Long,
        val payloadBytes: Long,
        val minSequence: Long,
        val maxSequence: Long,
    )

    class MasterNode(val root: Path, private val delegableOwnerGrants: Boolean = false) {
        val os = LanLinuxOriginalOs(root)
        val profile = SelfOwnedNativeProfileV1.LIVE
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        lateinit var coordinates: SelfOwnedAllocationCoordinatesV1
            private set
        lateinit var service: AndroidSelfOwnedMasterService
            private set
        lateinit var publications: LocalCompanyBusinessPublications
            private set
        var runtime: DesktopLocalBranchRuntime? = null
            private set
        private var opened: AndroidSelfOwnedMasterService? = null
        private var enrolled = false

        fun masterDbPath(): Path =
            Files.walk(root).use { stream ->
                stream.filter { Files.isRegularFile(it) && it.fileName.toString() == "master.db" }
                    .findFirst()
                    .orElseThrow { IllegalStateException("master.db not found under $root") }
            }

        fun inspectJournalWindow(fromSequenceInclusive: Long, toSequenceInclusive: Long): JournalEnvelopeStats {
            val dbPath = masterDbPath()
            assertTrue(Files.exists(dbPath), "Master SQLite db not found at $dbPath")
            val scopeKey = coordinates.scope.storageKey()
            var lastFailure: Throwable? = null
            repeat(20) { attempt ->
                try {
                    return BundledSQLiteDriver().open(dbPath.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { db ->
                        db.prepare("PRAGMA busy_timeout = 10000").use { it.step() }
                        db.prepare(
                            "SELECT COUNT(*), COALESCE(SUM(LENGTH(envelope)), 0), COALESCE(MIN(sequence), 0), COALESCE(MAX(sequence), 0) " +
                                "FROM journal_envelope WHERE scope = ? AND sequence >= ? AND sequence <= ?",
                        ).use { stmt ->
                            stmt.bindText(1, scopeKey)
                            stmt.bindLong(2, fromSequenceInclusive)
                            stmt.bindLong(3, toSequenceInclusive)
                            check(stmt.step())
                            JournalEnvelopeStats(
                                rowCount = stmt.getLong(0),
                                payloadBytes = stmt.getLong(1),
                                minSequence = stmt.getLong(2),
                                maxSequence = stmt.getLong(3),
                            )
                        }
                    }
                } catch (e: androidx.sqlite.SQLiteException) {
                    if (attempt == 19 || !e.message.orEmpty().contains("locked", ignoreCase = true)) throw e
                    lastFailure = e
                    Thread.sleep(150L)
                }
            }
            throw checkNotNull(lastFailure)
        }

        fun inspectEnvelopeSize(sequence: Long): Long {
            val dbPath = masterDbPath()
            val scopeKey = coordinates.scope.storageKey()
            var lastFailure: Throwable? = null
            repeat(20) { attempt ->
                try {
                    return BundledSQLiteDriver().open(dbPath.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { db ->
                        db.prepare("PRAGMA busy_timeout = 10000").use { it.step() }
                        db.prepare("SELECT LENGTH(envelope) FROM journal_envelope WHERE scope = ? AND sequence = ?").use { stmt ->
                            stmt.bindText(1, scopeKey)
                            stmt.bindLong(2, sequence)
                            check(stmt.step()) { "No journal_envelope row at sequence=$sequence" }
                            stmt.getLong(0)
                        }
                    }
                } catch (e: androidx.sqlite.SQLiteException) {
                    if (attempt == 19 || !e.message.orEmpty().contains("locked", ignoreCase = true)) throw e
                    lastFailure = e
                    Thread.sleep(150L)
                }
            }
            throw checkNotNull(lastFailure)
        }

        fun tamperJournalEnvelope(sqlMutation: (androidx.sqlite.SQLiteConnection, String) -> Unit) {
            val dbPath = masterDbPath()
            val scopeKey = coordinates.scope.storageKey()
            BundledSQLiteDriver().open(dbPath.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { db ->
                db.prepare("PRAGMA busy_timeout = 5000").use { it.step() }
                db.prepare("BEGIN IMMEDIATE").use { it.step() }
                var committed = false
                try {
                    val triggers = mutableListOf<Pair<String, String>>()
                    db.prepare("SELECT name, sql FROM sqlite_master WHERE type = 'trigger' AND tbl_name = 'journal_envelope'").use { stmt ->
                        while (stmt.step()) {
                            triggers += stmt.getText(0) to stmt.getText(1)
                        }
                    }
                    for ((name, _) in triggers) {
                        db.prepare("DROP TRIGGER `" + name.replace("`", "``") + "`").use { it.step() }
                    }
                    sqlMutation(db, scopeKey)
                    for ((_, sql) in triggers) {
                        db.prepare(sql).use { it.step() }
                    }
                    db.prepare("COMMIT").use { it.step() }
                    committed = true
                } finally {
                    if (!committed) runCatching { db.prepare("ROLLBACK").use { it.step() } }
                }
            }
        }

        private fun <T> provisioner(block: (SelfOwnedDesktopProvisionerV2) -> T): T {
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

        fun ownerAccount(actor: DomainId, devices: Set<DomainId>): LocalAccountProvisioning {
            val grants = MASTER_ACTIONS.flatMap { action ->
                val verbs = if (action in MASTER_ADMIN_ACTIONS) {
                    listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
                } else {
                    listOf(PermissionVerb.PERFORM)
                }
                verbs.map { verb ->
                    val limits = PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000)
                    PermissionGrant(
                        Permission(action, verb),
                        coordinates.scope,
                        GrantEffect.ALLOW,
                        limits,
                        OwnerAccess.OWN_ONLY,
                        actor,
                        delegationCeiling = if (delegableOwnerGrants) limits else null,
                    )
                }
            }
            return LocalAccountProvisioning(
                actor,
                LocalLoginIdentifier(MASTER_LOGIN),
                ActivatedLocalPolicy(
                    coordinates.scope,
                    actor,
                    Revision(0),
                    grants,
                    LocalSessionPolicy(4),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                devices,
            )
        }

        fun employeePolicy(
            actor: DomainId,
            actions: Set<SecurityAction>,
            maxSessions: Int = 3,
            policyRevision: Revision = Revision(0),
        ): ActivatedLocalPolicy {
            val grants = actions.map { action ->
                PermissionGrant(
                    Permission(action, PermissionVerb.PERFORM),
                    coordinates.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                    OwnerAccess.OWN_ONLY,
                    actor,
                )
            }
            return ActivatedLocalPolicy(
                coordinates.scope,
                actor,
                policyRevision,
                grants,
                LocalSessionPolicy(maxSessions),
                ThrottlePolicy(),
                approvalPolicy = null,
            )
        }

        fun employeeAccount(
            actor: DomainId,
            login: String,
            devices: Set<DomainId>,
            actions: Set<SecurityAction>,
            maxSessions: Int = 3,
        ): LocalAccountProvisioning = LocalAccountProvisioning(
            actor,
            LocalLoginIdentifier(login),
            employeePolicy(actor, actions, maxSessions, Revision(0)),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            devices,
        )

        suspend fun installAndOpen(label: String) {
            val founding = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1("Synthetic $label Company", "Synthetic Installer", "installer.one", SelfOwnedKeyProtectionV1.OS_ISOLATED),
                "Synthetic Head",
                HEAD_LOGIN,
                LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                LocalCompanyHeadPurposeV1.entries.toSet(),
            )
            val company = provisioner { p ->
                p.completeNewCompanyAndHead(
                    p.prepareNewCompanyAndHead(founding),
                    INSTALLER_PASSWORD.toCharArray(),
                    HEAD_PASSWORD.toCharArray(),
                )
            }
            provisioner { p ->
                p.issueOriginalPreparation(
                    p.prepareOriginalBranch("Synthetic $label Branch", company.rootFingerprint),
                    "installer.one",
                    INSTALLER_PASSWORD.toCharArray(),
                )
            }
            val prepared = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(os, profile))
            coordinates = prepared.context.materialAtOpen.coordinates
            prepared.context.close()

            val original = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val installing = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.forOriginalInstallation(original.context)).service
            opened = installing
            service = installing
            val owner = ownerAccount(coordinates.firstActorId, setOf(coordinates.deviceId))
            val definition = installing.prepareOriginalDefinition(owner, Revision(1)).definition
            var outcome = installing.installOriginal(
                definition,
                HEAD_LOGIN,
                HEAD_PASSWORD.toCharArray(),
                MASTER_PASSWORD.toCharArray(),
            )
            if (outcome == LocalMasterInstallationOutcome.AcknowledgementPending) {
                outcome = installing.resumeOriginalAcknowledgement()
            }
            assertIs<LocalMasterInstallationOutcome.Installed>(outcome)
            assertTrue(installing.quiesceAndClose())
            opened = null
            openOperational()
            val nextPolicy = ActivatedLocalPolicy(
                coordinates.scope,
                coordinates.firstActorId,
                Revision(1),
                owner.policy.grants + PermissionGrant(
                    Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, PermissionVerb.ADMINISTER),
                    coordinates.scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(Money(Currency.EGP, 10_000_000), 10_000),
                    OwnerAccess.OWN_ONLY,
                    coordinates.firstActorId,
                ),
                owner.policy.sessionPolicy,
                owner.policy.throttlePolicy,
                owner.policy.approvalPolicy,
            )
            activatePolicy(nextPolicy)
        }

        suspend fun activatePolicy(policy: ActivatedLocalPolicy) {
            val originalClient = service.originalLocalClient()
            var lastFailure: String? = null
            repeat(4) { attempt ->
                val policyAction = retryOnBusyAuthority("prepare policy rev=${policy.revision.value}") {
                    originalClient.prepareEmployeePolicy(id(), policy)
                }
                val approvalResult = withTimeout(15_000L) {
                    while (true) {
                        when (val r = originalClient.approveEmployeePolicy(policyAction, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())) {
                            is LocalCompanyAuthorityResult.Value -> return@withTimeout r
                            is LocalCompanyAuthorityResult.Unavailable -> {
                                if (r.nativeReason?.name == "BUSY") {
                                    delay(25)
                                    continue
                                }
                                return@withTimeout r
                            }
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    error("unreachable")
                }
                if (approvalResult !is LocalCompanyAuthorityResult.Value) {
                    lastFailure = "approve policy rev=${policy.revision.value} failed: $approvalResult"
                    val conflict = (approvalResult as? LocalCompanyAuthorityResult.Unavailable)?.nativeReason?.name == "CONFLICT"
                    if (!conflict || attempt == 3) fail(checkNotNull(lastFailure))
                    delay(50)
                    return@repeat
                }
                val approval = approvalResult.value
                val outcome = withTimeout(15_000L) {
                    while (true) {
                        when (val r = originalClient.activateEmployeePolicy(approval, policy)) {
                            is LocalCredentialAdministrationResult.Applied -> return@withTimeout r
                            LocalCredentialAdministrationResult.Busy -> {
                                delay(25)
                                continue
                            }
                            else -> return@withTimeout r
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    error("unreachable")
                }
                if (outcome is LocalCredentialAdministrationResult.Applied) return
                lastFailure = "activate policy rev=${policy.revision.value} failed: $outcome"
                // If an unrelated concurrent client write (e.g. LOGIN/LOGOUT) advanced the native
                // anchor head between prepare and approve/activate, the ceremony intentionally
                // rejects the stale preparationParent; re-prepare and re-approve against the new head.
                if (outcome != LocalCredentialAdministrationResult.Unavailable || attempt == 3) {
                    fail(checkNotNull(lastFailure))
                }
                delay(50)
            }
            fail(lastFailure ?: "activate policy rev=${policy.revision.value} failed")
        }

        suspend fun openExistingOperational() {
            check(opened == null)
            enrolled = true
            val operational = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            coordinates = operational.context.materialAtOpen.coordinates
            publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                operational.context.readOriginalBusinessPublications(),
            ).value
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val signatureVerifier = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val registry = LocalBranchCommerceRegistry(
                signatureVerifier,
                LocalCatalogReturnPolicySource(signatureVerifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical,
                nativePublications = publications,
            )
            val composed = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    operational.context,
                    registry.commands,
                    registry.reads,
                    physical,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                ),
            )
            service = composed.service
            opened = service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
            assertTrue(
                physical.acquireRemoteOriginalOwner(
                    service.originalLocalClient(),
                    DistributedPhysicalNativeAction.REOPEN_EXISTING,
                ),
            )
            runtime = checkNotNull(
                DesktopLocalBranchRuntime.connectOriginal(
                    factory.owner,
                    service,
                    LocalOriginalClientJournalAction.REOPEN_EXISTING,
                    storage,
                ),
            )
        }

        suspend fun openOperational() {
            check(opened == null)
            val operational = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
            val openedCoords = operational.context.materialAtOpen.coordinates
            assertEquals(coordinates.scope, openedCoords.scope)
            assertEquals(coordinates.deviceId, openedCoords.deviceId)
            publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                operational.context.readOriginalBusinessPublications(),
            ).value
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, profile))
            val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(factory.owner, storage))
            val signatureVerifier = NativeCompanyPublicationSignatureVerifier(publications.trust)
            val registry = LocalBranchCommerceRegistry(
                signatureVerifier,
                LocalCatalogReturnPolicySource(signatureVerifier),
                UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2,
                retailParticipants = physical,
                nativePublications = publications,
            )
            val composed = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
                factory.fromOriginalContext(
                    operational.context,
                    registry.commands,
                    registry.reads,
                    physical,
                    registry.nativeOriginalImports,
                    registry.stockProjection,
                    registry.historyProducer,
                ),
            )
            service = composed.service
            opened = service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
            assertTrue(
                physical.acquireRemoteOriginalOwner(
                    service.originalLocalClient(),
                    if (enrolled) DistributedPhysicalNativeAction.REOPEN_EXISTING else DistributedPhysicalNativeAction.ENROLL_ORIGINAL,
                ),
            )
            runtime = checkNotNull(
                DesktopLocalBranchRuntime.connectOriginal(
                    factory.owner,
                    service,
                    if (enrolled) LocalOriginalClientJournalAction.REOPEN_EXISTING else LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT,
                    storage,
                ),
            )
            enrolled = true
        }

        suspend fun reopenCold() {
            runtime?.close()
            runtime = null
            assertTrue(checkNotNull(opened).quiesceAndClose())
            opened = null
            openOperational()
        }

        suspend fun publishSignedSku(sku: LocalPublishedSkuV1): LocalSignedSkuV1 {
            val proposal = CompanyBusinessPublicationProposal(
                sku.company,
                CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                sku.publicationId,
                sku.skuId,
                LocalConfigurationCodec.canonicalPublication(sku),
            )
            val prepared = retryOnBusyAuthority("prepare sku ${sku.code}") { publications.prepare(proposal) }
            val reviewed = retryOnBusyAuthority("review sku ${sku.code}") { publications.review(prepared.originalActionId) }
            val output = retryOnBusyAuthority("approve sku ${sku.code}") {
                publications.approve(reviewed, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            return output.readNativeCompanySku()
        }

        suspend fun publishSignedActivity(activities: Set<LocalSalesActivity>): LocalSignedCompanyActivityProfileV1 {
            val company = CompanyScope(coordinates.scope.organizationId, coordinates.scope.companyId)
            val proposal = LocalPublishedCompanyActivityProfileV1(
                company, id(), id(), Revision(1), activities,
            ).toNativeCompanyActivityProposal()
            val prep = retryOnBusyAuthority("prepare activity") { publications.prepare(proposal) }
            val rev = retryOnBusyAuthority("review activity") { publications.review(prep.originalActionId) }
            return retryOnBusyAuthority("approve activity") {
                publications.approve(rev, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }.readNativeCompanyActivityProfile()
        }

        suspend fun <T> withActorClient(
            login: String,
            password: String,
            explicitDeviceMove: Boolean = false,
            block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T,
        ): T {
            val endpoint = checkNotNull(service.client)
            val conn = checkNotNull(service.localConnectionId)
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(conn, LocalLoginIdentifier(login), password.toCharArray(), explicitDeviceMove),
                "Sign-in failed for $login",
            )
            val creds = LocalGatewayCredentials(conn, auth.tokens.access)
            return try {
                block(endpoint, creds)
            } finally {
                try {
                    assertEquals(LocalSignOutResult.Revoked, endpoint.logout(creds))
                } finally {
                    auth.tokens.destroy()
                }
            }
        }

        suspend fun <T> withOwnerClient(block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T =
            withActorClient(MASTER_LOGIN, MASTER_PASSWORD, false, block)

        suspend fun close() {
            runCatching { runtime?.close() }
            runtime = null
            opened?.let { runCatching { it.quiesceAndClose() } }
            opened = null
        }
    }

    class ThreeProcessCluster(
        val master: MasterNode,
        val exchange: LanFixtureExchange,
        val appScope: CoroutineScope,
        val deviceC1: DomainId,
        val deviceC2: DomainId,
        val actorA: DomainId,
        val actorB: DomainId,
        var procC1: Process,
        val procC2: Process,
        val serverGate: Batch11TcpFaultGate,
        private val startHostAction: suspend () -> DesktopOriginalRpcHostOwner,
    ) {
        var host: DesktopOriginalRpcHostOwner? = null
            private set

        suspend fun startHost(): DesktopOriginalRpcHostOwner {
            check(host == null) { "Host already started" }
            return startHostAction().also { host = it }
        }

        suspend fun restartHost(): DesktopOriginalRpcHostOwner {
            host?.close()
            host = null
            return startHostAction().also { host = it }
        }
    }

    suspend fun startThreeProcessCluster(
        root: Path,
        mainClass: String,
        caseId: String,
        label: String,
        actionsA: Set<SecurityAction>,
        actionsB: Set<SecurityAction>,
    ): ThreeProcessCluster {
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 900_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = MasterNode(masterRoot)
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            master.installAndOpen(label)

            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            exchange.put("master.sdk", masterSdk.copyWireBytes())
            exchange.putText(
                "master.scope",
                master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" },
            )

            val masterPid = ProcessHandle.current().pid()
            val p1 = launchClientProcess(mainClass, caseId, "client1", "initial", root, "client1.log").also { procC1 = it }
            val p2 = launchClientProcess(mainClass, caseId, "client2", "initial", root, "client2.log").also { procC2 = it }

            val c1Pid = awaitKeyCheckingProcesses(exchange, "client1.pid.initial", p1, p2).decodeToString().toLong()
            val c2Pid = awaitKeyCheckingProcesses(exchange, "client2.pid.initial", p1, p2).decodeToString().toLong()
            assertEquals(3, setOf(masterPid, c1Pid, c2Pid).size, "Master, C1, and C2 must be three distinct OS PIDs")

            val deviceIds = mutableMapOf<String, DomainId>()
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(
                    awaitKeyCheckingProcesses(exchange, "$role.sdk", p1, p2),
                )
                val pairingAction = retryOnBusyAuthority("$role prepareSdkBoundDevicePairing") {
                    masterClient.prepareSdkBoundDevicePairing(DomainId.random(), sdk)
                }
                exchange.put("$role.challenge", pairingAction.challenge.copyWireBytes())
                val possession = LocalDevicePairingPossession.decode(
                    awaitKeyCheckingProcesses(exchange, "$role.possession", p1, p2),
                )
                val proved = retryOnBusyAuthority("$role proveDevicePairingTarget") {
                    masterClient.proveDevicePairingTarget(pairingAction, possession)
                }
                val approval = retryOnBusyAuthority("$role approveDevicePairing") {
                    masterClient.approveDevicePairing(proved, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
                }
                retryOnBusyAdmin("$role admitOriginalDevice") { masterClient.admitOriginalDevice(approval) }
                exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
                assertEquals(
                    sdk.target.admission.deviceId,
                    DomainId(awaitKeyCheckingProcesses(exchange, "$role.imported", p1, p2).decodeToString()),
                )
                deviceIds[role] = sdk.target.admission.deviceId
            }
            val deviceC1 = checkNotNull(deviceIds["client1"])
            val deviceC2 = checkNotNull(deviceIds["client2"])
            assertNotEquals(deviceC1, deviceC2)
            val allAdmittedDevices = setOf(master.coordinates.deviceId, deviceC1, deviceC2)

            val actorA = id()
            val actorB = id()
            val acctA = master.employeeAccount(actorA, "cashier.a", allAdmittedDevices, actionsA)
            val acctB = master.employeeAccount(actorB, "cashier.b", allAdmittedDevices, actionsB)

            val enrollReqA = id()
            val prepA = retryOnBusyAuthority("prepare enroll A") { masterClient.prepareEmployeeEnrollment(enrollReqA, acctA, true) }
            val connA = retryOnBusyAuthority("approve enroll A") {
                masterClient.approveEmployeeEnrollment(prepA, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("provision A") { connA.provisionAccount(enrollReqA, acctA, CASHIER_A_PASSWORD.toCharArray()) }

            val enrollReqB = id()
            val prepB = retryOnBusyAuthority("prepare enroll B") { masterClient.prepareEmployeeEnrollment(enrollReqB, acctB, true) }
            val connB = retryOnBusyAuthority("approve enroll B") {
                masterClient.approveEmployeeEnrollment(prepB, HEAD_LOGIN, HEAD_PASSWORD.toCharArray())
            }
            retryOnBusyAdmin("provision B") { connB.provisionAccount(enrollReqB, acctB, CASHIER_B_PASSWORD.toCharArray()) }

            val serverGate = Batch11TcpFaultGate()
            val hostSeq = AtomicInteger(0)
            val startHostAction: suspend () -> DesktopOriginalRpcHostOwner = {
                val lan = frozenActivePrivateLan()
                val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner,
                    appScope,
                    master.service.originalLocalClient(),
                    lan,
                    false,
                ) {
                    Batch11LoopbackTcpRpcPlatform.create(
                        master.os.openSdkIdentityStore(master.profile),
                        serverFaultGate = serverGate,
                    )
                }
                host.acquire()
                host.start()
                val tcpPort = host.endpoint().port
                assertTrue(tcpPort > 0)
                val idx = hostSeq.incrementAndGet()
                val key = if (idx == 1) "master.port" else "master.port.$idx"
                exchange.putText(key, tcpPort.toString())
                host
            }
            return ThreeProcessCluster(master, exchange, appScope, deviceC1, deviceC2, actorA, actorB, p1, p2, serverGate, startHostAction)
        } catch (t: Throwable) {
            procC1?.let { destroyIfAlive(it) }
            procC2?.let { destroyIfAlive(it) }
            runCatching { master.close() }
            appScope.cancel()
            throw t
        }
    }

    fun launchClientProcess(
        mainClass: String,
        caseId: String,
        role: String,
        phase: String,
        root: Path,
        logName: String,
    ): Process {
        val javaBin = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        val classpath = System.getProperty("java.class.path")
        val processRoot = LanProcessNativeSupport.privateDirectory(root.resolve(role))
        val exchangeDir = root.resolve("exchange")
        val logFile = root.resolve(logName).toFile()
        val pb = ProcessBuilder(
            javaBin,
            "-Xmx512m",
            "-D${LanGenuinePaymentSupport.ENABLE_PROPERTY}=true",
            "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}",
            "-cp",
            classpath,
            mainClass,
            caseId,
            role,
            phase,
            processRoot.toString(),
            exchangeDir.toString(),
        )
        pb.redirectErrorStream(true)
        pb.redirectOutput(logFile)
        activeTestRoot = logFile.toPath().parent
        return pb.start()
    }

    @Volatile
    private var activeTestRoot: Path? = null

    suspend fun awaitKeyCheckingProcesses(
        exchange: LanFixtureExchange,
        key: String,
        vararg procs: Process,
    ): ByteArray = withTimeout(1_200_000L) {
        while (true) {
            exchange.read(key)?.let { return@withTimeout it }
            var allExited = procs.isNotEmpty()
            for ((idx, p) in procs.withIndex()) {
                if (!p.isAlive) {
                    val exitCode = p.exitValue()
                    if (exitCode != 0) {
                        exchange.read(key)?.let { return@withTimeout it }
                        val logs = listOf("client1.log", "client2.log").mapNotNull { name ->
                            val f = activeTestRoot?.resolve(name)
                            if (f != null && Files.exists(f)) "=== $name ===\n${Files.readString(f).takeLast(4000)}" else null
                        }.joinToString("\n")
                        fail("Child process client${idx + 1} exited prematurely (code=$exitCode) while Master awaited '$key'.\n$logs")
                    }
                } else {
                    allExited = false
                }
            }
            if (allExited) {
                exchange.read(key)?.let { return@withTimeout it }
                fail("All child processes exited cleanly before '$key' was written.")
            }
            delay(50)
        }
        @Suppress("UNREACHABLE_CODE")
        error("unreachable")
    }

    fun finishClusterProcesses(
        root: Path,
        procC1: Process,
        procC2: Process,
        onKeepLogs: () -> Unit,
    ) {
        val ok1 = procC1.waitFor(90, TimeUnit.SECONDS)
        val ok2 = procC2.waitFor(90, TimeUnit.SECONDS)
        if (!ok1 || !ok2 || procC1.exitValue() != 0 || procC2.exitValue() != 0) {
            onKeepLogs()
            val c1Log = runCatching { Files.readString(root.resolve("client1.log")).takeLast(4000) }.getOrDefault("(none)")
            val c2Log = runCatching { Files.readString(root.resolve("client2.log")).takeLast(4000) }.getOrDefault("(none)")
            fail("Client process failed (ok1=$ok1 exit1=${if (ok1) procC1.exitValue() else -1}, ok2=$ok2 exit2=${if (ok2) procC2.exitValue() else -1})\n--- C1 ---\n$c1Log\n--- C2 ---\n$c2Log")
        }
    }

    data class FPagesSetup(
        val company: CompanyScope,
        val eachUnit: DomainId,
        val warehouseId: DomainId,
        val skuIds: List<DomainId>, // 8 sorted UUIDs: index 0 = 00 (insert00), 1..7 = 01..07
        val priceRuleIds: List<DomainId>,
        val taxIds: List<DomainId>,
        val signedSkus: List<LocalSignedSkuV1>,
    )

    suspend fun setupFPagesInitialS0(master: MasterNode, label: String): FPagesSetup {
        val company = CompanyScope(master.coordinates.scope.organizationId, master.coordinates.scope.companyId)
        val eachUnit = id()
        val warehouseId = id()
        val skuIds = List(8) { id() }.sortedBy { it.value }
        val priceRuleIds = List(8) { id() }
        val taxIds = List(8) { id() }
        val namesEn = List(8) { "same" }
        val namesAr = List(8) { "مشترك" }
        val signedSkus = (0..7).map { idx ->
            val code = "LAN-P-${idx.toString().padStart(2, '0')}"
            val barcode = "62200000000$idx"
            master.publishSignedSku(
                LocalPublishedSkuV1(
                    company, id(), skuIds[idx], id(), Revision(1), Revision(0),
                    LocalNamesV1(namesEn[idx], namesAr[idx]), code, listOf(barcode), eachUnit, 0,
                    LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                    listOf(
                        LocalPriceV1(
                            priceRuleIds[idx], Revision(1), "COUNTER", 0, qty(eachUnit, 1),
                            effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "${10 * (idx + 1)}"),
                            inclusion = TaxInclusion.EXCLUSIVE,
                            tax = TaxSnapshot(taxIds[idx], Revision(1), "VAT14", PercentageRate.parse("14")),
                        ),
                    ),
                    unitDefinitions = listOf(CatalogUnit(eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
                ),
            )
        }
        val signedActivity = master.publishSignedActivity(setOf(LocalSalesActivity.SUPERMARKET))
        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "$label.init")))
            committed(ep.execute(creds, LocalBranchActivityCodecV1.activateInitial(op(), LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signedActivity)))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Main WH", "المخزن الرئيسي"), true))))))
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureSalesRoute(null, LocalSalesRouteV1(id(), LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, warehouseId, true))))))
            for (idx in 1..7) {
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSkus[idx])))))
                val basis = id(); val alloc = id()
                committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc, skuIds[idx], warehouseId, qty(eachUnit, idx.toLong()), money(idx * 1000L), false))))))))
                committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis, Revision(0), listOf(LocalStockItemVersion(skuIds[idx], null)), listOf(LocalGoodsReceiptLine(id(), alloc, id(), skuIds[idx], warehouseId, qty(eachUnit, idx.toLong()), null, null, null, LocalReceiptDisposition.RELEASED, money(idx * 1000L))), "$label.open.$idx"))))
            }
        }
        return FPagesSetup(company, eachUnit, warehouseId, skuIds, priceRuleIds, taxIds, signedSkus)
    }

    suspend fun commitFPagesS0ToS1(master: MasterNode, fx: FPagesSetup, label: String) {
        val deactivated04 = master.publishSignedSku(
            LocalPublishedSkuV1(
                fx.company, id(), fx.skuIds[4], fx.signedSkus[4].definition.productId, Revision(2), Revision(1),
                LocalNamesV1("same", "مشترك"), "LAN-P-04", listOf("622000000004"), fx.eachUnit, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, false, false, false, emptyList(),
                listOf(LocalPriceV1(fx.priceRuleIds[4], Revision(1), "COUNTER", 0, qty(fx.eachUnit, 1), effectiveFrom = effectiveFrom, unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE, tax = TaxSnapshot(fx.taxIds[4], Revision(1), "VAT14", PercentageRate.parse("14")))),
                unitDefinitions = listOf(CatalogUnit(fx.eachUnit, Code.exact("EA"), UnitDimension.COUNT, 0)),
            ),
        )
        master.withOwnerClient { ep, creds ->
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(fx.signedSkus[0])))))
            val basis00 = id(); val alloc00 = id()
            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(LocalReceivingApprovalV1(basis00, LocalBasisKindV1.OPENING, null, effectiveFrom, null, listOf(LocalApprovedStockLineV1(alloc00, fx.skuIds[0], fx.warehouseId, qty(fx.eachUnit, 10), money(10_000), false))))))))
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.opening(op(), LocalGoodsReceiptRequest(id(), basis00, Revision(0), listOf(LocalStockItemVersion(fx.skuIds[0], null)), listOf(LocalGoodsReceiptLine(id(), alloc00, id(), fx.skuIds[0], fx.warehouseId, qty(fx.eachUnit, 10), null, null, null, LocalReceiptDisposition.RELEASED, money(10_000))), "$label.insert00"))))

            committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(deactivated04)))))
            val q04 = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(fx.skuIds[4]))).payload)
            val countId = id()
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.captureCount(op(), LocalCountCaptureRequest(countId, q04.rows.single().position, checkNotNull(q04.itemStorageRevision), "$label.remove04.cap"))))
            committed(ep.execute(creds, LocalStockRelationalCommandsV2.postCount(op(), LocalCountPostRequest(countId, Revision(1), qty(fx.eachUnit, 0), "$label.remove04.post"))))
        }
    }

    /**
     * Calibrates genuine committed business operations so that the EXACT observed persisted
     * `SUM(LENGTH(envelope))` across `journal_envelope` for `sequence IN [savedSeq..headSeq]`
     * equals [targetPersistedBytes] (within `<= 4096` lag), optionally ALSO landing at an
     * exact [exactTargetLag] if non-null.
     *
     * Uses only genuine production commands (`ConfigureDrawer`, `ApproveReceiving`, `ConfigureSupplier`),
     * measures actual persisted SQLite bytes dynamically, and asserts exact observed equality.
     */
    suspend fun calibrateExactPersistedBytes(
        master: MasterNode,
        fx: FPagesSetup,
        savedSeq: Long,
        targetPersistedBytes: Long,
        exactTargetLag: Long? = null,
        progressExchange: LanFixtureExchange? = null,
        progressPrefix: String? = null,
    ): JournalEnvelopeStats {
        val supplierId = id()
        var supplierRev: Revision? = null
        var currentHeadSeq = savedSeq
        var committedSinceSaved = 0L
        var nextProgressMilestone = 1_000L

        fun maybeEmitProgress() {
            if (progressExchange == null || progressPrefix == null) return
            while (committedSinceSaved >= nextProgressMilestone) {
                progressExchange.putText("$progressPrefix.$nextProgressMilestone", currentHeadSeq.toString())
                nextProgressMilestone += 1_000L
            }
        }

        master.withOwnerClient { ep, creds ->
            suspend fun execConfig(req: LocalConfigurationRequestV1): Long {
                val rec = committed(ep.execute(creds, MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(req))))
                currentHeadSeq = rec.sequence.value
                committedSinceSaved = currentHeadSeq - savedSeq
                maybeEmitProgress()
                return currentHeadSeq
            }

            suspend fun execSmallCommit(): Long {
                val rec = committed(
                    ep.execute(
                        creds,
                        MutationRequest(
                            op(),
                            LocalStockRelationalProfileV2.COMMAND,
                            LocalStockRelationalCommandsV2.encode(LocalStockRelationalCommand.Expire(id(), "s")),
                        ),
                    ),
                )
                currentHeadSeq = rec.sequence.value
                committedSinceSaved = currentHeadSeq - savedSeq
                maybeEmitProgress()
                return currentHeadSeq
            }

            // 1. Create calibration supplier + measure exact single-commit create & update byte sizes.
            val probeCreateSeq = execConfig(
                LocalConfigurationRequestV1.ConfigureSupplier(
                    null,
                    LocalSupplierV1(supplierId, LocalNamesV1("Calib0", "م"), true),
                ),
            )
            supplierRev = Revision(1)
            val probeUpdateSeq = execConfig(
                LocalConfigurationRequestV1.ConfigureSupplier(
                    supplierRev,
                    LocalSupplierV1(supplierId, LocalNamesV1("Calib0", "م"), true),
                ),
            )
            supplierRev = Revision(2)
            val probeUpdatePlus1Seq = execConfig(
                LocalConfigurationRequestV1.ConfigureSupplier(
                    supplierRev,
                    LocalSupplierV1(supplierId, LocalNamesV1("Calib0a", "م"), true),
                ),
            )
            supplierRev = Revision(3)

            val createSize = master.inspectEnvelopeSize(probeCreateSeq)
            val updateSize = master.inspectEnvelopeSize(probeUpdateSeq)
            val updatePlus1Size = master.inspectEnvelopeSize(probeUpdatePlus1Seq)
            val charStep = updatePlus1Size - updateSize
            assertEquals(2L, charStep, "Expected +2 persisted envelope bytes per ASCII char in ConfigureSupplier (create=$createSize, update=$updateSize, update+1=$updatePlus1Size)")

            // Measure parity flip between fresh-create (expectedStorageRevision=null) and update (expectedStorageRevision=Rev).
            val parityDiffers = (createSize % 2L) != (updateSize % 2L)
            // Also measure single-digit vs 2-digit revision update (rev=9 -> rev=10) if needed for parity.
            var smallCommitSize = 0L
            if (exactTargetLag != null) {
                val dSeq = execSmallCommit()
                smallCommitSize = master.inspectEnvelopeSize(dSeq)
            }

            fun observedNow(): JournalEnvelopeStats = master.inspectJournalWindow(savedSeq, currentHeadSeq)

            // 2. If exactTargetLag is requested (e.g. 4096 + 4,194,304), reserve budget for remaining commits.
            if (exactTargetLag != null) {
                val minTailCommits = 160L
                val smallCommitsNeeded = exactTargetLag - committedSinceSaved - minTailCommits
                require(smallCommitsNeeded >= 0) { "Already past exactTargetLag - tail: lag=$committedSinceSaved" }
                repeat(smallCommitsNeeded.toInt()) { idx ->
                    execSmallCommit()
                    if (idx % 500 == 499) {
                        val st = observedNow()
                        require(st.payloadBytes < targetPersistedBytes - 40_000L) {
                            "Small commits exceeded byte headroom at idx=$idx: bytes=${st.payloadBytes}"
                        }
                    }
                }
            }

            fun calibNames(extraChars: Int): LocalNamesV1 {
                val safe = extraChars.coerceIn(0, 280)
                val engExtra = safe.coerceAtMost(140)
                val arExtra = (safe - engExtra).coerceAtMost(140)
                return LocalNamesV1("Calib0" + "a".repeat(engExtra), "م" + "b".repeat(arExtra))
            }

            // 3. Bulk-fill with multi-line ApproveReceiving (~760 B/line) leaving generous headroom so we NEVER overshoot.
            val reserveCommitsForTail = if (exactTargetLag != null) 6L else 0L
            while (true) {
                val st = observedNow()
                val rem = targetPersistedBytes - st.payloadBytes
                val commitsLeft = if (exactTargetLag != null) exactTargetLag - committedSinceSaved else Long.MAX_VALUE
                if (exactTargetLag == null && rem <= 45_000L) break
                if (exactTargetLag != null && (commitsLeft <= reserveCommitsForTail || rem <= commitsLeft * (updateSize + 250L))) break
                val tailFloor = if (exactTargetLag != null) (commitsLeft - 1L) * smallCommitSize + 4_500L else 6_500L
                val maxThisCommit = rem - tailFloor
                if (maxThisCommit < 3_500L) break
                val lineCount = ((maxThisCommit - 1_200L) / 150L).toInt().coerceIn(1, 100)
                val basis = id()
                val lines = List(lineCount) { lineIdx ->
                    LocalApprovedStockLineV1(
                        id(),
                        fx.skuIds[1 + (lineIdx % 7)],
                        fx.warehouseId,
                        qty(fx.eachUnit, 1),
                        money(1_000),
                        false,
                    )
                }
                execConfig(
                    LocalConfigurationRequestV1.ApproveReceiving(
                        LocalReceivingApprovalV1(basis, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, effectiveFrom, null, lines),
                    ),
                )
            }

            // 4. If exactTargetLag != null, spend any excess commits above 3 remaining so that on entry
            // to Step 5/6 (3 commits left: liveUpdate + liveCreate + final), rem lands cleanly inside
            // [updateSize + createSize + minOf(updateSize, createSize), updateSize + createSize + maxOf(updateSize, createSize) + 520].
            if (exactTargetLag != null) {
                val targetAt3Left = updateSize + createSize + minOf(updateSize, createSize) + 260L
                while (exactTargetLag - committedSinceSaved > 3L) {
                    val st = observedNow()
                    val rem = targetPersistedBytes - st.payloadBytes
                    val commitsLeft = exactTargetLag - committedSinceSaved
                    val stepsToBurn = commitsLeft - 3L
                    val bytesToBurn = rem - targetAt3Left
                    val idealStep = bytesToBurn / stepsToBurn
                    when {
                        idealStep > updateSize + 560L -> {
                            val lineCount = ((idealStep - 1_200L) / 150L).toInt().coerceIn(10, 100)
                            val basis = id()
                            val lines = List(lineCount) { lineIdx ->
                                LocalApprovedStockLineV1(
                                    id(),
                                    fx.skuIds[1 + (lineIdx % 7)],
                                    fx.warehouseId,
                                    qty(fx.eachUnit, 1),
                                    money(1_000),
                                    false,
                                )
                            }
                            execConfig(
                                LocalConfigurationRequestV1.ApproveReceiving(
                                    LocalReceivingApprovalV1(basis, LocalBasisKindV1.LOCAL_PURCHASE, supplierId, effectiveFrom, null, lines),
                                ),
                            )
                        }
                        idealStep >= updateSize -> {
                            val extraChars = ((idealStep - updateSize) / 2L).toInt().coerceIn(0, 280)
                            val nextRev = Revision(checkNotNull(supplierRev).value + 1L)
                            execConfig(
                                LocalConfigurationRequestV1.ConfigureSupplier(
                                    supplierRev,
                                    LocalSupplierV1(supplierId, calibNames(extraChars), true),
                                ),
                            )
                            supplierRev = nextRev
                        }
                        else -> execSmallCommit()
                    }
                }
            }

            // 5. Fine-tune down to 3 commits left (or ~10 KB remaining), then re-measure live create/update
            // sizes at the ACTUAL target sequence & revision digit width so sequence/revision digits cannot drift.
            while (true) {
                val st = observedNow()
                val rem = targetPersistedBytes - st.payloadBytes
                val commitsLeft = if (exactTargetLag != null) exactTargetLag - committedSinceSaved else Long.MAX_VALUE
                if (commitsLeft <= 3L) break
                val minHeadroom = if (exactTargetLag == null) maxOf(createSize, updateSize) * 20L + 1_200L else maxOf(createSize, updateSize) * 3L + 300L
                if (exactTargetLag == null && rem <= minHeadroom + 260L) break
                val maxNext = rem - minHeadroom
                if (maxNext < updateSize) break
                val targetSingle = minOf(maxNext, updateSize + 520L)
                val extraChars = ((targetSingle - updateSize) / 2L).toInt().coerceIn(0, 260)
                val nextRev = Revision(checkNotNull(supplierRev).value + 1L)
                execConfig(
                    LocalConfigurationRequestV1.ConfigureSupplier(
                        supplierRev,
                        LocalSupplierV1(supplierId, calibNames(extraChars), true),
                    ),
                )
                supplierRev = nextRev
            }

            // Re-measure live create & update sizes at the exact final sequence/revision digit width.
            // Advance supplierRev and currentHeadSeq past any power-of-10 digit-width boundary
            // (9->10, 99->100, 999->1000, etc.) so sequence/revision digits cannot drift on the final commits.
            if (exactTargetLag == null) {
                while ((checkNotNull(supplierRev).value.toString().length != (checkNotNull(supplierRev).value + 10L).toString().length ||
                    currentHeadSeq.toString().length != (currentHeadSeq + 10L).toString().length) &&
                    targetPersistedBytes - observedNow().payloadBytes > maxOf(createSize, updateSize) * 6L + 1_200L
                ) {
                    val nextRev = Revision(checkNotNull(supplierRev).value + 1L)
                    execConfig(
                        LocalConfigurationRequestV1.ConfigureSupplier(
                            supplierRev,
                            LocalSupplierV1(supplierId, calibNames(0), true),
                        ),
                    )
                    supplierRev = nextRev
                }
            }
            val liveUpdateSeq = execConfig(
                LocalConfigurationRequestV1.ConfigureSupplier(
                    supplierRev,
                    LocalSupplierV1(supplierId, calibNames(0), true),
                ),
            )
            supplierRev = Revision(checkNotNull(supplierRev).value + 1L)
            val liveUpdateSize = master.inspectEnvelopeSize(liveUpdateSeq)

            val liveCreateSeq = execConfig(
                LocalConfigurationRequestV1.ConfigureSupplier(
                    null,
                    LocalSupplierV1(id(), calibNames(0), true),
                ),
            )
            val liveCreateSize = master.inspectEnvelopeSize(liveCreateSeq)
            val liveParityDiffers = (liveCreateSize % 2L) != (liveUpdateSize % 2L)

            // If exactTargetLag == null, choose exact step count k >= 1 so every remaining commit stays
            // inside [liveUpdateSize, liveUpdateSize + 560], completely avoiding the [max+560, 2*min) dead zone.
            if (exactTargetLag == null) {
                val maxSpan = 560L
                val minCommit = minOf(liveCreateSize, liveUpdateSize)
                val remStart = targetPersistedBytes - observedNow().payloadBytes
                var k = 1L
                while (k * (minCommit + maxSpan) < remStart) k++
                var remainingSteps = k
                while (remainingSteps > 1L) {
                    val remNow = targetPersistedBytes - observedNow().payloadBytes
                    val idealStep = remNow / remainingSteps
                    val clampedStep = idealStep.coerceIn(liveUpdateSize, liveUpdateSize + maxSpan)
                    val extra = ((clampedStep - liveUpdateSize) / 2L).toInt().coerceIn(0, 280)
                    val nextRev = Revision(checkNotNull(supplierRev).value + 1L)
                    execConfig(
                        LocalConfigurationRequestV1.ConfigureSupplier(
                            supplierRev,
                            LocalSupplierV1(supplierId, calibNames(extra), true),
                        ),
                    )
                    supplierRev = nextRev
                    remainingSteps--
                }
            }

            // 6. Final commit: land to the EXACT single byte!
            val stBeforeFinal = observedNow()
            val rem = targetPersistedBytes - stBeforeFinal.payloadBytes
            val useCreate = when {
                (rem - liveCreateSize) in 0L..560L && (rem - liveCreateSize) % 2L == 0L -> true
                (rem - liveUpdateSize) in 0L..560L && (rem - liveUpdateSize) % 2L == 0L -> false
                else -> fail(
                    "Cannot calibrate final single commit: rem=$rem, liveCreateSize=$liveCreateSize, " +
                        "liveUpdateSize=$liveUpdateSize, liveParityDiffers=$liveParityDiffers, lag=$committedSinceSaved",
                )
            }
            if (useCreate) {
                val extraChars = ((rem - liveCreateSize) / 2L).toInt()
                execConfig(
                    LocalConfigurationRequestV1.ConfigureSupplier(
                        null,
                        LocalSupplierV1(id(), calibNames(extraChars), true),
                    ),
                )
            } else {
                val extraChars = ((rem - liveUpdateSize) / 2L).toInt()
                val nextRev = Revision(checkNotNull(supplierRev).value + 1L)
                execConfig(
                    LocalConfigurationRequestV1.ConfigureSupplier(
                        supplierRev,
                        LocalSupplierV1(supplierId, calibNames(extraChars), true),
                    ),
                )
                supplierRev = nextRev
            }
        }

        val finalStats = master.inspectJournalWindow(savedSeq, currentHeadSeq)
        assertEquals(
            targetPersistedBytes,
            finalStats.payloadBytes,
            "Exact persisted journal-envelope byte sum mismatch (lag=${currentHeadSeq - savedSeq}, stats=$finalStats)",
        )
        if (exactTargetLag != null) {
            assertEquals(exactTargetLag, currentHeadSeq - savedSeq, "Exact lag mismatch")
        }
        return finalStats
    }

    class ClientBundle(
        val appScope: CoroutineScope,
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val lanBusiness: LocalRpcRemoteDirectoryClient,
        val gateway: LocalEndpointBranchGateway?,
        val faultGate: Batch11TcpFaultGate,
        val scope: BranchScope,
        val deviceId: DomainId,
        val localAddress: String,
        val tcpPort: Int,
        val root: Path,
    ) {
        suspend fun close() {
            withContext(NonCancellable) {
                runCatching { gateway?.retryCleanup() }
                runCatching { rpc.close() }
                runCatching { journals.close() }
                appScope.cancel()
            }
        }
    }

    suspend fun openClientBundle(
        caseId: String,
        role: String,
        phase: String,
        root: Path,
        exchange: LanFixtureExchange,
        portKey: String = "master.port",
        profile: LocalMasterRpcWorkflowProfile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
    ): ClientBundle {
        exchange.putText("$role.pid.$phase", ProcessHandle.current().pid().toString())
        val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
        val scopeParts = exchange.awaitText("master.scope").split("/")
        val scope = BranchScope(DomainId(scopeParts[0]), DomainId(scopeParts[1]), DomainId(scopeParts[2]))
        val rawPlatform = LanLinuxClientTargetPlatform(root)
        val platform = LanPaymentPhysicalNativeSupport.platform(rawPlatform, root)
        val lan = frozenActivePrivateLan()

        val target: DesktopClientTargetHandle
        val originalPairingActionId: DomainId
        val targetDeviceId: DomainId
        val journalAction: LocalPairedDeviceCredentialJournalAction
        if (phase == "initial") {
            target = DesktopClientTargetHandle(
                DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")),
            )
            val sdk = target.acquireSdkIdentity(masterSdk.appId, "Frozen $caseId $role")
            exchange.put("$role.sdk", sdk.copyWireBytes())
            val challenge = LocalDevicePairingChallenge.decode(exchange.await("$role.challenge"))
            exchange.put("$role.possession", target.respond(challenge).copyWireBytes())
            val transfer = LocalDevicePairingMasterTransfer.decode(exchange.await("$role.master-transfer"))
            val approved = target.importApprovedMaster(transfer)
            originalPairingActionId = approved.originalPairingActionId
            targetDeviceId = approved.targetDeviceId
            exchange.putText("$role.pairing-action-id", originalPairingActionId.value)
            exchange.putText("$role.device-id", targetDeviceId.value)
            exchange.putText("$role.imported", targetDeviceId.value)
            journalAction = LocalPairedDeviceCredentialJournalAction.ENROLL
        } else {
            val rawTarget = DesktopDevicePairingTarget.openExisting(platform)
            originalPairingActionId = DomainId(exchange.awaitText("$role.pairing-action-id"))
            val expectedDeviceId = DomainId(exchange.awaitText("$role.device-id"))
            val recovered = rawTarget.recoverApprovedMaster(originalPairingActionId)
            assertEquals(expectedDeviceId, recovered.targetDeviceId)
            targetDeviceId = recovered.targetDeviceId
            target = DesktopClientTargetHandle(rawTarget)
            journalAction = LocalPairedDeviceCredentialJournalAction.REOPEN
        }

        val tcpPort = exchange.awaitText(portKey).toInt()
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val faultGate = Batch11TcpFaultGate()
        val rootOwner = Any()
        val custody = target.acquireCredentialJournalCustody(rootOwner, originalPairingActionId, journalAction)
        val journals = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
            DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                rootOwner,
                custody,
                LanProcessJournalSupport.storage(root),
                actorIntentAction = journalAction,
            ),
        ).credentials
        val rpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
            applicationScope = appScope,
            target = target,
            originalPairingActionId = originalPairingActionId,
            lan = lan,
            platform = { Batch11LoopbackTcpRpcPlatform.create(rawPlatform.identityStore(), clientFaultGate = faultGate) },
            requireNetwork = {},
        )
        rpc.acquire()
        connectWithRetry(rpc, RpcEndpoint(lan.localAddress, tcpPort))
        val directory = rpc.directoryClient(profile)
        val gateway = if (profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS) {
            val intents = checkNotNull(journals.actorIntentSource(rpc))
            val connection = localPairedClientConnection(
                directory,
                directory.connectionId,
                LocalClientDeviceIdentity(scope, targetDeviceId),
                LocalBranchDisplayLabels(scope, "Synthetic $caseId Company", "Synthetic $caseId Branch"),
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                acquirePhysicalBinding = { checkNotNull(journals.remotePhysicalBinding(rpc, directory)) },
            ) {
                directory.isCurrent() && journals.isCurrent()
            } as LocalRemoteBusinessClientConnection
            LocalEndpointBranchGateway.remoteBusiness(
                MutableStateFlow<LocalRemoteBusinessClientConnection?>(connection),
                journals.credentials,
                intents,
                null,
            )
        } else {
            null
        }
        return ClientBundle(appScope, rpc, journals, directory, gateway, faultGate, scope, targetDeviceId, lan.localAddress, tcpPort, root)
    }

    suspend fun connectWithRetry(rpc: LocalOriginalRpcClientOwner, endpoint: RpcEndpoint) {
        var attempt = 0
        var waitMs = 250L
        while (true) {
            if (attempt > 0) rpc.recoverTransport()
            try {
                rpc.connect(endpoint)
                return
            } catch (failure: RpcFailure) {
                if (failure.kind != RpcFailureKind.NotConnected ||
                    failure.phase != RpcFailurePhase.Negotiation ||
                    failure.executionEvidence != RpcExecutionEvidence.NotSent ||
                    ++attempt >= 8
                ) {
                    throw failure
                }
                delay(waitMs)
                waitMs = minOf(8_000L, waitMs * 2L)
            }
        }
    }

    suspend fun signInDirect(
        lanBusiness: LocalRpcRemoteDirectoryClient,
        login: String,
        password: String,
        explicitDeviceMove: Boolean = false,
    ): Pair<LocalGatewayCredentials, LocalSessionTokens> {
        val pw = password.toCharArray()
        val auth = lanBusiness.signIn(lanBusiness.connectionId, LocalLoginIdentifier(login), pw, explicitDeviceMove)
        pw.fill('\u0000')
        val ok = assertIs<LocalAuthenticationResult.Authenticated>(auth, "Direct sign-in failed for $login: $auth")
        return LocalGatewayCredentials(lanBusiness.connectionId, ok.tokens.access) to ok.tokens
    }

    fun skuPageRequest(after: DomainId? = null, limit: Int = 3): ReadRequest =
        ReadRequest(
            LocalConfigurationProfile.QUERY,
            LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, after = after, limit = limit)),
        )

    data class PinnedSkuPages(
        val items: List<LocalConfigurationListItemV1>,
        val cut: LocalMasterChangeCursorV1,
    )

    suspend fun readAllSkuPagesPinned(
        lanBusiness: LocalRpcRemoteDirectoryClient,
        creds: LocalGatewayCredentials,
        limit: Int = 3,
    ): PinnedSkuPages {
        val items = mutableListOf<LocalConfigurationListItemV1>()
        var after: DomainId? = null
        var pinnedCut: LocalMasterChangeCursorV1? = null
        while (true) {
            val reply = lanBusiness.snapshot(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuPageRequest(after, limit), pinnedCut)
            val snap = assertIs<LocalMasterChangesReplyV1.Snapshot>(reply, "Expected pinned SKU snapshot but got $reply")
            if (pinnedCut != null) {
                assertEquals(pinnedCut.branchRevision, snap.cursor.branchRevision)
                assertEquals(pinnedCut.sequence, snap.cursor.sequence)
                assertEquals(pinnedCut.journalHash, snap.cursor.journalHash)
            } else {
                pinnedCut = snap.cursor
            }
            val page = LocalConfigurationCodec.decodePage(snap.data.payload)
            items += page.items
            after = page.nextAfter ?: break
        }
        return PinnedSkuPages(items, checkNotNull(pinnedCut))
    }

    suspend fun readOnHandQuantitiesPinned(
        lanBusiness: LocalRpcRemoteDirectoryClient,
        creds: LocalGatewayCredentials,
        skuIds: List<DomainId>,
    ): Pair<Map<DomainId, Long>, LocalMasterChangeCursorV1> {
        val batch = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(
            lanBusiness.snapshotBatch(creds, LocalMasterRpcWorkflowProfile.LAN_BUSINESS, skuIds.map { LocalStockCommands.quantities(it) }),
        )
        val cut = batch.snapshots.first().cursor
        val map = linkedMapOf<DomainId, Long>()
        skuIds.forEachIndexed { idx, skuId ->
            val snap = batch.snapshots[idx]
            assertEquals(cut.branchRevision, snap.cursor.branchRevision)
            assertEquals(cut.sequence, snap.cursor.sequence)
            assertEquals(cut.journalHash, snap.cursor.journalHash)
            val page = LocalStockQueries.decodeQuantities(snap.data.payload)
            map[skuId] = page.rows.sumOf { it.onHand.scaled }
        }
        return map to cut
    }

    fun copyFile(src: Path, dst: Path) {
        Files.copy(src, dst, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Copies a closed Master directory tree while preserving POSIX permissions for native custody checks. */
    fun copyDirectorySnapshot(src: Path, dst: Path) {
        if (Files.exists(dst)) deleteTree(dst)
        Files.walk(src).use { stream ->
            stream.forEach { source ->
                val rel = src.relativize(source)
                val target = if (rel.toString().isEmpty()) dst else dst.resolve(rel)
                if (Files.isDirectory(source)) {
                    Files.createDirectories(target)
                } else {
                    target.parent?.let { Files.createDirectories(it) }
                    Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
                }
                runCatching { Files.setPosixFilePermissions(target, Files.getPosixFilePermissions(source)) }
            }
        }
    }

    /** Restores a closed Master directory tree cleanly from [backup] in place while preserving POSIX inodes. */
    fun restoreDirectorySnapshot(backup: Path, targetDir: Path) {
        if (!Files.exists(targetDir)) Files.createDirectories(targetDir)
        // 1. Delete only extra files/dirs not present in the clean backup (e.g., leftover -wal/-shm/tmp files),
        //    leaving every existing directory and native custody inode intact.
        val toRemove = mutableListOf<Path>()
        Files.walk(targetDir).use { stream ->
            stream.forEach { current ->
                val rel = targetDir.relativize(current)
                if (rel.toString().isNotEmpty() && !Files.exists(backup.resolve(rel))) {
                    toRemove.add(current)
                }
            }
        }
        toRemove.sortedByDescending { it.nameCount }.forEach { Files.deleteIfExists(it) }
        // 2. Restore any changed regular files in-place (preserving exact POSIX inodes) and skip identical files.
        Files.walk(backup).use { stream ->
            stream.forEach { source ->
                val rel = backup.relativize(source)
                val target = if (rel.toString().isEmpty()) targetDir else targetDir.resolve(rel)
                if (Files.isDirectory(source)) {
                    if (!Files.exists(target)) {
                        Files.createDirectories(target)
                        runCatching { Files.setPosixFilePermissions(target, Files.getPosixFilePermissions(source)) }
                    }
                } else {
                    target.parent?.let { if (!Files.exists(it)) Files.createDirectories(it) }
                    if (Files.isRegularFile(target)) {
                        if (Files.mismatch(source, target) != -1L) {
                            restoreFileInPlace(source, target)
                        }
                    } else {
                        Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.COPY_ATTRIBUTES)
                        runCatching { Files.setPosixFilePermissions(target, Files.getPosixFilePermissions(source)) }
                    }
                }
            }
        }
    }

    /** Overwrites an existing destination file in-place using streaming I/O so its POSIX inode stays identical without heap OOM. */
    fun restoreFileInPlace(src: Path, dst: Path) {
        FileChannel.open(src, StandardOpenOption.READ).use { input ->
            FileChannel.open(dst, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING).use { out ->
                val buf = java.nio.ByteBuffer.allocate(64 * 1024)
                while (true) {
                    buf.clear()
                    val read = input.read(buf)
                    if (read < 0) break
                    buf.flip()
                    while (buf.hasRemaining()) out.write(buf)
                }
                out.force(true)
            }
        }
    }

    fun assertFailClosedStorageUncertaintyException(label: String, err: Throwable?) {
        if (err is IllegalStateException &&
            (err.message?.contains("retired", ignoreCase = true) == true ||
                err.message?.contains("closed", ignoreCase = true) == true ||
                err.message?.contains("unavailable", ignoreCase = true) == true)
        ) {
            return
        }
        val rpc = assertIs<RpcFailure>(
            err,
            "$label: expected STORAGE_UNCERTAIN, fail-closed RpcFailure, or retired-client IllegalStateException, got $err",
        )
        assertTrue(
            rpc.kind in setOf(
                RpcFailureKind.Closed,
                RpcFailureKind.NotConnected,
                RpcFailureKind.UnknownOutcome,
                RpcFailureKind.DeadlineExceeded,
                RpcFailureKind.Unauthorized,
                RpcFailureKind.HandlerFailed,
            ),
            "$label: expected fail-closed transport/handler RpcFailureKind on tampered storage, got ${rpc.kind} ($rpc)",
        )
    }

    suspend fun assertChangesDeniedByAuthority(
        label: String,
        allowStorageUncertain: Boolean = false,
        allowUnknownQuery: Boolean = false,
        call: suspend () -> LocalMasterChangesReplyV1,
    ) {
        val outcome = runCatching { call() }
        if (outcome.isFailure) {
            val ex = outcome.exceptionOrNull()
            if (ex is IllegalStateException && ex.message?.contains("retired", ignoreCase = true) == true) {
                return
            }
            val rpc = assertIs<RpcFailure>(
                ex,
                "$label: expected RpcFailure(Unauthorized), retired client, or Unavailable(AUTHORIZATION_DENIED), got $ex",
            )
            assertTrue(
                rpc.kind == RpcFailureKind.Unauthorized ||
                    (allowStorageUncertain && rpc.kind in setOf(RpcFailureKind.Closed, RpcFailureKind.NotConnected, RpcFailureKind.UnknownOutcome)),
                "$label: expected Unauthorized RPC denial, got ${rpc.kind}",
            )
        } else {
            val unavailable = assertIs<LocalMasterChangesReplyV1.Unavailable>(
                outcome.getOrThrow(),
                "$label: expected Unavailable denial, got ${outcome.getOrThrow()}",
            )
            val allowed = buildSet {
                add(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
                if (allowStorageUncertain) add(LocalMasterChangesFailureV1.STORAGE_UNCERTAIN)
                if (allowUnknownQuery) add(LocalMasterChangesFailureV1.UNKNOWN_QUERY)
            }
            assertTrue(
                unavailable.reason in allowed,
                "$label: expected reason in $allowed, got ${unavailable.reason}",
            )
        }
    }
}

internal class Batch11TcpFaultGate {
    val blockAllOutbound = AtomicBoolean(false)
    val dropNextOutbound = AtomicBoolean(false)
    private val outboundHold = AtomicReference<Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>>?>(null)

    fun armHoldNextOutbound(): Pair<CompletableDeferred<Unit>, CompletableDeferred<Unit>> {
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        outboundHold.set(entered to release)
        return entered to release
    }

    suspend fun awaitOutboundHoldIfArmed() {
        val pair = outboundHold.getAndSet(null) ?: return
        pair.first.complete(Unit)
        pair.second.await()
    }

    fun shouldDropOutbound(): Boolean {
        if (blockAllOutbound.get()) return true
        return dropNextOutbound.compareAndSet(true, false)
    }

    fun disarm() {
        blockAllOutbound.set(false)
        dropNextOutbound.set(false)
        outboundHold.getAndSet(null)?.let { (entered, release) ->
            entered.complete(Unit)
            release.complete(Unit)
        }
    }
}

private class Batch11LoopbackTcpTransportFactory(
    private val clientFaultGate: Batch11TcpFaultGate?,
    private val serverFaultGate: Batch11TcpFaultGate?,
) : TransportFactory {
    override val descriptor: TransportDescriptor =
        TransportDescriptor(TransportKind.LAN, setOf(TransportCapability.DATA))

    override fun build(context: TransportContext): TransportPair =
        TransportPair(data = Batch11LoopbackTcpTransport(clientFaultGate, serverFaultGate), discovery = null)
}

private class Batch11LoopbackTcpTransport(
    private val clientFaultGate: Batch11TcpFaultGate?,
    private val serverFaultGate: Batch11TcpFaultGate?,
) : DataTransport, HasLocalTcpEndpoint {
    private val _tcpPort = MutableStateFlow<Int?>(null)
    private val incoming = Channel<RawConnection>(Channel.UNLIMITED)
    private val started = AtomicBoolean(false)
    private val closed = AtomicBoolean(false)
    @Volatile private var server: ServerSocket? = null
    @Volatile private var acceptThread: Thread? = null

    override val type: TransportKind = TransportKind.LAN
    override val priority: Int = 100
    override val tcpPort: StateFlow<Int?> = _tcpPort.asStateFlow()

    override suspend fun start(): Result<Unit> = withContext(Dispatchers.IO) {
        if (closed.get()) return@withContext Result.failure(IllegalStateException("Test TCP transport closed"))
        if (!started.compareAndSet(false, true)) return@withContext Result.success(Unit)
        val srv = ServerSocket(0, 50, InetAddress.getLoopbackAddress())
        server = srv
        _tcpPort.value = srv.localPort
        acceptThread = Thread({
            while (!closed.get() && !srv.isClosed) {
                val sock = try { srv.accept() } catch (_: IOException) { break }
                sock.tcpNoDelay = true
                if (!incoming.trySend(Batch11TcpRawConnection(sock, serverFaultGate)).isSuccess) {
                    runCatching { sock.close() }
                }
            }
        }, "pos-b11-tcp-accept-${srv.localPort}").apply {
            isDaemon = true
            start()
        }
        Result.success(Unit)
    }

    override suspend fun stop() {
        started.set(false)
        runCatching { server?.close() }
        server = null
        _tcpPort.value = null
    }

    override fun canConnect(peer: InternalPeer): Boolean =
        peer.transportHints.any { it.type == TransportKind.LAN && (it.port ?: 0) > 0 }

    override suspend fun connect(peer: InternalPeer): RawConnection = withContext(Dispatchers.IO) {
        val port = peer.transportHints.firstOrNull { it.type == TransportKind.LAN && (it.port ?: 0) > 0 }?.port
            ?: throw IllegalStateException("Test TCP peer has no LAN port hint")
        val sock = Socket()
        sock.tcpNoDelay = true
        sock.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), 10_000)
        Batch11TcpRawConnection(sock, clientFaultGate)
    }

    override fun incomingConnections(): Flow<RawConnection> = incoming.receiveAsFlow()

    override suspend fun close() {
        if (closed.compareAndSet(false, true)) {
            stop()
            incoming.close()
        }
    }

    private class Batch11TcpRawConnection(
        private val socket: Socket,
        private val faultGate: Batch11TcpFaultGate?,
    ) : RawConnection {
        private val _state = MutableStateFlow(ConnectionState.Connected)
        private val writeLock = Any()
        private val finished = AtomicBoolean(false)

        override val state: StateFlow<ConnectionState> = _state.asStateFlow()

        override suspend fun write(bytes: ByteArray): Unit = withContext(Dispatchers.IO) {
            if (finished.get()) throw IllegalStateException("Test TCP socket is closed")
            faultGate?.awaitOutboundHoldIfArmed()
            if (faultGate?.shouldDropOutbound() == true) {
                close()
                throw IOException("Injected Batch11 TCP outbound drop")
            }
            synchronized(writeLock) {
                val out = socket.getOutputStream()
                out.write(bytes)
                out.flush()
            }
        }

        override fun read(): Flow<ByteArray> = flow {
            val input = socket.getInputStream()
            val buf = ByteArray(65_536)
            while (true) {
                val n = try { input.read(buf) } catch (_: IOException) { -1 }
                if (n < 0) break
                if (n > 0) emit(buf.copyOf(n))
            }
            _state.value = ConnectionState.Closed
        }.flowOn(Dispatchers.IO)

        override suspend fun close() {
            withContext(Dispatchers.IO) {
                if (!finished.compareAndSet(false, true)) return@withContext
                _state.value = ConnectionState.Closed
                runCatching { socket.shutdownOutput() }
                runCatching { socket.close() }
            }
        }
    }
}

internal object Batch11LoopbackTcpRpcPlatform {
    @Suppress("UNCHECKED_CAST")
    fun create(
        store: JvmSecureIdentityStore,
        clientFaultGate: Batch11TcpFaultGate? = null,
        serverFaultGate: Batch11TcpFaultGate? = null,
    ): RpcPlatform {
        val constructor = Class.forName("dev.p2pkit.rpc.RpcPlatform")
            .getConstructor(Function1::class.java)
        val factory: (Any) -> P2pKit = { settings ->
            P2pKit.create {
                val configure = settings.javaClass.getMethod("configure", P2pKitBuilder::class.java)
                configure.invoke(settings, this)
                val transportsBuilder = P2pKitBuilder::class.java
                    .getMethod("getTransportsBuilder\$p2p_core").invoke(this) as TransportsBuilder
                val registrations = TransportsBuilder::class.java
                    .getMethod("getRegistrations\$p2p_core").invoke(transportsBuilder) as MutableList<Any>
                registrations.clear()
                jvmSecureIdentityStore(store)
                transports { register(Batch11LoopbackTcpTransportFactory(clientFaultGate, serverFaultGate)) }
                networkProvisioning { jvm() }
            }
        }
        return constructor.newInstance(factory) as RpcPlatform
    }
}
