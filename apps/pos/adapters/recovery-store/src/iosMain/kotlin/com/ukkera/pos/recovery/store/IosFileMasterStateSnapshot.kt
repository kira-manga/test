@file:OptIn(kotlinx.cinterop.ExperimentalForeignApi::class)

package com.ukkera.pos.recovery.store

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.EINTR
import platform.posix.close
import platform.posix.errno
import platform.posix.read
import platform.posix.unlink

/** Private consistent SQLite snapshot captured from an operational iOS Master. */
public class IosFileMasterStateSnapshot(
    private val filePath: String,
    override val facts: MasterStateCaptureFacts,
) : MasterStateSnapshot {
    override suspend fun read(offset: Long, max: Int): ByteArray = iosIo {
        require(offset >= 0L && max >= 0)
        val (fd, total) = openRegularFileReadOnly(filePath)
        try {
            val toRead = minOf(max.toLong(), total - offset).toInt().coerceAtLeast(0)
            if (toRead == 0) return@iosIo ByteArray(0)
            val out = ByteArray(toRead)
            preadAllFromFd(fd, out, offset)
            out
        } finally {
            close(fd)
        }
    }

    override suspend fun discard(): Unit = iosIo {
        if (iosPathExists(filePath)) {
            check(unlink(filePath) == 0) { "Failed to discard temporary snapshot (errno=$errno)" }
        }
    }

    override fun toString(): String = "IosFileMasterStateSnapshot([REDACTED])"

    public companion object {
        public suspend fun measure(filePath: String): Pair<Long, String> = iosIo {
            val hasher = MasterBackupSha256()
            var total = 0L
            val (fd, _) = openRegularFileReadOnly(filePath)
            try {
                val buf = ByteArray(64 * 1024)
                buf.usePinned { pinned ->
                    while (true) {
                        val n = read(fd, pinned.addressOf(0), buf.size.toULong())
                        if (n < 0L) {
                            if (errno == EINTR) continue
                            error("Read error measuring snapshot (errno=$errno)")
                        }
                        if (n == 0L) break
                        hasher.update(buf, 0, n.toInt())
                        total += n
                    }
                }
            } finally {
                close(fd)
            }
            total to hasher.digestHex()
        }

        public suspend fun readSchema(filePath: String): Pair<Int, String> = iosIo {
            openIosImmutableReadOnly(filePath).use { conn ->
                conn.queryLong("PRAGMA main.user_version").toInt() to
                    conn.queryText("SELECT identity_hash FROM room_master_table WHERE id=42")
            }
        }
    }
}
