package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SharedRecordedPaymentCacheEvictionSupportingTest {
    private val scopeKey = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()).storageKey()
    private val fixedId = DomainId.random()

    private fun digest(label: String): PayloadDigest = sha256(label.encodeToByteArray())

    private fun physicalBranchKey(tag: String): ByteArray {
        val raw = tag.encodeToByteArray(throwOnInvalidSequence = true)
        val cell = try {
            NativeHistoryPhysicalCellV2.Text(raw)
        } finally {
            raw.fill(0)
        }
        return try {
            RuntimeHistoryRowCodecV2.encodeKey(RuntimeHistoryTableV2.BRANCH, listOf(cell))
        } finally {
            cell.clear()
        }
    }

    private fun sampleEvent(sequence: Long, keyTag: String): Pair<RoomClosedRejectedOriginalSources.Event, RuntimeHistorySelectedEventV2> {
        val opId = DomainId.random()
        val keyBytes = physicalBranchKey(keyTag)
        val header = RuntimeHistoryEventHeaderV2(
            scope = scopeKey,
            storageId = fixedId,
            bindingDigest = digest("binding-$sequence"),
            originalAllocationDigest = digest("alloc-$sequence"),
            definitionDigest = digest("def-$sequence"),
            installationAttemptId = fixedId,
            installationAttemptSequence = 1L,
            installationGenesisDigest = digest("genesis"),
            sequence = sequence,
            parentKind = RuntimeHistoryParentKindV2.RECORDED_EVENT.tag,
            parentSequence = sequence - 1L,
            parentDigest = digest("parent-${sequence - 1L}"),
            transactionId = DomainId.random(),
            assignmentId = fixedId,
            purpose = RuntimeWritePurposeV2.COMMAND_APPLY,
            commandEpoch = 1L,
            commandSequence = sequence,
            commandDigest = digest("cmd-$sequence"),
            roleCommitment = digest("role-$sequence"),
            recoveryCommitment = digest("rec-$sequence"),
            changeCount = 1,
            chunkCount = 1,
            imageBytes = 32L,
            intentBytes = 16,
            intentDigest = digest("intent-$sequence"),
            dependencyBytes = 0,
            dependencyDigest = digest("dep-$sequence"),
            factBytes = 16,
            factDigest = digest("fact-$sequence"),
        )
        val intent = NativeHistoryOriginalIntentV2(
            purposeTag = RuntimeWritePurposeV2.COMMAND_APPLY.tag,
            originalRequestId = opId,
            originalRequestDigest = digest("req-$sequence"),
            originalOperationId = opId,
            originalActorId = fixedId,
            dependenciesDigest = digest("dep-$sequence"),
            originalFactsDigest = digest("fact-$sequence"),
            resources = emptyList(),
        )
        val mutation = RuntimeHistoryRowVersionRowV2(
            sequence = sequence,
            ordinal = 0,
            tableTag = RuntimeHistoryTableV2.BRANCH.tag,
            key = keyBytes,
            version = 1L,
            previousSequence = null,
            previousOrdinal = null,
            previousVersion = null,
            mutationKind = RuntimeHistoryMutationKindV2.INSERT.tag,
            beforeRowId = null,
            beforeDigest = null,
            afterRowId = 1L,
            afterDigest = digest("after-$sequence").value,
            afterKind = RuntimeHistoryAfterKindV2.IMAGE.tag,
            imageOffset = 0L,
            imageBytes = 32,
        )
        val eventDigest = digest("event-$sequence")
        val witness = RuntimeHistorySelectedEventV2(header, eventDigest, 128L)
        val event = RoomClosedRejectedOriginalSources.Event(
            header = header,
            digest = eventDigest,
            intent = intent,
            command = null,
            approved = false,
            imported = null,
            mutations = listOf(mutation),
            dependencies = null,
            versionsThrough = -1L,
            chunksThrough = -1L,
            encodedBytes = 128L,
        )
        return event to witness
    }

    @Test
    fun lruEvictionAndClearDoNotWipeCallerOwnedEventKeys() {
        val cache = RoomClosedRejectedOriginalSources.SharedRecordedPaymentCache()
        val callerEvents = mutableListOf<RoomClosedRejectedOriginalSources.Event>()
        val retrievedEvents = mutableListOf<RoomClosedRejectedOriginalSources.Event>()
        val expectedKeys = mutableListOf<ByteArray>()
        val witnesses = mutableListOf<RuntimeHistorySelectedEventV2>()

        // Load > 128 distinct earlier COMMAND_APPLY events to trigger LRU eviction of the oldest entries.
        val totalEvents = 140
        for (i in 0 until totalEvents) {
            val sequence = (i + 2).toLong()
            val keyTag = BranchScope(DomainId.random(), DomainId.random(), DomainId.random()).storageKey()
            val (event, witness) = sampleEvent(sequence, keyTag)
            val expectedKey = event.mutations.single().key.copyOf()
            callerEvents += event
            expectedKeys += expectedKey
            witnesses += witness

            assertTrue(cache.rememberEvent(event))
            val hit = assertNotNull(cache.event(witness))
            assertNotSame(event.mutations.single().key, hit.mutations.single().key)
            assertContentEquals(expectedKey, hit.mutations.single().key)
            retrievedEvents += hit
        }

        // Oldest event was evicted from the 128-entry LRU cache.
        assertNull(cache.event(witnesses.first()))
        // Newest event is still cached and returns an independent key copy.
        val newestHit = assertNotNull(cache.event(witnesses.last()))
        assertContentEquals(expectedKeys.last(), newestHit.mutations.single().key)

        // Neither LRU eviction nor cache.clear() may zero caller-owned or previously retrieved Event keys.
        cache.clear()
        for (i in 0 until totalEvents) {
            assertContentEquals(expectedKeys[i], callerEvents[i].mutations.single().key)
            assertContentEquals(expectedKeys[i], retrievedEvents[i].mutations.single().key)
        }
        assertContentEquals(expectedKeys.last(), newestHit.mutations.single().key)

        // Wiping caller-owned event keys must not corrupt an active cached copy.
        val (freshEvent, freshWitness) = sampleEvent(500L, BranchScope(DomainId.random(), DomainId.random(), DomainId.random()).storageKey())
        val freshExpectedKey = freshEvent.mutations.single().key.copyOf()
        assertTrue(cache.rememberEvent(freshEvent))
        freshEvent.mutations.forEach { it.key.fill(0) }
        val isolatedHit = assertNotNull(cache.event(freshWitness))
        assertContentEquals(freshExpectedKey, isolatedHit.mutations.single().key)
        cache.clear()
        assertContentEquals(freshExpectedKey, isolatedHit.mutations.single().key)
    }
}
