# Local native credential throttle behavior

Scope: native company installer/head credentials for the existing self-owned
profile, distinct from employee branch-login throttle configuration. This records
existing policy for shared implementation; it grants no credential match, native
custody, session, approval or issuance authority.

## Compatibility behavior

- A retained failed-attempt count is in 0..1,000,000. Reserving the next attempt
  increments it by one, saturating at 1,000,000 rather than wrapping.
- For positive reserved counts, failure delay is 1,000 ms at count 1 and doubles
  with each subsequent count, capped at 300,000 ms. Count 9 has a 256,000-ms
  delay; count 10 and every larger supported count have the capped delay.
- A deadline is the exact sum of a nonnegative native monotonic elapsed time and
  a nonnegative duration, provided the sum is representable as a signed Long.
  An invalid value or overflow fails closed with STATE_UNCERTAIN, not a wrapped
  deadline, shortened delay or accepting default.
- A count outside its supported domain, or a nonpositive reserved count used for
  failure-delay calculation, fails closed with STATE_UNCERTAIN.

These numerical rules are specific to the unchanged local native profile, not
new global employee policy defaults. Existing profile/wire identities, persisted
counts and bounds remain unchanged.

## Authoritative integration boundary

The real native owner retains reservation before actual password derivation and
native pepper use. Only its actual verifier can complete the reservation. Current
account/credential/delegation/purpose, boot and original invocation deadline are
still checked before approval/signing. Cancellation/unknown completion must not
forgive retained penalties. New boot normalization retains the complete cooldown;
wall-clock passage cannot pay it. All actual native security, readback, persistence
and close/watchdog checks remain mandatory.

Pure arithmetic tests establish only the compatibility behavior above. They
cannot establish native key qualification, credential match, reservation retention,
authentication, approvals, current authority, SQLite, RPC or restart. Those require
production integration under #12/#51/#55/#59; installed cases remain #63 and owner
acceptance #61. Original anchors: POS_PRODUCTION_ARCHITECTURE_PROPOSAL §§5–8 and
POS_TEST_AND_QUALITY_PLAN local identity/security/storage gates.
