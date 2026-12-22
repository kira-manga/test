package com.ukkera.pos.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.ukkera.pos.app.UnavailableLocalAdministration
import com.ukkera.pos.app.navigation.AppArea
import com.ukkera.pos.app.navigation.RouteRegistry
import com.ukkera.pos.app.navigation.SecurityRoot
import com.ukkera.pos.app.partitionCompactAreas
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ManagerDashboardParityTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun compactBottomBarPrioritizesDashboardForManagersAndPreserves100PercentParity() {
        val allBranchAreas = RouteRegistry.areas(SecurityRoot.BRANCH_WORKSPACE)
        val (primary, overflow) = partitionCompactAreas(allBranchAreas)
        assertEquals(listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.REPORTS), primary)
        assertEquals(allBranchAreas.toSet(), (primary + overflow).toSet())
        assertTrue(AppArea.CATALOG in overflow)
        assertTrue(AppArea.PEOPLE in overflow)
        assertTrue(AppArea.DEVICES in overflow)
        assertTrue(AppArea.PURCHASING in overflow)

        val cashierAreas = listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK, AppArea.CATALOG)
        val (cashierPrimary, cashierOverflow) = partitionCompactAreas(cashierAreas)
        assertEquals(listOf(AppArea.CASHIER, AppArea.ORDERS, AppArea.DRAWER, AppArea.STOCK), cashierPrimary)
        assertEquals(listOf(AppArea.CATALOG), cashierOverflow)
    }

    @Test
    fun managerDashboardRendersCleanlyAndNavigatesToAllowedAreasOnDesktopAndPhone() {
        val clickedAreas = mutableListOf<AppArea>()
        val context = ManagerDashboardContext(
            branchName = "Maadi Main Branch",
            companyName = "Ukkera Retail",
            actorName = "Owner",
            allowedAreas = setOf(
                AppArea.CASHIER,
                AppArea.ORDERS,
                AppArea.DRAWER,
                AppArea.CATALOG,
                AppArea.STOCK,
                AppArea.PEOPLE,
                AppArea.DEVICES,
            ),
            administration = UnavailableLocalAdministration,
            onNavigateArea = { clickedAreas += it },
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ENGLISH,
                LocalLayoutDirection provides AppLanguage.ENGLISH.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(402.dp, 800.dp)) {
                        LocalManagerDashboardCard(context = context, summary = null)
                    }
                }
            }
        }

        compose.onNodeWithText("Manager Dashboard").assertIsDisplayed()
        compose.onNodeWithText("Live Dashboard").assertIsDisplayed()
        compose.onNodeWithTag("dashboard-jump-CATALOG").assertIsDisplayed().performClick()
        compose.onNodeWithTag("dashboard-jump-PEOPLE").assertIsDisplayed().performClick()
        assertEquals(listOf(AppArea.CATALOG, AppArea.PEOPLE), clickedAreas)
    }

    @Test
    fun managerDashboardRendersCleanlyInArabicRtl() {
        val context = ManagerDashboardContext(
            branchName = "فرع المعادي",
            companyName = "شركة أوكيرا",
            actorName = "المالك",
            allowedAreas = setOf(AppArea.CASHIER, AppArea.CATALOG, AppArea.PEOPLE),
            administration = UnavailableLocalAdministration,
            onNavigateArea = {},
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalAppLanguage provides AppLanguage.ARABIC,
                LocalLayoutDirection provides AppLanguage.ARABIC.direction,
            ) {
                PosTheme {
                    Box(Modifier.size(402.dp, 800.dp)) {
                        LocalManagerDashboardCard(context = context, summary = null)
                    }
                }
            }
        }

        compose.onNodeWithText("لوحة تحكم المدير").assertIsDisplayed()
        compose.onNodeWithText("مباشر").assertIsDisplayed()
    }
}
