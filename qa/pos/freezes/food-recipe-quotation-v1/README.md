# FOOD recipe quotation capture — frozen specification v1

Freeze ID: `food-recipe-quotation-v1`. Owning prerequisite: #28.

This finite specification covers route-free recipe quotation facts and authentic
source preparation. Every case is `NOT_RUN`; every execution binding is initially
`UNBOUND`. Creating these files, calculating fixture arithmetic or checking their
integrity does not establish application behavior.

The [cases](cases.md) and [fixtures](fixtures.json) are expectations for a separate
executor. [freeze.json](freeze.json) identifies their frozen contents and the
approved requirement inputs. Expectations must not be edited to accommodate
implementation behavior. A requirement correction needs a separately versioned
specification, rationale and preserved prior result.

## Requirement authority

Only the following requirement and behavior documents supply the oracles:

- `qa/pos/requirements/OWNER-DIRECTIVE.md`, particularly mandatory independent
  design, authentic integration and truthful unrun outcomes.
- `qa/pos/requirements/original-manifest.json`.
- `qa/pos/requirements/original/POS_OPERATIONAL_SPECIFICATION.md` §§3, 5, 6.1,
  8 and the exact illustrative tax arithmetic in §10.
- `qa/pos/requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md` §§1–3,
  6 and 8.
- `qa/pos/requirements/OWNER-FOOD-KITCHEN-AVAILABILITY.md`.
- `qa/pos/contracts/FOOD-RECIPE-QUOTATION.md`: Shared public facts, Authentic
  installed-source preparation, Compatibility and verification boundaries.

The operational requirement filename and the public quantity, text, component-ID
and nullable-refusal clarifications were corrected before this freeze. The source
hashes in `freeze.json` identify the corrected input. No numeric acceptance-scenario
IDs are invented: the original scenario register was outside the assigned inputs.
This prerequisite is not coverage or completion of all 141 business scenarios.

## Verification slices

| Slice | Cases | Required execution binding | What the evidence can establish |
| --- | --- | --- | --- |
| PUBLIC | FRQ-001–FRQ-009 | Existing public identity, constructor/validation and serialization APIs | Identity, shape, arithmetic and immutable value behavior; no signature or business authority |
| SOURCE | FRQ-010–FRQ-021 | Actual installed signed catalog/recipe source, normal loan, existing pricing engine | Authentic capture/refusal, loan lifetime, immutable selections and original economics; no saved-operation authorization |
| INTEGRATION | FRQ-022–FRQ-026 | Actual local Master, production persistence and local RPC/native paths as specified | Absence of new authority/effects and preservation of existing behavior only |

The fixture's `"{}"` publication is explicitly for constructor shape checks. It is
not signed, not trusted and not an authentic installed-source fixture. Synthetic
key/publication labels are identifiers only. Real signature/trust, immutable source
membership and normal storage loans must be bound at execution. A hand-constructed
DTO, accepting source default, in-memory authority or borrowed-view bypass cannot
bind SOURCE or INTEGRATION cases.

For every refused or failed operation, committed deltas for orders, quotation rows,
price batches, reservations, issues, tasks, payments, business audit/outbox effects
and stock/money balances are zero. Diagnostic error reporting is not a business
effect. Successful preparation/quoting has the same zero business-effect requirement.

All monetary fixture values are minor EGP. Quantity `scaled` is a signed Long;
`scale` is 0–6. Unit aliases designate existing, dimensionally compatible unit
identities and must be mapped without changing quantity values. They do not declare
new API enums, wire fields or conversions. Decimal arithmetic is independently
specified using the scaled integers, with no rounding of ingredient requirements.

## Limits and execution record

The finite cases do not enable or design durable form3 Add, a new stored profile,
route binding, Send, BeginCollection, cancellations, refunds, central work or a
maintained SDK fork. Existing form1/form2 and original/history checks in the
INTEGRATION slice require authentic prior fixtures and remain `UNBOUND` until those
fixtures exist. They must not be replaced with newly constructed supposed originals.

No exception class/message is prescribed by the public contract. Constructor
`REJECT` means no usable structurally valid quotation. Source `NULL_REFUSAL` means
exactly a null preparation for well-typed input; `THROWN_FAILURE` means an exposed
failure, never null or an accepted batch. These distinctions are frozen.

The permitted requirements do not fix a numeric priority direction, rule-ID
tie-breaker order or a half-minor rounding mode. Cases use unambiguous eligible
rules and exact tax arithmetic; an authentic unchanged existing-engine baseline is
required for the explicit rounding/priority compatibility subcheck. No new rule
policy is inferred. This baseline is `UNBOUND`, not a reason to change expectations.

Run records must retain the case/variant ID, frozen identity, source revision,
layer, platform, network and failure variant, observed result and durable evidence.
Unsupported or unavailable binding stays `UNBOUND`/`NOT_RUN`; a later attempted
check can be blocked or fail. Neither is PASS. Platform and owner acceptance remain
separate, with Windows, macOS, Android, iPhone and iPad native obligations unverified.

Read-path isolation and design/execution attribution are maintained in the assigned
ignored local provenance record, rather than in published project documents.
