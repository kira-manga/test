# Provenance and design isolation — deadline result correction v1

## Ownership

- Independent designer: test-owner sub-agent, working only from the permitted design
  inputs and the root-provided task behavior.
- Implementer: not consulted. No implementer reasoning, algorithm explanation,
  implementation source, diff or implementation-derived test was used to author the
  cases or expected results.
- Executor: not started. No application code was executed, no build was run and no
  shared gate was used. Execution requires separate root authorization.

## Design inputs deliberately read

- `qa/pos/AGENTS.md`.
- `qa/pos/README.md` (layout/conventions only).
- `qa/pos/requirements/OWNER-DIRECTIVE.md`.
- `qa/pos/requirements/original-manifest.json`.
- The permitted originals cited in `manifest.json` and `cases.md`.
- The explicitly assigned public behavior
  `qa/pos/contracts/native-food-rejection-admission.md`.
- The root task brief: deadline-result correction behavior, base revision `f71044b8`,
  the four harness names, and the scope exclusions.
- Directory names under `qa/pos` (structure only).

## Incidental exposure, recorded honestly

A broad read-only text search over `qa/pos` for deadline/reason terms returned
isolated matching lines from files outside the permitted design inputs, including
other public contracts, frozen suites/designs, traceability notes and the excluded
`requirements/original/BACKEND_ARCHITECTURE_REVIEW.md`. Those files were not opened
or used as normative inputs, and none of their text appears in the frozen oracle or
source citations. This means perfect source-blind isolation cannot be claimed; the
exposure was incidental and is recorded rather than hidden.

No active harness file was opened before this freeze commit. No application source,
diff, build log, implementation review, execution result or existing freeze/design
case content was deliberately opened before this freeze commit.

## Independence attestation

- The expected outcomes were derived from the original requirements and assigned
  public behavior before any harness/source inspection.
- The numeric/boolean oracle is not copied from an implementation or from an execution
  result.
- Prior active expectations are preserved as historical expectations, not reused as
  the corrected oracle.
- No frozen predecessor is modified. The correction is separately versioned.
- No execution, build or passing claim is made.
- If wiring reveals that the active harness encodes a different observable boundary,
  the response is a binding note or a newly versioned owner decision; the frozen
  expectation is not weakened to fit code.

## Historical results

No prior failed result was used for this design. If the root provides prior failed
results after the freeze, they will be preserved verbatim in `predecessor-evidence.md`
without altering `cases.md` or its oracle. Historical failure or pass status does not
change the independently derived expectation.
