# Restore predecessor RPC profile inputs — 10 November 2026

Status before wiring: **NOT RERUN**. The complete eight-module campaign at
`e1d9027730bca2f1a55581fe98bff2ef07de7781` executed **1,198 tests; 2 failures,
0 errors/skips**. Both failures are catalogue classifier supporting slices.
[Exact module/suite counts and failed assertions](precorrection-results.json).
The failed XML/reports remain retained locally; this record preserves their hashes.

The older supporting tests enumerate `LocalMasterRpcWorkflowProfile.entries`.
That collection expanded after their test inputs were installed. The retail
predecessor had six profiles; FOOD current-payable v3 had twelve. Today's extra
`INVOICE_CAPTURE` SKU and `FOOD_CASH_FINANCIAL` kitchen classifications are
explicitly required by later frozen specifications. They are not production
permission bypasses: classification alone grants no authority, and each installed
route still selects its fixed profile.

This binding restores each predecessor's **exact profile inventory**, then runs
the same filters, inputs and unchanged negative assertions. It does not derive a
new expected outcome from production, exclude an originally tested profile,
change a frozen specification, or claim an independent review. [Commit, file
hashes and exact inventories](binding.json) were recorded before corrected
execution. The precursor failures remain failures of those executed harnesses.

Specification basis:

- [RO-S-01](../../designs/retail-order-rpc-workflow/cases.md): excluded read
  families and request-selected profiles must not widen the fixed retail route.
  It does not prohibit a separately installed invoice profile from selecting SKUs.
- [FCP3-009](../../designs/food-current-payable-v3/cases.md): registry/FOOD_CHECKS
  advertisement, one selected version and no fallback. It does not prohibit the
  later separately installed financial profile's compatible order read.
- [Invoice capture SCOPE-2 and ICR-03](../../designs/supplier-invoice-capture-rpc-v1/README.md)
  expressly require supplier/SKU reference reads for actual company goods.
- [FFRC-003/014/016](../../designs/food-financial-rpc-v1/cases.md) expressly require
  compatible bounded kitchen reads under the financial attachment. Existing
  `FoodCashFinancialRpcInstalledSelectionSupportingTest` exercises these versions
  and the excluded selectors; it remains unchanged.

No production code, wire format, current authority, historical expected value or
sealed evidence is changed. These slices remain SUPPORT, not installed-RPC,
native custody, disclosure or full-case acceptance. A passing rerun must be
recorded separately, using the actual integrated revision.

## Corrected full-module execution

At `380b3a61`, the complete `:adapters:catalog-store:jvmTest` module executed
**398 tests, zero failures/errors/skips**, `BUILD SUCCESSFUL in 1m 21s` (37 tasks,
13 executed). [Exact per-suite counts and XML hashes](corrected-results.json).
The command used JDK 21 through the shared resource gate:

```text
./gradlew --no-daemon --max-workers=2 \
  -Pkotlin.compiler.execution.strategy=in-process \
  :adapters:catalog-store:jvmTest --console=plain
```

The original eight-module run's other seven modules had **800 passing tests**;
they were not repeated because this correction changes catalogue test inputs only.
Together, these executions give current passing module selections for all eight
modules, not a claim that the original failed campaign passed. The unchanged
financial selection support had already passed in the retained sales-store module
run. No new independent review or full frozen-case qualification is claimed.
