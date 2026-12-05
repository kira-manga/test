# Native opening supplier refusal — 30 October 2026

Bounded production-persistence fixture for #59/#51, related #18/#42/#55/#43.
Development is incomplete; owner acceptance remains separate in #61. Central
implementation and verification remain held.

## Source and reviewed binding

Application base: `0663ca23050f86c439748eeee16e559e907a2b3f`. The containing
commit adds the three dedicated [Android instrumentation sources](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/openingobligation/)
and two [assets](../../../../apps/pos/apps/android/src/androidTest/assets/opening-obligation/).
No production code, schema, wire contract or official SDK changed in this increment.

Separate source/harness review found no concrete authority, API-wiring, cleanup or
frozen-expectation blocker. The fixture requires:

- Genuine company/head/original installation and native Master composition. The
  founding account has no business grants and never signs in.
- A distinct, genuinely head-approved/provisioned employee, original Applied
  lookup, confirmed native close and ordinary cold admission before fresh sign-in.
- Exactly three employee grants: target-bound `PURCHASING_APPROVE/PERFORM` with
  a finite **125075 EGP minor** ceiling, purchasing read and inventory-cost read.
- The unchanged frozen A document: source `synthetic-opening-migration/source-0007`,
  reference ` 0007 / OCT-26 `, date `2026-09-30`, amount **125075 EGP minor** and
  original terms. Actual native coordinates are observed separately; document
  bytes are not rewritten to match generated installation identities.
- A protected read establishing absent S1, AVAILABLE/empty opening projections,
  exactly one original command returning a genuine noncommitted refusal, then
  actual logout/confirmed close/reopen/fresh authentication and lookup of only
  the retained original identity. Original result bytes, actor, operation, epoch,
  sequence and recording time must remain identical.

Unknown acquisition, authentication, dispatch, read, revocation or close fails
without resetting the original fixture. Cleanup still drains owned resources if
intent retention fails; an uncertain close is not retried. Secrets are cleared.
The test intent is bookkeeping, not the production journal or proof of crash recovery.

## Actual verification

```sh
./gradlew :apps:android:compileLocalTestingAndroidTestKotlin \
  :apps:android:assembleLocalTesting :apps:android:assembleLocalTestingAndroidTest \
  --offline --console=plain
```

**Exit 0 in 116 seconds.** Instrumentation Kotlin compilation and both APK
assemblies executed. Production and application-entry compilation were compatible/
up-to-date against the application base; the pair includes that newer integrated
source rather than retroactively extending the earlier artifact's evidence.
No unit or instrumentation method executed in this packaging checkpoint.

Actual Android tools verified valid matching single signers, isolated app/test
packages, the expected AndroidJUnitRunner target and a nondebuggable application.
Both packaged opening assets are byte-identical to their frozen sources. A is
777 UTF-8 bytes, including its final newline. [Artifact identity](ARTIFACTS.json)
and [assertion/whole-case status](RESULTS.csv) are separate from runtime evidence.

**Native runtime: NOT_RUN/BLOCKED.** No eligible running target was established.
The earlier software-emulator attempt did not complete boot; no installation or
POS operation ran. Its watchdog diagnosis is [retained separately](../native-historical-recipient-prefix-20261030/RUNTIME.md).
That historical launch is not an execution of this newer source or APK pair.

## Execution on an eligible synthetic target

Build/install the matching pair using [normal instructions](../../../../docs/pos/BUILDING.md).
Use a dedicated disposable nondebuggable testing installation on API31+, with no
concurrent Activity/branch service and no real business data. Select the supported
protection explicitly; hardware profiles require actual qualifying hardware.

```sh
adb -s "$TEST_DEVICE" shell am instrument -w -r \
  -e class com.ukkera.pos.android.openingobligation.NativeOpeningSupplierObligationRefusalTest \
  -e syntheticOpeningObligation true -e keyProtection OS_ISOLATED \
  com.ukkera.pos.local.testing.test/androidx.test.runner.AndroidJUnitRunner
```

Do not invoke the entire instrumentation suite on a shared original installation:
the fixtures require separate original synthetic state. Inspect retained uncertain
intent rather than replacing it or treating another invocation as safe recovery.

## Remaining obligations

- ODI-016: only absent-S1 nonposting and protected empty opening projections are
  wired. Other invalid input/relationship variants, corrective installed UI and
  independent complete zero-effect observations remain unbound.
- ODI-006/014: this negative refusal exercises retained identity and fresh-session
  recovery, **not** their committed/pending positive A prerequisite. Normal native
  close/reopen is not process termination, power loss or device replacement.
- All **22 whole ODI cases, ten ODA obligations and supplementary variants remain
  NOT_RUN**. Positive posting, independently inspected full stock/money/Z/audit/
  journal/outbox/evidence state, concurrency/faults, actual admitted RPC, installed
  UI, backup restoration and all other native/platform variants remain unverified.

No Feature closure, owner-ready prototype, complete local system or product
acceptance is claimed. Frozen [cases and original inputs](../../freezes/opening-supplier-obligation/README.md)
are unchanged.
