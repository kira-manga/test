package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.security.*
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** Self-authored, NOT independent. AHT v1.0.0: real provisioner/native Room/history
 * and current authentication on Linux SOFTWARE training custody. Same OS/key owner,
 * not actual OS reboot, TCP/additional-device or installed-platform acceptance. */
class AuthenticationNativeHistorySupportingTest {
    @Test fun aht01RotationLogoutAndBothGenerationsKeepExactColdState(): Unit = runBlocking {
        val fixture = DepositNativeFixture(retainEvidence = true)
        val secrets = mutableListOf<LocalSessionTokens>()
        try {
            fixture.install(authenticate = false)
            val baseline = business(fixture.evidenceRoot)
            val first = login(fixture).also(secrets::add)
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, first)))
            val second = assertIs<LocalAuthenticationResult.Authenticated>(fixture.endpoint.refresh(refresh(fixture, first))).tokens
                .also(secrets::add)
            assertNotEquals(first.view.sessionId, second.view.sessionId)
            assertNotEquals(first.view.generation, second.view.generation)
            assertEquals(first.view.workExpiresAt, second.view.workExpiresAt)
            assertEquals(LocalSessionViewResult.Denied, fixture.endpoint.current(access(fixture, first)))
            refused(fixture.endpoint.refresh(refresh(fixture, first)))
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, second)))
            assertEquals(LocalSignOutResult.Revoked, fixture.endpoint.logout(access(fixture, second)))
            assertEquals(LocalSessionViewResult.Denied, fixture.endpoint.current(access(fixture, second)))
            refused(fixture.endpoint.refresh(refresh(fixture, second)))
            val active = login(fixture).also(secrets::add)
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, active)))
            val retained = protectedRows(fixture.evidenceRoot)
            fixture.reopen(authenticate = false, newBoot = false)
            assertEquals(retained, protectedRows(fixture.evidenceRoot), "Opening alone cannot reissue or reset protected state")
            for (old in secrets) {
                assertEquals(LocalSessionViewResult.Denied, fixture.endpoint.current(access(fixture, old)))
                refused(fixture.endpoint.refresh(refresh(fixture, old)))
            }
            val current = login(fixture).also(secrets::add)
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, current)))
            assertEquals(baseline, business(fixture.evidenceRoot))
        } finally {
            secrets.forEach(LocalSessionTokens::destroy)
            fixture.close()
        }
    }

    @Test fun aht02BothThrottleBucketsSurviveBootChangeWithoutForgivingDelay(): Unit = runBlocking {
        val fixture = DepositNativeFixture(retainEvidence = true)
        val secrets = mutableListOf<LocalSessionTokens>()
        try {
            fixture.install(initialThrottle = ThrottlePolicy(freeFailures = 0, initialDelayMillis = 1000,
                maximumDelayMillis = 1000), authenticate = false)
            val baseline = business(fixture.evidenceRoot)
            val password = "synthetic-WRONG-pass-2026".toCharArray()
            try { refused(fixture.endpoint.signIn(fixture.localConnectionId, LocalLoginIdentifier("owner.one"), password)) }
            finally { password.fill('\u0000') }
            val retained = protectedRows(fixture.evidenceRoot).getValue("protected_login_throttle")
            assertEquals(2, retained.size)
            fixture.reopen(authenticate = false)
            assertEquals(retained, protectedRows(fixture.evidenceRoot).getValue("protected_login_throttle"))
            val correct = "synthetic-owner-pass-2026".toCharArray()
            try {
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.THROTTLED),
                    fixture.endpoint.signIn(fixture.localConnectionId, LocalLoginIdentifier("owner.one"), correct))
            } finally { correct.fill('\u0000') }
            // Real elapsed time after the new-boot observation, not a supplied currentness callback.
            delay(1100)
            val current = login(fixture).also(secrets::add)
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, current)))
            fixture.reopen(authenticate = false, newBoot = false)
            assertEquals(LocalSessionViewResult.Denied, fixture.endpoint.current(access(fixture, current)))
            refused(fixture.endpoint.refresh(refresh(fixture, current)))
            val fresh = login(fixture).also(secrets::add)
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, fresh)))
            assertEquals(baseline, business(fixture.evidenceRoot))
        } finally {
            secrets.forEach(LocalSessionTokens::destroy)
            fixture.close()
        }
    }

    @Test fun aht03aMissingOriginalAuthenticationEventCannotAdmitWriter(): Unit = runBlocking {
        damage("event")
    }

    @Test fun aht03bCorruptOriginalThrottleCannotAdmitWriter(): Unit = runBlocking {
        damage("throttle")
    }

    private suspend fun damage(fault: String) {
        val fixture = DepositNativeFixture(retainEvidence = true)
        val secrets = mutableListOf<LocalSessionTokens>()
        try {
            fixture.install(authenticate = false)
            val first = login(fixture).also(secrets::add)
            val second = assertIs<LocalAuthenticationResult.Authenticated>(fixture.endpoint.refresh(refresh(fixture, first))).tokens
                .also(secrets::add)
            assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, second)))
            fixture.close()
            damageClosed(fixture.evidenceRoot, fault)
            fixture.assertDamagedHistoryCannotAdmit()
        } finally {
            secrets.forEach(LocalSessionTokens::destroy)
            fixture.close()
        }
    }

    private suspend fun login(fixture: DepositNativeFixture): LocalSessionTokens {
        val password = "synthetic-owner-pass-2026".toCharArray()
        return try { assertIs<LocalAuthenticationResult.Authenticated>(fixture.endpoint.signIn(
            fixture.localConnectionId, LocalLoginIdentifier("owner.one"), password)).tokens }
        finally { password.fill('\u0000') }
    }

    private fun access(f: DepositNativeFixture, t: LocalSessionTokens) = LocalGatewayCredentials(f.localConnectionId, t.access)
    private fun refresh(f: DepositNativeFixture, t: LocalSessionTokens) = LocalGatewayCredentials(f.localConnectionId, t.refresh)
    private fun refused(value: LocalAuthenticationResult) =
        assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), value)

    private fun database(root: Path): Path {
        val path = Files.walk(root).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList() }.single().toRealPath()
        assertTrue(path.startsWith(root.toRealPath()))
        return path
    }

    /** Separate real read-only connection; ciphertext is hashed, never decrypted or logged. */
    private fun protectedRows(root: Path): Map<String, List<String>> {
        val keys = mapOf("protected_login_throttle" to "dimensionKey", "protected_local_access_issuance" to "sessionId",
            "protected_local_refresh_issuance" to "sessionId", "protected_local_auth_event" to "eventId")
        return BundledSQLiteDriver().open(database(root).toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
            keys.mapValues { (table, key) ->
                raw.prepare("SELECT `$key`,revision,nonce,ciphertextAndTag FROM `$table` ORDER BY `$key`").use { row ->
                    buildList { while (row.step()) add(row.getText(0) + ":" + row.getLong(1) + ":" +
                        sha256(row.getBlob(2)).value + ":" + sha256(row.getBlob(3)).value) }
                }
            }
        }
    }

    private fun business(root: Path): Map<String, Long> = BundledSQLiteDriver().open(database(root).toString(),
        SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
        listOf("operation_result", "aggregate_state", "unique_claim", "journal_envelope", "outbox_intent").associateWith { table ->
            raw.prepare("SELECT COUNT(*) FROM `$table`").use { row -> assertTrue(row.step()); row.getLong(0).also { assertFalse(row.step()) } }
        }
    }

    private fun damageClosed(root: Path, fault: String) {
        val path = database(root)
        val native = path.parent.parent
        val files = listOf("native-history.v2", "native-history-origin.v2", "native-state.v2", "native-intent.v2")
        val beforeNative = files.associateWith { sha256(Files.readAllBytes(native.resolve(it))) }
        val table = when (fault) { "event" -> "protected_local_auth_event"; "throttle" -> "protected_login_throttle"; else -> error("Unknown frozen AHT fault") }
        BundledSQLiteDriver().open(path.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                fun guards() = raw.prepare("SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name=? ORDER BY name").use { row ->
                    row.bindText(1, table); buildList { while (row.step()) add(row.getText(0) to row.getText(1)) }
                }
                val before = guards(); assertTrue(before.isNotEmpty())
                for ((name, _) in before) raw.prepare("DROP TRIGGER `" + name.replace("`", "``") + "`").use { it.step() }
                if (fault == "event") {
                    raw.prepare("DELETE FROM protected_local_auth_event WHERE rowid=(SELECT rowid FROM protected_local_auth_event ORDER BY eventId LIMIT 1)").use { it.step() }
                } else {
                    val data = raw.prepare("SELECT rowid,ciphertextAndTag FROM protected_login_throttle ORDER BY dimensionKey LIMIT 1").use {
                        assertTrue(it.step()); it.getLong(0) to it.getBlob(1)
                    }
                    val bytes = data.second; assertTrue(bytes.size > 16)
                    bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
                    try { raw.prepare("UPDATE protected_login_throttle SET ciphertextAndTag=? WHERE rowid=?").use {
                        it.bindBlob(1, bytes); it.bindLong(2, data.first); it.step()
                    } } finally { bytes.fill(0) }
                }
                raw.prepare("SELECT changes()").use { assertTrue(it.step()); assertEquals(1L, it.getLong(0)); assertFalse(it.step()) }
                for ((_, sql) in before) raw.prepare(sql).use { it.step() }
                assertEquals(before, guards())
                raw.prepare("COMMIT").use { it.step() }
            } catch (failure: Throwable) {
                raw.prepare("ROLLBACK").use { it.step() }; throw failure
            }
        }
        assertEquals(beforeNative, files.associateWith { sha256(Files.readAllBytes(native.resolve(it))) })
    }
}
