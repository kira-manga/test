package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.database.LocalMasterInstallationOutcome
import com.ukkera.pos.database.LocalMasterLifecycleMode
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCompanyFoundingAction
import com.ukkera.pos.security.LocalCompanyFoundingFactsV1
import com.ukkera.pos.security.LocalCompanyHeadLifetimeV1
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalProvisioner
import com.ukkera.pos.security.LocalProvisionerInspection
import com.ukkera.pos.security.LocalProvisionerPendingAction
import com.ukkera.pos.security.LocalProvisionerPreparation
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedBranchFactsV1
import com.ukkera.pos.security.SelfOwnedCompanyFactsV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlin.time.TimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Transient operator credentials supplied when verifying Manager authority prior to
 * custody-backed setup approvals. Password array is copied on construction and wiped on [clear].
 */
public class LocalSetupManagerCredentials(
    public val login: String,
    password: CharArray,
) {
    private val secret: CharArray = password.copyOf()

    public fun copyPassword(): CharArray = secret.copyOf()

    public fun clear() {
        secret.fill('\u0000')
    }

    override fun toString(): String = "LocalSetupManagerCredentials([REDACTED])"
}

/**
 * Owns unlocked OS head-custody caching, single-owner quick store provisioning, and custody-backed
 * 1-click approvals (employee enrollment, employee policy, and device admission) for
 * [LocalSetupCoordinator].
 */
internal class SetupQuickStoreCoordinator(
    private val gate: LocalSetupMonitor,
    private val scope: CoroutineScope,
    private val headCustody: LocalMasterHeadCustody,
    private val isRetiringLocked: () -> Boolean,
    private val continueWork: () -> Boolean,
    private val change: ((LocalSetupView) -> LocalSetupView) -> Unit,
    private val publishLocked: () -> Unit,
    private val problemLocked: (LocalSetupProblem) -> Unit,
    private val fail: (LocalSetupProblem) -> Unit,
    private val nativeFailure: (SelfOwnedInstallationFailureV1) -> Unit,
    private val authorityFailure: (LocalCompanyAuthorityResult.Unavailable) -> Unit,
    private val start: (LocalSetupWork, Set<LocalSetupPhase>, () -> SetupOperation) -> Unit,
    private val host: QuickStoreHost,
    private val managerAuthVerifier: (suspend (SecurityAction, LocalSetupManagerCredentials?) -> Boolean)? = null,
) {
    internal sealed class GrantResult {
        class Retained(val coordinates: SelfOwnedAllocationCoordinatesV1) : GrantResult()
        class Unresolved(val reason: SelfOwnedInstallationFailureV1) : GrantResult()
    }

    internal interface ProvisionerHandle {
        val value: LocalProvisioner
        suspend fun inspectCompany(existing: LocalProvisionerInspection)
        suspend fun issueGrant(pendingBranch: LocalProvisionerPendingAction, installerSecret: CharArray): GrantResult
        suspend fun close()
    }

    internal interface OperationalTargetHandle {
        val master: LocalSetupMaster
        val coordinates: SelfOwnedAllocationCoordinatesV1
        fun setDefinition(snapshot: LocalBranchInstallationSnapshotV2)
        fun markInstalledInThisLifetimeLocked()
    }

    internal interface QuickStoreHost {
        suspend fun acquireProvisioner(originalOnly: Boolean): ProvisionerHandle?
        fun retainFoundingAction(action: LocalCompanyFoundingAction)
        fun retainBranchAction(action: LocalProvisionerPendingAction)
        fun retainPreparationCoordinates(coordinates: SelfOwnedAllocationCoordinatesV1)
        suspend fun prepareAndReadTarget(coordinates: SelfOwnedAllocationCoordinatesV1, branchName: String): Boolean
        suspend fun openOriginalInstallation(keepPendingOwner: Boolean)
        fun activeOperationalTargetLocked(): OperationalTargetHandle?
        suspend fun presentInstallationResult(outcome: LocalMasterInstallationOutcome)
        suspend fun attachReopenedCohostClient(): Boolean
        suspend fun activateInitialOwnerCreationConfiguration(basePolicy: ActivatedLocalPolicy, headSecret: CharArray) {}
        suspend fun provisionDefaultStoreDefaults(
            ownerLogin: String,
            ownerPassword: CharArray,
            businessType: com.ukkera.pos.app.setup.LocalBusinessType,
        ) {
            ownerPassword.fill('\u0000')
        }
        fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate? = null)
        fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate? = null)
        fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray, managerAuthGate: SetupManagerAuthGate? = null)
        fun canOrchestrateLanDeviceAcceptLocked(): Boolean
        fun runOrchestratedLanDeviceAccept(reviewId: DomainId, secret: CharArray, managerAuthGate: SetupManagerAuthGate? = null)
    }

    private var cachedQuickProfileLoaded = false
    private var cachedQuickProfile: LocalMasterQuickBranchProfile? = null
    private var cachedHasCustody = false
    private var quickProfileRefreshInFlight = false
    private var fallbackOperatingMode: LocalBranchOperatingMode = LocalBranchOperatingMode.TEAM
    private var fallbackOwnerOnboardingCompleted: Boolean = true

    fun readHeadSecretCopy(): CharArray? = headCustody.readHeadSecretCopy()

    fun readBranchProfileDirect(): LocalMasterQuickBranchProfile? = headCustody.readBranchProfile()

    fun operatingModeCachedLocked(): LocalBranchOperatingMode =
        readQuickProfileCachedLocked()?.operatingMode ?: fallbackOperatingMode

    fun ownerOnboardingCompletedCachedLocked(): Boolean =
        readQuickProfileCachedLocked()?.ownerOnboardingCompleted ?: fallbackOwnerOnboardingCompleted

    fun updateProfileDirect(
        transform: (LocalMasterQuickBranchProfile) -> LocalMasterQuickBranchProfile,
    ): LocalMasterQuickBranchProfile? {
        val updated = headCustody.updateBranchProfile(transform)
        if (updated != null) {
            withSetupLock(gate) {
                cachedQuickProfile = updated
                cachedQuickProfileLoaded = true
                quickProfileRefreshInFlight = false
                fallbackOperatingMode = updated.operatingMode
                fallbackOwnerOnboardingCompleted = updated.ownerOnboardingCompleted
            }
        }
        return updated
    }

    fun updateFallbackStateLocked(
        operatingMode: LocalBranchOperatingMode? = null,
        ownerOnboardingCompleted: Boolean? = null,
    ) {
        if (operatingMode != null) fallbackOperatingMode = operatingMode
        if (ownerOnboardingCompleted != null) fallbackOwnerOnboardingCompleted = ownerOnboardingCompleted
    }

    fun markCustodyMissingLocked() {
        cachedHasCustody = false
        cachedQuickProfileLoaded = true
    }

    /** Clears in-memory custody/profile cache on role reset so stale Master metadata cannot leak. */
    fun clearCachedStateLocked() {
        cachedQuickProfile = null
        cachedHasCustody = false
        cachedQuickProfileLoaded = false
        quickProfileRefreshInFlight = false
        fallbackOperatingMode = LocalBranchOperatingMode.TEAM
        fallbackOwnerOnboardingCompleted = true
    }

    fun saveHeadCustodyCached(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        headCustody.saveHeadCustody(headLogin, headSecret, profile)
        withSetupLock(gate) {
            cachedQuickProfile = profile
            cachedHasCustody = true
            cachedQuickProfileLoaded = true
            quickProfileRefreshInFlight = false
        }
    }

    /** Loads custody profile/availability outside [gate] so disk/Keychain I/O never blocks lock holders. */
    fun ensureQuickProfileCacheLoadedUnlocked() {
        if (withSetupLock(gate) { cachedQuickProfileLoaded }) return
        val profileResult = runCatching { headCustody.readBranchProfile() }
        val custodyResult = runCatching { headCustody.hasHeadCustody() }
        val profileError = profileResult.exceptionOrNull()
        val custodyError = custodyResult.exceptionOrNull()
        if (profileError != null || custodyError != null) {
            PosDiag.warn(
                component = "setup.quick_store",
                event = "custody_cache_load_failed",
                error = profileError ?: custodyError,
            )
            return
        }
        val profile = profileResult.getOrNull()
        val hasCustody = custodyResult.getOrDefault(false)
        withSetupLock(gate) {
            if (!cachedQuickProfileLoaded) {
                cachedQuickProfile = profile
                cachedHasCustody = hasCustody
                cachedQuickProfileLoaded = true
            }
        }
    }

    private fun scheduleQuickProfileRefreshLocked() {
        if (cachedQuickProfileLoaded || quickProfileRefreshInFlight || isRetiringLocked()) return
        quickProfileRefreshInFlight = true
        scope.launch {
            val profileResult = runCatching { headCustody.readBranchProfile() }
            val custodyResult = runCatching { headCustody.hasHeadCustody() }
            val profileError = profileResult.exceptionOrNull()
            val custodyError = custodyResult.exceptionOrNull()
            if (profileError is CancellationException) throw profileError
            if (custodyError is CancellationException) throw custodyError
            if (profileError != null || custodyError != null) {
                PosDiag.warn(
                    component = "setup.quick_store",
                    event = "custody_cache_refresh_failed",
                    error = profileError ?: custodyError,
                )
                withSetupLock(gate) {
                    quickProfileRefreshInFlight = false
                }
                return@launch
            }
            val profile = profileResult.getOrNull()
            val hasCustody = custodyResult.getOrDefault(false)
            withSetupLock(gate) {
                quickProfileRefreshInFlight = false
                if (!cachedQuickProfileLoaded) {
                    cachedQuickProfile = profile
                    cachedHasCustody = hasCustody
                    cachedQuickProfileLoaded = true
                    if (!isRetiringLocked()) publishLocked()
                }
            }
        }
    }

    fun readQuickProfileCachedLocked(): LocalMasterQuickBranchProfile? {
        if (!cachedQuickProfileLoaded) {
            if (headCustody is InMemoryLocalMasterHeadCustody) {
                cachedQuickProfile = headCustody.readBranchProfile()
                cachedHasCustody = headCustody.hasHeadCustody()
                cachedQuickProfileLoaded = true
            } else {
                scheduleQuickProfileRefreshLocked()
            }
        }
        return cachedQuickProfile
    }

    fun hasHeadCustodyCachedLocked(): Boolean {
        if (!cachedQuickProfileLoaded) {
            if (headCustody is InMemoryLocalMasterHeadCustody) {
                cachedQuickProfile = headCustody.readBranchProfile()
                cachedHasCustody = headCustody.hasHeadCustody()
                cachedQuickProfileLoaded = true
            } else {
                scheduleQuickProfileRefreshLocked()
            }
        }
        return cachedHasCustody
    }

    fun createStoreWithSingleOwner(input: LocalSetupQuickBranchInput, ownerPassword: CharArray) {
        try {
            start(
                LocalSetupWork.PREPARING_COMPANY,
                setOf(LocalSetupPhase.CHOOSE_ROUTE, LocalSetupPhase.NEW_COMPANY_DETAILS),
            ) {
                require(ownerPassword.size in 4..256) { "Owner password must be 4..256 characters" }
                val branchName = input.branchName.trim()
                val ownerName = input.ownerDisplayName.trim()
                val ownerLogin = input.ownerLogin.trim()
                val tag = DomainId.random().value.replace("-", "").take(8).lowercase()
                val internalInstallerLogin = "inst.$tag"
                val internalHeadLogin = "head.$tag"
                // Validate branch/owner strings before allocating or copying any secret buffers.
                val foundingFacts = LocalCompanyFoundingFactsV1(
                    SelfOwnedCompanyFactsV1(branchName, ownerName, internalInstallerLogin, input.protection),
                    ownerName,
                    internalHeadLogin,
                    LocalCompanyHeadLifetimeV1.UNTIL_LOCAL_DISABLE,
                    LocalCompanyHeadPurposeV1.entries.toSet(),
                )
                val ownedPassword = ownerPassword.copyOf()
                var installerSecret: CharArray? = null
                var finalHeadSecret: CharArray? = null
                try {
                    val generatedInstaller = generateRandomInternalSecret(32).also { installerSecret = it }
                    var headSecret = generateRandomInternalSecret(32)
                    while (generatedInstaller.contentEquals(headSecret)) {
                        headSecret.fill('\u0000')
                        headSecret = generateRandomInternalSecret(32)
                    }
                    finalHeadSecret = headSecret
                    val activeHeadSecret = headSecret
                    setupOperation(
                        clear = {
                            ownedPassword.fill('\u0000')
                            generatedInstaller.fill('\u0000')
                            activeHeadSecret.fill('\u0000')
                        },
                    ) {
                            val totalMark = TimeSource.Monotonic.markNow()
                            try {
                            // Step 1 of 5 (index 0): Creating company & branch.
                            change { it.copy(quickStoreProgressStep = 0) }
                            // 1. Provision company root & internal head authority (real OS-custodied keys).
                            val owner = host.acquireProvisioner(originalOnly = false) ?: return@setupOperation
                            if (!continueWork()) return@setupOperation
                            when (val existing = owner.value.inspect()) {
                                LocalProvisionerInspection.Unenrolled -> {
                                    val founding = when (val prep = owner.value.companyAuthority.prepareNewCompanyAndHead(foundingFacts)) {
                                        is LocalCompanyAuthorityResult.Value -> prep.value
                                        is LocalCompanyAuthorityResult.Unavailable -> {
                                            authorityFailure(prep); return@setupOperation
                                        }
                                    }
                                    host.retainFoundingAction(founding)
                                    if (!continueWork()) return@setupOperation
                                    // Native companyAuthority wipes its CharArray arguments; pass isolated
                                    // copies and wipe them unconditionally in finally on caller side too.
                                    val foundingInstallerCopy = generatedInstaller.copyOf()
                                    val foundingHeadCopy = activeHeadSecret.copyOf()
                                    val done = try {
                                        owner.value.companyAuthority.completeNewCompanyAndHead(
                                            founding,
                                            foundingInstallerCopy,
                                            foundingHeadCopy,
                                        )
                                    } finally {
                                        foundingInstallerCopy.fill('\u0000')
                                        foundingHeadCopy.fill('\u0000')
                                    }
                                    when (done) {
                                        is LocalCompanyAuthorityResult.Value -> Unit
                                        is LocalCompanyAuthorityResult.Unavailable -> {
                                            authorityFailure(done); return@setupOperation
                                        }
                                    }
                                }
                                else -> {
                                    owner.inspectCompany(existing)
                                    return@setupOperation
                                }
                            }
                            val foundingMs = totalMark.elapsedNow().inWholeMilliseconds
                            if (!continueWork()) return@setupOperation
                            val companyInspect = owner.value.inspect() as? LocalProvisionerInspection.Enrolled
                                ?: run { fail(LocalSetupProblem.STATE_UNCERTAIN); return@setupOperation }

                            // 2. Allocate branch and issue original native grant (still Step 1 of 5).
                            val branchMark = TimeSource.Monotonic.markNow()
                            val branchFacts = SelfOwnedBranchFactsV1(
                                companyInspect.company.rootFingerprint,
                                branchName,
                                companyInspect.company.protection,
                            )
                            val pendingBranch = when (val prep = owner.value.prepareBranchWithEnrolledCompany(branchFacts)) {
                                is LocalProvisionerPreparation.Prepared -> prep.action
                                is LocalProvisionerPreparation.Unavailable -> {
                                    nativeFailure(prep.reason); return@setupOperation
                                }
                            }
                            host.retainBranchAction(pendingBranch)
                            if (!continueWork()) return@setupOperation
                            val grantInstallerCopy = generatedInstaller.copyOf()
                            val issued = try {
                                owner.issueGrant(pendingBranch, grantInstallerCopy)
                            } finally {
                                grantInstallerCopy.fill('\u0000')
                            }
                            val grant = when (issued) {
                                is GrantResult.Retained -> issued
                                is GrantResult.Unresolved -> {
                                    nativeFailure(issued.reason); return@setupOperation
                                }
                            }
                            host.retainPreparationCoordinates(grant.coordinates)
                            val branchMs = branchMark.elapsedNow().inWholeMilliseconds
                            if (!continueWork()) return@setupOperation

                            // Step 2 of 5 (index 1): Starting branch service & owner account.
                            change { it.copy(quickStoreProgressStep = 1) }
                            val openMasterMark = TimeSource.Monotonic.markNow()
                            owner.close()
                            if (!continueWork()) return@setupOperation
                            if (!host.prepareAndReadTarget(grant.coordinates, branchName)) return@setupOperation
                            if (!continueWork()) return@setupOperation
                            host.openOriginalInstallation(keepPendingOwner = true)
                            val openMasterMs = openMasterMark.elapsedNow().inWholeMilliseconds
                            if (!continueWork()) return@setupOperation

                            // 4. Install the single Super-User Owner account (full permissions, epoch 0).
                            change { it.copy(quickStoreProgressStep = 1) }
                            val installOwnerMark = TimeSource.Monotonic.markNow()
                            val target = withSetupLock(gate) { host.activeOperationalTargetLocked() }
                                ?: run { fail(LocalSetupProblem.STATE_UNCERTAIN); return@setupOperation }
                            val master = target.master
                            val coords = target.coordinates
                            val branchCurrency = Currency.entries.firstOrNull { it.name == input.currencyCode } ?: Currency.EGP
                            val superAccount = buildSuperUserAccountProvisioning(
                                scope = coords.scope,
                                actorId = coords.firstActorId,
                                admittedDeviceIds = setOf(coords.deviceId),
                                ownerLogin = ownerLogin,
                                currency = branchCurrency,
                            )
                            val snapshot = master.prepareOriginalDefinition(superAccount, Revision(0))
                            target.setDefinition(snapshot)
                            if (!continueWork()) return@setupOperation

                            withSetupLock(gate) { target.markInstalledInThisLifetimeLocked() }
                            // Detach any definition review while native/SQL installation is in flight
                            // so an abort cannot leave a stale review form, while explicitly keeping
                            // quickStoreProgressStep populated so the determinate progress card stays visible.
                            change { it.copy(phase = LocalSetupPhase.ORIGINAL_UNRESOLVED, definitionReview = null, quickStoreProgressStep = 1) }
                            val installHeadCopy = activeHeadSecret.copyOf()
                            val installOwnerCopy = ownedPassword.copyOf()
                            val installOutcome = try {
                                master.installOriginal(
                                    snapshot.definition,
                                    internalHeadLogin,
                                    installHeadCopy,
                                    installOwnerCopy,
                                )
                            } finally {
                                installHeadCopy.fill('\u0000')
                                installOwnerCopy.fill('\u0000')
                            }
                            val installOwnerMs = installOwnerMark.elapsedNow().inWholeMilliseconds
                            host.presentInstallationResult(installOutcome)
                            if (installOutcome is LocalMasterInstallationOutcome.Installed) {
                                // Persist Master-only head custody so 1-click pairing, employee approvals,
                                // and Quick Add Product auto-sign need zero second password.
                                val custodyCopy = activeHeadSecret.copyOf()
                                try {
                                    saveHeadCustodyCached(
                                        headLogin = internalHeadLogin,
                                        headSecret = custodyCopy,
                                        profile = LocalMasterQuickBranchProfile(
                                            branchName = branchName,
                                            businessType = input.businessType,
                                            currencyCode = input.currencyCode,
                                            taxRatePercent = input.taxRatePercent,
                                            ownerLogin = ownerLogin,
                                            ownerDisplayName = ownerName,
                                            operatingMode = input.initialOperatingMode,
                                            ownerOnboardingCompleted = input.ownerOnboardingCompleted,
                                        ),
                                    )
                                } finally {
                                    custodyCopy.fill('\u0000')
                                }
                                val cohostReopenMark = TimeSource.Monotonic.markNow()
                                var reopenMasterMs = 0L
                                var connectClientMs = 0L
                                var policyUpgradeMs = 0L
                                var defaultsProvisionMs = 0L
                                if (master.mode.value == LocalMasterLifecycleMode.OPERATIONAL && continueWork()) {
                                    change { it.copy(quickStoreProgressStep = 1) }
                                    // Transition from the fresh-install target (`installedInThisLifetime = true`)
                                    // into the operational existing-only target FIRST, then enroll the cohost
                                    // client & physical journals ONCE directly on that operational target.
                                    // This preserves every existing-only & `!installedInThisLifetime` invariant
                                    // while avoiding an entire redundant ~15-journal close + reopen cycle.
                                    val reopenMark = TimeSource.Monotonic.markNow()
                                    host.openOriginalInstallation(keepPendingOwner = false)
                                    reopenMasterMs = reopenMark.elapsedNow().inWholeMilliseconds
                                    if (continueWork()) {
                                        change { it.copy(quickStoreProgressStep = 1) }
                                        val connectMark = TimeSource.Monotonic.markNow()
                                        if (host.attachReopenedCohostClient()) {
                                            connectClientMs = connectMark.elapsedNow().inWholeMilliseconds
                                            if (continueWork()) {
                                                // Step 3 of 5 (index 2): Upgrading owner permissions.
                                                change { it.copy(quickStoreProgressStep = 2) }
                                                val policyUpgradeMark = TimeSource.Monotonic.markNow()
                                                val upgradeHeadCopy = activeHeadSecret.copyOf()
                                                try {
                                                    host.activateInitialOwnerCreationConfiguration(
                                                        superAccount.policy,
                                                        upgradeHeadCopy,
                                                    )
                                                } finally {
                                                    upgradeHeadCopy.fill('\u0000')
                                                }
                                                policyUpgradeMs = policyUpgradeMark.elapsedNow().inWholeMilliseconds
                                                if (continueWork()) {
                                                    // Step 4 of 5 (index 3): Setting up default warehouse, supplier & sales routes.
                                                    change { it.copy(quickStoreProgressStep = 3) }
                                                    val defaultsMark = TimeSource.Monotonic.markNow()
                                                    val defaultsPasswordCopy = ownedPassword.copyOf()
                                                    try {
                                                        host.provisionDefaultStoreDefaults(
                                                            ownerLogin = ownerLogin,
                                                            ownerPassword = defaultsPasswordCopy,
                                                            businessType = input.businessType,
                                                        )
                                                    } finally {
                                                        defaultsPasswordCopy.fill('\u0000')
                                                    }
                                                    defaultsProvisionMs = defaultsMark.elapsedNow().inWholeMilliseconds
                                                }
                                            }
                                        }
                                    }
                                }
                                val cohostReopenMs = cohostReopenMark.elapsedNow().inWholeMilliseconds
                                // Step 5 of 5 (index 4): Finishing & opening store.
                                change { it.copy(quickStoreProgressStep = 4) }
                                PosDiag.info(
                                    component = "setup.quick_store",
                                    event = "store_created_timing",
                                    fields = mapOf(
                                        "foundingMs" to foundingMs.toString(),
                                        "branchMs" to branchMs.toString(),
                                        "openMasterMs" to openMasterMs.toString(),
                                        "installOwnerMs" to installOwnerMs.toString(),
                                        "reopenMasterMs" to reopenMasterMs.toString(),
                                        "connectClientMs" to connectClientMs.toString(),
                                        "policyUpgradeMs" to policyUpgradeMs.toString(),
                                        "defaultsProvisionMs" to defaultsProvisionMs.toString(),
                                        "cohostReopenMs" to cohostReopenMs.toString(),
                                        "totalMs" to totalMark.elapsedNow().inWholeMilliseconds.toString(),
                                    ),
                                )
                            }
                            } finally {
                                change { it.copy(quickStoreProgressStep = null) }
                            }
                        }
                } catch (failure: Throwable) {
                    ownedPassword.fill('\u0000')
                    installerSecret?.fill('\u0000')
                    finalHeadSecret?.fill('\u0000')
                    throw failure
                }
            }
        } finally {
            ownerPassword.fill('\u0000')
        }
    }

    fun approveEmployeeEnrollmentWithCustody(
        reviewId: DomainId,
        managerCredentials: LocalSetupManagerCredentials? = null,
    ) {
        withCustodySecret(
            reviewId = reviewId,
            requiredAction = SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            managerCredentials = managerCredentials,
            missingEvent = "approve_employee_enrollment_custody_missing",
            approveEvent = "approve_employee_enrollment_with_custody",
        ) { secret, authGate -> host.approveEmployeeEnrollment(reviewId, secret, authGate) }
    }

    fun approveEmployeePolicyWithCustody(
        reviewId: DomainId,
        managerCredentials: LocalSetupManagerCredentials? = null,
    ) {
        withCustodySecret(
            reviewId = reviewId,
            requiredAction = SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
            managerCredentials = managerCredentials,
            missingEvent = "approve_employee_policy_custody_missing",
            approveEvent = "approve_employee_policy_with_custody",
        ) { secret, authGate -> host.approveEmployeePolicy(reviewId, secret, authGate) }
    }

    fun approveDeviceAdmissionWithCustody(
        reviewId: DomainId,
        managerCredentials: LocalSetupManagerCredentials? = null,
    ) {
        withCustodySecret(
            reviewId = reviewId,
            requiredAction = SecurityAction.DEVICE_ADMINISTRATION,
            managerCredentials = managerCredentials,
            missingEvent = "approve_device_custody_missing",
            approveEvent = "approve_device_with_custody",
        ) { secret, authGate ->
            val canOrchestrateLanFastPath = withSetupLock(gate) { host.canOrchestrateLanDeviceAcceptLocked() }
            if (canOrchestrateLanFastPath) {
                host.runOrchestratedLanDeviceAccept(reviewId, secret, authGate)
            } else {
                host.approveDeviceAdmission(reviewId, secret, authGate)
            }
        }
    }

    private fun withCustodySecret(
        reviewId: DomainId,
        requiredAction: SecurityAction,
        managerCredentials: LocalSetupManagerCredentials?,
        missingEvent: String,
        approveEvent: String,
        onSecret: (CharArray, SetupManagerAuthGate?) -> Unit,
    ) {
        val verifier = managerAuthVerifier
        if (managerCredentials != null && verifier == null) {
            managerCredentials.clear()
            PosDiag.warn(
                "setup.coordinator",
                "custody_manager_verifier_unavailable",
                fields = mapOf("reviewId" to reviewId.value, "action" to requiredAction.name),
            )
            withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
            return
        }
        val secret = headCustody.readHeadSecretCopy()
        if (secret == null) {
            managerCredentials?.clear()
            PosDiag.warn("setup.coordinator", missingEvent, fields = mapOf("reviewId" to reviewId.value))
            withSetupLock(gate) {
                markCustodyMissingLocked()
                problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED)
            }
            return
        }
        val authGate = if (verifier != null) {
            val ownedCredentials = managerCredentials?.let { creds ->
                try {
                    LocalSetupManagerCredentials(creds.login, creds.copyPassword())
                } finally {
                    creds.clear()
                }
            }
            SetupManagerAuthGate(
                verifyBlock = {
                    val authorized = try {
                        verifier(requiredAction, ownedCredentials)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn(
                            "setup.coordinator",
                            "custody_manager_auth_failed",
                            fields = mapOf("reviewId" to reviewId.value, "action" to requiredAction.name),
                            error = failure,
                        )
                        false
                    } finally {
                        ownedCredentials?.clear()
                    }
                    if (!continueWork()) return@SetupManagerAuthGate false
                    if (!authorized) {
                        PosDiag.warn(
                            "setup.coordinator",
                            "custody_manager_auth_denied",
                            fields = mapOf("reviewId" to reviewId.value, "action" to requiredAction.name),
                        )
                        withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
                        return@SetupManagerAuthGate false
                    }
                    PosDiag.info("setup.coordinator", approveEvent, fields = mapOf("reviewId" to reviewId.value))
                    true
                },
                clearBlock = { ownedCredentials?.clear() },
            )
        } else {
            PosDiag.info("setup.coordinator", approveEvent, fields = mapOf("reviewId" to reviewId.value))
            null
        }
        try {
            onSecret(secret, authGate)
        } finally {
            secret.fill('\u0000')
        }
    }
}

/**
 * Serialized Manager authorization gate executed inside `start()` prior to any custody-backed
 * native approval mutation. Guarantees credential wiping on all outcomes.
 */
internal class SetupManagerAuthGate(
    private val verifyBlock: suspend () -> Boolean,
    private val clearBlock: () -> Unit,
) {
    suspend fun verify(): Boolean = verifyBlock()
    fun clear() = clearBlock()
}
