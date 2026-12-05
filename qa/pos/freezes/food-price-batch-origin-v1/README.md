# Frozen FOOD immutable price-batch origin cases — v1

Frozen on 31 October 2026 for the structural origin-classification boundary of
#28/#6. [cases.md](cases.md) fixes fourteen stable cases, their inputs and expected
outcomes before execution. FBO-001–009 are **NOT_RUN**. FBO-010–014 are **UNBOUND**.
There is no tested revision or execution evidence for this freeze.

The structural oracle is whether exactly one explicit original producer agrees
with the generation-one retained price batch and has a recognized producing
profile. Its successful result is exactly `ROUTED_CREATE_OR_ADD` or `QUOTED_ADD`.
It grants no source custody, native ownership, current SQL absence, permission,
writer activation, Send or collection support.

Requirements and citations:

- `L`: [original quotation loaders and batch origins](../../contracts/FOOD-ORIGINAL-QUOTATION-LOADERS.md), especially **Immutable batch origin**, **Current and literal-original closure** and **Verification limits**.
- `M`: [original quotation membership](../../contracts/FOOD-ORIGINAL-QUOTATION-MEMBERSHIP.md), **Exact structural batch**, **Construction shape for structural test bindings** and **Verification limits**.
- `W`: [quotation wire](../../contracts/FOOD-RECIPE-QUOTATION-WIRE.md), **Immutable quotation**, **Existing public construction constraints** and **Proposed quotation storage**.
- `A`: [route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md), **Compatibility and admission**, **Authentic capture and durable representation**, **Original ownership and reads** and **Later physical ingress**.
- `D`: [owner local verification directive](../../requirements/OWNER-DIRECTIVE.md), **Test-design separation (mandatory)** and the local/central boundary.
- `OS`: [original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§3, 5–6 and 12.

The unchanged [membership-v1 cases](../food-original-quotation-membership-v1/cases.md)
provide permitted literal quantity/price examples, not an origin producer. Their
batch and producing-operation IDs are intentionally distinct. This new fixture
uses one UUID for both the batch ID and its original producing operation; it does
not amend or execute that earlier freeze.

FBO-001–009 specify exact observable business facts independently of producer
serialization. The permitted public inputs do not fully declare the legacy and
normalized producer record constructors, complete canonical command frames or
the original request digest framing. Those missing facts must not be invented.
FBO-010 records the resulting byte/digest binding gap. A later executor may wire
public constructors/codecs to the frozen business facts, but cannot generate an
expected classification from the implementation or change the expected result.
If a public constructor refuses a negative shape before classification, record
that separately; it does not establish execution of the classifier for that
variant. A new independent specification is required for unresolved raw frames.

FBO-011–014 separately retain genuine current-loader, literal-original-loader,
native source/writer census and queued whole-original completion obligations.
No authentic immutable row/cut/native fixture is supplied here, and synthetic
business values cannot bind those cases. Structural success is not an integration
pass. Supported platforms, durable persistence/RPC, authorization, local-network
faults, retries, termination/restart, concurrency and backup restore remain
unverified. History references #51/#59 and owner acceptance #61 remain separate.
Central implementation and verification remain held.

No business decision remains unresolved for the specified structural outcomes.
The missing public producer framing and authentic execution fixtures are explicit
binding gaps. Preserve v1 when later specifications or outcomes are added.
