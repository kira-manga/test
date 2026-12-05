# Owner directive — implementation completion and deferred runtime testing

Received 1 November 2026. This supersedes earlier closure rules, not original
functional/security requirements or frozen expected results.

- Close an implementation Issue when its entire defined scope is implemented
  and integrated in production and relevant platform code, reviewed with known
  implementation defects resolved, and required unit and non-device automated
  integration tests pass.
- Emulator, iOS simulator, physical-device and owner/peripheral acceptance runs
  have a separate testing Issue. Pending execution alone does not block a fully
  satisfied implementation Issue. Record each case's platform/minimum OS,
  prerequisites/data, unchanged steps/expectations, implementation links and
  actual results/evidence. Unrun/blocked/failed remain distinct from PASS.
- Missing implementation, broken integration, known defects and failed required
  non-device tests cannot be relabeled deferred testing. Upstream blockers remain
  blockers for dependent implementation; continue independent work.
- If a runtime tool fails, preserve diagnostics and defer its pending cases.
  Do not repeatedly retry unchanged configurations or suspend unrelated work.
  Troubleshooting needs a bounded plan and a concrete reason to retry.
- Finish usable integrated workflows, not isolated slices or cosmetic Issue
  splits. Keep GitHub checklists, dependencies and evidence current.
- Independent requirements-only test design, frozen expectations, genuine
  persistence/communication, Master authority, data integrity and all original
  local requirements remain mandatory. Deferred runs are not product acceptance
  or production readiness. Central implementation and verification remain held.
