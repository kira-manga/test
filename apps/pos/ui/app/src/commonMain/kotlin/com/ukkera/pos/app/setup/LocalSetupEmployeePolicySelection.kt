package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails

/** An explicit unsaved navigation selection; opening requests never approves or activates. */
@Composable
internal fun LocalSetupEmployeePolicySelection(target: LocalSetupEmployeePolicyTarget?, enabled: Boolean,
    controller: LocalSetupController, clear: (() -> Unit)?) {
    if (target == null) return
    PosCard {
        CardHeading(
            title = target.login?.let {
                t("@$it", BilingualRtlFormatting.isolateCode("@$it"))
            } ?: t("Selected employee", "الموظف المختار"),
            subtitle = t(
                "Ready to update permissions (policy revision ${target.expectedPolicyRevision.value}).",
                "جاهز لتحديث الصلاحيات (إصدار السياسة ${BilingualRtlFormatting.isolateCode(target.expectedPolicyRevision.value.toString())}).",
            ),
        )
        ExpandableDetailsSection(t("Technical identifiers", "المعرّفات التقنية"), initiallyExpanded = false) {
            ScopeDetails(target.scope)
            ReviewField(t("Selected employee ID", "معرّف الموظف المختار"), target.actorId.value)
            ReviewField(t("Selected policy predecessor", "مراجعة السياسة السابقة المختارة"), target.expectedPolicyRevision.value.toString())
        }
        PosPrimaryButton(
            text = t("Edit employee permissions", "تعديل صلاحيات الموظف"),
            glyph = Glyph.SHIELD,
            onClick = { controller.openEmployeePolicies(target); clear?.invoke() },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        if (clear != null) {
            PosSecondaryButton(
                text = t("Discard this selection", "تجاهل هذا الاختيار"),
                onClick = clear,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
