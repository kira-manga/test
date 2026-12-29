package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.gateway.setup.*
import com.ukkera.pos.app.setup.*
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalConfigurationQueryV1
import com.ukkera.pos.catalog.store.LocalConfigurationRequestV1
import com.ukkera.pos.catalog.store.LocalConfigurationResultV1
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.KeyGenerator
import kotlinx.serialization.json.Json
import dev.p2pkit.core.ConnectionState
import dev.p2pkit.core.PeerIdentity
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcPhysicalSession
import dev.p2pkit.rpc.RpcPlatform
import dev.p2pkit.rpc.jvm
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import java.io.IOException
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.*

/**
 * Genuine native/coordinator verification for #463:
 * - Real LocalOriginalRpcClientOwner recovery when the approved local interface/DHCP address
 *   disappears: confirms old-role CLOSED, distinguishes LocalRpcClientRecoveryNetworkUnavailable
 *   from uncertain physical closure, retains the original peer pin, and recovers on a newly
 *   confirmed OrganizationLan.
 * - Real LocalSetupCoordinator recovery distinguishing:
 *   1) local interface/DHCP disappearance (observed networks change),
 *   2) native LocalSetupLanClientNetworkUnavailable (confirmed old close + departed local bind),
 *   3) unconfirmed physical close (remains UNKNOWN / CLOSE_UNCONFIRMED), and
 *   4) remote Master-only move (same local interface stays available; no local reselection prompt).
 */
class LanClientNetworkReselectionRecoveryTest {
    private fun activePrivateLan(): OrganizationLan {
        val iface = NetworkInterface.getNetworkInterfaces().toList()
            .first { it.isUp && !it.isLoopback }
        val addr = iface.inetAddresses.toList().filterIsInstance<Inet4Address>().first().hostAddress
        val octets = addr.split(".")
        val cidr = "${octets[0]}.${octets[1]}.${octets[2]}.0/24"
        return OrganizationLan(listOf(cidr), iface.name, addr, 0)
    }

    private suspend fun idle(coordinator: LocalSetupCoordinator): LocalSetupView = withTimeout(30_000) {
        coordinator.state.first { it.work == null }
    }

    private data class PairedCoordinatorClientFixture(
        val platform: LanLinuxClientTargetPlatform,
        val preparedTargetHandle: DesktopClientTargetHandle,
        val sdk: LocalDevicePairingSdkIdentityV2,
        val action: LocalDevicePairingAction,
        val proof: LocalDevicePairingPossession,
        val approved: LocalDevicePairingApprovedMaster,
        val admittedClientDeviceId: DomainId,
        val lanClerkActorId: DomainId,
    )

    private class ProductionLanAttachment(
        val gateway: LocalEndpointBranchGateway,
        val rpc: LocalOriginalRpcClientOwner,
        val journals: DesktopPairedDeviceClientCredentials,
        val connectionId: DomainId,
        val isEndpointCurrent: () -> Boolean,
    ) {
        suspend fun closeAll() {
            runCatching { gateway.closeAndAwait() }
            runCatching { rpc.close() }
            runCatching { journals.close() }
        }
    }

    private suspend fun openProductionLanAttachment(
        appScope: CoroutineScope,
        platform: LanLinuxClientTargetPlatform,
        journalStorage: DesktopClientJournalStorage,
        scope: BranchScope,
        admittedClientDeviceId: DomainId,
        originalPairingActionId: DomainId,
        activeLan: OrganizationLan,
        masterRpcEndpoint: RpcEndpoint,
        realMasterConnectionId: DomainId,
        credentialAction: LocalPairedDeviceCredentialJournalAction,
        actorIntentAction: LocalPairedDeviceCredentialJournalAction,
        isStillConnected: () -> Boolean,
        reachabilityGate: (() -> Boolean)? = null,
        existingTargetHandle: DesktopClientTargetHandle? = null,
    ): ProductionLanAttachment {
        val owner = Any()
        val targetHandle = existingTargetHandle ?: DesktopClientTargetHandle(DesktopDevicePairingTarget.openExisting(platform))
        var handedTargetToRpc = false
        var journals: DesktopPairedDeviceClientCredentials? = null
        var rpc: LocalOriginalRpcClientOwner? = null
        try {
            val custody = targetHandle.acquireCredentialJournalCustody(
                owner,
                originalPairingActionId,
                credentialAction,
            )
            val acquired = assertIs<DesktopPairedDeviceClientCredentialsResult.Opened>(
                DesktopPairedDeviceClientCredentials.acquireForActorIntents(
                    owner = owner,
                    custody = custody,
                    storage = journalStorage,
                    actorIntentAction = actorIntentAction,
                ),
                "Production DesktopPairedDeviceClientCredentials($credentialAction / $actorIntentAction) must open",
            )
            journals = acquired.credentials
            val heldRpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                applicationScope = appScope,
                target = targetHandle,
                originalPairingActionId = originalPairingActionId,
                lan = activeLan,
                platform = { TestLoopbackTcpRpcPlatform.create(platform.identityStore()) },
                requireNetwork = {},
            )
            handedTargetToRpc = true
            rpc = heldRpc
            heldRpc.acquire()
            heldRpc.connect(masterRpcEndpoint)
            val directory = heldRpc.directoryClient(LocalMasterRpcWorkflowProfile.WAREHOUSES)
            assertNotEquals(
                realMasterConnectionId,
                directory.connectionId,
                "Paired LAN Client RPC directory connectionId must be distinct from Master localConnectionId",
            )
            val productionIntentSource = assertNotNull(
                acquired.credentials.actorIntentSource(heldRpc),
                "Production PairedDeviceActorIntentSource must be available for $actorIntentAction",
            )
            val endpointForConnection: LocalMasterClient = if (reachabilityGate == null) {
                directory
            } else {
                object : LocalMasterClient {
                    override val health: StateFlow<LocalMasterEndpointHealth> = directory.health
                    override suspend fun signIn(
                        connectionId: DomainId,
                        login: LocalLoginIdentifier,
                        password: CharArray,
                        explicitDeviceMove: Boolean,
                    ): LocalAuthenticationResult {
                        assertNotEquals(realMasterConnectionId, connectionId)
                        if (!reachabilityGate()) {
                            password.fill('\u0000')
                            return LocalAuthenticationResult.Unavailable
                        }
                        return directory.signIn(connectionId, login, password, explicitDeviceMove)
                    }
                    override suspend fun refresh(credentials: LocalGatewayCredentials): LocalAuthenticationResult {
                        assertNotEquals(realMasterConnectionId, credentials.connectionId)
                        return if (!reachabilityGate()) LocalAuthenticationResult.Unavailable else directory.refresh(credentials)
                    }
                    override suspend fun current(credentials: LocalGatewayCredentials): LocalSessionViewResult {
                        assertNotEquals(realMasterConnectionId, credentials.connectionId)
                        return if (!reachabilityGate()) LocalSessionViewResult.Unavailable else directory.current(credentials)
                    }
                    override suspend fun logout(credentials: LocalGatewayCredentials): LocalSignOutResult {
                        assertNotEquals(realMasterConnectionId, credentials.connectionId)
                        return if (!reachabilityGate()) LocalSignOutResult.Unavailable else directory.logout(credentials)
                    }
                    override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply {
                        assertNotEquals(realMasterConnectionId, credentials.connectionId)
                        return if (!reachabilityGate()) {
                            MutationReply.Deferred(request.operationId, DeferredReason.STORAGE_UNCERTAIN)
                        } else {
                            directory.execute(credentials, request)
                        }
                    }
                    override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity): LookupReply {
                        assertNotEquals(realMasterConnectionId, credentials.connectionId)
                        return if (!reachabilityGate()) {
                            LookupReply.Deferred(identity.operationId, DeferredReason.STORAGE_UNCERTAIN)
                        } else {
                            directory.lookup(credentials, identity)
                        }
                    }
                    override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply {
                        assertNotEquals(realMasterConnectionId, credentials.connectionId)
                        return if (!reachabilityGate()) {
                            ReadReply.Unavailable(ReadFailure.STORAGE_UNCERTAIN)
                        } else {
                            directory.read(credentials, request)
                        }
                    }
                }
            }
            val connection = LocalDirectoryClientConnection(
                endpoint = endpointForConnection,
                connectionId = directory.connectionId,
                identity = LocalClientDeviceIdentity(scope, admittedClientDeviceId),
                labels = LocalBranchDisplayLabels(scope, "Synthetic Co", "Synthetic Branch"),
                profile = LocalMasterRpcWorkflowProfile.WAREHOUSES,
            ) { isStillConnected() && directory.isCurrent() && acquired.credentials.isCurrent() }
            val gateway = LocalEndpointBranchGateway.directoryOnly(
                connections = MutableStateFlow(connection),
                credentials = acquired.credentials.credentials,
                intents = productionIntentSource,
                profile = LocalMasterRpcWorkflowProfile.WAREHOUSES,
            )
            return ProductionLanAttachment(
                gateway = gateway,
                rpc = heldRpc,
                journals = acquired.credentials,
                connectionId = directory.connectionId,
                isEndpointCurrent = { directory.isCurrent() && acquired.credentials.isCurrent() },
            )
        } catch (failure: Throwable) {
            withContext(NonCancellable) {
                runCatching { rpc?.close() }
                if (!handedTargetToRpc) runCatching { targetHandle.close() }
                runCatching { journals?.close() }
            }
            throw failure
        }
    }

    private suspend fun preparePairedClientAndEnrolledClerk(
        root: Path,
        master: LanGenuineProcessEndpoint.LanGenuineMaster,
    ): PairedCoordinatorClientFixture {
        val masterClient = master.service.originalLocalClient()
        val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
            masterClient.recoverRpcMasterOriginal(),
        ).value
        val platform = LanLinuxClientTargetPlatform(root.resolve("client"))
        val target = DesktopDevicePairingTarget.prepareNew(platform, master.coordinates.scope, setOf("POS_CLIENT"))
        val targetHandle = DesktopClientTargetHandle(target)
        val sdk = targetHandle.acquireSdkIdentity(masterSdk.appId, "Synthetic coordinator DHCP client")
        val actionId = DomainId.random()
        val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
            masterClient.prepareSdkBoundDevicePairing(actionId, sdk),
        ).value
        val proof = targetHandle.respond(action.challenge)
        val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
            masterClient.proveDevicePairingTarget(action, proof),
        ).value
        val approval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
            masterClient.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
        assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval))
        val approved = targetHandle.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approval))

        val admittedClientDeviceId = approval.requested.admission.deviceId
        assertNotEquals(master.coordinates.deviceId, admittedClientDeviceId)
        val lanClerkActorId = DomainId.random()
        val lanClerkDef = master.account(
            actor = lanClerkActorId,
            login = "lan.clerk",
            actions = setOf(
                SecurityAction.WAREHOUSE_CONFIGURE,
                SecurityAction.CATALOG_READ,
                SecurityAction.OPERATION_RESULT_RECOVERY,
            ),
            devices = setOf(master.coordinates.deviceId, admittedClientDeviceId),
            administrativeActions = setOf(SecurityAction.WAREHOUSE_CONFIGURE),
        )
        val enrollReqId = DomainId.random()
        val enrollPrepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
            masterClient.prepareEmployeeEnrollment(enrollReqId, lanClerkDef, true),
        ).value
        val enrollConn = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
            masterClient.approveEmployeeEnrollment(enrollPrepared, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
        assertIs<LocalCredentialAdministrationResult.Applied>(
            enrollConn.provisionAccount(enrollReqId, lanClerkDef, "synthetic-lan-clerk-pass-2026".toCharArray()),
        )

        return PairedCoordinatorClientFixture(
            platform = platform,
            preparedTargetHandle = targetHandle,
            sdk = sdk,
            action = action,
            proof = proof,
            approved = approved,
            admittedClientDeviceId = admittedClientDeviceId,
            lanClerkActorId = lanClerkActorId,
        )
    }

    private suspend fun verifyPersistedWarehouseOnMaster(
        replacementSession: com.ukkera.pos.app.BranchUiSession,
        realMasterEndpoint: LocalMasterClient,
        realMasterConnectionId: DomainId,
        pendingWarehouseId: DomainId,
    ) {
        val persistedWhRead = assertIs<LocalReadResult.Available>(
            replacementSession.workflows.read(
                LocalWorkflowQuery(
                    LocalWorkflow.SETUP,
                    reference = LocalRecordReference(LocalRecordKind.WAREHOUSE, pendingWarehouseId),
                ),
            ),
        ).page
        val whText = persistedWhRead.records.joinToString("\n") { rec ->
            rec.title.english + " " + rec.title.arabic + " " + rec.values.joinToString(" ") { it.value.english + " " + it.value.arabic }
        }
        assertTrue(
            whText.contains("Pending WH 1") && whText.contains("مخزن معلق 1"),
            "Master SQLite must persist the committed warehouse after DHCP reselection: $whText",
        )
        val masterVerifyAuth = assertIs<LocalAuthenticationResult.Authenticated>(
            realMasterEndpoint.signIn(
                realMasterConnectionId,
                LocalLoginIdentifier("owner.one"),
                "synthetic-owner-pass-2026".toCharArray(),
                explicitDeviceMove = true,
            ),
        )
        try {
            val verifyCreds = LocalGatewayCredentials(realMasterConnectionId, masterVerifyAuth.tokens.access)
            val directRead = assertIs<ReadReply.Data>(
                realMasterEndpoint.read(
                    verifyCreds,
                    ReadRequest(
                        LocalConfigurationProfile.QUERY,
                        LocalConfigurationCodec.query(
                            LocalConfigurationQueryV1(LocalConfigurationProfile.WAREHOUSE, pendingWarehouseId),
                        ),
                    ),
                ),
            )
            val decodedPage = LocalConfigurationCodec.decodePage(directRead.payload)
            val decodedWh = decodedPage.items.single { it.id == pendingWarehouseId }
            assertEquals("Pending WH 1", decodedWh.names?.english)
            assertEquals("مخزن معلق 1", decodedWh.names?.arabic)
            assertEquals(true, decodedWh.active)
        } finally {
            masterVerifyAuth.tokens.destroy()
        }
    }

    /**
     * Genuine DesktopDevicePairingTarget + LocalOriginalRpcClientOwner recovery on real RpcPlatform.jvm:
     * 1) Acquire on valid local loopback interface.
     * 2) Attempt recovery with a departed local interface/IP that cannot bind -> old physical role
     *    confirms CLOSED, LocalRpcClientRecoveryNetworkUnavailable is raised (NOT uncertain close),
     *    and original identity + approvedMaster peer pin remain retained.
     * 3) Recover with a newly confirmed valid local interface -> succeeds with the exact same
     *    RpcLocalIdentity and approvedMaster peer pin.
     * 4) Also verify retireTransportForReselection() followed by clean close() releases the slot.
     */
    @Test
    fun rpcClientOwnerDistinguishesConfirmedCloseWithUnavailableNetworkAndPreservesOriginalPeerPin(): Unit = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-rpc-reselect-463-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client"))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            val validLan = activePrivateLan()
            val departedLan = OrganizationLan(listOf("10.254.254.0/24"), "nonexistent-dhcp-iface0", "10.254.254.99", 0)
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            var owner: LocalOriginalRpcClientOwner? = null
            var targetHandle: DesktopClientTargetHandle? = null
            try {
                master.installAndOpen()
                val masterClient = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value
                val platform = LanLinuxClientTargetPlatform(root.resolve("client"))
                val target = DesktopClientTargetHandle(
                    DesktopDevicePairingTarget.prepareNew(platform, master.coordinates.scope, setOf("POS_CLIENT")),
                ).also { targetHandle = it }
                val sdk = target.acquireSdkIdentity(masterSdk.appId, "Synthetic DHCP recovery client")
                val actionId = DomainId.random()
                val action = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.prepareSdkBoundDevicePairing(actionId, sdk),
                ).value
                val proof = target.respond(action.challenge)
                val proved = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingAction>>(
                    masterClient.proveDevicePairingTarget(action, proof),
                ).value
                val approval = assertIs<LocalCompanyAuthorityResult.Value<LocalDevicePairingApproval>>(
                    masterClient.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()),
                ).value
                assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval))
                val approved = target.importApprovedMaster(LocalDevicePairingMasterTransfer.capture(approval))

                val platformCalls = AtomicInteger(0)
                val clientOwner = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                    applicationScope = appScope,
                    target = target,
                    originalPairingActionId = action.originalActionId,
                    lan = validLan,
                    platform = {
                        val call = platformCalls.incrementAndGet()
                        if (call == 2) {
                            // Simulates departed local interface / DHCP bind failure after old role confirms CLOSED.
                            throw IOException("Local interface nonexistent-dhcp-iface0 unavailable")
                        }
                        RpcPlatform.jvm(platform.identityStore())
                    },
                    requireNetwork = {},
                ).also { owner = it; targetHandle = null }

                val initialIdentity = clientOwner.acquire()
                assertEquals(LocalRpcFactoryPhase.READY, clientOwner.phase.value)
                assertEquals(approved.masterSdkOriginal.fingerprint, assertNotNull(clientOwner.approvedMaster.value).masterSdkOriginal.fingerprint)

                // Simulate departed local interface/DHCP bind failure after old role confirms CLOSED:
                // supply a platform whose bind fails for the departed LAN while still confirming old close.
                assertFailsWith<LocalRpcClientRecoveryNetworkUnavailable> {
                    clientOwner.recoverTransport(departedLan)
                }
                // Original peer pin remains retained after confirmed old-role close + unavailable local bind.
                assertEquals(
                    approved.masterSdkOriginal.fingerprint,
                    assertNotNull(clientOwner.approvedMaster.value).masterSdkOriginal.fingerprint,
                )

                // Recover with a newly confirmed valid local interface: same identity & same original peer pin!
                val recoveredIdentity = clientOwner.recoverTransport(validLan)
                assertEquals(LocalRpcFactoryPhase.READY, clientOwner.phase.value)
                assertEquals(initialIdentity.appId, recoveredIdentity.appId)
                assertEquals(initialIdentity.peerId, recoveredIdentity.peerId)
                assertEquals(initialIdentity.fingerprint, recoveredIdentity.fingerprint)
                assertEquals(
                    approved.masterSdkOriginal.fingerprint,
                    assertNotNull(clientOwner.approvedMaster.value).masterSdkOriginal.fingerprint,
                )

                // Retire for reselection (confirmed old-role close without immediate rebind), then close cleanly.
                clientOwner.retireTransportForReselection()
                assertEquals(
                    approved.masterSdkOriginal.fingerprint,
                    assertNotNull(clientOwner.approvedMaster.value).masterSdkOriginal.fingerprint,
                )
                clientOwner.close()
                assertEquals(LocalRpcFactoryPhase.CLOSED, clientOwner.phase.value)
                owner = null
            } finally {
                runCatching { owner?.close() }
                runCatching { targetHandle?.close() }
                appScope.cancel()
                runCatching { master.close() }
                root.toFile().deleteRecursively()
            }
        }
    }

    /**
     * Full LocalSetupCoordinator verification covering all four #463 scenarios:
     * 1) Local interface / DHCP address disappears -> confirmed old-role close -> UNAVAILABLE +
     *    networkReselectionRequired=true + NATIVE_UNAVAILABLE (NEVER CLOSE_UNCONFIRMED) -> explicit
     *    recoverLanClientWithNetwork(newInput) preserves original Master pin & pending operation IDs.
     * 2) Native LocalSetupLanClientNetworkUnavailable during recovery (e.g. Wi-Fi off / bind failed) ->
     *    UNAVAILABLE + networkReselectionRequired=true + NATIVE_UNAVAILABLE (NEVER CLOSE_UNCONFIRMED).
     * 3) Remote Master-only move while local interface/address stays present -> NO local reselection
     *    prompt; recovers directly on the same local interface.
     * 4) Genuine unconfirmed physical close -> remains UNKNOWN + CLOSE_UNCONFIRMED.
     */
    @Test
    fun coordinatorDistinguishesLocalInterfaceChangeFromMasterMoveAndUnconfirmedClose(): Unit = runBlocking {
        withTimeout(180_000) {
            val root = Files.createTempDirectory(
                Path.of(System.getProperty("user.home")),
                "pos-coord-reselect-463-",
                PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")),
            )
            LanProcessNativeSupport.privateDirectory(root.resolve("master"))
            LanProcessNativeSupport.privateDirectory(root.resolve("client"))
            LanProcessNativeSupport.privateDirectory(root.resolve("ui"))
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val activeLan = activePrivateLan()
            var masterRpcHost: DesktopOriginalRpcHostOwner? = null
            var currentAttachment: ProductionLanAttachment? = null
            var realTarget: DesktopDevicePairingTarget? = null
            try {
                master.installAndOpen(
                    additionalOwnerActions = setOf(
                        SecurityAction.WAREHOUSE_CONFIGURE,
                        SecurityAction.CATALOG_READ,
                        SecurityAction.OPERATION_RESULT_RECOVERY,
                    ),
                    administrativeOwnerActions = setOf(SecurityAction.WAREHOUSE_CONFIGURE),
                )
                val realMasterEndpoint = checkNotNull(master.service.client)
                val realMasterConnectionId = checkNotNull(master.service.localConnectionId)
                val masterClient = master.service.originalLocalClient()
                val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                    masterClient.recoverRpcMasterOriginal(),
                ).value
                val paired = preparePairedClientAndEnrolledClerk(root, master)
                val platform = paired.platform
                val sdk = paired.sdk
                val action = paired.action
                val proof = paired.proof
                val approved = paired.approved
                val admittedClientDeviceId = paired.admittedClientDeviceId
                val journalStorage = LanProcessJournalSupport.storage(root.resolve("client"))

                val host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                    master.factory.owner,
                    appScope,
                    masterClient,
                    activeLan,
                    false,
                ) { TestLoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(SelfOwnedNativeProfileV1.LIVE)) }.also { masterRpcHost = it }
                host.acquire()
                host.start()
                val masterRpcEndpoint = host.endpoint()

                // One-time production ENROLL of the paired device credential journal, actor allocation
                // ledger, and lan.clerk encrypted intent journal through DesktopPairedDeviceClientCredentials
                // + PairedDeviceActorIntentSource over genuine P2pKit LAN RPC.
                val enrollAttachment = openProductionLanAttachment(
                    appScope = appScope,
                    platform = platform,
                    journalStorage = journalStorage,
                    scope = master.coordinates.scope,
                    admittedClientDeviceId = admittedClientDeviceId,
                    originalPairingActionId = approved.originalPairingActionId,
                    activeLan = activeLan,
                    masterRpcEndpoint = masterRpcEndpoint,
                    realMasterConnectionId = realMasterConnectionId,
                    credentialAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
                    actorIntentAction = LocalPairedDeviceCredentialJournalAction.ENROLL,
                    isStillConnected = { true },
                    existingTargetHandle = paired.preparedTargetHandle,
                )
                try {
                    val enrolledSession = assertIs<com.ukkera.pos.app.SignInResult.Authenticated<com.ukkera.pos.app.BranchUiSession>>(
                        enrollAttachment.gateway.signIn("lan.clerk", "synthetic-lan-clerk-pass-2026".toCharArray(), explicitDeviceMove = false),
                    ).session
                    try {
                        assertEquals(LocalSessionEndResult.REVOKED, enrolledSession.logout())
                    } finally {
                        enrolledSession.close()
                    }
                } finally {
                    enrollAttachment.closeAll()
                }

                val initialNetwork = LocalSetupLanNetwork("wlan0", "192.168.10.25", "192.168.10.0/24")
                val movedDhcpNetwork = LocalSetupLanNetwork("wlan1", "192.168.20.42", "192.168.20.0/24")
                val initialMasterEndpoint = LocalSetupLanEndpoint("192.168.10.5", 9443)
                val movedMasterCandidateId = DomainId.random()
                var transportReachable = true
                val pendingOperationId = OperationId.random()
                val pendingWarehouseId = DomainId.random()
                val pendingIntent = LocalCommandIntent(
                    operationId = pendingOperationId,
                    action = LocalAction.WAREHOUSE_CONFIGURE,
                    formVersion = 1,
                    reference = null,
                    values = listOf(
                        LocalScalarInput(LocalField.WAREHOUSE_ID, LocalScalarValue.Identifier(pendingWarehouseId)),
                        LocalScalarInput(LocalField.NEW_ITEM, LocalScalarValue.Flag(true)),
                        LocalScalarInput(LocalField.NAME_ENGLISH, LocalScalarValue.Text("Pending WH 1")),
                        LocalScalarInput(LocalField.NAME_ARABIC, LocalScalarValue.Text("مخزن معلق 1")),
                        LocalScalarInput(LocalField.ACTIVE, LocalScalarValue.Flag(true)),
                    ),
                )

                val observedNetworks = MutableStateFlow(listOf(initialNetwork))
                val retireCalls = AtomicInteger(0)
                val recoverCalls = mutableListOf<LocalSetupLanSettings?>()
                val connectEndpoints = mutableListOf<LocalSetupLanEndpoint>()
                val issuedPeerConnectionIds = mutableListOf<DomainId>()
                val discoveryStarts = AtomicInteger(0)
                var nextRecoverThrowsNetworkUnavailable = false
                var nextRecoverThrowsUnconfirmedClose = false

                val discoveredFlow = MutableStateFlow<List<LocalSetupLanDiscoveredMaster>>(emptyList())
                val retainedPeerPin = approved.masterSdkOriginal.fingerprint
                val publishedAuths = mutableListOf<LocalSetupLanAuthentication>()
                var activeLanSettings: LocalSetupLanSettings? = null
                val fakeClient = object : LocalSetupLanClient {
                    private var connected = false
                    private var currentAuth: LocalSetupLanAuthentication? = null
                    private suspend fun releaseAttachment() {
                        currentAuth?.denyNewWork()
                        currentAuth = null
                        currentAttachment?.closeAll()
                        currentAttachment = null
                    }
                    private suspend fun issueAuth(directReplacement: Boolean): LocalSetupLanAuthentication {
                        releaseAttachment()
                        realTarget?.let { runCatching { it.close() }; realTarget = null }
                        val settings = checkNotNull(activeLanSettings) { "Expected retained LocalSetupLanSettings" }
                        val credAction = checkNotNull(settings.credentialAction)
                        val actorAction = checkNotNull(settings.actorIntentAction)
                        var denied = false
                        val attachment = openProductionLanAttachment(
                            appScope = appScope,
                            platform = platform,
                            journalStorage = journalStorage,
                            scope = master.coordinates.scope,
                            admittedClientDeviceId = admittedClientDeviceId,
                            originalPairingActionId = approved.originalPairingActionId,
                            activeLan = activeLan,
                            masterRpcEndpoint = masterRpcEndpoint,
                            realMasterConnectionId = realMasterConnectionId,
                            credentialAction = credAction,
                            actorIntentAction = actorAction,
                            isStillConnected = { connected && !denied },
                            reachabilityGate = if (directReplacement) null else ({ transportReachable }),
                        )
                        currentAttachment = attachment
                        issuedPeerConnectionIds += attachment.connectionId
                        val auth = object : LocalSetupLanAuthentication {
                            override val gateway: com.ukkera.pos.app.BranchUiGateway = attachment.gateway
                            override fun isCurrent(): Boolean =
                                connected && !denied && attachment.gateway.configured && attachment.isEndpointCurrent()
                            override fun denyNewWork() {
                                denied = true
                                attachment.gateway.close()
                            }
                        }
                        currentAuth = auth
                        return auth
                    }
                    var simulatedSilentDrop = false
                    override fun transportConnectedNow(): Boolean = connected && !simulatedSilentDrop
                    override val discoveredMasters: Flow<List<LocalSetupLanDiscoveredMaster>> = discoveredFlow
                    override suspend fun startDiscovery() {
                        discoveryStarts.incrementAndGet()
                        discoveredFlow.value = listOf(
                            LocalSetupLanDiscoveredMaster(
                                candidateId = movedMasterCandidateId,
                                displayName = "Approved Master",
                                fingerprint = retainedPeerPin.value,
                                matchesOriginalMaster = true,
                            ),
                        )
                    }
                    override suspend fun connectDiscovered(candidateId: DomainId) {
                        assertEquals(movedMasterCandidateId, candidateId)
                        connected = true
                        transportReachable = true
                        issueAuth(directReplacement = true)
                    }
                    override suspend fun connect(endpoint: LocalSetupLanEndpoint) {
                        connectEndpoints += endpoint
                        connected = true
                        simulatedSilentDrop = false
                        transportReachable = true
                        issueAuth(directReplacement = false)
                    }
                    override suspend fun retireTransportForReselection() {
                        retireCalls.incrementAndGet()
                        connected = false
                        releaseAttachment()
                    }
                    override suspend fun recoverTransport() = recoverTransport(null)
                    override suspend fun recoverTransport(replacement: LocalSetupLanSettings?) {
                        recoverCalls += replacement
                        if (replacement != null) activeLanSettings = replacement
                        connected = false
                        releaseAttachment()
                        if (nextRecoverThrowsUnconfirmedClose) {
                            nextRecoverThrowsUnconfirmedClose = false
                            throw IOException("Simulated unconfirmed physical role close")
                        }
                        if (nextRecoverThrowsNetworkUnavailable) {
                            nextRecoverThrowsNetworkUnavailable = false
                            throw LocalSetupLanClientNetworkUnavailable("Old role confirmed CLOSED; local bind unavailable")
                        }
                    }
                    override suspend fun authentication(): LocalSetupLanAuthentication? = currentAuth
                    override suspend fun close() {
                        connected = false
                        releaseAttachment()
                    }
                }

                val openedTarget = DesktopDevicePairingTarget.openExisting(platform).also { realTarget = it }
                val storages = DesktopSetupStorages(root.resolve("ui"))
                val intents = LocalFreshDevicePairingIntents(storages.freshTarget, storages.freshMaster)
                val intentId = DomainId.random()
                intents.beginTarget(intentId, master.coordinates.scope, setOf("POS_CLIENT"), masterSdk.appId.value, "Synthetic coordinator DHCP client")
                intents.markTargetPreparation(intentId)
                intents.retainTargetReference(intentId, openedTarget.original())
                intents.markTargetSdkAttempt(intentId)
                intents.retainTargetSdkIdentity(intentId, sdk)
                intents.markTargetResponse(intentId, action.challenge)
                intents.retainTargetPossession(intentId, proof)
                val freshAdapter = object : LocalSetupFreshDeviceTarget {
                    override val compositionProfile = com.ukkera.pos.security.LocalMasterSdkProfileV1
                    override suspend fun original(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetReference> =
                        LocalSetupFreshDeviceTargetResult.Value(checkNotNull(realTarget).original())
                    override suspend fun descriptor(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingTargetDescriptor> =
                        LocalSetupFreshDeviceTargetResult.Value(checkNotNull(realTarget).descriptor())
                    override suspend fun recoverSdkIdentity(): LocalSetupFreshDeviceTargetResult<LocalDevicePairingSdkIdentityV2> =
                        LocalSetupFreshDeviceTargetResult.Value(checkNotNull(realTarget).recoverSdkIdentity())
                    override suspend fun recoverPossession(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingPossession> =
                        LocalSetupFreshDeviceTargetResult.Value(checkNotNull(realTarget).recoverPossession(originalPairingActionId))
                    override suspend fun acquireSdkIdentity(appId: dev.p2pkit.core.AppId, deviceName: String) = error("unused")
                    override suspend fun respond(challenge: LocalDevicePairingChallenge) = error("unused")
                    override suspend fun importApprovedMaster(transfer: LocalDevicePairingMasterTransfer) = error("unused")
                    override suspend fun recoverApprovedMaster(originalPairingActionId: DomainId): LocalSetupFreshDeviceTargetResult<LocalDevicePairingApprovedMaster> =
                        LocalSetupFreshDeviceTargetResult.Value(checkNotNull(realTarget).recoverApprovedMaster(originalPairingActionId))
                    override suspend fun beginAfterKnownUnsigned(retirement: LocalDevicePairingUnsignedRetirement) = error("unused")
                    override fun denyNewWork() { realTarget?.denyNewWork() }
                    override suspend fun close() { realTarget?.let { runCatching { it.close() }; realTarget = null } }
                }

                var retainedSettings: LocalSetupLanSettings? = null
                val services = object : LocalSetupNativeServices {
                    override val compositionProfile = com.ukkera.pos.security.LocalMasterSdkProfileV1
                    override suspend fun openProvisioner(originalOnly: Boolean) = error("unused")
                    override suspend fun openTarget(preparation: Boolean) = error("unused")
                    override suspend fun openMaster(context: SelfOwnedLocalSecurityContext) = error("unused")
                    override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext) = error("unused")
                    override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction) = error("unused")
                    override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection) = false
                    override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
                    override fun publishLanAuthentication(
                        owner: Any,
                        client: LocalSetupLanClient,
                        authentication: LocalSetupLanAuthentication,
                    ) {
                        publishedAuths += authentication
                    }
                    override fun withdrawClient(owner: Any) = Unit
                    override suspend fun prepareFreshDeviceTarget(scope: BranchScope, capabilities: Set<String>) = error("unused")
                    override suspend fun openOriginalFreshDeviceTarget(): LocalSetupFreshDeviceTargetOpenResult =
                        LocalSetupFreshDeviceTargetOpenResult.Opened(freshAdapter)
                    override suspend fun observeLanNetworks(): List<LocalSetupLanNetwork> = observedNetworks.value
                    override fun retainLanHost(master: LocalSetupMaster, scope: CoroutineScope, settings: LocalSetupLanSettings) = error("unused")
                    override fun retainLanClient(
                        target: LocalSetupFreshDeviceTarget,
                        scope: CoroutineScope,
                        originalPairingActionId: DomainId,
                        settings: LocalSetupLanSettings,
                    ): LocalSetupLanClient {
                        assertEquals(action.originalActionId, originalPairingActionId)
                        retainedSettings = settings
                        activeLanSettings = settings
                        return fakeClient
                    }
                }

                val coordinator = LocalSetupCoordinator(
                    services = services,
                    employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
                    launchRecord = LocalMasterLaunchRecord(storages.launch),
                    execution = DesktopLocalSetupExecution(),
                    beforeRetirement = { _, _ -> },
                    beforeClientHosting = {},
                    freshDevicePairingIntents = intents,
                )
                try {
                    coordinator.inspectOriginalFreshDeviceTarget()
                    val inspectedView = idle(coordinator)
                    val reviewId = assertNotNull(inspectedView.freshDevicePairing?.reviewId)
                    coordinator.recoverApprovedPairingMaster(reviewId)
                    val readyView = idle(coordinator)
                    assertTrue(
                        readyView.lan.clientAvailable,
                        "Client LAN attachment should be available after target recovery: phase=${readyView.phase}, stage=${readyView.freshDevicePairing?.stage}, problem=${readyView.problem}, lan=${readyView.lan}",
                    )

                    val initialInput = LocalSetupLanInput(
                        allowedSubnets = listOf(initialNetwork.subnet),
                        interfaceName = initialNetwork.interfaceName,
                        localAddress = initialNetwork.localAddress,
                        listenPort = 0,
                        credentialAction = LocalPairedDeviceCredentialJournalAction.REOPEN,
                        workflow = LocalSetupLanWorkflow.WAREHOUSES,
                        actorIntentAction = LocalPairedDeviceCredentialJournalAction.REOPEN,
                    )
                    coordinator.connectLanClient(initialInput, initialMasterEndpoint)
                    val connected = idle(coordinator)
                    assertEquals(LocalSetupLanStatus.CONNECTED, connected.lan.status)
                    assertFalse(connected.lan.networkReselectionRequired)
                    assertEquals(initialMasterEndpoint, connected.lan.endpoint)

                    // Authenticate on the original connected LAN session, stage and dispatch a real
                    // encrypted-journal WAREHOUSE_CONFIGURE operation, and lose transport mid-dispatch.
                    val originalAuth = publishedAuths.last()
                    assertTrue(originalAuth.isCurrent())
                    val initialPeerConnectionId = issuedPeerConnectionIds.last()
                    assertNotEquals(realMasterConnectionId, initialPeerConnectionId)
                    val originalSession = assertIs<com.ukkera.pos.app.SignInResult.Authenticated<com.ukkera.pos.app.BranchUiSession>>(
                        originalAuth.gateway.signIn("lan.clerk", "synthetic-lan-clerk-pass-2026".toCharArray(), explicitDeviceMove = false),
                    ).session
                    assertIs<LocalStageResult.Staged>(originalSession.workflows.stage(pendingIntent))
                    transportReachable = false
                    assertIs<LocalOperationResult.Unresolved>(originalSession.workflows.submit(pendingOperationId))
                    // While transport is lost mid-dispatch, staging a second operation fails closed as Uncertain
                    // (Master session cannot be verified and encrypted journal holds the unresolved operation).
                    assertIs<LocalStageResult.Uncertain>(
                        originalSession.workflows.stage(
                            LocalCommandIntent(
                                operationId = OperationId.random(),
                                action = pendingIntent.action,
                                formVersion = pendingIntent.formVersion,
                                reference = pendingIntent.reference,
                                values = pendingIntent.values,
                            ),
                        ),
                    )
                    assertIs<LocalPendingResult.Unavailable>(originalSession.workflows.pending())
                    assertEquals(
                        pendingOperationId,
                        assertIs<LocalOperationResult.Unresolved>(originalSession.workflows.lookup(pendingOperationId)).operationId,
                    )

                    // Scenario 3 FIRST (remote Master-only move while local interface stays intact):
                    // Local interface wlan0/192.168.10.25 is STILL present; recovery must NOT prompt for reselection.
                    coordinator.recoverLanClient()
                    val remoteMoveRecovered = idle(coordinator)
                    assertEquals(LocalSetupLanStatus.CONNECTED, remoteMoveRecovered.lan.status)
                    assertFalse(remoteMoveRecovered.lan.networkReselectionRequired)
                    assertNull(remoteMoveRecovered.problem)
                    assertEquals(0, retireCalls.get())
                    assertEquals(listOf<LocalSetupLanSettings?>(null), recoverCalls)

                    // Scenario 3B (Wave 7: Master IP/port change without re-pairing + foreground liveness probe,
                    // specifically invoked while setup presentation is locked — matching UkkeraApp's real state!):
                    coordinator.lockPresentation()
                    assertTrue(coordinator.state.value.locked)
                    val updatedMasterEndpoint = LocalSetupLanEndpoint("192.168.10.99", 55443)
                    coordinator.recoverLanClientWithEndpoint(updatedMasterEndpoint)
                    val endpointUpdated = idle(coordinator)
                    assertEquals(LocalSetupLanStatus.CONNECTED, endpointUpdated.lan.status)
                    assertNull(endpointUpdated.problem)
                    assertEquals(approved.masterSdkOriginal.fingerprint, retainedPeerPin)
                    assertEquals(updatedMasterEndpoint, connectEndpoints.last())

                    // Resume presentation to verify endpoint projection and test manual recoverLanClient while locked.
                    coordinator.resumePresentation()
                    assertEquals(updatedMasterEndpoint, coordinator.state.value.lan.endpoint)

                    // Simulate silent OS sleep drop and trigger foreground-resume liveness probe.
                    fakeClient.simulatedSilentDrop = true
                    coordinator.probeLanClientLiveness()
                    val probedBackConnected = coordinator.state.first { view ->
                        view.work == null &&
                            view.lan.status == LocalSetupLanStatus.CONNECTED &&
                            recoverCalls.size >= 3
                    }
                    assertEquals(updatedMasterEndpoint, probedBackConnected.lan.endpoint)
                    assertNull(probedBackConnected.problem)
                    assertEquals(approved.masterSdkOriginal.fingerprint, retainedPeerPin)

                    // Scenario 1 (local Wi-Fi / DHCP address changes: wlan0/192.168.10.25 disappears -> wlan1/192.168.20.42):
                    observedNetworks.value = listOf(movedDhcpNetwork)
                    transportReachable = false
                    coordinator.recoverLanClient()
                    val departedView = idle(coordinator)
                    assertEquals(LocalSetupLanStatus.UNAVAILABLE, departedView.lan.status)
                    assertTrue(departedView.lan.networkReselectionRequired, "Departed local interface must prompt explicit reselection")
                    assertEquals(LocalSetupProblem.NATIVE_UNAVAILABLE, departedView.problem)
                    assertNotEquals(LocalSetupProblem.CLOSE_UNCONFIRMED, departedView.problem)
                    assertEquals(listOf(movedDhcpNetwork), departedView.lan.networks)
                    assertEquals(1, retireCalls.get())
                    assertFalse(originalAuth.isCurrent(), "Original LAN authentication must be retired on DHCP departure")
                    assertIs<LocalPendingResult.Unavailable>(originalSession.workflows.pending())
                    assertEquals(approved.masterSdkOriginal.fingerprint, retainedPeerPin)

                    // Operator explicitly selects the newly observed wlan1/192.168.20.42 network.
                    coordinator.recoverLanClientWithNetwork(
                        LocalSetupLanInput(
                            allowedSubnets = listOf(movedDhcpNetwork.subnet),
                            interfaceName = movedDhcpNetwork.interfaceName,
                            localAddress = movedDhcpNetwork.localAddress,
                            listenPort = 0,
                        ),
                    )
                    val reselectedView = idle(coordinator)
                    assertFalse(reselectedView.lan.networkReselectionRequired)
                    assertNull(reselectedView.problem)
                    assertTrue(reselectedView.lan.discoveryActive, "Out-of-subnet old Master endpoint should fall back to discovery for the same approved Master")
                    val appliedSettings = assertNotNull(recoverCalls.last())
                    assertEquals(movedDhcpNetwork.interfaceName, appliedSettings.lan.interfaceName)
                    assertEquals(movedDhcpNetwork.localAddress, appliedSettings.lan.localAddress)
                    assertEquals(LocalSetupLanWorkflow.WAREHOUSES, appliedSettings.workflow)
                    assertEquals(LocalPairedDeviceCredentialJournalAction.REOPEN, appliedSettings.credentialAction)
                    assertEquals(LocalPairedDeviceCredentialJournalAction.REOPEN, appliedSettings.actorIntentAction)
                    assertNotNull(retainedSettings)

                    // Close the retired UI session; fakeClient.connectDiscovered will reopen the paired
                    // device credential journal, actor allocation ledger, and actor intent journal strictly
                    // via production DesktopPairedDeviceClientCredentials.acquireForActorIntents(REOPEN) +
                    // PairedDeviceActorIntentSource.
                    originalSession.close()

                    // Complete reconnection to the same approved Master discovered on the new network BEFORE
                    // authenticating a replacement session to recover and commit the original pending operation.
                    val discoveredOrConnected = coordinator.state.first { view ->
                        view.work == null && (
                            view.lan.status == LocalSetupLanStatus.CONNECTED ||
                                view.lan.discoveredMasters.any { it.candidateId == movedMasterCandidateId && it.matchesOriginalMaster }
                            )
                    }
                    val reconnectedView = if (discoveredOrConnected.lan.status == LocalSetupLanStatus.CONNECTED) {
                        discoveredOrConnected
                    } else {
                        coordinator.connectDiscoveredLanClient(movedMasterCandidateId)
                        idle(coordinator)
                    }
                    assertEquals(LocalSetupLanStatus.CONNECTED, reconnectedView.lan.status)
                    assertFalse(reconnectedView.lan.networkReselectionRequired)

                    val replacementAuth = publishedAuths.last()
                    assertNotSame(originalAuth, replacementAuth, "Reconnection must publish a fresh replacement LAN authentication")
                    val replacementPeerConnectionId = issuedPeerConnectionIds.last()
                    assertNotEquals(initialPeerConnectionId, replacementPeerConnectionId, "Replacement LAN attachment must register a fresh admitted peer connectionId")
                    assertNotEquals(realMasterConnectionId, replacementPeerConnectionId)
                    assertFalse(originalAuth.isCurrent())
                    assertTrue(replacementAuth.isCurrent())
                    assertIs<LocalEndpointBranchGateway>(replacementAuth.gateway)
                    val replacementSession = assertIs<com.ukkera.pos.app.SignInResult.Authenticated<com.ukkera.pos.app.BranchUiSession>>(
                        replacementAuth.gateway.signIn("lan.clerk", "synthetic-lan-clerk-pass-2026".toCharArray(), explicitDeviceMove = true),
                    ).session
                    val recoveredPending = assertIs<LocalPendingResult.Available>(
                        replacementSession.workflows.pending(),
                    ).operations
                    assertEquals(listOf(pendingOperationId), recoveredPending.map { it.operationId })
                    assertTrue(recoveredPending.all { it.submitAllowed && it.recordedDecision == null })

                    // Submit and genuinely commit the exact recovered OperationId through production
                    // LocalEndpointBranchGateway -> LocalEndpointWorkflowGateway -> real Master Room/SQLite,
                    // then explicitly acknowledge it and verify the persisted warehouse + operation on Master.
                    val submitted = assertIs<LocalOperationResult.Recorded>(
                        replacementSession.workflows.submit(pendingOperationId),
                    )
                    assertEquals(pendingOperationId, submitted.operationId)
                    assertEquals(LocalRecordedDecision.APPLIED, submitted.decision, "Recovered operation must genuinely commit on replacement session")
                    val acknowledged = assertIs<LocalAcknowledgementResult.Acknowledged>(
                        replacementSession.workflows.acknowledgeRecorded(pendingOperationId),
                    )
                    assertEquals(pendingOperationId, acknowledged.operationId)
                    val postAckPending = assertIs<LocalPendingResult.Available>(
                        replacementSession.workflows.pending(),
                    ).operations
                    assertTrue(postAckPending.isEmpty(), "Acknowledged operation must clear from encrypted journal")

                    // Verify persisted warehouse state and recorded operation directly from Master's SQLite Room store.
                    verifyPersistedWarehouseOnMaster(
                        replacementSession = replacementSession,
                        realMasterEndpoint = realMasterEndpoint,
                        realMasterConnectionId = realMasterConnectionId,
                        pendingWarehouseId = pendingWarehouseId,
                    )
                    replacementSession.close()
                    currentAttachment?.closeAll()
                    currentAttachment = null

                    // Scenario 2 (native LocalSetupLanClientNetworkUnavailable when no interfaces are observed, e.g. Wi-Fi off):
                    observedNetworks.value = emptyList()
                    nextRecoverThrowsNetworkUnavailable = true
                    coordinator.recoverLanClient()
                    val nativeUnavailableView = idle(coordinator)
                    assertEquals(LocalSetupLanStatus.UNAVAILABLE, nativeUnavailableView.lan.status)
                    assertTrue(nativeUnavailableView.lan.networkReselectionRequired)
                    assertEquals(LocalSetupProblem.NATIVE_UNAVAILABLE, nativeUnavailableView.problem)
                    assertNotEquals(LocalSetupProblem.CLOSE_UNCONFIRMED, nativeUnavailableView.problem)

                    // Scenario 4 (genuine unconfirmed physical close STILL reports UNKNOWN + CLOSE_UNCONFIRMED):
                    nextRecoverThrowsUnconfirmedClose = true
                    coordinator.recoverLanClientWithNetwork(
                        LocalSetupLanInput(
                            allowedSubnets = listOf(movedDhcpNetwork.subnet),
                            interfaceName = movedDhcpNetwork.interfaceName,
                            localAddress = movedDhcpNetwork.localAddress,
                            listenPort = 0,
                        ),
                    )
                    val unconfirmedView = idle(coordinator)
                    assertEquals(LocalSetupLanStatus.UNKNOWN, unconfirmedView.lan.status)
                    assertEquals(LocalSetupProblem.CLOSE_UNCONFIRMED, unconfirmedView.problem)
                } finally {
                    withContext(NonCancellable) { runCatching { coordinator.requestRetirement().await() } }
                }
            } finally {
                withContext(NonCancellable) {
                    runCatching { currentAttachment?.closeAll() }
                    runCatching { realTarget?.close() }
                    runCatching { masterRpcHost?.close() }
                    appScope.cancel()
                    runCatching { master.close() }
                    root.toFile().deleteRecursively()
                }
            }
        }
    }
}
