package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/** Canonical target BEFORE from the actual reset writer. Its own native-founded/enrolled
 * replay and independently opened predecessor must prove this digest. The credential may
 * genuinely be absent before reset; no password, salt, verifier or bearer is retained here. */
@Serializable
internal data class RuntimeCredentialResetTargetV1(
    val accountBeforeDigest: PayloadDigest,
    val credentialRevision: Revision,
    val accountGeneration: SessionGeneration,
) {
    fun validate(command: LocalAdministrationCommand, authorization: RuntimeCommandAuthorizationSnapshotV1) {
        require(command.action == LocalAdministrationAction.RESET_CREDENTIAL && command.sessionId == null &&
            command.expectedCredentialRevision == credentialRevision && command.expectedRevision.value < Long.MAX_VALUE - 1L &&
            credentialRevision.value < Long.MAX_VALUE && accountGeneration.value in 0L until Long.MAX_VALUE - 1L)
        if (command.targetId == authorization.actorId) require(command.expectedRevision == authorization.accountRevision &&
            credentialRevision == authorization.credentialRevision && accountBeforeDigest == authorization.dependencies.account)
    }

    override fun toString(): String = "RuntimeCredentialResetTargetV1([REDACTED])"
}

@Serializable
internal data class RuntimeCredentialResetDependenciesV1(
    val operator: RuntimeCommandAuthorizationDependenciesV1,
    val targetAccount: PayloadDigest,
) {
    override fun toString(): String = "RuntimeCredentialResetDependenciesV1([REDACTED])"
}

/** Distinct reset profile, never an extension of old self/retained/disable codecs. The
 * replacement credential stays inside the actual protected ACCOUNT image; replay consumes
 * it only after proving operator/native-final authority and reducing the target's own BEFORE.
 * Exactly ACCOUNT plus immutable CREDENTIAL_RESET audit are declared, never a new issuance. */
@Serializable
internal data class RuntimeCredentialResetEvidenceV1(
    val schema: String = PROFILE,
    val command: LocalAdministrationCommand,
    val requirement: RuntimeCommandRequirementV1,
    val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeCredentialResetTargetV1,
    val at: MonotonicMoment,
    val images: List<RuntimeAuthenticationImageV1>,
) {
    val purpose: RuntimeWritePurposeV2 get() = RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(authorization.scope, authorization.actorId, command)
    val dependencies: RuntimeCredentialResetDependenciesV1 get() = RuntimeCredentialResetDependenciesV1(
        authorization.dependencies, target.accountBeforeDigest)

    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration =
        buildAccountMutationProtectedFinalDeclaration(command, semanticDigest, authorization, at, ::validate)

    fun validate() = validateAccountMutationEvidenceEnvelope(
        schema, PROFILE, command, requirement, authorization, at, images, MAX_IMAGES,
    ) { target.validate(command, authorization) }

    override fun toString(): String = "RuntimeCredentialResetEvidenceV1([REDACTED])"

    companion object {
        const val PROFILE: String = "ukkera.runtime-credential-reset-evidence/v1"
        const val MAX_IMAGES: Int = 2
    }
}

/** Capture the actual reset at its protected writer. Replay must join the target's
 * native account and its interactive session issuances, including paired devices. */
internal class RuntimeCredentialResetCapture private constructor(
    private val command: LocalAdministrationCommand,
    private val requirement: RuntimeCommandRequirementV1,
    private val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeCredentialResetTargetV1,
    private val at: MonotonicMoment,
) {
    val scope: BranchScope get() = authorization.scope
    val actorId: DomainId get() = authorization.actorId
    val requestId: DomainId get() = command.requestId
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(scope, actorId, command)
    val images = mutableListOf<RuntimeAuthenticationImageV1>()

    fun evidence(): RuntimeCredentialResetEvidenceV1 = RuntimeCredentialResetEvidenceV1(
        command = command, requirement = requirement, authorization = authorization, target = target,
        at = at, images = images.toList()).also { it.validate() }

    override fun toString(): String = "RuntimeCredentialResetCapture([REDACTED])"

    companion object {
        fun capture(principal: LocalEmployeePrincipal, facts: RoomLocalAuthorizationFacts,
            permitted: AuthorizedAction, command: LocalAdministrationCommand,
            observed: RoomLocalAuthorizationObservation, event: LocalAuthEvent,
            targetBefore: ProtectedLocalAccount): RuntimeCredentialResetCapture? {
            val before = targetBefore.state
            if (command.action != LocalAdministrationAction.RESET_CREDENTIAL || command.sessionId != null ||
                command.expectedCredentialRevision != targetBefore.credentialRevision || !before.enabled ||
                before.scope != principal.scope || before.actorId != command.targetId ||
                targetBefore.credentialRevision.value >= Long.MAX_VALUE ||
                before.revision != command.expectedRevision || before.revision.value >= Long.MAX_VALUE - 1L ||
                before.generation.value >= Long.MAX_VALUE - 1L ||
                before.sessions.any { it.authenticationPurpose != AuthenticationPurpose.INTERACTIVE }) return null
            val captured = captureAccountMutationAuthorization(
                principal, facts, permitted, command, observed, event, LocalAuthEventKind.CREDENTIAL_RESET, null,
            )
            val target = RuntimeCredentialResetTargetV1(
                runtimeAccountMutationDigest(ProtectedLocalSecurityCodec.encodeAccount(targetBefore)),
                targetBefore.credentialRevision, before.generation)
            target.validate(command, captured.snapshot)
            return RuntimeCredentialResetCapture(command, captured.requirement, captured.snapshot, target, event.at)
        }
    }
}

internal object RuntimeCredentialResetEvidenceCodec {
    private val codec = RuntimeAccountMutationEvidenceProfileCodec(
        profile = RuntimeCredentialResetEvidenceV1.PROFILE,
        serializer = RuntimeCredentialResetEvidenceV1.serializer(),
        dependenciesSerializer = RuntimeCredentialResetDependenciesV1.serializer(),
        validate = RuntimeCredentialResetEvidenceV1::validate,
        dependenciesOf = RuntimeCredentialResetEvidenceV1::dependencies,
    )
    fun hasProfile(bytes: ByteArray): Boolean = codec.hasProfile(bytes)
    fun encode(value: RuntimeCredentialResetEvidenceV1): ByteArray = codec.encode(value)
    fun decode(bytes: ByteArray): RuntimeCredentialResetEvidenceV1 = codec.decode(bytes)
    fun dependencies(value: RuntimeCredentialResetEvidenceV1): ByteArray = codec.dependencies(value)
}
