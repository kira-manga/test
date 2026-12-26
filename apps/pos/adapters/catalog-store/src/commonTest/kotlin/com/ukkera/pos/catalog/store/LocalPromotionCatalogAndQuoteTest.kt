@file:Suppress("INVISIBLE_MEMBER", "INVISIBLE_REFERENCE")

package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.ClaimChange
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.ReadContext
import com.ukkera.pos.database.RetainedCommandEvidence
import com.ukkera.pos.database.RetainedOriginalV2
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.queryDigest
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.pricing.ChargeKind
import com.ukkera.pos.pricing.ChargeRefundTreatment
import com.ukkera.pos.pricing.DiscountLimits
import com.ukkera.pos.pricing.DiscountValue
import com.ukkera.pos.pricing.PromotionDiscountInterpretation
import com.ukkera.pos.pricing.PromotionMatchMode
import com.ukkera.pos.pricing.PromotionRejectedException
import com.ukkera.pos.pricing.PromotionStage
import com.ukkera.pos.pricing.StoredPricingSnapshotCodec
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.sales.store.LocalCommerceOriginalRead
import com.ukkera.pos.sales.store.LocalCommerceOriginalRow
import com.ukkera.pos.sales.store.LocalOrderChargeSelectionV1
import com.ukkera.pos.sales.store.LocalOrderLineV1
import com.ukkera.pos.sales.store.LocalOrderManualDiscountKindV1
import com.ukkera.pos.sales.store.LocalOrderSelectionV1
import com.ukkera.pos.sales.store.LocalSalesActivity
import com.ukkera.pos.sales.store.LocalSalesChannel
import com.ukkera.pos.sales.store.LocalSalesQuoteUnavailable
import com.ukkera.pos.sales.store.LocalSalesQuoteUnavailableReason
import com.ukkera.pos.security.AuthenticationPurpose
import com.ukkera.pos.security.AuthorizationDecision
import com.ukkera.pos.security.AuthorizationEvaluator
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizationSnapshot
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.CentralGatewayCredentials
import com.ukkera.pos.security.CompanyScope
import com.ukkera.pos.security.DeviceGatewayCredentials
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LimitUse
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PrincipalVerifier
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.ServiceGatewayCredentials
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.security.TrustedPrincipalFactory
import com.ukkera.pos.security.VerifiedCentralIdentity
import com.ukkera.pos.security.VerifiedDeviceIdentity
import com.ukkera.pos.security.VerifiedLocalIdentity
import com.ukkera.pos.security.VerifiedServiceIdentity
import com.ukkera.pos.security.sha256
import com.ukkera.pos.types.Code
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.PercentageRate
import com.ukkera.pos.types.Quantity
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UnitPrice
import com.ukkera.pos.types.UtcInstant
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Verifies #870 Part 1 & Part 2 + #875 P0-3:
 * - Signed company-to-branch promotion catalog activation security (wrong company/branch/sig,
 *   stale CAS revision, duplicate publication, non-monotonic revision, not-yet-effective, expired,
 *   domain campaign validation, optional CATALOG_CURSOR bump, read redaction).
 * - End-to-end promotion evaluation (automatic + code-gated, fail-closed unknown/expired/below-min
 *   codes, manual+promo stacking permission enforcement).
 * - Multi-currency quoting (USD 2-dec, KWD 3-dec, currency mismatch fail-closed).
 * - Exact gross-payable [manualDiscountLimitUse] (TaxInclusion.EXCLUSIVE, percentage charges,
 *   fractional quantities, small baskets without 10_000 floor, non-EGP currencies).
 * - Live vs [originalRetailQuote] replay parity with unconditional active-catalog observation.
 */
class LocalPromotionCatalogAndQuoteTest {
    private var idSeq = 100
    private fun id(n: Int): DomainId =
        DomainId("00000000-0000-4000-8000-${n.toString().padStart(12, '0')}")
    private fun nextId(): DomainId = id(idSeq++)
    private fun nextOp(): OperationId = OperationId(nextId().value)

    private val orgId = id(1)
    private val companyId = id(2)
    private val otherCompanyId = id(3)
    private val branchId = id(4)
    private val otherBranchId = id(5)
    private val actorId = id(6)
    private val signingKeyId = id(7)
    private val scope = BranchScope(orgId, companyId, branchId)
    private val company = CompanyScope(orgId, companyId)
    private val eachUnit = id(10)
    private val kgUnit = id(11)
    private val warehouseId = id(12)
    private val routeId = id(13)
    private val skuId = id(20)
    private val skuPubId = id(21)
    private val productId = id(22)
    private val taxPolicyId = id(23)
    private val catalogId = id(30)
    private val itemGroupId = id(31)
    private val billGroupId = id(32)
    private val validSig = "a".repeat(128)
    private val badSig = "b".repeat(128)

    private val t0 = UtcInstant.parseCanonical("2026-12-01T10:00:00Z")
    private val tEffective = UtcInstant.parseCanonical("2026-12-01T12:00:00Z")
    private val tUntil = UtcInstant.parseCanonical("2026-12-31T23:59:59Z")
    private val tBefore = UtcInstant.parseCanonical("2026-11-30T23:59:59Z")
    private val tExpired = UtcInstant.parseCanonical("2027-01-01T00:00:00Z")

    private val testSignatures = CompanyPublicationSignatureVerifier { comp, keyId, _, sigHex ->
        comp == company && keyId == signingKeyId && sigHex == validSig
    }

    private suspend fun authorize(requirement: AuthorizationRequirement): AuthorizedAction {
        val identity = VerifiedLocalIdentity(
            actorId, scope, nextId(), nextId(), SessionGeneration(1), Revision(1), AuthenticationPurpose.INTERACTIVE,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        val principal = checkNotNull(
            TrustedPrincipalFactory(verifier).authenticateLocal(
                LocalGatewayCredentials(nextId(), OpaqueCredential(ByteArray(32) { 3 })),
            ),
        )
        val snapshot = AuthorizationSnapshot(
            actorId, principal.kind, scope, identity.sessionId, identity.sessionGeneration,
            identity.deviceId, identity.admissionRevision, Revision(1), true, true, true, identity.purpose,
            listOf(PermissionGrant(requirement.permission, scope, GrantEffect.ALLOW, PermissionLimits(), OwnerAccess.ANY_OWNER)),
        )
        return assertIs<AuthorizationDecision.Allowed>(AuthorizationEvaluator.evaluate(principal, snapshot, requirement)).authorization
    }

    private fun promoRule(
        ruleId: DomainId = id(40),
        groupId: DomainId = itemGroupId,
        currency: Currency = Currency.EGP,
        requiredCode: Code? = null,
        value: DiscountValue = DiscountValue.Percentage(PercentageRate.parse("10")),
        minimumSpend: Money? = null,
        windowFrom: UtcInstant? = t0,
        windowUntil: UtcInstant? = tUntil,
        priority: Int = 10,
    ): LocalPromotionRuleV1 = LocalPromotionRuleV1(
        ruleId = ruleId,
        revision = Revision(1),
        groupId = groupId,
        priority = priority,
        eligibility = LocalPromotionEligibilityV1(
            items = LocalPromotionItemSelectorV1(PromotionMatchMode.ALL_BASKET_PORTIONS),
            channels = emptyList(),
            window = LocalPromotionWindowV1(fromInclusive = windowFrom, untilExclusive = windowUntil),
            requiredCode = requiredCode,
            minimumSpend = minimumSpend,
        ),
        benefit = LocalPromotionBenefitV1.ScopedDiscount(value, PromotionDiscountInterpretation.ONCE_PER_MATCHED_SCOPE),
        limits = DiscountLimits(Money(currency, Long.MAX_VALUE), PercentageRate.parse("100")),
    )

    private fun promoCatalog(
        targetCompany: CompanyScope = company,
        targetBranch: DomainId = branchId,
        publicationId: DomainId = nextId(),
        revision: Revision = Revision(1),
        currency: Currency = Currency.EGP,
        effectiveFrom: UtcInstant = t0,
        effectiveUntil: UtcInstant? = tUntil,
        permitsManualStacking: Boolean = false,
        rules: List<LocalPromotionRuleV1> = listOf(promoRule(currency = currency, requiredCode = Code.exact("SAVE10"))),
    ): LocalPromotionCatalogV1 {
        val group = LocalPromotionGroupV1(
            groupId = itemGroupId,
            stage = PromotionStage.ITEM,
            permitsFollowingManualDiscount = permitsManualStacking,
        )
        return LocalPromotionCatalogV1(
            company = targetCompany,
            targetBranchId = targetBranch,
            catalogId = catalogId,
            publicationId = publicationId,
            revision = revision,
            currency = currency,
            effectiveFrom = effectiveFrom,
            effectiveUntil = effectiveUntil,
            groups = listOf(group),
            rules = rules,
            manualStackingGroupIds = if (permitsManualStacking) listOf(itemGroupId) else emptyList(),
        )
    }

    private fun signedCatalog(
        definition: LocalPromotionCatalogV1,
        signatureHex: String = validSig,
    ): LocalSignedPromotionCatalogV1 = LocalSignedPromotionCatalogV1(definition, signingKeyId, signatureHex)

    private suspend fun runActivate(
        store: InMemoryCatalogStore,
        expectedStorageRev: Revision?,
        signed: LocalSignedPromotionCatalogV1,
        recordedAt: UtcInstant = tEffective,
    ): ProposedOutcome {
        val handler = LocalPromotionCatalogHandler(testSignatures)
        val op = nextOp()
        val request = LocalPromotionCatalogRequestV1.Activate(expectedStorageRev, signed)
        val normalized = handler.normalize(LocalPromotionCatalogCodecV1.encode(request))
        val context = CommandContext(
            scope = scope,
            originalActorId = actorId,
            operationId = op,
            key = LocalPromotionCatalogProfileV1.COMMAND,
            semanticDigest = semanticDigest(scope, actorId, LocalPromotionCatalogProfileV1.COMMAND, normalized),
        )
        val prepared = handler.prepare(normalized, store, context)
        assertEquals(SecurityAction.CATALOG_ACTIVATE, prepared.requirement.permission.action)
        val auth = authorize(prepared.requirement)
        val outcome = prepared.evaluate(auth, recordedAt)
        if (outcome is ProposedOutcome.Apply) store.apply(outcome)
        return outcome
    }

    private suspend fun runRead(
        store: InMemoryCatalogStore,
        query: LocalPromotionCatalogQueryV1,
        observedAt: UtcInstant = tEffective,
    ): Pair<LocalPromotionCatalogReadReplyV1, String> {
        val handler = LocalPromotionCatalogReadHandler(testSignatures)
        val normalized = handler.normalize(LocalPromotionCatalogCodecV1.query(query))
        val context = ReadContext(
            scope = scope,
            actorId = actorId,
            key = LocalPromotionCatalogProfileV1.QUERY,
            semanticDigest = queryDigest(scope, actorId, LocalPromotionCatalogProfileV1.QUERY, normalized),
        )
        val prepared = handler.prepare(normalized, store, context)
        assertEquals(listOf(SecurityAction.CATALOG_READ), prepared.requirements.map { it.permission.action })
        val auths = prepared.requirements.map { authorize(it) }
        val bytes = prepared.project(auths, observedAt)
        return LocalPromotionCatalogCodecV1.decodeReadReply(bytes) to bytes.copyBytes().decodeToString()
    }

    private fun seedRetailBranch(
        store: InMemoryCatalogStore,
        currency: Currency = Currency.EGP,
        unitPriceText: String = "100.00",
        inclusion: TaxInclusion = TaxInclusion.INCLUSIVE,
        taxPercent: String = "14",
        baseUnitId: DomainId = eachUnit,
        quantityScale: Int = 0,
    ): Revision {
        val cursorRec = ConfigurationRecord(
            scope, LocalConfigurationProfile.CATALOG_CURSOR, branchId, Revision(1),
            ConfigurationBody.CatalogCursor(Revision(1)), actorId, Revision(1), t0,
        )
        store.putConfig(cursorRec, Revision(2))
        val whRec = ConfigurationRecord(
            scope, LocalConfigurationProfile.WAREHOUSE, warehouseId, Revision(0),
            ConfigurationBody.Warehouse(LocalWarehouseV1(warehouseId, LocalNamesV1("Main", "رئيسي"), true)),
            actorId, Revision(1), t0,
        )
        store.putConfig(whRec, Revision(1))
        val routeRec = ConfigurationRecord(
            scope, LocalConfigurationProfile.SALES_ROUTE, routeId, Revision(0),
            ConfigurationBody.SalesRoute(
                LocalSalesRouteV1(routeId, LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, warehouseId, true),
            ),
            actorId, Revision(1), t0,
        )
        store.putConfig(routeRec, Revision(1))
        store.claims[salesRouteClaim(LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER)] = routeId
        val skuDef = LocalPublishedSkuV1(
            company = company,
            publicationId = skuPubId,
            skuId = skuId,
            productId = productId,
            catalogRevision = Revision(1),
            skuRevision = Revision(1),
            names = LocalNamesV1("Coffee", "قهوة"),
            code = "COFFEE-1",
            barcodes = emptyList(),
            baseUnitId = baseUnitId,
            quantityScale = quantityScale,
            tracking = LocalTrackingV1.QUANTITY,
            fulfillment = LocalFulfillmentV1.RETAIL,
            requiresExpiry = false,
            canPurchase = true,
            canSell = true,
            active = true,
            conversions = emptyList(),
            prices = listOf(
                LocalPriceV1(
                    ruleId = id(25),
                    revision = Revision(1),
                    channel = null,
                    priority = 10,
                    minimumQuantity = Quantity(baseUnitId, 1, quantityScale),
                    effectiveFrom = t0,
                    unitPrice = UnitPrice.parse(currency, unitPriceText),
                    inclusion = inclusion,
                    tax = TaxSnapshot(taxPolicyId, Revision(1), "VAT", PercentageRate.parse(taxPercent)),
                ),
            ),
        )
        val skuRec = ConfigurationRecord(
            scope, LocalConfigurationProfile.SKU, skuId, Revision(0),
            ConfigurationBody.Sku(LocalSignedSkuV1(skuDef, signingKeyId, validSig)),
            actorId, Revision(1), t0,
        )
        store.putConfig(skuRec, Revision(1))
        return cursorRec.revision
    }

    @Test
    fun promotionCatalogActivationEnforcesSecurityCasMonotonicityWindowAndReadRedaction() = runTest {
        val store = InMemoryCatalogStore(scope)
        // Domain validator rejects BILL before ITEM at construction time.
        assertFailsWith<PromotionRejectedException> {
            LocalPromotionCatalogV1(
                company = company,
                targetBranchId = branchId,
                catalogId = catalogId,
                publicationId = nextId(),
                revision = Revision(1),
                effectiveFrom = t0,
                effectiveUntil = tUntil,
                groups = listOf(
                    LocalPromotionGroupV1(billGroupId, PromotionStage.BILL),
                    LocalPromotionGroupV1(itemGroupId, PromotionStage.ITEM),
                ),
                rules = emptyList(),
            )
        }

        // Absent read before activation.
        val (absentReply, _) = runRead(store, LocalPromotionCatalogQueryV1.Active)
        assertEquals("ABSENT", absentReply.status)
        assertNull(absentReply.catalog)

        // Wrong company rejected.
        val wrongComp = assertIs<ProposedOutcome.Reject>(
            runActivate(store, null, signedCatalog(promoCatalog(targetCompany = CompanyScope(orgId, otherCompanyId)))),
        )
        assertEquals(LocalPromotionCatalogProfileV1.WRONG_COMPANY, wrongComp.code)

        // Wrong branch rejected.
        val wrongBranch = assertIs<ProposedOutcome.Reject>(
            runActivate(store, null, signedCatalog(promoCatalog(targetBranch = otherBranchId))),
        )
        assertEquals(LocalPromotionCatalogProfileV1.WRONG_BRANCH, wrongBranch.code)

        // Invalid signature rejected.
        val badSignature = assertIs<ProposedOutcome.Reject>(
            runActivate(store, null, signedCatalog(promoCatalog(), signatureHex = badSig)),
        )
        assertEquals(LocalPromotionCatalogProfileV1.SIGNATURE_INVALID, badSignature.code)

        // Not-yet-effective rejected.
        val tooEarly = assertIs<ProposedOutcome.Reject>(
            runActivate(store, null, signedCatalog(promoCatalog()), recordedAt = tBefore),
        )
        assertEquals(LocalPromotionCatalogProfileV1.NOT_YET_EFFECTIVE, tooEarly.code)

        // Expired rejected.
        val expired = assertIs<ProposedOutcome.Reject>(
            runActivate(store, null, signedCatalog(promoCatalog()), recordedAt = tExpired),
        )
        assertEquals(LocalPromotionCatalogProfileV1.EXPIRED, expired.code)

        // Stale CAS expectedActiveStorageRevision rejected when no catalog exists yet.
        val staleInitial = assertIs<ProposedOutcome.Reject>(
            runActivate(store, Revision(1), signedCatalog(promoCatalog())),
        )
        assertEquals(LocalPromotionCatalogProfileV1.STALE_REVISION, staleInitial.code)

        // Seed CATALOG_CURSOR so we also verify optional cursor bump.
        seedRetailBranch(store)

        // Valid activation succeeds, bumps CATALOG_CURSOR, sets mustCommitBefore = effectiveUntil.
        val pub1Id = nextId()
        val cat1 = promoCatalog(publicationId = pub1Id, revision = Revision(1))
        val apply1 = assertIs<ProposedOutcome.Apply>(runActivate(store, null, signedCatalog(cat1)))
        assertEquals(tUntil, apply1.mustCommitBefore)
        val res1 = LocalPromotionCatalogCodecV1.decodeResult(apply1.result)
        assertEquals(LocalPromotionCatalogProfileV1.ACTIVATED, res1.code)
        assertEquals(Revision(1), res1.activeStorageRevision)
        // Cursor bumped from Revision(1) -> Revision(2).
        val cursorAfter = decodeRecord(
            scope,
            checkNotNull(store.aggregates[LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, branchId)]),
        )
        assertEquals(Revision(2), cursorAfter.revision)

        // Read ACTIVE and PUBLICATION: never leaks signatureHex or signingKeyId.
        val (activeReply, activeJson) = runRead(store, LocalPromotionCatalogQueryV1.Active, observedAt = tEffective)
        assertEquals("ACTIVE", activeReply.status)
        assertEquals(pub1Id, activeReply.catalog?.publicationId)
        assertEquals(true, activeReply.catalog?.effectiveNow)
        assertFalse(activeJson.contains(validSig))
        assertFalse(activeJson.contains(signingKeyId.value))

        val (pubReply, pubJson) = runRead(store, LocalPromotionCatalogQueryV1.Publication(pub1Id), observedAt = tExpired)
        assertEquals("PUBLICATION", pubReply.status)
        assertEquals(false, pubReply.catalog?.effectiveNow)
        assertFalse(pubJson.contains(validSig))

        // Duplicate publicationId rejected.
        val dup = assertIs<ProposedOutcome.Reject>(
            runActivate(store, Revision(1), signedCatalog(promoCatalog(publicationId = pub1Id, revision = Revision(2)))),
        )
        assertEquals(LocalPromotionCatalogProfileV1.DUPLICATE_PUBLICATION, dup.code)

        // Non-monotonic revision (<= 1) rejected.
        val nonMono = assertIs<ProposedOutcome.Reject>(
            runActivate(store, Revision(1), signedCatalog(promoCatalog(revision = Revision(1)))),
        )
        assertEquals(LocalPromotionCatalogProfileV1.NON_MONOTONIC_REVISION, nonMono.code)

        // Stale CAS expectedActiveStorageRevision (null instead of Revision(1)) rejected.
        val stale2 = assertIs<ProposedOutcome.Reject>(
            runActivate(store, null, signedCatalog(promoCatalog(revision = Revision(2)))),
        )
        assertEquals(LocalPromotionCatalogProfileV1.STALE_REVISION, stale2.code)
    }

    @Test
    fun promoQuotingAppliesCodeGatedAndAutomaticPromosFailsClosedAndMatchesReplay() = runTest {
        val store = InMemoryCatalogStore(scope)
        seedRetailBranch(store, currency = Currency.EGP, unitPriceText = "100.00", inclusion = TaxInclusion.INCLUSIVE, taxPercent = "14")
        val quoteSource = LocalCatalogNormalizedSalesQuoteSource(testSignatures)
        val line = LocalOrderLineV1(id(60), id(61), skuId, Quantity(eachUnit, 2, 0))

        // Before promo catalog activation: entered promo code fails closed!
        val noCatalogSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1), listOf(line),
            enteredPromoCodes = listOf(Code.exact("SAVE10")),
        )
        val noCatPrepared = assertNotNull(quoteSource.currentNormalized(store, noCatalogSel))
        assertFailsWith<LocalSalesQuoteUnavailable> {
            noCatPrepared.quote(id(70), Revision(0), tEffective)
        }

        // Plain quote with NO promo catalog verifies replay parity AND observes ACTIVE key unconditionally.
        val plainSel = noCatalogSel.copy(enteredPromoCodes = emptyList())
        val plainQuoted = assertNotNull(quoteSource.currentNormalized(store, plainSel)).quote(id(71), Revision(0), tEffective)
        assertEquals(Money(Currency.EGP, 20_000L), plainQuoted.quote.payable)
        val observedAbsent = mutableSetOf<AggregateKey>()
        val (replayedPlain, _) = originalRetailQuote(store.originalRead(tEffective, observedAbsent), plainSel, id(71), Revision(0), testSignatures, plainQuoted)
        assertEquals(StoredPricingSnapshotCodec.encode(plainQuoted.quote), StoredPricingSnapshotCodec.encode(replayedPlain.quote))
        assertTrue(LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, branchId) in observedAbsent)

        // Activate catalog with code-gated 10% promo ("SAVE10", min spend 150.00 EGP) + automatic 5.00 EGP off rule.
        val cat = promoCatalog(
            revision = Revision(1),
            permitsManualStacking = true,
            rules = listOf(
                promoRule(
                    ruleId = id(41),
                    requiredCode = Code.exact("SAVE10"),
                    value = DiscountValue.Percentage(PercentageRate.parse("10")),
                    minimumSpend = Money(Currency.EGP, 15_000L),
                    priority = 20,
                ),
                promoRule(
                    ruleId = id(42),
                    requiredCode = null,
                    value = DiscountValue.FixedPayable(Money(Currency.EGP, 500L)),
                    priority = 5,
                ),
            ),
        )
        assertIs<ProposedOutcome.Apply>(runActivate(store, null, signedCatalog(cat)))

        // 1. Automatic promo applies when no code entered (200.00 - 5.00 = 195.00 EGP).
        val autoSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(2), listOf(line),
        )
        val autoQuoted = assertNotNull(quoteSource.currentNormalized(store, autoSel)).quote(id(72), Revision(0), tEffective)
        assertEquals(Money(Currency.EGP, 500L), autoQuoted.quote.advertisedDiscount)
        assertEquals(Money(Currency.EGP, 19_500L), autoQuoted.quote.payable)

        // 2. Code-gated promo ("SAVE10") wins (20.00 > 5.00 -> 180.00 EGP) + replay parity!
        val codeSel = autoSel.copy(enteredPromoCodes = listOf(Code.exact("SAVE10")))
        val codeQuoted = assertNotNull(quoteSource.currentNormalized(store, codeSel)).quote(id(73), Revision(0), tEffective)
        assertEquals(Money(Currency.EGP, 2_000L), codeQuoted.quote.advertisedDiscount)
        assertEquals(Money(Currency.EGP, 18_000L), codeQuoted.quote.payable)
        val observedPresent = mutableSetOf<AggregateKey>()
        val (replayedCode, _) = originalRetailQuote(store.originalRead(tEffective, observedPresent), codeSel, id(73), Revision(0), testSignatures, codeQuoted)
        assertEquals(StoredPricingSnapshotCodec.encode(codeQuoted.quote), StoredPricingSnapshotCodec.encode(replayedCode.quote))
        assertTrue(LocalPromotionCatalogProfileV1.key(LocalPromotionCatalogProfileV1.ACTIVE, branchId) in observedPresent)

        // 3. Unknown promo code fails closed.
        val unknownCodeSel = autoSel.copy(enteredPromoCodes = listOf(Code.exact("UNKNOWN99")))
        assertFailsWith<LocalSalesQuoteUnavailable> {
            assertNotNull(quoteSource.currentNormalized(store, unknownCodeSel)).quote(id(74), Revision(0), tEffective)
        }

        // 4. Below minimum spend (1 unit = 100.00 < 150.00) fails closed for SAVE10!
        val smallLine = LocalOrderLineV1(id(60), id(61), skuId, Quantity(eachUnit, 1, 0))
        val belowMinSel = autoSel.copy(lines = listOf(smallLine), enteredPromoCodes = listOf(Code.exact("SAVE10")))
        assertFailsWith<LocalSalesQuoteUnavailable> {
            assertNotNull(quoteSource.currentNormalized(store, belowMinSel)).quote(id(75), Revision(0), tEffective)
        }

        // 5. Expired catalog window fails closed for SAVE10!
        assertFailsWith<LocalSalesQuoteUnavailable> {
            assertNotNull(quoteSource.currentNormalized(store, codeSel)).quote(id(76), Revision(0), tExpired)
        }

        // 6. Manual + promo stacking succeeds when permitsManualStacking = true (200 -> 180 -> 170 EGP).
        val stackedSel = codeSel.copy(
            manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR,
            manualDiscountValue = 1_000L,
        )
        val stackedQuoted = assertNotNull(quoteSource.currentNormalized(store, stackedSel)).quote(id(77), Revision(0), tEffective)
        assertEquals(Money(Currency.EGP, 3_000L), stackedQuoted.quote.advertisedDiscount)
        assertEquals(Money(Currency.EGP, 17_000L), stackedQuoted.quote.payable)
        val (replayedStacked, _) = originalRetailQuote(store.originalRead(tEffective), stackedSel, id(77), Revision(0), testSignatures, stackedQuoted)
        assertEquals(StoredPricingSnapshotCodec.encode(stackedQuoted.quote), StoredPricingSnapshotCodec.encode(replayedStacked.quote))

        // 7. Manual + promo stacking FAILS CLOSED when permitsManualStacking = false!
        val noStackCat = promoCatalog(
            revision = Revision(2),
            permitsManualStacking = false,
            rules = listOf(promoRule(ruleId = id(43), requiredCode = Code.exact("NOSTACK"))),
        )
        assertIs<ProposedOutcome.Apply>(runActivate(store, Revision(1), signedCatalog(noStackCat)))
        val forbiddenStackSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(3), listOf(line),
            manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR,
            manualDiscountValue = 500L,
            enteredPromoCodes = listOf(Code.exact("NOSTACK")),
        )
        assertFailsWith<LocalSalesQuoteUnavailable> {
            assertNotNull(quoteSource.currentNormalized(store, forbiddenStackSel)).quote(id(78), Revision(0), tEffective)
        }
    }

    @Test
    fun nonEgpUsdAndKwdThreeDecimalQuotingAndPromoAndReplayParity() = runTest {
        val quoteSource = LocalCatalogNormalizedSalesQuoteSource(testSignatures)

        // USD (2 decimals)
        val usdStore = InMemoryCatalogStore(scope)
        seedRetailBranch(usdStore, currency = Currency.USD, unitPriceText = "25.00", inclusion = TaxInclusion.INCLUSIVE, taxPercent = "0")
        val usdCat = promoCatalog(
            revision = Revision(1),
            currency = Currency.USD,
            rules = listOf(promoRule(ruleId = id(51), currency = Currency.USD, requiredCode = Code.exact("USD10"))),
        )
        assertIs<ProposedOutcome.Apply>(runActivate(usdStore, null, signedCatalog(usdCat)))
        val usdSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.USD, Revision(2),
            listOf(LocalOrderLineV1(id(60), id(61), skuId, Quantity(eachUnit, 2, 0))),
            enteredPromoCodes = listOf(Code.exact("USD10")),
        )
        val usdQuoted = assertNotNull(quoteSource.currentNormalized(usdStore, usdSel)).quote(id(80), Revision(0), tEffective)
        assertEquals(Money(Currency.USD, 5_000L), usdQuoted.quote.beforeDiscountPayable)
        assertEquals(Money(Currency.USD, 500L), usdQuoted.quote.advertisedDiscount)
        assertEquals(Money(Currency.USD, 4_500L), usdQuoted.quote.payable)
        val (usdReplay, _) = originalRetailQuote(usdStore.originalRead(tEffective), usdSel, id(80), Revision(0), testSignatures, usdQuoted)
        assertEquals(StoredPricingSnapshotCodec.encode(usdQuoted.quote), StoredPricingSnapshotCodec.encode(usdReplay.quote))

        // KWD (3 decimals = fils): 1.500 KWD * 2 = 3.000 KWD = 3000 fils; 10% promo -> 2.700 KWD = 2700 fils.
        val kwdStore = InMemoryCatalogStore(scope)
        seedRetailBranch(kwdStore, currency = Currency.KWD, unitPriceText = "1.500", inclusion = TaxInclusion.INCLUSIVE, taxPercent = "0")
        val kwdCat = promoCatalog(
            revision = Revision(1),
            currency = Currency.KWD,
            rules = listOf(promoRule(ruleId = id(52), currency = Currency.KWD, requiredCode = Code.exact("KWD10"))),
        )
        assertIs<ProposedOutcome.Apply>(runActivate(kwdStore, null, signedCatalog(kwdCat)))
        val kwdSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.KWD, Revision(2),
            listOf(LocalOrderLineV1(id(60), id(61), skuId, Quantity(eachUnit, 2, 0))),
            enteredPromoCodes = listOf(Code.exact("KWD10")),
        )
        val kwdQuoted = assertNotNull(quoteSource.currentNormalized(kwdStore, kwdSel)).quote(id(81), Revision(0), tEffective)
        assertEquals(Money(Currency.KWD, 3_000L), kwdQuoted.quote.beforeDiscountPayable)
        assertEquals(Money(Currency.KWD, 300L), kwdQuoted.quote.advertisedDiscount)
        assertEquals(Money(Currency.KWD, 2_700L), kwdQuoted.quote.payable)
        val (kwdReplay, _) = originalRetailQuote(kwdStore.originalRead(tEffective), kwdSel, id(81), Revision(0), testSignatures, kwdQuoted)
        assertEquals(StoredPricingSnapshotCodec.encode(kwdQuoted.quote), StoredPricingSnapshotCodec.encode(kwdReplay.quote))

        // Currency mismatch (asking for EGP against KWD price) fails closed!
        val mismatchSel = kwdSel.copy(currency = Currency.EGP, enteredPromoCodes = emptyList())
        val mismatchPrepared = assertNotNull(quoteSource.currentNormalized(kwdStore, mismatchSel))
        val ex = assertFailsWith<LocalSalesQuoteUnavailable> {
            mismatchPrepared.quote(id(82), Revision(0), tEffective)
        }
        assertEquals(LocalSalesQuoteUnavailableReason.UNSUPPORTED_SELECTOR, ex.reason)
    }

    @Test
    fun manualDiscountLimitUseHandlesTaxExclusiveChargesFractionalSmallBasketAndKwd() = runTest {
        val quoteSource = LocalCatalogNormalizedSalesQuoteSource(testSignatures)

        // 1. TaxInclusion.EXCLUSIVE (20.00 EGP + 14% VAT = 22.80 EGP = 2280 minor) + 12% service charge (+14% VAT)
        // Factor = 1 + 0.14 + 0.12 * 1.14 = 1.2768 -> gross = 20.00 * 1.2768 = 25.536 -> 2554 minor.
        val exclStore = InMemoryCatalogStore(scope)
        seedRetailBranch(exclStore, currency = Currency.EGP, unitPriceText = "20.00", inclusion = TaxInclusion.EXCLUSIVE, taxPercent = "14")
        val portionId = id(61)
        val serviceCharge = LocalOrderChargeSelectionV1.Percentage(
            chargeId = id(62),
            revision = Revision(1),
            kind = ChargeKind.SERVICE,
            rate = PercentageRate.parse("12"),
            eligiblePortionIds = listOf(portionId),
            tax = TaxSnapshot(taxPolicyId, Revision(1), "VAT", PercentageRate.parse("14")),
            refundTreatment = ChargeRefundTreatment.PROPORTIONAL_WITH_ITEMS,
        )
        val exclSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
            listOf(LocalOrderLineV1(id(60), portionId, skuId, Quantity(eachUnit, 1, 0))),
            charges = listOf(serviceCharge),
            manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            manualDiscountValue = 1_000L, // 10%
        )
        val exclPrepared = assertNotNull(quoteSource.currentNormalized(exclStore, exclSel))
        val exclLimit = assertNotNull(exclPrepared.manualDiscountLimitUse())
        assertEquals(Money(Currency.EGP, 2_554L), exclLimit.baseAmount)
        assertEquals(Money(Currency.EGP, 255L), exclLimit.amount)
        // Matches actual OperationalPricingEngine beforeDiscountPayable!
        val exclQuoted = exclPrepared.quote(id(83), Revision(0), tEffective)
        assertEquals(exclQuoted.quote.beforeDiscountPayable, exclLimit.baseAmount)

        // 2. Small basket (5.00 EGP = 500 minor) uses exact positive basis 500 (no 10_000 floor!).
        val smallStore = InMemoryCatalogStore(scope)
        seedRetailBranch(smallStore, currency = Currency.EGP, unitPriceText = "5.00", inclusion = TaxInclusion.INCLUSIVE, taxPercent = "0")
        val smallSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
            listOf(LocalOrderLineV1(id(60), portionId, skuId, Quantity(eachUnit, 1, 0))),
            manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            manualDiscountValue = 1_000L, // 10% of 5.00 = 0.50 EGP (50 minor)
        )
        val smallLimit = assertNotNull(assertNotNull(quoteSource.currentNormalized(smallStore, smallSel)).manualDiscountLimitUse())
        assertEquals(LimitUse.Proportional(Money(Currency.EGP, 50L), Money(Currency.EGP, 500L)), smallLimit)

        // 3. Fractional quantity (0.333 kg * 10.00 EGP/kg = 3.33 EGP; + 14% exclusive VAT = 3.7962 -> 380 minor)
        // Does NOT crash with ArithmeticException or fabricate Long.MAX_VALUE!
        val fracStore = InMemoryCatalogStore(scope)
        seedRetailBranch(
            fracStore, currency = Currency.EGP, unitPriceText = "10.00",
            inclusion = TaxInclusion.EXCLUSIVE, taxPercent = "14", baseUnitId = kgUnit, quantityScale = 3,
        )
        val fracSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.EGP, Revision(1),
            listOf(LocalOrderLineV1(id(60), portionId, skuId, Quantity(kgUnit, 333, 3))),
            manualDiscountKind = LocalOrderManualDiscountKindV1.FIXED_MINOR,
            manualDiscountValue = 50L,
        )
        val fracLimit = assertNotNull(assertNotNull(quoteSource.currentNormalized(fracStore, fracSel)).manualDiscountLimitUse())
        assertEquals(LimitUse.Proportional(Money(Currency.EGP, 50L), Money(Currency.EGP, 380L)), fracLimit)

        // 4. Non-EGP KWD 3-decimal manualDiscountLimitUse
        val kwdStore = InMemoryCatalogStore(scope)
        seedRetailBranch(kwdStore, currency = Currency.KWD, unitPriceText = "2.500", inclusion = TaxInclusion.INCLUSIVE, taxPercent = "0")
        val kwdSel = LocalOrderSelectionV1(
            LocalSalesActivity.SUPERMARKET, LocalSalesChannel.COUNTER, Currency.KWD, Revision(1),
            listOf(LocalOrderLineV1(id(60), portionId, skuId, Quantity(eachUnit, 1, 0))),
            manualDiscountKind = LocalOrderManualDiscountKindV1.PERCENT_BPS,
            manualDiscountValue = 2_000L, // 20% of 2.500 KWD = 0.500 KWD (500 fils)
        )
        val kwdLimit = assertNotNull(assertNotNull(quoteSource.currentNormalized(kwdStore, kwdSel)).manualDiscountLimitUse())
        assertEquals(LimitUse.Proportional(Money(Currency.KWD, 500L), Money(Currency.KWD, 2_500L)), kwdLimit)
    }

    private class InMemoryCatalogStore(
        override val scope: BranchScope,
    ) : CommandReadView {
        val aggregates = linkedMapOf<AggregateKey, StoredAggregate>()
        val claims = linkedMapOf<ClaimKey, DomainId>()

        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = aggregates[key]
        override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null

        fun putConfig(record: ConfigurationRecord, storageRevision: Revision) {
            val key = LocalConfigurationProfile.key(record.kind, record.id)
            val payload = encodeValue(record, ConfigurationRecord.serializer())
            aggregates[key] = StoredAggregate(
                key, storageRevision, LocalConfigurationProfile.schema(record.kind), payload, sha256(payload.copyBytes()),
            )
        }

        fun apply(outcome: ProposedOutcome.Apply) {
            for (change in outcome.changes) {
                assertEquals(aggregates[change.key]?.revision, change.expectedRevision)
                val nextRev = (change.expectedRevision ?: Revision(0)).next()
                aggregates[change.key] = StoredAggregate(
                    change.key, nextRev, change.schema, change.payload, sha256(change.payload.copyBytes()),
                )
            }
            for (claim in outcome.claims) {
                when (claim) {
                    is ClaimChange.Acquire -> {
                        assertNull(claims[claim.key])
                        claims[claim.key] = claim.ownerId
                    }
                    is ClaimChange.Release -> {
                        assertEquals(claim.ownerId, claims[claim.key])
                        claims.remove(claim.key)
                    }
                }
            }
        }

        fun originalRead(recordedAt: UtcInstant, observed: MutableSet<AggregateKey>? = null): LocalCommerceOriginalRead =
            object : LocalCommerceOriginalRead {
                override val scope: BranchScope get() = this@InMemoryCatalogStore.scope
                override val recordedAt: UtcInstant get() = recordedAt
                override suspend fun aggregate(key: AggregateKey): LocalCommerceOriginalRow? {
                    observed?.add(key)
                    val row = aggregates[key] ?: return null
                    return LocalCommerceOriginalRow(row.key, row.revision, row.schema, row.payload, row.digest)
                }
                override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
                override suspend fun original(operationId: OperationId): RetainedOriginalV2? = null
            }
    }
}
