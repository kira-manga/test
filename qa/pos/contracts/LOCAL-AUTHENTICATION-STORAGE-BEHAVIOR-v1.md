# Local authentication persistence — public behavior contract

27 October 2026. Intended local contract for independently designed verification;
not implementation source, execution evidence or native-provider qualification.
Original identity, protected-storage, session and audit requirements remain the
authority. No central service is needed for ordinary local authentication.

## Credential-attempt boundary

- An attempt belongs to one existing branch-local account, one admitted device,
  one request identity and the captured credential, policy, admission and master
  lifetime. It cannot acquire a different actor, device, branch or incarnation.
- The application-facing operation reserves an attempt, verifies a credential,
  and completes that same attempt. Reservation is durable before expensive
  verification. An attempt and its completion capability are one-use; matching
  scalar identifiers do not allow moving a permit into another captured attempt.
- Exactly two provisioned throttle dimensions apply: the account bucket and that
  account's admitted-device bucket. They change atomically. No missing, corrupt,
  unreadable or stale record becomes a fresh zero-attempt bucket. Switching a
  device does not clear the account's accumulated protection.
- Protected dependencies are current at each authoritative transaction. Account
  disable, credential/policy change, device revocation, writer retirement and
  relevant generation changes invalidate old attempts rather than authorize a
  successful login under new state.
- A reported credential match must come from the installed verifier for this
  attempt. A caller's claimed MATCH alone cannot issue a session or approval.
  Successful throttle completion and its session/approval/audit writes are one
  atomic durable operation; no success is returned from an uncertain commit.
- There is no application-facing arbitrary throttle transaction callback or
  borrowed mutable throttle view. Verification should exercise the supported
  attempt lifecycle and observable effects, not require exposure of such a view.
- Cancellation before admission has no effect. Once durable reservation or
  completion may have occurred, cancellation or a lost response does not prove
  absence and cannot authorize a fresh attempt or duplicate session issuance.
- Failure before commit rolls back the complete transaction. An indeterminate
  commit is reported as unresolved/storage-uncertain, not either a fabricated
  successful login or confirmed rollback. Reopening reads retained state rather
  than resetting account, throttle or audit history.

## Throttle policy and clocks

The test fixture may choose explicit values within this public policy domain:
`freeFailures` 0..5; `initialDelayMillis` 1000..60000;
`maximumDelayMillis` from the initial delay through 86400000;
`attemptTimeoutMillis` 1000..300000. Defaults are not mandatory business policy.

After the free failures, the delay starts at the configured initial delay and
doubles for each further failed attempt, capped at the configured maximum.
A valid verified match clears failed-attempt delay. Verifier unavailability is
not a match; it imposes at least the initial delay without falsely recording a
wrong password. An expired or interrupted outstanding attempt is not a free
guess. Boundary timestamps use a suspend-inclusive monotonic elapsed value and
boot identity. Same-boot clock rollback denies. A new boot never credits elapsed
wall-clock time toward a retained delay. Counters must not wrap.

## Protected record compatibility

Existing record wire identities, key coordinates, AAD binding, schema numbers
and budgets must remain compatible as new profiles are added. There is no
requirement that the original profile set can never grow. A profile is selected
by its explicit wire identity, never by enum ordinal. No profile may alias another.

| Wire identity | Key record identity | Maximum plaintext bytes |
| --- | --- | ---: |
| `account` | local actor | 262144 |
| `effective_policy` | local actor | 1048576 |
| `admission` | device | 16384 |
| `throttle` | local actor plus dimension | 4096 |
| `local_session_issuance` | session | 4096 |
| `local_auth_configuration` | local actor | 4096 |
| `local_refresh_issuance` | session | 4096 |
| `local_auth_event` | event | 4096 |
| `local_session_archive` | session | 4096 |
| `local_action_approval` | approval | 16384 |

Each includes organization/company/branch scope. Throttle dimensions are exactly
`account` and `device:<canonical device UUID>`. All listed table schemas are 1;
the protected envelope format is 1, AES-256-GCM, with a 12-byte nonce and 16-byte
tag. These constants describe compatibility, not permission to invent crypto or
claim an operating-system provider is qualified. Payload budgets are independent
of command wire budgets. Empty/excess/invalid payloads are rejected, never
truncated. Plaintext, passwords, verifiers and bearer tokens must not enter
diagnostics, public records or ordinary exports.

The existing AAD remains length-framed and binds its domain, envelope format,
algorithm, storage-key reference, explicit table identity/schema, full scope,
record identity, throttle dimension (when applicable) and record revision.
Cross-profile/key/scope/revision substitution must not open a protected record.
Immutable issuance identities and retained revocation/archive/audit facts must
not be repurposed as current bearer credentials on restart.

## Verification boundaries and requirements anchors

Derive fixtures, assertions and expected values independently. Test the real
production service and durable SQLite path wherever that layer is claimed.
Storage-only checks do not qualify the OS key provider, device custody, LAN,
full login or business acceptance. Missing public fault/provisioning/observation
bindings are explicit prerequisites, not permission to substitute test-only
authentication or to relax an expected result.

Primary anchors: `POS_OPERATIONAL_SPECIFICATION.md` §2 local identity;
`POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md` security persistence and local identity;
`POS_TEST_AND_QUALITY_PLAN.md` Q-SEC-01/02/03, Q-DB-02 and lifecycle/recovery gates;
`POS_ACCEPTANCE_SCENARIOS.md` OWN-01 and applicable permission/session cases.
The complete original scenario register remains unchanged; this focused contract
does not itself satisfy every scenario or replace existing frozen evidence.
