package com.ukkera.pos.catalog

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import kotlin.test.Test
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MultiCurrencyCatalogValidationTest {
    @Test
    fun companyCatalogValidatorAcceptsUsdAndKwdAndEnforcesOptionalExpectedCurrency() {
        for ((currency, priceText) in listOf(Currency.USD to "19.95", Currency.KWD to "4.250")) {
            val baseRule = CF.price(amount = "100").let {
                it.copy(terms = it.terms.copy(unitPrice = UnitPrice.parse(currency, priceText)))
            }
            val def = CF.definition(prices = listOf(baseRule))
            val history = CatalogHistorySnapshot(def.scope, null, true)

            // Valid without explicit currency
            assertIs<CompanyCatalogValidation.Valid>(
                CompanyCatalogValidator.validate(def, history, currency = null),
            )
            // Valid with matching expected currency
            assertIs<CompanyCatalogValidation.Valid>(
                CompanyCatalogValidator.validate(def, history, currency = currency),
            )
            // Rejected with mismatched expected currency
            val wrongCurrency = if (currency == Currency.USD) Currency.EGP else Currency.USD
            val rejected = assertIs<CompanyCatalogValidation.Rejected>(
                CompanyCatalogValidator.validate(def, history, currency = wrongCurrency),
            )
            assertTrue(rejected.issues.any { it.code == CatalogIssueCode.INVALID_PRICE_RULE })
        }
    }

    @Test
    fun versionFamiliesRejectCurrencyChangeAcrossRevisionsOfSameRule() {
        val v1 = CF.price(revision = Revision(1), amount = "10").let {
            it.copy(terms = it.terms.copy(unitPrice = UnitPrice.parse(Currency.USD, "10.00")))
        }
        val v2DifferentCurrency = v1.copy(
            revision = Revision(2),
            terms = v1.terms.copy(unitPrice = UnitPrice.parse(Currency.EUR, "10.00")),
        )
        val def = CF.definition(
            prices = listOf(v1, v2DifferentCurrency),
            activePrices = listOf(v2DifferentCurrency.reference),
        )
        val rejected = assertIs<CompanyCatalogValidation.Rejected>(
            CompanyCatalogValidator.validate(def, CatalogHistorySnapshot(def.scope, null, true)),
        )
        assertTrue(rejected.issues.any { it.code == CatalogIssueCode.IDENTIFIER_CHANGED })
    }

    @Test
    fun branchActivationAndOverrideAdmissionRequireOverrideCurrencyMatchBaseRule() {
        val usdRule = CF.price(amount = "25").let {
            it.copy(terms = it.terms.copy(unitPrice = UnitPrice.parse(Currency.USD, "25.00")))
        }
        val action = CatalogActionDeclaration(
            cid(500), CF.overridePermission, cid(501),
            MonetaryCeilingDeclaration.Limited(Money(Currency.USD, 100_00)), 2_000,
        )
        val policy = CF.policy(overrides = true, actions = listOf(action))
        val def = CF.definition(policy = policy, prices = listOf(usdRule))
        val validated = assertIs<CompanyCatalogValidation.Valid>(
            CompanyCatalogValidator.validate(def, CatalogHistorySnapshot(def.scope, null, true), currency = Currency.USD),
        ).catalog

        val baseRef = CompanyPriceReference(CF.company, cid(200), CF.standard.reference, usdRule.reference)
        val matchingOverride = BranchPriceOverride(
            scope = CF.branch,
            id = cid(600),
            revision = Revision(1),
            basedOn = baseRef,
            unitPrice = UnitPrice.parse(Currency.USD, "22.50"),
            period = CatalogEffectivePeriod(CF.start),
        )
        val branchPolicy = BranchCatalogPolicy(
            scope = CF.branch,
            id = cid(610),
            revision = Revision(1),
            companyPolicy = policy.reference,
            enabledSkuIds = listOf(cid(200)),
            enabledCapabilities = CF.simpleCapabilities,
            optionalActions = listOf(action),
        )
        val pub = CatalogPublicationEvidence.CompanyPublicationReference(CF.company, def.revision, cid(620))
        val manifest = CatalogExecutionManifest(cid(630), CF.simpleCapabilities)

        // Matching USD override succeeds
        val ready = assertIs<BranchCatalogValidation.Ready>(
            BranchCatalogValidator.planActivation(
                validated,
                BranchCatalogDefinition(CF.branch, Revision(1), def.revision, branchPolicy, listOf(matchingOverride)),
                pub, manifest, CF.now,
            ),
        )

        // Mismatched EUR override fails in BranchCatalogValidator.planActivation
        val mismatchedOverride = matchingOverride.copy(unitPrice = UnitPrice.parse(Currency.EUR, "22.50"))
        val rejectedActivation = assertIs<BranchCatalogValidation.Rejected>(
            BranchCatalogValidator.planActivation(
                validated,
                BranchCatalogDefinition(CF.branch, Revision(1), def.revision, branchPolicy, listOf(mismatchedOverride)),
                pub, manifest, CF.now,
            ),
        )
        assertTrue(rejectedActivation.issues.any { it.code == CatalogIssueCode.INVALID_PRICE_RULE })

        // Mismatched KWD override fails in BranchPriceOverrideAdmission.checkEdit
        val mismatchedProposal = matchingOverride.copy(
            revision = Revision(2),
            unitPrice = UnitPrice.parse(Currency.KWD, "5.000"),
        )
        val rejectedEdit = assertIs<BranchOverrideEditAdmission.Rejected>(
            BranchPriceOverrideAdmission.checkEdit(ready.plan, ready.plan.branch.revision, mismatchedProposal),
        )
        assertTrue(BranchOverrideEditFailure.INVALID_PRICE in rejectedEdit.reasons)
    }
}
