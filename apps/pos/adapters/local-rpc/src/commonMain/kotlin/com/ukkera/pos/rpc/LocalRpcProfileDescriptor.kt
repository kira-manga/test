package com.ukkera.pos.rpc

import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.LocalMasterChangesBatchRpcProtocolV1
import com.ukkera.pos.database.LocalMasterChangesRpcProtocolV1
import com.ukkera.pos.database.LocalMasterClientRpcErrorV1
import com.ukkera.pos.database.LocalMasterClientRpcProtocolV1
import com.ukkera.pos.database.LocalMasterCustomerReceiptRpcKeysV1
import com.ukkera.pos.database.LocalMasterCustomerReceiptRpcProtocolV1
import com.ukkera.pos.database.LocalMasterFoodCashFinancialRpcKeysV1
import com.ukkera.pos.database.LocalMasterFoodCashFinancialRpcProtocolV1
import com.ukkera.pos.database.LocalMasterFoodCheckRpcKeysV1
import com.ukkera.pos.database.LocalMasterFoodCheckRpcProtocolV1
import com.ukkera.pos.database.LocalMasterFoodTableAssignmentRpcKeysV1
import com.ukkera.pos.database.LocalMasterFoodTableAssignmentRpcProtocolV1
import com.ukkera.pos.database.LocalMasterInvoiceCaptureRpcKeysV1
import com.ukkera.pos.database.LocalMasterInvoiceCaptureRpcProtocolV1
import com.ukkera.pos.database.LocalMasterInvoiceMatchingRpcKeysV1
import com.ukkera.pos.database.LocalMasterInvoiceMatchingRpcProtocolV1
import com.ukkera.pos.database.LocalMasterKitchenRpcKeysV1
import com.ukkera.pos.database.LocalMasterKitchenRpcProtocolV1
import com.ukkera.pos.database.LocalMasterLanBusinessRpcKeysV1
import com.ukkera.pos.database.LocalMasterLanBusinessRpcProtocolV1
import com.ukkera.pos.database.LocalMasterPaymentCorrectionRpcKeysV1
import com.ukkera.pos.database.LocalMasterPaymentCorrectionRpcProtocolV1
import com.ukkera.pos.database.LocalMasterReportRpcKeysV1
import com.ukkera.pos.database.LocalMasterReportRpcProtocolV1
import com.ukkera.pos.database.LocalMasterRetailOrderRpcKeysV1
import com.ukkera.pos.database.LocalMasterRetailOrderRpcProtocolV1
import com.ukkera.pos.database.LocalMasterRpcBusinessAccess
import com.ukkera.pos.database.LocalMasterRpcExecuteRequestV1
import com.ukkera.pos.database.LocalMasterRpcExecuteResponseV1
import com.ukkera.pos.database.LocalMasterRpcLookupRequestV1
import com.ukkera.pos.database.LocalMasterRpcLookupResponseV1
import com.ukkera.pos.database.LocalMasterRpcReadRequestV1
import com.ukkera.pos.database.LocalMasterRpcReadResponseV1
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.LocalMasterStockTransferRpcKeysV1
import com.ukkera.pos.database.LocalMasterStockTransferRpcProtocolV1
import com.ukkera.pos.database.LocalMasterWarehouseRpcProtocolV1
import com.ukkera.pos.database.ReadKey
import dev.p2pkit.rpc.RpcProcedure

/**
 * Data-driven descriptor mapping each [LocalMasterRpcWorkflowProfile] to its fixed wire
 * procedures, query/command key allowlists, and authorization check policy. Replaces repeated
 * 14-branch profile switches.
 */
internal class LocalRpcProfileDescriptor(
    val profile: LocalMasterRpcWorkflowProfile,
    val readProcedure: RpcProcedure<LocalMasterRpcReadRequestV1, LocalMasterRpcReadResponseV1, LocalMasterClientRpcErrorV1>,
    val executeProcedure: RpcProcedure<LocalMasterRpcExecuteRequestV1, LocalMasterRpcExecuteResponseV1, LocalMasterClientRpcErrorV1>,
    val lookupProcedure: RpcProcedure<LocalMasterRpcLookupRequestV1, LocalMasterRpcLookupResponseV1, LocalMasterClientRpcErrorV1>,
    val changesProcedures: LocalMasterChangesRpcProtocolV1.Procedures,
    val supportsBatchChanges: Boolean = false,
    val usesRetainedProtectedCheck: Boolean = false,
    private val queryPredicate: ((ReadKey) -> Boolean)? = null,
    private val commandPredicate: ((CommandKey) -> Boolean)? = null,
) {
    fun procedureName(access: LocalMasterRpcBusinessAccess): String = when (access) {
        is LocalMasterRpcBusinessAccess.Read -> readProcedure.name
        is LocalMasterRpcBusinessAccess.Execute -> executeProcedure.name
        is LocalMasterRpcBusinessAccess.Lookup -> lookupProcedure.name
    }

    fun acceptsQuery(query: ReadKey): Boolean = queryPredicate?.invoke(query) ?: true

    fun acceptsCommand(command: CommandKey): Boolean = commandPredicate?.invoke(command) ?: true

    fun acceptsChangesProcedure(name: String): Boolean =
        name == readProcedure.name ||
            name == changesProcedures.SNAPSHOT.name ||
            name == changesProcedures.PULL.name ||
            (supportsBatchChanges && (name == LocalMasterChangesBatchRpcProtocolV1.SNAPSHOT.name ||
                name == LocalMasterChangesBatchRpcProtocolV1.PULL.name))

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
                queryPredicate = LocalMasterReportRpcKeysV1::accepts,
                commandPredicate = LocalMasterReportRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
                readProcedure = LocalMasterStockTransferRpcProtocolV1.READ,
                executeProcedure = LocalMasterStockTransferRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterStockTransferRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS),
                queryPredicate = LocalMasterStockTransferRpcKeysV1::accepts,
                commandPredicate = LocalMasterStockTransferRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.KITCHEN,
                readProcedure = LocalMasterKitchenRpcProtocolV1.READ,
                executeProcedure = LocalMasterKitchenRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterKitchenRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.KITCHEN),
                queryPredicate = LocalMasterKitchenRpcKeysV1::accepts,
                commandPredicate = LocalMasterKitchenRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
                readProcedure = LocalMasterRetailOrderRpcProtocolV1.READ,
                executeProcedure = LocalMasterRetailOrderRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterRetailOrderRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.RETAIL_ORDERS),
                queryPredicate = LocalMasterRetailOrderRpcKeysV1::accepts,
                commandPredicate = LocalMasterRetailOrderRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS,
                readProcedure = LocalMasterPaymentCorrectionRpcProtocolV1.READ,
                executeProcedure = LocalMasterPaymentCorrectionRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterPaymentCorrectionRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS),
                queryPredicate = LocalMasterPaymentCorrectionRpcKeysV1::accepts,
                commandPredicate = LocalMasterPaymentCorrectionRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
                readProcedure = LocalMasterCustomerReceiptRpcProtocolV1.READ,
                executeProcedure = LocalMasterCustomerReceiptRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterCustomerReceiptRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS),
                queryPredicate = LocalMasterCustomerReceiptRpcKeysV1::accepts,
                commandPredicate = LocalMasterCustomerReceiptRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.FOOD_CHECKS,
                readProcedure = LocalMasterFoodCheckRpcProtocolV1.READ,
                executeProcedure = LocalMasterFoodCheckRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterFoodCheckRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.FOOD_CHECKS),
                queryPredicate = LocalMasterFoodCheckRpcKeysV1::accepts,
                commandPredicate = LocalMasterFoodCheckRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL,
                readProcedure = LocalMasterFoodCashFinancialRpcProtocolV1.READ,
                executeProcedure = LocalMasterFoodCashFinancialRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterFoodCashFinancialRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL),
                queryPredicate = LocalMasterFoodCashFinancialRpcKeysV1::accepts,
                commandPredicate = LocalMasterFoodCashFinancialRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
                readProcedure = LocalMasterFoodTableAssignmentRpcProtocolV1.READ,
                executeProcedure = LocalMasterFoodTableAssignmentRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterFoodTableAssignmentRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS),
                queryPredicate = LocalMasterFoodTableAssignmentRpcKeysV1::accepts,
                commandPredicate = LocalMasterFoodTableAssignmentRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
                readProcedure = LocalMasterInvoiceCaptureRpcProtocolV1.READ,
                executeProcedure = LocalMasterInvoiceCaptureRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterInvoiceCaptureRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE),
                queryPredicate = LocalMasterInvoiceCaptureRpcKeysV1::accepts,
                commandPredicate = LocalMasterInvoiceCaptureRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.INVOICE_MATCHING,
                readProcedure = LocalMasterInvoiceMatchingRpcProtocolV1.READ,
                executeProcedure = LocalMasterInvoiceMatchingRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterInvoiceMatchingRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.INVOICE_MATCHING),
                queryPredicate = LocalMasterInvoiceMatchingRpcKeysV1::accepts,
                commandPredicate = LocalMasterInvoiceMatchingRpcKeysV1::accepts,
            ),
            LocalRpcProfileDescriptor(
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                readProcedure = LocalMasterLanBusinessRpcProtocolV1.READ,
                executeProcedure = LocalMasterLanBusinessRpcProtocolV1.EXECUTE,
                lookupProcedure = LocalMasterLanBusinessRpcProtocolV1.LOOKUP,
                changesProcedures = LocalMasterChangesRpcProtocolV1.procedures(LocalMasterRpcWorkflowProfile.LAN_BUSINESS),
                supportsBatchChanges = true,
                usesRetainedProtectedCheck = true,
                queryPredicate = LocalMasterLanBusinessRpcKeysV1::accepts,
                commandPredicate = LocalMasterLanBusinessRpcKeysV1::accepts,
            ),
        )

        private val byProfile: Map<LocalMasterRpcWorkflowProfile, LocalRpcProfileDescriptor> =
            all.associateBy { it.profile }

        fun forProfile(profile: LocalMasterRpcWorkflowProfile): LocalRpcProfileDescriptor =
            byProfile.getValue(profile)

        fun isKnownRestrictedQuery(query: ReadKey): Boolean =
            all.any { it.queryPredicate?.invoke(query) == true }

        fun rejectedChangesQueryFailure(query: ReadKey): com.ukkera.pos.database.LocalMasterChangesFailureV1 =
            if (isKnownRestrictedQuery(query)) {
                com.ukkera.pos.database.LocalMasterChangesFailureV1.AUTHORIZATION_DENIED
            } else {
                com.ukkera.pos.database.LocalMasterChangesFailureV1.UNKNOWN_QUERY
            }
    }
}
