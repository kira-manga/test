package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeReceiptMembershipData
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Self-authored coverage of the startup bulk projection and its publication boundary. */
class BulkReceiptMembershipSupportingTest {
    @Test
    fun bulkSelectionMatchesIndividualAppendsAndStillAcceptsLiveAppend() = runBlocking {
        val receipts = (1..33).map { BuildingReceipt(id(100 + it % 11), locator(it)) }.reversed()
        val blocks = Blocks()
        val memory = RuntimeHistoryColdMemory()
        val tree = RuntimeRetailCustomerReceiptMembershipTree.create(blocks, memory)
        val control = RuntimeRetailCustomerReceiptMembershipTree.create(Blocks(), RuntimeHistoryColdMemory())
        try {
            tree.build(receipts)
            receipts.forEach { control.append(it.saleId, it.locator) }
            assertEquals(33L, tree.count)
            assertTrue(blocks.batchSizes.any { it > 1 })
            assertTrue(blocks.batchSizes.all { it <= SelfOwnedNativeReceiptMembershipData.MAX_APPEND_BLOCKS })
            for (sale in (100..111).map(::id)) {
                val actual = tree.select(sale)
                val expected = control.select(sale)
                try { assertEquals(expected.entries, actual.entries) }
                finally { actual.close(); expected.close() }
            }
            assertFalse(tree.canAppend(id(199), receipts[0].locator))
            tree.append(id(100), locator(60))
            val updated = tree.select(id(100))
            try { assertTrue(locator(60) in updated.entries) } finally { updated.close() }
            assertEquals(34L, tree.count)
        } finally {
            tree.closeData()
            control.closeData()
        }
        assertEquals(0L, memory.retainedBytes)
    }

    @Test
    fun duplicateEventAndPartialBatchCannotPublishAStartupRoot(): Unit = runBlocking {
        val receipt = BuildingReceipt(id(100), locator(1))
        val blocks = Blocks()
        val tree = RuntimeRetailCustomerReceiptMembershipTree.create(blocks, RuntimeHistoryColdMemory())
        try {
            assertFailsWith<RuntimeHistoryFormatRejectedV2> {
                tree.build(listOf(receipt, BuildingReceipt(id(101), receipt.locator)))
            }
            assertTrue(blocks.batchSizes.isEmpty())
            assertEquals(0L, tree.count)
            assertFailsWith<IllegalStateException> { tree.select(id(100)) }
        } finally { tree.closeData() }

        val interrupted = RuntimeRetailCustomerReceiptMembershipTree.create(Blocks(failBatch = true), RuntimeHistoryColdMemory())
        try {
            assertFailsWith<IllegalStateException> { interrupted.build(listOf(receipt)) }
            assertEquals(0L, interrupted.count)
            assertFailsWith<IllegalStateException> { interrupted.select(receipt.saleId) }
        } finally { interrupted.closeData() }
    }

    private class Blocks(private val failBatch: Boolean = false) : RuntimeRetailCustomerReceiptMembershipBlockStore {
        val batchSizes = mutableListOf<Int>()
        private val records = mutableListOf<ByteArray>()
        override suspend fun append(bytes: ByteArray): ByteArray {
            val index = records.size
            records += bytes.copyOf()
            return (index.toString().padStart(32, '0')).encodeToByteArray()
        }
        override suspend fun appendBatch(blocks: List<ByteArray>): List<ByteArray> {
            batchSizes += blocks.size
            if (failBatch) {
                append(blocks.first()).fill(0)
                error("Interrupted while writing the candidate DATA batch")
            }
            return super.appendBatch(blocks)
        }
        override suspend fun read(blockId: ByteArray): ByteArray =
            records[blockId.decodeToString().toInt()].copyOf()
        override suspend fun preflight() = Unit
    }

    private fun id(value: Int): DomainId = DomainId("00000000-0000-4000-8000-${value.toString(16).padStart(12, '0')}")
    private fun locator(value: Int): RuntimeRetailCustomerReceiptEventLocator = RuntimeRetailCustomerReceiptEventLocator(
        AggregateKey(RuntimeRetailCustomerReceiptMembershipProfile.EVENT_KIND, id(value)), Revision(1),
        RuntimeRetailCustomerReceiptMembershipProfile.EVENT_SCHEMA, PayloadDigest(value.toString(16).padStart(64, '0')))
}
