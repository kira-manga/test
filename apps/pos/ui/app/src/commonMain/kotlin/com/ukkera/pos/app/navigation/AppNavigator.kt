package com.ukkera.pos.app.navigation

import androidx.navigation3.runtime.NavKey
import com.ukkera.pos.app.SessionDisplayContext
import com.ukkera.pos.app.LocalRetailPhysicalDenial
import com.ukkera.pos.app.LocalRetailPhysicalLifetime
import com.ukkera.pos.app.LocalSessionCleanup
import com.ukkera.pos.app.LocalSessionWorkspaceMode
import com.ukkera.pos.security.InteractiveSessionFence
import com.ukkera.pos.security.SessionFenceTicket
import com.ukkera.pos.types.DomainId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class NavigationEntry(val id: Long, val route: AppRoute) : NavKey

data class NavigationState(
    val root: SecurityRoot,
    val rootGeneration: Long,
    val revision: Long,
    val selectedArea: AppArea,
    val stacks: Map<AppArea, List<NavigationEntry>>,
    val attached: Boolean = true,
    val guard: LeaveGuard = LeaveGuard.CLEAN,
    val rootHasDraft: Boolean = false,
    val confirmation: LeaveConfirmation? = null,
    val structuralRevision: Long = revision,
) {
    val activeStack: List<NavigationEntry> get() = stacks.getValue(selectedArea)
    val activeEntry: NavigationEntry get() = activeStack.last()
    val isWorkspace: Boolean get() = root == SecurityRoot.BRANCH_WORKSPACE || root == SecurityRoot.COMPANY_WORKSPACE
}

/** Identity-captured callbacks, including root, active stack, entry and navigation revision. */
data class NavigationToken internal constructor(
    internal val fence: SessionFenceTicket,
    val rootGeneration: Long,
    val area: AppArea,
    val entryId: Long,
    val revision: Long,
    val structuralRevision: Long = revision,
)

enum class LeaveGuard { CLEAN, DIRTY, CRITICAL, HANDLED_LOCALLY }

sealed interface NavigationAction {
    data class Push(val route: AppRoute) : NavigationAction
    data class SelectArea(val area: AppArea) : NavigationAction
    data object Back : NavigationAction
    data object ExitWorkspace : NavigationAction
    data object CloseHost : NavigationAction
}

data class LeaveConfirmation internal constructor(val id: Long, internal val token: NavigationToken, internal val action: NavigationAction)
data class GuardHandle internal constructor(val entryId: Long, internal val registration: Long, internal val rootGeneration: Long)

enum class NavigationResult { CHANGED, IGNORED, BLOCKED, HANDLED_LOCALLY, CONFIRM_DISCARD, LEAVE_WORKSPACE, LEAVE_AUTHENTICATION, EXIT_PLATFORM }

/** Pure policy used by toolbar, system/predictive Back, iOS gesture, Escape and programmatic Back. */
object BackCoordinator {
    fun disposition(state: NavigationState): NavigationResult = when {
        !state.attached -> NavigationResult.IGNORED
        state.confirmation != null -> NavigationResult.HANDLED_LOCALLY
        state.guard == LeaveGuard.CRITICAL -> NavigationResult.BLOCKED
        state.guard == LeaveGuard.HANDLED_LOCALLY -> NavigationResult.HANDLED_LOCALLY
        state.guard == LeaveGuard.DIRTY -> NavigationResult.CONFIRM_DISCARD
        state.activeStack.size > 1 -> NavigationResult.CHANGED
        state.rootHasDraft -> NavigationResult.CONFIRM_DISCARD
        state.isWorkspace -> NavigationResult.LEAVE_WORKSPACE
        state.root != SecurityRoot.BOOTSTRAP -> NavigationResult.LEAVE_AUTHENTICATION
        else -> NavigationResult.EXIT_PLATFORM
    }

    fun allowsPredictivePreview(state: NavigationState): Boolean =
        state.attached && state.confirmation == null && state.guard == LeaveGuard.CLEAN && state.activeStack.size > 1
}

/**
 * Sole route/history mutation owner. All mutations run on the UI event loop, never from worker
 * threads. No unbounded command queue, platform navigation controller or hidden saved backstack.
 * This is a UI fence, not backend authorization. Every gateway action still checks live policy.
 */
class AppNavigator(
    /**
     * Non-destructive pause when an entry stays in a stack (tab switch or child push).
     * Without one, a pause runs the same cleanup as a departure.
     */
    beforeEntryPause: ((Long) -> Unit)? = null,
    /**
     * Negative UI cleanup only; may retire guards, never navigate or grant access.
     * Kept last so `AppNavigator { … }` always registers the departure cleanup.
     */
    private val beforeEntryDeparture: (Long) -> Unit = {},
) {
    private val beforeEntryPause: (Long) -> Unit = beforeEntryPause ?: beforeEntryDeparture
    /** Post-mutation hook for route-only checkpoint sync; never mutates navigation or grants access. */
    internal var onWorkspaceStateChanged: (() -> Unit)? = null
    private val fence = InteractiveSessionFence()
    private var nextIdentity = 0L
    private data class Guard(val handle: GuardHandle, val kind: LeaveGuard, val survivesPause: Boolean)
    private val guards = mutableMapOf<Long, Guard>()
    private val retailOriginals = mutableMapOf<Long, LocalRetailPhysicalLifetime>()
    private var restoreContext: RestoreContext? = null
    /** Current presentation subset only; never encoded into a checkpoint or used as authority. */
    private var workspaceMode: LocalSessionWorkspaceMode? = null
    private var quarantined: RouteCheckpoint? = null
    private val mutableState = MutableStateFlow(initialState(SecurityRoot.BOOTSTRAP, null))
    val state: StateFlow<NavigationState> = mutableState.asStateFlow()

    private fun identity(): Long {
        check(nextIdentity != Long.MAX_VALUE) { "Navigation identity exhausted" }
        return ++nextIdentity
    }

    private fun initialState(root: SecurityRoot, display: SessionDisplayContext?): NavigationState {
        val areas = presentationAreas(root, display)
        require(areas.isNotEmpty()) { "No permitted workspace areas" }
        return NavigationState(root, fence.generation.value, identity(), areas.first(),
            areas.associateWith { listOf(NavigationEntry(identity(), RouteRegistry.rootRoute(it, root))) })
    }

    private fun presentationAreas(root: SecurityRoot, display: SessionDisplayContext?): List<AppArea> {
        val areas = RouteAccessPolicy.areas(root, display)
        // This fallback is not part of allowedAreas or the operational registry. It supplies
        // no business controller and cannot be restored as an authenticated route checkpoint.
        return if (root == SecurityRoot.BRANCH_WORKSPACE && display != null && areas.isEmpty())
            listOf(AppArea.SESSION) else areas
    }

    /** Called only after a verified gateway session, or an explicit separately labeled training entry. */
    fun replaceRoot(root: SecurityRoot, display: SessionDisplayContext? = null) = replaceRoot(root, display) {}

    /** Cleanup runs after old callback fencing and before any replacement can be published. */
    internal fun replaceRoot(root: SecurityRoot, display: SessionDisplayContext?, beforeReplacement: () -> Unit) {
        require((root == SecurityRoot.BRANCH_WORKSPACE || root == SecurityRoot.COMPANY_WORKSPACE) == (display != null))
        require(root != SecurityRoot.BRANCH_WORKSPACE || display?.branchId != null)
        require(root != SecurityRoot.COMPANY_WORKSPACE || display?.branchId == null)
        // Validate before tearing down. No previous-user entries survive this assignment.
        require(presentationAreas(root, display).isNotEmpty())
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { denyRetailPhysical() }
        fence.invalidate()
        cleanup.attempt { beforeEntryDeparture(state.value.activeEntry.id) }
        guards.clear()
        cleanup.attempt { beforeReplacement() }
        // A failed negative drain still hides private history, but never admits a replacement.
        val nextRoot = if (cleanup.failed) SecurityRoot.BOOTSTRAP else root
        val nextDisplay = display.takeUnless { cleanup.failed }
        if (cleanup.failed) quarantined = null
        restoreContext = nextDisplay?.let { RestoreContext(it.actorId, it.companyId, it.branchId) }
        workspaceMode = nextDisplay?.workspaceMode
        mutableState.value = initialState(nextRoot, nextDisplay)
        cleanup.throwIfFailed()
    }

    /**
     * Current same-principal presentation only. Preserve proven-safe entry identities, remove
     * withdrawn areas/history without a dirty-leave prompt, and never restore a removed route
     * merely because a later policy regrants its area. This is cleanup, not authorization.
     */
    internal fun reconcileLocalAreas(display: SessionDisplayContext, retainedEntries: Set<Long>) {
        val before = state.value
        require(before.root == SecurityRoot.BRANCH_WORKSPACE &&
            restoreContext == RestoreContext(display.actorId, display.companyId, display.branchId))
        val areas = presentationAreas(before.root, display)
        require(areas.isNotEmpty())
        val profileChanged = workspaceMode != display.workspaceMode
        val stacks = areas.associateWith { area ->
            before.stacks[area]?.takeWhile { it.id in retainedEntries &&
                RouteAccessPolicy.presents(display.workspaceMode, it.route) }
                ?.takeIf { it.isNotEmpty() }
                ?: listOf(NavigationEntry(identity(), RouteRegistry.rootRoute(area, before.root)))
        }
        if (stacks == before.stacks && !profileChanged) return
        val kept = stacks.values.flatten().map { it.id }.toSet()
        val removed = before.stacks.values.flatten().filter { it.id !in kept }
        // A previously quarantined route list must not return after a later regrant, even if
        // nobody attempted restoration while the old entry/area was withdrawn.
        if (removed.isNotEmpty()) quarantined = null
        val cleanup = LocalSessionCleanup()
        cleanup.attempt { denyRetailPhysical() }
        // Include inactive entries: a later tab/back operation must not revive their holders.
        removed.forEach { entry ->
            cleanup.attempt { beforeEntryDeparture(entry.id) }
            guards.remove(entry.id)
        }
        cleanup.throwIfFailed()
        workspaceMode = display.workspaceMode
        mutableState.update {
            val nextRevision = identity()
            it.copy(
                stacks = stacks,
                selectedArea = before.selectedArea.takeIf { area -> area in areas } ?: areas.first(),
                revision = nextRevision,
                structuralRevision = nextRevision,
                confirmation = null,
                rootHasDraft = before.rootHasDraft && removed.isEmpty(),
            )
        }
        refreshGuard()
    }

    /** Host removal invalidates in-flight callbacks and immediately removes protected history. */
    fun detachHost() {
        try { replaceRoot(SecurityRoot.BOOTSTRAP) }
        finally { mutableState.update { it.copy(attached = false) } }
    }

    fun attachHost() {
        mutableState.update {
            if (!it.attached) {
                val nextRevision = identity()
                it.copy(attached = true, revision = nextRevision, structuralRevision = nextRevision)
            } else it
        }
    }

    fun token(): NavigationToken = state.value.let {
        NavigationToken(fence.capture(), it.rootGeneration, it.selectedArea, it.activeEntry.id, it.revision, it.structuralRevision)
    }

    fun isCurrent(token: NavigationToken): Boolean = state.value.let {
        it.attached && fence.isCurrent(token.fence) && token.rootGeneration == it.rootGeneration &&
            token.area == it.selectedArea && token.entryId == it.activeEntry.id && token.revision == it.revision
    }

    /**
     * Structural navigation check for controller work tickets. Unlike [isCurrent], guard/draft
     * registration on the same active entry does not invalidate in-flight reads or erase forms.
     */
    internal fun isStructurallyCurrent(token: NavigationToken): Boolean = state.value.let {
        it.attached && fence.isCurrent(token.fence) && token.rootGeneration == it.rootGeneration &&
            token.area == it.selectedArea && token.entryId == it.activeEntry.id &&
            token.structuralRevision == it.structuralRevision
    }

    /**
     * Entry-owned async rendering only. A controller separately fences its activation/request;
     * guard registration may change revision without changing its owner. User/navigation
     * callbacks must still use isCurrent, never this weaker presentation predicate.
     */
    internal fun isActiveEntry(token: NavigationToken): Boolean = state.value.let {
        it.attached && fence.isCurrent(token.fence) && token.rootGeneration == it.rootGeneration &&
            token.area == it.selectedArea && token.entryId == it.activeEntry.id
    }

    /** Negative-only, exact active entry. A guard revision change is not a new entry/lifetime. */
    internal fun attachRetailPhysical(token: NavigationToken, target: LocalRetailPhysicalDenial): LocalRetailPhysicalLifetime.Attachment? {
        if (!isActiveEntry(token)) { target.deny(); return null }
        return retailOriginals.getOrPut(token.entryId) { LocalRetailPhysicalLifetime() }.attach(target)
    }

    /** Attempts every REAL denial before mutation; failed exact holders remain retained. */
    internal fun denyRetailPhysical() {
        val cleanup = LocalSessionCleanup()
        retailOriginals.toMap().forEach { (entryId, lifetime) ->
            cleanup.attempt {
                lifetime.deny()
                if (retailOriginals[entryId] === lifetime) retailOriginals.remove(entryId)
            }
        }
        cleanup.throwIfFailed()
    }

    private fun denyOutgoingRetail(current: NavigationState) {
        retailOriginals[current.activeEntry.id]?.deny()
        retailOriginals.remove(current.activeEntry.id)
    }

    internal fun hasNonCleanGuard(): Boolean = guards.values.any { it.kind != LeaveGuard.CLEAN }

    /**
     * @param survivesPause true only when the owner keeps this DIRTY draft while its entry stays in
     * the stack, so a device utility may open above it without asking the person to discard it.
     */
    fun registerGuard(entryId: Long, kind: LeaveGuard, survivesPause: Boolean = false): GuardHandle? {
        val current = state.value
        if (current.stacks.values.none { entries -> entries.any { it.id == entryId } }) return null
        val handle = GuardHandle(entryId, identity(), current.rootGeneration)
        guards[entryId] = Guard(handle, kind, survivesPause)
        // Guard ownership changes are navigation-policy changes even when the visible enum is
        // unchanged. They must fence a delayed restoration and any previous discard consent.
        mutableState.update { it.copy(revision = identity(), confirmation = null) }
        refreshGuard()
        if (state.value.isWorkspace) onWorkspaceStateChanged?.invoke()
        return handle
    }

    fun removeGuard(handle: GuardHandle) {
        if (guards[handle.entryId]?.handle != handle) return
        guards.remove(handle.entryId)
        mutableState.update { it.copy(revision = identity(), confirmation = null) }
        refreshGuard()
        if (state.value.isWorkspace) onWorkspaceStateChanged?.invoke()
    }

    fun setRootDraft(hasDraft: Boolean) {
        if (state.value.rootHasDraft == hasDraft) return
        mutableState.update { it.copy(rootHasDraft = hasDraft, revision = identity(), confirmation = null) }
        if (state.value.isWorkspace) onWorkspaceStateChanged?.invoke()
    }

    private fun refreshGuard() {
        mutableState.update { current ->
            val next = guards[current.activeEntry.id]?.kind ?: LeaveGuard.CLEAN
            if (current.guard != next) current.copy(guard = next, confirmation = null) else current
        }
    }

    fun navigate(action: NavigationAction, token: NavigationToken): NavigationResult {
        if (!isCurrent(token)) return NavigationResult.IGNORED
        val current = state.value
        if (current.confirmation != null) return NavigationResult.IGNORED
        // Invalid/no-op forward actions must not discard a draft merely by asking for confirmation.
        when (action) {
            is NavigationAction.Push -> if (!presentationAllows(action.route) || !RouteRegistry.allows(current.root, action.route) ||
                RouteRegistry.area(action.route) != current.selectedArea || current.activeEntry.route == action.route ||
                current.activeStack.size >= MAX_STACK_DEPTH) return NavigationResult.IGNORED
            is NavigationAction.SelectArea -> if (action.area !in current.stacks ||
                action.area == current.selectedArea && current.activeStack.size == 1) return NavigationResult.IGNORED
            else -> Unit
        }
        when (current.guard) {
            LeaveGuard.CRITICAL -> return NavigationResult.BLOCKED
            LeaveGuard.HANDLED_LOCALLY -> return NavigationResult.HANDLED_LOCALLY
            LeaveGuard.DIRTY -> if (action !is NavigationAction.Push || action.route !is AppRoute.StationUtility ||
                guards[current.activeEntry.id]?.survivesPause != true) return confirm(action, token)
            LeaveGuard.CLEAN -> Unit
        }
        if (leavesRoot(action, current)) {
            // Includes a draft waiting below a device utility or in another tab.
            if (current.rootHasDraft || hasNonCleanGuard()) return confirm(action, token)
        }
        return apply(action)
    }

    private fun confirm(action: NavigationAction, token: NavigationToken): NavigationResult {
        mutableState.update { it.copy(confirmation = LeaveConfirmation(identity(), token, action)) }
        return NavigationResult.CONFIRM_DISCARD
    }

    fun cancelLeave(confirmationId: Long) {
        mutableState.update { if (it.confirmation?.id == confirmationId) it.copy(confirmation = null) else it }
    }

    fun confirmLeave(confirmationId: Long): NavigationResult {
        val pending = state.value.confirmation ?: return NavigationResult.IGNORED
        if (pending.id != confirmationId || !isCurrent(pending.token)) return NavigationResult.IGNORED
        val current = state.value
        if (leavesRoot(pending.action, current)) denyRetailPhysical() else denyOutgoingRetail(current)
        // An explicit discard overrides the normal non-destructive pause on push or tab change.
        if (pending.action is NavigationAction.Push ||
            pending.action is NavigationAction.SelectArea && pending.action.area != current.selectedArea
        ) beforeEntryDeparture(current.activeEntry.id)
        guards.remove(current.activeEntry.id)
        // Discarding entry-local edits cannot acknowledge a retained workspace basket. Only a
        // confirmed context exit transfers responsibility for clearing the root-owned draft.
        val leavingRoot = leavesRoot(pending.action, current)
        mutableState.update {
            it.copy(
                confirmation = null,
                guard = LeaveGuard.CLEAN,
                rootHasDraft = it.rootHasDraft && !leavingRoot,
            )
        }
        return apply(pending.action)
    }

    private fun leavesRoot(action: NavigationAction, state: NavigationState): Boolean =
        action == NavigationAction.ExitWorkspace || action == NavigationAction.CloseHost ||
            action == NavigationAction.Back && state.activeStack.size == 1

    private fun presentationAllows(route: AppRoute): Boolean =
        RouteAccessPolicy.presents(workspaceMode, route)

    private fun apply(action: NavigationAction): NavigationResult {
        val current = state.value
        when (action) {
            is NavigationAction.Push -> {
                if (!presentationAllows(action.route) || !RouteRegistry.allows(current.root, action.route) ||
                    RouteRegistry.area(action.route) != current.selectedArea) return NavigationResult.IGNORED
                // Single-top duplicate semantics; bounded history on every platform.
                if (current.activeEntry.route == action.route || current.activeStack.size >= MAX_STACK_DEPTH) return NavigationResult.IGNORED
                updateStack(current.activeStack + NavigationEntry(identity(), action.route))
            }
            is NavigationAction.SelectArea -> {
                if (action.area !in current.stacks) return NavigationResult.IGNORED
                if (action.area == current.selectedArea) {
                    if (current.activeStack.size == 1) return NavigationResult.IGNORED
                    updateStack(current.activeStack.take(1))
                } else {
                    denyOutgoingRetail(current)
                    beforeEntryPause(current.activeEntry.id)
                    mutableState.update {
                        val nextRevision = identity()
                        it.copy(selectedArea = action.area, revision = nextRevision, structuralRevision = nextRevision)
                    }
                    refreshGuard()
                }
            }
            NavigationAction.Back -> {
                if (current.activeStack.size > 1) updateStack(current.activeStack.dropLast(1))
                else return exitResult(current)
            }
            NavigationAction.ExitWorkspace -> return exitResult(current)
            NavigationAction.CloseHost -> {
                denyRetailPhysical()
                beforeEntryDeparture(current.activeEntry.id)
                mutableState.update {
                    val nextRevision = identity()
                    it.copy(revision = nextRevision, structuralRevision = nextRevision)
                }
                return NavigationResult.EXIT_PLATFORM
            }
        }
        if (state.value.isWorkspace) onWorkspaceStateChanged?.invoke()
        return NavigationResult.CHANGED
    }

    private fun exitResult(current: NavigationState): NavigationResult {
        denyRetailPhysical()
        beforeEntryDeparture(current.activeEntry.id)
        mutableState.update {
            val nextRevision = identity()
            it.copy(revision = nextRevision, structuralRevision = nextRevision)
        }
        return when {
            current.isWorkspace -> NavigationResult.LEAVE_WORKSPACE
            current.root != SecurityRoot.BOOTSTRAP -> NavigationResult.LEAVE_AUTHENTICATION
            else -> NavigationResult.EXIT_PLATFORM
        }
    }

    private fun updateStack(entries: List<NavigationEntry>) {
        val current = state.value
        val nextIds = entries.map { it.id }.toSet()
        val removed = current.activeStack.map { it.id }.toSet() - nextIds
        if (entries.last().id != current.activeEntry.id) {
            denyOutgoingRetail(current)
            if (current.activeEntry.id in removed) {
                beforeEntryDeparture(current.activeEntry.id)
            } else {
                beforeEntryPause(current.activeEntry.id)
            }
        }
        removed.forEach { entryId ->
            if (entryId != current.activeEntry.id) beforeEntryDeparture(entryId)
            guards.remove(entryId)
        }
        mutableState.update {
            val nextRevision = identity()
            it.copy(stacks = it.stacks + (current.selectedArea to entries), revision = nextRevision, structuralRevision = nextRevision)
        }
        refreshGuard()
    }

    /** Optional route-only checkpoint. Platform hosts currently start at bootstrap, not auto-login. */
    fun checkpoint(): String? {
        val context = restoreContext ?: return null
        val current = state.value
        if (current.selectedArea == AppArea.SESSION) return null
        val stacks = current.stacks.map { (area, entries) -> RestoredStack(area, entries.map { it.route }.takeWhile(RouteRegistry::restorable)) }
        return checkpointJson.encodeToString(RouteCheckpoint(1, current.root, context, current.selectedArea, stacks))
    }

    fun quarantineRestore(encoded: String): Boolean {
        quarantined = null
        if (state.value.isWorkspace || encoded.length > MAX_CHECKPOINT_CHARS) return false
        val restored = try { checkpointJson.decodeFromString<RouteCheckpoint>(encoded) } catch (_: IllegalArgumentException) { return false }
        if (!structurallyValid(restored)) return false
        quarantined = restored
        return true // still only bootstrap/authentication is rendered
    }

    suspend fun restoreAfterAuthentication(authorize: suspend (AppRoute) -> Boolean): Boolean {
        val candidate = quarantined ?: return false
        quarantined = null
        val captured = token()
        val current = state.value
        // Restoration is not a leave-guard bypass. A user may already have begun working while
        // authentication settled; never replace that guarded/draft state with historical routes.
        if (current.rootHasDraft || current.confirmation != null || guards.values.any { it.kind != LeaveGuard.CLEAN }) return false
        if (candidate.context != restoreContext || candidate.root != current.root || candidate.stacks.any { it.area !in current.stacks }) return false
        try {
            for (stack in candidate.stacks) for (route in stack.routes) {
                currentCoroutineContext().ensureActive()
                if (!isCurrent(captured) || !presentationAllows(route) || !authorize(route)) return false
            }
            currentCoroutineContext().ensureActive()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            return false
        }
        if (!isCurrent(captured)) return false
        val alreadyMatches = candidate.selectedArea == current.selectedArea &&
            candidate.stacks.all { stack ->
                current.stacks[stack.area]?.map { it.route } == stack.routes
            }
        if (alreadyMatches) return true
        denyRetailPhysical()
        beforeEntryDeparture(current.activeEntry.id)
        guards.clear()
        mutableState.update {
            val nextRevision = identity()
            it.copy(
                revision = nextRevision,
                structuralRevision = nextRevision,
                selectedArea = candidate.selectedArea,
                stacks = it.stacks + candidate.stacks.associate { stack -> stack.area to stack.routes.map { route -> NavigationEntry(identity(), route) } },
                guard = LeaveGuard.CLEAN,
                rootHasDraft = false,
                confirmation = null,
            )
        }
        return true
    }

    private fun structurallyValid(checkpoint: RouteCheckpoint): Boolean {
        if (checkpoint.version != 1 || checkpoint.root !in setOf(SecurityRoot.BRANCH_WORKSPACE, SecurityRoot.COMPANY_WORKSPACE)) return false
        if ((checkpoint.root == SecurityRoot.BRANCH_WORKSPACE) != (checkpoint.context.branchId != null)) return false
        if (checkpoint.stacks.size !in 1..MAX_AREAS || checkpoint.stacks.map { it.area }.toSet().size != checkpoint.stacks.size) return false
        if (checkpoint.selectedArea !in checkpoint.stacks.map { it.area }) return false
        return checkpoint.stacks.all { stack ->
            stack.area in RouteRegistry.areas(checkpoint.root) && stack.routes.size in 1..MAX_STACK_DEPTH &&
                stack.routes.first() == RouteRegistry.rootRoute(stack.area, checkpoint.root) &&
                stack.routes.all { RouteRegistry.allows(checkpoint.root, it) && RouteRegistry.area(it) == stack.area && RouteRegistry.restorable(it) } &&
                stack.routes.zipWithNext().none { (a, b) -> a == b }
        }
    }

    companion object {
        const val MAX_STACK_DEPTH = 12
        const val MAX_AREAS = 10
        const val MAX_CHECKPOINT_CHARS = 16_384
        private val checkpointJson = Json { ignoreUnknownKeys = false; classDiscriminator = "route" }
    }
}

@Serializable
internal data class RestoreContext(val actorId: DomainId, val companyId: DomainId, val branchId: DomainId?)
@Serializable
internal data class RestoredStack(val area: AppArea, val routes: List<AppRoute>)
@Serializable
internal data class RouteCheckpoint(val version: Int, val root: SecurityRoot, val context: RestoreContext, val selectedArea: AppArea, val stacks: List<RestoredStack>)
