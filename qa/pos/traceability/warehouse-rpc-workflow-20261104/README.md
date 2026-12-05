# Warehouse directory RPC workflow — 4 November 2026

Owners: #19, #49/#50 under #4/#16. Source: the commit containing this record,
based on `3b2f6102316163a59cc87472f6b9e22d2bee85fd`.

## Integrated source scope

The shared setup/session/workflow now has an explicit warehouse directory selection:
browse/detail, create/rename, immutable original submission, actual result recovery
and acknowledgement. Android composes it with the retained original Client, real
protected device credentials and separately selected authenticated actor intents.
The same shared implementation is available for native Desktop/Apple composition;
this does not implement their missing adapters.

One profile-fixed directory Client and bridge serve supplier or warehouse work on
the actual retained original RPC owner. Warehouse routes are additive
`pos.warehouse.read/1`, `.execute/1`, `.lookup/1`, sharing existing typed carriers,
limits and NeverReinvoke behavior. Existing supplier procedures/defaults remain
compatible; no independent SDK facade or POS library fork was introduced.

The registered route fixes the profile. Current Master employee/session/device/
policy/resource checks and original-owner recovery remain authoritative. Shared
configuration keys do not admit another profile. Warehouse queries avoid unrelated
SKU catalog-cursor reads and disclosure. Pages, typed details, revisions, saved
requests and actual results are validated before presentation or acknowledgement.
Disabling a warehouse preserves the actual noncommitted
`warehouse.controlled_retirement_required` result; full controlled retirement,
stock reservations/counts/transfers and related inventory workflows are not this
bounded directory scope.

## Review and automated verification

Production source review accepted the configuration/profile, protocol/factory,
shared application and original-Client/ingress/native-composition boundaries.
A review correction binds warehouse-only staging to the displayed ID and storage
CAS (`displayed domain revision + 1`), rejecting changed/null/overflowing input
without refreshing a stale original. That correction was separately reviewed.

The initial production compilation stopped with JVM garbage-collector thrashing;
the next attempt found a cross-module nullable-reference smart-cast error. Capturing
an immutable local fixed that error, and affected shared JVM/Android plus
Android/Desktop application Kotlin compilation passed before the final CAS change.
After the final CAS and diagnostic changes, affected security/gateway Android
and Android localTesting application Kotlin compilation passed. Desktop Kotlin
compilation also passed; the final coordinated command completed successfully.
These compile results do not establish installed or native workflow behavior.

The first focused gateway run executed 155 methods: 130 selected regressions passed;
19 of 25 new supporting methods passed and six failed before intended assertions.
Five failures used numeric JSON for a Revision that requires a decimal string;
one constructed an invalid workflow query before the gateway boundary. Only
representation/construction was corrected; frozen inputs/expectations and production
DTO guards remain unchanged. Source review also required a valid revision control,
retry-before-explicit-lookup and actual pre-resolution ACK/pending probes. The
corrected focused rerun passed all **25 supporting methods**, zero failures/errors/
skips. Original failures remain retained; no old result was rewritten as successful.

Across compatible selections, **428 distinct JVM methods passed**:

| Scope | Methods | Outcome |
| --- | ---: | --- |
| New warehouse supporting methods | 25 | PASS |
| Selected supplier/authentication/session/LAN gateway regressions | 130 | PASS in the initial run; production inputs unchanged |
| Complete current local-rpc JVM suite | 184 | PASS |
| Selected supplier wire/resource, session revocation and security-codec database regressions | 89 | PASS |

This is 25 new bounded methods plus 403 regressions, not one whole-business suite.
The 20 known lifetime-fixture failures were not rerun or resolved by these selections.
The new methods use controlled workflow/journal/row ports and synthetic authorization
snapshots; actual shared codecs, configuration handlers and policy evaluation run,
but no warehouse Master transaction, native custody or admitted RPC is qualified.

Executed selections, from the POS Gradle root:

```sh
./gradlew :adapters:app-gateway:jvmTest --tests '*warehouserpcworkflowv1.*' \
  --tests '*supplierrpcworkflow.*' --tests '*applicationauthenticationattachment.*' \
  --tests '*applicationlanattachment.*' --tests '*sessionpresentationv1.*' \
  --tests '*sessionzeroaccessv2.*' --tests '*sessionterminalv1.*' --tests '*sessionnoaccessv1.*'
./gradlew :adapters:local-rpc:jvmTest :core:database:jvmTest \
  --tests '*supplierworkflow.*' --tests '*rpcsessionrevocation.*' \
  --tests '*ProtectedLocalSecurityCodecTest'
./gradlew :adapters:app-gateway:jvmTest --tests '*warehouserpcworkflowv1.*' \
  :core:security:compileAndroidMain :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
```

[Supporting source](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/warehouserpcworkflowv1/) ·
[Public scope](../../contracts/local-warehouse-rpc-workflow.md) ·
[Frozen 22-case design](../../designs/warehouse-rpc-workflow/README.md).
Frozen NOT RUN ledgers remain unchanged. New coverage is partial SUPPORT for
WH-RPC-001–010/014/015/017–020. WH-RPC-011–013/016/021/022 remain unwired here.
The UI uses 25-row pages; frozen 50 + 3 and singleton traversals exercise typed
configuration boundaries, not a full UI/native/RPC qualification run. Exact outer
wire-size limits, held loans/census schedules, guard ledgers and whole cases are
not promoted by descriptor equality, proposals or controlled journal barriers.

## Remaining implementation and qualification

Whole warehouse admission/current-authority, durable native Master/client
persistence, RPC races and restart qualification remains unverified. Genuine JVM
native custody/history/owned-driver composition remains #56 → #59; Apple #57 is
unfinished. The preceding 20 lifetime-fixture failures were not repaired by this
source work. Android founding #55 remains unresolved. Compilation or controlled
ports cannot establish a real native/admitted RPC workflow.

#19/#49/#50 remain open for genuinely incomplete scope and required non-device
integration. Deferred device execution is #63, owner acceptance is #61; neither
has passed. No refreshed installed-runtime or owner-ready claim. Central
implementation and verification remain held.
