package com.ukkera.pos.app.gateway.setup.ipc

import com.ukkera.pos.app.BranchUiSession
import com.ukkera.pos.app.LocalReadResult
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalSessionAttachmentKey
import com.ukkera.pos.app.LocalSessionCheckResult
import com.ukkera.pos.app.LocalSessionLifecycle
import com.ukkera.pos.app.LocalSetupClosureAvailability
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.SignInResult
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.types.DomainId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement

class DesktopMasterEmployeeGatewayCancellationTest {
    private fun sampleDisplay(): SessionDisplayContext = SessionDisplayContext(
        actorId = DomainId.random(),
        companyId = DomainId.random(),
        branchId = DomainId.random(),
        actorName = "Synthetic Manager",
        companyName = "Synthetic Company",
        branchName = "Synthetic Branch",
        allowedAreas = setOf(AppArea.CATALOG, AppArea.DEVICES, AppArea.PEOPLE, AppArea.SETUP),
    )

    private fun signInPayload(display: SessionDisplayContext, attachmentKey: LocalSessionAttachmentKey): JsonElement =
        DesktopMasterEmployeeData.encode(
            listOf(
                display,
                attachmentKey,
                true,
                true,
                true,
                true,
                true,
                true,
                true,
                LocalSetupClosureAvailability.AVAILABLE,
            ),
        )

    @Test
    fun cancellingInFlightWorkflowReadPreservesActiveSessionAndTransport(): Unit = runBlocking {
        val sessionId = DomainId.random().value
        val display = sampleDisplay()
        val attachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        var disconnected = false
        val inFlightRead = CompletableDeferred<Long>()
        lateinit var gateway: DesktopMasterEmployeeGateway

        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { !disconnected },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                when (req.method) {
                    "signIn" -> gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, signInPayload(display, attachmentKey)))
                    "workflows.read" -> inFlightRead.complete(req.requestId)
                    "current" -> {
                        val payload = DesktopMasterEmployeeData.encode(
                            LocalSessionCheckResult.Current(display, attachmentKey),
                        )
                        gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, payload))
                    }
                }
                true
            },
            disconnectTransport = { disconnected = true },
        )

        val auth = assertIs<SignInResult.Authenticated<*>>(
            gateway.signIn("e2emanager", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session as BranchUiSession
        assertTrue(session.isCurrent())
        assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
        assertEquals(attachmentKey, session.attachmentUpdates?.value)

        // Simulate navigating away (e.g. Catalog -> Devices) while an IPC read is still in flight.
        val readJob = launch(start = CoroutineStart.UNDISPATCHED) {
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG))
        }
        val cancelledRequestId = inFlightRead.await()
        readJob.cancelAndJoin()

        // Session must stay ACTIVE and usable; a late UNAVAILABLE reply for the cancelled requestId is ignored.
        assertFalse(disconnected)
        assertTrue(session.isCurrent())
        assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
        assertEquals(attachmentKey, session.attachmentUpdates?.value)
        gateway.reply(IpcMessage.EmployeeReply(cancelledRequestId, sessionId, problem = "UNAVAILABLE"))

        val current = assertIs<LocalSessionCheckResult.Current>(session.current())
        assertEquals(attachmentKey, current.attachmentKey)
        assertTrue(session.isCurrent())
        assertEquals(attachmentKey, session.attachmentUpdates?.value)
    }

    @Test
    fun cancellingSecretBearingCallZeroesCallerSecretAndPreservesSession(): Unit = runBlocking {
        val sessionId = DomainId.random().value
        val display = sampleDisplay()
        val attachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        var disconnected = false
        val inFlightSubmit = CompletableDeferred<Long>()
        lateinit var gateway: DesktopMasterEmployeeGateway

        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { !disconnected },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                when (req.method) {
                    "signIn" -> gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, signInPayload(display, attachmentKey)))
                    "administration.submit" -> {
                        frame.clear()
                        inFlightSubmit.complete(req.requestId)
                    }
                }
                true
            },
            disconnectTransport = { disconnected = true },
        )

        val auth = assertIs<SignInResult.Authenticated<*>>(
            gateway.signIn("e2emanager", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session as BranchUiSession
        val newPassword = "SyntheticNewPass!99".toCharArray()

        val submitJob = launch(start = CoroutineStart.UNDISPATCHED) {
            session.administration.submit(DomainId.random(), newPassword)
        }
        inFlightSubmit.await()
        submitJob.cancelAndJoin()

        assertTrue(newPassword.all { it == '\u0000' })
        assertFalse(disconnected)
        assertTrue(session.isCurrent())
        assertEquals(LocalSessionLifecycle.ACTIVE, session.lifecycle?.value)
        assertEquals(attachmentKey, session.attachmentUpdates?.value)
    }

    @Test
    fun ipcRequestTimeoutStillLocksSessionFailClosed(): Unit = runBlocking {
        val sessionId = DomainId.random().value
        val display = sampleDisplay()
        val attachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        lateinit var gateway: DesktopMasterEmployeeGateway

        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                if (req.method == "signIn") {
                    gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, signInPayload(display, attachmentKey)))
                }
                true
            },
            disconnectTransport = {},
            requestTimeoutMillis = 50L,
        )

        val auth = assertIs<SignInResult.Authenticated<*>>(
            gateway.signIn("e2emanager", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session as BranchUiSession
        assertTrue(session.isCurrent())
        assertEquals(attachmentKey, session.attachmentUpdates?.value)

        val result = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
        assertEquals(LocalServiceProblem.UNAVAILABLE, result.problem)
        assertEquals(attachmentKey, result.attachmentKey)
        assertFalse(session.isCurrent())
        assertEquals(LocalSessionLifecycle.LOCKED, session.lifecycle?.value)
        assertNull(session.attachmentUpdates?.value)
    }

    @Test
    fun unavailableServiceProblemStillLocksSessionFailClosed(): Unit = runBlocking {
        val sessionId = DomainId.random().value
        val display = sampleDisplay()
        val attachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        lateinit var gateway: DesktopMasterEmployeeGateway

        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                when (req.method) {
                    "signIn" -> gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, signInPayload(display, attachmentKey)))
                    "current" -> gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, problem = "UNAVAILABLE"))
                }
                true
            },
            disconnectTransport = {},
        )

        val auth = assertIs<SignInResult.Authenticated<*>>(
            gateway.signIn("e2emanager", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session as BranchUiSession
        assertTrue(session.isCurrent())

        val result = assertIs<LocalSessionCheckResult.Unavailable>(session.current())
        assertEquals(LocalServiceProblem.UNAVAILABLE, result.problem)
        assertFalse(session.isCurrent())
        assertEquals(LocalSessionLifecycle.LOCKED, session.lifecycle?.value)
        assertNull(session.attachmentUpdates?.value)
    }

    @Test
    fun transportDisconnectWhileInFlightLocksSessionFailClosed(): Unit = runBlocking {
        val sessionId = DomainId.random().value
        val display = sampleDisplay()
        val attachmentKey = LocalSessionAttachmentKey(DomainId.random(), 1L)
        val inFlightRead = CompletableDeferred<Long>()
        lateinit var gateway: DesktopMasterEmployeeGateway

        gateway = DesktopMasterEmployeeGateway(
            scope = this,
            live = { true },
            send = { frame ->
                val req = frame.message as IpcMessage.EmployeeRequest
                when (req.method) {
                    "signIn" -> gateway.reply(IpcMessage.EmployeeReply(req.requestId, sessionId, signInPayload(display, attachmentKey)))
                    "workflows.read" -> inFlightRead.complete(req.requestId)
                }
                true
            },
            disconnectTransport = {},
        )

        val auth = assertIs<SignInResult.Authenticated<*>>(
            gateway.signIn("e2emanager", "SyntheticPass!99".toCharArray()),
        )
        val session = auth.session as BranchUiSession
        assertTrue(session.isCurrent())

        val readDeferred = async(start = CoroutineStart.UNDISPATCHED) {
            session.workflows.read(LocalWorkflowQuery(LocalWorkflow.CATALOG))
        }
        inFlightRead.await()
        gateway.disconnect()

        val result = assertIs<LocalReadResult.Unavailable>(readDeferred.await())
        assertEquals(LocalServiceProblem.UNAVAILABLE, result.problem)
        assertFalse(session.isCurrent())
        assertEquals(LocalSessionLifecycle.LOCKED, session.lifecycle?.value)
        assertNull(session.attachmentUpdates?.value)
    }
}
