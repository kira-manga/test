package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.BranchUiGateway
import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalSessionAttachmentKey
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionEndResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

/**
 * Wave 8 regression test for the Windows/Desktop Master top-bar Refresh sign-out bug:
 * clicking Refresh calls `session.refresh()` over IPC, which legitimately rotates
 * `attachmentKey.generation` (`ownerId` unchanged, `generation` incremented). Both
 * [DesktopMasterEmployeeService] and [DesktopMasterEmployeeGateway] must accept and
 * propagate the rotated attachment key instead of killing the session.
 */
class DesktopMasterEmployeeRefreshTest {
    private fun sampleDisplay(): SessionDisplayContext = SessionDisplayContext(
        actorId = DomainId.random(),
        companyId = DomainId.random(),
        branchId = DomainId.random(),
        actorName = "Synthetic Owner",
        companyName = "Synthetic Store",
        branchName = "Main Branch",
        allowedAreas = setOf(AppArea.CATALOG, AppArea.DEVICES, AppArea.PEOPLE, AppArea.SETUP),
    )

    @Test
    fun explicitRefreshRotatesAttachmentKeyWithoutSigningOut(): Unit = runBlocking {
        val display = sampleDisplay()
        val ownerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(ownerId, 0L))
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        var refreshCount = 0

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult =
                LocalSessionCheckResult.Current(display, attachmentFlow.value)
            override suspend fun refresh(): LocalSessionCheckResult {
                refreshCount++
                val next = LocalSessionAttachmentKey(ownerId, (attachmentFlow.value?.generation ?: 0L) + 1L)
                attachmentFlow.value = next
                return LocalSessionCheckResult.Current(display, next)
            }
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult {
                lifecycleFlow.value = LocalSessionLifecycle.LOGGED_OUT
                return LocalSessionEndResult.REVOKED
            }
        }

        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                launch {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        assertTrue(session.isCurrent())
        assertEquals(0L, session.attachmentKey?.generation)

        // First explicit top-bar refresh: generation 0 -> 1
        val refreshed1 = assertIs<LocalSessionCheckResult.Current>(session.refresh())
        assertEquals(1, refreshCount)
        assertEquals(ownerId, refreshed1.attachmentKey?.ownerId)
        assertEquals(1L, refreshed1.attachmentKey?.generation)
        assertEquals(refreshed1.attachmentKey, session.attachmentKey)
        assertTrue(session.isCurrent())
        assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)

        // Subsequent current() check must stay ACTIVE against the rotated attachment key.
        val afterCheck = assertIs<LocalSessionCheckResult.Current>(session.current())
        assertEquals(1L, afterCheck.attachmentKey?.generation)
        assertTrue(session.isCurrent())

        // Second explicit refresh: generation 1 -> 2
        val refreshed2 = assertIs<LocalSessionCheckResult.Current>(session.refresh())
        assertEquals(2L, refreshed2.attachmentKey?.generation)
        assertTrue(session.isCurrent())

        service.close()
    }

    @Test
    fun refreshWithForeignOwnerIdFailsClosedAndDeniesSession(): Unit = runBlocking {
        val display = sampleDisplay()
        val originalOwnerId = DomainId.random()
        val foreignOwnerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(originalOwnerId, 0L))
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult =
                LocalSessionCheckResult.Current(display, attachmentFlow.value)
            override suspend fun refresh(): LocalSessionCheckResult {
                val forged = LocalSessionAttachmentKey(foreignOwnerId, 1L)
                attachmentFlow.value = forged
                return LocalSessionCheckResult.Current(display, forged)
            }
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult = LocalSessionEndResult.REVOKED
        }

        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                launch {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        val result = session.refresh()
        assertIs<LocalSessionCheckResult.Unavailable>(result)
        assertFalse(session.isCurrent())
        assertEquals(LocalSessionLifecycle.LOCKED, session.lifecycle?.value)

        service.close()
    }

    @Test
    fun refreshRejectsNullToNonNullAttachmentMinting(): Unit = runBlocking {
        val display = sampleDisplay()
        val ownerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(null)
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult =
                LocalSessionCheckResult.Current(display, attachmentFlow.value)
            override suspend fun refresh(): LocalSessionCheckResult {
                val minted = LocalSessionAttachmentKey(ownerId, 1L)
                attachmentFlow.value = minted
                return LocalSessionCheckResult.Current(display, minted)
            }
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult {
                lifecycleFlow.value = LocalSessionLifecycle.LOGGED_OUT
                return LocalSessionEndResult.REVOKED
            }
        }

        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                launch {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        val result = session.refresh()
        assertIs<LocalSessionCheckResult.Unavailable>(result)
        assertFalse(session.isCurrent())
        assertEquals(LocalSessionLifecycle.LOCKED, session.lifecycle?.value)

        service.close()
    }

    @Test
    fun concurrentRefreshAndCurrentStaySerializedWithoutSpuriousSignOut(): Unit = runBlocking {
        val display = sampleDisplay()
        val ownerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(ownerId, 0L))
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult =
                LocalSessionCheckResult.Current(display, attachmentFlow.value)
            override suspend fun refresh(): LocalSessionCheckResult {
                kotlinx.coroutines.delay(25L)
                val next = LocalSessionAttachmentKey(ownerId, (attachmentFlow.value?.generation ?: 0L) + 1L)
                attachmentFlow.value = next
                return LocalSessionCheckResult.Current(display, next)
            }
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult {
                lifecycleFlow.value = LocalSessionLifecycle.LOGGED_OUT
                return LocalSessionEndResult.REVOKED
            }
        }

        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                launch {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        val rJob = launch { assertIs<LocalSessionCheckResult.Current>(session.refresh()) }
        val cJob = launch { assertIs<LocalSessionCheckResult.Current>(session.current()) }
        rJob.join()
        cJob.join()
        assertTrue(session.isCurrent())
        assertEquals(1L, session.attachmentKey?.generation)

        service.close()
    }

    @Test
    fun currentWithAttachmentMismatchReturnsUnavailableAndDeniesSession(): Unit = runBlocking {
        val display = sampleDisplay()
        val ownerId = DomainId.random()
        val attachmentFlow = MutableStateFlow<LocalSessionAttachmentKey?>(LocalSessionAttachmentKey(ownerId, 0L))
        val lifecycleFlow = MutableStateFlow(LocalSessionLifecycle.ACTIVE)
        var driftOnNextCurrent = false

        val backingSession = object : BranchUiSession {
            override val display: SessionDisplayContext get() = display
            override val lifecycle: StateFlow<LocalSessionLifecycle> get() = lifecycleFlow
            override val attachmentUpdates: StateFlow<LocalSessionAttachmentKey?> get() = attachmentFlow
            override fun isCurrent(): Boolean = lifecycleFlow.value == LocalSessionLifecycle.ACTIVE
            override suspend fun current(): LocalSessionCheckResult {
                val reported = if (driftOnNextCurrent) LocalSessionAttachmentKey(ownerId, 9L) else attachmentFlow.value
                return LocalSessionCheckResult.Current(display, reported)
            }
            override suspend fun refresh(): LocalSessionCheckResult = current()
            override suspend fun mayRestore(route: AppRoute): Boolean = true
            override fun close() { lifecycleFlow.value = LocalSessionLifecycle.LOCKED }
            override suspend fun logout(): LocalSessionEndResult = LocalSessionEndResult.REVOKED
        }

        val backingGateway = object : BranchUiGateway {
            override val configured: Boolean = true
            override suspend fun signIn(account: String, secret: CharArray): SignInResult<BranchUiSession> =
                signIn(account, secret, false)
            override suspend fun signIn(account: String, secret: CharArray, explicitDeviceMove: Boolean): SignInResult<BranchUiSession> {
                secret.fill('\u0000')
                return SignInResult.Authenticated(backingSession)
            }
        }

        val service = DesktopMasterEmployeeService(backingGateway)
        lateinit var gateway: DesktopMasterEmployeeGateway
        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                launch {
                    val reply = service.request(req, frame)
                    gateway.reply(reply)
                }
                true
            },
            disconnectTransport = { },
        )

        val auth = assertIs<SignInResult.Authenticated<BranchUiSession>>(
            gateway.signIn("owner", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session
        driftOnNextCurrent = true
        val check = session.current()
        assertIs<LocalSessionCheckResult.Unavailable>(check)
        assertFalse(session.isCurrent())
        assertEquals(LocalSessionLifecycle.LOCKED, session.lifecycle?.value)

        service.close()
    }
}
