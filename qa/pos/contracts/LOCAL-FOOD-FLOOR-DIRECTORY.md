# Local FOOD floor/table directory

Bounded implementation scope within #29 / LF-ORDER-03, parent #6. This contract
does not remove the original floor occupancy, table/order moves, optional guest
and seat allocation, compatible split/merge or their acceptance requirements.

## Observable configuration

- A branch has actual persisted floor and table definitions, not example rows or
  free-text order references. Each definition has a stable ID, English/Arabic
  names, layout-order integer and explicit enabled/disabled configuration state.
- Names use the existing local naming rules: at least one language nonblank,
  each at most 160 UTF-16 units, no ASCII controls (U+0000–001F, U+007F). Valid
  Unicode remains literal; no trimming, normalization or forced translation.
  Display may fall back to the other language when one name is blank.
- Layout order is 0..9999. This bounded directory supports 16 retained floor IDs
  and 100 retained table IDs per branch; disabled definitions count. Capacity
  refusal is explicit and atomic, not successful truncation.
- Floor/table IDs are disjoint. A table references a real same-branch floor.
  Its floor ID is fixed after creation in this foundation. Administrative table
  relocation needs a later explicit compatible transition; this editor is not a
  table/order move or an ownership handoff.
- Active tables require an active floor. A floor with active child tables cannot
  be disabled. Disable affected tables first. Inactive definitions remain
  browsable and selectable **as configuration**, never as fulfillable/free tables.
  No hard-delete operation is offered.

## Mutation and authority

- Separate Floor/Table configuration commands replace the selected definition
  using compare-and-set on its storage revision. Creation requires no prior
  revision; updates require the exact current revision. First revision is 1;
  a successful update advances it once. Stale/conflicting input has no business
  changes; the normal durable rejected-command result may be retained.
- `FLOOR_CONFIGURE` / `ADMINISTER` is a dedicated current Master permission bound
  to the target definition. `FLOOR_READ` / `PERFORM` is a separate current branch
  permission for directory/detail reads. Neither an existing catalog, kitchen,
  order nor account-administration grant implies these permissions.
- New action tags are appended without changing existing identities/ordinals.
  Explicit named installation-policy grants can carry these tags; existing
  policies/bytes are preserved, no missing grant is supplied by default, and
  unknown tags still refuse.
- Each submitted mutation keeps its original application operation ID and
  canonical input. Identical retry returns the recorded result without another
  revision increment. Reusing that ID for different input never replaces the
  original. Lost replies/restart require original-result lookup, not a new ID.
- Master checks current employee/session/device/policy state independently of
  client hints. Authorization and commit serialize with revocation. A revocation
  that wins first prevents effects; a prior durable commit is not undone.
- Successful result, definition/version, audit and outbox persist atomically.
  Retained-history validation must prove the actual producer and prior source;
  no supplied record, accepting default or in-memory substitute establishes it.
  Malformed input and rejected configuration never change orders, ownership,
  preparation, stock, payments, drawers or receipts.

## Read and application behavior

- Floor pages, tables-for-floor pages and direct table detail come from real
  protected Master reads. A tables page/detail includes the exact current parent
  floor from the same read cut. Cross-branch IDs and unauthorized direct reads
  do not reveal definitions or another employee's data.
- Pages contain at most 20 definitions, in stable ID-keyset order. The cursor is
  the last returned ID, not an occupancy/order identifier. Layout order is
  persisted descriptive metadata; a single page is not claimed to be the entire
  globally layout-sorted floor plan. Other pages may observe newer read cuts.
  `nextAfter=null` means the terminal page; a nonnull cursor is supplied only
  when another page exists. Limits outside 1..20 refuse, never truncate silently.
- Selection retains the definition ID and storage revision. It opens only that
  definition/current floor. No bill/owner/customer/kitchen/payment data is in
  the floor/table response; configured or enabled never means free/occupied.
- Shared FOOD navigation exposes floors/tables and real configuration editors.
  New IDs are allocated only on explicit editor opening, not recomposition/read.
  Existing definitions and their expected revisions are captured exactly.
  Normal dirty/busy/unknown-operation guards and session/private-state retirement
  apply. A failed/late read does not resurrect a previous private page or grant.
- English/Arabic notices state the bounded configuration-only scope. Missing
  managed occupancy, assignment/moves/seats/split/merge actions stay unavailable,
  not simulated by labels. Original order reference editing is unchanged.

## Verification limits

Independent cases must be frozen before execution. Supporting codec/controller
tests do not qualify genuine database transactions, admitted RPC, restart/fault/
backup or current-authority races. Those automated integration obligations remain
required; owner/device acceptance is separate in #61. Public DTOs, codec signatures
and the six configuration refusal codes are listed below. Exact wire/history
fixtures and production harness bindings remain separate verification requirements.
No passing result or completed Feature is asserted by this document.
Central implementation and verification remain held.

## Public application binding

New commands use `LocalFoodFloorProfileV1.COMMAND` and
`LocalFoodFloorConfigurationRequestV1.Floor(expectedRevision, floor)` or
`.Table(expectedRevision, table)`. Definitions have fields `id`, `names`
(`english`, `arabic`), `layoutOrder`, `active`; Table additionally has `floorId`.
The new command codec is `LocalFoodFloorCodecV1.encode/decode/command/decodeResult`.
Result is `LocalConfigurationResultV1(code, id, revision)`:

- Success: `food.floor.saved`, exact original target ID, first revision 1 or
  expected revision +1.
- Rejection: null ID/revision and one of `food.floor.stale`, `food.floor.capacity`,
  `food.floor.identity_conflict`, `food.floor.active_tables`,
  `food.table.floor_required`, `food.table.floor_changed`.

Reads use `LocalFoodFloorReadCodecV1.QUERY` and its `read/encode/decodeResult`:
`LocalFoodFloorQueryV1.Floors(after, limit)`, `.Tables(floorId, after, limit)` and
`.Table(tableId)`. `LocalFoodFloorPageV1` echoes the exact query and contains
`configured`, `floors`, `tables`, `floor`, `nextAfter`. Rows contain `definition`
and `storageRevision`. Floor lists have no tables/selected floor; table lists have
no floor-list rows and carry the selected current floor. Direct table detail has
at most one table and its current floor, with no next cursor. Unknown IDs return
no selected definition, not invented configuration. All values belong to the
single protected response; `configured` means a persisted floor exists, not
occupancy, readiness or a permission.

Shared UI selectors are `LocalFoodUiQuery.FloorDirectory(after)`,
`.FloorTables(floorId, after)` and `.TableDefinition(tableId)`. New form1 actions
are `FLOOR_CONFIGURE` / `TABLE_CONFIGURE`, with target ID, optional
`EXPECTED_STORAGE_REVISION`, optional English/Arabic scalar names, `LAYOUT_ORDER`
and `ACTIVE`; Table also has its fixed `FLOOR_ID`. These scalar-only forms carry
no record reference or line group. Supplied references, unknown fields, line
groups (even empty), lines or other form versions refuse. New target ID is created only when explicitly
opening a new editor. The existing original journal retains canonical input,
operation ID and recovery controls independently of replacement editor text.

Exact canonical wire bytes, retained-history format and native qualification are
not specified by DTO names alone. Do not invent those oracles or count their
assertions executed without the necessary independent binding and actual run.
