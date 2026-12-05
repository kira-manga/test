# FOOD pre-save preview supplement v1

Status: **FROZEN / NOT_RUN**. This additive public-behavior specification covers
the preview portions of **FQ-V1-01 and FQ-V1-02**, with focused refusal, freshness,
tax and quantity-tier companions. It does not replace any of the ten frozen FQ
whole cases or complete a linked original scenario, engineering gate or platform.

The original zero-tax fixtures stay exact: one candidate commercial line,
quantity `2`, original order/product/variant/cheese identities, line item note
`no salt / بدون ملح`, and line seat note `Seat 02 / المقعد 02`. Authorized original
unit/line/order preview is `11000 / 22000 / 22000`; the compatible locally activated
source gives `14000 / 28000 / 28000` minor EGP. Persisted empty-order payable stays
`0`. A header-only seat note is insufficient. No UI default or row layout is assumed.

All actions stop before a valid fresh save confirmation. Opening, editing,
refreshing, renewing, repeating a read, leaving the screen and receiving a reply
must not save a line, issue/reserve stock, create preparation, collect money or
reprice a committed original. Invalid old confirmation attempts must have no
committed business effect. Read/security metadata is distinct from business effects.

The tier fixture is separate from those original amounts. Its eligibility quantity
is `2` within **one homogeneous commercial line**, while commercial-line count is
`1`. It makes no cross-line aggregation or preparation-row claim. Separate
illustrative tax fixtures declare their rates and inclusion modes; they do not
assign an Egyptian food tax rate or alter the original zero-tax source.

- [supplement-scope.md](supplement-scope.md): scope and policy boundaries.
- [cases.md](cases.md): stable cases, actions and exact public oracles.
- [fixtures.json](fixtures.json): synthetic inputs, arithmetic and NOT_RUN variants.
- [requirement-map.md](requirement-map.md): source sections and scenario/gate mapping.
- [source-manifest.json](source-manifest.json): cited input bytes and hashes.
- [freeze.json](freeze.json): versioned specification-byte manifest.

The SHA-256 of the exact `freeze.json` bytes identifies this freeze; it does not
hash itself. Preserve v1. Corrections require a separately derived version and
rationale. A required unbound observation blocks its assertion and whole-case
PASS; partial checks do not qualify an unrun variant. Binding and execution require
real protected same-device/LAN services, durable Master storage and installed apps.
Central work remains deferred. All business cases and matrix cells are **NOT_RUN**.

`local-provenance.json` is a local-only isolation/ownership record, not publication
content. Artifact consistency checks are not application verification.
