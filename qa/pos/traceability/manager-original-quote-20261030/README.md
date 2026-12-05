# Original manager retail quote — 30 October 2026

Bounded shared implementation for #25 / LF-ORDER-02 / OWN-06, with UI under #40
and production integration obligations under #51/#59. This is not Feature completion.

## Implemented and reviewed

- Separate `sales.order.manager-quote` v1 read, with the same current Master
  target-bound `ORDER_REASSIGN/PERFORM` authority and genuine existing order/source
  joins. Existing manager-review v1, unsupported manager-review v2 and owner reads
  remain unchanged. Dynamic Android/commerce installation rosters include the read.
- Actual original creator and complete stored pricing snapshot; strict target,
  snapshot identity, revision, currency, totals, line/portion/quantity and posted
  component joins. No fresh catalog, repricing, command, schema change or mutation.
- Common gateway/controller/UI displays original unit prices, net amounts, tax
  policy/revision/rate/inclusion, charges, discount decisions and exact allocations.
  Long ratios retain separately labeled complete numerator/denominator fields;
  already-discounted postings are not deducted again. Nested display lists are
  copied into accepted snapshots. Private lifetime and read-only guards remain. A coherent unresolved original may clear only a manager read selection; the original operation and every owner/mutation guard remain unchanged.
- Separate source review corrected a missing snapshot-ID join and a rational/text
  bound mismatch, then accepted the final source and actual installation rosters.

[Behavior contract](../../contracts/LOCAL-MANAGER-ORIGINAL-QUOTE-v1.md) ·
[Source](../../../../apps/pos/adapters/sales-store/src/commonMain/kotlin/com/ukkera/pos/sales/store/LocalManagerOriginalQuote.kt) ·
[Gateway](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalManagerOrderWorkflow.kt) ·
[Frozen independent cases](../../freezes/manager-original-quote/cases-v1.json) ·
[Frozen inputs and dimensional units](../../freezes/manager-original-quote/fixtures-v1.json).

## Actual verification

The corrected final run used the following command from the POS Gradle root:

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.manageroriginalquotev1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.managerorderpresentation.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.managerorderreviewv1.*' \
  :ui:app:jvmTest --tests '*UkkeraRuntimeTest' --tests '*TrainingAndLocaleTest' \
  --tests '*FoodSourceContinuityControllerTest' \
  --tests 'com.ukkera.pos.app.independent.sessionpresentationv1.*' \
  --tests 'com.ukkera.pos.app.independent.sessionnoaccessv1.*' \
  --tests 'com.ukkera.pos.app.independent.routerestorationv1.*' \
  :apps:android:compileLocalTestingKotlin :apps:desktop:compileKotlin \
  --offline --console=plain
```

**Exit 0, 1m15s: 106 methods passed, zero failures/errors/skips.**
This comprises **18 new independent controlled slices** and **88 unchanged
regressions** (50 gateway and 38 UI/runtime/session). [Exact current method results
and XML timestamps](METHOD-RESULTS.csv). The affected shared Android UI compilation
executed; Android entry, gateway and Desktop compilation were compatible/up-to-date.
JVM production compilation executed in the preceding failed test run and was
compatible/up-to-date in the corrected run; production inputs did not change
between them. No APK packaging, installed/native Android, Apple linking/runtime,
actual persistence or admitted RPC result is claimed.

Separate source/harness review accepted the identity/currency/long-ratio bindings
and narrow original-preserving manager clear. The initial run recorded **67 PASS /
1 FAIL** across 68 gateway methods. The failed assertion required the wrong
exception representation for a rejected *stored-source join*: that path returns
`LocalSalesSourceUnavailable` (`IllegalStateException`), whereas corrupted reply
codecs return `IllegalArgumentException`. Only the wiring type was corrected;
frozen refusal, inputs, numeric outcomes and response-codec assertions remain
unchanged. The initial failure is retained, not relabelled as passing.

Earlier 3m58s compilation and 88-regression results are preserved in
[the earlier regression record](REGRESSIONS.csv). They precede the manager-clear
correction and are not used to verify that changed controller.

The unchanged independent v1 design contains **30 whole cases**: 22 controlled,
six genuine production-integration and two installed/native UI cases. **No whole
case is complete.** [Case/partial-assertion map and remaining gaps](CASE-STATUS.csv).
Passing slices cover F-EX stored economics (net reduction 1200, payable reduction
1368, final payable 12312 minor EGP), F-SCALE exact dimensions/large revisions,
strict/refused selectors and sources, installed-key selection, no fallback,
read-only navigation, explicit currency, late attachment retirement and a direct
long-ratio helper. They do not establish all variants or actual native facts.

## Retained limits and next obligations

- Complete responses exceeding 65,536 bytes fail closed, without truncation or
  fallback. A valid large complete-response fixture and exact byte boundaries
  remain unbound; broad cart capacity is not established by small quotes.
- Required genuine current Master/SQLite/original source joins, current permission/
  session/device revocation, restart, no effects and admitted local RPC checks
  remain unverified. Official P2pKit rc8 now supplies an upstream application-session mechanism;
  POS #48/#49/#50 qualification, native admission and protected integration remain
  separate-device dependencies. Upstream Issue closure is not POS acceptance;
  no POS library fork.
- Original human-readable item/variant/modifier selections, prior collectors,
  native cash custody, unknown payment facts and reason-bearing audited manager
  reassignment remain incomplete. Creator identity is not full ownership history.
- Installed English/Arabic/RTL and native platform behavior remain unverified.
  [The retained Android boot diagnosis](../native-retail-baseline-host-20261030/RUNTIME.md)
  establishes no application assertion result. No unchanged emulator retry ran.
- No Feature closed, owner-ready candidate or product acceptance is claimed.
  Manual acceptance remains #61; central implementation and verification remain held.
