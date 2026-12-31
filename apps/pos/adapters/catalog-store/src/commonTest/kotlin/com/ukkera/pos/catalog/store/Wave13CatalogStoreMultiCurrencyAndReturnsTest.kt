package com.ukkera.pos.catalog.store

import com.ukkera.pos.database.*
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class Wave13CatalogStoreMultiCurrencyAndReturnsTest {
    private fun id(suffix: String): DomainId =
        DomainId("019ad910-a130-7000-8000-${suffix.padStart(12, '0')}")

    private val scope = BranchScope(id("1"), id("2"), id("3"))
    private val company = CompanyScope(id("1"), id("2"))
    private val actorId = id("10")
    private val unitEach = id("20")
    private val at = UtcInstant.parseCanonical("2026-12-30T12:00:00Z")

    private fun qty(count: Long = 1L): Quantity = Quantity(unitEach, count, 0)

    private suspend fun authorize(requirement: AuthorizationRequirement): AuthorizedAction {
        val branch = requirement.scope as BranchScope
        val identity = VerifiedLocalIdentity(
            actorId, branch, id("901"), id("902"), SessionGeneration(1), Revision(2), AuthenticationPurpose.INTERACTIVE,
        )
        val verifier = object : PrincipalVerifier {
            override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity = identity
            override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
            override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
            override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
        }
        val principal = checkNotNull(
            TrustedPrincipalFactory(verifier).authenticateLocal(
                LocalGatewayCredentials(id("903"), OpaqueCredential(ByteArray(32) { 7 })),
            ),
        )
        val snapshot = AuthorizationSnapshot(
            actorId, principal.kind, branch, identity.sessionId, identity.sessionGeneration,
            identity.deviceId, identity.admissionRevision, Revision(3), true, true, true, identity.purpose,
            listOf(
                PermissionGrant(
                    requirement.permission,
                    branch,
                    GrantEffect.ALLOW,
                    PermissionLimits(),
                    OwnerAccess.ANY_OWNER,
                ),
            ),
        )
        return assertIs<AuthorizationDecision.Allowed>(
            AuthorizationEvaluator.evaluate(principal, snapshot, requirement),
        ).authorization
    }

    @Test
    fun receivingApprovalAndBulkOpeningAcceptMultiCurrencyAndRejectMixedCurrencies() {
        for ((currency, minor) in listOf(
            Currency.USD to 25_50L,
            Currency.KWD to 12_375L,
            Currency.BHD to 8_250L,
        )) {
            val approval = LocalReceivingApprovalV1(
                id = id("100"),
                kind = LocalBasisKindV1.OPENING,
                supplierId = null,
                validFrom = at,
                validUntil = null,
                lines = listOf(
                    LocalApprovedStockLineV1(
                        allocationId = id("101"),
                        skuId = id("102"),
                        warehouseId = id("103"),
                        maximumBaseQuantity = qty(10),
                        maximumOwnedValue = Money(currency, minor),
                        inspectionRequired = false,
                    ),
                ),
            )
            val handler = LocalConfigurationHandler(UnavailableCompanyPublicationSignatureVerifier)
            val normalized = handler.normalize(LocalConfigurationCodec.encode(LocalConfigurationRequestV1.ApproveReceiving(approval)))
            val opId = OperationId(id("104").value)
            val ctx = CommandContext(
                scope = scope,
                originalActorId = actorId,
                operationId = opId,
                key = handler.key,
                semanticDigest = semanticDigest(scope, actorId, handler.key, normalized),
            )
            val reqs = handler.rpcRetainedResultRequirements(
                LocalMasterRpcWorkflowProfile.LAN_BUSINESS,
                normalized,
                ctx,
            )
            val limit = assertIs<LimitUse.Monetary>(reqs.single().limitUse)
            assertEquals(Money(currency, minor), limit.amount)

            // Bulk opening slice accepts non-EGP currency
            val slice = LocalBulkOpeningSliceInputV1(
                sourceId = id("105"),
                allocationId = id("101"),
                skuId = id("102"),
                warehouseId = id("103"),
                quantity = qty(5),
                ownedValue = Money(currency, minor),
            )
            assertEquals(currency, slice.ownedValue.currency)
        }

        // Mixed-currency lines in one receiving approval must be rejected
        assertFailsWith<IllegalArgumentException> {
            LocalReceivingApprovalV1(
                id = id("109"),
                kind = LocalBasisKindV1.OPENING,
                supplierId = null,
                validFrom = at,
                validUntil = null,
                lines = listOf(
                    LocalApprovedStockLineV1(id("110"), id("102"), id("103"), qty(1), Money(Currency.USD, 100L), false),
                    LocalApprovedStockLineV1(id("111"), id("102"), id("103"), qty(1), Money(Currency.KWD, 100L), false),
                ),
            )
        }
    }

    @Test
    fun configurationReadUsesCurrencyFractionDigitsForTwoAndThreeDecimalCurrencies() = runTest {
        val tax = TaxSnapshot(id("200"), Revision(1), "EXEMPT", PercentageRate.parse("0"))
        val verifier = CompanyPublicationSignatureVerifier { _, _, _, _ -> true }
        val readHandler = LocalConfigurationRepository(verifier).readHandler()

        for ((idx, triple) in listOf(
            Triple(Currency.USD, "12.50", 1_250L),
            Triple(Currency.KWD, "4.750", 4_750L),
            Triple(Currency.JOD, "0.125", 125L),
        ).withIndex()) {
            val (currency, priceStr, expectedMinor) = triple
            val skuId = id((210 + idx).toString())
            val sku = LocalPublishedSkuV1(
                company = company,
                publicationId = id((220 + idx).toString()),
                skuId = skuId,
                productId = id((230 + idx).toString()),
                catalogRevision = Revision(1),
                skuRevision = Revision(1),
                names = LocalNamesV1("Item ${currency.name}", "صنف"),
                code = "SKU-${currency.name}",
                barcodes = emptyList(),
                baseUnitId = unitEach,
                quantityScale = 0,
                tracking = LocalTrackingV1.QUANTITY,
                fulfillment = LocalFulfillmentV1.RETAIL,
                requiresExpiry = false,
                canPurchase = true,
                canSell = true,
                active = true,
                conversions = emptyList(),
                prices = listOf(
                    LocalPriceV1(
                        ruleId = id((240 + idx).toString()),
                        revision = Revision(1),
                        channel = null,
                        priority = 0,
                        minimumQuantity = qty(1),
                        effectiveFrom = at,
                        unitPrice = UnitPrice.parse(currency, priceStr),
                        inclusion = TaxInclusion.INCLUSIVE,
                        tax = tax,
                    ),
                ),
            )
            val signed = LocalSignedSkuV1(sku, id("250"), "a".repeat(128))
            val record = ConfigurationRecord(
                scope = scope,
                kind = LocalConfigurationProfile.SKU,
                id = skuId,
                revision = Revision(0),
                body = ConfigurationBody.Sku(signed),
                authorizedBy = actorId,
                policyRevision = Revision(1),
                recordedAt = at,
            )
            val payload = encodeValue(record, ConfigurationRecord.serializer())
            val aggKey = LocalConfigurationProfile.key(LocalConfigurationProfile.SKU, skuId)
            val agg = StoredAggregate(aggKey, Revision(1), LocalConfigurationProfile.schema(LocalConfigurationProfile.SKU), payload, sha256(payload.copyBytes()))
            val view = object : CommandReadView {
                override val scope: BranchScope get() = this@Wave13CatalogStoreMultiCurrencyAndReturnsTest.scope
                override suspend fun aggregate(key: AggregateKey): StoredAggregate? = if (key == aggKey) agg else null
                override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage =
                    AggregateKeyPage(listOf(aggKey), null)
                override suspend fun claim(key: ClaimKey): DomainId? = null
                override suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage =
                    ClaimKeyPage(emptyList(), null)
                override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null
            }
            val queryBytes = readHandler.normalize(
                encodeValue(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU, id = skuId), LocalConfigurationQueryV1.serializer()),
            )
            val readCtx = ReadContext(scope, actorId, readHandler.key, queryDigest(scope, actorId, readHandler.key, queryBytes))
            val prepared = readHandler.prepare(queryBytes, view, readCtx)
            val auth = authorize(prepared.requirements.single())
            val result = decodeValue(prepared.project(listOf(auth), at), LocalConfigurationPageV1.serializer())
            assertEquals(expectedMinor, result.items.single().defaultSellingPriceMinor, "Failed minor conversion for ${currency.name}")
        }
    }

    @Test
    fun supplierReturnRequestsAcceptNonEgpCurrencies() {
        val dispatch = LocalSupplierReturnRequestV1.Dispatch(
            supplierReturnId = id("300"),
            supplierId = id("301"),
            originalReceiptId = id("302"),
            originalReceiptLineId = id("303"),
            skuId = id("304"),
            warehouseId = id("305"),
            custodyBasis = LocalSupplierReturnCustodyBasisV1.COMPANY_RELEASED,
            quantity = qty(2),
            claimedAmount = Money(Currency.KWD, 15_500L),
            reason = "Damaged shipment in KWD",
        )
        assertEquals(Currency.KWD, dispatch.claimedAmount.currency)

        val claim = LocalSupplierReturnRequestV1.RecordClaimAgreement(
            supplierReturnId = id("300"),
            expectedRevision = Revision(1),
            claimOutcome = LocalSupplierReturnClaimOutcomeV1.AGREED_CREDIT,
            agreedCreditAmount = Money(Currency.KWD, 15_500L),
            note = "Agreed credit in KWD",
        )
        assertEquals(Currency.KWD, claim.agreedCreditAmount.currency)

        val replacement = LocalSupplierReturnRequestV1.ReceiveReplacement(
            supplierReturnId = id("300"),
            expectedRevision = Revision(1),
            replacementReceiptId = id("306"),
            warehouseId = id("305"),
            quantity = qty(2),
            terms = LocalSupplierReplacementTermsV1.CHARGED_REPLACEMENT,
            replacementCost = Money(Currency.OMR, 2_400L),
            disposition = LocalSupplierReplacementDispositionV1.RELEASED,
            note = "Charged replacement in OMR",
        )
        assertEquals(Currency.OMR, replacement.replacementCost.currency)

        // PurchasingSettlementLedger.at(null) preserves ledger currency instead of hardcoded EGP
        val usdLedger = PurchasingSettlementLedger(
            index = null,
            allocations = emptyList(),
            attempts = emptyList(),
            allocatedTotal = Money(Currency.USD, 500L),
            reservedTotal = Money(Currency.USD, 250L),
            indexHistory = emptyList(),
        )
        assertEquals(Money(Currency.USD, 0L) to Money(Currency.USD, 0L), usdLedger.at(null))
    }
}
