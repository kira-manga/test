# Original local RPC identity binding

Scope: #48/#49/#50 and F13. This is an identity boundary for an official
P2pKit adapter, not permission to activate remote serving or an alternative
authorization engine. Business permissions remain enforced by the current Master.

## Required behavior

- Consume matching official core/LAN/RPC `0.8.0-rc8` artifacts. Do not apply
  historical library patches. Scoped APIs are required for private registrations;
  legacy device-only registration is not an equivalent security boundary.
- A binding starts only from a currently verified interactive local employee and
  the actual authenticated physical peer/connection. Peer fingerprint, physical
  lifetime and connection evidence come from trusted native transport, not an
  RPC body, discovery, a login label or a client permission hint.
- Retain the original branch scope, employee, device, session, generation,
  admission revision and physical peer identity. A successor employee or new
  session must never adopt an old binding, even on the same admitted device.
- Require a positive finite SDK lifetime from trusted composition. It is an
  additional bound, not a substitute for current qualified native expiry and
  continuity checks; the SDK's infinite default must not be inherited silently.
- Recheck the captured original credentials against the current authoritative
  principal source for each authorization attempt. Null, revoked, disabled,
  expired, wrong-purpose or changed identity/context is refusal. A different
  employee/session/generation/device/branch/admission is not a rebinding.
- Refuse if actual peer evidence is missing, changed or no longer current.
  Cancellation propagates; local errors fail closed without private diagnostics.
  A retired binding cannot become live again or retain an owned bearer indefinitely.
- Caller-owned credentials remain caller-owned. Any retained credential copy is
  private, nonserializable, redacted and released on retirement or failed binding.
  Source calls must not receive a caller-owned mutable secret.
- A fresh successful identity check is not a permission grant, an original
  resource authorization, a durable operation result or an outbound commitment.
  Exact current Master resource checks and SDK revocation/commit ordering remain
  required before sensitive production serving can be installed. No accepting
  fallback or unqualified native serving is allowed.

## Verification boundary

Independently freeze identity/purpose/peer mismatch, revocation, cancellation,
secret ownership and lifetime cases. Controlled principal/peer seams are unit
evidence only. Actual native admission, authenticated LAN, Master transaction/
outbound ordering, duplicates/status/error disclosure, restart and installed
platform integration remain separate required automation. Physical-context
isolation and the selected invoke-only profile are not waived by this contract.
Central implementation and verification remain held.
