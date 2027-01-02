package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.KpiMetricTile
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.TextPrimary
import com.ukkera.pos.app.ui.formatDisplayDateTime
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posResolvedText
import com.ukkera.pos.app.ui.formatStorageBytes
import com.ukkera.pos.app.ui.posText

/**
 * Encrypted full-state Master backups. Create runs only through the operational Master; restore is
 * offered only while explicitly STOPPED and the Master itself re-checks the authenticated STOP
 * binding. A restore yields a separate HELD candidate, never live state or writer admission.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun MasterBackupSection(view: LocalSetupView, controller: LocalSetupController, enabled: Boolean, restore: Boolean) {
    val language = LocalAppLanguage.current
    var autoLoaded by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(controller, enabled, view.work) {
        if (!autoLoaded && enabled && view.masterBackups == null && view.work == null) {
            autoLoaded = true
            controller.refreshMasterBackups()
        }
    }
    PosCard {
        CardHeading(
            posText(Res.string.pos_setup_encrypted_master_backups_en, Res.string.pos_setup_encrypted_master_backups_ar),
            if (restore) {
                posText(Res.string.pos_setup_restore_a_verified_archive_into_a_se_en, Res.string.pos_setup_restore_a_verified_archive_into_a_se_ar)
            } else {
                posText(Res.string.pos_setup_encrypted_full_state_backups_sealed_en, Res.string.pos_setup_encrypted_full_state_backups_sealed_ar)
            },
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = controller::refreshMasterBackups,
                enabled = enabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_read_backups_en, Res.string.pos_setup_read_backups_ar))
            }
            if (!restore) {
                Button(
                    onClick = controller::createMasterBackup,
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_setup_back_up_now_en, Res.string.pos_setup_back_up_now_ar))
                }
            }
        }
        val backups = view.masterBackups
        if (backups != null) {
            backups.chainIntact?.let { intact ->
                Notice(
                    if (intact) posText(Res.string.pos_setup_backup_chain_authenticated_en, Res.string.pos_setup_backup_chain_authenticated_ar)
                    else posText(Res.string.pos_setup_backup_chain_is_not_intact_keep_ever_en, Res.string.pos_setup_backup_chain_is_not_intact_keep_ever_ar),
                    caution = !intact, code = "POS-SET-005", screen = "setup.backup.and.storage.section")
            }
            backups.outcome?.let { outcome ->
                val text = when (outcome) {
                    LocalSetupMasterBackupOutcome.CREATED -> posText(Res.string.pos_setup_backup_created_en, Res.string.pos_setup_backup_created_ar)
                    LocalSetupMasterBackupOutcome.NOT_DUE -> posText(Res.string.pos_setup_no_backup_was_due_en, Res.string.pos_setup_no_backup_was_due_ar)
                    LocalSetupMasterBackupOutcome.CREATE_FAILED -> posText(Res.string.pos_setup_backup_was_not_created_en, Res.string.pos_setup_backup_was_not_created_ar)
                    LocalSetupMasterBackupOutcome.VERIFIED -> posText(Res.string.pos_setup_backup_verified_en, Res.string.pos_setup_backup_verified_ar)
                    LocalSetupMasterBackupOutcome.VERIFY_REFUSED -> posText(Res.string.pos_setup_backup_verification_refused_en, Res.string.pos_setup_backup_verification_refused_ar)
                    LocalSetupMasterBackupOutcome.RESTORE_HELD -> posText(Res.string.pos_setup_restored_into_a_separate_held_candid_en, Res.string.pos_setup_restored_into_a_separate_held_candid_ar)
                    LocalSetupMasterBackupOutcome.RESTORE_REFUSED -> posText(Res.string.pos_setup_restore_refused_en, Res.string.pos_setup_restore_refused_ar)
                    LocalSetupMasterBackupOutcome.RESTORE_QUARANTINED -> posText(Res.string.pos_setup_restore_candidate_quarantined_en, Res.string.pos_setup_restore_candidate_quarantined_ar)
                }
                val failed = outcome in setOf(
                    LocalSetupMasterBackupOutcome.CREATE_FAILED,
                    LocalSetupMasterBackupOutcome.VERIFY_REFUSED,
                    LocalSetupMasterBackupOutcome.RESTORE_REFUSED,
                    LocalSetupMasterBackupOutcome.RESTORE_QUARANTINED,
                )
                val reasonSuffix = backups.reason?.takeIf { it.isNotBlank() }?.let { rawReason ->
                    val localized = localizeMasterBackupReason(rawReason, language)
                    " — $localized"
                }.orEmpty()
                Notice(text + reasonSuffix, caution = failed, code = "POS-SET-004", screen = "setup.backup.and.storage.section")
            }
            if (backups.entries.isEmpty()) Notice(posText(Res.string.pos_setup_no_retained_backups_en, Res.string.pos_setup_no_retained_backups_ar))
            val sortedEntries = remember(backups.entries) { backups.entries.sortedByDescending { it.sequence } }
            sortedEntries.forEach { entry ->
                key(entry.backupId) {
                    val sequenceLabel = BilingualRtlFormatting.isolateCode("#${entry.sequence}")
                    val triggerLabel = if (entry.scheduled) {
                        posText(Res.string.pos_setup_scheduled_en, Res.string.pos_setup_scheduled_ar)
                    } else {
                        posText(Res.string.pos_setup_on_demand_en, Res.string.pos_setup_on_demand_ar)
                    }
                    val sizeLabel = formatStorageBytes(entry.snapshotBytes, language)
                    val formattedTimestamp = formatDisplayDateTime(entry.createdAtEpochMillis, language)
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            itemVerticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = sequenceLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = TextPrimary,
                                maxLines = 1,
                            )
                            StatusPill(text = triggerLabel, info = entry.scheduled)
                            Text(
                                text = sizeLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                                maxLines = 1,
                            )
                            Text(
                                text = formattedTimestamp,
                                style = MaterialTheme.typography.bodySmall,
                                color = Muted,
                                maxLines = 1,
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { controller.verifyMasterBackup(entry.backupId) },
                                enabled = enabled,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.touchTarget(),
                            ) { Text(posText(Res.string.pos_setup_verify_en, Res.string.pos_setup_verify_ar)) }
                            if (restore) {
                                Button(
                                    onClick = { controller.restoreMasterBackup(entry.backupId) },
                                    enabled = enabled,
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.touchTarget(),
                                ) { Text(posText(Res.string.pos_setup_restore_to_held_candidate_en, Res.string.pos_setup_restore_to_held_candidate_ar)) }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun localizeMasterBackupReason(rawReason: String, language: AppLanguage): String {
    val upper = rawReason.trim().uppercase()
    val summary = when {
        upper == "RETENTION_INCOMPLETE" -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_retention_incomplete_en,
            Res.string.pos_setup_backup_reason_retention_incomplete_ar,
        )
        upper == "APPROVAL_REQUIRED" -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_approval_required_en,
            Res.string.pos_setup_backup_reason_approval_required_ar,
        )
        "NOT_FOUND" in upper || "MISSING" in upper -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_not_found_en,
            Res.string.pos_setup_backup_reason_not_found_ar,
        )
        "CORRUPT" in upper || "SIGNATURE" in upper || "HASH" in upper || "DIGEST" in upper || "CHAIN" in upper || "TAMPER" in upper || "INTEGRITY" in upper -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_corrupt_en,
            Res.string.pos_setup_backup_reason_corrupt_ar,
        )
        "SCHEMA" in upper || "VERSION" in upper || "MIGRAT" in upper -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_schema_unsupported_en,
            Res.string.pos_setup_backup_reason_schema_unsupported_ar,
        )
        "KEY" in upper || "CIPHER" in upper || "DECRYPT" in upper || "ENCRYPT" in upper -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_key_unavailable_en,
            Res.string.pos_setup_backup_reason_key_unavailable_ar,
        )
        "STORAGE" in upper || "IO" in upper || "DISK" in upper || "SPACE" in upper || "DIRECTORY" in upper -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_storage_error_en,
            Res.string.pos_setup_backup_reason_storage_error_ar,
        )
        else -> null
    }
    return summary ?: posResolvedText(
        language,
        Res.string.pos_w12_b1_backup_reason_generic_en,
        Res.string.pos_w12_b1_backup_reason_generic_ar,
    )
}

private fun localizeStorageMaintenanceReason(rawReason: String, language: AppLanguage): String {
    val upper = rawReason.trim().uppercase()
    return when {
        "BACKUP" in upper || "CHAIN" in upper || "RETENTION" in upper -> posResolvedText(
            language,
            Res.string.pos_w12_b1_storage_reason_backup_required_en,
            Res.string.pos_w12_b1_storage_reason_backup_required_ar,
        )
        "HOLD" in upper || "OPEN" in upper -> posResolvedText(
            language,
            Res.string.pos_w12_b1_storage_reason_active_holds_en,
            Res.string.pos_w12_b1_storage_reason_active_holds_ar,
        )
        "STORAGE" in upper || "IO" in upper || "DISK" in upper || "SPACE" in upper -> posResolvedText(
            language,
            Res.string.pos_setup_backup_reason_storage_error_en,
            Res.string.pos_setup_backup_reason_storage_error_ar,
        )
        else -> posResolvedText(
            language,
            Res.string.pos_w12_b1_storage_reason_generic_en,
            Res.string.pos_w12_b1_storage_reason_generic_ar,
        )
    }
}

/**
 * 90-day storage compaction & client archive maintenance UI (#730 / Decision #6).
 * Strictly enforces >= 90 days retention, >= 4,096 positions, >= 4 MiB trailing window,
 * verified encrypted backup proof, and protection of active holds & open operational records.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
public fun StorageMaintenanceSection(view: LocalSetupView, controller: LocalSetupController, enabled: Boolean) {
    val language = LocalAppLanguage.current
    var autoLoaded by remember(controller) { mutableStateOf(false) }
    LaunchedEffect(controller, enabled, view.work) {
        if (!autoLoaded && enabled && view.storageMaintenance == null && view.work == null) {
            autoLoaded = true
            controller.refreshStorageMaintenance()
        }
    }
    val maintenance = view.storageMaintenance
    val retentionDays = maintenance?.retentionDays ?: 90
    val pruneSupported = maintenance?.clientArchivePruneSupported != false
    val pruneEnabled = enabled && pruneSupported
    val needsAttention = maintenance != null && (
        maintenance.hasActiveHolds ||
            maintenance.backupChainIntact == false ||
            maintenance.outcome in setOf(LocalSetupMaintenanceOutcome.REFUSED, LocalSetupMaintenanceOutcome.UNAVAILABLE)
        )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // --- 1. Routine Storage Maintenance ---
        PosCard(padding = PaddingValues(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    posText(Res.string.pos_setup_storage_compaction_maintenance_en, Res.string.pos_setup_storage_compaction_maintenance_ar),
                    posText(Res.string.pos_setup_protects_recent_branch_history_and_o_en, Res.string.pos_setup_protects_recent_branch_history_and_o_ar),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = if (needsAttention) posText(Res.string.pos_setup_needs_attention_en, Res.string.pos_setup_needs_attention_ar) else posText(Res.string.pos_setup_healthy_en, Res.string.pos_setup_healthy_ar),
                    caution = needsAttention,
                )
            }

            if (maintenance != null) {
                val eligibleSizeText = formatStorageBytes(maintenance.eligibleRawBytes, language)
                val protectedTailText = formatStorageBytes(maintenance.minimumCursorLagBytes, language)
                val statusCaption = if (maintenance.eligibleRawBytes > 0L) {
                    posText(Res.string.pos_setup_ready_to_compact_en, Res.string.pos_setup_ready_to_compact_ar, eligibleSizeText)
                } else {
                    posText(Res.string.pos_setup_backup_verified_compaction_en, Res.string.pos_setup_backup_verified_compaction_ar)
                }
                val openValue = if (language == AppLanguage.ARABIC) {
                    BilingualRtlFormatting.isolateCode(maintenance.openOperationalRecordCount.toString())
                } else {
                    maintenance.openOperationalRecordCount.toString()
                }
                val openCaption = openRecordsCaption(maintenance.openOperationalRecordCount)

                val statusValue = if (needsAttention) {
                    posText(Res.string.pos_setup_needs_attention_en, Res.string.pos_setup_needs_attention_ar)
                } else {
                    posText(Res.string.pos_setup_healthy_en, Res.string.pos_setup_healthy_ar)
                }
                val protectedValue = posText(
                    Res.string.pos_setup_days_en,
                    Res.string.pos_setup_days_ar,
                    maintenance.retentionDays,
                    BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString()),
                )
                val protectedCaption = posText(Res.string.pos_setup_min_tail_kept_en, Res.string.pos_setup_min_tail_kept_ar, protectedTailText)

                @Composable
                fun renderKpiTiles(tileModifier: Modifier) {
                    KpiMetricTile(
                        label = posText(Res.string.pos_setup_status_en, Res.string.pos_setup_status_ar),
                        value = statusValue,
                        caption = statusCaption,
                        accent = !needsAttention,
                        modifier = tileModifier,
                    )
                    KpiMetricTile(
                        label = posText(Res.string.pos_setup_protected_history_en, Res.string.pos_setup_protected_history_ar),
                        value = protectedValue,
                        caption = protectedCaption,
                        modifier = tileModifier,
                    )
                    KpiMetricTile(
                        label = posText(Res.string.pos_setup_open_records_en, Res.string.pos_setup_open_records_ar),
                        value = openValue,
                        caption = openCaption,
                        modifier = tileModifier,
                    )
                }

                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    if (maxWidth >= 520.dp) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            renderKpiTiles(Modifier.weight(1f))
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            renderKpiTiles(Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = controller::refreshStorageMaintenance,
                    enabled = enabled,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(posText(Res.string.pos_setup_check_storage_status_en, Res.string.pos_setup_check_storage_status_ar))
                }
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_run_safe_compaction_en, Res.string.pos_setup_run_safe_compaction_ar),
                    onClick = controller::runStorageCompactionNow,
                    enabled = enabled,
                )
            }

            if (maintenance != null) {
                if (maintenance.hasActiveHolds) {
                    val holdsWord = posText(Res.string.pos_setup_yes_en, Res.string.pos_setup_yes_ar)
                    Notice(
                        posText(Res.string.pos_setup_protection_active_active_holds_open_en, Res.string.pos_setup_protection_active_active_holds_open_ar, holdsWord, maintenance.openOperationalRecordCount, BilingualRtlFormatting.isolateCode(maintenance.openOperationalRecordCount.toString())),
                        caution = true,
                        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, code = "POS-SET-003", screen = "setup.backup.and.storage.section")
                }

                maintenance.outcome?.takeIf {
                    it !in setOf(
                        LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED,
                        LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_NOTHING_ELIGIBLE,
                    )
                }?.let { outcome ->
                    val label = when (outcome) {
                        LocalSetupMaintenanceOutcome.INSPECTED -> posText(Res.string.pos_setup_storage_status_refreshed_en, Res.string.pos_setup_storage_status_refreshed_ar)
                        LocalSetupMaintenanceOutcome.COMPACTED -> posText(Res.string.pos_setup_sealed_and_saved_archive_for_histori_en, Res.string.pos_setup_sealed_and_saved_archive_for_histori_ar, maintenance.compactedOperations ?: 0, BilingualRtlFormatting.isolateCode((maintenance.compactedOperations ?: 0).toString()))
                        LocalSetupMaintenanceOutcome.NOTHING_ELIGIBLE -> posText(Res.string.pos_setup_no_historical_operations_older_than_en, Res.string.pos_setup_no_historical_operations_older_than_ar, maintenance.retentionDays, BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString()))
                        LocalSetupMaintenanceOutcome.REFUSED -> posText(Res.string.pos_setup_compaction_refused_by_safety_guard_en, Res.string.pos_setup_compaction_refused_by_safety_guard_ar)
                        LocalSetupMaintenanceOutcome.BUSY -> posText(Res.string.pos_setup_master_is_currently_busy_maintenance_en, Res.string.pos_setup_master_is_currently_busy_maintenance_ar)
                        LocalSetupMaintenanceOutcome.UNAVAILABLE -> posText(Res.string.pos_setup_storage_maintenance_is_unavailable_f_en, Res.string.pos_setup_storage_maintenance_is_unavailable_f_ar)
                        LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED,
                        LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_NOTHING_ELIGIBLE -> ""
                    }
                    val caution = outcome in setOf(LocalSetupMaintenanceOutcome.REFUSED, LocalSetupMaintenanceOutcome.UNAVAILABLE)
                    val reasonSuffix = maintenance.reason?.takeIf { it.isNotBlank() }?.let { rawReason ->
                        " — ${localizeStorageMaintenanceReason(rawReason, language)}"
                    }.orEmpty()
                    Notice(
                        label + reasonSuffix,
                        caution = caution,
                        modifier = Modifier.semantics {
                            liveRegion = if (caution) LiveRegionMode.Assertive else LiveRegionMode.Polite
                        }, code = "POS-SET-002", screen = "setup.backup.and.storage.section")
                }

                ExpandableDetailsSection(
                    title = posText(Res.string.pos_setup_technical_storage_details_en, Res.string.pos_setup_technical_storage_details_ar),
                    subtitle = posText(Res.string.pos_setup_journal_head_protected_floor_wal_che_en, Res.string.pos_setup_journal_head_protected_floor_wal_che_ar),
                    initiallyExpanded = false,
                ) {
                    val lagMiB = maintenance.minimumCursorLagBytes / (1024 * 1024)
                    val arLagFormatted = formatStorageBytes(maintenance.minimumCursorLagBytes, AppLanguage.ARABIC)
                    Text(
                        posText(
                            Res.string.pos_setup_policy_floor_days_positions_mib_trai_en,
                            Res.string.pos_setup_policy_floor_days_positions_mib_trai_ar,
                            maintenance.retentionDays,
                            maintenance.minimumCursorLagPositions,
                            lagMiB,
                            AppLanguage.ARABIC.digits(maintenance.retentionDays.toString()),
                            AppLanguage.ARABIC.digits(maintenance.minimumCursorLagPositions.toString()),
                            arLagFormatted,
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                    maintenance.headSequence?.let { head ->
                        val floor = maintenance.effectiveProtectedFloor ?: 1L
                        val eligibleFmt = formatStorageBytes(maintenance.eligibleRawBytes, language)
                        Text(
                            posText(
                                Res.string.pos_setup_journal_head_protected_floor_eligibl_en,
                                Res.string.pos_setup_journal_head_protected_floor_eligibl_ar,
                                head,
                                floor,
                                maintenance.eligibleOperationCount,
                                eligibleFmt,
                                maintenance.eligibleRawBytes,
                                BilingualRtlFormatting.isolateCode("#${AppLanguage.ARABIC.digits(head.toString())}"),
                                BilingualRtlFormatting.isolateCode("#${AppLanguage.ARABIC.digits(floor.toString())}"),
                                AppLanguage.ARABIC.digits(maintenance.eligibleOperationCount.toString()),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextPrimary,
                        )
                    }
                    val holdsEn = if (maintenance.hasActiveHolds) {
                        posResolvedText(AppLanguage.ENGLISH, Res.string.pos_admin_yes_en, Res.string.pos_admin_yes_ar)
                    } else {
                        posResolvedText(AppLanguage.ENGLISH, Res.string.pos_admin_no_en, Res.string.pos_admin_no_ar)
                    }
                    val holdsAr = if (maintenance.hasActiveHolds) {
                        posResolvedText(AppLanguage.ARABIC, Res.string.pos_admin_yes_en, Res.string.pos_admin_yes_ar)
                    } else {
                        posResolvedText(AppLanguage.ARABIC, Res.string.pos_admin_no_en, Res.string.pos_admin_no_ar)
                    }
                    Text(
                        posText(
                            Res.string.pos_setup_active_holds_open_operational_record_en,
                            Res.string.pos_setup_active_holds_open_operational_record_ar,
                            holdsEn,
                            maintenance.openOperationalRecordCount,
                            holdsAr,
                            AppLanguage.ARABIC.digits(maintenance.openOperationalRecordCount.toString()),
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = Muted,
                    )
                }
            }
        }

        // --- 2. Separate Archive Cleanup Card ---
        PosCard(padding = PaddingValues(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardHeading(
                    posText(Res.string.pos_setup_archive_cleanup_en, Res.string.pos_setup_archive_cleanup_ar),
                    posText(Res.string.pos_setup_reclaim_local_disk_space_by_removing_en, Res.string.pos_setup_reclaim_local_disk_space_by_removing_ar, retentionDays, BilingualRtlFormatting.isolateCode(retentionDays.toString())),
                    modifier = Modifier.weight(1f),
                )
                StatusPill(
                    text = posText(Res.string.pos_setup_local_cache_only_en, Res.string.pos_setup_local_cache_only_ar),
                    caution = true,
                )
            }
            Notice(
                posText(Res.string.pos_setup_only_sealed_local_client_archive_seg_en, Res.string.pos_setup_only_sealed_local_client_archive_seg_ar, retentionDays, BilingualRtlFormatting.isolateCode(retentionDays.toString())),
                info = true,
                screen = "setup.storage",
            )
            OutlinedButton(
                onClick = controller::pruneClientArchiveNow,
                enabled = pruneEnabled,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.touchTarget(),
            ) {
                Text(
                    posText(Res.string.pos_setup_remove_archive_copies_older_than_day_en, Res.string.pos_setup_remove_archive_copies_older_than_day_ar, retentionDays, BilingualRtlFormatting.isolateCode(retentionDays.toString())),
                )
            }
            maintenance?.outcome?.takeIf {
                it == LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED ||
                    it == LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_NOTHING_ELIGIBLE
            }?.let { archiveOutcome ->
                val archiveLabel = when (archiveOutcome) {
                    LocalSetupMaintenanceOutcome.CLIENT_ARCHIVE_PRUNED -> posText(
                        Res.string.pos_setup_pruned_sealed_client_archive_segment_en,
                        Res.string.pos_setup_pruned_sealed_client_archive_segment_ar,
                        maintenance.prunedClientSegments ?: 0,
                        formatStorageBytes(maintenance.reclaimedClientBytes ?: 0L, language),
                        BilingualRtlFormatting.isolateCode((maintenance.prunedClientSegments ?: 0).toString()),
                    )
                    else -> posText(
                        Res.string.pos_setup_no_sealed_client_archive_segments_ol_en,
                        Res.string.pos_setup_no_sealed_client_archive_segments_ol_ar,
                        maintenance.retentionDays,
                        BilingualRtlFormatting.isolateCode(maintenance.retentionDays.toString()),
                    )
                }
                Notice(
                    archiveLabel,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            if (!pruneSupported) {
                Text(
                    posText(Res.string.pos_setup_client_archive_pruning_is_unavailabl_en, Res.string.pos_setup_client_archive_pruning_is_unavailabl_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
            }
        }
    }
}

@Composable
private fun openRecordsCaption(count: Int): String = when (count) {
    0 -> posText(Res.string.pos_setup_no_open_records_en, Res.string.pos_setup_no_open_records_ar)
    1 -> posText(Res.string.pos_setup_s_1_open_record_protected_en, Res.string.pos_setup_s_1_open_record_protected_ar)
    2 -> posText(Res.string.pos_setup_s_2_open_records_protected_en, Res.string.pos_setup_s_2_open_records_protected_ar)
    else -> posText(Res.string.pos_setup_open_records_protected_en, Res.string.pos_setup_open_records_protected_ar, count, BilingualRtlFormatting.isolateCode(count.toString()))
}

@Composable
internal fun LifecycleAuthorityForm(
    title: String,
    submit: (String, CharArray) -> Unit,
    enabled: Boolean,
) {
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    DisposableEffect(Unit) { onDispose { login = ""; password = "" } }
    PosCard {
        CardHeading(title)
        Notice(
            posText(Res.string.pos_setup_this_action_requires_the_employee_s_en, Res.string.pos_setup_this_action_requires_the_employee_s_ar),
            info = true,
            screen = "setup.lifecycle_auth",
        )
        SetupInput(login, { login = it }, posText(Res.string.pos_setup_current_employee_login_en, Res.string.pos_setup_current_employee_login_ar), enabled, 128, externalLabel = true)
        SetupSecret(password, { password = it }, posText(Res.string.pos_setup_current_employee_password_en, Res.string.pos_setup_current_employee_password_ar), enabled, externalLabel = true)
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_authenticate_and_continue_en, Res.string.pos_setup_authenticate_and_continue_ar),
            onClick = {
                if (enabled && login.isNotBlank() && password.length >= 4) {
                    val selected = login
                    val owned = password.toCharArray()
                    login = ""; password = ""
                    try {
                        submit(selected, owned)
                    } finally {
                        owned.fill('\u0000')
                    }
                }
            },
            enabled = enabled && login.isNotBlank() && password.length >= 4,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
