# Independent execution boundary — after design freeze only

This subtree is for explicitly assigned test executors, not active test designers.
The parent workspace's source-isolation rules continue to govern all test design.

- Executors may inspect the assigned frozen cases and application production interfaces/source
  solely to wire execution. They may not invent or alter case inputs, assertions or expected results,
  copy implementation-derived expectations, edit production code, or overwrite any frozen design.
- Record the exact design hash, tested source manifest, synthetic environment, per-assertion
  observed result and remaining variants/blockers. Keep implementation/design/execution
  attribution and raw operational provenance in local records, not published evidence.
- Use new unique run directories; preserve failures and diagnostics. A partial assertion slice is
  PARTIAL, never a complete-case or original-scenario PASS. Builds and harness setup are not cases.
- All work local. No central services, real business data, real payments, deployment or publication.
- A former designer taking an executor role must first freeze that entire design and record the
  phase transition. They cannot subsequently author source-blind amendments in that same context.
