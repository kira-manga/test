# Route-free FOOD Add acceptance — version 2

Status: **FROZEN NOT RUN**. These are acceptance requirements and exact parameterized
inputs/oracles, not implementation or execution evidence. Earlier versions are
retained unchanged; no earlier fixture is used as an oracle here.

This slice covers explicit form3 installation discovery, compatible continuation,
authorized durable quoted Add, unpaid pre-send cancellation, preserved economics,
original/native custody, retry/restart and safe blocked whole-order kitchen reads.
It does not complete the broader FOOD, successful physical binding/fulfillment,
platform/device acceptance or central scope.

Use [cases.md](cases.md) for workflows and mappings,
[fixtures.json](fixtures.json) for fixed synthetic inputs and permitted bindings,
[assertions.json](assertions.json) for the executable oracle specification,
[source-manifest.json](source-manifest.json) for exact public inputs, and
[freeze-manifest.json](freeze-manifest.json) for frozen content hashes.

Every workflow must use the real protected production path, durable storage and,
where applicable, actual local RPC. A codec, DTO, in-memory fixture, source-check
success or valid signature cannot establish native business acceptance. Same-device
execution uses the protected adapter. Test-specific bindings must be captured
before dispatch and cannot change these expected outcomes.

The draft's starting revision is deliberately unspecified: use only the exact
revision in the actual successful draft response. New quotation and portion
storage envelopes are explicitly revision 1; initial preparation is revision 0.
Immutable source reference revisions are actual storage generations, independently
bound from the source rows, never aliases for recipe/SKU definition revisions.

N1/N2 exercise healthy provisioned local operation without central connectivity;
N3/N4/N5/N7 apply to their listed partition, delivery, restart/storage and authority
variants. Required production drivers, Master/client platform pairs and physical
lifecycle checks must retain their actual NOT RUN/UNBOUND status until executed.
Owner acceptance remains separate. The named original scenario/Q-gate references
are contributions to those requirements, not claims that the entire scenario or
engineering gate is satisfied by this slice.

Six unresolved public/native bindings are listed in fixtures.json. They must be
reported as UNBOUND when missing; no guessed wire fields, generations, quotation
ID algorithm, legacy bytes or accepting native defaults are allowed. Contract
corrections require a separately versioned rationale and preserve this freeze.

Write execution outcomes in a separate record identified by this freeze's hashes,
tested revision and supplied binding snapshot. Do not edit frozen cases/inputs/
assertions to accommodate a harness or implementation.
