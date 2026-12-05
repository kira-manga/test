# Local Kitchen stock-route selection — public contract

This is a proposed bounded correction for [#30](https://github.com/ukkera/kmp-apps/issues/30),
not an executed result or a completed Kitchen Feature. Original station access,
current Master authority and stable-operation requirements remain authoritative.
It supplements [station behavior](LOCAL-KITCHEN-STATION-BEHAVIOR.md).

## Station-only route observation

`LocalStockRelationalQueriesV2` adds:

- `STATION_PROFILE = ReadKey("stock.normalized.station-profile", 2)`.
- `stationProfile(stationId: DomainId): ReadRequest`.
- A canonical JSON request object containing only `stationId`, with the declared
  valid DomainId value. Invalid IDs, malformed JSON, missing/extra fields or
  invalid types are refused rather than assigned a default station.
- The existing `normalized(bytes: StoredBytes): Boolean` decoder accepts the
  version-2 Boolean response (`version`, `normalized`). Another response version
  or an invalid response is not a reason to assume legacy routing.

The Master requires current local-employee/session/device/branch/policy authority
and `KITCHEN_TASK / PERFORM` for the exact requested station. Explicit assignment
is required; a target-less ALLOW, another station/tenant/named employee or a
matching DENY cannot authorize this read. Inventory, catalog, owner-order,
financial and cost permissions are not additional prerequisites.
The routing authorization carries the station ID, zero routing-metadata revision
and canonical query digest. Zero does not assert station existence, current task
revision or permission to mutate. Authorization cannot be reused for another
station, scope, actor or semantic query.

A successful response exposes only whether the current branch has a genuinely
qualified normalized-stock profile. It exposes no stock quantities, item/cost/
customer data, task rows or owner order. An unqualified/inconsistent profile is a
failure, not a false value or permission to guess a route. A genuine legacy
profile yields false; a genuinely qualified normalized profile yields true.
The existing branch inventory profile read and its inventory permission contract
are unchanged. This narrow read cannot authorize that broader read.

## Fresh Start/Ready and saved operations

Fresh Start/Ready staging requests the separate exact-station profile. For a
successful false observation it preserves the existing legacy FOOD command;
for true it selects the existing normalized-stock FOOD command. It retains the
same operation ID and whole-portion Station payload coordinates and action.
It does not issue ingredients, mutate a task, submit or acknowledge merely to
select/save a command. Ordinary staging still durably saves the chosen original
actor/profile/body before later submission.

Missing station-profile capability, denial, malformed/wrong-version reply,
session loss, storage uncertainty or transport failure cannot fall back to a
branch inventory read or silently stage a legacy command. A true profile without
the normalized FOOD command capability is NOT_IMPLEMENTED, not a legacy fallback.
Other FOOD actions retain their existing route and permission contracts.

A saved command is never rerouted: submission, retry and lookup retain its
original ID, original actor, command profile and immutable saved body even after
a profile change. Current Master authorization still governs every protected
submission and result disclosure; saved bytes are not a frozen permission grant.

## Verification boundaries

Independent input/codec/handler and client-staging tests must identify their
actual layer. Synthetic granted display inputs, fake reply ports and in-memory
fixtures cannot establish real authentication, durable original-history/SQLite,
admitted RPC, native restart or complete Kitchen workflow acceptance. Required
production integration and platform/manual checks remain separate and unverified
until executed. No original requirement or frozen expectation is removed.
