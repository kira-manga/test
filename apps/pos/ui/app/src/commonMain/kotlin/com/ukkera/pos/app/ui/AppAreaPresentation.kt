package com.ukkera.pos.app.ui

import androidx.compose.runtime.Composable
import com.ukkera.pos.app.navigation.AppArea


@Composable
internal fun areaTitle(area: AppArea): String = copy(when (area) {
    AppArea.START -> Copy.CHOOSE_WORKSPACE
    AppArea.SIGN_IN -> Copy.SIGN_IN
    AppArea.SESSION -> Copy.SESSION_ACCESS
    AppArea.CASHIER -> Copy.CASHIER
    AppArea.ORDERS -> Copy.ORDERS
    AppArea.DRAWER -> Copy.DRAWER
    AppArea.STOCK -> Copy.STOCK
    AppArea.REPORTS -> Copy.REPORTS
    AppArea.SETUP -> Copy.SETUP
    AppArea.CATALOG -> Copy.CATALOG
    AppArea.PEOPLE -> Copy.PEOPLE
    AppArea.PURCHASING -> Copy.PURCHASING
    AppArea.DEVICES -> Copy.DEVICES
    AppArea.COMPANY_SETTINGS -> Copy.COMPANY_SETTINGS
})

internal fun areaGlyph(area: AppArea): Glyph = when (area) {
    AppArea.CASHIER -> Glyph.BAG
    AppArea.ORDERS -> Glyph.ORDER
    AppArea.DRAWER -> Glyph.WALLET
    AppArea.STOCK -> Glyph.BOX
    AppArea.CATALOG -> Glyph.GRID
    AppArea.REPORTS -> Glyph.CHART
    AppArea.PEOPLE, AppArea.SIGN_IN -> Glyph.PERSON
    AppArea.SESSION -> Glyph.LOCK
    AppArea.PURCHASING -> Glyph.TRUCK
    AppArea.DEVICES -> Glyph.PRINTER
    else -> Glyph.SETTINGS
}
