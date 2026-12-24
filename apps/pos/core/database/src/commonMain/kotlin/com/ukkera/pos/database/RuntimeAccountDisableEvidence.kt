package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/** Canonical target BEFORE from the same real writer. No verifier or bearer material is
 * retained. The target's complete original/enrolled reducer and native predecessor plaintext
 * must independently join this digest; this declaration is not account authority. */
@Serializable
internal data class RuntimeAccountDisableTargetV1(
    val accountBeforeDigest: PayloadDigest,
    val credentialRevision: Revision,
    val accountGeneration: SessionGeneration,
) {
    fun validate(command: LocalAdministrationCommand, authorization: RuntimeCommandAuthorizationSnapshotV1) {
        require(command.action == LocalAdministrationAction.DISABLE_ACCOUNT && command.sessionId == null &&
            command.expectedCredentialRevision == null && command.expectedRevision.value < Long.MAX_VALUE - 1L &&
            credentialRevision.value < Long.MAX_VALUE && accountGeneration.value in 0L until Long.MAX_VALUE - 1L)
        if (command.targetId == authorization.actorId) require(command.expectedRevision == authorization.accountRevision &&
            credentialRevision == authorization.credentialRevision && accountBeforeDigest == authorization.dependencies.account)
    }

    override fun toString(): String = "RuntimeAccountDisableTargetV1([REDACTED])"
}

@Serializable
internal data class RuntimeAccountDisableDependenciesV1(
    val operator: RuntimeCommandAuthorizationDependenciesV1,
    val targetAccount: PayloadDigest,
) {
    override fun toString(): String = "RuntimeAccountDisableDependenciesV1([REDACTED])"
}

/** A distinct retained disable format. Old self/retained-session readers remain exact.
 * The normal existing disable reducer changes only ACCOUNT and its immutable AUTH_EVENT;
 * native final authorization, both real images and full target history are mandatory. */
@Serializable
internal data class RuntimeAccountDisableEvidenceV1(
    val schema: String = PROFILE,
    val command: LocalAdministrationCommand,
    val requirement: RuntimeCommandRequirementV1,
    val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeAccountDisableTargetV1,
    val at: MonotonicMoment,
    val images: List<RuntimeAuthenticationImageV1>,
) {
    val purpose: RuntimeWritePurposeV2 get() = RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(authorization.scope, authorization.actorId, command)
    val dependencies: RuntimeAccountDisableDependenciesV1 get() = RuntimeAccountDisableDependenciesV1(
        authorization.dependencies, target.accountBeforeDigest)

    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration =
        buildAccountMutationProtectedFinalDeclaration(command, semanticDigest, authorization, at, ::validate)

    fun validate() = validateAccountMutationEvidenceEnvelope(
        schema, PROFILE, command, requirement, authorization, at, images, MAX_IMAGES,
    ) { target.validate(command, authorization) }

    override fun toString(): String = "RuntimeAccountDisableEvidenceV1([REDACTED])"

    companion object {
        const val PROFILE: String = "ukkera.runtime-account-disable-evidence/v1"
        const val MAX_IMAGES: Int = 2
    }
}

/** Capture the exact before account at the typed writer. Replay must join each retained
 * interactive session to its own native-admitted device and issuance history. */
internal class RuntimeAccountDisableCapture private constructor(
    private val command: LocalAdministrationCommand,
    private val requirement: RuntimeCommandRequirementV1,
    private val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeAccountDisableTargetV1,
    private val at: MonotonicMoment,
) {
    val scope: BranchScope get() = authorization.scope
    val actorId: DomainId get() = authorization.actorId
    val requestId: DomainId get() = command.requestId
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(scope, actorId, command)
    val images = mutableListOf<RuntimeAuthenticationImageV1>()

    fun evidence(): RuntimeAccountDisableEvidenceV1 = RuntimeAccountDisableEvidenceV1(
        command = command, requirement = requirement, authorization = authorization, target = target,
        at = at, images = images.toList()).also { it.validate() }

    override fun toString(): String = "RuntimeAccountDisableCapture([REDACTED])"

    companion object {
        fun capture(principal: LocalEmployeePrincipal, facts: RoomLocalAuthorizationFacts,
            permitted: AuthorizedAction, command: LocalAdministrationCommand,
            observed: RoomLocalAuthorizationObservation, event: LocalAuthEvent,
            targetBefore: ProtectedLocalAccount): RuntimeAccountDisableCapture? {
            val before = targetBefore.state
            if (command.action != LocalAdministrationAction.DISABLE_ACCOUNT || command.sessionId != null ||
                command.expectedCredentialRevision != null || before.scope != principal.scope || before.actorId != command.targetId ||
                targetBefore.credential == null || targetBefore.credentialRevision.value >= Long.MAX_VALUE ||
                before.revision != command.expectedRevision || before.revision.value >= Long.MAX_VALUE - 1L ||
                before.generation.value >= Long.MAX_VALUE - 1L ||
                before.sessions.any { it.authenticationPurpose != AuthenticationPurpose.INTERACTIVE }) return null
            val captured = captureAccountMutationAuthorization(
                principal, facts, permitted, command, observed, event, LocalAuthEventKind.ACCOUNT_DISABLED, null,
            )
            val target = RuntimeAccountDisableTargetV1(
                runtimeAccountMutationDigest(ProtectedLocalSecurityCodec.encodeAccount(targetBefore)),
                targetBefore.credentialRevision, before.generation)
            target.validate(command, captured.snapshot)
            return RuntimeAccountDisableCapture(command, captured.requirement, captured.snapshot, target, event.at)
        }
    }
}

internal object RuntimeAccountDisableEvidenceCodec {
    private val codec = RuntimeAccountMutationEvidenceProfileCodec(
        profile = RuntimeAccountDisableEvidenceV1.PROFILE,
        serializer = RuntimeAccountDisableEvidenceV1.serializer(),
        dependenciesSerializer = RuntimeAccountDisableDependenciesV1.serializer(),
        validate = RuntimeAccountDisableEvidenceV1::validate,
        dependenciesOf = RuntimeAccountDisableEvidenceV1::dependencies,
    )
    fun hasProfile(bytes: ByteArray): Boolean = codec.hasProfile(bytes)
    fun encode(value: RuntimeAccountDisableEvidenceV1): ByteArray = codec.encode(value)
    fun decode(bytes: ByteArray): RuntimeAccountDisableEvidenceV1 = codec.decode(bytes)
    fun dependencies(value: RuntimeAccountDisableEvidenceV1): ByteArray = codec.dependencies(value)
}
