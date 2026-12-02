package com.ukkera.pos.database

import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.time.Clock

/** Self-authored native Master supporting case. See exact-action-approval-native-supporting-v1.json. */
class ExactActionApprovalNativeSupportingTest {
    private val requester = DomainId.random()
    private val manager = DomainId.random()
    private val drawer = DomainId.random()
    private val cashId = DomainId.random()
    private val originalOperation = OperationId.random()

    private fun money(minor: Long) = Money(Currency.EGP, minor)
    private fun evidence() = LocalCashEvidenceV1(DomainId.random(), UtcInstant(Clock.System.now()))
    private fun payIn(revision: Long, amount: Long = 11_400) = LocalCashRequestV1.NonSale(cashId, Revision(revision),
        DomainId.random(), NonSaleCashKind.NON_SALE_PAY_IN, money(amount), evidence(), "Synthetic authorized pay-in")
    private fun cash(body: LocalCashRequestV1, operation: OperationId = OperationId.random(), approval: DomainId? = null) =
        MutationRequest(operation, LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(body), approval)

    @Test
    fun exactBoundApprovalUsesPersonalAuthenticationAndCurrentPolicy(): Unit = runBlocking {
        val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-exact-action-approval-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        println("Native approval supporting evidence retained at $root")
        val master = LanGenuineProcessEndpoint.LanGenuineMaster(root)
        try {
            master.installAndOpen()
            val scope = master.coordinates.scope
            val original = master.service.originalLocalClient()
            val endpoint = checkNotNull(master.service.client)
            val approvals = checkNotNull(master.service.approvals)
            val connection = checkNotNull(master.service.localConnectionId)
            val requesterGrants = listOf(
                grant(scope, requester, SecurityAction.CASH_OPEN, PermissionVerb.PERFORM, drawer, 100_000),
                grant(scope, requester, SecurityAction.CASH_READ, PermissionVerb.PERFORM, cashId),
                grant(scope, requester, SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM,
                    DomainId(originalOperation.value)),
                grant(scope, requester, SecurityAction.CASH_MOVE, PermissionVerb.REQUEST, cashId, 20_000),
                grant(scope, requester, SecurityAction.CASH_MOVE, PermissionVerb.APPROVE, cashId, 12_000))
            val approverGrant = grant(scope, manager, SecurityAction.CASH_MOVE, PermissionVerb.APPROVE, cashId, 12_000,
                OwnerAccess.ANY_OWNER)
            val noSelf = LocalApprovalPolicy(300_000, emptySet())
            fun policy(actor: DomainId, revision: Long, grants: List<PermissionGrant>, approval: LocalApprovalPolicy) =
                ActivatedLocalPolicy(scope, actor, Revision(revision), grants, LocalSessionPolicy(1), ThrottlePolicy(), approval)
            enroll(original, master.coordinates.deviceId, "requester.one", REQUESTER_SECRET,
                policy(requester, 0, requesterGrants, noSelf))
            enroll(original, master.coordinates.deviceId, "manager.one", MANAGER_SECRET,
                policy(manager, 0, listOf(approverGrant), noSelf))
            master.withOwner { client, credentials ->
                master.cash(client, credentials, LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic approval drawer", Currency.EGP))
                master.cash(client, credentials, LocalCashRequestV1.ConfigureCustodian(requester))
            }

            suspend fun balance(credentials: LocalGatewayCredentials): Money {
                val reply = endpoint.read(credentials, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashId)))
                check(reply is ReadReply.Data)
                val view = LocalCashReadCodec.decode(reply.payload) as LocalCashReadResultV1.Session
                return view.session.expectedCash
            }
            withRequester(endpoint, connection) { credentials ->
                master.cash(endpoint, credentials, LocalCashRequestV1.Open(cashId, drawer, Revision(0), Revision(0),
                    BusinessDate(LocalDate(2026, 11, 19)), DomainId.random(), money(100_000), evidence()))
                val body = payIn(0)
                val request = cash(body, originalOperation)
                val preview = preview(approvals, credentials, request)
                val digest = semanticDigest(scope, requester, request.command, request.payload)
                check(preview.requestorId == requester && preview.requestorPolicyRevision == Revision(0) &&
                    preview.requirement.scope == scope && preview.requirement.owner == OwnerConstraint.OwnerPrivate(requester) &&
                    preview.requirement.limitUse == LimitUse.Monetary(money(11_400)) &&
                    preview.requirement.permission == Permission(SecurityAction.CASH_MOVE, PermissionVerb.PERFORM) &&
                    preview.requirement.binding == ActionBinding(cashId, Revision(0), digest, request.operationId, "cash.non_sale.pay_in"))

                suspend fun forbid(code: DomainId, requested: MutationRequest, review: LocalActionApprovalPreview,
                    login: String, password: String) {
                    check(issue(approvals, credentials, code, requested, review, login, password) is LocalActionApprovalIssueResult.Denied)
                    check(approvals.lookupActionApproval(code, credentials, review.confirmationDigest) == LocalActionApprovalStatus.NotRecorded)
                }
                forbid(DomainId.random(), request, preview, "requester.one", REQUESTER_SECRET)
                forbid(DomainId.random(), request, preview, "manager.one", "wrong-synthetic-manager")
                val excessive = cash(payIn(0, 12_001))
                forbid(DomainId.random(), excessive, preview(approvals, credentials, excessive), "manager.one", MANAGER_SECRET)
                check(balance(credentials) == money(100_000))

                val approvalId = DomainId.random()
                val issued = requireIssued(issue(approvals, credentials, approvalId, request, preview, "manager.one", MANAGER_SECRET))
                check(issued.approvalId == approvalId && issued.requestorId == requester && issued.approverId == manager &&
                    issued.requirement == preview.requirement && issued.confirmationDigest == preview.confirmationDigest &&
                    issued.consumedByOperationId == null)
                val duplicate = requireIssued(issue(approvals, credentials, approvalId, request, preview, "manager.one", MANAGER_SECRET))
                check(duplicate.approvalId == issued.approvalId && duplicate.issuedAt == issued.issuedAt &&
                    duplicate.expiresAt == issued.expiresAt && duplicate.requirement == issued.requirement)
                refused(endpoint.execute(credentials, request))
                for (changed in listOf(body.copy(amount = money(11_401)), body.copy(expectedRevision = Revision(1)),
                    body.copy(reason = "Changed synthetic pay-in"))) {
                    refused(endpoint.execute(credentials, cash(changed, request.operationId, approvalId)))
                }
                check(balance(credentials) == money(100_000))

                val approved = cash(body, request.operationId, approvalId)
                val applied = endpoint.execute(credentials, approved)
                check(applied is MutationReply.Recorded && applied.committed && !applied.replayed && applied.originalActorId == requester)
                val replay = endpoint.execute(credentials, approved)
                check(replay is MutationReply.Recorded && replay.replayed && replay.sequence == applied.sequence && replay.result == applied.result)
                val found = endpoint.lookup(credentials, OperationIdentity(scope.branchId, request.operationId, requester, 1, digest.value))
                check(found is LookupReply.Found && found.result.sequence == applied.sequence && found.result.result == applied.result)
                val consumed = approvals.lookupActionApproval(approvalId, credentials, preview.confirmationDigest)
                check(consumed is LocalActionApprovalStatus.Recorded && consumed.receipt.consumedByOperationId == request.operationId)
                check(balance(credentials) == money(111_400))

                val later = cash(payIn(1))
                val laterId = DomainId.random()
                requireIssued(issue(approvals, credentials, laterId, later, preview(approvals, credentials, later), "manager.one", MANAGER_SECRET))
                activate(original, policy(manager, 1, emptyList(), noSelf))
                refused(endpoint.execute(credentials, MutationRequest(later.operationId, later.command, later.payload, laterId)))
                check(balance(credentials) == money(111_400))
            }

            activate(original, policy(requester, 1, requesterGrants, LocalApprovalPolicy(300_000, setOf(SecurityAction.CASH_MOVE))))
            withRequester(endpoint, connection) { credentials ->
                val request = cash(payIn(1))
                val preview = preview(approvals, credentials, request)
                check(preview.requestorPolicyRevision == Revision(1))
                val named = requireIssued(issue(approvals, credentials, DomainId.random(), request, preview, "requester.one", REQUESTER_SECRET))
                check(named.approverId == requester && named.requestorId == requester && named.requirement == preview.requirement)
                check(balance(credentials) == money(111_400))
            }
        } finally { withContext(NonCancellable) { master.close() } }
    }

    @Test
    fun retirementSurvivesLostObservationAndFreshRequesterSession(): Unit = runBlocking {
        val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-native-approval-retirement-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        println("Native retirement supporting evidence retained at $root")
        val master = LanGenuineProcessEndpoint.LanGenuineMaster(root)
        try {
            master.installAndOpen()
            val scope = master.coordinates.scope
            val original = master.service.originalLocalClient()
            val endpoint = checkNotNull(master.service.client)
            val approvals = checkNotNull(master.service.approvals)
            val connection = checkNotNull(master.service.localConnectionId)
            val requesterGrants = listOf(
                grant(scope, requester, SecurityAction.CASH_OPEN, PermissionVerb.PERFORM, drawer, 100_000),
                grant(scope, requester, SecurityAction.CASH_READ, PermissionVerb.PERFORM, cashId),
                grant(scope, requester, SecurityAction.CASH_MOVE, PermissionVerb.REQUEST, cashId, 20_000))
            val noSelf = LocalApprovalPolicy(300_000, emptySet())
            enroll(original, master.coordinates.deviceId, "requester.one", REQUESTER_SECRET,
                ActivatedLocalPolicy(scope, requester, Revision(0), requesterGrants, LocalSessionPolicy(1), ThrottlePolicy(), noSelf))
            val approverGrant = grant(scope, manager, SecurityAction.CASH_MOVE, PermissionVerb.APPROVE, cashId,
                12_000, OwnerAccess.ANY_OWNER)
            enroll(original, master.coordinates.deviceId, "manager.one", MANAGER_SECRET,
                ActivatedLocalPolicy(scope, manager, Revision(0), listOf(approverGrant), LocalSessionPolicy(1), ThrottlePolicy(), noSelf))
            master.withOwner { client, credentials ->
                master.cash(client, credentials, LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic retirement drawer", Currency.EGP))
                master.cash(client, credentials, LocalCashRequestV1.ConfigureCustodian(requester))
            }
            val request = cash(payIn(0), originalOperation)
            val approvalId = DomainId.random()
            val review = withRequester(endpoint, connection) { credentials ->
                master.cash(endpoint, credentials, LocalCashRequestV1.Open(cashId, drawer, Revision(0), Revision(0),
                    BusinessDate(LocalDate(2026, 11, 19)), DomainId.random(), money(100_000), evidence()))
                val review = preview(approvals, credentials, request)
                val receipt = requireIssued(issue(approvals, credentials, approvalId, request, review, "manager.one", MANAGER_SECRET))
                check(receipt.approvalId == approvalId && receipt.consumedByOperationId == null)
                val attempt = LocalActionApprovalRetirementAttempt.capture(DomainId.random(), 1, approvalId, request, review.confirmationDigest)
                // Simulate losing only observation of the actual result after the owned Master call.
                // The real command, authority, storage, settlement and cleanup are unchanged.
                coroutineScope {
                    val settled = CompletableDeferred<Unit>()
                    val caller = launch {
                        val result = approvals.retireActionApprovalAttempt(attempt, credentials, request)
                        check(result is LocalActionApprovalRetireResult.Retired) { "Native retirement: $result" }
                        settled.complete(Unit)
                        awaitCancellation()
                    }
                    settled.await()
                    caller.cancelAndJoin()
                }
                review
            }
            master.withOwner { _, credentials ->
                check(approvals.lookupActionApproval(approvalId, credentials, review.confirmationDigest) == LocalActionApprovalStatus.Denied)
                check(approvals.retireActionApproval(approvalId, credentials, request,
                    review.confirmationDigest) == LocalActionApprovalRetireResult.Denied)
            }
            withRequester(endpoint, connection) { credentials ->
                val lookup = approvals.lookupActionApproval(approvalId, credentials, review.confirmationDigest)
                check(lookup is LocalActionApprovalStatus.Retired) { "Fresh requester original lookup: $lookup" }
                check(lookup.receipt.approvalId == approvalId && lookup.receipt.requirement == review.requirement &&
                    lookup.receipt.requestorId == requester && lookup.receipt.approverId == manager &&
                    lookup.receipt.consumedByOperationId == null &&
                    lookup.retirement.operationId == request.operationId && lookup.retirement.requestorId == requester)
                val repeated = approvals.retireActionApproval(approvalId, credentials, request, review.confirmationDigest)
                check(repeated is LocalActionApprovalRetireResult.Retired && repeated.retirement.retirementId == lookup.retirement.retirementId &&
                    repeated.retirement.originalApprovalDigest == lookup.retirement.originalApprovalDigest &&
                    repeated.retirement.retiredAt == lookup.retirement.retiredAt)
                val changed = cash(payIn(0, 11_401), request.operationId)
                check(approvals.retireActionApproval(approvalId, credentials, changed,
                    review.confirmationDigest) == LocalActionApprovalRetireResult.Denied)
                refused(endpoint.execute(credentials, MutationRequest(request.operationId, request.command, request.payload, approvalId)))
                val read = endpoint.read(credentials, LocalCashReadCodec.request(LocalCashQueryV1.Session(cashId)))
                check(read is ReadReply.Data)
                check((LocalCashReadCodec.decode(read.payload) as LocalCashReadResultV1.Session).session.expectedCash == money(100_000))
            }
            val withdrawn = requesterGrants.filterNot { it.permission.action == SecurityAction.CASH_MOVE }
            activate(original, ActivatedLocalPolicy(scope, requester, Revision(1), withdrawn, LocalSessionPolicy(1), ThrottlePolicy(), noSelf))
            withRequester(endpoint, connection) { credentials ->
                check(approvals.lookupActionApproval(approvalId, credentials, review.confirmationDigest) == LocalActionApprovalStatus.Denied)
                check(approvals.retireActionApproval(approvalId, credentials, request,
                    review.confirmationDigest) == LocalActionApprovalRetireResult.Denied)
                refused(endpoint.execute(credentials, MutationRequest(request.operationId, request.command, request.payload, approvalId)))
            }
        } finally { withContext(NonCancellable) { master.close() } }
    }

    private fun grant(scope: BranchScope, actor: DomainId, action: SecurityAction, verb: PermissionVerb, target: DomainId,
        limit: Long? = null, owner: OwnerAccess = OwnerAccess.OWN_ONLY) =
        PermissionGrant(Permission(action, verb), scope, GrantEffect.ALLOW, PermissionLimits(limit?.let(::money)),
            owner, actor, setOf(target))

    private suspend fun enroll(original: AndroidOriginalLocalClient, device: DomainId, login: String, password: String,
        policy: ActivatedLocalPolicy) {
        val id = DomainId.random()
        val definition = LocalAccountProvisioning(policy.actorId, LocalLoginIdentifier(login), policy,
            LocalTokenPolicy(30 * 60_000L, 8 * 3_600_000L), setOf(device))
        val action = native(original.prepareEmployeeEnrollment(id, definition, true))
        val head = HEAD_SECRET.toCharArray()
        val approval = try { native(original.approveEmployeeEnrollment(action, "head.one", head)) } finally { head.fill('\u0000') }
        val secret = password.toCharArray()
        val result = try { approval.provisionAccount(id, definition, secret) } finally { secret.fill('\u0000') }
        check(result is LocalCredentialAdministrationResult.Applied)
    }

    private suspend fun activate(original: AndroidOriginalLocalClient, policy: ActivatedLocalPolicy) {
        val action = native(original.prepareEmployeePolicy(DomainId.random(), policy))
        val head = HEAD_SECRET.toCharArray()
        val approval = try { native(original.approveEmployeePolicy(action, "head.one", head)) } finally { head.fill('\u0000') }
        check(original.activateEmployeePolicy(approval, policy) is LocalCredentialAdministrationResult.Applied)
    }

    private suspend fun <T> withRequester(endpoint: LocalMasterClient, connection: DomainId,
        action: suspend (LocalGatewayCredentials) -> T): T {
        val secret = REQUESTER_SECRET.toCharArray()
        val result = try { endpoint.signIn(connection, LocalLoginIdentifier("requester.one"), secret) } finally { secret.fill('\u0000') }
        check(result is LocalAuthenticationResult.Authenticated && result.tokens.view.actorId == requester)
        val credentials = LocalGatewayCredentials(connection, result.tokens.access)
        try { return action(credentials) }
        finally {
            try { check(endpoint.logout(credentials) == LocalSignOutResult.Revoked) }
            finally { result.tokens.destroy() }
        }
    }

    private suspend fun preview(approvals: LocalMasterApprovalClient, credentials: LocalGatewayCredentials, request: MutationRequest):
        LocalActionApprovalPreview {
        val result = approvals.previewActionApproval(credentials, request)
        check(result is LocalActionApprovalPreviewResult.Ready) { "Native approval preview: $result" }
        return result.preview
    }

    private suspend fun issue(approvals: LocalMasterApprovalClient, credentials: LocalGatewayCredentials, id: DomainId,
        request: MutationRequest, preview: LocalActionApprovalPreview, login: String, password: String): LocalActionApprovalIssueResult {
        val secret = password.toCharArray()
        return try { approvals.issueActionApproval(id, credentials, request, preview.confirmationDigest,
            LocalLoginIdentifier(login), secret) } finally { secret.fill('\u0000') }
    }

    private fun requireIssued(result: LocalActionApprovalIssueResult): LocalActionApprovalReceipt {
        check(result is LocalActionApprovalIssueResult.Issued) { "Native approval issuance: $result" }
        return result.receipt
    }

    private fun refused(reply: MutationReply) {
        check(reply is MutationReply.Deferred && reply.reason == DeferredReason.AUTHORIZATION_DENIED)
    }

    private fun <T> native(result: LocalCompanyAuthorityResult<T>): T {
        check(result is LocalCompanyAuthorityResult.Value) { "Native approval fixture custody: $result" }
        return result.value
    }

    private companion object {
        const val HEAD_SECRET = "synthetic-head-pass-2026"
        const val REQUESTER_SECRET = "synthetic-requester-pass-2026"
        const val MANAGER_SECRET = "synthetic-manager-pass-2026"
    }
}
