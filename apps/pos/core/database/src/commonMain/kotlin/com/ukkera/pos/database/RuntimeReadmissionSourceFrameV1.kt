package com.ukkera.pos.database

import com.ukkera.pos.security.NativeHistoryRecordedHeadV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.types.DomainId

/** Pure exact marker validation, never source/authority construction. The scanner
 * obtains every expected value from its actual native readmission source capability.
 * An ordinary startup scanner never invokes this profile. */
internal fun requireReadmissionSourceFrameV1(row: RuntimeHistoryRowViewV2, frameId: DomainId,
    parent: NativeHistoryRecordedHeadV2, originalRecordDigest: PayloadDigest) {
    historyShapeV2(row.table == RuntimeHistoryTableV2.WRITE_FRAME && row.rowId == 1L &&
        row.number("singleton") == 1L && row.text("frameId") == frameId.value &&
        row.text("transactionId") == frameId.value && row.number("purposeTag") == RuntimeWritePurposeV2.PROVISIONING.tag.toLong() &&
        row.number("parentKind") == RuntimeHistoryParentKindV2.RECORDED_EVENT.tag.toLong() &&
        row.number("parentSequence") == parent.historySequence && row.text("parentDigest") == parent.historyDigest.value &&
        parent.historySequence < Long.MAX_VALUE && row.number("nextSequence") == parent.historySequence + 1L &&
        row.text("originalIntentDigest") == originalRecordDigest.value)
}
