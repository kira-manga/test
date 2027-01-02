package com.ukkera.pos.security

import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Money
import com.ukkera.pos.types.Revision
import kotlinx.serialization.Serializable

/**
 * Reusable, Branch-Manager-customizable role & permission template model (#300 / #715).
 *
 * Roles are **editable permission templates**, never hardcoded static authority boundaries.
 * Any employee's effective [ActivatedLocalPolicy] is composed from a store-customized role
 * template plus optional per-employee grant additions, removals, or monetary ceiling overrides,
 * then enforced solely by [Authorization] on the Master.
 *
 * Security invariants preserved unconditionally:
 * - Only local-realm actions ([Authorization.localRealmAllows]) may appear in a branch role template.
 * - Monetary/percentage actions fail closed unless explicit finite ceilings or explicit
 *   [NoMonetaryCeiling] are declared (absence of a limit never means infinity).
 * - Self-approval actions are explicit per template/employee policy (empty by default).
 */
@Serializable
public data class BranchRoleGrantTemplateV1(
    public val action: SecurityAction,
    public val verb: PermissionVerb,
    public val effect: GrantEffect = GrantEffect.ALLOW,
    public val ownerAccess: OwnerAccess = OwnerAccess.OWN_ONLY,
    public val maximumAmountCurrency: Currency? = null,
    public val maximumAmountMinor: Long? = null,
    public val noMonetaryCeilingCurrency: Currency? = null,
    public val maximumPercentageBasisPoints: Int? = null,
    public val targetIds: Set<DomainId>? = null,
) {
    init {
        require(AuthorizationEvaluator.localRealmAllows(action)) {
            "Branch role template cannot include non-local-realm action $action"
        }
        require((maximumAmountCurrency == null) == (maximumAmountMinor == null)) {
            "maximumAmountCurrency and maximumAmountMinor must be provided together"
        }
        require(maximumAmountMinor == null || maximumAmountMinor >= 0L) {
            "maximumAmountMinor must be non-negative"
        }
        require(maximumAmountMinor == null || noMonetaryCeilingCurrency == null) {
            "Choose a finite monetary ceiling or explicit noMonetaryCeilingCurrency, not both"
        }
        require(maximumPercentageBasisPoints == null || maximumPercentageBasisPoints in 0..10_000) {
            "maximumPercentageBasisPoints must be in 0..10000"
        }
        require(targetIds == null || targetIds.size in 1..64) {
            "targetIds must be null or contain 1..64 distinct IDs"
        }
        if (effect == GrantEffect.ALLOW) {
            if (action == SecurityAction.KITCHEN_TASK ||
                action == SecurityAction.RECOVERY_ACTIVATION ||
                action == SecurityAction.RECOVERY_RECONCILIATION
            ) {
                require(targetIds != null) {
                    "Action $action requires explicit bounded targetIds on ALLOW grants"
                }
            }
            when (action.requiredLimits) {
                RequiredLimits.NONE -> Unit
                RequiredLimits.AMOUNT -> require(maximumAmountMinor != null || noMonetaryCeilingCurrency != null) {
                    "Action $action requires an explicit finite monetary ceiling or explicit noMonetaryCeilingCurrency"
                }
                RequiredLimits.AMOUNT_AND_PERCENTAGE -> {
                    require(maximumAmountMinor != null || noMonetaryCeilingCurrency != null) {
                        "Action $action requires an explicit finite monetary ceiling or explicit noMonetaryCeilingCurrency"
                    }
                    require(maximumPercentageBasisPoints != null) {
                        "Action $action requires an explicit maximumPercentageBasisPoints"
                    }
                }
            }
        }
    }

    public fun toPermissionGrant(scope: BranchScope, actorId: DomainId): PermissionGrant {
        val limits = PermissionLimits(
            maximumAmount = if (maximumAmountCurrency != null && maximumAmountMinor != null) {
                Money(maximumAmountCurrency, maximumAmountMinor)
            } else null,
            maximumPercentageBasisPoints = maximumPercentageBasisPoints,
            noMonetaryCeiling = noMonetaryCeilingCurrency?.let(::NoMonetaryCeiling),
        )
        return PermissionGrant(
            permission = Permission(action, verb),
            scope = scope,
            effect = effect,
            limits = limits,
            ownerAccess = ownerAccess,
            namedSubjectId = actorId,
            targetIds = targetIds,
        )
    }
}

@Serializable
public data class BranchRoleTemplateV1(
    public val templateId: DomainId,
    public val displayName: String,
    public val revision: Revision,
    public val grants: List<BranchRoleGrantTemplateV1>,
    public val maximumConcurrentSessions: Int = 1,
    public val approvalValidityMillis: Long = 60_000L,
    public val namedSelfApprovalActions: Set<SecurityAction> = emptySet(),
    public val archived: Boolean = false,
) {
    init {
        val trimmed = displayName.trim()
        require(trimmed.length in 1..128) { "Role displayName must be 1..128 non-blank chars" }
        require(grants.size <= 256) { "Role template cannot exceed 256 grants" }
        require(grants.map { Permission(it.action, it.verb) }.distinct().size == grants.size) {
            "Role template cannot contain duplicate (action, verb) grants"
        }
        require(maximumConcurrentSessions in 1..16) { "maximumConcurrentSessions must be in 1..16" }
        require(approvalValidityMillis in 1L..600_000L) { "approvalValidityMillis must be in 1..600000 ms" }
        require(namedSelfApprovalActions.size <= 256) { "namedSelfApprovalActions exceeds bound" }
        require(namedSelfApprovalActions.all(AuthorizationEvaluator::localRealmAllows)) {
            "Self-approval actions must be within local branch realm"
        }
    }

    /** Returns an updated template with [grant] added or replacing any existing entry for the same action+verb. */
    public fun withGrant(grant: BranchRoleGrantTemplateV1, nextRevision: Revision = revision.next()): BranchRoleTemplateV1 {
        val filtered = grants.filterNot { it.action == grant.action && it.verb == grant.verb }
        return copy(revision = nextRevision, grants = filtered + grant)
    }

    /** Returns an updated template with [action]+[verb] removed. */
    public fun withoutGrant(
        action: SecurityAction,
        verb: PermissionVerb,
        nextRevision: Revision = revision.next(),
    ): BranchRoleTemplateV1 = copy(
        revision = nextRevision,
        grants = grants.filterNot { it.action == action && it.verb == verb },
    )
}

/**
 * Composes an employee's next [ActivatedLocalPolicy] from a store-customized [BranchRoleTemplateV1]
 * plus optional per-employee additions, revocations, or ceiling overrides (#300 / #715).
 */
public object BranchRolePolicyComposerV1 {
    /** Public local-realm eligibility check for UI role template editors (Master still enforces). */
    public fun isLocalRealmAction(action: SecurityAction): Boolean = AuthorizationEvaluator.localRealmAllows(action)

    public fun composeNextPolicy(
        scope: BranchScope,
        actorId: DomainId,
        previousPolicyRevision: Revision,
        roleTemplate: BranchRoleTemplateV1,
        additionalGrants: List<BranchRoleGrantTemplateV1> = emptyList(),
        revokedPermissions: Set<Permission> = emptySet(),
        throttlePolicy: ThrottlePolicy = ThrottlePolicy(),
        employeeCreationConfiguration: LocalEmployeeCreationConfigurationV1? = null,
    ): ActivatedLocalPolicy {
        require(!roleTemplate.archived) { "Cannot compose employee policy from archived role template ${roleTemplate.templateId}" }
        // Strict fail-closed DENY-wins composition matching AuthorizationEvaluator:
        // any explicit DENY in the role template or additionalGrants always wins over ALLOW
        // and cannot be silently stripped by revokedPermissions.
        val explicitDenies = LinkedHashMap<Permission, BranchRoleGrantTemplateV1>()
        val mergedAllows = LinkedHashMap<Permission, BranchRoleGrantTemplateV1>()
        for (g in roleTemplate.grants) {
            val key = Permission(g.action, g.verb)
            if (g.effect == GrantEffect.DENY) {
                explicitDenies[key] = g
            } else if (key !in revokedPermissions) {
                mergedAllows[key] = g
            }
        }
        for (g in additionalGrants) {
            val key = Permission(g.action, g.verb)
            if (g.effect == GrantEffect.DENY) {
                explicitDenies[key] = g
                mergedAllows.remove(key)
            } else if (key !in explicitDenies && key !in revokedPermissions) {
                mergedAllows[key] = g
            }
        }
        val merged = LinkedHashMap<Permission, BranchRoleGrantTemplateV1>(mergedAllows.size + explicitDenies.size)
        for ((k, v) in mergedAllows) {
            if (k !in explicitDenies) merged[k] = v
        }
        for ((k, v) in explicitDenies) {
            merged[k] = v
        }
        val effectiveGrants = merged.values.map { it.toPermissionGrant(scope, actorId) }
        val needsApprovalPolicy = effectiveGrants.any {
            it.effect == GrantEffect.ALLOW && it.permission.verb == PermissionVerb.APPROVE
        } || roleTemplate.namedSelfApprovalActions.isNotEmpty()
        val approvalPolicy = if (needsApprovalPolicy) {
            LocalApprovalPolicy(
                validForMillis = roleTemplate.approvalValidityMillis,
                namedSelfApprovalActions = roleTemplate.namedSelfApprovalActions,
            )
        } else {
            null
        }
        return ActivatedLocalPolicy(
            scope = scope,
            actorId = actorId,
            revision = previousPolicyRevision.next(),
            grants = effectiveGrants,
            sessionPolicy = LocalSessionPolicy(roleTemplate.maximumConcurrentSessions),
            throttlePolicy = throttlePolicy,
            approvalPolicy = approvalPolicy,
            employeeCreationConfiguration = employeeCreationConfiguration,
        )
    }
}

/**
 * Pure non-escalation review for Branch-Manager runtime employee policy updates (#300 / #715).
 * Enforces exact branch scope, local-realm actions only, explicit required limits, strict operator
 * grant/limit/ownerAccess containment, no administrative/recovery/setup/lifecycle grant expansion,
 * no onward delegationCeiling or employeeCreationConfiguration minting, and operator-bounded
 * self-approval actions. The actual Master writer must invoke this inside its serialized security
 * transaction against the operator's CURRENT protected policy.
 */
public object BranchEmployeePolicyUpdateReviewV1 {
    private val RESTRICTED_ACTIONS: Set<SecurityAction> = setOf(
        SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
        SecurityAction.DEVICE_ADMINISTRATION,
        SecurityAction.RECOVERY_COPY,
        SecurityAction.RECOVERY_ACTIVATION,
        SecurityAction.RECOVERY_RECONCILIATION,
        SecurityAction.MASTER_LIFECYCLE,
        SecurityAction.SETUP_BUSINESS_GO_LIVE,
        SecurityAction.SETUP_CONFIGURATION_SETTLE,
        SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
        SecurityAction.SETUP_OPENING_SETTLE,
        SecurityAction.SETUP_RESULT_READ,
        SecurityAction.SETUP_CHECKPOINTS_READ,
        SecurityAction.SETUP_RESULT_DELIVERY_ACKNOWLEDGE,
    )

    public fun isPermitted(
        scope: BranchScope,
        operatorId: DomainId,
        operatorPolicy: ActivatedLocalPolicy,
        previousPolicy: ActivatedLocalPolicy,
        nextPolicy: ActivatedLocalPolicy,
    ): Boolean {
        if (operatorPolicy.scope != scope || operatorPolicy.actorId != operatorId) {
            return false
        }
        if (nextPolicy.scope != scope || previousPolicy.scope != scope || nextPolicy.actorId != previousPolicy.actorId) {
            return false
        }
        if (!throttleNotWeakened(previousPolicy.throttlePolicy, nextPolicy.throttlePolicy)) {
            return false
        }
        val maxAllowedSessions = maxOf(
            previousPolicy.sessionPolicy.maximumConcurrentSessions,
            operatorPolicy.sessionPolicy.maximumConcurrentSessions,
        )
        if (nextPolicy.sessionPolicy.maximumConcurrentSessions > maxAllowedSessions) {
            return false
        }
        val nextApproval = nextPolicy.approvalPolicy
        if (nextApproval != null) {
            val opApproval = operatorPolicy.approvalPolicy
            val prevApproval = previousPolicy.approvalPolicy
            if (opApproval != null) {
                if (nextApproval.validForMillis > opApproval.validForMillis) return false
            } else if (prevApproval != null) {
                if (nextApproval.validForMillis > prevApproval.validForMillis) return false
            } else {
                // Forbid minting approvalPolicy when neither operator nor target previously held one.
                return false
            }
        }
        val nextCreationCfg = nextPolicy.employeeCreationConfiguration
        if (nextCreationCfg != null && nextCreationCfg.contentDigest != previousPolicy.employeeCreationConfiguration?.contentDigest) {
            return false
        }
        val operatorSelfApprovals = operatorPolicy.approvalPolicy?.namedSelfApprovalActions.orEmpty()
        val nextSelfApprovals = nextPolicy.approvalPolicy?.namedSelfApprovalActions.orEmpty()
        if (!nextSelfApprovals.all { it in operatorSelfApprovals && AuthorizationEvaluator.localRealmAllows(it) }) {
            return false
        }
        val operatorGrants = operatorPolicy.grants.filter {
            scopeCovers(it.scope, scope) && (it.namedSubjectId == null || it.namedSubjectId == operatorId)
        }
        val previousGrants = previousPolicy.grants.filter {
            scopeCovers(it.scope, scope) && (it.namedSubjectId == null || it.namedSubjectId == nextPolicy.actorId)
        }
        // Protect superior/senior-admin accounts: an operator cannot modify or strip an account
        // holding RESTRICTED_ACTIONS grants that the operator does not themselves hold.
        for (prevGrant in previousGrants) {
            if (prevGrant.effect == GrantEffect.ALLOW && prevGrant.permission.action in RESTRICTED_ACTIONS) {
                val opCoveringPrev = operatorGrants.filter { it.permission == prevGrant.permission }
                if (opCoveringPrev.any { it.effect == GrantEffect.DENY && targetsOverlap(it, prevGrant) }) return false
                if (opCoveringPrev.none {
                        it.effect == GrantEffect.ALLOW && grantCovers(it, prevGrant, scope, requireDelegationCeiling = false)
                    }
                ) {
                    return false
                }
            }
        }
        for (grant in nextPolicy.grants) {
            if (grant.scope != scope) return false
            if (!AuthorizationEvaluator.localRealmAllows(grant.permission.action)) return false
            if (grant.namedSubjectId != null && grant.namedSubjectId != nextPolicy.actorId) return false
            if (grant.effect == GrantEffect.DENY) continue
            if (grant.delegationCeiling != null) return false
            when (grant.permission.action.requiredLimits) {
                RequiredLimits.NONE -> Unit
                RequiredLimits.AMOUNT -> {
                    if (grant.limits.maximumAmount == null && grant.limits.noMonetaryCeiling == null) return false
                }
                RequiredLimits.AMOUNT_AND_PERCENTAGE -> {
                    if ((grant.limits.maximumAmount == null && grant.limits.noMonetaryCeiling == null) ||
                        grant.limits.maximumPercentageBasisPoints == null
                    ) {
                        return false
                    }
                }
            }
            val prevMatching = previousGrants.filter { it.permission == grant.permission }
            val preservedFromPrevious = prevMatching.none { it.effect == GrantEffect.DENY && targetsOverlap(it, grant) } &&
                prevMatching.any {
                    it.effect == GrantEffect.ALLOW && grantCovers(it, grant, scope, requireDelegationCeiling = false)
                }
            if (grant.permission.action in RESTRICTED_ACTIONS && !preservedFromPrevious) {
                return false
            }
            val opMatching = operatorGrants.filter { it.permission == grant.permission }
            if (opMatching.any { it.effect == GrantEffect.DENY && targetsOverlap(it, grant) }) return false
            // Newly added or expanded grants require an explicit non-null operator delegationCeiling
            // (matching LocalEmployeeDelegationReviewV1), preventing two-step create + update bypass.
            val requireCeiling = !preservedFromPrevious
            if (opMatching.none {
                    it.effect == GrantEffect.ALLOW && grantCovers(it, grant, scope, requireDelegationCeiling = requireCeiling)
                }
            ) {
                return false
            }
        }
        return true
    }

    private fun throttleNotWeakened(previous: ThrottlePolicy, next: ThrottlePolicy): Boolean =
        next.freeFailures <= previous.freeFailures &&
            next.initialDelayMillis >= previous.initialDelayMillis &&
            next.maximumDelayMillis >= previous.maximumDelayMillis &&
            next.attemptTimeoutMillis <= previous.attemptTimeoutMillis

    private fun scopeCovers(parent: TenantScope, child: BranchScope): Boolean = when (parent) {
        is BranchScope -> parent == child
        is CompanyScope -> parent == child.company()
    }

    private fun grantCovers(
        parent: PermissionGrant,
        child: PermissionGrant,
        branchScope: BranchScope,
        requireDelegationCeiling: Boolean,
    ): Boolean {
        if (!scopeCovers(parent.scope, branchScope)) return false
        if (!targetsContain(parent, child)) return false
        if (child.ownerAccess == OwnerAccess.ANY_OWNER && parent.ownerAccess != OwnerAccess.ANY_OWNER) return false
        val required = child.permission.action.requiredLimits
        if (!limitsContain(parent.limits, child.limits, required)) return false
        val ceiling = parent.delegationCeiling
        if (requireDelegationCeiling) {
            if (ceiling == null) return false
            if (!limitsContain(ceiling, child.limits, required)) return false
        } else if (ceiling != null && !limitsContain(ceiling, child.limits, required)) {
            return false
        }
        return true
    }

    private fun targetsContain(parent: PermissionGrant, child: PermissionGrant): Boolean {
        val parentTargets = parent.targetIds ?: return true
        val childTargets = child.targetIds ?: return false
        return parentTargets.containsAll(childTargets)
    }

    private fun targetsOverlap(left: PermissionGrant, right: PermissionGrant): Boolean {
        val leftTargets = left.targetIds ?: return true
        val rightTargets = right.targetIds ?: return true
        return leftTargets.any { it in rightTargets }
    }

    private fun limitsContain(
        upper: PermissionLimits,
        lower: PermissionLimits,
        required: RequiredLimits,
    ): Boolean {
        val amount = lower.maximumAmount
        val noCeiling = lower.noMonetaryCeiling
        if (required != RequiredLimits.NONE || amount != null || noCeiling != null) {
            if (amount != null) {
                val maximum = upper.maximumAmount
                if (maximum != null) {
                    if (maximum.currency != amount.currency || amount.minor > maximum.minor) return false
                } else if (upper.noMonetaryCeiling?.currency != amount.currency) {
                    return false
                }
            } else {
                if (noCeiling == null || upper.noMonetaryCeiling?.currency != noCeiling.currency) return false
            }
        }
        if (required == RequiredLimits.AMOUNT_AND_PERCENTAGE || lower.maximumPercentageBasisPoints != null) {
            val lowerPercentage = lower.maximumPercentageBasisPoints ?: return false
            val upperPercentage = upper.maximumPercentageBasisPoints ?: return false
            if (lowerPercentage > upperPercentage) return false
        }
        return true
    }
}

/**
 * Sensible editable starter templates per Decision #3 (#300).
 * Branch Managers may freely customize, add, remove, or adjust ceilings on any template per store.
 */
public object BranchRoleTemplateDefaultsV1 {
    public fun cashierTemplate(
        templateId: DomainId,
        currency: Currency = Currency.EGP,
        defaultCollectionCeilingMinor: Long = 500_000L,
        allowDirectReturnAcceptance: Boolean = false,
        directReturnCeilingMinor: Long? = null,
    ): BranchRoleTemplateV1 {
        val base = mutableListOf(
            BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.FLOOR_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_HANDOFF, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.CUSTOMER_RECEIPT_RECORD, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_OPEN, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_MOVE, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_TRANSFER, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_RECEIVE, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            // CASH_CLOSE handlers evaluate LimitUse.Monetary(counted) even though CASH_CLOSE.requiredLimits == NONE.
            BranchRoleGrantTemplateV1(SecurityAction.CASH_CLOSE, PermissionVerb.PERFORM, noMonetaryCeilingCurrency = currency),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_BEGIN, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_ATTEST, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_FINALIZE, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_FINALIZE_ZERO, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.DISCOUNT, PermissionVerb.REQUEST, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor, maximumPercentageBasisPoints = 5_000),
            BranchRoleGrantTemplateV1(SecurityAction.PRICE_OVERRIDE, PermissionVerb.REQUEST, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor, maximumPercentageBasisPoints = 5_000),
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_ACCEPT, PermissionVerb.REQUEST, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.REFUND_RECORD, PermissionVerb.REQUEST, maximumAmountCurrency = currency, maximumAmountMinor = defaultCollectionCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM),
        )
        if (allowDirectReturnAcceptance) {
            val ceiling = requireNotNull(directReturnCeilingMinor) {
                "Direct return acceptance requires an explicit monetary ceiling"
            }
            base += BranchRoleGrantTemplateV1(SecurityAction.RETURN_CLAIM, PermissionVerb.PERFORM)
            base += BranchRoleGrantTemplateV1(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM)
            base += BranchRoleGrantTemplateV1(
                SecurityAction.RETURN_ACCEPT,
                PermissionVerb.PERFORM,
                maximumAmountCurrency = currency,
                maximumAmountMinor = ceiling,
            )
            base += BranchRoleGrantTemplateV1(
                SecurityAction.REFUND_RECORD,
                PermissionVerb.PERFORM,
                maximumAmountCurrency = currency,
                maximumAmountMinor = ceiling,
            )
        }
        return BranchRoleTemplateV1(
            templateId = templateId,
            displayName = if (allowDirectReturnAcceptance) "Cashier (Direct Returns)" else "Cashier",
            revision = Revision(1),
            grants = base,
            maximumConcurrentSessions = 1,
        )
    }

    public fun branchManagerTemplate(
        templateId: DomainId,
        currency: Currency = Currency.EGP,
        defaultMonetaryCeilingMinor: Long = 5_000_000L,
        defaultMaxDiscountBasisPoints: Int = 5_000,
    ): BranchRoleTemplateV1 = BranchRoleTemplateV1(
        templateId = templateId,
        displayName = "Branch Manager",
        revision = Revision(1),
        grants = listOf(
            BranchRoleGrantTemplateV1(SecurityAction.CATALOG_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.CATALOG_ACTIVATE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.CATALOG_AUDIT_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.BRANCH_PRICE_EDIT, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.FLOOR_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.FLOOR_CONFIGURE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.TENDER_CONFIGURE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.WAREHOUSE_CONFIGURE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.OPENING_INVENTORY_APPROVE, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.INVENTORY_QUANTITY_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.INVENTORY_COST_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.INVENTORY_ADJUST, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.SUPPLIER_ADMINISTRATION, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_APPROVE, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_APPROVE, PermissionVerb.APPROVE, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_DOCUMENT_CAPTURE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_DOCUMENT_ATTACH, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_DOCUMENT_READ, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_INVOICE_CAPTURE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.PURCHASING_INVOICE_MATCH_RECOGNIZE, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.SUPPLIER_CASH_SETTLE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.SUPPLIER_CASH_RESOLVE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_CREATE, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_READ, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_EDIT, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_HANDOFF, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER),
            BranchRoleGrantTemplateV1(SecurityAction.ORDER_REASSIGN, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.CUSTOMER_RECEIPT_RECORD, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_READ, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_OPEN, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_MOVE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_TRANSFER, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_RECEIVE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            // CASH_CLOSE handlers evaluate LimitUse.Monetary(counted) even though CASH_CLOSE.requiredLimits == NONE.
            BranchRoleGrantTemplateV1(SecurityAction.CASH_CLOSE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, noMonetaryCeilingCurrency = currency),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_BEGIN, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_ATTEST, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_RESOLVE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_FINALIZE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.COLLECTION_FINALIZE_ZERO, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.DISCOUNT, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.DISCOUNT, PermissionVerb.REQUEST, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.DISCOUNT, PermissionVerb.APPROVE, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.PRICE_OVERRIDE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.PRICE_OVERRIDE, PermissionVerb.REQUEST, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.PRICE_OVERRIDE, PermissionVerb.APPROVE, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor, maximumPercentageBasisPoints = defaultMaxDiscountBasisPoints),
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_CLAIM, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_RECEIPT_LOOKUP, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_ACCEPT, PermissionVerb.PERFORM, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_ACCEPT, PermissionVerb.REQUEST, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.RETURN_ACCEPT, PermissionVerb.APPROVE, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.REFUND_RECORD, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.REFUND_RECORD, PermissionVerb.REQUEST, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.REFUND_RESOLVE, PermissionVerb.PERFORM, ownerAccess = OwnerAccess.ANY_OWNER, maximumAmountCurrency = currency, maximumAmountMinor = defaultMonetaryCeilingMinor),
            BranchRoleGrantTemplateV1(SecurityAction.CASH_REVIEW, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.BRANCH_REPORT, PermissionVerb.PERFORM),
            BranchRoleGrantTemplateV1(SecurityAction.OPERATION_RESULT_RECOVERY, PermissionVerb.PERFORM),
        ),
        maximumConcurrentSessions = 2,
    )
}
