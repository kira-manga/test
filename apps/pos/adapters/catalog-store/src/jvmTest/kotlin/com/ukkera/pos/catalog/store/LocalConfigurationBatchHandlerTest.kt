package com.ukkera.pos.catalog.store

import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.database.AggregateChange
import com.ukkera.pos.database.AggregateKey
import com.ukkera.pos.database.AggregateKeyPage
import com.ukkera.pos.database.ClaimChange
import com.ukkera.pos.database.ClaimKey
import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.RetainedCommandEvidence
import com.ukkera.pos.database.StoredAggregate
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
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
import com.ukkera.pos.security.LocalGatewayCredentials
import com.ukkera.pos.security.OpaqueCredential
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.PrincipalKind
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
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Handler-level qualification tests for additive bounded batch SKU activation
 * (`local.configuration.batch.write/v1`, #198). Uses synthetic controlled store state
 * and explicit signature-verifier doubles to verify atomicity, O(1) unit-index enforcement,
 * identifier uniqueness, and fail-closed rejection boundaries.
 */
class LocalConfigurationBatchHandlerTest {
    private val orgId = DomainId("11000000-aaaa-4000-8000-000000000001")
    private val companyId = DomainId("11000000-aaaa-4000-8000-000000000002")
    private val branchId = DomainId("11000000-aaaa-4000-8000-000000000003")
    private val scope = BranchScope(orgId, companyId, branchId)
    private val companyScope = CompanyScope(orgId, companyId)
    private val actorId = DomainId("11000000-aaaa-4000-8000-000000000004")
    private val deviceId = DomainId("11000000-aaaa-4000-8000-000000000005")
    private val pieceId = DomainId("11000000-bbbb-4000-8000-000000000001")
    private val boxId = DomainId("11000000-bbbb-4000-8000-000000000002")
    private val legacyUnitId = DomainId("11000000-bbbb-4000-8000-000000000099")
    private val batchKeyId = DomainId("11000000-cccc-4000-8000-000000000001")
    private val taxPolicyId = DomainId("11000000-dddd-4000-8000-000000000001")
    private val at = UtcInstant.parseCanonical("2026-12-06T12:00:00Z")

    private val piece = CatalogUnit(pieceId, Code.exact("pcs"), UnitDimension.COUNT, 0)
    private val box = CatalogUnit(boxId, Code.exact("box"), UnitDimension.COUNT, 0)

    private class ControlledBatchFixture(
        override val scope: BranchScope,
        private val actor: DomainId,
        private val device: DomainId,
        private val at: UtcInstant,
        var acceptSignatures: Boolean = true,
        private val batchKey: DomainId,
    ) : CommandReadView {
        val rows = linkedMapOf<AggregateKey, StoredAggregate>()
        val claims = linkedMapOf<ClaimKey, DomainId>()
        private val session = DomainId.random()
        private val generation = SessionGeneration(1)

        val verifier = object : CompanyPublicationSignatureVerifier {
            override fun verify(
                company: CompanyScope,
                signingKeyId: DomainId,
                canonicalBytes: ByteArray,
                signatureHex: String,
            ): Boolean = acceptSignatures && company == scope.company() &&
                signingKeyId == batchKey && signatureHex == "aa".repeat(64)
        }
        val handler = LocalConfigurationBatchHandler(verifier)

        override suspend fun aggregate(key: AggregateKey): StoredAggregate? = rows[key]
        override suspend fun claim(key: ClaimKey): DomainId? = claims[key]
        override suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence? = null
        override suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage {
            val remaining = rows.keys.filter { it.kind == kind && (after == null || it.id.value > after.value) }
                .sortedBy { it.id.value }
            val emitted = remaining.take(limit)
            return AggregateKeyPage(emitted, if (remaining.size > emitted.size) emitted.last().id else null)
        }

        private suspend fun authorize(requirement: AuthorizationRequirement): AuthorizedAction {
            val principalVerifier = object : PrincipalVerifier {
                override suspend fun verifyLocal(credentials: LocalGatewayCredentials): VerifiedLocalIdentity =
                    VerifiedLocalIdentity(actor, scope, device, session, generation, Revision(1), AuthenticationPurpose.INTERACTIVE)
                override suspend fun verifyCentral(credentials: CentralGatewayCredentials): VerifiedCentralIdentity? = null
                override suspend fun verifyDevice(credentials: DeviceGatewayCredentials): VerifiedDeviceIdentity? = null
                override suspend fun verifyService(credentials: ServiceGatewayCredentials): VerifiedServiceIdentity? = null
            }
            val credentials = LocalGatewayCredentials(device, OpaqueCredential(ByteArray(16)))
            val principal = try { checkNotNull(TrustedPrincipalFactory(principalVerifier).authenticateLocal(credentials)) }
            finally { credentials.bearer.destroy() }
            val grants = listOf(
                PermissionGrant(
                    Permission(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.ADMINISTER),
                    scope,
                    GrantEffect.ALLOW,
                ),
            )
            val snapshot = AuthorizationSnapshot(
                actor, PrincipalKind.LOCAL_EMPLOYEE, scope, session, generation,
                device, Revision(1), Revision(1), accountEnabled = true, sessionActive = true,
                deviceAdmitted = true, AuthenticationPurpose.INTERACTIVE, grants,
            )
            return assertIs<AuthorizationDecision.Allowed>(
                AuthorizationEvaluator.evaluate(principal, snapshot, requirement),
            ).authorization
        }

        suspend fun execute(request: LocalConfigurationBatchRequestV1): ProposedOutcome {
            val operation = OperationId.random()
            val normalized = handler.normalize(LocalConfigurationBatchCodec.encode(request))
            val prepared = handler.prepare(
                normalized,
                this,
                CommandContext(scope, actor, operation, handler.key, semanticDigest(scope, actor, handler.key, normalized)),
            )
            val outcome = prepared.evaluate(authorize(prepared.requirement), at)
            if (outcome is ProposedOutcome.Apply) {
                for (change: AggregateChange in outcome.changes) {
                    val prev = rows[change.key]
                    assertEquals(change.expectedRevision, prev?.revision, "Unexpected revision for ${change.key}")
                    val nextRev = (change.expectedRevision ?: Revision(0)).next()
                    rows[change.key] = StoredAggregate(
                        change.key,
                        nextRev,
                        change.schema,
                        change.payload,
                        sha256(change.payload.copyBytes()),
                    )
                }
                for (claimChange in outcome.claims) {
                    when (claimChange) {
                        is ClaimChange.Acquire -> {
                            assertTrue(claimChange.key !in claims, "Duplicate claim acquire: ${claimChange.key}")
                            claims[claimChange.key] = claimChange.ownerId
                        }
                        is ClaimChange.Release -> {
                            assertEquals(claimChange.ownerId, claims.remove(claimChange.key))
                        }
                    }
                }
            }
            return outcome
        }
    }

    private fun signedSku(
        index: Int,
        catalogRevision: Long,
        skuId: DomainId = DomainId.random(),
        publicationId: DomainId = DomainId.random(),
        skuRevision: Long = 1L,
        code: String = "SKU-${index.toString().padStart(4, '0')}",
        barcodes: List<String> = listOf("200000${index.toString().padStart(6, '0')}"),
        baseUnitId: DomainId = pieceId,
        unitDefinitions: List<CatalogUnit>? = listOf(piece),
        signatureHex: String = "aa".repeat(64),
    ): LocalSignedSkuV1 {
        val definition = LocalPublishedSkuV1(
            company = companyScope,
            publicationId = publicationId,
            skuId = skuId,
            productId = DomainId.random(),
            catalogRevision = Revision(catalogRevision),
            skuRevision = Revision(skuRevision),
            names = LocalNamesV1("Batch Item $index", "صنف $index"),
            code = code,
            barcodes = barcodes,
            baseUnitId = baseUnitId,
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
                    ruleId = DomainId.random(),
                    revision = Revision(1),
                    channel = null,
                    priority = 0,
                    minimumQuantity = Quantity(baseUnitId, 1, 0),
                    effectiveFrom = at,
                    unitPrice = UnitPrice.parse(Currency.EGP, "${10 + index}.00"),
                    inclusion = TaxInclusion.EXCLUSIVE,
                    tax = TaxSnapshot(taxPolicyId, Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                ),
            ),
            unitDefinitions = unitDefinitions,
        )
        return LocalSignedSkuV1(definition, batchKeyId, signatureHex)
    }

    @Test
    fun validTenSkuBatchInstallsAtomicallyAndIndexesUnits() = runTest {
        val f = ControlledBatchFixture(scope, actorId, deviceId, at, batchKey = batchKeyId)
        val items = (1..10).map { idx -> signedSku(index = idx, catalogRevision = idx.toLong()) }
        val outcome = assertIs<ProposedOutcome.Apply>(f.execute(LocalConfigurationBatchRequestV1(items)))
        val result = LocalConfigurationBatchCodec.decodeResult(outcome.result)
        assertEquals("configuration.batch.applied", result.code)
        assertEquals(10, result.installedCount)
        assertEquals(Revision(0), result.catalogRevision)

        // All 10 SKUs, 10 PUBLICATIONS, 1 UNIT_INDEX (piece), and 1 CATALOG_CURSOR persisted.
        assertEquals(10, f.rows.keys.count { it.kind == LocalConfigurationProfile.SKU })
        assertEquals(10, f.rows.keys.count { it.kind == LocalConfigurationProfile.PUBLICATION })
        assertEquals(1, f.rows.keys.count { it.kind == LocalConfigurationProfile.UNIT_INDEX })
        assertNotNull(f.rows[LocalConfigurationProfile.key(LocalConfigurationProfile.CATALOG_CURSOR, branchId)])

        val indexedRow = assertNotNull(f.rows[LocalConfigurationProfile.key(LocalConfigurationProfile.UNIT_INDEX, pieceId)])
        val decodedIndex = decodeCatalogUnitIndex(scope, indexedRow)
        assertEquals(piece, decodedIndex.definition)
    }

    @Test
    fun refusesUnverifiedSignatureWithoutPersistingAnyRow() = runTest {
        val f = ControlledBatchFixture(scope, actorId, deviceId, at, acceptSignatures = true, batchKey = batchKeyId)
        val valid = signedSku(index = 1, catalogRevision = 1L)
        val tampered = signedSku(index = 2, catalogRevision = 2L, signatureHex = "ff".repeat(64))
        val outcome = assertIs<ProposedOutcome.Reject>(f.execute(LocalConfigurationBatchRequestV1(listOf(valid, tampered))))
        assertEquals("catalog.publication_required", LocalConfigurationBatchCodec.decodeResult(outcome.result).code)
        assertTrue(f.rows.isEmpty(), "Rejected batch must not persist any aggregate row")
        assertTrue(f.claims.isEmpty(), "Rejected batch must not acquire any claim")
    }

    @Test
    fun refusesDuplicateBarcodeWithinBatchAndAcrossBatches() = runTest {
        val f = ControlledBatchFixture(scope, actorId, deviceId, at, batchKey = batchKeyId)
        val a = signedSku(index = 1, catalogRevision = 1L, barcodes = listOf("999000111222"))
        val b = signedSku(index = 2, catalogRevision = 2L, barcodes = listOf("999000111222"))
        val sameBatchReject = assertIs<ProposedOutcome.Reject>(f.execute(LocalConfigurationBatchRequestV1(listOf(a, b))))
        assertEquals("catalog.duplicate_identifier", LocalConfigurationBatchCodec.decodeResult(sameBatchReject.result).code)
        assertTrue(f.rows.isEmpty())

        assertIs<ProposedOutcome.Apply>(f.execute(LocalConfigurationBatchRequestV1(listOf(a))))
        val crossBatchReject = assertIs<ProposedOutcome.Reject>(f.execute(LocalConfigurationBatchRequestV1(listOf(b))))
        assertEquals("catalog.duplicate_identifier", LocalConfigurationBatchCodec.decodeResult(crossBatchReject.result).code)
        assertEquals(1, f.rows.keys.count { it.kind == LocalConfigurationProfile.SKU })
    }

    @Test
    fun refusesConflictingUnitDefinitionAndDuplicateUnitCodeAndLegacyUnitReuse() = runTest {
        val f = ControlledBatchFixture(scope, actorId, deviceId, at, batchKey = batchKeyId)
        val structured = signedSku(index = 1, catalogRevision = 1L, baseUnitId = pieceId, unitDefinitions = listOf(piece))
        val legacy = signedSku(index = 2, catalogRevision = 2L, baseUnitId = legacyUnitId, unitDefinitions = null)
        assertIs<ProposedOutcome.Apply>(f.execute(LocalConfigurationBatchRequestV1(listOf(structured, legacy))))

        // 1. Mutating existing unit ID's precision must be refused.
        val mutatedUnit = piece.copy(maximumScale = 2)
        val mutateReject = assertIs<ProposedOutcome.Reject>(
            f.execute(LocalConfigurationBatchRequestV1(listOf(signedSku(index = 3, catalogRevision = 3L, baseUnitId = pieceId, unitDefinitions = listOf(mutatedUnit))))),
        )
        assertEquals("catalog.unit_definition_conflict", LocalConfigurationBatchCodec.decodeResult(mutateReject.result).code)

        // 2. Assigning existing unit code ("pcs") to a different unit ID (boxId) must be refused.
        val collidingCodeUnit = box.copy(code = Code.exact("pcs"))
        val codeReject = assertIs<ProposedOutcome.Reject>(
            f.execute(LocalConfigurationBatchRequestV1(listOf(signedSku(index = 4, catalogRevision = 4L, baseUnitId = boxId, unitDefinitions = listOf(collidingCodeUnit))))),
        )
        assertEquals("catalog.unit_definition_conflict", LocalConfigurationBatchCodec.decodeResult(codeReject.result).code)

        // 3. Assigning a structured unit definition to a previously recorded legacy raw unit ID must be refused.
        val forgedLegacyUnit = CatalogUnit(legacyUnitId, Code.exact("leg"), UnitDimension.COUNT, 0)
        val legacyReject = assertIs<ProposedOutcome.Reject>(
            f.execute(LocalConfigurationBatchRequestV1(listOf(signedSku(index = 5, catalogRevision = 5L, baseUnitId = legacyUnitId, unitDefinitions = listOf(forgedLegacyUnit))))),
        )
        assertEquals("catalog.legacy_unit_identity", LocalConfigurationBatchCodec.decodeResult(legacyReject.result).code)
    }

    @Test
    fun requestContractRejectsOverSizedOrDuplicateSkuOrPublicationIds() {
        val oversized = (1..(LocalConfigurationBatchProfileV1.MAX_SKUS_PER_BATCH + 1)).map { idx -> signedSku(index = idx, catalogRevision = idx.toLong()) }
        assertFailsWith<IllegalArgumentException> { LocalConfigurationBatchRequestV1(oversized) }
        assertFailsWith<IllegalArgumentException> { LocalConfigurationBatchRequestV1(emptyList()) }

        val sharedSku = DomainId.random()
        assertFailsWith<IllegalArgumentException> {
            LocalConfigurationBatchRequestV1(
                listOf(
                    signedSku(index = 1, catalogRevision = 1L, skuId = sharedSku),
                    signedSku(index = 2, catalogRevision = 2L, skuId = sharedSku),
                ),
            )
        }

        val sharedPub = DomainId.random()
        assertFailsWith<IllegalArgumentException> {
            LocalConfigurationBatchRequestV1(
                listOf(
                    signedSku(index = 1, catalogRevision = 1L, publicationId = sharedPub),
                    signedSku(index = 2, catalogRevision = 2L, publicationId = sharedPub),
                ),
            )
        }
    }
}
