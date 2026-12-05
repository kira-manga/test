# Employee policy activation and cold restart — frozen v1

Frozen specification: **employee-policy-restart/v1**, 1 November 2026, for the requirement-supported business assertions;
execution bindings remain **UNBOUND** and all outcomes **NOT_RUN**. The missing
bindings in [bindings.md](bindings.md) prevent executable integration claims, not
freezing the business rules. No production verification or owner acceptance is
claimed.

This focused design verifies that lawful activated employee policies survive a
cold restart, for an initially provisioned employee and an employee genuinely
enrolled afterward. It verifies current Master enforcement when a client retains
old grants, misses notifications, reconnects, or keeps an existing RPC connection.
Revocation must serialize with business commit, preserve prior results, and never
be undone by reopening, re-login, refresh, or historical-result recovery.

`P0[F]`, `P1[F]`, `P0[E]` and `P1[E]` name each employee's complete effective
policy before/after that target's lawful activation. F and E need not share a
revision number, release or transaction. Atomicity applies to a bound complete
activation unit; cross-account grouping is UNBOUND. After both independent changes
have genuinely activated, the final fixture has F denied and E allowed. Legitimate
intermediate F/E combinations are not failures of atomicity.

Required active scope is delegated local policy activation and local Master
enforcement/persistence. Central-origin publication, backend verification and
central status endpoints remain held. A future authorized check of an existing
authenticated synthetic package at a local consumer cannot establish central
publication or central integration.

The six cases use the public counter customer-receipt workflow as a concrete
protected operation. Report/cost access has a separate required binding; receipt
access does not stand in for report, export or subscription authorization. These
cases cover the cited portions of the original register, not every original
scenario or the complete local system.

## Sources

References in the cases use these aliases and the stated sections. All paths are
relative to `qa/pos`.

| Alias | Source | Applicable sections or gates |
| --- | --- | --- |
| OWNER | [Owner directive](../../requirements/OWNER-DIRECTIVE.md) | Local scope; mandatory test-design separation, persistence/RPC and restart/revocation verification |
| MASTER | [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md) | All four enforcement bullets; production versus controlled-port evidence |
| POL | [Company policies](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) | §1 delegation/current activated policy; §2 reports/exports/alerts/caches; §7 setup and no wizard rerun on restart |
| ARCH | [Production architecture requirements](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) | §§6–9 local enrollment, current permissions and sessions; §14 validated atomic activation; §18.1 restore current policies before writes |
| BLUEPRINT | [Domain and contract requirements](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) | §§4.1–4.2 accounts/policies/admission/session lineage; §§5.1–5.4 trusted actor, transactional rechecks, original results and authorized recovery |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) | §3 layers; N1/N5/N7; Q-DB-02/03/04/06/10; Q-SEC-03/04/06/09; Q-RES-01/02/10; Q-NAV-07; Q-DI-02 |
| SCENARIOS | [Original acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md) | CFG-03/04/05/06; OWN-01/02; CASH-06; REL-01/03/04/07/09/10, as bounded in each case |
| AUTH-STORAGE | [Authentication storage behavior v1](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md) | Current dependencies, uncertain commits, retained state, protected profiles and no bearer resurrection |
| RENEWAL | [Session renewal identity v1](../../contracts/LOCAL-SESSION-RENEWAL-IDENTITY-v1.md) | Both tokens/session identity rotate; original actor/device/branch/deadline and pending-operation evidence remain |
| RECEIPT | [Customer-receipt contract](../../contracts/LOCAL-RETAIL-CUSTOMER-RECEIPT.md) | Public writes/reads; separate current grants; immutable observations; atomic result/audit/outbox and current-access recovery |

The original manifest is the source inventory. Original requirements are
unchanged. Original procedure names such as `auth.me` and `operation.get` are
proposals in those sources; this design does not assert that a particular
production route, payload or policy-management API already exists.

## Required evidence layers

| Layer | What these cases must observe | What a pass at this layer does not establish |
| --- | --- | --- |
| L1 | Independently supplied current-policy/session inputs, permission decisions, exact quantity/money arithmetic and allowed serial histories | Native persistence, enrollment, restart, qualified keys, RPC or UI behavior |
| L2 | Actual production authentication and receipt services, production SQLite transactions/driver, retained protected state read from a fresh connection | OS key-provider qualification or real LAN delivery unless those are also exercised |
| L3 | Protected same-device adapter separately from real admitted/encrypted P2pKit RPC; current Master state at the business boundary | A controlled port is insufficient for real RPC; RPC success alone is insufficient for durable current state |
| L4 | Installed local application workflows, correctly scoped current session, editor/read-only state, sensitive-view cleanup and unresolved-operation UI | Full company administration or central service verification; those remain separately held |
| L5 | Real process termination, request/response loss, bounded barriers and storage faults; independently observed commit ordering | Device power-loss behavior or unavailable native platform behavior |
| L6 | Actual Windows, macOS, Android phone/tablet, iPhone and iPad native storage/keys and supported restart/reopen lifecycle | One platform's result does not qualify another platform or role |

Run the L2/L3/L5 obligations separately for each supported Master platform and
applicable same-device/client role. Record WAN-off/LAN-healthy and
client-partition/reconnect variants distinctly. A cold restart destroys the
application process and its memory, then launches a new process using the same
durable branch state; reconstructing a service or reusing an in-memory store does
not count. Android/iOS reopening requires an actual supported launch trigger.
Power loss and backup restoration are separate original obligations, not passes
implied by these cold-process cases.

## Artifacts and freeze boundary

- [fixtures.json](fixtures.json) defines synthetic setup, policy differences,
  immutable receipt inputs and independently calculated no-effect totals.
- [cases.md](cases.md) defines stable case IDs, actions, expected observations and
  failure/network variants.
- [bindings.md](bindings.md) lists precise public prerequisites without guessing
  enrollment, activation, revocation or recovery API semantics.
- [outcomes.json](outcomes.json) records every case as NOT_RUN.

These business assertions are frozen before harness wiring. Before execution, resolve
bindings with behavior-only contracts and version/freeze the concrete fixture
identities, timestamps and wire assertions. Retain this candidate and any prior
outcome. Harness wiring must preserve these oracles; a contract correction needs
a separately versioned rationale. Never replace an unavailable required boundary
with a test-only policy/authentication service.
