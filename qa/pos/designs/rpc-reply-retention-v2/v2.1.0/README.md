# RPC reply retention — supplemental design v2.1.0

Status: **FROZEN / NOT RUN**. This separately versioned supplement adds the
explicitly assigned [reply-retention observation contract](../../../contracts/rpc-reply-retention-observation-v2.md)
to the requirements used by [v2.0.0](../README.md). It does not rewrite v2.0.0
files, gaps, or outcomes, or the original frozen test/failure. No implementation,
application/SDK test, independent review or acceptance has occurred here.

## Rationale for the separate version

The additional contract supplies behavior v2.0.0 conservatively left unbound:

- Same-original recovery uses the original live call's supported route on the
  same eligible Host/physical/session original, without invoking the handler again.
- A Receipt authorization attempt differs from successful protected application
  of that Receipt. A nonapplied acknowledgement leaves the exact body retained;
  applied acknowledgement releases its body after actual remaining owners settle.
- Exact per-original body/lease observation may use read-only diagnostics on the
  unmodified official runtime when public diagnostics cannot supply that evidence.
  Observation may not mutate state, confer authority, replace transport, patch SDK
  code or pin payloads. Normal and instrumented outcomes/scheduling are separate.
- Temporarily denied Success disclosure can recover only after actual current
  access is permitted. Explicit connection replacement that ends calls is not
  continuation; restart uses stable business-result recovery after fresh auth.

The supplement therefore adds [12 exact cases](CASES.md), [observations and
fixtures](observations.json), [remaining binding gaps](GAPS.md) and a
[separate run record](run-record-template.json), fixed by [FREEZE](FREEZE.json).
It retains the v2.0.0 opaque payloads, independently calculated retail result,
source mapping, real-production layer requirements and original reporting gate.
New cases have distinct `RRV21-*` identities. A v2.1.0 result cannot overwrite an
old RRV2 result or convert an unobservable v2.0.0 row into a historical pass.

This version adds no cache-expiry, post-Receipt replay, physical zeroization,
unbounded retention or latency guarantee. Its retention samples stay inside a
recorded supported eligibility interval and below capacity. Unspecified exact
APIs, codec bindings and observability remain explicit gaps. A fresh durable
business lookup never counts as same-original transport recovery.

## Citation correction, preserving old bytes

The v2.0.0 source key `TG5` referred to the coroutine lifecycle paragraph in
original technology guide **§6, Koin and coroutine ownership**, not §5. The quoted
behavior is unchanged: cancellation/timeout does not establish transaction
failure, and cancellation must not be relabeled success. This supplement uses
`TG6` for that same independently allowed original requirement. The old source
file and its result remain retained; this correction is not an execution result.

## Source and evidence discipline

`OBS` in this version means the added observation contract's named sections:
Eligible result and direct observation; Acceptance, acknowledgment and cleanup;
Reconnection, restart and authority; Discrepancy evidence. All other source keys
refer to [the retained requirements mapping](../SOURCES.md), with TG6 corrected
above. No application or SDK implementation, diffs, implementation-derived tests,
review/build logs or current discrepancy investigation was read by this designer.

The executor must preserve and execute/report the original test independently,
and separately identify v2.0.0, normal v2.1.0 and instrumented v2.1.0 outcomes.
Observed body custody, durable application acceptance, Receipt application,
source cleanup, business commit and temporary allocation attribution are separate
facts. Only actual observations support them. A new lifecycle pass alone neither
explains the historical counter failure nor resolves #88/full LAN verification.

Ignored local provenance records the assigned extra read, the phase ordering,
actual design ownership and limits of isolation. No stronger independence,
execution, review or acceptance claim is made.
