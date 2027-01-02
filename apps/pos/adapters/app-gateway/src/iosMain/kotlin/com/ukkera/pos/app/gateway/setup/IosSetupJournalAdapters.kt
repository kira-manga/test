package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.gateway.IosEncryptedClientCredentialJournal
import com.ukkera.pos.app.gateway.IosEncryptedClientIntentJournal
import com.ukkera.pos.app.gateway.IosJournalNamespaceAccess
import com.ukkera.pos.app.gateway.IosLocalClientBranchRuntime
import com.ukkera.pos.app.gateway.LocalAuthenticatedClientIntentJournalSource
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.LocalClientIntentJournal
import com.ukkera.pos.app.gateway.LocalClientPublication
import com.ukkera.pos.app.gateway.LocalClientRole
import com.ukkera.pos.app.gateway.LocalEndpointBranchGateway
import com.ukkera.pos.app.gateway.LocalMasterClientConnection
import com.ukkera.pos.app.gateway.iosIntentJournalScope
import com.ukkera.pos.database.IosSelfOwnedMasterService
import com.ukkera.pos.rpc.IosOriginalRpcClientOwner
import com.ukkera.pos.rpc.LocalOriginalRpcAuthenticationSource
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.IosClientPairingTarget
import com.ukkera.pos.security.IosPairedClientJournalCustody
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalCompanyAuthorityFailure
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalCredentialAdministrationResult
import com.ukkera.pos.security.LocalDevicePairingAction
import com.ukkera.pos.security.LocalDevicePairingApproval
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalDeviceReadmissionDefinitionV1
import com.ukkera.pos.security.LocalDeviceReadmissionModeV1
import com.ukkera.pos.security.LocalEmployeeEnrollmentAction
import com.ukkera.pos.security.LocalEmployeeEnrollmentAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.LocalEmployeePolicyActivationAction
import com.ukkera.pos.security.LocalEmployeePolicyActivationAuthorityReceipt
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalMasterSdkOriginalV3
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.security.LocalProvisioningStatus
import com.ukkera.pos.security.LocalSessionViewResult
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SelfOwnedIosActiveAppIdentityV2
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.security.iosProfileKeyId
import com.ukkera.pos.types.DomainId
import dev.p2pkit.core.AppId
import dev.p2pkit.core.PeerFingerprint
import dev.p2pkit.core.PeerId
import dev.p2pkit.transport.lan.OrganizationLan
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import platform.Foundation.NSRecursiveLock

@OptIn(ExperimentalForeignApi::class)
internal class IosPairedDeviceActorIntentSource(
    private val composition: SelfOwnedIosCompositionNamespaceV1,
    private val expectedScope: BranchScope,
    private val expectedDeviceId: DomainId,
    private val custody: IosPairedClientJournalCustody,
    private val access: IosJournalNamespaceAccess,
    private val rpc: LocalOriginalRpcAuthenticationSource,
    private val actorIntentAction: LocalPairedDeviceCredentialJournalAction,
    private val isSimulatorFixture: Boolean,
    private val parentCurrent: () -> Boolean,
) : LocalAuthenticatedClientIntentJournalSource {
    private val lock = NSRecursiveLock()
    private val acquireMutex = Mutex()
    @kotlin.concurrent.Volatile
    private var closed = false
    private val journals = linkedMapOf<LocalClientIdentity, IosEncryptedClientIntentJournal>()

    fun isCurrent(): Boolean = !closed && parentCurrent()

    fun activeClientArchivePruners(): List<LocalClientArchivePruner> = lock.withIosLock {
        if (!isCurrent()) emptyList() else journals.values.mapNotNull { it.clientArchivePrunerOrNull() }
    }

    override suspend fun current(owner: LocalClientIdentity): LocalClientIntentJournal? = lock.withIosLock {
        if (!isCurrent()) null else journals[owner]
    }

    override suspend fun acquireAuthenticated(
        owner: LocalClientIdentity,
        credentials: LocalGatewayCredentials,
    ): LocalClientIntentJournal? {
        currentCoroutineContext().ensureActive()
        if (!isCurrent() || owner.scope != expectedScope || owner.deviceId != expectedDeviceId) return null
        val snapshot = try {
            LocalGatewayCredentials(credentials.connectionId, credentials.bearer.useBytes(::OpaqueCredential))
        } catch (_: Exception) {
            return null
        }
        try {
            // Re-verify fresh Master Current over the exact current RPC authentication service
            // before admitting or opening any per-actor journal.
            val service = try {
                rpc.authenticationService()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
            if (snapshot.connectionId != service.connectionId || !service.isCurrent() || !isCurrent()) {
                return null
            }
            val sessionView = try {
                service.current(snapshot)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return null
            }
            if (!service.isCurrent() || !isCurrent()) return null
            if (sessionView !is LocalSessionViewResult.Current) return null
            val view = sessionView.view
            if (view.actorId != owner.actorId || view.scope != owner.scope || view.deviceId != owner.deviceId) {
                return null
            }
            return acquireMutex.withLock {
                if (!isCurrent() || !service.isCurrent()) return@withLock null
                lock.withIosLock { journals[owner] }?.let { return@withLock it }
                val journalId = iosProfileKeyId(
                    composition,
                    "paired-intent-${owner.deviceId.value}-${owner.actorId.value}",
                )
                var opened: IosEncryptedClientIntentJournal? = null
                var published = false
                try {
                    val ownerScope = iosIntentJournalScope(owner)
                    opened = withContext(Dispatchers.IO) {
                        access.assertContinuity()
                        val hasScopedManifest = access.readJournalFile(
                            ownerScope,
                            "manifest.enc",
                            com.ukkera.pos.security.SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES,
                        ) != null
                        when (actorIntentAction) {
                            LocalPairedDeviceCredentialJournalAction.ENROLL -> {
                                // Per LocalPairedActorIntentOpeningPolicy: ENROLL never silently opens an
                                // existing on-disk actor manifest; same-session reuse is handled in memory above.
                                if (hasScopedManifest) {
                                    null
                                } else {
                                    IosEncryptedClientIntentJournal.createNewFromAccess(
                                        owner = owner,
                                        namespace = access,
                                        storageKey = custody.storageKey,
                                        journalId = journalId,
                                        isSimulatorFixture = isSimulatorFixture,
                                    )
                                }
                            }
                            LocalPairedDeviceCredentialJournalAction.REOPEN,
                            LocalPairedDeviceCredentialJournalAction.RECOVER,
                            -> {
                                // Existing manifest on disk: tamper/decrypt errors MUST fail closed.
                                if (!hasScopedManifest) {
                                    null
                                } else {
                                    IosEncryptedClientIntentJournal.openExistingFromAccess(
                                        owner = owner,
                                        namespace = access,
                                        storageKey = custody.storageKey,
                                        journalId = journalId,
                                        isSimulatorFixture = isSimulatorFixture,
                                    )
                                }
                            }
                        }
                    } ?: return@withLock null
                    currentCoroutineContext().ensureActive()
                    if (!isCurrent() || !service.isCurrent()) return@withLock null
                    lock.withIosLock { journals[owner] = opened }
                    published = true
                    opened
                } finally {
                    if (!published && opened != null) {
                        withContext(NonCancellable) {
                            runCatching { opened.close() }
                        }
                    }
                }
            }
        } finally {
            snapshot.bearer.destroy()
        }
    }

    suspend fun close(): Unit = withContext(NonCancellable) {
        closed = true
        acquireMutex.withLock {
            val all = lock.withIosLock {
                journals.values.toList().also { journals.clear() }
            }
            var failure: Throwable? = null
            for (journal in all) {
                try {
                    journal.close()
                } catch (t: Throwable) {
                    if (failure == null) failure = t else if (failure !== t) failure!!.addSuppressed(t)
                }
            }
            failure?.let { throw it }
        }
    }
}

@OptIn(ExperimentalForeignApi::class)
internal class IosSetupClientAdapter(
    val owner: IosLocalSetupNativeServices,
    private val masterService: IosSelfOwnedMasterService,
    val gateway: LocalEndpointBranchGateway,
    private val connectionFlow: MutableStateFlow<LocalMasterClientConnection?>,
    private val credJournal: IosEncryptedClientCredentialJournal,
    private val intentJournalsLock: NSRecursiveLock,
    private val intentJournals: MutableMap<LocalClientIdentity, IosEncryptedClientIntentJournal>,
    private val isSimulatorFixture: Boolean,
    private val createEmployeeConnection: (LocalEmployeeEnrollmentAuthorityReceipt) -> LocalSetupEmployeeConnection,
    private val captureMasterSdkOriginal: suspend (IosSelfOwnedMasterService, AppId, String) -> LocalMasterSdkOriginalV3,
    private val onDeviceAdmitted: (PeerFingerprint, DomainId) -> Unit,
    private val onClosed: (IosSetupClientAdapter) -> Unit,
) : LocalSetupClient {
    @kotlin.concurrent.Volatile
    private var active = true
    @kotlin.concurrent.Volatile
    private var closed = false
    private val closeMutex = Mutex()
    private val journalAcquireMutex = Mutex()

    override fun isCurrent(): Boolean = active && !closed
    override fun localBranchGateway(): com.ukkera.pos.app.BranchUiGateway? = if (isCurrent()) gateway else null

    override suspend fun currentAdmittedDeviceIds(): Set<DomainId>? =
        if (!isCurrent()) null else masterService.currentAdmittedDeviceIds()

    override suspend fun isEmployeeLoginTaken(login: LocalLoginIdentifier): Boolean? =
        if (!isCurrent()) null else masterService.isEmployeeLoginTaken(login)

    fun activeClientArchivePruners(): List<LocalClientArchivePruner> =
        if (!isCurrent()) emptyList() else intentJournalsLock.withIosLock {
            intentJournals.values.mapNotNull { it.clientArchivePrunerOrNull() }
        }

    override fun denyNewWork() {
        active = false
        connectionFlow.value = null
    }

    override suspend fun close() = withContext(NonCancellable) {
        closeMutex.withLock {
            if (closed) return@withLock
            active = false
            connectionFlow.value = null
            var firstError: Throwable? = null
            try { gateway.closeAndAwait() } catch (t: Throwable) { firstError = t }
            val journalsToClose = intentJournalsLock.withIosLock {
                intentJournals.values.toList().also { intentJournals.clear() }
            }
            for (journal in journalsToClose) {
                try { journal.close() } catch (t: Throwable) {
                    if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
                }
            }
            try { credJournal.close() } catch (t: Throwable) {
                if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
            }
            if (firstError == null) {
                closed = true
                onClosed(this@IosSetupClientAdapter)
            } else {
                throw firstError!!
            }
        }
    }

    private inline fun <T> requireClientCurrent(
        block: () -> LocalCompanyAuthorityResult<T>,
    ): LocalCompanyAuthorityResult<T> =
        if (!isCurrent()) LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        else block()

    // ---------------------------------------------------------------------
    // Employee Enrollment (Full iOS-as-Master Parity)
    // ---------------------------------------------------------------------

    override suspend fun prepareEmployeeEnrollment(
        requestId: DomainId,
        definition: LocalAccountProvisioning,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        requireClientCurrent { masterService.prepareEmployeeEnrollment(requestId, definition) }

    override suspend fun approveEmployeeEnrollment(
        action: LocalEmployeeEnrollmentAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> {
        if (!isCurrent()) {
            headSecret.fill('\u0000')
            return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
        }
        return when (val res = masterService.approveEmployeeEnrollment(action, headLogin, headSecret)) {
            is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(createEmployeeConnection(res.value))
            is LocalCompanyAuthorityResult.Unavailable -> res
        }
    }

    override suspend fun recoverEmployeeEnrollmentApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> = requireClientCurrent {
        when (val res = masterService.recoverEmployeeEnrollmentApproval(originalActionId)) {
            is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(createEmployeeConnection(res.value))
            is LocalCompanyAuthorityResult.Unavailable -> res
        }
    }

    override suspend fun recoverEmployeeEnrollmentConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalSetupEmployeeConnection> = requireClientCurrent {
        when (val res = masterService.recoverEmployeeEnrollmentConnection(originalActionId)) {
            is LocalCompanyAuthorityResult.Value -> LocalCompanyAuthorityResult.Value(createEmployeeConnection(res.value))
            is LocalCompanyAuthorityResult.Unavailable -> res
        }
    }

    override suspend fun reviewEmployeeEnrollment(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeeEnrollmentAction> =
        requireClientCurrent { masterService.reviewEmployeeEnrollment(originalActionId) }

    override suspend fun retainedEmployeeEnrollments(): LocalCompanyAuthorityResult<List<LocalEmployeeEnrollmentReference>> =
        requireClientCurrent { masterService.retainedEmployeeEnrollments() }

    override suspend fun enrollApprovedEmployee(
        originalRequestId: DomainId,
        password: CharArray,
    ): LocalEnrollmentResult {
        if (!isCurrent()) {
            password.fill('\u0000')
            return LocalEnrollmentResult.Unresolved
        }
        return when (masterService.enrollApprovedEmployee(originalRequestId, password)) {
            is LocalCredentialAdministrationResult.Applied -> LocalEnrollmentResult.Created
            LocalCredentialAdministrationResult.Denied -> LocalEnrollmentResult.Rejected(LocalServiceProblem.DENIED)
            LocalCredentialAdministrationResult.Busy,
            LocalCredentialAdministrationResult.Unavailable,
            LocalCredentialAdministrationResult.StorageUncertain,
            -> LocalEnrollmentResult.Unresolved
        }
    }

    override suspend fun lookupEmployeeEnrollment(originalRequestId: DomainId): LocalEnrollmentResult {
        if (!isCurrent()) return LocalEnrollmentResult.Unresolved
        return when (masterService.lookupEmployeeEnrollment(originalRequestId)) {
            is LocalProvisioningStatus.Applied -> LocalEnrollmentResult.Created
            LocalProvisioningStatus.NotRecorded,
            LocalProvisioningStatus.Denied,
            -> LocalEnrollmentResult.Rejected(LocalServiceProblem.DENIED)
            LocalProvisioningStatus.Busy,
            LocalProvisioningStatus.Unavailable,
            LocalProvisioningStatus.StorageUncertain,
            -> LocalEnrollmentResult.Unresolved
        }
    }

    override suspend fun acquireEmployeeIntentJournal(
        originalRequestId: DomainId,
        action: NativeEmployeeClientJournalAction,
    ): Boolean = journalAcquireMutex.withLock {
        if (!isCurrent()) return@withLock false
        val meta = masterService.enrolledEmployeeJournalMeta(originalRequestId) ?: return@withLock false
        val c = masterService.coordinates
        val actorOwner = LocalClientIdentity(c.scope, meta.actorId, c.deviceId)
        intentJournalsLock.withIosLock { intentJournals[actorOwner] }?.let { return@withLock true }
        val access = masterService.custody.asJournalAccess()
        val ownerScope = iosIntentJournalScope(actorOwner)
        val journal = try {
            val hasManifest = withContext(Dispatchers.IO) {
                access.assertContinuity()
                access.readJournalFile(
                    ownerScope,
                    "manifest.enc",
                    com.ukkera.pos.security.SelfOwnedIosNativeProfileV1.MAXIMUM_CLIENT_JOURNAL_FILE_BYTES,
                ) != null
            }
            when (action) {
                NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE -> {
                    if (hasManifest || meta.journalEnrollmentStarted) {
                        return@withLock false
                    }
                    if (!masterService.markEmployeeJournalEnrollmentStarted(originalRequestId)) {
                        return@withLock false
                    }
                    withContext(Dispatchers.IO) {
                        if (isSimulatorFixture) {
                            IosEncryptedClientIntentJournal.createNewForSimulatorFixture(
                                actorOwner,
                                access,
                                masterService.custody.storageKey,
                                meta.intentJournalId,
                            )
                        } else {
                            openOrCreateIosProdIntentJournal(
                                actorOwner,
                                access,
                                masterService.custody.storageKey,
                                meta.intentJournalId,
                                create = true,
                            )
                        }
                    }
                }
                NativeEmployeeClientJournalAction.REOPEN_EXISTING,
                NativeEmployeeClientJournalAction.RECOVER_PENDING_WRITES,
                -> {
                    if (!hasManifest) return@withLock false
                    withContext(Dispatchers.IO) {
                        if (isSimulatorFixture) {
                            IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(
                                actorOwner,
                                access,
                                masterService.custody.storageKey,
                                meta.intentJournalId,
                            )
                        } else {
                            openOrCreateIosProdIntentJournal(
                                actorOwner,
                                access,
                                masterService.custody.storageKey,
                                meta.intentJournalId,
                                create = false,
                            )
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return@withLock false
        }
        val published = intentJournalsLock.withIosLock {
            if (!isCurrent()) {
                false
            } else {
                intentJournals[actorOwner] = journal
                true
            }
        }
        if (!published) {
            runCatching { journal.close() }
            return@withLock false
        }
        true
    }

    // ---------------------------------------------------------------------
    // Employee Policy Activation (Full iOS-as-Master Parity)
    // ---------------------------------------------------------------------

    override suspend fun prepareEmployeePolicy(
        requestId: DomainId,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        requireClientCurrent { masterService.prepareEmployeePolicy(requestId, nextPolicy) }

    override suspend fun approveEmployeePolicy(
        action: LocalEmployeePolicyActivationAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> {
        try {
            if (!isCurrent()) {
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            return masterService.approveEmployeePolicy(action, headLogin, headSecret)
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun reviewEmployeePolicy(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAction> =
        requireClientCurrent { masterService.reviewEmployeePolicy(originalActionId) }

    override suspend fun recoverEmployeePolicyApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        requireClientCurrent { masterService.recoverEmployeePolicyApproval(originalActionId) }

    override suspend fun recoverEmployeePolicyConnection(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalEmployeePolicyActivationAuthorityReceipt> =
        requireClientCurrent { masterService.recoverEmployeePolicyConnection(originalActionId) }

    override suspend fun retainedEmployeePolicies(): LocalCompanyAuthorityResult<List<LocalEmployeePolicyActivationReference>> =
        requireClientCurrent { masterService.retainedEmployeePolicies() }

    override suspend fun activateEmployeePolicy(
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalCredentialAdministrationResult =
        if (!isCurrent()) LocalCredentialAdministrationResult.Unavailable
        else masterService.activateEmployeePolicy(approval, nextPolicy)

    override suspend fun lookupEmployeePolicy(
        approval: LocalEmployeePolicyActivationAuthorityReceipt,
        nextPolicy: ActivatedLocalPolicy,
    ): LocalProvisioningStatus =
        if (!isCurrent()) LocalProvisioningStatus.Unavailable
        else masterService.lookupEmployeePolicy(approval, nextPolicy)

    // ---------------------------------------------------------------------
    // Device Pairing & Admission (Full iOS-as-Master Parity)
    // ---------------------------------------------------------------------

    override suspend fun prepareSdkBoundDevicePairing(
        requestId: DomainId,
        identity: LocalDevicePairingSdkIdentityV2,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = requireClientCurrent {
        masterService.prepareSdkBoundDevicePairing(requestId, identity) { appId, deviceName ->
            captureMasterSdkOriginal(masterService, appId, deviceName)
        }
    }

    override suspend fun prepareDeviceReadmissionData(
        requestId: DomainId,
        retiredDeviceId: DomainId,
        identity: LocalDevicePairingSdkIdentityV2,
        mode: LocalDeviceReadmissionModeV1,
    ): LocalCompanyAuthorityResult<LocalDeviceReadmissionDefinitionV1> = requireClientCurrent {
        masterService.prepareDeviceReadmissionData(requestId, retiredDeviceId, identity, mode)
    }

    override suspend fun prepareDeviceReadmission(
        requested: LocalDeviceReadmissionDefinitionV1,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = requireClientCurrent {
        masterService.prepareDeviceReadmission(requested)
    }

    override suspend fun proveDevicePairingTarget(
        action: LocalDevicePairingAction,
        possession: LocalDevicePairingPossession,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> = requireClientCurrent {
        masterService.proveDevicePairingTarget(action, possession)
    }

    override suspend fun retainedDevicePairings(): LocalCompanyAuthorityResult<List<LocalDevicePairingReference>> =
        requireClientCurrent { masterService.retainedDevicePairings() }

    override suspend fun reviewDevicePairing(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingAction> =
        requireClientCurrent { masterService.reviewDevicePairing(originalActionId) }

    override suspend fun approveDevicePairing(
        action: LocalDevicePairingAction,
        headLogin: String,
        headSecret: CharArray,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> {
        try {
            if (!isCurrent()) {
                return LocalCompanyAuthorityResult.Unavailable(LocalCompanyAuthorityFailure.NATIVE_UNAVAILABLE)
            }
            return masterService.approveDevicePairing(action, headLogin, headSecret)
        } finally {
            headSecret.fill('\u0000')
        }
    }

    override suspend fun recoverDevicePairingApproval(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingApproval> =
        requireClientCurrent { masterService.recoverDevicePairingApproval(originalActionId) }

    override suspend fun retireKnownUnsignedDevicePairing(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        requireClientCurrent { masterService.retireKnownUnsignedDevicePairing(originalActionId) }

    override suspend fun recoverUnsignedDevicePairingRetirement(
        originalActionId: DomainId,
    ): LocalCompanyAuthorityResult<LocalDevicePairingUnsignedRetirement> =
        requireClientCurrent { masterService.recoverUnsignedDevicePairingRetirement(originalActionId) }

    override suspend fun admitOriginalDevice(
        approval: LocalDevicePairingApproval,
    ): LocalCredentialAdministrationResult {
        if (!isCurrent()) return LocalCredentialAdministrationResult.Unavailable
        val result = masterService.admitOriginalDevice(approval)
        if (result is LocalCredentialAdministrationResult.Applied) {
            approval.requested.sdkIdentity?.let { sdk ->
                onDeviceAdmitted(sdk.fingerprint, approval.requested.admission.deviceId)
            }
        }
        return result
    }

    override suspend fun lookupOriginalDeviceAdmission(originalActionId: DomainId): LocalProvisioningStatus =
        if (!isCurrent()) LocalProvisioningStatus.Unavailable
        else masterService.lookupOriginalDeviceAdmission(originalActionId)
}

/**
 * Genuine Client-only iOS installation host (E3-033 / #436).
 *
 * Owns ONLY Client-side custody ([IosClientPairingTarget], encrypted client journals,
 * [IosLocalClientBranchRuntime], and optional [IosOriginalRpcClientOwner] over `RpcPlatform.ios()`)
 * with ZERO Master Room database custody. Connects strictly to an approved Master, requires
 * current employee sign-in, publishes into [localClient] (`LocalClientRole.CLIENT`), and enforces
 * confirmed close/cleanup.
 */
@OptIn(ExperimentalForeignApi::class)
public class IosPairedClientInstallation private constructor(
    public val target: IosClientPairingTarget,
    public val runtime: IosLocalClientBranchRuntime,
    public val localClient: LocalClientPublication,
    private val rpcScope: CoroutineScope,
    private val rpcClientOwner: IosOriginalRpcClientOwner?,
) {
    private val closeMutex = Mutex()
    @kotlin.concurrent.Volatile
    private var closed = false
    private val pubOwner = Any()

    /** Hash-chain-preserving >90-day client archive pruner for this paired iOS Client (#730). */
    public fun asClientArchivePruner(): LocalClientArchivePruner = LocalClientArchivePruner { cutoff, minimumRetainedSegments ->
        if (closed) {
            LocalClientArchivePruneOutcomeV1.Unavailable
        } else {
            runtime.asClientArchivePruner().pruneOlderThan(cutoff, minimumRetainedSegments)
        }
    }

    init {
        localClient.publish(
            owner = pubOwner,
            gateway = runtime.branchGateway,
            role = LocalClientRole.CLIENT,
            isCurrent = { !closed },
            denyNewWork = { runCatching { runtime.updateConnection(null) } },
        )
    }

    public fun attachApprovedMasterConnection(connection: LocalMasterClientConnection) {
        check(!closed) { "iOS Client installation is closed" }
        runtime.updateConnection(connection)
    }

    public fun withdrawConnection() {
        if (!closed) {
            runCatching { runtime.updateConnection(null) }
        }
    }

    public suspend fun acquireRpcClientIdentity(): dev.p2pkit.rpc.RpcLocalIdentity? =
        rpcClientOwner?.acquireIdentity()

    public suspend fun close(): Unit = withContext(NonCancellable) {
        closeMutex.withLock {
            if (closed) return@withLock
            localClient.withdraw(pubOwner)
            var firstError: Throwable? = null
            try { rpcClientOwner?.close() } catch (t: Throwable) { firstError = t }
            try { rpcScope.cancel() } catch (_: Throwable) { }
            try { runtime.close() } catch (t: Throwable) {
                if (firstError == null) firstError = t else if (firstError !== t) firstError!!.addSuppressed(t)
            }
            if (firstError == null) {
                closed = true
            } else {
                throw firstError!!
            }
        }
    }

    public companion object {
        /**
         * Composes a Client-only iOS installation on a synthetic container pinned to an approved
         * Master's fingerprint, with optional real P2pKit `RpcPlatform.ios()` LAN Client owner.
         */
        public suspend fun createOrReopenForSimulatorFixture(
            composition: SelfOwnedIosCompositionNamespaceV1,
            expectedTarget: SelfOwnedIosActiveAppIdentityV2,
            containerBase: String,
            scope: BranchScope,
            actorId: DomainId,
            deviceName: String,
            approvedMasterDeviceId: DomainId,
            approvedMasterPeerId: PeerId,
            approvedMasterFingerprint: PeerFingerprint,
            approvedMasterDeviceName: String,
            explicitDeviceId: DomainId = DomainId.random(),
            lan: OrganizationLan? = null,
            localClient: LocalClientPublication = LocalClientPublication(),
        ): IosPairedClientInstallation {
            val existing = IosClientPairingTarget.openExistingForSimulatorFixture(composition, expectedTarget, containerBase)
            val isNew = existing == null
            val target = existing ?: IosClientPairingTarget.prepareForSimulatorFixture(
                composition = composition,
                expectedTarget = expectedTarget,
                containerBase = containerBase,
                scope = scope,
                deviceName = deviceName,
                deviceId = explicitDeviceId,
            ).also {
                it.recordApprovedMasterPin(
                    masterDeviceId = approvedMasterDeviceId,
                    masterPeerId = approvedMasterPeerId,
                    masterFingerprint = approvedMasterFingerprint,
                    masterDeviceName = approvedMasterDeviceName,
                )
            }
            val access = target.asJournalAccess()
            val credOwner = LocalClientDeviceIdentity(target.scope, target.deviceId)
            val intentOwner = LocalClientIdentity(target.scope, actorId, target.deviceId)
            val credJournalId = iosProfileKeyId(composition, "client-cred-${target.allocationId.value}")
            val intentJournalId = iosProfileKeyId(composition, "client-intent-${target.allocationId.value}-${actorId.value}")
            val credJournal = if (isNew) {
                IosEncryptedClientCredentialJournal.createNewForSimulatorFixture(credOwner, access, target.storageKey, credJournalId)
            } else {
                IosEncryptedClientCredentialJournal.openExistingForSimulatorFixture(credOwner, access, target.storageKey, credJournalId)
            }
            val intentJournal = if (isNew) {
                IosEncryptedClientIntentJournal.createNewForSimulatorFixture(intentOwner, access, target.storageKey, intentJournalId)
            } else {
                IosEncryptedClientIntentJournal.openExistingForSimulatorFixture(intentOwner, access, target.storageKey, intentJournalId)
            }
            val runtime = IosLocalClientBranchRuntime.composeForSimulatorFixture(
                scope = target.scope,
                deviceId = target.deviceId,
                assertNamespaceContinuity = target::assertContinuity,
                closeClientNamespace = target::close,
                sdkIdentity = target.sdkIdentity,
                credentialJournal = credJournal,
                compositionMode = composition.mode,
            )
            runtime.attachActorIntentJournal(intentJournal)
            val rpcScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
            val rpcClient = lan?.let {
                IosOriginalRpcClientOwner(
                    scope = rpcScope,
                    appId = target.appId,
                    deviceName = target.deviceName,
                    lan = it,
                    approvedMasterFingerprint = requireNotNull(target.approvedMasterFingerprint),
                )
            }
            return IosPairedClientInstallation(target, runtime, localClient, rpcScope, rpcClient)
        }
    }
}
