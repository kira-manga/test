# Shared session policy continuity — 29 October 2026

**Implemented and source-reviewed; bounded automated checks passed. #50 remains open.**
[Exact source, frozen selections and results](EVIDENCE.json).

## Integrated behavior

- A protected current-session read can adopt a newer policy on the same live
  connection without treating a still-enabled employee as logged out. Identity,
  revision consistency and durable token-rotation checks remain mandatory.
- Old workflow/admin/catalog/physical adapters retire before replacement. A
  missing policy notification does not let a cached adapter acquire new credentials.
- Common presentation refreshes allowed navigation and clears withdrawn entry
  history, projections and configuration/administration input. Exact grant values,
  not coarse area equality, determine private-input cleanup.
- Revision-only changes retain supported same-entry input. Report/cost-only
  changes can retain ordinary cashier search/input while still retiring report
  projections, physical actions and confirmations. Other policy changes clear
  input conservatively; this is not full target/action-specific continuity.
- Original pending IDs/bodies remain recovery-only. Review corrected a hidden
  lookup control after cleanup and loss of an unactivated continuation during a
  second replacement. No automatic submit, acknowledgement or physical retry is added.

These are `commonMain` changes. No persisted/RPC format, native connection owner
or master authorization rule is changed. Presentation epochs are cleanup hints,
not grants or proof of policy history the client never observed.

## Actual verification

One source-stable verification checkpoint passed:

| Check | Actual result |
|---|---|
| Production gateway with encrypted JVM credential/intent journals | Eight frozen assertion slices passed: the earlier four plus four policy/retired-adapter slices; journals reopened through production APIs. |
| Common runtime/navigation | Two frozen assertion slices passed: supported in-memory cashier search across renewal and report-only narrowing; withdrawn report route rejected. |
| Existing UI JVM regressions | The same 45 tests passed unchanged. |
| Android localTesting and Desktop compilation | Both tasks executed successfully. This is not installed-device execution. |

All 55 selected methods passed with zero failures, errors or skips. The gateway
uses controlled authentication/policy/refusal replies; the two new runtime slices
use controlled session projections and unavailable business reads. They do not
supply actual master activation, successful protected report/quantity projections,
original pending-payment fixtures, durable UI checkpoints or admitted RPC.

## Remaining development and acceptance

All **33 complete session cases / 70 variants remain NOT_RUN**. Genuine
master/persistence/RPC and revocation-race integration, original payment/body/
stock/money preservation, sensitive report/cache/subscription cleanup, native
reconnect/confirmed close, and a limited recovery view after every area is removed
remain required. Apple execution is unverified. The two source-review fixes do
not themselves constitute failure-schedule test results.

Physical/owner acceptance remains separate in #61. No current owner-ready build,
complete session Feature, production readiness or central authorization is claimed.
