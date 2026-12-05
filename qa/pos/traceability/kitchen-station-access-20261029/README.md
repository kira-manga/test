# Kitchen station access — bounded verified increment

## Integrated correction

- Kitchen action hints now require an explicit station target. Target-less ALLOW
  is not assignment; matching/broad DENY still wins. Other actions are unchanged.
- New `stock.normalized.station-profile/v2` returns only the current qualified
  stock-route Boolean under exact-station `KITCHEN_TASK/PERFORM`. The existing
  broader inventory read and its inventory permission remain unchanged.
- Only fresh Start/Ready staging uses this narrow read. Missing capability,
  refusal or malformed output cannot silently choose legacy or request broader
  inventory access. Saved command profiles, IDs, actors, payloads and retries are
  untouched. The existing Master remains authoritative for all protected operations.
- The read is registered through the existing common stock services/read roster.
  No native adapter, grant, database schema or existing serialized format changed.

## Actual verification

Separate source review accepted the hint and route corrections. The five-file
common test harness was checked against the independently frozen exact inputs and
expectations before execution. The configured selected tests actually ran;
compilation/dependency outputs retained their normal compatibility checks.

**13 JVM methods passed, zero failures/errors/skips:** six new frozen station
input/hint/form methods, four unchanged session-policy methods and three unchanged
original-ID Fulfillment recovery methods. Affected inventory-store and app-gateway
JVM and Android compilation passed. This is not a full application/device build.
[Test names and exact source hashes](EVIDENCE.json).

The new six methods bind all 24 grant-shape rows, 15 current station/eligible-form
rows, 19 independently current directory rows, two separately valid baselines
following rejected candidates, and nine prior-state form rows. These overlap and
are **not** a count of complete scenarios. All 33 matrix cases retain partial
bindings; 239 expected fields and 12 common assertions are mapped without changing
the frozen expectations. [Assertion-level results and blockers](ASSERTION-BINDINGS.json).

- [Frozen matrix](../../freezes/kitchen-station-hints-v1/FREEZE.json)
- [Separately frozen constructor coordinates](../../freezes/kitchen-station-hint-coordinates-v1/FREEZE.json)
- [Station behavior](../../contracts/LOCAL-KITCHEN-STATION-BEHAVIOR.md)
- [Routing behavior](../../contracts/LOCAL-KITCHEN-ROUTING-BEHAVIOR.md)

## Remaining required verification and development

This run does not test successful production fresh-route/staging, actual Master
policy enforcement, original native history/SQLite, admitted RPC, complete task
transitions, restart or owner/device acceptance. The dedicated routing cases are
separate. Quantity/UOM and live boot/expiry semantics are not established by the
constructor-only coordinates.

Named-other/foreign-scope policy rows cannot be narrowed to fit the display-policy
constructor; their unavailable station/form/directory bindings remain blocked.
Retired-response/task-form assertions cannot be proved by context-free helpers.
Original bodies, current authority and production persistence/RPC remain unrun.

Full send/reservation/course/quantity/cancellation/remake and unattended Kitchen
service-account work remains required. No Feature/Epic is declared Development
Complete; no owner-ready build or product acceptance is established. Track #30,
#40, #42 and #59; owner acceptance remains #61. Central work remains held.
