# Independent test-design workspace

LOCAL ONLY. This workspace exists to isolate requirements-based test design from application implementation.

Designers may read only:
- This AGENTS.md.
- requirements/OWNER-DIRECTIVE.md and requirements/original-manifest.json.
- Original requirements under requirements/original, **except** BACKEND_ARCHITECTURE_REVIEW.md and backend-review/generator-verification.json (historical backend code review/evidence, not necessary test-design inputs).
- Public behavior-only files under contracts explicitly assigned by the lead.
- Their own assigned designs/<name> output.

Do NOT inspect /root/projects/ukkera/ukkera-pos, /root/projects/ukkera/ukkera-pos-plan-review, implementation mirrors, source/diffs/tests/build logs, or other agents' implementation messages/reasoning. Do not ask implementers for algorithms. Questions to lead must concern requirements/contracts only. No application code/test execution, dependencies, backend work, Git or network. Do not delegate further.

Write only your assigned design directory. Record exact read paths and an isolation attestation. These are instruction-enforced access boundaries, not an OS sandbox; do not claim stronger isolation. Freeze is performed/versioned by the lead after design. Cases must have stable IDs, original scenario/gate references, source file/section citations, fixtures, inputs/actions, observable assertions/expected results, test layer, platform/network/failure requirements, and explicit owner ambiguities. No vague 'works correctly' or implementation-derived expected values. Independently calculate numeric expectations. Specify rejected operations' lack of side effects. Executors later wire tests without weakening expectations.
