# Shared original supplier lookup — 5 November 2026

Scope: #21/#50; production integration #59; deferred device execution #63.
Source: the commit containing this record, following `d0d66805`. Earlier results
in [the supplier RPC record](../supplier-rpc-workflow-20261104/README.md) remain
source-specific history, not verification of this change.

## Implemented and reviewed

- Shared Purchasing exposes **Original operation ID** and **Look up original
  result**, including already-acknowledged originals. The current protected gateway
  supplies the validated original action; this is presentation metadata, not
  authority and not a persisted or RPC-format change.
- Lookup neither stages nor submits a command and never acknowledges automatically.
  A selected unresolved/unacknowledged original or form cannot be displaced. Other
  journal originals remain intact. Failed or malformed reads do not invent pending
  business operations, and an earlier result cannot satisfy a newly requested read.
- Original identity, profile, current lifetime and typed-result checks precede
  display. Explicit ACK uses the existing current-session path. Retirement clears
  lookup input and prevents late replies from restoring private presentation.
- Review found that supplier result presentation previously did not require a
  durable client-journal `remember` result. Create/update now require it in both
  full and supplier-only gateways; failure returns `STORAGE_UNCERTAIN` before
  presentation. The original Master outcome is not undone, retried or acknowledged.

The shared source correction was separately reviewed and accepted. Frozen
[SAOL-01–08](../../designs/supplier-acknowledged-original-lookup-v1/cases.md)
expectations are unchanged. The supporting tests below do not execute the whole
genuine-authority/durable-failure/native/RPC profiles.

## Automated results

**38 selected UI JVM methods passed**, with zero failures, errors or skips:

| Class | Passed methods |
|---|---:|
| `SupplierOriginalLookupControllerSupportingTest` | 14 |
| `FoodTableAssignmentRpcV1ControllerSupportingTest` | 5 |
| `RetailCustomerReceiptFrozenControllerAckTest` | 4 |
| `Pay10PaymentCorrectionUiControllerTest` | 13 |
| `FoodSourceContinuityControllerTest` | 2 |

```sh
./gradlew :ui:app:jvmTest \
  --tests '*supplieroriginallookupv1.*' \
  --tests '*FoodTableAssignmentRpcV1ControllerSupportingTest*' \
  --tests '*RetailCustomerReceiptFrozenControllerAckTest*' \
  --tests '*Pay10PaymentCorrectionUiControllerTest*' \
  --tests '*FoodSourceContinuityControllerTest*' --console=plain
```

These run the actual common controller/runtime with controlled gateways. They
cover original selection, refusal/malformed responses, currentness/denial,
form/uncertainty preservation, explicit ACK and late-response cleanup. They do not
prove rendered Android behavior, Master release-time authorization or persistence.

**57 selected gateway JVM methods passed**, with zero failures, errors or skips:

| Class | Passed methods |
|---|---:|
| `SupplierRpcGatewaySupportingTest` | 32 |
| `WarehouseRpcV1ProtocolSupportingTest` | 6 |
| `WarehouseRpcV1ConfigurationBoundarySupportingTest` | 6 |
| `WarehouseRpcV1GatewaySupportingTest` | 13 |

```sh
./gradlew :adapters:app-gateway:jvmTest \
  --tests '*supplierrpcworkflow.*' \
  --tests '*warehouserpcworkflowv1.*' --console=plain
```

The supplier additions exercise create/update, full/supplier-only composition,
failed/unknown retention and explicit recovery across 16 controlled allocations.
They check that archived originals remain intact and no automatic mutation or ACK
is introduced. These are real shared gateways with controlled ports, not native
storage failures, Master effects, Room transactions or admitted RPC execution.

**Total: 95 focused JVM methods passed.** Affected Android compilation was
interrupted before completion; no successful Android compilation is established.

## Native supplier integration harness

The [Android harness](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/nativesupplierworkflowv1/)
is wired to genuine founding/installation, an issued employee session, shared
Purchasing controls, native journals, protected supplier reads and close/reopen.
Its source review was accepted; compilation and runtime execution remain pending.
The host activity is nonexported and exists only in the `localTesting` variant.

The frozen [NSUP specification](../../designs/native-supplier-workflow-v1/README.md)
and [continuation clarification](../../designs/native-supplier-workflow-v1/continuation-clarification-v2.md)
remain unchanged. Even a successful bounded harness run would **not qualify whole
NSUP-01**: its saved-revision refusal uses explicit synthetic input at the public
gateway boundary; some required setup fields lack public inputs; setup-result
delivery ACK is unspecified; exhaustive native secret scanning and installed
launcher/RPC profiles are not exercised. No native test has run on this change.

## Remaining verification

- Complete affected Android compilation before claiming Android compatibility.
- Execute the supported native assertions in #63, retaining whole-case gaps.
- Finish genuine non-device persistence/current-authority/admitted-RPC integration
  in #59; device deferral does not replace those development obligations.

No new APK, installed run, whole supplier-workflow pass or purchasing completion
is established. Central implementation and verification remain held.
