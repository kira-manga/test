package com.ukkera.pos.database

import com.ukkera.pos.security.NativeDeviceAdmissionHistorySource
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession

/**
 * Shared base for registered native-enrolled employee rejection-history provenance proofs.
 * Each concrete domain subclass keeps its exact type identity, profile type, and replay-owner
 * registration check while delegating the identical bind/requireCaptured/markJoined/source checks.
 */
internal abstract class RuntimeEmployeeRejectionHistoryAuthorizationBase<P>(
    protected val owner: RuntimeEmployeeAuthenticationReplay,
    private val source: RuntimeEmployeeHistoryOrigin,
    private val header: RuntimeHistoryEventHeaderV2,
    private val eventDigest: PayloadDigest,
    val profile: P,
    val evidence: RuntimeCommandAuthorizationEvidenceV1,
    private val capturedPolicyDigest: PayloadDigest,
    private val requireCommandSession: Boolean = false,
    private val additionalDeviceOrigin: NativeDeviceAdmissionHistorySource? = null,
    private val capturedAdmissionDigest: PayloadDigest? = null,
) {
    val sequence: Long get() = header.sequence
    private var capturedSession: SelfOwnedNativeHistoryReadSession? = null
    private var discarded = false
    var joined: Boolean = false
        private set

    protected abstract fun requireIssued()
    protected abstract fun matchesProfile(
        header: RuntimeHistoryEventHeaderV2,
        evidence: RuntimeCommandAuthorizationEvidenceV1,
    ): Boolean
    protected open fun matchesAdditionalDeviceCandidate(
        header: RuntimeHistoryEventHeaderV2,
        evidence: RuntimeCommandAuthorizationEvidenceV1,
    ): Boolean = true
    protected open fun onBeforeMarkJoined() {}

    fun bind(
        session: SelfOwnedNativeHistoryReadSession,
        header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest,
    ) {
        requireIssued()
        historyShapeV2(!discarded && capturedSession == null && !joined && this.header == header && this.eventDigest == eventDigest)
        requireOriginalSource(session)
        capturedSession = session
    }

    fun requireCaptured(
        session: SelfOwnedNativeHistoryReadSession,
        header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1,
    ) {
        requireIssued()
        historyShapeV2(!discarded && capturedSession === session && this.header == header && this.eventDigest == eventDigest &&
            this.evidence === evidence)
        requireOriginalSource(session)
    }

    fun markJoined(
        session: SelfOwnedNativeHistoryReadSession,
        header: RuntimeHistoryEventHeaderV2,
        eventDigest: PayloadDigest,
        evidence: RuntimeCommandAuthorizationEvidenceV1,
    ) {
        requireCaptured(session, header, eventDigest, evidence)
        historyShapeV2(!joined)
        onBeforeMarkJoined()
        joined = true
    }

    private fun requireOriginalSource(session: SelfOwnedNativeHistoryReadSession) {
        if (requireCommandSession) owner.requireCommandSession(session)
        val coordinates = session.original.record.allocation.coordinates
        val authorization = evidence.authorization
        val expectedAdmission = capturedAdmissionDigest
        historyShapeV2(source.matchesNativeSelection(session) &&
            source.scope == coordinates.scope && authorization.scope == coordinates.scope &&
            source.actorId == authorization.actorId && authorization.actorId != coordinates.firstActorId &&
            source.originalCohostDeviceId == coordinates.deviceId &&
            source.child.historySequence < header.sequence && source.child.commandSequence < header.commandSequence &&
            source.child.commandEpoch == header.commandEpoch && source.child.installationGenesisDigest == header.installationGenesisDigest &&
            header.scope == coordinates.scope.storageKey() && header.assignmentId == coordinates.assignmentId &&
            matchesProfile(header, evidence) &&
            authorization.dependencies.policy == capturedPolicyDigest)
        if (expectedAdmission == null) {
            historyShapeV2(authorization.deviceId == source.originalCohostDeviceId &&
                authorization.dependencies.admission == source.admissionDigests.single {
                    it.first == source.originalCohostDeviceId }.second)
        } else {
            historyShapeV2(authorization.dependencies.admission == expectedAdmission)
            if (authorization.deviceId == source.originalCohostDeviceId) {
                historyShapeV2(additionalDeviceOrigin == null && expectedAdmission == source.admissionDigests.single {
                    it.first == source.originalCohostDeviceId }.second)
            } else {
                val origin = checkNotNull(additionalDeviceOrigin)
                historyShapeV2(matchesAdditionalDeviceCandidate(header, evidence) &&
                    session.hasDeviceAdmissionHistoryTraversal && session.deviceAdmissions.any { it === origin } &&
                    origin.originalCohostDeviceId == coordinates.deviceId &&
                    origin.requested.request.scope == coordinates.scope && origin.requested.request.targetId == authorization.deviceId &&
                    origin.requested.admission.admitted &&
                    origin.child.historySequence < header.sequence && origin.child.commandEpoch == header.commandEpoch &&
                    origin.child.installationGenesisDigest == header.installationGenesisDigest &&
                    origin.evidence.images.first().plaintextDigest == expectedAdmission)
            }
        }
    }

    fun clear() { discarded = true; capturedSession = null }
    override fun toString(): String = "${this::class.simpleName}([REDACTED])"
}
