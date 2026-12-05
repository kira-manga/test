package com.ukkera.pos.independentqa.alcr

import android.app.Activity
import android.app.Instrumentation
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.view.WindowManager
import com.ukkera.pos.app.setup.*
import com.ukkera.pos.security.*
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * L2/L3 setup diagnostic, expressly NOT L4 UI or ALCR acceptance. Only requested account DATA
 * is constructed here. The actual same-process production service/controller retains native
 * ownership, prepares the full review and authenticates installer/head before any installation.
 * No private-field reflection, authority/principal injection, reset or substitute service.
 */
internal class NativeSetupDiagnostic(
    private val instrumentation: Instrumentation,
    private val input: JSONObject,
    private val event: (String, JSONObject) -> Unit,
) {
    @Volatile private var attached = false

    suspend fun run(activity: Activity, installer: CharArray, head: CharArray, employee: CharArray) {
        val binding = input.getJSONObject("binding")
        require(input.getString("mode") == "EXPLORATORY_NOT_ACCEPTANCE")
        val diagnostic = binding.getJSONObject("setup_diagnostic")
        require(diagnostic.getBoolean("lead_direct_production_setup_authorized"))
        require(diagnostic.getString("credit") == "EXPLORATORY_NOT_ACCEPTANCE")
        val names = binding.getJSONObject("native_names")
        val protection = SelfOwnedKeyProtectionV1.valueOf(names.getString("key_protection_code"))
        val component = ComponentName(instrumentation.targetContext.packageName,
            "com.ukkera.pos.android.AndroidLocalBranchService")
        val connected = CompletableDeferred<StateFlow<*>>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, service: IBinder) {
                try {
                    require(name == component)
                    // Only this public production binder getter, never its private owner/fields.
                    require(service.javaClass.name == "com.ukkera.pos.android.AndroidLocalBranchService\$SetupBinder")
                    val controllers = service.javaClass.getMethod("getControllers").invoke(service) as StateFlow<*>
                    attached = true
                    connected.complete(controllers)
                } catch (_: Throwable) { connected.completeExceptionally(DiagnosticStopped("public_setup_binder_unavailable")) }
            }
            override fun onServiceDisconnected(name: ComponentName) { unavailable() }
            override fun onBindingDied(name: ComponentName) { unavailable() }
            override fun onNullBinding(name: ComponentName) { unavailable() }
            private fun unavailable() {
                attached = false
                connected.completeExceptionally(DiagnosticStopped("actual_setup_service_detached"))
            }
        }
        var bound = false
        var controller: LocalSetupController? = null
        try {
            instrumentation.runOnMainSync {
                require(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
                require(!activity.isFinishing && activity.window.decorView.isShown)
                val retained = activity.startService(Intent().setComponent(component)
                    .setAction("com.ukkera.pos.local.action.RETAIN_ORIGINAL_SETUP_V1"))
                require(retained == component)
                bound = activity.bindService(Intent().setComponent(component)
                    .setAction("com.ukkera.pos.local.action.BIND_ORIGINAL_SETUP_V1"), connection, Context.BIND_AUTO_CREATE)
            }
            if (!bound) stop("actual_setup_service_binding_refused")
            val controllers = withTimeout(30000) { connected.await() }
            controller = controllers.value as? LocalSetupController ?: stop("production_setup_controller_not_published")
            val actual = controller
            instrumentation.runOnMainSync { actual.resumePresentation() }
            val initial = actual.state.value
            event("direct-setup-initial-state", stateJson(initial))
            if (initial.phase != LocalSetupPhase.CHOOSE_ROUTE || initial.work != null || initial.locked)
                stop("existing_original_setup_preserved_fresh_NEW_diagnostic_not_admitted")
            command(actual, "choose-new", LocalSetupPhase.NEW_COMPANY_DETAILS) { actual.chooseNewLocalCompany() }
            val requestedCompany = LocalSetupNewCompanyInput(names.getString("company_name"),
                names.getString("installer_name"), names.getString("installer_login"), names.getString("head_name"),
                names.getString("head_login"), protection)
            command(actual, "prepare-new-company", LocalSetupPhase.COMPANY_REVIEW) {
                actual.prepareNewLocalCompany(requestedCompany)
            }
            val review = actual.state.value.companyReview ?: stop("actual_complete_company_review_missing")
            require(review.companyName == requestedCompany.companyName && review.installerName == requestedCompany.installerName &&
                review.installerLogin == requestedCompany.installerLogin && review.headName == requestedCompany.headName &&
                review.headLogin == requestedCompany.headLogin && review.protection == protection &&
                review.purposes == LocalCompanyHeadPurposeV1.entries.toSet())
            event("direct-company-request-review-matched", JSONObject().put("review_id", review.reviewId.value)
                .put("root_fingerprint", review.rootFingerprint).put("organization_id", review.organizationId.value)
                .put("company_id", review.companyId.value).put("head_authority_id", review.headAuthorityId.value)
                .put("head_enrollment_id", review.headEnrollmentId.value).put("protection", protection.name)
                .put("head_purposes", JSONArray(review.purposes.map { it.name })))
            command(actual, "retain-company-with-real-credentials", LocalSetupPhase.COMPANY_RETAINED) {
                actual.completeNewLocalCompany(review.reviewId, installer.copyOf(), head.copyOf())
            }
            command(actual, "prepare-original-branch", LocalSetupPhase.BRANCH_REVIEW) {
                actual.prepareOriginalBranch(names.getString("branch_name"))
            }
            val branch = actual.state.value.branchReview ?: stop("actual_branch_review_missing")
            require(branch.branchName == names.getString("branch_name") && branch.organizationId == review.organizationId &&
                branch.companyId == review.companyId && branch.protection == protection && branch.rootFingerprint == review.rootFingerprint)
            event("direct-original-branch-review", JSONObject().put("review_id", branch.reviewId.value)
                .put("branch_id", branch.branchId.value).put("allocation_id", branch.allocationId.value)
                .put("installation_id", branch.installationId.value).put("device_id", branch.deviceId.value)
                .put("first_actor_id", branch.firstActorId.value))
            command(actual, "retain-original-preparation", LocalSetupPhase.ORIGINAL_PREPARATION_RETAINED) {
                actual.issueOriginalBranch(branch.reviewId, installer.copyOf())
            }
            command(actual, "prepare-original-native-target", LocalSetupPhase.ORIGINAL_TARGET_RETAINED) {
                actual.prepareOriginalNativeTarget()
            }
            command(actual, "open-original-first-account", LocalSetupPhase.FIRST_ACCOUNT_DETAILS) {
                actual.openOriginalFirstAccount()
            }
            val native = actual.state.value.native ?: stop("actual_original_native_coordinates_missing")
            require(native.organizationId == branch.organizationId && native.companyId == branch.companyId &&
                native.branchId == branch.branchId && native.installationId == branch.installationId &&
                native.deviceId == branch.deviceId && native.firstActorId == branch.firstActorId && native.protection == protection)
            val account = requestedAccount(native, binding.getJSONObject("account_configuration"),
                names.getString("employee_login"), diagnostic.getJSONArray("requested_grants"))
            val epoch = Revision(binding.getJSONObject("account_configuration").getLong("authority_epoch"))
            command(actual, "request-complete-first-account-review", LocalSetupPhase.FIRST_ACCOUNT_REVIEW) {
                actual.prepareFirstAccount(LocalSetupFirstAccountInput(account, epoch))
            }
            val full = actual.state.value.definitionReview ?: stop("actual_complete_definition_review_missing")
            val definition = full.snapshot.definition
            val reviewed = definition.firstAccount
            require(full.headLogin == names.getString("head_login") && definition.authorityEpoch == epoch)
            require(accountJson(reviewed).toString() == accountJson(account).toString())
            val coordinates = definition.allocation.coordinates
            require(coordinates.scope == account.policy.scope && coordinates.firstActorId == native.firstActorId &&
                coordinates.deviceId == native.deviceId && coordinates.installationId == native.installationId)
            val admission = definition.masterAdmission
            require(admission.scope == account.policy.scope && admission.deviceId == native.deviceId &&
                admission.revision == Revision(0) && admission.admitted)
            event("direct-complete-definition-request-review-matched", JSONObject().put("review_id", full.reviewId.value)
                .put("definition_digest", full.snapshot.definitionDigest.value)
                .put("original_request_id", definition.originalRequestId.value).put("account", accountJson(reviewed)))
            // The native owner, not this review ID or a Boolean, must authenticate the actual
            // separately established head and generate its real installation approvals/SQL.
            command(actual, "install-original-with-real-head-authentication", LocalSetupPhase.INSTALLATION_RETAINED,
                allowedProblem = LocalSetupProblem.RUNTIME_PUBLICATION_HELD) {
                actual.installFirstAccount(full.reviewId, head.copyOf(), employee.copyOf())
            }
            val installed = actual.state.value
            val receipt = installed.receipt ?: stop("actual_original_installation_receipt_missing")
            event("direct-original-installation-receipt", JSONObject().put("original_request_id", receipt.originalRequestId.value)
                .put("issued_attempt_id", receipt.issuedAttemptId.value).put("installation_id", receipt.installationId.value)
                .put("definition_digest", receipt.definitionDigest).put("receipt_digest", receipt.receiptDigest)
                .put("credit", "EXPLORATORY_NOT_ACCEPTANCE"))
            if (!installed.firstClientEnrollmentAvailable) stop("actual_original_first_client_enrollment_not_available")
            command(actual, "enroll-original-client-once", LocalSetupPhase.INSTALLATION_RETAINED) {
                actual.enrollOriginalLocalClient()
            }
            if (!actual.state.value.localClientConnected) stop("original_native_client_not_published")
            event("direct-native-setup-completed", JSONObject().put("credit", "EXPLORATORY_NOT_ACCEPTANCE")
                .put("layer", "L2_L3_PRODUCTION_INTEGRATION_NOT_L4_UI").put("employee_login_performed", false))
        } finally {
            instrumentation.runOnMainSync {
                try { controller?.lockPresentation() } finally {
                    if (bound) activity.unbindService(connection)
                    attached = false
                }
            }
            // Presentation detach only. Never retire/stop/replace the retained production owner.
        }
    }

    private suspend fun command(controller: LocalSetupController, label: String, expected: LocalSetupPhase,
        allowedProblem: LocalSetupProblem? = null, action: () -> Unit) {
        if (!attached) stop("actual_setup_service_detached_before:$label")
        event("direct-setup-command:$label", JSONObject().put("invocation_count", 1).put("layer", "L2_L3_NOT_L4"))
        instrumentation.runOnMainSync { action() }
        var previous = ""
        try {
            withTimeout(300000) {
                while (true) {
                    if (!attached) stop("actual_setup_service_detached_during:$label")
                    val state = controller.state.value
                    val snapshot = stateJson(state)
                    if (snapshot.toString() != previous) {
                        event("direct-setup-state:$label", snapshot)
                        previous = snapshot.toString()
                    }
                    if (state.work == null) {
                        if (state.locked || state.phase != expected || (state.problem != null && state.problem != allowedProblem))
                            stop("actual_native_setup_blocked:$label:${state.phase}:${state.problem}:${state.nativeProblem}")
                        return@withTimeout
                    }
                    delay(150)
                }
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            stop("native_setup_timeout_original_preserved_no_retry:$label")
        }
    }

    private fun requestedAccount(native: LocalSetupNativeView, config: JSONObject, login: String,
        requested: JSONArray): LocalAccountProvisioning {
        require(config.getString("approval_policy") == "DISABLED" && config.getJSONArray("self_approval_actions").length() == 0)
        val scope = BranchScope(native.organizationId, native.companyId, native.branchId)
        val grants = (0 until requested.length()).map { index ->
            val grant = requested.getJSONObject(index)
            require(grant.getString("scope") == "BRANCH" && grant.getString("effect") == "ALLOW" &&
                grant.getString("owner_access") == "OWN_ONLY" && grant.getBoolean("named_first_employee"))
            val action = SecurityAction.valueOf(grant.getString("action"))
            require(action !in setOf(SecurityAction.COMPANY_STRUCTURE, SecurityAction.COMPANY_PEOPLE,
                SecurityAction.COMPANY_CATALOG, SecurityAction.COMPANY_POLICY, SecurityAction.COMPANY_REPORT,
                SecurityAction.DEVICE_STATUS, SecurityAction.MASTER_COMMIT, SecurityAction.CENTRAL_INGESTION))
            val amount = if (grant.isNull("maximum_amount_minor")) null else Money(Currency.EGP, grant.getString("maximum_amount_minor").toLong())
            val percentage = if (grant.isNull("maximum_percentage_bps")) null else grant.getInt("maximum_percentage_bps")
            val unlimited = if (grant.getBoolean("explicit_no_ceiling")) NoMonetaryCeiling(Currency.EGP) else null
            val limits = PermissionLimits(amount, percentage, unlimited)
            if (action.requiredLimits != RequiredLimits.NONE) require(amount != null || unlimited != null)
            if (action.requiredLimits == RequiredLimits.AMOUNT_AND_PERCENTAGE) require(percentage != null)
            PermissionGrant(Permission(action, PermissionVerb.valueOf(grant.getString("verb"))), scope,
                GrantEffect.ALLOW, limits, OwnerAccess.OWN_ONLY, native.firstActorId)
        }
        require(grants.map { it.permission }.distinct().size == grants.size)
        val policy = ActivatedLocalPolicy(scope, native.firstActorId, Revision(0), grants,
            LocalSessionPolicy(config.getInt("maximum_concurrent_sessions")), ThrottlePolicy(config.getInt("free_failed_attempts"),
                config.getLong("initial_delay_ms"), config.getLong("maximum_delay_ms"), config.getLong("attempt_timeout_ms")), null)
        return LocalAccountProvisioning(native.firstActorId, LocalLoginIdentifier(login), policy,
            LocalTokenPolicy(config.getLong("access_lifetime_ms"), config.getLong("work_lifetime_ms")), setOf(native.deviceId))
    }

    private fun accountJson(account: LocalAccountProvisioning): JSONObject {
        val policy = account.policy
        return JSONObject().put("actor_id", account.actorId.value).put("login", account.login.value)
            .put("organization_id", policy.scope.organizationId.value).put("company_id", policy.scope.companyId.value)
            .put("branch_id", policy.scope.branchId.value).put("policy_revision", policy.revision.value)
            .put("admitted_device_ids", JSONArray(account.admittedDeviceIds.map { it.value }.sorted()))
            .put("maximum_concurrent_sessions", policy.sessionPolicy.maximumConcurrentSessions)
            .put("access_lifetime_ms", account.tokenPolicy.accessLifetimeMillis).put("work_lifetime_ms", account.tokenPolicy.workLifetimeMillis)
            .put("free_failed_attempts", policy.throttlePolicy.freeFailures).put("initial_delay_ms", policy.throttlePolicy.initialDelayMillis)
            .put("maximum_delay_ms", policy.throttlePolicy.maximumDelayMillis).put("attempt_timeout_ms", policy.throttlePolicy.attemptTimeoutMillis)
            .put("approval_policy", if (policy.approvalPolicy == null) "DISABLED" else "UNEXPECTED")
            .put("grants", JSONArray(policy.grants.map { grant -> JSONObject().put("action", grant.permission.action.name)
                .put("verb", grant.permission.verb.name).put("effect", grant.effect.name).put("owner_access", grant.ownerAccess.name)
                .put("organization_id", grant.scope.organizationId.value).put("company_id", grant.scope.companyId.value)
                .put("branch_id", (grant.scope as? BranchScope)?.branchId?.value).put("named_subject_id", grant.namedSubjectId?.value)
                .put("maximum_amount_minor", grant.limits.maximumAmount?.minor?.toString())
                .put("maximum_amount_currency", grant.limits.maximumAmount?.currency?.name)
                .put("maximum_percentage_bps", grant.limits.maximumPercentageBasisPoints)
                .put("no_ceiling_currency", grant.limits.noMonetaryCeiling?.currency?.name)
                .put("target_ids", grant.targetIds?.let { JSONArray(it.map { id -> id.value }.sorted()) })
                .put("delegation_ceiling", if (grant.delegationCeiling == null) "ABSENT" else "UNEXPECTED") }))
    }

    private fun stateJson(state: LocalSetupView): JSONObject = JSONObject().put("phase", state.phase.name)
        .put("work", state.work?.name).put("locked", state.locked).put("problem", state.problem?.name)
        .put("native_problem", state.nativeProblem?.name).put("company_review_present", state.companyReview != null)
        .put("definition_review_present", state.definitionReview != null).put("receipt_present", state.receipt != null)
        .put("local_client_connected", state.localClientConnected).put("first_client_enrollment_available", state.firstClientEnrollmentAvailable)
        .put("first_client_enrollment_continuation_available", state.firstClientEnrollmentContinuationAvailable)

    private fun stop(code: String): Nothing = throw DiagnosticStopped(code)
    internal class DiagnosticStopped(val code: String) : RuntimeException()
}
