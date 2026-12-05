# FOOD current payable — public contract boundaries v2

Frozen 31 October 2026. Design status: **SOURCE_STABLE**. Every execution outcome
is **NOT_RUN**. An **UNBOUND** input or fixture is not a pass.

This is an additive boundary freeze for the public version2 owner-check contract.
It preserves [the v1 freeze](../food-current-unpaid-payable-v1/README.md), including
its fixed amounts, original economics and unexecuted outcomes. It does not revise
sent cancellation, waiver, refund, collection or authorization policy.

## Sources and scope

| Reference | Requirements source |
| --- | --- |
| C1 | [Current unpaid FOOD payable](../../contracts/LOCAL-FOOD-CURRENT-PAYABLE.md), compatible protected read, amount/presentation and verification |
| V1R | [Current unpaid payable freeze v1](../food-current-unpaid-payable-v1/README.md), fixed monetary example and unresolved bindings |
| V1C | [Current unpaid payable cases v1](../food-current-unpaid-payable-v1/cases.md), fixed fixtures, shared assertions and FCUP-001–014 |

The additional cases cover mandatory nullable version2 money, exact version1
compatibility, explicit registry negotiation, whole-order identity and economics,
unknown presentation and refusal boundaries. The source documents are the basis
for expected results; no production execution result is asserted.

The read key is `sales.food.check-kitchen.read`. Version2 retains the unchanged
bounded `LocalFoodQueryV1.Order` selector and existing `food`, optional `kitchen`
and optional `delivery` fields. Its additional field is mandatory nullable
`currentUnpaidPayable`, using the existing Money representation. This freeze does
not invent a new Money encoding, revision field, historical aggregate field,
query encoding, error code or monetary limit.

## Evidence boundaries

[cases.md](cases.md) defines frozen inputs and expectations. The following evidence
must be recorded separately:

| Layer | What an actual check can establish |
| --- | --- |
| C | Public codec frames and negotiation behavior with bound public wire fixtures |
| P | Controlled shared-check presentation in English and Arabic |
| M | Protected production Master, persistence and local-RPC reads using lawful synthetic fixtures and genuine source/history closure |
| W | Actual owner-facing workflow, legal cancellation, authority changes, durable results and absence of business effects |

A codec frame cannot establish M or W. Controlled presentation cannot establish
production ownership, registry exposure, source custody, pagination closure or
durability. A missing binding cannot be replaced by a fabricated response and
reported as a production pass. Platform, offline, communication, restart, fault,
backup and owner acceptance evidence required by the v1 freeze remains separate
and NOT_RUN. Central remains held.

## Unresolved bindings

- Canonical valid version1 and legacy request/result frames from their existing
  public contracts, including optional-field absence/presence and advisory/financial
  observations. Their exact shapes must be preserved, not reconstructed from the
  new version2 field.
- Existing Money and `LocalFoodQueryV1.Order` wire encodings; admitted currency
  literals; order/revision identity and pagination representations; refusal
  encoding and permissible retry behavior. Frozen logical values and deterministic
  field mutations below must bind to those encodings without changing outcomes.
- Lawful synthetic publications, source/history custody, provisioned employee/
  session/device/owner authority, actual registry observation, native storage/RPC
  fixtures, operation bindings, fault hooks and observation of business effects.
- A lawful open, uncollected, empty eligible check. Cancelling all portions cannot
  be assumed to leave an order open. A closed empty check is a different fixture
  and has a null projection under C1.
- Genuine separate sent, collection-locked, paid, unknown-money, closed and
  unresolved-charge fixtures. C1 freezes their null current-unpaid projection;
  their charge, waiver, refund and settlement amounts remain outside this freeze.
- Exact English/Arabic wording and rendering identifiers. Their economic meaning,
  amount, currency and unknown-versus-zero distinction are frozen.

Binding must preserve every fixed amount, identity relationship and refusal
expectation. A correction requires a separate additive version and rationale;
this freeze and all original evidence remain intact. No implementation completion,
verification completion or owner acceptance is claimed.
