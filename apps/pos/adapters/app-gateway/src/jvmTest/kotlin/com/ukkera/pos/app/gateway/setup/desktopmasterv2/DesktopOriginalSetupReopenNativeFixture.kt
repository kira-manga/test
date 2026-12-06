package com.ukkera.pos.app.gateway.setup.desktopmasterv2

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.gateway.DesktopClientJournalStorages
import com.ukkera.pos.app.gateway.setup.DesktopLocalSetupExecution
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupNativeServices
import com.ukkera.pos.app.gateway.setup.DesktopMasterSetupPlatform
import com.ukkera.pos.app.gateway.setup.DesktopSetupStorages
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupReceiptView
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.database.DesktopSelfOwnedMasterDiagnostics
import com.ukkera.pos.database.DesktopSelfOwnedMasterNativeOwner
import com.ukkera.pos.database.DesktopSelfOwnedMasterServiceFactory
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.DesktopMasterClientJournalCustody
import com.ukkera.pos.security.DesktopMasterServiceDirectories
import com.ukkera.pos.security.DesktopSelfOwnedEnrollmentSource
import com.ukkera.pos.security.DesktopSelfOwnedInstallationOwner
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalAdministrationDirectory
import com.ukkera.pos.security.LocalAdministrationQuery
import com.ukkera.pos.security.LocalAdministrationReadResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import com.ukkera.pos.security.MacInstalledApplicationIdentity
import com.ukkera.pos.security.MacKeychainSecureIdentityStore
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedInstalledIdentityResultV2
import com.ukkera.pos.security.SelfOwnedInstalledIdentityTargetV2
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.security.SelfOwnedMacServiceIdentityV2
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedWindowsServiceIdentityV2
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.security.WindowsDpapiSecureIdentityStore
import com.ukkera.pos.security.WindowsInstalledApplicationIdentity
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import dev.p2pkit.core.security.JvmSecureIdentityStore
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Genuine native-target executable synthetic fixtures for Windows (E3-020 / #240) and macOS
 * (E3-027 / #247), addressing #446.
 *
 * Unlike the Linux profile simulations ([MacMinimalSetupReopenFixtureTest] and
 * `WindowsMinimalSetupReopenPlatformFixtureTest`), this fixture binds the shared
 * [LocalSetupCoordinator], current Room (`DesktopSelfOwnedMasterServiceFactory`), native
 * enrollment source, native client journals, native SDK identity store, and
 * [DesktopSelfOwnedInstallationOwner] directly to the host OS's production custody adapter:
 * - Windows (`WindowsDesktopOriginalOs`): SCM service SID + account SID, ProgramData NTFS DACL,
 *   CNG P-256 keys, DPAPI identity store, and Windows boot session.
 * - macOS (`MacDesktopOriginalOs`): Developer-ID-signed `.app` bundle identity, APFS owner-only
 *   Application Support custody, macOS Data Protection Keychain, and Darwin boot session UUID.
 *
 * Owner-installed real-machine acceptance remains separately tracked (#61).
 */
internal object DesktopOriginalSetupReopenNativeFixture {
    data class AssertionRecord(
        val id: String,
        val status: String,
        val detail: String,
    )

    data class RunReport(
        val targetRow: String,
        val platform: String,
        val hostOs: String,
        val hostArch: String,
        val evidenceClass: String,
        val explicitAckPhaseObserved: Boolean,
        val originalReceiptSummary: Map<String, String>,
        val assertions: List<AssertionRecord>,
        val overallStatus: String,
        val failureClass: String? = null,
        val failureMessage: String? = null,
    )

    fun execute(
        targetRow: String,
        platformLabel: String,
        service: SelfOwnedInstalledIdentityTargetV2,
        slot: LocalTrainingCompositionSlot,
        companyName: String,
        branchName: String,
        identityStoreFactory: () -> JvmSecureIdentityStore,
        verifyTargetIdentity: () -> String,
        outputDir: Path,
    ): RunReport = runBlocking {
        val stagesFile = outputDir.resolve("setup-reopen-stages.txt")
        fun stage(line: String) {
            Files.writeString(stagesFile, "$line\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND)
        }

        val assertions = mutableListOf<AssertionRecord>()
        fun recordPass(id: String, detail: String) {
            assertions += AssertionRecord(id, "PASS", detail)
            stage("PASS:$id:$detail")
        }

        val installerSecret = "synthetic-${platformLabel}-installer-pass-2026"
        val headSecret = "synthetic-${platformLabel}-head-pass-2026"
        val ownerPassword = "synthetic-${platformLabel}-owner-pass-2026"
        var explicitAckObserved = false
        var receiptSummary: Map<String, String> = emptyMap()
        var failure: Throwable? = null

        fun firstAccount(review: LocalSetupBranchReview): LocalAccountProvisioning {
            val scope = BranchScope(review.organizationId, review.companyId, review.branchId)
            val actor = review.firstActorId
            fun grant(action: SecurityAction, verb: PermissionVerb, targets: Set<DomainId>? = null) =
                PermissionGrant(
                    Permission(action, verb),
                    scope,
                    GrantEffect.ALLOW,
                    PermissionLimits(),
                    OwnerAccess.OWN_ONLY,
                    actor,
                    targets,
                    null,
                )
            val grants = listOf(
                grant(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, PermissionVerb.ADMINISTER, setOf(actor)),
                grant(SecurityAction.DEVICE_ADMINISTRATION, PermissionVerb.ADMINISTER, setOf(review.deviceId)),
                grant(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM),
            )
            return LocalAccountProvisioning(
                actor,
                LocalLoginIdentifier("owner.one"),
                ActivatedLocalPolicy(
                    scope,
                    actor,
                    Revision(0),
                    grants,
                    LocalSessionPolicy(2),
                    ThrottlePolicy(),
                    approvalPolicy = null,
                ),
                LocalTokenPolicy(30L * 60_000L, 8L * 3_600_000L),
                setOf(review.deviceId),
            )
        }

        suspend fun LocalSetupCoordinator.settle(expected: LocalSetupPhase, step: String): LocalSetupView {
            val settled = withTimeoutOrNull(180_000L) { state.first { it.work == null } }
                ?: error("$step did not settle: phase=${state.value.phase} work=${state.value.work}")
            check(settled.phase == expected) {
                "$step: expected $expected, was ${settled.phase} problem=${settled.problem} native=${settled.nativeProblem}"
            }
            return settled
        }

        fun compose(storages: DesktopSetupStorages): Pair<LocalSetupCoordinator, DesktopMasterSetupNativeServices> {
            val factory = DesktopSelfOwnedMasterServiceFactory(
                DesktopSelfOwnedMasterNativeOwner,
                DesktopSelfOwnedMasterDiagnostics,
            )
            val services = DesktopMasterSetupNativeServices(
                DesktopMasterSetupPlatform(
                    openProvisioner = { originalOnly ->
                        if (originalOnly) DesktopSelfOwnedEnrollmentSource.openTrainingOriginal(service, slot)
                        else DesktopSelfOwnedEnrollmentSource.openTraining(service, slot)
                    },
                    openTarget = { preparation ->
                        if (preparation) DesktopSelfOwnedInstallationOwner.prepareTraining(service, slot)
                        else DesktopSelfOwnedInstallationOwner.openTraining(service, slot)
                    },
                    factory = factory,
                    identityStore = identityStoreFactory,
                    clientJournals = {
                        DesktopClientJournalStorages.masterService(
                            DesktopMasterClientJournalCustody.openTraining(service, slot),
                        )
                    },
                ),
                slot,
            )
            val coordinator = LocalSetupCoordinator(
                services = services,
                employeeSetupIntents = LocalEmployeeSetupIntents(storages.employee),
                launchRecord = LocalMasterLaunchRecord(storages.launch),
                execution = DesktopLocalSetupExecution(),
                beforeRetirement = { _, _ -> },
                beforeClientHosting = {},
                lifecycleIntents = LocalMasterLifecycleIntentStore(storages.lifecycle),
                stopBindingIntents = LocalMasterLifecycleIntentStore(storages.stopBinding),
            )
            return coordinator to services
        }

        try {
            // 1. Observe genuine target process identity and refuse mismatched identity.
            val identityDetail = verifyTargetIdentity()
            recordPass("native_target_identity_observed", identityDetail)

            // 2. Existing-only open MUST fail closed when no installation exists yet,
            //    and MUST NOT return UNSUPPORTED_PLATFORM on the real native target.
            val missing = DesktopSelfOwnedInstallationOwner.openTraining(service, slot)
            check(missing is SelfOwnedNativeOpenResult.Unresolved) {
                "Expected Unresolved before initial setup, got ${missing::class.simpleName}"
            }
            check(missing.reason != SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM) {
                "Native target custody refused as UNSUPPORTED_PLATFORM before setup"
            }
            recordPass("missing_existing_target_refused", "reason=${missing.reason}")

            // 3. Real native SDK identity store round-trip (no stub/throwing callback).
            val store = identityStoreFactory()
            val probeNamespace = "ukkera.pos.fixture.446.${platformLabel}.${UUID.randomUUID()}"
            val probeValue = "synthetic-446-identity-${UUID.randomUUID()}".toByteArray(Charsets.UTF_8)
            try {
                check(store.read(probeNamespace) == null) { "Fresh native identity probe namespace was not absent" }
                val stored = store.putIfAbsent(probeNamespace, probeValue)
                check(stored.contentEquals(probeValue)) { "Native identity store putIfAbsent readback differed" }
                val readBack = checkNotNull(store.read(probeNamespace)) { "Native identity store readback missing" }
                check(readBack.contentEquals(probeValue)) { "Native identity store read mismatch" }
                check(store.delete(probeNamespace)) { "Native identity store delete returned false" }
                check(store.read(probeNamespace) == null) { "Native identity store entry remained after delete" }
            } finally {
                runCatching { store.delete(probeNamespace) }
                probeValue.fill(0)
            }
            recordPass("native_identity_store_roundtrip", "store=${store::class.simpleName}")

            // 4. Shared LocalSetupCoordinator setup over genuine production custody & Room.
            val setupRoot = DesktopMasterServiceDirectories.setupTraining(service, slot)
            val storages = DesktopSetupStorages(setupRoot)
            val installedBranchId: DomainId
            val installedReceipt: LocalSetupReceiptView
            val (initial, _) = compose(storages)
            try {
                initial.chooseNewLocalCompany()
                initial.prepareNewLocalCompany(
                    LocalSetupNewCompanyInput(
                        companyName = companyName,
                        installerName = "Synthetic Responsible",
                        installerLogin = "installer.one",
                        headName = "Synthetic Head",
                        headLogin = "head.one",
                        protection = SelfOwnedKeyProtectionV1.OS_ISOLATED,
                    ),
                )
                val company = checkNotNull(
                    initial.settle(LocalSetupPhase.COMPANY_REVIEW, "prepare company").companyReview,
                )
                initial.completeNewLocalCompany(
                    company.reviewId,
                    installerSecret.toCharArray(),
                    headSecret.toCharArray(),
                )
                initial.settle(LocalSetupPhase.COMPANY_RETAINED, "complete company")
                initial.prepareOriginalBranch(branchName)
                val branch = checkNotNull(
                    initial.settle(LocalSetupPhase.BRANCH_REVIEW, "prepare branch").branchReview,
                )
                installedBranchId = branch.branchId
                initial.issueOriginalBranch(branch.reviewId, installerSecret.toCharArray())
                initial.settle(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, "issue V2 grant")
                initial.prepareOriginalNativeTarget()
                initial.settle(LocalSetupPhase.ORIGINAL_TARGET_RETAINED, "prepare native target")
                initial.openOriginalFirstAccount()
                initial.settle(LocalSetupPhase.FIRST_ACCOUNT_DETAILS, "open installation Master")
                initial.prepareFirstAccount(LocalSetupFirstAccountInput(firstAccount(branch), Revision(1)))
                val review = checkNotNull(
                    initial.settle(LocalSetupPhase.FIRST_ACCOUNT_REVIEW, "review first account").definitionReview,
                )
                recordPass(
                    "shared_company_and_branch_prepared",
                    "companyId=${company.companyId.value} branchId=${branch.branchId.value}",
                )

                // 5. Install first account, observe original readback and explicit native ACK.
                initial.installFirstAccount(
                    review.reviewId,
                    headSecret.toCharArray(),
                    ownerPassword.toCharArray(),
                )
                var installed = withTimeoutOrNull(180_000L) { initial.state.first { it.work == null } }
                    ?: error("installFirstAccount did not settle")
                if (installed.phase == LocalSetupPhase.INSTALLATION_ACK_PENDING) {
                    explicitAckObserved = true
                    initial.resumeOriginalInstallationAcknowledgement()
                    installed = initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "resume explicit native ACK")
                }
                check(installed.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                    "Expected INSTALLATION_RETAINED after install/ACK, got ${installed.phase} problem=${installed.problem}"
                }
                installedReceipt = checkNotNull(installed.receipt) {
                    "Original setup receipt missing after INSTALLATION_RETAINED"
                }
                check(installedReceipt.branchId == installedBranchId) {
                    "Original receipt branchId mismatch"
                }
                check(
                    installedReceipt.definitionDigest.isNotBlank() &&
                        installedReceipt.receiptDigest.isNotBlank() &&
                        installedReceipt.genesisDigest.isNotBlank(),
                ) { "Original receipt digests must be non-blank" }
                receiptSummary = mapOf(
                    "originalRequestId" to installedReceipt.originalRequestId.value,
                    "issuedAttemptId" to installedReceipt.issuedAttemptId.value,
                    "installationId" to installedReceipt.installationId.value,
                    "branchId" to installedReceipt.branchId.value,
                    "definitionDigestSha256" to installedReceipt.definitionDigest,
                    "receiptDigestSha256" to installedReceipt.receiptDigest,
                    "genesisDigestSha256" to installedReceipt.genesisDigest,
                )
                recordPass(
                    "first_account_installed_with_native_readback_and_ack",
                    "explicitAckObserved=$explicitAckObserved installationId=${installedReceipt.installationId.value}",
                )

                // 6. Enroll same-device original local Client over genuine service journal custody.
                initial.enrollOriginalLocalClient()
                val enrolled = initial.settle(LocalSetupPhase.INSTALLATION_RETAINED, "enroll original local client")
                check(enrolled.localClientConnected) { "Original local client did not connect after enrollment" }
                recordPass("original_local_client_enrolled", "localClientConnected=true")
            } finally {
                val retired = withTimeoutOrNull(60_000L) { initial.requestRetirement().await(); true }
                check(retired == true) { "Initial Master retirement did not confirm within 60s" }
            }
            recordPass("confirmed_close_initial_owner", "retirementConfirmed=true")

                // 7. Existing-only cold reopen with a brand-new LocalSetupCoordinator and native services.
            val (reopenedSetup, reopenedServices) = compose(storages)
            try {
                reopenedSetup.reopenRetainedMaster()
                val reopened = reopenedSetup.settle(LocalSetupPhase.INSTALLATION_RETAINED, "existing-only cold reopen")
                check(reopened.localClientConnected && reopened.locked) {
                    "Expected localClientConnected=true and locked=true on cold reopen, got connected=${reopened.localClientConnected} locked=${reopened.locked}"
                }
                check(reopened.receipt == null) {
                    "Expected receipt redacted while presentation is locked on cold reopen"
                }

                // 8. Unlock presentation, verify preserved original receipt, real password authentication,
                //    and least-privilege denial.
                reopenedSetup.resumePresentation()
                val unlocked = reopenedSetup.state.value
                check(!unlocked.locked) { "Presentation remained locked after resumePresentation()" }
                val reopenedReceipt = checkNotNull(unlocked.receipt) {
                    "Unlocked reopened Master did not expose original installation receipt"
                }
                check(reopenedReceipt == installedReceipt) {
                    "Reopened receipt differed from original setup receipt"
                }
                recordPass(
                    "existing_only_cold_reopen_preserves_original_receipt",
                    "lockedRedacted=true receiptMatch=true installationId=${reopenedReceipt.installationId.value}",
                )

                val rejected = reopenedServices.localClient.signIn("owner.one", "wrong-synthetic-pass".toCharArray())
                check(rejected is SignInResult.Rejected) {
                    "Expected Rejected for wrong password, got ${rejected::class.simpleName}"
                }
                val signedIn = reopenedServices.localClient.signIn("owner.one", ownerPassword.toCharArray())
                check(signedIn is SignInResult.Authenticated<*>) {
                    "Expected Authenticated for owner password, got ${signedIn::class.simpleName}"
                }
                val session = signedIn.session as BranchUiSession
                try {
                    check(session.display.branchId == installedBranchId) { "Session branchId mismatch" }
                    check(session.display.companyName == companyName) { "Session companyName mismatch" }
                    check(session.display.branchName == branchName) { "Session branchName mismatch" }
                    val adminRead = session.administration.read(
                        LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS),
                    )
                    check(adminRead is LocalAdministrationReadResult.Denied) {
                        "Expected Denied for ungranted directory read, got ${adminRead::class.simpleName}"
                    }
                } finally {
                    session.close()
                }
                recordPass(
                    "reopened_master_enforces_authentication_and_least_privilege",
                    "wrongPasswordRejected=true ownerSignIn=true ungrantedAdminDenied=true",
                )
            } finally {
                val retired = withTimeoutOrNull(60_000L) { reopenedSetup.requestRetirement().await(); true }
                check(retired == true) { "Reopened Master retirement did not confirm within 60s" }
            }
            recordPass("confirmed_close_reopened_owner", "retirementConfirmed=true")
        } catch (t: Throwable) {
            failure = t
            val detail = "${t::class.java.name}: ${t.message?.replace('\n', ' ')?.take(256)}"
            assertions += AssertionRecord("execution_failure", "FAIL", detail)
            stage("FAIL:$detail")
        }

        val report = RunReport(
            targetRow = targetRow,
            platform = platformLabel,
            hostOs = System.getProperty("os.name").orEmpty(),
            hostArch = System.getProperty("os.arch").orEmpty(),
            evidenceClass = "native-target-custody-synthetic-fixture",
            explicitAckPhaseObserved = explicitAckObserved,
            originalReceiptSummary = receiptSummary,
            assertions = assertions.toList(),
            overallStatus = if (failure == null) "PASS" else "FAIL",
            failureClass = failure?.javaClass?.name,
            failureMessage = failure?.message?.replace('\n', ' ')?.take(512),
        )
        writeReport(outputDir, report)
        failure?.let { throw it }
        report
    }

    private fun writeReport(outputDir: Path, report: RunReport) {
        fun esc(s: String): String = buildString(s.length + 8) {
            for (ch in s) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
                }
            }
        }
        val json = buildString {
            appendLine("{")
            appendLine("  \"target_row\": \"${esc(report.targetRow)}\",")
            appendLine("  \"platform\": \"${esc(report.platform)}\",")
            appendLine("  \"host_os\": \"${esc(report.hostOs)}\",")
            appendLine("  \"host_arch\": \"${esc(report.hostArch)}\",")
            appendLine("  \"evidence_class\": \"${esc(report.evidenceClass)}\",")
            appendLine("  \"overall_status\": \"${esc(report.overallStatus)}\",")
            appendLine("  \"explicit_ack_phase_observed\": ${report.explicitAckPhaseObserved},")
            appendLine("  \"passed_assertions\": ${report.assertions.count { it.status == "PASS" }},")
            appendLine("  \"failed_assertions\": ${report.assertions.count { it.status != "PASS" }},")
            appendLine("  \"original_receipt\": {")
            val receiptEntries = report.originalReceiptSummary.entries.toList()
            receiptEntries.forEachIndexed { i, (k, v) ->
                val comma = if (i + 1 < receiptEntries.size) "," else ""
                appendLine("    \"${esc(k)}\": \"${esc(v)}\"$comma")
            }
            appendLine("  },")
            if (report.failureClass != null) {
                appendLine("  \"failure_class\": \"${esc(report.failureClass)}\",")
                appendLine("  \"failure_message\": \"${esc(report.failureMessage.orEmpty())}\",")
            }
            appendLine("  \"assertions\": [")
            report.assertions.forEachIndexed { i, a ->
                val comma = if (i + 1 < report.assertions.size) "," else ""
                appendLine("    {\"id\": \"${esc(a.id)}\", \"status\": \"${esc(a.status)}\", \"detail\": \"${esc(a.detail)}\"}$comma")
            }
            appendLine("  ]")
            appendLine("}")
        }
        Files.writeString(outputDir.resolve("assertion-results.json"), json)
        Files.writeString(
            outputDir.resolve("setup-reopen-result.txt"),
            buildString {
                appendLine("status=${report.overallStatus}")
                appendLine("target_row=${report.targetRow}")
                appendLine("platform=${report.platform}")
                appendLine("evidence_class=${report.evidenceClass}")
                appendLine("explicit_ack_phase_observed=${report.explicitAckPhaseObserved}")
                appendLine("passed_assertions=${report.assertions.count { it.status == "PASS" }}")
                appendLine("failed_assertions=${report.assertions.count { it.status != "PASS" }}")
                if (report.failureClass != null) {
                    appendLine("failure_class=${report.failureClass}")
                    appendLine("failure_message=${report.failureMessage.orEmpty()}")
                }
            },
        )
    }
}

/**
 * Windows E3-020 (#240, #446) genuine native-target executable fixture invoked inside a disposable
 * SCM service (`SERVICE_SID_TYPE_UNRESTRICTED`, `LocalSystem` `S-1-5-18`).
 */
public object WindowsOriginalSetupReopenNativeProbe {
    @JvmStatic
    public fun main(args: Array<String>) {
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        val archModel = System.getProperty("sun.arch.data.model").orEmpty()
        require(args.size >= 2 && osName.startsWith("windows") && archModel == "64") {
            "WindowsOriginalSetupReopenNativeProbe requires Windows 64-bit and [outputDir, serviceSid]"
        }
        val outputDir = Path.of(args[0])
        require(Files.isDirectory(outputDir)) { "Output directory missing: $outputDir" }
        val serviceSid = args[1]
        val service = SelfOwnedWindowsServiceIdentityV2(serviceSid, "S-1-5-18")
        try {
            DesktopOriginalSetupReopenNativeFixture.execute(
                targetRow = "E3-020",
                platformLabel = "windows",
                service = service,
                slot = LocalTrainingCompositionSlot.TRAINING_1,
                companyName = "Synthetic Windows Company",
                branchName = "Windows Main Branch",
                identityStoreFactory = { WindowsDpapiSecureIdentityStore.open() },
                verifyTargetIdentity = {
                    val observed = WindowsInstalledApplicationIdentity.captureService(service)
                    check(observed is SelfOwnedInstalledIdentityResultV2.Data && !observed.value.isAppContainer) {
                        "Genuine Windows SCM service observation failed: $observed"
                    }
                    val wrongAccount = SelfOwnedWindowsServiceIdentityV2(serviceSid, "S-1-5-19")
                    check(WindowsInstalledApplicationIdentity.captureService(wrongAccount) is SelfOwnedInstalledIdentityResultV2.Refused) {
                        "Wrong Windows service account was not refused"
                    }
                    "serviceSid=$serviceSid accountSid=S-1-5-18 wrongAccountRefused=true"
                },
                outputDir = outputDir,
            )
        } finally {
            // Clean synthetic disposable runner directories created under ProgramData.
            val programData = System.getenv("ProgramData")
            if (!programData.isNullOrBlank()) {
                listOf("UkkeraPOSMaster", "UkkeraPOSMasterSetup-training-1").forEach { dir ->
                    runCatching { deleteRecursively(Path.of(programData, dir)) }
                }
            }
        }
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { path ->
                runCatching { Files.deleteIfExists(path) }
            }
        }
    }
}

/**
 * macOS E3-027 (#247, #446) genuine native-target executable fixture invoked inside a
 * Developer-ID-signed macOS `.app` bundle (`MacInstalledApplicationIdentity` + `MacDesktopOriginalOs`).
 */
public object MacOriginalSetupReopenNativeProbe {
    @JvmStatic
    public fun main(args: Array<String>) {
        val osName = System.getProperty("os.name").orEmpty().lowercase()
        val archModel = System.getProperty("sun.arch.data.model").orEmpty()
        require(args.size >= 2 && osName.startsWith("mac") && archModel == "64") {
            "MacOriginalSetupReopenNativeProbe requires macOS 64-bit and [outputDir, signingIdentifier]"
        }
        val outputDir = Path.of(args[0])
        require(Files.isDirectory(outputDir)) { "Output directory missing: $outputDir" }
        val signingId = args[1]
        val teamId = checkNotNull(MacInstalledApplicationIdentity.ownTeamIdentifier()) {
            "Running macOS fixture app is not signed with a valid Apple Team ID"
        }
        val observedUi = MacInstalledApplicationIdentity.observeUi(signingId, teamId)
        check(observedUi is SelfOwnedInstalledIdentityResultV2.Data) {
            "Genuine macOS signed-bundle observation failed: $observedUi"
        }
        val service = SelfOwnedMacServiceIdentityV2(
            signingIdentifier = observedUi.value.signingIdentifier,
            teamIdentifier = observedUi.value.teamIdentifier,
            designatedRequirementSha256 = observedUi.value.designatedRequirementSha256,
        )
        try {
            DesktopOriginalSetupReopenNativeFixture.execute(
                targetRow = "E3-027",
                platformLabel = "macos",
                service = service,
                slot = LocalTrainingCompositionSlot.TRAINING_1,
                companyName = "Synthetic macOS Company",
                branchName = "macOS Main Branch",
                identityStoreFactory = { MacKeychainSecureIdentityStore.open() },
                verifyTargetIdentity = {
                    val observed = MacInstalledApplicationIdentity.captureService(service)
                    check(observed is SelfOwnedInstalledIdentityResultV2.Data) {
                        "Genuine macOS service identity verification failed: $observed"
                    }
                    val wrongTeam = SelfOwnedMacServiceIdentityV2(
                        signingIdentifier = signingId,
                        teamIdentifier = if (teamId == "AAAAAAAAAA") "BBBBBBBBBB" else "AAAAAAAAAA",
                        designatedRequirementSha256 = service.designatedRequirementSha256,
                    )
                    check(MacInstalledApplicationIdentity.captureService(wrongTeam) is SelfOwnedInstalledIdentityResultV2.Refused) {
                        "Wrong macOS Team ID was not refused"
                    }
                    "signingId=$signingId teamId=$teamId wrongTeamRefused=true"
                },
                outputDir = outputDir,
            )
        } finally {
            val support = Path.of(System.getProperty("user.home"), "Library", "Application Support")
            listOf("com.ukkera.pos.master", "com.ukkera.pos.master-setup-training-1").forEach { dir ->
                runCatching { deleteRecursively(support.resolve(dir)) }
            }
        }
    }

    private fun deleteRecursively(root: Path) {
        if (!Files.exists(root)) return
        Files.walk(root).use { stream ->
            stream.sorted(Comparator.reverseOrder()).forEach { path ->
                runCatching { Files.deleteIfExists(path) }
            }
        }
    }
}

/**
 * Host-neutral classification guard (#446): on Linux hosts, genuine production desktop target
 * custody ([DesktopSelfOwnedInstallationOwner]) MUST refuse with [SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM]
 * so Linux profile fixtures are strictly separated from Windows (E3-020) and macOS (E3-027)
 * native target custody evidence.
 */
class DesktopOriginalSetupReopenNativeClassificationTest {
    @Test
    fun linuxHostRefusesProductionWindowsAndMacCustodyTargetsSoProfileEvidenceStaysSeparate(): Unit = runBlocking {
        if (!System.getProperty("os.name").orEmpty().lowercase().startsWith("linux")) return@runBlocking
        val winService = SelfOwnedWindowsServiceIdentityV2(
            serviceSid = "S-1-5-80-111111111-222222222-333333333-444444444-555555555",
            serviceAccountSid = "S-1-5-18",
        )
        val macService = SelfOwnedMacServiceIdentityV2(
            signingIdentifier = "com.ukkera.pos.local.desktop",
            teamIdentifier = "7CGZ2343AA",
            designatedRequirementSha256 = "0".repeat(64),
        )
        val winRefusal = runCatching {
            DesktopSelfOwnedInstallationOwner.openTraining(winService, LocalTrainingCompositionSlot.TRAINING_1)
        }
        assertTrue(
            winRefusal.isFailure ||
                (winRefusal.getOrNull() as? SelfOwnedNativeOpenResult.Unresolved)?.reason ==
                SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
            "Linux host must refuse production Windows target custody",
        )
        winRefusal.exceptionOrNull()?.let { failure ->
            assertEquals("com.ukkera.pos.security.SelfOwnedFailureV1", failure.javaClass.name)
        }

        val macRefusal = runCatching {
            DesktopSelfOwnedInstallationOwner.openTraining(macService, LocalTrainingCompositionSlot.TRAINING_1)
        }
        assertTrue(
            macRefusal.isFailure ||
                (macRefusal.getOrNull() as? SelfOwnedNativeOpenResult.Unresolved)?.reason ==
                SelfOwnedInstallationFailureV1.UNSUPPORTED_PLATFORM,
            "Linux host must refuse production macOS target custody",
        )
        macRefusal.exceptionOrNull()?.let { failure ->
            assertEquals("com.ukkera.pos.security.SelfOwnedFailureV1", failure.javaClass.name)
        }
    }
}
