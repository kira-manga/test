# Additive supplier invoice capture V2 — 5 November 2026

Owner: [#21](https://github.com/ukkera/kmp-apps/issues/21), Epic
[#4](https://github.com/ukkera/kmp-apps/issues/4). Original source:
[`de7a4738`](https://github.com/ukkera/kmp-apps/commit/de7a4738a3640c76805978509515d65fd11ac634).

**Later verification:** the [successor RPC record](../supplier-invoice-capture-rpc-20261105/README.md#executed-checks-on-1d3ae580)
records 18 passing domain methods on `1d3ae580` and the remaining checks.
The source-specific checkpoint below preserves its original unrun state; it is
not the current execution summary.

**Compilation and automated execution: NOT RUN.** This is a reviewed-source
checkpoint, not a Development Complete result, runnable artifact or whole-case
pass. Earlier supplier, inventory or RPC results do not verify this successor.

## Implemented source

- Additive `local.purchasing.invoice.record` version 2, mixed-format invoice read
  version 2 and `INVOICE_CAPTURE_V2` body. Existing V1 stored commands/results,
  permissions and replay paths are retained; both formats share identity/reference
  guards. Legacy reads explicitly report unsupported V2 captures through the
  additive `UNSUPPORTED_INVOICE_CAPTURE` availability value instead of fabricating
  legacy records; this is not a claim that every read response is unchanged.
- Optional validated internal PO/revision/allocation links are distinct from
  unchanged literal supplier references. No missing association is manufactured.
  Actual item/unit/conversion/price/quantity/amounts and original selected PO
  context are retained separately.
- Explicit `PURCHASING_INVOICE_CAPTURE/PERFORM` authority, without monetary
  approval or inherited grants. The Master checks genuine activated company
  SKU/product/unit sources, including alternate company purchase units; it does
  not replace a claimed conversion or price with catalog/PO terms.
- Capture records a revision-1 `UNMATCHED_UNAPPROVED` claim and duplicate guards,
  not a receiving allocation, progress row, stock, payable or payment. Original
  producer/history support re-derives sources, refusal, resources and effects.
- Shared forms, result/original validation, mixed-format read and explicit ACK
  handling are connected. Client results require durable retention before display
  or ACK. Summary pages omit detail rows; selected detail reconciles exact totals.
- Capture-only selections suppress fresh legacy supplier payouts while retaining
  existing original physical-evidence recovery. Unsupported matching, credit and
  payment paths defer at admission as `SOURCE_UNAVAILABLE`, after current access
  checks and before evaluation or new physical acquisition. They do not pretend
  the claim is absent or add an unsupported durable V1 financial refusal.

Entry points: [domain contract](../../../../apps/pos/domain/inventory/src/commonMain/kotlin/com/ukkera/pos/inventory/PurchaseInvoiceCaptureV2.kt),
[Master capture](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPurchasingInvoiceCaptureCommandV2.kt),
[catalog authority](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPurchasingInvoiceCaptureAuthorityV2.kt),
[history producer](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPurchasingInvoiceCaptureHistoryProducerV2.kt),
[shared invoice workflow](../../../../apps/pos/adapters/app-gateway/src/commonMain/kotlin/com/ukkera/pos/app/gateway/LocalPurchasingInvoiceCaptureWorkflow.kt).

## Review and verification

Source review includes compatibility, current-authority boundaries, genuine
original-source joins, financial refusal safety, retained-result validation and
shared UI integration. The bounded reviews accepted the source after correcting:

- Live/history first-refusal ordering and lost recovery resources on rejected
  catalog sources; historical native publication signatures are checked.
- Unsupported financial actions creating legacy durable outcomes without matching
  history support; capture finance now defers without acquiring physical custody.
- An unintended change from legacy supplier-cash uncertainty to durable pending;
  the original early-join behavior is retained.
- Directory/detail validation disagreement, a cross-module nullable-property use
  and fresh legacy payout controls offered for capture-only selections.

These are corrected source findings, not executed test failures. No additional
concrete defect remained within the inspected scope; no compiler/runtime result
was produced and required behavioral verification remains pending.

The independently frozen [SIDC specification](../../designs/supplier-invoice-discrepancy-capture-v1/README.md),
[SIRD specification](../../designs/supplier-invoice-referenced-discrepancy-v1/README.md)
and [v1.1 context clarification](../../designs/supplier-invoice-referenced-discrepancy-v1/context-identity-clarification-v1.1.md)
remain unchanged. New supporting harnesses are **wired, not compiled or executed**:

| Harness | Methods | Boundaries |
|---|---:|---|
| [Common domain](../../../../apps/pos/domain/inventory/src/commonTest/kotlin/com/ukkera/pos/inventory/independent/supplierinvoicecapturev2/SupplierInvoiceCaptureV2FrozenExpectationTest.kt) | 18 | Numeric claims, representation and serialization |
| [Shared gateway](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/supplierinvoicecapturev2/README.md) | 23 | 15 form/input/read methods and 8 original-result/retention methods |
| [Earlier invoice entry](../supplier-invoice-entry-20261105/README.md) | 16 | Existing V1/form-v2 gateway support; still unrun |

Controlled endpoints are not Master authority, native durability, admitted RPC or
reopen evidence. Source review of the harnesses is not test execution. Legacy V1
behavioral compatibility still requires the relevant regression checks.

Pending focused commands from `apps/pos`:

```sh
./gradlew :domain:inventory:jvmTest --tests 'com.ukkera.pos.inventory.independent.supplierinvoicecapturev2.*'
./gradlew :adapters:app-gateway:jvmTest --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicecapturev2.*' --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicediscrepancyv1.*'
```

These commands have **not run** at this checkpoint. Also compile affected Android
modules and run the relevant purchasing/credit/cash/history regressions before
claiming compatibility. The earlier 16 invoice-entry methods remain unrun and
are intentionally included in the gateway command.

## Continue here — unfinished development

1. Compile and execute the focused harnesses and affected compatibility checks;
   correct actual failures without changing frozen expected outcomes.
2. Bind genuine Master/current-policy/native-publication/storage integration for
   capture, mixed V1/V2 duplicate guards, forbidden side effects, cost disclosure,
   first-refusal history, revocation/commit ordering, exact original recovery and
   close/reopen. These required non-device checks remain [#59](https://github.com/ukkera/kmp-apps/issues/59),
   not deferred manual testing.
3. Add the invoice-specific admitted RPC/workspace integration. Existing restricted
   remote profiles do not expose this workflow. Shared/local source is not a remote
   integration pass; hold only transport-Receipt-dependent variants on upstream
   [P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543).
4. Implement source-backed matching/dispute resolution/settlement for captured V2
   claims, including required receiving/service evidence and designated financial
   authority. Capture-only status is not completion of those requirements.
5. Complete remaining #21 purchasing scope and current platform compilation.
   Installed/emulator/physical runs are separate in [#63](https://github.com/ukkera/kmp-apps/issues/63),
   with owner acceptance in [#61](https://github.com/ukkera/kmp-apps/issues/61).

No whole SIDC/SIRD case, complete purchasing Feature, refreshed Android APK or
owner-ready build is claimed. Central implementation and verification remain held.
