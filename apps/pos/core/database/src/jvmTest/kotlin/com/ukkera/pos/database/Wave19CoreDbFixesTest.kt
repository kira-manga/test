package com.ukkera.pos.database

import androidx.room3.Transactor
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.recovery.AvailableHistoryRange
import com.ukkera.pos.recovery.AvailableHistorySource
import com.ukkera.pos.recovery.EpochHistoryCoverage
import com.ukkera.pos.recovery.EvidenceVerification
import com.ukkera.pos.recovery.HistoryCoverage
import com.ukkera.pos.recovery.HistoryTail
import com.ukkera.pos.recovery.JournalPosition
import com.ukkera.pos.recovery.RecoveryAdmissionState
import com.ukkera.pos.recovery.RecoveryCheckpoint
import com.ukkera.pos.recovery.RecoveryEvidenceRef
import com.ukkera.pos.recovery.RecoveryEvidenceVerifier
import com.ukkera.pos.recovery.SequenceRange
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.DeviceProtectedPepper
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.JvmLocalPasswordHasher
import com.ukkera.pos.security.KeyProtectionStatus
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAdministrationAction
import com.ukkera.pos.security.LocalAdministrationCommand
import com.ukkera.pos.security.LocalAdministrationStatus
import com.ukkera.pos.security.LocalAuthenticatedPeer
import com.ukkera.pos.security.LocalAuthenticatedPeerSource
import com.ukkera.pos.security.LocalAuthenticationEntropy
import com.ukkera.pos.security.LocalAuthenticationEnvironment
import com.ukkera.pos.security.LocalAuthenticationObservation
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyBusinessPublications
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDeviceAdmission
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalProvisioningAuthority
import com.ukkera.pos.security.LocalProvisioningPermit
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSignOutResult
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.PasswordHashParameters
import com.ukkera.pos.security.PepperMacResult
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.ProtectedKeyFailure
import com.ukkera.pos.security.ProtectedPepperReference
import com.ukkera.pos.security.ProtectedStorageKeyReference
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeProfileV1
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.readOriginalBusinessPublications
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.nio.file.Path
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assume.assumeTrue

/**
 * Wave 19A targeted regression tests covering:
 * (a) Layer 2 Master Never-Halt-On-Business-Error Boundary (W18-LT-01):
 *     A business/validation exception or CancellationException thrown on a write loan before
 *     prepareNativeChild (`isCleanUnmutated == true`) settles cleanly and leaves the Master
 *     alive/healthy (`OPERATIONAL`, zero `Mode.UNKNOWN`, zero `halt(70)`).
 * (b) Tier 2A `ramVerifiedSessions` seqlock in `RoomRuntimeHistoryOwner`:
 *     `currentHistoryGeneration` and `RoomLocalSecurityStore.currentRamSessionGeneration()` return
 *     `-1L` while any write loan is active and recover immediately after the write loan ends,
 *     while read-only loans keep a stable generation.
 * (c) Authoritative `LocalMasterChangeSignal.commitSequence` bumps on `LoginWork`, `RefreshWork`,
 *     `LogoutWork`, and `AdministrationLookupWork(cancel = true)`.
 * (d) Overflow-safe retention age check in `CompatibleRetentionCompactionPolicy`.
 */
class Wave19CoreDbFixesTest {

    @Test
    fun writeLoanBusinessErrorAndCancellationBeforePrepareNativeChildSettleCleanlyAndSeqlockHidesGeneration(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(150_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("wave19-core-db-boundary")
            try {
                fixture.install()
                val expected = fixture.data()
                fixture.master.close()
                val root = fixture.root.resolve("master")

                val service = openOperational(root)
                try {
                    val owner = extractRuntimeHistoryOwner(service)
                    assertTrue(owner.operational, "Owner must start OPERATIONAL")
                    val initialGen = owner.currentStableHistoryGeneration()
                    assertTrue(initialGen >= 0L, "Stable generation must be non-negative before write loan")
                    assertEquals(initialGen, owner.currentHistoryGeneration)

                    // 1. Business / validation exception thrown on a WRITE loan BEFORE prepareNativeChild
                    //    (SQLite rolls back cleanly, native.isCleanUnmutated == true).
                    //    Must settle cleanly without transitioning to Mode.UNKNOWN or invoking halt(70).
                    val businessFailure = assertFailsWith<IllegalArgumentException> {
                        owner.writerLoan { connection ->
                            connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                                // While write loan is active, seqlock MUST report -1L.
                                assertEquals(
                                    -1L,
                                    owner.currentStableHistoryGeneration(),
                                    "Seqlock must return -1L during active write loan",
                                )
                                assertEquals(
                                    -1L,
                                    owner.currentHistoryGeneration,
                                    "currentHistoryGeneration must return -1L during active write loan",
                                )
                                throw IllegalArgumentException("synthetic business validation failure")
                            }
                        }
                    }
                    assertEquals("synthetic business validation failure", businessFailure.message)
                    assertTrue(owner.operational, "Owner MUST remain OPERATIONAL after clean write-loan business error")
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
                    assertTrue(
                        owner.currentStableHistoryGeneration() >= initialGen,
                        "Seqlock must restore stable generation after write loan unwinds",
                    )

                    // 2. Concurrent observer verifies seqlock returns -1L from another coroutine while a
                    //    write loan is actively holding the writer, and returns stable generation on read-only loans.
                    val enteredWrite = CompletableDeferred<Unit>()
                    val releaseWrite = CompletableDeferred<Unit>()
                    val concurrentObservedDuringWrite = AtomicLong(Long.MIN_VALUE)
                    val writerTask = async(Dispatchers.Default) {
                        assertFailsWith<CancellationException> {
                            owner.writerLoan { connection ->
                                connection.withTransaction(Transactor.SQLiteTransactionType.IMMEDIATE) {
                                    enteredWrite.complete(Unit)
                                    releaseWrite.await()
                                    throw CancellationException("synthetic write cancellation before prepareNativeChild")
                                }
                            }
                        }
                    }
                    enteredWrite.await()
                    concurrentObservedDuringWrite.set(owner.currentStableHistoryGeneration())
                    releaseWrite.complete(Unit)
                    writerTask.await()

                    assertEquals(
                        -1L,
                        concurrentObservedDuringWrite.get(),
                        "Concurrent reader must observe -1L from seqlock while write loan is in flight",
                    )
                    assertTrue(owner.operational, "Owner MUST remain OPERATIONAL after clean write-loan cancellation")
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)

                    // 3. Read-only loan keeps stable generation (>= 0) and succeeds after prior write rollbacks.
                    val observedDuringReadOnly = owner.readOnlyWriterLoan { connection ->
                        connection.withTransaction(Transactor.SQLiteTransactionType.DEFERRED) {
                            val gen = owner.currentStableHistoryGeneration()
                            rollback(gen)
                        }
                    }
                    assertTrue(observedDuringReadOnly >= 0L, "Read-only loan must preserve stable generation")

                    // 4. Subsequent real operational read confirms the Master is completely healthy.
                    val status = assertNotNull(
                        service.inspectCompactionStatus(UtcInstant.parseCanonical("2026-12-18T00:00:00Z")),
                    )
                    assertTrue(status.headSequence >= 0L)
                    assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
                } finally {
                    assertTrue(withContext(NonCancellable) { service.quiesceAndClose() })
                }

                // Fresh reopen verifies the native history anchor remained completely intact and uncorrupted.
                val reopened = openOperational(root)
                try {
                    val current = assertIs<LocalCompanyAuthorityResult.Value<com.ukkera.pos.security.NativeDeviceAdmissionReadV1>>(
                        reopened.readDeviceAdmissionDataForReadmission(reopened.originalLocalClient()),
                    ).value
                    assertEquals(expected.originalRecordDigest, current.originalRecordDigest)
                } finally {
                    assertTrue(withContext(NonCancellable) { reopened.quiesceAndClose() })
                }
            } finally {
                withContext(NonCancellable) { fixture.close() }
            }
        }
    }

    @Test
    fun authoritativeCommitSequenceBumpsOnAuthLifecycleAndAdminCancellation(): Unit = runBlocking {
        val fixture = StoreFixture()
        val actorId = testId(9910)
        val targetActorId = testId(9911)
        val deviceId = TEST_AUTHORITY.deviceId
        val connId = testId(9912)
        val storageRef = ProtectedStorageKeyReference(testId(9913))
        val pepperRef = ProtectedPepperReference(testId(9914))
        val issuerContextId = testId(9915)
        val bootId = testId(9916)
        val protection = TestLocalStorageAead(storageRef, ByteArray(32) { (it + 29).toByte() })
        var ceremonyOpen = true
        val pepperKey = SecretKeySpec(ByteArray(32) { (it + 61).toByte() }, "HmacSHA256")
        val pepper = object : DeviceProtectedPepper {
            override val protectionStatus: KeyProtectionStatus get() = protection.protectionStatus
            override suspend fun hmacSha256(reference: ProtectedPepperReference, message: ByteArray): PepperMacResult {
                if (protectionStatus != KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT) {
                    return PepperMacResult.Unavailable(ProtectedKeyFailure.CONTEXT_NOT_QUALIFIED)
                }
                val mac = Mac.getInstance("HmacSHA256")
                mac.init(pepperKey)
                return PepperMacResult.Authenticated(mac.doFinal(message))
            }
        }
        val deps = LocalMasterSecurityDependencies(
            protection = protection,
            storageKey = storageRef,
            passwords = JvmLocalPasswordHasher(pepper, PasswordHashParameters()),
            pepperReference = pepperRef,
            entropy = LocalAuthenticationEntropy { out -> SecureRandom().nextBytes(out) },
            environment = LocalAuthenticationEnvironment {
                LocalAuthenticationObservation(issuerContextId, MonotonicMoment(bootId, 60_000L))
            },
            peers = LocalAuthenticatedPeerSource { id ->
                if (id == connId) LocalAuthenticatedPeer(connId, TEST_SCOPE, deviceId, "w19-key", "w19-fp") { true } else null
            },
            maximumConcurrentAuthentication = 64,
            provisioning = LocalProvisioningAuthority { req ->
                if (ceremonyOpen) LocalProvisioningPermit(req) { ceremonyOpen } else null
            },
        )
        val security = LocalMasterSecurity(fixture.database, TEST_SCOPE, deps)
        val store = AtomicMasterStore(
            database = fixture.database,
            scope = TEST_SCOPE,
            authority = TEST_AUTHORITY,
            handlers = listOf(fixture.handler),
            authorizationSource = security.authorization,
            runtimeVerifier = fixture.runtime,
            clock = MasterClock { fixture.clockValue },
            approvalSource = security.transactionApprovals,
        )
        val approvals = security.createApprovalService(store.approvalCommandPreparation())
        val endpoint = LocalMasterEndpoint(
            store = store,
            principals = security.principalFactory,
            authentication = security.authentication,
            credentials = security.credentials,
            approvals = approvals,
            retirement = LocalMasterRetirement { },
            watchdogDispatcher = Dispatchers.IO,
            dispatcher = Dispatchers.Default,
            workers = 2,
            maximumQueuedRequests = 64,
            maximumRequestMillis = 30_000L,
            administration = security.administration,
        )
        try {
            fixture.seed()
            assertEquals(0L, endpoint.commitSequence.value)
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.admitDevice(
                    DomainId.random(),
                    LocalDeviceAdmission(TEST_SCOPE, deviceId, Revision(0), true, "w19-key", "w19-fp", setOf("pos.local")),
                ),
            )
            val grants = listOf(
                allowLocal(SecurityAction.INVENTORY_ADJUST),
                PermissionGrant(
                    Permission(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER),
                    TEST_SCOPE,
                    GrantEffect.ALLOW,
                ),
            )
            val tokenPolicy = LocalTokenPolicy(accessLifetimeMillis = 3_600_000L, workLifetimeMillis = 7_200_000L)
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(
                        actorId,
                        LocalLoginIdentifier("w19.admin"),
                        ActivatedLocalPolicy(TEST_SCOPE, actorId, Revision(0), grants, LocalSessionPolicy(4), ThrottlePolicy()),
                        tokenPolicy,
                        setOf(deviceId),
                    ),
                    "w19-pass-admin".toCharArray(),
                ),
            )
            assertIs<LocalCredentialAdministrationResult.Applied>(
                endpoint.provisionAccount(
                    DomainId.random(),
                    LocalAccountProvisioning(
                        targetActorId,
                        LocalLoginIdentifier("w19.target"),
                        ActivatedLocalPolicy(TEST_SCOPE, targetActorId, Revision(0), emptyList(), LocalSessionPolicy(4), ThrottlePolicy()),
                        tokenPolicy,
                        setOf(deviceId),
                    ),
                    "w19-pass-target".toCharArray(),
                ),
            )
            ceremonyOpen = false
            val seqBeforeLogin = endpoint.commitSequence.value
            assertEquals(3L, seqBeforeLogin)

            // 1. LoginWork bumps commitSequence.
            val tokens = assertIs<LocalAuthenticationResult.Authenticated>(
                endpoint.signIn(connId, LocalLoginIdentifier("w19.admin"), "w19-pass-admin".toCharArray()),
            ).tokens
            assertEquals(seqBeforeLogin + 1L, endpoint.commitSequence.value, "LoginWork must bump commitSequence")

            // 2. RefreshWork bumps commitSequence.
            val refreshCreds = LocalGatewayCredentials(connId, tokens.refresh.useBytes(::OpaqueCredential))
            val refreshed = try {
                assertIs<LocalAuthenticationResult.Authenticated>(endpoint.refresh(refreshCreds)).tokens
            } finally {
                refreshCreds.bearer.destroy()
                tokens.destroy()
            }
            try {
                assertEquals(seqBeforeLogin + 2L, endpoint.commitSequence.value, "RefreshWork must bump commitSequence")

                // 3. AdministrationLookupWork(cancel = true) bumps commitSequence when recording cancellation.
                val cancelCmd = LocalAdministrationCommand(
                    requestId = DomainId.random(),
                    action = LocalAdministrationAction.DISABLE_ACCOUNT,
                    targetId = targetActorId,
                    expectedRevision = Revision(0),
                    sessionId = null,
                )
                val cCancel = LocalGatewayCredentials(connId, refreshed.access.useBytes(::OpaqueCredential))
                try {
                    assertIs<LocalAdministrationStatus.Cancelled>(endpoint.cancelAdministration(cCancel, cancelCmd))
                } finally { cCancel.bearer.destroy() }
                assertEquals(seqBeforeLogin + 3L, endpoint.commitSequence.value, "cancelAdministration must bump commitSequence")

                // 4. Read-only lookupAdministration (cancel = false) MUST NOT bump commitSequence.
                val cLookup = LocalGatewayCredentials(connId, refreshed.access.useBytes(::OpaqueCredential))
                try {
                    assertIs<LocalAdministrationStatus.Cancelled>(endpoint.lookupAdministration(cLookup, cancelCmd))
                } finally { cLookup.bearer.destroy() }
                assertEquals(seqBeforeLogin + 3L, endpoint.commitSequence.value, "lookupAdministration must not bump commitSequence")

                // 5. LogoutWork bumps commitSequence.
                val cLogout = LocalGatewayCredentials(connId, refreshed.access.useBytes(::OpaqueCredential))
                try {
                    assertEquals(LocalSignOutResult.Revoked, endpoint.logout(cLogout))
                } finally { cLogout.bearer.destroy() }
                assertEquals(seqBeforeLogin + 4L, endpoint.commitSequence.value, "LogoutWork must bump commitSequence")
            } finally {
                refreshed.destroy()
            }
        } finally {
            endpoint.stopAccepting()
            endpoint.awaitQuiescence()
            fixture.close()
        }
    }

    @Test
    fun compatibleRetentionPolicyDoesNotOverflowOnExtremeTimestamps() {
        val policy = CompatibleRetentionCompactionPolicy(
            profile = LocalEvidenceRetentionProfileV1(
                receiptRemedyWindowDays = 90,
                accountingRecordWindowDays = 90,
                legalClaimWindowDays = 90,
            ),
            verifier = RecoveryEvidenceVerifier { EvidenceVerification.VERIFIED },
        )
        val branchId = TEST_SCOPE.branchId
        val checkpoint = RecoveryCheckpoint(
            checkpointId = testId(9951),
            position = JournalPosition(branchId, TEST_AUTHORITY, JournalSequence(500L)),
            manifestSha256 = "a".repeat(64),
        )
        val localIndexEv = RecoveryEvidenceRef(testId(9952), "c".repeat(64))
        val tailEv = RecoveryEvidenceRef(testId(9953), "e".repeat(64))
        val genesisEv = RecoveryEvidenceRef(testId(9954), "f".repeat(64))
        val archiveEv = RecoveryEvidenceRef(testId(9955), "d".repeat(64))
        val coverage = HistoryCoverage(
            branchId = branchId,
            epochs = listOf(
                EpochHistoryCoverage(
                    authority = TEST_AUTHORITY,
                    predecessorCheckpoint = null,
                    checkpoint = checkpoint,
                    availableRanges = listOf(
                        AvailableHistoryRange(
                            range = SequenceRange(JournalSequence(1L), JournalSequence(500L)),
                            source = AvailableHistorySource.VERIFIED_LOCAL_INDEX,
                            evidence = localIndexEv,
                        ),
                    ),
                    knownGaps = emptyList(),
                    unavailableArchives = emptyList(),
                    tail = HistoryTail.LiveWriterHead(testId(9956), tailEv),
                ),
            ),
            genesisAndChainEvidence = genesisEv,
        )
        val admission = RecoveryAdmissionState.initiallyProvisioned(branchId)
        // Future committedAt far ahead of `now` (would risk overflow under raw Long subtraction
        // for extreme Instant bounds) must cleanly refuse as WITHIN_RETENTION_WINDOW.
        val candidate = CompactionCandidateSegmentV1(
            authority = TEST_AUTHORITY,
            range = SequenceRange(JournalSequence(1L), JournalSequence(100L)),
            newestCommittedAt = UtcInstant.parseCanonical("9999-12-31T23:59:59Z"),
            coversOpenCustodyOrShift = false,
            referencedByActiveRemedyOrClaim = false,
            protectedArchiveEvidence = archiveEv,
        )
        val outcome = policy.compactSegment(
            coverage = coverage,
            admission = admission,
            candidate = candidate,
            now = UtcInstant.parseCanonical("2026-01-01T00:00:00Z"),
        )
        val refused = assertIs<CompatibleCompactionOutcomeV1.Refused>(outcome)
        assertEquals(CompactionRefusalReasonV1.WITHIN_RETENTION_WINDOW, refused.reason)
    }

    @Test
    fun storageIntegrityFailuresAreDistinguishedFromOrdinaryBusinessErrors() {
        val retained = assertFailsWith<CurrentPointIntegrityViolation> {
            retainedCommandUnavailable(RetainedCommandIssue.INCOMPLETE_PAIR)
        }
        assertTrue(isStorageIntegrityFailure(retained))
        assertTrue(isStorageIntegrityFailure(IllegalStateException("wrapped", retained)))

        val stock = assertFailsWith<CurrentPointIntegrityViolation> {
            stockSqlUnavailableV2()
        }
        assertTrue(isStorageIntegrityFailure(stock))

        val format = RuntimeHistoryFormatRejectedV2(RuntimeHistoryFormatFailureV2.MALFORMED)
        assertTrue(isStorageIntegrityFailure(format))
        assertTrue(isStorageIntegrityFailure(IllegalStateException("wrapped", format)))

        assertTrue(!isStorageIntegrityFailure(IllegalArgumentException("business rule")))
        assertTrue(!isStorageIntegrityFailure(IllegalStateException("ordinary state")))
        assertTrue(!isStorageIntegrityFailure(null))
    }

    private fun extractRuntimeHistoryOwner(service: AndroidSelfOwnedMasterService): RoomRuntimeHistoryOwner {
        val field = AndroidSelfOwnedMasterService::class.java.getDeclaredField("roomOwner")
        field.isAccessible = true
        return checkNotNull(field.get(service) as? RoomRuntimeHistoryOwner) {
            "Expected operational AndroidSelfOwnedMasterService.roomOwner to be non-null"
        }
    }

    private suspend fun openOperational(root: Path): AndroidSelfOwnedMasterService {
        val os = LanLinuxOriginalOs(root)
        val native = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE),
        )
        val publications = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
            native.context.readOriginalBusinessPublications(),
        ).value
        val registry = LocalBranchCommerceRegistry(
            NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy,
            UnavailableSalesRecordingCapacity,
            UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications,
        )
        val factory = DesktopSelfOwnedMasterServiceFactory(
            DesktopSelfOwnedMasterNativeOwner,
            DesktopSelfOwnedMasterDiagnostics,
        )
        val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
            AndroidSelfOwnedMasterService.open(
                factory.owner,
                factory.owner.platform,
                native.context,
                registry.commands,
                registry.reads,
                UnavailablePhysicalRecordingExecutionGate,
                registry.nativeOriginalImports,
                registry.stockProjection,
                registry.historyProducer,
                installationOnly = false,
            ),
        )
        assertEquals(LocalMasterLifecycleMode.OPERATIONAL, opened.service.mode.value)
        return opened.service
    }
}
