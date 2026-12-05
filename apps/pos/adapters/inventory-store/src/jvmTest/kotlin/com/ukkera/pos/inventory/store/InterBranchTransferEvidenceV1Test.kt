package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.inventory.InterBranchTransferDispatch
import com.ukkera.pos.inventory.InterBranchTransferMaster
import com.ukkera.pos.inventory.InterBranchTransferRoute
import com.ukkera.pos.inventory.InterBranchTransferState
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull

/** Self-authored envelope checks with software P-256 keys, NOT independent or native custody tests. */
class InterBranchTransferEvidenceV1Test {
    private fun id(n: Int) = DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private val source = InterBranchTransferMaster(id(1), id(2), id(3), id(4), Revision(1))
    private val destination = source.copy(branchId = id(5), assignmentId = id(6))
    private val route = InterBranchTransferRoute(source, destination)
    private val authorization = id(7)
    private val dispatch = InterBranchTransferDispatch(id(8), OperationId(id(9).value), route, id(10), id(11), id(12),
        null, null, null, null, Quantity(id(13), 10, 0), Money(Currency.EGP, 25_000))

    private fun pair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

    private val sourceKey = pair()
    private val destinationKey = pair()
    private val trust = InterBranchTransferSignatureTrust { grant, transferredRoute, writer, message, signature ->
        if (grant != authorization || transferredRoute != route) false
        else {
            val key = when (writer) {
                source -> sourceKey.public
                destination -> destinationKey.public
                else -> error("Writer outside the selected route")
            }
            Signature.getInstance("SHA256withECDSAinP1363Format").run {
                initVerify(key)
                update(message)
                verify(signature.hexToByteArray())
            }
        }
    }

    private fun commit(fact: InterBranchTransferFactV1) =
        InterBranchTransferCommitV1(authorization, JournalSequence(6), PayloadDigest("a".repeat(64)), id(14), fact)

    private fun sign(commit: InterBranchTransferCommitV1, key: KeyPair): InterBranchTransferEvidenceV1 {
        val signature = Signature.getInstance("SHA256withECDSAinP1363Format").run {
            initSign(key.private)
            update(InterBranchTransferEvidenceCodecV1.signingMessage(commit))
            sign()
        }
        return InterBranchTransferEvidenceV1(commit, signature.toHexString())
    }

    @Test
    fun dispatchRetainsCanonicalCommittalIdentityAcrossDeliveryAndRejectsTamperedSequence() {
        val original = commit(InterBranchTransferFactV1.Dispatched(dispatch))
        val response = sign(original, sourceKey)
        val bytes = InterBranchTransferEvidenceCodecV1.encode(response)
        val received = InterBranchTransferEvidenceCodecV1.decode(bytes)
        assertEquals(response, received)
        val verified = assertNotNull(VerifiedInterBranchTransferCommit.verify(received, authorization, route, trust))
        assertEquals(original, verified.commit)
        assertEquals(InterBranchTransferEvidenceCodecV1.commitment(original), verified.digest)
        assertNull(VerifiedInterBranchTransferCommit.verify(response.copy(commit = original.copy(journalSequence = JournalSequence(7))),
            authorization, route, trust))
        assertNull(VerifiedInterBranchTransferCommit.verify(response.copy(commit = original.copy(journalDigest = PayloadDigest("b".repeat(64)))),
            authorization, route, trust))
        assertFailsWith<IllegalArgumentException> {
            InterBranchTransferEvidenceCodecV1.decode(StoredBytes(bytes.copyBytes() + '\n'.code.toByte()))
        }
    }

    @Test
    fun destinationReceiptNeedsItsOwnAuthorizedWriterAndOriginalRoute() {
        val receipt = InterBranchTransferState.fromDispatch(dispatch)
            .receipt(destination, Revision(0), OperationId(id(15).value), dispatch.quantity.copy(scaled = 8), finalReceipt = true)
        val outcome = commit(InterBranchTransferFactV1.Received(dispatch, receipt))
        assertNull(VerifiedInterBranchTransferCommit.verify(sign(outcome, sourceKey), authorization, route, trust))
        val evidence = sign(outcome, destinationKey)
        assertNotNull(VerifiedInterBranchTransferCommit.verify(evidence, authorization, route, trust))
        assertNull(VerifiedInterBranchTransferCommit.verify(evidence, id(16), route, trust))
        assertNull(VerifiedInterBranchTransferCommit.verify(evidence, authorization,
            route.copy(destination = destination.copy(authorityEpoch = Revision(2))), trust))
        val changed = outcome.copy(fact = InterBranchTransferFactV1.Received(dispatch, receipt.copy(totalAcceptedValue = Money(Currency.EGP, 25_000))))
        assertNull(VerifiedInterBranchTransferCommit.verify(evidence.copy(commit = changed), authorization, route, trust))
    }
}
