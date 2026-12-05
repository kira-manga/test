# Linked payment corrections in local reports

This checkpoint extends the [historical correction workflow](../payment-correction-workflow-20261104/README.md).
Owners: [reports #32](https://github.com/ukkera/kmp-apps/issues/32),
[payments #26](https://github.com/ukkera/kmp-apps/issues/26) and required
[production integration #59](https://github.com/ukkera/kmp-apps/issues/59).
It does not complete those Features. The tested production/test changes are
included in the same commit as this record, based on
[895c2f89](https://github.com/ukkera/kmp-apps/commit/895c2f89d3dffd0ea9dedd711b39d3f3f4fb5383).

## Implemented boundary

- Explicit `PAYMENT_CORRECTIONS` / `PAYMENT_CORRECTION_V2` reads traverse actual
  retained correction, normalized retail sale/payment, qualified counted close
  and complete correction-head membership sources. Missing installed stock
  provenance is unavailable, even for an empty key page.
- Each row repeats the original close's expected cash, count and submitted
  variance unchanged. Separate negative previous/positive corrected
  classifications conserve the original payment amount; physical cash delta is
  zero. The row's cash-classification explanation is **not** a whole-close
  reconciliation, current collection or period total.
- Safe summaries identify original sale/payment/close/collector and subsequent
  correction actor/time/tender classifications. They contain no raw terminal,
  provider reference, private evidence, customer contact or free-text reason.
  Existing current Master report VIEW/EXPORT authorization remains authoritative.
- Shared bilingual VIEW presents original-close figures and linked adjustments
  in separate groups. It retains actual read revision/time, cursor and session
  gates. Repeated originals must not be summed across correction rows.
- Fresh EXPORT uses `current-local-payment-classifications-page/v2`, with safe
  typed metadata columns and the same scalar/shape guard. Existing v1 and FOOD
  profiles retain their headers. Other profiles reject correction metadata and
  correction-only metrics instead of dropping or relabeling them. Shared native
  receipts retain the explicit source profile; no platform business duplication
  or automatic publication is added.

[Contract](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportContract.kt) ·
[Source projection](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportPaymentCorrections.kt) ·
[Master read](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportReads.kt) ·
[CSV](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalBranchReportCsv.kt) ·
[Shared VIEW](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalBranchReportWorkflow.kt).

## Review and automated results

Source review found that the installed commerce read wrapper dropped its delegate's
RPC workflow classification, so Master preflight would deny legitimate REPORTS
and PAYMENT_CORRECTIONS reads. The wrapper now forwards the exact delegate
classification without adding routes or authority. This is a source-confirmed
integration defect; no native/LAN reproduction is claimed.

The focused sales-store JVM selection passed **37 methods** (24 new SUPPORT
and 13 unchanged complete-report regressions), zero failures/errors/skips:

```text
:adapters:sales-store:jvmTest
  --tests '*independent.paymentcorrectionreport.*'
  --tests '*independent.reportcompletev2.*'
```

The 24 new methods cover qualified scalar projection, exact section/profile
selection, installed reader-list RPC classification, strict decoding, signed
amount conservation, future-time rejection, safe CSV metadata and unchanged
legacy literal CSV bytes. These are bounded SUPPORT, not genuine durable/native
source traversal.

The focused gateway JVM selection passed **41 methods** (23 new SUPPORT and
18 unchanged report RPC/export regressions), zero failures/errors/skips:

```text
:adapters:app-gateway:jvmTest
  --tests '*independent.paymentcorrectionreport.*'
  --tests '*independent.reportrpcworkflowv1.*'
  --tests '*independent.reportcompletev2.*'
```

| Selection | Passing methods | Meaning |
|---|---:|---|
| Sales-store projection | 6 | Exact immutable-close and signed correction fields after qualification |
| Sales-store contract/codec/composition | 10 | Closed profiles, scalar guards and installed reader-list classification |
| Sales-store CSV | 8 | Exact safe columns, conservation, legacy byte regressions and profile rejection |
| Existing sales-store complete-report | 13 | Unchanged contract/assembler regression selection |
| Gateway contract/validation | 11 | Profile, shape, tender, timestamp and metric rejection |
| Shared file query/receipt profile | 6 | Constructor/serializer compatibility; not native publication |
| Actual shared presentation mapper | 6 | Bilingual grouping, safe metadata, current-cut and ended-lease/denial handling with **controlled ReadReply DATA** |
| Existing gateway report RPC/export | 18 | Existing bounded selectors and controlled export workflow regressions |
| **Total across the two module selections** | **78** | **47 new SUPPORT +31 existing regressions; zero failures/errors/skips** |

The legacy report enum-loop harness still checks its frozen eight-section prefix;
the appended correction section has separate explicit-profile tests. The tentative
first-position >=1 binding was corrected to the existing legitimate position0
before execution. Frozen semantic wallet fixtures bind to genuine
`EXTERNAL_WALLET`; their amounts and expectations are unchanged.

Private canary probes exercise available summary/wire fields and reject injected
unknown private fields. They do **not** qualify redaction from genuine original
payment/evidence/customer sources. No whole-case PASS is inferred from SUPPORT.
Final affected Android and application/Desktop Kotlin compilation passed:

```text
:adapters:sales-store:compileAndroidMain
:ui:app:compileAndroidMain
:adapters:app-gateway:compileAndroidMain
:apps:android:compileLocalTestingKotlin
:apps:desktop:compileKotlin
```

These compilation results do not establish Apple-native compilation, APK assembly,
installation, rendered UI, native key/storage behavior or runtime compatibility.

## Remaining work and acceptance

The [seven frozen report cases](../../designs/payment-correction-report/README.md)
remain **NOT_RUN** as complete cases. Bounded DTO/projection/CSV and controlled
workflow checks do not establish authentic native authority, admitted same-device
or LAN RPC, durable source traversal, atomic persistence, restart, money/stock
zero-effects, permission invalidation or rendered-platform acceptance.

Period allocation remains **PCR-DEC-01: decision required**. This profile has no
original/adjustment-period filters, posting-calendar index, period totals or
whole-close reconciliation. It does not provide every original-close movement,
count/custody detail, tender aggregate or full report field-scope/drilldown feature.
Broader reports/alerts/freshness and payment scope remain unfinished. Required
production integration remains in #50/#51/#59; native #55/#56/#57 remain separate.
Official P2pKit rc11 and upstream [#543](https://github.com/p2pKit/P2pKit/issues/543)
are unchanged; no library fork or security bypass is introduced.

No new APK, installation or device result is claimed. Deferred runtime testing is
[#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance is
[#61](https://github.com/ukkera/kmp-apps/issues/61). Central implementation and
verification remain held.
