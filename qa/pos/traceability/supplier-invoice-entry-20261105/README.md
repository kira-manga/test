# Supplier invoice entry — 5 November 2026

Owner: [#21](https://github.com/ukkera/kmp-apps/issues/21), Epic
[#4](https://github.com/ukkera/kmp-apps/issues/4). Source: the commit containing
this record, after `65103a2051f185aee97e80b282b51827833847b6`.

## Implemented and source-reviewed

- Shared form version 2 separates an explicitly selected original PO line,
  actual documented goods and separate charges. Documentary fields preserve the
  supplied item/product, purchase/base units, precision, exact conversion and
  original supplier amounts. No PO/catalog substitution or generated allocation
  is used to force agreement.
- The existing version-1 form/request remains supported. New fields are appended
  to the shared field vocabulary; stored requests and RPC command formats are
  unchanged. Retried originals are not rebuilt from current form or catalog data.
- Exact scalar validation, the 24-column/input bound and the existing document
  bounds remain. Unexpected fields for another row mode are rejected.
- Invoice results require durable client-journal retention before presentation,
  including original-result lookup. Failed/unknown retention reports
  `STORAGE_UNCERTAIN`; it does not undo a Master commit, acknowledge the result
  or create another command.

Separate source review found no concrete correction in this bounded change.
That conclusion covers PO-context claims with a real supplied allocation
reference. It does not qualify unchanged Master validation or complete purchasing.

## Verification status

**Compilation and new automated execution: NOT RUN.** No successful build or
test result is claimed for this invoice delta. The earlier 95 UI/gateway passes
apply to the previous supplier-original-lookup revision, not this change.

The independent [SIDC-01–08 specification](../../designs/supplier-invoice-discrepancy-capture-v1/README.md)
is frozen and remains unchanged. Its conforming gateway harness contains 11
methods for v1/v2 entry, explicit selection, original-request compatibility,
client retention and recovery. Five additional methods use the separate
[SIRD specification](../../designs/supplier-invoice-referenced-discrepancy-v1/README.md)
for referenced different goods, zero-denominator refusal and immutable client
recovery. All **16 methods are wired and source-reviewed, not executed**.
They do not replace SIDC's absent-allocation or PO-less cases.
[Harness and exact supporting boundaries](../../../../apps/pos/adapters/app-gateway/src/jvmTest/kotlin/com/ukkera/pos/app/gateway/independent/supplierinvoicediscrepancyv1/README.md).

Pending focused command from `apps/pos`:

```sh
./gradlew :adapters:app-gateway:jvmTest --tests 'com.ukkera.pos.app.gateway.independent.supplierinvoicediscrepancyv1.*' --no-daemon --max-workers=1
```

Controlled-port gateway checks are supporting coverage only; they do not
establish genuine authorization, durable Master
effects, database reopening or admitted RPC behavior. Required non-device
integration remains in [#59](https://github.com/ukkera/kmp-apps/issues/59);
installed runtime tests remain separately in
[#63](https://github.com/ukkera/kmp-apps/issues/63).

## Unfinished implementation and acceptance

1. **Absent allocation and PO-less claims.** `PurchaseInvoiceLineV1` requires an
   allocation ID, and `PurchaseInvoiceV1`/`LocalRecordSupplierInvoiceV1` require
   an order and its revision. A real unmatched reference can be retained; an
   absent reference cannot. Add explicit versioned capture/read/history support
   without inventing associations or changing the semantics of retained v1 work.
2. **Typed qualification versus raw evidence.** Current input parsing checks
   structural IDs and exact conversion arithmetic. It does not qualify a claimed
   catalog identity, tenant membership or dimensional conversion. The full
   SIDC-03 Master-side boundary remains unverified; raw documentary intake is not
   a substitute for validating a typed invoice line. The selected `ORDER_LINE`
   choice must resolve within the selected PO; the `DOCUMENTARY_GOODS`
   allocation ID is a supplied claim, not a proven selected relationship. A
   literal external supplier reference also must not be mistaken for an internal
   entity. Follow the separately frozen [context clarification](../../designs/supplier-invoice-referenced-discrepancy-v1/context-identity-clarification-v1.1.md)
   when binding the remaining refusal tests.
3. **Full source-backed read and recovery.** Bind the immutable captured facts,
   current authority, duplicate references, commit/revocation ordering, original
   retry, reopen and backup assertions to actual production storage and reads.
   The unchanged SIDC no-allocation/no-PO expectations must not be replaced with
   a fabricated reference just to exercise the editor.
4. **Platform integration.** Compile the affected shared/Android modules and run
   applicable platform checks. No new APK or installed-workflow result is
   established by this change.

## Next implementation boundary

A compatibility review of the actual capture, matching, read and history paths
confirms that making the existing IDs nullable is not sufficient. The current
invoice body and financial cut require a real order; the UI's documentary mode
is not retained as a separate classification in its v1 command. Matching still
requires compatible actual goods and genuine accepted receipt facts; this review
found no path that makes differing SKU/unit claims payable merely by recording
them. This is a source conclusion, not an executed security test.

Continue with an additive capture command/read/body version: separate unchanged
supplier-reference text from optional validated order/allocation links, retain
the shared duplicate-reference guard, and preserve exact v1 normalization,
results and historical authorization. The current typed invoice command uses
`PURCHASING_APPROVE`; capture-only authorization is not supplied by this change.
A new capture permission must not be implicitly granted by rewriting old grants.
Integrate producer/history validation and explicit unqualified-claim handling at
financial boundaries before exposing the new path. None of this successor work
is implemented or verified in this checkpoint.

Source boundaries: [invoice/unit contracts](../../../../apps/pos/domain/inventory/src/commonMain/kotlin/com/ukkera/pos/inventory/PurchasingDocuments.kt),
[capture/matching and permission requirements](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPurchasingCommands.kt),
[read/history joins](../../../../apps/pos/adapters/catalog-store/src/commonMain/kotlin/com/ukkera/pos/catalog/store/LocalPurchasingRepository.kt).

No whole SIDC case, complete invoice workflow, purchasing Feature, owner-ready
build or product acceptance is claimed. Central work remains held.
