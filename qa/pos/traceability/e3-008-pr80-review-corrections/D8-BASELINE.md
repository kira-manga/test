# E3-008 bounded integration decision: existing database D8 failures

The lead accepts the independently reviewed shared identity DATA/preparation source at
`790366d7e74d55636f7195d70c00e4222f5ad0a6`. This is a scoped exception for integrating
this slice while the unrelated database D8 retirement baseline remains red. It grants no
database, whole E3-008, native, owner or product completion.

E3-008's required checks are independently frozen identity/legacy vectors,
changed-field/type/domain rejection, security JVM tests and affected compilation. These
pass: 398 security tests, 26 focused tests included in that count, 1,187 additional gateway
tests, and affected Android/UI/local-master-host compilation. The only database change
separates child-probe stdout from JVM stderr in `AtomicMasterReadRefusalTest`; all nine
methods pass. There is no database production change.

## Actual failed suite and lost coverage

`:core:database:jvmTest` **fails** at both accepted base `7073fa14` and corrected source.
The head has 1,025 tests: 564 pass and 461 fail, with zero errors/skips. The base has the
same 461 D8 failing test identities, plus two environment-induced child-output failures
corrected by this PR. All 461 fail on the intentional `LegacyMasterRoomProfile` D8 guard,
before reaching their database assertions. Matching baseline failures do not establish
those assertions or database safety. Exact test identities were compared in base/head XML;
the affected classes and counts are listed below.

This exception permits only the reviewed identity slice to integrate. The 461 blocked
assertions remain unfinished database verification in their owning scope. They must not
be counted as passes, skipped, weakened, moved into device testing, or used to close that
scope. D8 migration/retirement changes require their own implementation and verification.

| Database class (package `com.ukkera.pos.database`) | D8 failures |
| --- | ---: |
| `AtomicMasterStoreTest` | 13 |
| `CashStoreIntegrationTest` | 15 |
| `CheckoutAdmissionDeadlineIntegrationTest` | 6 |
| `CheckoutAtomicityIntegrationTest` | 26 |
| `CheckoutPreflightIntegrationTest` | 22 |
| `CheckoutProducerIntegrationTest` | 19 |
| `CheckoutStoreIntegrationTest` | 23 |
| `CheckoutTranslationTest` | 3 |
| `CurrentPointKernelIntegrationTest` | 3 |
| `CurrentPointReadTest` | 30 |
| `DurableRoomProfileTest` | 9 |
| `InventoryReceiptStoreIntegrationTest` | 23 |
| `InventoryRetailStoreIntegrationTest` | 23 |
| `LocalAccessIssuanceMigrationTest` | 1 |
| `MasterReplacementGuardsTest` | 16 |
| `MasterReplacementMigrationTest` | 11 |
| `MasterReplacementRegressionTest` | 4 |
| `ProtectedLocalMigrationTest` | 2 |
| `RetainedCommandReadTest` | 14 |
| `RoomCurrentLocalAuthorizationAtomicityTest` | 12 |
| `RoomCurrentLocalAuthorizationLifetimeTest` | 20 |
| `RoomCurrentLocalAuthorizationTest` | 17 |
| `RoomLocalAccessConcurrencyTest` | 9 |
| `RoomLocalAccessIssuanceStoreTest` | 18 |
| `RoomLocalAccessLifetimeTest` | 10 |
| `RoomLocalAccessPrincipalVerifierTest` | 21 |
| `RoomLocalSecurityStoreTest` | 31 |
| `RoomPersistentThrottleStoreTest` | 32 |
| `StoreBoundaryRegressionTest` | 3 |
| `StoreCommitFailureTest` | 4 |
| `StoreProcessRecoveryTest` | 3 |
| `StoreRecoveryAdversarialTest` | 10 |
| `StoreRecoveryHoldBarrierTest` | 7 |
| `StoreWireOracleTest` | 1 |
| **Total: 34 classes** | **461** |

## Evidence and remaining gates

The fresh whole-source review accepted the bounded source/test corrections. Final-source
security/gateway evidence uses ordinary revision, timestamp and clean-worktree records;
the database head run is post-commit. No mandatory per-source hash requirement is added.
The documentation delta requires independent review before integration.

P1 remains pending and iOS identity-bearing acceptance refuses. Native observations,
key custody, installed lifecycle, signature/trust verification and device/owner acceptance
remain unverified in their separate work. No whole-card closure is claimed here.
