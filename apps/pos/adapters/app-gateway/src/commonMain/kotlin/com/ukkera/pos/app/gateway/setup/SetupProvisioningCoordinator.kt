package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupCompanyReview
import com.ukkera.pos.app.setup.LocalSetupCompanyView
import com.ukkera.pos.app.setup.LocalSetupDefinitionReview
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.app.setup.LocalSetupFirstAccountInput
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupNewCompanyInput
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.database.OriginalInstallationReceiptResult
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadLifetimeV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalProvisioner
import com.ukkera.pos.security.LocalProvisionerActionKind
import com.ukkera.pos.security.LocalProvisionerGrant
import com.ukkera.pos.security.LocalProvisionerInspection
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.LocalProvisionerPreparation
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedBranchFactsV1
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedIosInstalledTargetBindingV1
import com.ukkera.pos.security.SelfOwnedIosNativeReadResultV1
import com.ukkera.pos.security.SelfOwnedIosPreparationResultV1
import com.ukkera.pos.security.SelfOwnedNativeInstalledTargetBindingV1
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.security.SelfOwnedNativeOriginalBinding
import com.ukkera.pos.security.SelfOwnedNativePreparationResultV2
import com.ukkera.pos.security.SelfOwnedNativeReadResult
import com.ukkera.pos.security.SelfOwnedNativeReadResultV2
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException

/**
 * Owns company founding, branch provisioning, native target read, first-account installation,
 * original-status refresh, and retained LAN Master status inspection for [LocalSetupCoordinator].
 */
internal class SetupProvisioningCoordinator(private val host: SetupCoordinatorHost) {

    /** Retained original grant coordinates only: the Android V1 grant or the Windows/macOS/iOS grant. */
    internal sealed interface OriginalGrant {
        class Retained(val coordinates: SelfOwnedAllocationCoordinatesV1) : OriginalGrant
        data class Unresolved(val reason: SelfOwnedInstallationFailureV1) : OriginalGrant
    }

    fun chooseNewLocalCompany(): Unit = withSetupLock(host.gate) {
        if (!host.canAdmit()) return@withSetupLock
        if (host.view.phase != LocalSetupPhase.CHOOSE_ROUTE || host.native != null) {
            host.problemLocked(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return@withSetupLock
        }
        host.view = host.view.copy(phase = LocalSetupPhase.NEW_COMPANY_DETAILS, problem = null)
        host.publishLocked()
    }

    fun inspectOriginalCompany() {
        host.start(LocalSetupWork.READING_ORIGINAL_COMPANY, setOf(LocalSetupPhase.CHOOSE_ROUTE)) {
            setupOperation {
                val owner = acquireProvisionerForProbe() ?: return@setupOperation
                if (!host.continueWork()) return@setupOperation
                when (val inspection = owner.value.inspect()) {
                    LocalProvisionerInspection.Unenrolled -> {
                        // A recovery probe on a genuinely clean/unenrolled device must close its
                        // empty handle and return to CHOOSE_ROUTE with a non-blocking warning so
                        // the operator can immediately create a new store instead of being trapped.
                        host.ownership.closeNativeOwner(owner)
                        if (host.continueWork()) {
                            returnCleanAbsentProbeToChooseRoute()
                        }
                    }
                    else -> if (host.continueWork()) inspectCompany(owner, inspection)
                }
            }
        }
    }

    fun inspectOriginalInstallation() {
        host.start(LocalSetupWork.READING_ORIGINAL_RECEIPT, setOf(LocalSetupPhase.CHOOSE_ROUTE)) {
            setupOperation { readOriginalTarget(allowCleanAbsentRecovery = true) }
        }
    }

    fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput) {
        host.start(LocalSetupWork.PREPARING_COMPANY, setOf(LocalSetupPhase.NEW_COMPANY_DETAILS)) {
            // Immutable bounded facts only, constructed after admission. No password is queued.
            val facts = LocalCompanyFoundingFactsV1(
                SelfOwnedCompanyFactsV1(input.companyName, input.installerName, input.installerLogin, input.protection),
                input.headName, input.headLogin, LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                LocalCompanyHeadPurposeV1.entries.toSet(),
            )
            setupOperation {
                val owner = host.ownership.acquireProvisioner(originalOnly = false) ?: return@setupOperation
                if (!host.continueWork()) return@setupOperation
                // Selecting NEW does not overwrite a found original. Only the concrete native
                // Unenrolled observation on this explicitly selected route reaches prepare-new.
                when (val existing = owner.value.inspect()) {
                    LocalProvisionerInspection.Unenrolled -> {
                        if (host.continueWork()) when (val result = owner.value.companyAuthority.prepareNewCompanyAndHead(facts)) {
                            is LocalCompanyAuthorityResult.Value -> presentFounding(owner, result.value)
                            is LocalCompanyAuthorityResult.Unavailable -> host.authorityFailure(result)
                        }
                    }
                    else -> if (host.continueWork()) inspectCompany(owner, existing)
                }
            }
        }
    }

    fun resumeOriginalCompany() {
        host.start(LocalSetupWork.RESUMING_ORIGINAL_COMPANY, setOf(LocalSetupPhase.ORIGINAL_COMPANY_PENDING)) {
            val owner = host.ownership.requireProvisioner()
            setupOperation {
                // No caller facts, new IDs, password or missing-file flag. Native alone can
                // resume its retained exact key intents; uncertain STARTED intents stay held.
                when (val result = owner.value.companyAuthority.resumeOriginalCompanyAndHead()) {
                    is LocalCompanyAuthorityResult.Value -> presentFounding(owner, result.value)
                    is LocalCompanyAuthorityResult.Unavailable -> host.authorityFailure(result)
                }
            }
        }
    }

    fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray) {
        try {
            host.start(LocalSetupWork.RETAINING_COMPANY, setOf(LocalSetupPhase.COMPANY_REVIEW)) {
                val owner = host.ownership.requireProvisioner()
                val action = requireNotNull(host.foundingAction)
                requireOriginal(host.view.companyReview?.reviewId == reviewId && !action.enrollmentRetained)
                require(installerSecret !== headSecret && installerSecret.size in 12..256 && headSecret.size in 12..256)
                val installer = installerSecret.copyOf()
                val head = try { headSecret.copyOf() } catch (failure: Throwable) { installer.fill('\u0000'); throw failure }
                try {
                    setupOperation(clear = { installer.fill('\u0000'); head.fill('\u0000') }) {
                        // An unavailable/lost answer cannot leave a replacement-password button.
                        host.change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, companyReview = null) }
                        when (val result = owner.value.companyAuthority.completeNewCompanyAndHead(action, installer, head)) {
                            is LocalCompanyAuthorityResult.Value -> if (host.continueWork()) inspectCompany(owner)
                            is LocalCompanyAuthorityResult.Unavailable -> host.authorityFailure(result)
                        }
                    }
                } catch (failure: Throwable) { installer.fill('\u0000'); head.fill('\u0000'); throw failure }
            }
        } finally { installerSecret.fill('\u0000'); headSecret.fill('\u0000') }
    }

    fun prepareOriginalBranch(branchName: String) {
        host.start(LocalSetupWork.PREPARING_BRANCH, setOf(LocalSetupPhase.COMPANY_RETAINED)) {
            val owner = host.ownership.requireProvisioner()
            val company = requireNotNull(host.view.company)
            val facts = SelfOwnedBranchFactsV1(company.rootFingerprint, branchName, company.protection)
            setupOperation {
                when (val result = owner.value.prepareBranchWithEnrolledCompany(facts)) {
                    is LocalProvisionerPreparation.Prepared -> presentBranch(result.action, company)
                    is LocalProvisionerPreparation.Unavailable -> host.nativeFailure(result.reason)
                }
            }
        }
    }

    fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray) {
        try {
            host.start(LocalSetupWork.RETAINING_PREPARATION, setOf(LocalSetupPhase.BRANCH_REVIEW)) {
                val owner = host.ownership.requireProvisioner()
                val action = requireNotNull(host.branchAction)
                requireOriginal(host.view.branchReview?.reviewId == reviewId)
                require(installerSecret.size in 12..256)
                val secret = installerSecret.copyOf()
                try {
                    setupOperation(clear = { secret.fill('\u0000') }) {
                        host.change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED) }
                        when (val result = issueOriginalGrant(owner.value, action, secret)) {
                            is OriginalGrant.Retained -> presentPreparation(action, result.coordinates)
                            is OriginalGrant.Unresolved -> host.nativeFailure(result.reason)
                        }
                    }
                } catch (failure: Throwable) { secret.fill('\u0000'); throw failure }
            }
        } finally { installerSecret.fill('\u0000') }
    }

    fun prepareOriginalNativeTarget() {
        host.start(LocalSetupWork.PREPARING_ORIGINAL_TARGET, setOf(LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED)) {
            val owner = host.ownership.requireProvisioner()
            val action = requireNotNull(host.branchAction)
            val previouslyRetained = requireNotNull(host.retainedPreparation)
            setupOperation {
                // Re-read only the positive original packet before handing ownership to P2.
                val packet = when (val result = recoverOriginalGrant(owner.value)) {
                    is OriginalGrant.Retained -> result
                    is OriginalGrant.Unresolved -> { host.nativeFailure(result.reason); return@setupOperation }
                }
                requireOriginal(sameCoordinates(packet.coordinates, previouslyRetained) &&
                    sameCoordinates(packet.coordinates, requireNotNull(action.allocation)))
                if (!host.continueWork()) return@setupOperation
                host.ownership.closeNativeOwner(owner) // ACTUAL awaited P1 close; not deny/cancel/health.
                if (!host.continueWork()) return@setupOperation
                val target = host.ownership.acquireTarget(preparation = true) ?: return@setupOperation
                if (!host.continueWork()) return@setupOperation
                readNative(target, packet.coordinates, action.branchName)
            }
        }
    }

    fun openOriginalFirstAccount() {
        host.start(LocalSetupWork.OPENING_ORIGINAL_INSTALLATION, SetupCoordinatorConstants.FIRST_ACCOUNT_OPEN_PHASES) {
            // Plain setup entry is not lifecycle authority. An explicitly authenticated,
            // current-permission lifecycle action is the only path that may clear STOP.
            setupOperation { openOriginalInstallation() }
        }
    }

    fun prepareFirstAccount(input: LocalSetupFirstAccountInput) {
        host.start(LocalSetupWork.REVIEWING_FIRST_ACCOUNT, setOf(LocalSetupPhase.FIRST_ACCOUNT_DETAILS)) {
            val target = host.ownership.requireTarget()
            val master = requireNotNull(target.master)
            val headLogin = requireNotNull(host.view.firstAccountHeadLogin)
            setupOperation {
                val snapshot = master.prepareOriginalDefinition(input.account, input.authorityEpoch)
                target.definition = snapshot
                if (!host.continueWork()) return@setupOperation
                host.change { it.copy(phase = LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
                    definitionReview = LocalSetupDefinitionReview(DomainId.random(), snapshot, headLogin), problem = null) }
            }
        }
    }

    fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray) {
        try {
            host.start(LocalSetupWork.INSTALLING_FIRST_ACCOUNT, setOf(LocalSetupPhase.FIRST_ACCOUNT_REVIEW)) {
                val target = host.ownership.requireTarget()
                val master = requireNotNull(target.master)
                val review = requireNotNull(host.view.definitionReview)
                requireOriginal(review.reviewId == reviewId && review.snapshot === target.definition)
                require(headSecret.size in 12..256 && employeePassword.size in 4..256)
                val head = headSecret.copyOf()
                var employee: CharArray? = null
                try {
                    val password = employeePassword.copyOf().also { employee = it }
                    setupOperation(clear = { head.fill('\u0000'); password.fill('\u0000') }) {
                        // Detach the secret form immediately; the actual admitted job owns its
                        // private buffers through native approval, SQL settlement and ACK.
                        // Mark this Target lifetime as having invoked fresh installation so LAN Host
                        // start requires an explicit existing-original reopen through the full
                        // closed-scan operational startup path before serving remote LAN clients.
                        withSetupLock(host.gate) { target.installedInThisLifetime = true }
                        host.change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, definitionReview = null) }
                        presentInstallationResult(master.installOriginal(review.snapshot.definition, review.headLogin, head, password))
                    }
                } catch (failure: Throwable) { head.fill('\u0000'); employee?.fill('\u0000'); throw failure }
            }
        } finally { headSecret.fill('\u0000'); employeePassword.fill('\u0000') }
    }

    fun resumeOriginalInstallationAcknowledgement() {
        host.start(LocalSetupWork.ACKNOWLEDGING_ORIGINAL_INSTALLATION, setOf(LocalSetupPhase.INSTALLATION_ACK_PENDING)) {
            val master = requireNotNull(host.ownership.requireTarget().master)
            setupOperation { presentInstallationResult(master.resumeOriginalAcknowledgement()) }
        }
    }

    suspend fun presentInstallationResult(result: LocalMasterInstallationOutcome) {
        when (result) {
            is LocalMasterInstallationOutcome.Installed -> {
                val master = requireNotNull(host.ownership.requireTarget().master)
                val mayEnroll = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && master.permitsFirstClientEnrollment()
                host.change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, receipt = receiptView(result.receipt),
                    definitionReview = null, firstAccountHeadLogin = null, localClientConnected = false,
                    firstClientEnrollmentAvailable = mayEnroll, firstClientEnrollmentContinuationAvailable = mayEnroll,
                    localClientConnectionAvailable = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL,
                    problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) }
            }
            LocalMasterInstallationOutcome.AcknowledgementPending -> presentPendingAcknowledgement()
            LocalMasterInstallationOutcome.Busy -> host.change { it.copy(problem = LocalSetupProblem.BUSY) }
            LocalMasterInstallationOutcome.Unresolved -> host.fail(LocalSetupProblem.STATE_UNCERTAIN)
        }
    }

    fun presentPendingAcknowledgement() = host.change {
        it.copy(phase = LocalSetupPhase.INSTALLATION_ACK_PENDING, receipt = null, definitionReview = null,
            firstAccountHeadLogin = null, problem = null)
    }

    suspend fun openOriginalInstallation(
        keepPendingOwner: Boolean = true,
        expectedLaunch: LocalMasterLaunchRecord.Read.Running? = null,
    ) {
        // Plain setup open/refresh is not lifecycle authority. It never clears or bypasses a
        // durable STOP/UNRESOLVED record; only the authenticated lifecycle ingress may
        // clear STOP. Automatic reopen already refuses these records.
        val retained = withSetupLock(host.gate) { requireOriginal(host.lanAttachment == null); host.launchRecord.read() }
        when (retained) {
            LocalMasterLaunchRecord.Read.Absent -> if (expectedLaunch != null) { host.fail(LocalSetupProblem.STATE_UNCERTAIN); return }
            LocalMasterLaunchRecord.Read.Stopped -> { host.masterLifecycle.refuseLaunch(LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED); return }
            LocalMasterLaunchRecord.Read.Unresolved -> { host.masterLifecycle.refuseLaunch(LocalSetupProblem.AUTOMATIC_REOPEN_UNAVAILABLE); return }
            is LocalMasterLaunchRecord.Read.Running -> Unit
        }
        val startedFromChooseRoute = withSetupLock(host.gate) {
            host.view.phase == LocalSetupPhase.CHOOSE_ROUTE && host.native == null
        }
        val previous = withSetupLock(host.gate) { host.native }
        if (retained is LocalMasterLaunchRecord.Read.Running && previous is Target &&
            !retained.matches(previous.context.materialAtOpen.coordinates)) {
            host.masterLifecycle.refuseLaunch(LocalSetupProblem.STATE_UNCERTAIN); return
        }
        if (keepPendingOwner && (previous as? Target)?.master?.mode?.value == LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING) {
            // Ordinary entry preserves the genuine completion. Only the explicit close/rescan
            // action discards this owner, and only after its actual close is confirmed.
            presentPendingAcknowledgement(); return
        }
        previous?.let { host.ownership.closeNativeOwner(it) }
        if (!host.continueWork()) return
        // Always close the preparation/P3 owner, then acquire the original existing-only
        // context. A creating preparation context cannot be relabeled as D7 custody.
        val allowCleanAbsentRecovery = startedFromChooseRoute &&
            expectedLaunch == null &&
            retained == LocalMasterLaunchRecord.Read.Absent
        val target = acquireTargetForProbe(allowCleanAbsentRecovery) ?: return
        if (retained is LocalMasterLaunchRecord.Read.Running && !retained.matches(target.context.materialAtOpen.coordinates) ||
            expectedLaunch != null && !expectedLaunch.matches(target.context.materialAtOpen.coordinates)) {
            host.masterLifecycle.refuseLaunch(LocalSetupProblem.STATE_UNCERTAIN); return
        }
        if (!host.continueWork() || !readNative(target, verifyOriginalBinding = expectedLaunch != null)) return
        if (!host.masterLifecycle.lifecycleAllowsStartup(target.context.materialAtOpen.coordinates)) return
        // Re-read after native observation, immediately before actual runtime acquisition.
        val refused = withSetupLock(host.gate) {
            host.masterLifecycle.launchProblem(host.launchRecord.read(), target.context.materialAtOpen.coordinates,
                allowAbsent = expectedLaunch == null && retained == LocalMasterLaunchRecord.Read.Absent)
        }
        if (refused != null) { host.masterLifecycle.refuseLaunch(refused); return }
        host.ownership.beginAttachment(target)
        // A throw or Unresolved result settles the invocation but exposes no transfer-status
        // fact. The returned target is HELD_TRANSFER_UNKNOWN: it may still own the native
        // lifetime or may have transferred to an unreturned Master. Never infer absence and
        // never fabricate a target-only close or a Master handle.
        val opened = try { host.services.openMaster(target.context) } catch (failure: Throwable) {
            withSetupLock(host.gate) { target.settleFailedMasterAttachment() }; throw failure
        }
        when (opened) {
            is LocalSetupMasterOpenResult.Opened -> { target.attachMaster(opened.master); host.ownership.retainNative(target) }
            is LocalSetupMasterOpenResult.Unresolved -> {
                withSetupLock(host.gate) { target.settleFailedMasterAttachment() }
                host.acquisitionFailure(opened.reason); return
            }
        }
        if (!host.continueWork()) return
        val master = requireNotNull(target.master)
        if (expectedLaunch != null && master.mode.value != LocalMasterLifecycleMode.OPERATIONAL) {
            host.fail(LocalSetupProblem.RUNTIME_PUBLICATION_HELD); return
        }
        when (master.mode.value) {
            LocalMasterLifecycleMode.ALLOCATION_ONLY -> {
                val original = master.readOriginalSetup()
                val definition = original.definition
                target.definition = definition
                host.change { it.copy(
                    phase = if (definition == null) LocalSetupPhase.FIRST_ACCOUNT_DETAILS else LocalSetupPhase.FIRST_ACCOUNT_REVIEW,
                    firstAccountHeadLogin = original.company.headLogin,
                    definitionReview = definition?.let { saved -> LocalSetupDefinitionReview(DomainId.random(), saved, original.company.headLogin) },
                    receipt = null, problem = null) }
            }
            LocalMasterLifecycleMode.INSTALLED_RUNTIME_HELD, LocalMasterLifecycleMode.OPERATIONAL,
            LocalMasterLifecycleMode.POLICY_HELD -> {
                val original = master.readOriginalSetup()
                // C9: the automatic existing-only reconnect accepts either/both nullable
                // definition and receipt after native validation. Explicit setup entry keeps
                // its original complete-receipt requirement.
                val receipt = original.receipt
                if (expectedLaunch == null) requireNotNull(receipt)
                val mayEnroll = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && master.permitsFirstClientEnrollment()
                host.change { it.copy(phase = LocalSetupPhase.INSTALLATION_RETAINED, receipt = receipt?.let(::receiptView),
                    firstAccountHeadLogin = null, definitionReview = null, localClientConnected = false,
                    firstClientEnrollmentAvailable = mayEnroll, firstClientEnrollmentContinuationAvailable = mayEnroll,
                    localClientConnectionAvailable = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL,
                    problem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) }
            }
            LocalMasterLifecycleMode.INSTALLATION_ACK_PENDING -> presentPendingAcknowledgement()
            else -> host.fail(LocalSetupProblem.STATE_UNCERTAIN)
        }
    }

    fun refreshOriginalStatus() {
        host.start(LocalSetupWork.READING_ORIGINAL_RECEIPT, SetupCoordinatorConstants.REFRESH_PHASES) {
            val original = host.native
            requireOriginal(original != null)
            setupOperation {
                when (original) {
                    is Provisioner -> inspectCompany(original)
                    is Target -> if (host.lanAttachment != null) readRetainedLanMaster(original)
                    else if (original.master != null && original.localClient != null && host.view.localClientConnected) refreshConnectedOriginal(original)
                    else openOriginalInstallation(keepPendingOwner = false)
                    is FreshDeviceTarget -> host.freshDeviceTarget.readFreshTarget(original, original.original)
                    null -> error("setup.original-owner-required")
                }
            }
        }
    }

    /**
     * Explicit manual refresh of an already connected existing-only original. The action is
     * admitted only after the genuine resumePresentation() user action; it never unlocks
     * presentation itself. The production mode qualified here is REUSE_CURRENT_PUBLICATION.
     */
    suspend fun refreshConnectedOriginal(target: Target) {
        try { refreshConnectedOriginalCore(target) }
        catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            if (!host.retiring) refreshRefusal(LocalSetupProblem.STATE_UNCERTAIN)
        }
    }

    private suspend fun refreshConnectedOriginalCore(target: Target) {
        val master = target.master ?: return
        if (!refreshRecord(target)) return
        val verified = try {
            readNative(target, expected = target.context.materialAtOpen.coordinates, verifyOriginalBinding = true, master = master)
        } catch (_: SetupOriginalRequired) {
            refreshRefusal(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED); return
        }
        if (!verified) { refreshRefusal(host.view.problem ?: LocalSetupProblem.RUNTIME_PUBLICATION_HELD); return }
        if (!host.continueWork()) return
        // Recheck the canonical retained record after the (possibly held) native verification,
        // immediately before any positive claim or replacement publication.
        if (!refreshRecord(target)) return
        if (!host.continueWork()) return
        val presented = target.localClient
        if (presented == null || !host.view.localClientConnected) { refreshRefusal(LocalSetupProblem.RUNTIME_PUBLICATION_HELD); return }
        val current = try { presented.isCurrent() } catch (_: Throwable) { false }
        if (!current) { refreshRefusal(LocalSetupProblem.RUNTIME_PUBLICATION_HELD); return }
        if (master.mode.value != LocalMasterLifecycleMode.OPERATIONAL) { refreshRefusal(LocalSetupProblem.RUNTIME_PUBLICATION_HELD); return }
        // Optional fresh setup read. Nullable definition/receipt are valid C9 inputs after
        // native identity validation and are never repaired or fabricated.
        master.readOriginalSetup()
        if (!host.continueWork()) return
        finalizeRefreshPositive(target, master, presented)
    }

    /**
     * The final positive state transition is atomic under the setup gate. The optional setup
     * read is a suspension point; a concurrent lifecycle withdrawal, mode change, owner
     * replacement, currentness change or canonical-record change must win over a stale
     * positive claim. The refresh never resurrects a withdrawn publication or recreates one.
     */
    private fun finalizeRefreshPositive(
        target: Target, master: LocalSetupMaster, presented: LocalSetupClient,
    ): Boolean = withSetupLock(host.gate) {
        if (host.retiring) return@withSetupLock false
        val recorded = (host.launchRecord.read() as? LocalMasterLaunchRecord.Read.Running)
            ?.matches(target.context.materialAtOpen.coordinates) == true
        val current = try { presented.isCurrent() } catch (_: Throwable) { false }
        val admitted = host.native === target && target.localClient === presented &&
            host.view.localClientConnected && current && recorded &&
            master.mode.value == LocalMasterLifecycleMode.OPERATIONAL
        host.view = if (!admitted) {
            host.view.copy(
                phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                problem = if (!recorded) LocalSetupProblem.STATE_UNCERTAIN else LocalSetupProblem.RUNTIME_PUBLICATION_HELD,
                native = null, receipt = null, firstAccountHeadLogin = null, definitionReview = null,
                localClientConnected = false, localClientConnectionAvailable = false,
                firstClientEnrollmentAvailable = false, firstClientEnrollmentContinuationAvailable = false,
            )
        } else {
            host.view.copy(
                phase = LocalSetupPhase.INSTALLATION_RETAINED,
                receipt = null, firstAccountHeadLogin = null, native = null, definitionReview = null,
                localClientConnected = true, firstClientEnrollmentAvailable = false,
                firstClientEnrollmentContinuationAvailable = false, localClientConnectionAvailable = true, problem = null,
            )
        }
        host.publishLocked()
        admitted
    }

    private fun refreshRecord(target: Target): Boolean = when (val read = host.launchRecord.read()) {
        is LocalMasterLaunchRecord.Read.Running ->
            if (read.matches(target.context.materialAtOpen.coordinates)) true else { refreshRefusal(LocalSetupProblem.STATE_UNCERTAIN); false }
        LocalMasterLaunchRecord.Read.Stopped -> { refreshRefusal(LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED); false }
        LocalMasterLaunchRecord.Read.Absent, LocalMasterLaunchRecord.Read.Unresolved -> {
            refreshRefusal(LocalSetupProblem.STATE_UNCERTAIN); false
        }
    }

    private fun refreshRefusal(problem: LocalSetupProblem, connected: Boolean = false) = host.change {
        it.copy(phase = if (it.phase == LocalSetupPhase.CLOSED) it.phase else LocalSetupPhase.ORIGINAL_UNRESOLVED,
            problem = problem, native = null, receipt = null, firstAccountHeadLogin = null, definitionReview = null,
            lifecycleStopped = problem == LocalSetupProblem.AUTOMATIC_REOPEN_STOPPED,
            localClientConnected = connected, localClientConnectionAvailable = false,
            firstClientEnrollmentAvailable = false, firstClientEnrollmentContinuationAvailable = false)
    }

    /** A status button cannot retire/reopen the Master bound to a terminal LAN selection. */
    suspend fun readRetainedLanMaster(target: Target) {
        val master = target.master ?: throw SetupOriginalRequired()
        val attachment = withSetupLock(host.gate) { host.lanAttachment as? LanHost } ?: throw SetupOriginalRequired()
        requireOriginal(attachment.owner === target && attachment.master === master)
        val original = master.readOriginalSetup()
        withSetupLock(host.gate) {
            if (host.retiring || host.native !== target || target.master !== master || host.lanAttachment !== attachment) return@withSetupLock
            val operational = master.mode.value == LocalMasterLifecycleMode.OPERATIONAL
            host.view = host.view.copy(
                receipt = original.receipt?.let(::receiptView),
                localClientConnected = host.view.localClientConnected && operational,
                localClientConnectionAvailable = host.view.localClientConnectionAvailable && operational,
                firstClientEnrollmentAvailable = host.view.firstClientEnrollmentAvailable && operational,
                firstClientEnrollmentContinuationAvailable = host.view.firstClientEnrollmentContinuationAvailable && operational,
                problem = when {
                    attachment.status == LocalSetupLanStatus.UNKNOWN -> LocalSetupProblem.CLOSE_UNCONFIRMED
                    !operational -> LocalSetupProblem.RUNTIME_PUBLICATION_HELD
                    attachment.status == LocalSetupLanStatus.UNAVAILABLE -> LocalSetupProblem.NATIVE_UNAVAILABLE
                    else -> null
                },
            )
            if (!operational && attachment.status in setOf(LocalSetupLanStatus.STARTING, LocalSetupLanStatus.LISTENING)) {
                attachment.status = LocalSetupLanStatus.UNAVAILABLE; attachment.endpoint = null
            }
            host.publishLocked()
        }
    }

    suspend fun inspectCompany(owner: Provisioner, priorInspection: LocalProvisionerInspection? = null) {
        val inspection = priorInspection ?: owner.value.inspect()
        if (!host.continueWork()) return
        when (inspection) {
            LocalProvisionerInspection.Unenrolled -> host.fail(LocalSetupProblem.ORIGINAL_ACTION_REQUIRED)
            is LocalProvisionerInspection.Unavailable -> host.nativeFailure(inspection.reason)
            is LocalProvisionerInspection.FoundingPending -> {
                // The legacy P1 action is never converted into a head founding action.
                when (val result = owner.value.companyAuthority.readOriginalCompanyAndHeadAction()) {
                    is LocalCompanyAuthorityResult.Value -> {
                        requireOriginal(result.value.organizationId == inspection.action.organizationId &&
                            result.value.companyId == inspection.action.companyId && !result.value.enrollmentRetained)
                        presentFounding(owner, result.value)
                    }
                    is LocalCompanyAuthorityResult.Unavailable -> host.authorityFailure(result)
                }
            }
            is LocalProvisionerInspection.Enrolled -> {
                val head = when (val result = owner.value.companyAuthority.inspectCompanyAuthority()) {
                    is LocalCompanyAuthorityResult.Value -> result.value
                    is LocalCompanyAuthorityResult.Unavailable -> { host.authorityFailure(result); return }
                }
                if (!host.continueWork()) return
                val company = companyView(inspection.company, head)
                withSetupLock(host.gate) { host.foundingAction = null }
                host.change { it.copy(companyReview = null, company = company, branchReview = null, native = null, receipt = null) }
                val original = inspection.originalAction
                if (original == null) {
                    requireOriginal(!inspection.originalGrantRetained)
                    withSetupLock(host.gate) { host.branchAction = null; host.retainedPreparation = null }
                    host.change { it.copy(phase = LocalSetupPhase.COMPANY_RETAINED, problem = null) }
                } else {
                    presentBranch(original, company)
                    if (inspection.originalGrantRetained && host.continueWork()) {
                        when (val grant = recoverOriginalGrant(owner.value)) {
                            is OriginalGrant.Retained -> presentPreparation(original, grant.coordinates)
                            is OriginalGrant.Unresolved -> host.nativeFailure(grant.reason)
                        }
                    }
                }
            }
        }
    }

    private suspend fun presentFounding(owner: Provisioner, action: LocalCompanyFoundingAction) {
        if (!host.continueWork()) return
        if (action.enrollmentRetained) { inspectCompany(owner); return }
        val review = LocalSetupCompanyReview(DomainId.random(), action.companyName, action.installerName, action.installerLogin,
            action.headName, action.headLogin, action.rootFingerprint, action.organizationId,
            action.companyId, action.headAuthorityId, action.headEnrollmentId, action.protection, action.purposes)
        withSetupLock(host.gate) { host.foundingAction = action; host.branchAction = null; host.retainedPreparation = null }
        host.change { it.copy(phase = LocalSetupPhase.COMPANY_REVIEW, companyReview = review, company = null,
            branchReview = null, native = null, receipt = null, problem = null) }
    }

    private fun presentBranch(action: LocalProvisionerPendingAction, company: LocalSetupCompanyView) {
        requireOriginal(action.kind == LocalProvisionerActionKind.PREPARE_ORIGINAL_BRANCH &&
            action.organizationId == company.organizationId && action.companyId == company.companyId &&
            action.rootFingerprint == company.rootFingerprint && action.protection == company.protection &&
            action.installerLogin == company.installerLogin)
        val coordinates = requireNotNull(action.allocation)
        requireOriginal(coordinates.scope.organizationId == company.organizationId && coordinates.scope.companyId == company.companyId)
        val review = LocalSetupBranchReview(DomainId.random(), requireNotNull(action.branchName), company.rootFingerprint,
            company.organizationId, company.companyId, coordinates.scope.branchId, coordinates.allocationId,
            coordinates.installationId, coordinates.deviceId, coordinates.firstActorId, action.protection)
        withSetupLock(host.gate) { host.branchAction = action; host.retainedPreparation = null }
        host.change { it.copy(phase = LocalSetupPhase.BRANCH_REVIEW, branchReview = review, companyReview = null,
            company = company, native = null, receipt = null, problem = null) }
    }

    suspend fun issueOriginalGrant(
        provisioner: LocalProvisioner, action: LocalProvisionerPendingAction, secret: CharArray,
    ): OriginalGrant = when {
        provisioner.issuesNativePreparationV2 -> when (val result = provisioner.issueOriginalNativePreparationV2(action, action.installerLogin, secret)) {
            is SelfOwnedNativePreparationResultV2.Retained -> OriginalGrant.Retained(result.packet.coordinates)
            is SelfOwnedNativePreparationResultV2.Unavailable -> OriginalGrant.Unresolved(result.reason)
        }
        provisioner.issuesNativePreparationIosV1 -> when (val result = provisioner.issueOriginalNativePreparationIosV1(action, action.installerLogin, secret)) {
            is SelfOwnedIosPreparationResultV1.Retained -> OriginalGrant.Retained(result.packet.coordinates)
            is SelfOwnedIosPreparationResultV1.Unavailable -> OriginalGrant.Unresolved(result.reason)
        }
        else -> when (val result = provisioner.issueOriginalPreparation(action, action.installerLogin, secret)) {
            is LocalProvisionerGrant.Retained -> OriginalGrant.Retained(result.packet.coordinates)
            is LocalProvisionerGrant.Unresolved -> OriginalGrant.Unresolved(result.reason)
        }
    }

    private suspend fun recoverOriginalGrant(provisioner: LocalProvisioner): OriginalGrant = when {
        provisioner.issuesNativePreparationV2 -> when (val result = provisioner.recoverOriginalNativePreparationV2()) {
            is SelfOwnedNativePreparationResultV2.Retained -> OriginalGrant.Retained(result.packet.coordinates)
            is SelfOwnedNativePreparationResultV2.Unavailable -> OriginalGrant.Unresolved(result.reason)
        }
        provisioner.issuesNativePreparationIosV1 -> when (val result = provisioner.recoverOriginalNativePreparationIosV1()) {
            is SelfOwnedIosPreparationResultV1.Retained -> OriginalGrant.Retained(result.packet.coordinates)
            is SelfOwnedIosPreparationResultV1.Unavailable -> OriginalGrant.Unresolved(result.reason)
        }
        else -> when (val result = provisioner.recoverOriginalPreparation()) {
            is LocalProvisionerGrant.Retained -> OriginalGrant.Retained(result.packet.coordinates)
            is LocalProvisionerGrant.Unresolved -> OriginalGrant.Unresolved(result.reason)
        }
    }

    private fun presentPreparation(action: LocalProvisionerPendingAction, coordinates: SelfOwnedAllocationCoordinatesV1) {
        requireOriginal(sameCoordinates(requireNotNull(action.allocation), coordinates))
        withSetupLock(host.gate) { host.retainedPreparation = coordinates }
        host.change { it.copy(phase = LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED, problem = null) }
    }

    private suspend fun acquireProvisionerForProbe(): Provisioner? {
        val owner = Provisioner()
        if (!host.ownership.reserveAcquisition(owner)) return null
        try {
            return when (val result = host.services.openProvisioner(originalOnly = true)) {
                is LocalProvisionerOpenResult.Opened -> {
                    owner.capture(result.provisioner)
                    host.ownership.retainNative(owner)
                    owner
                }
                is LocalProvisionerOpenResult.Unavailable -> {
                    if (!handleAbsentOrIncompleteProbe(owner, result.reason)) {
                        host.acquisitionFailure(result.reason)
                    }
                    null
                }
            }
        } catch (failure: Throwable) {
            try { host.requestRetirement() } finally { throw failure }
        }
    }

    private suspend fun acquireTargetForProbe(allowCleanAbsentRecovery: Boolean): Target? {
        if (!allowCleanAbsentRecovery) return host.ownership.acquireTarget(preparation = false)
        val owner = Target(host.services)
        if (!host.ownership.reserveAcquisition(owner)) return null
        try {
            return when (val result = host.services.openTarget(preparation = false)) {
                is SelfOwnedNativeOpenResult.Opened -> {
                    owner.capture(result.context)
                    host.ownership.retainNative(owner)
                    owner
                }
                is SelfOwnedNativeOpenResult.Unresolved -> {
                    if (!handleAbsentOrIncompleteProbe(owner, result.reason)) {
                        host.acquisitionFailure(result.reason)
                    }
                    null
                }
            }
        } catch (failure: Throwable) {
            try { host.requestRetirement() } finally { throw failure }
        }
    }

    /**
     * Handles pre-open refusals during explicit `CHOOSE_ROUTE` recovery probes where the native
     * factory returned `Unavailable`/`Unresolved` without handing back an open handle:
     * - On a genuinely clean device (`launchRecord == Absent`, `roleState == NONE`, clean absence
     *   reason): releases the uncaptured reservation and stays in `CHOOSE_ROUTE` with a
     *   non-blocking `ORIGINAL_ACTION_REQUIRED` warning so store creation remains immediately usable.
     * - On partial/incomplete leftover files (`launchRecord == Absent`, `roleState == INCOMPLETE_*`):
     *   releases the uncaptured reservation and enters `ORIGINAL_UNRESOLVED` with the native
     *   problem (NOT `CLOSE_UNCONFIRMED`) so the Reset action remains enabled and functional.
     */
    private suspend fun handleAbsentOrIncompleteProbe(
        owner: OwnedNative,
        reason: SelfOwnedInstallationFailureV1,
    ): Boolean {
        val launchAbsent = runCatching { host.launchRecord.read() == LocalMasterLaunchRecord.Read.Absent }
            .onFailure { if (it is CancellationException) throw it }
            .getOrDefault(false)
        if (!launchAbsent) return false
        val roleState = runCatching { host.services.inspectExistingLocalRoleState() }
            .onFailure { if (it is CancellationException) throw it }
            .getOrNull() ?: return false
        if (!host.continueWork()) return false
        val isCleanAbsenceReason = reason == SelfOwnedInstallationFailureV1.ORIGINAL_ACTION_REQUIRED ||
            reason == SelfOwnedInstallationFailureV1.EXISTING_AUTHORITY_REQUIRED
        if (roleState == LocalSetupExistingRoleState.NONE && isCleanAbsenceReason) {
            PosDiag.info(
                component = "setup.provisioning",
                event = "clean_absent_probe_returned_to_choose_route",
                fields = mapOf("reason" to reason.name),
            )
            withSetupLock(host.gate) {
                if (host.retiring || host.native !== owner) return@withSetupLock
                host.native = null
                host.acquisitionCloseUnobserved = false
                host.foundingAction = null
                host.branchAction = null
                host.retainedPreparation = null
                host.existingLocalRoleState = roleState
                host.view = host.view.copy(
                    phase = LocalSetupPhase.CHOOSE_ROUTE,
                    companyReview = null,
                    company = null,
                    branchReview = null,
                    native = null,
                    receipt = null,
                    firstAccountHeadLogin = null,
                    definitionReview = null,
                    problem = LocalSetupProblem.ORIGINAL_ACTION_REQUIRED,
                    nativeProblem = null,
                )
                host.publishLocked()
            }
            return true
        }
        val isIncompleteState = roleState == LocalSetupExistingRoleState.INCOMPLETE_MASTER ||
            roleState == LocalSetupExistingRoleState.INCOMPLETE_CLIENT
        val isResettableIncompleteReason = isCleanAbsenceReason ||
            reason == SelfOwnedInstallationFailureV1.STATE_UNCERTAIN ||
            reason == SelfOwnedInstallationFailureV1.KEY_STATE_UNCERTAIN ||
            reason == SelfOwnedInstallationFailureV1.CONFLICT
        if (isIncompleteState && isResettableIncompleteReason) {
            val setupProblem = reason.toSetupProblem()
            PosDiag.warn(
                component = "setup.provisioning",
                event = "incomplete_setup_probe_unresolved_resettable",
                fields = mapOf("reason" to reason.name, "roleState" to roleState.name),
            )
            withSetupLock(host.gate) {
                if (host.retiring || host.native !== owner) return@withSetupLock
                host.native = null
                host.acquisitionCloseUnobserved = false
                host.foundingAction = null
                host.branchAction = null
                host.retainedPreparation = null
                host.existingLocalRoleEpoch += 1L
                host.existingLocalRoleState = roleState
                host.view = host.view.copy(
                    phase = LocalSetupPhase.ORIGINAL_UNRESOLVED,
                    companyReview = null,
                    company = null,
                    branchReview = null,
                    native = null,
                    receipt = null,
                    firstAccountHeadLogin = null,
                    definitionReview = null,
                    problem = setupProblem,
                    nativeProblem = setupProblem,
                )
                host.publishLocked()
            }
            return true
        }
        return false
    }

    private fun returnCleanAbsentProbeToChooseRoute() {
        PosDiag.info(
            component = "setup.provisioning",
            event = "unenrolled_probe_returned_to_choose_route",
        )
        host.change {
            it.copy(
                phase = LocalSetupPhase.CHOOSE_ROUTE,
                companyReview = null,
                company = null,
                branchReview = null,
                native = null,
                receipt = null,
                firstAccountHeadLogin = null,
                definitionReview = null,
                problem = LocalSetupProblem.ORIGINAL_ACTION_REQUIRED,
                nativeProblem = null,
            )
        }
    }

    private suspend fun readOriginalTarget(allowCleanAbsentRecovery: Boolean = false) {
        val previous = withSetupLock(host.gate) { host.native }
        if (previous != null) host.ownership.closeNativeOwner(previous)
        if (!host.continueWork()) return
        // P3 requires the P2 existing-only observation profile. Even a successfully PREPARED
        // P2 owner is actually closed before reopening here; it cannot be relabeled read-only.
        val owner = acquireTargetForProbe(allowCleanAbsentRecovery && previous == null) ?: return
        if (!host.continueWork() || !readNative(owner)) return
        if (!host.continueWork()) return
        host.ownership.beginAttachment(owner)
        when (val opened = host.services.openOriginalReceipt(owner.context)) {
            is LocalMasterInstallationReceiptOpenResult.Opened -> {
                owner.attachReceipt(opened); host.ownership.retainNative(owner)
                if (!host.continueWork()) return
                when (val result = opened.client.recoverOriginalReceipt()) {
                    is OriginalInstallationReceiptResult.Found -> {
                        val receipt = result.receipt
                        requireOriginal(sameCoordinates(receipt.core.allocation.coordinates, owner.context.materialAtOpen.coordinates))
                        val projection = receiptView(receipt)
                        host.change { it.copy(phase = LocalSetupPhase.ORIGINAL_RECEIPT_FOUND, receipt = projection,
                            problem = LocalSetupProblem.FULL_INSTALLATION_HELD) }
                    }
                    OriginalInstallationReceiptResult.Busy -> host.fail(LocalSetupProblem.BUSY)
                    OriginalInstallationReceiptResult.Unresolved -> host.fail(LocalSetupProblem.STATE_UNCERTAIN)
                }
            }
            LocalMasterInstallationReceiptOpenResult.Busy -> host.acquisitionFailure(SelfOwnedInstallationFailureV1.BUSY)
            LocalMasterInstallationReceiptOpenResult.Unresolved -> host.acquisitionFailure(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
        }
    }

    suspend fun readNative(
        owner: Target, expected: SelfOwnedAllocationCoordinatesV1? = null,
        expectedBranch: String? = null, verifyOriginalBinding: Boolean = false,
        master: LocalSetupMaster? = null,
    ): Boolean {
        // Windows/macOS retain V2 bindings, iOS retains additive V1 bindings, Android retains legacy V1 bindings.
        val installedTarget = owner.context.materialAtOpen.installedTarget
        val (material, binding) = when (installedTarget) {
            is SelfOwnedNativeInstalledTargetBindingV1 -> {
                when (val read = if (master == null) owner.context.readOriginalNativeBindingV2() else master.readOwnedOriginalNativeBindingV2()) {
                    is SelfOwnedNativeReadResultV2.Retained -> read.material to (read.binding as SelfOwnedNativeOriginalBinding)
                    is SelfOwnedNativeReadResultV2.Unresolved -> { host.nativeFailure(read.reason); return false }
                }
            }
            is SelfOwnedIosInstalledTargetBindingV1 -> {
                when (val read = if (master == null) owner.context.readOriginalNativeBindingIosV1() else master.readOwnedOriginalNativeBindingIosV1()) {
                    is SelfOwnedIosNativeReadResultV1.Retained -> read.material to (read.binding as SelfOwnedNativeOriginalBinding)
                    is SelfOwnedIosNativeReadResultV1.Unresolved -> { host.nativeFailure(read.reason); return false }
                }
            }
            else -> {
                when (val read = if (master == null) owner.context.readOriginalNativeBinding() else master.readOwnedOriginalNativeBinding()) {
                    is SelfOwnedNativeReadResult.Retained -> read.material to (read.binding as SelfOwnedNativeOriginalBinding)
                    is SelfOwnedNativeReadResult.Unresolved -> { host.nativeFailure(read.reason); return false }
                }
            }
        }
        requireOriginal(sameCoordinates(material.coordinates, owner.context.materialAtOpen.coordinates))
        if (verifyOriginalBinding) {
            // Native readback exposes the digest of the complete signed binding. Check
            // consistency with the acquired original without decoding or granting authority.
            val bindingBytes = binding.copyWireBytes()
            val bindingDigest = try { sha256(bindingBytes).value } finally { bindingBytes.fill(0) }
            requireOriginal(bindingDigest == material.originalNativeBindingDigest &&
                bindingDigest == owner.context.materialAtOpen.originalNativeBindingDigest)
        }
        if (expected != null) requireOriginal(sameCoordinates(expected, material.coordinates))
        if (expectedBranch != null) requireOriginal(expectedBranch == material.branchName)
        host.change { it.copy(phase = LocalSetupPhase.ORIGINAL_TARGET_RETAINED, native = nativeView(material),
            companyReview = null, receipt = null, firstAccountHeadLogin = null, definitionReview = null,
            problem = LocalSetupProblem.FULL_INSTALLATION_HELD) }
        return true
    }
}
