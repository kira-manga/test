package com.ukkera.pos.app.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ui.CardHeading
import com.ukkera.pos.app.ui.ExpandableDetailsSection
import com.ukkera.pos.app.ui.Muted
import com.ukkera.pos.app.ui.Notice
import com.ukkera.pos.app.ui.Outline
import com.ukkera.pos.app.ui.PosCard
import com.ukkera.pos.app.ui.PosPrimaryButton
import com.ukkera.pos.app.ui.ReviewField
import com.ukkera.pos.app.ui.StatusPill
import com.ukkera.pos.app.ui.touchTarget
import com.ukkera.pos.security.LocalPairedDeviceCredentialJournalAction
import com.ukkera.pos.app.resources.*
import com.ukkera.pos.app.ui.posText

/** Explicit transport/profile review only. The retained setup owner validates and owns attachment. */
@Composable
internal fun LocalSetupLanSection(
    controller: LocalSetupController,
    view: LocalSetupView,
    permissionGranted: Boolean,
    onRequestPermission: (() -> Unit)?,
) {
    if (view.locked) return
    val lan = view.lan
    val role = lan.role ?: when {
        view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.FRESH_TARGET -> LocalSetupLanRole.CLIENT
        view.freshDevicePairing?.role == LocalSetupFreshDevicePairingRole.ORIGINAL_MASTER -> LocalSetupLanRole.HOST
        lan.clientAvailable -> LocalSetupLanRole.CLIENT
        lan.hostAvailable || view.phase == LocalSetupPhase.INSTALLATION_RETAINED -> LocalSetupLanRole.HOST
        else -> null
    }
    val isClient = role == LocalSetupLanRole.CLIENT
    val available = when (role) {
        LocalSetupLanRole.CLIENT -> lan.clientAvailable
        LocalSetupLanRole.HOST -> lan.hostAvailable
        null -> false
    }
    val idle = view.work == null && view.phase != LocalSetupPhase.CLOSING && view.phase != LocalSetupPhase.CLOSED
    val mayBegin = permissionGranted && idle && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED &&
        lan.status == LocalSetupLanStatus.NOT_ATTACHED && available
    var subnets by remember(controller, role) { mutableStateOf("") }
    var interfaceName by remember(controller, role) { mutableStateOf("") }
    var localAddress by remember(controller, role) { mutableStateOf("") }
    var listenPort by remember(controller, role) { mutableStateOf("0") }
    var hostAddress by remember(controller, role) { mutableStateOf("") }
    var hostPort by remember(controller, role) { mutableStateOf("") }
    var manualEndpoint by remember(controller, role) { mutableStateOf(false) }
    var advertiseHost by remember(controller, role) { mutableStateOf(true) }
    LaunchedEffect(controller, permissionGranted, role) {
        if (permissionGranted && role != null && idle) controller.refreshLanNetworks()
    }
    var workflow by remember(controller, role) { mutableStateOf(LocalSetupLanWorkflow.AUTHENTICATION_ONLY) }
    var credentialAction by remember(controller, role) { mutableStateOf<LocalPairedDeviceCredentialJournalAction?>(null) }
    var actorIntentAction by remember(controller, role) { mutableStateOf<LocalPairedDeviceCredentialJournalAction?>(null) }
    var reviewAttempted by remember(controller, role, subnets, interfaceName, localAddress, listenPort, hostAddress, hostPort, workflow, credentialAction, actorIntentAction, manualEndpoint, advertiseHost) {
        mutableStateOf(false)
    }
    var reviewed by remember(controller, role, subnets, interfaceName, localAddress, listenPort, hostAddress, hostPort, workflow, credentialAction, actorIntentAction, manualEndpoint, advertiseHost) {
        mutableStateOf(false)
    }
    val parsedListenPort = lanPort(listenPort, 0)
    val parsedHostPort = lanPort(hostPort, 1)
    val businessWorkflow = workflow != LocalSetupLanWorkflow.AUTHENTICATION_ONLY
    val input = if (subnets.isNotEmpty() && interfaceName.isNotEmpty() && localAddress.isNotEmpty() && parsedListenPort != null)
        LocalSetupLanInput(subnets.split('\n'), interfaceName, localAddress, parsedListenPort,
            credentialAction = if (isClient) credentialAction else null,
            workflow = if (isClient) workflow else LocalSetupLanWorkflow.AUTHENTICATION_ONLY,
            actorIntentAction = if (isClient && businessWorkflow) actorIntentAction else null,
            advertiseHost = !isClient && advertiseHost) else null
    val endpoint = if (hostAddress.isNotEmpty() && parsedHostPort != null)
        LocalSetupLanEndpoint(hostAddress, parsedHostPort) else null
    val custodyComplete = !isClient || !businessWorkflow ||
        credentialAction != null && actorIntentAction != null
    val complete = input != null && (!isClient || !manualEndpoint || endpoint != null) && custodyComplete

    PosCard {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CardHeading(
                title = posText(Res.string.pos_setup_explicit_branch_lan_attachment_en, Res.string.pos_setup_explicit_branch_lan_attachment_ar),
                subtitle = when (role) {
                    LocalSetupLanRole.CLIENT -> posText(Res.string.pos_setup_client_to_the_selected_original_mast_en, Res.string.pos_setup_client_to_the_selected_original_mast_ar)
                    LocalSetupLanRole.HOST -> posText(Res.string.pos_setup_host_on_the_existing_operational_mas_en, Res.string.pos_setup_host_on_the_existing_operational_mas_ar)
                    null -> posText(Res.string.pos_setup_original_device_role_unavailable_en, Res.string.pos_setup_original_device_role_unavailable_ar)
                },
                modifier = Modifier.weight(1f),
            )
            StatusPill(
                text = lanStatusPillLabel(lan.status),
                caution = lan.status in setOf(LocalSetupLanStatus.UNAVAILABLE, LocalSetupLanStatus.UNKNOWN, LocalSetupLanStatus.CLOSED),
                info = lan.status in setOf(LocalSetupLanStatus.NOT_ATTACHED, LocalSetupLanStatus.STARTING, LocalSetupLanStatus.CONNECTING, LocalSetupLanStatus.CLOSING),
            )
        }
        if (!permissionGranted) {
            Notice(
                posText(Res.string.pos_setup_allow_local_network_access_to_host_o_en, Res.string.pos_setup_allow_local_network_access_to_host_o_ar),
                caution = true, code = "POS-SET-032", screen = "setup.lan.section")
            if (onRequestPermission != null) {
                OutlinedButton(
                    onClick = onRequestPermission,
                    enabled = idle,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) {
                    Text(posText(Res.string.pos_setup_allow_local_network_access_ea8d65_en, Res.string.pos_setup_allow_local_network_access_ea8d65_ar))
                }
            }
        }
        Notice(
            lanStatusText(lan.status),
            caution = lan.status in setOf(LocalSetupLanStatus.UNAVAILABLE, LocalSetupLanStatus.UNKNOWN),
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }, code = "POS-SET-031", screen = "setup.lan.section")
        lan.endpoint?.let { observed ->
            ReviewField(
                if (isClient) posText(Res.string.pos_setup_retained_selected_host_address_en, Res.string.pos_setup_retained_selected_host_address_ar)
                else posText(Res.string.pos_setup_observed_listener_address_en, Res.string.pos_setup_observed_listener_address_ar),
                observed.address,
            )
            ReviewField(
                if (isClient) posText(Res.string.pos_setup_retained_selected_host_port_en, Res.string.pos_setup_retained_selected_host_port_ar)
                else posText(Res.string.pos_setup_observed_assigned_listener_port_en, Res.string.pos_setup_observed_assigned_listener_port_ar),
                observed.port.toString(),
            )
        }
        if (lan.authenticationAvailable) {
            Notice(
                posText(Res.string.pos_setup_employee_authentication_is_attached_en, Res.string.pos_setup_employee_authentication_is_attached_ar),
            )
        }
        if (lan.status == LocalSetupLanStatus.NOT_ATTACHED && !available) {
            Notice(
                when (role) {
                    LocalSetupLanRole.CLIENT -> posText(Res.string.pos_setup_client_attachment_requires_this_exac_en, Res.string.pos_setup_client_attachment_requires_this_exac_ar)
                    LocalSetupLanRole.HOST -> posText(Res.string.pos_setup_this_freshly_installed_master_must_c_en, Res.string.pos_setup_this_freshly_installed_master_must_c_ar)
                    null -> posText(Res.string.pos_setup_read_this_device_s_retained_original_en, Res.string.pos_setup_read_this_device_s_retained_original_ar)
                },
                info = true)
            if (role == LocalSetupLanRole.HOST && view.phase == LocalSetupPhase.INSTALLATION_RETAINED) {
                PosPrimaryButton(
                    text = posText(Res.string.pos_setup_verify_activate_master_for_lan_hosti_en, Res.string.pos_setup_verify_activate_master_for_lan_hosti_ar),
                    onClick = controller::reopenOperationalMasterForLanHost,
                    enabled = idle && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (lan.status == LocalSetupLanStatus.NOT_ATTACHED && available) {
            HorizontalDivider(color = Outline)
            Text(
                posText(Res.string.pos_setup_choose_a_local_network_observed_on_t_en, Res.string.pos_setup_choose_a_local_network_observed_on_t_ar),
                style = MaterialTheme.typography.bodySmall,
                color = Muted,
            )
            OutlinedButton(
                onClick = controller::refreshLanNetworks,
                enabled = mayBegin,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_find_local_networks_en, Res.string.pos_setup_find_local_networks_ar))
            }
            for (network in lan.networks) {
                OutlinedButton(
                    onClick = {
                        interfaceName = network.interfaceName
                        localAddress = network.localAddress
                        subnets = network.subnet
                        if (listenPort.isEmpty()) listenPort = "0"
                    },
                    enabled = mayBegin,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) {
                    Text(network.interfaceName + " · " + network.localAddress + " · " + network.subnet)
                }
            }
            if (!isClient) {
                OutlinedButton(
                    onClick = { advertiseHost = !advertiseHost },
                    enabled = mayBegin,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) {
                    Text(
                        (if (advertiseHost) "✓ " else "") + posText(Res.string.pos_setup_allow_clients_to_discover_this_maste_en, Res.string.pos_setup_allow_clients_to_discover_this_maste_ar),
                    )
                }
            }
            if (isClient) {
                OutlinedButton(
                    onClick = { manualEndpoint = !manualEndpoint },
                    enabled = mayBegin,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) {
                    Text(
                        if (manualEndpoint) posText(Res.string.pos_setup_use_automatic_master_discovery_en, Res.string.pos_setup_use_automatic_master_discovery_ar)
                        else posText(Res.string.pos_setup_use_a_numeric_master_address_instead_en, Res.string.pos_setup_use_a_numeric_master_address_instead_ar),
                    )
                }
            }
            OutlinedTextField(
                value = subnets,
                onValueChange = { subnets = it },
                enabled = mayBegin,
                minLines = 2,
                maxLines = 6,
                shape = RoundedCornerShape(12.dp),
                label = { Text(posText(Res.string.pos_setup_approved_private_cidrs_one_exact_cid_en, Res.string.pos_setup_approved_private_cidrs_one_exact_cid_ar)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            LanTextInput(interfaceName, { interfaceName = it }, posText(Res.string.pos_setup_exact_physical_interface_name_en, Res.string.pos_setup_exact_physical_interface_name_ar), mayBegin)
            LanTextInput(localAddress, { localAddress = it }, posText(Res.string.pos_setup_numeric_private_local_address_en, Res.string.pos_setup_numeric_private_local_address_ar), mayBegin)
            LanPortInput(
                listenPort,
                { listenPort = it },
                posText(Res.string.pos_setup_local_listener_port_0_65535_en, Res.string.pos_setup_local_listener_port_0_65535_ar),
                mayBegin,
                invalid = (listenPort.isNotEmpty() || reviewAttempted) && parsedListenPort == null,
                hint = posText(Res.string.pos_setup_enter_ascii_digits_only_0_65535_expl_en, Res.string.pos_setup_enter_ascii_digits_only_0_65535_expl_ar),
            )
            if (isClient && manualEndpoint) {
                Text(
                    posText(Res.string.pos_setup_enter_the_selected_original_master_s_en, Res.string.pos_setup_enter_the_selected_original_master_s_ar),
                    style = MaterialTheme.typography.bodySmall,
                    color = Muted,
                )
                LanTextInput(hostAddress, { hostAddress = it }, posText(Res.string.pos_setup_selected_host_numeric_address_en, Res.string.pos_setup_selected_host_numeric_address_ar), mayBegin)
                LanPortInput(
                    hostPort,
                    { hostPort = it },
                    posText(Res.string.pos_setup_selected_host_port_1_65535_en, Res.string.pos_setup_selected_host_port_1_65535_ar),
                    mayBegin,
                    invalid = (hostPort.isNotEmpty() || reviewAttempted) && parsedHostPort == null,
                    hint = posText(Res.string.pos_setup_enter_ascii_digits_only_1_65535_the_en, Res.string.pos_setup_enter_ascii_digits_only_1_65535_the_ar),
                )
            }
            if (isClient) {
                HorizontalDivider(color = Outline)
                CardHeading(posText(Res.string.pos_setup_explicit_client_workflow_en, Res.string.pos_setup_explicit_client_workflow_ar))
                for (choice in LocalSetupLanWorkflow.entries) {
                    OutlinedButton(
                        onClick = { workflow = choice },
                        enabled = mayBegin,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().touchTarget(),
                    ) {
                        Text((if (workflow == choice) "✓ " else "") + lanWorkflowText(choice))
                    }
                }
                Notice(
                    when (workflow) {
                        LocalSetupLanWorkflow.LAN_BUSINESS -> posText(Res.string.pos_setup_branch_business_access_uses_the_auth_en, Res.string.pos_setup_branch_business_access_uses_the_auth_ar)
                        LocalSetupLanWorkflow.INVOICE_CAPTURE -> posText(Res.string.pos_setup_supplier_invoice_capture_only_retain_en, Res.string.pos_setup_supplier_invoice_capture_only_retain_ar)
                        LocalSetupLanWorkflow.INVOICE_MATCHING -> posText(Res.string.pos_setup_captured_invoice_matching_only_selec_en, Res.string.pos_setup_captured_invoice_matching_only_selec_ar)
                        LocalSetupLanWorkflow.FOOD_TABLE_ASSIGNMENTS -> posText(Res.string.pos_setup_table_assignment_read_your_own_check_en, Res.string.pos_setup_table_assignment_read_your_own_check_ar)
                        LocalSetupLanWorkflow.FOOD_CASH_FINANCIAL -> posText(Res.string.pos_setup_food_cash_financial_and_original_rec_en, Res.string.pos_setup_food_cash_financial_and_original_rec_ar)
                        LocalSetupLanWorkflow.FOOD_CHECKS -> posText(Res.string.pos_setup_food_checks_browse_your_own_checks_o_en, Res.string.pos_setup_food_checks_browse_your_own_checks_o_ar)
                        LocalSetupLanWorkflow.CUSTOMER_RECEIPTS -> posText(Res.string.pos_setup_counter_goods_receipt_enter_customer_en, Res.string.pos_setup_counter_goods_receipt_enter_customer_ar)
                        LocalSetupLanWorkflow.PAYMENT_CORRECTIONS -> posText(Res.string.pos_setup_historical_payment_corrections_enter_en, Res.string.pos_setup_historical_payment_corrections_enter_ar)
                        LocalSetupLanWorkflow.RETAIL_ORDERS -> posText(Res.string.pos_setup_retail_orders_browse_skus_create_or_en, Res.string.pos_setup_retail_orders_browse_skus_create_or_ar)
                        LocalSetupLanWorkflow.KITCHEN -> posText(Res.string.pos_setup_kitchen_stations_view_your_permitted_en, Res.string.pos_setup_kitchen_stations_view_your_permitted_ar)
                        LocalSetupLanWorkflow.SUPPLIERS -> posText(Res.string.pos_setup_suppliers_only_bounded_browse_detail_en, Res.string.pos_setup_suppliers_only_bounded_browse_detail_ar)
                        LocalSetupLanWorkflow.WAREHOUSES -> posText(Res.string.pos_setup_warehouses_only_browse_details_creat_en, Res.string.pos_setup_warehouses_only_browse_details_creat_ar)
                        LocalSetupLanWorkflow.REPORTS -> posText(Res.string.pos_setup_reports_only_browse_existing_current_en, Res.string.pos_setup_reports_only_browse_existing_current_ar)
                        LocalSetupLanWorkflow.STOCK_TRANSFERS -> posText(Res.string.pos_setup_stock_transfers_select_a_current_sto_en, Res.string.pos_setup_stock_transfers_select_a_current_sto_ar)
                        LocalSetupLanWorkflow.AUTHENTICATION_ONLY -> posText(Res.string.pos_setup_authentication_only_does_not_enable_en, Res.string.pos_setup_authentication_only_does_not_enable_ar)
                    },
                )
                HorizontalDivider(color = Outline)
                CardHeading(posText(Res.string.pos_setup_device_credential_custody_before_cli_en, Res.string.pos_setup_device_credential_custody_before_cli_ar))
                val choices = listOf<LocalPairedDeviceCredentialJournalAction?>(null) + LocalPairedDeviceCredentialJournalAction.entries
                for (choice in choices) {
                    OutlinedButton(
                        onClick = { credentialAction = choice },
                        enabled = mayBegin,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().touchTarget(),
                    ) {
                        Text((if (credentialAction == choice) "✓ " else "") + credentialActionText(choice))
                    }
                }
                if (businessWorkflow) {
                    HorizontalDivider(color = Outline)
                    CardHeading(posText(Res.string.pos_setup_employee_original_intent_disposition_en, Res.string.pos_setup_employee_original_intent_disposition_ar))
                    for (choice in LocalPairedDeviceCredentialJournalAction.entries) {
                        OutlinedButton(
                            onClick = { actorIntentAction = choice },
                            enabled = mayBegin,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().touchTarget(),
                        ) {
                            Text((if (actorIntentAction == choice) "✓ " else "") + actorIntentActionText(choice))
                        }
                    }
                }
            }
            if (reviewAttempted && !complete) {
                Notice(
                    if (!custodyComplete) posText(Res.string.pos_setup_select_both_device_and_employee_cust_en, Res.string.pos_setup_select_both_device_and_employee_cust_ar) else posText(Res.string.pos_setup_enter_every_required_lan_value_and_a_en, Res.string.pos_setup_enter_every_required_lan_value_and_a_ar),
                    caution = true,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive }, code = "POS-SET-029", screen = "setup.lan.section")
            }
            OutlinedButton(
                onClick = { reviewAttempted = true; reviewed = complete },
                enabled = mayBegin,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_review_these_exact_lan_inputs_en, Res.string.pos_setup_review_these_exact_lan_inputs_ar))
            }
            if (reviewed && complete) {
                HorizontalDivider(color = Outline)
                CardHeading(posText(Res.string.pos_setup_review_the_exact_transport_selection_en, Res.string.pos_setup_review_the_exact_transport_selection_ar))
                ReviewField(posText(Res.string.pos_setup_approved_cidrs_en, Res.string.pos_setup_approved_cidrs_ar), subnets)
                ReviewField(posText(Res.string.pos_setup_physical_interface_en, Res.string.pos_setup_physical_interface_ar), interfaceName)
                ReviewField(posText(Res.string.pos_setup_numeric_local_address_en, Res.string.pos_setup_numeric_local_address_ar), localAddress)
                ReviewField(posText(Res.string.pos_setup_requested_listener_port_en, Res.string.pos_setup_requested_listener_port_ar), listenPort)
                if (isClient) {
                    if (manualEndpoint) {
                        ReviewField(posText(Res.string.pos_setup_selected_host_numeric_address_en, Res.string.pos_setup_selected_host_numeric_address_ar), hostAddress)
                        ReviewField(posText(Res.string.pos_setup_selected_host_port_en, Res.string.pos_setup_selected_host_port_ar), hostPort)
                    } else {
                        Notice(
                            posText(Res.string.pos_setup_discover_nearby_masters_then_explici_en, Res.string.pos_setup_discover_nearby_masters_then_explici_ar),
                        )
                    }
                    ReviewField(posText(Res.string.pos_setup_requested_workflow_en, Res.string.pos_setup_requested_workflow_ar), lanWorkflowText(workflow), code = false)
                    ReviewField(
                        posText(Res.string.pos_setup_device_credential_disposition_en, Res.string.pos_setup_device_credential_disposition_ar),
                        credentialActionText(credentialAction),
                        code = false,
                    )
                    if (businessWorkflow) {
                        ReviewField(
                            posText(Res.string.pos_setup_employee_original_intent_disposition_en, Res.string.pos_setup_employee_original_intent_disposition_ar),
                            actorIntentActionText(actorIntentAction),
                            code = false,
                        )
                    }
                }
                PosPrimaryButton(
                    text = if (isClient && !manualEndpoint) posText(Res.string.pos_setup_discover_the_approved_master_en, Res.string.pos_setup_discover_the_approved_master_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.SUPPLIERS)
                            posText(Res.string.pos_setup_connect_with_this_supplier_only_sele_en, Res.string.pos_setup_connect_with_this_supplier_only_sele_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.WAREHOUSES)
                            posText(Res.string.pos_setup_connect_with_this_warehouse_only_sel_en, Res.string.pos_setup_connect_with_this_warehouse_only_sel_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.REPORTS)
                            posText(Res.string.pos_setup_connect_with_this_reports_only_selec_en, Res.string.pos_setup_connect_with_this_reports_only_selec_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.STOCK_TRANSFERS)
                            posText(Res.string.pos_setup_connect_with_this_stock_transfer_sel_en, Res.string.pos_setup_connect_with_this_stock_transfer_sel_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.KITCHEN)
                            posText(Res.string.pos_setup_connect_with_this_kitchen_station_se_en, Res.string.pos_setup_connect_with_this_kitchen_station_se_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.RETAIL_ORDERS)
                            posText(Res.string.pos_setup_connect_with_this_retail_order_selec_en, Res.string.pos_setup_connect_with_this_retail_order_selec_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.PAYMENT_CORRECTIONS)
                            posText(Res.string.pos_setup_connect_with_this_historical_payment_en, Res.string.pos_setup_connect_with_this_historical_payment_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.CUSTOMER_RECEIPTS)
                            posText(Res.string.pos_setup_connect_with_this_counter_goods_rece_en, Res.string.pos_setup_connect_with_this_counter_goods_rece_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.FOOD_CHECKS)
                            posText(Res.string.pos_setup_connect_with_this_food_check_selecti_en, Res.string.pos_setup_connect_with_this_food_check_selecti_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.FOOD_CASH_FINANCIAL)
                            posText(Res.string.pos_setup_connect_with_this_food_cash_financia_en, Res.string.pos_setup_connect_with_this_food_cash_financia_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.FOOD_TABLE_ASSIGNMENTS)
                            posText(Res.string.pos_setup_connect_with_this_table_assignment_s_en, Res.string.pos_setup_connect_with_this_table_assignment_s_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.INVOICE_CAPTURE)
                            posText(Res.string.pos_setup_connect_with_this_invoice_capture_on_en, Res.string.pos_setup_connect_with_this_invoice_capture_on_ar)
                        else if (isClient && workflow == LocalSetupLanWorkflow.INVOICE_MATCHING)
                            posText(Res.string.pos_setup_connect_with_this_invoice_matching_o_en, Res.string.pos_setup_connect_with_this_invoice_matching_o_ar)
                        else if (isClient && credentialAction != null) posText(Res.string.pos_setup_connect_and_enable_employee_sign_in_en, Res.string.pos_setup_connect_and_enable_employee_sign_in_ar)
                        else if (isClient) posText(Res.string.pos_setup_connect_to_this_selected_original_ma_en, Res.string.pos_setup_connect_to_this_selected_original_ma_ar)
                        else posText(Res.string.pos_setup_start_lan_host_on_this_existing_mast_en, Res.string.pos_setup_start_lan_host_on_this_existing_mast_ar),
                    onClick = {
                        val exactInput = input
                        if (exactInput != null) {
                            if (isClient && !manualEndpoint) controller.startLanDiscovery(exactInput)
                            else if (isClient) {
                                val exactEndpoint = endpoint
                                if (exactEndpoint != null) controller.connectLanClient(exactInput, exactEndpoint)
                            } else controller.startLanHost(exactInput)
                        }
                    },
                    enabled = mayBegin,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        if (lan.discoveryActive) {
            HorizontalDivider(color = Outline)
            Notice(
                posText(Res.string.pos_setup_nearby_names_and_fingerprints_are_un_en, Res.string.pos_setup_nearby_names_and_fingerprints_are_un_ar),
            )
            if (lan.discoveredMasters.isEmpty()) Text(posText(Res.string.pos_setup_looking_for_masters_on_the_selected_en, Res.string.pos_setup_looking_for_masters_on_the_selected_ar))
            for (candidate in lan.discoveredMasters) {
                ReviewField(posText(Res.string.pos_setup_discovered_name_en, Res.string.pos_setup_discovered_name_ar), candidate.displayName, code = false)
                ReviewField(posText(Res.string.pos_setup_untrusted_advertised_fingerprint_en, Res.string.pos_setup_untrusted_advertised_fingerprint_ar), candidate.fingerprint)
                if (candidate.matchesOriginalMaster) {
                    PosPrimaryButton(
                        text = posText(Res.string.pos_setup_connect_to_the_approved_original_mas_en, Res.string.pos_setup_connect_to_the_approved_original_mas_ar),
                        onClick = { controller.connectDiscoveredLanClient(candidate.candidateId) },
                        enabled = idle && permissionGranted,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(posText(Res.string.pos_setup_does_not_match_this_device_s_approve_en, Res.string.pos_setup_does_not_match_this_device_s_approve_ar))
                }
            }
            LanTextInput(hostAddress, { hostAddress = it }, posText(Res.string.pos_setup_optional_numeric_host_address_en, Res.string.pos_setup_optional_numeric_host_address_ar), idle)
            LanPortInput(
                hostPort,
                { hostPort = it },
                posText(Res.string.pos_setup_host_port_1_65535_en, Res.string.pos_setup_host_port_1_65535_ar),
                idle,
                invalid = hostPort.isNotEmpty() && parsedHostPort == null,
                hint = posText(Res.string.pos_setup_use_the_master_s_displayed_numeric_e_en, Res.string.pos_setup_use_the_master_s_displayed_numeric_e_ar),
            )
            OutlinedButton(
                onClick = {
                    controller.connectLanClient(input ?: return@OutlinedButton, endpoint ?: return@OutlinedButton)
                },
                enabled = idle && permissionGranted && input != null && endpoint != null && custodyComplete,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_connect_using_this_numeric_fallback_en, Res.string.pos_setup_connect_using_this_numeric_fallback_ar))
            }
        }
        if (lan.role == LocalSetupLanRole.CLIENT && lan.networkReselectionRequired && lan.status == LocalSetupLanStatus.UNAVAILABLE) {
            HorizontalDivider(color = Outline)
            Notice(
                posText(Res.string.pos_setup_the_previous_lan_client_transport_is_en, Res.string.pos_setup_the_previous_lan_client_transport_is_ar),
                caution = true, code = "POS-SET-028", screen = "setup.lan.section")
            val mayReselect = permissionGranted && idle && view.problem != LocalSetupProblem.CLOSE_UNCONFIRMED
            OutlinedButton(
                onClick = controller::refreshLanNetworks,
                enabled = mayReselect,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_refresh_available_local_networks_en, Res.string.pos_setup_refresh_available_local_networks_ar))
            }
            for (network in lan.networks) {
                OutlinedButton(
                    onClick = {
                        interfaceName = network.interfaceName
                        localAddress = network.localAddress
                        subnets = network.subnet
                        if (listenPort.isEmpty()) listenPort = "0"
                    },
                    enabled = mayReselect,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) {
                    Text(network.interfaceName + " · " + network.localAddress + " · " + network.subnet)
                }
            }
            OutlinedTextField(
                value = subnets,
                onValueChange = { subnets = it },
                enabled = mayReselect,
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(12.dp),
                label = { Text(posText(Res.string.pos_setup_approved_private_cidrs_one_exact_cid_en, Res.string.pos_setup_approved_private_cidrs_one_exact_cid_ar)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                modifier = Modifier.fillMaxWidth(),
            )
            LanTextInput(interfaceName, { interfaceName = it }, posText(Res.string.pos_setup_exact_physical_interface_name_en, Res.string.pos_setup_exact_physical_interface_name_ar), mayReselect)
            LanTextInput(localAddress, { localAddress = it }, posText(Res.string.pos_setup_numeric_private_local_address_en, Res.string.pos_setup_numeric_private_local_address_ar), mayReselect)
            val parsedReselectPort = lanPort(listenPort.ifEmpty { "0" }, 0)
            val reselectSubnets = subnets.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
            val canConfirmReselect = mayReselect && reselectSubnets.isNotEmpty() &&
                interfaceName.trim().isNotEmpty() && localAddress.trim().isNotEmpty() && parsedReselectPort != null
            PosPrimaryButton(
                text = posText(Res.string.pos_setup_reconnect_using_this_newly_selected_en, Res.string.pos_setup_reconnect_using_this_newly_selected_ar),
                onClick = {
                    val port = parsedReselectPort
                    if (port != null) {
                        controller.recoverLanClientWithNetwork(
                            LocalSetupLanInput(
                                allowedSubnets = reselectSubnets,
                                interfaceName = interfaceName.trim(),
                                localAddress = localAddress.trim(),
                                listenPort = port,
                            ),
                        )
                    }
                },
                enabled = canConfirmReselect,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (lan.status != LocalSetupLanStatus.NOT_ATTACHED) {
            HorizontalDivider(color = Outline)
            if (lan.role == LocalSetupLanRole.CLIENT && !lan.networkReselectionRequired) {
                OutlinedButton(
                    onClick = controller::recoverLanClient,
                    enabled = idle && permissionGranted && lan.status in setOf(LocalSetupLanStatus.CONNECTED, LocalSetupLanStatus.UNAVAILABLE),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().touchTarget(),
                ) {
                    Text(posText(Res.string.pos_setup_reconnect_to_this_approved_master_en, Res.string.pos_setup_reconnect_to_this_approved_master_ar))
                }
                if (lan.status in setOf(LocalSetupLanStatus.CONNECTED, LocalSetupLanStatus.UNAVAILABLE)) {
                    var updateHostAddress by remember(controller, lan.endpoint?.address) {
                        mutableStateOf(lan.endpoint?.address.orEmpty())
                    }
                    var updateHostPort by remember(controller, lan.endpoint?.port) {
                        mutableStateOf(lan.endpoint?.port?.toString().orEmpty())
                    }
                    val parsedUpdatePort = lanPort(updateHostPort, 1)
                    ExpandableDetailsSection(
                        title = posText(Res.string.pos_setup_use_a_numeric_master_address_instead_en, Res.string.pos_setup_use_a_numeric_master_address_instead_ar),
                        initiallyExpanded = lan.status == LocalSetupLanStatus.UNAVAILABLE,
                    ) {
                        LanTextInput(
                            updateHostAddress,
                            { updateHostAddress = it },
                            posText(Res.string.pos_setup_selected_host_numeric_address_en, Res.string.pos_setup_selected_host_numeric_address_ar),
                            idle && permissionGranted,
                        )
                        LanPortInput(
                            updateHostPort,
                            { updateHostPort = it },
                            posText(Res.string.pos_setup_selected_host_port_1_65535_en, Res.string.pos_setup_selected_host_port_1_65535_ar),
                            idle && permissionGranted,
                            invalid = updateHostPort.isNotEmpty() && parsedUpdatePort == null,
                            hint = posText(Res.string.pos_setup_enter_ascii_digits_only_1_65535_the_en, Res.string.pos_setup_enter_ascii_digits_only_1_65535_the_ar),
                        )
                        PosPrimaryButton(
                            text = posText(Res.string.pos_setup_reconnect_to_this_approved_master_en, Res.string.pos_setup_reconnect_to_this_approved_master_ar),
                            onClick = {
                                val port = parsedUpdatePort
                                val addr = updateHostAddress.trim()
                                if (port != null && addr.isNotEmpty()) {
                                    controller.recoverLanClientWithEndpoint(LocalSetupLanEndpoint(addr, port))
                                }
                            },
                            enabled = idle && permissionGranted && updateHostAddress.trim().isNotEmpty() && parsedUpdatePort != null,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            OutlinedButton(
                onClick = controller::refreshLanAttachment,
                enabled = idle && (lan.status == LocalSetupLanStatus.LISTENING || lan.status == LocalSetupLanStatus.CONNECTED),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_refresh_this_same_lan_attachment_en, Res.string.pos_setup_refresh_this_same_lan_attachment_ar))
            }
            OutlinedButton(
                onClick = controller::closeLanAttachment,
                enabled = idle && lan.status != LocalSetupLanStatus.CLOSING && lan.status != LocalSetupLanStatus.CLOSED,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().touchTarget(),
            ) {
                Text(posText(Res.string.pos_setup_close_only_this_lan_attachment_en, Res.string.pos_setup_close_only_this_lan_attachment_ar))
            }
        }
        ExpandableDetailsSection(
            title = posText(Res.string.pos_setup_lan_transport_recovery_notes_en, Res.string.pos_setup_lan_transport_recovery_notes_ar),
        ) {
            Notice(
                posText(Res.string.pos_setup_lan_transport_does_not_sign_in_an_em_en, Res.string.pos_setup_lan_transport_does_not_sign_in_an_em_ar),
            )
            Notice(
                posText(Res.string.pos_setup_initialization_is_only_for_a_pristin_en, Res.string.pos_setup_initialization_is_only_for_a_pristin_ar),
            )
            Notice(
                posText(Res.string.pos_setup_reconnect_retains_this_device_s_keys_en, Res.string.pos_setup_reconnect_retains_this_device_s_keys_ar),
            )
        }
    }
}

@Composable
private fun lanStatusPillLabel(status: LocalSetupLanStatus): String = when (status) {
    LocalSetupLanStatus.NOT_ATTACHED -> posText(Res.string.pos_setup_not_attached_en, Res.string.pos_setup_not_attached_ar)
    LocalSetupLanStatus.STARTING -> posText(Res.string.pos_setup_starting_en, Res.string.pos_setup_starting_ar)
    LocalSetupLanStatus.CONNECTING -> posText(Res.string.pos_setup_connecting_en, Res.string.pos_setup_connecting_ar)
    LocalSetupLanStatus.LISTENING -> posText(Res.string.pos_setup_listening_en, Res.string.pos_setup_listening_ar)
    LocalSetupLanStatus.CONNECTED -> posText(Res.string.pos_setup_connected_8049f3_en, Res.string.pos_setup_connected_8049f3_ar)
    LocalSetupLanStatus.CLOSING -> posText(Res.string.pos_setup_closing_en, Res.string.pos_setup_closing_ar)
    LocalSetupLanStatus.CLOSED -> posText(Res.string.pos_setup_closed_en, Res.string.pos_setup_closed_ar)
    LocalSetupLanStatus.UNAVAILABLE -> posText(Res.string.pos_setup_unavailable_en, Res.string.pos_setup_unavailable_ar)
    LocalSetupLanStatus.UNKNOWN -> posText(Res.string.pos_setup_uncertain_en, Res.string.pos_setup_uncertain_ar)
}

@Composable
private fun LanTextInput(value: String, change: (String) -> Unit, label: String, enabled: Boolean) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        shape = RoundedCornerShape(12.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun LanPortInput(value: String, change: (String) -> Unit, label: String, enabled: Boolean, invalid: Boolean, hint: String) {
    OutlinedTextField(
        value = value,
        onValueChange = change,
        label = { Text(label) },
        enabled = enabled,
        singleLine = true,
        isError = invalid,
        shape = RoundedCornerShape(12.dp),
        supportingText = { Text(if (invalid) posText(Res.string.pos_setup_invalid_numeric_port_en, Res.string.pos_setup_invalid_numeric_port_ar) + hint else hint) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Presentation conversion only; network policy validation belongs to the retained owner. */
private fun lanPort(value: String, minimum: Int): Int? {
    if (value.isEmpty() || value.any { it !in '0'..'9' }) return null
    return value.toIntOrNull()?.takeIf { it in minimum..65535 }
}

@Composable
private fun lanStatusText(status: LocalSetupLanStatus): String = when (status) {
    LocalSetupLanStatus.NOT_ATTACHED -> posText(Res.string.pos_setup_no_lan_attachment_has_been_started_en, Res.string.pos_setup_no_lan_attachment_has_been_started_ar)
    LocalSetupLanStatus.STARTING -> posText(Res.string.pos_setup_starting_the_lan_host_listening_is_n_en, Res.string.pos_setup_starting_the_lan_host_listening_is_n_ar)
    LocalSetupLanStatus.CONNECTING -> posText(Res.string.pos_setup_connecting_the_selected_lan_client_c_en, Res.string.pos_setup_connecting_the_selected_lan_client_c_ar)
    LocalSetupLanStatus.LISTENING -> posText(Res.string.pos_setup_the_lan_host_is_confirmed_listening_en, Res.string.pos_setup_the_lan_host_is_confirmed_listening_ar)
    LocalSetupLanStatus.CONNECTED -> posText(Res.string.pos_setup_the_lan_client_is_confirmed_connecte_en, Res.string.pos_setup_the_lan_client_is_confirmed_connecte_ar)
    LocalSetupLanStatus.CLOSING -> posText(Res.string.pos_setup_waiting_for_actual_lan_attachment_cl_en, Res.string.pos_setup_waiting_for_actual_lan_attachment_cl_ar)
    LocalSetupLanStatus.CLOSED -> posText(Res.string.pos_setup_this_lan_attachment_is_closed_its_li_en, Res.string.pos_setup_this_lan_attachment_is_closed_its_li_ar)
    LocalSetupLanStatus.UNAVAILABLE -> posText(Res.string.pos_setup_this_lan_attachment_is_unavailable_a_en, Res.string.pos_setup_this_lan_attachment_is_unavailable_a_ar)
    LocalSetupLanStatus.UNKNOWN -> posText(Res.string.pos_setup_lan_state_or_cleanup_is_unconfirmed_en, Res.string.pos_setup_lan_state_or_cleanup_is_unconfirmed_ar)
}

@Composable
private fun lanWorkflowText(workflow: LocalSetupLanWorkflow): String = when (workflow) {
    LocalSetupLanWorkflow.LAN_BUSINESS -> posText(Res.string.pos_setup_branch_business_operations_en, Res.string.pos_setup_branch_business_operations_ar)
    LocalSetupLanWorkflow.AUTHENTICATION_ONLY -> posText(Res.string.pos_setup_authentication_only_no_business_work_en, Res.string.pos_setup_authentication_only_no_business_work_ar)
    LocalSetupLanWorkflow.SUPPLIERS -> posText(Res.string.pos_setup_suppliers_only_original_operations_a_en, Res.string.pos_setup_suppliers_only_original_operations_a_ar)
    LocalSetupLanWorkflow.WAREHOUSES -> posText(Res.string.pos_setup_warehouses_only_original_operations_en, Res.string.pos_setup_warehouses_only_original_operations_ar)
    LocalSetupLanWorkflow.REPORTS -> posText(Res.string.pos_setup_current_document_reports_and_local_c_en, Res.string.pos_setup_current_document_reports_and_local_c_ar)
    LocalSetupLanWorkflow.STOCK_TRANSFERS -> posText(Res.string.pos_setup_same_branch_stock_transfers_and_orig_en, Res.string.pos_setup_same_branch_stock_transfers_and_orig_ar)
    LocalSetupLanWorkflow.KITCHEN -> posText(Res.string.pos_setup_kitchen_station_board_start_ready_an_en, Res.string.pos_setup_kitchen_station_board_start_ready_an_ar)
    LocalSetupLanWorkflow.RETAIL_ORDERS -> posText(Res.string.pos_setup_own_unlocked_retail_orders_and_origi_en, Res.string.pos_setup_own_unlocked_retail_orders_and_origi_ar)
    LocalSetupLanWorkflow.PAYMENT_CORRECTIONS -> posText(Res.string.pos_setup_historical_payment_classification_an_en, Res.string.pos_setup_historical_payment_classification_an_ar)
    LocalSetupLanWorkflow.CUSTOMER_RECEIPTS -> posText(Res.string.pos_setup_actual_counter_goods_receipt_and_ori_en, Res.string.pos_setup_actual_counter_goods_receipt_and_ori_ar)
    LocalSetupLanWorkflow.FOOD_CASH_FINANCIAL -> posText(Res.string.pos_setup_food_cash_financial_and_original_rec_aeafe9_en, Res.string.pos_setup_food_cash_financial_and_original_rec_aeafe9_ar)
    LocalSetupLanWorkflow.FOOD_CHECKS -> posText(Res.string.pos_setup_own_unpaid_food_checks_quoted_add_an_en, Res.string.pos_setup_own_unpaid_food_checks_quoted_add_an_ar)
    LocalSetupLanWorkflow.FOOD_TABLE_ASSIGNMENTS -> posText(Res.string.pos_setup_own_check_table_assignment_movement_en, Res.string.pos_setup_own_check_table_assignment_movement_ar)
    LocalSetupLanWorkflow.INVOICE_CAPTURE -> posText(Res.string.pos_setup_supplier_invoice_capture_only_unmatc_en, Res.string.pos_setup_supplier_invoice_capture_only_unmatc_ar)
    LocalSetupLanWorkflow.INVOICE_MATCHING -> posText(Res.string.pos_setup_captured_invoice_matching_and_payabl_en, Res.string.pos_setup_captured_invoice_matching_and_payabl_ar)
}

@Composable
private fun credentialActionText(action: LocalPairedDeviceCredentialJournalAction?): String = when (action) {
    null -> posText(Res.string.pos_setup_transport_only_do_not_prepare_authen_en, Res.string.pos_setup_transport_only_do_not_prepare_authen_ar)
    LocalPairedDeviceCredentialJournalAction.ENROLL -> posText(Res.string.pos_setup_initialize_this_new_device_s_credent_en, Res.string.pos_setup_initialize_this_new_device_s_credent_ar)
    LocalPairedDeviceCredentialJournalAction.REOPEN -> posText(Res.string.pos_setup_reopen_this_device_s_existing_creden_en, Res.string.pos_setup_reopen_this_device_s_existing_creden_ar)
    LocalPairedDeviceCredentialJournalAction.RECOVER -> posText(Res.string.pos_setup_recover_this_device_s_original_pendi_en, Res.string.pos_setup_recover_this_device_s_original_pendi_ar)
}

@Composable
private fun actorIntentActionText(action: LocalPairedDeviceCredentialJournalAction?): String = when (action) {
    null -> posText(Res.string.pos_setup_no_employee_custody_action_selected_en, Res.string.pos_setup_no_employee_custody_action_selected_ar)
    LocalPairedDeviceCredentialJournalAction.ENROLL -> posText(Res.string.pos_setup_enroll_an_employee_without_an_origin_en, Res.string.pos_setup_enroll_an_employee_without_an_origin_ar)
    LocalPairedDeviceCredentialJournalAction.REOPEN -> posText(Res.string.pos_setup_reopen_this_employee_s_existing_orig_en, Res.string.pos_setup_reopen_this_employee_s_existing_orig_ar)
    LocalPairedDeviceCredentialJournalAction.RECOVER -> posText(Res.string.pos_setup_recover_this_employee_s_original_pen_en, Res.string.pos_setup_recover_this_employee_s_original_pen_ar)
}
