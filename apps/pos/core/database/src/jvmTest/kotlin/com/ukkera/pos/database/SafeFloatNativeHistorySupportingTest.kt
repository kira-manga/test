package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import com.ukkera.pos.catalog.store.LocalBranchCommerceRegistry
import com.ukkera.pos.catalog.store.NativeCompanyPublicationSignatureVerifier
import com.ukkera.pos.sales.CashSessionStatus
import com.ukkera.pos.sales.SalesRule
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.Path
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import kotlin.test.*

/** Self-authored, NOT independent. SFH v1.0.0: real provisioning/head approvals, two
 * employee accounts, current native authority, Room/native history and existing-only reopen.
 * Linux persistent SOFTWARE OS custody; not TCP, installed OS keys or full #218 campaign. */
class SafeFloatNativeHistorySupportingTest {
    @Test fun sfh01And02ExactIssueReceiveRecallOriginalsSurviveNativeReopen(): Unit = runBlocking {
        exercise(includeRefusals = false)
    }

    @Test fun sfh03ExactFirstRefusalsHaveNoMoneyEffectAndKeepTheirColdOriginals(): Unit = runBlocking {
        exercise(includeRefusals = true)
    }

    @Test fun countedReceiptOriginalRejectsSecondAcknowledgementAndReopens(): Unit = runBlocking {
        exercise(includeRefusals = false, verifyCountedReceipt = true)
    }

    @Test fun sfh05DamagedAmountsCustodyEvidenceClaimsResultsAndSourcesCannotGainColdAdmission(): Unit = runBlocking {
        for (fault in listOf("float-amount", "safe-custodian", "receipt-actor", "recall-actor",
            "claim-destination", "literal-result", "missing-source")) {
            exercise(includeRefusals = false, damage = fault)
        }
    }

    private suspend fun exercise(includeRefusals: Boolean, damage: String? = null, verifyCountedReceipt: Boolean = false) {
        val root = Files.createTempDirectory(Path.of("/var/tmp"), "pos-safe-float-history-")
        println("SFH native SOFTWARE originals retained at $root")
        val master = LanGenuineProcessEndpoint.LanGenuineMaster(root)
        var cold: AndroidSelfOwnedMasterService? = null
        val cashier = DomainId.random()
        val drawer = DomainId.random(); val safe = DomainId.random(); val session = DomainId.random()
        val originals = mutableListOf<Pair<OperationIdentityOwner, MutationReply.Recorded>>()
        fun amount(minor: Long) = Money(Currency.EGP, minor)
        fun evidence() = LocalCashEvidenceV1(DomainId.random(), UtcInstant.parseCanonical("2026-11-18T00:00:00Z"))
        fun cashRequest(body: LocalCashRequestV1) =
            MutationRequest(OperationId.random(), LocalSalesStoreProfile.CASH_COMMAND, LocalCashCommandCodec.encode(body))
        suspend fun cash(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials, body: LocalCashRequestV1) =
            assertIs<MutationReply.Recorded>(endpoint.execute(credentials, cashRequest(body))).also { assertTrue(it.committed, it.code) }
        fun retainOriginal(request: MutationRequest, reply: MutationReply.Recorded) {
            val actor = reply.originalActorId
            val scope = master.coordinates.scope
            originals += OperationIdentityOwner(actor, com.ukkera.pos.recovery.OperationIdentity(
                scope.branchId, reply.operationId, actor, 1,
                semanticDigest(scope, actor, request.command, request.payload).value)) to reply
        }
        suspend fun record(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials,
            body: LocalSafeFloatRequestV1): MutationReply.Recorded {
            val request = MutationRequest(OperationId.random(), LocalSafeFloatCodec.COMMAND, LocalSafeFloatCodec.encode(body))
            val reply = assertIs<MutationReply.Recorded>(endpoint.execute(credentials, request))
            retainOriginal(request, reply)
            return reply
        }
        suspend fun float(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials,
            body: LocalSafeFloatRequestV1): LocalSafeFloatResultV1.Recorded {
            val reply = record(endpoint, credentials, body)
            assertTrue(reply.committed, reply.code)
            return assertIs<LocalSafeFloatResultV1.Recorded>(LocalSafeFloatCodec.result(reply.result))
        }
        suspend fun refused(endpoint: LocalMasterClient, credentials: LocalGatewayCredentials,
            body: LocalSafeFloatRequestV1, reason: LocalSafeFloatRefusalV1) {
            val reply = record(endpoint, credentials, body)
            assertFalse(reply.committed)
            assertEquals("cash.safe.float.refused", reply.code)
            assertEquals(reason, assertIs<LocalSafeFloatResultV1.Refused>(LocalSafeFloatCodec.result(reply.result)).reason)
        }
        try {
            master.installAndOpen(setOf(SecurityAction.CASH_TRANSFER, SecurityAction.CASH_RECEIVE))
            master.observeAndAcknowledgeSavedSetup(LanFixtureExchange(root.resolve("setup-observations")))
            val owner = master.coordinates.firstActorId
            val original = assertNotNull(master.service.originalLocalClient())
            val cashierActions = setOf(SecurityAction.CASH_OPEN,
                SecurityAction.CASH_READ, SecurityAction.CASH_TRANSFER, SecurityAction.CASH_RECEIVE,
                SecurityAction.OPERATION_RESULT_RECOVERY)
            val definition = master.account(cashier, "float.cashier",
                if (verifyCountedReceipt) cashierActions + SecurityAction.CASH_CLOSE else cashierActions,
                setOf(master.coordinates.deviceId))
            val request = DomainId.random()
            val prepared = original.prepareEmployeeEnrollment(request, definition, true).value("cashier preparation")
            val approved = original.approveEmployeeEnrollment(prepared, "head.one", "synthetic-head-pass-2026".toCharArray())
                .value("cashier head approval")
            assertIs<LocalCredentialAdministrationResult.Applied>(approved.provisionAccount(request, definition,
                "synthetic-float-cashier-pass".toCharArray()))
            master.withOwner { endpoint, ownerCredentials ->
                cash(endpoint, ownerCredentials, LocalCashRequestV1.ConfigureCustodian(owner))
                cash(endpoint, ownerCredentials, LocalCashRequestV1.ConfigureCustodian(cashier))
                cash(endpoint, ownerCredentials, LocalCashRequestV1.ConfigureDrawer(drawer, "Synthetic float drawer", Currency.EGP))
                cash(endpoint, ownerCredentials, LocalCashRequestV1.ConfigureSafe(safe, owner, "Synthetic float safe", Currency.EGP))
                val connection = assertNotNull(master.service.localConnectionId)
                val signed = assertIs<LocalAuthenticationResult.Authenticated>(endpoint.signIn(connection,
                    LocalLoginIdentifier("float.cashier"), "synthetic-float-cashier-pass".toCharArray()))
                val employee = LocalGatewayCredentials(connection, signed.tokens.access)
                try {
                    cash(endpoint, employee, LocalCashRequestV1.Open(session, drawer, Revision(0), Revision(0),
                        BusinessDate(LocalDate(2026, 11, 18)), DomainId.random(), amount(100000), evidence()))
                    val transfer = DomainId.random()
                    cash(endpoint, employee, LocalCashRequestV1.DropToSafe(session, Revision(0), transfer, safe,
                        Revision(0), amount(50000), evidence()))
                    cash(endpoint, ownerCredentials, LocalCashRequestV1.ReceiveSafe(transfer, Revision(0), Revision(1),
                        Revision(0), evidence()))
                    val first = DomainId.random()
                    assertEquals(LocalSafeFloatStatusV1.AWAITING_RECEIPT, float(endpoint, ownerCredentials,
                        LocalSafeFloatRequestV1.Issue(safe, Revision(1), Revision(0), session, first, amount(20000), evidence())).float.status)
                    if (includeRefusals) {
                        refused(endpoint, employee, LocalSafeFloatRequestV1.Receive(first, Revision(0), Revision(2),
                            amount(19999), evidence()), LocalSafeFloatRefusalV1.COUNT_MISMATCH)
                        refused(endpoint, ownerCredentials, LocalSafeFloatRequestV1.Issue(safe, Revision(1), Revision(0),
                            session, DomainId.random(), amount(100), evidence()), LocalSafeFloatRefusalV1.STALE)
                        refused(endpoint, ownerCredentials, LocalSafeFloatRequestV1.Issue(safe, Revision(1), Revision(1),
                            session, first, amount(100), evidence()), LocalSafeFloatRefusalV1.DUPLICATE)
                        refused(endpoint, ownerCredentials, LocalSafeFloatRequestV1.Issue(safe, Revision(1), Revision(1),
                            session, DomainId.random(), amount(30001), evidence()), LocalSafeFloatRefusalV1.INSUFFICIENT_SAFE_CASH)
                        val foreign = endpoint.execute(employee, MutationRequest(OperationId.random(), LocalSafeFloatCodec.COMMAND,
                            LocalSafeFloatCodec.encode(LocalSafeFloatRequestV1.Issue(safe, Revision(1), Revision(1),
                                session, DomainId.random(), amount(100), evidence()))))
                        assertEquals(DeferredReason.AUTHORIZATION_DENIED, assertIs<MutationReply.Deferred>(foreign).reason)
                        val before = assertIs<LocalCashReadResultV1.Session>(LocalCashReadCodec.decode(assertIs<ReadReply.Data>(
                            endpoint.read(employee, LocalCashReadCodec.request(LocalCashQueryV1.Session(session)))).payload)).session
                        assertEquals(amount(50000), before.expectedCash)
                        assertEquals(Revision(2), before.revision)
                        assertEquals(amount(0), before.payIns)
                    }
                    val received = float(endpoint, employee, LocalSafeFloatRequestV1.Receive(first, Revision(0),
                        Revision(2), amount(20000), evidence()))
                    assertEquals(LocalSafeFloatStatusV1.RECEIVED, received.float.status)
                    assertEquals(Revision(3), received.sessionRevision)
                    val second = DomainId.random()
                    float(endpoint, ownerCredentials, LocalSafeFloatRequestV1.Issue(safe, Revision(1), Revision(1),
                        session, second, amount(10000), evidence()))
                    val recalled = float(endpoint, ownerCredentials, LocalSafeFloatRequestV1.Recall(second, Revision(0),
                        Revision(2), evidence(), "Synthetic unreceived float returned"))
                    assertEquals(LocalSafeFloatStatusV1.RECALLED, recalled.float.status)
                    val page = LocalSafeFloatCodec.page(assertIs<ReadReply.Data>(endpoint.read(ownerCredentials,
                        LocalSafeFloatCodec.request(LocalSafeFloatQueryV1.Safe(safe)))).payload)
                    val safePage = assertIs<LocalSafeFloatPageV1.Safe>(page)
                    assertEquals(amount(30000), safePage.available)
                    assertEquals(amount(30000), safePage.issued)
                    assertEquals(amount(10000), safePage.recalled)
                    assertTrue(safePage.awaiting.isEmpty())
                    val cashPage = LocalCashReadCodec.decode(assertIs<ReadReply.Data>(endpoint.read(employee,
                        LocalCashReadCodec.request(LocalCashQueryV1.Session(session)))).payload)
                    assertEquals(amount(70000), assertIs<LocalCashReadResultV1.Session>(cashPage).session.expectedCash)
                    if (verifyCountedReceipt) {
                        suspend fun readCash(credentials: LocalGatewayCredentials, query: LocalCashQueryV1) =
                            LocalCashReadCodec.decode(assertIs<ReadReply.Data>(
                                endpoint.read(credentials, LocalCashReadCodec.request(query))).payload)
                        suspend fun drawerState() = assertIs<LocalCashReadResultV1.OwnCash>(
                            readCash(employee, LocalCashQueryV1.OwnCash))
                        suspend fun safeState() = assertIs<LocalCashReadResultV1.Safe>(
                            readCash(ownerCredentials, LocalCashQueryV1.Safe(safe)))
                        suspend fun sessionState() = assertIs<LocalCashReadResultV1.Session>(
                            readCash(employee, LocalCashQueryV1.Session(session))).session
                        val closeTransferId = DomainId.random()
                        suspend fun closeTransfer() = assertIs<LocalCashReadResultV1.Transfer>(
                            readCash(ownerCredentials, LocalCashQueryV1.Transfer(closeTransferId)))
                        val initial = drawerState()
                        val counted = amount(70_000)
                        val retained = amount(20_000)
                        val countEvidence = evidence()
                        cash(endpoint, employee, LocalCashRequestV1.BeginClosing(session,
                            assertNotNull(initial.session).revision, initial.workRevision))
                        cash(endpoint, employee, LocalCashRequestV1.RecordClosingCount(session,
                            sessionState().revision, null, counted, countEvidence))
                        val beforeReceipt = safeState()
                        cash(endpoint, employee, LocalCashRequestV1.DeliverCountedClose(session,
                            sessionState().revision, countEvidence.evidenceId, counted, retained,
                            closeTransferId, safe, beforeReceipt.revision, evidence()))
                        val pending = closeTransfer()
                        assertTrue(pending.closingDisposition)
                        assertEquals(amount(50_000), pending.amount)
                        assertNull(pending.receivedAt)
                        val receipt = LocalCashRequestV1.ReceiveSafe(closeTransferId, pending.revision,
                            pending.senderSessionRevision, pending.receivingCustodyRevision, evidence())
                        val original = cashRequest(receipt)
                        val acknowledgement = assertIs<MutationReply.Recorded>(endpoint.execute(ownerCredentials, original))
                        assertTrue(acknowledgement.committed, acknowledgement.code)
                        retainOriginal(original, acknowledgement)
                        val received = closeTransfer()
                        assertNotNull(received.receivedAt)
                        assertEquals(beforeReceipt.received + pending.amount, safeState().received)
                        cash(endpoint, employee, LocalCashRequestV1.SubmitCountedClose(session, sessionState().revision,
                            countEvidence.evidenceId, counted, retained, received.revision))
                        val submitted = sessionState()
                        assertEquals(CashSessionStatus.SUBMITTED_CLOSED.name, submitted.status)
                        assertEquals(counted, submitted.counted)
                        assertEquals(retained, submitted.retainedFloat)
                        val settledTransfer = closeTransfer()
                        val settledSafe = safeState()
                        val duplicate = cashRequest(receipt.copy(expectedTransferRevision = settledTransfer.revision,
                            expectedSessionRevision = settledTransfer.senderSessionRevision,
                            expectedSafeRevision = settledTransfer.receivingCustodyRevision, evidence = evidence()))
                        val refused = assertIs<MutationReply.Recorded>(endpoint.execute(ownerCredentials, duplicate))
                        assertFalse(refused.committed)
                        assertEquals(LocalSalesResultV1.Rejected(SalesRule.DUPLICATE_SOURCE_ALLOCATION),
                            LocalSalesResultCodec.decode(refused.result))
                        retainOriginal(duplicate, refused)
                        val replay = assertIs<MutationReply.Recorded>(endpoint.execute(ownerCredentials, original))
                        assertTrue(replay.committed && replay.replayed)
                        assertEquals(acknowledgement.operationId, replay.operationId)
                        assertEquals(acknowledgement.result, replay.result)
                        assertEquals(acknowledgement.recordedAt, replay.recordedAt)
                        assertEquals(submitted, sessionState())
                        assertEquals(settledTransfer, closeTransfer())
                        assertEquals(settledSafe, safeState())
                    }
                } finally {
                    try { assertEquals(LocalSignOutResult.Revoked, endpoint.logout(employee)) }
                    finally { signed.tokens.destroy() }
                }
            }
            master.close()
            if (damage != null) damageClosedSql(root, master.coordinates.scope, damage)
            val nativeOpen = DesktopSelfOwnedInstallationOwner.open(master.os, SelfOwnedNativeProfileV1.LIVE)
            if (damage != null && nativeOpen is SelfOwnedNativeOpenResult.Unresolved) {
                assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, nativeOpen.reason)
                println("SFH damage refused before service: $damage")
                return
            }
            val reopened = assertIs<SelfOwnedNativeOpenResult.Opened>(nativeOpen)
            val publications = reopened.context.readOriginalBusinessPublications().value("existing publications")
            val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
                UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity,
                UnavailableSalesPhysicalRecordingCapacityV2, nativePublications = publications)
            // Observation only: the actual core-created command and unchanged registry run.
            // No exception message, payload, credential or identity is printed.
            val delegate = registry.historyProducer
            val observed = object : RuntimeHistoryBusinessProducer by delegate {
                override suspend fun join(command: RuntimeHistoricalCommand): Boolean = try {
                    if (command.command == LocalSafeFloatCodec.COMMAND)
                        println("SFH producer entered: ${LocalSafeFloatCodec.decode(command.normalized)::class.simpleName}")
                    delegate.join(command).also {
                        if (!it) println("SFH producer held: ${command.command.name}/v${command.command.version}")
                    }
                } catch (failure: Throwable) {
                    val frames = failure.stackTrace.filter { it.className.startsWith("com.ukkera.pos.") }
                        .take(6).joinToString(" <- ") { "${it.className}.${it.methodName}:${it.lineNumber}" }
                    System.err.println("SFH producer refused: ${failure::class.simpleName}; $frames")
                    throw failure
                }
            }
            val opened = master.factory.fromOriginalContext(
                reopened.context, registry.commands, registry.reads, UnavailablePhysicalRecordingExecutionGate,
                registry.nativeOriginalImports, registry.stockProjection, observed)
            if (damage != null) {
                when (opened) {
                    is AndroidSelfOwnedMasterOpenResult.Unresolved ->
                        assertEquals(SelfOwnedInstallationFailureV1.STATE_UNCERTAIN, opened.reason)
                    is AndroidSelfOwnedMasterOpenResult.Opened -> {
                        cold = opened.service
                        assertEquals(LocalMasterLifecycleMode.UNRESOLVED, opened.service.mode.value)
                        assertNull(opened.service.client)
                    }
                }
                println("SFH damage refused operational admission: $damage")
                return
            }
            val composed = assertIs<AndroidSelfOwnedMasterOpenResult.Opened>(opened)
            cold = composed.service
            assertEquals(LocalMasterLifecycleMode.OPERATIONAL, composed.service.mode.value,
                "Exact safe-float native history must join before operational admission")
            val endpoint = assertNotNull(composed.service.client)
            for ((actor, login, password) in listOf(Triple(owner, "owner.one", "synthetic-owner-pass-2026"),
                Triple(cashier, "float.cashier", "synthetic-float-cashier-pass"))) {
                val connection = assertNotNull(composed.service.localConnectionId)
                val signed = assertIs<LocalAuthenticationResult.Authenticated>(endpoint.signIn(connection,
                    LocalLoginIdentifier(login), password.toCharArray()))
                val credentials = LocalGatewayCredentials(connection, signed.tokens.access)
                try {
                    for ((identity, expected) in originals.filter { it.first.actor == actor }) {
                        val found = assertIs<LookupReply.Found>(endpoint.lookup(credentials, identity.identity)).result
                        assertEquals(expected.operationId, found.operationId)
                        assertEquals(expected.originalActorId, found.originalActorId)
                        assertEquals(expected.code, found.code)
                        assertEquals(expected.result, found.result)
                        assertEquals(expected.authorityEpoch, found.authorityEpoch)
                        assertEquals(expected.sequence, found.sequence)
                        assertEquals(expected.recordedAt, found.recordedAt)
                        assertEquals(expected.committed, found.committed)
                        assertTrue(found.replayed)
                    }
                } finally {
                    try { assertEquals(LocalSignOutResult.Revoked, endpoint.logout(credentials)) }
                    finally { signed.tokens.destroy() }
                }
            }
        } finally {
            withContext(NonCancellable) {
                try { cold?.let { assertTrue(it.quiesceAndClose()) } }
                finally { master.close() }
            }
        }
    }

    /** Negative-only external SQL damage after confirmed native close. The genuine
     * history/head/intent bytes are never changed. All exact SQL guards are restored.
     * These controls prove refusal of admission, not isolation of a business-only check. */
    private fun damageClosedSql(root: Path, scope: BranchScope, fault: String) {
        val paths = Files.walk(root).use { files -> files.filter { it.fileName.toString() == "master.db" }.toList() }
        val path = paths.single().toRealPath()
        assertTrue(path.startsWith(root.toRealPath()))
        val native = path.parent.parent
        val protected = listOf("native-history.v2", "native-history-origin.v2", "native-state.v2", "native-intent.v2")
            .associateWith { sha256(Files.readAllBytes(native.resolve(it))) }
        BundledSQLiteDriver().open(path.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                data class FloatRow(val id: String, val body: JsonObject) {
                    val view: JsonObject get() = body.getValue("view").jsonObject
                }
                val floats = raw.prepare("SELECT id,payload FROM aggregate_state WHERE scope=? AND kind=? ORDER BY id").use {
                    it.bindText(1, scope.storageKey()); it.bindText(2, LocalSafeFloatCodec.FLOAT_KIND)
                    buildList {
                        while (it.step()) {
                            val decodedPayload = StorageBlobCompressionV1.decode(it.getBlob(1), 4 * 1024 * 1024)
                            add(FloatRow(it.getText(0), Json.parseToJsonElement(decodedPayload.decodeToString()).jsonObject))
                        }
                    }
                }
                assertEquals(2, floats.size)
                val received = floats.single { it.view.getValue("status").jsonPrimitive.content == "RECEIVED" }
                val recalled = floats.single { it.view.getValue("status").jsonPrimitive.content == "RECALLED" }
                val table = when (fault) {
                    "claim-destination" -> "unique_claim"
                    "literal-result" -> "operation_result"
                    else -> "aggregate_state"
                }
                fun guards() = raw.prepare("SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name=? ORDER BY name").use {
                    it.bindText(1, table); buildList { while (it.step()) add(it.getText(0) to it.getText(1)) }
                }
                fun quoted(name: String) = "`" + name.replace("`", "``") + "`"
                val before = guards(); assertTrue(before.isNotEmpty())
                for ((name, _) in before) raw.prepare("DROP TRIGGER ${quoted(name)}").use { it.step() }
                fun updateFloat(row: FloatRow, view: JsonObject) {
                    assertNotEquals(row.view, view)
                    val bytes = JsonObject(row.body + ("view" to view)).toString().encodeToByteArray()
                    raw.prepare("UPDATE aggregate_state SET payload=?,payloadHash=? WHERE scope=? AND kind=? AND id=?").use {
                        it.bindBlob(1, bytes); it.bindText(2, sha256(bytes).value); it.bindText(3, scope.storageKey())
                        it.bindText(4, LocalSafeFloatCodec.FLOAT_KIND); it.bindText(5, row.id); it.step()
                    }
                }
                when (fault) {
                    "float-amount" -> {
                        val amount = received.view.getValue("amount").jsonObject
                        assertEquals("20000", amount.getValue("minor").jsonPrimitive.content)
                        updateFloat(received, JsonObject(received.view + ("amount" to JsonObject(amount + ("minor" to JsonPrimitive("19999"))))))
                    }
                    "safe-custodian" -> updateFloat(received, JsonObject(received.view +
                        ("safeCustodianId" to received.view.getValue("receivingCustodianId"))))
                    "receipt-actor", "recall-actor" -> {
                        val row = if (fault == "receipt-actor") received else recalled
                        val field = if (fault == "receipt-actor") "receipt" else "recall"
                        val wrongActor = if (fault == "receipt-actor") "safeCustodianId" else "receivingCustodianId"
                        val evidence = row.view.getValue(field).jsonObject
                        updateFloat(row, JsonObject(row.view + (field to JsonObject(evidence + ("actorId" to row.view.getValue(wrongActor))))))
                    }
                    "claim-destination" -> {
                        val claim = LocalSalesStoreProfile.unique("safe_float", DomainId(received.id))
                        raw.prepare("UPDATE unique_claim SET ownerId=? WHERE scope=? AND namespace=? AND `key`=? AND ownerId=?").use {
                            it.bindText(1, received.view.getValue("sessionId").jsonPrimitive.content)
                            it.bindText(2, scope.storageKey()); it.bindText(3, claim.namespace); it.bindText(4, claim.key)
                            it.bindText(5, received.view.getValue("safeId").jsonPrimitive.content); it.step()
                        }
                    }
                    "literal-result" -> {
                        val original = raw.prepare("SELECT operationId,result FROM operation_result WHERE scope=? AND command=? ORDER BY sequence LIMIT 1").use {
                            it.bindText(1, scope.storageKey()); it.bindText(2, LocalSafeFloatCodec.COMMAND.name)
                            assertTrue(it.step()); it.getText(0) to Json.parseToJsonElement(it.getBlob(1).decodeToString()).jsonObject
                        }
                        val float = original.second.getValue("float").jsonObject
                        val amount = float.getValue("amount").jsonObject
                        assertEquals("20000", amount.getValue("minor").jsonPrimitive.content)
                        val wrong = JsonObject(original.second + ("float" to JsonObject(float +
                            ("amount" to JsonObject(amount + ("minor" to JsonPrimitive("19999"))))))).toString().encodeToByteArray()
                        raw.prepare("UPDATE operation_result SET result=?,resultHash=? WHERE scope=? AND operationId=?").use {
                            it.bindBlob(1, wrong); it.bindText(2, sha256(wrong).value); it.bindText(3, scope.storageKey())
                            it.bindText(4, original.first); it.step()
                        }
                    }
                    "missing-source" -> raw.prepare("DELETE FROM aggregate_state WHERE scope=? AND kind=? AND id=?").use {
                        it.bindText(1, scope.storageKey()); it.bindText(2, LocalSalesStoreProfile.SAFE_KIND)
                        it.bindText(3, received.view.getValue("safeId").jsonPrimitive.content); it.step()
                    }
                    else -> error("Unknown frozen damage case")
                }
                raw.prepare("SELECT changes()").use { assertTrue(it.step()); assertEquals(1L, it.getLong(0)); assertFalse(it.step()) }
                for ((_, ddl) in before) raw.prepare(ddl).use { it.step() }
                assertEquals(before, guards())
                raw.prepare("COMMIT").use { it.step() }
            } catch (failure: Throwable) {
                raw.prepare("ROLLBACK").use { it.step() }; throw failure
            }
        }
        assertEquals(protected, protected.keys.associateWith { sha256(Files.readAllBytes(native.resolve(it))) })
    }

    private data class OperationIdentityOwner(val actor: DomainId,
        val identity: com.ukkera.pos.recovery.OperationIdentity)
    private fun <T> LocalCompanyAuthorityResult<T>.value(stage: String): T = when (this) {
        is LocalCompanyAuthorityResult.Value -> value
        is LocalCompanyAuthorityResult.Unavailable -> error("$stage unavailable: ${reason.name}")
    }
}
