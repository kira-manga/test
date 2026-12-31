package com.ukkera.pos.android

import android.app.Application
import com.ukkera.pos.app.gateway.setup.LocalDeviceAdmissionIntents
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalFreshDevicePairingIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterHeadCustody
import com.ukkera.pos.app.setup.LocalSetupExistingRoleState
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.security.AndroidTrainingSetupNamespaces
import com.ukkera.pos.security.LocalTrainingCompositionSlot
import java.io.File
import java.security.KeyStore

/** Fixed application-owned setup intent namespaces; never a caller-selected storage path. */
public enum class AndroidSetupIntentRole(
    public val directoryName: String,
    public val maximumBytes: Int,
    public val maximumFiles: Int,
) {
    EMPLOYEE("ukkera.employee-enrollment-setup-ui.v1", LocalEmployeeSetupIntents.MAXIMUM_BYTES, LocalEmployeeSetupIntents.MAXIMUM_FILES),
    DEVICE_ADMISSION("ukkera.original-device-admission-setup-ui.v1", LocalDeviceAdmissionIntents.MAXIMUM_BYTES, LocalDeviceAdmissionIntents.MAXIMUM_FILES),
    FRESH_DEVICE_TARGET("ukkera.fresh-device-pairing-target-setup-ui.v1", LocalFreshDevicePairingIntents.MAXIMUM_BYTES, LocalFreshDevicePairingIntents.MAXIMUM_FILES),
    FRESH_DEVICE_MASTER("ukkera.fresh-device-pairing-master-setup-ui.v1", LocalFreshDevicePairingIntents.MAXIMUM_BYTES, LocalFreshDevicePairingIntents.MAXIMUM_FILES),
}

/** Fixed additive lifecycle namespaces; no caller-selected path. */
public class AndroidLifecyclePrivateNamespace private constructor(public val directoryName: String) {
    public companion object {
        public val INTENT: AndroidLifecyclePrivateNamespace =
            AndroidLifecyclePrivateNamespace("ukkera.local-master-lifecycle-intent.v1")
        public val STOP_BINDING: AndroidLifecyclePrivateNamespace =
            AndroidLifecyclePrivateNamespace("ukkera.local-master-stop-binding.v1")

        /** Fixed bounded slot namespaces; never shared with LIVE, the other slot or launch bytes. */
        public fun training(
            slot: LocalTrainingCompositionSlot,
            stopBinding: Boolean,
        ): AndroidLifecyclePrivateNamespace {
            val prefix = if (stopBinding) "ukkera.local-master-stop-binding"
            else "ukkera.local-master-lifecycle-intent"
            return AndroidLifecyclePrivateNamespace(
                prefix + AndroidTrainingSetupNamespaces.intentStorageSuffix(slot),
            )
        }
    }
}

/**
 * Slot-isolated local role inspection & guarded reset for Android (#884).
 * Strictly respects the live vs training composition boundary — never touches the opposite slot.
 * Refuses to wipe an active Master or linked Client unless [allowActiveReset] is explicitly true.
 */
public object AndroidLocalRoleResetSupport {
    private const val LIVE_TARGET_DIR = "ukkera-self-owned-target-v1"
    private const val LIVE_PROVISIONER_DIR = "ukkera-self-owned-provisioner-v1"
    private const val LIVE_PAIRING_TARGET_DIR = "ukkera-device-pairing-target-v1"
    private const val LIVE_CLIENT_JOURNALS_DIR = "ukkera-local-client-journals-v1"
    private const val TRAINING_CLIENT_JOURNALS_DIR = "ukkera-local-client-journals-training-v1"
    private const val LIVE_PHYSICAL_SPOOL_DIR = "physical-spool-v1"

    private fun slotSuffix(slot: LocalTrainingCompositionSlot?): String =
        slot?.name?.lowercase()?.replace('_', '-').orEmpty()

    private fun targetDirName(slot: LocalTrainingCompositionSlot?): String =
        if (slot == null) LIVE_TARGET_DIR else "$LIVE_TARGET_DIR-${slotSuffix(slot)}"

    private fun provisionerDirName(slot: LocalTrainingCompositionSlot?): String =
        if (slot == null) LIVE_PROVISIONER_DIR else "$LIVE_PROVISIONER_DIR-${slotSuffix(slot)}"

    private fun pairingTargetDirName(slot: LocalTrainingCompositionSlot?): String =
        if (slot == null) LIVE_PAIRING_TARGET_DIR else "$LIVE_PAIRING_TARGET_DIR-${slotSuffix(slot)}"

    public fun inspectExistingRoleState(
        application: Application,
        trainingSlot: LocalTrainingCompositionSlot?,
        headCustody: LocalMasterHeadCustody?,
    ): LocalSetupExistingRoleState {
        val nb = application.noBackupFilesDir
        val targetDir = File(nb, targetDirName(trainingSlot))
        val provDir = File(nb, provisionerDirName(trainingSlot))
        if (targetDir.exists() || provDir.exists()) {
            val hasCustody = runCatching { headCustody?.hasHeadCustody() == true }.getOrDefault(false)
            val hasDb = targetDir.isDirectory && runCatching {
                targetDir.walkTopDown().maxDepth(3).any { f ->
                    f.isFile && f.length() > 0 && (f.name.endsWith(".db") || f.name.contains("sqlite") || f.name == "master.db")
                }
            }.getOrDefault(false)
            return if (hasCustody || hasDb) {
                LocalSetupExistingRoleState.ACTIVE_MASTER
            } else {
                LocalSetupExistingRoleState.INCOMPLETE_MASTER
            }
        }
        val pairingDir = File(nb, pairingTargetDirName(trainingSlot))
        if (pairingDir.exists()) {
            val linked = pairingDir.isDirectory && runCatching {
                pairingDir.list().orEmpty().any { name ->
                    val base = name.removeSuffix(".pending")
                    base.contains("approved-master") || base.contains("credential") || base.contains("root-announcement")
                }
            }.getOrDefault(false)
            return if (linked) {
                LocalSetupExistingRoleState.LINKED_CLIENT
            } else {
                LocalSetupExistingRoleState.INCOMPLETE_CLIENT
            }
        }
        return LocalSetupExistingRoleState.NONE
    }

    public fun resetLocalDeviceRole(
        application: Application,
        trainingSlot: LocalTrainingCompositionSlot?,
        headCustody: LocalMasterHeadCustody?,
        allowActiveReset: Boolean,
    ): Boolean {
        val currentState = inspectExistingRoleState(application, trainingSlot, headCustody)
        if (!allowActiveReset &&
            (currentState == LocalSetupExistingRoleState.ACTIVE_MASTER ||
                currentState == LocalSetupExistingRoleState.LINKED_CLIENT)
        ) {
            PosDiag.warn(
                component = "android.setup.role_reset",
                event = "refused_active_role",
                fields = mapOf("state" to currentState.name),
            )
            return false
        }

        val nb = application.noBackupFilesDir
        val dashSuffix = slotSuffix(trainingSlot)
        val dotSuffix = if (dashSuffix.isEmpty()) "" else ".$dashSuffix"
        val intentSuffix = if (trainingSlot == null) "" else AndroidTrainingSetupNamespaces.intentStorageSuffix(trainingSlot)
        val pairedSlotTag = if (dashSuffix.isEmpty()) "" else "-$dashSuffix"

        val dirsToDelete = buildList {
            add(File(nb, targetDirName(trainingSlot)))
            add(File(nb, provisionerDirName(trainingSlot)))
            add(File(nb, pairingTargetDirName(trainingSlot)))
            add(File(nb, "ukkera.master-backups$dotSuffix.v1"))
            if (trainingSlot == null) {
                add(File(nb, LIVE_CLIENT_JOURNALS_DIR))
                add(File(nb, "ukkera-local-employee-intent-journals-v1"))
            } else {
                add(File(nb, "ukkera-local-client-journals-training-$dashSuffix-v1"))
                add(File(nb, "ukkera-local-employee-intent-journals-training-$dashSuffix-v1"))
            }
            add(File(nb, "ukkera-local-paired-device-credential-journals$pairedSlotTag-v1"))
            add(File(nb, "ukkera-local-paired-device-actor-allocations$pairedSlotTag-v1"))
            add(File(nb, "ukkera-local-paired-device-actor-intent-journals$pairedSlotTag-v1"))
            if (trainingSlot == null) {
                add(File(nb, LIVE_PHYSICAL_SPOOL_DIR))
                add(File(nb, "ukkera.local-master-launch.v1"))
                add(File(nb, "ukkera.local-lan-launch.v1"))
                add(File(nb, AndroidLifecyclePrivateNamespace.INTENT.directoryName))
                add(File(nb, AndroidLifecyclePrivateNamespace.STOP_BINDING.directoryName))
            } else {
                add(File(nb, AndroidTrainingSetupNamespaces.launchDirectoryName(trainingSlot)))
                add(File(nb, "ukkera.local-lan-launch.v1$intentSuffix"))
                add(File(nb, AndroidLifecyclePrivateNamespace.training(trainingSlot, stopBinding = false).directoryName))
                add(File(nb, AndroidLifecyclePrivateNamespace.training(trainingSlot, stopBinding = true).directoryName))
            }
            for (role in AndroidSetupIntentRole.entries) {
                add(File(nb, role.directoryName + intentSuffix))
            }
        }

        var allCleared = true
        for (dir in dirsToDelete) {
            if (dir.exists()) {
                val ok = runCatching { dir.deleteRecursively() }.getOrDefault(false)
                if (!ok && dir.exists()) {
                    allCleared = false
                    PosDiag.warn(
                        component = "android.setup.role_reset",
                        event = "delete_dir_failed",
                        fields = mapOf("dir" to dir.name),
                    )
                }
            }
        }

        runCatching { headCustody?.clear() }
        deleteSlotKeystoreAliases(trainingSlot)

        PosDiag.info(
            component = "android.setup.role_reset",
            event = "completed",
            fields = mapOf(
                "previousState" to currentState.name,
                "allowActiveReset" to allowActiveReset.toString(),
                "training" to (trainingSlot != null).toString(),
                "allCleared" to allCleared.toString(),
            ),
        )
        return allCleared && inspectExistingRoleState(application, trainingSlot, headCustody) == LocalSetupExistingRoleState.NONE
    }

    private fun deleteSlotKeystoreAliases(trainingSlot: LocalTrainingCompositionSlot?) {
        val dashSuffix = slotSuffix(trainingSlot)
        val dotSuffix = if (dashSuffix.isEmpty()) "" else ".$dashSuffix"
        val intentSuffix = if (trainingSlot == null) "" else AndroidTrainingSetupNamespaces.intentStorageSuffix(trainingSlot)
        // Match singleton aliases by EXACT equality only so LIVE reset never deletes
        // training slots' `ukkera.android.master-head-custody.v2.<slot>.v1` keys (#884).
        val exactAliases = setOf(
            "ukkera.android.master-head-custody.v2$intentSuffix",
            "ukkera.master-backup$dotSuffix.v1",
        )
        // Prefix matching is strictly reserved for namespace prefixes ending in '.' or '/'.
        val dotSlot = dashSuffix.replace('-', '.')
        val prefixes = if (trainingSlot == null) {
            listOf(
                "ukkera.self-owned.p1.v1.",
                "ukkera.self-owned.p2.v1.",
                "ukkera.local.v1/",
                "ukkera.local.v1.",
                "ukkera.device-pairing.target.v1.",
                "com.ukkera.pos.client-journal.v1/",
                "com.ukkera.pos.client-journal-head.v1/",
                "com.ukkera.pos.employee-intent-journal.v1/",
                "com.ukkera.pos.employee-intent-journal-head.v1/",
                "com.ukkera.pos.paired-device-credential-journal.v1/",
                "com.ukkera.pos.paired-device-credential-journal-head.v1/",
                "com.ukkera.pos.paired-device-actor-allocation.v1/",
                "com.ukkera.pos.paired-device-actor-allocation-head.v1/",
                "com.ukkera.pos.paired-device-actor-intent-journal.v1/",
                "com.ukkera.pos.paired-device-actor-intent-journal-head.v1/",
                "ukkera.rv.v1/",
                "ukkera.rvh.v1/",
            )
        } else {
            listOf(
                "ukkera.self-owned.p1.$dashSuffix.v1.",
                "ukkera.self-owned.p2.$dashSuffix.v1.",
                "ukkera.local.$dashSuffix.v1/",
                "ukkera.local.$dashSuffix.v1.",
                "ukkera.device-pairing.target.$dashSuffix.v1.",
                "com.ukkera.pos.client-journal.training.$dotSlot.v1/",
                "com.ukkera.pos.client-journal-head.training.$dotSlot.v1/",
                "com.ukkera.pos.employee-intent-journal.training.$dotSlot.v1/",
                "com.ukkera.pos.employee-intent-journal-head.training.$dotSlot.v1/",
                "com.ukkera.pos.paired-device-credential-journal.$dotSlot.v1/",
                "com.ukkera.pos.paired-device-credential-journal-head.$dotSlot.v1/",
                "com.ukkera.pos.paired-device-actor-allocation.$dotSlot.v1/",
                "com.ukkera.pos.paired-device-actor-allocation-head.$dotSlot.v1/",
                "com.ukkera.pos.paired-device-actor-intent-journal.$dotSlot.v1/",
                "com.ukkera.pos.paired-device-actor-intent-journal-head.$dotSlot.v1/",
                "ukkera.rv.$dotSlot.v1/",
                "ukkera.rvh.$dotSlot.v1/",
            )
        }
        runCatching {
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            val matching = mutableListOf<String>()
            val aliases = ks.aliases()
            while (aliases.hasMoreElements()) {
                val alias = aliases.nextElement()
                if (alias in exactAliases || prefixes.any { alias.startsWith(it) }) {
                    matching += alias
                }
            }
            for (alias in matching) {
                runCatching { ks.deleteEntry(alias) }
            }
        }
    }
}
