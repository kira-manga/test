# Local catalog unit authoring — public behavior

Scope: #17/#62. Extend the existing new-stocked-SKU company publication flow with
explicit base-unit definitions and optional same-dimension conversions. This is
not full catalog, import, pack-sale or receiving completion. All four business
activities and existing original requirements remain unchanged.

## Entry and review

New UI entry requires an explicit base-unit identity, exact unit code, dimension
(COUNT, MASS, VOLUME, LENGTH, AREA or DURATION) and maximum precision 0–6. SKU
quantity precision cannot exceed that definition. Codes are literal `Code` values;
leading zeros, Arabic and case remain exact. No dimension is inferred from a name
or code. Existing unit identities may be reused only with their exact authenticated
meaning; entering an ID does not establish authority.

An optional pack/source unit has a distinct explicit identity and code, the same
selected dimension, its own maximum precision 0–6, and a distinct conversion ID.
Its rate is entered as positive signed-64-bit numerator and denominator, expressed
as base units per source unit. Equivalent ratios normalize to the exact reduced
rate. The new entry starts at conversion revision 0; it cannot edit an existing
conversion version. Zero, negative, overflow and non-integer ratio components are
invalid. No mass/volume evidence or cross-dimension authority is invented.

Review displays every exact unit identity/code/dimension/precision and conversion
identity/version/endpoints/rate. Base-unit price remains a base-unit price; a pack
label never changes price or stock by itself. Preparing, approving and staging do
not issue stock, post payment or submit activation. Signed content includes the
exact definitions and conversions. Recovered originals show retained content, not
current editor substitutions. A changed draft or changed review cannot rewrite an
existing original even when all legacy SKU/price fields remain identical.

## Compatibility and authority

Shared programmatic `LocalCompanySkuDraft` and `LocalCompanySkuPreview` accept
optional `unitDefinitions` and `conversions`. Omitted definitions and empty
conversions preserve legacy content and recovery; there is no inferred legacy
unit registry. Shared UI entry creates explicit definitions, while historical
legacy originals remain readable unchanged.

Company-head signing, current Master employee activation authorization and genuine
native/durable unit-history checks stay separate. Local public validation is not
permission or authoritative uniqueness. Missing native capability/history, stale
sessions or changed permissions cannot be replaced by an accepting fallback.
Signed output is staged only through the original completed native publication
and existing durable employee journal. Duplicate/lost-response/restart recovery
keeps the original identity and exact content. Hardware/security policies are
unchanged. Central implementation and verification remain held.

Verification must distinguish public-input/editor/controlled-port checks from
actual native signing, Master persistence and admitted RPC. All unexecuted
production/platform/owner cases remain unverified; manual acceptance belongs #61.
