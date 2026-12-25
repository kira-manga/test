package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies #715 / #300 / #60: flexible, Branch-Manager-customizable role templates and
 * per-employee permission composition (zero hardcoded static job titles):
 * 1. Store A: Branch Manager customizes the "Cashier" role template to grant direct
 *    RETURN_ACCEPT (with explicit 50,000-minor ceiling) -> Cashier directly authorized for
 *    11,400-minor return, refused (LIMIT_EXCEEDED) for 60,000-minor return.
 * 2. Store B: Branch Manager keeps "Cashier" without RETURN_ACCEPT -> Cashier refused
 *    (MISSING_GRANT), while Branch Manager is authorized.
 * 3. Live edit & cold Master reopen: Branch Manager edits Store A's role template
 *    (revoking RETURN_ACCEPT and adding DISCOUNT 10% / 5,000 minor), custom role templates
 *    survive cold Room v10 reopen, and composed next-revision policies enforce immediately.
 * 4. Fail-closed invariants: unprivileged Cashier denied role-template mutation/read,
 *    central-realm actions rejected, missing monetary/percentage ceilings rejected.
 */
class FlexibleBranchManagerRolePolicyNativeSupportingTest {

    @Test
    fun branchManagerCustomizesRolesPerStoreAndEnforcesFlexiblyAcrossColdReopen() = runBlocking {
        val managerId = testId(301)
        val cashierStoreA = testId(302)
        val cashierStoreB = testId(303)
        val managerConn = testId(311)
        val cashierAConn = testId(312)
        val cashierBConn = testId(313)
        val cashierRoleId = testId(321)
        val managerRoleId = testId(322)

        val fixture = StoreFixture()
        val roleWriteHandler = LocalBranchRoleTemplateCommandHandlerV1()
        val roleReadHandler = LocalBranchRoleTemplateReadHandlerV1()

        // Active per-actor policy map simulating live Master ActivatedLocalPolicy enforcement
        val activePolicies = mutableMapOf<DomainId, ActivatedLocalPolicy>()
        val managerTemplate = BranchRoleTemplateDefaultsV1.branchManagerTemplate(managerRoleId)
            .withGrant(BranchRoleGrantTemplateV1(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER))
            .withGrant(BranchRoleGrantTemplateV1(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER))
        activePolicies[managerId] = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = TEST_SCOPE,
            actorId = managerId,
            previousPolicyRevision = Revision(0),
            roleTemplate = managerTemplate,
        )
        // Store B cashier: default cashier template (no RETURN_ACCEPT)
        val storeBCashierTemplate = BranchRoleTemplateDefaultsV1.cashierTemplate(
            templateId = testId(323),
            allowDirectReturnAcceptance = false,
        )
        activePolicies[cashierStoreB] = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = TEST_SCOPE,
            actorId = cashierStoreB,
            previousPolicyRevision = Revision(0),
            roleTemplate = storeBCashierTemplate,
        )
        // Store A cashier starts with default cashier template before Branch Manager customizes it
        activePolicies[cashierStoreA] = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = TEST_SCOPE,
            actorId = cashierStoreA,
            previousPolicyRevision = Revision(0),
            roleTemplate = storeBCashierTemplate,
        )

        val byConnection = mapOf(
            managerConn to managerId,
            cashierAConn to cashierStoreA,
            cashierBConn to cashierStoreB,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? {
                val actor = byConnection[credentials.connectionId] ?: return null
                return VerifiedLocalIdentity(
                    actorId = actor,
                    scope = TEST_SCOPE,
                    deviceId = TEST_AUTHORITY.deviceId,
                    sessionId = testId(350),
                    sessionGeneration = SessionGeneration(1),
                    admissionRevision = Revision(1),
                    purpose = AuthenticationPurpose.INTERACTIVE,
                )
            }
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }

        val dynamicAuth = TransactionAuthorizationSource { principal, view ->
            val state = view.aggregate(AUTH_KEY)?.payload?.copyBytes()?.decodeToString()
            val policy = activePolicies[principal.subjectId]
            if (principal.kind != PrincipalKind.LOCAL_EMPLOYEE || state == null || policy == null) null else {
                AuthorizationSnapshot(
                    subjectId = principal.subjectId,
                    kind = principal.kind,
                    scope = principal.scope,
                    authenticationId = principal.authenticationId,
                    generation = principal.generation,
                    deviceId = principal.deviceId,
                    admissionRevision = principal.admissionRevision,
                    policyRevision = policy.revision,
                    accountEnabled = true,
                    sessionActive = true,
                    deviceAdmitted = true,
                    authenticationPurpose = AuthenticationPurpose.INTERACTIVE,
                    grants = policy.grants,
                )
            }
        }

        val managerCreds = LocalGatewayCredentials(managerConn, OpaqueCredential(ByteArray(32) { 1 }))
        val cashierACreds = LocalGatewayCredentials(cashierAConn, OpaqueCredential(ByteArray(32) { 2 }))

        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database,
                TEST_SCOPE,
                TEST_AUTHORITY,
                listOf(roleWriteHandler),
                dynamicAuth,
                fixture.runtime,
                MasterClock { fixture.clockValue },
                readHandlers = listOf(roleReadHandler),
            )
            val noopAuth = object : LocalAuthenticationService {
                override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = LocalAuthenticationResult.Unavailable
                override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
                override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Unavailable
                override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Unavailable
            }
            val noopAdmin = object : LocalCredentialAdministration {
                override suspend fun provisionAccount(requestId: DomainId, definition: LocalAccountProvisioning, password: CharArray?) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun admitDevice(requestId: DomainId, admission: LocalDeviceAdmission) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun revokeDevice(operator: LocalGatewayCredentials, requestId: DomainId, deviceId: DomainId, expectedRevision: Revision) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun lookupAccountProvisioning(requestId: DomainId, definition: LocalAccountProvisioning, credentialWasProvided: Boolean) = LocalProvisioningStatus.Unavailable
                override suspend fun lookupDeviceAdmission(requestId: DomainId, admission: LocalDeviceAdmission) = LocalProvisioningStatus.Unavailable
                override suspend fun activatePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun lookupPolicyActivation(requestId: DomainId, nextPolicy: ActivatedLocalPolicy) = LocalProvisioningStatus.Unavailable
                override suspend fun reactivateAccount(requestId: DomainId, target: LocalAccountReactivation) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun lookupAccountReactivation(requestId: DomainId, target: LocalAccountReactivation) = LocalProvisioningStatus.Unavailable
                override suspend fun resetCredential(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision, newPassword: CharArray) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun revokeSession(operator: LocalGatewayCredentials, actorId: DomainId, sessionId: DomainId, expectedRevision: Revision) = LocalCredentialAdministrationResult.Unavailable
                override suspend fun disableAccount(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision) = LocalCredentialAdministrationResult.Unavailable
            }
            val noopApprovals = object : LocalActionApprovalService {
                override suspend fun preview(requestor: LocalGatewayCredentials, request: MutationRequest, retiredApprovalId: DomainId?) = LocalActionApprovalPreviewResult.Unavailable
                override suspend fun issue(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest, approverLogin: LocalLoginIdentifier, approverPassword: CharArray, retiredApprovalId: DomainId?) = LocalActionApprovalIssueResult.Unavailable
                override suspend fun lookup(approvalId: DomainId, requestor: LocalGatewayCredentials, confirmationDigest: PayloadDigest) = LocalActionApprovalStatus.Unavailable
                override suspend fun retire(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest) = LocalActionApprovalRetireResult.Denied
            }
            val endpoint = LocalMasterEndpoint(
                store = store,
                principals = TrustedPrincipalFactory(verifier),
                authentication = noopAuth,
                credentials = noopAdmin,
                approvals = noopApprovals,
                retirement = LocalMasterRetirement { },
                watchdogDispatcher = Dispatchers.Default,
                dispatcher = Dispatchers.Default,
                workers = 1,
            )

            // 1. Fail-closed: unprivileged Cashier CANNOT create a role template or read admin role templates.
            val storeACashierDirectReturns = BranchRoleTemplateDefaultsV1.cashierTemplate(
                templateId = cashierRoleId,
                allowDirectReturnAcceptance = true,
                directReturnCeilingMinor = 50_000L,
            )
            val upsertPayload = StoredBytes(
                LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateCommandV1>(
                    LocalBranchRoleTemplateCommandV1.Upsert(storeACashierDirectReturns, expectedRevision = null),
                ).encodeToByteArray(),
            )
            val deniedWrite = endpoint.execute(
                cashierACreds,
                MutationRequest(OperationId.random(), LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, upsertPayload),
            )
            val deniedDef = assertIs<MutationReply.Deferred>(deniedWrite)
            assertEquals(DeferredReason.AUTHORIZATION_DENIED, deniedDef.reason)

            val listPayload = StoredBytes(
                LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateReadRequestV1>(
                    LocalBranchRoleTemplateReadRequestV1.ListAll(),
                ).encodeToByteArray(),
            )
            val deniedRead = endpoint.read(
                cashierACreds,
                ReadRequest(LocalBranchRoleTemplateProfileV1.READ_QUERY, listPayload),
            )
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, assertIs<ReadReply.Unavailable>(deniedRead).reason)

            // 2. Branch Manager (authorized via LOCAL_ACCOUNT_ADMINISTRATION/ADMINISTER, no hardcoded title)
            //    persists Store A's customized Cashier template granting direct RETURN_ACCEPT up to 50,000 minor.
            val created = assertIs<MutationReply.Recorded>(
                endpoint.execute(
                    managerCreds,
                    MutationRequest(OperationId.random(), LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, upsertPayload),
                ),
            )
            assertTrue(created.committed)

            // Compose & activate next policy for Store A's Cashier from the persisted role template
            val readResp = assertIs<ReadReply.Data>(
                endpoint.read(managerCreds, ReadRequest(LocalBranchRoleTemplateProfileV1.READ_QUERY, listPayload)),
            )
            val listed = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateReadResponseV1>(
                readResp.payload.copyBytes().decodeToString(),
            )
            assertEquals(1, listed.templates.size)
            val loadedStoreATemplate = listed.templates.single()
            assertEquals("Cashier (Direct Returns)", loadedStoreATemplate.displayName)

            val prevPolicyA = activePolicies.getValue(cashierStoreA)
            activePolicies[cashierStoreA] = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = TEST_SCOPE,
                actorId = cashierStoreA,
                previousPolicyRevision = prevPolicyA.revision,
                roleTemplate = loadedStoreATemplate,
            )

            // Verify Store A vs Store B return authorization via real AuthorizationEvaluator!
            val principalFactory = TrustedPrincipalFactory(verifier)
            val connByActor = mapOf(managerId to managerConn, cashierStoreA to cashierAConn, cashierStoreB to cashierBConn)
            suspend fun evaluateFor(actor: DomainId, requirement: AuthorizationRequirement): AuthorizationDecision {
                val p = checkNotNull(
                    principalFactory.authenticateLocal(
                        LocalGatewayCredentials(connByActor.getValue(actor), OpaqueCredential(ByteArray(32) { 9 })),
                    ),
                )
                val policy = activePolicies.getValue(actor)
                val snapshot = AuthorizationSnapshot(
                    p.subjectId, p.kind, p.scope, p.authenticationId,
                    p.generation, p.deviceId, p.admissionRevision, policy.revision,
                    true, true, true, AuthenticationPurpose.INTERACTIVE, policy.grants,
                )
                return AuthorizationEvaluator.evaluate(p, snapshot, requirement)
            }
            fun returnReq(amountMinor: Long) = AuthorizationRequirement(
                permission = Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                scope = TEST_SCOPE,
                binding = ActionBinding(testId(900), Revision(1), sha256("ret".encodeToByteArray()), OperationId.random(), "return.accept"),
                limitUse = LimitUse.Monetary(Money(Currency.EGP, amountMinor)),
            )

            // Store A Cashier: 11,400 minor ALLOWED; 60,000 minor DENIED (exceeds 50,000 ceiling)
            assertIs<AuthorizationDecision.Allowed>(evaluateFor(cashierStoreA, returnReq(11_400L)))
            assertEquals(
                AuthorizationDenial.LIMIT_EXCEEDED,
                assertIs<AuthorizationDecision.Denied>(evaluateFor(cashierStoreA, returnReq(60_000L))).reason,
            )
            // Store B Cashier: 11,400 minor DENIED (PERMISSION_DENIED); Branch Manager: ALLOWED
            assertEquals(
                AuthorizationDenial.PERMISSION_DENIED,
                assertIs<AuthorizationDecision.Denied>(evaluateFor(cashierStoreB, returnReq(11_400L))).reason,
            )
            assertIs<AuthorizationDecision.Allowed>(evaluateFor(managerId, returnReq(60_000L)))

            // 3. Branch Manager edits Store A's Cashier template: revokes RETURN_ACCEPT and grants DISCOUNT (10% / 5,000 minor)
            val editedTemplate = loadedStoreATemplate
                .withoutGrant(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM, nextRevision = Revision(2))
                .withGrant(
                    BranchRoleGrantTemplateV1(
                        action = SecurityAction.DISCOUNT,
                        verb = PermissionVerb.PERFORM,
                        ownerAccess = OwnerAccess.OWN_ONLY,
                        maximumAmountCurrency = Currency.EGP,
                        maximumAmountMinor = 5_000L,
                        maximumPercentageBasisPoints = 1_000, // 10%
                    ),
                    nextRevision = Revision(2),
                )
            val editPayload = StoredBytes(
                LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateCommandV1>(
                    LocalBranchRoleTemplateCommandV1.Upsert(editedTemplate, expectedRevision = Revision(1)),
                ).encodeToByteArray(),
            )
            assertTrue(
                assertIs<MutationReply.Recorded>(
                    endpoint.execute(
                        managerCreds,
                        MutationRequest(OperationId.random(), LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, editPayload),
                    ),
                ).committed,
            )

            // Apply updated policy to Store A Cashier -> returns immediately denied, 10% discount allowed, 15% denied
            activePolicies[cashierStoreA] = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = TEST_SCOPE,
                actorId = cashierStoreA,
                previousPolicyRevision = activePolicies.getValue(cashierStoreA).revision,
                roleTemplate = editedTemplate,
            )
            assertEquals(
                AuthorizationDenial.PERMISSION_DENIED,
                assertIs<AuthorizationDecision.Denied>(evaluateFor(cashierStoreA, returnReq(11_400L))).reason,
            )
            fun discountReq(amountMinor: Long, baseMinor: Long) = AuthorizationRequirement(
                permission = Permission(SecurityAction.DISCOUNT, PermissionVerb.PERFORM),
                scope = TEST_SCOPE,
                binding = ActionBinding(testId(901), Revision(1), sha256("disc".encodeToByteArray()), OperationId.random(), "order.discount"),
                limitUse = LimitUse.Proportional(Money(Currency.EGP, amountMinor), Money(Currency.EGP, baseMinor)),
                owner = OwnerConstraint.OwnerPrivate(cashierStoreA),
            )
            assertIs<AuthorizationDecision.Allowed>(evaluateFor(cashierStoreA, discountReq(1_000L, 10_000L)))
            assertEquals(
                AuthorizationDenial.LIMIT_EXCEEDED,
                assertIs<AuthorizationDecision.Denied>(evaluateFor(cashierStoreA, discountReq(1_500L, 10_000L))).reason,
            )

            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
            val dbPath = fixture.path
            fixture.close()

            // 4. Cold Master reopen preserves customized role template revision 2 intact!
            val reopened = StoreFixture(path = dbPath)
            try {
                val reopenedStore = AtomicMasterStore(
                    reopened.database,
                    TEST_SCOPE,
                    TEST_AUTHORITY,
                    listOf(roleWriteHandler),
                    dynamicAuth,
                    reopened.runtime,
                    MasterClock { reopened.clockValue },
                    readHandlers = listOf(roleReadHandler),
                )
                val reopenedEndpoint = LocalMasterEndpoint(
                    store = reopenedStore,
                    principals = TrustedPrincipalFactory(verifier),
                    authentication = noopAuth,
                    credentials = noopAdmin,
                    approvals = noopApprovals,
                    retirement = LocalMasterRetirement { },
                    watchdogDispatcher = Dispatchers.Default,
                    dispatcher = Dispatchers.Default,
                    workers = 1,
                )
                val afterReopen = assertIs<ReadReply.Data>(
                    reopenedEndpoint.read(managerCreds, ReadRequest(LocalBranchRoleTemplateProfileV1.READ_QUERY, listPayload)),
                )
                val templatesAfterReopen = LocalBranchRoleTemplateProfileV1.json
                    .decodeFromString<LocalBranchRoleTemplateReadResponseV1>(afterReopen.payload.copyBytes().decodeToString())
                    .templates
                assertEquals(1, templatesAfterReopen.size)
                assertEquals(Revision(2), templatesAfterReopen.single().revision)
                assertTrue(templatesAfterReopen.single().grants.any { it.action == SecurityAction.DISCOUNT })
                assertTrue(templatesAfterReopen.single().grants.none { it.action == SecurityAction.RETURN_ACCEPT })
                reopenedEndpoint.stopAccepting()
                reopenedEndpoint.awaitQuiescence()
            } finally {
                reopened.close()
            }
        } finally {
            fixture.close()
        }
    }

    @Test
    fun roleTemplatesFailClosedOnCentralRealmAndMissingCeilings() {
        // Central-realm action rejected
        assertFailsWith<IllegalArgumentException> {
            BranchRoleGrantTemplateV1(SecurityAction.COMPANY_POLICY, PermissionVerb.ADMINISTER)
        }
        assertFailsWith<IllegalArgumentException> {
            BranchRoleGrantTemplateV1(SecurityAction.MASTER_COMMIT, PermissionVerb.PERFORM)
        }
        // Monetary action without ceiling or explicit noMonetaryCeiling rejected
        assertFailsWith<IllegalArgumentException> {
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM)
        }
        // Percentage action without maximumPercentageBasisPoints rejected
        assertFailsWith<IllegalArgumentException> {
            BranchRoleGrantTemplateV1(
                SecurityAction.DISCOUNT,
                PermissionVerb.PERFORM,
                maximumAmountCurrency = Currency.EGP,
                maximumAmountMinor = 5_000L,
                maximumPercentageBasisPoints = null,
            )
        }
        // Duplicate (action, verb) grants inside a template rejected
        assertFailsWith<IllegalArgumentException> {
            BranchRoleTemplateV1(
                templateId = testId(910),
                displayName = "Duplicate Grants",
                revision = Revision(1),
                grants = listOf(
                    BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM, GrantEffect.DENY),
                    BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM, GrantEffect.ALLOW),
                ),
            )
        }
    }

    @Test
    fun composeNextPolicyEnforcesStrictExplicitDenyWinsOverAllowAndRevocation() {
        val templateWithDeny = BranchRoleTemplateV1(
            templateId = testId(911),
            displayName = "Restricted Cashier",
            revision = Revision(1),
            grants = listOf(
                BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM, GrantEffect.ALLOW),
                BranchRoleGrantTemplateV1(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM, GrantEffect.DENY),
                BranchRoleGrantTemplateV1(SecurityAction.ORDER_READ, PermissionVerb.PERFORM, GrantEffect.ALLOW),
            ),
        )
        // 1. additionalGrants ALLOW cannot overwrite a template DENY, and revokedPermissions cannot strip DENY!
        val policy1 = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = TEST_SCOPE,
            actorId = testId(912),
            previousPolicyRevision = Revision(0),
            roleTemplate = templateWithDeny,
            additionalGrants = listOf(
                BranchRoleGrantTemplateV1(
                    SecurityAction.RETURN_ACCEPT,
                    PermissionVerb.PERFORM,
                    GrantEffect.ALLOW,
                    maximumAmountCurrency = Currency.EGP,
                    maximumAmountMinor = 50_000L,
                ),
                BranchRoleGrantTemplateV1(SecurityAction.ORDER_READ, PermissionVerb.PERFORM, GrantEffect.DENY),
            ),
            revokedPermissions = setOf(
                Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
            ),
        )
        val byPerm = policy1.grants.associateBy { it.permission }
        // Template DENY wins over additionalGrants ALLOW and survives revokedPermissions
        assertEquals(GrantEffect.DENY, byPerm[Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM)]?.effect)
        // additionalGrants DENY wins over template ALLOW
        assertEquals(GrantEffect.DENY, byPerm[Permission(SecurityAction.ORDER_READ, PermissionVerb.PERFORM)]?.effect)
        // Pure ALLOW revoked via revokedPermissions is removed (fail-closed ungranted)
        assertNull(byPerm[Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM)])
    }

    @Test
    fun listAllRoleTemplatesPaginatesCleanlyWithCursorWithoutTruncation() = runBlocking {
        val fixture = StoreFixture()
        val roleWriteHandler = LocalBranchRoleTemplateCommandHandlerV1()
        val roleReadHandler = LocalBranchRoleTemplateReadHandlerV1()
        val managerId = testId(920)
        val managerConn = testId(921)
        val managerPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = TEST_SCOPE,
            actorId = managerId,
            previousPolicyRevision = Revision(0),
            roleTemplate = BranchRoleTemplateDefaultsV1.branchManagerTemplate(testId(922))
                .withGrant(BranchRoleGrantTemplateV1(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER))
                .withGrant(BranchRoleGrantTemplateV1(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER)),
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? =
                if (credentials.connectionId == managerConn) {
                    VerifiedLocalIdentity(managerId, TEST_SCOPE, TEST_AUTHORITY.deviceId, testId(923), SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE)
                } else null
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        val auth = TransactionAuthorizationSource { principal, view ->
            if (view.aggregate(AUTH_KEY) == null || principal.subjectId != managerId) null else {
                AuthorizationSnapshot(
                    principal.subjectId, principal.kind, principal.scope, principal.authenticationId,
                    principal.generation, principal.deviceId, principal.admissionRevision, managerPolicy.revision,
                    true, true, true, AuthenticationPurpose.INTERACTIVE, managerPolicy.grants,
                )
            }
        }
        val managerCreds = LocalGatewayCredentials(managerConn, OpaqueCredential(ByteArray(32) { 7 }))
        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(roleWriteHandler), auth,
                fixture.runtime, MasterClock { fixture.clockValue }, readHandlers = listOf(roleReadHandler),
            )
            val endpoint = LocalMasterEndpoint(
                store = store,
                principals = TrustedPrincipalFactory(verifier),
                authentication = object : LocalAuthenticationService {
                    override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = LocalAuthenticationResult.Unavailable
                    override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
                    override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Unavailable
                    override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Unavailable
                },
                credentials = object : LocalCredentialAdministration {
                    override suspend fun provisionAccount(requestId: DomainId, definition: LocalAccountProvisioning, password: CharArray?) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun admitDevice(requestId: DomainId, admission: LocalDeviceAdmission) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun revokeDevice(operator: LocalGatewayCredentials, requestId: DomainId, deviceId: DomainId, expectedRevision: Revision) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun lookupAccountProvisioning(requestId: DomainId, definition: LocalAccountProvisioning, credentialWasProvided: Boolean) = LocalProvisioningStatus.Unavailable
                    override suspend fun lookupDeviceAdmission(requestId: DomainId, admission: LocalDeviceAdmission) = LocalProvisioningStatus.Unavailable
                    override suspend fun activatePolicy(requestId: DomainId, nextPolicy: ActivatedLocalPolicy) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun lookupPolicyActivation(requestId: DomainId, nextPolicy: ActivatedLocalPolicy) = LocalProvisioningStatus.Unavailable
                    override suspend fun reactivateAccount(requestId: DomainId, target: LocalAccountReactivation) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun lookupAccountReactivation(requestId: DomainId, target: LocalAccountReactivation) = LocalProvisioningStatus.Unavailable
                    override suspend fun resetCredential(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision, newPassword: CharArray) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun revokeSession(operator: LocalGatewayCredentials, actorId: DomainId, sessionId: DomainId, expectedRevision: Revision) = LocalCredentialAdministrationResult.Unavailable
                    override suspend fun disableAccount(operator: LocalGatewayCredentials, actorId: DomainId, expectedRevision: Revision) = LocalCredentialAdministrationResult.Unavailable
                },
                approvals = object : LocalActionApprovalService {
                    override suspend fun preview(requestor: LocalGatewayCredentials, request: MutationRequest, retiredApprovalId: DomainId?) = LocalActionApprovalPreviewResult.Unavailable
                    override suspend fun issue(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest, approverLogin: LocalLoginIdentifier, approverPassword: CharArray, retiredApprovalId: DomainId?) = LocalActionApprovalIssueResult.Unavailable
                    override suspend fun lookup(approvalId: DomainId, requestor: LocalGatewayCredentials, confirmationDigest: PayloadDigest) = LocalActionApprovalStatus.Unavailable
                    override suspend fun retire(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest) = LocalActionApprovalRetireResult.Denied
                },
                retirement = LocalMasterRetirement { },
                watchdogDispatcher = Dispatchers.Default,
                dispatcher = Dispatchers.Default,
                workers = 1,
            )
            // Insert 5 distinct templates, archive 1 of them, and paginate with limit = 2!
            val ids = (1..5).map { testId(930 + it) }
            for ((idx, id) in ids.withIndex()) {
                val tmpl = BranchRoleTemplateDefaultsV1.cashierTemplate(id).copy(displayName = "Role-$idx")
                val payload = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateCommandV1>(
                        LocalBranchRoleTemplateCommandV1.Upsert(tmpl, expectedRevision = null),
                    ).encodeToByteArray(),
                )
                assertTrue(assertIs<MutationReply.Recorded>(endpoint.execute(managerCreds, MutationRequest(OperationId.random(), LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, payload))).committed)
            }
            // Archive index 2
            val archivePayload = StoredBytes(
                LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateCommandV1>(
                    LocalBranchRoleTemplateCommandV1.Archive(ids[2], expectedRevision = Revision(1)),
                ).encodeToByteArray(),
            )
            assertTrue(assertIs<MutationReply.Recorded>(endpoint.execute(managerCreds, MutationRequest(OperationId.random(), LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, archivePayload))).committed)

            // Paginate active-only with limit = 2 -> must collect all 4 active templates across pages cleanly
            val collected = mutableListOf<DomainId>()
            var after: DomainId? = null
            var pages = 0
            do {
                val reqBytes = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateReadRequestV1>(
                        LocalBranchRoleTemplateReadRequestV1.ListAll(includeArchived = false, after = after, limit = 2),
                    ).encodeToByteArray(),
                )
                val data = assertIs<ReadReply.Data>(endpoint.read(managerCreds, ReadRequest(LocalBranchRoleTemplateProfileV1.READ_QUERY, reqBytes)))
                val resp = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateReadResponseV1>(data.payload.copyBytes().decodeToString())
                assertTrue(resp.templates.size <= 2)
                collected += resp.templates.map { it.templateId }
                after = resp.nextAfter
                pages++
                assertTrue(pages <= 5)
            } while (after != null)
            assertEquals(4, collected.size)
            assertEquals(setOf(ids[0], ids[1], ids[3], ids[4]), collected.toSet())

            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
        } finally {
            fixture.close()
        }
    }

    @Test
    fun branchManagerUpdatesEmployeePolicyViaRealRoomLocalAdministrationServiceAndSurvivesColdReopen() = runBlocking {
        val fixture = StoreFixture()
        val managerId = testId(940)
        val cashierId = testId(941)
        val deviceId = TEST_AUTHORITY.deviceId
        val managerConn = testId(942)
        val cashierConn = testId(943)
        val cashierConn2 = testId(951)
        val storageRef = ProtectedStorageKeyReference(testId(944))
        val pepperRef = ProtectedPepperReference(testId(945))
        val issuerContextId = testId(946)
        val bootId = testId(950)
        val roleTemplateId = testId(947)
        val keyBytes = ByteArray(32) { (it + 33).toByte() }
        val pepperBytes = ByteArray(32) { (it + 55).toByte() }
        val pepperKey = SecretKeySpec(pepperBytes, "HmacSHA256")
        val pepper = object : DeviceProtectedPepper {
            override val protectionStatus: KeyProtectionStatus = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT
            override suspend fun hmacSha256(reference: ProtectedPepperReference, message: ByteArray): PepperMacResult {
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(pepperKey)
                return PepperMacResult.Authenticated(mac.doFinal(message))
            }
        }
        var ceremonyOpen = true
        val provisioning = LocalProvisioningAuthority { request ->
            if (ceremonyOpen) LocalProvisioningPermit(request) { ceremonyOpen } else null
        }
        var peerCurrent = true
        val peerMap = mapOf(
            managerConn to LocalAuthenticatedPeer(managerConn, TEST_SCOPE, deviceId, "dev-key-1", "fp-1") { peerCurrent },
            cashierConn to LocalAuthenticatedPeer(cashierConn, TEST_SCOPE, deviceId, "dev-key-1", "fp-1") { peerCurrent },
            cashierConn2 to LocalAuthenticatedPeer(cashierConn2, TEST_SCOPE, deviceId, "dev-key-1", "fp-1") { peerCurrent },
        )
        var monoMs = 10_000L
        val deps = LocalMasterSecurityDependencies(
            protection = TestLocalStorageAead(storageRef, keyBytes),
            storageKey = storageRef,
            passwords = JvmLocalPasswordHasher(pepper, PasswordHashParameters()),
            pepperReference = pepperRef,
            entropy = LocalAuthenticationEntropy { out -> SecureRandom().nextBytes(out) },
            environment = LocalAuthenticationEnvironment { LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, monoMs)) },
            peers = LocalAuthenticatedPeerSource { id -> peerMap[id] },
            maximumConcurrentAuthentication = 8,
            provisioning = provisioning,
        )
        val roleWriteHandler = LocalBranchRoleTemplateCommandHandlerV1()
        val roleReadHandler = LocalBranchRoleTemplateReadHandlerV1()

        var managerTokens: LocalSessionTokens? = null
        var cashierTokens: LocalSessionTokens? = null
        var cashierTokens2: LocalSessionTokens? = null
        var cashierTokensAfterCap: LocalSessionTokens? = null
        try {
            fixture.seed()
            val security = LocalMasterSecurity(fixture.database, TEST_SCOPE, deps)
            val store = AtomicMasterStore(
                fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(roleWriteHandler),
                security.authorization, fixture.runtime, MasterClock { fixture.clockValue },
                readHandlers = listOf(roleReadHandler),
            )
            val endpoint = LocalMasterEndpoint(
                store = store,
                principals = security.principalFactory,
                authentication = security.authentication,
                credentials = security.credentials,
                approvals = security.createApprovalService(store.approvalCommandPreparation()),
                retirement = LocalMasterRetirement { },
                watchdogDispatcher = Dispatchers.Default,
                dispatcher = Dispatchers.Default,
                workers = 1,
                administration = security.administration,
            )

            // 1. Provision device + Branch Manager + Cashier via real RoomLocalCredentialAdministration
            val admission = LocalDeviceAdmission(TEST_SCOPE, deviceId, Revision(0), true, "dev-key-1", "fp-1", setOf("pos.local"))
            assertIs<LocalCredentialAdministrationResult.Applied>(endpoint.admitDevice(DomainId.random(), admission))

            val tokenPolicy = LocalTokenPolicy(accessLifetimeMillis = 3_600_000L, workLifetimeMillis = 7_200_000L)
            val managerInitialPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = managerId,
                revision = Revision(0),
                grants = (BranchRoleTemplateDefaultsV1.branchManagerTemplate(testId(948)).grants + listOf(
                    BranchRoleGrantTemplateV1(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                    BranchRoleGrantTemplateV1(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER),
                )).map {
                    val g = it.toPermissionGrant(TEST_SCOPE, managerId)
                    PermissionGrant(
                        permission = g.permission,
                        scope = g.scope,
                        effect = g.effect,
                        limits = g.limits,
                        targetIds = g.targetIds,
                        delegationCeiling = g.limits,
                    )
                },
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
            )
            val cashierInitialPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = cashierId,
                revision = Revision(0),
                grants = BranchRoleTemplateDefaultsV1.cashierTemplate(testId(949), allowDirectReturnAcceptance = false).grants.map { it.toPermissionGrant(TEST_SCOPE, cashierId) },
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(managerId, LocalLoginIdentifier("manager.a"), managerInitialPolicy, tokenPolicy, setOf(deviceId)),
                    "mgr-pass-2026".toCharArray(),
                ),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(cashierId, LocalLoginIdentifier("cashier.a"), cashierInitialPolicy, tokenPolicy, setOf(deviceId)),
                    "cash-pass-2026".toCharArray(),
                ),
            )
            // Close provisioning ceremony permanently — from here on, ONLY Branch Manager runtime authority exists!
            ceremonyOpen = false

            // 2. Real interactive login for Manager and TWO concurrent Cashier sessions (session cap = 2)
            managerTokens = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(managerConn, LocalLoginIdentifier("manager.a"), "mgr-pass-2026".toCharArray()),
            ).tokens
            cashierTokens = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(cashierConn, LocalLoginIdentifier("cashier.a"), "cash-pass-2026".toCharArray()),
            ).tokens
            cashierTokens2 = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(cashierConn2, LocalLoginIdentifier("cashier.a"), "cash-pass-2026".toCharArray()),
            ).tokens
            val managerCreds = LocalGatewayCredentials(managerConn, managerTokens.access)
            val cashierCreds = LocalGatewayCredentials(cashierConn, cashierTokens.access)
            val cashierCreds2 = LocalGatewayCredentials(cashierConn2, cashierTokens2.access)

            // 3. Manager persists Store A customized Cashier role template granting direct RETURN_ACCEPT (50,000 EGP)
            val customCashierTemplate = BranchRoleTemplateDefaultsV1.cashierTemplate(
                templateId = roleTemplateId,
                allowDirectReturnAcceptance = true,
                directReturnCeilingMinor = 50_000L,
            )
            val upsertBytes = StoredBytes(
                LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateCommandV1>(
                    LocalBranchRoleTemplateCommandV1.Upsert(customCashierTemplate, expectedRevision = null),
                ).encodeToByteArray(),
            )
            assertTrue(assertIs<MutationReply.Recorded>(endpoint.execute(managerCreds, MutationRequest(OperationId.random(), LocalBranchRoleTemplateProfileV1.WRITE_COMMAND, upsertBytes))).committed)

            // 4. Compose Cashier's Revision(1) policy from the stored template and activate via REAL RoomLocalAdministrationService!
            val nextCashierPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = TEST_SCOPE,
                actorId = cashierId,
                previousPolicyRevision = Revision(0),
                roleTemplate = customCashierTemplate,
            )
            // 4a. Unprivileged Cashier attempting updateEmployeePolicy -> DENIED
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                endpoint.updateEmployeePolicy(cashierCreds, DomainId.random(), nextCashierPolicy),
            )
            // 4b. Manager attempting self-escalation -> DENIED
            val selfPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
                scope = TEST_SCOPE,
                actorId = managerId,
                previousPolicyRevision = Revision(0),
                roleTemplate = customCashierTemplate,
            )
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                endpoint.updateEmployeePolicy(managerCreds, DomainId.random(), selfPolicy),
            )
            // 4b-bis. Strict non-escalation & realm/limit/delegation bounds -> ALL DENIED!
            fun attemptEscalation(
                grants: List<PermissionGrant> = nextCashierPolicy.grants,
                approvalPolicy: LocalApprovalPolicy? = nextCashierPolicy.approvalPolicy,
                creationConfig: LocalEmployeeCreationConfigurationV1? = null,
            ): LocalCredentialAdministrationResult = runBlocking {
                endpoint.updateEmployeePolicy(
                    managerCreds,
                    DomainId.random(),
                    ActivatedLocalPolicy(
                        scope = TEST_SCOPE,
                        actorId = cashierId,
                        revision = Revision(1),
                        grants = grants,
                        sessionPolicy = LocalSessionPolicy(1),
                        throttlePolicy = ThrottlePolicy(),
                        approvalPolicy = approvalPolicy,
                        employeeCreationConfiguration = creationConfig,
                    ),
                )
            }
            // (i) Action not held by Manager (CASH_CONFIGURE)
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(listOf(PermissionGrant(Permission(SecurityAction.CASH_CONFIGURE, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW))),
            )
            // (ii) Exceeding Manager's monetary ceiling (10,000,000 EGP > Manager's 5,000,000 EGP)
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(
                    listOf(
                        PermissionGrant(
                            Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                            TEST_SCOPE,
                            GrantEffect.ALLOW,
                            limits = PermissionLimits(maximumAmount = Money(Currency.EGP, 10_000_000L)),
                        ),
                    ),
                ),
            )
            // (iii) CompanyScope grant
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(listOf(PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), TEST_SCOPE.company(), GrantEffect.ALLOW))),
            )
            // (iv) Central-realm action (COMPANY_POLICY)
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(listOf(PermissionGrant(Permission(SecurityAction.COMPANY_POLICY, PermissionVerb.ADMINISTER), TEST_SCOPE, GrantEffect.ALLOW))),
            )
            // (v) Missing required monetary ceiling on RETURN_ACCEPT
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(listOf(PermissionGrant(Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW))),
            )
            // (vi) Two-step accomplice self-escalation: granting LOCAL_ACCOUNT_ADMINISTRATION to Cashier
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(listOf(PermissionGrant(Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER), TEST_SCOPE, GrantEffect.ALLOW))),
            )
            // (vii) Minting onward delegationCeiling
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(
                    listOf(
                        PermissionGrant(
                            Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
                            TEST_SCOPE,
                            GrantEffect.ALLOW,
                            delegationCeiling = PermissionLimits(),
                        ),
                    ),
                ),
            )
            // (viii) Adding self-approval action not held by Manager
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(
                    approvalPolicy = LocalApprovalPolicy(60_000L, setOf(SecurityAction.RETURN_ACCEPT)),
                ),
            )
            // (ix) Minting employeeCreationConfiguration
            val forgedCreationCfg = LocalEmployeeCreationConfigurationV1.capture(
                listOf(
                    LocalEmployeeCreationAuthenticationProfileV1(
                        sessionPolicy = LocalSessionPolicy(1),
                        throttlePolicy = ThrottlePolicy(),
                        tokenPolicy = tokenPolicy,
                        approvalPolicy = null,
                        namedRecipientId = cashierId,
                    ),
                ),
            )
            assertEquals(
                LocalCredentialAdministrationResult.Denied,
                attemptEscalation(creationConfig = forgedCreationCfg),
            )
            // (x) Operator delegationCeiling enforcement & RESTRICTED_ACTIONS (RECOVERY_COPY / SETUP_*_READ) non-expansion
            val cappedOperatorId = testId(998)
            val cappedOperatorPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = cappedOperatorId,
                revision = Revision(0),
                grants = listOf(
                    PermissionGrant(
                        Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.RECOVERY_COPY, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.SETUP_RESULT_READ, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.SETUP_CHECKPOINTS_READ, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                        limits = PermissionLimits(maximumAmount = Money(Currency.EGP, 5_000_000L)),
                        delegationCeiling = PermissionLimits(maximumAmount = Money(Currency.EGP, 50_000L)),
                    ),
                ),
                sessionPolicy = LocalSessionPolicy(1),
                throttlePolicy = ThrottlePolicy(),
            )
            val withinCeilingTarget = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = cashierId,
                revision = Revision(1),
                grants = listOf(
                    PermissionGrant(
                        Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                        limits = PermissionLimits(maximumAmount = Money(Currency.EGP, 50_000L)),
                    ),
                ),
                sessionPolicy = LocalSessionPolicy(1),
                throttlePolicy = ThrottlePolicy(),
            )
            val aboveCeilingTarget = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = cashierId,
                revision = Revision(1),
                grants = listOf(
                    PermissionGrant(
                        Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                        limits = PermissionLimits(maximumAmount = Money(Currency.EGP, 100_000L)),
                    ),
                ),
                sessionPolicy = LocalSessionPolicy(1),
                throttlePolicy = ThrottlePolicy(),
            )
            assertTrue(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = cappedOperatorId,
                    operatorPolicy = cappedOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = withinCeilingTarget,
                ),
                "Grant within operator delegationCeiling must be permitted",
            )
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = cappedOperatorId,
                    operatorPolicy = cappedOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = aboveCeilingTarget,
                ),
                "Grant exceeding operator delegationCeiling (100,000 > 50,000) must be denied even when below operator limits (5,000,000)",
            )
            // (xi) Non-delegable grant (delegationCeiling == null) MUST NOT be newly delegated via updateEmployeePolicy
            val nonDelegableOperatorId = testId(997)
            val nonDelegableOperatorPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = nonDelegableOperatorId,
                revision = Revision(0),
                grants = listOf(
                    PermissionGrant(
                        Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                    ),
                    PermissionGrant(
                        Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM),
                        TEST_SCOPE,
                        GrantEffect.ALLOW,
                        limits = PermissionLimits(maximumAmount = Money(Currency.EGP, 50_000L)),
                        delegationCeiling = null,
                    ),
                ),
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
            )
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = nonDelegableOperatorId,
                    operatorPolicy = nonDelegableOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = withinCeilingTarget,
                ),
                "Non-delegable grant (delegationCeiling == null) must never be newly conferred via updateEmployeePolicy",
            )
            // (xii) Throttle downgrade, session cap escalation, unauthorized approvalPolicy minting,
            //       operator identity mismatch, and stripping a senior admin's RESTRICTED_ACTIONS MUST all be denied!
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = cappedOperatorId,
                    operatorPolicy = cappedOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = ActivatedLocalPolicy(
                        scope = TEST_SCOPE,
                        actorId = cashierId,
                        revision = Revision(1),
                        grants = withinCeilingTarget.grants,
                        sessionPolicy = withinCeilingTarget.sessionPolicy,
                        throttlePolicy = ThrottlePolicy(freeFailures = 5, initialDelayMillis = 1_000L, maximumDelayMillis = 1_000L, attemptTimeoutMillis = 300_000L),
                    ),
                ),
                "Throttle downgrade must be denied",
            )
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = cappedOperatorId,
                    operatorPolicy = cappedOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = ActivatedLocalPolicy(
                        scope = TEST_SCOPE,
                        actorId = cashierId,
                        revision = Revision(1),
                        grants = withinCeilingTarget.grants,
                        sessionPolicy = LocalSessionPolicy(16),
                        throttlePolicy = withinCeilingTarget.throttlePolicy,
                    ),
                ),
                "Session cap escalation above max(previous, operator) must be denied",
            )
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = cappedOperatorId,
                    operatorPolicy = cappedOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = ActivatedLocalPolicy(
                        scope = TEST_SCOPE,
                        actorId = cashierId,
                        revision = Revision(1),
                        grants = withinCeilingTarget.grants,
                        sessionPolicy = withinCeilingTarget.sessionPolicy,
                        throttlePolicy = withinCeilingTarget.throttlePolicy,
                        approvalPolicy = LocalApprovalPolicy(600_000L, emptySet()),
                    ),
                ),
                "Minting approvalPolicy when neither operator nor target held one must be denied",
            )
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = testId(996), // mismatched operatorId!
                    operatorPolicy = cappedOperatorPolicy,
                    previousPolicy = cashierInitialPolicy,
                    nextPolicy = withinCeilingTarget,
                ),
                "Mismatched operatorPolicy.actorId must be denied",
            )
            val seniorAdminPolicy = ActivatedLocalPolicy(
                scope = TEST_SCOPE,
                actorId = testId(995),
                revision = Revision(0),
                grants = listOf(
                    PermissionGrant(Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER), TEST_SCOPE, GrantEffect.ALLOW),
                    PermissionGrant(Permission(SecurityAction.MASTER_LIFECYCLE, PermissionVerb.ADMINISTER), TEST_SCOPE, GrantEffect.ALLOW),
                ),
                sessionPolicy = LocalSessionPolicy(2),
                throttlePolicy = ThrottlePolicy(),
            )
            assertFalse(
                BranchEmployeePolicyUpdateReviewV1.isPermitted(
                    scope = TEST_SCOPE,
                    operatorId = nonDelegableOperatorId,
                    operatorPolicy = nonDelegableOperatorPolicy,
                    previousPolicy = seniorAdminPolicy,
                    nextPolicy = ActivatedLocalPolicy(
                        scope = TEST_SCOPE,
                        actorId = testId(995),
                        revision = Revision(1),
                        grants = emptyList(),
                        sessionPolicy = seniorAdminPolicy.sessionPolicy,
                        throttlePolicy = seniorAdminPolicy.throttlePolicy,
                    ),
                ),
                "Junior sub-admin must not strip a Senior Admin holding RESTRICTED_ACTIONS not held by the sub-admin",
            )
            // (xiii) composeNextPolicy omits approvalPolicy when template has no APPROVE grants / self-approvals,
            //        and BranchRoleGrantTemplateV1 requires bounded targetIds for KITCHEN_TASK / RECOVERY_*.
            assertNull(nextCashierPolicy.approvalPolicy, "Cashier template without APPROVE grants must compose approvalPolicy = null")
            val kitchenStationId = testId(994)
            val kitchenGrant = BranchRoleGrantTemplateV1(
                action = SecurityAction.KITCHEN_TASK,
                verb = PermissionVerb.PERFORM,
                targetIds = setOf(kitchenStationId),
            ).toPermissionGrant(TEST_SCOPE, cashierId)
            assertEquals(setOf(kitchenStationId), kitchenGrant.targetIds)
            assertFailsWith<IllegalArgumentException> {
                BranchRoleGrantTemplateV1(SecurityAction.KITCHEN_TASK, PermissionVerb.PERFORM, targetIds = null)
            }
            assertFailsWith<IllegalArgumentException> {
                BranchRoleGrantTemplateV1(SecurityAction.RECOVERY_ACTIVATION, PermissionVerb.PERFORM, targetIds = null)
            }
            for (restricted in listOf(SecurityAction.RECOVERY_COPY, SecurityAction.SETUP_RESULT_READ, SecurityAction.SETUP_CHECKPOINTS_READ)) {
                val expandedRestricted = ActivatedLocalPolicy(
                    scope = TEST_SCOPE,
                    actorId = cashierId,
                    revision = Revision(1),
                    grants = listOf(PermissionGrant(Permission(restricted, PermissionVerb.PERFORM), TEST_SCOPE, GrantEffect.ALLOW)),
                    sessionPolicy = LocalSessionPolicy(1),
                    throttlePolicy = ThrottlePolicy(),
                )
                assertFalse(
                    BranchEmployeePolicyUpdateReviewV1.isPermitted(
                        scope = TEST_SCOPE,
                        operatorId = cappedOperatorId,
                        operatorPolicy = cappedOperatorPolicy,
                        previousPolicy = cashierInitialPolicy,
                        nextPolicy = expandedRestricted,
                    ),
                    "Restricted action $restricted must never be expanded onto another employee",
                )
            }

            // 4c. Branch Manager updates Cashier's policy (lowering session cap 2 -> 1 while 2 sessions are active!) -> APPLIED!
            val policyReqId = DomainId.random()
            val applied = assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.updateEmployeePolicy(managerCreds, policyReqId, nextCashierPolicy),
            )
            assertEquals(policyReqId, applied.eventId)
            // Idempotent replay with identical requestId + nextPolicy succeeds cleanly
            assertEquals(
                LocalCredentialAdministrationResult.Applied(policyReqId),
                endpoint.updateEmployeePolicy(managerCreds, policyReqId, nextCashierPolicy),
            )

            // 5. Lowering session cap 2 -> 1 immediately revoked BOTH prior active Cashier sessions!
            assertEquals(LocalSessionViewResult.Denied, endpoint.current(cashierCreds))
            assertEquals(LocalSessionViewResult.Denied, endpoint.current(cashierCreds2))
            // Cashier re-authenticates cleanly under Revision(1) with RETURN_ACCEPT granted!
            cashierTokensAfterCap = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(cashierConn, LocalLoginIdentifier("cashier.a"), "cash-pass-2026".toCharArray()),
            ).tokens
            val freshCashierCreds = LocalGatewayCredentials(cashierConn, cashierTokensAfterCap.access)
            val liveView = assertIs<LocalSessionViewResult.Current>(endpoint.current(freshCashierCreds)).view
            assertEquals(Revision(1), liveView.policy.revision)
            assertTrue(liveView.policy.grants.any { it.permission == Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM) && it.effect == GrantEffect.ALLOW })

            // 6. Cold Master reopen preserves BOTH the persisted role template AND Cashier's activated Revision(1) policy!
            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
            val dbPath = fixture.path
            fixture.close()

            val reopened = StoreFixture(path = dbPath)
            try {
                monoMs += 5_000L
                val reopenedDeps = LocalMasterSecurityDependencies(
                    protection = TestLocalStorageAead(storageRef, keyBytes),
                    storageKey = storageRef,
                    passwords = JvmLocalPasswordHasher(pepper, PasswordHashParameters()),
                    pepperReference = pepperRef,
                    entropy = LocalAuthenticationEntropy { out -> SecureRandom().nextBytes(out) },
                    environment = LocalAuthenticationEnvironment { LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, monoMs)) },
                    peers = LocalAuthenticatedPeerSource { id -> peerMap[id] },
                    maximumConcurrentAuthentication = 8,
                    provisioning = UnavailableLocalProvisioningAuthority,
                )
                val reopenedSecurity = LocalMasterSecurity(reopened.database, TEST_SCOPE, reopenedDeps)
                val reopenedStore = AtomicMasterStore(
                    reopened.database, TEST_SCOPE, TEST_AUTHORITY, listOf(roleWriteHandler),
                    reopenedSecurity.authorization, reopened.runtime, MasterClock { reopened.clockValue },
                    readHandlers = listOf(roleReadHandler),
                )
                val reopenedEndpoint = LocalMasterEndpoint(
                    store = reopenedStore,
                    principals = reopenedSecurity.principalFactory,
                    authentication = reopenedSecurity.authentication,
                    credentials = reopenedSecurity.credentials,
                    approvals = reopenedSecurity.createApprovalService(reopenedStore.approvalCommandPreparation()),
                    retirement = LocalMasterRetirement { },
                    watchdogDispatcher = Dispatchers.Default,
                    dispatcher = Dispatchers.Default,
                    workers = 1,
                    administration = reopenedSecurity.administration,
                )
                val reopenedCashierView = assertIs<LocalSessionViewResult.Current>(reopenedEndpoint.current(freshCashierCreds)).view
                assertEquals(Revision(1), reopenedCashierView.policy.revision)
                assertTrue(reopenedCashierView.policy.grants.any { it.permission == Permission(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM) })

                val readReq = StoredBytes(
                    LocalBranchRoleTemplateProfileV1.json.encodeToString<LocalBranchRoleTemplateReadRequestV1>(
                        LocalBranchRoleTemplateReadRequestV1.GetById(roleTemplateId),
                    ).encodeToByteArray(),
                )
                val readResp = assertIs<ReadReply.Data>(reopenedEndpoint.read(managerCreds, ReadRequest(LocalBranchRoleTemplateProfileV1.READ_QUERY, readReq)))
                val loaded = LocalBranchRoleTemplateProfileV1.json.decodeFromString<LocalBranchRoleTemplateReadResponseV1>(readResp.payload.copyBytes().decodeToString())
                assertEquals(1, loaded.templates.size)
                assertEquals(roleTemplateId, loaded.templates.single().templateId)
                assertFalse(loaded.templates.single().archived)
                assertNull(loaded.nextAfter)

                reopenedEndpoint.stopAccepting()
                reopenedEndpoint.awaitQuiescence()
            } finally {
                reopened.close()
            }
        } finally {
            managerTokens?.destroy()
            cashierTokens?.destroy()
            cashierTokens2?.destroy()
            cashierTokensAfterCap?.destroy()
            fixture.close()
        }
    }

    /**
     * Wave 1b (#728): Verifies live `RoomLocalAdministrationService.updateEmployeePolicy` on a
     * REAL self-owned native Master (`RoomRuntimeHistoryOwner != null`), including session-cap
     * revocation, non-escalation enforcement, and full cold-reopen `RuntimeHistoryScanner` replay.
     */
    @Test
    fun selfOwnedNativeMasterLiveUpdateEmployeePolicySurvivesColdReopen() = runBlocking {
        val root = Batch11Support.createPrivateTestRoot("ukkera-selfowned-live-policy-")
        val master = Batch11Support.MasterNode(root, delegableOwnerGrants = true)
        var cashierTokens1: LocalSessionTokens? = null
        var cashierTokens2: LocalSessionTokens? = null
        var cashierTokensAfter: LocalSessionTokens? = null
        var cashierTokensReopened: LocalSessionTokens? = null
        try {
            master.installAndOpen("wave1b-policy")
            val scope = master.coordinates.scope
            val deviceSet = setOf(master.coordinates.deviceId)
            val cashierId = Batch11Support.id()
            val cashierAccount = master.employeeAccount(
                actor = cashierId,
                login = "cashier.live",
                devices = deviceSet,
                actions = setOf(SecurityAction.ORDER_CREATE, SecurityAction.INVENTORY_QUANTITY_READ),
                maxSessions = 3,
            )
            val masterClient = master.service.originalLocalClient()
            val enrollReq = Batch11Support.id()
            val prep = Batch11Support.retryOnBusyAuthority("prepare enroll cashier.live") {
                masterClient.prepareEmployeeEnrollment(enrollReq, cashierAccount, true)
            }
            val approved = Batch11Support.retryOnBusyAuthority("approve enroll cashier.live") {
                masterClient.approveEmployeeEnrollment(prep, Batch11Support.HEAD_LOGIN, Batch11Support.HEAD_PASSWORD.toCharArray())
            }
            Batch11Support.retryOnBusyAdmin("provision cashier.live") {
                approved.provisionAccount(enrollReq, cashierAccount, Batch11Support.CASHIER_A_PASSWORD.toCharArray())
            }

            // Open 2 active sessions for cashier.live so lowering maxSessions 3 -> 1 exercises the 3-image [POLICY, ACCOUNT, AUTH_EVENT] path!
            val ep = checkNotNull(master.service.client)
            val localConn = checkNotNull(master.service.localConnectionId)
            cashierTokens1 = assertIs<LocalAuthenticationResult.Authenticated>(
                ep.signIn(localConn, LocalLoginIdentifier("cashier.live"), Batch11Support.CASHIER_A_PASSWORD.toCharArray()),
            ).tokens
            cashierTokens2 = assertIs<LocalAuthenticationResult.Authenticated>(
                ep.signIn(localConn, LocalLoginIdentifier("cashier.live"), Batch11Support.CASHIER_A_PASSWORD.toCharArray()),
            ).tokens
            val c1Creds = LocalGatewayCredentials(localConn, cashierTokens1.access)
            val c2Creds = LocalGatewayCredentials(localConn, cashierTokens2.access)

            val nextPolicy = master.employeePolicy(
                actor = cashierId,
                actions = setOf(SecurityAction.ORDER_CREATE, SecurityAction.INVENTORY_QUANTITY_READ, SecurityAction.ORDER_EDIT),
                maxSessions = 1,
                policyRevision = Revision(1),
            )
            val reqId = Batch11Support.id()
            master.withOwnerClient { endpoint, ownerCreds ->
                val adminEndpoint = assertIs<LocalMasterAdministrationClient>(endpoint)
                // Self-escalation is denied on self-owned Master too
                val selfPolicy = master.employeePolicy(
                    actor = master.coordinates.firstActorId,
                    actions = setOf(SecurityAction.ORDER_CREATE),
                    maxSessions = 4,
                    policyRevision = Revision(1),
                )
                assertEquals(
                    LocalCredentialAdministrationResult.Denied,
                    adminEndpoint.updateEmployeePolicy(ownerCreds, Batch11Support.id(), selfPolicy),
                )
                // Live Branch Manager policy update on self-owned Master -> APPLIED!
                val applied = assertIs<LocalCredentialAdministrationResult.Applied>(
                    adminEndpoint.updateEmployeePolicy(ownerCreds, reqId, nextPolicy),
                )
                assertEquals(reqId, applied.eventId)
                // Idempotent replay with same requestId -> APPLIED!
                assertEquals(
                    LocalCredentialAdministrationResult.Applied(reqId),
                    adminEndpoint.updateEmployeePolicy(ownerCreds, reqId, nextPolicy),
                )
            }

            // Prior 2 sessions must have been revoked when maxSessions dropped 3 -> 1!
            assertEquals(LocalSessionViewResult.Denied, ep.current(c1Creds))
            assertEquals(LocalSessionViewResult.Denied, ep.current(c2Creds))

            // Cashier re-signs in and sees Revision(1) + ORDER_EDIT!
            cashierTokensAfter = assertIs<LocalAuthenticationResult.Authenticated>(
                ep.signIn(localConn, LocalLoginIdentifier("cashier.live"), Batch11Support.CASHIER_A_PASSWORD.toCharArray()),
            ).tokens
            val freshCreds = LocalGatewayCredentials(localConn, cashierTokensAfter.access)
            val liveView = assertIs<LocalSessionViewResult.Current>(ep.current(freshCreds)).view
            assertEquals(Revision(1), liveView.policy.revision)
            assertTrue(liveView.policy.grants.any { it.permission == Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM) })

            // Cold-reopen the self-owned native Master (runs full RuntimeHistoryScanner replay over POLICY + ACCOUNT + AUTH_EVENT!)
            master.reopenCold()
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, master.service.mode.value)
            val reopenedEp = checkNotNull(master.service.client)
            val reopenedConn = checkNotNull(master.service.localConnectionId)
            cashierTokensReopened = assertIs<LocalAuthenticationResult.Authenticated>(
                reopenedEp.signIn(reopenedConn, LocalLoginIdentifier("cashier.live"), Batch11Support.CASHIER_A_PASSWORD.toCharArray()),
            ).tokens
            val reopenedView = assertIs<LocalSessionViewResult.Current>(
                reopenedEp.current(LocalGatewayCredentials(reopenedConn, cashierTokensReopened.access)),
            ).view
            assertEquals(Revision(1), reopenedView.policy.revision)
            assertTrue(reopenedView.policy.grants.any { it.permission == Permission(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM) })
        } finally {
            cashierTokens1?.destroy()
            cashierTokens2?.destroy()
            cashierTokensAfter?.destroy()
            cashierTokensReopened?.destroy()
            runCatching { master.close() }
            Batch11Support.deleteTree(root)
        }
    }
}
