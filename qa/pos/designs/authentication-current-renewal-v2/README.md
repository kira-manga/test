# Renewable authentication CURRENT — frozen test design v2

This requirements-derived design covers the additive CURRENT-only
`pos.auth.exchange/2` behavior in #49/#50 and required production integration in
#59. It preserves `pos.auth.exchange/1`, its original physical-lifetime retention,
and the existing authentication and supplier expectations.

[cases.md](cases.md) and [fixtures.json](fixtures.json) contain the frozen inputs
and outcomes. [source-manifest.json](source-manifest.json) records version and
hashes. Every case and variant is **NOT RUN**. No implementation revision,
application execution, native/RPC/persistence result or owner acceptance is claimed.

## Requirements and evidence boundaries

The primary oracles are
[Renewable local RPC CURRENT reads v2](../../contracts/local-rpc-authentication-current-v2.md)
and unchanged
[Local RPC employee authentication exchange v1](../../contracts/local-rpc-authentication-exchange-v1.md).
Existing application custody/currentness, Master-authoritative access and original
operation/recovery requirements remain applicable.

| Label | Required boundary | What it can establish |
| --- | --- | --- |
| SUPPORT | Shared production descriptors/selection/retention behavior with controlled event, native-work and cleanup observations | Supporting routing, arithmetic, identity, retention and ownership assertions only; cannot prove accepted native settlement, admitted RPC or protected storage |
| RPC / STORE | Actual retained admitted physical connection, genuine SDK scope objects, production authentication services and protected native/persistent authority | Required genuine integration; an invented Current DTO, memory repository, wrapper completion flag or controlled native callback does not qualify the boundary |
| APP | Shared production application entry points using the RPC/STORE boundaries | Actual application adoption and retirement; a controlled controller alone is SUPPORT |
| DEVICE | Installed/emulator/simulator/physical application and genuine platform adapters | Deferred execution in #63; missing implementation remains development work |
| OWNER | Owner hands-on acceptance | Separate #61; automation and frozen design are not acceptance |

SUPPORT is additional evidence, never an alternative passing route for RPC/STORE.
Record the actual revision, official SDK version, platform/minimum OS, native
protection/driver, quota, expiry duration, full wire limits, finite timeout and saved
barrier schedule before execution. Hardware-specific guarantees need their DEVICE
profile; do not infer them from a simulator. Central implementation and verification
remain held.

## Common rules and fixtures

- Use synthetic data in an isolated provisioned local namespace. Genuine approval,
  original custody, exact physical identity and current Master authority must come
  from their qualified procedures. Caller IDs, cached grants or controlled ports
  do not establish them.
- `P` is the exact admitted physical lifetime; `O` is an original exchange UUID;
  `B` is its complete request body within one protocol version; `S0` and `S1` are
  distinct genuine exact SDK scope objects. Matching UUID/body/physical coordinates
  do not make an old object the new scope.
- Synthetic SUPPORT quotas 1 and 2 are boundary fixtures, not production defaults.
  RPC cases capture the actual declared finite quota `Q`, expiry and version-1
  byte limits. Use saved monotonic boundary observations rather than sleeps,
  blanket retries or comparison with the Client's unrelated clock.
- Live duplicate, cancellation and lost-output schedules have at most one accepted
  CURRENT handler authentication invocation for an original within its version.
  Native private-authority checks performed by scope callbacks are separately
  observed retained work, not extra CURRENT dispatches or a prescribed check-count
  limit. A reply or returned wrapper is not proof that any accepted native work
  has settled.
- An expired started read is reclaimable only with actual known-clean native
  settlement, finished handler, completed exact scope revocation and cleared owned
  private buffers. Known-clean CURRENT, Denied and Busy all retain these conditions.
  All accepted native private-authority checks must also settle, including those
  accepted before the CURRENT handler starts or outliving its completion.
  A never-started handler with no accepted native work needs expiry, confirmed
  scope revocation and release of every owned decoded request buffer. If a native
  scope check was accepted, its actual clean settlement remains required even
  though the CURRENT invocation count is zero.
- An unavailable/uncertain delivery alone is not settlement proof. Retain unresolved
  native execution. Independently confirmed clean execution is not permanently
  tainted merely by lost delivery; it still must satisfy every cleanup condition.
- Cleanup failure denies reuse of that exact failed entry and retains its slot.
  Quota-1 SUPPORT fixtures show resulting overload without inventing a global
  shutdown rule for unrelated slots.
- Reclamation is not recovery. A subsequent read, including a former UUID, needs
  a new exact scope and fresh Master authentication. Version 1 never gains timed
  reissuance. Missing v2 never falls back automatically to v1.
- CURRENT v2 issues, rotates and revokes **zero credentials** and has zero business,
  stock, money, invoice or approval effects. Exact SDK scope revocation during
  cleanup is separate from credential LOGOUT. Required security/audit work and
  explicit fixture policy changes are not asserted absent.
- Caller-owned secret buffers remain unchanged. Owned decoded request/private-view
  buffers clear after their owned work and cleanup settle. Fixtures contain only
  synthetic sentinels; no runtime credentials or diagnostics are published.
  An input still claimed by any callback is neither cleared nor dropped to make
  room; all separately decoded owned instances remain tracked until their work
  releases them and cleanup completes. Immutable codec/runtime strings are not
  claimed securely erased.
- Record expiry, native acceptance/settlement, handler finish, output commitment,
  revocation, buffer cleanup, reclamation and replacement separately. Late private
  publication after expiry/retirement is zero. Output committed before revocation
  is not a remote receipt and is not retroactively undone.

## Mapping and declared parameters

| Original anchors | Contribution and limits |
| --- | --- |
| OWN-01/02/07/10; CFG-03/05/06/07 | Exact identity, current private-output authority, separate status/business scopes and stale result retirement |
| REL-03/04/09/10 | Uncertain native work, retained original evidence, bounded unavailable behavior and restart without automatic login/reissue |
| Q-SEC-01/02/03/04/06/07/08/09; Q-DB-02/10; Q-RES-01/02/04/09 | Actual native/RPC identity, cancellation, limits, revocation, private custody and genuine durable observations |

These are boundary references, not complete passes for original business scenarios.
The numerical retention quota, expiry and byte/depth limits are declared execution
parameters; v2 must match v1's request/response fields and byte limits. No numerical
default, JSON spelling/order equivalence, global cleanup-failure shutdown policy or
replacement security guarantee is invented here. Supplier Q01–Q05 remain unchanged.
Freeze corrections require a separately derived next version retaining this one
and all earlier results.

## Frozen specification inventory

There are 18 case groups: 10 SUPPORT groups with 164 explicit variants, and eight
separate genuine RPC/STORE groups (R008 also includes APP). The five-condition
retention matrix has 96 rows (three RECLAIMABLE, 93 HELD); the no-native,
never-started matrix has eight rows (one RECLAIMABLE, seven HELD). The eight
pre-handler/input-overlap schedules add six HELD and two RECLAIMABLE outcomes.
These are specification counts, not executed test totals.
