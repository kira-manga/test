# Auth-v1 stored-service supporting integration — 11 November 2026

This successor exposes the existing frozen auth-v1 host slices to ordinary JUnit
and the actual grouped service over an explicit controlled schema-7 fixture.
Frozen cases, wiring v3, all existing slice assertions and their helper methods
remain unchanged. The original sealed executor entry and its schema compatibility
acceptance are not invoked. No schema fingerprint is adopted as an approval.

The fixture now constructs the actual internal `JvmLocalMasterService` over
`buildControlledMasterRoomFixture`, retaining the same security dependencies,
runtime, clocks, workers, request/close limits and process-retirement callback.
Its newly created database is closed if service construction throws. Production
openers, legacy-profile refusal, native owner/history admission and all authority
requirements remain unchanged. No branch grant substitutes for native company
approval of account creation/reactivation.

## Preserved baseline failures

The first baseline ran with the original fixture byte-identical to the base
revision. The JUnit adapter supplied a relative database path, so the public
factory refused it before any slice: **one method, one failure**. The adapter was
corrected to create an absolute normalized private-fixture path.

The second baseline retained the original fixture with that path correction.
The Gradle worker then exited **75** through the unchanged retirement callback;
its complete diagnostic records `UNEXPECTED_SERVICE_FAILURE` at
`BEFORE_SERVICE_OPEN`. Source inspection identifies the legacy-profile guard
in the public opener, but the thrown exception was not captured before exit.
The unfinished method appears skipped in XML; this is a **failed execution**,
not an accepted skip. Both baselines visited **zero** partial slices.

[First binding](preexecution-binding-baseline.json) ·
[Absolute-path baseline](preexecution-binding-baseline-absolute.json) ·
[Candidate binding](preexecution-binding-candidate.json) ·
[Results and XML/observation hashes](results.json).
Failed reports, observations and private fixture data are retained locally.

## Execution

The focused candidate completed successfully in **2m 6s**: **one JUnit method,
zero failures/errors/skips**, with all **39 declared partial slices** visited
and reporting `PASS_SLICE`. Each remains `PARTIAL`, never full frozen
case/assertion qualification. Relevant source/frozen hashes matched the declared
binding throughout execution.

The subsequent full `:core:database:jvmTest` regression passed in **2m 33s**:
**1,076 methods / 99 suites, 1,074 passed, zero failures/errors, two explicit
TCP namespace skips**. The new method visited all 39 partial slices again.
The two skips are the existing `Dra09TcpNamespaceSupportingTest` methods; no new
TCP execution is claimed. All declared sources remained unchanged during both
candidate executions. These counts are separate from the earlier database/TCP
records and apply to this candidate source only.

Tested source is base `722a2e6fd477ed5e49f3e7b96f190aa60ef5e886` plus the exact
three test-file changes declared in the candidate binding. Execution used a
Linux/POSIX JVM host; no Windows/macOS/Apple/Android execution is inferred.
The full regression command is `./gradlew :core:database:jvmTest --console=plain`.
This was execution of existing expectations by the implementer, not a new
independent design or review.

From `apps/pos`, using the project JDK 21 toolchain:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.AuthV1StoredServiceFrozenSlicesTest' \
  --console=plain
```

The unchanged orchestration covers authentication boundaries, logout, sign-in
concurrency/device moves, refresh rotation, credential reset, account disable,
device revocation and protected persisted readback after genuine service close.
The latter is fresh database access, **not a process restart**. The baseline's
original assertion method suffix and all flow/helper files are bound by hash.

Provisioning, JCA STORAGE/PEPPER keys, peers and clocks remain synthetic. The
controlled fixture is auth-only: no native owner/history/custody, actual RPC,
financial/private-stream fixture, crash/restart, native schema compatibility,
full frozen-case, platform or owner acceptance is established. Delegated employee
creation/reactivation, role defaults and genuine company policy approval remain
unfinished production scope. The original unsplit **30,000-ms** native budget,
protected financial originals and unknown outcomes are unchanged.
