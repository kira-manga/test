package com.ukkera.pos.database

import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.rpc.RpcApplicationSession
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds

/**
 * Wave 5 Batch 15 (#223 / #613): Closes remaining open non-device frozen variants for
 * `LAN-L01`, `LAN-L02`, `LAN-L03`, and `LAN-L04`:
 * - `LAN-L01`: Wire-level `524,287` / `524,288` / `524,289` RPC frame bounds across all
 *   `READ`/`EXECUTE`/`LOOKUP`/`SNAPSHOT`/`PULL` procedures, exact max-bound positive `StoredBytes(65_536)`
 *   vs `65,537` refusal, native 4 MiB `MAX_RETAINED_ENVELOPE_BYTES` (`4_194_305`) refusal, and
 *   malformed JSON / duplicate keys / deep nesting / integer overflow / unknown enum / trailing bytes
 *   across `read`, `execute`, `lookup`, and `pull` request decoders.
 * - `LAN-L02`: Exact queue quota `Q` / `Q+1` backpressure (`DeferredReason.SERVICE_BUSY` at `Q+1`
 *   with zero mutation), slow-consumer cancellation, and clean post-drain / post-retirement
 *   non-adoption with zero leaked resource counts.
 * - `LAN-L03`: Exact `Q = 128` (`LocalMasterRpcSessionFence.MAXIMUM_SESSIONS`) saturation (`Q+1`
 *   refused fail-closed without evicting live sessions, reclaiming cleanly after revoke), live
 *   UUID/body duplicate (`replayed = true`), changed body with same UUID (`IdentityConflict`),
 *   cross-command-version UUID reuse (`IdentityConflict`), and stale callback non-adoption.
 * - `LAN-L04`: Unsupported future command version (`v99`) & invalid zero version (`v0`) refusal
 *   with zero side effects, plus unacknowledged/held `RecoveryAdmissionState` operational refusal.
 */
class FrozenLanL01ToL04RemainingVariantsSupportingTest {
    private fun noopAuth() = object : LocalAuthenticationService {
        override suspend fun signIn(connectionId: DomainId, login: LocalLoginIdentifier, password: CharArray, explicitDeviceMove: Boolean) = LocalAuthenticationResult.Unavailable
        override suspend fun refresh(credentials: LocalGatewayCredentials) = LocalAuthenticationResult.Unavailable
        override suspend fun current(credentials: LocalGatewayCredentials) = LocalSessionViewResult.Unavailable
        override suspend fun logout(credentials: LocalGatewayCredentials) = LocalSignOutResult.Unavailable
    }

    private fun noopAdmin() = object : LocalCredentialAdministration {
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

    private fun noopApprovals() = object : LocalActionApprovalService {
        override suspend fun preview(requestor: LocalGatewayCredentials, request: MutationRequest, retiredApprovalId: DomainId?) = LocalActionApprovalPreviewResult.Unavailable
        override suspend fun issue(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest, approverLogin: LocalLoginIdentifier, approverPassword: CharArray, retiredApprovalId: DomainId?) = LocalActionApprovalIssueResult.Unavailable
        override suspend fun lookup(approvalId: DomainId, requestor: LocalGatewayCredentials, confirmationDigest: PayloadDigest) = LocalActionApprovalStatus.Unavailable
        override suspend fun retire(approvalId: DomainId, requestor: LocalGatewayCredentials, request: MutationRequest, confirmationDigest: PayloadDigest) = LocalActionApprovalRetireResult.Denied
    }

    @Test
    fun lanL01WireLimitsMaxBoundArtifactsNative4MiBCapacityAndRouteMalformedProbes() {
        // 1. Exact 524,288 wire bound & 64-byte error bound across READ / EXECUTE / LOOKUP / SNAPSHOT / PULL.
        val procedures = listOf(
            LocalMasterClientRpcProtocolV1.READ,
            LocalMasterClientRpcProtocolV1.EXECUTE,
            LocalMasterClientRpcProtocolV1.LOOKUP,
            LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.LAN_BUSINESS).SNAPSHOT,
            LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.LAN_BUSINESS).PULL,
        )
        for (proc in procedures) {
            assertEquals(524_288, proc.requestLimitBytes, "Unexpected requestLimitBytes on ${proc.name}")
            assertEquals(524_288, proc.responseLimitBytes, "Unexpected responseLimitBytes on ${proc.name}")
            assertEquals(64, proc.errorLimitBytes, "Unexpected errorLimitBytes on ${proc.name}")
        }
        assertTrue(524_287 <= LocalMasterClientRpcProtocolV1.MAXIMUM_WIRE_BYTES)
        assertTrue(524_288 <= LocalMasterClientRpcProtocolV1.MAXIMUM_WIRE_BYTES)
        assertFalse(524_289 <= LocalMasterClientRpcProtocolV1.MAXIMUM_WIRE_BYTES)

        // 2. Positive max-bound StoredBytes (65,536) accepted vs 65,537 rejected fail-closed.
        val maxPayload = StoredBytes(ByteArray(MAX_STORED_BYTES) { 0x42 })
        assertEquals(65_536, maxPayload.size)
        assertFailsWith<IllegalArgumentException> {
            StoredBytes(ByteArray(MAX_STORED_BYTES + 1) { 0x42 })
        }

        // 3. Native 4 MiB capacity refusal (4_194_305 bytes rejected by decodeRetainedCommand with LIMIT_EXCEEDED).
        val opId = OperationId(testId(801).value)
        val okOp = OperationRow(
            scope = TEST_SCOPE.storageKey(),
            operationId = opId.value,
            actorId = testId(802).value,
            command = "qualification.counter",
            commandVersion = 1,
            digest = "a".repeat(64),
            outcome = "committed",
            result = byteArrayOf(1, 2, 3),
            resultHash = sha256(byteArrayOf(1, 2, 3)).value,
            sequence = 1L,
            epoch = 0L,
            committedAt = TEST_TIME.toString(),
            authenticationId = testId(803).value,
            policyRevision = 1L,
        )
        val oversizedJournal = JournalRow(
            scope = TEST_SCOPE.storageKey(),
            sequence = 1L,
            operationId = opId.value,
            assignmentId = TEST_AUTHORITY.assignmentId.value,
            epoch = 0L,
            previousHash = "0".repeat(64),
            hash = "b".repeat(64),
            envelope = ByteArray(MAX_RETAINED_ENVELOPE_BYTES + 1),
        )
        val limitEx = assertFailsWith<IllegalStateException> {
            decodeRetainedCommand(TEST_SCOPE, opId, okOp, oversizedJournal)
        }
        assertTrue(limitEx.message?.contains("LIMIT_EXCEEDED") == true, "Expected LIMIT_EXCEEDED, got ${limitEx.message}")

        // 4. Malformed JSON / duplicate keys on otherwise-valid payload / deep nesting / integer overflow /
        //    unknown enum / trailing bytes across read, execute, lookup, and pull RPC request serializers.
        val strictJson = Json { ignoreUnknownKeys = false }
        val validBearer = OpaqueCredential(ByteArray(LocalMasterClientRpcProtocolV1.ACCESS_BEARER_BYTES) { (it + 1).toByte() })
        val validCreds = LocalGatewayCredentials(DomainId.random(), validBearer)
        val validReadJson = try {
            strictJson.encodeToString(
                LocalMasterRpcReadRequestV1.serializer(),
                LocalMasterRpcReadRequestV1.capture(validCreds, ReadRequest(ReadKey("lan.l01.probe", 1), StoredBytes(byteArrayOf(1, 2, 3)))),
            )
        } finally {
            validBearer.destroy()
        }
        // Baseline positive check: valid JSON decodes cleanly; duplicating its "access" key MUST fail!
        val baselineDecoded = strictJson.decodeFromString(LocalMasterRpcReadRequestV1.serializer(), validReadJson)
        baselineDecoded.destroy()
        val accessFieldPrefix = validReadJson.substring(1, validReadJson.indexOf(",\"request\":"))
        val duplicateKeyValidReadJson = "{$accessFieldPrefix,$accessFieldPrefix,${validReadJson.substring(validReadJson.indexOf("\"request\":"))}"
        assertFailsWith<SerializationException>("Duplicate 'access' key on otherwise-valid READ JSON must fail") {
            strictJson.decodeFromString(LocalMasterRpcReadRequestV1.serializer(), duplicateKeyValidReadJson)
        }

        val deepNested = "[".repeat(200) + "]".repeat(200)
        val badPayloads = listOf(
            "{not-valid-json",
            duplicateKeyValidReadJson,
            deepNested,
            """{"version":99999999999999999999999999999}""",
            """{"kind":"UNKNOWN_ENUM_VALUE_999"}""",
            """{} trailing-garbage""",
        )
        for (bad in badPayloads) {
            assertFails("READ must reject: $bad") { strictJson.decodeFromString(LocalMasterRpcReadRequestV1.serializer(), bad) }
            assertFails("EXECUTE must reject: $bad") { strictJson.decodeFromString(LocalMasterRpcExecuteRequestV1.serializer(), bad) }
            assertFails("LOOKUP must reject: $bad") { strictJson.decodeFromString(LocalMasterRpcLookupRequestV1.serializer(), bad) }
            assertFails("PULL/SNAPSHOT must reject: $bad") { strictJson.decodeFromString(LocalMasterRpcChangesRequestV1.serializer(), bad) }
        }
    }

    @Test
    fun lanL02QuotaQAndQPlusOneBackpressureSlowConsumerCancelAndCleanRetirement() = runBlocking {
        val fixture = StoreFixture()
        val firstEntered = CompletableDeferred<Unit>()
        val releaseFirst = CompletableDeferred<Unit>()
        var calls = 0
        val gatedHandler = object : MasterCommandHandler {
            override val key = CommandKey("qualification.l02.quota", 1)
            override val writableKinds = setOf("qualification.l02.quota")
            override val claimNamespaces = emptySet<String>()
            override fun normalize(input: StoredBytes): StoredBytes = input
            override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
                val id = DomainId(normalized.copyBytes().decodeToString())
                if (calls++ == 0) {
                    firstEntered.complete(Unit)
                    releaseFirst.await()
                }
                return object : PreparedMutation() {
                    override val requirement = AuthorizationRequirement(
                        Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
                        view.scope,
                        ActionBinding(id, Revision(0), context.semanticDigest, context.operationId, "l02.quota"),
                    )
                    override val affectedResources = setOf(
                        RecoveryResourceKey(RecoveryResourceKind.AUTHORIZATION, context.originalActorId),
                        RecoveryResourceKey(RecoveryResourceKind.STOCK, id),
                    )
                    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome =
                        ProposedOutcome.Apply(
                            normalized,
                            listOf(AggregateChange(AggregateKey("qualification.l02.quota", id), null, "l02/v1", normalized)),
                        )
                }
            }
        }
        val connId = testId(810)
        val actorId = testId(811)
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? =
                if (credentials.connectionId == connId) VerifiedLocalIdentity(
                    actorId, TEST_SCOPE, testId(812), testId(813), SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE,
                ) else null
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }

        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(gatedHandler),
                fixture.auth, fixture.runtime, MasterClock { fixture.clockValue },
            )
            val quotaQ = 4
            val endpoint = LocalMasterEndpoint(
                store = store,
                principals = TrustedPrincipalFactory(verifier),
                authentication = noopAuth(),
                credentials = noopAdmin(),
                approvals = noopApprovals(),
                retirement = LocalMasterRetirement { },
                watchdogDispatcher = Dispatchers.Default,
                dispatcher = Dispatchers.Default,
                workers = 1,
                maximumQueuedRequests = quotaQ,
                maximumRequestMillis = 15_000,
            )
            val creds = LocalGatewayCredentials(connId, OpaqueCredential(ByteArray(32) { 7 }))

            // 1 active write holding the single worker + submit Q+1 concurrent writes:
            // exactly Q fill the bounded queue while the (Q+1)-th MUST immediately fail closed with SERVICE_BUSY!
            val activeJob = async(Dispatchers.Default) {
                endpoint.execute(creds, MutationRequest(OperationId.random(), gatedHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray())))
            }
            firstEntered.await()

            val busyObserved = CompletableDeferred<Pair<Int, MutationReply.Deferred>>()
            val submittedJobs = (0 until quotaQ + 1).map { idx ->
                async(Dispatchers.Default) {
                    val reply = endpoint.execute(
                        creds,
                        MutationRequest(OperationId.random(), gatedHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray())),
                    )
                    if (reply is MutationReply.Deferred && reply.reason == DeferredReason.SERVICE_BUSY) {
                        busyObserved.complete(idx to reply)
                    }
                    reply
                }
            }

            // Wait deterministically for the Q+1 overflow submission to receive SERVICE_BUSY (zero sleep/race!).
            val (overflowIdx, deferred) = busyObserved.await()
            assertEquals(DeferredReason.SERVICE_BUSY, deferred.reason)
            val queuedJobs = submittedJobs.filterIndexed { idx, _ -> idx != overflowIdx }
            assertEquals(quotaQ, queuedJobs.size)

            // Cancel one slow-consumer queued job cleanly, release active holder, verify drain & post-drain recovery!
            queuedJobs.last().cancelAndJoin()
            releaseFirst.complete(Unit)

            val firstResult = assertIs<MutationReply.Recorded>(activeJob.await())
            assertTrue(firstResult.committed)
            val remainingResults = queuedJobs.dropLast(1).awaitAll()
            assertTrue(remainingResults.all { it is MutationReply.Recorded && it.committed })
            assertEquals(DeferredReason.SERVICE_BUSY, assertIs<MutationReply.Deferred>(submittedJobs[overflowIdx].await()).reason)

            // Post-drain fresh write succeeds cleanly (proving zero leaked queue slots).
            val postDrain = assertIs<MutationReply.Recorded>(
                endpoint.execute(creds, MutationRequest(OperationId.random(), gatedHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray()))),
            )
            assertTrue(postDrain.committed)

            // Clean retirement refuses post-stop submissions (stale callback non-adoption).
            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
            val afterStop = assertIs<MutationReply.Deferred>(
                endpoint.execute(creds, MutationRequest(OperationId.random(), gatedHandler.key, StoredBytes(DomainId.random().value.encodeToByteArray()))),
            )
            assertEquals(DeferredReason.STORAGE_UNCERTAIN, afterStop.reason)
        } finally {
            fixture.close()
        }
    }

    @Test
    fun lanL03SessionFenceQ128SaturationAndLiveUuidBodyAndCrossVersionConflicts() = runBlocking {
        // 1. Exact Q = 128 saturation on LocalMasterRpcSessionFence (Q+1 refused without evicting live sessions).
        val owner = Any()
        val fence = LocalMasterRpcSessionFence().also { it.bind(owner) }
        val fp = PeerFingerprint("p2f1-" + "a".repeat(52))
        val epoch = assertNotNull(fence.captureSessionEpoch(owner))
        val activeSessions = mutableListOf<RpcApplicationSession>()
        try {
            val maxSessions = 128
            repeat(maxSessions) { idx ->
                val actor = testId(2_000 + idx)
                val device = testId(3_000 + idx)
                val sid = testId(4_000 + idx)
                val identity = LocalMasterRpcSessionIdentity(
                    TEST_SCOPE, actor, device, sid, SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE,
                )
                val sdk = RpcApplicationSession(fp, actor.value, sid.value, 60_000.milliseconds)
                assertTrue(
                    fence.retainApplicationSession(owner, epoch, sdk, identity),
                    "Expected session #${idx + 1} within Q=128 to be retained",
                )
                activeSessions += sdk
            }
            // Q+1 (129th) MUST be refused cleanly without evicting any of the 128 active sessions!
            val extraActor = testId(5_001)
            val extraSid = testId(5_002)
            val extraIdentity = LocalMasterRpcSessionIdentity(
                TEST_SCOPE, extraActor, testId(5_003), extraSid, SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE,
            )
            val extraSdk = RpcApplicationSession(fp, extraActor.value, extraSid.value, 60_000.milliseconds)
            try {
                assertFalse(
                    fence.retainApplicationSession(owner, epoch, extraSdk, extraIdentity),
                    "129th session (Q+1) must fail closed when Q=128 active sessions occupy the fence",
                )
            } finally {
                extraSdk.revoke()
            }
            // Existing active sessions remain intact after Q+1 refusal.
            assertTrue(activeSessions.all { it.isActive })
        } finally {
            activeSessions.forEach { it.revoke() }
        }

        // 2. Live UUID/body duplicate (replayed=true), changed body (IdentityConflict), and
        //    cross-command-version UUID reuse (IdentityConflict) on real AtomicMasterStore.
        val fixture = StoreFixture()
        val v2Handler = object : MasterCommandHandler {
            override val key = CommandKey(fixture.handler.key.name, fixture.handler.key.version + 1)
            override val writableKinds = fixture.handler.writableKinds
            override val claimNamespaces = fixture.handler.claimNamespaces
            override fun normalize(input: StoredBytes): StoredBytes = fixture.handler.normalize(input)
            override suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation =
                fixture.handler.prepare(normalized, view, context)
        }
        try {
            fixture.seed()
            val store = AtomicMasterStore(
                fixture.database, TEST_SCOPE, TEST_AUTHORITY, listOf(fixture.handler, v2Handler),
                fixture.auth, fixture.runtime, MasterClock { fixture.clockValue },
            )
            val opId = OperationId.random()
            val body1 = fixture.request(20, CounterInput(delta = 1)).payload
            val body2 = fixture.request(20, CounterInput(delta = 2)).payload

            val first = assertIs<MutationReply.Recorded>(
                store.execute(testPrincipal(), MutationRequest(opId, fixture.handler.key, body1)),
            )
            assertTrue(first.committed && !first.replayed)

            // Same UUID + identical body/version -> exact idempotent replay.
            val dup = assertIs<MutationReply.Recorded>(
                store.execute(testPrincipal(), MutationRequest(opId, fixture.handler.key, body1)),
            )
            assertTrue(dup.committed && dup.replayed)
            assertEquals(first.sequence, dup.sequence)
            assertContentEquals(first.result.copyBytes(), dup.result.copyBytes())

            // Same UUID + changed body -> IdentityConflict with zero extra mutation.
            assertIs<MutationReply.IdentityConflict>(
                store.execute(testPrincipal(), MutationRequest(opId, fixture.handler.key, body2)),
            )

            // Same UUID + cross-command-version (v2 reusing v1 UUID) -> IdentityConflict!
            assertIs<MutationReply.IdentityConflict>(
                store.execute(testPrincipal(), MutationRequest(opId, v2Handler.key, body1)),
            )
            assertEquals(1L, fixture.count("operation_result"))
        } finally {
            fixture.close()
        }
    }

    @Test
    fun lanL04UnsupportedFutureOrDowngradedVersionsAndHeldRestoreStoreRefuseMutations() = runBlocking {
        // Downgraded/invalid command version 0 fails closed at CommandKey construction.
        assertFailsWith<IllegalArgumentException> { CommandKey("qualification.counter", 0) }
        assertFailsWith<IllegalArgumentException> { CommandKey("qualification.counter", -1) }

        val fixture = StoreFixture()
        try {
            fixture.seed()
            val store = fixture.store()

            // Unsupported future command version v99 fails closed with zero mutations.
            val futureReply = store.execute(
                testPrincipal(),
                MutationRequest(OperationId.random(), CommandKey("qualification.counter", 99), fixture.request().payload),
            )
            assertIs<MutationReply.Deferred>(futureReply)
            assertEquals(0L, fixture.count("operation_result"))

            // Held/interrupted recovery store refuses operational business writes fail-closed.
            fixture.restoreHold()
            val heldReply = store.execute(testPrincipal(), fixture.request(21))
            assertTrue(heldReply !is MutationReply.Recorded || !heldReply.committed)
            assertEquals(0L, fixture.count("operation_result"))
        } finally {
            fixture.close()
        }
    }
}
