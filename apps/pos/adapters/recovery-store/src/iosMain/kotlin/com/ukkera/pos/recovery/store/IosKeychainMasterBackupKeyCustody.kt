package com.ukkera.pos.recovery.store

import com.ukkera.pos.security.IosSelfOwnedStorageKey
import com.ukkera.pos.security.SelfOwnedIosCompositionNamespaceV1
import com.ukkera.pos.types.DomainId

/**
 * iOS Keychain + Apple CryptoKit AES-256-GCM key custody for Master full-state backups.
 * Wraps a non-exportable [IosSelfOwnedStorageKey] using its bounded 4 MiB backup-chunk API;
 * missing or locked keys fail closed.
 */
public class IosKeychainMasterBackupKeyCustody(
    override val keyId: String,
    private val key: IosSelfOwnedStorageKey,
) : MasterBackupKeyCustody {
    override suspend fun seal(aad: ByteArray, plaintext: ByteArray): ByteArray = iosIo {
        key.sealBackupChunk(plaintext = plaintext, aad = aad)
    }

    override suspend fun open(aad: ByteArray, sealed: ByteArray): ByteArray = iosIo {
        key.openBackupChunk(envelope = sealed, aad = aad)
    }

    public fun close() {
        key.close()
    }

    override fun toString(): String = "IosKeychainMasterBackupKeyCustody([REDACTED])"

    public companion object {
        public fun openOrCreate(
            namespace: SelfOwnedIosCompositionNamespaceV1,
            purpose: String,
            keyIdFilePath: String,
            appIdGroup: String?,
        ): IosKeychainMasterBackupKeyCustody {
            val existingId = readKeyIdIfPresent(keyIdFilePath)
            val (keyId, storageKey) = if (existingId != null) {
                existingId to IosSelfOwnedStorageKey.reopenExistingOnly(
                    composition = namespace,
                    purpose = purpose,
                    keyId = existingId,
                    appIdGroup = appIdGroup,
                )
            } else {
                val createdId = DomainId.random()
                val createdKey = IosSelfOwnedStorageKey.createNew(
                    composition = namespace,
                    purpose = purpose,
                    keyId = createdId,
                    appIdGroup = appIdGroup,
                )
                try {
                    val parent = parentPath(keyIdFilePath)
                    ensureIosPrivateDirectory(parent)
                    writeIosPrivateFileAtomic(keyIdFilePath, createdId.value.encodeToByteArray(), replaceExisting = false)
                } catch (failure: Throwable) {
                    createdKey.close()
                    throw failure
                }
                createdId to createdKey
            }
            return IosKeychainMasterBackupKeyCustody("ios-keychain:${keyId.value}", storageKey)
        }

        private fun readKeyIdIfPresent(path: String): DomainId? {
            if (!iosPathExists(path)) return null
            val text = readIosFileBytes(path, 128).decodeToString(throwOnInvalidSequence = true).trim()
            return DomainId(text)
        }
    }
}
