package com.ukkera.pos.database

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.UnavailableSalesPhysicalRecordingCapacityV2
import com.ukkera.pos.sales.store.UnavailableSalesRecordingCapacity
import com.ukkera.pos.sales.store.UnavailableSalesReturnPolicy
import com.ukkera.pos.security.*
import com.ukkera.pos.security.desktopmasterv2.LinuxTestOs
import com.ukkera.pos.security.frozen.nativeprovisionerv2.NativeProvisionerV2Fixture as N
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import kotlin.test.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * Self-authored native supporting test for #145:
 * 1. Commissions TWO independently installed Masters (Founding Master A serial=1 and Additional
 *    Branch Master B serial=2 on a separate OS root without a local company provisioner) under
 *    the same company root, while preserving the existing singleton founding CONFLICT guard.
 * 2. Authorizes a company-ROOT-signed inter-branch route between Master A and Master B, rejects
 *    a forged route signature, and activates the genuine route on both Masters.
 * 3. Executes the frozen cross-branch case across both installed Masters:
 *    - Master A dispatches 10 units / EGP 250.00 (on-hand 10 -> 0) and signs canonical export
 *      evidence with Master A's native P-256 target key.
 *    - Master B rejects tampered dispatch evidence, then accepts a partial final receipt of
 *      8 units / EGP 200.00 (`finalReceipt = true`), verifies duplicate-delivery idempotency and
 *      closed-receiving rejection, and signs canonical receipt evidence with Master B's native key.
 *    - Master A records Master B's signed receipt observation (accepted 8 / EGP 200.00,
 *      inTransit 2 / EGP 50.00).
 *    - BOTH Masters perform a full cold restart from disk and verify exact preserved transit
 *      (2 units / EGP 50.00) and destination stock (8 units / EGP 200.00).
 *    - Non-supervisor shortage settlement is refused on Master A; source supervisor with
 *      `INVENTORY_ADJUST / APPROVE` settles the 2-unit / EGP 50.00 shortage without fabricating
 *      stock or cash; BOTH Masters perform a second cold restart and pass full producer verification.
 */
class InterBranchTwoMasterNativeSupportingTest {
    private var seq = 90_000
    private fun nextId(): DomainId = DomainId("95000000-0000-4000-8000-${(++seq).toString().padStart(12, '0')}")
    private fun op(): OperationId = OperationId(nextId().value)
    private fun egp(minor: Long): Money = Money(Currency.EGP, minor)
    private val fixedTime = UtcInstant.parseCanonical("2026-11-19T10:00:00Z")

    private val skuId = DomainId("95000000-0000-4000-8000-000000000101")
    private val productId = DomainId("95000000-0000-4000-8000-000000000102")
    private val eachId = DomainId("95000000-0000-4000-8000-000000000103")
    private val priceId = DomainId("95000000-0000-4000-8000-000000000104")
    private val taxId = DomainId("95000000-0000-4000-8000-000000000105")
    private val warehouseA = DomainId("95000000-0000-4000-8000-000000000201")
    private val warehouseB = DomainId("95000000-0000-4000-8000-000000000202")

    private val headLogin = "head.one"
    private val headPass = "synthetic-head-pass-2026"
    private val installerLogin = "installer.one"
    private val installerPass = "synthetic-installer-pass"
    private val ownerAPass = "synthetic-owner-a-pass-2026"
    private val receiverBPass = "synthetic-receiver-b-pass-2026"

    private fun applied(reply: MutationReply, label: String): MutationReply.Recorded {
        val reasonSuffix = (reply as? MutationReply.Deferred)?.let { " (reason=${it.reason})" } ?: ""
        val value = assertIs<MutationReply.Recorded>(reply, "$label: expected Recorded, got $reply$reasonSuffix")
        if (!value.committed) {
            val body = runCatching { value.result.copyBytes().decodeToString() }.getOrDefault("<binary>")
            fail("$label: expected committed outcome, got code=${value.code} body=$body")
        }
        return value
    }

    private fun <T> withProvisioner(
        os: LinuxTestOs,
        profile: SelfOwnedNativeProfileV1,
        block: (SelfOwnedDesktopProvisionerV2) -> T,
    ): T {
        val platform = DesktopSelfOwnedOriginalPlatform(os)
        val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
        try {
            val environment = platform.captureEnvironment(work, profile, preparation = true)
            val registry = platform.provisionerRegistry(environment, work)
            registry.openNative()
            try {
                return block(
                    SelfOwnedDesktopProvisionerV2(
                        environment,
                        registry as SelfOwnedProvisionerRegistryStoreV2,
                        platform.provisionerKeys(environment, registry, work),
                        work,
                    ),
                )
            } finally {
                registry.closeNative()
            }
        } finally {
            runBlocking { withTimeout(30_000L) { work.requestClose { }.await() } }
        }
    }

    private suspend fun <T> withCompanyAuthority(
        os: LinuxTestOs,
        profile: SelfOwnedNativeProfileV1,
        block: (SelfOwnedDesktopAdditionalBranchAuthorityV2) -> T,
    ): T {
        val platform = DesktopSelfOwnedOriginalPlatform(os)
        val work = AndroidOwnedInstallationWork(checkNotNull(AndroidProvisionerProcessLease.acquire(profile)), platform.process)
        try {
            val environment = platform.captureEnvironment(work, profile, preparation = true)
            val registry = platform.provisionerRegistry(environment, work)
            registry.openNative()
            try {
                val authority = SelfOwnedDesktopAdditionalBranchAuthorityV2(
                    environment,
                    registry as SelfOwnedProvisionerRegistryStoreV2,
                    platform.provisionerKeys(environment, registry, work),
                    work,
                )
                val task = object : AndroidOwnedTask<T> {
                    override fun execute(): T = block(authority)
                    override fun discard(value: T) {}
                    override fun clearInputs() {}
                }
                return when (val result = work.run { task }) {
                    is AndroidOwnedResult.Value -> result.value
                    is AndroidOwnedResult.Unavailable -> error("Company authority unavailable: ${result.reason}")
                }
            } finally {
                registry.closeNative()
            }
        } finally {
            withTimeout(30_000L) { work.requestClose { }.await() }
        }
    }

    private class RunningMaster(
        val service: AndroidSelfOwnedMasterService,
        val client: LocalMasterClient,
        val credentials: LocalGatewayCredentials,
        val coordinates: SelfOwnedAllocationCoordinatesV1,
        val publications: LocalCompanyBusinessPublications?,
    ) {
        val administration: LocalMasterAdministrationClient get() = client as LocalMasterAdministrationClient
        suspend fun execute(request: MutationRequest): MutationReply = client.execute(credentials, request)
        suspend fun read(request: ReadRequest): ReadReply = client.read(credentials, request)
        suspend fun close() {
            assertTrue(service.quiesceAndClose())
        }
    }

    private suspend fun openOperationalMaster(
        os: LinuxTestOs,
        profile: SelfOwnedNativeProfileV1,
        factory: DesktopSelfOwnedMasterServiceFactory,
        login: String,
        password: String,
        authorityEpoch: Revision,
        hostCompanyPublications: Boolean,
        publicationTrust: CompanyPublicationSignatureVerifier?,
    ): RunningMaster {
        val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(os, profile))
        val coordinates = reopened.context.materialAtOpen.coordinates
        val rootIdentity = reopened.context.readOriginalCompanyRootIdentity()
        val publications = if (hostCompanyPublications) {
            assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyBusinessPublications>>(
                reopened.context.readOriginalBusinessPublications(),
            ).value
        } else null
        val localMaster = InterBranchTransferMaster(
            organizationId = coordinates.scope.organizationId,
            companyId = coordinates.scope.companyId,
            branchId = coordinates.scope.branchId,
            assignmentId = coordinates.assignmentId,
            authorityEpoch = authorityEpoch,
        )
        val interBranchAuthority = NativeLocalStockInterBranchAuthority(localMaster, rootIdentity)
        val verifier = publicationTrust
            ?: NativeCompanyPublicationSignatureVerifier(checkNotNull(publications).trust)
        val registry = LocalBranchCommerceRegistry(
            signatures = verifier,
            returnPolicy = UnavailableSalesReturnPolicy,
            recordingCapacity = UnavailableSalesRecordingCapacity,
            physicalRecordingCapacity = UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications,
            interBranchAuthority = interBranchAuthority,
        )
        val opened = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(
            factory.fromOriginalContext(
                reopened.context,
                registry.commands,
                registry.reads,
                UnavailablePhysicalRecordingExecutionGate,
                registry.nativeOriginalImports,
                registry.stockProjection,
                registry.historyProducer,
            ),
            "Operational open failed",
        )
        val service = opened.service
        assertEquals(LocalMasterLifecycleMode.OPERATIONAL, service.mode.value)
        val client = checkNotNull(service.client)
        val connection = checkNotNull(service.localConnectionId)
        val auth = assertIs<LocalAuthenticationResult.Authenticated>(
            client.signIn(connection, LocalLoginIdentifier(login), password.toCharArray()),
        )
        return RunningMaster(service, client, LocalGatewayCredentials(connection, auth.tokens.access), coordinates, publications)
    }

    private fun flipFirstHexChar(hex: String): String {
        val replacement = if (hex[0] == 'a') 'b' else 'a'
        return replacement + hex.substring(1)
    }

    private suspend fun activatePolicyOnMasterA(masterA: RunningMaster, policy: ActivatedLocalPolicy) {
        val original = masterA.service.originalLocalClient()
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeePolicyActivationAction>>(
            original.prepareEmployeePolicy(DomainId.random(), policy),
        ).value
        val secret = headPass.toCharArray()
        val approved = try {
            assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeePolicyActivationAuthorityReceipt>>(
                original.approveEmployeePolicy(prepared, headLogin, secret),
            ).value
        } finally {
            secret.fill('\u0000')
        }
        withTimeout(10_000) {
            var activation = original.activateEmployeePolicy(approved, policy)
            while (activation == LocalCredentialAdministrationResult.Busy) {
                delay(50)
                activation = original.activateEmployeePolicy(approved, policy)
            }
            assertIs<LocalCredentialAdministrationResult.Applied>(activation)
        }
    }

    @Test
    fun twoBranchCommissioningAndFrozenPartialReceiptShortageSurviveColdRestarts(): Unit = runBlocking {
        val ownerOnly = PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------"))
        val rootDir = Files.createTempDirectory(Path.of("/var/tmp"), "inter-branch-two-master-test", ownerOnly)
        val dirA = Files.createDirectory(rootDir.resolve("master-a"), ownerOnly)
        val dirB = Files.createDirectory(rootDir.resolve("master-b"), ownerOnly)
        val targetIdentityA = N.macIdentity
        val targetIdentityB = SelfOwnedMacServiceIdentityV2(
            "com.ukkera.pos.local.desktop.master.branch2",
            "ABCDE12345",
            "f".repeat(64),
        )
        val bindingA = N.binding(targetIdentityA)
        val bindingB = N.binding(targetIdentityB)
        val osA = LinuxTestOs(dirA, bindingA) { System.err.println("Master A OS: $it") }
        val osB = LinuxTestOs(dirB, bindingB) { System.err.println("Master B OS: $it") }
        val profileA = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_1)
        val profileB = SelfOwnedNativeProfileV1.training(LocalTrainingCompositionSlot.TRAINING_2)
        val factoryA = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val factoryB = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)

        var masterA: RunningMaster? = null
        var masterB: RunningMaster? = null
        try {
            val limits = PermissionLimits(Money(Currency.EGP, 1_000_000), 10_000)
            val (coordsA, coordsB) = commissionFoundingAndAdditionalBranch(
                osA, profileA, factoryA, osB, profileB, factoryB, bindingB, limits,
            )

            // 5. Open BOTH Masters operationally and verify distinct native target keys & shared company root identity.
            masterA = openOperationalMaster(osA, profileA, factoryA, "owner.a", ownerAPass, Revision(1), true, null)
            val pubVerifier = NativeCompanyPublicationSignatureVerifier(checkNotNull(masterA.publications).trust)
            masterB = openOperationalMaster(osB, profileB, factoryB, "receiver.b", receiverBPass, Revision(1), false, pubVerifier)

            val rootA = masterA.service.originalCompanyRootIdentity()
            val rootB = masterB.service.originalCompanyRootIdentity()
            assertEquals(rootA, rootB, "Both installed Masters must retain the exact same company root identity")
            val keyA = masterA.service.originalTargetPublicKeyHex()
            val keyB = masterB.service.originalTargetPublicKeyHex()
            assertNotEquals(keyA, keyB, "Master A and Master B must hold distinct native P-256 target keys")

            // 6-7. Seed opening stock (10 / EGP 250.00) on Master A, warehouse on Master B, and authorize & activate route A -> B.
            val (reopenedA, routeAuthId) = seedOpeningStockAndActivateRoute(
                masterA, masterB, osA, profileA, factoryA, coordsA, coordsB, keyA, keyB,
            )
            masterA = reopenedA

            // 8-11. Dispatch 10 / EGP 250.00 -> partial final receipt 8 / EGP 200.00 -> source receipt observation.
            val (transferId, receiveOp) = executeDispatchAndPartialReceipt(masterA, masterB, routeAuthId)

            // 12. COLD RESTART #1 of BOTH Masters from disk!
            masterA.close(); masterA = null
            masterB.close(); masterB = null
            osA.nextBoot()
            osB.nextBoot()
            masterA = openOperationalMaster(osA, profileA, factoryA, "owner.a", ownerAPass, Revision(1), true, null)
            val pubVerifier2 = NativeCompanyPublicationSignatureVerifier(checkNotNull(masterA.publications).trust)
            masterB = openOperationalMaster(osB, profileB, factoryB, "receiver.b", receiverBPass, Revision(1), false, pubVerifier2)

            // 13. Verify 2 / EGP 50.00 remain in transit, deny non-supervisor shortage, elevate policy & settle shortage.
            val lossEvidenceId = verifyAfterRestart1AndSettleShortage(masterA, masterB, coordsA, limits, transferId, receiveOp)

            // 14. COLD RESTART #2 of BOTH Masters from disk & verify final zero-fabrication invariants!
            masterA.close(); masterA = null
            masterB.close(); masterB = null
            osA.nextBoot()
            osB.nextBoot()
            masterA = openOperationalMaster(osA, profileA, factoryA, "owner.a", ownerAPass, Revision(1), true, null)
            val pubVerifier3 = NativeCompanyPublicationSignatureVerifier(checkNotNull(masterA.publications).trust)
            masterB = openOperationalMaster(osB, profileB, factoryB, "receiver.b", receiverBPass, Revision(1), false, pubVerifier3)

            verifyFinalTotalsAfterRestart2(masterA, masterB, transferId, lossEvidenceId)
            println("POS_145_TWO_MASTER_INTER_BRANCH_VERIFIED dispatch=10/25000 receive=8/20000 shortage=2/5000 cold_restarts=2")
        } finally {
            withContext(NonCancellable) {
                runCatching { masterA?.close() }
                runCatching { masterB?.close() }
                runCatching { rootDir.toFile().deleteRecursively() }
            }
        }
    }

    private suspend fun commissionFoundingAndAdditionalBranch(
        osA: LinuxTestOs,
        profileA: SelfOwnedNativeProfileV1,
        factoryA: DesktopSelfOwnedMasterServiceFactory,
        osB: LinuxTestOs,
        profileB: SelfOwnedNativeProfileV1,
        factoryB: DesktopSelfOwnedMasterServiceFactory,
        bindingB: SelfOwnedNativeInstalledTargetBindingV1,
        limits: PermissionLimits,
    ): Pair<SelfOwnedAllocationCoordinatesV1, SelfOwnedAllocationCoordinatesV1> {
        // 1. Provision Company + Head + Founding Branch A (serial 1) on osA.
        val founding = LocalCompanyFoundingFactsV1(
            SelfOwnedCompanyFactsV1("Synthetic Two-Branch Co", "Synthetic Owner", installerLogin, SelfOwnedKeyProtectionV1.OS_ISOLATED),
            "Synthetic Head",
            headLogin,
            LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
            LocalCompanyHeadPurposeV1.entries.toSet(),
        )
        val company = withProvisioner(osA, profileA) { p ->
            p.completeNewCompanyAndHead(
                p.prepareNewCompanyAndHead(founding),
                installerPass.toCharArray(),
                headPass.toCharArray(),
            )
        }
        withProvisioner(osA, profileA) { p ->
            p.issueOriginalPreparation(
                p.prepareOriginalBranch("Founding Branch A", company.rootFingerprint),
                installerLogin,
                installerPass.toCharArray(),
            )
        }
        // Verify singleton founding profile guard is strictly preserved!
        val singletonConflict = assertFailsWith<SelfOwnedFailureV1> {
            withProvisioner(osA, profileA) { p ->
                p.prepareOriginalBranch("Duplicate Founding Branch", company.rootFingerprint)
            }
        }
        assertEquals(SelfOwnedInstallationFailureV1.CONFLICT, singletonConflict.reason)

        // 2. Prepare & install Founding Master A (initially with PERFORM but NOT ADMINISTER on INVENTORY_ADJUST
        //    so we can verify non-supervisor shortage settlement refusal before elevating policy).
        val prepA = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.prepare(osA, profileA))
        val coordsA = prepA.context.materialAtOpen.coordinates
        prepA.context.close()
        val ctxA = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(osA, profileA)).context
        val instA = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factoryA.forOriginalInstallation(ctxA)).service
        val actionsA = setOf(
            SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, SecurityAction.DEVICE_ADMINISTRATION,
            SecurityAction.OPERATION_RESULT_RECOVERY, SecurityAction.INVENTORY_ADJUST,
            SecurityAction.CATALOG_ACTIVATE, SecurityAction.WAREHOUSE_CONFIGURE,
            SecurityAction.OPENING_INVENTORY_APPROVE, SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
        )
        val grantsA = actionsA.flatMap { action ->
            val verbs = if (action == SecurityAction.INVENTORY_ADJUST) listOf(PermissionVerb.PERFORM)
            else listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER)
            verbs.map { verb ->
                PermissionGrant(Permission(action, verb), coordsA.scope, GrantEffect.ALLOW, limits, OwnerAccess.OWN_ONLY, coordsA.firstActorId)
            }
        }
        val accountA = LocalAccountProvisioning(
            coordsA.firstActorId,
            LocalLoginIdentifier("owner.a"),
            ActivatedLocalPolicy(coordsA.scope, coordsA.firstActorId, Revision(0), grantsA, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            setOf(coordsA.deviceId),
        )
        val defA = instA.prepareOriginalDefinition(accountA, Revision(1))
        var resA = instA.installOriginal(defA.definition, headLogin, headPass.toCharArray(), ownerAPass.toCharArray())
        if (resA == LocalMasterInstallationOutcome.AcknowledgementPending) resA = instA.resumeOriginalAcknowledgement()
        assertIs<LocalMasterInstallationOutcome.Installed>(resA)
        assertTrue(instA.quiesceAndClose())

        // 3. Provision Additional Branch B (serial 2) from Master A's company authority for Master B's distinct target.
        val packetB = withProvisioner(osA, profileA) { p ->
            val actionB = p.prepareAdditionalBranch("Remote Branch B", bindingB, company.rootFingerprint)
            p.issueAdditionalBranchPreparation(actionB, installerLogin, installerPass.toCharArray())
        }
        assertEquals(2L, packetB.preparation.preparation.serial)
        assertEquals(coordsA.scope.companyId, packetB.preparation.preparation.coordinates.scope.companyId)
        assertNotEquals(coordsA.scope.branchId, packetB.preparation.preparation.coordinates.scope.branchId)

        // 4. Prepare & install Master B on completely separate osB (no local company provisioner directory!).
        val prepB = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.prepareAdditionalBranch(osB, profileB, packetB),
        )
        val coordsB = prepB.context.materialAtOpen.coordinates
        prepB.context.close()
        val ctxB = assertIs<SelfOwnedNativeOpenResult.Opened>(DesktopSelfOwnedInstallationOwner.open(osB, profileB)).context
        val instB = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(factoryB.forOriginalInstallation(ctxB)).service
        val authorizer = object : AdditionalBranchInstallationAuthorizerV2 {
            override suspend fun readHumanReference(): LocalInstallationHumanReferenceV2 =
                withCompanyAuthority(osA, profileA) { it.readHumanReference() }

            override suspend fun approveAttempt(
                snapshot: LocalBranchInstallationSnapshotV2,
                facts: LocalInstallationAttemptFactsV2,
                headLogin: String,
                headSecret: CharArray,
            ): LocalInstallationSignedApprovalV2 =
                withCompanyAuthority(osA, profileA) { it.approveAttempt(snapshot, facts, headLogin, headSecret) }

            override suspend fun acknowledgeCompletion(
                snapshot: LocalBranchInstallationSnapshotV2,
                facts: LocalInstallationAttemptFactsV2,
                approvals: LocalInstallationOriginalApprovalsV2,
                receipt: LocalBranchInstallationReceiptV2,
                childFacts: LocalInstallationCompletedChildFactsV2,
            ): LocalInstallationSignedAcknowledgementV2 =
                withCompanyAuthority(osA, profileA) { it.acknowledgeCompletion(snapshot, facts, approvals, receipt, childFacts) }
        }
        val humanRef = authorizer.readHumanReference()
        val actionsB = setOf(
            SecurityAction.OPERATION_RESULT_RECOVERY, SecurityAction.INVENTORY_ADJUST,
            SecurityAction.WAREHOUSE_CONFIGURE, SecurityAction.INVENTORY_QUANTITY_READ,
            SecurityAction.INVENTORY_COST_READ,
        )
        val grantsB = actionsB.flatMap { action ->
            listOf(PermissionVerb.PERFORM, PermissionVerb.ADMINISTER).map { verb ->
                PermissionGrant(Permission(action, verb), coordsB.scope, GrantEffect.ALLOW, limits, OwnerAccess.OWN_ONLY, coordsB.firstActorId)
            }
        }
        val accountB = LocalAccountProvisioning(
            coordsB.firstActorId,
            LocalLoginIdentifier("receiver.b"),
            ActivatedLocalPolicy(coordsB.scope, coordsB.firstActorId, Revision(0), grantsB, LocalSessionPolicy(2), ThrottlePolicy(), approvalPolicy = null),
            LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
            setOf(coordsB.deviceId),
        )
        val defB = instB.prepareAdditionalBranchDefinition(humanRef, accountB, Revision(1))
        val resB = instB.installAdditionalBranch(defB.definition, authorizer, headLogin, headPass.toCharArray(), receiverBPass.toCharArray())
        assertIs<LocalMasterInstallationOutcome.Installed>(resB, "Additional-branch Master B install failed: $resB")
        assertTrue(instB.quiesceAndClose())
        return coordsA to coordsB
    }

    private suspend fun seedOpeningStockAndActivateRoute(
        initialMasterA: RunningMaster,
        masterB: RunningMaster,
        osA: LinuxTestOs,
        profileA: SelfOwnedNativeProfileV1,
        factoryA: DesktopSelfOwnedMasterServiceFactory,
        coordsA: SelfOwnedAllocationCoordinatesV1,
        coordsB: SelfOwnedAllocationCoordinatesV1,
        keyA: String,
        keyB: String,
    ): Pair<RunningMaster, DomainId> {
        applied(initialMasterA.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), nextId(), "branch.a.init")), "initA")
        val publishedSku = LocalPublishedSkuV1(
            CompanyScope(coordsA.scope.organizationId, coordsA.scope.companyId), nextId(), skuId,
            productId, Revision(0), Revision(0), LocalNamesV1("Transfer Widget", "صنف تحويل"),
            "XFER-001", emptyList(), eachId, 0, LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL,
            false, true, true, true, emptyList(),
            listOf(
                LocalPriceV1(
                    priceId, Revision(0), null, 0, Quantity(eachId, 1, 0),
                    effectiveFrom = fixedTime, unitPrice = UnitPrice.parse(Currency.EGP, "25"),
                    inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(taxId, Revision(0), "ZERO", PercentageRate.parse("0")),
                ),
            ),
            unitDefinitions = listOf(CatalogUnit(eachId, Code.exact("EA"), UnitDimension.COUNT, 0)),
            productDefinition = LocalPublishedProductV1(
                productId, Revision(0), LocalNamesV1("Transfer Product", "منتج تحويل"),
                emptyList(), emptyList(), emptyList(), LocalProductStatusV1.ACTIVE,
            ),
            variantValues = emptyList(),
        )
        val pubAction = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            checkNotNull(initialMasterA.publications).prepare(
                CompanyBusinessPublicationProposal(
                    publishedSku.company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    publishedSku.publicationId, skuId, LocalConfigurationCodec.canonicalPublication(publishedSku),
                ),
            ),
        ).value
        val reviewedPub = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            initialMasterA.publications.review(pubAction.originalActionId),
        ).value
        val signedSku = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            initialMasterA.publications.approve(reviewedPub, headLogin, headPass.toCharArray()),
        ).value.readNativeCompanySku()
        applied(initialMasterA.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)))), "installSkuA")
        applied(initialMasterA.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseA, LocalNamesV1("Branch A Main", "مخزن أ"), true))))), "whA")
        val openingBasis = nextId()
        val openingAlloc = nextId()
        applied(
            initialMasterA.execute(
                MutationRequest(
                    op(),
                    LocalConfigurationProfile.COMMAND,
                    LocalConfigurationCodec.encode(
                        LocalConfigurationRequestV1.ApproveReceiving(
                            LocalReceivingApprovalV1(
                                openingBasis, LocalBasisKindV1.OPENING, null, fixedTime, null,
                                listOf(LocalApprovedStockLineV1(openingAlloc, skuId, warehouseA, Quantity(eachId, 10, 0), egp(25_000), false)),
                            ),
                        ),
                    ),
                ),
            ),
            "openingBasisA",
        )
        applied(
            initialMasterA.execute(
                LocalStockRelationalCommandsV2.opening(
                    op(),
                    LocalGoodsReceiptRequest(
                        nextId(), openingBasis, Revision(0),
                        listOf(LocalStockItemVersion(skuId, null)),
                        listOf(
                            LocalGoodsReceiptLine(
                                nextId(), openingAlloc, nextId(), skuId, warehouseA,
                                Quantity(eachId, 10, 0), null, null, null, LocalReceiptDisposition.RELEASED, egp(25_000),
                            ),
                        ),
                        "branch.a.opening",
                    ),
                ),
            ),
            "openingA",
        )

        applied(masterB.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), nextId(), "branch.b.init")), "initB")
        applied(masterB.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseB, LocalNamesV1("Branch B Main", "مخزن ب"), true))))), "whB")

        val routeAuthId = nextId()
        initialMasterA.close()
        val signedRoute = withCompanyAuthority(osA, profileA) { auth ->
            auth.authorizeInterBranchRoute(
                routeAuthorizationId = routeAuthId,
                sourceBranchId = coordsA.scope.branchId,
                sourceAuthorityEpoch = Revision(1),
                sourceTargetPublicKeyHex = keyA,
                destinationBranchId = coordsB.scope.branchId,
                destinationAuthorityEpoch = Revision(1),
                destinationTargetPublicKeyHex = keyB,
                headLogin = headLogin,
                headSecret = headPass.toCharArray(),
            )
        }
        val masterA = openOperationalMaster(osA, profileA, factoryA, "owner.a", ownerAPass, Revision(1), true, null)

        val forgedRoute = signedRoute.copy(rootSignatureHex = flipFirstHexChar(signedRoute.rootSignatureHex))
        val forgedReply = masterA.execute(
            LocalStockRelationalCommandsV2.activateInterBranchRoute(
                op(),
                LocalInterBranchRouteActivationRequest(forgedRoute, "route.forged"),
            ),
        )
        assertFalse((forgedReply as? MutationReply.Recorded)?.committed == true, "Forged route must be rejected, got $forgedReply")

        applied(
            masterA.execute(LocalStockRelationalCommandsV2.activateInterBranchRoute(op(), LocalInterBranchRouteActivationRequest(signedRoute, "route.activate.a"))),
            "activateRouteA",
        )
        applied(
            masterB.execute(LocalStockRelationalCommandsV2.activateInterBranchRoute(op(), LocalInterBranchRouteActivationRequest(signedRoute, "route.activate.b"))),
            "activateRouteB",
        )
        return masterA to routeAuthId
    }

    private suspend fun executeDispatchAndPartialReceipt(
        masterA: RunningMaster,
        masterB: RunningMaster,
        routeAuthId: DomainId,
    ): Pair<DomainId, OperationId> {
        val transferId = nextId()
        val dispatchOp = op()
        applied(
            masterA.execute(
                LocalStockRelationalCommandsV2.dispatchInterBranch(
                    dispatchOp,
                    LocalInterBranchDispatchRequest(
                        transferId = transferId,
                        routeAuthorizationId = routeAuthId,
                        sourceEventId = nextId(),
                        source = LocalStockPositionRef(skuId, warehouseA, null, StockCustody.RELEASED),
                        destinationWarehouseId = warehouseB,
                        expectedItemRevision = Revision(1),
                        quantity = Quantity(eachId, 10, 0),
                        reasonCode = "transfer.dispatch.a-to-b",
                    ),
                ),
            ),
            "dispatchA",
        )
        val qtyA = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(masterA.read(LocalStockCommands.quantities(skuId))).payload).rows.single()
        assertEquals(Quantity(eachId, 0, 0), qtyA.onHand)
        val costA = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(masterA.read(LocalStockCommands.costs(skuId))).payload).rows.single()
        assertEquals(egp(0), costA.carryingValue)

        val viewA1 = checkNotNull(
            LocalStockRelationalQueriesV2.decodeInterBranchTransfer(
                assertIs<ReadReply.Data>(masterA.read(LocalStockRelationalQueriesV2.interBranchTransfer(transferId))).payload,
            ),
        )
        assertEquals(Quantity(eachId, 10, 0), viewA1.inTransit)
        assertEquals(egp(25_000), viewA1.inTransitValue)
        val dispatchCommit = checkNotNull(viewA1.dispatchCommit)
        val dispatchSig = masterA.service.signInterBranchTransferCommit(InterBranchTransferEvidenceCodecV1.signingMessage(dispatchCommit))
        val dispatchEvidence = InterBranchTransferEvidenceV1(dispatchCommit, dispatchSig)

        val tamperedDispatch = dispatchEvidence.copy(signature = flipFirstHexChar(dispatchEvidence.signature))
        val tamperedReply = masterB.execute(
            LocalStockRelationalCommandsV2.receiveInterBranch(
                op(),
                LocalInterBranchReceiveRequest(tamperedDispatch, nextId(), Revision(0), null, Quantity(eachId, 8, 0), true, "receive.tampered"),
            ),
        )
        assertFalse((tamperedReply as? MutationReply.Recorded)?.committed == true, "Tampered dispatch must be rejected, got $tamperedReply")

        val receiveOp = op()
        val receiveRequest = LocalStockRelationalCommandsV2.receiveInterBranch(
            receiveOp,
            LocalInterBranchReceiveRequest(
                dispatchEvidence = dispatchEvidence,
                destinationEventId = nextId(),
                expectedRevision = Revision(0),
                expectedItemRevision = null,
                acceptedQuantity = Quantity(eachId, 8, 0),
                finalReceipt = true,
                reasonCode = "transfer.receive.partial.final",
            ),
        )
        val receiveFirst = applied(masterB.execute(receiveRequest), "receiveB")
        val receiveReplay = applied(masterB.execute(receiveRequest), "receiveB.replay")
        assertTrue(receiveReplay.replayed)
        assertEquals(receiveFirst.result, receiveReplay.result)

        val extraReceive = masterB.execute(
            LocalStockRelationalCommandsV2.receiveInterBranch(
                op(),
                LocalInterBranchReceiveRequest(dispatchEvidence, nextId(), Revision(1), Revision(1), Quantity(eachId, 2, 0), true, "receive.after.final"),
            ),
        )
        assertFalse((extraReceive as? MutationReply.Recorded)?.committed == true, "Post-final receipt must be rejected, got $extraReceive")

        val qtyB = LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(masterB.read(LocalStockCommands.quantities(skuId))).payload).rows.single()
        assertEquals(Quantity(eachId, 8, 0), qtyB.onHand)
        val costB = LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(masterB.read(LocalStockCommands.costs(skuId))).payload).rows.single()
        assertEquals(egp(20_000), costB.carryingValue)

        val viewB1 = checkNotNull(
            LocalStockRelationalQueriesV2.decodeInterBranchTransfer(
                assertIs<ReadReply.Data>(masterB.read(LocalStockRelationalQueriesV2.interBranchTransfer(transferId))).payload,
            ),
        )
        assertEquals(Quantity(eachId, 8, 0), viewB1.accepted)
        assertEquals(egp(20_000), viewB1.acceptedValue)
        assertEquals(Quantity(eachId, 2, 0), viewB1.inTransit)
        assertEquals(egp(5_000), viewB1.inTransitValue)
        val receiptCommit = checkNotNull(viewB1.latestReceiptCommit)
        val receiptSig = masterB.service.signInterBranchTransferCommit(InterBranchTransferEvidenceCodecV1.signingMessage(receiptCommit))
        val receiptEvidence = InterBranchTransferEvidenceV1(receiptCommit, receiptSig)

        applied(
            masterA.execute(
                LocalStockRelationalCommandsV2.recordInterBranchReceipt(
                    op(),
                    LocalInterBranchReceiptObservationRequest(receiptEvidence, Revision(0), "transfer.observe.receipt"),
                ),
            ),
            "recordReceiptA",
        )
        return transferId to receiveOp
    }

    private suspend fun verifyAfterRestart1AndSettleShortage(
        masterA: RunningMaster,
        masterB: RunningMaster,
        coordsA: SelfOwnedAllocationCoordinatesV1,
        limits: PermissionLimits,
        transferId: DomainId,
        receiveOp: OperationId,
    ): DomainId {
        val viewAAfterRestart1 = checkNotNull(
            LocalStockRelationalQueriesV2.decodeInterBranchTransfer(
                assertIs<ReadReply.Data>(masterA.read(LocalStockRelationalQueriesV2.interBranchTransfer(transferId))).payload,
            ),
        )
        assertEquals(Quantity(eachId, 8, 0), viewAAfterRestart1.accepted)
        assertEquals(egp(20_000), viewAAfterRestart1.acceptedValue)
        assertEquals(Quantity(eachId, 2, 0), viewAAfterRestart1.inTransit)
        assertEquals(egp(5_000), viewAAfterRestart1.inTransitValue)
        assertNull(viewAAfterRestart1.recordedLoss)
        assertEquals(
            Quantity(eachId, 0, 0),
            LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(masterA.read(LocalStockCommands.quantities(skuId))).payload).rows.single().onHand,
        )
        assertEquals(
            Quantity(eachId, 8, 0),
            LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(masterB.read(LocalStockCommands.quantities(skuId))).payload).rows.single().onHand,
        )
        assertEquals(
            egp(20_000),
            LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(masterB.read(LocalStockCommands.costs(skuId))).payload).rows.single().carryingValue,
        )

        val lossEvidenceId = nextId()
        val shortageReq = LocalStockRelationalCommandsV2.settleInterBranchShortage(
            op(),
            LocalInterBranchShortageSettlementRequest(transferId, receiveOp, lossEvidenceId, "transit.shortage.confirmed"),
        )
        val deniedShortage = masterA.execute(shortageReq)
        assertEquals(
            DeferredReason.AUTHORIZATION_DENIED,
            assertIs<MutationReply.Deferred>(deniedShortage, "Non-supervisor shortage must be denied, got $deniedShortage").reason,
        )

        val currentPolicyA = assertIs<LocalAdministrationReadResult.Available>(
            masterA.administration.readAdministration(
                masterA.credentials,
                LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, coordsA.firstActorId),
            ),
        ).view.accountDetail!!.policy
        activatePolicyOnMasterA(
            masterA,
            ActivatedLocalPolicy(
                coordsA.scope,
                coordsA.firstActorId,
                currentPolicyA.revision.next(),
                currentPolicyA.grants + PermissionGrant(
                    Permission(SecurityAction.INVENTORY_ADJUST, PermissionVerb.ADMINISTER),
                    coordsA.scope,
                    GrantEffect.ALLOW,
                    limits,
                    OwnerAccess.OWN_ONLY,
                    coordsA.firstActorId,
                ),
                currentPolicyA.sessionPolicy,
                currentPolicyA.throttlePolicy,
                currentPolicyA.approvalPolicy,
                currentPolicyA.employeeCreationConfiguration,
            ),
        )
        applied(masterA.execute(shortageReq), "settleShortageA")
        return lossEvidenceId
    }

    private suspend fun verifyFinalTotalsAfterRestart2(
        masterA: RunningMaster,
        masterB: RunningMaster,
        transferId: DomainId,
        lossEvidenceId: DomainId,
    ) {
        val finalA = checkNotNull(
            LocalStockRelationalQueriesV2.decodeInterBranchTransfer(
                assertIs<ReadReply.Data>(masterA.read(LocalStockRelationalQueriesV2.interBranchTransfer(transferId))).payload,
            ),
        )
        assertEquals(Quantity(eachId, 8, 0), finalA.accepted)
        assertEquals(egp(20_000), finalA.acceptedValue)
        assertEquals(Quantity(eachId, 0, 0), finalA.inTransit)
        assertEquals(egp(0), finalA.inTransitValue)
        val loss = assertNotNull(finalA.recordedLoss)
        assertEquals(Quantity(eachId, 2, 0), loss.quantity)
        assertEquals(egp(5_000), loss.carryingValue)
        assertEquals(lossEvidenceId, loss.lossEvidenceId)
        assertNotNull(finalA.shortageCommit)

        assertEquals(
            Quantity(eachId, 0, 0),
            LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(masterA.read(LocalStockCommands.quantities(skuId))).payload).rows.single().onHand,
        )
        assertEquals(
            egp(0),
            LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(masterA.read(LocalStockCommands.costs(skuId))).payload).rows.single().carryingValue,
        )
        assertEquals(
            Quantity(eachId, 8, 0),
            LocalStockQueries.decodeQuantities(assertIs<ReadReply.Data>(masterB.read(LocalStockCommands.quantities(skuId))).payload).rows.single().onHand,
        )
        assertEquals(
            egp(20_000),
            LocalStockQueries.decodeCosts(assertIs<ReadReply.Data>(masterB.read(LocalStockCommands.costs(skuId))).payload).rows.single().carryingValue,
        )
    }
}
