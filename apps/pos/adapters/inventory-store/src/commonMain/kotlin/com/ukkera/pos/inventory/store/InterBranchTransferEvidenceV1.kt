package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.InterBranchShortageLoss
import com.ukkera.pos.inventory.InterBranchTransferDispatch
import com.ukkera.pos.inventory.InterBranchTransferMaster
import com.ukkera.pos.inventory.InterBranchTransferReceipt
import com.ukkera.pos.inventory.InterBranchTransferRoute
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

private const val TRANSFER_EVIDENCE_DOMAIN = "ukkera.inter-branch-transfer.commit/v1\n"
private const val MAX_TRANSFER_EVIDENCE_BYTES = 24_576
private val transferJson = Json { encodeDefaults = true }

@Serializable
public sealed interface InterBranchTransferFactV1 {
    public val dispatch: InterBranchTransferDispatch
    public val operationId: OperationId
    public val writer: InterBranchTransferMaster

    @Serializable
    @SerialName("dispatch")
    public data class Dispatched(override val dispatch: InterBranchTransferDispatch) : InterBranchTransferFactV1 {
        override val operationId: OperationId get() = dispatch.operationId
        override val writer: InterBranchTransferMaster get() = dispatch.route.source
    }

    @Serializable
    @SerialName("receipt")
    public data class Received(
        override val dispatch: InterBranchTransferDispatch,
        public val receipt: InterBranchTransferReceipt,
    ) : InterBranchTransferFactV1 {
        init {
            require(receipt.transferId == dispatch.transferId && receipt.dispatchOperationId == dispatch.operationId)
            require(receipt.operationId != dispatch.operationId && receipt.revision.value > 0)
        }
        override val operationId: OperationId get() = receipt.operationId
        override val writer: InterBranchTransferMaster get() = dispatch.route.destination
    }

    @Serializable
    @SerialName("shortage_loss")
    public data class ShortageSettled(
        override val dispatch: InterBranchTransferDispatch,
        public val loss: InterBranchShortageLoss,
    ) : InterBranchTransferFactV1 {
        init {
            require(loss.transferId == dispatch.transferId && loss.dispatchOperationId == dispatch.operationId)
            require(loss.operationId != dispatch.operationId && loss.operationId != loss.finalReceiptOperationId)
        }
        override val operationId: OperationId get() = loss.operationId
        override val writer: InterBranchTransferMaster get() = dispatch.route.source
    }
}

/**
 * Transport DATA. A writer must obtain these fields from its committed original transaction,
 * including the actual journal digest. A receiving writer independently verifies the route,
 * original certificate and local transition. Constructing these data never confers authority.
 */
@Serializable
public data class InterBranchTransferCommitV1(
    public val routeAuthorizationId: DomainId,
    public val journalSequence: JournalSequence,
    public val journalDigest: PayloadDigest,
    public val originalActorId: DomainId,
    public val fact: InterBranchTransferFactV1,
) {
    init { require(journalSequence.value > 0) }
}

/** The issuer's canonical raw P-256 signature. No key or authority document is supplied here. */
@Serializable
public data class InterBranchTransferEvidenceV1(
    public val commit: InterBranchTransferCommitV1,
    public val signature: String,
) {
    init { require(signature.length == 128 && signature.all { it in '0'..'9' || it in 'a'..'f' }) }
}

/** Both offline delivery and a future router carry exactly this versioned, canonical evidence. */
public object InterBranchTransferEvidenceCodecV1 {
    public fun signingMessage(commit: InterBranchTransferCommitV1): ByteArray =
        (TRANSFER_EVIDENCE_DOMAIN + transferJson.encodeToString(InterBranchTransferCommitV1.serializer(), commit))
            .encodeToByteArray(throwOnInvalidSequence = true).also { require(it.size <= MAX_TRANSFER_EVIDENCE_BYTES) }

    /** This ID is stable even if custody produced an alternate valid signature on the same commit. */
    public fun commitment(commit: InterBranchTransferCommitV1): PayloadDigest = sha256(signingMessage(commit))

    public fun encode(evidence: InterBranchTransferEvidenceV1): StoredBytes =
        StoredBytes(transferJson.encodeToString(InterBranchTransferEvidenceV1.serializer(), evidence)
            .encodeToByteArray(throwOnInvalidSequence = true).also { require(it.size <= MAX_TRANSFER_EVIDENCE_BYTES) })

    public fun decode(bytes: StoredBytes): InterBranchTransferEvidenceV1 {
        require(bytes.size in 1..MAX_TRANSFER_EVIDENCE_BYTES)
        val evidence = transferJson.decodeFromString(InterBranchTransferEvidenceV1.serializer(),
            bytes.copyBytes().decodeToString(throwOnInvalidSequence = true))
        require(encode(evidence) == bytes) { "Transfer evidence is not canonical" }
        return evidence
    }
}

/**
 * The actual company-authorized route owner provides this verifier. It must establish the
 * currently approved route and writer key independently of the transported evidence. It is
 * consulted only for the specific versioned transfer signing domain.
 */
public fun interface InterBranchTransferSignatureTrust {
    public fun verify(routeAuthorizationId: DomainId, route: InterBranchTransferRoute, writer: InterBranchTransferMaster,
        message: ByteArray, signature: String): Boolean
}

/** A cryptographically matched commit for the requested route. Posting still requires the local writer and employee. */
public class VerifiedInterBranchTransferCommit private constructor(
    public val commit: InterBranchTransferCommitV1,
    public val digest: PayloadDigest,
) {
    public companion object {
        public fun verify(evidence: InterBranchTransferEvidenceV1, expectedAuthorizationId: DomainId,
            expectedRoute: InterBranchTransferRoute, trust: InterBranchTransferSignatureTrust): VerifiedInterBranchTransferCommit? {
            val commit = evidence.commit
            if (commit.routeAuthorizationId != expectedAuthorizationId || commit.fact.dispatch.route != expectedRoute) return null
            val message = InterBranchTransferEvidenceCodecV1.signingMessage(commit)
            if (!trust.verify(expectedAuthorizationId, expectedRoute, commit.fact.writer, message, evidence.signature)) return null
            return VerifiedInterBranchTransferCommit(commit, sha256(message))
        }
    }
}
