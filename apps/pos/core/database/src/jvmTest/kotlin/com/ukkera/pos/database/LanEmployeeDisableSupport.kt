package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.rpc.LocalOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalRpcRemoteAuthenticationService
import com.ukkera.pos.rpc.LocalRpcRemoteDirectoryClient
import com.ukkera.pos.sales.SalesSnapshotBinding
import com.ukkera.pos.sales.SalesSnapshotCodec
import com.ukkera.pos.sales.SalesSnapshotKind
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.rpc.RpcEndpoint
import dev.p2pkit.rpc.RpcFailure
import dev.p2pkit.rpc.RpcFailureKind
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.test.assertIs
import kotlin.time.Clock

/** Self-authored supporting case: one real native disable and the isolated existing LAN transport. */
internal object LanEmployeeDisableSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.employeeDisableSupporting"
    const val MAPPING_VERSION = "lan-employee-disable-supporting-v1.0.0"
    const val RESET_PROPERTY = "ukkera.lan.pairedCredentialResetSupporting"
    const val RESET_MAPPING_VERSION = "lan-paired-credential-reset-supporting-v1.0.0"
    private const val REPLACEMENT_PASSWORD = "synthetic-paired-reset-successor-2026"
    val clientActions = setOf(SecurityAction.CASH_OPEN, SecurityAction.CASH_MOVE, SecurityAction.OPERATION_RESULT_RECOVERY)
    private val ownCash = LocalCashReadCodec.request(LocalCashQueryV1.OwnCash)
    private val countedFloat = Money(Currency.EGP, 100_000)

    fun enabled(): Boolean = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)
    fun resetEnabled(): Boolean = java.lang.Boolean.getBoolean(RESET_PROPERTY)
    fun accountCutEnabled(): Boolean = enabled() || resetEnabled()

    suspend fun runMaster(master: LanGenuineProcessEndpoint.LanGenuineMaster, exchange: LanFixtureExchange,
        actors: Map<String, DomainId>) {
        val target = actors.getValue("client1")
        val drawer = DomainId.random()
        master.withOwner { endpoint, credentials ->
            master.cash(endpoint, credentials, LocalCashRequestV1.ConfigureCustodian(target))
            master.cash(endpoint, credentials, LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic disable drawer", Currency.EGP))
        }
        exchange.putText("disable.drawer", drawer.value)
        exchange.await("disable.client1.opening-known")
        exchange.await("disable.client2.before")
        val administration = checkNotNull(master.service.administration)
        master.withOwner { _, credentials ->
            val reset = resetEnabled()
            val query = LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, target)
            val before = checkNotNull(assertIs<LocalAdministrationReadResult.Available>(
                administration.readAdministration(credentials, query)).view.accountDetail).account
            check(before.enabled && before.activeSessionCount == 1)
            val action = if (reset) LocalAdministrationAction.RESET_CREDENTIAL else LocalAdministrationAction.DISABLE_ACCOUNT
            val command = LocalAdministrationCommand(DomainId.random(), action, target, before.accountRevision,
                expectedCredentialRevision = before.credentialRevision.takeIf { reset })
            val replacement = if (reset) REPLACEMENT_PASSWORD.toCharArray() else null
            val result = try { assertIs<LocalCredentialAdministrationResult.Applied>(
                administration.administer(credentials, command, replacement)) } finally { replacement?.fill('\u0000') }
            check(result.eventId == command.requestId)
            val receipt = assertIs<LocalAdministrationStatus.Applied>(administration.lookupAdministration(credentials, command)).receipt
            check(receipt.targetId == target && receipt.resultingAccountRevision == before.accountRevision.next())
            val after = checkNotNull(assertIs<LocalAdministrationReadResult.Available>(
                administration.readAdministration(credentials, query)).view.accountDetail).account
            val credentialRevision = if (reset) before.credentialRevision.next() else before.credentialRevision
            check(after.enabled == reset && after.activeSessionCount == 0 && after.accountRevision == before.accountRevision.next() &&
                after.credentialRevision == credentialRevision)
            if (reset) exchange.putText("reset.original-receipt",
                "${before.accountRevision.value}/${before.credentialRevision.value}/${receipt.requestDigest.value}")
            exchange.putText("disable.original-event", result.eventId.value)
        }
        exchange.putText("disable.applied", "original-authorization-and-native-settlement-observed")
        exchange.await("disable.client1.reconnected-denied")
        exchange.await("disable.client2.unchanged")
    }

    suspend fun runClient(role: String, exchange: LanFixtureExchange, owner: LocalOriginalRpcClientOwner,
        auth: LocalRpcRemoteAuthenticationService, directory: LocalRpcRemoteDirectoryClient,
        tokens: LocalSessionTokens, endpoint: RpcEndpoint, password: () -> CharArray) {
        val credentials = LocalGatewayCredentials(auth.connectionId, tokens.access)
        if (role == "client2") {
            check(assertIs<LocalSessionViewResult.Current>(auth.current(credentials)).view.sessionId == tokens.view.sessionId)
            exchange.putText("disable.client2.before", "second-current-scoped-session")
            exchange.await("disable.client1.reconnected-denied")
            val unchanged = assertIs<LocalSessionViewResult.Current>(auth.current(credentials)).view
            check(unchanged.sessionId == tokens.view.sessionId && unchanged.actorId == tokens.view.actorId)
            val reply = assertIs<ReadReply.Data>(directory.read(credentials, ownCash))
            val view = assertIs<LocalCashReadResultV1.NotConfigured>(LocalCashReadCodec.decode(reply.payload))
            check(view.custodianId == tokens.view.actorId && auth.logout(credentials) == LocalSignOutResult.Revoked)
            exchange.putText("disable.client2.unchanged", "same-second-session-and-authorized-tcp-read-after-cut")
            return
        }
        check(role == "client1")
        val drawer = DomainId(exchange.awaitText("disable.drawer"))
        val sessionId = DomainId.random()
        val opening = cash(LocalCashRequestV1.Open(sessionId, drawer, Revision(0), Revision(0), BusinessDate(LocalDate(2026, 11, 19)),
            DomainId.random(), countedFloat, evidence()))
        val pending = cash(LocalCashRequestV1.NonSale(sessionId, Revision(0), DomainId.random(), NonSaleCashKind.NON_SALE_PAY_IN,
            Money(Currency.EGP, 11_400), evidence(), "Synthetic disable cut"))
        exchange.put("disable.opening-input", opening.payload.copyBytes())
        exchange.put("disable.pending-input", pending.payload.copyBytes())
        exchange.putText("disable.opening-operation", opening.operationId.value)
        exchange.putText("disable.pending-operation", pending.operationId.value)
        exchange.putText("disable.cash-session", sessionId.value)
        val result = assertIs<MutationReply.Recorded>(directory.executeAccepting(credentials, opening) {
            check(it.committed && it.operationId == opening.operationId && it.originalActorId == tokens.view.actorId)
            exchange.put("disable.opening-result", it.result.copyBytes())
        })
        check(result.committed && !result.replayed && result.originalActorId == tokens.view.actorId && result.operationId == opening.operationId)
        val digest = semanticDigest(tokens.view.scope, tokens.view.actorId, opening.command, LocalCashCommandCodec.normalize(opening.payload))
        val identity = OperationIdentity(tokens.view.scope.branchId, opening.operationId, tokens.view.actorId, opening.command.version, digest.value)
        val saved = checkNotNull(exchange.read("disable.opening-result"))
        val original = assertIs<LookupReply.Found>(directory.lookupAccepting(credentials, identity) {
            check(it.sequence == result.sequence && it.result.copyBytes().contentEquals(saved))
        }).result
        check(original.sequence == result.sequence && original.result == result.result)
        exchange.putText("disable.opening-receipt", "${result.sequence.value}/${sha256(result.result.copyBytes()).value}/${digest.value}")
        exchange.putText("disable.client1.opening-known", "actual-protected-tcp-commit-and-exact-original-lookup")

        // No Client notification/control subscription was installed. Exercise the exact old credentials.
        exchange.await("disable.applied")
        check(auth.current(credentials) !is LocalSessionViewResult.Current)
        val renewal = auth.refresh(LocalGatewayCredentials(auth.connectionId, tokens.refresh))
        if (renewal is LocalAuthenticationResult.Authenticated) {
            renewal.tokens.destroy()
            error("Disabled employee renewed the old session")
        }
        deniedByCurrentCut { check((directory.read(credentials, ownCash) as? ReadReply.Unavailable)?.reason == ReadFailure.AUTHORIZATION_DENIED) }
        deniedByCurrentCut { check((directory.lookupAccepting(credentials, identity) {
            error("Disabled employee received a private original")
        } as? LookupReply.Deferred)?.reason ==
            DeferredReason.AUTHORIZATION_DENIED) }
        deniedByCurrentCut { check((directory.execute(credentials, pending) as? MutationReply.Deferred)?.reason ==
            DeferredReason.AUTHORIZATION_DENIED) }
        exchange.putText("disable.client1.stale-refused", "no-current-session-refresh-read-result-or-later-business-effect")

        val sdk = checkNotNull(owner.original.value).identity
        val originalSdk = owner.recoverTransport()
        check(originalSdk.appId == sdk.appId && originalSdk.peerId == sdk.peerId && originalSdk.fingerprint == sdk.fingerprint)
        check(!auth.isCurrent() && !directory.isCurrent())
        owner.connect(endpoint)
        val fresh = owner.authenticationService()
        check(fresh !== auth && fresh.connectionId != auth.connectionId)
        val secret = password()
        val login = try { fresh.signIn(fresh.connectionId, tokens.view.login, secret, true) } finally { secret.fill('\u0000') }
        check(login == LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED)) {
            "Old employee credential after the native account cut: $login"
        }
        if (resetEnabled()) {
            val replacement = REPLACEMENT_PASSWORD.toCharArray()
            val signed = try { assertIs<LocalAuthenticationResult.Authenticated>(
                fresh.signIn(fresh.connectionId, tokens.view.login, replacement, true)) } finally { replacement.fill('\u0000') }
            try {
                val next = signed.tokens.view
                val access = LocalGatewayCredentials(fresh.connectionId, signed.tokens.access)
                check(next.actorId == tokens.view.actorId && next.deviceId == tokens.view.deviceId &&
                    next.sessionId != tokens.view.sessionId && next.generation.value > tokens.view.generation.value)
                check(assertIs<LocalSessionViewResult.Current>(fresh.current(access)).view.sessionId == next.sessionId)
                val after = owner.directoryClient(LocalMasterRpcWorkflowProfile.LAN_BUSINESS)
                val recovered = assertIs<LookupReply.Found>(after.lookupAccepting(access, identity) {
                    check(it.sequence == result.sequence && it.result.copyBytes().contentEquals(saved))
                }).result
                check(recovered.operationId == opening.operationId && recovered.originalActorId == tokens.view.actorId)
                check(fresh.logout(access) == LocalSignOutResult.Revoked)
                exchange.putText("reset.client1.new-recovered", "replacement-login-same-device-and-actor-exact-original-lookup")
            } finally { signed.tokens.destroy() }
        }
        exchange.putText("disable.client1.reconnected-denied",
            "same-paired-sdk-identity-new-connection-old-employee-login-refused")
    }

    private suspend fun deniedByCurrentCut(block: suspend () -> Unit) {
        try { block() }
        catch (failure: RpcFailure) {
            check(failure.kind == RpcFailureKind.Unauthorized) { "Unexpected stale request transport result: ${failure.kind}" }
        }
    }

    private fun cash(request: LocalCashRequestV1) =
        MutationRequest(OperationId.random(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(request))

    private fun evidence() = LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now()))

    @JvmStatic
    fun main(args: Array<String>): Unit = runBlocking {
        val root = Path.of(args.single()).toRealPath()
        val exchange = LanFixtureExchange(root.resolve("exchange"))
        val masterRoot = root.resolve("master")
        for (name in listOf("native-data", "software-keys", "sdk-identities"))
            check(Files.isDirectory(masterRoot.resolve(name), NOFOLLOW_LINKS))
        val os = LanLinuxOriginalOs(masterRoot)
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val native = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE))
        val coordinates = native.context.materialAtOpen.coordinates
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            native.context.readOriginalBusinessPublications()).value
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications)
        val service = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factory.fromOriginalContext(native.context, registry.commands,
            registry.reads, UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer)).service
        try {
            check(service.mode.value == LocalMasterLifecycleMode.OPERATIONAL)
            val endpoint = checkNotNull(service.client)
            val connection = checkNotNull(service.localConnectionId)
            val password = LanGenuineProcessEndpoint.OWNER_PASSWORD.toCharArray()
            val auth = try { assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(connection, LocalLoginIdentifier("owner.one"), password)) }
            finally { password.fill('\u0000') }
            val credentials = LocalGatewayCredentials(connection, auth.tokens.access)
            try {
                val target = DomainId(exchange.awaitText("client1.actor"))
                val query = LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, target)
                val administration = checkNotNull(service.administration)
                val account = checkNotNull(assertIs<LocalAdministrationReadResult.Available>(
                    administration.readAdministration(credentials, query)).view.accountDetail).account
                val reset = resetEnabled()
                check(account.actorId == target && account.enabled == reset && account.activeSessionCount == 0)
                if (reset) {
                    val before = exchange.awaitText("reset.original-receipt").split('/')
                    val command = LocalAdministrationCommand(DomainId(exchange.awaitText("disable.original-event")),
                        LocalAdministrationAction.RESET_CREDENTIAL, target, Revision(before[0].toLong()),
                        expectedCredentialRevision = Revision(before[1].toLong()))
                    val receipt = assertIs<LocalAdministrationStatus.Applied>(
                        administration.lookupAdministration(credentials, command)).receipt
                    check(account.credentialRevision == checkNotNull(command.expectedCredentialRevision).next() &&
                        receipt.requestId == command.requestId && receipt.originalOperatorId == coordinates.firstActorId &&
                        receipt.resultingAccountRevision == command.expectedRevision.next() && receipt.requestDigest.value == before[2])
                }
                check(endpoint.logout(credentials) == LocalSignOutResult.Revoked)
            } finally { auth.tokens.destroy() }
        } finally { withContext(NonCancellable) { check(service.quiesceAndClose()) } }
        verifyLedger(masterRoot, exchange, coordinates.scope)
        if (resetEnabled()) exchange.putText("reset.cold-verified",
            "existing-only-master-exact-reset-receipt-one-opening-zero-later-effects-confirmed-close")
        else exchange.putText("disable.cold-verified", "existing-only-master-disabled-employee-one-original-zero-later-effects-confirmed-close")
    }

    private suspend fun verifyLedger(masterRoot: Path, exchange: LanFixtureExchange, scope: BranchScope) {
        val db = Files.walk(masterRoot).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList().single() }
        val actor = DomainId(exchange.awaitText("client1.actor"))
        val cashId = DomainId(exchange.awaitText("disable.cash-session"))
        val opening = exchange.awaitText("disable.opening-operation")
        val pending = exchange.awaitText("disable.pending-operation")
        val disable = exchange.awaitText("disable.original-event")
        val receipt = exchange.awaitText("disable.opening-receipt").split('/')
        BundledSQLiteDriver().open(db.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("SELECT count(*) FROM protected_local_auth_event WHERE scope=? AND eventId=?").use {
                it.bindText(1, scope.storageKey()); it.bindText(2, disable)
                check(it.step() && it.getLong(0) == 1L && !it.step())
            }
            raw.prepare("SELECT actorId,sequence,resultHash,digest FROM operation_result WHERE scope=? AND operationId=?").use {
                it.bindText(1, scope.storageKey()); it.bindText(2, opening)
                check(it.step() && it.getText(0) == actor.value && it.getLong(1).toString() == receipt[0] &&
                    it.getText(2) == receipt[1] && it.getText(3) == receipt[2] && !it.step())
            }
            for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
                raw.prepare("SELECT count(*) FROM $table WHERE scope=? AND operationId=?").use { statement ->
                    for ((operation, count) in listOf(opening to 1L, pending to 0L)) {
                        statement.bindText(1, scope.storageKey()); statement.bindText(2, operation)
                        check(statement.step() && statement.getLong(0) == count && !statement.step())
                        statement.reset()
                    }
                }
            }
            raw.prepare("SELECT revision,payload,payloadHash FROM aggregate_state WHERE scope=? AND kind=? AND id=?").use {
                it.bindText(1, scope.storageKey()); it.bindText(2, CashNonSaleStoreProfile.SESSION_KIND); it.bindText(3, cashId.value)
                check(it.step()); val revision = Revision(it.getLong(0)); val bytes = it.getBlob(1)
                check(sha256(bytes).value == it.getText(2) && !it.step())
                val session = SalesSnapshotCodec.decodeCashSession(bytes.decodeToString(), SalesSnapshotBinding(
                    SalesSnapshotKind.CASH_SESSION, scope, cashId, SalesStorageRevision.toDomain(revision)))
                check(session.custodianId == actor && session.revision == Revision(0) && session.expectedCash == countedFloat &&
                    session.opening.amount == countedFloat && session.cashLedgerRevision == Revision(0))
            }
        }
    }
}
