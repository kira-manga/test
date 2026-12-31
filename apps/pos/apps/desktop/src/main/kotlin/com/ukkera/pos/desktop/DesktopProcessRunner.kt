package com.ukkera.pos.desktop

import java.util.concurrent.TimeUnit

/**
 * Cross-OS bounded subprocess runner used by Windows, macOS, and Linux service agents and
 * diagnostics. Measures one deadline from process start and drains merged stdout/stderr
 * concurrently within [maxOutputChars] so neither silent stalls nor noisy output can hang or OOM.
 */
internal object DesktopProcessRunner {
    fun runBoundedProcess(
        command: List<String>,
        timeoutMillis: Long = 30_000L,
        maxOutputChars: Int = 400,
    ): Pair<Int, String> {
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val captured = StringBuilder(minOf(maxOutputChars, 4096))
        val drainer = Thread({
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                    val chunk = CharArray(256)
                    while (true) {
                        val count = reader.read(chunk)
                        if (count < 0) break
                        val remaining = maxOutputChars - captured.length
                        if (remaining > 0) {
                            captured.append(chunk, 0, minOf(count, remaining))
                        }
                    }
                }
            }
        }, "ukkera-bounded-process-drain").apply {
            isDaemon = true
            start()
        }
        val finished = try {
            process.waitFor(timeoutMillis, TimeUnit.MILLISECONDS)
        } catch (interrupted: InterruptedException) {
            process.destroyForcibly()
            runCatching { process.waitFor(5, TimeUnit.SECONDS) }
            runCatching { process.inputStream.close() }
            runCatching { drainer.join(1_000L) }
            Thread.currentThread().interrupt()
            throw interrupted
        }
        if (!finished) {
            process.destroyForcibly()
            runCatching { process.waitFor(5, TimeUnit.SECONDS) }
            runCatching { process.inputStream.close() }
            runCatching { drainer.join(1_000L) }
            error("${command.firstOrNull() ?: "process"} timed out after ${timeoutMillis}ms")
        }
        runCatching { drainer.join(2_000L) }
        return process.exitValue() to captured.toString().trim()
    }
}
