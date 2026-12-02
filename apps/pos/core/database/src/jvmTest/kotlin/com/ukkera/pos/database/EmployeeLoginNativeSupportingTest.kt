package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.security.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/** Self-authored, NOT independent: ELN v1.0.0 source-bound native integration.
 * Reuses real original provisioning/current owned Room and the same SOFTWARE key owner.
 * The password bounds probe the existing implementation; they define no new owner policy.
 * No hardware, TCP physical-session or complete independent campaign claim. */
class EmployeeLoginNativeSupportingTest {
    @Test fun currentEmployeeAndBoundedPasswordInputsUseNativeOwnedRoom(): Unit = runBlocking {
        val fixture = DepositNativeFixture(retainEvidence = true)
        var tokens: LocalSessionTokens? = null
        try {
            fixture.install(authenticate = false)
            val actual = assertIs<LocalAuthenticationResult.Authenticated>(login(fixture, PASSWORD)).tokens
            tokens = actual
            val current = assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, actual))).view
            assertEquals(fixture.scope, current.scope)
            assertEquals(fixture.actor, current.actorId)
            assertEquals(fixture.coordinates.deviceId, current.deviceId)
            assertEquals(LocalLoginIdentifier("owner.one"), current.login)
            assertEquals(fixture.scope, current.policy.scope)
            assertEquals(fixture.actor, current.policy.actorId)
            assertEquals(Revision(0), current.policy.revision)
            val before = protectedRows(fixture.evidenceRoot)
            for (size in listOf(0, 1025)) {
                val password = CharArray(size) { 'x' }
                try {
                    assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED),
                        fixture.endpoint.signIn(fixture.localConnectionId, LocalLoginIdentifier("owner.one"), password))
                } finally { password.fill('\u0000') }
                assertEquals(before, protectedRows(fixture.evidenceRoot),
                    "Out-of-bound input must not reserve a guess or issue protected credentials")
                assertIs<LocalSessionViewResult.Current>(fixture.endpoint.current(access(fixture, actual)))
            }
        } finally {
            tokens?.destroy()
            fixture.close()
        }
    }

    @Test fun disabledNativeAccountCannotIssueOrResetAfterExistingOnlyReopen(): Unit = runBlocking {
        val fixture = DepositNativeFixture(retainEvidence = true)
        var retainedTokens: LocalSessionTokens? = null
        try {
            fixture.install(authenticate = false)
            val tokens = assertIs<LocalAuthenticationResult.Authenticated>(login(fixture, PASSWORD)).tokens
            retainedTokens = tokens
            val originalAccess = access(fixture, tokens)
            val endpoint = assertIs<LocalMasterEndpoint>(fixture.endpoint)
            val read = assertIs<LocalAdministrationReadResult.Available>(endpoint.readAdministration(originalAccess,
                LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, fixture.actor)))
            val account = assertNotNull(read.view.accountDetail).account
            assertTrue(account.enabled)
            val disable = LocalAdministrationCommand(DomainId.random(), LocalAdministrationAction.DISABLE_ACCOUNT,
                fixture.actor, account.accountRevision)
            assertIs<LocalCredentialAdministrationResult.Applied>(endpoint.administer(originalAccess, disable, null))
            assertEquals(LocalSessionViewResult.Denied, endpoint.current(originalAccess))
            val disabled = protectedRows(fixture.evidenceRoot)
            for (password in listOf(PASSWORD, "synthetic-WRONG-pass-2026")) {
                assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), login(fixture, password))
                assertEquals(disabled, protectedRows(fixture.evidenceRoot))
            }
            fixture.reopen(authenticate = false, newBoot = false)
            assertEquals(disabled, protectedRows(fixture.evidenceRoot), "Cold open cannot reset the disabled account's protection")
            assertEquals(LocalSessionViewResult.Denied, fixture.endpoint.current(originalAccess))
            assertEquals(LocalAuthenticationResult.Denied(LocalAuthenticationDenial.AUTHENTICATION_REFUSED), login(fixture, PASSWORD))
            assertEquals(disabled, protectedRows(fixture.evidenceRoot))
        } finally { retainedTokens?.destroy(); fixture.close() }
    }

    private suspend fun login(fixture: DepositNativeFixture, value: String): LocalAuthenticationResult {
        val password = value.toCharArray()
        return try { fixture.endpoint.signIn(fixture.localConnectionId, LocalLoginIdentifier("owner.one"), password) }
        finally { password.fill('\u0000') }
    }

    private fun access(fixture: DepositNativeFixture, tokens: LocalSessionTokens) =
        LocalGatewayCredentials(fixture.localConnectionId, tokens.access)

    /** Independent read-only native connection; no decryption, writes, or plaintext secrets. */
    private fun protectedRows(root: Path): Map<String, List<String>> {
        val paths = Files.walk(root).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList() }
        val path = paths.single().toRealPath()
        check(path.startsWith(root.toRealPath()))
        val keys = mapOf("protected_login_throttle" to "dimensionKey", "protected_local_access_issuance" to "sessionId",
            "protected_local_refresh_issuance" to "sessionId", "protected_local_auth_event" to "eventId")
        return BundledSQLiteDriver().open(path.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
            keys.mapValues { (table, key) ->
                raw.prepare("SELECT `$key`,revision,nonce,ciphertextAndTag FROM `$table` ORDER BY `$key`").use { row ->
                    buildList {
                        while (row.step()) add(row.getText(0) + ":" + row.getLong(1) + ":" +
                            sha256(row.getBlob(2)).value + ":" + sha256(row.getBlob(3)).value)
                    }
                }
            }
        }
    }

    private companion object { const val PASSWORD = "synthetic-owner-pass-2026" }
}
