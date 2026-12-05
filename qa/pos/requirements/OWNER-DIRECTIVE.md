# Owner directive — local completion and independent verification

Received 24 October 2026. This document records requirements, not implementation findings.

1. Complete **all** agreed local POS features for restaurants, cafés, clothing and supermarkets. Do not stop at first checkout.
2. Independently verify the complete local system using isolated environments and synthetic data.
3. Prepare runnable builds/setup, synthetic test accounts/data, a feature-by-feature manual checklist and exact tested revisions/evidence for owner hands-on testing.
4. The central server/backend phase is on hold until the owner tests and explicitly approves the local system. No remote pushes, publication, deployment or live migrations.

Local scope includes real application workflows and UI, durable database integration, employee/device enrollment, authentication and session lifecycle, permissions, sales/cash drawers/returns, inventory/purchasing/reports, master/client communication and required local backup/recovery. Original requirements remain authoritative. Classify genuinely central-only obligations explicitly; mixed scenarios retain their local obligations. No fake central service or insecure default production administrator is authorized. A clearly identified synthetic local qualification provisioning fixture may exercise already-provisioned local behavior without claiming real central registration.

## Test-design separation (mandatory)
- A component implementer must not author its test cases or expected results.
- Fresh-context designers receive original requirements, intended behavior, public contracts, business rules and observable acceptance criteria only.
- Designers MUST NOT inspect implementation source/diffs, implementation-derived tests, or implementer reasoning. Never read the application checkout, later plan-review documents, existing evidence or workspace source mirrors.
- Record designer, implementer and executor separately. Freeze/version inputs, assertions and expected outcomes before execution. Preserve all earlier versions.
- Executors may wire frozen cases to production services/persistence/communication, but must not change/weaken expectations to fit code. Clarifications need a new separately designed version with rationale.
- Provide business acceptance/E2E AND integration verification against actual production paths. Domain/reducer-only evidence and training/demo/in-memory stand-ins are insufficient.
- Cover duplicate requests, concurrency, cancellation, lost response/retry, process termination/restart, offline operation, stock/money consistency, permission changes, session revocation and backup restore.
- Trace every local feature and each of the **141 original business scenarios** plus applicable engineering gates. Record environment, source revision, observed result, evidence and blockers. Central-only deferrals are not passes.
- Platform/device/hardware tests not executed remain unverified. Build success/test totals alone do not establish completion.
- Never claim complete local readiness prematurely. Finish unblocked work and state remaining gaps honestly.

Work continues without Claude, using explicitly authorized collaborating agents.
