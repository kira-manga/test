# Return factual-source validation — 2 November 2026

Tracking: [#53](https://github.com/ukkera/kmp-apps/issues/53) →
[#27](https://github.com/ukkera/kmp-apps/issues/27) →
[#5](https://github.com/ukkera/kmp-apps/issues/5). The tested source is the commit
introducing this record. This is bounded verification, not return-feature closure.

## Change and review

The internal receipt census decoder now accepts actual row components rather than
an opaque stored-row object. Both live and native callsites pass the genuine row's
key, generation, schema, payload and digest. Generation, schema, digest, event-key
and scope validation are unchanged; complete pagination and producer joins remain
separate. Source and frozen test-wiring reviews accepted this bounded change.

The [RFSP v1 freeze](../../designs/return-factual-source-pending-v1/) is unchanged.
The eight new methods preserve its 62 projected values and exercise 14 invocations:

- two inert event-field preservation checks;
- ten negative literal checks: wrong locator, other branch/company, corrupt digest,
  truncated JSON, missing after/result, missing observed time/zone and future time;
- factual-reader missing-original refusal and cancellation propagation, using
  controlled unavailable inputs.

These literal inputs do not manufacture native originals, stored-row authority,
paid sales or committed customer-receipt observations.

## Actual automated result

JDK 21 / POS Gradle wrapper:

```text
:adapters:sales-store:compileAndroidMain
:adapters:sales-store:jvmTest
  --tests '*ReturnFactualSourcePendingFrozenValidationSlicesTest'
  --tests '*RetailCustomerReceiptFrozenV1ProductionTest'
  --tests '*RetailCustomerReceiptFrozenV1SourceValidationTest'
  --tests '*ReturnPendingAssessmentFrozenTest'
  --tests '*ReturnAbsentExpectationFrozenRevisionSlicesTest'
```

Affected JVM and Android production compilation passed. **43 JVM methods passed:
8 new +35 regressions; zero failures, errors or skips.** XML counts: new RFSP 8,
receipt production 21, receipt source validation 8, unavailable assessment 2,
entitlement revision guard 4. An initial compilation failed on the new signature's
missing `AggregateKey` import; the explicit import was added before this passing
run. No test expectations or security checks were changed.

## Unverified and unfinished

All 14 RFSP whole cases remain **NOT RUN**. Complete live census/pagination,
genuine originals, source-backed PENDING transactions, native history, Master,
SQLite, admitted RPC, permissions/revocation, persistence and restart remain
unbound here. Earlier [source-backed PENDING/elapsed evidence](../return-source-pending-20261102/)
applies to its own revision and scope.

Genuine JVM integration depends on current-schema native installation/custody/
driver composition under #56, then fixtures under #59; legacy openers cannot
substitute for it. Advanced historical entitlements also require complete positive
QUALIFY/ACCEPT history: `LocalReturnCaseHistoryProducer` currently excludes ACCEPT,
and core `aggregateSource`/`earlierOriginal` require prior whole joins. A locator or
contribution alone cannot supply that missing provenance. Initial-Finalize history
remains unchanged.

Protected applicability, authoritative submission/deadline integration, positive/
ACCEPT/advanced/refusal history, scalable receipt indexing and remaining remedies
are still development work. Unresolved defective/partial-delivery policy remains
pending, not inferred. Device execution stays #63, owner acceptance #61, and central
implementation and verification remain held. No new APK or owner-ready claim.
