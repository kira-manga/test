# LAN session and request custody

This describes the working-tree implementation, not a complete LAN verification
claim. Original request/response formats, command identities and durable operation
identities are unchanged.

The Host retains separate actual SDK sessions for employee identity, protected
reads, business operations and authentication exchanges. A transport session is
never an employee grant. Execute, Lookup and reply delivery still authenticate the
current original bearer and check the Master's current employee, device, session,
activated policy and exact business request at their protected boundaries.

## Business operation reuse

Execute and Lookup reuse one actual SDK resource session for an exact physical
connection, original principal, bearer and registered workflow profile. Read and
employee-creation scopes do not enter this pool. Every use captures and retains a
fresh current Master epoch; an expired, retired or policy-invalidated session
cannot be revived.

Each call has separate immutable correlation data: registered procedure, complete
operation identity or command/body/approval, and any additional request binding.
Its SDK resource digest includes every relevant field. A repeated resource must
also match the complete retained request, including exact payload bytes; matching
only a digest does not qualify it. Retained request data contains no bearer or
cached permission. The handler verifies this correlation against the actual SDK
session and decoded request before dispatch.

The previous allocation of a 120-second SDK session per Execute/Lookup could
exhaust the 128-entry Host census during routine business activity. Pooling removes
that per-call session growth while retaining a finite request census. It does not
establish the original performance target; the genuine performance cases still
require execution.

| Bound | Value |
|---|---:|
| Operation records per SDK session | 1,024 |
| Operation payload plus canonical metadata per SDK session | 1,048,576 bytes |
| Operation records across this Host ingress | 8,192 |
| Operation payload plus canonical metadata across this Host ingress | 8,388,608 bytes |
| Resource-session lifetime | At most 120,000 ms and no longer than the current employee session |
| Host entries plus unresolved binding cleanup | 128 |

These byte limits count retained command payload and canonical correlation
metadata. They do not measure object overhead, SDK frames, serialized replies,
native journals or process memory. Other read/authentication/SDK limits remain
separate; no existing frozen limit or expectation is widened by this table.

Capacity refusal grants no access and does not evict a live or uncertain original.
An operation's record remains until the exact owning SDK session is confirmed
revoked and its private binding is released. Receipt, timeout, disconnection hints
and command success are not substitutes for that confirmation. SDK expiry does
not delete the durable business result; recovery uses the original durable
identity under fresh current authorization.

## Verification limits

The changed RPC source passed all 208 existing JVM tests in 26 classes, with zero
failures, errors or skips, and Android compilation. The 32 selected setup tests
also passed in that invocation. These are regressions and compilation; they do
not establish the new pool's exact capacity boundaries, sustained throughput,
simultaneous authenticated Clients, restart recovery or native device acceptance.
The genuine three-process fixture and frozen LAN designs remain separately
reported under #49/#59. The manual campaign remains #63/#61.
