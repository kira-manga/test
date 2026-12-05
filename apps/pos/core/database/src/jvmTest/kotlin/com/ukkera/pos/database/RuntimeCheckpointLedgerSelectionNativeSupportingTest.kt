package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.catalog.CatalogUnit
import com.ukkera.pos.catalog.UnitDimension
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.inventory.store.LocalStockRelationalCommandsV2
import com.ukkera.pos.pricing.TaxInclusion
import com.ukkera.pos.pricing.TaxSnapshot
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.*
import org.junit.Assume.assumeTrue

/**
 * Self-authored supporting tests for source-fixed bounded settled-checkpoint selection of
 * employee enrollment, policy activation, device admission and company business publication
 * ledgers. Exercises genuine Linux SOFTWARE native custody, real Room/SQLite storage,
 * verbatim EmployeeSeedRoot reuse, separate read-close evidence and post-close ledger
 * reobservation without enabling shortened RUN admission.
 */
class RuntimeCheckpointLedgerSelectionNativeSupportingTest {
    @Test fun boundedCheckpointSelectionVerifiesAllFourCompanyLedgersAndPreservesFullAudit(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("bounded-ledger-all-four")
            try {
                val prepared = populateAllFourLedgers(fixture)
                val expectedData = fixture.data()
                fixture.master.close()
                val masterRoot = fixture.root.resolve("master")

                withClaimedCustody(masterRoot) { custody ->
                    val verified = RuntimeHistoryCheckpointLedgerVerifier.verifySettledCheckpoint(custody)
                    assertTrue(verified.hasCompanyLedgerContainer)
                    assertEquals(1, verified.employeeEnrollmentSequences.size)
                    assertEquals(1, verified.employeePolicyActivationSequences.size)
                    assertEquals(1, verified.deviceAdmissionSequences.size)
                    assertEquals(1, verified.businessPublicationSequences.size)
                    val allSequences = verified.employeeEnrollmentSequences +
                        verified.employeePolicyActivationSequences +
                        verified.deviceAdmissionSequences +
                        verified.businessPublicationSequences
                    assertEquals(4, allSequences.distinct().size)
                    for (seq in allSequences) {
                        assertTrue(seq in 2L..verified.settledHead.historySequence, "Sequence $seq out of settled range")
                    }
                    assertEquals(expectedData.originalRecordDigest, verified.originalRecordDigest)
                }

                // Full audited cold reopen remains active and unaffected after bounded checkpoint verification.
                fixture.cold(listOf(prepared.deviceApproval), expectedData)
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    @Test fun boundedCheckpointTraversalEmitsOnlySourceFixedLedgerPassesAndReusesEmployeeSeedRoot(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("bounded-ledger-passes")
            try {
                populateAllFourLedgers(fixture)
                fixture.master.close()
                val masterRoot = fixture.root.resolve("master")

                withClaimedCustody(masterRoot) { custody ->
                    custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openSettledCheckpointReadOnly()
                        val observedPasses = linkedSetOf<NativeHistoryReadPassV2>()
                        var closeStarted = false
                        try {
                            val dao = RuntimeHistoryDao(session)
                            val schema = RuntimeHistorySchemaCensusV2()
                            while (true) {
                                val page = dao.schemaPage() ?: break
                                page.items.forEach(schema::consume)
                            }
                            schema.finish(session.original)
                            RuntimeHistoryStartup.verifySettledCheckpoint(session)
                            while (true) {
                                val item = dao.next() ?: break
                                try { observedPasses += item.metadata.pass } finally { item.clear() }
                            }
                            closeStarted = true
                            val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
                            val after = custody.reobserveCheckpointReadAfterActualClose(closed)
                            assertEquals(session.original.recordDigest, after.recordDigest)
                        } finally {
                            if (!closeStarted) withContext(NonCancellable) { session.closeCheckpointRead() }
                        }

                        // Verbatim EmployeeSeedRoot reuse + bounded policy/device/publication passes only.
                        assertTrue(NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENTS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_MUTATIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_IMAGE in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.EMPLOYEE_ENROLLMENT_CHUNKS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_MUTATIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_LINEAGE in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_IMAGE in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_POLICY_ACTIVATION_CHUNKS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_MUTATIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_LINEAGE in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_IMAGE in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_DEVICE_ADMISSION_CHUNKS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATION_MUTATIONS in observedPasses)
                        assertTrue(NativeHistoryReadPassV2.CHECKPOINT_BUSINESS_PUBLICATION_CHUNKS in observedPasses)

                        val forbiddenFullAuditPasses = setOf(
                            NativeHistoryReadPassV2.CENSUS,
                            NativeHistoryReadPassV2.EVENTS,
                            NativeHistoryReadPassV2.EVENT_MUTATIONS,
                            NativeHistoryReadPassV2.EVENT_CHUNKS,
                            NativeHistoryReadPassV2.LINEAGE,
                            NativeHistoryReadPassV2.LINEAGE_IMAGE,
                            NativeHistoryReadPassV2.LINEAGE_TIP,
                            NativeHistoryReadPassV2.LINEAGE_CURRENT,
                            NativeHistoryReadPassV2.COMMANDS,
                            NativeHistoryReadPassV2.STOCK_AGGREGATES,
                            NativeHistoryReadPassV2.STOCK_REVERSE,
                            NativeHistoryReadPassV2.ACCOUNT_RELATIONS,
                            NativeHistoryReadPassV2.ACCESS_RELATIONS,
                            NativeHistoryReadPassV2.ARCHIVE_RELATIONS,
                            NativeHistoryReadPassV2.APPROVAL_RELATIONS,
                        )
                        for (forbidden in forbiddenFullAuditPasses) {
                            assertFalse(forbidden in observedPasses, "Unexpected full-audit pass in bounded checkpoint read: $forbidden")
                        }
                    }, discard = { custody.denyDataUse() })
                }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    @Test fun prematureCloseReusedCloseAndShortenedRunAdmissionAreRejected(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            val fixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("bounded-ledger-close-guards")
            try {
                populateAllFourLedgers(fixture)
                fixture.master.close()
                val masterRoot = fixture.root.resolve("master")

                // Subcase A: premature close before schema/traversal is rejected by native post-close reobservation.
                withClaimedCustody(masterRoot) { custody ->
                    custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openSettledCheckpointReadOnly()
                        val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
                        assertFails { custody.reobserveCheckpointReadAfterActualClose(closed) }
                    }, discard = { custody.denyDataUse() })
                }

                // Subcase B: completed checkpoint close is single-use and NEVER grants shortened Room RUN admission.
                withClaimedCustody(masterRoot) { custody ->
                    custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openSettledCheckpointReadOnly()
                        RuntimeHistoryCheckpointLedgerVerifier.verifySession(session)
                        val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
                        val after = custody.reobserveCheckpointReadAfterActualClose(closed)
                        assertEquals(session.original.recordDigest, after.recordDigest)
                        assertFails { custody.reobserveCheckpointReadAfterActualClose(closed) }
                        assertFails { custody.admitOriginalRoomAfterClosedRead(after) }
                    }, discard = { custody.denyDataUse() })
                }
            } finally { withContext(NonCancellable) { fixture.close() } }
        }
    }

    @Test fun tamperedSelectedLedgerEventAndMissingCompanionLedgerFailClosed(): Unit = runBlocking {
        assumeTrue(System.getProperty("os.name") == "Linux")
        withTimeout(300_000L) {
            // Subcase A: tampering with a selected ledger event's chunk fails closed during bounded verification.
            val chunkTamperFixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("bounded-ledger-chunk-tamper")
            try {
                populateAllFourLedgers(chunkTamperFixture)
                chunkTamperFixture.master.close()
                val masterRoot = chunkTamperFixture.root.resolve("master")
                val enrollmentSequence = withClaimedCustody(masterRoot) { custody ->
                    RuntimeHistoryCheckpointLedgerVerifier.verifySettledCheckpoint(custody)
                        .employeeEnrollmentSequences.single()
                }
                tamperChunkBytePreservingTriggers(
                    masterRoot.resolve("native-data/ukkera-self-owned-target-v1/database/master.db"),
                    enrollmentSequence,
                )
                withClaimedCustody(masterRoot) { custody ->
                    assertFails { RuntimeHistoryCheckpointLedgerVerifier.verifySettledCheckpoint(custody) }
                }
            } finally { withContext(NonCancellable) { chunkTamperFixture.close() } }

            // Subcase B: deleting the external business-publication ledger after close fails post-close reobservation.
            val ledgerRemovalFixture = DeviceReadmissionNativeEffectsSupportingTest.Fixture("bounded-ledger-reobserve-tamper")
            try {
                populateAllFourLedgers(ledgerRemovalFixture)
                ledgerRemovalFixture.master.close()
                val masterRoot = ledgerRemovalFixture.root.resolve("master")
                val publicationLedger = Files.walk(masterRoot).use { paths ->
                    paths.filter { it.fileName.toString() == "ledger-business-publications.v2" }.toList()
                }.single()

                withClaimedCustody(masterRoot) { custody ->
                    custody.runRoomWork(block = {
                        custody.recoverOriginalRollbackPager()
                        val session = custody.openSettledCheckpointReadOnly()
                        RuntimeHistoryCheckpointLedgerVerifier.verifySession(session)
                        val closed = withContext(NonCancellable) { session.closeCheckpointRead() }
                        Files.delete(publicationLedger)
                        assertFails { custody.reobserveCheckpointReadAfterActualClose(closed) }
                    }, discard = { custody.denyDataUse() })
                }
            } finally { withContext(NonCancellable) { ledgerRemovalFixture.close() } }
        }
    }

    private data class PreparedLedgers(val deviceApproval: LocalDevicePairingApproval)

    private suspend fun populateAllFourLedgers(
        fixture: DeviceReadmissionNativeEffectsSupportingTest.Fixture,
    ): PreparedLedgers {
        fixture.install(additionalAdministrativeActions = setOf(SecurityAction.CATALOG_ACTIVATE))
        val coordinates = fixture.master.coordinates
        val scope = coordinates.scope
        val original = fixture.original()

        // 1. Device admission ledger entry.
        val target = fixture.target("bounded-client")
        val sdk = target.acquireSdkIdentity(fixture.masterSdk.appId, "Synthetic bounded checkpoint client")
        val deviceApproval = fixture.initial(target, sdk)
        fixture.apply(deviceApproval)
        fixture.importApproval(target, deviceApproval)

        // 2. Employee enrollment ledger entry.
        val cashierId = DomainId.random()
        val devices = setOf(coordinates.deviceId, sdk.target.admission.deviceId)
        val initialActions = setOf(SecurityAction.CASH_READ, SecurityAction.ORDER_READ)
        val enrollmentDefinition = fixture.master.account(cashierId, "cashier.bounded", initialActions, devices)
        val enrollmentRequest = DomainId.random()
        val preparedEnrollment = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeeEnrollmentAction>>(
            original.prepareEmployeeEnrollment(enrollmentRequest, enrollmentDefinition, true)).value
        val approvedEnrollment = assertIs<LocalCompanyAuthorityResult.Value<AndroidLocalEmployeeEnrollmentConnection>>(
            original.approveEmployeeEnrollment(preparedEnrollment, "head.one", "synthetic-head-pass-2026".toCharArray())).value
        assertIs<LocalCredentialAdministrationResult.Applied>(
            approvedEnrollment.provisionAccount(enrollmentRequest, enrollmentDefinition, "synthetic-cashier-pass-2026".toCharArray()))

        // 3. Employee policy activation ledger entry.
        val updatedPolicy = ActivatedLocalPolicy(
            scope = scope,
            actorId = cashierId,
            revision = Revision(1),
            grants = enrollmentDefinition.policy.grants,
            sessionPolicy = LocalSessionPolicy(2),
            throttlePolicy = enrollmentDefinition.policy.throttlePolicy,
            approvalPolicy = null,
        )
        val preparedPolicy = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeePolicyActivationAction>>(
            original.prepareEmployeePolicy(DomainId.random(), updatedPolicy)).value
        val approvedPolicy = assertIs<LocalCompanyAuthorityResult.Value<LocalEmployeePolicyActivationAuthorityReceipt>>(
            original.approveEmployeePolicy(preparedPolicy, "head.one", "synthetic-head-pass-2026".toCharArray())).value
        withTimeout(10_000L) {
            var activation = original.activateEmployeePolicy(approvedPolicy, updatedPolicy)
            while (activation == LocalCredentialAdministrationResult.Busy) {
                delay(50)
                activation = original.activateEmployeePolicy(approvedPolicy, updatedPolicy)
            }
            assertIs<LocalCredentialAdministrationResult.Applied>(activation)
        }

        // 4. Company business publication observation ledger entry.
        val publications = assertNotNull(original.originalBusinessPublications())
        val each = DomainId.random()
        val skuId = DomainId.random()
        val publishedSku = LocalPublishedSkuV1(
            company = CompanyScope(scope.organizationId, scope.companyId),
            publicationId = DomainId.random(),
            skuId = skuId,
            productId = DomainId.random(),
            catalogRevision = Revision(1),
            skuRevision = Revision(1),
            names = LocalNamesV1("Synthetic bounded SKU", "صنف اختبار"),
            code = "BOUNDED-TEST-SKU",
            barcodes = emptyList(),
            baseUnitId = each,
            quantityScale = 0,
            tracking = LocalTrackingV1.QUANTITY,
            fulfillment = LocalFulfillmentV1.RETAIL,
            requiresExpiry = false,
            canPurchase = true,
            canSell = true,
            active = true,
            conversions = emptyList(),
            prices = listOf(LocalPriceV1(
                ruleId = DomainId.random(),
                revision = Revision(1),
                channel = null,
                priority = 0,
                minimumQuantity = Quantity(each, 1, 0),
                effectiveFrom = TEST_TIME,
                unitPrice = UnitPrice.parse(Currency.EGP, "25.00"),
                inclusion = TaxInclusion.EXCLUSIVE,
                tax = TaxSnapshot(DomainId.random(), Revision(1), "SYNTHETIC_ZERO", PercentageRate.parse("0")),
            )),
            unitDefinitions = listOf(CatalogUnit(each, Code.exact("EA"), UnitDimension.COUNT, 0)),
            containerDeposit = null,
        )
        val proposal = CompanyBusinessPublicationProposal(
            publishedSku.company,
            CompanyBusinessPublicationKind.CATALOG_SKU_V1,
            publishedSku.publicationId,
            publishedSku.skuId,
            LocalConfigurationCodec.canonicalPublication(publishedSku),
        )
        val pubAction = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.prepare(proposal)).value
        val pubReview = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationAction>>(
            publications.review(pubAction.originalActionId)).value
        val signedSku = assertIs<LocalCompanyAuthorityResult.Value<CompanyBusinessPublicationOutput>>(
            publications.approve(pubReview, "head.one", "synthetic-head-pass-2026".toCharArray()))
            .value.readNativeCompanySku()
        fixture.master.withOwner { endpoint, credentials ->
            val initReply = assertIs<MutationReply.Recorded>(endpoint.execute(
                credentials,
                LocalStockRelationalCommandsV2.initializeFresh(OperationId.random(), DomainId.random(), "synthetic.bounded"),
            ))
            assertTrue(initReply.committed)
            val install = endpoint.execute(
                credentials,
                MutationRequest(
                    OperationId.random(),
                    LocalConfigurationProfile.COMMAND,
                    LocalConfigurationCodec.encode(LocalConfigurationRequestV1.InstallCompanySku(signedSku)),
                ),
            )
            val installReply = assertIs<MutationReply.Recorded>(install,
                (install as? MutationReply.Deferred)?.reason?.name)
            assertTrue(installReply.committed, installReply.code)
        }

        return PreparedLedgers(deviceApproval)
    }

    private suspend fun <T> withClaimedCustody(
        masterRoot: Path,
        block: suspend (SelfOwnedNativeHistoryCustody) -> T,
    ): T {
        val context = assertIs<SelfOwnedNativeOpenResult.Opened>(
            DesktopSelfOwnedInstallationOwner.open(LanLinuxOriginalOs(masterRoot), SelfOwnedNativeProfileV1.LIVE)).context
        val custody = try {
            assertIs<SelfOwnedNativeHistoryClaimResult.Claimed>(
                DesktopSelfOwnedInstallationOwner.claimOriginalHistoryCustody(context)).custody
        } catch (failure: Throwable) {
            withContext(NonCancellable) { context.close() }
            throw failure
        }
        return try { block(custody) } finally { withContext(NonCancellable) { custody.close() } }
    }

    private fun tamperChunkBytePreservingTriggers(databasePath: Path, sequence: Long) {
        BundledSQLiteDriver().open(databasePath.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                fun guards() = raw.prepare(
                    "SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name='runtime_history_chunk_v2' ORDER BY name"
                ).use { buildList { while (it.step()) add(it.getText(0) to it.getText(1)) } }
                val before = guards()
                fun quoted(name: String) = "`" + name.replace("`", "``") + "`"
                for ((name, _) in before) raw.prepare("DROP TRIGGER ${quoted(name)}").use { it.step() }
                val bytes = raw.prepare("SELECT bytes FROM runtime_history_chunk_v2 WHERE sequence=? AND ordinal=0").use {
                    it.bindLong(1, sequence)
                    check(it.step())
                    it.getBlob(0)
                }
                check(bytes.isNotEmpty())
                bytes[0] = (bytes[0].toInt() xor 0x01).toByte()
                raw.prepare("UPDATE runtime_history_chunk_v2 SET bytes=? WHERE sequence=? AND ordinal=0").use {
                    it.bindBlob(1, bytes)
                    it.bindLong(2, sequence)
                    it.step()
                }
                raw.prepare("SELECT changes()").use { check(it.step() && it.getLong(0) == 1L && !it.step()) }
                for ((_, ddl) in before) raw.prepare(ddl).use { it.step() }
                check(guards() == before)
                raw.prepare("COMMIT").use { it.step() }
            } catch (failure: Throwable) {
                raw.prepare("ROLLBACK").use { it.step() }
                throw failure
            }
        }
    }
}
