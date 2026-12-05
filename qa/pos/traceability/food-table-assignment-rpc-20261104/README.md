# Protected table-assignment RPC — 4 November 2026

## Implemented scope and review

Based on `bf522e67`, the shared `FOOD_TABLE_ASSIGNMENTS` /
`FOOD_TABLE_ASSIGNMENTS_ONLY` attachment connects the existing assignment/move
command, own/exact check and binding reads, protected floor/table browsing,
form1, explicit Stage/Submit and original recovery. Its three fixed version-1
procedures preserve existing request/result carriers and saved formats.
It adds no Draft/Add, kitchen, payment, floor administration, occupancy, seats or
split/merge. Current Master authorization is independent of Client presentation.

Retained success disclosure closes immutable assignment and earlier FOOD/owner
and directory producers. Refusal disclosure uses the actual native original
BEFORE observations and joins earlier FOOD writers and claim acquisitions before
interpreting ownership. Captured requirements and literal rows are not grants.
Missing or unsupported proof remains unavailable. The existing FOOD marker and
complete-tail checks are preserved; no history view or current-owner substitute
is fabricated. Typed results are validated before durable client remembrance
and application acknowledgement; failed remembrance retains the original intent.

Initial source review found no additional concrete defect in the reviewed
attachment. Subsequent catalog compilation exposed two omitted exhaustive
configuration mappings for the new profile; both now explicitly refuse it.
No configuration permission or accepting fallback was introduced.
The six sales/catalog membership methods were compared with the frozen inputs;
their guarded invalid-limit input and API bindings were consistent. This is source
review, not native persistence or admitted-RPC acceptance.

## Automated verification

**345 JVM methods passed** across recorded selections: 24 new bounded supporting
methods and 321 regressions, zero failures/errors/skips in the final selections.
These are bounded checks, not whole-workflow or native/RPC qualification.

| Selection | Outcome | Coverage |
|---|---|---|
| Database descriptors and existing FOOD refusal/admission checks | **20 PASS**, zero failures/errors/skips | 2 new supporting methods + 18 regressions |
| Full local-RPC JVM test source set | **184 PASS**, zero failures/errors/skips | Existing identity, authentication, session and lifetime regressions |
| UI attachment and selected navigation/FOOD/floor regressions | **49 PASS**, zero failures/errors/skips | 9 new supporting methods + 40 regressions |
| Sales membership and selected assignment/FOOD refusal/kitchen checks | **25 PASS**, zero failures/errors/skips | 4 new supporting methods + 21 regressions |
| Catalog membership and selected directory/CAS checks | **15 PASS**, zero failures/errors/skips | 2 new supporting methods + 13 regressions |
| Gateway typed-result ordering and selected assignment/floor/FOOD-profile checks | **52 PASS**, zero failures/errors/skips | 7 new supporting methods + 45 regressions |

Database, local-RPC, UI, sales, catalog and gateway production JVM compilation passed.
Database Android production compilation passed in an isolated build. The combined
Android/Desktop source check also compiled the affected Android sales, catalog,
local-RPC, UI and gateway modules and completed the Android application Kotlin
task, then was interrupted during the Desktop dependency phase. It did not
produce a successful combined build or completed Desktop application task.
Standalone application confirmation remains pending; no installation, runtime
or Apple result is inferred from these compilation outcomes.

The earlier catalog method
`ffd025029UnitReadHandlerKeepsIdKeysetPagesCursorsAndDetachedCuts` failed with
`UncompletedCoroutinesError: After waiting for 1m, the test body did not run to
completion`. Source review identified repeated canonical serialization in prior
directory comparisons. The existing private, same-reader, 256-entry validated
producer cache now retains canonical references as well as originals/records.
Actual-write/hash, chronology/epoch, parent, rejection and native-authority checks
and floors-then-tables ordering remain unchanged. The selected catalog suite then
passed with the original deadline and frozen assertions unchanged. The earlier
failure is preserved; no broader runtime-performance improvement is claimed.
Earlier failed or interrupted compilation attempts remain retained failures, not
passing verification.

The focused checks select only the identified test sources and unchanged fixture
helpers. Database selection excludes unused test-only reverse project edges;
production sources and dependencies are unfiltered. These results are not a
whole-repository regression run or platform-runtime acceptance.

## Remaining verification and development

- [FTA-RPC-v1](../../designs/food-table-assignment-rpc/README.md) supplies three
  supporting case families and twelve whole cases. Passing methods bind only
  subsets of S01/S02/S03; **W01–W12 remain UNBOUND / NOT_RUN**.
- The existing forty whole [FTA-v1 cases](../../designs/food-table-assignment/cases.md)
  remain NOT_RUN. The primary nullable-service-reference representation gap and
  independent original/wire/native bindings are not repaired by this attachment.
- Controlled result/journal fixtures do not prove native durability, Master
  authorization races, admitted RPC, Room persistence, atomic business/result/
  audit/outbox effects, restart or restore. Required genuine integration stays
  [#59](https://github.com/ukkera/kmp-apps/issues/59), with native composition in
  #55/#56/#57. Missing non-device integration is development work, not deferred
  manual acceptance.
- Official P2pKit `0.8.0-rc11` is unchanged. Upstream
  [#543](https://github.com/p2pKit/P2pKit/issues/543) remains open; application ACK
  does not satisfy the separate terminal transport Receipt ordering requirement.
- Deferred platform execution belongs in #63 and owner acceptance in #61. No
  installation, Apple execution, new APK, owner-ready build or Feature/Epic
  closure is claimed. Delivered APKs remain source `50752833`.

Broader #29 status/occupancy, guest/seat allocation and compatible conserving
split/merge remain unfinished. Central implementation and verification stay held.

## References

- [Public attachment contract](../../contracts/LOCAL-FOOD-TABLE-ASSIGNMENT-RPC.md).
- `core/database`: `LocalMasterFoodTableAssignmentRpcProtocolV1`,
  `AtomicMasterStore`, `RoomClosedRejectedOriginalSources` and
  `RuntimeHistoricalFoodTableAssignmentRejectedSources`.
- `adapters/sales-store`: `LocalFoodTableAssignmentHandler`,
  `LocalFoodTableAssignmentStorageV1` and `LocalFoodTableAssignmentRetainedSourcesV1`.
- `adapters/catalog-store`: `LocalFoodFloorReadHandler`.
- `adapters/local-rpc`: `LocalRpcMasterSessionIngress`, `LocalRpcRemoteDirectoryClient`.
- `adapters/app-gateway`: `LocalFoodTableAssignmentMembership`,
  `LocalFoodTableAssignmentWorkflow` and endpoint gateways.
- `ui/app`: `LocalFoodTableAssignmentUiProfile`, `LocalWorkflowController`,
  `AppNavigator`, shared setup and FOOD/floor screens.
- New tests: `independent/foodtableassignmentrpcv1` in database, UI, sales,
  catalog and gateway. Gateway fixture also reuses the unchanged warehouse
  controlled journal bindings; neither fixture establishes native authority.
