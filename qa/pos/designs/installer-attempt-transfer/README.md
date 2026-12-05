# Installer attempt transfer v1

Frozen 4 November 2026 before wiring or execution. Status: **NOT RUN**.
This bounded specification covers staged authentication for an original allocation
installer under [#55](https://github.com/ukkera/kmp-apps/issues/55),
[#51](https://github.com/ukkera/kmp-apps/issues/51) and
[#59](https://github.com/ukkera/kmp-apps/issues/59).

[Cases](cases.md), [fixtures](fixtures.json) and [results](results.json) form the
v1 expectation set. Preserve its inputs and expected outcomes; a correction needs
a separate version and requirements-derived rationale. No execution is claimed.

The required sequence is durable failed-attempt reservation/readback, read-only
credential preparation, then fresh final verification. These are three separately
admitted native operations, each retaining its original 30-second budget.
The original same-boot action expiry never renews. Reservation and preparation
deliver private one-use data, never approval or a grant. Only actual final
verification can produce the current grant; recovery of an already retained
grant is a separate existing-only operation.

Portable cases IAT-P001–P003 cover fixed-profile scratch data, independent owned
copies, terminal erasure and synchronization. They support the correction without
establishing native password derivation, reservation durability, account mutation,
signing, persistence, lifecycle races or restart. IAT-N001–N005 require genuine
native observations. No fake authorization handle, replacement store, inferred
native test seam or host-only result may satisfy those groups.

All fixture bytes and labels are synthetic. The 32-byte verifier is opaque data,
not a computed credential or usable grant. Work factors, protected-key policies,
storage formats, timestamps, current Master authentication and unknown-outcome
behavior retain their established contracts. This pack closes no full security
gate, business scenario or owner/device acceptance campaign.
