# Stored authentication to client-root retirement — 11 November 2026

The new JVM harness connects the actual grouped `JvmLocalMasterService`, Room
security state, password verification and token issuance to the public
`LocalEndpointBranchGateway` and real encrypted client credential/intent journals.
It supplies no fabricated `Current` response, bearer verifier or application
principal. The only new dependency is under `core/database` **jvmTest**; production
modules and independent frozen expectations are unchanged.

The scope is the existing auth/client-boundary observables from frozen
[STC-S01/S04/S09/S10](../../freezes/session-terminal-cleanup-v1/cases.md) and
[QA-AUTH-E005](../../freezes/auth-v1/cases.json). The exact pre-execution assignments
are in [v1](preexecution-binding.json) and [v2](preexecution-binding-v2.json).
The device-move method's v2 name states its QA-AUTH-E005/STC-S10 assignment; it
does not qualify the full STC-S03 account-switch/private-presentation fixture.

## What is exercised

Each method starts a separately provisioned disposable SQLite service and actual
client root. The frozen master-cashier variant supplies the original device and
account; generated credentials and session references are captured from the real
issuance. An independently authenticated second account remains current.

- After actual Master logout, old access and refresh credentials refuse and a
  fresh call through the old client root reports session ended before any
  protected business call. The grouped service and second account remain active.
- After an actual committed refresh, the successor is current, original tokens
  refuse, and the old client root cannot adopt the successor. The v2 schedule
  advances the controlled monotonic observation to half the frozen original
  access lifetime before refresh; the original work deadline stays unchanged.
- An explicit move to the other admitted fixture device produces a current
  same-account successor while the original device/root remains denied.
- Concurrent stale callers after logout cannot restore the old root or end the
  independent user. Selected operation/aggregate/claim/journal/outbox tables are
  compared with their pre-action rows; no business command is submitted.

The first focused invocation passed four methods with a fixed clock. That
preserved result does **not** distinguish a retained work deadline from resetting
it at the same elapsed instant. The v2 schedule was declared before successor
execution to make that check meaningful. Neither expected deadline nor frozen
case changed. See the execution result for the final measured outcome.

## Execution

The full `:core:database:jvmTest` run on **11 November 2026** completed successfully
in **3m20s**: **1,073 methods / 97 suites**, **1,071 passed, zero failures/errors,
two skipped**. The skips are the two existing DR-A09 namespace methods, whose
explicit disposable-executor guard was not enabled in the full run. The four new
v2 stored-authentication supporting methods all passed, with no skips.

A separate existing regression selection then enabled
`POS_DISPOSABLE_TCP_NAMESPACE=true` and passed **10 methods / two suites**, zero
failures/errors/skips, in **40s**: two genuine official SDK TCP namespace methods
and eight official SDK memory-transport methods. This checks the changed JVM
test classpath. It does not connect the stored-authentication fixture to TCP or
qualify native custody/enrollment. The full run's two skips remain recorded.

The predecessor focused fixed-clock selection passed **four methods**, zero
failures/errors/skips, in **2m13s**; its schedule limitation is retained above.
The successor ran the same expected work deadline after advancing elapsed time.
These executions are separate and are not an additive method total.

Tested source is `3404c90114bbd85bd6150e4bbc2d9dd5ecc02a48` plus the exact new
harness and JVM-test-only dependency bound in [results.json](results.json).
Harness and frozen-source hashes matched the declared v2 binding, and relevant
source files did not change during either successor execution. No production or
frozen expectation file changed. The result manifest retains every suite XML
hash and exact skip name. Raw execution reports remain local.

From `apps/pos`, using the project JDK 21 toolchain:

```sh
./gradlew :core:database:jvmTest --console=plain

POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.dra09officialrpc.Dra09TcpNamespaceSupportingTest' \
  --tests 'com.ukkera.pos.database.independent.dra09officialrpc.Dra09OfficialRpcBridgeSupportingTest' \
  --console=plain
```

The enabled namespace selection requires a disposable Linux executor with the
existing `unshare`, `ip` and `nsenter` capabilities. Native/device cases were not
run. The unchanged Android candidate was not rebuilt for test-only changes.

## Boundary and remaining work

This uses the existing explicitly controlled schema-7 test builder. The retired
legacy production opener remains refused. Initial provisioning authority, JCA
STORAGE/PEPPER keys, authenticated-peer descriptors and monotonic observations
are explicit synthetic test inputs. No native owner, installed-service identity,
OS key custody, original-history admission or business writer is established.
The business runtime stays unqualified and the handler registry is empty.

The real encrypted intent journal is empty in this selection. It does not
qualify preservation or recovery of a financial instruction, physical observation,
prepared request or committed result. The separate
[prepared ordinary-request record](../retained-prepared-original-20261111/README.md)
retains its own controlled-reply scope; the two selections are not one combined
financial/native qualification. No private subscriptions/media/report workspace,
transport notification, RPC, crash/restart, native failure, complete frozen case,
platform or owner acceptance is claimed. Native provider contracts, cross-platform
Master/Client composition, financial capacity and unresolved finalization remain
open. No financial original is redispatched and the shared 30,000-ms budget is
unchanged. Central implementation and verification stay held.
