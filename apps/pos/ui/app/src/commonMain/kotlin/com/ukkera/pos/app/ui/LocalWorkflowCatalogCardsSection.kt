package com.ukkera.pos.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.ConfigurationCardKind
import com.ukkera.pos.app.EntryViewModel
import com.ukkera.pos.app.LocalSessionAttachmentKey
import com.ukkera.pos.app.LocalWorkflowController
import com.ukkera.pos.app.LocalWorkspaceState
import com.ukkera.pos.app.RuntimePresentation
import com.ukkera.pos.app.UkkeraRuntime
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.NavigationToken
import com.ukkera.pos.app.resources.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

internal data class CatalogQuickAddBanner(
    val attachmentKey: LocalSessionAttachmentKey?,
    val summary: QuickAddPublishedSummary,
)

/**
 * Holds the most recent Quick Add confirmation banner across the pushed `QuickAddProduct -> Catalog`
 * back navigation, scoped to the active [LocalSessionAttachmentKey] so nothing leaks across sessions.
 */
internal object CatalogQuickAddBannerStore {
    private val mutableBanner = MutableStateFlow<CatalogQuickAddBanner?>(null)
    val banner: StateFlow<CatalogQuickAddBanner?> = mutableBanner.asStateFlow()

    fun publish(attachmentKey: LocalSessionAttachmentKey?, summary: QuickAddPublishedSummary) {
        mutableBanner.value = CatalogQuickAddBanner(attachmentKey, summary)
    }

    fun dismiss() {
        mutableBanner.value = null
    }

    fun clearIfDifferentAttachment(attachmentKey: LocalSessionAttachmentKey?) {
        val current = mutableBanner.value ?: return
        if (current.attachmentKey != attachmentKey) {
            mutableBanner.value = null
        }
    }
}

@Composable
internal fun DismissibleSuccessBanner(
    text: String,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val tokens = LocalUkkeraTokens.current
    val tone = tokens.status.success
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = tone.surface,
        shape = RoundedCornerShape(tokens.radius.xl),
        border = BorderStroke(1.dp, tone.border),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PosIcon(Glyph.CHECK_CIRCLE, tint = tone.text, modifier = Modifier.size(18.dp))
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = tone.text,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.touchTarget(),
            ) {
                PosIcon(
                    Glyph.CLOSE,
                    description = posText(Res.string.pos_w14_dismiss_notice_en, Res.string.pos_w14_dismiss_notice_ar),
                    tint = tone.text,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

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
    val foodWorkflowEnabled = runtimePresentation.display?.uiHints?.allowedWorkflows?.contains(
        com.ukkera.pos.app.LocalWorkflow.FOOD,
    ) != false
    val availableSections = CatalogAvailableSections(
        canAuthorCatalog = canAuthorCatalog,
        showDetailedForm = canAuthorCatalog,
        showPricePolicy = canAuthorCatalog && catalogGw.pricePolicies.configured,
        showFoodConfig = canAuthorCatalog && catalogGw.foodConfiguration.configured && foodWorkflowEnabled,
        showReturnRights = canAuthorCatalog && catalogGw.returnRights.configured,
        showCatalogRelease = canAuthorCatalog && catalogGw.releases.configured,
        showSerialRegistration = canAuthorCatalog && catalogGw.serialRegistrations.configured,
    )
    // Quick Add reads the live catalog directly on the Master during prepare(); do not block
    // submission merely because the product list page has not finished rendering yet.
    val mayStartQuickAdd = !state.managerOrderReview && !state.working && state.actionApproval == null &&
        !state.attachmentReviewRequired && !state.recoveryRequired && state.form == null &&
        state.formInput == null && !state.purchasingDocuments.hasDraft

    if (catalogStep == CatalogPublicationStep.NONE) item(key = "catalog-quick-add-confirmation-banner") {
        LaunchedEffect(runtimePresentation.localAttachment) {
            CatalogQuickAddBannerStore.clearIfDifferentAttachment(runtimePresentation.localAttachment)
        }
        val currentBanner by CatalogQuickAddBannerStore.banner.collectAsState()
        val activeBanner = currentBanner?.takeIf { it.attachmentKey == runtimePresentation.localAttachment }
        if (activeBanner != null) {
            val language = LocalAppLanguage.current
            val productName = language.text(activeBanner.summary.displayName)
            val bannerText = when {
                activeBanner.summary.openingStockPosted -> posText(
                    Res.string.pos_w14_catalog_product_added_with_stock_en,
                    Res.string.pos_w14_catalog_product_added_with_stock_ar,
                    productName,
                )
                activeBanner.summary.openingStockSkipped -> posText(
                    Res.string.pos_w14_catalog_product_added_stock_skipped_en,
                    Res.string.pos_w14_catalog_product_added_stock_skipped_ar,
                    productName,
                )
                else -> posText(
                    Res.string.pos_w14_catalog_product_added_en,
                    Res.string.pos_w14_catalog_product_added_ar,
                    productName,
                )
            }
            DismissibleSuccessBanner(
                text = bannerText,
                onDismiss = CatalogQuickAddBannerStore::dismiss,
                modifier = Modifier.testTag("catalog-quick-add-confirmation-banner"),
            )
        }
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
        val closeQuickAdd: () -> Unit = {
            guards.quickAdd.draft = false
            guards.quickAdd.working = false
            controller.companyCatalogGuard(guards.companyHasDraft, guards.companyCatalog.working)
            onSelectStep(CatalogPublicationStep.NONE)
        }
        LocalQuickAddProductCard(
            runtime = runtime,
            token = token,
            parentReady = baseParentReady && !guards.otherCardsBusy(excludeQuickAdd = true),
            mayStartNew = mayStartQuickAdd,
            blockedByWorking = state.working,
            blockedByRecovery = state.hasConfirmedRecoveryBlocker || (!state.pendingLoaded && !state.working),
            blockedByAttachment = state.attachmentReviewRequired,
            onRefreshBlocked = { controller.refreshConfigurationPending(token) },
            guardChanged = { draft, working ->
                guards.quickAdd.draft = draft
                guards.quickAdd.working = working
                controller.companyCatalogGuard(guards.companyHasDraft, guards.quickAdd.working || guards.companyCatalog.working)
            },
            employeeAccessDenied = employeeAccessDenied,
            onPublished = { activeToken -> runtime.notifyPendingChanged(); invalidateParent(activeToken); controller.refresh(activeToken) },
            onPublishedSummary = { _, summary ->
                CatalogQuickAddBannerStore.publish(runtimePresentation.localAttachment, summary)
                closeQuickAdd()
            },
            onPendingRecovery = { activeToken -> runtime.notifyPendingChanged(); invalidateParent(activeToken); controller.refreshConfigurationPending(activeToken) },
            onClose = closeQuickAdd,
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
