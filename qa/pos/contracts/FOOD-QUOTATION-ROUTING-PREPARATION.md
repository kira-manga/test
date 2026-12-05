# FOOD quotation routing preparation

Behavior-only boundary for [later physical ingress](LOCAL-FOOD-ROUTE-FREE-ADD.md#later-physical-ingress),
tracked by #28/#6. This is not an execution, implementation or acceptance claim.

## Read-only current preparation

`TransactionFoodRecipeRoutingSource.prepareRouting(view, quotation)` returns an
immutable `PreparedFoodRecipeRouting(scope, snapshot, recoveryResources)` or
unavailable (`null`). The input is a saved original recipe quotation, not a
caller-supplied RPC recipe or authorization token.

Public value types: `scope` is `BranchScope(organizationId, companyId, branchId)`,
each a canonical UUID `DomainId`; `recoveryResources` is a set of
`RecoveryResourceKey(kind, resourceId)`, with an existing `RecoveryResourceKind`
enum and UUID `DomainId`. Relevant kinds are `AUTHORIZATION`, `STOCK` and
`ORDER_CUSTODY`. Each route is `LocalFoodStationRouteV1(routeKey, stationId,
stationRevision, mode)`, using UUIDs, a `Revision`, and `FoodStationDeliveryMode`
(`DISPLAY` or `PAPER`). These shapes carry no native ownership proof.

Each source reference is `LocalFoodSourceReferenceV1(kind, id, revision, digest,
authorizedBy, signingKeyId, operationId)`. `kind` is a string; `id` and
`authorizedBy` are mandatory non-null UUID `DomainId` values; `revision` is a
`Revision`; `digest` is a `PayloadDigest` (64 lowercase hexadecimal characters).
Only `signingKeyId` (`DomainId?`) and `operationId` (`OperationId?`, a UUID
identity) are nullable. An authority ID in a value fixture is not proof of native
authorization. Source storage revisions need not equal definition revisions.

- Verify authentic original quotation facts, then current applicability of that
  same original recipe, output/ingredient revisions, active routing, warehouse
  and distinct stations for its activity/channel and ordered symbolic route keys.
- Do not look up a new price, catalog cursor or replacement recipe/SKU publication
  to change old facts. Later pricing changes never alter this preparation.
- Include the complete observed recovery-resource union, including authority,
  publication/signing, route/station versions, warehouse, stock and snapshot
  dependencies. No borrowed view survives in the result.
- Ordinary unavailable current configuration (no route claim, missing current
  station/warehouse, inactive configuration or replaced original recipe) returns
  unavailable. A dangling route claim, missing immutable publication/version,
  corrupt original facts, I/O or expired-loan failure must propagate as a failure,
  not a successful preparation or an accepting default.
- Both installed catalog adapters have the same behavior. Preparation performs
  no writes and supplies no kitchen ownership, permission, reservation, issue,
  task, collection or money-lock authority.

## Pure original-fact projection

`FoodRecipeRouting.fromQuotation(quotation, routeVersionId, warehouseId, routes,
routeSources)` adds only route/warehouse/station/version facts to the existing
routed snapshot. It preserves every original scalar, ordered modifier and
ingredient (including distinct components sharing a SKU), original description,
exact quantities, signed-publication bytes and ordered original source reference.
The snapshot ID uses the existing portion/publication/route-version identity.
The original quotation and its immutable identity are unchanged.

Routes must match the quotation's ordered route keys exactly, with distinct
stations and positive station revisions. Appended sources are distinct positive
native configuration-version references with original operation identities; they
include the chosen route version and one station version per route. They cannot
replace or duplicate original publication references. This checks shape only:
authentic source verification remains the installed adapter's responsibility.

All returned collections are defensively stored. Mutating input collections or
attempting to mutate an exposed collection cannot alter the prepared facts or
resource set. A projection contains no price or execution grant.

## Still required outside this boundary

Actual Send/whole-order BeginCollection must bind through one genuine atomic
operation with current Master authority, execution support and full stock. Mixed
quoted/routed current history, immutable sidecars, literal-original conversion
proof, native producer closure and pinned SendReserved behavior remain mandatory.
No writer hold, stored schema, RPC capability or payment boundary is changed by
this read-only preparation contract. Real production persistence/RPC, restart,
concurrency/fault and owner/platform acceptance remain separate obligations.
