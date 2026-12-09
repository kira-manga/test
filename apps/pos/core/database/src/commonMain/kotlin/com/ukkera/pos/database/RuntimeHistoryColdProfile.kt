package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryReadPassV2
import kotlin.time.TimeSource

internal enum class RuntimeHistoryColdPhase { CAPTURE, REPLAY }
internal enum class RuntimeHistoryColdIo { ORIGINAL, WORKSPACE_READ, WORKSPACE_WRITE }
internal enum class RuntimeHistoryColdReadOp(val label: String) {
    MATCHES_BATCH("matchesBatch"),
    EXACT("exact"),
    FLOOR("floor"),
    EXACT_PAYLOAD("exactPayload"),
    EXACT_PAYLOADS("exactPayloads"),
    FLOOR_PAYLOAD("floorPayload"),
    FLOOR_PAYLOADS("floorPayloads"),
    KEY_FLOOR_PAYLOADS("keyFloorPayloads"),
    SMALL_PAYLOAD("smallPayload"),
    ORDERED_SMALL("orderedSmall"),
    ORDERED_VAR("orderedVar"),
    RANGE_PAYLOADS("rangePayloads"),
    PAYLOAD_BATCH("payloadBatch"),
    OPEN_CURSOR("openCursor"),
    NEXT_PAGE("nextPage"),
}

/** Optional timing of actual calls on the same read owner. No row data is retained. */
internal class RuntimeHistoryColdProfile {
    private var sinceBoundary = TimeSource.Monotonic.markNow()
    private val calls = LongArray(RuntimeHistoryColdIo.entries.size)
    private val nanos = LongArray(calls.size)
    private val readOpCalls = LongArray(RuntimeHistoryColdReadOp.entries.size)
    private val readOpNanos = LongArray(readOpCalls.size)
    private var nextTick = 10_000L

    private fun maybeTick() {
        val total = calls[RuntimeHistoryColdIo.WORKSPACE_READ.ordinal] + calls[RuntimeHistoryColdIo.WORKSPACE_WRITE.ordinal]
        if (total < nextTick) return
        nextTick += 10_000L
        try {
            val ops = buildString {
                for (op in RuntimeHistoryColdReadOp.entries) {
                    val count = readOpCalls[op.ordinal]
                    if (count > 0L) {
                        append(' ').append(op.label).append('=').append(count).append('/').append(readOpNanos[op.ordinal] / 1_000_000L).append("ms")
                    }
                }
            }
            reportRetainedOriginalReadProfile("POS_COLD_TICK elapsed_ms=${sinceBoundary.elapsedNow().inWholeMilliseconds} " +
                "reads=${calls[1]}/${nanos[1] / 1_000_000L}ms writes=${calls[2]}/${nanos[2] / 1_000_000L}ms$ops")
        } catch (_: Throwable) { }
    }

    inline fun <T> measure(io: RuntimeHistoryColdIo, block: () -> T): T {
        val start = TimeSource.Monotonic.markNow()
        try { return block() }
        finally {
            calls[io.ordinal]++
            nanos[io.ordinal] += start.elapsedNow().inWholeNanoseconds
            maybeTick()
        }
    }

    inline fun <T> measureRead(op: RuntimeHistoryColdReadOp, block: () -> T): T {
        val start = TimeSource.Monotonic.markNow()
        try { return block() }
        finally {
            val dt = start.elapsedNow().inWholeNanoseconds
            calls[RuntimeHistoryColdIo.WORKSPACE_READ.ordinal]++
            nanos[RuntimeHistoryColdIo.WORKSPACE_READ.ordinal] += dt
            readOpCalls[op.ordinal]++
            readOpNanos[op.ordinal] += dt
            maybeTick()
        }
    }

    fun completed(phase: RuntimeHistoryColdPhase, pass: NativeHistoryReadPassV2, table: RuntimeHistoryTableV2) {
        val elapsed = sinceBoundary.elapsedNow().inWholeNanoseconds
        try {
            val ops = buildString {
                for (op in RuntimeHistoryColdReadOp.entries) {
                    val count = readOpCalls[op.ordinal]
                    if (count > 0L) {
                        append(' ')
                        append(op.label)
                        append('=')
                        append(count)
                        append('/')
                        append(readOpNanos[op.ordinal] / 1_000_000L)
                        append("ms")
                    }
                }
            }
            reportRetainedOriginalReadProfile("POS_COLD_PASS ${phase.name} ${pass.name} ${table.name} " +
                "elapsed_ns=$elapsed original_calls=${calls[0]} original_ns=${nanos[0]} " +
                "workspace_reads=${calls[1]} workspace_read_ns=${nanos[1]} " +
                "workspace_writes=${calls[2]} workspace_write_ns=${nanos[2]}$ops")
        } catch (_: Throwable) { /* Observation cannot affect the protected read. */ }
        reset()
    }

    fun callCount(io: RuntimeHistoryColdIo): Long = calls[io.ordinal]

    fun reset() {
        calls.fill(0)
        nanos.fill(0)
        readOpCalls.fill(0)
        readOpNanos.fill(0)
        nextTick = 10_000L
        sinceBoundary = TimeSource.Monotonic.markNow()
    }
}

internal inline fun <T> RuntimeHistoryColdProfile?.observe(io: RuntimeHistoryColdIo, block: () -> T): T =
    if (this == null) block() else measure(io, block)

internal inline fun <T> RuntimeHistoryColdProfile?.observeRead(op: RuntimeHistoryColdReadOp, block: () -> T): T =
    if (this == null) block() else measureRead(op, block)
