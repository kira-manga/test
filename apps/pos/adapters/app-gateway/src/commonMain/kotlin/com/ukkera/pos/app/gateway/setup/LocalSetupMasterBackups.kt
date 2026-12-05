package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.recovery.store.MasterBackupKeyCustody
import com.ukkera.pos.recovery.store.MasterBackupVault
import com.ukkera.pos.recovery.store.MasterHeldCandidateMigrationRunner
import com.ukkera.pos.recovery.store.MasterRestoreTarget
import com.ukkera.pos.recovery.store.MasterStateBackupConfiguration
import com.ukkera.pos.recovery.store.MasterStateSnapshot
import com.ukkera.pos.security.NativeHistoryPhysicalReadProfileV2

/**
 * Platform custody for the Master's encrypted full-state backups: the platform recovery key,
 * owner-only archive vault, a separate fresh/quarantined restore target, a held-candidate
 * migration runner and a capture producer that goes through exactly the given operational Master.
 * Composition plumbing only: the common coordinator owns scheduling, verification, anchor
 * validation and the restore approval check.
 */
public interface LocalSetupMasterBackups {
    public val keys: MasterBackupKeyCustody
    public val vault: MasterBackupVault
    /** Never the live Master database location. */
    public val restoreTarget: MasterRestoreTarget
    public val configuration: MasterStateBackupConfiguration get() = MasterStateBackupConfiguration()
    /** Target Room schema version produced for a restored HELD candidate. */
    public val targetSchemaVersion: Int get() = NativeHistoryPhysicalReadProfileV2.ROOM_SCHEMA_VERSION
    /** Platform migration runner operating strictly on the HELD candidate directory. */
    public val migrationRunner: MasterHeldCandidateMigrationRunner
    /** Consistent snapshot captured through [master]'s own serialized native capture. */
    public suspend fun capture(master: LocalSetupMaster): MasterStateSnapshot
}
