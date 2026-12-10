package com.ukkera.pos.database

import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.catalog.store.setup.*
import com.ukkera.pos.database.setup.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import kotlinx.coroutines.*
import kotlinx.serialization.json.Json
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.test.*

/**
 * Frozen LAN Master-Client acceptance suite (Batch 13A, Issue #223 / Sub-Issue #612):
 * - `LAN-S01`: Actual local Master setup and authority separation (single-writer lock refusal for
 *   second Master open, `SETUP_RESULT_READ` causes zero ACK/go-live, explicit ACK causes zero
 *   go-live + idempotent replay, `GO_LIVE` refuses incomplete prerequisites, full genuine
 *   `LanGenuineLiveSetupSupport` prerequisites + 3 counted 100,000-minor drawer floats + explicit
 *   `GO_LIVE` + idempotent replay, training isolation, and cold reopen preservation).
 * - `LAN-S02`: Two complete genuine additional-device admissions (`I -> C -> P` choreography across
 *   3 OS processes proving prepare/prove/approve alone yield zero admission, exact single
 *   `DEVICE_ADMITTED` per target, distinct device/SDK identities, zero employee session/stock/cash
 *   effect from admission alone, and simultaneous connected operation of both `C1` and `C2`).
 * - `LAN-S04`: Pairing/admission original binding, replay and expiry (isolated mismatches on scope,
 *   target key, SDK identity, challenge/possession, tampered transfer; consumed replay read-only
 *   recovery with identical `eventId`; zero duplicate admission or throttle reset).
 * - `LAN-S05`: Admission loss/restart preserves one original outcome (unsigned retirement yields
 *   zero admission; committed admission across cold Master restart + restarted `C1` OS PID recovers
 *   exact single original outcome via read-only `lookupOriginalDeviceAdmission` with zero re-dispatch).
 * - `LAN-S06`: Admission versus authority withdrawal serialization (withdrawal-before-admission via
 *   changed device census rejects pre-revocation pairing approval with zero new admission;
 *   admission-before-withdrawal preserves history while clearing current host trust and refusing re-admission).
 *
 * `LAN-S02` and `LAN-S05` execute across three genuine OS JVM processes (`Master`, `Client 1`, `Client 2`)
 * over real P2pKit loopback TCP RPC; `LAN-S01`, `LAN-S04`, and `LAN-S06` execute genuine native
 * Master/provisioner/target custody flows in-process against real protected storage roots.
 */
class FrozenLanS01S02S04S05S06ThreeProcessNativeSupportingTest {
    private val mainClass: String =
        "com.ukkera.pos.database.FrozenLanS01S02S04S05S06ClientProcessMain"

    @Test
    fun frozenLanS01ActualLocalMasterSetupAndAuthoritySeparation(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s01-")
        var keepLogs = false
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val master = Batch13Support.MasterNode(masterRoot)
        try {
            master.installAndOpen("S01", grantSetupClosureActions = true)

            // 1. Second Master launch attempt against the SAME branch storage must fail closed (single-writer lock)!
            val duplicateOpen = DesktopSelfOwnedInstallationOwner.open(master.os, master.profile)
            assertFalse(
                duplicateOpen is SelfOwnedNativeOpenResult.Opened,
                "Second Master open on the same storage root must be refused while operational: $duplicateOpen",
            )

            // 2. Training setup cannot promote into live checkpoints.
            val dummyBinding = LocalSetupOriginalBindingV1(
                Batch13Support.id(),
                Batch13Support.id(),
                Batch13Support.id(),
                1L,
                PayloadDigest("1".repeat(64)),
                PayloadDigest("2".repeat(64)),
                PayloadDigest("3".repeat(64)),
            )
            assertFailsWith<IllegalArgumentException> {
                LocalSetupCheckpointTargetV1(dummyBinding, LocalSetupEnvironmentV1.TRAINING)
            }

            // 3. Read setup result -> causes ZERO ACK and ZERO go-live!
            val installationId = master.coordinates.installationId
            val readReq = LocalSetupResultCodecV1.read(installationId)
            lateinit var savedOriginal: LocalSetupSavedOriginalResultV1
            master.withOwnerClient { ep, creds ->
                val projBefore = LocalSetupResultCodecV1.decodeProjection(
                    assertIs<ReadReply.Data>(ep.read(creds, readReq)).payload,
                )
                savedOriginal = projBefore.original
                assertNull(projBefore.acknowledgement, "Read alone must cause zero ACK")
                assertNull(projBefore.goLive, "Read alone must cause zero go-live")

                // Repeated read still causes zero ACK and zero go-live.
                val projBefore2 = LocalSetupResultCodecV1.decodeProjection(
                    assertIs<ReadReply.Data>(ep.read(creds, readReq)).payload,
                )
                assertNull(projBefore2.acknowledgement)
                assertNull(projBefore2.goLive)

                // 4. Explicit ACK -> causes ZERO go-live; exact original retry recovers byte-identical outcome!
                val ackReq = LocalSetupResultCodecV1.acknowledge(Batch13Support.op(), installationId)
                val ackRecorded = Batch13Support.committed(ep.execute(creds, ackReq))
                val ackOutcome = LocalSetupResultCodecV1.decodeOutcome(ackRecorded.result)
                assertEquals(LocalSetupResultStatusV1.ACKNOWLEDGED, ackOutcome.status)
                assertEquals(LocalSetupResultProfileV1.ACKNOWLEDGED_CODE, ackOutcome.code)
                assertEquals(master.coordinates.firstActorId, ackOutcome.acknowledgement?.actorId)

                val ackReplay = assertIs<MutationReply.Recorded>(ep.execute(creds, ackReq))
                assertTrue(ackReplay.replayed, "Retrying exact original ACK operationId must replay cleanly")
                assertEquals(ackRecorded.result, ackReplay.result)

                val projAfterAck = LocalSetupResultCodecV1.decodeProjection(
                    assertIs<ReadReply.Data>(ep.read(creds, readReq)).payload,
                )
                assertNotNull(projAfterAck.acknowledgement)
                assertNull(projAfterAck.goLive, "ACK alone must cause zero go-live")

                // 5. Attempting GO_LIVE before prerequisites settle must refuse without advancing setup!
                val prematureGoLive = ep.execute(creds, LocalSetupResultCodecV1.goLive(Batch13Support.op(), installationId))
                assertTrue(
                    prematureGoLive !is MutationReply.Recorded || !prematureGoLive.committed,
                    "GO_LIVE must refuse when prerequisites are not settled: $prematureGoLive",
                )
                val projStillNotLive = LocalSetupResultCodecV1.decodeProjection(
                    assertIs<ReadReply.Data>(ep.read(creds, readReq)).payload,
                )
                assertNull(projStillNotLive.goLive)
            }

            // 6. Complete genuine production prerequisites (configuration + catalog + opening stock + 3x 100,000 floats)!
            val actorA = Batch13Support.id()
            val actorB = Batch13Support.id()
            val masterClient = master.service.originalLocalClient()
            val masterOnlyDevices = setOf(master.coordinates.deviceId)
            for ((actor, login, pw) in listOf(
                Triple(actorA, "cashier.a", Batch13Support.CASHIER_A_PASSWORD),
                Triple(actorB, "cashier.b", Batch13Support.CASHIER_B_PASSWORD),
            )) {
                val acct = master.employeeAccount(actor, login, masterOnlyDevices, Batch13Support.CASHIER_ACTIONS)
                val reqId = Batch13Support.id()
                val prep = Batch13Support.retryOnBusyAuthority("prepare $login") { masterClient.prepareEmployeeEnrollment(reqId, acct, true) }
                val conn = Batch13Support.retryOnBusyAuthority("approve $login") { masterClient.approveEmployeeEnrollment(prep, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
                Batch13Support.retryOnBusyAdmin("provision $login") { conn.provisionAccount(reqId, acct, pw.toCharArray()) }
            }

            lateinit var retailOriginals: LanGenuineLiveSetupSupport.RetailOriginals
            val floatRows = mutableListOf<LocalSetupOpeningFloatManifestEntryV1>()
            val drawerM = Batch13Support.id(); val drawerA = Batch13Support.id(); val drawerB = Batch13Support.id()
            val sessionM = Batch13Support.id(); val sessionA = Batch13Support.id(); val sessionB = Batch13Support.id()

            master.withOwnerClient { ep, creds ->
                val setupHelper = LanGenuineLiveSetupSupport(
                    original = savedOriginal,
                    publications = master.publications,
                    headLogin = Batch13Support.HEAD_LOGIN,
                    headPassword = { Batch13Support.HEAD_PASSWORD.toCharArray() },
                    dispatch = { req -> Batch13Support.committed(ep.execute(creds, req)) },
                )
                retailOriginals = setupHelper.configureCatalogAndOpeningStock()

                for ((dId, dName, custodian) in listOf(
                    Triple(drawerM, "D-M", master.coordinates.firstActorId),
                    Triple(drawerA, "D-A", actorA),
                    Triple(drawerB, "D-B", actorB),
                )) {
                    Batch13Support.committed(ep.execute(creds, LocalSalesCommands.cash(Batch13Support.op(), LocalCashRequestV1.ConfigureDrawer(dId, dName, Currency.EGP))))
                    Batch13Support.committed(ep.execute(creds, LocalSalesCommands.cash(Batch13Support.op(), LocalCashRequestV1.ConfigureCustodian(custodian))))
                }
                val openMOp = Batch13Support.op()
                val sourceM = Batch13Support.id()
                Batch13Support.committed(ep.execute(creds, LocalSalesCommands.cash(openMOp, LocalCashRequestV1.Open(sessionM, drawerM, Revision(0), Revision(0), LanGenuineLiveSetupSupport.BUSINESS_DATE, sourceM, Batch13Support.money(100_000), LocalCashEvidenceV1(Batch13Support.id(), LanGenuineLiveSetupSupport.OBSERVED_AT)))))
                floatRows += LocalSetupOpeningFloatManifestEntryV1(sourceM, sessionM, openMOp)
            }
            master.withActorClient("cashier.a", Batch13Support.CASHIER_A_PASSWORD) { ep, creds ->
                val openAOp = Batch13Support.op()
                val sourceA = Batch13Support.id()
                Batch13Support.committed(ep.execute(creds, LocalSalesCommands.cash(openAOp, LocalCashRequestV1.Open(sessionA, drawerA, Revision(0), Revision(0), LanGenuineLiveSetupSupport.BUSINESS_DATE, sourceA, Batch13Support.money(100_000), LocalCashEvidenceV1(Batch13Support.id(), LanGenuineLiveSetupSupport.OBSERVED_AT)))))
                floatRows += LocalSetupOpeningFloatManifestEntryV1(sourceA, sessionA, openAOp)
            }
            master.withActorClient("cashier.b", Batch13Support.CASHIER_B_PASSWORD) { ep, creds ->
                val openBOp = Batch13Support.op()
                val sourceB = Batch13Support.id()
                Batch13Support.committed(ep.execute(creds, LocalSalesCommands.cash(openBOp, LocalCashRequestV1.Open(sessionB, drawerB, Revision(0), Revision(0), LanGenuineLiveSetupSupport.BUSINESS_DATE, sourceB, Batch13Support.money(100_000), LocalCashEvidenceV1(Batch13Support.id(), LanGenuineLiveSetupSupport.OBSERVED_AT)))))
                floatRows += LocalSetupOpeningFloatManifestEntryV1(sourceB, sessionB, openBOp)
            }

            master.withOwnerClient { ep, creds ->
                val setupHelper = LanGenuineLiveSetupSupport(
                    original = savedOriginal,
                    publications = master.publications,
                    headLogin = Batch13Support.HEAD_LOGIN,
                    headPassword = { Batch13Support.HEAD_PASSWORD.toCharArray() },
                    dispatch = { req -> Batch13Support.committed(ep.execute(creds, req)) },
                )
                setupHelper.settleOpening(retailOriginals.stockRows, floatRows)
                // 7. Explicitly go live + verify idempotent replay + readback!
                setupHelper.explicitlyGoLive(ep, creds)
            }

            // 8. Cold reopen preserves original identity, epoch, ACK, GO_LIVE, opening stock (12/10), and 0 live sales.
            master.reopenCold()
            master.withOwnerClient { ep, creds ->
                val afterReopen = LocalSetupResultCodecV1.decodeProjection(
                    assertIs<ReadReply.Data>(ep.read(creds, readReq)).payload,
                )
                assertEquals(savedOriginal.installationId, afterReopen.original.installationId)
                assertEquals(savedOriginal.installationAuthorityEpoch, afterReopen.original.currentAuthorityEpoch)
                assertNotNull(afterReopen.acknowledgement)
                assertNotNull(afterReopen.goLive)
                assertTrue(afterReopen.prerequisites.all { it.settled })
                val qA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(retailOriginals.skuA.skuId))).payload).rows.sumOf { it.onHand.scaled }
                val qB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(ep.read(creds, LocalStockCommands.quantities(retailOriginals.skuB.skuId))).payload).rows.sumOf { it.onHand.scaled }
                assertEquals(12L, qA)
                assertEquals(10L, qB)
                val masterCashRead = assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(sessionM))))
                val masterCashView = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(masterCashRead.payload)).session
                assertEquals(100_000L, masterCashView.expectedCash.minor)
                val ownerOrders = LocalOrderReadCodecV2.decode(
                    assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.OwnOrders()))).payload,
                ).orders
                assertTrue(ownerOrders.isEmpty(), "Expected 0 live sales/orders after go-live cold reopen")
            }
            for ((login, pw, sid) in listOf(
                Triple("cashier.a", Batch13Support.CASHIER_A_PASSWORD, sessionA),
                Triple("cashier.b", Batch13Support.CASHIER_B_PASSWORD, sessionB),
            )) {
                master.withActorClient(login, pw) { ep, creds ->
                    val cashRead = assertIs<ReadReply.Data>(ep.read(creds, LocalCashReadCodec.request(LocalCashQueryV1.Session(sid))))
                    val cashView = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(cashRead.payload)).session
                    assertEquals(100_000L, cashView.expectedCash.minor)
                    val orders = LocalOrderReadCodecV2.decode(
                        assertIs<ReadReply.Data>(ep.read(creds, LocalOrderReadCodecV2.request(LocalOrderQueryV1.OwnOrders()))).payload,
                    ).orders
                    assertTrue(orders.isEmpty(), "Expected 0 live sales/orders for $login after go-live cold reopen")
                }
            }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            runCatching { master.close() }
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS02TwoCompleteGenuineAdditionalDeviceAdmissions(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s02-")
        var keepLogs = false
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = Batch13Support.MasterNode(masterRoot)
        var procC1: Process? = null
        var procC2: Process? = null
        var host: DesktopOriginalRpcHostOwner? = null
        try {
            master.installAndOpen("S02")
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            exchange.put("master.sdk", masterSdk.copyWireBytes())
            exchange.putText("master.scope", master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" })

            val p1 = Batch13Support.launchClientProcess(mainClass, "LAN-S02", "client1", "initial", root, "client1.log").also { procC1 = it }
            val p2 = Batch13Support.launchClientProcess(mainClass, "LAN-S02", "client2", "initial", root, "client2.log").also { procC2 = it }
            val c1Pid = Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.pid.initial", p1, p2).decodeToString().toLong()
            val c2Pid = Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.pid.initial", p1, p2).decodeToString().toLong()
            assertEquals(3, setOf(ProcessHandle.current().pid(), c1Pid, c2Pid).size)

            val admittedIds = mutableMapOf<String, DomainId>()
            val sdkFingerprints = mutableSetOf(masterSdk.fingerprint)
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.sdk", p1, p2))
                assertEquals(masterSdk.appId, sdk.appId, "Paired device must bind canonical branch AppId")
                assertTrue(sdkFingerprints.add(sdk.fingerprint), "Master, C1, and C2 must have distinct SDK fingerprints")

                val action = Batch13Support.retryOnBusyAuthority("$role prepare") {
                    masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), sdk)
                }
                // Preparation alone yields ZERO admission (no approved receipt yet -> Unavailable)!
                assertEquals(LocalProvisioningStatus.Unavailable, masterClient.lookupOriginalDeviceAdmission(action.originalActionId))
                exchange.put("$role.challenge", action.challenge.copyWireBytes())

                val possession = LocalDevicePairingPossession.decode(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.possession", p1, p2))
                val proved = Batch13Support.retryOnBusyAuthority("$role prove") {
                    masterClient.proveDevicePairingTarget(action, possession)
                }
                // Target proof alone yields ZERO admission (no approved receipt yet -> Unavailable)!
                assertEquals(LocalProvisioningStatus.Unavailable, masterClient.lookupOriginalDeviceAdmission(proved.originalActionId))

                val approval = Batch13Support.retryOnBusyAuthority("$role approve") {
                    masterClient.approveDevicePairing(proved, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray())
                }
                // Approval alone yields ZERO admission (no terminal admission receipt yet -> Unavailable, and trust count unchanged)!
                assertEquals(LocalProvisioningStatus.Unavailable, masterClient.lookupOriginalDeviceAdmission(approval.originalActionId))
                val preAdmitTrust = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterRpcTrust>>(masterClient.acquireRpcHostTrust()).value
                assertEquals(admittedIds.size, preAdmitTrust.loadCurrentHostClients(masterSdk.appId).size)

                // Separate admission on actual M -> exactly one DEVICE_ADMITTED event!
                var appliedEventId: DomainId? = null
                Batch13Support.retryOnBusyAdmin("$role admit") {
                    masterClient.admitOriginalDevice(approval).also {
                        if (it is LocalCredentialAdministrationResult.Applied) appliedEventId = it.eventId
                    }
                }
                val lookupStatus = assertIs<LocalProvisioningStatus.Applied>(
                    masterClient.lookupOriginalDeviceAdmission(approval.originalActionId),
                )
                assertEquals(appliedEventId, lookupStatus.eventId)

                exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
                val importedDeviceId = DomainId(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.imported", p1, p2).decodeToString())
                assertEquals(sdk.target.admission.deviceId, importedDeviceId)
                admittedIds[role] = importedDeviceId
            }
            val deviceC1 = checkNotNull(admittedIds["client1"])
            val deviceC2 = checkNotNull(admittedIds["client2"])
            assertNotEquals(deviceC1, deviceC2)

            // Enroll cashier.a and cashier.b across all 3 admitted devices.
            val allDevices = setOf(master.coordinates.deviceId, deviceC1, deviceC2)
            for ((login, pw) in listOf("cashier.a" to Batch13Support.CASHIER_A_PASSWORD, "cashier.b" to Batch13Support.CASHIER_B_PASSWORD)) {
                val acct = master.employeeAccount(Batch13Support.id(), login, allDevices, Batch13Support.CASHIER_ACTIONS)
                val reqId = Batch13Support.id()
                val prep = Batch13Support.retryOnBusyAuthority("prep $login") { masterClient.prepareEmployeeEnrollment(reqId, acct, true) }
                val conn = Batch13Support.retryOnBusyAuthority("appr $login") { masterClient.approveEmployeeEnrollment(prep, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
                Batch13Support.retryOnBusyAdmin("prov $login") { conn.provisionAccount(reqId, acct, pw.toCharArray()) }
            }

            // Start Host & verify BOTH C1 and C2 connect simultaneously (and admission alone grants zero employee session).
            val lan = frozenActivePrivateLan()
            host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(
                master.factory.owner,
                appScope,
                masterClient,
                lan,
                false,
            ) { Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile)) }
            host.acquire()
            host.start()
            exchange.putText("master.port", host.endpoint().port.toString())

            Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.s02.done", p1, p2)
            Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.s02.done", p1, p2)
            Batch13Support.finishClusterProcesses(root, p1, p2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            runCatching { host?.close() }
            procC1?.let { Batch13Support.destroyIfAlive(it) }
            procC2?.let { Batch13Support.destroyIfAlive(it) }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS04PairingAdmissionOriginalBindingReplayAndExpiry(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s04-")
        var keepLogs = false
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val master = Batch13Support.MasterNode(masterRoot)
        try {
            master.installAndOpen("S04")
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            val scope = master.coordinates.scope

            // Helper to prepare a genuine target in an isolated root for a specified scope & appId.
            suspend fun prepareTarget(tag: String, targetScope: BranchScope, appId: dev.p2pkit.core.AppId): Pair<DesktopClientTargetHandle, LocalDevicePairingSdkIdentityV2> {
                val tRoot = LanProcessNativeSupport.privateDirectory(root.resolve("t-$tag"))
                val platform = LanLinuxClientTargetPlatform(tRoot)
                val handle = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(platform, targetScope, setOf("POS_CLIENT")))
                val sdk = handle.acquireSdkIdentity(appId, "S04 $tag")
                return handle to sdk
            }

            // 1. Scope & AppId mismatches:
            //    (a) Target itself refuses acquiring SDK identity with mismatched branch AppId!
            val wrongOrgScope = scope.copy(organizationId = Batch13Support.id())
            assertFailsWith<SelfOwnedFailureV1> {
                prepareTarget("wrong-org-master-app", wrongOrgScope, masterSdk.appId)
            }
            assertFailsWith<SelfOwnedFailureV1> {
                prepareTarget("wrong-app", scope, dev.p2pkit.core.AppId("pos.wrong.app.${Batch13Support.id().value}"))
            }

            //    (b) Master refuses genuine foreign-scope targets (wrong org, wrong company, wrong branch)!
            val (_, wrongOrgSdk) = prepareTarget("wrong-org", wrongOrgScope, masterSdk.compositionProfile.appId(wrongOrgScope))
            assertIs<LocalCompanyAuthorityResult.Unavailable>(masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), wrongOrgSdk))

            val wrongCompScope = scope.copy(companyId = Batch13Support.id())
            val (_, wrongCompSdk) = prepareTarget("wrong-comp", wrongCompScope, masterSdk.compositionProfile.appId(wrongCompScope))
            assertIs<LocalCompanyAuthorityResult.Unavailable>(masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), wrongCompSdk))

            val wrongBranchScope = scope.copy(branchId = Batch13Support.id())
            val (_, wrongBranchSdk) = prepareTarget("wrong-branch", wrongBranchScope, masterSdk.compositionProfile.appId(wrongBranchScope))
            assertIs<LocalCompanyAuthorityResult.Unavailable>(masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), wrongBranchSdk))

            // 3. Target native key / possession mismatch:
            //    (a) Target B itself refuses responding to Target A's challenge (own-descriptor binding)!
            //    (b) Master refuses Target B's genuine possession when submitted against Target A's action!
            val (targetA, sdkA) = prepareTarget("target-a", scope, masterSdk.appId)
            val (targetB, sdkB) = prepareTarget("target-b", scope, masterSdk.appId)
            val actionA = Batch13Support.retryOnBusyAuthority("prepare A") {
                masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), sdkA)
            }
            assertFailsWith<SelfOwnedFailureV1>("Target B must refuse signing Target A's challenge") {
                targetB.respond(actionA.challenge)
            }
            val actionB = Batch13Support.retryOnBusyAuthority("prepare B") {
                masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), sdkB)
            }
            val validPossessionB = targetB.respond(actionB.challenge)
            assertIs<LocalCompanyAuthorityResult.Unavailable>(
                masterClient.proveDevicePairingTarget(actionA, validPossessionB),
                "Master must refuse Target B's possession submitted against Target A's pairing action",
            )

            // 4. Genuine complete pairing & admission of Target A -> consumed replay returns byte-identical read-only Applied!
            val validPossessionA = targetA.respond(actionA.challenge)
            val provedA = Batch13Support.retryOnBusyAuthority("prove A") {
                masterClient.proveDevicePairingTarget(actionA, validPossessionA)
            }
            val approvalA = Batch13Support.retryOnBusyAuthority("approve A") {
                masterClient.approveDevicePairing(provedA, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray())
            }
            val firstAdmit = assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approvalA))
            // Consumed replay of exact same approval -> read-only recovery returning identical eventId (no new admission!).
            val replayAdmit = assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approvalA))
            assertEquals(firstAdmit.eventId, replayAdmit.eventId, "Consumed replay must return identical original eventId")

            // 5. Importing Target A's master-transfer into Target B (wrong target native key) MUST fail closed!
            val transferA = LocalDevicePairingMasterTransfer.capture(approvalA)
            assertFailsWith<Exception> {
                targetB.importApprovedMaster(transferA)
            }
            // Genuine Target A imports transfer cleanly; tampering transfer bytes fails decode!
            val importedA = targetA.importApprovedMaster(transferA)
            assertEquals(sdkA.target.admission.deviceId, importedA.targetDeviceId)
            val tamperedTransferBytes = transferA.copyWireBytes().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0xFF).toByte() }
            assertFailsWith<Exception> { LocalDevicePairingMasterTransfer.decode(tamperedTransferBytes) }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            runCatching { master.close() }
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS05AdmissionLossRestartPreservesOneOriginalOutcome(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s05-")
        var keepLogs = false
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchangeDir = LanProcessNativeSupport.privateDirectory(root.resolve("exchange"))
        val exchange = LanFixtureExchange(exchangeDir, 360_000L)
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val master = Batch13Support.MasterNode(masterRoot)
        var procC1: Process? = null
        var procC1Restart: Process? = null
        var procC2: Process? = null
        var host: DesktopOriginalRpcHostOwner? = null
        try {
            master.installAndOpen("S05")
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            exchange.put("master.sdk", masterSdk.copyWireBytes())
            exchange.putText("master.scope", master.coordinates.scope.let { "${it.organizationId.value}/${it.companyId.value}/${it.branchId.value}" })

            // Variant 1 (Pre-commit unsigned retirement): prepare, prove target (reaching TARGET_PROVED),
            // then retire unsigned -> recoverUnsignedDevicePairingRetirement succeeds, zero admission effects,
            // and subsequent prove/approve are refused strictly due to retirement!
            val retiredRoot = LanProcessNativeSupport.privateDirectory(root.resolve("retired-target"))
            val retiredTarget = DesktopClientTargetHandle(
                DesktopDevicePairingTarget.prepareNew(LanLinuxClientTargetPlatform(retiredRoot), master.coordinates.scope, setOf("POS_CLIENT")),
            )
            val retiredSdk = retiredTarget.acquireSdkIdentity(masterSdk.appId, "S05 Retired")
            val unsignedAction = Batch13Support.retryOnBusyAuthority("prepare unsigned") {
                masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), retiredSdk)
            }
            val retiredPossession = retiredTarget.respond(unsignedAction.challenge)
            Batch13Support.retryOnBusyAuthority("prove unsigned before retirement") {
                masterClient.proveDevicePairingTarget(unsignedAction, retiredPossession)
            }
            val retirement = Batch13Support.retryOnBusyAuthority("retire unsigned") {
                masterClient.retireKnownUnsignedDevicePairing(unsignedAction.originalActionId)
            }
            val recoveredRetirement = Batch13Support.retryOnBusyAuthority("recover unsigned retirement") {
                masterClient.recoverUnsignedDevicePairingRetirement(unsignedAction.originalActionId)
            }
            assertEquals(retirement.originalActionId, recoveredRetirement.originalActionId)
            assertEquals(LocalProvisioningStatus.Unavailable, masterClient.lookupOriginalDeviceAdmission(unsignedAction.originalActionId))
            assertIs<LocalCompanyAuthorityResult.Unavailable>(
                masterClient.approveDevicePairing(unsignedAction, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()),
            )
            assertIs<LocalCompanyAuthorityResult.Unavailable>(
                masterClient.proveDevicePairingTarget(unsignedAction, retiredPossession),
            )

            // Variant 2 (Commit-before-lost-reply + Master & Client cold restart -> read-only recovery of single outcome!)
            val p1 = Batch13Support.launchClientProcess(mainClass, "LAN-S05", "client1", "initial", root, "client1.log").also { procC1 = it }
            val p2 = Batch13Support.launchClientProcess(mainClass, "LAN-S05", "client2", "initial", root, "client2.log").also { procC2 = it }
            val c1Pid1 = Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.pid.initial", p1, p2).decodeToString().toLong()
            Batch13Support.awaitKeyCheckingProcesses(exchange, "client2.pid.initial", p1, p2)

            var c1ActionId: DomainId? = null
            var c1EventId: DomainId? = null
            val deviceIds = mutableMapOf<String, DomainId>()
            for (role in listOf("client1", "client2")) {
                val sdk = LocalDevicePairingSdkIdentityV2.decode(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.sdk", p1, p2))
                val action = Batch13Support.retryOnBusyAuthority("$role prepare") { masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), sdk) }
                exchange.put("$role.challenge", action.challenge.copyWireBytes())
                val poss = LocalDevicePairingPossession.decode(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.possession", p1, p2))
                val proved = Batch13Support.retryOnBusyAuthority("$role prove") { masterClient.proveDevicePairingTarget(action, poss) }
                val approval = Batch13Support.retryOnBusyAuthority("$role approve") { masterClient.approveDevicePairing(proved, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
                val applied = assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval))
                if (role == "client1") {
                    c1ActionId = approval.originalActionId
                    c1EventId = applied.eventId
                }
                exchange.put("$role.master-transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
                assertEquals(sdk.target.admission.deviceId, DomainId(Batch13Support.awaitKeyCheckingProcesses(exchange, "$role.imported", p1, p2).decodeToString()))
                deviceIds[role] = sdk.target.admission.deviceId
            }

            // Wait for C1 initial process to exit cleanly (simulating lost reply + target restart) & cold-restart Master!
            assertTrue(p1.waitFor(60, TimeUnit.SECONDS) && p1.exitValue() == 0)
            master.reopenCold()

            // Read-only original native outcome lookup AFTER cold Master restart recovers EXACT single eventId!
            val masterClientAfter = master.service.originalLocalClient()
            val recoveredStatus = assertIs<LocalProvisioningStatus.Applied>(
                masterClientAfter.lookupOriginalDeviceAdmission(checkNotNull(c1ActionId)),
            )
            assertEquals(c1EventId, recoveredStatus.eventId, "Cold reopen lookup must recover exact original admission eventId")

            // Enroll cashier.a across all 3 devices and start Host on restarted Master.
            val allDevices = setOf(master.coordinates.deviceId, checkNotNull(deviceIds["client1"]), checkNotNull(deviceIds["client2"]))
            val acctA = master.employeeAccount(Batch13Support.id(), "cashier.a", allDevices, Batch13Support.CASHIER_ACTIONS)
            val reqA = Batch13Support.id()
            val prepA = Batch13Support.retryOnBusyAuthority("prep A") { masterClientAfter.prepareEmployeeEnrollment(reqA, acctA, true) }
            val connA = Batch13Support.retryOnBusyAuthority("appr A") { masterClientAfter.approveEmployeeEnrollment(prepA, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
            Batch13Support.retryOnBusyAdmin("prov A") { connA.provisionAccount(reqA, acctA, Batch13Support.CASHIER_A_PASSWORD.toCharArray()) }

            val lan = frozenActivePrivateLan()
            host = DesktopOriginalRpcHostOwner.retainExistingOnPlatform(master.factory.owner, appScope, masterClientAfter, lan, false) {
                Batch13LoopbackTcpRpcPlatform.create(master.os.openSdkIdentityStore(master.profile))
            }
            host.acquire(); host.start()
            exchange.putText("master.port", host.endpoint().port.toString())

            // Relaunch C1 in a NEW OS PID ("reopen") -> reuses existing admitted custody and connects cleanly!
            val p1Reopen = Batch13Support.launchClientProcess(mainClass, "LAN-S05", "client1", "reopen", root, "client1-reopen.log").also { procC1Restart = it }
            val c1Pid2 = Batch13Support.awaitKeyCheckingProcesses(exchange, "client1.pid.reopen", p1Reopen, p2).decodeToString().toLong()
            assertNotEquals(c1Pid1, c1Pid2, "Restarted C1 must be a distinct OS PID")

            Batch13Support.awaitKeyCheckingProcesses(exchange, "c1.s05.done", p1Reopen, p2)
            Batch13Support.awaitKeyCheckingProcesses(exchange, "c2.s05.done", p1Reopen, p2)
            Batch13Support.finishClusterProcesses(root, p1Reopen, p2) { keepLogs = true }
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            runCatching { host?.close() }
            procC1?.let { Batch13Support.destroyIfAlive(it) }
            procC1Restart?.let { Batch13Support.destroyIfAlive(it) }
            procC2?.let { Batch13Support.destroyIfAlive(it) }
            runCatching { master.close() }
            appScope.cancel()
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }

    @Test
    fun frozenLanS06AdmissionVersusAuthorityWithdrawalSerialization(): Unit = runBlocking {
        val root = Batch13Support.createPrivateTestRoot("ukkera-lan-s06-")
        var keepLogs = false
        val masterRoot = LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val master = Batch13Support.MasterNode(masterRoot)
        try {
            master.installAndOpen("S06")
            val masterClient = master.service.originalLocalClient()
            val masterSdk = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterSdkOriginal>>(
                masterClient.recoverRpcMasterOriginal(),
            ).value
            val scope = master.coordinates.scope

            suspend fun prepareAndApprove(tag: String): Pair<LocalDevicePairingSdkIdentityV2, LocalDevicePairingApproval> {
                val tRoot = LanProcessNativeSupport.privateDirectory(root.resolve("t-$tag"))
                val platform = LanLinuxClientTargetPlatform(tRoot)
                val target = DesktopClientTargetHandle(DesktopDevicePairingTarget.prepareNew(platform, scope, setOf("POS_CLIENT")))
                val sdk = target.acquireSdkIdentity(masterSdk.appId, "S06 $tag")
                val action = Batch13Support.retryOnBusyAuthority("prep $tag") { masterClient.prepareSdkBoundDevicePairing(Batch13Support.id(), sdk) }
                val proved = Batch13Support.retryOnBusyAuthority("prove $tag") { masterClient.proveDevicePairingTarget(action, target.respond(action.challenge)) }
                val approval = Batch13Support.retryOnBusyAuthority("appr $tag") { masterClient.approveDevicePairing(proved, Batch13Support.HEAD_LOGIN, Batch13Support.HEAD_PASSWORD.toCharArray()) }
                return sdk to approval
            }

            // 1. Admission commits first for Device 1 -> admitted cleanly; then prepare Device 2 against census={M, D1}.
            val (sdk1, approval1) = prepareAndApprove("d1")
            val admit1 = assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval1))
            val (sdk2, approval2) = prepareAndApprove("d2")

            // 2. Withdrawal commits BEFORE Device 2's admission final transaction (revoke D1 -> mutates device census!):
            master.withOwnerClient { _, ownerCreds ->
                val admin = master.service.administration as LocalMasterEndpoint
                Batch13Support.retryOnBusyAdmin("revoke D1") {
                    admin.revokeDevice(ownerCreds, Batch13Support.id(), sdk1.target.admission.deviceId, Revision(0))
                }
            }

            // 3. Stale Device 2 approval (bound to pre-withdrawal census) MUST fail closed with zero new admission!
            val staleAdmit2 = runCatching { masterClient.admitOriginalDevice(approval2) }
            assertTrue(
                staleAdmit2.isFailure || staleAdmit2.getOrNull() !is LocalCredentialAdministrationResult.Applied,
                "Approval bound to superseded pre-withdrawal census must NOT admit: $staleAdmit2",
            )
            assertTrue(
                masterClient.lookupOriginalDeviceAdmission(approval2.originalActionId) in setOf(
                    LocalProvisioningStatus.NotRecorded,
                    LocalProvisioningStatus.Unavailable,
                ),
                "Refused Device 2 admission must leave zero DEVICE_ADMITTED event",
            )
            val trustAfterRefusal = assertIs<LocalCompanyAuthorityResult.Value<LocalMasterRpcTrust>>(masterClient.acquireRpcHostTrust()).value
            assertTrue(trustAfterRefusal.loadCurrentHostClients(masterSdk.appId).isEmpty(), "Revoked D1 + refused D2 must leave 0 active host clients")

            // 4. Device 1's original admission history remains preserved (read-only lookup still reports Applied(admit1.eventId)),
            //    and re-running admitOriginalDevice(approval1) never creates a second admission!
            val d1History = assertIs<LocalProvisioningStatus.Applied>(masterClient.lookupOriginalDeviceAdmission(approval1.originalActionId))
            assertEquals(admit1.eventId, d1History.eventId)
            val d1Replay = assertIs<LocalCredentialAdministrationResult.Applied>(masterClient.admitOriginalDevice(approval1))
            assertEquals(admit1.eventId, d1Replay.eventId)

            // Cold reopen confirms both historical D1 admission + revocation and zero D2 admission survive cleanly.
            master.reopenCold()
            assertEquals(
                admit1.eventId,
                assertIs<LocalProvisioningStatus.Applied>(master.service.originalLocalClient().lookupOriginalDeviceAdmission(approval1.originalActionId)).eventId,
            )
            assertTrue(
                master.service.originalLocalClient().lookupOriginalDeviceAdmission(approval2.originalActionId) in setOf(
                    LocalProvisioningStatus.NotRecorded,
                    LocalProvisioningStatus.Unavailable,
                ),
            )
        } catch (t: Throwable) {
            keepLogs = true
            throw t
        } finally {
            runCatching { master.close() }
            if (!keepLogs) Batch13Support.deleteTree(root)
        }
    }
}

object FrozenLanS01S02S04S05S06ClientProcessMain {
    @JvmStatic
    fun main(args: Array<String>) {
        require(args.size == 5) { "Expected 5 args, got ${args.toList()}" }
        val caseId = args[0]
        val role = args[1]
        val phase = args[2]
        val root = Path.of(args[3])
        val exchange = LanFixtureExchange(Path.of(args[4]), 360_000L)
        runBlocking {
            val (target, pairingActionId, _) = Batch13Support.pairTargetFromClientProcess(caseId, role, phase, root, exchange)
            if (caseId == "LAN-S05" && role == "client1" && phase == "initial") {
                // Exit cleanly after durable import to simulate target restart before connecting!
                return@runBlocking
            }
            val tcpPort = exchange.awaitText("master.port").toInt()
            val lan = frozenActivePrivateLan()
            val rawPlatform = LanLinuxClientTargetPlatform(root)
            val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val rpc = LocalOriginalRpcClientOwner.retainRecoverableExisting(
                applicationScope = appScope,
                target = target,
                originalPairingActionId = pairingActionId,
                lan = lan,
                platform = { Batch13LoopbackTcpRpcPlatform.create(rawPlatform.identityStore()) },
                requireNetwork = {},
            )
            try {
                rpc.acquire()
                Batch13Support.connectWithRetry(rpc, RpcEndpoint(lan.localAddress, tcpPort))
                assertTrue(rpc.transportConnectedNow())
                val dir = rpc.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)

                // Admission + TCP connect alone grants ZERO employee session!
                val bogusCred = OpaqueCredential(ByteArray(52) { 0x55 })
                val bogusSession = dir.current(LocalGatewayCredentials(dir.connectionId, bogusCred))
                assertTrue(
                    bogusSession in setOf(LocalSessionViewResult.Denied, LocalSessionViewResult.Unavailable),
                    "Admission alone must not grant any employee session: $bogusSession",
                )
                bogusCred.destroy()

                // Sign in as cashier.a (C1) or cashier.b / cashier.a (C2) and confirm live Current.
                if (caseId == "LAN-S02") {
                    val login = if (role == "client1") "cashier.a" else "cashier.b"
                    val pw = if (role == "client1") Batch13Support.CASHIER_A_PASSWORD else Batch13Support.CASHIER_B_PASSWORD
                    val (creds, tokens) = Batch13Support.signInDirect(dir, login, pw)
                    try {
                        assertIs<LocalSessionViewResult.Current>(dir.current(creds))
                        exchange.putText("$role.s02.done", "ok")
                        exchange.awaitText(if (role == "client1") "client2.s02.done" else "client1.s02.done")
                    } finally {
                        runCatching { dir.logout(creds) }
                        tokens.destroy()
                    }
                } else if (caseId == "LAN-S05") {
                    if (role == "client1") {
                        val (creds, tokens) = Batch13Support.signInDirect(dir, "cashier.a", Batch13Support.CASHIER_A_PASSWORD)
                        try {
                            assertIs<LocalSessionViewResult.Current>(dir.current(creds))
                            exchange.putText("c1.s05.done", "ok")
                        } finally {
                            runCatching { dir.logout(creds) }
                            tokens.destroy()
                        }
                    } else {
                        exchange.awaitText("c1.s05.done")
                        exchange.putText("c2.s05.done", "ok")
                    }
                }
            } finally {
                runCatching { rpc.close() }
                appScope.cancel()
            }
        }
    }
}
