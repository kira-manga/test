package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.DesktopLocalBranchRuntime
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertIs

/** Self-authored native supporting case for the unchanged delegated reset contract. */
class NativeDelegatedCredentialResetSupportingTest {
    private val employee = DomainId.random()
    private val operator = DomainId.random()
    private val requestId = DomainId.random()
    private val query = LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, employee)

    private data class ResetOriginal(
        val command: LocalAdministrationCommand,
        val receipt: LocalAdministrationReceipt,
        val employeeEnrollment: EnrollmentOriginal,
        val operatorEnrollment: EnrollmentOriginal,
    )

    private data class EnrollmentOriginal(val actionId: DomainId, val requestId: DomainId)

    @Test
    fun delegatedResetRevokesOldCredentialsAndRecoversTheSameOriginalAfterReopen(): Unit = runBlocking {
        val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-native-delegated-reset-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        println("Native reset supporting evidence retained at $root for original ${requestId.value}")
        val master = LanGenuineProcessEndpoint.LanGenuineMaster(root)
        val original = try {
            master.installAndOpen()
            val service = master.service
            val endpoint = checkNotNull(service.client)
            val administration = checkNotNull(service.administration)
            val runtime = runtime(master.os, master.factory, service, LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT)
            try {
                val scope = master.coordinates.scope
                val device = master.coordinates.deviceId
                val employeeRequest = enroll(service, scope, device, employee, EMPLOYEE, OLD, emptyList())
                val delegated = PermissionGrant(Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                    scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, operator, setOf(employee))
                val operatorRequest = enroll(service, scope, device, operator, OPERATOR, ADMIN, listOf(delegated))
                for (enrollment in listOf(employeeRequest, operatorRequest)) {
                    check(runtime.acquireEmployeeIntentJournal(enrollment.requestId, NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE))
                }
                val operatorUi = signIn(runtime, OPERATOR, ADMIN)
                val staleEmployee = tokens(service, EMPLOYEE, OLD)
                val secondEmployee = tokens(service, EMPLOYEE, OLD)
                val currentOperator = tokens(service, OPERATOR, ADMIN)
                try {
                    val gateway = operatorUi.administration
                    val before = detail(gateway)
                    check(before.account.activeSessionCount == 2)
                    val command = LocalAdministrationCommand(requestId, LocalAdministrationAction.RESET_CREDENTIAL,
                        employee, before.account.accountRevision, expectedCredentialRevision = before.account.credentialRevision)
                    check(withPassword(NEW) { administration.administer(access(service, staleEmployee), command, it) } ==
                        LocalCredentialAdministrationResult.Denied)
                    val stale = command.copy(requestId = DomainId.random(), expectedRevision = Revision(0))
                    check(withPassword(NEW) { administration.administer(access(service, currentOperator), stale, it) } ==
                        LocalCredentialAdministrationResult.Denied)
                    check(administration.lookupAdministration(access(service, currentOperator), stale) == LocalAdministrationStatus.NotObserved)
                    check(detail(gateway).account == before.account)
                    val prepared = known(gateway.prepare(command))
                    check(prepared.command == command && prepared.phase == LocalAdministrationPhase.PREPARED)
                    // Simulate losing the caller's UI observation after the production gateway and Master settle.
                    val submitted = known(withPassword(NEW) { gateway.submit(requestId, it) })
                    check(submitted.command == command && submitted.phase == LocalAdministrationPhase.APPLIED)
                    val after = detail(gateway)
                    check(after.account.enabled && after.account.credentialRevision == before.account.credentialRevision.next() &&
                        after.account.accountRevision == before.account.accountRevision.next() && after.account.activeSessionCount == 0)
                    check(endpoint.current(access(service, staleEmployee)) == LocalSessionViewResult.Denied)
                    check(endpoint.current(access(service, secondEmployee)) == LocalSessionViewResult.Denied)
                    for (staleTokens in listOf(staleEmployee, secondEmployee)) {
                        check(endpoint.refresh(LocalGatewayCredentials(checkNotNull(service.localConnectionId), staleTokens.refresh))
                            is LocalAuthenticationResult.Denied)
                    }
                    check(operatorUi.current() is LocalSessionCheckResult.Current)
                    val recovered = known(gateway.lookup(requestId))
                    val original = checkNotNull(recovered.receipt)
                    check(recovered.command == command && recovered.phase == LocalAdministrationPhase.APPLIED &&
                        original.requestId == requestId && original.targetId == employee && original.originalOperatorId == operator &&
                        original.resultingAccountRevision == after.account.accountRevision)
                    val credentials = access(service, currentOperator)
                    check(withPassword(DIFFERENT) { administration.administer(credentials, command, it) } ==
                        LocalCredentialAdministrationResult.Denied)
                    check(administration.lookupAdministration(credentials, command.copy(expectedRevision = after.account.accountRevision)) ==
                        LocalAdministrationStatus.IdentityConflict)
                    check(assertIs<LocalAdministrationStatus.Applied>(administration.lookupAdministration(credentials, command)).receipt == original)
                    check(detail(gateway).account == after.account)
                    check(operatorUi.logout() == LocalSessionEndResult.REVOKED)
                    check(endpoint.logout(credentials) == LocalSignOutResult.Revoked)
                    ResetOriginal(command, original, employeeRequest, operatorRequest)
                } finally {
                    staleEmployee.destroy()
                    secondEmployee.destroy()
                    currentOperator.destroy()
                }
            } finally { withContext(NonCancellable) { runtime.close() } }
        } finally { withContext(NonCancellable) { master.close() } }

        val (factory, service) = openExisting(root)
        try {
            check(service.mode.value == LocalMasterLifecycleMode.OPERATIONAL) { "Reset original cold service mode: ${service.mode.value}" }
            val runtime = runtime(LanLinuxOriginalOs(root), factory, service, LocalOriginalClientJournalAction.REOPEN_EXISTING)
            try {
                for (enrollment in listOf(original.operatorEnrollment, original.employeeEnrollment)) {
                    val connection = value(service.originalLocalClient().recoverEmployeeEnrollmentConnection(enrollment.actionId))
                    check(connection.originalRequestId == enrollment.requestId)
                    check(runtime.acquireEmployeeIntentJournal(enrollment.requestId, NativeEmployeeClientJournalAction.REOPEN_EXISTING))
                }
                val admin = signIn(runtime, OPERATOR, ADMIN)
                val saved = checkNotNull(assertIs<LocalAdministrationPendingResult.Available>(admin.administration.pending()).operation)
                check(saved.command == original.command && saved.phase == LocalAdministrationPhase.APPLIED)
                check(known(admin.administration.lookup(requestId)).receipt == original.receipt)
                val target = detail(admin.administration).account
                check(target.enabled && target.credentialRevision == checkNotNull(original.command.expectedCredentialRevision).next() &&
                    target.activeSessionCount == 0)
                check(admin.logout() == LocalSessionEndResult.REVOKED)
                check(withPassword(OLD) { runtime.branchGateway.signIn(EMPLOYEE, it, true) } == SignInResult.Rejected(SignInFailure.DENIED))
                check(withPassword(DIFFERENT) { runtime.branchGateway.signIn(EMPLOYEE, it, true) } == SignInResult.Rejected(SignInFailure.DENIED))
                val newSession = signIn(runtime, EMPLOYEE, NEW)
                check(newSession.current() is LocalSessionCheckResult.Current)
                check(newSession.logout() == LocalSessionEndResult.REVOKED)
            } finally { withContext(NonCancellable) { runtime.close() } }
        } finally { withContext(NonCancellable) { check(service.quiesceAndClose()) } }
    }

    private suspend fun enroll(service: AndroidSelfOwnedMasterService, scope: BranchScope, device: DomainId, actor: DomainId,
        login: String, password: String, grants: List<PermissionGrant>): EnrollmentOriginal {
        val original = service.originalLocalClient()
        val request = DomainId.random()
        val policy = ActivatedLocalPolicy(scope, actor, Revision(0), grants, LocalSessionPolicy(2), ThrottlePolicy())
        val definition = LocalAccountProvisioning(actor, LocalLoginIdentifier(login), policy, LocalTokenPolicy(30 * 60_000L, 8 * 3_600_000L),
            setOf(device))
        val prepared = value(original.prepareEmployeeEnrollment(request, definition, true))
        val approval = withPassword(HEAD) { value(original.approveEmployeeEnrollment(prepared, "head.one", it)) }
        check(withPassword(password) { approval.provisionAccount(request, definition, it) } is LocalCredentialAdministrationResult.Applied)
        return EnrollmentOriginal(approval.originalActionId, request)
    }

    private suspend fun openExisting(root: Path): Pair<DesktopSelfOwnedMasterServiceFactory, AndroidSelfOwnedMasterService> {
        for (name in listOf("native-data", "software-keys", "sdk-identities")) check(Files.isDirectory(root.resolve(name), NOFOLLOW_LINKS))
        val os = LanLinuxOriginalOs(root)
        val owner = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val native = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE))
        val publications = value(native.context.readOriginalBusinessPublications())
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications)
        val service = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(owner.fromOriginalContext(native.context, registry.commands,
            registry.reads, UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports, registry.stockProjection,
            registry.historyProducer)).service
        return owner to service
    }

    private suspend fun runtime(os: LanLinuxOriginalOs, owner: DesktopSelfOwnedMasterServiceFactory,
        service: AndroidSelfOwnedMasterService, action: LocalOriginalClientJournalAction): DesktopLocalBranchRuntime =
        checkNotNull(DesktopLocalBranchRuntime.connectOriginal(owner.owner, service, action,
            DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, SelfOwnedNativeProfileV1.LIVE))))

    private suspend fun signIn(runtime: DesktopLocalBranchRuntime, login: String, password: String): BranchUiSession {
        val auth = withPassword(password) { runtime.branchGateway.signIn(login, it, true) }
        check(auth is SignInResult.Authenticated<*>) { "Native administration UI sign-in for synthetic $login: $auth" }
        return auth.session as BranchUiSession
    }

    private suspend fun tokens(service: AndroidSelfOwnedMasterService, login: String, password: String): LocalSessionTokens =
        assertIs<LocalAuthenticationResult.Authenticated>(withPassword(password) {
            checkNotNull(service.client).signIn(checkNotNull(service.localConnectionId), LocalLoginIdentifier(login), it)
        }).tokens

    private fun access(service: AndroidSelfOwnedMasterService, tokens: LocalSessionTokens) =
        LocalGatewayCredentials(checkNotNull(service.localConnectionId), tokens.access)

    private suspend fun detail(gateway: LocalAdministrationUiGateway): LocalAccountAdministrationDetail =
        checkNotNull(assertIs<LocalAdministrationReadResult.Available>(gateway.read(query)).view.accountDetail)

    private fun known(result: LocalAdministrationResult): LocalAdministrationPending =
        assertIs<LocalAdministrationResult.Known>(result).operation

    private fun <T> value(result: LocalCompanyAuthorityResult<T>): T = assertIs<LocalCompanyAuthorityResult.Value<T>>(result).value

    private suspend fun <T> withPassword(secret: String, call: suspend (CharArray) -> T): T {
        val password = secret.toCharArray()
        return try { call(password) } finally { password.fill('\u0000') }
    }

    private companion object {
        const val HEAD = "synthetic-head-pass-2026"
        const val ADMIN = "synthetic-reset-operator-2026"
        const val OLD = "synthetic-reset-original-2026"
        const val NEW = "synthetic-reset-successor-2026"
        const val DIFFERENT = "synthetic-reset-unapplied-2026"
        const val EMPLOYEE = "reset.employee"
        const val OPERATOR = "reset.operator"
    }
}
