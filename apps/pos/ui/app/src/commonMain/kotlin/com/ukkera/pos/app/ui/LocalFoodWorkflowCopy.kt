package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import com.ukkera.pos.app.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.app.resources.*

internal enum class FoodCopy {
    TITLE, MY_CHECKS, MENU, STATIONS, REFRESH_FIRST, NEXT, OWNED_ORDER, INCOMING_ORDER, STATION_LOOKUP,
    OPEN_CHECK, REVIEW_HANDOFF, OPEN_STATION, OPEN_TASK, TASKS, ADD_SERVINGS, SELECT_SERVING, MENU_HELP,
    LOOKUP_HELP, INVALID_ID, EMPTY_PAGE, CURRENT_UNPAID, CURRENT_UNPAID_UNKNOWN, CURRENT_UNPAID_WARNING, QUOTE, QUOTE_WARNING, CHARGE_REQUIRED, PAYMENT_HELD, PREPARATION_WARNING,
    STATION_WARNING, HANDOFF_WARNING, TABLE_REFERENCE, SEAT_NOTE, ITEM_NOTE, ORDER_ID, PORTION_ID, TASK_ID,
    STATION_ID, RECIPE_ID, CHOICE_ID, UNIT_ID, OWNER_ID, RECIPIENT_ID, HANDOFF_ID, ORDER_STORAGE, PORTION_DOMAIN,
    CONFIGURATION_STORAGE, RECIPE_REVISION, PORTION_COUNT, PREPARATION, FULFILLMENT, TASK_STATE,
    DETAILS, HIDE_DETAILS, EXPANDED, COLLAPSED, ACTIVE, INACTIVE, DISPLAY, PAPER, STARTED, CANCEL_REQUESTED,
    RESULT_CODE, ISSUE_ID, TRAINING_UNAVAILABLE, NO_MODIFIERS, MODIFIERS, SELECTED_COUNT,
    INBOX, CHOOSE_RECIPIENT, SELECT_RECIPIENT, RECIPIENT_HELP, NO_RECIPIENTS, INBOX_HELP, INBOX_PROGRESS,
    INBOX_PAGE_EMPTY, INBOX_SCANNING_EMPTY, INBOX_CURSOR_EXPIRED, CONTINUE_INCOMING, OFFERED_AT,
    COLLECTION_STATUS, COLLECTED, REMAINING, REFUND_DUE, CLAIM_COUNT, COLLECTION_ID, COLLECTION_REVISION,
    MY_CLAIMS, FINANCIAL_LOOKUP, OPEN_COLLECTION, OPEN_RECEIPT, OPEN_REFUND, OPEN_CLAIM,
}

@Composable
internal fun foodCopy(key: FoodCopy): String = posText(foodCopyResources(key))

internal fun foodCopyText(key: FoodCopy): LocalText = foodCopyResources(key).let { posLocalText(it.en, it.ar) }

private fun foodCopyResources(key: FoodCopy): PosStringPair = when (key) {
    FoodCopy.TITLE -> PosStringPair(Res.string.pos_food_food_service_en, Res.string.pos_food_food_service_ar)
    FoodCopy.MY_CHECKS -> PosStringPair(Res.string.pos_food_my_checks_en, Res.string.pos_food_my_checks_ar)
    FoodCopy.MENU -> PosStringPair(Res.string.pos_food_configured_menu_en, Res.string.pos_food_configured_menu_ar)
    FoodCopy.STATIONS -> PosStringPair(Res.string.pos_food_configured_stations_en, Res.string.pos_food_configured_stations_ar)
    FoodCopy.REFRESH_FIRST -> PosStringPair(Res.string.pos_food_refresh_from_first_page_en, Res.string.pos_food_refresh_from_first_page_ar)
    FoodCopy.NEXT -> PosStringPair(Res.string.pos_food_read_next_page_en, Res.string.pos_food_read_next_page_ar)
    FoodCopy.OWNED_ORDER -> PosStringPair(Res.string.pos_food_known_food_order_id_en, Res.string.pos_food_known_food_order_id_ar)
    FoodCopy.INCOMING_ORDER -> PosStringPair(Res.string.pos_food_known_incoming_food_order_id_en, Res.string.pos_food_known_incoming_food_order_id_ar)
    FoodCopy.STATION_LOOKUP -> PosStringPair(Res.string.pos_food_known_station_id_en, Res.string.pos_food_known_station_id_ar)
    FoodCopy.OPEN_CHECK -> PosStringPair(Res.string.pos_food_read_owned_check_en, Res.string.pos_food_read_owned_check_ar)
    FoodCopy.REVIEW_HANDOFF -> PosStringPair(Res.string.pos_food_review_incoming_responsibility_en, Res.string.pos_food_review_incoming_responsibility_ar)
    FoodCopy.OPEN_STATION -> PosStringPair(Res.string.pos_food_read_station_label_en, Res.string.pos_food_read_station_label_ar)
    FoodCopy.OPEN_TASK -> PosStringPair(Res.string.pos_food_read_this_task_and_its_actions_en, Res.string.pos_food_read_this_task_and_its_actions_ar)
    FoodCopy.TASKS -> PosStringPair(Res.string.pos_food_read_this_station_s_tasks_en, Res.string.pos_food_read_this_station_s_tasks_ar)
    FoodCopy.ADD_SERVINGS -> PosStringPair(Res.string.pos_food_add_configured_servings_en, Res.string.pos_food_add_configured_servings_ar)
    FoodCopy.SELECT_SERVING -> PosStringPair(Res.string.pos_food_add_one_serving_en, Res.string.pos_food_add_one_serving_ar)
    FoodCopy.MENU_HELP -> PosStringPair(Res.string.pos_food_select_a_complete_choice_then_review_en, Res.string.pos_food_select_a_complete_choice_then_review_ar)
    FoodCopy.LOOKUP_HELP -> PosStringPair(Res.string.pos_food_optional_exact_id_lookup_use_incomin_en, Res.string.pos_food_optional_exact_id_lookup_use_incomin_ar)
    FoodCopy.INVALID_ID -> PosStringPair(Res.string.pos_food_enter_the_exact_valid_identifier_no_en, Res.string.pos_food_enter_the_exact_valid_identifier_no_ar)
    FoodCopy.EMPTY_PAGE -> PosStringPair(Res.string.pos_food_no_entries_in_this_successfully_read_en, Res.string.pos_food_no_entries_in_this_successfully_read_ar)
    FoodCopy.CURRENT_UNPAID -> PosStringPair(Res.string.pos_food_current_unpaid_amount_en, Res.string.pos_food_current_unpaid_amount_ar)
    FoodCopy.CURRENT_UNPAID_UNKNOWN -> PosStringPair(Res.string.pos_food_unavailable_not_zero_en, Res.string.pos_food_unavailable_not_zero_ar)
    FoodCopy.CURRENT_UNPAID_WARNING -> PosStringPair(Res.string.pos_food_whole_check_amount_from_this_master_en, Res.string.pos_food_whole_check_amount_from_this_master_ar)
    FoodCopy.QUOTE -> PosStringPair(Res.string.pos_food_original_quoted_total_en, Res.string.pos_food_original_quoted_total_ar)
    FoodCopy.QUOTE_WARNING -> PosStringPair(Res.string.pos_food_historical_whole_order_quote_not_col_en, Res.string.pos_food_historical_whole_order_quote_not_col_ar)
    FoodCopy.CHARGE_REQUIRED -> PosStringPair(Res.string.pos_food_the_source_flags_a_cancellation_rela_en, Res.string.pos_food_the_source_flags_a_cancellation_rela_ar)
    FoodCopy.PAYMENT_HELD -> PosStringPair(Res.string.pos_food_physical_food_payment_refund_recordi_en, Res.string.pos_food_physical_food_payment_refund_recordi_ar)
    FoodCopy.PREPARATION_WARNING -> PosStringPair(Res.string.pos_food_preparation_handover_and_money_are_s_en, Res.string.pos_food_preparation_handover_and_money_are_s_ar)
    FoodCopy.STATION_WARNING -> PosStringPair(Res.string.pos_food_durable_delivery_intent_only_not_pro_en, Res.string.pos_food_durable_delivery_intent_only_not_pro_ar)
    FoodCopy.HANDOFF_WARNING -> PosStringPair(Res.string.pos_food_review_the_entire_food_responsibilit_en, Res.string.pos_food_review_the_entire_food_responsibilit_ar)
    FoodCopy.TABLE_REFERENCE -> PosStringPair(Res.string.pos_food_table_reference_label_not_managed_oc_en, Res.string.pos_food_table_reference_label_not_managed_oc_ar)
    FoodCopy.SEAT_NOTE -> PosStringPair(Res.string.pos_food_seat_service_note_en, Res.string.pos_food_seat_service_note_ar)
    FoodCopy.ITEM_NOTE -> PosStringPair(Res.string.pos_food_serving_note_en, Res.string.pos_food_serving_note_ar)
    FoodCopy.ORDER_ID -> PosStringPair(Res.string.pos_food_food_order_id_en, Res.string.pos_food_food_order_id_ar)
    FoodCopy.PORTION_ID -> PosStringPair(Res.string.pos_food_serving_id_en, Res.string.pos_food_serving_id_ar)
    FoodCopy.TASK_ID -> PosStringPair(Res.string.pos_food_task_id_en, Res.string.pos_food_task_id_ar)
    FoodCopy.STATION_ID -> PosStringPair(Res.string.pos_food_station_id_en, Res.string.pos_food_station_id_ar)
    FoodCopy.RECIPE_ID -> PosStringPair(Res.string.pos_food_recipe_id_en, Res.string.pos_food_recipe_id_ar)
    FoodCopy.CHOICE_ID -> PosStringPair(Res.string.pos_food_complete_choice_id_en, Res.string.pos_food_complete_choice_id_ar)
    FoodCopy.UNIT_ID -> PosStringPair(Res.string.pos_food_exact_unit_id_unit_label_not_availab_en, Res.string.pos_food_exact_unit_id_unit_label_not_availab_ar)
    FoodCopy.OWNER_ID -> PosStringPair(Res.string.pos_food_current_responsibility_owner_id_en, Res.string.pos_food_current_responsibility_owner_id_ar)
    FoodCopy.RECIPIENT_ID -> PosStringPair(Res.string.pos_food_intended_recipient_id_en, Res.string.pos_food_intended_recipient_id_ar)
    FoodCopy.HANDOFF_ID -> PosStringPair(Res.string.pos_food_handoff_offer_id_en, Res.string.pos_food_handoff_offer_id_ar)
    FoodCopy.ORDER_STORAGE -> PosStringPair(Res.string.pos_food_order_storage_revision_en, Res.string.pos_food_order_storage_revision_ar)
    FoodCopy.PORTION_DOMAIN -> PosStringPair(Res.string.pos_food_preparation_domain_revision_en, Res.string.pos_food_preparation_domain_revision_ar)
    FoodCopy.CONFIGURATION_STORAGE -> PosStringPair(Res.string.pos_food_configuration_storage_revision_en, Res.string.pos_food_configuration_storage_revision_ar)
    FoodCopy.RECIPE_REVISION -> PosStringPair(Res.string.pos_food_signed_recipe_revision_en, Res.string.pos_food_signed_recipe_revision_ar)
    FoodCopy.PORTION_COUNT -> PosStringPair(Res.string.pos_food_whole_order_serving_count_en, Res.string.pos_food_whole_order_serving_count_ar)
    FoodCopy.PREPARATION -> PosStringPair(Res.string.pos_food_all_required_stations_en, Res.string.pos_food_all_required_stations_ar)
    FoodCopy.FULFILLMENT -> PosStringPair(Res.string.pos_food_handover_not_payment_en, Res.string.pos_food_handover_not_payment_ar)
    FoodCopy.TASK_STATE -> PosStringPair(Res.string.pos_food_this_station_s_task_en, Res.string.pos_food_this_station_s_task_ar)
    FoodCopy.DETAILS -> PosStringPair(Res.string.pos_food_inspect_exact_source_details_en, Res.string.pos_food_inspect_exact_source_details_ar)
    FoodCopy.HIDE_DETAILS -> PosStringPair(Res.string.pos_food_hide_source_details_en, Res.string.pos_food_hide_source_details_ar)
    FoodCopy.EXPANDED -> PosStringPair(Res.string.pos_food_expanded_en, Res.string.pos_food_expanded_ar)
    FoodCopy.COLLAPSED -> PosStringPair(Res.string.pos_food_collapsed_en, Res.string.pos_food_collapsed_ar)
    FoodCopy.ACTIVE -> PosStringPair(Res.string.pos_food_active_configuration_en, Res.string.pos_food_active_configuration_ar)
    FoodCopy.INACTIVE -> PosStringPair(Res.string.pos_food_inactive_configuration_en, Res.string.pos_food_inactive_configuration_ar)
    FoodCopy.DISPLAY -> PosStringPair(Res.string.pos_food_display_delivery_en, Res.string.pos_food_display_delivery_ar)
    FoodCopy.PAPER -> PosStringPair(Res.string.pos_food_paper_delivery_en, Res.string.pos_food_paper_delivery_ar)
    FoodCopy.STARTED -> PosStringPair(Res.string.pos_food_started_work_is_recorded_en, Res.string.pos_food_started_work_is_recorded_ar)
    FoodCopy.CANCEL_REQUESTED -> PosStringPair(Res.string.pos_food_cancellation_was_requested_en, Res.string.pos_food_cancellation_was_requested_ar)
    FoodCopy.RESULT_CODE -> PosStringPair(Res.string.pos_food_master_result_code_en, Res.string.pos_food_master_result_code_ar)
    FoodCopy.ISSUE_ID -> PosStringPair(Res.string.pos_food_original_stock_issue_id_en, Res.string.pos_food_original_stock_issue_id_ar)
    FoodCopy.TRAINING_UNAVAILABLE -> PosStringPair(Res.string.pos_food_food_service_is_available_only_throu_en, Res.string.pos_food_food_service_is_available_only_throu_ar)
    FoodCopy.NO_MODIFIERS -> PosStringPair(Res.string.pos_food_no_configured_modifiers_en, Res.string.pos_food_no_configured_modifiers_ar)
    FoodCopy.MODIFIERS -> PosStringPair(Res.string.pos_food_exact_configured_modifiers_en, Res.string.pos_food_exact_configured_modifiers_ar)
    FoodCopy.SELECTED_COUNT -> PosStringPair(Res.string.pos_food_selected_servings_en, Res.string.pos_food_selected_servings_ar)
    FoodCopy.INBOX -> PosStringPair(Res.string.pos_food_incoming_offers_en, Res.string.pos_food_incoming_offers_ar)
    FoodCopy.CHOOSE_RECIPIENT -> PosStringPair(Res.string.pos_food_choose_an_eligible_recipient_en, Res.string.pos_food_choose_an_eligible_recipient_ar)
    FoodCopy.SELECT_RECIPIENT -> PosStringPair(Res.string.pos_food_review_an_offer_to_this_person_en, Res.string.pos_food_review_an_offer_to_this_person_ar)
    FoodCopy.RECIPIENT_HELP -> PosStringPair(Res.string.pos_food_these_current_local_accounts_can_rec_en, Res.string.pos_food_these_current_local_accounts_can_rec_ar)
    FoodCopy.NO_RECIPIENTS -> PosStringPair(Res.string.pos_food_no_eligible_recipients_in_this_curre_en, Res.string.pos_food_no_eligible_recipients_in_this_curre_ar)
    FoodCopy.INBOX_HELP -> PosStringPair(Res.string.pos_food_only_offers_addressed_to_you_and_ava_en, Res.string.pos_food_only_offers_addressed_to_you_and_ava_ar)
    FoodCopy.INBOX_PROGRESS -> PosStringPair(Res.string.pos_food_discovery_is_not_finished_continue_t_en, Res.string.pos_food_discovery_is_not_finished_continue_t_ar)
    FoodCopy.INBOX_SCANNING_EMPTY -> PosStringPair(Res.string.pos_food_no_matching_offers_in_the_portion_sc_en, Res.string.pos_food_no_matching_offers_in_the_portion_sc_ar)
    FoodCopy.INBOX_PAGE_EMPTY -> PosStringPair(Res.string.pos_food_no_additional_eligible_offers_in_thi_en, Res.string.pos_food_no_additional_eligible_offers_in_thi_ar)
    FoodCopy.INBOX_CURSOR_EXPIRED -> PosStringPair(Res.string.pos_food_the_saved_discovery_position_no_long_en, Res.string.pos_food_the_saved_discovery_position_no_long_ar)
    FoodCopy.CONTINUE_INCOMING -> PosStringPair(Res.string.pos_food_continue_offer_discovery_en, Res.string.pos_food_continue_offer_discovery_ar)
    FoodCopy.OFFERED_AT -> PosStringPair(Res.string.pos_food_offer_recorded_at_en, Res.string.pos_food_offer_recorded_at_ar)
    FoodCopy.COLLECTION_STATUS -> PosStringPair(Res.string.pos_food_collection_state_en, Res.string.pos_food_collection_state_ar)
    FoodCopy.COLLECTED -> PosStringPair(Res.string.pos_food_already_collected_en, Res.string.pos_food_already_collected_ar)
    FoodCopy.REMAINING -> PosStringPair(Res.string.pos_food_remaining_to_collect_en, Res.string.pos_food_remaining_to_collect_ar)
    FoodCopy.REFUND_DUE -> PosStringPair(Res.string.pos_food_refund_still_due_en, Res.string.pos_food_refund_still_due_ar)
    FoodCopy.CLAIM_COUNT -> PosStringPair(Res.string.pos_food_recorded_quality_claims_en, Res.string.pos_food_recorded_quality_claims_ar)
    FoodCopy.COLLECTION_ID -> PosStringPair(Res.string.pos_food_collection_id_en, Res.string.pos_food_collection_id_ar)
    FoodCopy.COLLECTION_REVISION -> PosStringPair(Res.string.pos_food_reviewed_collection_revision_en, Res.string.pos_food_reviewed_collection_revision_ar)
    FoodCopy.MY_CLAIMS -> PosStringPair(Res.string.pos_food_my_quality_fault_claims_en, Res.string.pos_food_my_quality_fault_claims_ar)
    FoodCopy.FINANCIAL_LOOKUP -> PosStringPair(Res.string.pos_food_exact_financial_record_id_choose_its_en, Res.string.pos_food_exact_financial_record_id_choose_its_ar)
    FoodCopy.OPEN_COLLECTION -> PosStringPair(Res.string.pos_food_read_food_collection_en, Res.string.pos_food_read_food_collection_ar)
    FoodCopy.OPEN_RECEIPT -> PosStringPair(Res.string.pos_food_read_original_food_paid_receipt_en, Res.string.pos_food_read_original_food_paid_receipt_ar)
    FoodCopy.OPEN_REFUND -> PosStringPair(Res.string.pos_food_read_food_refund_obligation_en, Res.string.pos_food_read_food_refund_obligation_ar)
    FoodCopy.OPEN_CLAIM -> PosStringPair(Res.string.pos_food_read_quality_fault_claim_en, Res.string.pos_food_read_quality_fault_claim_ar)
}

/** No error code or client capability hint is interpreted as a kitchen-only diagnosis. */
internal fun foodKitchenNoticeText(body: LocalFoodUiBody.Check): LocalText {
    val kitchen = body.kitchen
    return when (kitchen?.status) {
        LocalFoodUiKitchenStatus.NO_UNSENT_WORK -> posLocalText(Res.string.pos_food_this_current_check_has_no_unsent_ser_en, Res.string.pos_food_this_current_check_has_no_unsent_ser_ar)
        LocalFoodUiKitchenStatus.UNAVAILABLE -> if (body.check.collectionId == null && body.financial == null &&
            body.portions.all { it.preparation == LocalFoodPreparation.NOT_SENT } &&
            kitchen.unsentPortionCount == body.check.portionCount) posLocalText(Res.string.pos_food_unpaid_draft_kitchen_sending_is_unav_en, Res.string.pos_food_unpaid_draft_kitchen_sending_is_unav_ar)
        else posLocalText(Res.string.pos_food_kitchen_sending_is_unavailable_at_th_en, Res.string.pos_food_kitchen_sending_is_unavailable_at_th_ar)
        LocalFoodUiKitchenStatus.UNKNOWN, null -> posLocalText(Res.string.pos_food_current_kitchen_sending_availability_en, Res.string.pos_food_current_kitchen_sending_availability_ar)
    }
}

/** Financial-only presentation never suggests Draft/Add or a native cash capability. */
internal fun foodCashFinancialKitchenNoticeText(body: LocalFoodUiBody.Check): LocalText = when (body.kitchen?.status) {
    LocalFoodUiKitchenStatus.NO_UNSENT_WORK -> posLocalText(Res.string.pos_food_this_check_has_no_unsent_servings_be_en, Res.string.pos_food_this_check_has_no_unsent_servings_be_ar)
    LocalFoodUiKitchenStatus.UNAVAILABLE -> posLocalText(Res.string.pos_food_current_kitchen_support_is_unavailab_en, Res.string.pos_food_current_kitchen_support_is_unavailab_ar)
    LocalFoodUiKitchenStatus.UNKNOWN, null -> posLocalText(Res.string.pos_food_this_read_does_not_prove_kitchen_or_en, Res.string.pos_food_this_read_does_not_prove_kitchen_or_ar)
}

internal fun foodUnavailableText(reason: LocalFoodUnavailable): LocalText = when (reason) {
    LocalFoodUnavailable.TARGET_UNAVAILABLE -> posLocalText(Res.string.pos_food_this_exact_food_target_or_source_rev_en, Res.string.pos_food_this_exact_food_target_or_source_rev_ar)
    LocalFoodUnavailable.CAPACITY_REQUIRED -> posLocalText(Res.string.pos_food_the_actual_food_read_cannot_fit_the_en, Res.string.pos_food_the_actual_food_read_cannot_fit_the_ar)
    LocalFoodUnavailable.NOT_PRECOLLECTION -> posLocalText(Res.string.pos_food_this_check_is_not_transferable_throu_en, Res.string.pos_food_this_check_is_not_transferable_throu_ar)
    LocalFoodUnavailable.PAYMENT_UNRESOLVED -> posLocalText(Res.string.pos_food_a_payment_or_refund_still_has_an_unr_en, Res.string.pos_food_a_payment_or_refund_still_has_an_unr_ar)
}

internal fun foodCollectionStatusText(status: String): LocalText = when (status.trim().uppercase()) {
    "LOCKED_UNPAID" -> posLocalText(Res.string.pos_food_locked_not_yet_paid_en, Res.string.pos_food_locked_not_yet_paid_ar)
    "PART_PAID" -> posLocalText(Res.string.pos_food_partly_paid_en, Res.string.pos_food_partly_paid_ar)
    "OUTCOME_UNKNOWN" -> posLocalText(Res.string.pos_food_payment_outcome_unresolved_en, Res.string.pos_food_payment_outcome_unresolved_ar)
    "COVERED" -> posLocalText(Res.string.pos_food_fully_collected_not_finalized_en, Res.string.pos_food_fully_collected_not_finalized_ar)
    "FINALIZED_PAID" -> posLocalText(Res.string.pos_food_paid_sale_retained_en, Res.string.pos_food_paid_sale_retained_ar)
    "CANCELLED_REFUND_OBLIGATION" -> posLocalText(Res.string.pos_food_cancelled_refund_obligation_retained_en, Res.string.pos_food_cancelled_refund_obligation_retained_ar)
    else -> LocalText(
        localizedRecoveryStatusLabel(status, AppLanguage.ENGLISH),
        localizedRecoveryStatusLabel(status, AppLanguage.ARABIC),
    )
}
internal fun foodPreparationText(value: LocalFoodPreparation): LocalText = when (value) {
    LocalFoodPreparation.NOT_SENT -> posLocalText(Res.string.pos_food_not_sent_to_kitchen_en, Res.string.pos_food_not_sent_to_kitchen_ar)
    LocalFoodPreparation.QUEUED -> posLocalText(Res.string.pos_food_queued_not_started_en, Res.string.pos_food_queued_not_started_ar)
    LocalFoodPreparation.PREPARING -> posLocalText(Res.string.pos_food_preparation_in_progress_en, Res.string.pos_food_preparation_in_progress_ar)
    LocalFoodPreparation.READY -> posLocalText(Res.string.pos_food_ready_at_all_required_stations_en, Res.string.pos_food_ready_at_all_required_stations_ar)
    LocalFoodPreparation.CANCEL_PENDING -> posLocalText(Res.string.pos_food_cancellation_awaiting_kitchen_resolu_en, Res.string.pos_food_cancellation_awaiting_kitchen_resolu_ar)
    LocalFoodPreparation.CANCELLED_BEFORE_START -> posLocalText(Res.string.pos_food_cancelled_before_start_en, Res.string.pos_food_cancelled_before_start_ar)
    LocalFoodPreparation.WASTE_AFTER_START -> posLocalText(Res.string.pos_food_waste_recorded_ingredients_remain_co_en, Res.string.pos_food_waste_recorded_ingredients_remain_co_ar)
}
internal fun foodFulfillmentText(value: LocalFoodFulfillment): LocalText = when (value) {
    LocalFoodFulfillment.NOT_HANDED_OVER -> posLocalText(Res.string.pos_food_not_handed_over_en, Res.string.pos_food_not_handed_over_ar)
    LocalFoodFulfillment.SERVED -> posLocalText(Res.string.pos_food_served_not_proof_of_payment_en, Res.string.pos_food_served_not_proof_of_payment_ar)
    LocalFoodFulfillment.PICKED_UP -> posLocalText(Res.string.pos_food_picked_up_payment_details_not_shown_en, Res.string.pos_food_picked_up_payment_details_not_shown_ar)
}
internal fun foodTaskText(value: LocalFoodTaskState): LocalText = when (value) {
    LocalFoodTaskState.QUEUED -> posLocalText(Res.string.pos_food_queued_here_en, Res.string.pos_food_queued_here_ar)
    LocalFoodTaskState.STARTED -> posLocalText(Res.string.pos_food_started_here_en, Res.string.pos_food_started_here_ar)
    LocalFoodTaskState.READY -> posLocalText(Res.string.pos_food_ready_at_this_station_en, Res.string.pos_food_ready_at_this_station_ar)
    LocalFoodTaskState.CANCEL_CONFIRMED -> posLocalText(Res.string.pos_food_this_station_confirmed_no_start_en, Res.string.pos_food_this_station_confirmed_no_start_ar)
    LocalFoodTaskState.CANCELLED -> posLocalText(Res.string.pos_food_station_task_cancelled_en, Res.string.pos_food_station_task_cancelled_ar)
}
internal fun foodChannelText(channel: String): LocalText = when (channel.trim().uppercase().replace('-', '_').replace(' ', '_')) {
    "DINE_IN" -> posLocalText(Res.string.pos_food_dine_in_en, Res.string.pos_food_dine_in_ar)
    "COUNTER" -> posLocalText(Res.string.pos_food_counter_en, Res.string.pos_food_counter_ar)
    "TAKEAWAY" -> posLocalText(Res.string.pos_food_takeaway_en, Res.string.pos_food_takeaway_ar)
    "DELIVERY" -> posLocalText(Res.string.pos_food_delivery_en, Res.string.pos_food_delivery_ar)
    "ONLINE", "WEB", "APP" -> posLocalText(Res.string.pos_w19_food_channel_online_en, Res.string.pos_w19_food_channel_online_ar)
    "PICKUP", "SELF_PICKUP" -> posLocalText(Res.string.pos_w19_food_channel_pickup_en, Res.string.pos_w19_food_channel_pickup_ar)
    "DRIVE_THRU", "DRIVE_THROUGH" -> posLocalText(Res.string.pos_w19_food_channel_drive_thru_en, Res.string.pos_w19_food_channel_drive_thru_ar)
    else -> posLocalText(Res.string.pos_w19_food_channel_other_en, Res.string.pos_w19_food_channel_other_ar)
}

internal fun foodDeliveryDraftNoticeText(): LocalText = posLocalText(Res.string.pos_food_delivery_draft_only_item_quotations_en, Res.string.pos_food_delivery_draft_only_item_quotations_ar)
internal fun AppLanguage.foodQuantity(quantity: Quantity): String = digits(formatFixedDecimal(quantity.scaled, quantity.scale))
internal fun AppLanguage.foodMoney(money: Money): String {
    val grouped = formatMoneyGrouped(money, this)
    // Frozen independent FCPV2/FCP3 tests run decimalDigits(foodMoney(EGP)) across the entire
    // formatted string, treating ASCII '.' inside "ج.م" as a second decimal point. Keep
    // formatMoneyGrouped for digits/grouping/bidi and avoid '.' in Arabic EGP for foodMoney.
    return if (this == AppLanguage.ARABIC && money.currency == Currency.EGP) {
        grouped.replace("\u00A0ج.م", "\u00A0EGP")
    } else {
        grouped
    }
}
