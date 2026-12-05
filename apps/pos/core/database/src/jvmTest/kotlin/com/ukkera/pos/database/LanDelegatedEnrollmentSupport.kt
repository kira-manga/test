package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.EmployeeCreationJournalResult
import com.ukkera.pos.app.gateway.LocalClientCredentialJournal
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.LocalEmployeeCreationOriginalJournal
import com.ukkera.pos.app.gateway.StoredEmployeeCreationPhaseV1
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.io.OutputStream
import java.io.PrintStream
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.delay

/** Self-authored baseline over the same genuine protected Master, paired Client journals and
 * common UI gateway used by the ordinary process fixture. No supplied authority or fake backend. */
internal object LanDelegatedEnrollmentSupport {
    const val ENABLE_PROPERTY = "ukkera.lan.delegatedEnrollmentSupporting"
    const val LOSS_PROPERTY = "ukkera.lan.delegatedEnrollmentLoss"
    const val MAPPING_VERSION = "lan-delegated-enrollment-supporting-v1.0.0"
    private const val LOSS_MAPPING_VERSION = "lan-delegated-enrollment-loss-v1.0.0"
    fun lostReply() = java.lang.Boolean.getBoolean(LOSS_PROPERTY)
    fun mappingVersion() = if (lostReply()) LOSS_MAPPING_VERSION else MAPPING_VERSION
    private const val NEW_LOGIN = "employee.delegated"
    private const val NEW_PASSWORD = "synthetic-delegated-password-pos"
    private val sessions = LocalSessionPolicy(1)
    private val throttle = ThrottlePolicy()
    private val tokens = LocalTokenPolicy(30 * 60_000L, 8 * 3_600_000L)

    fun enabled() = java.lang.Boolean.getBoolean(ENABLE_PROPERTY)

    fun creator(base: LocalAccountProvisioning, recipient: DomainId): LocalAccountProvisioning {
        val scope = base.policy.scope
        val actor = base.actorId
        val transferable = PermissionGrant(Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM),
            scope, GrantEffect.ALLOW, ownerAccess = OwnerAccess.OWN_ONLY, namedSubjectId = actor,
            delegationCeiling = PermissionLimits())
        val administer = PermissionGrant(Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
            scope, GrantEffect.ALLOW, ownerAccess = OwnerAccess.ANY_OWNER, namedSubjectId = actor,
            targetIds = setOf(recipient))
        val catalogue = LocalEmployeeCreationConfigurationV1.capture(listOf(
            LocalEmployeeCreationAuthenticationProfileV1(sessions, throttle, tokens, null, recipient)))
        val policy = ActivatedLocalPolicy(scope, actor, base.policy.revision,
            base.policy.grants.filterNot { it.permission == transferable.permission } + listOf(transferable, administer),
            base.policy.sessionPolicy, base.policy.throttlePolicy, base.policy.approvalPolicy, catalogue)
        return LocalAccountProvisioning(actor, base.login, policy, base.tokenPolicy, base.admittedDeviceIds)
    }

    private suspend fun target(exchange: LanFixtureExchange) = DomainId(exchange.awaitText("employee.recipient"))
    private suspend fun original(exchange: LanFixtureExchange) =
        LocalDelegatedEmployeeCreationV1.decode(exchange.await("employee.canonical-original"))

    suspend fun create(exchange: LanFixtureExchange, session: BranchUiSession, scope: BranchScope, actor: DomainId,
        credentials: LocalClientCredentialJournal):
        LocalDelegatedEmployeeCreationV1 {
        val gateway = session.administration.employeeCreation
        check(gateway.configured) { "Delegated employee UI gateway not published" }
        val recipient = target(exchange)
        val request = LocalEmployeeCreationTargetV1(DomainId.random(), recipient)
        val outside = gateway.context(LocalEmployeeCreationTargetV1(DomainId.random(), DomainId.random()))
        check(outside == LocalEmployeeCreationContextResult.Unavailable(LocalServiceProblem.DENIED)) {
            "Out-of-scope discovery was not denied: $outside"
        }
        val response = gateway.context(request)
        check(response is LocalEmployeeCreationContextResult.Available) { "Authorized delegated discovery: $response" }
        val context = response.context
        val approved = listOf("client1", "client2").map { role ->
            LocalDevicePairingSdkIdentityV2.decode(exchange.await("$role.sdk")).target.admission.deviceId
        }.toSet() + LocalMasterSdkOriginal.decode(exchange.await("master.sdk")).let { sdk -> sdk.allocation.coordinates.deviceId }
        check(context.target == request && context.scope == scope && context.operatorId == actor &&
            context.policyRevision == Revision(0) && context.admittedDeviceIds == approved)
        val profile = context.authenticationChoices.copyProfiles().single()
        check(profile.namedRecipientId == recipient && profile.sessionPolicy == sessions && profile.throttlePolicy == throttle &&
            profile.tokenPolicy == tokens && profile.approvalPolicy == null)
        exchange.putText("employee.current-discovery", "exact-current-target-policy-and-native-admissions; outside-target-denied")

        fun draft(action: SecurityAction): LocalEmployeeCreationDraftV1 {
            val policy = ActivatedLocalPolicy(scope, recipient, Revision(0), listOf(
                PermissionGrant(Permission(action, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW,
                    ownerAccess = OwnerAccess.OWN_ONLY, namedSubjectId = recipient)), sessions, throttle, approvalPolicy = null)
            val definition = LocalAccountProvisioning(recipient, LocalLoginIdentifier(NEW_LOGIN), policy, tokens, approved)
            return LocalEmployeeCreationDraftV1(request.requestId, definition, credentialWasProvided = true)
        }
        val refused = gateway.capture(draft(SecurityAction.CATALOG_READ))
        check(refused is LocalEmployeeCreationDefinitionResult.Refused &&
            refused.review.reason == LocalEmployeeCreationInputFailureV1.GRANT_DELEGATION)
        val requested = draft(SecurityAction.CASH_READ)
        val captured = gateway.capture(requested)
        check(captured is LocalEmployeeCreationDefinitionResult.Captured) { "Capture exact delegated original: $captured" }
        val original = captured.original
        check(requested.matchesRequested(original) && original.operatorId == actor)
        exchange.put("employee.canonical-original", original.copyWireBytes())
        val prepared = gateway.prepare(original)
        check(prepared is LocalEmployeeCreationControlResult.Retained && prepared.operation.phase == LocalEmployeeCreationPhase.PREPARED) {
            "Prepare exact creator journal: $prepared"
        }
        checkSame(original, prepared.operation.original)
        exchange.putText("employee.creator-prepared", "actual-encrypted-creator-device-journal-prepared")
        if (lostReply()) exchange.await("employee.loss.armed")
        val password = NEW_PASSWORD.toCharArray()
        val result = gateway.submit(original, password)
        check(password.all { it == '\u0000' })
        if (lostReply()) {
            exchange.await("renewal.proxy.dropped")
            check(result is LocalEmployeeCreationSubmissionResult.Unresolved && result.requestId == original.requestId &&
                result.problem in setOf(LocalServiceProblem.SESSION_ENDED, LocalServiceProblem.UNAVAILABLE,
                    LocalServiceProblem.STORAGE_UNCERTAIN)) { "Transport cut did not yield an unresolved original: $result" }
            session.close()
            check(!session.isCurrent())
            val blocked = gateway.lookup(original)
            check(blocked is LocalEmployeeCreationRecoveryResult.Unresolved && blocked.requestId == original.requestId &&
                blocked.problem == LocalServiceProblem.SESSION_ENDED)
            val journal = LocalEmployeeCreationOriginalJournal(credentials,
                LocalClientIdentity(scope, actor, credentials.owner.deviceId))
            val held = journal.retained()
            check(held is EmployeeCreationJournalResult.Retained &&
                held.entry.phase == StoredEmployeeCreationPhaseV1.DISPATCHED && !held.entry.stopRequested)
            checkSame(original, held.entry.original)
            exchange.putText("employee.loss.partially-closed", "old-ui-denied; open-paired-journal-holds-dispatched-original")
            return original
        }
        check(result is LocalEmployeeCreationSubmissionResult.Inserted) { "First delegated native submission: $result" }
        checkApplied(original, result.operation)
        val otherPassword = "synthetic-should-not-be-installed".toCharArray()
        val repeated = gateway.submit(original, otherPassword)
        check(otherPassword.all { it == '\u0000' })
        check(repeated is LocalEmployeeCreationSubmissionResult.Existing)
        checkApplied(original, repeated.operation)
        check(repeated.operation.receipt == result.operation.receipt)
        exchange.putText("employee.creator-applied", "actual-created-original-recorded-after-one-submit; exact-retry-existing")
        return original
    }

    suspend fun verifyReopened(exchange: LanFixtureExchange, session: BranchUiSession,
        original: LocalDelegatedEmployeeCreationV1) {
        check(session.isCurrent() && session.current() is LocalSessionCheckResult.Current)
        val gateway = session.administration.employeeCreation
        val pending = gateway.pending()
        check(pending is LocalEmployeeCreationPendingResult.Available) { "Reopened creator journal unavailable: $pending" }
        checkApplied(original, checkNotNull(pending.operation))
        val result = gateway.lookup(original)
        check(result is LocalEmployeeCreationRecoveryResult.Known) { "Exact original lookup after paired journal reopen: $result" }
        checkApplied(original, result.operation)
        if (lostReply()) {
            val unusedPassword = "synthetic-should-not-be-installed".toCharArray()
            val duplicate = gateway.submit(original, unusedPassword)
            check(unusedPassword.all { it == '\u0000' })
            check(duplicate is LocalEmployeeCreationSubmissionResult.Existing)
            checkApplied(original, duplicate.operation)
            exchange.putText("employee.loss.exact-retry", "recovered-original-retry-returns-existing-without-redispatch")
        }
        exchange.putText("employee.creator-reopened", "exact-existing-only-paired-journal-and-protected-original-recovered")
    }

    suspend fun verifyForeign(exchange: LanFixtureExchange, session: BranchUiSession) {
        exchange.await(if (lostReply()) "employee.creator-reopened" else "employee.creator-applied")
        val original = original(exchange)
        check(session.isCurrent() && session.current() is LocalSessionCheckResult.Current)
        val result = session.administration.employeeCreation.lookup(original)
        check(result is LocalEmployeeCreationRecoveryResult.Unresolved && result.requestId == original.requestId &&
            result.problem in setOf(LocalServiceProblem.INVALID_INPUT, LocalServiceProblem.DENIED)) {
            "Another current actor accessed the exact creator's original"
        }
        exchange.putText("employee.foreign-denied", "other-current-actor-cannot-adopt-creator-original")
    }

    suspend fun verifyMaster(exchange: LanFixtureExchange, master: LanGenuineProcessEndpoint.LanGenuineMaster,
        actors: Map<String, DomainId>) {
        if (lostReply()) cutCreationReply(exchange, master)
        exchange.await("employee.creator-reopened")
        exchange.await("employee.foreign-denied")
        val recipient = target(exchange)
        master.withOwner { _, credentials ->
            val admin = master.service.originalLocalClient().administration
            val directory = admin.readAdministration(credentials, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS))
            check(directory is LocalAdministrationReadResult.Available) { "Protected Master directory unavailable: $directory" }
            val expected = actors.values.toSet() + setOf(master.coordinates.firstActorId, recipient)
            check(directory.view.accounts.size == expected.size && directory.view.accounts.map { it.actorId }.toSet() == expected)
            val detail = admin.readAdministration(credentials, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, recipient))
            check(detail is LocalAdministrationReadResult.Available)
            val account = checkNotNull(detail.view.accountDetail)
            check(account.account.actorId == recipient && account.account.login.value == NEW_LOGIN &&
                account.account.enabled && account.account.credentialPresent && account.account.credentialRevision == Revision(0) &&
                account.retainedSessions.isEmpty() && account.policy.grants.single().permission ==
                Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM))
        }
        exchange.putText("employee.master-verified", "exactly-one-new-employee-with-delegated-policy-and-original-credential-generation")
    }

    private suspend fun cutCreationReply(exchange: LanFixtureExchange, master: LanGenuineProcessEndpoint.LanGenuineMaster) {
        exchange.await("employee.creator-prepared")
        val recipient = target(exchange)
        master.withOwner { _, credentials ->
            val admin = master.service.originalLocalClient().administration
            suspend fun added(): Boolean {
                val result = admin.readAdministration(credentials, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS))
                check(result is LocalAdministrationReadResult.Available)
                return result.view.accounts.any { it.actorId == recipient }
            }
            check(!added())
            val originalError = System.err
            val entered = CompletableDeferred<Unit>()
            val resumed = CompletableDeferred<Boolean>()
            val release = CountDownLatch(1)
            val pending = AtomicBoolean(true)
            val observer = object : PrintStream(OutputStream.nullOutputStream(), true) {
                override fun println(message: String?) {
                    originalError.println(message)
                    if (message == null || !message.contains("LAN RPC read timing:") ||
                        !message.contains("phase=AUTHENTICATE; stage=PUBLICATION;") ||
                        !message.endsWith("final=true") || Thread.currentThread().stackTrace.none {
                            it.className == "com.ukkera.pos.rpc.LocalRpcMasterSessionIngress" &&
                                it.methodName.startsWith("authenticateOwned")
                        } || !pending.compareAndSet(true, false)) return
                    // This real SDK callback has retained its scoped result and released the
                    // ingress lock. Pause before the handler can execute, for the TCP hold only.
                    entered.complete(Unit)
                    resumed.complete(release.await(3, TimeUnit.SECONDS))
                }
                override fun write(bytes: ByteArray, offset: Int, length: Int) = originalError.write(bytes, offset, length)
                override fun write(value: Int) = originalError.write(value)
                override fun flush() = originalError.flush()
            }
            System.setErr(observer)
            try {
                exchange.putText("employee.loss.armed", "one-real-submit-of-the-prepared-original")
                withTimeout(15_000L) { entered.await() }
                exchange.putText("renewal.proxy.hold", "hold-downstream-before-creation-handler")
                withTimeout(2_000L) { exchange.await("renewal.proxy.held") }
            } finally {
                release.countDown()
                System.setErr(originalError)
            }
            check(withTimeout(3_000L) { resumed.await() })
            withTimeout(20_000L) { while (!added()) delay(100) }
            exchange.putText("employee.loss.master-added", "current-directory-observed-new-account-before-reply-drop")
            exchange.putText("renewal.proxy.drop", "actual-creation-observed-drop-before-forwarding")
            exchange.await("renewal.proxy.dropped")
        }
    }

    /** Separate fresh JVM, after the live fixture and all its native owners have closed. */
    @JvmStatic fun main(args: Array<String>): Unit = runBlocking {
        require(args.size == 1)
        val root = Path.of(args.single()).toRealPath()
        val exchange = LanFixtureExchange(root.resolve("exchange"))
        for (role in listOf("master", "client1", "client2")) check(exchange.awaitText("$role.closed") == "confirmed")
        check(exchange.read("employee.master-verified") != null)
        val original = original(exchange)
        val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
        val opened = DesktopSelfOwnedInstallationOwner.open(master.os, SelfOwnedNativeProfileV1.LIVE)
        check(opened is SelfOwnedNativeOpenResult.Opened) { "Existing original Master refused delegated history: $opened" }
        val publications = opened.context.readOriginalBusinessPublications()
        check(publications is LocalCompanyAuthorityResult.Value)
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.value.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications.value)
        val composed = master.factory.fromOriginalContext(opened.context, registry.commands, registry.reads,
            UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer)
        check(composed is AndroidSelfOwnedMasterOpenResult.Opened) { "Existing delegated Master composition: $composed" }
        val service = composed.service
        try {
            check(service.mode.value == LocalMasterLifecycleMode.OPERATIONAL) { "Delegated original cold mode: ${service.mode.value}" }
            val endpoint = checkNotNull(service.client)
            val connection = checkNotNull(service.localConnectionId)
            val admin = service.originalLocalClient().administration
            withEmployee(endpoint, connection, "cashier.a", "synthetic-cashier-pass-2026") { credentials, view ->
                check(view.actorId == original.operatorId)
                val lookup = admin.lookupEmployeeCreation(credentials, original)
                check(lookup is LocalEmployeeCreationStatusV1.Applied && lookup.receipt == receipt(original)) {
                    "Exact protected creation original unavailable after Master reopen: $lookup"
                }
            }
            withEmployee(endpoint, connection, NEW_LOGIN, NEW_PASSWORD) { credentials, view ->
                check(view.actorId == original.actorId && view.policy.grants.single().permission ==
                    Permission(SecurityAction.CASH_READ, PermissionVerb.PERFORM))
                val cash = endpoint.read(credentials, LocalCashReadCodec.request(LocalCashQueryV1.OwnCash))
                check(cash is ReadReply.Data && LocalCashReadCodec.decode(cash.payload) == LocalCashReadResultV1.NotConfigured(original.actorId))
            }
        } finally { withContext(NonCancellable) { check(service.quiesceAndClose()) } }
        exchange.putText("employee.cold-verified", "fresh-original-master-operational; exact-applied-original; created-employee-current-own-permission; confirmed-close")
    }

    private suspend fun withEmployee(endpoint: LocalMasterClient, connection: DomainId, login: String, password: String,
        work: suspend (LocalGatewayCredentials, LocalSessionView) -> Unit) {
        val secret = password.toCharArray()
        val reply = try { endpoint.signIn(connection, LocalLoginIdentifier(login), secret, true) } finally { secret.fill('\u0000') }
        check(reply is LocalAuthenticationResult.Authenticated) { "Existing employee login unavailable: $reply" }
        val tokens = reply.tokens
        val credentials = LocalGatewayCredentials(connection, tokens.access)
        try { work(credentials, tokens.view) }
        finally { try { check(endpoint.logout(credentials) == LocalSignOutResult.Revoked) } finally { tokens.destroy() } }
    }

    private fun checkSame(expected: LocalDelegatedEmployeeCreationV1, actual: LocalDelegatedEmployeeCreationV1) =
        check(expected.copyWireBytes().contentEquals(actual.copyWireBytes()))

    private fun receipt(original: LocalDelegatedEmployeeCreationV1) = LocalEmployeeCreationReceiptV1(original.scope,
        original.requestId, original.operatorId, original.actorId, original.contentDigest)

    private fun checkApplied(original: LocalDelegatedEmployeeCreationV1, operation: LocalEmployeeCreationPending) {
        checkSame(original, operation.original)
        check(operation.phase == LocalEmployeeCreationPhase.APPLIED && operation.receipt == receipt(original))
    }
}
