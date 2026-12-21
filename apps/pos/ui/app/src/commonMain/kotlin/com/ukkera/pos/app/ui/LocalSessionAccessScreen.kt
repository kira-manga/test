package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.navigation.NavigationAction
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

/** No business gateway, pending-result read or private editor is acquired by this status view. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LocalSessionAccessScreen(runtime: UkkeraRuntime, token: NavigationToken) {
    val presentation by runtime.presentation.collectAsState()
    val mode = presentation.display?.workspaceMode
    val language = LocalAppLanguage.current
    val heading = when (mode) {
        LocalSessionWorkspaceMode.AUTHENTICATION_ONLY -> copy(Copy.AUTHENTICATION_ONLY)
        LocalSessionWorkspaceMode.SUPPLIER_ONLY -> posText(Res.string.pos_workflow_supplier_only_local_connection_en, Res.string.pos_workflow_supplier_only_local_connection_ar)
        LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY -> posText(Res.string.pos_workflow_local_supplier_invoice_capture_conne_en, Res.string.pos_workflow_local_supplier_invoice_capture_conne_ar)
        LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY -> posText(Res.string.pos_workflow_local_captured_invoice_matching_conn_en, Res.string.pos_workflow_local_captured_invoice_matching_conn_ar)
        LocalSessionWorkspaceMode.WAREHOUSE_ONLY -> posText(Res.string.pos_workflow_warehouse_only_local_connection_en, Res.string.pos_workflow_warehouse_only_local_connection_ar)
        LocalSessionWorkspaceMode.REPORTS_ONLY -> posText(Res.string.pos_workflow_reports_only_local_connection_en, Res.string.pos_workflow_reports_only_local_connection_ar)
        LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY -> posText(Res.string.pos_workflow_local_stock_transfer_connection_en, Res.string.pos_workflow_local_stock_transfer_connection_ar)
        LocalSessionWorkspaceMode.KITCHEN_ONLY -> posText(Res.string.pos_workflow_local_kitchen_station_connection_en, Res.string.pos_workflow_local_kitchen_station_connection_ar)
        LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY -> posText(Res.string.pos_workflow_local_retail_order_connection_en, Res.string.pos_workflow_local_retail_order_connection_ar)
        LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY -> posText(Res.string.pos_workflow_local_historical_payment_correction_en, Res.string.pos_workflow_local_historical_payment_correction_ar)
        LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY -> posText(Res.string.pos_workflow_local_counter_goods_receipt_connecti_en, Res.string.pos_workflow_local_counter_goods_receipt_connecti_ar)
        LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY -> posText(Res.string.pos_workflow_local_unpaid_food_check_connection_en, Res.string.pos_workflow_local_unpaid_food_check_connection_ar)
        LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY -> posText(Res.string.pos_workflow_local_food_financial_and_original_re_en, Res.string.pos_workflow_local_food_financial_and_original_re_ar)
        LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY -> posText(Res.string.pos_workflow_local_table_assignment_connection_en, Res.string.pos_workflow_local_table_assignment_connection_ar)
        else -> copy(Copy.SESSION_ACCESS)
    }
    val body = when (mode) {
        LocalSessionWorkspaceMode.AUTHENTICATION_ONLY -> copy(Copy.AUTHENTICATION_ONLY_BODY)
        LocalSessionWorkspaceMode.SUPPLIER_ONLY -> posText(Res.string.pos_workflow_this_connection_installs_only_the_su_en, Res.string.pos_workflow_this_connection_installs_only_the_su_ar)
        LocalSessionWorkspaceMode.INVOICE_CAPTURE_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_invoice_cla_en, Res.string.pos_workflow_this_connection_provides_invoice_cla_ar)
        LocalSessionWorkspaceMode.INVOICE_MATCHING_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_captured_in_en, Res.string.pos_workflow_this_connection_provides_captured_in_ar)
        LocalSessionWorkspaceMode.WAREHOUSE_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_the_warehou_en, Res.string.pos_workflow_this_connection_provides_the_warehou_ar)
        LocalSessionWorkspaceMode.REPORTS_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_existing_cu_en, Res.string.pos_workflow_this_connection_provides_existing_cu_ar)
        LocalSessionWorkspaceMode.STOCK_TRANSFERS_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_same_branch_en, Res.string.pos_workflow_this_connection_provides_same_branch_ar)
        LocalSessionWorkspaceMode.KITCHEN_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_station_dis_en, Res.string.pos_workflow_this_connection_provides_station_dis_ar)
        LocalSessionWorkspaceMode.FOOD_TABLE_ASSIGNMENTS_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_your_own_ch_en, Res.string.pos_workflow_this_connection_provides_your_own_ch_ar)
        LocalSessionWorkspaceMode.FOOD_CHECKS_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_your_own_ch_9fd084_en, Res.string.pos_workflow_this_connection_provides_your_own_ch_9fd084_ar)
        LocalSessionWorkspaceMode.FOOD_CASH_FINANCIAL_ONLY -> posText(Res.string.pos_workflow_this_explicitly_selected_new_connect_en, Res.string.pos_workflow_this_explicitly_selected_new_connect_ar)
        LocalSessionWorkspaceMode.CUSTOMER_RECEIPTS_ONLY -> posText(Res.string.pos_workflow_this_connection_records_actual_count_en, Res.string.pos_workflow_this_connection_records_actual_count_ar)
        LocalSessionWorkspaceMode.RETAIL_ORDERS_ONLY -> posText(Res.string.pos_workflow_this_connection_provides_sku_selecti_en, Res.string.pos_workflow_this_connection_provides_sku_selecti_ar)
        LocalSessionWorkspaceMode.PAYMENT_CORRECTIONS_ONLY -> posText(Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_en, Res.string.pos_workflow_enter_payment_correction_sale_uuid_t_ar)
        else -> copy(Copy.SESSION_ACCESS_BODY)
    }
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), contentAlignment = Alignment.TopCenter) {
        PosCard(Modifier.widthIn(max = 640.dp)) {
            SectionHeading(heading)
            Notice(
                body,
                caution = true,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
            Text(copy(Copy.SESSION_ACCESS_RECOVERY), style = MaterialTheme.typography.bodyMedium, color = Muted)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { runtime.refreshLocalSession(token) },
                    enabled = !presentation.refreshingSession,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) {
                    Text(copy(Copy.RENEW_SESSION))
                }
                OutlinedButton(
                    onClick = { runtime.navigate(NavigationAction.ExitWorkspace, token) },
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.touchTarget(),
                ) { Text(copy(Copy.SIGN_OUT)) }
            }
        }
    }
}
