# Original FOOD quotation resource aliases

Supporting boundary for #28/#6 and the existing recovery/source-closure rules.
The [membership contract](FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md), original
quotation/routing correspondence and original operational specification §§3,
5–6 and12 remain authoritative. This boundary does not activate a writer,
Send, collection, kitchen support or RPC.

`foodOriginalQuotationResources(portion, quotation, priceBatch)` accepts the
actual stored envelopes and returns a set of `RecoveryResourceKey(kind,resourceId)`.
`foodQuotationResources(...)` remains a strictly quoted wrapper. Both are
same-module structural boundaries, not native/source/authorization proofs.
The complete original batch must be closed separately before its aliases are
used by a production operation.

## Literal pair and immutable economics

- All three envelopes share branch scope, order and immutable batch membership.
  The batch and sidecar retain generation one and the same original operation.
  The sidecar retains its derived identity and the exact member portion ID.
- A quoted member retains its explicit quotation schema/ID and existing
  preparation restrictions. Preparation revision zero shares the original
  sidecar/batch operation. Its later cancellation does not change that original.
- A routed member retains its actual routed body/schema and has preparation
  revision at least one. It must pass complete original quotation/routing fact
  correspondence. Its later operation need not equal the original Add operation.
- Selected output, recipe/revision, choice, modifier set and quantity match the
  sidecar. Its exact original price line and provenance match commercial line,
  portion, selected pricing SKU, branch scope, quantity, price revision and
  effective unit price. No current price, route or catalog read is performed.
- Missing, duplicated or disagreeing required pair/price/provenance facts refuse;
  no nullable/partial alias result or input repair is allowed. A public constructor
  refusing a malformed shape is separate from execution of this boundary.

## Exact aliases

For either body, include:

- `ORDER_CUSTODY`: order ID, portion ID, immutable sidecar ID and price-batch ID.
- `AUTHORIZATION`: recipe ID and recipe-publication ID; each distinct output,
  pricing and ingredient SKU; every original quotation source's ID, authorizedBy,
  optional signingKeyId and optional operationId (as the same UUID DomainId).
- `STOCK`: each distinct output, pricing and ingredient SKU.
- `AUTHORIZATION`: price provenance's company publication/rule, optional policy
  entry/publication and optional branch override event.

For an actual routed body additionally include:

- `ORDER_CUSTODY`: routed snapshot ID and each routed station ID.
- `AUTHORIZATION` and `STOCK`: warehouse ID.
- `AUTHORIZATION`: each routed station ID and every routed source's ID,
  authorizedBy, optional signingKeyId and optional operationId. The routed
  source list includes the unchanged original prefix and lawful route/station
  extension. Shared aliases occur once because the result is a set.

Symbolic quotation route keys alone create no station, warehouse, snapshot or
stock allocation. This helper is a supplement, not the complete operation resource
set. Production callers must retain the union of existing order/owner/preparation,
issue/reservation/task, financial/native and authentic observed-source resources.
Warehouse authorization, route-definition and product/tax dependencies are not
all recoverable from these three envelopes: their genuine source collectors remain
mandatory; no alias is invented or omitted to replace those collectors.

No reservation, issue, task, tender or financial alias is invented by this
boundary. The returned set is defensively retained; changing
caller collections, returned collections or later routing cannot change an
already returned alias set. Input values, identities, canonical bytes and
ordered facts remain unchanged on success or refusal.

## Verification limits

Fixed value fixtures from the independently frozen quotation/routing/membership
cases may exercise exact alias derivation. They cannot prove signed publication
authenticity, native custody, complete current/literal-original source closure,
Master permissions, durable effects, persistence/RPC or platform behavior.
Those obligations and genuine loader/native integration remain separate.
Central implementation and verification remain held; owner acceptance is #61.
