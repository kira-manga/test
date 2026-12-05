# Exact-target protection for retained creation projections — 12 November 2026

**Source: `d98900c81dd9b91732e09f3391af90090c8d3bb3`.** [Source binding](source-files.json),
[verification state](results.json). **Compilation/tests/independent review NOT RUN.**

Implementer source inspection of the new recovery UI identified that the application
gateway's pending-original read checked only the account-management area grant before
returning private journal metadata. An allow grant for one management target must not
expose another target's private definition after a target-specific denial.

The pending read now performs the actual service's exact-original protected lookup
before returning any nonempty retained projection, including PREPARED and terminal
records. The actual service authenticates the original creator and evaluates current
target-bound ADMINISTER. The gateway re-observes the current session/policy after that
lookup and before recording/delivering outcomes. A valid terminal outcome is associated
with the exact journal original before delivery. Denied, unavailable, busy, uncertain,
or contradictory terminal/NotObserved results expose no private projection and retain
the journal. A nonterminal NotObserved preserves the original and does not permit retry.
An empty local journal still uses current session/area checks and makes no server-absence
claim. This read never dispatches creation or creates a cancellation tombstone.

This supersedes the pending-read behavior at `88653238`/`81368485`. The earlier
[application gateway](../creation-application-gateway-20261112/README.md) and
[recovery presentation](../creation-recovery-presentation-20261112/README.md)
records retain their original source bindings. This is a source correction found by
the implementer, not independent review or an executed reproduction.

Patch whitespace passed. Shared build admission remains below its disk floor; no new
build request/process was started. Required compilation/regression and independent
exact-target/currentness/terminal-reconciliation qualification remain open. No tests,
frozen expectations, persisted/wire layouts, native signing/custody, original identity,
unknown-outcome rule or unsplit 30,000-ms native budget changed. The prior required
TCP retained-payload assertion failure remains unresolved.

Protected definition capture, new-original form/password-bearing submission and remote
creation RPC remain unfinished. Existing owner packages remain at `a00d8303` and exclude
this source; the auxiliary repository stays PUBLIC. No new Actions/package/installed/
native/financial/central run occurred. No Epic/platform/owner completion is claimed.
