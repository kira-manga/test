# Native journal before RPC Receipt — 18 November 2026

This qualifies the bounded integration deliverable [#106](https://github.com/ukkera/kmp-apps/issues/106),
on reviewed base `bc6542ad`. Production code is unchanged. The installed-application
delivery remains [the existing package set](../INSTALL-AND-TEST.md).

## Existing implementation reviewed

The official P2pKit `0.8.0-rc12` `callWithAcceptance` waits for its consumer, rechecks
cancellation/deadline and then sends the matching Receipt on that physical connection
generation. A failed or lost Receipt cannot invalidate an already retained result.
`LocalMasterClientRpcBridgeV1` verifies the offered host/request/procedure association
before invoking its consumer. `LocalEndpointWorkflowGateway.retainForTransportReceipt`
checks the typed original/result, requires journal `remember` to return `DURABLE`, and
rechecks current authority before returning. Application acknowledgement is separate.

Physical interactive exchanges likewise await their actual native consumer. The
original-retention procedure reports retention of native original evidence; it is
not an application result acknowledgement. No deadline, authority, journal format or
accepting fallback was changed during this qualification.

## Focused verification

Nineteen distinct methods passed, with zero failures, errors or skips:

- Eight unchanged frozen `Dra09OfficialRpcBridgeSupportingTest` methods exercise
  the actual official SDK and production bridge: exact association, acceptance,
  withholding, cancellation, currentness and same-original lookup.
- Eight unchanged frozen `DurableResultAcceptanceGatewaySupportingTest` methods
  exercise the production typed gateway consumer with the encrypted journal and a
  controlled accepting port, including failed retention and invalid results.
- Three new `NativeJournalRpcReceiptSupportingTest` methods join the official SDK
  and production bridge to `AndroidEncryptedClientIntentJournal`, the shared
  `ClientJournalFileCore` and real `DesktopClientJournalNative` file forces:
  durable exact result before Receipt; an exception after real manifest publication
  and force; and reply-waiter cancellation after storage but before acceptance returns.
  Failed/abandoned acceptance leaves the SDK result retained. Confirmed close and
  existing-only reopening preserve the same unacknowledged original/result. Recovery
  performs one lookup and never a second execute or a replacement operation.

The new expectations are [NJR v1.0.1](../../../qa/pos/native-journal-receipt-supporting-v1.json),
**Self-authored, NOT independent**, frozen before execution. Version 1.0.0 failed
supporting SDK-memory observations: the public counter also includes transport and
metadata allocations, so initial zero or identical totals across two calls cannot be
assumed. Its source, expectations and failures remain preserved. Version 1.0.1 follows
the unchanged DR-A09 observation: a retained result during suspended acceptance and
a decrease after completion, before the SDK's 30-second expiry and without concurrent
calls, memory pressure or reconnect. Native-storage and recovery expectations remain.

Commands, run separately against the same unchanged production source:

```sh
./gradlew :core:database:jvmTest --tests '*Dra09OfficialRpcBridgeSupportingTest' --tests '*NativeJournalRpcReceiptSupportingTest'
./gradlew :adapters:app-gateway:jvmTest --tests '*DurableResultAcceptanceGatewaySupportingTest' :core:database:jvmTest --tests '*NativeJournalRpcReceiptSupportingTest'
```

The first run passed the eight SDK methods and failed the three new observation
assumptions; the second passed all eleven selected gateway/native methods. This is
19 distinct passing methods across those runs, not one aggregate green run.

## Limits and next work

The SDK transport is the unchanged DR-A09 in-memory SPI. Trust, association, Master
reply and journal binding are controlled DATA. The current native file/AEAD/head and
write-ahead engine runs for real with persistent SOFTWARE keys and same-JVM
confirmed-close/existing-only reopening. This does not qualify business-ledger commit,
genuine admission, TCP, process death, power loss or OS hardware-key/device behavior.
The separately recorded genuine supplier TCP and financial restart evidence keeps
its own scope; it is not relabeled as this fault test.

Combined JVM regression is tracked in [#89](https://github.com/ukkera/kmp-apps/issues/89).
Physical-device and owner acceptance remain in their existing campaigns. No broader
Local Backend or product completion follows from closing #106.
