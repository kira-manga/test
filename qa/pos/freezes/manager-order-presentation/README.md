# Manager retail review presentation — frozen expectations

Scope: [#25](https://github.com/ukkera/kmp-apps/issues/25), LF-ORDER-02 and
OWN-06's read-only prerequisite, not manager mutation or money eligibility.
Derived independently from original requirements and the behavior-only
[Master](../../contracts/LOCAL-MANAGER-ORDER-REVIEW-v1.md) and
[presentation](../../contracts/LOCAL-MANAGER-ORDER-PRESENTATION-v1.md) contracts
on 30 October 2026, before application execution.

- Original v1: [19 controlled cases](cases.json), [synthetic fixtures](fixtures.json).
- Current v2: [24 controlled cases and explicit subrows](cases-v2.json),
  [synthetic fixtures](fixtures-v2.json), [pre-execution rationale](RATIONALE-v2.md).
- V3: [independent payable-summary mappings](payable-summary-supplement-v3.json),
  [pre-execution rationale](RATIONALE-v3.md). Merchandise-net discounts/tax remain
  unchanged; they are not confused with total payable reductions.
- V1/v2 retain six separate genuine integration/full-transition obligations.

V2 clarifies that one order-level target may have many nonselectable detail cards;
it does not relax the exact target, quote, permission, no-write or lifetime rules.
It adds sole-grant navigation, every supplied supported portion, null deselection,
original-recovery isolation and physical/mutation-control expectations. V1 remains
unchanged. Preserve all inputs, assertions and expected values during harness wiring.

Canonical wire vectors, full native schema/provisioning, installed platform
affordances and exact bilingual wording are not specified by these narrow inputs.
Constructor-only wiring is not independent expected behavior. Missing bindings
remain explicit; controlled replies cannot qualify actual current Master authority,
native persistence, admitted RPC or restart. Full original manager reassignment
requires its separate permission/reason/audit and original cash-history preservation.

All whole cases and obligations were **NOT_EXECUTED at freeze**. Later actual
method outcomes and remaining assertions belong in the
[execution record](../../traceability/manager-order-presentation-20261030/README.md).
No complete original scenario, Feature, platform or owner acceptance is implied.
Central implementation and verification remain held.
