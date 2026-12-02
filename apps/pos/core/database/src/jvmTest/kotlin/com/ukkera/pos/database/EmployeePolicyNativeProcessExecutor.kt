package com.ukkera.pos.database

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.driver.bundled.SQLITE_OPEN_NOFOLLOW
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READONLY
import androidx.sqlite.driver.bundled.SQLITE_OPEN_READWRITE
import com.ukkera.pos.app.*
import com.ukkera.pos.app.gateway.*
import com.ukkera.pos.catalog.store.*
import com.ukkera.pos.sales.store.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.*
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.serialization.json.*

/** Self-authored, NOT independent. EPH v1.0.0: genuine native/protected services
 * across distinct JVMs using the existing persistent SOFTWARE OS fixture. Not
 * installed OS/key protection, admitted TCP or the complete six frozen EPR cases. */
internal object EmployeePolicyNativeProcessExecutor {
    private val employee = DomainId("17700000-0000-4000-8000-000000000002")
    private const val headPassword = "synthetic-head-pass-2026"
    private const val ownerPassword = "synthetic-owner-pass-2026"
    private const val employeePassword = "synthetic-policy-employee-2026"
    private val catalog = ReadRequest(LocalConfigurationProfile.QUERY,
        LocalConfigurationCodec.query(LocalConfigurationQueryV1(LocalConfigurationProfile.SKU)))

    @JvmStatic fun main(args: Array<String>): Unit = runBlocking {
        if (args.firstOrNull() == "worker") {
            check(args.size == 4)
            worker(args[1], Path.of(args[2]), args[3])
        } else if (args.firstOrNull() == "stale-policy") {
            check(args.size == 3)
            val mapping = Path.of(args[2]).toRealPath()
            val input = Json.parseToJsonElement(Files.readString(mapping)).jsonObject
            check(input.string("mapping_version") == "employee-policy-stale-supporting-v1.0.0" &&
                input.string("status") == "FROZEN_BEFORE_FIRST_EXECUTION")
            val repository = mapping.parent.parent.parent
            for ((name, commitment) in input.getValue("original_inputs").jsonObject) {
                check(sha256(Files.readAllBytes(repository.resolve(name))).value == commitment.jsonPrimitive.content)
            }
            verifyStalePolicy(Path.of(args[1]).toRealPath())
        } else {
            check(args.isEmpty())
            for (variant in listOf("restart", "missing-event", "corrupt-policy")) execute(variant)
            println("EPH v1.0.0: all three genuine process variants verified")
        }
    }

    private suspend fun execute(variant: String) {
        val root = Files.createTempDirectory(Path.of(System.getProperty("user.home")), "pos-employee-policy-",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")))
        LanProcessNativeSupport.privateDirectory(root.resolve("master"))
        val exchange = LanFixtureExchange(root.resolve("exchange"), 300_000)
        println("EPH $variant evidence retained at $root")
        var running: Process? = null
        try {
            val seed = launch("seed", root, variant).also { running = it }
            withTimeout(300_000) {
                while (exchange.read("seed.ready") == null) {
                    check(seed.isAlive) { "EPH seed exited ${seed.exitValue()}; original logs retained at $root" }
                    delay(50)
                }
            }
            if (variant == "restart") {
                // Metadata is a private expected-result oracle. This cut proves abrupt
                // restart before parent verification, not loss of a production reply/Receipt.
                seed.destroyForcibly()
                check(seed.waitFor(30, TimeUnit.SECONDS) && seed.exitValue() == 137)
                exchange.putText("seed.killed", "137")
            } else {
                exchange.putText("seed.release", "close")
                check(seed.waitFor(60, TimeUnit.SECONDS) && seed.exitValue() == 0)
                check(exchange.read("seed.closed") != null)
                damage(root, variant, metadata(exchange))
            }
            running = null
            val phase = if (variant == "restart") "verify" else "refuse"
            val cold = launch(phase, root, variant).also { running = it }
            check(cold.waitFor(300, TimeUnit.SECONDS) && cold.exitValue() == 0) {
                "EPH $phase failed; original logs retained at $root"
            }
            check(exchange.read("$phase.verified") != null)
            running = null
            exchange.putText("executor.completed", variant)
            println("EPH $variant: verified; source/originals/keys/logs retained")
        } finally {
            running?.takeIf { it.isAlive }?.let { it.destroyForcibly(); it.waitFor(30, TimeUnit.SECONDS) }
        }
    }

    private fun launch(phase: String, root: Path, variant: String): Process {
        val java = Path.of(System.getProperty("java.home"), "bin", "java").toString()
        return ProcessBuilder(java, "-Xmx2048m", "-XX:ActiveProcessorCount=2", "-Djava.io.tmpdir=/var/tmp",
            "-cp", System.getProperty("java.class.path"), EmployeePolicyNativeProcessExecutor::class.java.name,
            "worker", phase, root.toString(), variant).redirectErrorStream(true)
            .redirectOutput(root.resolve("$phase.log").toFile()).start()
    }

    private class Held(val os: LanLinuxOriginalOs, val factory: DesktopSelfOwnedMasterServiceFactory,
        val service: AndroidSelfOwnedMasterService, val coordinates: SelfOwnedAllocationCoordinatesV1) {
        var runtime: DesktopLocalBranchRuntime? = null
        suspend fun journals(first: Boolean, enrollment: DomainId? = null) {
            val storage = DesktopClientJournalStorages.masterService(DesktopMasterClientJournalCustody.of(os, SelfOwnedNativeProfileV1.LIVE))
            runtime = checkNotNull(DesktopLocalBranchRuntime.connectOriginal(factory.owner, service,
                if (first) LocalOriginalClientJournalAction.ENROLL_FIRST_CLIENT else LocalOriginalClientJournalAction.REOPEN_EXISTING,
                storage)) { "Actual original journal owner unavailable" }
            if (enrollment != null) check(checkNotNull(runtime).acquireEmployeeIntentJournal(enrollment,
                NativeEmployeeClientJournalAction.REOPEN_EXISTING))
        }
        suspend fun close() {
            runtime?.close(); runtime = null
            check(service.quiesceAndClose()) { "Actual native owner did not confirm close" }
        }
    }

    private suspend fun worker(phase: String, root: Path, variant: String) = withTimeout(600_000) {
        val exchange = LanFixtureExchange(root.resolve("exchange"), 300_000)
        if (phase == "seed") {
            val master = LanGenuineProcessEndpoint.LanGenuineMaster(root.resolve("master"))
            master.installAndOpen()
            val held = Held(master.os, master.factory, master.service, master.coordinates)
            try {
                seed(root, exchange, master, held)
                exchange.putText("seed.ready", "actual-enrollment-two-activations-durable;executor-acceptance-pending")
                exchange.await("seed.release")
            } finally { held.close() }
            exchange.putText("seed.closed", "confirmed")
        } else {
            check(phase == "verify" || phase == "refuse")
            val held = existing(root.resolve("master"), phase == "refuse")
            if (phase == "refuse") {
                check(held == null)
                exchange.putText("refuse.verified", "exact-uncertain-refusal-or-held-no-client;no-enrollment")
            } else {
                val current = checkNotNull(held)
                try { verify(root, exchange, current) } finally { current.close() }
                exchange.putText("verify.verified", "fresh-jvm-originals-policy-current-journal-reopen-no-duplicate;confirmed-close")
            }
        }
        check(variant in setOf("restart", "missing-event", "corrupt-policy"))
    }

    private suspend fun existing(root: Path, refused: Boolean): Held? {
        // Check actual retained custody before constructing the existing fixture owner.
        // No missing key/identity directory is replaced by enrollment.
        for (name in listOf("native-data", "software-keys", "sdk-identities"))
            check(Files.isDirectory(root.resolve(name), NOFOLLOW_LINKS))
        val os = LanLinuxOriginalOs(root)
        val factory = DesktopSelfOwnedMasterServiceFactory(DesktopSelfOwnedMasterNativeOwner, DesktopSelfOwnedMasterDiagnostics)
        val native = DesktopSelfOwnedInstallationOwner.open(os, SelfOwnedNativeProfileV1.LIVE)
        if (refused && native is SelfOwnedNativeOpenResult.Unresolved) {
            check(native.reason == SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            return null
        }
        check(native is SelfOwnedNativeOpenResult.Opened) { "Existing-only native open: $native" }
        val coordinates = native.context.materialAtOpen.coordinates
        val publications = value(native.context.readOriginalBusinessPublications())
        val registry = LocalBranchCommerceRegistry(NativeCompanyPublicationSignatureVerifier(publications.trust),
            UnavailableSalesReturnPolicy, UnavailableSalesRecordingCapacity, UnavailableSalesPhysicalRecordingCapacityV2,
            nativePublications = publications)
        val composed = factory.fromOriginalContext(native.context, registry.commands, registry.reads,
            UnavailablePhysicalRecordingExecutionGate, registry.nativeOriginalImports, registry.stockProjection, registry.historyProducer)
        if (refused && composed is AndroidSelfOwnedMasterOpenResult.Unresolved) {
            check(composed.reason == SelfOwnedInstallationFailureV1.STATE_UNCERTAIN)
            return null
        }
        check(composed is AndroidSelfOwnedMasterOpenResult.Opened)
        val service = composed.service
        if (refused) {
            try { check(service.mode.value == LocalMasterLifecycleMode.UNRESOLVED && service.client == null) }
            finally { check(service.quiesceAndClose()) }
            return null
        }
        check(service.mode.value == LocalMasterLifecycleMode.OPERATIONAL && service.client != null)
        return Held(os, factory, service, coordinates)
    }

    private suspend fun seed(root: Path, exchange: LanFixtureExchange,
        master: LanGenuineProcessEndpoint.LanGenuineMaster, held: Held) {
        val original = held.service.originalLocalClient()
        held.journals(first = true)
        val baseline = business(root)
        val firstPolicy = current(held, "owner.one", ownerPassword, held.coordinates.firstActorId, 0, true)
        val request = DomainId.random()
        val definition = master.account(employee, "employee.two", setOf(SecurityAction.CASH_READ), setOf(held.coordinates.deviceId))
        val action = value(original.prepareEmployeeEnrollment(request, definition, true))
        val secret = headPassword.toCharArray()
        val connection = try { value(original.approveEmployeeEnrollment(action, "head.one", secret)) } finally { secret.fill('\u0000') }
        check(connection.actorId == employee && connection.belongsTo(original))
        val password = employeePassword.toCharArray()
        val result = try { connection.provisionAccount(request, definition, password) } finally { password.fill('\u0000') }
        check(result is LocalCredentialAdministrationResult.Applied)
        val enrollmentSequence = lastSequence(root)
        check(checkNotNull(held.runtime).acquireEmployeeIntentJournal(request, NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE))
        ui(held, "owner.one", ownerPassword)
        ui(held, "employee.two", employeePassword)
        val employeePolicy = current(held, "employee.two", employeePassword, employee, 0, false)
        val f = ActivatedLocalPolicy(firstPolicy.scope, firstPolicy.actorId, Revision(1),
            firstPolicy.grants.filterNot { it.permission.action == SecurityAction.CATALOG_READ },
            firstPolicy.sessionPolicy, firstPolicy.throttlePolicy, firstPolicy.approvalPolicy)
        val catalogGrant = firstPolicy.grants.single { it.permission == Permission(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM) }
        val e = ActivatedLocalPolicy(employeePolicy.scope, employee, Revision(1),
            employeePolicy.grants + PermissionGrant(catalogGrant.permission, catalogGrant.scope, catalogGrant.effect,
                catalogGrant.limits, catalogGrant.ownerAccess, employee, catalogGrant.targetIds, catalogGrant.delegationCeiling), employeePolicy.sessionPolicy,
            employeePolicy.throttlePolicy, employeePolicy.approvalPolicy)
        val fResult = activate(original, f)
        val eResult = activate(original, e)
        current(held, "owner.one", ownerPassword, held.coordinates.firstActorId, 1, false)
        current(held, "employee.two", employeePassword, employee, 1, true)
        check(value(original.retainedEmployeeEnrollments()).size == 1)
        check(value(original.retainedEmployeePolicies()).size == 2)
        check(count(root, "protected_local_account") == 2L)
        check(baseline == business(root))
        exchange.put("metadata", buildJsonObject {
            put("scope", held.coordinates.scope.storageKey()); put("f", held.coordinates.firstActorId.value); put("e", employee.value)
            put("enrollmentRequest", request.value); put("enrollmentAction", action.originalActionId.value)
            put("enrollmentEvent", result.eventId.value); put("enrollmentSequence", enrollmentSequence)
            put("fAction", fResult.first.value); put("fEvent", fResult.second.value)
            put("eAction", eResult.first.value); put("eEvent", eResult.second.value)
            put("business", JsonObject(baseline.mapValues { JsonPrimitive(it.value) }))
        }.toString().encodeToByteArray())
    }

    private suspend fun activate(original: AndroidOriginalLocalClient, next: ActivatedLocalPolicy): Pair<DomainId, DomainId> {
        val action = value(original.prepareEmployeePolicy(DomainId.random(), next))
        val secret = headPassword.toCharArray()
        val approval = try { value(original.approveEmployeePolicy(action, "head.one", secret)) } finally { secret.fill('\u0000') }
        val applied = original.activateEmployeePolicy(approval, next)
        check(applied is LocalCredentialAdministrationResult.Applied)
        val found = original.lookupEmployeePolicy(approval, next)
        check(found is LocalProvisioningStatus.Applied && found.eventId == applied.eventId)
        return action.originalActionId to applied.eventId
    }

    private suspend fun verify(root: Path, exchange: LanFixtureExchange, held: Held) {
        val meta = metadata(exchange)
        check(meta.string("scope") == held.coordinates.scope.storageKey() && meta.string("f") == held.coordinates.firstActorId.value &&
            meta.string("e") == employee.value)
        val original = held.service.originalLocalClient()
        val connection = value(original.recoverEmployeeEnrollmentConnection(meta.id("enrollmentAction")))
        check(connection.isLookupOnly && connection.actorId == employee && connection.belongsTo(original) &&
            connection.originalRequestId == meta.id("enrollmentRequest"))
        held.journals(first = false, enrollment = connection.originalRequestId)
        repeat(3) {
            val found = connection.lookupAccountProvisioning(connection.originalRequestId, connection.requested.definition, true)
            check(found is LocalProvisioningStatus.Applied && found.eventId == meta.id("enrollmentEvent"))
        }
        for (key in listOf("f", "e")) {
            val receipt = value(original.recoverEmployeePolicyConnection(meta.id(key + "Action")))
            val next = receipt.requested.nextPolicy
            check(next.actorId == meta.id(key) && next.revision == Revision(1))
            repeat(3) {
                val found = original.lookupEmployeePolicy(receipt, next)
                check(found is LocalProvisioningStatus.Applied && found.eventId == meta.id(key + "Event"))
            }
            val wrongVersion = ActivatedLocalPolicy(next.scope, next.actorId, Revision(2), next.grants,
                next.sessionPolicy, next.throttlePolicy, next.approvalPolicy)
            val wrongActor = ActivatedLocalPolicy(next.scope, DomainId.random(), next.revision, emptyList(),
                next.sessionPolicy, next.throttlePolicy, next.approvalPolicy)
            check(original.lookupEmployeePolicy(receipt, wrongVersion) == LocalProvisioningStatus.Denied)
            check(original.lookupEmployeePolicy(receipt, wrongActor) == LocalProvisioningStatus.Denied)
        }
        ui(held, "owner.one", ownerPassword)
        ui(held, "employee.two", employeePassword)
        current(held, "owner.one", ownerPassword, held.coordinates.firstActorId, 1, false)
        current(held, "employee.two", employeePassword, employee, 1, true)
        check(value(original.retainedEmployeeEnrollments()).size == 1)
        check(value(original.retainedEmployeePolicies()).size == 2)
        check(count(root, "protected_local_account") == 2L)
        check(meta.getValue("business").jsonObject.mapValues { it.value.jsonPrimitive.long } == business(root))
    }

    /** Existing exact EPH restart original, with no re-enrollment or new approval. */
    private suspend fun verifyStalePolicy(root: Path) {
        val exchange = LanFixtureExchange(root.resolve("exchange"))
        check(exchange.awaitText("executor.completed") == "restart" && exchange.read("verify.verified") != null)
        val meta = metadata(exchange)
        val held = checkNotNull(existing(root.resolve("master"), refused = false))
        try {
            val original = held.service.originalLocalClient()
            val references = value(original.retainedEmployeePolicies())
            val events = count(root, "runtime_history_event_v2")
            val accounts = count(root, "protected_local_account")
            val ledger = business(root)
            val receipt = value(original.recoverEmployeePolicyConnection(meta.id("eAction")))
            val next = receipt.requested.nextPolicy
            check(next.actorId == employee && next.revision == Revision(1))
            check(original.prepareEmployeePolicy(DomainId.random(), next) is LocalCompanyAuthorityResult.Unavailable)
            check(original.activateEmployeePolicy(receipt, next) == LocalCredentialAdministrationResult.Unavailable)
            val changed = ActivatedLocalPolicy(next.scope, next.actorId, next.revision, emptyList(),
                next.sessionPolicy, next.throttlePolicy, next.approvalPolicy)
            check(next.grants.isNotEmpty() &&
                original.activateEmployeePolicy(receipt, changed) == LocalCredentialAdministrationResult.Denied)
            val found = original.lookupEmployeePolicy(receipt, next)
            check(found is LocalProvisioningStatus.Applied && found.eventId == meta.id("eEvent"))
            check(value(original.retainedEmployeePolicies()) == references &&
                count(root, "runtime_history_event_v2") == events &&
                count(root, "protected_local_account") == accounts && business(root) == ledger)
            current(held, "owner.one", ownerPassword, held.coordinates.firstActorId, 1, false)
            current(held, "employee.two", employeePassword, employee, 1, true)
        } finally { held.close() }
        exchange.putText("stale-policy.verified", "exact-stale-and-changed-policy-no-effect;original-result;current-permissions;confirmed-close")
        println("Existing Master stale policy refusals and exact original verified")
    }

    private suspend fun current(held: Held, login: String, password: String, actor: DomainId,
        revision: Long, allowed: Boolean): ActivatedLocalPolicy {
        val endpoint = checkNotNull(held.service.client)
        val connection = checkNotNull(held.service.localConnectionId)
        val secret = password.toCharArray()
        val auth = try { endpoint.signIn(connection, LocalLoginIdentifier(login), secret) } finally { secret.fill('\u0000') }
        check(auth is LocalAuthenticationResult.Authenticated) { "Current employee sign-in: $auth" }
        val credentials = LocalGatewayCredentials(connection, auth.tokens.access)
        try {
            val current = endpoint.current(credentials)
            check(current is LocalSessionViewResult.Current && current.view.actorId == actor &&
                current.view.policy.revision == Revision(revision))
            val result = endpoint.read(credentials, catalog)
            if (allowed) check(result is ReadReply.Data)
            else check(result is ReadReply.Unavailable && result.reason == ReadFailure.AUTHORIZATION_DENIED)
            return current.view.policy
        } finally {
            try { check(endpoint.logout(credentials) == LocalSignOutResult.Revoked) } finally { auth.tokens.destroy() }
        }
    }

    private suspend fun ui(held: Held, login: String, password: String) {
        val secret = password.toCharArray()
        val result = try { checkNotNull(held.runtime).branchGateway.signIn(login, secret, true) } finally { secret.fill('\u0000') }
        check(result is SignInResult.Authenticated<*>) { "Actual cohost journal UI sign-in: $result" }
        val session = result.session as BranchUiSession
        check(session.current() is LocalSessionCheckResult.Current)
        check(session.logout() == LocalSessionEndResult.REVOKED)
    }

    private fun metadata(exchange: LanFixtureExchange): JsonObject =
        Json.parseToJsonElement(checkNotNull(exchange.read("metadata")).decodeToString()).jsonObject
    private fun JsonObject.string(key: String) = getValue(key).jsonPrimitive.content
    private fun JsonObject.id(key: String) = DomainId(string(key))
    private fun <T> value(result: LocalCompanyAuthorityResult<T>): T = when (result) {
        is LocalCompanyAuthorityResult.Value -> result.value
        is LocalCompanyAuthorityResult.Unavailable -> error("Native original authority: ${result.reason}")
    }

    private fun database(root: Path): Path = Files.walk(root.resolve("master")).use { files ->
        files.filter { it.fileName.toString() == "master.db" }.toList().single().toRealPath()
    }.also { check(it.startsWith(root.toRealPath())) }
    private fun count(root: Path, table: String): Long {
        check(table in setOf("protected_local_account", "operation_result", "aggregate_state", "unique_claim", "journal_envelope",
            "outbox_intent", "runtime_history_event_v2"))
        return BundledSQLiteDriver().open(database(root).toString(), SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("SELECT COUNT(*) FROM `$table`").use { row -> check(row.step()); row.getLong(0).also { check(!row.step()) } }
        }
    }
    private fun business(root: Path) = listOf("operation_result", "aggregate_state", "unique_claim", "journal_envelope", "outbox_intent")
        .associateWith { count(root, it) }
    private fun lastSequence(root: Path): Long = BundledSQLiteDriver().open(database(root).toString(),
        SQLITE_OPEN_READONLY or SQLITE_OPEN_NOFOLLOW).use { raw ->
        raw.prepare("SELECT sequence,header FROM runtime_history_event_v2 ORDER BY sequence DESC LIMIT 1").use { row ->
            check(row.step()); val sequence = row.getLong(0)
            val header = RuntimeHistoryCodecV2.decodeHeader(row.getBlob(1))
            check(header.sequence == sequence && header.purpose == RuntimeWritePurposeV2.PROVISIONING && !row.step())
            sequence
        }
    }

    private fun damage(root: Path, variant: String, meta: JsonObject) {
        val db = database(root)
        val native = db.parent.parent
        val names = listOf("native-history.v2", "native-history-origin.v2", "native-state.v2", "native-intent.v2")
        val beforeNative = names.associateWith { sha256(Files.readAllBytes(native.resolve(it))) }
        val table = if (variant == "missing-event") "runtime_history_event_v2" else "protected_effective_policy"
        BundledSQLiteDriver().open(db.toString(), SQLITE_OPEN_READWRITE or SQLITE_OPEN_NOFOLLOW).use { raw ->
            raw.prepare("BEGIN IMMEDIATE").use { it.step() }
            try {
                fun guards() = raw.prepare("SELECT name,sql FROM sqlite_master WHERE type='trigger' AND tbl_name=? ORDER BY name").use {
                    it.bindText(1, table); buildList { while (it.step()) add(it.getText(0) to it.getText(1)) }
                }
                val beforeGuards = guards(); check(beforeGuards.isNotEmpty())
                for ((name, _) in beforeGuards) raw.prepare("DROP TRIGGER `" + name.replace("`", "``") + "`").use { it.step() }
                if (variant == "missing-event") {
                    raw.prepare("DELETE FROM runtime_history_event_v2 WHERE sequence=?").use {
                        it.bindLong(1, meta.getValue("enrollmentSequence").jsonPrimitive.long); it.step()
                    }
                } else {
                    check(variant == "corrupt-policy")
                    val bytes = raw.prepare("SELECT ciphertextAndTag FROM protected_effective_policy WHERE actorId=?").use {
                        it.bindText(1, employee.value); check(it.step()); it.getBlob(0).also { _ -> check(!it.step()) }
                    }
                    check(bytes.size > 16); bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
                    try { raw.prepare("UPDATE protected_effective_policy SET ciphertextAndTag=? WHERE actorId=?").use {
                        it.bindBlob(1, bytes); it.bindText(2, employee.value); it.step()
                    } } finally { bytes.fill(0) }
                }
                raw.prepare("SELECT changes()").use { check(it.step() && it.getLong(0) == 1L && !it.step()) }
                for ((_, sql) in beforeGuards) raw.prepare(sql).use { it.step() }
                check(beforeGuards == guards())
                raw.prepare("COMMIT").use { it.step() }
            } catch (failure: Throwable) { raw.prepare("ROLLBACK").use { it.step() }; throw failure }
        }
        check(beforeNative == names.associateWith { sha256(Files.readAllBytes(native.resolve(it))) })
    }
}
