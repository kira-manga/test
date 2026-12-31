package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.gateway.LocalClientAuthenticationBinding
import com.ukkera.pos.app.gateway.LocalClientDeviceIdentity
import com.ukkera.pos.app.gateway.LocalClientIdentity
import com.ukkera.pos.app.gateway.MAX_CLIENT_ADMINISTRATIONS
import com.ukkera.pos.app.gateway.MAX_CLIENT_ADMINISTRATION_BYTES
import com.ukkera.pos.app.gateway.MAX_CLIENT_AUTH_RECORDS
import com.ukkera.pos.app.gateway.MAX_CLIENT_CREDENTIAL_BYTES
import com.ukkera.pos.app.gateway.MAX_CLIENT_EMPLOYEE_CREATIONS
import com.ukkera.pos.app.gateway.MAX_CLIENT_EMPLOYEE_CREATION_BYTES
import com.ukkera.pos.app.gateway.MAX_CLIENT_ENROLLMENTS
import com.ukkera.pos.app.gateway.StoredClientAdministrationV1
import com.ukkera.pos.app.gateway.StoredClientCredentials
import com.ukkera.pos.app.gateway.StoredClientEmployeeCreationV1
import com.ukkera.pos.app.gateway.StoredClientEnrollmentV1
import com.ukkera.pos.app.gateway.StoredClientSessionV1
import com.ukkera.pos.app.gateway.StoredLoginAttemptV1
import com.ukkera.pos.app.gateway.StoredSessionPhaseV1
import com.ukkera.pos.app.gateway.credentialBindingV3
import com.ukkera.pos.app.gateway.credentialIdV3
import com.ukkera.pos.app.gateway.credentialTagV3
import com.ukkera.pos.app.gateway.journalJson
import com.ukkera.pos.app.gateway.useWiped
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.DomainId

/**
 * Exact wire profile for binary [StoredClientCredentials] serialization.
 * Preserves byte-for-byte compatibility across Android/JCA (`ACC1`..`ACC4`), iOS (`ICC1`..`ICC4`),
 * and legacy POSIX JVM (`1`..`4`) encrypted credential journals.
 */
internal class ClientCredentialJournalCodecProfile(
    val formatV1: Int,
    val formatV2: Int,
    val formatV3: Int,
    val formatV4: Int,
    val maxIdBytes: Int,
    val strictUuidIds: Boolean,
    val canonicalCheckMinVersion: Int,
    val validateStateBeforeEncode: Boolean = true,
) {
    fun magicForVersion(version: Int): Int = when (version) {
        1 -> formatV1
        2 -> formatV2
        3 -> formatV3
        4 -> formatV4
        else -> error("client.credentials.format")
    }

    fun versionForMagic(magic: Int): Int = when (magic) {
        formatV1 -> 1
        formatV2 -> 2
        formatV3 -> 3
        formatV4 -> 4
        else -> error("client.credentials.format")
    }

    companion object {
        val ANDROID_JCA = ClientCredentialJournalCodecProfile(
            formatV1 = 0x41434331, // "ACC1"
            formatV2 = 0x41434332, // "ACC2"
            formatV3 = 0x41434333, // "ACC3"
            formatV4 = 0x41434334, // "ACC4"
            maxIdBytes = 36,
            strictUuidIds = true,
            canonicalCheckMinVersion = 1,
            validateStateBeforeEncode = true,
        )

        val IOS = ClientCredentialJournalCodecProfile(
            formatV1 = 0x49434331, // "ICC1"
            formatV2 = 0x49434332, // "ICC2"
            formatV3 = 0x49434333, // "ICC3"
            formatV4 = 0x49434334, // "ICC4"
            maxIdBytes = 36,
            strictUuidIds = false,
            canonicalCheckMinVersion = 1,
            validateStateBeforeEncode = true,
        )

        val JVM_LEGACY = ClientCredentialJournalCodecProfile(
            formatV1 = 1,
            formatV2 = 2,
            formatV3 = 3,
            formatV4 = 4,
            maxIdBytes = 64,
            strictUuidIds = false,
            canonicalCheckMinVersion = 2,
            validateStateBeforeEncode = false,
        )
    }
}

/**
 * Shared pure-Kotlin big-endian binary codec for [StoredClientCredentials].
 * Never converts 52-byte [OpaqueCredential] tokens into String/JSON/Base64 and wipes every
 * intermediate buffer in `finally` blocks.
 */
internal object ClientCredentialJournalCodec {
    private val STRICT_UUID_V1 = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")

    fun encode(
        state: StoredClientCredentials,
        owner: LocalClientDeviceIdentity,
        journalId: DomainId,
        keyId: DomainId,
        profile: ClientCredentialJournalCodecProfile,
    ): ByteArray {
        if (profile.validateStateBeforeEncode) {
            state.validate(owner)
        }
        val out = BinaryWriter(MAX_CLIENT_CREDENTIAL_BYTES, profile)
        try {
            out.putInt(profile.magicForVersion(state.formatVersion))
            out.putLong(state.revision)
            out.putIdentity(owner)
            out.putId(journalId)
            out.putId(keyId)
            out.putInt(state.attempts.size)
            for (attempt in state.attempts) {
                out.putId(attempt.id)
                out.putText(attempt.login.value)
                out.putBinding(attempt.binding, state.formatVersion)
                out.putByte(if (attempt.explicitDeviceMove) 1 else 0)
            }
            out.putInt(state.sessions.size)
            for (session in state.sessions) {
                out.putId(session.localId)
                out.putId(session.identity.actorId)
                out.putText(session.login.value)
                out.putBinding(session.binding, state.formatVersion)
                out.putId(session.sessionId)
                out.putLong(session.generation.value)
                out.putMoment(session.accessExpiresAt)
                out.putMoment(session.workExpiresAt)
                out.putText(
                    when (session.phase) {
                        StoredSessionPhaseV1.RETAINED -> "RETAINED"
                        StoredSessionPhaseV1.REFRESH_PENDING -> "REFRESH_PENDING"
                        StoredSessionPhaseV1.REVOCATION_PENDING -> "REVOCATION_PENDING"
                    },
                )
                out.putByte(if (session.originalRevoked) 1 else 0)
                session.access.useBytes { check(it.size == 52); out.putBytes(it) }
                session.refresh.useBytes { check(it.size == 52); out.putBytes(it) }
            }
            out.putInt(state.enrollments.size)
            for (entry in state.enrollments) {
                out.putText(journalJson.encodeToString(StoredClientEnrollmentV1.serializer(), entry))
            }
            if (state.formatVersion >= 2) {
                out.putInt(state.administrations.size)
                for (entry in state.administrations) {
                    out.putText(journalJson.encodeToString(StoredClientAdministrationV1.serializer(), entry))
                }
            }
            if (state.formatVersion >= 4) {
                out.putInt(state.employeeCreations.size)
                for (entry in state.employeeCreations) {
                    entry.copyWireBytes().useWiped { bytes ->
                        out.putInt(bytes.size)
                        out.putBytes(bytes)
                    }
                }
            }
            return out.copyResult()
        } finally {
            out.wipe()
        }
    }

    fun decode(
        bytes: ByteArray,
        owner: LocalClientDeviceIdentity,
        journalId: DomainId,
        keyId: DomainId,
        profile: ClientCredentialJournalCodecProfile,
    ): StoredClientCredentials {
        check(bytes.size in 1..MAX_CLIENT_CREDENTIAL_BYTES)
        val sessions = ArrayList<StoredClientSessionV1>()
        try {
            val input = BinaryReader(bytes, profile)
            val version = profile.versionForMagic(input.readInt())
            val revision = input.readLong()
            check(
                revision >= 0L &&
                    input.readIdentity() == owner &&
                    input.readId() == journalId &&
                    input.readId() == keyId,
            )
            val attempts = List(input.readCount(MAX_CLIENT_AUTH_RECORDS)) {
                StoredLoginAttemptV1(
                    input.readId(),
                    LocalLoginIdentifier(input.readText(256)),
                    input.readBinding(version),
                    input.readFlag(),
                )
            }
            repeat(input.readCount(MAX_CLIENT_AUTH_RECORDS - attempts.size)) {
                val localId = input.readId()
                val actor = input.readId()
                val login = LocalLoginIdentifier(input.readText(256))
                val binding = input.readBinding(version)
                val sessionId = input.readId()
                val generation = SessionGeneration(input.readLong())
                val accessExpiry = input.readMoment()
                val workExpiry = input.readMoment()
                val phase = when (input.readText(32)) {
                    "RETAINED" -> StoredSessionPhaseV1.RETAINED
                    "REFRESH_PENDING" -> StoredSessionPhaseV1.REFRESH_PENDING
                    "REVOCATION_PENDING" -> StoredSessionPhaseV1.REVOCATION_PENDING
                    else -> error("client.credentials.phase")
                }
                val revoked = input.readFlag()
                var access: OpaqueCredential? = null
                var refresh: OpaqueCredential? = null
                try {
                    access = input.readToken()
                    refresh = input.readToken()
                    sessions.add(
                        StoredClientSessionV1(
                            localId,
                            LocalClientIdentity(owner.scope, actor, owner.deviceId),
                            login,
                            binding,
                            sessionId,
                            generation,
                            accessExpiry,
                            workExpiry,
                            phase,
                            revoked,
                            requireNotNull(access),
                            requireNotNull(refresh),
                        ),
                    )
                    access = null
                    refresh = null
                } finally {
                    access?.destroy()
                    refresh?.destroy()
                }
            }
            val enrollments = List(input.readCount(MAX_CLIENT_ENROLLMENTS)) {
                journalJson.decodeFromString(StoredClientEnrollmentV1.serializer(), input.readText(512 * 1024))
            }
            val administrations = if (version == 1) {
                emptyList()
            } else {
                List(input.readCount(MAX_CLIENT_ADMINISTRATIONS)) {
                    journalJson.decodeFromString(
                        StoredClientAdministrationV1.serializer(),
                        input.readText(MAX_CLIENT_ADMINISTRATION_BYTES),
                    )
                }
            }
            val employeeCreations = if (version < 4) {
                emptyList()
            } else {
                List(input.readCount(MAX_CLIENT_EMPLOYEE_CREATIONS)) {
                    val size = input.readInt()
                    check(size in 1..MAX_CLIENT_EMPLOYEE_CREATION_BYTES && size <= input.remaining)
                    input.readBytes(size).useWiped { StoredClientEmployeeCreationV1.decode(it, owner) }
                }
            }
            check(!input.hasRemaining())
            val state = StoredClientCredentials(
                revision,
                attempts,
                sessions,
                enrollments,
                administrations,
                version,
                employeeCreations,
            )
            state.validate(owner)
            if (version >= profile.canonicalCheckMinVersion) {
                encode(state, owner, journalId, keyId, profile).useWiped { canonical ->
                    check(canonical.contentEquals(bytes))
                }
            }
            return state
        } catch (failure: Throwable) {
            sessions.forEach { it.destroy() }
            throw failure
        }
    }

    private class BinaryWriter(
        private val maxBytes: Int,
        private val profile: ClientCredentialJournalCodecProfile,
    ) {
        private val buf = ByteArray(maxBytes)
        private var pos = 0

        fun putByte(v: Byte) {
            check(pos + 1 <= maxBytes)
            buf[pos++] = v
        }

        fun putInt(v: Int) {
            check(pos + 4 <= maxBytes)
            buf[pos++] = ((v ushr 24) and 0xff).toByte()
            buf[pos++] = ((v ushr 16) and 0xff).toByte()
            buf[pos++] = ((v ushr 8) and 0xff).toByte()
            buf[pos++] = (v and 0xff).toByte()
        }

        fun putLong(v: Long) {
            putInt((v ushr 32).toInt())
            putInt((v and 0xffffffffL).toInt())
        }

        fun putBytes(bytes: ByteArray) {
            check(pos + bytes.size <= maxBytes)
            bytes.copyInto(buf, pos)
            pos += bytes.size
        }

        fun putText(value: String) {
            value.encodeToByteArray(throwOnInvalidSequence = true).useWiped { raw ->
                putInt(raw.size)
                putBytes(raw)
            }
        }

        fun putId(id: DomainId) {
            if (profile.strictUuidIds) {
                check(STRICT_UUID_V1.matches(id.value))
            }
            putText(id.value)
        }

        fun putIdentity(owner: LocalClientDeviceIdentity) {
            putId(owner.scope.organizationId)
            putId(owner.scope.companyId)
            putId(owner.scope.branchId)
            putId(owner.deviceId)
        }

        fun putMoment(moment: MonotonicMoment) {
            putId(moment.bootId)
            putLong(moment.elapsedMillis)
        }

        fun putBinding(binding: LocalClientAuthenticationBinding, version: Int) {
            if (version >= 3) {
                putByte(binding.credentialTagV3())
                putId(binding.credentialIdV3())
            } else {
                check(version in 1..2 && binding is LocalClientAuthenticationBinding.MasterServiceIncarnation)
                putId(binding.serviceIncarnationId)
            }
        }

        fun copyResult(): ByteArray = buf.copyOf(pos)
        fun wipe() {
            buf.fill(0)
        }
    }

    private class BinaryReader(
        private val buf: ByteArray,
        private val profile: ClientCredentialJournalCodecProfile,
    ) {
        private var pos = 0
        val remaining: Int get() = buf.size - pos
        fun hasRemaining(): Boolean = pos < buf.size

        fun readByte(): Byte {
            check(remaining >= 1)
            return buf[pos++]
        }

        fun readFlag(): Boolean = when (readByte().toInt()) {
            0 -> false
            1 -> true
            else -> error("client.credentials.flag")
        }

        fun readInt(): Int {
            check(remaining >= 4)
            val v = ((buf[pos].toInt() and 0xff) shl 24) or
                ((buf[pos + 1].toInt() and 0xff) shl 16) or
                ((buf[pos + 2].toInt() and 0xff) shl 8) or
                (buf[pos + 3].toInt() and 0xff)
            pos += 4
            return v
        }

        fun readLong(): Long {
            val hi = readInt().toLong() and 0xffffffffL
            val lo = readInt().toLong() and 0xffffffffL
            return (hi shl 32) or lo
        }

        fun readCount(max: Int): Int {
            val n = readInt()
            check(n in 0..max)
            return n
        }

        fun readBytes(len: Int): ByteArray {
            check(len in 0..remaining)
            val out = buf.copyOfRange(pos, pos + len)
            pos += len
            return out
        }

        fun readText(max: Int): String {
            val size = readInt()
            check(size in 1..max && size <= remaining)
            return readBytes(size).useWiped { it.decodeToString(throwOnInvalidSequence = true) }
        }

        fun readId(): DomainId = readText(profile.maxIdBytes).let {
            if (profile.strictUuidIds) check(STRICT_UUID_V1.matches(it))
            DomainId(it)
        }

        fun readIdentity(): LocalClientDeviceIdentity =
            LocalClientDeviceIdentity(BranchScope(readId(), readId(), readId()), readId())

        fun readMoment(): MonotonicMoment = MonotonicMoment(readId(), readLong())

        fun readBinding(version: Int): LocalClientAuthenticationBinding =
            if (version >= 3) {
                credentialBindingV3(readByte(), readId())
            } else {
                check(version in 1..2)
                LocalClientAuthenticationBinding.MasterServiceIncarnation(readId())
            }

        fun readToken(): OpaqueCredential = readBytes(52).useWiped(::OpaqueCredential)
    }
}
