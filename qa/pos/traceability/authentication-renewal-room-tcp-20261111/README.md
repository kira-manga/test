# Same-connection authentication rotation — 12 November 2026

Status: **PASS within the supporting scope below**. At clean source
`6b2dba84`, the new REMP-R05 method passed **1/0/0/0**, `BUILD SUCCESSFUL in
1m 49s`. Nineteen unchanged methods passed in the preceding source run. These
are **20 distinct latest passing outcomes across two source runs**, not one
20-method passing run. Both earlier failures are retained below. The executions
completed on **12 November 2026 UTC**.
[Exact source, commands, XML/log hashes and results](results.json).

This executor wires unchanged independently frozen REMP-R05 observables. It
claims no new independent design or review. [Frozen input and initial source
binding](preexecution-binding.json).

## What actually ran

The actual grouped `JvmLocalMasterService`/Room authentication endpoint and its
**same principal factory** run with the public immutable `LocalRpcIdentityBinding`
and genuine official P2pKit `0.8.0-rc12` physical-session callbacks over strict
`OrganizationLan` TCP. Two disposable JVMs use separate network namespaces.
JVM test reflection reads the existing private factory; there is no replacement
verifier, second authorization store, public runtime seam or native registration/
original-owner capability. A test-only scoped procedure returns only the
freshly authenticated original session ID.

The native-admission-to-SDK association remains explicitly synthetic, as do JCA
keys, initial provisioning and monotonic observations. The real JVM password
verifier and protected Room service issue all tested credentials. The existing
frozen 160,000-ms original work deadline is provisioned for this scenario only;
the controlled server clock advances to its midpoint before refresh. Existing
fixture defaults and all frozen expectations remain unchanged.

The passing method checks:

- Actual issued session ID, access secret and refresh secret all change. Protected
  access/refresh hashes differ, so a changed locator alone cannot satisfy rotation.
- Employee, device, branch, original work-session lineage, start, lifetime and
  160,000-ms deadline stay equal. The historical original issuance metadata and
  hashes remain unchanged in fresh protected reads.
- The original binding serves before rotation and refuses twice after it, both
  before and after fresh successor binding authentication. The SDK must report
  `RpcFailureKind.Unauthorized`; timeout, closure or another error fails the check.
- Successor binding and SDK application-session instances are distinct while the
  genuine SDK **physical-session object is the same and remains connected**.
  Old access and refresh credentials refuse; successor CURRENT succeeds.
- Exactly one active successor and one REFRESHED audit exist. Unrelated B/M
  protected account facts and their current sessions remain intact. Existing
  operation/aggregate/claim/journal/outbox rows remain unchanged.
- Host completion includes the actual grouped service's confirmed close. The
  retained journal contains one `REAL_GROUPED_SERVICE_CLOSED` event. No owned
  authentication veth remained in the parent namespace after execution.

The successful fixture database/journal, XML, report and logs are retained locally.
Their published hashes bind synthetic evidence, not native key custody. Ephemeral
JCA keys stay in the JVM; retained ciphertext is not a reusable native restart
fixture. No database, binary, raw log, private path or machine configuration is
committed or uploaded.

## Preserved failures and corrections

| Source | Actual result | Correction |
| --- | --- | --- |
| `1e1d1507` | JVM test compile failed in 1m 8s; **zero tests ran**. | New SDK authorization callback had an extra parameter. [Executor signature correction](compile-correction-binding.json). |
| `9f8284a9` | **20 methods / 6 suites: 19 passed, 1 failed**, zero errors/skips; `BUILD FAILED in 4m 30s`. | New old-binding refusal executor expected a non-success reply; rc12 throws the specific unauthorized `RpcFailure`. [Exact failure/correction binding](refusal-correction-binding.json). |
| `6b2dba84` | Focused new method **1/0/0/0**; `BUILD SUCCESSFUL in 1m 49s`. | Requires the specific unauthorized failure, unchanged Ready connection and actual server refusal counter. No frozen assertion or production source changed. |

At the failed runtime source, original and successor Room issuance snapshots
were observed, but the Client stopped at the thrown refusal and did not reach
later assertions. The Host timed out waiting for that failed Client, then
confirmed grouped close. The failed XML, logs and synthetic fixture remain
retained. No rollback is inferred from the SDK's `MayHaveExecuted` evidence.
The nineteen earlier passes cover five other TCP methods, two retained-service
reopen methods, one stored-service method, four Client retirement, two observation
race and five administration retirement methods. Their executor/source was not
changed by the refusal correction, so only the affected method was rerun.

## Commands and limits

From `apps/pos`, the final focused run was:

```sh
POS_DISPOSABLE_TCP_NAMESPACE=true ./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.RoomAuthenticationTcpFrozenSlicesTest.rempR05_samePhysicalSuccessorBindingAndRetainedWorkLineage' \
  --console=plain
```

JDK 21 and a disposable Linux executor with namespace/veth capability are
required. Without explicit opt-in this method skips; a skip is not TCP evidence.
The preceding six-suite command and exact per-suite hashes are in `results.json`.

The wire authentication path remains `pos.auth.exchange/v1` plus the test-only
scoped binding procedure. **Production native authentication ingress, native peer
registry, original Host/Client owners, v2 CURRENT reclamation, client durable
credential adoption and outgoing private-response commitment are not qualified.**
Client clock/display-hint variants, populated business/custody preservation,
failed/lost exchanges, clock expiry, process crash/reboot/native storage, installed
apps and owner acceptance remain unverified. The full REMP-R05 and Epic #3 stay
open; this supporting result does not move unfinished code to the device campaign.

No production source, persisted format, schema or native budget changed. Central
remains held; `kira-manga/test` stays PUBLIC. Existing financial/finalization and
renewal unknowns, original identities and the unsplit native 30,000-ms budget
remain unchanged. No Actions, package, installed run or deployment occurred.
