# Independent test-design rules

Test cases must be derived from requirements and public behavior, independently
of the implementation. A component's implementer must not author its test oracles.

## Permitted design inputs

- This file, `requirements/OWNER-DIRECTIVE.md` and
  `requirements/original-manifest.json`.
- Explicitly assigned later owner directives under `requirements/OWNER-*.md`.
- Original requirements under `requirements/original`, except
  `BACKEND_ARCHITECTURE_REVIEW.md` and `backend-review/generator-verification.json`
  (historical implementation review/evidence, not test-design inputs).
- Explicitly assigned behavior-only public files under `contracts`.
- The assigned design's own output directory.

During independent design, do not inspect application source, diffs, implementation-
derived tests, build logs, implementation reviews or explanations of algorithms.
Requirements questions must concern observable contracts, not how the code works.
Write only the assigned design; do not execute application code or central services.
Do not inspect or modify separately protected, paused or frozen work.

## Required test specification

Use stable IDs, original scenario/gate references, source section citations,
fixtures, inputs/actions, observable assertions and exact expected results. Specify
test layer, platform/network/failure variants and unresolved owner decisions.
Calculate numeric expectations independently; include rejected operations' lack of
side effects. Record allowed read paths and the design-isolation attestation in
local provenance. Do not claim stronger isolation than was actually maintained.

Freeze/version cases, inputs, assertions and expected outcomes before execution.
A separate executor may wire real production services, durable storage and local
communication without weakening expectations. A specification correction requires
an independently derived, separately versioned rationale and retains the old result.
Keep implementation/design/execution ownership in local provenance; publish the
requirement mapping, frozen version, tested revision, outcomes and verification gaps.

Owner acceptance and the emulator/simulator/physical-device campaign are separate
from implementation closure. The split does not waive independent design, required
non-device integration, or correction of known implementation defects. Follow
`requirements/OWNER-DEVICE-VERIFICATION.md`. Unrun, blocked, failed and central-
deferred checks never count as passing tests.
