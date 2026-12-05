# Closed native FOOD-check scalar refusals — frozen supplement v1

Specification: `native-food-check-refusal-profile/v1`. This separately frozen supplement adds no changes to `food-check-rpc-profile/v1` or `native-food-rejection-admission/support-v1`. All cases start `NOT_RUN`; concrete production/native APIs, genuine source fixtures, revisions, result bytes and execution evidence remain `UNBOUND`.

The authority is [native-food-check-refusal-profile.md](../../contracts/native-food-check-refusal-profile.md), together with the unchanged [native refusal admission](../../contracts/native-food-rejection-admission.md). Only existing `sales.food.stock` v2 is in scope. These are refusal qualifications, never Draft creation, item addition, success, ingredient availability or stock proof.

## Two closed scalar paths

| Rejected original | Proven source condition | Exact ordinary refusal |
| --- | --- | --- |
| `ActivityProtected` Draft/form2 | A genuinely present existing ORDER, its corresponding source claim and exact earlier original | `food.stock.rule.duplicate_source_allocation` |
| `ActivityProtectedQuotedAdd` Add/form3 | A genuinely present open ORDER and complete corresponding source/owner-index facts; actual revision differs from requested expected revision | `food.stock.rule.revision_conflict` |

Canonical validation, current Master employee/session/device/policy/activity/resource admission, exact native ownership and original recording remain prerequisites. After those gates and a proven scalar refusal, unrelated downstream stock/recipe preparation is not required. Other requests/refusals keep their existing behavior. Unsupported native-history paths take existing nonrecording holds; malformed/contradictory native evidence is never an accepting default or invented empty cut.

## Full original requirement and source oracle

Compare the entire original requirement, without dropping fields or treating historical capture as current authority.

| Requirement field | Draft2 rejection | Add3 rejection |
| --- | --- | --- |
| Command/action/form | `sales.food.stock` v2 / `ActivityProtected` / Draft2; `ORDER_CREATE` | `sales.food.stock` v2 / `ActivityProtectedQuotedAdd` / Add3; `ORDER_EDIT` |
| Target | Exact original target ORDER identity and scope, proven by literal original request/capture | Exact original target ORDER identity and scope, proven by literal original request/capture |
| Requirement revision | Exactly0; this is the authorization requirement revision, not an assertion that the conflicting ORDER storage revision is0 | Exact requested expected revision from the rejected original |
| Operation/digest | Exact original branch/operation/command/form/canonical body/digest binding | Same exact original binding |
| Reason | Exact originally captured reason; its concrete value/encoding must be bound, not invented from a similar code | Same exact reason comparison |
| Owner-private audience | The original creating actor from genuine original capture, including when the conflicting ORDER belongs to someone else; its owner is not a substitute | Actual owner from the rejected operation's genuine BEFORE ORDER, never request actor or today's header |
| Literal source provenance | Genuinely present corresponding ORDER/claim/earlier original, exact native ownership and captured authorization | Complete actual original BEFORE ORDER and corresponding owner-index/source facts; requested revision must not select the BEFORE source |

Missing proof cannot be filled with today's header, a request actor/Client certificate or an unavailable source. Every action/target/revision/operation/digest/reason/audience/source mismatch must refuse qualification. Founding and enrolled employee provenance stay distinct; neither supplies an accepting missing-source default.

## Effects and retained disclosure

Qualified closed rejection may advance only existing command operation/journal/audit/upload/branch bookkeeping. Exact row counts/schema/sequence values are not specified and must be bound. It adds zero domain writes, claims, business jobs, approval uses, native imports, deadline decisions, kitchen work, collections, payments or stock effects. This is different from an unsupported native hold, which appends no operation/journal/business mutation/audit/outbox/native history event after transient proposal discard.

The supported retained rejection keeps exact compatible result bytes, original operation/actor/scope/digest and native authorization capture. Current disclosure requires exact native original plus fresh Master authorization. No unsupported history repair, proof retrofit, current-source substitution or reinterpretation is authorized. Matching result qualification/durable remembrance/application ACK retains the existing FOOD_CHECKS contract; it does not establish terminal transport Receipt ordering.

## Layers, references and gaps

[Cases](native-refusal-profile-cases-v1.md) contain eight `SUPPORT_SCALAR_REFUSAL` and six `GENUINE` cases; [fixtures](native-refusal-profile-fixtures-v1.json) preserve exact predicates and bindings. SUPPORT covers only scalar/source selection and full-tuple comparison. Controlled sources/native selectors/counters do not prove actual native qualification, atomic no-effect recording, disclosure, rollback or restart.

Source citations:

- NRF: [closed refusal profile](../../contracts/native-food-check-refusal-profile.md), two paths; current gates; full original requirement; effect/retention boundary; proof/provenance; verification obligations.
- NR: [native refusal admission](../../contracts/native-food-rejection-admission.md), unsupported/expired holds; qualified protected path; preserved unsupported history.
- FC: [closed FOOD_CHECKS workflow](../../contracts/local-food-check-rpc-workflow.md), Scope and authority; Original-operation continuity; Verification boundaries.
- AA/RF: [activity authority](../../contracts/LOCAL-FOOD-ACTIVITY-AUTHORITY.md), Current authority and Original evidence/compatibility; [route-free Add](../../contracts/LOCAL-FOOD-ROUTE-FREE-ADD.md), Compatibility/admission and Original ownership/reads.
- OP/CP/PA/DB: original [operations](../../requirements/original/POS_OPERATIONAL_SPECIFICATION.md) §§2–3,5–6; [company/catalog](../../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md) §§1,3,8; [production authority](../../requirements/original/POS_PRODUCTION_ARCHITECTURE_PROPOSAL.md) §§3.1,5–8,11; [domain contracts](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md) §§2.1,4.4,5–7,10.
- TQ/TG: original [quality](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md) §§3–5; Q-DB-03/04/06; Q-SEC-04/06/07/09; Q-RES-01/02/09/13; [technology](../../requirements/original/POS_TECHNOLOGY_AND_LIBRARY_GUIDE.md) §§4,7–8.
- AS: original [scenario register](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-01/02/03, REL-03/04/08/09/10, CFG-05, UX-06.
- OD/DV: [independent verification](../../requirements/OWNER-DIRECTIVE.md), Test-design separation; [device verification](../../requirements/OWNER-DEVICE-VERIFICATION.md), separate pending runtime campaign.

These references map the narrow obligation; they are not complete-scenario/Issue results. Detailed allowed read paths and source/freeze provenance are retained locally. No application implementation, test/log/review path or other design was read to derive this supplement.

| Binding | Required unfixed fact |
| --- | --- |
| R01 | Concrete scalar/source/native requirement/recording/retained-disclosure APIs and types; no invented API names or wire schema |
| R02 | Exact authentic original target/scope/operation/digest/canonical request/result bytes/reason and full native authorization capture |
| R03 | Genuine present ORDER/claim/exact earlier producer and, for Add, literal actual BEFORE ORDER revision/owner plus complete corresponding owner-index facts |
| R04 | Current employee/session/device/policy/activity/resource fences; distinct genuine founding/enrolled provenance |
| R05 | Actual atomic bookkeeping/storage/history/rollback/restart observations and owned lifetime/cancellation barriers; no guessed metadata counts |
| R06 | Actual Master/Client/native driver/platform matrix and fresh disclosure/remembrance/ACK bindings; final product minima and official terminal Receipt ordering remain unqualified where absent |
| R07 | Existing behavior for requests outside these two qualifiers and genuine unsupported-history fixtures; no universal invented fallback code or repair |

All bindings are `UNBOUND`. Genuine non-device/native integration remains #59; implementation tracking #28/#51; installed device execution #63; owner acceptance #61. All required platforms remain in scope. Current policy questions and the official transport Receipt dependency remain those of the unchanged main freeze. Central implementation/verification remains held.
