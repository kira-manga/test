# Kitchen routing — existing public codec declarations

Additive declarations only, supplementing [routing behavior](LOCAL-KITCHEN-ROUTING-BEHAVIOR.md).
Baseline: `0bad9aac797a64b504b3761a3f9a782343496cd8`.
This is not a new authority, observer, wire change or executed result.

## Existing command profiles

- Legacy: `LocalFoodProfileV1.COMMAND = CommandKey("sales.food.write", 1)`;
  `LocalFoodCodecV1.command(operationId: OperationId, request: LocalFoodRequestV1): MutationRequest`;
  `LocalFoodCodecV1.decode(bytes: StoredBytes): LocalFoodRequestV1`.
- Normalized stock: `LocalFoodStockCodecV2.COMMAND = CommandKey("sales.food.stock", 2)`;
  `LocalFoodStockRequestV2.Preparation(request: LocalFoodRequestV1)`;
  `LocalFoodStockCodecV2.command(id: OperationId, request: LocalFoodStockRequestV2): MutationRequest`;
  `LocalFoodStockCodecV2.decode(bytes: StoredBytes): LocalFoodStockRequestV2`.
- `MutationRequest` exposes `operationId`, `command`, `payload` and optional
  `actionApprovalId`. Scope, original actor and authority are not request-body fields.
- Whole-portion `LocalFoodRequestV1.Station` fields/action are retained in
  [station declarations](LOCAL-KITCHEN-STATION-DECLARATIONS.md). Wrapping that
  request is not an additional station/task/quantity coordinate.

## Query binding declarations and limits

`queryDigest(scope: BranchScope, actorId: DomainId, key: ReadKey,
normalized: StoredBytes): PayloadDigest` is the existing public query identity
function. `PayloadDigest` represents exactly 64 lowercase SHA-256 hex characters;
syntax alone is not authenticated evidence.

`ReadContext` exposes scope, actorId, key and semanticDigest but its constructor
is internal to the database module. `PreparedRead.requirements` exposes current
`AuthorizationRequirement` values; an `ActionBinding` exposes documentId,
revision, payloadDigest, optional operationId and bounded reasonCode.
A requirement's declared exact-station/scope/actor/query binding is not an
admitted principal or permission proof.

This catalog supplies no independently fixed digest golden vector, public
ReadContext factory, authenticated profile provisioner, authorized-action factory,
canonical saved-body/original-actor observer or production fault witness. Tests
requiring those bindings must identify the missing prerequisites rather than
invent an API or claim a stronger pass from codec round trips.

Source declarations: `adapters/sales-store/LocalFoodContractV1.kt`,
`adapters/sales-store/LocalFoodStockBridge.kt`, `core/database/ReadContract.kt`,
`core/database/CommandContract.kt`, `core/database/AtomicMasterStore.kt`,
`core/security/Digest.kt`, `core/security/Authorization.kt` (all under `apps/pos`).
