package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalAction
import com.ukkera.pos.app.LocalCommandIntent
import com.ukkera.pos.app.LocalPurchasingSection
import com.ukkera.pos.app.LocalRecordKind
import com.ukkera.pos.app.LocalReferenceQuery
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalWorkflow
import com.ukkera.pos.app.LocalWorkflowQuery
import com.ukkera.pos.catalog.store.LocalConfigurationCodec
import com.ukkera.pos.catalog.store.LocalConfigurationProfile
import com.ukkera.pos.catalog.store.LocalSupplierCodecV2
import com.ukkera.pos.catalog.store.LocalSupplierProfileV2
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.MutationRequest
import com.ukkera.pos.database.ReadKey
import com.ukkera.pos.database.ReadRequest
import com.ukkera.pos.inventory.store.LocalStockRelationalProfileV2
import com.ukkera.pos.sales.store.LocalBranchReportExportCodecV1
import com.ukkera.pos.sales.store.LocalBranchReportReadCodec
import com.ukkera.pos.sales.store.LocalBranchSummaryCodec
import com.ukkera.pos.sales.store.LocalPaymentCorrectionCodec
import com.ukkera.pos.sales.store.LocalPaymentCorrectionCodecV2
import com.ukkera.pos.sales.store.LocalRetailCustomerReceiptCodec
import com.ukkera.pos.sales.store.LocalRetailCustomerReceiptReadCodec

/**
 * Data-driven policy table mapping each [LocalMasterRpcWorkflowProfile] to its fixed action
 * whitelist, read/mutation/reference/intent/original validators, and directory-only key sets.
 * Replaces repeated 14-branch profile cascades in [LocalWorkflowInstallation].
 */
internal class LocalWorkflowProfilePolicy(
    val profile: LocalMasterRpcWorkflowProfile,
    val directoryKind: String? = null,
    val allowsAction: (LocalAction) -> Boolean,
    val validateWorkflow: (LocalWorkflowQuery) -> Unit,
    val validateReferences: (LocalReferenceQuery) -> Unit = { throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED) },
    val validateIntent: (LocalWorkflowInstallation, LocalCommandIntent) -> Unit,
    val validateRead: (LocalWorkflowInstallation, ReadRequest) -> Unit = { _, _ -> },
    val validateMutation: (LocalWorkflowInstallation, LocalAction, MutationRequest) -> Unit,
    val validateOriginal: (LocalWorkflowInstallation, StoredClientIntentV1) -> Unit,
    val directoryOnlyKeys: ((supplierReferences: Boolean) -> Pair<Set<CommandKey>, Set<ReadKey>>)? = null,
) {
    val isDirectoryOnly: Boolean get() = directoryKind != null

    companion object {
        private fun requireDirectoryWorkflow(profile: LocalMasterRpcWorkflowProfile, kind: String, query: LocalWorkflowQuery) {
            val purchasing = query.purchasing
            val selected = when (profile) {
                LocalMasterRpcWorkflowProfile.SUPPLIERS ->
                    query.workflow == LocalWorkflow.PURCHASING && purchasing != null &&
                        purchasing.section == LocalPurchasingSection.SUPPLIERS && !purchasing.includeCosts
                LocalMasterRpcWorkflowProfile.WAREHOUSES ->
                    query.workflow == LocalWorkflow.SETUP && purchasing == null
                else -> false
            }
            if (!selected || query.reference?.let { configurationKind(it.kind) != kind || it.parentId != null } == true ||
                query.pricePreview != null || query.branchReport != null || query.food != null || query.returns != null ||
                query.cash != null || query.inventory != null || query.openingAllocations != null
            ) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
            if (query.reference != null && query.cursor != null) invalid()
            query.cursor?.let { cursor ->
                val parts = cursor.split('|')
                if (parts.size != 3 || parts[0] != "cfg") invalid()
                if (parts[1] != kind) invalid()
            }
        }

        private fun requireDirectoryReferences(kind: String, query: LocalReferenceQuery) {
            if (configurationKind(query.source.kind) != kind) {
                throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
            }
        }

        private fun requireDirectoryIntent(
            kind: String,
            allowSupplierV2: Boolean,
            installed: LocalWorkflowInstallation,
            intent: LocalCommandIntent,
        ) {
            val formSupported = intent.formVersion == 1 ||
                (allowSupplierV2 && intent.formVersion == 2 &&
                    installed.has(LocalSupplierProfileV2.COMMAND) && installed.has(LocalSupplierProfileV2.QUERY))
            if (!installed.allows(intent.action) || !formSupported || intent.arrivalEvidence != null ||
                intent.reference?.let { configurationKind(it.kind) != kind || it.parentId != null } == true
            ) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
        }

        private fun requireDirectoryRead(kind: String, allowSupplierV2: Boolean, request: ReadRequest) {
            if (request.query == LocalSupplierProfileV2.QUERY) {
                if (!allowSupplierV2) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                val query = try { LocalSupplierCodecV2.decodeQuery(request.payload) }
                catch (_: Exception) { invalid() }
                if (LocalSupplierCodecV2.query(query) != request.payload) invalid()
                return
            }
            val query = try { LocalConfigurationCodec.decodeQuery(request.payload) }
            catch (_: Exception) { invalid() }
            if (query.kind != kind || query.barcode != null) {
                throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
            }
            if (LocalConfigurationCodec.query(query) != request.payload) invalid()
        }

        private val byProfile: Map<LocalMasterRpcWorkflowProfile, LocalWorkflowProfilePolicy> = listOf(
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                allowsAction = { it in lanBusinessActions },
                validateWorkflow = ::requireLanBusinessWorkflow,
                validateReferences = { /* LAN business permits all installed reference sources */ },
                validateIntent = { _, intent -> requireLanBusinessIntent(intent) },
                validateMutation = { _, action, request -> requireLanBusinessMutation(action, request) },
                validateOriginal = { installed, entry ->
                    if (!installed.has(entry.request().command)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                    requireLanBusinessOriginal(entry)
                },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.SUPPLIERS,
                directoryKind = LocalConfigurationProfile.SUPPLIER,
                allowsAction = { it in supplierConfigurationActions },
                validateWorkflow = { requireDirectoryWorkflow(LocalMasterRpcWorkflowProfile.SUPPLIERS, LocalConfigurationProfile.SUPPLIER, it) },
                validateReferences = { requireDirectoryReferences(LocalConfigurationProfile.SUPPLIER, it) },
                validateIntent = { installed, intent ->
                    requireDirectoryIntent(LocalConfigurationProfile.SUPPLIER, allowSupplierV2 = true, installed, intent)
                },
                validateRead = { _, request ->
                    requireDirectoryRead(LocalConfigurationProfile.SUPPLIER, allowSupplierV2 = true, request)
                },
                validateMutation = { _, action, request ->
                    if (request.command == LocalSupplierProfileV2.COMMAND) {
                        supplierConfigurationRequestV2(action, request)
                    } else {
                        directoryConfigurationRequest(LocalMasterRpcWorkflowProfile.SUPPLIERS, action, request)
                    }
                },
                validateOriginal = { installed, entry ->
                    // Shared configuration keys cannot qualify a different directory or an unrelated
                    // retained command body, even when its original actor and operation match.
                    if (entry.isSupplierV2()) {
                        if (!installed.has(LocalSupplierProfileV2.COMMAND)) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                        savedSupplierConfigurationRequestV2(entry)
                    } else {
                        savedDirectoryConfigurationRequest(LocalMasterRpcWorkflowProfile.SUPPLIERS, entry)
                    }
                },
                directoryOnlyKeys = { supplierReferences ->
                    val commands = if (supplierReferences) {
                        setOf(LocalConfigurationProfile.COMMAND, LocalSupplierProfileV2.COMMAND)
                    } else {
                        setOf(LocalConfigurationProfile.COMMAND)
                    }
                    val reads = if (supplierReferences) {
                        setOf(LocalConfigurationProfile.QUERY, LocalSupplierProfileV2.QUERY)
                    } else {
                        setOf(LocalConfigurationProfile.QUERY)
                    }
                    commands to reads
                },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.WAREHOUSES,
                directoryKind = LocalConfigurationProfile.WAREHOUSE,
                allowsAction = { it == LocalAction.WAREHOUSE_CONFIGURE },
                validateWorkflow = { requireDirectoryWorkflow(LocalMasterRpcWorkflowProfile.WAREHOUSES, LocalConfigurationProfile.WAREHOUSE, it) },
                validateReferences = { requireDirectoryReferences(LocalConfigurationProfile.WAREHOUSE, it) },
                validateIntent = { installed, intent ->
                    requireDirectoryIntent(LocalConfigurationProfile.WAREHOUSE, allowSupplierV2 = false, installed, intent)
                },
                validateRead = { _, request ->
                    requireDirectoryRead(LocalConfigurationProfile.WAREHOUSE, allowSupplierV2 = false, request)
                },
                validateMutation = { _, action, request ->
                    directoryConfigurationRequest(LocalMasterRpcWorkflowProfile.WAREHOUSES, action, request)
                },
                validateOriginal = { _, entry ->
                    savedDirectoryConfigurationRequest(LocalMasterRpcWorkflowProfile.WAREHOUSES, entry)
                },
                directoryOnlyKeys = { setOf(LocalConfigurationProfile.COMMAND) to setOf(LocalConfigurationProfile.QUERY) },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.REPORTS,
                // Export has its own typed native audit workflow, not a generic action form.
                allowsAction = { false },
                validateWorkflow = { query ->
                    if (query.workflow != LocalWorkflow.REPORTS || query.branchReport == null || query.search.isNotEmpty() ||
                        query.reference != null || query.cursor != null || query.pricePreview != null || query.purchasing != null ||
                        query.food != null || query.returns != null || query.cash != null || query.inventory != null ||
                        query.openingAllocations != null
                    ) throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                },
                validateIntent = { _, _ -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED) },
                validateMutation = { _, _, _ -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED) },
                validateOriginal = { _, _ -> throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED) },
                directoryOnlyKeys = {
                    setOf(LocalBranchReportExportCodecV1.COMMAND) to setOf(
                        LocalBranchReportReadCodec.QUERY,
                        LocalBranchReportExportCodecV1.QUERY,
                        LocalBranchSummaryCodec.QUERY,
                    )
                },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.STOCK_TRANSFERS,
                allowsAction = { it == LocalAction.WAREHOUSE_TRANSFER },
                validateWorkflow = ::requireStockTransferWorkflow,
                validateReferences = { query ->
                    if (query.source.kind != LocalRecordKind.WAREHOUSE || query.source.excludedId == null) {
                        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                    }
                },
                validateIntent = { _, intent -> requireStockTransferIntent(intent) },
                validateRead = { _, request -> requireStockTransferRead(request) },
                validateMutation = { _, action, request -> normalizedStockTransferRequest(action, request) },
                validateOriginal = { _, entry -> savedStockTransferRequest(entry) },
                directoryOnlyKeys = { setOf(LocalStockRelationalProfileV2.COMMAND) to stockTransferReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.KITCHEN,
                allowsAction = { it in kitchenRpcProfileActions },
                validateWorkflow = ::requireKitchenWorkflow,
                validateIntent = { _, intent -> requireKitchenIntent(intent, kitchenRpcProfileActions) },
                validateRead = { _, request -> requireKitchenRead(request) },
                validateMutation = { _, action, request -> kitchenStationRequest(action, request, kitchenRpcProfileActions) },
                validateOriginal = { _, entry -> savedKitchenStationRequest(entry, kitchenRpcProfileActions) },
                directoryOnlyKeys = { kitchenCommands to kitchenReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.FOOD_CHECKS,
                allowsAction = { it in foodCheckActions },
                validateWorkflow = ::requireFoodCheckWorkflow,
                validateIntent = { _, intent -> requireFoodCheckIntent(intent) },
                validateRead = { _, request -> requireFoodCheckRead(request) },
                validateMutation = { _, action, request -> foodCheckRequest(action, request) },
                validateOriginal = { _, entry -> savedFoodCheckRequest(entry) },
                directoryOnlyKeys = { foodCheckCommands to foodCheckReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.FOOD_CASH_FINANCIAL,
                allowsAction = { it in foodCashFinancialActions },
                validateWorkflow = ::requireFoodCashFinancialWorkflow,
                validateIntent = { _, intent -> requireFoodCashFinancialIntent(intent) },
                validateRead = { _, request -> requireFoodCashFinancialRead(request) },
                validateMutation = { _, action, request -> foodCashFinancialRequest(action, request) },
                validateOriginal = { _, entry -> savedFoodCashFinancialRequest(entry) },
                directoryOnlyKeys = { foodCashFinancialCommands to foodCashFinancialReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.FOOD_TABLE_ASSIGNMENTS,
                allowsAction = { it == LocalAction.FOOD_ASSIGN_TABLE },
                validateWorkflow = ::requireFoodTableAssignmentWorkflow,
                validateIntent = { _, intent -> requireFoodTableAssignmentIntent(intent) },
                validateRead = { _, request -> requireFoodTableAssignmentRead(request) },
                validateMutation = { _, action, request -> foodTableAssignmentRequest(action, request) },
                validateOriginal = { _, entry -> savedFoodTableAssignmentRequest(entry) },
                directoryOnlyKeys = { foodTableAssignmentCommands to foodTableAssignmentReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.RETAIL_ORDERS,
                allowsAction = { it in retailOrderActions },
                validateWorkflow = ::requireRetailOrderWorkflow,
                validateReferences = { query ->
                    if (query.source.kind != LocalRecordKind.SKU || query.source.excludedId != null) {
                        throw GatewayFailure(LocalServiceProblem.NOT_IMPLEMENTED)
                    }
                },
                validateIntent = { _, intent -> requireRetailOrderIntent(intent) },
                validateRead = { _, request -> requireRetailOrderRead(request) },
                validateMutation = { _, action, request -> retailOrderRequest(action, request) },
                validateOriginal = { _, entry -> savedRetailOrderRequest(entry) },
                directoryOnlyKeys = { retailOrderCommands to retailOrderReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.PAYMENT_CORRECTIONS,
                allowsAction = { it == LocalAction.PAYMENT_CLASSIFICATION_CORRECT },
                validateWorkflow = ::requirePaymentCorrectionWorkflow,
                validateIntent = { _, intent -> requirePaymentCorrectionIntent(intent) },
                validateRead = { _, request -> requirePaymentCorrectionRead(request) },
                validateMutation = { _, action, request -> requirePaymentCorrectionMutation(action, request) },
                validateOriginal = { _, entry -> savedPaymentCorrectionRequestAny(entry) },
                directoryOnlyKeys = {
                    setOf(LocalPaymentCorrectionCodec.COMMAND, LocalPaymentCorrectionCodecV2.COMMAND) to
                        setOf(LocalPaymentCorrectionCodec.QUERY)
                },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.CUSTOMER_RECEIPTS,
                allowsAction = { it == LocalAction.RETAIL_CUSTOMER_RECEIPT },
                validateWorkflow = ::requireCustomerReceiptWorkflow,
                validateIntent = { _, intent -> requireCustomerReceiptIntent(intent) },
                validateRead = { _, request -> requireCustomerReceiptRead(request) },
                validateMutation = { _, action, request -> customerReceiptRequest(action, request) },
                validateOriginal = { _, entry -> savedCustomerReceiptRequest(entry) },
                directoryOnlyKeys = {
                    setOf(LocalRetailCustomerReceiptCodec.COMMAND) to setOf(LocalRetailCustomerReceiptReadCodec.QUERY)
                },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.INVOICE_CAPTURE,
                allowsAction = { it == LocalAction.SUPPLIER_INVOICE_CAPTURE },
                validateWorkflow = ::requireInvoiceReadWorkflow,
                validateReferences = ::requireInvoiceCaptureReferences,
                validateIntent = { _, intent -> requireInvoiceCaptureIntent(intent) },
                validateRead = { _, request -> requireInvoiceCaptureRead(request) },
                validateMutation = { _, action, request -> invoiceCaptureRequest(action, request) },
                validateOriginal = { _, entry ->
                    invoiceCaptureRequest(entry.localAction, entry.request())
                    savedSupplierInvoiceCaptureRequest(entry)
                },
                directoryOnlyKeys = { invoiceCaptureCommands to invoiceCaptureReads },
            ),
            LocalWorkflowProfilePolicy(
                profile = LocalMasterRpcWorkflowProfile.INVOICE_MATCHING,
                allowsAction = { it == LocalAction.SUPPLIER_INVOICE_MATCH_RECOGNIZE },
                validateWorkflow = ::requireInvoiceReadWorkflow,
                validateIntent = { _, intent -> requireInvoiceMatchingIntent(intent) },
                validateRead = { _, request -> requireInvoiceMatchingRead(request) },
                validateMutation = { _, action, request -> invoiceMatchingRequest(action, request) },
                validateOriginal = { _, entry ->
                    invoiceMatchingRequest(entry.localAction, entry.request())
                    savedCapturedInvoiceMatchRequest(entry)
                },
                directoryOnlyKeys = { invoiceMatchingCommands to invoiceMatchingReads },
            ),
        ).associateBy { it.profile }

        fun forProfile(profile: LocalMasterRpcWorkflowProfile): LocalWorkflowProfilePolicy =
            byProfile.getValue(profile)
    }
}
