package com.ukkera.pos.diagnostics

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PosDiagRedactorExtendedTest {

    @Test
    fun redactsJsonQuotedSecretsAndPairingInvites() {
        val raw = """{"password":"SuperSecret123!","token":"tok_abc12345","api_key":"ak_live_9999","invite":"UKK1-abcdefghijklmnopqrstuvwx0123456789"}"""
        val redacted = PosDiagRedactor.redactText(raw)
        assertFalse(redacted.contains("SuperSecret123!"), "password leaked: $redacted")
        assertFalse(redacted.contains("tok_abc12345"), "token leaked: $redacted")
        assertFalse(redacted.contains("ak_live_9999"), "api_key leaked: $redacted")
        assertFalse(redacted.contains("UKK1-abcdefghijklmnopqrstuvwx"), "invite leaked: $redacted")
    }

    @Test
    fun redactsJsonQuotedSecretsWithSpacesAndEscapedQuotes() {
        val raw = """{"password":"my secret pass","passphrase":'multi word phrase',"token":"tok \"escaped\" tail","ok":"visible"}"""
        val redacted = PosDiagRedactor.redactText(raw)
        assertFalse(redacted.contains("my"), "password prefix leaked: $redacted")
        assertFalse(redacted.contains("secret pass"), "password suffix leaked: $redacted")
        assertFalse(redacted.contains("multi word phrase"), "passphrase leaked: $redacted")
        assertFalse(redacted.contains("escaped"), "escaped token leaked: $redacted")
        assertFalse(redacted.contains("tail"), "escaped token tail leaked: $redacted")
        assertTrue(redacted.contains("\"ok\":\"visible\""), "non-secret field unexpectedly altered: $redacted")
    }

    @Test
    fun marksExtendedSecretKeysAsSecret() {
        val secretKeys = listOf(
            "api_key",
            "apiKey",
            "passphrase",
            "passcode",
            "hmac",
            "otp",
            "jwt",
            "pairingCode",
            "invite",
            "headSecret",
        )
        for (key in secretKeys) {
            assertTrue(PosDiagRedactor.isSecretKey(key), "Expected $key to be classified as secret")
        }
        val fields = PosDiagRedactor.redactFields(
            mapOf(
                "api_key" to "secret-value-1",
                "passcode" to "123456",
                "hmac" to "deadbeef",
                "requestId" to "req-123",
            ),
        )
        assertTrue(fields["api_key"] == "[REDACTED]")
        assertTrue(fields["passcode"] == "[REDACTED]")
        assertTrue(fields["hmac"] == "[REDACTED]")
        assertTrue(fields["requestId"] == "req-123")
    }
}
