package com.ukkera.pos.app.ui

import com.ukkera.pos.app.navigation.AppRoute
import com.ukkera.pos.app.LocalWorkflow

/** Pure presentation mapping. A protected controller always keeps its own entry token. */
internal class WorkflowPresentationOwner(val route: AppRoute) {
    val workflow: LocalWorkflow? get() = when (route) {
        AppRoute.Kitchen -> LocalWorkflow.KITCHEN
        AppRoute.Returns -> LocalWorkflow.RETURNS
        AppRoute.Fulfillment -> LocalWorkflow.FULFILLMENT
        AppRoute.OrderExceptions -> LocalWorkflow.EXCEPTIONS
        AppRoute.StockReceiving, AppRoute.PurchasingReceiving -> LocalWorkflow.RECEIVING
        else -> null
    }

    val catalogStep: CatalogPublicationStep get() = when (route) {
        AppRoute.QuickAddProduct -> CatalogPublicationStep.QUICK_ADD
        AppRoute.DetailedProduct -> CatalogPublicationStep.PRODUCT_SKU
        AppRoute.PricePolicy -> CatalogPublicationStep.PRICE_POLICY
        AppRoute.FoodConfiguration -> CatalogPublicationStep.FOOD_CONFIG
        AppRoute.ReturnRights -> CatalogPublicationStep.RETURN_RIGHTS
        AppRoute.CatalogRelease -> CatalogPublicationStep.CATALOG_RELEASE
        AppRoute.SerialRegistration -> CatalogPublicationStep.SERIAL_REGISTRATION
        else -> CatalogPublicationStep.NONE
    }

    fun destination(step: CatalogPublicationStep): AppRoute = when (step) {
        CatalogPublicationStep.QUICK_ADD -> AppRoute.QuickAddProduct
        CatalogPublicationStep.PRODUCT_SKU -> AppRoute.DetailedProduct
        CatalogPublicationStep.PRICE_POLICY -> AppRoute.PricePolicy
        CatalogPublicationStep.FOOD_CONFIG -> AppRoute.FoodConfiguration
        CatalogPublicationStep.RETURN_RIGHTS -> AppRoute.ReturnRights
        CatalogPublicationStep.CATALOG_RELEASE -> AppRoute.CatalogRelease
        CatalogPublicationStep.SERIAL_REGISTRATION -> AppRoute.SerialRegistration
        CatalogPublicationStep.NONE -> AppRoute.Catalog
    }
}
