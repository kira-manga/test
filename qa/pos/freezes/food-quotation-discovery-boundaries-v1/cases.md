# Frozen quotation discovery boundary cases v1

Status: **FROZEN_NOT_RUN**. All four cases are unexecuted.

## Common fixtures and limits

These cases use synthetic data and the public supplied-authorization/construction
seams. They are common-code contract tests with no network or native service
substitute. Platform-specific Master/native/RPC behavior remains unverified.
There are no unresolved business decisions; concrete public-type bindings remain
to be supplied without changing the oracles.

| Fixture | Fixed value |
| --- | --- |
| Current actor A | `71000000-0000-4000-8000-000000000001` |
| Other actor B | `71000000-0000-4000-8000-000000000002` |
| Current organization O | `71000000-0000-4000-8000-000000000011` |
| Current company C | `71000000-0000-4000-8000-000000000021` |
| Current branch R | `71000000-0000-4000-8000-000000000031` |
| Other organization O2 | `71000000-0000-4000-8000-000000000012` |
| Other company C2 | `71000000-0000-4000-8000-000000000022` |
| Other branch R2 | `71000000-0000-4000-8000-000000000032` |

Use `ReadContext` for A in current scope S=(O,C,R), read key
`sales.food.quotation.profile`, version1, and exact canonical request `{}`.
Installation fixture I+ is the public handler's declared complete-installation
configuration: quotation Add writer, exact schemas and complete current/original/
native custody together. I+ is a bounded supplied premise, not a native
verification result; do not invent successful native/source outputs to bind it.

For preview construction, V and L denote otherwise valid supplied containers of
the public `values` and `lines` types. Use a nonempty V with distinguishable
existing concrete fields and a two-selection L in deliberately supplied order
`[second selection, first selection]`. Preserve independent pre-construction
snapshots V0 and L0. The fixture binding must retain those exact supplied field
values and selection order. This specification does not invent member names
absent from the public contracts; if the public types cannot be bound, report
the case unbound before execution.

## FQDB-01 — Current catalog authorization declares and projects

**References:** local #28/#6;
[Quotation installation — Read-only installation discovery](../../contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md#read-only-installation-discovery);
[Route-free Add — Compatibility and admission](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md#compatibility-and-admission).
**Layer:** bounded prepared-read contract. **Variants:** no inventory grant;
complete-installation fixture I+; no network/native execution.

Prepare the profile read through `LocalFoodQuotationProfileReadHandler` as a
`MasterReadHandler` using the common context and request. Inspect
`PreparedRead.requirements`, then supply the current A/S authorization satisfying
`CATALOG_READ/PERFORM` and call `PreparedRead.project`.

**Expected:** requirements explicitly demand `CATALOG_READ/PERFORM` in the current
scope S. An inventory permission is neither demanded nor needed. With that valid
current-actor/current-scope catalog authorization and I+, projection produces
exactly `{"installed":true}`: one mandatory Boolean `installed`, no additional
fields. The result grants no employee permission, activity, stock authority or
physical execution and stages no operation. This proves only the bounded supplied
authorization behavior; it does not attest actual Master/native verification.

## FQDB-02 — Missing or mismatched catalog authority refuses projection

**References:** local #28/#6; the same Read-only installation discovery and
Compatibility and admission sections as FQDB-01.
**Layer:** bounded prepared-read authorization. **Variants:** each row below,
keeping I+, A/S context and the prepared request unchanged.

| Supplied authorization variant | Expected projection |
| --- | --- |
| No catalog authorization | Refused |
| Inventory authorization only | Refused |
| `CATALOG_READ/PERFORM` for B in S | Refused |
| `CATALOG_READ/PERFORM` for A in (O2,C,R) | Refused |
| `CATALOG_READ/PERFORM` for A in (O,C2,R) | Refused |
| `CATALOG_READ/PERFORM` for A in (O,C,R2) | Refused |
| Catalog authorization without `PERFORM` | Refused |

Call `PreparedRead.project` with each supplied variant. Use only authorization
values representable through the public seam; an unavailable variant is unbound,
not passed. Requirements from FQDB-01 must still identify current-scope catalog
PERFORM rather than adopting the mismatched supplied scope.

**Expected:** every variant refuses and emits no successful installation profile;
neither `installed:true` nor an `installed:false` success masks the authorization
failure. No operation is staged and no business/stock/physical effect is requested.
No refusal-code spelling is assumed. Merely constructing `ReadContext`, possessing
the profile key, or supplying inventory authority cannot satisfy the catalog grant.

## FQDB-03 — Only the declared legacy and additive preview pairs construct

**References:** local #28/#6;
[Quotation installation — New operation selection and compatible continuation](../../contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md#new-operation-selection-and-compatible-continuation);
[Route-free Add — Compatibility and admission](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md#compatibility-and-admission).
**Layer:** advisory input constructor contract. **Variants:** each accepted pair
below, with otherwise valid V/L for that concrete form and pre-captured V0/L0.

| Semantic public action | formVersion | Expected construction |
| --- | --- | --- |
| Create | 1 | Accepted |
| Add | 1 | Accepted |
| Add | 2 | Accepted |
| Add | 3 | Accepted |

Construct `LocalFoodPreviewInput(action, formVersion, values, lines)` for each pair.
Semantic action labels bind to the corresponding public action values; they do
not invent enum names. Inspect the constructed input only.

**Expected:** action and formVersion are exactly the supplied values. Values equal
V0 and lines equal L0 structurally, including every supplied field, selection and
their order; no field injection, omission, normalization, selection regrouping or
version downgrade occurs. Reference identity is not required. Add3 is accepted
as advisory input without treating preview acceptance as quotation installation,
current employee permission, staging, durable Add success or physical support.
No stage/execute operation is invoked or claimed by this constructor test.

## FQDB-04 — Other preview action/version pairs refuse

**References:** local #28/#6; Quotation installation — New operation selection
and compatible continuation, as linked in FQDB-03.
**Layer:** advisory input constructor contract. **Variants:** valid V/L independent
of the invalid action/version pair; no network/native execution.

The accepted set is exactly {(Create,1),(Add,1),(Add,2),(Add,3)}. Refusal samples
are Create versions -1,0,2,3,4 and Add versions -1,0,4. Also cover each other public
action representable by the action type at versions1,2,3, if any. The oracle
applies to every representable pair outside the accepted set; sampling does not
expand that set. An unrepresentable value is excluded from constructor inputs,
not fabricated by the harness.

**Expected:** construction refuses each pair rather than returning a preview
input or accepting, converting or downgrading it. Supplied V0/L0 remain unchanged.
There is no staged operation, installation/permission grant or physical effect.
Do not infer a preview evaluator, command-schema, Master/native or durable-workflow
pass from either these refusals or FQDB-03's accepted construction.
