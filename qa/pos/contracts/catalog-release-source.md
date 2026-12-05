# Local authenticated catalog-release source

Contract: **CSR-CONTRACT-1**, proposed local implementation contract; no execution
or acceptance is claimed. Original scope: company-owned `CompanyCatalog`, independent
product/SKU revisions, atomic authenticated configuration activation and immutable
original-operation recovery in the catalog, domain blueprint and production architecture
requirements. This defines the previously unspecified local release coordinate;
it does not implement central catalog distribution or qualify purchasing policy.

## Observable requirements

- **CSR-01 — Distinct source.** A separate signed `CATALOG_RELEASE_V1` publication
  binds company, stable catalog ID, independent release publication ID/revision,
  exact predecessor reference and an ordered manifest. Neither a per-SKU publication
  ID nor the branch catalog cursor is a release reference. Existing SKU bytes,
  cursor semantics, founding purposes and prior publication domains remain unchanged.
- **CSR-02 — Complete bounded manifest.** A release contains 1–64 members, each
  naming exact SKU publication ID and canonical-content digest, SKU ID/revision,
  product ID/revision. Members have distinct SKU and publication identities. All
  members of one product pin the same complete product body/revision. Only genuine
  completed signed SKU content with explicit valid product/variant data can qualify
  a member; missing, legacy, conflicting or gapped product provenance cannot supply it.
  The release body is bounded by the existing 48 KiB native publication limit.
- **CSR-03 — Independent sequence.** A new catalog starts at release revision 0
  with no predecessor. A successor advances exactly one and carries its exact
  previous publication ID/revision/content digest. The complete native sequence
  starts at 0 without gaps, rewrites, duplicate versions or identity changes.
  Another catalog's sequence, branch counters or SKU revisions cannot supply it.
- **CSR-04 — Fresh authoring.** Preparing/head-signing a new release uses the actual
  authenticated completed native history and exact completed member bodies. It
  cannot silently choose replacement members, infer a product revision or change
  a retained draft. The native owner still controls head approval and uncertain
  signing outcomes. Refreshed preflight is not claimed to serialize independent
  root owners; the Master independently refuses any resulting ambiguity.
- **CSR-05 — Protected activation.** Signing is not activation. Activation requires
  the Master's current CATALOG_ACTIVATE/ADMINISTER permission and exact expected
  active storage revision. Use same-transaction original native completion membership,
  authenticated release/member originals and exact currently activated branch SKU
  copies. Missing/unreadable source is admission-held, not known-empty or a grant.
- **CSR-06 — Complete snapshot catch-up.** A first activation may select the latest
  complete release after verifying its full authenticated predecessor chain. A
  replacement must preserve catalog identity and advance beyond the active release;
  it may skip intermediate branch activation because each release is a complete
  manifest, not a delta. A newly submitted stale release, same-version replacement,
  used publication or stale CAS must not activate. Original completed retries retain
  their original operation/result rather than applying this fresh-operation rule.
- **CSR-07 — Atomic documentary effects.** Successful activation retains one
  immutable release original and a separate active pointer, with its durable result,
  audit and outbox in the ordinary Master transaction. It does not alter SKU/cursor
  rows, branch assortment, stock, PO allowances, invoices or money. Refusal has no
  such domain effects; safe original refusal/audit bookkeeping remains permitted.
- **CSR-08 — Original recovery.** Apply and closed-refusal recovery use the original
  native completed cut and exact branch BEFORE sources. Preserve original body,
  actor/operation/digest, authorization requirement, ordered effects, result and
  resource dependencies. New releases cannot reinterpret an earlier outcome.
  Missing historical evidence remains unavailable; do not fabricate a current
  native observation to reopen an original.
- **CSR-09 — Exact protected source.** A protected current release/member read must
  match the active immutable original and current branch SKU publication. If later
  SKU activation makes that membership stale, no current matching source is returned
  until an appropriate release is activated. Historical documentary coordinates
  remain retained. Current reads and protected results require current Master access.
- **CSR-10 — Purchasing boundary.** `PurchasingCatalogReferenceV1(publicationId,
  revision)` may bind only the exact release's own coordinates. Named SKU/product
  coordinates must match its manifest and authenticated activated member originals.
  This source alone never qualifies category selectors, employee approvals, evidence,
  policy validity, old-PO freshness or receiving rights. Existing purchasing envelopes
  remain UNQUALIFIED_SELECTORS and arrival policy/attachment remains unavailable
  until their separate complete matching workflow is implemented.

## Required verification

Freeze independently derived source/sequence/member/refusal/immutable-original
expectations before execution. Required non-device tests must distinguish supplied
content checks from actual authenticated native ownership and production integration.
Missing code and failed required tests remain development work. Installed/emulator/
simulator/physical variants belong in #63 and owner acceptance in #61, not a passing
substitute. Preserve historic failures and old signed artifacts. Central implementation
and verification remain held.
