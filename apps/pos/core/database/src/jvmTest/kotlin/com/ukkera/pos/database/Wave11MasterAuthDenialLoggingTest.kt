package com.ukkera.pos.database

import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.diagnostics.PosDiagBatchEnvelope
import com.ukkera.pos.diagnostics.PosDiagConfig
import com.ukkera.pos.diagnostics.PosDiagTransport
import com.ukkera.pos.security.LocalAuthenticationDenial
import com.ukkera.pos.security.LocalAuthenticationResult
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.types.DomainId
import java.nio.file.Files
import java.nio.file.Path
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject

/**
 * Wave 11 Track 1 regression test for F-03:
 * Master emits redacted `rpc.master.auth` / `sign_in_denied` diagnostics with static safe reason
 * buckets on every authentication refusal path, leaking ZERO usernames, passwords, or tokens.
 */
class Wave11MasterAuthDenialLoggingTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun masterLogsRedactedStaticReasonBucketsWithZeroSecretsOnAllSignInRefusals() = runBlocking {
        val shipped = mutableListOf<PosDiagBatchEnvelope>()
        PosDiag.resetForTest(
            testConfig = PosDiagConfig(
                endpoint = "https://example.invalid/pos-logs/v1/ingest",
                ingestToken = "test-token",
                deviceId = "test-master",
                sessionId = "sess-f03",
                appVersion = "test-1.0",
                platform = "JVM",
                localConsoleEnabled = false,
                remoteShippingEnabled = true,
            ),
            testTransport = PosDiagTransport { _, _, bytes ->
                shipped += json.decodeFromString(PosDiagBatchEnvelope.serializer(), bytes.decodeToString())
                202
            },
        )

        fixture("f03-denial-logging") { f ->
            val knownConnectionId = f.access("A").connectionId
            val secretPassword = "WrongSecretPassword!8899"
            val missingLogin = "nonexistent.iphone.user"

            // 1. Password length too short (< 4)
            val shortPass = assertIs<LocalAuthenticationResult.Denied>(
                f.endpoint.signIn(knownConnectionId, LocalLoginIdentifier(missingLogin), "123".toCharArray()),
            )
            assertEquals(LocalAuthenticationDenial.AUTHENTICATION_REFUSED, shortPass.reason)

            // 2. Unknown connection / peer unavailable
            val unknownPeer = assertIs<LocalAuthenticationResult.Denied>(
                f.endpoint.signIn(DomainId.random(), LocalLoginIdentifier(missingLogin), secretPassword.toCharArray()),
            )
            assertEquals(LocalAuthenticationDenial.AUTHENTICATION_REFUSED, unknownPeer.reason)

            // 3. Unknown login on valid admitted peer (pre-Argon2 refusal)
            val unknownLogin = assertIs<LocalAuthenticationResult.Denied>(
                f.endpoint.signIn(knownConnectionId, LocalLoginIdentifier(missingLogin), secretPassword.toCharArray()),
            )
            assertEquals(LocalAuthenticationDenial.AUTHENTICATION_REFUSED, unknownLogin.reason)

            // 4. Valid login + wrong password (post-Argon2 refusal)
            val validLogin = f.tokens("A").view.login
            val wrongPass = assertIs<LocalAuthenticationResult.Denied>(
                f.endpoint.signIn(knownConnectionId, validLogin, secretPassword.toCharArray()),
            )
            assertEquals(LocalAuthenticationDenial.AUTHENTICATION_REFUSED, wrongPass.reason)

            PosDiag.flushBlockingForTest()
            val allEvents = shipped.flatMap { it.events }
            val denialEvents = allEvents.filter { it.component == "rpc.master.auth" && it.event == "sign_in_denied" }
            assertEquals(4, denialEvents.size, "Expected 4 redacted sign_in_denied events, got $denialEvents")

            val reasons = denialEvents.map { it.fields["reason"] }
            assertEquals(
                listOf("password_length", "peer_unavailable", "login_not_found", "password_mismatch"),
                reasons,
            )
            assertEquals(listOf("false", "false", "true", "true"), denialEvents.map { it.fields["hasDevice"] })
            assertTrue(denialEvents.all { (it.fields["elapsedMs"]?.toLongOrNull() ?: -1L) >= 0L })

            // Verify ZERO secret or username leakage anywhere in emitted payloads!
            val serializedAll = denialEvents.joinToString("\n") { it.toString() }
            assertFalse(serializedAll.contains(secretPassword), "Password must NEVER appear in Master auth diagnostics")
            assertFalse(serializedAll.contains(missingLogin), "Username must NEVER appear in Master auth diagnostics")
            assertFalse(serializedAll.contains(validLogin.value), "Valid username must NEVER appear in Master auth diagnostics")
        }
    }

    private suspend fun fixture(name: String, block: suspend (AuthV1Fixture) -> Unit) {
        val repository = generateSequence(Path.of("").toAbsolutePath()) { it.parent }.first {
            Files.isRegularFile(it.resolve("qa/pos/freezes/auth-v1/cases.json"))
        }
        val design = Json.parseToJsonElement(Files.readString(repository.resolve("qa/pos/freezes/auth-v1/cases.json"))).jsonObject
        val wiring = Json.parseToJsonElement(Files.readString(repository.resolve("qa/pos/wiring/auth-v1/wiring-v3.json"))).jsonObject
        val root = Files.createTempDirectory(Path.of("/var/tmp"), "pos-f03-auth-logging-")
        AuthV1Journal(root, UUID.randomUUID().toString().replace("-", ""), wiring).use { journal ->
            val fixture = AuthV1Fixture(name, root.resolve("master.db"), design, journal)
            try { fixture.start(); block(fixture) } finally { fixture.dispose() }
        }
    }
}
