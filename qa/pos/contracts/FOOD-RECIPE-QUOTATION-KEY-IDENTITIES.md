# FOOD quotation key identities — public type clarification

This clarification supplements `FOOD-RECIPE-QUOTATION.md` without changing its
frozen bytes or replacing any existing result, economic rule or requirement.

Recipe choice symbolic route keys are stable **DomainId UUID identities**, just
like the existing signed recipe choice and routed station contracts. The shared
quotation's `routeKeys` is `List<DomainId>`, not a list of station names, paths or
free-text labels. Modifiers, ingredients, publication references and all other ID
fields likewise retain their existing declared public types.

Human-readable labels such as `hot.main` and `drink.bar` may describe fixture roles;
they are not values of a DomainId field. An executable fixture must explicitly
assign synthetic lowercase UUIDs to those roles before execution. Preserve the
ordered role/identity relationship, uniqueness, required-key count and all other
inputs/assertions. Do not infer a real station, branch route or fulfillment grant
from either a role label or its assigned UUID.

Where a prior frozen fixture supplied literal labels without a DomainId mapping,
that binding is insufficient and remains UNBOUND. Preserve the original freeze.
An independently specified, separately versioned correction or binding supplement
must supply the mapping and record the discrepancy; do not silently reinterpret
old literal expectations as having passed. No source behavior, old route format,
price, quantity, authority or durable Add acceptance is changed by this clarification.
