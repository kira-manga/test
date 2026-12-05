# Retail counter customer-receipt checkpoint — 1 November 2026

**Integrated shared source; bounded automation only. Development incomplete.**
Owning work: #31/#53/#51; automated production integration: #42/#59.
Owner acceptance remains #61; central implementation and verification stay held.

## Source and review

The production receipt increment is `f610489` (based on `d203603`). The controller
follow-up adds only frozen RCR-040 harness wiring against that production revision.
The recorded checks apply to those sources; later documentation or unrelated source
changes do not extend the verification boundary.

The actual `commonMain` sales services now register separate counter-observation
write/read handlers and their native historical producer. Genuine immutable paid
normalized RETAIL Finalize sources supply original collector, portions and paid
instant; current remaining entitlement does not rewrite those originals. Accepted
observations have separate immutable events and a cumulative CAS head. The Master
requires current `CUSTOMER_RECEIPT_RECORD/PERFORM`; another collector requires
explicit ANY_OWNER. Documentary RETURN lookup is a separate explicit permission,
not a fallback after RECORD denial.

Shared Orders/Checkout staging fixes quantity, original head revision, observed UTC
time and explicit Cairo confirmation before dispatch. Returns is read-only. Original
request recovery validates the exact result envelope and follows its immutable event
only after explicit acknowledgement; recorded evidence is not financial success.
Known-original-ID search and 16-portion pages are connected to the actual gateway.

Historical source joins reuse the live pure proposal, actual native BEFORE lineage
and immutable Finalize AFTER. Source-joinable ordinary refusals have a dedicated
closed direct-employee lane for founding or earlier-enrolled employees: exact
requirement, original result/resources/dependencies and exactly five nonbusiness
mutations. Missing/unsupported-original refusal histories remain held. The lane
creates no current credential, grant, admission or physical-receipt proof.

Separate source and frozen-harness reviews accepted the bounded increment. They
checked ownership, current permission separation, original source/CAS/result joins,
request recovery and native rejection accounting/cleanup. No scoped blocking source
finding remained. Review is not runtime qualification.

## Independent specifications and actual checks

- [Receipt v1](../../freezes/retail-customer-receipt-v1/README.md): 40 independently
  derived cases, frozen before execution. **All 40 whole cases remain NOT_RUN.**
- [Restart v1](../../freezes/retail-customer-receipt-restart-v1/README.md): nine
  independently derived cases covering both employee origins, original accepted
  and refused results, changed access and local restore. **All nine remain NOT_RUN.**
- [Method mapping](METHOD-MAP.csv) records the exact frozen assertion slices;
  [actual methods](METHOD-RESULTS.csv) and [whole-case requirements](CASE-MAP.csv)
  keep passing bounded methods separate from unexecuted business acceptance.

| Check | Actual outcome | Boundary |
|---|---|---|
| Sales-store focused JVM | 29 methods PASS; zero failures/errors/skips | Pure production proposals/codecs and bounded literal source validators. Exact quantities/time/CAS, request-shape refusals, receipt-only writes/claims and no business jobs. No durable B0 reconciliation. |
| Shared gateway focused JVM | 29 methods PASS; zero failures/errors/skips | 19 workflow and 10 result-envelope/ACK methods through actual shared gateway with controlled ports. Exact staged body/time/CAS, explicit RECORD versus read-only RETURN lookup, strict original result envelopes and public repeated ACK outcomes. No durable authority, RPC or restart. |
| Shared controller focused JVM | 4 methods PASS; zero failures/errors/skips | Actual shared runtime/controller with controlled same-entry session/gateway: original Event ACK/navigation and current-token duplicate, failed ACK retention, wrong ACK identity, explicitly delivered late reply after runtime lock. No production ACK persistence, native revocation, registered EntryViewModel cancellation or transport. |
| Selected unchanged JVM regressions | 58 methods PASS; zero failures/errors/skips | 14 authorization, 28 retained-command, 16 session/original-payment/no-access UI methods. Not new receipt business integration. |
| Production compilation | Gateway JVM/Android and catalog-store JVM succeeded; shared UI Android compilation up to date | Includes the closed refusal lane. Not APK installation or platform behavior. |

**Compatible bounded inventory: 120 passing JVM methods (62 receipt slices +58
selected regressions).** These are methods, not 49 executed whole business cases.

Normal Gradle commands from the POS build root, using JDK 21:

```sh
./gradlew :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.RetailCustomerReceiptFrozenV1ProductionTest' \
  --tests 'com.ukkera.pos.sales.store.RetailCustomerReceiptFrozenV1SourceValidationTest' --offline
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.RetailCustomerReceiptFrozenV1GatewayWorkflowTest' \
  --tests 'com.ukkera.pos.app.gateway.RetailCustomerReceiptFrozenV1GatewayEnvelopeTest' --offline
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.retailcustomerreceiptv1.RetailCustomerReceiptFrozenControllerAckTest' --offline
./gradlew :core:security:jvmTest --tests 'com.ukkera.pos.security.AuthorizationTest' \
  :core:database:jvmTest --tests 'com.ukkera.pos.database.RetainedCommandCodecTest' \
  :ui:app:jvmTest --tests 'com.ukkera.pos.app.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionnoaccessv1.*' \
  :ui:app:compileAndroidMain --offline
```

## Remaining genuine integration and limitations

1. **Current-policy history admission (#51):**
   [Startup scan](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeHistoryStartup.kt) /
   [enrolled replay](../../../../apps/pos/core/database/src/commonMain/kotlin/com/ukkera/pos/database/RuntimeEmployeeAuthenticationReplay.kt).
   `RuntimeHistoryStartup` scans before Room admission; the enrolled authentication
   replay retains its original policy and requires the current digest to match it
   at finish. Changed-policy histories remain held. The frozen ORIGINAL-11 to
   CURRENT-12 cold restart cannot be qualified by reinstalling original/founding
   authority. Implement the actual supported policy-event/current-state history
   closure, preserving current Master enforcement. This is source evidence, not a
   newly reproduced runtime failure.
2. **Native fixture binding (#59):** the existing Android native retail diagnostic
   ends at an unpaid order (`collectionId`/`saleId` null), not the required genuine
   normalized paid Finalizes. Bind the unchanged frozen F-RETAIL sources, complete
   current authority, clocks and faults through actual production operations.
   A constructed paid DTO or accepting authority port cannot replace this work.
3. **Admitted RPC (#48–#50/#59):** official P2pKit callback-bound physical provenance
   and exact closure remain dependent on [upstream #531](https://github.com/p2pKit/P2pKit/issues/531).
   Controlled gateway ports do not verify real local communication.
4. Native commit/audit/outbox, full event/membership/quantity census, concurrent
   authorization/CAS/idempotency, cancellation/lost replies, fresh-process restart,
   backup/restore and stock/money/entitlement reconciliation remain unexecuted.
   Exact-byte capacity and dependent 32/256/64 fit sequences remain UNBOUND.
5. Installed Android and Apple/Windows/macOS behavior, peripherals and owner
   acceptance remain unverified. The signed `0d88876` APK pair does **not** contain
   this receipt increment; its installation/runtime remains NOT_RUN. Earlier
   API24 custody and API31 framework failures are unchanged.

This is an employee goods-receipt attestation, **not a printed/fiscal receipt**.
Courier/COD/unpaid/FOOD/service/pack fulfillment, corrections, return-date allocation,
14-/30-day legal qualification and transaction-backed positive return acceptance
remain separate required work. No Feature/Epic closure or owner-ready claim follows
from this checkpoint. Original requirements and all 141 scenarios remain intact.
