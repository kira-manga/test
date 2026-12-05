# Accepted retail return-stock disposition — 3 November 2026

Scope: #53 → #27 → #5, inventory #19, history #51 and genuine integration #59.
This increment builds on `acc31b28`; the commit containing this record identifies
the integrated source. [Frozen RSD v1](../../designs/return-stock-disposition/README.md)
is unchanged. All **15 whole cases remain NOT RUN**.

## Integrated source and review

The common Master command/read, installed stock/commerce producer, native history
registration and quantity-only application workflow now connect accepted RETAIL
returns to explicit positive original-allocation subsets. A separate CAS frontier
and immutable posting retain cumulative disposition without changing CASE,
entitlement, refund attempts, cash or the paid sale. Original issue-cost restoration
uses the same inventory sink, never today's acquisition cost or moving average.

Current Master INVENTORY_ADJUST/PERFORM binds OwnerPrivate to the real accepted
CASE owner; explicit activated ANY_OWNER grants remain possible. Missing source
evidence stays unavailable. Forms start at zero without selected custody and
retain the exact inspected subset. Saved actor/operation/source/revisions and
cumulative results are checked before retention, publication or ACK. Stock
navigation cannot activate separate physical payment controls.

Source review corrected untouched-serialized-history rejection without enabling
serialized restoration, and preserved the revision-1 RECEIVE source-range contract.
These corrections are source-reviewed, not qualified native receipt replay.

**Refusal limit:** RETURN refusals discard the proposal and remain nonrecording
Deferred; exact expiry remains PRECONDITION_EXPIRED. Closed native terminal
rejection reconstruction is not implemented. Recording unsupported Legacy history
or throwing a normal refusal through the native owner is not a safe substitute.
The kernel guard is source-reviewed, not genuinely behaviorally verified.

## Automated verification

Ordinary offline Gradle checks with JDK 21, from the POS build:

```sh
./gradlew --offline --no-daemon :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.returnstockdisposition.*' \
  :adapters:app-gateway:compileKotlinJvm :adapters:app-gateway:compileAndroidMain

./gradlew --offline --no-daemon :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.returnstockdisposition.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.ordinaryreturnqualification.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.returnfinancereadintegrity.*' \
  :adapters:inventory-store:jvmTest :domain:inventory:jvmTest \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.ordinaryreturnqualification.*' \
  --tests 'com.ukkera.pos.sales.store.independent.foodoriginalresourcesv1.*' \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin
```

Both corrected runs were **BUILD SUCCESSFUL**. XML reports **416 distinct focused
JVM methods passed across compatible runs**, zero failures/errors/skips:
**34 new supporting methods +382 regressions**.

| Selection | Passed | Scope |
| --- | ---: | --- |
| Sales return-stock | 17 | New CORE scalar frontiers 0/1/2, exact quantities/selections, incompatible source coordinates, exhausted/stale scalar refusal and codecs. |
| Gateway | 37 | 12 new preparation/retry/result/ACK/common-controller methods; 11 ordinary-return and 14 finance regressions. Controlled endpoint/journal data, not native authority. |
| Inventory store | 152 | Five new real projection/selection/destination slices plus 147 regressions. CORE +40.00 produces pool4/value120.00/average30.00; split +20.00/+20.00 produces pool3/value100.00 then pool4/value120.00. Not a durable stock transaction. |
| Inventory domain | 189 | Existing arithmetic, source allocation, custody, reservation and value regressions. |
| Sales regressions | 21 | 13 ordinary-return and eight food original-resource methods. |

Affected common metadata tasks completed in the preceding compilation attempt.
The successful runs verified JVM/Android libraries and Android localTesting/
Desktop application Kotlin compilation. An initial explicit-API failure was
corrected by giving COMMAND its required public type. Failed pre-test attempts
remain separate from passing results. No tests or frozen expectations were weakened.

## Remaining development and acceptance

Supporting tests do **not** establish complete native history/current authority,
SQLite atomic commit, admitted RPC, races, faults or restart. The refusal guard,
cumulative history and compatibility corrections still need genuine integration
in #59; the current-schema JVM native composition prerequisite remains #56.

Serialized posting, waste/supplier routing, fully approved non-sellable carrying
policies and unequal/fractional-cost fixtures remain incomplete or unresolved.
TAX/PACK/MEASURE carriers do not prove their native frontier. Real pagination,
inspection-policy sufficiency, owner/permission revocation and native platform
wiring remain unverified. Settlement, exchanges/deposits and unresolved return
qualification policies are separate unfinished scope.

No Feature closure or APK refresh follows. Installed Android API24/API31+,
Desktop, iPhone/iPad, LAN and recovery variants belong in #63; owner acceptance
remains #61. Deferred device testing does not excuse missing implementation or
non-device integration. Central work remains held.
