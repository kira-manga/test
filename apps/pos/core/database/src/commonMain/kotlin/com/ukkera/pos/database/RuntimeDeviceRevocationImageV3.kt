package com.ukkera.pos.database

import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/** Separate image grammar for a readmitted device's actual revisioned withdrawal. */
@Serializable
internal data class RuntimeDeviceRevocationImageV3(
    override val tableTag: Int,
    override val recordId: DomainId,
    override val revision: Revision,
    override val plaintextDigest: PayloadDigest,
) : RuntimeAdditionalDeviceRevocationImage {
    override val table: RuntimeHistoryTableV2 get() = RuntimeHistoryTableV2.fromTag(tableTag)
    override val mutation: RuntimeHistoryMutationKindV2 get() = if (table == RuntimeHistoryTableV2.AUTH_EVENT)
        RuntimeHistoryMutationKindV2.INSERT else RuntimeHistoryMutationKindV2.UPDATE

    override fun validate() {
        require(table in setOf(RuntimeHistoryTableV2.ADMISSION, RuntimeHistoryTableV2.ACCOUNT, RuntimeHistoryTableV2.AUTH_EVENT))
        if (table == RuntimeHistoryTableV2.ADMISSION) require(revision.value >= 3L && revision.value % 2L == 1L)
        if (table == RuntimeHistoryTableV2.AUTH_EVENT) require(revision == Revision(0))
    }
    override fun key(scope: BranchScope): ByteArray {
        validate()
        return runtimeSecurityKey(table, listOf(scope.storageKey(), recordId.value))
    }
    override fun matches(binding: ProtectedLocalBinding): Boolean = revision == binding.revision &&
        recordId == binding.key.recordId && table.protectedTable == binding.key.table
    override fun toString(): String = "RuntimeDeviceRevocationImageV3([REDACTED])"

    companion object {
        fun capture(binding: ProtectedLocalBinding, digest: PayloadDigest): RuntimeDeviceRevocationImageV3 {
            val table = RuntimeHistoryTableV2.entries.single { it.protectedTable == binding.key.table }
            return RuntimeDeviceRevocationImageV3(table.tag, binding.key.recordId, binding.revision, digest).also { it.validate() }
        }
        fun capture(key: ProtectedLocalRecordKey, revision: Revision, bytes: ByteArray): RuntimeDeviceRevocationImageV3 =
            try { capture(ProtectedLocalBinding(key, revision), sha256(bytes)) } finally { bytes.fill(0) }
    }
}
