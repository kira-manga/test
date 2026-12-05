# Supplier-invoice capture RPC — 5 November 2026

Owners: [purchasing #21](https://github.com/ukkera/kmp-apps/issues/21),
[admitted RPC #49](https://github.com/ukkera/kmp-apps/issues/49),
[session continuity #50](https://github.com/ukkera/kmp-apps/issues/50),
[Android #55](https://github.com/ukkera/kmp-apps/issues/55) and
[production integration #59](https://github.com/ukkera/kmp-apps/issues/59).
Production source for the executed checks below:
[`1d3ae580`](https://github.com/ukkera/kmp-apps/commit/1d3ae58089f69061e66e6b4599644c7dc2f2367a).

**Source-reviewed; 18 domain and 8 RPC request-lifetime methods passed.** Shared
compilation is partial; the 46 gateway and 4 UI methods have not run. These
supporting results do not establish a working admitted RPC session, durable
restart behavior, Development Complete or a refreshed Android artifact. Earlier
55/95 supplier test results do not verify this increment. The subsequently added
native SIDC fixture below is **source-reviewed, uncompiled and NOT RUN**.

## Connected implementation

| Boundary | Source behavior |
|---|---|
| Fixed shared profile | `INVOICE_CAPTURE`; version-1 `pos.invoice-capture.read`, `.execute`, `.lookup` using the existing owned request carriers and call lifetime. |
| Command | Only `local.purchasing.invoice.record` version 2; no action approval or physical command. UI capture form version remains **1**, not command version 2. |
| Reads | `local.purchasing.invoice.read` V2 for invoices, `local.purchasing.read` V1 for existing orders, and `local.configuration.read` V1 for supplier/SKU references. Canonical typed bodies; no export or barcode scan. |
| Master originals | Exact canonical retained capture, actor/scope/operation/digest and installed disclosure provider. Current capture and recovery authorization remain required; completed capture is not prepared/evaluated again against current PO/catalog state. |
| Shared workspace | Invoices and existing PO context, actual supplier/SKU selection, capture, original lookup and explicit ACK. No receiving, approval, matching, credit, settlement, configuration mutation or physical controls. |
| Android attachment | Explicit LAN profile selection uses the shared directory client and independent device/employee custody choices. No alternative SDK or duplicated platform business logic. |
| Continuity | Incompatible saved operations produce unavailability, not filtered-empty success. Rejected retained physical continuations stay inert across transient deactivation/attachment retirement; no physical controller is activated or original identity replaced. |

Profile selection and UI hints are not authority. The Master still checks the
current employee, session, admitted device, activated policy and original ownership.
Capture retains an unmatched/unapproved supplier claim, not receipt, stock,
recognized payable or payment. The preceding
[capture V2 record](../supplier-invoice-capture-v2-20261105/README.md) retains the
domain/history implementation and its original evidence boundary.

Entry points, relative to `apps/pos`:

- `core/database/.../LocalMasterRpcBusinessAccess.kt`,
  `LocalMasterClientRpcBridgeV1.kt`, `AtomicMasterStore.kt`.
- `adapters/catalog-store/.../LocalPurchasingInvoiceCaptureCommandV2.kt`,
  `LocalPurchasingInvoiceCaptureReadsV2.kt`, `LocalPurchasingReads.kt`,
  `LocalConfigurationStore.kt`.
- `adapters/app-gateway/.../LocalInvoiceCaptureRpcMembership.kt`,
  `LocalEndpointWorkflowGateway.kt`, `LocalEndpointBranchGateway.kt`.
- `adapters/local-rpc/.../LocalRpcMasterSessionIngress.kt`,
  `LocalRpcRemoteDirectoryClient.kt`.
- `ui/app/.../LocalWorkflowController.kt`, shared navigation/setup/screens;
  `apps/android/.../AndroidLocalSetupNativeServices.kt`.

## Review and verification

Bounded source review checked the profile/body restrictions, current retained-result
authorization, exclusion of fresh financial/physical work, shared workspace and
Android mapping. Corrections before integration included the missing workspace
area mapping, obsolete page state preventing invoice/PO section switching, and
loss of an incompatible retained continuation across transient deactivation.
These are source-review findings, not executed test failures. The results below
separately identify completed compilation and executed supporting assertions.

Independent [RPC specification version 1](../../designs/supplier-invoice-capture-rpc-v1/README.md)
freezes **27 cases, ICR-01–ICR-27, all NOT RUN**. Its requirements, fixtures and
expected outcomes are not passing results. D1–D5 explicitly retain unresolved
public-contract/fixture bindings: limits and selectors, reference normalization,
qualified recovery after physical-session change, association edge states and
supported historical/result readers. These are not assumed security waivers.

### Executed checks on 1d3ae580

| Check | Actual result | Evidence boundary |
|---|---|---|
| `SupplierInvoiceCaptureV2FrozenExpectationTest` | **18 passed**, no failures/errors/skips | Actual claim quantities, amounts, literal references, optional associations and domain serialization. Partial SIDC/SIRD assertions only. |
| `BusinessRequestCleanupV2SupportingTest` and `BusinessRequestCustodyV2SupportingTest` | **8 passed**, no failures/errors/skips | Existing request borrowing, retirement, custody and cleanup regressions. Not an authenticated RPC exchange or transport Receipt result. |
| JVM compilation | Core security/database, inventory/catalog/sales domains, inventory-store, and local-rpc main/test compilation completed | Not a complete application build. The larger gateway/UI runs stopped before their test phases; no assertion result is inferred. |
| Capture gateway / earlier invoice / capture-RPC gateway | **46 NOT RUN** (23 + 16 + 7) | Required supporting checks remain pending. |
| Shared capture UI | **4 NOT RUN** | UI compilation did not complete. |
| Affected Android composition | **NOT RUN** | No new APK or native runtime result. |

The XML results belong to the identified source and the commands below. Interrupted
attempts are not successful builds; completed unchanged outputs were reused for
the successful RPC test run. Controlled gateway/UI checks cannot qualify genuine
Master authority, durable native/Room storage, admitted RPC or restart. Required
non-device integration remains development work in #59, not deferred acceptance.

### New supporting tests — NOT RUN

| Source | Methods | Bounded assertions |
|---|---:|---|
| [Gateway tests and fixture limits](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/supplierinvoicecapturerpcv1/README.md) | 7 | Restricted selectors/actions, exact C0/C1 body, explicit dispatch, preserved unresolved original, source-free lookup and controlled retention/ACK barriers. |
| [Shared UI tests](../../../../apps/pos/ui/app/src/commonTest/kotlin/com/ukkera/pos/app/independent/supplierinvoicecapturerpcv1/SupplierInvoiceCaptureRpcUiProfileSupportingTest.kt) | 4 | Restricted routes/sections, rejected foreign form and an incompatible unresolved UI original remaining inert across deactivation and retirement. |

All **11 methods are uncompiled and unexecuted**. They bind partial assertions
from ICR v1, not whole cases. Scripted callbacks and an in-memory journal cannot
establish actual permission, committed business effects, native storage or RPC.
The UI continuation fixture has no canonical claim or qualified recovery binding.
Source review checked API and frozen-input bindings; it is not a passing test.

Focused commands from `apps/pos`; domain and request-lifetime selections passed,
gateway/UI selections remain pending:

```sh
./gradlew :domain:inventory:jvmTest \
  --tests 'com.ukkera.pos.inventory.independent.supplierinvoicecapturev2.*'
./gradlew :adapters:app-gateway:jvmTest \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicecapturev2.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicediscrepancyv1.*' \
  --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicecapturerpcv1.*'
./gradlew :ui:app:jvmTest \
  --tests 'com.ukkera.pos.app.independent.supplierinvoicecapturerpcv1.*'
./gradlew :adapters:local-rpc:jvmTest \
  --tests 'com.ukkera.pos.rpc.independent.businesscleanup.*'
```

### Genuine integration prerequisites

- Current-schema JVM Master opening is not a ready fixture: `JvmMasterStore`
  and `JvmLocalMasterService` intentionally reject the legacy opener through
  `requireLegacyMasterRoomProfile`. Genuine native custody/history and the bound
  driver must be supplied through shared `RuntimeHistoryStartup`; changing a
  schema constant or using a detached Room builder does not grant that authority.
- Android's shared `NativeLocalFixtureOwner` now supplies the existing genuine
  setup, native client-journal and confirmed close/reopen lifecycle to both supplier
  fixtures. The invoice fixture supplies its own complete business baseline;
  neither the supplier-only nor retail baseline is substituted for it. This source
  wiring still requires compilation and execution as described below.
- ICR's logical `skuLiteral` and SKU-B `unitRevision=4` still need explicit field
  bindings. The [publication contract](../../contracts/LOCAL-CATALOG-UNIT-AUTHORITY.md)
  requires a visible-ASCII published SKU code, distinct from Unicode unit codes
  and supplier references. ICR does not explicitly map `skuLiteral` to that field;
  its Arabic value therefore establishes a conditional fixture conflict, not a
  verified application defect. The separately frozen
  [binding clarification v1.1](../../designs/supplier-invoice-capture-rpc-binding-v1.1/README.md)
  preserves these two unresolved questions. It binds the ASCII SKU-B literal,
  distinct carton rates/revisions and exact kg quantity only; it supplies neither
  an authenticated field for SKU-A's Arabic literal nor an owner for the kg-to-kg
  identity-use revision 4. Do not substitute values or claim a qualified ICR result.

### Native SIDC-02(b) fixture — source-reviewed, NOT RUN

[`NativeInvoiceCaptureTest`](../../../../apps/pos/apps/android/src/androidTest/kotlin/com/ukkera/pos/android/independent/nativesupplierinvoicecapturev1/NativeInvoiceCaptureTest.kt)
wires the no-PO `UNALLOCATED_MIXED` variant from the unchanged
[SIDC v1 freeze](../../designs/supplier-invoice-discrepancy-capture-v1/README.md).
It is included by the existing `:apps:android-runtime-tests` module; no alternate
application, database driver or accepting authority fixture is introduced.

- A separately enrolled fixture employee prepares actual signed catalog
  publications, active SKU/unit definitions, supplier, warehouse, opening stock,
  PO and cash drawer through production APIs. The capture employee retains only
  its declared capture/read/recovery grants, with no financial/receiving authority.
- The baseline asserts A = 100 EA / 100000 minor, B = 40 EA / 80000 minor,
  C = 10000 G / 40000 minor, drawer = 500000 minor, and PO-A = 24 EA / 24000
  minor. It retains the approved PO receiving **BASIS** separately from absent
  receipt-consumption facts. No null receipt field is relabelled a numeric zero.
- Explicit shared `BranchUiSession.workflows` input stages and submits B = 24 EA
  / 24000 minor plus C = 2500 G / 10000 minor, reference `000073-C/فاتورة`,
  without a PO, allocation, receipt, approval or payment. Actual operation identity,
  result and revisions are retained; no editor-generated input is claimed.
- Protected exact-ID reads check the complete claim. Confirmed native close,
  complete business-row census, normal history-admitted reopen and fresh employee
  login check the original result and unchanged stock, value, prices, PO and money.
  Census is supplementary observation, not a replacement history-admission proof.

Source review resolved journal ownership after acquisition failure, cleanup
self-suppression, discarded census-buffer disposal, the v1 aggregate/claim effect
layout, and header-only invoice-directory versus full-detail comparison. Original
supplier-case inputs/assertions and frozen SIDC/ICR expectations remain unchanged.
These are review findings, **not executed failures or passes**.

The single native method and changed supplier harness remain **uncompiled/unrun**.
No whole SIDC case, ICR case, admitted LAN RPC, Compose editor/keyboard flow,
interrupted BASE-setup recovery, new APK or owner acceptance is established.
Required non-device integration remains #59; device execution is separately #63.

When a suitable isolated synthetic Android installation is available, compile
the existing module with `./gradlew :apps:android-runtime-tests:assembleLocalTesting`
and select `NativeInvoiceCaptureTest` with instrumentation arguments
`syntheticNativeInvoiceCaptureSidc02b=true` and an explicit supported
`keyProtection` (`OS_ISOLATED`, `SECURE_HARDWARE` or `STRONGBOX`). The target is the
nondebuggable `com.ukkera.pos.local.testing` application on API 24+. Do not run this
fresh-setup case against owner data or erase an unresolved original to repeat it.
These are pending execution instructions, not a successful build or runtime result.

## Continue this workflow

1. Compile affected modules and execute the focused capture/domain/gateway/UI
   methods plus relevant purchasing/history/RPC compatibility checks. Correct
   actual failures without weakening frozen outcomes.
2. Bind the frozen cases to genuine current-authority and durable storage/RPC
   integration: no forbidden effects, mixed-format reads/duplicates, cost release,
   revocation/commit ordering, exact original recovery, retention/ACK and reopen.
   Resolve each applicable D1–D5 binding explicitly; do not substitute fake custody.
3. Consume official P2pKit **0.8.0-rc11**. Application acceptance before terminal
   transport Receipt remains [upstream #543](https://github.com/p2pKit/P2pKit/issues/543)
   (open when checked on 5 November). Hold only dependent variants; no POS fork or
   accepting workaround. Client journal retention does not itself fix SDK Receipt.
4. Implement source-backed captured-claim matching/dispute resolution and
   settlement with real receiving/service evidence and designated financial
   authority. Keep the rest of #21 open until its entire defined scope is finished.
5. Compile the affected Android composition. Installed/emulator/physical variants
   belong in [#63](https://github.com/ukkera/kmp-apps/issues/63), owner acceptance in
   [#61](https://github.com/ukkera/kmp-apps/issues/61). Desktop/iOS native composition
   remains #56/#57; shared source is not proof of those integrations.

No whole ICR/SIDC/SIRD pass, complete purchasing Feature or owner-ready build is
claimed. Central implementation and verification remain held.
