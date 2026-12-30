package com.ukkera.pos.app.ui

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.ukkera.pos.app.ConfigurationCardKind
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*

internal class CatalogCardGuardFlags {
    var draft by mutableStateOf(false)
    var working by mutableStateOf(false)

    fun clear() {
        draft = false
        working = false
    }
}

/**
 * Replaces the 14 separate per-card draft/working booleans previously held in `LocalWorkflowScreen`,
 * preserving per-card presentation-lifetime resets and controller guard synchronization.
 */
internal class CatalogPublicationGuardState(
    private val model: EntryViewModel,
    val companyCatalog: CatalogCardGuardFlags,
    val quickAdd: CatalogCardGuardFlags,
    val foodConfiguration: CatalogCardGuardFlags,
    val returnRights: CatalogCardGuardFlags,
    val pricePolicy: CatalogCardGuardFlags,
    val catalogRelease: CatalogCardGuardFlags,
    val serialRegistration: CatalogCardGuardFlags,
    val presentationIdentityKey: List<Any>,
) {
    val companyHasDraft: Boolean get() = companyCatalog.draft || quickAdd.draft || model.companyCatalogDrafts.hasDraft
    val foodHasDraft: Boolean get() = foodConfiguration.draft || model.foodConfigurationDrafts.hasDraft
    val returnRightsHasDraft: Boolean get() = returnRights.draft || model.returnRightsDrafts.hasDraft
    val pricePolicyHasDraft: Boolean get() = pricePolicy.draft || model.pricePolicyDrafts.hasDraft
    val catalogReleaseHasDraft: Boolean get() = catalogRelease.draft || model.catalogReleaseDrafts.hasDraft
    val serialRegistrationHasDraft: Boolean get() = serialRegistration.draft || model.serialRegistrationDrafts.hasDraft

    val quickAddBusy: Boolean get() = quickAdd.draft || quickAdd.working
    val companyCatalogCardBusy: Boolean get() = companyCatalog.draft || model.companyCatalogDrafts.hasDraft || companyCatalog.working
    val companyCatalogBusy: Boolean get() = companyCatalogCardBusy || quickAddBusy
    val foodConfigurationBusy: Boolean get() = foodHasDraft || foodConfiguration.working
    val returnRightsBusy: Boolean get() = returnRightsHasDraft || returnRights.working
    val pricePolicyBusy: Boolean get() = pricePolicyHasDraft || pricePolicy.working
    val catalogReleaseBusy: Boolean get() = catalogReleaseHasDraft || catalogRelease.working
    val serialRegistrationBusy: Boolean get() = serialRegistrationHasDraft || serialRegistration.working

    val anyBusy: Boolean get() = companyCatalogBusy || foodConfigurationBusy || returnRightsBusy ||
        pricePolicyBusy || catalogReleaseBusy || serialRegistrationBusy

    fun otherCardsBusy(excluding: ConfigurationCardKind? = null, excludeQuickAdd: Boolean = false): Boolean =
        (!excludeQuickAdd && quickAddBusy) ||
            (excluding != ConfigurationCardKind.COMPANY_CATALOG && companyCatalogCardBusy) ||
            (excluding != ConfigurationCardKind.FOOD_CONFIGURATION && foodConfigurationBusy) ||
            (excluding != ConfigurationCardKind.RETURN_RIGHTS && returnRightsBusy) ||
            (excluding != ConfigurationCardKind.PRICE_POLICY && pricePolicyBusy) ||
            (excluding != ConfigurationCardKind.CATALOG_RELEASE && catalogReleaseBusy) ||
            (excluding != ConfigurationCardKind.SERIAL_REGISTRATION && serialRegistrationBusy)

    fun clearAll() {
        companyCatalog.clear()
        quickAdd.clear()
        foodConfiguration.clear()
        returnRights.clear()
        pricePolicy.clear()
        catalogRelease.clear()
        serialRegistration.clear()
    }

    fun clearAndSyncDenied(controller: LocalWorkflowController) {
        clearAll()
        controller.companyCatalogGuard(false, false)
        controller.foodConfigurationGuard(false, false)
        controller.returnRightsGuard(false, false)
        controller.pricePolicyGuard(false, false)
        controller.catalogReleaseGuard(false, false)
        controller.serialRegistrationGuard(false, false)
    }

    fun syncGuardsTo(controller: LocalWorkflowController) {
        controller.companyCatalogGuard(companyHasDraft, companyCatalog.working || quickAdd.working)
        controller.foodConfigurationGuard(foodHasDraft, foodConfiguration.working)
        controller.returnRightsGuard(returnRightsHasDraft, returnRights.working)
        controller.pricePolicyGuard(pricePolicyHasDraft, pricePolicy.working)
        controller.catalogReleaseGuard(catalogReleaseHasDraft, catalogRelease.working)
        controller.serialRegistrationGuard(serialRegistrationHasDraft, serialRegistration.working)
    }
}

@Composable
internal fun rememberCatalogPublicationGuardState(
    controller: LocalWorkflowController,
    model: EntryViewModel,
    area: AppArea,
): CatalogPublicationGuardState {
    val companyPresentation = model.companyCatalogDrafts.lifetime.identity
    val foodPresentation = model.foodConfigurationDrafts.lifetime.identity
    val returnRightsPresentation = model.returnRightsDrafts.lifetime.identity
    val pricePolicyPresentation = model.pricePolicyDrafts.lifetime.identity
    val serialRegistrationPresentation = model.serialRegistrationDrafts.lifetime.identity
    val catalogReleasePresentation = model.catalogReleaseDrafts.lifetime.identity

    val companyCatalog = remember(controller, companyPresentation) { CatalogCardGuardFlags() }
    val quickAdd = remember(controller, area) { CatalogCardGuardFlags() }
    val foodConfiguration = remember(controller, foodPresentation) { CatalogCardGuardFlags() }
    val returnRights = remember(controller, returnRightsPresentation) { CatalogCardGuardFlags() }
    val pricePolicy = remember(controller, pricePolicyPresentation) { CatalogCardGuardFlags() }
    val catalogRelease = remember(controller, catalogReleasePresentation) { CatalogCardGuardFlags() }
    val serialRegistration = remember(controller, serialRegistrationPresentation) { CatalogCardGuardFlags() }

    val identityKey = remember(
        companyPresentation, foodPresentation, returnRightsPresentation,
        pricePolicyPresentation, catalogReleasePresentation, serialRegistrationPresentation,
    ) {
        listOf(
            companyPresentation, foodPresentation, returnRightsPresentation,
            pricePolicyPresentation, catalogReleasePresentation, serialRegistrationPresentation,
        )
    }

    return remember(
        model, companyCatalog, quickAdd, foodConfiguration, returnRights,
        pricePolicy, catalogRelease, serialRegistration, identityKey,
    ) {
        CatalogPublicationGuardState(
            model = model,
            companyCatalog = companyCatalog,
            quickAdd = quickAdd,
            foodConfiguration = foodConfiguration,
            returnRights = returnRights,
            pricePolicy = pricePolicy,
            catalogRelease = catalogRelease,
            serialRegistration = serialRegistration,
            presentationIdentityKey = identityKey,
        )
    }
}

internal fun LazyListScope.catalogPublicationItems(
    runtime: UkkeraRuntime,
    runtimePresentation: RuntimePresentation,
    model: EntryViewModel,
    controller: LocalWorkflowController,
    state: LocalWorkspaceState,
    token: NavigationToken,
    guards: CatalogPublicationGuardState,
    otherBusy: Boolean,
    showCatalogPublicationCards: Boolean,
    catalogStep: CatalogPublicationStep,
    onSelectStep: (CatalogPublicationStep) -> Unit,
    employeeAccessDenied: () -> Unit,
) {
    if (!showCatalogPublicationCards) return
    fun invalidateParent(activeToken: NavigationToken) {
        if (runtime.navigator.isActiveEntry(activeToken) && activeToken.entryId == token.entryId)
            runtime.rootScope.pausedCatalogParent(runtime.navigator.state.value.activeStack)?.invalidateCatalogPage()
    }
    val baseParentReady = !state.attachmentReviewRequired && !otherBusy && state.form == null && !state.formFrozen
    val catalogGw = controller.companyCatalogGateway
    val canAuthorCatalog = catalogGw.configured &&
        (runtimePresentation.display?.uiHints?.canAuthorCatalog ?: true)
    val availableSections = CatalogAvailableSections(
        canAuthorCatalog = canAuthorCatalog,
        showDetailedForm = canAuthorCatalog,
        showPricePolicy = canAuthorCatalog && catalogGw.pricePolicies.configured,
        showFoodConfig = canAuthorCatalog && catalogGw.foodConfiguration.configured,
        showReturnRights = canAuthorCatalog && catalogGw.returnRights.configured,
        showCatalogRelease = canAuthorCatalog && catalogGw.releases.configured,
        showSerialRegistration = canAuthorCatalog && catalogGw.serialRegistrations.configured,
    )
    // Quick Add reads the live catalog directly on the Master during prepare(); do not block
    // submission merely because the product list page has not finished rendering yet.
    val mayStartQuickAdd = !state.managerOrderReview && !state.working && state.actionApproval == null &&
        !state.attachmentReviewRequired && !state.recoveryRequired && state.form == null &&
        state.formInput == null && !state.purchasingDocuments.hasDraft

    if (catalogStep != CatalogPublicationStep.NONE) item(key = "catalog-subview-breadcrumb") {
        val currentTitle = when (catalogStep) {
            CatalogPublicationStep.QUICK_ADD -> posText(Res.string.pos_w12_b3_step_quick_add_en, Res.string.pos_w12_b3_step_quick_add_ar)
            CatalogPublicationStep.PRODUCT_SKU -> posText(Res.string.pos_w12_b3_step_product_sku_en, Res.string.pos_w12_b3_step_product_sku_ar)
            CatalogPublicationStep.PRICE_POLICY -> posText(Res.string.pos_w12_b3_step_price_policy_en, Res.string.pos_w12_b3_step_price_policy_ar)
            CatalogPublicationStep.FOOD_CONFIG -> posText(Res.string.pos_w12_b3_step_food_config_en, Res.string.pos_w12_b3_step_food_config_ar)
            CatalogPublicationStep.RETURN_RIGHTS -> posText(Res.string.pos_w12_b3_step_return_rights_en, Res.string.pos_w12_b3_step_return_rights_ar)
            CatalogPublicationStep.CATALOG_RELEASE -> posText(Res.string.pos_w12_b3_step_catalog_release_en, Res.string.pos_w12_b3_step_catalog_release_ar)
            CatalogPublicationStep.SERIAL_REGISTRATION -> posText(Res.string.pos_w12_b3_step_serial_registration_en, Res.string.pos_w12_b3_step_serial_registration_ar)
            CatalogPublicationStep.NONE -> ""
        }
        PosBreadcrumbHeader(
            parentTitle = posText(Res.string.pos_w12_b3_catalog_parent_title_en, Res.string.pos_w12_b3_catalog_parent_title_ar),
            currentTitle = currentTitle,
            onBack = {
                if (catalogStep == CatalogPublicationStep.QUICK_ADD && !guards.quickAdd.working) {
                    guards.quickAdd.draft = false
                    controller.companyCatalogGuard(guards.companyHasDraft, guards.quickAdd.working || guards.companyCatalog.working)
                }
                onSelectStep(CatalogPublicationStep.NONE)
            },
        )
    }
    if (catalogStep == CatalogPublicationStep.NONE) item(key = "catalog-quick-guide-stepper") {
        LocalCatalogQuickGuideCard(
            onOpen = onSelectStep,
            enabled = !state.working && state.form == null && !state.formFrozen,
            canAuthorCatalog = canAuthorCatalog,
            available = availableSections,
        )
    }
    if (catalogStep == CatalogPublicationStep.QUICK_ADD) item(key = "quick-add-product-card") {
        LocalQuickAddProductCard(
            runtime = runtime,
            token = token,
            parentReady = baseParentReady && !guards.otherCardsBusy(excludeQuickAdd = true),
            mayStartNew = mayStartQuickAdd,
            blockedByWorking = state.working || (!state.pendingLoaded && !state.hasConfirmedRecoveryBlocker),
            blockedByRecovery = state.hasConfirmedRecoveryBlocker,
            blockedByAttachment = state.attachmentReviewRequired,
            onRefreshBlocked = { controller.refreshConfigurationPending(token) },
            guardChanged = { draft, working ->
                guards.quickAdd.draft = draft
                guards.quickAdd.working = working
                controller.companyCatalogGuard(guards.companyHasDraft, guards.quickAdd.working || guards.companyCatalog.working)
            },
            employeeAccessDenied = employeeAccessDenied,
            onPublished = { activeToken -> runtime.notifyPendingChanged(); invalidateParent(activeToken); controller.refresh(activeToken) },
            onPendingRecovery = { activeToken -> runtime.notifyPendingChanged(); invalidateParent(activeToken); controller.refreshConfigurationPending(activeToken) },
            onClose = {
                guards.quickAdd.draft = false
                controller.companyCatalogGuard(guards.companyHasDraft, guards.quickAdd.working || guards.companyCatalog.working)
                onSelectStep(CatalogPublicationStep.NONE)
            },
            workHost = model.publicationWorkHost,
        )
    }
    if (catalogStep == CatalogPublicationStep.PRODUCT_SKU) item(key = "native-company-catalog-publication") {
        LocalCompanyCatalogPublicationCard(
            runtime, token, model.companyCatalogDrafts,
            parentReady = baseParentReady && !guards.otherCardsBusy(ConfigurationCardKind.COMPANY_CATALOG),
            mayStartNew = state.canStart,
            employeeAccessDenied = employeeAccessDenied,
            guardChanged = { draft, working ->
                guards.companyCatalog.draft = draft
                guards.companyCatalog.working = working
                controller.companyCatalogGuard(guards.companyHasDraft, guards.quickAdd.working || guards.companyCatalog.working)
            },
            activationStaged = { runtime.notifyPendingChanged(); invalidateParent(it); controller.refreshConfigurationPending(it) },
            workHost = model.publicationWorkHost,
        )
    }
    if (catalogStep == CatalogPublicationStep.FOOD_CONFIG) item(key = "native-company-food-configuration") {
        LocalFoodConfigurationCard(
            runtime, token, model.foodConfigurationDrafts,
            parentReady = baseParentReady && !guards.otherCardsBusy(ConfigurationCardKind.FOOD_CONFIGURATION),
            mayStartNew = state.canStart,
            employeeAccessDenied = employeeAccessDenied,
            guardChanged = { draft, working ->
                guards.foodConfiguration.draft = draft
                guards.foodConfiguration.working = working
                controller.foodConfigurationGuard(draft || model.foodConfigurationDrafts.hasDraft, working)
            },
            activationStaged = { runtime.notifyPendingChanged(); invalidateParent(it); controller.refreshConfigurationPending(it) },
            workHost = model.publicationWorkHost,
        )
    }
    if (catalogStep == CatalogPublicationStep.RETURN_RIGHTS) item(key = "native-company-return-rights") {
        LocalReturnRightsPublicationCard(
            runtime, token, model.returnRightsDrafts,
            parentReady = baseParentReady && !guards.otherCardsBusy(ConfigurationCardKind.RETURN_RIGHTS),
            mayStartNew = state.canStart,
            employeeAccessDenied = employeeAccessDenied,
            guardChanged = { draft, working ->
                guards.returnRights.draft = draft
                guards.returnRights.working = working
                controller.returnRightsGuard(draft || model.returnRightsDrafts.hasDraft, working)
            },
            activationStaged = { runtime.notifyPendingChanged(); invalidateParent(it); controller.refreshConfigurationPending(it) },
            workHost = model.publicationWorkHost,
        )
    }
    if (catalogStep == CatalogPublicationStep.PRICE_POLICY) item(key = "native-company-price-policy") {
        LocalPricePolicyPublicationCard(
            runtime, token, model.pricePolicyDrafts,
            parentReady = baseParentReady && !guards.otherCardsBusy(ConfigurationCardKind.PRICE_POLICY),
            mayStartNew = state.canStart,
            employeeAccessDenied = employeeAccessDenied,
            guardChanged = { draft, working ->
                guards.pricePolicy.draft = draft
                guards.pricePolicy.working = working
                controller.pricePolicyGuard(draft || model.pricePolicyDrafts.hasDraft, working)
            },
            receiptStaged = { runtime.notifyPendingChanged(); invalidateParent(it); controller.refreshConfigurationPending(it) },
            workHost = model.publicationWorkHost,
        )
    }
    if (catalogStep == CatalogPublicationStep.CATALOG_RELEASE) item(key = "native-company-catalog-release") {
        LocalCatalogReleasePublicationCard(
            runtime, token, model.catalogReleaseDrafts,
            parentReady = baseParentReady && !guards.otherCardsBusy(ConfigurationCardKind.CATALOG_RELEASE),
            mayStartNew = state.canStart,
            employeeAccessDenied = employeeAccessDenied,
            guardChanged = { draft, working ->
                guards.catalogRelease.draft = draft
                guards.catalogRelease.working = working
                controller.catalogReleaseGuard(draft || model.catalogReleaseDrafts.hasDraft, working)
            },
            activationStaged = { runtime.notifyPendingChanged(); invalidateParent(it); controller.refreshConfigurationPending(it) },
            workHost = model.publicationWorkHost,
        )
    }
    if (catalogStep == CatalogPublicationStep.SERIAL_REGISTRATION) item(key = "native-company-serial-registration") {
        LocalSerialRegistrationPublicationCard(
            runtime, token, model.serialRegistrationDrafts,
            parentReady = baseParentReady && !guards.otherCardsBusy(ConfigurationCardKind.SERIAL_REGISTRATION),
            mayStartNew = state.canStart,
            employeeAccessDenied = employeeAccessDenied,
            guardChanged = { draft, working ->
                guards.serialRegistration.draft = draft
                guards.serialRegistration.working = working
                controller.serialRegistrationGuard(draft || model.serialRegistrationDrafts.hasDraft, working)
            },
            activationStaged = { runtime.notifyPendingChanged(); invalidateParent(it); controller.refreshConfigurationPending(it) },
            workHost = model.publicationWorkHost,
        )
    }
}
