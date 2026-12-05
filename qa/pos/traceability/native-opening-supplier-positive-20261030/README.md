# Native positive opening supplier fixture — 30 October 2026

Bounded #59/#51 production-persistence fixture supporting #18. **Packaged, not
native-executed; development incomplete.** Manual acceptance stays #61 and central
implementation/verification remains held.

## Integrated binding and review

The containing commit extends [the existing native fixture](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/openingobligation/)
with a separate positive test and input plan. Application source remains
`0663ca23050f86c439748eeee16e559e907a2b3f`; the previous refusal fixture is
`c57eefed4b5fd557817f69d0cd1e26f4471a2e36`. Production code, schema and SDK are
unchanged in this fixture increment. Separate source/harness review found no
concrete authority, API, original-input or cleanup blocker. Negative flow/default
three grants and frozen assets remain unchanged.

The positive test requires genuine original company/head/branch installation,
zero-grant founder who never signs in, distinct enrolled employee, ordinary cold
history admission and fresh authentication. The employee receives only the original
three grants plus target-S1 `SUPPLIER_ADMINISTRATION/ADMINISTER`.

One real supplier configuration precedes a protected active-S1 read. Final A uses
that observed **storage generation 1**, not the configuration result's domain
revision 0. It is retained before dispatch. Confirmed close/reopen and fresh
employee authentication must admit the real supplier history before one A posting.
By-ID, supplier-list and branch-list reads must match the frozen documentary A,
amount and Master-derived provenance. Another confirmed close/reopen/fresh sign-in
then permits only the original-result lookup and unchanged readback, not a new
command or business identity.

A remains **125075 EGP minor**, date `2026-09-30`, reference ` 0007 / OCT-26 `,
source `synthetic-opening-migration/source-0007`, original terms and 777 UTF-8
bytes including final newline. Generated native scope is observed separately;
document bytes are never rewritten. Uncertain acquisition, authentication,
dispatch, retention, revocation or close fails without resetting original intent.

## Actual verification

```sh
./gradlew :apps:android:compileLocalTestingAndroidTestKotlin \
  :apps:android:assembleLocalTestingAndroidTest --offline --console=plain
```

**Exit 0 in 46.3 seconds.** Instrumentation Kotlin compilation and signed test
assembly executed. The compatible signed application was reused **byte-identical**
to the previous checkpoint; no full application rebuild was needed. No unit or
instrumentation method executed. Actual Android tools verified valid matching
single signers, isolated packages/runner, nondebuggable application and byte-equal
frozen opening assets. [Exact artifact identities](ARTIFACTS.json).

**Native assertions: NOT_RUN/BLOCKED.** No eligible running API31+ target was
established. [The earlier OS boot failure](../native-historical-recipient-prefix-20261030/RUNTIME.md)
is not a run of this newer pair. A retained test intent is bookkeeping, not a
production journal or process-loss recovery proof.

## Eligible synthetic invocation

Use [normal signing/build instructions](../../../../docs/pos/BUILDING.md), install
the matching app/test pair on its own disposable nondebuggable synthetic original
installation, and avoid concurrent Activity/branch-service owners. Protection
must be selected explicitly; hardware profiles require qualifying capabilities.

```sh
adb -s "$TEST_DEVICE" shell am instrument -w -r \
  -e class com.ukkera.pos.android.openingobligation.NativePositiveOpeningSupplierObligationTest \
  -e syntheticOpeningObligation true -e syntheticPositiveOpeningObligation true \
  -e keyProtection OS_ISOLATED \
  com.ukkera.pos.local.testing.test/androidx.test.runner.AndroidJUnitRunner
```

## Remaining verification

Only bounded native parts of ODI-001/003/006/014 are wired. All **22 whole ODI**
and **ten ODA** remain NOT_RUN. Protected readback is not independent complete
stock/money/Z/audit/journal/outbox/evidence inspection. Matching-delivery retry,
semantic conflicts, concurrent revocation, lost responses, process kill/power loss,
backup restore, admitted LAN RPC, installed UI and other platforms remain
unverified. No Feature closure, owner-ready prototype or product acceptance is
claimed; [frozen expectations](../../freezes/opening-supplier-obligation/README.md)
are unchanged.
