package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.GrantDetails
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId

/** Presets only edit the requested branch grants. The Master validates the submitted definition. */
@Composable
internal fun LocalSetupPermissionSets(
    scope: BranchScope,
    actor: DomainId,
    grants: List<PermissionGrant>,
    enabled: Boolean,
    add: (List<PermissionGrant>) -> Unit,
) = FirstAccountPermissionPresets(scope, actor, grants, enabled, add)

@Composable
internal fun GrantSwitches(actor: DomainId, grants: List<PermissionGrant>, enabled: Boolean, update: (List<PermissionGrant>) -> Unit) {
    // Preserve exact row order so toggling a switch off never shifts another switch under the user's cursor,
    // while keying strictly on full PermissionGrant identity so distinct ALLOW/DENY or scoped grants are preserved.
    var ordered by remember(actor) { mutableStateOf<List<PermissionGrant>>(emptyList()) }
    val active = grants.distinct()
    val merged = remember(ordered, active) {
        ordered + active.filter { it !in ordered }
    }
    LaunchedEffect(actor, active) {
        if (merged != ordered) ordered = merged
    }
    merged.forEach { grant ->
        val checked = grant in active
        val canChange = enabled && (checked || grants.size < 1024)
        Row(Modifier.fillMaxWidth().touchTarget().toggleable(checked, canChange, Role.Switch) { value ->
            if (value) {
                update((grants + grant).distinct())
            } else {
                update(grants.filterNot { it == grant })
            }
        }, verticalAlignment = Alignment.CenterVertically) {
            val effect = if (grant.effect == GrantEffect.DENY) t("Deny · ", "منع · ") else ""
            Text(effect + permissionLabel(grant.permission.action), Modifier.weight(1f))
            Switch(checked, onCheckedChange = null, enabled = canChange)
        }
    }
    if (grants.isNotEmpty()) ExpandableDetailsSection(t("Permission limits and scope", "حدود الصلاحيات ونطاقها")) {
        grants.forEachIndexed { index, grant -> GrantDetails(index, grant) }
    }
}

@Composable
internal fun permissionLabel(action: SecurityAction): String = when (action) {
    SecurityAction.CATALOG_READ -> t("View products", "عرض المنتجات")
    SecurityAction.ORDER_CREATE -> t("Create orders", "إنشاء الطلبات")
    SecurityAction.ORDER_READ -> t("View orders", "عرض الطلبات")
    SecurityAction.ORDER_EDIT -> t("Edit orders", "تعديل الطلبات")
    SecurityAction.CASH_READ -> t("View drawer", "عرض درج النقد")
    SecurityAction.CASH_OPEN -> t("Open drawer", "فتح الدرج")
    SecurityAction.CASH_MOVE -> t("Move cash", "حركة النقد")
    SecurityAction.CASH_TRANSFER -> t("Transfer cash", "تحويل النقد")
    SecurityAction.CASH_RECEIVE -> t("Receive cash", "استلام النقد")
    SecurityAction.CASH_CLOSE -> t("Close drawer", "إغلاق الدرج")
    SecurityAction.COLLECTION_BEGIN -> t("Take payments", "تحصيل المدفوعات")
    SecurityAction.COLLECTION_ATTEST -> t("Confirm payment", "تأكيد الدفع")
    SecurityAction.COLLECTION_FINALIZE -> t("Complete payment", "إتمام الدفع")
    SecurityAction.COLLECTION_FINALIZE_ZERO -> t("Complete zero balance", "إتمام طلب رصيده صفر")
    SecurityAction.OPERATION_RESULT_RECOVERY -> t("Recover results", "استعادة النتائج")
    SecurityAction.INVENTORY_QUANTITY_READ -> t("View quantities", "عرض الكميات")
    SecurityAction.PURCHASING_READ -> t("View purchases", "عرض المشتريات")
    SecurityAction.INVENTORY_COST_READ -> t("View costs", "عرض التكلفة")
    SecurityAction.INVENTORY_ADJUST -> t("Adjust stock", "تعديل المخزون")
    SecurityAction.CATALOG_ACTIVATE -> t("Activate catalog", "تفعيل دليل المنتجات")
    SecurityAction.WAREHOUSE_CONFIGURE -> t("Manage warehouses", "إدارة المخازن")
    SecurityAction.CASH_CONFIGURE -> t("Configure cash", "إعداد النقد")
    SecurityAction.TENDER_CONFIGURE -> t("Manage payment methods", "إدارة طرق الدفع")
    SecurityAction.OPENING_INVENTORY_APPROVE -> t("Approve opening stock", "اعتماد الرصيد الافتتاحي")
    SecurityAction.RETURN_CLAIM -> t("Request returns", "طلب إرجاع")
    SecurityAction.RETURN_RECEIPT_LOOKUP -> t("Find receipts", "البحث عن الإيصالات")
    SecurityAction.RETURN_ACCEPT -> t("Accept returns", "قبول المرتجعات")
    SecurityAction.REFUND_RECORD -> t("Record refunds", "تسجيل المبالغ المستردة")
    SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION -> t("Manage employees", "إدارة الموظفين")
    SecurityAction.DEVICE_ADMINISTRATION -> t("Manage devices", "إدارة الأجهزة")
    SecurityAction.MASTER_LIFECYCLE -> t("Stop or resume Master", "إيقاف الجهاز الرئيسي أو استئنافه")
    else -> action.name
}
