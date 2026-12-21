package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.ui.AppLanguage
import com.ukkera.pos.app.ui.BilingualRtlFormatting
import com.ukkera.pos.app.ui.LocalAppLanguage
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Glyph
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.PosSecondaryButton
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.ScopeDetails
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** An explicit unsaved navigation selection; opening requests never approves or activates. */
@Composable
internal fun LocalSetupEmployeePolicySelection(target: LocalSetupEmployeePolicyTarget?, enabled: Boolean,
    controller: LocalSetupController, clear: (() -> Unit)?) {
    if (target == null) return
    PosCard {
        CardHeading(
            title = target.login?.let {
                val handle = "@$it"
                if (LocalAppLanguage.current == AppLanguage.ARABIC) BilingualRtlFormatting.isolateCode(handle) else handle
            } ?: posText(Res.string.pos_setup_selected_employee_en, Res.string.pos_setup_selected_employee_ar),
            subtitle = posText(Res.string.pos_setup_ready_to_update_permissions_policy_r_en, Res.string.pos_setup_ready_to_update_permissions_policy_r_ar, target.expectedPolicyRevision.value, BilingualRtlFormatting.isolateCode(target.expectedPolicyRevision.value.toString())),
        )
        ExpandableDetailsSection(posText(Res.string.pos_setup_technical_identifiers_en, Res.string.pos_setup_technical_identifiers_ar), initiallyExpanded = false) {
            ScopeDetails(target.scope)
            ReviewField(posText(Res.string.pos_setup_selected_employee_id_en, Res.string.pos_setup_selected_employee_id_ar), target.actorId.value)
            ReviewField(posText(Res.string.pos_setup_selected_policy_predecessor_en, Res.string.pos_setup_selected_policy_predecessor_ar), target.expectedPolicyRevision.value.toString())
        }
        PosPrimaryButton(
            text = posText(Res.string.pos_setup_edit_employee_permissions_en, Res.string.pos_setup_edit_employee_permissions_ar),
            glyph = Glyph.SHIELD,
            onClick = { controller.openEmployeePolicies(target); clear?.invoke() },
            enabled = enabled,
            modifier = Modifier.fillMaxWidth(),
        )
        if (clear != null) {
            PosSecondaryButton(
                text = posText(Res.string.pos_setup_discard_this_selection_en, Res.string.pos_setup_discard_this_selection_ar),
                onClick = clear,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
