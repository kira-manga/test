# Current-document report RPC — 4 November 2026

Scope: #32 and #49/#50 under #7/#16. Source: the commit containing this
record, based on `19d29b72666a107c295d81683fd9b4a65eb97486`.

## Integrated implementation

An immutable REPORTS profile connects the existing shared report browser and
PAGE/COMPLETE_CURRENT_SECTION_V2 export workflow to the original local
Master/selected-Client. The real Host registers additive `pos.report.read/1`,
`pos.report.execute/1` and `pos.report.lookup/1` using the unchanged v1 carriers,
limits and NeverReinvoke contract. Exact report/read/export keys are allowed;
configuration, directory, physical and unrelated business requests cannot acquire
this profile. Supplier/warehouse defaults and persisted formats remain unchanged.

The shared session/workflow and REPORTS_ONLY UI use current authentication and
separate authenticated device/actor-intent custody. Android supplies its existing
original RPC and native document adapters. Desktop/Apple native composition is
not implemented by this increment.

Current Master policy remains authoritative. Export metadata now requires both
current EXPORT and original-result recovery authority, with the existing owner
filter. Visible metadata binds recovery to its authentic last operation; filtered
NotFound requires branch-scoped recovery without inventing another original.
Report Lookup requires current EXPORT, current original recovery and the owner.
Retained Lookup preparation reconstructs authorization/source requirements only;
it never evaluates, proposes, replays Begin/Finish or refreshes the source cut.
Native publication remains client-attested, not Master-certified durable IO.

## Review and verification

Source review covered profile/key isolation, original RPC registration/selection,
Master authorization/recovery, shared session/UI and Android composition. Review
accepted the metadata recovery correction without changing read binding rules.

Affected shared JVM/Android production and Android/Desktop application Kotlin
compilation passed on the combined report/installer source checkpoint; the
[installer increment](../android-installer-staged-authentication-20261104/README.md)
is recorded separately. Across compatible focused selections, **270 distinct JVM
methods passed**, zero failures/errors/skips:

| Selection | Methods | Outcome |
| --- | ---: | --- |
| New report supporting methods | 9 | PASS after harness corrections |
| Unchanged selected supplier/warehouse/report gateway regressions | 64 | PASS on compatible production inputs |
| Complete local-rpc JVM suite | 184 | PASS |
| Selected reportcompletev2 sales-store regressions | 13 | PASS |

Executed commands from the POS Gradle root:

```sh
./gradlew :adapters:app-gateway:jvmTest --tests '*reportrpcworkflowv1.*' \
  --tests '*reportcompletev2.*' --tests '*warehouserpcworkflowv1.*' \
  --tests '*supplierrpcworkflow.*'
./gradlew :adapters:local-rpc:jvmTest \
  :adapters:sales-store:jvmTest --tests '*reportcompletev2.*' \
  :core:security:testAndroidHostTest --tests '*installerattempttransferv1.*' \
  --tests '*foundingtransferv1.*' :adapters:app-gateway:compileAndroidMain \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
./gradlew :adapters:app-gateway:jvmTest --tests '*reportrpcworkflowv1.*'
```

The first command's 64 unchanged regressions passed; its initial new harness
failure was not a pass. The middle batch passed fully (installer results have
their separate record). The final corrected nine-method selection passed fully.
These are bounded tests and compilation, not a full production workflow suite.

The initial supporting harness had two construction/format expectation errors:
invalid search was rejected by the DTO before dispatch, and whitespace-padded
JSON at the declared limit was noncanonical. The corrected checks preserve DTO
and canonical production guards, canonical round-trip controls, exact byte
sizes, noncanonical refusal at B and byte-limit refusal at B+1. This is not
acceptance of an admissible exact-size payload. Previous failures remain retained.
Frozen RRP-002 requires declared bounds and invalid/oversized refusal, not acceptance
of whitespace-padded input; no frozen expected result was changed.

[Public behavior](../../contracts/local-report-rpc-workflow.md) ·
[Frozen design](../../designs/report-rpc-workflow/README.md) ·
[Supporting test](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/reportrpcworkflowv1/ReportRpcWorkflowSupportingTest.kt).

## Qualification gaps and remaining scope

New checks are named RRP-001/002 supporting portions: fixed descriptors/keys,
installation restrictions, existing types/omission, malformed/bounded input,
empty projections, metadata requirement declaration and controlled selected-page
mapping/cut refusal. They are not admitted RPC, current native authority,
authoritative absence, atomic Master persistence, native publication or restart.
The 20 whole-group frozen ledgers remain NOT RUN; no group is promoted from
partial support. Period totals, broader reports, alerts and related #32 scope
remain incomplete.

Genuine native composition/current-schema integration is #56 → #59 and #55/#57;
the existing 20 lifetime-fixture failures are not resolved here. #32/#49/#50 remain
open for unfinished implementation and required non-device integration. Deferred
runtime is #63; owner acceptance is #61, both unpassed. No new APK, installed
runtime or owner-ready claim. Central implementation and verification remain held.
