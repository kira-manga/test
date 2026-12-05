# Protected local return-rights publication

Scope: the local documentary producer required by #53, coordinated with #23/#35.
It is not a legal eligibility decision, customer-delivery proof, refund authority
or central distribution service. Existing sale-promised literal policies remain
immutable and are not parsed or backfilled from this publication.

## Published definition

`LocalPublishedReturnRightsPolicy` has company scope, publication UUID, policy
UUID/revision, jurisdiction code, legal-source URI/access date, category/reason
rules and a retained English/Arabic continuing-rights notice. The first supported
jurisdiction is `EG`, reflecting the original release-one baseline. Unsupported
jurisdictions require a separate compatible policy contract, not assumed rules.

Each `LocalReturnRightsRule` has an exact category code, typed reason, treatment,
optional ordinary receipt-window days, optional covered resolution days and an
optional typed exception basis. Reasons distinguish change of mind, wrong supplied
item, defective/damaged item, merchant preparation error, quality complaint,
failed delivery and unperformed service.

Treatments:

- `RECEIPT_WINDOW`: initially supported only for applicable change-of-mind goods
  (at least14 days) and applicable defective goods (at least30 days). The covered
  defective-goods resolution period must be positive and at most7 days. Other
  reasons must not acquire invented statutory periods.
- `CATEGORY_EXCEPTION_REVIEW`: change of mind only, with a specific basis:
  perishable/prepared food, correctly supplied customer-specified goods or verified
  opened hygiene-sensitive packaging. No ordinary deadline or resolution period
  is emitted. The classification/evidence must still be genuinely joined before
  a later assessment; signing an exception is not proof that a sale qualifies.
- `EVIDENCE_OR_POLICY_REVIEW`: no invented period or exception. Unclassified,
  unsupported or unresolved cases remain pending; other rights are not erased.

A definition cannot contain duplicate category/reason rules, empty rules, invalid
codes, nonpositive periods, incompatible treatment fields, shortened applicable
baselines or an exception that suppresses a defect/merchant-fault claim. Categories
and reason mappings are protected configuration, not caller-selected authority.
Notice text is retained literally; it is not interpreted as an executable rule.

Definitions own detached snapshots of their rules. Bounded content uses the
existing 48 KiB company-publication ceiling. Canonical signing content is the domain
`ukkera.company-return-rights/v1\n` followed by strict JSON. Revision fields use
canonical decimal strings under original blueprint§2.1. Signed envelope fields
are `definition`, `signingKeyId`, `signatureHex`; syntax alone grants no trust.

### Version-one public wire boundary

The definition's ordered JSON fields are `company`, `publicationId`, `policyId`,
`revision`, `jurisdictionCode`, `legalSourceUri`, `legalSourceAccessDate`, `rules`,
`continuingRightsEnglish`, `continuingRightsArabic`. `company` contains the existing
ordered `organizationId`, `companyId` UUID fields. IDs are canonical lowercase
UUIDs; revision is a canonical decimal string from `"0"` through
`"9223372036854775807"`. The date is a real canonical ISO calendar date
(`YYYY-MM-DD`, years 0001–9999), not a customer receipt date or fiscal date.
The source reference is a documentary absolute HTTPS URI/IRI with a nonempty host,
no user information, whitespace or controls, at most 2048 characters. A declared
port is numeric from 1 through 65535. URI percent escapes and URI/IRI components
must be well formed; RFC 3987 Unicode paths preserve references such as the
original Arabic CPA link without normalization. It is never fetched
or trusted merely because its syntax is valid. The source/access date remain the
publisher's retained documentary statement, not proof of legal classification.

Each ordered rule has `categoryCode`, `reason`, `treatment`, `receiptWindowDays`,
`coveredResolutionDays`, `exceptionBasis`. All three optional fields are present
as JSON null when unused. The exact enum values are:

- Reason: `CHANGE_OF_MIND`, `WRONG_SUPPLIED_ITEM`, `DEFECTIVE_OR_DAMAGED`,
  `MERCHANT_PREPARATION_ERROR`, `QUALITY_COMPLAINT`, `FAILED_DELIVERY`,
  `UNPERFORMED_SERVICE`.
- Treatment: `RECEIPT_WINDOW`, `CATEGORY_EXCEPTION_REVIEW`,
  `EVIDENCE_OR_POLICY_REVIEW`.
- Exception basis: `PERISHABLE_OR_PREPARED_FOOD`,
  `CORRECTLY_SUPPLIED_CUSTOMER_SPECIFIED_GOODS`,
  `VERIFIED_OPENED_HYGIENE_SENSITIVE_PACKAGING`.

Category codes contain 1–96 ASCII letters, digits, `_`, `-`, or `.`, beginning
with a letter or digit. A definition contains 1–128 unique category/reason pairs;
canonical order is ascending category code, then reason enum name. Input collection
order is not semantic, but noncanonical signed/wire order is refused, not silently
resigned. Both continuing-rights notices must be nonblank, at most 2048 characters,
valid Unicode, and free of control characters. No default category or wildcard
implies universal coverage.

For `RECEIPT_WINDOW`, change of mind requires at least 14 days and no resolution
period; defective/damaged goods require at least 30 days and a resolution period
from 1 through 7 days. All periods are positive signed 32-bit integers; a longer
period alone never grants eligibility. Other reasons use evidence/policy review
rather than an invented statutory period. Exception review is restricted to change
of mind and requires exactly one declared basis. Evidence/policy review carries
no period or exception and represents unresolved review, never a denial of all
rights. The model is documentary; completeness/applicability of actual category
coverage remains a separate protected configuration and qualification obligation.

Canonical JSON has no whitespace, unknown/duplicate fields, alternate field order,
omitted canonical fields, numeric revision, or alternative escape spelling. Both
canonical domain-prefixed content and signed-envelope UTF-8 bytes must fit the
48 KiB ceiling independently. The envelope uses a canonical UUID signing key ID
and exactly 128 lowercase hexadecimal characters for the Ed25519 signature.

Public codec operations produce/read canonical definition bytes and signed
envelopes, and verify through installed company-publication trust. The native
proposal binds company, publication ID, policy ID and exact domain/content; review
and completed-output readers refuse a mismatched kind, scope or identity. Constructing
a proposal or syntactically valid envelope grants neither trust nor activation.

## Authority, activation and retained sources

Only the existing independently authenticated original local company owner may
produce the signature through the native company-publication ceremony. The new
purpose must not reuse another publication's domain/key endorsement. Existing
SKU/food/activity and original native ledger bytes remain readable unchanged.
The POS consumes genuine native trust; it supplies no accepting verifier or
caller-appointed root/key/authority.

Branch activation is a separate, still-required Master command requiring current
`CATALOG_ACTIVATE`/`ADMINISTER` permission, current session/device/Master authority
and exact expected active-policy revision. Initial absence uses expected revision0;
an existing activation requires its actual revision. Company scope, canonical
signature, publication uniqueness and policy-version continuity are checked
under the protected transaction. Revision conflicts, changed duplicate payloads,
wrong scope, invalid signatures, corrupt/partial sources and overflow must refuse
without changing the previous activation or creating business effects.

The immutable publication materialization is inserted once at storage generation1
and retained with its authentic activation producer. A separate current pointer
may advance atomically, retaining each earlier applied policy and original
operation/result/actor. The reader validates the exact retained producer, signed
definition and scope rather than trusting a bare pointer or source reference.
Restart/retry/history recovery preserves original bytes and rechecks current
disclosure permission. Activation changes no sale, entitlement, stock, money,
refund, physical action or promised policy.

No positive return qualification is enabled by this producer alone. A later
transaction-backed qualification source must join actual original sale/portion,
promised-policy identity, applicable current rights/classification and actual
customer received quantity/time/timezone. Missing evidence stays pending.

## Required verification

Freeze independently derived canonicality, immutable-input, baseline/exception,
signature/scope, authorization/CAS, atomic publication/activation, duplicate/lost
response, corrupt source, restart/history and unchanged-business-effect cases
before execution. Codec/value checks are separate from genuine native signing,
Master/persistence and admitted RPC. Unexecuted layers remain unverified; no
central or owner-acceptance result is inferred.

Authority: original `POS_COMPANY_POLICIES_AND_CATALOG`§5;
`POS_OPERATIONAL_SPECIFICATION`§8.1;
`POS_DOMAIN_AND_CONTRACT_BLUEPRINT`§§2.1,4.6;
RET-01/02/09/10/11/12/13, CFG-05/06 and applicable security, persistence and
recovery gates. Technical field names and documentary limits above specify the
local implementation boundary without changing those business requirements.
