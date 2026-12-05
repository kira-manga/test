# Historical migration and current-kernel fixtures — 9 November 2026

The source changes are **test-only harness corrections**, following the prior
independent adjudication that retired legacy openers must not construct the
owned schema and that supported historical migration targets must remain real.
Production `requireLegacyMasterRoomProfile`, schema 7, original-history admission
and all production migration registrations remain unchanged.

## Fixture wiring

- `f7b685c5` separates a genuine supported 1→2 migration from a fresh, separately
  created schema-7 controlled kernel fixture. The exact synthetic v1 records are
  seeded through the production DAOs into that controlled fixture and compared
  cell-for-cell with the migrated record snapshot. This is test seeding, not
  legacy adoption or a production history import.
- `0d732c4e` retains the original **version 4 / five protected tables** assertion
  on a genuine 1→2→4 historical file. The same empty protected-row/guard assertions
  also run against the fresh controlled current fixture. No expected schema value
  was changed to follow production.
- The former `publicFactoryDefaultsNeverAdmitNewWorkOrNegativeExistence` method
  is explicitly renamed `unavailableControlledAdaptersNeverAdmitNewWorkOrNegativeExistence`.
  It uses a test-only opener with the same unavailable authorization/runtime
  adapters, preserving its exact reason table, no-command-row, no-counter and
  prepare-count assertions. It no longer claims to exercise the retired public
  factory or its argument defaults. The production factory remains refused before
  opening an owned writer.

The existing replay result, actor/operation identity, prepare count, row count,
no-effect, append, old-result replay and protected-schema assertions are retained.
One additional snapshot equality check makes the synthetic transfer explicit.
These controlled fixtures do not supply native custody, original ownership,
current production authority, enrollment or installed startup evidence.

## Actual focused results

At source `1ccf7955` (fixture changes `f7b685c5` / `0d732c4e`):

```sh
cd apps/pos
./gradlew :core:database:jvmTest \
  --tests com.ukkera.pos.database.ProtectedLocalMigrationTest \
  --tests com.ukkera.pos.database.StoreRecoveryAdversarialTest
```

**20 methods, zero failures/errors/skips**, ten in each class;
`BUILD SUCCESSFUL in 1m 48s`. JDK 21, bundled SQLite and real Room file-backed
transactions were used. Result XML and command output are retained locally.

The first fixture-correction run at `f7b685c5` executed **20 methods / one failure**:
it reached the previously masked version-4 assertion on schema 7. That failed
result is preserved; moving the unchanged historical oracle to the real v4 target
is the subsequent correction, not a retroactive pass. The earlier full database
1,061-method / two-failure checkpoint remains separate historical evidence.

The final full database/security campaign has its own current-source counts in
[the aggregate record](../epic3-native-qualification-20261109/README.md).

## Final comprehensive execution

At `1ccf7955`, the subsequent combined full run executed:

```sh
cd apps/pos
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest
```

**Database: 1,061 tests, 95 suites, zero failures/errors/skips. Security: 433
methods, 43 suites, zero failures/errors and 10 explicit Windows-native skips
on Linux (423 passed).** The genuine two-process/network-namespace TCP fixture
also passed in this full run. `BUILD SUCCESSFUL in 2m 15s`.
[Every result XML hash and per-suite count](final-suite-results.json) is retained;
result XML/reports and meaningful command output are preserved locally. No
superseded failed run is relabelled as passing. The final Windows at-rest probe
wiring correction is test-only and receives its own hosted native run.
