package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalBusinessType

/**
 * OS-protected local custody on the Master for the single-owner setup's internal signing secret
 * and commercial branch metadata (business type, currency, tax rate).
 *
 * Security invariants:
 * - Strictly local to the Master process/device; NEVER transmitted over LAN or exposed to UI state.
 * - Generated per installation with OS CSPRNG (never hardcoded defaults).
 * - Cleared from caller CharArrays immediately after each cryptographic signing call.
 * - Does NOT bypass Master RBAC: Manager actions still require an authenticated Master Manager
 *   session or local Master console presence before any custody-backed approval runs.
 */
public data class LocalMasterQuickBranchProfile(
    public val branchName: String,
    public val businessType: LocalBusinessType = LocalBusinessType.RETAIL,
    public val currencyCode: String = "EGP",
    public val taxRatePercent: String = "0",
    public val ownerLogin: String = "",
    public val ownerDisplayName: String = "",
    public val operatingMode: LocalBranchOperatingMode = LocalBranchOperatingMode.TEAM,
    public val ownerOnboardingCompleted: Boolean = true,
)

public interface LocalMasterHeadCustody {
    public fun hasHeadCustody(): Boolean
    public fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    )
    public fun readHeadLogin(): String?
    public fun readHeadSecretCopy(): CharArray?
    public fun readBranchProfile(): LocalMasterQuickBranchProfile?
    public fun updateBranchProfile(
        transform: (LocalMasterQuickBranchProfile) -> LocalMasterQuickBranchProfile,
    ): LocalMasterQuickBranchProfile? {
        val login = readHeadLogin() ?: return null
        val current = readBranchProfile() ?: return null
        val secret = readHeadSecretCopy() ?: return null
        return try {
            val updated = transform(current)
            saveHeadCustody(login, secret, updated)
            updated
        } finally {
            secret.fill('\u0000')
        }
    }
    public fun clear()
}

/** In-memory custody for isolated unit tests; production platforms bind OS-private storage/Keychain. */
public class InMemoryLocalMasterHeadCustody : LocalMasterHeadCustody {
    private val lock = LocalSetupMonitor()
    private var login: String? = null
    private var secret: CharArray? = null
    private var profile: LocalMasterQuickBranchProfile? = null

    override fun hasHeadCustody(): Boolean = withSetupLock(lock) { login != null && secret != null }

    override fun saveHeadCustody(
        headLogin: String,
        headSecret: CharArray,
        profile: LocalMasterQuickBranchProfile,
    ) {
        withSetupLock(lock) {
            this.secret?.fill('\u0000')
            this.login = headLogin
            this.secret = headSecret.copyOf()
            this.profile = profile
        }
    }

    override fun readHeadLogin(): String? = withSetupLock(lock) { login }
    override fun readHeadSecretCopy(): CharArray? = withSetupLock(lock) { secret?.copyOf() }
    override fun readBranchProfile(): LocalMasterQuickBranchProfile? = withSetupLock(lock) { profile }
    override fun updateBranchProfile(
        transform: (LocalMasterQuickBranchProfile) -> LocalMasterQuickBranchProfile,
    ): LocalMasterQuickBranchProfile? = withSetupLock(lock) {
        val current = profile ?: return@withSetupLock null
        if (login == null || secret == null) return@withSetupLock null
        val updated = transform(current)
        profile = updated
        updated
    }

    override fun clear() {
        withSetupLock(lock) {
            secret?.fill('\u0000')
            secret = null
            login = null
            profile = null
        }
    }
}

/** Generates a CSPRNG alphanumeric secret of [length] chars (always >= 24 chars) for internal Master keys. */
internal expect fun generateRandomInternalSecret(length: Int = 32): CharArray

/** Platform default OS-protected Master head custody (private 0600 file on JVM/Android, Keychain on iOS). */
public expect fun createPlatformMasterHeadCustody(namespaceKey: String = "default"): LocalMasterHeadCustody

/**
 * Builds the Master-only auto-approval credential supplier for [com.ukkera.pos.app.gateway.LocalMasterClientConnection]
 * so 1-step Quick Add Product and background catalog publications sign using the OS-custodied
 * internal key with zero user password prompt on single-owner Master branches.
 * The caller owns and wipes the returned [CharArray] immediately after signing.
 */
public fun LocalMasterHeadCustody.autoApproveCredentialsProvider(): () -> Pair<String, CharArray>? = {
    val login = readHeadLogin()
    if (login.isNullOrBlank()) {
        null
    } else {
        readHeadSecretCopy()?.let { secret -> login to secret }
    }
}
