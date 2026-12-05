# Original policy-activation audit value — v2

**Specification:** proposed v2, ready for review; freeze pending.  
**Execution:** NOT RUN. No tested revision or native acceptance evidence.

This bounded #51 specification checks the separately restored immutable audit
companion defined by [LOCAL-POLICY-ACTIVATION-AUDIT.md](../../contracts/LOCAL-POLICY-ACTIVATION-AUDIT.md).
The complete event profile is `ukkera.local-auth-event/v1`; its exact expected
fields are fixed in [fixtures.json](fixtures.json). It contains no complete policy
or grant collection. [Two DATA cases](cases.md) check exact restoration and refusal
of changed values, original bindings and noncanonical literal inputs.

The fixture's account revision is exactly `9007199254740993`, within signed64
bounds and above JavaScript's safe-integer range. Immutable event revision is
exactly zero. Integer values use decimal strings at JSON boundaries. Original
boot ID/elapsed time and the fixed opaque digest are compared exactly; none is
treated as native provenance or actual approved-request truth.

`C0` denotes the existing canonical event codec's encoding of the separately
materialized fixed E0 fields. The codec prepares input; complete expected fields
and true/false match assertions come from this specification. Existing framing
and public codec/match bindings must be supplied without inventing bytes or tags.
Malformed literal inputs must reach the strict boundary unchanged. A missing
binding leaves its applicable assertion NOT RUN.

| Ref | Requirement source and sections used |
| --- | --- |
| A1 | [LOCAL-POLICY-ACTIVATION-AUDIT.md](../../contracts/LOCAL-POLICY-ACTIVATION-AUDIT.md), Complete immutable audit content; Verification boundary |
| A2 | [LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md](../../contracts/LOCAL-AUTHENTICATION-STORAGE-BEHAVIOR-v1.md), Protected record compatibility; Verification boundaries |
| A3 | [POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md](../../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md), §§2.1–2.2, 3, 5.2, 7–8, 10 |
| A4 | [POS_TEST_AND_QUALITY_PLAN.md](../../requirements/original/POS_TEST_AND_QUALITY_PLAN.md), §3 layers; Q-DB-02, Q-SEC-07, Q-RES-02/09; §16 evidence |
| A5 | [OWNER-DIRECTIVE.md](../../requirements/OWNER-DIRECTIVE.md), independent requirements-only design and versioned expectations |
| A6 | [OWNER-DEVICE-VERIFICATION.md](../../requirements/OWNER-DEVICE-VERIFICATION.md), required production integration versus deferred runtime/owner execution |
| A7 | [POS_ACCEPTANCE_SCENARIOS.md](../../requirements/original/POS_ACCEPTANCE_SCENARIOS.md), OWN-02, CFG-02/05, REL-04/08/09; related original-identity/recovery obligations only |

Both cases cover DATA only. Actual original source selection, complete
chronological native history, protected binding/digest, approved definition/head
authority, original effects, session revocation and actual native/driver closure
remain independently required and **NOT RUN**. Required non-device production
integration is #59; installed/restart variants are #63; owner acceptance is #61.
Native provisioning, observation/fault bindings, minimum OS, key custody and
runtime results remain unresolved. Missing/conflicting history stays unavailable.
These cases provide no authority, restart result or full-scenario PASS.
