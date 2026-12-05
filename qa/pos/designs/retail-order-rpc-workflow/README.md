# Retail order RPC workflow — frozen supplement v1

Frozen version: `retail-order-rpc-workflow-v1`. Status: **NOT RUN**. This is a
small behavioral supplement for #25, #49 and #50, not execution evidence.

Scope is the fixed `RETAIL_ORDERS` attachment: discover installed retail SKUs,
create and replace an own unlocked quote, read own orders, and recover an original
result. A quote neither reserves/issues stock nor collects money nor creates a
paid sale. Handoff, reassignment, collection, payment, refunds, FOOD preparation,
catalog publication and new pricing/inventory algorithms are outside this design.
Their selectors/actions are refusal probes only.

The routes remain `pos.retail-order.read/1`, `pos.retail-order.execute/1` and
`pos.retail-order.lookup/1`. Existing carrier versions, command keys, storage-profile
discriminators, bounds and `NeverReinvoke` behavior must be preserved. Descriptive
fixture labels are not proposed wire formats, routes, classes or APIs.

The nine `RO-S-*` cases are **SUPPORT**: focused contract/port oracles. Passing them
cannot establish production persistence, native composition, real RPC, SDK Receipt
ordering or installed-device acceptance. The three `RO-P-*` cases are
**WHOLE_PRODUCTION_L3**: each must exercise its complete scoped workflow on the
actual original native Master and selected Client, admitted real P2pKit RPC and
production durable storage. Additional L2/L4/L5 observations are identified in the
bindings. "Whole" refers to this attachment, not a whole original business scenario.

Every original scenario mapping below is partial supporting coverage. This
supplement does not close any original traceability row or the 141-scenario campaign.
Required original variants, platforms, other domains and central obligations remain
separate. Central implementation and verification remain held.

The numerical fixture uses hypothetical 14% tax, exact EGP minor units and
independent arithmetic. Two units at 11.40 inclusive plus 0.250 kg at 10.00
exclusive yield net 22.50, tax 3.15 and quote 25.65. Replacing with one unit plus
0.500 kg yields net 15.00, tax 2.10 and quote 17.10. All stock and money baselines
remain unchanged.

Application acknowledgement is distinct from an SDK transport Receipt. An
application ACK follows validation and durable remembrance of the exact original;
neither ACK nor Receipt removes independently durable business results, effects or
history. A client-journal observation cannot qualify durable application acceptance
before terminal SDK Receipt. The contract names P2pKit #543 as a real integration
dependency; there is no substitute or bypass in this design.

Sources and section citations used by the cases:

| Source ID | Approved source |
| --- | --- |
| R | [Retail behavior contract](../../contracts/local-retail-order-rpc-workflow.md), Fixed selection and exact existing formats; Current authority and honest effects; Original result and recovery; Verification boundaries |
| B | [Access carrier](../../contracts/local-business-rpc-request-carrier.md), existing version-1 bearer copy and exact 52-byte requirement |
| A | [Acceptance register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01–03, STK-05, TAX-01/03/04/07, REL-03/04/08/10, CFG-05/06/07, CAT-01/03 and UX-05/06; only the subsets mapped in bindings |
| O | [Operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md), §§2, 3, 5, 8 and 10 |
| C | [Company policies/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md), §§3, 6 and 8 |
| D | [Domain/contract blueprint](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 4.3–4.4, 5.1–5.4, 6, 7 and 10 |
| Q | [Quality plan](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §§2–7, 9–12, 14 and 16; exact Q-gates in bindings |
| T | [Original traceability](../../requirements/original/POS_TEST_TRACEABILITY.csv), the mapped original scenario rows; required full-row coverage remains unchanged |
| U | [Owner directive](../../requirements/OWNER-DIRECTIVE.md), local completion and Test-design separation |
| M | [Master authority](../../requirements/OWNER-MASTER-AUTHORITY.md), current authority independent of Client UI and preserved original-result recovery |
| V | [Device-verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md), separate implementation/runtime/owner evidence and honest unrun status |

Files are [cases](cases.md), [fixtures](fixtures.json), [bindings](bindings.json),
[outcomes baseline](outcomes.json) and [freeze manifest](freeze-manifest.json).
The manifest freezes these five files before harness binding. Preserve this version;
a correction needs a new independently derived version and rationale. Record actual
runs in the qualification campaign without rewriting these frozen expectations.

Binding prerequisites are the existing exact selectors/keys, explicit installed
storage-profile tags, canonical encoders/readers, enabled retail channel, established
bounds and native composition. Obtain those facts without changing the frozen
business inputs/assertions. Their absence is an unresolved binding dependency, not
permission to guess an API or widen a profile. No new owner policy decision is needed
for this supplement. Minimum OS versions are not specified by these inputs: each
future platform run must record the supported minimum OS and actual environment.

Genuine native composition #55/#56/#57 and P2pKit #543 remain implementation
dependencies. Real local qualification belongs in #59; pending installed
emulator/simulator/device cases in #63; owner acceptance in #61. Missing integration
or a known failed required non-device check cannot be relabeled deferred device
testing. All outcomes in this version remain **NOT RUN**.
