# FOOD quotation route-key binding supplement v1

Freeze ID: `food-recipe-quotation-key-binding-v1`. Parent specification:
`food-recipe-quotation-v1`, content SHA-256
`787d3fd17389cbf6beec2192fe0fc5b9ce19397a7bb526c7eb5bd6403c6da2a9`.

This small, independently specified supplement resolves one executable-binding gap.
The parent fixture supplied `hot.main`, `drink.bar` and `replacement.route` without
UUID mappings, and FRQ-010 stated a literal label array as its route-key result.
`FOOD-RECIPE-QUOTATION-KEY-IDENTITIES.md` clarifies that these fields are
`List<DomainId>` with UUID values. The prior literal binding remains **UNBOUND**;
neither this correction nor artifact integrity checking creates a retroactive PASS.
All parent cases, supplement records and runtime bindings remain NOT_RUN/UNBOUND.

[bindings.json](bindings.json) supplies explicit synthetic role/UUID mappings and
exact ordered typed arrays. Human labels are metadata only. For the base quotation
and genuine signed recipe fixture, the runtime identity order is exactly:

1. `01000000-0000-0000-0000-000000000001` — role `hot.main`.
2. `01000000-0000-0000-0000-000000000002` — role `drink.bar`.

Each runtime item is an existing `DomainId`, not a string containing the role name.
The explicit count-1/count-4/count-0/count-5 and repeated-key arrays in the bindings
retain FRQ-006's ACCEPT/ACCEPT/REJECT/REJECT/REJECT expectations. The mutation fixture
uses the distinct UUID `01000000-0000-0000-0000-000000000099`; old captured quotations
must still retain the two original UUIDs in their original order.

## Precisely superseded subassertions

- Parent `fixtures.json` `/shape_quote/route_keys`: replace only the two label
  field values with the ordered typed UUID bindings. This supplies executable
  route-key facts for FRQ-002 and FRQ-009 and their shared constructor fixtures.
- Parent `fixtures.json` `/authentic_source/signed_route_keys`, and FRQ-010's exact
  `hot.main`/`drink.bar` literal result: use the same ordered DomainId UUID array.
  An authentic signed recipe fixture must contain these identities, verified through
  the genuine installed source. This is the separately versioned correction to that
  literal subassertion; signed-key preservation remains the original requirement.
- Parent `fixtures.json` `/ordered_portions/caller_mutations_after_prepare/route_keys`:
  bind `replacement.route` to the distinct mutation UUID for FRQ-015. Immutable
  originals still contain the two base UUIDs, with no replacement identity.
- Parent FRQ-006 route-key count and duplicate variants: supply the explicit typed
  identity arrays instead of the formerly unspecified executable identity generator.
  Count, uniqueness, order and ACCEPT/REJECT results are unchanged.

These exact corrections are frozen inside `bindings.json`; a copied case file is
unnecessary. The supplement suffices for this route-key gap. It does not resolve
other authentic source, quantity-unit, original-baseline or native bindings, and
does not claim a full executable or passing parent suite.

Every other parent input, assertion and expected result remains in force: quotation
ID vectors, portions, activities/channels, choices/modifiers, descriptions/notes,
recipe/publication/SKU facts, dimensional amounts, all prices/tax/provenance,
immutability, source refusal/failure distinctions, zero business effects, genuine
authorization and existing routed/profile/history compatibility. Route-key UUIDs
do not enter the route-free quotation ID seed. No quantity, price, ingredient,
publication reference, other ID or original expected result is rewritten.

UUIDs and role labels establish no real station, branch route, warehouse, signature,
fulfillment support or permission. Constructor fixtures remain shape-only. SOURCE
and INTEGRATION checks still need genuine trusted signed sources and legitimate
production loans/paths; these bindings provide no authority stand-in or new durable
Add behavior.

The parent README, cases, fixtures, freeze manifest and original behavior document
remain byte-identical. [freeze.json](freeze.json) records their hashes, the new
clarification input and this supplement's identity. Preserve both versions and all
prior results. Local attribution and read-path isolation are recorded separately.
