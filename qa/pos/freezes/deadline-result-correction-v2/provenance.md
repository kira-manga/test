# Provenance — deadline result correction v2

## Ownership and sequence

- v1 was designed and committed source-blind at `408ccf79`, before inspecting the
  active harness, implementation source, diffs, build logs or execution results.
- After v1, the active harness was inspected for wiring. That inspection exposed a
  conflict between v1's DRC-007/DRC-011 replay/restart wording and the public
  behavior: a deferred deadline rollback is not a durable `REJECTED` result, and a
  same-ID retry may re-evaluate the original request.
- v2 is a separately versioned correction of that narrow point. It was committed
  before any harness assertion was edited. v1 remains frozen and unmodified.
- No production source was edited. No build or execution was performed.

## Basis for v2

The v2 replay/restart rule is derived from:

- `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:285` — deterministic business
  rejection results are recorded where appropriate; pre-conclusive recovery uses the
  same operation ID.
- `original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:292-295` — `REJECTED` has no
  effects and is a stored stable business error; `NOT_RECORDED` and transport
  `OUTCOME_UNKNOWN` are distinct pre-conclusive states.
- `original/POS_TEST_AND_QUALITY_PLAN.md:120,123,202` — duplicate delivery, failure
  after commit/before response, and the separate not-submitted/pending/committed/
  rejected/reconciled distinctions.
- Assigned `contracts/native-food-rejection-admission.md:8-13` — the nonrecording
  hold appends no operation/result and does not authorize a fresh operation or
  success.

The current implementation was inspected only after v1 to bind the cases. It is not
the source of the expected outcome; its ordinary-expiry typed rollback is consistent
with the independently derived rule.

## Isolation disclosure

v1's `provenance.md` records the full pre-freeze isolation and incidental exposures.
For v2, the designer has inspected the active harness and the relevant implementation
paths after v1. The v2 correction is therefore not a source-blind design; it is a
public-behavior-driven correction of a frozen predecessor. This is recorded rather
than represented as independent source-blind design.

No prior failed execution result was supplied or used. The absence is recorded in
`predecessor-evidence.md`; historical evidence remains unverified until provided.

## Preservation

- v1 files are unchanged.
- Exact prior harness snippets and the prior oracle are copied verbatim into
  `predecessor-evidence.md`.
- No expectation is weakened to fit an observed result: the core deadline-result
  classification remains unchanged, and the retry correction narrows an over-strong
  replay claim to the public behavior's pre-conclusive lifecycle.
