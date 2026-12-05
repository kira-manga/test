# Local configuration stale-original recovery — public behavior

Scope: #35/#51; original atomic-command/recovery and Master-authoritative
authorization requirements remain unchanged. This contract defines a bounded
recovery capability, not completion of all configuration or recovery features.

## Requests and decisions

The command is `local.configuration.write` version 1. Configuration of a
warehouse, external tender or supplier carries its exact target definition and
nullable `expectedStorageRevision`. A null expectation matches only an absent
target. A present target matches only its actual storage revision. Storage
revision 1 holds domain revision 0; subsequent storage and domain revisions
advance together. A domain revision is not a storage-CAS expectation.

An authorized stale request returns `configuration.stale_revision` with
`LocalConfigurationResultV1(code="configuration.stale_revision", id=null,
revision=null)`. It must not update the target or create business claims/jobs.
An inactive warehouse instead returns `warehouse.controlled_retirement_required`,
even when its storage expectation is stale. Tender/supplier active state does
not override their stale-storage refusal. A matching expectation is not a stale
refusal; all other existing validation and capacity rules still apply.

For a valid ordinary warehouse/tender/supplier write, the successful result is
`LocalConfigurationResultV1(code="configuration.applied", id=target,
revision=nextDomainRevision)`: domain 0/storage 1 for creation, then each advances
by one. The result's revision is the domain revision, not the storage revision.

The public target definitions are:

- `LocalWarehouseV1(id, names, active)`.
- `LocalTenderV1(id, names, kind, requiresTerminal, requiresReference, active)`,
  with kind CARD, EXTERNAL_WALLET or OTHER.
- `LocalSupplierV1(id, names, active)`.

`LocalNamesV1` carries English and Arabic text, at least one nonblank, each at
most 160 UTF-16 units, with no control characters. IDs are canonical lowercase
UUIDs; revisions are nonnegative signed 64-bit values with existing canonical
decimal-string serialization. Existing canonical request/result codecs remain
unchanged; this document does not introduce a new wire format.

## Authority and affected resources

The Master independently validates the interactive local employee's current
session/device/permissions at execution. Required permission is ADMINISTER with
WAREHOUSE_CONFIGURE, TENDER_CONFIGURE or SUPPLIER_ADMINISTRATION respectively.
The original authorization binds branch scope, target, previous domain revision
(0 for absence), exact semantic payload and original operation identity, reason
`local.configuration`, and no monetary/base/owner limit.

Recovery resources are exactly AUTHORIZATION(original actor),
AUTHORIZATION(target), and, for a present target, AUTHORIZATION(its original
authorizedBy). Duplicates collapse as a set. Warehouse additionally requires
STOCK(target); tender/supplier do not. No wildcard or unrelated resource grants
authority.

## Bounded recovery and immutable originals

Supported recovered refusals are only stale ConfigureWarehouse with active=true,
ConfigureTender and ConfigureSupplier. Other genuine refusal codes/subtypes
remain held/unsupported, not accepted, rewritten or misreported as malformed.
Missing or uncertain history never counts as an empty accepting source.

Recovery compares authentic complete original BEFORE target state, the original
authorization, canonical request, exact refusal bytes and resources. Later target
edits must not reclassify the original decision. Original proof and current access
at protected result release are separate obligations.

The retained refusal has no business aggregate writes, claims, domain jobs,
approval or final deadline. Its five nonbusiness mutations are the operation/result,
journal, audit, ordinal-0 journal-upload outbox and branch advance. Their literal
ownership, images, hashes, sequence and epoch, and all earlier read dependencies,
must close; merely counting five changes is insufficient.

Duplicate requests, lost replies and restart recover that same original result
without a second decision or target edit. Permission loss cannot authorize a new
operation, erase an uncertain original, or disclose a protected result. Central
services remain held. Device-dependent execution is tracked separately; missing
implementation or failed required non-device automation is not deferred testing.
