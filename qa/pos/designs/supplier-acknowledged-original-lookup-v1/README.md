# Acknowledged original supplier lookup — frozen specification v1

Frozen **2026-11-05**. Every case/profile/variant: **NOT RUN**. Tested revision:
**none**. [Cases](cases.md), [fixtures](fixtures.json) and this scope are frozen
together; [manifest](freeze-manifest.json) records their content identities.
Corrections require a separately versioned rationale, retaining these originals.

## Bounded requirement

A currently authenticated, authorized original owner explicitly supplies a known
supplier **operation** ID after its result was displayed and explicitly
acknowledged, and after a later supplier operation. The shared application looks
up, presents and explicitly acknowledges the **immutable original committed or
refused result**, not the supplier's current values and not a new command.

The ID is lookup data, never authority. Current Master employee/session/device/
activated-policy/resource checks and original ownership still apply. Recovery,
purchasing-read and supplier-administration grants are independent. A fresh login
does not grant recovery; historical ownership does not grant current disclosure.

This is not a new supplier mutation, setup ACK, business go-live, full purchasing
workflow or transport protocol. It preserves, rather than replaces, the frozen
native supplier expectations and continuation clarification cited below.

## Fixtures and observation rules

`fixtures.json` fixes values, schedules and counts. Each independent variant
receives its own legitimately provisioned **synthetic** allocation. Reopening
within a case uses the same original owner/stores; reset never deletes uncertainty
or clones native keys/history into another owner. No central implementation or
verification, real customer data, live money, or standby is used.

- Bind `O,C,B,M,D,E` only to the actual provisioned organization/company/branch,
  retained original Master, originating device/intent owner and employee.
  Capture real issued/current sessions and physical lifetimes separately.
- Capture every `K_*` once from **durable application preparation before first
  dispatch**. Its actor, scope, semantic digest, target and expected storage
  revision are immutable. All later lookup/ACK actions use that exact identity;
  they must not prepare, dispatch, rewrite or reenroll a supplier operation.
- Bind `S` to the genuine create result. Bind revisions immediately before each
  prescribed preparation. No zero starting revision, fixed numeric increment,
  equality with read branch cuts, or unchanged revision across ACK is assumed.
  A successful update invalidates the saved optimistic revision used for refusal.
- Capture original results only after genuine durable completion. Compare their
  **semantic business content**, not transport-envelope bytes. Expected committed
  versus refused status, identity, input values and effect counts are fixed;
  captured IDs/revisions are exact single-assignment facts, not wildcard oracles.
- The shared presentation must identify the requested original and show its
  supported original result, not merely store decoded bytes. If original-result
  fields include names/active, they must be the original values. An omitted field
  is checked in authorized durable evidence, not invented as a new DTO/UI field.
  A separately labelled current-supplier view may show later values.
- Inspect actual supplier state and original result/actor/digest/revision/
  audit-journal/outbox obligations using fresh authorized production reads and
  fresh durable connections. Return values or mocked call counts alone cannot
  prove retention or absence of business effects.

**ZERO_LOOKUP_EFFECTS:** each lookup, redisplay, failed attempt and ACK adds
**0** supplier creates/updates, **0** newly prepared business operation identities,
**0** actor/scope/digest/expected-revision rewrites and **0** native enrollments.
It adds **0** sales/orders, payments/cash movements/drawer openings, stock
movements/reservations, POs/allocations/receipts, supplier invoices/settlements/
advances/credits/opening obligations or fiscal documents; monetary and stock
quantity/value deltas are exactly **0**. Original result/effect/journal/outbox
identities persist without duplicated business obligations. Security/read audit
events and appropriate local display/ACK bookkeeping are permitted; their row
counts and storage revisions are not specified.

No tested action automatically logs in, retries an application lookup, resubmits
a mutation or acknowledges a result. Editing the ID, rendering, navigating,
closing/reopening or receiving bytes is not an explicit lookup/ACK. This fixes
application behavior, not an undocumented count of SDK packet attempts.

## Evidence boundaries

| Profile | Required observation | Limit |
| --- | --- | --- |
| **S — supporting** | L1 shared controller/presentation semantics, bounded input, action routing and stale-callback schedules | Controlled ports, synthetic callbacks and in-memory storage prove no actual gateway, Master authority, persistence, native custody or RPC |
| **I — application integration** | L2/L3, plus L5 schedules: actual shared application actions/presentation, genuine current local authentication, actual protected same-device production gateway/Master recovery and genuine retained operation storage; independent durable checks | Direct service lookup alone misses the shared application path. Controller state alone is not proof of rendered presentation. No installed/native-platform or RPC qualification is inferred |
| **R — actual additional Client/RPC** | Applicable cases separately traverse genuine admitted Client, retained selected original Host/Client, exact qualified physical attachment, official compatible P2pKit, actual Master and both durable owners | An I pass, fake delivery or decoder test cannot supply physical/RPC identity/output evidence |
| **D — installed/runtime** | Installed shared UI and native lifecycle, each declared platform/role, with genuine gateway, custody and durable history; owner/device observations separately | Non-device rendering is not installed acceptance; simulator evidence is not physical iPhone/iPad evidence |

For I, exercise the real presentation binding and the actual displayed-original
ACK action; do not mark a received gateway object as displayed in the harness.
If only controller state can be observed, report that narrower S/I observation
and leave the rendered-display assertion unverified. Genuine production-native
storage/keys/lifecycle must be evidenced separately wherever not exercised by I.

All cases use **N2** (WAN/central absent, no standby); listed variants add
N3/N4 delivery, N5 storage/restart or N7 activated authority changes. Run I/R/D
separately on Windows, macOS, Android, iPhone and iPad as applicable. Android is
API24+; other minimum OS/architecture/driver facts must be declared before runs,
not guessed. Missing required integration is not deferred device testing.
Device campaigns and owner acceptance are separate; none is passed here.

## Requirement map

References are relative to this directory. These cases cover only the named
supplier/security/recovery invariants, **not** full original scenario/gate PASS.

| Key | Exact source sections |
| --- | --- |
| **SUP** | [Supplier workflow v1](../../contracts/local-supplier-rpc-workflow-v1.md): **Scope and availability**, **Identity and current authority**, **Data and persistence**, **Compatibility and verification** |
| **READ** | [Protected reads v1.1](../../contracts/LOCAL-READ-PUBLIC-BEHAVIOR-v1.1.md): bullets **Every response**, **Record ownership**, **Read inputs**, **Data may be disclosed**, **A retired/unqualified authoritative service** |
| **DOM** | [Original domain/contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md): **§1** protected local authority; **§2.1–2.2** IDs/scopes; **§3**, **§4.2** retained private originals; **§4.8** supplier/document separation; **§5.1–5.4** immutable semantic identity, durable result/recovery, safe errors; **§6–7** scoped reads/journal/outbox |
| **ARCH** | [Original architecture](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md): **§§5–8** current identities/grants/user-switch cleanup; **§11** durable original; **§18.1**, **§18.5** same-original restart; **§19** retained recovery |
| **POL** | [Original company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md): **§§1–2** independent current grants, ACK is not resolution; **§8** explicit unknown recovery and private UI/runtime separation |
| **NATIVE** | [Native cases](../native-supplier-workflow-v1/cases.md): **NSUP-01 steps 5–13**, **NSUP-02**, **NSUP-04**, **NSUP-05**, **NSUP-07**; [continuation v2](../native-supplier-workflow-v1/continuation-clarification-v2.md): **C2-ACK**, especially continuation **4–5** and **Limits that are not relaxed**; **C2-READ** for independent protected reads |
| **Q** | [Original quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md): **§§2–5** layers/fixtures/no-effect variants; **§7 Q-DB-02/03/04/06**; **§9 Q-SEC-01/03/04/06/07/09**; **§10 Q-RES-02/04/09/10**; **§11 Q-NAV-03/06/07, Q-DI-02**; **§14**, **§16** honest platform/evidence limits |
| **OWNER** | [Local completion](../../requirements/OWNER-DIRECTIVE.md): **Test-design separation**; [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md): **all four bullets**; [device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md): **all bullets** |

Original IDs below refer to [acceptance scenarios](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md):
OWN-01/02 supply branch/account privacy; CFG-03/05/06/07 current scoped grants and
non-mutating ACK; REL-03/04/07/10 and UX-06 preserved uncertain originals and
truthful lifecycle. Financial/alert examples supply shared invariants, not a
claim this directory executes payments, alert delivery or full purchasing.

## Handoff and bounded unknowns

Use actual public actions, with no prescribed UI layout, screen, method signature,
ACK envelope, scheduler state, transport cap or numeric revision progression.
Concrete action bindings and platforms belong in execution records, not edits to
these expected results. A supplied ID does not require retained command reenrollment
or an invented authority proof.

The public sources do not define display-slot capacity, lookup eligibility while
another command is unresolved, or exact repeated-ACK response syntax. SAOL-05
therefore fixes preservation and records a missing coexistence route honestly;
it cannot supply a positive lookup/display/ACK result by inventing a bypass.
Existing original-dispatch/continuation rules remain unchanged. No supervisor
exception is invented: fixtures grant no recovery of another employee's original.

Record exact tested revision, case/variant, profile/layer, production entry points,
non-secret bindings, platform/driver, ordered fault barriers, fresh durable before/
after checks and actual result/evidence. No fixed sleeps or retry-until-green.
Use distinct **NOT RUN**, **BLOCKED**, **FAIL** and **PASS**; a missing route,
unavailable dependency or supporting-only check is not a successful integration.
Specification validation does not execute any case. Central work remains held.
