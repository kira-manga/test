# P1/P2 structural pricing prerequisite — frozen expectations v1

This bounded prerequisite completes the previously missing public inclusion/tax
inputs for FAQB-038/039 and the conditional FAQB-044 structural batch. It preserves
the original cases, quantities, price provenance and outcomes. All application
execution is NOT RUN here.

## Inputs and independent calculation

[price-inputs.json](price-inputs.json) uses the public declaration in
[MEMBER, Construction shape for structural test bindings](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md#construction-shape-for-structural-test-bindings).
It selects `TaxInclusion.EXCLUSIVE`, `PercentageRate.parse("0")`, policy
ID(6190), revision 1 and category `SYNTHETIC-STRUCTURAL-ZERO`. This is a lawful
nonblank 25-character synthetic category. It supplies no fiscal policy, native
configuration or source-authenticity evidence.

The original P1/P2 input order, shared commercial line P1, one-serving quantities,
company price revision 1, company/effective unit price EGP 110.00, scope S,
order ID(200), B1 ID(201), original operation ID(401) and batch storage generation
one remain exactly the values in
[the existing value inputs](../../freezes/food-atomic-quotation-binding-value-inputs-v1/inputs.json).
`PricingRequest` omits its optional arguments, retaining the published empty
charges/adjustments, no discount limits, `LINEAR_PROTECTED_V2`,
`PromotionResolution.NONE` and `OPERATIONAL_COMPONENT_ALLOCATION` defaults.

The expected numbers are chosen independently of any pricing engine:

- Each portion: 1 × EGP 110.00 × 100 minor/major = **11,000 minor**.
- Additional tax: EGP 110.00 × 0/100 = **zero**.
- Ordered P1/P2 batch: 11,000 + 11,000 = **22,000 minor** before discount and payable.
- Exact original/current item net and payable are EGP 110.00 per portion;
  exact aggregate payable is EGP 220.00. Charges and discounts are empty.

## Required construction and observations

Use the declared `ResolvedPriceLine`, `TaxSnapshot`, `UnitPrice.parse`,
`PercentageRate.parse` and `PricingRequest` public constructors. The descriptors
in this manifest are not stored snapshot JSON. A lawful `PricingSnapshot` is
created by `OperationalPricingEngine.calculate`; its actual canonical stored
string comes from `StoredPricingSnapshotCodec.encode` and is retained unchanged.
Never use that calculation to establish or repair the expected amounts above.

Assert snapshot ID B1, snapshot revision zero, EGP, exact ordered P1/P2 lines and
tax facts, the fixed per-portion and aggregate values above, empty charges/
discounts, and unchanged canonical quote bytes/ordered original price provenance
through all-quoted, mixed and all-routed pure structural membership joins. An
invalid relation retains the original refusal/no-partial-result expectation;
inputs, sidecars, selections and economics remain unchanged.

The original current-history/source/native, stock/financial, producer and
transition obligations remain separately unverified. This input completion does
not construct original producers, execute FAQB-041–043, enable a writer or establish
any application test result. The existing producer-profile construction gap
remains separate.

## Mapping and execution layer

Sources are MEMBER's declared pricing primitives; original operational
specification §3 (preserved quote policy) and §10 (inclusive/exclusive prices);
original TAX-03; and original quality-plan §§2–3/6/7, especially Q-DB-02.
Existing FAQB-038/039/044 remain authoritative. This fixture qualifies only a
pure same-module structural join, with no source, database or RPC operation.
Run the same value observations on the supported shared-runtime targets; an
unexecuted target stays unverified. Network N0/N1/N2 cannot influence this pure
boundary. Native faults/restart and business acceptance remain separate checks.

FROZEN INPUTS; application execution NOT RUN. A requirements correction requires
a new version and retains these expected amounts.
