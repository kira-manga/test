package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.catalog.store.LocalActivateInitialBranchActivityV1
import com.ukkera.pos.catalog.store.LocalBranchActivityCodecV1
import com.ukkera.pos.catalog.store.LocalCompanyActivityPublicationCodecV1
import com.ukkera.pos.catalog.store.LocalPublishedCompanyActivityProfileV1
import com.ukkera.pos.catalog.store.readNativeCompanyActivityProfile
import com.ukkera.pos.catalog.store.setup.LocalSetupCatalogImportCompleteRequestV1
import com.ukkera.pos.catalog.store.setup.LocalSetupCheckpointCodecV1
import com.ukkera.pos.catalog.store.setup.LocalSetupCheckpointTargetV1
import com.ukkera.pos.catalog.store.setup.LocalSetupConfigurationRequestV1
import com.ukkera.pos.catalog.store.setup.LocalSetupEnvironmentV1
import com.ukkera.pos.catalog.store.setup.LocalSetupFiscalIdentityV1
import com.ukkera.pos.catalog.store.setup.LocalSetupImportModeV1
import com.ukkera.pos.catalog.store.setup.LocalSetupOpeningChoiceV1
import com.ukkera.pos.catalog.store.setup.LocalSetupOpeningCompleteRequestV1
import com.ukkera.pos.catalog.store.setup.LocalSetupOriginalBindingV1
import com.ukkera.pos.catalog.store.toNativeCompanyActivityProposal
import com.ukkera.pos.database.setup.LocalSetupResultCodecV1
import com.ukkera.pos.database.setup.LocalSetupResultProfileV1
import com.ukkera.pos.database.setup.LocalSetupResultProjectionV1
import com.ukkera.pos.database.setup.LocalSetupSavedOriginalResultV1
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import java.nio.file.Path
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Assume.assumeTrue

/** Self-authored setup delivery/go-live supporting case. Actual original native and Room on Linux. */
class SetupDeliveryGoLiveNativeSupportingTest {
    @Test fun goLiveWithoutDeliveryAckKeepsBothOriginalsAndTheResponsibleOwnerAcrossReopen() = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(180_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("setup-delivery")
            try {
                fixture.install()
                val original = fixture.original()
                val coords = fixture.master.coordinates
                val body = LocalSetupResultCodecV1.encodeRequest(coords.installationId)
                val read = ReadRequest(LocalSetupResultProfileV1.READ, body)
                val ack = MutationRequest(OperationId.random(), LocalSetupResultProfileV1.ACKNOWLEDGE, body)
                val goLive = MutationRequest(OperationId.random(), LocalSetupResultProfileV1.GO_LIVE, body)
                val tooEarly = MutationRequest(OperationId.random(), goLive.command, body)
                val deniedAck = MutationRequest(OperationId.random(), ack.command, body)
                val deniedGoLive = MutationRequest(OperationId.random(), goLive.command, body)
                val extraAck = MutationRequest(OperationId.random(), ack.command, body)
                val extraGoLive = MutationRequest(OperationId.random(), goLive.command, body)

                enrollReadOnly(fixture, original)
                withSession(original, "setup.viewer", VIEWER_SECRET) { endpoint, credentials ->
                    val projection = readSetup(endpoint, credentials, read)
                    assertNull(projection.acknowledgement)
                    assertNull(projection.goLive)
                    assertDenied(endpoint.execute(credentials, deniedAck), DeferredReason.AUTHORIZATION_DENIED)
                    assertDenied(endpoint.execute(credentials, deniedGoLive), DeferredReason.AUTHORIZATION_DENIED)
                }
                activateResponsibleOwnerPolicy(fixture, original)

                lateinit var saved: LocalSetupSavedOriginalResultV1
                lateinit var liveResult: MutationReply.Recorded
                lateinit var ackResult: MutationReply.Recorded
                withSession(original, "owner.one", LanGenuineProcessEndpoint.OWNER_PASSWORD) { endpoint, credentials ->
                    val initial = readSetup(endpoint, credentials, read)
                    saved = initial.original
                    assertEquals(coords.installationId, saved.installationId)
                    assertNull(initial.acknowledgement)
                    assertNull(initial.goLive)
                    assertFalse(initial.prerequisites.all { it.settled })
                    assertDenied(endpoint.execute(credentials, tooEarly), DeferredReason.CURRENT_SOURCE_UNAVAILABLE)

                    settleConfiguration(original, saved, endpoint, credentials)
                    val ready = readSetup(endpoint, credentials, read)
                    assertTrue(ready.prerequisites.all { it.settled })
                    assertNull(ready.acknowledgement)
                    assertNull(ready.goLive)

                    liveResult = committed(endpoint, credentials, goLive)
                    val live = readSetup(endpoint, credentials, read)
                    assertNull(live.acknowledgement)
                    val fact = assertNotNull(live.goLive)
                    assertEquals(coords.firstActorId, fact.actorId)
                    assertEquals(Revision(1), fact.policyRevision)
                    assertEquals(goLive.operationId, fact.operationId)
                    assertEquals(liveResult.recordedAt, fact.occurredAt)

                    ackResult = committed(endpoint, credentials, ack)
                    val displayed = readSetup(endpoint, credentials, read)
                    val delivered = assertNotNull(displayed.acknowledgement)
                    assertEquals(coords.firstActorId, delivered.actorId)
                    assertEquals(Revision(1), delivered.policyRevision)
                    assertEquals(ack.operationId, delivered.operationId)
                    assertEquals(ackResult.recordedAt, delivered.acknowledgedAt)
                    assertEquals(fact, displayed.goLive)
                    assertEquals(saved, displayed.original)
                    assertIs<MutationReply.IdentityConflict>(endpoint.execute(credentials,
                        MutationRequest(ack.operationId, ack.command, LocalSetupResultCodecV1.encodeRequest(DomainId.random()))))
                    assertDenied(endpoint.execute(credentials, extraAck), DeferredReason.CURRENT_SOURCE_UNAVAILABLE)
                    assertDenied(endpoint.execute(credentials, extraGoLive), DeferredReason.CURRENT_SOURCE_UNAVAILABLE)
                    requireSameOriginal(liveResult, endpoint.execute(credentials, goLive))
                    requireSameOriginal(ackResult, endpoint.execute(credentials, ack))
                }

                val exact = listOf(goLive to liveResult, ack to ackResult)
                val nonrecorded = listOf(tooEarly, deniedAck, deniedGoLive, extraAck, extraGoLive)
                val before = fixture.data()
                fixture.cold(emptyList(), before) { reopened ->
                    // Treat settled replies only as an oracle. A fresh caller brings the original IDs and bodies.
                    withSession(reopened, "owner.one", LanGenuineProcessEndpoint.OWNER_PASSWORD) { endpoint, credentials ->
                        for ((request, result) in exact) {
                            val identity = OperationIdentity(coords.scope.branchId, request.operationId, coords.firstActorId,
                                1, semanticDigest(coords.scope, coords.firstActorId, request.command, request.payload).value)
                            requireSameOriginal(result, assertIs<LookupReply.Found>(endpoint.lookup(credentials, identity)).result)
                            requireSameOriginal(result, endpoint.execute(credentials, request))
                        }
                        val recovered = readSetup(endpoint, credentials, read)
                        assertEquals(saved, recovered.original)
                        assertEquals(LocalSetupResultCodecV1.decodeOutcome(liveResult.result).goLive, recovered.goLive)
                        assertEquals(LocalSetupResultCodecV1.decodeOutcome(ackResult.result).acknowledgement, recovered.acknowledgement)
                    }
                    withSession(reopened, "setup.viewer", VIEWER_SECRET) { endpoint, credentials ->
                        assertDenied(endpoint.execute(credentials, ack), DeferredReason.AUTHORIZATION_DENIED)
                        assertDenied(endpoint.execute(credentials, goLive), DeferredReason.AUTHORIZATION_DENIED)
                    }
                }
                requireExactEffects(fixture.root, exact.map { it.first }, nonrecorded)
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    private suspend fun enrollReadOnly(f: DeviceReadmissionNativeEffectsSupportingTest.Fixture, original: AndroidOriginalLocalClient) {
        val request = DomainId.random()
        val definition = f.master.account(DomainId.random(), "setup.viewer", setOf(SecurityAction.SETUP_RESULT_READ),
            setOf(f.master.coordinates.deviceId))
        val prepared = original.prepareEmployeeEnrollment(request, definition, true).value()
        val approval = original.approveEmployeeEnrollment(prepared, HEAD_LOGIN, HEAD_SECRET.toCharArray()).value()
        assertIs<LocalCredentialAdministrationResult.Applied>(approval.provisionAccount(request, definition, VIEWER_SECRET.toCharArray()))
    }

    private suspend fun activateResponsibleOwnerPolicy(f: DeviceReadmissionNativeEffectsSupportingTest.Fixture,
        original: AndroidOriginalLocalClient,
    ) {
        val admin = setOf(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, SecurityAction.SETUP_CONFIGURATION_SETTLE,
            SecurityAction.SETUP_CATALOG_IMPORT_SETTLE, SecurityAction.SETUP_OPENING_SETTLE)
        val actions = admin + setOf(SecurityAction.SETUP_RESULT_READ, SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE,
            SecurityAction.SETUP_BUSINESS_GO_LIVE, SecurityAction.OPERATION_RESULT_RECOVERY)
        val coords = f.master.coordinates
        val selected = f.master.account(coords.firstActorId, "owner.one", actions, setOf(coords.deviceId), admin).policy
        val next = ActivatedLocalPolicy(selected.scope, selected.actorId, Revision(1), selected.grants,
            selected.sessionPolicy, selected.throttlePolicy, selected.approvalPolicy)
        val prepared = original.prepareEmployeePolicy(DomainId.random(), next).value()
        val approved = original.approveEmployeePolicy(prepared, HEAD_LOGIN, HEAD_SECRET.toCharArray()).value()
        assertIs<LocalCredentialAdministrationResult.Applied>(original.activateEmployeePolicy(approved, next))
    }

    private suspend fun settleConfiguration(original: AndroidOriginalLocalClient, saved: LocalSetupSavedOriginalResultV1,
        endpoint: LocalMasterClient, credentials: LocalGatewayCredentials,
    ) {
        val publications = assertNotNull(original.originalBusinessPublications())
        val activity = LocalPublishedCompanyActivityProfileV1(CompanyScope(saved.organizationId, saved.companyId),
            DomainId.random(), DomainId.random(), Revision(1), setOf(LocalSalesActivity.CLOTHING))
        val prepared = publications.prepare(activity.toNativeCompanyActivityProposal()).value()
        val signed = publications.approve(publications.review(prepared.originalActionId).value(), HEAD_LOGIN,
            HEAD_SECRET.toCharArray()).value().readNativeCompanyActivityProfile()
        committed(endpoint, credentials, LocalBranchActivityCodecV1.activateInitial(OperationId.random(),
            LocalActivateInitialBranchActivityV1(LocalCompanyActivityPublicationCodecV1.signedPublication(signed))))
        val target = LocalSetupCheckpointTargetV1(LocalSetupOriginalBindingV1(saved.installationId, saved.originalRequestId,
            saved.issuedAttemptId, saved.attemptSequence, saved.definitionDigest, saved.genesisDigest, saved.receiptDigest),
            LocalSetupEnvironmentV1.LIVE)
        committed(endpoint, credentials, LocalSetupCheckpointCodecV1.configure(OperationId.random(),
            LocalSetupConfigurationRequestV1(target, Revision(0), Currency.EGP, "Africa/Cairo", 0,
                LocalSetupFiscalIdentityV1("Synthetic Setup Company", taxRegistrationAbsent = true))))
        committed(endpoint, credentials, LocalSetupCheckpointCodecV1.completeCatalogImport(OperationId.random(),
            LocalSetupCatalogImportCompleteRequestV1(target, LocalSetupImportModeV1.EXPLICIT_NO_IMPORT, 0)))
        // The fresh fixture has no inventory or open floats. The authorized operator explicitly selects zero.
        committed(endpoint, credentials, LocalSetupCheckpointCodecV1.completeOpening(OperationId.random(),
            LocalSetupOpeningCompleteRequestV1(target, LocalSetupOpeningChoiceV1.EXPLICIT_ZERO, 0,
                floatChoice = LocalSetupOpeningChoiceV1.EXPLICIT_ZERO, expectedFloatRowCount = 0)))
    }

    private suspend fun <T> withSession(original: AndroidOriginalLocalClient, login: String, secret: String,
        block: suspend (LocalMasterClient, LocalGatewayCredentials) -> T,
    ): T {
        val endpoint = original.client
        val connection = original.peer.connectionId
        val loginResult = assertIs<LocalAuthenticationResult.Authenticated>(endpoint.signIn(connection,
            LocalLoginIdentifier(login), secret.toCharArray()))
        val credentials = LocalGatewayCredentials(connection, loginResult.tokens.access)
        try { return block(endpoint, credentials) }
        finally {
            try { assertEquals(LocalSignOutResult.Revoked, endpoint.logout(credentials)) }
            finally { loginResult.tokens.destroy() }
        }
    }

    private suspend fun readSetup(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials, request: ReadRequest):
        LocalSetupResultProjectionV1 = LocalSetupResultCodecV1.decodeProjection(
        assertIs<ReadReply.Data>(endpoint.read(credentials, request)).payload)

    private suspend fun committed(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials, request: MutationRequest):
        MutationReply.Recorded = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, request),
        request.command.name).also { assertTrue(it.committed); assertFalse(it.replayed) }

    private fun assertDenied(result: MutationReply, reason: DeferredReason) =
        assertEquals(reason, assertIs<MutationReply.Deferred>(result).reason)

    private fun requireSameOriginal(expected: MutationReply.Recorded, actual: MutationReply) {
        val retained = assertIs<MutationReply.Recorded>(actual)
        assertTrue(retained.committed)
        assertTrue(retained.replayed)
        assertEquals(expected.operationId, retained.operationId)
        assertEquals(expected.originalActorId, retained.originalActorId)
        assertEquals(expected.result, retained.result)
        assertEquals(expected.sequence, retained.sequence)
        assertEquals(expected.authorityEpoch, retained.authorityEpoch)
        assertEquals(expected.recordedAt, retained.recordedAt)
    }

    private fun requireExactEffects(root: Path, recorded: List<MutationRequest>, absent: List<MutationRequest>) {
        val file = root.resolve("master/native-data/ukkera-self-owned-target-v1/database/master.db")
        BundledSQLiteDriver().open(file.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { sql ->
            for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
                for (request in recorded + absent) sql.prepare("SELECT COUNT(*) FROM " + table + " WHERE operationId=?").use {
                    it.bindText(1, request.operationId.value)
                    assertTrue(it.step())
                    assertEquals(if (request in recorded) 1L else 0L, it.getLong(0), table)
                }
            }
        }
    }

    private inline fun <reified T> LocalCompanyAuthorityResult<T>.value(): T =
        assertIs<LocalCompanyAuthorityResult.Value<T>>(this).value

    private companion object {
        const val HEAD_LOGIN = "head.one"
        const val HEAD_SECRET = "synthetic-head-pass-2026"
        const val VIEWER_SECRET = "synthetic-setup-viewer-2026"
    }
}
