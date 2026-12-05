# Original and reconciled selected-sale tender breakdowns

Owners: [reports #32](https://github.com/ukkera/kmp-apps/issues/32),
[payments #26](https://github.com/ukkera/kmp-apps/issues/26),
[production integration #59](https://github.com/ukkera/kmp-apps/issues/59).
This implements a bounded part of the [approved presentation decision](https://github.com/ukkera/kmp-apps/issues/32#issuecomment-6633206791),
not complete reporting or payment Features. Tested changes are included with
this record, based on [f0f9f3d8](https://github.com/ukkera/kmp-apps/commit/f0f9f3d8f01d0ff1262d5af7cdda4a211f78b4d8).

## Production scope

- Explicit `RETAIL_TENDER_BREAKDOWNS` / `RETAIL_TENDER_BREAKDOWN_V3`
  selects one qualified normalized retail paid sale. It requires its complete
  immutable original payment membership, collecting custody, submitted counted
  close and complete current linked correction chains. No cursor, scope fallback,
  session census, posting period or restore-tail completeness is inferred.
- Both original recorded and reconciled historical classifications retain every
  original payment amount. Original expected cash, actual count, variance and
  close identity remain unchanged; classification creates no money/stock effects.
- Shared bilingual VIEW groups tender kinds/configured IDs separately, retains
  the exact selected source and actual Master checkpoint, and does not dispatch
  an unselected source read. Current Master VIEW/EXPORT enforcement remains in
  the existing production read transaction.
- Fresh page-only EXPORT retains selection/profile in the immutable native
  receipt and original recovery. The new CSV has distinct basis rows. A genuine
  qualified zero-payable sale has two explicit empty-membership markers, never
  invented payments or tenders. Older optional wire fields remain omitted and
  older CSV profiles retain their meanings.

[Contract](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportContract.kt) ·
[Source projection](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportRetailTenders.kt) ·
[Current correction graph](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalPaymentCorrectionStorage.kt) ·
[CSV](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportRetailTenderCsv.kt) ·
[Shared VIEW](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalBranchReportWorkflow.kt) ·
[Shared export](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalBranchReportExportWorkflow.kt).

## Review

Source review identified and resolved two defects: incomplete correction claims
could resemble an uncorrected source, and ordinary missing/open-session
selections could incorrectly latch physical operations unavailable. The read now
censuses the same-cut record/member/position/head graph, including zero-payment
sources, and routes known invalid selections through ordinary rolled-back
malformed-request handling. Genuine damaged sources still fail closed. CSV
review also resolved missing labels for genuinely empty bases. These are
source-backed findings, not claims of native/LAN reproduction.

## Automated verification

The focused sales-store run passed **62 JVM methods** (15 new SUPPORT and
47 report/CSV/classification regressions), zero failures/errors/skips:

```text
:adapters:sales-store:jvmTest
  --tests '*independent.historicaltenderreportv2.*'
  --tests '*independent.paymentcorrectionreport.*'
  --tests '*independent.reportcompletev2.*'
  --tests '*independent.pay10classificationcorrection.*'
```

The focused shared UI run passed **31 JVM methods** (10 new controller SUPPORT
and 21 payment-correction UI regressions), zero failures/errors/skips:

```text
:ui:app:jvmTest
  --tests '*independent.historicaltenderreportv2.*'
  --tests '*independent.pay10paymentcorrectionsui.*'
```

The new tests exercise exact selection, refresh, zero versus refusal, export
selection forwarding, session cleanup, late replies and original-export recovery
while a different sale is displayed. Native export recovery and actual Compose
basis-heading rendering remain unrun; controlled replies establish no Master
authority or admitted RPC.

The gateway batch executed **52 JVM methods**, with **three failures** in the
inherited correction-report contract tests: they enumerated the old complete enum
as though no new selected-sale family could exist. The new **11 VIEW/export
SUPPORT methods all passed**, as did the other unaffected suites. The binding-only
correction preserves the exact original nine-section prefix, legacy inputs,
assertions and byte expectations. Its focused **11-method rerun passed**, zero
failures/errors/skips. Production source and unaffected test inputs did not
change: **52 distinct gateway methods now have passing outcomes across these
compatible runs** (11 new SUPPORT plus 41 regressions), not a single passing
52-method initial batch.

```text
:adapters:app-gateway:jvmTest
  --tests '*independent.historicaltenderreportv2.*'
  --tests '*independent.paymentcorrectionreport.*'
  --tests '*independent.reportrpcworkflowv1.*'
  --tests '*independent.reportcompletev2.*'
# After the inherited selector-only correction:
:adapters:app-gateway:jvmTest
  --tests '*independent.paymentcorrectionreport.PaymentCorrectionReportGatewaySupportingTest'
```

Across the three modules, **145 distinct methods have passing outcomes**:
36 new bounded SUPPORT and 109 regressions. This is not a whole-case count.

Affected sales-store/gateway JVM,
Android local-testing and Desktop Kotlin compilation passed. Compilation alone
is not behavioral completion.

```text
:adapters:sales-store:compileKotlinJvm
:adapters:app-gateway:compileKotlinJvm
:apps:android:compileLocalTestingKotlin
:apps:desktop:compileKotlin
```

The [frozen supplemental v2 cases](../../designs/payment-correction-report/README-v2.md)
preserve v1 and define exact selected-document amounts and both labeled bases.
Bounded tests are SUPPORT: inert source-graph data and controlled replies/native
primitives do not supply genuine native custody, current Master authority,
admitted RPC, atomic persistence, redaction from original private sources or
restart qualification. Whole v1/v2 cases remain **NOT_RUN**.

Signed Android application/instrumentation assembly passed. Normal signature and
package checks establish a **32,951,972-byte nondebuggable application** and
**2,515,340-byte instrumentation APK**, minSdk24/targetSdk37, matching valid v2
signers and 16 KiB ZIP alignment. The instrumentation APK is unchanged from the
prior candidate and adds no new runtime coverage. No installation, launch or
runtime test was performed in this checkpoint; packaging does not establish
complete API24+ behavior or a runnable owner-accepted prototype.

```text
:apps:android:assembleLocalTesting
:apps:android-runtime-tests:assembleLocalTesting
```

## Remaining

- Whole-session/composed/period source membership, period/calendar/index/cutoff
  contracts, wider reports/alerts and broader payment/dispute routes remain
  unfinished. The owner decision settles presentation only.
- Required positive native/current-authority/atomic/persistence/RPC/restart
  integration remains in #50/#51/#59, with unfinished platform composition in
  #55/#56/#57. [P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543) remains
  the upstream transport/application-acceptance ordering dependency.
- Installed emulator/simulator/physical testing is [#63](https://github.com/ukkera/kmp-apps/issues/63);
  owner acceptance is [#61](https://github.com/ukkera/kmp-apps/issues/61), both
  separate and unpassed. No complete-platform or owner-ready prototype is claimed.
  Central implementation and verification remain held.
