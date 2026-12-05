# Pricing constructor descriptor correction v2

Frozen on 31 October 2026. This corrects only the way an absent discount limit is
bound to the declared public constructors. It preserves the earlier v1 inputs and
all independently fixed expected results in [expected.md](expected.md).

Use [price-inputs-v2.json](price-inputs-v2.json) for construction. Omit
`ResolvedPriceLine.discountLimits` and `PricingRequest.discountLimits`, retaining
their no-discount-limit defaults. Do not pass v1's explicit `null` descriptor.

[MEMBER, Construction shape for structural test bindings](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md#construction-shape-for-structural-test-bindings)
requires no discount limits for this request and publishes constructor defaults.
An explicit null was an unnecessary assumption about a value encoding. Omission
states the required no-limit/no-discount behavior without inventing a nullable
constructor value. This descriptor correction adds no pricing or tax rule.

Scope, order, batch, original operation, ordered P1/P2 lines, shared commercial
line, quantities, price revision, unit/effective prices, inclusion, zero tax and
the required **11,000 minor per portion / 22,000 minor batch** are unchanged.
Charges and discounts remain empty; exact aggregate payable remains EGP 220.00.
The original retained quote/sidecar/provenance and every refusal expectation stay
fixed. Use the actual public codec to construct and retain the canonical string;
no application calculation establishes these expected amounts.

All application execution remains NOT RUN here. Earlier v1 files are retained.
