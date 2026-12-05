# Native Android retail fixture preparation — 30 October 2026

**#59 / #51 prerequisite; no complete business scenario or Feature accepted.**

## Integrated source and review

Three Android instrumentation-source helpers under
`apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/retailhandoffhistoryv1/`:

- `NativeRetailFixturePlan`: explicit synthetic inputs and stable request identifiers;
  native company, key, installation and session identifiers are actual returned values.
- `NativeRetailFixturePreparation`: invokes actual native setup and protected
  catalog/stock/cash/order APIs; does not receive substitute masters or verifiers.
- `NativeRetailFixtureCheckpoint`: retains actual requests, replies, identity,
  phase and closure observations **in memory**, without passwords or bearer tokens.

The Android test source set targets the existing isolated, nondebuggable
`localTesting` application and depends on the actual catalog-store API exports.
No application workflow, database schema, RPC contract or P2pKit source changed.
The helper has no `@Test` or automatic provisioning entry point. Its presence
is not evidence that a native fixture has been provisioned or tests executed.

Separate bounded source review accepted the native API/authority/lifecycle and
baseline wiring. Review corrected nonreturned authentication/logout/dispatch:
retain the original attempt, mark HELD / CALL_DID_NOT_RETURN, rethrow the actual
exception/cancellation and refuse another operation. Unconfirmed revocation and
failed native closure remain unresolved; cleanup remains available. Custom-account
approval policies compare their actual fields, not object identity.

## Preparation boundary

The independent [ordinary retail handoff freeze](../../freezes/retail-handoff-history-v1/README.md)
remains authoritative. This helper prepares only its baseline, stopping before
Offer/Cancel/Accept or historical-observer activation:

| Requested synthetic baseline | Required amount/state; runtime NOT_RUN |
|---|---|
| Released stock | 10 units, EGP20/unit cost, EGP200 carrying value |
| A's own counted drawer | EGP1000 |
| B's own counted drawer | EGP500 |
| Unpaid normalized order R | Two units at EGP100, EGP200 payable; A owner, no collection/sale/handoff |

1. Retain one isolated synthetic plan/namespace and original intent. Call
   `prepareAllocation` with caller-owned installer/head secrets. It uses native
   company/head founding, original branch allocation and target preparation;
   the PREPARATION context must actually close before an existing-only reopen.
2. Call `installOriginal` for the original installation-only master. Only an
   actual original ACK_PENDING permits explicit `resumeOriginalAcknowledgement`.
   Original ACK and actual master close are required before the operational reopen.
3. `openBaselineSources` uses the actual common-composed Android operational
   opener, native B enrollment and native company-signed SKU publication/verification.
4. Sign in A for setup and A's own opening. For each command, retain the exact
   immutable `prepareNextCommand` result before `dispatchPrepared`. The helper
   invokes real configuration, normalized opening-stock and cash/order services.
5. Actually sign A out before B's own opening; actually sign B out before A
   creates R. `requiredActorForNextCommand` identifies the next required employee.
6. `verifyBCashAndClose` signs A out, authenticates B anew, observes B's own cash
   and requires actual native master close. Always call `close` in the host's
   `finally`; clear caller-owned password buffers and keep credentials out of records.

Names/logins, COUNTER activity, zero operational tax and finite session settings
are explicit synthetic construction inputs, not new business requirements. No
accepting crypto/history defaults, SQL seeding or invented native outcomes are used.

## Verification

Verified on the containing commit’s three helpers and Android test-source
configuration over `121f5957565a81eb078176fed02f733c85496594`, using JDK 21 and
the ordinary project Gradle wrapper:

```sh
# From apps/pos
./gradlew :apps:android:compileLocalTestingAndroidTestKotlin --console=plain
```

**Exit 0; instrumentation Kotlin compilation executed.** Production Android
Kotlin dependencies and localTesting application Kotlin were up to date against
the preceding successful compilation. Manifest/resource/test-source integration
also executed. One redundant exhaustive-`when` warning is nonblocking.

No JUnit, instrumentation/device, native provisioning, signing, installation,
restart or business acceptance ran. This is compilation plus bounded source
review, not passing integration tests. The unchanged independent expectations
are not modified or reclassified by this result.


## Still required

- A genuine eligible Android Application: API31+, unlocked credential-protected
  storage and the original package/UID/signing identity under nondebuggable flags.
  These are existing application runtime constraints, not requirements on a build machine.
- An executable independently specified instrumentation host and actual native
  provisioning. No connected Android target was present at this checkpoint;
  eligibility, setup, stock/drawer/R behavior and failure cuts were **NOT_RUN**.
- Host-owned durable intent/recovery integration: the helper's record is not
  crash-durable and cannot qualify process termination/restart, lost replies or retry.
- Reviewed actual historical observer/Offer/Cancel/Accept wiring and all original
  current-authorization, source/resource, persistence, duplicate/concurrency,
  cancellation, revocation, corruption and restart assertions.
- All **15 whole handoff-history cases remain NOT_RUN**. Source review/compilation
  does not satisfy their assertions or the original 141-scenario acceptance scope.
- Same-device native preparation does not depend on P2pKit. Separate-device
  admitted RPC still needs suitable official behavior under #48/upstream #528,
  genuine POS admission/session transport and actual execution; no POS library fork.

No installable current APK, owner-ready local system, Feature closure, product
acceptance or central authorization is established. Owner testing remains #61;
central implementation and verification stay held.
