# Employee-creation original coordinator — 12 November 2026

**Internal component implemented; required regression selection FAILED.** Public
employee creation remains unavailable. The new method is absent from the public
administration interface and gateways; the scanner's unconditional creation-family
hold remains. No accepting provider, persisted/wire format, schema, dependency,
financial redispatch or additional native deadline was introduced.

## Source boundary

At `979fa62a`, the internal administration coordinator connects protected preflight,
optional password hashing outside Room, final-writer reauthorization, the existing
closed creation frame and actual native settlement. It requires the operational
native owner, exact original branch/creator, interactive principal and physical
peer. A protected prior event produces explicitly lookup-only Existing DATA: a
newly supplied unused password is neither compared nor represented as installed.
The final writer rechecks the prior-event race before staging new inserts. The
owned password copy is cleared on every terminal path; caller-owned input remains
with its caller. Refused/prior read outcomes retain zero-write finalizers and
post-return currentness checks.

A fresh receipt is withheld until actual outer Room/native return. The native
frame requires actual COMMITTED settlement, exact lifetime/allocation, no pending
child, the prepared next child, unchanged genesis/command/role/recovery commitments,
and matching protected-final child, allocation, prepared intent digest and complete
captured access declaration. The intent digest is retained only after actual
native preparation returns. The comparison adds no native IO. Existing failure
handling retains actual returned settlement and denies DATA use; it does not infer
rollback or permit redispatch. Public original lookup shares the exact immutable
event helper without changing NotObserved semantics. Receipt/lookup DATA grants no
native, employee or history authority.

[Four changed source files, Git blobs and SHA-256 hashes](source-files.json).
These source observations are implementation descriptions, not independent review
or focused execution of the new path.

## Actual verification

At clean **`979fa62a`**, the unchanged selection reached **2,328 methods**:
**2,303 passed, one failure, zero errors and 24 native platform skips**.
`BUILD FAILED in 11m 29s`. Per-module execution and reuse:

| Module | Passed | Failures | Errors | Skips | Task |
|---|---:|---:|---:|---:|---|
| `core/security` | 423 | 0 | 0 | 24 | reused UP-TO-DATE |
| `core/database` | 1095 | 1 | 0 | 0 | executed |
| `adapters/local-rpc` | 208 | 0 | 0 | 0 | executed |
| `ui/app` | 577 | 0 | 0 | 0 | reused UP-TO-DATE |
| `adapters/app-gateway` | — | — | — | — | NOT_RUN after database failure |

All 15 actual TCP methods ran: **14 passed, one failed**, no TCP skips.
Android and both iOS database Kotlin compilation tasks completed without errors;
that does not make the aggregate build successful. The failed endpoint fixtures,
subprocess logs, XML and task log remain privately retained. No test, frozen
expectation or assertion was changed, and no passing retry of the failed method
was attempted. [Exact outcomes, task reuse and XML hashes](results.json).

```text
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:security:jvmTest :core:database:jvmTest \
  :adapters:local-rpc:jvmTest :adapters:app-gateway:jvmTest :ui:app:jvmTest \
  :core:database:compileAndroidMain :core:database:compileKotlinIosArm64 \
  :core:database:compileKotlinIosSimulatorArm64
```

A separate request to execute the unchanged, unreached gateway suite was never
admitted by the shared resource gate. It was cancelled while queued, below the
disk free-space floor. No Gradle/native build started or was interrupted. Gateway
verification at this source therefore remains **NOT_RUN**; no older result is
attributed to this source.

## Preserved DR-A09 TCP failure

`Dra09TcpNamespaceSupportingTest.dra0903WithoutConsumerOverTwoGenuineTcpEndpoints`
fails because its Host subprocess asserts an unchanged `retainedPayloadBytes`
value after the frozen 1,500-ms interval. Expected **359,583**, observed **250,033**;
the Host exits 1 and the parent consequently fails its expected-zero exit check.
The controlled client returned; no durable consumer/marker was installed. This is
an actual failed required test, not a passing body-retention or SDK qualification.

The pinned official SDK source at `v0.8.0-rc12` shows that `RpcHost.create` shares
one `PayloadBudget` between `P2pSessionProfile` and `RpcHostEngine`.
`publishLocked` exports that whole budget as `retainedPayloadBytes`.
`SessionRpcLink` uses it for temporary incoming/decode and outgoing send allowances;
completion publishes before all transport work necessarily finishes, and later
sweeps republish it. The counter is therefore not exclusive retained-result bytes.
[Official source revision, file hashes and bounded observations](sdk-source-observations.json).

**Inference, not adjudicated cause:** temporary allocations can contribute to a
counter decrease without a Receipt. The exact origin of this delta and actual
body retention at the failed endpoint remain unproven. No POS/SDK production
defect is established from the count alone. The frozen assertion remains intact;
no extra wait, weakened equality, dependency replacement or rerun-for-pass was
introduced. Investigation and any independently supported harness/oracle decision
remain outstanding. Earlier source-specific passes remain historical evidence.

## Remaining work and readiness

The new coordinator and exact native-settlement refusal branches are **NOT_RUN**;
independent source review is not claimed. Complete creation history closure,
original journal/service dispatch, cancel/restart, client RPC/journal/UI and native
cold-reopen qualification remain unfinished. The creation-family hold cannot be
removed on this evidence. Existing required regression failure and unexecuted
gateway verification remain open; no Development Complete or Epic closure claim
is made.

[Owner packages](../owner-test-packages-20261112/README.md) retain application tree
`a00d8303`; this coordinator is not included. The package workflow remains active,
all four download artifacts were reconfirmed unexpired through 26 November 2026,
and the auxiliary repository remains PUBLIC. Desktop native setup/Master/Client
and complete POS operation remain unfinished. No Actions dispatch, visibility
change, package refresh or financial redispatch occurred in this increment.
Central implementation remains held. Prior financial/renewal unknowns and the
unsplit 30,000-ms native budget remain unchanged.
