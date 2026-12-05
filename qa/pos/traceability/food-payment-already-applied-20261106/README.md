# FOOD AlreadyApplied original recovery — 6 November 2026

Owners: [#26](https://github.com/ukkera/kmp-apps/issues/26),
[#51](https://github.com/ukkera/kmp-apps/issues/51),
[#59](https://github.com/ukkera/kmp-apps/issues/59).
Production and supporting tests: [ae14a9a0](https://github.com/ukkera/kmp-apps/commit/ae14a9a0c4eb019335409187e89aa48bcfa25bef),
based on `e1c0f29327594fb1d511eb71c238358d228fc2e5`. Frozen expectations:
[FAA-001–012, version 1.0.0](../../designs/food-payment-already-applied-v1/cases.md).

## Implemented and reviewed

- A separate bounded native accessor selects the ordinary `sales.food.payment` /1
  `ApplyOriginal` rejection's actual BEFORE observations. It does not substitute
  today's application or an order-check source. Literal source DATA alone grants
  neither business qualification nor current access.
- Shared payment verification requires the exact APPLIED/ORIGINAL application,
  storage revision 2/domain revision 1, preceding successful Apply, Start and actual
  native raw original. The captured requirement, resources, result and five
  nonbusiness mutations must agree. No money, stock or physical action is replayed.
- The existing `FOOD_CASH_FINANCIAL` original-result provider uses that proof.
  Current `CASH_READ` and original-recovery access remain independent Master gates;
  `COLLECTION_ATTEST` is not added as a read permission.
- Shared cold recovery joins strictly earlier AlreadyApplied refusals before a
  later successful FOOD writer. Each refusal's source loans and authorization
  proof retire before replay continues; it cannot become a successful-writer loan.
  Full chronological coverage and the existing recovery bounds remain mandatory.

Review corrected complete-original memory accounting, the exact positive-source
census, and a prefix-replay defect that otherwise prevented reopening after a later
FOOD writer. Final source review found no remaining confirmed defect in these
changed paths. This is not a native runtime result.

No RPC wire, database schema, form1 journal or physical-record format changed.
The existing official P2pKit dependency is unchanged.

## Automated verification

The focused JDK 21 JVM batch passed **132 distinct methods**, with zero
failures/errors/skips: 18 new methods and 114 existing supporting checks.

| Module / selected coverage | Passed |
|---|---:|
| Database: new AlreadyApplied DATA | 9 |
| Database: FOOD refusal profile/admission | 18 |
| Database: cold history DATA/bounds and FOOD CASH original selection | 39 |
| Database: cash-closing compatibility | 18 |
| Sales: new AlreadyApplied source provider/verifier | 9 |
| Sales: financial RPC source/selection | 25 |
| Sales: FOOD refusal and cash custody | 14 |

Task/selector invocation from `apps/pos`:

```sh
./gradlew :core:database:jvmTest \
  --tests 'com.ukkera.pos.database.independent.foodpaymentalreadyappliedv1.*' \
  --tests 'com.ukkera.pos.database.independent.nativefoodcheckrefusal.*' \
  --tests 'com.ukkera.pos.database.independent.foodrejectionadmission.*' \
  --tests 'com.ukkera.pos.database.independent.coldoriginalstartv1.ColdFoodCashInertDataTest' \
  --tests 'com.ukkera.pos.database.coldhistory.*' \
  --tests 'com.ukkera.pos.database.CashClosingRejectionCandidateSlicesTest' \
  :adapters:sales-store:jvmTest \
  --tests 'com.ukkera.pos.sales.store.independent.foodpaymentalreadyappliedv1.*' \
  --tests 'com.ukkera.pos.sales.store.independent.foodcashfinancialrpcv1.*' \
  --tests 'com.ukkera.pos.sales.store.independent.nativefoodcheckrefusal.*' \
  --tests 'com.ukkera.pos.sales.store.independent.foodcashcustodyv1.*' --console=plain
```

Affected Android production compilation also passed:

```sh
./gradlew :apps:android:compileDebugKotlin --console=plain
```

This compiles the integrated production path, not the new native test fixture.
No APK packaging, installation or native execution was performed.

The two new classes contain nine database DATA checks and nine sales
provider/verifier checks. Their assertions cover closed identity/capsule syntax,
extra-effect rejection, missing or foreign source refusal, no current-row fallback,
missing earlier Apply/native provenance, and cancellation propagation. Positive
capsule construction is **unqualified DATA**, not successful original disclosure.
No whole FAA case is passed by these checks.

A preceding test-compilation attempt failed because the existing cash-closing
helper omitted the newer supplier enum. The helper required one exhaustive-enum correction
for supplier V2. Its fixed ten historical controls and all expected results are
unchanged; supplier V2 is explicitly outside that helper's original case set.

## Native FAA-F02 binding — 7 November 2026

The test-only follow-up binds selected **FAA-002** paid-unsent assertions to the
actual native backend, employee journal and original-only financial workflow.
[Source, opt-in, invocation and limits](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/nativefoodpaymentalreadyappliedv1/BINDING.md).
Production remains `ae14a9a0`; the fixture is in the commit adding this section.

- Genuine setup, explicit installation ACK, separate employee enrollment/login
  and signed catalog/activity/recipe publication establish EGP 300 coverage
  (receive 500/change 200), drawer A 1,300/B 700 and the frozen unsent bread/meat
  reservations. The older EGP 114 Café fixture is not substituted.
- Actual native Start, capture and import precede the first Apply. A separate
  Apply R is durably staged **while the original is PENDING**, submitted once
  after the first Apply, remembered and acknowledged as ordinary AlreadyApplied.
  The later successful empty FOOD draft W is deliberate setup for the R-before-W
  cold-prefix regression, not a supposedly write-free observation.
- Protected projections, exact original lookups, confirmed native close,
  existing-only reopen/fresh authentication and a closed read-only native census
  compare original money, reservations, identities and the absence of extra
  accounting/stock/kitchen/physical effects. The census grants no authority.

Source review corrected exception-safe independent cleanup and made the Q02
binding-DATA limitation explicit. Final review found no remaining confirmed defect
in the new fixture. The four packaged frozen assets exactly match version 1.0.0
and the pinned test constants; no expected outcome changed.

The following **compilation passed** on JDK 21:

```sh
./gradlew :apps:android-runtime-tests:compileLocalTestingKotlin --console=plain
```

**Native execution is NOT RUN.** No APK packaging, installation, emulator or
device operation was performed. The 132 earlier JVM results were not rerun and
do not verify native assertions. FAA-Q01–Q04, literal issued/movement identity
mapping, authority-negative, issued-stock, admitted-RPC/Receipt, crash/UI and
other-platform variants remain unqualified. Pre-staging R is observed binding
DATA, not an independent resolution of Q02 or a whole FAA/FFRC pass.

## Remaining development and verification

- Selected positive native source/disclosure, financial-conservation and orderly
  close/reopen assertions are now bound and compiled above, not executed.
  Complete current-authority, original-source/identity and failure-variant
  qualification and required non-device integration remain unfinished.
- Pending Apply and scalar Begin/Finalize refusals remain unavailable. Direct
  RETURN-stock ancestry with additional immutable observations also remains
  unavailable until its complete producer-derived auxiliary census is supported.
  Arbitrary extra sources or current-row rereads are not an acceptable substitute.
- Full Branch/physical/Restaurant presentation, the distributed fresh-CASH
  companion and genuine admitted-RPC integration remain unfinished. Upstream
  [P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543) separately holds
  acceptance-before-transport-Receipt qualification.
- Deferred platform/runtime cases remain [#63](https://github.com/ukkera/kmp-apps/issues/63);
  owner acceptance remains [#61](https://github.com/ukkera/kmp-apps/issues/61).
  Missing implementation and required non-device integration remain development
  work. FAA-Q01–Q04's unbound public-contract details are not guessed or passed.

No new APK, installed workflow, whole-case acceptance or Feature closure is claimed.
