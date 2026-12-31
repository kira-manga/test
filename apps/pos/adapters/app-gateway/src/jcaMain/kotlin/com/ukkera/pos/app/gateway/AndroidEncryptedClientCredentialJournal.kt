package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.gateway.setup.ClientCredentialJournalCodec
import com.ukkera.pos.app.gateway.setup.ClientCredentialJournalCodecProfile

/**
 * Actual Android credential journal over the retained native journal owner, not a supplied
 * key/path/custody callback. Construction is existing-only and module-private. This stores
 * revocation/recovery material; opening it never restores an interactive login or admits a
 * master. Native enrollment and cross-restart rollback admission are separate owner gates.
 */
public class AndroidEncryptedClientCredentialJournal private constructor(
    private val file: ClientJournalFileCore,
) : LocalClientCredentialJournal(file.deviceOwner) {
    override internal suspend fun read(): JournalRead<StoredClientCredentials> =
        when (val result = file.owned {
            object : ClientJournalTask<StoredClientCredentials> {
                override fun execute(): StoredClientCredentials = readState()
                override fun discard(value: StoredClientCredentials) { value.destroy() }
                override fun clearInputs() = Unit
            }
        }) {
            is ClientJournalOutcome.Value -> JournalRead.Value(result.value)
            ClientJournalOutcome.Unavailable -> JournalRead.Unavailable
        }

    override internal suspend fun replace(
        expectedRevision: Long,
        next: StoredClientCredentials,
    ): JournalWrite = when (val result = file.owned {
        // Admission precedes this bounded private copy. No caller-owned token is retained or
        // destroyed. The native task owns these bytes through cancellation and actual drain.
        require(expectedRevision in 0 until Long.MAX_VALUE && next.revision == expectedRevision + 1)
        val owned = encodeAndroidCredentials(next, file)
        try {
            object : ClientJournalTask<JournalWrite> {
                override fun execute(): JournalWrite {
                    val captured = decodeAndroidCredentials(owned, file)
                    try {
                        val actual = readState()
                        try {
                            if (actual.revision != expectedRevision) return JournalWrite.IDENTITY_CONFLICT
                            file.replaceManifest(owned, MAX_CLIENT_CREDENTIAL_BYTES)
                            return JournalWrite.DURABLE
                        } finally { actual.destroy() }
                    } finally { captured.destroy() }
                }
                override fun discard(value: JournalWrite) = Unit
                override fun clearInputs() { owned.fill(0) }
            }
        } catch (failure: Throwable) { owned.fill(0); throw failure }
    }) {
        is ClientJournalOutcome.Value -> result.value
        ClientJournalOutcome.Unavailable -> JournalWrite.UNAVAILABLE
    }

    private fun readState(): StoredClientCredentials =
        file.readManifest(MAX_CLIENT_CREDENTIAL_BYTES).useWiped { decodeAndroidCredentials(it, file) }

    /** Retire this journal view and drain its admitted work; the root owns native-owner close. */
    override public suspend fun close() { file.closeView() }

    override fun toString(): String = "AndroidEncryptedClientCredentialJournalV1([REDACTED])"

    internal companion object {
        /** Called only while the native owner is explicitly enrolling the untouched original C1. */
        fun originalEmptyManifest(file: ClientJournalFileCore): ByteArray =
            encodeAndroidCredentials(StoredClientCredentials(), file)

        /** Called only inside explicit, genuinely qualified paired-device credential enrollment. */
        fun pairedDeviceEmptyManifest(file: ClientJournalFileCore): ByteArray {
            check(file.kind == ClientJournalKind.CREDENTIALS && file.actorId == null)
            return encodeAndroidCredentials(StoredClientCredentials(formatVersion = 3), file)
        }

        fun fromExisting(file: ClientJournalFileCore): AndroidEncryptedClientCredentialJournal {
            check(file.kind == ClientJournalKind.CREDENTIALS && file.actorId == null)
            return AndroidEncryptedClientCredentialJournal(file)
        }

        /** Real pre-delivery decode, invoked inside the same retained native acquisition. */
        fun validateExisting(file: ClientJournalFileCore) {
            file.readManifest(MAX_CLIENT_CREDENTIAL_BYTES).useWiped {
                decodeAndroidCredentials(it, file).destroy()
            }
        }
    }
}

private fun encodeAndroidCredentials(
    state: StoredClientCredentials,
    file: ClientJournalFileCore,
): ByteArray = ClientCredentialJournalCodec.encode(
    state = state,
    owner = file.deviceOwner,
    journalId = file.journalId,
    keyId = file.keyId,
    profile = ClientCredentialJournalCodecProfile.ANDROID_JCA,
)

private fun decodeAndroidCredentials(
    bytes: ByteArray,
    file: ClientJournalFileCore,
): StoredClientCredentials = ClientCredentialJournalCodec.decode(
    bytes = bytes,
    owner = file.deviceOwner,
    journalId = file.journalId,
    keyId = file.keyId,
    profile = ClientCredentialJournalCodecProfile.ANDROID_JCA,
)
