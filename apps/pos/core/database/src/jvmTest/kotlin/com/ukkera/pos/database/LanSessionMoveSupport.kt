package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import com.ukkera.pos.app.*
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant
import java.nio.file.Files
import java.nio.file.Path
import kotlin.time.Clock

/** Exercise the normal UI gateway on two separately paired devices using the same employee. */
internal object LanSessionMoveSupport {
    const val PROPERTY = "ukkera.lan.sessionMoveSupporting"
    const val MAPPING_VERSION = "lan-session-move-supporting-v1.0.1"
    private const val LOGIN = "cashier.a"
    private val query = LocalWorkflowQuery(LocalWorkflow.CASH)

    fun enabled(): Boolean = java.lang.Boolean.getBoolean(PROPERTY)

    suspend fun master(exchange: LanFixtureExchange) {
        exchange.putText("session-move.begin", "shared-drawer-observed")
        exchange.await("session-move.source-verified")
        exchange.await("session-move.destination-verified")
    }

    suspend fun client(role: String, exchange: LanFixtureExchange, gateway: BranchUiGateway,
        session: BranchUiSession, password: () -> CharArray) {
        exchange.await("session-move.begin")
        val actor = DomainId(exchange.awaitText("client1.actor"))
        val drawer = DomainId(exchange.awaitText("master.new-drawer"))
        suspend fun signIn(move: Boolean) = gateway.signIn(LOGIN, password(), move)
        suspend fun requireConsent() {
            val refused = signIn(false)
            check(refused == SignInResult.Rejected(SignInFailure.DEVICE_MOVE_REQUIRED)) {
                "The other device's active session must require explicit consent: ${(refused as? SignInResult.Rejected)?.reason}"
            }
        }
        suspend fun moveHere(): BranchUiSession {
            val moved = signIn(true)
            check(moved is SignInResult.Authenticated) {
                "Explicit move could not complete: ${(moved as? SignInResult.Rejected)?.reason}"
            }
            check(moved.session.display.actorId == actor && moved.session.current() is LocalSessionCheckResult.Current)
            return moved.session
        }

        if (role == "client1") {
            val cash = DomainId.random()
            val opening = intent(LocalAction.CASH_OPEN, cash, listOf(
                input(LocalField.DRAWER_ID, LocalScalarValue.Reference(LocalRecordReference(LocalRecordKind.DRAWER, drawer, Revision(0)))),
                input(LocalField.EXPECTED_CUSTODIAN_REVISION, LocalScalarValue.Integer(0)),
                input(LocalField.BUSINESS_DATE, LocalScalarValue.Date("2026-11-20")),
                input(LocalField.OPENING_FLOAT, LocalScalarValue.Decimal("1000")),
            ))
            check(session.workflows.stage(opening) is LocalStageResult.Staged)
            val opened = session.workflows.submit(opening.operationId)
            check(opened is LocalOperationResult.Recorded && opened.decision == LocalRecordedDecision.APPLIED)
            check(session.workflows.acknowledgeRecorded(opening.operationId) is LocalAcknowledgementResult.Acknowledged)
            val pending = intent(LocalAction.CASH_NON_SALE, cash, listOf(
                input(LocalField.EXPECTED_REVISION, LocalScalarValue.Integer(0)),
                input(LocalField.MODE, LocalScalarValue.Choice("NON_SALE_PAY_IN")),
                input(LocalField.AMOUNT, LocalScalarValue.Decimal("114")),
                input(LocalField.REASON, LocalScalarValue.Text("Synthetic staged pay-in")),
            ))
            val staged = session.workflows.stage(pending)
            check(staged is LocalStageResult.Staged && staged.operation.phase == LocalPendingPhase.STAGED)
            requireCash(session, cash, drawer)
            exchange.putText("session-move.cash", cash.value)
            exchange.putText("session-move.opening", opening.operationId.value)
            exchange.putText("session-move.pending", pending.operationId.value)
            exchange.await("session-move.consent-required")
            check(session.current() is LocalSessionCheckResult.Current)
            requireCash(session, cash, drawer)
            exchange.putText("session-move.original-current", "original-survived-unconfirmed-move")
            exchange.await("session-move.destination-current")
            requireRetired(session, pending.operationId)
            // The stale read can enter one owned refresh. Current denial does not
            // establish the outcome of that refresh, so the Client retains its marker.
            check(gateway.cleanupStatus().authenticationUnresolved)
            check(signIn(false) == SignInResult.Rejected(SignInFailure.AUTHENTICATION_UNRESOLVED))
            val restored = moveHere()
            requireCash(restored, cash, drawer)
            val available = restored.workflows.pending()
            check(available is LocalPendingResult.Available && available.operations.any {
                it.operationId == staged.operation.operationId && it.action == staged.operation.action &&
                    it.phase == staged.operation.phase && it.summary == staged.operation.summary
            }) { "The original staged request must survive moving away and back" }
            exchange.putText("session-move.source-restored", "same-staged-request-and-counted-drawer")
            exchange.await("session-move.destination-verified")
            check(restored.logout() == LocalSessionEndResult.REVOKED)
            exchange.putText("session-move.source-verified", "fresh-current-source-and-retired-destination")
        } else {
            val cash = DomainId(exchange.awaitText("session-move.cash"))
            check(session.logout() == LocalSessionEndResult.REVOKED)
            requireConsent()
            exchange.putText("session-move.consent-required", "ordinary-sign-in-refused")
            exchange.await("session-move.original-current")
            val moved = moveHere()
            requireCash(moved, cash, drawer)
            val pending = OperationId(exchange.awaitText("session-move.pending"))
            val queue = moved.workflows.pending()
            check(queue is LocalPendingResult.Available && queue.operations.none { it.operationId == pending })
            exchange.putText("session-move.destination-current", "same-counted-drawer-fresh-actor-session")
            exchange.await("session-move.source-restored")
            requireRetired(moved)
            exchange.putText("session-move.destination-verified", "retired-after-explicit-return")
        }
        exchange.await("clients.release")
    }

    private suspend fun requireRetired(session: BranchUiSession, pending: OperationId? = null) {
        val read = session.workflows.read(query)
        check(read is LocalReadResult.Unavailable &&
            read.problem in setOf(LocalServiceProblem.SESSION_ENDED, LocalServiceProblem.DENIED))
        val checked = session.current()
        check(checked is LocalSessionCheckResult.Unavailable && checked.problem == LocalServiceProblem.SESSION_ENDED &&
            !session.isCurrent())
        if (pending != null) {
            val denied = session.workflows.submit(pending)
            check(denied is LocalOperationResult.Unresolved && denied.operationId == pending &&
                denied.problem == LocalServiceProblem.SESSION_ENDED)
        }
    }

    private suspend fun requireCash(session: BranchUiSession, cash: DomainId, drawer: DomainId) {
        val read = session.workflows.read(query)
        check(read is LocalReadResult.Available)
        val row = read.page.records.single { it.reference.kind == LocalRecordKind.CASH_SESSION }
        check(row.reference.id == cash && row.reference.revision == Revision(0) &&
            row.status?.english == "OPEN" && row.values.any { it.value.english == drawer.value } &&
            row.values.any { it.label.english == "Expected cash" && it.value.english == "1000.00 EGP" })
    }

    private fun input(field: LocalField, value: LocalScalarValue) = LocalScalarInput(field, value)

    private fun intent(action: LocalAction, cash: DomainId, fields: List<LocalScalarInput>) =
        LocalCommandIntent(OperationId.random(), action, 1, null, fields + listOf(
            input(LocalField.SESSION_ID, LocalScalarValue.Identifier(cash)),
            input(LocalField.SOURCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            input(LocalField.EVIDENCE_ID, LocalScalarValue.Identifier(DomainId.random())),
            input(LocalField.OCCURRED_AT, LocalScalarValue.Text(UtcInstant(Clock.System.now()).canonicalString())),
        ))

    fun verify(exchange: LanFixtureExchange, masterRoot: Path) {
        for (marker in listOf("consent-required", "original-current", "destination-current", "source-restored",
            "destination-verified", "source-verified")) {
            check(exchange.read("session-move.$marker") != null) { "Missing session move observation $marker" }
        }
        val opening = checkNotNull(exchange.read("session-move.opening")).decodeToString()
        val pending = checkNotNull(exchange.read("session-move.pending")).decodeToString()
        val database = Files.walk(masterRoot).use { files ->
            files.filter { it.fileName.toString() == "master.db" }.toList().single().toRealPath()
        }
        check(database.startsWith(masterRoot.toRealPath()))
        BundledSQLiteDriver().open(database.toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
            for (table in listOf("operation_result", "journal_envelope", "audit_event", "outbox_intent")) {
                raw.prepare("SELECT COUNT(*) FROM $table WHERE operationId=?").use { query ->
                    query.bindText(1, opening)
                    check(query.step() && query.getLong(0) == 1L && !query.step())
                }
                raw.prepare("SELECT COUNT(*) FROM $table WHERE operationId=?").use { query ->
                    query.bindText(1, pending)
                    check(query.step() && query.getLong(0) == 0L && !query.step())
                }
            }
        }
        exchange.putText("session-move.verified", "one-counted-opening-and-original-pending-retained-without-master-effect")
    }
}
