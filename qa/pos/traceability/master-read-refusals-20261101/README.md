# Protected Master read refusal regressions

Implementation context: #52/#51; required production integration: #59. Deferred
device execution stays #63, owner acceptance #61, central work held.

The [frozen expectations](../../freezes/master-read-refusal-v1/cases.md) are unchanged.
Two new test sources exercise the real AtomicMasterStore and file-backed Room/SQLite
with explicitly synthetic identity, authority, history and transaction fault controls.
No production schema guard, native custody requirement or existing test was relaxed.
Source review found no defect in the bounded harness.

```sh
./gradlew :core:database:jvmTest --tests 'com.ukkera.pos.database.AtomicMasterReadRefusalTest'
```

**Executed: BUILD SUCCESSFUL; nine JVM methods passed, zero failures, errors or
skips.** They cover identity/action precedence, typed prepare/projection refusals,
exact twelve-table rollback conservation, same-store valid read/command afterward,
genuine corrupt aggregate reads, generic failure text, enclosing transactions,
and injected rollback/outer-loan-return failures. Failure probes observe actual
Room rollback/recycle cuts before terminating their disposable process. Process
teardown is not normal loan return or physical power-loss durability.

Coverage is bounded: the physical-admission uncertainty latch is observed, but
subsequent genuine native admission and broader generic-access fencing after
uncertainty are not established. An action-denied projection check does not prove
that no preparation occurred. These partial assertions do not pass whole RBR/DI2
cases, actual native ownership/history/current-schema setup, positive documentary
Master behavior, RPC, restart or owner acceptance. Those obligations remain open.
