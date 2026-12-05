# Kitchen station workspace — supported public behavior

This supplement completes the supported station discovery and whole-portion
Start/Ready bindings in [the declaration catalog](LOCAL-KITCHEN-STATION-DECLARATIONS.md).
It is a public contract, **not an executed result or a declaration of Feature completion**.
Source baseline: `0bad9aac797a64b504b3761a3f9a782343496cd8`; the application
increment is `4600c5f4e56fff4d11ea013e6e52c5f2b78521cd`.
Original requirements remain authoritative. Cancellation/restoration/waste,
quantity splitting, course/fire and unattended service-account ingress are not
provided by this bounded contract and remain required work where applicable.

## Presentation and discovery

- The `KITCHEN` workspace accepts only `ConfiguredStations`, `StationLabel`,
  `StationTasks` and `Task` selectors. Its only mutation forms are the existing
  `FOOD_STATION_START` and `FOOD_STATION_READY` actions. Those names do not imply
  an owner-food permission or an additional Kitchen command version.
- Directory labels expose station ID, English/Arabic names, active state,
  `DISPLAY`/`PAPER` delivery mode and configuration storage revision. Inactive
  station labels can appear in the configured directory. Discovery alone is not
  a task assignment or permission to start work.
- Task projections expose the declared order/portion/task/station IDs,
  description, quantity, item note, service reference, task/preparation state,
  delivery mode and revisions. They do not supply an owner's private order,
  customer, financial or cost projection. No new structured modifier/course/fire
  fields are declared by this supplement.
- The directory has at most 20 distinct ascending station IDs per page; task
  pages have at most 16 distinct ascending task IDs. Continuation retains the
  station/selector and advances only the declared cursor. When present, a cursor
  is the last returned ID and IDs are strictly after the supplied cursor.
  A task page can be empty. A direct task selects exactly one matching task.
- Each displayed page retains its own actor, company/branch, branch revision and
  observation time. Label and task replies are separate observations, not a
  combined stock/financial/revision snapshot.

## Current authoritative access

All calls require the current authenticated branch, session, device admission
and activated Master policy. Client action visibility is only a hint.

| Public call | Permission / verb | Target and revision coordinate |
| --- | --- | --- |
| `ConfiguredStations` | `CATALOG_READ / PERFORM` | Branch-scoped directory; no station action target. |
| `StationLabel` | `KITCHEN_TASK / PERFORM` | Exact station; configuration storage revision, or zero for an absent label. |
| `StationTasks`, `Task` | `KITCHEN_TASK / PERFORM` | Exact station; station-index storage revision, or zero for an absent index. |
| Start, Ready | `KITCHEN_TASK / PERFORM` | Exact station; expected Order storage revision. |

Kitchen task access requires an explicit matching station assignment. A grant
without station targets is insufficient. These endpoints currently accept local
employee principals; that is not completion of the separately required unattended
Kitchen service-account path.

A denied catalog directory does not revoke an independently granted exact-station
task read. Following renewal/reconnect, an explicit known-station selection can
request current revalidation. It cannot disclose retired pages, restore stale
authority, bypass preserved editable input/original-request guards, stage/submit
work or acknowledge a result merely to navigate. A denied revalidation leaves the
protected review requirement unresolved. Changed principals cannot adopt the old
employee's input, unresolved operation or protected result.

## Whole-portion Start/Ready

- The UI action identifies the exact displayed task, order, portion and station.
  Its expected order revision is the **Order storage generation**; its expected
  portion revision is the **preparation-domain revision**, not the portion row
  generation or a separately invented task revision.
- There is at most one assigned task per portion/station. The declared Station
  command therefore targets the order/portion/station tuple and contains no
  `taskId` or numeric quantity field. The displayed task must correspond to that
  exact tuple and revisions. The action covers that whole portion, not an
  arbitrary fraction of a task's displayed quantity.
- START and READY have null confirmation ID and return-disposition fields. The
  confirmation/disposition contract for cancellation is not an alternative
  Start/Ready payload.
- START requires a queued task and preparation `QUEUED`, `PREPARING` or
  `CANCEL_PENDING`. The acknowledged task becomes started. Preparation becomes
  `PREPARING` except that existing `CANCEL_PENDING` is retained. The existing
  ingredient issue is retained; starting is not a new ingredient issue or ticket.
- READY requires a started task and preparation `PREPARING`. The acknowledged
  station task becomes ready. The portion is ready only when every required
  captured station task is ready; otherwise it remains preparing. Neither action
  serves/picks up the portion, collects/refunds money or creates a new delivery job.
- Successful original result codes are `food.started` and `food.station.ready`.
  Compatible retained legacy and normalized-stock command profiles remain
  distinct. A saved request keeps its original profile, actor, ID and body;
  changing the active profile cannot rekey or reinterpret a saved operation.
- A stale revision or current authorization failure cannot commit the proposed
  business effects. An unknown outcome is not proof of rejection or permission
  to create a replacement operation. Matching authorized result recovery and
  explicit presentation acknowledgment remain separate from reading task state.

## Refusals and observation limits

Read denial/wrong scope is `DENIED`, not successful empty data. Missing direct
task/label is `FOOD_TARGET_UNAVAILABLE`; finite declared capacity refusal is
`FOOD_CAPACITY_REQUIRED`. Invalid input is `INVALID_INPUT`; an uninstalled query
is `NOT_IMPLEMENTED`; busy is `RETRY_LATER`; storage uncertainty is
`STORAGE_UNCERTAIN`. Lost/stale session or actor/scope/device custody mismatch is
`SESSION_ENDED`. Other unavailable results remain `UNAVAILABLE`. Cancellation
does not become a fabricated business rejection.

This contract does **not** add a public per-operation original-actor or canonical
stored-body observer. Summaries, a task's started state and result bytes are not
that observer. Cases needing it, genuine synthetic provisioning, deterministic
production fault/witness bindings, admitted RPC, native storage/restart or actual
device/assistive execution must retain their explicit missing prerequisites.
No unexecuted variant becomes passing by publishing this contract.
