# Shared recipient refresh — 30 October 2026

Bounded implementation for [#50](https://github.com/ukkera/kmp-apps/issues/50)
and verification [#42](https://github.com/ukkera/kmp-apps/issues/42). Development
remains incomplete; owner/device acceptance is separate in #61.

## Implementation

The common controller retires an unstaged recipient editor's old discovery cursor,
then reviews from the exact original order/revision root through the fresh terminal
continuation. It preserves the originally selected employee and created handoff ID,
never selects a replacement/default, and rebinds only after the chain completes.
The selected row comes from an actual accepted page, not a fabricated merged page.

Every supplemental reply is checked on the current attachment/navigation ticket.
Changed business revision, original parent/form mismatch, duplicate actors/cursors,
missing selected employee and refused sources leave the editor inactive. Source
refusal clears page metadata as well as the form. Finite traversal permits at most
128 pages; exhaustion explicitly reports capacity required before requesting page
129, never truncated success. Larger-directory continuation remains an outstanding
capacity limitation, not a business scope removal.

The production gateway now accepts contract-valid empty continuing recipient pages
and does not assume visible ordering or that the cursor equals the last visible
recipient. Other food pagination paths are unchanged. Master-side current requester,
recipient, session, device, order/version and financial eligibility checks are
unchanged and remain authoritative. No wire/schema, native adapter or central
service changed. Staged/unknown original bodies and identities are not rebased.

## Evidence and limits

Separate source review accepted the bounded correction. Separate harness review
accepted standard owned ViewModelProvider wiring and observations covering both
retired and replacement ports. The independently frozen inputs and expected
outcomes were not changed.

**Source binding:** base revision `2e26c85a34bee9e181d1b3d87ec105a771f88664`
plus the production and test changes in the commit containing this record.
Production/test inputs were unchanged after the successful run.

**Executed on the production/test sources in this checkpoint:**

- **Two controller methods / three controlled schedules passed:** original P moves
  from a later page to the fresh root, traversal crosses an empty continuing page
  before terminal restoration; missing P cannot be replaced by an equal-label
  employee; supplemental denial after early P cannot restore an editable form.
- **One gateway method / one controlled schedule passed:** the public endpoint
  workflow gateway and real version-2 codecs accept unordered recipients and
  preserve empty-page continuation, following returned selectors to all 21 fixture
  IDs. The journal rejects any data/write attempt; discovery emits no mutation or
  business lookup.
- **56 unchanged common navigation/runtime/session methods passed.** Together,
  the selected UI run had 58 methods and the gateway run had one, with zero
  failures/errors/skips. Counts do not represent whole original scenarios.
- The same normal Gradle checkpoint completed successfully: gateway
  `compileAndroidMain`, Android `compileLocalTestingKotlin` and Desktop
  `compileKotlin` executed. This is compilation, not an assembled/installed APK,
  Apple build or native runtime acceptance.

[Assertion/result mapping](RESULTS.csv),
[controller harness](../../../../apps/pos/ui/app/src/commonTest/kotlin/com/ukkera/pos/app/FoodSourceContinuityControllerTest.kt)
and [gateway harness](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/foodsourcecontinuityv1/FoodSourceContinuityGatewayTest.kt).

The normal command selected these FOOD classes plus unchanged common navigation,
runtime, locale and session assertion classes:

```sh
./gradlew :ui:app:jvmTest --tests '*FoodSourceContinuityControllerTest' \
  --tests '*AppNavigatorTest' --tests '*UkkeraRuntimeTest' --tests '*TrainingAndLocaleTest' \
  --tests '*RouteRestorationRuntimeFrozenSlicesTest' --tests '*SessionRuntimeFrozenNoAccessSlicesTest' \
  --tests '*SessionRuntimeFrozenPolicySlicesTest' --tests '*SessionSensitivePresentationFrozenSlicesTest' \
  --tests '*FrozenOriginalPaymentRecoverySliceTest' \
  :adapters:app-gateway:jvmTest --tests '*FoodSourceContinuityGatewayTest' \
  :adapters:app-gateway:compileAndroidMain :apps:android:compileLocalTestingKotlin \
  :apps:desktop:compileKotlin --offline --console=plain
```

Controlled current/session/read/stage replies are not genuine Master authorization,
renewal, device admission, durable staging, business effects, SQLite or admitted RPC.
The successful explicit client submission returns a controlled Unresolved reply;
it does not establish a durable offer or owner transition. Initial test compilation
and lifecycle setup failures are retained. Corrections added explicit query-list
types, used the ordinary owned ViewModelProvider and observed the retired port;
no assertion was removed or weakened. An interrupted compilation attempt is not
counted as a pass. The build was resumed normally, without one-use source copies.

The branch revision covers business state, not a snapshot of all protected employee
account/policy rows. Every source read uses current authorization; the selected
employee is last-observed eligible at its page. A later security change must still
be rejected by the Master at mutation, even if the client missed notification.
This implementation does not claim directory-wide security snapshot isolation.

The [independent seven-case freeze](../../freezes/shared-food-source-continuity-v1/README.md)
is unchanged. Every whole case remains NOT_RUN. The focused freeze's ordinary-offer reason and exact single-commercial-line
representation remain unbound. Original OWN-06 requires reason for **manager
reassignment**; the cited originals do not establish a universally mandatory
ordinary-offer reason or exactly one persisted line for two servings. Do not add
those semantics merely to satisfy an unbound fixture. Reconcile separately while
preserving this freeze. Required quantity editing, notes, exact economics and
per-portion preparation remain required; their complete menu binding and native
session-rotation/production persistence/RPC/restart fixtures are still missing.
Do not replace those exact frozen expectations with different inputs or count
controlled client/controller observations as those results. No owner-ready APK,
Apple integration or full Feature completion is established. Central work remains held.
