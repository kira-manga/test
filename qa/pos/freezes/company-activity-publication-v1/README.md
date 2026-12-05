# Company activity publication design v1

Version: `company-activity-publication-v1-design-1`.
Status: **FROZEN — NOT RUN**.

The specification covers the local company-scoped activity publication
prerequisite in #14/#28/#51. It contains 27 stable cases, literal wire fixtures,
16 exhaustive activity-set vectors and 65 distinct encoder insertion orders.
Constructed-content stability is checked after caller collection changes.
Cases cite the original ownership, profile, tenant, security, persistence,
compatibility and quality requirements plus the assigned public v1 contract.

`cases.md` defines observable actions, assertions, exact expected outcomes,
layers, platform/fault variants and remaining decisions. `fixtures.json` contains
the fixed codec UUIDs, ordered JSON/domain-content strings, envelope grammar
vectors, byte counts, rejection mutations and native/business fixture requirements.
All-zero signatures are syntax fixtures only.

The v1 domain prefix is 35 bytes; the largest valid definition is 319 bytes,
domain content 354 bytes and envelope 534 bytes. Both input caps remain 49,152
bytes. The padded near-cap records are deliberately invalid and cannot be used
as evidence that a valid v1 record fits exactly at the cap.

Codec/primitive assertions are separated from real native owner authentication,
durable retention, process restart, recovery, compatibility, physical lifecycle
and operational-boundary checks. A passing codec suite would establish neither
native company authority nor branch activation, employee permissions, kitchen
execution, connected FOOD workflows, broader CompanyPosProfile completion or
whole local-system acceptance.

Before execution, freeze this specification and fixed codec fixtures. Also
freeze independent native/legacy fixture manifests, genuine original-owner public
verification identities/endorsement, exact native expected bytes and authoritative
read baselines. Native provisioning may bind role aliases to generated identities;
it must not substitute a caller root or rewrite the fixed codec vectors.
Executors may bind real public adapters without changing expectations.

Record each run's tested revision, genuine services/driver, platform and role,
network/fault profile, actual outcome and evidence. Unavailable, blocked,
unrun, physical-device-unverified and central-deferred variants are not passes.
Original owner acceptance and the held central phase remain separate.
