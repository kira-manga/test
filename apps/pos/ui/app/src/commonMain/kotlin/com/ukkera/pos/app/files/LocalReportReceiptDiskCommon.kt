package com.ukkera.pos.app.files

import com.ukkera.pos.app.LocalBranchReportFileReceipt
import com.ukkera.pos.app.LocalReportReceiptDisk
import com.ukkera.pos.app.LocalReportRecoveredPublication
import com.ukkera.pos.app.MAX_LOCAL_REPORT_CSV_BYTES
import com.ukkera.pos.app.useCleared
import com.ukkera.pos.security.sha256

internal val REQUIRED_REPORT_ROOT_ENTRIES: Set<String> = setOf("custody.lock", "receipts", "published")

/** Validates that a relative report disk path contains only clean single path segments. */
internal fun validateReportRelativePath(relative: String) {
    check(
        relative.isEmpty() ||
            relative.split('/').all { it.isNotEmpty() && it != "." && it != ".." && '\\' !in it },
    )
}

/**
 * Shared published-report verification core across Desktop, Android, and iOS: runs platform
 * inode/hard-link checks via [verifyPlatformLink], verifies the spool digest, reads back the
 * published file bounded to [MAX_LOCAL_REPORT_CSV_BYTES] and verifies byte count + SHA-256,
 * then fsyncs the `published` directory.
 */
internal inline fun LocalReportReceiptDisk.verifyPublishedCommon(
    receipt: LocalBranchReportFileReceipt,
    verifyPlatformLink: () -> Unit,
): Boolean = try {
    verifyPlatformLink()
    verifySpool(receipt)
    val source = checkNotNull(receipt.source)
    readBounded(published(receipt.fileName), MAX_LOCAL_REPORT_CSV_BYTES).useCleared {
        check(it.size == source.byteCount && sha256(it).value == source.contentSha256)
    }
    forceDirectory("published")
    true
} catch (_: Exception) {
    false
}

/** Default publication recovery when the private hard link itself is the published artifact. */
internal fun LocalReportReceiptDisk.defaultRecoverPublication(
    receipt: LocalBranchReportFileReceipt,
): LocalReportRecoveredPublication =
    if (verifyPublished(receipt)) LocalReportRecoveredPublication.ALREADY_PUBLISHED_VERIFIED
    else LocalReportRecoveredPublication.NOT_VERIFIED
