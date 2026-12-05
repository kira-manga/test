# FOOD_CHECKS closed Draft/Add RPC profile — frozen specification v1

Specification: `food-check-rpc-profile/v1`. Expectations, inputs and fixtures are frozen before executor wiring. Every case starts at `NOT_RUN`; tested application revision, execution environment and evidence are unset. This is requirements-derived test design, not implementation or execution evidence.

The scope is the owner-private unpaid FOOD check workflow for #28/#30/#49/#50: current Master authorization, Draft form2, activity-protected quoted Add form3, original-result continuity, private presentation retirement and the closed FOOD_CHECKS RPC boundary. The separately labeled native refusal-admission prerequisite supports #51/#59. These cases cover the mapped obligations of the original scenarios; they do not complete those scenarios, all 141 scenarios, a whole Issue or local product acceptance.

## Fixed contract

The explicitly registered profile is `FOOD_CHECKS`; `FOOD_CHECKS_ONLY` is its presentation subset and grants no permission. The procedures are `pos.food-check.read`, `pos.food-check.execute` and `pos.food-check.lookup`, version1. Caller fields cannot select a stronger profile.

The only admitted command is `sales.food.stock` v2 with the existing `ActivityProtected` Draft/form2 or `ActivityProtectedQuotedAdd` Add/form3 body. Their wire discriminators are `ACTIVITY_PROTECTED` and `ACTIVITY_PROTECTED_QUOTED_ADD`. Original Lookup uses these same command/action/form pairings. Earlier forms, preparation, unquoted Add, station, financial and other editors remain outside this profile. Their retained originals remain inert and preserved; this profile neither dispatches, looks up nor acknowledges them. An incompatible pending set is unavailable, never an invented successful empty set.

Admitted reads are:

| Existing key/version | Selection |
| --- | --- |
| `sales.food.read` /1 | Own checks or exact Order |
| `sales.food.check-kitchen.read` /1 or /2 | Exact Order |
| `local.food.menu` /1 | Existing bounded menu/recipe selection |
| `sales.food.quotation.profile` /1 | Canonical empty object |
| `sales.food.selection-preview` /1 | Add only |

An authorized actual empty unpaid check reports `NO_UNSENT_WORK` with whole-order unsent count0, whether kitchen sending support exists or is unavailable. A nonempty unpaid check with unavailable sending support is visibly blocked. Draft/Add retain their own current Master gates and create no stock reservation/issue, kitchen task, collection lock/attempt, payment, cash or sale effect. A quotation, configured route, connection, cached grant, renderer input or notification ACK grants no execution authority.

Review and durable Stage precede separate Submit. Every continuation retains the exact actor, device, branch, operation, form, command, canonical body and semantic digest. Matching typed terminal results require genuine original qualification and durable client remembrance before application ACK. Application ACK is distinct from terminal transport Receipt.

## Source references

The aliases used in cases refer to the following allowed requirements and behavior sections.

| Alias | Source and sections |
| --- | --- |
| FC | [Closed profile](../../contracts/local-food-check-rpc-workflow.md): Scope and authority; Shared workflow; Original-operation continuity; Verification boundaries |
| AA | [Activity authority](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md): Current authority; Drafts and kitchen capability; Original evidence and compatibility; Initial guarded empty-draft integration |
| GA | [Guarded Add](../../contracts/LOCAL-FOOD-GUARDED-ADD.md): Observable behavior; Additive public representation; Public payload fields |
| RF | [Route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md): Compatibility and admission; Authentic capture and durable representation; Original ownership and reads; Later physical ingress |
| QI | [Installation](../../contracts/LOCAL-FOOD-QUOTATION-INSTALLATION.md): Read-only installation discovery; New operation selection and compatible continuation |
| QO | [Kitchen observation](../../contracts/LOCAL-FOOD-QUOTATION-KITCHEN-OBSERVATION.md): Nonempty unsent work; Unchanged boundaries |
| KE | [Kitchen execution](../../contracts/LOCAL-FOOD-KITCHEN-EXECUTION.md): Authority and exact work; Permitted drafts and recovery; Current own-check diagnostic read |
| DD | [Delivery Draft/Add](../../contracts/LOCAL-FOOD-DELIVERY-DRAFTS.md): Current permitted workflow; Metadata and public input; Durable and current-read contract; Existing command and selector binding |
| FQ | [Quotation capture](../../contracts/FOOD-RECIPE-QUOTATION.md): Shared public facts; Authentic installed-source preparation; Compatibility and verification boundaries |
| OR | [Original routing](../../contracts/FOOD-QUOTATION-ORIGINAL-ROUTING.md): Mandatory literal-original source verification; Limits |
| BC | [52-byte carrier](../../contracts/local-business-rpc-request-carrier.md): Existing version-1 business access carrier |
| CL | [Request cleanup](../../contracts/local-business-rpc-request-cleanup.md): Bearer ownership; Exact callback ownership; Retained decoder and shutdown; Verification boundaries |
| NR | [Native FOOD refusal admission](../../contracts/native-food-rejection-admission.md): unsupported/expired holds; explicitly qualified path; verification limits |
| OK | [Kitchen owner decision](../../requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md): Allow blocked drafts and additions; require support before sending |
| OE | [Empty-check owner decision](../../requirements/OWNER-FOOD-EMPTY-KITCHEN-STATUS.md): Every authorized actual empty unpaid check has NO_UNSENT_WORK/count0 |
| OD | [Independent verification directive](../../requirements/OWNER-DIRECTIVE.md): Local scope; Test-design separation |
| DV | [Device verification directive](../../requirements/OWNER-DEVICE-VERIFICATION.md): implementation closure and separate pending runtime testing |
| OP | [Original operational specification](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §§1–3,5–6,8 |
| CP | [Original company/catalog requirements](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§1–3,8 |
| DB | [Original domain contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§2.1,4.4,5–7,10 |
| PA | [Original production requirements](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) §§3.1,5–8,11 |
| TQ | [Original quality requirements](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§2–5,7,9–11,14 |
| TG | [Original technology requirements](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md) §§4,7–8 |
| AS | [Original scenario register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), revision1.2: case-specific IDs |

The retail receipt contract was used solely for generic immutable Stage/separate Submit/original recovery semantics; no retail acceptance oracle is reused. Application source, diffs, implementation-derived tests, implementation logs/reviews, other designs and separately protected work were not design inputs. Detailed read-path and role provenance stays in ignored local records.

The main freeze contains 59 cases: 20 bounded SUPPORT and 39 GENUINE, all initially NOT_RUN. The separately frozen [native admission cases](native-admission-cases.md) and [fixtures](native-admission-fixtures.json) contain three SUPPORT_NATIVE_ADMISSION and two GENUINE cases; their expectations remain unchanged.

## Evidence classes and execution rules

`SUPPORT` cases are bounded contract, presentation or request-owner checks. Controlled admission, synthetic bytes or supplied typed replies establish only their named boundary. They cannot establish authenticated source custody, actual Master admission, native history, transaction settlement, admitted RPC, process restart or whole workflow security. The separately labeled `SUPPORT_NATIVE_ADMISSION` cases establish refusal classification and fail-closed selection only.

`GENUINE` cases require the actual production Master/Client paths, genuine admitted identity/session/resource fences, selected production durable storage and native current/original custody. L2/L3/L4/L5 evidence is distinct from installed platform/device L6 evidence. A protected same-device adapter is required for one-device operation. Deterministic adapters and in-memory repositories cannot replace the boundary being qualified.

Use observable barriers for ownership/commit/remembrance/cleanup races. Keep each input, expected outcome and earlier result fixed. Wire bindings separately; a correction needs an independently derived version with rationale and retained v1. An absent fixture/binding, unavailable runtime or deferred case remains unverified. Structural checks of this specification are not application test execution.

Global assertions used in cases:

- `Z_BIZ`: zero reservation, ingredient issue/reversal, stock/quantity/cost movement, kitchen job/task/ticket, collection lock/attempt, payment instruction, cash/tender posting, sale/fulfillment or reassignment effects. Existing physical/financial facts remain unchanged.
- `Z_WRITE`: rejected/nonrecording fresh Draft/Add has no created/revised order, quotation, portion or price batch and no partial committed business result. Existing originals remain unchanged. This does not invent a prohibition on separately authorized security diagnostics.
- `Z_HOLD`: unsupported native FOOD refusal, after transient proposal discard, appends no operation, journal, business mutation, audit, outbox or native history event; the Client original and physical evidence are preserved.
- `I_ORIGINAL`: byte-exact saved form/body and semantic identity, exact original actor/device/branch/operation/command; no replacement operation, reprice, new recipe/order selection, proof retrofit or downgrade.
- `T_DURABLE`: exact typed envelope/business/identity/revision/member qualification and completed durable remembrance precede application ACK. Unknown, inconsistent, denied or unavailable replies get no application ACK or recorded-success claim. Failed/incomplete remembrance permits no ACK, forgetting or completed local retirement; preserve any genuinely committed Master fact without inventing rollback.

## Explicit bindings and unresolved decisions

| ID | Unfixed fact and required binding |
| --- | --- |
| B01 | Concrete typed request/result constructors and native/RPC adapters for the three food-check procedures; exact own-list/menu/preview selectors and check-kitchen v2 body/result. Only the named admitted membership and documented v1 ORDER selector are fixed here. |
| B02 | Authentic signed applied activity, activation original, catalog cursor, recipe/SKU/publication/pricing fixtures and complete current/original/native custody. Synthetic identifiers or DTOs alone cannot supply them. |
| B03 | Actual current order generation, order/catalog/recipe storage revisions, original recorded time and affected revisions. Use the independently bound authoritative cut; never manufacture a generation, assume order revision0, infer revision+1 or accept renderer revisions as evidence. Initial quoted preparation revision0 is explicitly fixed by RF. |
| B04 | Actual branch-local employee/session/device/policy admission, exact resource set, native ownership and protected writer/disclosure fences, including cancellation and ended lifetime. |
| B05 | Genuine durable Stage/remembrance/application-ACK interfaces, saved schema/digest and independently observable flush/order points. Transport request IDs and bearer values are not semantic-operation identities. |
| B06 | Concrete bridge between the food-check routes and existing business request owners/decoder. The 52-byte carrier, 256-retained/30-second cleanup contract is for its specified owners; do not invent a new food-only or combined capacity. |
| B07 | Official P2pKit release/API, real typed callback and terminal Receipt ordering. [P2pKit #543](https://github.com/p2pKit/P2pKit/issues/543) blocks durable application acceptance before terminal transport Receipt. Application ACK or a controlled callback is not a substitute. |
| B08 | Final product minimum OS/CPU matrix and installed native provider/storage/host qualification. Technology starting candidates are Android API24+ arm64, iPhone/iPad arm64 with iOS15 candidate, Windows x86-64 and macOS arm64; these are not final product minima or passing environments. |
| B09 | Real fault/commit/cleanup barriers and supported storage failure/restart/restore injections. Observe from independent durable cuts; exact physical power-loss coverage needs actual platform evidence. |
| B10 | Genuine existing compatible and incompatible retained originals, their original ownership/BEFORE sources and unchanged canonical representations. Do not manufacture historical custody, retrofit new proof or repair unsupported history. |
| B11 | Exact English/Arabic wording and supported UI interaction evidence. Assertions fix the business meaning and privacy, not invented translation strings. |
| B12 | Owner policy for disabling/replacing an activity or channel on existing unpaid checks, and broader nonmonetary original disclosure after permission revocation. Current gates remain authoritative; no automatic draining, disclosure grant, refund, stock release or reassignment is inferred. |
| B13 | Whole-order and mixed routed/quoted/issued fixtures, bounded page selectors and complete same-cut source/history joins. A visible page cannot supply the whole-order count. |
| B14 | Genuine explicitly qualified FOOD rejection captured-authorization/BEFORE-source producer, native history and retained-disclosure integration. A refusal code, RPC profile or qualification Boolean cannot supply it. |

All GENUINE bindings start `UNBOUND`; execution remains `NOT_RUN`. B07 is also a stated upstream verification dependency, and B12 requires owner policy for the affected variants. Such gaps must stay visible when wiring results.

The runtime matrix covers all agreed Windows, macOS, Android, iPhone and iPad Master/Client roles, each actual production storage/native implementation, one-device protected access and admitted cross-device LAN access. Apply N0/N1/N2, scenario-specific N3/N4/N5/N7 and supported local recovery N6. Cover each required Master and Client family with documented critical pairings; the original system-wide 25-pair core checkout campaign is a separate broader obligation. Device/emulator/simulator execution remains #63, owner acceptance #61, and missing production integration #59. Pending runtime execution alone is separate from implementation closure; missing code, broken integration, known defects and failed required non-device checks are not deferred passes. Central implementation and verification remain held.
