# Kitchen board action review — public behavior contract

Requirements and intended observable behavior only; no implementation or test
result is specified here. Original restaurant/café preparation, current Master
authority, durable operation identity, English/Arabic and accessibility requirements
remain authoritative. This adds a convenient entry point, not a new kitchen command.

## Scope

The current station task board offers **Start preparation** for queued, unstarted
work and **Mark ready** for started, preparing work. Existing **Open task** remains
available. The actions lead to the existing explicit review/confirmation and
original-operation staging/submission journey; pressing a board action must not
start preparation, record readiness, allocate an operation, or change stock/money.

The board is not authority. Before offering the selected review, obtain a fresh
protected task read for the exact station/task. Its order, portion and task IDs,
order storage revision, preparation revision, task state and preparation state
must agree with the selected displayed row. A stale/different/unavailable task
cannot silently open another action or adopt a newer task revision. Current
Master permission checks remain required at reads and business commit.

The existing action review contains the selected station/order/portion/task and
expected versions. No raw-ID retyping or manual copy is required to initiate it
from the board. Explicit review, confirmation, Stage, Submit and original-result
acknowledgement/recovery remain separate decisions. Ready, cancellation-pending,
cancelled and other states outside the pairs below do not offer these board
shortcuts. Existing legitimate task-detail actions remain accessible through
Open task; this convenience entry point does not remove their original workflows.

Navigation away, session/permission/connection replacement or a late reply must
not attach private task data or an action form to another page or employee.
Returning to the station board uses a fresh protected read, retaining its exact
station and pagination selector, not a cached task snapshot. If an original
operation is staged or its outcome is unknown, its identity and normal recovery
obligations remain intact; navigation cannot repeat it.

## Public selectors and identities

- `StationTasks(stationId, afterTaskId?)`: current bounded station task page.
- `Task(stationId, taskId)`: one current protected task.
- Task coordinates: `stationId`, `taskId`, `orderId`, `portionId`,
  `orderStorageRevision`, `preparationDomainRevision`, `taskState`, `preparation`.
- Existing operations: `FOOD_STATION_START` and `FOOD_STATION_READY`.
- Intended eligible pairs: task `QUEUED` / preparation `QUEUED` for Start;
  task `STARTED` / preparation `PREPARING` for Ready.

No schema, serialized command, durable result or Master authorization contract is
changed. Paper acknowledgement, stock-return cancellation, multi-task batching,
delivery/COD, native RPC suitability and full kitchen acceptance remain separate.

## Verification obligations

Independently derive positive, stale/mismatched task, wrong form, denied read,
late reply/lifetime change, explicit no-dispatch selection, original recovery and
station return cases from the original requirements and this public behavior.
Specify unit/controller and real Master/persistence/local-communication layers
separately. Controlled ports establish only their bounded layer; installed UI,
native persistence/RPC and physical acceptance must remain unverified until run.
Freeze expectations before execution without weakening earlier frozen scenarios.
