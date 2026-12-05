# Master-authoritative HostClients trust projection

Version 1 — FROZEN_V1_NOT_EXECUTED, 3 November 2026.

This bounded design covers #49/#48: expose SDK HostClients trust derived from the current genuine protected durable device-admission state of the original operational Master. It freezes observable acceptance criteria for that projection and its library store boundary. It does not specify SelectedHosts or a Master SDK pin, authorize LAN/private serving, implement a new admission workflow, or complete device/owner acceptance.

## Required HostClients behavior

For the exact qualified original Master and exact actual SDK AppId, let P be the set of SDK transport fingerprints whose devices are currently active, genuinely original-admitted, and supported by the complete original native/SDK association, explicit full original approval and joined protected/native history. The SDK fingerprint is distinct from the native P-256 identity. Every original association fact and actual Kit correspondence must agree; public DATA and friendly identity strings cannot establish eligibility.

A successful load returns precisely P from one current authoritative membership cut. It changes no protected admission or business state. A successful replace is only an idempotent assertion that its complete proposed set equals P at the current protected boundary. Set order is immaterial. A proposal adding or omitting a member refuses and cannot perform admission, readmission, revocation or any business mutation.

An unknown, held, missing, incomplete, conflicting, retired/revoked or wrong-AppId candidate contributes no pin. An unrelated never-dispatched or genuinely settled no-effect pairing draft does not withdraw an existing qualified member. If the actual original owner, authority or complete census is uncertain/unavailable, the entire projection is unavailable; an empty accepting fallback, copied census or stale in-memory grant is not an equivalent proof.

A projected pin proves only this bounded device-trust eligibility. Exact SDK callback lifetime, current employee/session/device/policy/resource checks and qualified production admission remain independent prerequisites for protected operations. Historical committed effects and unresolved original evidence remain preserved after later revocation.

## Specification files and freeze

- cases-v1.md contains stable case IDs, references, layers, actions and observable expected results.
- fixtures-v1.json contains synthetic symbols, required genuine fixture prerequisites, exact set/count expectations and saved race schedules. Its symbols are not native permits, real fingerprints or fabricated successful originals.
- source-manifest-v1.json lists behavioral requirement sources and the public SDK interface pin.

Version 1 is FROZEN_V1_NOT_EXECUTED as of 3 November 2026, before any executor wiring. Preserve the version-1 cases, fixtures, inputs and expectations. Corrections require a separately derived version and rationale retaining version 1; a blocked executor may not weaken the oracle.

No application or SDK runtime test was executed for this specification. All cases start NOT_RUN. An unavailable native producer, original-history witness, production driver, genuine callback, platform or settled outcome makes the affected case BLOCKED, not PASS. DATA and controlled-source results cannot satisfy genuine production checks.

## Required evidence when executed

Identify the actual application revision and matching official core/LAN/RPC artifacts, genuine source/driver boundary, original qualification prerequisites, relevant platform/minimum OS, saved schedule, actual outcome, independent state observations and limits. Do not include credentials or private diagnostics. Use separate result records, preserving the frozen oracle.

Required non-device persistence/SDK integration is #59. Installed emulator/simulator/physical runtime execution is #63 and owner acceptance is #61. No pending runtime campaign, build result or supporting test establishes this workflow's production or owner acceptance. Central work remains deferred.

## Unresolved policy and public API points

1. Which genuine public authority capability exposes a complete current HostClients membership result joined to original native final settlement, full association/approval and chronological protected admission/event/throttle history? The supplied contracts require those facts but do not identify a concrete qualified consumption/recovery API.
2. Which concrete cryptographic proof/retention/expiry/unknown-outcome profile qualifies the association and completed admission? The native association contract explicitly leaves these boundary choices unspecified. Existing original expiry must be preserved; no duration is invented here.
3. What stable public rejection/unknown/unavailable codes apply to wrong namespace, non-equal replacement, incomplete census and cancelled/interrupted assertion? Freeze the no-grant/no-business-effect behavior now; exact unspecified code names remain pending.
4. What public current-authority/revocation boundary coordinates a projected SDK snapshot with genuine Master revocation and every subsequent SDK admission/use, including multiple processes? A stale snapshot must not become a new current grant after revocation. No particular locking algorithm is specified.
5. Is a direct library revoke/approval operation routed only after an independently authorized durable Master membership change? The store must reject a removal/addition that is not already reflected in genuine current membership. SDK runtime-local refusal/closure must never be reported as durable business revocation.
6. Which matching suitable official release and approved native-adapter/minimum-OS profiles are selected for execution? The pinned interface establishes a public contract only. Genuine Android API24/API31+, Apple and Desktop execution needs the corresponding adapters; other minimums are not invented.
7. SelectedHosts and the Master SDK pin remain separately unresolved. Genuine remote connection/private-serving cases that depend on that missing policy remain blocked without inventing a fixture. This does not remove the independently required HostClients source/store checks.

## Requirement coverage limits

This design covers the HostClients portions of original T08/T09 and the identity, trust persistence, current-authority, revocation, restart and zero-effect security gates cited per case. OWN/CFG/REL/TAX references are local boundary contributions, not claims that the full business scenarios passed. F13 is the RPC identity/transport scope named by the supplied local contracts; the original named security/recovery gates remain the concrete test references.
