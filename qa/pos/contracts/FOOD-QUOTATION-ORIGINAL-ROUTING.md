# Original quotation-to-routing correspondence

Required read-only prerequisite for later physical ingress under #28/#6. This
contract does not activate Send, collection, a writer or an RPC capability.
Use the existing [routing value types](FOOD-QUOTATION-ROUTING-PREPARATION.md) and
[quotation construction constraints](FOOD-RECIPE-QUOTATION-WIRE.md).

## Pure checked correspondence

`FoodRecipeRouting.requireOriginalFacts(quotation, snapshot)` must reject any
candidate that is not an exact routing extension of that original quotation.
On success it returns a defensively retained `LocalFoodRecipeSnapshotV1` with
all candidate facts preserved. This is shape correspondence, not authentication,
stored-order membership, current applicability or execution authority.

The quotation's portion/activity/channel, recipe/publication/output identities
and revisions, choice, ordered modifiers, literal description, yield/portion/
pricing SKU, ordered ingredient components/quantities and signed-publication
bytes are unchanged. Its ordered original sources must be the candidate's exact
prefix. Only route version, derived snapshot identity, warehouse, exact ordered
station routes and their native version references are added. Appended references
satisfy all routing-preparation constraints; no extra, missing, substituted,
reordered or duplicate original source is accepted. The candidate's collections
are captured before validation. Later mutation of its input lists or of exposed
returned lists cannot alter the checked result. Neither input is modified.
Failure is propagated, not null/unavailable; exception class/message is not fixed.

### Public candidate construction

`LocalFoodRecipeSnapshotV1` is a public data class. Its constructor fields, in
order, are `snapshotId,portionId,routeVersionId,activity,channel,recipeId,
recipeRevision,publicationId,outputSkuId,outputSkuRevision,choiceId,modifierIds,
description,yieldQuantity,portionQuantity,pricingSkuId,ingredients,warehouseId,
routes,signedPublication,sources`. IDs, revisions, quantities and reference values
use the same public types as the quotation and projection contracts.
`modifierIds` is `List<DomainId>`, `ingredients` is
`List<LocalFoodIngredientV1>`, `routes` is `List<LocalFoodStationRouteV1>`, and
`sources` is `List<LocalFoodSourceReferenceV1>`. The generated Kotlin `copy`
accepts named replacements for these fields while retaining the other values.

A lawful candidate can therefore be constructed with separately mutable input
lists, or copied with such replacements, to exercise the checker's defensive
capture. The candidate constructor checks value shape; it does not itself promise
to copy its lists or supply authentic source/native custody. The checked result
must be independent of later candidate-list mutation. These declarations are
construction facts, not fixture values, expected results or an execution grant.

## Mandatory literal-original source verification

`TransactionFoodRecipeRoutingVerificationSource` extends
`TransactionFoodRecipeRoutingSource` and requires
`requireOriginalRouting(sources, quotation, snapshot): Set<RecoveryResourceKey>`.
It has no default acceptance. Both actual catalog adapters use the same shared
source-verification behavior. `sources` is the actual
`LocalCommerceOriginalSources` of the future binding operation's literal original
cut, not a reconstructed current view or the old Add's unrelated cut.

Verify checked correspondence first, then authentic immutable original quotation
publications and the exact chosen routing decision on that original cut:

- Same active original recipe revision/publication and original output/ingredient
  SKU revisions; current replacement pricing or publications cannot change facts.
- Exact recipe/activity/channel route claim, current route and station operation
  versions, ordered symbolic targets, distinct active stations and active selected
  warehouse. Historic signatures alone do not prove original-cut applicability.
- Full canonical rows, immutable publications/configuration versions, actual
  producing operations and their retained source/write/claim provenance.
- Complete observed resource union: authority/signing/version references,
  warehouse identity and authority, stock, station and derived snapshot aliases.
  Return an immutable retained set; no borrowed source survives the call.

Missing, corrupt, inconsistent or expired originals fail. Do not return a success,
null, Boolean certificate or accepting fallback. No new effective price or catalog
cursor is read. The checked snapshot, rather than a caller's mutable lists, must
be used throughout asynchronous source verification and resource derivation.

## Limits

This source check neither proves stored sidecar/order/batch membership nor owns a
native conversion operation. Complete mixed quoted/routed histories, immutable
sidecars, exact real before/after writes/results/resources, genuine kitchen
support, Master authorization and atomic stock/collection effects remain required.
Send and whole-order BeginCollection stays held until those joins exist;
SendReserved is never rebound. Production source/persistence/RPC, concurrency,
restart/fault/backup and owner/platform acceptance require separate actual evidence.
