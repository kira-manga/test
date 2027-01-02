package com.ukkera.pos.app.setup

import com.ukkera.pos.security.LocalBranchInstallationSnapshotV2
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.flow.StateFlow

/**
 * UI commands only. An implementation is NOT an installation verifier, native context,
 * authenticated employee, runtime gateway or approval producer. Every mutation must recheck
 * the real retained native action; a review ID is only a stale-UI discriminator.
 *
 * Password arrays transfer on entry, including denial/invalid input. Implementations admit
 * before private copying, clear both original arrays and never queue mutable caller inputs.
 * UI disposal/backgrounding locks presentation; it does not cancel owned native work or close
 * the branch master. The platform service/root, not this interface, owns physical close.
 */
public interface LocalSetupController {
    /** Native stack's exact profile for presentation only; absence enables no pairing effects. */
    public val compositionProfile: com.ukkera.pos.security.LocalCompositionSdkProfileV1? get() = null
    public val state: StateFlow<LocalSetupView>
    public fun chooseNewLocalCompany()
    /** Existing-only P1 authority/pre-target recovery, never a creating factory on missing files. */
    public fun inspectOriginalCompany()
    /** Explicit continuation of the native owner's original key intents; accepts no new facts. */
    public fun resumeOriginalCompany()
    /** Existing-only P2/P3 inspection, separate from original pre-target company recovery. */
    public fun inspectOriginalInstallation()
    public fun prepareNewLocalCompany(input: LocalSetupNewCompanyInput)
    public fun completeNewLocalCompany(reviewId: DomainId, installerSecret: CharArray, headSecret: CharArray)
    /**
     * Single-account commercial Master setup: creates the branch and ONE Super-User Owner
     * account with full permissions in one uninterrupted cryptographic flow (zero exposed
     * Installer/Company-Head multi-password ceremonies). Clears [ownerPassword] on all outcomes.
     */
    public fun createStoreWithSingleOwner(input: LocalSetupQuickBranchInput, ownerPassword: CharArray) {
        ownerPassword.fill('\u0000')
    }
    /** 1-click Master Accept for an incoming Client device after verifying the matching 6-digit code. */
    public fun approveDeviceAdmissionWithCustody(reviewId: DomainId) { }
    /** Starts Client-side UDP LAN discovery so Register Device lists nearby Masters automatically. */
    public fun startLanPairingDiscovery() { }
    /** Stops Client-side UDP LAN discovery cleanly. */
    public fun stopLanPairingDiscovery() { }
    /** Quiet manual router fallback: probes a Master's pairing TCP endpoint directly by IP & port. */
    public fun probeManualLanMaster(hostAddress: String, port: Int) { }
    /** Selects a discovered (or manually probed) Master and enters the 6-digit pairing handshake. */
    public fun selectDiscoveredLanMaster(beacon: LocalLanPairingBeaconV1) { }
    /** Submits a new employee self-registration request from an already-paired Client device. */
    public fun submitClientEmployeeRegistration(
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: LocalEmployeeRolePreset,
        requestedActions: Set<com.ukkera.pos.security.SecurityAction>,
        sourceDeviceName: String = "",
    ) {
        password.fill('\u0000')
    }
    /** Refreshes pending employee self-registration requests on the Master (or checks status on Client). */
    public fun refreshPendingEmployeeRegistrations() { }
    /** 1-click Manager approval of a Client-submitted employee registration (no password re-prompt). */
    public fun approvePendingEmployeeRegistration(
        requestId: DomainId,
        approvedActions: Set<com.ukkera.pos.security.SecurityAction>,
    ) { }
    /** Rejects a Client-submitted employee registration request cleanly. */
    public fun rejectPendingEmployeeRegistration(requestId: DomainId) { }
    public fun prepareOriginalBranch(branchName: String)
    public fun issueOriginalBranch(reviewId: DomainId, installerSecret: CharArray)
    public fun prepareOriginalNativeTarget()
    /** Existing-only original owner; distinct from the read-only historical receipt route. */
    public fun openOriginalFirstAccount()
    public fun prepareFirstAccount(input: LocalSetupFirstAccountInput)
    public fun installFirstAccount(reviewId: DomainId, headSecret: CharArray, employeePassword: CharArray)
    /** Same retained installation only; no fresh approval, credential or SQL initializer. */
    public fun resumeOriginalInstallationAcknowledgement()
    /** Explicit once-only original cohost journals; never a missing-state recovery shortcut. */
    public fun enrollOriginalLocalClient() { }
    /** Only the positive completed-first/untouched-second enrollment boundary; no reset. */
    public fun continueOriginalLocalClientEnrollment() { }
    /** Existing-only reopening, independent from enrollment and interactive employee sign-in. */
    public fun reconnectOriginalLocalClient() { }
    /** Existing native-fenced ciphertext only; never new enrollment or an invented result. */
    public fun recoverOriginalLocalClientWrites() { }
    /** Dedicated genuine head/full-policy ceremony; never the minimal fresh-ID enrollment form. */
    public fun openEmployeeEnrollment() { }
    public fun closeEmployeeEnrollment() { }
    public fun beginEmployeeEnrollment() { }
    public fun inspectEmployeeEnrollment(originalRequestId: DomainId) { }
    public fun prepareEmployeeEnrollment(account: LocalAccountProvisioning) { }
    /** Head buffer transfers on all outcomes. Approval is not employee sign-in or device pairing. */
    public fun approveEmployeeEnrollment(reviewId: DomainId, headSecret: CharArray) { headSecret.fill('\u0000') }
    /** 1-click OS-custodied approval for employee enrollment when single-owner setup custody is active. */
    public fun approveEmployeeEnrollmentWithCustody(reviewId: DomainId) { }
    /** Once submitted, this original becomes lookup-only until a native terminal result is observed. */
    public fun enrollApprovedEmployee(reviewId: DomainId, employeePassword: CharArray) { employeePassword.fill('\u0000') }
    public fun enrollEmployeeIntentJournal(reviewId: DomainId) { }
    public fun reopenEmployeeIntentJournal(reviewId: DomainId) { }
    public fun recoverEmployeeIntentJournalWrites(reviewId: DomainId) { }
    /** Explicit completion after actual journal acquisition; keeps all original records. */
    public fun finishEmployeeEnrollment(reviewId: DomainId) { }
    /** Complete existing-employee policy ceremony on the original native setup connection. */
    public fun openEmployeePolicies() { }
    /** Selection DATA only; same native owner and explicit approval/activation are required. */
    public fun openEmployeePolicies(target: LocalSetupEmployeePolicyTarget) { }
    public fun closeEmployeePolicies() { }
    public fun beginEmployeePolicy() { }
    public fun inspectEmployeePolicy(originalRequestId: DomainId) { }
    public fun prepareEmployeePolicy(reviewId: DomainId, nextPolicy: ActivatedLocalPolicy) { }
    /** The named-head secret transfers on every outcome. This approves without activation. */
    public fun approveEmployeePolicy(reviewId: DomainId, headSecret: CharArray) { headSecret.fill('\u0000') }
    /** 1-click OS-custodied approval for employee policy update when single-owner setup custody is active. */
    public fun approveEmployeePolicyWithCustody(reviewId: DomainId) { }
    /** Separate explicit confirmation of the unchanged original approved complete policy. */
    public fun activateApprovedEmployeePolicy(reviewId: DomainId) { }
    /** Read/recovery of the selected original only; never prepares, signs or dispatches. */
    public fun lookupEmployeePolicy(reviewId: DomainId) { }
    /** Leave an unsubmitted editor or a native-confirmed terminal original, retaining its history. */
    public fun finishEmployeePolicy(reviewId: DomainId) { }
    /** Retained native originals only. No new target/Kit, imported approval or employee login. */
    public fun openDeviceAdmissions() { }
    public fun inspectDeviceAdmission(originalActionId: DomainId) { }
    /** The named-head buffer transfers on every outcome; approval does not perform admission. */
    public fun approveDeviceAdmission(reviewId: DomainId, headSecret: CharArray) { headSecret.fill('\u0000') }
    /** Separate explicit once-only original dispatch, with durable intent retained first. */
    public fun admitApprovedDevice(reviewId: DomainId) { }
    /** Read-only original native/protected outcome; no reapproval, renewal or redispatch. */
    public fun lookupDeviceAdmission(reviewId: DomainId) { }
    public fun closeDeviceAdmissions() { }
    /** Confirmed old-role retirement followed only by existing original target recovery. */
    public fun openRetainedClientReadmission() { }
    public fun importRetainedReadmissionDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) { }
    public fun respondRetainedReadmission(reviewId: DomainId) { }
    public fun verifyRetainedReadmission(reviewId: DomainId) { }
    public fun recoverRetainedReadmission(reviewId: DomainId) { }
    public fun exportRetainedReadmissionPossession(reviewId: DomainId) { }
    public fun finishRetainedReadmission(reviewId: DomainId) { }
    /** Selects an explicit withdrawn original; capture/possession/head approval remain separate. */
    public fun beginDeviceReadmission(deviceId: DomainId, mode: com.ukkera.pos.security.LocalDeviceReadmissionModeV1) { }
    /** Distinct physical target role. Reviewing exact inputs prepares no native key or Kit. */
    public fun chooseFreshDeviceTarget() { }
    public fun reviewFreshDeviceTarget(input: LocalSetupFreshDeviceTargetInput) { }
    public fun prepareFreshDeviceTarget(reviewId: DomainId) { }
    public fun acquireFreshDeviceSdkIdentity(reviewId: DomainId) { }
    /** Existing-only target owner; never falls back to preparation or SDK acquisition. */
    public fun inspectOriginalFreshDeviceTarget() { }
    /** Fresh pairing through the already-operational original branch Master/client. */
    public fun openFreshDevicePairing() { }
    public fun beginFreshDevicePairing() { }
    public fun inspectFreshDevicePairing(originalRequestId: DomainId) { }
    public fun importFreshDeviceIdentity(reviewId: DomainId) { }
    public fun prepareFreshDeviceChallenge(reviewId: DomainId) { }
    public fun importFreshDeviceChallenge(reviewId: DomainId) { }
    public fun respondFreshDeviceChallenge(reviewId: DomainId) { }
    public fun importFreshDevicePossession(reviewId: DomainId) { }
    /** Import/review public original approval/root DATA without selecting a trusted Master. */
    public fun importApprovedPairingMaster(reviewId: DomainId) { }
    /** Explicit native validation and immutable original retention; no admission or login. */
    public fun verifyApprovedPairingMaster(reviewId: DomainId) { }
    /** Existing-only native readback, including after an uncertain import. */
    public fun recoverApprovedPairingMaster(reviewId: DomainId) { }
    public fun proveFreshDeviceTarget(reviewId: DomainId) { }
    /** Read-only original review; explicit retirement remains separate. */
    public fun reviewUnsignedDevicePairingRetirement(reviewId: DomainId) { }
    public fun retireUnsignedDevicePairing(reviewId: DomainId) { }
    public fun importUnsignedDevicePairingRetirement(reviewId: DomainId) { }
    public fun continueUnsignedDevicePairing(reviewId: DomainId) { }
    /** Only exact retained native DATA can be exported; I/O success grants no authority. */
    public fun exportFreshDeviceDocument(reviewId: DomainId, kind: LocalSetupPairingDocumentKind) { }
    public fun recoverFreshDevicePairing(reviewId: DomainId) { }
    /** Separate review/head/admission route after actual original Master proof confirmation. */
    public fun handoffFreshDeviceAdmission(reviewId: DomainId) { }
    public fun closeFreshDevicePairing() { }
    /**
     * Explicit recovery action for a NEVER-LINKED fresh client target (`verifiedMaster == null`,
     * `lan == NOT_ATTACHED`, `problem != CLOSE_UNCONFIRMED`). Closes any open target handle, purges
     * stale pre-approval target/intent files only after verifying zero approved Master evidence
     * exists, and returns directly to the zero-QR Register Device LAN discovery screen.
     */
    public fun resetUnlinkedFreshDeviceTarget() { }
    /**
     * Explicit local role reset & Master <-> Client switch (#884).
     * When [allowActiveReset] is false, ONLY incomplete/aborted setup state may be wiped (refuses
     * active Master or linked Client). When [allowActiveReset] is true (after explicit user safety
     * confirmation), cleanly closes active handles and wipes this slot's local role state.
     * When [openClientAfter] is true, lands directly on zero-QR Register Device LAN discovery.
     */
    public fun resetLocalDeviceRole(allowActiveReset: Boolean = false, openClientAfter: Boolean = false) { }
    /** Refreshes non-authoritative local on-disk role state (incomplete/active Master or Client). */
    public fun refreshExistingLocalRoleState() { }
    /** Fast QR & Direct Over-LAN pairing courier (transport convenience only; preserves full native verification and head approval). */
    public fun startLanPairingCourier(bindAddress: String) { }
    public fun stopLanPairingCourier() { }
    public fun acceptLanPairingInvite(rawCode: String) { }
    public fun receiveFreshDeviceIdentityFromLan(reviewId: DomainId) { }
    public fun publishFreshDeviceChallengeToLan(reviewId: DomainId) { }
    public fun receiveFreshDevicePossessionFromLan(reviewId: DomainId) { }
    public fun publishApprovedPairingMasterToLan(reviewId: DomainId) { }
    public fun sendFreshDeviceIdentityOverLan(reviewId: DomainId) { }
    public fun fetchFreshDeviceChallengeFromLan(reviewId: DomainId) { }
    public fun sendFreshDevicePossessionOverLan(reviewId: DomainId) { }
    public fun fetchApprovedPairingMasterFromLan(reviewId: DomainId) { }
    /** Existing operational Master only. Does not reopen, install or authenticate an employee. */
    public fun startLanHost(input: LocalSetupLanInput) { }
    /** Cleanly closes the initial-install handle and reopens the same retained Master in OPERATIONAL mode for LAN hosting. */
    public fun reopenOperationalMasterForLanHost() { }
    /** Read-only native interface observations; never starts discovery or a transport role. */
    public fun refreshLanNetworks() { }
    /** Transfers the exact approved original target to an owner-scoped discovery lifetime. */
    public fun startLanDiscovery(input: LocalSetupLanInput) { }
    /** Opaque current candidate selection; metadata alone never grants Master trust. */
    public fun connectDiscoveredLanClient(candidateId: DomainId) { }
    /** Transfers the retained approved fresh target; no supplied trust store or pin. */
    public fun connectLanClient(input: LocalSetupLanInput, endpoint: LocalSetupLanEndpoint) { }
    /** Explicitly reobserves this same attachment; never reconnects or retargets automatically. */
    public fun refreshLanAttachment() { }
    /** Retain native custody and reconnect only after confirming full old transport close. */
    public fun recoverLanClient() { }
    /** Explicit Master IP/port update without re-pairing: confirms old transport close, preserves
     * approved Master fingerprint/trust and journals, and connects directly to [endpoint]. */
    public fun recoverLanClientWithEndpoint(endpoint: LocalSetupLanEndpoint) { }
    /** Immediate foreground-resume transport liveness probe; triggers fast reconnect if dropped. */
    public fun probeLanClientLiveness() { }
    /** Explicit local-network reselection after old Client transport confirmed CLOSED and the
     * previously approved interface/address disappeared; preserves approved Master pin & pending IDs. */
    public fun recoverLanClientWithNetwork(input: LocalSetupLanInput) { }
    /** Terminal for this attachment lifetime, not an instruction to stop the Master. */
    public fun closeLanAttachment() { }
    public fun refreshOriginalStatus()
    /** Explicit current-authority intentional STOP; transfers and clears the password buffer. */
    public fun authenticateAndStopLocalMaster(login: String, password: CharArray) { password.fill('\u0000') }
    /** Explicit current-authority same-original RESUME; transfers and clears the buffer. */
    public fun authenticateAndResumeLocalMaster(login: String, password: CharArray) { password.fill('\u0000') }
    /** Lists encrypted Master full-state backups and verifies their authenticated chain. */
    public fun refreshMasterBackups() { }
    /** On-demand consistent encrypted backup of the OPERATIONAL Master. Grants no authority. */
    public fun createMasterBackup() { }
    /** Full authenticated decryption/digest verification of one retained archive. */
    public fun verifyMasterBackup(backupId: DomainId) { }
    /**
     * Restore into the separate fresh/quarantined restore target only, while the Master is
     * durably STOPPED by an authenticated current-authority STOP of the same installation.
     * The result is a HELD candidate; live state is never overwritten and no writer is admitted.
     */
    public fun restoreMasterBackup(backupId: DomainId) { }
    /** Read-only inspection of 90-day Master compaction & backup-proof status (Decision #6). */
    public fun refreshStorageMaintenance() { }
    /** On-demand backup-gated 90-day Master compaction (refuses fail-closed if ineligible/unverified). */
    public fun runStorageCompactionNow() { }
    /** On-demand >90-day LAN/local client archive segment pruning (retains >= 1 newest segment & pending). */
    public fun pruneClientArchiveNow() { }
    /** Clears a terminal (REJECTED/EXPIRED) Client self-registration status so the user can submit a new request. */
    public fun clearClientEmployeeRegistration() { }
    /** Switches the Master branch operating mode between SOLO (single device) and TEAM (multi-device). */
    public fun setBranchOperatingMode(mode: LocalBranchOperatingMode) { }
    /** Marks the first-run Owner onboarding walkthrough completed, optionally persisting [mode]. */
    public fun completeOwnerOnboarding(mode: LocalBranchOperatingMode? = null) { }
    public fun lockPresentation()
    public fun resumePresentation()
}

/** Complete requested account data, never an implicit administrator or an enrollment permit. */
public class LocalSetupFirstAccountInput(
    public val account: LocalAccountProvisioning,
    public val authorityEpoch: Revision,
) {
    override fun toString(): String = "LocalSetupFirstAccountInput([REDACTED])"
}

/** Non-secret owner-entered facts. No default passwords, implicit head or imported company root. */
public class LocalSetupNewCompanyInput(
    public val companyName: String,
    public val installerName: String,
    public val installerLogin: String,
    public val headName: String,
    public val headLogin: String,
    public val protection: SelfOwnedKeyProtectionV1,
) {
    init {
        require(companyName.length in 1..160 && installerName.length in 1..160 && headName.length in 1..128)
        require(installerLogin.length in 3..64 && headLogin.length in 3..64)
    }
    override fun toString(): String = "LocalSetupNewCompanyInputV1([REDACTED])"
}

public enum class LocalSetupPhase {
    CHOOSE_ROUTE,
    NEW_COMPANY_DETAILS,
    COMPANY_REVIEW,
    ORIGINAL_COMPANY_PENDING,
    COMPANY_RETAINED,
    BRANCH_REVIEW,
    ORIGINAL_PREPARATION_RETAINED,
    ORIGINAL_TARGET_RETAINED,
    ORIGINAL_RECEIPT_FOUND,
    FIRST_ACCOUNT_DETAILS,
    FIRST_ACCOUNT_REVIEW,
    INSTALLATION_ACK_PENDING,
    INSTALLATION_RETAINED,
    EMPLOYEE_ENROLLMENT,
    ORIGINAL_UNRESOLVED,
    CLOSING,
    CLOSED,
    EMPLOYEE_POLICY,
    DEVICE_ADMISSION,
    FRESH_DEVICE_PAIRING,
}

public enum class LocalSetupWork {
    OPENING_LOCAL_AUTHORITY, PREPARING_COMPANY, RETAINING_COMPANY,
    READING_ORIGINAL_COMPANY, RESUMING_ORIGINAL_COMPANY,
    INSPECTING_LOCAL_AUTHORITY, PREPARING_BRANCH, RETAINING_PREPARATION,
    PREPARING_ORIGINAL_TARGET, READING_ORIGINAL_RECEIPT, CLOSING_NATIVE_OWNER,
    OPENING_ORIGINAL_INSTALLATION, REVIEWING_FIRST_ACCOUNT, INSTALLING_FIRST_ACCOUNT,
    ACKNOWLEDGING_ORIGINAL_INSTALLATION,
    CONNECTING_ORIGINAL_LOCAL_CLIENT,
    READING_EMPLOYEE_ENROLLMENT, RETAINING_EMPLOYEE_ENROLLMENT,
    REVIEWING_EMPLOYEE_ENROLLMENT, APPROVING_EMPLOYEE_ENROLLMENT,
    ENROLLING_EMPLOYEE_ACCOUNT, CONNECTING_EMPLOYEE_INTENT_JOURNAL,
    READING_EMPLOYEE_POLICY, PREPARING_EMPLOYEE_POLICY, APPROVING_EMPLOYEE_POLICY,
    ACTIVATING_EMPLOYEE_POLICY, LOOKING_UP_EMPLOYEE_POLICY,
    READING_DEVICE_ADMISSION, APPROVING_DEVICE_ADMISSION, ADMITTING_DEVICE, LOOKING_UP_DEVICE_ADMISSION,
    READING_FRESH_DEVICE_PAIRING, PREPARING_FRESH_DEVICE_TARGET, ACQUIRING_FRESH_DEVICE_SDK,
    PREPARING_FRESH_DEVICE_CHALLENGE, RESPONDING_FRESH_DEVICE_CHALLENGE, PROVING_FRESH_DEVICE_TARGET,
    IMPORTING_FRESH_DEVICE_DOCUMENT, EXPORTING_FRESH_DEVICE_DOCUMENT,
    RETIRING_UNSIGNED_DEVICE_PAIRING, CONTINUING_UNSIGNED_DEVICE_PAIRING,
    VERIFYING_APPROVED_PAIRING_MASTER,
    STARTING_LAN_HOST, CONNECTING_LAN_CLIENT, READING_LAN_ATTACHMENT, CLOSING_LAN_ATTACHMENT,
    AUTHENTICATING_LOCAL_MASTER_STOP, AUTHENTICATING_LOCAL_MASTER_RESUME,
    READING_MASTER_BACKUPS, CREATING_MASTER_BACKUP, VERIFYING_MASTER_BACKUP, RESTORING_MASTER_BACKUP,
    READING_STORAGE_MAINTENANCE, RUNNING_STORAGE_COMPACTION, PRUNING_CLIENT_ARCHIVE,
}

public enum class LocalSetupProblem {
    BUSY, INVALID_INPUT, AUTHENTICATION_REFUSED, THROTTLED, UNSUPPORTED_PLATFORM,
    INVALID_APPLICATION, USER_LOCKED, CAPACITY_EXHAUSTED, ORIGINAL_ACTION_REQUIRED,
    ISSUANCE_WITHDRAWN, STATE_UNCERTAIN, NATIVE_UNAVAILABLE, CLOSE_UNCONFIRMED,
    HEAD_ENROLLMENT_REQUIRED, ORIGINAL_TARGET_OWNER_REQUIRED, FULL_INSTALLATION_HELD,
    ORIGINAL_KEY_PREPARATION_REQUIRED,
    RUNTIME_PUBLICATION_HELD,
    CLIENT_JOURNAL_UNAVAILABLE,
    AUTOMATIC_REOPEN_STOPPED,
    AUTOMATIC_REOPEN_UNAVAILABLE,
    STOP_BINDING_UNSUPPORTED,
    USERNAME_ALREADY_EXISTS,
}

/** Bounded display projection. Contains no original native action, keys, tokens or secret. */
public data class LocalSetupCompanyReview(
    public val reviewId: DomainId,
    public val companyName: String,
    public val installerName: String,
    public val installerLogin: String,
    public val headName: String,
    public val headLogin: String,
    public val rootFingerprint: String,
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val headAuthorityId: DomainId,
    public val headEnrollmentId: DomainId,
    public val protection: SelfOwnedKeyProtectionV1,
    public val purposes: Set<LocalCompanyHeadPurposeV1>,
) {
    init {
        require(companyName.length in 1..160 && installerName.length in 1..160 && headName.length in 1..128)
        require(installerLogin.length in 3..64 && headLogin.length in 3..64)
        require(rootFingerprint.length == 64 && purposes == LocalCompanyHeadPurposeV1.entries.toSet())
    }
    override fun toString(): String = "LocalSetupCompanyReviewV1([REDACTED])"
}

public data class LocalSetupCompanyView(
    public val companyName: String,
    public val installerName: String,
    public val installerLogin: String,
    public val headName: String,
    public val headLogin: String,
    public val rootFingerprint: String,
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val protection: SelfOwnedKeyProtectionV1,
    public val headAuthorityId: DomainId,
    public val headEnrollmentId: DomainId,
    /** Display of retained head state only, not an authenticated approval or runtime permit. */
    public val headEnabled: Boolean,
    public val enabledHeadPurposes: Set<LocalCompanyHeadPurposeV1>,
) {
    override fun toString(): String = "LocalSetupCompanyViewV1([REDACTED])"
}

public data class LocalSetupBranchReview(
    public val reviewId: DomainId,
    public val branchName: String,
    public val rootFingerprint: String,
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val branchId: DomainId,
    public val allocationId: DomainId,
    public val installationId: DomainId,
    public val deviceId: DomainId,
    public val firstActorId: DomainId,
    public val protection: SelfOwnedKeyProtectionV1,
) {
    override fun toString(): String = "LocalSetupBranchReviewV1([REDACTED])"
}

public data class LocalSetupNativeView(
    public val branchName: String,
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val branchId: DomainId,
    public val allocationId: DomainId,
    public val installationId: DomainId,
    public val deviceId: DomainId,
    public val firstActorId: DomainId,
    public val targetFingerprint: String,
    public val nativeBindingDigest: String,
    public val protection: SelfOwnedKeyProtectionV1,
) {
    override fun toString(): String = "LocalSetupNativeViewV1([REDACTED])"
}

public data class LocalSetupReceiptView(
    public val originalRequestId: DomainId,
    public val issuedAttemptId: DomainId,
    public val installationId: DomainId,
    public val branchId: DomainId,
    public val definitionDigest: String,
    public val receiptDigest: String,
    public val genesisDigest: String,
) {
    override fun toString(): String = "LocalSetupReceiptViewV1([REDACTED])"
}

/**
 * Complete existing security DATA for review, not a parallel policy schema or opaque native
 * proposal. The complete snapshot is produced by the actual definition codec/owner. No
 * caller-provided digest, summary-only review, editable approval flag or readiness Boolean.
 * A review ID does not approve this data. Submission must use the genuine original owner.
 */
public class LocalSetupDefinitionReview(
    public val reviewId: DomainId,
    public val snapshot: LocalBranchInstallationSnapshotV2,
    public val headLogin: String,
) {
    init { require(headLogin.length in 3..64) }
    override fun toString(): String = "LocalSetupDefinitionReviewV1([REDACTED])"
}

/**
 * Presentation progress only. Positive receipt/native material never changes into READY.
 * A locked projection omits all private company/branch/native/receipt/definition display data;
 * locking does not destroy the original native actions retained by the service.
 */
public data class LocalSetupView(
    public val phase: LocalSetupPhase = LocalSetupPhase.CHOOSE_ROUTE,
    public val work: LocalSetupWork? = null,
    public val locked: Boolean = false,
    public val companyReview: LocalSetupCompanyReview? = null,
    public val company: LocalSetupCompanyView? = null,
    public val branchReview: LocalSetupBranchReview? = null,
    public val native: LocalSetupNativeView? = null,
    public val receipt: LocalSetupReceiptView? = null,
    public val firstAccountHeadLogin: String? = null,
    public val definitionReview: LocalSetupDefinitionReview? = null,
    public val problem: LocalSetupProblem? = null,
    /** A durable STOP is currently in force; only explicit current-authority RESUME clears it. */
    public val lifecycleStopped: Boolean = false,
    /** Bounded original factory diagnostic when actual cleanup is unobserved; never a permit. */
    public val nativeProblem: LocalSetupProblem? = null,
    /** Connection progress only, not platform qualification or full POS readiness. */
    public val localClientConnected: Boolean = false,
    public val localClientConnectionAvailable: Boolean = false,
    public val firstClientEnrollmentAvailable: Boolean = false,
    public val firstClientEnrollmentContinuationAvailable: Boolean = false,
    public val employeeEnrollments: LocalSetupEmployeeEnrollments? = null,
    public val employeeEnrollment: LocalSetupEmployeeEnrollmentView? = null,
    public val employeePolicies: LocalSetupEmployeePolicies? = null,
    public val employeePolicy: LocalSetupEmployeePolicyView? = null,
    public val deviceAdmissions: LocalSetupDeviceAdmissions? = null,
    public val deviceAdmission: LocalSetupDeviceAdmissionView? = null,
    public val freshDevicePairing: LocalSetupFreshDevicePairingView? = null,
    public val lan: LocalSetupLanView = LocalSetupLanView(),
    /** An interrupted retained lifecycle request blocks startup; this is no lifecycle authority. */
    public val lifecycleStopPending: Boolean = false,
    /** Master backup presentation; null until read or when the platform has no backup custody. */
    public val masterBackups: LocalSetupMasterBackupView? = null,
    /** 90-day storage compaction & client archive maintenance status (Decision #6); redacted when locked. */
    public val storageMaintenance: LocalSetupMaintenanceView? = null,
    public val retainedReadmission: LocalSetupRetainedReadmissionView? = null,
    /** True when this Master holds OS-custodied single-owner head signing keys (enables 1-click approvals). */
    public val quickOwnerCustodyAvailable: Boolean = false,
    /** Business type chosen during single-owner Master setup. */
    public val branchBusinessType: LocalBusinessType? = null,
    /** Branch currency persisted in the quick store profile or fetched from the paired Master. */
    public val branchCurrency: Currency? = null,
    /** True while the Client Register Device screen is actively scanning the local LAN for Masters. */
    public val lanPairingDiscoveryActive: Boolean = false,
    /** Non-secret Master beacons discovered automatically on the local Wi-Fi / LAN. */
    public val discoveredLanMasters: List<LocalLanPairingBeaconV1> = emptyList(),
    /** Optional status message for the quiet manual host/port fallback on Register Device. */
    public val manualProbeStatus: com.ukkera.pos.app.LocalText? = null,
    /** Pending employee self-registration requests awaiting 1-click Manager approval on Master. */
    public val pendingEmployeeRegistrations: List<LocalPendingEmployeeRegistrationView> = emptyList(),
    /** Auto-fetched branch metadata on a paired Client for zero-config employee registration. */
    public val clientRegistrationBranchInfo: LocalBranchRegistrationInfoV1? = null,
    /** Current status of the Client's submitted employee registration request. */
    public val clientRegistrationStatus: LocalSelfRegistrationStatus? = null,
    /** Human-readable error if employee registration submission failed. */
    public val clientRegistrationError: com.ukkera.pos.app.LocalText? = null,
    /** Non-authoritative local on-disk role state for clear incomplete-setup recovery & role switching (#884). */
    public val existingLocalRoleState: LocalSetupExistingRoleState = LocalSetupExistingRoleState.NONE,
    /** Monotonic 0..4 progress step during single-owner quick-store creation (Company -> Branch -> Employee -> Network -> Ready). */
    public val quickStoreProgressStep: Int? = null,
    /** Explicit Master operating mode (SOLO single-device vs TEAM multi-device); unredacted when locked. */
    public val branchOperatingMode: LocalBranchOperatingMode = LocalBranchOperatingMode.TEAM,
    /** True once the Owner onboarding walkthrough has been completed (legacy stores default to true); unredacted when locked. */
    public val ownerOnboardingCompleted: Boolean = true,
) {
    override fun toString(): String = "LocalSetupViewV1([REDACTED])"
}

/** Non-authoritative local on-disk role inspection for recovery & explicit Master <-> Client switching (#884). */
public enum class LocalSetupExistingRoleState {
    NONE,
    INCOMPLETE_MASTER,
    ACTIVE_MASTER,
    INCOMPLETE_CLIENT,
    LINKED_CLIENT,
}

/** One retained encrypted archive (authenticated manifest facts only). */
public data class LocalSetupMasterBackupEntry(
    public val backupId: DomainId,
    public val sequence: Long,
    public val createdAtEpochMillis: Long,
    public val scheduled: Boolean,
    public val schemaVersion: Int,
    public val snapshotBytes: Long,
)

public enum class LocalSetupMasterBackupOutcome {
    CREATED, NOT_DUE, CREATE_FAILED, VERIFIED, VERIFY_REFUSED, RESTORE_HELD, RESTORE_REFUSED, RESTORE_QUARANTINED,
}

/**
 * Backup presentation only. [restoreHeldBackupId] names a HELD candidate in the separate restore
 * target; it is not live state, readiness or writer admission.
 */
public data class LocalSetupMasterBackupView(
    public val entries: List<LocalSetupMasterBackupEntry> = emptyList(),
    public val chainIntact: Boolean? = null,
    public val outcome: LocalSetupMasterBackupOutcome? = null,
    public val outcomeBackupId: DomainId? = null,
    /** Bounded failure/refusal code name, never secret material. */
    public val reason: String? = null,
)

public enum class LocalSetupMaintenanceOutcome {
    INSPECTED,
    COMPACTED,
    NOTHING_ELIGIBLE,
    REFUSED,
    BUSY,
    UNAVAILABLE,
    CLIENT_ARCHIVE_PRUNED,
    CLIENT_ARCHIVE_NOTHING_ELIGIBLE,
}

/**
 * Bounded, non-secret presentation of Decision #6 (90-day operational retention + 4,096 positions +
 * 4 MiB floor + verified backup proof + open-record/hold protection) maintenance status (#730).
 */
public data class LocalSetupMaintenanceView(
    public val retentionDays: Int = 90,
    public val minimumCursorLagPositions: Long = 4_096L,
    public val minimumCursorLagBytes: Long = 4_194_304L,
    public val backupChainIntact: Boolean? = null,
    public val backupCount: Int = 0,
    public val headSequence: Long? = null,
    public val effectiveProtectedFloor: Long? = null,
    public val eligibleOperationCount: Long = 0L,
    public val eligibleRawBytes: Long = 0L,
    public val hasActiveHolds: Boolean = false,
    public val openOperationalRecordCount: Int = 0,
    public val lastRunEpochMillis: Long? = null,
    public val lastRunScheduled: Boolean = false,
    public val outcome: LocalSetupMaintenanceOutcome? = null,
    public val reason: String? = null,
    public val compactedOperations: Long? = null,
    public val prunedClientSegments: Long? = null,
    public val reclaimedClientBytes: Long? = null,
    public val clientArchivePruneSupported: Boolean = false,
)
