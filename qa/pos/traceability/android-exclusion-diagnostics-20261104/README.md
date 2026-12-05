# Android native exclusion diagnostics — 4 November 2026

Owner: #55 under #14. Source: the commit containing this record.

## Existing finding, not a repair

The preserved [native founding stages](../android-founding-stages-20261102/README.md#corrected-source-api24-execution--2-november-2026)
reached founding-retention readback. Later installer authentication returned its
factory/preflight path and derivation, then the same worker sent its process SIG9
before a pepper-tag return was observed. The exact exclusion caller is not logged;
deadline exhaustion remains a timing-supported hypothesis, not a proven trigger.
The factory interval includes native preflight, reservation and readback, not only
provider construction. No successful founding or completed runtime test is inferred.

## Source change and review

`AndroidOwnedInstallationWork` now gives every existing direct exclusion path a
finite static cause. Its Room guard has a separate cause; external unknown-close
calls retain their existing behavior. The first exclusion schedules one best-effort
message on the existing IO scope containing only cause, static segment phase,
OS elapsed sample and deadline. It captures no token, credential, native task,
identity or database content and introduces no persistent diagnostic store.

Retirement and first-wins exclusion are still set before signal requests. The
actual-closed guard, original PID/UID check, killProcess then SIG9, 30-second
native budget, disarm, lease retention and unknown-outcome rules are unchanged.
Capture/dispatch/logging failures cannot grant authority, release custody or skip
the signal path; no logging coroutine is awaited. Asynchronous logging may lose
the race with SIG9, so absence of a message still cannot identify the cause.

Focused source review accepted the diagnostic-only change. Affected security
and gateway Android compilation, Android localTesting application Kotlin
compilation and Desktop Kotlin compilation passed in the final warehouse
integration command. [Command and outcome](../warehouse-rpc-workflow-20261104/README.md#review-and-automated-verification).
No new test oracle, emulator attempt, process exclusion or native founding test
was executed. Existing tests do not provide an exclusion-specific host seam.

## Remaining work

- Execute existing-only openOriginal → company/allocation inspection →
  recoverOriginalPreparation on a working Android API24+ target; do not refound,
  redispatch unknown work or fabricate missing history.
- Preserve original credentials, allocation/penalty/reservation and uncertain
  durable outcomes; require confirmed native close before custody release.
- Record an actual cause message if available, and distinguish it from a confirmed
  complete runtime result. No measured improvement or founding repair is claimed.

Known native implementation/integration work remains #55/#51/#59. Deferred
installed execution is #63 and owner acceptance is #61, both unpassed. Central
implementation and verification remain held.
