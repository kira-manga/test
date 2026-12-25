package com.ukkera.pos.rpc

import com.ukkera.pos.database.LocalMasterChangesBatchRpcProtocolV1
import com.ukkera.pos.database.LocalMasterChangesRpcProtocolV1
import com.ukkera.pos.database.LocalMasterClientRpcErrorV1
import com.ukkera.pos.database.LocalMasterClientRpcProtocolV1
import com.ukkera.pos.database.LocalMasterCustomerReceiptRpcProtocolV1
import com.ukkera.pos.database.LocalMasterFoodCashFinancialRpcProtocolV1
import com.ukkera.pos.database.LocalMasterFoodCheckRpcProtocolV1
import com.ukkera.pos.database.LocalMasterFoodTableAssignmentRpcProtocolV1
import com.ukkera.pos.database.LocalMasterInvoiceCaptureRpcProtocolV1
import com.ukkera.pos.database.LocalMasterInvoiceMatchingRpcProtocolV1
import com.ukkera.pos.database.LocalMasterKitchenRpcProtocolV1
import com.ukkera.pos.database.LocalMasterLanBusinessRpcProtocolV1
import com.ukkera.pos.database.LocalMasterPaymentCorrectionRpcProtocolV1
import com.ukkera.pos.database.LocalMasterReportRpcProtocolV1
import com.ukkera.pos.database.LocalMasterRetailOrderRpcProtocolV1
import com.ukkera.pos.database.LocalMasterRpcBusinessAccess
import com.ukkera.pos.database.LocalMasterRpcExecuteRequestV1
import com.ukkera.pos.database.LocalMasterRpcExecuteResponseV1
import com.ukkera.pos.database.LocalMasterRpcLookupRequestV1
import com.ukkera.pos.database.LocalMasterRpcLookupResponseV1
import com.ukkera.pos.database.LocalMasterRpcReadRequestV1
import com.ukkera.pos.database.LocalMasterRpcReadResponseV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LocalMasterStockTransferRpcProtocolV1
import com.ukkera.pos.database.LocalMasterWarehouseRpcProtocolV1
import dev.p2pkit.rpc.RpcProcedure

/**
 * Data-driven descriptor mapping each [LocalMasterRpcWorkflowProfile] to its fixed wire
 * procedures and authorization check policy. Replaces repeated 14-branch profile switches.
 */
internal class LocalRpcProfileDescriptor(
    val profile: LocalMasterRpcWorkflowProfile,
    val readProcedure: RpcProcedure<LocalMasterRpcReadRequestV1, LocalMasterRpcReadResponseV1, LocalMasterClientRpcErrorV1>,
    val executeProcedure: RpcProcedure<LocalMasterRpcExecuteRequestV1, LocalMasterRpcExecuteResponseV1, LocalMasterClientRpcErrorV1>,
    val lookupProcedure: RpcProcedure<LocalMasterRpcLookupRequestV1, LocalMasterRpcLookupResponseV1, LocalMasterClientRpcErrorV1>,
    val changesProcedures: LocalMasterChangesRpcProtocolV1.Procedures,
    val supportsBatchChanges: Boolean = false,
    val usesRetainedProtectedCheck: Boolean = false,
) {
    fun procedureName(access: LocalMasterRpcBusinessAccess): String = when (access) {
        is LocalMasterRpcBusinessAccess.Read -> readProcedure.name
        is LocalMasterRpcBusinessAccess.Execute -> executeProcedure.name
        is LocalMasterRpcBusinessAccess.Lookup -> lookupProcedure.name
    }

    fun acceptsChangesProcedure(name: String): Boolean =
        name == readProcedure.name ||
            name == changesProcedures.SNAPSHOT.name ||
            name == changesProcedures.PULL.name ||
            (supportsBatchChanges && name == LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT.name)

    companion object {
        val all: List<LocalRpcProfileDescriptor> = listOf(
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.SUPPLIERS,
                readProcedure = LocalMasterClientRpcProtocolV1.READ,
                executeProcedure = LocalMasterClientRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterClientRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.SUPPLIERS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.WAREHOUSES,
                readProcedure = LocalMasterWarehouseRpcProtocolV1.READ,
                executeProcedure = LocalMasterWarehouseRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterWarehouseRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.WAREHOUSES),
                usesRetainedProtectedCheck = true,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                readProcedure = LocalMasterReportRpcProtocolV1.READ,
                executeProcedure = LocalMasterReportRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterReportRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.REPORTS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
                readProcedure = LocalMasterStockTransferRpcProtocolV1.READ,
                executeProcedure = LocalMasterStockTransferRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterStockTransferRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.KITCHEN,
                readProcedure = LocalMasterKitchenRpcProtocolV1.READ,
                executeProcedure = LocalMasterKitchenRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterKitchenRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.KITCHEN),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
                readProcedure = LocalMasterRetailOrderRpcProtocolV1.READ,
                executeProcedure = LocalMasterRetailOrderRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterRetailOrderRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS,
                readProcedure = LocalMasterPaymentCorrectionRpcProtocolV1.READ,
                executeProcedure = LocalMasterPaymentCorrectionRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterPaymentCorrectionRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
                readProcedure = LocalMasterCustomerReceiptRpcProtocolV1.READ,
                executeProcedure = LocalMasterCustomerReceiptRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterCustomerReceiptRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.FOOD_CHECKS,
                readProcedure = LocalMasterFoodCheckRpcProtocolV1.READ,
                executeProcedure = LocalMasterFoodCheckRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterFoodCheckRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.FOOD_CHECKS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL,
                readProcedure = LocalMasterFoodCashFinancialRpcProtocolV1.READ,
                executeProcedure = LocalMasterFoodCashFinancialRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterFoodCashFinancialRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
                readProcedure = LocalMasterFoodTableAssignmentRpcProtocolV1.READ,
                executeProcedure = LocalMasterFoodTableAssignmentRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterFoodTableAssignmentRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
                readProcedure = LocalMasterInvoiceCaptureRpcProtocolV1.READ,
                executeProcedure = LocalMasterInvoiceCaptureRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterInvoiceCaptureRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.INVOICE_MATCHING,
                readProcedure = LocalMasterInvoiceMatchingRpcProtocolV1.READ,
                executeProcedure = LocalMasterInvoiceMatchingRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterInvoiceMatchingRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.INVOICE_MATCHING),
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                readProcedure = LocalMasterLanBusinessRpcProtocolV1.READ,
                executeProcedure = LocalMasterLanBusinessRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterLanBusinessRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                supportsBatchChanges = true,
                usesRetainedProtectedCheck = true,
            ),
        )

        private val byProfile: Map<LocalMasterRpcWorkflowProfile, LocalRpcProfileDescriptor> =
            all.associateBy { it.profile }

        fun forProfile(profile: LocalMasterRpcWorkflowProfile): LocalRpcProfileDescriptor =
            byProfile.getValue(profile)
    }
}
