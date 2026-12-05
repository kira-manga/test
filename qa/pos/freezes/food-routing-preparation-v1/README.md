# FOOD routing preparation — frozen design v1

Frozen 31 October 2026 for the current read-only boundary in
`FOOD-QUOTATION-ROUTING-PREPARATION.md`, tracked by #28/#6. The cases cover
`FoodRecipeRouting.fromQuotation` and both installed
`TransactionFoodRecipeRoutingSource.prepareRouting` adapters. They do not establish
Send, BeginCollection, SendReserved or local feature completion.

**Every case is NOT_RUN. Tested revision: UNBOUND. Every production integration
fixture is UNBOUND. No execution evidence exists in this freeze.**

[cases.md](cases.md) contains stable case IDs, exact value expectations, rejection
and resource assertions, test layers and fixture gaps. Numeric expectations are
derived from the supplied quantities; neither implementation behavior nor a
returned adapter resource set supplies an oracle.

## Requirement inputs

- [Owner directive](../../requirements/OWNER-DIRECTIVE.md), especially independent
  design, genuine production integration and truthful unrun classifications.
- [Routing preparation](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md), all
  three sections, including the pre-freeze clarification distinguishing ordinary
  current unavailability from integrity/I/O/lifetime failure.
- [Route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md), Authentic capture
  and durable representation, Original ownership and reads, Later physical ingress,
  and Verification obligations.
- [Quotation wire](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md), Immutable
  quotation and Recipe publication signature boundary.
- [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md),
  §§2–7 and 9–12 only. In particular, §§3/10 protect original economics;
  §§5/6.1/6.2/7 separate preparation, stock and money; §§2/9/12 preserve authority
  and transaction boundaries.

These inputs do not supply the original acceptance-scenario/gate identifier
mapping. That mapping remains UNBOUND; the section citations below are the bound
original requirement references. No claim about coverage of all 141 scenarios is
made.

## Execution boundary

Public value cases may exercise the public projection and immutable values only.
Production integration cases require each actual installed adapter, genuine
durable local reads and native producer/publication/configuration acquisition.
A reducer, handwritten source-reference JSON, fabricated producer receipt,
signature-only fixture or in-memory replacement does not bind those cases.

Before execution, separately freeze concrete native fixtures, native identities,
expected recovery-resource membership, installed adapter bindings and the source
revision. Preserve this v1. A binding may resolve named placeholders; it may not
change quantities, fact equality, failure classifications or the zero-effect
oracle. A requirement correction needs a separately versioned rationale.

Run the same source-adapter matrix for both installations, with local connectivity
and without internet/central availability. Preparation creates no new RPC
capability. Platform-specific storage, interruption and lifetime variants remain
NOT_RUN until actually exercised on their production paths.

## Remaining verification

Concrete source custody and resource fixtures, snapshot-ID encoding, public native
reference/route bindings and precise failure types are unresolved in cases.md.
Real Send/whole-order BeginCollection atomic binding, mixed history, original
producer closure, stock admission, pinned SendReserved, persistence/RPC,
permission changes, concurrency, retry, restart, backup and owner/device acceptance
remain separate obligations. Central work remains deferred. This read-only freeze
grants no acceptance, kitchen ownership, permission, reservation or money lock.
