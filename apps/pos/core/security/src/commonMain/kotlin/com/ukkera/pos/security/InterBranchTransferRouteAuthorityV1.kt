package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

public const val INTER_BRANCH_ROUTE_DOMAIN_V1: String = "ukkera.inter-branch-transfer.route/v1\n"
public const val INTER_BRANCH_COMMIT_DOMAIN_V1: String = "ukkera.inter-branch-transfer.commit/v1\n"
private const val MAX_ROUTE_AUTHORIZATION_BYTES: Int = 8_192
private val routeJson = Json { encodeDefaults = true }

private fun requireLowerHex(value: String, length: Int, label: String) {
    require(value.length == length && value.all { it in '0'..'9' || it in 'a'..'f' }) {
        "$label must be $length lowercase hex characters"
    }
}

/**
 * Exact company-authorized branch Master identity and its native P-256 target signing point.
 * Pure DATA until verified under the company's original P-256 root key.
 */
@Serializable
public data class LocalInterBranchRouteMasterV1(
    public val organizationId: DomainId,
    public val companyId: DomainId,
    public val branchId: DomainId,
    public val assignmentId: DomainId,
    public val authorityEpoch: Revision,
    public val targetPublicKeyHex: String,
) {
    init {
        require(authorityEpoch.value > 0L) { "authorityEpoch must be positive" }
        requireLowerHex(targetPublicKeyHex, 130, "targetPublicKeyHex")
        require(targetPublicKeyHex.startsWith("04")) { "targetPublicKeyHex must be an uncompressed P-256 point" }
    }

    public fun copyPublicKeyBytes(): ByteArray = targetPublicKeyHex.hexToByteArray()
}

/**
 * Company-authorized inter-branch transfer route between two independently enrolled Masters
 * under the same company root. Pure DATA until verified against the retained company root key.
 */
@Serializable
public data class LocalInterBranchRouteAuthorizationV1(
    public val routeAuthorizationId: DomainId,
    public val rootId: DomainId,
    public val rootDocumentDigest: PayloadDigest,
    public val source: LocalInterBranchRouteMasterV1,
    public val destination: LocalInterBranchRouteMasterV1,
) {
    init {
        require(source.organizationId == destination.organizationId &&
            source.companyId == destination.companyId &&
            source.branchId != destination.branchId &&
            source.assignmentId != destination.assignmentId &&
            source.targetPublicKeyHex != destination.targetPublicKeyHex) {
            "Inter-branch route must connect two distinct enrolled branch Masters in the same company"
        }
    }
}

@Serializable
public data class SignedInterBranchRouteAuthorizationV1(
    public val authorization: LocalInterBranchRouteAuthorizationV1,
    public val rootSignatureHex: String,
) {
    init {
        requireLowerHex(rootSignatureHex, 128, "rootSignatureHex")
    }

    public fun copySignatureBytes(): ByteArray = rootSignatureHex.hexToByteArray()
}

public object LocalInterBranchRouteCodecV1 {
    public fun signingMessage(authorization: LocalInterBranchRouteAuthorizationV1): ByteArray =
        (INTER_BRANCH_ROUTE_DOMAIN_V1 + routeJson.encodeToString(LocalInterBranchRouteAuthorizationV1.serializer(), authorization))
            .encodeToByteArray(throwOnInvalidSequence = true)
            .also { require(it.size <= MAX_ROUTE_AUTHORIZATION_BYTES) }

    public fun encode(signed: SignedInterBranchRouteAuthorizationV1): ByteArray =
        routeJson.encodeToString(SignedInterBranchRouteAuthorizationV1.serializer(), signed)
            .encodeToByteArray(throwOnInvalidSequence = true)
            .also { require(it.size <= MAX_ROUTE_AUTHORIZATION_BYTES) }

    public fun decode(bytes: ByteArray): SignedInterBranchRouteAuthorizationV1 {
        require(bytes.size in 1..MAX_ROUTE_AUTHORIZATION_BYTES)
        val signed = routeJson.decodeFromString(
            SignedInterBranchRouteAuthorizationV1.serializer(),
            bytes.decodeToString(throwOnInvalidSequence = true),
        )
        require(encode(signed).contentEquals(bytes)) { "Inter-branch route authorization is not canonical" }
        return signed
    }
}

public fun requireInterBranchRouteSigningMessage(message: ByteArray) {
    val prefix = INTER_BRANCH_ROUTE_DOMAIN_V1.encodeToByteArray()
    require(message.size in (prefix.size + 2)..MAX_ROUTE_AUTHORIZATION_BYTES)
    require(prefix.indices.all { message[it] == prefix[it] })
    val body = message.copyOfRange(prefix.size, message.size)
    val decoded = routeJson.decodeFromString(
        LocalInterBranchRouteAuthorizationV1.serializer(),
        body.decodeToString(throwOnInvalidSequence = true),
    )
    require(LocalInterBranchRouteCodecV1.signingMessage(decoded).contentEquals(message)) {
        "Inter-branch route signing message is not canonical"
    }
}

public fun requireInterBranchCommitSigningMessage(message: ByteArray) {
    val prefix = INTER_BRANCH_COMMIT_DOMAIN_V1.encodeToByteArray()
    require(message.size in (prefix.size + 2)..24_576)
    require(prefix.indices.all { message[it] == prefix[it] })
}

/**
 * Retained original company root identity observed from a branch Master's own verified
 * preparation packet. Used to verify company-signed inter-branch transfer routes on both
 * the founding branch Master and independently enrolled additional-branch Masters.
 */
public data class OriginalCompanyRootIdentityV1(
    public val rootId: DomainId,
    public val rootDocumentDigest: PayloadDigest,
    public val rootPublicKeyHex: String,
) {
    init {
        requireLowerHex(rootPublicKeyHex, 130, "rootPublicKeyHex")
        require(rootPublicKeyHex.startsWith("04")) { "rootPublicKeyHex must be an uncompressed P-256 point" }
    }

    public fun copyRootPublicKeyBytes(): ByteArray = rootPublicKeyHex.hexToByteArray()
}

/**
 * Company-authority boundary for independently enrolled additional-branch Masters (serial >= 2)
 * hosted on separate OS custody targets. Never holds or replaces the remote Master's native keys.
 */
public interface AdditionalBranchInstallationAuthorizerV2 {
    public suspend fun readHumanReference(): LocalInstallationHumanReferenceV2

    public suspend fun approveAttempt(
        snapshot: LocalBranchInstallationSnapshotV2,
        facts: LocalInstallationAttemptFactsV2,
        headLogin: String,
        headSecret: CharArray,
    ): LocalInstallationSignedApprovalV2

    public suspend fun acknowledgeCompletion(
        snapshot: LocalBranchInstallationSnapshotV2,
        facts: LocalInstallationAttemptFactsV2,
        approvals: LocalInstallationOriginalApprovalsV2,
        receipt: LocalBranchInstallationReceiptV2,
        childFacts: LocalInstallationCompletedChildFactsV2,
    ): LocalInstallationSignedAcknowledgementV2
}

/**
 * Platform P-256 signature verification bridge for inter-branch route authorizations and
 * transfer commit evidence. Fails closed on any platform without native P-256 verification.
 */
public expect object InterBranchTransferSignatureVerifierV1 {
    public fun verifyRouteAuthorization(
        signed: SignedInterBranchRouteAuthorizationV1,
        expectedRootPublicKey: ByteArray,
        expectedRootId: DomainId,
        expectedRootDocumentDigest: PayloadDigest,
    ): Boolean

    public fun verifyCommitSignature(
        writerPublicKeyHex: String,
        message: ByteArray,
        signatureHex: String,
    ): Boolean
}
