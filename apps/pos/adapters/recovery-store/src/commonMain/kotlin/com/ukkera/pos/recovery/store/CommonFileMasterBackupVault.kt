package com.ukkera.pos.recovery.store

import com.ukkera.pos.types.DomainId

internal interface BackupVaultFileOps {
    suspend fun <T> runIo(block: () -> T): T
    fun listEntryNames(): List<String>
    fun listRegularFileNames(): List<String>
    fun regularFileSize(name: String): Long
    fun readRegularFileBytes(name: String, maxBytes: Int): ByteArray
    fun createArchiveWriter(backupId: DomainId, suffix: String): MasterBackupArchiveWriter
    fun openArchiveReader(backupId: DomainId, suffix: String): MasterBackupArchiveReader
    fun deleteArchive(backupId: DomainId, suffix: String)
    fun writeChainHeadAtomic(targetName: String, bytes: ByteArray)
    fun deleteSupersededChainHeads(names: List<String>)
}

/**
 * Shared vault orchestration for JCA (JVM/Android) and iOS file-backed backup vaults:
 * `.ukmsb` archive enumeration/sorting, append-only 19-digit `chain-head.` numbering,
 * predecessor retention (keeping one predecessor), and bounded chain-head reads (`<= 4096` bytes).
 */
internal class CommonFileMasterBackupVault(
    private val ops: BackupVaultFileOps,
) : MasterBackupVault {
    override suspend fun archiveIds(): List<DomainId> = ops.runIo {
        ops.listEntryNames()
            .filter { it.endsWith(SUFFIX) }
            .mapNotNull { name -> runCatching { DomainId(name.removeSuffix(SUFFIX)) }.getOrNull() }
            .sortedBy { it.value }
    }

    override suspend fun create(backupId: DomainId): MasterBackupArchiveWriter = ops.runIo {
        ops.createArchiveWriter(backupId, SUFFIX)
    }

    override suspend fun open(backupId: DomainId): MasterBackupArchiveReader = ops.runIo {
        ops.openArchiveReader(backupId, SUFFIX)
    }

    override suspend fun delete(backupId: DomainId): Unit = ops.runIo {
        ops.deleteArchive(backupId, SUFFIX)
    }

    override suspend fun readChainHead(): ByteArray? = ops.runIo {
        val heads = headFiles()
        heads.lastOrNull()?.let { (_, name) ->
            check(ops.regularFileSize(name) in 1L..MAX_HEAD)
            ops.readRegularFileBytes(name, MAX_HEAD)
        }
    }

    override suspend fun writeChainHead(bytes: ByteArray): Unit = ops.runIo {
        require(bytes.size in 1..MAX_HEAD)
        val heads = headFiles()
        val next = (heads.lastOrNull()?.first ?: 0L) + 1L
        val targetName = HEAD_PREFIX + next.toString().padStart(19, '0')
        ops.writeChainHeadAtomic(targetName, bytes)
        // Older heads are superseded only after the new head is durable; keep one predecessor.
        val superseded = heads.dropLast(1).map { it.second }
        if (superseded.isNotEmpty()) {
            ops.deleteSupersededChainHeads(superseded)
        }
    }

    private fun headFiles(): List<Pair<Long, String>> = ops.listRegularFileNames()
        .filter { it.startsWith(HEAD_PREFIX) }
        .mapNotNull { name -> name.removePrefix(HEAD_PREFIX).toLongOrNull()?.let { it to name } }
        .sortedBy { it.first }

    companion object {
        const val SUFFIX: String = ".ukmsb"
        const val HEAD_PREFIX: String = "chain-head."
        const val MAX_HEAD: Int = 4096
    }
}
