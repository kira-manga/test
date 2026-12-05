# Frozen FOOD original-quotation membership cases — v1

Frozen on 31 October 2026 for the structural part of #28/#6. The eight cases in
[cases.md](cases.md) cover exact original batch membership across actual quoted
and routed FOOD bodies. FQM-001–007 are **NOT_RUN**; FQM-008 is **UNBOUND**.
No tested revision or execution evidence exists for this freeze.

Requirements:

- `M`: [original quotation membership](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md), including its construction supplement.
- `W`: [quotation wire](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md).
- `A`: [route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md).
- `C`: [original routing correspondence](../../contracts/FOOD-QUOTATION-ORIGINAL-ROUTING.md).
- `R`: [routing preparation](../../contracts/FOOD-QUOTATION-ROUTING-PREPARATION.md).
- `D`: [owner local verification directive](../../requirements/OWNER-DIRECTIVE.md).

The unchanged [routing values v2 cases](../food-routing-preparation-values-v2/cases.md)
provide Q, S, original references and routing A/B. The unchanged
[original correspondence v1 cases](../food-original-routing-correspondence-v1/cases.md)
provide directly specified candidates and tampering vectors. Their previous
versions and outcomes are preserved. Section citations to the original operational
specification below are incorporated through these requirements; this supporting
freeze does not execute whole original business scenarios or engineering gates.

FQM-001–007 bind to the actual same-module store boundaries using lawful synthetic
values. A public constructor's refusal must be recorded separately from a call to
the membership boundary. FQM-008 requires genuine production current-history,
writer/source/native evidence; dummy signatures or fabricated native certificates
cannot bind it. Supported platform/device execution, local persistence/RPC,
concurrency/retry/restart/fault/backup and owner acceptance remain unverified.
Central implementation and verification remain held under the owner directive.

Inputs, actions and expected results are frozen before execution. Any specification
correction requires a new independently derived version retaining this one.
