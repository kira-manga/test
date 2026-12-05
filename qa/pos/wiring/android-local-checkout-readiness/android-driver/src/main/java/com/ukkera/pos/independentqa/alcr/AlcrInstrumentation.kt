package com.ukkera.pos.independentqa.alcr

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.ukkera.pos.app.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.UtcInstant
import java.io.File
import java.math.BigDecimal
import java.security.MessageDigest
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Executor-only driver. It never constructs a master, security principal, authority approval,
 * database, retained-source certificate, permissive verifier or test checkout implementation.
 * Native setup/connection uses the real production UI, or the separately selected diagnostic
 * invokes the retained service's public controller (L2/L3, never L4 UI/ALCR acceptance).
 * All expected business amounts are loaded from the sealed frozen-fixture input packet.
 */
class AlcrInstrumentation : Instrumentation() {
    private lateinit var parameters: Bundle
    private lateinit var input: JSONObject
    private val events = JSONArray()
    private val numeric = JSONObject()
    private val allocatedAliases = JSONObject()
    private val attemptedCases = linkedSetOf<String>()
    private var session: BranchUiSession? = null

    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        parameters = arguments ?: Bundle()
        start()
    }

    override fun onStart() {
        var verdict = "BLOCKED"
        var blocker: String? = null
        runBlocking {
            try {
                val bytes = shellFile(requiredArgument("input_path"))
                check(hash(bytes) == requiredArgument("input_sha256")) { "sealed_input_digest_mismatch" }
                input = JSONObject(bytes.decodeToString())
                verifyBoundProfile()
                val task = parameters.getString("task", "inspect") ?: "inspect"
                check(task in setOf("inspect", "checkout", "native-setup-diagnostic") && task == input.getString("intent")) {
                    "explicit_sealed_task_selection_required"
                }
                val secrets = JSONObject(shellFile(requiredArgument("credential_path")).decodeToString())
                val installer = secrets.getString("installer").toCharArray()
                val head = secrets.getString("head").toCharArray()
                val credential = secrets.getString("employee").toCharArray()
                try {
                    check(listOf(installer, head, credential).all { secret ->
                        secret.size == 24 && secret.all { it.code in 33..126 }
                    } && !installer.contentEquals(head) && !installer.contentEquals(credential) && !head.contentEquals(credential)) {
                        "synthetic_credential_configuration_mismatch"
                    }
                    val activity = startActivitySync(Intent().apply {
                        component = ComponentName(targetContext.packageName, "com.ukkera.pos.android.MainActivity")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                    val application = targetContext.applicationContext
                    // Public production composition root. No private fields or replacement DI.
                    val runtime = application.javaClass.getMethod("getRuntime").invoke(application) as UkkeraRuntime
                    val gateway = runtime.dependencies.branchGateway
                    if (task == "native-setup-diagnostic") NativeSetupDiagnostic(this@AlcrInstrumentation, input, ::event)
                        .run(activity, installer, head, credential)
                    event("awaiting_real_native_connection", JSONObject().put("timeout_ms", if (task == "native-setup-diagnostic") 30000 else 600000)
                        .put("setup_layer", if (task == "native-setup-diagnostic") "L2_L3_NOT_L4" else "ACTUAL_UI_SEPARATE_OBSERVATION"))
                    withTimeout(if (task == "native-setup-diagnostic") 30000L else 600000L) {
                        while (!gateway.configured) delay(150)
                    }
                    val result = gateway.signIn(input.getJSONObject("binding").getJSONObject("native_names")
                        .getString("employee_login"), credential, explicitDeviceMove = false)
                    event("production_local_signin", JSONObject().put("result", result.javaClass.simpleName)
                        .put("failure", (result as? SignInResult.Rejected)?.reason?.name))
                    session = (result as? SignInResult.Authenticated<BranchUiSession>)?.session
                        ?: stop("actual_local_employee_authentication_not_available")
                } finally { installer.fill('\u0000'); head.fill('\u0000'); credential.fill('\u0000') }
                val actual = currentSession()
                event("actual_employee_scope", JSONObject()
                    .put("actor_id", actual.display.actorId.value)
                    .put("company_id", actual.display.companyId.value)
                    .put("branch_id", actual.display.branchId?.value)
                    .put("allowed_areas", JSONArray(actual.display.allowedAreas.map { it.name })))
                if (task != "native-setup-diagnostic") inspectProductionPaths()
                if (task == "checkout") checkout()
                verdict = if (input.getString("mode") == "EXPLORATORY_NOT_ACCEPTANCE")
                    "EXPLORATORY_NOT_ACCEPTANCE" else "PARTIAL"
            } catch (failure: Stop) {
                blocker = failure.code
            } catch (failure: NativeSetupDiagnostic.DiagnosticStopped) {
                blocker = failure.code
            } catch (failure: Throwable) {
                // Do not publish exception messages/stacks: native paths may contain private data.
                blocker = "executor_or_production_exception:" + failure.javaClass.simpleName
            } finally {
                val owned = session
                owned?.close()
                if (owned != null) {
                    try { event("production_session_cleanup", JSONObject().put("result", owned.logout().name)) }
                    catch (failure: Throwable) { event("session_cleanup_unresolved", JSONObject().put("type", failure.javaClass.simpleName)) }
                }
            }
        }
        val output = JSONObject().put("format", 1)
            .put("executor", "/root/android_checkout_executor")
            .put("freeze_sha256", if (::input.isInitialized) input.optString("freeze_sha256") else "UNBOUND")
            .put("fixture", if (::input.isInitialized) input.optString("fixture") else "UNBOUND")
            .put("mode", if (::input.isInitialized) input.optString("mode") else "UNBOUND")
            .put("binding_sha256", if (::input.isInitialized) input.optString("binding_sha256") else "UNBOUND")
            .put("fixture_kind", "LQ_NATIVE_LOCAL_SYNTHETIC_NOT_GENUINE_REGISTRATION")
            .put("events", events).put("numeric_observations", numeric)
            .put("allocated_production_operation_aliases", allocatedAliases)
            .put("attempted_case_ids", JSONArray(attemptedCases.toList()))
            .put("case_ids", JSONArray(attemptedCases.toList()))
            .put("layer", if (::input.isInitialized && input.optString("intent") == "native-setup-diagnostic")
                "L2_L3_PRODUCTION_INTEGRATION_NOT_L4_UI" else "L3_PROTECTED_PRODUCTION_WITH_SEPARATE_L4_OBSERVATIONS")
            .put("verdict", verdict).put("blocker", blocker ?: JSONObject.NULL)
            .put("complete_case_pass", false).put("genuine_registration", "BLOCKED_UNTIL_QUALIFIED")
            .put("remaining", JSONArray(listOf("full frozen assertions", "all mandatory fault variants", "complete effect tuple E", "LAN clients", "physical hardware", "fiscal qualification")))
        val bundle = Bundle().apply {
            putString("ALCR_RESULT_BASE64", Base64.encodeToString(output.toString().toByteArray(), Base64.NO_WRAP))
            putString("ALCR_VERDICT", verdict)
            putString("ALCR_BLOCKER", blocker)
        }
        finish(if (blocker == null) Activity.RESULT_OK else Activity.RESULT_CANCELED, bundle)
    }

    private fun requiredArgument(name: String): String = parameters.getString(name)?.takeIf { it.isNotBlank() }
        ?: throw Stop("missing_argument:$name")

    private fun shellFile(path: String): ByteArray {
        check(path.length <= 256 && path.matches(Regex("/data/local/tmp/[A-Za-z0-9][A-Za-z0-9._-]*")))
        // UiAutomation dispatches a direct process, not a shell: quotes would become filename bytes.
        val descriptor = uiAutomation.executeShellCommand("cat " + path)
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
            val bytes = stream.readBytes()
            check(bytes.size in 1..262144)
            bytes
        }
    }

    private fun hash(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun verifyBoundProfile() {
        check(input.getString("freeze_sha256") == "603bdf454594e4f820ab1608a8e29ff36627f031e18e9f5a5471566772b5c693")
        check(input.getString("cases_sha256") == "038412f9b9efc5b72e27ce5dbfae66bd7efbfb7b3d31a2b63b4b8d932f51d6bc")
        val binding = input.getJSONObject("binding")
        check(binding.getString("binding_state") == "BOUND_BEFORE_EXECUTION")
        check(binding.getString("fixture_kind") == "LQ_NATIVE_LOCAL_SYNTHETIC_NOT_GENUINE_REGISTRATION")
        check(binding.getString("fixture_mode") == input.getString("mode"))
        check(binding.getJSONObject("trust").getString("TQ_status") == "BLOCKED_UNTIL_QUALIFIED")
        check(binding.getJSONObject("execution").getBoolean("lead_runtime_slot_authorized"))
        check(binding.getJSONObject("execution").getBoolean("boundary_variants_excluded"))
        check(!binding.getJSONObject("fixture_provisioning").getBoolean("P1_extra_setup_grants_authorized"))
        val artifact = binding.getJSONObject("artifact")
        for (key in listOf("source_revision", "source_manifest_sha256", "apk_sha256", "schema_version",
            "dependency_manifest_sha256", "protocol_binding_sha256", "driver_apk_sha256")) {
            check(artifact.has(key) && !artifact.isNull(key)) { "missing_preexecution_artifact_binding:$key" }
        }
        for (key in listOf("network_profile", "WAN_and_central_blocked_evidence")) {
            check(!binding.getJSONObject("execution").isNull(key)) { "missing_preexecution_network_binding:$key" }
        }
        check(artifact.getBoolean("same_existing_local_signing_key"))
        check(context.packageManager.checkSignatures(context.packageName, targetContext.packageName) == PackageManager.SIGNATURE_MATCH)
        val profile = binding.getJSONObject("device")
        check(targetContext.packageName == "com.ukkera.pos.local.testing")
        check(Build.VERSION.SDK_INT == profile.getInt("api_level"))
        check(Build.SUPPORTED_ABIS.first() == profile.getString("abi"))
        check(Build.FINGERPRINT == profile.getString("build_fingerprint"))
        check(targetContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0)
        val apkHash = File(targetContext.applicationInfo.sourceDir).inputStream().use { stream ->
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(65536)
            while (true) {
                val count = stream.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
            digest.digest().joinToString("") { "%02x".format(it.toInt() and 255) }
        }
        check(apkHash == binding.getJSONObject("artifact").getString("apk_sha256"))
        event("actual_installed_profile", JSONObject().put("apk_sha256", apkHash)
            .put("api_level", Build.VERSION.SDK_INT).put("abi", Build.SUPPORTED_ABIS.first())
            .put("build_fingerprint", Build.FINGERPRINT).put("debuggable", false)
            .put("hardware_qualification", "UNVERIFIED"))
    }

    private suspend fun currentSession(): BranchUiSession {
        val actual = session ?: stop("no_production_session")
        if (!actual.isCurrent() || actual.current() !is LocalSessionCheckResult.Current) stop("production_session_not_current")
        return actual
    }

    private suspend fun inspectProductionPaths() {
        read("initial-catalog", LocalWorkflowQuery(LocalWorkflow.CATALOG), required = false)
        read("initial-cash", LocalWorkflowQuery(LocalWorkflow.CASH), required = false)
        read("initial-stock-items", LocalWorkflowQuery(LocalWorkflow.INVENTORY), required = false)
        for (sku in listOf("QA-A", "QA-B", "QA-Z")) {
            read("initial-stock-$sku", LocalWorkflowQuery(LocalWorkflow.INVENTORY,
                reference = LocalRecordReference(LocalRecordKind.SKU, fixed(sku))), required = false)
        }
        // A configuration-only read does not initialize, seed, approve or reset anything.
        read("initial-stock-profile", LocalWorkflowQuery(LocalWorkflow.INVENTORY,
            inventory = LocalInventorySection.SETUP), required = false)
        val actual = currentSession()
        event("actual_native_catalog_status", when (val status = actual.companyCatalog.status()) {
            is LocalCompanyCatalogStatusResult.Available -> JSONObject().put("available", true)
                .put("may_prepare_new_item", status.status.mayPrepareNewItem)
                .put("catalog_cut", status.status.catalogCut?.value)
                .put("completed_publications", status.status.references.size)
            is LocalCompanyCatalogStatusResult.Unavailable -> JSONObject().put("available", false)
                .put("problem", status.problem.name).put("native_reason", status.nativeReason?.name)
        })
        event("actual_native_physical_pending", physicalJson(actual.retailPhysical.pending()))
    }

    private suspend fun checkout() {
        if (input.getString("mode") == "STRICT_P0") stop("P0_has_no_financial_grants")
        val provision = input.getJSONObject("binding").getJSONObject("fixture_provisioning")
        if (input.getString("mode") == "STRICT_P1" &&
            (provision.isNull("distinct_authorized_production_setup_actor") ||
                provision.isNull("catalog_warehouse_drawer_tender_and_opening_path"))) {
            stop("strict_P1_prerequisite_fixture_has_no_distinct_authorized_production_setup_actor_path")
        }
        // This driver does not add grants or create missing configuration to reach D0.
        if (input.getString("mode") != "EXPLORATORY_NOT_ACCEPTANCE") attemptedCases += "ALCR-012"
        val before = stock("before-sale")
        for (product in input.getJSONArray("products").objects()) {
            val alias = product.getString("alias")
            if (before[alias]?.first != product.getString("opening_quantity") || before[alias]?.second != "0")
                stop("frozen_S0_stock_fixture_not_observed:$alias")
        }
        val cashPage = read("opening-cash-controls", LocalWorkflowQuery(LocalWorkflow.CASH))!!
        val alreadyOpen = cashPage.records.any { it.reference.kind == LocalRecordKind.CASH_SESSION }
        if (alreadyOpen) stop("fresh_S0_reset_required_existing_cash_session_preserved")
        val open = cashPage.forms.singleOrNull { it.action == LocalAction.CASH_OPEN }
            ?: stop("actual_P1_cash_open_form_or_configured_custody_not_available")
        val drawerField = open.fields.filterIsInstance<LocalFormField.Scalar>().single { it.field == LocalField.DRAWER_ID }
        val drawer = drawerField.references.singleOrNull { it.reference.id == fixed("D1") }
            ?: stop("frozen_D1_not_in_current_authorized_drawer_choices")
        val opening = mapOf(
            LocalField.SESSION_ID to identifier(opaque("cash-session")),
            LocalField.DRAWER_ID to LocalScalarValue.Reference(drawer.reference),
            LocalField.BUSINESS_DATE to LocalScalarValue.Date(input.getString("business_date")),
            LocalField.SOURCE_ID to identifier(opaque("cash-source")),
            LocalField.OPENING_FLOAT to decimalMinor(input.getJSONObject("cash").getString("opening_minor")),
            LocalField.EVIDENCE_ID to identifier(opaque("cash-evidence")),
            LocalField.OCCURRED_AT to LocalScalarValue.Text(input.getString("occurred_at")),
        )
        if (input.getString("mode") != "EXPLORATORY_NOT_ACCEPTANCE") attemptedCases += "ALCR-018"
        execute("OP-OPEN-D1", open, null, opening)
        val opened = read("opened-own-cash", LocalWorkflowQuery(LocalWorkflow.CASH))!!
        saveCashNumbers(opened, final = false)
        val fixture = input.getString("fixture")
        val orderQuery = LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = LocalRecordReference(LocalRecordKind.SKU, fixed("QA-A")))
        val controls = read("new-order-controls", orderQuery)!!
        val create = controls.forms.singleOrNull { it.action == LocalAction.ORDER_CREATE }
            ?: stop("actual_P1_order_create_form_not_available")
        val lines = mutableListOf<LocalInputLine>()
        for (alias in listOf("QA-A", "QA-B")) {
            val quantity = input.getJSONObject("quantities").getString(alias)
            if (quantity == "0") continue
            val skuPage = read("selected-$alias", LocalWorkflowQuery(LocalWorkflow.CHECKOUT,
                reference = LocalRecordReference(LocalRecordKind.SKU, fixed(alias))))!!
            val reference = skuPage.records.singleOrNull { it.reference.kind == LocalRecordKind.SKU && it.reference.id == fixed(alias) }?.reference
                ?: stop("actual_selected_SKU_not_available:$alias")
            lines += LocalInputLine(opaque(if (alias == "QA-A") "line-A" else "line-B"), listOf(
                LocalScalarInput(LocalField.SKU_ID, LocalScalarValue.Reference(reference)),
                LocalScalarInput(LocalField.QUANTITY, LocalScalarValue.Decimal(quantity))))
        }
        val orderId = fixed("$fixture/order")
        if (input.getString("mode") != "EXPLORATORY_NOT_ACCEPTANCE") attemptedCases += "ALCR-021"
        execute("$fixture/order", create, null, mapOf(
            LocalField.ORDER_ID to identifier(orderId),
            LocalField.ACTIVITY to LocalScalarValue.Choice(input.getString("activity")),
            LocalField.CHANNEL to LocalScalarValue.Choice(input.getString("channel"))), lines)
        val orderPage = read("draft-authoritative-quote", LocalWorkflowQuery(LocalWorkflow.CHECKOUT,
            reference = LocalRecordReference(LocalRecordKind.ORDER, orderId)))!!
        val payable = recordNumber(orderPage, LocalRecordKind.ORDER, "Exact payable", money = true)
            ?: stop("authoritative_order_payable_projection_missing")
        observeNumber("payable_minor", payable, "draft-authoritative-quote")
        if (payable != input.getString("expected_quote_minor")) stop("authoritative_quote_differs_from_frozen_fixture_before_collection")
        stock("draft-stock-no-reservation")
        val actual = currentSession()
        val begin = preparation(actual.retailPhysical.prepare(LocalRetailPhysicalRequest.BeginCollection(orderId)), "$fixture/begin")
        stagePhysical(begin)
        val beginLifetime = LocalRetailPhysicalLifetime()
        val begun = try { actual.retailPhysical.start(begin.operationId, beginLifetime) }
            finally { beginLifetime.deny() }
        event("native-collection-begin", physicalJson(begun))
        val collection = (begun as? LocalRetailPhysicalReply.Progress)?.value?.collectionId
            ?: stop("native_collection_did_not_return_an_actual_collection_identity")
        val reserved = stock("reserved-before-physical-instruction")
        for (alias in listOf("QA-A", "QA-B")) {
            if (reserved[alias]?.second != input.getJSONObject("quantities").getString(alias))
                stop("frozen_reservation_not_observed_before_physical_instruction:$alias")
        }
        val payment = preparation(actual.retailPhysical.prepare(LocalRetailPhysicalRequest.Payment(collection)), "$fixture/payment")
        stagePhysical(payment)
        val lifetime = LocalRetailPhysicalLifetime()
        try {
            val started = actual.retailPhysical.start(payment.operationId, lifetime)
            event("native-original-payment-start", physicalJson(started))
            val instruction = (started as? LocalRetailPhysicalReply.Instruction)?.value
                ?: stop("no_actual_native_cash_instruction")
            if (!instruction.deliverable() || instruction.display.tender != "CASH") stop("native_instruction_not_current_cash")
            val cash = input.getJSONObject("cash")
            @OptIn(kotlin.time.ExperimentalTime::class)
            val evidence = LocalRetailEvidence(opaque("payment-evidence"), UtcInstant(kotlin.time.Instant.parse(input.getString("occurred_at"))))
            val observation = LocalRetailObservation.CashReceived(evidence,
                Money(Currency.EGP, cash.getString("received_minor").toLong()),
                Money(Currency.EGP, cash.getString("change_minor").toLong()))
            // Exactly one synchronous simulated event, after actual original instruction only.
            val captured = instruction.capture(observation)
            lifetime.deny()
            event("native-captured-synthetic-cash", JSONObject().put("capture", captured.javaClass.simpleName)
                .put("physical_evidence", "SIMULATED_NOT_HARDWARE_QUALIFICATION"))
            val retained = captured as? LocalRetailPhysicalCapture.CapturedInMemory
                ?: stop("native_original_capture_not_retained_even_in_memory")
            allocatedAliases.put("$fixture/original-recording", retained.recordingOperationId.value)
            val fact = awaitOriginalFact(actual, retained.recordingOperationId)
            if (fact.value.state == LocalRetailDurableState.SQL_ORIGINAL_PENDING) {
                val apply = preparation(actual.retailPhysical.prepare(LocalRetailPhysicalRequest.Apply(
                    retained.recordingOperationId, LocalRetailObservationPhase.ORIGINAL)), "$fixture/original-application")
                stagePhysical(apply)
                event("native-original-business-application", physicalJson(actual.retailPhysical.continueSql(apply.operationId)))
            }
            val finalFact = actual.retailPhysical.recover(retained.recordingOperationId)
            event("protected-original-fact-after-application", physicalJson(finalFact))
        } finally { lifetime.deny() }
        val collectionQuery = LocalWorkflowQuery(LocalWorkflow.CHECKOUT,
            reference = LocalRecordReference(LocalRecordKind.COLLECTION, collection))
        val collectionPage = read("covered-collection-and-finalization-controls", collectionQuery)!!
        val finalize = collectionPage.forms.singleOrNull { it.action == LocalAction.SALE_FINALIZE }
            ?: stop("actual_covered_sale_finalization_not_available_original_collection_preserved")
        val result = execute("$fixture/finalize", finalize, collectionQuery.reference, emptyMap())
        val sale = result.result?.reference?.takeIf { it.kind == LocalRecordKind.SALE }
        if (sale != null) {
            val paid = read("immutable-paid-sale-projection", LocalWorkflowQuery(LocalWorkflow.CHECKOUT, reference = sale))!!
            recordNumber(paid, LocalRecordKind.SALE, "Payable", true)?.let {
                observeNumber("payable_minor", it, "immutable-paid-sale-projection")
            }
        } else event("paid-sale-identity-not-in-public-result", JSONObject().put("full_receipt_assertion", "BLOCKED"))
        val after = stock("paid-final-stock")
        after["QA-A"]?.first?.let { observeNumber("stock_A", it, "paid-final-stock-QA-A") }
        after["QA-B"]?.first?.let { observeNumber("stock_B", it, "paid-final-stock-QA-B") }
        saveCashNumbers(read("paid-final-own-cash", LocalWorkflowQuery(LocalWorkflow.CASH))!!, final = true)
        event("original-result-protected-lookup", operationJson(actual.workflows.lookup(fixedOperation("$fixture/finalize"))))
        // No duplicate submission, recollection or widened recovery authority is introduced here.
        // Dedicated frozen replay/fault variants remain NOT RUN.
    }

    private suspend fun awaitOriginalFact(actual: BranchUiSession, id: OperationId): LocalRetailPhysicalReply.Progress {
        // Read-only synchronization on this original ID, never a Start/application retry loop.
        var last: LocalRetailPhysicalReply? = null
        try {
            return withTimeout(30000) {
                while (true) {
                    val reply = actual.retailPhysical.recover(id)
                    if (reply != last) event("original-native-intake-protected-read", physicalJson(reply))
                    last = reply
                    if (reply is LocalRetailPhysicalReply.Progress && reply.value.state in setOf(
                            LocalRetailDurableState.SQL_ORIGINAL_PENDING,
                            LocalRetailDurableState.OBSERVATION_APPLIED_NO_MONEY,
                            LocalRetailDurableState.OBSERVATION_APPLIED_UNRESOLVED,
                            LocalRetailDurableState.OBSERVATION_ALREADY_APPLIED,
                            LocalRetailDurableState.FINANCIALLY_APPLIED)) return@withTimeout reply
                    delay(150)
                }
                @Suppress("UNREACHABLE_CODE") stop("native_original_fact_not_discoverable")
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            stop("native_original_intake_unresolved_preserve_original_do_not_recollect")
        }
    }

    private fun preparation(reply: LocalRetailPhysicalReply, alias: String): LocalRetailPhysicalPreparation {
        event("native-preparation:$alias", physicalJson(reply))
        val prepared = (reply as? LocalRetailPhysicalReply.Prepared)?.value ?: stop("actual_native_preparation_unavailable:$alias")
        // A genuine native API allocates its own immutable IDs. Frozen aliases retain mappings;
        // retries may use only these actual originals, never assert a caller-made native approval.
        allocatedAliases.put(alias, JSONObject().put("frozen_reference_uuid", input.getJSONObject("identities").optString(alias))
            .put("actual_production_operation_id", prepared.operationId.value))
        return prepared
    }

    private suspend fun stagePhysical(prepared: LocalRetailPhysicalPreparation) {
        val staged = currentSession().retailPhysical.stage(prepared)
        event("native-durable-stage", physicalJson(staged))
        if (staged !is LocalRetailPhysicalReply.Staged) stop("native_original_not_durably_staged")
    }

    private suspend fun execute(alias: String, form: LocalActionForm, reference: LocalRecordReference?,
        supplied: Map<LocalField, LocalScalarValue>, lines: List<LocalInputLine> = emptyList()): LocalOperationResult.Recorded {
        val values = form.fields.filterIsInstance<LocalFormField.Scalar>().mapNotNull { scalar ->
            val value = supplied[scalar.field] ?: scalar.initialValue?.takeIf {
                scalar.readOnly || scalar.field.name.startsWith("EXPECTED_") ||
                    it is LocalScalarValue.Identifier && scalar.field.name.endsWith("_ID")
            }
            if (value == null && scalar.required) stop("unbound_required_actual_form_input:${form.action}:${scalar.field}")
            value?.let { LocalScalarInput(scalar.field, it) }
        }
        if (supplied.keys.any { key -> form.fields.none { it.field == key } }) stop("bound_field_not_in_actual_form:${form.action}")
        val operation = form.reservedOperationId ?: fixedOperation(alias)
        val lineField = form.fields.filterIsInstance<LocalFormField.Lines>().singleOrNull()
        val selectedLines = if (lines.isEmpty()) lineField?.initialLines.orEmpty() else lines
        event("actual-form-binding:$alias", JSONObject().put("action", form.action.name).put("version", form.version)
            .put("operation_id", operation.value).put("field_names", JSONArray(values.map { it.field.name }))
            .put("line_count", selectedLines.size))
        val actual = currentSession()
        val stage = actual.workflows.stage(LocalCommandIntent(operation, form.action, form.version, reference,
            values, lineField?.field, selectedLines))
        event("production-durable-stage:$alias", JSONObject().put("result", stage.javaClass.simpleName))
        if (stage !is LocalStageResult.Staged) stop("production_intent_stage_not_confirmed:$alias")
        val result = actual.workflows.submit(operation)
        event("production-submit:$alias", operationJson(result))
        val recorded = result as? LocalOperationResult.Recorded ?: stop("production_original_outcome_pending:$alias")
        if (recorded.decision != LocalRecordedDecision.APPLIED) stop("production_business_request_rejected_or_recorded_only:$alias")
        return recorded
    }

    private suspend fun read(label: String, query: LocalWorkflowQuery, required: Boolean = true): LocalWorkflowPage? {
        val reply = currentSession().workflows.read(query)
        event(label, when (reply) {
            is LocalReadResult.Available -> pageJson(reply.page)
            is LocalReadResult.Unavailable -> JSONObject().put("available", false).put("problem", reply.problem.name)
        })
        if (reply is LocalReadResult.Available) return reply.page
        if (required) stop("actual_protected_production_read_unavailable:$label")
        return null
    }

    private suspend fun stock(prefix: String): Map<String, Pair<String, String>> {
        val values = mutableMapOf<String, Pair<String, String>>()
        for (alias in listOf("QA-A", "QA-B", "QA-Z")) {
            val page = read("$prefix-$alias", LocalWorkflowQuery(LocalWorkflow.INVENTORY,
                reference = LocalRecordReference(LocalRecordKind.SKU, fixed(alias))))!!
            if (page.nextCursor != null) stop("stock_projection_requires_remaining_page:$alias")
            val positions = page.records.filter { it.reference.kind == LocalRecordKind.STOCK_CUT }
            if (positions.isEmpty()) stop("no_stock_positions_not_an_inferred_zero:$alias")
            var onHand = BigDecimal.ZERO
            var reserved = BigDecimal.ZERO
            for (position in positions) {
                val hand = position.values.singleOrNull { it.label.english == "On hand" }?.value?.english?.substringBefore(" · ")
                    ?: stop("on_hand_projection_missing:$alias")
                val held = position.values.singleOrNull { it.label.english == "Reserved" }?.value?.english?.substringBefore(" · ")
                    ?: stop("reservation_projection_missing:$alias")
                onHand += BigDecimal(hand)
                reserved += BigDecimal(held)
            }
            values[alias] = onHand.stripTrailingZeros().toPlainString() to reserved.stripTrailingZeros().toPlainString()
        }
        return values
    }

    private fun saveCashNumbers(page: LocalWorkflowPage, final: Boolean) {
        val prefix = if (final) "" else "opening_"
        for ((field, label) in listOf("drawer_minor" to "Expected cash", "received_minor" to "Customer cash received", "change_minor" to "Change delivered")) {
            recordNumber(page, LocalRecordKind.CASH_SESSION, label, true)?.let {
                observeNumber(prefix + field, it, if (final) "paid-final-own-cash" else "opened-own-cash")
            }
        }
    }

    private fun recordNumber(page: LocalWorkflowPage, kind: LocalRecordKind, label: String, money: Boolean): String? {
        val record = page.records.singleOrNull { it.reference.kind == kind } ?: return null
        val text = record.values.singleOrNull { it.label.english == label }?.value?.english ?: return null
        return if (money) BigDecimal(text.removeSuffix(" EGP")).setScale(2).unscaledValue().toString()
            else BigDecimal(text.substringBefore(" · ")).stripTrailingZeros().toPlainString()
    }

    private fun observeNumber(field: String, value: String, evidence: String) {
        numeric.put(field, JSONObject().put("value", value).put("source_kind", "PROTECTED_PRODUCTION_READ")
            .put("evidence_reference", "events:$evidence"))
    }

    private fun pageJson(page: LocalWorkflowPage): JSONObject = JSONObject().put("available", true)
        .put("workflow", page.workflow.name).put("notice", page.notice?.english).put("next_cursor", page.nextCursor)
        .put("records", JSONArray(page.records.map(::recordJson)))
        .put("forms", JSONArray(page.forms.map { form -> JSONObject().put("action", form.action.name)
            .put("version", form.version).put("title", form.title.english)
            .put("field_names", JSONArray(form.fields.map { it.field.name })) }))

    private fun recordJson(record: LocalRecord): JSONObject = JSONObject().put("kind", record.reference.kind.name)
        .put("id", record.reference.id.value).put("revision", record.reference.revision?.value)
        .put("parent_id", record.reference.parentId?.value).put("title", record.title.english)
        .put("status", record.status?.english)
        .put("values", JSONArray(record.values.map { JSONObject().put("label", it.label.english).put("value", it.value.english) }))

    private fun operationJson(reply: LocalOperationResult): JSONObject = when (reply) {
        is LocalOperationResult.Recorded -> JSONObject().put("result", "Recorded").put("operation_id", reply.operationId.value)
            .put("decision", reply.decision.name).put("replayed", reply.replayed)
            .put("record", reply.result?.let(::recordJson)).put("message", reply.message.english)
        is LocalOperationResult.Pending -> JSONObject().put("result", "Pending").put("operation_id", reply.operation.operationId.value)
        is LocalOperationResult.Unresolved -> JSONObject().put("result", "Unresolved").put("operation_id", reply.operationId.value).put("problem", reply.problem.name)
    }

    private fun physicalJson(reply: LocalRetailPhysicalReply): JSONObject = when (reply) {
        is LocalRetailPhysicalReply.Unavailable -> JSONObject().put("result", "Unavailable").put("problem", reply.problem.name)
        is LocalRetailPhysicalReply.Prepared -> JSONObject().put("result", "Prepared").put("operation_id", reply.value.operationId.value).put("kind", reply.value.kind.name)
        is LocalRetailPhysicalReply.Staged -> JSONObject().put("result", "Staged").put("operation_id", reply.value.operationId.value)
        is LocalRetailPhysicalReply.Instruction -> JSONObject().put("result", "Instruction")
            .put("operation_id", reply.value.display.operationId.value)
            .put("recording_operation_id", reply.value.display.recordingOperationId.value)
            .put("amount_minor", reply.value.display.amount.minor.toString()).put("tender", reply.value.display.tender)
        is LocalRetailPhysicalReply.Progress -> JSONObject().put("result", "Progress")
            .put("operation_id", reply.value.operationId.value).put("state", reply.value.state.name)
            .put("collection_id", reply.value.collectionId?.value)
            .put("recording_operation_id", reply.value.recordingOperationId?.value)
            .put("original_actor_id", reply.value.originalActorId?.value)
            .put("recording_actor_id", reply.value.recordingActorId?.value)
            .put("original_unknown", reply.value.originalUnknown)
            .put("review_values", JSONArray(reply.value.reviewValues.map { JSONObject().put("label", it.label.english).put("value", it.value.english) }))
        is LocalRetailPhysicalReply.Saved -> JSONObject().put("result", "Saved")
            .put("saved_operation_count", reply.values.size).put("own_fact_count", reply.facts.size).put("next_fact_after", reply.nextFactAfter?.value)
        is LocalRetailPhysicalReply.PaymentContext -> JSONObject().put("result", "PaymentContext").put("remaining_minor", reply.value.remaining.minor.toString())
        is LocalRetailPhysicalReply.RefundDues -> JSONObject().put("result", "RefundDues").put("count", reply.values.size)
    }

    private fun event(label: String, details: JSONObject) {
        val value = JSONObject().put("index", events.length()).put("label", label)
            .put("elapsed_ms", android.os.SystemClock.elapsedRealtime()).put("details", details)
        events.put(value)
        sendStatus(0, Bundle().apply {
            putString("ALCR_EVENT_BASE64", Base64.encodeToString(value.toString().toByteArray(), Base64.NO_WRAP))
        })
    }

    private fun fixed(alias: String): DomainId = DomainId(input.getJSONObject("identities").getString(alias))
    private fun fixedOperation(alias: String): OperationId = OperationId(input.getJSONObject("identities").getString(alias))
    private fun opaque(name: String): DomainId = DomainId(input.getJSONObject("opaque_binding_ids").getString(name))
    private fun identifier(id: DomainId): LocalScalarValue = LocalScalarValue.Identifier(id)
    private fun decimalMinor(minor: String): LocalScalarValue = LocalScalarValue.Decimal(BigDecimal(minor).movePointLeft(2).setScale(2).toPlainString())
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).map(::getJSONObject)
    private fun stop(code: String): Nothing = throw Stop(code)
    private class Stop(val code: String) : RuntimeException()
}
