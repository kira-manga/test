# Route-free FOOD Add cases — version 2

**All 19 cases: FROZEN NOT RUN.** Fixed inputs and machine-readable assertions
are in fixtures.json and assertions.json. `$NAME` means a constrained binding
defined in fixtures.json, never a default or an implementation-derived oracle.

Common refusal: no new order/batch/quotation/portion/successful claim, stock,
reservation, issue, task/job, collection/attempt, cash or sale effect. Original
immutable economics stay unchanged. Legitimate refusal audit or preserved
pending intent does not constitute a successful settlement.

| Case | Focus | Original scenarios | Engineering gates |
| --- | --- | --- | --- |
| FQADD2-001 | Strict, read-only installation profile | REL-01, CFG-07 | Q-SEC-01, Q-SEC-07 |
| FQADD2-002 | Explicit discovery selects form3; staging never silently falls back | REL-01, UX-06 | Q-SEC-01, Q-SEC-06, Q-NAV-03 |
| FQADD2-003 | Legacy pending and recorded originals survive compatible upgrade unchanged | REL-08, OWN-02, UX-06 | Q-DB-02, Q-RES-02, Q-RES-13 |
| FQADD2-004 | Authorized route-free Add settles two exact quotations with zero stock or money effects | KIT-01, KIT-15, TAX-03, PRC-01, REL-01 | Q-DB-03, Q-SEC-02 |
| FQADD2-005 | Unpaid pre-send cancellation preserves the original quote and leaves one payable serving | KIT-03, KIT-15, UX-06 | Q-RES-02, Q-DB-03 |
| FQADD2-006 | Later price changes only the later Add; original economics remain exact | TAX-03, PRC-01, REL-04 | Q-RES-02, Q-DB-02 |
| FQADD2-007 | Master current authority defeats stale UI grants and guessed IDs | OWN-01, OWN-03, TAX-07, CFG-05 | Q-SEC-01, Q-SEC-04, Q-SEC-06, Q-SEC-09 |
| FQADD2-008 | Order, activity and resource admission conflicts produce no partial Add | OWN-05, TAX-03, CFG-02 | Q-RES-01, Q-SEC-05, Q-DB-03 |
| FQADD2-009 | Invalid selection/price/source facts refuse; missing routing alone does not | CAT-08, PRC-01, TAX-07 | Q-SEC-07, Q-DB-03 |
| FQADD2-010 | Complete current/historical/original reads require actual memberships and custody | REL-04, REL-09, KIT-09, PRC-01 | Q-DB-02, Q-RES-09, Q-SEC-09 |
| FQADD2-011 | Eight-portion settlement is exactly 18 FOOD writes and commits all-or-none | REL-10, REL-04 | Q-DB-03, Q-DB-06, Q-RES-02 |
| FQADD2-012 | Committed lost response, duplicate and restart recover original form3 without discovery or repricing | REL-04, KIT-02, UX-06, OWN-02 | Q-RES-02, Q-SEC-04, Q-RES-09 |
| FQADD2-013 | Uncommitted pending form3 survives partition, Back/logout and restart without conversion | REL-03, OWN-02, UX-06, REL-07 | Q-NAV-03, Q-SEC-04, Q-RES-04, Q-RES-13 |
| FQADD2-014 | Competing Add and revocation races match one valid Master serial order | OWN-05, CFG-05, REL-04 | Q-RES-01, Q-SEC-06, Q-DB-03 |
| FQADD2-015 | Owner own-check exposes ordinary detail and immutable commercial totals only | OWN-03, OWN-07, CFG-06, TAX-03 | Q-SEC-04, Q-SEC-06, Q-SEC-08 |
| FQADD2-016 | Whole-order kitchen summary includes blocked unbound work beyond the page | OWN-03, KIT-15, UX-06 | Q-DB-07, Q-UX-04, Q-SEC-06 |
| FQADD2-017 | Blocked Send, full-order collection and unsupported unbound actions refuse before effects | KIT-01, KIT-15, PRC-04, REL-03 | Q-DB-03, Q-RES-01 |
| FQADD2-018 | New stored wire is strict, correctly versioned and distinct from definition generations | REL-08, CAT-08 | Q-DB-02, Q-SEC-07, Q-RES-13 |
| FQADD2-019 | Supported local backup/restore retains coherent quotation recovery and rejects corrupt originals | REL-09, REL-04, REL-10 | Q-DB-09, Q-DB-10, Q-RES-08, Q-RES-09, Q-RES-10 |

## FQADD2-001 — Strict, read-only installation profile

Sources: qa/pos/contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md# Read-only installation discovery; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §§4–5,9.

Layers: L1 codec, L3 protected read. Profiles: N1, N2.
Fixture: profileCodec; baseline authenticated admitted read boundary.

Actions:

1. Encode/decode exact request {} and each valid result.
2. Independently dispatch every rejected request and feed every rejected result byte construction to the bounded codec.
3. Read through the actual Master with a fully installed fixture; then an exposed read with an essential installation component absent; then an unauthenticated/unadmitted caller.

Expected:

- validRequestBytes: {}.
- validResultBytes: ["{\"installed\":true}","{\"installed\":false}"].
- resultHasExactlyOneMandatoryBoolean: true.
- maximumUtf8Bytes: 2048.
- failedDiscoveryImpliesSupport: false.
- completeInstallationAdvertises: true.
- exposedIncompleteInstallationAdvertises: false.
- unauthorizedReadReturnsInstallationFacts: false.
- newBusinessEffects: 0.
- anyRejectedInputAccepted: false.

False is a successful negative discovery result, not an omitted field/default. Missing read, corruption, invalid Unicode, I/O or uncertainty never imply support. Discovery changes no activity, employee permission, stock, recipe, financial or execution state.

Unresolved exact/native bindings: UNBOUND-02. These are not passes.

## FQADD2-002 — Explicit discovery selects form3; staging never silently falls back

Sources: qa/pos/contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md# New operation selection and compatible continuation; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission.

Layers: L3 gateway, L4 UI. Profiles: N1, N2, N7.
Fixture: baseline and installation/UI availability subfixtures.

Actions:

1. With installed true plus normalized FOOD and current protected UI Add availability, create a new Add operation.
2. Repeat with preview success/old FOOD registration only, installed false/absent/read failure, normalized support absent, and protected UI Add unavailable.
3. Between selection and staging remove required support; attempt new staging and inspect the operation actually retained/dispatched.

Expected:

- enabledNewAddFormVersion: 3.
- normalizedCommand: sales.food.stock v2.
- discriminator: ACTIVITY_PROTECTED_QUOTED_ADD.
- nestedRequestMandatory: true.
- orderedSelectionsPreserved: true.
- callerPriceRecipeRouteGrantFields: false.
- negativeFixturesStageForm3: false.
- supportLossStagesFallbackCommand: false.
- existingOldStrictRoutedMenuVersion: 2.
- newBusinessEffects: 0.

Preview/old FOOD registration cannot select form3. Old installations retain their version2 strict routed form; a selected form3 is never rewritten into it. Refusal after support changes leaves no newly staged fallback or newly claimed business outcome.

Unresolved exact/native bindings: UNBOUND-01. These are not passes.

## FQADD2-003 — Legacy pending and recorded originals survive compatible upgrade unchanged

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission; qa/pos/contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md# New operation selection and compatible continuation; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Verification boundaries.

Layers: L2 persistence, L3 recovery, L5 upgrade. Profiles: N2, N4, N5.
Fixture: LEGACY_ORIGINALS.

Actions:

1. Supply authentic form1/form2 pending and committed originals; save literal operation/payload/version/digest/actor/result bytes as binding inputs.
2. Upgrade through the supported ordinary compatibility path and restart; continue/recover those same operations.
3. Submit the old route-less Add refusal fixture without converting its operation into form3.

Expected:

- operationIdentity: exact original.
- commandPayloadVersionDigest: byte-for-byte original.
- originalActorAndCommittedResult: exact original.
- pendingConvertedToForm3: false.
- oldRoutelessRefusal: unchanged refusal.
- eagerRewriteOrAdditionalBusinessEffects: 0.

A pending ID is never recycled for new form3 bytes. Missing genuine legacy/native input is UNBOUND, not a synthetic legacy pass or a reason to change frozen expectations.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-05. These are not passes.

## FQADD2-004 — Authorized route-free Add settles two exact quotations with zero stock or money effects

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Authentic capture and durable representation; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# New stored wire boundary; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §§3,5,6,8; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §§3,6.

Layers: L2 durable persistence, L3 protected adapter/RPC, L4 owner workflow. Profiles: N1, N2.
Fixture: baseline, recipe, firstSelections, firstAddInputs.

Actions:

1. Open an actual authorized unpaid owner draft; bind exact returned order ID/revision and current catalog cursor.
2. Stage/dispatch firstAdd with the fixed two selections in their unsorted input order; hold real settlement before commit to observe absence of premature success.
3. Allow settlement and read result, complete order, portions, quotations, batch, claims, audit/outbox and actual source/native resources from a fresh connection.

Expected:

- resultType: food.order.added.
- resultOrderId: $DRAFT.orderId.
- resultRevision: $FIRST_ADD.revision.
- persistedOrderRevision: $FIRST_ADD.revision.
- addedPortionIds: ["00000000-0000-4000-8000-00000000a102","00000000-0000-4000-8000-00000000a101"].
- newPriceBatches: 1.
- newQuotations: 2.
- newPortions: 2.
- newFoodAggregateWrites: 6.
- batchPayableMinor: 22000.
- orderPayableMinor: 22000.
- currency: EGP.
- quotationAndPortionEnvelopeRevisions: 1.
- initialPreparation: exact initialPreparationInFieldOrder.
- selectionBytes: unchanged concrete selections with published default rules.
- requiredBaseQuantitiesPerServing: [100,50].
- distinctIngredientComponents: 2.
- distinctSelectedSkuIds: ["00000000-0000-4000-8000-00000000a201","00000000-0000-4000-8000-00000000a202"].
- successReleasedBeforeRealSettlement: false.
- orphanOrMismatchedMemberships: 0.
- newStockMoneyOrKitchenEffects: 0.

Both components use the same ingredient SKU and remain separate ordered facts. There is no route/warehouse/station/delivery binding and stock is zero; these omissions alone cannot refuse a valid unpaid Add. Current authority, literal source capture, pricing provenance and actual producer/native settlement custody must still be genuine.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02, UNBOUND-05, UNBOUND-06. These are not passes.

## FQADD2-005 — Unpaid pre-send cancellation preserves the original quote and leaves one payable serving

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/contracts/FOOD-RECIPE-QUOTATION-WIRE.md# Proposed quotation storage; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §§5,7; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §5.

Layers: L2 persistence, L3 protected cancellation, L4 owner workflow. Profiles: N1, N2, N4, N5.
Fixture: settled FQADD2-004, fresh independent reset.

Actions:

1. As the owner, cancel p_b before any send/reservation/payment using the actual current returned order/preparation revisions and configured valid reason.
2. Repeat the same cancellation operation after a lost reply/restart.
3. Read both immutable quotations, the original price batch, order and remaining p_a.

Expected:

- cancelledPortionId: 00000000-0000-4000-8000-00000000a102.
- cancelledPreparation: cancelled before preparation starts.
- remainingNotSentPortionId: 00000000-0000-4000-8000-00000000a101.
- originalQuotationBytes: unchanged for both portions.
- originalBatchBytes: unchanged.
- originalBatchPayableMinor: 22000.
- remainingOrderPayableMinor: 11000.
- cancelledPortionOriginalUnitValueMinor: 11000.
- collectionOrRefundEffects: 0.
- stockRestorationOrIssueEffects: 0.
- tasksReservationsFulfillmentEffects: 0.
- duplicateCancellationEffects: 0.
- portionEnvelopeRevision: actual cancelled preparation revision plus one.

The cancelled unpaid work is removed from the current payable; its original quotation/price history is retained. No issued stock exists to reverse, and no payment exists to refund. This follows the original not-sent draft recomputation rule; it is not the sent/unknown kitchen-restoration workflow.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-03. These are not passes.

## FQADD2-006 — Later price changes only the later Add; original economics remain exact

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Authentic capture and durable representation; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Literal-original capture and economics; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §3; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §3.

Layers: L2 persistence, L3 source and original reads, L4 owner workflow. Profiles: N1, N2, N4.
Fixture: settled FQADD2-004 without cancellation, then secondSelections.

Actions:

1. After original settlement activate the specified later unit price 14000 at the Master.
2. Add p_d,p_c using the exact first successful Add revision and newly returned catalog cursor.
3. Read/recover the first Add and both batches using literal originals; also read current owner totals.

Expected:

- firstBatchPayableMinor: 22000.
- firstUnitPriceMinor: 11000.
- firstBatchAndQuotationBytes: unchanged.
- secondBatchPayableMinor: 28000.
- secondUnitPriceMinor: 14000.
- totalOrderPayableMinor: 50000.
- secondAddedPortionIds: ["00000000-0000-4000-8000-00000000a104","00000000-0000-4000-8000-00000000a103"].
- distinctNewBatchAndQuotationIdentities: true.
- originalValidationUses: original recorded time and actual original price sources.
- repriceOrStockMoneyKitchenEffects: 0.

Calculation: 2×11000=22000, 2×14000=28000, sum=50000. A current recipe/price replacement must not turn the first batch into 28000 or substitute current rows for missing originals.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-05, UNBOUND-06. These are not passes.

## FQADD2-007 — Master current authority defeats stale UI grants and guessed IDs

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission; qa/pos/contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md# Read-only installation discovery; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §§2,5; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §1; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §§5,9.

Layers: L3 direct protected requests, L5 security. Profiles: N2, N7.
Fixture: baseline reset per denial variant; stale cached enabled UI.

Actions:

1. Directly submit the exact Add with unauthenticated, unadmitted/retired-device, expired/revoked-session, non-owner and locally revoked Add-permission callers.
2. Use real other-branch, other-company and other-organization identities with guessed related order/recipe/SKU IDs.
3. Activate revocation while suppressing the client notification; retry through the same enabled UI and direct adapter/RPC.

Expected:

- everyUnauthorizedAdd: refused by current Master.
- cachedGrantOrDiscoveryIsAuthorization: false.
- privateOrderOrRecipeFinancialDisclosure: false.
- committedFoodPriceClaimEffects: 0.
- newStockMoneyKitchenEffects: 0.
- previousCommittedResultActor: unchanged.

Exercise the protected request path, not just disabled controls. Current permission/session/device checks occur with business commit; installed true and a missed notification never supply an employee or activity grant.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02. These are not passes.

## FQADD2-008 — Order, activity and resource admission conflicts produce no partial Add

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §§2,5; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §5.

Layers: L2 transaction, L3 protected requests. Profiles: N2, N4, N7.
Fixture: baseline reset per order/activity variant.

Actions:

1. Submit with the old expected order revision after an intervening valid order edit, and separately with an old expected catalog cursor after activation.
2. Submit against pending handoff, paid/collection-locked, closed or cancelled order states, each prepared through a legitimate fixture path.
3. Submit under actual applied CLOTHING/SUPERMARKET activity; repeat the positive baseline under applied CAFE.

Expected:

- eachConflictingAdd: refused without partial business mutation.
- appliedCAFEPositive: same authorized route-free save and economics as baseline.
- actorOrOrderOwnershipRewrite: false.
- newBatchQuotationPortionClaimEffectsOnRefusal: 0.
- newStockMoneyKitchenEffectsOnRefusal: 0.

Use the exact actual returned revision/cursor from each legitimate state transition. No conflict is repaired by a new operation ID, inferred owner, cached activity, default permission or automatic retry with updated inputs.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02. These are not passes.

## FQADD2-009 — Invalid selection/price/source facts refuse; missing routing alone does not

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Authentic capture and durable representation; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Immutable recipe facts; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Literal-original capture and economics; qa/pos/contracts/FOOD-RECIPE-QUOTATION-WIRE.md# Immutable quotation.

Layers: L1 structural, L2/L3 production capture. Profiles: N2, N5.
Fixture: baseline reset per isolated invalid fact.

Actions:

1. Add caller price/recipe snapshot/routing/grant/activity-certificate fields to the mandatory request; submit malformed or incomplete selection fields.
2. Use one invalid choice/modifier, stale selected recipe revision, missing selected SKU publication or incompatible ingredient dimension per reset.
3. Remove applicable price, corrupt/mismatch signed recipe/current publication facts, or fail the actual source loan with I/O/lifetime failure.
4. Contrast with the valid baseline that lacks only branch routing, warehouse, station and kitchen delivery.

Expected:

- invalidFacts: refused.
- missingPriceFallbackOrCurrentSubstitution: false.
- corruptIoLifetimeFailureBecomesAvailable: false.
- completeSelectedSkuMembership: distinct union of output/pricing/ingredients.
- missingRoutingAloneRefusesValidAdd: false.
- newBusinessEffectsForRefusals: 0.

The valid price is 11000, not zero or a client value. Each isolated rejection has no new order/batch/quotation/portion/claim, stock, job, collection, attempt, cash or sale effect. Existing concrete selection bounds/grouping stay unchanged; unpublished numeric bounds are not invented.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02. These are not passes.

## FQADD2-010 — Complete current/historical/original reads require actual memberships and custody

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Separate source verification port; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Immutable recipe facts; qa/pos/contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md# Literal-original capture and economics.

Layers: L2/L3 actual source/native recovery. Profiles: N2, N5.
Fixture: settled FQADD2-004; isolated synthetic fault copies only.

Actions:

1. Read the complete order and recover the original Add with all actual original sources, then with current recipe/price/routing replacements but originals intact.
2. On independently reset synthetic copies remove/mismatch one quotation/order/batch membership; one publication/signing reference; one original current cursor/price fact; one original producer/prior row/claim/result/native resource.
3. Offer only a valid signature/constructed DTO/normal-view verification result where genuine original/native custody is missing.

Expected:

- intactOriginalRead: exact original order, selections, descriptions, preparation and 22000 economics.
- replacementCurrentFactsUsedForOriginal: false.
- eachMissingCorruptIncompatibleOriginal: refused without repair.
- signatureDtoOrNormalViewSuppliesCustody: false.
- eagerRepairOrRepriceOrBusinessEffects: 0.
- resourceClosure: all actual original current and immutable dependencies plus every write/prior row/claim/result and genuine producer/native ownership.

Positive source checking alone is not durable business recovery. Sidecar, portion, order and price-batch memberships must close exactly, including original operation/actor references and no orphans. Do not touch preserved historical evidence to create these faults.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-05. These are not passes.

## FQADD2-011 — Eight-portion settlement is exactly 18 FOOD writes and commits all-or-none

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Authentic capture and durable representation; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Verification obligations; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §§5,7,10.

Layers: L2 production persistence, L3 native settlement, L5 faults. Profiles: N2, N5.
Fixture: baseline fresh draft and eightSelections, independent reset for each fault cut.

Actions:

1. Settle eight portions successfully and inspect exact FOOD aggregate row/write membership.
2. Inject a failure after each actual FOOD write ordinal 1 through 18, before commit, independently resetting each run. Also fail final protected settlement and hold before releasing response.
3. Read from a fresh connection/process; retry the exact original operation with the failed condition removed.

Expected:

- successfulNewFoodAggregateWrites: 18.
- successfulMembership: one batch + eight quotations + eight portions + one revised order.
- successfulPayableMinor: 88000.
- successBeforeSettlement: false.
- everyPreCommitFaultCommittedPrefix: 0.
- everyPreCommitFaultFoodAddedResult: false.
- claimResultAuditOutboxResourceSettlement: atomic with all FOOD rows, no success prefix.
- recoveryAfterFault: one exact settlement if no prior commit; otherwise the exact original result.
- newStockMoneyKitchenEffects: 0.

The count is 2+2×8=18, independently of write order. Ordinals are cutpoints, not assumed ordering. A recorded pending intent or denial audit is not a successful Add prefix. Additional meaningful native/claim/result/audit/outbox write cutpoints required by Q-DB-03 remain required; an unavailable injector is UNBOUND, never a passing substitute.

Unresolved exact/native bindings: UNBOUND-02. These are not passes.

## FQADD2-012 — Committed lost response, duplicate and restart recover original form3 without discovery or repricing

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Authentic capture and durable representation; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md# New operation selection and compatible continuation; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §5.

Layers: L2 persistence, L3 actual RPC/recovery, L5 crash. Profiles: N2, N4, N5.
Fixture: baseline firstAdd; commit response deliberately lost.

Actions:

1. Persist/stage and settle firstAdd; drop the response after real commit, then activate the later price.
2. Make new-operation profile discovery unavailable while retaining legitimate original recovery resources; configure observation to fail if continuation attempts profile lookup or fresh capture.
3. Restart Master and client, freshly authenticate the same permitted owner, and recover/retry the exact saved form3 operation twice.
4. Use the same operation ID with a changed quantity/payload separately.

Expected:

- recoveredType: food.order.added.
- recoveredOrderId: $DRAFT.orderId.
- recoveredRevision: $FIRST_ADD.revision.
- recoveredAddedPortionIds: ["00000000-0000-4000-8000-00000000a102","00000000-0000-4000-8000-00000000a101"].
- resultAndSavedPayloadDigestActor: exact original.
- recoveredPayableMinor: 22000.
- profileLookupsDuringContinuation: 0.
- freshCaptureOrRepricingCalls: 0.
- newOperationPortionQuotationBatchIds: 0.
- duplicatedClaimsJobsStockMoneyEffects: 0.
- sameIdDifferentPayload: rejected without business mutation.

Compare to the literal successful original, not a freshly computed result. Original recorded time, price batch, source references, original resources and actor survive the restart. Profile loss alone neither cancels nor undoes a saved operation.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02, UNBOUND-05. These are not passes.

## FQADD2-013 — Uncommitted pending form3 survives partition, Back/logout and restart without conversion

Sources: qa/pos/contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md# New operation selection and compatible continuation; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §5; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §8.

Layers: L2 client durable pending, L3 gateway, L4 lifecycle. Profiles: N3, N5, N7.
Fixture: valid form3 staged before dispatch, no committed business settlement.

Actions:

1. Partition before Master receive; stage/save pending operation and inspect its exact original actor/payload/version/digest.
2. Navigate Back, logout, log another user into the device, and restart/reopen the client. Make quotation discovery unavailable.
3. Reconnect with current unsupported writer/action state; attempt continuation, then restore legitimate supported/current-authority state and continue the same original request.

Expected:

- pendingIdentityAndBytes: exact original form3; no rekey/reprice/downgrade.
- continuationProfileLookups: 0.
- otherUserSeesOrRetagsPrivatePending: false.
- unsupportedAttemptBusinessEffects: 0.
- profileLossAutomaticallyCancelsUndoesOrMarksBusinessFailed: false.
- restoredAuthorizedContinuation: exactly one original successful settlement at 22000 for the unchanged valid baseline.
- newFallbackOrIndependentOperation: false.

Unavailability remains explicit. An absence/error cannot authorize independent client completion. If actual current authority/order/source admission has changed, continuation must refuse safely rather than altering the saved request to force success.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02. These are not passes.

## FQADD2-014 — Competing Add and revocation races match one valid Master serial order

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Compatibility and admission; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Authentic capture and durable representation; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §5; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §1; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §10.

Layers: L2 real exclusive writer, L3 concurrent protected requests, L5 schedules. Profiles: N4, N7.
Fixture: two current-owner Adds with distinct IDs/portions and the same exact returned draft revision.

Actions:

1. Coordinate two valid Add requests with the same expected order revision at the actual protected commit boundary using barriers.
2. Separately coordinate one Add against local activation of permission/session revocation in the same writer.
3. Read actual rows/results/resources after each serial outcome; retry each original ID.

Expected:

- addAdd: exactly one succeeds; other conflicts, never an automatic merged Add.
- addAddWinningPayableMinor: 22000.
- addAddNewPortions: 2.
- addAddNewQuotations: 2.
- addAddNewBatches: 1.
- revocationFirst: Add refused with zero business effects.
- addFirst: exact original committed result preserved with original actor; later unauthorized fresh Add refused.
- partialOrDuplicateStockMoneyKitchenEffects: 0.

Record the actual barrier schedule and observed serial outcome. Do not assume which request wins or order authority by wall-clock. The revision used by the winner is the actual returned draft revision, not generation zero.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02. These are not passes.

## FQADD2-015 — Owner own-check exposes ordinary detail and immutable commercial totals only

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §2; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §§2,8.

Layers: L3 protected projection, L4 owner UI. Profiles: N1, N2, N7.
Fixture: settled FQADD2-004; owner without stock/cost/recipe-internal grants.

Actions:

1. Open/list/subscribe to own-check detail and inspect the network projection plus rendered UI.
2. Change current prices to 14000 and refresh the same saved order.
3. Try the same list/direct-ID/subscription/cached detail as the other ordinary employee; activate owner read revocation and refresh.

Expected:

- visibleDescriptions: literal original saved selected description for each exact portion ID.
- visiblePreparation: NOT_SENT, not handed over.
- unitPricesMinor: [11000,11000].
- orderPayableMinor: 22000.
- recipeSignatureWarehouseStockInternalsInProjection: false.
- unauthorizedPrivateDetailVisible: false.
- newBusinessEffects: 0.
- visiblePortionFacts: [{"portionId":"00000000-0000-4000-8000-00000000a102","quantity":1,"itemNote":"No salt","seatNote":"Seat 2","unitPriceMinor":11000},{"portionId":"00000000-0000-4000-8000-00000000a101","quantity":1,"itemNote":"Separate bowl","seatNote":"Seat 1","unitPriceMinor":11000}].

Check the received projection as well as UI hiding. Recipe/signature/routing/warehouse/stock/cost internals are not leaked through DTOs, subscriptions or stale cache. Current price changes do not change the original own-check economics. Compare per-portion facts by exact portion ID; no unpublished projection sorting is assumed.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-04, UNBOUND-06. These are not passes.

## FQADD2-016 — Whole-order kitchen summary includes blocked unbound work beyond the page

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Later physical ingress; qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md §8; qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §§7,12.

Layers: L2 same-cut production reads, L3 projection, L4 kitchen availability UI. Profiles: N1, N2.
Fixture: MIXED_NINE, page size 8; hidden ninth is the sole quoted/unbound portion.

Actions:

1. Read the first eight displayed portions and the complete-order kitchen summary at the same cut.
2. Read the next page and compare the complete summary again without a mutation.
3. Attempt full-order Send/BeginCollection from the first page while the ninth lacks actual binding/support.

Expected:

- pageSize: 8.
- firstPagePortions: 8.
- completeOrderPortions: 9.
- completeNotSentPortions: 9.
- completeUnboundPortions: 1.
- completeOrderPayableMinor: 99000.
- sameCutSummaryStableAcrossPages: true.
- wholeOrderKitchenAvailability: clearly blocked because complete unbound work cannot currently bind/execute.
- pageVisibilityGrantsSendOrPayment: false.
- partialBindingsReservationsTasksMoneyLocks: 0.

The hidden portion is not dropped from counts or whole-order admission. Eight usable displayed rows cannot authorize partial money lock/stock reservation when full-order work fails. Exact DTO field names remain a public binding; semantic counts and refusal are frozen.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-04, UNBOUND-05. These are not passes.

## FQADD2-017 — Blocked Send, full-order collection and unsupported unbound actions refuse before effects

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Later physical ingress; qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md §§6.1,8.

Layers: L2 transaction, L3 actual protected ingress, L4 blocked actions. Profiles: N1, N2.
Fixture: settled quoted order; separate MIXED_NINE full-order case.

Actions:

1. Attempt genuine normalized Send and whole-order BeginCollection with no current execution support/binding.
2. Independently repeat with support present but missing applicable route, and with support/route present but insufficient full ingredients.
3. Attempt an unbound handoff/station action whose required support is absent; inspect the whole-order state including hidden mixed portions.

Expected:

- everyUnavailableIngress: clear refusal/blocked result before business effects.
- newBindings: 0.
- newReservations: 0.
- newIssues: 0.
- newTasksOrPrintJobs: 0.
- newCollectionsOrAttempts: 0.
- moneyLockOrCashOrSaleEffects: 0.
- quotationAndOriginalEconomics: unchanged.
- firstUsableSubsetCommittedWhenWholeOrderFails: false.
- paidUnknownOriginalRecoveryFabricated: false.

Missing routing/support/stock never grants Send or collection. Stock cannot be bypassed because Add succeeded at zero stock. Unsupported broader workflows stay required work; refusal is not a claim that successful physical binding/fulfillment is complete. Existing paid/unknown recovery must not be fabricated or undone by fresh-ingress unavailability.

Unresolved exact/native bindings: UNBOUND-01, UNBOUND-02, UNBOUND-03. These are not passes.

## FQADD2-018 — New stored wire is strict, correctly versioned and distinct from definition generations

Sources: qa/pos/contracts/FOOD-RECIPE-QUOTATION-WIRE.md# Immutable quotation; qa/pos/contracts/FOOD-RECIPE-QUOTATION-WIRE.md# Recipe publication signature boundary; qa/pos/contracts/FOOD-RECIPE-QUOTATION-WIRE.md# Proposed quotation storage; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# New stored wire boundary.

Layers: L1 codec/structural, L2 stored boundary. Profiles: N2.
Fixture: storedWire, recipe, selections and actual separately bound SOURCE_ROWS.

Actions:

1. Build the independent canonical expected framing from the declared field-order tables and legitimate binding values; round-trip both new bodies.
2. Check preparation defaults, selection defaults, exact UUID/integer/quantity/signature/reference representation and recipe signing-message bytes.
3. Mutate one stored field at a time: unknown/missing/inconsistent fields, schema/body mismatch, noncanonical order/whitespace, invalid Unicode, malformed IDs/revisions/digests, extra reference generation, or bytes exceeding 28672.
4. Compare immutable source reference storage generations to actual source rows while definition revisions remain the configured 11/7/9.

Expected:

- outerFieldOrder: exact storedWire tables.
- newQuotationSchema: sales.food.recipe-quotation/v1.
- newPortionSchema: sales.food.portion/quotation-v1.
- bothInitialEnvelopeRevisions: 1.
- initialPreparationRevision: 0.
- pickedUpAtDefaultEmitted: false.
- itemNoteDefaultEmitted: true.
- lineIdNullAndSeatNoteEmptyDefaultsEmitted: false.
- referenceRevision: actual immutable storage generation, never definition revision.
- referenceSigningKey: mandatory authentic key.
- foodPublicationOperationId: actual producing operation.
- catalogPublicationOperationId: null.
- signaturePrefix: "ukkera.company-food-recipe/v1\n".
- signatureHexLength: 128.
- digestHexLength: 64.
- maximumStoredUtf8Bytes: 28672.
- anyInvalidStoredMutationAccepted: false.
- eagerMigrationOrBusinessEffects: 0.

Only quotation/portion generation1 and initial preparation revision0 are numeric storage facts explicitly published here. Source storage generations are separately bound to actual immutable rows; no extra generation field exists. Valid synthetic cryptography proves structural/signature behavior alone, never native custody or Master authority.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-03, UNBOUND-05, UNBOUND-06. These are not passes.

## FQADD2-019 — Supported local backup/restore retains coherent quotation recovery and rejects corrupt originals

Sources: qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Verification obligations; qa/pos/contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md# Original ownership and reads; qa/pos/requirements/OWNER-DIRECTIVE.md# Test-design separation (mandatory); qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md §§7,10.

Layers: L2 durable backup/restore, L3 actual original recovery, L5 restart. Profiles: N2, N5.
Fixture: settled FQADD2-004 and a complete supported synthetic local backup with its original resources.

Actions:

1. Create a coherent supported local backup; restart/restore by its legitimate local recovery path using fresh admitted identity/session as required.
2. Read own-check and recover original firstAdd, then retry that exact ID without new discovery/repricing.
3. On isolated synthetic copies, test truncated/corrupt/wrong-branch backup and a restored copy lacking a mandatory original resource.

Expected:

- completeRestoreOrderPayableMinor: 22000.
- restoredOperationPayloadDigestActorResult: exact original.
- restoredQuotationPortionBatchMembershipsAndResources: complete original coherent cut.
- newKeysSessions: no stale bearer resurrection or device-private-key cloning.
- corruptOrWrongBranchRestore: rejected; previous usable state retained.
- missingOriginalRead: explicit refusal/gap, no repair/reprice or zero-loss fiction.
- duplicatedBusinessOrStockMoneyKitchenEffects: 0.

A completed backup job is not restore proof. Use only isolated synthetic recovery material; preserve all historical artifacts. A missing native/source/backup fixture remains UNBOUND. No central implementation or verification is performed by this local specification.

Unresolved exact/native bindings: UNBOUND-02, UNBOUND-05. These are not passes.

## Arithmetic and numeric provenance

- Two original servings: 2 × 11,000 = 22,000 minor EGP.
- One unpaid, never-sent cancellation: remaining payable 1 × 11,000 = 11,000; the original immutable 22,000 batch stays unchanged (operational specification §7, not-sent draft recomputation).
- Two later servings: 2 × 14,000 = 28,000; both uncancelled batches total 50,000.
- Eight original servings: 8 × 11,000 = 88,000; 1 batch + 8 quotations + 8 portions + 1 revised order = 18 FOOD aggregate writes.
- Nine mixed original servings: 9 × 11,000 = 99,000; nine NOT_SENT portions, exactly one unbound beyond an eight-row page.
- Per-serving ordered ingredient facts: 1,000 g ÷ 10 = 100 g and 500 g ÷ 10 = 50 g. Both components share a SKU but remain distinct. These are captured recipe facts, not an ingredient issue.
- Draft/Add/cancellation response revisions and native/source generations are constrained returned bindings; no unprovided increment or generation is invented.

No application, production test, build, native source acquisition, backup restore or device workflow has been executed by this specification.
