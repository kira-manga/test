# Local catalog unit authority — public behavior

Task [#62](https://github.com/ukkera/kmp-apps/issues/62) is a prerequisite for the
complete local unit/pack workflows in #17, not their completion. Original
CAT-02/03/08/09, LF-CAT-03 and validated atomic activation remain required.

## Signed definitions and compatible values

The existing `LocalPublishedSkuV1` may carry an optional `unitDefinitions` list
of existing `CatalogUnit` values. A unit has exact `id`, `code`, `dimension` and
`maximumScale`. `UnitDimension` is COUNT, MASS, VOLUME, LENGTH, AREA or DURATION;
maximum scale is 0–6. `Code` contains `original`, `normalizedKey` and
`normalization`; EXACT_V1 preserves exact text and requires equal original/key.
Code text is 1–256 UTF-16 units with valid surrogate pairing. No implicit trim,
case folding or numeric conversion is permitted. IDs are canonical lowercase
UUIDs, not authority. Definitions must be inside the authenticated canonical
publication, never attached as unsigned activation hints.

Absence of the additive field must preserve every legacy canonical byte. It
means unknown unit authority, not COUNT or an inherited registry. New readers
must read old publications unchanged; strict old readers need not accept an
extended publication. Old active publications and historical documents must
not be rewritten, reclassified or silently reinterpreted.

`LocalUnitConversionV1` retains exact ID, revision, source/target IDs, positive
`UnitConversionRate` and nullable evidence ID. Ratio components are positive
signed 64-bit integers; the rate serializes as a reduced canonical string
`numerator/denominator`. Constructing a ratio may reduce equivalent fractions;
noncanonical wire spelling is not interchangeable with canonical signed bytes.
Revisions are nonnegative signed 64-bit integers. The target is the publication's
base unit; source and target are different. A conversion is bound to its exact
product, endpoints and version, not a universal conversion inferred from labels.

Quantity has exact `unitId`, signed 64-bit `scaled` and integer `scale` (0–6).
The quantity equals `scaled / 10^scale`; the positive business-input requirement
is separate from signed historical ledger values. Destination storage overflow
is outside the signed 64-bit scaled range and must not wrap or saturate.

### Canonical publication fixture contract

`LocalConfigurationCodec.canonicalPublication(LocalPublishedSkuV1)` returns UTF-8
bytes: literal `ukkera.company-sku-publication/v1` followed by one LF and compact
JSON with no terminal LF. The legacy field order is:

`company`, `publicationId`, `skuId`, `productId`, `catalogRevision`, `skuRevision`,
`names`, `code`, `barcodes`, `baseUnitId`, `quantityScale`, `tracking`,
`fulfillment`, `requiresExpiry`, `canPurchase`, `canSell`, `active`,
`conversions`, `prices`, then optional `returnPromise`.

Company has `organizationId` then `companyId`; names has `english` then `arabic`.
The publication's SKU `code` is a plain JSON string, not the unit's `Code`
object. Its existing grammar is 1–96 visible ASCII characters (U+0021–U+007E).
For example, the leading-zero SKU code is `"000012"`. The nested `Code` object
described above belongs only to each unit definition; these fields must not be
conflated. Barcode strings retain their existing visible-ASCII grammar.
IDs and enum names are JSON strings. Revisions are canonical nonnegative decimal
JSON strings, for example `"1"`, not numeric tokens, objects, leading-zero or
exponent spellings. This is the existing `Revision` wire contract and must not
change to accommodate a fixture.
quantityScale is an integer token; flags are JSON booleans. Defaults are encoded,
except absent returnPromise and absent unitDefinitions are omitted entirely.
An independently specified legacy golden can use an ordinary QUANTITY/RETAIL
SKU with `canSell=false`, no prices/conversions and no return promise, avoiding
unassigned tax/price encodings. Unknown fields and invalid values are rejected;
do not derive a golden by calling the encoder being tested.

The extension follows legacy fields. Each unit serializes `id`, `code`,
`dimension`, `maximumScale` in that order. Code serializes `original`,
`normalizedKey`, `normalization` in that order. These are intended public wire
contracts; their inclusion here is not a passing compatibility result.

## Authoritative admission and immutable history

Current Master employee/session/device policy independently authorizes local
activation with CATALOG_ACTIVATE/ADMINISTER. Company-head content approval is
separate; a valid signature or visible Client action never grants activation.
Publication scope, existing predecessor/version and complete dependencies must
still be validated in the real authoritative operation.

New definition-dependent admission requires complete authenticated original
native-local company history and durable local activated history. This is not a
claim of company-global registry completeness or permission to create arbitrary
cross-branch identities offline. Missing, uncertain, truncated, conflicting or
unavailable history cannot be treated as an empty accepting registry. A pending
native signing intent is unresolved, not completed content. A failed refresh
cannot leave an old completeness result usable for a new activation.

An ID/code already defined must retain its exact meaning; a reused normalized
code cannot name a different unit. Existing legacy raw unit IDs cannot receive
a newly invented dimension. Existing conversion versions cannot change rates,
product or endpoints; a future approved rate uses a later compatible version.
Historical receipts keep their original conversion and quantities. New unit
definitions and conversion version checks must observe one consistent history
at the serialized activation/current-use boundary, including concurrent changes.

Base/source units must resolve to exact authenticated definitions. SKU precision
cannot exceed its base unit precision. Same-dimension quantity conversion uses
exact rational arithmetic and rejects an unsupported input precision, overflow
or a result not exactly representable at the destination scale; it never rounds
to force acceptance. This contract adds no rule requiring every mathematical
quantity to be representable for an otherwise valid ratio.

Cross-dimension admission remains unavailable until real retained evidence binds
the exact product, endpoints, rate and applicable conditions. An evidence ID
alone is insufficient. Full evidenced mass/volume functionality remains required
in #17; this prerequisite does not silently remove it or claim it implemented.

## Read-only native snapshot boundary

`LocalCompanyBusinessPublications.currentCompletedSnapshot()` and the equivalent
trust read expose nullable `NativeCompanyBusinessPublicationSnapshot`. It is
created only by the original native owner, not by an employee request. A present
snapshot contains company/root identity, observed nonnegative ledger generation
and `completedPublications`, each an immutable original
`CompanyBusinessPublicationOutput` with proposal, action/key IDs and signature.
Callers receive copied lists/content, not mutable retained buffers. Initially,
after a failed refresh, absent ledger or unresolved signing intent, the result
is unavailable. It never signs, retries, creates an original or performs branch
activation. A previously held snapshot cannot prove current permission/history.

## Verification boundaries

Keep public value/codec and isolated authority checks separate from real native
history, current Master persistence, RPC, concurrent commit and restart results.
Activation rejection must leave active catalog, stock and money unchanged;
safe original rejection/audit bookkeeping is not a business effect. Preserve
original request identity after a lost response; do not silently retry signing
or replace a possibly committed operation. Full receiving, quoting, collection,
sales and restoration cases in the independent catalog design remain required.
Platform and owner manual acceptance remain separate in #61; central work held.
