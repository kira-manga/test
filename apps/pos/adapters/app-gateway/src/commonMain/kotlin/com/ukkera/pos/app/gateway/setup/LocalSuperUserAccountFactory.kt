package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.app.setup.LocalEmployeeRolePreset
import com.ukkera.pos.security.ActivatedLocalPolicy
import com.ukkera.pos.security.BranchScope
import com.ukkera.pos.security.GrantEffect
import com.ukkera.pos.security.LocalAccountProvisioning
import com.ukkera.pos.security.LocalApprovalPolicy
import com.ukkera.pos.security.LocalEmployeeCreationAuthenticationProfileV1
import com.ukkera.pos.security.LocalEmployeeCreationConfigurationV1
import com.ukkera.pos.security.LocalLoginIdentifier
import com.ukkera.pos.security.LocalSessionPolicy
import com.ukkera.pos.security.LocalTokenPolicy
import com.ukkera.pos.security.NoMonetaryCeiling
import com.ukkera.pos.security.OwnerAccess
import com.ukkera.pos.security.Permission
import com.ukkera.pos.security.PermissionGrant
import com.ukkera.pos.security.PermissionLimits
import com.ukkera.pos.security.PermissionVerb
import com.ukkera.pos.security.RequiredLimits
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.security.ThrottlePolicy
import com.ukkera.pos.types.Currency
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision

private val NON_LOCAL_HUMAN_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.COMPANY_STRUCTURE,
    SecurityAction.COMPANY_PEOPLE,
    SecurityAction.COMPANY_CATALOG,
    SecurityAction.COMPANY_POLICY,
    SecurityAction.COMPANY_REPORT,
    SecurityAction.DEVICE_STATUS,
    SecurityAction.MASTER_COMMIT,
    SecurityAction.CENTRAL_INGESTION,
    // Excluded from frozen LocalBranchInstallationV2 wire action table (74-action set).
    SecurityAction.BRANCH_ACTIVITY_ACTIVATE,
)

private val PURE_ADMINISTER_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.CATALOG_ACTIVATE,
    SecurityAction.WAREHOUSE_CONFIGURE,
    SecurityAction.TENDER_CONFIGURE,
    SecurityAction.OPENING_INVENTORY_APPROVE,
    SecurityAction.LOCAL_ACCOUNT_ADMINISTRATION,
    SecurityAction.DEVICE_ADMINISTRATION,
    SecurityAction.MASTER_LIFECYCLE,
    SecurityAction.SUPPLIER_ADMINISTRATION,
    SecurityAction.FLOOR_CONFIGURE,
    SecurityAction.RECOVERY_COPY,
    SecurityAction.RECOVERY_ACTIVATION,
    SecurityAction.RECOVERY_RECONCILIATION,
    SecurityAction.SETUP_CONFIGURATION_SETTLE,
    SecurityAction.SETUP_CATALOG_IMPORT_SETTLE,
    SecurityAction.SETUP_OPENING_SETTLE,
)

/**
 * Operational actions where non-manager presets (Cashier, Inventory, Returns) require [PermissionVerb.PERFORM],
 * while Owners / Full Admins additionally require [PermissionVerb.ADMINISTER] for administrative configuration,
 * setup visibility, station configuration, or master-level recovery.
 */
private val DUAL_PERFORM_AND_ADMINISTER_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.CASH_CONFIGURE,
    SecurityAction.FLOOR_READ,
    SecurityAction.OPERATION_RESULT_RECOVERY,
    SecurityAction.KITCHEN_TASK,
)

internal val ADMINISTER_ACTIONS: Set<SecurityAction> =
    PURE_ADMINISTER_ACTIONS +
        DUAL_PERFORM_AND_ADMINISTER_ACTIONS +
        setOf(SecurityAction.PURCHASING_APPROVE, SecurityAction.INVENTORY_ADJUST)

private val EXPORT_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.BRANCH_REPORT,
    SecurityAction.PURCHASING_DOCUMENT_READ,
)

private val MANAGER_EXPORT_ACTIONS: Set<SecurityAction> = setOf(
    SecurityAction.PURCHASING_READ,
    SecurityAction.INVENTORY_QUANTITY_READ,
    SecurityAction.INVENTORY_COST_READ,
)

private fun verbsForAction(action: SecurityAction, includeApproveAndRequest: Boolean): List<PermissionVerb> = buildList {
    when (action) {
        in PURE_ADMINISTER_ACTIONS -> {
            add(PermissionVerb.ADMINISTER)
            if (includeApproveAndRequest) add(PermissionVerb.PERFORM)
        }
        in DUAL_PERFORM_AND_ADMINISTER_ACTIONS -> {
            if (includeApproveAndRequest) add(PermissionVerb.ADMINISTER)
            add(PermissionVerb.PERFORM)
        }
        SecurityAction.PURCHASING_APPROVE -> {
            add(PermissionVerb.ADMINISTER)
            add(PermissionVerb.PERFORM)
            if (includeApproveAndRequest) {
                add(PermissionVerb.REQUEST)
                add(PermissionVerb.APPROVE)
            }
        }
        SecurityAction.INVENTORY_ADJUST -> {
            if (includeApproveAndRequest) add(PermissionVerb.ADMINISTER)
            add(PermissionVerb.PERFORM)
            if (includeApproveAndRequest) {
                add(PermissionVerb.REQUEST)
                add(PermissionVerb.APPROVE)
            }
        }
        in EXPORT_ACTIONS -> {
            add(PermissionVerb.PERFORM)
            add(PermissionVerb.EXPORT)
        }
        in MANAGER_EXPORT_ACTIONS -> {
            add(PermissionVerb.PERFORM)
            if (includeApproveAndRequest) add(PermissionVerb.EXPORT)
        }
        else -> {
            add(PermissionVerb.PERFORM)
            if (includeApproveAndRequest) add(PermissionVerb.APPROVE)
        }
    }
}

/** All branch-level operational, catalog, inventory, purchasing, reporting, and management actions. */
public val ALL_SUPER_USER_LOCAL_ACTIONS: Set<SecurityAction> =
    SecurityAction.entries.filterNotTo(LinkedHashSet()) { it in NON_LOCAL_HUMAN_ACTIONS }

/** Standard commercial preset action sets selectable during employee registration or management. */
public fun defaultActionsForRolePreset(role: LocalEmployeeRolePreset): Set<SecurityAction> = when (role) {
    LocalEmployeeRolePreset.CASHIER -> setOf(
        SecurityAction.CATALOG_READ,
        SecurityAction.ORDER_CREATE,
        SecurityAction.ORDER_READ,
        SecurityAction.ORDER_EDIT,
        SecurityAction.CASH_READ,
        SecurityAction.CASH_OPEN,
        SecurityAction.CASH_MOVE,
        SecurityAction.CASH_TRANSFER,
        SecurityAction.CASH_RECEIVE,
        SecurityAction.CASH_CLOSE,
        SecurityAction.COLLECTION_BEGIN,
        SecurityAction.COLLECTION_ATTEST,
        SecurityAction.COLLECTION_FINALIZE,
        SecurityAction.COLLECTION_FINALIZE_ZERO,
        SecurityAction.OPERATION_RESULT_RECOVERY,
    )
    LocalEmployeeRolePreset.INVENTORY -> setOf(
        SecurityAction.CATALOG_READ,
        SecurityAction.INVENTORY_QUANTITY_READ,
        SecurityAction.PURCHASING_READ,
        SecurityAction.INVENTORY_COST_READ,
        SecurityAction.INVENTORY_ADJUST,
        SecurityAction.CATALOG_ACTIVATE,
        SecurityAction.WAREHOUSE_CONFIGURE,
        SecurityAction.CASH_CONFIGURE,
        SecurityAction.TENDER_CONFIGURE,
        SecurityAction.OPENING_INVENTORY_APPROVE,
    )
    LocalEmployeeRolePreset.RETURNS_REFUNDS -> setOf(
        SecurityAction.ORDER_READ,
        SecurityAction.RETURN_CLAIM,
        SecurityAction.RETURN_RECEIPT_LOOKUP,
        SecurityAction.RETURN_ACCEPT,
        SecurityAction.REFUND_RECORD,
        SecurityAction.OPERATION_RESULT_RECOVERY,
    )
    LocalEmployeeRolePreset.MANAGER -> ALL_SUPER_USER_LOCAL_ACTIONS
}

/** Standard delegated employee authentication profiles for Super-User Owners and Managers. */
public fun defaultSuperUserEmployeeCreationConfiguration(): LocalEmployeeCreationConfigurationV1 {
    val standardThrottle = ThrottlePolicy(
        freeFailures = 5,
        initialDelayMillis = 1_000L,
        maximumDelayMillis = 5L * 60_000L,
        attemptTimeoutMillis = 30_000L,
    )
    val standardToken = LocalTokenPolicy(
        accessLifetimeMillis = 60L * 60_000L,
        workLifetimeMillis = 12L * 3_600_000L,
    )
    val shortShiftToken = LocalTokenPolicy(
        accessLifetimeMillis = 30L * 60_000L,
        workLifetimeMillis = 8L * 3_600_000L,
    )
    val profiles = buildList {
        for (sessions in listOf(1, 2, 4)) {
            add(
                LocalEmployeeCreationAuthenticationProfileV1(
                    sessionPolicy = LocalSessionPolicy(sessions),
                    throttlePolicy = standardThrottle,
                    tokenPolicy = standardToken,
                    approvalPolicy = null,
                    namedRecipientId = null,
                ),
            )
            add(
                LocalEmployeeCreationAuthenticationProfileV1(
                    sessionPolicy = LocalSessionPolicy(sessions),
                    throttlePolicy = standardThrottle,
                    tokenPolicy = shortShiftToken,
                    approvalPolicy = null,
                    namedRecipientId = null,
                ),
            )
        }
    }
    return LocalEmployeeCreationConfigurationV1.capture(profiles)
}

/**
 * Produces the Revision(1) policy upgrade attaching [defaultSuperUserEmployeeCreationConfiguration]
 * and [SecurityAction.BRANCH_ACTIVITY_ACTIVATE] grants to a newly installed Quick-Store Super-User
 * Owner (since frozen genesis packet V2 requires `employeeCreationConfiguration == null` and the
 * 74-action wire table excluding `BRANCH_ACTIVITY_ACTIVATE` at Revision 0, whereas Revision 1+
 * `LocalEmployeePolicyActivationDefinition` encodes the full `SecurityAction.entries` set).
 */
public fun buildSuperUserCreationPolicyUpgrade(basePolicy: ActivatedLocalPolicy): ActivatedLocalPolicy {
    val existingActions = basePolicy.grants.map { it.permission }.toSet()
    val extraBranchActivityGrants = listOf(PermissionVerb.ADMINISTER, PermissionVerb.PERFORM)
        .map { verb -> Permission(SecurityAction.BRANCH_ACTIVITY_ACTIVATE, verb) }
        .filterNot { it in existingActions }
        .map { permission ->
            PermissionGrant(
                permission = permission,
                scope = basePolicy.scope,
                effect = GrantEffect.ALLOW,
                limits = PermissionLimits(),
                ownerAccess = OwnerAccess.ANY_OWNER,
                namedSubjectId = basePolicy.actorId,
                delegationCeiling = PermissionLimits(),
            )
        }
    val upgradedApprovalPolicy = basePolicy.approvalPolicy?.let { approval ->
        LocalApprovalPolicy(
            validForMillis = approval.validForMillis,
            namedSelfApprovalActions = approval.namedSelfApprovalActions + SecurityAction.BRANCH_ACTIVITY_ACTIVATE,
        )
    }
    return ActivatedLocalPolicy(
        scope = basePolicy.scope,
        actorId = basePolicy.actorId,
        revision = basePolicy.revision.next(),
        grants = basePolicy.grants + extraBranchActivityGrants,
        sessionPolicy = basePolicy.sessionPolicy,
        throttlePolicy = basePolicy.throttlePolicy,
        approvalPolicy = upgradedApprovalPolicy,
        employeeCreationConfiguration = defaultSuperUserEmployeeCreationConfiguration(),
    )
}

/** Builds the complete Super-User / Owner account provisioning for single-account Master branch creation. */
public fun buildSuperUserAccountProvisioning(
    scope: BranchScope,
    actorId: DomainId,
    admittedDeviceIds: Set<DomainId>,
    ownerLogin: String,
    includeEmployeeCreationConfiguration: Boolean = false,
    currency: Currency = Currency.EGP,
): LocalAccountProvisioning = buildEmployeeAccountProvisioning(
    scope = scope,
    actorId = actorId,
    admittedDeviceIds = admittedDeviceIds,
    login = ownerLogin,
    actions = ALL_SUPER_USER_LOCAL_ACTIONS,
    ownerAccess = OwnerAccess.ANY_OWNER,
    maxConcurrentSessions = 4,
    enableSelfApproval = true,
    enableDelegation = true,
    employeeCreationConfiguration = if (includeEmployeeCreationConfiguration) {
        defaultSuperUserEmployeeCreationConfiguration()
    } else {
        null
    },
    currency = currency,
)

/** Builds a clean, valid [LocalAccountProvisioning] for any requested/approved branch action set. */
public fun buildEmployeeAccountProvisioning(
    scope: BranchScope,
    actorId: DomainId,
    admittedDeviceIds: Set<DomainId>,
    login: String,
    actions: Set<SecurityAction>,
    ownerAccess: OwnerAccess = OwnerAccess.OWN_ONLY,
    maxConcurrentSessions: Int = 2,
    enableSelfApproval: Boolean = false,
    enableDelegation: Boolean = enableSelfApproval,
    employeeCreationConfiguration: LocalEmployeeCreationConfigurationV1? = null,
    currency: Currency = Currency.EGP,
): LocalAccountProvisioning {
    val safeActions = actions.filterNot { it in NON_LOCAL_HUMAN_ACTIONS }
    val grants = safeActions.flatMap { action ->
        val limits = when {
            action.requiredLimits == RequiredLimits.AMOUNT_AND_PERCENTAGE -> PermissionLimits(
                maximumPercentageBasisPoints = 10_000,
                noMonetaryCeiling = NoMonetaryCeiling(currency),
            )
            // CASH_CLOSE handlers (recordClosingCount / submitCountedClose / submitClose)
            // evaluate LimitUse.Monetary(counted) even though CASH_CLOSE.requiredLimits == NONE.
            action.requiredLimits == RequiredLimits.AMOUNT || action == SecurityAction.CASH_CLOSE ->
                PermissionLimits(noMonetaryCeiling = NoMonetaryCeiling(currency))
            else -> PermissionLimits()
        }
        val ceiling = if (enableDelegation) limits else null
        verbsForAction(action, includeApproveAndRequest = enableSelfApproval).map { verb ->
            PermissionGrant(
                permission = Permission(action, verb),
                scope = scope,
                effect = GrantEffect.ALLOW,
                limits = limits,
                ownerAccess = ownerAccess,
                namedSubjectId = actorId,
                delegationCeiling = ceiling,
            )
        }
    }
    val approvalPolicy = if (enableSelfApproval && safeActions.isNotEmpty()) {
        LocalApprovalPolicy(
            validForMillis = 10L * 60_000L,
            namedSelfApprovalActions = safeActions.toSet(),
        )
    } else {
        null
    }
    val policy = ActivatedLocalPolicy(
        scope = scope,
        actorId = actorId,
        revision = Revision(0),
        grants = grants,
        sessionPolicy = LocalSessionPolicy(maxConcurrentSessions.coerceIn(1, 8)),
        throttlePolicy = ThrottlePolicy(
            freeFailures = 5,
            initialDelayMillis = 1_000L,
            maximumDelayMillis = 5L * 60_000L,
            attemptTimeoutMillis = 30_000L,
        ),
        approvalPolicy = approvalPolicy,
        employeeCreationConfiguration = employeeCreationConfiguration,
    )
    return LocalAccountProvisioning(
        actorId = actorId,
        login = LocalLoginIdentifier(login.trim()),
        policy = policy,
        tokenPolicy = LocalTokenPolicy(
            accessLifetimeMillis = 60L * 60_000L,
            workLifetimeMillis = 12L * 3_600_000L,
        ),
        admittedDeviceIds = admittedDeviceIds,
    )
}
