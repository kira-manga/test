package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.ui.touchTarget

/** An explicit unsaved navigation selection; opening requests never approves or activates. */
@Composable
internal fun LocalSetupEmployeePolicySelection(target: LocalSetupEmployeePolicyTarget?, enabled: Boolean,
    controller: LocalSetupController, clear: (() -> Unit)?) {
    if (target == null) return
    Notice(t("Review the employee and current permissions version.", "راجع الموظف وإصدار الصلاحيات الحالي."))
    ScopeDetails(target.scope)
    ReviewField(t("Selected employee ID", "معرّف الموظف المختار"), target.actorId.value)
    ReviewField(t("Selected policy predecessor", "مراجعة السياسة السابقة المختارة"), target.expectedPolicyRevision.value.toString())
    OutlinedButton(onClick = { controller.openEmployeePolicies(target); clear?.invoke() }, enabled = enabled,
        modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(t("Edit employee permissions", "تعديل صلاحيات الموظف"))
    }
    if (clear != null) OutlinedButton(onClick = clear, modifier = Modifier.fillMaxWidth().touchTarget()) {
        Text(t("Discard this selection", "تجاهل هذا الاختيار"))
    }
}
