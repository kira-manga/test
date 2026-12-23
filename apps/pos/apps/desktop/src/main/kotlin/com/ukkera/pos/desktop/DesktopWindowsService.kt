package com.ukkera.pos.desktop

import com.sun.jna.Pointer
import com.sun.jna.platform.win32.Advapi32
import com.sun.jna.platform.win32.Winsvc
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.SelfOwnedInstalledIdentityResultV2
import com.ukkera.pos.security.WindowsDesktopFiles
import com.ukkera.pos.security.WindowsInstalledApplicationIdentity
import java.io.File
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.util.UUID
import java.util.concurrent.CountDownLatch

/**
 * Windows Service Control Manager entry for the packaged Master service process. It composes the
 * [DesktopMasterServiceHost] over the observed packaged-service identity; when that identity or
 * custody is refused the service stops with a service-specific error, never a fallback.
 */
internal object DesktopWindowsService {
    const val ARGUMENT = "--service"
    private const val ERROR_CALL_NOT_IMPLEMENTED = 120
    private val stopped = CountDownLatch(1)
    private val statusLock = Any()
    private var checkPoint = 0
    @Volatile private var handle: Winsvc.SERVICE_STATUS_HANDLE? = null

    // JNA callbacks stay strongly referenced for the whole process lifetime.
    private val handler = Winsvc.HandlerEx { control, _, _, _ ->
        when (control) {
            Winsvc.SERVICE_CONTROL_STOP, Winsvc.SERVICE_CONTROL_SHUTDOWN -> {
                PosDiag.info("win.service", "scm_stop_requested", fields = mapOf("control" to control.toString()))
                report(Winsvc.SERVICE_STOP_PENDING, 0)
                stopped.countDown()
                0
            }
            Winsvc.SERVICE_CONTROL_INTERROGATE -> 0
            else -> ERROR_CALL_NOT_IMPLEMENTED
        }
    }

    private val main = object : Winsvc.SERVICE_MAIN_FUNCTION {
        override fun callback(argc: Int, argv: Pointer?) {
            PosDiag.configure(role = "windows-master-service")
            PosDiag.info("win.service", "service_main_enter")
            val serviceIdentity = runCatching { DesktopWindowsServiceIdentity.current() }.getOrElse { failure ->
                PosDiag.error("win.service", "identity_resolution_failed", error = failure)
                PosDiag.flushBlockingForTest()
                return
            }
            handle = Advapi32.INSTANCE.RegisterServiceCtrlHandlerEx(
                serviceIdentity.serviceName, handler, null)
            if (handle == null) {
                PosDiag.error("win.service", "register_ctrl_handler_failed", fields = mapOf("serviceName" to serviceIdentity.serviceName))
                PosDiag.flushBlockingForTest()
                return
            }
            report(Winsvc.SERVICE_START_PENDING, 0)
            val started = runCatching { DesktopMasterServiceHost.windows().also { it.start() } }
            runCatching { probe(serviceIdentity, started.exceptionOrNull()) }
            val host = started.getOrElse { failure ->
                PosDiag.error(
                    component = "win.service",
                    event = "service_start_failed",
                    message = "Master service failed to start (exitCode=4)",
                    fields = mapOf("serviceName" to serviceIdentity.serviceName),
                    error = failure,
                )
                PosDiag.flushBlockingForTest()
                report(Winsvc.SERVICE_STOPPED, 0, exitCode = 4)
                return
            }
            PosDiag.info("win.service", "service_running", fields = mapOf("serviceName" to serviceIdentity.serviceName))
            report(Winsvc.SERVICE_RUNNING, Winsvc.SERVICE_ACCEPT_STOP or Winsvc.SERVICE_ACCEPT_SHUTDOWN)
            stopped.await()
            val stopOutcome = runCatching { host.stop() }.getOrElse { failure ->
                PosDiag.error("win.service", "service_stop_exception", error = failure)
                DesktopMasterStopOutcome.Failed(failure::class.simpleName ?: "StopException")
            }
            PosDiag.info(
                component = "win.service",
                event = "service_stopped",
                fields = mapOf("exitCode" to stopOutcome.serviceExitCode.toString()),
            )
            PosDiag.flushBlockingForTest()
            report(Winsvc.SERVICE_STOPPED, 0, exitCode = stopOutcome.serviceExitCode)
        }
    }

    /** Blocks in the SCM dispatcher until the service stops; nonzero when not started by SCM. */
    fun run(): Int {
        val serviceIdentity = runCatching { DesktopWindowsServiceIdentity.current() }.getOrElse { return 4 }
        @Suppress("UNCHECKED_CAST")
        val table = Winsvc.SERVICE_TABLE_ENTRY().toArray(2) as Array<Winsvc.SERVICE_TABLE_ENTRY>
        table[0].lpServiceName = serviceIdentity.serviceName
        table[0].lpServiceProc = main
        table[1].lpServiceName = null
        table[1].lpServiceProc = null
        table.forEach { it.write() }
        return if (Advapi32.INSTANCE.StartServiceCtrlDispatcher(table)) 0 else 3
    }

    private fun report(state: Int, accepted: Int, exitCode: Int = 0) = synchronized(statusLock) {
        val pending = state == Winsvc.SERVICE_START_PENDING || state == Winsvc.SERVICE_STOP_PENDING
        checkPoint = if (pending) checkPoint + 1 else 0
        val status = Winsvc.SERVICE_STATUS().apply {
            dwServiceType = 0x10 // SERVICE_WIN32_OWN_PROCESS
            dwCurrentState = state
            dwControlsAccepted = accepted
            dwCheckPoint = checkPoint
            if (exitCode != 0) { dwWin32ExitCode = 1066; dwServiceSpecificExitCode = exitCode } // ERROR_SERVICE_SPECIFIC_ERROR
            dwWaitHint = if (state == Winsvc.SERVICE_STOP_PENDING) 30_000 else if (state == Winsvc.SERVICE_START_PENDING) 60_000 else 0
        }
        handle?.let { Advapi32.INSTANCE.SetServiceStatus(it, status) }
    }

    private val TRUSTED_PROBE_OWNERS = setOf("S-1-5-32-544", "S-1-5-18") // BUILTIN\Administrators, LocalSystem
    private val TRUSTED_PROBE_FILE_OWNERS = TRUSTED_PROBE_OWNERS + "S-1-5-19" // + NT AUTHORITY\LocalService
    private val TRUSTED_PROBE_ACL_PRINCIPALS = setOf(
        "BUILTIN\\ADMINISTRATORS",
        "NT AUTHORITY\\SYSTEM",
        "NT AUTHORITY\\LOCAL SERVICE",
        "CREATOR OWNER",
    )
    private val PROBE_WRITE_PERMISSIONS = setOf(
        AclEntryPermission.WRITE_DATA,
        AclEntryPermission.APPEND_DATA,
        AclEntryPermission.ADD_FILE,
        AclEntryPermission.ADD_SUBDIRECTORY,
        AclEntryPermission.DELETE,
        AclEntryPermission.DELETE_CHILD,
        AclEntryPermission.WRITE_ACL,
        AclEntryPermission.WRITE_OWNER,
    )

    /**
     * Test-runner diagnostic: disabled on commercial release identities; on TEST builds, writes
     * only when an administrator pre-created a non-reparse-point probe directory whose DACL
     * grants write/delete rights only to Administrators, SYSTEM, or LocalService.
     */
    internal fun verifiedTestProbeDirectory(serviceIdentity: DesktopWindowsServiceIdentity): java.nio.file.Path? {
        if (!serviceIdentity.isTestIdentity) return null
        val programData = System.getenv("ProgramData") ?: return null
        val dirPath = File(programData, "UkkeraPOSTestProbe").toPath().toAbsolutePath().normalize()
        if (!Files.exists(dirPath, LinkOption.NOFOLLOW_LINKS)) return null
        val observed = runCatching { WindowsDesktopFiles.observe(dirPath) }.getOrNull() ?: return null
        if (!observed.directory || observed.ownerSid !in TRUSTED_PROBE_OWNERS) return null
        val aclView = Files.getFileAttributeView(dirPath, AclFileAttributeView::class.java, LinkOption.NOFOLLOW_LINKS) ?: return null
        val entries = runCatching { aclView.acl }.getOrNull() ?: return null
        val hasUntrustedWriteAce = entries.any { entry ->
            entry.type() == AclEntryType.ALLOW &&
                entry.permissions().any { it in PROBE_WRITE_PERMISSIONS } &&
                entry.principal().name.uppercase() !in TRUSTED_PROBE_ACL_PRINCIPALS
        }
        if (hasUntrustedWriteAce) return null
        return dirPath
    }

    internal fun writeVerifiedTestProbeFile(serviceIdentity: DesktopWindowsServiceIdentity, filename: String, content: String) {
        val dirPath = verifiedTestProbeDirectory(serviceIdentity) ?: return
        val filePath = dirPath.resolve(filename).normalize()
        if (filePath.parent != dirPath) return
        if (Files.exists(filePath, LinkOption.NOFOLLOW_LINKS)) {
            val fileObs = runCatching { WindowsDesktopFiles.observe(filePath) }.getOrNull() ?: return
            if (fileObs.directory || fileObs.links != 1 || fileObs.ownerSid !in TRUSTED_PROBE_FILE_OWNERS) return
        }
        val tmpPath = dirPath.resolve(".probe-${UUID.randomUUID()}.tmp")
        try {
            Files.writeString(
                tmpPath,
                content,
                Charsets.UTF_8,
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE,
            )
            Files.move(tmpPath, filePath, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            runCatching { Files.deleteIfExists(tmpPath) }
        }
    }

    private fun probe(serviceIdentity: DesktopWindowsServiceIdentity, hostFailure: Throwable?) {
        if (verifiedTestProbeDirectory(serviceIdentity) == null) return
        val line = when (val result = WindowsInstalledApplicationIdentity.capturePackagedService(
            serviceIdentity.target())) {
            is SelfOwnedInstalledIdentityResultV2.Data -> "DATA pfn=${result.value.target.let {
                (it as? com.ukkera.pos.security.SelfOwnedWindowsPackagedServiceIdentityV2)?.packageFamilyName }} " +
                "appContainer=${result.value.isAppContainer}"
            is SelfOwnedInstalledIdentityResultV2.Refused -> "REFUSED ${result.code}"
        }
        // Outcome class only: no message, path or identity detail beyond the probe line above.
        val host = when (hostFailure) {
            null -> "host=STARTED"
            else -> "host=REFUSED ${hostFailure::class.simpleName} at " + hostFailure.stackTrace.take(3)
                .joinToString("<") { it.className.substringAfterLast('.') + "." + it.methodName }
        }
        val acl = hostFailure as? DesktopWindowsConsolePeerAccess.Failure
        val detail = acl?.let { " peerAclStep=${it.step.name} win32=${it.nativeCode.takeIf { value -> value in 0..65535 } ?: -1}" } ?: ""
        writeVerifiedTestProbeFile(serviceIdentity, "service-probe.txt", "$line $host$detail\n")
    }
}
