# Physical catalogue successor focused host evidence

Frozen: `qa/pos/freezes/physical-catalogue-successor-v1/FREEZE.md`.

Source under test: `2f51aa9f` (dependency fix on `559004ad`), merged into this
worktree without production edits.

## Focused gated run

```sh
vps-build run --profile normal --label pos-physical-catalogue-successor-v1 -- \
  ./gradlew :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.physicalcataloguesuccessorv1.PhysicalCatalogueSuccessorV1Test' \
  --console=plain
```

Working directory: `apps/pos`; gate job `2024efeaa900`.

Result: `:adapters:sales-store:compileTestKotlinJvm` failed before any test
execution. The compiler reported unresolved test-harness imports
`LocalPhysicalSpoolFile` / `LocalPhysicalSpoolLease`; the actual production
names are `PhysicalSpoolFile` / `PhysicalSpoolLease` (cascading mismatches at
the controlled port). No production source or frozen expectation changed.

The harness references were corrected after the failure. Per the one focused
run / no repeated-build instruction, the corrected test was **not rerun**.
Executed test count: 0 of 7. All seven PCAT cases are therefore **NOT_RUN**.

## Unexecuted boundaries

- Corrected JVM host test execution and its test-results XML.
- Android/iOS/Apple native execution, `withJournalDirectory` generation
  preservation, device/peripheral, RPC/SQL/financial application, migration,
  owner acceptance and whole-Epic3 verification.

## Root integration follow-up — 9 November 2026

The corrected harness was integrated unchanged and executed at `9f2e2dad`:

```text
:adapters:sales-store:jvmTest
  --tests 'com.ukkera.pos.sales.store.physicalcataloguesuccessorv1.PhysicalCatalogueSuccessorV1Test'
```

**8 methods passed; 0 failures, 0 errors, 0 skips.** These comprise the seven
frozen PCAT cases and the separate JVM POSIX generation-zero naming/reopen check.
The initial fixture compilation failure above remains preserved; the root result
supersedes only the earlier NOT_RUN count. The same affected batch passed JVM
local-RPC, Android app/runtime-harness and iOS local-RPC compilation, plus nine
existing report workflow regressions. Controlled native ports remain controlled;
no Android generation-preservation, device, financial or owner acceptance result
is claimed.
