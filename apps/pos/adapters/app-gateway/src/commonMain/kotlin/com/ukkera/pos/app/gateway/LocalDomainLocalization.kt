package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalFoodConfigurationActivity
import com.ukkera.pos.app.LocalFoodConfigurationChannel
import com.ukkera.pos.app.LocalServiceProblem
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.catalog.store.LocalBasisKindV1
import com.ukkera.pos.catalog.store.LocalBulkOpeningBatchStatusV1
import com.ukkera.pos.catalog.store.LocalBulkOpeningRefusalV1
import com.ukkera.pos.catalog.store.LocalExternalTenderKindV1
import com.ukkera.pos.catalog.store.LocalPurchaseRequisitionStatusV1
import com.ukkera.pos.catalog.store.LocalSupplierReturnClaimOutcomeV1
import com.ukkera.pos.catalog.store.LocalSupplierReturnCustodyBasisV1
import com.ukkera.pos.catalog.store.LocalSupplierReturnStatusV1
import com.ukkera.pos.catalog.store.LocalTrackingV1
import com.ukkera.pos.inventory.StockCustody
import com.ukkera.pos.inventory.StockSafety
import com.ukkera.pos.inventory.store.LocalInterBranchResultKind
import com.ukkera.pos.inventory.store.LocalReceiptDisposition
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockResultKind
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.CollectionStatus
import com.ukkera.pos.sales.ExternalTenderKind
import com.ukkera.pos.sales.FoodCollectionStatus
import com.ukkera.pos.sales.FoodFulfillmentStatus
import com.ukkera.pos.sales.FoodPreparationStatus
import com.ukkera.pos.sales.FoodStationStatus
import com.ukkera.pos.sales.RefundStatus
import com.ukkera.pos.sales.SafeFloatStatus
import com.ukkera.pos.sales.SafeTransferStatus
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.sales.store.LocalFoodPaymentPendingReason
import com.ukkera.pos.sales.store.LocalFoodRefundPendingReason
import com.ukkera.pos.sales.store.LocalFulfillmentChannelV1
import com.ukkera.pos.sales.store.LocalRetailCustomerReceiptRefusalV1
import com.ukkera.pos.sales.store.LocalSafeFloatStatusV1
import com.ukkera.pos.sales.store.LocalSalesAction
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.sales.store.LocalSalesUnavailable

internal fun yesNoText(value: Boolean): LocalText =
    if (value) text("Yes", "نعم") else text("No", "لا")

internal fun absentText(): LocalText =
    text("Not set", "غير محدد")

internal fun stockFailureText(failure: LocalStockFailure): LocalText = when (failure) {
    LocalStockFailure.MALFORMED -> text(
        "The stock request is incomplete or formatted incorrectly.",
        "طلب المخزون غير مكتمل أو بصيغة غير صحيحة.",
    )
    LocalStockFailure.NON_CANONICAL -> text(
        "The stock request could not be verified in standard format. Please refresh and try again.",
        "تعذر التحقق من صيغة طلب المخزون. يرجى التحديث وإعادة المحاولة.",
    )
    LocalStockFailure.BOUND_EXCEEDED -> text(
        "This stock operation exceeds the allowed size limit.",
        "تتجاوز عملية المخزون هذه الحد الأقصى المسموح به.",
    )
    LocalStockFailure.STORAGE_INCONSISTENT -> text(
        "Stock storage data could not be verified consistently. Please contact a manager.",
        "تعذر التحقق من اتساق بيانات تخزين المخزون. يرجى مراجعة المدير.",
    )
    LocalStockFailure.PRODUCER_UNAVAILABLE -> text(
        "The stock recording service is temporarily unavailable.",
        "خدمة تسجيل المخزون غير متاحة مؤقتًا.",
    )
    LocalStockFailure.AUTHORITY_UNAVAILABLE -> text(
        "You do not have permission or an active authorization for this stock action.",
        "لا تملك الصلاحية أو التفويض النشط لتنفيذ إجراء المخزون هذا.",
    )
    LocalStockFailure.WRONG_SCOPE -> text(
        "This stock item belongs to a different branch or company.",
        "هذا الصنف المخزني يتبع فرعًا أو شركة أخرى.",
    )
    LocalStockFailure.STALE_REVISION -> text(
        "Stock data changed since it was last loaded (revision conflict). Please refresh and try again.",
        "تغيّرت بيانات المخزون منذ آخر تحميل. يرجى التحديث وإعادة المحاولة.",
    )
    LocalStockFailure.SOURCE_ALREADY_USED -> text(
        "This stock reference or source has already been used.",
        "تم استخدام مرجع أو مصدر المخزون هذا مسبقًا.",
    )
    LocalStockFailure.STOCK_MISSING -> text(
        "Not enough stock available for this item.",
        "لا يتوفر مخزون كافٍ لهذا الصنف.",
    )
    LocalStockFailure.ITEM_UNAVAILABLE -> text(
        "This catalog item is unavailable or inactive.",
        "هذا الصنف غير متاح أو غير نشط في الكتالوج.",
    )
    LocalStockFailure.WAREHOUSE_UNAVAILABLE -> text(
        "The selected warehouse is unavailable or inactive.",
        "المخزن المحدد غير متاح أو غير نشط.",
    )
    LocalStockFailure.BASIS_UNAVAILABLE -> text(
        "The approved receiving basis is not available.",
        "أساس الاستلام المعتمد غير متاح.",
    )
    LocalStockFailure.BASIS_EXPIRED -> text(
        "The approved receiving basis has expired.",
        "انتهت صلاحية أساس الاستلام المعتمد.",
    )
    LocalStockFailure.ALLOWANCE_EXCEEDED -> text(
        "The entered quantity or value exceeds the approved receiving allowance.",
        "تتجاوز الكمية أو القيمة المدخلة الحد المعتمد للاستلام.",
    )
    LocalStockFailure.INVALID_QUANTITY -> text(
        "The entered quantity is not valid for this stock operation.",
        "الكمية المدخلة غير صالحة لعملية المخزون هذه.",
    )
    LocalStockFailure.INVALID_UNIT -> text(
        "The selected unit of measure is not valid for this item.",
        "وحدة القياس المحددة غير صالحة لهذا الصنف.",
    )
    LocalStockFailure.INVALID_LOT -> text(
        "Batch / lot details are required for this item.",
        "يجب إدخال بيانات التشغيلة أو الصلاحية لهذا الصنف.",
    )
    LocalStockFailure.SERIAL_WORKFLOW_REQUIRED -> text(
        "This item is tracked by serial number and requires serial-level handling.",
        "هذا الصنف متتبَّع بالرقم التسلسلي ويتطلب إدخال الأرقام التسلسلية.",
    )
    LocalStockFailure.INSPECTION_REQUIRED -> text(
        "Inspection is required before this stock can be released.",
        "يتطلب هذا المخزون إتمام الفحص قبل إتاحته.",
    )
    LocalStockFailure.INSUFFICIENT_STOCK -> text(
        "Not enough stock available for this item.",
        "لا يتوفر مخزون كافٍ لهذا الصنف.",
    )
    LocalStockFailure.UNSAFE_STOCK -> text(
        "This stock is blocked due to recall, expiry, or pending count review.",
        "هذا المخزون محظور بسبب الاستدعاء أو انتهاء الصلاحية أو مراجعة الجرد.",
    )
    LocalStockFailure.COUNT_REQUIRES_RECOUNT -> text(
        "This stock count requires a recount before posting.",
        "يتطلب هذا الجرد إعادة العد قبل الترحيل.",
    )
    LocalStockFailure.COUNT_SURPLUS_REQUIRES_APPROVAL -> text(
        "A stock count surplus requires manager value approval before posting.",
        "تتطلب زيادة الجرد اعتماد قيمة الزيادة من المدير قبل الترحيل.",
    )
    LocalStockFailure.OPENING_ALREADY_ESTABLISHED -> text(
        "Opening stock has already been established for this item.",
        "تم تسجيل المخزون الافتتاحي لهذا الصنف بالفعل.",
    )
    LocalStockFailure.ORIGINAL_RECEIPT_REQUIRED -> text(
        "An original goods receipt record is required for this operation.",
        "يلزم وجود إذن استلام أصلي لإتمام هذه العملية.",
    )
    LocalStockFailure.UNSUPPORTED_VALUE_LINEAGE -> text(
        "The stock valuation source is not supported for this operation.",
        "مصدر تقييم المخزون غير مدعوم لهذه العملية.",
    )
    LocalStockFailure.INVALID_SERIAL -> text(
        "The entered serial number is invalid or already in use.",
        "الرقم التسلسلي المدخل غير صالح أو مستخدم بالفعل.",
    )
    LocalStockFailure.SERIAL_REGISTRATION_REQUIRED -> text(
        "This serial number must be registered before it can be used.",
        "يجب تسجيل هذا الرقم التسلسلي قبل استخدامه.",
    )
    LocalStockFailure.INVALID_STATE -> text(
        "This stock record is not in a valid state for this action.",
        "سجل المخزون ليس في حالة صالحة لتنفيذ هذا الإجراء.",
    )
}

internal fun salesRuleText(rule: SalesRule): LocalText = when (rule) {
    SalesRule.WRONG_BRANCH -> text(
        "This record belongs to another branch.",
        "هذا السجل يتبع فرعًا آخر.",
    )
    SalesRule.OWNER_REQUIRED -> text(
        "Only the employee who owns this order or cash session can perform this action.",
        "فقط الموظف المسؤول عن هذا الطلب أو الجلسة النقدية يمكنه تنفيذ هذا الإجراء.",
    )
    SalesRule.REVISION_CONFLICT -> text(
        "This record changed since it was last loaded (revision conflict). Please refresh and try again.",
        "تغيّر هذا السجل منذ آخر تحميل. يرجى التحديث وإعادة المحاولة.",
    )
    SalesRule.PERMISSION_DENIED -> text(
        "You do not have permission to perform this action.",
        "لا تملك الصلاحية لتنفيذ هذا الإجراء.",
    )
    SalesRule.INVALID_STATE -> text(
        "This record is not in a valid state for this action.",
        "هذا السجل ليس في حالة صالحة لتنفيذ هذا الإجراء.",
    )
    SalesRule.INVALID_AMOUNT -> text(
        "The entered amount is not valid.",
        "المبلغ المدخل غير صالح.",
    )
    SalesRule.INVALID_EVIDENCE -> text(
        "The supplied confirmation evidence is incomplete or invalid.",
        "بيانات الإثبات المقدمة غير مكتملة أو غير صالحة.",
    )
    SalesRule.DUPLICATE_SOURCE_ALLOCATION -> text(
        "This cash source or allocation is already active or has already been used.",
        "مصدر النقدية أو التخصيص هذا نشط بالفعل أو تم استخدامه مسبقًا.",
    )
    SalesRule.DRAWER_ASSIGNED -> text(
        "This cash drawer is already assigned to another open shift.",
        "هذا الدرج النقدي مخصص بالفعل لوردية مفتوحة أخرى.",
    )
    SalesRule.CUSTODIAN_ASSIGNED -> text(
        "This employee already has an active cash shift open.",
        "لدى هذا الموظف وردية نقدية مفتوحة بالفعل.",
    )
    SalesRule.CUSTODY_UNRESOLVED -> text(
        "There is an unresolved cash balance or safe transfer that must be completed first.",
        "يوجد رصيد نقدي أو تحويل خزنة غير مكتمل يجب تسويته أولًا.",
    )
    SalesRule.INSUFFICIENT_DRAWER_CASH -> text(
        "There is not enough cash in the drawer for this payout.",
        "لا تتوفر نقدية كافية في الدرج لإتمام هذا الصرف.",
    )
    SalesRule.CLOSING_BLOCKED -> text(
        "This cash shift cannot be closed while open orders, pending transfers, or unresolved payments remain.",
        "لا يمكن إغلاق الوردية النقدية مع وجود طلبات مفتوحة أو تحويلات معلقة أو مدفوعات غير محسومة.",
    )
    SalesRule.IMMUTABLE_RECORD -> text(
        "This record is finalized and can no longer be changed.",
        "هذا السجل نهائي ولا يمكن تعديله.",
    )
    SalesRule.PAYABLE_LOCKED -> text(
        "This order is locked for payment and cannot be edited.",
        "هذا الطلب مقفل للدفع ولا يمكن تعديله.",
    )
    SalesRule.HANDOFF_CONFLICT -> text(
        "This order handoff is no longer available or conflicts with another handoff.",
        "تسليم الطلب هذا لم يعد متاحًا أو يتعارض مع تسليم آخر.",
    )
    SalesRule.PAYMENT_UNRESOLVED -> text(
        "An earlier payment or refund attempt is still unresolved and must be resolved first.",
        "توجد محاولة دفع أو استرداد سابقة غير محسومة يجب تسويتها أولًا.",
    )
    SalesRule.INSUFFICIENT_COVERAGE -> text(
        "The recorded payments do not cover the full payable amount.",
        "المدفوعات المسجلة لا تغطي كامل المبلغ المستحق.",
    )
    SalesRule.TENDER_MISMATCH -> text(
        "The selected payment method does not match the recorded payment.",
        "وسيلة الدفع المحددة لا تطابق الدفعة المسجلة.",
    )
    SalesRule.REFERENCE_REQUIRED -> text(
        "An external payment reference is required for this payment method.",
        "يجب إدخال مرجع دفع خارجي لوسيلة الدفع هذه.",
    )
    SalesRule.STOCK_PROOF_MISMATCH -> text(
        "Stock availability changed before checkout completed. Please refresh and try again.",
        "تغيّر توفر المخزون قبل إتمام البيع. يرجى التحديث وإعادة المحاولة.",
    )
    SalesRule.UNSUPPORTED_STOCK_TIMING -> text(
        "This item's stock timing is not supported for this checkout step.",
        "توقيت خصم المخزون لهذا الصنف غير مدعوم في هذه الخطوة.",
    )
    SalesRule.RETURN_ENTITLEMENT_EXHAUSTED -> text(
        "The refundable quantity or value for this sale has already been used.",
        "تم استنفاد الكمية أو القيمة القابلة للاسترجاع لهذا البيع بالفعل.",
    )
    SalesRule.APPROVAL_REQUIRED -> text(
        "Manager approval is required before this action can be completed.",
        "يتطلب هذا الإجراء موافقة المدير قبل إتمامه.",
    )
    SalesRule.PAYLOAD_TOO_LARGE -> text(
        "This request contains too many items or details to process at once.",
        "يحتوي هذا الطلب على عدد كبير جدًا من العناصر لمعالجتها دفعة واحدة.",
    )
    SalesRule.CLOSING_TRANSFER_PENDING -> text(
        "A safe cash transfer is still awaiting confirmation before this shift can close.",
        "لا يزال هناك تحويل نقدي للخزنة بانتظار التأكيد قبل إغلاق الوردية.",
    )
}

internal fun salesUnavailableText(reason: LocalSalesUnavailable): LocalText = when (reason) {
    LocalSalesUnavailable.CAPACITY_REQUIRED -> text(
        "The branch reached its temporary working capacity limit. Please close completed items or try again shortly.",
        "وصل الفرع إلى الحد المؤقت لسعة العمل. يرجى إغلاق العناصر المكتملة أو المحاولة بعد قليل.",
    )
    LocalSalesUnavailable.UNSUPPORTED_ACTIVITY -> text(
        "This operation is not enabled for this branch's business activity.",
        "هذه العملية غير مفعّلة لنشاط هذا الفرع.",
    )
    LocalSalesUnavailable.SOURCE_REQUIRED -> text(
        "Cash handling is not set up for your account yet. Ask a Manager or Owner to enable Cash Handling in Staff & Devices, or open Cash Drawer to finish setup.",
        "لم يتم إعداد التعامل النقدي لحسابك بعد. اطلب من المدير أو المالك تفعيل التعامل النقدي من الموظفين والأجهزة، أو افتح الدرج النقدي لإكمال الإعداد.",
    )
    LocalSalesUnavailable.REVISION_EXHAUSTED -> text(
        "This record reached the maximum number of updates allowed. Please start a new record.",
        "وصل هذا السجل إلى الحد الأقصى لعدد التحديثات المسموح بها. يرجى بدء سجل جديد.",
    )
    LocalSalesUnavailable.PRICE_REQUIRED -> text(
        "No active selling price is configured for this item.",
        "لا يوجد سعر بيع نشط مُعدّ لهذا الصنف.",
    )
    LocalSalesUnavailable.PRICE_CONFLICT -> text(
        "The item's price changed since this order was loaded. Please refresh and try again.",
        "تغيّر سعر الصنف منذ تحميل الطلب. يرجى التحديث وإعادة المحاولة.",
    )
    LocalSalesUnavailable.STOCK_REQUIRED -> text(
        "Insufficient stock available to complete this sale. Check warehouse stock and sales stock routes before retrying.",
        "المخزون المتاح غير كافٍ لإتمام هذا البيع. تحقق من مخزون المخزن ومسارات مخزون المبيعات قبل إعادة المحاولة.",
    )
    LocalSalesUnavailable.OBSERVATION_V2_REQUIRED -> text(
        "This terminal needs to use the updated payment confirmation flow before starting a new payment.",
        "يتطلب هذا الجهاز استخدام مسار تأكيد الدفع المحدّث قبل بدء دفعة جديدة.",
    )
}

internal fun trackingLabel(tracking: LocalTrackingV1): LocalText = when (tracking) {
    LocalTrackingV1.NONE -> text("Not tracked", "دون تتبع مخزني")
    LocalTrackingV1.QUANTITY -> text("Quantity tracked", "تتبع بالكمية")
    LocalTrackingV1.LOT -> text("Batch / lot tracked", "تتبع بالتشغيلة والصلاحية")
    LocalTrackingV1.SERIAL -> text("Serial tracked", "تتبع بالرقم التسلسلي")
}

internal fun basisKindLabel(kind: LocalBasisKindV1): LocalText = when (kind) {
    LocalBasisKindV1.OPENING -> text("Opening stock", "مخزون افتتاحي")
    LocalBasisKindV1.LOCAL_PURCHASE -> text("Local purchase", "شراء محلي")
    LocalBasisKindV1.PURCHASE_ORDER_ALLOCATION -> text("Purchase order allocation", "تخصيص أمر شراء")
}

internal fun bulkOpeningStatusLabel(status: LocalBulkOpeningBatchStatusV1): LocalText = when (status) {
    LocalBulkOpeningBatchStatusV1.IN_PROGRESS -> text("In progress", "قيد التنفيذ")
    LocalBulkOpeningBatchStatusV1.COMPLETED -> text("Completed", "مكتمل")
}

internal fun bulkOpeningRefusalText(reason: LocalBulkOpeningRefusalV1): LocalText = when (reason) {
    LocalBulkOpeningRefusalV1.STOCK_NOT_ACTIVATED -> text("Inventory is not activated yet for this branch.", "المخزون غير مفعّل بعد لهذا الفرع.")
    LocalBulkOpeningRefusalV1.ALREADY_EXISTS -> text("A bulk opening batch with this identifier already exists.", "توجد دفعة افتتاحي بهذا المعرف بالفعل.")
    LocalBulkOpeningRefusalV1.NOT_FOUND -> text("The bulk opening batch could not be found.", "تعذر العثور على دفعة الافتتاحي.")
    LocalBulkOpeningRefusalV1.STALE_REVISION -> text("The bulk opening batch changed since it was last loaded. Please refresh and try again.", "تغيّرت دفعة الافتتاحي منذ آخر تحميل. يرجى التحديث وإعادة المحاولة.")
    LocalBulkOpeningRefusalV1.BASIS_REQUIRED -> text("An approved opening stock basis is required.", "يلزم وجود أساس معتمد للمخزون الافتتاحي.")
    LocalBulkOpeningRefusalV1.BASIS_EXPIRED -> text("The approved opening stock basis has expired.", "انتهت صلاحية أساس المخزون الافتتاحي المعتمد.")
    LocalBulkOpeningRefusalV1.SKU_REQUIRED -> text("One or more items in this batch are missing from the catalog.", "واحد أو أكثر من الأصناف في هذه الدفعة غير موجود في الكتالوج.")
    LocalBulkOpeningRefusalV1.WAREHOUSE_REQUIRED -> text("A valid active warehouse is required.", "يلزم اختيار مخزن نشط صالح.")
    LocalBulkOpeningRefusalV1.EXISTING_STOCK_CONFLICTS_WITH_FIRST_ENTRY -> text("Existing stock already exists for one of these items.", "يوجد مخزون قائم بالفعل لأحد هذه الأصناف.")
    LocalBulkOpeningRefusalV1.ALLOWANCE_ALREADY_USED -> text("This opening stock allowance has already been used.", "تم استخدام سماح المخزون الافتتاحي هذا بالفعل.")
    LocalBulkOpeningRefusalV1.PLANNING_REJECTED -> text("The opening stock plan did not pass validation.", "لم يجتز تخطيط المخزون الافتتاحي التحقق.")
    LocalBulkOpeningRefusalV1.ALREADY_COMPLETE -> text("This bulk opening batch is already complete.", "اكتملت دفعة الافتتاحي هذه بالفعل.")
    LocalBulkOpeningRefusalV1.CHUNK_OUT_OF_ORDER -> text("Opening chunks must be committed in order.", "يجب ترحيل الدفعات الفرعية بالترتيب.")
    LocalBulkOpeningRefusalV1.RECEIPT_VERIFICATION_FAILED -> text("The committed receipt could not be verified for this chunk.", "تعذر التحقق من إذن الاستلام المرحّل لهذه الدفعة الفرعية.")
    LocalBulkOpeningRefusalV1.CAPACITY_REQUIRED -> text("Temporary branch capacity limit reached. Please retry shortly.", "تم بلوغ الحد المؤقت لسعة الفرع. يرجى إعادة المحاولة لاحقًا.")
}

internal fun foodPaymentPendingReasonText(reason: LocalFoodPaymentPendingReason): LocalText = when (reason) {
    LocalFoodPaymentPendingReason.AWAITING_FINANCIAL_APPLICATION -> text(
        "Awaiting accounting application.",
        "بانتظار التطبيق المحاسبي.",
    )
    LocalFoodPaymentPendingReason.SOURCE_UNAVAILABLE -> text(
        "The original payment source could not be verified right now.",
        "تعذر التحقق من مصدر الدفعة الأصلية حاليًا.",
    )
    LocalFoodPaymentPendingReason.ORIGINAL_ATTEMPT_MISMATCH -> text(
        "The recorded confirmation does not match the original payment attempt.",
        "الإفادة المسجلة لا تطابق محاولة الدفع الأصلية.",
    )
    LocalFoodPaymentPendingReason.CURRENT_CUSTODY_REQUIRES_RECONCILIATION -> text(
        "The current cash drawer shift requires supervisor reconciliation.",
        "تتطلب وردية الدرج النقدي الحالية تسوية من المشرف.",
    )
    LocalFoodPaymentPendingReason.VALUE_OR_TENDER_MISMATCH -> text(
        "The confirmed amount or payment method does not match the original attempt.",
        "المبلغ المؤكد أو وسيلة الدفع لا تطابق المحاولة الأصلية.",
    )
    LocalFoodPaymentPendingReason.STORAGE_CAPACITY_REQUIRED -> text(
        "Storage capacity is temporarily full; retry when space is available.",
        "سعة التخزين ممتلئة مؤقتًا؛ أعد المحاولة عند توفر المساحة.",
    )
    LocalFoodPaymentPendingReason.ORIGINAL_APPLICATION_REQUIRED -> text(
        "The original confirmation must be applied before applying a resolution.",
        "يجب تطبيق الإفادة الأصلية قبل تطبيق التسوية.",
    )
}

internal fun foodRefundPendingReasonText(reason: LocalFoodRefundPendingReason): LocalText = when (reason) {
    LocalFoodRefundPendingReason.AWAITING_FINANCIAL_APPLICATION -> text(
        "Awaiting refund accounting application.",
        "بانتظار التطبيق المحاسبي للاسترداد.",
    )
    LocalFoodRefundPendingReason.SOURCE_UNAVAILABLE -> text(
        "The original refund source could not be verified right now.",
        "تعذر التحقق من مصدر الاسترداد الأصلي حاليًا.",
    )
    LocalFoodRefundPendingReason.ORIGINAL_ATTEMPT_MISMATCH -> text(
        "The recorded confirmation does not match the original refund attempt.",
        "الإفادة المسجلة لا تطابق محاولة الاسترداد الأصلية.",
    )
    LocalFoodRefundPendingReason.CURRENT_CUSTODY_REQUIRES_RECONCILIATION -> text(
        "The current cash drawer shift requires supervisor reconciliation.",
        "تتطلب وردية الدرج النقدي الحالية تسوية من المشرف.",
    )
    LocalFoodRefundPendingReason.VALUE_OR_TENDER_MISMATCH -> text(
        "The confirmed refund amount or payment method does not match the original attempt.",
        "مبلغ الاسترداد المؤكد أو وسيلة الدفع لا تطابق المحاولة الأصلية.",
    )
    LocalFoodRefundPendingReason.STORAGE_CAPACITY_REQUIRED -> text(
        "Storage capacity is temporarily full; retry when space is available.",
        "سعة التخزين ممتلئة مؤقتًا؛ أعد المحاولة عند توفر المساحة.",
    )
    LocalFoodRefundPendingReason.ORIGINAL_APPLICATION_REQUIRED -> text(
        "The original refund confirmation must be applied before applying a resolution.",
        "يجب تطبيق إفادة الاسترداد الأصلية قبل تطبيق التسوية.",
    )
}

internal fun serviceProblemText(problem: LocalServiceProblem): LocalText = when (problem) {
    LocalServiceProblem.NOT_CONFIGURED -> text("This feature is not configured for this branch yet.", "هذه الميزة غير مُعدّة لهذا الفرع بعد.")
    LocalServiceProblem.NOT_IMPLEMENTED -> text("This action is not supported here.", "هذا الإجراء غير مدعوم هنا.")
    LocalServiceProblem.DENIED -> text("You do not have permission to access this.", "لا تملك الصلاحية للوصول إلى هذا.")
    LocalServiceProblem.SESSION_ENDED -> text("Your session has ended. Please sign in again.", "انتهت جلستك. يرجى تسجيل الدخول مرة أخرى.")
    LocalServiceProblem.UNAVAILABLE -> text("This service is currently unavailable. Please try again.", "هذه الخدمة غير متاحة حاليًا. يرجى المحاولة مجددًا.")
    LocalServiceProblem.STORAGE_UNCERTAIN -> text("The saved result could not be verified yet. Please check status before retrying.", "تعذر التحقق من النتيجة المحفوظة بعد. يرجى مراجعة الحالة قبل إعادة المحاولة.")
    LocalServiceProblem.INVALID_INPUT -> text("Please check the entered details and try again.", "يرجى مراجعة البيانات المدخلة وإعادة المحاولة.")
    LocalServiceProblem.RETRY_LATER -> text("The device is busy right now. Please try again shortly.", "الجهاز مشغول حاليًا. يرجى المحاولة بعد قليل.")
    LocalServiceProblem.REPORT_RESTART_REQUIRED -> text("The report data changed while loading. Please reload the report.", "تغيّرت بيانات التقرير أثناء التحميل. يرجى إعادة تحميل التقرير.")
    LocalServiceProblem.PURCHASING_CAPACITY_REQUIRED -> text("Purchasing capacity limit reached. Please try again shortly.", "تم بلوغ حد سعة المشتريات. يرجى المحاولة بعد قليل.")
    LocalServiceProblem.RETURN_CAPACITY_REQUIRED -> text("Returns capacity limit reached. Please try again shortly.", "تم بلوغ حد سعة المرتجعات. يرجى المحاولة بعد قليل.")
    LocalServiceProblem.RETURN_RESTART_REQUIRED -> text("Return case data changed while loading. Please reload.", "تغيّرت بيانات المرتجع أثناء التحميل. يرجى إعادة التحميل.")
    LocalServiceProblem.FOOD_TARGET_UNAVAILABLE -> text("This food order or table is no longer available.", "طلب الطعام أو الطاولة هذه لم تعد متاحة.")
    LocalServiceProblem.FOOD_CAPACITY_REQUIRED -> text("Kitchen capacity limit reached. Please try again shortly.", "تم بلوغ حد سعة المطبخ. يرجى المحاولة بعد قليل.")
    LocalServiceProblem.FOOD_NOT_PRECOLLECTION -> text("This order is no longer editable before payment.", "لم يعد هذا الطلب قابلًا للتعديل قبل الدفع.")
    LocalServiceProblem.FOOD_PAYMENT_UNRESOLVED -> text("An earlier food payment attempt is still unresolved.", "لا تزال هناك محاولة دفع طعام سابقة غير محسومة.")
    LocalServiceProblem.CASH_RESTART_REQUIRED -> text("Cash session data changed while loading. Please refresh.", "تغيّرت بيانات الجلسة النقدية أثناء التحميل. يرجى التحديث.")
    LocalServiceProblem.READ_RESTART_REQUIRED -> text("Data changed while loading. Please refresh the screen.", "تغيّرت البيانات أثناء التحميل. يرجى تحديث الشاشة.")
    LocalServiceProblem.READ_CAPACITY_REQUIRED -> text("Too many records to load at once. Please narrow your search.", "عدد السجلات كبير جدًا للتحميل دفعة واحدة. يرجى تضييق البحث.")
    LocalServiceProblem.PURCHASING_MATCH_SOURCE_UNAVAILABLE -> text("The invoice matching source is currently unavailable.", "مصدر مطابقة الفاتورة غير متاح حاليًا.")
}

internal fun receiptDispositionLabel(disposition: LocalReceiptDisposition): LocalText = when (disposition) {
    LocalReceiptDisposition.RELEASED -> text("Released to stock", "مفرج عنه للمخزون")
    LocalReceiptDisposition.QUARANTINE -> text("Quarantine (awaiting inspection)", "محجور للفحص")
    LocalReceiptDisposition.REJECTED_HELD -> text("Rejected — held for supplier", "مرفوض — محفوظ للمورد")
    LocalReceiptDisposition.REFUSED -> text("Refused at delivery", "مرفوض عند الاستلام")
}

internal fun stockCustodyLabel(custody: StockCustody): LocalText = when (custody) {
    StockCustody.RELEASED -> text("Available stock", "مخزون متاح")
    StockCustody.QUARANTINE -> text("Quarantine", "محجور للفحص")
    StockCustody.REJECTED_HELD -> text("Rejected — held", "مرفوض — في العهدة")
}

internal fun stockSafetyLabel(safety: StockSafety): LocalText = when (safety) {
    StockSafety.CLEAR -> text("Clear", "سليم")
    StockSafety.RECALLED -> text("Recalled", "مستدعى")
    StockSafety.EXPIRED -> text("Expired", "منتهي الصلاحية")
    StockSafety.COUNT_REVIEW -> text("Under count review", "قيد مراجعة الجرد")
}

internal fun externalTenderKindLabel(kind: ExternalTenderKind): LocalText = when (kind) {
    ExternalTenderKind.CARD -> text("Card", "بطاقة")
    ExternalTenderKind.EXTERNAL_WALLET -> text("Digital wallet", "محفظة إلكترونية")
    ExternalTenderKind.OTHER -> text("Other payment method", "وسيلة دفع أخرى")
}

internal fun localExternalTenderKindLabel(kind: LocalExternalTenderKindV1): LocalText = when (kind) {
    LocalExternalTenderKindV1.CARD -> text("Card", "بطاقة")
    LocalExternalTenderKindV1.EXTERNAL_WALLET -> text("Digital wallet", "محفظة إلكترونية")
    LocalExternalTenderKindV1.OTHER -> text("Other payment method", "وسيلة دفع أخرى")
}

internal fun salesChannelLabel(channel: LocalSalesChannel): LocalText = when (channel) {
    LocalSalesChannel.COUNTER -> text("Counter", "كاونتر")
    LocalSalesChannel.DINE_IN -> text("Dine-in", "صالة")
    LocalSalesChannel.TAKEAWAY -> text("Takeaway", "تيك أواي")
    LocalSalesChannel.DELIVERY -> text("Delivery", "توصيل")
}

internal fun fulfillmentChannelLabel(channel: LocalFulfillmentChannelV1): LocalText = when (channel) {
    LocalFulfillmentChannelV1.DINE_IN -> text("Dine-in", "صالة")
    LocalFulfillmentChannelV1.TAKEAWAY -> text("Takeaway", "تيك أواي")
    LocalFulfillmentChannelV1.PAID_PICKUP -> text("Paid pickup", "استلام مدفوع")
    LocalFulfillmentChannelV1.DELIVERY -> text("Delivery", "توصيل")
}

internal fun foodConfigChannelLabel(channel: LocalFoodConfigurationChannel): LocalText = when (channel) {
    LocalFoodConfigurationChannel.DINE_IN -> text("Dine-in", "صالة")
    LocalFoodConfigurationChannel.COUNTER -> text("Counter", "كاونتر")
    LocalFoodConfigurationChannel.TAKEAWAY -> text("Takeaway", "تيك أواي")
    LocalFoodConfigurationChannel.DELIVERY -> text("Delivery", "توصيل")
}

internal fun salesActivityLabel(activity: LocalSalesActivity): LocalText = when (activity) {
    LocalSalesActivity.RESTAURANT -> text("Restaurant", "مطعم")
    LocalSalesActivity.CAFE -> text("Café", "كافيه")
    LocalSalesActivity.CLOTHING -> text("Clothing", "ملابس")
    LocalSalesActivity.SUPERMARKET -> text("Supermarket", "سوبر ماركت")
}

internal fun foodConfigActivityLabel(activity: LocalFoodConfigurationActivity): LocalText = when (activity) {
    LocalFoodConfigurationActivity.RESTAURANT -> text("Restaurant", "مطعم")
    LocalFoodConfigurationActivity.CAFE -> text("Café", "كافيه")
}

internal fun cashSessionStatusLabel(status: CashSessionStatus): LocalText = when (status) {
    CashSessionStatus.OPEN -> text("Open", "مفتوحة")
    CashSessionStatus.CLOSING -> text("Closing", "قيد الإغلاق")
    CashSessionStatus.SUBMITTED_CLOSED -> text("Submitted for review", "مقدمة للمراجعة")
    CashSessionStatus.REVIEWED -> text("Reviewed", "تمت المراجعة")
}

internal fun safeTransferStatusLabel(status: SafeTransferStatus): LocalText = when (status) {
    SafeTransferStatus.AWAITING_RECEIPT -> text("Awaiting safe receipt", "بانتظار الاستلام في الخزنة")
    SafeTransferStatus.RECEIVED -> text("Received in safe", "تم الاستلام في الخزنة")
}

internal fun safeFloatStatusLabel(status: SafeFloatStatus): LocalText = when (status) {
    SafeFloatStatus.AWAITING_RECEIPT -> text("Awaiting receipt", "بانتظار الاستلام")
    SafeFloatStatus.RECEIVED -> text("Received", "تم الاستلام")
    SafeFloatStatus.RECALLED -> text("Recalled", "مستردة")
}

internal fun localSafeFloatStatusLabel(status: LocalSafeFloatStatusV1): LocalText = when (status) {
    LocalSafeFloatStatusV1.AWAITING_RECEIPT -> text("Awaiting receipt", "بانتظار الاستلام")
    LocalSafeFloatStatusV1.RECEIVED -> text("Received", "تم الاستلام")
    LocalSafeFloatStatusV1.RECALLED -> text("Recalled", "مستردة")
}

internal fun collectionStatusLabel(status: CollectionStatus): LocalText = when (status) {
    CollectionStatus.LOCKED_UNPAID -> text("Awaiting payment", "بانتظار الدفع")
    CollectionStatus.PART_PAID -> text("Partially paid", "مدفوع جزئيًا")
    CollectionStatus.OUTCOME_UNKNOWN -> text("Payment pending verification", "دفعة بانتظار التحقق")
    CollectionStatus.COVERED -> text("Paid — ready to finalize", "مدفوع — جاهز للتثبيت")
    CollectionStatus.FINALIZED_PAID -> text("Completed", "مكتمل")
}

internal fun foodCollectionStatusLabel(status: FoodCollectionStatus): LocalText = when (status) {
    FoodCollectionStatus.LOCKED_UNPAID -> text("Awaiting payment", "بانتظار الدفع")
    FoodCollectionStatus.PART_PAID -> text("Partially paid", "مدفوع جزئيًا")
    FoodCollectionStatus.OUTCOME_UNKNOWN -> text("Payment pending verification", "دفعة بانتظار التحقق")
    FoodCollectionStatus.COVERED -> text("Paid — ready to finalize", "مدفوع — جاهز للتثبيت")
    FoodCollectionStatus.FINALIZED_PAID -> text("Completed", "مكتمل")
    FoodCollectionStatus.CANCELLED_REFUND_OBLIGATION -> text("Cancelled — refund due", "ملغى — مستحق رد")
}

internal fun refundStatusLabel(status: RefundStatus): LocalText = when (status) {
    RefundStatus.DUE -> text("Refund due", "استرداد مستحق")
    RefundStatus.PART_REFUNDED -> text("Partially refunded", "مسترد جزئيًا")
    RefundStatus.OUTCOME_UNKNOWN -> text("Refund pending verification", "استرداد بانتظار التحقق")
    RefundStatus.SETTLED -> text("Refund completed", "تم الاسترداد")
}

internal fun foodPreparationStatusLabel(status: FoodPreparationStatus): LocalText = when (status) {
    FoodPreparationStatus.NOT_SENT -> text("Not sent to kitchen", "لم يُرسل للمطبخ")
    FoodPreparationStatus.QUEUED -> text("Queued", "في قائمة الانتظار")
    FoodPreparationStatus.PREPARING -> text("Preparing", "قيد التحضير")
    FoodPreparationStatus.READY -> text("Ready", "جاهز")
    FoodPreparationStatus.CANCEL_PENDING -> text("Cancel requested", "طلب إلغاء معلق")
    FoodPreparationStatus.CANCELLED_BEFORE_START -> text("Cancelled", "ملغى")
    FoodPreparationStatus.WASTE_AFTER_START -> text("Recorded as waste", "مسجل كفاقد")
}

internal fun foodStationStatusLabel(status: FoodStationStatus): LocalText = when (status) {
    FoodStationStatus.QUEUED -> text("Queued", "في قائمة الانتظار")
    FoodStationStatus.STARTED -> text("In progress", "قيد التحضير")
    FoodStationStatus.READY -> text("Ready", "جاهز")
    FoodStationStatus.CANCEL_CONFIRMED -> text("Cancellation confirmed", "تم تأكيد الإلغاء")
    FoodStationStatus.CANCELLED -> text("Cancelled", "ملغى")
}

internal fun foodFulfillmentStatusLabel(status: FoodFulfillmentStatus): LocalText = when (status) {
    FoodFulfillmentStatus.NOT_HANDED_OVER -> text("Not handed over", "لم يُسلّم بعد")
    FoodFulfillmentStatus.SERVED -> text("Served", "تم التقديم")
    FoodFulfillmentStatus.PICKED_UP -> text("Picked up", "تم الاستلام")
}

internal fun salesActionLabel(action: LocalSalesAction): LocalText = when (action) {
    LocalSalesAction.DRAWER_CONFIGURED -> text("Drawer configured", "تم إعداد الدرج")
    LocalSalesAction.CUSTODIAN_CONFIGURED -> text("Cash handler configured", "تم إعداد أمين العهدة")
    LocalSalesAction.SAFE_CONFIGURED -> text("Safe configured", "تم إعداد الخزنة")
    LocalSalesAction.CASH_OPENED -> text("Cash shift opened", "تم فتح الوردية النقدية")
    LocalSalesAction.CASH_MOVEMENT_RECORDED -> text("Cash movement recorded", "تم تسجيل حركة نقدية")
    LocalSalesAction.CASH_CLOSING -> text("Closing started", "بدأ إغلاق الوردية")
    LocalSalesAction.CASH_CLOSING_CANCELLED -> text("Closing cancelled", "تم إلغاء الإغلاق")
    LocalSalesAction.CASH_CLOSED -> text("Cash shift closed", "تم إغلاق الوردية")
    LocalSalesAction.CASH_REVIEWED -> text("Cash close reviewed", "تمت مراجعة الإغلاق")
    LocalSalesAction.SAFE_TRANSFER_SENT -> text("Safe transfer sent", "تم إرسال تحويل الخزنة")
    LocalSalesAction.SAFE_TRANSFER_RECEIVED -> text("Safe transfer received", "تم استلام تحويل الخزنة")
    LocalSalesAction.ORDER_CREATED -> text("Order created", "تم إنشاء الطلب")
    LocalSalesAction.ORDER_EDITED -> text("Order updated", "تم تحديث الطلب")
    LocalSalesAction.ORDER_CANCELLED -> text("Order cancelled", "تم إلغاء الطلب")
    LocalSalesAction.ORDER_REASSIGNED -> text("Order reassigned", "تم نقل الطلب")
    LocalSalesAction.HANDOFF_OFFERED -> text("Handoff offered", "تم عرض التسليم")
    LocalSalesAction.HANDOFF_CANCELLED -> text("Handoff cancelled", "تم إلغاء عرض التسليم")
    LocalSalesAction.HANDOFF_ACCEPTED -> text("Handoff accepted", "تم قبول التسليم")
    LocalSalesAction.COLLECTION_LOCKED -> text("Ready for payment", "جاهز للدفع")
    LocalSalesAction.PAYMENT_ATTEMPT_STARTED -> text("Payment started", "بدأت عملية الدفع")
    LocalSalesAction.PAYMENT_RECORDING_RESERVED -> text("Payment slot reserved", "تم حجز تسجيل الدفعة")
    LocalSalesAction.PAYMENT_UNKNOWN -> text("Payment pending verification", "دفعة بانتظار التحقق")
    LocalSalesAction.PAYMENT_NOT_PAID -> text("Not paid", "لم يتم الدفع")
    LocalSalesAction.PAYMENT_RECORDED -> text("Payment recorded", "تم تسجيل الدفعة")
    LocalSalesAction.SALE_FINALIZED -> text("Sale completed", "تم إتمام البيع")
    LocalSalesAction.RETURN_CLAIM_PENDING -> text("Return claim pending", "مطالبة مرتجع معلقة")
    LocalSalesAction.RETURN_CLAIMED -> text("Return claimed", "تم تسجيل مطالبة المرتجع")
    LocalSalesAction.RETURN_ACCEPTED -> text("Return accepted", "تم قبول المرتجع")
    LocalSalesAction.REFUND_ATTEMPT_STARTED -> text("Refund started", "بدأت عملية الاسترداد")
    LocalSalesAction.REFUND_RECORDING_RESERVED -> text("Refund slot reserved", "تم حجز تسجيل الاسترداد")
    LocalSalesAction.REFUND_UNKNOWN -> text("Refund pending verification", "استرداد بانتظار التحقق")
    LocalSalesAction.REFUND_NOT_PAID -> text("Refund not paid", "لم يتم صرف الاسترداد")
    LocalSalesAction.REFUND_RECORDED -> text("Refund recorded", "تم تسجيل الاسترداد")
    LocalSalesAction.CASH_COUNT_RECORDED -> text("Cash count recorded", "تم تسجيل عد النقدية")
    LocalSalesAction.CASH_COUNTED_DELIVERY_SENT -> text("Counted delivery recorded", "تم تسجيل تسليم العد")
    LocalSalesAction.CASH_COUNTED_CLOSED -> text("Counted close submitted", "تم تقديم إغلاق العد")
}

internal fun stockResultKindLabel(kind: LocalStockResultKind): LocalText = when (kind) {
    LocalStockResultKind.RECEIVED -> text("Goods received", "تم استلام البضاعة")
    LocalStockResultKind.OPENED -> text("Opening stock posted", "تم ترحيل المخزون الافتتاحي")
    LocalStockResultKind.INSPECTED -> text("Inspection released", "تم الإفراج بعد الفحص")
    LocalStockResultKind.COUNT_CAPTURED -> text("Count baseline captured", "تم تثبيت أساس الجرد")
    LocalStockResultKind.COUNT_POSTED -> text("Stock count posted", "تم ترحيل الجرد")
    LocalStockResultKind.RECALLED -> text("Lot recalled", "تم استدعاء التشغيلة")
    LocalStockResultKind.TRANSFERRED -> text("Stock transferred", "تم نقل المخزون")
    LocalStockResultKind.REJECTED -> text("Stock action rejected", "تم رفض عملية المخزون")
    LocalStockResultKind.EXPIRED -> text("Expiry sweep completed", "تم تنفيذ فحص الصلاحية")
    LocalStockResultKind.COST_ADJUSTED -> text("Landed cost adjusted", "تم تعديل التكلفة الواصلة")
}

internal fun interBranchResultKindLabel(kind: LocalInterBranchResultKind): LocalText = when (kind) {
    LocalInterBranchResultKind.ROUTE_ACTIVATED -> text("Transfer route activated", "تم تفعيل مسار النقل")
    LocalInterBranchResultKind.DISPATCHED -> text("Stock dispatched", "تم إرسال المخزون")
    LocalInterBranchResultKind.RECEIVED -> text("Transfer received", "تم استلام النقل")
    LocalInterBranchResultKind.RECEIPT_RECORDED -> text("Destination receipt recorded", "تم تسجيل استلام الوجهة")
    LocalInterBranchResultKind.SHORTAGE_SETTLED -> text("Transfer shortage settled", "تمت تسوية عجز النقل")
}

internal fun customerReceiptRefusalText(reason: LocalRetailCustomerReceiptRefusalV1): LocalText = when (reason) {
    LocalRetailCustomerReceiptRefusalV1.REVISION_CONFLICT -> text("Receipt records changed since loading. Please refresh and try again.", "تغيّرت سجلات الاستلام منذ آخر تحميل. يرجى التحديث وإعادة المحاولة.")
    LocalRetailCustomerReceiptRefusalV1.ORIGINAL_UNSUPPORTED -> text("This sale does not support counter receipt confirmation.", "هذا البيع لا يدعم تسجيل استلام المنضدة.")
    LocalRetailCustomerReceiptRefusalV1.ORIGINAL_UNAVAILABLE -> text("The original sale record is not available.", "سجل البيع الأصلي غير متاح.")
    LocalRetailCustomerReceiptRefusalV1.INVALID_QUANTITY -> text("The entered receipt quantity is not valid.", "الكمية المدخلة للاستلام غير صالحة.")
    LocalRetailCustomerReceiptRefusalV1.QUANTITY_EXCEEDED -> text("The entered quantity exceeds the remaining undelivered quantity.", "تتجاوز الكمية المدخلة الكمية المتبقية غير المسلمة.")
    LocalRetailCustomerReceiptRefusalV1.INVALID_OBSERVATION_TIME -> text("The entered receipt time is not valid for this sale.", "وقت الاستلام المدخل غير صالح لهذا البيع.")
    LocalRetailCustomerReceiptRefusalV1.INVALID_RECEIPT_TIME_ZONE -> text("The receipt time zone is not valid.", "المنطقة الزمنية للاستلام غير صالحة.")
    LocalRetailCustomerReceiptRefusalV1.CAPACITY_REQUIRED -> text("Temporary branch capacity limit reached. Please retry shortly.", "تم بلوغ الحد المؤقت لسعة الفرع. يرجى المحاولة بعد قليل.")
}

internal fun supplierReturnCustodyBasisLabel(basis: LocalSupplierReturnCustodyBasisV1): LocalText = when (basis) {
    LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED -> text("Available company stock", "مخزون الشركة المتاح")
    LocalSupplierReturnCustodyBasisV1.COMPANY_QUARANTINE -> text("Quarantined company stock", "مخزون الشركة المحجور")
    LocalSupplierReturnCustodyBasisV1.REJECTED_SUPPLIER_OWNED -> text("Rejected supplier-owned stock", "مخزون مرفوض مملوك للمورد")
    LocalSupplierReturnCustodyBasisV1.CUSTOMER_RETURN_DISPOSITION -> text("Customer return disposition", "تصرف مرتجع عميل")
}

internal fun supplierReturnStatusLabel(status: LocalSupplierReturnStatusV1): LocalText = when (status) {
    LocalSupplierReturnStatusV1.DISPATCHED_PENDING_CLAIM -> text("Dispatched — awaiting supplier claim", "تم الإرسال — بانتظار مطالبة المورد")
    LocalSupplierReturnStatusV1.CLAIM_AGREED -> text("Supplier claim agreed", "تم الاتفاق على مطالبة المورد")
    LocalSupplierReturnStatusV1.PARTIALLY_REPLACED -> text("Partially replaced", "مستبدل جزئيًا")
    LocalSupplierReturnStatusV1.REPLACED -> text("Replaced", "تم الاستبدال")
    LocalSupplierReturnStatusV1.CLOSED_NO_RECOVERY -> text("Closed — no recovery", "مغلق — دون تعويض")
}

internal fun supplierReturnClaimOutcomeLabel(outcome: LocalSupplierReturnClaimOutcomeV1): LocalText = when (outcome) {
    LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT -> text("Agreed supplier credit", "إشعار خصم مورد متفق عليه")
    LocalSupplierReturnClaimOutcomeV1.AGREED_REFUND -> text("Agreed supplier refund", "استرداد متفق عليه من المورد")
    LocalSupplierReturnClaimOutcomeV1.REPLACEMENT_EXPECTED -> text("Replacement expected", "استبدال متوقع")
    LocalSupplierReturnClaimOutcomeV1.REJECTED_BY_SUPPLIER -> text("Rejected by supplier", "مرفوض من المورد")
}

internal fun purchaseRequisitionStatusLabel(status: LocalPurchaseRequisitionStatusV1): LocalText = when (status) {
    LocalPurchaseRequisitionStatusV1.PENDING_REVIEW -> text("Pending review", "بانتظار المراجعة")
    LocalPurchaseRequisitionStatusV1.APPROVED_FOR_PO -> text("Approved for purchase order", "معتمد لأمر شراء")
    LocalPurchaseRequisitionStatusV1.REJECTED -> text("Rejected", "مرفوض")
}

/**
 * Localizes dotted backend result/rejection codes (e.g. `warehouse.controlled_retirement_required`,
 * `purchasing.*`, `catalog.*`, `food.*`, `stock.*`, `committed`, `rejected`, etc.) into clean
 * bilingual user-facing text without leaking raw machine identifiers.
 */
internal fun localizedBackendCodeText(code: String): LocalText {
    val trimmed = code.trim()
    val normalized = trimmed.lowercase()
    // Direct matches against known domain enums if passed as code strings
    LocalStockFailure.entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return stockFailureText(it) }
    SalesRule.entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return salesRuleText(it) }
    LocalSalesUnavailable.entries.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let { return salesUnavailableText(it) }

    return when (normalized) {
        "committed", "applied", "ok", "accepted", "recorded" -> text("Completed", "تم التنفيذ")
        "rejected", "refused" -> text("Rejected", "مرفوض")
        "warehouse.controlled_retirement_required" -> text(
            "This warehouse cannot be disabled directly; controlled retirement requires a separate stock and obligation review.",
            "لا يمكن تعطيل هذا المخزن مباشرة؛ يتطلب إيقافه المضبوط مراجعة مستقلة للمخزون والالتزامات.",
        )
        "stale_revision", "revision_conflict", "version_conflict" -> text(
            "This record changed since it was last loaded (revision conflict). Please refresh and try again.",
            "تغيّر هذا السجل منذ آخر تحميل. يرجى التحديث وإعادة المحاولة.",
        )
        "permission_denied", "denied", "unauthorized", "forbidden" -> text(
            "You do not have permission to perform this action.",
            "لا تملك الصلاحية لتنفيذ هذا الإجراء.",
        )
        "not_found", "missing" -> text(
            "The requested record could not be found.",
            "تعذر العثور على السجل المطلوب.",
        )
        "already_exists", "duplicate" -> text(
            "A record with these details already exists.",
            "يوجد سجل بهذه البيانات بالفعل.",
        )
        "capacity_required" -> text(
            "Temporary branch capacity limit reached. Please retry shortly.",
            "تم بلوغ الحد المؤقت لسعة الفرع. يرجى المحاولة بعد قليل.",
        )
        else -> when {
            normalized.startsWith("purchasing.") -> when {
                "revision" in normalized || "stale" in normalized -> text(
                    "The purchasing record changed since it was loaded (revision conflict). Please refresh and try again.",
                    "تغيّر سجل المشتريات منذ تحميله. يرجى التحديث وإعادة المحاولة.",
                )
                "capacity" in normalized -> text(
                    "Purchasing storage capacity limit reached. Please retry shortly.",
                    "تم بلوغ حد سعة تخزين المشتريات. يرجى المحاولة بعد قليل.",
                )
                "approved" in normalized || "recorded" in normalized || "matched" in normalized || "captured" in normalized || "completed" in normalized || "committed" in normalized -> text(
                    "Purchasing step recorded.",
                    "تم تسجيل خطوة المشتريات.",
                )
                else -> text(
                    "Purchasing request could not be applied. Please review the details and try again.",
                    "تعذر تطبيق طلب المشتريات. يرجى مراجعة البيانات وإعادة المحاولة.",
                )
            }
            normalized.startsWith("catalog.") -> when {
                "activated" in normalized || "recorded" in normalized || "committed" in normalized -> text(
                    "Catalog update recorded.",
                    "تم تسجيل تحديث الكتالوج.",
                )
                "revision" in normalized || "stale" in normalized -> text(
                    "The catalog record changed since it was loaded (revision conflict). Please refresh and try again.",
                    "تغيّر سجل الكتالوج منذ تحميله. يرجى التحديث وإعادة المحاولة.",
                )
                else -> text(
                    "Catalog update could not be applied. Please review the details and try again.",
                    "تعذر تطبيق تحديث الكتالوج. يرجى مراجعة البيانات وإعادة المحاولة.",
                )
            }
            normalized.startsWith("food.") -> when {
                "recorded" in normalized || "applied" in normalized || "committed" in normalized || "sent" in normalized || "ready" in normalized -> text(
                    "Kitchen operation recorded.",
                    "تم تسجيل عملية المطبخ.",
                )
                "revision" in normalized || "stale" in normalized -> text(
                    "The food order changed since it was loaded (revision conflict). Please refresh and try again.",
                    "تغيّر طلب الطعام منذ تحميله. يرجى التحديث وإعادة المحاولة.",
                )
                "stock" in normalized -> text(
                    "Not enough stock available for this food item.",
                    "لا يتوفر مخزون كافٍ لصنف الطعام هذا.",
                )
                else -> text(
                    "Food operation could not be completed. Please refresh and try again.",
                    "تعذر إتمام عملية الطعام. يرجى التحديث وإعادة المحاولة.",
                )
            }
            normalized.startsWith("stock.") -> when {
                "recorded" in normalized || "committed" in normalized || "applied" in normalized -> text(
                    "Stock operation recorded.",
                    "تم تسجيل عملية المخزون.",
                )
                "revision" in normalized || "stale" in normalized -> text(
                    "Stock data changed since it was loaded (revision conflict). Please refresh and try again.",
                    "تغيّرت بيانات المخزون منذ تحميلها. يرجى التحديث وإعادة المحاولة.",
                )
                else -> text(
                    "Stock operation could not be completed. Please review the details and try again.",
                    "تعذر إتمام عملية المخزون. يرجى مراجعة البيانات وإعادة المحاولة.",
                )
            }
            normalized.startsWith("pricing.") -> when {
                "recorded" in normalized || "activated" in normalized || "indexed" in normalized || "committed" in normalized -> text(
                    "Pricing update recorded.",
                    "تم تسجيل تحديث الأسعار.",
                )
                else -> text(
                    "Pricing update could not be completed. Please refresh and try again.",
                    "تعذر إتمام تحديث الأسعار. يرجى التحديث وإعادة المحاولة.",
                )
            }
            normalized.startsWith("supplier.") -> when {
                "recorded" in normalized || "committed" in normalized || "updated" in normalized || "created" in normalized -> text(
                    "Supplier update recorded.",
                    "تم تسجيل تحديث المورد.",
                )
                else -> text(
                    "Supplier request could not be completed. Please review the details and try again.",
                    "تعذر إتمام طلب المورد. يرجى مراجعة البيانات وإعادة المحاولة.",
                )
            }
            normalized.startsWith("warehouse.") -> when {
                "recorded" in normalized || "committed" in normalized || "configured" in normalized -> text(
                    "Warehouse configuration saved.",
                    "تم حفظ إعداد المخزن.",
                )
                else -> text(
                    "Warehouse update could not be completed. Please review the details and try again.",
                    "تعذر إتمام تحديث المخزن. يرجى مراجعة البيانات وإعادة المحاولة.",
                )
            }
            normalized.startsWith("serial.") -> when {
                "activated" in normalized || "recorded" in normalized || "committed" in normalized -> text(
                    "Serial registration recorded.",
                    "تم تسجيل المسلسل.",
                )
                else -> text(
                    "Serial registration could not be applied.",
                    "تعذر تطبيق تسجيل المسلسل.",
                )
            }
            else -> text(
                "Operation status recorded.",
                "تم تسجيل حالة العملية.",
            )
        }
    }
}
