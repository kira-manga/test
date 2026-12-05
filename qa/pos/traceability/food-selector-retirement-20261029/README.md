# Atomic FOOD selector/page retirement

**29 October 2026 — source correction reviewed; focused JVM regressions passed.**
Tracking: [#40](https://github.com/ukkera/kmp-apps/issues/40) and
[#31](https://github.com/ukkera/kmp-apps/issues/31).

Source review identified separate state emissions that changed the FOOD selector
or workflow before clearing the previously accepted page. The shared FOOD renderer
consumes the attached page directly; generic actions also consume its forms.
A post-acknowledgement selection could retain that mismatch across suspended
pending/read calls. This is a source-supported presentation defect, not an
executed screen reproduction or a demonstrated master-authorization bypass.

The shared controller now retires the page and read errors in the same state
update as explicit FOOD selection, no-form refresh, collection/workflow navigation
and validated FOOD post-acknowledgement selection. The correction introduces no
new operation-ID/result/acknowledgement resets, changes to menu-draft handling,
permission grants, persisted formats or RPC contracts. Existing workflow and
collection operation-panel resets are unchanged.

Separate bounded source review found no blocking finding. The reviewed controller
SHA-256 is `379e429ec40e35a6fbb00e582598ccae7f4e547ef3b72b8f12f4354afbb082e4`.
`git diff --check` passed.

On source revision `2d68477a18c82d24c0454af3deafd4a71bc4f9ed`, shared UI JVM
compilation succeeded and **10 unchanged frozen session/recovery regression
methods passed**, zero failures/errors/skips. Source/configuration and frozen
inputs remained unchanged during execution. [Exact suites and limits](EVIDENCE.json).
These controlled checks do not establish new fulfillment or real Master/RPC behavior.

The [independently frozen presentation slices](../../freezes/fulfillment-handover-public-slices-v2/README.md)
remain unchanged. [Three supported original-ID recovery checks](../fulfillment-recovery-20261029/README.md)
subsequently passed on `5ad3922`; the other prepared non-recovery checks remain
blocked/unwired. Full transient rendered-frame capture, positive gateway qualification,
genuine Master/persistence/admitted-RPC and native-platform checks remain unverified.
No Feature completion, owner-ready build or owner acceptance is established.
Central implementation and verification remain held.
