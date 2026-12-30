package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.catalog.store.setup.*
import com.ukkera.pos.database.*
import com.ukkera.pos.database.setup.LocalSetupResultProfileV1
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlin.test.*

/**
 * Wave 12 Agent A2 regression tests:
 * 1. Bug #1 & #17: Setup configuration workflow chains WAREHOUSE -> TENDER -> SALES_ROUTE
 *    (never dropping External Tenders / Sales Stock Routes) and shows an accurate Setup notice.
 * 2. Asymmetric pending-ops leak fix: rejected SetupClosure commands are auto-archived in
 *    LocalClientIntentJournal once the terminal reply is durably remembered and returned.
 */
class Wave12GatewayAndSetupClosureFixesTest {
    private val wire = Json { encodeDefaults = true }
    private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
    private val actorId = DomainId.random()
    private val deviceId = DomainId.random()
    private val connectionId = DomainId.random()
    private val installationId = DomainId.random()
    private val recordedAt = UtcInstant.parseCanonical("2026-12-30T12:00:00Z")
    private val owner = LocalClientIdentity(scope, actorId, deviceId)
    private val binding = LocalSetupOriginalBindingV1(
        installationId, DomainId.random(), DomainId.random(), 1,
        PayloadDigest("a".repeat(64)), PayloadDigest("b".repeat(64)), PayloadDigest("c".repeat(64)),
    )

    @Test
    fun setupConfigurationWorkflowChainsWarehouseTenderSalesRouteAndShowsAccurateSetupNotice() = runTest {
        val whId = DomainId.random()
        val tenderId = DomainId.random()
        val routeId = DomainId.random()
        val endpoint = ConfigStubEndpoint(wire, scope, actorId, deviceId, recordedAt, mapOf(
            LocalConfigurationProfile.WAREHOUSE to LocalConfigurationPageV1(
                kind = LocalConfigurationProfile.WAREHOUSE,
                items = listOf(
                    LocalConfigurationListItemV1(
                        id = whId,
                        revision = Revision(1),
                        storageRevision = Revision(2),
                        code = null,
                        names = LocalNamesV1("Main Warehouse", "المخزن الرئيسي"),
                        active = true,
                    ),
                ),
                nextAfter = null,
            ),
            LocalConfigurationProfile.TENDER to LocalConfigurationPageV1(
                kind = LocalConfigurationProfile.TENDER,
                items = listOf(
                    LocalConfigurationListItemV1(
                        id = tenderId,
                        revision = Revision(1),
                        storageRevision = Revision(2),
                        code = null,
                        names = LocalNamesV1("Card Terminal", "جهاز البطاقة"),
                        active = true,
                    ),
                ),
                nextAfter = null,
            ),
            LocalConfigurationProfile.SALES_ROUTE to LocalConfigurationPageV1(
                kind = LocalConfigurationProfile.SALES_ROUTE,
                items = listOf(
                    LocalConfigurationListItemV1(
                        id = routeId,
                        revision = Revision(1),
                        storageRevision = Revision(2),
                        code = null,
                        names = LocalNamesV1("SUPERMARKET / COUNTER", "سوبر ماركت / كاشير"),
                        active = true,
                    ),
                ),
                nextAfter = null,
            ),
        ))
        val fullInstallation = LocalWorkflowInstallation(
            commands = setOf(LocalConfigurationProfile.COMMAND),
            reads = setOf(LocalConfigurationProfile.QUERY),
        )
        val lease = LocalWorkflowCredentialLease(
            LocalGatewayCredentials(connectionId, OpaqueCredential(ByteArray(32) { 3 })),
            { true },
        )
        val access = GatewayAccess(endpoint, lease, endpoint.view, fullInstallation)

        // Page 1: Warehouses -> next points to TENDER
        val whPage = configurationWorkflow(access, LocalWorkflowQuery(LocalWorkflow.SETUP))
        assertEquals(listOf(whId), whPage.records.map { it.reference.id })
        assertEquals("cfg|${LocalConfigurationProfile.TENDER}|-", whPage.nextCursor)
        val whNotice = assertNotNull(whPage.notice)
        assertFalse(whNotice.english.contains("receiving allowances", ignoreCase = true),
            "Bug #17 regression: Setup notice must not contain copy-pasted Purchasing receiving-allowance text")
        assertTrue(whNotice.english.contains("warehouses", ignoreCase = true))

        // Page 2: External Tenders -> next points to SALES_ROUTE
        val tenderPage = configurationWorkflow(access, LocalWorkflowQuery(LocalWorkflow.SETUP, cursor = whPage.nextCursor))
        assertEquals(listOf(tenderId), tenderPage.records.map { it.reference.id })
        assertEquals("cfg|${LocalConfigurationProfile.SALES_ROUTE}|-", tenderPage.nextCursor)

        // Page 3: Sales Stock Routes -> next is null
        val routePage = configurationWorkflow(access, LocalWorkflowQuery(LocalWorkflow.SETUP, cursor = tenderPage.nextCursor))
        assertEquals(listOf(routeId), routePage.records.map { it.reference.id })
        assertNull(routePage.nextCursor)

        // Restricted WAREHOUSE_ONLY profile still stops after WAREHOUSE (nextCursor == null)
        val warehouseOnly = LocalWorkflowInstallation.directoryOnly(LocalMasterRpcWorkflowProfile.WAREHOUSES)
        val whOnlyAccess = GatewayAccess(endpoint, lease, endpoint.view, warehouseOnly)
        val whOnlyPage = configurationWorkflow(whOnlyAccess, LocalWorkflowQuery(LocalWorkflow.SETUP))
        assertNull(whOnlyPage.nextCursor)
    }

    @Test
    fun rejectedSetupClosureCommandIsAutoAcknowledgedAndDoesNotLeakIntoPendingQueue() = runTest {
        val journal = TrackingJournal(owner)
        val endpoint = RejectingSetupEndpoint(scope, actorId, deviceId, recordedAt)
        val installation = LocalWorkflowInstallation(
            commands = setOf(
                LocalSetupResultProfileV1.ACKNOWLEDGE,
                LocalSetupResultProfileV1.GO_LIVE,
                LocalSetupCheckpointProfileV1.CONFIGURE,
            ),
            reads = setOf(LocalSetupResultProfileV1.READ, LocalSetupCheckpointProfileV1.READ),
        )
        val credentials = LocalWorkflowCredentialSource {
            LocalWorkflowCredentialLease(LocalGatewayCredentials(connectionId, OpaqueCredential(ByteArray(32) { 5 })), { true })
        }
        val gateway = LocalEndpointSetupClosureGateway(endpoint, journal, credentials, installation, installationId, binding)

        val opId = OperationId.random()
        val result = assertIs<LocalSetupMutationResult.Recorded>(
            gateway.configure(
                opId,
                LocalSetupConfigurationInput(
                    expectedRevision = Revision(0),
                    currencyCode = "EGP",
                    timeZone = "Africa/Cairo",
                    businessDayCutoffMinute = 0,
                    legalName = "Synthetic Branch",
                    taxRegistrationId = null,
                    taxRegistrationAbsent = true,
                ),
            ),
        )
        assertFalse(result.committed)
        assertEquals("setup.already_configured", result.code)
        assertTrue(opId in journal.acknowledged,
            "Terminal rejected setup closure command must be auto-archived so it does not poison unrelated workflow tabs")
        val remaining = assertIs<JournalRead.Value<List<StoredClientIntentV1>>>(journal.pending()).value
        assertTrue(remaining.isEmpty(), "Rejected setup closure command leaked into pending journal")
    }

    private class TrackingJournal(owner: LocalClientIdentity) : LocalClientIntentJournal(owner) {
        private val items = linkedMapOf<OperationId, StoredClientIntentV1>()
        val acknowledged = mutableSetOf<OperationId>()
        override suspend fun find(operationId: OperationId): JournalRead<StoredClientIntentV1?> =
            JournalRead.Value(items[operationId])
        override suspend fun pending(): JournalRead<List<StoredClientIntentV1>> =
            JournalRead.Value(items.values.filter { !it.acknowledged })
        override suspend fun stage(intent: StoredClientIntentV1): JournalWrite {
            items[intent.operationId] = intent
            return JournalWrite.DURABLE
        }
        override suspend fun markDispatched(operationId: OperationId): JournalWrite = JournalWrite.DURABLE
        override suspend fun remember(operationId: OperationId, result: StoredKernelResultV1): JournalWrite {
            val existing = items[operationId] ?: return JournalWrite.UNAVAILABLE
            items[operationId] = existing.copy(recorded = result)
            return JournalWrite.DURABLE
        }
        override suspend fun acknowledge(operationId: OperationId, result: StoredKernelResultV1): JournalWrite {
            val existing = items[operationId] ?: return JournalWrite.UNAVAILABLE
            items[operationId] = existing.copy(recorded = result, acknowledged = true)
            acknowledged += operationId
            return JournalWrite.DURABLE
        }
        override suspend fun close() = Unit
    }

    private class ConfigStubEndpoint(
        private val wire: Json,
        scope: BranchScope,
        actorId: DomainId,
        deviceId: DomainId,
        private val recordedAt: UtcInstant,
        private val pages: Map<String, LocalConfigurationPageV1>,
    ) : LocalMasterClient {
        override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
        private val policy = ActivatedLocalPolicy(
            scope, actorId, Revision(1),
            listOf(
                PermissionGrant(Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, actorId, null, null),
                PermissionGrant(Permission(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.ADMINISTER), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, actorId, null, null),
                PermissionGrant(Permission(SecurityAction.TENDER_CONFIGURE, PermissionVerb.ADMINISTER), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, actorId, null, null),
            ),
            LocalSessionPolicy(), ThrottlePolicy(),
        )
        val view = LocalSessionView(
            actorId, scope, deviceId, DomainId.random(), SessionGeneration(1),
            LocalLoginIdentifier("owner"), policy,
            MonotonicMoment(DomainId.random(), 1_000), MonotonicMoment(DomainId.random(), 60_000),
        )
        override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = LocalAuthenticationResult.Unavailable
        override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
        override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
        override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Unavailable
        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest) = error("unused")
        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) = error("unused")
        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest): ReadReply {
            val query = LocalConfigurationCodec.decodeQuery(request.payload)
            val page = pages[query.kind] ?: LocalConfigurationPageV1(query.kind, emptyList(), nextAfter = null)
            val bytes = StoredBytes(wire.encodeToString(LocalConfigurationPageV1.serializer(), page).encodeToByteArray())
            return ReadReply.Data(bytes, Revision(1), recordedAt)
        }
    }

    private class RejectingSetupEndpoint(
        scope: BranchScope,
        private val actorId: DomainId,
        deviceId: DomainId,
        private val recordedAt: UtcInstant,
    ) : LocalMasterClient {
        override val health: StateFlow<LocalMasterEndpointHealth> = MutableStateFlow(LocalMasterEndpointHealth.ACTIVE)
        private val policy = ActivatedLocalPolicy(
            scope, actorId, Revision(1),
            listOf(
                PermissionGrant(Permission(SecurityAction.SETUP_CONFIGURATION_SETTLE, PermissionVerb.ADMINISTER), scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.OWN_ONLY, actorId, null, null),
            ),
            LocalSessionPolicy(), ThrottlePolicy(),
        )
        private val view = LocalSessionView(
            actorId, scope, deviceId, DomainId.random(), SessionGeneration(1),
            LocalLoginIdentifier("owner"), policy,
            MonotonicMoment(DomainId.random(), 1_000), MonotonicMoment(DomainId.random(), 60_000),
        )
        override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = LocalAuthenticationResult.Unavailable
        override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
        override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Current(view)
        override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Unavailable
        override suspend fun read(credentials: LocalGatewayCredentials, request: ReadRequest) = ReadReply.Unavailable(ReadFailure.UNKNOWN_QUERY)
        override suspend fun lookup(credentials: LocalGatewayCredentials, identity: OperationIdentity) =
            LookupReply.AbsentAtCurrentWriter(identity.operationId)
        override suspend fun execute(credentials: LocalGatewayCredentials, request: MutationRequest): MutationReply =
            MutationReply.Recorded(
                request.operationId, actorId, committed = false, code = "setup.already_configured",
                result = StoredBytes("{}".encodeToByteArray()),
                authorityEpoch = Revision(1), sequence = JournalSequence(1),
                recordedAt = recordedAt, replayed = false,
            )
    }
}
