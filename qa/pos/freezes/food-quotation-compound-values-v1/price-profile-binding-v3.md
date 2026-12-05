# Public pricing-profile descriptor binding v3

Frozen on 31 October 2026. Stable clarification ID: FQCV-PRICE-DESCRIPTOR-003.
This supplement retains every v1/v2 file and resolves one public constructor
descriptor. It adds no business pricing rule and changes no prior expected amount,
identity, provenance, ordering, membership or refusal outcome.

## Declared public binding and exact observation

[MEMBER, Construction shape for structural test bindings](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md#construction-shape-for-structural-test-bindings)
explicitly declares `PricingProfiles.LINEAR_PROTECTED_V2` as a string constant with
exact value **`linear-protected-components-half-up-lr/v2`**. It also states that a
constructor descriptor naming `LINEAR_PROTECTED_V2` denotes that constant.

Accordingly, v2's `omittedRequestOptions.profile: "LINEAR_PROTECTED_V2"` names
the public constant. Continue omitting `PricingRequest.profile`, retaining the
published `PricingProfiles.LINEAR_PROTECTED_V2` default. The resulting
`PricingSnapshot.profile` and the profile of the public-codec-decoded stored
snapshot must each equal exactly **`linear-protected-components-half-up-lr/v2`**.
This expected literal comes directly from the behavior-only declaration.

[price-inputs-v3.json](price-inputs-v3.json) is a concise descriptor supplement to
the unchanged [price-inputs-v2.json](price-inputs-v2.json). Its metadata is not
stored pricing JSON. Resolve the symbolic descriptor as specified, construct with
the same public inputs/defaults, and retain the actual canonical quote string
unchanged as already required by [expected.md](expected.md).

## Preserved outcomes and scope

The original ordered P1/P2 lines remain one serving each at EGP 110.00, with the
same zero-percent EXCLUSIVE synthetic tax facts and no charges/discounts.
Independent arithmetic remains 1 × 110.00 × 100 = **11,000 minor** per portion;
11,000 + 11,000 = **22,000 minor** per batch. Exact aggregate payable remains
EGP 220.00. Scope, IDs, revisions, commercial grouping, original price provenance
and immutable canonical quote retention remain exactly the prior frozen facts.

All existing FAQB-038/039/044 membership/refusal/no-partial-result and input-
preservation expectations remain fixed. Their source mapping, L1 pure structural
layer, supported-runtime/network profile and separate native/business verification
gaps remain those of [expected.md](expected.md). This is an exact profile equality
observation; it introduces no new constructor-rejection or native-authority rule.

The allowed public declaration resolves this binding without a remaining
construction question. Application execution is **NOT RUN** here. No source,
implementation test/result, log, build, business operation or central service was
inspected or executed to derive this clarification.
