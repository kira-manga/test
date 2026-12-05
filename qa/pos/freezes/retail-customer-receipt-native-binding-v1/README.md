# Retail customer-receipt native fixture binding — frozen v1

Specification status: **FROZEN**, 1 November 2026. Requirement-derived parametric rules are frozen before execution; concrete native bindings remain UNBOUND.
All application, integration, platform and owner outcomes are **NOT_RUN**.
Native bindings, tested production revision and execution evidence are **UNBOUND**.

## Supported / not supported

**Supported by the reviewed normative contracts:** a separately versioned native
fixture using genuinely generated identities, verified native/shared identity
mappings, genuine paid-retail Finalize provenance, an employee's actual UTC receipt
attestation fixed before dispatch, and the actual Master commit time. Exact
quantities, money, authorization and immutable-recovery expectations remain fixed.
[bindings.md](bindings.md) specifies this bounded candidate and its binding order.

Lawful retry/restart recovery preserves the exact original operation/body/actor
under current authorized access. The prohibition is reuse of the same OperationId
with a different semantic body or actor, not replay of the original request
(C; D§§2.1, 5.2).

**Not supported:** silently replacing literal identities, calendar instants,
policy/authority numbers or exact boundaries in an earlier frozen oracle; forcing
native identifiers or shifting clocks to fit it; manufacturing Finalize or current
authority; or claiming native execution or PASS from this design.

The reviewed normative contracts do not prescribe particular January 2026 receipt
dates or literal native scope/employee/device UUID values. This is a conclusion
about those contracts, not an assertion about uninspected frozen cases. D§2.1
requires generated DomainIds and durable initiating OperationIds; D§2.2 requires
verified mappings for existing shared identities. Q§4.1 requires a versioned seed,
stable identities and a known ledger cut, not arbitrary injection of every native
identity. Deterministic clocks/IDs at L1 do not establish native L2/L3 evidence.

The [restart v1 specification](../retail-customer-receipt-restart-v1/README.md)
and every earlier case, fixture and expected result remain unchanged. This new
candidate is not an override, an executable binding of those literal fixtures or
authorization to adopt a new oracle. A separately reviewed/versioned decision is
required before execution can use it.

## Requirement mapping

| Reference | Normative source and relevant behavior |
| --- | --- |
| C | [Receipt public contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md): Public write contract; Success, failure and recovery; Protected read contract; Required verification. Genuine original, pinned observation, current separate grant, inclusive time bounds, atomic immutable evidence and no stock/money/entitlement effects. |
| D | [Domain blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§1, 2.1–2.2, 4.1–4.2, 5.2–5.3, 7–8: legitimate trust, generated identities, separate device/account identity, current authority, durable results and complete recovery. |
| P | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §7: legitimate setup, explicit Cairo zone, Master/users/recovery/client pairing, opening stock/float and isolated training. |
| O | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §8: collection reserves stock and genuine Finalize consumes it once. |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§3, 4.1–4.3, 5, 7: layer-appropriate real dependencies, versioned fixtures, network/platform variants, retry/failure and durable verification. |
| G | [Technology guide](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md) §6, final time paragraph: UTC/timezone business instants, separate monotonic deadlines and no wall-clock-derived authority. |
| M | [Master authority directive](../../requirements/OWNER-MASTER-AUTHORITY.md): independent current Master enforcement for sessions, admission, permissions, retries, stale clients and in-progress changes; historical authority is not a current grant. |
| S | [Original scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) RET-01/02/09/10/11/12/13, OWN-10, REL-01/03/04/08/09/10, CFG-05 and corresponding [traceability rows](../../requirements/original/POS_TEST_TRACEABILITY.csv). These are coverage references, not executed outcomes. |
| OWNER | [Local owner directive](../../requirements/OWNER-DIRECTIVE.md) and [original manifest](../../requirements/original-manifest.json): synthetic local qualification, independent frozen expectations, genuine integration, central hold and separate owner acceptance. |

## Bounded execution obligations

Use a legitimately provisioned isolated local branch or a separately qualified,
authenticated provisioning source. Missing legitimate setup stays UNBOUND; do not
invent a cloud service, default administrator or copied credential. Central
implementation and verification remain held pending owner testing and separate
explicit authorization. An already provisioned branch needs no recurring cloud
lease (D§1; P§7).

Instantiate both **FOUNDER** and **ENROLLED** with actual account lifecycles. Use
production persistence/runtime at **L2**, the protected same-device adapter or real
admitted-client P2pKit path at **L3**, and WAN/central unavailable with no standby
(**N2**). Restart/history UI and fault/recovery coverage additionally require the
applicable **L4/L5**, **N3–N7** bindings and fresh processes/connections. Actual
platform/lifecycle/restore and owner checks require their named **L6** environments.
All required ALL-MASTER/ALL-CLIENT variants under Q§4.3 remain NOT_RUN here; one
native run would not qualify the entire platform matrix.

Freeze this candidate's parametric rules, exact business values, authorized evidence
sources and fault schedule before execution. Bind generated identities, the actor
and exact request before first dispatch. A future commit timestamp cannot be
preselected: predeclare its authoritative capture method, record the actual original
value once from genuine durable evidence, then require exact retention on every
authorized replay/restart. Merely echoing a response is not an independent success
oracle. Unqualified source, time, wire, fault and device bindings remain UNBOUND.

This candidate does not complete exact timestamp-equality, multi-calendar-date,
one-second schedule, future-refusal crossing, byte-boundary, portion-capacity or
all restart/restore cases. Their preserved requirements and verification gaps are
listed in [bindings.md](bindings.md).
