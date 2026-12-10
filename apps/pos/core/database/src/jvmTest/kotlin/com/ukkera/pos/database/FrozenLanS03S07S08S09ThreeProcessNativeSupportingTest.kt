package com.ukkera.pos.database

import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.*

/**
 * Frozen LAN Master-Client acceptance suite (Batch 13B, Issue #223 / Sub-Issue #612):
 * - `LAN-S03`: Discovery and explicit trusted selection (simultaneous advertising of genuine Master `M`
 *   and an unapproved rogue LAN Host with the EXACT SAME `appId` and `exactDeviceName`; both `C1` and
 *   `C2` discover both candidates, refuse rogue selection via `connectDiscovered` AND direct numeric
 *   `connect`, verify zero auth/session before explicit selection, then connect genuine `M` via opaque
 *   `connectDiscovered(candidateId)`).
 * - `LAN-S07`: Explicit bounded LAN policy and native attachment (all 7 invalid `OrganizationLan` /
 *   `RpcEndpoint` categories rejected with zero network acquisition; valid private LAN with Host
 *   `listenPort = 0` observes actual nonzero assigned port; closing LAN Host or Client facade does not
 *   stop authoritative Master or erase history).
 * - `LAN-S08`: Endpoint change cannot retarget original trust (Master relocates to a new port while
 *   a rogue unapproved Host with identical `appId` and display name advertises/listens separately ->
 *   Client refuses rogue Host with `RpcFailure(Authentication)` and reconnects cleanly to relocated
 *   genuine Master after confirmed `recoverTransport()`).
 * - `LAN-S09`: Discovery lifetime, stale candidates and explicit fallback (`D1` candidate refused under
 *   fresh `D2` with `"Discovered Master is no longer current"`, fresh `D2` candidate connects cleanly,
 *   discovery-blocked numeric fallback connects genuine approved `M` while still rejecting rogue Host).
 *
 * Three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`) over real P2pKit loopback TCP RPC
 * + real `DiscoveryTransport`.
 */
class FrozenLanS03S07S08S09ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanS03S07S08S09ClientProcessMain"

    private suspend fun setupPairedThreeProcess(
        root: Path,
        caseId: String,
        label: String,
    ): Pair<Batch13Support.MasterNode, Triple<LanFixtureExchange, Pair<Process, Process>, Set<PeerFingerprint>>> {
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        val master = Batch13Support.MasterNode(masterRoot)
        var procC1: Process? = null
        var procC2: Process? = null
        try {
            master.installAndOpen(label)
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            exchange.put("master.sdk", masterSdk.copyWireBytes())
            exchange.putText("master.scope", master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" })

            val p1 = Batch13Support.launchClientProcess(mainClass, caseId, "client1", "initial", root, "client1.log").also { procC1 = it }
            val p2 = Batch13Support.launchClientProcess(mainClass, caseId, "client2", "initial", root, "client2.log").also { procC2 = it }
            val c1Pid = Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.pid.initial", p1, p2).decodeToString().toLong()
            val c2Pid = Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.pid.initial", p1, p2).decodeToString().toLong()
            assertEquals(3, setOf(ProcessHandle.current().pid(), c1Pid, c2Pid).size)

            val deviceIds = mutableMapOf<String, DomainId>()
            val clientFps = mutableSetOf<PeerFingerprint>()
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.sdk", p1, p2))
                clientFps += sdk.fingerprint
                val action = Batch13Support.retryOnBusyAuthority("$role prepare") { masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), sdk) }
                exchange.put("$role.challenge", action.challenge.copyWireBytes())
                val poss = LocalDevicePairingPossession.decode(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.possession", p1, p2))
                val proved = Batch13Support.retryOnBusyAuthority("$role prove") { masterClient.proveDevicePairingTarget(action, poss) }
                val approval = Batch13Support.retryOnBusyAuthority("$role approve") { masterClient.approveDevicePairing(proved, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
                Batch13Support.retryOnBusyAdmin("$role admit") { masterClient.admitOriginalDevice(approval) }
                exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
                assertEquals(sdk.target.admission.deviceId, DomainId(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.imported", p1, p2).decodeToString()))
                deviceIds[role] = sdk.target.admission.deviceId
            }

            val allDevices = setOf(master.coordinates.deviceId, checkNotNull(deviceIds["client1"]), checkNotNull(deviceIds["client2"]))
            for ((login, pw) in listOf("cashier.a" to Batch13Support.CASHIER_A_PASSWORD, "cashier.b" to Batch13Support.CASHIER_B_PASSWORD)) {
                val acct = master.employeeAccount(Batch13Support.id(), login, allDevices, Batch13Support.CASHIER_ACTIONS)
                val reqId = Batch13Support.id()
                val prep = Batch13Support.retryOnBusyAuthority("prep $login") { masterClient.prepareEmployeeEnrollment(reqId, acct, true) }
                val conn = Batch13Support.retryOnBusyAuthority("appr $login") { masterClient.approveEmployeeEnrollment(prep, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
                Batch13Support.retryOnBusyAdmin("prov $login") { conn.provisionAccount(reqId, acct, pw.toCharArray()) }
            }
            return master to Triple(exchange, p1 to p2, clientFps)
        } catch (t: Throwable) {
            procC1?.let { Batch13Support.destroyIfAlive(it) }
            procC2?.let { Batch13Support.destroyIfAlive(it) }
            runCatching { master.close() }
            throw t
        }
    }

    @Test
    fun frozenLanS03DiscoveryAndExplicitTrustedSelection(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s03-")
        var keepLogs = false
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (master, info) = setupPairedThreeProcess(root, "LAN-S03", "S03")
        val (exchange, procs, clientFps) = info
        val (p1, p2) = procs
        val discoveryDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange").resolve("discovery"))
        var host: DesktopOriginalRpcHostOwner? = null
        var rogueHost: dev.p2pkit.rpc.RpcHost? = null
        try {
            val lan = frozenActivePrivateLan()
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value

            // Start unapproved rogue LAN Host with identical appId & exactDeviceName advertising into discoveryDir!
            rogueHost = Batch13Support.createUnapprovedRogueHost(
                rogueRoot = root.resolve("rogue-host"),
                lifetime = appScope,
                lan = lan,
                original = masterSdk,
                clientFingerprints = clientFps,
                discoveryDir = discoveryDir,
                advertise = true,
            )
            rogueHost.start()
            val rogueFp = rogueHost.localIdentity.fingerprint.value
            assertNotEquals(masterSdk.fingerprint.value, rogueFp)
            exchange.putText("rogue.fingerprint", rogueFp)
            exchange.putText("rogue.port", rogueHost.endpoint().port.toString())

            // Start genuine Master Host advertising into the same discoveryDir.
            host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner,
                appScope,
                masterClient,
                lan,
                true,
            ) { Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile), discoveryDir = discoveryDir) }
            host.acquire()
            host.start()
            exchange.putText("master.port", host.endpoint().port.toString())

            Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.s03.done", p1, p2)
            Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.s03.done", p1, p2)
            Batch13Support.finishClusterProcesses(root, p1, p2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            Batch13Support.destroyIfAlive(p1)
            Batch13Support.destroyIfAlive(p2)
            runCatching { rogueHost?.close() }
            runCatching { host?.close() }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS07ExplicitBoundedLanPolicyAndNativeAttachment(): Unit = runBlocking {
        // 1. Verify ALL 7 invalid policy/endpoint categories fail closed with zero network acquisition!
        val validLan = frozenActivePrivateLan()
        // Category 1: 0 CIDRs
        assertFailsWith<IllegalArgumentException> { OrganizationLan(emptyList(), validLan.interfaceName, validLan.localAddress, 0) }
        // Category 2: 65 CIDRs (exceeds 64-CIDR bound)
        val sixtyFiveCidrs = (0 until 65).map { "10.200.$it.0/24" }
        assertFailsWith<IllegalArgumentException> { OrganizationLan(sixtyFiveCidrs, validLan.interfaceName, "10.200.0.10", 0) }
        // Category 3: public IP / CIDR mismatch
        assertFailsWith<IllegalArgumentException> { OrganizationLan(listOf("8.8.8.0/24"), validLan.interfaceName, "8.8.8.8", 0) }
        assertFailsWith<IllegalArgumentException> { OrganizationLan(listOf("10.10.0.0/24"), validLan.interfaceName, "10.20.0.5", 0) }
        // Category 4: DNS hostname endpoint
        assertFailsWith<IllegalArgumentException> { OrganizationLan(listOf("10.10.0.0/24"), validLan.interfaceName, "pos-master.local", 0) }
        assertFailsWith<IllegalArgumentException> { RpcEndpoint("pos-master.local", 8443) }
        // Category 5: loopback / link-local / non-private CIDR
        assertFailsWith<IllegalArgumentException> { OrganizationLan(listOf("127.0.0.0/8"), "lo", "127.0.0.1", 0) }
        assertFailsWith<IllegalArgumentException> { OrganizationLan(listOf("169.254.0.0/16"), validLan.interfaceName, "169.254.1.10", 0) }
        // Category 6: port -1 / 65536
        assertFailsWith<IllegalArgumentException> { OrganizationLan(validLan.allowedSubnets, validLan.interfaceName, validLan.localAddress, -1) }
        assertFailsWith<IllegalArgumentException> { OrganizationLan(validLan.allowedSubnets, validLan.interfaceName, validLan.localAddress, 65_536) }
        assertFailsWith<IllegalArgumentException> { RpcEndpoint(validLan.localAddress, -1) }
        assertFailsWith<IllegalArgumentException> { RpcEndpoint(validLan.localAddress, 65_536) }
        // Category 7: Client RpcEndpoint port 0
        assertFailsWith<IllegalArgumentException> { RpcEndpoint(validLan.localAddress, 0) }

        // 2. Valid approved private LAN with Host listenPort = 0 -> actual assigned nonzero port,
        //    connect both C1 and C2, close Client facade & LAN Host without stopping authoritative Master!
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s07-")
        var keepLogs = false
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (master, info) = setupPairedThreeProcess(root, "LAN-S07", "S07")
        val (exchange, procs, _) = info
        val (p1, p2) = procs
        var host: DesktopOriginalRpcHostOwner? = null
        try {
            assertEquals(0, validLan.listenPort, "Host policy must request ephemeral port 0")
            val masterClient = master.service.originalLocalClient()
            host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner,
                appScope,
                masterClient,
                validLan,
                false,
            ) { Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile)) }
            host.acquire()
            host.start()
            val assignedPort = host.endpoint().port
            assertTrue(assignedPort in 1..65_535, "Port 0 listener must report actual nonzero assigned port, got $assignedPort")
            exchange.putText("master.port", assignedPort.toString())

            Batch13Support.awaitKeyCheckingProcesses(exchange, "c1.s07.done", p1, p2)
            Batch13Support.awaitKeyCheckingProcesses(exchange, "c2.s07.done", p1, p2)

            // Closing LAN Host alone must NOT stop the authoritative Master or erase history!
            host.close()
            host = null
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value)
            master.withOwnerClient { ep, creds ->
                assertIs<LocalSessionViewResult.Current>(ep.current(creds))
            }

            Batch13Support.finishClusterProcesses(root, p1, p2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            Batch13Support.destroyIfAlive(p1)
            Batch13Support.destroyIfAlive(p2)
            runCatching { host?.close() }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS08EndpointChangeCannotRetargetOriginalTrust(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s08-")
        var keepLogs = false
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (master, info) = setupPairedThreeProcess(root, "LAN-S08", "S08")
        val (exchange, procs, clientFps) = info
        val (p1, p2) = procs
        val discoveryDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange").resolve("discovery"))
        var host1: DesktopOriginalRpcHostOwner? = null
        var host2: DesktopOriginalRpcHostOwner? = null
        var rogueHost: dev.p2pkit.rpc.RpcHost? = null
        try {
            val lan = frozenActivePrivateLan()
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value

            // Start Host #1 on port P1.
            host1 = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(master.factory.owner, appScope, masterClient, lan, false) {
                Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
            }
            host1.acquire(); host1.start()
            val port1 = host1.endpoint().port
            exchange.putText("master.port", port1.toString())

            Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.s08.connected-p1", p1, p2)
            Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.s08.connected-p1", p1, p2)

            // Close Host #1, cold-reopen Master, start rogue unapproved Host with identical appId & display name, and relocate genuine Master to P2!
            host1.close(); host1 = null
            master.reopenCold()
            val masterClient2 = master.service.originalLocalClient()

            rogueHost = Batch13Support.createUnapprovedRogueHost(
                rogueRoot = root.resolve("rogue-host"),
                lifetime = appScope,
                lan = lan,
                original = masterSdk,
                clientFingerprints = clientFps,
                discoveryDir = discoveryDir,
                advertise = false,
            )
            rogueHost.start()
            val roguePort = rogueHost.endpoint().port
            exchange.putText("rogue.port", roguePort.toString())

            host2 = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(master.factory.owner, appScope, masterClient2, lan, false) {
                Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
            }
            host2.acquire(); host2.start()
            val port2 = host2.endpoint().port
            assertNotEquals(port1, port2, "Relocated Master must bind a fresh port")
            assertNotEquals(roguePort, port2)
            exchange.putText("master.port.2", port2.toString())

            Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.s08.done", p1, p2)
            Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.s08.done", p1, p2)
            Batch13Support.finishClusterProcesses(root, p1, p2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            Batch13Support.destroyIfAlive(p1)
            Batch13Support.destroyIfAlive(p2)
            runCatching { rogueHost?.close() }
            runCatching { host1?.close() }
            runCatching { host2?.close() }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS09DiscoveryLifetimeStaleCandidatesAndExplicitFallback(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s09-")
        var keepLogs = false
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val (master, info) = setupPairedThreeProcess(root, "LAN-S09", "S09")
        val (exchange, procs, clientFps) = info
        val (p1, p2) = procs
        val discoveryDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange").resolve("discovery"))
        val blockedFlag = root.resolve("exchange").resolve("discovery-blocked.flag")
        var host: DesktopOriginalRpcHostOwner? = null
        var rogueHost: dev.p2pkit.rpc.RpcHost? = null
        try {
            val lan = frozenActivePrivateLan()
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value

            rogueHost = Batch13Support.createUnapprovedRogueHost(
                rogueRoot = root.resolve("rogue-host"),
                lifetime = appScope,
                lan = lan,
                original = masterSdk,
                clientFingerprints = clientFps,
                discoveryDir = discoveryDir,
                advertise = true,
            )
            rogueHost.start()
            exchange.putText("rogue.fingerprint", rogueHost.localIdentity.fingerprint.value)
            exchange.putText("rogue.port", rogueHost.endpoint().port.toString())

            host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(master.factory.owner, appScope, masterClient, lan, true) {
                Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile), discoveryDir = discoveryDir)
            }
            host.acquire(); host.start()
            exchange.putText("master.port", host.endpoint().port.toString())

            // C1 tests D1 -> recoverTransport -> stale D1 candidate refused under D2 -> fresh D2 candidate succeeds!
            Batch13Support.awaitKeyCheckingProcesses(exchange, "c1.s09.done", p1, p2)

            // Block discovery for C2 -> C2 verifies discovery yields 0 candidates, rogue numeric port fails Authentication,
            // and explicit numeric fallback to genuine approved M succeeds!
            Files.writeString(blockedFlag, "blocked")
            exchange.putText("master.s09.discovery-blocked", "ok")
            Batch13Support.awaitKeyCheckingProcesses(exchange, "c2.s09.done", p1, p2)

            Batch13Support.finishClusterProcesses(root, p1, p2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            Batch13Support.destroyIfAlive(p1)
            Batch13Support.destroyIfAlive(p2)
            runCatching { rogueHost?.close() }
            runCatching { host?.close() }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }
}

object FrozenLanS03S07S08S09ClientProcessMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args, got ${args.toList()}" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchangeDir = Path.of(args[4])
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        runBlocking {
            val (target, pairingActionId, _) = Batch13Support.pairTargetFromClientProcess(caseId, role, phase, root, exchange)
            val masterSdk = LocalMasterSdkOriginal.decode(exchange.await("master.sdk"))
            val lan = frozenActivePrivateLan()
            val rawPlatform = LanLinuxClientTargetPlatform(root)
            val discoveryDir = exchangeDir.resolve("discovery")
            val blockedFlag = exchangeDir.resolve("discovery-blocked.flag")
            val useDiscovery = caseId == "LAN-S03" || caseId == "LAN-S09"
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val rpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                applicationScope = appScope,
                target = target,
                originalPairingActionId = pairingActionId,
                lan = lan,
                platform = {
                    Batch13LoopbackTcpRpcPlatform.create(
                        rawPlatform.identityStore(),
                        discoveryDir = if (useDiscovery) discoveryDir else null,
                        discoveryBlockedFlag = if (caseId == "LAN-S09" && role == "client2") blockedFlag else null,
                    )
                },
                requireNetwork = {},
            )
            try {
                rpc.acquire()
                when (caseId) {
                    "LAN-S03" -> runS03(role, rpc, lan, masterSdk, exchange)
                    "LAN-S07" -> runS07(role, rpc, lan, exchange)
                    "LAN-S08" -> runS08(role, rpc, lan, exchange)
                    "LAN-S09" -> runS09(role, rpc, lan, masterSdk, exchange)
                    else -> error("Unknown caseId=$caseId")
                }
            } finally {
                runCatching { rpc.close() }
                appScope.cancel()
            }
        }
    }

    private suspend fun runS03(
        role: String,
        rpc: LocalOriginalRpcClientOwner,
        lan: OrganizationLan,
        masterSdk: LocalMasterSdkOriginal,
        exchange: LanFixtureExchange,
    ) {
        val rogueFp = exchange.awaitText("rogue.fingerprint")
        val roguePort = exchange.awaitText("rogue.port").toInt()
        exchange.awaitText("master.port")

        rpc.startDiscovery()
        val candidates = withTimeout(30_000L) {
            rpc.discoveredMasters.first { entries ->
                entries.any { it.fingerprint == rogueFp } && entries.any { it.matchesOriginalMaster }
            }
        }
        val rogue = candidates.single { it.fingerprint == rogueFp }
        assertEquals(masterSdk.exactDeviceName, rogue.displayName)
        assertFalse(rogue.matchesOriginalMaster)

        // Selecting rogue candidate MUST fail before connecting or exposing authenticationService!
        val rogueErr = assertFailsWith<IllegalStateException> { rpc.connectDiscovered(rogue.candidateId) }
        assertEquals("Discovered Master differs from the paired original", rogueErr.message)
        assertFalse(rpc.transportConnectedNow())
        assertFailsWith<IllegalStateException> { rpc.authenticationService() }

        // Direct numeric connection to rogue Host MUST fail cryptographic pin Authentication!
        val authErr = assertFailsWith<RpcFailure> { rpc.connect(RpcEndpoint(lan.localAddress, roguePort)) }
        assertEquals(RpcFailureKind.Authentication, authErr.kind)
        assertFalse(rpc.transportConnectedNow())
        rpc.recoverTransport()

        // Re-discover and connect to genuine approved Master via opaque candidateId!
        rpc.startDiscovery()
        val genuine = withTimeout(30_000L) {
            rpc.discoveredMasters.first { entries -> entries.any { it.matchesOriginalMaster } }
                .single { it.matchesOriginalMaster }
        }
        assertEquals(masterSdk.fingerprint.value, genuine.fingerprint)
        rpc.connectDiscovered(genuine.candidateId)
        assertTrue(rpc.transportConnectedNow())

        val dir = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") Batch13Support.CASHIER_A_PASSWORD else Batch13Support.CASHIER_B_PASSWORD
        val (creds, tokens) = Batch13Support.signInDirect(dir, login, pw)
        try {
            assertIs<LocalSessionViewResult.Current>(dir.current(creds))
            exchange.putText("$role.s03.done", "ok")
        } finally {
            runCatching { dir.logout(creds) }
            tokens.destroy()
        }
    }

    private suspend fun runS07(
        role: String,
        rpc: LocalOriginalRpcClientOwner,
        lan: OrganizationLan,
        exchange: LanFixtureExchange,
    ) {
        val port = exchange.awaitText("master.port").toInt()
        Batch13Support.connectWithRetry(rpc, RpcEndpoint(lan.localAddress, port))
        assertTrue(rpc.transportConnectedNow())
        val dir = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") Batch13Support.CASHIER_A_PASSWORD else Batch13Support.CASHIER_B_PASSWORD
        val (creds, tokens) = Batch13Support.signInDirect(dir, login, pw)
        try {
            assertIs<LocalSessionViewResult.Current>(dir.current(creds))
        } finally {
            runCatching { dir.logout(creds) }
            tokens.destroy()
        }
        // Closing C1's facade must NOT tear down Master or C2.
        if (role == "client1") {
            rpc.close()
            exchange.putText("c1.s07.done", "ok")
        } else {
            exchange.awaitText("c1.s07.done")
            assertTrue(rpc.transportConnectedNow(), "Closing C1 facade must not disrupt C2 or Master")
            exchange.putText("c2.s07.done", "ok")
        }
    }

    private suspend fun runS08(
        role: String,
        rpc: LocalOriginalRpcClientOwner,
        lan: OrganizationLan,
        exchange: LanFixtureExchange,
    ) {
        val port1 = exchange.awaitText("master.port").toInt()
        Batch13Support.connectWithRetry(rpc, RpcEndpoint(lan.localAddress, port1))
        val dir1 = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val login = if (role == "client1") "cashier.a" else "cashier.b"
        val pw = if (role == "client1") Batch13Support.CASHIER_A_PASSWORD else Batch13Support.CASHIER_B_PASSWORD
        val (creds1, tokens1) = Batch13Support.signInDirect(dir1, login, pw)
        assertIs<LocalSessionViewResult.Current>(dir1.current(creds1))
        runCatching { dir1.logout(creds1) }
        tokens1.destroy()
        exchange.putText("$role.s08.connected-p1", "ok")

        // Master relocates to port2 while rogue Host with identical appId & name listens on roguePort!
        val roguePort = exchange.awaitText("rogue.port").toInt()
        val port2 = exchange.awaitText("master.port.2").toInt()
        rpc.recoverTransport()

        // Rogue Host MUST be rejected by original-Master cryptographic pin!
        val rogueFail = assertFailsWith<RpcFailure> { rpc.connect(RpcEndpoint(lan.localAddress, roguePort)) }
        assertEquals(RpcFailureKind.Authentication, rogueFail.kind)
        assertFalse(rpc.transportConnectedNow())
        rpc.recoverTransport()

        // Relocated genuine Master on port2 succeeds cleanly with same verified original trust!
        Batch13Support.connectWithRetry(rpc, RpcEndpoint(lan.localAddress, port2))
        val dir2 = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
        val (creds2, tokens2) = Batch13Support.signInDirect(dir2, login, pw)
        try {
            assertIs<LocalSessionViewResult.Current>(dir2.current(creds2))
            exchange.putText("$role.s08.done", "ok")
        } finally {
            runCatching { dir2.logout(creds2) }
            tokens2.destroy()
        }
    }

    private suspend fun runS09(
        role: String,
        rpc: LocalOriginalRpcClientOwner,
        lan: OrganizationLan,
        masterSdk: LocalMasterSdkOriginal,
        exchange: LanFixtureExchange,
    ) {
        val rogueFp = exchange.awaitText("rogue.fingerprint")
        val roguePort = exchange.awaitText("rogue.port").toInt()
        val masterPort = exchange.awaitText("master.port").toInt()
        if (role == "client1") {
            // D1 lifetime: capture genuine candidate, verify rogue candidate refusal, then close D1 via recoverTransport!
            rpc.startDiscovery()
            val d1Candidates = withTimeout(30_000L) {
                rpc.discoveredMasters.first { entries ->
                    entries.any { it.fingerprint == rogueFp } && entries.any { it.matchesOriginalMaster }
                }
            }
            val rogueCand = d1Candidates.single { it.fingerprint == rogueFp }
            assertFailsWith<IllegalStateException> { rpc.connectDiscovered(rogueCand.candidateId) }
            val candD1 = d1Candidates.single { it.matchesOriginalMaster }

            // Close D1 -> discoveredMasters clears & D1 candidate MUST be refused under D2!
            rpc.recoverTransport()
            assertTrue(rpc.discoveredMasters.value.isEmpty())
            val staleErr = assertFailsWith<IllegalStateException> { rpc.connectDiscovered(candD1.candidateId) }
            assertEquals("Discovered Master is no longer current", staleErr.message)

            // Fresh D2 discovery yields a new candidateId that connects cleanly!
            rpc.startDiscovery()
            val candD2 = withTimeout(30_000L) {
                rpc.discoveredMasters.first { entries -> entries.any { it.matchesOriginalMaster } }
                    .single { it.matchesOriginalMaster }
            }
            assertNotEquals(candD1.candidateId, candD2.candidateId)
            assertEquals(masterSdk.fingerprint.value, candD2.fingerprint)
            // Stale D1 candidateId must also be refused while D2 is actively populated!
            val staleUnderD2Err = assertFailsWith<IllegalStateException> { rpc.connectDiscovered(candD1.candidateId) }
            assertEquals("Discovered Master is no longer current", staleUnderD2Err.message)
            rpc.connectDiscovered(candD2.candidateId)
            val dir = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            val (creds, tokens) = Batch13Support.signInDirect(dir, "cashier.a", Batch13Support.CASHIER_A_PASSWORD)
            try {
                assertIs<LocalSessionViewResult.Current>(dir.current(creds))
                exchange.putText("c1.s09.done", "ok")
            } finally {
                runCatching { dir.logout(creds) }
                tokens.destroy()
            }
        } else {
            // C2 tests discovery-blocked explicit numeric fallback!
            exchange.awaitText("master.s09.discovery-blocked")
            rpc.startDiscovery()
            delay(500L)
            assertTrue(rpc.discoveredMasters.value.isEmpty(), "Blocked discovery must report zero candidates")

            // Numeric fallback still enforces exact original-Master pin (rogue Host refused with Authentication)!
            val rogueFail = assertFailsWith<RpcFailure> { rpc.connect(RpcEndpoint(lan.localAddress, roguePort)) }
            assertEquals(RpcFailureKind.Authentication, rogueFail.kind)
            rpc.recoverTransport()

            // Explicit numeric fallback to genuine Master succeeds!
            Batch13Support.connectWithRetry(rpc, RpcEndpoint(lan.localAddress, masterPort))
            val dir = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
            val (creds, tokens) = Batch13Support.signInDirect(dir, "cashier.b", Batch13Support.CASHIER_B_PASSWORD)
            try {
                assertIs<LocalSessionViewResult.Current>(dir.current(creds))
                exchange.putText("c2.s09.done", "ok")
            } finally {
                runCatching { dir.logout(creds) }
                tokens.destroy()
            }
        }
    }
}
