# FOOD quotation kitchen observation — frozen specification v1

Frozen on 31 October 2026 for the bounded current own-check diagnostic in #28/#30,
with original-custody and automated-integration obligations in #51/#59/#42.
This is a requirements-derived specification. Every executable case is **NOT RUN**;
there is no tested application revision or production acceptance result.

The diagnostic must close the authentic original quotation sources for the whole
order before releasing a current observation. Ready saved quotations produce
`UNKNOWN`; absent quotation binding, applicable routing or required execution
support produces `UNAVAILABLE`. Neither result grants a subsequent mutation.
The read performs no binding, repricing, stock, kitchen, collection or money work.

The freeze contains 22 bound cases and one partially bound case. FQKO-023 retains
the unresolved exact status for an empty unpaid draft; its zero count, protected
identity and passive-read assertions remain bound. No expected result is relaxed
because a real fixture or execution path is unavailable.

- [Cases and requirement mapping](cases.md) define stable actions and assertions.
- [Synthetic fixtures](fixtures.json) define IDs, selection quantities, economics,
  source states and failure schedules.
- [Source and artifact manifest](source-manifest.json) binds the permitted behavior
  inputs and this version's case/fixture bytes.

The executor must use real local production Master ownership, durable storage,
admitted RPC and the protected same-device adapter. Signed DTOs, projected routing
values, cached discovery, in-memory repositories and detached point readers cannot
qualify original custody or kitchen installation. An unavailable authentic fixture
is recorded as `UNBOUND`/`UNVERIFIED`, never as a passing substitute.

Execution records must identify the tested revision, fixture/native-source revision,
case and variant, platform/role/driver, network/failure profile, actual result and
verification gap. Complete source closure and durable side-effect checks are
required even for detail pages containing one portion. Native/platform and owner
acceptance remain separate; central implementation and verification remain held.

Cases, inputs, assertions and expected outcomes in v1 are frozen before execution.
A correction must retain v1 and add a separately versioned requirements rationale;
an executor must not edit an oracle to fit observed behavior.
