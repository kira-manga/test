# Shared employee-policy orchestration — 1 November 2026

Owning work: #13/#51, Android composition #55, shared architecture #39/#40.

## Integrated change and review

The source change accompanying this record, based on
[306bf04](https://github.com/ukkera/kmp-apps/commit/306bf0480d097ac92a77a27d46d8a4edcf9e42fb),
moves existing policy approval-result binding, original approval/late-receipt
recovery, exact original activation/known-no-effect handling and original lookup
from Android into the existing `commonMain` `RoomSelfOwnedEmployeePolicyActivations`.
Composition injects its own sole endpoint and binds the exact bridge before use.

Source review accepted the extraction without required corrections. Complete
definition/approval/dispatch identity checks, native APPROVED-only dispatch,
endpoint-worker cleanup before native no-effect proof and current native-owner
checks at their previous suspension boundaries remain unchanged. Android retains
real custody acquisition, service lifecycle/job/slot and secret disposal.
No schema, wire format, permissions, security guard or frozen expectation changed.

This removes misplaced workflow duplication; it does not implement delegated
policy UI or new Apple native custody/service adapters.

## Actual automated result

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.employeepolicyfocusedv1.*' \
  :core:database:compileAndroidMain --offline --console=plain
```

The coordinated run succeeded. Production JVM and Android database compilation
executed. Three actual JUnit reports recorded **18 methods, zero failures/errors/
skips**: six codec/value, nine historical-grant and three pure session-reducer
methods. These unchanged independent regressions were executed on the four-file
production extraction committed with this record; no later production edit was
made before integration. Normal logs and matching JUnit results are retained.

The [existing focused mapping](../employee-policy-focused-20261101/README.md)
still applies: these tests do **not** execute the extracted native asynchronous
approval/activation protocol, current Master authorization, SQLite commits,
admitted RPC or restart. No fresh full application/APK or Apple build was run.

The seven focused whole cases/21 layer slots and six restart cases remain NOT_RUN;
production bindings remain UNBOUND. The earlier49 authorization-fixture failures
at original native startup were not rerun or resolved. Actual activation, changed
session caps/current grants, revocation/commit races, original outcomes and native
restart/restore remain required. Official P2pKit #531 remains OPEN.

**Development remains incomplete; no Feature/Epic closure or owner-ready claim.**
Owner acceptance is separate in #61; central implementation and verification held.
