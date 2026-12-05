# Original return-commercial terms — 2 November 2026

Tracking: [#53](https://github.com/ukkera/kmp-apps/issues/53) →
[#27](https://github.com/ukkera/kmp-apps/issues/27) →
[#5](https://github.com/ukkera/kmp-apps/issues/5). This is a bounded integrated
increment, not return-workflow development completion or product acceptance.

## Implemented

- Optional change-of-mind receipt days and paired defective-goods receipt/resolution
  days propagate through the shared catalog editor, draft, signed SKU definition,
  retained preview and original quote-capture descriptor.
- Specified values retain the existing bounds: change-of-mind ≥14, defective goods
  ≥30, resolution 1–7. Missing values remain unknown; literal terms supply no rules.
- Null extensions are omitted. Literal-only promise/descriptor bytes and the
  existing domain-prefixed digest are preserved; specified days are bound exactly.
- The editor rejects noncanonical decimal input and overflow. Legacy all-null
  activation summaries keep their original path.
- [Approved elapsed-time convention](../../requirements/OWNER-RETURN-ELAPSED-WINDOWS.md)
  is recorded separately. **This increment does not implement deadline calculation.**

Source review and independent frozen-wiring review found no required correction.
Expectations are preserved in [structured-promise v1](../../designs/return-structured-promise-v1/)
and its separate [model compatibility profile](../../designs/return-structured-promise-v1/compatibility/).

## Actual verification

JVM production compilation passed. The initial combined JVM/Android invocation
failed during Android compilation with heap exhaustion/GC thrashing. A targeted
Android compilation retry passed; that failure is not counted as a successful run.

The coordinated JVM selection passed **97 methods**, zero failures/errors/skips:

| Module / test class | Methods | Scope |
|---|---:|---|
| catalog-store / ReturnStructuredPromiseFrozenCatalogSlicesTest | 10 | Actual promise validation and descriptor mapping |
| catalog-store / ReturnPromiseModelCompatibilityFrozenTest | 4 | Exact model bytes and digest at revisions `"5"` and `"9007199254740993"` |
| sales-store / ReturnStructuredPromiseFrozenCaptureCodecSlicesTest | 7 | Actual capture codec and canonical optional fields |
| ui/app / ReturnStructuredPromiseFrozenEditorSlicesTest | 11 | Actual shared editor completeness and draft production |
| catalog-store / ReturnRightsPublicationFrozenSlicesTest | 36 | Existing rights-publication regressions |
| sales-store / RetailCustomerReceiptFrozenV1ProductionTest | 21 | Existing receipt-production regressions |
| sales-store / RetailCustomerReceiptFrozenV1SourceValidationTest | 8 | Existing receipt-source regressions |

Commands use the POS Gradle wrapper: `:adapters:app-gateway:compileKotlinJvm`,
`:adapters:app-gateway:compileAndroidMain`; then `:adapters:catalog-store:jvmTest`,
`:adapters:sales-store:jvmTest` and `:ui:app:jvmTest`, each filtered to the classes
above. The matching source is the commit introducing this record; the earlier
`f04129f` runtime result does not verify this increment.

## Remaining development and verification

The 32 new methods exercise model/editor/codec slices, not 32 complete business
cases. All 35 structured-promise whole cases remain unclaimed. No authentic
whole signed-host/quote compatibility, native signing, Master transaction,
admitted RPC, persistent original capture, restart/restore or installed-platform
acceptance is established by this selection.

The production qualification source is still unavailable. Genuine original-sale,
signed-promise, current-rights and complete receipt-event joins; source-backed
pending/positive/Accept history; authoritative submission/deadline evaluation;
and remaining refund/disposition/exchange/remedy work remain incomplete. No current
promise backfill, guessed eligibility or accepting default was added. Defective
and unresolved partial-delivery policies remain pending in #60.

Device execution is tracked in [#63](https://github.com/ukkera/kmp-apps/issues/63),
owner acceptance in #61. Central implementation and verification remain held.
