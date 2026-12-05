package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryReadPassV2
import kotlin.time.TimeSource

internal enum class RuntimeHistoryColdPhase { CAPTURE, REPLAY }
internal enum class RuntimeHistoryColdIo { ORIGINAL, WORKSPACE_READ, WORKSPACE_WRITE }

/** Optional timing of actual calls on the same read owner. No row data is retained. */
internal class RuntimeHistoryColdProfile {
    private var sinceBoundary = TimeSource.Monotonic.markNow()
    private val calls = LongArray(RuntimeHistoryColdIo.entries.size)
    private val nanos = LongArray(calls.size)

    inline fun <T> measure(io: RuntimeHistoryColdIo, block: () -> T): T {
        val start = TimeSource.Monotonic.markNow()
        try { return block() }
        finally {
            calls[io.ordinal]++
            nanos[io.ordinal] += start.elapsedNow().inWholeNanoseconds
        }
    }

    fun completed(phase: RuntimeHistoryColdPhase, pass: NativeHistoryReadPassV2, table: RuntimeHistoryTableV2) {
        val elapsed = sinceBoundary.elapsedNow().inWholeNanoseconds
        try {
            reportRetainedOriginalReadProfile("POS_COLD_PASS ${phase.name} ${pass.name} ${table.name} " +
                "elapsed_ns=$elapsed original_calls=${calls[0]} original_ns=${nanos[0]} " +
                "workspace_reads=${calls[1]} workspace_read_ns=${nanos[1]} " +
                "workspace_writes=${calls[2]} workspace_write_ns=${nanos[2]}")
        } catch (_: Throwable) { /* Observation cannot affect the protected read. */ }
        reset()
    }

    fun reset() {
        calls.fill(0)
        nanos.fill(0)
        sinceBoundary = TimeSource.Monotonic.markNow()
    }
}

internal inline fun <T> RuntimeHistoryColdProfile?.observe(io: RuntimeHistoryColdIo, block: () -> T): T =
    if (this == null) block() else measure(io, block)
