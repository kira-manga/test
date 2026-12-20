package com.ukkera.pos.rpc

import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalAuthenticationDenial
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalSessionTokens
import com.ukkera.pos.security.LocalSessionView
import com.ukkera.pos.security.MonotonicMoment
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * Verifies reflection-free Kotlin Multiplatform (JVM + iOS Kotlin/Native) serialization of
 * [LocalRpcAuthenticationRequest] and [LocalRpcAuthenticationResponse], including explicit
 * nullable [LocalAuthenticationDenial] decoding when `encodeDefaults = true` or `false`.
 */
class LocalRpcAuthenticationWireRoundTripTest {

    private val jsonWithDefaults = Json { encodeDefaults = true }
    private val jsonCompact = Json { encodeDefaults = false }

    private fun testTokenBytes(prefix: String, sessionId: DomainId): ByteArray {
        val bytes = ByteArray(52) { index -> ((index * 13 + 7) and 0xFF).toByte() }
        prefix.indices.forEach { i -> bytes[i] = prefix[i].code.toByte() }
        val hex = sessionId.value.replace("-", "")
        for (i in 0 until 16) {
            bytes[4 + i] = ((hex[i * 2].digitToInt(16) shl 4) or hex[i * 2 + 1].digitToInt(16)).toByte()
        }
        return bytes
    }

    @Test
    fun authenticatedResponseRoundTripsWithExplicitNullDenialAndCompactJson() {
        val scope = BranchScope(DomainId.random(), DomainId.random(), DomainId.random())
        val actorId = DomainId.random()
        val deviceId = DomainId.random()
        val sessionId = DomainId.random()
        val bootId = DomainId.random()
        val policy = ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = Revision(1),
            grants = emptyList(),
            sessionPolicy = LocalSessionPolicy(1),
            throttlePolicy = ThrottlePolicy(),
        )
        val view = LocalSessionView(
            actorId = actorId,
            scope = scope,
            deviceId = deviceId,
            sessionId = sessionId,
            generation = SessionGeneration(1),
            login = LocalLoginIdentifier("cashier1"),
            policy = policy,
            accessExpiresAt = MonotonicMoment(bootId, 10_000L),
            workExpiresAt = MonotonicMoment(bootId, 60_000L),
        )

        for (codec in listOf(jsonWithDefaults, jsonCompact)) {
            val tokens = LocalSessionTokens(
                view = view,
                access = OpaqueCredential(testTokenBytes("ULA1", sessionId)),
                refresh = OpaqueCredential(testTokenBytes("ULR1", sessionId)),
            )
            val outgoing = LocalRpcAuthenticationResponse.capture(
                LocalRpcAuthenticationAction.LOGIN,
                LocalAuthenticationResult.Authenticated(tokens),
            )
            val wire = codec.encodeToString(LocalRpcAuthenticationResponseSerializer, outgoing)
            val decoded = codec.decodeFromString(LocalRpcAuthenticationResponseSerializer, wire)
            val result = decoded.authenticationResult()
            val auth = assertIs<LocalAuthenticationResult.Authenticated>(result)
            try {
                assertEquals(actorId, auth.tokens.view.actorId)
                assertEquals(deviceId, auth.tokens.view.deviceId)
                assertEquals(sessionId, auth.tokens.view.sessionId)
                assertEquals(LocalLoginIdentifier("cashier1"), auth.tokens.view.login)
            } finally {
                auth.tokens.destroy()
            }
        }
    }

    @Test
    fun deniedResponseRoundTripsEveryLocalAuthenticationDenialValue() {
        for (denial in LocalAuthenticationDenial.entries) {
            for (codec in listOf(jsonWithDefaults, jsonCompact)) {
                val outgoing = LocalRpcAuthenticationResponse.capture(
                    LocalRpcAuthenticationAction.LOGIN,
                    LocalAuthenticationResult.Denied(denial),
                )
                val wire = codec.encodeToString(LocalRpcAuthenticationResponseSerializer, outgoing)
                val decoded = codec.decodeFromString(LocalRpcAuthenticationResponseSerializer, wire)
                val result = decoded.authenticationResult()
                assertEquals(LocalAuthenticationResult.Denied(denial), result)
            }
        }
    }

    @Test
    fun loginRequestRoundTripsWithoutReflection() {
        val exchangeId = DomainId.random().value
        val request = LocalRpcAuthenticationRequest(
            exchangeId = exchangeId,
            action = LocalRpcAuthenticationAction.LOGIN,
            login = "crossmanager",
            password = "Mgr!testpassword".toCharArray(),
            explicitDeviceMove = true,
        )
        val wire = jsonWithDefaults.encodeToString(LocalRpcAuthenticationRequestSerializer, request)
        request.destroy()
        val decoded = jsonWithDefaults.decodeFromString(LocalRpcAuthenticationRequestSerializer, wire)
        try {
            assertEquals(exchangeId, decoded.exchangeId)
            assertEquals(LocalRpcAuthenticationAction.LOGIN, decoded.action)
            assertEquals("crossmanager", decoded.login)
            assertEquals(true, decoded.explicitDeviceMove)
        } finally {
            decoded.destroy()
        }
    }
}
