# Deadline result correction freeze v2

- Freeze ID: `POS-DEADLINE-RESULT-CORRECTION-V2`
- Version: `deadline-result-correction-v2` (separately versioned correction of v1's
  replay/restart scope; v1 remains frozen and unmodified)
- Status: **FROZEN** — this version was committed before any harness assertion edit.
- Base revision: `f71044b872f815c83a498f6d31dab609fd016d77` (`f71044b8`).
- Supersedes: `qa/pos/freezes/deadline-result-correction-v1` for the replay/restart
  cases only. The core deadline-result oracle is unchanged.
- Successor pointer for active harness:
  `qa/pos/freezes/deadline-result-correction-v2` (`POS-DEADLINE-RESULT-CORRECTION-V2`).
- Preserved predecessor: `qa/pos/freezes/deadline-result-correction-v1` remains intact,
  including its original DRC-007/DRC-011 text and all prior expectations.

## What v2 corrects, and why

v1 correctly froze the core rule:

- a proven full-ownership transaction rollback at the final business deadline is
  `PRECONDITION_EXPIRED`, not `STORAGE_UNCERTAIN`;
- actual outer commit/storage/cleanup uncertainty remains `STORAGE_UNCERTAIN`;
- a proven commit before the deadline boundary remains `COMMITTED`.

v1 went too far in DRC-007 and DRC-011: it required an unchanged same-ID retry after
a deferred deadline rollback to return `PRECONDITION_EXPIRED` again. That treats a
pre-conclusive deferred reply as if it were a durable `REJECTED` result. The original
requirements separate deterministic recorded business rejections from pre-conclusive
recovery, and the assigned nonrecording hold appends no operation/result and does not
authorize a fresh operation. A deferred rollback reply is therefore not a durable
rejection: it carries no stored result. A same-ID retry may re-evaluate the original
request and conclude with a durable non-success business outcome, defer again, or
return the same nonrecording hold on the native-admission surface. It must not
duplicate effects, create a fresh operation, or fabricate success.

This correction is derived from the public behavior, not from the implementation:
`original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md:285,292-295` and
`original/POS_TEST_AND_QUALITY_PLAN.md:120,123,202`; assigned
`contracts/native-food-rejection-admission.md:8-13`. Current code/harness inspection
was used only to bind the cases after v1; the current implementation is not the
oracle.

## Unchanged core oracle

| Situation | Expected |
| --- | --- |
| Proven full-ownership rollback caused by the final business deadline (DRC-001, DRC-002, DRC-010) | `PRECONDITION_EXPIRED`; no no-write set |
| Rollback failure, borrowed outer transaction, storage/commit/cleanup uncertainty, unproven timeout/cancellation (DRC-003..DRC-005) | `STORAGE_UNCERTAIN` |
| Proven durable commit before the deadline boundary; later deadline or separate cleanup/outbox failure (DRC-006) | `COMMITTED`; cleanup state independent |
| Exact deadline boundary race (DRC-009) | exactly one of `COMMITTED` or `PRECONDITION_EXPIRED` per linearization |

## Revised cases

Only DRC-007 and DRC-011 are revised. Full revised text is in `cases.md`; all other
v1 cases carry forward unchanged. DRC-007 is split into the nonrecording hold surface
(DRC-007A) and the deferred final-commit deadline surface (DRC-007B), with the
changed-payload replay rule retained as DRC-007C.

## Scope and preservation

- No production source edit.
- No change to v1 or any frozen predecessor.
- No execution, build or passing claim.
- Exact prior harness snippets and oracle are preserved in `predecessor-evidence.md`.
- If a later owner decision changes this behavior, it requires another separately
  versioned freeze retaining both v1 and v2.

## Files

- `cases.md` — full case index; complete text for revised cases.
- `manifest.json` — machine-readable metadata and revision map.
- `provenance.md` — v2 rationale provenance and isolation disclosure.
- `predecessor-evidence.md` — exact prior harness snippets/oracle and historical
  result status.
- `bindings.md` — added after the harness wiring; maps the frozen cases to the four
  active tests and the successor pointer.
