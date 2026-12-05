package com.ukkera.pos.inventory.store

import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * SELF-AUTHORED, NOT independent. recorded-start-opening-setup-writer-supporting-v1.0.0.
 * Expectations written before execution from the gate contract only: the recorded interactive
 * Start may keep a STOCK writer solely for an exact canonical fresh initialization or opening
 * receipt of the same operation. Every other shape and any undecodable request is false, which
 * keeps the original typed producer walk. Opening/ordinary/PO receipt shapes are exercised by
 * the hosted gate counters (decision=recorded or stock_shape_fallback), not synthesized here.
 */
class RecordedStartOpeningSetupWriterSupportingTest {
    private val reason = "supporting.synthetic.opening"

    @Test fun onlyTheExactFreshInitializationOfTheSameOperationIsEligible() {
        val operation = OperationId.random()
        val fresh = LocalStockRelationalCommandsV2.initializeFresh(operation, DomainId.random(), reason).payload
        assertTrue(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(fresh, operation))
        assertFalse(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(fresh, OperationId.random()))

        val spaced = StoredBytes(fresh.copyBytes().decodeToString().replaceFirst(",", ", ").encodeToByteArray())
        assertFalse(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(spaced, operation))
        assertFalse(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(StoredBytes("{".encodeToByteArray()), operation))
        assertFalse(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(StoredBytes(ByteArray(0)), operation))
    }

    @Test fun recallAndExpiryWritersKeepTheOriginalWalk() {
        val operation = OperationId.random()
        val expire = LocalStockRelationalCommandsV2.encode(LocalStockRelationalCommand.Expire(DomainId.random(), reason))
        val recall = LocalStockRelationalCommandsV2.encode(LocalStockRelationalCommand.Recall(DomainId.random(), DomainId.random(),
            Revision(1), reason))
        assertFalse(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(expire, operation))
        assertFalse(LocalStockRelationalCodecV2.recordedStartOpeningSetupWriter(recall, operation))
    }
}
