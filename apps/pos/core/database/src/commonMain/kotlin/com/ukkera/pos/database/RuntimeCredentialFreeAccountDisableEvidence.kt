package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/** Canonical target BEFORE from the same real writer. No verifier or bearer material is
 * retained. The target's complete original/enrolled reducer and native predecessor plaintext
 * must independently join this digest; this declaration is not account authority. */
@Serializable
internal data class RuntimeCredentialFreeAccountDisableTargetV1(
    val accountBeforeDigest: PayloadDigest,
    val credentialRevision: Revision,
    val accountGeneration: SessionGeneration,
) {
    fun validate(command: LocalAdministrationCommand, authorization: RuntimeCommandAuthorizationSnapshotV1) {
        require(command.action == LocalAdministrationAction.DISABLE_ACCOUNT && command.sessionId == null &&
            command.expectedCredentialRevision == null && command.expectedRevision.value < Long.MAX_VALUE - 1L &&
            credentialRevision.value < Long.MAX_VALUE && accountGeneration.value in 0L until Long.MAX_VALUE - 1L)
        require(command.targetId != authorization.actorId && credentialRevision == Revision(0))
    }

    override fun toString(): String = "RuntimeCredentialFreeAccountDisableTargetV1([REDACTED])"
}

@Serializable
internal data class RuntimeCredentialFreeAccountDisableDependenciesV1(
    val operator: RuntimeCommandAuthorizationDependenciesV1,
    val targetAccount: PayloadDigest,
) {
    override fun toString(): String = "RuntimeCredentialFreeAccountDisableDependenciesV1([REDACTED])"
}

/** A distinct credential-free disable format. The credential-bearing disable reader remains exact.
 * The existing disable reducer changes only the credential-free ACCOUNT and its immutable AUTH_EVENT;
 * native final authorization, both real images and full target history are mandatory. */
@Serializable
internal data class RuntimeCredentialFreeAccountDisableEvidenceV1(
    val schema: String = PROFILE,
    val command: LocalAdministrationCommand,
    val requirement: RuntimeCommandRequirementV1,
    val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeCredentialFreeAccountDisableTargetV1,
    val at: MonotonicMoment,
    val images: List<RuntimeAuthenticationImageV1>,
) {
    val purpose: RuntimeWritePurposeV2 get() = RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(authorization.scope, authorization.actorId, command)
    val dependencies: RuntimeCredentialFreeAccountDisableDependenciesV1 get() = RuntimeCredentialFreeAccountDisableDependenciesV1(
        authorization.dependencies, target.accountBeforeDigest)

    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration =
        buildAccountMutationProtectedFinalDeclaration(command, semanticDigest, authorization, at, ::validate)

    fun validate() = validateAccountMutationEvidenceEnvelope(
        schema, PROFILE, command, requirement, authorization, at, images, MAX_IMAGES,
    ) { target.validate(command, authorization) }

    override fun toString(): String = "RuntimeCredentialFreeAccountDisableEvidenceV1([REDACTED])"

    companion object {
        const val PROFILE: String = "ukkera.runtime-credential-free-account-disable-evidence/v1"
        const val MAX_IMAGES: Int = 2
    }
}

/** Memory-only capture for the existing typed writer. Unsupported counters, existing credentials,
 * service or other-device histories keep their held path; no target seed is invented. */
internal class RuntimeCredentialFreeAccountDisableCapture private constructor(
    private val command: LocalAdministrationCommand,
    private val requirement: RuntimeCommandRequirementV1,
    private val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeCredentialFreeAccountDisableTargetV1,
    private val at: MonotonicMoment,
) {
    val scope: BranchScope get() = authorization.scope
    val actorId: DomainId get() = authorization.actorId
    val requestId: DomainId get() = command.requestId
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(scope, actorId, command)
    val images = mutableListOf<RuntimeAuthenticationImageV1>()

    fun evidence(): RuntimeCredentialFreeAccountDisableEvidenceV1 = RuntimeCredentialFreeAccountDisableEvidenceV1(
        command = command, requirement = requirement, authorization = authorization, target = target,
        at = at, images = images.toList()).also { it.validate() }

    override fun toString(): String = "RuntimeCredentialFreeAccountDisableCapture([REDACTED])"

    companion object {
        fun capture(principal: LocalEmployeePrincipal, facts: RoomLocalAuthorizationFacts,
            permitted: AuthorizedAction, command: LocalAdministrationCommand,
            observed: RoomLocalAuthorizationObservation, event: LocalAuthEvent,
            targetBefore: ProtectedLocalAccount): RuntimeCredentialFreeAccountDisableCapture? {
            val before = targetBefore.state
            if (command.action != LocalAdministrationAction.DISABLE_ACCOUNT || command.sessionId != null ||
                command.expectedCredentialRevision != null || before.scope != principal.scope || before.actorId != command.targetId ||
                !before.enabled || before.actorId == principal.actorId || targetBefore.credential != null ||
                targetBefore.credentialRevision != Revision(0) || before.sessions.isNotEmpty() ||
                before.revision != command.expectedRevision || before.revision.value >= Long.MAX_VALUE - 1L ||
                before.generation.value >= Long.MAX_VALUE - 1L || before.sessions.any {
                    it.deviceId != principal.deviceId || it.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
                }) return null
            val captured = captureAccountMutationAuthorization(
                principal, facts, permitted, command, observed, event, LocalAuthEventKind.ACCOUNT_DISABLED, null,
            )
            val target = RuntimeCredentialFreeAccountDisableTargetV1(
                runtimeAccountMutationDigest(ProtectedLocalSecurityCodec.encodeAccount(targetBefore)),
                targetBefore.credentialRevision, before.generation)
            target.validate(command, captured.snapshot)
            return RuntimeCredentialFreeAccountDisableCapture(command, captured.requirement, captured.snapshot, target, event.at)
        }
    }
}

internal object RuntimeCredentialFreeAccountDisableEvidenceCodec {
    private val codec = RuntimeAccountMutationEvidenceProfileCodec(
        profile = RuntimeCredentialFreeAccountDisableEvidenceV1.PROFILE,
        serializer = RuntimeCredentialFreeAccountDisableEvidenceV1.serializer(),
        dependenciesSerializer = RuntimeCredentialFreeAccountDisableDependenciesV1.serializer(),
        validate = RuntimeCredentialFreeAccountDisableEvidenceV1::validate,
        dependenciesOf = RuntimeCredentialFreeAccountDisableEvidenceV1::dependencies,
    )
    fun hasProfile(bytes: ByteArray): Boolean = codec.hasProfile(bytes)
    fun encode(value: RuntimeCredentialFreeAccountDisableEvidenceV1): ByteArray = codec.encode(value)
    fun decode(bytes: ByteArray): RuntimeCredentialFreeAccountDisableEvidenceV1 = codec.decode(bytes)
    fun dependencies(value: RuntimeCredentialFreeAccountDisableEvidenceV1): ByteArray = codec.dependencies(value)
}
