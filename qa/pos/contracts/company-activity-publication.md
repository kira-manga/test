# Local company activity publication contract

Scope: existing #14/#28/#51. This is a publication prerequisite, not branch
activation, kitchen execution support, a grant of employee authority, or central
implementation.

## Required observable behavior

- The company owns its explicit activity profile. Supported activity identities
  remain RESTAURANT, CAFE, CLOTHING and SUPERMARKET; companies never inherit one
  another's enabled activities. An explicit empty set means none enabled.
- A publication binds the organization/company scope, publication identity,
  stable profile identity, explicit nonnegative revision and unique activity set.
  Required fields have no accepting defaults. Unknown/duplicate activities,
  malformed identities/revisions, extra fields and noncanonical wire bytes refuse.
- Constructed publication/review/envelope content is stable: changing a caller's
  input activity collection or an activity collection returned to a caller must
  not change the constructed record, its canonical bytes or equality/hash.
- Add a distinct company-activity signing domain without changing existing SKU,
  recipe, founding, installation or retained publication formats. Activity bytes
  must not be accepted under a SKU/recipe domain, or vice versa.
- Canonical publication content is deterministic and bounded by the existing
  company-business-publication content limit. Equivalent activity sets have one
  canonical representation. Strings and UTF-8 must be strict, not repaired.
- The actual original native company owner prepares, reviews, separately
  authenticates the company head, signs, retains and recovers exact publication
  content through its existing business-publication lifecycle. No caller-created
  root, employee grant, reusable approval or accepting signature source is added.
- Typed native review/output decoding checks exact company, publication, profile,
  domain and canonical content binding. The signed envelope has an explicit key
  identity and canonical 128-character lowercase hexadecimal signature; it is
  not authenticated merely because its syntax is valid.
- Signing or decoding does not activate a branch, authorize a sale, create an
  order, reserve/issue stock, take payment or assert kitchen support. Missing
  native support remains unavailable. Older valid SKU/recipe records retain their
  exact meanings and bytes.

## Next integration boundaries

Current Master-protected atomic branch activation, current/original activity
source proof, blocked-unpaid order lineage, Send/collection/payment guards and
connected UI remain separate required work. The owner's blocked-draft/Add decision
is in `qa/pos/requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`; it does not permit
missing company/branch or employee/session/device authority. Disabling/draining
and broader original-result disclosure policies remain unresolved.

## Sources

- Original production architecture proposal §3.1 (company/activity ownership).
- Original domain/contract blueprint §4.1 (CompanyPosProfile).
- Original security/master/persistence requirements and the kitchen-availability
  owner directive remain authoritative; this contract does not replace them.

## Additive v1 public wire contract

This version binds the activity subset of the broader CompanyPosProfile; it does
not remove that profile's other original requirements.

- Signing domain: `ukkera.company-activity-profile/v1` followed by one LF byte.
- Domain content: the domain prefix followed immediately by compact UTF-8 JSON,
  no BOM, whitespace or trailing bytes. Definition keys, in order: `company`,
  `publicationId`, `profileId`, `revision`, `activities`.
- `company` is an object with `organizationId`, then `companyId`; identities are
  canonical lowercase UUID strings. `revision` is a canonical nonnegative decimal
  string in signed 64-bit range (including 0), not a JSON number.
- `activities` is an explicit array of distinct exact enum strings sorted
  lexicographically. Empty array is valid. The encoder accepts equivalent sets
  regardless of insertion order; the decoder accepts only canonical array order.
- Signed envelope keys, in order: `definition`, `signingKeyId`, `signatureHex`;
  its definition is the same canonical JSON object without the domain prefix.
  `signingKeyId` is also a canonical lowercase UUID string. Signed-envelope
  decoding enforces the exact key order, required fields and no additional fields
  or whitespace, just like definition decoding.
  Signature syntax alone supplies no trusted authentication.
- Domain content maximum: 49,152 bytes, the existing business-publication limit.
  Signed envelopes are independently bounded to 49,152 bytes too. Oversize bytes
  refuse before parsing. Fields cannot be silently repaired, omitted or coerced.
- The existing native mechanism signs exact content with Ed25519 and retains its
  original native root endorsement. This contract adds no alternate trust path.

Proposed Kotlin public data names are LocalPublishedCompanyActivityProfileV1 and
LocalSignedCompanyActivityProfileV1, with LocalCompanyActivityPublicationCodecV1
for canonical/signed encoding and decoding. These names are integration contracts,
not evidence that implementation is present or branch activation is complete.
