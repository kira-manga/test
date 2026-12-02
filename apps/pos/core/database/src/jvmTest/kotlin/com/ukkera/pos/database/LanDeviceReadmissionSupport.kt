package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.app.gateway.setup.*
import com.ukkera.pos.app.setup.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.net.Inet4Address
import java.net.NetworkInterface
import java.nio.file.Path
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

/** Self-authored, NOT independent RUI-TCP v1.0.0. Opt-in extension of the unchanged
 * supplier payment assertions: actual installed Client composition/common UI coordinator,
 * native keys/journals, genuine M/C1/C2 TCP and current protected administration.
 * Linux persistent SOFTWARE support only, not installed macOS/Windows/Android qualification. */
internal object LanDeviceReadmissionSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.deviceReadmissionSupporting"
    const val DIAGNOSTICS_PROPERTY = "ukkera.lan.deviceReadmissionDiagnostics"
    const val MAPPING_VERSION = "lan-device-readmission-supporting-v1.0.0"
    fun enabled() = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)
    private fun stores(root: Path): DesktopSetupStorages {
        val setup = root.resolve("readmission-client-setup")
        LanProcessNativeSupport.privateDirectory(setup)
        return DesktopSetupStorages(setup)
    }
    private fun intents(root: Path) = stores(root).let { LocalFreshDevicePairingIntents(it.freshTarget, it.freshMaster) }

    fun beforeTarget(root: Path, scope: BranchScope, appId: String, name: String) {
        if (!enabled() && !LanDelegatedEnrollmentSupport.enabled()) return
        val journal = intents(root)
        val record = journal.beginTarget(DomainId.random(), scope, setOf("POS_CLIENT"), appId, name)
        journal.markTargetPreparation(record.identity.intentId)
    }
    fun beforeSdk(root: Path, reference: LocalDevicePairingTargetReference) {
        if (!enabled() && !LanDelegatedEnrollmentSupport.enabled()) return
        val journal = intents(root); val id = checkNotNull(journal.target()).identity.intentId
        journal.retainTargetReference(id, reference); journal.markTargetSdkAttempt(id)
    }
    fun afterSdk(root: Path, sdk: LocalDevicePairingSdkIdentityV2) {
        if (!enabled() && !LanDelegatedEnrollmentSupport.enabled()) return
        val journal = intents(root); journal.retainTargetSdkIdentity(checkNotNull(journal.target()).identity.intentId, sdk)
    }
    fun beforeResponse(root: Path, challenge: LocalDevicePairingChallenge) {
        if (!enabled() && !LanDelegatedEnrollmentSupport.enabled()) return
        val journal = intents(root); journal.markTargetResponse(checkNotNull(journal.target()).identity.intentId, challenge)
    }
    fun afterResponse(root: Path, possession: LocalDevicePairingPossession) {
        if (!enabled() && !LanDelegatedEnrollmentSupport.enabled()) return
        val journal = intents(root); journal.retainTargetPossession(checkNotNull(journal.target()).identity.intentId, possession)
    }

    private class Documents : LocalSetupPairingDocuments {
        var incoming: Pair<LocalSetupPairingDocumentKind, ByteArray>? = null
        var outgoing: ByteArray? = null
        override suspend fun importDocument(kind: LocalSetupPairingDocumentKind, isCurrent: () -> Boolean): LocalSetupPairingDocumentImportResult {
            check(isCurrent()); val data = checkNotNull(incoming); check(data.first == kind); incoming = null
            return LocalSetupPairingDocumentImportResult.Completed(kind, data.second)
        }
        override suspend fun exportDocument(kind: LocalSetupPairingDocumentKind, bytes: ByteArray,
            isCurrent: () -> Boolean): LocalSetupPairingDocumentExportResult {
            check(isCurrent() && kind == LocalSetupPairingDocumentKind.POSSESSION)
            outgoing = bytes.copyOf(); return LocalSetupPairingDocumentExportResult.Completed
        }
    }

    class UiClient(root: Path, private val exchange: LanFixtureExchange,
        platform: LanLinuxClientTargetPlatform, physical: DesktopClientTargetPlatform,
        private val port: Int, private val login: String, private val password: () -> CharArray) {
        private val documents = Documents()
        private val publication = LocalClientPublication()
        private val storage = stores(root)
        private val journal = intents(root)
        private val initialIntent = checkNotNull(journal.target())
        private val services = DesktopLocalSetupNativeServices(DesktopClientSetupPlatform(
            prepare = { _, _, _ -> error("RUI may only reopen the original target") },
            openExisting = { _ -> DesktopClientTargetHandle(DesktopDevicePairingTarget.openExisting(physical)) },
            journalStorage = { LanProcessJournalSupport.storage(root) }, identityStore = platform::identityStore,
        ), publication)
        val coordinator = LocalSetupCoordinator(services, LocalEmployeeSetupIntents(storage.employee),
            LocalMasterLaunchRecord(storage.launch), DesktopLocalSetupExecution(), beforeRetirement = { _, _ -> },
            beforeClientHosting = {}, freshDevicePairingIntents = journal, pairingDocuments = documents,
            lanLaunchRecord = LocalLanLaunchRecord(storage.lanLaunch))
        private val network = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }.single()
        private val address = network.inetAddresses.toList().filterIsInstance<Inet4Address>().single { it.hostAddress.startsWith("10.203.16.") }.hostAddress
        private val settings = LocalSetupLanInput(listOf("10.203.16.0/24"), network.name, address, 0,
            credentialAction = LocalPairedDeviceCredentialJournalAction.REOPEN, workflow = LocalSetupLanWorkflow.LAN_BUSINESS,
            actorIntentAction = LocalPairedDeviceCredentialJournalAction.REOPEN)

        private suspend fun idle(): LocalSetupView = withTimeout(30_000) { coordinator.state.first { it.work == null } }.also {
            check(it.problem == null) { "RUI UI refused phase=${it.phase} problem=${it.problem} native=${it.nativeProblem} stage=${it.retainedReadmission?.stage}" }
        }
        private suspend fun stage(expected: LocalSetupRetainedReadmissionStage): LocalSetupRetainedReadmissionView =
            checkNotNull(idle().retainedReadmission).also { check(it.stage == expected) { "RUI UI expected=$expected actual=${it.stage}" } }
        private suspend fun signIn(): BranchUiSession {
            val result = publication.signIn(login, password(), true)
            check(result is SignInResult.Authenticated) { "RUI actual published sign-in unavailable: $result" }
            return result.session.also { check(it.isCurrent() && it.current() is LocalSessionCheckResult.Current) }
        }
        private suspend fun connect(): BranchUiSession {
            coordinator.refreshLanNetworks(); idle()
            coordinator.connectLanClient(settings, LocalSetupLanEndpoint("10.203.16.1", port))
            val connected = idle()
            check(connected.lan.status == LocalSetupLanStatus.CONNECTED && connected.lan.authenticationAvailable && publication.configured) {
                "RUI Client connection was not published: ${connected.lan.status}"
            }
            check(journal.target() == initialIntent) { "RUI changed the original Client setup/journal identity" }
            return signIn()
        }
        suspend fun connectExisting(): BranchUiSession {
            coordinator.chooseFreshDeviceTarget(); idle()
            coordinator.inspectOriginalFreshDeviceTarget(); idle()
            coordinator.recoverApprovedPairingMaster(checkNotNull(coordinator.state.value.freshDevicePairing).reviewId)
            val view = idle()
            check(view.freshDevicePairing?.targetReference?.originalPairingActionId == initialIntent.responseActionId)
            check(view.freshDevicePairing?.verifiedMaster != null)
            return connect()
        }
        suspend fun readmit(original: OperationId, start: OperationId): BranchUiSession {
            // The original session's UI was closed by the existing payment helper. Use the
            // genuine publication to observe durable pending state before the actual cut.
            val before = signIn()
            val beforeProgress = pending(before, original)
            val pendingStart = before.retailPhysical.recoverSupplierCash(start)
            check(pendingStart is LocalRetailPhysicalReply.Progress && pendingStart.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING)
            check(before.current() is LocalSessionCheckResult.Current)
            before.close()
            exchange.putText("readmission.pending", original.value)
            exchange.await("readmission.withdrawn")
            // This is the production button path with its real LAN attachment, not manual
            // resource teardown. It awaits the existing credential/physical/RPC target close.
            withTimeout(30_000) { coordinator.state.first { it.work == null } }
            coordinator.openRetainedClientReadmission()
            stage(LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE)
            check(!publication.configured && coordinator.state.value.lan.status == LocalSetupLanStatus.NOT_ATTACHED)
            exchange.putText("readmission.client1.target-ready", "same-original-existing-only-after-actual-role-close")
            documents.incoming = LocalSetupPairingDocumentKind.CHALLENGE to exchange.await("readmission.challenge")
            coordinator.importRetainedReadmissionDocument(stage(LocalSetupRetainedReadmissionStage.AWAITING_CHALLENGE).reviewId,
                LocalSetupPairingDocumentKind.CHALLENGE)
            coordinator.respondRetainedReadmission(stage(LocalSetupRetainedReadmissionStage.CHALLENGE_REVIEW).reviewId)
            coordinator.exportRetainedReadmissionPossession(stage(LocalSetupRetainedReadmissionStage.POSSESSION_READY).reviewId)
            stage(LocalSetupRetainedReadmissionStage.POSSESSION_READY)
            exchange.put("readmission.possession", checkNotNull(documents.outgoing))
            documents.incoming = LocalSetupPairingDocumentKind.APPROVED_MASTER to exchange.await("readmission.transfer")
            coordinator.importRetainedReadmissionDocument(stage(LocalSetupRetainedReadmissionStage.POSSESSION_READY).reviewId,
                LocalSetupPairingDocumentKind.APPROVED_MASTER)
            coordinator.verifyRetainedReadmission(stage(LocalSetupRetainedReadmissionStage.MASTER_REVIEW).reviewId)
            val verified = stage(LocalSetupRetainedReadmissionStage.VERIFIED)
            check(verified.journalOriginalActionId == initialIntent.responseActionId && verified.challenge?.requested?.admission?.revision == Revision(2))
            coordinator.finishRetainedReadmission(verified.reviewId)
            val finished = idle()
            check(finished.freshDevicePairing?.targetReference?.originalPairingActionId == initialIntent.responseActionId)
            val after = connect()
            check(fingerprint(pending(after, original)) == fingerprint(beforeProgress)) { "RUI replaced or changed the original UNKNOWN result" }
            val startAfter = after.retailPhysical.recoverSupplierCash(start)
            check(startAfter is LocalRetailPhysicalReply.Progress && fingerprint(startAfter.value) == fingerprint(pendingStart.value))
            exchange.putText("readmission.client1.current", "fresh-published-binding-login-same-original-pending-and-start")
            exchange.await("readmission.master.verified")
            return after
        }
        suspend fun close() { coordinator.requestRetirement().await() }
    }

    suspend fun observeUnaffected(exchange: LanFixtureExchange, session: BranchUiSession,
        evidenceRoot: Path, transportConnected: () -> Boolean, transportObservation: () -> String) = coroutineScope {
        val started = System.nanoTime()
        val diagnostics = java.lang.Boolean.getBoolean(DIAGNOSTICS_PROPERTY)
        val recording = if (diagnostics) jdk.jfr.Recording().apply {
            maxSize = 16L * 1024 * 1024
            enable("jdk.JavaExceptionThrow").withStackTrace()
            start()
        } else null
        val observer = if (diagnostics) launch(Dispatchers.Default) {
            var previous = transportConnected()
            while (isActive) {
                val current = transportConnected()
                if (current != previous) {
                    println("RUI Client2 SDK readiness changed at elapsedMs=${(System.nanoTime() - started) / 1_000_000}; connected=$current")
                    previous = current
                }
                delay(100)
            }
        } else null
        try {
            println("RUI Client2 before withdrawal: local=${session.isCurrent()}; ${transportObservation()}")
            // Observe the SAME current session immediately before any withdrawal. This
            // distinguishes a pre-existing transport loss from a revocation side effect.
            exchange.await("readmission.cut-requested")
            observeCurrent("before-cut", session, transportObservation)
            exchange.putText("readmission.client2.before-cut-current", "same-current-session-before-any-withdrawal")
            exchange.await("readmission.withdrawn")
            observeCurrent("withdrawal", session, transportObservation)
            exchange.putText("readmission.client2.withdrawal-current", "same-current-session")
            exchange.await("readmission.admitted")
            observeCurrent("admission", session, transportObservation)
            exchange.putText("readmission.client2.admission-current", "same-current-session")
        } finally {
            withContext(NonCancellable) {
                observer?.cancelAndJoin()
                recording?.let {
                    try { it.stop(); it.dump(evidenceRoot.resolve("readmission-client2-transport.jfr")) }
                    finally { it.close() }
                }
            }
        }
    }
    private suspend fun observeCurrent(stage: String, session: BranchUiSession, transportObservation: () -> String) {
        val local = session.isCurrent()
        val reply = session.current()
        val current = reply is LocalSessionCheckResult.Current
        val problem = (reply as? LocalSessionCheckResult.Unavailable)?.problem
        println("RUI Client2 $stage: local=$local; current=$current; problem=$problem; ${transportObservation()}")
        check(local && current) { "RUI unaffected Client2 was not Current at $stage; problem=$problem" }
    }

    suspend fun runMaster(master: LanGenuineProcessEndpoint.LanGenuineMaster, exchange: LanFixtureExchange,
        actors: Map<String, DomainId>) {
        exchange.await("readmission.pending")
        val original = master.service.originalLocalClient()
        val sdk = LocalDevicePairingSdkIdentityV2.decode(exchange.await("client1.sdk"))
        master.withOwner { endpoint, credentials ->
            suspend fun sessions(): List<LocalSessionRecord> {
                val result = original.administration.readAdministration(credentials,
                    LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, checkNotNull(actors["client1"])))
                check(result is LocalAdministrationReadResult.Available) { "RUI current account administration unavailable: $result" }
                return checkNotNull(result.view.accountDetail).retainedSessions
            }
            val old = sessions().filter { it.deviceId == sdk.target.admission.deviceId && it.status == SessionStatus.ACTIVE }
            check(old.size == 1)
            exchange.putText("readmission.cut-requested", "pending-known-no-withdrawal-yet")
            exchange.await("readmission.client2.before-cut-current")
            val request = DomainId.random()
            check((endpoint as LocalMasterEndpoint).revokeDevice(credentials, request, sdk.target.admission.deviceId, Revision(0))
                is LocalCredentialAdministrationResult.Applied)
            fun revoked(rows: List<LocalSessionRecord>) = old.all { before -> rows.single { it.sessionId == before.sessionId }.status == SessionStatus.REVOKED }
            check(revoked(sessions()))
            exchange.putText("readmission.withdrawn", "actual-current-authority-device-rev1-old-protected-session-revoked")
            exchange.await("readmission.client2.withdrawal-current")
            exchange.await("readmission.client1.target-ready")
            val data = original.prepareDeviceReadmissionData(DomainId.random(), sdk.target.admission.deviceId, sdk,
                LocalDeviceReadmissionModeV1.REINSTATE_ORIGINAL).value("readmission DATA")
            check(data.retiredAdmission.revision == Revision(1) && data.admission.revision == Revision(2))
            val action = original.prepareDeviceReadmission(data).value("readmission preparation")
            exchange.put("readmission.challenge", action.challenge.copyWireBytes())
            val proved = original.proveDevicePairingTarget(action,
                LocalDevicePairingPossession.decode(exchange.await("readmission.possession"))).value("readmission possession")
            val approval = original.approveDevicePairing(proved, "head.one", "synthetic-head-pass-2026".toCharArray()).value("fresh readmission head")
            check(original.admitOriginalDevice(approval) is LocalCredentialAdministrationResult.Applied)
            check(revoked(sessions()) && sessions().none { it.deviceId == sdk.target.admission.deviceId && it.status == SessionStatus.ACTIVE })
            exchange.putText("readmission.admitted", "revision2-no-old-session-revival")
            exchange.put("readmission.transfer", LocalDevicePairingMasterTransfer.capture(approval).copyWireBytes())
            exchange.await("readmission.client1.current")
            val current = sessions()
            check(revoked(current) && current.count { it.deviceId == sdk.target.admission.deviceId && it.status == SessionStatus.ACTIVE } == 1)
            exchange.await("readmission.client2.admission-current")
            exchange.putText("readmission.master.verified", "old-protected-sessions-remain-revoked-one-fresh-session-current")
        }
    }
    private suspend fun pending(session: BranchUiSession, operation: OperationId): LocalRetailPhysicalProgress = withTimeout(90_000) {
        var result: LocalRetailPhysicalProgress? = null
        while (result == null) {
            val reply = session.retailPhysical.recoverSupplierCash(operation)
            check(reply !is LocalRetailPhysicalReply.Instruction)
            if (reply is LocalRetailPhysicalReply.Progress && reply.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) result = reply.value
            else delay(100)
        }
        result
    }
    private fun fingerprint(p: LocalRetailPhysicalProgress): String = listOf(p.operationId.value, p.state.name,
        p.recordingOperationId?.value, p.originalRecordingOperationId?.value, p.resolutionOperationId?.value,
        p.originalUnknown, p.reviewDisplay?.amount, p.subject.name, p.originalActorId?.value).joinToString("|")
    private fun <T> LocalCompanyAuthorityResult<T>.value(stage: String): T = when (this) {
        is LocalCompanyAuthorityResult.Value -> value
        is LocalCompanyAuthorityResult.Unavailable -> error("RUI $stage unavailable: $reason")
    }
}
