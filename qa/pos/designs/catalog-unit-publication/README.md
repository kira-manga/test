# Product units and pack conversions — candidate v1

Requirements-derived candidate for LF-CAT-03 / #17. This specification is not
frozen and has not been executed. All outcomes are `NOT_RUN`.

The observable quantities and rejection rules come from the original requirements.
No behavior-only public API has been assigned: command names, DTOs, enum values,
read projections, error-code bindings and UI labels are **unknown**. Fixture keys
are test-specification labels, not a proposed application schema or wire format.

- [Cases](cases.md) specify actions, exact assertions and layers.
- [Fixtures](fixtures.json) contain synthetic inputs and independently calculated quantities.
- [Requirement mapping](requirements-mapping.md) preserves scenario/gate citations and binding questions.
- [Outcomes](outcomes.md) records the unexecuted state and verification gaps.

Editor/data checks cover reviewable unit/ratio inputs, exact previews and validation.
They do not establish durable catalog application, purchase receiving, quoted/sold
quantity, stock/value consistency, current-master enforcement or recovery. Those
local production obligations have separate cases below. Company-global publication
and arbitrary global SKU/barcode uniqueness require central authority; their held
verification does not defer local use of product-specific units or authenticated,
authorized staged catalog application at an already provisioned branch.

Keep this candidate intact if a later public contract needs a clarification. Freeze
and version cases, inputs, assertions and expected outcomes before an executor binds
them to production behavior. A binding must not replace an exact quantity assertion
with a rounded tolerance or turn an unrun layer/platform into a pass.
