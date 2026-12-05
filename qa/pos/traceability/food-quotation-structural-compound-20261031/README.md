# FOOD quotation structural and compound-value verification

Supporting #28/#6 and #42/#59. **Bounded shared-value verification, not whole
FOOD development completion or owner acceptance.**

## Source and frozen requirements

Tested production revision: `323ab589740bb5a7bd70c05f978572ad7cf466dd`.
No production code changed for these runs. The harnesses and public constructor
bindings are included in this record's commit:

- [Structural harness](../../../../apps/pos/adapters/sales-store/src/commonTest/kotlin/com/ukkera/pos/sales/store/independent/foodatomicquotationbindingv1/FoodAtomicStructuralBatchFrozenTest.kt).
- [Compound harness](../../../../apps/pos/adapters/sales-store/src/commonTest/kotlin/com/ukkera/pos/sales/store/independent/foodquotationcompoundvaluesv1/FoodQuotationCompoundValuesFrozenTest.kt).
- [Original atomic cases](../../freezes/food-atomic-quotation-binding-v1/cases.md)
  and [fixed value inputs](../../freezes/food-atomic-quotation-binding-value-inputs-v1/inputs.json).
- [Six independently frozen compound cases](../../freezes/food-quotation-compound-values-v1/cases.md),
  [exact snapshot inputs](../../freezes/food-quotation-compound-values-v1/inputs.json),
  [unchanged pricing amounts](../../freezes/food-quotation-compound-values-v1/expected.md),
  [v2 constructor correction](../../freezes/food-quotation-compound-values-v1/price-correction-v2.md)
  and [v3 public profile binding](../../freezes/food-quotation-compound-values-v1/price-profile-binding-v3.md).

Source and harness review accepted the corrected wiring. Expectations were
independently frozen before execution; constructor descriptors were clarified in
separate preserved versions. Pricing expectations remain **11,000 minor per
portion / 22,000 minor total**, with exact zero additional tax.

## Actual automated results

**23 unique compatible JVM methods passed**, zero final failures/errors/skips:
14 structural methods in the final focused run, plus nine unchanged compound
methods in the preceding run. This is not a new full-suite or single 23-method
passing run. [Method results](METHODS.csv).

Structural coverage includes all-quoted, mixed and all-routed membership; original
pricing, ordered literal sidecars and sources; representable W16–W20 relations;
exact 19/26-key resource aliases and retained input/result collections.
**204 negative variants refused: 198 at the called structural helper and six at
public construction.** The six early refusals leave their downstream helper
unexecuted. [Individual refusal stages](REFUSALS.csv).

Compound FQCV-001–006 cover ordered two-key routes, duplicate station refusal,
ordered nonempty modifiers, separate same-SKU 120g/30g components versus a 150g
collapse, lawful alternative station-version shape, six separately mutable
projection handles, four candidate handles and retained Prepared resource sets.
FQCV-001/002 refused within `fromQuotation` construction/projection, without
executing the checker; FQCV-003/004 candidates constructed and the checker refused.
All results compare independently supplied full snapshot fields, not projector
output used as its own oracle.

Commands from `apps/pos`:

```sh
./gradlew :adapters:sales-store:jvmTest --tests '*FoodAtomicStructuralBatchFrozenTest' --tests '*FoodQuotationCompoundValuesFrozenTest' --offline --console=plain
./gradlew :adapters:sales-store:jvmTest --tests '*FoodAtomicStructuralBatchFrozenTest' --offline --console=plain
```

## Preserved failures and corrections

1. Initial run: nine compound PASS / 14 structural FAIL at the profile assertion.
   The fixture named the public default constant, but the harness asserted its
   identifier spelling as stored data. Independently frozen v3 binds the exact
   public literal `linear-protected-components-half-up-lr/v2`; both factory and
   codec-decoded snapshot profiles are now asserted exactly. No amount changed.
2. Next run: 22 PASS / one FAIL. The proposed reversed-price-line fixture passed
   through a pricing factory that sorted it back to the baseline. That was a
   mutation-wiring defect, not a reproduced production ordering defect. The final
   candidate reverses the actual canonical stored `lines` array, asserts P2/P1
   outside refusal capture and retains every other field. All three shapes refuse.
3. Review added required quotation/checked-snapshot nonmutation observations and
   explicit constructor-versus-checker refusal recording. No expectation was
   dropped, relaxed or replaced with an implementation-derived amount.

## Unverified requirements

These are pure same-module JVM values/codec/helper checks. They do not authenticate
synthetic publication/configuration references or execute Master permissions,
actual producer custody, native originals, SQLite business persistence, admitted
RPC, stock/payment/task commits, concurrent revocation, restart, faults or backup.

All 48 whole FAQB cases and 23 whole FQKO cases remain NOT_RUN. Producer
classification, pending-handoff W20 timestamp binding, genuine order transitions
and complete native resource/effect closure remain outstanding. API24/API31
native execution of these suites, Apple/Windows execution and owner/peripheral
acceptance are unverified. The separate owner empty-check decision has not been
verified by these runs. No Feature/Epic closure or owner-ready claim. Central
implementation and verification remain held.
