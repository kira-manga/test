package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowPage
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.database.*
import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.lang.reflect.Proxy
import kotlin.test.*
import kotlinx.coroutines.runBlocking

/** Self-authored scheduling controls with a controlled read port, separate from installed acceptance. */
class CheckoutProjectionSchedulingSupportingTest {
    @Test fun defersOnlyTheNextReadAndResumesBothSelectors(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed()
            val original = fixture.retained
            fixture.afterPull = { fixture.polling = false }
            assertNull(fixture.poll())
            assertEquals(fixture.selectorPayloads.take(1), fixture.pulled)
            assertSame(original, fixture.retained)
            assertNull(fixture.poll())
            assertEquals(fixture.selectorPayloads.take(1), fixture.pulled)

            fixture.pulled.clear()
            fixture.afterPull = {}
            fixture.polling = true
            assertNull(fixture.poll())
            assertEquals(fixture.selectorPayloads, fixture.pulled)
            assertSame(original, fixture.retained)
        } finally { fixture.lease.destroy() }
    }

    @Test fun acceptedReadDenialStillPropagatesDuringDeferral(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed()
            fixture.afterPull = { fixture.polling = false }
            fixture.deny = true
            val failure = assertFailsWith<GatewayFailure> { fixture.poll() }
            assertEquals(LocalServiceProblem.DENIED, failure.problem)
            assertEquals(fixture.selectorPayloads.take(1), fixture.pulled)
        } finally { fixture.lease.destroy() }
    }

    @Test fun discoveryPreservesAnExistingDenialBeforeDeferringAnotherRead(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.denyFirstDiscovery = true
            val failure = assertFailsWith<GatewayFailure> { fixture.poll() }
            assertEquals(LocalServiceProblem.DENIED, failure.problem)
            assertNull(fixture.retained)
            assertEquals(1, fixture.discovered)
        } finally { fixture.lease.destroy() }
    }

    @Test fun knownPaidSaleUsesExactlyOneAuthenticatedBatch(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.readPaidSale()
            assertEquals(0, fixture.discovered)
            val expected = fixture.paidSale.query to fixture.paidSale.payload
            assertEquals(listOf(listOf(expected)), fixture.batches)
            val retained = assertNotNull(fixture.retained).pages.single().selection()
            assertEquals(expected, retained.query to retained.payload)
        } finally { fixture.lease.destroy() }
    }

    @Test fun knownPaidSaleDoesNotRetainARefusedBatch(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.denyBatch = true
            val failure = assertFailsWith<GatewayFailure> { fixture.readPaidSale() }
            assertEquals(LocalServiceProblem.DENIED, failure.problem)
            val expected = fixture.paidSale.query to fixture.paidSale.payload
            assertEquals(listOf(listOf(expected)), fixture.batches)
            assertEquals(0, fixture.discovered)
            assertNull(fixture.retained)
        } finally { fixture.lease.destroy() }
    }

    @Test fun masterLocalOnlyReadFallsBackDirectlyOnlyOnUnrestrictedMasterCohost(): Unit = runBlocking {
        val masterOnly = ReadRequest(ReadKey("local.master.only.projection", 1), StoredBytes(byteArrayOf(9)))
        val fixture = Fixture(allowMasterLocalOnlyFallback = true, extraReads = setOf(masterOnly.query), directFallback = masterOnly)
        try {
            fixture.readPaidSale()
            assertNotNull(fixture.retained)
            val beforeBatchCount = fixture.batches.size
            val beforeDiscovered = fixture.discovered
            var directReads = 0
            val page = fixture.readMasterLocalOnly { reading, selected ->
                val reply = reading.read(masterOnly)
                directReads++
                assertEquals(masterOnly.payload, reply.payload)
                LocalWorkflowPage(selected.workflow, emptyList(), emptyList())
            }
            assertEquals(LocalWorkflow.ORDERS, page.workflow)
            assertEquals(1, directReads)
            assertEquals(beforeBatchCount, fixture.batches.size)
            assertEquals(beforeDiscovered, fixture.discovered)
            assertNull(fixture.retained)
            assertNull(fixture.pollMasterLocalOnly { reading, selected ->
                reading.read(masterOnly)
                LocalWorkflowPage(selected.workflow, emptyList(), emptyList())
            })
        } finally { fixture.lease.destroy() }

        val restricted = Fixture(
            allowMasterLocalOnlyFallback = true,
            installationOverride = LocalWorkflowInstallation.remoteBusiness(),
        )
        try {
            val failure = assertFailsWith<GatewayFailure> {
                restricted.readMasterLocalOnly { reading, selected ->
                    reading.read(masterOnly)
                    LocalWorkflowPage(selected.workflow, emptyList(), emptyList())
                }
            }
            assertEquals(LocalServiceProblem.NOT_IMPLEMENTED, failure.problem)
            assertEquals(0, restricted.discovered)
            assertNull(restricted.retained)
        } finally { restricted.lease.destroy() }
    }

    @Test fun staleRegressedSnapshotCannotOverwriteNewerCommittedReadView(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.snapshotSequence = JournalSequence(5)
            fixture.seed()
            val committed = checkNotNull(fixture.retained)
            assertEquals(JournalSequence(5), committed.pages.first().snapshot().cursor.sequence)

            // Delivering a regressed snapshot on pull must fail closed without overwriting the committed batch.
            fixture.pullSnapshotSequence = JournalSequence(2)
            val pullFailure = assertFailsWith<GatewayFailure> { fixture.poll() }
            assertEquals(LocalServiceProblem.STORAGE_UNCERTAIN, pullFailure.problem)
            assertEquals(committed, fixture.retained)

            // Delivering a regressed snapshotBatch on read must likewise fail closed without overwriting.
            fixture.pullSnapshotSequence = null
            fixture.snapshotSequence = JournalSequence(2)
            val readFailure = assertFailsWith<GatewayFailure> { fixture.seed() }
            assertEquals(LocalServiceProblem.STORAGE_UNCERTAIN, readFailure.problem)
            assertEquals(committed, fixture.retained)
        } finally { fixture.lease.destroy() }
    }

    @Test fun rootReadRetriesWhenSnapshotBatchEncountersConcurrentCursorExpired(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.expireBatchCount = 1
            val page = fixture.seed()
            assertEquals(LocalWorkflow.ORDERS, page.workflow)
            assertEquals(2, fixture.batches.size)
            assertEquals(JournalSequence(1), checkNotNull(fixture.retained).pages.first().snapshot().cursor.sequence)
        } finally { fixture.lease.destroy() }
    }

    @Test fun paginatedReadFailsClosedImmediatelyOnSnapshotBatchCursorExpired(): Unit = runBlocking {
        val fixture = Fixture()
        try {
            fixture.seed()
            val rootBatches = fixture.batches.size
            fixture.expireBatchCount = 1
            val failure = assertFailsWith<GatewayFailure> { fixture.readPaginated("page-2") }
            assertEquals(LocalServiceProblem.READ_RESTART_REQUIRED, failure.problem)
            assertEquals(rootBatches + 1, fixture.batches.size)
        } finally { fixture.lease.destroy() }
    }

    private class Fixture(
        allowMasterLocalOnlyFallback: Boolean = false,
        extraReads: Set<ReadKey> = emptySet(),
        installationOverride: LocalWorkflowInstallation? = null,
        private val directFallback: ReadRequest? = null,
    ) : LocalMasterChangesClient, LocalMasterChangesBatchClient {
        private val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        private val identity = LocalClientIdentity(scope, DomainId.random(), DomainId.random())
        private val clock = MonotonicMoment(DomainId.random(), 10_000)
        private val now = UtcInstant.parseCanonical("2026-08-01T12:00:00Z")
        private val policy = Revision(1)
        private val view = LocalSessionView(identity.actorId, scope, identity.deviceId, DomainId.random(),
            SessionGeneration(1), LocalLoginIdentifier("synthetic-cashier"),
            ActivatedLocalPolicy(scope, identity.actorId, policy, emptyList(), LocalSessionPolicy(), ThrottlePolicy()),
            clock, clock.copy(elapsedMillis = 20_000))
        private val profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS
        private val authority = AuthorityIdentity(DomainId.random(), identity.deviceId, Revision(1))
        private val journalDigest = sha256(byteArrayOf(0))
        val selectors = List(2) { ReadRequest(ReadKey("checkout.preview.control", 1), StoredBytes(byteArrayOf(it.toByte()))) }
        private val saleId = DomainId.random()
        val paidSale = paidSaleReadRequest(saleId)
        val batches = mutableListOf<List<Pair<ReadKey, StoredBytes>>>()
        var denyBatch = false
        var expireBatchCount = 0
        // The coordinator supplies its protected read override; direct endpoint.read is allowed only when directFallback is configured.
        private val endpoint = Proxy.newProxyInstance(LocalMasterClient::class.java.classLoader,
            arrayOf(LocalMasterClient::class.java)) { _, method, args ->
            if (method.name == "read" && directFallback != null) {
                val request = args[1] as ReadRequest
                if (request.query == directFallback.query && request.payload == directFallback.payload) {
                    return@newProxyInstance ReadReply.Data(directFallback.payload, Revision(1), now)
                }
            }
            error("Unexpected ${method.name}")
        } as LocalMasterClient
        val lease = LocalWorkflowCredentialLease(LocalGatewayCredentials(DomainId.random(), OpaqueCredential(ByteArray(16)))) { true }
        private val access = GatewayAccess(
            endpoint, lease, view,
            installationOverride ?: LocalWorkflowInstallation(emptySet(), (selectors + paidSale).map { it.query }.toSet() + extraReads),
        )
        private val query = LocalWorkflowQuery(LocalWorkflow.ORDERS)
        var retained: StoredClientReadViewBatchV1? = null
        val selectorPayloads = selectors.map { it.payload }
        val pulled = mutableListOf<StoredBytes>()
        var afterPull: () -> Unit = {}
        var polling = true
        var deny = false
        var denyFirstDiscovery = false
        var discovered = 0
        var snapshotSequence = JournalSequence(1)
        var pullSnapshotSequence: JournalSequence? = null
        private val coordinator = LocalWorkflowReadViewCoordinator(this, object : LocalClientReadViewStore(identity) {
            override suspend fun load() = JournalRead.Value(retained)
            override suspend fun replace(batch: StoredClientReadViewBatchV1?): JournalWrite {
                retained = batch
                return JournalWrite.DURABLE
            }
            override suspend fun close() = Unit
        }, profile, allowMasterLocalOnlyFallback = allowMasterLocalOnlyFallback)

        private suspend fun render(
            reading: GatewayAccess,
            query: LocalWorkflowQuery,
        ): LocalWorkflowPage {
            for ((index, selection) in selectors.withIndex()) {
                if (denyFirstDiscovery && index == 0) {
                    // A partial mapper may try a second selector after an initial refusal.
                    try { reading.read(selection) } catch (_: GatewayFailure) { }
                } else reading.read(selection)
            }
            return LocalWorkflowPage(query.workflow, emptyList(), emptyList())
        }

        suspend fun readPaidSale() = coordinator.read(access, query.copy(search = "sale:${saleId.value}")) { reading, selected ->
            assertEquals(paidSale.payload, reading.read(paidSale).payload)
            LocalWorkflowPage(selected.workflow, emptyList(), emptyList())
        }

        suspend fun readMasterLocalOnly(render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage) =
            coordinator.read(access, query.copy(search = "reassign:${saleId.value}"), render)

        suspend fun pollMasterLocalOnly(render: suspend (GatewayAccess, LocalWorkflowQuery) -> LocalWorkflowPage) =
            coordinator.poll(access, query.copy(search = "reassign:${saleId.value}"), render) { polling }

        suspend fun seed() = coordinator.read(access, query, ::render)
        suspend fun readPaginated(cursor: String) = coordinator.read(access, query.copy(cursor = cursor), ::render)
        suspend fun poll() = coordinator.poll(access, query, ::render) { polling }

        override suspend fun snapshot(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest, expectedCut: LocalMasterChangeCursorV1?): LocalMasterChangesReplyV1 {
            discovered++
            if (denyFirstDiscovery) {
                polling = false
                return LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            }
            return snapshotFor(profile, selection)
        }

        private fun snapshotFor(profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest, sequence: JournalSequence = snapshotSequence): LocalMasterChangesReplyV1.Snapshot {
            val digest = sha256(selection.payload.copyBytes())
            val cursor = LocalMasterChangeCursorV1(scope, authority, Revision(1), sequence, journalDigest,
                identity.actorId, identity.deviceId, view.sessionId, view.generation, Revision(1), policy, profile, digest, digest)
            return LocalMasterChangesReplyV1.Snapshot(ReadReply.Data(selection.payload, Revision(1), now), cursor)
        }

        override suspend fun snapshotBatch(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
            selections: List<ReadRequest>): LocalMasterChangesBatchReplyV1 {
            batches += selections.map { it.query to it.payload }
            if (denyBatch) return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
            if (expireBatchCount > 0) {
                expireBatchCount--
                return LocalMasterChangesBatchReplyV1.Unavailable(LocalMasterChangesFailureV1.CURSOR_EXPIRED)
            }
            return LocalMasterChangesBatchReplyV1.Snapshot(selections.map { snapshotFor(profile, it) })
        }

        override suspend fun pull(credentials: LocalGatewayCredentials, profile: LocalMasterRpcWorkflowProfile,
            selection: ReadRequest, cursor: LocalMasterChangeCursorV1): LocalMasterChangesReplyV1 {
            pulled += selection.payload
            afterPull()
            return if (deny) LocalMasterChangesReplyV1.Unavailable(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED)
                else pullSnapshotSequence?.let { snapshotFor(profile, selection, it) }
                    ?: LocalMasterChangesReplyV1.Unchanged(cursor, now)
        }
    }
}
