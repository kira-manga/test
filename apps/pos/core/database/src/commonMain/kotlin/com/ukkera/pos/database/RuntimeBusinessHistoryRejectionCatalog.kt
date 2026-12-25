package com.ukkera.pos.database

import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SelfOwnedNativeHistoryReadSession

/** Closed catalog of all 16 historical command-rejection families.
 * Each family carries its exact frozen wire/change/device/cold/outcome metadata so
 * business-join, scanner, and employee-enrollment code share one single source of truth. */
internal enum class RuntimeHistoryRejectionFamily(
    val tag: String,
    val capturedChanges: Int,
    val employeeRequiresCohostDevice: Boolean = true,
    val supportsColdStore: Boolean = false,
    val supportsFoundingAdditionalDevice: Boolean = false,
    val checksOutcomeBeforeIdentity: Boolean = true,
    val checksIdentityOutcome: Boolean = true,
    val joinsRejectionSources: Boolean = true,
) {
    SUPERVISOR_REVIEW("supervisor-review", RuntimeHistoricalSupervisorReviewProfile.CAPTURED_CHANGES,
        employeeRequiresCohostDevice = false, supportsFoundingAdditionalDevice = true, checksOutcomeBeforeIdentity = false),
    PURCHASING_POLICY("purchasing-policy", RuntimeHistoricalPurchasingPolicyRejectionProfile.CAPTURED_CHANGES),
    ORDER_REASSIGNMENT("order-reassignment", RuntimeHistoricalOrderReassignmentRejectionProfile.CAPTURED_CHANGES),
    NORMALIZED_STOCK("normalized-stock", RuntimeHistoricalNormalizedStockRejectionProfile.CAPTURED_CHANGES,
        employeeRequiresCohostDevice = false),
    OPENING_SUPPLIER_OBLIGATION("opening-supplier-obligation", RuntimeHistoricalOpeningSupplierObligationRejectionProfile.CAPTURED_CHANGES),
    INVOICE_CAPTURE("invoice-capture", RuntimeHistoricalInvoiceCaptureRejectionProfile.CAPTURED_CHANGES,
        checksIdentityOutcome = false, joinsRejectionSources = false),
    CAPTURED_INVOICE_MATCH("captured-invoice-match", RuntimeHistoricalCapturedInvoiceMatchRejectionProfile.CAPTURED_CHANGES,
        checksIdentityOutcome = false),
    BRANCH_ACTIVITY_ACTIVATION("branch-activity-activation", RuntimeHistoricalBranchActivityActivationRejectionProfile.CAPTURED_CHANGES),
    FLOOR_CONFIGURATION("floor-configuration", RuntimeHistoricalFloorConfigurationRejectionProfile.CAPTURED_CHANGES),
    CONFIGURATION("configuration", RuntimeHistoricalConfigurationRejectionProfile.CAPTURED_CHANGES,
        employeeRequiresCohostDevice = false),
    RETURN_RIGHTS_ACTIVATION("return-rights-activation", RuntimeHistoricalReturnRightsActivationRejectionProfile.CAPTURED_CHANGES),
    RETAIL_CUSTOMER_RECEIPT("retail-customer-receipt", RuntimeHistoricalRetailCustomerReceiptRejectionProfile.CAPTURED_CHANGES),
    FOOD_CHECK("food-check", RuntimeHistoricalFoodCheckRejectionProfile.CAPTURED_CHANGES),
    FOOD_PAYMENT("food-payment", RuntimeHistoricalFoodPaymentRejectionProfile.CAPTURED_CHANGES,
        supportsColdStore = true),
    RETURN_CASE_QUALIFICATION("return-case-qualification", RuntimeHistoricalReturnCaseQualificationRejectionProfile.CAPTURED_CHANGES),
    RETURN_STOCK_DISPOSITION("return-stock-disposition", RuntimeHistoricalReturnStockDispositionRejectionProfile.CAPTURED_CHANGES);

    companion object {
        val CLOSED_CHANGE_COUNTS: Set<Int> = entries.map { it.capturedChanges }.toSet()
    }
}

/** Single typed rejection capture replacing 33 nullable profile/proof fields and
 * O(N^2) mutual-exclusion checks in CommandCapture. Mutual exclusion across all 16
 * rejection families is enforced by the Kotlin type system. */
internal sealed interface RuntimeCapturedRejection {
    val family: RuntimeHistoryRejectionFamily

    internal class SupervisorReview(
        val profile: RuntimeHistoricalSupervisorReviewProfile,
        val employeeProof: RuntimeEmployeeSupervisorReviewHistoryAuthorization? = null,
        val foundingAdditionalProof: RuntimeFoundingAdditionalDeviceSupervisorReviewHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.SUPERVISOR_REVIEW }
    internal class PurchasingPolicy(
        val profile: RuntimeHistoricalPurchasingPolicyRejectionProfile,
        val employeeProof: RuntimeEmployeePurchasingPolicyRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.PURCHASING_POLICY }
    internal class OrderReassignment(
        val profile: RuntimeHistoricalOrderReassignmentRejectionProfile,
        val employeeProof: RuntimeEmployeeOrderReassignmentRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.ORDER_REASSIGNMENT }
    internal class NormalizedStock(
        val profile: RuntimeHistoricalNormalizedStockRejectionProfile,
        val employeeProof: RuntimeEmployeeNormalizedStockRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.NORMALIZED_STOCK }
    internal class OpeningSupplierObligation(
        val profile: RuntimeHistoricalOpeningSupplierObligationRejectionProfile,
        val employeeProof: RuntimeEmployeeOpeningSupplierObligationRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.OPENING_SUPPLIER_OBLIGATION }
    internal class InvoiceCapture(
        val profile: RuntimeHistoricalInvoiceCaptureRejectionProfile,
        val employeeProof: RuntimeEmployeeInvoiceCaptureRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.INVOICE_CAPTURE }
    internal class CapturedInvoiceMatch(
        val profile: RuntimeHistoricalCapturedInvoiceMatchRejectionProfile,
        val employeeProof: RuntimeEmployeeCapturedInvoiceMatchRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.CAPTURED_INVOICE_MATCH }
    internal class BranchActivityActivation(
        val profile: RuntimeHistoricalBranchActivityActivationRejectionProfile,
        val employeeProof: RuntimeEmployeeBranchActivityActivationRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.BRANCH_ACTIVITY_ACTIVATION }
    internal class FloorConfiguration(
        val profile: RuntimeHistoricalFloorConfigurationRejectionProfile,
        val employeeProof: RuntimeEmployeeFloorConfigurationRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.FLOOR_CONFIGURATION }
    internal class Configuration(
        val profile: RuntimeHistoricalConfigurationRejectionSelector,
        val employeeProof: RuntimeEmployeeConfigurationRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.CONFIGURATION }
    internal class ReturnRightsActivation(
        val profile: RuntimeHistoricalReturnRightsActivationRejectionProfile,
        val employeeProof: RuntimeEmployeeReturnRightsActivationRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.RETURN_RIGHTS_ACTIVATION }
    internal class RetailCustomerReceipt(
        val profile: RuntimeHistoricalRetailCustomerReceiptRejectionProfile,
        val employeeProof: RuntimeEmployeeRetailCustomerReceiptRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.RETAIL_CUSTOMER_RECEIPT }
    internal class FoodCheck(
        val profile: RuntimeHistoricalFoodCheckRejectionProfile,
        val employeeProof: RuntimeEmployeeFoodCheckRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.FOOD_CHECK }
    internal class FoodPayment(
        val profile: RuntimeHistoricalFoodPaymentRejectionProfile,
        val employeeProof: RuntimeEmployeeFoodPaymentRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.FOOD_PAYMENT }
    internal class ReturnCaseQualification(
        val profile: RuntimeHistoricalReturnCaseQualificationRejectionProfile,
        val employeeProof: RuntimeEmployeeReturnCaseQualificationRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.RETURN_CASE_QUALIFICATION }
    internal class ReturnStockDisposition(
        val profile: RuntimeHistoricalReturnStockDispositionRejectionProfile,
        val employeeProof: RuntimeEmployeeReturnStockDispositionRejectionHistoryAuthorization? = null,
    ) : RuntimeCapturedRejection { override val family get() = RuntimeHistoryRejectionFamily.RETURN_STOCK_DISPOSITION }

    val command: CommandKey get() = when (this) {
        is SupervisorReview -> profile.command
        is PurchasingPolicy -> profile.command
        is OrderReassignment -> profile.command
        is NormalizedStock -> profile.command
        is OpeningSupplierObligation -> profile.command
        is InvoiceCapture -> profile.command
        is CapturedInvoiceMatch -> profile.command
        is BranchActivityActivation -> profile.command
        is FloorConfiguration -> profile.command
        is Configuration -> profile.command
        is ReturnRightsActivation -> profile.command
        is RetailCustomerReceipt -> profile.command
        is FoodCheck -> profile.command
        is FoodPayment -> profile.command
        is ReturnCaseQualification -> profile.command
        is ReturnStockDisposition -> profile.command
    }

    val hasEmployeeProof: Boolean get() = when (this) {
        is SupervisorReview -> employeeProof != null
        is PurchasingPolicy -> employeeProof != null
        is OrderReassignment -> employeeProof != null
        is NormalizedStock -> employeeProof != null
        is OpeningSupplierObligation -> employeeProof != null
        is InvoiceCapture -> employeeProof != null
        is CapturedInvoiceMatch -> employeeProof != null
        is BranchActivityActivation -> employeeProof != null
        is FloorConfiguration -> employeeProof != null
        is Configuration -> employeeProof != null
        is ReturnRightsActivation -> employeeProof != null
        is RetailCustomerReceipt -> employeeProof != null
        is FoodCheck -> employeeProof != null
        is FoodPayment -> employeeProof != null
        is ReturnCaseQualification -> employeeProof != null
        is ReturnStockDisposition -> employeeProof != null
    }

    val hasFoundingAdditionalProof: Boolean get() = this is SupervisorReview && foundingAdditionalProof != null

    fun matchesCapture(header: RuntimeHistoryEventHeaderV2, employee: RuntimeCommandAuthorizationEvidenceV1): Boolean = when (this) {
        is SupervisorReview -> profile.matches(header, employee) || profile.matchesApplicationRefusal(header, employee)
        is PurchasingPolicy -> profile.matches(header, employee)
        is OrderReassignment -> profile.matches(header, employee)
        is NormalizedStock -> profile.matches(header, employee)
        is OpeningSupplierObligation -> profile.matches(header, employee)
        is InvoiceCapture -> profile.matches(header, employee)
        is CapturedInvoiceMatch -> profile.matches(header, employee)
        is BranchActivityActivation -> profile.matches(header, employee)
        is FloorConfiguration -> profile.matches(header, employee)
        is Configuration -> profile.matches(header, employee)
        is ReturnRightsActivation -> profile.matches(header, employee)
        is RetailCustomerReceipt -> profile.matches(header, employee)
        is FoodCheck -> profile.matches(header, employee)
        is FoodPayment -> profile.matches(header, employee)
        is ReturnCaseQualification -> profile.matches(header, employee)
        is ReturnStockDisposition -> profile.matches(header, employee)
    }

    fun matchesCaptureDependencies(header: RuntimeHistoryEventHeaderV2, employee: RuntimeCommandAuthorizationEvidenceV1, dependencies: ByteArray): Boolean =
        if (this is FoodCheck) profile.hasMarker(header, employee, dependencies) else true

    fun matchesProof(employee: RuntimeCommandAuthorizationEvidenceV1): Boolean = when (this) {
        is SupervisorReview -> (employeeProof == null || foundingAdditionalProof == null) &&
            (employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee) &&
            (foundingAdditionalProof == null || foundingAdditionalProof.profile == profile && foundingAdditionalProof.evidence === employee)
        is PurchasingPolicy -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is OrderReassignment -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is NormalizedStock -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is OpeningSupplierObligation -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is InvoiceCapture -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is CapturedInvoiceMatch -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is BranchActivityActivation -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is FloorConfiguration -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is Configuration -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is ReturnRightsActivation -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is RetailCustomerReceipt -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is FoodCheck -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is FoodPayment -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is ReturnCaseQualification -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
        is ReturnStockDisposition -> employeeProof == null || employeeProof.profile == profile && employeeProof.evidence === employee
    }

    fun acceptsOutcome(header: RuntimeHistoryEventHeaderV2, employee: RuntimeCommandAuthorizationEvidenceV1, outcome: String): Boolean = when (this) {
        is SupervisorReview -> profile.acceptsCapturedRejection(header, employee, outcome)
        is PurchasingPolicy -> outcome in profile.rejectionCodes
        is OrderReassignment -> outcome in profile.rejectionCodes
        is NormalizedStock -> outcome in profile.rejectionCodes
        is OpeningSupplierObligation -> outcome in profile.rejectionCodes
        is InvoiceCapture -> outcome in profile.rejectionCodes
        is CapturedInvoiceMatch -> outcome in profile.rejectionCodes
        is BranchActivityActivation -> outcome in profile.rejectionCodes
        is FloorConfiguration -> outcome in profile.rejectionCodes
        is Configuration -> profile.acceptsRejection(employee, outcome)
        is ReturnRightsActivation -> outcome in profile.rejectionCodes
        is RetailCustomerReceipt -> outcome == profile.rejectionCode
        is FoodCheck -> outcome in profile.rejectionCodes
        is FoodPayment -> profile.acceptsRejection(outcome)
        is ReturnCaseQualification -> outcome == profile.rejectionCode
        is ReturnStockDisposition -> outcome == profile.rejectionCode
    }

    fun auditOutcome(header: RuntimeHistoryEventHeaderV2, employee: RuntimeCommandAuthorizationEvidenceV1, original: RetainedOriginalV2): String? = when (this) {
        is FoodPayment -> profile.rejectionCode
        is RetailCustomerReceipt -> profile.rejectionCode
        is ReturnCaseQualification -> profile.rejectionCode
        is ReturnStockDisposition -> profile.rejectionCode
        else -> if (!family.checksIdentityOutcome) null else {
            val retained = (original as? RetainedOriginalV2.Legacy)?.evidence ?: runtimeHistoryMalformed()
            historyShapeV2(acceptsOutcome(header, employee, retained.code))
            retained.code
        }
    }

    fun requireLegacyRejection(header: RuntimeHistoryEventHeaderV2, employee: RuntimeCommandAuthorizationEvidenceV1, retained: RetainedCommandEvidence, mutationCount: Int) {
        historyShapeV2(!retained.committed && acceptsOutcome(header, employee, retained.code) && retained.command == command &&
            retained.nativeOriginalProvenance == null && retained.aggregateWrites.isEmpty() && retained.claimChanges.isEmpty() &&
            retained.jobs.isEmpty() && mutationCount == family.capturedChanges)
    }

    fun bindProof(session: SelfOwnedNativeHistoryReadSession, header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest) = when (this) {
        is SupervisorReview -> { employeeProof?.bind(session, header, eventDigest); foundingAdditionalProof?.bind(session, header, eventDigest) }
        is PurchasingPolicy -> employeeProof?.bind(session, header, eventDigest)
        is OrderReassignment -> employeeProof?.bind(session, header, eventDigest)
        is NormalizedStock -> employeeProof?.bind(session, header, eventDigest)
        is OpeningSupplierObligation -> employeeProof?.bind(session, header, eventDigest)
        is InvoiceCapture -> employeeProof?.bind(session, header, eventDigest)
        is CapturedInvoiceMatch -> employeeProof?.bind(session, header, eventDigest)
        is BranchActivityActivation -> employeeProof?.bind(session, header, eventDigest)
        is FloorConfiguration -> employeeProof?.bind(session, header, eventDigest)
        is Configuration -> employeeProof?.bind(session, header, eventDigest)
        is ReturnRightsActivation -> employeeProof?.bind(session, header, eventDigest)
        is RetailCustomerReceipt -> employeeProof?.bind(session, header, eventDigest)
        is FoodCheck -> employeeProof?.bind(session, header, eventDigest)
        is FoodPayment -> employeeProof?.bind(session, header, eventDigest)
        is ReturnCaseQualification -> employeeProof?.bind(session, header, eventDigest)
        is ReturnStockDisposition -> employeeProof?.bind(session, header, eventDigest)
    }.let { Unit }

    fun requireCapturedProof(session: SelfOwnedNativeHistoryReadSession, header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest, employee: RuntimeCommandAuthorizationEvidenceV1) = when (this) {
        is SupervisorReview -> { employeeProof?.requireCaptured(session, header, eventDigest, employee); foundingAdditionalProof?.requireCaptured(session, header, eventDigest, employee) }
        is PurchasingPolicy -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is OrderReassignment -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is NormalizedStock -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is OpeningSupplierObligation -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is InvoiceCapture -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is CapturedInvoiceMatch -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is BranchActivityActivation -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is FloorConfiguration -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is Configuration -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is ReturnRightsActivation -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is RetailCustomerReceipt -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is FoodCheck -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is FoodPayment -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is ReturnCaseQualification -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
        is ReturnStockDisposition -> employeeProof?.requireCaptured(session, header, eventDigest, employee)
    }.let { Unit }

    fun markJoinedProof(session: SelfOwnedNativeHistoryReadSession, header: RuntimeHistoryEventHeaderV2, eventDigest: PayloadDigest, employee: RuntimeCommandAuthorizationEvidenceV1) = when (this) {
        is SupervisorReview -> { employeeProof?.markJoined(session, header, eventDigest, employee); foundingAdditionalProof?.markJoined(session, header, eventDigest, employee) }
        is PurchasingPolicy -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is OrderReassignment -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is NormalizedStock -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is OpeningSupplierObligation -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is InvoiceCapture -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is CapturedInvoiceMatch -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is BranchActivityActivation -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is FloorConfiguration -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is Configuration -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is ReturnRightsActivation -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is RetailCustomerReceipt -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is FoodCheck -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is FoodPayment -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is ReturnCaseQualification -> employeeProof?.markJoined(session, header, eventDigest, employee)
        is ReturnStockDisposition -> employeeProof?.markJoined(session, header, eventDigest, employee)
    }.let { Unit }

    fun clearProof() = when (this) {
        is SupervisorReview -> { employeeProof?.clear(); foundingAdditionalProof?.clear() }
        is PurchasingPolicy -> employeeProof?.clear()
        is OrderReassignment -> employeeProof?.clear()
        is NormalizedStock -> employeeProof?.clear()
        is OpeningSupplierObligation -> employeeProof?.clear()
        is InvoiceCapture -> employeeProof?.clear()
        is CapturedInvoiceMatch -> employeeProof?.clear()
        is BranchActivityActivation -> employeeProof?.clear()
        is FloorConfiguration -> employeeProof?.clear()
        is Configuration -> employeeProof?.clear()
        is ReturnRightsActivation -> employeeProof?.clear()
        is RetailCustomerReceipt -> employeeProof?.clear()
        is FoodCheck -> employeeProof?.clear()
        is FoodPayment -> employeeProof?.clear()
        is ReturnCaseQualification -> employeeProof?.clear()
        is ReturnStockDisposition -> employeeProof?.clear()
    }.let { Unit }

    companion object {
        /** Match a COMMAND_REJECT candidate in the exact frozen family priority order. */
        fun matchFoundingCandidate(
            header: RuntimeHistoryEventHeaderV2,
            command: RuntimeCommandAuthorizationEvidenceV1,
            dependencies: ByteArray,
        ): RuntimeCapturedRejection? {
            val key = CommandKey(command.commandName, command.commandVersion)
            RuntimeHistoricalSupervisorReviewProfile.fromCommand(key)?.let { p -> if (p.matches(header, command) || p.matchesApplicationRefusal(header, command)) return SupervisorReview(p) }
            RuntimeHistoricalPurchasingPolicyRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return PurchasingPolicy(p) }
            RuntimeHistoricalOrderReassignmentRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return OrderReassignment(p) }
            RuntimeHistoricalNormalizedStockRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return NormalizedStock(p) }
            RuntimeHistoricalOpeningSupplierObligationRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return OpeningSupplierObligation(p) }
            RuntimeHistoricalInvoiceCaptureRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return InvoiceCapture(p) }
            RuntimeHistoricalCapturedInvoiceMatchRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return CapturedInvoiceMatch(p) }
            RuntimeHistoricalBranchActivityActivationRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return BranchActivityActivation(p) }
            RuntimeHistoricalFloorConfigurationRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return FloorConfiguration(p) }
            RuntimeHistoricalConfigurationRejectionSelector.fromCommand(key)?.let { p -> if (p.matches(header, command)) return Configuration(p) }
            RuntimeHistoricalReturnRightsActivationRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return ReturnRightsActivation(p) }
            RuntimeHistoricalRetailCustomerReceiptRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return RetailCustomerReceipt(p) }
            RuntimeHistoricalFoodCheckRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command) && p.hasMarker(header, command, dependencies)) return FoodCheck(p) }
            RuntimeHistoricalFoodPaymentRejectionProfile.fromEvidence(command)?.let { p -> if (p.matches(header, command)) return FoodPayment(p) }
            RuntimeHistoricalReturnCaseQualificationRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return ReturnCaseQualification(p) }
            RuntimeHistoricalReturnStockDispositionRejectionProfile.fromCommand(key)?.let { p -> if (p.matches(header, command)) return ReturnStockDisposition(p) }
            return null
        }
    }
}

/** Indexed event/mutation counter ledger for all 16 rejection families across original,
 * enrolled-employee, and founding-additional-device lanes. */
internal class RejectionLedger {
    private val count = RuntimeHistoryRejectionFamily.entries.size
    private val origEvents = LongArray(count)
    private val origMutations = LongArray(count)
    private val empEvents = LongArray(count)
    private val empMutations = LongArray(count)
    private val addEvents = LongArray(count)
    private val addMutations = LongArray(count)

    fun recordOriginal(family: RuntimeHistoryRejectionFamily, mutations: Long) {
        val i = family.ordinal
        origEvents[i] = historyAddV2(origEvents[i], 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
        origMutations[i] = historyAddV2(origMutations[i], mutations, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }
    fun recordEmployee(family: RuntimeHistoryRejectionFamily, mutations: Long) {
        val i = family.ordinal
        empEvents[i] = historyAddV2(empEvents[i], 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
        empMutations[i] = historyAddV2(empMutations[i], mutations, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }
    fun recordFoundingAdditional(family: RuntimeHistoryRejectionFamily, mutations: Long) {
        val i = family.ordinal
        addEvents[i] = historyAddV2(addEvents[i], 1L, RuntimeHistoryProfileV2.MAX_MUTATIONS)
        addMutations[i] = historyAddV2(addMutations[i], mutations, RuntimeHistoryProfileV2.MAX_MUTATIONS)
    }
    fun originalEvents(family: RuntimeHistoryRejectionFamily): Long = origEvents[family.ordinal]
    fun originalMutations(family: RuntimeHistoryRejectionFamily): Long = origMutations[family.ordinal]
    fun employeeEvents(family: RuntimeHistoryRejectionFamily): Long = empEvents[family.ordinal]
    fun employeeMutations(family: RuntimeHistoryRejectionFamily): Long = empMutations[family.ordinal]
    fun foundingAdditionalEvents(family: RuntimeHistoryRejectionFamily): Long = addEvents[family.ordinal]
    fun foundingAdditionalMutations(family: RuntimeHistoryRejectionFamily): Long = addMutations[family.ordinal]
    fun totalEvents(family: RuntimeHistoryRejectionFamily): Long = origEvents[family.ordinal] + empEvents[family.ordinal] + addEvents[family.ordinal]
    fun totalMutations(family: RuntimeHistoryRejectionFamily): Long = origMutations[family.ordinal] + empMutations[family.ordinal] + addMutations[family.ordinal]
    val allEvents: Long get() = (0 until count).sumOf { origEvents[it] + empEvents[it] + addEvents[it] }
    val allMutations: Long get() = (0 until count).sumOf { origMutations[it] + empMutations[it] + addMutations[it] }
    fun clear() { origEvents.fill(0L); origMutations.fill(0L); empEvents.fill(0L); empMutations.fill(0L); addEvents.fill(0L); addMutations.fill(0L) }
}

// Compatibility projections on CommandCapture for untouched sibling callers (e.g. RuntimeHistoryBusinessProducer).
internal val RuntimeBusinessHistoryJoin.CommandCapture.supervisorReview get() = (rejection as? RuntimeCapturedRejection.SupervisorReview)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeSupervisorReview get() = (rejection as? RuntimeCapturedRejection.SupervisorReview)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.foundingAdditionalSupervisorReview get() = (rejection as? RuntimeCapturedRejection.SupervisorReview)?.foundingAdditionalProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.purchasingPolicyRejection get() = (rejection as? RuntimeCapturedRejection.PurchasingPolicy)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeePurchasingPolicyRejection get() = (rejection as? RuntimeCapturedRejection.PurchasingPolicy)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.orderReassignmentRejection get() = (rejection as? RuntimeCapturedRejection.OrderReassignment)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeOrderReassignmentRejection get() = (rejection as? RuntimeCapturedRejection.OrderReassignment)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.normalizedStockRejection get() = (rejection as? RuntimeCapturedRejection.NormalizedStock)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeNormalizedStockRejection get() = (rejection as? RuntimeCapturedRejection.NormalizedStock)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.openingSupplierObligationRejection get() = (rejection as? RuntimeCapturedRejection.OpeningSupplierObligation)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeOpeningSupplierObligationRejection get() = (rejection as? RuntimeCapturedRejection.OpeningSupplierObligation)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.invoiceCaptureRejection get() = (rejection as? RuntimeCapturedRejection.InvoiceCapture)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeInvoiceCaptureRejection get() = (rejection as? RuntimeCapturedRejection.InvoiceCapture)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.capturedInvoiceMatchRejection get() = (rejection as? RuntimeCapturedRejection.CapturedInvoiceMatch)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeCapturedInvoiceMatchRejection get() = (rejection as? RuntimeCapturedRejection.CapturedInvoiceMatch)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.branchActivityActivationRejection get() = (rejection as? RuntimeCapturedRejection.BranchActivityActivation)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeBranchActivityActivationRejection get() = (rejection as? RuntimeCapturedRejection.BranchActivityActivation)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.floorConfigurationRejection get() = (rejection as? RuntimeCapturedRejection.FloorConfiguration)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeFloorConfigurationRejection get() = (rejection as? RuntimeCapturedRejection.FloorConfiguration)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.configurationRejection get() = (rejection as? RuntimeCapturedRejection.Configuration)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeConfigurationRejection get() = (rejection as? RuntimeCapturedRejection.Configuration)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.returnRightsActivationRejection get() = (rejection as? RuntimeCapturedRejection.ReturnRightsActivation)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeReturnRightsActivationRejection get() = (rejection as? RuntimeCapturedRejection.ReturnRightsActivation)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.retailCustomerReceiptRejection get() = (rejection as? RuntimeCapturedRejection.RetailCustomerReceipt)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeRetailCustomerReceiptRejection get() = (rejection as? RuntimeCapturedRejection.RetailCustomerReceipt)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.foodCheckRejection get() = (rejection as? RuntimeCapturedRejection.FoodCheck)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeFoodCheckRejection get() = (rejection as? RuntimeCapturedRejection.FoodCheck)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.foodPaymentRejection get() = (rejection as? RuntimeCapturedRejection.FoodPayment)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeFoodPaymentRejection get() = (rejection as? RuntimeCapturedRejection.FoodPayment)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.returnCaseQualificationRejection get() = (rejection as? RuntimeCapturedRejection.ReturnCaseQualification)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeReturnCaseQualificationRejection get() = (rejection as? RuntimeCapturedRejection.ReturnCaseQualification)?.employeeProof
internal val RuntimeBusinessHistoryJoin.CommandCapture.returnStockDispositionRejection get() = (rejection as? RuntimeCapturedRejection.ReturnStockDisposition)?.profile
internal val RuntimeBusinessHistoryJoin.CommandCapture.employeeReturnStockDispositionRejection get() = (rejection as? RuntimeCapturedRejection.ReturnStockDisposition)?.employeeProof
