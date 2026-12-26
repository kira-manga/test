package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.*
import com.ukkera.pos.catalog.store.LocalBulkOpeningCodec
import com.ukkera.pos.catalog.store.LocalFoodFloorProfileV1
import com.ukkera.pos.catalog.store.LocalPurchaseRequisitionCodec
import com.ukkera.pos.catalog.store.LocalSupplierReturnCodec
import com.ukkera.pos.database.LocalMasterLanBusinessRpcKeysV1
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.inventory.store.LocalStockRelationalProfileV2
import com.ukkera.pos.sales.store.LocalDepositCodec
import com.ukkera.pos.sales.store.LocalExchangeCodec
import com.ukkera.pos.sales.store.LocalFloorTableOpsCodec
import com.ukkera.pos.sales.store.LocalFoodFinancialProfileV1
import com.ukkera.pos.sales.store.LocalFoodProfileV1
import com.ukkera.pos.sales.store.LocalFoodStockCodecV2
import com.ukkera.pos.sales.store.LocalImmutableDocumentCodec
import com.ukkera.pos.sales.store.LocalProductionBatchCodec
import com.ukkera.pos.sales.store.LocalReturnCaseProfileV1
import com.ukkera.pos.sales.store.LocalReturnStockProfileV1
import com.ukkera.pos.sales.store.LocalSalesStoreProfile

/** Display/dispatch hints only. Every route still needs its installed Master typed opt-in. */
internal val lanBusinessActions: Set<LocalAction> = cashActions + safeFloatActions + retailOrderActions + lanCollectionActions + foodCheckActions +
    foodCashFinancialActions + kitchenStationActions + productionBatchActions + documentReprintActions + floorTableOpsActions +
    floorConfigurationActions + purchaseRequisitionActions + supplierReturnActions + bulkOpeningActions +
    returnCaseActions + depositActions + interBranchActions + setOf(
        LocalAction.WAREHOUSE_CONFIGURE, LocalAction.TENDER_CONFIGURE, LocalAction.SALES_ROUTE_CONFIGURE,
        LocalAction.SUPPLIER_CREATE, LocalAction.SUPPLIER_UPDATE, LocalAction.RECEIVING_APPROVE,
        LocalAction.CATALOG_ACTIVATE, LocalAction.WAREHOUSE_TRANSFER, LocalAction.FOOD_ASSIGN_TABLE,
        LocalAction.COUNT_CAPTURE, LocalAction.COUNT_POST,
        LocalAction.STOCK_EXPIRE_SWEEP, LocalAction.STOCK_LANDED_COST_CORRECT,
        LocalAction.CASH_ADD_CLOSE_NOTE,
        LocalAction.PAYMENT_CLASSIFICATION_CORRECT, LocalAction.RETAIL_CUSTOMER_RECEIPT,
        LocalAction.RETURN_STOCK_POST, LocalAction.RETURN_EXCHANGE_APPLY,
        LocalAction.FOOD_SEND, LocalAction.FOOD_SEND_RESERVED, LocalAction.FOOD_SERVE,
        LocalAction.FOOD_PAID_PICKUP, LocalAction.FOOD_CANCEL_PORTION, LocalAction.FOOD_CANCEL_WHOLE_UNSENT,
        LocalAction.FOOD_CLOSE_RESOLVED, LocalAction.FOOD_RECORD_QUALITY_CLAIM, LocalAction.FOOD_EDIT_SERVICE_DETAILS,
        LocalAction.FOOD_SPLIT_COMMERCIAL_LINE,
        LocalAction.ORDER_REASSIGN,
        LocalAction.SUPPLIER_INVOICE_CAPTURE, LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE,
        LocalAction.SUPPLIER_ADVANCE_ALLOCATE, LocalAction.SUPPLIER_NON_CASH_RECORD, LocalAction.SUPPLIER_NON_CASH_RESOLVE,
    )

internal fun requireLanBusinessWorkflow(query: LocalWorkflowQuery) {
    if (query.workflow !in setOf(LocalWorkflow.CHECKOUT, LocalWorkflow.ORDERS, LocalWorkflow.RETURNS, LocalWorkflow.CASH,
            LocalWorkflow.CATALOG, LocalWorkflow.INVENTORY, LocalWorkflow.PURCHASING, LocalWorkflow.REPORTS,
            LocalWorkflow.SETUP, LocalWorkflow.FOOD, LocalWorkflow.KITCHEN, LocalWorkflow.FULFILLMENT, LocalWorkflow.EXCEPTIONS)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    if (query.workflow == LocalWorkflow.KITCHEN) requireKitchenWorkflow(query)
}

internal fun requireLanBusinessIntent(intent: LocalCommandIntent) {
    if (intent.action !in lanBusinessActions || !supportsLocalForm(intent) || intent.arrivalEvidence != null)
        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    when (intent.action) {
        in retailOrderActions -> requireRetailOrderIntent(intent)
        in lanCollectionActions -> requireLanCollectionIntent(intent)
        in kitchenStationActions -> requireKitchenIntent(intent)
        in foodCheckActions -> requireFoodCheckIntent(intent)
        in foodCashFinancialActions -> requireFoodCashFinancialIntent(intent)
        LocalAction.FOOD_ASSIGN_TABLE -> requireFoodTableAssignmentIntent(intent)
        LocalAction.PAYMENT_CLASSIFICATION_CORRECT -> requirePaymentCorrectionIntent(intent)
        LocalAction.RETAIL_CUSTOMER_RECEIPT -> requireCustomerReceiptIntent(intent)
        LocalAction.SUPPLIER_INVOICE_CAPTURE -> requireInvoiceCaptureIntent(intent)
        LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE -> requireInvoiceMatchingIntent(intent)
        else -> Unit // The finite action set above is further checked against its exact typed command.
    }
}

internal fun requireLanBusinessMutation(action: LocalAction, request: MutationRequest) {
    if (action !in lanBusinessActions || !LocalMasterLanBusinessRpcKeysV1.accepts(request.command) ||
        request.actionApprovalId != null || normalizeLocalRequest(request.command, request.payload) != request.payload ||
        !actionMatches(action, request)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
    when (action) {
        in cashActions -> if (request.command != LocalSalesStoreProfile.CASH_COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in retailOrderActions -> retailOrderRequest(action, request)
        in lanCollectionActions -> lanCollectionRequest(action, request)
        in kitchenStationActions -> kitchenStationRequest(action, request)
        in foodCheckActions -> foodCheckRequest(action, request)
        in foodCashFinancialActions -> foodCashFinancialRequest(action, request)
        LocalAction.FOOD_ASSIGN_TABLE -> foodTableAssignmentRequest(action, request)
        LocalAction.COUNT_CAPTURE, LocalAction.COUNT_POST,
        LocalAction.STOCK_EXPIRE_SWEEP, LocalAction.STOCK_LANDED_COST_CORRECT,
        in interBranchActions -> if (request.command != LocalStockRelationalProfileV2.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        LocalAction.WAREHOUSE_TRANSFER -> normalizedStockTransferRequest(action, request)
        LocalAction.PAYMENT_CLASSIFICATION_CORRECT -> requirePaymentCorrectionMutation(action, request)
        LocalAction.RETAIL_CUSTOMER_RECEIPT -> customerReceiptRequest(action, request)
        LocalAction.SUPPLIER_INVOICE_CAPTURE -> invoiceCaptureRequest(action, request)
        LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE -> invoiceMatchingRequest(action, request)
        in productionBatchActions -> if (request.command != LocalProductionBatchCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in documentReprintActions -> if (request.command != LocalImmutableDocumentCodec.REPRINT_COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in floorTableOpsActions -> if (request.command != LocalFloorTableOpsCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in purchaseRequisitionActions -> if (request.command != LocalPurchaseRequisitionCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in supplierReturnActions -> if (request.command != LocalSupplierReturnCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in bulkOpeningActions -> if (request.command != LocalBulkOpeningCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in returnCaseActions -> if (request.command != LocalReturnCaseProfileV1.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        LocalAction.RETURN_STOCK_POST -> if (request.command != LocalReturnStockProfileV1.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        LocalAction.RETURN_EXCHANGE_APPLY -> if (request.command != LocalExchangeCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in depositActions -> if (request.command != LocalDepositCodec.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        in floorConfigurationActions -> if (request.command != LocalFoodFloorProfileV1.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        LocalAction.FOOD_SEND, LocalAction.FOOD_SERVE, LocalAction.FOOD_CANCEL_PORTION,
        LocalAction.FOOD_EDIT_SERVICE_DETAILS -> if (request.command !in setOf(LocalFoodProfileV1.COMMAND, LocalFoodStockCodecV2.COMMAND))
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        LocalAction.FOOD_SPLIT_COMMERCIAL_LINE -> if (request.command != LocalFoodStockCodecV2.COMMAND)
            throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        LocalAction.FOOD_SEND_RESERVED, LocalAction.FOOD_PAID_PICKUP, LocalAction.FOOD_CANCEL_WHOLE_UNSENT,
        LocalAction.FOOD_CLOSE_RESOLVED, LocalAction.FOOD_RECORD_QUALITY_CLAIM ->
            if (request.command !in setOf(LocalFoodFinancialProfileV1.COMMAND, LocalFoodStockCodecV2.COMMAND))
                throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        else -> Unit
    }
}

internal fun requireLanBusinessOriginal(entry: StoredClientIntentV1) {
    requireLanBusinessMutation(entry.localAction, entry.request())
    if (entry.localAction in retailOrderActions) savedRetailOrderRequest(entry)
    if (entry.localAction in lanCollectionActions) savedLanCollectionRequest(entry)
    if (entry.localAction in kitchenStationActions) savedKitchenStationRequest(entry)
    if (entry.localAction in foodCheckActions) savedFoodCheckRequest(entry)
    if (entry.localAction in foodCashFinancialActions) savedFoodCashFinancialRequest(entry)
    if (entry.localAction == LocalAction.FOOD_ASSIGN_TABLE) savedFoodTableAssignmentRequest(entry)
    if (entry.localAction == LocalAction.WAREHOUSE_TRANSFER) savedStockTransferRequest(entry)
}
