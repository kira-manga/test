# Employee-creation remote composition and durable-consumer prerequisites

## Implementation scope

Source `e380c0432480e5f7e9a9e7bcf394bc396f5857b6` separates the existing
original-owned creation workflow from the full local administration connection.
The local/cohost administration adapter and creation coordinator share one actual
request mutex and one protected management-access holder. Session observation,
negative retirement, permission-area preflight and the exact observed self-revocation
exception remain in that shared holder. The actual Master still authorizes every
creator/target request and disclosure.

`LocalEmployeeCreationClientConnection` composes an explicitly supplied creation
service with the root's actual retained authentication connection. It preserves
the remote credential-journal tag and captured authentication/connection/device
association, and latches denial if the source changes or the original lifetime
fails. It supplies no local native peer or Master service incarnation. The separate
UI gateway uses the actual credential journal, original coordinator and negative
session-retirement sink; constructing these carriers does not establish trust.

Source `74b0ab8d5d3e69a47c6e696b28604824b2f2f02c` adds
`LocalEmployeeCreationResultAcceptanceV1` and connects the coordinator to its
terminal-result consumer for submission, cancellation and lookup (including the
pending-original lookup). A provider must bind the genuine Host/call/procedure/
original before offering Applied, Cancelled or IdentityConflict. The consumer
re-observes the current session, durably records the exact original and terminal
status through the genuine encrypted journal, checks the retained phase/receipt,
and re-observes currentness before returning. Consumer failure or cancellation
must withhold the transport Receipt; it does not mean rollback or restore first
dispatch. Cohost services use their existing ordinary methods.

**These are prerequisites, not a completed remote creation transport.** No creation
RPC procedures, remote owner operations, physical/session ingress, codecs or runtime
root installation are added here. The accepting service has no production provider
yet. Actual native creation/history admission remains a separate requirement.

[Source bindings](source-files.json) and [per-attempt results/XML hashes](results.json)
identify the recorded code and checks. The earlier
[creation regression checkpoint](../creation-inputs-regression-20261112/README.md)
remains source-specific evidence; this record does not overwrite it.

## Executed verification

At clean `e380c043`, before the acceptance source increment, the unchanged gateway
suite and three focused database classes passed: **1,327 tests, zero failures,
errors or skips**. Gateway: 153 suites / 1,317 tests; database: three suites / ten
tests. Both selected test tasks executed. Android application and gateway compilation,
plus iOS device/simulator gateway compilation, passed. Command duration: **5m 21s**;
198 actionable tasks, 29 executed and 169 up-to-date.

At clean final source `74b0ab8d` the selection (now including security regression)
ran in two attempts. The first attempt (15m 58s) completed security and the focused
database classes and both iOS gateway compilations, then failed when two compiler
processes ran out of JVM heap (`:adapters:app-gateway:compileTestKotlinJvm` and
`:adapters:sales-store:compileAndroidMain`). No test assertion failed. A retry of the
remaining tasks with one Gradle worker and in-process Kotlin compilation passed in
4m 19s with unchanged sources and tests. Combined outcome at `74b0ab8d`:

| Selection | Suites | Tests | Passed | Skipped | Failures/errors |
|---|---:|---:|---:|---:|---:|
| core/security (full) | 45 | 447 | 423 | 24 off-platform native | 0 |
| core/database (three focused classes) | 3 | 10 | 10 | 0 | 0 |
| adapters/app-gateway (full) | 153 | 1,317 | 1,317 | 0 | 0 |

Android application (`:apps:android:compileDebugKotlin`), Android gateway and both
iOS gateway compilation targets passed. Both attempts are retained in `results.json`;
the first attempt's failure is an infrastructure memory failure, not a passing result.

Task selection from `apps/pos` using JDK 21 and the ordinary wrapper (the final
source run adds security regression):

```sh
./gradlew :core:security:jvmTest :adapters:app-gateway:jvmTest \
  :core:database:jvmTest \
  --tests '*RoomAdministrationClientRetirementFrozenSlicesTest' \
  --tests '*RoomAuthenticationClientRetirementFrozenSlicesTest' \
  --tests '*AuthV1StoredServiceFrozenSlicesTest' \
  :apps:android:compileDebugKotlin :adapters:app-gateway:compileAndroidMain \
  :adapters:app-gateway:compileKotlinIosArm64 \
  :adapters:app-gateway:compileKotlinIosSimulatorArm64 --continue
```

The database selection covers the existing administration/authentication terminal
retirement slices and stored authentication slice. It is not a full database run.
Local raw logs/reports and scheduling details are retained outside published files;
public metadata contains project-relative XML paths and hashes.

## Qualification and delivery limits

No tests, assertions, fixtures or frozen expectations were edited. Structural
inspection confirmed that the extracted creation/access method bodies match their
predecessors after the explicit access-port forwarding changes; this is not an
independent source review or behavioral qualification.

Existing regressions do not qualify the new remote connection carrier, durable
creation consumer, genuine creation wire/Receipt path, journal-v4 compatibility,
secret abandonment, native cold admission, Xcode linking, simulator/device/installed
execution or owner acceptance. In particular, the new accepting-provider branch has
no production provider and no focused independent execution in this record.

The previous required DR-A09 TCP failure remains unresolved and is excluded by the
focused database selection. No full database passing claim is made. Desktop/Apple
native storage/original/history/Room/Master/Client composition and remaining business
scope stay open. Central remains held. Current owner packages remain at `a00d8303`
and exclude this source. The auxiliary repository stays PUBLIC. No package refresh,
Actions campaign or Epic/platform/Development Complete claim is made here.
