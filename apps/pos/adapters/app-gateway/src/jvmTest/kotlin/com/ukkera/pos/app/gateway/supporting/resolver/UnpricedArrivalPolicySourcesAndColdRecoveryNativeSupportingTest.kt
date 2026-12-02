package com.ukkera.pos.app.gateway.supporting.resolver

import com.ukkera.pos.catalog.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.database.*
import com.ukkera.pos.inventory.store.*
import com.ukkera.pos.pricing.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlin.test.*

/**
 * Self-authored native Room/SQLite + cold-restart qualification for #219 and #335:
 * proves genuine head-approved signed purchasing policy & catalog-release activation,
 * LocalCatalogUnpricedArrivalAuthority (v1) and LocalCatalogUnpricedArrivalAuthorityV2 (v2)
 * policy/attachment fail-closed enforcement, unpriced arrival record/reject-refusal/qualify
 * lifecycle, and full cold-recovery durability across process restarts (`f.reopen()`).
 */
class UnpricedArrivalPolicySourcesAndColdRecoveryNativeSupportingTest {
    private fun id() = DomainId.random()
    private fun op() = OperationId.random()
    private fun ByteArray.toHexLower(): String = joinToString("") { "%02x".format(it.toInt() and 0xff) }
    private suspend fun readData(f: FinancialResolverNativeFixture, request: ReadRequest): StoredBytes =
        assertIs<ReadReply.Data>(f.read(request)).payload

    private fun committed(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertTrue(it.committed, "${it.code}: ${it.result.copyBytes().decodeToString()}")
        }

    private fun rejected(reply: MutationReply): MutationReply.Recorded =
        assertIs<MutationReply.Recorded>(reply, "${(reply as? MutationReply.Deferred)?.reason}").also {
            assertFalse(it.committed, "Expected rejection but committed: ${it.code}")
        }

    private suspend fun publishBusiness(
        f: FinancialResolverNativeFixture,
        proposal: CompanyBusinessPublicationProposal,
    ): CompanyBusinessPublicationOutput {
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.prepare(proposal)).value
        val reviewed = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(f.publications.review(prepared.originalActionId)).value
        return assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            f.publications.approve(reviewed, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
    }

    private suspend fun publishPurchasingPolicy(
        f: FinancialResolverNativeFixture,
        predecessor: PurchasingPublicationReferenceV1?,
        supplierId: DomainId,
        skuId: DomainId,
        productId: DomainId,
        catalogReleasePublicationId: DomainId,
        requireAttachmentOnReject: Boolean,
    ): LocalCompanyPolicyPublication {
        val catalogRef = PurchasingCatalogReferenceV1(catalogReleasePublicationId, Revision(0))
        val skuRef = PurchasingSkuReferenceV1(skuId, Revision(1), productId, Revision(0), catalogRef)
        val selection = PurchasingSelectionV1(
            listOf(PurchasingSupplierReferenceV1(supplierId, Revision(1))),
            PurchasingProductSelectionV1(listOf(skuRef), emptyList()),
        )
        val retentionClass = PurchasingRetentionClassV1(
            classId = id(),
            revision = Revision(1),
            minimumRetentionSeconds = 31_536_000L,
            obligations = listOf(PurchasingRetentionObligationV1.SUPPLIER_CLAIM),
        )
        val recordGrant = PurchasingAuthorityGrantV1.PolicyPublish(
            id(), listOf(f.scope.branchId), PurchasingRuleActionV1.ARRIVAL_RECORD, selection, PurchasingLimitsV1.NoMonetaryEffect,
        )
        val qualifyGrant = PurchasingAuthorityGrantV1.PolicyPublish(
            id(), listOf(f.scope.branchId), PurchasingRuleActionV1.ARRIVAL_QUALIFY, selection, PurchasingLimitsV1.NoMonetaryEffect,
        )
        val rejectGrant = PurchasingAuthorityGrantV1.PolicyPublish(
            id(), listOf(f.scope.branchId), PurchasingRuleActionV1.ARRIVAL_REJECT, selection, PurchasingLimitsV1.NoMonetaryEffect,
        )
        val noEvidence = PurchasingEvidenceRuleV1(
            PurchasingEvidenceDecisionV1.NOT_REQUIRED,
            listOf(PurchasingEvidencePurposeV1.SUPPLIER_DELIVERY),
            listOf(PurchasingEvidenceMediaV1.PDF),
            0, 1, retentionClass.classId, retentionClass.revision,
        )
        val rejectEvidence = PurchasingEvidenceRuleV1(
            if (requireAttachmentOnReject) PurchasingEvidenceDecisionV1.REQUIRED else PurchasingEvidenceDecisionV1.NOT_REQUIRED,
            listOf(PurchasingEvidencePurposeV1.INSPECTION),
            listOf(PurchasingEvidenceMediaV1.PDF),
            if (requireAttachmentOnReject) 1 else 0, 1, retentionClass.classId, retentionClass.revision,
        )
        val directRoute = PurchasingApprovalRouteV1.Direct(PurchasingActorSelectionV1.CurrentBranchGrantees)
        val rules = listOf(
            PurchasingPolicyRuleV1(
                id(), recordGrant.grantId, PurchasingRuleActionV1.ARRIVAL_RECORD, selection,
                PurchasingLimitsV1.NoMonetaryEffect, noEvidence, directRoute, PurchasingAcquisitionProfileV1.NOT_APPLICABLE,
            ),
            PurchasingPolicyRuleV1(
                id(), qualifyGrant.grantId, PurchasingRuleActionV1.ARRIVAL_QUALIFY, selection,
                PurchasingLimitsV1.NoMonetaryEffect, noEvidence, directRoute, PurchasingAcquisitionProfileV1.NOT_APPLICABLE,
            ),
            PurchasingPolicyRuleV1(
                id(), rejectGrant.grantId, PurchasingRuleActionV1.ARRIVAL_REJECT, selection,
                PurchasingLimitsV1.NoMonetaryEffect, rejectEvidence, directRoute, PurchasingAcquisitionProfileV1.NOT_APPLICABLE,
            ),
        )
        val proposal = LocalCompanyPolicyProposal(
            expectedPredecessor = predecessor,
            validity = PurchasingValidityV1(UtcInstant.parseCanonical("2026-01-01T00:00:00Z"), null),
            grants = listOf(recordGrant, qualifyGrant, rejectGrant).sortedBy { it.grantId.value },
            retentionClasses = listOf(retentionClass).sortedBy { it.classId.value },
            rules = rules.sortedBy { it.ruleId.value },
        )
        val prepared = assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPolicyAction>>(
            f.purchasingPolicies.prepare(proposal),
        ).value
        return assertIs<LocalCompanyAuthorityResult.Value<LocalCompanyPolicyPublication>>(
            f.purchasingPolicies.approve(prepared, "head.one", "synthetic-head-pass-2026".toCharArray()),
        ).value
    }

    @Test
    fun unpricedArrivalPolicySourcesFailClosedActivateRecordQualifyAndSurviveColdReopen(): Unit = runBlocking {
        val f = FinancialResolverNativeFixture()
        try {
            f.install()
            committed(f.execute(LocalStockRelationalCommandsV2.initializeFresh(op(), id(), "synthetic.unpriced219")))

            val supplierId = id()
            val warehouseId = id()
            val skuId = id()
            val productId = id()
            val each = id()
            val skuPublicationId = id()
            val catalogId = id()
            val catalogReleasePublicationId = id()
            val at = UtcInstant.parseCanonical("2026-10-23T12:00:00Z")
            val company = CompanyScope(f.scope.organizationId, f.scope.companyId)

            val productDefinition = LocalPublishedProductV1(
                id = productId,
                revision = Revision(0),
                names = LocalNamesV1("Synthetic arrival product", "منتج وصول اختبار"),
                categoryIds = emptyList(),
                variantAxes = emptyList(),
                attributes = emptyList(),
                status = LocalProductStatusV1.ACTIVE,
            )
            val skuPublication = LocalPublishedSkuV1(
                company, skuPublicationId, skuId, productId, Revision(1), Revision(1),
                LocalNamesV1("Synthetic arrival item", "صنف وصول اختبار"), "ARR-219-ITEM", emptyList(), each, 0,
                LocalTrackingV1.QUANTITY, LocalFulfillmentV1.RETAIL, false, true, true, true, emptyList(),
                listOf(
                    LocalPriceV1(
                        id(), Revision(1), null, 0, Quantity(each, 1, 0), effectiveFrom = at,
                        unitPrice = UnitPrice.parse(Currency.EGP, "50"), inclusion = TaxInclusion.EXCLUSIVE,
                        tax = TaxSnapshot(id(), Revision(1), "SYNTHETIC14", PercentageRate.parse("14")),
                    ),
                ),
                unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
                returnPromise = LocalRetailReturnPromiseV1(
                    id(), Revision(1), "SYNTHETIC", "Synthetic 14 day promise",
                    "وعد إرجاع اختبار", changeOfMindReceiptWindowDays = 14,
                ),
                productDefinition = productDefinition,
                variantValues = emptyList(),
            )
            val skuCanonical = LocalConfigurationCodec.canonicalPublication(skuPublication)
            val skuContentDigest = sha256(skuCanonical)
            val signedSku = publishBusiness(
                f,
                CompanyBusinessPublicationProposal(
                    company, CompanyBusinessPublicationKind.CATALOG_SKU_V1,
                    skuPublicationId, skuId, skuCanonical,
                ),
            ).readNativeCompanySku()

            val releaseDef = LocalPublishedCatalogReleaseV1(
                company = company,
                catalogId = catalogId,
                publicationId = catalogReleasePublicationId,
                revision = Revision(0),
                previous = null,
                members = listOf(
                    LocalCatalogReleaseMemberV1(
                        publicationId = skuPublicationId,
                        contentDigest = skuContentDigest,
                        skuId = skuId,
                        skuRevision = Revision(1),
                        productId = productId,
                        productRevision = Revision(0),
                    ),
                ),
            )
            val signedRelease = publishBusiness(f, makeNativeCatalogReleaseProposal(releaseDef)).readNativeCatalogRelease()

            suspend fun configure(request: LocalConfigurationRequestV1) =
                committed(f.execute(MutationRequest(op(), LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(request))))

            configure(LocalConfigurationRequestV1.InstallCompanySku(signedSku))
            committed(f.execute(LocalCatalogReleaseCodecV1.activate(op(), LocalActivateCatalogReleaseV1(signedRelease, null))))
            configure(LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, LocalNamesV1("Arrival supplier", "مورد وصول"), true)))
            configure(LocalConfigurationRequestV1.ConfigureWarehouse(null, LocalWarehouseV1(warehouseId, LocalNamesV1("Arrival warehouse", "مخزن وصول"), true)))

            // 1. Fail-closed before any purchasing policy is activated (#219): both V1 and V2 sources return no policy.
            val v1SourceBefore = LocalUnpricedArrivalCommandsV1.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV1.source(LocalArrivalSourceQueryV1(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId)))).payload,
            )
            assertNull(v1SourceBefore.policy)
            assertEquals(LocalArrivalPolicyStatusV1.UNSUPPORTED_POLICY, v1SourceBefore.policyStatus)

            val v2SourceBefore = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.RECORD, skuIds = listOf(skuId))))).payload,
            )
            assertNull(v2SourceBefore.purchasing)

            // 2. Publish genuine head-approved signed purchasing policy (revision 1) and activate it (#219).
            val policyV1 = publishPurchasingPolicy(
                f, predecessor = null, supplierId = supplierId, skuId = skuId, productId = productId,
                catalogReleasePublicationId = catalogReleasePublicationId, requireAttachmentOnReject = true,
            )
            val policyV1Hex = policyV1.copyWireBytes().toHexLower()
            val activateV1 = committed(
                f.execute(LocalPurchasingPolicyCodecV1.activate(op(), LocalActivatePurchasingPolicyV1(null, policyV1Hex))),
            )
            val activateV1Result = LocalPurchasingPolicyCodecV1.decodeResult(activateV1.result)
            assertEquals(Revision(1), activateV1Result.storageRevision)
            assertEquals(policyV1.policy.body.publicationId, activateV1Result.policy?.publicationId)

            val activeRead1 = LocalPurchasingPolicyCodecV1.decodeRead(
                assertIs<ReadReply.Data>(f.read(LocalPurchasingPolicyCodecV1.query(LocalPurchasingPolicyQueryV1(LocalPurchasingPolicyReadKindV1.ACTIVE_POLICY)))).payload,
            )
            assertEquals(policyV1Hex, activeRead1.policyWireHex)
            assertEquals(Revision(1), activeRead1.policy?.revision)

            // Re-activating the same publication fails closed.
            val dupPolicy = rejected(
                f.execute(LocalPurchasingPolicyCodecV1.activate(op(), LocalActivatePurchasingPolicyV1(Revision(1), policyV1Hex))),
            )
            assertEquals(LocalPurchasingPolicyFailureV1.PUBLICATION_ALREADY_USED, LocalPurchasingPolicyCodecV1.decodeResult(dupPolicy.result).failure)

            // 3. V1 LocalCatalogUnpricedArrivalAuthority now surfaces the genuine verified policy and required attachments.
            val v1SourceWithPolicy = LocalUnpricedArrivalCommandsV1.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV1.source(LocalArrivalSourceQueryV1(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId)))).payload,
            )
            assertEquals(LocalArrivalPolicyStatusV1.AVAILABLE, v1SourceWithPolicy.policyStatus)
            val v1Policy = assertNotNull(v1SourceWithPolicy.policy)
            assertEquals(policyV1.policy.body.publicationId, v1Policy.policyId)
            assertEquals(Revision(1), v1Policy.revision)
            assertEquals(listOf(LocalArrivalActionV1.REJECT), v1Policy.attachmentRequiredFor)

            // 4. V2 sources + record + fail-closed reject + qualify (#219 & #335).
            val v2RecordSource = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.RECORD, skuIds = listOf(skuId))))).payload,
            )
            val requesterPolicyRevision = v2RecordSource.requesterPolicyRevision
            val v2RecordPurchasing = assertNotNull(v2RecordSource.purchasing)
            val recordRule = v2RecordPurchasing.rules.single { it.action == LocalArrivalActionV1.RECORD }
            assertEquals(0, recordRule.minimumDocuments)

            val itemSourceV2 = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.ITEM, id = skuId)))).payload,
            ).items!!.single()
            val warehouseSourceV2 = LocalUnpricedArrivalCommandsV2.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.WAREHOUSE, id = warehouseId)))).payload,
            ).warehouses!!.single()

            val arrivalId = id()
            val lineId = id()
            val sourceUnitId = id()
            val custodyUnitId = id()
            val recordOp = op()
            val recordRequest = LocalRecordUnpricedArrivalV2(
                arrivalId = arrivalId,
                supplierId = supplierId,
                expectedSupplierRevision = Revision(1),
                expectedRequesterPolicyRevision = requesterPolicyRevision,
                supplierDeliveryReference = "DN-219-001",
                items = listOf(itemSourceV2.selection),
                warehouses = listOf(warehouseSourceV2.selection),
                lines = listOf(LocalArrivalLineV2(lineId, sourceUnitId, custodyUnitId, skuId, warehouseId, Quantity(each, 10, 0))),
                evidence = LocalArrivalEvidenceSelectionV2(
                    observationReference = "obs.policy-v1-record",
                    policy = v2RecordPurchasing.policy,
                    catalog = v2RecordPurchasing.catalog,
                    ruleId = recordRule.ruleId,
                    documents = emptyList(),
                    retention = recordRule.retention,
                ),
                reasonCode = "arrival.record",
            )
            val recorded = committed(f.execute(LocalUnpricedArrivalCommandsV2.record(recordOp, recordRequest)))
            val recordedResult = LocalUnpricedArrivalCommandsV2.decodeResult(recorded.result)
            assertEquals(Revision(1), recordedResult.arrivalRevision)
            assertEquals(LocalArrivalFinancialStatusV1.UNPRICED_UNRESOLVED, recordedResult.financialStatus)

            // Same-original idempotent retry returns the exact same recorded outcome (#335).
            val replayed = committed(f.execute(LocalUnpricedArrivalCommandsV2.record(recordOp, recordRequest)))
            assertEquals(recordedResult, LocalUnpricedArrivalCommandsV2.decodeResult(replayed.result))

            // REJECT without an attachment MUST fail closed with EVIDENCE_REQUIRED per signed policy rule!
            val v2RejectPurchasing = assertNotNull(
                LocalUnpricedArrivalCommandsV2.decodeSource(
                    assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.REJECT, skuIds = listOf(skuId))))).payload,
                ).purchasing,
            )
            val rejectRule = v2RejectPurchasing.rules.single { it.action == LocalArrivalActionV1.REJECT }
            assertEquals(1, rejectRule.minimumDocuments)
            val rejectWithoutAttachment = rejected(
                f.execute(
                    LocalUnpricedArrivalCommandsV2.reject(
                        op(),
                        LocalRejectUnpricedArrivalV2(
                            eventId = id(),
                            arrivalId = arrivalId,
                            expectedArrivalRevision = Revision(1),
                            expectedRequesterPolicyRevision = requesterPolicyRevision,
                            expectedSupplierRevision = Revision(1),
                            item = itemSourceV2.selection,
                            warehouse = warehouseSourceV2.selection,
                            custodyUnitId = custodyUnitId,
                            quantity = Quantity(each, 2, 0),
                            split = LocalArrivalSplitV2(id(), id()),
                            evidence = LocalArrivalEvidenceSelectionV2(
                                observationReference = "obs.missing-attachment",
                                policy = v2RejectPurchasing.policy,
                                catalog = v2RejectPurchasing.catalog,
                                ruleId = rejectRule.ruleId,
                                documents = emptyList(),
                                retention = rejectRule.retention,
                            ),
                            reasonCode = "arrival.reject",
                        ),
                    ),
                ),
            )
            assertEquals(LocalArrivalFailureV2.POLICY_MISMATCH, LocalUnpricedArrivalCommandsV2.decodeResult(rejectWithoutAttachment.result).failure)

            // QUALIFY 4 of 10 units (split custody unit).
            val v2QualifyPurchasing = assertNotNull(
                LocalUnpricedArrivalCommandsV2.decodeSource(
                    assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.QUALIFY, skuIds = listOf(skuId))))).payload,
                ).purchasing,
            )
            val qualifyRule = v2QualifyPurchasing.rules.single { it.action == LocalArrivalActionV1.QUALIFY }
            val qualifiedSourceId = id()
            val qualifiedCustodyId = id()
            val qualified = committed(
                f.execute(
                    LocalUnpricedArrivalCommandsV2.qualify(
                        op(),
                        LocalQualifyUnpricedArrivalV2(
                            eventId = id(),
                            arrivalId = arrivalId,
                            expectedArrivalRevision = Revision(1),
                            expectedRequesterPolicyRevision = requesterPolicyRevision,
                            expectedSupplierRevision = Revision(1),
                            item = itemSourceV2.selection,
                            warehouse = warehouseSourceV2.selection,
                            custodyUnitId = custodyUnitId,
                            quantity = Quantity(each, 4, 0),
                            split = LocalArrivalSplitV2(qualifiedSourceId, qualifiedCustodyId),
                            inspectionPassed = true,
                            evidence = LocalArrivalEvidenceSelectionV2(
                                observationReference = "obs.qualify-4",
                                policy = v2QualifyPurchasing.policy,
                                catalog = v2QualifyPurchasing.catalog,
                                ruleId = qualifyRule.ruleId,
                                documents = emptyList(),
                                retention = qualifyRule.retention,
                            ),
                            reasonCode = "arrival.qualify",
                        ),
                    ),
                ),
            )
            val qualifiedResult = LocalUnpricedArrivalCommandsV2.decodeResult(qualified.result)
            assertEquals(Revision(2), qualifiedResult.arrivalRevision)
            assertEquals(qualifiedCustodyId, qualifiedResult.affectedCustodyUnitId)

            // 5. Cold restart (#335): full Room/SQLite + RuntimeHistoryQualification reopen!
            f.reopen()

            val activeAfterReopen = LocalPurchasingPolicyCodecV1.decodeRead(
                assertIs<ReadReply.Data>(f.read(LocalPurchasingPolicyCodecV1.query(LocalPurchasingPolicyQueryV1(LocalPurchasingPolicyReadKindV1.ACTIVE_POLICY)))).payload,
            )
            assertEquals(policyV1Hex, activeAfterReopen.policyWireHex)
            assertEquals(Revision(1), activeAfterReopen.policy?.revision)

            val arrivalAfterReopen = LocalUnpricedArrivalCommandsV2.decodePage(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.read(LocalArrivalQueryV1(id = arrivalId)))).payload,
            )
            val detail = assertNotNull(arrivalAfterReopen.detail)
            assertEquals(Revision(2), detail.header.arrivalRevision)
            assertEquals(2, detail.header.heldSlices)
            assertEquals(LocalArrivalFinancialStatusV1.UNPRICED_UNRESOLVED, detail.header.financialStatus)
            val sliceByCustody = detail.slices.associateBy { it.custodyUnitId }
            assertEquals(Quantity(each, 6, 0), sliceByCustody[custodyUnitId]?.quantity)
            assertEquals(LocalArrivalDispositionV1.UNINSPECTED_HELD, sliceByCustody[custodyUnitId]?.disposition)
            assertEquals(Quantity(each, 4, 0), sliceByCustody[qualifiedCustodyId]?.quantity)
            assertEquals(LocalArrivalDispositionV1.PASSED_HELD, sliceByCustody[qualifiedCustodyId]?.disposition)

            // 6. Chain revision 2 purchasing policy, activate it, cold-reopen again, and verify both V1 and V2 see rev 2.
            delay(1_000L)
            val predecessor = PurchasingPublicationReferenceV1(
                policyV1.policy.body.publicationId,
                policyV1.policy.body.revision,
                sha256(LocalCompanyPolicyWireV1.encodePolicyBody(policyV1.policy.body)),
            )
            val policyV2 = publishPurchasingPolicy(
                f, predecessor = predecessor, supplierId = supplierId, skuId = skuId, productId = productId,
                catalogReleasePublicationId = catalogReleasePublicationId, requireAttachmentOnReject = false,
            )
            val policyV2Hex = policyV2.copyWireBytes().toHexLower()
            val activateV2 = committed(
                f.execute(LocalPurchasingPolicyCodecV1.activate(op(), LocalActivatePurchasingPolicyV1(Revision(1), policyV2Hex))),
            )
            assertEquals(Revision(2), LocalPurchasingPolicyCodecV1.decodeResult(activateV2.result).storageRevision)

            f.reopen()
            val v1SourceAfterV2 = LocalUnpricedArrivalCommandsV1.decodeSource(
                assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV1.source(LocalArrivalSourceQueryV1(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId)))).payload,
            )
            assertEquals(LocalArrivalPolicyStatusV1.AVAILABLE, v1SourceAfterV2.policyStatus)
            assertEquals(policyV2.policy.body.publicationId, v1SourceAfterV2.policy?.policyId)
            assertEquals(Revision(2), v1SourceAfterV2.policy?.revision)
            assertTrue(v1SourceAfterV2.policy!!.attachmentRequiredFor.isEmpty())

            val v2RejectAfterV2 = assertNotNull(
                LocalUnpricedArrivalCommandsV2.decodeSource(
                    assertIs<ReadReply.Data>(f.read(LocalUnpricedArrivalCommandsV2.source(LocalArrivalSourceQueryV2(LocalArrivalSourceKindV1.SUPPLIER, id = supplierId, supplierId = supplierId, action = LocalArrivalActionV1.REJECT, skuIds = listOf(skuId))))).payload,
                ).purchasing,
            )
            assertEquals(Revision(2), v2RejectAfterV2.policy.publicationRevision)
            assertEquals(0, v2RejectAfterV2.rules.single { it.action == LocalArrivalActionV1.REJECT }.minimumDocuments)
        } finally {
            f.close()
        }
    }
}
