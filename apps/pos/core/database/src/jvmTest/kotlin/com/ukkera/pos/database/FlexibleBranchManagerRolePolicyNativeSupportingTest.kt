package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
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
    }
}
