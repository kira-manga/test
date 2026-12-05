# Original quotation loaders and batch origins

Supporting current/history integration for #28/#6 and #51/#59. Original operating
specification §§3, 5–6 and 12, route-free Add, quotation membership, routing and
resource contracts remain authoritative. This boundary introduces no wire/schema
change, writer activation, Send, collection or remote serving.

## Immutable batch origin

The actual generation-one PRICE_BATCH must belong to its original producing
operation. That producer's scope, operation/batch ID, order ID and complete ordered
portion/commercial-line/quantity membership must agree with the retained batch.
The normalized original request remains canonical.

- An explicit old FOOD Create/Add, streamed Preparation(Create/Add), or streamed
  ActivityProtectedAdd is a routed-origin batch, not quotation-sidecar custody.
- An explicit streamed ActivityProtectedQuotedAdd is sidecar-backed even after
  every current portion becomes routed.
- Missing, duplicate, contradictory or unknown original profiles reject. A
  quotation's derived ID, preparation revision, current read absence or an
  unobserved original row does not establish a legacy profile.

The internal `foodPriceBatchProducerProfile(priceBatch, legacyProducer,
normalizedProducer)` requires exactly one original producer and returns
`ROUTED_CREATE_OR_ADD` or `QUOTED_ADD`. This structural classification grants no
native custody or permission. The actual callers must additionally prove the
exact batch source/write and its complete genuine same-loan original producer.
Queued whole-original obligations must finish before outer acceptance; enqueuing
alone is not completion.

## Current and literal-original closure

For a sidecar-backed batch, load all actual member envelopes in the immutable
price-line order, each original sidecar exactly once and the actual price batch.
Both all-quoted and mixed/all-routed states retain their actual stored bodies.
Derive a routed member's quotation ID only to look up its literal saved sidecar;
the lookup cannot manufacture authenticity. Require the complete structural
membership join and every signed original quotation. Every routed member also
requires its complete historical snapshot on the same current/original source
loan. No current-price or current-routing backfill is allowed.

Whole-order current readers close each sidecar-backed batch once within the
request's existing cumulative budget, including members outside the displayed
page. Selected original/station readers close the selected sidecar-backed batch,
not unrelated batches. Existing selected legacy historical/economic checks stay
separate; older records need not suddenly contain every unselected batch member.
Strict all-quoted Add/cancellation boundaries remain explicit.

Complete current native sidecar/writer/claim census remains mandatory. Literal
original sources require explicit observations: a missing observation is failure,
not proved absence. Extra unexplained source/claim observations cannot disappear
through legacy classification or a cache. Cache only completed exact batch joins
within the existing owner/lifetime; failed/in-progress proof supplies no result.

Resource closure retains the union of exact original quotation/routing aliases,
authentic observed sources and existing order/owner/stock/financial/native effects.
Keep full result/write/claim/job/source complement, authorization and native
closure checks. Failures return no usable partial cut; no writes, repaired inputs,
stock/money movement or new operation identity may follow from a failed loader.

## Verification limits

Value-only classification and alias assertions do not qualify these genuine
loaders. Production current/literal-original custody, native writer census,
durable restart/fault/backup, authorization and admitted RPC need authentic
fixtures. Missing fixtures remain UNBOUND/UNVERIFIED; compilation or structural
membership success cannot be reported as a production integration pass. Existing
Send/BeginCollection holds and pinned SendReserved remain unchanged. Owner
acceptance is #61; central implementation and verification remain held.
