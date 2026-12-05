package com.ukkera.pos.database

import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.LocalOriginalClientJournalAction
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlin.test.*

/** Self-authored supporting source binding of the F-SUPPLIER input on a native local Master. */
class OpeningPayablesNativeIntegrationTest {
    @Test fun nativeOpeningObligationsAppearInCurrentPayablesAndKeepTheirOriginals(): Unit = runBlocking {
        val fixture = LanBusinessNativeFixture()
        val supplierId = DomainId.random()
        val supplierNames = LocalNamesV1("Synthetic opening supplier", "مورد افتتاحي تجريبي")
        val openingDate = BusinessDate(LocalDate(2026, 10, 28))
        val amount = Money(Currency.EGP, 75_000)
        try {
            fixture.install(authenticate = false, additionalReadActions = setOf(SecurityAction.PURCHASING_READ))
            fixture.openUi(LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT).close()
            fixture.login()
            suspend fun policy() = assertIs<LocalAdministrationReadResult.Available>(fixture.administration.readAdministration(
                fixture.credentials, LocalAdministrationQuery(LocalAdministrationDirectory.ACCOUNTS, fixture.actor)))
                .view.accountDetail!!.policy
            suspend fun replacePolicy(grants: List<PermissionGrant>) {
                val previous = policy()
                fixture.activatePolicy(ActivatedLocalPolicy(fixture.scope, fixture.actor, previous.revision.next(), grants,
                    previous.sessionPolicy, previous.throttlePolicy, previous.approvalPolicy, previous.employeeCreationConfiguration))
            }
            replacePolicy(policy().grants + listOf(
                Permission(SecurityAction.SUPPLIER_ADMINISTRATION, PermissionVerb.ADMINISTER),
                Permission(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM),
            ).map { PermissionGrant(it, fixture.scope, GrantEffect.ALLOW, PermissionLimits(amount, 10),
                OwnerAccess.OWN_ONLY, fixture.actor) })
            val supplier = LocalConfigurationRequestV1.ConfigureSupplier(null, LocalSupplierV1(supplierId, supplierNames, true))
            assertTrue(assertIs<MutationReply.Recorded>(fixture.execute(MutationRequest(OperationId.random(),
                LocalConfigurationProfile.COMMAND, LocalConfigurationCodec.encode(supplier)))).committed)
            val supplierRead = ReadRequest(LocalConfigurationProfile.QUERY, LocalConfigurationCodec.query(
                LocalConfigurationQueryV1(LocalConfigurationProfile.SUPPLIER, id = supplierId)))
            val supplierRevision = LocalConfigurationCodec.decodePage(
                assertIs<ReadReply.Data>(fixture.read(supplierRead)).payload).items.single().storageRevision
            val legacyPayables = ReadRequest(LocalPurchasingProfile.READ, LocalPurchasingCodec.query(
                LocalPurchasingQueryV1(LocalPurchasingSectionV1.PAYABLE, includeCosts = true)))
            val oldInvoiceBytes = assertIs<ReadReply.Data>(fixture.read(legacyPayables)).payload
            assertEquals(emptyList(), LocalPurchasingCodec.page(oldInvoiceBytes).documents)

            val firstDebt = LocalRecordOpeningSupplierObligationV1(
                DomainId("71000000-0000-4000-8000-000000000101"), supplierId, supplierRevision, DomainId.random(),
                "QA-OPEN-LEDGER-2026/0001",
                LocalOpeningSupplierDocumentaryEvidenceV1("POS-OPEN-001", "Synthetic opening ledger balance 750.00 EGP"),
                openingDate, amount, "", "synthetic.opening.supplier",
            )
            val obligations = listOf(firstDebt, firstDebt.copy(
                obligationId = DomainId("71000000-0000-4000-8000-000000000102"),
                sourceEvidenceId = DomainId.random(), sourceReference = "QA-OPEN-LEDGER-2026/0002",
                sourceDocument = LocalOpeningSupplierDocumentaryEvidenceV1("POS-OPEN-002", "Synthetic second opening ledger balance"),
                amount = Money(Currency.EGP, 25_000),
            ))
            val requests = obligations.map { LocalOpeningSupplierObligationCommands.record(OperationId.random(), it) }
            val originals = requests.map { assertIs<MutationReply.Recorded>(fixture.execute(it)).also { result ->
                assertTrue(result.committed, result.code)
            } }
            val expected = obligations.zip(requests).map { (document, request) ->
                LocalOpeningPayableV2(document.obligationId, supplierId, supplierNames, document.sourceReference,
                    openingDate, document.amount, request.operationId)
            }
            suspend fun page(input: LocalPayablesQueryV2) = LocalPayablesDirectoryV2.decodePage(
                assertIs<ReadReply.Data>(fixture.read(LocalPayablesDirectoryV2.read(input))).payload)
            val first = page(LocalPayablesQueryV2(limit = 1))
            assertEquals(emptyList(), first.invoices)
            assertEquals(listOf(expected.first()), first.openingObligations)
            assertEquals(LocalPayablesCursorV2(null, obligations.first().obligationId), first.next)
            val second = page(LocalPayablesQueryV2(first.next, 1))
            assertEquals(emptyList(), second.invoices)
            assertEquals(listOf(expected.last()), second.openingObligations)
            assertNull(second.next)
            assertEquals(oldInvoiceBytes, assertIs<ReadReply.Data>(fixture.read(legacyPayables)).payload)

            fixture.reopen()
            assertEquals(expected, page(LocalPayablesQueryV2()).openingObligations)
            val profile = LocalMasterRpcWorkflowProfile.LAN_BUSINESS
            val combined = LocalPayablesDirectoryV2.read(LocalPayablesQueryV2())
            val openingDetail = ReadRequest(LocalOpeningSupplierObligationProfile.READ, LocalOpeningSupplierObligationCodec.query(
                LocalOpeningSupplierObligationQueryV1(id = firstDebt.obligationId, limit = 1)))
            val changes = assertIs<LocalMasterChangesClient>(fixture.endpoint)
            val batch = assertIs<LocalMasterChangesBatchClient>(fixture.endpoint)
            val snapshot = batch.snapshotBatch(fixture.credentials, profile, listOf(combined, openingDetail, legacyPayables))
            val snapshots = assertIs<LocalMasterChangesBatchReplyV1.Snapshot>(snapshot,
                "Payables batch problem: ${(snapshot as? LocalMasterChangesBatchReplyV1.Unavailable)?.reason}")
            assertEquals(3, snapshots.snapshots.size)
            assertEquals(expected, LocalPayablesDirectoryV2.decodePage(snapshots.snapshots[0].data.payload).openingObligations)
            assertEquals(firstDebt.obligationId, LocalOpeningSupplierObligationCodec.decodePage(
                snapshots.snapshots[1].data.payload).entries.single().id)
            assertEquals(oldInvoiceBytes, snapshots.snapshots[2].data.payload)
            val unselected = ReadRequest(LocalOpeningSupplierObligationProfile.READ, LocalOpeningSupplierObligationCodec.query(
                LocalOpeningSupplierObligationQueryV1(limit = 1)))
            assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED,
                assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    changes.snapshot(fixture.credentials, profile, unselected)).reason)
            val runtime = fixture.openUi(LocalOriginalClientJournalAction.REOPEN_EXISTING)
            val password = "synthetic-owner-pass-2026".toCharArray()
            try {
                val session = assertIs<SignInResult.Authenticated<BranchUiSession>>(
                    runtime.branchGateway.signIn("owner.one", password, false)).session
                val input = LocalWorkflowQuery(LocalWorkflow.PURCHASING,
                    purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.PAYABLES, includeCosts = true))
                val directoryRead = session.workflows.read(input)
                val directory = assertIs<LocalReadResult.Available>(directoryRead, "Cohost directory: $directoryRead").page
                assertEquals(obligations.map { LocalRecordReference(LocalRecordKind.OPENING_SUPPLIER_OBLIGATION, it.obligationId) },
                    directory.records.map { it.reference })
                assertTrue(directory.forms.isEmpty())
                val detailRead = session.workflows.read(input.copy(reference = directory.records.first().reference))
                val detail = assertIs<LocalReadResult.Available>(detailRead, "Cohost detail: $detailRead").page
                assertEquals(directory.records.first().reference, detail.records.single().reference)
                assertTrue(detail.forms.isEmpty())
                val noCosts = input.copy(purchasing = LocalPurchasingUiQuery(LocalPurchasingSection.PAYABLES, includeCosts = false))
                assertTrue(assertIs<LocalReadResult.Available>(session.workflows.read(noCosts)).page.records.isEmpty())
                assertEquals(LocalSessionEndResult.REVOKED, session.logout())
            } finally {
                password.fill('\u0000')
                runtime.close()
            }

            for ((request, original) in requests.zip(originals)) {
                val identity = OperationIdentity(fixture.scope.branchId, request.operationId, fixture.actor, 1,
                    semanticDigest(fixture.scope, fixture.actor, request.command, request.payload).value)
                val result = assertIs<LookupReply.Found>(fixture.endpoint.lookup(fixture.credentials, identity)).result
                assertEquals(original.sequence, result.sequence)
                assertEquals(original.result, result.result)
                assertTrue(result.replayed)
                assertEquals(setOf(1L), fixture.operationCounts(request.operationId).values.toSet())
            }
            replacePolicy(policy().grants.filterNot { it.permission.action == SecurityAction.INVENTORY_COST_READ })
            val denied = assertIs<ReadReply.Unavailable>(fixture.read(LocalPayablesDirectoryV2.read(LocalPayablesQueryV2())))
            assertEquals(ReadFailure.AUTHORIZATION_DENIED, denied.reason)
            assertEquals(LocalMasterChangesFailureV1.AUTHORIZATION_DENIED,
                assertIs<LocalMasterChangesReplyV1.Unavailable>(
                    changes.snapshot(fixture.credentials, profile, combined)).reason)
            println("POS_142_PAYABLE_OPENINGS originals=2 invoices=0 snapshots=3 first_minor=75000 continued_minor=25000 cost_scope_denied=2")
        } finally {
            withContext(NonCancellable) { fixture.close() }
        }
    }
}
