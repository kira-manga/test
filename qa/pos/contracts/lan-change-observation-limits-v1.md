# LAN change observation resource limits — public behavior v1

This additive contract bounds retained read selections for the snapshot/pull and
[coherent batch](lan-master-client-synchronization-v2.md) routes. It does not
change original business commands, frozen expectations, employee session policy
or transport reply-retention duties.

An observation session belongs to one actual physical connection, original
employee/session identity and fixed installed profile. Fresh requests and every
protected disclosure still require current Master authorization for each exact
selection. Reusing a retained read selection is not a cached permission. Concurrent
requests keep distinct original request identities and immutable argument binding;
one request cannot replace or revoke another merely by selecting the same query.

The retained selection limits are:

| Scope | Distinct selections | Selection sets | Raw selection payload bytes |
| --- | ---: | ---: | ---: |
| One observation session | 128 | 128 | 262,144 |
| All observation sessions on one Master | 4,096 | 4,096 | 8,388,608 |

A selection set is an immutable ordered grouping used by a single or batch read.
Reusing the exact selection in several sets does not multiply its retained raw
payload quota. Each set and member still has an exact normalized identity; a
digest cannot authorize different content. These are retention bounds, not
promises about total application heap or total business throughput.

Capacity exhaustion produces a bounded refusal with no projection, cursor,
private result or partial adoption. A capacity-only response may report only
`CAPACITY_EXCEEDED`, under current original identity/physical-session checks; it
cannot serve data without the exact retained selection and its current query
authorization. Malformed or oversized input remains separately refused. Neither
capacity failure nor a read retry may repeat a business mutation or retire
unresolved native custody as though cleanup succeeded.

Repeated healthy polling of an unchanged bounded set cannot consume a new
employee/authentication session for every poll. A finite resource lifetime can
require a freshly authenticated read observation session; its expiry does not
re-enroll the device or replace the durable original operation journal. Exact
expired/revoked-session cleanup and physical retirement remain required. Pending
work is not evicted based on an assumed transport Receipt or elapsed caller wait.

Twenty-five independent Clients, each retaining one 32-selection batch with
65,536 aggregate raw request bytes, fit these selection bounds. This arithmetic
does not qualify the original 25-Client performance workload, native memory
budgets, business-call session retention, or real-device behavior; those need
their own actual execution and measurements.
