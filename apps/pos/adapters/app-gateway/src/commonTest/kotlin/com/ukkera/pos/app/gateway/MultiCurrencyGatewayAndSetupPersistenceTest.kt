package com.ukkera.pos.app.gateway

import com.ukkera.pos.app.LocalField
import com.ukkera.pos.app.LocalScalarInput
import com.ukkera.pos.app.LocalScalarValue
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.gateway.setup.InMemoryLocalMasterHeadCustody
import com.ukkera.pos.app.gateway.setup.LocalEmployeeSetupIntents
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchRecord
import com.ukkera.pos.app.gateway.setup.LocalMasterLaunchStorage
import com.ukkera.pos.app.gateway.setup.LocalMasterQuickBranchProfile
import com.ukkera.pos.app.gateway.setup.LocalSetupClient
import com.ukkera.pos.app.gateway.setup.LocalSetupCoordinator
import com.ukkera.pos.app.gateway.setup.LocalSetupEmployeeConnection
import com.ukkera.pos.app.gateway.setup.LocalSetupExecution
import com.ukkera.pos.app.gateway.setup.LocalSetupIntentStorage
import com.ukkera.pos.app.gateway.setup.LocalSetupMaster
import com.ukkera.pos.app.gateway.setup.LocalSetupMasterOpenResult
import com.ukkera.pos.app.gateway.setup.LocalSetupNativeServices
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.database.LocalMasterInstallationReceiptOpenResult
import com.ukkera.pos.sales.store.LocalOrderManualDiscountKindV1
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.LocalProvisionerOpenResult
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.security.SelfOwnedLocalSecurityContext
import com.ukkera.pos.security.SelfOwnedNativeOpenResult
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class MultiCurrencyGatewayAndSetupPersistenceTest {
    @Test
    fun inputValuesAndMoneyFieldRespectTwoAndThreeDecimalCurrencies() {
        val usdInput = InputValues(
            listOf(LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("25.50"))),
            defaultCurrency = Currency.USD,
        )
        assertEquals(Money(Currency.USD, 25_50L), usdInput.money(LocalField.AMOUNT))
        usdInput.finish()

        val kwdInput = InputValues(
            listOf(LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("12.750"))),
            defaultCurrency = Currency.KWD,
        )
        assertEquals(Money(Currency.KWD, 12_750L), kwdInput.money(LocalField.AMOUNT))
        kwdInput.finish()

        // USD rejects 3-decimal precision while KWD accepts it
        val tooManyUsdDecimals = InputValues(
            listOf(LocalScalarInput(LocalField.AMOUNT, LocalScalarValue.Decimal("12.755"))),
            defaultCurrency = Currency.USD,
        )
        assertFailsWith<GatewayFailure> {
            tooManyUsdDecimals.money(LocalField.AMOUNT)
        }

        // moneyField formats 3-decimal KWD and 2-decimal USD accurately
        val kwdField = moneyField(LocalField.AMOUNT, Money(Currency.KWD, 12_750L))
        assertEquals(LocalScalarValue.Decimal("12.750"), kwdField.initialValue)
        assertTrue(kwdField.help?.english?.contains("KWD") == true)

        val usdField = moneyField(LocalField.AMOUNT, Money(Currency.USD, 25_50L))
        assertEquals(LocalScalarValue.Decimal("25.50"), usdField.initialValue)
        assertTrue(usdField.help?.english?.contains("USD") == true)
    }

    @Test
    fun orderWorkflowFormatsSellingPricesAndParsesDiscountsInUsdAndKwd() {
        assertEquals("15.00 EGP", formatDefaultSellingPriceDisplay("15", Currency.EGP).english)
        assertEquals("15.00 ج.م", formatDefaultSellingPriceDisplay("15", Currency.EGP).arabic)
        assertEquals("15.50 USD", formatDefaultSellingPriceDisplay("15.5", Currency.USD).english)
        assertEquals("15.000 KWD", formatDefaultSellingPriceDisplay("15", Currency.KWD).english)
        assertEquals("4.250 KWD", formatDefaultSellingPriceDisplay("4.25", Currency.KWD).english)

        assertEquals(
            LocalOrderManualDiscountKindV1.FIXED_MINOR to 1_25L,
            parseOrderManualDiscount(LocalOrderManualDiscountKindV1.FIXED_MINOR.name, "1.25", Currency.USD),
        )
        assertEquals(
            LocalOrderManualDiscountKindV1.FIXED_MINOR to 1_250L,
            parseOrderManualDiscount(LocalOrderManualDiscountKindV1.FIXED_MINOR.name, "1.250", Currency.KWD),
        )
        // Percentage basis points always use scale 2 regardless of 3-decimal currency
        assertEquals(
            LocalOrderManualDiscountKindV1.PERCENT_BPS to 1_050L,
            parseOrderManualDiscount(LocalOrderManualDiscountKindV1.PERCENT_BPS.name, "10.50", Currency.KWD),
        )
    }

    @Test
    fun branchCurrencyPersistsAcrossLocalSetupCoordinatorRestartAndDisplayLabels() {
        val scope = BranchScope(
            DomainId("00000000-0000-4000-8000-000000000001"),
            DomainId("00000000-0000-4000-8000-000000000002"),
            DomainId("00000000-0000-4000-8000-000000000003"),
        )
        val defaultLabels = LocalBranchDisplayLabels(scope, "Co", "Br")
        assertEquals(Currency.EGP, defaultLabels.branchCurrency)
        val kwdLabels = LocalBranchDisplayLabels(scope, "Co", "Br", Currency.KWD)
        assertEquals(Currency.KWD, kwdLabels.branchCurrency)
        val displayCtx = SessionDisplayContext(
            actorId = scope.organizationId,
            companyId = scope.companyId,
            branchId = scope.branchId,
            actorName = "cashier",
            companyName = "Co",
            branchName = "Br",
            allowedAreas = emptySet(),
            branchCurrency = Currency.KWD,
        )
        assertEquals(Currency.KWD, displayCtx.branchCurrency)

        // Simulate persisted quick-store custody surviving across coordinator restart
        val sharedCustody = InMemoryLocalMasterHeadCustody()
        sharedCustody.saveHeadCustody(
            headLogin = "owner",
            headSecret = "SyntheticSecret1234567890!".toCharArray(),
            profile = LocalMasterQuickBranchProfile(
                branchName = "Kuwait Cafe",
                businessType = LocalBusinessType.CAFE,
                currencyCode = "KWD",
                taxRatePercent = "0",
                ownerLogin = "owner",
                ownerDisplayName = "Owner",
            ),
        )

        fun newCoordinator(): LocalSetupCoordinator = LocalSetupCoordinator(
            services = StubSetupServices(),
            employeeSetupIntents = LocalEmployeeSetupIntents(StubIntentStorage()),
            launchRecord = LocalMasterLaunchRecord(StubLaunchStorage()),
            execution = StubExecution(),
            beforeRetirement = { _, _ -> },
            beforeClientHosting = {},
            headCustody = sharedCustody,
        )

        val first = newCoordinator()
        first.chooseNewLocalCompany()
        assertEquals(Currency.KWD, first.state.value.branchCurrency)

        // New coordinator instance backed by the same persisted custody simulates app restart
        val restarted = newCoordinator()
        restarted.resumePresentation()
        assertEquals(Currency.KWD, restarted.state.value.branchCurrency)
    }

    private class StubExecution : LocalSetupExecution {
        override val dispatcher: CoroutineDispatcher = Dispatchers.Default
        override fun elapsedMillis(): Long = 1_000L
        override fun startWatching(tick: () -> Unit) = Unit
        override fun stopWatching() = Unit
    }

    private class StubIntentStorage : LocalSetupIntentStorage {
        override fun names(): List<String> = emptyList()
        override fun read(name: String): ByteArray = ByteArray(0)
        override fun writeExclusive(name: String, bytes: ByteArray, allowExactExisting: Boolean) = Unit
        override fun verify() = Unit
    }

    private class StubLaunchStorage : LocalMasterLaunchStorage {
        override fun read(): ByteArray? = null
        override fun replaceAndForce(bytes: ByteArray) = Unit
    }

    private class StubSetupServices : LocalSetupNativeServices {
        override suspend fun openProvisioner(originalOnly: Boolean): LocalProvisionerOpenResult =
            LocalProvisionerOpenResult.Unavailable(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openTarget(preparation: Boolean): SelfOwnedNativeOpenResult =
            SelfOwnedNativeOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openMaster(context: SelfOwnedLocalSecurityContext): LocalSetupMasterOpenResult =
            LocalSetupMasterOpenResult.Unresolved(SelfOwnedInstallationFailureV1.UNAVAILABLE)
        override suspend fun openOriginalReceipt(context: SelfOwnedLocalSecurityContext): LocalMasterInstallationReceiptOpenResult =
            error("unused")
        override suspend fun connectClient(master: LocalSetupMaster, action: LocalOriginalClientJournalAction): LocalSetupClient? = null
        override fun ownsEmployeeConnection(connection: LocalSetupEmployeeConnection): Boolean = false
        override fun publishClient(owner: Any, client: LocalSetupClient) = Unit
        override fun withdrawClient(owner: Any) = Unit
    }
}
