package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.rpc.DesktopOriginalRpcHostOwner
import com.ukkera.pos.rpc.LocalRpcFactoryPhase
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerIdentity
import dev.p2pkit.transport.lan.OrganizationLan
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.*

/** Self-authored, NOT independent RHC v1.0.1. Fresh separate-process stages over the archived original
 * RUI fixture. Production native/Room/SDK/common UI; actual separate-address TCP, SOFTWARE OS/keys.
 * Every actor has one UP/multicast NIC. Installed/hardware qualification remains separate.
 * No install/enrollment/new native identity, source verdict or fabricated SDK session. */
internal object LanDeviceTrustColdSupporting {
    @JvmStatic fun main(args: Array<String>): Unit = runBlocking {
        require(args.size == 5) { "Pass frozen mapping, retained root, evidence root, stage and role" }
        check(System.getenv("POS_DISPOSABLE_TCP_NAMESPACE") == "true")
        val mappingPath = Path.of(args[0]).toRealPath()
        val mapping = Json.parseToJsonElement(Files.readString(mappingPath)).jsonObject
        check(mapping.getValue("version").jsonPrimitive.content == "device-trust-cold-supporting-v1.0.1")
        check(mapping.getValue("status").jsonPrimitive.content == "FROZEN_BEFORE_FIRST_EXECUTION")
        val originalMapping = mappingPath.parent.resolve("lan-device-readmission-supporting-v1.json")
        check(sha256(Files.readAllBytes(originalMapping)).value == mapping.getValue("original_rui_mapping_sha256").jsonPrimitive.content)
        val stage = args[3]; val role = args[4]
        check(role in setOf("master", "client1", "client2"))
        check(mapping.getValue("cases").jsonArray.any { it.jsonObject.getValue("mode").jsonPrimitive.content == stage })
        check(stage in setOf("readmitted", "withdrawn") || role == "master")
        check(LanDeviceReadmissionSupport.enabled() && java.lang.Boolean.getBoolean(LanGenuinePaymentSupport.ENABLE_PROPERTY))
        val root = Path.of(args[1]).toRealPath()
        val original = LanFixtureExchange(root.resolve("exchange"))
        for (prior in listOf("master", "client1", "client2")) check(original.awaitText("$prior.closed") == "confirmed")
        val evidence = LanFixtureExchange(Path.of(args[2]))
        val network = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.single()
        check(network.supportsMulticast())
        val address = network.inetAddresses.toList().filterIsInstance<Inet4Address>().single().hostAddress
        val expectedAddress = when (role) { "master" -> "10.203.16.1"; "client1" -> "10.203.16.2"; else -> "10.203.16.3" }
        check(address == expectedAddress)
        val lan = OrganizationLan(listOf("10.203.16.0/24"), network.name, address)
        val lifetime = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            withTimeout(600_000L) {
                if (role == "master") masterStage(root, original, evidence, Path.of(args[2]), stage, lan, lifetime)
                else clientStage(root, original, evidence, stage, role, lifetime)
                evidence.putText("$stage.$role.closed", "confirmed")
                println("RHC $stage/$role CONFIRMED_NATIVE_CLOSE_COMPLETED")
            }
        } catch (failure: Throwable) {
            // Failure is only a harness-abort hint, never authority or a successful close.
            try { evidence.putText("$stage.$role.failed", failure.javaClass.simpleName) } catch (_: Throwable) { }
            throw failure
        } finally { lifetime.cancel() }
    }

    private class Cold(val original: LanGenuineProcessEndpoint.LanGenuineMaster,
        val service: AndroidSelfOwnedMasterService)

    private suspend fun open(root: Path, expected: LocalMasterSdkOriginal): Cold {
        val original = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
        val opened = DesktopSelfOwnedInstallationOwner.open(original.os, SelfOwnedNativeProfileV1.LIVE)
        check(opened is SelfOwnedNativeOpenResult.Opened) { "RHC original native Master unavailable" }
        val publications = opened.context.readOriginalBusinessPublications().value("original publications")
        val physical = checkNotNull(DesktopOriginalPhysicalJournalExecutionGate.create(original.factory.owner,
            DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(original.os,
                SelfOwnedNativeProfileV1.LIVE)))) { "RHC original physical gate unavailable" }
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            retailParticipants = physical, nativePublications = publications)
        val composed = original.factory.fromOriginalContext(opened.context, registry.commands, registry.reads,
            physical, registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer)
        check(composed is AndroidSelfOwnedMasterOpenResult.Opened) { "RHC original operational composition unavailable" }
        val service = composed.service
        try {
            check(service.mode.value == LocalMasterLifecycleMode.OPERATIONAL) { "RHC native mode=${service.mode.value.name}" }
            check(physical.acquireRemoteOriginalOwner(service.originalLocalClient(), DistributedPhysicalNativeAction.REOPEN_EXISTING))
            val sdk = service.originalLocalClient().recoverRpcMasterOriginal().value("original SDK")
            check(LocalMasterSdkOriginal.same(sdk, expected)) { "RHC changed original Master SDK" }
            println("RHC EXISTING_ONLY_OPERATIONAL_ORIGINAL_SDK")
            return Cold(original, service)
        } catch (failure: Throwable) {
            withContext(NonCancellable) { check(service.quiesceAndClose()) }
            throw failure
        }
    }

    private suspend fun trust(cold: Cold, sdk: LocalMasterSdkOriginal, a: LocalDevicePairingSdkIdentityV2,
        b: LocalDevicePairingSdkIdentityV2, admitted: Boolean): LocalMasterRpcPeerAssociation {
        val native = cold.service.originalLocalClient()
        val census = cold.service.readDeviceAdmissionDataForReadmission(native).value("complete native census")
        check(census.admissions.size == 3)
        val currentA = census.admissions.single { it.deviceId == a.target.admission.deviceId }
        check(currentA.admitted == admitted && currentA.revision == Revision(if (admitted) 2 else 3))
        val source = native.acquireRpcHostTrust().value("current native trust")
        val expected = if (admitted) setOf(a.fingerprint, b.fingerprint) else setOf(b.fingerprint)
        check(source.loadCurrentHostClients(sdk.appId) == expected)
        val memberB = checkNotNull(source.readPeerAssociation(sdk.appId, PeerIdentity(b.peerId, b.fingerprint)))
        check(memberB.isCurrent() && memberB.admission.deviceId == b.target.admission.deviceId &&
            memberB.admission.admitted && memberB.admission.revision == Revision(0))
        val memberA = source.readPeerAssociation(sdk.appId, PeerIdentity(a.peerId, a.fingerprint))
        if (admitted) check(memberA != null && memberA.isCurrent() && memberA.admission.admitted &&
            memberA.admission.deviceId == a.target.admission.deviceId && memberA.admission.revision == Revision(2))
        else check(memberA == null) { "RHC withdrawn original acquired current association" }
        check(source.readPeerAssociation(sdk.appId, PeerIdentity(a.peerId, b.fingerprint)) == null)
        val refused = runCatching { source.loadCurrentHostClients(AppId(sdk.appId.value + ".foreign")) }
        check(refused.isFailure) { "RHC foreign AppId acquired original membership" }
        check(source.loadCurrentHostClients(sdk.appId) == expected)
        println("RHC COMPLETE_NATIVE_ASSOCIATIONS admittedA=$admitted; FOREIGN_AND_MIXED_SELECTORS_REFUSED")
        return memberB
    }

    private fun ui(root: Path, original: LanFixtureExchange, role: String, port: Int): LanDeviceReadmissionSupport.UiClient {
        val platform = LanLinuxClientTargetPlatform(root.resolve(role))
        return LanDeviceReadmissionSupport.UiClient(root.resolve(role), original, platform,
            LanPaymentPhysicalNativeSupport.platform(platform, root.resolve(role)), port,
            if (role == "client1") "cashier.a" else "cashier.b", { "synthetic-cashier-pass-2026".toCharArray() })
    }

    private suspend fun host(cold: Cold, lan: OrganizationLan, lifetime: CoroutineScope): DesktopOriginalRpcHostOwner {
        val host = DesktopOriginalRpcHostOwner.retainExisting(cold.original.factory.owner, lifetime,
            cold.service.originalLocalClient(), lan, true) { cold.original.os.openSdkIdentityStore(SelfOwnedNativeProfileV1.LIVE) }
        try { host.acquire(); host.start(); return host }
        catch (failure: Throwable) { withContext(NonCancellable) { host.close() }; throw failure }
    }

    /** Diagnostic observation only: fixed public UI enums, no new native/RPC call or verdict. */
    private fun observeUi(lifetime: CoroutineScope, ui: LanDeviceReadmissionSupport.UiClient, role: String) {
        lifetime.launch {
            ui.coordinator.state.map { view ->
                "work=${view.work}; phase=${view.phase}; problem=${view.problem}; native=${view.nativeProblem}; " +
                    "lan=${view.lan.status}; auth=${view.lan.authenticationAvailable}; fresh=${view.freshDevicePairing?.stage}"
            }.distinctUntilChanged().collect { println("RHC observed $role $it") }
        }
    }

    private suspend fun masterStage(root: Path, original: LanFixtureExchange, evidence: LanFixtureExchange,
        evidenceRoot: Path, stage: String, lan: OrganizationLan, lifetime: CoroutineScope) {
        val sdk = LocalMasterSdkOriginal.decode(original.await("master.sdk"))
        val a = LocalDevicePairingSdkIdentityV2.decode(original.await("client1.sdk"))
        val b = LocalDevicePairingSdkIdentityV2.decode(original.await("client2.sdk"))
        check(a.target.admission.deviceId != b.target.admission.deviceId && a.fingerprint != b.fingerprint)
        val cold = open(root, sdk)
        var serving: DesktopOriginalRpcHostOwner? = null
        try {
            if (stage in setOf("wrong-sdk", "missing-sdk")) unavailableSdk(root, evidenceRoot, cold, lan, lifetime, stage)
            else {
                trust(cold, sdk, a, b, stage == "readmitted")
                serving = host(cold, lan, lifetime)
                evidence.putText("$stage.master.port", serving.endpoint().port.toString())
                if (stage == "readmitted") {
                    awaitStage(evidence, stage, "$stage.client1.current"); awaitStage(evidence, stage, "$stage.client2.current")
                    awaitStage(evidence, stage, "$stage.client1.paid-original")
                    println("RHC BOTH_FRESH_PHYSICAL_UI_SESSIONS_CURRENT_AND_PAID_ORIGINAL_RECOVERED")
                    val request = evidence.read("withdrawal.request")?.toString(Charsets.UTF_8)?.let(::DomainId)
                        ?: DomainId.random().also { evidence.putText("withdrawal.request", it.value) }
                    owner(cold.service) { endpoint, credentials ->
                        val first = (endpoint as LocalMasterEndpoint).revokeDevice(credentials, request,
                            a.target.admission.deviceId, Revision(2))
                        check(first is LocalCredentialAdministrationResult.Applied)
                        val replay = endpoint.revokeDevice(credentials, request, a.target.admission.deviceId, Revision(2))
                        check(replay is LocalCredentialAdministrationResult.Applied && replay.eventId == first.eventId)
                        val rows = cold.service.originalLocalClient().administration.readAdministration(credentials,
                            LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, DomainId(original.awaitText("client1.actor"))))
                        check(rows is LocalAdministrationReadResult.Available)
                        val sessions = checkNotNull(rows.view.accountDetail).retainedSessions.filter { it.deviceId == a.target.admission.deviceId }
                        check(sessions.isNotEmpty() && sessions.all { it.status == SessionStatus.REVOKED })
                    }
                    evidence.putText("$stage.withdrawn", "actual-current-owner-revision3-one-withdrawal-original")
                    awaitStage(evidence, stage, "$stage.client1.denied"); awaitStage(evidence, stage, "$stage.client2.still-current")
                } else {
                    awaitStage(evidence, stage, "$stage.client2.current"); awaitStage(evidence, stage, "$stage.client1.denied")
                }
                awaitStage(evidence, stage, "$stage.client1.closed"); awaitStage(evidence, stage, "$stage.client2.closed")
                trust(cold, sdk, a, b, false)
            }
        } finally { withContext(NonCancellable) {
            try { serving?.close() } finally { check(cold.service.quiesceAndClose()) }
        } }
        println("RHC $stage MASTER_CONFIRMED_CLOSED")
        val ids = original.awaitText("payment.scope.coordinates").lines().map(::DomainId)
        check(ids.size == 3)
        val scope = BranchScope(ids[0], ids[1], ids[2])
        check(scope.storageKey() == original.awaitText("master.scope"))
        LanGenuinePaymentSupport.verifyNativeLedger(original, root.resolve("master"), scope,
            DomainId(original.awaitText("client1.actor")))
        println("RHC $stage READ_ONLY_FINAL_LEDGER_ONE_PAYOUT_77200_EXACT_ORIGINALS")
    }

    private suspend fun clientStage(root: Path, original: LanFixtureExchange, evidence: LanFixtureExchange,
        stage: String, role: String, lifetime: CoroutineScope) {
        val port = awaitStage(evidence, stage, "$stage.master.port").toString(Charsets.UTF_8).toInt()
        val ui = ui(root, original, role, port)
        observeUi(lifetime, ui, role)
        var session: BranchUiSession? = null
        try {
            if (stage == "withdrawn" && role == "client1") {
                val rejected = runCatching { ui.connectExisting() }
                check(rejected.isFailure) { "RHC revoked original published an authenticated Client after restart" }
                check(ui.coordinator.state.value.lan.status != com.ukkera.pos.app.setup.LocalSetupLanStatus.CONNECTED)
                evidence.putText("$stage.client1.denied", "no-published-authenticated-client")
                println("RHC WITHDRAWN_A_NO_PUBLISHED_AUTHORITY_AFTER_RESTART")
            } else {
                session = ui.connectExisting()
                check(session.current() is LocalSessionCheckResult.Current)
                evidence.putText("$stage.$role.current", "fresh-current-physical-ui-session")
                println("RHC $role FRESH_PHYSICAL_UI_CURRENT")
                if (stage == "readmitted") {
                    if (role == "client1") {
                        val operation = OperationId(original.awaitText("payment.resolution-apply"))
                        val result = session.retailPhysical.recoverSupplierCash(operation)
                        check(result is LocalRetailPhysicalReply.Progress && result.value.operationId == operation &&
                            result.value.state == LocalRetailDurableState.FINANCIALLY_APPLIED) { "RHC exact paid original unavailable: $result" }
                        evidence.putText("$stage.client1.paid-original", "same-original-FINANCIALLY_APPLIED")
                    }
                    awaitStage(evidence, stage, "$stage.withdrawn")
                    if (role == "client1") {
                        check(session.current() !is LocalSessionCheckResult.Current)
                        evidence.putText("$stage.client1.denied", "withdrawal-refuses-old-protected-session")
                    } else {
                        check(session.current() is LocalSessionCheckResult.Current)
                        evidence.putText("$stage.client2.still-current", "same-unaffected-current-session")
                    }
                }
            }
        } finally { withContext(NonCancellable) {
            try { session?.close() } finally { ui.close() }
        } }
    }

    /** Control-file failure hints abort only this test phase; they never grant native/RPC authority. */
    private suspend fun awaitStage(evidence: LanFixtureExchange, stage: String, label: String): ByteArray =
        withTimeout(180_000L) {
            while (true) {
                evidence.read(label)?.let { return@withTimeout it }
                for (role in listOf("master", "client1", "client2"))
                    check(evidence.read("$stage.$role.failed") == null) { "RHC peer failed before requested phase: $role" }
                delay(50)
            }
            @Suppress("UNREACHABLE_CODE") error("unreachable")
        }

    private suspend fun unavailableSdk(root: Path, evidence: Path, cold: Cold, lan: OrganizationLan,
        lifetime: CoroutineScope, stage: String) {
        val bad = DesktopOriginalRpcHostOwner.retainExisting(cold.original.factory.owner, lifetime,
            cold.service.originalLocalClient(), lan, true) {
                if (stage == "wrong-sdk") LanLinuxClientTargetPlatform(root.resolve("client2")).identityStore()
                else LanPersistentIdentityStore(evidence.resolve("separate-missing-original-sdk-store"))
            }
        try {
            val result = runCatching { bad.acquire() }
            check(result.isFailure) { "RHC missing/different SDK identity was adopted as original Master" }
            val failure = checkNotNull(result.exceptionOrNull())
            println("RHC $stage ORIGINAL_ACQUISITION_REFUSED type=${failure.javaClass.simpleName}; " +
                failure.stackTrace.filter { it.className.startsWith("com.ukkera.pos.") }.take(5)
                    .joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" })
        } finally { withContext(NonCancellable) { bad.close() } }
        check(bad.phase.value == LocalRpcFactoryPhase.CLOSED)
        println("RHC $stage OWNED_SDK_CONFIRMED_CLOSED")
    }

    private suspend fun <T> owner(service: AndroidSelfOwnedMasterService,
        block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T): T {
        val endpoint = checkNotNull(service.client)
        val connection = checkNotNull(service.localConnectionId)
        val auth = endpoint.signIn(connection, LocalLoginIdentifier("owner.one"), "synthetic-owner-pass-2026".toCharArray())
        check(auth is LocalAuthenticationResult.Authenticated)
        val credentials = LocalGatewayCredentials(connection, auth.tokens.access)
        try { return block(endpoint, credentials) }
        finally { try { check(endpoint.logout(credentials) == LocalSignOutResult.Revoked) } finally { auth.tokens.destroy() } }
    }

    private fun <T> LocalCompanyAuthorityResult<T>.value(stage: String): T = when (this) {
        is LocalCompanyAuthorityResult.Value -> value
        is LocalCompanyAuthorityResult.Unavailable -> error("RHC $stage unavailable: $reason")
    }
}
