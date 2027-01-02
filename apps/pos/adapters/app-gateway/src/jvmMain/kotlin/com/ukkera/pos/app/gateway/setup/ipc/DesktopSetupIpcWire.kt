package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalLanPairingCourierView
import com.ukkera.pos.app.setup.LocalLanPairingInviteV1
import com.ukkera.pos.app.setup.LocalPendingEmployeeRegistrationView
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupQuickBranchInput
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.app.setup.LocalSetupBranchReview
import com.ukkera.pos.app.setup.LocalSetupCompanyReview
import com.ukkera.pos.app.setup.LocalSetupCompanyView
import com.ukkera.pos.app.setup.LocalSetupDefinitionReview
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionOutcome
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionStage
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissionView
import com.ukkera.pos.app.setup.LocalSetupDeviceAdmissions
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentStage
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollmentView
import com.ukkera.pos.app.setup.LocalSetupEmployeeEnrollments
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicies
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyOutcome
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyStage
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyTarget
import com.ukkera.pos.app.setup.LocalSetupEmployeePolicyView
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceMasterOriginalView
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingRole
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingStage
import com.ukkera.pos.app.setup.LocalSetupFreshDevicePairingView
import com.ukkera.pos.app.setup.LocalSetupFreshDeviceTargetInput
import com.ukkera.pos.app.setup.LocalSetupLanEndpoint
import com.ukkera.pos.app.setup.LocalSetupLanNetwork
import com.ukkera.pos.app.setup.LocalSetupLanDiscoveredMaster
import com.ukkera.pos.app.setup.LocalSetupLanInput
import com.ukkera.pos.app.setup.LocalSetupLanRole
import com.ukkera.pos.app.setup.LocalSetupLanStatus
import com.ukkera.pos.app.setup.LocalSetupLanView
import com.ukkera.pos.app.setup.LocalSetupLanWorkflow
import com.ukkera.pos.app.setup.LocalSetupMaintenanceOutcome
import com.ukkera.pos.app.setup.LocalSetupMaintenanceView
import com.ukkera.pos.app.setup.LocalSetupMasterBackupEntry
import com.ukkera.pos.app.setup.LocalSetupMasterBackupOutcome
import com.ukkera.pos.app.setup.LocalSetupMasterBackupView
import com.ukkera.pos.app.setup.LocalSetupNativeView
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentKind
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentOutcome
import com.ukkera.pos.app.setup.LocalSetupPairingDocumentView
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupReceiptView
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalBranchInstallationWireV2
import com.ukkera.pos.security.LocalCompanyHeadPurposeV1
import com.ukkera.pos.security.LocalDevicePairingChallenge
import com.ukkera.pos.security.LocalDevicePairingDefinition
import com.ukkera.pos.security.LocalDevicePairingMasterTransfer
import com.ukkera.pos.security.LocalDevicePairingPhase
import com.ukkera.pos.security.LocalDevicePairingPossession
import com.ukkera.pos.security.LocalDevicePairingReference
import com.ukkera.pos.security.LocalDevicePairingSdkIdentityV2
import com.ukkera.pos.security.LocalDevicePairingTargetPhase
import com.ukkera.pos.security.LocalDevicePairingTargetReference
import com.ukkera.pos.security.LocalDevicePairingUnsignedRetirement
import com.ukkera.pos.security.LocalEmployeeEnrollmentDefinition
import com.ukkera.pos.security.LocalEmployeeEnrollmentPhase
import com.ukkera.pos.security.LocalEmployeeEnrollmentReference
import com.ukkera.pos.security.LocalEmployeePolicyActivationDefinition
import com.ukkera.pos.security.LocalEmployeePolicyActivationPhase
import com.ukkera.pos.security.LocalEmployeePolicyActivationReference
import com.ukkera.pos.security.LocalMasterSdkOriginal
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedKeyProtectionV1
import com.ukkera.pos.rpc.LocalSetupPolicyTransferV1
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Base64
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Desktop setup console wire (D5): the UI process drives the Master service's own setup
 * coordinator. The service re-runs every constructor check on decode and every effect still needs
 * the service-side native owner and named head/installer secrets. Secrets never enter JSON text:
 * they travel as trailing UTF-16 frames that are cleared after use.
 */
internal object DesktopSetupIpcWire {
    const val VERSION: Int = 1
    private const val MAXIMUM_JSON_BYTES = 8 * 1024 * 1024
    private const val MAXIMUM_SECRETS = 4
    private const val MAXIMUM_SECRET_CHARS = 256
    val json: Json = Json { classDiscriminator = "t"; encodeDefaults = false; ignoreUnknownKeys = false }

    /** One frame: JSON message plus zero or more secret buffers owned by the receiver. */
    class Frame(val message: IpcMessage, val secrets: List<CharArray> = emptyList()) {
        fun clear() { secrets.forEach { it.fill('\u0000') } }
        fun secret(index: Int): CharArray = secrets[index]
    }

    fun estimateBytes(frame: Frame): Long {
        val text = json.encodeToString(IpcMessage.serializer(), frame.message).encodeToByteArray()
        require(text.size <= MAXIMUM_JSON_BYTES && frame.secrets.size <= MAXIMUM_SECRETS)
        var total = 12L + text.size.toLong()
        frame.secrets.forEach { secret ->
            require(secret.size <= MAXIMUM_SECRET_CHARS)
            total += 4L + secret.size.toLong() * 2L
        }
        return total
    }

    fun write(out: DataOutputStream, frame: Frame) {
        val text = json.encodeToString(IpcMessage.serializer(), frame.message).encodeToByteArray()
        require(text.size <= MAXIMUM_JSON_BYTES && frame.secrets.size <= MAXIMUM_SECRETS)
        synchronized(out) {
            out.writeInt(VERSION); out.writeInt(text.size); out.write(text)
            out.writeInt(frame.secrets.size)
            frame.secrets.forEach { secret ->
                require(secret.size <= MAXIMUM_SECRET_CHARS)
                out.writeInt(secret.size); secret.forEach { out.writeChar(it.code) }
            }
            out.flush()
        }
    }

    fun read(input: DataInputStream): Frame {
        require(input.readInt() == VERSION)
        val size = input.readInt(); require(size in 1..MAXIMUM_JSON_BYTES)
        val text = ByteArray(size).also(input::readFully)
        val count = input.readInt(); require(count in 0..MAXIMUM_SECRETS)
        val secrets = ArrayList<CharArray>(count)
        try {
            repeat(count) {
                val length = input.readInt(); require(length in 0..MAXIMUM_SECRET_CHARS)
                secrets += CharArray(length) { input.readChar() }
            }
            return Frame(json.decodeFromString(IpcMessage.serializer(), text.decodeToString()), secrets)
        } catch (failure: Throwable) {
            secrets.forEach { it.fill('\u0000') }; throw failure
        }
    }

    fun bytes(value: String?): ByteArray? = value?.let { Base64.getDecoder().decode(it) }
    fun text(value: ByteArray?): String? = value?.let { Base64.getEncoder().encodeToString(it) }
}

@Serializable
internal sealed class IpcMessage {
    /** Additive, opt-in local employee console. No credential/native capability is serialized. */
    @Serializable @SerialName("employee-request-v1") data class EmployeeRequest(
        val requestId: Long, val session: String?, val method: String,
        val payload: kotlinx.serialization.json.JsonElement, val secretCount: Int = 0,
    ) : IpcMessage()
    @Serializable @SerialName("employee-reply-v1") data class EmployeeReply(
        val requestId: Long, val session: String?, val payload: kotlinx.serialization.json.JsonElement? = null,
        val problem: String? = null,
    ) : IpcMessage()
    /** Sent only after an explicit v1 command (`observeEmployeeChangesV1`) opts this peer into live branch change notifications. */
    @Serializable @SerialName("employee-branch-change-v1") data class EmployeeBranchChange(
        val session: String,
        val sequence: Long,
    ) : IpcMessage()

    /** Service -> UI: the exact composition profile of the service-owned coordinator. */
    @Serializable @SerialName("hello") data class Hello(val trainingSlot: String? = null, val master: Boolean, val employeeProtocol: Int? = null) : IpcMessage()
    @Serializable @SerialName("view") data class View(val view: IpcView) : IpcMessage()
    /** Sent only after an explicit v1 command opts this peer into the additive LAN extension. */
    @Serializable @SerialName("lan-discovery-v2") data class LanDiscoveryV2(val lan: IpcLanDiscoveryV2) : IpcMessage()
    /** Service -> UI: the coordinator asks the UI owner to pick/write a pairing document. */
    @Serializable @SerialName("doc-import") data class DocumentImport(val id: Long, val kind: String) : IpcMessage()
    @Serializable @SerialName("doc-export") data class DocumentExport(val id: Long, val kind: String, val bytes: String) : IpcMessage()
    /** UI -> service document replies; bytes only, never authority. */
    @Serializable @SerialName("doc-imported") data class DocumentImported(val id: Long, val outcome: String, val bytes: String? = null) : IpcMessage()
    @Serializable @SerialName("doc-exported") data class DocumentExported(val id: Long, val outcome: String) : IpcMessage()
    /** UI -> service intent. Secrets referenced by [secretCount] travel in the frame's secret section. */
    @Serializable @SerialName("cmd") data class Command(
        val method: String,
        val id: String? = null,
        val text: String? = null,
        val text2: String? = null,
        val number: Long? = null,
        val kind: String? = null,
        val payload: String? = null,
        val newCompany: IpcNewCompany? = null,
        val quickBranch: IpcQuickBranch? = null,
        val actions: List<String>? = null,
        val policyTarget: IpcPolicyTarget? = null,
        val freshTarget: IpcFreshTargetInput? = null,
        val lan: IpcLanInput? = null,
        val endpoint: IpcEndpoint? = null,
        val secretCount: Int = 0,
    ) : IpcMessage()
}

@Serializable internal data class IpcNewCompany(val companyName: String, val installerName: String, val installerLogin: String,
    val headName: String, val headLogin: String, val protection: String)
@Serializable internal data class IpcQuickBranch(
    val branchName: String,
    val businessType: String,
    val currencyCode: String,
    val taxRatePercent: String,
    val ownerDisplayName: String,
    val ownerLogin: String,
    val protection: String,
    val initialOperatingMode: String = LocalBranchOperatingMode.TEAM.name,
    val ownerOnboardingCompleted: Boolean = false,
) {
    fun value() = LocalSetupQuickBranchInput(
        branchName = branchName,
        businessType = LocalBusinessType.valueOf(businessType),
        currencyCode = currencyCode,
        taxRatePercent = taxRatePercent,
        ownerDisplayName = ownerDisplayName,
        ownerLogin = ownerLogin,
        protection = SelfOwnedKeyProtectionV1.valueOf(protection),
        initialOperatingMode = LocalBranchOperatingMode.valueOf(initialOperatingMode),
        ownerOnboardingCompleted = ownerOnboardingCompleted,
    )
    companion object {
        fun of(i: LocalSetupQuickBranchInput) = IpcQuickBranch(
            branchName = i.branchName,
            businessType = i.businessType.name,
            currencyCode = i.currencyCode,
            taxRatePercent = i.taxRatePercent,
            ownerDisplayName = i.ownerDisplayName,
            ownerLogin = i.ownerLogin,
            protection = i.protection.name,
            initialOperatingMode = i.initialOperatingMode.name,
            ownerOnboardingCompleted = i.ownerOnboardingCompleted,
        )
    }
}
@Serializable internal data class IpcPendingRegistration(
    val requestId: String,
    val login: String,
    val displayName: String,
    val requestedRole: String,
    val requestedActions: List<String>,
    val sourceDeviceName: String,
    val status: String,
) {
    fun value() = LocalPendingEmployeeRegistrationView(
        requestId = DomainId(requestId),
        login = login,
        displayName = displayName,
        requestedRole = LocalEmployeeRolePreset.valueOf(requestedRole),
        requestedActions = requestedActions.map { SecurityAction.valueOf(it) }.toSet(),
        sourceDeviceName = sourceDeviceName,
        status = LocalSelfRegistrationStatus.valueOf(status),
    )
    companion object {
        fun of(v: LocalPendingEmployeeRegistrationView) = IpcPendingRegistration(
            requestId = v.requestId.value,
            login = v.login,
            displayName = v.displayName,
            requestedRole = v.requestedRole.name,
            requestedActions = v.requestedActions.map { it.name }.sorted(),
            sourceDeviceName = v.sourceDeviceName,
            status = v.status.name,
        )
    }
}
@Serializable internal data class IpcBranchRegistrationInfo(
    val branchName: String,
    val companyName: String,
    val businessType: String = LocalBusinessType.RETAIL.name,
    val currencyCode: String = "EGP",
) {
    fun value() = LocalBranchRegistrationInfoV1(
        branchName = branchName,
        companyName = companyName,
        businessType = LocalBusinessType.valueOf(businessType),
        currencyCode = currencyCode,
    )
    companion object {
        fun of(v: LocalBranchRegistrationInfoV1) = IpcBranchRegistrationInfo(
            branchName = v.branchName,
            companyName = v.companyName,
            businessType = v.businessType.name,
            currencyCode = v.currencyCode,
        )
    }
}

@Serializable internal data class IpcScope(val organizationId: String, val companyId: String, val branchId: String) {
    fun value() = BranchScope(DomainId(organizationId), DomainId(companyId), DomainId(branchId))
    companion object { fun of(s: BranchScope) = IpcScope(s.organizationId.value, s.companyId.value, s.branchId.value) }
}
@Serializable internal data class IpcPolicyTarget(val scope: IpcScope, val actorId: String, val expectedPolicyRevision: Long) {
    fun value() = LocalSetupEmployeePolicyTarget(scope.value(), DomainId(actorId), Revision(expectedPolicyRevision))
    companion object { fun of(t: LocalSetupEmployeePolicyTarget) = IpcPolicyTarget(IpcScope.of(t.scope), t.actorId.value, t.expectedPolicyRevision.value) }
}
@Serializable internal data class IpcFreshTargetInput(val scope: IpcScope, val capabilities: List<String>, val appId: String, val deviceName: String) {
    fun value() = LocalSetupFreshDeviceTargetInput(scope.value(), capabilities.toSet(), appId, deviceName)
    companion object { fun of(i: LocalSetupFreshDeviceTargetInput) = IpcFreshTargetInput(IpcScope.of(i.scope), i.capabilities.sorted(), i.appId, i.deviceName) }
}
@Serializable internal data class IpcLanInput(val allowedSubnets: List<String>, val interfaceName: String, val localAddress: String,
    val listenPort: Int, val credentialAction: String? = null, val workflow: String, val actorIntentAction: String? = null) {
    fun value(advertiseHost: Boolean = false) = LocalSetupLanInput(allowedSubnets, interfaceName, localAddress, listenPort,
        credentialAction?.let { LocalPairedDeviceCredentialJournalAction.valueOf(it) }, LocalSetupLanWorkflow.valueOf(workflow),
        actorIntentAction?.let { LocalPairedDeviceCredentialJournalAction.valueOf(it) }, advertiseHost)
    companion object { fun of(i: LocalSetupLanInput) = IpcLanInput(i.allowedSubnets, i.interfaceName, i.localAddress, i.listenPort,
        i.credentialAction?.name, i.workflow.name, i.actorIntentAction?.name) }
}
@Serializable internal data class IpcEndpoint(val address: String, val port: Int) {
    fun value() = LocalSetupLanEndpoint(address, port)
}

/** Display projection of [LocalSetupView]; security DATA travels in its own canonical codec. */
@Serializable
internal data class IpcView(
    val phase: String, val work: String? = null, val locked: Boolean = false,
    val companyReview: IpcCompanyReview? = null, val company: IpcCompany? = null, val branchReview: IpcBranchReview? = null,
    val native: IpcNative? = null, val receipt: IpcReceipt? = null, val firstAccountHeadLogin: String? = null,
    val definitionReview: IpcDefinitionReview? = null, val problem: String? = null, val lifecycleStopped: Boolean = false,
    val nativeProblem: String? = null, val localClientConnected: Boolean = false, val localClientConnectionAvailable: Boolean = false,
    val firstClientEnrollmentAvailable: Boolean = false, val firstClientEnrollmentContinuationAvailable: Boolean = false,
    val employeeEnrollments: IpcEnrollments? = null, val employeeEnrollment: IpcEnrollment? = null,
    val employeePolicies: IpcPolicies? = null, val employeePolicy: IpcPolicy? = null,
    val deviceAdmissions: IpcAdmissions? = null, val deviceAdmission: IpcAdmission? = null,
    val freshDevicePairing: IpcPairing? = null, val lan: IpcLan = IpcLan(), val lifecycleStopPending: Boolean = false,
    val masterBackups: IpcMasterBackups? = null,
    val storageMaintenance: IpcStorageMaintenance? = null,
    val quickOwnerCustodyAvailable: Boolean = false,
    val branchBusinessType: String? = null,
    val pendingEmployeeRegistrations: List<IpcPendingRegistration> = emptyList(),
    val clientRegistrationBranchInfo: IpcBranchRegistrationInfo? = null,
    val clientRegistrationStatus: String? = null,
    val clientRegistrationErrorEn: String? = null,
    val clientRegistrationErrorAr: String? = null,
    val existingLocalRoleState: String = com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE.name,
    val quickStoreProgressStep: Int? = null,
    val branchOperatingMode: String = LocalBranchOperatingMode.TEAM.name,
    val ownerOnboardingCompleted: Boolean = true,
) {
    fun value(): LocalSetupView = LocalSetupView(
        LocalSetupPhase.valueOf(phase), work?.let { LocalSetupWork.valueOf(it) }, locked,
        companyReview?.value(), company?.value(), branchReview?.value(), native?.value(), receipt?.value(), firstAccountHeadLogin,
        definitionReview?.value(), problem?.let { LocalSetupProblem.valueOf(it) }, lifecycleStopped,
        nativeProblem?.let { LocalSetupProblem.valueOf(it) }, localClientConnected, localClientConnectionAvailable,
        firstClientEnrollmentAvailable, firstClientEnrollmentContinuationAvailable,
        employeeEnrollments?.value(), employeeEnrollment?.value(), employeePolicies?.value(), employeePolicy?.value(),
        deviceAdmissions?.value(), deviceAdmission?.value(), freshDevicePairing?.value(), lan.value(), lifecycleStopPending,
        masterBackups?.value(), storageMaintenance?.value(),
        quickOwnerCustodyAvailable = quickOwnerCustodyAvailable,
        branchBusinessType = branchBusinessType?.let { LocalBusinessType.valueOf(it) },
        pendingEmployeeRegistrations = pendingEmployeeRegistrations.map { it.value() },
        clientRegistrationBranchInfo = clientRegistrationBranchInfo?.value(),
        clientRegistrationStatus = clientRegistrationStatus?.let { LocalSelfRegistrationStatus.valueOf(it) },
        clientRegistrationError = if (clientRegistrationErrorEn != null && clientRegistrationErrorAr != null) {
            LocalText(clientRegistrationErrorEn, clientRegistrationErrorAr)
        } else null,
        existingLocalRoleState = runCatching {
            com.ukkera.pos.app.setup.LocalSetupExistingRoleState.valueOf(existingLocalRoleState)
        }.getOrDefault(com.ukkera.pos.app.setup.LocalSetupExistingRoleState.NONE),
        quickStoreProgressStep = quickStoreProgressStep,
        branchOperatingMode = runCatching {
            LocalBranchOperatingMode.valueOf(branchOperatingMode)
        }.getOrDefault(LocalBranchOperatingMode.TEAM),
        ownerOnboardingCompleted = ownerOnboardingCompleted,
    )

    companion object {
        fun of(v: LocalSetupView) = IpcView(v.phase.name, v.work?.name, v.locked, v.companyReview?.let(IpcCompanyReview::of),
            v.company?.let(IpcCompany::of), v.branchReview?.let(IpcBranchReview::of), v.native?.let(IpcNative::of),
            v.receipt?.let(IpcReceipt::of), v.firstAccountHeadLogin, v.definitionReview?.let(IpcDefinitionReview::of),
            v.problem?.name, v.lifecycleStopped, v.nativeProblem?.name, v.localClientConnected, v.localClientConnectionAvailable,
            v.firstClientEnrollmentAvailable, v.firstClientEnrollmentContinuationAvailable,
            v.employeeEnrollments?.let(IpcEnrollments::of), v.employeeEnrollment?.let(IpcEnrollment::of),
            v.employeePolicies?.let(IpcPolicies::of), v.employeePolicy?.let(IpcPolicy::of),
            v.deviceAdmissions?.let(IpcAdmissions::of), v.deviceAdmission?.let(IpcAdmission::of),
            v.freshDevicePairing?.let(IpcPairing::of), IpcLan.of(v.lan), v.lifecycleStopPending,
            v.masterBackups?.let(IpcMasterBackups::of), v.storageMaintenance?.let(IpcStorageMaintenance::of),
            v.quickOwnerCustodyAvailable, v.branchBusinessType?.name,
            v.pendingEmployeeRegistrations.map(IpcPendingRegistration::of),
            v.clientRegistrationBranchInfo?.let(IpcBranchRegistrationInfo::of),
            v.clientRegistrationStatus?.name,
            v.clientRegistrationError?.english,
            v.clientRegistrationError?.arabic,
            v.existingLocalRoleState.name,
            v.quickStoreProgressStep,
            v.branchOperatingMode.name,
            v.ownerOnboardingCompleted)
    }
}

private fun id(value: String) = DomainId(value)
private fun ids(values: List<String>) = values.map(::DomainId).toSet()
private fun idList(values: Set<DomainId>) = values.map { it.value }.sorted()

@Serializable internal data class IpcCompanyReview(val reviewId: String, val companyName: String, val installerName: String,
    val installerLogin: String, val headName: String, val headLogin: String, val rootFingerprint: String, val organizationId: String,
    val companyId: String, val headAuthorityId: String, val headEnrollmentId: String, val protection: String, val purposes: List<String>) {
    fun value() = LocalSetupCompanyReview(id(reviewId), companyName, installerName, installerLogin, headName, headLogin,
        rootFingerprint, id(organizationId), id(companyId), id(headAuthorityId), id(headEnrollmentId),
        SelfOwnedKeyProtectionV1.valueOf(protection), purposes.map { LocalCompanyHeadPurposeV1.valueOf(it) }.toSet())
    companion object { fun of(r: LocalSetupCompanyReview) = IpcCompanyReview(r.reviewId.value, r.companyName, r.installerName,
        r.installerLogin, r.headName, r.headLogin, r.rootFingerprint, r.organizationId.value, r.companyId.value,
        r.headAuthorityId.value, r.headEnrollmentId.value, r.protection.name, r.purposes.map { it.name }.sorted()) }
}

@Serializable internal data class IpcCompany(val companyName: String, val installerName: String, val installerLogin: String,
    val headName: String, val headLogin: String, val rootFingerprint: String, val organizationId: String, val companyId: String,
    val protection: String, val headAuthorityId: String, val headEnrollmentId: String, val headEnabled: Boolean,
    val enabledHeadPurposes: List<String>) {
    fun value() = LocalSetupCompanyView(companyName, installerName, installerLogin, headName, headLogin, rootFingerprint,
        id(organizationId), id(companyId), SelfOwnedKeyProtectionV1.valueOf(protection), id(headAuthorityId), id(headEnrollmentId),
        headEnabled, enabledHeadPurposes.map { LocalCompanyHeadPurposeV1.valueOf(it) }.toSet())
    companion object { fun of(c: LocalSetupCompanyView) = IpcCompany(c.companyName, c.installerName, c.installerLogin, c.headName,
        c.headLogin, c.rootFingerprint, c.organizationId.value, c.companyId.value, c.protection.name, c.headAuthorityId.value,
        c.headEnrollmentId.value, c.headEnabled, c.enabledHeadPurposes.map { it.name }.sorted()) }
}

@Serializable internal data class IpcBranchReview(val reviewId: String, val branchName: String, val rootFingerprint: String,
    val organizationId: String, val companyId: String, val branchId: String, val allocationId: String, val installationId: String,
    val deviceId: String, val firstActorId: String, val protection: String) {
    fun value() = LocalSetupBranchReview(id(reviewId), branchName, rootFingerprint, id(organizationId), id(companyId), id(branchId),
        id(allocationId), id(installationId), id(deviceId), id(firstActorId), SelfOwnedKeyProtectionV1.valueOf(protection))
    companion object { fun of(b: LocalSetupBranchReview) = IpcBranchReview(b.reviewId.value, b.branchName, b.rootFingerprint,
        b.organizationId.value, b.companyId.value, b.branchId.value, b.allocationId.value, b.installationId.value, b.deviceId.value,
        b.firstActorId.value, b.protection.name) }
}

@Serializable internal data class IpcNative(val branchName: String, val organizationId: String, val companyId: String,
    val branchId: String, val allocationId: String, val installationId: String, val deviceId: String, val firstActorId: String,
    val targetFingerprint: String, val nativeBindingDigest: String, val protection: String) {
    fun value() = LocalSetupNativeView(branchName, id(organizationId), id(companyId), id(branchId), id(allocationId),
        id(installationId), id(deviceId), id(firstActorId), targetFingerprint, nativeBindingDigest, SelfOwnedKeyProtectionV1.valueOf(protection))
    companion object { fun of(n: LocalSetupNativeView) = IpcNative(n.branchName, n.organizationId.value, n.companyId.value,
        n.branchId.value, n.allocationId.value, n.installationId.value, n.deviceId.value, n.firstActorId.value,
        n.targetFingerprint, n.nativeBindingDigest, n.protection.name) }
}

@Serializable internal data class IpcReceipt(val originalRequestId: String, val issuedAttemptId: String, val installationId: String,
    val branchId: String, val definitionDigest: String, val receiptDigest: String, val genesisDigest: String) {
    fun value() = LocalSetupReceiptView(id(originalRequestId), id(issuedAttemptId), id(installationId), id(branchId),
        definitionDigest, receiptDigest, genesisDigest)
    companion object { fun of(r: LocalSetupReceiptView) = IpcReceipt(r.originalRequestId.value, r.issuedAttemptId.value,
        r.installationId.value, r.branchId.value, r.definitionDigest, r.receiptDigest, r.genesisDigest) }
}

/** The snapshot travels as its canonical definition bytes; the UI only displays the decoded DATA. */
@Serializable internal data class IpcDefinitionReview(val reviewId: String, val snapshot: String, val headLogin: String) {
    fun value() = LocalSetupDefinitionReview(id(reviewId),
        requireNotNull(LocalBranchInstallationWireV2.decodeDefinition(requireNotNull(DesktopSetupIpcWire.bytes(snapshot)))), headLogin)
    companion object { fun of(r: LocalSetupDefinitionReview) = IpcDefinitionReview(r.reviewId.value,
        requireNotNull(DesktopSetupIpcWire.text(r.snapshot.copyWireBytes())), r.headLogin) }
}

@Serializable internal data class IpcEnrollmentReference(val originalActionId: String, val originalRequestId: String,
    val actorId: String, val phase: String) {
    fun value() = LocalEmployeeEnrollmentReference(id(originalActionId), id(originalRequestId), id(actorId), LocalEmployeeEnrollmentPhase.valueOf(phase))
    companion object { fun of(r: LocalEmployeeEnrollmentReference) = IpcEnrollmentReference(r.originalActionId.value,
        r.originalRequestId.value, r.actorId.value, r.phase.name) }
}

@Serializable internal data class IpcEnrollments(val originals: List<IpcEnrollmentReference>, val newDefinitionAvailable: Boolean) {
    fun value() = LocalSetupEmployeeEnrollments(originals.map { it.value() }, newDefinitionAvailable)
    companion object { fun of(e: LocalSetupEmployeeEnrollments) = IpcEnrollments(e.originals.map(IpcEnrollmentReference::of), e.newDefinitionAvailable) }
}

@Serializable internal data class IpcEnrollment(val reviewId: String, val originalRequestId: String, val actorId: String,
    val scope: IpcScope, val admittedDeviceIds: List<String>, val stage: String, val originalActionId: String? = null,
    val nativePhase: String? = null, val requested: String? = null, val companyName: String? = null, val headName: String? = null,
    val headLogin: String? = null, val rootFingerprint: String? = null, val serviceProblem: String? = null,
    val firstJournalEnrollmentAvailable: Boolean = false) {
    fun value() = LocalSetupEmployeeEnrollmentView(id(reviewId), id(originalRequestId), id(actorId), scope.value(), ids(admittedDeviceIds),
        LocalSetupEmployeeEnrollmentStage.valueOf(stage), originalActionId?.let(::id), nativePhase?.let { LocalEmployeeEnrollmentPhase.valueOf(it) },
        requested?.let { LocalEmployeeEnrollmentDefinition.decode(requireNotNull(DesktopSetupIpcWire.bytes(it))) },
        companyName, headName, headLogin, rootFingerprint, serviceProblem?.let { LocalServiceProblem.valueOf(it) }, firstJournalEnrollmentAvailable)
    companion object { fun of(e: LocalSetupEmployeeEnrollmentView) = IpcEnrollment(e.reviewId.value, e.originalRequestId.value,
        e.actorId.value, IpcScope.of(e.scope), idList(e.admittedDeviceIds), e.stage.name, e.originalActionId?.value, e.nativePhase?.name,
        DesktopSetupIpcWire.text(e.requested?.copyWireBytes()), e.companyName, e.headName, e.headLogin, e.rootFingerprint,
        e.serviceProblem?.name, e.firstJournalEnrollmentAvailable) }
}

@Serializable internal data class IpcPolicyReference(val originalActionId: String, val originalRequestId: String,
    val actorId: String, val phase: String) {
    fun value() = LocalEmployeePolicyActivationReference(id(originalActionId), id(originalRequestId), id(actorId),
        LocalEmployeePolicyActivationPhase.valueOf(phase))
    companion object { fun of(r: LocalEmployeePolicyActivationReference) = IpcPolicyReference(r.originalActionId.value,
        r.originalRequestId.value, r.actorId.value, r.phase.name) }
}

@Serializable internal data class IpcPolicies(val originals: List<IpcPolicyReference>, val newDefinitionAvailable: Boolean,
    val suggestedTarget: IpcPolicyTarget? = null) {
    fun value() = LocalSetupEmployeePolicies(originals.map { it.value() }, newDefinitionAvailable, suggestedTarget?.value())
    companion object { fun of(p: LocalSetupEmployeePolicies) = IpcPolicies(p.originals.map(IpcPolicyReference::of),
        p.newDefinitionAvailable, p.suggestedTarget?.let(IpcPolicyTarget::of)) }
}

@Serializable internal data class IpcPolicy(val reviewId: String, val originalRequestId: String, val scope: IpcScope, val stage: String,
    val actorId: String? = null, val suggestedTarget: IpcPolicyTarget? = null, val originalActionId: String? = null,
    val nativePhase: String? = null, val submittedPolicy: String? = null, val requested: String? = null,
    val companyName: String? = null, val headName: String? = null, val headLogin: String? = null, val rootFingerprint: String? = null,
    val headAuthorityId: String? = null, val headEnrollmentId: String? = null, val authorityDigest: String? = null,
    val outcome: String? = null, val eventId: String? = null) {
    fun value() = LocalSetupEmployeePolicyView(id(reviewId), id(originalRequestId), scope.value(), LocalSetupEmployeePolicyStage.valueOf(stage),
        actorId?.let(::id), suggestedTarget?.value(), originalActionId?.let(::id),
        nativePhase?.let { LocalEmployeePolicyActivationPhase.valueOf(it) }, submittedPolicy?.let(LocalSetupPolicyTransferV1::decodePolicy),
        requested?.let { LocalEmployeePolicyActivationDefinition.decode(requireNotNull(DesktopSetupIpcWire.bytes(it))) },
        companyName, headName, headLogin, rootFingerprint, headAuthorityId?.let(::id), headEnrollmentId?.let(::id), authorityDigest,
        outcome?.let { LocalSetupEmployeePolicyOutcome.valueOf(it) }, eventId?.let(::id))
    companion object { fun of(p: LocalSetupEmployeePolicyView) = IpcPolicy(p.reviewId.value, p.originalRequestId.value,
        IpcScope.of(p.scope), p.stage.name, p.actorId?.value, p.suggestedTarget?.let(IpcPolicyTarget::of), p.originalActionId?.value,
        p.nativePhase?.name, p.submittedPolicy?.let(LocalSetupPolicyTransferV1::encodePolicy),
        DesktopSetupIpcWire.text(p.requested?.copyWireBytes()), p.companyName, p.headName, p.headLogin, p.rootFingerprint,
        p.headAuthorityId?.value, p.headEnrollmentId?.value, p.authorityDigest, p.outcome?.name, p.eventId?.value) }
}

@Serializable internal data class IpcPairingReference(val originalActionId: String, val originalRequestId: String,
    val deviceId: String, val keyId: String, val phase: String) {
    fun value() = LocalDevicePairingReference(id(originalActionId), id(originalRequestId), id(deviceId), id(keyId), LocalDevicePairingPhase.valueOf(phase))
    companion object { fun of(r: LocalDevicePairingReference) = IpcPairingReference(r.originalActionId.value,
        r.originalRequestId.value, r.deviceId.value, r.keyId.value, r.phase.name) }
}

@Serializable internal data class IpcAdmissions(val originals: List<IpcPairingReference>, val unresolvedActionId: String? = null) {
    fun value() = LocalSetupDeviceAdmissions(originals.map { it.value() }, unresolvedActionId?.let(::id))
    companion object { fun of(a: LocalSetupDeviceAdmissions) = IpcAdmissions(a.originals.map(IpcPairingReference::of), a.unresolvedActionId?.value) }
}

@Serializable internal data class IpcAdmission(val reviewId: String, val originalActionId: String, val originalRequestId: String,
    val deviceId: String, val keyId: String, val stage: String, val nativePhase: String? = null, val requested: String? = null,
    val companyName: String? = null, val headName: String? = null, val headLogin: String? = null, val rootFingerprint: String? = null,
    val challengeDigest: String? = null, val authorityDigest: String? = null, val headAttempted: Boolean = false,
    val admissionAttempted: Boolean = false, val outcome: String? = null, val eventId: String? = null) {
    fun value() = LocalSetupDeviceAdmissionView(id(reviewId), id(originalActionId), id(originalRequestId), id(deviceId), id(keyId),
        LocalSetupDeviceAdmissionStage.valueOf(stage), nativePhase?.let { LocalDevicePairingPhase.valueOf(it) },
        requested?.let { LocalDevicePairingDefinition.decode(requireNotNull(DesktopSetupIpcWire.bytes(it))) },
        companyName, headName, headLogin, rootFingerprint, challengeDigest, authorityDigest, headAttempted, admissionAttempted,
        outcome?.let { LocalSetupDeviceAdmissionOutcome.valueOf(it) }, eventId?.let(::id))
    companion object { fun of(a: LocalSetupDeviceAdmissionView) = IpcAdmission(a.reviewId.value, a.originalActionId.value,
        a.originalRequestId.value, a.deviceId.value, a.keyId.value, a.stage.name, a.nativePhase?.name,
        DesktopSetupIpcWire.text(a.requested?.copyWireBytes()), a.companyName, a.headName, a.headLogin, a.rootFingerprint,
        a.challengeDigest, a.authorityDigest, a.headAttempted, a.admissionAttempted, a.outcome?.name, a.eventId?.value) }
}

@Serializable internal data class IpcTargetReference(val originalPreparationId: String, val deviceId: String, val keyId: String,
    val phase: String, val originalResponseId: String? = null, val originalPairingActionId: String? = null,
    val challengeDigest: String? = null, val originalSdkAcquisitionId: String? = null, val sdkIdentityDigest: String? = null) {
    fun value() = LocalDevicePairingTargetReference(id(originalPreparationId), id(deviceId), id(keyId),
        LocalDevicePairingTargetPhase.valueOf(phase), originalResponseId?.let(::id), originalPairingActionId?.let(::id),
        challengeDigest?.let(::PayloadDigest), originalSdkAcquisitionId?.let(::id), sdkIdentityDigest?.let(::PayloadDigest))
    companion object { fun of(r: LocalDevicePairingTargetReference) = IpcTargetReference(r.originalPreparationId.value, r.deviceId.value,
        r.keyId.value, r.phase.name, r.originalResponseId?.value, r.originalPairingActionId?.value, r.challengeDigest?.value,
        r.originalSdkAcquisitionId?.value, r.sdkIdentityDigest?.value) }
}

@Serializable internal data class IpcMasterOriginal(val originalRequestId: String, val originalActionId: String? = null,
    val deviceId: String, val keyId: String) {
    fun value() = LocalSetupFreshDeviceMasterOriginalView(id(originalRequestId), originalActionId?.let(::id), id(deviceId), id(keyId))
    companion object { fun of(m: LocalSetupFreshDeviceMasterOriginalView) = IpcMasterOriginal(m.originalRequestId.value,
        m.originalActionId?.value, m.deviceId.value, m.keyId.value) }
}

@Serializable internal data class IpcDocument(val kind: String, val outcome: String, val byteCount: Int? = null) {
    fun value() = LocalSetupPairingDocumentView(LocalSetupPairingDocumentKind.valueOf(kind), LocalSetupPairingDocumentOutcome.valueOf(outcome), byteCount)
    companion object { fun of(d: LocalSetupPairingDocumentView) = IpcDocument(d.kind.name, d.outcome.name, d.byteCount) }
}

@Serializable internal data class IpcReadmissionSelection(val retiredDeviceId: String, val mode: String) {
    fun value() = com.ukkera.pos.app.setup.LocalSetupDeviceReadmissionSelection(id(retiredDeviceId),
        com.ukkera.pos.security.LocalDeviceReadmissionModeV1.valueOf(mode))
    companion object { fun of(s: com.ukkera.pos.app.setup.LocalSetupDeviceReadmissionSelection) =
        IpcReadmissionSelection(s.retiredDeviceId.value, s.mode.name) }
}

@Serializable internal data class IpcLanPairingCourier(
    val active: Boolean = false,
    val inviteCode: String? = null,
    val identityReceivedOnLan: Boolean = false,
    val challengePublishedOnLan: Boolean = false,
    val possessionReceivedOnLan: Boolean = false,
    val approvedMasterPublishedOnLan: Boolean = false,
    val statusEnglish: String? = null,
    val statusArabic: String? = null,
    val statusCaution: Boolean = false,
    val matchCode: String? = null,
    val incomingDeviceName: String? = null,
    val manualHostPortHint: String? = null,
) {
    fun value(): LocalLanPairingCourierView {
        val status = if (statusEnglish != null && statusArabic != null) LocalText(statusEnglish, statusArabic) else null
        return LocalLanPairingCourierView(
            active = active,
            invite = inviteCode?.let { requireNotNull(LocalLanPairingInviteV1.parse(it)) { "Invalid IPC LAN pairing invite" } },
            identityReceivedOnLan = identityReceivedOnLan,
            challengePublishedOnLan = challengePublishedOnLan,
            possessionReceivedOnLan = possessionReceivedOnLan,
            approvedMasterPublishedOnLan = approvedMasterPublishedOnLan,
            statusMessage = status,
            statusCaution = statusCaution,
            matchCode = matchCode,
            incomingDeviceName = incomingDeviceName,
            manualHostPortHint = manualHostPortHint,
        )
    }
    companion object {
        fun of(c: LocalLanPairingCourierView): IpcLanPairingCourier = IpcLanPairingCourier(
            active = c.active,
            inviteCode = c.invite?.toCopyableCode(),
            identityReceivedOnLan = c.identityReceivedOnLan,
            challengePublishedOnLan = c.challengePublishedOnLan,
            possessionReceivedOnLan = c.possessionReceivedOnLan,
            approvedMasterPublishedOnLan = c.approvedMasterPublishedOnLan,
            statusEnglish = c.statusMessage?.english,
            statusArabic = c.statusMessage?.arabic,
            statusCaution = c.statusCaution,
            matchCode = c.matchCode,
            incomingDeviceName = c.incomingDeviceName,
            manualHostPortHint = c.manualHostPortHint,
        )
    }
}

@Serializable internal data class IpcPairing(val reviewId: String, val role: String, val stage: String,
    val targetInput: IpcFreshTargetInput? = null, val originalIntentId: String? = null, val originalRequestId: String? = null,
    val targetReference: IpcTargetReference? = null, val identity: String? = null, val challenge: String? = null,
    val possession: String? = null, val nativePhase: String? = null, val preparationAttempted: Boolean = false,
    val sdkAttempted: Boolean = false, val responseAttempted: Boolean = false, val proofAttempted: Boolean = false,
    val masterOriginals: List<IpcMasterOriginal> = emptyList(), val blockedRequestId: String? = null,
    val document: IpcDocument? = null, val retirement: String? = null, val retirementAttempted: Boolean = false,
    val continuationAttempted: Boolean = false, val responseCycle: Int = 0, val masterTransfer: String? = null,
    val verifiedMaster: String? = null, val readmission: IpcReadmissionSelection? = null,
    val lanCourier: IpcLanPairingCourier? = null) {
    private fun b(value: String?) = value?.let { requireNotNull(DesktopSetupIpcWire.bytes(it)) }
    fun value() = LocalSetupFreshDevicePairingView(id(reviewId), LocalSetupFreshDevicePairingRole.valueOf(role),
        LocalSetupFreshDevicePairingStage.valueOf(stage), targetInput?.value(), originalIntentId?.let(::id),
        originalRequestId?.let(::id), targetReference?.value(), b(identity)?.let(LocalDevicePairingSdkIdentityV2::decode),
        b(challenge)?.let(LocalDevicePairingChallenge::decode), b(possession)?.let(LocalDevicePairingPossession::decode),
        nativePhase?.let { LocalDevicePairingPhase.valueOf(it) }, preparationAttempted, sdkAttempted, responseAttempted,
        proofAttempted, masterOriginals.map { it.value() }, blockedRequestId?.let(::id), document?.value(),
        b(retirement)?.let(LocalDevicePairingUnsignedRetirement::decode), retirementAttempted, continuationAttempted,
        responseCycle, b(masterTransfer)?.let(LocalDevicePairingMasterTransfer::decode), b(verifiedMaster)?.let(LocalMasterSdkOriginal::decode),
        readmission?.value(), lanCourier?.value() ?: LocalLanPairingCourierView())
    companion object {
        private fun t(value: ByteArray?) = DesktopSetupIpcWire.text(value)
        fun of(p: LocalSetupFreshDevicePairingView) = IpcPairing(p.reviewId.value, p.role.name, p.stage.name,
            p.targetInput?.let(IpcFreshTargetInput::of), p.originalIntentId?.value, p.originalRequestId?.value,
            p.targetReference?.let(IpcTargetReference::of), t(p.identity?.copyWireBytes()), t(p.challenge?.copyWireBytes()),
            t(p.possession?.copyWireBytes()), p.nativePhase?.name, p.preparationAttempted, p.sdkAttempted, p.responseAttempted,
            p.proofAttempted, p.masterOriginals.map(IpcMasterOriginal::of), p.blockedRequestId?.value, p.document?.let(IpcDocument::of),
            t(p.retirement?.copyWireBytes()), p.retirementAttempted, p.continuationAttempted, p.responseCycle,
            t(p.masterTransfer?.copyWireBytes()), t(p.verifiedMaster?.copyWireBytes()), p.readmission?.let(IpcReadmissionSelection::of),
            p.lanCourier.takeUnless { it == LocalLanPairingCourierView() }?.let(IpcLanPairingCourier::of))
    }
}

@Serializable internal data class IpcLan(val role: String? = null, val status: String = LocalSetupLanStatus.NOT_ATTACHED.name,
    val endpoint: IpcEndpoint? = null, val hostAvailable: Boolean = false, val clientAvailable: Boolean = false,
    val authenticationAvailable: Boolean = false) {
    fun value() = LocalSetupLanView(role?.let { LocalSetupLanRole.valueOf(it) }, LocalSetupLanStatus.valueOf(status),
        endpoint?.value(), hostAvailable, clientAvailable, authenticationAvailable)
    companion object { fun of(l: LocalSetupLanView) = IpcLan(l.role?.name, l.status.name,
        l.endpoint?.let { IpcEndpoint(it.address, it.port) }, l.hostAvailable, l.clientAvailable, l.authenticationAvailable) }
}

/** The existing v1 LAN encoding remains byte compatible; discovery has an opt-in message. */
@Serializable internal data class IpcLanDiscoveryV2(val networks: List<IpcLanNetwork> = emptyList(),
    val active: Boolean = false, val masters: List<IpcDiscoveredMaster> = emptyList(),
    val reselectionRequired: Boolean = false) {
    fun applyTo(lan: LocalSetupLanView) = lan.copy(networks = networks.map { it.value() }, discoveryActive = active,
        discoveredMasters = masters.map { it.value() }, networkReselectionRequired = reselectionRequired)
    companion object { fun of(lan: LocalSetupLanView) = IpcLanDiscoveryV2(lan.networks.map(IpcLanNetwork::of),
        lan.discoveryActive, lan.discoveredMasters.map(IpcDiscoveredMaster::of), lan.networkReselectionRequired) }
}
@Serializable internal data class IpcLanNetwork(val name: String, val address: String, val subnet: String) {
    fun value() = LocalSetupLanNetwork(name, address, subnet)
    companion object { fun of(n: LocalSetupLanNetwork) = IpcLanNetwork(n.interfaceName, n.localAddress, n.subnet) }
}
@Serializable internal data class IpcDiscoveredMaster(val id: String, val name: String, val fingerprint: String,
    val matchesOriginal: Boolean) {
    fun value() = LocalSetupLanDiscoveredMaster(DomainId(id), name, fingerprint, matchesOriginal)
    companion object { fun of(m: LocalSetupLanDiscoveredMaster) = IpcDiscoveredMaster(m.candidateId.value,
        m.displayName, m.fingerprint, m.matchesOriginalMaster) }
}

@Serializable internal data class IpcMasterBackupEntry(val backupId: String, val sequence: Long, val createdAtEpochMillis: Long,
    val scheduled: Boolean, val schemaVersion: Int, val snapshotBytes: Long) {
    fun value() = LocalSetupMasterBackupEntry(DomainId(backupId), sequence, createdAtEpochMillis, scheduled, schemaVersion, snapshotBytes)
    companion object { fun of(e: LocalSetupMasterBackupEntry) = IpcMasterBackupEntry(e.backupId.value, e.sequence,
        e.createdAtEpochMillis, e.scheduled, e.schemaVersion, e.snapshotBytes) }
}

@Serializable internal data class IpcMasterBackups(val entries: List<IpcMasterBackupEntry> = emptyList(),
    val chainIntact: Boolean? = null, val outcome: String? = null, val outcomeBackupId: String? = null, val reason: String? = null) {
    fun value() = LocalSetupMasterBackupView(entries.map { it.value() }, chainIntact,
        outcome?.let { LocalSetupMasterBackupOutcome.valueOf(it) }, outcomeBackupId?.let(::DomainId),
        reason?.takeIf { it.length <= 64 && it.all { c -> c.isLetterOrDigit() || c == '_' } })
    companion object { fun of(v: LocalSetupMasterBackupView) = IpcMasterBackups(v.entries.map(IpcMasterBackupEntry::of),
        v.chainIntact, v.outcome?.name, v.outcomeBackupId?.value, v.reason) }
}

@Serializable internal data class IpcStorageMaintenance(
    val retentionDays: Int = 90,
    val minimumCursorLagPositions: Long = 4_096L,
    val minimumCursorLagBytes: Long = 4_194_304L,
    val backupChainIntact: Boolean? = null,
    val backupCount: Int = 0,
    val headSequence: Long? = null,
    val effectiveProtectedFloor: Long? = null,
    val eligibleOperationCount: Long = 0L,
    val eligibleRawBytes: Long = 0L,
    val hasActiveHolds: Boolean = false,
    val openOperationalRecordCount: Int = 0,
    val lastRunEpochMillis: Long? = null,
    val lastRunScheduled: Boolean = false,
    val outcome: String? = null,
    val reason: String? = null,
    val compactedOperations: Long? = null,
    val prunedClientSegments: Long? = null,
    val reclaimedClientBytes: Long? = null,
    val clientArchivePruneSupported: Boolean = false,
) {
    fun value() = LocalSetupMaintenanceView(
        retentionDays = retentionDays,
        minimumCursorLagPositions = minimumCursorLagPositions,
        minimumCursorLagBytes = minimumCursorLagBytes,
        backupChainIntact = backupChainIntact,
        backupCount = backupCount,
        headSequence = headSequence,
        effectiveProtectedFloor = effectiveProtectedFloor,
        eligibleOperationCount = eligibleOperationCount,
        eligibleRawBytes = eligibleRawBytes,
        hasActiveHolds = hasActiveHolds,
        openOperationalRecordCount = openOperationalRecordCount,
        lastRunEpochMillis = lastRunEpochMillis,
        lastRunScheduled = lastRunScheduled,
        outcome = outcome?.let { LocalSetupMaintenanceOutcome.valueOf(it) },
        reason = reason?.takeIf { it.length <= 64 && it.all { c -> c.isLetterOrDigit() || c == '_' } },
        compactedOperations = compactedOperations,
        prunedClientSegments = prunedClientSegments,
        reclaimedClientBytes = reclaimedClientBytes,
        clientArchivePruneSupported = clientArchivePruneSupported,
    )
    companion object {
        fun of(v: LocalSetupMaintenanceView) = IpcStorageMaintenance(
            retentionDays = v.retentionDays,
            minimumCursorLagPositions = v.minimumCursorLagPositions,
            minimumCursorLagBytes = v.minimumCursorLagBytes,
            backupChainIntact = v.backupChainIntact,
            backupCount = v.backupCount,
            headSequence = v.headSequence,
            effectiveProtectedFloor = v.effectiveProtectedFloor,
            eligibleOperationCount = v.eligibleOperationCount,
            eligibleRawBytes = v.eligibleRawBytes,
            hasActiveHolds = v.hasActiveHolds,
            openOperationalRecordCount = v.openOperationalRecordCount,
            lastRunEpochMillis = v.lastRunEpochMillis,
            lastRunScheduled = v.lastRunScheduled,
            outcome = v.outcome?.name,
            reason = v.reason,
            compactedOperations = v.compactedOperations,
            prunedClientSegments = v.prunedClientSegments,
            reclaimedClientBytes = v.reclaimedClientBytes,
            clientArchivePruneSupported = v.clientArchivePruneSupported,
        )
    }
}
