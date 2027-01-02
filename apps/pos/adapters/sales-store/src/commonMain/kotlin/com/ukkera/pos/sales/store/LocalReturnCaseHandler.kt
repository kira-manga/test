package com.ukkera.pos.sales.store

import com.ukkera.pos.database.ClaimKeyPrefixV1
import com.ukkera.pos.database.CommandContext
import com.ukkera.pos.database.CommandKey
import com.ukkera.pos.database.CommandReadView
import com.ukkera.pos.database.LocalMasterRpcRetainedResultAccessProvider
import com.ukkera.pos.database.LocalMasterRpcWorkflowProfile
import com.ukkera.pos.database.MasterCommandHandler
import com.ukkera.pos.database.PreparedMutation
import com.ukkera.pos.database.ProposedOutcome
import com.ukkera.pos.database.StoredBytes
import com.ukkera.pos.database.TransactionLocalHandoffRecipients
import com.ukkera.pos.database.semanticDigest
import com.ukkera.pos.inventory.InventoryRejection
import com.ukkera.pos.inventory.store.LocalStockFailure
import com.ukkera.pos.inventory.store.LocalStockHydrationCapacityUnavailable
import com.ukkera.pos.inventory.store.LocalStockRejected
import com.ukkera.pos.recovery.RecoveryResourceKey
import com.ukkera.pos.recovery.RecoveryResourceKind
import com.ukkera.pos.sales.SalesRuleViolation
import com.ukkera.pos.sales.salesAuthorizationRequirement
import com.ukkera.pos.security.AuthorizationRequirement
import com.ukkera.pos.security.AuthorizedAction
import com.ukkera.pos.security.PrincipalKind
import com.ukkera.pos.security.SecurityAction
import com.ukkera.pos.types.DomainId
import com.ukkera.pos.types.Revision
import com.ukkera.pos.types.UtcInstant

/** Actual kernel-backed case workflow. No money, stock, delivery, policy publication or fake capacity writer. */
public class LocalReturnCaseHandler(
    private val source: TransactionSalesReturnCaseSourceV1 = UnavailableSalesReturnCaseSourceV1,
) : MasterCommandHandler, LocalMasterRpcRetainedResultAccessProvider {
    override public val key: CommandKey get() = LocalReturnCaseProfileV1.COMMAND
    override public val writableKinds: Set<String> = setOf(LocalReturnCaseProfileV1.CASE, LocalReturnCaseProfileV1.EVENT,
        LocalReturnCaseProfileV1.WORK, LocalReturnCaseProfileV1.ENTITLEMENT_BEFORE, LocalReturnCaseProfileV1.CLAIM_BEFORE,
        LocalReturnCaseProfileV1.WORK_BEFORE, LocalSalesStoreProfile.RETURN_CLAIM_KIND, LocalSalesStoreProfile.ENTITLEMENT_KIND,
        LocalSalesStoreProfile.RETURN_KIND, LocalSalesStoreProfile.WORK_KIND,
        LocalReturnEntitlementProvenanceProfile.LOCATOR, LocalReturnEntitlementProvenanceProfile.CONTRIBUTION,
        LocalReturnEntitlementWitnessProfile.KIND)
    override public val claimNamespaces: Set<String> = setOf(LocalReturnCaseProfileV1.NAMESPACE, LocalSalesStoreProfile.UNIQUE_NAMESPACE,
        LocalReturnEntitlementProvenanceProfile.NAMESPACE)
    /** Per-operation appended facts and witnesses; the CASE/WORK projections stay mutable. */
    override public val insertOnceKinds: Set<String> = setOf(LocalReturnCaseProfileV1.EVENT,
        LocalReturnCaseProfileV1.ENTITLEMENT_BEFORE, LocalReturnCaseProfileV1.CLAIM_BEFORE,
        LocalReturnCaseProfileV1.WORK_BEFORE, LocalReturnEntitlementProvenanceProfile.CONTRIBUTION,
        LocalReturnEntitlementWitnessProfile.KIND)
    override public val acquireOnlyClaims: Set<ClaimKeyPrefixV1> = setOf(
        ClaimKeyPrefixV1(LocalReturnCaseProfileV1.NAMESPACE, "event/"),
        ClaimKeyPrefixV1(LocalReturnEntitlementProvenanceProfile.NAMESPACE, "contribution/"))
    override public fun normalize(input: StoredBytes): StoredBytes = LocalReturnCaseCommandCodecV1.normalize(input)

    override public fun supportsRpcWorkflow(profile: LocalMasterRpcWorkflowProfile, normalized: StoredBytes): Boolean =
        profile == LocalMasterRpcWorkflowProfile.LAN_BUSINESS && normalize(normalized) == normalized

    override public fun rpcRetainedResultRequirements(
        profile: LocalMasterRpcWorkflowProfile,
        normalized: StoredBytes,
        context: CommandContext,
    ): List<AuthorizationRequirement> {
        check(supportsRpcWorkflow(profile, normalized) && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest)
        val request = LocalReturnCaseCommandCodecV1.decode(normalized)
        val action = when (request) {
            is LocalReturnCaseRequestV1.Accept -> SecurityAction.RETURN_ACCEPT
            is LocalReturnCaseRequestV1.Reassign -> SecurityAction.ORDER_REASSIGN
            else -> SecurityAction.RETURN_CLAIM
        }
        return listOf(
            salesAuthorizationRequirement(
                action,
                context.scope,
                request.caseId(),
                request.expectedRevision() ?: Revision(0),
                context.operationId,
                context.semanticDigest,
                "return.case.original",
                context.originalActorId,
            ),
        )
    }

    override public suspend fun prepare(normalized: StoredBytes, view: CommandReadView, context: CommandContext): PreparedMutation {
        check(context.scope == view.scope && context.key == key &&
            semanticDigest(context.scope, context.originalActorId, key, normalized) == context.semanticDigest) { "sales.context.invalid" }
        val request = LocalReturnCaseCommandCodecV1.decode(normalized)
        fun fallbackAction(): SecurityAction = when (request) {
            is LocalReturnCaseRequestV1.Accept -> SecurityAction.RETURN_ACCEPT
            is LocalReturnCaseRequestV1.Reassign -> SecurityAction.ORDER_REASSIGN
            else -> SecurityAction.RETURN_CLAIM
        }
        fun refusedPrep(reason: String): PreparedMutation = ReturnCasePrepared(
            context,
            LocalReturnCaseIntakeProduction(
                requirement = salesAuthorizationRequirement(fallbackAction(), context.scope, request.caseId(),
                    request.expectedRevision() ?: Revision(0), context.operationId, context.semanticDigest,
                    "return.case.unavailable", context.originalActorId),
                reason = "return.case.unavailable",
                affectedResources = returnCaseResources(context.originalActorId, request.caseId()),
            ) { caseRefused(reason) },
        )
        return try {
            when (request) {
                is LocalReturnCaseRequestV1.Record -> record(request, view, context)
                is LocalReturnCaseRequestV1.AppendReceiptEvidence -> append(request, view, context)
                is LocalReturnCaseRequestV1.Qualify -> withSharedReturnProofs(view) { qualify(request, view, context) }
                is LocalReturnCaseRequestV1.Accept -> withSharedReturnProofs(view) { accept(request, view, context) }
                is LocalReturnCaseRequestV1.Reassign -> reassign(request, view, context)
            }
        } catch (_: LocalSalesSourceUnavailable) {
            refusedPrep("SOURCE_REQUIRED")
        } catch (_: LocalStockHydrationCapacityUnavailable) {
            refusedPrep("CAPACITY_REQUIRED")
        } catch (_: LocalSalesCapacityExceeded) {
            refusedPrep("CAPACITY_REQUIRED")
        } catch (_: LocalSalesWireCapacityExceeded) {
            refusedPrep("CAPACITY_REQUIRED")
        } catch (rejected: LocalStockRejected) {
            if (rejected.failure.isStorageCorruption()) throw rejected
            refusedPrep(if (rejected.failure == LocalStockFailure.BOUND_EXCEEDED) "CAPACITY_REQUIRED" else "SOURCE_REQUIRED")
        } catch (_: InventoryRejection) {
            refusedPrep("SOURCE_REQUIRED")
        }
    }

    private suspend fun <T> withSharedReturnProofs(view: CommandReadView, read: suspend () -> T): T =
        if (view is CommerceLoan) view.withReturnStockOriginals { read() } else read()

    private suspend fun record(request: LocalReturnCaseRequestV1.Record, view: CommandReadView, context: CommandContext): PreparedMutation {
        val dependencies = LocalReturnCaseDependencies()
        val work = findReturnCaseWork(view, context.originalActorId, dependencies)
        val duplicate = view.aggregate(LocalReturnCaseProfileV1.key(LocalReturnCaseProfileV1.CASE, request.caseId)) != null ||
            view.claim(LocalReturnCaseProfileV1.source("case", request.caseId)) != null ||
            view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_INTAKE_KIND, request.caseId)) != null ||
            view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_CLAIM_KIND, request.caseId)) != null ||
            view.claim(LocalSalesStoreProfile.unique("return_intake", request.caseId)) != null ||
            view.claim(LocalSalesStoreProfile.unique("return_claim", request.caseId)) != null ||
            view.claim(LocalReturnCaseProfileV1.source("claim", request.caseId)) != null
        requireNewCaseEvent(view, context)
        return ReturnCasePrepared(context, returnCaseRecordProduction(returnCaseIdentity(context), request, work,
            dependencies.snapshot(), duplicate))
    }

    private suspend fun append(request: LocalReturnCaseRequestV1.AppendReceiptEvidence, view: CommandReadView, context: CommandContext): PreparedMutation {
        if (!localReturnCaseSourcePresent(view, request.caseId)) {
            return ReturnCasePrepared(context, returnCaseUnavailableProduction(returnCaseIdentity(context),
                SecurityAction.RETURN_CLAIM, request.caseId, request.expectedCaseRevision, "return.case.receipt_evidence"))
        }
        val cut = readReturnCase(view, request.caseId)
        requireNewCaseEvent(view, context)
        return ReturnCasePrepared(context, returnCaseAppendProduction(returnCaseIdentity(context), request, cut))
    }

    private suspend fun reassign(request: LocalReturnCaseRequestV1.Reassign, view: CommandReadView, context: CommandContext): PreparedMutation {
        if (!localReturnCaseSourcePresent(view, request.caseId)) {
            return ReturnCasePrepared(context, returnCaseUnavailableProduction(returnCaseIdentity(context),
                SecurityAction.ORDER_REASSIGN, request.caseId, request.expectedCaseRevision, request.reasonCode))
        }
        val cut = readReturnCase(view, request.caseId)
        val recipientDependencies = LocalReturnCaseDependencies()
        val recipientWork = findReturnCaseWork(view, request.recipientId, recipientDependencies)
        val borrowed = when (view) {
            is CommerceLoan -> view.handoffBorrowedView()
            is FoodReadView -> view.handoffBorrowedView()
            else -> view
        }
        val receiving = TransactionLocalHandoffRecipients.currentForAction(
            borrowed, request.caseId, request.recipientId, SecurityAction.RETURN_CLAIM,
        )
        val recipientEligible = receiving != null && receiving.actorId == request.recipientId
        requireNewCaseEvent(view, context)
        return ReturnCasePrepared(
            context,
            returnCaseReassignProduction(
                identity = returnCaseIdentity(context),
                request = request,
                cut = cut,
                recipientWork = recipientWork,
                recipientDependencies = recipientDependencies.snapshot(),
                recipientEligible = recipientEligible,
            ),
        )
    }

    private suspend fun qualify(request: LocalReturnCaseRequestV1.Qualify, view: CommandReadView, context: CommandContext): PreparedMutation {
        if (!localReturnCaseSourcePresent(view, request.caseId)) {
            return ReturnCasePrepared(context, returnCaseUnavailableProduction(returnCaseIdentity(context),
                SecurityAction.RETURN_CLAIM, request.caseId, request.expectedCaseRevision, "return.case.qualify"))
        }
        val cut = readReturnCase(view, request.caseId)
        val binding = cut.binding?.value?.binding
        val original = binding?.let { findEntitlement(view, it.saleId) }
        val prepared = if (binding == null || original == null || request.expectedEntitlementRevision == null) null else source.prepare(view,
            SalesReturnCaseQualificationRequestV1(view.scope, request.caseId, returnCaseFactsDigest(cut.row.value.facts),
                checkNotNull(cut.binding).stored.digest, cut.row.value.facts, binding, original.sale.value,
                cut.row.value.recordedAt, cut.row.value.ownerId, cut.row.value.originalOperationId,
                request.recordOriginalCommercialTiming, request.ordinaryInspection))
        check(prepared == null || prepared.scope == view.scope) { "sales.return.case_source_scope" }
        val references = prepared?.sourceReferences?.toList().orEmpty()
        requireReturnCaseSources(view, references)
        // Capture and its original promise are validated while the transaction can still read.
        val captures = references.filter { it.kind == LocalSalesReturnPolicyCaptureCodecV1.KIND }
        val selectedPromises = linkedMapOf<LocalReturnCaseSourceReferenceV1, LocalSalesReturnPortionPromiseV1?>()
        if (original != null && binding != null) for (reference in captures) {
            val placeholder = LocalReturnCaseAssessmentV1(LocalReturnOrdinaryAssessmentV1.PENDING, "PREPARED", "PENDING",
                salePolicyCapture = reference)
            val promise = requireReturnCasePolicyForSale(view, original, binding, placeholder)
            selectedPromises[reference] = promise
        }
        val claimExists = view.claim(LocalSalesStoreProfile.unique("return_claim", request.caseId)) != null ||
            view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_CLAIM_KIND, request.caseId)) != null ||
            view.claim(LocalReturnCaseProfileV1.source("claim", request.caseId)) != null
        requireNewCaseEvent(view, context)
        if (prepared == null) return ReturnCasePrepared(context,
            returnCaseUnavailableQualificationProduction(returnCaseIdentity(context), request, cut, original))
        val receiptEvents = if (request.recordOriginalCommercialTiming || request.ordinaryInspection != null ||
                cut.row.value.facts.claimedReason != null)
            readReturnCommercialReceiptEvents(view.scope, references) { view.aggregate(it) } else emptyMap()
        val production = returnCaseSourceQualificationProduction(returnCaseIdentity(context), request, cut, original,
            prepared, references, selectedPromises, receiptEvents, claimExists)
        return ReturnCasePrepared(context, production)
    }

    private suspend fun accept(request: LocalReturnCaseRequestV1.Accept, view: CommandReadView, context: CommandContext): PreparedMutation {
        if (!localReturnCaseSourcePresent(view, request.caseId)) {
            return ReturnCasePrepared(context, returnCaseUnavailableProduction(returnCaseIdentity(context),
                SecurityAction.RETURN_ACCEPT, request.caseId, request.expectedCaseRevision, "return.case.accept"))
        }
        val cut = readReturnCase(view, request.caseId)
        val binding = cut.binding?.value?.binding
        if (cut.row.value.stage != LocalReturnCaseStageV1.BOUND_UNACCEPTED || binding == null) {
            return ReturnCasePrepared(context, returnCaseUnavailableAcceptanceProduction(returnCaseIdentity(context), request, cut))
        }
        if (!localCustodianSourcePresent(view, context.originalActorId)) {
            return ReturnCasePrepared(context, returnCaseUnavailableProduction(returnCaseIdentity(context),
                SecurityAction.RETURN_ACCEPT, request.caseId, request.expectedCaseRevision, "return.case.accept"))
        }
        val original = readEntitlement(view, binding.saleId)
        val qualified = readReturnCaseClaim(view, original, request.caseId)
        val custodian = LocalSalesStorage.custodian(view, context.originalActorId)
        val cash = custodian.value.activeSessionId?.let { LocalSalesStorage.cash(view, it) }
        val work = cash?.work ?: LocalSalesStorage.work(view, context.originalActorId)
        val duplicate = view.claim(LocalSalesStoreProfile.unique("accepted_return", request.returnId)) != null ||
            view.claim(LocalSalesStoreProfile.unique("claim_acceptance", request.caseId)) != null ||
            view.claim(LocalSalesStoreProfile.unique("return_claim_source", request.returnId)) != null ||
            view.aggregate(LocalSalesStoreProfile.key(LocalSalesStoreProfile.RETURN_KIND, request.returnId)) != null
        requireNewCaseEvent(view, context)
        val entitlementAppend = prepareReturnEntitlementAppend(view, original, returnCaseIdentity(context), request)
        return ReturnCasePrepared(context, returnCaseAcceptanceProduction(returnCaseIdentity(context), request, cut,
            original, qualified, custodian, cash, work, duplicate, entitlementAppend))
    }
}

private fun returnCaseIdentity(context: CommandContext): LocalReturnCaseProductionIdentity =
    LocalReturnCaseProductionIdentity(context.scope, context.originalActorId, context.operationId, context.semanticDigest)

private fun returnCaseUnavailableProduction(
    identity: LocalReturnCaseProductionIdentity,
    action: SecurityAction,
    caseId: DomainId,
    revision: Revision,
    reason: String,
): LocalReturnCaseIntakeProduction = LocalReturnCaseIntakeProduction(
    requirement = salesAuthorizationRequirement(action, identity.scope, caseId, revision,
        identity.operationId, identity.semanticDigest, reason, identity.actorId),
    reason = reason,
    affectedResources = returnCaseResources(identity.actorId, caseId),
) { caseRefused("SOURCE_REQUIRED") }

private class ReturnCasePrepared private constructor(private val context: CommandContext,
    override val requirement: AuthorizationRequirement,
    override val affectedResources: Set<RecoveryResourceKey>,
    private val proposal: (UtcInstant) -> ProposedOutcome) : PreparedMutation() {
    constructor(context: CommandContext, production: LocalReturnCaseIntakeProduction) : this(context,
        production.requirement, production.affectedResources, production::propose)
    constructor(context: CommandContext, production: LocalReturnCaseSourceQualificationProduction) : this(context,
        production.requirement, production.affectedResources, { now -> production.evaluate(now).outcome })
    // This authority producer records the direct actor, not a separate approver's full provenance.
    override val allowsActionApproval: Boolean = false
    override val recoveryHoldBarrierKinds: Set<RecoveryResourceKind> = setOf(RecoveryResourceKind.REFUND_ENTITLEMENT, RecoveryResourceKind.ORDER_CUSTODY)
    override fun evaluate(authorization: AuthorizedAction, recordedAt: UtcInstant): ProposedOutcome {
        check(authorization.principalKind == PrincipalKind.LOCAL_EMPLOYEE && authorization.isBoundTo(requirement, context.originalActorId)) { "sales.authorization.invalid" }
        return try { proposal(recordedAt) }
        catch (failure: SalesRuleViolation) { caseRefused(failure.rule.name) }
        catch (_: LocalSalesCapacityExceeded) { caseRefused("CAPACITY_REQUIRED") }
        catch (_: LocalSalesWireCapacityExceeded) { caseRefused("CAPACITY_REQUIRED") }
        catch (_: LocalStockHydrationCapacityUnavailable) { caseRefused("CAPACITY_REQUIRED") }
        catch (_: LocalSalesSourceUnavailable) { caseRefused("SOURCE_REQUIRED") }
        catch (rejected: LocalStockRejected) {
            if (rejected.failure.isStorageCorruption()) throw rejected
            caseRefused(if (rejected.failure == LocalStockFailure.BOUND_EXCEEDED) "CAPACITY_REQUIRED" else "SOURCE_REQUIRED")
        }
        catch (_: InventoryRejection) { caseRefused("SOURCE_REQUIRED") }
        catch (_: ArithmeticException) { caseRefused("INVALID_AMOUNT") }
        // Transaction, IO and genuine storage corruption remain uncertainty, never a legal denial.
    }
}

private suspend fun requireNewCaseEvent(view: CommandReadView, context: CommandContext) {
    val id = DomainId(context.operationId.value)
    requireLocalSalesSource(view.aggregate(LocalReturnCaseProfileV1.key(LocalReturnCaseProfileV1.EVENT, id)) == null &&
        view.claim(LocalReturnCaseProfileV1.source("event", id)) == null &&
        listOf(LocalReturnCaseProfileV1.ENTITLEMENT_BEFORE, LocalReturnCaseProfileV1.CLAIM_BEFORE, LocalReturnCaseProfileV1.WORK_BEFORE)
            .all { view.aggregate(LocalReturnCaseProfileV1.key(it, id)) == null })
}
