package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/** Canonical target BEFORE from the same real writer. No verifier or bearer material is
 * retained. The target's complete original/enrolled reducer and native predecessor plaintext
 * must independently join this digest; this declaration is not account authority. */
@Serializable
internal data class RuntimeAccountReactivationTargetV1(
    val accountBeforeDigest: PayloadDigest,
    val credentialRevision: Revision,
    val accountGeneration: SessionGeneration,
    val policyDigest: PayloadDigest,
    val configurationDigest: PayloadDigest,
) {
    fun validate(command: LocalAdministrationCommand, authorization: RuntimeCommandAuthorizationSnapshotV1) {
        require(command.action == LocalAdministrationAction.REACTIVATE_ACCOUNT && command.sessionId == null &&
            command.expectedCredentialRevision == null && command.expectedRevision.value < Long.MAX_VALUE - 1L &&
            credentialRevision.value < Long.MAX_VALUE && accountGeneration.value in 0L until Long.MAX_VALUE - 1L)
        val expected = checkNotNull(command.reactivationRevisions)
        require(command.targetId != authorization.actorId && expected.credential == credentialRevision)
    }

    override fun toString(): String = "RuntimeAccountReactivationTargetV1([REDACTED])"
}

@Serializable
internal data class RuntimeAccountReactivationDependenciesV1(
    val operator: RuntimeCommandAuthorizationDependenciesV1,
    val targetAccount: PayloadDigest,
    val targetPolicy: PayloadDigest,
    val targetConfiguration: PayloadDigest,
) {
    override fun toString(): String = "RuntimeAccountReactivationDependenciesV1([REDACTED])"
}

/** A distinct retained reactivation format. Old self/retained-session readers remain exact.
 * The explicit reactivation reducer changes only ACCOUNT and its immutable AUTH_EVENT;
 * native final authorization, both real images and full target history are mandatory. */
@Serializable
internal data class RuntimeAccountReactivationEvidenceV1(
    val schema: String = PROFILE,
    val command: LocalAdministrationCommand,
    val requirement: RuntimeCommandRequirementV1,
    val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeAccountReactivationTargetV1,
    val at: MonotonicMoment,
    val images: List<RuntimeAuthenticationImageV1>,
) {
    val purpose: RuntimeWritePurposeV2 get() = RuntimeWritePurposeV2.ACCOUNT_ADMINISTRATION
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(authorization.scope, authorization.actorId, command)
    val dependencies: RuntimeAccountReactivationDependenciesV1 get() = RuntimeAccountReactivationDependenciesV1(
        authorization.dependencies, target.accountBeforeDigest, target.policyDigest, target.configurationDigest)

    fun protectedFinalDeclaration(): NativeHistoryProtectedFinalDeclaration =
        buildAccountMutationProtectedFinalDeclaration(command, semanticDigest, authorization, at, ::validate)

    fun validate() = validateAccountMutationEvidenceEnvelope(
        schema, PROFILE, command, requirement, authorization, at, images, MAX_IMAGES,
    ) { target.validate(command, authorization) }

    override fun toString(): String = "RuntimeAccountReactivationEvidenceV1([REDACTED])"

    companion object {
        const val PROFILE: String = "ukkera.runtime-account-reactivation-evidence/v1"
        const val MAX_IMAGES: Int = 2
    }
}

/** Memory-only capture for the existing typed writer. Unsupported counters, credentials,
 * service or other-device histories keep their held path; no target seed is invented. */
internal class RuntimeAccountReactivationCapture private constructor(
    private val command: LocalAdministrationCommand,
    private val requirement: RuntimeCommandRequirementV1,
    private val authorization: RuntimeCommandAuthorizationSnapshotV1,
    val target: RuntimeAccountReactivationTargetV1,
    private val at: MonotonicMoment,
) {
    val scope: BranchScope get() = authorization.scope
    val actorId: DomainId get() = authorization.actorId
    val requestId: DomainId get() = command.requestId
    val semanticDigest: PayloadDigest get() = localAdministrationRequestDigest(scope, actorId, command)
    val images = mutableListOf<RuntimeAuthenticationImageV1>()

    fun evidence(): RuntimeAccountReactivationEvidenceV1 = RuntimeAccountReactivationEvidenceV1(
        command = command, requirement = requirement, authorization = authorization, target = target,
        at = at, images = images.toList()).also { it.validate() }

    override fun toString(): String = "RuntimeAccountReactivationCapture([REDACTED])"

    companion object {
        fun capture(principal: LocalEmployeePrincipal, facts: RoomLocalAuthorizationFacts,
            permitted: AuthorizedAction, command: LocalAdministrationCommand,
            observed: RoomLocalAuthorizationObservation, event: LocalAuthEvent,
            targetBefore: ProtectedLocalAccount, policy: ActivatedLocalPolicy,
            configuration: LocalAuthConfiguration): RuntimeAccountReactivationCapture? {
            val before = targetBefore.state
            val expected = command.reactivationRevisions ?: return null
            if (before.enabled || before.actorId == principal.actorId ||
                expected.credential != targetBefore.credentialRevision || policy.scope != before.scope ||
                policy.actorId != before.actorId || policy.revision != expected.policy ||
                configuration.scope != before.scope || configuration.actorId != before.actorId ||
                configuration.revision != expected.configuration) return null
            if (command.action != LocalAdministrationAction.REACTIVATE_ACCOUNT || command.sessionId != null ||
                command.expectedCredentialRevision != null || before.scope != principal.scope || before.actorId != command.targetId ||
                targetBefore.credential == null || targetBefore.credentialRevision.value >= Long.MAX_VALUE ||
                before.revision != command.expectedRevision || before.revision.value >= Long.MAX_VALUE - 1L ||
                before.generation.value >= Long.MAX_VALUE - 1L || before.sessions.any {
                    it.deviceId != principal.deviceId || it.authenticationPurpose != AuthenticationPurpose.INTERACTIVE
                }) return null
            val captured = captureAccountMutationAuthorization(
                principal, facts, permitted, command, observed, event, LocalAuthEventKind.ACCOUNT_REACTIVATED, null,
            )
            val target = RuntimeAccountReactivationTargetV1(
                runtimeAccountMutationDigest(ProtectedLocalSecurityCodec.encodeAccount(targetBefore)),
                targetBefore.credentialRevision, before.generation,
                runtimeAccountMutationDigest(LocalEffectivePolicyCodec.encodePolicy(policy)),
                runtimeAccountMutationDigest(LocalAuthenticationCodec.encodeConfiguration(configuration)))
            target.validate(command, captured.snapshot)
            return RuntimeAccountReactivationCapture(command, captured.requirement, captured.snapshot, target, event.at)
        }
    }
}

internal object RuntimeAccountReactivationEvidenceCodec {
    private val codec = RuntimeAccountMutationEvidenceProfileCodec(
        profile = RuntimeAccountReactivationEvidenceV1.PROFILE,
        serializer = RuntimeAccountReactivationEvidenceV1.serializer(),
        dependenciesSerializer = RuntimeAccountReactivationDependenciesV1.serializer(),
        validate = RuntimeAccountReactivationEvidenceV1::validate,
        dependenciesOf = RuntimeAccountReactivationEvidenceV1::dependencies,
    )
    fun hasProfile(bytes: ByteArray): Boolean = codec.hasProfile(bytes)
    fun encode(value: RuntimeAccountReactivationEvidenceV1): ByteArray = codec.encode(value)
    fun decode(bytes: ByteArray): RuntimeAccountReactivationEvidenceV1 = codec.decode(bytes)
    fun dependencies(value: RuntimeAccountReactivationEvidenceV1): ByteArray = codec.dependencies(value)
}
