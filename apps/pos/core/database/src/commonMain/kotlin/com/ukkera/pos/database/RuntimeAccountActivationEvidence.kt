package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/** Canonical target BEFORE from the same real writer. No verifier or bearer material is
 * retained. The target's complete original/enrolled reducer and native predecessor plaintext
 * must independently join this digest; this declaration is not account authority. */
@Serializable
internal data class RuntimeAccountActivationTargetV1(
    val accountBeforeDigest: PayloadDigest,
    val credentialRevision: Revision,
    val accountGeneration: SessionGeneration,
    val policyDigest: PayloadDigest,
    val configurationDigest: PayloadDigest,
) {
    fun validate(command: LocalAdministrationCommand, authorization: RuntimeCommandAuthorizationSnapshotV1) {
        require(command.action == LocalAdministrationAction.ACTIVATE_ACCOUNT && command.sessionId == null &&
            command.expectedCredentialRevision == credentialRevision && command.expectedRevision.value < Long.MAX_VALUE - 1L &&
            credentialRevision.value < Long.MAX_VALUE && accountGeneration.value in 0L until Long.MAX_VALUE - 1L)
        checkNotNull(command.activationRevisions)
        require(command.targetId != authorization.actorId && command.expectedCredentialRevision == credentialRevision)
    }

    override fun toString(): String = "RuntimeAccountActivationTargetV1([REDACTED])"
}

@Serializable
internal data class RuntimeAccountActivationDependenciesV1(
    val operator: RuntimeCommandAuthorizationDependenciesV1,
    val targetAccount: PayloadDigest,
    val targetPolicy: PayloadDigest,
    val targetConfiguration: PayloadDigest,
) {
    override fun toString(): String = "RuntimeAccountActivationDependenciesV1([REDACTED])"
}

/** A distinct retained activation format. Old self/retained-session readers remain exact.
 * The explicit activation reducer establishes the first credential and enables ACCOUNT;
 * native final authorization, both real images and full target history are mandatory. */
@Serializable
internal data class RuntimeAccountActivationEvidenceV1(
    val schema: String = PROFILE,
    val command: LocalAdministrationCommand,
    val requirement: RuntimeCommandRequirementV1,
    val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeAccountActivationTargetV1,
    val at: MonotonicMoment,
    val images: List<RuntimeAuthenticationImageV1>,
) {
    val purpose: RuntimeWritePurposeV2 get() = RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(authorization.scope, authorization.actorId, command)
    val dependencies: RuntimeAccountActivationDependenciesV1 get() = RuntimeAccountActivationDependenciesV1(
        authorization.dependencies, target.accountBeforeDigest, target.policyDigest, target.configurationDigest)

    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration =
        buildAccountMutationProtectedFinalDeclaration(command, semanticDigest, authorization, at, ::validate)

    fun validate() = validateAccountMutationEvidenceEnvelope(
        schema, PROFILE, command, requirement, authorization, at, images, MAX_IMAGES,
    ) { target.validate(command, authorization) }

    override fun toString(): String = "RuntimeAccountActivationEvidenceV1([REDACTED])"

    companion object {
        const val PROFILE: String = "ukkera.runtime-account-activation-evidence/v1"
        const val MAX_IMAGES: Int = 2
    }
}

/** Memory-only capture for the existing typed writer. Unsupported counters, existing credentials,
 * service or other-device histories keep their held path; no target seed is invented. */
internal class RuntimeAccountActivationCapture private constructor(
    private val command: LocalAdministrationCommand,
    private val requirement: RuntimeCommandRequirementV1,
    private val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeAccountActivationTargetV1,
    private val at: MonotonicMoment,
) {
    val scope: BranchScope get() = authorization.scope
    val actorId: DomainId get() = authorization.actorId
    val requestId: DomainId get() = command.requestId
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(scope, actorId, command)
    val images = mutableListOf<RuntimeAuthenticationImageV1>()

    fun evidence(): RuntimeAccountActivationEvidenceV1 = RuntimeAccountActivationEvidenceV1(
        command = command, requirement = requirement, authorization = authorization, target = target,
        at = at, images = images.toList()).also { it.validate() }

    override fun toString(): String = "RuntimeAccountActivationCapture([REDACTED])"

    companion object {
        fun capture(principal: LocalEmployeePrincipal, facts: RoomLocalAuthorizationFacts,
            permitted: AuthorizedAction, command: LocalAdministrationCommand,
            observed: RoomLocalAuthorizationObservation, event: LocalAuthEvent,
            targetBefore: ProtectedLocalAccount, policy: ActivatedLocalPolicy,
            configuration: LocalAuthConfiguration): RuntimeAccountActivationCapture? {
            val before = targetBefore.state
            val expected = command.activationRevisions ?: return null
            if (before.enabled || before.actorId == principal.actorId ||
                command.expectedCredentialRevision != targetBefore.credentialRevision || policy.scope != before.scope ||
                policy.actorId != before.actorId || policy.revision != expected.policy ||
                configuration.scope != before.scope || configuration.actorId != before.actorId ||
                configuration.revision != expected.configuration) return null
            if (command.action != LocalAdministrationAction.ACTIVATE_ACCOUNT || command.sessionId != null ||
                command.expectedCredentialRevision != targetBefore.credentialRevision || before.scope != principal.scope || before.actorId != command.targetId ||
                targetBefore.credential != null || targetBefore.credentialRevision.value >= Long.MAX_VALUE ||
                before.revision != command.expectedRevision || before.revision.value >= Long.MAX_VALUE - 1L ||
                before.generation.value >= Long.MAX_VALUE - 1L || before.sessions.any {
                    it.deviceId != principal.deviceId || it.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
                }) return null
            val captured = captureAccountMutationAuthorization(
                principal, facts, permitted, command, observed, event, LocalAuthEventKind.ACCOUNT_ACTIVATED, null,
            )
            val target = RuntimeAccountActivationTargetV1(
                runtimeAccountMutationDigest(ProtectedLocalSecurityCodec.encodeAccount(targetBefore)),
                targetBefore.credentialRevision, before.generation,
                runtimeAccountMutationDigest(LocalEffectivePolicyCodec.encodePolicy(policy)),
                runtimeAccountMutationDigest(LocalAuthenticationCodec.encodeConfiguration(configuration)))
            target.validate(command, captured.snapshot)
            return RuntimeAccountActivationCapture(command, captured.requirement, captured.snapshot, target, event.at)
        }
    }
}

internal object RuntimeAccountActivationEvidenceCodec {
    private val codec = RuntimeAccountMutationEvidenceProfileCodec(
        profile = RuntimeAccountActivationEvidenceV1.PROFILE,
        serializer = RuntimeAccountActivationEvidenceV1.serializer(),
        dependenciesSerializer = RuntimeAccountActivationDependenciesV1.serializer(),
        validate = RuntimeAccountActivationEvidenceV1::validate,
        dependenciesOf = RuntimeAccountActivationEvidenceV1::dependencies,
    )
    fun hasProfile(bytes: ByteArray): Boolean = codec.hasProfile(bytes)
    fun encode(value: RuntimeAccountActivationEvidenceV1): ByteArray = codec.encode(value)
    fun decode(bytes: ByteArray): RuntimeAccountActivationEvidenceV1 = codec.decode(bytes)
    fun dependencies(value: RuntimeAccountActivationEvidenceV1): ByteArray = codec.dependencies(value)
}
