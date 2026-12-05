# Sources, independent binding gaps and verification layers — v1

Only the assigned rules, owner directive, relevant original requirements and behavior-only read contract supplied expectations. The copied contract is the clarified pre-freeze input. Source identifiers below refer to project paths relative to the repository root; section anchors avoid accidental line shifts in originals.

| Citation | Source and exact requirement |
| --- | --- |
| C-01 | `qa/pos/contracts/LOCAL-MANAGER-ORDER-REVIEW-v1.md`, Public behavior, lines 8–9: separate key `sales.order.manager-review` v1; old `sales.order.read` v1/v2 unchanged. |
| C-02 | Same, lines 10–12: one typed orderId; strict canonical sales serialization; 2048-byte input bound; no caller authority fields. |
| C-03 | Same, lines 13–18: current trusted local employee/session/device/policy and branch; exact ORDER_REASSIGN/PERFORM, order target, stored order business revision (view revision, not raw driver generation), normalized digest and review purpose. |
| C-04 | Same, lines 19–21: authorized foreign owner is allowed; old owner/intended-recipient reads unchanged; no general owner-private grant. |
| C-05 | Same, lines 22–26: exactly one existing LocalProfiledOrderV2, actual source, explicit LEGACY_BOUNDED/NORMALIZED, no continuation, original fields preserved. |
| C-06 | Same, lines 27–30: true retail absence only after revision-zero exact target authorization; invalid/incomplete/incompatible/unjoined sources fail closed. |
| C-07 | Same, lines 31–32: FOOD-only identifier is not retail and exposes no FOOD source. |
| C-08 | Same, lines 33–35: no command/order/owner/handoff/payment/stock/cash/journal/business-audit/outbox mutation; existing ordinary security-denial recording is allowed. |
| C-09 | Same, Limits and completion, lines 39–51: no invented history/eligibility; separate reason-bearing audited OWN-06 transition remains; current roster must use same stock-loan facade; actual production persistence/RPC checks remain separate. |
| O-OWN-01 / O-OWN-03 / O-OWN-06 | `qa/pos/requirements/original/POS_ACCEPTANCE_SCENARIOS.md`, Identity, order ownership and table/bill operations, named rows; OWN-06 is permission/reason/audit reassignment and original cash-session attribution, not this read. |
| O-OPS-02 | `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md`, sections 1–2: branch-local account scope, owner-private access, scoped manager projections and preserved actor/cash custody. |
| O-BLUEPRINT-02 | `qa/pos/requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md`, sections 2.1–2.2: canonical lower-case UUID identifiers, exact EGP minor units/quantities, revisions and trusted tenant scope. |
| O-BLUEPRINT-04 | Same, section 4.4: existing owner/revision, pinned selection/quotes and collection/handoff histories; review does not manufacture missing records. |
| O-BLUEPRINT-10 | Same, section 10: separate compatible wire/read/history versions; incompatible records are not silently rewritten. |
| O-POLICY-01 / O-POLICY-03 | `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md`, sections 1 and 3: current locally activated permissions; initial EGP; protected original quote snapshots preserved against current prices. |
| O-ARCH-09 | `qa/pos/requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md`, sections 8–9: private identity/session separation, current local policy, missed central revocation pending until activation, no mandatory cloud recheck. |
| Q-LAYERS | `qa/pos/requirements/original/POS_TEST_AND_QUALITY_PLAN.md`, sections 2–3: independent observable ledger assertions and L0–L6 boundaries; unit/domain-only evidence does not prove production paths. |
| Q-F-ORDER / Q-F-PAY / Q-F-CATALOG | Same, section 4.1, F-ORDER/F-PAY/F-CATALOG: owner/handoff/reference fixtures, preserved collected facts, exact selections. |
| Q-N1 / Q-N2 / Q-N4 / Q-N5 | Same, section 4.2, named network/failure profiles: healthy local Master with WAN/standby unavailable, duplicate/lost delivery, restart. |
| Q-PLATFORMS | Same, section 4.3: each production driver/master/client role; one-device uses protected local adapter; physical iPhone/iPad qualification remains distinct. |
| Q-DB-02 / Q-DB-04 | Same, section 7, named gates: identities/relations/corruption fail safely and real durable platform storage/restart. |
| Q-SEC-01 / Q-SEC-02 / Q-SEC-03 / Q-SEC-05 / Q-SEC-06 / Q-SEC-07 | Same, section 9, named gates: trusted devices, offline real RPC, actual sessions, bound grants, current activated revocation and malformed/oversized input. |
| Q-RES-04 / Q-RES-13 | Same, section 10: reconnect revalidates authority; incompatible protocol/source updates never corrupt records. |
| Q-TRACE-OWN-06 | `qa/pos/requirements/original/POS_TEST_TRACEABILITY.csv`, OWN-06 row: AUTH/SALES, real L1–L5 local roles, BASE-OFFLINE/N4/N5/N7, original stock/payment/cash attribution; NOT RUN initially. This design covers only the assigned read prerequisite. |
| QA-ISOLATION | `qa/pos/AGENTS.md`, Permitted design inputs / Required test specification; `qa/pos/requirements/OWNER-DIRECTIVE.md`, Test-design separation: independent frozen oracles, actual production integration and honest unverified outcomes. |

The synthetic quote arithmetic is independent: F_L quantity 2 × EGP 100.00 = EGP 200.00 (minor 20000), with no tax/discount; F_N quantity 3 × EGP 12.50 = EGP 37.50 (minor 3750), minus original EGP 2.50 (minor 250) = EGP 35.00 (minor 3500), no tax. These are fixture values, not inferred application schema or transfer rules.

## Unbound public-contract facts

| ID | Missing fact and rule before execution |
| --- | --- |
| U-CODEC | Concrete existing strict sales request/result grammar, full LocalProfiledOrderV2 schema, semantic digest definition/version and independent byte/digest vectors. The request's typed single orderId is frozen; do not derive expected bytes from app serializers. Independently supply vectors before claiming canonical compatibility or digest execution. Error/null/continuation encoding is also unbound; no result codes are invented. |
| U-TARGET | Concrete existing permission target-domain representation and normalized digest proof structure. The exact order domain/target binding is frozen semantically; no invented enum, permission engine shape or proof construction is allowed. |
| U-OLD-READ | Original behavior-only `sales.order.read` v1/v2 request/result vectors, permitted owner/recipient preconditions and recipient projection limits. New-route authorization cannot be used to fill them. Preserve original expected schemas/conditions; obtain independent contracts before these compatibility checks execute. |
| U-BOUND | Exact accepted 2047/2048-byte vectors and raw >2048/multibyte vectors for the existing codec. No speculative whitespace/padding/identifier grammar is made an oracle. Over-limit rejection is frozen; at-limit acceptance is conditional on independent validity. |
| U-STORAGE | Independently validated complete legacy/normalized source fixture packet, required projection members/joins, incompatible-version definitions, raw-driver-generation mapping where present and full stored projection oracle. Concrete production tables/entities are not read or invented here. Incomplete/unjoined/bad-profile fixtures must prove authoritative root presence separately. |
| U-FOOD-OUTCOME | The supplied contract states no FOOD exposure but does not choose a successful authorized retail-empty result versus typed failure for FOOD-only IDs. Freeze only the no-disclosure/no-retail/no-effects invariant; a particular outcome needs an independently specified clarified version. |

## Unbound execution facts

| ID | Required genuine integration binding |
| --- | --- |
| U-AUTH | Real isolated synthetic provisioning and verification of current trusted employee/session/device/branch/activated policy and target-bound grant states, including actual revocation/denial. No current-actor/session construction or default admin is supplied by this designer. Controlled authorization doubles cannot close this binding. |
| U-RUNTIME | Exact tested revision, dependency release, actual production roster/facade composition, protected same-device adapter, actual P2pKit RPC/serialization/error mapping, platform drivers and deterministic lifecycle/network harness. The designer did not inspect these or execute them. Use suitable official dependencies, not a maintained POS SDK fork. |

Execution bindings may connect frozen semantic assertions to actual production ports. Missing expectation vectors or behavioral choices require a separately versioned independent clarification/fixture, retaining v1; an executor cannot fill expected values by observing what the implementation happens to return.

## Test layers and actual production requirements

| Layer | What this design can require | What it cannot establish by itself |
| --- | --- | --- |
| L0 | Independently fixed canonical key/version/input/result/digest vectors, strict shape and byte bounds, old version compatibility, reviewer verification of actual route registration. | Roundtrip through one implementation is not an independent wire oracle; no source inspection was done by this designer. |
| L1 controlled handler | Exact target/business-revision/digest/purpose cases, foreign owner, both profiles, absence vs invalid and zero business effects under controlled inputs. | A stubbed grant is not current Master authorization; mock source data/spies are not production persistence. |
| L2 actual storage | Real production source/stock-loan fixture paths, current business revisions, explicit profiles, present broken joins, stable persisted references and independent committed before/after zero-delta views across restart. | In-memory repositories or reusing the same projection query as the only existence oracle do not satisfy this layer. |
| L3 actual Master/adapter/RPC | Current legitimate employee/session/device/branch/policy, real denial/revocation, installed v1 route through the same stock-loan facade as old reads, protected same-device adapter and actual provisioned P2pKit LAN RPC. | Ad-hoc test roster, accepting identity defaults, loopback substitute or hidden cloud dependency cannot count as actual production integration. |
| L5 relevant read faults | Duplicate/lost reply, cancellation, fresh retry after activated revocation, normal restart and N1/N2 local-only availability. | No durable command-result retry semantics, reassignment race rule, payment recovery or business mutation is invented for a read. |
| L4/L6 separate acceptance | Any actual product invocation/UX and required Windows/macOS/Android/iPhone/iPad roles need separate identified application/device evidence. Physical master lifecycle qualification remains required where applicable. | This contract supplies no manager screen/navigation flow. No UI/device/peripheral claim is made and no unrelated mutation tests are added. |

Central implementation and verification stay held. No central registration, schema migration, financial transaction, deployment or remote publication was attempted. Owner hands-on testing is separate. None of these NOT_RUN cases closes #25, OWN-06 or local readiness; required actual automated environments and missing contract facts remain unverified.
