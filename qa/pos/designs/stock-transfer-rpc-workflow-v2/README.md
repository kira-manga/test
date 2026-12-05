# Stock-transfer RPC workflow v2 — reason-code binding

Design version: `stock-transfer-rpc-workflow-v2`. Freeze state: FROZEN.
Frozen at `2026-11-04T08:54:22Z` before execution; preserve V1 and this version.
All ten inherited cases and 67 required variants remain **NOT RUN**.

This is a minimal correction to the independently frozen
[v1 packet](../stock-transfer-rpc-workflow/README.md). V1's files, expectations and
NOT RUN ledger are preserved unchanged. V2 inherits its complete case, variant,
layer, authority, recovery, arithmetic and residual-coverage requirements.

## Rationale and exact correction

The assigned [public contract](../../contracts/local-stock-transfer-rpc-workflow.md),
under “Business and current Master authority” → “Existing reason-code input”,
specifies a Transfer reason code of 1–96 lowercase ASCII letters, digits, `.`,
`_` or `-`. It requires preserving the exact entered code in the saved original
and recovery, with no silent lowercasing, trimming or replacement of invalid input.

V1's positive fixture used `Rebalance display stock`, which contains an uppercase
letter and spaces. That value cannot serve as a valid Transfer input under this
explicit public contract. This is a design-input incompatibility, not an observed
application failure; V1 has no execution result.

| Descriptive fixture field | V1 frozen value | V2 explicit value |
| --- | --- | --- |
| `fixtures.F-ST-RPC-BASE.original_operation.reason` | `Rebalance display stock` | `rebalance-display-stock` |

The V2 value is a deliberately supplied synthetic code, exactly 23 permitted
ASCII characters. Runtime conversion of the V1 prose is not authorized. The
same exact V2 code must survive review, durable original submission, retained
identity, Lookup and recovery wherever V1 requires preservation of the reason/body.

Original references: [B §4.5 “Stock, custody, counts and transfers”](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
requires the stock movement's reason; [O §11 “First-release feature baseline”](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md)
retains inventory movements/adjustments with reasons. Neither reviewed section
requires free prose or a conflicting reason alphabet. [B §2.1 “Required scalar contracts” and §5.1 “Candidate transport-neutral envelope”](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
require exact semantic input and stable operation identity, while
[Q §4.1 “Synthetic fixture catalog” and §5 “Required command expansion for every business scenario”](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md)
require isolated resets and rejection of changed payload under an existing ID.
No conflict with those original obligations was identified. This is limited to
the assigned observable input contract; no runtime compatibility is claimed.

## Unchanged execution obligations

[Cases](cases.md) inherit V1's ten stable case IDs and seven groups.
[Fixtures](fixtures.json) reproduce V1's fixture values, identities, arithmetic,
actions and 67 variant IDs with only the reason-value and version/freeze metadata
changes. [Results](results.json) are the initial V2 ledger, entirely NOT RUN.

Run each version/variant in its own independently reset synthetic state. Reusing
the frozen synthetic OP1 identifier between independent resets does not authorize
changing a V1 retained body, replaying V1 with the new code, adopting custody or
resubmitting changed input under an already retained operation.

All quantity/value expectations, public routes/carrier versions, profile/key,
employee/device/branch/lot identities, separate quantity/cost and current recovery
grants, exact-source/destination checks, no-effects refusals and durable ACK rules
remain as frozen in V1. No cases or variants are added, removed or weakened.
Original substantive reason/permission/audit policy remains authoritative.

The preserved [local-inventory-transfer-v1 freeze](../../freezes/local-inventory-transfer-v1/)
and its residual coverage remain mandatory. Supporting evidence cannot qualify
whole production/native transfer, security or restart. Required production/native
integration and deferred device/owner acceptance remain distinct; central
implementation and verification remain held. No application or harness was run.
