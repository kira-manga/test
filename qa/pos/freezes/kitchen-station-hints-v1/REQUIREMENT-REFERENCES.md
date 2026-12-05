# Retained independent requirement citations


Original requirements take precedence over additional public behavior contracts.
The following reference labels are used in CASES.v0.1.json.

| Label | Citation and required behavior |
| --- | --- |
| R-ACCESS | POS_OPERATIONAL_SPECIFICATION §2: the authenticated account supplies branch scope; a kitchen account sees only the station preparation projection. Creator, owner and actual preparation/payment actors remain separate. POS_ACCEPTANCE_SCENARIOS OWN-01/02/03/07. |
| R-STATE | POS_OPERATIONAL_SPECIFICATION §5: preparation, fulfillment and collection are separate; quantities are tracked; every persistent transition checks current owner/role, expected version, quantity and prior state on the master. |
| R-FOOD | POS_OPERATIONAL_SPECIFICATION §6: modifiers, exclusions, required choices, item notes, course/hold-and-fire when enabled, station routing and ready/served transitions are required. POS_COMPANY_POLICIES_AND_CATALOG §8 requires clear separate preparation/payment/recovery presentation. |
| R-ISSUE | POS_OPERATIONAL_SPECIFICATION §6.1: ingredient issue and durable task/portion identities occur on send; repeating or later finalizing work must not issue them again. POS_ACCEPTANCE_SCENARIOS KIT-01/02/12. This candidate starts from an explicitly already-issued fixture. |
| R-MULTI | POS_OPERATIONAL_SPECIFICATION §6.2: kitchen start is an acknowledged master transition; any required station start marks the portion started; every required task must be ready for portion readiness. POS_ACCEPTANCE_SCENARIOS KIT-14. The cancellation/restoration parts of KIT-06/14 are outside this candidate. |
| R-PERM | POS_PRODUCTION_ARCHITECTURE_PROPOSAL §§5,7,9: admission is distinct from the employee; display profile/cached permissions do not authorize; activity, session, branch, current policy and related resource access are checked. Explicit denies win and unknown permissions deny. POS_COMPANY_POLICIES_AND_CATALOG §1: activated current policy applies to every command/protected query. |
| R-CONTEXT | POS_PRODUCTION_ARCHITECTURE_PROPOSAL §8, especially steps 2–8: cancel old UI work, ignore previous session generation responses, clear private displays and preserve original unresolved operation attribution. §16: private projections/cursors invalidate on access change; notifications are hints. |
| R-IDENTITY | POS_DOMAIN_AND_CONTRACT_BLUEPRINT §§5.1–5.3: stable original operation/actor/semantic input; current admission/session; atomic original result; same ID/different input rejects; COMMITTED, REJECTED, IN_PROGRESS, NOT_RECORDED and transport OUTCOME_UNKNOWN are distinct; authorized result recovery does not change the actor. Its names/envelopes are candidate declarations, not proof of existing APIs. |
| R-READ | LOCAL-READ-PUBLIC-BEHAVIOR-v1.1: service-registered named/versioned typed queries, current human session/admitted device/activated policy, bounded coherent branch revision, read/command identity separation, no business effects, no provisional disclosure after cancellation/storage failure/revoked response context, denial/error distinct from complete empty. |
| R-PROJECTION | POS_DOMAIN_AND_CONTRACT_BLUEPRINT §4.4, KitchenStation/KitchenTask/PreparationEvent rows, and §6: portion/station/sent quantity/state/revision/start-ready actors; explicit limited station-task projections; field redaction before serialization; scoped bounded pagination. POS_PRODUCTION_ARCHITECTURE_PROPOSAL §16. |
| R-UX | POS_ACCEPTANCE_SCENARIOS UX-05/06; POS_TEST_AND_QUALITY_PLAN §§11–12, Q-NAV-03/04/06/07 and Q-UX-01/02/03/04/05: Arabic/English, RTL/LTR, keyboard/touch, stale callbacks and Back/account transitions cannot repeat work or expose protected frames; recovery is explicit. |
| R-QUALITY | OWNER-DIRECTIVE independent verification rules; POS_TEST_AND_QUALITY_PLAN §§2–5,7,9–10: real production persistence/services/application paths, exact independent witnesses, no substituted boundary, deterministic finite schedules, current authority and fault variants, unrun/blocked checks never pass. |


Original files are in `qa/pos/requirements/original`; these citations are requirements, not executed results.
