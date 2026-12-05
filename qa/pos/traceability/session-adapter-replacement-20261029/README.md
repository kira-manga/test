# Shared session adapter replacement — 29 October 2026

**#50 / #14 / #3: bounded implementation and source review complete; four
client/journal assertion slices passed. Full session/RPC development remains open.**

After a known successful refresh, the shared gateway durably retains rotated
credentials, obtains protected `Current` on the same live connection, and publishes
fresh workflow, administration, catalog and physical adapters. Cached adapters
cannot acquire successor credentials. Old physical epochs retire before refresh;
late administration cleanup is bound to its original attachment. Concurrent
explicit refreshes for one attachment coalesce, and results retain their checked
attachment rather than sampling a newer identity at delivery.

Separate source review found no blocking defect in this **same-connection,
same-policy** increment. Persisted credential/intent formats, RPC contracts,
master-side authorization and original business-operation identities are unchanged.
Native reconnection/confirmed close and permission-policy continuity are not
implemented by this increment.

## Actual verification

The coordinated local-only task graph selected:

```sh
cd apps/pos
./gradlew :adapters:app-gateway:jvmTest --rerun \
  --tests com.ukkera.pos.app.gateway.independent.sessionpresentationv1.SessionGatewayFrozenSlicesTest \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin --offline
```

- Gateway JVM test task executed: **4 tests, 0 failures, 0 errors, 0 skips**.
- Android localTesting compilation executed successfully.
- Desktop compilation task was **UP-TO-DATE**, not a new Desktop runtime run.
- Source fingerprints matched before/after execution. The report selector initially
  expected undecorated method names; exact Kotlin `[jvm]` report names were reconciled
  against the preserved XML without changing tests or rerunning Gradle.

| Frozen assertion selection | Observed slice |
|---|---|
| LSP-005-A01 | Old adapter starts no protected/Current call; a new adapter initiates one explicit quantity read using the current sample context. |
| LSP-003-A03 / V02 | Concurrent unrecoverable refresh requests do not cause automatic retry, sign-in or protected business calls. |
| LSP-004-A03 / V02 | Lost-refresh-reply fallback before explicit login starts no automatic retry, sign-in or protected business work. |
| LSP-009-A01/A02 | Client close defeats held refresh success; retained adapters cannot restore an interactive attachment or start protected calls. |

The unchanged [session freeze](../../freezes/local-session-presentation-v1/README.md)
provides the expectations. Each slice uses the production gateway and real encrypted
POSIX credential/intent journals, closed and reopened through production readers.
Transport replies and token locators are **controlled samples**, not admitted RPC
or authoritative master fixtures. Protected reads deliberately receive a refusal;
no successful business projection is fabricated.

The original physical-payment fixture is absent: its tuple, money/stock effects
and preservation remain **NOT_RUN**. Reopening an empty intent journal does not
establish pending-payment recovery. All **33 complete cases / 70 variants remain
NOT_RUN**; these four slices do not pass complete cases, UI frames, master revocation
races, native expiry/reconnect, owner/device acceptance or the full #50 scope.

[Reviewed source, selected tests and results](EVIDENCE.json).
