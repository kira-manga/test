# Native FOOD refusal admission — frozen prerequisite v1

Specification: `native-food-rejection-admission/support-v1`. Fixed from [native-food-rejection-admission.md](../../contracts/native-food-rejection-admission.md) only. All execution is `NOT_RUN`. This prerequisite is separate from FOOD_CHECKS end-to-end qualification.

The SUPPORT oracles fix classification and fail-closed path selection. They cannot prove transient proposal discard, actual no-write behavior, genuine producer/custody, atomic recording, durable disclosure or restart. Those remain the GENUINE cases below. A controlled qualification selector or finite refusal code is never native proof.

## FNRA-S-001 — Unsupported ordinary FOOD refusal

- Class/layer: `SUPPORT_NATIVE_ADMISSION`, bounded admission contract.
- Source: NR paragraphs1–2,5.
- Fixture: N_ORDINARY_UNSUPPORTED. Exact ordinary finite FOOD code is a binding, restricted to a valid FOOD refusal other than `precondition.expired`; no invented code is used.
- Action: present that FOOD refusal without an explicitly supported native-history qualification path. Repeat with missing support and Client/profile/finite-code declarations.
- Expected: `CURRENT_SOURCE_UNAVAILABLE`; select the nonrecording hold, never a terminal recorded rejection or accepting default. Neither Client declaration, finite code nor RPC-profile selection supplies qualification. No fresh operation, reprice, source substitution or success is authorized.
- Binding: exact finite ordinary refusal/API and observable path-selection adapter `UNBOUND`. Actual discard/no-write/original-retention evidence belongs to FNRA-G-004.
- Execution: `NOT_RUN`.

## FNRA-S-002 — Unsupported expired FOOD refusal

- Class/layer: `SUPPORT_NATIVE_ADMISSION`, bounded admission contract.
- Source: NR paragraph2.
- Fixture: N_EXPIRED_UNSUPPORTED with exact refusal code `precondition.expired`.
- Action: present this FOOD refusal with no explicitly supported native-history qualification path.
- Expected: `PRECONDITION_EXPIRED`; select the nonrecording hold. It is not `CURRENT_SOURCE_UNAVAILABLE`, terminal rejection retention or success. Original request and physical evidence must not be forgotten or invalidated.
- Binding: exact admission API/observer `UNBOUND`; actual persistence/restart is FNRA-G-004.
- Execution: `NOT_RUN`.

## FNRA-S-003 — Explicit qualification has no accepting default

- Class/layer: `SUPPORT_NATIVE_ADMISSION`, bounded admission selection contract.
- Source: NR paragraphs1,3–5.
- Fixture: N_EXPLICIT_QUALIFICATION.
- Action: compare absent support, unsupported support and an explicitly supported closed native qualification path. A controlled supported selector supplies only bounded selection evidence.
- Expected: absence/unsupported cases take the applicable FNRA-S-001/002 hold. An explicitly qualified refusal may continue only through the existing protected recorder; continuation is not a successful terminal result or proof of native qualification. Actual authorization/resources/native ownership/atomic persistence remain required. Profile selection alone never creates a qualified path.
- Binding: genuine captured-authorization/BEFORE-source producer and current retained-disclosure integration `UNBOUND`; supported continuation is not an unconditional accept result. Existing RETURN qualification/unrelated command behavior are preserved rather than invented as FOOD proof.
- Execution: `NOT_RUN`.

## FNRA-G-004 — Actual unsupported hold is durable and writes nothing

- Class/layer: `GENUINE`, production Master/native persistence plus restart.
- Source: NR paragraphs1–2,4–5.
- Fixture: both unsupported refusal categories, actual streamed proposal, exact Client original and genuine independent durable observations.
- Actions: produce each unsupported refusal through actual admission; inspect the proposal discard and fresh durable state; terminate/restart at the hold boundary and recover the Client original.
- Expected: ordinary hold `CURRENT_SOURCE_UNAVAILABLE`; expired hold `PRECONDITION_EXPIRED`. After transient proposal discard there is no appended operation, journal, business mutation, audit, outbox or native history event. No terminal rejection retention, success, fresh operation, reprice or source substitution occurs. The exact Client original and any physical evidence persist. Previously unsupported retained history remains held, without repair or reinterpretation.
- Bindings: genuine native producer/current admission, original custody, durable no-write observations and restart barriers `UNBOUND`. A fake recorder/counter or isolated classifier cannot pass this case.
- Execution: `NOT_RUN`.

## FNRA-G-005 — Genuine qualified rejection records only through protected custody

- Class/layer: `GENUINE`, protected native producer/recording/disclosure integration.
- Source: NR paragraphs1,3–5.
- Fixture: an actually supported closed rejection with genuine captured-authorization/BEFORE-source producer and current retained-disclosure path.
- Actions: exercise actual qualified recording and current denial/ended-ownership/atomic-failure variants; retry/restart the exact original through its compatible workflow.
- Expected: the explicitly qualified path retains every existing current-authorization/resource/native-ownership/atomic-persistence condition. A Client/profile/code declaration supplies none. Failure cannot create partial or newly unqualified history. Full original rejection recovery needs genuine original producer and retained disclosure. Existing unsupported history remains held; RETURN/unrelated admission behavior is unchanged.
- Bindings: exact supported refusal/producer/API, actual BEFORE sources/resources, atomic durable writer, current disclosure and restart `UNBOUND`. The contract fixes no invented schema, revision, numeric code or native test seed.
- Execution: `NOT_RUN`.

v1 inputs, actions and expected results must remain fixed during separate executor wiring. Missing native fixtures remain unverified; SUPPORT results cannot complete the GENUINE cases, #51/#59, native/device testing or FOOD_CHECKS workflow qualification.
