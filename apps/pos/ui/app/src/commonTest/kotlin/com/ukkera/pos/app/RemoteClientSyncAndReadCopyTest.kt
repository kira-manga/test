package com.ukkera.pos.app

import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.training.TrainingWorkspace
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.Copy
import com.ukkera.pos.app.ui.SyncBadgeStatus
import com.ukkera.pos.app.ui.isRemoteReadDisconnectCopy
import com.ukkera.pos.app.ui.localReadProblemCopy
import com.ukkera.pos.app.ui.splitSyncMetadataNotice
import com.ukkera.pos.app.ui.syncBadgeStatus
import com.ukkera.pos.app.ui.workflowLoadingCopy
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteClientSyncAndReadCopyTest {
    private val platform = PlatformCapabilities(PlatformFamily.DESKTOP)

    @Test
    fun branchSessionDefaultsRemoteMasterClientToFalseAndRuntimePropagatesIt() = runTest {
        val localSession = FakeBranchSession(remoteOverride = null)
        assertFalse(localSession.isRemoteMasterClient)

        val remoteSession = FakeBranchSession(remoteOverride = true)
        assertTrue(remoteSession.isRemoteMasterClient)

        // Default RuntimePresentation stays false.
        assertFalse(RuntimePresentation().remoteMasterClient)

        // Signing into a local master session keeps remoteMasterClient == false.
        val localRuntime = UkkeraRuntime(
            AppDependencies(
                branchGateway = singleSessionGateway(localSession),
                platform = platform,
            ),
        )
        localRuntime.openSignIn(company = false, localRuntime.navigator.token())
        localRuntime.signIn("operator", "test-pass".toCharArray(), localRuntime.navigator.token())
        assertEquals(SecurityRoot.BRANCH_WORKSPACE, localRuntime.navigator.state.value.root)
        assertFalse(localRuntime.presentation.value.remoteMasterClient)
        localRuntime.close()

        // Signing into a remote LAN client session sets remoteMasterClient == true and clears on sign-out.
        val remoteRuntime = UkkeraRuntime(
            AppDependencies(
                branchGateway = singleSessionGateway(remoteSession),
                platform = platform,
            ),
        )
        remoteRuntime.openSignIn(company = false, remoteRuntime.navigator.token())
        remoteRuntime.signIn("operator", "test-pass".toCharArray(), remoteRuntime.navigator.token())
        assertEquals(SecurityRoot.BRANCH_WORKSPACE, remoteRuntime.navigator.state.value.root)
        assertTrue(remoteRuntime.presentation.value.remoteMasterClient)

        remoteRuntime.signOut()
        assertEquals(SecurityRoot.BOOTSTRAP, remoteRuntime.navigator.state.value.root)
        assertFalse(remoteRuntime.presentation.value.remoteMasterClient)
        remoteRuntime.close()
    }

    @Test
    fun readOnlyStorageUncertainMapsToRemoteDisconnectCopyOnlyForRemoteClients() {
        assertTrue(isRemoteReadDisconnectCopy(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = true))
        assertEquals(
            Copy.REMOTE_READ_DISCONNECTED,
            localReadProblemCopy(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = true),
        )

        // Local master preserves supervised local storage recovery wording.
        assertFalse(isRemoteReadDisconnectCopy(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = false))
        assertEquals(
            Copy.LOCAL_STORAGE_UNCERTAIN,
            localReadProblemCopy(LocalServiceProblem.STORAGE_UNCERTAIN, remoteMasterClient = false),
        )

        // Remote client UNAVAILABLE (transient LAN timeout / session check disconnect) also uses remote disconnect copy.
        assertTrue(isRemoteReadDisconnectCopy(LocalServiceProblem.UNAVAILABLE, remoteMasterClient = true))
        assertEquals(
            Copy.REMOTE_READ_DISCONNECTED,
            localReadProblemCopy(LocalServiceProblem.UNAVAILABLE, remoteMasterClient = true),
        )
        assertFalse(isRemoteReadDisconnectCopy(LocalServiceProblem.UNAVAILABLE, remoteMasterClient = false))
        assertEquals(
            Copy.LOCAL_UNAVAILABLE,
            localReadProblemCopy(LocalServiceProblem.UNAVAILABLE, remoteMasterClient = false),
        )
        assertEquals(Copy.LOCAL_DENIED, localReadProblemCopy(LocalServiceProblem.DENIED, remoteMasterClient = true))
        assertEquals(Copy.LOCAL_SESSION_ENDED, localReadProblemCopy(LocalServiceProblem.SESSION_ENDED, remoteMasterClient = true))
        assertEquals(Copy.LOCAL_RETRY_LATER, localReadProblemCopy(LocalServiceProblem.RETRY_LATER, remoteMasterClient = true))

        // Remote client loading label switches away from local-service wording.
        assertEquals(Copy.LOADING_LOCAL, workflowLoadingCopy(remoteMasterClient = false))
        assertEquals(Copy.LOADING_REMOTE_MASTER, workflowLoadingCopy(remoteMasterClient = true))
    }

    @Test
    fun syncBadgeStatusTransitionsBetweenAutoSyncingReconnectingAndOffline() {
        // Healthy online states stay Auto-syncing regardless of background refresh activity.
        assertEquals(
            SyncBadgeStatus.AUTO_SYNCING,
            syncBadgeStatus(readProblem = null, sessionProblem = null, working = false),
        )
        assertEquals(
            SyncBadgeStatus.AUTO_SYNCING,
            syncBadgeStatus(readProblem = null, sessionProblem = null, working = true),
        )
        // Non-connectivity read errors (e.g., permission denied or invalid input) do not claim Offline.
        assertEquals(
            SyncBadgeStatus.AUTO_SYNCING,
            syncBadgeStatus(readProblem = LocalServiceProblem.DENIED, sessionProblem = null, working = false),
        )
        assertEquals(
            SyncBadgeStatus.AUTO_SYNCING,
            syncBadgeStatus(readProblem = LocalServiceProblem.INVALID_INPUT, sessionProblem = null, working = false),
        )

        // Connectivity read problems transition between Offline (idle) and Reconnecting (working).
        val connectivityProblems = listOf(
            LocalServiceProblem.UNAVAILABLE,
            LocalServiceProblem.STORAGE_UNCERTAIN,
            LocalServiceProblem.RETRY_LATER,
            LocalServiceProblem.SESSION_ENDED,
        )
        connectivityProblems.forEach { problem ->
            assertEquals(
                SyncBadgeStatus.OFFLINE,
                syncBadgeStatus(readProblem = problem, sessionProblem = null, working = false),
                "Expected Offline when idle with $problem",
            )
            assertEquals(
                SyncBadgeStatus.RECONNECTING,
                syncBadgeStatus(readProblem = problem, sessionProblem = null, working = true),
                "Expected Reconnecting when working with $problem",
            )
        }

        // Session-level problems also drive Offline / Reconnecting even if readProblem is null.
        assertEquals(
            SyncBadgeStatus.OFFLINE,
            syncBadgeStatus(readProblem = null, sessionProblem = LocalServiceProblem.UNAVAILABLE, working = false),
        )
        assertEquals(
            SyncBadgeStatus.RECONNECTING,
            syncBadgeStatus(readProblem = null, sessionProblem = LocalServiceProblem.SESSION_ENDED, working = true),
        )
    }

    @Test
    fun syncBadgeStatusStaysReconnectingWhileRetryingAfterOfflineEvenWhenReadProblemClears() {
        // #865 / #877: Starting a refresh clears readProblem to null before the read returns,
        // while preserving wasOffline = true (reconnectingFromOffline). Verify both lifecycles:
        // 1) OFFLINE -> RECONNECTING -> AUTO_SYNCING (recovery succeeds)
        connectivityReadProblems.forEach { problem ->
            assertEquals(
                SyncBadgeStatus.OFFLINE,
                syncBadgeStatus(readProblem = problem, sessionProblem = null, working = false, wasOffline = false),
            )
            assertEquals(
                SyncBadgeStatus.RECONNECTING,
                syncBadgeStatus(readProblem = null, sessionProblem = null, working = true, wasOffline = true),
                "Retrying after $problem must render RECONNECTING rather than flashing AUTO_SYNCING",
            )
            assertEquals(
                SyncBadgeStatus.AUTO_SYNCING,
                syncBadgeStatus(readProblem = null, sessionProblem = null, working = false, wasOffline = false),
            )
        }

        // 2) OFFLINE -> RECONNECTING -> OFFLINE (retry fails again)
        assertEquals(
            SyncBadgeStatus.OFFLINE,
            syncBadgeStatus(readProblem = LocalServiceProblem.STORAGE_UNCERTAIN, sessionProblem = null, working = false, wasOffline = false),
        )
        assertEquals(
            SyncBadgeStatus.RECONNECTING,
            syncBadgeStatus(readProblem = null, sessionProblem = null, working = true, wasOffline = true),
        )
        assertEquals(
            SyncBadgeStatus.OFFLINE,
            syncBadgeStatus(readProblem = LocalServiceProblem.STORAGE_UNCERTAIN, sessionProblem = null, working = false, wasOffline = false),
        )

        // 3) Healthy online refresh never flashes RECONNECTING, and idle wasOffline never gets stuck.
        assertEquals(
            SyncBadgeStatus.AUTO_SYNCING,
            syncBadgeStatus(readProblem = null, sessionProblem = null, working = true, wasOffline = false),
        )
        assertEquals(
            SyncBadgeStatus.AUTO_SYNCING,
            syncBadgeStatus(readProblem = null, sessionProblem = null, working = false, wasOffline = true),
        )
    }

    @Test
    fun syncMetadataNoticeSplitsWithoutTrailingMiddotInEnglishAndArabicRtl() {
        val english = splitSyncMetadataNotice(
            "Synced · rev 42 · 2026-04-12 05:30:00 UTC",
            AppLanguage.ENGLISH,
        )
        assertNotNull(english)
        assertNull(english.leadingBody)
        assertEquals("Synced · rev 42", english.syncSummary)
        assertFalse(english.syncSummary.endsWith("·"))
        assertEquals("2026-04-12 05:30:00 UTC", english.timestamp)

        val arabicUpdated = splitSyncMetadataNotice(
            "محدّث · المراجعة \u206642\u2069 · \u20662026-04-12 05:30:00 UTC\u2069",
            AppLanguage.ARABIC,
        )
        assertNotNull(arabicUpdated)
        assertNull(arabicUpdated.leadingBody)
        assertEquals("محدّث · المراجعة \u206642\u2069", arabicUpdated.syncSummary)
        assertFalse(arabicUpdated.syncSummary.endsWith("·"))
        assertEquals("\u20662026-04-12 05:30:00 UTC\u2069", arabicUpdated.timestamp)

        val arabicSynced = splitSyncMetadataNotice(
            "متزامن · مراجعة 15 · 2026-04-12 05:30:00 UTC",
            AppLanguage.ARABIC,
        )
        assertNotNull(arabicSynced)
        assertNull(arabicSynced.leadingBody)
        assertEquals("متزامن · مراجعة 15", arabicSynced.syncSummary)
        assertFalse(arabicSynced.syncSummary.endsWith("·"))
        assertEquals("\u20662026-04-12 05:30:00 UTC\u2069", arabicSynced.timestamp)

        val withLeadingBody = splitSyncMetadataNotice(
            "Current authorized item page only. Synced · rev 9 · 2026-04-12 05:30:00 UTC",
            AppLanguage.ENGLISH,
        )
        assertNotNull(withLeadingBody)
        assertEquals("Current authorized item page only.", withLeadingBody.leadingBody)
        assertEquals("Synced · rev 9", withLeadingBody.syncSummary)
        assertEquals("2026-04-12 05:30:00 UTC", withLeadingBody.timestamp)

        assertNull(splitSyncMetadataNotice("Plain explanatory notice without sync metadata.", AppLanguage.ENGLISH))
    }

    private fun singleSessionGateway(session: BranchUiSession): BranchUiGateway = object : BranchUiGateway {
        override val configured: Boolean = true
        override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
            SignInResult.Authenticated(session)
    }

    private class FakeBranchSession(private val remoteOverride: Boolean?) : BranchUiSession {
        override val display: SessionDisplayContext = TrainingWorkspace.display(company = false)
        override val isRemoteMasterClient: Boolean
            get() = remoteOverride ?: super.isRemoteMasterClient
        private var closed = false
        override fun isCurrent(): Boolean = !closed
        override suspend fun mayRestore(route: AppRoute): Boolean = true
        override fun close() { closed = true }
    }
}
