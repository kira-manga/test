package com.ukkera.pos.android

import android.app.Application
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalLanLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLifecycleIntentStore
import com.ukkera.pos.app.gateway.setup.LocalMasterMaintenanceScheduler
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/** Android composition only. Setup, original-ID recovery and lifetime transitions are shared. */
internal class AndroidLocalSetupOwner(
    application: Application,
    beforeRetirement: (AndroidLocalSetupOwner, Deferred<Unit>) -> Unit,
    beforeClientHosting: () -> Unit,
) {
    private val headCustody = AndroidMasterHeadCustody(application)
    val launchRecord: LocalMasterLaunchRecord = LocalMasterLaunchRecord(AndroidLocalMasterLaunchStorage(application))
    private val schedulerScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var maintenanceScheduler: LocalMasterMaintenanceScheduler? = null

    val controller: LocalSetupCoordinator = LocalSetupCoordinator(
        services = AndroidLocalSetupNativeServices(
            application = application,
            publication = (application as PosApplication).localClient,
            headCustody = headCustody,
        ),
        employeeSetupIntents = LocalEmployeeSetupIntents(AndroidSetupIntentStorage(application)),
        launchRecord = launchRecord,
        lanLaunchRecord = LocalLanLaunchRecord(
            AndroidLocalMasterLaunchStorage(
                application,
                "ukkera.local-lan-launch.v1",
                LocalLanLaunchRecord.MAXIMUM_BYTES,
            ),
        ),
        execution = AndroidLocalSetupExecution(),
        beforeRetirement = { _, completion ->
            stopMaintenanceScheduler()
            beforeRetirement(this, completion)
        },
        beforeClientHosting = beforeClientHosting,
        deviceAdmissionIntents = LocalDeviceAdmissionIntents(
            AndroidSetupIntentStorage(application, AndroidSetupIntentRole.DEVICE_ADMISSION),
        ),
        freshDevicePairingIntents = LocalFreshDevicePairingIntents(
            AndroidSetupIntentStorage(application, AndroidSetupIntentRole.FRESH_DEVICE_TARGET),
            AndroidSetupIntentStorage(application, AndroidSetupIntentRole.FRESH_DEVICE_MASTER),
        ),
        pairingDocuments = (application as PosApplication).pairingDocuments,
        lifecycleIntents = LocalMasterLifecycleIntentStore(
            AndroidLocalMasterLifecycleIntentStorage(application),
        ),
        stopBindingIntents = LocalMasterLifecycleIntentStore(
            AndroidLocalMasterLifecycleIntentStorage(application, AndroidLifecyclePrivateNamespace.STOP_BINDING),
        ),
        headCustody = headCustody,
    )

    init {
        /** Scheduled-backup & idle 90-day storage maintenance due checks via the operational Master. */
        maintenanceScheduler = LocalMasterMaintenanceScheduler(
            scope = schedulerScope,
            diagComponent = "android.setup.scheduler",
            runBackup = { controller.runScheduledMasterBackup() },
            runMaintenance = { controller.runScheduledStorageMaintenance() },
        ).also { it.start() }
    }

    private fun stopMaintenanceScheduler() {
        maintenanceScheduler?.stop()
        schedulerScope.cancel()
    }

    fun lockPresentation(): Unit = controller.lockPresentation()
    fun reopenRetainedMaster(): Unit = controller.reopenRetainedMaster()
    fun requestRetirement(intentional: Boolean = false): Deferred<Unit> {
        stopMaintenanceScheduler()
        return controller.requestRetirement(intentional)
    }
}
