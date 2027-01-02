package com.ukkera.pos.security

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.security.desktopseamv2.DesktopSeamV2Double
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.SecretKeyFactory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json

class Wave19CoreSecurityFixesTest {
    private val scope = BranchScope(
        DomainId("19000000-0000-4000-8000-000000000001"),
        DomainId("19000000-0000-4000-8000-000000000002"),
        DomainId("19000000-0000-4000-8000-000000000003"),
    )

    @Test
    fun cashierAndBranchManagerCashClosePassesMonetaryAuthorizationWithoutLimitRequired(): Unit = runBlocking {
        val cashierId = DomainId("19000000-0000-4000-8000-000000000010")
        val managerId = DomainId("19000000-0000-4000-8000-000000000011")
        val deviceId = DomainId("19000000-0000-4000-8000-000000000012")
        val cashierConn = DomainId("19000000-0000-4000-8000-000000000013")
        val managerConn = DomainId("19000000-0000-4000-8000-000000000014")

        val cashierTemplate = BranchRoleTemplateDefaultsV1.cashierTemplate(
            templateId = DomainId("19000000-0000-4000-8000-000000000020"),
            currency = Currency.EGP,
        )
        val cashierDirectReturnsTemplate = BranchRoleTemplateDefaultsV1.cashierTemplate(
            templateId = DomainId("19000000-0000-4000-8000-000000000021"),
            currency = Currency.EGP,
            allowDirectReturnAcceptance = true,
            directReturnCeilingMinor = 50_000L,
        )
        val managerTemplate = BranchRoleTemplateDefaultsV1.branchManagerTemplate(
            templateId = DomainId("19000000-0000-4000-8000-000000000022"),
            currency = Currency.EGP,
        )

        // Least-privilege assertion preserved: Branch Manager default template does not hold CASH_CONFIGURE.
        assertFalse(managerTemplate.grants.any { it.action == SecurityAction.CASH_CONFIGURE })

        val cashierPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = scope,
            actorId = cashierId,
            previousPolicyRevision = Revision(0),
            roleTemplate = cashierTemplate,
        )
        val managerPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = scope,
            actorId = managerId,
            previousPolicyRevision = Revision(0),
            roleTemplate = managerTemplate,
        )

        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity? {
                val actor = when (credentials.connectionId) {
                    cashierConn -> cashierId
                    managerConn -> managerId
                    else -> return null
                }
                return VerifiedLocalIdentity(
                    actorId = actor,
                    scope = scope,
                    deviceId = deviceId,
                    sessionId = DomainId("19000000-0000-4000-8000-000000000030"),
                    sessionGeneration = SessionGeneration(1),
                    admissionRevision = Revision(1),
                    purpose = AuthenticationPurpose.INTERACTIVE,
                )
            }
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        val factory = TrustedPrincipalFactory(verifier)
        val cashierPrincipal = checkNotNull(factory.authenticateLocal(LocalGatewayCredentials(cashierConn, OpaqueCredential(ByteArray(32) { 1 }))))
        val managerPrincipal = checkNotNull(factory.authenticateLocal(LocalGatewayCredentials(managerConn, OpaqueCredential(ByteArray(32) { 2 }))))

        fun snapshotFor(principal: LocalEmployeePrincipal, policy: ActivatedLocalPolicy) = AuthorizationSnapshot(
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

        val binding = ActionBinding(
            documentId = DomainId("19000000-0000-4000-8000-000000000040"),
            revision = Revision(1),
            payloadDigest = sha256("cash.close.counted".encodeToByteArray()),
            operationId = OperationId.random(),
            reasonCode = "cash.close",
        )
        val cashierCloseReq = AuthorizationRequirement(
            permission = Permission(SecurityAction.CASH_CLOSE, PermissionVerb.PERFORM),
            scope = scope,
            binding = binding,
            limitUse = LimitUse.Monetary(Money(Currency.EGP, 9_876_543_210L)),
            owner = OwnerConstraint.OwnerPrivate(cashierId),
        )
        assertIs<AuthorizationDecision.Allowed>(
            AuthorizationEvaluator.evaluate(cashierPrincipal, snapshotFor(cashierPrincipal, cashierPolicy), cashierCloseReq),
        )

        // Branch Manager can close ANY_OWNER drawer with large counted cash and zero LIMIT_REQUIRED.
        val managerCloseOtherDrawerReq = cashierCloseReq.copy(owner = OwnerConstraint.OwnerPrivate(cashierId))
        assertIs<AuthorizationDecision.Allowed>(
            AuthorizationEvaluator.evaluate(managerPrincipal, snapshotFor(managerPrincipal, managerPolicy), managerCloseOtherDrawerReq),
        )

        // Wrong currency still fails closed with LIMIT_EXCEEDED.
        val wrongCurrencyReq = cashierCloseReq.copy(limitUse = LimitUse.Monetary(Money(Currency.USD, 100L)))
        assertEquals(
            AuthorizationDenial.LIMIT_EXCEEDED,
            assertIs<AuthorizationDecision.Denied>(
                AuthorizationEvaluator.evaluate(cashierPrincipal, snapshotFor(cashierPrincipal, cashierPolicy), wrongCurrencyReq),
            ).reason,
        )

        // Manager policy with delegationCeiling covers Cashier direct-returns template update cleanly.
        val delegatingManagerPolicy = ActivatedLocalPolicy(
            scope = scope,
            actorId = managerId,
            revision = Revision(0),
            grants = managerPolicy.grants.map { g ->
                PermissionGrant(
                    permission = g.permission,
                    scope = g.scope,
                    effect = g.effect,
                    limits = g.limits,
                    ownerAccess = g.ownerAccess,
                    namedSubjectId = g.namedSubjectId,
                    targetIds = g.targetIds,
                    delegationCeiling = g.limits,
                )
            },
            sessionPolicy = managerPolicy.sessionPolicy,
            throttlePolicy = managerPolicy.throttlePolicy,
            approvalPolicy = managerPolicy.approvalPolicy,
        )
        val nextCashierPolicy = BranchRolePolicyComposerV1.composeNextPolicy(
            scope = scope,
            actorId = cashierId,
            previousPolicyRevision = cashierPolicy.revision,
            roleTemplate = cashierDirectReturnsTemplate,
        )
        assertTrue(
            BranchEmployeePolicyUpdateReviewV1.isPermitted(
                scope = scope,
                operatorId = managerId,
                operatorPolicy = delegatingManagerPolicy,
                previousPolicy = cashierPolicy,
                nextPolicy = nextCashierPolicy,
            ),
            "Branch Manager template must cover every Cashier starter grant for runtime policy composition",
        )
    }

    @Test
    fun localCompanyPurchasingPolicyValidationSucceedsWithMultipleBranchAllocations() {
        val seam = DesktopSeamV2Double()
        val facts = SelfOwnedCompanyFactsV1(
            "Synthetic Multi-Branch Co",
            "Synthetic Owner",
            "installer.one",
            SelfOwnedKeyProtectionV1.OS_ISOLATED,
        )
        val founding = LocalCompanyFoundingFactsV1(
            facts,
            "Synthetic Head",
            "head.one",
            LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
            LocalCompanyHeadPurposeV1.entries.toSet(),
        )
        val installerSecret = "synthetic-installer-pass-19"
        val headSecret = "synthetic-head-pass-19"

        val work = seam.openWork()
        try {
            val provisioner = SelfOwnedDesktopProvisionerV2(seam.environment, seam.store, seam.keys, work)
            val companyView = provisioner.completeNewCompanyAndHead(
                provisioner.prepareNewCompanyAndHead(founding),
                installerSecret.toCharArray(),
                headSecret.toCharArray(),
            )
            val branch1Action = provisioner.prepareOriginalBranch("Founding Branch 1", companyView.rootFingerprint)
            val branch1Packet = provisioner.issueOriginalPreparation(
                branch1Action,
                "installer.one",
                installerSecret.toCharArray(),
            )
            val branch1Id = branch1Packet.preparation.preparation.coordinates.scope.branchId

            val remoteTarget = N.binding(
                SelfOwnedMacServiceIdentityV2(
                    "com.ukkera.pos.local.desktop.master.branch2",
                    "ABCDE12345",
                    "f".repeat(64),
                ),
            )
            val branch2Action = provisioner.prepareAdditionalBranch("Second Branch 2", remoteTarget, companyView.rootFingerprint)
            val branch2Packet = provisioner.issueAdditionalBranchPreparation(
                branch2Action,
                "installer.one",
                installerSecret.toCharArray(),
            )
            assertEquals(2L, branch2Packet.preparation.preparation.serial)

            val publisher = SelfOwnedDesktopCompanyPolicyPublicationV2(
                seam.environment,
                seam.store,
                seam.keys,
                work,
                AndroidLocalCompanyIssuanceGate(),
            )
            val currentState = assertNotNull(publisher.readStateOrNull())
            assertEquals(2, currentState.original.allocations.size, "Expected 2 enrolled branch allocations")

            val grant = PurchasingAuthorityGrantV1.PolicyPublish(
                grantId = DomainId("19000000-0000-4000-8000-000000000101"),
                branchIds = listOf(branch1Id),
                action = PurchasingRuleActionV1.ARRIVAL_RECORD,
                selection = PurchasingSelectionV1(
                    suppliers = listOf(PurchasingSupplierReferenceV1(DomainId("19000000-0000-4000-8000-000000000102"), Revision(0))),
                    products = PurchasingProductSelectionV1(
                        skus = listOf(
                            PurchasingSkuReferenceV1(
                                skuId = DomainId("19000000-0000-4000-8000-000000000103"),
                                skuRevision = Revision(0),
                                productId = DomainId("19000000-0000-4000-8000-000000000104"),
                                productRevision = Revision(0),
                                catalog = PurchasingCatalogReferenceV1(
                                    publicationId = DomainId("19000000-0000-4000-8000-000000000105"),
                                    revision = Revision(0),
                                ),
                            ),
                        ),
                        categories = emptyList(),
                    ),
                ),
                limits = PurchasingLimitsV1.NoMonetaryEffect,
            )
            val proposal = LocalCompanyPolicyProposal(
                expectedPredecessor = null,
                validity = PurchasingValidityV1(UtcInstant.parseCanonical("2026-01-01T00:00:00Z"), null),
                grants = listOf(grant),
                retentionClasses = emptyList(),
                rules = emptyList(),
            )
            val policyAction = runBlocking {
                assertIs<AndroidOwnedResult.Value<LocalCompanyPolicyAction>>(
                    work.run {
                        object : AndroidOwnedTask<LocalCompanyPolicyAction> {
                            override fun execute(): LocalCompanyPolicyAction = publisher.preparePolicyPublication(proposal)
                            override fun discard(value: LocalCompanyPolicyAction) = Unit
                            override fun clearInputs() = Unit
                        }
                    },
                ).value
            }

            // Re-reading the V2 company container exercises SelfOwnedCompanyAuthorityV2.validatePolicies
            // -> requireOriginalCompanyPolicyV2 with 2 branch allocations retained!
            val reloadedState = assertNotNull(publisher.readStateOrNull())
            assertEquals(2, reloadedState.original.allocations.size)
            assertEquals(1, reloadedState.policies.size)
            assertEquals(policyAction.originalActionId, reloadedState.policies.single().originalActionId)

            // Direct validation check on the 2-allocation V2 registry state.
            val bootstrap = assertNotNull(seam.store.companyBootstrapRecordV2())
            val policyPoint = seam.keys.headPoint(LocalCompanyHeadKeyRoleV1.POLICY)
            try {
                requireOriginalCompanyPolicyV2(
                    policy = policyAction.policy,
                    delegation = policyAction.delegation,
                    state = reloadedState.original,
                    original = bootstrap,
                    rootFingerprint = companyView.rootFingerprint,
                    policyPoint = policyPoint,
                )
            } finally {
                policyPoint.fill(0)
            }
        } finally {
            seam.closeWork(work)
        }
    }

    @Test
    fun concurrentClockCasContentionDoesNotHaltAndGenuineRegressionStillExcludes(): Unit = runBlocking {
        val tick = AtomicLong(1_000L)
        val terminated = AtomicInteger(0)
        val regress = AtomicBoolean(false)
        val platform = object : SelfOwnedProcessPlatform {
            override fun pid(): Int = 9090
            override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.LinuxUid(1000)
            override fun elapsedMillis(): Long = if (regress.get()) 50L else tick.incrementAndGet()
            override fun elapsedRealtimeNanos(): Long = elapsedMillis() * 1_000_000L
            override fun passwordKeyFactory(): SecretKeyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            override fun terminate(pid: Int) { terminated.incrementAndGet() }
            override fun info(message: String) = Unit
            override fun warn(message: String) = Unit
            override fun fatalSync(message: String) = Unit
            override fun recordExclusionBeforeTerminate(message: String): Boolean = true
        }
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val lease = checkNotNull(AndroidProvisionerProcessLease.acquire(profile))
        val work = AndroidOwnedInstallationWork(lease, platform)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val start = CountDownLatch(1)
            val done = CountDownLatch(8)
            val failure = java.util.concurrent.atomic.AtomicReference<Throwable?>(null)
            repeat(8) {
                pool.execute {
                    try {
                        start.await()
                        var last = 0L
                        repeat(500) {
                            val now = work.clock()
                            if (now < last) error("Non-monotonic clock observation: $now < $last")
                            last = now
                        }
                    } catch (t: Throwable) {
                        failure.compareAndSet(null, t)
                    } finally {
                        done.countDown()
                    }
                }
            }
            start.countDown()
            assertTrue(done.await(15, TimeUnit.SECONDS), "Concurrent clock workers timed out")
            assertEquals(null, failure.get(), "Concurrent clock() CAS contention must not fail: ${failure.get()}")
            assertEquals(0, terminated.get(), "Concurrent clock() CAS contention must never call terminate/halt")

            // CancellationException thrown in prepare() must propagate rather than become INVALID_INPUT.
            assertFailsWith<CancellationException> {
                work.run<Unit> { throw CancellationException("caller cancelled") }
            }
            assertEquals(0, terminated.get())

            // Genuine clock regression MUST still fail closed and request exclusion.
            regress.set(true)
            val regressionFailure = assertFailsWith<SelfOwnedFailureV1> { work.clock() }
            assertEquals(SelfOwnedInstallationFailureV1.NATIVE_RETIRED, regressionFailure.reason)
            assertEquals(1, terminated.get(), "Genuine clock regression must still trigger process exclusion")
        } finally {
            pool.shutdownNow()
            lease.releaseUnusedBeforeNativeOpen()
        }
    }

    @Test
    fun protectedLocalPasswordHasherQueuesThreePlusConcurrentSignInsSmoothly(): Unit = runBlocking {
        val inFlight = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val pepper = object : DeviceProtectedPepper {
            override val protectionStatus: KeyProtectionStatus = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT
            override suspend fun hmacSha256(reference: ProtectedPepperReference, message: ByteArray): PepperMacResult {
                val cur = inFlight.incrementAndGet()
                maxConcurrent.accumulateAndGet(cur, ::maxOf)
                try {
                    delay(40L)
                    return PepperMacResult.Authenticated(ByteArray(32) { 0x42 })
                } finally {
                    inFlight.decrementAndGet()
                }
            }
        }
        val derivation = LocalPasswordKeyDerivation { _, _, _, output ->
            delay(30L)
            output.fill(0x11)
        }
        val entropy = LocalAuthenticationEntropy { it.fill(0x22) }
        val hasher = ProtectedLocalPasswordHasher(pepper, PasswordHashParameters(), entropy, derivation)
        val binding = CredentialBinding(scope, DomainId("19000000-0000-4000-8000-000000000201"), Revision(1))
        val keyRef = ProtectedPepperReference(DomainId("19000000-0000-4000-8000-000000000202"))

        val results = (1..5).map { idx ->
            async(Dispatchers.Default) {
                hasher.create("cashier-pass-$idx".toCharArray(), binding, keyRef)
            }
        }.awaitAll()

        results.forEach { result ->
            assertIs<PasswordHashingResult.Created>(result, "Expected concurrent sign-in to queue and succeed, got $result")
        }
        assertTrue(maxConcurrent.get() <= 2, "Semaphore concurrency cap of 2 must still be respected (max=${maxConcurrent.get()})")
    }

    @Test
    fun protectedLocalPasswordHasherStillReturnsBusyWhenWaitExceedsBound(): Unit = runTest {
        val ready = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val started = AtomicInteger(0)
        val pepper = object : DeviceProtectedPepper {
            override val protectionStatus: KeyProtectionStatus = KeyProtectionStatus.QUALIFIED_SUPERVISED_SERVICE_CONTEXT
            override suspend fun hmacSha256(reference: ProtectedPepperReference, message: ByteArray): PepperMacResult {
                if (started.incrementAndGet() == 2) ready.complete(Unit)
                release.await()
                return PepperMacResult.Authenticated(ByteArray(32) { 0x33 })
            }
        }
        val derivation = LocalPasswordKeyDerivation { _, _, _, output -> output.fill(0x44) }
        val entropy = LocalAuthenticationEntropy { it.fill(0x55) }
        val hasher = ProtectedLocalPasswordHasher(pepper, PasswordHashParameters(), entropy, derivation)
        val binding = CredentialBinding(scope, DomainId("19000000-0000-4000-8000-000000000211"), Revision(1))
        val keyRef = ProtectedPepperReference(DomainId("19000000-0000-4000-8000-000000000212"))

        val active = List(2) { async { hasher.create("held-pass-$it".toCharArray(), binding, keyRef) } }
        ready.await()
        try {
            assertEquals(
                PasswordHashingResult.Unavailable(PasswordFailure.HASHER_BUSY),
                hasher.create("third-pass".toCharArray(), binding, keyRef),
            )
        } finally {
            release.complete(Unit)
        }
        active.forEach { assertIs<PasswordHashingResult.Created>(it.await()) }
    }

    @Test
    fun desktopProcessExclusionFlushesBothOsFatalSyncAndPosDiagFatal() {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        val json = Json { ignoreUnknownKeys = true }
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "synthetic-token",
                deviceId = "desktop-test",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )
        val osFatal = mutableListOf<String>()
        val os = object : DesktopOriginalOs {
            override val platform: SelfOwnedNativePlatformV2 get() = SelfOwnedNativePlatformV2.LINUX
            override val files: DesktopFiles get() = error("unused")
            override val custody: DesktopKeyCustody get() = error("unused")
            override val keySecurity: SelfOwnedNativeSecurityV1 get() = SelfOwnedNativeSecurityV1.SOFTWARE
            override val supportedProtections: Set<SelfOwnedKeyProtectionV1> = emptySet()
            override fun observeInstalledTarget(): SelfOwnedNativeInstalledTargetBindingV1 = error("unused")
            override fun observeBootSession(): SelfOwnedNativeBootSessionV2 = error("unused")
            override fun principal(): SelfOwnedProcessPrincipal = SelfOwnedProcessPrincipal.LinuxUid(1000)
            override fun elapsedMillis(): Long = 100L
            override fun elapsedRealtimeNanos(): Long = 100_000_000L
            override fun openSdkIdentityStore(profile: SelfOwnedNativeProfileV1) = error("unused")
            override fun warn(message: String) = error("unexpected async warn")
            override fun fatalSync(message: String) { osFatal += message }
        }

        val process = DesktopSelfOwnedProcess(os)
        assertTrue(process.recordExclusionBeforeTerminate("Native process exclusion requested: reason=WAVE19_TEST"))
        assertEquals(listOf("Native process exclusion requested: reason=WAVE19_TEST"), osFatal)
        // flushFatalBeforeHalt ships synchronously before halt(70) without needing async flush!
        assertTrue(
            shipped.flatMap { it.events }.any {
                it.level == "FATAL" && it.component == "native.owner" && it.event == "process_exclusion"
            },
            "Expected synchronously flushed FATAL native.owner/process_exclusion event in PosDiag before halt(70)",
        )
    }

    @Test
    fun observeNativeOnlyNanosecondContentionDoesNotRetireMasterAndRegressionStillDenies() {
        val seam = DesktopSeamV2Double()
        val nanos = AtomicLong(10_000_000_000L)
        val regressNanos = AtomicBoolean(false)
        val terminated = AtomicInteger(0)
        val process = object : SelfOwnedProcessPlatform {
            override fun pid(): Int = 4242
            override fun principal(): SelfOwnedProcessPrincipal = seam.environment.principal
            override fun elapsedMillis(): Long = seam.elapsed.get()
            override fun elapsedRealtimeNanos(): Long =
                if (regressNanos.get()) 1_000L else nanos.addAndGet(1_000_000L)
            override fun passwordKeyFactory(): SecretKeyFactory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            override fun terminate(pid: Int) { terminated.incrementAndGet() }
            override fun info(message: String) = Unit
            override fun warn(message: String) = Unit
            override fun fatalSync(message: String) = Unit
            override fun recordExclusionBeforeTerminate(message: String): Boolean = true
        }
        val platform = object : SelfOwnedOriginalPlatform {
            override val process: SelfOwnedProcessPlatform get() = process
            override fun captureEnvironment(work: AndroidOwnedInstallationWork, profile: SelfOwnedNativeProfileV1, preparation: Boolean) = seam.environment
            override fun databaseNamespace(environment: SelfOwnedOriginalEnvironment, work: AndroidOwnedInstallationWork, ownerToken: Any) = error("unused")
            override fun signing(environment: SelfOwnedOriginalEnvironment, journal: AndroidSelfOwnedInstallationJournal, work: AndroidOwnedInstallationWork) = error("unused")
            override fun dataKeys(environment: SelfOwnedOriginalEnvironment, journal: AndroidSelfOwnedInstallationJournal, work: AndroidOwnedInstallationWork) = error("unused")
            override fun masterSdkOwner(work: AndroidOwnedInstallationWork) = error("unused")
            override fun provisionerRegistry(environment: SelfOwnedOriginalEnvironment, work: AndroidOwnedInstallationWork) = error("unused")
            override fun provisionerKeys(environment: SelfOwnedOriginalEnvironment, registry: SelfOwnedOriginalRegistryStore, work: AndroidOwnedInstallationWork) = error("unused")
            override fun historyWorkspace(source: AndroidSelfOwnedHistoryReadStorage, work: AndroidOwnedInstallationWork, environment: SelfOwnedOriginalEnvironment, original: OriginalNativeHistorySnapshot) = error("unused")
            override fun receiptMembership(owner: AndroidSelfOwnedInstallationLifetime, work: AndroidOwnedInstallationWork, environment: SelfOwnedOriginalEnvironment, readIdentity: Any?) = error("unused")
        }
        val dataKeys = object : SelfOwnedOriginalDataKeys {
            private val cfg = SelfOwnedDataKeyConfiguration(
                installationId = DomainId("19000000-0000-4000-8000-000000000301"),
                scope = scope,
                storageReference = ProtectedStorageKeyReference(DomainId("19000000-0000-4000-8000-000000000302")),
                pepperReference = ProtectedPepperReference(DomainId("19000000-0000-4000-8000-000000000303")),
            )
            override fun prepareOriginalDataKey(role: SelfOwnedTargetKeyRoleV1) = error("unused")
            override fun assertOriginalDataKeys() = Unit
            override fun assertOriginalPepperKey() = Unit
            override fun requireStorageKey() = Unit
            override fun requirePepperKey() = Unit
            override fun sealStorage(aad: ByteArray, plaintext: ByteArray, contractFailure: SelfOwnedInstallationFailureV1) = error("unused")
            override fun openStorage(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray) = error("unused")
            override fun pepperTag(message: ByteArray) = error("unused")
            override fun keyConfiguration(): SelfOwnedDataKeyConfiguration = cfg
            override fun sealJournal(aad: ByteArray, plaintext: ByteArray) = error("unused")
            override fun openJournal(aad: ByteArray, nonce: ByteArray, ciphertext: ByteArray) = error("unused")
        }
        val profile = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_2)
        val lease = checkNotNull(AndroidProvisionerProcessLease.acquire(profile))
        val work = AndroidOwnedInstallationWork(lease, process)
        val owner = AndroidSelfOwnedInstallationLifetime(platform, work, profile).also { it.opened.set(true) }
        val security = AndroidSelfOwnedLocalSecurity(owner, seam.environment, dataKeys, work)
        val pool = Executors.newFixedThreadPool(8)
        try {
            val start = CountDownLatch(1)
            val done = CountDownLatch(8)
            val nullCount = AtomicInteger(0)
            repeat(8) {
                pool.execute {
                    try {
                        start.await()
                        repeat(400) {
                            if (security.observeNativeOnly() == null) nullCount.incrementAndGet()
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }
            start.countDown()
            assertTrue(done.await(15, TimeUnit.SECONDS), "Concurrent observeNativeOnly workers timed out")
            assertEquals(0, nullCount.get(), "Concurrent observeNativeOnly() CAS contention must not fail or retire Master")
            assertFalse(owner.dataUseDeniedNoIo(), "Master data use must remain active after CAS contention")
            assertEquals(0, terminated.get())

            // Genuine nanosecond clock regression MUST still deny data use and return null.
            regressNanos.set(true)
            assertEquals(null, security.observeNativeOnly())
            assertTrue(owner.dataUseDeniedNoIo(), "Genuine nanosecond clock regression must still retire data use")
        } finally {
            pool.shutdownNow()
            lease.releaseUnusedBeforeNativeOpen()
        }
    }
}
