# Independent POS verification — preserved requirements, no transferred passes

This is a byte-preserving relocation of independently designed cases/contracts,
freeze manifests and existing executor wiring. It is not a new test design or an
execution result. Historical absolute paths remain provenance and may need
explicit path mapping by executors; never rewrite a freeze to make it pass.

- Requirements: `requirements/original/` (same original 19-file handoff).
- Four frozen suites: `freezes/{auth-v1,commerce-v1,scope-v1,physical-observation-v1}`.
- Additional frozen suites: `designs/bootstrap-fresh-v1` and
  `designs/report-export-fresh-v1`; the latter retains its prior amended version.
- Independently derived pricing input: `designs/pricing-fixture-v1`, `contracts/`.
- Existing source-aware harness work: `wiring/`; not all paths/providers are runnable.
- Historical complete-scope matrix: `traceability/historical-v4/` and its lead
  disposition. Its source is older than this branch; **no acceptance inheritance**.

Together the six suites retain 645 cases / 2,343 assertions. Complete independent
acceptance passes: **0**. All 141 original scenarios and local parts of mixed
scenarios remain required. Central-only deferrals are NOT passes. Raw historical
execution packets are preserved locally, not uploaded; new execution packets also
stay local, with reviewed non-sensitive summaries committed as appropriate.

Read `AGENTS.md` before a designer task and `executions/AGENTS.md` before execution.
The old instructions' no-Git rule still applies to helpers/designers. The owner's
new branch-only Git authorization is exercised by the lead, not by test agents.
Designers must remain source-blind; source reviewers/executors are not eligible
to create new independent designs in the same exposed context. Never change an
input, assertion or expected result to accommodate the implementation.
