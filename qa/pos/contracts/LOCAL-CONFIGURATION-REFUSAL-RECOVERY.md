# Warehouse, tender and supplier refusal recovery

Scope: #35/#51. This extends the bounded recovery capability in
[the stale-original contract](LOCAL-CONFIGURATION-STALE-ORIGINAL.md), not the
configuration wire format, authorization policy or any other command subtype.
Its request, result, resource and original-custody requirements remain unchanged.

## Complete refusal decisions for these three workflows

An authorized ConfigureWarehouse, ConfigureTender or ConfigureSupplier operation
may produce these retained refusals:

- `warehouse.controlled_retirement_required`: a warehouse request with
  `active=false`, regardless of target presence or its storage expectation.
  Ordinary configuration still cannot retire or create an inactive warehouse.
- `configuration.stale_revision`: any of these requests with a storage
  expectation different from the exact original BEFORE storage revision, unless
  the warehouse retirement refusal above applies. Null matches only absence.
- `configuration.capacity_required`: a matching expectation on a present target
  whose storage revision is 9223372036854775807, unless either earlier refusal
  above applies. Its domain revision is 9223372036854775806. No increment,
  overflow, partial write or new decision is permitted.

Each refusal returns `LocalConfigurationResultV1(code=the exact refusal code,
id=null, revision=null)`. The target's complete original definition and both
revisions remain unchanged, or absence remains absence. Refusals have no business
aggregate writes, claims, domain jobs, approval or final deadline.

## Recovery and preservation

All three decisions above are supported for their applicable request subtypes.
Recovery derives the actual original decision from authentic complete BEFORE
state and the exact original request and authority; a retained code alone is not
proof. For example, an active warehouse cannot recover a retirement refusal,
a stale tender cannot recover capacity instead of stale, and a matching
non-saturated target cannot recover any of these refusals.

The full original requirement, exact deduplicated resources, canonical result
bytes/hash, earlier dependencies and all five literal nonbusiness mutations must
close as specified in the stale-original contract. Later target edits, permission
changes, duplicates, lost replies and restarts cannot rewrite the original.
Current Master authorization is independently required for protected release.

Other configuration subtypes and genuinely unsupported histories remain held;
this does not complete rejected SKU activation or recover missing native evidence.
Older frozen stale-only expectations remain historical. In particular, their
unsupported-retirement recovery expectation is superseded by this explicitly
expanded capability, not silently changed in its original freeze.

Device-dependent execution remains in #63. Missing production implementation or
failed required non-device tests cannot be deferred there. Central services stay
held.
