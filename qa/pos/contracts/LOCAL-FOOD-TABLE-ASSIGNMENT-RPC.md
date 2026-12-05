# Protected table-assignment RPC attachment

This attachment connects the existing [DINE_IN assignment contract](LOCAL-FOOD-TABLE-ASSIGNMENT.md)
to the actual local Master. It does not change that contract's business rules or
the original FOOD, assignment, directory or saved-intent formats.

## Fixed scope

The explicit `FOOD_TABLE_ASSIGNMENTS` attachment has fixed version-1 procedures
`pos.food-table-assignment.read`, `pos.food-table-assignment.execute` and
`pos.food-table-assignment.lookup`. The profile is selected by the retained
connection and procedure, never supplied as an employee grant in request data.

- Read the authenticated employee's own checks, an exact own check, its protected
  table binding, and the existing protected floor/table directory.
- Explicitly assign or move the selected eligible check using the existing
  assignment command and exact observed order/binding/floor/table revisions.
- Stage, review, submit and recover that exact original assignment through the
  durable client journal. Validate its typed original result before durable
  remembrance and application acknowledgement.
- Allow no Draft/Add, service-label edit, kitchen operation, payment, handoff,
  floor administration, occupancy/seat allocation or split/merge in this profile.
  Reading a check or directory never performs an assignment.

## Authoritative enforcement and recovery

The Master independently validates the current employee/session/device/policy,
owner constraints and separate check/directory permissions. A broader cached
client permission cannot widen this fixed profile or disclose another owner's
check. Malformed bodies and other command/read keys are refused before business
evaluation. Actual destination and original-history proofs remain mandatory.

Assignment affects only the typed binding and required durable closure. It never
rewrites the order, service reference, seat notes, stock, preparation or money.
Lookup is read-only and must qualify the original command and current disclosure
authority; missing native sources remain unavailable, not a fabricated success
or known absence. Lost replies retain the original operation and request. Lock,
logout or revoked access clears private presentation without deleting unresolved
durable intent or redispatching business work.

The application acknowledgement is distinct from the SDK transport Receipt.
[P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543) remains a separate upstream
dependency; this attachment cannot bypass its required ordering.

## Compatibility and verification

Existing profiles and version-1 signed/persisted bytes remain unchanged. This
attachment does not add a nullable legacy service reference or manufacture one
to execute a fixture that the existing order format cannot represent.

Independent automated checks must exercise fixed-profile selection, exact
revision expectations, current authorization, conservation, typed-result
validation and original recovery. Whole FTA-v1 native/persistence/RPC cases still
require their genuine independent bindings in #59. Installed/emulator/device
execution is tracked separately in #63 and owner acceptance in #61. Source,
compilation or controlled-port checks do not establish those whole-case results.
