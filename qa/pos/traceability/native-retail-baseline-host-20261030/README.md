# Executable native retail baseline — 30 October 2026

**#59 / #51 prerequisite, not a complete business scenario or Feature.**

`NativeRetailBaselineTest` is a standard AndroidJUnit4 instrumentation host in
`apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/retailhandoffhistoryv1/`.
It invokes the preceding genuine [native preparation](../native-retail-preparation-20261030/README.md),
not mocked services, SQL seeding or replacement security/history verifiers. It
loads the unchanged [frozen v1 fixture](../../freezes/retail-handoff-history-v1/fixtures-v1.json)
directly as test assets. No application workflow, wire contract, schema or P2pKit
source changed.

## Bound assertions and limits

The host requires explicit synthetic-data invocation and a selected protection
profile on the isolated, nondebuggable `com.ukkera.pos.local.testing` application.
Native package/UID/signature, storage, authority and lifecycle checks remain intact.
`OS_ISOLATED` is an explicitly selected supported profile, never fallback from
failed TEE/StrongBox checks. No Activity or branch foreground service is launched.

Actual native allocation binds A/branch identifiers. The test performs original
installation/ACK/close and operational reopen, native B enrollment/company signing,
protected catalog/stock/cash/order dispatch, separate A/B authentication and logout,
and independent protected baseline reads:

- R: two units at EGP100, EGP200 payable, A owner; no collection, sale or handoff.
- Stock: ten available units, zero reservation, EGP200 carrying value; quantity and
  cost projections remain unchanged by creating R.
- Own drawers: A EGP1000 and B EGP500, original custodians, total EGP1500.
- Every prepared baseline command requires an actual nonreplayed committed reply.
  Final checks require the helper's delivered native handles to close.

Separate source/harness review accepted the bounded wiring after correction:
failed acquisition/dispatch never certifies native closure from a cleanup Boolean.
`cleanupReportedClosed` records only the actual helper return;
`nativeCloseConfirmed` remains **unknown on failure**. Failed/unknown work stays
HELD. Original exceptions are preserved, cleanup failures are suppressed onto the
original failure, and credential buffers are destroyed.

A small namespace/operation-identity/digest/status file is retained before native
setup/dispatch and refuses replacement on another invocation. Exact requests and
returned native objects remain **in memory**. The file has no credentials, request
payloads or complete recovery plan; it is not a production journal, replay/import
capability or complete crash-durable fixture. Ephemeral test credentials are not
owner test accounts. Never automatically reset retained native state after failure.

[Assertion bindings and whole-case status](TEST-MAP.csv) are separate. The host
covers baseline prerequisites only: all **15 whole RHH cases remain NOT_RUN**,
including Offer/Cancel/Accept, complete original history, duplicate/conflict,
revocation, concurrency, lost-response, actual process restart and restoration.
No installed UI, separate-device admitted RPC, Apple/Windows or physical hardware
acceptance is inferred. Original 141-scenario coverage is not replaced by this host.

## Verification

- Initial `:apps:android:compileLocalTestingAndroidTestKotlin`: **exit 0**, test Kotlin
  compilation executed over `af8dc9c98899dd7761d79798f27a06af5dfe4bd8` plus this host/configuration.
- Final corrected `:apps:android:assembleLocalTesting` and
  `:apps:android:assembleLocalTestingAndroidTest`: **exit 0**; test Kotlin compilation,
  application/test APK packaging and signing executed. Standard local Gradle JVM
  configuration was used. The containing commit retains the tested source/configuration.
- Actual Android build-tools signature verification: **both APKs valid, same single
  signer**; correct isolated application/test package identities and runner target,
  nondebuggable application, and byte-identical frozen fixture asset verified.
- Earlier offline dependency-cache failure and an interrupted assembly are retained
  as unsuccessful attempts, not relabelled as passing. Ordinary dependency download
  and local build configuration resolved the assembly; no library/source/security
  bypass or private key replacement was used.
- Native instrumentation/business assertions: **NOT_RUN**. An isolated API 31
  software target did not finish booting within the bounded attempt; neither APK
  was installed and no business operation started. The owned target was stopped.
  [Actual runtime attempt and limits](RUNTIME.md).

Use the ordinary [build and invocation instructions](../../../../docs/pos/BUILDING.md).
Keep private signing material and raw logs local. A compiled/signed APK pair is
not proof of a runnable complete POS or passing integration behavior. #61 owns
manual acceptance; central implementation and verification remain held.
