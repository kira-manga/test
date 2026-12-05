# FOOD recipe quotation immutable and literal-original verification — v1

Additive verification prerequisite for #28. Frozen before execution; execution is
**NOT_RUN**, all execution binding is **UNBOUND**, and tested revision is absent.
This specification enables no saved Add, stored profile, stock, kitchen send or
settlement. Central implementation and verification remain held.

The version contains 18 case families and 275 explicit variants. Case IDs
`FQO-01` through `FQO-18` identify this specification. No original business scenario
or engineering gate ID is invented: those registers were not assigned. Coverage
maps to the original source sections and behavior-only contracts below; it does
not claim coverage or execution of all 141 original business scenarios.

Read [cases.md](cases.md) for actions and observable oracles, [fixtures.json](fixtures.json)
for complete fixed logical data and finite mutation/platform lists, and
[freeze.json](freeze.json) for source/artifact digests and the frozen identity.
The fixture includes no private signing material or real customer/business data.

## Fixed fixture and numeric oracle

Two ordered one-serving portions share the first portion as their commercial-line
anchor. That anchor is an actual member of the same batch. The signed recipe uses
four-serving yield and three ordered ingredient components: flour dough, oil, and
flour dusting. Flour appears in two components with different component UUIDs.
Per portion the exact required amounts are 150 g flour, 30 mL oil and 50 g flour;
two portions total 400 g flour and 60 mL oil. No stock balance or route is supplied.

Selected SKU membership is the distinct union of output, pricing, flour and oil:
four signed catalog publications, plus exactly one signed food publication with
its original producer operation. All roles, unit facts, key IDs, publication IDs,
source generations/digests/authors, route-key UUIDs, notes and source rows are
explicit in the fixture. Human route labels are not values of a DomainId field.

At the original recorded time, the two-serving company tier is 10,000 minor EGP
and its eligible branch override is 11,000. Summed serving quantity is 2 and
original net/payable is exactly 22,000; synthetic tax, discounts and charges are
zero. Incorrect independent per-portion pricing produces 24,000 and company-only
fallback produces 20,000; both fail the original oracle. Today's company revision
6 tier is 14,000, superseding the stale revision-5 branch override: a fresh capture
has 28,000. Earlier preparations and original comparisons retain 22,000.

## What each verification layer can establish

| Layer | Frozen expectation | Limit |
| --- | --- | --- |
| Bounded cryptographic/structural comparison | Exact immutable signature, company/key/reference/fact/member/quantity comparisons; explicit signed negative vectors | Synthetic key/publication/DTO data proves no native acquisition or Master authority |
| Bounded original/price/resource comparison | Literal original cursor/current/publication joins, original-time 22,000, exact original ordering/bytes, complete six/seventeen logical resource sets | Actual public encodings and native resource schema remain unbound |
| Genuine source/native/persistence integration | Actual production installed sources, real original-loan ownership/lifetime, native durable resources and zero business effects | Missing actual production fixture is UNBOUND, including every unexecuted platform |
| Genuine local RPC/compatibility | Actual permitted production communication, unchanged old routed bytes and refusals, recovery without effects | No new RPC or saved profile is invented; missing old goldens remain UNBOUND |

The included Ed25519 vectors have a complete, explicit **fixture** signing format.
They are not a claim about production canonical publication bytes or the installed
signing scheme. A later binding may encode the frozen logical inputs using actual
public canonical record/signing formats, while retaining every input, ordered
comparison, rejection and numeric outcome. Record which encoding/signature/resource
assertions remain unbound; do not edit the frozen fixtures to fit implementation.

Production price-byte equality is a relational oracle: compare with the genuine
original baseline produced by the unchanged pricing engine from these fixed
logical inputs at the original recorded time. Keep the exact original byte string
and ordered price-source facts; no invented wire representation is asserted.
Native original acquisition/custody must be evidenced separately. Constructing an
original DTO, attaching a signature or fabricating a recovery-resource list cannot
pass genuine original integration.

Original-historical comparison has six logical resources: the food publication,
four SKU publications and their shared company/signing-key row. Literal original
capture has seventeen: those six plus the original cursor, current recipe, four
current SKU rows, company price context, branch override, pricing activation, tax
policy and charge policy. Complete actual production dependency/native closure
must be proven during binding. No route, warehouse, station, stock or settlement
resource is manufactured. Future saved-operation custody for quotation, portion,
order, batch, writes/claims/results remains separate.

## Observable failures and zero effects

All missing, corrupt, incompatible, signature, I/O and loan-lifetime failures are
failures/refusals, never success, normal nullable absence or a new-price substitute.
A constructor/shape rejection is recorded as structural evidence and cannot be
credited as immutable source comparison. Source checks do not decide current
employee/branch activity permission; protected Master work still checks it.

For success and rejection alike, every existing business row/state remains equal.
All order, portion, quotation, price-batch, operation-result, business audit/outbox,
reservation, issue, task, stock, collection, payment, money, stored-profile,
migration and authority-grant deltas are zero. Send/BeginCollection availability
is not enabled by source verification. Native read-loan lifecycle metadata is
not a business effect or a proof of settlement.

## Sources and unresolved binding

- `requirements/OWNER-DIRECTIVE.md` — local scope and mandatory independent
  design/freeze, real business/integration evidence, platform/recovery boundaries.
- `requirements/original-manifest.json` — original archive byte/digest identity;
  both assigned originals match their manifest entries.
- `requirements/original/POS_OPERATIONAL_SPECIFICATION.md` §§3, 5, 6.1, 8 and 10 —
  original economics, separate preparation/settlement, exact recipe/quantity and stock rules.
- `requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md` §§1–3, 6 and 8 —
  current Master authorization, company price priority, exact unit/capability facts
  and truthful original recovery.
- `requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md` — blocked unpaid FOOD drafts/adds,
  no stock/payment and kitchen support before sending; no authority bypass.
- `contracts/FOOD-RECIPE-QUOTATION.md` — shared facts, authentic installed preparation,
  immutable capture, no durable Add/profile and explicit verification boundaries.
- `contracts/FOOD-RECIPE-QUOTATION-KEY-IDENTITIES.md` — exact DomainId UUID route identities.
- `contracts/FOOD-RECIPE-QUOTATION-ORIGINAL.md` — all three mandatory source checks,
  immutable facts, literal original joins/economics/resources and genuine boundaries.

Gaps `G1`–`G8` in fixtures identify concrete format, resource, pricing, installed
source, native/platform, old golden, caller/RPC and typed-selection bindings. All
are UNBOUND. Branch restrictions/draining and nonmonetary original-result access
after permission revocation remain unresolved owner decisions outside this source
prerequisite; no acceptance rule is guessed. Unrun, refused, failed, unbound and
central-held work never counts as a passing result.
