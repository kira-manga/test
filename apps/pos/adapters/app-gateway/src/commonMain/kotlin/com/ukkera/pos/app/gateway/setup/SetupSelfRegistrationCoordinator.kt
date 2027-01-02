package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.LocalEnrollmentResult
import com.ukkera.pos.app.LocalText
import com.ukkera.pos.app.setup.LocalBranchOperatingMode
import com.ukkera.pos.app.setup.LocalBranchRegistrationInfoV1
import com.ukkera.pos.app.setup.LocalBusinessType
import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.app.setup.LocalPendingEmployeeRegistrationView
import com.ukkera.pos.app.setup.LocalSelfRegistrationStatus
import com.ukkera.pos.app.setup.LocalSetupPhase
import com.ukkera.pos.app.setup.LocalSetupProblem
import com.ukkera.pos.app.setup.LocalSetupView
import com.ukkera.pos.app.setup.LocalSetupWork
import com.ukkera.pos.diagnostics.PosDiag
import com.ukkera.pos.rpc.LocalRpcBranchInfoResponse
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationHandler
import com.ukkera.pos.rpc.LocalRpcSelfRegistrationStatusResponse
import com.ukkera.pos.security.LocalCompanyAuthorityResult
import com.ukkera.pos.security.LocalEmployeeEnrollmentPhase
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.NativeEmployeeClientJournalAction
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.SelfOwnedAllocationCoordinatesV1
import com.ukkera.pos.security.SelfOwnedInstallationFailureV1
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/**
 * Owns paired-device employee self-registration on both Master ([LocalRpcSelfRegistrationHandler],
 * pending queue, TTL expiry, 1-click custody approval/rejection) and Client (remote branch metadata
 * fetch, submission, status polling) for [LocalSetupCoordinator].
 */
internal class SetupSelfRegistrationCoordinator(
    private val gate: LocalSetupMonitor,
    private val scope: CoroutineScope,
    private val employeeSetupIntents: LocalEmployeeSetupIntents,
    private val quickStore: SetupQuickStoreCoordinator,
    private val isRetiringLocked: () -> Boolean,
    private val currentViewLocked: () -> LocalSetupView,
    private val elapsedOrNull: () -> Long?,
    private val activeLocalClientLocked: () -> LocalSetupClient?,
    private val activeTargetBranchNameLocked: () -> String?,
    private val connectedLanClientLocked: () -> ConnectedLanClientHandle?,
    private val requireEmployeeTargetContextLocked: () -> EmployeeTargetContext,
    private val publishLocked: () -> Unit,
    private val problemLocked: (LocalSetupProblem) -> Unit,
    private val start: (LocalSetupWork, Set<LocalSetupPhase>, () -> SetupOperation) -> Unit,
    private val employeeOpenPhases: Set<LocalSetupPhase>,
    private val managerAuthVerifier: (suspend (SecurityAction, LocalSetupManagerCredentials?) -> Boolean)? = null,
    private val pollIntervalMillis: Long = SELF_REGISTRATION_POLL_INTERVAL_MILLIS,
    private val onEmployeeCreated: suspend (com.ukkera.pos.security.BranchScope, DomainId, Boolean) -> Boolean = { _, _, _ -> true },
    private val operatingModeLocked: () -> LocalBranchOperatingMode = { LocalBranchOperatingMode.TEAM },
) {
    internal class ConnectedLanClientHandle(
        val client: LocalSetupLanClient,
        val retainedScope: CoroutineScope,
        val isStillCurrentLocked: () -> Boolean,
    )

    internal class EmployeeTargetContext(
        val client: LocalSetupClient,
        val coordinates: SelfOwnedAllocationCoordinatesV1,
    )

    private class PendingSelfRegistrationRecord(
        var view: LocalPendingEmployeeRegistrationView,
        var password: CharArray?,
        val sourceDeviceId: DomainId? = null,
        val createdAtElapsedMillis: Long? = null,
        var retainedIdentity: LocalEmployeeSetupIntents.Identity? = null,
    ) {
        fun clearSecret() {
            password?.fill('\u0000')
            password = null
        }
    }

    private val pendingSelfRegistrations = LinkedHashMap<DomainId, PendingSelfRegistrationRecord>()
    private var clientRemoteBranchInfo: LocalBranchRegistrationInfoV1? = null
    private var clientSelfRegStatus: LocalSelfRegistrationStatus? = null
    private var clientSelfRegError: LocalText? = null
    private var clientSelfRegPollJob: Job? = null
    private var clientBranchInfoJob: Job? = null
    private var ttlSweeperJob: Job? = null

    fun pendingViewsLocked(): List<LocalPendingEmployeeRegistrationView> =
        pendingSelfRegistrations.values.map { it.view }

    internal fun copyPendingPasswordForTest(requestId: DomainId): CharArray? =
        withSetupLock(gate) { pendingSelfRegistrations[requestId]?.password?.copyOf() }

    fun clientRemoteBranchInfoLocked(): LocalBranchRegistrationInfoV1? = clientRemoteBranchInfo

    fun clientStatusLocked(): LocalSelfRegistrationStatus? = clientSelfRegStatus

    fun clientErrorLocked(): LocalText? = clientSelfRegError

    fun clearClientStateLocked() {
        clientSelfRegPollJob?.cancel()
        clientSelfRegPollJob = null
        clientBranchInfoJob?.cancel()
        clientBranchInfoJob = null
        clientRemoteBranchInfo = null
        clientSelfRegStatus = null
        clientSelfRegError = null
    }

    fun hasPendingLoginLocked(login: String): Boolean {
        pruneExpiredSelfRegistrationsLocked(elapsedOrNull())
        return pendingSelfRegistrations.values.any {
            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                it.view.login.equals(login, ignoreCase = true)
        }
    }

    fun clearOnRetirementLocked() {
        clientSelfRegPollJob?.cancel()
        clientSelfRegPollJob = null
        clientBranchInfoJob?.cancel()
        clientBranchInfoJob = null
        ttlSweeperJob?.cancel()
        ttlSweeperJob = null
        clientRemoteBranchInfo = null
        pendingSelfRegistrations.values.forEach { it.clearSecret() }
        pendingSelfRegistrations.clear()
    }

    private fun ensureTtlSweeperLocked() {
        if (ttlSweeperJob?.isActive == true || isRetiringLocked()) return
        ttlSweeperJob = scope.launch {
            while (true) {
                delay(SELF_REGISTRATION_SWEEP_INTERVAL_MILLIS)
                val keepRunning = withSetupLock(gate) {
                    if (isRetiringLocked()) {
                        ttlSweeperJob = null
                        return@withSetupLock false
                    }
                    val expiredAny = pruneExpiredSelfRegistrationsLocked(elapsedOrNull())
                    if (expiredAny) publishLocked()
                    val stillPending = pendingSelfRegistrations.values.any {
                        it.view.status == LocalSelfRegistrationStatus.PENDING
                    }
                    if (!stillPending) ttlSweeperJob = null
                    stillPending
                }
                if (!keepRunning) break
            }
        }
    }

    private fun pruneExpiredSelfRegistrationsLocked(nowMillis: Long?): Boolean {
        var expiredAny = false
        if (nowMillis != null) {
            for (record in pendingSelfRegistrations.values) {
                val created = record.createdAtElapsedMillis
                if (record.view.status == LocalSelfRegistrationStatus.PENDING &&
                    created != null &&
                    nowMillis - created >= SELF_REGISTRATION_TTL_MILLIS
                ) {
                    record.clearSecret()
                    record.retainedIdentity = null
                    record.view = record.view.copy(status = LocalSelfRegistrationStatus.EXPIRED)
                    if (record.sourceDeviceId == null && clientSelfRegStatus == LocalSelfRegistrationStatus.PENDING) {
                        clientSelfRegStatus = LocalSelfRegistrationStatus.EXPIRED
                    }
                    expiredAny = true
                }
            }
        }
        // Evict oldest terminal entries once total map size exceeds bounded cap.
        while (pendingSelfRegistrations.size > MAX_TOTAL_SELF_REGISTRATIONS) {
            val oldestTerminal = pendingSelfRegistrations.entries.firstOrNull {
                it.value.view.status != LocalSelfRegistrationStatus.PENDING
            } ?: break
            oldestTerminal.value.clearSecret()
            pendingSelfRegistrations.remove(oldestTerminal.key)
        }
        return expiredAny
    }

    fun buildMasterSelfRegistrationHandler(): LocalRpcSelfRegistrationHandler =
        object : LocalRpcSelfRegistrationHandler {
            override fun branchInfo(sourceDeviceId: DomainId): LocalRpcBranchInfoResponse? {
                quickStore.ensureQuickProfileCacheLoadedUnlocked()
                return withSetupLock(gate) {
                    // Paired Clients authenticated over mTLS must always be able to fetch branch
                    // metadata for Register Account, even when the Master UI window is closed or
                    // setup presentation is locked (`view.locked == true`).
                    if (isRetiringLocked()) {
                        PosDiag.warn("setup.self_reg", "branch_info_retiring", fields = mapOf("deviceId" to sourceDeviceId.value))
                        return@withSetupLock null
                    }
                    val view = currentViewLocked()
                    val quickProfile = quickStore.readQuickProfileCachedLocked()
                    val branchName = quickProfile?.branchName
                        ?: view.native?.branchName
                        ?: activeTargetBranchNameLocked()
                    if (branchName.isNullOrBlank()) {
                        PosDiag.warn(
                            component = "setup.self_reg",
                            event = "branch_info_no_name",
                            fields = mapOf(
                                "deviceId" to sourceDeviceId.value,
                                "locked" to view.locked.toString(),
                                "hasQuickProfile" to (quickProfile != null).toString(),
                                "hasNativeView" to (view.native != null).toString(),
                            ),
                        )
                        return@withSetupLock null
                    }
                    val companyName = view.company?.companyName ?: quickProfile?.branchName ?: branchName
                    LocalRpcBranchInfoResponse(
                        companyName = companyName,
                        branchName = branchName,
                        businessType = (quickProfile?.businessType ?: LocalBusinessType.RETAIL).name,
                        currencyCode = quickProfile?.currencyCode ?: "EGP",
                    )
                }
            }

            override suspend fun submitRegistration(
                sourceDeviceId: DomainId,
                requestId: DomainId,
                displayName: String,
                login: String,
                passwordCopy: CharArray,
                requestedRole: String,
                requestedActions: List<String>,
                sourceDeviceName: String,
            ): LocalRpcSelfRegistrationStatusResponse? {
                var ownedPassword: CharArray? = passwordCopy.copyOf()
                passwordCopy.fill('\u0000')
                return try {
                    quickStore.ensureQuickProfileCacheLoadedUnlocked()
                    if (withSetupLock(gate) { operatingModeLocked() == LocalBranchOperatingMode.SOLO }) {
                        ownedPassword?.fill('\u0000')
                        ownedPassword = null
                        PosDiag.info(
                            component = "setup.self_reg",
                            event = "submit_refused_solo_mode",
                            fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                        )
                        return LocalRpcSelfRegistrationStatusResponse(
                            requestId = requestId.value,
                            status = LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE.name,
                        )
                    }
                    val cleanLogin = login.trim().lowercase()
                    val cleanName = displayName.trim()
                    val role = runCatching { LocalEmployeeRolePreset.valueOf(requestedRole) }.getOrNull()
                        ?: run {
                            PosDiag.warn(
                                component = "setup.self_reg",
                                event = "submit_rejected_invalid_role",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return null
                        }
                    val parsedActions = if (requestedActions.isEmpty()) {
                        defaultActionsForRolePreset(role)
                    } else {
                        val actions = LinkedHashSet<SecurityAction>(requestedActions.size)
                        for (rawAction in requestedActions) {
                            val parsed = runCatching { SecurityAction.valueOf(rawAction) }.getOrNull()
                            if (parsed == null || parsed !in ALL_SUPER_USER_LOCAL_ACTIONS) {
                                PosDiag.warn(
                                    component = "setup.self_reg",
                                    event = "submit_rejected_invalid_action",
                                    fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                                )
                                return null
                            }
                            actions.add(parsed)
                        }
                        actions
                    }
                    val loginId = runCatching { LocalLoginIdentifier(cleanLogin) }.getOrNull()
                    if (cleanName.isBlank() || loginId == null || !Regex("[a-z][a-z0-9._-]{2,63}").matches(cleanLogin) ||
                        !isValidNonZeroPassword(ownedPassword)
                    ) {
                        return null
                    }
                    val now = elapsedOrNull()
                    // Check idempotent retry / active PENDING conflict under `gate` BEFORE checking
                    // Master Room so an idempotent retry of an already-APPROVED requestId still
                    // returns APPROVED instead of USERNAME_TAKEN, and duplicate PENDING fails fast.
                    val preCheck = withSetupLock(gate) {
                        if (isRetiringLocked()) return@withSetupLock Pair<LocalRpcSelfRegistrationStatusResponse?, LocalSetupClient?>(null, null)
                        pruneExpiredSelfRegistrationsLocked(now)
                        val existing = pendingSelfRegistrations[requestId]
                        if (existing != null) {
                            if (existing.sourceDeviceId != sourceDeviceId) {
                                return@withSetupLock Pair(null, null)
                            }
                            return@withSetupLock Pair(
                                LocalRpcSelfRegistrationStatusResponse(
                                    requestId = requestId.value,
                                    status = existing.view.status.name,
                                ),
                                null,
                            )
                        }
                        val duplicatePending = pendingSelfRegistrations.values.any {
                            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                                it.view.login.equals(cleanLogin, ignoreCase = true)
                        }
                        if (duplicatePending) {
                            PosDiag.info(
                                component = "setup.self_reg",
                                event = "submit_rejected_username_taken_pending",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return@withSetupLock Pair(
                                LocalRpcSelfRegistrationStatusResponse(
                                    requestId = requestId.value,
                                    status = LocalSelfRegistrationStatus.USERNAME_TAKEN.name,
                                ),
                                null,
                            )
                        }
                        val activeClient = activeLocalClientLocked()
                        Pair(null, activeClient)
                    }
                    if (preCheck.first != null) return preCheck.first
                    if (preCheck.second == null && withSetupLock(gate) { isRetiringLocked() || pendingSelfRegistrations[requestId] != null }) {
                        return null
                    }
                    val activeClient = preCheck.second
                    if (activeClient != null) {
                        val takenInMaster = try {
                            activeClient.isEmployeeLoginTaken(loginId)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            PosDiag.warn(
                                component = "setup.self_reg",
                                event = "submit_login_check_failed",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                                error = failure,
                            )
                            return null
                        }
                        if (takenInMaster == null) {
                            PosDiag.warn(
                                component = "setup.self_reg",
                                event = "submit_login_check_unavailable",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return null
                        }
                        if (takenInMaster) {
                            PosDiag.info(
                                component = "setup.self_reg",
                                event = "submit_rejected_username_taken_db",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return LocalRpcSelfRegistrationStatusResponse(
                                requestId = requestId.value,
                                status = LocalSelfRegistrationStatus.USERNAME_TAKEN.name,
                            )
                        }
                    }
                    val insertNow = elapsedOrNull()
                    withSetupLock(gate) {
                        if (isRetiringLocked()) return@withSetupLock null
                        pruneExpiredSelfRegistrationsLocked(insertNow)
                        val existing = pendingSelfRegistrations[requestId]
                        if (existing != null) {
                            if (existing.sourceDeviceId != sourceDeviceId) return@withSetupLock null
                            return@withSetupLock LocalRpcSelfRegistrationStatusResponse(
                                requestId = requestId.value,
                                status = existing.view.status.name,
                            )
                        }
                        val duplicatePending = pendingSelfRegistrations.values.any {
                            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                                it.view.login.equals(cleanLogin, ignoreCase = true)
                        }
                        if (duplicatePending) {
                            PosDiag.info(
                                component = "setup.self_reg",
                                event = "submit_rejected_username_taken_pending",
                                fields = mapOf("requestId" to requestId.value, "deviceId" to sourceDeviceId.value),
                            )
                            return@withSetupLock LocalRpcSelfRegistrationStatusResponse(
                                requestId = requestId.value,
                                status = LocalSelfRegistrationStatus.USERNAME_TAKEN.name,
                            )
                        }
                        val activePendingCount = pendingSelfRegistrations.values.count {
                            it.view.status == LocalSelfRegistrationStatus.PENDING
                        }
                        if (activePendingCount >= MAX_PENDING_SELF_REGISTRATIONS) return@withSetupLock null
                        val handoffPassword = ownedPassword
                        ownedPassword = null
                        pendingSelfRegistrations[requestId] = PendingSelfRegistrationRecord(
                            view = LocalPendingEmployeeRegistrationView(
                                requestId = requestId,
                                login = cleanLogin,
                                displayName = cleanName,
                                requestedRole = role,
                                requestedActions = parsedActions,
                                sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                                status = LocalSelfRegistrationStatus.PENDING,
                            ),
                            password = handoffPassword,
                            sourceDeviceId = sourceDeviceId,
                            createdAtElapsedMillis = insertNow,
                        )
                        pruneExpiredSelfRegistrationsLocked(insertNow)
                        ensureTtlSweeperLocked()
                        publishLocked()
                        LocalRpcSelfRegistrationStatusResponse(
                            requestId = requestId.value,
                            status = LocalSelfRegistrationStatus.PENDING.name,
                        )
                    }
                } finally {
                    ownedPassword?.fill('\u0000')
                }
            }

            override fun queryRegistrationStatus(
                sourceDeviceId: DomainId,
                requestId: DomainId,
            ): LocalRpcSelfRegistrationStatusResponse? {
                quickStore.ensureQuickProfileCacheLoadedUnlocked()
                val now = elapsedOrNull()
                return withSetupLock(gate) {
                    if (isRetiringLocked()) return@withSetupLock null
                    pruneExpiredSelfRegistrationsLocked(now)
                    val rec = pendingSelfRegistrations[requestId]
                    if (rec != null && rec.sourceDeviceId != sourceDeviceId) return@withSetupLock null
                    if (rec != null && rec.view.status != LocalSelfRegistrationStatus.PENDING) {
                        return@withSetupLock LocalRpcSelfRegistrationStatusResponse(
                            requestId = requestId.value,
                            status = rec.view.status.name,
                        )
                    }
                    if (operatingModeLocked() == LocalBranchOperatingMode.SOLO) {
                        return@withSetupLock LocalRpcSelfRegistrationStatusResponse(
                            requestId = requestId.value,
                            status = LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE.name,
                        )
                    }
                    if (rec == null) return@withSetupLock null
                    LocalRpcSelfRegistrationStatusResponse(
                        requestId = requestId.value,
                        status = rec.view.status.name,
                    )
                }
            }
        }

    fun fetchRemoteBranchInfoLocked(
        client: LocalSetupLanClient,
        retainedScope: CoroutineScope,
        isCurrentAttachmentLocked: () -> Boolean,
    ) {
        clientBranchInfoJob?.cancel()
        clientBranchInfoJob = retainedScope.launch {
            val info = runCatching { client.fetchSelfRegistrationBranchInfo() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            if (info != null) {
                withSetupLock(gate) {
                    if (!isRetiringLocked() && isCurrentAttachmentLocked()) {
                        clientRemoteBranchInfo = info
                        publishLocked()
                    }
                }
            }
        }
    }

    fun submitClientEmployeeRegistration(
        displayName: String,
        login: String,
        password: CharArray,
        requestedRole: LocalEmployeeRolePreset,
        requestedActions: Set<SecurityAction>,
        sourceDeviceName: String,
    ) {
        val ownedPassword = password.copyOf()
        password.fill('\u0000')
        val cleanLogin = login.trim().lowercase()
        val cleanName = displayName.trim()
        if (cleanName.isBlank() || !Regex("[a-z][a-z0-9._-]{2,63}").matches(cleanLogin) ||
            !isValidNonZeroPassword(ownedPassword)
        ) {
            ownedPassword.fill('\u0000')
            withSetupLock(gate) {
                clientSelfRegError = LocalText(
                    "Enter a valid name, username (3+ lowercase letters/digits), and password (4+ characters).",
                    "أدخل اسمًا صحيحًا واسم مستخدم (3 أحرف صغيرة/أرقام على الأقل) وكلمة مرور (4 أحرف على الأقل).",
                )
                publishLocked()
            }
            return
        }
        val effectiveActions = requestedActions
            .filterTo(LinkedHashSet()) { it in ALL_SUPER_USER_LOCAL_ACTIONS }
            .ifEmpty { defaultActionsForRolePreset(requestedRole) }
        val requestId = DomainId.random()
        val connectedLanClient = withSetupLock(gate) { connectedLanClientLocked() }
        PosDiag.info(
            component = "setup.self_reg",
            event = "submit_start",
            fields = mapOf(
                "requestId" to requestId.value,
                "role" to requestedRole.name,
                "mode" to if (connectedLanClient != null) "lan_client" else "local_master",
            ),
        )
        if (connectedLanClient != null) {
            var remoteJobRef: Job? = null
            val remoteJob = connectedLanClient.retainedScope.launch(start = CoroutineStart.LAZY) {
                val submitted = try {
                    connectedLanClient.client.submitRemoteEmployeeRegistration(
                        requestId = requestId,
                        displayName = cleanName,
                        login = cleanLogin,
                        password = ownedPassword,
                        requestedRole = requestedRole,
                        requestedActions = effectiveActions,
                        sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                    )
                } finally {
                    ownedPassword.fill('\u0000')
                }
                if (submitted == null) {
                    PosDiag.warn(
                        component = "setup.self_reg",
                        event = "submit_remote_returned_null",
                        fields = mapOf("requestId" to requestId.value, "role" to requestedRole.name),
                    )
                    withSetupLock(gate) {
                        if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                            clientSelfRegStatus = null
                            clientSelfRegError = LocalText(
                                "Could not send registration to the Master right now. Check LAN connection and retry.",
                                "تعذّر إرسال طلب التسجيل إلى الجهاز الرئيسي الآن. تحقق من اتصال الشبكة المحلية وأعد المحاولة.",
                            )
                            publishLocked()
                        }
                    }
                    return@launch
                }
                if (submitted == LocalSelfRegistrationStatus.USERNAME_TAKEN) {
                    PosDiag.info(
                        component = "setup.self_reg",
                        event = "submit_remote_username_taken",
                        fields = mapOf("requestId" to requestId.value),
                    )
                    withSetupLock(gate) {
                        if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                            clientSelfRegStatus = null
                            clientSelfRegError = DUPLICATE_USERNAME_TEXT
                            publishLocked()
                        }
                    }
                    return@launch
                }
                if (submitted == LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE) {
                    PosDiag.info(
                        component = "setup.self_reg",
                        event = "submit_remote_solo_mode_active",
                        fields = mapOf("requestId" to requestId.value),
                    )
                    withSetupLock(gate) {
                        if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                            clientSelfRegStatus = LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE
                            clientSelfRegError = SOLO_MODE_ACTIVE_TEXT
                            publishLocked()
                        }
                    }
                    return@launch
                }
                withSetupLock(gate) {
                    if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                        clientSelfRegStatus = submitted
                        clientSelfRegError = null
                        publishLocked()
                    }
                }
                var currentStatus: LocalSelfRegistrationStatus = submitted
                val pollStartedAtMillis = elapsedOrNull()
                var pollElapsedFallbackMillis = 0L
                var consecutiveNotFoundPolls = 0
                var showingTransientReconnectNotice = false
                while (currentStatus == LocalSelfRegistrationStatus.PENDING) {
                    // Adaptive fast initial polling (500ms for first 30s when default interval is used)
                    // so Master approval appears on the client almost immediately (<500ms).
                    val currentStepDelay = if (pollIntervalMillis == SELF_REGISTRATION_POLL_INTERVAL_MILLIS &&
                        pollElapsedFallbackMillis < FAST_POLL_WINDOW_MILLIS
                    ) FAST_SELF_REGISTRATION_POLL_INTERVAL_MILLIS else pollIntervalMillis
                    delay(currentStepDelay)
                    pollElapsedFallbackMillis += currentStepDelay
                    val nowMillis = elapsedOrNull()
                    val timedOut = if (pollStartedAtMillis != null && nowMillis != null) {
                        nowMillis - pollStartedAtMillis >= SELF_REGISTRATION_TTL_MILLIS
                    } else {
                        pollElapsedFallbackMillis >= SELF_REGISTRATION_TTL_MILLIS
                    }
                    if (timedOut) {
                        PosDiag.warn(
                            component = "setup.self_reg",
                            event = "poll_remote_expired_ttl",
                            fields = mapOf("requestId" to requestId.value),
                        )
                        currentStatus = LocalSelfRegistrationStatus.EXPIRED
                        withSetupLock(gate) {
                            if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                                clientSelfRegStatus = LocalSelfRegistrationStatus.EXPIRED
                                clientSelfRegError = null
                                publishLocked()
                            }
                        }
                        break
                    }
                    val pollOutcome = runCatching {
                        connectedLanClient.client.queryRemoteEmployeeRegistrationStatusOutcome(requestId)
                    }.onFailure { if (it is CancellationException) throw it }
                        .getOrDefault(LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable)
                    when (pollOutcome) {
                        LocalRemoteSelfRegistrationPollOutcome.TransientUnavailable -> {
                            // Never count transient disconnect/reconnect/transport failures toward
                            // Master NOT_FOUND expiry — keep the pending registration alive while LAN recovers.
                            if (!showingTransientReconnectNotice) {
                                showingTransientReconnectNotice = true
                                PosDiag.info(
                                    component = "setup.self_reg",
                                    event = "poll_remote_transient_unavailable",
                                    fields = mapOf("requestId" to requestId.value),
                                )
                                withSetupLock(gate) {
                                    if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                                        clientSelfRegError = LocalText(
                                            "Connection to Master interrupted — reconnecting and retrying approval check...",
                                            "انقطع الاتصال بالجهاز الرئيسي — جارٍ إعادة الاتصال وإعادة فحص الموافقة...",
                                        )
                                        publishLocked()
                                    }
                                }
                            }
                            continue
                        }
                        LocalRemoteSelfRegistrationPollOutcome.NotFound -> {
                            consecutiveNotFoundPolls++
                            if (consecutiveNotFoundPolls >= MAX_CONSECUTIVE_NULL_POLLS) {
                                PosDiag.warn(
                                    component = "setup.self_reg",
                                    event = "poll_remote_expired_consecutive_nulls",
                                    fields = mapOf(
                                        "requestId" to requestId.value,
                                        "consecutiveNulls" to consecutiveNotFoundPolls.toString(),
                                    ),
                                )
                                currentStatus = LocalSelfRegistrationStatus.EXPIRED
                                withSetupLock(gate) {
                                    if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                                        clientSelfRegStatus = LocalSelfRegistrationStatus.EXPIRED
                                        clientSelfRegError = LocalText(
                                            "Registration request is no longer active on the Master (the Master may have restarted). Submit a new request to retry.",
                                            "لم يعد طلب التسجيل نشطًا على الجهاز الرئيسي (ربما أُعيد تشغيل الجهاز الرئيسي). أرسل طلبًا جديدًا للمحاولة مرة أخرى.",
                                        )
                                        publishLocked()
                                    }
                                }
                                break
                            }
                            continue
                        }
                        is LocalRemoteSelfRegistrationPollOutcome.Status -> {
                            val polled = pollOutcome.status
                            consecutiveNotFoundPolls = 0
                            val clearTransientNotice = showingTransientReconnectNotice
                            showingTransientReconnectNotice = false
                            if (polled != currentStatus || clearTransientNotice) {
                                currentStatus = polled
                                withSetupLock(gate) {
                                    if (!isRetiringLocked() && clientSelfRegPollJob === remoteJobRef) {
                                        if (polled == LocalSelfRegistrationStatus.USERNAME_TAKEN) {
                                            clientSelfRegStatus = null
                                            clientSelfRegError = DUPLICATE_USERNAME_TEXT
                                        } else if (polled == LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE) {
                                            clientSelfRegStatus = LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE
                                            clientSelfRegError = SOLO_MODE_ACTIVE_TEXT
                                        } else {
                                            clientSelfRegStatus = polled
                                            clientSelfRegError = null
                                        }
                                        publishLocked()
                                    }
                                }
                            }
                        }
                    }
                }
            }
            remoteJobRef = remoteJob
            remoteJob.invokeOnCompletion { ownedPassword.fill('\u0000') }
            val started = withSetupLock(gate) {
                if (isRetiringLocked() || !connectedLanClient.isStillCurrentLocked()) {
                    false
                } else {
                    clientSelfRegPollJob?.cancel()
                    clientSelfRegPollJob = remoteJob
                    clientSelfRegStatus = LocalSelfRegistrationStatus.PENDING
                    clientSelfRegError = null
                    publishLocked()
                    remoteJob.start()
                    true
                }
            }
            if (!started) {
                ownedPassword.fill('\u0000')
                remoteJob.cancel()
            }
            return
        }
        val localClient = withSetupLock(gate) { if (isRetiringLocked()) null else activeLocalClientLocked() }
        val loginId = runCatching { LocalLoginIdentifier(cleanLogin) }.getOrNull()
        if (localClient != null && loginId != null) {
            val handedOff = MutableStateFlow(false)
            var localJobRef: Job? = null
            val localJob = scope.launch(start = CoroutineStart.LAZY) {
                try {
                    val takenInDb = try {
                        localClient.isEmployeeLoginTaken(loginId)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Throwable) {
                        PosDiag.warn(
                            component = "setup.self_reg",
                            event = "local_submit_login_check_failed",
                            fields = mapOf("requestId" to requestId.value),
                            error = failure,
                        )
                        null
                    }
                    if (takenInDb == null) {
                        withSetupLock(gate) {
                            if (isRetiringLocked() || clientSelfRegPollJob !== localJobRef) return@withSetupLock
                            clientSelfRegPollJob = null
                            clientSelfRegStatus = null
                            clientSelfRegError = LocalText(
                                "Could not verify username availability right now. Please try again.",
                                "تعذّر التحقق من توفر اسم المستخدم الآن. يرجى المحاولة مرة أخرى.",
                            )
                            publishLocked()
                        }
                        return@launch
                    }
                    val now = elapsedOrNull()
                    withSetupLock(gate) {
                        if (isRetiringLocked() || clientSelfRegPollJob !== localJobRef) return@withSetupLock
                        clientSelfRegPollJob = null
                        pruneExpiredSelfRegistrationsLocked(now)
                        val duplicatePending = pendingSelfRegistrations.values.any {
                            it.view.status == LocalSelfRegistrationStatus.PENDING &&
                                it.view.login.equals(cleanLogin, ignoreCase = true)
                        }
                        if (takenInDb || duplicatePending) {
                            clientSelfRegStatus = null
                            clientSelfRegError = DUPLICATE_USERNAME_TEXT
                            publishLocked()
                            return@withSetupLock
                        }
                        val activePendingCount = pendingSelfRegistrations.values.count {
                            it.view.status == LocalSelfRegistrationStatus.PENDING
                        }
                        if (activePendingCount >= MAX_PENDING_SELF_REGISTRATIONS) {
                            clientSelfRegError = LocalText(
                                "Too many pending employee requests. Approve or reject an existing request first.",
                                "يوجد عدد كبير من طلبات تسجيل الموظفين المعلّقة. وافق على طلب حالي أو ارفضه أولاً.",
                            )
                            publishLocked()
                            return@withSetupLock
                        }
                        pendingSelfRegistrations[requestId] = PendingSelfRegistrationRecord(
                            view = LocalPendingEmployeeRegistrationView(
                                requestId = requestId,
                                login = cleanLogin,
                                displayName = cleanName,
                                requestedRole = requestedRole,
                                requestedActions = effectiveActions,
                                sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                                status = LocalSelfRegistrationStatus.PENDING,
                            ),
                            password = ownedPassword,
                            createdAtElapsedMillis = now,
                        )
                        handedOff.value = true
                        clientSelfRegStatus = LocalSelfRegistrationStatus.PENDING
                        clientSelfRegError = null
                        ensureTtlSweeperLocked()
                        publishLocked()
                    }
                } finally {
                    if (!handedOff.value) ownedPassword.fill('\u0000')
                }
            }
            localJobRef = localJob
            localJob.invokeOnCompletion {
                if (!handedOff.value) ownedPassword.fill('\u0000')
            }
            val started = withSetupLock(gate) {
                if (isRetiringLocked()) {
                    false
                } else {
                    clientSelfRegPollJob?.cancel()
                    clientSelfRegPollJob = localJob
                    clientSelfRegError = null
                    publishLocked()
                    localJob.start()
                    true
                }
            }
            if (!started) {
                ownedPassword.fill('\u0000')
                localJob.cancel()
            }
            return
        }
        val now = elapsedOrNull()
        withSetupLock(gate) {
            if (isRetiringLocked()) {
                ownedPassword.fill('\u0000')
                return@withSetupLock
            }
            pruneExpiredSelfRegistrationsLocked(now)
            val duplicatePending = pendingSelfRegistrations.values.any {
                it.view.status == LocalSelfRegistrationStatus.PENDING &&
                    it.view.login.equals(cleanLogin, ignoreCase = true)
            }
            if (duplicatePending) {
                ownedPassword.fill('\u0000')
                clientSelfRegStatus = null
                clientSelfRegError = DUPLICATE_USERNAME_TEXT
                publishLocked()
                return@withSetupLock
            }
            val activePendingCount = pendingSelfRegistrations.values.count {
                it.view.status == LocalSelfRegistrationStatus.PENDING
            }
            if (activePendingCount >= MAX_PENDING_SELF_REGISTRATIONS) {
                ownedPassword.fill('\u0000')
                clientSelfRegError = LocalText(
                    "Too many pending employee requests. Approve or reject an existing request first.",
                    "يوجد عدد كبير من طلبات تسجيل الموظفين المعلّقة. وافق على طلب حالي أو ارفضه أولاً.",
                )
                publishLocked()
                return@withSetupLock
            }
            pendingSelfRegistrations[requestId] = PendingSelfRegistrationRecord(
                view = LocalPendingEmployeeRegistrationView(
                    requestId = requestId,
                    login = cleanLogin,
                    displayName = cleanName,
                    requestedRole = requestedRole,
                    requestedActions = effectiveActions,
                    sourceDeviceName = sourceDeviceName.ifBlank { "Paired register" },
                    status = LocalSelfRegistrationStatus.PENDING,
                ),
                password = ownedPassword,
                createdAtElapsedMillis = now,
            )
            clientSelfRegStatus = LocalSelfRegistrationStatus.PENDING
            clientSelfRegError = null
            ensureTtlSweeperLocked()
            publishLocked()
        }
    }

    fun refreshPendingEmployeeRegistrations() {
        withSetupLock(gate) { publishLocked() }
    }

    fun clearClientEmployeeRegistration() {
        withSetupLock(gate) {
            if (clientSelfRegStatus == LocalSelfRegistrationStatus.REJECTED ||
                clientSelfRegStatus == LocalSelfRegistrationStatus.EXPIRED ||
                clientSelfRegStatus == LocalSelfRegistrationStatus.USERNAME_TAKEN ||
                clientSelfRegStatus == LocalSelfRegistrationStatus.SOLO_MODE_ACTIVE ||
                clientSelfRegError != null
            ) {
                clientSelfRegStatus = null
                clientSelfRegError = null
                PosDiag.info("setup.self_reg", "client_registration_cleared")
                publishLocked()
            }
        }
    }

    fun rejectPendingEmployeeRegistration(requestId: DomainId) {
        PosDiag.info("setup.self_reg", "pending_registration_rejected", correlationId = requestId.value)
        withSetupLock(gate) {
            val rec = pendingSelfRegistrations[requestId] ?: return@withSetupLock
            rec.clearSecret()
            rec.view = rec.view.copy(status = LocalSelfRegistrationStatus.REJECTED)
            if (rec.sourceDeviceId == null) clientSelfRegStatus = LocalSelfRegistrationStatus.REJECTED
            publishLocked()
        }
    }

    fun approvePendingEmployeeRegistration(
        requestId: DomainId,
        approvedActions: Set<SecurityAction>,
        managerCredentials: LocalSetupManagerCredentials? = null,
    ) {
        val verifier = managerAuthVerifier
        if (managerCredentials != null && verifier == null) {
            managerCredentials.clear()
            withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
            return
        }
        quickStore.ensureQuickProfileCacheLoadedUnlocked()
        val now = elapsedOrNull()
        val eligible = withSetupLock(gate) {
            pruneExpiredSelfRegistrationsLocked(now)
            val rec = pendingSelfRegistrations[requestId]
            rec != null && isValidNonZeroPassword(rec.password) && rec.view.status == LocalSelfRegistrationStatus.PENDING &&
                quickStore.hasHeadCustodyCachedLocked()
        }
        if (!eligible) {
            managerCredentials?.clear()
            withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
            return
        }
        try {
            start(LocalSetupWork.ENROLLING_EMPLOYEE_ACCOUNT, employeeOpenPhases) {
                val targetCtx = requireEmployeeTargetContextLocked()
                val client = targetCtx.client
                val material = targetCtx.coordinates
                val ownedCredentials = managerCredentials?.let {
                    LocalSetupManagerCredentials(it.login, it.copyPassword())
                }
                val headSecret = quickStore.readHeadSecretCopy()
                val recordAndPassword = withSetupLock(gate) {
                    pruneExpiredSelfRegistrationsLocked(elapsedOrNull())
                    val rec = pendingSelfRegistrations[requestId]
                    val pw = rec?.password?.copyOf()
                    if (rec != null && isValidNonZeroPassword(pw) && rec.view.status == LocalSelfRegistrationStatus.PENDING) {
                        rec to checkNotNull(pw)
                    } else {
                        pw?.fill('\u0000')
                        null
                    }
                }
                if (headSecret == null || recordAndPassword == null) {
                    if (headSecret == null) {
                        withSetupLock(gate) {
                            quickStore.markCustodyMissingLocked()
                            publishLocked()
                        }
                    }
                    headSecret?.fill('\u0000')
                    recordAndPassword?.second?.fill('\u0000')
                    ownedCredentials?.clear()
                    throw SetupOriginalRequired()
                }
                val (record, employeePassword) = recordAndPassword
                val finalActions = approvedActions
                    .filterTo(LinkedHashSet()) { it in ALL_SUPER_USER_LOCAL_ACTIONS }
                    .ifEmpty { record.view.requestedActions }
                setupOperation(
                    clear = {
                        headSecret.fill('\u0000')
                        employeePassword.fill('\u0000')
                        ownedCredentials?.clear()
                    },
                ) {
                    if (verifier != null) {
                        val authorized = try {
                            verifier(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION, ownedCredentials)
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: Throwable) {
                            PosDiag.warn(
                                component = "setup.self_reg",
                                event = "approve_manager_auth_failed",
                                fields = mapOf("requestId" to requestId.value),
                                error = failure,
                            )
                            false
                        }
                        if (!authorized) {
                            PosDiag.warn(
                                component = "setup.self_reg",
                                event = "approve_manager_auth_denied",
                                fields = mapOf("requestId" to requestId.value),
                            )
                            withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
                            return@setupOperation
                        }
                    }

                    suspend fun finalizeCreated(identity: LocalEmployeeSetupIntents.Identity) {
                        // Connect cohost employee intent journal when available (same-device Master+Register).
                        // Remote paired clients maintain their own client intent journal, and Master-only
                        // hosts may not have a cohost journal slot; never clobber READY -> ORIGINAL_UNRESOLVED
                        // after the authoritative employee account has already been created on the Master.
                        employeeSetupIntents.markJournalAttempt(identity)
                        val journalOk = try {
                            client.acquireEmployeeIntentJournal(
                                identity.requestId,
                                NativeEmployeeClientJournalAction.ENROLL_EMPLOYEE,
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (e: Exception) {
                            PosDiag.warn("setup.self_reg", "approve_journal_error", error = e, fields = mapOf("requestId" to requestId.value))
                            false
                        }
                        if (!journalOk) {
                            PosDiag.info(
                                "setup.self_reg",
                                "approve_cohost_journal_skipped",
                                fields = mapOf(
                                    "requestId" to requestId.value,
                                    "remoteSource" to (record.sourceDeviceId != null).toString(),
                                ),
                            )
                        }
                        employeeSetupIntents.markComplete(identity)
                        val needsCashCustody = com.ukkera.pos.app.gateway.actionsNeedCashCustody(finalActions)
                        val custodianProvisionedNow = onEmployeeCreated(
                            identity.scope,
                            identity.actorId,
                            needsCashCustody,
                        )
                        val custodianAwaitingOwnerSignIn = needsCashCustody && !custodianProvisionedNow
                        withSetupLock(gate) {
                            record.clearSecret()
                            record.retainedIdentity = null
                            record.view = record.view.copy(
                                requestedActions = finalActions,
                                status = LocalSelfRegistrationStatus.APPROVED,
                            )
                            if (record.sourceDeviceId == null) {
                                clientSelfRegStatus = LocalSelfRegistrationStatus.APPROVED
                                clientSelfRegError = null
                            }
                            publishLocked()
                        }
                        PosDiag.info(
                            "setup.self_reg",
                            "approved",
                            fields = mapOf(
                                "requestId" to requestId.value,
                                "role" to record.view.requestedRole.name,
                                "cohostJournal" to journalOk.toString(),
                                "custodianProvisionedNow" to custodianProvisionedNow.toString(),
                                "custodianAwaitingOwnerSignIn" to custodianAwaitingOwnerSignIn.toString(),
                            ),
                        )
                        if (custodianAwaitingOwnerSignIn) {
                            PosDiag.info(
                                "setup.self_reg",
                                "custodian_awaiting_owner_signin",
                                fields = mapOf(
                                    "requestId" to requestId.value,
                                    "hint" to "Cash drawer access will activate automatically when an Owner or Manager signs in on the Master.",
                                ),
                            )
                        }
                    }

                    fun finalizeRejected(identity: LocalEmployeeSetupIntents.Identity, problemName: String) {
                        employeeSetupIntents.markRejectedComplete(identity)
                        withSetupLock(gate) {
                            record.clearSecret()
                            record.retainedIdentity = null
                            record.view = record.view.copy(status = LocalSelfRegistrationStatus.REJECTED)
                            if (record.sourceDeviceId == null) {
                                clientSelfRegStatus = LocalSelfRegistrationStatus.REJECTED
                            }
                            publishLocked()
                        }
                        PosDiag.warn(
                            "setup.self_reg",
                            "rejected_by_master",
                            fields = mapOf(
                                "requestId" to requestId.value,
                                "problem" to problemName,
                            ),
                        )
                    }

                    // If a previous approval attempt stranded mid-flight (`Unresolved` / head fail),
                    // recover that exact retained identity via read-only lookup/phase recovery
                    // instead of allocating a fresh requestId and hitting `old.none { !it.complete }`.
                    val priorIdentity = withSetupLock(gate) { record.retainedIdentity }
                    if (priorIdentity != null) {
                        PosDiag.info(
                            component = "setup.self_reg",
                            event = "approve_recover_retained_identity",
                            fields = mapOf("requestId" to requestId.value, "enrollmentRequestId" to priorIdentity.requestId.value),
                        )
                        when (val lookup = client.lookupEmployeeEnrollment(priorIdentity.requestId)) {
                            LocalEnrollmentResult.Created -> {
                                finalizeCreated(priorIdentity)
                                return@setupOperation
                            }
                            is LocalEnrollmentResult.Rejected -> {
                                finalizeRejected(priorIdentity, lookup.problem.name)
                                return@setupOperation
                            }
                            LocalEnrollmentResult.Unresolved -> Unit
                        }
                        val ref = when (val retained = client.retainedEmployeeEnrollments()) {
                            is LocalCompanyAuthorityResult.Value ->
                                retained.value.singleOrNull { it.originalRequestId == priorIdentity.requestId }
                            is LocalCompanyAuthorityResult.Unavailable -> null
                        }
                        when (ref?.phase) {
                            LocalEmployeeEnrollmentPhase.PREPARED -> {
                                val reviewed = when (val rev = client.reviewEmployeeEnrollment(ref.originalActionId)) {
                                    is LocalCompanyAuthorityResult.Value -> rev.value
                                    is LocalCompanyAuthorityResult.Unavailable -> {
                                        withSetupLock(gate) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN) }
                                        return@setupOperation
                                    }
                                }
                                employeeSetupIntents.markHeadAttempt(priorIdentity)
                                when (client.approveEmployeeEnrollment(reviewed, reviewed.headLogin, headSecret)) {
                                    is LocalCompanyAuthorityResult.Value -> Unit
                                    is LocalCompanyAuthorityResult.Unavailable -> {
                                        withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
                                        return@setupOperation
                                    }
                                }
                                if (!isValidNonZeroPassword(employeePassword)) {
                                    PosDiag.warn("setup.self_reg", "approve_rejected_zeroed_password", fields = mapOf("requestId" to requestId.value))
                                    withSetupLock(gate) { problemLocked(LocalSetupProblem.INVALID_INPUT) }
                                    return@setupOperation
                                }
                                employeeSetupIntents.markPasswordAttempt(priorIdentity)
                                when (val enrollResult = client.enrollApprovedEmployee(priorIdentity.requestId, employeePassword)) {
                                    LocalEnrollmentResult.Created -> finalizeCreated(priorIdentity)
                                    is LocalEnrollmentResult.Rejected -> finalizeRejected(priorIdentity, enrollResult.problem.name)
                                    LocalEnrollmentResult.Unresolved -> {
                                        withSetupLock(gate) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN) }
                                    }
                                }
                                return@setupOperation
                            }
                            LocalEmployeeEnrollmentPhase.APPROVED -> {
                                if (!isValidNonZeroPassword(employeePassword)) {
                                    PosDiag.warn("setup.self_reg", "approve_rejected_zeroed_password", fields = mapOf("requestId" to requestId.value))
                                    withSetupLock(gate) { problemLocked(LocalSetupProblem.INVALID_INPUT) }
                                    return@setupOperation
                                }
                                employeeSetupIntents.markPasswordAttempt(priorIdentity)
                                when (val enrollResult = client.enrollApprovedEmployee(priorIdentity.requestId, employeePassword)) {
                                    LocalEnrollmentResult.Created -> finalizeCreated(priorIdentity)
                                    is LocalEnrollmentResult.Rejected -> finalizeRejected(priorIdentity, enrollResult.problem.name)
                                    LocalEnrollmentResult.Unresolved -> {
                                        withSetupLock(gate) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN) }
                                    }
                                }
                                return@setupOperation
                            }
                            LocalEmployeeEnrollmentPhase.CONSUMED -> {
                                finalizeCreated(priorIdentity)
                                return@setupOperation
                            }
                            LocalEmployeeEnrollmentPhase.REJECTED -> {
                                finalizeRejected(priorIdentity, "REJECTED")
                                return@setupOperation
                            }
                            else -> {
                                withSetupLock(gate) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN) }
                                return@setupOperation
                            }
                        }
                    }

                    val identity = LocalEmployeeSetupIntents.Identity(
                        material.installationId,
                        material.scope,
                        material.deviceId,
                        DomainId.random(),
                        DomainId.random(),
                    )
                    // Always observe the actual current admitted device set (Master + all paired Clients);
                    // retry briefly if the native slot is busy rather than silently falling back to a
                    // single-device set that would mismatch RoomSelfOwnedEmployeeEnrollments.prepare().
                    var observedAdmitted = client.currentAdmittedDeviceIds()?.takeIf { identity.deviceId in it }
                    var admittedRetries = 0
                    while (observedAdmitted == null && admittedRetries < 8) {
                        delay(100L)
                        observedAdmitted = client.currentAdmittedDeviceIds()?.takeIf { identity.deviceId in it }
                        admittedRetries++
                    }
                    val admittedDevices = observedAdmitted ?: run {
                        PosDiag.warn(
                            component = "setup.self_reg",
                            event = "approve_admitted_devices_unavailable",
                            fields = mapOf("requestId" to requestId.value, "retries" to admittedRetries.toString()),
                        )
                        withSetupLock(gate) { problemLocked(LocalSetupProblem.BUSY) }
                        return@setupOperation
                    }
                    val managerElevated = finalActions.contains(SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION) ||
                        finalActions.contains(SecurityAction.DEVICE_ADMINISTRATION) ||
                        finalActions.contains(SecurityAction.MASTER_LIFECYCLE)
                    val branchCurrency = withSetupLock(gate) {
                        quickStore.readQuickProfileCachedLocked()?.currencyCode
                    }?.let { code -> Currency.entries.firstOrNull { it.name == code } } ?: Currency.EGP
                    val account = buildEmployeeAccountProvisioning(
                        scope = material.scope,
                        actorId = identity.actorId,
                        admittedDeviceIds = admittedDevices,
                        login = record.view.login,
                        actions = finalActions,
                        ownerAccess = if (managerElevated) OwnerAccess.ANY_OWNER else OwnerAccess.OWN_ONLY,
                        enableSelfApproval = managerElevated,
                        enableDelegation = managerElevated,
                        employeeCreationConfiguration = if (managerElevated) {
                            defaultSuperUserEmployeeCreationConfiguration()
                        } else {
                            null
                        },
                        currency = branchCurrency,
                    )
                    // Pre-check duplicate username BEFORE prepareEmployeeEnrollment so a duplicate
                    // (including a race between two clients or an admin-created login) shows a clear
                    // USERNAME_ALREADY_EXISTS message, clears the pending request cleanly, and informs
                    // the polling Client to pick another username.
                    if (client.isEmployeeLoginTaken(account.login) == true) {
                        PosDiag.info(
                            component = "setup.self_reg",
                            event = "approve_rejected_username_taken",
                            fields = mapOf("requestId" to requestId.value),
                        )
                        withSetupLock(gate) {
                            record.clearSecret()
                            record.retainedIdentity = null
                            record.view = record.view.copy(status = LocalSelfRegistrationStatus.USERNAME_TAKEN)
                            if (record.sourceDeviceId == null) {
                                clientSelfRegStatus = null
                                clientSelfRegError = DUPLICATE_USERNAME_TEXT
                            }
                            problemLocked(LocalSetupProblem.USERNAME_ALREADY_EXISTS)
                        }
                        return@setupOperation
                    }
                    // Call native prepareEmployeeEnrollment BEFORE writing an irreversible incomplete
                    // UI intent file so a clean prepare refusal (e.g. duplicate username or busy slot)
                    // never strands LocalEmployeeSetupIntents in PREPARING or breaks INSTALLATION_RETAINED.
                    val action = when (val prep = client.prepareEmployeeEnrollment(identity.requestId, account)) {
                        is LocalCompanyAuthorityResult.Value -> prep.value
                        is LocalCompanyAuthorityResult.Unavailable -> {
                            val duplicateRace = prep.nativeReason != SelfOwnedInstallationFailureV1.BUSY &&
                                client.isEmployeeLoginTaken(account.login) == true
                            PosDiag.warn(
                                component = "setup.self_reg",
                                event = "approve_prepare_failed",
                                fields = mapOf(
                                    "requestId" to requestId.value,
                                    "reason" to prep.reason.name,
                                    "duplicateRace" to duplicateRace.toString(),
                                    "admittedCount" to admittedDevices.size.toString(),
                                ),
                            )
                            if (duplicateRace) {
                                withSetupLock(gate) {
                                    record.clearSecret()
                                    record.retainedIdentity = null
                                    record.view = record.view.copy(status = LocalSelfRegistrationStatus.USERNAME_TAKEN)
                                    if (record.sourceDeviceId == null) {
                                        clientSelfRegStatus = null
                                        clientSelfRegError = DUPLICATE_USERNAME_TEXT
                                    }
                                    problemLocked(LocalSetupProblem.USERNAME_ALREADY_EXISTS)
                                }
                                return@setupOperation
                            }
                            val problem = if (prep.nativeReason == SelfOwnedInstallationFailureV1.BUSY) {
                                LocalSetupProblem.BUSY
                            } else {
                                LocalSetupProblem.INVALID_INPUT
                            }
                            withSetupLock(gate) { problemLocked(problem) }
                            return@setupOperation
                        }
                    }
                    employeeSetupIntents.retainNativeOriginal(identity, action)
                    withSetupLock(gate) { record.retainedIdentity = identity }
                    employeeSetupIntents.markHeadAttempt(identity)
                    when (val approved = client.approveEmployeeEnrollment(action, action.headLogin, headSecret)) {
                        is LocalCompanyAuthorityResult.Value -> Unit
                        is LocalCompanyAuthorityResult.Unavailable -> {
                            PosDiag.warn(
                                "setup.self_reg",
                                "approve_head_failed",
                                fields = mapOf("requestId" to requestId.value, "reason" to approved.reason.name),
                            )
                            withSetupLock(gate) { problemLocked(LocalSetupProblem.AUTHENTICATION_REFUSED) }
                            return@setupOperation
                        }
                    }
                    if (!isValidNonZeroPassword(employeePassword)) {
                        PosDiag.warn("setup.self_reg", "approve_rejected_zeroed_password", fields = mapOf("requestId" to requestId.value))
                        withSetupLock(gate) { problemLocked(LocalSetupProblem.INVALID_INPUT) }
                        return@setupOperation
                    }
                    employeeSetupIntents.markPasswordAttempt(identity)
                    when (val enrollResult = client.enrollApprovedEmployee(identity.requestId, employeePassword)) {
                        LocalEnrollmentResult.Created -> finalizeCreated(identity)
                        is LocalEnrollmentResult.Rejected -> finalizeRejected(identity, enrollResult.problem.name)
                        LocalEnrollmentResult.Unresolved -> {
                            PosDiag.warn("setup.self_reg", "approve_unresolved", fields = mapOf("requestId" to requestId.value))
                            withSetupLock(gate) { problemLocked(LocalSetupProblem.STATE_UNCERTAIN) }
                        }
                    }
                }
            }
        } finally {
            managerCredentials?.clear()
        }
    }

    private companion object {
        fun isValidNonZeroPassword(password: CharArray?): Boolean =
            password != null && password.size in 4..256 && !password.all { it == '\u0000' }

        const val MAX_PENDING_SELF_REGISTRATIONS: Int = 16
        const val MAX_TOTAL_SELF_REGISTRATIONS: Int = 32
        const val SELF_REGISTRATION_TTL_MILLIS: Long = 30L * 60_000L
        const val SELF_REGISTRATION_SWEEP_INTERVAL_MILLIS: Long = 60_000L
        const val SELF_REGISTRATION_POLL_INTERVAL_MILLIS: Long = 1_500L
        const val FAST_SELF_REGISTRATION_POLL_INTERVAL_MILLIS: Long = 500L
        const val FAST_POLL_WINDOW_MILLIS: Long = 30_000L
        const val MAX_CONSECUTIVE_NULL_POLLS: Int = 5
        val DUPLICATE_USERNAME_TEXT: LocalText = LocalText(
            "This username is already taken. Choose a different username and try again.",
            "اسم المستخدم هذا مستخدم بالفعل. اختر اسم مستخدم آخر وأعد المحاولة.",
        )
        val SOLO_MODE_ACTIVE_TEXT: LocalText = LocalText(
            "This store is currently in Solo Mode (single device). Ask the store Owner to switch to Team / Multi-Device Mode in Settings → Store Mode.",
            "هذا المتجر يعمل حاليًا في الوضع الفردي (جهاز واحد). اطلب من مالك المتجر التبديل إلى وضع الفريق / متعدد الأجهزة من الإعدادات ← وضع المتجر.",
        )
    }
}
