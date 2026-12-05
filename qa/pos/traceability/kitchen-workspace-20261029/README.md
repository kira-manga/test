# Shared Kitchen station/task workspace

**29 October 2026 — integrated and separately source-reviewed; focused regressions passed; dedicated acceptance pending.**
Tracking: [#30](https://github.com/ukkera/kmp-apps/issues/30) →
[#6](https://github.com/ukkera/kmp-apps/issues/6), and
[#40](https://github.com/ukkera/kmp-apps/issues/40) →
[#9](https://github.com/ukkera/kmp-apps/issues/9).

The Kitchen tab now selects the existing protected station directory, exact station
label, station tasks and direct task reads. It reuses the original FOOD Start/Ready
forms, command mapping, durable staging, original-ID recovery and shared UI. No
new protocol, database schema, permission engine or native workflow is introduced.

Configured-station discovery still requires CATALOG_READ; known-station/task reads
retain station-targeted KITCHEN_TASK authority. UI inclusion never grants permission.
Kitchen exposes no owner-order/financial, cancellation, restoration or waste action.

Separate source review found a renewed-entry trap after catalog-directory denial.
The correction permits explicit Kitchen station selection through the existing
current-pending and protected-source attachment review. It requires the current
entry/token and retains draft, physical-ownership and frozen-original-request guards.
Only a successfully accepted current source can clear the review gate. Selection
retires the old page atomically; no operation identity, stored body, ACK or money/
stock effect is created or reset by this correction.

The shared screen shows preparation state and a pending-cancellation warning without
claiming physical printing/start acknowledgment or implementing ingredient disposition.
The source-only review accepted the exact corrected six-path change, +94/-15 lines.

On `4600c5f4e56fff4d11ea013e6e52c5f2b78521cd`, both affected JVM modules compiled and
**13 unchanged frozen regression methods passed**, zero failures/errors/skips.
Source/configuration and frozen fulfillment inputs remained unchanged. These cover
shared recovery/private-state/session-policy behavior, **not the new successful
Kitchen gateway or renewal-denial path**. [Exact results and limits](EVIDENCE.json).

New Kitchen acceptance is NOT_RUN. Full production Master/persistence/admitted-RPC,
restart, concurrency, current-permission races, native/Arabic accessibility and
owner acceptance remain unverified. Complete notes/modifiers/course/hold-fire,
quantities, send/reservations, cancellation/restoration/waste and remakes remain
required in #30. No Feature completion or owner-ready build is established.
Central implementation and verification remain held.
