# Missing-entitlement RETURN pending assessment —31 October 2026

**Development incomplete; owner acceptance pending; central held.**
Source: base `6a97792a5b215b5b62e78cbd76b4d1364380d1cd` plus this integration's
seven commonMain production files. No later source is implicitly verified.

## Integrated behavior and source review

The [public clarification](../../contracts/LOCAL-RETURN-MISSING-RECEIPT-ASSESSMENT-v3.md)
provides a canonical omitted expectation instead of an invented entitlement
revision. Existing non-null canonical requests, command identities and stored
event serializers are unchanged. Old Masters may reject the new omitted form;
this is not a mixed-version serving claim. Explicit JSON null is noncanonical.

- The Master reads the genuine original or proves absence before the existing
  case/current-authorization and revision checks. A genuine-present original plus
  null/stale expectation refuses `REVISION_CONFLICT`; only genuine absence can
  produce the pending missing-receipt assessment. Partial/corrupt evidence is not
  caught as absence. Positive preparation/binding cannot use a null expectation.
- Shared case forms and fresh submission handle the protected receipt NotAvailable
  path without a fabricated revision. Denial/error/session-ended/cancellation does
  not become proved absence. ACCEPT remains receipt/decision/revision-bound.
- The recorded-result renderer refuses null-expectation positive/money/entitlement
  projections. Shared live/native history still compares exact original results,
  producer requirements, authentic BEFORE sources, effects and resources.
- Separate source review accepted the scoped changes after correcting the renderer's
  pending-only shape and preserving the legacy non-null missing-receipt error field.
  The extracted scalar revision comparison authenticates nothing on its own.

## Verification

Affected production compilation **PASS**, exit0, normal Gradle reports:

```sh
./gradlew :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain --offline --console=plain
```

The changed sales-store and gateway JVM/Android compilation tasks executed
successfully; total3m41s. Existing warnings remain, including an unrelated native
Boolean AtomicReference warning. This run executed no JUnit test, APK assembly,
installation, native workflow or production persistence/admitted-RPC case.
The initial frozen v2 run **FAILED**: 30 sales-store methods, 25 passed and five
failed; gateway tests were NOT_RUN because Gradle stopped at the failed task.
[V2 method results](v2-initial-methods.csv) preserve that observation. Four numeric
revision bodies specified as canonical by v2 were refused; a decimal-string body
specified as invalid decoded successfully. The original domain/contract blueprint
§2.1 requires decimal JSON strings, and the existing production scalar serializers
already implement that requirement. The v2 public clarification/test grammar was
incorrect; it is not authority to change compatible production bytes. Some v2
negative tests fail at an already-invalid case revision and do not isolate their
named additional guard.

[V2 freeze](../../freezes/return-absent-expectation-v2/README.md), incorrect contract,
source bindings and failed evidence are preserved. A separately derived
[v3 freeze](../../freezes/return-absent-expectation-v3/README.md) corrects only the
serialization expectations, retaining all 16 business cases. Canonical revisions
are strings including `"0"` and `"9223372036854775807"`; numeric tokens and literal
null refuse. V3 includes 41 independently specified invalid bodies. Its whole
cases remain **NOT_RUN**. [V2 whole-case record](v2-cases.csv) and [v3 current
whole-case record](cases.csv) remain separate.

Two additional RPH-V04 methods passed in the initial run: actual pricing/snapshot
codec and the original unconsumed return-cursor component, against six frozen
expectations (unit11400, tax1400bp, discount1000bp, payable20520, net18000,
tax2520, quantity2). These do not prove genuine provenance, current-policy
overwrite resistance, bilingual commercial promises, V03 combined evidence,
acceptance or recovery. All 14 complete RPH cases remain NOT_RUN.

## Corrected v3 focused run

**PASS**, build exit0,1m11s, normal Gradle XML reports:

```sh
./gradlew :adapters:sales-store:jvmTest --tests '*ReturnAbsentExpectation*' --tests '*ReturnPendingSnapshotValuesFrozenTest*' :adapters:sales-store:testAndroidHostTest --tests '*ReturnAbsentExpectation*' :adapters:app-gateway:jvmTest --tests '*ReturnAbsentExpectation*' --offline --console=plain
```

| Target | Actual completed methods | Failures/errors/skips |
|---|---:|---:|
| sales-store JVM |51:49 v3 codec/scalar guards +two RPH-V04 values |0/0/0|
| sales-store Android host JVM |49:the same v3 codec/scalar guards |0/0/0|
| app-gateway JVM |12:controlled forms/fresh preparation/recorded rendering |0/0/0|

[Exact v3 method results](v3-methods.csv):112 completed executions, **not112 distinct
business cases**. The common v3 harness has61 methods; the RPH value class adds
two JVM methods. Four canonical bodies and41 invalid bodies are checked against
frozen bytes. Revisions remain exact decimal strings, including zero/maximum.
Four scalar comparisons cover null/stale/zero mismatch and exact match without
claiming genuine source admission or pending execution.

Gateway checks use controlled protected-reply DTOs and a test journal seam:
NotAvailable offers pending-only preparation; a newly observed receipt cannot
silently fill its revision; denied/error/cancellation/ended access preserve the
specified refusal/continuity boundaries. Two methods also exercise actual
recorded-result rendering: a pending-only control and nine inconsistent
bound/accepted/entitlement/claim/return/money shapes. These are not authentic
Master results, native durability or actual revoked sessions.

Separate v3 source review accepted the original scalar compatibility, actual
Master absence/current-authorization/CAS boundaries and unchanged ACCEPT/history
restrictions. Harness review accepted the exact frozen bindings and their explicit
limits. No core serializer was changed to accommodate the incorrect v2 grammar.
All16 complete RAEX3 and14 complete RPH cases remain **NOT_RUN**; required real
SQLite/authentication/admitted-RPC/native/restart/effect checks are not replaced by
these passes. This run assembled no APK and exercised no installed Android OS.

## Production-persistence binding gap

Read-only source inspection found that the public JVM Master openers call
`requireLegacyMasterRoomProfile`, which requires history profile6 while the
current profile is7. They stop before obtaining an operational store. A supported
current-schema JVM installation/runtime owner with genuine same-database native
custody/authentication is still required under #56/#39; supplied verifiers or direct
branch/authentication SQL inserts cannot replace it. This is a source finding,
**not an executed JVM opening failure**. No RAEX3-004 integration test, fixture
alias, protected absence proof or fresh committed business read was obtained.

The genuine Android-owned opening route exists, but complete native return setup,
persistence and RPC execution remain NOT_RUN. Removing the legacy guard, changing
the schema number or using a detached DAO would not satisfy the missing owner
requirement. Positive rights/policy qualification is not a prerequisite for the
already-implemented genuine-absence pending route.

Source: [legacy/owned Room boundary](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/ProtectedLocalSchema.kt),
[JVM service opener](../../../../apps/pos/core/database/src/jvmMain/kotlin/com/ukkera/pos/database/JvmLocalMasterService.kt),
[current history profile](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeHistoryProfileV2.kt).

## Remaining development

The earlier [return-pending-history v1](../../freezes/return-pending-history-v1/README.md)
remains unchanged. This supplies the previously missing absent-entitlement request
binding; it does not retroactively run RPH-02 or any other original frozen case.
Actual production persistence/native original-history/disclosure, stale authority,
case/original races, duplicate/lost-response/restart/backup and genuine admitted
RPC remain required. Positive return qualification/Accept and advanced history
are still unavailable without genuine policy/rights/customer-delivery evidence.

All 141 original scenarios and applicable gates remain required. No new APK or
owner-ready prototype is established by a codec/shared-rule check. Manual work
remains #61. Official P2pKit #531 is still an independent serving dependency;
central implementation and verification remain held.

Tracking: #53 → #27 → #5; native history #51 → #12 → #3;
independent automation #59/#42 → #10. Exact test outcomes will be recorded only
from completed normal Gradle reports.
