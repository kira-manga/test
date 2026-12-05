# Assigned public behavior input

Source: the behavior-only NEW_TASK from lead `/root`, received by independent designer `/root/session_presentation_independent_design` on the session date 28 October 2026 UTC. The issue contexts #50/#14 are labels only; no issue page, code or implementation conversation was accessed.

The following is the supplied public-outcome paragraph, retained verbatim:

> Your intended PUBLIC behavior inputs (not algorithms): local employee session and separate inline company-head authorization are distinct; actual employee denial/revocation/logout must remove protected presentation/private transient data and prevent further protected actions; an inline head-password refusal must not turn into employee logout or silently generate a new request/body. A legitimate same-actor session refresh may preserve the original unresolved request IDs and safe unsent input in the same active workflow, but must not auto-submit/retry, expose retired permissions/data or use an old gateway to start new work. Leaving a workflow and returning must not resurrect private presentation state merely because navigation is quick; late results/errors from a departed workflow must not affect its replacement. Durable completed/unknown business outcomes survive presentation cleanup and require explicit protected reread/reconciliation.

Stable references used in the cases:

| Ref | Required observable behavior |
| --- | --- |
| PB-01 | Employee authentication and inline company-head authorization are separate. |
| PB-02 | Genuine employee denial/revocation/logout removes protected presentation and private transient data and prevents further protected actions. |
| PB-03 | Head-password refusal neither logs out the employee nor silently produces a new request/body. |
| PB-04 | Same-actor legitimate refresh in the same active workflow may preserve original unresolved request identities and safe unsent input, with no automatic submission/retry, retired permissions/data, or new work through a superseded gateway. |
| PB-05 | Actual departure and return do not resurrect private presentation just because navigation is quick. |
| PB-06 | Late results/errors from a departed workflow cannot affect its replacement. |
| PB-07 | Durable completed/unknown business outcomes survive presentation cleanup and need explicit protected reread/reconciliation. |

These references specify outcomes only. They do not select object lifetimes, navigation APIs, cache algorithms, callback tokens, synchronization mechanisms, canonicalization implementation, or native test fixtures.

## Local catalog clarification

The lead supplied the following public behavior clarification after the initial task, retained verbatim:

> Public behavior clarification only: use LOCAL company catalog publication (an originally reviewed SKU definition/create-or-update) as the separate company-head signing/approval action, not central administration. Employee session/grants remain distinct from the local head's login/password proof. The retained semantic request comprises the original operation identity, company/local scope, selected SKU/expected business revision and the full originally reviewed business definition; transient password/approval is not a new business request identity. Require that the real fixture supply and expose this original review tuple unchanged through refusal/retry. Do not infer missing mandatory SKU fields, units, serialization or native proof generation from implementation. If the full public field schema/native fixture is absent from your allowed inputs, mark that specific fixture binding unresolved (#59) and use a named exact original review payload rather than inventing it. This clarification is not authorization to read source or to substitute fake head/central authority.

| Ref | Required observable behavior |
| --- | --- |
| PB-08 | Local catalog head proof authorizes the full original review tuple: operation identity, company/local scope, selected SKU, expected business revision and originally reviewed definition. Transient proof correction does not create new business identity. |
| PB-09 | The actual complete public review payload/schema and native proof fixture must be supplied and bound independently; an absent binding is unresolved under #59 and cannot be filled using source or fabricated fields/proofs. |

The lead reaffirmed the behavior while asking the designer to finish, retained verbatim:

> Clarification already supplied remains intended behavior: employee session and company-head signing proof are separate; head-refusal preserves original request/scope/reviewed definition/revision but not secret proof.

| Ref | Required observable behavior |
| --- | --- |
| PB-10 | Head refusal preserves the reviewed business tuple while discarding secret head proof; that secret is never retained as safe input or restored through renewal/reentry. |
