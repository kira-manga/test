package com.ukkera.pos.database

import com.ukkera.pos.recovery.AuthorityIdentity
import com.ukkera.pos.database.setup.SavedOriginalSetupV1
import com.ukkera.pos.recovery.OperationIdentity
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.security.AuthenticatedPrincipal
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizationSnapshot
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.NativeCompanyBusinessPublicationSnapshot
import com.ukkera.pos.security.NativeHistoryPhysicalRowV2
import com.ukkera.pos.security.PayloadDigest
import com.ukkera.pos.security.SessionGeneration
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.JournalSequence
import com.ukkera.pos.types.OperationId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant

/** Bounded immutable bytes; never a bearer, password, key or authorization proof. */
public class StoredBytes(bytes: ByteArray) {
    init { require(bytes.size <= MAX_STORED_BYTES) { "Stored value exceeds bounded command profile" } }
    private val value: ByteArray = bytes.copyOf()
    public val size: Int get() = value.size
    public fun copyBytes(): ByteArray = value.copyOf()
    internal fun bytes(): ByteArray = value
    override fun equals(other: Any?): Boolean = other is StoredBytes && value.contentEquals(other.value)
    override fun hashCode(): Int = value.contentHashCode()
    override fun toString(): String = "StoredBytes(size=$size)"
}

public data class CommandKey(public val name: String, public val version: Int) {
    init { requireProtocolName(name); require(version in 1..1000) }
}

/** Scope/actor/digest are deliberately absent: the gateway derives them. */
public class MutationRequest(
    public val operationId: OperationId,
    public val command: CommandKey,
    public val payload: StoredBytes,
    /**
     * Optional exact-action authority, not business data. Its persisted binding includes this
     * operation's normalized digest; adding/replacing an unconsumed approval cannot change the
     * operation identity or evade replay. Never serialize a reusable approval object here.
     */
    public val actionApprovalId: DomainId? = null,
)

public data class AggregateKey(public val kind: String, public val id: DomainId) {
    init { requireProtocolName(kind) }
}

/** Exact claim-key prefix inside one namespace, such as "sale/". It must end with '/'. */
public data class ClaimKeyPrefixV1(public val namespace: String, public val keyPrefix: String) {
    init {
        requireProtocolName(namespace)
        require(keyPrefix.length in 2..128 && keyPrefix.endsWith('/') && keyPrefix.all { it.code in 0x21..0x7e })
    }
    public fun matches(key: ClaimKey): Boolean = key.namespace == namespace && key.key.startsWith(keyPrefix)
}

/** Exact canonical selector of the permanent rows inside a kind that also holds updateable
 * rows. It inspects only the stored literal, must be pure and deterministic, and returns false
 * for any row it cannot decode canonically; such a row stays updateable and traced. */
public fun interface PermanentRowSelectorV1 {
    public fun permanent(row: StoredAggregate): Boolean
}

/** Store-wide permanence perimeter: the union of every installed handler's declarations.
 * An insert-once kind is only ever written at storage revision 1. A row a selector picks is
 * never rewritten. A matching acquire-only claim is never released. Each is refused whichever
 * handler proposes it. Present permanent rows at storage revision 1 and present permanent
 * claims are the only reads the interactive trace may classify instead of tracing. */
internal class BusinessPermanencePerimeterV1(handlers: Collection<MasterCommandHandler>) {
    val insertOnceKinds: Set<String>
    val acquireOnlyClaims: Set<ClaimKeyPrefixV1>
    private val selectors: Map<String, List<PermanentRowSelectorV1>>
    init {
        for (handler in handlers) {
            require(handler.insertOnceKinds.size <= 64 && handler.acquireOnlyClaims.size <= 64 &&
                handler.permanentRowSelectors.size <= 8)
            require(handler.insertOnceKinds.all { permanentKindAllowed(handler, it) })
            require(handler.permanentRowSelectors.keys.all { permanentKindAllowed(handler, it) })
            require(handler.acquireOnlyClaims.all { it.namespace in handler.claimNamespaces })
        }
        insertOnceKinds = handlers.flatMapTo(linkedSetOf()) { it.insertOnceKinds }
        acquireOnlyClaims = handlers.flatMapTo(linkedSetOf()) { it.acquireOnlyClaims }
        val selected = linkedMapOf<String, MutableList<PermanentRowSelectorV1>>()
        for (handler in handlers) for ((kind, selector) in handler.permanentRowSelectors)
            selected.getOrPut(kind) { mutableListOf() } += selector
        // A whole-kind insert-once declaration and a row selector never describe the same kind.
        require(selected.keys.none { it in insertOnceKinds })
        selectors = selected
    }
    private fun permanentKindAllowed(handler: MasterCommandHandler, kind: String): Boolean =
        kind in handler.writableKinds && kind != ReservedOperations.KIND &&
            kind !in StockRelationalKindsV2.all && kind != StockReadEvidenceV1.KIND
    fun permitsWrite(kind: String, expectedRevision: Revision?): Boolean = expectedRevision == null || kind !in insertOnceKinds
    /** The actual current row before a rewrite; null (insert) is always permitted here. */
    fun permitsRewrite(current: StoredAggregate?): Boolean =
        current == null || selectors[current.key.kind].orEmpty().none { it.permanent(current) }
    fun permitsRelease(key: ClaimKey): Boolean = acquireOnlyClaims.none { it.matches(key) }
    /** An authenticated PRESENT row that no installed writer may ever change. Absence, any
     * later storage revision and an unselected row of a mixed kind are not permanent. */
    fun permanentPresent(row: StoredAggregate): Boolean = row.revision == Revision(1) &&
        (row.key.kind in insertOnceKinds || selectors[row.key.kind].orEmpty().any { it.permanent(row) })
    /** Inspect the actual trigger image independently of the handler that proposed the write. */
    fun requireCapturedRewrite(before: NativeHistoryPhysicalRowV2) {
        val row = RuntimeHistoryRowViewV2(before)
        when (row.table) {
            RuntimeHistoryTableV2.AGGREGATE -> {
                val kind = row.text("kind")
                historyShapeV2(kind !in insertOnceKinds)
                if (kind in selectors) {
                    val aggregate = row.aggregate()
                    try {
                        val stored = StoredAggregate(AggregateKey(kind, DomainId(aggregate.id)),
                            Revision(aggregate.revision), aggregate.schema, StoredBytes(aggregate.payload),
                            PayloadDigest(aggregate.payloadHash))
                        historyShapeV2(permitsRewrite(stored))
                    } finally { aggregate.payload.fill(0) }
                }
            }
            RuntimeHistoryTableV2.CLAIM ->
                historyShapeV2(permitsRelease(ClaimKey(row.text("namespace"), row.text("key"))))
            else -> Unit
        }
    }

    /** A PRESENT claim under an acquire-only prefix; absence is never permanent. */
    fun permanentClaim(key: ClaimKey, owner: DomainId?): Boolean = owner != null && acquireOnlyClaims.any { it.matches(key) }
}

public data class ClaimKey(public val namespace: String, public val key: String) {
    init {
        requireProtocolName(namespace)
        require(key.length in 1..256 && key.all { it.code in 0x21..0x7e })
    }
}

public class StoredAggregate internal constructor(
    public val key: AggregateKey,
    public val revision: Revision,
    public val schema: String,
    public val payload: StoredBytes,
    public val digest: PayloadDigest,
)

/** Immutable committed command result bytes paired with their kernel-recorded commit timestamp. */
public class CommittedCommandResultEvidence internal constructor(
    public val result: StoredBytes,
    public val committedAt: UtcInstant,
)

/** All reads are branch-bound and confined to the borrowed writer transaction. */
public interface CommandReadView : BusinessFactRead {
    override public val scope: BranchScope
    override public suspend fun aggregate(key: AggregateKey): StoredAggregate?
    override public suspend fun claim(key: ClaimKey): DomainId?
    /** Complete same-sale EVENT membership at this actual native writer's original cut.
     * Every returned point still requires aggregate() and exact row/source validation.
     * Null is unavailable, never empty membership or permission to trust claims alone. */
    public suspend fun retailCustomerReceiptEventMembership(saleId: DomainId): List<RuntimeRetailCustomerReceiptEventLocator>? = null
    /** Actual native owner's complete observation at this writer's original frame.
     * Consumption is recorded and validated by native child preparation. Null means
     * unavailable, never an empty ledger or permission to infer original membership. */
    public suspend fun originalNativeBusinessPublications(): NativeCompanyBusinessPublicationSnapshot? = null
    /** Serial-specific qualification from the actual kernel-owned clock in this writer.
     * Null is unavailable, never audit-time or client-time fallback. Current production
     * sources have no bound serial-time qualification and return null. */
    public suspend fun qualifiedSerialRegistrationTime(): QualifiedSerialRegistrationTime? = null
    /** Held, default-off: true only inside an actual CASE writer whose trusted composition selected
     * the commit-time entitlement witness. It never confers authority, rights or capacity. */
    public suspend fun returnEntitlementWitnessHeld(): Boolean = false
    /** Held, separately switched: true only inside an actual CASE writer whose trusted composition
     * selected witness replay. Every current-row, claim and owner WORK check still runs. */
    public suspend fun returnEntitlementWitnessReplayHeld(): Boolean = false
    /** Held diagnostics only (loaded producers / owner checks); never an outcome input. */
    public suspend fun reportReturnEntitlementWalk(line: String) {}
    /** Closed financial original sources from this actual unmutated native writer loan.
     * The complete authenticated original tail pairs actual observed BEFORE rows with their
     * strictly earlier immutable writes. Captured requirements and pairings remain DATA:
     * typed business qualification and current disclosure authority are separately mandatory.
     * Null means unavailable, never an empty cut or permission to use current-row substitutes. */
    public suspend fun financialOriginalSources(operationId: OperationId): RuntimeHistoricalFinancialSources? = null
    /** Closed ordinary cash/configuration ancestor DATA on the same actual native writer.
     * This separately selects finite installed ordinary subtypes; it never changes the
     * financial selector or supplies a business pass, current view, grant or empty cut. */
    public suspend fun cashConfigurationOriginalSources(operationId: OperationId): RuntimeHistoricalCashConfigurationSources? = null
    /** The original native, committed pre-deadline decision for a finite purchase
     * approval. Available only on an actual protected writer cut. */
    public suspend fun hasOriginalPurchaseApprovalDeadline(operationId: OperationId, deadline: UtcInstant): Boolean = false
    /** One real native BEFORE source graph for legacy business ancestors. The actual
     * authenticated immutable tail is shared within this callback only. Sources remain
     * unqualified DATA; exact typed business proofs and current disclosure checks are separate.
     * Missing native custody/support returns unavailable, never an empty graph. */
    public suspend fun <T> withLegacyBusinessSources(rootOperationId: OperationId,
        use: suspend (RuntimeLegacyBusinessSourceGraph) -> T): T? = null
    /** Complete native selection of an exact current literal's writer, not a supplied
     * operation hint. Whole original proof and current read authority are still mandatory.
     * Unavailable never means absent or permission to use current-row-only evidence. */
    public suspend fun <T> withCurrentLegacyBusinessSources(key: AggregateKey,
        use: suspend (RuntimeCurrentLegacyBusinessSources) -> T): T? = null
    /** CLOSED FOOD scalar-refusal sources from the actual native owner's complete original
     * parent/tail join. Original capture and BEFORE pairing are inert DATA, not current rights.
     * Null is unavailable (including incompatible originals), never an invented empty cut. */
    public suspend fun foodCheckRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodCheckRejectedSources? = null
    /** CLOSED table-assignment refusal sources on the same actual native writer loan.
     * Captured requirements and literal BEFORE pairings remain unqualified DATA. The
     * installed business producer must independently prove ownership before disclosure.
     * Null is unavailable, never a complete directory or an invented empty BEFORE cut. */
    public suspend fun foodTableAssignmentRejectedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodTableAssignmentRejectedSources? = null
    /** CLOSED ordinary ApplyOriginal / AlreadyApplied sources on this actual native loan.
     * Captured requirement/resources and genuine literal BEFORE pairings are inert DATA.
     * The installed payment producer must independently close the earlier Apply/Start/native
     * original and exact application before disclosure. Null means unavailable, including
     * Pending, other payment forms and incomplete or incompatible original observations. */
    public suspend fun foodPaymentAlreadyAppliedOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentAlreadyAppliedSources? = null
    /** Separate ordinary ApplyOriginal value/tender-mismatch refusal. Only the actual
     * native initial application/raw BEFORE pairing is supplied as unqualified DATA.
     * Other Pending reasons, resolutions and current-row reconstructions are unavailable. */
    public suspend fun foodPaymentValueMismatchOriginalSources(operationId: OperationId): RuntimeHistoricalFoodPaymentValueMismatchSources? = null
    /**
     * Bounded keyset pagination for trusted typed adapters. Each selected row must still be read
     * and validated with aggregate(), and the handler must enforce its own projection policy.
     * Legacy/test views do not silently become a complete empty collection.
     */
    override public suspend fun aggregateKeys(kind: String, after: DomainId?, limit: Int): AggregateKeyPage =
        throw UnsupportedOperationException("Aggregate key pagination unavailable")
    /** Current native claim locators; trusted adapters still validate full sources and project permissions. */
    override public suspend fun claimKeys(namespace: String, prefix: String, after: String?, limit: Int): ClaimKeyPage =
        throw UnsupportedOperationException("Claim key pagination unavailable")
    /**
     * Original retained operation/journal facts, not a current projection or an
     * authorization, resource-frontier, retry or authoritative absence proof.
     * Null means only that neither member of the retained pair exists here.
     * Partial, unsupported or invalid pairs fail closed as storage uncertainty.
     */
    override public suspend fun retainedCommand(operationId: OperationId): RetainedCommandEvidence?
    /**
     * Exact durable LIVE original installation binding observed on this borrowed writer, never a
     * request-supplied original, caller readiness, cached projection or accepting default.
     * Null means the actual current writer cannot produce the saved original binding; it is not
     * authoritative absence of an installation and cannot authorize a replacement.
     */
    public suspend fun savedOriginalSetup(): SavedOriginalSetupV1? = null
    /** Kernel-recorded commit timestamps for committed operations in this branch scope (read-only). */
    public suspend fun committedOperationsRecordedAt(operationIds: List<OperationId>): Map<OperationId, UtcInstant> = emptyMap()
    /**
     * Paginated scan of committed command result blobs in this branch scope whose bytes contain
     * [documentId] (and optional [requiredMarker]), ordered by journal sequence ascending, returning
     * the first entry accepted by [predicate]. Scans complete matching history in bounded pages so
     * unrelated earlier mentions of [documentId] cannot hide the authoritative match.
     */
    public suspend fun firstCommittedCommandResultForDocument(
        commands: Set<String>,
        documentId: DomainId,
        requiredMarker: String? = null,
        predicate: (CommittedCommandResultEvidence) -> Boolean,
    ): CommittedCommandResultEvidence? = null

    /**
     * Single-pass paginated scan over committed command results for [commands] ordered by journal
     * sequence ascending. Returns `true` when executed against durable storage, or `false` if this
     * read view does not implement single-pass scanning (caller may fall back to per-document lookup).
     */
    public suspend fun scanCommittedCommandResults(
        commands: Set<String>,
        onResult: (CommittedCommandResultEvidence) -> Unit,
    ): Boolean = false
}

public class AggregateChange(
    public val key: AggregateKey,
    public val expectedRevision: Revision?,
    public val schema: String,
    public val payload: StoredBytes,
) {
    init { requireProtocolName(schema) }
}

public sealed interface ClaimChange {
    public val key: ClaimKey
    public val ownerId: DomainId
    public data class Acquire(override val key: ClaimKey, override val ownerId: DomainId) : ClaimChange
    public data class Release(override val key: ClaimKey, override val ownerId: DomainId) : ClaimChange
}

public class JobIntent(public val kind: String, public val body: StoredBytes) {
    init {
        requireProtocolName(kind)
        require(kind != SYNC_JOB) { "The store owns the one journal upload intent" }
    }
}

/** A pure proposal. It is not evidence of a durable sale or external side effect. */
public sealed interface ProposedOutcome {
    public class Apply(
        public val result: StoredBytes,
        changes: List<AggregateChange>,
        claims: List<ClaimChange> = emptyList(),
        jobs: List<JobIntent> = emptyList(),
        public val mustCommitBefore: UtcInstant? = null,
    ) : ProposedOutcome {
        init {
            require(changes.size <= MAX_EFFECTS && claims.size <= MAX_EFFECTS && jobs.size <= MAX_JOBS)
            require(changes.sumOf { it.payload.size } + jobs.sumOf { it.body.size } + result.size <= 1_048_576)
            require(changes.map { it.key }.toSet().size == changes.size)
            // A transfer releases and acquires different claim keys. A same-key owner
            // replacement requires an explicit separate, reviewed transition profile.
            require(claims.map { it.key }.toSet().size == claims.size)
            require(changes.isNotEmpty() || claims.isNotEmpty()) { "Use a read route for no effects" }
        }
        private val changeValues: List<AggregateChange> = changes.toList()
        private val claimValues: List<ClaimChange> = claims.toList()
        private val jobValues: List<JobIntent> = jobs.toList()
        public val changes: List<AggregateChange> get() = changeValues.toList()
        public val claims: List<ClaimChange> get() = claimValues.toList()
        public val jobs: List<JobIntent> get() = jobValues.toList()
    }

    /** Stable machine code only; private evidence must not enter error text/logs. */
    public class Reject(public val code: String, public val result: StoredBytes) : ProposedOutcome {
        init { requireProtocolName(code) }
    }
}

/** An additional trusted-handler denial, never a source proof or request-selected grant. */
public enum class PreparedMutationAdmissionRestriction {
    SOURCE_UNAVAILABLE,
}

/** Installed producer contract, never a request flag or an approval/native proof. */
public enum class ActionApprovalBusinessAttributionSupport {
    UNSUPPORTED,
    PRESERVE_ORIGINAL_REQUESTER,
}

/** Inert business provenance released only from the kernel's exact current authorization binding. */
public class CommandBusinessAttribution internal constructor(
    public val authenticationId: DomainId,
    public val generation: SessionGeneration,
) {
    override fun toString(): String = "CommandBusinessAttribution([REDACTED])"
}

/**
 * Produced by a trusted, typed handler after reading current aggregates. No network,
 * printing, payment, UI or unbounded work belongs in prepare/evaluate. Full domain
 * validations and typed companion inventory effects remain the handler's obligation.
 */
public abstract class PreparedMutation {
    public abstract val requirement: AuthorizationRequirement
    /**
     * Optional additional current authorizations that must ALSO hold directly on the
     * executing principal in the same serialized transaction (for example,
     * `INVENTORY_COST_READ` when a committed mutation reply discloses authoritative costs).
     * Never weakens [requirement] or enables action-approval bypass.
     */
    public open val additionalRequirements: List<AuthorizationRequirement> get() = emptyList()
    public abstract val affectedResources: Set<RecoveryResourceKey>
    /**
     * Missing trustworthy business source evidence may hold NEW work without recording an
     * unverifiable refusal. Checked after current authorization/resource admission, before
     * evaluation, physical acquisition or streaming. Null adds no restriction; it supplies
     * no authority. Existing originals retain their separate protected recovery route.
     */
    public open val admissionRestriction: PreparedMutationAdmissionRestriction? get() = null
    /**
     * Trusted handler restriction, never a request flag. Authority-producing commands whose
     * retained source records identify only their direct actor cannot be authorized through a
     * separate action approval until that producer retains the actual approver's provenance.
     * The kernel checks this for both approval preview/issuance and execution. Disallowing an
     * approval does not grant the actor PERFORM; current direct authorization is still required.
     */
    public open val allowsActionApproval: Boolean get() = true
    /**
     * A trusted handler explicitly promises that ALL business provenance consumers use the
     * context's bound attribution. Unsupported handlers retain same-session approvals only.
     * This declaration cannot itself qualify an ancestor, current REQUEST or approval use.
     */
    public open val actionApprovalBusinessAttribution: ActionApprovalBusinessAttributionSupport
        get() = ActionApprovalBusinessAttributionSupport.UNSUPPORTED
    /**
     * Optional profile restriction: ANY retained hold of these kinds denies new
     * work, even after exact-key readmission. This only adds denial; it neither
     * supplies a complete footprint nor grants wildcard/resource authority.
     * Trusted bounded stock producers may require STOCK until their canonical
     * resource aliases and recovery provenance are qualified. Not request data.
     */
    public open val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> get() = emptySet()
    /**
     * Pure exact domain requirement for a classified journal-first command. Called only AFTER
     * authorization, first in native-free preflight and again in the actual execution writer.
     * Extract it from real current domain data independently of consuming native capacity; never
     * fabricate a backing receipt merely to make preflight pass. Null REFUSES the physical path.
     */
    public open fun physicalRecordingAdmission(
        authorization: AuthorizedAction, recordedAt: UtcInstant,
    ): PhysicalRecordingAdmission? = null
    public abstract fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome
}

/** A trusted handler may further deny execute-replay when its live source has changed.
 * Explicit protected result recovery remains separate and retains the historical original. */
public interface MasterRetainedResultGuard {
    public suspend fun permitsRetainedResult(view: CommandReadView, result: StoredBytes): Boolean
}

/**
 * Optional contract for handlers whose retained Recorded result carries separately gated
 * fields (such as authoritative ingredient or batch costs). Both co-hosted duplicate execution
 * and co-hosted local lookup must verify these requirements against the actor's CURRENT policy
 * before disclosing the stored result.
 */
public interface MasterRetainedResultDisclosureProvider {
    public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement>

    public fun retainedResultDisclosureRequirements(
        normalized: StoredBytes,
        retainedResult: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> = retainedResultDisclosureRequirements(normalized, context)
}

public interface MasterCommandHandler {
    public val key: CommandKey
    public val writableKinds: Set<String>
    public val claimNamespaces: Set<String>
    /** Acquisition-required source/slot/raw-fact kinds only. SQL application bookkeeping is NOT
     * a raw physical fact; do not gate ordinary proof-backed application or legacy claim release. */
    public val physicalRecordingKinds: Set<String> get() = emptySet()
    public val physicalRecordingClaimNamespaces: Set<String> get() = emptySet()
    /** Business kinds this handler only ever inserts (storage revision 1, never rewritten), and
     * claim prefixes it only ever acquires. The store enforces the union of all installed
     * declarations against every handler. Declare only what no command or mirror revises. */
    public val insertOnceKinds: Set<String> get() = emptySet()
    public val acquireOnlyClaims: Set<ClaimKeyPrefixV1> get() = emptySet()
    /** Exact permanent rows inside a mixed kind (see [PermanentRowSelectorV1]). */
    public val permanentRowSelectors: Map<String, PermanentRowSelectorV1> get() = emptyMap()
    /**
     * Installed retained-start current-action authorizer, NOT prepare/evaluate of Start again.
     * Optional/unknown refuses the interactive companion. No caller chooses this provider.
     */
    public val physicalInteractiveAuthorizer: MasterPhysicalInteractiveAuthorizer? get() = null
    /** Decode a bounded typed schema and re-encode its canonical semantic form. */
    public fun normalize(input: StoredBytes): StoredBytes
    /** Installed typed classification only. Unknown profiles cannot become remote business scopes. */
    public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean = false
    /**
     * HELD internal settled-checkpoint retail cashier preview. Installed typed classification of
     * the closed ordinary non-approved retail subtypes this handler supports on a rooted owner;
     * never a request flag. The default refuses before effects. A true result is necessary,
     * never sufficient: the store separately fixes the command set and per-read root proofs.
     */
    public fun supportsSettledCheckpointRetailCashierPreview(normalized: StoredBytes): Boolean = false
    /** Exhaustive over the installed profile's closed physical subtypes; not a request flag. */
    public fun physicalRecordingAction(normalized: StoredBytes): PhysicalRecordingAction? = null
    /**
     * Interpret the ACTUAL effective post-CAS proposal/result using the typed domain codec.
     * Generic Apply/Recorded/committed is insufficient. Null refuses a classified physical
     * command; it never falls through into ordinary ungated execution. A NonArming declaration
     * may retain a genuine stock Held result but cannot contain physical source/fact effects.
     */
    public fun physicalRecordingOutcome(
        normalized: StoredBytes, outcome: ProposedOutcome, context: CommandContext,
    ): PhysicalRecordingOutcome? = null
    /**
     * Only closed financial-observation subtypes may return their immutable target binding.
     * A null/mismatched binding cannot consume a pre-reserved operation ID. Outcome data is not
     * omitted from the normal semantic digest: a RECORDED result still has exact-body identity.
     */
    public fun reservedOperationBinding(normalized: StoredBytes): PayloadDigest? = null
    public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation
}

/** Server-derived binding for constructing the exact authorization requirement. */
public class CommandContext internal constructor(
    public val scope: BranchScope,
    public val originalActorId: DomainId,
    public val operationId: OperationId,
    public val key: CommandKey,
    public val semanticDigest: PayloadDigest,
    /** Kernel-created projection only in the actual writer, never supplied by request or preflight. */
    public val physicalRecording: PhysicalRecordingTransaction? = null,
    /** Actual immutable participant identities; populated in native-free and final physical prepare. */
    public val physicalParticipants: PhysicalRecordingParticipants? = null,
    /** Transient trusted preparation shape only. This is neither serialized nor authority;
     * the actual approval source must still issue/consume the exact protected proof. */
    public val actionApprovalRequested: Boolean = false,
) {
    private var boundAuthorization: AuthorizedAction? = null
    private var boundRequirement: AuthorizationRequirement? = null
    private var attribution: CommandBusinessAttribution? = null

    /**
     * Business DATA only. The exact proof object must have been bound by the kernel in this
     * context, once, after current authorization/approval preparation. Equal or copied proofs,
     * request-provided origins and preparation-only contexts cannot release attribution.
     */
    public fun businessAttribution(authorization: AuthorizedAction,
        requirement: AuthorizationRequirement): CommandBusinessAttribution {
        check(boundAuthorization === authorization && boundRequirement == requirement &&
            authorization.isBoundTo(requirement, originalActorId))
        return checkNotNull(attribution)
    }

    internal fun bindCurrentBusinessAttribution(authorization: AuthorizedAction,
        requirement: AuthorizationRequirement, principal: AuthenticatedPrincipal) {
        check(authorization.approvalId == null && principal.scope == scope && principal.subjectId == originalActorId &&
            authorization.principalKind == principal.kind && authorization.authenticationId == principal.authenticationId &&
            authorization.generation == principal.generation)
        bindBusinessAttribution(authorization, requirement,
            CommandBusinessAttribution(principal.authenticationId, principal.generation))
    }

    internal fun bindBusinessAttribution(authorization: AuthorizedAction,
        requirement: AuthorizationRequirement, value: CommandBusinessAttribution) {
        val binding = checkNotNull(requirement.binding)
        check(boundAuthorization == null && boundRequirement == null && attribution == null &&
            requirement.scope == scope && binding.operationId == operationId && binding.payloadDigest == semanticDigest &&
            authorization.isBoundTo(requirement, originalActorId))
        boundAuthorization = authorization; boundRequirement = requirement.copy(); attribution = value
    }
}

/**
 * Trusted store adapter: read activated identity/account/session/device/grants using
 * this transaction's view. Never return request flags or cached sign-in permissions.
 * The default denies. Durable protected login/account storage is a separate gate.
 */
public fun interface TransactionAuthorizationSource {
    public suspend fun current(principal: AuthenticatedPrincipal, view: CommandReadView): AuthorizationSnapshot?
}

public object UnavailableTransactionAuthorization : TransactionAuthorizationSource {
    override suspend fun current(principal: AuthenticatedPrincipal, view: CommandReadView): AuthorizationSnapshot? = null
}

public class BranchObservation internal constructor(
    public val scope: BranchScope,
    public val authority: AuthorityIdentity,
    public val revision: Revision,
    public val sequence: JournalSequence,
    public val journalHash: PayloadDigest,
    public val recoveryRevision: Revision,
    internal val runtimeFrame: RoomRuntimeHistoryFrame? = null,
)

public enum class RuntimeVerification { VERIFIED, UNAVAILABLE, REFUSED }

/**
 * A qualified protected-runtime adapter, not a request DTO or an epoch comparison.
 * It must establish local storage/writer ownership AND the accepted appointment/custody
 * assumptions. The absence check must cover genesis/authority chain/archives/unknown
 * tails, in this same serialized lookup. MAX(sequence) or a copied healthy flag is not
 * sufficient. No accepting production implementation is supplied by this foundation.
 */
public interface MasterRuntimeVerifier {
    public suspend fun writer(observation: BranchObservation): RuntimeVerification
    public suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity): RuntimeVerification
    /**
     * Complete-history absence for a future observation whose full semantic body does not yet
     * exist. This is NOT inherited from proof of a different current operation's absence. The
     * default refuses: a partial-history/recovered writer cannot reserve guessed new rights.
     */
    public suspend fun reservableOperation(
        observation: BranchObservation, operationId: OperationId, actorId: DomainId,
    ): RuntimeVerification = RuntimeVerification.UNAVAILABLE
}

public object UnqualifiedMasterRuntime : MasterRuntimeVerifier {
    override suspend fun writer(observation: BranchObservation): RuntimeVerification = RuntimeVerification.UNAVAILABLE
    override suspend fun absentOperation(observation: BranchObservation, identity: OperationIdentity): RuntimeVerification = RuntimeVerification.UNAVAILABLE
}

public fun interface MasterClock { public fun now(): UtcInstant }

public enum class DeferredReason {
    AUTHORIZATION_DENIED, WRONG_SCOPE, UNKNOWN_COMMAND, MALFORMED_REQUEST,
    WRITER_NOT_QUALIFIED, HISTORY_INCOMPLETE, RESOURCE_RECONCILIATION_REQUIRED,
    STORAGE_UNCERTAIN, SERVICE_BUSY, RESERVED_OPERATION_NOT_RECORDED, PRECONDITION_EXPIRED,
    PHYSICAL_RECORDING_HELD,
    /** Nonrecording trusted-source hold; not a storage error or durable identity claim. */
    CURRENT_SOURCE_UNAVAILABLE,
}

public sealed interface MutationReply {
    /** Only published after the OUTER commit successfully completes; construction is not publication. */
    public class Recorded internal constructor(
        public val operationId: OperationId,
        public val originalActorId: DomainId,
        public val committed: Boolean,
        public val code: String,
        public val result: StoredBytes,
        /** Sequence is meaningful only together with this original authority epoch. */
        public val authorityEpoch: Revision,
        public val sequence: JournalSequence,
        public val recordedAt: UtcInstant,
        public val replayed: Boolean,
        /** Exact master certificate, NOT a physical prompt. Always null on replay/lookup. */
        public val physicalStart: PhysicalRecordingCommittedStart? = null,
    ) : MutationReply
    /** Not a durable REJECTED or NOT_RECORDED. Retain the original operation ID. */
    public class Deferred(public val operationId: OperationId, public val reason: DeferredReason) : MutationReply
    public class IdentityConflict internal constructor(public val operationId: OperationId) : MutationReply
}

public sealed interface LookupReply {
    public class Found internal constructor(public val result: MutationReply.Recorded) : LookupReply
    public class AbsentAtCurrentWriter internal constructor(public val operationId: OperationId) : LookupReply
    public class Deferred(public val operationId: OperationId, public val reason: DeferredReason) : LookupReply
    public class IdentityConflict internal constructor(public val operationId: OperationId) : LookupReply
}

internal const val MAX_STORED_BYTES: Int = 65_536
internal const val MAX_EFFECTS: Int = 128
internal const val MAX_JOBS: Int = 32
internal const val SYNC_JOB: String = "journal.upload"
internal fun requireProtocolName(value: String) {
    require(value.length in 1..96 && value.all { it in 'a'..'z' || it in '0'..'9' || it in "._/-" })
}

internal fun BranchScope.storageKey(): String = "${organizationId.value}/${companyId.value}/${branchId.value}"
